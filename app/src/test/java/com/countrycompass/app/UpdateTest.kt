package com.countrycompass.app

import android.app.Application
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Looper
import android.provider.OpenableColumns
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.core.app.ApplicationProvider
import com.countrycompass.app.update.ApkInstaller
import com.countrycompass.app.update.AppUpdate
import com.countrycompass.app.update.AppUpdater
import com.countrycompass.app.update.AppVersion
import com.countrycompass.app.update.GitHubReleaseParser
import com.countrycompass.app.update.HttpUpdateSource
import com.countrycompass.app.update.UpdateApkProvider
import com.countrycompass.app.update.UpdateRelease
import com.countrycompass.app.update.UpdateResult
import com.countrycompass.app.update.UpdateSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.util.ArrayDeque
import java.util.concurrent.CountDownLatch

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UpdateTest {

    private val tempDirs = mutableListOf<File>()

    private fun tempDir(): File = Files.createTempDirectory("country-compass-update").toFile().also {
        tempDirs += it
    }

    @After
    fun cleanUp() {
        tempDirs.forEach { it.deleteRecursively() }
    }

    @Test
    fun versionsCompareNumericallyNotAlphabetically() {
        assertTrue(AppVersion.parse("0.10.0")!! > AppVersion.parse("0.9.9")!!)
        assertTrue(AppVersion.parse("1.0.0")!! > AppVersion.parse("0.99.99")!!)
        assertEquals(AppVersion(0, 1, 0), AppVersion.parse("0.1.0"))
        assertEquals(AppVersion(0, 2, 0), AppVersion.parse("v0.2.0"))
        assertEquals(AppVersion(1, 2, 3), AppVersion.parse("V1.2.3"))
        assertEquals(0, AppVersion.parse("0.1.0")!!.compareTo(AppVersion.parse("0.1.0")!!))
        assertNull(AppVersion.parse("latest"))
        assertNull(AppVersion.parse("0.1"))
        assertNull(AppVersion.parse("vV1.2.3"))
        assertNull(AppVersion.parse("v0.2.0-rc1"))
        assertNull(AppVersion.parse("0.2.0+build1"))
    }

    @Test
    fun releaseJsonSelectsTheApkAsset() {
        val body = """
            {
              "tag_name": "v0.2.0",
              "draft": false,
              "prerelease": false,
              "assets": [
                {
                  "name": "country-compass-v0.2.0.aab",
                  "browser_download_url": "https://example.test/country-compass-v0.2.0.aab",
                  "size": 999
                },
                {
                  "name": "country-compass-v0.2.0.apk",
                  "browser_download_url": "https://example.test/country-compass-v0.2.0.apk",
                  "size": 1234
                }
              ]
            }
        """.trimIndent()
        val release = GitHubReleaseParser.parse(body)
        assertEquals(
            UpdateRelease(
                version = "0.2.0",
                apkUrl = "https://example.test/country-compass-v0.2.0.apk",
                apkSize = 1234,
            ),
            release,
        )
    }

    @Test
    fun draftPrereleaseMalformedAndApklessReleasesAreIgnored() {
        val base = """
            {
              "tag_name": "v0.2.0",
              "draft": %s,
              "prerelease": %s,
              "assets": [%s]
            }
        """.trimIndent()
        val apk = """{"name":"country-compass-v0.2.0.apk","browser_download_url":"https://example.test/app.apk"}"""
        assertNull(GitHubReleaseParser.parse(base.format("true", "false", apk)))
        assertNull(GitHubReleaseParser.parse(base.format("false", "true", apk)))
        assertNull(GitHubReleaseParser.parse(base.format("false", "false", "")))
        assertNull(GitHubReleaseParser.parse("not json"))
        assertNull(GitHubReleaseParser.parse("""{"tag_name":"not-a-version","assets":[$apk]}"""))
        assertNull(GitHubReleaseParser.parse("""{"tag_name":"v0.2.0-rc1","assets":[{"name":"country-compass-v0.2.0-rc1.apk","browser_download_url":"https://example.test/app.apk"}]}"""))
    }

    @Test
    fun newerReleaseIsDownloadedAndHandedToTheInstaller() = runBlocking {
        val payload = "new apk".toByteArray()
        val source = FakeSource(
            UpdateRelease("0.2.0", "https://example.test/app.apk", apkSize = payload.size.toLong()),
            payload,
        )
        val dir = tempDir()
        val previous = File(dir, AppUpdater.APK_FILE_NAME).apply { writeText("old apk") }
        var installed: File? = null
        val updater = AppUpdater("0.1.0", source, dir, install = { file ->
            installed = file
            true
        })

        val result = updater.checkAndUpdate()

        assertEquals(UpdateResult.UpdateReady("0.2.0"), result)
        assertEquals(1, source.downloads)
        assertEquals("https://example.test/app.apk", source.downloadUrls.single())
        val apk = installed
        assertNotNull(apk)
        assertEquals(previous, apk)
        assertEquals("new apk", apk!!.readText())
        assertFalse(File(dir, "${AppUpdater.APK_FILE_NAME}.part").exists())
    }

    @Test
    fun truncatedDownloadIsRejectedAndPreviousApkIsKept() = runBlocking {
        val dir = tempDir()
        val previous = File(dir, AppUpdater.APK_FILE_NAME).apply { writeText("previous apk") }
        val source = FakeSource(
            UpdateRelease("0.2.0", "https://example.test/app.apk", apkSize = 100L),
            "short".toByteArray(),
        )
        var installed = false
        val updater = AppUpdater("0.1.0", source, dir, install = {
            installed = true
            true
        })

        val result = updater.checkAndUpdate()

        assertTrue(result is UpdateResult.Failed)
        assertFalse(installed)
        assertEquals("previous apk", previous.readText())
        assertFalse(File(dir, "${AppUpdater.APK_FILE_NAME}.part").exists())
    }

    @Test
    fun sameOrOlderReleaseDownloadsNothing() = runBlocking {
        for (version in listOf("0.1.0", "0.0.9")) {
            val source = FakeSource(UpdateRelease(version, "https://example.test/app.apk"))
            var installed = false
            val updater = AppUpdater("0.1.0", source, tempDir(), install = {
                installed = true
                true
            })

            assertEquals(UpdateResult.UpToDate, updater.checkAndUpdate())
            assertEquals(0, source.downloads)
            assertFalse(installed)
        }
    }

    @Test
    fun failedDownloadLeavesNoApkAndDoesNotInstall() = runBlocking {
        val source = FakeSource(
            UpdateRelease("0.2.0", "https://example.test/app.apk"),
            downloadError = IOException("offline"),
        )
        val dir = tempDir()
        var installed = false
        val updater = AppUpdater("0.1.0", source, dir, install = {
            installed = true
            true
        })

        val result = updater.checkAndUpdate()

        assertTrue(result is UpdateResult.Failed)
        assertFalse(installed)
        assertFalse(File(dir, AppUpdater.APK_FILE_NAME).exists())
        assertFalse(File(dir, "${AppUpdater.APK_FILE_NAME}.part").exists())
    }

    @Test
    fun failedReleaseLookupIsReportedNotThrown() = runBlocking {
        val throwing = FakeSource(null, releaseError = IOException("no network"))
        val noRelease = FakeSource(null)
        assertTrue(AppUpdater("0.1.0", throwing, tempDir(), install = { true }).checkAndUpdate() is UpdateResult.Failed)
        assertTrue(AppUpdater("0.1.0", noRelease, tempDir(), install = { true }).checkAndUpdate() is UpdateResult.Failed)
    }

    @Test
    fun cancellationIsRethrownFromReleaseLookupDownloadAndAppUpdate() = runBlocking {
        val lookupCancelled = FakeSource(null, releaseError = CancellationException("lookup cancelled"))
        val lookupResult = runCatching {
            AppUpdater("0.1.0", lookupCancelled, tempDir(), install = { true }).checkAndUpdate()
        }.exceptionOrNull()
        assertTrue(lookupResult is CancellationException)

        val downloadCancelled = FakeSource(
            UpdateRelease("0.2.0", "https://example.test/app.apk"),
            downloadError = CancellationException("download cancelled"),
        )
        val downloadResult = runCatching {
            AppUpdater("0.1.0", downloadCancelled, tempDir(), install = { true }).checkAndUpdate()
        }.exceptionOrNull()
        assertTrue(downloadResult is CancellationException)

        val updater = AppUpdater("0.1.0", downloadCancelled, tempDir(), install = { true })
        val checkResult = runCatching { AppUpdate.runCheck(updater) }.exceptionOrNull()
        assertTrue(checkResult is CancellationException)
    }

    @Test
    fun suspendingInstallerIsAwaited() = runBlocking {
        val payload = "new apk".toByteArray()
        val source = FakeSource(
            UpdateRelease("0.2.0", "https://example.test/app.apk", apkSize = payload.size.toLong()),
            payload,
        )
        var installed = false
        val updater = AppUpdater("0.1.0", source, tempDir(), install = {
            delay(10)
            installed = true
            true
        })

        assertEquals(UpdateResult.UpdateReady("0.2.0"), updater.checkAndUpdate())
        assertTrue(installed)
    }

    @Test
    fun installerOpensAndroidPackageInstallerWithAContentUri() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val updatesDir = UpdateApkProvider.updateDir(context).apply { mkdirs() }
        val bytes = byteArrayOf(1, 2, 3)
        val apk = File(updatesDir, "test.apk").apply { writeBytes(bytes) }

        assertTrue(ApkInstaller(context).install(apk))

        val intent = shadowOf(context).nextStartedActivity
        assertNotNull(intent)
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(ApkInstaller.APK_MIME_TYPE, intent.type)
        val uri = intent.data
        assertNotNull(uri)
        assertEquals("content", uri!!.scheme)
        assertEquals("${context.packageName}.updates", uri.authority)
        assertEquals(ApkInstaller.APK_MIME_TYPE, context.contentResolver.getType(uri))
        assertArrayEquals(
            bytes,
            context.contentResolver.openInputStream(uri)!!.use { it.readBytes() },
        )
        val cursor = context.contentResolver.query(uri, null, null, null, null)
        assertNotNull(cursor)
        cursor!!.use {
            assertTrue(it.moveToFirst())
            assertEquals("test.apk", it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)))
            assertEquals(bytes.size.toLong(), it.getLong(it.getColumnIndexOrThrow(OpenableColumns.SIZE)))
        }
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test
    fun updateApkProviderRejectsExtraPathSegments() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val updatesDir = UpdateApkProvider.updateDir(context).apply { mkdirs() }
        File(updatesDir, "test.apk").writeBytes(byteArrayOf(1))
        val uri = Uri.parse("content://${context.packageName}.updates/extra/test.apk")

        val error = runCatching { context.contentResolver.openInputStream(uri) }.exceptionOrNull()

        assertTrue(error is FileNotFoundException)
    }

    @Test
    fun awaitForegroundRunsLifecycleObserverOnMainAndWaitsForStarted() {
        val lifecycle = TestLifecycle()
        lifecycle.registry.currentState = Lifecycle.State.CREATED
        val done = CompletableDeferred<Throwable?>()
        val job = CoroutineScope(Dispatchers.IO).launch {
            try {
                AppUpdate.awaitForeground(lifecycle)
                done.complete(null)
            } catch (t: Throwable) {
                done.complete(t)
            }
        }

        pumpMainUntil { lifecycle.added.count == 0L }
        Thread.sleep(20)
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse("must wait while the app is not started", done.isCompleted)

        lifecycle.registry.currentState = Lifecycle.State.STARTED
        pumpMainUntil { lifecycle.removed.count == 0L && done.isCompleted }
        assertNull(runBlocking { done.await() })
        runBlocking { job.join() }
    }

    @Test
    fun awaitForegroundCancellationRemovesObserverOnMain() {
        val lifecycle = TestLifecycle()
        lifecycle.registry.currentState = Lifecycle.State.CREATED
        val done = CompletableDeferred<Throwable?>()
        val scope = CoroutineScope(Dispatchers.IO)
        val job = scope.launch {
            try {
                AppUpdate.awaitForeground(lifecycle)
                done.complete(null)
            } catch (e: CancellationException) {
                done.complete(e)
                throw e
            } catch (t: Throwable) {
                done.complete(t)
            }
        }

        pumpMainUntil { lifecycle.added.count == 0L }
        assertFalse(done.isCompleted)

        val canceller = scope.launch { job.cancel() }
        pumpMainUntil { lifecycle.removed.count == 0L && done.isCompleted }
        runBlocking { canceller.join() }
        val error = runBlocking { done.await() }
        assertTrue(error is CancellationException)
        assertTrue(job.isCancelled)
    }

    @Test
    fun updateApkProviderIsRegisteredPrivately() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val authority = "${context.packageName}.updates"
        val provider = context.packageManager.resolveContentProvider(
            authority,
            PackageManager.GET_META_DATA,
        )
        assertNotNull(provider)
        assertEquals(UpdateApkProvider::class.java.name, provider!!.name)
        assertFalse(provider.exported)
        assertTrue(provider.grantUriPermissions)
    }

    @Test
    fun updateApkProviderRefusesFilesOutsideTheUpdateDirectory() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val outside = File(context.cacheDir, "outside.apk").apply { writeBytes(byteArrayOf(1)) }
        val error = runCatching { UpdateApkProvider.uriForFile(context, outside) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun toggleIsOnlyEnabledForReleasePackageId() {
        val base = ApplicationProvider.getApplicationContext<Application>()
        val releaseFlags = base.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE.inv()
        val releaseApp = object : ContextWrapper(base) {
            override fun getPackageName(): String = "com.countrycompass.app"
            override fun getApplicationInfo(): ApplicationInfo =
                ApplicationInfo(base.applicationInfo).apply { flags = releaseFlags }
        }
        val debugApp = object : ContextWrapper(releaseApp) {
            override fun getApplicationInfo(): ApplicationInfo =
                ApplicationInfo(base.applicationInfo).apply { flags = base.applicationInfo.flags or ApplicationInfo.FLAG_DEBUGGABLE }
        }
        val worktreeApp = object : ContextWrapper(releaseApp) {
            override fun getPackageName(): String = "com.countrycompass.app.wt1"
        }

        assertTrue(AppUpdate.isEnabled(releaseApp))
        assertFalse(AppUpdate.isEnabled(debugApp))
        assertFalse(AppUpdate.isEnabled(worktreeApp))
        assertFalse(AppUpdate.isEnabled(base))
    }

    @Test
    fun httpSourceFollowsRedirectsForReleaseJson() = runBlocking {
        val releaseJson = """
            {
              "tag_name": "v0.2.0",
              "assets": [{
                "name": "country-compass-v0.2.0.apk",
                "browser_download_url": "https://cdn.example.test/app.apk",
                "size": 7
              }]
            }
        """.trimIndent().toByteArray()
        val redirect = FakeHttpURLConnection(
            "https://api.example.test/latest",
            code = 302,
            location = "https://cdn.example.test/release.json",
        )
        val ok = FakeHttpURLConnection(
            "https://cdn.example.test/release.json",
            code = 200,
            body = releaseJson,
        )
        val connections = ArrayDeque(listOf(redirect, ok))
        val source = HttpUpdateSource(
            latestReleaseUrl = "https://api.example.test/latest",
            openConnection = { connections.removeFirst() },
        )

        val release = source.latestRelease()

        assertEquals("0.2.0", release?.version)
        assertEquals("https://cdn.example.test/app.apk", release?.apkUrl)
        assertTrue(redirect.disconnected)
        assertTrue(ok.disconnected)
        assertEquals("CountryCompass", redirect.headers["User-Agent"])
        assertEquals("application/vnd.github+json", redirect.headers["Accept"])
    }

    @Test
    fun httpSourceFollowsRedirectsForApkDownload() = runBlocking {
        val payload = "apk bytes".toByteArray()
        val redirect = FakeHttpURLConnection(
            "https://github.example.test/app.apk",
            code = 302,
            location = "https://cdn.example.test/app.apk",
        )
        val ok = FakeHttpURLConnection(
            "https://cdn.example.test/app.apk",
            code = 200,
            body = payload,
        )
        val connections = ArrayDeque(listOf(redirect, ok))
        val source = HttpUpdateSource(
            openConnection = { connections.removeFirst() },
        )
        val destination = File(tempDir(), "app.apk")

        source.download("https://github.example.test/app.apk", destination)

        assertArrayEquals(payload, destination.readBytes())
        assertTrue(redirect.disconnected)
        assertTrue(ok.disconnected)
    }

    @Test
    fun httpSourceRefusesCleartextUrlsAndRedirects() = runBlocking {
        val noConnections = HttpUpdateSource(
            latestReleaseUrl = "http://api.example.test/latest",
            openConnection = { throw AssertionError("must not open a connection") },
        )
        val lookupError = runCatching { noConnections.latestRelease() }.exceptionOrNull()
        assertTrue(lookupError is IOException)

        val destination = File(tempDir(), "app.apk")
        val downloadError = runCatching {
            noConnections.download("http://example.test/app.apk", destination)
        }.exceptionOrNull()
        assertTrue(downloadError is IOException)

        val redirect = FakeHttpURLConnection(
            "https://github.example.test/app.apk",
            code = 302,
            location = "http://cdn.example.test/app.apk",
        )
        val connections = ArrayDeque(listOf(redirect))
        val downgrade = HttpUpdateSource(openConnection = { connections.removeFirst() })
        val redirectError = runCatching {
            downgrade.download("https://github.example.test/app.apk", destination)
        }.exceptionOrNull()
        assertTrue(redirectError is IOException)
        assertTrue(redirect.disconnected)
        assertFalse(destination.exists())
    }

    @Test
    fun httpSourceRejectsNonSuccessfulResponsesAndDisconnects() = runBlocking {
        val notFound = FakeHttpURLConnection("https://example.test/app.apk", code = 404)
        val connections = ArrayDeque(listOf(notFound))
        val source = HttpUpdateSource(openConnection = { connections.removeFirst() })

        val error = runCatching { source.download("https://example.test/app.apk", File(tempDir(), "app.apk")) }
            .exceptionOrNull()

        assertTrue(error is IOException)
        assertTrue(error!!.message!!.contains("404"))
        assertTrue(notFound.disconnected)

        val broken = FakeHttpURLConnection("https://example.test/app.apk", responseError = IOException("boom"))
        val brokenConnections = ArrayDeque(listOf(broken))
        val brokenSource = HttpUpdateSource(openConnection = { brokenConnections.removeFirst() })

        val brokenError = runCatching { brokenSource.latestRelease() }.exceptionOrNull()

        assertTrue(brokenError is IOException)
        assertEquals("boom", brokenError!!.message)
        assertTrue(broken.disconnected)
    }

    @Test
    fun httpSourceStopsAfterTooManyRedirects() = runBlocking {
        var made = 0
        val source = HttpUpdateSource(
            openConnection = {
                made++
                FakeHttpURLConnection(
                    "https://loop.example.test/app.apk",
                    code = 302,
                    location = "https://loop.example.test/app.apk",
                )
            },
        )

        val error = runCatching {
            source.download("https://loop.example.test/app.apk", File(tempDir(), "app.apk"))
        }.exceptionOrNull()

        assertTrue(error is IOException)
        assertTrue(error!!.message!!.contains("Too many redirects"))
        assertEquals(6, made)
    }

    private class TestLifecycle : Lifecycle(), LifecycleOwner {
        val registry: LifecycleRegistry = LifecycleRegistry.createUnsafe(this)
        val added = CountDownLatch(1)
        val removed = CountDownLatch(1)
        override val lifecycle: Lifecycle get() = this
        override val currentState: State get() = registry.currentState

        override fun addObserver(observer: LifecycleObserver) {
            requireMainThread()
            registry.addObserver(observer)
            added.countDown()
        }

        override fun removeObserver(observer: LifecycleObserver) {
            requireMainThread()
            registry.removeObserver(observer)
            removed.countDown()
        }

        private fun requireMainThread() {
            assertEquals(Looper.getMainLooper().thread, Thread.currentThread())
        }
    }

    private fun pumpMainUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000L
        while (!condition() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("timed out waiting for main thread", condition())
    }

    private class FakeSource(
        private val release: UpdateRelease?,
        private val payload: ByteArray = "apk".toByteArray(),
        private val releaseError: Exception? = null,
        private val downloadError: Exception? = null,
    ) : UpdateSource {
        var downloads = 0
        val downloadUrls = mutableListOf<String>()

        override suspend fun latestRelease(): UpdateRelease? {
            releaseError?.let { throw it }
            return release
        }

        override suspend fun download(url: String, destination: File) {
            downloads++
            downloadUrls += url
            downloadError?.let { throw it }
            destination.writeBytes(payload)
        }
    }

    private class FakeHttpURLConnection(
        url: String,
        private val code: Int = 200,
        private val location: String? = null,
        private val body: ByteArray = ByteArray(0),
        private val responseError: IOException? = null,
    ) : HttpURLConnection(URL(url)) {
        var disconnected = false
            private set
        val headers = mutableMapOf<String, String>()

        override fun connect() = Unit

        override fun disconnect() {
            disconnected = true
        }

        override fun usingProxy(): Boolean = false

        override fun setRequestProperty(key: String?, value: String?) {
            if (key != null) headers[key] = value ?: ""
        }

        override fun getResponseCode(): Int {
            responseError?.let { throw it }
            return code
        }

        override fun getHeaderField(name: String?): String? =
            if (name.equals("Location", ignoreCase = true)) location else null

        override fun getInputStream(): InputStream = ByteArrayInputStream(body)
    }
}

package com.countrycompass.app

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.core.content.FileProvider
import com.countrycompass.app.update.ApkInstaller
import com.countrycompass.app.update.AppUpdater
import com.countrycompass.app.update.AppVersion
import com.countrycompass.app.update.GitHubReleaseParser
import com.countrycompass.app.update.UpdateRelease
import com.countrycompass.app.update.UpdateResult
import com.countrycompass.app.update.UpdateSource
import kotlinx.coroutines.runBlocking
import org.junit.After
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
import java.io.File
import java.io.IOException
import java.nio.file.Files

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
        assertEquals(0, AppVersion.parse("0.1.0")!!.compareTo(AppVersion.parse("0.1.0")!!))
        assertNull(AppVersion.parse("latest"))
        assertNull(AppVersion.parse("0.1"))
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
    }

    @Test
    fun newerReleaseIsDownloadedAndHandedToTheInstaller() = runBlocking {
        val source = FakeSource(UpdateRelease("0.2.0", "https://example.test/app.apk"), "new apk".toByteArray())
        val dir = tempDir()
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
        assertEquals(File(dir, AppUpdater.APK_FILE_NAME), apk)
        assertEquals("new apk", apk!!.readText())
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
    fun installerOpensAndroidPackageInstallerWithAContentUri() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val apk = File(updatesDir, "test.apk").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val uri = Uri.parse("content://${context.packageName}.updates/updates/test.apk")

        assertTrue(ApkInstaller(context) { uri }.install(apk))

        val intent = shadowOf(context).nextStartedActivity
        assertNotNull(intent)
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(ApkInstaller.APK_MIME_TYPE, intent.type)
        assertEquals(uri, intent.data)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test
    fun updateFileProviderIsRegisteredForTheCacheDirectory() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val authority = "${context.packageName}.updates"
        val provider = context.packageManager.resolveContentProvider(
            authority,
            PackageManager.GET_META_DATA,
        )
        assertNotNull(provider)
        assertEquals(FileProvider::class.java.name, provider!!.name)
        assertFalse(provider.exported)
        assertTrue(provider.grantUriPermissions)
        assertNotNull(provider.metaData?.getInt("android.support.FILE_PROVIDER_PATHS"))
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
}

package com.countrycompass.app.update

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/** Wires the updater together for the running app. */
object AppUpdate {
    private const val RELEASE_APPLICATION_ID = "com.countrycompass.app"
    private const val TAG = "CountryCompassUpdate"

    /**
     * Updates are only installed by the published release app. Debug builds and worktree copies
     * have a different package or signing key, so Android would refuse to install over them.
     */
    fun isEnabled(context: Context): Boolean {
        if (context.packageName != RELEASE_APPLICATION_ID) return false
        val flags = context.applicationInfo?.flags ?: 0
        return (flags and ApplicationInfo.FLAG_DEBUGGABLE) == 0
    }

    fun currentVersion(context: Context): String = try {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        info.versionName ?: "0.0.0"
    } catch (e: Exception) {
        "0.0.0"
    }

    fun create(context: Context): AppUpdater {
        val version = currentVersion(context)
        val installer = ApkInstaller(context)
        return AppUpdater(
            currentVersion = version,
            source = HttpUpdateSource(userAgent = "CountryCompass/$version"),
            downloadDir = UpdateApkProvider.updateDir(context),
            install = { apk ->
                awaitForeground()
                installer.install(apk)
            },
        )
    }

    /** Runs at app start; failures are logged and never stop the atlas from opening. */
    suspend fun checkOnStart(context: Context): UpdateResult {
        if (!isEnabled(context)) return UpdateResult.UpToDate
        return runCheck(create(context))
    }

    internal suspend fun runCheck(updater: AppUpdater): UpdateResult {
        val result = try {
            updater.checkAndUpdate()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            UpdateResult.Failed(e.message ?: e::class.java.simpleName)
        }
        if (result is UpdateResult.Failed) Log.w(TAG, "Update check failed: ${result.reason}")
        return result
    }

    /** Android 10+ blocks activity launches from the background, so wait until the app is visible. */
    private suspend fun awaitForeground() {
        awaitForeground(ProcessLifecycleOwner.get().lifecycle)
    }

    internal suspend fun awaitForeground(lifecycle: Lifecycle) {
        withContext(Dispatchers.Main.immediate) {
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@withContext
            suspendCancellableCoroutine { continuation ->
                val mainHandler = Handler(Looper.getMainLooper())
                val observer = object : LifecycleEventObserver {
                    override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
                        if (source.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                            source.lifecycle.removeObserver(this)
                            if (continuation.isActive) continuation.resume(Unit)
                        }
                    }
                }
                continuation.invokeOnCancellation {
                    if (Looper.myLooper() == Looper.getMainLooper()) {
                        lifecycle.removeObserver(observer)
                    } else {
                        mainHandler.post { lifecycle.removeObserver(observer) }
                    }
                }
                lifecycle.addObserver(observer)
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                    lifecycle.removeObserver(observer)
                    if (continuation.isActive) continuation.resume(Unit)
                }
            }
        }
    }
}

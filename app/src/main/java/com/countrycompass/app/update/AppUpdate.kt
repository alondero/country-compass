package com.countrycompass.app.update

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import java.io.File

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
        return AppUpdater(
            currentVersion = version,
            source = HttpUpdateSource(userAgent = "CountryCompass/$version"),
            downloadDir = File(context.cacheDir, "updates"),
            install = ApkInstaller(context)::install,
        )
    }

    /** Runs at app start; failures are logged and never stop the atlas from opening. */
    suspend fun checkOnStart(context: Context): UpdateResult {
        if (!isEnabled(context)) return UpdateResult.UpToDate
        val result = try {
            create(context).checkAndUpdate()
        } catch (e: Exception) {
            UpdateResult.Failed(e.message ?: e::class.java.simpleName)
        }
        if (result is UpdateResult.Failed) Log.w(TAG, "Update check failed: ${result.reason}")
        return result
    }
}

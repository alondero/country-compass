package com.countrycompass.app.update

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.util.Log
import java.io.File

/** Hands a downloaded APK to Android's package installer for the user to confirm. */
class ApkInstaller(private val context: Context) {
    fun install(apk: File): Boolean {
        return try {
            val uri = UpdateApkProvider.uriForFile(context, apk)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, APK_MIME_TYPE)
                clipData = ClipData.newRawUri("Country Compass update", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.w("CountryCompassUpdate", "Could not open package installer", e)
            false
        }
    }

    companion object {
        const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    }
}

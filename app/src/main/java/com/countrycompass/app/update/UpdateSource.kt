package com.countrycompass.app.update

import java.io.File

/** A published release that carries an installable APK. */
data class UpdateRelease(
    val version: String,
    val apkUrl: String,
    val apkSize: Long = -1L,
)

/** Fetches release information and downloads an APK. Injected so the update flow can be tested. */
interface UpdateSource {
    suspend fun latestRelease(): UpdateRelease?

    suspend fun download(url: String, destination: File)
}

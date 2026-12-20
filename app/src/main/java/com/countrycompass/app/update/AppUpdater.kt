package com.countrycompass.app.update

import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

sealed interface UpdateResult {
    /** The installed version is the same as or newer than the latest release. */
    data object UpToDate : UpdateResult

    /** A newer APK was downloaded and Android's package installer was opened. */
    data class UpdateReady(val version: String) : UpdateResult

    /** The check or download failed; the app keeps working with its current version. */
    data class Failed(val reason: String) : UpdateResult
}

/** Checks for a newer release and downloads it when one exists. */
class AppUpdater(
    private val currentVersion: String,
    private val source: UpdateSource,
    private val downloadDir: File,
    private val install: suspend (File) -> Boolean,
) {
    suspend fun checkAndUpdate(): UpdateResult {
        val current = AppVersion.parse(currentVersion)
            ?: return UpdateResult.Failed("Unknown installed version '$currentVersion'")
        val release = try {
            source.latestRelease()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return UpdateResult.Failed(e.message ?: e::class.java.simpleName)
        } ?: return UpdateResult.Failed("No installable release found")
        val latest = AppVersion.parse(release.version)
            ?: return UpdateResult.Failed("Unreadable release version '${release.version}'")
        if (latest <= current) return UpdateResult.UpToDate

        val apk = File(downloadDir, APK_FILE_NAME)
        val partial = File(downloadDir, "$APK_FILE_NAME.part")
        return try {
            if (!downloadDir.exists() && !downloadDir.mkdirs()) {
                throw IOException("Could not create ${downloadDir.path}")
            }
            partial.delete()
            source.download(release.apkUrl, partial)
            if (!partial.isFile || partial.length() == 0L) {
                throw IOException("The downloaded update was empty")
            }
            if (release.apkSize > 0L && partial.length() != release.apkSize) {
                throw IOException(
                    "The downloaded update has ${partial.length()} bytes, expected ${release.apkSize}",
                )
            }
            Files.move(partial.toPath(), apk.toPath(), StandardCopyOption.REPLACE_EXISTING)
            if (install(apk)) {
                UpdateResult.UpdateReady(latest.toString())
            } else {
                UpdateResult.Failed("Could not open the package installer")
            }
        } catch (e: CancellationException) {
            partial.delete()
            throw e
        } catch (e: Exception) {
            partial.delete()
            UpdateResult.Failed(e.message ?: e::class.java.simpleName)
        }
    }

    companion object {
        const val APK_FILE_NAME = "country-compass-update.apk"
    }
}

package com.countrycompass.app.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Reads the parts of the GitHub release API response that the updater needs. */
object GitHubReleaseParser {
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class Release(
        @SerialName("tag_name") val tagName: String = "",
        val draft: Boolean = false,
        val prerelease: Boolean = false,
        val assets: List<Asset> = emptyList(),
    )

    @Serializable
    private data class Asset(
        val name: String = "",
        @SerialName("browser_download_url") val downloadUrl: String = "",
        val size: Long = 0L,
    )

    fun parse(body: String): UpdateRelease? {
        val release = try {
            json.decodeFromString(Release.serializer(), body)
        } catch (e: Exception) {
            return null
        }
        if (release.draft || release.prerelease) return null
        val version = release.tagName.trim().removePrefix("v").removePrefix("V")
        if (AppVersion.parse(version) == null) return null
        val apks = release.assets.filter {
            it.name.endsWith(".apk", ignoreCase = true) && it.downloadUrl.isNotBlank()
        }
        val asset = apks.firstOrNull { it.name == "country-compass-v$version.apk" }
            ?: apks.firstOrNull { it.name.startsWith("country-compass") }
            ?: apks.firstOrNull()
            ?: return null
        return UpdateRelease(version = version, apkUrl = asset.downloadUrl, apkSize = asset.size)
    }
}

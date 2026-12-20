package com.countrycompass.app.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** Talks to the GitHub releases API over HTTPS. */
class HttpUpdateSource(
    private val latestReleaseUrl: String = DEFAULT_RELEASE_URL,
    private val userAgent: String = "CountryCompass",
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 30_000,
    private val openConnection: (URL) -> HttpURLConnection = { url ->
        url.openConnection() as? HttpURLConnection ?: throw IOException("Unsupported URL: $url")
    },
) : UpdateSource {

    override suspend fun latestRelease(): UpdateRelease? = withContext(Dispatchers.IO) {
        val body = withResponse(latestReleaseUrl, ACCEPT_JSON) { input ->
            input.bufferedReader().use { it.readText() }
        }
        GitHubReleaseParser.parse(body)
    }

    override suspend fun download(url: String, destination: File): Unit = withContext(Dispatchers.IO) {
        withResponse(url, "application/octet-stream") { input ->
            destination.outputStream().use { output -> input.copyTo(output) }
        }
    }

    /**
     * Opens an HTTPS response, follows redirects, and always disconnects the connection.
     * Every hop must stay on HTTPS so an executable download cannot be downgraded.
     */
    private fun <T> withResponse(url: String, accept: String, block: (InputStream) -> T): T {
        var current = URL(url)
        repeat(MAX_REDIRECTS + 1) {
            if (!current.protocol.equals("https", ignoreCase = true)) {
                throw IOException("Refusing non-HTTPS URL: $current")
            }
            val connection = openConnection(current)
            try {
                connection.connectTimeout = connectTimeoutMs
                connection.readTimeout = readTimeoutMs
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("User-Agent", userAgent)
                connection.setRequestProperty("Accept", accept)
                val code = connection.responseCode
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location")
                    if (location.isNullOrBlank()) throw IOException("HTTP $code without Location")
                    current = URL(current, location)
                    return@repeat
                }
                if (code !in 200..299) throw IOException("HTTP $code from $current")
                return block(connection.inputStream)
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("Too many redirects for $url")
    }

    companion object {
        const val DEFAULT_RELEASE_URL =
            "https://api.github.com/repos/alondero/country-compass/releases/latest"
        private const val ACCEPT_JSON = "application/vnd.github+json"
        private const val MAX_REDIRECTS = 5
    }
}

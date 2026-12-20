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
) : UpdateSource {

    override suspend fun latestRelease(): UpdateRelease? = withContext(Dispatchers.IO) {
        val body = open(latestReleaseUrl, ACCEPT_JSON).bufferedReader().use { it.readText() }
        GitHubReleaseParser.parse(body)
    }

    override suspend fun download(url: String, destination: File): Unit = withContext(Dispatchers.IO) {
        open(url, "application/octet-stream").use { input ->
            destination.outputStream().use { output -> input.copyTo(output) }
        }
    }

    /** Opens a response stream, following GitHub's redirect to its asset storage. */
    private fun open(url: String, accept: String): InputStream {
        var current = URL(url)
        repeat(MAX_REDIRECTS + 1) {
            val connection = (current.openConnection() as HttpURLConnection).apply {
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", accept)
            }
            val code = connection.responseCode
            if (code in 300..399) {
                val location = connection.getHeaderField("Location")
                connection.disconnect()
                if (location.isNullOrBlank()) throw IOException("HTTP $code without Location")
                current = URL(current, location)
                return@repeat
            }
            if (code !in 200..299) {
                connection.disconnect()
                throw IOException("HTTP $code from $current")
            }
            return connection.inputStream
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

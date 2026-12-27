package com.simshift.autosim.domain

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * Parses latitude/longitude pairs from raw text, geo: URIs, or Google Maps URLs, including:
 * - "19.3542, -99.2118"
 * - "geo:19.3542,-99.2118?q=..."
 * - "https://www.google.com/maps/@19.3542,-99.2118,17z"
 * - "https://www.google.com/maps/place/.../data=!3d19.3542!4d-99.2118"
 * - "https://maps.google.com/?q=19.3542,-99.2118"
 * - Short links "https://maps.app.goo.gl/..." resolved via HTTP redirect.
 */
object CoordinateParser {
    private val bang3d4dRegex = Regex("""!3d(-?\d{1,2}\.\d+)!4d(-?\d{1,3}\.\d+)""")
    private val pairRegex = Regex("""(-?\d{1,2}\.\d+)\s*,\s*(-?\d{1,3}\.\d+)""")
    private val urlRegex = Regex("""https?://[^\s]+""", RegexOption.IGNORE_CASE)

    fun parse(input: String): Pair<Double, Double>? {
        val trimmed = input.trim()
        // Prefer exact pin coordinates (!3d...!4d...) over viewport center (@lat,lon) when present in Google Maps URLs
        bang3d4dRegex.find(trimmed)?.let { match ->
            val lat = match.groupValues[1].toDoubleOrNull()
            val lon = match.groupValues[2].toDoubleOrNull()
            if (lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0) {
                return lat to lon
            }
        }
        val match = pairRegex.find(trimmed) ?: return null
        val lat = match.groupValues[1].toDoubleOrNull() ?: return null
        val lon = match.groupValues[2].toDoubleOrNull() ?: return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        return lat to lon
    }

    /**
     * Resolves coordinates from shared text or short Google Maps links (maps.app.goo.gl / goo.gl/maps).
     */
    suspend fun resolveFromTextOrLink(
        rawText: String,
        geocodeFallback: (suspend (String) -> Pair<Double, Double>?)? = null
    ): Pair<Double, Double>? = withContext(Dispatchers.IO) {
        parse(rawText)?.let { return@withContext it }

        val urlStr = urlRegex.find(rawText)?.value
        if (urlStr != null) {
            val expanded = followRedirects(urlStr)
            if (expanded != null) {
                parse(expanded)?.let { return@withContext it }
            }
        }

        // Last resort: try geocoding the non-URL portion (e.g. shared place name/address from Google Maps)
        val cleanedAddress = rawText.replace(urlRegex, "").trim()
        if (cleanedAddress.length >= 4 && geocodeFallback != null) {
            geocodeFallback(cleanedAddress)?.let { return@withContext it }
        }
        null
    }

    private fun followRedirects(startUrl: String, maxHops: Int = 5): String? {
        var current = startUrl
        repeat(maxHops) {
            val conn = runCatching {
                (URL(current).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    requestMethod = "GET"
                    connectTimeout = 6_000
                    readTimeout = 6_000
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Android) SimShift")
                }
            }.getOrNull() ?: return current

            try {
                val code = conn.responseCode
                val location = conn.getHeaderField("Location")
                if (code in 300..399 && !location.isNullOrBlank()) {
                    current = if (location.startsWith("http", ignoreCase = true)) {
                        location
                    } else {
                        URL(URL(current), location).toString()
                    }
                    if (parse(current) != null) return current
                } else {
                    return current
                }
            } catch (_: Exception) {
                return current
            } finally {
                conn.disconnect()
            }
        }
        return current
    }
}

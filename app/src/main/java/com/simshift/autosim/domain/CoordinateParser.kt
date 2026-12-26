package com.simshift.autosim.domain

/**
 * Parses latitude/longitude pairs from raw text or Google Maps URLs, e.g.:
 * - "19.3542, -99.2118"
 * - "https://www.google.com/maps/@19.3542,-99.2118,17z"
 * - "https://maps.google.com/?q=19.3542,-99.2118"
 */
object CoordinateParser {
    private val pairRegex = Regex("""(-?\d{1,2}\.\d+)\s*,\s*(-?\d{1,3}\.\d+)""")

    fun parse(input: String): Pair<Double, Double>? {
        val match = pairRegex.find(input.trim()) ?: return null
        val lat = match.groupValues[1].toDoubleOrNull() ?: return null
        val lon = match.groupValues[2].toDoubleOrNull() ?: return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        return lat to lon
    }
}

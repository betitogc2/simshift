package com.simshift.autosim.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CoordinateParserTest {

    @Test
    fun parsesPlainLatLonPair() {
        val result = CoordinateParser.parse("19.3542, -99.2118")
        assertNotNull(result)
        assertEquals(19.3542, result!!.first, 0.00001)
        assertEquals(-99.2118, result.second, 0.00001)
    }

    @Test
    fun parsesGoogleMapsAtUrl() {
        val result = CoordinateParser.parse("https://www.google.com/maps/@19.354215,-99.211834,17z")
        assertNotNull(result)
        assertEquals(19.354215, result!!.first, 0.00001)
        assertEquals(-99.211834, result.second, 0.00001)
    }

    @Test
    fun rejectsOutOfRangeCoordinates() {
        assertNull(CoordinateParser.parse("95.1234, -99.2118"))
        assertNull(CoordinateParser.parse("19.3542, 200.1234"))
        assertNull(CoordinateParser.parse("sin coordenadas"))
    }
}

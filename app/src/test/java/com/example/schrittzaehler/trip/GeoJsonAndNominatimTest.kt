package com.example.schrittzaehler.trip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringReader

class GeoJsonAndNominatimTest {
    @Test
    fun linesWritesLonLatOrder() {
        val s = GeoJson.lines(listOf(doubleArrayOf(53.5, 9.9, 52.5, 13.4)))
        assertTrue(s.contains("[[9.9,53.5],[13.4,52.5]]"))
    }

    @Test
    fun emptyOrDegenerateInputGivesEmptyCollection() {
        assertEquals(GeoJson.EMPTY, GeoJson.lines(emptyList()))
        assertEquals(GeoJson.EMPTY, GeoJson.lines(listOf(doubleArrayOf(1.0, 2.0))))
        assertEquals(GeoJson.EMPTY, GeoJson.point(null))
    }

    @Test
    fun pointAndMultipleParts() {
        assertTrue(GeoJson.point(GeoPoint(1.5, 2.5)).contains("[2.5,1.5]"))
        val s = GeoJson.lines(listOf(doubleArrayOf(0.0, 0.0, 0.0, 1.0), doubleArrayOf(1.0, 1.0, 1.0, 2.0)))
        assertTrue(s.contains("],["))
    }

    @Test
    fun parsesSearchResultsWithStringCoordinates() {
        val json = """[{"place_id":1,"lat":"53.5503","lon":"10.0006","name":"Hamburg","display_name":"Hamburg, Deutschland",
            "address":{"city":"Hamburg","country":"Deutschland","country_code":"de","ISO3166-2-lvl4":"DE-HH"}},
            {"lat":"abc","lon":"1","display_name":"kaputt"},
            {"lat":"95","lon":"1","display_name":"außerhalb"}]"""
        val r = NominatimParser.parseSearch(StringReader(json))
        assertEquals(1, r.size)
        assertEquals("Hamburg", r[0].title)
        assertEquals("Deutschland", r[0].subtitle)
        assertEquals(10.0006, r[0].point.lon, 1e-9)
        assertEquals("de", r[0].countryCode)
    }

    @Test
    fun searchOnEmptyOrWrongShapeGivesEmptyList() {
        assertTrue(NominatimParser.parseSearch(StringReader("[]")).isEmpty())
        assertTrue(NominatimParser.parseSearch(StringReader("""{"error":"x"}""")).isEmpty())
    }

    @Test
    fun parsesReverseWithTownFallback() {
        val json = """{"lat":"53.7","lon":"8.7","display_name":"x","address":{"town":"Geestland","state":"Niedersachsen","country":"Deutschland","country_code":"DE"}}"""
        val p = NominatimParser.parseReverse(StringReader(json))!!
        assertEquals("Geestland", p.city)
        assertEquals("de", p.countryCode)
        assertTrue(p.resolved)
    }

    @Test
    fun reverseInOceanIsNullNotException() {
        assertNull(NominatimParser.parseReverse(StringReader("""{"error":"Unable to geocode"}""")))
    }
}

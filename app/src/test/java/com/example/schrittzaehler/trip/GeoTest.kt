package com.example.schrittzaehler.trip

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GeoTest {
    @Test
    fun haversineHamburgBerlinIsAbout255Km() {
        val d = Geo.haversine(53.5511, 9.9937, 52.52, 13.405)
        assertEquals(255_000.0, d, 3_000.0)
    }

    @Test
    fun haversineOfSamePointIsZero() {
        assertEquals(0.0, Geo.haversine(10.0, 20.0, 10.0, 20.0), 1e-9)
    }

    @Test
    fun decodesTheWellKnownReferencePolyline() {
        // Referenzbeispiel der Polyline-Spezifikation (Genauigkeit 1e5)
        val p = Polyline.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@", 1e5)
        assertArrayEquals(doubleArrayOf(38.5, -120.2, 40.7, -120.95, 43.252, -126.453), p, 1e-9)
    }

    @Test
    fun polylineRoundTripAtPrecision6() {
        val pts = doubleArrayOf(53.551114, 9.993674, 52.520001, 13.405003, -33.868801, 151.209295, 0.0, -179.999999)
        assertArrayEquals(pts, Polyline.decode(Polyline.encode(pts)), 1e-9)
    }

    @Test
    fun truncatedPolylineIsRejected() {
        val ok = Polyline.encode(doubleArrayOf(1.0, 2.0, 3.0, 4.0))
        try {
            Polyline.decode(ok.dropLast(1))
            fail("erwartet IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(true)
        }
    }

    @Test
    fun thinKeepsEndpointsAndDropsCloseNeighbours() {
        val c = TestRoutes.equator(points = 101, stepDeg = 0.0001) // ca. 11 m Abstand
        val t = Geo.thin(c, 100.0)
        assertTrue(t.size < c.size)
        assertEquals(c[0], t[0], 0.0); assertEquals(c[1], t[1], 0.0)
        assertEquals(c[c.size - 2], t[t.size - 2], 0.0); assertEquals(c[c.size - 1], t[t.size - 1], 0.0)
    }

    @Test
    fun thinWithZeroToleranceKeepsEverything() {
        val c = TestRoutes.equator()
        assertEquals(c.size, Geo.thin(c, 0.0).size)
    }
}

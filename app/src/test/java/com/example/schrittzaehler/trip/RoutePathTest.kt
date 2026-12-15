package com.example.schrittzaehler.trip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutePathTest {
    private val total = TestRoutes.path().totalMeters

    @Test
    fun totalLengthMatchesGeometry() {
        assertEquals(total, TestRoutes.path().totalMeters, 1.0)
    }

    @Test
    fun pointAtInterpolatesAlongTheLine() {
        val p = TestRoutes.path()
        assertEquals(0.0, p.pointAt(0.0).lon, 1e-9)
        assertEquals(0.05, p.pointAt(total / 2).lon, 1e-4)
        assertEquals(0.1, p.pointAt(total).lon, 1e-9)
        assertEquals(0.1, p.pointAt(total * 5).lon, 1e-9)   // über das Ende hinaus: Zielpunkt
        assertEquals(0.0, p.pointAt(-10.0).lon, 1e-9)        // vor dem Anfang: Startpunkt
    }

    @Test
    fun trailEndsExactlyAtCurrentPositionAndNeverBeyond() {
        val p = TestRoutes.path()
        val m = 4_321.0
        val parts = p.trail(m)
        assertEquals(1, parts.size)
        val c = parts[0].coords
        val here = p.pointAt(m)
        assertEquals(here.lon, c[c.size - 1], 1e-9)
        // kein Punkt der Spur liegt hinter der Position -> zukünftige Abschnitte werden nie geliefert
        for (i in 1 until c.size step 2) assertTrue(c[i] <= here.lon + 1e-12)
    }

    @Test
    fun trailWithoutProgressIsEmpty() {
        assertTrue(TestRoutes.path().trail(0.0).isEmpty())
    }

    @Test
    fun trailIsSplitAtFerrySpans() {
        val p = TestRoutes.path(ferries = listOf(Span(3_000.0, 6_000.0)))
        val parts = p.trail(8_000.0)
        assertEquals(listOf(false, true, false), parts.map { it.ferry })
        // Fähre endet bei 6 000 m und das Ende der Spur liegt bei 8 000 m
        assertEquals(p.pointAt(8_000.0).lon, parts.last().coords.last(), 1e-9)
        assertEquals(p.pointAt(6_000.0).lon, parts[2].coords[1], 1e-9)
    }

    @Test
    fun trailStoppingInsideFerryContainsOnlyTheTraveledFerryPart() {
        val p = TestRoutes.path(ferries = listOf(Span(3_000.0, 6_000.0)))
        val parts = p.trail(4_000.0)
        assertEquals(listOf(false, true), parts.map { it.ferry })
        assertEquals(p.pointAt(4_000.0).lon, parts.last().coords.last(), 1e-9)
    }

    @Test
    fun ferrySpansAreClippedMergedAndAccounted() {
        val p = TestRoutes.path(ferries = listOf(Span(5_000.0, 6_000.0), Span(1_000.0, 2_000.0), Span(5_500.0, 99_999.0)))
        assertEquals(2, p.ferrySpans.size)
        assertEquals(1_000.0, p.ferrySpans[0].startM, 1e-9)
        assertEquals(2_000.0, p.ferrySpans[0].endM, 1e-9)
        assertEquals(5_000.0, p.ferrySpans[1].startM, 1e-9)
        assertEquals(total, p.ferrySpans[1].endM, 1e-9)     // auf Routenende begrenzt
        assertEquals(1_000.0 + (total - 5_000.0), p.ferryMeters, 1e-6)
        assertEquals(4_000.0, p.walkableMeters, 1e-6 + 0.0) // 1 000..5 000 m
    }

    @Test
    fun walkableRemainingExcludesFerry() {
        val p = TestRoutes.path(ferries = listOf(Span(4_000.0, 7_000.0)))
        assertEquals(total - 3_000.0, p.walkableMeters, 1e-6)
        assertEquals(total - 1_000.0 - 3_000.0, p.walkableRemaining(1_000.0), 1e-6)
        assertEquals(total - 8_000.0, p.walkableRemaining(8_000.0), 1e-6)
    }

    @Test
    fun streetNameLookup() {
        val p = TestRoutes.path(
            ferries = listOf(Span(4_000.0, 5_000.0)),
            streets = listOf(StreetSpan(0.0, "Hauptstraße"), StreetSpan(2_000.0, "Waldweg"), StreetSpan(5_000.0, "Am Hafen")),
        )
        assertEquals("Hauptstraße", p.streetAt(10.0))
        assertEquals("Waldweg", p.streetAt(2_000.0))
        assertEquals("Waldweg", p.streetAt(3_999.0))
        assertNull(p.streetAt(4_500.0)) // Fähre
        assertEquals("Am Hafen", p.streetAt(9_000.0))
        assertFalse(p.isFerryAt(5_000.0))
        assertTrue(p.isFerryAt(4_000.0))
    }
}

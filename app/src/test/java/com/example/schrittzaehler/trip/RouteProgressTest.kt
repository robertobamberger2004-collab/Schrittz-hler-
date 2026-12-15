package com.example.schrittzaehler.trip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteProgressTest {
    private val route = TestRoutes.path()
    private val total = route.totalMeters

    @Test
    fun partialAdvanceUsesExactlyTheAvailableMeters() {
        val r = RouteProgress.advance(route, 0.0, 1_000.0)
        assertEquals(1_000.0, r.newProgressM, 1e-6)
        assertEquals(1_000.0, r.usedMeters, 1e-6)
        assertFalse(r.arrived)
    }

    @Test
    fun surplusStepsAtArrivalAreNotConsumed() {
        val r = RouteProgress.advance(route, 0.0, 20_000.0)
        assertTrue(r.arrived)
        assertEquals(total, r.newProgressM, 1e-6)
        assertEquals(total, r.usedMeters, 1e-6)
        // Rest bleibt im Guthaben und steht für die nächste Reise bereit
        assertEquals(20_000.0 - total, 20_000.0 - r.usedMeters, 1e-6)
        assertTrue(20_000.0 - r.usedMeters > 8_000.0)
    }

    @Test
    fun advancingInPiecesEqualsAdvancingAtOnce() {
        val once = RouteProgress.advance(route, 0.0, 7_777.0)
        var pos = 0.0
        var used = 0.0
        for (chunk in listOf(1_000.0, 2_345.5, 0.0, 4_431.5)) {
            val r = RouteProgress.advance(route, pos, chunk)
            pos = r.newProgressM; used += r.usedMeters
        }
        assertEquals(once.newProgressM, pos, 1e-6)
        assertEquals(once.usedMeters, used, 1e-6)
    }

    @Test
    fun noDoubleCountingAcrossManySmallAdvances() {
        var pos = 0.0
        var credited = 0.0
        var consumed = 0.0
        repeat(2_000) {
            credited += 7.5            // 10 Schritte à 0,75 m
            val r = RouteProgress.advance(route, pos, credited - consumed)
            pos = r.newProgressM; consumed += r.usedMeters
        }
        // 15 000 m gutgeschrieben, Route nur 11 119,5 m lang
        assertTrue(pos >= total - 1e-6)
        assertEquals(total, consumed, 1e-6)
        assertEquals(15_000.0 - total, credited - consumed, 1e-6)
    }

    @Test
    fun ferryIsCrossedForFreeAndPositionNeverRestsInsideIt() {
        val p = TestRoutes.path(ferries = listOf(Span(4_000.0, 7_000.0)))
        val r = RouteProgress.advance(p, 0.0, 5_000.0)
        assertEquals(8_000.0, r.newProgressM, 1e-6)  // 4 000 gehen, 3 000 Fähre, 1 000 gehen
        assertEquals(5_000.0, r.usedMeters, 1e-6)
    }

    @Test
    fun reachingFerryStartExactlyJumpsAcrossImmediately() {
        val p = TestRoutes.path(ferries = listOf(Span(4_000.0, 7_000.0)))
        val r = RouteProgress.advance(p, 0.0, 4_000.0)
        assertEquals(7_000.0, r.newProgressM, 1e-6)
        assertEquals(4_000.0, r.usedMeters, 1e-6)
        assertFalse(p.isFerryAt(r.newProgressM))
    }

    @Test
    fun startingInsideFerryContinuesAfterIt() {
        val p = TestRoutes.path(ferries = listOf(Span(4_000.0, 7_000.0)))
        val r = RouteProgress.advance(p, 5_000.0, 100.0)
        assertEquals(7_100.0, r.newProgressM, 1e-6)
        assertEquals(100.0, r.usedMeters, 1e-6)
    }

    @Test
    fun totalWalkingCostEqualsWalkableMeters() {
        val p = TestRoutes.path(ferries = listOf(Span(1_000.0, 2_500.0), Span(6_000.0, 7_000.0)))
        val r = RouteProgress.advance(p, 0.0, 1e9)
        assertTrue(r.arrived)
        assertEquals(p.walkableMeters, r.usedMeters, 1e-6)
    }

    @Test
    fun zeroAvailableDoesNotMove() {
        val r = RouteProgress.advance(route, 2_000.0, 0.0)
        assertEquals(2_000.0, r.newProgressM, 1e-9)
        assertEquals(0.0, r.usedMeters, 1e-9)
        assertFalse(r.arrived)
    }

    @Test
    fun alreadyArrivedStaysArrivedWithoutConsuming() {
        val r = RouteProgress.advance(route, total, 500.0)
        assertTrue(r.arrived)
        assertEquals(0.0, r.usedMeters, 1e-9)
    }
}

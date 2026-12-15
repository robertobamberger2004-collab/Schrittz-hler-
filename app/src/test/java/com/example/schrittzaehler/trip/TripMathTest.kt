package com.example.schrittzaehler.trip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class TripMathTest {
    private val today = LocalDate.of(2026, 12, 15)

    @Test
    fun averageUsesCompleteDaysBeforeToday() {
        val daily = (1L..10L).associate { today.minusDays(it) to 5_000.0 } + (today to 99_999.0)
        assertEquals(5_000.0, EtaEstimator.avgMetersPerDay(daily, today.minusDays(10), today)!!, 1e-9)
    }

    @Test
    fun averageCountsInactiveDaysAsZero() {
        val daily = mapOf(today.minusDays(1) to 6_000.0)
        assertEquals(3_000.0, EtaEstimator.avgMetersPerDay(daily, today.minusDays(2), today)!!, 1e-9)
    }

    @Test
    fun averageIsLimitedToTheLast14Days() {
        val daily = (15L..100L).associate { today.minusDays(it) to 50_000.0 } + (1L..14L).associate { today.minusDays(it) to 2_000.0 }
        assertEquals(2_000.0, EtaEstimator.avgMetersPerDay(daily, today.minusDays(100), today)!!, 1e-9)
    }

    @Test
    fun onTheFirstDayTodaysValueIsUsed() {
        assertEquals(3_000.0, EtaEstimator.avgMetersPerDay(mapOf(today to 3_000.0), today, today)!!, 1e-9)
        assertNull(EtaEstimator.avgMetersPerDay(emptyMap(), today, today))
    }

    @Test
    fun noActivityMeansNoEta() {
        assertNull(EtaEstimator.avgMetersPerDay(emptyMap(), today.minusDays(5), today))
        assertNull(EtaEstimator.eta(10_000.0, null, today))
        assertNull(EtaEstimator.eta(10_000.0, 0.0, today))
    }

    @Test
    fun etaRoundsUpToWholeDays() {
        assertEquals(today.plusDays(10), EtaEstimator.eta(50_000.0, 5_000.0, today))
        assertEquals(today.plusDays(11), EtaEstimator.eta(50_001.0, 5_000.0, today))
        assertEquals(today, EtaEstimator.eta(0.0, null, today))
    }

    @Test
    fun absurdlyFarEtaIsNotReported() {
        assertNull(EtaEstimator.eta(1e12, 1.0, today))
    }

    @Test
    fun placeStatsIgnoreUnresolvedAndDuplicates() {
        val v = listOf(
            VisitedPlace("Hamburg", "Deutschland", "de", true),
            VisitedPlace("Hamburg", "Deutschland", "de", true),
            VisitedPlace("Berlin", "Deutschland", "de", true),
            VisitedPlace(null, null, null, false),
            VisitedPlace("Paris", "Frankreich", "fr", true),
            VisitedPlace("Paris", "Vereinigte Staaten", "us", true),
            VisitedPlace(null, "Polen", "pl", true),
        )
        assertEquals(listOf("Deutschland", "Frankreich", "Vereinigte Staaten", "Polen"), PlaceStats.countries(v))
        assertEquals(listOf("Hamburg", "Berlin", "Paris", "Paris"), PlaceStats.cities(v))
    }
}

package com.example.schrittzaehler.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class StepAccumulatorTest {

    private val day = LocalDate.of(2026, 12, 15)
    private val sec = 1_000_000_000L

    private fun reading(
        counter: Long,
        tsSec: Long,
        boot: Int = 7,
        wallSec: Long = 1_000_000L + tsSec,
    ) = Reading(counter, tsSec * sec, boot, wallSec * 1000, day)

    private fun stateAfter(counter: Long, tsSec: Long, boot: Int = 7) =
        StepAccumulator.apply(TrackerState(), reading(counter, tsSec, boot)).newState

    @Test
    fun firstReadingOnlySetsBaselineAndCountsNothing() {
        val r = StepAccumulator.apply(TrackerState(), reading(48_210, 100))
        assertEquals(AccumulationKind.BASELINE_SET, r.kind)
        assertEquals(0L, r.addedSteps)
        assertEquals(48_210L, r.newState.lastCounter)
    }

    @Test
    fun growingCounterAddsDelta() {
        val s = stateAfter(1_000, 10)
        val r = StepAccumulator.apply(s, reading(1_137, 20))
        assertEquals(AccumulationKind.DELTA, r.kind)
        assertEquals(137L, r.addedSteps)
        assertEquals(1_137L, r.newState.lastCounter)
    }

    @Test
    fun sameCounterAddsNothingButRefreshesTimestamp() {
        val s = stateAfter(1_000, 10)
        val r = StepAccumulator.apply(s, reading(1_000, 30))
        assertEquals(AccumulationKind.UNCHANGED, r.kind)
        assertEquals(0L, r.addedSteps)
        assertEquals(30 * sec, r.newState.lastTimestampNanos)
    }

    @Test
    fun differentBootIdCountsWholeCounterEvenIfHigherThanBefore() {
        // Vor dem Neustart 1000; nach dem Neustart schon 5000 Schritte gelaufen (kein "kleiner als vorher").
        val s = stateAfter(1_000, 5_000, boot = 7)
        val r = StepAccumulator.apply(s, reading(5_000, 60, boot = 8))
        assertEquals(AccumulationKind.REBOOT, r.kind)
        assertEquals(5_000L, r.addedSteps)
        assertEquals(8, r.newState.bootId)
    }

    @Test
    fun afterRebootNextDeltaIsRelativeToNewBaseline() {
        val s = stateAfter(1_000, 5_000, boot = 7)
        val afterReboot = StepAccumulator.apply(s, reading(300, 60, boot = 8)).newState
        val r = StepAccumulator.apply(afterReboot, reading(350, 90, boot = 8))
        assertEquals(AccumulationKind.DELTA, r.kind)
        assertEquals(50L, r.addedSteps)
    }

    @Test
    fun staleOlderSampleInSameBootIsIgnoredAndStateKept() {
        val s = stateAfter(1_200, 100)
        val r = StepAccumulator.apply(s, reading(1_150, 90)) // älterer Zeitstempel, kleinerer Zähler
        assertEquals(AccumulationKind.STALE, r.kind)
        assertEquals(0L, r.addedSteps)
        assertEquals(s, r.newState)
    }

    @Test
    fun counterDropInSameBootWithNewerTimestampIsSensorReset() {
        val s = stateAfter(9_000, 100)
        val r = StepAccumulator.apply(s, reading(40, 200))
        assertEquals(AccumulationKind.SENSOR_RESET, r.kind)
        assertEquals(40L, r.addedSteps)
    }

    @Test
    fun unknownBootIdWithSmallGapAndOlderTimestampIsStale() {
        val s = StepAccumulator.apply(TrackerState(), reading(500, 100, boot = UNKNOWN_BOOT)).newState
        val r = StepAccumulator.apply(s, reading(480, 95, boot = UNKNOWN_BOOT, wallSec = 1_000_000L + 101))
        assertEquals(AccumulationKind.STALE, r.kind)
        assertEquals(0L, r.addedSteps)
    }

    @Test
    fun unknownBootIdWithLargeGapAndOlderTimestampIsReboot() {
        val s = StepAccumulator.apply(TrackerState(), reading(500, 5_000, boot = UNKNOWN_BOOT)).newState
        val r = StepAccumulator.apply(s, reading(120, 60, boot = UNKNOWN_BOOT, wallSec = 1_000_000L + 5_000 + 600))
        assertEquals(AccumulationKind.REBOOT, r.kind)
        assertEquals(120L, r.addedSteps)
    }

    @Test
    fun negativeRawValueIsIgnored() {
        val s = stateAfter(1_000, 10)
        val r = StepAccumulator.apply(s, reading(-1, 20))
        assertEquals(AccumulationKind.UNCHANGED, r.kind)
        assertEquals(0L, r.addedSteps)
        assertEquals(s, r.newState)
    }

    @Test
    fun emptyStateHasNoBaseline() {
        assertNull(TrackerState().lastCounter)
    }
}

package com.example.schrittzaehler.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DashboardModelTest {

    private val today = LocalDate.of(2026, 12, 15)
    private fun ago(n: Long) = today.minusDays(n)

    @Test
    fun strideAndDistanceDeriveFromHeight() {
        assertEquals(72.45, DashboardModel.strideCm(175), 1e-9)
        assertEquals(7.245, DashboardModel.distanceKm(10_000, 175), 1e-9)
        assertTrue(DashboardModel.distanceKm(10_000, 190) > DashboardModel.distanceKm(10_000, 160))
    }

    @Test
    fun caloriesFollowDistanceTimesWeightTimesHalfKcal() {
        // 10.000 Schritte, 175 cm -> 7,245 km; 70 kg * 7,245 km * 0,5 = 253,6 -> 254
        assertEquals(254, DashboardModel.kcal(10_000, 175, 70))
        // doppeltes Gewicht = doppelter Verbrauch (bis auf Rundung)
        assertEquals(507, DashboardModel.kcal(10_000, 175, 140))
        assertEquals(0, DashboardModel.kcal(0, 175, 70))
    }

    @Test
    fun heavierOrTallerPersonBurnsMore() {
        assertTrue(DashboardModel.kcal(8_000, 175, 90) > DashboardModel.kcal(8_000, 175, 60))
        assertTrue(DashboardModel.kcal(8_000, 190, 75) > DashboardModel.kcal(8_000, 160, 75))
    }

    @Test
    fun uiStateUsesWeightAndHeightFromSettings() {
        val light = DashboardModel.build(today, mapOf(today to 10_000), UserSettings(heightCm = 175, weightKg = 60))
        val heavy = DashboardModel.build(today, mapOf(today to 10_000), UserSettings(heightCm = 175, weightKg = 100))
        assertTrue(heavy.kcal > light.kcal)
        assertEquals(light.distanceKm, heavy.distanceKm, 1e-9)
    }

    @Test
    fun streakCountsTodayOnlyWhenGoalReached() {
        val data = mapOf(today to 10_500, ago(1) to 10_000, ago(2) to 12_000, ago(3) to 3_000)
        assertEquals(3, DashboardModel.streak(today, data, 10_000))
    }

    @Test
    fun streakStartsYesterdayWhileTodayIsStillInProgress() {
        val data = mapOf(today to 2_000, ago(1) to 10_000, ago(2) to 12_000, ago(3) to 3_000)
        assertEquals(2, DashboardModel.streak(today, data, 10_000))
    }

    @Test
    fun streakIsZeroWithoutYesterdayAndToday() {
        val data = mapOf(today to 100, ago(2) to 20_000)
        assertEquals(0, DashboardModel.streak(today, data, 10_000))
    }

    @Test
    fun streakIsCappedByHistoryWindow() {
        val data = (0L until 200L).associate { today.minusDays(it) to 20_000 }
        assertEquals(HISTORY_DAYS, DashboardModel.streak(today, data, 10_000))
    }

    @Test
    fun average7ExcludesTodayAndIgnoresDaysBeforeFirstRecord() {
        val data = mapOf(ago(3) to 6_000, ago(2) to 8_000, ago(1) to 10_000, today to 99_999)
        assertEquals(8_000, DashboardModel.average7(today, data))
    }

    @Test
    fun average7CountsGapDaysAfterFirstRecordAsZero() {
        val data = mapOf(ago(3) to 9_000, ago(1) to 9_000) // ago(2) fehlt
        assertEquals(6_000, DashboardModel.average7(today, data))
    }

    @Test
    fun average7IsZeroWithoutHistory() {
        assertEquals(0, DashboardModel.average7(today, emptyMap()))
        assertEquals(0, DashboardModel.average7(today, mapOf(today to 500)))
    }

    @Test
    fun weekHasSevenDaysEndingTodayWithZeroFill() {
        val state = DashboardModel.build(today, mapOf(today to 4_000, ago(2) to 11_000), UserSettings())
        assertEquals(7, state.week.size)
        assertEquals(today, state.week.last().date)
        assertTrue(state.week.last().isToday)
        assertEquals(today.minusDays(6), state.week.first().date)
        assertEquals(0, state.week[0].steps)
        assertTrue(state.week[4].goalReached) // ago(2)
        assertFalse(state.week.last().goalReached)
    }

    @Test
    fun bestDayIsMaximum() {
        val state = DashboardModel.build(today, mapOf(ago(5) to 15_000, ago(1) to 8_000), UserSettings())
        assertEquals(15_000, state.bestSteps)
        assertEquals(ago(5), state.bestDate)
    }

    @Test
    fun emptyDataGivesZeroState() {
        val state = DashboardModel.build(today, emptyMap(), UserSettings())
        assertEquals(0, state.steps)
        assertEquals(0f, state.progress, 0f)
        assertEquals(0, state.streakDays)
        assertNull(state.bestDate)
        assertFalse(state.goalReached)
    }

    @Test
    fun progressCanExceedOneAndGoalReachedFlips() {
        val state = DashboardModel.build(today, mapOf(today to 15_000), UserSettings(dailyGoal = 10_000))
        assertEquals(1.5f, state.progress, 1e-6f)
        assertTrue(state.goalReached)
    }

    @Test
    fun settingsAreClampedToSaneRanges() {
        val s = UserSettings(dailyGoal = 5, heightCm = 999, weightKg = 1).sanitized()
        assertEquals(UserSettings.MIN_GOAL, s.dailyGoal)
        assertEquals(UserSettings.MAX_HEIGHT_CM, s.heightCm)
        assertEquals(UserSettings.MIN_WEIGHT_KG, s.weightKg)
    }
}

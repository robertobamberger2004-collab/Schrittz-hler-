package com.example.schrittzaehler.core

import java.time.LocalDate
import kotlin.math.roundToInt

/** Wie viele Tage Verlauf geladen werden (Serie und Bestwert beziehen sich darauf). */
const val HISTORY_DAYS = 90

/** Grobe Schätzung: ca. 0,04 kcal pro Schritt bei 70 kg, linear mit dem Gewicht skaliert. */
const val KCAL_PER_STEP_AT_70KG = 0.04

data class UserSettings(
    val dailyGoal: Int = 10_000,
    val strideCm: Int = 75,
    val weightKg: Int = 70,
) {
    fun sanitized() = UserSettings(
        dailyGoal = dailyGoal.coerceIn(MIN_GOAL, MAX_GOAL),
        strideCm = strideCm.coerceIn(MIN_STRIDE_CM, MAX_STRIDE_CM),
        weightKg = weightKg.coerceIn(MIN_WEIGHT_KG, MAX_WEIGHT_KG),
    )

    companion object {
        const val MIN_GOAL = 1_000
        const val MAX_GOAL = 100_000
        const val MIN_STRIDE_CM = 30
        const val MAX_STRIDE_CM = 150
        const val MIN_WEIGHT_KG = 30
        const val MAX_WEIGHT_KG = 250
    }
}

data class DayBar(
    val date: LocalDate,
    val steps: Int,
    val goalReached: Boolean,
    val isToday: Boolean,
)

data class DashboardUiState(
    val today: LocalDate,
    val steps: Int,
    val goal: Int,
    val distanceKm: Double,
    val kcal: Int,
    /** Aufeinanderfolgende Tage mit erreichtem Ziel (heute zählt nur, wenn schon erreicht). */
    val streakDays: Int,
    /** Durchschnitt der bis zu 7 vollständigen Tage vor heute (nur ab erstem Datensatz). */
    val average7: Int,
    val bestSteps: Int,
    val bestDate: LocalDate?,
    val week: List<DayBar>,
) {
    /** Verhältnis Schritte/Ziel, kann > 1 sein. */
    val progress: Float get() = if (goal <= 0) 0f else (steps.toFloat() / goal).coerceAtLeast(0f)
    val goalReached: Boolean get() = steps >= goal
}

object DashboardModel {

    fun build(today: LocalDate, byDate: Map<LocalDate, Int>, settings: UserSettings): DashboardUiState {
        val s = settings.sanitized()
        val steps = byDate[today] ?: 0
        val best = byDate.maxByOrNull { it.value }
        return DashboardUiState(
            today = today,
            steps = steps,
            goal = s.dailyGoal,
            distanceKm = distanceKm(steps, s.strideCm),
            kcal = kcal(steps, s.weightKg),
            streakDays = streak(today, byDate, s.dailyGoal),
            average7 = average7(today, byDate),
            bestSteps = best?.value ?: 0,
            bestDate = best?.key,
            week = (6L downTo 0L).map { offset ->
                val d = today.minusDays(offset)
                val v = byDate[d] ?: 0
                DayBar(d, v, v >= s.dailyGoal, d == today)
            },
        )
    }

    fun distanceKm(steps: Int, strideCm: Int): Double = steps.toLong() * strideCm / 100_000.0

    fun kcal(steps: Int, weightKg: Int): Int =
        (steps * KCAL_PER_STEP_AT_70KG * weightKg / 70.0).roundToInt()

    fun streak(today: LocalDate, byDate: Map<LocalDate, Int>, goal: Int): Int {
        var day = if ((byDate[today] ?: 0) >= goal) today else today.minusDays(1)
        var count = 0
        while (count < HISTORY_DAYS && (byDate[day] ?: 0) >= goal) {
            count++
            day = day.minusDays(1)
        }
        return count
    }

    fun average7(today: LocalDate, byDate: Map<LocalDate, Int>): Int {
        val first = byDate.keys.minOrNull() ?: return 0
        val days = (1L..7L).map { today.minusDays(it) }.filter { !it.isBefore(first) }
        if (days.isEmpty()) return 0
        return (days.sumOf { (byDate[it] ?: 0).toLong() } / days.size.toDouble()).roundToInt()
    }
}

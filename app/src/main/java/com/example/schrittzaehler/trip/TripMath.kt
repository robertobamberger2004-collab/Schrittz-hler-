package com.example.schrittzaehler.trip

import java.time.LocalDate
import kotlin.math.ceil

/** Geschätzte Ankunft anhand der bisherigen Aktivität. */
object EtaEstimator {
    const val WINDOW_DAYS = 14L
    private const val MAX_DAYS = 36_500.0 // 100 Jahre: darüber ist eine Schätzung nicht mehr sinnvoll

    /**
     * Durchschnittliche Reisemeter pro Tag. Gezählt werden vollständige Tage bis gestern, höchstens
     * [WINDOW_DAYS], frühestens ab Reisebeginn (Tage ohne Eintrag zählen als 0).
     * Gibt es noch keinen vollständigen Tag, dient der heutige Wert (falls > 0).
     */
    fun avgMetersPerDay(daily: Map<LocalDate, Double>, tripStart: LocalDate, today: LocalDate): Double? {
        val windowStart = maxOf(tripStart, today.minusDays(WINDOW_DAYS))
        val days = java.time.temporal.ChronoUnit.DAYS.between(windowStart, today)
        if (days <= 0) {
            val t = daily[today] ?: 0.0
            return if (t > 0.0) t else null
        }
        var sum = 0.0
        var d = windowStart
        while (d.isBefore(today)) {
            sum += daily[d] ?: 0.0
            d = d.plusDays(1)
        }
        val avg = sum / days
        return if (avg > 0.0) avg else null
    }

    /** Ankunftsdatum oder null, wenn keine Aussage möglich ist (keine Aktivität / unrealistisch weit). */
    fun eta(remainingWalkableM: Double, avgPerDay: Double?, today: LocalDate): LocalDate? {
        if (remainingWalkableM <= 0.0) return today
        if (avgPerDay == null || avgPerDay <= 0.0) return null
        val days = ceil(remainingWalkableM / avgPerDay)
        if (days > MAX_DAYS) return null
        return today.plusDays(days.toLong())
    }
}

/** Ein besuchter Ort (Start, Wegpunkt oder Ankunft) für die Statistik. */
data class VisitedPlace(
    val city: String?,
    val country: String?,
    val countryCode: String?,
    val resolved: Boolean,
)

object PlaceStats {
    /** Eindeutige Länder (nach Ländercode, sonst Name). Nicht aufgelöste Orte werden ignoriert. */
    fun countries(visits: List<VisitedPlace>): List<String> =
        visits.filter { it.resolved && !it.country.isNullOrBlank() }
            .distinctBy { (it.countryCode ?: it.country!!).lowercase() }
            .map { it.country!! }

    /** Eindeutige Städte je Land (gleiche Namen in verschiedenen Ländern zählen getrennt). */
    fun cities(visits: List<VisitedPlace>): List<String> =
        visits.filter { it.resolved && !it.city.isNullOrBlank() }
            .distinctBy { it.city!!.lowercase() + "|" + (it.countryCode ?: it.country ?: "").lowercase() }
            .map { it.city!! }
}

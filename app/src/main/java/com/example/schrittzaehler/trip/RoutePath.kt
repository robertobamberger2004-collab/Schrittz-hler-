package com.example.schrittzaehler.trip

/** Abschnitt der Route in Metern ab Routenstart. */
data class Span(val startM: Double, val endM: Double) {
    val length: Double get() = endM - startM
}

/** Ab [startM] gilt der Straßenname [name] (bis zum nächsten Eintrag). */
data class StreetSpan(val startM: Double, val name: String)

/** Teil der zurückgelegten Strecke: zu Fuß oder per Fähre (nicht begehbar). */
class TrailPart(val ferry: Boolean, val coords: DoubleArray)

/**
 * Vollständige Route als Linie aus (lat, lon)-Paaren mit kumulierten Metern, Fähr-Abschnitten
 * und Straßennamen. Alle Positionen sind Meter entlang der Route.
 */
class RoutePath(
    val coords: DoubleArray,
    ferrySpans: List<Span> = emptyList(),
    streets: List<StreetSpan> = emptyList(),
) {
    val pointCount: Int = coords.size / 2
    private val cumulative = DoubleArray(pointCount)

    val totalMeters: Double

    /** Sortiert, überlappungsfrei, auf [0, totalMeters] begrenzt. */
    val ferrySpans: List<Span>
    val streets: List<StreetSpan> = streets.sortedBy { it.startM }

    init {
        require(pointCount >= 2) { "Route braucht mindestens zwei Punkte" }
        for (i in 1 until pointCount) {
            cumulative[i] = cumulative[i - 1] +
                Geo.haversine(coords[2 * i - 2], coords[2 * i - 1], coords[2 * i], coords[2 * i + 1])
        }
        totalMeters = cumulative[pointCount - 1]
        this.ferrySpans = normalize(ferrySpans, totalMeters)
    }

    val ferryMeters: Double get() = ferrySpans.sumOf { it.length }
    val walkableMeters: Double get() = totalMeters - ferryMeters

    val start: GeoPoint get() = GeoPoint(coords[0], coords[1])
    val end: GeoPoint get() = GeoPoint(coords[coords.size - 2], coords[coords.size - 1])

    fun pointAt(meters: Double): GeoPoint {
        val m = meters.coerceIn(0.0, totalMeters)
        val i = segmentIndexAt(m)
        if (i >= pointCount - 1) return end
        val segLen = cumulative[i + 1] - cumulative[i]
        val t = if (segLen <= 0.0) 0.0 else (m - cumulative[i]) / segLen
        return GeoPoint(
            coords[2 * i] + (coords[2 * i + 2] - coords[2 * i]) * t,
            coords[2 * i + 1] + (coords[2 * i + 3] - coords[2 * i + 1]) * t,
        )
    }

    fun isFerryAt(meters: Double): Boolean = ferrySpans.any { meters >= it.startM && meters < it.endM }

    fun streetAt(meters: Double): String? {
        if (isFerryAt(meters)) return null
        var lo = 0
        var hi = streets.size - 1
        var found: String? = null
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (streets[mid].startM <= meters) { found = streets[mid].name; lo = mid + 1 } else hi = mid - 1
        }
        return found
    }

    /** Ferry-Meter im Bereich [fromM, toM]. */
    fun ferryMetersBetween(fromM: Double, toM: Double): Double {
        if (toM <= fromM) return 0.0
        var sum = 0.0
        for (s in ferrySpans) {
            val a = maxOf(s.startM, fromM)
            val b = minOf(s.endM, toM)
            if (b > a) sum += b - a
        }
        return sum
    }

    /** Zu Fuß noch zu gehende Meter ab [progressM] bis zum Ziel. */
    fun walkableRemaining(progressM: Double): Double {
        val p = progressM.coerceIn(0.0, totalMeters)
        return (totalMeters - p) - ferryMetersBetween(p, totalMeters)
    }

    /**
     * Die bis [meters] zurückgelegte Strecke, aufgeteilt in Fuß- und Fähr-Teile. Es wird ausschließlich
     * der Abschnitt von 0 bis [meters] geliefert; nichts von der Strecke danach.
     */
    fun trail(meters: Double): List<TrailPart> {
        val m = meters.coerceIn(0.0, totalMeters)
        if (m <= 0.0) return emptyList()
        val parts = ArrayList<TrailPart>()
        var cursor = 0.0
        for (f in ferrySpans) {
            if (f.startM >= m) break
            if (f.startM > cursor) addPart(parts, false, cursor, f.startM)
            addPart(parts, true, f.startM, minOf(f.endM, m))
            cursor = f.endM
            if (cursor >= m) break
        }
        if (cursor < m) addPart(parts, false, cursor, m)
        return parts
    }

    private fun addPart(out: MutableList<TrailPart>, ferry: Boolean, a: Double, b: Double) {
        if (b <= a) return
        val slice = slice(a, b)
        if (slice.size >= 4) out.add(TrailPart(ferry, slice))
    }

    /** Punkte zwischen [a] und [b] Metern inklusive interpolierter Randpunkte. */
    fun slice(a: Double, b: Double): DoubleArray {
        val from = a.coerceIn(0.0, totalMeters)
        val to = b.coerceIn(0.0, totalMeters)
        val first = pointAt(from)
        val last = pointAt(to)
        var i = segmentIndexAt(from) + 1
        val tmp = ArrayList<Double>()
        tmp.add(first.lat); tmp.add(first.lon)
        while (i < pointCount && cumulative[i] < to) {
            if (cumulative[i] > from) { tmp.add(coords[2 * i]); tmp.add(coords[2 * i + 1]) }
            i++
        }
        tmp.add(last.lat); tmp.add(last.lon)
        return tmp.toDoubleArray()
    }

    /** Größtes i mit cumulative[i] <= m. */
    private fun segmentIndexAt(m: Double): Int {
        var lo = 0
        var hi = pointCount - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (cumulative[mid] <= m) lo = mid else hi = mid - 1
        }
        return lo
    }

    private fun normalize(spans: List<Span>, total: Double): List<Span> {
        val sorted = spans
            .map { Span(it.startM.coerceIn(0.0, total), it.endM.coerceIn(0.0, total)) }
            .filter { it.endM > it.startM }
            .sortedBy { it.startM }
        val merged = ArrayList<Span>()
        for (s in sorted) {
            val last = merged.lastOrNull()
            if (last != null && s.startM <= last.endM + 1e-6) {
                merged[merged.size - 1] = Span(last.startM, maxOf(last.endM, s.endM))
            } else {
                merged.add(s)
            }
        }
        return merged
    }
}

data class AdvanceResult(
    val newProgressM: Double,
    /** Verbrauchte Gehmeter aus dem Guthaben (Fähr-Abschnitte kosten nichts). */
    val usedMeters: Double,
    val arrived: Boolean,
)

object RouteProgress {
    private const val EPS = 1e-6

    /**
     * Bewegt die virtuelle Position um höchstens [availableMeters] zu Fuß entlang der Route.
     * Fähr-Abschnitte werden ohne Kosten übersprungen, die Position bleibt nie mitten in einer Fähre stehen.
     * Bei Ankunft werden nur so viele Meter verbraucht, wie bis zum Ziel nötig sind; der Rest
     * bleibt im Guthaben und geht nicht verloren.
     */
    fun advance(route: RoutePath, progressM: Double, availableMeters: Double): AdvanceResult {
        var pos = progressM.coerceIn(0.0, route.totalMeters)
        var avail = availableMeters.coerceAtLeast(0.0)
        var used = 0.0
        val total = route.totalMeters

        while (true) {
            // Fähren überspringen, bevor irgendetwas anderes passiert
            val ferry = route.ferrySpans.firstOrNull { pos >= it.startM - EPS && pos < it.endM }
            if (ferry != null) {
                pos = ferry.endM
                continue
            }
            if (pos >= total - EPS) { pos = total; break }
            if (avail <= EPS) break

            val nextFerryStart = route.ferrySpans.firstOrNull { it.startM > pos }?.startM ?: total
            val step = minOf(avail, nextFerryStart - pos)
            pos += step
            avail -= step
            used += step
        }
        return AdvanceResult(pos, used, pos >= total - EPS)
    }
}

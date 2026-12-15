package com.example.schrittzaehler.trip

/** Baut GeoJSON-Text für die Karte. Koordinaten werden als [Länge, Breite] geschrieben. */
object GeoJson {
    private fun num(d: Double): String = (Math.round(d * 1e6) / 1e6).toString()

    const val EMPTY = """{"type":"FeatureCollection","features":[]}"""

    /** Alle Teilstücke als ein MultiLineString. Teile mit weniger als zwei Punkten werden ausgelassen. */
    fun lines(parts: List<DoubleArray>): String {
        val usable = parts.filter { it.size >= 4 }
        if (usable.isEmpty()) return EMPTY
        val sb = StringBuilder(usable.sumOf { it.size } * 12 + 128)
        sb.append("""{"type":"FeatureCollection","features":[{"type":"Feature","properties":{},"geometry":{"type":"MultiLineString","coordinates":[""")
        usable.forEachIndexed { pi, c ->
            if (pi > 0) sb.append(',')
            sb.append('[')
            var i = 0
            while (i + 1 < c.size) {
                if (i > 0) sb.append(',')
                sb.append('[').append(num(c[i + 1])).append(',').append(num(c[i])).append(']')
                i += 2
            }
            sb.append(']')
        }
        sb.append("]}}]}")
        return sb.toString()
    }

    fun point(p: GeoPoint?): String {
        if (p == null) return EMPTY
        return """{"type":"FeatureCollection","features":[{"type":"Feature","properties":{},"geometry":{"type":"Point","coordinates":[${num(p.lon)},${num(p.lat)}]}}]}"""
    }
}

package com.example.schrittzaehler.trip

/** Gerade Teststrecke entlang des Äquators: 0,1° Länge sind ca. 11 119,5 m. */
object TestRoutes {
    fun equator(points: Int = 11, stepDeg: Double = 0.01): DoubleArray {
        val a = DoubleArray(points * 2)
        for (i in 0 until points) { a[2 * i] = 0.0; a[2 * i + 1] = i * stepDeg }
        return a
    }

    fun path(ferries: List<Span> = emptyList(), streets: List<StreetSpan> = emptyList()) =
        RoutePath(equator(), ferries, streets)
}

package com.example.schrittzaehler.trip

import java.io.Reader

/** Route, wie sie gespeichert wird: Polyline der gesamten Strecke, Fähr-Abschnitte und Straßennamen. */
class StoredRoute(
    val polyline: String,
    val ferrySpans: List<Span>,
    val streets: List<StreetSpan>,
) {
    fun toPath(): RoutePath = RoutePath(Polyline.decode(polyline), ferrySpans, streets)
}

sealed interface RouteResponse {
    class Success(
        val route: StoredRoute,
        val path: RoutePath,
        /** Von Router auf das Wegenetz gesetzte Start- und Zielpunkte (nicht die angetippten). */
        val snappedStart: GeoPoint?,
        val snappedEnd: GeoPoint?,
        val snapDistanceStartM: Double,
        val snapDistanceEndM: Double,
    ) : RouteResponse

    /** [code] ist der OSRM-Code, z. B. NoRoute oder NoSegment. */
    data class Failure(val code: String, val message: String?) : RouteResponse
}

/**
 * Liest die OSRM-Antwort (route/v1/foot, overview=full, geometries=polyline6, steps=true) im Streaming-Verfahren.
 * Schritte mit einem anderen Modus als "walking" (Fähre, Zug …) gelten als nicht begehbar.
 */
object OsrmParser {

    private class Step(val distance: Double, val mode: String, val name: String)

    fun parse(reader: Reader): RouteResponse {
        val r = MiniJsonReader(reader)
        var code: String? = null
        var message: String? = null
        var polyline: String? = null
        var routeDistance = 0.0
        val steps = ArrayList<Step>()
        val waypointPoints = ArrayList<GeoPoint?>()
        val waypointSnap = ArrayList<Double>()
        var firstRouteDone = false

        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "code" -> code = r.nextString()
                "message" -> message = if (r.peek() == MiniJsonReader.Token.NULL) { r.nextNull(); null } else r.nextString()
                "routes" -> {
                    r.beginArray()
                    while (r.hasNext()) {
                        if (firstRouteDone) { r.skipValue(); continue }
                        firstRouteDone = true
                        r.beginObject()
                        while (r.hasNext()) {
                            when (r.nextName()) {
                                "distance" -> routeDistance = r.nextDouble()
                                "geometry" -> polyline = r.nextString()
                                "legs" -> readLegs(r, steps)
                                else -> r.skipValue()
                            }
                        }
                        r.endObject()
                    }
                    r.endArray()
                }
                "waypoints" -> {
                    r.beginArray()
                    while (r.hasNext()) {
                        var point: GeoPoint? = null
                        var snap = 0.0
                        r.beginObject()
                        while (r.hasNext()) {
                            when (r.nextName()) {
                                "location" -> {
                                    r.beginArray()
                                    val lon = r.nextDouble()
                                    val lat = r.nextDouble()
                                    while (r.hasNext()) r.skipValue()
                                    r.endArray()
                                    point = GeoPoint(lat, lon)
                                }
                                "distance" -> snap = r.nextDouble()
                                else -> r.skipValue()
                            }
                        }
                        r.endObject()
                        waypointPoints.add(point)
                        waypointSnap.add(snap)
                    }
                    r.endArray()
                }
                else -> r.skipValue()
            }
        }
        r.endObject()

        if (code != "Ok") return RouteResponse.Failure(code ?: "Unbekannt", message)
        val encoded = polyline ?: return RouteResponse.Failure("KeineGeometrie", "Antwort ohne Routenverlauf")

        val path = try {
            RoutePath(Polyline.decode(encoded))
        } catch (e: IllegalArgumentException) {
            return RouteResponse.Failure("UngueltigeGeometrie", e.message)
        }

        // Schrittdistanzen (OSRM-Meter) auf unsere Meter entlang der Linie umrechnen. Beides beschreibt dieselbe
        // Strecke; der Faktor gleicht nur Rundungsunterschiede aus.
        val stepsTotal = steps.sumOf { it.distance }
        val scale = if (stepsTotal > 0.0) path.totalMeters / stepsTotal else 1.0
        val ferries = ArrayList<Span>()
        val streets = ArrayList<StreetSpan>()
        var cursor = 0.0
        for (s in steps) {
            val start = cursor * scale
            cursor += s.distance
            val end = cursor * scale
            if (s.mode != "walking") {
                if (end > start) ferries.add(Span(start, end))
            } else if (s.name.isNotBlank() && streets.lastOrNull()?.name != s.name) {
                streets.add(StreetSpan(start, s.name))
            }
        }

        val full = RoutePath(path.coords, ferries, streets)
        return RouteResponse.Success(
            route = StoredRoute(encoded, full.ferrySpans, full.streets),
            path = full,
            snappedStart = waypointPoints.getOrNull(0),
            snappedEnd = waypointPoints.getOrNull(1),
            snapDistanceStartM = waypointSnap.getOrElse(0) { 0.0 },
            snapDistanceEndM = waypointSnap.getOrElse(1) { 0.0 },
        )
    }

    private fun readLegs(r: MiniJsonReader, out: MutableList<Step>) {
        r.beginArray()
        while (r.hasNext()) {
            r.beginObject()
            while (r.hasNext()) {
                if (r.nextName() == "steps") {
                    r.beginArray()
                    while (r.hasNext()) out.add(readStep(r))
                    r.endArray()
                } else {
                    r.skipValue()
                }
            }
            r.endObject()
        }
        r.endArray()
    }

    private fun readStep(r: MiniJsonReader): Step {
        var distance = 0.0
        var mode = "walking"
        var name = ""
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "distance" -> distance = r.nextDouble()
                "mode" -> mode = r.nextString()
                "name" -> name = r.nextString()
                else -> r.skipValue()
            }
        }
        r.endObject()
        return Step(distance, mode, name)
    }
}

/** Textformat zum Speichern (wird beim Schreiben gezippt). */
object RouteCodec {
    private const val VERSION = "SZ-ROUTE-1"

    fun encode(route: StoredRoute): String {
        val sb = StringBuilder()
        sb.append(VERSION).append('\n')
        sb.append(route.polyline).append('\n')
        for (f in route.ferrySpans) sb.append("F ").append(f.startM).append(' ').append(f.endM).append('\n')
        for (s in route.streets) {
            sb.append("S ").append(s.startM).append(' ')
                .append(s.name.replace('\n', ' ').replace('\r', ' ')).append('\n')
        }
        return sb.toString()
    }

    fun decode(text: String): StoredRoute {
        val lines = text.split('\n')
        require(lines.size >= 2 && lines[0] == VERSION) { "Unbekanntes Routenformat" }
        val ferries = ArrayList<Span>()
        val streets = ArrayList<StreetSpan>()
        for (i in 2 until lines.size) {
            val line = lines[i]
            if (line.length < 3) continue
            when (line[0]) {
                'F' -> {
                    val p = line.substring(2).split(' ')
                    ferries.add(Span(p[0].toDouble(), p[1].toDouble()))
                }
                'S' -> {
                    val rest = line.substring(2)
                    val sp = rest.indexOf(' ')
                    streets.add(StreetSpan(rest.substring(0, sp).toDouble(), rest.substring(sp + 1)))
                }
            }
        }
        return StoredRoute(lines[1], ferries, streets)
    }
}

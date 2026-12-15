package com.example.schrittzaehler.trip

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class GeoPoint(val lat: Double, val lon: Double)

object Geo {
    private const val EARTH_RADIUS_M = 6_371_008.8

    /** Großkreisdistanz in Metern. */
    fun haversine(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dp = p2 - p1
        val dl = Math.toRadians(lon2 - lon1)
        val a = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return 2 * EARTH_RADIUS_M * asin(min(1.0, sqrt(a)))
    }

    /**
     * Dünnt eine Linie aus (lat, lon)-Paaren aus: Ein Punkt bleibt nur, wenn er mindestens [minDistM]
     * vom zuletzt behaltenen entfernt ist. Erster und letzter Punkt bleiben immer erhalten.
     * Für die Kartendarstellung gedacht; die gespeicherte Route bleibt vollständig.
     */
    fun thin(coords: DoubleArray, minDistM: Double): DoubleArray {
        val n = coords.size / 2
        if (n <= 2 || minDistM <= 0.0) return coords
        val out = DoubleArray(coords.size)
        var count = 0
        out[0] = coords[0]; out[1] = coords[1]; count = 1
        var lastLat = coords[0]
        var lastLon = coords[1]
        for (i in 1 until n - 1) {
            val lat = coords[2 * i]
            val lon = coords[2 * i + 1]
            if (haversine(lastLat, lastLon, lat, lon) >= minDistM) {
                out[2 * count] = lat; out[2 * count + 1] = lon; count++
                lastLat = lat; lastLon = lon
            }
        }
        out[2 * count] = coords[2 * (n - 1)]; out[2 * count + 1] = coords[2 * (n - 1) + 1]; count++
        return out.copyOf(2 * count)
    }
}

/** Encoded-Polyline-Format mit frei wählbarer Genauigkeit (OSRM "polyline6": Faktor 1e6). */
object Polyline {
    const val PRECISION_6 = 1e6

    /** Liefert (lat, lon)-Paare hintereinander. Wirft [IllegalArgumentException] bei abgeschnittenen Daten. */
    fun decode(encoded: String, factor: Double = PRECISION_6): DoubleArray {
        var out = DoubleArray(1024)
        var size = 0
        var index = 0
        var lat = 0L
        var lon = 0L
        val len = encoded.length

        fun nextDelta(): Long {
            var result = 0L
            var shift = 0
            while (true) {
                require(index < len) { "Polyline abgeschnitten" }
                val b = encoded[index++].code - 63
                require(b in 0..63) { "Ungültiges Zeichen in Polyline" }
                result = result or ((b and 0x1f).toLong() shl shift)
                shift += 5
                if (b < 0x20) break
            }
            return if (result and 1L != 0L) (result shr 1).inv() else result shr 1
        }

        while (index < len) {
            lat += nextDelta()
            lon += nextDelta()
            if (size + 2 > out.size) out = out.copyOf(out.size * 2)
            out[size++] = lat / factor
            out[size++] = lon / factor
        }
        return out.copyOf(size)
    }

    fun encode(coords: DoubleArray, factor: Double = PRECISION_6): String {
        val sb = StringBuilder()
        var prevLat = 0L
        var prevLon = 0L
        var i = 0
        while (i + 1 < coords.size) {
            val lat = Math.round(coords[i] * factor)
            val lon = Math.round(coords[i + 1] * factor)
            appendValue(sb, lat - prevLat)
            appendValue(sb, lon - prevLon)
            prevLat = lat
            prevLon = lon
            i += 2
        }
        return sb.toString()
    }

    private fun appendValue(sb: StringBuilder, value: Long) {
        var v = if (value < 0) (value shl 1).inv() else value shl 1
        while (v >= 0x20) {
            sb.append((((v and 0x1f) or 0x20) + 63).toInt().toChar())
            v = v shr 5
        }
        sb.append((v + 63).toInt().toChar())
    }
}

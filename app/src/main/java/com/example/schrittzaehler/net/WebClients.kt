package com.example.schrittzaehler.net

import com.example.schrittzaehler.trip.GeoPoint
import com.example.schrittzaehler.trip.GeoResult
import com.example.schrittzaehler.trip.NominatimParser
import com.example.schrittzaehler.trip.OsrmParser
import com.example.schrittzaehler.trip.RouteResponse
import com.example.schrittzaehler.trip.VisitedPlace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

private const val USER_AGENT =
    "Schrittzaehler/1.0 (Android; https://github.com/robertobamberger2004-collab/Schrittz-hler-)"

private inline fun <T> get(url: String, readTimeoutMs: Int, block: (java.io.Reader, Int) -> T): T {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.requestMethod = "GET"
        c.connectTimeout = 15_000
        c.readTimeout = readTimeoutMs
        c.setRequestProperty("User-Agent", USER_AGENT)
        c.setRequestProperty("Accept", "application/json")
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else (c.errorStream ?: throw IOException("HTTP $code"))
        return InputStreamReader(stream.buffered(), Charsets.UTF_8).use { block(it, code) }
    } finally {
        c.disconnect()
    }
}

/** Fußgänger-Routing über den frei nutzbaren OSRM-Dienst (OpenStreetMap-Daten). */
class OsrmClient {
    suspend fun route(from: GeoPoint, to: GeoPoint): RouteResponse = withContext(Dispatchers.IO) {
        // radiuses ist Pflicht: ohne diesen Parameter setzt der Dienst Punkte beliebig weit entfernt auf Wege.
        val url = "https://routing.openstreetmap.de/routed-foot/route/v1/foot/" +
            "${fmt(from.lon)},${fmt(from.lat)};${fmt(to.lon)},${fmt(to.lat)}" +
            "?overview=full&geometries=polyline6&steps=true&radiuses=1000;1000&alternatives=false"
        get(url, 120_000) { reader, code ->
            try {
                OsrmParser.parse(reader)
            } catch (e: IOException) {
                if (code >= 500) throw IOException("Routing-Dienst nicht erreichbar (HTTP $code)") else throw e
            }
        }
    }

    private fun fmt(d: Double) = String.format(Locale.US, "%.6f", d)
}

/** Ortssuche und Rückwärtssuche über Nominatim. Nutzungsregeln: höchstens 1 Anfrage pro Sekunde, eigener User-Agent. */
class NominatimClient {
    private val gate = Mutex()
    private var lastCallMs = 0L

    private suspend fun <T> throttled(block: suspend () -> T): T = gate.withLock {
        val wait = MIN_INTERVAL_MS - (System.currentTimeMillis() - lastCallMs)
        if (wait > 0) delay(wait)
        try { block() } finally { lastCallMs = System.currentTimeMillis() }
    }

    suspend fun search(query: String): List<GeoResult> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.length < 2) return@withContext emptyList()
        val url = "https://nominatim.openstreetmap.org/search?format=jsonv2&addressdetails=1&limit=8&accept-language=de&q=" +
            URLEncoder.encode(q, "UTF-8")
        throttled { get(url, 20_000) { r, code -> if (code == 200) NominatimParser.parseSearch(r) else throw IOException("Suche: HTTP $code") } }
    }

    /** Ort einer Koordinate. null = kein Ort bekannt (z. B. offenes Meer); IOException = kein Netz, später erneut versuchen. */
    suspend fun reverse(p: GeoPoint, zoom: Int = 10): VisitedPlace? = withContext(Dispatchers.IO) {
        val url = "https://nominatim.openstreetmap.org/reverse?format=jsonv2&addressdetails=1&accept-language=de&zoom=$zoom" +
            "&lat=${String.format(Locale.US, "%.6f", p.lat)}&lon=${String.format(Locale.US, "%.6f", p.lon)}"
        throttled { get(url, 20_000) { r, code -> if (code == 200) NominatimParser.parseReverse(r) else throw IOException("Reverse: HTTP $code") } }
    }

    private companion object { const val MIN_INTERVAL_MS = 1_100L }
}

package com.example.schrittzaehler.trip

import java.io.Reader

/** Ein Treffer der Ortssuche. */
data class GeoResult(
    val title: String,
    val subtitle: String,
    val point: GeoPoint,
    val city: String?,
    val country: String?,
    val countryCode: String?,
)

/** Liest Nominatim-Antworten (jsonv2, addressdetails=1) im Streaming-Verfahren. */
object NominatimParser {

    private class Raw {
        var displayName: String = ""
        var name: String = ""
        var lat: Double? = null
        var lon: Double? = null
        val addr = HashMap<String, String>()
        var error: String? = null
    }

    /** Suchantwort: JSON-Array. Einträge ohne gültige Koordinaten werden verworfen. */
    fun parseSearch(reader: Reader): List<GeoResult> {
        val r = MiniJsonReader(reader)
        val out = ArrayList<GeoResult>()
        if (r.peek() != MiniJsonReader.Token.BEGIN_ARRAY) return out
        r.beginArray()
        while (r.hasNext()) toResult(readObject(r))?.let { out.add(it) }
        r.endArray()
        return out
    }

    /**
     * Reverse-Antwort: JSON-Objekt. Liefert null, wenn der Dienst "Unable to geocode" meldet
     * (z. B. mitten im Meer) – das ist eine gültige Antwort und kein Netzwerkfehler.
     */
    fun parseReverse(reader: Reader): VisitedPlace? {
        val r = MiniJsonReader(reader)
        if (r.peek() != MiniJsonReader.Token.BEGIN_OBJECT) return null
        val raw = readObject(r)
        if (raw.error != null) return null
        val city = cityOf(raw.addr)
        val country = raw.addr["country"]
        val cc = raw.addr["country_code"]?.lowercase()
        if (city == null && country == null) return null
        return VisitedPlace(city, country, cc, true)
    }

    private fun cityOf(a: Map<String, String>): String? =
        listOf("city", "town", "village", "municipality", "hamlet", "suburb", "county", "state")
            .firstNotNullOfOrNull { k -> a[k]?.takeIf { it.isNotBlank() } }

    private fun toResult(raw: Raw): GeoResult? {
        val lat = raw.lat ?: return null
        val lon = raw.lon ?: return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        val city = cityOf(raw.addr)
        val title = raw.name.ifBlank { city ?: raw.displayName.substringBefore(',') }.ifBlank { return null }
        val subtitle = raw.displayName.substringAfter(',', "").trim().ifBlank { raw.addr["country"].orEmpty() }
        return GeoResult(title, subtitle, GeoPoint(lat, lon), city, raw.addr["country"], raw.addr["country_code"]?.lowercase())
    }

    private fun readObject(r: MiniJsonReader): Raw {
        val raw = Raw()
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "display_name" -> raw.displayName = r.nextString()
                "name" -> raw.name = r.nextString()
                "lat" -> raw.lat = number(r)
                "lon" -> raw.lon = number(r)
                "error" -> raw.error = if (r.peek() == MiniJsonReader.Token.STRING) r.nextString() else { r.skipValue(); "error" }
                "address" -> {
                    r.beginObject()
                    while (r.hasNext()) {
                        val k = r.nextName()
                        if (r.peek() == MiniJsonReader.Token.STRING) raw.addr[k] = r.nextString() else r.skipValue()
                    }
                    r.endObject()
                }
                else -> r.skipValue()
            }
        }
        r.endObject()
        return raw
    }

    /** Nominatim liefert Koordinaten als Text ("53.55"), andere Dienste als Zahl. */
    private fun number(r: MiniJsonReader): Double? =
        when (r.peek()) {
            MiniJsonReader.Token.STRING -> r.nextString().toDoubleOrNull()
            MiniJsonReader.Token.NUMBER -> r.nextDouble()
            else -> { r.skipValue(); null }
        }
}

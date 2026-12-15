package com.example.schrittzaehler.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.schrittzaehler.StepApp
import com.example.schrittzaehler.data.JourneyEntity
import com.example.schrittzaehler.data.JourneyStatus
import com.example.schrittzaehler.data.PlaceVisitEntity
import com.example.schrittzaehler.data.resolvePending
import com.example.schrittzaehler.trip.EtaEstimator
import com.example.schrittzaehler.trip.GeoJson
import com.example.schrittzaehler.trip.Geo
import com.example.schrittzaehler.trip.GeoPoint
import com.example.schrittzaehler.trip.GeoResult
import com.example.schrittzaehler.trip.PlaceStats
import com.example.schrittzaehler.trip.RoutePath
import com.example.schrittzaehler.trip.RouteResponse
import com.example.schrittzaehler.trip.VisitedPlace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Ein gewählter Punkt (Start oder Ziel). */
data class PickedPlace(val point: GeoPoint, val name: String, val city: String?, val country: String?, val countryCode: String?)

enum class PickMode { START, DEST }

sealed interface Preview {
    data object None : Preview
    data object Loading : Preview
    data class Ready(val route: RouteResponse.Success) : Preview
    data class Failed(val message: String) : Preview
}

data class MapData(
    val walkJson: String = GeoJson.EMPTY,
    val ferryJson: String = GeoJson.EMPTY,
    val positionJson: String = GeoJson.EMPTY,
    val destinationJson: String = GeoJson.EMPTY,
    val pickStartJson: String = GeoJson.EMPTY,
    val pickDestJson: String = GeoJson.EMPTY,
    /** Ändert sich, wenn die Kamera einmal auf die Position springen soll. */
    val position: GeoPoint? = null,
)

data class HistoryItem(val from: String, val to: String, val status: String, val km: Double, val date: LocalDate)

data class TripSummary(
    val hasAnyJourney: Boolean = false,
    val active: Boolean = false,
    val progressM: Double = 0.0,
    val totalM: Double = 0.0,
    val remainingM: Double = 0.0,
    val ferryM: Double = 0.0,
    val street: String? = null,
    val city: String? = null,
    val country: String? = null,
    val eta: LocalDate? = null,
    val avgKmPerDay: Double? = null,
    val destName: String? = null,
    val startName: String? = null,
    val poolM: Double = 0.0,
    val tripTotalM: Double = 0.0,
    val countries: List<String> = emptyList(),
    val cityCount: Int = 0,
    val history: List<HistoryItem> = emptyList(),
    val loaded: Boolean = false,
    val error: String? = null,
)

data class TripUi(
    val summary: TripSummary = TripSummary(),
    val map: MapData = MapData(),
    val mode: PickMode = PickMode.DEST,
    val start: PickedPlace? = null,
    val dest: PickedPlace? = null,
    /** true = Start ist die aktuelle virtuelle Position und nicht änderbar. */
    val startLocked: Boolean = false,
    val preview: Preview = Preview.None,
    val query: String = "",
    val results: List<GeoResult> = emptyList(),
    val searching: Boolean = false,
    val searchError: String? = null,
    val busy: Boolean = false,
    /** Kamera-Ziel für die Karte (einmalig), z. B. nach Suche. */
    val flyTo: GeoPoint? = null,
    val flyToken: Int = 0,
)

class TripViewModel(private val app: StepApp) : ViewModel() {
    private val dao = app.database.tripDao()
    private val engine = app.tripEngine

    private val _ui = MutableStateFlow(TripUi())
    val ui: StateFlow<TripUi> = _ui.asStateFlow()

    private var searchJob: Job? = null
    private var previewJob: Job? = null
    private val pastTrail = HashMap<Long, Pair<String, String>>() // journeyId -> (walk, ferry), nur abgeschlossene Reisen

    /** Letzte Kameraposition, damit sie beim Tab-Wechsel erhalten bleibt. */
    var lastCamera: DoubleArray? = null

    init {
        viewModelScope.launch {
            combine(
                dao.observeJourneys(), dao.observeVisits(), dao.observeState(),
                app.settings.state,
            ) { journeys, visits, state, _ -> Triple(journeys, visits, state?.poolMeters ?: 0.0) }
                .conflate()
                .collect { (journeys, visits, pool) ->
                    try { rebuild(journeys, visits, pool) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                        _ui.update { it.copy(summary = it.summary.copy(error = "Karte konnte nicht aufgebaut werden", loaded = true)) }
                    }
                    delay(1_500) // begrenzt die Last, während die Schritte laufend dazukommen
                }
        }
        viewModelScope.launch {
            // Vorgemerkte Orte benennen, sobald Netz da ist.
            while (true) {
                try {
                    val n = dao.resolvePending(3) { app.nominatim.reverse(it) }
                    delay(if (n == 0) 20_000 else 1_000)
                } catch (e: CancellationException) { throw e } catch (e: Exception) { delay(60_000) }
            }
        }
        viewModelScope.launch { try { engine.sync() } catch (e: Exception) { } }
    }

    private suspend fun rebuild(journeys: List<JourneyEntity>, visits: List<PlaceVisitEntity>, pool: Double) {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        val built = withContext(Dispatchers.Default) {
            val active = journeys.lastOrNull { it.status == JourneyStatus.ACTIVE }
            val walkParts = ArrayList<String>()
            val ferryParts = ArrayList<String>()
            var lastPoint: GeoPoint? = null
            var activePath: RoutePath? = null
            var error: String? = null
            for (j in journeys) {
                val isActive = j.id == active?.id
                val cached = if (!isActive) pastTrail[j.id] else null
                val path = try { engine.pathOf(j) } catch (e: Exception) { error = "Route einer Reise nicht lesbar"; null }
                if (path == null) continue
                if (isActive) activePath = path
                if (cached != null) {
                    walkParts.add(cached.first); ferryParts.add(cached.second)
                } else {
                    val parts = path.trail(j.progressMeters)
                    val walk = GeoJson.lines(parts.filter { !it.ferry }.map { Geo.thin(it.coords, TRAIL_THIN_M) })
                    val ferry = GeoJson.lines(parts.filter { it.ferry }.map { it.coords })
                    walkParts.add(walk); ferryParts.add(ferry)
                    if (!isActive) pastTrail[j.id] = walk to ferry
                }
                lastPoint = path.pointAt(j.progressMeters)
            }
            val daily = dao.dailySince(today.minusDays(EtaEstimator.WINDOW_DAYS + 1).toString())
                .associate { LocalDate.parse(it.date) to it.meters }
            val firstStart = journeys.firstOrNull()?.let { Instant.ofEpochMilli(it.startedAtMs).atZone(zone).toLocalDate() } ?: today
            val avg = EtaEstimator.avgMetersPerDay(daily, firstStart, today)

            val progress = active?.progressMeters ?: 0.0
            val here = visits.filter { it.resolved && (it.city != null || it.country != null) && (active == null || it.journeyId <= active.id) }
                .filter { active == null || it.journeyId < active.id || it.atMeters <= progress }
                .lastOrNull()
            val remainingWalk = if (active != null && activePath != null) activePath.walkableRemaining(progress) else 0.0
            val eta = if (active != null) EtaEstimator.eta(remainingWalk, avg, today) else null
            val vp = visits.map { VisitedPlace(it.city, it.country, it.countryCode, it.resolved) }

            val summary = TripSummary(
                hasAnyJourney = journeys.isNotEmpty(),
                active = active != null,
                progressM = progress,
                totalM = active?.totalMeters ?: 0.0,
                remainingM = if (active != null) (active.totalMeters - progress).coerceAtLeast(0.0) else 0.0,
                ferryM = active?.ferryMeters ?: 0.0,
                street = if (active != null) activePath?.streetAt(progress) else null,
                city = here?.city,
                country = here?.country,
                eta = eta,
                avgKmPerDay = avg?.div(1000.0),
                destName = active?.destName,
                startName = active?.startName,
                poolM = pool,
                tripTotalM = journeys.sumOf { it.progressMeters },
                countries = PlaceStats.countries(vp),
                cityCount = PlaceStats.cities(vp).size,
                history = journeys.asReversed().map {
                    HistoryItem(it.startName, it.destName, it.status, it.progressMeters / 1000.0,
                        Instant.ofEpochMilli(it.startedAtMs).atZone(zone).toLocalDate())
                },
                loaded = true,
                error = error,
            )
            val map = MapData(
                walkJson = mergeCollections(walkParts),
                ferryJson = mergeCollections(ferryParts),
                positionJson = GeoJson.point(lastPoint),
                destinationJson = if (active != null) GeoJson.point(GeoPoint(active.destLat, active.destLon)) else GeoJson.EMPTY,
                position = lastPoint,
            )
            Triple(summary, map, lastPoint)
        }
        val (summary, map, lastPoint) = built
        _ui.update { cur ->
            // Nach einer Ankunft ist die Position der neue, feste Start.
            val locked = summary.hasAnyJourney && !summary.active && lastPoint != null
            val start = if (locked) PickedPlace(lastPoint!!, "Aktuelle Position", null, null, null) else cur.start
            cur.copy(
                summary = summary,
                map = map.copy(
                    pickStartJson = GeoJson.point(if (summary.active) null else start?.point),
                    pickDestJson = GeoJson.point(if (summary.active) null else cur.dest?.point),
                ),
                start = start,
                startLocked = locked,
                mode = if (locked) PickMode.DEST else cur.mode,
            )
        }
    }

    /** Fasst mehrere FeatureCollections (je eine pro Reise) zu einer zusammen. */
    private fun mergeCollections(parts: List<String>): String {
        val geoms = parts.filter { it != GeoJson.EMPTY }
        if (geoms.isEmpty()) return GeoJson.EMPTY
        if (geoms.size == 1) return geoms[0]
        val prefix = """{"type":"FeatureCollection","features":["""
        val body = geoms.joinToString(",") { it.removePrefix(prefix).removeSuffix("]}") }
        return "$prefix$body]}"
    }

    fun setMode(m: PickMode) = _ui.update { if (it.startLocked) it else it.copy(mode = m) }

    /** Tippen/Halten auf die Karte setzt den Start- oder Zielpunkt. */
    fun pickPoint(p: GeoPoint) {
        val cur = _ui.value
        if (cur.summary.active || cur.busy) return
        val mode = if (cur.startLocked) PickMode.DEST else cur.mode
        setPlace(mode, PickedPlace(p, "%.4f, %.4f".format(java.util.Locale.US, p.lat, p.lon), null, null, null))
        viewModelScope.launch {
            // Name nachladen; ohne Netz bleiben die Koordinaten stehen.
            val v = try { app.nominatim.reverse(p, 14) } catch (e: Exception) { null }
            if (v != null) {
                val name = v.city ?: v.country ?: return@launch
                _ui.update {
                    val target = if (mode == PickMode.START) it.start else it.dest
                    if (target?.point != p) it else {
                        val named = PickedPlace(p, name, v.city, v.country, v.countryCode)
                        if (mode == PickMode.START) it.copy(start = named) else it.copy(dest = named)
                    }
                }
            }
        }
    }

    private fun setPlace(mode: PickMode, place: PickedPlace) {
        _ui.update {
            val n = if (mode == PickMode.START) it.copy(start = place, mode = PickMode.DEST) else it.copy(dest = place)
            n.copy(
                preview = Preview.None,
                map = n.map.copy(
                    pickStartJson = GeoJson.point(n.start?.point),
                    pickDestJson = GeoJson.point(n.dest?.point),
                ),
            )
        }
        previewJob?.cancel()
    }

    fun onQuery(q: String) {
        _ui.update { it.copy(query = q, searchError = null) }
        searchJob?.cancel()
        if (q.trim().length < 3) { _ui.update { it.copy(results = emptyList(), searching = false) }; return }
        searchJob = viewModelScope.launch {
            delay(600)
            _ui.update { it.copy(searching = true) }
            try {
                val r = app.nominatim.search(q)
                _ui.update { it.copy(results = r, searching = false, searchError = if (r.isEmpty()) "Nichts gefunden" else null) }
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                _ui.update { it.copy(results = emptyList(), searching = false, searchError = "Suche nicht möglich (kein Internet?)") }
            }
        }
    }

    fun chooseResult(r: GeoResult) {
        val cur = _ui.value
        if (cur.summary.active) return
        val mode = if (cur.startLocked) PickMode.DEST else cur.mode
        setPlace(mode, PickedPlace(r.point, r.title, r.city, r.country, r.countryCode))
        _ui.update { it.copy(query = "", results = emptyList(), flyTo = r.point, flyToken = it.flyToken + 1) }
    }

    fun clearSearch() = _ui.update { it.copy(query = "", results = emptyList(), searchError = null) }

    fun computeRoute() {
        val cur = _ui.value
        val s = cur.start ?: return
        val d = cur.dest ?: return
        if (cur.preview is Preview.Loading) return
        _ui.update { it.copy(preview = Preview.Loading) }
        previewJob = viewModelScope.launch {
            val result = try {
                when (val r = app.osrm.route(s.point, d.point)) {
                    is RouteResponse.Success -> Preview.Ready(r)
                    is RouteResponse.Failure -> Preview.Failed(describe(r))
                }
            } catch (e: CancellationException) { throw e } catch (e: IOException) {
                Preview.Failed("Route nicht berechenbar: Kein Internet oder Dienst nicht erreichbar.")
            } catch (e: Exception) {
                Preview.Failed("Route nicht berechenbar (${e.javaClass.simpleName}).")
            }
            _ui.update { it.copy(preview = result) }
        }
    }

    private fun describe(f: RouteResponse.Failure): String = when (f.code) {
        "NoSegment" -> "Am Start oder Ziel gibt es im Umkreis von 1 km keinen begehbaren Weg. Setze den Punkt näher an eine Straße oder einen Weg."
        "NoRoute" -> "Zwischen Start und Ziel gibt es keine Fußverbindung (z. B. anderer Kontinent oder Insel ohne Fähre)."
        "TooBig" -> "Die Strecke ist für den Routing-Dienst zu lang."
        else -> "Route nicht möglich (${f.code})."
    }

    fun startJourney() {
        val cur = _ui.value
        val prev = cur.preview as? Preview.Ready ?: return
        val s = cur.start ?: return
        val d = cur.dest ?: return
        if (cur.busy) return
        _ui.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                // Gespeichert wird der vom Router auf das Wegenetz gesetzte Punkt, damit Start/Ziel auf einem Weg liegen.
                val startPt = prev.route.snappedStart ?: s.point
                val destPt = prev.route.snappedEnd ?: d.point
                engine.startJourney(startPt, s.name, destPt, d.name, prev.route, s.city, s.country, s.countryCode)
                _ui.update { it.copy(busy = false, dest = null, preview = Preview.None, query = "", results = emptyList()) }
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                _ui.update { it.copy(busy = false, preview = Preview.Failed("Reise konnte nicht gespeichert werden.")) }
            }
        }
    }

    /** "Ziel ändern": die laufende Reise endet, der gelaufene Teil bleibt auf der Karte. */
    fun cancelJourney() {
        viewModelScope.launch {
            try { engine.cancelActive() } catch (e: CancellationException) { throw e } catch (e: Exception) { }
        }
    }

    companion object {
        /** Kartenlinie: Punkte näher als 40 m werden ausgelassen (Route selbst bleibt vollständig gespeichert). */
        const val TRAIL_THIN_M = 40.0

        fun factory(app: StepApp) = viewModelFactory { initializer { TripViewModel(app) } }
    }
}

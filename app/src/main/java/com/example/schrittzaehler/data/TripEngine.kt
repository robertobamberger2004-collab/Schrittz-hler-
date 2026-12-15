package com.example.schrittzaehler.data

import androidx.room.withTransaction
import com.example.schrittzaehler.trip.GeoPoint
import com.example.schrittzaehler.trip.RouteProgress
import com.example.schrittzaehler.trip.RouteResponse
import com.example.schrittzaehler.trip.RoutePath
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.floor
import kotlin.math.max

/**
 * Bewegt die virtuelle Position entlang der gespeicherten Route.
 * Die Schritte kommen als Meter-Guthaben aus [RoomTravelLedger]; hier wird nur verbraucht.
 */
class TripEngine(
    private val db: StepDatabase,
    private val routes: RouteStore,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = db.tripDao()
    private val mutex = Mutex()
    private val cache = HashMap<Long, RoutePath>()

    /** Lädt (und merkt sich) die Route einer Reise. */
    suspend fun pathOf(j: JourneyEntity): RoutePath = mutex.withLock { loadLocked(j) }

    private fun loadLocked(j: JourneyEntity): RoutePath =
        cache.getOrPut(j.id) { routes.load(j.routeFile).toPath() }

    suspend fun sync() = mutex.withLock { syncLocked() }

    private suspend fun syncLocked() {
        val j0 = dao.activeJourney() ?: return
        val path = try { loadLocked(j0) } catch (e: Exception) { return } // defekte Datei: nichts verbrauchen
        db.withTransaction {
            val j = dao.activeJourney() ?: return@withTransaction
            val pool = dao.getState()?.poolMeters ?: return@withTransaction
            val r = RouteProgress.advance(path, j.progressMeters, pool)
            if (r.usedMeters <= 0.0 && r.newProgressM == j.progressMeters && !r.arrived) return@withTransaction
            if (r.usedMeters > 0.0) dao.addToPool(-r.usedMeters)
            addWaypoints(j, path, r.newProgressM)
            val now = clock()
            if (r.arrived) {
                dao.markArrived(j.id, path.totalMeters, now)
                val e = path.end
                dao.insertVisit(
                    PlaceVisitEntity(
                        journeyId = j.id, lat = e.lat, lon = e.lon, atMeters = path.totalMeters,
                        city = null, country = null, countryCode = null, resolved = false, kind = "DEST", atMs = now,
                    ),
                )
            } else {
                dao.setProgress(j.id, r.newProgressM)
            }
        }
    }

    private suspend fun addWaypoints(j: JourneyEntity, path: RoutePath, newProgress: Double) {
        var next = floor(max(dao.lastVisitMeters(j.id), 0.0) / WAYPOINT_EVERY_M) * WAYPOINT_EVERY_M + WAYPOINT_EVERY_M
        val now = clock()
        while (next < newProgress && next < path.totalMeters - WAYPOINT_EVERY_M / 2) {
            if (!path.isFerryAt(next)) {
                val p = path.pointAt(next)
                dao.insertVisit(
                    PlaceVisitEntity(
                        journeyId = j.id, lat = p.lat, lon = p.lon, atMeters = next,
                        city = null, country = null, countryCode = null, resolved = false, kind = "WAYPOINT", atMs = now,
                    ),
                )
            }
            next += WAYPOINT_EVERY_M
        }
    }

    /**
     * Startet eine neue Reise. Eine noch laufende Reise wird beendet; ihre zurückgelegte Strecke bleibt erhalten.
     * Das Guthaben (auch Überschuss früherer Ankünfte) geht nicht verloren.
     */
    suspend fun startJourney(
        start: GeoPoint, startName: String, dest: GeoPoint, destName: String, route: RouteResponse.Success,
        startCity: String? = null, startCountry: String? = null, startCountryCode: String? = null,
    ): Long = mutex.withLock {
        val file = "route_${clock()}_${(Math.random() * 1e6).toInt()}.gz"
        routes.save(file, route.route)
        val id = db.withTransaction {
            dao.ensureState()
            dao.enable()
            dao.activeJourney()?.let { dao.cancel(it.id, clock()) }
            val id = dao.insertJourney(
                JourneyEntity(
                    startLat = start.lat, startLon = start.lon, startName = startName,
                    destLat = dest.lat, destLon = dest.lon, destName = destName,
                    routeFile = file, totalMeters = route.path.totalMeters, ferryMeters = route.path.ferryMeters,
                    progressMeters = 0.0, status = JourneyStatus.ACTIVE, startedAtMs = clock(), finishedAtMs = null,
                ),
            )
            dao.insertVisit(
                PlaceVisitEntity(
                    journeyId = id, lat = start.lat, lon = start.lon, atMeters = 0.0,
                    city = startCity, country = startCountry, countryCode = startCountryCode,
                    resolved = startCity != null || startCountry != null, kind = "START", atMs = clock(),
                ),
            )
            id
        }
        cache[id] = route.path
        syncLocked()
        id
    }

    /** Bricht die laufende Reise ab ("Ziel ändern"). Der bereits gelaufene Teil bleibt sichtbar. */
    suspend fun cancelActive() = mutex.withLock {
        db.withTransaction { dao.activeJourney()?.let { dao.cancel(it.id, clock()) } }
    }

    companion object {
        /** Alle ca. 25 km wird ein Ort für Länder-/Städte-Statistik vorgemerkt. */
        const val WAYPOINT_EVERY_M = 25_000.0
    }
}

/** Löst vorgemerkte Orte per Rückwärtssuche auf; offline bleiben sie vorgemerkt. */
suspend fun TripDao.resolvePending(
    limit: Int,
    lookup: suspend (GeoPoint) -> com.example.schrittzaehler.trip.VisitedPlace?,
): Int {
    var done = 0
    for (v in unresolved(limit)) {
        val place = try {
            lookup(GeoPoint(v.lat, v.lon))
        } catch (e: java.io.IOException) {
            return done // kein Netz o. Ä.: später weiter
        }
        resolveVisit(v.id, place?.city, place?.country, place?.countryCode)
        done++
    }
    return done
}

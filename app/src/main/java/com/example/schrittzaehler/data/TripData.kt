package com.example.schrittzaehler.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import com.example.schrittzaehler.core.TravelLedger
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/** Einzeilige Tabelle (id = 1): Guthaben an noch nicht verbrauchten Metern. */
@Entity(tableName = "trip_state")
data class TripStateEntity(
    @PrimaryKey val id: Int = 1,
    /** Gelaufene, aber noch nicht auf der Karte verbrauchte Meter. Überschuss bleibt hier erhalten. */
    val poolMeters: Double,
    /** Erst ab der ersten Reise werden Schritte gutgeschrieben. */
    val enabled: Boolean,
)

object JourneyStatus {
    const val ACTIVE = "ACTIVE"
    const val ARRIVED = "ARRIVED"
    const val CANCELLED = "CANCELLED"
}

@Entity(tableName = "journey")
data class JourneyEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startLat: Double,
    val startLon: Double,
    val startName: String,
    val destLat: Double,
    val destLon: Double,
    val destName: String,
    /** Dateiname der gespeicherten Route (Ordner "routes" im App-Speicher). */
    val routeFile: String,
    val totalMeters: Double,
    val ferryMeters: Double,
    val progressMeters: Double,
    val status: String,
    val startedAtMs: Long,
    val finishedAtMs: Long?,
)

/** Besuchter Ort entlang einer Reise. [resolved] = false: Name steht noch aus (offline). */
@Entity(tableName = "place_visit")
data class PlaceVisitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val journeyId: Long,
    val lat: Double,
    val lon: Double,
    /** Position auf der Reise in Metern; macht die Reihenfolge eindeutig. */
    val atMeters: Double,
    val city: String?,
    val country: String?,
    val countryCode: String?,
    val resolved: Boolean,
    /** START, WAYPOINT oder DEST. */
    val kind: String,
    val atMs: Long,
)

/** Reisemeter pro Tag, für die Ankunftsschätzung. */
@Entity(tableName = "trip_daily")
data class TripDailyEntity(
    @PrimaryKey val date: String,
    val meters: Double,
)

@Dao
interface TripDao {
    @Query("INSERT OR IGNORE INTO trip_state(id, poolMeters, enabled) VALUES (1, 0, 0)")
    suspend fun ensureState()

    @Query("SELECT * FROM trip_state WHERE id = 1")
    suspend fun getState(): TripStateEntity?

    @Query("SELECT * FROM trip_state WHERE id = 1")
    fun observeState(): Flow<TripStateEntity?>

    @Query("UPDATE trip_state SET enabled = 1 WHERE id = 1")
    suspend fun enable()

    /** Relative Änderung: gleichzeitige Gutschriften und Verbräuche können sich nicht überschreiben. */
    @Query("UPDATE trip_state SET poolMeters = MAX(0, poolMeters + :delta) WHERE id = 1")
    suspend fun addToPool(delta: Double)

    @Query("INSERT OR IGNORE INTO trip_daily(date, meters) VALUES (:date, 0)")
    suspend fun ensureDaily(date: String)

    @Query("UPDATE trip_daily SET meters = meters + :delta WHERE date = :date")
    suspend fun addToDaily(date: String, delta: Double)

    @Query("SELECT * FROM trip_daily WHERE date >= :fromDate")
    suspend fun dailySince(fromDate: String): List<TripDailyEntity>

    @Insert
    suspend fun insertJourney(j: JourneyEntity): Long

    @Query("SELECT * FROM journey WHERE status = 'ACTIVE' ORDER BY id DESC LIMIT 1")
    suspend fun activeJourney(): JourneyEntity?

    @Query("SELECT * FROM journey WHERE status = 'ACTIVE' ORDER BY id DESC LIMIT 1")
    fun observeActiveJourney(): Flow<JourneyEntity?>

    @Query("SELECT * FROM journey WHERE status != 'CANCELLED' OR progressMeters > 0 ORDER BY id ASC")
    fun observeJourneys(): Flow<List<JourneyEntity>>

    @Query("SELECT * FROM journey WHERE id = :id")
    suspend fun journey(id: Long): JourneyEntity?

    @Query("UPDATE journey SET progressMeters = :progress WHERE id = :id")
    suspend fun setProgress(id: Long, progress: Double)

    @Query("UPDATE journey SET progressMeters = :progress, status = 'ARRIVED', finishedAtMs = :now WHERE id = :id")
    suspend fun markArrived(id: Long, progress: Double, now: Long)

    @Query("UPDATE journey SET status = 'CANCELLED', finishedAtMs = :now WHERE id = :id AND status = 'ACTIVE'")
    suspend fun cancel(id: Long, now: Long)

    @Insert
    suspend fun insertVisit(v: PlaceVisitEntity): Long

    @Query("SELECT * FROM place_visit ORDER BY journeyId ASC, atMeters ASC, id ASC")
    fun observeVisits(): Flow<List<PlaceVisitEntity>>

    @Query("SELECT * FROM place_visit WHERE resolved = 0 ORDER BY id ASC LIMIT :limit")
    suspend fun unresolved(limit: Int): List<PlaceVisitEntity>

    @Query("UPDATE place_visit SET city = :city, country = :country, countryCode = :cc, resolved = 1 WHERE id = :id")
    suspend fun resolveVisit(id: Long, city: String?, country: String?, cc: String?)

    @Query("SELECT COALESCE(MAX(atMeters), -1) FROM place_visit WHERE journeyId = :journeyId")
    suspend fun lastVisitMeters(journeyId: Long): Double
}

/** Schreibt Meter in dieselbe Transaktion wie die Tagesschritte (siehe StepRecorder). */
class RoomTravelLedger(private val dao: TripDao) : TravelLedger {
    override suspend fun credit(date: LocalDate, meters: Double) {
        val state = dao.getState() ?: return
        if (!state.enabled) return
        dao.addToPool(meters)
        val key = date.toString()
        dao.ensureDaily(key)
        dao.addToDaily(key, meters)
    }
}

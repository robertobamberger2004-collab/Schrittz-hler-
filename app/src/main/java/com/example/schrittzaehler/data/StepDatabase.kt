package com.example.schrittzaehler.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import com.example.schrittzaehler.core.StepStore
import com.example.schrittzaehler.core.TrackerState
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/** Ein Tag = eine Zeile. [date] ist ISO-8601 (yyyy-MM-dd), sortiert dadurch chronologisch. */
@Entity(tableName = "daily_steps")
data class DailyStepsEntity(
    @PrimaryKey val date: String,
    val steps: Int,
)

/** Einzeilige Tabelle (id = 1) für den Zustand des Trackers. */
@Entity(tableName = "tracker_state")
data class TrackerStateEntity(
    @PrimaryKey val id: Int = 1,
    val lastCounter: Long?,
    val lastTimestampNanos: Long,
    val bootId: Int,
    val lastWallMs: Long,
)

@Dao
interface StepDao {
    @Query("SELECT * FROM daily_steps WHERE date >= :fromDate ORDER BY date ASC")
    fun observeSince(fromDate: String): Flow<List<DailyStepsEntity>>

    // Bewusst kein "UPSERT ... ON CONFLICT": Android 10 (API 29) liefert SQLite 3.22, Upsert gibt es erst ab 3.24.
    @Query("INSERT OR IGNORE INTO daily_steps(date, steps) VALUES (:date, 0)")
    suspend fun ensureDay(date: String)

    @Query("UPDATE daily_steps SET steps = steps + :delta WHERE date = :date")
    suspend fun addToDay(date: String, delta: Int)

    @Query("SELECT * FROM tracker_state WHERE id = 1")
    suspend fun getState(): TrackerStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putState(state: TrackerStateEntity)
}

@Database(
    entities = [
        DailyStepsEntity::class, TrackerStateEntity::class,
        TripStateEntity::class, JourneyEntity::class, PlaceVisitEntity::class, TripDailyEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class StepDatabase : RoomDatabase() {
    abstract fun stepDao(): StepDao
    abstract fun tripDao(): TripDao

    companion object {
        fun create(context: Context): StepDatabase =
            Room.databaseBuilder(context.applicationContext, StepDatabase::class.java, "steps.db")
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}

/**
 * 1 -> 2: nur neue Tabellen für die Weltreise; die Schritt-Tabellen bleiben unberührt.
 * Die SQL-Texte müssen exakt dem von Room exportierten Schema (schemas/.../2.json) entsprechen.
 */
val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `trip_state` (`id` INTEGER NOT NULL, `poolMeters` REAL NOT NULL, `enabled` INTEGER NOT NULL, PRIMARY KEY(`id`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `journey` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `startLat` REAL NOT NULL, `startLon` REAL NOT NULL, `startName` TEXT NOT NULL, `destLat` REAL NOT NULL, `destLon` REAL NOT NULL, `destName` TEXT NOT NULL, `routeFile` TEXT NOT NULL, `totalMeters` REAL NOT NULL, `ferryMeters` REAL NOT NULL, `progressMeters` REAL NOT NULL, `status` TEXT NOT NULL, `startedAtMs` INTEGER NOT NULL, `finishedAtMs` INTEGER)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `place_visit` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `journeyId` INTEGER NOT NULL, `lat` REAL NOT NULL, `lon` REAL NOT NULL, `atMeters` REAL NOT NULL, `city` TEXT, `country` TEXT, `countryCode` TEXT, `resolved` INTEGER NOT NULL, `kind` TEXT NOT NULL, `atMs` INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `trip_daily` (`date` TEXT NOT NULL, `meters` REAL NOT NULL, PRIMARY KEY(`date`))")
    }
}

/** Room-Implementierung der Persistenz-Abstraktion aus dem Kern. */
class RoomStepStore(private val db: StepDatabase) : StepStore {
    private val dao = db.stepDao()

    override suspend fun <T> inTransaction(block: suspend () -> T): T = db.withTransaction { block() }

    override suspend fun loadState(): TrackerState =
        dao.getState()?.let {
            TrackerState(
                lastCounter = it.lastCounter,
                lastTimestampNanos = it.lastTimestampNanos,
                bootId = it.bootId,
                lastWallMs = it.lastWallMs,
            )
        } ?: TrackerState()

    override suspend fun saveState(state: TrackerState) {
        dao.putState(
            TrackerStateEntity(
                lastCounter = state.lastCounter,
                lastTimestampNanos = state.lastTimestampNanos,
                bootId = state.bootId,
                lastWallMs = state.lastWallMs,
            ),
        )
    }

    override suspend fun addSteps(date: LocalDate, steps: Int) {
        val key = date.toString()
        dao.ensureDay(key)
        dao.addToDay(key, steps)
    }
}

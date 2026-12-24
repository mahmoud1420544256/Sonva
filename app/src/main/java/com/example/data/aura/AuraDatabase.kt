package com.example.data.aura

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

object AuraEventTypes {
  const val TRACK_SESSION = "TRACK_SESSION"
  const val FAVORITE_TOGGLE = "FAVORITE_TOGGLE"
  const val PLAYLIST_ACTION = "PLAYLIST_ACTION"
  const val PROFILE_APPLIED = "PROFILE_APPLIED"
  const val SOUND_ADJUSTED = "SOUND_ADJUSTED"
  const val DEVICE_CHANGED = "DEVICE_CHANGED"
  const val VIDEO_SESSION = "VIDEO_SESSION"
  const val SCREEN_VISIT = "SCREEN_VISIT"
  const val CANVAS_UPDATED = "CANVAS_UPDATED"
  const val VERSE_ACTION = "VERSE_ACTION"
  const val ECHO_INTERACTION = "ECHO_INTERACTION"
  const val SUGGESTION_FEEDBACK = "SUGGESTION_FEEDBACK"
  const val LIBRARY_SYNC = "LIBRARY_SYNC"
}

@Entity(
  tableName = "aura_events",
  indices = [
    Index(value = ["timestampMs"]),
    Index(value = ["eventType"]),
    Index(value = ["mediaId"]),
  ],
)
data class AuraEventEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val eventType: String,
  val mediaId: String = "",
  val artist: String = "",
  val title: String = "",
  val reasonOrDetail: String = "",
  val pauseOrigin: String = "USER",
  val listenedMs: Long = 0L,
  val durationMs: Long = 0L,
  val completionRatio: Float = 0f,
  val timestampMs: Long,
  val hourOfDay: Int,
  val dayOfWeek: Int,
  val isWeekend: Boolean,
  val deviceKey: String = "",
  val profileId: Long? = null,
)

@Entity(
  tableName = "aura_sessions",
  indices = [Index(value = ["startedAtMs"])],
)
data class AuraSessionEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val startedAtMs: Long,
  val endedAtMs: Long,
  val totalListenedMs: Long,
  val tracksPlayed: Int,
  val tracksCompleted: Int,
  val tracksSkipped: Int,
  val hourOfDay: Int,
  val isWeekend: Boolean,
)

@Entity(
  tableName = "aura_feedback",
  indices = [
    Index(value = ["suggestionKey"]),
    Index(value = ["timestampMs"]),
  ],
)
data class AuraFeedbackEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val suggestionKey: String,
  val suggestionKind: String,
  val outcome: String,
  val timestampMs: Long,
)

@Entity(
  tableName = "aura_habit_states",
  indices = [Index(value = ["domain", "habitKey"], unique = true)],
)
data class AuraHabitStateEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val domain: String,
  val habitKey: String,
  val longTermScore: Float = 0f,
  val recentScore: Float = 0f,
  val sampleCount: Int = 0,
  val lastUpdatedMs: Long = 0L,
  val metadata: String = "",
)

@Entity(
  tableName = "new_audio_discoveries",
  indices = [
    Index(value = ["trackId"]),
    Index(value = ["status"]),
    Index(value = ["discoveredAtMs"]),
  ],
)
data class NewAudioDiscoveryEntity(
  @PrimaryKey val trackKey: String,
  val trackId: String,
  val title: String,
  val artist: String,
  val uri: String,
  val durationMs: Long = 0L,
  val sizeBytes: Long = 0L,
  val discoveredAtMs: Long,
  val echoNotifiedAtMs: Long = 0L,
  val auraSurfacedAtMs: Long = 0L,
  val lastRemindedAtMs: Long = 0L,
  val reminderCount: Int = 0,
  val dismissCount: Int = 0,
  val status: String = NewAudioDiscoveryStatus.PENDING,
  val nextEligibleReminderAtMs: Long = 0L,
  val resolvedAtMs: Long = 0L,
)

@Dao
interface AuraEventDao {
  @Query("SELECT * FROM aura_events ORDER BY timestampMs DESC, id DESC LIMIT :limit")
  fun observeRecent(limit: Int = 800): Flow<List<AuraEventEntity>>

  @Query("SELECT * FROM aura_events ORDER BY timestampMs DESC, id DESC LIMIT :limit")
  suspend fun getRecent(limit: Int = 800): List<AuraEventEntity>

  @Insert
  suspend fun insert(event: AuraEventEntity): Long

  @Query("SELECT COUNT(*) FROM aura_events")
  suspend fun count(): Int

  @Query("SELECT MIN(timestampMs) FROM aura_events")
  suspend fun earliestTimestamp(): Long?

  @Query(
    """
    DELETE FROM aura_events WHERE id NOT IN (
      SELECT id FROM aura_events ORDER BY timestampMs DESC, id DESC LIMIT :maxRows
    )
    """
  )
  suspend fun pruneOldest(maxRows: Int)

  @Query("DELETE FROM aura_events")
  suspend fun clearAll()
}

@Dao
interface AuraSessionDao {
  @Query("SELECT * FROM aura_sessions ORDER BY endedAtMs DESC, id DESC LIMIT :limit")
  fun observeRecent(limit: Int = 150): Flow<List<AuraSessionEntity>>

  @Query("SELECT * FROM aura_sessions ORDER BY endedAtMs DESC, id DESC LIMIT :limit")
  suspend fun getRecent(limit: Int = 150): List<AuraSessionEntity>

  @Query("SELECT * FROM aura_sessions ORDER BY endedAtMs DESC, id DESC LIMIT 1")
  suspend fun latest(): AuraSessionEntity?

  @Insert
  suspend fun insert(session: AuraSessionEntity): Long

  @Update
  suspend fun update(session: AuraSessionEntity)

  @Query(
    """
    DELETE FROM aura_sessions WHERE id NOT IN (
      SELECT id FROM aura_sessions ORDER BY endedAtMs DESC, id DESC LIMIT :maxRows
    )
    """
  )
  suspend fun pruneOldest(maxRows: Int)

  @Query("DELETE FROM aura_sessions")
  suspend fun clearAll()
}

@Dao
interface AuraFeedbackDao {
  @Query("SELECT * FROM aura_feedback ORDER BY timestampMs DESC, id DESC LIMIT :limit")
  fun observeRecent(limit: Int = 200): Flow<List<AuraFeedbackEntity>>

  @Query("SELECT * FROM aura_feedback ORDER BY timestampMs DESC, id DESC LIMIT :limit")
  suspend fun getRecent(limit: Int = 200): List<AuraFeedbackEntity>

  @Insert
  suspend fun insert(entry: AuraFeedbackEntity): Long

  @Query(
    """
    DELETE FROM aura_feedback WHERE id NOT IN (
      SELECT id FROM aura_feedback ORDER BY timestampMs DESC, id DESC LIMIT :maxRows
    )
    """
  )
  suspend fun pruneOldest(maxRows: Int)

  @Query("DELETE FROM aura_feedback")
  suspend fun clearAll()
}

@Dao
interface AuraHabitStateDao {
  @Query("SELECT * FROM aura_habit_states ORDER BY lastUpdatedMs DESC LIMIT :limit")
  fun observeAll(limit: Int = 250): Flow<List<AuraHabitStateEntity>>

  @Query("SELECT * FROM aura_habit_states WHERE domain = :domain AND habitKey = :habitKey LIMIT 1")
  suspend fun find(domain: String, habitKey: String): AuraHabitStateEntity?

  @Query("SELECT * FROM aura_habit_states ORDER BY lastUpdatedMs DESC LIMIT :limit")
  suspend fun getAll(limit: Int = 250): List<AuraHabitStateEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(state: AuraHabitStateEntity): Long

  @Query(
    """
    DELETE FROM aura_habit_states WHERE id NOT IN (
      SELECT id FROM aura_habit_states ORDER BY lastUpdatedMs DESC, id DESC LIMIT :maxRows
    )
    """
  )
  suspend fun pruneOldest(maxRows: Int)

  @Query("DELETE FROM aura_habit_states")
  suspend fun clearAll()
}

@Dao
interface NewAudioDiscoveryDao {
  @Query("SELECT * FROM new_audio_discoveries ORDER BY discoveredAtMs DESC LIMIT :limit")
  fun observeAll(limit: Int = 200): Flow<List<NewAudioDiscoveryEntity>>

  @Query("SELECT * FROM new_audio_discoveries ORDER BY discoveredAtMs DESC LIMIT :limit")
  suspend fun getAll(limit: Int = 200): List<NewAudioDiscoveryEntity>

  @Query("SELECT * FROM new_audio_discoveries WHERE trackKey = :trackKey LIMIT 1")
  suspend fun findByKey(trackKey: String): NewAudioDiscoveryEntity?

  @Query("SELECT * FROM new_audio_discoveries WHERE trackKey IN (:trackKeys)")
  suspend fun findByKeys(trackKeys: List<String>): List<NewAudioDiscoveryEntity>

  @Query("SELECT * FROM new_audio_discoveries WHERE trackId = :trackId")
  suspend fun findByTrackId(trackId: String): List<NewAudioDiscoveryEntity>

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertAllIgnore(items: List<NewAudioDiscoveryEntity>)

  @Update
  suspend fun update(item: NewAudioDiscoveryEntity)

  @Query(
    """
    UPDATE new_audio_discoveries
    SET status = :playedStatus, resolvedAtMs = :nowMs
    WHERE trackId = :trackId AND status != :playedStatus
    """
  )
  suspend fun markPlayedByTrackId(
    trackId: String,
    nowMs: Long,
    playedStatus: String = NewAudioDiscoveryStatus.PLAYED,
  ): Int

  @Query(
    """
    UPDATE new_audio_discoveries
    SET echoNotifiedAtMs = :notifiedAtMs, nextEligibleReminderAtMs = :nextEligibleMs
    WHERE trackKey = :trackKey AND echoNotifiedAtMs = 0
    """
  )
  suspend fun markEchoNotified(
    trackKey: String,
    notifiedAtMs: Long,
    nextEligibleMs: Long,
  )

  @Query(
    """
    UPDATE new_audio_discoveries
    SET auraSurfacedAtMs = CASE WHEN auraSurfacedAtMs = 0 THEN :nowMs ELSE auraSurfacedAtMs END,
        lastRemindedAtMs = :nowMs,
        reminderCount = reminderCount + 1
    WHERE trackKey IN (:trackKeys) AND status = :pendingStatus
    """
  )
  suspend fun markSurfacedByAura(
    trackKeys: List<String>,
    nowMs: Long,
    pendingStatus: String = NewAudioDiscoveryStatus.PENDING,
  )

  @Query(
    """
    DELETE FROM new_audio_discoveries WHERE trackKey NOT IN (
      SELECT trackKey FROM new_audio_discoveries
      ORDER BY
        CASE WHEN status IN ('PLAYED', 'DISMISSED') THEN 1 ELSE 0 END ASC,
        discoveredAtMs DESC
      LIMIT :maxRows
    )
    """
  )
  suspend fun pruneOldest(maxRows: Int)

  @Query("DELETE FROM new_audio_discoveries")
  suspend fun clearAll()
}

@Database(
  entities = [
    AuraEventEntity::class,
    AuraSessionEntity::class,
    AuraFeedbackEntity::class,
    AuraHabitStateEntity::class,
    NewAudioDiscoveryEntity::class,
  ],
  version = 3,
  exportSchema = false,
)
abstract class AuraDatabase : RoomDatabase() {
  abstract fun eventDao(): AuraEventDao
  abstract fun sessionDao(): AuraSessionDao
  abstract fun feedbackDao(): AuraFeedbackDao
  abstract fun habitStateDao(): AuraHabitStateDao
  abstract fun newAudioDiscoveryDao(): NewAudioDiscoveryDao

  companion object {
    const val DB_NAME = "sonva_aura.db"
    const val MAX_EVENTS = 800
    const val MAX_SESSIONS = 150
    const val MAX_FEEDBACK = 200
    const val MAX_HABIT_STATES = 250
    const val MAX_NEW_DISCOVERIES = 200

    val MIGRATION_1_2 = object : Migration(1, 2) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `aura_feedback` (
            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            `suggestionKey` TEXT NOT NULL,
            `suggestionKind` TEXT NOT NULL,
            `outcome` TEXT NOT NULL,
            `timestampMs` INTEGER NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_aura_feedback_suggestionKey` ON `aura_feedback` (`suggestionKey`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_aura_feedback_timestampMs` ON `aura_feedback` (`timestampMs`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `aura_habit_states` (
            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            `domain` TEXT NOT NULL,
            `habitKey` TEXT NOT NULL,
            `longTermScore` REAL NOT NULL,
            `recentScore` REAL NOT NULL,
            `sampleCount` INTEGER NOT NULL,
            `lastUpdatedMs` INTEGER NOT NULL,
            `metadata` TEXT NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_aura_habit_states_domain_habitKey` ON `aura_habit_states` (`domain`, `habitKey`)")
      }
    }

    val MIGRATION_2_3 = object : Migration(2, 3) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `new_audio_discoveries` (
            `trackKey` TEXT NOT NULL PRIMARY KEY,
            `trackId` TEXT NOT NULL,
            `title` TEXT NOT NULL,
            `artist` TEXT NOT NULL,
            `uri` TEXT NOT NULL,
            `durationMs` INTEGER NOT NULL,
            `sizeBytes` INTEGER NOT NULL,
            `discoveredAtMs` INTEGER NOT NULL,
            `echoNotifiedAtMs` INTEGER NOT NULL,
            `auraSurfacedAtMs` INTEGER NOT NULL,
            `lastRemindedAtMs` INTEGER NOT NULL,
            `reminderCount` INTEGER NOT NULL,
            `dismissCount` INTEGER NOT NULL,
            `status` TEXT NOT NULL,
            `nextEligibleReminderAtMs` INTEGER NOT NULL,
            `resolvedAtMs` INTEGER NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_new_audio_discoveries_trackId` ON `new_audio_discoveries` (`trackId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_new_audio_discoveries_status` ON `new_audio_discoveries` (`status`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_new_audio_discoveries_discoveredAtMs` ON `new_audio_discoveries` (`discoveredAtMs`)")
      }
    }

    @Volatile
    private var INSTANCE: AuraDatabase? = null

    fun getInstance(context: Context): AuraDatabase {
      return INSTANCE ?: synchronized(this) {
        INSTANCE ?: Room.databaseBuilder(
          context.applicationContext,
          AuraDatabase::class.java,
          DB_NAME,
        )
          .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
          .build()
          .also { INSTANCE = it }
      }
    }

    internal fun inMemory(context: Context): AuraDatabase =
      Room.inMemoryDatabaseBuilder(
        context.applicationContext,
        AuraDatabase::class.java,
      )
        .allowMainThreadQueries()
        .build()
  }
}

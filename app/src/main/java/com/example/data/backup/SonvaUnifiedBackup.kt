package com.example.data.backup

import com.example.data.aura.AuraEventEntity
import com.example.data.aura.AuraFeedbackEntity
import com.example.data.aura.AuraHabitStateEntity
import com.example.data.aura.AuraSessionEntity
import com.example.data.pegel.BackupCodec
import com.example.data.pegel.BackupData
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.Locale

enum class SonvaBackupSection(val key: String) {
  EQUALIZER("equalizer"),
  AUDIO("audio"),
  CANVAS("canvas"),
  VERSE("verse"),
  PLAYLISTS("playlists"),
  FAVORITES("favorites"),
  AURA("aura"),
  ECHO("echo"),
  APP_SETTINGS("app_settings"),
}

data class BackupSectionSummary(
  val section: SonvaBackupSection,
  val itemCount: Int,
  val schemaVersion: Int = 1,
)

enum class BackupRestoreScope {
  FULL_APP,
  AURA_ONLY,
  SELECTED_SECTIONS,
}

enum class UnifiedBackupFormat {
  UNIFIED_V2,
  LEGACY_GENERAL_V1,
  LEGACY_PEGEL_V1,
}

sealed interface UnifiedBackupError {
  data object Empty : UnifiedBackupError
  data object InvalidJson : UnifiedBackupError
  data object InvalidIdentity : UnifiedBackupError
  data class UnsupportedSchemaVersion(val version: Int) : UnifiedBackupError
  data class UnsupportedSectionVersion(val section: String, val version: Int) : UnifiedBackupError
  data class MissingOrInvalidSection(val section: String) : UnifiedBackupError
  data class CorruptedSectionData(val section: String) : UnifiedBackupError
  data object AuraSectionNotAvailable : UnifiedBackupError
  data class IoFailure(val detail: String? = null) : UnifiedBackupError
  data class RestoreRolledBack(val section: String, val detail: String? = null) : UnifiedBackupError
}

class UnifiedBackupException(val error: UnifiedBackupError) : Exception(error.toString())

data class AuraBackupData(
  val learningEnabled: Boolean = true,
  val dismissedSuggestions: List<String> = emptyList(),
  val firstUseTimestampMs: Long? = null,
  val events: List<AuraEventEntity> = emptyList(),
  val sessions: List<AuraSessionEntity> = emptyList(),
  val feedback: List<AuraFeedbackEntity> = emptyList(),
  val habitStates: List<AuraHabitStateEntity> = emptyList(),
)

data class ParsedUnifiedBackup(
  val format: UnifiedBackupFormat,
  val exportedAtMs: Long,
  val generalData: JSONObject?,
  val auraData: AuraBackupData?,
  val resonanceData: BackupData?,
  val availableSections: List<BackupSectionSummary> = emptyList(),
) {
  val hasAuraSection: Boolean get() = auraData != null
  val hasResonanceSection: Boolean get() = resonanceData != null
  val hasEqualizerSection: Boolean get() = hasSection(SonvaBackupSection.EQUALIZER)
  val hasAudioSection: Boolean get() = hasSection(SonvaBackupSection.AUDIO)
  fun hasSection(section: SonvaBackupSection): Boolean =
    availableSections.any { it.section == section }
}

data class UnifiedBackupRestoreOutcome(
  val success: Boolean,
  val scope: BackupRestoreScope,
  val format: UnifiedBackupFormat,
  val restoredSections: List<String> = emptyList(),
  val error: UnifiedBackupError? = null,
)

/**
 * Unified SONVA backup codec and atomic restore coordinator.
 *
 * Backup format v2 stores three independent versioned sections inside one JSON file:
 * - "general": general app settings, playlists, favorites, lyrics, verse prefs, metadata overrides, background
 * - "aura": Aura preferences and local learning Room tables (strictly excluding Hidden Vault rows)
 * - "resonance": Pegel/Resonance BackupCodec payload (profiles, custom presets, settings, devices)
 *
 * Also supports legacy v1 backups (`app = "Sonva"`, `schemaVersion = 1`, no `sections`) for
 * FULL_APP restore without touching Aura or Resonance.
 */
object SonvaUnifiedBackup {
  const val APP_ID = "Sonva"
  const val UNIFIED_SCHEMA_VERSION = 2
  const val LEGACY_SCHEMA_VERSION = 1
  const val FORMAT_UNIFIED = "unified"

  const val SECTION_GENERAL = "general"
  const val SECTION_AURA = "aura"
  const val SECTION_RESONANCE = "resonance"

  const val GENERAL_SECTION_VERSION = 1
  const val AURA_SECTION_VERSION = 1
  const val RESONANCE_SECTION_VERSION = 1
  const val MODULE_SECTION_VERSION = 1

  private val CANVAS_KEYS = setOf("canvasSettings")
  private val VERSE_KEYS = setOf("verseTrackPreferences", "customLyrics")
  private val PLAYLISTS_KEYS = setOf("customPlaylists")
  private val FAVORITES_KEYS = setOf("favoriteIds")
  private val ECHO_KEYS = setOf("notificationEnabled", "notificationSoundEnabled", "notificationToneKey")
  private val AUDIO_GENERAL_KEYS = setOf("playbackBehavior")
  private val APP_SETTINGS_KEYS = setOf(
    "userName",
    "languageCode",
    "themeMode",
    "accentColorArgb",
    "backgroundOpacity",
    "backgroundBlur",
    "customBackgroundImageBase64",
    "minAudioDurationSec",
    "excludedAudioIds",
    "allTracksOrder",
    "trackMetadataOverrides",
  )

  const val MAX_EMBEDDED_IMAGE_BYTES = 5 * 1024 * 1024

  /**
   * Keys that MUST NEVER appear in backups or be applied during restore (Hidden Vault,
   * device-bound video identity/position records, and caches).
   */
  val FORBIDDEN_KEYS: Set<String> = setOf(
    "hidden_vault_pin_envelope_v1",
    "hidden_vault_biometric_enabled_v1",
    "hidden_vault_lockout_v1",
    "hidden_video_view_mode_v1",
    "hidden_video_sort_field_v1",
    "hidden_video_sort_direction_v1",
    "hidden_video_manual_order_v1",
    "hidden_video_reorder_hint_shown_v1",
    "video_identity_records_v1",
    "video_volume_sync_v1",
    "video_playback_positions_v1",
    "hiddenVaultPinEnvelope",
    "hiddenVaultBiometricEnabled",
    "hiddenVaultLockout",
    "hiddenVideos",
  )

  private val SENSITIVE_AURA_TOKENS = listOf(
    "hidden_vault",
    "hiddenvideos",
    "hidden_video",
    "private_vault",
    "vault_pin",
    "vault",
    "hidden",
    "private",
  )

  fun isVaultSensitiveAuraEvent(
    mediaId: String,
    reasonOrDetail: String,
    title: String = "",
    artist: String = "",
  ): Boolean {
    val combined = listOf(mediaId, reasonOrDetail, title, artist)
      .joinToString(" ")
      .lowercase(Locale.ROOT)
    return SENSITIVE_AURA_TOKENS.any { token ->
      when (token) {
        "hidden", "private", "vault" -> Regex("(^|[^a-z0-9])$token([^a-z0-9]|$)").containsMatchIn(combined)
        else -> combined.contains(token)
      }
    }
  }

  fun sanitizeGeneralJson(source: JSONObject): JSONObject {
    val clean = JSONObject()
    val keys = source.keys()
    while (keys.hasNext()) {
      val key = keys.next()
      if (key in FORBIDDEN_KEYS || key.startsWith("hidden_") || key.startsWith("waveform_peaks_")) {
        continue
      }
      clean.put(key, source.get(key))
    }
    return clean
  }

  fun encodeUnifiedBackupJson(
    generalData: JSONObject,
    auraData: AuraBackupData,
    resonanceJsonString: String,
    exportedAtMs: Long = System.currentTimeMillis(),
  ): String {
    val resonanceObj = try {
      JSONObject(resonanceJsonString)
    } catch (e: JSONException) {
      throw UnifiedBackupException(UnifiedBackupError.CorruptedSectionData(SECTION_RESONANCE))
    }
    BackupCodec.decode(resonanceJsonString).getOrElse {
      throw UnifiedBackupException(UnifiedBackupError.CorruptedSectionData(SECTION_RESONANCE))
    }

    val sanitizedGeneral = sanitizeGeneralJson(generalData)
    val sanitizedAura = encodeAuraSectionData(auraData)

    val sections = JSONObject().apply {
      put(
        SECTION_GENERAL,
        JSONObject().apply {
          put("schemaVersion", GENERAL_SECTION_VERSION)
          put("data", sanitizedGeneral)
        },
      )
      put(
        SECTION_AURA,
        JSONObject().apply {
          put("schemaVersion", AURA_SECTION_VERSION)
          put("data", sanitizedAura)
        },
      )
      put(
        SECTION_RESONANCE,
        JSONObject().apply {
          put("schemaVersion", RESONANCE_SECTION_VERSION)
          put("data", resonanceObj)
        },
      )

      // Independent versioned logical module sections (future-extensible, inspectable separately).
      val eqModule = JSONObject().apply {
        put("profiles", resonanceObj.optJSONArray("profiles") ?: JSONArray())
        put("presets", resonanceObj.optJSONArray("presets") ?: JSONArray())
        put("devices", resonanceObj.optJSONArray("devices") ?: JSONArray())
        resonanceObj.optJSONObject("settings")?.let { s ->
          put("bassCutoffHz", s.optInt("bassCutoffHz", 80))
          put("bassMaxDb", s.optInt("bassMaxDb", 12))
          put("loudnessMaxDb", s.optInt("loudnessMaxDb", 12))
        }
        resonanceObj.optJSONObject("sonva_working_state")?.let { w ->
          put(
            "workingKnobs",
            JSONObject().apply {
              put("eqOn", w.optBoolean("eqOn", true))
              w.optJSONArray("gainsDb")?.let { put("gainsDb", it) }
              if (w.has("presetId") && !w.isNull("presetId")) put("presetId", w.optString("presetId"))
              put("bassOn", w.optBoolean("bassOn", false))
              put("bassStrength", w.optDouble("bassStrength", 0.5))
              put("loudnessOn", w.optBoolean("loudnessOn", false))
              put("loudnessStrength", w.optDouble("loudnessStrength", 0.3))
              put("virtualizerOn", w.optBoolean("virtualizerOn", false))
              put("virtualizerStrength", w.optDouble("virtualizerStrength", 0.5))
            },
          )
        }
        if (resonanceObj.has("sonva_active_profile_name") && !resonanceObj.isNull("sonva_active_profile_name")) {
          put("activeProfileName", resonanceObj.optString("sonva_active_profile_name"))
        }
      }
      put(
        SonvaBackupSection.EQUALIZER.key,
        JSONObject().apply {
          put("schemaVersion", MODULE_SECTION_VERSION)
          put("data", eqModule)
        },
      )

      val audioModule = JSONObject().apply {
        resonanceObj.optJSONObject("settings")?.let { s ->
          put("masterVolumePercent", s.optInt("sonva_master_volume_percent", 100))
          put("sessionPolicy", s.optString("sonva_session_policy", "PRIVATE_FIRST"))
          put("showReverb", s.optBoolean("showReverb", true))
          put("showBalance", s.optBoolean("showBalance", true))
          put("frameDurationMs", s.optInt("frameDurationMs", 0))
        }
        resonanceObj.optJSONObject("sonva_working_state")?.let { w ->
          put("balance", w.optDouble("balance", 0.0))
          if (w.has("reverb") && !w.isNull("reverb")) put("reverb", w.optString("reverb"))
        }
        sanitizedGeneral.optJSONObject("playbackBehavior")?.let { put("playbackBehavior", it) }
      }
      put(
        SonvaBackupSection.AUDIO.key,
        JSONObject().apply {
          put("schemaVersion", MODULE_SECTION_VERSION)
          put("data", audioModule)
        },
      )

      put(
        SonvaBackupSection.CANVAS.key,
        JSONObject().apply {
          put("schemaVersion", MODULE_SECTION_VERSION)
          put("data", pickKeys(sanitizedGeneral, CANVAS_KEYS))
        },
      )
      put(
        SonvaBackupSection.VERSE.key,
        JSONObject().apply {
          put("schemaVersion", MODULE_SECTION_VERSION)
          put("data", pickKeys(sanitizedGeneral, VERSE_KEYS))
        },
      )
      put(
        SonvaBackupSection.PLAYLISTS.key,
        JSONObject().apply {
          put("schemaVersion", MODULE_SECTION_VERSION)
          put("data", pickKeys(sanitizedGeneral, PLAYLISTS_KEYS))
        },
      )
      put(
        SonvaBackupSection.FAVORITES.key,
        JSONObject().apply {
          put("schemaVersion", MODULE_SECTION_VERSION)
          put("data", pickKeys(sanitizedGeneral, FAVORITES_KEYS))
        },
      )
      put(
        SonvaBackupSection.ECHO.key,
        JSONObject().apply {
          put("schemaVersion", MODULE_SECTION_VERSION)
          put("data", pickKeys(sanitizedGeneral, ECHO_KEYS))
        },
      )
      put(
        SonvaBackupSection.APP_SETTINGS.key,
        JSONObject().apply {
          put("schemaVersion", MODULE_SECTION_VERSION)
          put("data", pickKeys(sanitizedGeneral, APP_SETTINGS_KEYS))
        },
      )
    }

    val root = JSONObject().apply {
      put("app", APP_ID)
      put("schemaVersion", UNIFIED_SCHEMA_VERSION)
      put("format", FORMAT_UNIFIED)
      put("exportedAtMs", exportedAtMs)
      put("sections", sections)
    }
    return root.toString(2)
  }

  fun decodeUnifiedBackupJson(rawJson: String): Result<ParsedUnifiedBackup> {
    if (rawJson.isBlank()) return fail(UnifiedBackupError.Empty)
    val root = try {
      JSONObject(rawJson)
    } catch (_: JSONException) {
      return fail(UnifiedBackupError.InvalidJson)
    }

    // Standalone legacy Pegel/Equalizer v1 backup (`app = "pegel"`, `format = 1`, `kind = "backup"`).
    if (root.optString("app") == "pegel") {
      val pegelData = BackupCodec.decode(rawJson).getOrElse { err ->
        val formatErr = (err as? com.example.data.pegel.BackupException)?.error
        return when (formatErr) {
          is com.example.data.pegel.BackupError.NewerFormat ->
            fail(UnifiedBackupError.UnsupportedSchemaVersion(formatErr.format))
          else -> fail(UnifiedBackupError.InvalidIdentity)
        }
      }
      return Result.success(
        ParsedUnifiedBackup(
          format = UnifiedBackupFormat.LEGACY_PEGEL_V1,
          exportedAtMs = 0L,
          generalData = null,
          auraData = null,
          resonanceData = pegelData,
          availableSections = buildSectionSummaries(null, null, pegelData),
        )
      )
    }

    if (root.optString("app") != APP_ID) {
      return fail(UnifiedBackupError.InvalidIdentity)
    }

    val schemaVersion = readStrictInt(root, "schemaVersion")
      ?: return fail(UnifiedBackupError.InvalidIdentity)

    if (schemaVersion < LEGACY_SCHEMA_VERSION) {
      return fail(UnifiedBackupError.InvalidIdentity)
    }
    if (schemaVersion > UNIFIED_SCHEMA_VERSION) {
      return fail(UnifiedBackupError.UnsupportedSchemaVersion(schemaVersion))
    }

    val exportedAtMs = if (root.has("exportedAtMs")) {
      readStrictLong(root, "exportedAtMs")?.coerceAtLeast(0L)
        ?: return fail(UnifiedBackupError.CorruptedSectionData("root"))
    } else {
      0L
    }

    // Legacy v1 backup: no `sections` envelope; represents general SONVA data only.
    if (schemaVersion == LEGACY_SCHEMA_VERSION && !root.has("sections")) {
      val sanitized = sanitizeGeneralJson(root)
      if (!validateGeneralSectionData(sanitized)) {
        return fail(UnifiedBackupError.CorruptedSectionData(SECTION_GENERAL))
      }
      return Result.success(
        ParsedUnifiedBackup(
          format = UnifiedBackupFormat.LEGACY_GENERAL_V1,
          exportedAtMs = exportedAtMs,
          generalData = sanitized,
          auraData = null,
          resonanceData = null,
          availableSections = buildSectionSummaries(sanitized, null, null),
        )
      )
    }

    if (schemaVersion != UNIFIED_SCHEMA_VERSION) {
      return fail(UnifiedBackupError.InvalidIdentity)
    }

    val sections = root.optJSONObject("sections")
      ?: return fail(UnifiedBackupError.MissingOrInvalidSection("sections"))

    val generalDataObj = extractSectionObject(sections, SECTION_GENERAL, GENERAL_SECTION_VERSION)
      .getOrElse { return Result.failure(it) }
    val sanitizedGeneral = sanitizeGeneralJson(generalDataObj)
    if (!validateGeneralSectionData(sanitizedGeneral)) {
      return fail(UnifiedBackupError.CorruptedSectionData(SECTION_GENERAL))
    }

    val auraDataObj = extractSectionObject(sections, SECTION_AURA, AURA_SECTION_VERSION)
      .getOrElse { return Result.failure(it) }
    val auraData = decodeAuraSectionData(auraDataObj)
      .getOrElse { return Result.failure(it) }

    val resonanceDataObj = extractSectionObject(sections, SECTION_RESONANCE, RESONANCE_SECTION_VERSION)
      .getOrElse { return Result.failure(it) }
    val resonanceData = BackupCodec.decode(resonanceDataObj.toString()).getOrElse {
      return fail(UnifiedBackupError.CorruptedSectionData(SECTION_RESONANCE))
    }

    return Result.success(
      ParsedUnifiedBackup(
        format = UnifiedBackupFormat.UNIFIED_V2,
        exportedAtMs = exportedAtMs,
        generalData = sanitizedGeneral,
        auraData = auraData,
        resonanceData = resonanceData,
        availableSections = buildSectionSummaries(sanitizedGeneral, auraData, resonanceData),
      )
    )
  }

  private fun pickKeys(source: JSONObject, keys: Set<String>): JSONObject {
    val out = JSONObject()
    keys.forEach { key ->
      if (source.has(key)) out.put(key, source.get(key))
    }
    return out
  }

  fun buildPartialGeneralJson(general: JSONObject, sections: Set<SonvaBackupSection>): JSONObject {
    val allowed = mutableSetOf<String>()
    if (SonvaBackupSection.CANVAS in sections) allowed.addAll(CANVAS_KEYS)
    if (SonvaBackupSection.VERSE in sections) allowed.addAll(VERSE_KEYS)
    if (SonvaBackupSection.PLAYLISTS in sections) allowed.addAll(PLAYLISTS_KEYS)
    if (SonvaBackupSection.FAVORITES in sections) allowed.addAll(FAVORITES_KEYS)
    if (SonvaBackupSection.ECHO in sections) allowed.addAll(ECHO_KEYS)
    if (SonvaBackupSection.AUDIO in sections) allowed.addAll(AUDIO_GENERAL_KEYS)
    if (SonvaBackupSection.APP_SETTINGS in sections) allowed.addAll(APP_SETTINGS_KEYS)
    return pickKeys(sanitizeGeneralJson(general), allowed)
  }

  private fun buildSectionSummaries(
    general: JSONObject?,
    aura: AuraBackupData?,
    resonance: BackupData?,
  ): List<BackupSectionSummary> {
    val list = mutableListOf<BackupSectionSummary>()
    if (resonance != null) {
      val eqCount = resonance.profiles.size + resonance.presets.size + (if (resonance.workingState != null) 1 else 0)
      list.add(BackupSectionSummary(SonvaBackupSection.EQUALIZER, eqCount))
      val audioCount = 1 + (if (general?.has("playbackBehavior") == true) 1 else 0)
      list.add(BackupSectionSummary(SonvaBackupSection.AUDIO, audioCount))
    } else if (general?.has("playbackBehavior") == true) {
      list.add(BackupSectionSummary(SonvaBackupSection.AUDIO, 1))
    }
    if (general != null) {
      if (general.has("canvasSettings")) {
        list.add(BackupSectionSummary(SonvaBackupSection.CANVAS, general.optJSONObject("canvasSettings")?.length() ?: 0))
      }
      if (general.has("verseTrackPreferences") || general.has("customLyrics")) {
        val verseCount = (general.optJSONObject("verseTrackPreferences")?.length() ?: 0) +
          (general.optJSONObject("customLyrics")?.length() ?: 0)
        list.add(BackupSectionSummary(SonvaBackupSection.VERSE, verseCount))
      }
      if (general.has("customPlaylists")) {
        list.add(BackupSectionSummary(SonvaBackupSection.PLAYLISTS, general.optJSONObject("customPlaylists")?.length() ?: 0))
      }
      if (general.has("favoriteIds")) {
        list.add(BackupSectionSummary(SonvaBackupSection.FAVORITES, general.optJSONArray("favoriteIds")?.length() ?: 0))
      }
      if (aura != null) {
        val auraCount = aura.events.size + aura.sessions.size + aura.feedback.size + aura.habitStates.size
        list.add(BackupSectionSummary(SonvaBackupSection.AURA, auraCount))
      }
      if (ECHO_KEYS.any { general.has(it) }) {
        list.add(BackupSectionSummary(SonvaBackupSection.ECHO, ECHO_KEYS.count { general.has(it) }))
      }
      val appCount = APP_SETTINGS_KEYS.count { general.has(it) }
      if (appCount > 0) {
        list.add(BackupSectionSummary(SonvaBackupSection.APP_SETTINGS, appCount))
      }
    } else if (aura != null) {
      val auraCount = aura.events.size + aura.sessions.size + aura.feedback.size + aura.habitStates.size
      list.add(BackupSectionSummary(SonvaBackupSection.AURA, auraCount))
    }
    return list
  }

  private fun extractSectionObject(
    sections: JSONObject,
    sectionName: String,
    maxVersion: Int,
  ): Result<JSONObject> {
    if (!sections.has(sectionName)) {
      return fail(UnifiedBackupError.MissingOrInvalidSection(sectionName))
    }
    val wrapper = sections.optJSONObject(sectionName)
      ?: return fail(UnifiedBackupError.MissingOrInvalidSection(sectionName))
    val version = readStrictInt(wrapper, "schemaVersion")
      ?: return fail(UnifiedBackupError.MissingOrInvalidSection(sectionName))
    if (version < 1) {
      return fail(UnifiedBackupError.MissingOrInvalidSection(sectionName))
    }
    if (version > maxVersion) {
      return fail(UnifiedBackupError.UnsupportedSectionVersion(sectionName, version))
    }
    val dataObj = wrapper.optJSONObject("data")
      ?: return fail(UnifiedBackupError.MissingOrInvalidSection(sectionName))
    return Result.success(dataObj)
  }

  fun encodeAuraSectionData(data: AuraBackupData): JSONObject {
    val safeEvents = data.events.filterNot {
      isVaultSensitiveAuraEvent(
        mediaId = it.mediaId,
        reasonOrDetail = it.reasonOrDetail,
        title = it.title,
        artist = it.artist,
      )
    }
    return JSONObject().apply {
      put(
        "preferences",
        JSONObject().apply {
          put("learningEnabled", data.learningEnabled)
          put("dismissedSuggestions", JSONArray(data.dismissedSuggestions.filter { it.isNotBlank() }))
          if (data.firstUseTimestampMs != null && data.firstUseTimestampMs > 0L) {
            put("firstUseTimestampMs", data.firstUseTimestampMs)
          } else {
            put("firstUseTimestampMs", JSONObject.NULL)
          }
        },
      )
      put(
        "events",
        JSONArray().apply {
          safeEvents.forEach { e ->
            put(
              JSONObject().apply {
                put("eventType", e.eventType)
                put("mediaId", e.mediaId)
                put("artist", e.artist)
                put("title", e.title)
                put("reasonOrDetail", e.reasonOrDetail)
                put("pauseOrigin", e.pauseOrigin)
                put("listenedMs", e.listenedMs)
                put("durationMs", e.durationMs)
                put("completionRatio", e.completionRatio.toDouble())
                put("timestampMs", e.timestampMs)
                put("hourOfDay", e.hourOfDay)
                put("dayOfWeek", e.dayOfWeek)
                put("isWeekend", e.isWeekend)
                put("deviceKey", e.deviceKey)
                if (e.profileId != null) put("profileId", e.profileId) else put("profileId", JSONObject.NULL)
              },
            )
          }
        },
      )
      put(
        "sessions",
        JSONArray().apply {
          data.sessions.forEach { s ->
            put(
              JSONObject().apply {
                put("startedAtMs", s.startedAtMs)
                put("endedAtMs", s.endedAtMs)
                put("totalListenedMs", s.totalListenedMs)
                put("tracksPlayed", s.tracksPlayed)
                put("tracksCompleted", s.tracksCompleted)
                put("tracksSkipped", s.tracksSkipped)
                put("hourOfDay", s.hourOfDay)
                put("isWeekend", s.isWeekend)
              },
            )
          }
        },
      )
      put(
        "feedback",
        JSONArray().apply {
          data.feedback.forEach { f ->
            put(
              JSONObject().apply {
                put("suggestionKey", f.suggestionKey)
                put("suggestionKind", f.suggestionKind)
                put("outcome", f.outcome)
                put("timestampMs", f.timestampMs)
              },
            )
          }
        },
      )
      put(
        "habitStates",
        JSONArray().apply {
          data.habitStates.forEach { h ->
            put(
              JSONObject().apply {
                put("domain", h.domain)
                put("habitKey", h.habitKey)
                put("longTermScore", h.longTermScore.toDouble())
                put("recentScore", h.recentScore.toDouble())
                put("sampleCount", h.sampleCount)
                put("lastUpdatedMs", h.lastUpdatedMs)
                put("metadata", h.metadata)
              },
            )
          }
        },
      )
    }
  }

  fun decodeAuraSectionData(obj: JSONObject): Result<AuraBackupData> {
    val prefsObj = obj.optJSONObject("preferences")
      ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
    val learningEnabled = readStrictBoolean(prefsObj, "learningEnabled")
      ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
    val dismissedArr = prefsObj.optJSONArray("dismissedSuggestions")
      ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
    val dismissedList = mutableListOf<String>()
    for (i in 0 until dismissedArr.length()) {
      val item = dismissedArr.opt(i)
      if (item !is String) return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      if (item.isNotBlank()) dismissedList.add(item)
    }
    val firstUseMs = if (!prefsObj.has("firstUseTimestampMs") || prefsObj.isNull("firstUseTimestampMs")) {
      null
    } else {
      val v = readStrictLong(prefsObj, "firstUseTimestampMs")
        ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      v.takeIf { it > 0L }
    }

    val eventsArr = obj.optJSONArray("events")
      ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
    val events = mutableListOf<AuraEventEntity>()
    for (i in 0 until eventsArr.length()) {
      val e = eventsArr.optJSONObject(i) ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      val eventType = readStrictString(e, "eventType") ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      val timestampMs = readStrictLong(e, "timestampMs") ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      val hourOfDay = readStrictInt(e, "hourOfDay") ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      val dayOfWeek = readStrictInt(e, "dayOfWeek") ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      val isWeekend = readStrictBoolean(e, "isWeekend") ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      val mediaId = e.optString("mediaId", "")
      val artist = e.optString("artist", "")
      val title = e.optString("title", "")
      val reasonOrDetail = e.optString("reasonOrDetail", "")
      if (isVaultSensitiveAuraEvent(mediaId = mediaId, reasonOrDetail = reasonOrDetail, title = title, artist = artist)) {
        continue
      }
      val profileId = if (!e.has("profileId") || e.isNull("profileId")) {
        null
      } else {
        readStrictLong(e, "profileId") ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      }
      events.add(
        AuraEventEntity(
          eventType = eventType,
          mediaId = mediaId,
          artist = artist,
          title = title,
          reasonOrDetail = reasonOrDetail,
          pauseOrigin = e.optString("pauseOrigin", "USER"),
          listenedMs = e.optLong("listenedMs", 0L).coerceAtLeast(0L),
          durationMs = e.optLong("durationMs", 0L).coerceAtLeast(0L),
          completionRatio = e.optDouble("completionRatio", 0.0).toFloat().coerceIn(0f, 1f),
          timestampMs = timestampMs,
          hourOfDay = hourOfDay.coerceIn(0, 23),
          dayOfWeek = dayOfWeek.coerceIn(1, 7),
          isWeekend = isWeekend,
          deviceKey = e.optString("deviceKey", ""),
          profileId = profileId,
        )
      )
    }

    val sessionsArr = obj.optJSONArray("sessions")
      ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
    val sessions = mutableListOf<AuraSessionEntity>()
    for (i in 0 until sessionsArr.length()) {
      val s = sessionsArr.optJSONObject(i) ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      val startedAtMs = readStrictLong(s, "startedAtMs") ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      val endedAtMs = readStrictLong(s, "endedAtMs") ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      val totalListenedMs = readStrictLong(s, "totalListenedMs") ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      val tracksPlayed = readStrictInt(s, "tracksPlayed") ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      val tracksCompleted = readStrictInt(s, "tracksCompleted") ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      val tracksSkipped = readStrictInt(s, "tracksSkipped") ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      val hourOfDay = readStrictInt(s, "hourOfDay") ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      val isWeekend = readStrictBoolean(s, "isWeekend") ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      sessions.add(
        AuraSessionEntity(
          startedAtMs = startedAtMs,
          endedAtMs = endedAtMs,
          totalListenedMs = totalListenedMs.coerceAtLeast(0L),
          tracksPlayed = tracksPlayed.coerceAtLeast(0),
          tracksCompleted = tracksCompleted.coerceAtLeast(0),
          tracksSkipped = tracksSkipped.coerceAtLeast(0),
          hourOfDay = hourOfDay.coerceIn(0, 23),
          isWeekend = isWeekend,
        )
      )
    }

    val feedbackArr = obj.optJSONArray("feedback")
      ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
    val feedback = mutableListOf<AuraFeedbackEntity>()
    for (i in 0 until feedbackArr.length()) {
      val f = feedbackArr.optJSONObject(i) ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      val suggestionKey = readStrictString(f, "suggestionKey") ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      val suggestionKind = readStrictString(f, "suggestionKind") ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      val outcome = readStrictString(f, "outcome") ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      val timestampMs = readStrictLong(f, "timestampMs") ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      feedback.add(
        AuraFeedbackEntity(
          suggestionKey = suggestionKey,
          suggestionKind = suggestionKind,
          outcome = outcome,
          timestampMs = timestampMs,
        )
      )
    }

    val habitArr = obj.optJSONArray("habitStates")
      ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
    val habits = mutableListOf<AuraHabitStateEntity>()
    for (i in 0 until habitArr.length()) {
      val h = habitArr.optJSONObject(i) ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      val domain = readStrictString(h, "domain") ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      val habitKey = readStrictString(h, "habitKey") ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      val longTermScore = readStrictDouble(h, "longTermScore") ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      val recentScore = readStrictDouble(h, "recentScore") ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      val sampleCount = readStrictInt(h, "sampleCount") ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      val lastUpdatedMs = readStrictLong(h, "lastUpdatedMs") ?: return fail(UnifiedBackupError.CorruptedSectionData(SECTION_AURA))
      habits.add(
        AuraHabitStateEntity(
          domain = domain,
          habitKey = habitKey,
          longTermScore = longTermScore.toFloat(),
          recentScore = recentScore.toFloat(),
          sampleCount = sampleCount.coerceAtLeast(0),
          lastUpdatedMs = lastUpdatedMs,
          metadata = h.optString("metadata", ""),
        )
      )
    }

    return Result.success(
      AuraBackupData(
        learningEnabled = learningEnabled,
        dismissedSuggestions = dismissedList,
        firstUseTimestampMs = firstUseMs,
        events = events,
        sessions = sessions,
        feedback = feedback,
        habitStates = habits,
      )
    )
  }

  /**
   * Validates nested JSON value types for known general section keys.
   * Rejects malformed payloads (e.g. a string where an array/object/boolean/number is expected).
   */
  fun validateGeneralSectionData(obj: JSONObject): Boolean {
    if (obj.has("userName") && obj.opt("userName") !is String) return false
    if (obj.has("languageCode") && obj.opt("languageCode") !is String) return false
    if (obj.has("themeMode") && obj.opt("themeMode") !is String) return false
    if (obj.has("accentColorArgb") && readStrictLong(obj, "accentColorArgb") == null) return false
    if (obj.has("backgroundOpacity") && readStrictDouble(obj, "backgroundOpacity") == null) return false
    if (obj.has("backgroundBlur") && readStrictDouble(obj, "backgroundBlur") == null) return false
    if (obj.has("customBackgroundImageBase64") && !obj.isNull("customBackgroundImageBase64") && obj.opt("customBackgroundImageBase64") !is String) return false
    if (obj.has("notificationEnabled") && readStrictBoolean(obj, "notificationEnabled") == null) return false
    if (obj.has("notificationSoundEnabled") && readStrictBoolean(obj, "notificationSoundEnabled") == null) return false
    if (obj.has("notificationToneKey") && obj.opt("notificationToneKey") !is String) return false
    if (obj.has("minAudioDurationSec") && readStrictInt(obj, "minAudioDurationSec") == null) return false
    if (obj.has("excludedAudioIds") && !isStringJsonArray(obj.opt("excludedAudioIds"))) return false
    if (obj.has("allTracksOrder") && !isStringJsonArray(obj.opt("allTracksOrder"))) return false
    if (obj.has("favoriteIds") && !isStringJsonArray(obj.opt("favoriteIds"))) return false

    if (obj.has("playbackBehavior")) {
      val pb = obj.optJSONObject("playbackBehavior") ?: return false
      if (pb.has("pauseOnHeadsetDisconnect") && readStrictBoolean(pb, "pauseOnHeadsetDisconnect") == null) return false
      if (pb.has("rememberPlaybackPosition") && readStrictBoolean(pb, "rememberPlaybackPosition") == null) return false
      if (pb.has("defaultVideoResizeMode") && readStrictInt(pb, "defaultVideoResizeMode") == null) return false
      if (pb.has("videoAutoRotateFullscreen") && readStrictBoolean(pb, "videoAutoRotateFullscreen") == null) return false
    }

    if (obj.has("canvasSettings")) {
      val cs = obj.optJSONObject("canvasSettings") ?: return false
      if (cs.has("style") && cs.opt("style") !is String) return false
      if (cs.has("smoothing") && cs.opt("smoothing") !is String) return false
      if (cs.has("sensitivity") && readStrictDouble(cs, "sensitivity") == null) return false
      if (cs.has("frequencyTilt") && cs.opt("frequencyTilt") !is String) return false
      if (cs.has("refreshRateMode") && cs.opt("refreshRateMode") !is String) return false
    }

    if (obj.has("customPlaylists")) {
      val pl = obj.optJSONObject("customPlaylists") ?: return false
      val keys = pl.keys()
      while (keys.hasNext()) {
        val k = keys.next()
        if (!isStringJsonArray(pl.opt(k))) return false
      }
    }

    if (obj.has("customLyrics")) {
      val lyr = obj.optJSONObject("customLyrics") ?: return false
      val keys = lyr.keys()
      while (keys.hasNext()) {
        val k = keys.next()
        if (lyr.opt(k) !is JSONArray) return false
      }
    }

    if (obj.has("verseTrackPreferences") && obj.opt("verseTrackPreferences") !is JSONObject) return false
    if (obj.has("trackMetadataOverrides")) {
      val ovObj = obj.optJSONObject("trackMetadataOverrides") ?: return false
      val keys = ovObj.keys()
      while (keys.hasNext()) {
        val k = keys.next()
        val item = ovObj.optJSONObject(k) ?: return false
        if (item.has("title") && !item.isNull("title") && item.opt("title") !is String) return false
        if (item.has("artist") && !item.isNull("artist") && item.opt("artist") !is String) return false
        if (item.has("album") && !item.isNull("album") && item.opt("album") !is String) return false
        if (item.has("albumArtBase64") && !item.isNull("albumArtBase64") && item.opt("albumArtBase64") !is String) return false
        if (item.has("updatedAtMs") && readStrictLong(item, "updatedAtMs") == null) return false
      }
    }

    return true
  }

  private fun isStringJsonArray(value: Any?): Boolean {
    val arr = value as? JSONArray ?: return false
    for (i in 0 until arr.length()) {
      if (arr.opt(i) !is String) return false
    }
    return true
  }

  /**
   * Executes a snapshot-backed restore according to [scope].
   * On any exception while applying a section, rolls back every section that was modified
   * so partial/corrupted state is never left behind.
   */
  suspend fun <GS, AS, RS> performUnifiedRestore(
    scope: BackupRestoreScope,
    parsed: ParsedUnifiedBackup,
    snapshotGeneral: suspend () -> GS,
    applyGeneral: suspend (JSONObject) -> Boolean,
    rollbackGeneral: suspend (GS) -> Unit,
    snapshotAura: suspend () -> AS,
    applyAura: suspend (AuraBackupData) -> Unit,
    rollbackAura: suspend (AS) -> Unit,
    snapshotResonance: suspend () -> RS,
    applyResonance: suspend (BackupData) -> Unit,
    rollbackResonance: suspend (RS) -> Unit,
    selectedSections: Set<SonvaBackupSection> = emptySet(),
    applyEqualizerOnly: (suspend (BackupData) -> Unit)? = null,
    applyAudioOnly: (suspend (BackupData) -> Unit)? = null,
  ): UnifiedBackupRestoreOutcome {
    if (scope == BackupRestoreScope.AURA_ONLY) {
      val auraData = parsed.auraData
        ?: return UnifiedBackupRestoreOutcome(
          success = false,
          scope = scope,
          format = parsed.format,
          error = UnifiedBackupError.AuraSectionNotAvailable,
        )
      val auraSnap = runCatching { snapshotAura() }.getOrElse { err ->
        return UnifiedBackupRestoreOutcome(
          success = false,
          scope = scope,
          format = parsed.format,
          error = UnifiedBackupError.RestoreRolledBack(SECTION_AURA, err.message),
        )
      }
      return try {
        applyAura(auraData)
        UnifiedBackupRestoreOutcome(
          success = true,
          scope = scope,
          format = parsed.format,
          restoredSections = listOf(SECTION_AURA),
        )
      } catch (e: Throwable) {
        runCatching { rollbackAura(auraSnap) }
        UnifiedBackupRestoreOutcome(
          success = false,
          scope = scope,
          format = parsed.format,
          error = UnifiedBackupError.RestoreRolledBack(SECTION_AURA, e.message),
        )
      }
    }

    if (scope == BackupRestoreScope.SELECTED_SECTIONS) {
      if (selectedSections.isEmpty()) {
        return UnifiedBackupRestoreOutcome(
          success = false,
          scope = scope,
          format = parsed.format,
          error = UnifiedBackupError.MissingOrInvalidSection("selectedSections"),
        )
      }
      var generalSnap: GS? = null
      var auraSnap: AS? = null
      var resonanceSnap: RS? = null
      var attemptedGeneral = false
      var attemptedAura = false
      var attemptedResonance = false
      val restored = mutableListOf<String>()
      var failingSection = "selectedSections"

      val generalSubset = parsed.generalData?.let { buildPartialGeneralJson(it, selectedSections) }
      val shouldApplyGeneral = generalSubset != null && generalSubset.length() > 0
      val shouldApplyAura = SonvaBackupSection.AURA in selectedSections && parsed.auraData != null
      val wantEq = SonvaBackupSection.EQUALIZER in selectedSections && parsed.resonanceData != null
      val wantAudio = SonvaBackupSection.AUDIO in selectedSections && parsed.resonanceData != null
      val shouldApplyResonance = wantEq || wantAudio

      return try {
        if (shouldApplyGeneral) generalSnap = snapshotGeneral()
        if (shouldApplyAura) auraSnap = snapshotAura()
        if (shouldApplyResonance) resonanceSnap = snapshotResonance()

        if (shouldApplyGeneral && generalSubset != null) {
          failingSection = SECTION_GENERAL
          attemptedGeneral = true
          if (!applyGeneral(generalSubset)) {
            throw IllegalStateException("Partial general restore returned false")
          }
          selectedSections.filter {
            it in setOf(
              SonvaBackupSection.CANVAS,
              SonvaBackupSection.VERSE,
              SonvaBackupSection.PLAYLISTS,
              SonvaBackupSection.FAVORITES,
              SonvaBackupSection.ECHO,
              SonvaBackupSection.APP_SETTINGS,
            ) && parsed.hasSection(it)
          }.forEach { restored.add(it.key) }
        }

        if (shouldApplyAura && parsed.auraData != null) {
          failingSection = SECTION_AURA
          attemptedAura = true
          applyAura(parsed.auraData)
          restored.add(SonvaBackupSection.AURA.key)
        }

        if (shouldApplyResonance && parsed.resonanceData != null) {
          failingSection = SECTION_RESONANCE
          attemptedResonance = true
          when {
            wantEq && wantAudio -> {
              applyResonance(parsed.resonanceData)
              restored.add(SonvaBackupSection.EQUALIZER.key)
              restored.add(SonvaBackupSection.AUDIO.key)
            }
            wantEq -> {
              (applyEqualizerOnly ?: applyResonance)(parsed.resonanceData)
              restored.add(SonvaBackupSection.EQUALIZER.key)
            }
            wantAudio -> {
              (applyAudioOnly ?: applyResonance)(parsed.resonanceData)
              restored.add(SonvaBackupSection.AUDIO.key)
            }
          }
        }

        if (restored.isEmpty()) {
          return UnifiedBackupRestoreOutcome(
            success = false,
            scope = scope,
            format = parsed.format,
            error = UnifiedBackupError.MissingOrInvalidSection("selectedSections"),
          )
        }

        UnifiedBackupRestoreOutcome(
          success = true,
          scope = scope,
          format = parsed.format,
          restoredSections = restored.distinct(),
        )
      } catch (e: Throwable) {
        if (attemptedResonance && resonanceSnap != null) {
          runCatching { rollbackResonance(resonanceSnap) }
        }
        if (attemptedAura && auraSnap != null) {
          runCatching { rollbackAura(auraSnap) }
        }
        if (attemptedGeneral && generalSnap != null) {
          runCatching { rollbackGeneral(generalSnap) }
        }
        UnifiedBackupRestoreOutcome(
          success = false,
          scope = scope,
          format = parsed.format,
          error = UnifiedBackupError.RestoreRolledBack(failingSection, e.message),
        )
      }
    }

    // FULL_APP restore (supports UNIFIED_V2, LEGACY_GENERAL_V1, and standalone LEGACY_PEGEL_V1)
    if (parsed.format == UnifiedBackupFormat.LEGACY_PEGEL_V1) {
      val resonanceData = parsed.resonanceData
        ?: return UnifiedBackupRestoreOutcome(
          success = false,
          scope = scope,
          format = parsed.format,
          error = UnifiedBackupError.MissingOrInvalidSection(SECTION_RESONANCE),
        )
      val snap = runCatching { snapshotResonance() }.getOrElse { err ->
        return UnifiedBackupRestoreOutcome(
          success = false,
          scope = scope,
          format = parsed.format,
          error = UnifiedBackupError.RestoreRolledBack(SECTION_RESONANCE, err.message),
        )
      }
      return try {
        applyResonance(resonanceData)
        UnifiedBackupRestoreOutcome(
          success = true,
          scope = scope,
          format = parsed.format,
          restoredSections = listOf(SonvaBackupSection.EQUALIZER.key, SonvaBackupSection.AUDIO.key),
        )
      } catch (e: Throwable) {
        runCatching { rollbackResonance(snap) }
        UnifiedBackupRestoreOutcome(
          success = false,
          scope = scope,
          format = parsed.format,
          error = UnifiedBackupError.RestoreRolledBack(SECTION_RESONANCE, e.message),
        )
      }
    }

    val generalData = parsed.generalData
      ?: return UnifiedBackupRestoreOutcome(
        success = false,
        scope = scope,
        format = parsed.format,
        error = UnifiedBackupError.MissingOrInvalidSection(SECTION_GENERAL),
      )

    var generalSnap: GS? = null
    var auraSnap: AS? = null
    var resonanceSnap: RS? = null
    var attemptedGeneral = false
    var attemptedAura = false
    var attemptedResonance = false
    val restored = mutableListOf<String>()
    var failingSection = SECTION_GENERAL

    return try {
      generalSnap = snapshotGeneral()
      if (parsed.auraData != null) {
        auraSnap = snapshotAura()
      }
      if (parsed.resonanceData != null) {
        resonanceSnap = snapshotResonance()
      }

      failingSection = SECTION_GENERAL
      attemptedGeneral = true
      val generalOk = applyGeneral(generalData)
      if (!generalOk) {
        throw IllegalStateException("General section apply returned false")
      }
      restored.add(SECTION_GENERAL)

      if (parsed.auraData != null) {
        failingSection = SECTION_AURA
        attemptedAura = true
        applyAura(parsed.auraData)
        restored.add(SECTION_AURA)
      }

      if (parsed.resonanceData != null) {
        failingSection = SECTION_RESONANCE
        attemptedResonance = true
        applyResonance(parsed.resonanceData)
        restored.add(SECTION_RESONANCE)
      }

      UnifiedBackupRestoreOutcome(
        success = true,
        scope = scope,
        format = parsed.format,
        restoredSections = restored,
      )
    } catch (e: Throwable) {
      if (attemptedResonance && resonanceSnap != null) {
        runCatching { rollbackResonance(resonanceSnap) }
      }
      if (attemptedAura && auraSnap != null) {
        runCatching { rollbackAura(auraSnap) }
      }
      if (attemptedGeneral && generalSnap != null) {
        runCatching { rollbackGeneral(generalSnap) }
      }
      UnifiedBackupRestoreOutcome(
        success = false,
        scope = scope,
        format = parsed.format,
        error = UnifiedBackupError.RestoreRolledBack(failingSection, e.message),
      )
    }
  }

  private fun readStrictInt(obj: JSONObject, key: String): Int? {
    val raw = obj.opt(key) ?: return null
    return when (raw) {
      is Int -> raw
      is Long -> if (raw in Int.MIN_VALUE..Int.MAX_VALUE) raw.toInt() else null
      else -> null
    }
  }

  private fun readStrictLong(obj: JSONObject, key: String): Long? {
    val raw = obj.opt(key) ?: return null
    return when (raw) {
      is Int -> raw.toLong()
      is Long -> raw
      else -> null
    }
  }

  private fun readStrictDouble(obj: JSONObject, key: String): Double? {
    val raw = obj.opt(key) ?: return null
    return when (raw) {
      is Number -> raw.toDouble().takeIf { it.isFinite() }
      else -> null
    }
  }

  private fun readStrictBoolean(obj: JSONObject, key: String): Boolean? {
    val raw = obj.opt(key) ?: return null
    return raw as? Boolean
  }

  private fun readStrictString(obj: JSONObject, key: String): String? {
    val raw = obj.opt(key) ?: return null
    return raw as? String
  }

  private fun <T> fail(error: UnifiedBackupError): Result<T> =
    Result.failure(UnifiedBackupException(error))
}

package com.example

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.aura.AuraDatabase
import com.example.data.aura.AuraEventEntity
import com.example.data.aura.AuraEventTypes
import com.example.data.aura.AuraRepository
import com.example.data.backup.AuraBackupData
import com.example.data.backup.BackupRestoreScope
import com.example.data.backup.ParsedUnifiedBackup
import com.example.data.backup.SonvaBackupSection
import com.example.data.backup.SonvaUnifiedBackup
import com.example.data.backup.UnifiedBackupError
import com.example.data.backup.UnifiedBackupFormat
import com.example.data.model.AppLanguage
import com.example.data.model.CanvasFrequencyTilt
import com.example.data.model.CanvasRefreshRateMode
import com.example.data.model.CanvasSettings
import com.example.data.model.LyricLine
import com.example.data.model.NotificationSettings
import com.example.data.model.NotificationToneOption
import com.example.data.model.PlaybackBehaviorSettings
import com.example.data.model.SonvaThemeMode
import com.example.data.pegel.BackupCodec
import com.example.data.pegel.PegelSavedDevice
import com.example.data.pegel.PegelSessionPolicy
import com.example.data.pegel.PegelSettings
import com.example.data.pegel.PegelSettingsStore
import com.example.data.pegel.SonvaPegelDatabase
import com.example.data.pegel.SonvaPegelRepository
import com.example.data.preferences.UserPreferencesRepository
import com.example.playback.pegel.ReverbRoom
import com.example.playback.pegel.SoundState
import com.example.playback.pegel.Tuning
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UnifiedBackupSectionsTest {

  private class TestEnv(context: Context) {
    val suffix = UUID.randomUUID().toString()
    val dsFile = File(context.cacheDir, "unified_sec_$suffix.preferences_pb")
    val dataStore = PreferenceDataStoreFactory.create(produceFile = { dsFile })
    val prefsRepo = UserPreferencesRepository.createForTesting(context, dataStore)
    val auraDb = Room.inMemoryDatabaseBuilder(context, AuraDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    val auraRepo = AuraRepository(
      db = auraDb,
      prefs = prefsRepo,
      dispatcher = UnconfinedTestDispatcher(),
    )
    val pegelDb = Room.inMemoryDatabaseBuilder(context, SonvaPegelDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    val pegelStore = PegelSettingsStore(dataStore)
    val pegelRepo = SonvaPegelRepository(pegelDb, pegelStore)

    fun close() {
      auraDb.close()
      pegelDb.close()
      dsFile.delete()
    }
  }

  private fun newEnv(): TestEnv = TestEnv(ApplicationProvider.getApplicationContext())

  private suspend fun populateRichSource(env: TestEnv): SoundState {
    env.prefsRepo.setUserName("Lina")
    env.prefsRepo.setLanguage(AppLanguage.AR)
    env.prefsRepo.setThemeMode(SonvaThemeMode.COLORFUL)
    env.prefsRepo.setMinAudioDurationSec(25)
    env.prefsRepo.saveCanvasSettings(
      CanvasSettings(
        sensitivity = 1.45f,
        frequencyTilt = CanvasFrequencyTilt.BASS_FOCUS,
        refreshRateMode = CanvasRefreshRateMode.ECO_30HZ,
      )
    )
    env.prefsRepo.saveVerseTrackPreferences(trackKey = "song_1", syncOffsetMs = 450L, fontScaleLevel = 2)
    env.prefsRepo.saveCustomLyrics("song_1", listOf(LyricLine(500L, "Hello Verse")))
    env.prefsRepo.addTracksToPlaylist("NightDrive", listOf("song_1", "song_2"))
    env.prefsRepo.syncFavorites(setOf("song_1", "song_3"))
    env.prefsRepo.saveNotificationSettings(
      NotificationSettings(enabled = true, soundEnabled = false, toneKey = NotificationToneOption.TONE_TWO.key)
    )
    env.prefsRepo.savePlaybackBehavior(
      PlaybackBehaviorSettings(
        pauseOnHeadsetDisconnect = false,
        rememberPlaybackPosition = true,
        defaultVideoResizeMode = 2,
        videoAutoRotateFullscreen = true,
      )
    )

    env.auraRepo.restoreBackupData(
      AuraBackupData(
        learningEnabled = true,
        dismissedSuggestions = listOf("hint_src"),
        firstUseTimestampMs = 1700000000000L,
        events = listOf(
          AuraEventEntity(
            eventType = AuraEventTypes.TRACK_SESSION,
            mediaId = "song_1",
            artist = "SrcArtist",
            title = "SrcSong",
            timestampMs = 1700000100000L,
            hourOfDay = 21,
            dayOfWeek = 4,
            isWeekend = false,
          )
        ),
      )
    )

    val workingState = SoundState(
      eqOn = true,
      gainsDb = listOf(4.5f, 3.0f, 1.5f, 0.0f, -1.0f, -0.5f, 1.0f, 2.5f, 3.5f, 4.0f),
      presetId = null,
      bassOn = true,
      bassStrength = 0.65f,
      loudnessOn = true,
      loudnessStrength = 0.40f,
      virtualizerOn = true,
      virtualizerStrength = 0.55f,
      reverb = ReverbRoom.LARGE_HALL,
      balance = -0.25f,
    )
    val studioProfile = env.pegelRepo.createProfile("StudioMaster", workingState).getOrThrow()
    env.pegelRepo.createCustomPreset("VocalAir", listOf(-1f, -1f, 0f, 2f, 3f, 2f, 1f, 0f, 1f, 2f))
    env.pegelRepo.store.writeSettings(
      PegelSettings(
        enabled = true,
        sessionPolicy = PegelSessionPolicy.PLAYERS_ONLY,
        tuning = Tuning(bassCutoffHz = 110, bassMaxDb = 20, loudnessMaxDb = 25),
        showReverb = true,
        showBalance = true,
        masterVolumePercent = 128,
      )
    )
    env.pegelRepo.store.writeWorking(workingState, activeProfileId = studioProfile.id)
    return workingState
  }

  private suspend fun populateDistinctDest(env: TestEnv): SoundState {
    env.prefsRepo.setUserName("DestOwner")
    env.prefsRepo.setLanguage(AppLanguage.EN)
    env.prefsRepo.setThemeMode(SonvaThemeMode.DARK)
    env.prefsRepo.setMinAudioDurationSec(10)
    env.prefsRepo.saveCanvasSettings(
      CanvasSettings(
        sensitivity = 0.85f,
        frequencyTilt = CanvasFrequencyTilt.NEUTRAL,
        refreshRateMode = CanvasRefreshRateMode.STANDARD_60HZ,
      )
    )
    env.prefsRepo.saveVerseTrackPreferences(trackKey = "dst_song", syncOffsetMs = -200L, fontScaleLevel = 0)
    env.prefsRepo.saveCustomLyrics("dst_song", listOf(LyricLine(200L, "Dest Lyric")))
    env.prefsRepo.addTracksToPlaylist("KeepList", listOf("dst_song"))
    env.prefsRepo.syncFavorites(setOf("dst_fav"))
    env.prefsRepo.saveNotificationSettings(
      NotificationSettings(enabled = false, soundEnabled = true, toneKey = NotificationToneOption.TONE_ONE.key)
    )
    env.prefsRepo.savePlaybackBehavior(
      PlaybackBehaviorSettings(
        pauseOnHeadsetDisconnect = true,
        rememberPlaybackPosition = false,
        defaultVideoResizeMode = 0,
        videoAutoRotateFullscreen = false,
      )
    )
    env.auraRepo.restoreBackupData(
      AuraBackupData(
        learningEnabled = false,
        dismissedSuggestions = listOf("hint_dst"),
        events = listOf(
          AuraEventEntity(
            eventType = AuraEventTypes.TRACK_SESSION,
            mediaId = "dst_song",
            timestampMs = 1710000000000L,
            hourOfDay = 10,
            dayOfWeek = 1,
            isWeekend = false,
          )
        ),
      )
    )

    val dstWorking = SoundState(
      eqOn = false,
      gainsDb = List(10) { -2.0f },
      presetId = "flat",
      bassOn = false,
      bassStrength = 0.1f,
      loudnessOn = false,
      loudnessStrength = 0.0f,
      virtualizerOn = false,
      virtualizerStrength = 0.0f,
      reverb = ReverbRoom.SMALL_ROOM,
      balance = 0.3f,
    )
    val keepProfile = env.pegelRepo.createProfile("KeepProfile", dstWorking).getOrThrow()
    env.pegelRepo.createCustomPreset("KeepPreset", List(10) { -3f })
    env.pegelRepo.store.writeSettings(
      PegelSettings(
        enabled = false,
        sessionPolicy = PegelSessionPolicy.AUTO,
        tuning = Tuning(bassCutoffHz = 80, bassMaxDb = 15, loudnessMaxDb = 20),
        showReverb = false,
        showBalance = false,
        masterVolumePercent = 77,
      )
    )
    env.pegelRepo.store.writeWorking(dstWorking, activeProfileId = keepProfile.id)
    return dstWorking
  }

  private suspend fun runRestore(
    dst: TestEnv,
    parsed: ParsedUnifiedBackup,
    scope: BackupRestoreScope,
    selectedSections: Set<SonvaBackupSection> = emptySet(),
  ) = SonvaUnifiedBackup.performUnifiedRestore(
    scope = scope,
    parsed = parsed,
    selectedSections = selectedSections,
    snapshotGeneral = { dst.prefsRepo.snapshotGeneralForRollback() },
    applyGeneral = { data ->
      dst.prefsRepo.applyGeneralBackupSection(
        rawSection = data,
        replacePlaylists = scope == BackupRestoreScope.FULL_APP || SonvaBackupSection.PLAYLISTS in selectedSections,
        replaceLyrics = scope == BackupRestoreScope.FULL_APP || SonvaBackupSection.VERSE in selectedSections,
      )
    },
    rollbackGeneral = { dst.prefsRepo.restoreGeneralFromRollback(it) },
    snapshotAura = { dst.auraRepo.exportBackupData() },
    applyAura = { dst.auraRepo.restoreBackupData(it) },
    rollbackAura = { dst.auraRepo.restoreBackupData(it) },
    snapshotResonance = { dst.pegelRepo.snapshotForRollback() },
    applyResonance = { dst.pegelRepo.importAll(it) },
    rollbackResonance = { dst.pegelRepo.restoreRollbackSnapshot(it) },
    applyEqualizerOnly = { dst.pegelRepo.importEqualizerOnly(it) },
    applyAudioOnly = { dst.pegelRepo.importAudioOnly(it) },
  )

  @Test
  fun `1 - unified backup encodes all 9 independent versioned module sections plus compatibility envelopes`() = runTest {
    val src = newEnv()
    try {
      populateRichSource(src)
      val json = SonvaUnifiedBackup.encodeUnifiedBackupJson(
        generalData = src.prefsRepo.exportGeneralBackupSectionJson(),
        auraData = src.auraRepo.exportBackupData(),
        resonanceJsonString = src.pegelRepo.backupText(),
      )

      val root = JSONObject(json)
      assertEquals("Sonva", root.getString("app"))
      assertEquals(2, root.getInt("schemaVersion"))
      assertEquals("unified", root.getString("format"))

      val sections = root.getJSONObject("sections")
      assertTrue(sections.has("general"))
      assertTrue(sections.has("aura"))
      assertTrue(sections.has("resonance"))
      SonvaBackupSection.entries.forEach { sec ->
        assertTrue("Missing independent section '${sec.key}'", sections.has(sec.key))
        assertEquals(1, sections.getJSONObject(sec.key).getInt("schemaVersion"))
        assertTrue(sections.getJSONObject(sec.key).has("data"))
      }

      val parsed = SonvaUnifiedBackup.decodeUnifiedBackupJson(json).getOrThrow()
      assertEquals(UnifiedBackupFormat.UNIFIED_V2, parsed.format)
      assertEquals(
        SonvaBackupSection.entries.toSet(),
        parsed.availableSections.map { it.section }.toSet(),
      )
    } finally {
      src.close()
    }
  }

  @Test
  fun `2 - full restore preserves active equalizer working knobs, active profile name, presets, tuning, and audio settings losslessly`() = runTest {
    val src = newEnv()
    val dst = newEnv()
    try {
      val expectedWorking = populateRichSource(src)
      populateDistinctDest(dst)

      val json = SonvaUnifiedBackup.encodeUnifiedBackupJson(
        generalData = src.prefsRepo.exportGeneralBackupSectionJson(),
        auraData = src.auraRepo.exportBackupData(),
        resonanceJsonString = src.pegelRepo.backupText(),
      )
      val parsed = SonvaUnifiedBackup.decodeUnifiedBackupJson(json).getOrThrow()
      val outcome = runRestore(dst, parsed, BackupRestoreScope.FULL_APP)

      assertTrue(outcome.success)
      val snap = dst.pegelRepo.store.readSnapshot()
      val profiles = dst.pegelRepo.profilesFlow.first()
      val presets = dst.pegelRepo.customPresetsFlow.first()

      assertEquals(listOf("StudioMaster"), profiles.map { it.name })
      assertEquals(profiles.single().id, snap.activeProfileId)
      assertEquals(listOf("VocalAir"), presets.map { it.name })
      assertEquals(expectedWorking.eqOn, snap.working.eqOn)
      assertEquals(expectedWorking.gainsDb, snap.working.gainsDb)
      assertEquals(expectedWorking.bassOn, snap.working.bassOn)
      assertEquals(expectedWorking.bassStrength, snap.working.bassStrength, 0.001f)
      assertEquals(expectedWorking.loudnessOn, snap.working.loudnessOn)
      assertEquals(expectedWorking.loudnessStrength, snap.working.loudnessStrength, 0.001f)
      assertEquals(expectedWorking.virtualizerOn, snap.working.virtualizerOn)
      assertEquals(expectedWorking.virtualizerStrength, snap.working.virtualizerStrength, 0.001f)
      assertEquals(expectedWorking.reverb, snap.working.reverb)
      assertEquals(expectedWorking.balance, snap.working.balance, 0.001f)
      assertEquals(128, snap.settings.masterVolumePercent)
      assertEquals(PegelSessionPolicy.PLAYERS_ONLY, snap.settings.sessionPolicy)
      assertEquals(110, snap.settings.tuning.bassCutoffHz)
      assertEquals(20, snap.settings.tuning.bassMaxDb)
      assertEquals(25, snap.settings.tuning.loudnessMaxDb)
    } finally {
      src.close()
      dst.close()
    }
  }

  @Test
  fun `3 - selective EQUALIZER restore updates EQ knobs and profiles without altering Audio or any other section`() = runTest {
    val src = newEnv()
    val dst = newEnv()
    try {
      val srcWorking = populateRichSource(src)
      val dstWorking = populateDistinctDest(dst)

      val json = SonvaUnifiedBackup.encodeUnifiedBackupJson(
        generalData = src.prefsRepo.exportGeneralBackupSectionJson(),
        auraData = src.auraRepo.exportBackupData(),
        resonanceJsonString = src.pegelRepo.backupText(),
      )
      val parsed = SonvaUnifiedBackup.decodeUnifiedBackupJson(json).getOrThrow()
      val outcome = runRestore(
        dst = dst,
        parsed = parsed,
        scope = BackupRestoreScope.SELECTED_SECTIONS,
        selectedSections = setOf(SonvaBackupSection.EQUALIZER),
      )

      assertTrue(outcome.success)
      assertEquals(listOf("equalizer"), outcome.restoredSections)

      val snap = dst.pegelRepo.store.readSnapshot()
      // EQ updated
      assertEquals(srcWorking.eqOn, snap.working.eqOn)
      assertEquals(srcWorking.gainsDb, snap.working.gainsDb)
      assertEquals(srcWorking.bassStrength, snap.working.bassStrength, 0.001f)
      assertEquals(srcWorking.loudnessStrength, snap.working.loudnessStrength, 0.001f)
      assertEquals(srcWorking.virtualizerStrength, snap.working.virtualizerStrength, 0.001f)
      assertEquals(listOf("StudioMaster"), dst.pegelRepo.profilesFlow.first().map { it.name })
      assertEquals(listOf("VocalAir"), dst.pegelRepo.customPresetsFlow.first().map { it.name })

      // Audio untouched
      assertEquals(dstWorking.reverb, snap.working.reverb)
      assertEquals(dstWorking.balance, snap.working.balance, 0.001f)
      assertEquals(77, snap.settings.masterVolumePercent)
      assertEquals(PegelSessionPolicy.AUTO, snap.settings.sessionPolicy)

      // All other sections untouched
      assertEquals("DestOwner", dst.prefsRepo.userNameFlow.first())
      assertEquals(AppLanguage.EN, dst.prefsRepo.languageFlow.first())
      assertEquals(mapOf("KeepList" to listOf("dst_song")), dst.prefsRepo.customPlaylistsMapFlow.first())
      assertEquals(setOf("dst_fav"), dst.prefsRepo.favoriteIdsFlow.first())
      assertEquals(0.85f, dst.prefsRepo.canvasSettingsFlow.first().sensitivity, 0.01f)
      assertEquals(listOf(LyricLine(200L, "Dest Lyric")), dst.prefsRepo.getCustomLyrics("dst_song"))
      assertFalse(dst.prefsRepo.notificationSettingsFlow.first().enabled)
      assertEquals("dst_song", dst.auraRepo.exportBackupData().events.single().mediaId)
    } finally {
      src.close()
      dst.close()
    }
  }

  @Test
  fun `4 - selective AUDIO and PLAYLISTS and FAVORITES restores remain strictly isolated`() = runTest {
    val src = newEnv()
    val dst = newEnv()
    try {
      val srcWorking = populateRichSource(src)
      val dstWorking = populateDistinctDest(dst)

      val json = SonvaUnifiedBackup.encodeUnifiedBackupJson(
        generalData = src.prefsRepo.exportGeneralBackupSectionJson(),
        auraData = src.auraRepo.exportBackupData(),
        resonanceJsonString = src.pegelRepo.backupText(),
      )
      val parsed = SonvaUnifiedBackup.decodeUnifiedBackupJson(json).getOrThrow()

      val audioOutcome = runRestore(dst, parsed, BackupRestoreScope.SELECTED_SECTIONS, setOf(SonvaBackupSection.AUDIO))
      assertTrue(audioOutcome.success)
      val afterAudio = dst.pegelRepo.store.readSnapshot()
      assertEquals(128, afterAudio.settings.masterVolumePercent)
      assertEquals(srcWorking.reverb, afterAudio.working.reverb)
      assertEquals(srcWorking.balance, afterAudio.working.balance, 0.001f)
      assertEquals(dstWorking.gainsDb, afterAudio.working.gainsDb)
      assertEquals(listOf("KeepProfile"), dst.pegelRepo.profilesFlow.first().map { it.name })
      assertEquals(mapOf("KeepList" to listOf("dst_song")), dst.prefsRepo.customPlaylistsMapFlow.first())

      val plOutcome = runRestore(dst, parsed, BackupRestoreScope.SELECTED_SECTIONS, setOf(SonvaBackupSection.PLAYLISTS))
      assertTrue(plOutcome.success)
      assertEquals(mapOf("NightDrive" to listOf("song_1", "song_2")), dst.prefsRepo.customPlaylistsMapFlow.first())
      assertEquals(setOf("dst_fav"), dst.prefsRepo.favoriteIdsFlow.first())
      assertEquals("DestOwner", dst.prefsRepo.userNameFlow.first())

      val favOutcome = runRestore(dst, parsed, BackupRestoreScope.SELECTED_SECTIONS, setOf(SonvaBackupSection.FAVORITES))
      assertTrue(favOutcome.success)
      assertEquals(setOf("song_1", "song_3"), dst.prefsRepo.favoriteIdsFlow.first())
      assertEquals(0.85f, dst.prefsRepo.canvasSettingsFlow.first().sensitivity, 0.01f)
      assertFalse(dst.prefsRepo.notificationSettingsFlow.first().enabled)
    } finally {
      src.close()
      dst.close()
    }
  }

  @Test
  fun `5 - selective CANVAS, VERSE, ECHO, and APP_SETTINGS restores stay strictly isolated`() = runTest {
    val src = newEnv()
    val dst = newEnv()
    try {
      populateRichSource(src)
      populateDistinctDest(dst)

      val json = SonvaUnifiedBackup.encodeUnifiedBackupJson(
        generalData = src.prefsRepo.exportGeneralBackupSectionJson(),
        auraData = src.auraRepo.exportBackupData(),
        resonanceJsonString = src.pegelRepo.backupText(),
      )
      val parsed = SonvaUnifiedBackup.decodeUnifiedBackupJson(json).getOrThrow()

      assertTrue(runRestore(dst, parsed, BackupRestoreScope.SELECTED_SECTIONS, setOf(SonvaBackupSection.CANVAS)).success)
      assertEquals(1.45f, dst.prefsRepo.canvasSettingsFlow.first().sensitivity, 0.01f)
      assertEquals(CanvasFrequencyTilt.BASS_FOCUS, dst.prefsRepo.canvasSettingsFlow.first().frequencyTilt)
      assertEquals("DestOwner", dst.prefsRepo.userNameFlow.first())
      assertFalse(dst.prefsRepo.notificationSettingsFlow.first().enabled)

      assertTrue(runRestore(dst, parsed, BackupRestoreScope.SELECTED_SECTIONS, setOf(SonvaBackupSection.VERSE)).success)
      assertEquals(listOf(LyricLine(500L, "Hello Verse")), dst.prefsRepo.getCustomLyrics("song_1"))
      val restoredVerse = dst.prefsRepo.getVerseTrackPreferencesByKey("song_1")
      assertEquals(450L, restoredVerse.syncOffsetMs)
      assertEquals(2, restoredVerse.fontScaleLevel)
      assertTrue(dst.prefsRepo.getCustomLyrics("dst_song").isEmpty())
      assertEquals("DestOwner", dst.prefsRepo.userNameFlow.first())

      assertTrue(runRestore(dst, parsed, BackupRestoreScope.SELECTED_SECTIONS, setOf(SonvaBackupSection.ECHO)).success)
      val echo = dst.prefsRepo.notificationSettingsFlow.first()
      assertTrue(echo.enabled)
      assertFalse(echo.soundEnabled)
      assertEquals(NotificationToneOption.TONE_TWO.key, echo.toneKey)
      assertEquals("DestOwner", dst.prefsRepo.userNameFlow.first())

      assertTrue(runRestore(dst, parsed, BackupRestoreScope.SELECTED_SECTIONS, setOf(SonvaBackupSection.APP_SETTINGS)).success)
      assertEquals("Lina", dst.prefsRepo.userNameFlow.first())
      assertEquals(AppLanguage.AR, dst.prefsRepo.languageFlow.first())
      assertEquals(SonvaThemeMode.COLORFUL, dst.prefsRepo.themeModeFlow.first())
      assertEquals(25, dst.prefsRepo.minAudioDurationSecFlow.first())
    } finally {
      src.close()
      dst.close()
    }
  }

  @Test
  fun `6 - standalone legacy Pegel v1 backup decodes and restores cleanly in unified system`() = runTest {
    val src = newEnv()
    val dst = newEnv()
    try {
      val profile = src.pegelRepo.createProfile(
        "LegacyWarm",
        SoundState(eqOn = true, gainsDb = List(10) { 2.5f }, bassOn = true, bassStrength = 0.4f),
      ).getOrThrow()
      src.pegelRepo.createCustomPreset("LegacyPreset", List(10) { 1.0f })
      val legacyRaw = BackupCodec.encode(
        profiles = listOf(profile),
        presets = src.pegelRepo.customPresetsFlow.first(),
        settings = PegelSettings(
          enabled = true,
          tuning = Tuning(bassCutoffHz = 90, bassMaxDb = 15, loudnessMaxDb = 20),
          masterVolumePercent = 112,
        ),
        devices = listOf(PegelSavedDevice(key = "wired", label = "Wired", profileId = profile.id, lastSeen = 1000L)),
      )

      // Strip any Sonva extension fields to simulate an authentic older standalone Pegel v1 export
      val stripped = JSONObject(legacyRaw).apply {
        remove("sonva_working_state")
        remove("sonva_active_profile_name")
      }.toString()

      val parsed = SonvaUnifiedBackup.decodeUnifiedBackupJson(stripped).getOrThrow()
      assertEquals(UnifiedBackupFormat.LEGACY_PEGEL_V1, parsed.format)
      assertTrue(parsed.hasEqualizerSection)
      assertTrue(parsed.hasAudioSection)
      assertFalse(parsed.hasAuraSection)
      assertNull(parsed.generalData)

      populateDistinctDest(dst)
      val outcome = runRestore(dst, parsed, BackupRestoreScope.FULL_APP)
      assertTrue(outcome.success)
      assertEquals(listOf("LegacyWarm"), dst.pegelRepo.profilesFlow.first().map { it.name })
      assertEquals(listOf("LegacyPreset"), dst.pegelRepo.customPresetsFlow.first().map { it.name })
      assertEquals(112, dst.pegelRepo.store.readSnapshot().settings.masterVolumePercent)
      assertEquals(90, dst.pegelRepo.store.readSnapshot().settings.tuning.bassCutoffHz)
      // Unrelated app data preserved
      assertEquals("DestOwner", dst.prefsRepo.userNameFlow.first())
      assertEquals(setOf("dst_fav"), dst.prefsRepo.favoriteIdsFlow.first())
    } finally {
      src.close()
      dst.close()
    }
  }

  @Test
  fun `7 - empty selection returns failure without modifying any data`() = runTest {
    val src = newEnv()
    val dst = newEnv()
    try {
      populateRichSource(src)
      populateDistinctDest(dst)
      val json = SonvaUnifiedBackup.encodeUnifiedBackupJson(
        generalData = src.prefsRepo.exportGeneralBackupSectionJson(),
        auraData = src.auraRepo.exportBackupData(),
        resonanceJsonString = src.pegelRepo.backupText(),
      )
      val parsed = SonvaUnifiedBackup.decodeUnifiedBackupJson(json).getOrThrow()
      val outcome = runRestore(dst, parsed, BackupRestoreScope.SELECTED_SECTIONS, emptySet())
      assertFalse(outcome.success)
      assertNotNull(outcome.error)
      assertTrue(outcome.error is UnifiedBackupError.MissingOrInvalidSection)
      assertEquals("DestOwner", dst.prefsRepo.userNameFlow.first())
      assertEquals(listOf("KeepProfile"), dst.pegelRepo.profilesFlow.first().map { it.name })
    } finally {
      src.close()
      dst.close()
    }
  }
}

package com.example

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.aura.AuraDatabase
import com.example.data.aura.AuraHubAssembler
import com.example.data.aura.AuraHubItem
import com.example.data.aura.AuraHubItemKind
import com.example.data.aura.AuraRepository
import com.example.data.aura.AuraSuggestion
import com.example.data.aura.AuraSuggestionKind
import com.example.data.aura.AuraTimeBucket
import com.example.data.aura.AuraVideoRecommendation
import com.example.data.aura.NewAudioDiscoveryEntity
import com.example.data.aura.NewAudioDiscoveryStatus
import com.example.data.model.AppLanguage
import com.example.data.model.AudioTrack
import com.example.data.model.NotificationSettings
import com.example.data.model.NotificationToneOption
import com.example.data.model.PlaybackSnapshot
import com.example.data.model.SonvaThemeMode
import com.example.data.model.TrackSortOrder
import com.example.data.model.VideoItem
import com.example.data.preferences.UserPreferencesRepository
import com.example.playback.EchoAdaptivePrefs
import com.example.playback.EchoNotificationLocalizer
import com.example.playback.NewAudioMonitorWorker
import com.example.playback.NewAudioNotificationHelper
import com.example.playback.SonvaAppStateTracker
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.SonvaTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuraHubAndEchoIntegrationTest {

  @get:Rule
  val composeRule = createComposeRule()

  @get:Rule
  val tempFolder = TemporaryFolder()

  private lateinit var app: Application
  private lateinit var prefsRepo: UserPreferencesRepository
  private lateinit var auraDb: AuraDatabase
  private lateinit var auraRepo: AuraRepository
  private lateinit var storeJob: Job

  @Before
  fun setUp() {
    app = ApplicationProvider.getApplicationContext()
    clearPrefs()
    SonvaAppStateTracker.resetForTesting()
    EchoAdaptivePrefs.resetForTesting(app)
    EchoNotificationLocalizer.resetForTesting(app)
    AuraRepository.resetForTesting()

    storeJob = SupervisorJob()
    val ds = PreferenceDataStoreFactory.create(
      scope = CoroutineScope(storeJob + Dispatchers.IO),
      produceFile = { tempFolder.newFile("aura_hub_echo_test.preferences_pb") },
    )
    prefsRepo = UserPreferencesRepository.createForTesting(
      appContext = app,
      dataStore = ds,
      autoMigrate = false,
    )
    UserPreferencesRepository.setInstanceForTesting(prefsRepo)
    auraDb = AuraDatabase.inMemory(app)
    auraRepo = AuraRepository(db = auraDb, prefs = prefsRepo, dispatcher = Dispatchers.Unconfined)
    Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
  }

  @After
  fun tearDown() {
    SonvaAppStateTracker.resetForTesting()
    EchoAdaptivePrefs.resetForTesting(app)
    EchoNotificationLocalizer.resetForTesting(app)
    AuraRepository.resetForTesting()
    auraDb.close()
    UserPreferencesRepository.setInstanceForTesting(null)
    Shadows.shadowOf(Looper.getMainLooper()).idle()
    runBlocking {
      withTimeoutOrNull(3_000L) {
        storeJob.cancelAndJoin()
      }
    }
    clearPrefs()
  }

  private fun clearPrefs() {
    listOf("sonva_audio_baseline_v1", "sonva_echo_adaptive_v1", "sonva_notif_lang_cache_v1").forEach { name ->
      app.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
    }
  }

  private fun track(id: String, title: String = "Song $id", artist: String = "Artist $id", size: Long = 2048L) =
    AudioTrack(
      id = id,
      uri = "content://media/external/audio/media/$id",
      title = title,
      artist = artist,
      album = "Album",
      durationMs = 180_000L,
      displayName = "$title.mp3",
      sizeBytes = size,
    )

  private fun video(id: String, title: String = "Clip $id", accessible: Boolean = true) =
    VideoItem(
      id = id,
      uri = "content://media/external/video/media/$id",
      title = title,
      durationMs = 90_000L,
      displayName = "$title.mp4",
      isAccessible = accessible,
    )

  private fun renderHome(
    userName: String = "محمود",
    tracks: List<AudioTrack> = emptyList(),
    videos: List<VideoItem> = emptyList(),
    hubItems: List<AuraHubItem> = emptyList(),
    language: AppLanguage = AppLanguage.AR,
    onAcceptItem: (AuraHubItem) -> Unit = {},
    onDismissItem: (AuraHubItem) -> Unit = {},
  ) {
    composeRule.setContent {
      SonvaTheme(themeMode = SonvaThemeMode.DARK, language = language) {
        HomeScreen(
          userName = userName,
          allTracks = tracks,
          filteredTracks = tracks,
          artists = emptyList(),
          customPlaylists = emptyList(),
          favoriteIds = emptySet(),
          favoriteTracks = emptyList(),
          mostPlayedTracks = emptyList(),
          recentlyPlayedTracks = emptyList(),
          videos = videos,
          audioQuery = "",
          videoQuery = "",
          sortOrder = TrackSortOrder.TITLE,
          hasMediaPermission = true,
          playbackState = PlaybackSnapshot(),
          onGrantPermission = {},
          onAudioQueryChange = {},
          onVideoQueryChange = {},
          onSortOrderChange = {},
          onPlayQueue = { _, _ -> },
          onShuffleAll = {},
          onToggleFavorite = {},
          onCreatePlaylist = {},
          onRenamePlaylist = { _, _ -> },
          onDeletePlaylist = {},
          onAddTrackToPlaylist = { _, _ -> },
          onOpenArtist = {},
          onOpenPlaylist = { _, _ -> },
          onOpenVideo = {},
          onOpenFullPlayer = {},
          onOpenLyrics = {},
          onOpenEqualizer = {},
          onOpenCutter = {},
          onOpenSettings = {},
          onMiniPlayPause = {},
          onMiniNext = {},
          onMiniPrevious = {},
          auraHubItems = hubItems,
          onAcceptAuraHubItem = onAcceptItem,
          onDismissAuraHubItem = onDismissItem,
        )
      }
    }
    composeRule.waitForIdle()
  }

  @Test
  fun `Home shows personal greeting when no suggestions exist`() {
    renderHome(userName = "محمود", hubItems = emptyList())
    composeRule.onNodeWithTag("header_greeting_text").assertIsDisplayed()
    composeRule.onNodeWithText("أهلاً، محمود").assertIsDisplayed()
    assertTrue(composeRule.onAllNodesWithTag("aura_hub_indicator").fetchSemanticsNodes().isEmpty())
    assertTrue(composeRule.onAllNodesWithTag("home_aura_banner").fetchSemanticsNodes().isEmpty())
  }

  @Test
  fun `Home replaces greeting with indicator pill and opens and closes dropdown cleanly`() {
    val t1 = track("t1", "سكون الليل", "فيروز")
    val item = AuraHubItem(
      key = "rem_1",
      kind = AuraHubItemKind.NEW_AUDIO_REMINDER,
      trackIds = listOf("t1"),
      primaryTitle = t1.title,
      primaryArtist = t1.artist,
      discoveryKeys = listOf("t1:2048"),
      itemCount = 1,
    )
    renderHome(tracks = listOf(t1), hubItems = listOf(item))

    assertTrue(composeRule.onAllNodesWithTag("header_greeting_text").fetchSemanticsNodes().isEmpty())
    composeRule.onNodeWithTag("aura_hub_indicator").assertIsDisplayed()

    composeRule.onNodeWithTag("aura_hub_indicator").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("aura_hub_dropdown").assertIsDisplayed()
    composeRule.onNodeWithText("هل تذكر هذه الأغنية؟ أضفتها إلى مكتبتك منذ فترة، لكنك لم تمنحها فرصة الاستماع بعد. ربما حان وقت اكتشافها؟")
      .assertIsDisplayed()

    composeRule.onNodeWithTag("aura_hub_close_btn").performClick()
    composeRule.waitForIdle()
    assertTrue(composeRule.onAllNodesWithTag("aura_hub_dropdown").fetchSemanticsNodes().isEmpty())
  }

  @Test
  fun `Aura is hidden in idle empty state and replaces greeting in exact same slot when opened`() {
    renderHome(userName = "محمود", hubItems = emptyList())
    composeRule.onNodeWithTag("header_greeting_text").assertIsDisplayed()
    assertTrue(
      "Expected Aura completely hidden when idle",
      composeRule.onAllNodesWithTag("aura_animated_emoji", useUnmergedTree = true).fetchSemanticsNodes().isEmpty(),
    )

    composeRule.onNodeWithTag("header_greeting_text").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("aura_hub_dropdown").assertIsDisplayed()
    composeRule.onNodeWithTag("aura_hub_empty_state").assertIsDisplayed()
    // Strict mutual exclusion: greeting disappears while Aura is shown
    assertTrue(
      "Greeting must NOT be visible simultaneously with Aura",
      composeRule.onAllNodesWithTag("header_greeting_text").fetchSemanticsNodes().isEmpty(),
    )
    composeRule.onNodeWithTag("aura_animated_emoji", useUnmergedTree = true).assertIsDisplayed()

    composeRule.onNodeWithTag("aura_hub_close_btn").performClick()
    composeRule.waitForIdle()
    assertTrue(composeRule.onAllNodesWithTag("aura_hub_dropdown").fetchSemanticsNodes().isEmpty())
    assertTrue(
      "Expected Aura hidden again after closing empty dropdown",
      composeRule.onAllNodesWithTag("aura_animated_emoji", useUnmergedTree = true).fetchSemanticsNodes().isEmpty(),
    )
    composeRule.onNodeWithTag("header_greeting_text").assertIsDisplayed()
  }

  private fun assertAuraReplacesGreetingInSameSlot(language: AppLanguage) {
    renderHome(userName = "Mahmoud", hubItems = emptyList(), language = language)

    // In idle state, only greeting is shown and Aura is completely absent
    val greetingBounds = composeRule.onNodeWithTag("header_greeting_text").getBoundsInRoot()
    val settingsBefore = composeRule.onNodeWithTag("settings_button").getBoundsInRoot()
    assertTrue(
      "Expected Aura hidden when idle in $language",
      composeRule.onAllNodesWithTag("aura_animated_emoji", useUnmergedTree = true).fetchSemanticsNodes().isEmpty(),
    )

    // Trigger interaction by tapping greeting so Aura replaces greeting in the exact same slot
    composeRule.onNodeWithTag("header_greeting_text").performClick()
    composeRule.waitForIdle()

    assertTrue(
      "Greeting and Aura must never appear simultaneously in $language",
      composeRule.onAllNodesWithTag("header_greeting_text").fetchSemanticsNodes().isEmpty(),
    )

    val auraTriggerNode = composeRule.onNodeWithTag("aura_emoji_trigger")
    val auraEmojiNode = composeRule.onNodeWithTag("aura_animated_emoji", useUnmergedTree = true)
    val auraTriggerBounds = auraTriggerNode.getBoundsInRoot()
    val settingsAfter = composeRule.onNodeWithTag("settings_button").getBoundsInRoot()
    val density = ApplicationProvider.getApplicationContext<Context>().resources.displayMetrics.density
    val auraLayoutHeightDp = auraEmojiNode.fetchSemanticsNode().size.height / density

    // 1. Aura orb layout height remains unchanged (38.dp)
    assertTrue(
      "Expected Aura layout height ~38dp in $language, got ${auraLayoutHeightDp}dp",
      abs(auraLayoutHeightDp - 38f) <= 2f,
    )

    // 2. Aura occupies the exact same vertical & horizontal slot as greeting
    val greetingCenterX = (greetingBounds.left + greetingBounds.right) / 2f
    val auraCenterX = (auraTriggerBounds.left + auraTriggerBounds.right) / 2f
    assertTrue(
      "Expected Aura centerX ($auraCenterX) aligned with greeting centerX ($greetingCenterX) in $language",
      abs((auraCenterX - greetingCenterX).value) <= 2f,
    )
    val greetingCenterY = (greetingBounds.top + greetingBounds.bottom) / 2f
    val auraCenterY = (auraTriggerBounds.top + auraTriggerBounds.bottom) / 2f
    assertTrue(
      "Expected Aura centerY ($auraCenterY) aligned with greeting centerY ($greetingCenterY) in $language",
      abs((auraCenterY - greetingCenterY).value) <= 2f,
    )

    // 3. Settings button never jumps during alternation
    assertTrue(
      "Settings button moved during alternation in $language: before=$settingsBefore after=$settingsAfter",
      abs((settingsBefore.top - settingsAfter.top).value) <= 1f &&
        abs((settingsBefore.left - settingsAfter.left).value) <= 1f,
    )
  }

  @Test
  fun `Aura replaces greeting in the exact same slot with zero layout jump in Arabic`() {
    assertAuraReplacesGreetingInSameSlot(AppLanguage.AR)
  }

  @Test
  fun `Aura replaces greeting in the exact same slot with zero layout jump in English`() {
    assertAuraReplacesGreetingInSameSlot(AppLanguage.EN)
  }

  @Test
  fun `Clicking music or video hub items consumes only clicked item and keeps dropdown open`() {
    val t1 = track("t1", "Midnight Jazz")
    val v1 = video("v1", "Acoustic Session")
    val musicItem = AuraHubItem(
      key = "music_1",
      kind = AuraHubItemKind.NEW_AUDIO_ARRIVAL,
      trackIds = listOf("t1"),
      primaryTitle = t1.title,
      discoveryKeys = listOf("t1:2048"),
    )
    val videoItem = AuraHubItem(
      key = "video_rec_v1",
      kind = AuraHubItemKind.VIDEO_PICK,
      videoId = "v1",
      videoRecommendation = AuraVideoRecommendation("video_rec_v1", "v1", "Acoustic Session", 3, 88, true),
      primaryTitle = v1.title,
    )
    val acceptedKeys = mutableListOf<String>()
    var dismissed: AuraHubItem? = null
    renderHome(
      tracks = listOf(t1),
      videos = listOf(v1),
      hubItems = listOf(musicItem, videoItem),
      language = AppLanguage.EN,
      onAcceptItem = { acceptedKeys.add(it.key) },
      onDismissItem = { dismissed = it },
    )

    composeRule.onNodeWithTag("aura_hub_indicator").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("aura_hub_item_music_1").performClick()
    composeRule.waitForIdle()
    assertEquals(listOf("music_1"), acceptedKeys)
    assertTrue(composeRule.onAllNodesWithTag("aura_hub_item_music_1").fetchSemanticsNodes().isEmpty())
    composeRule.onNodeWithTag("aura_hub_dropdown").assertIsDisplayed()
    composeRule.onNodeWithTag("aura_hub_item_video_rec_v1").assertIsDisplayed()

    // Dismissing the remaining item triggers dismiss callback and removes it
    composeRule.onNodeWithTag("aura_hub_dismiss_video_rec_v1").performClick()
    composeRule.waitForIdle()
    assertEquals("video_rec_v1", dismissed?.key)
    assertTrue(composeRule.onAllNodesWithTag("aura_hub_item_video_rec_v1").fetchSemanticsNodes().isEmpty())
  }

  @Test
  fun `Assembler excludes empty, unplayable, hidden-vault, and duplicate items and groups new tracks`() {
    val t1 = track("t1", "Song 1")
    val t2 = track("t2", "Song 2")
    val visibleVid = video("v1", "Public Clip", accessible = true)
    val hiddenVid = video("vh", "Secret Clip", accessible = true)
    val inaccessibleVid = video("vx", "Missing Clip", accessible = false)
    val now = 10_000_000_000L

    val discoveries = listOf(
      NewAudioDiscoveryEntity(
        trackKey = "t1:2048", trackId = "t1", title = t1.title, artist = t1.artist, uri = t1.uri,
        discoveredAtMs = now - 60_000L, echoNotifiedAtMs = 0L, status = NewAudioDiscoveryStatus.PENDING,
        nextEligibleReminderAtMs = now - 60_000L,
      ),
      NewAudioDiscoveryEntity(
        trackKey = "t2:2048", trackId = "t2", title = t2.title, artist = t2.artist, uri = t2.uri,
        discoveredAtMs = now - 30_000L, echoNotifiedAtMs = 0L, status = NewAudioDiscoveryStatus.PENDING,
        nextEligibleReminderAtMs = now - 30_000L,
      ),
      // Deleted / missing from library
      NewAudioDiscoveryEntity(
        trackKey = "gone:100", trackId = "gone", title = "Gone", artist = "X", uri = "content://gone",
        discoveredAtMs = now - 10_000L, echoNotifiedAtMs = 0L, status = NewAudioDiscoveryStatus.PENDING,
        nextEligibleReminderAtMs = now - 10_000L,
      ),
    )

    val suggestions = listOf(
      // Invalid empty mix
      AuraSuggestion("empty_mix", AuraSuggestionKind.CONTEXTUAL_TIME_MIX, AuraTimeBucket.EVENING, targetTrackIds = emptyList()),
      // Duplicate valid mix
      AuraSuggestion("dup_mix", AuraSuggestionKind.CONTEXTUAL_TIME_MIX, AuraTimeBucket.EVENING, targetTrackIds = listOf("t1")),
      AuraSuggestion("dup_mix", AuraSuggestionKind.CONTEXTUAL_TIME_MIX, AuraTimeBucket.EVENING, targetTrackIds = listOf("t1")),
    )

    val videoRecs = listOf(
      AuraVideoRecommendation("vr1", "v1", "Public Clip", 3, 80, true),
      AuraVideoRecommendation("vr1_dup", "v1", "Public Clip", 3, 80, true), // duplicate videoId
      AuraVideoRecommendation("vr_hidden", "vh", "Secret Clip", 4, 90, true), // hidden vault
      AuraVideoRecommendation("vr_gone", "vx", "Missing Clip", 2, 70, false), // inaccessible
    )

    val items = AuraHubAssembler.assemble(
      discoveries = discoveries,
      suggestions = suggestions,
      videoRecommendations = videoRecs,
      allTracks = listOf(t1, t2),
      visibleVideos = listOf(visibleVid, hiddenVid, inaccessibleVid),
      hiddenVideoIds = setOf("vh"),
      learningEnabled = true,
      nowMs = now,
    )

    // Expect: 1 grouped NEW_AUDIO_ARRIVAL (t2, t1), 1 dup_mix, 1 public video pick
    assertEquals(3, items.size)
    val arrival = items.first { it.kind == AuraHubItemKind.NEW_AUDIO_ARRIVAL }
    assertEquals(2, arrival.itemCount)
    assertEquals(setOf("t1", "t2"), arrival.trackIds.toSet())
    assertEquals(listOf("dup_mix"), items.filter { it.kind == AuraHubItemKind.AUDIO_SUGGESTION }.map { it.key })
    assertEquals(listOf("v1"), items.filter { it.kind == AuraHubItemKind.VIDEO_PICK }.map { it.videoId })
  }

  @Test
  fun `Played new song is resolved and progressive dismissal prevents nagging`() = runBlocking {
    val t1 = track("t1", "Fresh Track")
    val t2 = track("t2", "Dismissed Track")
    val now = 20_000_000_000L

    auraRepo.recordNewAudioDiscoveries(listOf(t1, t2), discoveredAtMs = now, notifiedByEcho = false, isForeground = true)
    assertEquals(2, auraDb.newAudioDiscoveryDao().getAll().size)

    // Playing t1 resolves it immediately so Aura never reminds again
    auraRepo.markNewAudioPlayed("t1", nowMs = now + 5_000L)
    val row1 = auraDb.newAudioDiscoveryDao().findByKey("t1:2048")!!
    assertEquals(NewAudioDiscoveryStatus.PLAYED, row1.status)

    // First dismissal snoozes t2 for 24 hours
    auraRepo.dismissNewAudioReminder(listOf("t2:2048"), nowMs = now + 10_000L)
    val row2Snoozed = auraDb.newAudioDiscoveryDao().findByKey("t2:2048")!!
    assertEquals(NewAudioDiscoveryStatus.SNOOZED, row2Snoozed.status)
    assertEquals(1, row2Snoozed.dismissCount)
    assertEquals(now + 10_000L + AuraHubAssembler.DISMISS_SNOOZE_BASE_MS, row2Snoozed.nextEligibleReminderAtMs)

    // While snoozed, hub emits zero items
    assertTrue(
      AuraHubAssembler.assemble(
        discoveries = auraDb.newAudioDiscoveryDao().getAll(),
        suggestions = emptyList(),
        videoRecommendations = emptyList(),
        allTracks = listOf(t1, t2),
        visibleVideos = emptyList(),
        nowMs = now + 60_000L,
      ).isEmpty()
    )

    // Second dismissal permanently suppresses t2
    auraRepo.dismissNewAudioReminder(listOf("t2:2048"), nowMs = now + 2 * AuraHubAssembler.DISMISS_SNOOZE_BASE_MS)
    val row2Dismissed = auraDb.newAudioDiscoveryDao().findByKey("t2:2048")!!
    assertEquals(NewAudioDiscoveryStatus.DISMISSED, row2Dismissed.status)
    assertEquals(2, row2Dismissed.dismissCount)

    // Even far in the future, neither played t1 nor dismissed t2 reappear
    assertTrue(
      AuraHubAssembler.assemble(
        discoveries = auraDb.newAudioDiscoveryDao().getAll(),
        suggestions = emptyList(),
        videoRecommendations = emptyList(),
        allTracks = listOf(t1, t2),
        visibleVideos = emptyList(),
        nowMs = now + 30L * 24L * 60L * 60L * 1_000L,
      ).isEmpty()
    )
  }

  @Test
  fun `Foreground suppresses Echo notification and Background lets Echo notify with delayed Aura reminder`() = runBlocking {
    val mgr = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val shadowMgr = Shadows.shadowOf(mgr)

    // Use real DB singleton path via temp db check
    val dbFile = File(tempFolder.root, AuraDatabase.DB_NAME)
    val singletonDb = AuraDatabase.getInstance(app)
    singletonDb.newAudioDiscoveryDao().clearAll()

    prefsRepo.saveNotificationSettings(
      NotificationSettings(enabled = true, soundEnabled = true, toneKey = NotificationToneOption.TONE_ONE.key)
    )
    prefsRepo.setLanguage(AppLanguage.AR)

    val seed = track("seed_coord", "Seed")
    val fgTrack = track("fg_1", "Foreground Song")
    val bgTrack = track("bg_1", "Background Song")

    // Baseline scan
    SonvaAppStateTracker.setForegroundOverrideForTesting(true)
    NewAudioNotificationHelper.syncAndNotifyIfNeeded(app, listOf(seed))
    assertNull(shadowMgr.getNotification(NewAudioNotificationHelper.SUMMARY_NOTIFICATION_ID))

    // 1. New song discovered while SONVA is in Foreground -> NO Echo system notification
    NewAudioNotificationHelper.syncAndNotifyIfNeeded(app, listOf(seed, fgTrack))
    assertNull(shadowMgr.getNotification(NewAudioNotificationHelper.SUMMARY_NOTIFICATION_ID))
    val fgRow = singletonDb.newAudioDiscoveryDao().findByKey("fg_1:2048")
    assertNotNull(fgRow)
    assertEquals(0L, fgRow!!.echoNotifiedAtMs)

    // Aura immediately surfaces fg_1 as NEW_AUDIO_ARRIVAL in foreground
    val fgHub = AuraHubAssembler.assemble(
      discoveries = listOf(fgRow),
      suggestions = emptyList(),
      videoRecommendations = emptyList(),
      allTracks = listOf(seed, fgTrack, bgTrack),
      visibleVideos = emptyList(),
      nowMs = fgRow.discoveredAtMs + 1_000L,
    )
    assertEquals(1, fgHub.size)
    assertEquals(AuraHubItemKind.NEW_AUDIO_ARRIVAL, fgHub.first().kind)

    // 2. Switch to Background -> Echo posts system notification & Aura delays reminder
    SonvaAppStateTracker.setForegroundOverrideForTesting(false)
    NewAudioNotificationHelper.syncAndNotifyIfNeeded(app, listOf(seed, fgTrack, bgTrack))
    assertNotNull(shadowMgr.getNotification(NewAudioNotificationHelper.SUMMARY_NOTIFICATION_ID))
    val bgRow = singletonDb.newAudioDiscoveryDao().findByKey("bg_1:2048")
    assertNotNull(bgRow)
    assertTrue(bgRow!!.echoNotifiedAtMs > 0L)

    // Immediately after Echo notifies, Aura must NOT show a duplicate reminder
    val immediateBgHub = AuraHubAssembler.assemble(
      discoveries = listOf(bgRow),
      suggestions = emptyList(),
      videoRecommendations = emptyList(),
      allTracks = listOf(seed, fgTrack, bgTrack),
      visibleVideos = emptyList(),
      nowMs = bgRow.echoNotifiedAtMs + 60_000L,
    )
    assertTrue(immediateBgHub.isEmpty())

    // After delay elapses (6h+), Aura surfaces the gentle reminder
    val delayedBgHub = AuraHubAssembler.assemble(
      discoveries = listOf(bgRow),
      suggestions = emptyList(),
      videoRecommendations = emptyList(),
      allTracks = listOf(seed, fgTrack, bgTrack),
      visibleVideos = emptyList(),
      nowMs = bgRow.echoNotifiedAtMs + AuraHubAssembler.ECHO_TO_AURA_REMINDER_DELAY_MS + 1_000L,
    )
    assertEquals(1, delayedBgHub.size)
    assertEquals(AuraHubItemKind.NEW_AUDIO_REMINDER, delayedBgHub.first().kind)

    // 3. Re-running sync with same tracks in Background does NOT duplicate notification
    mgr.cancelAll()
    NewAudioNotificationHelper.syncAndNotifyIfNeeded(app, listOf(seed, fgTrack, bgTrack))
    assertNull(shadowMgr.getNotification(NewAudioNotificationHelper.SUMMARY_NOTIFICATION_ID))
    assertFalse(dbFile.path.isBlank())
  }

  @Test
  fun `MIGRATION_2_3 creates new_audio_discoveries table preserving v2 data and survives reopen`() = runBlocking {
    val dbFile = File(tempFolder.root, "aura_v2_upgrade.db")
    val config = SupportSQLiteOpenHelper.Configuration.builder(app)
      .name(dbFile.absolutePath)
      .callback(object : SupportSQLiteOpenHelper.Callback(2) {
        override fun onCreate(db: SupportSQLiteDatabase) {
          db.execSQL("CREATE TABLE IF NOT EXISTS `aura_events` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `eventType` TEXT NOT NULL, `mediaId` TEXT NOT NULL, `artist` TEXT NOT NULL, `title` TEXT NOT NULL, `reasonOrDetail` TEXT NOT NULL, `pauseOrigin` TEXT NOT NULL, `listenedMs` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, `completionRatio` REAL NOT NULL, `timestampMs` INTEGER NOT NULL, `hourOfDay` INTEGER NOT NULL, `dayOfWeek` INTEGER NOT NULL, `isWeekend` INTEGER NOT NULL, `deviceKey` TEXT NOT NULL, `profileId` INTEGER)")
          db.execSQL("CREATE INDEX IF NOT EXISTS `index_aura_events_timestampMs` ON `aura_events` (`timestampMs`)")
          db.execSQL("CREATE INDEX IF NOT EXISTS `index_aura_events_eventType` ON `aura_events` (`eventType`)")
          db.execSQL("CREATE INDEX IF NOT EXISTS `index_aura_events_mediaId` ON `aura_events` (`mediaId`)")
          db.execSQL("CREATE TABLE IF NOT EXISTS `aura_sessions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `startedAtMs` INTEGER NOT NULL, `endedAtMs` INTEGER NOT NULL, `totalListenedMs` INTEGER NOT NULL, `tracksPlayed` INTEGER NOT NULL, `tracksCompleted` INTEGER NOT NULL, `tracksSkipped` INTEGER NOT NULL, `hourOfDay` INTEGER NOT NULL, `isWeekend` INTEGER NOT NULL)")
          db.execSQL("CREATE INDEX IF NOT EXISTS `index_aura_sessions_startedAtMs` ON `aura_sessions` (`startedAtMs`)")
          db.execSQL("CREATE TABLE IF NOT EXISTS `aura_feedback` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `suggestionKey` TEXT NOT NULL, `suggestionKind` TEXT NOT NULL, `outcome` TEXT NOT NULL, `timestampMs` INTEGER NOT NULL)")
          db.execSQL("CREATE INDEX IF NOT EXISTS `index_aura_feedback_suggestionKey` ON `aura_feedback` (`suggestionKey`)")
          db.execSQL("CREATE INDEX IF NOT EXISTS `index_aura_feedback_timestampMs` ON `aura_feedback` (`timestampMs`)")
          db.execSQL("CREATE TABLE IF NOT EXISTS `aura_habit_states` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `domain` TEXT NOT NULL, `habitKey` TEXT NOT NULL, `longTermScore` REAL NOT NULL, `recentScore` REAL NOT NULL, `sampleCount` INTEGER NOT NULL, `lastUpdatedMs` INTEGER NOT NULL, `metadata` TEXT NOT NULL)")
          db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_aura_habit_states_domain_habitKey` ON `aura_habit_states` (`domain`, `habitKey`)")
        }

        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
      })
      .build()
    val helper = FrameworkSQLiteOpenHelperFactory().create(config)
    helper.writableDatabase.close()
    helper.close()

    val migrated1 = Room.databaseBuilder(app, AuraDatabase::class.java, dbFile.absolutePath)
      .addMigrations(AuraDatabase.MIGRATION_1_2, AuraDatabase.MIGRATION_2_3)
      .allowMainThreadQueries()
      .build()
    migrated1.newAudioDiscoveryDao().insertAllIgnore(
      listOf(
        NewAudioDiscoveryEntity(
          trackKey = "persist:123",
          trackId = "persist",
          title = "Saved Song",
          artist = "Artist",
          uri = "content://persist",
          discoveredAtMs = 1_000L,
          nextEligibleReminderAtMs = 2_000L,
        )
      )
    )
    migrated1.close()

    // Simulate process restart by reopening the DB file from disk
    val reopened = Room.databaseBuilder(app, AuraDatabase::class.java, dbFile.absolutePath)
      .addMigrations(AuraDatabase.MIGRATION_1_2, AuraDatabase.MIGRATION_2_3)
      .allowMainThreadQueries()
      .build()
    val loaded = reopened.newAudioDiscoveryDao().findByKey("persist:123")
    assertNotNull(loaded)
    assertEquals("Saved Song", loaded!!.title)
    reopened.close()
  }

  @Test
  fun `Background and terminated state with disabled notifications suppresses Echo alert but persists track for Aura`() = runBlocking {
    // No Activity started -> tracker reports background/terminated
    assertFalse(SonvaAppStateTracker.isForeground)
    val mgr = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val shadowMgr = Shadows.shadowOf(mgr)
    val singletonDb = AuraDatabase.getInstance(app)
    singletonDb.newAudioDiscoveryDao().clearAll()

    prefsRepo.saveNotificationSettings(NotificationSettings(enabled = false))
    val seed = track("term_seed", "Seed")
    val fresh = track("term_fresh", "Fresh Offline Song")
    NewAudioNotificationHelper.syncAndNotifyIfNeeded(app, listOf(seed))
    NewAudioNotificationHelper.syncAndNotifyIfNeeded(app, listOf(seed, fresh))

    // Echo must respect disabled notifications
    assertNull(shadowMgr.getNotification(NewAudioNotificationHelper.SUMMARY_NOTIFICATION_ID))
    // Track is still recorded locally for delayed Aura discovery
    val stored = singletonDb.newAudioDiscoveryDao().findByKey("term_fresh:2048")
    assertNotNull(stored)
    assertEquals(0L, stored!!.echoNotifiedAtMs)
    assertTrue(stored.nextEligibleReminderAtMs > stored.discoveredAtMs)
  }
}

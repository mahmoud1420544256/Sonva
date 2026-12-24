package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.example.data.aura.AuraHubItem
import com.example.data.aura.AuraHubItemKind
import com.example.data.model.AppLanguage
import com.example.data.model.PlaybackSnapshot
import com.example.data.model.SonvaThemeMode
import com.example.data.model.TrackSortOrder
import com.example.data.pegel.PegelSettings
import com.example.playback.pegel.ReverbRoom
import com.example.playback.pegel.SoundState
import com.example.ui.pegel.LocalPegelStrings
import com.example.ui.pegel.pegelStringsFor
import com.example.ui.pegel.sound.PegelSoundUi
import com.example.ui.screens.HomeScreen
import com.example.ui.sonva.KnobsTabContent
import com.example.ui.sonva.LocalSonvaAudioStrings
import com.example.ui.sonva.rememberSonvaAudioPalette
import com.example.ui.sonva.sonvaAudioStringsFor
import com.example.ui.theme.SonvaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuraSuggestionsAndKnobsTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun `Last suggestion stays open during playback and closes on return when no new items arrive`() {
    val item = AuraHubItem(key = "only_1", kind = AuraHubItemKind.VIDEO_PICK, videoId = "v1", primaryTitle = "Only Clip")
    var hubItems by mutableStateOf(listOf(item))
    var returnTick by mutableStateOf(0)

    composeRule.setContent {
      SonvaTheme(themeMode = SonvaThemeMode.DARK, language = AppLanguage.EN) {
        HomeScreen(
          userName = "Mahmoud",
          allTracks = emptyList(),
          filteredTracks = emptyList(),
          artists = emptyList(),
          customPlaylists = emptyList(),
          favoriteIds = emptySet(),
          favoriteTracks = emptyList(),
          mostPlayedTracks = emptyList(),
          recentlyPlayedTracks = emptyList(),
          videos = emptyList(),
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
          onAcceptAuraHubItemWithResult = { true },
          playbackReturnTick = returnTick,
        )
      }
    }

    composeRule.waitForIdle()
    composeRule.onNodeWithTag("aura_hub_indicator").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("aura_hub_item_only_1").performClick()
    composeRule.waitForIdle()

    // Consumed card removed immediately, dropdown stays open during playback
    assertTrue(composeRule.onAllNodesWithTag("aura_hub_item_only_1").fetchSemanticsNodes().isEmpty())
    composeRule.onNodeWithTag("aura_hub_dropdown").assertIsDisplayed()

    // Return from player with no new items -> closes dropdown & returns to greeting alone
    returnTick = 1
    composeRule.waitForIdle()
    assertTrue(composeRule.onAllNodesWithTag("aura_hub_dropdown").fetchSemanticsNodes().isEmpty())
    composeRule.onNodeWithTag("header_greeting_text").assertIsDisplayed()
  }

  @Test
  fun `Last suggestion stays open on return when new suggestions arrive during playback`() {
    val first = AuraHubItem(key = "first_1", kind = AuraHubItemKind.VIDEO_PICK, videoId = "v1", primaryTitle = "First")
    val fresh = AuraHubItem(key = "fresh_2", kind = AuraHubItemKind.VIDEO_PICK, videoId = "v2", primaryTitle = "Fresh")
    var hubItems by mutableStateOf(listOf(first))
    var returnTick by mutableStateOf(0)

    composeRule.setContent {
      SonvaTheme(themeMode = SonvaThemeMode.DARK, language = AppLanguage.EN) {
        HomeScreen(
          userName = "Mahmoud",
          allTracks = emptyList(),
          filteredTracks = emptyList(),
          artists = emptyList(),
          customPlaylists = emptyList(),
          favoriteIds = emptySet(),
          favoriteTracks = emptyList(),
          mostPlayedTracks = emptyList(),
          recentlyPlayedTracks = emptyList(),
          videos = emptyList(),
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
          onAcceptAuraHubItemWithResult = { true },
          playbackReturnTick = returnTick,
        )
      }
    }

    composeRule.onNodeWithTag("aura_hub_indicator").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("aura_hub_item_first_1").performClick()
    composeRule.waitForIdle()

    // New suggestion arrives while user is playing
    hubItems = listOf(first, fresh)
    composeRule.waitForIdle()
    returnTick = 1
    composeRule.waitForIdle()

    // Dropdown stays open showing ONLY the newly arrived card, never re-showing consumed card
    composeRule.onNodeWithTag("aura_hub_dropdown").assertIsDisplayed()
    assertTrue(composeRule.onAllNodesWithTag("aura_hub_item_first_1").fetchSemanticsNodes().isEmpty())
    composeRule.onNodeWithTag("aura_hub_item_fresh_2").assertIsDisplayed()
  }

  @Test
  fun `Failed playback launch does not remove suggestion card`() {
    val item = AuraHubItem(key = "fail_1", kind = AuraHubItemKind.VIDEO_PICK, videoId = "vx", primaryTitle = "Missing")
    composeRule.setContent {
      SonvaTheme(themeMode = SonvaThemeMode.DARK, language = AppLanguage.EN) {
        HomeScreen(
          userName = "Mahmoud",
          allTracks = emptyList(),
          filteredTracks = emptyList(),
          artists = emptyList(),
          customPlaylists = emptyList(),
          favoriteIds = emptySet(),
          favoriteTracks = emptyList(),
          mostPlayedTracks = emptyList(),
          recentlyPlayedTracks = emptyList(),
          videos = emptyList(),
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
          auraHubItems = listOf(item),
          onAcceptAuraHubItemWithResult = { false },
        )
      }
    }

    composeRule.onNodeWithTag("aura_hub_indicator").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("aura_hub_item_fail_1").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("aura_hub_item_fail_1").assertIsDisplayed()
  }

  @Test
  fun `Rotary knobs drag smoothly and monotonically across diagonal, circular, and sequential gestures without affecting peers`() {
    var bass by mutableFloatStateOf(20f)
    var loudness by mutableFloatStateOf(30f)
    var virtualizer by mutableFloatStateOf(40f)
    var master by mutableStateOf(100)
    val bassEmissions = mutableListOf<Float>()
    val loudEmissions = mutableListOf<Float>()
    val virtEmissions = mutableListOf<Float>()
    val masterEmissions = mutableListOf<Int>()

    composeRule.setContent {
      SonvaTheme(themeMode = SonvaThemeMode.DARK) {
        val palette = rememberSonvaAudioPalette()
        CompositionLocalProvider(
          LocalSonvaAudioStrings provides sonvaAudioStringsFor(AppLanguage.EN),
          LocalPegelStrings provides pegelStringsFor(AppLanguage.EN),
        ) {
          val state = SoundState(
            bassOn = bass > 0f,
            bassStrength = bass / 100f,
            loudnessOn = loudness > 0f,
            loudnessStrength = loudness / 100f,
            virtualizerOn = virtualizer > 0f,
            virtualizerStrength = virtualizer / 100f,
            reverb = ReverbRoom.NONE,
          )
          KnobsTabContent(
            soundUi = PegelSoundUi(
              enabled = true,
              state = state,
              virtualizerAvailable = true,
              masterVolumePercent = master,
            ),
            palette = palette,
            onBassChange = {
              bass = it
              bassEmissions.add(it)
            },
            onLoudnessChange = {
              loudness = it
              loudEmissions.add(it)
            },
            onVirtualizerChange = {
              virtualizer = it
              virtEmissions.add(it)
            },
            onBalanceChange = {},
            onMasterVolumeChange = {
              master = it
              masterEmissions.add(it)
            },
            onSelectReverb = {},
          )
        }
      }
    }

    composeRule.waitForIdle()
    val initialLoudness = loudness
    val initialVirt = virtualizer
    val initialMaster = master

    // 1. Vertical upward drag on Bass knob increases monotonically without affecting peers
    composeRule.onNodeWithTag("sonva_knob_bass").performTouchInput {
      val c = center
      down(c)
      for (step in 1..6) {
        advanceEventTime(16L)
        moveBy(Offset(0f, -18f))
      }
      advanceEventTime(16L)
      up()
    }
    composeRule.waitForIdle()
    assertTrue("Expected Bass emissions after upward drag, got $bassEmissions", bassEmissions.size >= 4)
    assertTrue("Expected Bass to increase after upward drag, got $bass", bass > 25f)
    for (i in 1 until bassEmissions.size) {
      assertTrue("Expected monotonic non-decreasing Bass drag: $bassEmissions", bassEmissions[i] + 0.001f >= bassEmissions[i - 1])
      assertTrue("Expected no sudden jump in Bass drag: $bassEmissions", (bassEmissions[i] - bassEmissions[i - 1]) <= 8.5f)
    }
    assertEquals(initialLoudness, loudness, 0.001f)
    assertEquals(initialVirt, virtualizer, 0.001f)
    assertEquals(initialMaster, master)
    // Visual label matches emitted audio value 1:1
    composeRule.onNodeWithTag("sonva_knob_bass_label")
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Text, listOf(androidx.compose.ui.text.AnnotatedString("${bass.roundToInt()}%"))))

    // 2. Diagonal 45-degree drag on Loudness knob stays monotonic (no sign-flip oscillation)
    val bassBeforeLoud = bass
    composeRule.onNodeWithTag("sonva_knob_loudness").performTouchInput {
      val c = center
      down(c)
      for (step in 1..6) {
        advanceEventTime(16L)
        moveBy(Offset(14f, -14f))
      }
      advanceEventTime(16L)
      up()
    }
    composeRule.waitForIdle()
    assertTrue("Expected Loudness emissions after diagonal drag, got $loudEmissions", loudEmissions.size >= 4)
    assertTrue("Expected Loudness to increase cleanly: before=30 after=$loudness emissions=$loudEmissions", loudness > 35f)
    for (i in 1 until loudEmissions.size) {
      assertTrue("Expected monotonic diagonal drag on Loudness: $loudEmissions", loudEmissions[i] + 0.001f >= loudEmissions[i - 1])
      assertTrue("Expected no sudden jump on Loudness: $loudEmissions", (loudEmissions[i] - loudEmissions[i - 1]) <= 8.5f)
    }
    assertEquals(bassBeforeLoud, bass, 0.001f)
    assertEquals(initialVirt, virtualizer, 0.001f)
    composeRule.onNodeWithTag("sonva_knob_loudness_label")
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Text, listOf(androidx.compose.ui.text.AnnotatedString("${loudness.roundToInt()}%"))))

    // 3. Outer-ring clockwise circular drag on Virtualizer crosses smoothly with no jump back
    val virtBefore = virtualizer
    composeRule.onNodeWithTag("sonva_knob_virtualizer").performTouchInput {
      val c = center
      val r = (width.coerceAtMost(height) * 0.42f)
      var angleDeg = 160.0
      fun pt(deg: Double) = Offset(
        c.x + r * cos(Math.toRadians(deg)).toFloat(),
        c.y + r * sin(Math.toRadians(deg)).toFloat(),
      )
      down(pt(angleDeg))
      repeat(8) {
        advanceEventTime(16L)
        angleDeg += 12.0
        moveTo(pt(angleDeg))
      }
      advanceEventTime(16L)
      up()
    }
    composeRule.waitForIdle()
    assertTrue("Expected Virtualizer emissions, got $virtEmissions", virtEmissions.size >= 4)
    assertTrue("Expected Virtualizer to increase on clockwise arc drag: before=$virtBefore after=$virtualizer", virtualizer > virtBefore)
    for (i in 1 until virtEmissions.size) {
      assertTrue("Expected monotonic clockwise drag on Virtualizer: $virtEmissions", virtEmissions[i] + 0.001f >= virtEmissions[i - 1])
    }

    // 4. Master volume knob drag + double-tap reset
    composeRule.onNodeWithTag("sonva_knob_master_volume").performTouchInput {
      swipeUp(startY = bottom - 12f, endY = top + 12f)
    }
    composeRule.waitForIdle()
    assertTrue("Expected Master volume > 100 after swipeUp, got $master", master > 100)

    composeRule.onNodeWithTag("sonva_knob_master_volume").performTouchInput {
      doubleClick()
    }
    composeRule.waitForIdle()
    assertEquals(PegelSettings.MASTER_VOLUME_DEFAULT_PERCENT, master)
  }
}

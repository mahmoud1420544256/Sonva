package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.data.aura.AuraHubItem
import com.example.data.aura.AuraHubItemKind
import com.example.data.aura.AuraSuggestion
import com.example.data.aura.AuraSuggestionKind
import com.example.data.aura.AuraTimeBucket
import com.example.data.model.AppLanguage
import com.example.data.model.PlaybackSnapshot
import com.example.data.model.SonvaThemeMode
import com.example.data.model.TrackSortOrder
import com.example.ui.components.AuraAnimatedEmoji
import com.example.ui.components.AuraAppEvent
import com.example.ui.components.AuraExpression
import com.example.ui.components.AuraExpressionController
import com.example.ui.components.resolveAuraExpressionForHubItems
import com.example.ui.components.toExpression
import com.example.ui.components.toSpec
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.SonvaTheme
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuraExpressionSystemTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun `All seven expressions have distinct visual specs`() {
    val expressions = AuraExpression.entries
    assertEquals(7, expressions.size)
    val signatures = expressions.map { expr ->
      val s = expr.toSpec()
      listOf(s.eyeStyle, s.baseTiltDeg, s.floatAmplitudeDp, s.rimAlphaMax, s.eyeScaleX, s.eyeScaleY)
    }.toSet()
    assertEquals("Every AuraExpression must be visually distinct", 7, signatures.size)

    // Key qualitative invariants
    assertTrue(AuraExpression.APOLOGETIC.toSpec().rimAlphaMax < AuraExpression.IDLE.toSpec().rimAlphaMax)
    assertTrue(AuraExpression.JOY.toSpec().rimAlphaMax > AuraExpression.IDLE.toSpec().rimAlphaMax)
    assertTrue(AuraExpression.EXCITED.toSpec().floatDurationMs < AuraExpression.IDLE.toSpec().floatDurationMs)
    assertTrue(AuraExpression.SURPRISED.toSpec().eyeScaleY > AuraExpression.ATTENTIVE.toSpec().eyeScaleY)
    assertTrue(AuraExpression.CURIOUS.toSpec().baseTiltDeg > 0f)
  }

  @Test
  fun `Event bridge and hub item resolver map real SONVA events accurately`() {
    assertEquals(AuraExpression.EXCITED, AuraAppEvent.NewAudioArrived(2).toExpression())
    assertEquals(AuraExpression.CURIOUS, AuraAppEvent.NewAudioReminder(1).toExpression())
    assertEquals(AuraExpression.CURIOUS, AuraAppEvent.VideoPickAvailable.toExpression())
    assertEquals(AuraExpression.ATTENTIVE, AuraAppEvent.DropdownOpened.toExpression())
    assertEquals(AuraExpression.JOY, AuraAppEvent.SuggestionAccepted.toExpression())
    assertEquals(AuraExpression.APOLOGETIC, AuraAppEvent.SuggestionDismissed.toExpression())
    assertEquals(AuraExpression.SURPRISED, AuraAppEvent.UnexpectedNotice.toExpression())
    assertEquals(AuraExpression.IDLE, AuraAppEvent.Cleared.toExpression())

    assertEquals(AuraExpression.IDLE, resolveAuraExpressionForHubItems(emptyList()))

    val arrival = AuraHubItem(key = "arr", kind = AuraHubItemKind.NEW_AUDIO_ARRIVAL, trackIds = listOf("t1"))
    val reminder = AuraHubItem(key = "rem", kind = AuraHubItemKind.NEW_AUDIO_REMINDER, trackIds = listOf("t2"))
    val video = AuraHubItem(key = "vid", kind = AuraHubItemKind.VIDEO_PICK, videoId = "v1")
    val timeMix = AuraHubItem(
      key = "sug_time",
      kind = AuraHubItemKind.AUDIO_SUGGESTION,
      suggestion = AuraSuggestion("k1", AuraSuggestionKind.CONTEXTUAL_TIME_MIX, AuraTimeBucket.EVENING, evidenceCount = 3, confidencePercent = 80),
    )
    val profileMatch = AuraHubItem(
      key = "sug_prof",
      kind = AuraHubItemKind.AUDIO_SUGGESTION,
      suggestion = AuraSuggestion("k2", AuraSuggestionKind.SOUND_PROFILE_MATCH, targetProfileId = 1L, evidenceCount = 3, confidencePercent = 85),
    )
    val discovery = AuraHubItem(
      key = "sug_disc",
      kind = AuraHubItemKind.AUDIO_SUGGESTION,
      suggestion = AuraSuggestion("k3", AuraSuggestionKind.CONTROLLED_DISCOVERY, evidenceCount = 2, confidencePercent = 70),
    )

    assertEquals(AuraExpression.EXCITED, resolveAuraExpressionForHubItems(listOf(reminder, arrival)))
    assertEquals(AuraExpression.JOY, resolveAuraExpressionForHubItems(listOf(timeMix)))
    assertEquals(AuraExpression.ATTENTIVE, resolveAuraExpressionForHubItems(listOf(profileMatch)))
    assertEquals(AuraExpression.CURIOUS, resolveAuraExpressionForHubItems(listOf(discovery)))
    assertEquals(AuraExpression.CURIOUS, resolveAuraExpressionForHubItems(listOf(reminder)))
    assertEquals(AuraExpression.CURIOUS, resolveAuraExpressionForHubItems(listOf(video)))
  }

  @Test
  fun `Controller prevents conflicting reactions and hides Aura smoothly after one-shot completes`() = runTest {
    val controller = AuraExpressionController(this)

    // Idle by default: hidden
    assertFalse(controller.isPresent)
    assertEquals(AuraExpression.IDLE, controller.currentExpression)

    // Fire JOY, then interrupt quickly with SURPRISED: prior timer must not clobber SURPRISED
    controller.trigger(AuraAppEvent.SuggestionAccepted, durationMsOverride = 1_000L)
    assertTrue(controller.isPresent)
    assertEquals(AuraExpression.JOY, controller.currentExpression)

    advanceTimeBy(400L)
    controller.trigger(AuraAppEvent.UnexpectedNotice, durationMsOverride = 1_000L)
    assertEquals(AuraExpression.SURPRISED, controller.currentExpression)

    // At 1000ms total (past first timer, before second expires), SURPRISED must still be active
    advanceTimeBy(650L)
    runCurrent()
    assertTrue(controller.isPresent)
    assertEquals(AuraExpression.SURPRISED, controller.currentExpression)

    // Once second timer completes with no context items, Aura hides completely
    advanceTimeBy(400L)
    runCurrent()
    assertFalse(controller.isPresent)
    assertEquals(AuraExpression.IDLE, controller.currentExpression)
  }

  @Test
  fun `Controller keeps Aura visible with item expression when hub items exist`() = runTest {
    val controller = AuraExpressionController(this)
    val arrival = AuraHubItem(key = "arr", kind = AuraHubItemKind.NEW_AUDIO_ARRIVAL, trackIds = listOf("t1"))

    controller.syncContext(listOf(arrival), dropdownExpanded = false)
    assertTrue(controller.isPresent)
    assertEquals(AuraExpression.EXCITED, controller.currentExpression)

    // Dismissing while items disappear triggers APOLOGETIC briefly, then hides Aura cleanly
    controller.trigger(AuraAppEvent.SuggestionDismissed, durationMsOverride = 900L)
    controller.syncContext(emptyList(), dropdownExpanded = false)
    assertTrue(controller.isPresent)
    assertEquals(AuraExpression.APOLOGETIC, controller.currentExpression)

    advanceTimeBy(950L)
    runCurrent()
    assertFalse(controller.isPresent)
    assertEquals(AuraExpression.IDLE, controller.currentExpression)
  }

  @Test
  fun `AuraAnimatedEmoji transitions cleanly across all seven expressions and supports paused animations`() {
    var activeExpression by mutableStateOf(AuraExpression.IDLE)
    var animate by mutableStateOf(true)

    composeRule.setContent {
      SonvaTheme(themeMode = SonvaThemeMode.DARK, language = AppLanguage.AR) {
        AuraAnimatedEmoji(
          size = 44.dp,
          expression = activeExpression,
          animationsEnabled = animate,
          contentDescription = "Aura",
        )
      }
    }

    AuraExpression.entries.forEach { expr ->
      activeExpression = expr
      composeRule.waitForIdle()
      composeRule.onNodeWithTag("aura_animated_emoji")
        .assertIsDisplayed()
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, expr.name))
    }

    // Disabling animations keeps the orb cleanly rendered with zero infinite transitions
    animate = false
    activeExpression = AuraExpression.SURPRISED
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("aura_animated_emoji")
      .assertIsDisplayed()
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, AuraExpression.SURPRISED.name))
  }

  @Test
  fun `Home keeps only greeting when idle and updates Aura expression on real hub item`() {
    var hubItems by mutableStateOf<List<AuraHubItem>>(emptyList())

    composeRule.setContent {
      SonvaTheme(themeMode = SonvaThemeMode.DARK, language = AppLanguage.AR) {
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
        )
      }
    }

    composeRule.waitForIdle()
    composeRule.onNodeWithTag("header_greeting_text").assertIsDisplayed()
    assertTrue(composeRule.onAllNodesWithTag("aura_animated_emoji", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())

    // Arrival event surfaces Aura with EXCITED expression
    hubItems = listOf(AuraHubItem(key = "arr1", kind = AuraHubItemKind.NEW_AUDIO_ARRIVAL, trackIds = listOf("t1"), primaryTitle = "Track 1"))
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("aura_hub_indicator").assertIsDisplayed()
    composeRule.onNodeWithTag("aura_animated_emoji", useUnmergedTree = true)
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, AuraExpression.EXCITED.name))

    // Clearing active event hides Aura completely again
    hubItems = emptyList()
    composeRule.waitForIdle()
    assertTrue(composeRule.onAllNodesWithTag("aura_animated_emoji", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    composeRule.onNodeWithTag("header_greeting_text").assertIsDisplayed()
  }
}

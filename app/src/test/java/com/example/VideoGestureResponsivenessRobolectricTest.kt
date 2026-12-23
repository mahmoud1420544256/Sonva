package com.example

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.down
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.moveTo
import androidx.compose.ui.test.up
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.AppLanguage
import com.example.data.model.SonvaThemeMode
import com.example.data.model.VideoItem
import com.example.playback.VideoPlaybackEngine
import com.example.playback.VideoPlaybackSnapshot
import com.example.ui.components.findActivity
import com.example.ui.screens.ACTION_VOLUME_CHANGED
import com.example.ui.screens.DEFAULT_BRIGHTNESS_FALLBACK
import com.example.ui.screens.EXTRA_VOLUME_STREAM_TYPE
import com.example.ui.screens.MIN_PLAYER_BRIGHTNESS
import com.example.ui.screens.VideoPlayerScreen
import com.example.ui.screens.VideoVerticalHudKind
import com.example.ui.screens.computeSyncedVolumeFraction
import com.example.ui.screens.playitSurfaceGestures
import com.example.ui.screens.resolveInitialBrightnessFraction
import com.example.ui.theme.SonvaTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VideoGestureResponsivenessRobolectricTest {

  @get:Rule
  val composeRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var audioManager: AudioManager

  private val sampleVideo = VideoItem(
    id = "vid_gesture_1",
    uri = "content://media/external/video/media/777",
    title = "Gesture Test Video",
    displayName = "gesture_test.mp4",
    durationMs = 120_000L,
    width = 1920,
    height = 1080,
  )

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    VideoPlaybackEngine.stopAndReleaseSession(context)
    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, maxVol / 2, 0)
    Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
  }

  @After
  fun tearDown() {
    VideoPlaybackEngine.stopAndReleaseSession(context)
    Shadows.shadowOf(Looper.getMainLooper()).idle()
  }

  private fun setPlayerContent(
    stateFlow: MutableStateFlow<VideoPlaybackSnapshot>,
    onSetAudioBoostPercent: (Int) -> Unit = { VideoPlaybackEngine.setAudioBoostPercent(it) },
    onBeginTempBoost: () -> Unit = {},
    onEndTempBoost: () -> Unit = {},
    onActivityReady: (Activity?) -> Unit = {},
    onShowChanged: (() -> Unit)? = null,
  ) {
    composeRule.setContent {
      val ctx = LocalContext.current
      val act = ctx.findActivity()
      onActivityReady(act)
      val snapState = androidx.compose.runtime.remember(stateFlow) { mutableStateOf(stateFlow.value) }
      androidx.compose.runtime.LaunchedEffect(stateFlow) {
        stateFlow.collect { snapState.value = it }
      }
      val snap = snapState.value
      SonvaTheme(themeMode = SonvaThemeMode.DARK, language = AppLanguage.EN) {
        VideoPlayerScreen(
          video = sampleVideo,
          videoState = snap,
          onStartVideo = {},
          onTogglePlayPause = {},
          onSeekTo = {},
          onSeekBy = {},
          onSetSpeed = {},
          onToggleRepeat = {},
          onBack = {},
          onBeginTempBoost = onBeginTempBoost,
          onEndTempBoost = onEndTempBoost,
          onSetAudioBoostPercent = onSetAudioBoostPercent,
        )
      }
    }
    composeRule.waitForIdle()
  }

  // Test 1: Drag remains active while currentPositionMs updates every 250ms during playback
  @Test
  fun `1 - volume drag stays active and HUD remains visible while positionMs ticks every 250ms`() {
    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, (maxVol * 0.3f).toInt(), 0)
    val stateFlow = MutableStateFlow(
      VideoPlaybackSnapshot(
        currentVideo = sampleVideo,
        playing = true,
        positionMs = 1_000L,
        durationMs = 120_000L,
      ),
    )
    var hudEndedCount = 0
    val volumeDeltas = mutableListOf<Float>()

    composeRule.setContent {
      var snap by androidx.compose.runtime.remember(stateFlow) { mutableStateOf(stateFlow.value) }
      androidx.compose.runtime.LaunchedEffect(stateFlow) {
        stateFlow.collect { snap = it }
      }
      SonvaTheme(themeMode = SonvaThemeMode.DARK, language = AppLanguage.EN) {
        Box(
          modifier = Modifier
            .size(width = 400.dp, height = 800.dp)
            .testTag("gesture_surface")
            .playitSurfaceGestures(
              isLocked = false,
              durationMs = snap.durationMs,
              onTap = {},
              onDoubleTapSide = {},
              onBeginTempBoost = {},
              onEndTempBoost = {},
              onPinchZoom = {},
              onBrightnessDelta = {},
              onVolumeDelta = { volumeDeltas.add(it) },
              onVerticalHudEnd = { hudEndedCount++ },
              onHorizontalScrubStart = {},
              onHorizontalScrubDeltaMs = {},
              onHorizontalScrubCommit = {},
            ),
        )
      }
    }

    val root = composeRule.onNodeWithTag("gesture_surface")
    root.performTouchInput {
      down(Offset(width * 0.78f, height * 0.75f))
      moveBy(Offset(0f, -60f))
    }
    composeRule.waitForIdle()
    val deltasBeforeTicks = volumeDeltas.size
    assertTrue("Expected initial volume deltas after crossing slop", deltasBeforeTicks > 0)
    assertEquals(0, hudEndedCount)

    // Simulate 5 ticker updates (every 250ms) while the finger remains down and moves continuously.
    for (tick in 1..5) {
      composeRule.runOnIdle {
        stateFlow.value = stateFlow.value.copy(positionMs = 1_000L + tick * 250L)
      }
      composeRule.mainClock.advanceTimeBy(250L)
      root.performTouchInput {
        moveBy(Offset(0f, -30f))
      }
      composeRule.waitForIdle()
      assertEquals("pointerInput must NOT restart or call onVerticalHudEnd on tick $tick", 0, hudEndedCount)
    }

    assertTrue("Volume deltas should keep arriving across all ticks", volumeDeltas.size >= deltasBeforeTicks + 5)

    // Also verify end-to-end HUD stays visible on VideoPlayerScreen during ticks.
    root.performTouchInput { up() }
    composeRule.waitForIdle()
    assertEquals(1, hudEndedCount)
  }

  // Test 1b (End-to-End VideoPlayerScreen HUD check during ticks)
  @Test
  fun `1b - VideoPlayerScreen HUD stays displayed across 250ms positionMs updates`() {
    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, maxVol / 2, 0)
    val stateFlow = MutableStateFlow(
      VideoPlaybackSnapshot(
        currentVideo = sampleVideo,
        playing = true,
        positionMs = 5_000L,
        durationMs = 120_000L,
      ),
    )
    setPlayerContent(stateFlow)

    val root = composeRule.onNodeWithTag("video_player_root")
    root.performTouchInput {
      down(Offset(width * 0.80f, height * 0.65f))
      moveBy(Offset(0f, -50f))
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("video_gesture_hud").assertIsDisplayed()

    for (tick in 1..4) {
      composeRule.runOnIdle {
        stateFlow.value = stateFlow.value.copy(positionMs = 5_000L + tick * 250L)
      }
      composeRule.waitForIdle()
      root.performTouchInput {
        moveBy(Offset(0f, -25f))
      }
      composeRule.waitForIdle()
      composeRule.onNodeWithTag("video_gesture_hud").assertIsDisplayed()
    }

    root.performTouchInput { up() }
    composeRule.waitForIdle()
  }

  // Test 2: Slow continuous drag up then fast drag up — continuous response & initial slop preserved
  @Test
  fun `2 - slow continuous drag up then fast drag up raises volume continuously without losing slop delta`() {
    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 2, 0)
    val stateFlow = MutableStateFlow(
      VideoPlaybackSnapshot(
        currentVideo = sampleVideo,
        playing = true,
        positionMs = 2_000L,
        durationMs = 120_000L,
      ),
    )
    setPlayerContent(stateFlow)

    val root = composeRule.onNodeWithTag("video_player_root")
    root.performTouchInput {
      down(Offset(width * 0.80f, height * 0.65f))
      repeat(10) {
        moveBy(Offset(0f, -8f), delayMillis = 16L)
      }
      // Fast upward continuation in same gesture
      moveBy(Offset(0f, -120f), delayMillis = 16L)
    }
    composeRule.waitForIdle()
    val raisedVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
    assertTrue("Expected volume to rise continuously above 2, was $raisedVol", raisedVol > 2)
    composeRule.onNodeWithTag("video_gesture_hud").assertIsDisplayed()

    root.performTouchInput { up() }
    composeRule.waitForIdle()
  }

  // Test 3: Continuous drag down lowers volume while playing
  @Test
  fun `3 - continuous drag down lowers volume while playing`() {
    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, maxVol - 1, 0)
    val stateFlow = MutableStateFlow(
      VideoPlaybackSnapshot(
        currentVideo = sampleVideo,
        playing = true,
        positionMs = 4_000L,
        durationMs = 120_000L,
      ),
    )
    setPlayerContent(stateFlow)

    val root = composeRule.onNodeWithTag("video_player_root")
    root.performTouchInput {
      down(Offset(width * 0.80f, height * 0.25f))
      moveBy(Offset(0f, 60f))
    }
    composeRule.runOnIdle {
      stateFlow.value = stateFlow.value.copy(positionMs = 4_250L)
    }
    root.performTouchInput {
      moveBy(Offset(0f, 180f))
      up()
    }
    composeRule.waitForIdle()
    val loweredVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
    assertTrue("Expected volume to decrease below ${maxVol - 1}, was $loweredVol", loweredVol < maxVol - 1)
  }

  // Test 4: Paused video — boost up to >=150% then reverse down to <=80% in same gesture clears boost
  @Test
  fun `4 - paused video boost up past 150 percent then down to 80 percent in same gesture clears audioBoostPercent`() {
    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, maxVol, 0)
    val stateFlow = MutableStateFlow(
      VideoPlaybackSnapshot(
        currentVideo = sampleVideo,
        playing = false,
        positionMs = 10_000L,
        durationMs = 120_000L,
        audioBoostPercent = 0,
      ),
    )
    var latestReportedBoost = 0
    setPlayerContent(
      stateFlow = stateFlow,
      onSetAudioBoostPercent = { pct ->
        latestReportedBoost = pct
        VideoPlaybackEngine.setAudioBoostPercent(pct)
        stateFlow.value = stateFlow.value.copy(audioBoostPercent = pct)
      },
    )

    val root = composeRule.onNodeWithTag("video_player_root")
    // Drag up hard to push from 100% into ~160%+ boost zone
    root.performTouchInput {
      down(Offset(width * 0.82f, height * 0.65f))
      moveBy(Offset(0f, -height * 0.45f))
    }
    composeRule.waitForIdle()
    assertTrue("Expected boost >= 40% (140%+ total), got $latestReportedBoost", latestReportedBoost >= 40)

    // Reverse direction within the SAME gesture down to <= 80%
    root.performTouchInput {
      moveBy(Offset(0f, height * 0.60f))
      up()
    }
    composeRule.waitForIdle()

    assertEquals("Boost must return to 0 after reversing below 100%", 0, latestReportedBoost)
    assertEquals("Engine audioBoostPercent must be 0", 0, VideoPlaybackEngine.state.value.audioBoostPercent)
    assertTrue(
      "System volume should have dropped below maxVolume, was ${audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)}",
      audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) < maxVol,
    )
  }

  // Test 5: External STREAM_MUSIC change + VOLUME_CHANGED_ACTION updates HUD starting point
  @Test
  fun `5 - external system volume change syncs HUD start value on next gesture`() {
    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, maxVol, 0)
    val stateFlow = MutableStateFlow(
      VideoPlaybackSnapshot(
        currentVideo = sampleVideo,
        playing = false,
        durationMs = 120_000L,
      ),
    )
    setPlayerContent(stateFlow)

    // Simulate external hardware volume change to ~20%
    val lowStep = (maxVol * 0.2f).toInt().coerceAtLeast(1)
    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, lowStep, 0)
    context.sendBroadcast(
      Intent(ACTION_VOLUME_CHANGED).putExtra(EXTRA_VOLUME_STREAM_TYPE, AudioManager.STREAM_MUSIC),
    )
    Shadows.shadowOf(Looper.getMainLooper()).idle()
    composeRule.waitForIdle()

    val expectedStartPct = Math.round((lowStep.toFloat() / maxVol.toFloat()) * 100f)
    val root = composeRule.onNodeWithTag("video_player_root")
    root.performTouchInput {
      down(Offset(width * 0.82f, height * 0.60f))
      moveBy(Offset(0f, -24f))
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("video_gesture_hud").assertIsDisplayed()

    // Volume should start near lowStep (~20%), NOT near 100%
    val newVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
    assertTrue(
      "Expected gesture to start near $lowStep (~$expectedStartPct%), not jump to max $maxVol; got $newVol",
      newVol <= lowStep + 3,
    )
    root.performTouchInput { up() }
    composeRule.waitForIdle()
  }

  // Test 6: Changing boost via VideoProToolsBottomSheet updates start of next gesture
  @Test
  fun `6 - changing boost via ProTools state syncs start value of next volume gesture`() {
    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, maxVol, 0)
    val stateFlow = MutableStateFlow(
      VideoPlaybackSnapshot(
        currentVideo = sampleVideo,
        playing = false,
        durationMs = 120_000L,
        audioBoostPercent = 0,
      ),
    )
    setPlayerContent(stateFlow)

    // Simulate boost changed to +50% (150% total) from VideoProToolsBottomSheet slider
    composeRule.runOnIdle {
      stateFlow.value = stateFlow.value.copy(audioBoostPercent = 50)
    }
    composeRule.waitForIdle()

    val root = composeRule.onNodeWithTag("video_player_root")
    root.performTouchInput {
      down(Offset(width * 0.82f, height * 0.65f))
      moveBy(Offset(0f, -35f))
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("video_gesture_hud").assertIsDisplayed()

    val boostAfterTinyUp = VideoPlaybackEngine.state.value.audioBoostPercent
    assertTrue("Expected boost to continue from ~50% upward, got $boostAfterTinyUp", boostAfterTinyUp >= 50)

    root.performTouchInput { up() }
    composeRule.waitForIdle()
  }

  // Test 7: 30 ACTION_MOVE events within same step do not emit redundant boost updates or engine state emits
  @Test
  fun `7 - redundant ACTION_MOVE events do not repeat setAudioBoostPercent or VideoPlaybackEngine emitState`() {
    VideoPlaybackEngine.setAudioBoostPercent(0)
    val initialSnap = VideoPlaybackEngine.state.value
    // Calling setAudioBoostPercent with same value must be a no-op
    VideoPlaybackEngine.setAudioBoostPercent(0)
    assertTrue("Same boost percent must not replace StateFlow snapshot", VideoPlaybackEngine.state.value === initialSnap)

    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, maxVol, 0)
    val stateFlow = MutableStateFlow(
      VideoPlaybackSnapshot(
        currentVideo = sampleVideo,
        playing = false,
        durationMs = 120_000L,
        audioBoostPercent = 100,
      ),
    )
    var boostCalls = 0
    setPlayerContent(
      stateFlow = stateFlow,
      onSetAudioBoostPercent = { pct ->
        boostCalls++
        stateFlow.value = stateFlow.value.copy(audioBoostPercent = pct)
      },
    )

    val root = composeRule.onNodeWithTag("video_player_root")
    root.performTouchInput {
      down(Offset(width * 0.82f, height * 0.70f))
      // Move up past slop while already clamped at 200% (max boost = 100%)
      repeat(30) {
        moveBy(Offset(0f, -10f))
      }
      up()
    }
    composeRule.waitForIdle()

    assertEquals("Clamped at 200%, 30 upward moves should not repeatedly call onSetAudioBoostPercent", 0, boostCalls)
  }

  // Test 8: Brightness drag up and down smoothly while video is playing
  @Test
  fun `8 - brightness drag up and down updates window screenBrightness continuously while playing`() {
    val stateFlow = MutableStateFlow(
      VideoPlaybackSnapshot(
        currentVideo = sampleVideo,
        playing = true,
        positionMs = 1_000L,
        durationMs = 120_000L,
      ),
    )
    var activityRef: Activity? = null
    Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 102) // ~0.40
    setPlayerContent(
      stateFlow = stateFlow,
      onActivityReady = { activityRef = it },
    )
    val act = requireNotNull(activityRef)
    composeRule.runOnIdle {
      val lp = act.window.attributes
      lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
      act.window.attributes = lp
    }

    val root = composeRule.onNodeWithTag("video_player_root")
    root.performTouchInput {
      down(Offset(width * 0.20f, height * 0.75f))
      moveBy(Offset(0f, -height * 0.25f))
    }
    composeRule.runOnIdle {
      stateFlow.value = stateFlow.value.copy(positionMs = 1_250L)
    }
    composeRule.waitForIdle()
    val raised = act.window.attributes.screenBrightness
    assertTrue("Expected brightness raised above 0.45, got $raised", raised > 0.45f)
    composeRule.onNodeWithTag("video_gesture_hud").assertIsDisplayed()

    root.performTouchInput {
      moveBy(Offset(0f, height * 0.40f))
      up()
    }
    composeRule.waitForIdle()
    val lowered = act.window.attributes.screenBrightness
    assertTrue("Expected brightness lowered below $raised, got $lowered", lowered < raised && lowered >= MIN_PLAYER_BRIGHTNESS)
  }

  // Test 9: First brightness gesture when Window.screenBrightness == -1f uses Settings.System.SCREEN_BRIGHTNESS
  @Test
  fun `9 - initial brightness resolves from system brightness when window screenBrightness is -1f`() {
    Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 38) // ~0.149f
    val resolved = resolveInitialBrightnessFraction(
      context = context,
      windowBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE,
    )
    assertEquals(38f / 255f, resolved, 0.01f)

    // Explicit window override is used directly without falling back
    assertEquals(0.72f, resolveInitialBrightnessFraction(context, 0.72f), 0.001f)

    // Out-of-range fallback safety
    Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 999)
    assertEquals(
      DEFAULT_BRIGHTNESS_FALLBACK,
      resolveInitialBrightnessFraction(context, WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE),
      0.001f,
    )

    // End-to-end check: dragging slightly down from 15% must NOT jump up to 55%
    Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 38)
    val stateFlow = MutableStateFlow(
      VideoPlaybackSnapshot(currentVideo = sampleVideo, playing = false, durationMs = 120_000L),
    )
    var activityRef: Activity? = null
    setPlayerContent(stateFlow = stateFlow, onActivityReady = { activityRef = it })
    val act = requireNotNull(activityRef)
    composeRule.runOnIdle {
      val lp = act.window.attributes
      lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
      act.window.attributes = lp
    }
    composeRule.onNodeWithTag("video_player_root").performTouchInput {
      down(Offset(width * 0.20f, height * 0.50f))
      moveBy(Offset(0f, 30f))
      up()
    }
    composeRule.waitForIdle()
    val applied = act.window.attributes.screenBrightness
    assertTrue("Expected brightness near ~0.15 or lower (no jump to 0.55), got $applied", applied < 0.25f)
  }

  // Test 10: Slow drag after waiting >360ms never activates 2x boost and vertical drag simultaneously
  @Test
  fun `10 - holding over 360ms then moving vertically never activates 2x boost and volume drag simultaneously`() {
    var boostActive = false
    var bothActiveAtOnce = false
    var volumeDragCount = 0

    composeRule.setContent {
      SonvaTheme(themeMode = SonvaThemeMode.DARK, language = AppLanguage.EN) {
        Box(
          modifier = Modifier
            .size(width = 400.dp, height = 800.dp)
            .testTag("mutex_surface")
            .playitSurfaceGestures(
              isLocked = false,
              durationMs = 120_000L,
              onTap = {},
              onDoubleTapSide = {},
              onBeginTempBoost = { boostActive = true },
              onEndTempBoost = { boostActive = false },
              onPinchZoom = {},
              onBrightnessDelta = {
                if (boostActive) bothActiveAtOnce = true
              },
              onVolumeDelta = {
                volumeDragCount++
                if (boostActive) bothActiveAtOnce = true
              },
              onVerticalHudEnd = {},
              onHorizontalScrubStart = {},
              onHorizontalScrubDeltaMs = {},
              onHorizontalScrubCommit = {},
            ),
        )
      }
    }

    val surface = composeRule.onNodeWithTag("mutex_surface")
    surface.performTouchInput {
      down(Offset(width * 0.80f, height * 0.65f))
    }
    composeRule.mainClock.advanceTimeBy(450L)
    surface.performTouchInput {
      moveBy(Offset(0f, -80f))
    }
    composeRule.waitForIdle()
    assertFalse("2x temp boost and vertical drag must NEVER run simultaneously", bothActiveAtOnce)
    assertTrue("If boost started, vertical drag must stay blocked", !(boostActive && volumeDragCount > 0))
    surface.performTouchInput { up() }
    composeRule.waitForIdle()
    assertFalse("Boost must end after finger release", boostActive)
  }

  // Test 11: Starting a touch inside the seekbar does not trigger vertical volume/brightness HUD
  @Test
  fun `11 - touch starting inside visible seekbar does not trigger vertical gesture HUD`() {
    val stateFlow = MutableStateFlow(
      VideoPlaybackSnapshot(
        currentVideo = sampleVideo,
        playing = false,
        positionMs = 30_000L,
        durationMs = 120_000L,
      ),
    )
    setPlayerContent(stateFlow)

    // Drag vertically starting right on the visible seek slider
    composeRule.onNodeWithTag("video_seek_slider").performTouchInput {
      down(center)
      moveBy(Offset(0f, -140f))
      up()
    }
    composeRule.waitForIdle()
    composeRule.onAllNodesWithTag("video_gesture_hud").assertCountEquals(0)
  }

  // Test 12: Mirror enabled + vertical gestures keep left=brightness and right=volume
  @Test
  fun `12 - mirror enabled keeps left side brightness and right side volume gesture zones`() {
    val stateFlow = MutableStateFlow(
      VideoPlaybackSnapshot(
        currentVideo = sampleVideo,
        playing = false,
        durationMs = 120_000L,
      ),
    )
    var activityRef: Activity? = null
    Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
    setPlayerContent(stateFlow = stateFlow, onActivityReady = { activityRef = it })
    val act = requireNotNull(activityRef)

    // Toggle Mirror inside Pro Tools sheet
    composeRule.onNodeWithTag("video_more_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("video_mirror_toggle").performScrollTo().performClick()
    composeRule.waitForIdle()
    // Dismiss sheet using back press / root click area
    composeRule.runOnIdle {
      (act as? androidx.activity.ComponentActivity)?.onBackPressedDispatcher?.onBackPressed()
    }
    composeRule.waitForIdle()

    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, maxVol / 2, 0)
    val volBefore = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)

    // Right side drag still adjusts volume
    composeRule.onNodeWithTag("video_player_root").performTouchInput {
      down(Offset(width * 0.80f, height * 0.70f))
      moveBy(Offset(0f, -160f))
      up()
    }
    composeRule.waitForIdle()
    assertTrue("Right drag with mirror active must raise volume", audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) > volBefore)

    // Left side drag still adjusts brightness
    composeRule.onNodeWithTag("video_player_root").performTouchInput {
      down(Offset(width * 0.20f, height * 0.70f))
      moveBy(Offset(0f, -160f))
      up()
    }
    composeRule.waitForIdle()
    assertTrue("Left drag with mirror active must raise brightness above 0.5", act.window.attributes.screenBrightness > 0.5f)
  }

  // Test 13: volumeControlStream routes to STREAM_MUSIC while VideoPlayerScreen is composed
  @Test
  fun `13 - volumeControlStream is STREAM_MUSIC while player is active and computeSyncedVolumeFraction matches`() {
    assertEquals(1.5f, computeSyncedVolumeFraction(15, 15, 50), 0.001f)
    assertEquals(0.4f, computeSyncedVolumeFraction(6, 15, 0), 0.001f)
    assertEquals(2.0f, computeSyncedVolumeFraction(15, 15, 100), 0.001f)

    val stateFlow = MutableStateFlow(
      VideoPlaybackSnapshot(currentVideo = sampleVideo, playing = false, durationMs = 120_000L),
    )
    var activityRef: Activity? = null
    setPlayerContent(stateFlow = stateFlow, onActivityReady = { activityRef = it })
    assertEquals(AudioManager.STREAM_MUSIC, requireNotNull(activityRef).volumeControlStream)
  }
}

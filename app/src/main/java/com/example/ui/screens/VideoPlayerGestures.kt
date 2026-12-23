package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import com.example.data.model.SonvaThemeMode
import com.example.ui.components.formatDurationMs
import com.example.ui.i18n.SonvaStrings
import com.example.ui.theme.SonvaGlassTokens
import kotlin.math.abs
import kotlin.math.roundToInt

@UnstableApi
internal enum class VideoResizeOption(val resizeMode: Int) {
  FIT(AspectRatioFrameLayout.RESIZE_MODE_FIT),
  FILL(AspectRatioFrameLayout.RESIZE_MODE_FILL),
  ZOOM(AspectRatioFrameLayout.RESIZE_MODE_ZOOM);

  fun next(): VideoResizeOption = when (this) {
    FIT -> FILL
    FILL -> ZOOM
    ZOOM -> FIT
  }
}

internal data class VideoChromePalette(
  val panelFill: Color,
  val pillFill: Color,
  val border: Color,
  val textPrimary: Color,
  val textSecondary: Color,
  val menuFill: Color,
  val topScrim: Color,
  val bottomScrim: Color,
)

internal fun resolveVideoChromePalette(glass: SonvaGlassTokens, accent: Color): VideoChromePalette {
  return when (glass.themeMode) {
    SonvaThemeMode.LIGHT -> VideoChromePalette(
      panelFill = Color(0xFFF8FAFC).copy(alpha = 0.90f),
      pillFill = Color(0xFFFFFFFF).copy(alpha = 0.88f),
      border = Color(0xFF0F172A).copy(alpha = 0.14f),
      textPrimary = Color(0xFF0F172A),
      textSecondary = Color(0xFF475569),
      menuFill = Color(0xFFFDFEFF),
      topScrim = Color.Black.copy(alpha = 0.34f),
      bottomScrim = Color.Black.copy(alpha = 0.42f),
    )
    SonvaThemeMode.SYSTEM,
    SonvaThemeMode.DARK -> VideoChromePalette(
      panelFill = Color(0xFF0B0C10).copy(alpha = 0.88f),
      pillFill = Color(0xFF14151B).copy(alpha = 0.84f),
      border = Color.White.copy(alpha = 0.15f),
      textPrimary = Color(0xFFF6F8FC),
      textSecondary = Color(0xFFA9B4C7),
      menuFill = Color(0xFF111216),
      topScrim = Color.Black.copy(alpha = 0.52f),
      bottomScrim = Color.Black.copy(alpha = 0.62f),
    )
    SonvaThemeMode.COLORFUL -> VideoChromePalette(
      panelFill = Color(0xFF11192A).copy(alpha = 0.78f),
      pillFill = Color(0xFF182238).copy(alpha = 0.74f),
      border = accent.copy(alpha = 0.36f),
      textPrimary = Color.White,
      textSecondary = Color(0xFFD5E0F5),
      menuFill = Color(0xFF141D2F),
      topScrim = accent.copy(alpha = 0.22f),
      bottomScrim = Color(0xFF080D18).copy(alpha = 0.62f),
    )
  }
}

internal enum class VideoDoubleTapSide { LEFT, RIGHT }

internal enum class VideoVerticalHudKind { BRIGHTNESS, VOLUME }

private enum class PlayitDragAxis { NONE, HORIZONTAL_SEEK, VERTICAL_BRIGHTNESS, VERTICAL_VOLUME, PINCH_ZOOM }

@Composable
internal fun Modifier.playitSurfaceGestures(
  isLocked: Boolean,
  durationMs: Long,
  onTap: () -> Unit,
  onDoubleTapSide: (VideoDoubleTapSide?) -> Unit,
  onBeginTempBoost: () -> Unit,
  onEndTempBoost: () -> Unit,
  onPinchZoom: (Float) -> Unit,
  onVerticalGestureStart: (VideoVerticalHudKind) -> Unit = {},
  onBrightnessDelta: (Float) -> Unit,
  onVolumeDelta: (Float) -> Unit,
  onVerticalHudEnd: () -> Unit,
  onHorizontalScrubStart: () -> Unit,
  onHorizontalScrubDeltaMs: (Long) -> Unit,
  onHorizontalScrubCommit: () -> Unit,
  shouldIgnoreTouchStart: (Offset) -> Boolean = { false },
): Modifier {
  val latestDurationMs by rememberUpdatedState(durationMs)
  val latestOnTap by rememberUpdatedState(onTap)
  val latestOnDoubleTapSide by rememberUpdatedState(onDoubleTapSide)
  val latestOnBeginTempBoost by rememberUpdatedState(onBeginTempBoost)
  val latestOnEndTempBoost by rememberUpdatedState(onEndTempBoost)
  val latestOnPinchZoom by rememberUpdatedState(onPinchZoom)
  val latestOnVerticalGestureStart by rememberUpdatedState(onVerticalGestureStart)
  val latestOnBrightnessDelta by rememberUpdatedState(onBrightnessDelta)
  val latestOnVolumeDelta by rememberUpdatedState(onVolumeDelta)
  val latestOnVerticalHudEnd by rememberUpdatedState(onVerticalHudEnd)
  val latestOnHorizontalScrubStart by rememberUpdatedState(onHorizontalScrubStart)
  val latestOnHorizontalScrubDeltaMs by rememberUpdatedState(onHorizontalScrubDeltaMs)
  val latestOnHorizontalScrubCommit by rememberUpdatedState(onHorizontalScrubCommit)
  val latestShouldIgnoreTouchStart by rememberUpdatedState(shouldIgnoreTouchStart)

  return this
    .pointerInput(isLocked) {
      detectTapGestures(
        onTap = { latestOnTap() },
        onDoubleTap = { offset ->
          if (isLocked) return@detectTapGestures
          val frac = offset.x / size.width.toFloat().coerceAtLeast(1f)
          when {
            frac < 0.36f -> latestOnDoubleTapSide(VideoDoubleTapSide.LEFT)
            frac > 0.64f -> latestOnDoubleTapSide(VideoDoubleTapSide.RIGHT)
            else -> latestOnDoubleTapSide(null)
          }
        },
      )
    }
    .pointerInput(isLocked) {
      if (isLocked) return@pointerInput
      handleUnifiedSurfaceGestures(
        shouldIgnoreTouchStart = { latestShouldIgnoreTouchStart(it) },
        getDurationMs = { latestDurationMs },
        onBeginTempBoost = { latestOnBeginTempBoost() },
        onEndTempBoost = { latestOnEndTempBoost() },
        onPinchZoom = { latestOnPinchZoom(it) },
        onVerticalGestureStart = { latestOnVerticalGestureStart(it) },
        onBrightnessDelta = { latestOnBrightnessDelta(it) },
        onVolumeDelta = { latestOnVolumeDelta(it) },
        onVerticalHudEnd = { latestOnVerticalHudEnd() },
        onHorizontalScrubStart = { latestOnHorizontalScrubStart() },
        onHorizontalScrubDeltaMs = { latestOnHorizontalScrubDeltaMs(it) },
        onHorizontalScrubCommit = { latestOnHorizontalScrubCommit() },
      )
    }
}

private suspend fun PointerInputScope.handleUnifiedSurfaceGestures(
  shouldIgnoreTouchStart: (Offset) -> Boolean,
  getDurationMs: () -> Long,
  onBeginTempBoost: () -> Unit,
  onEndTempBoost: () -> Unit,
  onPinchZoom: (Float) -> Unit,
  onVerticalGestureStart: (VideoVerticalHudKind) -> Unit,
  onBrightnessDelta: (Float) -> Unit,
  onVolumeDelta: (Float) -> Unit,
  onVerticalHudEnd: () -> Unit,
  onHorizontalScrubStart: () -> Unit,
  onHorizontalScrubDeltaMs: (Long) -> Unit,
  onHorizontalScrubCommit: () -> Unit,
) {
  awaitEachGesture {
    val firstDown = awaitFirstDown(requireUnconsumed = false)
    val startPos = firstDown.position
    if (firstDown.isConsumed || shouldIgnoreTouchStart(startPos)) {
      return@awaitEachGesture
    }

    var axis = PlayitDragAxis.NONE
    var totalDx = 0f
    var totalDy = 0f
    val slop = viewConfiguration.touchSlop
    val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis.coerceAtLeast(360L)
    val startUptimeMs = firstDown.uptimeMillis
    var lastSeenUptimeMs = startUptimeMs
    var longPressCanceled = false
    var boostStarted = false
    var consumedByChild = false
    var scrubWindowMs = getDurationMs().coerceIn(30_000L, 120_000L)

    try {
      while (true) {
        val event = if (!boostStarted && axis == PlayitDragAxis.NONE && !longPressCanceled && !consumedByChild) {
          val remaining = (longPressTimeoutMs - (lastSeenUptimeMs - startUptimeMs)).coerceAtLeast(0L)
          if (remaining <= 0L) {
            null
          } else {
            withTimeoutOrNull(remaining) { awaitPointerEvent() }
          }
        } else {
          awaitPointerEvent()
        }

        if (event == null) {
          if (!consumedByChild && axis == PlayitDragAxis.NONE && !longPressCanceled) {
            boostStarted = true
            onBeginTempBoost()
          }
          continue
        }

        event.changes.firstOrNull { it.id == firstDown.id }?.let { primary ->
          if (primary.uptimeMillis > lastSeenUptimeMs) {
            lastSeenUptimeMs = primary.uptimeMillis
          }
        } ?: event.changes.firstOrNull()?.let { anyChange ->
          if (anyChange.uptimeMillis > lastSeenUptimeMs) {
            lastSeenUptimeMs = anyChange.uptimeMillis
          }
        }

        val pressed = event.changes.filter { it.pressed }
        if (pressed.isEmpty() || event.changes.all { it.changedToUpIgnoreConsumed() || !it.pressed }) {
          break
        }

        if (boostStarted) {
          event.changes.forEach { if (it.positionChanged()) it.consume() }
          continue
        }

        if (consumedByChild) {
          continue
        }

        if (pressed.size >= 2) {
          if (pressed.any { it.isConsumed } && axis == PlayitDragAxis.NONE) {
            consumedByChild = true
            longPressCanceled = true
            continue
          }
          longPressCanceled = true
          if (axis == PlayitDragAxis.HORIZONTAL_SEEK) onHorizontalScrubCommit()
          if (axis == PlayitDragAxis.VERTICAL_BRIGHTNESS || axis == PlayitDragAxis.VERTICAL_VOLUME) {
            onVerticalHudEnd()
          }
          axis = PlayitDragAxis.PINCH_ZOOM
          val zoomChange = event.calculateZoom()
          if (abs(zoomChange - 1f) > 0.002f) {
            onPinchZoom(zoomChange)
          }
          pressed.forEach { it.consume() }
          continue
        }

        if (axis == PlayitDragAxis.PINCH_ZOOM) {
          pressed.forEach { it.consume() }
          continue
        }

        val change = pressed.firstOrNull { it.id == firstDown.id } ?: pressed.first()
        if (axis == PlayitDragAxis.NONE && change.isConsumed) {
          consumedByChild = true
          longPressCanceled = true
          continue
        }

        val delta = change.position - change.previousPosition
        totalDx += delta.x
        totalDy += delta.y

        var stepDx = delta.x
        var stepDy = delta.y

        if (axis == PlayitDragAxis.NONE) {
          val absDx = abs(totalDx)
          val absDy = abs(totalDy)
          if (absDx > slop || absDy > slop) {
            longPressCanceled = true
            if (absDx > absDy * 1.15f) {
              axis = PlayitDragAxis.HORIZONTAL_SEEK
              scrubWindowMs = getDurationMs().coerceIn(30_000L, 120_000L)
              stepDx = totalDx
              onHorizontalScrubStart()
            } else {
              axis = if (startPos.x < size.width * 0.5f) {
                PlayitDragAxis.VERTICAL_BRIGHTNESS
              } else {
                PlayitDragAxis.VERTICAL_VOLUME
              }
              stepDy = totalDy
              onVerticalGestureStart(
                if (axis == PlayitDragAxis.VERTICAL_BRIGHTNESS) {
                  VideoVerticalHudKind.BRIGHTNESS
                } else {
                  VideoVerticalHudKind.VOLUME
                },
              )
            }
          }
        }

        when (axis) {
          PlayitDragAxis.HORIZONTAL_SEEK -> {
            change.consume()
            val widthPx = size.width.toFloat().coerceAtLeast(300f)
            val deltaMs = ((stepDx / widthPx) * scrubWindowMs).toLong()
            if (deltaMs != 0L) onHorizontalScrubDeltaMs(deltaMs)
          }
          PlayitDragAxis.VERTICAL_BRIGHTNESS -> {
            change.consume()
            val hPx = size.height.toFloat().coerceAtLeast(240f)
            onBrightnessDelta(-stepDy / hPx * 1.35f)
          }
          PlayitDragAxis.VERTICAL_VOLUME -> {
            change.consume()
            val hPx = size.height.toFloat().coerceAtLeast(240f)
            onVolumeDelta(-stepDy / hPx * 1.65f)
          }
          else -> Unit
        }
      }
    } finally {
      if (boostStarted) {
        onEndTempBoost()
      }
      when (axis) {
        PlayitDragAxis.HORIZONTAL_SEEK -> onHorizontalScrubCommit()
        PlayitDragAxis.VERTICAL_BRIGHTNESS, PlayitDragAxis.VERTICAL_VOLUME -> onVerticalHudEnd()
        else -> Unit
      }
    }
  }
}

@Composable
internal fun PlayitVerticalMeterHud(
  kind: VideoVerticalHudKind?,
  fraction: Float, // brightness 0..1, volume 0..2
  strings: SonvaStrings,
  chrome: VideoChromePalette,
  accent: Color,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = kind != null,
    enter = fadeIn(),
    exit = fadeOut(),
    modifier = modifier,
  ) {
    val activeKind = kind ?: VideoVerticalHudKind.BRIGHTNESS
    val isBrightness = activeKind == VideoVerticalHudKind.BRIGHTNESS
    val maxFrac = if (isBrightness) 1f else 2f
    val clampedFrac = fraction.coerceIn(0f, maxFrac)
    val pct = (clampedFrac * 100f).roundToInt().coerceIn(0, if (isBrightness) 100 else 200)
    val barFillFrac = (clampedFrac / maxFrac).coerceIn(0f, 1f)
    val icon = when {
      isBrightness -> Icons.Rounded.BrightnessHigh
      pct == 0 -> Icons.AutoMirrored.Rounded.VolumeOff
      else -> Icons.AutoMirrored.Rounded.VolumeUp
    }
    val barColor = if (!isBrightness && pct > 100) Color(0xFFFFA726) else accent

    Surface(
      shape = RoundedCornerShape(22.dp),
      color = chrome.panelFill,
      border = BorderStroke(1.dp, chrome.border),
      modifier = Modifier.testTag("video_gesture_hud"),
    ) {
      Column(
        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = barColor,
          modifier = Modifier.size(22.dp),
        )
        Box(
          modifier = Modifier
            .width(8.dp)
            .height(92.dp)
            .clip(RoundedCornerShape(50))
            .background(chrome.textSecondary.copy(alpha = 0.24f)),
          contentAlignment = Alignment.BottomCenter,
        ) {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .fillMaxHeight(barFillFrac)
              .clip(RoundedCornerShape(50))
              .background(barColor),
          )
        }
        Text(
          text = "$pct%",
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.Bold,
          color = chrome.textPrimary,
        )
        Text(
          text = if (isBrightness) strings.videoBrightnessLabel else strings.videoVolumeLabel,
          style = MaterialTheme.typography.labelSmall,
          color = chrome.textSecondary,
        )
      }
    }
  }
}

@Composable
internal fun PlayitHorizontalSeekHud(
  visible: Boolean,
  previewPositionMs: Long,
  durationMs: Long,
  deltaMs: Long,
  chrome: VideoChromePalette,
  accent: Color,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = visible,
    enter = fadeIn(),
    exit = fadeOut(),
    modifier = modifier,
  ) {
    val safeDur = durationMs.coerceAtLeast(1L)
    val progress = (previewPositionMs.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f)
    val deltaSec = deltaMs / 1000L
    val deltaText = if (deltaSec >= 0) "+${deltaSec}s" else "${deltaSec}s"

    Surface(
      shape = RoundedCornerShape(20.dp),
      color = chrome.panelFill,
      border = BorderStroke(1.dp, chrome.border),
      modifier = Modifier
        .padding(horizontal = 24.dp)
        .testTag("video_horizontal_seek_hud"),
    ) {
      Column(
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            imageVector = if (deltaMs >= 0L) Icons.Rounded.FastForward else Icons.Rounded.FastRewind,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(22.dp),
          )
          Text(
            text = "${formatDurationMs(previewPositionMs)} / ${formatDurationMs(durationMs)}",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = chrome.textPrimary,
          )
          Text(
            text = deltaText,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = accent,
          )
        }
        LinearProgressIndicator(
          progress = { progress },
          color = accent,
          trackColor = chrome.textSecondary.copy(alpha = 0.25f),
          modifier = Modifier
            .width(180.dp)
            .height(4.dp)
            .clip(RoundedCornerShape(50)),
        )
      }
    }
  }
}

@Composable
internal fun PlayitDoubleTapFeedbackLayer(
  side: VideoDoubleTapSide?,
  chrome: VideoChromePalette,
  accent: Color,
  modifier: Modifier = Modifier,
) {
  Box(modifier = modifier.fillMaxSize()) {
    AnimatedVisibility(
      visible = side == VideoDoubleTapSide.LEFT,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier
        .align(Alignment.CenterStart)
        .padding(start = 32.dp),
    ) {
      Surface(
        shape = CircleShape,
        color = chrome.panelFill,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
      ) {
        Column(
          modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Icon(Icons.Rounded.Replay10, contentDescription = null, tint = accent, modifier = Modifier.size(28.dp))
          Text("-10s", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = chrome.textPrimary)
        }
      }
    }
    AnimatedVisibility(
      visible = side == VideoDoubleTapSide.RIGHT,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier
        .align(Alignment.CenterEnd)
        .padding(end = 32.dp),
    ) {
      Surface(
        shape = CircleShape,
        color = chrome.panelFill,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
      ) {
        Column(
          modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Icon(Icons.Rounded.Forward10, contentDescription = null, tint = accent, modifier = Modifier.size(28.dp))
          Text("+10s", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = chrome.textPrimary)
        }
      }
    }
  }
}

@Composable
internal fun PlayitZoomResetChip(
  zoomScale: Float,
  strings: SonvaStrings,
  chrome: VideoChromePalette,
  accent: Color,
  onReset: () -> Unit,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = zoomScale > 1.05f,
    enter = fadeIn(),
    exit = fadeOut(),
    modifier = modifier
      .safeDrawingPadding()
      .padding(top = 74.dp),
  ) {
    Surface(
      shape = RoundedCornerShape(50),
      color = chrome.panelFill,
      border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
      onClick = onReset,
      modifier = Modifier.testTag("video_zoom_reset_button"),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(Icons.Rounded.Refresh, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
        Text(
          text = "${((zoomScale * 10f).roundToInt() / 10f)}x • ${strings.videoResetZoom}",
          style = MaterialTheme.typography.labelMedium,
          color = chrome.textPrimary,
          fontWeight = FontWeight.SemiBold,
        )
      }
    }
  }
}

@Composable
internal fun PlayitTempBoostPill(
  visible: Boolean,
  label: String,
  chrome: VideoChromePalette,
  accent: Color,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = visible,
    enter = fadeIn(),
    exit = fadeOut(),
    modifier = modifier
      .safeDrawingPadding()
      .padding(top = 20.dp),
  ) {
    Surface(
      shape = RoundedCornerShape(50),
      color = chrome.panelFill,
      border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
      modifier = Modifier.testTag("video_temp_boost_badge"),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          text = label,
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.Bold,
          color = accent,
        )
        Icon(Icons.Rounded.FastForward, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
      }
    }
  }
}

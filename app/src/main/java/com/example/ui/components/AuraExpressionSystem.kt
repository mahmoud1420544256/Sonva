package com.example.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.example.data.aura.AuraHubItem
import com.example.data.aura.AuraHubItemKind
import com.example.data.aura.AuraSuggestionKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Structured expression vocabulary for the existing Aura floating orb character.
 *
 * Every expression preserves Aura's approved visual identity (`aura_orb_base`: white floating
 * sphere, black visor screen, glowing eyes, blue-purple-cyan rim glow) with zero limbs,
 * mouth, nose, or human facial features.
 */
enum class AuraExpression {
  /** الاستعداد — Calm floating and gentle eye movement. */
  IDLE,

  /** الانتباه — Focused eyes directed toward the user with a slight lean-in tilt. */
  ATTENTIVE,

  /** الفرح — Bright smiling arc eyes with heightened rim glow. */
  JOY,

  /** الحماس — Livelier upbeat floating motion and soft rapid light pulses. */
  EXCITED,

  /** الفضول — Subtle head tilt with exploratory eye drift and asymmetric gaze. */
  CURIOUS,

  /** الأسف — Dimmed rim lighting and gentle softened/drooped eyes. */
  APOLOGETIC,

  /** المفاجأة — Quick eye widening followed by a gradual settle back to normal. */
  SURPRISED,
}

/**
 * Eye rendering style selected cleanly per [AuraExpression] without any mouth/nose features.
 */
enum class AuraEyeStyle {
  OVAL,
  BRIGHT_OVAL,
  HAPPY_ARC,
  CURIOUS_ASYMMETRIC,
  SOFT_DROOP,
}

/**
 * Tuned motion, lighting, and eye parameters for a single [AuraExpression].
 * Durations are restrained so Aura feels calm, responsive, and never visually distracting.
 */
@Immutable
data class AuraExpressionSpec(
  val eyeStyle: AuraEyeStyle,
  val floatAmplitudeDp: Float,
  val floatDurationMs: Int,
  val breathMin: Float,
  val breathMax: Float,
  val breathDurationMs: Int,
  val baseTiltDeg: Float,
  val swayAmplitudeDeg: Float,
  val swayDurationMs: Int,
  val rimAlphaMin: Float,
  val rimAlphaMax: Float,
  val rimPulseDurationMs: Int,
  val rimSweepDurationMs: Int,
  val eyeScaleX: Float,
  val eyeScaleY: Float,
  val baseGazeX: Float,
  val baseGazeY: Float,
  val gazeDriftX: Float,
  val gazeDriftY: Float,
  val gazeIntervalMinMs: Long,
  val gazeIntervalRangeMs: Long,
  val blinkEnabled: Boolean,
  val glowColorHex: Long,
  val rimAccentHex: Long,
  val transitionDurationMs: Int,
)

fun AuraExpression.toSpec(): AuraExpressionSpec = when (this) {
  AuraExpression.IDLE -> AuraExpressionSpec(
    eyeStyle = AuraEyeStyle.OVAL,
    floatAmplitudeDp = 2.0f,
    floatDurationMs = 2800,
    breathMin = 0.985f,
    breathMax = 1.015f,
    breathDurationMs = 3200,
    baseTiltDeg = 0f,
    swayAmplitudeDeg = 1.5f,
    swayDurationMs = 4000,
    rimAlphaMin = 0.20f,
    rimAlphaMax = 0.38f,
    rimPulseDurationMs = 2900,
    rimSweepDurationMs = 6800,
    eyeScaleX = 1.00f,
    eyeScaleY = 1.00f,
    baseGazeX = 0f,
    baseGazeY = 0f,
    gazeDriftX = 0.018f,
    gazeDriftY = 0.011f,
    gazeIntervalMinMs = 2600L,
    gazeIntervalRangeMs = 2200L,
    blinkEnabled = true,
    glowColorHex = 0xFF3DA6FF,
    rimAccentHex = 0xFF9DF6FF,
    transitionDurationMs = 280,
  )

  AuraExpression.ATTENTIVE -> AuraExpressionSpec(
    eyeStyle = AuraEyeStyle.OVAL,
    floatAmplitudeDp = 1.1f,
    floatDurationMs = 2200,
    breathMin = 1.000f,
    breathMax = 1.022f,
    breathDurationMs = 2500,
    baseTiltDeg = -4.5f,
    swayAmplitudeDeg = 0.8f,
    swayDurationMs = 3200,
    rimAlphaMin = 0.38f,
    rimAlphaMax = 0.56f,
    rimPulseDurationMs = 2000,
    rimSweepDurationMs = 4800,
    eyeScaleX = 1.06f,
    eyeScaleY = 1.09f,
    baseGazeX = 0.010f,
    baseGazeY = -0.010f,
    gazeDriftX = 0.006f,
    gazeDriftY = 0.005f,
    gazeIntervalMinMs = 3600L,
    gazeIntervalRangeMs = 1600L,
    blinkEnabled = true,
    glowColorHex = 0xFF5CE1FF,
    rimAccentHex = 0xFFB8F8FF,
    transitionDurationMs = 220,
  )

  AuraExpression.JOY -> AuraExpressionSpec(
    eyeStyle = AuraEyeStyle.HAPPY_ARC,
    floatAmplitudeDp = 2.6f,
    floatDurationMs = 1750,
    breathMin = 1.000f,
    breathMax = 1.038f,
    breathDurationMs = 1850,
    baseTiltDeg = 0f,
    swayAmplitudeDeg = 3.0f,
    swayDurationMs = 2100,
    rimAlphaMin = 0.56f,
    rimAlphaMax = 0.84f,
    rimPulseDurationMs = 1350,
    rimSweepDurationMs = 3400,
    eyeScaleX = 1.10f,
    eyeScaleY = 1.08f,
    baseGazeX = 0f,
    baseGazeY = -0.014f,
    gazeDriftX = 0.004f,
    gazeDriftY = 0.003f,
    gazeIntervalMinMs = 3200L,
    gazeIntervalRangeMs = 1200L,
    blinkEnabled = false,
    glowColorHex = 0xFF7AF2FF,
    rimAccentHex = 0xFFFFB2FF,
    transitionDurationMs = 210,
  )

  AuraExpression.EXCITED -> AuraExpressionSpec(
    eyeStyle = AuraEyeStyle.BRIGHT_OVAL,
    floatAmplitudeDp = 3.4f,
    floatDurationMs = 950,
    breathMin = 0.992f,
    breathMax = 1.058f,
    breathDurationMs = 980,
    baseTiltDeg = 0f,
    swayAmplitudeDeg = 4.8f,
    swayDurationMs = 1150,
    rimAlphaMin = 0.50f,
    rimAlphaMax = 0.92f,
    rimPulseDurationMs = 760,
    rimSweepDurationMs = 2400,
    eyeScaleX = 1.15f,
    eyeScaleY = 1.18f,
    baseGazeX = 0f,
    baseGazeY = -0.010f,
    gazeDriftX = 0.010f,
    gazeDriftY = 0.008f,
    gazeIntervalMinMs = 1800L,
    gazeIntervalRangeMs = 1200L,
    blinkEnabled = true,
    glowColorHex = 0xFF8CF8FF,
    rimAccentHex = 0xFFFFB8FF,
    transitionDurationMs = 180,
  )

  AuraExpression.CURIOUS -> AuraExpressionSpec(
    eyeStyle = AuraEyeStyle.CURIOUS_ASYMMETRIC,
    floatAmplitudeDp = 1.6f,
    floatDurationMs = 2400,
    breathMin = 0.990f,
    breathMax = 1.020f,
    breathDurationMs = 2700,
    baseTiltDeg = 8.5f,
    swayAmplitudeDeg = 1.6f,
    swayDurationMs = 2900,
    rimAlphaMin = 0.34f,
    rimAlphaMax = 0.58f,
    rimPulseDurationMs = 2100,
    rimSweepDurationMs = 4400,
    eyeScaleX = 1.04f,
    eyeScaleY = 1.04f,
    baseGazeX = 0.016f,
    baseGazeY = -0.006f,
    gazeDriftX = 0.026f,
    gazeDriftY = 0.016f,
    gazeIntervalMinMs = 1500L,
    gazeIntervalRangeMs = 1300L,
    blinkEnabled = true,
    glowColorHex = 0xFF56D4FF,
    rimAccentHex = 0xFFC59BFF,
    transitionDurationMs = 250,
  )

  AuraExpression.APOLOGETIC -> AuraExpressionSpec(
    eyeStyle = AuraEyeStyle.SOFT_DROOP,
    floatAmplitudeDp = 0.9f,
    floatDurationMs = 3800,
    breathMin = 0.972f,
    breathMax = 0.992f,
    breathDurationMs = 3900,
    baseTiltDeg = -6.0f,
    swayAmplitudeDeg = 0.6f,
    swayDurationMs = 4600,
    rimAlphaMin = 0.08f,
    rimAlphaMax = 0.20f,
    rimPulseDurationMs = 3600,
    rimSweepDurationMs = 9000,
    eyeScaleX = 0.96f,
    eyeScaleY = 0.80f,
    baseGazeX = 0f,
    baseGazeY = 0.022f,
    gazeDriftX = 0.004f,
    gazeDriftY = 0.004f,
    gazeIntervalMinMs = 4000L,
    gazeIntervalRangeMs = 1800L,
    blinkEnabled = true,
    glowColorHex = 0xFF4A78B8,
    rimAccentHex = 0xFF7FA3D6,
    transitionDurationMs = 340,
  )

  AuraExpression.SURPRISED -> AuraExpressionSpec(
    eyeStyle = AuraEyeStyle.BRIGHT_OVAL,
    floatAmplitudeDp = 1.4f,
    floatDurationMs = 1800,
    breathMin = 1.015f,
    breathMax = 1.032f,
    breathDurationMs = 1800,
    baseTiltDeg = 0f,
    swayAmplitudeDeg = 0.9f,
    swayDurationMs = 2200,
    rimAlphaMin = 0.62f,
    rimAlphaMax = 0.92f,
    rimPulseDurationMs = 900,
    rimSweepDurationMs = 3000,
    eyeScaleX = 1.28f,
    eyeScaleY = 1.36f,
    baseGazeX = 0f,
    baseGazeY = -0.016f,
    gazeDriftX = 0.002f,
    gazeDriftY = 0.002f,
    gazeIntervalMinMs = 3800L,
    gazeIntervalRangeMs = 1000L,
    blinkEnabled = false,
    glowColorHex = 0xFF9DF8FF,
    rimAccentHex = 0xFFFFFFFF,
    transitionDurationMs = 110,
  )
}

/**
 * Typed bridge mapping real SONVA application events to Aura expressions.
 *
 * Only real application events should be dispatched here; no speculative or demo-only events
 * are auto-triggered during idle operation.
 */
sealed interface AuraAppEvent {
  data class NewAudioArrived(val count: Int) : AuraAppEvent
  data class NewAudioReminder(val count: Int) : AuraAppEvent
  data class AudioSuggestionAvailable(val kind: AuraSuggestionKind) : AuraAppEvent
  data object VideoPickAvailable : AuraAppEvent
  data object DropdownOpened : AuraAppEvent
  data object SuggestionAccepted : AuraAppEvent
  data object SuggestionDismissed : AuraAppEvent

  /** Reserved for a genuine unexpected SONVA runtime notice (never fired automatically). */
  data object UnexpectedNotice : AuraAppEvent

  data object Cleared : AuraAppEvent
}

/**
 * Maps an [AuraAppEvent] to its corresponding [AuraExpression] and optional one-shot duration.
 */
fun AuraAppEvent.toExpression(): AuraExpression = when (this) {
  is AuraAppEvent.NewAudioArrived -> AuraExpression.EXCITED
  is AuraAppEvent.NewAudioReminder -> AuraExpression.CURIOUS
  is AuraAppEvent.AudioSuggestionAvailable -> kind.toAuraExpression()
  AuraAppEvent.VideoPickAvailable -> AuraExpression.CURIOUS
  AuraAppEvent.DropdownOpened -> AuraExpression.ATTENTIVE
  AuraAppEvent.SuggestionAccepted -> AuraExpression.JOY
  AuraAppEvent.SuggestionDismissed -> AuraExpression.APOLOGETIC
  AuraAppEvent.UnexpectedNotice -> AuraExpression.SURPRISED
  AuraAppEvent.Cleared -> AuraExpression.IDLE
}

private fun AuraAppEvent.defaultOneShotDurationMs(): Long = when (this) {
  AuraAppEvent.SuggestionAccepted -> 1_100L
  AuraAppEvent.SuggestionDismissed -> 950L
  AuraAppEvent.UnexpectedNotice -> 1_050L
  is AuraAppEvent.NewAudioArrived -> 1_300L
  is AuraAppEvent.NewAudioReminder -> 1_400L
  is AuraAppEvent.AudioSuggestionAvailable -> 1_300L
  AuraAppEvent.VideoPickAvailable -> 1_300L
  AuraAppEvent.DropdownOpened -> 1_200L
  AuraAppEvent.Cleared -> 0L
}

private fun AuraSuggestionKind.toAuraExpression(): AuraExpression = when (this) {
  AuraSuggestionKind.CONTROLLED_DISCOVERY,
  AuraSuggestionKind.EMERGING_TASTE_MIX,
  -> AuraExpression.CURIOUS
  AuraSuggestionKind.SOUND_PROFILE_MATCH -> AuraExpression.ATTENTIVE
  AuraSuggestionKind.CONTEXTUAL_TIME_MIX,
  AuraSuggestionKind.ARTIST_FOCUS,
  -> AuraExpression.JOY
}

/**
 * Resolves the highest-priority expression from real validated [AuraHubItem] entries.
 * Returns [AuraExpression.IDLE] when there are no active suggestions or arrivals.
 */
fun resolveAuraExpressionForHubItems(items: List<AuraHubItem>): AuraExpression {
  if (items.isEmpty()) return AuraExpression.IDLE

  if (items.any { it.kind == AuraHubItemKind.NEW_AUDIO_ARRIVAL }) {
    return AuraExpression.EXCITED
  }
  val audioSug = items.firstOrNull { it.kind == AuraHubItemKind.AUDIO_SUGGESTION }?.suggestion
  if (audioSug != null) {
    return audioSug.kind.toAuraExpression()
  }
  if (items.any { it.kind == AuraHubItemKind.NEW_AUDIO_REMINDER }) {
    return AuraExpression.CURIOUS
  }
  if (items.any { it.kind == AuraHubItemKind.VIDEO_PICK }) {
    return AuraExpression.CURIOUS
  }
  return AuraExpression.ATTENTIVE
}

/**
 * Single authoritative state machine for Aura's presence and expression.
 *
 * Guarantees:
 * - No two expressions or transient timers can conflict: each new event cancels the prior timer.
 * - When idle (no hub items, no open dropdown, no active transient reaction), [isPresent] is
 *   strictly `false` so Aura unmounts cleanly and consumes zero animation resources.
 * - When a transient reaction finishes with no remaining context, Aura hides smoothly again.
 */
@Stable
class AuraExpressionController(
  private val scope: CoroutineScope,
) {
  private var transientJob: Job? = null
  private var contextHasItems: Boolean = false
  private var contextDropdownOpen: Boolean = false
  private var contextExpression: AuraExpression = AuraExpression.IDLE
  private var transientExpression: AuraExpression? = null

  var currentExpression: AuraExpression by mutableStateOf(AuraExpression.IDLE)
    private set

  var isPresent: Boolean by mutableStateOf(false)
    private set

  var transitionToken: Int by mutableIntStateOf(0)
    private set

  /**
   * Synchronizes Aura's resting presence and expression with live Home/Hub context without
   * interrupting an active one-shot reaction such as [AuraAppEvent.SuggestionAccepted].
   */
  fun syncContext(
    hubItems: List<AuraHubItem>,
    dropdownExpanded: Boolean,
  ) {
    contextHasItems = hubItems.isNotEmpty()
    contextDropdownOpen = dropdownExpanded
    contextExpression = when {
      contextHasItems -> resolveAuraExpressionForHubItems(hubItems)
      dropdownExpanded -> AuraExpression.ATTENTIVE
      else -> AuraExpression.IDLE
    }
    if (transientExpression == null) {
      applyResolvedState()
    }
  }

  /**
   * Dispatches a single real [AuraAppEvent]. Cancels any prior in-flight reaction so two
   * expressions never compete.
   */
  fun trigger(
    event: AuraAppEvent,
    durationMsOverride: Long? = null,
  ) {
    transientJob?.cancel()
    transientJob = null

    if (event == AuraAppEvent.Cleared) {
      transientExpression = null
      applyResolvedState()
      return
    }

    val target = event.toExpression()
    val holdMs = durationMsOverride ?: event.defaultOneShotDurationMs()

    transientExpression = target
    currentExpression = target
    isPresent = true
    transitionToken++

    if (holdMs > 0L) {
      transientJob = scope.launch {
        delay(holdMs)
        transientExpression = null
        applyResolvedState()
      }
    }
  }

  /**
   * Cancels any active transient expression immediately and settles back to the live context
   * (or completely hidden when idle).
   */
  fun clearTransient() {
    transientJob?.cancel()
    transientJob = null
    transientExpression = null
    applyResolvedState()
  }

  private fun applyResolvedState() {
    val shouldBePresent = contextHasItems || contextDropdownOpen
    val target = if (shouldBePresent) contextExpression else AuraExpression.IDLE
    if (isPresent != shouldBePresent) {
      isPresent = shouldBePresent
    }
    if (currentExpression != target) {
      currentExpression = target
      transitionToken++
    }
  }
}

@Composable
fun rememberAuraExpressionController(): AuraExpressionController {
  val scope = rememberCoroutineScope()
  return remember(scope) { AuraExpressionController(scope) }
}

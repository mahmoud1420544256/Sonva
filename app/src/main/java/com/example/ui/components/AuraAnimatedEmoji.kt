package com.example.ui.components

import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.example.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * Native Jetpack Compose animated emoji built directly from the approved Aura orb reference
 * artwork (`R.drawable.aura_orb_base`, preserving the glossy white sphere, purple-blue-cyan
 * neon bezel, and visor glass reflection with zero limbs, mouth, or nose).
 *
 * Supports all 7 structured expressions via [AuraExpression] with smooth transitions,
 * single-owner motion control (no competing animations), and automatic pause/stop when
 * unmounted, lifecycle-stopped, or system animator duration scale is 0.
 */
@Composable
fun AuraAnimatedEmoji(
  modifier: Modifier = Modifier,
  size: Dp = 44.dp,
  expression: AuraExpression = AuraExpression.IDLE,
  hasSuggestions: Boolean = false,
  isHappy: Boolean = false,
  interactionTrigger: Int = 0,
  animationsEnabled: Boolean = true,
  contentDescription: String? = null,
) {
  val effectiveExpression = when {
    expression != AuraExpression.IDLE -> expression
    isHappy -> AuraExpression.JOY
    hasSuggestions -> AuraExpression.ATTENTIVE
    else -> AuraExpression.IDLE
  }
  val spec = remember(effectiveExpression) { effectiveExpression.toSpec() }

  // Respect Android lifecycle & system animator scale to save battery/CPU when idle or stopped.
  val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
  val context = LocalContext.current
  val systemAnimationsEnabled = remember(context) {
    runCatching {
      Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
      ) > 0f
    }.getOrDefault(true)
  }
  val shouldAnimate = animationsEnabled &&
    lifecycleState.isAtLeast(Lifecycle.State.STARTED) &&
    systemAnimationsEnabled

  // Smoothly interpolate expression parameters so transitions never jump or conflict.
  val animSpec = tween<Float>(durationMillis = spec.transitionDurationMs, easing = FastOutSlowInEasing)
  val floatAmpDp by animateFloatAsState(spec.floatAmplitudeDp, animSpec, label = "aura_float_amp")
  val breathMin by animateFloatAsState(spec.breathMin, animSpec, label = "aura_breath_min")
  val breathMax by animateFloatAsState(spec.breathMax, animSpec, label = "aura_breath_max")
  val baseTiltDeg by animateFloatAsState(spec.baseTiltDeg, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow), label = "aura_base_tilt")
  val swayAmpDeg by animateFloatAsState(spec.swayAmplitudeDeg, animSpec, label = "aura_sway_amp")
  val rimMin by animateFloatAsState(spec.rimAlphaMin, animSpec, label = "aura_rim_min")
  val rimMax by animateFloatAsState(spec.rimAlphaMax, animSpec, label = "aura_rim_max")
  val eyeScaleX by animateFloatAsState(spec.eyeScaleX, spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMedium), label = "aura_eye_sx")
  val eyeScaleY by animateFloatAsState(spec.eyeScaleY, spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMedium), label = "aura_eye_sy")
  val baseGazeX by animateFloatAsState(spec.baseGazeX, animSpec, label = "aura_base_gx")
  val baseGazeY by animateFloatAsState(spec.baseGazeY, animSpec, label = "aura_base_gy")
  val glowColor by animateColorAsState(Color(spec.glowColorHex), tween(spec.transitionDurationMs), label = "aura_glow_color")
  val rimAccentColor by animateColorAsState(Color(spec.rimAccentHex), tween(spec.transitionDurationMs), label = "aura_rim_accent")

  // Expression-specific blend weights for clean eye shape morphing.
  val happyWeight by animateFloatAsState(
    targetValue = if (spec.eyeStyle == AuraEyeStyle.HAPPY_ARC) 1f else 0f,
    animationSpec = tween(220, easing = FastOutSlowInEasing),
    label = "aura_happy_weight",
  )
  val droopWeight by animateFloatAsState(
    targetValue = if (spec.eyeStyle == AuraEyeStyle.SOFT_DROOP) 1f else 0f,
    animationSpec = tween(260, easing = FastOutSlowInEasing),
    label = "aura_droop_weight",
  )
  val curiousWeight by animateFloatAsState(
    targetValue = if (spec.eyeStyle == AuraEyeStyle.CURIOUS_ASYMMETRIC) 1f else 0f,
    animationSpec = tween(240, easing = FastOutSlowInEasing),
    label = "aura_curious_weight",
  )
  val brightWeight by animateFloatAsState(
    targetValue = if (spec.eyeStyle == AuraEyeStyle.BRIGHT_OVAL) 1f else 0f,
    animationSpec = tween(180, easing = FastOutSlowInEasing),
    label = "aura_bright_weight",
  )

  // Only allocate & run InfiniteTransition when animation is actively permitted.
  var floatWave = 0f
  var breathFraction = 0.5f
  var swayWave = 0f
  var rimPulseFraction = 0.5f
  var rimSweepAngle = 0f

  if (shouldAnimate) {
    val infiniteTransition = rememberInfiniteTransition(label = "aura_emoji_motion")
    val fw by infiniteTransition.animateFloat(
      initialValue = -1f,
      targetValue = 1f,
      animationSpec = infiniteRepeatable(
        animation = tween(durationMillis = spec.floatDurationMs, easing = FastOutSlowInEasing),
        repeatMode = RepeatMode.Reverse,
      ),
      label = "aura_float_wave",
    )
    val bf by infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = 1f,
      animationSpec = infiniteRepeatable(
        animation = tween(durationMillis = spec.breathDurationMs, easing = FastOutSlowInEasing),
        repeatMode = RepeatMode.Reverse,
      ),
      label = "aura_breath_frac",
    )
    val sw by infiniteTransition.animateFloat(
      initialValue = -1f,
      targetValue = 1f,
      animationSpec = infiniteRepeatable(
        animation = tween(durationMillis = spec.swayDurationMs, easing = FastOutSlowInEasing),
        repeatMode = RepeatMode.Reverse,
      ),
      label = "aura_sway_wave",
    )
    val rp by infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = 1f,
      animationSpec = infiniteRepeatable(
        animation = tween(durationMillis = spec.rimPulseDurationMs, easing = FastOutSlowInEasing),
        repeatMode = RepeatMode.Reverse,
      ),
      label = "aura_rim_pulse",
    )
    val rs by infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = 360f,
      animationSpec = infiniteRepeatable(
        animation = tween(durationMillis = spec.rimSweepDurationMs, easing = LinearEasing),
        repeatMode = RepeatMode.Restart,
      ),
      label = "aura_rim_sweep",
    )
    floatWave = fw
    breathFraction = bf
    swayWave = sw
    rimPulseFraction = rp
    rimSweepAngle = rs
  }

  // Organic gaze drift & natural blink (stopped completely when shouldAnimate is false).
  var driftTargetX by remember { mutableFloatStateOf(0f) }
  var driftTargetY by remember { mutableFloatStateOf(0f) }
  val eyeOpenAnim = remember { Animatable(1f) }
  val driftX by animateFloatAsState(
    targetValue = driftTargetX,
    animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow),
    label = "aura_drift_x",
  )
  val driftY by animateFloatAsState(
    targetValue = driftTargetY,
    animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow),
    label = "aura_drift_y",
  )

  LaunchedEffect(shouldAnimate, effectiveExpression) {
    if (!shouldAnimate) {
      driftTargetX = 0f
      driftTargetY = 0f
      return@LaunchedEffect
    }
    val rng = Random(effectiveExpression.ordinal * 97 + 42)
    while (true) {
      val roll = rng.nextFloat()
      if (roll < 0.25f) {
        driftTargetX = 0f
        driftTargetY = 0f
      } else {
        driftTargetX = (rng.nextFloat() * 2f - 1f) * spec.gazeDriftX
        driftTargetY = (rng.nextFloat() * 2f - 1f) * spec.gazeDriftY
      }
      delay(spec.gazeIntervalMinMs + rng.nextLong(spec.gazeIntervalRangeMs))
    }
  }

  LaunchedEffect(shouldAnimate, spec.blinkEnabled) {
    if (!shouldAnimate || !spec.blinkEnabled) {
      eyeOpenAnim.snapTo(1f)
      return@LaunchedEffect
    }
    val rng = Random(1337)
    while (true) {
      delay(3000L + rng.nextLong(2800L))
      eyeOpenAnim.animateTo(0.08f, animationSpec = tween(durationMillis = 85, easing = FastOutSlowInEasing))
      eyeOpenAnim.animateTo(1f, animationSpec = tween(durationMillis = 125, easing = FastOutSlowInEasing))
    }
  }

  // One-shot surprise pop + gradual settle back to normal.
  val surpriseBoost = remember { Animatable(0f) }
  LaunchedEffect(effectiveExpression) {
    if (effectiveExpression == AuraExpression.SURPRISED) {
      surpriseBoost.snapTo(0f)
      surpriseBoost.animateTo(1f, animationSpec = tween(durationMillis = 110, easing = FastOutSlowInEasing))
      delay(220L)
      surpriseBoost.animateTo(0f, animationSpec = tween(durationMillis = 680, easing = FastOutSlowInEasing))
    } else {
      surpriseBoost.animateTo(0f, animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing))
    }
  }

  // Subtle tactile hop & tilt on manual tap (non-conflicting with expression state).
  val tapTiltDeg = remember { Animatable(0f) }
  val tapScale = remember { Animatable(1f) }
  LaunchedEffect(interactionTrigger) {
    if (interactionTrigger > 0 && shouldAnimate) {
      launch {
        tapScale.snapTo(1f)
        tapScale.animateTo(1.10f, animationSpec = spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMedium))
        tapScale.animateTo(1f, animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow))
      }
      launch {
        tapTiltDeg.animateTo(-7f, animationSpec = tween(durationMillis = 100, easing = FastOutSlowInEasing))
        tapTiltDeg.animateTo(4.5f, animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing))
        tapTiltDeg.animateTo(0f, animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow))
      }
    }
  }

  val breathScale = breathMin + (breathMax - breathMin) * breathFraction
  val rimAlpha = (rimMin + (rimMax - rimMin) * rimPulseFraction + surpriseBoost.value * 0.25f)
    .coerceIn(0.05f, 0.96f)
  val totalScale = breathScale * tapScale.value * (1f + surpriseBoost.value * 0.08f)
  val totalRotation = baseTiltDeg + swayWave * swayAmpDeg + tapTiltDeg.value
  val totalTranslationY = floatWave * floatAmpDp

  Box(
    modifier = modifier
      .height(size)
      .aspectRatio(384f / 338f)
      .graphicsLayer {
        translationY = totalTranslationY.dp.toPx()
        scaleX = totalScale
        scaleY = totalScale
        rotationZ = totalRotation
      }
      .semantics {
        stateDescription = effectiveExpression.name
      }
      .testTag("aura_animated_emoji"),
    contentAlignment = Alignment.Center,
  ) {
    // Ambient halo following Aura's purple-blue-cyan rim palette, feathered wide into the background.
    Canvas(modifier = Modifier.fillMaxSize()) {
      val haloAlpha = (rimAlpha * 0.50f).coerceIn(0.04f, 0.64f)
      val haloCenter = Offset(this.size.width * 0.55f, this.size.height * 0.50f)
      val haloRadius = this.size.minDimension * 0.78f
      drawCircle(
        brush = Brush.radialGradient(
          0.0f to Color(0xFF8B3DFF).copy(alpha = haloAlpha * 0.65f),
          0.42f to glowColor.copy(alpha = haloAlpha * 0.42f),
          0.74f to glowColor.copy(alpha = haloAlpha * 0.14f),
          1.0f to Color.Transparent,
          center = haloCenter,
          radius = haloRadius,
        ),
        center = haloCenter,
        radius = haloRadius,
      )
    }

    // Original approved Aura orb artwork (arms-free, legs-free floating sphere).
    Image(
      painter = painterResource(R.drawable.aura_orb_base),
      contentDescription = contentDescription,
      contentScale = ContentScale.Fit,
      modifier = Modifier.fillMaxSize(),
    )

    // Dynamic animated visor rim sheen + living eyes driven strictly by the current expression.
    Canvas(modifier = Modifier.fillMaxSize()) {
      val w = this.size.width
      val h = this.size.height

      val rimTopLeft = Offset(w * 0.312f, h * 0.215f)
      val rimSize = Size(w * 0.575f, h * 0.525f)
      val corner = CornerRadius(rimSize.height * 0.50f, rimSize.height * 0.50f)
      val bezelGlow = (rimAlpha * 0.85f).coerceIn(0.05f, 0.90f)

      rotate(degrees = -2f, pivot = Offset(w * 0.60f, h * 0.478f)) {
        drawRoundRect(
          brush = Brush.sweepGradient(
            0.00f to glowColor.copy(alpha = bezelGlow),
            0.22f to Color(0xFF2F6BFF).copy(alpha = bezelGlow * 0.30f),
            0.48f to Color(0xFFB13CFF).copy(alpha = bezelGlow),
            0.74f to Color(0xFF3E95FF).copy(alpha = bezelGlow * 0.28f),
            1.00f to glowColor.copy(alpha = bezelGlow),
            center = Offset(w * 0.60f, h * 0.478f),
          ),
          topLeft = rimTopLeft,
          size = rimSize,
          cornerRadius = corner,
          style = Stroke(width = w * 0.022f),
          blendMode = BlendMode.Plus,
        )

        if (droopWeight < 0.7f) {
          val sheenAlpha = (rimAlpha * 0.68f).coerceIn(0.10f, 0.72f)
          drawArc(
            color = rimAccentColor.copy(alpha = sheenAlpha),
            startAngle = rimSweepAngle,
            sweepAngle = 52f + brightWeight * 16f,
            useCenter = false,
            topLeft = rimTopLeft,
            size = rimSize,
            style = Stroke(width = w * 0.026f, cap = StrokeCap.Round),
            blendMode = BlendMode.Plus,
          )
        }
      }

      // Draw both living eyes at the exact measured coordinates from the reference image.
      val open = eyeOpenAnim.value
      val gx = (baseGazeX + driftX) * w
      val gy = (baseGazeY + driftY) * h
      val popScale = 1f + surpriseBoost.value * 0.14f

      // Subtle asymmetry for CURIOUS (left slightly raised/wider, right slightly lower/narrower).
      val leftScaleX = eyeScaleX * popScale * (1f + curiousWeight * 0.10f)
      val leftScaleY = eyeScaleY * popScale * (1f + curiousWeight * 0.14f)
      val rightScaleX = eyeScaleX * popScale * (1f - curiousWeight * 0.08f)
      val rightScaleY = eyeScaleY * popScale * (1f - curiousWeight * 0.12f)
      val leftOffsetY = -curiousWeight * h * 0.014f
      val rightOffsetY = curiousWeight * h * 0.010f

      drawAuraEye(
        center = Offset(w * 0.528f + gx, h * 0.475f + gy + leftOffsetY),
        rx = w * 0.049f * leftScaleX,
        ry = h * 0.074f * leftScaleY,
        openFraction = open,
        glowColor = glowColor,
        happyWeight = happyWeight,
        droopWeight = droopWeight,
        brightWeight = brightWeight,
        isLeftEye = true,
      )
      drawAuraEye(
        center = Offset(w * 0.766f + gx, h * 0.480f + gy + rightOffsetY),
        rx = w * 0.038f * rightScaleX,
        ry = h * 0.069f * rightScaleY,
        openFraction = open,
        glowColor = glowColor,
        happyWeight = happyWeight,
        droopWeight = droopWeight,
        brightWeight = brightWeight,
        isLeftEye = false,
      )
    }
  }
}

private fun DrawScope.drawAuraEye(
  center: Offset,
  rx: Float,
  ry: Float,
  openFraction: Float,
  glowColor: Color,
  happyWeight: Float,
  droopWeight: Float,
  brightWeight: Float,
  isLeftEye: Boolean,
) {
  when {
    happyWeight > 0.45f -> {
      // Joyful smiling curved arc eye (◠)
      val arcStrength = ((happyWeight - 0.45f) / 0.55f).coerceIn(0f, 1f)
      val arcWidth = rx * 2.05f
      val arcHeight = ry * (0.95f + 0.35f * arcStrength)
      val path = Path().apply {
        moveTo(center.x - arcWidth / 2f, center.y + arcHeight * 0.18f)
        quadraticTo(
          center.x,
          center.y - arcHeight * 0.92f,
          center.x + arcWidth / 2f,
          center.y + arcHeight * 0.18f,
        )
      }
      drawPath(
        path = path,
        color = glowColor.copy(alpha = 0.55f * arcStrength + 0.22f),
        style = Stroke(width = rx * 0.92f, cap = StrokeCap.Round),
        blendMode = BlendMode.Plus,
      )
      drawPath(
        path = path,
        color = Color.White,
        style = Stroke(width = rx * 0.46f, cap = StrokeCap.Round),
      )
    }

    droopWeight > 0.45f -> {
      // Gentle apologetic softened downward curve (no mouth/frown — eyes only)
      val droopStrength = ((droopWeight - 0.45f) / 0.55f).coerceIn(0f, 1f)
      val tiltAngle = if (isLeftEye) -14f * droopStrength else 14f * droopStrength
      val squashY = (ry * (0.72f * openFraction)).coerceAtLeast(ry * 0.22f)
      rotate(degrees = tiltAngle, pivot = center) {
        drawOval(
          brush = Brush.radialGradient(
            colors = listOf(
              glowColor.copy(alpha = 0.42f),
              glowColor.copy(alpha = 0.14f),
              Color.Transparent,
            ),
            center = center,
            radius = maxOf(rx * 1.35f, squashY * 1.35f),
          ),
          topLeft = Offset(center.x - rx * 1.35f, center.y - squashY * 1.35f),
          size = Size(rx * 2.70f, squashY * 2.70f),
          blendMode = BlendMode.Plus,
        )
        drawOval(
          brush = Brush.radialGradient(
            colors = listOf(
              Color(0xFFDDEBFF),
              Color(0xFFA7C7F0),
              Color(0xFF7099CF),
            ),
            center = center,
            radius = maxOf(rx, squashY) * 1.15f,
          ),
          topLeft = Offset(center.x - rx, center.y - squashY),
          size = Size(rx * 2f, squashY * 2f),
        )
      }
    }

    else -> {
      // Perspective oval glowing eye with natural blink squish & brightness modulation
      val squashY = (ry * openFraction).coerceAtLeast(ry * 0.10f)
      val bloomMultiplier = 1.48f + brightWeight * 0.24f
      val outerRx = rx * bloomMultiplier
      val outerRy = (squashY * (1.42f + brightWeight * 0.18f)).coerceAtLeast(rx * 0.28f)
      val bloomAlpha = (0.72f + brightWeight * 0.18f).coerceIn(0f, 0.92f)

      drawOval(
        brush = Brush.radialGradient(
          colors = listOf(
            glowColor.copy(alpha = bloomAlpha),
            glowColor.copy(alpha = 0.26f + brightWeight * 0.14f),
            Color.Transparent,
          ),
          center = center,
          radius = maxOf(outerRx, outerRy),
        ),
        topLeft = Offset(center.x - outerRx, center.y - outerRy),
        size = Size(outerRx * 2f, outerRy * 2f),
        blendMode = BlendMode.Plus,
      )

      drawOval(
        brush = Brush.radialGradient(
          colors = listOf(
            Color.White,
            Color(0xFFEAF9FF),
            if (brightWeight > 0.3f) Color(0xFFB3F2FF) else Color(0xFF9BE7FF),
          ),
          center = Offset(center.x - rx * 0.08f, center.y - squashY * 0.12f),
          radius = maxOf(rx, squashY) * 1.15f,
        ),
        topLeft = Offset(center.x - rx, center.y - squashY),
        size = Size(rx * 2f, squashY * 2f),
      )
    }
  }
}

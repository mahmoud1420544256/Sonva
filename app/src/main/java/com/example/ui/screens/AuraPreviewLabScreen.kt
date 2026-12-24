package com.example.ui.screens

import android.content.ContentResolver
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.net.Uri
import android.os.Build
import android.view.TextureView
import android.widget.ImageView
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.example.R
import com.example.ui.components.SonvaBrandHeader
import com.example.ui.components.sonvaBackButtonBorder
import com.example.ui.i18n.LocalSonvaStrings
import com.example.ui.theme.LocalSonvaGlass
import kotlinx.coroutines.delay

/**
 * TEMPORARY PREVIEW SCREEN — DO NOT INTEGRATE INTO PRODUCTION HOME YET.
 * Remove this screen, AuraPreviewLabRoute, and the temporary Settings entry
 * only after explicit user approval of Aura's animation asset.
 */
enum class AuraPreviewFormat { MP4_EXO, WEBP_ALPHA }

enum class AuraPreviewBackdrop { DARK, SONVA, LIGHT }

enum class AuraPlaybackUiState { PLAYING, PAUSED, ENDED }

@Composable
fun AuraPreviewLabScreen(
  onBack: () -> Unit,
  initialFormat: AuraPreviewFormat = AuraPreviewFormat.MP4_EXO,
  initialBackdrop: AuraPreviewBackdrop = AuraPreviewBackdrop.SONVA,
) {
  val strings = LocalSonvaStrings.current
  val isArabic = strings.isArabic
  val glass = LocalSonvaGlass.current
  val accent = MaterialTheme.colorScheme.primary
  val palette = remember(glass.themeMode, accent) { resolveSettingsChromePalette(glass, accent) }

  var activeFormat by remember { mutableStateOf(initialFormat) }
  var activeBackdrop by remember { mutableStateOf(initialBackdrop) }
  var loopEnabled by remember { mutableStateOf(true) }
  var desiredPlaying by remember { mutableStateOf(true) }
  var playbackState by remember { mutableStateOf(AuraPlaybackUiState.PLAYING) }
  var restartNonce by remember { mutableIntStateOf(0) }
  var progressFraction by remember { mutableFloatStateOf(0f) }

  val canUseNativeWebp = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

  SonvaSettingsThemeScope(isArabic = isArabic) {
    SettingsAmbientBackdrop {
      Column(
        modifier = Modifier
          .fillMaxSize()
          .navigationBarsPadding()
          .testTag("aura_preview_lab_root"),
      ) {
        SonvaBrandHeader(
          subtitle = if (isArabic) "مختبر معاينة مؤقت • غير مدمج بالرئيسية" else "Temporary Lab • Isolated from Home",
          greeting = "Aura Preview Lab",
          trailingIcon = if (isArabic) Icons.Rounded.ChevronRight else Icons.Rounded.ChevronLeft,
          trailingContentDescription = stringResource(R.string.cd_back),
          trailingTestTag = "appbar_back_button",
          trailingBorder = sonvaBackButtonBorder(glass),
          onTrailingClick = onBack,
        )

        Column(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .widthIn(max = 640.dp)
            .align(Alignment.CenterHorizontally)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          // Format Selector
          Surface(
            shape = RoundedCornerShape(18.dp),
            color = glass.cardFill,
            border = BorderStroke(1.dp, glass.cardBorder),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = if (isArabic) "صيغة العرض" else "Render Format",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
              )
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                FilterChip(
                  selected = activeFormat == AuraPreviewFormat.MP4_EXO,
                  onClick = {
                    activeFormat = AuraPreviewFormat.MP4_EXO
                    desiredPlaying = true
                    playbackState = AuraPlaybackUiState.PLAYING
                    progressFraction = 0f
                  },
                  label = { Text(if (isArabic) "MP4 (API 24+)" else "MP4 (API 24+)") },
                  colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = accent.copy(alpha = 0.22f),
                    selectedLabelColor = accent,
                  ),
                  modifier = Modifier
                    .weight(1f)
                    .testTag("aura_preview_format_mp4"),
                )
                FilterChip(
                  selected = activeFormat == AuraPreviewFormat.WEBP_ALPHA,
                  onClick = {
                    activeFormat = AuraPreviewFormat.WEBP_ALPHA
                    desiredPlaying = true
                    playbackState = AuraPlaybackUiState.PLAYING
                    progressFraction = 0f
                  },
                  label = { Text(if (isArabic) "WebP شفاف (API 28+)" else "WebP Alpha (28+)") },
                  colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = SonvaAuraViolet.copy(alpha = 0.22f),
                    selectedLabelColor = SonvaAuraViolet,
                  ),
                  modifier = Modifier
                    .weight(1f)
                    .testTag("aura_preview_format_webp"),
                )
              }
            }
          }

          // Prominent Preview Stage
          val stageShape = RoundedCornerShape(24.dp)
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .widthIn(max = 320.dp)
              .aspectRatio(9f / 14f)
              .clip(stageShape)
              .border(1.5.dp, SonvaAuraViolet.copy(alpha = 0.55f), stageShape)
              .testTag("aura_preview_stage"),
            contentAlignment = Alignment.Center,
          ) {
            when (activeBackdrop) {
              AuraPreviewBackdrop.DARK -> Box(
                modifier = Modifier
                  .fillMaxSize()
                  .background(Color(0xFF05060A))
                  .testTag("aura_preview_backdrop_dark"),
              )
              AuraPreviewBackdrop.SONVA -> Box(
                modifier = Modifier
                  .fillMaxSize()
                  .testTag("aura_preview_backdrop_sonva"),
              ) {
                Image(
                  painter = painterResource(R.drawable.sonva_background),
                  contentDescription = null,
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.fillMaxSize(),
                )
                Box(
                  modifier = Modifier
                    .fillMaxSize()
                    .background(
                      Brush.verticalGradient(
                        colors = listOf(
                          Color(0xFF101936).copy(alpha = 0.72f),
                          Color(0xFF1E173B).copy(alpha = 0.80f),
                        ),
                      ),
                    ),
                )
              }
              AuraPreviewBackdrop.LIGHT -> Box(
                modifier = Modifier
                  .fillMaxSize()
                  .background(Color(0xFFE2E8F0))
                  .testTag("aura_preview_backdrop_light"),
              )
            }

            when (activeFormat) {
              AuraPreviewFormat.MP4_EXO -> AuraMp4TexturePreview(
                desiredPlaying = desiredPlaying,
                loopEnabled = loopEnabled,
                restartNonce = restartNonce,
                onPlaybackStateChanged = { playbackState = it },
                onProgressChanged = { progressFraction = it },
                modifier = Modifier
                  .fillMaxSize()
                  .padding(horizontal = 6.dp),
              )

              AuraPreviewFormat.WEBP_ALPHA -> {
                if (canUseNativeWebp) {
                  AuraAnimatedWebpPreview(
                    desiredPlaying = desiredPlaying,
                    loopEnabled = loopEnabled,
                    restartNonce = restartNonce,
                    onPlaybackStateChanged = { playbackState = it },
                    modifier = Modifier
                      .fillMaxSize()
                      .padding(8.dp),
                  )
                } else {
                  Column(
                    modifier = Modifier
                      .padding(20.dp)
                      .clip(RoundedCornerShape(16.dp))
                      .background(Color.Black.copy(alpha = 0.72f))
                      .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.AutoAwesome,
                      contentDescription = null,
                      tint = SonvaAuraViolet,
                      modifier = Modifier.size(30.dp),
                    )
                    Text(
                      text = if (isArabic) {
                        "عرض Animated WebP الأصلي يتطلب Android 9 (API 28) أو أحدث. استخدم وضع MP4 للتوافق الكامل مع API 24+."
                      } else {
                        "Native Animated WebP requires Android 9 (API 28+). Switch to MP4 mode for full API 24+ support."
                      },
                      style = MaterialTheme.typography.bodySmall,
                      color = Color.White,
                      textAlign = TextAlign.Center,
                    )
                    Button(onClick = { activeFormat = AuraPreviewFormat.MP4_EXO }) {
                      Text(if (isArabic) "العودة إلى MP4" else "Switch to MP4")
                    }
                  }
                }
              }
            }

            // Corner Status Pill
            val statusText = when (playbackState) {
              AuraPlaybackUiState.PLAYING -> if (isArabic) "قيد التشغيل" else "Playing"
              AuraPlaybackUiState.PAUSED -> if (isArabic) "متوقف مؤقتاً" else "Paused"
              AuraPlaybackUiState.ENDED -> if (isArabic) "انتهى المقطع" else "Ended"
            }
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = Color.Black.copy(alpha = 0.58f),
              border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
              modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp),
            ) {
              Text(
                text = statusText,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                  .padding(horizontal = 10.dp, vertical = 4.dp)
                  .testTag("aura_preview_status_pill"),
              )
            }
          }

          if (activeFormat == AuraPreviewFormat.MP4_EXO) {
            LinearProgressIndicator(
              progress = { progressFraction.coerceIn(0f, 1f) },
              modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 320.dp)
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp))
                .testTag("aura_preview_progress"),
              color = SonvaAuraViolet,
              trackColor = glass.cardBorder,
            )
          } else {
            Text(
              text = if (isArabic) {
                "ملاحظة: AnimatedImageDrawable في Android يدعم البدء والإيقاف وإعادة التشغيل من البداية بدون تمرير لإطار محدد."
              } else {
                "Note: Android's native AnimatedImageDrawable supports start, stop, and restart from frame 0."
              },
              style = MaterialTheme.typography.bodySmall,
              color = palette.textSecondary,
              textAlign = TextAlign.Center,
            )
          }

          // Playback Controls Card (ALL live, functional controls)
          Surface(
            shape = RoundedCornerShape(18.dp),
            color = glass.cardFill,
            border = BorderStroke(1.dp, glass.cardBorder),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Button(
                  onClick = {
                    if (playbackState == AuraPlaybackUiState.ENDED) {
                      restartNonce++
                    }
                    desiredPlaying = true
                    playbackState = AuraPlaybackUiState.PLAYING
                  },
                  colors = ButtonDefaults.buttonColors(containerColor = accent),
                  modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("aura_preview_play_btn"),
                ) {
                  Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                  Spacer(Modifier.width(4.dp))
                  Text(if (isArabic) "تشغيل" else "Play")
                }

                OutlinedButton(
                  onClick = {
                    desiredPlaying = false
                    playbackState = AuraPlaybackUiState.PAUSED
                  },
                  modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("aura_preview_pause_btn"),
                ) {
                  Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(20.dp))
                  Spacer(Modifier.width(4.dp))
                  Text(if (isArabic) "إيقاف" else "Pause")
                }

                OutlinedButton(
                  onClick = {
                    restartNonce++
                    desiredPlaying = true
                    playbackState = AuraPlaybackUiState.PLAYING
                    progressFraction = 0f
                  },
                  modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("aura_preview_restart_btn"),
                ) {
                  Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(20.dp))
                  Spacer(Modifier.width(4.dp))
                  Text(if (isArabic) "إعادة" else "Restart")
                }
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Repeat,
                    contentDescription = null,
                    tint = if (loopEnabled) accent else palette.textSecondary,
                    modifier = Modifier.size(20.dp),
                  )
                  Text(
                    text = if (isArabic) "تكرار الحركة تلقائياً" else "Loop animation",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = palette.textPrimary,
                  )
                }
                Switch(
                  checked = loopEnabled,
                  onCheckedChange = { enabled ->
                    loopEnabled = enabled
                    if (activeFormat == AuraPreviewFormat.WEBP_ALPHA && enabled && playbackState == AuraPlaybackUiState.ENDED) {
                      restartNonce++
                      desiredPlaying = true
                      playbackState = AuraPlaybackUiState.PLAYING
                    }
                  },
                  modifier = Modifier.testTag("aura_preview_loop_switch"),
                )
              }
            }
          }

          // Backdrop Switcher Card
          Surface(
            shape = RoundedCornerShape(18.dp),
            color = glass.cardFill,
            border = BorderStroke(1.dp, glass.cardBorder),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = if (isArabic) "اختبار الخلفية" else "Backdrop Test",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
              )
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                FilterChip(
                  selected = activeBackdrop == AuraPreviewBackdrop.DARK,
                  onClick = { activeBackdrop = AuraPreviewBackdrop.DARK },
                  label = { Text(if (isArabic) "داكنة" else "Dark") },
                  modifier = Modifier
                    .weight(1f)
                    .testTag("aura_preview_bg_dark_btn"),
                )
                FilterChip(
                  selected = activeBackdrop == AuraPreviewBackdrop.SONVA,
                  onClick = { activeBackdrop = AuraPreviewBackdrop.SONVA },
                  label = { Text("SONVA") },
                  modifier = Modifier
                    .weight(1f)
                    .testTag("aura_preview_bg_sonva_btn"),
                )
                FilterChip(
                  selected = activeBackdrop == AuraPreviewBackdrop.LIGHT,
                  onClick = { activeBackdrop = AuraPreviewBackdrop.LIGHT },
                  label = { Text(if (isArabic) "فاتحة" else "Light") },
                  modifier = Modifier
                    .weight(1f)
                    .testTag("aura_preview_bg_light_btn"),
                )
              }
            }
          }

          // Measured Asset Spec Card
          Surface(
            shape = RoundedCornerShape(18.dp),
            color = glass.cardFill,
            border = BorderStroke(1.dp, glass.cardBorder),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("aura_preview_specs_card"),
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = if (isArabic) "بيانات الأصل الفعلي" else "Asset Specifications",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
              )
              Text(
                text = if (isArabic) {
                  "• MP4 (صامت): 540×960 • 24fps • 8.0ث • 805KB • API 24+\n• Animated WebP (Alpha 8-bit): 360×640 • 12fps • 8.0ث • 2.6MB • API 28+\n• تم حذف الصوت وإزالة المكتبات الإضافية (Media3 ExoPlayer & ImageDecoder المدمجة)."
                } else {
                  "• MP4 (muted): 540×960 • 24fps • 8.0s • 805KB • API 24+\n• Animated WebP (8-bit Alpha): 360×640 • 12fps • 8.0s • 2.6MB • API 28+\n• Zero new dependencies (uses existing Media3 ExoPlayer & native ImageDecoder)."
                },
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary,
              )
            }
          }
        }
      }
    }
  }
}

@OptIn(UnstableApi::class)
@Composable
private fun AuraMp4TexturePreview(
  desiredPlaying: Boolean,
  loopEnabled: Boolean,
  restartNonce: Int,
  onPlaybackStateChanged: (AuraPlaybackUiState) -> Unit,
  onProgressChanged: (Float) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val isInspection = LocalInspectionMode.current

  if (isInspection) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
      Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = SonvaAuraViolet, modifier = Modifier.size(64.dp))
    }
    return
  }

  val player = remember(context) {
    ExoPlayer.Builder(context).build().apply {
      setAudioAttributes(AudioAttributes.DEFAULT, /* handleAudioFocus = */ false)
      volume = 0f
      val rawUri = Uri.Builder()
        .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
        .authority(context.packageName)
        .appendPath(R.raw.aura_greeting_preview.toString())
        .build()
      setMediaItem(MediaItem.fromUri(rawUri))
      repeatMode = if (loopEnabled) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
      playWhenReady = desiredPlaying
      prepare()
    }
  }

  LaunchedEffect(loopEnabled) {
    player.repeatMode = if (loopEnabled) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
  }

  LaunchedEffect(desiredPlaying) {
    player.playWhenReady = desiredPlaying
    if (desiredPlaying) {
      if (player.playbackState == Player.STATE_ENDED) {
        player.seekTo(0L)
      }
      player.play()
    } else {
      player.pause()
    }
  }

  LaunchedEffect(restartNonce) {
    if (restartNonce > 0) {
      player.seekTo(0L)
      player.playWhenReady = true
      player.play()
    }
  }

  LaunchedEffect(player) {
    while (true) {
      val duration = player.duration
      if (duration > 0L) {
        onProgressChanged((player.currentPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f))
      }
      delay(66L)
    }
  }

  DisposableEffect(player, lifecycleOwner) {
    val listener = object : Player.Listener {
      override fun onPlaybackStateChanged(state: Int) {
        when (state) {
          Player.STATE_ENDED -> onPlaybackStateChanged(AuraPlaybackUiState.ENDED)
          Player.STATE_READY -> onPlaybackStateChanged(
            if (player.playWhenReady) AuraPlaybackUiState.PLAYING else AuraPlaybackUiState.PAUSED,
          )
          else -> Unit
        }
      }

      override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (player.playbackState != Player.STATE_ENDED) {
          onPlaybackStateChanged(if (isPlaying) AuraPlaybackUiState.PLAYING else AuraPlaybackUiState.PAUSED)
        }
      }
    }
    player.addListener(listener)

    val lifecycleObserver = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_PAUSE,
        Lifecycle.Event.ON_STOP -> player.pause()
        Lifecycle.Event.ON_RESUME -> if (desiredPlaying && player.playbackState != Player.STATE_ENDED) {
          player.play()
        }
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

    onDispose {
      lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
      player.removeListener(listener)
      player.clearVideoSurface()
      player.release()
    }
  }

  AndroidView(
    factory = { ctx ->
      TextureView(ctx).apply {
        player.setVideoTextureView(this)
      }
    },
    update = { textureView ->
      player.setVideoTextureView(textureView)
    },
    onRelease = { textureView ->
      player.clearVideoTextureView(textureView)
    },
    modifier = modifier
      .aspectRatio(9f / 16f)
      .testTag("aura_preview_video_surface"),
  )
}

@Composable
private fun AuraAnimatedWebpPreview(
  desiredPlaying: Boolean,
  loopEnabled: Boolean,
  restartNonce: Int,
  onPlaybackStateChanged: (AuraPlaybackUiState) -> Unit,
  modifier: Modifier = Modifier,
) {
  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return

  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  val animatedDrawable = remember(context, restartNonce) {
    runCatching {
      val source = ImageDecoder.createSource(context.resources, R.raw.aura_greeting_alpha)
      ImageDecoder.decodeDrawable(source) as? AnimatedImageDrawable
    }.getOrNull()
  }

  LaunchedEffect(animatedDrawable, loopEnabled) {
    animatedDrawable?.repeatCount = if (loopEnabled) AnimatedImageDrawable.REPEAT_INFINITE else 0
  }

  LaunchedEffect(animatedDrawable, desiredPlaying) {
    val drawable = animatedDrawable ?: return@LaunchedEffect
    if (desiredPlaying) {
      drawable.start()
      onPlaybackStateChanged(AuraPlaybackUiState.PLAYING)
    } else {
      drawable.stop()
      onPlaybackStateChanged(AuraPlaybackUiState.PAUSED)
    }
  }

  DisposableEffect(animatedDrawable, lifecycleOwner) {
    val drawable = animatedDrawable
    val animCallback = object : android.graphics.drawable.Animatable2.AnimationCallback() {
      override fun onAnimationEnd(d: android.graphics.drawable.Drawable?) {
        if (!loopEnabled) {
          onPlaybackStateChanged(AuraPlaybackUiState.ENDED)
        }
      }
    }
    drawable?.registerAnimationCallback(animCallback)

    val lifecycleObserver = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_PAUSE,
        Lifecycle.Event.ON_STOP -> drawable?.stop()
        Lifecycle.Event.ON_RESUME -> if (desiredPlaying) drawable?.start()
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

    onDispose {
      lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
      drawable?.unregisterAnimationCallback(animCallback)
      drawable?.stop()
    }
  }

  AndroidView(
    factory = { ctx ->
      ImageView(ctx).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        setImageDrawable(animatedDrawable)
      }
    },
    update = { imageView ->
      if (imageView.drawable !== animatedDrawable) {
        imageView.setImageDrawable(animatedDrawable)
      }
    },
    modifier = modifier.testTag("aura_preview_webp_surface"),
  )
}

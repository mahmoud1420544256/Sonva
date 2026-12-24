package com.example.playback

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.graphics.ColorUtils
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import com.example.R
import com.example.data.model.AppLanguage
import com.example.ui.i18n.stringsFor
import com.google.common.collect.ImmutableList
import java.util.Locale

/**
 * Builds SONVA's full-bleed album-art media notification card for Huawei/Honor EMUI
 * and Android 11 and below (API < 31), eliminating EMUI 10's washed-out side-only artwork,
 * broken black seek bar, colliding header timestamp, and overlapping expand arrow.
 *
 * On Android 12+ non-Huawei devices, native Media3 MediaStyle notifications stay untouched
 * so SystemUI Media Controls work natively.
 */
@OptIn(UnstableApi::class)
object SonvaMediaNotificationCardBuilder {

  private const val DEFAULT_ACCENT_ARGB = 0xFFFF9D2EL.toInt()
  private const val BG_W = 400
  private const val BG_H_EXPANDED = 180
  private const val BG_H_COMPACT = 88
  private const val PLAY_BG_PX = 104
  private const val PROGRESS_W = 360
  private const val PROGRESS_H = 12

  private var cachedPlayBgAccent: Int = 0
  private var cachedPlayBg: Bitmap? = null

  private val bgCacheLock = Any()
  private var lastSourceGenId: Int = -1
  private var lastSourceSize: Int = -1
  private var lastSourceIsPlaceholder: Boolean = false
  private var lastBgAccent: Int = 0
  private var lastBgExpanded: Bitmap? = null
  private var lastBgCompact: Bitmap? = null

  fun shouldUseCustomCard(
    sdkInt: Int = Build.VERSION.SDK_INT,
    manufacturer: String = Build.MANUFACTURER.orEmpty(),
    brand: String = Build.BRAND.orEmpty(),
  ): Boolean {
    return sdkInt < Build.VERSION_CODES.S || isHuaweiOrHonor(manufacturer, brand)
  }

  fun isHuaweiOrHonor(
    manufacturer: String = Build.MANUFACTURER.orEmpty(),
    brand: String = Build.BRAND.orEmpty(),
  ): Boolean {
    val m = manufacturer.lowercase(Locale.ROOT)
    val b = brand.lowercase(Locale.ROOT)
    return m.contains("huawei") || m.contains("honor") || b.contains("huawei") || b.contains("honor")
  }

  fun applyCustomCard(
    context: Context,
    baseNotification: Notification,
    mediaSession: MediaSession,
    mediaButtons: ImmutableList<CommandButton>,
    actionFactory: MediaNotification.ActionFactory,
    language: AppLanguage,
    accentColorArgb: Long,
    isAudioSession: Boolean,
    isFavorite: Boolean,
    repeatMode: Int,
  ): Notification {
    val player = mediaSession.player
    val strings = stringsFor(language)
    val accent = accentColorArgb.toInt().takeIf { Color.alpha(it) > 0 } ?: DEFAULT_ACCENT_ARGB

    val title = baseNotification.extras
      ?.getCharSequence(Notification.EXTRA_TITLE)
      ?.toString()
      .orEmpty()
      .ifBlank { strings.notifUnknownTrack }
    val artist = baseNotification.extras
      ?.getCharSequence(Notification.EXTRA_TEXT)
      ?.toString()
      .orEmpty()
      .ifBlank { strings.notifUnknownArtist }
    val statusText = EchoNotificationLocalizer.playbackStatus(
      isPlaying = player.isPlaying,
      playWhenReady = player.playWhenReady,
      playbackState = player.playbackState,
      language = language,
    )

    val isPlayingOrBuffering = player.isPlaying ||
      (player.playWhenReady && player.playbackState == Player.STATE_BUFFERING)
    val durationMs = player.duration.takeIf { it > 0L && it < 24L * 3600L * 1000L } ?: 0L
    val positionMs = if (durationMs > 0L) player.currentPosition.coerceIn(0L, durationMs) else 0L
    val fraction = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    val largeIconBitmap = extractLargeIconBitmap(context, baseNotification)
    val bgCompact = getOrCreateFullBleedBackground(
      context = context,
      source = largeIconBitmap,
      accent = accent,
      expanded = false,
      isAudioSession = isAudioSession,
    )
    val bgExpanded = getOrCreateFullBleedBackground(
      context = context,
      source = largeIconBitmap,
      accent = accent,
      expanded = true,
      isAudioSession = isAudioSession,
    )
    val playCircleBg = getOrCreatePlayCircleBitmap(accent)
    val onAccentTint = if (ColorUtils.calculateLuminance(accent) > 0.52) 0xFF0E1015.toInt() else Color.WHITE

    val prevIntent = findCommandPendingIntent(mediaSession, actionFactory, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
      ?: findCommandPendingIntent(mediaSession, actionFactory, Player.COMMAND_SEEK_TO_PREVIOUS)
    val playPauseIntent = findCommandPendingIntent(mediaSession, actionFactory, Player.COMMAND_PLAY_PAUSE)
    val nextIntent = findCommandPendingIntent(mediaSession, actionFactory, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
      ?: findCommandPendingIntent(mediaSession, actionFactory, Player.COMMAND_SEEK_TO_NEXT)
    val favIntent = if (isAudioSession) {
      findCustomPendingIntent(mediaSession, mediaButtons, actionFactory, PlaybackService.ACTION_TOGGLE_FAVORITE)
    } else null
    val repeatIntent = if (isAudioSession) {
      findCustomPendingIntent(mediaSession, mediaButtons, actionFactory, PlaybackService.ACTION_CYCLE_REPEAT)
    } else null

    val pkg = context.packageName
    val compactViews = RemoteViews(pkg, R.layout.notification_sonva_media_compact).apply {
      setImageViewBitmap(R.id.notif_bg_art, bgCompact)
      setTextViewText(R.id.notif_title, title)
      setTextViewText(R.id.notif_artist, artist)
      setImageViewBitmap(R.id.notif_play_pause_bg, playCircleBg)
      setImageViewResource(
        R.id.notif_btn_play_pause,
        if (isPlayingOrBuffering) R.drawable.ic_sonva_notif_pause else R.drawable.ic_sonva_notif_play,
      )
      setInt(R.id.notif_btn_play_pause, "setColorFilter", onAccentTint)
      setContentDescription(
        R.id.notif_btn_play_pause,
        if (isPlayingOrBuffering) strings.notifActionPause else strings.notifActionPlay,
      )
      setContentDescription(R.id.notif_btn_prev, strings.notifActionPrevious)
      setContentDescription(R.id.notif_btn_next, strings.notifActionNext)
      prevIntent?.let { setOnClickPendingIntent(R.id.notif_btn_prev, it) }
      playPauseIntent?.let { setOnClickPendingIntent(R.id.notif_btn_play_pause, it) }
      nextIntent?.let { setOnClickPendingIntent(R.id.notif_btn_next, it) }
    }

    val expandedViews = RemoteViews(pkg, R.layout.notification_sonva_media_expanded).apply {
      setImageViewBitmap(R.id.notif_bg_art, bgExpanded)
      setTextViewText(R.id.notif_brand_name, "SONVA")
      setTextViewText(R.id.notif_status_pill, statusText)
      setTextViewText(R.id.notif_title, title)
      setTextViewText(R.id.notif_artist, artist)
      setImageViewBitmap(R.id.notif_play_pause_bg, playCircleBg)
      setImageViewResource(
        R.id.notif_btn_play_pause,
        if (isPlayingOrBuffering) R.drawable.ic_sonva_notif_pause else R.drawable.ic_sonva_notif_play,
      )
      setInt(R.id.notif_btn_play_pause, "setColorFilter", onAccentTint)
      setContentDescription(
        R.id.notif_btn_play_pause,
        if (isPlayingOrBuffering) strings.notifActionPause else strings.notifActionPlay,
      )
      setContentDescription(R.id.notif_btn_prev, strings.notifActionPrevious)
      setContentDescription(R.id.notif_btn_next, strings.notifActionNext)
      prevIntent?.let { setOnClickPendingIntent(R.id.notif_btn_prev, it) }
      playPauseIntent?.let { setOnClickPendingIntent(R.id.notif_btn_play_pause, it) }
      nextIntent?.let { setOnClickPendingIntent(R.id.notif_btn_next, it) }

      if (durationMs > 0L) {
        setViewVisibility(R.id.notif_progress_row, View.VISIBLE)
        setTextViewText(R.id.notif_elapsed, formatClock(positionMs))
        setTextViewText(R.id.notif_duration, formatClock(durationMs))
        setImageViewBitmap(R.id.notif_progress_bar_img, renderProgressBitmap(fraction, accent))
      } else {
        setViewVisibility(R.id.notif_progress_row, View.INVISIBLE)
      }

      if (isAudioSession) {
        setViewVisibility(R.id.notif_btn_favorite, View.VISIBLE)
        setViewVisibility(R.id.notif_btn_repeat, View.VISIBLE)
        setImageViewResource(
          R.id.notif_btn_favorite,
          if (isFavorite) R.drawable.ic_sonva_notif_heart_filled else R.drawable.ic_sonva_notif_heart_outline,
        )
        setInt(
          R.id.notif_btn_favorite,
          "setColorFilter",
          if (isFavorite) accent else 0xD8E2E8F0.toInt(),
        )
        setContentDescription(
          R.id.notif_btn_favorite,
          EchoNotificationLocalizer.favoriteActionLabel(isFavorite, language),
        )
        favIntent?.let { setOnClickPendingIntent(R.id.notif_btn_favorite, it) }

        val repeatIconRes = if (repeatMode == 1) {
          R.drawable.ic_sonva_notif_repeat_one
        } else {
          R.drawable.ic_sonva_notif_repeat
        }
        setImageViewResource(R.id.notif_btn_repeat, repeatIconRes)
        setInt(
          R.id.notif_btn_repeat,
          "setColorFilter",
          if (repeatMode > 0) accent else 0xD8E2E8F0.toInt(),
        )
        setContentDescription(
          R.id.notif_btn_repeat,
          EchoNotificationLocalizer.repeatActionLabel(repeatMode, language),
        )
        repeatIntent?.let { setOnClickPendingIntent(R.id.notif_btn_repeat, it) }
      } else {
        setViewVisibility(R.id.notif_btn_favorite, View.INVISIBLE)
        setViewVisibility(R.id.notif_btn_repeat, View.INVISIBLE)
      }
    }

    val channelId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      baseNotification.channelId ?: PlaybackService.CHANNEL_ID
    } else {
      PlaybackService.CHANNEL_ID
    }

    // Build without MediaStyle so EMUI 10 renders our full-bleed card cleanly without
    // hijacking the layout or injecting its broken black seekbar.
    // All standard extras & actions remain intact for accessibility, smartwatches, and tests.
    val extras = Bundle().apply {
      baseNotification.extras?.let { putAll(it) }
      putCharSequence(Notification.EXTRA_TITLE, title)
      putCharSequence(Notification.EXTRA_TEXT, artist)
      putCharSequence(Notification.EXTRA_SUB_TEXT, statusText)
      remove(Notification.EXTRA_TEMPLATE)
    }

    val rebuilt = NotificationCompat.Builder(context, channelId)
      .setSmallIcon(R.drawable.ic_notification)
      .setContentTitle(title)
      .setContentText(artist)
      .setSubText(statusText)
      .setColor(accent)
      .setColorized(false)
      .setShowWhen(false)
      .setOnlyAlertOnce(true)
      .setSilent(true)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .setOngoing(isPlayingOrBuffering)
      .setContentIntent(baseNotification.contentIntent)
      .setDeleteIntent(baseNotification.deleteIntent)
      .setCustomContentView(compactViews)
      .setCustomBigContentView(expandedViews)
      .addExtras(extras)

    baseNotification.actions?.forEach { action ->
      rebuilt.addAction(
        NotificationCompat.Action.Builder(action.icon, action.title, action.actionIntent).build()
      )
    }

    return rebuilt.build().apply {
      flags = baseNotification.flags
      if (isPlayingOrBuffering) {
        flags = flags or Notification.FLAG_ONGOING_EVENT or Notification.FLAG_NO_CLEAR
      }
    }
  }

  private fun findCommandPendingIntent(
    mediaSession: MediaSession,
    actionFactory: MediaNotification.ActionFactory,
    playerCommand: Int,
  ): PendingIntent? = runCatching {
    actionFactory.createMediaActionPendingIntent(mediaSession, playerCommand.toLong())
  }.getOrNull()

  private fun findCustomPendingIntent(
    mediaSession: MediaSession,
    mediaButtons: ImmutableList<CommandButton>,
    actionFactory: MediaNotification.ActionFactory,
    customAction: String,
  ): PendingIntent? {
    val btn = mediaButtons.firstOrNull { it.sessionCommand?.customAction == customAction } ?: return null
    return runCatching {
      actionFactory.createCustomActionFromCustomCommandButton(mediaSession, btn).actionIntent
    }.getOrNull()
  }

  private fun extractLargeIconBitmap(context: Context, notification: Notification): Bitmap? {
    val icon = notification.getLargeIcon() ?: return null
    return runCatching {
      val drawable = icon.loadDrawable(context) ?: return null
      val w = drawable.intrinsicWidth.coerceIn(1, 320)
      val h = drawable.intrinsicHeight.coerceIn(1, 320)
      val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
      val canvas = Canvas(bmp)
      drawable.setBounds(0, 0, w, h)
      drawable.draw(canvas)
      bmp
    }.getOrNull()
  }

  private fun getOrCreateFullBleedBackground(
    context: Context,
    source: Bitmap?,
    accent: Int,
    expanded: Boolean,
    isAudioSession: Boolean,
  ): Bitmap {
    val isPlaceholder = source == null || source.isRecycled
    val genId = if (isPlaceholder) -1 else source.generationId
    val pxCount = if (isPlaceholder) (if (isAudioSession) 1 else 2) else source.width * source.height

    synchronized(bgCacheLock) {
      if (
        genId == lastSourceGenId &&
        pxCount == lastSourceSize &&
        isPlaceholder == lastSourceIsPlaceholder &&
        accent == lastBgAccent
      ) {
        if (expanded && lastBgExpanded?.isRecycled == false) return lastBgExpanded!!
        if (!expanded && lastBgCompact?.isRecycled == false) return lastBgCompact!!
      }
    }

    val effectiveArt = if (!isPlaceholder) {
      source
    } else {
      val resId = if (isAudioSession) R.drawable.albume else R.drawable.circle_logo
      runCatching { BitmapFactory.decodeResource(context.resources, resId) }.getOrNull()
    }

    val h = if (expanded) BG_H_EXPANDED else BG_H_COMPACT
    val out = createFullBleedArtScrimBitmap(
      art = effectiveArt,
      width = BG_W,
      height = h,
      accent = accent,
      expanded = expanded,
    )

    synchronized(bgCacheLock) {
      if (
        genId != lastSourceGenId ||
        pxCount != lastSourceSize ||
        isPlaceholder != lastSourceIsPlaceholder ||
        accent != lastBgAccent
      ) {
        lastSourceGenId = genId
        lastSourceSize = pxCount
        lastSourceIsPlaceholder = isPlaceholder
        lastBgAccent = accent
        lastBgExpanded = null
        lastBgCompact = null
      }
      if (expanded) lastBgExpanded = out else lastBgCompact = out
    }
    return out
  }

  internal fun createFullBleedArtScrimBitmap(
    art: Bitmap?,
    width: Int,
    height: Int,
    accent: Int,
    expanded: Boolean,
  ): Bitmap {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)

    // Deep obsidian base color if no art or transparent art areas exist
    val darkAccent = ColorUtils.blendARGB(0xFF0E1117.toInt(), accent, 0.25f)
    canvas.drawColor(darkAccent)

    if (art != null && !art.isRecycled && art.width > 0 && art.height > 0) {
      val srcW = art.width.toFloat()
      val srcH = art.height.toFloat()
      val scale = maxOf(width / srcW, height / srcH)
      val drawW = srcW * scale
      val drawH = srcH * scale
      val dx = (width - drawW) / 2f
      // Bias crop slightly upward so faces/subjects on covers frame naturally
      val dy = (height - drawH) * 0.35f
      val artPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
      canvas.drawBitmap(art, null, RectF(dx, dy, dx + drawW, dy + drawH), artPaint)
    }

    // Soft uniform darkening wash keeps bright album covers balanced without hiding the photo
    canvas.drawColor(0x47090B10)

    // Smooth vertical gradient scrim matching One UI media card legibility
    val topAlpha = if (expanded) 0x6E else 0x80
    val midAlpha = if (expanded) 0x9E else 0xA8
    val botAlpha = if (expanded) 0xD8 else 0xB8
    val topColor = Color.argb(topAlpha, 9, 11, 17)
    val midColor = Color.argb(midAlpha, 10, 12, 18)
    val botColor = Color.argb(botAlpha, 7, 9, 14)

    val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      shader = LinearGradient(
        0f,
        0f,
        0f,
        height.toFloat(),
        intArrayOf(topColor, midColor, botColor),
        floatArrayOf(0f, 0.52f, 1f),
        Shader.TileMode.CLAMP,
      )
    }
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrimPaint)

    // Subtle accent tint glow in the corner for SONVA brand cohesion
    val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      shader = RadialGradient(
        width * 0.5f,
        height * 0.96f,
        width * 0.55f,
        ColorUtils.setAlphaComponent(accent, 42),
        Color.TRANSPARENT,
        Shader.TileMode.CLAMP,
      )
    }
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), glowPaint)

    return bmp
  }

  private fun getOrCreatePlayCircleBitmap(accent: Int): Bitmap {
    val existing = cachedPlayBg
    if (cachedPlayBgAccent == accent && existing != null && !existing.isRecycled) return existing

    val bmp = Bitmap.createBitmap(PLAY_BG_PX, PLAY_BG_PX, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val cx = PLAY_BG_PX / 2f
    val cy = PLAY_BG_PX / 2f

    // Subtle soft glow fits well inside bitmap bounds so edges are never clipped
    val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      shader = RadialGradient(
        cx,
        cy,
        cx,
        ColorUtils.setAlphaComponent(accent, 96),
        Color.TRANSPARENT,
        Shader.TileMode.CLAMP,
      )
    }
    canvas.drawCircle(cx, cy, cx, glowPaint)

    val topColor = ColorUtils.blendARGB(accent, Color.WHITE, 0.16f)
    val botColor = ColorUtils.blendARGB(accent, Color.BLACK, 0.14f)
    val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      shader = LinearGradient(0f, 14f, 0f, PLAY_BG_PX - 14f, topColor, botColor, Shader.TileMode.CLAMP)
    }
    canvas.drawCircle(cx, cy, cx * 0.78f, circlePaint)

    cachedPlayBgAccent = accent
    cachedPlayBg = bmp
    return bmp
  }

  internal fun renderProgressBitmap(fraction: Float, accent: Int): Bitmap {
    val clamped = fraction.coerceIn(0f, 1f)
    val bmp = Bitmap.createBitmap(PROGRESS_W, PROGRESS_H, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val midY = PROGRESS_H / 2f
    val trackTop = midY - 2.6f
    val trackBot = midY + 2.6f
    val trackPad = 4f
    val usableW = PROGRESS_W - trackPad * 2f

    val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x45FFFFFF }
    canvas.drawRoundRect(RectF(trackPad, trackTop, PROGRESS_W - trackPad, trackBot), 3f, 3f, trackPaint)

    val fillEnd = trackPad + usableW * clamped
    if (fillEnd > trackPad + 1f) {
      val fillGrad = LinearGradient(
        trackPad,
        0f,
        fillEnd,
        0f,
        ColorUtils.blendARGB(accent, Color.WHITE, 0.15f),
        accent,
        Shader.TileMode.CLAMP,
      )
      val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = fillGrad }
      canvas.drawRoundRect(RectF(trackPad, trackTop, fillEnd, trackBot), 3f, 3f, fillPaint)
    }

    val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    canvas.drawCircle(fillEnd.coerceIn(trackPad + 4f, PROGRESS_W - trackPad - 4f), midY, 4.4f, thumbPaint)
    return bmp
  }

  fun formatClock(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L)
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0L) {
      String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
      String.format(Locale.US, "%02d:%02d", mins, secs)
    }
  }
}

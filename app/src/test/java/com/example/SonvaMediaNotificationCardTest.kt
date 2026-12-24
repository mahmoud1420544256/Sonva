package com.example

import android.app.Notification
import android.content.Context
import android.os.Build
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaNotification
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.AppLanguage
import com.example.data.model.AudioTrack
import com.example.data.model.QueueSource
import com.example.playback.MediaEngineHolder
import com.example.playback.PlaybackService
import com.example.playback.SonvaMediaNotificationCardBuilder
import com.google.common.collect.ImmutableList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@OptIn(UnstableApi::class)
class SonvaMediaNotificationCardTest {

  private lateinit var context: Context

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    MediaEngineHolder.resetForTesting()
    MediaEngineHolder.prepareForAppLaunch(context)
    Shadows.shadowOf(Looper.getMainLooper()).idle()
  }

  @After
  fun tearDown() {
    MediaEngineHolder.resetForTesting()
  }

  @Test
  fun `shouldUseCustomCard targets Huawei ART-L29, Honor, and pre-Android 12 while keeping native Android 12+ on non-Huawei`() {
    // Huawei ART-L29 (EMUI 10 / Android 10)
    assertTrue(SonvaMediaNotificationCardBuilder.shouldUseCustomCard(sdkInt = 29, manufacturer = "HUAWEI", brand = "HUAWEI"))
    // Newer Huawei HarmonyOS / EMUI on API 31+
    assertTrue(SonvaMediaNotificationCardBuilder.shouldUseCustomCard(sdkInt = 31, manufacturer = "HUAWEI", brand = "HUAWEI"))
    // Honor devices
    assertTrue(SonvaMediaNotificationCardBuilder.shouldUseCustomCard(sdkInt = 33, manufacturer = "HONOR", brand = "HONOR"))
    // Any Android 11 and below
    assertTrue(SonvaMediaNotificationCardBuilder.shouldUseCustomCard(sdkInt = 30, manufacturer = "samsung", brand = "samsung"))
    // Modern Pixel / Samsung Android 12+ stays native
    assertFalse(SonvaMediaNotificationCardBuilder.shouldUseCustomCard(sdkInt = 33, manufacturer = "Google", brand = "google"))
    assertFalse(SonvaMediaNotificationCardBuilder.shouldUseCustomCard(sdkInt = 34, manufacturer = "samsung", brand = "samsung"))
  }

  @Test
  fun `applyCustomCard produces compact and expanded RemoteViews without MediaStyle template and preserves extras`() {
    val track = AudioTrack(
      id = "art-l29-1",
      uri = "content://media/external/audio/media/99",
      title = "لقاء العمالقة",
      artist = "فن بلادي TV",
      album = "SONVA",
      durationMs = 975_000L, // 16:15
    )
    MediaEngineHolder.loadQueue(listOf(track), QueueSource.ALL_SONGS, 0, autoPlay = false)
    val controller = Robolectric.buildService(PlaybackService::class.java).create().startCommand(0, 0)
    try {
      val service = controller.get()
      val session = service.getSessions().first()

      val baseNotif = NotificationCompat.Builder(context, PlaybackService.CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle("لقاء العمالقة")
        .setContentText("فن بلادي TV")
        .setSubText("قيد التشغيل الآن")
        .build()
        .apply {
          extras.putString(Notification.EXTRA_TEMPLATE, "android.app.Notification\$MediaStyle")
        }

      val dummyFactory = object : MediaNotification.ActionFactory {
        override fun createMediaAction(
          mediaSession: androidx.media3.session.MediaSession,
          icon: androidx.core.graphics.drawable.IconCompat,
          title: CharSequence,
          command: Int,
        ) = NotificationCompat.Action(R.drawable.ic_sonva_notif_play, title, null)

        override fun createCustomAction(
          mediaSession: androidx.media3.session.MediaSession,
          icon: androidx.core.graphics.drawable.IconCompat,
          title: CharSequence,
          customAction: String,
          extras: android.os.Bundle,
        ) = NotificationCompat.Action(R.drawable.ic_sonva_notif_heart_outline, title, null)

        override fun createCustomActionFromCustomCommandButton(
          mediaSession: androidx.media3.session.MediaSession,
          customCommandButton: androidx.media3.session.CommandButton,
        ) = NotificationCompat.Action(R.drawable.ic_sonva_notif_heart_outline, customCommandButton.displayName, null)

        override fun createMediaActionPendingIntent(
          mediaSession: androidx.media3.session.MediaSession,
          command: Long,
        ) = android.app.PendingIntent.getBroadcast(
          context,
          command.toInt(),
          android.content.Intent("test.action.$command"),
          android.app.PendingIntent.FLAG_IMMUTABLE,
        )
      }

      val custom = SonvaMediaNotificationCardBuilder.applyCustomCard(
        context = context,
        baseNotification = baseNotif,
        mediaSession = session,
        mediaButtons = ImmutableList.copyOf(session.mediaButtonPreferences),
        actionFactory = dummyFactory,
        language = AppLanguage.AR,
        accentColorArgb = 0xFFFF3B4BL,
        isAudioSession = true,
        isFavorite = true,
        repeatMode = 1,
      )

      assertNotNull(custom.contentView)
      assertNotNull(custom.bigContentView)
      assertEquals(R.layout.notification_sonva_media_compact, custom.contentView.layoutId)
      assertEquals(R.layout.notification_sonva_media_expanded, custom.bigContentView.layoutId)
      assertNull(custom.extras.getString(Notification.EXTRA_TEMPLATE))
      assertEquals("لقاء العمالقة", custom.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
      assertEquals("فن بلادي TV", custom.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())
      assertNotNull(custom.extras.getCharSequence(Notification.EXTRA_SUB_TEXT))
      assertEquals(0xFFFF3B4BL.toInt(), custom.color)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        assertEquals(PlaybackService.CHANNEL_ID, custom.channelId)
      }
    } finally {
      controller.destroy()
      Shadows.shadowOf(Looper.getMainLooper()).idle()
    }
  }

  @Test
  fun `formatClock and renderProgressBitmap handle edge values safely`() {
    assertEquals("00:00", SonvaMediaNotificationCardBuilder.formatClock(0L))
    assertEquals("03:45", SonvaMediaNotificationCardBuilder.formatClock(225_000L))
    assertEquals("16:15", SonvaMediaNotificationCardBuilder.formatClock(975_000L))
    assertEquals("1:02:03", SonvaMediaNotificationCardBuilder.formatClock(3_723_000L))

    val bmpZero = SonvaMediaNotificationCardBuilder.renderProgressBitmap(0f, 0xFFFF3B4BL.toInt())
    val bmpHalf = SonvaMediaNotificationCardBuilder.renderProgressBitmap(0.5f, 0xFFFF3B4BL.toInt())
    val bmpFull = SonvaMediaNotificationCardBuilder.renderProgressBitmap(1.5f, 0xFFFF3B4BL.toInt())
    assertTrue(bmpZero.width > 0 && bmpZero.height > 0)
    assertTrue(bmpHalf.width > 0 && bmpHalf.height > 0)
    assertTrue(bmpFull.width > 0 && bmpFull.height > 0)

    val art = android.graphics.Bitmap.createBitmap(100, 100, android.graphics.Bitmap.Config.ARGB_8888).apply {
      android.graphics.Canvas(this).drawColor(android.graphics.Color.CYAN)
    }
    val fullBleed = SonvaMediaNotificationCardBuilder.createFullBleedArtScrimBitmap(
      art = art,
      width = 400,
      height = 180,
      accent = 0xFFFF9D2EL.toInt(),
      expanded = true,
    )
    assertEquals(400, fullBleed.width)
    assertEquals(180, fullBleed.height)
    val fallbackBleed = SonvaMediaNotificationCardBuilder.createFullBleedArtScrimBitmap(
      art = null,
      width = 400,
      height = 88,
      accent = 0xFFFF9D2EL.toInt(),
      expanded = false,
    )
    assertEquals(400, fallbackBleed.width)
    assertEquals(88, fallbackBleed.height)
  }
}

package com.example

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import com.example.playback.EchoAdaptivePrefs
import com.example.playback.ExternalAudioResolver
import com.example.playback.ExternalVideoResolver
import com.example.playback.MediaEngineHolder
import com.example.playback.NewAudioNotificationHelper
import com.example.playback.SonvaAppStateTracker
import com.example.playback.events.SonvaDomainEvent
import com.example.playback.events.SonvaEventBus
import com.example.ui.SonvaApp
import com.example.ui.viewmodel.SonvaLibraryViewModel
import com.example.ui.viewmodel.SonvaPlayerViewModel

class MainActivity : ComponentActivity() {

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val isExternalVideoLaunch = savedInstanceState == null &&
      ExternalVideoResolver.isExternalVideoIntent(this, intent)
    val isExternalAudioLaunch = savedInstanceState == null &&
      !isExternalVideoLaunch &&
      ExternalAudioResolver.isExternalAudioIntent(intent)
    if (savedInstanceState == null) {
      requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
      handleEchoNotificationIntent(intent)
    }
    enableEdgeToEdge()
    MediaEngineHolder.prepareForAppLaunch(
      this,
      skipSessionRestore = isExternalAudioLaunch || isExternalVideoLaunch,
    )
    if (isExternalVideoLaunch) {
      handleExternalVideoIntent(intent)
    } else if (isExternalAudioLaunch) {
      handleExternalAudioIntent(intent)
    }
    setContent {
      SonvaApp()
    }
  }

  override fun onStart() {
    super.onStart()
    SonvaAppStateTracker.onActivityStarted()
  }

  override fun onStop() {
    SonvaAppStateTracker.onActivityStopped()
    super.onStop()
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleEchoNotificationIntent(intent)
    if (handleExternalVideoIntent(intent)) return
    handleExternalAudioIntent(intent)
  }

  private fun handleExternalVideoIntent(intent: Intent?): Boolean {
    val safeIntent = intent ?: return false
    if (!ExternalVideoResolver.isExternalVideoIntent(this, safeIntent)) return false
    if (safeIntent.getBooleanExtra(EXTRA_CONSUMED_EXTERNAL_VIDEO, false)) return true
    safeIntent.putExtra(EXTRA_CONSUMED_EXTERNAL_VIDEO, true)
    ExternalVideoResolver.preserveReadPermissionIfPersistable(this, safeIntent)
    ViewModelProvider(this)[SonvaPlayerViewModel::class.java].openExternalVideoIntent(safeIntent)
    return true
  }

  private fun handleExternalAudioIntent(intent: Intent?) {
    val safeIntent = intent ?: return
    if (!ExternalAudioResolver.isExternalAudioIntent(safeIntent)) return
    if (safeIntent.getBooleanExtra(EXTRA_CONSUMED_EXTERNAL_AUDIO, false)) return
    safeIntent.putExtra(EXTRA_CONSUMED_EXTERNAL_AUDIO, true)
    ExternalAudioResolver.preserveReadPermissionIfPersistable(this, safeIntent)
    val provider = ViewModelProvider(this)
    val libraryTracks = provider[SonvaLibraryViewModel::class.java].audioTracks.value
    provider[SonvaPlayerViewModel::class.java].openExternalAudioIntent(safeIntent, libraryTracks)
  }

  private companion object {
    const val EXTRA_CONSUMED_EXTERNAL_AUDIO = "com.example.extra.CONSUMED_EXTERNAL_AUDIO"
    const val EXTRA_CONSUMED_EXTERNAL_VIDEO = "com.example.extra.CONSUMED_EXTERNAL_VIDEO"
  }

  private fun handleEchoNotificationIntent(intent: Intent?) {
    if (intent?.getBooleanExtra(NewAudioNotificationHelper.EXTRA_FROM_ECHO_NOTIFICATION, false) == true) {
      intent.removeExtra(NewAudioNotificationHelper.EXTRA_FROM_ECHO_NOTIFICATION)
      if (EchoAdaptivePrefs.isLearningEnabled(this)) {
        EchoAdaptivePrefs.onNotificationOpened(this)
        SonvaEventBus.emit(SonvaDomainEvent.EchoNotificationInteraction(outcome = "opened"))
      }
    }
  }
}

package com.example.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicInteger

/**
 * Lightweight, zero-dependency tracker for SONVA UI foreground vs background/terminated state.
 *
 * Driven strictly by [com.example.MainActivity] `onStart()` / `onStop()` callbacks rather than
 * `ActivityManager.getMyMemoryState()`, so background foreground-service media playback is
 * correctly classified as background (UI not visible) for Echo vs Aura notification routing.
 *
 * In a freshly launched process (e.g., WorkManager waking up after termination or reboot),
 * [startedActivityCount] starts at 0 and [isForeground] is automatically `false`.
 */
object SonvaAppStateTracker {
  private val startedActivityCount = AtomicInteger(0)
  private val _isForegroundFlow = MutableStateFlow(false)
  val isForegroundFlow: StateFlow<Boolean> = _isForegroundFlow.asStateFlow()

  @Volatile
  private var foregroundOverrideForTesting: Boolean? = null

  val isForeground: Boolean
    get() = foregroundOverrideForTesting ?: _isForegroundFlow.value

  fun onActivityStarted() {
    val count = startedActivityCount.incrementAndGet()
    if (count > 0 && foregroundOverrideForTesting == null) {
      _isForegroundFlow.value = true
    }
  }

  fun onActivityStopped() {
    val count = startedActivityCount.decrementAndGet().coerceAtLeast(0)
    startedActivityCount.set(count)
    if (count == 0 && foregroundOverrideForTesting == null) {
      _isForegroundFlow.value = false
    }
  }

  internal fun setForegroundOverrideForTesting(override: Boolean?) {
    foregroundOverrideForTesting = override
    _isForegroundFlow.value = override ?: (startedActivityCount.get() > 0)
  }

  internal fun resetForTesting() {
    foregroundOverrideForTesting = null
    startedActivityCount.set(0)
    _isForegroundFlow.value = false
  }
}

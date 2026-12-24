package com.example.data.aura

import androidx.compose.runtime.Immutable
import com.example.data.model.AudioTrack
import com.example.data.model.VideoItem

/**
 * Status lifecycle for a newly discovered audio file shared between Echo and Aura.
 * Stored locally in `AuraDatabase` (`new_audio_discoveries` table).
 */
object NewAudioDiscoveryStatus {
  const val PENDING = "PENDING"
  const val SNOOZED = "SNOOZED"
  const val PLAYED = "PLAYED"
  const val DISMISSED = "DISMISSED"
}

enum class AuraHubItemKind {
  NEW_AUDIO_ARRIVAL,
  NEW_AUDIO_REMINDER,
  AUDIO_SUGGESTION,
  VIDEO_PICK,
}

/**
 * Single validated, executable item rendered inside the unified Home Aura greeting hub dropdown.
 * Guarantees no empty, unplayable, hidden-vault, or duplicate items ever reach the UI.
 */
@Immutable
data class AuraHubItem(
  val key: String,
  val kind: AuraHubItemKind,
  val trackIds: List<String> = emptyList(),
  val videoId: String? = null,
  val suggestion: AuraSuggestion? = null,
  val videoRecommendation: AuraVideoRecommendation? = null,
  val primaryTitle: String = "",
  val primaryArtist: String = "",
  val discoveryKeys: List<String> = emptyList(),
  val itemCount: Int = 1,
)

/**
 * Pure assembler that combines:
 * 1. Valid foreground new-audio arrivals & delayed unlistened-track reminders from `new_audio_discoveries`
 * 2. Valid executable suggestions produced by the existing Aura engine (without altering its weights/rules)
 * 3. Valid accessible non-Hidden-Vault video picks from Aura
 *
 * Strictly enforces:
 * - No empty or unplayable items (all track IDs / video IDs validated against live library snapshots).
 * - No Hidden Vault videos.
 * - Grouping of multiple eligible new-audio arrivals or reminders into a single clean item per bucket.
 * - No duplicate items or overlapping video/key entries.
 */
object AuraHubAssembler {

  /** Delay before Aura may gently remind the user about an unlistened track that Echo already notified about. */
  const val ECHO_TO_AURA_REMINDER_DELAY_MS: Long = 6L * 60L * 60L * 1_000L // 6 hours

  /** Delay before an unplayed foreground arrival transitions into a gentle "haven't listened yet" reminder. */
  const val FOREGROUND_ARRIVAL_TO_REMINDER_DELAY_MS: Long = 6L * 60L * 60L * 1_000L // 6 hours

  /** Progressive snooze base duration when the user dismisses a new-audio reminder once. */
  const val DISMISS_SNOOZE_BASE_MS: Long = 24L * 60L * 60L * 1_000L // 24 hours
  const val DISMISS_SNOOZE_MAX_MS: Long = 7L * 24L * 60L * 60L * 1_000L // 7 days

  /** After this many explicit dismissals, permanently stop reminding about that specific track. */
  const val MAX_DISMISSALS_PER_TRACK: Int = 2

  /** Cooldown before showing an ignored (dropdown opened/closed without acting) reminder again. */
  const val IGNORED_COOLDOWN_MS: Long = 12L * 60L * 60L * 1_000L // 12 hours

  fun nextSnoozeDurationMs(dismissCountAfterThis: Int): Long {
    val shift = (dismissCountAfterThis - 1).coerceIn(0, 4)
    return (DISMISS_SNOOZE_BASE_MS shl shift).coerceAtMost(DISMISS_SNOOZE_MAX_MS)
  }

  fun assemble(
    discoveries: List<NewAudioDiscoveryEntity>,
    suggestions: List<AuraSuggestion>,
    videoRecommendations: List<AuraVideoRecommendation>,
    allTracks: List<AudioTrack>,
    visibleVideos: List<VideoItem>,
    hiddenVideoIds: Set<String> = emptySet(),
    learningEnabled: Boolean = true,
    nowMs: Long = System.currentTimeMillis(),
  ): List<AuraHubItem> {
    if (!learningEnabled) return emptyList()

    val trackById = allTracks.associateBy { it.id }
    val videoById = visibleVideos.associateBy { it.id }
    val seenKeys = HashSet<String>()
    val items = ArrayList<AuraHubItem>()

    // 1. New audio arrivals (discovered in foreground, never notified by Echo) & delayed reminders
    val activeDiscoveries = discoveries
      .filter { row ->
        val liveTrack = trackById[row.trackId] ?: return@filter false
        if (row.status == NewAudioDiscoveryStatus.PLAYED || row.status == NewAudioDiscoveryStatus.DISMISSED) {
          return@filter false
        }
        // Respect snooze/cooldown timestamp for snoozed or already-notified items
        if (row.status == NewAudioDiscoveryStatus.SNOOZED && row.nextEligibleReminderAtMs > nowMs) {
          return@filter false
        }
        liveTrack.id.isNotBlank()
      }
      .distinctBy { it.trackKey }
      .sortedByDescending { it.discoveredAtMs }

    val foregroundArrivals = ArrayList<NewAudioDiscoveryEntity>()
    val delayedReminders = ArrayList<NewAudioDiscoveryEntity>()

    for (row in activeDiscoveries) {
      val wasNotifiedByEcho = row.echoNotifiedAtMs > 0L
      val isDueForReminder = row.nextEligibleReminderAtMs <= nowMs
      when {
        // Fresh foreground arrival: Echo intentionally stayed silent, so Aura owns displaying it now.
        !wasNotifiedByEcho && row.auraSurfacedAtMs == 0L && (nowMs - row.discoveredAtMs) < FOREGROUND_ARRIVAL_TO_REMINDER_DELAY_MS -> {
          foregroundArrivals += row
        }
        // Already discovered in foreground & still within arrival window (not yet snoozed/dismissed).
        !wasNotifiedByEcho && row.status == NewAudioDiscoveryStatus.PENDING &&
          (nowMs - row.discoveredAtMs) < FOREGROUND_ARRIVAL_TO_REMINDER_DELAY_MS &&
          row.nextEligibleReminderAtMs <= nowMs -> {
          foregroundArrivals += row
        }
        // Delayed gentle reminder (either Echo notified earlier and delay elapsed, or foreground arrival aged out).
        isDueForReminder -> {
          delayedReminders += row
        }
      }
    }

    if (foregroundArrivals.isNotEmpty()) {
      val lead = foregroundArrivals.first()
      val leadTrack = trackById[lead.trackId]
      val targetIds = foregroundArrivals.map { it.trackId }.distinct()
      val discKeys = foregroundArrivals.map { it.trackKey }.distinct()
      val itemKey = "new_arrival_${discKeys.sorted().joinToString(",").hashCode()}"
      if (targetIds.isNotEmpty() && seenKeys.add(itemKey)) {
        items += AuraHubItem(
          key = itemKey,
          kind = AuraHubItemKind.NEW_AUDIO_ARRIVAL,
          trackIds = targetIds,
          primaryTitle = leadTrack?.displayTitle?.takeIf { it.isNotBlank() } ?: lead.title,
          primaryArtist = leadTrack?.displayArtist?.takeIf { it.isNotBlank() } ?: lead.artist,
          discoveryKeys = discKeys,
          itemCount = targetIds.size,
        )
      }
    }

    val arrivalTrackIds = foregroundArrivals.map { it.trackId }.toSet()
    val filteredReminders = delayedReminders.filterNot { it.trackId in arrivalTrackIds }
    if (filteredReminders.isNotEmpty()) {
      val lead = filteredReminders.first()
      val leadTrack = trackById[lead.trackId]
      val targetIds = filteredReminders.map { it.trackId }.distinct()
      val discKeys = filteredReminders.map { it.trackKey }.distinct()
      val itemKey = "new_reminder_${discKeys.sorted().joinToString(",").hashCode()}"
      if (targetIds.isNotEmpty() && seenKeys.add(itemKey)) {
        items += AuraHubItem(
          key = itemKey,
          kind = AuraHubItemKind.NEW_AUDIO_REMINDER,
          trackIds = targetIds,
          primaryTitle = leadTrack?.displayTitle?.takeIf { it.isNotBlank() } ?: lead.title,
          primaryArtist = leadTrack?.displayArtist?.takeIf { it.isNotBlank() } ?: lead.artist,
          discoveryKeys = discKeys,
          itemCount = targetIds.size,
        )
      }
    }

    // 2. Valid executable Aura audio/sound suggestions (deduplicated, never empty)
    for (sug in suggestions) {
      if (sug.key.isBlank() || !seenKeys.add(sug.key)) continue
      val validTracks = sug.targetTrackIds.filter { trackById.containsKey(it) }.distinct()
      val isExecutable = when (sug.kind) {
        AuraSuggestionKind.SOUND_PROFILE_MATCH -> sug.targetProfileId != null
        AuraSuggestionKind.ARTIST_FOCUS -> !sug.targetArtist.isNullOrBlank() || validTracks.isNotEmpty()
        AuraSuggestionKind.CONTEXTUAL_TIME_MIX,
        AuraSuggestionKind.EMERGING_TASTE_MIX,
        AuraSuggestionKind.CONTROLLED_DISCOVERY -> validTracks.isNotEmpty()
      }
      if (!isExecutable) continue
      items += AuraHubItem(
        key = sug.key,
        kind = AuraHubItemKind.AUDIO_SUGGESTION,
        trackIds = validTracks,
        suggestion = sug.copy(targetTrackIds = validTracks),
        primaryTitle = sug.targetProfileName ?: sug.targetArtist.orEmpty(),
        itemCount = validTracks.size.coerceAtLeast(1),
      )
    }

    // 3. Valid accessible non-Hidden-Vault Aura video picks (deduplicated by videoId & key)
    val seenVideoIds = HashSet<String>()
    for (rec in videoRecommendations) {
      if (rec.videoId.isBlank() || rec.videoId in hiddenVideoIds) continue
      val liveVideo = videoById[rec.videoId] ?: continue
      if (!liveVideo.isAccessible) continue
      if (!seenVideoIds.add(rec.videoId)) continue
      val key = rec.key.ifBlank { "video_rec_${rec.videoId}" }
      if (!seenKeys.add(key)) continue
      items += AuraHubItem(
        key = key,
        kind = AuraHubItemKind.VIDEO_PICK,
        videoId = liveVideo.id,
        videoRecommendation = rec,
        primaryTitle = liveVideo.displayTitle.ifBlank { rec.title },
        itemCount = 1,
      )
    }

    return items
  }
}

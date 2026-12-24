package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.aura.AuraHubItem
import com.example.data.aura.AuraHubItemKind
import com.example.data.aura.AuraSuggestionKind
import com.example.data.aura.AuraTimeBucket
import com.example.ui.components.AuraAnimatedEmoji
import com.example.ui.components.AuraAppEvent
import com.example.ui.components.AuraExpressionController
import com.example.ui.components.rememberAuraExpressionController
import com.example.ui.i18n.LocalSonvaStrings
import com.example.ui.i18n.SonvaStrings
import com.example.ui.i18n.auraHub
import com.example.ui.theme.LocalSonvaGlass
import java.util.Locale

private enum class AuraHubSlotState {
  GREETING,
  AURA_EXPRESSION,
  HUB_INDICATOR,
}

/**
 * Aura-owned greeting region inside [com.example.ui.components.SonvaBrandHeader] on HomeScreen.
 *
 * Uses ONE shared fixed-height (`48.dp`) slot so the personal greeting and Aura NEVER appear
 * at the same time and swapping between them never causes any layout jump:
 * - [AuraHubSlotState.GREETING]: Idle state — personal greeting alone; Aura is completely unmounted.
 * - [AuraHubSlotState.AURA_EXPRESSION]: Active non-list event or empty dropdown open — greeting is
 *   temporarily hidden and Aura occupies the exact same position with the event's expression.
 * - [AuraHubSlotState.HUB_INDICATOR]: Active validated suggestions — frameless floating Aura robot
 *   alone with a subtle corner count dot (no name text on Home); name appears inside the dropdown.
 *
 * Suggestion consumption:
 * - Selecting a card launches playback and removes ONLY that card once playback starts successfully.
 * - The suggestions dropdown remains open so remaining cards stay accessible in their original order.
 * - When returning from the music or video player (`playbackReturnTick`): if the last card was
 *   consumed and no new suggestions arrived, the dropdown closes smoothly back to Home; if new
 *   suggestions appeared during playback, the dropdown remains open displaying them.
 */
@Composable
internal fun RowScope.AuraGreetingHub(
  greetingText: String?,
  hubItems: List<AuraHubItem>,
  onAcceptItem: (AuraHubItem) -> Unit,
  onDismissItem: (AuraHubItem) -> Unit,
  onDropdownOpened: (List<AuraHubItem>) -> Unit,
  onDropdownDismissedWithoutAction: (List<AuraHubItem>) -> Unit,
  onOpenAuraProfile: () -> Unit,
  onAcceptItemWithResult: ((AuraHubItem) -> Boolean)? = null,
  playbackReturnTick: Int = 0,
  expressionController: AuraExpressionController = rememberAuraExpressionController(),
) {
  val strings = LocalSonvaStrings.current
  val glass = LocalSonvaGlass.current
  val accent = MaterialTheme.colorScheme.primary
  var expanded by remember { mutableStateOf(false) }
  var actedDuringOpen by remember { mutableStateOf(false) }
  var awaitingReturnFromPlayback by remember { mutableStateOf(false) }
  var consumedKeys by remember { mutableStateOf(emptySet<String>()) }
  var auraInteractionTrigger by remember { mutableIntStateOf(0) }

  val visibleHubItems = remember(hubItems, consumedKeys) {
    hubItems.filterNot { it.key in consumedKeys }
  }

  val hasSuggestions = visibleHubItems.isNotEmpty()

  LaunchedEffect(visibleHubItems, expanded) {
    expressionController.syncContext(hubItems = visibleHubItems, dropdownExpanded = expanded)
  }

  // Close empty dropdown automatically ONLY when not awaiting return from a launched playback.
  LaunchedEffect(visibleHubItems.isEmpty(), awaitingReturnFromPlayback) {
    if (visibleHubItems.isEmpty() && expanded && !awaitingReturnFromPlayback && actedDuringOpen) {
      expanded = false
    }
  }

  // Handle explicit return from music or video player after consuming a suggestion card.
  LaunchedEffect(playbackReturnTick) {
    if (playbackReturnTick > 0 && awaitingReturnFromPlayback) {
      awaitingReturnFromPlayback = false
      if (visibleHubItems.isEmpty()) {
        expanded = false
        expressionController.clearTransient()
      }
    }
  }

  val activeExpression = expressionController.currentExpression
  val slotState = when {
    hasSuggestions -> AuraHubSlotState.HUB_INDICATOR
    expressionController.isPresent -> AuraHubSlotState.AURA_EXPRESSION
    else -> AuraHubSlotState.GREETING
  }

  val toggleDropdown: () -> Unit = {
    auraInteractionTrigger++
    val next = !expanded
    expanded = next
    if (next) {
      actedDuringOpen = false
      awaitingReturnFromPlayback = false
      expressionController.trigger(AuraAppEvent.DropdownOpened, durationMsOverride = 0L)
      if (hasSuggestions) {
        onDropdownOpened(visibleHubItems)
      }
    } else {
      awaitingReturnFromPlayback = false
      expressionController.clearTransient()
      if (!actedDuringOpen && hasSuggestions) {
        onDropdownDismissedWithoutAction(visibleHubItems)
      }
    }
  }

  val contentLayoutDirection = if (strings.isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr

  // Single fixed-height shared slot — zero vertical jump when alternating between greeting & Aura.
  Box(
    modifier = Modifier
      .weight(1f, fill = true)
      .height(48.dp),
    contentAlignment = Alignment.Center,
  ) {
    CompositionLocalProvider(LocalLayoutDirection provides contentLayoutDirection) {
      AnimatedContent(
        targetState = slotState,
        transitionSpec = {
          (fadeIn(tween(200)) togetherWith fadeOut(tween(160)))
            .using(SizeTransform(clip = false))
        },
        label = "aura_greeting_single_slot",
      ) { state ->
        when (state) {
          AuraHubSlotState.GREETING -> {
            if (!greetingText.isNullOrBlank()) {
              Text(
                text = greetingText,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = glass.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                  .clip(RoundedCornerShape(999.dp))
                  .minimumInteractiveComponentSize()
                  .clickable(onClick = toggleDropdown)
                  .padding(horizontal = 6.dp, vertical = 2.dp)
                  .testTag("header_greeting_text"),
              )
            } else {
              Box(modifier = Modifier.size(48.dp))
            }
          }

          AuraHubSlotState.AURA_EXPRESSION -> {
            Box(
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .clickable(
                  interactionSource = remember { MutableInteractionSource() },
                  indication = null,
                  onClick = toggleDropdown,
                )
                .testTag("aura_emoji_trigger"),
              contentAlignment = Alignment.Center,
            ) {
              AuraAnimatedEmoji(
                size = 38.dp,
                expression = activeExpression,
                interactionTrigger = auraInteractionTrigger,
                contentDescription = strings.auraHub.headerTitle,
              )
            }
          }

          AuraHubSlotState.HUB_INDICATOR -> {
            // Frameless floating Aura robot only — no name, pill, card, border, or clip on Home.
            // Aura's name is shown inside the dropdown menu header when opened.
            Box(
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .clickable(
                  interactionSource = remember { MutableInteractionSource() },
                  indication = null,
                  onClick = toggleDropdown,
                )
                .testTag("aura_hub_indicator"),
              contentAlignment = Alignment.Center,
            ) {
              Box(contentAlignment = Alignment.Center) {
                AuraAnimatedEmoji(
                  size = 38.dp,
                  expression = activeExpression,
                  interactionTrigger = auraInteractionTrigger,
                  contentDescription = strings.auraHub.headerTitle,
                )
                Box(
                  modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 6.dp, y = (-4).dp)
                    .size(16.dp)
                    .background(accent, CircleShape),
                  contentAlignment = Alignment.Center,
                ) {
                  Text(
                    text = visibleHubItems.size.coerceAtMost(9).toString(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary,
                    maxLines = 1,
                  )
                }
              }
            }
          }
        }
      }
    }

    DropdownMenu(
      expanded = expanded,
      onDismissRequest = {
        expanded = false
        awaitingReturnFromPlayback = false
        expressionController.clearTransient()
        if (!actedDuringOpen && hasSuggestions) {
          onDropdownDismissedWithoutAction(visibleHubItems)
        }
      },
      offset = DpOffset(x = 0.dp, y = 4.dp),
      containerColor = glass.cardElevatedFill,
      shape = RoundedCornerShape(20.dp),
      border = BorderStroke(1.dp, glass.cardBorder),
      modifier = Modifier
        .widthIn(min = 276.dp, max = 336.dp)
        .testTag("aura_hub_dropdown"),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = strings.auraHub.headerTitle,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = glass.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        IconButton(
          onClick = {
            expanded = false
            awaitingReturnFromPlayback = false
            expressionController.clearTransient()
            if (!actedDuringOpen && hasSuggestions) {
              onDropdownDismissedWithoutAction(visibleHubItems)
            }
          },
          modifier = Modifier.testTag("aura_hub_close_btn"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = strings.auraDismissBtn,
            tint = glass.textSecondary,
            modifier = Modifier.size(18.dp),
          )
        }
      }

      HorizontalDivider(color = glass.cardBorder.copy(alpha = 0.6f))

      if (visibleHubItems.isEmpty()) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag("aura_hub_empty_state"),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(
            text = if (strings.isArabic) {
              "لا توجد اقتراحات تشغيل حالياً"
            } else {
              "No playback suggestions right now"
            },
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = glass.textPrimary,
          )
          Text(
            text = if (strings.isArabic) {
              "أتابع ذوقك لأقترح لك الأنسب فور توفره."
            } else {
              "I'm learning your taste to surface the best picks."
            },
            style = MaterialTheme.typography.bodySmall,
            color = glass.textSecondary,
          )
        }
      } else {
        visibleHubItems.forEachIndexed { index, item ->
          AuraHubDropdownRow(
            item = item,
            strings = strings,
            accent = accent,
            textPrimary = glass.textPrimary,
            textSecondary = glass.textSecondary,
            onPlay = {
              val started = if (onAcceptItemWithResult != null) {
                onAcceptItemWithResult(item)
              } else {
                onAcceptItem(item)
                true
              }
              if (started) {
                actedDuringOpen = true
                awaitingReturnFromPlayback = true
                consumedKeys = consumedKeys + item.key
                expressionController.trigger(AuraAppEvent.SuggestionAccepted)
                // Keep dropdown open so remaining items stay visible and last-item return flow works.
              }
            },
            onDismiss = {
              actedDuringOpen = true
              consumedKeys = consumedKeys + item.key
              expressionController.trigger(AuraAppEvent.SuggestionDismissed)
              onDismissItem(item)
            },
          )
          if (index < visibleHubItems.lastIndex) {
            HorizontalDivider(
              color = glass.cardBorder.copy(alpha = 0.35f),
              modifier = Modifier.padding(horizontal = 14.dp),
            )
          }
        }
      }

      HorizontalDivider(color = glass.cardBorder.copy(alpha = 0.6f))

      Box(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 8.dp, vertical = 2.dp),
        contentAlignment = Alignment.CenterEnd,
      ) {
        TextButton(
          onClick = {
            actedDuringOpen = true
            expanded = false
            awaitingReturnFromPlayback = false
            expressionController.clearTransient()
            onOpenAuraProfile()
          },
          modifier = Modifier.testTag("aura_hub_open_profile_btn"),
        ) {
          Text(
            text = strings.auraHub.openProfileBtn,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = accent,
          )
        }
      }
    }
  }
}

private data class HubRowDisplay(
  val typeLabel: String,
  val title: String,
  val body: String,
  val icon: ImageVector,
)

@Composable
private fun AuraHubDropdownRow(
  item: AuraHubItem,
  strings: SonvaStrings,
  accent: Color,
  textPrimary: Color,
  textSecondary: Color,
  onPlay: () -> Unit,
  onDismiss: () -> Unit,
) {
  val display = resolveHubDisplay(item, strings)

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onPlay)
      .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)
      .testTag("aura_hub_item_${item.key}"),
    verticalAlignment = Alignment.Top,
  ) {
    Surface(
      shape = RoundedCornerShape(12.dp),
      color = accent.copy(alpha = 0.16f),
      modifier = Modifier
        .padding(top = 2.dp)
        .size(38.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = display.icon,
          contentDescription = display.typeLabel,
          tint = accent,
          modifier = Modifier.size(20.dp),
        )
      }
    }

    Spacer(Modifier.width(10.dp))

    Column(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(6.dp),
          color = accent.copy(alpha = 0.14f),
        ) {
          Text(
            text = display.typeLabel,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = accent,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
          )
        }
        if (item.kind == AuraHubItemKind.NEW_AUDIO_REMINDER || item.kind == AuraHubItemKind.NEW_AUDIO_ARRIVAL) {
          if (item.itemCount > 1) {
            Text(
              text = "${item.itemCount}",
              style = MaterialTheme.typography.labelSmall,
              color = textSecondary,
            )
          }
        }
      }

      Text(
        text = display.title,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        color = textPrimary,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )

      if (display.body.isNotBlank()) {
        Text(
          text = display.body,
          style = MaterialTheme.typography.bodySmall,
          color = textSecondary,
          maxLines = 4,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.padding(top = 2.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.PlayArrow,
          contentDescription = null,
          tint = accent,
          modifier = Modifier.size(16.dp),
        )
        Text(
          text = strings.auraHub.playNowBtn,
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.Bold,
          color = accent,
        )
      }
    }

    IconButton(
      onClick = onDismiss,
      modifier = Modifier.testTag("aura_hub_dismiss_${item.key}"),
    ) {
      Icon(
        imageVector = Icons.Rounded.Close,
        contentDescription = strings.auraDismissBtn,
        tint = textSecondary,
        modifier = Modifier.size(18.dp),
      )
    }
  }
}

private fun resolveHubDisplay(item: AuraHubItem, strings: SonvaStrings): HubRowDisplay {
  val hub = strings.auraHub
  return when (item.kind) {
    AuraHubItemKind.NEW_AUDIO_ARRIVAL -> {
      val typeLabel = if (item.itemCount > 1) {
        String.format(Locale.getDefault(), hub.typeNewArrivalsFmt, item.itemCount)
      } else {
        hub.typeNewArrival
      }
      val body = if (item.itemCount > 1) {
        String.format(Locale.getDefault(), hub.newArrivalGroupBodyFmt, item.itemCount, item.primaryTitle)
      } else {
        String.format(Locale.getDefault(), hub.newArrivalSingleBodyFmt, item.primaryTitle)
      }
      HubRowDisplay(
        typeLabel = typeLabel,
        title = item.primaryTitle.ifBlank { typeLabel },
        body = body,
        icon = Icons.Rounded.MusicNote,
      )
    }

    AuraHubItemKind.NEW_AUDIO_REMINDER -> {
      val body = if (item.itemCount > 1) {
        String.format(Locale.getDefault(), hub.reminderGroupBodyFmt, item.itemCount)
      } else {
        hub.reminderSingleBody
      }
      HubRowDisplay(
        typeLabel = hub.typeReminder,
        title = if (item.itemCount > 1) {
          "${item.primaryTitle} (+${item.itemCount - 1})"
        } else {
          item.primaryTitle.ifBlank { hub.typeMusic }
        },
        body = body,
        icon = Icons.Rounded.NotificationsActive,
      )
    }

    AuraHubItemKind.VIDEO_PICK -> {
      val rec = item.videoRecommendation
      val reason = if (rec != null) {
        if (rec.isRewatchPattern) {
          String.format(Locale.getDefault(), strings.auraVideoRewatchReason, rec.evidenceCount, rec.confidencePercent)
        } else {
          String.format(Locale.getDefault(), strings.auraVideoResumeReason, rec.evidenceCount)
        }
      } else {
        ""
      }
      HubRowDisplay(
        typeLabel = hub.typeVideo,
        title = item.primaryTitle.ifBlank { hub.typeVideo },
        body = reason,
        icon = Icons.Rounded.VideoLibrary,
      )
    }

    AuraHubItemKind.AUDIO_SUGGESTION -> {
      val sug = item.suggestion
      when (sug?.kind) {
        AuraSuggestionKind.CONTEXTUAL_TIME_MIX -> {
          val bucket = when (sug.timeBucket ?: AuraTimeBucket.EVENING) {
            AuraTimeBucket.MORNING -> strings.auraBucketMorning
            AuraTimeBucket.AFTERNOON -> strings.auraBucketAfternoon
            AuraTimeBucket.EVENING -> strings.auraBucketEvening
            AuraTimeBucket.NIGHT -> strings.auraBucketNight
          }
          HubRowDisplay(
            typeLabel = hub.typeMusic,
            title = String.format(Locale.getDefault(), strings.auraTimeMixTitleFmt, bucket),
            body = String.format(Locale.getDefault(), strings.auraTimeMixReasonFmt, sug.evidenceCount, sug.confidencePercent),
            icon = Icons.Rounded.LibraryMusic,
          )
        }

        AuraSuggestionKind.SOUND_PROFILE_MATCH -> {
          HubRowDisplay(
            typeLabel = hub.typeSound,
            title = String.format(Locale.getDefault(), strings.auraProfileMatchTitleFmt, sug.targetProfileName.orEmpty()),
            body = String.format(Locale.getDefault(), strings.auraProfileMatchReasonFmt, sug.evidenceCount, sug.confidencePercent),
            icon = Icons.Rounded.GraphicEq,
          )
        }

        AuraSuggestionKind.ARTIST_FOCUS -> {
          HubRowDisplay(
            typeLabel = hub.typeMusic,
            title = String.format(Locale.getDefault(), strings.auraArtistFocusTitleFmt, sug.targetArtist.orEmpty()),
            body = String.format(Locale.getDefault(), strings.auraArtistFocusReasonFmt, sug.evidenceCount, sug.confidencePercent),
            icon = Icons.Rounded.MusicNote,
          )
        }

        AuraSuggestionKind.EMERGING_TASTE_MIX -> {
          HubRowDisplay(
            typeLabel = hub.typeMusic,
            title = String.format(Locale.getDefault(), strings.auraEmergingMixTitleFmt, sug.targetArtist.orEmpty()),
            body = String.format(Locale.getDefault(), strings.auraEmergingMixReasonFmt, sug.evidenceCount, sug.confidencePercent),
            icon = Icons.Rounded.LibraryMusic,
          )
        }

        AuraSuggestionKind.CONTROLLED_DISCOVERY -> {
          HubRowDisplay(
            typeLabel = hub.typeMusic,
            title = String.format(Locale.getDefault(), strings.auraDiscoveryMixTitleFmt, sug.targetArtist.orEmpty()),
            body = String.format(Locale.getDefault(), strings.auraDiscoveryMixReasonFmt, sug.evidenceCount, sug.confidencePercent),
            icon = Icons.Rounded.LibraryMusic,
          )
        }

        null -> HubRowDisplay(
          typeLabel = hub.typeMusic,
          title = item.primaryTitle,
          body = "",
          icon = Icons.Rounded.MusicNote,
        )
      }
    }
  }
}

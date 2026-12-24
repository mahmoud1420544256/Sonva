package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.aura.AuraHomeInsight
import com.example.data.aura.AuraHubItem
import com.example.data.aura.AuraHubItemKind
import com.example.data.aura.AuraSuggestion
import com.example.data.aura.AuraVideoRecommendation
import com.example.data.model.AmbiguousVideoMatch
import com.example.data.model.AudioTrack
import com.example.data.model.PlaybackSnapshot
import com.example.data.model.PlaylistSummary
import com.example.data.model.QueueSource
import com.example.data.model.SonvaThemeMode
import com.example.data.model.TrackMetadataEditRequest
import com.example.data.model.TrackSortOrder
import com.example.data.model.VideoAccessState
import com.example.data.model.VideoItem
import com.example.data.model.VideoSortField
import com.example.data.model.VideoSortSpec
import com.example.data.model.VideoViewMode
import com.example.ui.components.MiniPlayer
import com.example.ui.components.SonvaActionPillShape
import com.example.ui.components.SonvaBrandHeader
import com.example.ui.components.rememberSonvaBevelGlassStyle
import com.example.ui.components.rememberSonvaConcaveAccentContentTint
import com.example.ui.components.sonvaConcaveAccentPill
import com.example.ui.i18n.LocalSonvaStrings
import com.example.ui.theme.LocalSonvaGlass
import com.example.ui.viewmodel.CustomOrderCommitResult
import com.example.ui.viewmodel.VideoOrderCommitResult

@Composable
fun HomeScreen(
  userName: String,
  allTracks: List<AudioTrack>,
  filteredTracks: List<AudioTrack>,
  artists: List<Pair<String, List<AudioTrack>>>,
  customPlaylists: List<PlaylistSummary>,
  favoriteIds: Set<String>,
  favoriteTracks: List<AudioTrack>,
  mostPlayedTracks: List<AudioTrack>,
  recentlyPlayedTracks: List<AudioTrack>,
  videos: List<VideoItem>,
  audioQuery: String,
  videoQuery: String,
  sortOrder: TrackSortOrder,
  hasMediaPermission: Boolean,
  playbackState: PlaybackSnapshot,
  onGrantPermission: () -> Unit,
  onAudioQueryChange: (String) -> Unit,
  onVideoQueryChange: (String) -> Unit,
  onSortOrderChange: (TrackSortOrder) -> Unit,
  onMoveTrack: (Int, Int) -> Unit = { _, _ -> },
  onPlayQueue: (List<AudioTrack>, Int) -> Unit,
  onShuffleAll: (List<AudioTrack>) -> Unit,
  onPlayNext: (AudioTrack) -> Unit = {},
  onAddToQueue: (AudioTrack) -> Unit = {},
  onToggleFavorite: (String) -> Unit,
  onCreatePlaylist: (String) -> Unit,
  onRenamePlaylist: (String, String) -> Unit,
  onDeletePlaylist: (String) -> Unit,
  onAddTrackToPlaylist: (String, String) -> Unit,
  onOpenArtist: (String) -> Unit,
  onOpenPlaylist: (String, Boolean) -> Unit,
  onOpenVideo: (VideoItem) -> Unit,
  onOpenFullPlayer: () -> Unit,
  onOpenLyrics: (String) -> Unit,
  onOpenEqualizer: () -> Unit,
  onOpenCutter: (String) -> Unit,
  onOpenSettings: () -> Unit,
  onMiniPlayPause: () -> Unit,
  onMiniNext: () -> Unit,
  onMiniPrevious: () -> Unit,
  reorderHintShown: Boolean = true,
  onMarkReorderHintShown: () -> Unit = {},
  onMoveTrackOptimistically: ((Int, Int) -> List<String>?)? = null,
  onCancelReorder: () -> Unit = {},
  onCommitReorder: (suspend (movedTrackId: String, finalOrderedIds: List<String>) -> CustomOrderCommitResult)? = null,
  onPlayQueueWithSource: ((List<AudioTrack>, Int, QueueSource) -> Unit)? = null,
  onPlayAllFromLibrary: ((List<AudioTrack>, QueueSource) -> Unit)? = null,
  onShuffleAllWithSource: ((List<AudioTrack>, QueueSource) -> Unit)? = null,
  onAddTracksToPlaylist: ((String, List<String>) -> Unit)? = null,
  videoAccessState: VideoAccessState = if (hasMediaPermission) VideoAccessState.FULL else VideoAccessState.DENIED,
  videoViewMode: VideoViewMode = VideoViewMode.LIST,
  videoSortSpec: VideoSortSpec = VideoSortSpec(),
  videoReorderHintShown: Boolean = true,
  videoSelectionMode: Boolean = false,
  selectedVideoUris: Set<String> = emptySet(),
  ambiguousVideoMatches: List<AmbiguousVideoMatch> = emptyList(),
  onGrantVideoPermission: () -> Unit = onGrantPermission,
  onCycleVideoViewMode: () -> Unit = {},
  onSelectVideoSortField: (VideoSortField) -> Unit = {},
  onMarkVideoReorderHintShown: () -> Unit = {},
  onMoveVideoOptimistically: ((Int, Int) -> List<String>?)? = null,
  onCancelVideoReorder: () -> Unit = {},
  onCommitVideoOrder: (suspend (List<String>) -> VideoOrderCommitResult)? = null,
  onEnterVideoSelectionMode: () -> Unit = {},
  onExitVideoSelectionMode: () -> Unit = {},
  onToggleVideoSelection: (String) -> Unit = {},
  onSelectAllVisibleVideos: () -> Unit = {},
  onHideSelectedVideos: () -> Unit = {},
  onExcludeSelectedVideos: () -> Unit = {},
  onOpenHiddenVideos: () -> Unit = {},
  onResolveAmbiguousVideoMatch: (String, String) -> Unit = { _, _ -> },
  auraSuggestions: List<AuraSuggestion> = emptyList(),
  onAcceptAuraSuggestion: (AuraSuggestion) -> Unit = {},
  onDismissAuraSuggestion: (String, String) -> Unit = { _, _ -> },
  onOpenAuraProfile: () -> Unit = {},
  lyricsAvailableIds: Set<String> = emptySet(),
  auraHomeInsight: AuraHomeInsight? = null,
  auraVideoRecommendations: List<AuraVideoRecommendation> = emptyList(),
  auraHubItems: List<AuraHubItem> = emptyList(),
  onAcceptAuraHubItem: ((AuraHubItem) -> Unit)? = null,
  onAcceptAuraHubItemWithResult: ((AuraHubItem) -> Boolean)? = null,
  playbackReturnTick: Int = 0,
  onDismissAuraHubItem: ((AuraHubItem) -> Unit)? = null,
  onAuraHubOpened: (List<AuraHubItem>) -> Unit = {},
  onAuraHubDismissedWithoutAction: (List<AuraHubItem>) -> Unit = {},
  onAcceptAuraVideo: (VideoItem) -> Unit = onOpenVideo,
  onDismissAuraVideo: (String) -> Unit = {},
  onTabVisited: (Int) -> Unit = {},
  onExcludeTrackFromApp: ((AudioTrack) -> Unit)? = null,
  onDeleteTrackFromDevice: ((AudioTrack) -> Unit)? = null,
  onEditTrackMetadata: ((TrackMetadataEditRequest) -> Unit)? = null,
) {
  val strings = LocalSonvaStrings.current
  val glass = LocalSonvaGlass.current
  val accent = MaterialTheme.colorScheme.primary
  // 0 = Videos, 1 = All Songs, 2 = Artists, 3 = Playlists
  var selectedTopTab by rememberSaveable { mutableIntStateOf(0) }

  LaunchedEffect(selectedTopTab) {
    onTabVisited(selectedTopTab)
  }

  val greetingText = if (userName.isNotBlank()) {
    "${strings.greetingHello}، $userName"
  } else {
    null
  }

  val effectiveHubItems = if (auraHubItems.isNotEmpty()) {
    auraHubItems
  } else {
    // Backwards-compatible fallback when HomeScreen is rendered directly with raw suggestions/video picks
    com.example.data.aura.AuraHubAssembler.assemble(
      discoveries = emptyList(),
      suggestions = auraSuggestions,
      videoRecommendations = auraVideoRecommendations,
      allTracks = allTracks,
      visibleVideos = videos,
    )
  }

  val handleAcceptHubItem: (AuraHubItem) -> Unit = { item ->
    if (onAcceptAuraHubItem != null) {
      onAcceptAuraHubItem(item)
    } else {
      when (item.kind) {
        AuraHubItemKind.NEW_AUDIO_ARRIVAL,
        AuraHubItemKind.NEW_AUDIO_REMINDER -> {
          val trackById = allTracks.associateBy { it.id }
          val queue = item.trackIds.mapNotNull { trackById[it] }
          if (queue.isNotEmpty()) {
            onPlayQueue(queue, 0)
          }
        }
        AuraHubItemKind.AUDIO_SUGGESTION -> {
          item.suggestion?.let(onAcceptAuraSuggestion)
        }
        AuraHubItemKind.VIDEO_PICK -> {
          val target = item.videoId?.let { vid -> videos.firstOrNull { it.id == vid && it.isAccessible } }
          if (target != null) {
            onAcceptAuraVideo(target)
          }
        }
      }
    }
  }

  val handleDismissHubItem: (AuraHubItem) -> Unit = { item ->
    if (onDismissAuraHubItem != null) {
      onDismissAuraHubItem(item)
    } else {
      when (item.kind) {
        AuraHubItemKind.AUDIO_SUGGESTION -> item.suggestion?.let { onDismissAuraSuggestion(it.key, it.kind.name) }
        AuraHubItemKind.VIDEO_PICK -> onDismissAuraVideo(item.key)
        AuraHubItemKind.NEW_AUDIO_ARRIVAL,
        AuraHubItemKind.NEW_AUDIO_REMINDER -> Unit
      }
    }
  }

  val density = LocalDensity.current
  var bottomBarHeightPx by remember { mutableIntStateOf(0) }
  val imeBottomPx = WindowInsets.ime.getBottom(density)
  val netImePaddingDp = with(density) {
    (imeBottomPx - bottomBarHeightPx).coerceAtLeast(0).toDp()
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .windowInsetsPadding(
        WindowInsets.navigationBars
          .union(WindowInsets.displayCutout)
          .only(WindowInsetsSides.Horizontal)
      ),
  ) {
    SonvaBrandHeader(
      subtitle = strings.yourPersonalPlayer,
      greeting = greetingText,
      greetingContent = {
        AuraGreetingHub(
          greetingText = greetingText,
          hubItems = effectiveHubItems,
          onAcceptItem = handleAcceptHubItem,
          onAcceptItemWithResult = onAcceptAuraHubItemWithResult,
          playbackReturnTick = playbackReturnTick,
          onDismissItem = handleDismissHubItem,
          onDropdownOpened = onAuraHubOpened,
          onDropdownDismissedWithoutAction = onAuraHubDismissedWithoutAction,
          onOpenAuraProfile = onOpenAuraProfile,
        )
      },
      trailingIcon = Icons.Rounded.Settings,
      trailingContentDescription = stringResource(R.string.cd_settings),
      trailingTestTag = "settings_button",
      onTrailingClick = onOpenSettings,
    )

    // Top 4-Tab Pill Bar (Videos | All Songs | Artists | Playlists)
    val tabs = listOf(
      Triple(0, strings.videos, "tab_videos"),
      Triple(1, strings.allTracks, "tab_all_tracks"),
      Triple(2, strings.artists, "tab_artists"),
      Triple(3, strings.playlists, "tab_playlists"),
    )

    val topBarGlassStyle = rememberSonvaBevelGlassStyle(glass)

    Surface(
      shape = SonvaActionPillShape,
      color = topBarGlassStyle.baseFill,
      border = BorderStroke(1.dp, topBarGlassStyle.borderBrush),
      shadowElevation = 0.dp,
      tonalElevation = 0.dp,
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 4.dp)
        .clip(SonvaActionPillShape),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(topBarGlassStyle.bevelBrush)
          .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        val activeTabContentTint = rememberSonvaConcaveAccentContentTint(accent)
        tabs.forEach { (idx, label, tag) ->
          val selected = selectedTopTab == idx
          Box(
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 42.dp)
              .then(
                if (selected) {
                  Modifier.sonvaConcaveAccentPill(shape = SonvaActionPillShape, accent = accent)
                } else {
                  Modifier.clip(SonvaActionPillShape)
                }
              )
              .clickable { selectedTopTab = idx }
              .padding(horizontal = 6.dp, vertical = 8.dp)
              .testTag(tag),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = label,
              style = MaterialTheme.typography.labelLarge,
              fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
              color = if (selected) activeTabContentTint else glass.textSecondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              textAlign = TextAlign.Center,
            )
          }
        }
      }
    }

    // Outer Rounded Glass Frame containing the active tab content
    Surface(
      shape = RoundedCornerShape(28.dp),
      color = when (glass.themeMode) {
        SonvaThemeMode.LIGHT -> Color(0xFFF1F3F7)
        SonvaThemeMode.SYSTEM,
        SonvaThemeMode.DARK -> Color(0xFF040405)
        SonvaThemeMode.COLORFUL -> Color(0xFF0A0F1A).copy(alpha = 0.48f)
      },
      border = BorderStroke(1.dp, glass.cardBorder),
      tonalElevation = 0.dp,
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 8.dp)
        .padding(bottom = netImePaddingDp),
    ) {
      if (selectedTopTab == 0) {
        VideosScreen(
          videos = videos,
          query = videoQuery,
          hasPermission = videoAccessState != VideoAccessState.DENIED,
          onGrantPermission = onGrantVideoPermission,
          onQueryChange = onVideoQueryChange,
          onVideoClick = onOpenVideo,
          videoAccessState = videoAccessState,
          viewMode = videoViewMode,
          sortSpec = videoSortSpec,
          reorderHintShown = videoReorderHintShown,
          selectionMode = videoSelectionMode,
          selectedUris = selectedVideoUris,
          ambiguousMatches = ambiguousVideoMatches,
          onCycleViewMode = onCycleVideoViewMode,
          onSelectSortField = onSelectVideoSortField,
          onMarkReorderHintShown = onMarkVideoReorderHintShown,
          onMoveVideoOptimistically = onMoveVideoOptimistically,
          onCancelVideoReorder = onCancelVideoReorder,
          onCommitVideoOrder = onCommitVideoOrder,
          onEnterSelectionMode = onEnterVideoSelectionMode,
          onExitSelectionMode = onExitVideoSelectionMode,
          onToggleVideoSelection = onToggleVideoSelection,
          onSelectAllVideos = onSelectAllVisibleVideos,
          onHideSelectedVideos = onHideSelectedVideos,
          onExcludeSelectedVideos = onExcludeSelectedVideos,
          onOpenHiddenVideos = onOpenHiddenVideos,
          onResolveAmbiguousMatch = onResolveAmbiguousVideoMatch,
          // Video picks are surfaced exclusively in the unified Home Aura greeting hub to avoid duplicates.
          auraVideoRecommendations = emptyList(),
          onAcceptAuraVideo = onAcceptAuraVideo,
          onDismissAuraVideo = onDismissAuraVideo,
        )
      } else {
        MusicLibraryScreen(
          tracks = filteredTracks,
          allTracksCount = allTracks.size,
          artists = artists,
          customPlaylists = customPlaylists,
          favoriteIds = favoriteIds,
          favoriteTracks = favoriteTracks,
          lyricsAvailableIds = lyricsAvailableIds,
          mostPlayedTracks = mostPlayedTracks,
          recentlyPlayedTracks = recentlyPlayedTracks,
          currentPlayingTrackId = playbackState.currentTrackId,
          isPlaying = playbackState.playing,
          query = audioQuery,
          sortOrder = sortOrder,
          hasMediaPermission = hasMediaPermission,
          selectedSubTab = selectedTopTab - 1,
          onGrantPermission = onGrantPermission,
          onQueryChange = onAudioQueryChange,
          onSortOrderChange = onSortOrderChange,
          onMoveTrack = onMoveTrack,
          onPlayTrack = onPlayQueue,
          onShuffleAll = onShuffleAll,
          onPlayNext = onPlayNext,
          onAddToQueue = onAddToQueue,
          onToggleFavorite = onToggleFavorite,
          onCreatePlaylist = onCreatePlaylist,
          onRenamePlaylist = onRenamePlaylist,
          onDeletePlaylist = onDeletePlaylist,
          onAddTrackToPlaylist = onAddTrackToPlaylist,
          onOpenArtist = onOpenArtist,
          onOpenPlaylist = onOpenPlaylist,
          onOpenLyrics = onOpenLyrics,
          onOpenEqualizer = onOpenEqualizer,
          onOpenCutter = onOpenCutter,
          reorderHintShown = reorderHintShown,
          onMarkReorderHintShown = onMarkReorderHintShown,
          onMoveTrackOptimistically = onMoveTrackOptimistically,
          onCancelReorder = onCancelReorder,
          onCommitReorder = onCommitReorder,
          onPlayWithSource = onPlayQueueWithSource,
          onPlayAllFromLibrary = onPlayAllFromLibrary,
          onShuffleAllWithSource = onShuffleAllWithSource,
          onAddTracksToPlaylist = onAddTracksToPlaylist,
          // Audio suggestions are surfaced exclusively in the unified Home Aura greeting hub to avoid duplicates.
          auraSuggestions = emptyList(),
          onAcceptAuraSuggestion = onAcceptAuraSuggestion,
          onDismissAuraSuggestion = onDismissAuraSuggestion,
          onOpenAuraProfile = onOpenAuraProfile,
          onExcludeTrackFromApp = onExcludeTrackFromApp,
          onDeleteTrackFromDevice = onDeleteTrackFromDevice,
          onEditTrackMetadata = onEditTrackMetadata,
        )
      }
    }

    Box(
      modifier = Modifier
        .fillMaxWidth()
        .onSizeChanged { bottomBarHeightPx = it.height },
    ) {
      if (playbackState.currentTrack != null) {
        MiniPlayer(
          playbackState = playbackState,
          onOpenPlayer = onOpenFullPlayer,
          onPlayPause = onMiniPlayPause,
          onNext = onMiniNext,
          onPrevious = onMiniPrevious,
          modifier = Modifier
            .padding(horizontal = 8.dp)
            .padding(bottom = 4.dp)
            .navigationBarsPadding(),
        )
      } else {
        Spacer(Modifier.navigationBarsPadding())
      }
    }
  }
}

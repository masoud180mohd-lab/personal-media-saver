package com.mediasaver.feature.home

import android.app.Activity
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.mediasaver.core.model.SearchResultItem
import com.mediasaver.core.ui.theme.ThumbShape
import kotlinx.coroutines.launch
import com.mediasaver.core.common.FileNameSanitizer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.mediasaver.core.model.PlaylistItem
import com.mediasaver.core.model.isCarousel
import androidx.compose.ui.text.style.TextOverflow
import com.mediasaver.core.ui.theme.CardShape
import com.mediasaver.core.ui.theme.ChipShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.mediasaver.core.common.UrlValidator
import com.mediasaver.core.model.DownloadTask
import com.mediasaver.core.model.MediaInfo
import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.SearchFilter
import com.mediasaver.core.model.StreamInfo
import com.mediasaver.core.model.SubtitleTrack
import com.mediasaver.core.model.formatPlaybackTime
import com.mediasaver.core.ui.R as UiR
import com.mediasaver.core.ui.components.AppSnackbar
import com.mediasaver.core.ui.components.ErrorState
import com.mediasaver.core.ui.components.MediaPreviewCard
import com.mediasaver.core.ui.components.QualityChipRow
import com.mediasaver.core.ui.components.UrlInputCard
import com.mediasaver.core.ui.components.getDisplayName
import com.mediasaver.core.ui.components.getIcon
import com.mediasaver.core.ui.theme.MediaSaverTheme
import com.mediasaver.core.ui.util.rememberIsReduceMotionEnabled
import com.mediasaver.core.ui.util.shimmerBackground

@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    initialSharedUrl: String? = null,
    onSharedUrlConsumed: () -> Unit = {},
    onNavigateToDownloads: () -> Unit = {},
    continueItem: Pair<DownloadTask, Long>? = null,
    onResumeContinue: ((DownloadTask) -> Unit)? = null,
    onPlayInApp: ((
        task: DownloadTask,
        queue: List<DownloadTask>,
        isVideo: Boolean,
        companionAudioUrl: String?,
        availableStreams: List<StreamInfo>,
        activeStream: StreamInfo?,
        availableSubtitles: List<SubtitleTrack>
    ) -> Unit)? = null,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val windowInfo = LocalWindowInfo.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val voiceUnavailableMsg = stringResource(UiR.string.home_voice_unavailable)
    val voicePromptMsg = stringResource(UiR.string.home_voice_prompt)
    val songSearchUnavailableMsg = stringResource(UiR.string.home_song_search_unavailable)

    val voiceSearchLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrBlank()) {
                viewModel.searchMedia(spoken)
            }
        }
    }

    LaunchedEffect(windowInfo.isWindowFocused) {
        if (windowInfo.isWindowFocused) {
            val clipText = runCatching {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val desc = clipboard?.primaryClipDescription
                if (clipboard?.hasPrimaryClip() == true &&
                    (desc?.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) == true ||
                        desc?.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML) == true)
                ) {
                    clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                } else {
                    null
                }
            }.getOrNull()
            viewModel.onClipboardTextDetected(clipText)
        }
    }

    LaunchedEffect(initialSharedUrl) {
        if (!initialSharedUrl.isNullOrBlank()) {
            viewModel.onUrlChange(initialSharedUrl)
            viewModel.processUrl(initialSharedUrl)
            onSharedUrlConsumed()
        }
    }

    LaunchedEffect(uiState.downloadEnqueuedMessage) {
        uiState.downloadEnqueuedMessage?.let {
            viewModel.clearEnqueuedMessage()
            onNavigateToDownloads()
        }
    }

    LaunchedEffect(uiState.pendingOnlinePlayback) {
        val req = uiState.pendingOnlinePlayback ?: return@LaunchedEffect
        if (onPlayInApp != null) {
            onPlayInApp(
                req.task,
                listOf(req.task),
                req.isVideo,
                req.companionAudioUrl,
                req.availableStreams,
                req.activeStream,
                req.availableSubtitles
            )
        }
        viewModel.consumePendingOnlinePlayback()
    }

    BackHandler(enabled = uiState.hasBackDestination) {
        keyboardController?.hide()
        viewModel.handleBackNavigation()
    }

    HomeScreenContent(
        modifier = modifier,
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onUrlChange = { viewModel.onUrlChange(it) },
        onProcessUrl = {
            keyboardController?.hide()
            viewModel.submitInput()
        },
        onVoiceSearch = {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PROMPT, voicePromptMsg)
            }
            val launched = runCatching { voiceSearchLauncher.launch(intent) }.isSuccess
            if (!launched) {
                coroutineScope.launch { snackbarHostState.showSnackbar(voiceUnavailableMsg) }
            }
        },
        onSongSearch = {
            if (!launchGoogleSongSearch(context)) {
                coroutineScope.launch { snackbarHostState.showSnackbar(songSearchUnavailableMsg) }
            }
        },
        onWebSearch = {
            val q = uiState.urlInput.trim()
            if (q.isNotBlank()) {
                launchGoogleWebSearch(context, q)
            }
        },
        onSelectSearchResult = { item ->
            keyboardController?.hide()
            viewModel.onSelectSearchResult(item)
        },
        onPlaySearchResult = { item ->
            keyboardController?.hide()
            viewModel.playSearchResult(item)
        },
        onSelectSearchFilter = { filter ->
            keyboardController?.hide()
            viewModel.onSelectSearchFilter(filter)
        },
        onLoadMoreSearch = {
            keyboardController?.hide()
            viewModel.loadMoreSearchResults()
        },
        onSelectRecentSearch = { query ->
            keyboardController?.hide()
            viewModel.searchMedia(query)
        },
        onRemoveRecentSearch = { query ->
            viewModel.onRemoveRecentSearch(query)
        },
        onClearRecentSearches = {
            viewModel.onClearRecentSearches()
        },
        continueItem = continueItem,
        onResumeContinue = { task ->
            keyboardController?.hide()
            onResumeContinue?.invoke(task)
        },
        onPlayPreview = {
            keyboardController?.hide()
            viewModel.playCurrentMediaPreview()
        },
        onPaste = {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clip = clipboard?.primaryClip
            if (clip != null && clip.itemCount > 0) {
                val raw = clip.getItemAt(0).coerceToText(context)?.toString().orEmpty()
                val text = UrlValidator.extractSupportedUrl(raw)?.normalizedUrl ?: raw
                if (text.isNotBlank()) {
                    viewModel.onUrlChange(text)
                }
            }
        },
        onAcceptClipboardSuggestion = {
            keyboardController?.hide()
            viewModel.acceptClipboardSuggestion()
        },
        onDismissClipboardSuggestion = { viewModel.dismissClipboardSuggestion() },
        onSelectStream = { viewModel.onSelectStream(it) },
        onStartDownload = { stream ->
            viewModel.startDownload(stream)
        },
        onStartBatchDownload = { streams ->
            viewModel.startBatchDownload(streams)
        },
        onTogglePlaylistVideo = { videoId ->
            viewModel.onTogglePlaylistVideo(videoId)
        },
        onSelectAllPlaylistVideos = { selectAll ->
            viewModel.onSelectAllPlaylistVideos(selectAll)
        },
        onSelectPlaylistQuality = { quality ->
            viewModel.onSelectPlaylistQuality(quality)
        },
        onToggleOrganizeInPlaylistFolder = { enabled ->
            viewModel.onToggleOrganizeInPlaylistFolder(enabled)
        },
        onToggleNumberPlaylistEpisodes = { enabled ->
            viewModel.onToggleNumberPlaylistEpisodes(enabled)
        },
        onStartPlaylistBatchDownload = {
            viewModel.startPlaylistBatchDownload()
        }
    )
}

@Composable
fun HomeScreenContent(
    modifier: Modifier = Modifier,
    uiState: HomeUiState,
    snackbarHostState: SnackbarHostState,
    onUrlChange: (String) -> Unit,
    onProcessUrl: () -> Unit,
    onPaste: () -> Unit,
    onSelectStream: (StreamInfo) -> Unit,
    onStartDownload: (StreamInfo?) -> Unit,
    onStartBatchDownload: (List<StreamInfo>) -> Unit,
    onTogglePlaylistVideo: (String) -> Unit = {},
    onSelectAllPlaylistVideos: (Boolean) -> Unit = {},
    onSelectPlaylistQuality: (String) -> Unit = {},
    onToggleOrganizeInPlaylistFolder: (Boolean) -> Unit = {},
    onToggleNumberPlaylistEpisodes: (Boolean) -> Unit = {},
    onStartPlaylistBatchDownload: () -> Unit = {},
    onAcceptClipboardSuggestion: () -> Unit = {},
    onDismissClipboardSuggestion: () -> Unit = {},
    onVoiceSearch: (() -> Unit)? = null,
    onSongSearch: (() -> Unit)? = null,
    onWebSearch: (() -> Unit)? = null,
    onSelectSearchResult: (SearchResultItem) -> Unit = {},
    onPlaySearchResult: (SearchResultItem) -> Unit = {},
    onSelectSearchFilter: (SearchFilter) -> Unit = {},
    onLoadMoreSearch: () -> Unit = {},
    onSelectRecentSearch: (String) -> Unit = {},
    onRemoveRecentSearch: (String) -> Unit = {},
    onClearRecentSearches: () -> Unit = {},
    continueItem: Pair<DownloadTask, Long>? = null,
    onResumeContinue: (DownloadTask) -> Unit = {},
    onPlayPreview: (() -> Unit)? = null
) {
    val isReduceMotion = rememberIsReduceMotionEnabled()
    val haptic = LocalHapticFeedback.current
    
    val isCarousel = uiState.availableStreams.isCarousel()
    var activeCarouselSlide by remember(uiState.availableStreams) { androidx.compose.runtime.mutableStateOf(uiState.availableStreams.firstOrNull()) }
    
    LaunchedEffect(uiState.availableStreams) {
        if (isCarousel && uiState.availableStreams.isNotEmpty()) {
            activeCarouselSlide = uiState.availableStreams.first()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Screen Title & Subtitle: "Clean Utility"
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(UiR.string.home_title),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(UiR.string.home_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Clipboard Auto-Detect Banner
            AnimatedVisibility(
                visible = uiState.clipboardSuggestionUrl != null,
                enter = if (isReduceMotion) fadeIn() else fadeIn() + expandVertically(),
                exit = if (isReduceMotion) fadeOut() else fadeOut() + shrinkVertically()
            ) {
                uiState.clipboardSuggestionUrl?.let { suggestedUrl ->
                    ClipboardSuggestionBanner(
                        url = suggestedUrl,
                        platform = uiState.clipboardSuggestionPlatform,
                        onAccept = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onAcceptClipboardSuggestion()
                        },
                        onDismiss = onDismissClipboardSuggestion
                    )
                }
            }

            // UrlInputCard (Unified Link & Search Bar)
            UrlInputCard(
                url = uiState.urlInput,
                onUrlChange = onUrlChange,
                detectedPlatform = uiState.detectedPlatform,
                isLoading = uiState.isExtracting || uiState.isSearching,
                onPasteClick = onPaste,
                onFetchClick = onProcessUrl,
                onClearClick = { onUrlChange("") },
                isSearchMode = uiState.isKeywordQuery,
                onVoiceSearchClick = onVoiceSearch,
                onSongSearchClick = onSongSearch,
                onWebSearchClick = onWebSearch
            )

            // Inline ErrorState (NOT full-width red banner)
            AnimatedVisibility(
                visible = uiState.errorMessage != null,
                enter = if (isReduceMotion) fadeIn() else fadeIn() + expandVertically(),
                exit = if (isReduceMotion) fadeOut() else fadeOut() + shrinkVertically()
            ) {
                uiState.errorMessage?.let { errorMsg ->
                    ErrorState(
                        message = errorMsg,
                        onRetry = { onProcessUrl() }
                    )
                }
            }

            // Continue Watching / Listening Card
            AnimatedVisibility(
                visible = continueItem != null && uiState.mediaInfo == null && uiState.searchResults.isEmpty() && !uiState.isSearching,
                enter = if (isReduceMotion) fadeIn() else fadeIn() + expandVertically(),
                exit = if (isReduceMotion) fadeOut() else fadeOut() + shrinkVertically()
            ) {
                continueItem?.let { (task, positionMs) ->
                    ContinuePlayingCard(
                        task = task,
                        positionMs = positionMs,
                        onResume = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onResumeContinue(task)
                        }
                    )
                }
            }

            // Recent Keyword Searches
            AnimatedVisibility(
                visible = uiState.urlInput.isBlank() &&
                    uiState.mediaInfo == null &&
                    uiState.searchResults.isEmpty() &&
                    !uiState.isSearching &&
                    uiState.recentSearches.isNotEmpty(),
                enter = if (isReduceMotion) fadeIn() else fadeIn() + expandVertically(),
                exit = if (isReduceMotion) fadeOut() else fadeOut() + shrinkVertically()
            ) {
                RecentSearchesSection(
                    queries = uiState.recentSearches,
                    onSelectQuery = { query ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectRecentSearch(query)
                    },
                    onRemoveQuery = onRemoveRecentSearch,
                    onClearAll = onClearRecentSearches
                )
            }

            // Search Filter Chips
            AnimatedVisibility(
                visible = uiState.searchResults.isNotEmpty() || (uiState.lastSearchQuery != null && uiState.isSearching),
                enter = if (isReduceMotion) fadeIn() else fadeIn() + expandVertically(),
                exit = if (isReduceMotion) fadeOut() else fadeOut() + shrinkVertically()
            ) {
                SearchFilterRow(
                    selectedFilter = uiState.searchFilter,
                    onSelectFilter = { filter ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectSearchFilter(filter)
                    }
                )
            }

            // In-app Search Results
            AnimatedVisibility(
                visible = uiState.searchResults.isNotEmpty(),
                enter = if (isReduceMotion) fadeIn() else fadeIn() + expandVertically(),
                exit = if (isReduceMotion) fadeOut() else fadeOut() + shrinkVertically()
            ) {
                SearchResultsSection(
                    results = uiState.searchResults,
                    loadingPlaybackItemId = uiState.loadingPlaybackItemId,
                    hasNextPage = uiState.nextSearchPageToken != null,
                    isLoadingMore = uiState.isLoadingMoreSearch,
                    onSelectResult = { item ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectSearchResult(item)
                    },
                    onPlayResult = { item ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onPlaySearchResult(item)
                    },
                    onLoadMore = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onLoadMoreSearch()
                    }
                )
            }

            // Media Preview Card + Quality Chips + Pill Download Button
            AnimatedVisibility(
                visible = uiState.mediaInfo != null,
                enter = if (isReduceMotion) fadeIn() else fadeIn() + expandVertically(),
                exit = if (isReduceMotion) fadeOut() else fadeOut() + shrinkVertically()
            ) {
                uiState.mediaInfo?.let { media ->
                    val previewChoice = remember(uiState.selectedStream, uiState.availableStreams) {
                        HomeViewModel.selectPreviewStream(uiState.selectedStream, uiState.availableStreams)
                    }
                    val canPreviewOnline = !media.isPlaylist && previewChoice != null && onPlayPreview != null
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        MediaPreviewCard(
                            mediaInfo = media,
                            availableStreams = uiState.availableStreams,
                            onActiveSlideChanged = { stream ->
                                if (isCarousel) {
                                    activeCarouselSlide = stream
                                }
                            },
                            onPlayPreview = if (canPreviewOnline) onPlayPreview else null
                        )

                        if (media.isPlaylist) {
                            Button(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onStartPlaylistBatchDownload()
                                },
                                enabled = !uiState.isEnqueuing && uiState.selectedPlaylistVideoIds.isNotEmpty(),
                                shape = CircleShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                                )
                            ) {
                                if (uiState.isEnqueuing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(UiR.string.playlist_queuing, uiState.playlistEnqueueProgress ?: "..."),
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(UiR.string.playlist_download_selected, uiState.selectedPlaylistVideoIds.size),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            val playlistPlatformFolder = when (media.platform) {
                                PlatformId.YOUTUBE -> "YouTube"
                                PlatformId.TIKTOK -> "TikTok"
                                PlatformId.WHATSAPP -> "WhatsApp"
                                PlatformId.INSTAGRAM -> "Instagram"
                                PlatformId.FACEBOOK -> "Facebook"
                                PlatformId.TWITTER -> "X"
                                PlatformId.PINTEREST -> "Pinterest"
                                PlatformId.REDDIT -> "Reddit"
                                PlatformId.SOUNDCLOUD -> "SoundCloud"
                                PlatformId.UNKNOWN -> "Downloads"
                            }
                            PlaylistSelectionCard(
                                playlistItems = media.playlistItems,
                                totalPlaylistCount = media.totalPlaylistCount,
                                playlistTitle = media.title,
                                platformFolderName = playlistPlatformFolder,
                                selectedVideoIds = uiState.selectedPlaylistVideoIds,
                                selectedQuality = uiState.playlistQuality,
                                organizeInPlaylistFolder = uiState.organizeInPlaylistFolder,
                                numberPlaylistEpisodes = uiState.numberPlaylistEpisodes,
                                onToggleVideo = onTogglePlaylistVideo,
                                onSelectAll = onSelectAllPlaylistVideos,
                                onSelectQuality = onSelectPlaylistQuality,
                                onToggleOrganizeInPlaylistFolder = onToggleOrganizeInPlaylistFolder,
                                onToggleNumberPlaylistEpisodes = onToggleNumberPlaylistEpisodes
                            )
                        } else {
                            if (uiState.availableStreams.isNotEmpty() && !isCarousel) {
                                QualityChipRow(
                                    availableStreams = uiState.availableStreams,
                                    selectedStream = uiState.selectedStream,
                                    onSelectStream = onSelectStream
                                )
                            }

                            if (isCarousel) {
                                // Two buttons for carousel: Download Current Slide & Download All
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Button(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            activeCarouselSlide?.let { onStartDownload(it) }
                                        },
                                        enabled = !uiState.isEnqueuing,
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(52.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            contentColor = MaterialTheme.colorScheme.onSurface,
                                            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                                        )
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = stringResource(UiR.string.home_save_slide),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }

                                    Button(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onStartBatchDownload(uiState.availableStreams)
                                        },
                                        enabled = !uiState.isEnqueuing,
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(52.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary,
                                            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                                        )
                                    ) {
                                        if (uiState.isEnqueuing) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(20.dp),
                                                strokeWidth = 2.dp,
                                                color = MaterialTheme.colorScheme.onPrimary
                                            )
                                        } else {
                                            Text(
                                                text = stringResource(UiR.string.home_save_all),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            } else {
                                // Large filled Download button (full width, pill)
                                Button(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onStartDownload(null)
                                    },
                                    enabled = !uiState.isEnqueuing && uiState.selectedStream != null && uiState.availableStreams.isNotEmpty(),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                                    )
                                ) {
                                    if (uiState.isEnqueuing) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = stringResource(UiR.string.home_queuing_download),
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = stringResource(UiR.string.home_download),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                if (canPreviewOnline) {
                                    val isAudioPreview = previewChoice?.isVideo == false
                                    FilledTonalButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onPlayPreview?.invoke()
                                        },
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp),
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            contentColor = MaterialTheme.colorScheme.onSurface
                                        )
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = stringResource(
                                                if (isAudioPreview) UiR.string.home_listen_preview
                                                else UiR.string.home_play_preview
                                            ),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter)
        ) { snackbarData ->
            AppSnackbar(snackbarData = snackbarData)
        }
    }
}

@Composable
private fun ClipboardSuggestionBanner(
    url: String,
    platform: PlatformId,
    onAccept: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = CardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ),
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = platform.getIcon(),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(UiR.string.clipboard_detected_title, platform.getDisplayName()),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = url,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Button(
                onClick = onAccept,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text(
                    text = stringResource(UiR.string.clipboard_paste_fetch),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(UiR.string.common_close),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

private const val PLAYLIST_PAGE_SIZE = 50

@Composable
private fun PlaylistSelectionCard(
    playlistItems: List<PlaylistItem>,
    totalPlaylistCount: Int?,
    playlistTitle: String?,
    platformFolderName: String,
    selectedVideoIds: Set<String>,
    selectedQuality: String,
    organizeInPlaylistFolder: Boolean,
    numberPlaylistEpisodes: Boolean,
    onToggleVideo: (String) -> Unit,
    onSelectAll: (Boolean) -> Unit,
    onSelectQuality: (String) -> Unit,
    onToggleOrganizeInPlaylistFolder: (Boolean) -> Unit,
    onToggleNumberPlaylistEpisodes: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val allSelected = playlistItems.isNotEmpty() && selectedVideoIds.size == playlistItems.size
    val qualityOptions = listOf("1080p", "720p", "480p", "360p", "Audio")
    val folderPreview = remember(playlistTitle) {
        FileNameSanitizer.sanitize(playlistTitle, fallback = "")
            .take(60)
            .trimEnd('.', '_', '-', ' ')
            .ifBlank { null }
    }
    var filterQuery by remember(playlistItems) { mutableStateOf("") }
    var visibleCount by remember(playlistItems, filterQuery) { mutableIntStateOf(PLAYLIST_PAGE_SIZE) }

    val indexedItems = remember(playlistItems) {
        playlistItems.mapIndexed { index, item -> (index + 1) to item }
    }
    val trimmedQuery = filterQuery.trim()
    val filteredItems = remember(indexedItems, trimmedQuery) {
        if (trimmedQuery.isBlank()) {
            indexedItems
        } else {
            indexedItems.filter { (number, item) ->
                number.toString() == trimmedQuery ||
                    item.title.contains(trimmedQuery, ignoreCase = true) ||
                    (item.author?.contains(trimmedQuery, ignoreCase = true) == true)
            }
        }
    }
    val visibleItems = remember(filteredItems, visibleCount) {
        filteredItems.take(visibleCount)
    }

    Card(
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = modifier
            .fillMaxWidth()
            .border(width = 1.dp, color = MaterialTheme.colorScheme.outlineVariant, shape = CardShape)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = stringResource(UiR.string.playlist_batch_quality),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                qualityOptions.forEach { quality ->
                    val isSelected = selectedQuality.equals(quality, ignoreCase = true)
                    val displayQuality = if (quality.equals("Audio", ignoreCase = true)) {
                        stringResource(UiR.string.playlist_audio)
                    } else {
                        quality
                    }
                    FilterChip(
                        selected = isSelected,
                        onClick = { onSelectQuality(quality) },
                        label = { Text(displayQuality, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal) },
                        shape = ChipShape,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = organizeInPlaylistFolder,
                    onClick = { onToggleOrganizeInPlaylistFolder(!organizeInPlaylistFolder) },
                    label = { Text(stringResource(UiR.string.playlist_folder)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    shape = ChipShape,
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                )
                FilterChip(
                    selected = numberPlaylistEpisodes,
                    onClick = { onToggleNumberPlaylistEpisodes(!numberPlaylistEpisodes) },
                    label = { Text(stringResource(UiR.string.playlist_number_episodes)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.FormatListNumbered,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    shape = ChipShape,
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                )
            }

            if (organizeInPlaylistFolder && folderPreview != null) {
                Text(
                    text = stringResource(UiR.string.playlist_save_path, platformFolderName, folderPreview),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(UiR.string.playlist_selected_count, selectedVideoIds.size, playlistItems.size),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (totalPlaylistCount != null && totalPlaylistCount > playlistItems.size) {
                        Text(
                            text = stringResource(UiR.string.playlist_showing_count, playlistItems.size, totalPlaylistCount),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                TextButton(onClick = { onSelectAll(!allSelected) }) {
                    Text(stringResource(if (allSelected) UiR.string.playlist_clear_all else UiR.string.playlist_select_all))
                }
            }

            if (playlistItems.size > 10) {
                OutlinedTextField(
                    value = filterQuery,
                    onValueChange = { filterQuery = it },
                    singleLine = true,
                    placeholder = { Text(stringResource(UiR.string.playlist_filter_hint)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null
                        )
                    },
                    trailingIcon = {
                        if (filterQuery.isNotEmpty()) {
                            IconButton(onClick = { filterQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(UiR.string.playlist_clear_filter)
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (filteredItems.isEmpty() && filterQuery.isNotBlank()) {
                Text(
                    text = stringResource(UiR.string.playlist_no_matches, filterQuery),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    visibleItems.forEach { (number, item) ->
                        val checked = item.videoId in selectedVideoIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleVideo(item.videoId) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { onToggleVideo(item.videoId) }
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "$number. ${item.title}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val meta = listOfNotNull(
                                    item.author?.takeIf { it.isNotBlank() },
                                    item.durationSeconds?.takeIf { it > 0 }?.let { formatPlaylistDuration(it) }
                                ).joinToString(" • ")
                                if (meta.isNotBlank()) {
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (filteredItems.size > visibleCount) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    text = stringResource(UiR.string.playlist_showing_count, visibleItems.size, filteredItems.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val remaining = filteredItems.size - visibleCount
                    val nextBatch = minOf(PLAYLIST_PAGE_SIZE, remaining)
                    TextButton(onClick = { visibleCount += PLAYLIST_PAGE_SIZE }) {
                        Text(stringResource(UiR.string.playlist_show_more, nextBatch))
                    }
                    TextButton(onClick = { visibleCount = filteredItems.size }) {
                        Text(stringResource(UiR.string.playlist_show_all, filteredItems.size))
                    }
                }
            }
        }
    }
}

@Composable
private fun ContinuePlayingCard(
    task: DownloadTask,
    positionMs: Long,
    onResume: () -> Unit
) {
    val durationMs = (task.durationSeconds ?: 0).toLong() * 1000L
    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    Card(
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .clickable(onClick = onResume)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(UiR.string.home_continue_playing),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = task.title?.takeIf { it.isNotBlank() } ?: task.url,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val timeLabel = if (durationMs > 0L) {
                        "${formatPlaybackTime(positionMs)} / ${formatPlaybackTime(durationMs)}"
                    } else {
                        formatPlaybackTime(positionMs)
                    }
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(
                    onClick = onResume,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = stringResource(UiR.string.home_continue_resume),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            if (durationMs > 0L) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                )
            }
        }
    }
}

@Composable
private fun RecentSearchesSection(
    queries: List<String>,
    onSelectQuery: (String) -> Unit,
    onRemoveQuery: (String) -> Unit,
    onClearAll: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = stringResource(UiR.string.home_recent_searches),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onClearAll) {
                Text(stringResource(UiR.string.home_clear_recent))
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            queries.forEach { query ->
                Row(
                    modifier = Modifier
                        .clip(ChipShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                            shape = ChipShape
                        )
                        .padding(start = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = query,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clickable { onSelectQuery(query) }
                            .padding(vertical = 8.dp)
                    )
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable { onRemoveQuery(query) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(UiR.string.home_clear),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchFilterRow(
    selectedFilter: SearchFilter,
    onSelectFilter: (SearchFilter) -> Unit
) {
    val options = listOf(
        SearchFilter.ALL to stringResource(UiR.string.home_search_filter_all),
        SearchFilter.SHORT to stringResource(UiR.string.home_search_filter_short),
        SearchFilter.LONG to stringResource(UiR.string.home_search_filter_long),
        SearchFilter.PLAYLIST to stringResource(UiR.string.home_search_filter_playlists)
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (filter, label) ->
            val selected = selectedFilter == filter
            FilterChip(
                selected = selected,
                onClick = { onSelectFilter(filter) },
                label = {
                    Text(
                        text = label,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                    )
                },
                shape = ChipShape,
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    }
}

@Composable
private fun SearchResultsSection(
    results: List<SearchResultItem>,
    loadingPlaybackItemId: String?,
    hasNextPage: Boolean = false,
    isLoadingMore: Boolean = false,
    onSelectResult: (SearchResultItem) -> Unit,
    onPlayResult: (SearchResultItem) -> Unit,
    onLoadMore: () -> Unit = {}
) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
                Text(
                    text = stringResource(UiR.string.home_search_results_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            ) {
                Text(
                    text = stringResource(UiR.string.home_search_results_count, results.size),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        results.forEach { item ->
            val isLoadingPlay = loadingPlaybackItemId == item.id
            Card(
                shape = CardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CardShape)
                    .clickable { onSelectResult(item) }
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // 16:9 widescreen hero thumbnail
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        SubcomposeAsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(item.thumbnailUrl)
                                .crossfade(true)
                                .build(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            loading = {
                                Box(modifier = Modifier.fillMaxSize().shimmerBackground())
                            },
                            error = {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(36.dp)
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )

                        // Bottom gradient scrim for pill readability
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp)
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.60f))
                                    )
                                )
                        )

                        // Top-left frosted platform badge
                        Surface(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp),
                            shape = RoundedCornerShape(8.dp),
                            color = Color.Black.copy(alpha = 0.56f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = item.platform.getIcon(),
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = item.platform.getDisplayName(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                            }
                        }

                        // Center frosted quick-play button (videos only; playlists open selector on click)
                        if (!item.isPlaylist) {
                            Surface(
                                onClick = { onPlayResult(item) },
                                enabled = !isLoadingPlay,
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.54f),
                                border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.42f)),
                                modifier = Modifier.size(54.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (isLoadingPlay) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(22.dp),
                                            strokeWidth = 2.5.dp,
                                            color = Color.White
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = stringResource(UiR.string.home_play_preview),
                                            tint = Color.White,
                                            modifier = Modifier.size(30.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Bottom-right duration or playlist count badge
                        if (item.isPlaylist) {
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(10.dp),
                                shape = RoundedCornerShape(6.dp),
                                color = Color.Black.copy(alpha = 0.80f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    val badgeText = item.itemCount?.takeIf { it > 0 }?.let {
                                        stringResource(UiR.string.home_playlist_badge, it)
                                    } ?: stringResource(UiR.string.home_playlist_badge_simple)
                                    Text(
                                        text = badgeText,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White
                                    )
                                }
                            }
                        } else {
                            item.durationSeconds?.takeIf { it > 0 }?.let { duration ->
                                Surface(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(10.dp),
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color.Black.copy(alpha = 0.78f)
                                ) {
                                    Text(
                                        text = formatPlaylistDuration(duration),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Card body: Title + author on left, Save pill on right
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            item.author?.takeIf { it.isNotBlank() }?.let { author ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Person,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = author,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        FilledTonalButton(
                            onClick = { onSelectResult(item) },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(UiR.string.home_search_save_action),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        if (hasNextPage) {
            FilledTonalButton(
                onClick = onLoadMore,
                enabled = !isLoadingMore,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            ) {
                if (isLoadingMore) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(
                        text = stringResource(UiR.string.home_search_load_more),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

private fun launchGoogleSongSearch(context: Context): Boolean {
    val candidates = listOf(
        Intent("com.google.android.googlequicksearchbox.MUSIC_SEARCH").apply {
            setPackage("com.google.android.googlequicksearchbox")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        },
        Intent("com.google.android.googlequicksearchbox.MUSIC_SEARCH").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        },
        Intent(RecognizerIntent.ACTION_VOICE_SEARCH_HANDS_FREE).apply {
            setPackage("com.google.android.googlequicksearchbox")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    )
    for (intent in candidates) {
        if (runCatching { context.startActivity(intent) }.isSuccess) {
            return true
        }
    }
    return false
}

private fun launchGoogleWebSearch(context: Context, query: String): Boolean {
    val uri = Uri.parse("https://www.google.com/search?q=${Uri.encode(query.trim())}")
    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching { context.startActivity(intent) }.isSuccess
}

private fun formatPlaylistDuration(seconds: Int): String {
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val secs = seconds % 60
    return if (hours > 0) {
        String.format("%d:%02d:%02d", hours, minutes, secs)
    } else {
        String.format("%d:%02d", minutes, secs)
    }
}

@Preview(name = "Home Screen - Dark", showBackground = true)
@Composable
private fun HomeScreenDarkPreview() {
    MediaSaverTheme(darkTheme = true) {
        HomeScreenContent(
            uiState = HomeUiState(
                urlInput = "https://youtube.com/watch?v=demo",
                detectedPlatform = PlatformId.YOUTUBE,
                mediaInfo = MediaInfo(
                    id = "demo",
                    platform = PlatformId.YOUTUBE,
                    title = "Clean Utility Design in Modern Android Apps",
                    thumbnailUrl = null,
                    durationSeconds = 620,
                    sourceUrl = "https://youtube.com/watch?v=demo"
                ),
                availableStreams = listOf(
                    StreamInfo(url = "s1", quality = "1080p", format = "mp4", fileSize = 45_000_000L),
                    StreamInfo(url = "s2", quality = "720p", format = "mp4", fileSize = 22_000_000L),
                    StreamInfo(url = "s3", quality = "Audio", format = "m4a", isAudioOnly = true, fileSize = 4_000_000L)
                )
            ),
            snackbarHostState = remember { SnackbarHostState() },
            onUrlChange = {},
            onProcessUrl = {},
            onPaste = {},
            onSelectStream = {},
            onStartDownload = {},
            onStartBatchDownload = {}
        )
    }
}

@Preview(name = "Home Screen - Light", showBackground = true)
@Composable
private fun HomeScreenLightPreview() {
    MediaSaverTheme(darkTheme = false) {
        HomeScreenContent(
            uiState = HomeUiState(
                urlInput = "",
                detectedPlatform = PlatformId.UNKNOWN
            ),
            snackbarHostState = remember { SnackbarHostState() },
            onUrlChange = {},
            onProcessUrl = {},
            onPaste = {},
            onSelectStream = {},
            onStartDownload = {},
            onStartBatchDownload = {}
        )
    }
}

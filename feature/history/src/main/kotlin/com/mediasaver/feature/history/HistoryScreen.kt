package com.mediasaver.feature.history

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.mediasaver.core.model.DownloadTask
import com.mediasaver.core.model.HistoryMediaTypeFilter
import com.mediasaver.core.model.HistorySortOrder
import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.UserPlaylist
import com.mediasaver.core.ui.R as UiR
import com.mediasaver.core.ui.components.AppSnackbar
import com.mediasaver.core.ui.components.EmptyState
import com.mediasaver.core.ui.components.HistoryRow
import com.mediasaver.core.ui.theme.CardShape
import com.mediasaver.core.ui.theme.ChipShape
import com.mediasaver.core.ui.theme.MediaSaverTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    modifier: Modifier = Modifier,
    onPlayInApp: ((task: DownloadTask, queue: List<DownloadTask>, isVideo: Boolean) -> Unit)? = null,
    onRequestVaultAuth: (((Boolean) -> Unit) -> Unit)? = null,
    onVaultVisibleChanged: ((Boolean) -> Unit)? = null,
    viewModel: HistoryViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var previewImageTask by remember { mutableStateOf<DownloadTask?>(null) }

    LaunchedEffect(uiState.isVaultMode, uiState.isVaultUnlocked) {
        onVaultVisibleChanged?.invoke(uiState.isVaultMode && uiState.isVaultUnlocked)
    }

    DisposableEffect(Unit) {
        onDispose {
            onVaultVisibleChanged?.invoke(false)
            previewImageTask = null
            viewModel.lockVault()
        }
    }

    LaunchedEffect(uiState.userMessage) {
        uiState.userMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissMessage()
        }
    }

    HistoryScreenContent(
        modifier = modifier,
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onClearAll = { viewModel.showClearAllDialog(true) },
        onOpenMedia = { task ->
            val path = task.filePath
            val mime = path?.takeIf { it.isNotBlank() }?.let { rawPath ->
                val uri = toMediaUri(rawPath)
                resolveMediaMimeType(context, uri, task)
            }
            val isAudio = mime?.startsWith("audio/") == true
            val isVideo = mime?.startsWith("video/") == true
            val isImage = mime?.startsWith("image/") == true
            if (isImage && !path.isNullOrBlank()) {
                previewImageTask = task
            } else if (onPlayInApp != null && !path.isNullOrBlank() && (isAudio || isVideo)) {
                val baseQueue = when {
                    uiState.isVaultMode && uiState.isVaultUnlocked -> uiState.vaultItems
                    uiState.activePlaylistId != null && uiState.activePlaylistDownloadIds.isNotEmpty() ->
                        uiState.completedItems.filter { it.id in uiState.activePlaylistDownloadIds }
                    else -> uiState.completedItems
                }
                val siblingQueue = baseQueue.filter { candidate ->
                    val cPath = candidate.filePath?.takeIf { it.isNotBlank() } ?: return@filter false
                    val cMime = resolveMediaMimeType(context, toMediaUri(cPath), candidate)
                    if (isAudio) cMime.startsWith("audio/") else cMime.startsWith("video/")
                }.ifEmpty { listOf(task) }
                onPlayInApp(task, siblingQueue, isVideo)
            } else {
                openMediaExternally(context, task)
            }
        },
        onShareMedia = { shareMedia(context, it) },
        onDeleteMedia = { viewModel.requestDeleteItem(it) },
        onToggleDeleteFileFromDevice = { viewModel.setDeleteFileFromDevice(it) },
        onConfirmDelete = { viewModel.confirmDeleteItem() },
        onCancelDelete = { viewModel.requestDeleteItem(null) },
        onConfirmClearAll = { viewModel.confirmClearAll() },
        onCancelClearAll = { viewModel.showClearAllDialog(false) },
        onToggleFavorite = { viewModel.toggleFavorite(it) },
        onSetMediaTypeFilter = { viewModel.setMediaTypeFilter(it) },
        onSetSortOrder = { viewModel.setSortOrder(it) },
        onSelectPlaylist = { viewModel.selectPlaylist(it) },
        onCreatePlaylist = { viewModel.createPlaylist(it) },
        onDeletePlaylist = { viewModel.deletePlaylist(it) },
        onAddToPlaylist = { playlistId, downloadId -> viewModel.addToPlaylist(playlistId, downloadId) },
        onPlayPlaylist = { items ->
            val playable = items.filter { candidate ->
                val p = candidate.filePath?.takeIf { it.isNotBlank() } ?: return@filter false
                val m = resolveMediaMimeType(context, toMediaUri(p), candidate)
                m.startsWith("audio/") || m.startsWith("video/")
            }
            val first = playable.firstOrNull()
            if (first != null && onPlayInApp != null) {
                val firstMime = resolveMediaMimeType(context, toMediaUri(first.filePath!!), first)
                onPlayInApp(first, playable, firstMime.startsWith("video/"))
            }
        },
        onToggleSelect = { viewModel.toggleSelection(it) },
        onClearSelection = { viewModel.clearSelection() },
        onDeleteSelected = { deleteFile -> viewModel.deleteSelected(deleteFile) },
        onAddSelectedToPlaylist = { playlistId -> viewModel.addSelectedToPlaylist(playlistId) },
        onShareSelected = { items -> shareMultipleMedia(context, items) },
        onExtractAudio = { viewModel.extractAudio(it) },
        onSplitStatus = { task, clipSeconds -> viewModel.splitVideoForStatus(task, clipSeconds) },
        onTrimVideo = { task, startMs, endMs -> viewModel.trimVideo(task, startMs, endMs) },
        onEditAudioTags = { task, title, artist, album ->
            viewModel.editAudioTags(task, title, artist, album)
        },
        onCancelToolJob = { viewModel.cancelActiveToolJob() },
        onToggleVaultMode = {
            if (uiState.isVaultMode) {
                viewModel.setVaultMode(false)
            } else {
                val auth = onRequestVaultAuth
                if (auth != null) {
                    auth { ok ->
                        if (ok) viewModel.setVaultUnlocked(true)
                    }
                } else {
                    viewModel.setVaultUnlocked(true)
                }
            }
        },
        onMoveToVault = { viewModel.moveToVault(it) },
        onRestoreFromVault = { viewModel.restoreFromVault(it) }
    )

    previewImageTask?.let { imageTask ->
        val path = imageTask.filePath
        if (!path.isNullOrBlank()) {
            InAppImageViewerDialog(
                title = imageTask.title ?: stringResource(UiR.string.history_downloaded_media),
                imageUri = toMediaUri(path),
                onDismiss = { previewImageTask = null }
            )
        }
    }
}

@Composable
private fun InAppImageViewerDialog(
    title: String,
    imageUri: Uri,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(context)
                    .data(imageUri)
                    .crossfade(true)
                    .build(),
                contentDescription = title,
                contentScale = ContentScale.Fit,
                loading = {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = Color.White)
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 64.dp, bottom = 24.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(start = 16.dp, end = 8.dp, top = 36.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(UiR.string.common_close),
                        tint = Color.White
                    )
                }
            }
        }
    }
}

@Composable
fun HistoryScreenContent(
    modifier: Modifier = Modifier,
    uiState: HistoryUiState,
    snackbarHostState: SnackbarHostState,
    onClearAll: () -> Unit,
    onOpenMedia: (DownloadTask) -> Unit,
    onShareMedia: (DownloadTask) -> Unit,
    onDeleteMedia: (DownloadTask) -> Unit,
    onToggleDeleteFileFromDevice: (Boolean) -> Unit = {},
    onConfirmDelete: () -> Unit,
    onCancelDelete: () -> Unit,
    onConfirmClearAll: () -> Unit,
    onCancelClearAll: () -> Unit,
    onToggleFavorite: (DownloadTask) -> Unit = {},
    onSetMediaTypeFilter: (HistoryMediaTypeFilter) -> Unit = {},
    onSetSortOrder: (HistorySortOrder) -> Unit = {},
    onSelectPlaylist: (String?) -> Unit = {},
    onCreatePlaylist: (String) -> Unit = {},
    onDeletePlaylist: (String) -> Unit = {},
    onAddToPlaylist: (playlistId: String, downloadId: String) -> Unit = { _, _ -> },
    onPlayPlaylist: (List<DownloadTask>) -> Unit = {},
    onToggleSelect: (String) -> Unit = {},
    onClearSelection: () -> Unit = {},
    onDeleteSelected: (Boolean) -> Unit = {},
    onAddSelectedToPlaylist: (String) -> Unit = {},
    onShareSelected: (List<DownloadTask>) -> Unit = {},
    onExtractAudio: (DownloadTask) -> Unit = {},
    onSplitStatus: (DownloadTask, Int) -> Unit = { _, _ -> },
    onTrimVideo: (DownloadTask, Long, Long) -> Unit = { _, _, _ -> },
    onEditAudioTags: (DownloadTask, String, String?, String?) -> Unit = { _, _, _, _ -> },
    onCancelToolJob: () -> Unit = {},
    onToggleVaultMode: () -> Unit = {},
    onMoveToVault: (DownloadTask) -> Unit = {},
    onRestoreFromVault: (DownloadTask) -> Unit = {}
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedPlatform by remember { mutableStateOf<PlatformId?>(null) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var playlistTargetDownloadId by remember { mutableStateOf<String?>(null) }
    var showBulkAddToPlaylistDialog by remember { mutableStateOf(false) }
    var showBulkDeleteDialog by remember { mutableStateOf(false) }
    var bulkDeleteFile by remember { mutableStateOf(false) }
    var trimTargetTask by remember { mutableStateOf<DownloadTask?>(null) }
    var editTagsTargetTask by remember { mutableStateOf<DownloadTask?>(null) }

    val haptic = LocalHapticFeedback.current

    val canHandleHistoryBack = uiState.isSelectionMode ||
        searchQuery.isNotBlank() ||
        (uiState.isVaultMode && uiState.isVaultUnlocked) ||
        uiState.activePlaylistId != null ||
        selectedPlatform != null ||
        uiState.mediaTypeFilter != HistoryMediaTypeFilter.ALL
    BackHandler(enabled = canHandleHistoryBack) {
        when {
            uiState.isSelectionMode -> onClearSelection()
            searchQuery.isNotBlank() -> searchQuery = ""
            uiState.isVaultMode && uiState.isVaultUnlocked -> onToggleVaultMode()
            uiState.activePlaylistId != null -> onSelectPlaylist(null)
            selectedPlatform != null -> selectedPlatform = null
            uiState.mediaTypeFilter != HistoryMediaTypeFilter.ALL -> onSetMediaTypeFilter(HistoryMediaTypeFilter.ALL)
        }
    }

    // Filter and sort items
    val filteredItems = remember(
        uiState.completedItems,
        searchQuery,
        selectedPlatform,
        uiState.activePlaylistId,
        uiState.activePlaylistDownloadIds,
        uiState.mediaTypeFilter,
        uiState.sortOrder
    ) {
        val filtered = uiState.completedItems.filter { item ->
            val matchesPlaylist = uiState.activePlaylistId == null ||
                item.id in uiState.activePlaylistDownloadIds
            val matchesPlatform = selectedPlatform == null || item.platform == selectedPlatform
            val matchesType = when (uiState.mediaTypeFilter) {
                HistoryMediaTypeFilter.ALL -> true
                HistoryMediaTypeFilter.FAVORITES -> item.isFavorite
                HistoryMediaTypeFilter.VIDEO,
                HistoryMediaTypeFilter.AUDIO,
                HistoryMediaTypeFilter.IMAGE -> inferMediaCategory(item) == uiState.mediaTypeFilter
            }
            val matchesSearch = searchQuery.isBlank() ||
                (item.title?.contains(searchQuery, ignoreCase = true) == true) ||
                (item.url.contains(searchQuery, ignoreCase = true))
            matchesPlaylist && matchesPlatform && matchesType && matchesSearch
        }
        when (uiState.sortOrder) {
            HistorySortOrder.NEWEST -> filtered.sortedByDescending { it.completedAt ?: it.createdAt }
            HistorySortOrder.OLDEST -> filtered.sortedBy { it.completedAt ?: it.createdAt }
            HistorySortOrder.LARGEST -> filtered.sortedByDescending {
                it.totalBytes?.takeIf { bytes -> bytes > 0L } ?: it.downloadedBytes.coerceAtLeast(0L)
            }
            HistorySortOrder.TITLE_AZ -> filtered.sortedBy { (it.title ?: "").lowercase(Locale.getDefault()) }
        }
    }

    val useDayGrouping = uiState.sortOrder == HistorySortOrder.NEWEST ||
        uiState.sortOrder == HistorySortOrder.OLDEST

    val todayLabel = stringResource(UiR.string.history_today)
    val yesterdayLabel = stringResource(UiR.string.history_yesterday)
    val earlierLabel = stringResource(UiR.string.history_earlier)

    val groupedItems = remember(filteredItems, useDayGrouping, todayLabel, yesterdayLabel, earlierLabel) {
        val groups = linkedMapOf<String, MutableList<DownloadTask>>()
        if (useDayGrouping) {
            filteredItems.forEach { task ->
                val timestamp = task.completedAt ?: task.createdAt
                val dayHeader = getDayHeader(timestamp, todayLabel, yesterdayLabel, earlierLabel)
                groups.getOrPut(dayHeader) { mutableListOf() }.add(task)
            }
        }
        groups
    }

    val activePlaylist = remember(uiState.playlists, uiState.activePlaylistId) {
        uiState.playlists.firstOrNull { it.id == uiState.activePlaylistId }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 16.dp)
        ) {
            // Header or Multi-Select Action Bar
            if (uiState.isSelectionMode) {
                Surface(
                    shape = CardShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onClearSelection) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(UiR.string.common_cancel),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Text(
                            text = stringResource(UiR.string.history_selected_items, uiState.selectedIds.size),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        IconButton(
                            onClick = {
                                val selectedItems = uiState.completedItems.filter { it.id in uiState.selectedIds }
                                onShareSelected(selectedItems)
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = stringResource(UiR.string.history_share_selected),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        IconButton(onClick = { showBulkAddToPlaylistDialog = true }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                contentDescription = stringResource(UiR.string.history_add_to_playlist),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        IconButton(
                            onClick = {
                                bulkDeleteFile = false
                                showBulkDeleteDialog = true
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = stringResource(UiR.string.history_delete_selected),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            } else {
                // Screen Header: Title + Vault chip + Clear All button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (uiState.isVaultMode && uiState.isVaultUnlocked) {
                                stringResource(UiR.string.vault_title)
                            } else {
                                stringResource(UiR.string.history_title)
                            },
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (uiState.isVaultMode && uiState.isVaultUnlocked) {
                                stringResource(UiR.string.vault_subtitle)
                            } else {
                                stringResource(UiR.string.history_subtitle)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val vaultActive = uiState.isVaultMode && uiState.isVaultUnlocked
                        FilterChip(
                            selected = vaultActive,
                            onClick = onToggleVaultMode,
                            leadingIcon = {
                                Icon(
                                    imageVector = if (vaultActive) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = stringResource(UiR.string.vault_chip_label),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (vaultActive) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            shape = ChipShape,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                        if (!vaultActive && uiState.completedItems.isNotEmpty()) {
                            IconButton(onClick = onClearAll) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteSweep,
                                    contentDescription = stringResource(UiR.string.history_clear_all),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }

            if (uiState.isLoading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else if (uiState.isVaultMode && uiState.isVaultUnlocked) {
                if (uiState.vaultItems.isEmpty()) {
                    EmptyState(
                        icon = Icons.Rounded.Lock,
                        title = stringResource(UiR.string.vault_empty_title),
                        description = stringResource(UiR.string.vault_empty_description),
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(
                            items = uiState.vaultItems,
                            key = { "vault_${it.id}" }
                        ) { item ->
                            HistoryRow(
                                task = item,
                                onOpen = { onOpenMedia(item) },
                                onShare = { onShareMedia(item) },
                                onDelete = { onDeleteMedia(item) },
                                onToggleVault = { onRestoreFromVault(item) },
                                isVaultItem = true
                            )
                        }
                    }
                }
            } else if (uiState.completedItems.isEmpty()) {
                EmptyState(
                    icon = Icons.Rounded.History,
                    title = stringResource(UiR.string.history_empty_title),
                    description = stringResource(UiR.string.history_empty_description),
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                // Compact storage usage summary bar
                Surface(
                    shape = ChipShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Storage,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(UiR.string.history_storage_summary_title),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = stringResource(
                                UiR.string.history_storage_summary_value,
                                uiState.totalItemCount,
                                formatStorageBytes(uiState.totalStorageBytes)
                            ),
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Search field
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text(
                            text = stringResource(UiR.string.history_search_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Rounded.Clear,
                                    contentDescription = stringResource(UiR.string.history_clear_search),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = CircleShape,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                    )
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Media Type Filter Chips + Sort dropdown
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val typeFilters = listOf(
                        HistoryMediaTypeFilter.ALL to stringResource(UiR.string.history_all),
                        HistoryMediaTypeFilter.FAVORITES to stringResource(UiR.string.history_filter_favorites),
                        HistoryMediaTypeFilter.VIDEO to stringResource(UiR.string.history_filter_video),
                        HistoryMediaTypeFilter.AUDIO to stringResource(UiR.string.history_filter_audio),
                        HistoryMediaTypeFilter.IMAGE to stringResource(UiR.string.history_filter_image)
                    )
                    typeFilters.forEach { (filter, label) ->
                        val isSelected = uiState.mediaTypeFilter == filter
                        FilterChip(
                            selected = isSelected,
                            onClick = { onSetMediaTypeFilter(filter) },
                            leadingIcon = if (filter == HistoryMediaTypeFilter.FAVORITES) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Favorite,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            } else {
                                null
                            },
                            label = {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            shape = ChipShape,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                labelColor = MaterialTheme.colorScheme.onSurface,
                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        )
                    }

                    Box {
                        val sortLabel = when (uiState.sortOrder) {
                            HistorySortOrder.NEWEST -> stringResource(UiR.string.history_sort_newest)
                            HistorySortOrder.OLDEST -> stringResource(UiR.string.history_sort_oldest)
                            HistorySortOrder.LARGEST -> stringResource(UiR.string.history_sort_largest)
                            HistorySortOrder.TITLE_AZ -> stringResource(UiR.string.history_sort_title)
                        }
                        FilterChip(
                            selected = uiState.sortOrder != HistorySortOrder.NEWEST,
                            onClick = { showSortMenu = true },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Sort,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = sortLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium
                                )
                            },
                            shape = ChipShape
                        )
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false }
                        ) {
                            listOf(
                                HistorySortOrder.NEWEST to UiR.string.history_sort_newest,
                                HistorySortOrder.OLDEST to UiR.string.history_sort_oldest,
                                HistorySortOrder.LARGEST to UiR.string.history_sort_largest,
                                HistorySortOrder.TITLE_AZ to UiR.string.history_sort_title
                            ).forEach { (order, resId) ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(resId)) },
                                    onClick = {
                                        showSortMenu = false
                                        onSetSortOrder(order)
                                    }
                                )
                            }
                        }
                    }
                }

                // Playlists horizontal bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = false,
                        onClick = { showCreatePlaylistDialog = true },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(UiR.string.history_new_playlist),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        },
                        shape = ChipShape
                    )
                    uiState.playlists.forEach { playlist ->
                        val isSelected = uiState.activePlaylistId == playlist.id
                        FilterChip(
                            selected = isSelected,
                            onClick = { onSelectPlaylist(playlist.id) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = "${playlist.name} (${playlist.itemCount})",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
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
                    if (activePlaylist != null) {
                        if (filteredItems.isNotEmpty()) {
                            FilterChip(
                                selected = false,
                                onClick = { onPlayPlaylist(filteredItems) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(UiR.string.history_play_playlist),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                shape = ChipShape
                            )
                        }
                        IconButton(
                            onClick = { onDeletePlaylist(activePlaylist.id) },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = stringResource(UiR.string.history_delete),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // Horizontal platform FilterChips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val platforms = listOf(
                        null to stringResource(UiR.string.history_all),
                        PlatformId.YOUTUBE to "YouTube",
                        PlatformId.TIKTOK to "TikTok",
                        PlatformId.WHATSAPP to "WhatsApp",
                        PlatformId.INSTAGRAM to "Instagram",
                        PlatformId.FACEBOOK to "Facebook",
                        PlatformId.TWITTER to "X",
                        PlatformId.PINTEREST to "Pinterest",
                        PlatformId.REDDIT to "Reddit",
                        PlatformId.SOUNDCLOUD to "SoundCloud"
                    )

                    platforms.forEach { (platform, label) ->
                        val isSelected = selectedPlatform == platform
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedPlatform = if (isSelected) null else platform },
                            label = {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            shape = ChipShape,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                labelColor = MaterialTheme.colorScheme.onSurface,
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                selectedBorderColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // List of HistoryRow
                if (filteredItems.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(UiR.string.history_no_matches),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (useDayGrouping) {
                            groupedItems.forEach { (dayHeader, itemsInDay) ->
                                item(key = "header_$dayHeader") {
                                    Text(
                                        text = dayHeader,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(top = 10.dp, bottom = 4.dp, start = 4.dp)
                                    )
                                }
                                items(
                                    items = itemsInDay,
                                    key = { it.id }
                                ) { item ->
                                    val isLocalVideo = isLocalVideoTask(item)
                                    val isEditableAudio = isEditableM4aAudioTask(item)
                                    HistoryRow(
                                        task = item,
                                        onOpen = { onOpenMedia(item) },
                                        onShare = { onShareMedia(item) },
                                        onDelete = { onDeleteMedia(item) },
                                        onToggleFavorite = { onToggleFavorite(item) },
                                        onAddToPlaylist = { playlistTargetDownloadId = item.id },
                                        onExtractAudio = { onExtractAudio(item) },
                                        onSplitStatus = { clipSec -> onSplitStatus(item, clipSec) },
                                        onTrimVideo = { trimTargetTask = item },
                                        onEditAudioTags = { editTagsTargetTask = item },
                                        onToggleVault = { onMoveToVault(item) },
                                        showVideoTools = isLocalVideo,
                                        showAudioTagTool = isEditableAudio,
                                        isSelectionMode = uiState.isSelectionMode,
                                        isSelected = item.id in uiState.selectedIds,
                                        onToggleSelect = { onToggleSelect(item.id) },
                                        onLongPress = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onToggleSelect(item.id)
                                        }
                                    )
                                }
                            }
                        } else {
                            items(
                                items = filteredItems,
                                key = { it.id }
                            ) { item ->
                                val isLocalVideo = isLocalVideoTask(item)
                                val isEditableAudio = isEditableM4aAudioTask(item)
                                HistoryRow(
                                    task = item,
                                    onOpen = { onOpenMedia(item) },
                                    onShare = { onShareMedia(item) },
                                    onDelete = { onDeleteMedia(item) },
                                    onToggleFavorite = { onToggleFavorite(item) },
                                    onAddToPlaylist = { playlistTargetDownloadId = item.id },
                                    onExtractAudio = { onExtractAudio(item) },
                                    onSplitStatus = { clipSec -> onSplitStatus(item, clipSec) },
                                    onTrimVideo = { trimTargetTask = item },
                                    onEditAudioTags = { editTagsTargetTask = item },
                                    onToggleVault = { onMoveToVault(item) },
                                    showVideoTools = isLocalVideo,
                                    showAudioTagTool = isEditableAudio,
                                    isSelectionMode = uiState.isSelectionMode,
                                    isSelected = item.id in uiState.selectedIds,
                                    onToggleSelect = { onToggleSelect(item.id) },
                                    onLongPress = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onToggleSelect(item.id)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter)
        ) { snackbarData ->
            AppSnackbar(snackbarData = snackbarData)
        }
    }

    // Confirm Single Delete Dialog
    uiState.itemPendingDelete?.let { pendingItem ->
        AlertDialog(
            onDismissRequest = onCancelDelete,
            shape = CardShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            title = {
                Text(
                    text = stringResource(UiR.string.history_delete_dialog_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(UiR.string.history_delete_dialog_message),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (!pendingItem.filePath.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onToggleDeleteFileFromDevice(!uiState.deleteFileFromDevice)
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = uiState.deleteFileFromDevice,
                                onCheckedChange = onToggleDeleteFileFromDevice
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(UiR.string.history_delete_also_file),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(UiR.string.history_delete_also_file_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onConfirmDelete()
                }) {
                    Text(stringResource(UiR.string.history_delete), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = onCancelDelete) {
                    Text(stringResource(UiR.string.common_cancel))
                }
            }
        )
    }

    // Confirm Bulk Delete Dialog
    if (showBulkDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showBulkDeleteDialog = false },
            shape = CardShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            title = {
                Text(
                    text = stringResource(UiR.string.history_delete_dialog_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(UiR.string.history_selected_items, uiState.selectedIds.size),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { bulkDeleteFile = !bulkDeleteFile },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = bulkDeleteFile,
                            onCheckedChange = { bulkDeleteFile = it }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(UiR.string.history_delete_also_file),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    showBulkDeleteDialog = false
                    onDeleteSelected(bulkDeleteFile)
                }) {
                    Text(stringResource(UiR.string.history_delete), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDeleteDialog = false }) {
                    Text(stringResource(UiR.string.common_cancel))
                }
            }
        )
    }

    // Confirm Clear All Dialog
    if (uiState.showClearAllDialog) {
        AlertDialog(
            onDismissRequest = onCancelClearAll,
            shape = CardShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            title = {
                Text(
                    text = stringResource(UiR.string.history_clear_dialog_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = stringResource(UiR.string.history_clear_dialog_message),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onConfirmClearAll()
                }) {
                    Text(stringResource(UiR.string.history_clear_all_button), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = onCancelClearAll) {
                    Text(stringResource(UiR.string.common_cancel))
                }
            }
        )
    }

    // Create Playlist Dialog
    if (showCreatePlaylistDialog) {
        CreatePlaylistDialog(
            onDismiss = { showCreatePlaylistDialog = false },
            onCreate = { name ->
                showCreatePlaylistDialog = false
                onCreatePlaylist(name)
            }
        )
    }

    // Add Single Item to Playlist Dialog
    playlistTargetDownloadId?.let { targetId ->
        AddToPlaylistDialog(
            playlists = uiState.playlists,
            onDismiss = { playlistTargetDownloadId = null },
            onSelectPlaylist = { playlistId ->
                playlistTargetDownloadId = null
                onAddToPlaylist(playlistId, targetId)
            },
            onRequestNewPlaylist = {
                playlistTargetDownloadId = null
                showCreatePlaylistDialog = true
            }
        )
    }

    // Add Selected Items to Playlist Dialog
    if (showBulkAddToPlaylistDialog) {
        AddToPlaylistDialog(
            playlists = uiState.playlists,
            onDismiss = { showBulkAddToPlaylistDialog = false },
            onSelectPlaylist = { playlistId ->
                showBulkAddToPlaylistDialog = false
                onAddSelectedToPlaylist(playlistId)
            },
            onRequestNewPlaylist = {
                showBulkAddToPlaylistDialog = false
                showCreatePlaylistDialog = true
            }
        )
    }

    // Trim Video Dialog
    trimTargetTask?.let { target ->
        val context = LocalContext.current
        var resolvedDurationMs by remember(target.id, target.filePath) {
            mutableStateOf((target.durationSeconds ?: 0).coerceAtLeast(0) * 1_000L)
        }
        LaunchedEffect(target.id, target.filePath) {
            if (resolvedDurationMs <= 1_000L && !target.filePath.isNullOrBlank()) {
                val probed = withContext(Dispatchers.IO) {
                    probeVideoDurationMs(context, target.filePath!!)
                }
                if (probed > 1_000L) resolvedDurationMs = probed
            }
        }
        Dialog(onDismissRequest = { trimTargetTask = null }) {
            TrimVideoDialogContent(
                title = target.title ?: stringResource(UiR.string.history_downloaded_media),
                durationMs = resolvedDurationMs.coerceAtLeast(2_000L),
                onDismiss = { trimTargetTask = null },
                onConfirmTrim = { startMs, endMs ->
                    trimTargetTask = null
                    onTrimVideo(target, startMs, endMs)
                }
            )
        }
    }

    // Edit Audio Tags Dialog
    editTagsTargetTask?.let { target ->
        Dialog(onDismissRequest = { editTagsTargetTask = null }) {
            EditAudioTagsDialogContent(
                initialTitle = target.title.orEmpty(),
                initialArtist = target.artist.orEmpty(),
                initialAlbum = target.album.orEmpty(),
                onDismiss = { editTagsTargetTask = null },
                onSave = { title, artist, album ->
                    editTagsTargetTask = null
                    onEditAudioTags(target, title, artist, album)
                }
            )
        }
    }

    // Offline Studio Progress Dialog
    uiState.toolProgressLabel?.let { label ->
        AlertDialog(
            onDismissRequest = {},
            shape = CardShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            title = {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val pct = uiState.toolProgressPercent
                    if (pct != null && pct in 0..100) {
                        LinearProgressIndicator(
                            progress = { pct / 100f },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "$pct%",
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = onCancelToolJob) {
                    Text(stringResource(UiR.string.common_cancel))
                }
            }
        )
    }
}

@Composable
private fun CreatePlaylistDialog(
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        CreatePlaylistDialogContent(
            onDismiss = onDismiss,
            onCreate = onCreate
        )
    }
}

@Composable
internal fun CreatePlaylistDialogContent(
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    Surface(
        shape = CardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 6.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(UiR.string.history_new_playlist),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= 60) name = it },
                singleLine = true,
                placeholder = { Text(stringResource(UiR.string.history_playlist_name_hint)) },
                shape = ChipShape,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(UiR.string.common_cancel))
                }
                Spacer(modifier = Modifier.width(8.dp))
                TextButton(
                    onClick = { onCreate(name.trim()) },
                    enabled = name.isNotBlank()
                ) {
                    Text(stringResource(UiR.string.history_create), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun AddToPlaylistDialog(
    playlists: List<UserPlaylist>,
    onDismiss: () -> Unit,
    onSelectPlaylist: (String) -> Unit,
    onRequestNewPlaylist: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = CardShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        title = {
            Text(
                text = stringResource(UiR.string.history_add_to_playlist),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            if (playlists.isEmpty()) {
                Text(
                    text = stringResource(UiR.string.history_no_playlists),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    playlists.forEach { playlist ->
                        Surface(
                            shape = ChipShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectPlaylist(playlist.id) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = playlist.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${playlist.itemCount}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onRequestNewPlaylist) {
                Text(stringResource(UiR.string.history_new_playlist), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(UiR.string.common_cancel))
            }
        }
    )
}

internal fun inferMediaCategory(task: DownloadTask): HistoryMediaTypeFilter {
    val mime = task.mimeType?.lowercase(Locale.ROOT).orEmpty()
    when {
        mime.startsWith("video/") -> return HistoryMediaTypeFilter.VIDEO
        mime.startsWith("audio/") -> return HistoryMediaTypeFilter.AUDIO
        mime.startsWith("image/") -> return HistoryMediaTypeFilter.IMAGE
    }
    val ext = task.selectedFormat?.lowercase(Locale.ROOT)?.trim()?.takeIf { it.isNotBlank() }
        ?: task.filePath?.takeUnless { it.startsWith("content://") }?.let { File(it).extension.lowercase(Locale.ROOT) }
    when (ext) {
        "mp4", "mpeg-4", "webm", "mkv", "mov" -> return HistoryMediaTypeFilter.VIDEO
        "m4a", "mp3", "aac", "ogg", "opus", "wav" -> return HistoryMediaTypeFilter.AUDIO
        "jpg", "jpeg", "png", "webp", "gif" -> return HistoryMediaTypeFilter.IMAGE
    }
    val path = task.filePath.orEmpty()
    return when {
        "/video/" in path -> HistoryMediaTypeFilter.VIDEO
        "/audio/" in path -> HistoryMediaTypeFilter.AUDIO
        "/images/" in path -> HistoryMediaTypeFilter.IMAGE
        else -> HistoryMediaTypeFilter.VIDEO
    }
}

private fun isLocalVideoTask(task: DownloadTask): Boolean {
    val path = task.filePath?.takeIf { it.isNotBlank() } ?: return false
    if (path.startsWith("https://", ignoreCase = true)) return false
    return inferMediaCategory(task) == HistoryMediaTypeFilter.VIDEO
}

private fun isEditableM4aAudioTask(task: DownloadTask): Boolean {
    val path = task.filePath?.takeIf { it.isNotBlank() } ?: return false
    if (path.startsWith("https://", ignoreCase = true)) return false
    if (inferMediaCategory(task) != HistoryMediaTypeFilter.AUDIO) return false
    val ext = task.selectedFormat?.lowercase(Locale.ROOT)?.trim().orEmpty()
    val mime = task.mimeType?.lowercase(Locale.ROOT).orEmpty()
    return ext == "m4a" || ext == "mp4" || mime == "audio/mp4" || mime == "audio/x-m4a" ||
        path.endsWith(".m4a", ignoreCase = true)
}

private fun probeVideoDurationMs(context: Context, rawPath: String): Long = runCatching {
    val retriever = MediaMetadataRetriever()
    try {
        when {
            rawPath.startsWith("content://") -> retriever.setDataSource(context, Uri.parse(rawPath))
            rawPath.startsWith("file://") -> retriever.setDataSource(Uri.parse(rawPath).path)
            else -> retriever.setDataSource(rawPath)
        }
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
    } finally {
        runCatching { retriever.release() }
    }
}.getOrDefault(0L)

private fun formatClipTimestamp(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

@Composable
internal fun TrimVideoDialogContent(
    title: String,
    durationMs: Long,
    onDismiss: () -> Unit,
    onConfirmTrim: (startMs: Long, endMs: Long) -> Unit
) {
    val safeDuration = durationMs.coerceAtLeast(2_000L).toFloat()
    var range by remember(durationMs) { mutableStateOf(0f..safeDuration) }
    val startMs = range.start.toLong().coerceAtLeast(0L)
    val endMs = range.endInclusive.toLong().coerceAtLeast(startMs)
    val clipSeconds = ((endMs - startMs) / 1000L).coerceAtLeast(0L)
    val isValid = (endMs - startMs) >= 1_000L

    Surface(
        shape = CardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 6.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = stringResource(UiR.string.history_trim_video_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = stringResource(
                    UiR.string.history_trim_range_label,
                    formatClipTimestamp(startMs),
                    formatClipTimestamp(endMs),
                    clipSeconds.toInt()
                ),
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            RangeSlider(
                value = range,
                onValueChange = { next ->
                    if (next.endInclusive - next.start >= 1_000f) {
                        range = next
                    }
                },
                valueRange = 0f..safeDuration,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(UiR.string.common_cancel))
                }
                Spacer(modifier = Modifier.width(8.dp))
                TextButton(
                    onClick = { onConfirmTrim(startMs, endMs) },
                    enabled = isValid
                ) {
                    Text(stringResource(UiR.string.history_trim_action), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
internal fun EditAudioTagsDialogContent(
    initialTitle: String,
    initialArtist: String,
    initialAlbum: String,
    onDismiss: () -> Unit,
    onSave: (title: String, artist: String?, album: String?) -> Unit
) {
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    var artist by remember(initialArtist) { mutableStateOf(initialArtist) }
    var album by remember(initialAlbum) { mutableStateOf(initialAlbum) }

    Surface(
        shape = CardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 6.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(UiR.string.history_edit_audio_tags),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            OutlinedTextField(
                value = title,
                onValueChange = { if (it.length <= 120) title = it },
                singleLine = true,
                label = { Text(stringResource(UiR.string.history_tag_title)) },
                shape = ChipShape,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = artist,
                onValueChange = { if (it.length <= 80) artist = it },
                singleLine = true,
                label = { Text(stringResource(UiR.string.history_tag_artist)) },
                shape = ChipShape,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = album,
                onValueChange = { if (it.length <= 80) album = it },
                singleLine = true,
                label = { Text(stringResource(UiR.string.history_tag_album)) },
                shape = ChipShape,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(UiR.string.common_cancel))
                }
                Spacer(modifier = Modifier.width(8.dp))
                TextButton(
                    onClick = {
                        onSave(
                            title.trim(),
                            artist.trim().takeIf { it.isNotEmpty() },
                            album.trim().takeIf { it.isNotEmpty() }
                        )
                    },
                    enabled = title.isNotBlank()
                ) {
                    Text(stringResource(UiR.string.history_tag_save), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun toMediaUri(rawPath: String): Uri =
    if (rawPath.startsWith("content://") || rawPath.startsWith("file://")) {
        Uri.parse(rawPath)
    } else {
        Uri.fromFile(File(rawPath))
    }

private fun formatStorageBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    if (bytes < 1024L) return "$bytes B"
    val exp = (Math.log(bytes.toDouble()) / Math.log(1024.0)).toInt().coerceIn(1, 6)
    val pre = "KMGTPE"[exp - 1]
    return String.format(Locale.US, "%.1f %sB", bytes / Math.pow(1024.0, exp.toDouble()), pre)
}

private fun getDayHeader(
    timestamp: Long,
    todayLabel: String,
    yesterdayLabel: String,
    earlierLabel: String
): String {
    if (timestamp <= 0L) return earlierLabel

    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = timestamp }

    val isToday = now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)

    if (isToday) return todayLabel

    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    val isYesterday = yesterday.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        yesterday.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)

    if (isYesterday) return yesterdayLabel

    val sdf = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
    return sdf.format(Date(timestamp))
}

internal fun resolveMediaMimeType(context: Context, uri: Uri, task: DownloadTask): String {
    task.mimeType?.takeIf { it.isNotBlank() }?.let { return it }
    if (uri.scheme == "content") {
        runCatching { context.contentResolver.getType(uri) }.getOrNull()?.takeIf { it.isNotBlank() }?.let { return it }
    }
    val ext = task.selectedFormat?.lowercase()?.trim()?.takeIf { it.isNotBlank() }
        ?: task.filePath?.takeUnless { it.startsWith("content://") }?.let { File(it).extension.lowercase().trim() }
    when (ext) {
        "jpg", "jpeg" -> return "image/jpeg"
        "png" -> return "image/png"
        "webp" -> return "image/webp"
        "gif" -> return "image/gif"
        "m4a" -> return "audio/mp4"
        "mp3" -> return "audio/mpeg"
        "aac" -> return "audio/aac"
        "ogg" -> return "audio/ogg"
        "mp4", "mpeg-4" -> return "video/mp4"
        "webm" -> return "video/webm"
    }
    val path = task.filePath.orEmpty()
    return when {
        "/images/" in path -> "image/*"
        "/audio/" in path -> "audio/*"
        "/video/" in path -> "video/*"
        else -> "*/*"
    }
}

fun openMediaExternally(context: Context, task: DownloadTask) {
    val path = task.filePath ?: return
    try {
        if (path.startsWith("https://", ignoreCase = true)) {
            val targetUrl = task.url.takeIf { it.startsWith("https://", ignoreCase = true) } ?: path
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Open media"))
            return
        }
        val uri = if (path.startsWith("content://")) {
            Uri.parse(path)
        } else {
            val file = File(path)
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
        }

        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, resolveMediaMimeType(context, uri, task))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Open media"))
    } catch (_: Exception) {}
}

private fun shareMedia(context: Context, task: DownloadTask) {
    val path = task.filePath ?: return
    try {
        val uri = if (path.startsWith("content://")) {
            Uri.parse(path)
        } else {
            val file = File(path)
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
        }

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = resolveMediaMimeType(context, uri, task)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share media"))
    } catch (_: Exception) {}
}

private fun shareMultipleMedia(context: Context, tasks: List<DownloadTask>) {
    if (tasks.size == 1) {
        shareMedia(context, tasks.first())
        return
    }
    val uris = ArrayList<Uri>()
    tasks.forEach { task ->
        val path = task.filePath?.takeIf { it.isNotBlank() } ?: return@forEach
        runCatching {
            if (path.startsWith("content://")) {
                Uri.parse(path)
            } else {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(path))
            }
        }.getOrNull()?.let(uris::add)
    }
    if (uris.isEmpty()) return
    try {
        val shareIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "*/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share media"))
    } catch (_: Exception) {}
}

@Preview(name = "History Screen - Dark", showBackground = true)
@Composable
private fun HistoryScreenDarkPreview() {
    MediaSaverTheme(darkTheme = true) {
        HistoryScreenContent(
            uiState = HistoryUiState(
                completedItems = listOf(
                    DownloadTask(
                        id = "1",
                        url = "https://youtube.com/watch?v=1",
                        platform = PlatformId.YOUTUBE,
                        mediaId = "1",
                        title = "Preview of Saved YouTube Video",
                        downloadedBytes = 14_500_000L,
                        totalBytes = 14_500_000L,
                        completedAt = System.currentTimeMillis()
                    ),
                    DownloadTask(
                        id = "2",
                        url = "https://tiktok.com/@user/1",
                        platform = PlatformId.TIKTOK,
                        mediaId = "2",
                        title = "TikTok Comedy Skit",
                        downloadedBytes = 5_200_000L,
                        totalBytes = 5_200_000L,
                        completedAt = System.currentTimeMillis() - 86400000L
                    )
                )
            ),
            snackbarHostState = remember { SnackbarHostState() },
            onClearAll = {},
            onOpenMedia = {},
            onShareMedia = {},
            onDeleteMedia = {},
            onConfirmDelete = {},
            onCancelDelete = {},
            onConfirmClearAll = {},
            onCancelClearAll = {}
        )
    }
}

@Preview(name = "History Screen - Light", showBackground = true)
@Composable
private fun HistoryScreenLightPreview() {
    MediaSaverTheme(darkTheme = false) {
        HistoryScreenContent(
            uiState = HistoryUiState(completedItems = emptyList()),
            snackbarHostState = remember { SnackbarHostState() },
            onClearAll = {},
            onOpenMedia = {},
            onShareMedia = {},
            onDeleteMedia = {},
            onConfirmDelete = {},
            onCancelDelete = {},
            onConfirmClearAll = {},
            onCancelClearAll = {}
        )
    }
}

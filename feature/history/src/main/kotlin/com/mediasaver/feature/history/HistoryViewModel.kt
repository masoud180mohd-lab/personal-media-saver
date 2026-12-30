package com.mediasaver.feature.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediasaver.core.domain.usecase.AddToPlaylistUseCase
import com.mediasaver.core.domain.usecase.ClearHistoryUseCase
import com.mediasaver.core.domain.usecase.CreatePlaylistUseCase
import com.mediasaver.core.domain.usecase.DeleteDownloadUseCase
import com.mediasaver.core.domain.usecase.DeletePlaylistUseCase
import com.mediasaver.core.domain.usecase.EditAudioTagsUseCase
import com.mediasaver.core.domain.usecase.ExtractAudioFromVideoUseCase
import com.mediasaver.core.domain.usecase.GetDownloadHistoryUseCase
import com.mediasaver.core.domain.usecase.MoveToVaultUseCase
import com.mediasaver.core.domain.usecase.ObservePlaylistDownloadIdsUseCase
import com.mediasaver.core.domain.usecase.ObservePlaylistsUseCase
import com.mediasaver.core.domain.usecase.ObserveVaultDownloadsUseCase
import com.mediasaver.core.domain.usecase.RemoveFromPlaylistUseCase
import com.mediasaver.core.domain.usecase.RestoreFromVaultUseCase
import com.mediasaver.core.domain.usecase.SplitVideoForStatusUseCase
import com.mediasaver.core.domain.usecase.ToggleFavoriteUseCase
import com.mediasaver.core.domain.usecase.TrimVideoUseCase
import com.mediasaver.core.model.DownloadTask
import com.mediasaver.core.model.HistoryMediaTypeFilter
import com.mediasaver.core.model.HistorySortOrder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val getDownloadHistoryUseCase: GetDownloadHistoryUseCase,
    private val deleteDownloadUseCase: DeleteDownloadUseCase,
    private val clearHistoryUseCase: ClearHistoryUseCase,
    private val toggleFavoriteUseCase: ToggleFavoriteUseCase,
    private val observePlaylistsUseCase: ObservePlaylistsUseCase,
    private val observePlaylistDownloadIdsUseCase: ObservePlaylistDownloadIdsUseCase,
    private val createPlaylistUseCase: CreatePlaylistUseCase,
    private val deletePlaylistUseCase: DeletePlaylistUseCase,
    private val addToPlaylistUseCase: AddToPlaylistUseCase,
    private val removeFromPlaylistUseCase: RemoveFromPlaylistUseCase,
    private val extractAudioFromVideoUseCase: ExtractAudioFromVideoUseCase,
    private val splitVideoForStatusUseCase: SplitVideoForStatusUseCase,
    private val trimVideoUseCase: TrimVideoUseCase,
    private val editAudioTagsUseCase: EditAudioTagsUseCase,
    private val observeVaultDownloadsUseCase: ObserveVaultDownloadsUseCase,
    private val moveToVaultUseCase: MoveToVaultUseCase,
    private val restoreFromVaultUseCase: RestoreFromVaultUseCase
) : ViewModel() {

    private data class DialogState(
        val showClearAll: Boolean = false,
        val pendingDelete: DownloadTask? = null,
        val deleteFile: Boolean = false
    )

    private data class LibraryControls(
        val activePlaylistId: String? = null,
        val mediaTypeFilter: HistoryMediaTypeFilter = HistoryMediaTypeFilter.ALL,
        val sortOrder: HistorySortOrder = HistorySortOrder.NEWEST,
        val selectedIds: Set<String> = emptySet()
    )

    private data class ToolProgressState(
        val label: String? = null,
        val percent: Int? = null
    )

    private data class VaultState(
        val isVaultMode: Boolean = false,
        val isVaultUnlocked: Boolean = false
    )

    private val _dialogState = MutableStateFlow(DialogState())
    private val _libraryControls = MutableStateFlow(LibraryControls())
    private val _toolState = MutableStateFlow(ToolProgressState())
    private val _vaultState = MutableStateFlow(VaultState())
    private val _userMessage = MutableStateFlow<String?>(null)
    private var activeToolJob: Job? = null

    private val activePlaylistIdsFlow = _libraryControls
        .map { it.activePlaylistId }
        .flatMapLatest { playlistId ->
            if (playlistId == null) {
                flowOf(emptySet())
            } else {
                observePlaylistDownloadIdsUseCase(playlistId).map { it.toSet() }
            }
        }

    val uiState: StateFlow<HistoryUiState> = combine(
        combine(
            getDownloadHistoryUseCase(),
            observePlaylistsUseCase(),
            activePlaylistIdsFlow,
            observeVaultDownloadsUseCase()
        ) { historyItems, playlists, playlistIds, vaultItems ->
            Quad(historyItems, playlists, playlistIds, vaultItems)
        },
        _dialogState,
        _libraryControls,
        combine(_toolState, _vaultState) { tool, vault -> tool to vault },
        _userMessage
    ) { (historyItems, playlists, playlistIds, vaultItems), dialogs, controls, (tool, vault), message ->
        val validPlaylistId = controls.activePlaylistId?.takeIf { id -> playlists.any { it.id == id } }
        val validSelected = controls.selectedIds.intersect(historyItems.mapTo(hashSetOf()) { it.id })
        HistoryUiState(
            completedItems = historyItems,
            isLoading = false,
            showClearAllDialog = dialogs.showClearAll,
            itemPendingDelete = dialogs.pendingDelete,
            deleteFileFromDevice = dialogs.deleteFile,
            userMessage = message,
            playlists = playlists,
            activePlaylistId = validPlaylistId,
            activePlaylistDownloadIds = if (validPlaylistId != null) playlistIds else emptySet(),
            mediaTypeFilter = controls.mediaTypeFilter,
            sortOrder = controls.sortOrder,
            selectedIds = validSelected,
            toolProgressLabel = tool.label,
            toolProgressPercent = tool.percent,
            vaultItems = vaultItems,
            isVaultMode = vault.isVaultMode,
            isVaultUnlocked = vault.isVaultUnlocked
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = HistoryUiState(isLoading = true)
    )

    fun requestDeleteItem(task: DownloadTask?) {
        _dialogState.update { it.copy(pendingDelete = task, deleteFile = false) }
    }

    fun setDeleteFileFromDevice(deleteFile: Boolean) {
        _dialogState.update { it.copy(deleteFile = deleteFile) }
    }

    fun confirmDeleteItem() {
        val dialogs = _dialogState.value
        val item = dialogs.pendingDelete ?: return
        val shouldDeleteFile = dialogs.deleteFile
        viewModelScope.launch {
            try {
                val fileDeleted = deleteDownloadUseCase(item.id, deleteFile = shouldDeleteFile)
                _dialogState.update { it.copy(pendingDelete = null, deleteFile = false) }
                _userMessage.value = when {
                    shouldDeleteFile && fileDeleted -> "Deleted from history and device"
                    shouldDeleteFile -> "Removed from history (file already missing or protected)"
                    else -> "Item removed from history"
                }
            } catch (e: Exception) {
                _userMessage.value = "Failed to remove item: ${e.localizedMessage}"
            }
        }
    }

    fun showClearAllDialog(show: Boolean) {
        _dialogState.update { it.copy(showClearAll = show) }
    }

    fun confirmClearAll() {
        viewModelScope.launch {
            try {
                clearHistoryUseCase()
                _dialogState.update { it.copy(showClearAll = false) }
                _libraryControls.update { it.copy(selectedIds = emptySet(), activePlaylistId = null) }
                _userMessage.value = "History cleared"
            } catch (e: Exception) {
                _userMessage.value = "Failed to clear history: ${e.localizedMessage}"
            }
        }
    }

    fun toggleFavorite(task: DownloadTask) {
        viewModelScope.launch {
            try {
                toggleFavoriteUseCase(task.id, !task.isFavorite)
            } catch (e: Exception) {
                _userMessage.value = "Failed to update favorite: ${e.localizedMessage}"
            }
        }
    }

    fun setMediaTypeFilter(filter: HistoryMediaTypeFilter) {
        _libraryControls.update { it.copy(mediaTypeFilter = filter) }
    }

    fun setSortOrder(order: HistorySortOrder) {
        _libraryControls.update { it.copy(sortOrder = order) }
    }

    fun selectPlaylist(playlistId: String?) {
        _libraryControls.update {
            val next = if (it.activePlaylistId == playlistId) null else playlistId
            it.copy(activePlaylistId = next, selectedIds = emptySet())
        }
    }

    fun createPlaylist(name: String) {
        viewModelScope.launch {
            createPlaylistUseCase(name)
                .onSuccess { created ->
                    _userMessage.value = "Created playlist \"${created.name}\""
                }
                .onFailure { e ->
                    _userMessage.value = e.localizedMessage ?: "Failed to create playlist"
                }
        }
    }

    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch {
            try {
                deletePlaylistUseCase(playlistId)
                _libraryControls.update {
                    if (it.activePlaylistId == playlistId) it.copy(activePlaylistId = null) else it
                }
                _userMessage.value = "Playlist deleted"
            } catch (e: Exception) {
                _userMessage.value = "Failed to delete playlist: ${e.localizedMessage}"
            }
        }
    }

    fun addToPlaylist(playlistId: String, downloadId: String) {
        viewModelScope.launch {
            try {
                addToPlaylistUseCase(playlistId, downloadId)
                _userMessage.value = "Added to playlist"
            } catch (e: Exception) {
                _userMessage.value = "Failed to add to playlist: ${e.localizedMessage}"
            }
        }
    }

    fun removeFromPlaylist(playlistId: String, downloadId: String) {
        viewModelScope.launch {
            try {
                removeFromPlaylistUseCase(playlistId, downloadId)
                _userMessage.value = "Removed from playlist"
            } catch (e: Exception) {
                _userMessage.value = "Failed to remove from playlist: ${e.localizedMessage}"
            }
        }
    }

    fun toggleSelection(downloadId: String) {
        _libraryControls.update { controls ->
            val next = if (downloadId in controls.selectedIds) {
                controls.selectedIds - downloadId
            } else {
                controls.selectedIds + downloadId
            }
            controls.copy(selectedIds = next)
        }
    }

    fun clearSelection() {
        _libraryControls.update { it.copy(selectedIds = emptySet()) }
    }

    fun deleteSelected(deleteFile: Boolean = false) {
        val ids = _libraryControls.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            try {
                ids.forEach { id ->
                    deleteDownloadUseCase(id, deleteFile = deleteFile)
                }
                _libraryControls.update { it.copy(selectedIds = emptySet()) }
                _userMessage.value = if (deleteFile) {
                    "Deleted ${ids.size} items from history and device"
                } else {
                    "Removed ${ids.size} items from history"
                }
            } catch (e: Exception) {
                _userMessage.value = "Failed to delete selected items: ${e.localizedMessage}"
            }
        }
    }

    fun addSelectedToPlaylist(playlistId: String) {
        val ids = _libraryControls.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            try {
                ids.forEach { id ->
                    addToPlaylistUseCase(playlistId, id)
                }
                _libraryControls.update { it.copy(selectedIds = emptySet()) }
                _userMessage.value = "Added ${ids.size} items to playlist"
            } catch (e: Exception) {
                _userMessage.value = "Failed to add items to playlist: ${e.localizedMessage}"
            }
        }
    }

    fun extractAudio(task: DownloadTask) {
        val path = task.filePath?.takeIf { it.isNotBlank() } ?: run {
            _userMessage.value = "Media file is missing"
            return
        }
        if (activeToolJob?.isActive == true) {
            _userMessage.value = "Another media tool job is already running"
            return
        }
        activeToolJob = viewModelScope.launch {
            _toolState.value = ToolProgressState(label = "Extracting audio...", percent = 0)
            try {
                val result = extractAudioFromVideoUseCase(
                    sourcePath = path,
                    title = task.title ?: "Audio",
                    platform = task.platform,
                    onProgress = { pct ->
                        _toolState.update { it.copy(percent = pct) }
                    }
                )
                result
                    .onSuccess {
                        _userMessage.value = "Audio extracted and saved"
                    }
                    .onFailure { e ->
                        _userMessage.value = e.localizedMessage ?: "Failed to extract audio"
                    }
            } catch (_: CancellationException) {
                _userMessage.value = "Audio extraction cancelled"
            } finally {
                _toolState.value = ToolProgressState()
                activeToolJob = null
            }
        }
    }

    fun splitVideoForStatus(task: DownloadTask, clipSeconds: Int) {
        val path = task.filePath?.takeIf { it.isNotBlank() } ?: run {
            _userMessage.value = "Media file is missing"
            return
        }
        if (activeToolJob?.isActive == true) {
            _userMessage.value = "Another media tool job is already running"
            return
        }
        activeToolJob = viewModelScope.launch {
            _toolState.value = ToolProgressState(label = "Splitting video clips...", percent = 0)
            try {
                val result = splitVideoForStatusUseCase(
                    sourcePath = path,
                    title = task.title ?: "Status",
                    platform = task.platform,
                    clipDurationSeconds = clipSeconds,
                    onProgress = { pct ->
                        _toolState.update { it.copy(percent = pct) }
                    }
                )
                result
                    .onSuccess { clips ->
                        _userMessage.value = "Saved ${clips.size} status clips"
                    }
                    .onFailure { e ->
                        _userMessage.value = e.localizedMessage ?: "Failed to split video"
                    }
            } catch (_: CancellationException) {
                _userMessage.value = "Video splitting cancelled"
            } finally {
                _toolState.value = ToolProgressState()
                activeToolJob = null
            }
        }
    }

    fun cancelActiveToolJob() {
        activeToolJob?.cancel()
    }

    fun trimVideo(task: DownloadTask, startMs: Long, endMs: Long) {
        val path = task.filePath?.takeIf { it.isNotBlank() } ?: run {
            _userMessage.value = "Media file is missing"
            return
        }
        if (activeToolJob?.isActive == true) {
            _userMessage.value = "Another media tool job is already running"
            return
        }
        activeToolJob = viewModelScope.launch {
            _toolState.value = ToolProgressState(label = "Trimming video...", percent = 0)
            try {
                trimVideoUseCase(
                    sourcePath = path,
                    title = task.title ?: "Clip",
                    platform = task.platform,
                    startMs = startMs,
                    endMs = endMs,
                    onProgress = { pct -> _toolState.update { it.copy(percent = pct) } }
                )
                    .onSuccess { _userMessage.value = "Trimmed clip saved" }
                    .onFailure { e -> _userMessage.value = e.localizedMessage ?: "Failed to trim video" }
            } catch (_: CancellationException) {
                _userMessage.value = "Video trimming cancelled"
            } finally {
                _toolState.value = ToolProgressState()
                activeToolJob = null
            }
        }
    }

    fun editAudioTags(task: DownloadTask, title: String, artist: String?, album: String?) {
        viewModelScope.launch {
            _toolState.value = ToolProgressState(label = "Saving audio tags...", percent = null)
            try {
                editAudioTagsUseCase(
                    downloadId = task.id,
                    title = title,
                    artist = artist,
                    album = album
                )
                    .onSuccess { _userMessage.value = "Audio tags updated" }
                    .onFailure { e -> _userMessage.value = e.localizedMessage ?: "Failed to update audio tags" }
            } finally {
                _toolState.value = ToolProgressState()
            }
        }
    }

    fun dismissMessage() {
        _userMessage.value = null
    }

    fun setVaultMode(enabled: Boolean) {
        _vaultState.update { current ->
            current.copy(
                isVaultMode = enabled,
                isVaultUnlocked = if (!enabled) false else current.isVaultUnlocked
            )
        }
        if (enabled) {
            clearSelection()
        }
    }

    fun setVaultUnlocked(unlocked: Boolean) {
        _vaultState.update {
            it.copy(
                isVaultUnlocked = unlocked,
                isVaultMode = if (unlocked) true else it.isVaultMode
            )
        }
    }

    fun lockVault() {
        _vaultState.value = VaultState(isVaultMode = false, isVaultUnlocked = false)
    }

    fun moveToVault(task: DownloadTask) {
        viewModelScope.launch {
            moveToVaultUseCase(task.id)
                .onSuccess {
                    _libraryControls.update { it.copy(selectedIds = it.selectedIds - task.id) }
                    _userMessage.value = "Moved to Private Vault"
                }
                .onFailure { e ->
                    _userMessage.value = e.localizedMessage ?: "Failed to move item to Vault"
                }
        }
    }

    fun restoreFromVault(task: DownloadTask) {
        viewModelScope.launch {
            restoreFromVaultUseCase(task.id)
                .onSuccess {
                    _userMessage.value = "Restored to Gallery"
                }
                .onFailure { e ->
                    _userMessage.value = e.localizedMessage ?: "Failed to restore item"
                }
        }
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}

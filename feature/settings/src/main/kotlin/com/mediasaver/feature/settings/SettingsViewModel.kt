package com.mediasaver.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediasaver.core.domain.usecase.CheckPlatformHealthUseCase
import com.mediasaver.core.domain.usecase.CleanMissingHistoryUseCase
import com.mediasaver.core.domain.usecase.ClearAppCacheUseCase
import com.mediasaver.core.domain.usecase.ExportLibraryBackupUseCase
import com.mediasaver.core.domain.usecase.GetSettingsUseCase
import com.mediasaver.core.domain.usecase.GetStorageOverviewUseCase
import com.mediasaver.core.domain.usecase.ImportLibraryBackupUseCase
import com.mediasaver.core.domain.usecase.UpdateSettingsUseCase
import com.mediasaver.core.model.PlatformHealthReport
import com.mediasaver.core.model.StorageOverview
import com.mediasaver.core.model.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val getSettingsUseCase: GetSettingsUseCase,
    private val updateSettingsUseCase: UpdateSettingsUseCase,
    private val getStorageOverviewUseCase: GetStorageOverviewUseCase,
    private val clearAppCacheUseCase: ClearAppCacheUseCase,
    private val cleanMissingHistoryUseCase: CleanMissingHistoryUseCase,
    private val exportLibraryBackupUseCase: ExportLibraryBackupUseCase,
    private val importLibraryBackupUseCase: ImportLibraryBackupUseCase,
    private val checkPlatformHealthUseCase: CheckPlatformHealthUseCase
) : ViewModel() {

    private data class MaintenanceState(
        val storageOverview: StorageOverview = StorageOverview(),
        val isBusyMaintenance: Boolean = false,
        val isCheckingHealth: Boolean = false,
        val platformHealthReports: List<PlatformHealthReport> = emptyList(),
        val pendingBackupJson: String? = null
    )

    private val _userMessage = MutableStateFlow<String?>(null)
    private val _maintenance = MutableStateFlow(MaintenanceState())

    val uiState: StateFlow<SettingsUiState> = combine(
        getSettingsUseCase(),
        _maintenance,
        _userMessage
    ) { settings, maintenance, message ->
        SettingsUiState(
            settings = settings,
            userMessage = message,
            storageOverview = maintenance.storageOverview,
            isBusyMaintenance = maintenance.isBusyMaintenance,
            isCheckingHealth = maintenance.isCheckingHealth,
            platformHealthReports = maintenance.platformHealthReports,
            pendingBackupJson = maintenance.pendingBackupJson
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SettingsUiState()
    )

    init {
        refreshStorageOverview()
    }

    fun updateThemeMode(themeMode: ThemeMode) {
        viewModelScope.launch {
            try {
                updateSettingsUseCase.updateThemeMode(themeMode)
            } catch (e: Exception) {
                _userMessage.value = "Failed to update theme: ${e.localizedMessage}"
            }
        }
    }

    fun updatePreferredQuality(quality: String) {
        viewModelScope.launch {
            try {
                updateSettingsUseCase.updatePreferredQuality(quality)
            } catch (e: Exception) {
                _userMessage.value = "Failed to update quality: ${e.localizedMessage}"
            }
        }
    }

    fun updateMaxConcurrentDownloads(limit: Int) {
        viewModelScope.launch {
            try {
                updateSettingsUseCase.updateMaxConcurrentDownloads(limit)
            } catch (e: Exception) {
                _userMessage.value = "Failed to update concurrency limit: ${e.localizedMessage}"
            }
        }
    }

    fun updateWifiOnlyDownload(wifiOnly: Boolean) {
        viewModelScope.launch {
            try {
                updateSettingsUseCase.updateWifiOnlyDownload(wifiOnly)
            } catch (e: Exception) {
                _userMessage.value = "Failed to update Wi-Fi setting: ${e.localizedMessage}"
            }
        }
    }

    fun updateMaxDownloadSizeMb(maxSizeMb: Int) {
        viewModelScope.launch {
            try {
                updateSettingsUseCase.updateMaxDownloadSizeMb(maxSizeMb)
            } catch (e: Exception) {
                _userMessage.value = "Failed to update max download size: ${e.localizedMessage}"
            }
        }
    }

    fun updateLanguageCode(languageCode: String) {
        viewModelScope.launch {
            try {
                updateSettingsUseCase.updateLanguageCode(languageCode)
            } catch (e: Exception) {
                _userMessage.value = "Failed to update language: ${e.localizedMessage}"
            }
        }
    }

    fun updateNightSchedule(enabled: Boolean, startHour: Int, endHour: Int) {
        viewModelScope.launch {
            try {
                updateSettingsUseCase.updateNightSchedule(enabled, startHour, endHour)
            } catch (e: Exception) {
                _userMessage.value = "Failed to update night schedule: ${e.localizedMessage}"
            }
        }
    }

    fun updateAppLockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            try {
                updateSettingsUseCase.updateAppLockEnabled(enabled)
                _userMessage.value = if (enabled) "App Lock enabled" else "App Lock disabled"
            } catch (e: Exception) {
                _userMessage.value = "Failed to update App Lock: ${e.localizedMessage}"
            }
        }
    }

    fun notifyMessage(message: String) {
        _userMessage.value = message
    }

    fun refreshStorageOverview() {
        viewModelScope.launch {
            try {
                val overview = getStorageOverviewUseCase()
                _maintenance.update { it.copy(storageOverview = overview) }
            } catch (_: Exception) {}
        }
    }

    fun clearCache() {
        if (_maintenance.value.isBusyMaintenance) return
        viewModelScope.launch {
            _maintenance.update { it.copy(isBusyMaintenance = true) }
            try {
                val freedBytes = clearAppCacheUseCase()
                val overview = getStorageOverviewUseCase()
                _maintenance.update { it.copy(storageOverview = overview) }
                _userMessage.value = "Cleared ${formatBytes(freedBytes)} of cache"
            } catch (e: Exception) {
                _userMessage.value = "Failed to clear cache: ${e.localizedMessage}"
            } finally {
                _maintenance.update { it.copy(isBusyMaintenance = false) }
            }
        }
    }

    fun cleanMissingHistory() {
        if (_maintenance.value.isBusyMaintenance) return
        viewModelScope.launch {
            _maintenance.update { it.copy(isBusyMaintenance = true) }
            try {
                val removed = cleanMissingHistoryUseCase()
                val overview = getStorageOverviewUseCase()
                _maintenance.update { it.copy(storageOverview = overview) }
                _userMessage.value = if (removed > 0) {
                    "Removed $removed missing library entries"
                } else {
                    "All library files are intact"
                }
            } catch (e: Exception) {
                _userMessage.value = "Failed to verify library: ${e.localizedMessage}"
            } finally {
                _maintenance.update { it.copy(isBusyMaintenance = false) }
            }
        }
    }

    fun prepareBackupExport() {
        if (_maintenance.value.isBusyMaintenance) return
        viewModelScope.launch {
            _maintenance.update { it.copy(isBusyMaintenance = true) }
            try {
                exportLibraryBackupUseCase()
                    .onSuccess { json ->
                        _maintenance.update { it.copy(pendingBackupJson = json) }
                    }
                    .onFailure { e ->
                        _userMessage.value = "Backup failed: ${e.localizedMessage}"
                    }
            } finally {
                _maintenance.update { it.copy(isBusyMaintenance = false) }
            }
        }
    }

    fun consumePendingBackupJson() {
        _maintenance.update { it.copy(pendingBackupJson = null) }
    }

    fun notifyBackupSaved(success: Boolean) {
        _userMessage.value = if (success) "Backup saved locally" else "Failed to save backup file"
    }

    fun notifyBackupReadFailed() {
        _userMessage.value = "Could not read backup file"
    }

    fun importBackupJson(rawJson: String) {
        if (_maintenance.value.isBusyMaintenance) return
        viewModelScope.launch {
            _maintenance.update { it.copy(isBusyMaintenance = true) }
            try {
                importLibraryBackupUseCase(rawJson)
                    .onSuccess { summary ->
                        val overview = getStorageOverviewUseCase()
                        _maintenance.update { it.copy(storageOverview = overview) }
                        _userMessage.value =
                            "Restored settings, ${summary.favoritesRestored} favorites, and ${summary.playlistsCreated} playlists"
                    }
                    .onFailure { e ->
                        _userMessage.value = "Invalid backup file: ${e.localizedMessage}"
                    }
            } finally {
                _maintenance.update { it.copy(isBusyMaintenance = false) }
            }
        }
    }

    fun runPlatformHealthCheck() {
        if (_maintenance.value.isCheckingHealth) return
        viewModelScope.launch {
            _maintenance.update { it.copy(isCheckingHealth = true) }
            try {
                val reports = checkPlatformHealthUseCase()
                _maintenance.update { it.copy(platformHealthReports = reports) }
            } catch (e: Exception) {
                _userMessage.value = "Health check failed: ${e.localizedMessage}"
            } finally {
                _maintenance.update { it.copy(isCheckingHealth = false) }
            }
        }
    }

    fun clearHealthReports() {
        _maintenance.update { it.copy(platformHealthReports = emptyList()) }
    }

    fun resetToDefaults() {
        viewModelScope.launch {
            try {
                updateSettingsUseCase.resetToDefaults()
                _userMessage.value = "Settings reset to defaults"
            } catch (e: Exception) {
                _userMessage.value = "Failed to reset settings: ${e.localizedMessage}"
            }
        }
    }

    fun dismissMessage() {
        _userMessage.value = null
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
        return String.format(Locale.US, "%.1f MB", kb / 1024.0)
    }
}

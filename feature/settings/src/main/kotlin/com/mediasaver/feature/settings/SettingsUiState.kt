package com.mediasaver.feature.settings

import com.mediasaver.core.model.AppSettings
import com.mediasaver.core.model.PlatformHealthReport
import com.mediasaver.core.model.StorageOverview

/**
 * Immutable UI state for application settings and on-device maintenance controls.
 */
data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val appVersion: String = "1.5.0",
    val userMessage: String? = null,
    val storageOverview: StorageOverview = StorageOverview(),
    val isBusyMaintenance: Boolean = false,
    val isCheckingHealth: Boolean = false,
    val platformHealthReports: List<PlatformHealthReport> = emptyList(),
    val pendingBackupJson: String? = null
)

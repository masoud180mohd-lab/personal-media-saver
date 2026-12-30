package com.mediasaver.core.domain.usecase

import com.mediasaver.core.domain.repository.SettingsRepository
import com.mediasaver.core.model.ThemeMode
import javax.inject.Inject

/**
 * Use case to mutate application settings.
 */
class UpdateSettingsUseCase @Inject constructor(
    private val settingsRepository: SettingsRepository
) {
    suspend fun updateThemeMode(themeMode: ThemeMode) {
        settingsRepository.updateThemeMode(themeMode)
    }

    suspend fun updatePreferredQuality(quality: String) {
        settingsRepository.updatePreferredQuality(quality)
    }

    suspend fun updateMaxConcurrentDownloads(limit: Int) {
        settingsRepository.updateMaxConcurrentDownloads(limit)
    }

    suspend fun updateWifiOnlyDownload(wifiOnly: Boolean) {
        settingsRepository.updateWifiOnlyDownload(wifiOnly)
    }

    suspend fun updateMaxDownloadSizeMb(maxSizeMb: Int) {
        settingsRepository.updateMaxDownloadSizeMb(maxSizeMb)
    }

    suspend fun updateDownloadDirectoryUri(uri: String?) {
        settingsRepository.updateDownloadDirectoryUri(uri)
    }

    suspend fun updateLanguageCode(languageCode: String) {
        settingsRepository.updateLanguageCode(languageCode)
    }

    suspend fun updateNightSchedule(enabled: Boolean, startHour: Int, endHour: Int) {
        settingsRepository.updateNightSchedule(enabled, startHour.mod(24), endHour.mod(24))
    }

    suspend fun updateAppLockEnabled(enabled: Boolean) {
        settingsRepository.updateAppLockEnabled(enabled)
    }

    suspend fun resetToDefaults() {
        settingsRepository.resetToDefaults()
    }
}

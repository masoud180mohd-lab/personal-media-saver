package com.mediasaver.feature.settings

import com.mediasaver.core.domain.repository.SettingsRepository
import com.mediasaver.core.domain.usecase.GetSettingsUseCase
import com.mediasaver.core.domain.usecase.UpdateSettingsUseCase
import com.mediasaver.core.model.AppSettings
import com.mediasaver.core.model.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsViewModelTest {

    private fun fakeRepo(stateFlow: MutableStateFlow<AppSettings>) = object : SettingsRepository {
        override val settings = stateFlow
        override suspend fun getSettings() = stateFlow.value
        override suspend fun updatePreferredQuality(quality: String) {}
        override suspend fun updateDownloadDirectoryUri(uri: String?) {}
        override suspend fun updateMaxConcurrentDownloads(limit: Int) {}
        override suspend fun updateWifiOnlyDownload(wifiOnly: Boolean) {}
        override suspend fun updateMaxDownloadSizeMb(maxSizeMb: Int) {
            stateFlow.value = stateFlow.value.copy(maxDownloadSizeMb = maxSizeMb.coerceIn(50, 2048))
        }
        override suspend fun updateWhatsAppStatusUri(uri: String?) {}
        override suspend fun updateWhatsAppBusinessStatusUri(uri: String?) {}
        override suspend fun updateSaveDownloadHistory(enabled: Boolean) {}
        override suspend fun updateAutoDeleteTempFiles(enabled: Boolean) {}
        override suspend fun updateThemeMode(themeMode: ThemeMode) {
            stateFlow.value = stateFlow.value.copy(themeMode = themeMode)
        }
        override suspend fun updateLanguageCode(languageCode: String) {
            stateFlow.value = stateFlow.value.copy(languageCode = languageCode.trim().lowercase())
        }
        override suspend fun updateNightSchedule(enabled: Boolean, startHour: Int, endHour: Int) {
            stateFlow.value = stateFlow.value.copy(
                nightScheduleEnabled = enabled,
                nightStartHour = startHour.mod(24),
                nightEndHour = endHour.mod(24)
            )
        }
        override suspend fun updateAppLockEnabled(enabled: Boolean) {
            stateFlow.value = stateFlow.value.copy(appLockEnabled = enabled)
        }
        override suspend fun resetToDefaults() {
            stateFlow.value = AppSettings()
        }
    }

    @Test
    fun `updateLanguageCode persists selected locale code through SettingsRepository`() = runBlocking {
        val stateFlow = MutableStateFlow(AppSettings())
        val fakeRepo = fakeRepo(stateFlow)

        val useCase = UpdateSettingsUseCase(fakeRepo)
        useCase.updateLanguageCode("sw")
        assertEquals("sw", GetSettingsUseCase(fakeRepo)().first().languageCode)

        useCase.updateLanguageCode("EN")
        assertEquals("en", fakeRepo.getSettings().languageCode)

        useCase.resetToDefaults()
        assertEquals("", fakeRepo.getSettings().languageCode)
    }

    @Test
    fun `updateMaxDownloadSizeMb persists and clamps limit through SettingsRepository and UseCase`() = runBlocking {
        val stateFlow = MutableStateFlow(AppSettings())
        val repo = fakeRepo(stateFlow)
        val updateUseCase = UpdateSettingsUseCase(repo)
        val getUseCase = GetSettingsUseCase(repo)

        updateUseCase.updateMaxDownloadSizeMb(500)
        assertEquals(500, getUseCase().first().maxDownloadSizeMb)

        updateUseCase.updateMaxDownloadSizeMb(10)
        assertEquals(50, getUseCase().first().maxDownloadSizeMb)

        updateUseCase.updateMaxDownloadSizeMb(4096)
        assertEquals(2048, getUseCase().first().maxDownloadSizeMb)
    }

    @Test
    fun `updateThemeMode persists AMOLED black mode`() = runBlocking {
        val stateFlow = MutableStateFlow(AppSettings())
        val repo = fakeRepo(stateFlow)
        val updateUseCase = UpdateSettingsUseCase(repo)
        val getUseCase = GetSettingsUseCase(repo)

        updateUseCase.updateThemeMode(ThemeMode.AMOLED)
        assertEquals(ThemeMode.AMOLED, getUseCase().first().themeMode)

        updateUseCase.resetToDefaults()
        assertEquals(ThemeMode.SYSTEM, getUseCase().first().themeMode)
    }

    @Test
    fun `updateNightSchedule persists enabled window and resets cleanly`() = runBlocking {
        val stateFlow = MutableStateFlow(AppSettings())
        val repo = fakeRepo(stateFlow)
        val updateUseCase = UpdateSettingsUseCase(repo)
        val getUseCase = GetSettingsUseCase(repo)

        updateUseCase.updateNightSchedule(enabled = true, startHour = 23, endHour = 5)
        val updated = getUseCase().first()
        assertEquals(true, updated.nightScheduleEnabled)
        assertEquals(23, updated.nightStartHour)
        assertEquals(5, updated.nightEndHour)

        updateUseCase.resetToDefaults()
        val reset = getUseCase().first()
        assertEquals(false, reset.nightScheduleEnabled)
        assertEquals(0, reset.nightStartHour)
        assertEquals(6, reset.nightEndHour)
    }

    @Test
    fun `updateAppLockEnabled persists lock state and resets cleanly`() = runBlocking {
        val stateFlow = MutableStateFlow(AppSettings())
        val repo = fakeRepo(stateFlow)
        val updateUseCase = UpdateSettingsUseCase(repo)
        val getUseCase = GetSettingsUseCase(repo)

        updateUseCase.updateAppLockEnabled(true)
        assertEquals(true, getUseCase().first().appLockEnabled)

        updateUseCase.updateAppLockEnabled(false)
        assertEquals(false, getUseCase().first().appLockEnabled)
    }
}

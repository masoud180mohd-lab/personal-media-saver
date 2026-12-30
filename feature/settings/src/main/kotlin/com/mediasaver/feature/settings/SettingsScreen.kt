package com.mediasaver.feature.settings

import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.mediasaver.core.model.AdapterStatus
import com.mediasaver.core.model.AppSettings
import com.mediasaver.core.model.PlatformHealthReport
import com.mediasaver.core.model.ThemeMode
import com.mediasaver.core.ui.R as UiR
import com.mediasaver.core.ui.components.AppSnackbar
import com.mediasaver.core.ui.components.SectionHeader
import com.mediasaver.core.ui.components.SettingsRow
import com.mediasaver.core.ui.theme.CardShape
import com.mediasaver.core.ui.theme.ChipShape
import com.mediasaver.core.ui.theme.MediaSaverTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.roundToInt

private const val MAX_IMPORT_BACKUP_BYTES = 4 * 1024 * 1024

@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    var launchedExportJson by remember { mutableStateOf<String?>(null) }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        val json = uiState.pendingBackupJson ?: launchedExportJson
        launchedExportJson = null
        viewModel.consumePendingBackupJson()
        if (uri != null && json != null) {
            coroutineScope.launch {
                val saved = withContext(Dispatchers.IO) {
                    runCatching {
                        val out = context.contentResolver.openOutputStream(uri) ?: return@runCatching false
                        out.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                        true
                    }.getOrDefault(false)
                }
                viewModel.notifyBackupSaved(saved)
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                val rawJson = withContext(Dispatchers.IO) {
                    runCatching {
                        val input = context.contentResolver.openInputStream(uri) ?: return@runCatching null
                        input.use { stream ->
                            val out = ByteArrayOutputStream()
                            val buf = ByteArray(8 * 1024)
                            var total = 0
                            while (true) {
                                val read = stream.read(buf)
                                if (read <= 0) break
                                total += read
                                if (total > MAX_IMPORT_BACKUP_BYTES) {
                                    throw IllegalArgumentException("Backup file exceeds 4 MB limit.")
                                }
                                out.write(buf, 0, read)
                            }
                            String(out.toByteArray(), Charsets.UTF_8)
                        }
                    }.getOrNull()
                }
                if (rawJson != null) {
                    viewModel.importBackupJson(rawJson)
                } else {
                    viewModel.notifyBackupReadFailed()
                }
            }
        }
    }

    LaunchedEffect(uiState.pendingBackupJson) {
        val json = uiState.pendingBackupJson ?: return@LaunchedEffect
        if (launchedExportJson == json) return@LaunchedEffect
        launchedExportJson = json
        exportBackupLauncher.launch("media_saver_backup.json")
    }

    LaunchedEffect(uiState.userMessage) {
        uiState.userMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissMessage()
        }
    }

    SettingsScreenContent(
        modifier = modifier,
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onUpdateThemeMode = { viewModel.updateThemeMode(it) },
        onUpdatePreferredQuality = { viewModel.updatePreferredQuality(it) },
        onUpdateMaxConcurrentDownloads = { viewModel.updateMaxConcurrentDownloads(it) },
        onUpdateWifiOnlyDownload = { viewModel.updateWifiOnlyDownload(it) },
        onUpdateMaxDownloadSizeMb = { viewModel.updateMaxDownloadSizeMb(it) },
        onUpdateLanguageCode = { viewModel.updateLanguageCode(it) },
        onUpdateNightSchedule = { enabled, startHour, endHour ->
            viewModel.updateNightSchedule(enabled, startHour, endHour)
        },
        onClearCache = { viewModel.clearCache() },
        onCleanMissingHistory = { viewModel.cleanMissingHistory() },
        onExportBackup = { viewModel.prepareBackupExport() },
        onImportBackup = {
            importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
        },
        onRunPlatformHealthCheck = { viewModel.runPlatformHealthCheck() },
        onDismissHealthReports = { viewModel.clearHealthReports() },
        onResetToDefaults = { viewModel.resetToDefaults() },
    )
}

@Composable
fun SettingsScreenContent(
    modifier: Modifier = Modifier,
    uiState: SettingsUiState,
    snackbarHostState: SnackbarHostState,
    onUpdateThemeMode: (ThemeMode) -> Unit,
    onUpdatePreferredQuality: (String) -> Unit,
    onUpdateMaxConcurrentDownloads: (Int) -> Unit,
    onUpdateWifiOnlyDownload: (Boolean) -> Unit = {},
    onUpdateMaxDownloadSizeMb: (Int) -> Unit = {},
    onUpdateLanguageCode: (String) -> Unit = {},
    onUpdateNightSchedule: (Boolean, Int, Int) -> Unit = { _, _, _ -> },
    onClearCache: () -> Unit = {},
    onCleanMissingHistory: () -> Unit = {},
    onExportBackup: () -> Unit = {},
    onImportBackup: () -> Unit = {},
    onRunPlatformHealthCheck: () -> Unit = {},
    onDismissHealthReports: () -> Unit = {},
    onResetToDefaults: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    var showResetDialog by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Screen Header
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(UiR.string.settings_title),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(UiR.string.settings_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // 1. Download Group
            SectionHeader(title = stringResource(UiR.string.settings_section_download))
            Card(
                shape = CardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(width = 1.dp, color = MaterialTheme.colorScheme.outlineVariant, shape = CardShape)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Preferred Quality
                    SettingsRow(
                        icon = Icons.Rounded.HighQuality,
                        title = stringResource(UiR.string.settings_preferred_quality),
                        subtitle = stringResource(UiR.string.settings_preferred_quality_subtitle)
                    )

                    val qualities = listOf("1080p", "720p", "480p", "360p")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        qualities.forEach { quality ->
                            val isSelected = uiState.settings.preferredQuality == quality
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onUpdatePreferredQuality(quality)
                                },
                                label = { Text(quality, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal) },
                                modifier = Modifier.weight(1f),
                                shape = ChipShape,
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    // Max Concurrent Downloads
                    SettingsRow(
                        icon = Icons.Rounded.Speed,
                        title = stringResource(UiR.string.settings_concurrent_downloads),
                        subtitle = stringResource(UiR.string.settings_concurrent_count, uiState.settings.maxConcurrentDownloads),
                        trailingContent = {
                            Text(
                                text = "${uiState.settings.maxConcurrentDownloads}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    )

                    Slider(
                        value = uiState.settings.maxConcurrentDownloads.toFloat(),
                        onValueChange = { onUpdateMaxConcurrentDownloads(it.roundToInt()) },
                        valueRange = 1f..5f,
                        steps = 3,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    // Wi-Fi Only Download
                    SettingsRow(
                        icon = Icons.Rounded.Wifi,
                        title = stringResource(UiR.string.settings_wifi_only_title),
                        subtitle = stringResource(UiR.string.settings_wifi_only_subtitle),
                        trailingContent = {
                            Switch(
                                checked = uiState.settings.wifiOnlyDownload,
                                onCheckedChange = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onUpdateWifiOnlyDownload(it)
                                }
                            )
                        }
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    // Max Download Size Limit
                    SettingsRow(
                        icon = Icons.Rounded.Storage,
                        title = stringResource(UiR.string.settings_max_download_size_title),
                        subtitle = stringResource(
                            UiR.string.settings_max_download_size_subtitle,
                            formatMaxDownloadSize(uiState.settings.maxDownloadSizeMb)
                        )
                    )

                    val sizePresets = listOf(
                        100 to "100 MB",
                        250 to "250 MB",
                        500 to "500 MB",
                        1024 to "1 GB",
                        2048 to "2 GB"
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        sizePresets.forEach { (sizeMb, label) ->
                            val isSelected = uiState.settings.maxDownloadSizeMb == sizeMb
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onUpdateMaxDownloadSizeMb(sizeMb)
                                },
                                label = {
                                    Text(
                                        text = label,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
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

                    Spacer(modifier = Modifier.height(4.dp))

                    // Night Download Schedule
                    val currentWindow = formatNightWindow(
                        uiState.settings.nightStartHour,
                        uiState.settings.nightEndHour
                    )
                    SettingsRow(
                        icon = Icons.Rounded.Bedtime,
                        title = stringResource(UiR.string.settings_night_schedule_title),
                        subtitle = stringResource(UiR.string.settings_night_schedule_subtitle, currentWindow),
                        trailingContent = {
                            Switch(
                                checked = uiState.settings.nightScheduleEnabled,
                                onCheckedChange = { enabled ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onUpdateNightSchedule(
                                        enabled,
                                        uiState.settings.nightStartHour,
                                        uiState.settings.nightEndHour
                                    )
                                }
                            )
                        }
                    )

                    if (uiState.settings.nightScheduleEnabled) {
                        val schedulePresets = listOf(
                            Triple(0, 6, "00:00–06:00"),
                            Triple(23, 5, "23:00–05:00"),
                            Triple(1, 6, "01:00–06:00")
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            schedulePresets.forEach { (startHour, endHour, label) ->
                                val isSelected = uiState.settings.nightStartHour == startHour &&
                                    uiState.settings.nightEndHour == endHour
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onUpdateNightSchedule(true, startHour, endHour)
                                    },
                                    label = {
                                        Text(
                                            text = label,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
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
                }
            }

            // 2. Storage Group
            SectionHeader(title = stringResource(UiR.string.settings_section_storage))
            Card(
                shape = CardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(width = 1.dp, color = MaterialTheme.colorScheme.outlineVariant, shape = CardShape)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SettingsRow(
                        icon = Icons.Rounded.Folder,
                        title = stringResource(UiR.string.settings_scoped_folders_title),
                        subtitle = stringResource(UiR.string.settings_scoped_folders_subtitle)
                    )

                    SettingsRow(
                        icon = Icons.Rounded.CleaningServices,
                        title = stringResource(UiR.string.settings_clear_cache_title),
                        subtitle = stringResource(
                            UiR.string.settings_clear_cache_subtitle,
                            formatCacheSize(uiState.storageOverview.totalCacheBytes)
                        ),
                        trailingContent = {
                            FilledTonalButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onClearCache()
                                },
                                enabled = !uiState.isBusyMaintenance
                            ) {
                                Text(stringResource(UiR.string.settings_clear_cache_action))
                            }
                        }
                    )

                    SettingsRow(
                        icon = Icons.Rounded.VerifiedUser,
                        title = stringResource(UiR.string.settings_verify_library_title),
                        subtitle = if (uiState.storageOverview.missingHistoryCount > 0) {
                            stringResource(
                                UiR.string.settings_verify_library_missing,
                                uiState.storageOverview.missingHistoryCount
                            )
                        } else {
                            stringResource(UiR.string.settings_verify_library_ok)
                        },
                        trailingContent = {
                            TextButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onCleanMissingHistory()
                                },
                                enabled = !uiState.isBusyMaintenance && uiState.storageOverview.missingHistoryCount > 0
                            ) {
                                Text(stringResource(UiR.string.settings_verify_library_clean))
                            }
                        }
                    )

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onExportBackup,
                            enabled = !uiState.isBusyMaintenance,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SaveAlt,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(UiR.string.settings_backup_export))
                        }
                        OutlinedButton(
                            onClick = onImportBackup,
                            enabled = !uiState.isBusyMaintenance,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.UploadFile,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(UiR.string.settings_backup_import))
                        }
                    }
                }
            }

            // 3. Data & Privacy Group
            SectionHeader(title = stringResource(UiR.string.settings_section_privacy))
            Card(
                shape = CardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(width = 1.dp, color = MaterialTheme.colorScheme.outlineVariant, shape = CardShape)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingsRow(
                        icon = Icons.Rounded.Security,
                        title = stringResource(UiR.string.settings_zero_telemetry_title),
                        subtitle = stringResource(UiR.string.settings_privacy_storage_info)
                    )

                    SettingsRow(
                        icon = Icons.Rounded.NetworkCheck,
                        title = stringResource(UiR.string.settings_platform_health_title),
                        subtitle = stringResource(UiR.string.settings_platform_health_subtitle),
                        trailingContent = {
                            if (uiState.isCheckingHealth) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                TextButton(onClick = onRunPlatformHealthCheck) {
                                    Text(stringResource(UiR.string.settings_platform_health_run))
                                }
                            }
                        }
                    )

                    SettingsRow(
                        icon = Icons.Rounded.Refresh,
                        title = stringResource(UiR.string.settings_reset),
                        subtitle = stringResource(UiR.string.settings_reset_subtitle),
                        onClick = { showResetDialog = true }
                    )
                }
            }

            // 4. Appearance Group
            SectionHeader(title = stringResource(UiR.string.settings_appearance))
            Card(
                shape = CardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(width = 1.dp, color = MaterialTheme.colorScheme.outlineVariant, shape = CardShape)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SettingsRow(
                        icon = Icons.Rounded.Palette,
                        title = stringResource(UiR.string.settings_theme),
                        subtitle = stringResource(UiR.string.settings_theme_subtitle)
                    )

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ThemePillOption(
                                label = stringResource(UiR.string.settings_theme_system),
                                icon = Icons.Rounded.Palette,
                                isSelected = uiState.settings.themeMode == ThemeMode.SYSTEM,
                                onClick = { onUpdateThemeMode(ThemeMode.SYSTEM) },
                                modifier = Modifier.weight(1f)
                            )
                            ThemePillOption(
                                label = stringResource(UiR.string.settings_theme_light),
                                icon = Icons.Rounded.LightMode,
                                isSelected = uiState.settings.themeMode == ThemeMode.LIGHT,
                                onClick = { onUpdateThemeMode(ThemeMode.LIGHT) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ThemePillOption(
                                label = stringResource(UiR.string.settings_theme_dark),
                                icon = Icons.Rounded.DarkMode,
                                isSelected = uiState.settings.themeMode == ThemeMode.DARK,
                                onClick = { onUpdateThemeMode(ThemeMode.DARK) },
                                modifier = Modifier.weight(1f)
                            )
                            ThemePillOption(
                                label = stringResource(UiR.string.settings_theme_amoled),
                                icon = Icons.Rounded.DarkMode,
                                isSelected = uiState.settings.themeMode == ThemeMode.AMOLED,
                                onClick = { onUpdateThemeMode(ThemeMode.AMOLED) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    SettingsRow(
                        icon = Icons.Rounded.Language,
                        title = stringResource(UiR.string.settings_language),
                        subtitle = stringResource(UiR.string.settings_language_subtitle)
                    )

                    val languageOptions = listOf(
                        "" to stringResource(UiR.string.settings_language_system),
                        "en" to stringResource(UiR.string.settings_language_english),
                        "sw" to stringResource(UiR.string.settings_language_swahili)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        languageOptions.forEach { (code, label) ->
                            val isSelected = uiState.settings.languageCode.equals(code, ignoreCase = true)
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onUpdateLanguageCode(code)
                                },
                                label = {
                                    Text(
                                        text = label,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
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

                    Spacer(modifier = Modifier.height(4.dp))

                    // Night Download Schedule
                    val currentWindow = formatNightWindow(
                        uiState.settings.nightStartHour,
                        uiState.settings.nightEndHour
                    )
                    SettingsRow(
                        icon = Icons.Rounded.Bedtime,
                        title = stringResource(UiR.string.settings_night_schedule_title),
                        subtitle = stringResource(UiR.string.settings_night_schedule_subtitle, currentWindow),
                        trailingContent = {
                            Switch(
                                checked = uiState.settings.nightScheduleEnabled,
                                onCheckedChange = { enabled ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onUpdateNightSchedule(
                                        enabled,
                                        uiState.settings.nightStartHour,
                                        uiState.settings.nightEndHour
                                    )
                                }
                            )
                        }
                    )

                    if (uiState.settings.nightScheduleEnabled) {
                        val schedulePresets = listOf(
                            Triple(0, 6, "00:00–06:00"),
                            Triple(23, 5, "23:00–05:00"),
                            Triple(1, 6, "01:00–06:00")
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            schedulePresets.forEach { (startHour, endHour, label) ->
                                val isSelected = uiState.settings.nightStartHour == startHour &&
                                    uiState.settings.nightEndHour == endHour
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onUpdateNightSchedule(true, startHour, endHour)
                                    },
                                    label = {
                                        Text(
                                            text = label,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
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
                }
            }

            // App Version Footer
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(UiR.string.settings_app_version, uiState.appVersion),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter)
        ) { snackbarData ->
            AppSnackbar(snackbarData = snackbarData)
        }
    }

    if (uiState.platformHealthReports.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = onDismissHealthReports,
            shape = CardShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            title = {
                Text(
                    text = stringResource(UiR.string.settings_platform_health_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    uiState.platformHealthReports.forEach { report ->
                        PlatformHealthRow(report = report)
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    val waPersonal = if (!uiState.settings.whatsappStatusUri.isNullOrBlank()) {
                        stringResource(UiR.string.settings_saf_granted)
                    } else {
                        stringResource(UiR.string.settings_saf_missing)
                    }
                    Text(
                        text = stringResource(UiR.string.settings_saf_personal_label, waPersonal),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val waBiz = if (!uiState.settings.whatsappBusinessStatusUri.isNullOrBlank()) {
                        stringResource(UiR.string.settings_saf_granted)
                    } else {
                        stringResource(UiR.string.settings_saf_missing)
                    }
                    Text(
                        text = stringResource(UiR.string.settings_saf_business_label, waBiz),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissHealthReports) {
                    Text(stringResource(UiR.string.common_close), fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            shape = CardShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            title = {
                Text(
                    text = stringResource(UiR.string.settings_reset_dialog_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = stringResource(UiR.string.settings_reset_dialog_message),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onResetToDefaults()
                        showResetDialog = false
                    }
                ) {
                    Text(stringResource(UiR.string.settings_reset_action), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text(stringResource(UiR.string.common_cancel))
                }
            }
        )
    }
}

private fun formatMaxDownloadSize(maxSizeMb: Int): String = when {
    maxSizeMb >= 1024 && maxSizeMb % 1024 == 0 -> "${maxSizeMb / 1024} GB"
    else -> "$maxSizeMb MB"
}

private fun formatNightWindow(startHour: Int, endHour: Int): String =
    String.format(Locale.US, "%02d:00–%02d:00", startHour.mod(24), endHour.mod(24))

private fun formatCacheSize(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
    return String.format(Locale.US, "%.1f MB", kb / 1024.0)
}

@Composable
private fun PlatformHealthRow(report: PlatformHealthReport) {
    val (labelRes, containerColor, contentColor) = when (report.status) {
        AdapterStatus.OPERATIONAL -> Triple(
            UiR.string.settings_health_operational,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
        AdapterStatus.DEGRADED -> Triple(
            UiR.string.settings_health_degraded,
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        AdapterStatus.BROKEN -> Triple(
            UiR.string.settings_health_broken,
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
        AdapterStatus.UNKNOWN -> Triple(
            UiR.string.settings_health_degraded,
            MaterialTheme.colorScheme.surfaceContainerHighest,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ChipShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = report.platformName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "${report.latencyMs} ms",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Surface(shape = ChipShape, color = containerColor) {
            Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = contentColor,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun ThemePillOption(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    FilterChip(
        selected = isSelected,
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        label = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(label, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal)
            }
        },
        modifier = modifier,
        shape = ChipShape,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    )
}

@Preview(name = "Settings Screen - Dark", showBackground = true)
@Composable
private fun SettingsScreenDarkPreview() {
    MediaSaverTheme(darkTheme = true) {
        SettingsScreenContent(
            uiState = SettingsUiState(
                settings = AppSettings(
                    preferredQuality = "1080p",
                    maxConcurrentDownloads = 3,
                    themeMode = ThemeMode.DARK
                ),
                appVersion = "1.1.0"
            ),
            snackbarHostState = remember { SnackbarHostState() },
            onUpdateThemeMode = {},
            onUpdatePreferredQuality = {},
            onUpdateMaxConcurrentDownloads = {},
            onResetToDefaults = {},
        )
    }
}

@Preview(name = "Settings Screen - Light", showBackground = true)
@Composable
private fun SettingsScreenLightPreview() {
    MediaSaverTheme(darkTheme = false) {
        SettingsScreenContent(
            uiState = SettingsUiState(
                settings = AppSettings(
                    preferredQuality = "720p",
                    maxConcurrentDownloads = 2,
                    themeMode = ThemeMode.LIGHT
                ),
                appVersion = "1.1.0"
            ),
            snackbarHostState = remember { SnackbarHostState() },
            onUpdateThemeMode = {},
            onUpdatePreferredQuality = {},
            onUpdateMaxConcurrentDownloads = {},
            onResetToDefaults = {},
        )
    }
}

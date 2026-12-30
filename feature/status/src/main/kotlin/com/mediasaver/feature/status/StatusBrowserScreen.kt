package com.mediasaver.feature.status

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.mediasaver.core.model.StatusMediaType
import com.mediasaver.core.model.WhatsAppStatus
import com.mediasaver.core.ui.R as UiR
import com.mediasaver.core.ui.components.AppSnackbar
import com.mediasaver.core.ui.components.EmptyState
import com.mediasaver.core.ui.components.StatusCard
import com.mediasaver.core.ui.theme.CardShape
import com.mediasaver.core.ui.theme.ChipShape
import com.mediasaver.core.ui.theme.MediaSaverTheme

@Composable
fun StatusBrowserScreen(
    modifier: Modifier = Modifier,
    viewModel: StatusViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val isPersonalInstalled = remember(context) { isPackageInstalled(context, "com.whatsapp") }
    val isBusinessInstalled = remember(context) { isPackageInstalled(context, "com.whatsapp.w4b") }
    val showBusinessSwitcher = isPersonalInstalled && isBusinessInstalled

    LaunchedEffect(isPersonalInstalled, isBusinessInstalled) {
        if (!isPersonalInstalled && isBusinessInstalled && !uiState.isBusinessWhatsApp) {
            viewModel.toggleBusinessWhatsApp(true)
        } else if (!isBusinessInstalled && uiState.isBusinessWhatsApp) {
            viewModel.toggleBusinessWhatsApp(false)
        }
    }

    // SAF Directory picker launcher
    val safLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val takeFlags: Int = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(uri, takeFlags)
            } catch (_: Exception) {
                try {
                    context.contentResolver.takePersistableUriPermission(
                        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {}
            }
            viewModel.saveStatusUri(uri.toString())
        }
    }

    LaunchedEffect(uiState.userMessage) {
        uiState.userMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissMessage()
        }
    }

    StatusBrowserScreenContent(
        modifier = modifier,
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        showBusinessSwitcher = showBusinessSwitcher,
        onGrantAccess = {
            val targetPath = when {
                uiState.isBusinessWhatsApp && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                    "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses"
                uiState.isBusinessWhatsApp -> "WhatsApp Business/Media/.Statuses"
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                    "Android/media/com.whatsapp/WhatsApp/Media/.Statuses"
                else -> "WhatsApp/Media/.Statuses"
            }
            val initialUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                DocumentsContract.buildDocumentUri(
                    "com.android.externalstorage.documents",
                    "primary:$targetPath"
                )
            } else {
                null
            }
            safLauncher.launch(initialUri)
        },
        onRefresh = { viewModel.scanStatuses() },
        onSaveStatus = { viewModel.saveStatus(it) },
        onSaveStatuses = { viewModel.saveStatuses(it) },
        onSetFilter = { viewModel.setFilter(it) },
        onToggleBusiness = { viewModel.toggleBusinessWhatsApp(it) },
        onExtractAudio = { viewModel.extractAudioFromStatus(it) }
    )
}

@Composable
fun StatusBrowserScreenContent(
    modifier: Modifier = Modifier,
    uiState: StatusUiState,
    snackbarHostState: SnackbarHostState,
    showBusinessSwitcher: Boolean = true,
    onGrantAccess: () -> Unit,
    onRefresh: () -> Unit,
    onSaveStatus: (WhatsAppStatus) -> Unit,
    onSaveStatuses: (List<WhatsAppStatus>) -> Unit = { list -> list.forEach(onSaveStatus) },
    onSetFilter: (StatusFilter) -> Unit,
    onToggleBusiness: (Boolean) -> Unit = {},
    onExtractAudio: ((WhatsAppStatus) -> Unit)? = null
) {
    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedStatusIds by remember { mutableStateOf(setOf<String>()) }
    var filterSavedOnly by remember { mutableStateOf(false) }
    var previewStatusId by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    val displayedStatuses = remember(uiState.filteredStatuses, filterSavedOnly) {
        if (filterSavedOnly) {
            uiState.filteredStatuses.filter { it.isSaved }
        } else {
            uiState.filteredStatuses
        }
    }
    val unsavedDisplayed = remember(displayedStatuses) {
        displayedStatuses.filter { !it.isSaved }
    }
    val selectionActive = isSelectionMode || selectedStatusIds.isNotEmpty()

    BackHandler(enabled = selectionActive) {
        selectedStatusIds = emptySet()
        isSelectionMode = false
    }

    LaunchedEffect(uiState.statuses) {
        val availableUnsavedIds = uiState.statuses.asSequence()
            .filter { !it.isSaved }
            .map { it.id }
            .toSet()
        selectedStatusIds = selectedStatusIds.intersect(availableUnsavedIds)
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 16.dp)
        ) {
            // Screen Header: Title + Refresh
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(UiR.string.status_title),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(UiR.string.status_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (uiState.isPermissionGranted) {
                    IconButton(onClick = onRefresh, enabled = !uiState.isScanning) {
                        if (uiState.isScanning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(UiR.string.status_refresh),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // Personal / Business switcher (shown only when both apps are installed)
            if (showBusinessSwitcher) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !uiState.isBusinessWhatsApp,
                        onClick = {
                            if (uiState.isBusinessWhatsApp) {
                                selectedStatusIds = emptySet()
                                isSelectionMode = false
                                previewStatusId = null
                                onToggleBusiness(false)
                            }
                        },
                        label = { Text(stringResource(UiR.string.status_personal)) },
                        shape = ChipShape,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                    FilterChip(
                        selected = uiState.isBusinessWhatsApp,
                        onClick = {
                            if (!uiState.isBusinessWhatsApp) {
                                selectedStatusIds = emptySet()
                                isSelectionMode = false
                                previewStatusId = null
                                onToggleBusiness(true)
                            }
                        },
                        label = { Text(stringResource(UiR.string.status_business)) },
                        shape = ChipShape,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
            }

            if (!uiState.isPermissionGranted) {
                // Hero card with shield icon, concise 3-line explanation, filled CTA "Grant Folder Access"
                Spacer(modifier = Modifier.height(24.dp))
                Card(
                    shape = CardShape,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                            shape = CardShape
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Shield icon in tonal circle
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Security,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(32.dp)
                            )
                        }

                        Text(
                            text = stringResource(UiR.string.status_permission_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        // Concise 3-line explanation
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(UiR.string.status_permission_line1),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = stringResource(UiR.string.status_permission_line2),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = stringResource(UiR.string.status_permission_line3),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Button(
                            onClick = onGrantAccess,
                            shape = CircleShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(UiR.string.status_grant_folder_access),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            } else {
                // Top bar with selection count + Select All / Save button / Select toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val selectionCount = selectedStatusIds.size
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = if (selectionActive) {
                                stringResource(UiR.string.status_selected_count, selectionCount)
                            } else {
                                stringResource(UiR.string.status_total_count, displayedStatuses.size)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selectionActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }

                    if (selectionActive) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            val allUnsavedSelected = unsavedDisplayed.isNotEmpty() &&
                                unsavedDisplayed.all { it.id in selectedStatusIds }
                            if (unsavedDisplayed.isNotEmpty()) {
                                TextButton(
                                    onClick = {
                                        selectedStatusIds = if (allUnsavedSelected) {
                                            emptySet()
                                        } else {
                                            unsavedDisplayed.mapTo(mutableSetOf()) { it.id }
                                        }
                                    }
                                ) {
                                    Text(
                                        text = stringResource(
                                            if (allUnsavedSelected) {
                                                UiR.string.status_clear_selection
                                            } else {
                                                UiR.string.status_select_all
                                            }
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }

                            AnimatedVisibility(
                                visible = selectionCount > 0,
                                enter = fadeIn(),
                                exit = fadeOut()
                            ) {
                                Button(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        val toSave = uiState.statuses.filter { it.id in selectedStatusIds && !it.isSaved }
                                        onSaveStatuses(toSave)
                                        selectedStatusIds = emptySet()
                                        isSelectionMode = false
                                    },
                                    enabled = uiState.savingStatusId == null,
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    )
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SaveAlt,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(UiR.string.status_save_count, selectionCount),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            IconButton(
                                onClick = {
                                    selectedStatusIds = emptySet()
                                    isSelectionMode = false
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(UiR.string.common_close),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    } else if (unsavedDisplayed.isNotEmpty()) {
                        TextButton(
                            onClick = { isSelectionMode = true }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Checklist,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(UiR.string.status_select),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                // Filters row: All, Photos, Videos + Saved filter chip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = uiState.filter == StatusFilter.ALL && !filterSavedOnly,
                        onClick = {
                            filterSavedOnly = false
                            onSetFilter(StatusFilter.ALL)
                        },
                        label = { Text(stringResource(UiR.string.status_all)) },
                        shape = ChipShape,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )

                    FilterChip(
                        selected = uiState.filter == StatusFilter.IMAGES && !filterSavedOnly,
                        onClick = {
                            filterSavedOnly = false
                            onSetFilter(StatusFilter.IMAGES)
                        },
                        label = { Text(stringResource(UiR.string.status_images)) },
                        shape = ChipShape,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )

                    FilterChip(
                        selected = uiState.filter == StatusFilter.VIDEOS && !filterSavedOnly,
                        onClick = {
                            filterSavedOnly = false
                            onSetFilter(StatusFilter.VIDEOS)
                        },
                        label = { Text(stringResource(UiR.string.status_videos)) },
                        shape = ChipShape,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )

                    FilterChip(
                        selected = filterSavedOnly,
                        onClick = { filterSavedOnly = !filterSavedOnly },
                        leadingIcon = if (filterSavedOnly) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else null,
                        label = { Text(stringResource(UiR.string.status_saved)) },
                        shape = ChipShape,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    )
                }

                // 2-column grid of StatusCard
                if (displayedStatuses.isEmpty() && !uiState.isScanning) {
                    EmptyState(
                        icon = Icons.Rounded.PhotoLibrary,
                        title = stringResource(UiR.string.status_empty_title),
                        description = stringResource(UiR.string.status_empty_description),
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(
                            items = displayedStatuses,
                            key = { it.id }
                        ) { status ->
                            val isSelected = status.id in selectedStatusIds
                            StatusCard(
                                status = status,
                                isSelected = isSelected,
                                selectionMode = selectionActive,
                                onClick = {
                                    if (selectionActive) {
                                        if (!status.isSaved) {
                                            selectedStatusIds = if (isSelected) {
                                                selectedStatusIds - status.id
                                            } else {
                                                selectedStatusIds + status.id
                                            }
                                        }
                                    } else {
                                        previewStatusId = status.id
                                    }
                                },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    isSelectionMode = true
                                    if (!status.isSaved) {
                                        selectedStatusIds = selectedStatusIds + status.id
                                    }
                                }
                            )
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

    val previewIndex = previewStatusId?.let { id ->
        displayedStatuses.indexOfFirst { it.id == id }
    } ?: -1
    if (previewIndex >= 0) {
        StatusPreviewDialog(
            statuses = displayedStatuses,
            initialIndex = previewIndex,
            savingStatusId = uiState.savingStatusId,
            onSaveStatus = { status ->
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onSaveStatus(status)
            },
            onShareStatus = { status -> shareStatusMedia(context, status) },
            onExtractAudio = onExtractAudio,
            onDismiss = { previewStatusId = null }
        )
    }
}

internal fun isPackageInstalled(context: Context, packageName: String): Boolean {
    return try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(packageName, 0)
        }
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    } catch (_: Exception) {
        false
    }
}

private fun shareStatusMedia(context: Context, status: WhatsAppStatus) {
    runCatching {
        val targetUri = Uri.parse(status.savedPath?.takeIf { it.isNotBlank() } ?: status.uriString)
        val mimeType = if (status.mediaType == StatusMediaType.VIDEO) "video/mp4" else "image/*"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, targetUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, status.fileName))
    }
}

@Preview(name = "Status Screen - Dark", showBackground = true)
@Composable
private fun StatusBrowserScreenDarkPreview() {
    MediaSaverTheme(darkTheme = true) {
        StatusBrowserScreenContent(
            uiState = StatusUiState(
                isPermissionGranted = true,
                statuses = listOf(
                    WhatsAppStatus(
                        id = "1",
                        fileName = "photo_1.jpg",
                        uriString = "content://media/1",
                        mediaType = StatusMediaType.IMAGE,
                        fileSize = 1024L * 250,
                        lastModified = System.currentTimeMillis()
                    ),
                    WhatsAppStatus(
                        id = "2",
                        fileName = "video_1.mp4",
                        uriString = "content://media/2",
                        mediaType = StatusMediaType.VIDEO,
                        fileSize = 1024L * 1024 * 3,
                        lastModified = System.currentTimeMillis(),
                        isSaved = true
                    )
                )
            ),
            snackbarHostState = remember { SnackbarHostState() },
            onGrantAccess = {},
            onRefresh = {},
            onSaveStatus = {},
            onSetFilter = {}
        )
    }
}

@Preview(name = "Status Screen - Not Granted", showBackground = true)
@Composable
private fun StatusBrowserScreenNotGrantedPreview() {
    MediaSaverTheme(darkTheme = false) {
        StatusBrowserScreenContent(
            uiState = StatusUiState(isPermissionGranted = false),
            snackbarHostState = remember { SnackbarHostState() },
            onGrantAccess = {},
            onRefresh = {},
            onSaveStatus = {},
            onSetFilter = {}
        )
    }
}

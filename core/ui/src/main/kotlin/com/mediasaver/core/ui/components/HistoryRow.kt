package com.mediasaver.core.ui.components

import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.mediasaver.core.model.DownloadTask
import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.ui.R as UiR
import com.mediasaver.core.ui.theme.CardShape
import com.mediasaver.core.ui.theme.MediaSaverTheme
import com.mediasaver.core.ui.theme.ThumbShape
import com.mediasaver.core.ui.util.rememberMediaCoverModel
import com.mediasaver.core.ui.util.shimmerBackground
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HistoryRow(
    task: DownloadTask,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleFavorite: (() -> Unit)? = null,
    onAddToPlaylist: (() -> Unit)? = null,
    onExtractAudio: (() -> Unit)? = null,
    onSplitStatus: ((Int) -> Unit)? = null,
    onTrimVideo: (() -> Unit)? = null,
    onEditAudioTags: (() -> Unit)? = null,
    onToggleVault: (() -> Unit)? = null,
    isVaultItem: Boolean = false,
    showVideoTools: Boolean = false,
    showAudioTagTool: Boolean = false,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onToggleSelect: (() -> Unit)? = null,
    onLongPress: (() -> Unit)? = null
) {
    var menuExpanded by remember { mutableStateOf(false) }

    val containerColor = if (isSelectionMode && isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val borderColor = if (isSelectionMode && isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }

    Card(
        shape = CardShape,
        colors = CardDefaults.cardColors(
            containerColor = containerColor
        ),
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = {
                    if (isSelectionMode) {
                        onToggleSelect?.invoke()
                    } else {
                        onOpen()
                    }
                },
                onLongClick = onLongPress
            )
            .border(
                width = if (isSelectionMode && isSelected) 1.5.dp else 1.dp,
                color = borderColor,
                shape = CardShape
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isSelectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelect?.invoke() }
                )
            }

            // 56dp rounded thumb (ThumbShape 16dp)
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(ThumbShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                val cleanThumbnailUrl = task.thumbnailUrl?.takeIf { it.isNotBlank() }
                val resolvedModel = rememberMediaCoverModel(
                    filePath = task.filePath,
                    thumbnailUrl = cleanThumbnailUrl,
                    mimeType = task.mimeType,
                    selectedFormat = task.selectedFormat
                )
                var fallbackToThumbnail by remember(task.id, task.filePath, cleanThumbnailUrl) {
                    mutableStateOf(false)
                }
                val imageModel: Any? = if (fallbackToThumbnail && cleanThumbnailUrl != null) {
                    cleanThumbnailUrl
                } else {
                    resolvedModel
                }
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(imageModel)
                        .crossfade(true)
                        .build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onError = {
                        if (!fallbackToThumbnail && cleanThumbnailUrl != null && imageModel != cleanThumbnailUrl) {
                            fallbackToThumbnail = true
                        }
                    },
                    loading = {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .shimmerBackground()
                        )
                    },
                    error = {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = task.platform.getIcon(),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Title + meta line (platform • date • size)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.title ?: stringResource(UiR.string.history_downloaded_media),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(3.dp))

                val metaString = buildString {
                    append(task.platform.getDisplayName())
                    val dateFormatted = formatHistoricalDate(task.completedAt ?: task.createdAt)
                    if (dateFormatted.isNotBlank()) {
                        append(" • ")
                        append(dateFormatted)
                    }
                    val size = task.totalBytes?.takeIf { it > 0 } ?: task.downloadedBytes.takeIf { it > 0 }
                    if (size != null) {
                        append(" • ")
                        append(formatFileSize(size))
                    }
                }

                Text(
                    text = metaString,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Favorite heart toggle (hidden during multi-select)
            if (!isSelectionMode && onToggleFavorite != null) {
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = if (task.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = stringResource(UiR.string.history_favorite),
                        tint = if (task.isFavorite) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Trailing overflow menu
            if (!isSelectionMode) {
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(UiR.string.history_options),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(UiR.string.history_open)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onOpen()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(UiR.string.history_share)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onShare()
                            }
                        )
                        if (!isVaultItem && onAddToPlaylist != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(UiR.string.history_add_to_playlist)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp)
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onAddToPlaylist()
                                }
                            )
                        }
                        if (onToggleVault != null && !task.filePath.isNullOrBlank() &&
                            !task.filePath.orEmpty().startsWith("https://", ignoreCase = true)
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(
                                            if (isVaultItem) UiR.string.vault_restore_to_gallery
                                            else UiR.string.vault_move_to_vault
                                        )
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (isVaultItem) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp)
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onToggleVault()
                                }
                            )
                        }
                        if (showVideoTools && (onExtractAudio != null || onSplitStatus != null || onTrimVideo != null)) {
                            HorizontalDivider()
                            if (onTrimVideo != null) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(UiR.string.history_trim_video)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Tune,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onTrimVideo()
                                    }
                                )
                            }
                            if (onExtractAudio != null) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(UiR.string.history_extract_audio)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.GraphicEq,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onExtractAudio()
                                    }
                                )
                            }
                            if (onSplitStatus != null) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(UiR.string.history_split_status_30)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCut,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onSplitStatus(30)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(UiR.string.history_split_status_60)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCut,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onSplitStatus(60)
                                    }
                                )
                            }
                            HorizontalDivider()
                        }
                        if (showAudioTagTool && onEditAudioTags != null) {
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(stringResource(UiR.string.history_edit_audio_tags)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.EditNote,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp)
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onEditAudioTags()
                                }
                            )
                            HorizontalDivider()
                        }
                        DropdownMenuItem(
                            text = {
                                Text(stringResource(UiR.string.history_delete), color = MaterialTheme.colorScheme.error)
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
    }
}

private fun formatHistoricalDate(timestamp: Long): String {
    if (timestamp <= 0L) return ""
    val sdf = SimpleDateFormat("MMM d", Locale.getDefault())
    return sdf.format(Date(timestamp))
}

private fun formatFileSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val exp = (Math.log(bytes.toDouble()) / Math.log(1024.0)).toInt()
    val pre = "KMGTPE"[exp - 1]
    return String.format(Locale.US, "%.1f %sB", bytes / Math.pow(1024.0, exp.toDouble()), pre)
}

@Preview(name = "Dark Theme", showBackground = true)
@Composable
private fun HistoryRowDarkPreview() {
    MediaSaverTheme(darkTheme = true) {
        Column(modifier = Modifier.padding(16.dp)) {
            HistoryRow(
                task = DownloadTask(
                    id = "1",
                    url = "https://youtube.com/watch?v=123",
                    platform = PlatformId.YOUTUBE,
                    mediaId = "123",
                    title = "Sample History Video Title",
                    downloadedBytes = 18_400_000L,
                    totalBytes = 18_400_000L,
                    completedAt = System.currentTimeMillis()
                ),
                onOpen = {},
                onShare = {},
                onDelete = {}
            )
        }
    }
}

@Preview(name = "Light Theme", showBackground = true)
@Composable
private fun HistoryRowLightPreview() {
    MediaSaverTheme(darkTheme = false) {
        Column(modifier = Modifier.padding(16.dp)) {
            HistoryRow(
                task = DownloadTask(
                    id = "1",
                    url = "https://youtube.com/watch?v=123",
                    platform = PlatformId.YOUTUBE,
                    mediaId = "123",
                    title = "Sample History Video Title",
                    downloadedBytes = 18_400_000L,
                    totalBytes = 18_400_000L,
                    completedAt = System.currentTimeMillis()
                ),
                onOpen = {},
                onShare = {},
                onDelete = {}
            )
        }
    }
}

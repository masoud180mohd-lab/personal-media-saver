package com.mediasaver.feature.history.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.Window
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.mediasaver.core.model.AudioEqPreset
import com.mediasaver.core.model.PlaybackState
import com.mediasaver.core.model.SUPPORTED_PLAYBACK_SPEEDS
import com.mediasaver.core.model.StreamInfo
import com.mediasaver.core.model.SubtitleTrack
import com.mediasaver.core.model.companionAudio
import com.mediasaver.core.model.formatPlaybackTime
import com.mediasaver.core.ui.R as UiR
import com.mediasaver.core.ui.theme.CardShape
import com.mediasaver.core.ui.theme.ChipShape
import com.mediasaver.core.ui.theme.ThumbShape
import com.mediasaver.core.ui.util.rememberIsReduceMotionEnabled
import com.mediasaver.core.ui.util.rememberMediaCoverModel
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private val HudPillShape = RoundedCornerShape(8.dp)
private val GlassFill = Color.Black.copy(alpha = 0.48f)
private val GlassBorder = Color.White.copy(alpha = 0.24f)
private val StreamAccent = Color(0xFF38BDF8)
private val OfflineAccent = Color(0xFF34D399)
private val SLEEP_PRESET_MINUTES = listOf(15, 30, 45, 60)
private val QUALITY_HEIGHT_REGEX = Regex("(\\d{3,4})p", RegexOption.IGNORE_CASE)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun Window?.setSystemBarsVisible(visible: Boolean) {
    if (this == null) return
    runCatching {
        val controller = WindowCompat.getInsetsController(this, decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (visible) {
            controller.show(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}

private enum class GestureHudKind {
    BRIGHTNESS,
    VOLUME,
    REWIND,
    FORWARD
}

private data class GestureHudState(
    val kind: GestureHudKind,
    val percent: Int = 0
)

/**
 * Borderless video surface rendered directly in the Activity root when in Picture-in-Picture mode.
 */
@Composable
fun PipVideoSurface(
    aspectRatio: Float,
    onAttachSurface: (SurfaceHolder?) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = Color.Black
    ) {
        VideoSurfaceView(
            aspectRatio = aspectRatio,
            fillScreen = false,
            onAttachSurface = onAttachSurface
        )
    }
}

@Composable
fun MiniAudioPlayerBar(
    state: PlaybackState,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val item = state.currentItem ?: return
    val progress = if (state.durationMs > 0L) {
        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    // Keep rectangular Surface without shape/border/shadowElevation to avoid Robolectric click dispatch bugs.
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(
                thickness = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            )
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(ThumbShape)
                        .clickable(onClick = onExpand)
                        .padding(end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MediaCoverThumb(
                        filePath = item.filePath,
                        thumbnailUrl = item.thumbnailUrl,
                        mimeType = item.mimeType,
                        selectedFormat = item.selectedFormat,
                        shape = ThumbShape,
                        fallbackIconSize = 24.dp,
                        modifier = Modifier
                            .size(48.dp)
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                shape = ThumbShape
                            )
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = item.title?.takeIf { it.isNotBlank() }
                                ?: stringResource(UiR.string.player_video_title_fallback),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val subtitle = buildList {
                            item.artist?.takeIf { it.isNotBlank() }?.let(::add)
                            add("${formatPlaybackTime(state.positionMs)} / ${formatPlaybackTime(state.durationMs)}")
                            if (state.playbackSpeed != 1.0f) add("${state.playbackSpeed}x")
                        }.joinToString(" • ")
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (state.isBuffering) {
                    Box(
                        modifier = Modifier.size(40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp
                        )
                    }
                } else {
                    IconButton(
                        onClick = onTogglePlayPause,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(
                                if (state.isPlaying) UiR.string.player_pause else UiR.string.player_play
                            ),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(UiR.string.player_close),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullAudioPlayerSheet(
    state: PlaybackState,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onRewind10: () -> Unit,
    onForward10: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onOpenExternal: () -> Unit,
    onDownloadCurrent: (() -> Unit)? = null,
    onSetSleepTimerMinutes: ((Int) -> Unit)? = null,
    onSetSleepAtEndOfMedia: (() -> Unit)? = null,
    onCancelSleepTimer: (() -> Unit)? = null,
    onSelectSubtitle: ((SubtitleTrack?) -> Unit)? = null,
    onLoadLocalSubtitle: (() -> Unit)? = null,
    onExportActiveSubtitle: (() -> Unit)? = null,
    onCycleAbLoop: (() -> Unit)? = null,
    onClearAbLoop: (() -> Unit)? = null,
    onSelectEqPreset: ((AudioEqPreset) -> Unit)? = null,
    onPlayFromQueue: ((String) -> Unit)? = null
) {
    if (state.currentItem == null) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        FullAudioPlayerContent(
            state = state,
            onTogglePlayPause = onTogglePlayPause,
            onSeekTo = onSeekTo,
            onRewind10 = onRewind10,
            onForward10 = onForward10,
            onPrevious = onPrevious,
            onNext = onNext,
            onSelectSpeed = onSelectSpeed,
            onOpenExternal = onOpenExternal,
            onDownloadCurrent = onDownloadCurrent,
            onSetSleepTimerMinutes = onSetSleepTimerMinutes,
            onSetSleepAtEndOfMedia = onSetSleepAtEndOfMedia,
            onCancelSleepTimer = onCancelSleepTimer,
            onCycleAbLoop = onCycleAbLoop,
            onClearAbLoop = onClearAbLoop,
            onSelectEqPreset = onSelectEqPreset,
            onPlayFromQueue = onPlayFromQueue
        )
    }
}

@Composable
fun FullAudioPlayerContent(
    state: PlaybackState,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onRewind10: () -> Unit,
    onForward10: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onOpenExternal: () -> Unit,
    modifier: Modifier = Modifier,
    onDownloadCurrent: (() -> Unit)? = null,
    onSetSleepTimerMinutes: ((Int) -> Unit)? = null,
    onSetSleepAtEndOfMedia: (() -> Unit)? = null,
    onCancelSleepTimer: (() -> Unit)? = null,
    onSelectSubtitle: ((SubtitleTrack?) -> Unit)? = null,
    onLoadLocalSubtitle: (() -> Unit)? = null,
    onExportActiveSubtitle: (() -> Unit)? = null,
    onCycleAbLoop: (() -> Unit)? = null,
    onClearAbLoop: (() -> Unit)? = null,
    onSelectEqPreset: ((AudioEqPreset) -> Unit)? = null,
    onPlayFromQueue: ((String) -> Unit)? = null
) {
    val item = state.currentItem ?: return
    val isStream = state.isRemoteStream
    var showSleepDialog by remember { mutableStateOf(false) }
    var showEqDialog by remember { mutableStateOf(false) }
    var showQueueDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(bottom = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(UiR.string.player_now_playing).uppercase(),
                style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.8.sp),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            SourceStatusPill(
                label = stringResource(
                    if (isStream) UiR.string.player_badge_stream else UiR.string.player_badge_offline
                ),
                accentColor = if (isStream) StreamAccent else OfflineAccent,
                darkOverlay = false
            )
        }

        Surface(
            shape = CardShape,
            tonalElevation = 4.dp,
            shadowElevation = 10.dp,
            border = BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            )
        ) {
            MediaCoverThumb(
                filePath = item.filePath,
                thumbnailUrl = item.thumbnailUrl,
                mimeType = item.mimeType,
                selectedFormat = item.selectedFormat,
                shape = CardShape,
                fallbackIconSize = 68.dp,
                modifier = Modifier.size(232.dp)
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = item.title?.takeIf { it.isNotBlank() }
                    ?: stringResource(UiR.string.player_video_title_fallback),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface
            )
            val metaText = listOfNotNull(
                item.artist?.takeIf { it.isNotBlank() },
                item.album?.takeIf { it.isNotBlank() }
            ).joinToString(" • ")
            if (metaText.isNotEmpty()) {
                Text(
                    text = metaText,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        state.errorMessage?.let { error ->
            PlayerErrorPill(message = error)
        }

        SeekProgressBar(
            positionMs = state.positionMs,
            durationMs = state.durationMs,
            onSeekTo = onSeekTo,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onPrevious,
                enabled = state.hasPrevious || state.positionMs > 0L,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = stringResource(UiR.string.player_previous),
                    modifier = Modifier.size(28.dp)
                )
            }
            FilledTonalIconButton(
                onClick = onRewind10,
                modifier = Modifier.size(48.dp),
                shape = CircleShape,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            ) {
                Icon(
                    imageVector = Icons.Rounded.Replay10,
                    contentDescription = stringResource(UiR.string.player_rewind_10),
                    modifier = Modifier.size(26.dp)
                )
            }
            FilledIconButton(
                onClick = onTogglePlayPause,
                modifier = Modifier.size(66.dp),
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                if (state.isBuffering) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.5.dp
                    )
                } else {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(
                            if (state.isPlaying) UiR.string.player_pause else UiR.string.player_play
                        ),
                        modifier = Modifier.size(34.dp)
                    )
                }
            }
            FilledTonalIconButton(
                onClick = onForward10,
                modifier = Modifier.size(48.dp),
                shape = CircleShape,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            ) {
                Icon(
                    imageVector = Icons.Rounded.Forward10,
                    contentDescription = stringResource(UiR.string.player_forward_10),
                    modifier = Modifier.size(26.dp)
                )
            }
            IconButton(
                onClick = onNext,
                enabled = state.hasNext,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = stringResource(UiR.string.player_next),
                    modifier = Modifier.size(28.dp)
                )
            }
        }

        SpeedSelectorRow(
            selectedSpeed = state.playbackSpeed,
            onSelectSpeed = onSelectSpeed
        )

        if (onCycleAbLoop != null || onSelectEqPreset != null || (onPlayFromQueue != null && state.queue.size > 1)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onCycleAbLoop != null) {
                    val loopLabel = formatAbLoopChipLabel(
                        loopStartMs = state.loopStartMs,
                        loopEndMs = state.loopEndMs
                    )
                    val loopActive = state.loopStartMs != null
                    FilledTonalButton(
                        onClick = onCycleAbLoop,
                        modifier = Modifier.heightIn(min = 44.dp),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (loopActive) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            contentColor = if (loopActive) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Repeat,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = loopLabel,
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            maxLines = 1
                        )
                    }
                }
                if (onSelectEqPreset != null) {
                    val eqHighlighted = state.eqPreset != AudioEqPreset.FLAT
                    FilledTonalButton(
                        onClick = { showEqDialog = true },
                        modifier = Modifier.heightIn(min = 44.dp),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (eqHighlighted) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            contentColor = if (eqHighlighted) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = eqPresetShortLabel(state.eqPreset),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1
                        )
                    }
                }
                if (onPlayFromQueue != null && state.queue.size > 1) {
                    FilledTonalButton(
                        onClick = { showQueueDialog = true },
                        modifier = Modifier.heightIn(min = 44.dp),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(UiR.string.player_queue_count, state.queue.size),
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            maxLines = 1
                        )
                    }
                }
            }
        }

        if (onSetSleepTimerMinutes != null || (onDownloadCurrent != null && isStream)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (onSetSleepTimerMinutes != null) {
                    FilledTonalButton(
                        onClick = { showSleepDialog = true },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 46.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (state.hasSleepTimer) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            contentColor = if (state.hasSleepTimer) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bedtime,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(UiR.string.player_sleep_timer),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (onDownloadCurrent != null && isStream) {
                    FilledTonalButton(
                        onClick = onDownloadCurrent,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 46.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(UiR.string.player_download_now),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        FilledTonalButton(
            onClick = onOpenExternal,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(UiR.string.player_open_external),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
        }
    }

    if (showSleepDialog && onSetSleepTimerMinutes != null) {
        SleepTimerDialog(
            state = state,
            onDismiss = { showSleepDialog = false },
            onSelectMinutes = { mins ->
                onSetSleepTimerMinutes(mins)
                showSleepDialog = false
            },
            onSelectEndOfMedia = {
                onSetSleepAtEndOfMedia?.invoke()
                showSleepDialog = false
            },
            onCancelTimer = {
                onCancelSleepTimer?.invoke()
                showSleepDialog = false
            }
        )
    }

    if (showEqDialog && onSelectEqPreset != null) {
        EqualizerPickerDialog(
            selectedPreset = state.eqPreset,
            onDismiss = { showEqDialog = false },
            onSelectPreset = { preset ->
                onSelectEqPreset(preset)
                showEqDialog = false
            }
        )
    }

    if (showQueueDialog && onPlayFromQueue != null) {
        PlaybackQueueDialog(
            state = state,
            onDismiss = { showQueueDialog = false },
            onSelectItem = { downloadId ->
                showQueueDialog = false
                onPlayFromQueue(downloadId)
            }
        )
    }
}

@Composable
fun InAppVideoPlayerDialog(
    state: PlaybackState,
    aspectRatio: Float,
    onAttachSurface: (SurfaceHolder?) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onRewind10: () -> Unit,
    onForward10: () -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onOpenExternal: () -> Unit,
    onClose: () -> Unit,
    onEnterPip: (() -> Unit)? = null,
    onSwitchToBackgroundAudio: (() -> Unit)? = null,
    onSelectQuality: ((StreamInfo) -> Unit)? = null,
    onDownloadCurrent: (() -> Unit)? = null,
    onSetSleepTimerMinutes: ((Int) -> Unit)? = null,
    onSetSleepAtEndOfMedia: (() -> Unit)? = null,
    onCancelSleepTimer: (() -> Unit)? = null,
    onSelectSubtitle: ((SubtitleTrack?) -> Unit)? = null,
    onLoadLocalSubtitle: (() -> Unit)? = null,
    onExportActiveSubtitle: (() -> Unit)? = null,
    onCycleAbLoop: (() -> Unit)? = null,
    onClearAbLoop: (() -> Unit)? = null,
    onSelectEqPreset: ((AudioEqPreset) -> Unit)? = null,
    onPlayFromQueue: ((String) -> Unit)? = null
) {
    val item = state.currentItem ?: return
    val isStream = state.isRemoteStream
    val reduceMotion = rememberIsReduceMotionEnabled()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val hostStatusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val hostNavBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var showControls by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var isFullscreen by rememberSaveable { mutableStateOf(false) }
    var fillScreen by rememberSaveable { mutableStateOf(false) }
    var isLocked by rememberSaveable { mutableStateOf(false) }
    var showUnlockButton by remember { mutableStateOf(false) }
    var unlockTick by remember { mutableIntStateOf(0) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var showSubtitleDialog by remember { mutableStateOf(false) }
    var showEqDialog by remember { mutableStateOf(false) }
    var showQueueDialog by remember { mutableStateOf(false) }
    var gestureHud by remember { mutableStateOf<GestureHudState?>(null) }
    var gestureHudTick by remember { mutableIntStateOf(0) }
    var surfaceWidthPx by remember { mutableIntStateOf(0) }
    var surfaceHeightPx by remember { mutableIntStateOf(0) }

    val selectableStreams = remember(state.availableStreams) {
        buildSelectableStreams(state.availableStreams)
    }

    val bumpControlsTimer: () -> Unit = {
        showControls = true
        interactionTick++
    }

    val showTransientGestureHud: (GestureHudState) -> Unit = { hud ->
        gestureHud = hud
        gestureHudTick++
    }

    LaunchedEffect(
        showControls,
        interactionTick,
        state.isPlaying,
        state.isBuffering,
        state.errorMessage,
        isLocked,
        showQualityDialog,
        showSleepDialog,
        showSubtitleDialog,
        showEqDialog,
        showQueueDialog
    ) {
        if (!isLocked && showControls && !showQualityDialog && !showSleepDialog &&
            !showSubtitleDialog && !showEqDialog && !showQueueDialog &&
            state.isPlaying && !state.isBuffering && state.errorMessage == null
        ) {
            delay(3_500L)
            showControls = false
        }
    }

    LaunchedEffect(isLocked, showUnlockButton, unlockTick) {
        if (isLocked && showUnlockButton) {
            delay(2_500L)
            showUnlockButton = false
        }
    }

    LaunchedEffect(gestureHud, gestureHudTick) {
        if (gestureHud != null) {
            delay(1_100L)
            gestureHud = null
        }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val dialogView = LocalView.current
        val dialogWindow = remember(dialogView) {
            (dialogView.parent as? DialogWindowProvider)?.window
        }
        val topInset = maxOf(WindowInsets.statusBars.asPaddingValues().calculateTopPadding(), hostStatusTop)
        val bottomInset = maxOf(WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(), hostNavBottom)

        var currentBrightness by remember(dialogWindow) {
            mutableFloatStateOf(
                dialogWindow?.attributes?.screenBrightness?.takeIf { it in 0.01f..1f } ?: 0.5f
            )
        }
        var currentVolumeFraction by remember(audioManager) {
            val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
            val vol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: (maxVol / 2)
            mutableFloatStateOf(vol.toFloat() / maxVol.toFloat())
        }

        // Keep screen awake while video is actively playing or buffering.
        DisposableEffect(dialogView, dialogWindow, activity, state.isPlaying, state.isBuffering) {
            val keepAwake = state.isPlaying || state.isBuffering
            runCatching {
                dialogView.keepScreenOn = keepAwake
                if (keepAwake) {
                    dialogWindow?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    dialogWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
            onDispose {
                runCatching {
                    dialogView.keepScreenOn = false
                    dialogWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
        }

        // Toggle fullscreen orientation and immersive system bars cleanly.
        DisposableEffect(isFullscreen, aspectRatio, activity, dialogWindow, dialogView) {
            runCatching {
                if (isFullscreen) {
                    activity?.requestedOrientation = if (aspectRatio >= 1f) {
                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    } else {
                        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    }
                    dialogWindow.setSystemBarsVisible(false)
                    activity?.window.setSystemBarsVisible(false)
                } else {
                    activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    dialogWindow.setSystemBarsVisible(true)
                    activity?.window.setSystemBarsVisible(true)
                }
            }
            onDispose {
                runCatching {
                    activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    dialogWindow.setSystemBarsVisible(true)
                    activity?.window.setSystemBarsVisible(true)
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color.Black
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged {
                        surfaceWidthPx = it.width
                        surfaceHeightPx = it.height
                    }
                    .pointerInput(isLocked, surfaceWidthPx) {
                        detectTapGestures(
                            onTap = {
                                if (isLocked) {
                                    showUnlockButton = true
                                    unlockTick++
                                } else if (showControls) {
                                    showControls = false
                                } else {
                                    bumpControlsTimer()
                                }
                            },
                            onDoubleTap = { offset ->
                                if (isLocked) {
                                    showUnlockButton = true
                                    unlockTick++
                                } else if (surfaceWidthPx > 0) {
                                    when {
                                        offset.x < surfaceWidthPx * 0.4f -> {
                                            onRewind10()
                                            showTransientGestureHud(GestureHudState(GestureHudKind.REWIND))
                                        }
                                        offset.x > surfaceWidthPx * 0.6f -> {
                                            onForward10()
                                            showTransientGestureHud(GestureHudState(GestureHudKind.FORWARD))
                                        }
                                        else -> {
                                            bumpControlsTimer()
                                            onTogglePlayPause()
                                        }
                                    }
                                }
                            }
                        )
                    }
                    .pointerInput(isLocked, surfaceWidthPx, surfaceHeightPx, dialogWindow, audioManager) {
                        if (isLocked) return@pointerInput
                        detectVerticalDragGestures(
                            onVerticalDrag = { change, dragAmount ->
                                if (surfaceWidthPx <= 0 || surfaceHeightPx <= 0) return@detectVerticalDragGestures
                                change.consume()
                                val deltaFraction = -dragAmount / (surfaceHeightPx * 0.7f)
                                if (change.position.x < surfaceWidthPx * 0.5f) {
                                    val next = (currentBrightness + deltaFraction).coerceIn(0.05f, 1f)
                                    currentBrightness = next
                                    runCatching {
                                        dialogWindow?.let { win ->
                                            val attrs = win.attributes
                                            attrs.screenBrightness = next
                                            win.attributes = attrs
                                        }
                                    }
                                    showTransientGestureHud(
                                        GestureHudState(
                                            GestureHudKind.BRIGHTNESS,
                                            (next * 100f).roundToInt()
                                        )
                                    )
                                } else {
                                    val next = (currentVolumeFraction + deltaFraction).coerceIn(0f, 1f)
                                    currentVolumeFraction = next
                                    audioManager?.let { am ->
                                        val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                        val targetVol = (next * maxVol).roundToInt().coerceIn(0, maxVol)
                                        runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0) }
                                    }
                                    showTransientGestureHud(
                                        GestureHudState(
                                            GestureHudKind.VOLUME,
                                            (next * 100f).roundToInt()
                                        )
                                    )
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                VideoSurfaceView(
                    aspectRatio = aspectRatio,
                    fillScreen = fillScreen,
                    onAttachSurface = onAttachSurface
                )

                if (state.isBuffering && (!showControls || isLocked)) {
                    Surface(
                        shape = CircleShape,
                        color = GlassFill,
                        border = BorderStroke(1.dp, GlassBorder),
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(30.dp),
                                strokeWidth = 2.5.dp
                            )
                        }
                    }
                }

                // Active CC subtitle overlay (BiDi/RTL-aware via TextDirection.Content)
                val captionText = state.activeSubtitleText
                if (!captionText.isNullOrBlank()) {
                    val captionBottomPadding = when {
                        showControls && !isLocked -> if (isFullscreen) 172.dp else maxOf(bottomInset + 186.dp, 200.dp)
                        isFullscreen -> 24.dp
                        else -> maxOf(bottomInset + 24.dp, 36.dp)
                    }
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 24.dp)
                            .padding(bottom = captionBottomPadding),
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Black.copy(alpha = 0.78f)
                    ) {
                        Text(
                            text = captionText,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                textDirection = TextDirection.Content,
                                lineHeight = 24.sp
                            ),
                            fontWeight = FontWeight.Medium,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }

                // Transient HUD badge for double-tap seek / swipe brightness & volume
                AnimatedVisibility(
                    visible = gestureHud != null,
                    enter = fadeIn(tween(if (reduceMotion) 0 else 120)),
                    exit = fadeOut(tween(if (reduceMotion) 0 else 180)),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = topInset + 84.dp)
                ) {
                    gestureHud?.let { hud ->
                        GestureHudPill(hud = hud)
                    }
                }

                // Locked state: floating Unlock pill
                AnimatedVisibility(
                    visible = isLocked && showUnlockButton,
                    enter = fadeIn(tween(if (reduceMotion) 0 else 150)),
                    exit = fadeOut(tween(if (reduceMotion) 0 else 150)),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Surface(
                        onClick = {
                            isLocked = false
                            showUnlockButton = false
                            bumpControlsTimer()
                        },
                        shape = CircleShape,
                        color = GlassFill,
                        border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.4f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LockOpen,
                                contentDescription = stringResource(UiR.string.player_unlock_screen),
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = stringResource(UiR.string.player_unlock_screen),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = showControls && !isLocked,
                    enter = fadeIn(tween(if (reduceMotion) 0 else 200)),
                    exit = fadeOut(tween(if (reduceMotion) 0 else 200)),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.28f))
                    ) {
                        // Top frosted HUD bar + Pro action pills
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Black.copy(alpha = 0.88f), Color.Transparent)
                                    )
                                )
                                .padding(
                                    top = if (isFullscreen) 10.dp else topInset + 10.dp,
                                    start = 16.dp,
                                    end = 12.dp,
                                    bottom = 18.dp
                                ),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = item.title?.takeIf { it.isNotBlank() }
                                            ?: stringResource(UiR.string.player_video_title_fallback),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        SourceStatusPill(
                                            label = stringResource(
                                                if (isStream) UiR.string.player_badge_stream
                                                else UiR.string.player_badge_offline
                                            ),
                                            accentColor = if (isStream) StreamAccent else OfflineAccent,
                                            darkOverlay = true
                                        )
                                        item.selectedQuality?.takeIf { it.isNotBlank() }?.let { quality ->
                                            Surface(
                                                shape = HudPillShape,
                                                color = Color.White.copy(alpha = 0.14f),
                                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f))
                                            ) {
                                                Text(
                                                    text = quality,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Color.White,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        item.artist?.takeIf { it.isNotBlank() }?.let { artist ->
                                            Text(
                                                text = artist,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White.copy(alpha = 0.78f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                FrostedHudIconButton(
                                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = stringResource(UiR.string.player_open_external),
                                    onClick = {
                                        bumpControlsTimer()
                                        onOpenExternal()
                                    }
                                )
                                FrostedHudIconButton(
                                    icon = Icons.Rounded.Close,
                                    contentDescription = stringResource(UiR.string.player_close),
                                    onClick = onClose
                                )
                            }

                            // Pro action strip (Download, Background Audio, PiP, CC, A-B Loop, EQ, Queue, Sleep Timer)
                            if (onDownloadCurrent != null || onSwitchToBackgroundAudio != null ||
                                onEnterPip != null || onSetSleepTimerMinutes != null ||
                                onCycleAbLoop != null || onSelectEqPreset != null ||
                                (onPlayFromQueue != null && state.queue.size > 1) ||
                                (onSelectSubtitle != null && state.availableSubtitles.isNotEmpty())
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (onDownloadCurrent != null && isStream) {
                                        HudActionChip(
                                            icon = Icons.Rounded.Download,
                                            label = stringResource(UiR.string.player_download_now),
                                            highlighted = false,
                                            onClick = {
                                                bumpControlsTimer()
                                                onDownloadCurrent()
                                            }
                                        )
                                    }
                                    if ((onSelectSubtitle != null || onLoadLocalSubtitle != null) &&
                                        (state.availableSubtitles.isNotEmpty() || onLoadLocalSubtitle != null)
                                    ) {
                                        HudActionChip(
                                            icon = Icons.Rounded.ClosedCaption,
                                            label = stringResource(UiR.string.player_subtitles_cc),
                                            highlighted = state.activeSubtitleTrack != null,
                                            onClick = {
                                                bumpControlsTimer()
                                                showSubtitleDialog = true
                                            }
                                        )
                                    }
                                    if (onSwitchToBackgroundAudio != null) {
                                        HudActionChip(
                                            icon = Icons.Rounded.Headphones,
                                            label = stringResource(UiR.string.player_background_audio),
                                            highlighted = false,
                                            onClick = onSwitchToBackgroundAudio
                                        )
                                    }
                                    if (onEnterPip != null) {
                                        HudActionChip(
                                            icon = Icons.Rounded.PictureInPictureAlt,
                                            label = stringResource(UiR.string.player_pip),
                                            highlighted = false,
                                            onClick = onEnterPip
                                        )
                                    }
                                    if (onCycleAbLoop != null) {
                                        HudActionChip(
                                            icon = Icons.Rounded.Repeat,
                                            label = formatAbLoopChipLabel(
                                                loopStartMs = state.loopStartMs,
                                                loopEndMs = state.loopEndMs
                                            ),
                                            highlighted = state.loopStartMs != null,
                                            onClick = {
                                                bumpControlsTimer()
                                                onCycleAbLoop()
                                            }
                                        )
                                    }
                                    if (onSelectEqPreset != null) {
                                        HudActionChip(
                                            icon = Icons.Rounded.GraphicEq,
                                            label = eqPresetShortLabel(state.eqPreset),
                                            highlighted = state.eqPreset != AudioEqPreset.FLAT,
                                            onClick = {
                                                bumpControlsTimer()
                                                showEqDialog = true
                                            }
                                        )
                                    }
                                    if (onPlayFromQueue != null && state.queue.size > 1) {
                                        HudActionChip(
                                            icon = Icons.AutoMirrored.Rounded.QueueMusic,
                                            label = stringResource(UiR.string.player_queue_count, state.queue.size),
                                            highlighted = false,
                                            onClick = {
                                                bumpControlsTimer()
                                                showQueueDialog = true
                                            }
                                        )
                                    }
                                    if (onSetSleepTimerMinutes != null) {
                                        HudActionChip(
                                            icon = Icons.Rounded.Bedtime,
                                            label = stringResource(UiR.string.player_sleep_timer),
                                            highlighted = state.hasSleepTimer,
                                            onClick = {
                                                bumpControlsTimer()
                                                showSleepDialog = true
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // Center frosted transport controls
                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FrostedHudIconButton(
                                icon = Icons.Rounded.Replay10,
                                contentDescription = stringResource(UiR.string.player_rewind_10),
                                onClick = {
                                    bumpControlsTimer()
                                    onRewind10()
                                },
                                visualSize = 52.dp,
                                iconSize = 28.dp
                            )
                            FilledIconButton(
                                onClick = {
                                    bumpControlsTimer()
                                    onTogglePlayPause()
                                },
                                modifier = Modifier
                                    .size(68.dp)
                                    .border(1.5.dp, Color.White.copy(alpha = 0.30f), CircleShape),
                                shape = CircleShape,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                )
                            ) {
                                if (state.isBuffering) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(28.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.5.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = stringResource(
                                            if (state.isPlaying) UiR.string.player_pause else UiR.string.player_play
                                        ),
                                        modifier = Modifier.size(38.dp)
                                    )
                                }
                            }
                            FrostedHudIconButton(
                                icon = Icons.Rounded.Forward10,
                                contentDescription = stringResource(UiR.string.player_forward_10),
                                onClick = {
                                    bumpControlsTimer()
                                    onForward10()
                                },
                                visualSize = 52.dp,
                                iconSize = 28.dp
                            )
                        }

                        // Bottom HUD deck
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.92f))
                                    )
                                )
                                .padding(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 24.dp,
                                    bottom = if (isFullscreen) 12.dp else maxOf(bottomInset + 16.dp, 28.dp)
                                ),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            state.errorMessage?.let { error ->
                                PlayerErrorPill(message = error, darkOverlay = true)
                            }
                            SeekProgressBar(
                                positionMs = state.positionMs,
                                durationMs = state.durationMs,
                                onSeekTo = { pos ->
                                    bumpControlsTimer()
                                    onSeekTo(pos)
                                },
                                labelColor = Color.White,
                                isDarkOverlay = true,
                                showTimeRow = false
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "${formatPlaybackTime(state.positionMs)} / ${formatPlaybackTime(state.durationMs)}",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFeatureSettings = "tnum"
                                        ),
                                        fontWeight = FontWeight.Medium,
                                        color = Color.White
                                    )
                                    if (selectableStreams.size > 1 && onSelectQuality != null) {
                                        Surface(
                                            onClick = {
                                                bumpControlsTimer()
                                                showQualityDialog = true
                                            },
                                            shape = HudPillShape,
                                            color = GlassFill,
                                            border = BorderStroke(1.dp, GlassBorder)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.HighQuality,
                                                    contentDescription = stringResource(UiR.string.player_quality),
                                                    tint = Color.White,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Text(
                                                    text = state.activeStream?.let(::formatStreamLabel)
                                                        ?: item.selectedQuality
                                                        ?: stringResource(UiR.string.player_quality),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Color.White
                                                )
                                            }
                                        }
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    FrostedHudIconButton(
                                        icon = Icons.Rounded.Lock,
                                        contentDescription = stringResource(UiR.string.player_lock_screen),
                                        onClick = {
                                            isLocked = true
                                            showControls = false
                                            showUnlockButton = true
                                            unlockTick++
                                        },
                                        visualSize = 38.dp,
                                        iconSize = 18.dp
                                    )
                                    FrostedHudIconButton(
                                        icon = if (fillScreen) Icons.Rounded.FitScreen else Icons.Rounded.AspectRatio,
                                        contentDescription = stringResource(
                                            if (fillScreen) UiR.string.player_zoom_fit
                                            else UiR.string.player_zoom_fill
                                        ),
                                        onClick = {
                                            bumpControlsTimer()
                                            fillScreen = !fillScreen
                                        },
                                        visualSize = 38.dp,
                                        iconSize = 19.dp
                                    )
                                    FrostedHudIconButton(
                                        icon = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                        contentDescription = stringResource(
                                            if (isFullscreen) UiR.string.player_exit_fullscreen
                                            else UiR.string.player_fullscreen
                                        ),
                                        onClick = {
                                            bumpControlsTimer()
                                            isFullscreen = !isFullscreen
                                        },
                                        visualSize = 38.dp,
                                        iconSize = 21.dp
                                    )
                                }
                            }
                            SpeedSelectorRow(
                                selectedSpeed = state.playbackSpeed,
                                onSelectSpeed = { speed ->
                                    bumpControlsTimer()
                                    onSelectSpeed(speed)
                                },
                                labelColor = Color.White.copy(alpha = 0.85f),
                                isDarkOverlay = true
                            )
                        }
                    }
                }
            }
        }

        if (showQualityDialog && onSelectQuality != null) {
            QualityPickerDialog(
                streams = selectableStreams,
                activeStream = state.activeStream,
                onDismiss = { showQualityDialog = false },
                onSelect = { chosen ->
                    showQualityDialog = false
                    onSelectQuality(chosen)
                }
            )
        }

        if (showSleepDialog && onSetSleepTimerMinutes != null) {
            SleepTimerDialog(
                state = state,
                onDismiss = { showSleepDialog = false },
                onSelectMinutes = { mins ->
                    onSetSleepTimerMinutes(mins)
                    showSleepDialog = false
                },
                onSelectEndOfMedia = {
                    onSetSleepAtEndOfMedia?.invoke()
                    showSleepDialog = false
                },
                onCancelTimer = {
                    onCancelSleepTimer?.invoke()
                    showSleepDialog = false
                }
            )
        }

        if (showSubtitleDialog && (onSelectSubtitle != null || onLoadLocalSubtitle != null)) {
            SubtitlePickerDialog(
                tracks = state.availableSubtitles,
                activeTrack = state.activeSubtitleTrack,
                onDismiss = { showSubtitleDialog = false },
                onSelect = { track ->
                    showSubtitleDialog = false
                    onSelectSubtitle?.invoke(track)
                },
                onLoadLocal = onLoadLocalSubtitle?.let { loader ->
                    {
                        showSubtitleDialog = false
                        loader()
                    }
                },
                onExportActive = onExportActiveSubtitle?.let { exporter ->
                    {
                        showSubtitleDialog = false
                        exporter()
                    }
                }
            )
        }

        if (showEqDialog && onSelectEqPreset != null) {
            EqualizerPickerDialog(
                selectedPreset = state.eqPreset,
                onDismiss = { showEqDialog = false },
                onSelectPreset = { preset ->
                    onSelectEqPreset(preset)
                    showEqDialog = false
                }
            )
        }

        if (showQueueDialog && onPlayFromQueue != null) {
            PlaybackQueueDialog(
                state = state,
                onDismiss = { showQueueDialog = false },
                onSelectItem = { downloadId ->
                    showQueueDialog = false
                    onPlayFromQueue(downloadId)
                }
            )
        }
    }
}

@Composable
private fun formatAbLoopChipLabel(loopStartMs: Long?, loopEndMs: Long?): String = when {
    loopStartMs != null && loopEndMs != null ->
        "${formatPlaybackTime(loopStartMs)}→${formatPlaybackTime(loopEndMs)}"
    loopStartMs != null ->
        stringResource(UiR.string.player_ab_loop_a_set, formatPlaybackTime(loopStartMs))
    else ->
        stringResource(UiR.string.player_ab_loop)
}

@Composable
private fun eqPresetShortLabel(preset: AudioEqPreset): String = when (preset) {
    AudioEqPreset.FLAT -> stringResource(UiR.string.player_eq)
    AudioEqPreset.VOICE_CLARITY -> stringResource(UiR.string.player_eq_voice)
    AudioEqPreset.BASS_BOOST -> stringResource(UiR.string.player_eq_bass)
}

@Composable
private fun EqualizerPickerDialog(
    selectedPreset: AudioEqPreset,
    onDismiss: () -> Unit,
    onSelectPreset: (AudioEqPreset) -> Unit
) {
    val options = listOf(
        Triple(AudioEqPreset.FLAT, UiR.string.player_eq_flat, UiR.string.player_eq_flat_desc),
        Triple(AudioEqPreset.VOICE_CLARITY, UiR.string.player_eq_voice, UiR.string.player_eq_voice_desc),
        Triple(AudioEqPreset.BASS_BOOST, UiR.string.player_eq_bass, UiR.string.player_eq_bass_desc)
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = CardShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        title = {
            Text(
                text = stringResource(UiR.string.player_eq_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                options.forEach { (preset, labelRes, descRes) ->
                    val isSelected = selectedPreset == preset
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ThumbShape)
                            .clickable { onSelectPreset(preset) }
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                            Text(
                                text = stringResource(descRes),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(UiR.string.common_close))
            }
        }
    )
}

@Composable
private fun PlaybackQueueDialog(
    state: PlaybackState,
    onDismiss: () -> Unit,
    onSelectItem: (String) -> Unit
) {
    val activeId = state.currentItem?.id
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = CardShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        title = {
            Text(
                text = stringResource(UiR.string.player_queue_title, state.queue.size),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                state.queue.forEachIndexed { index, entry ->
                    val isCurrent = entry.id == activeId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ThumbShape)
                            .background(
                                if (isCurrent) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                } else {
                                    Color.Transparent
                                }
                            )
                            .clickable { onSelectItem(entry.id) }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "${index + 1}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = if (isCurrent) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.width(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.title?.takeIf { it.isNotBlank() }
                                    ?: stringResource(UiR.string.player_video_title_fallback),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                color = if (isCurrent) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val detail = listOfNotNull(
                                entry.artist?.takeIf { it.isNotBlank() },
                                entry.durationSeconds?.takeIf { it > 0 }?.let { formatPlaybackTime(it * 1000L) }
                            ).joinToString(" • ")
                            if (detail.isNotEmpty()) {
                                Text(
                                    text = detail,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (isCurrent) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(UiR.string.common_close))
            }
        }
    )
}

@Composable
private fun SubtitlePickerDialog(
    tracks: List<SubtitleTrack>,
    activeTrack: SubtitleTrack?,
    onDismiss: () -> Unit,
    onSelect: (SubtitleTrack?) -> Unit,
    onLoadLocal: (() -> Unit)? = null,
    onExportActive: (() -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = CardShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        title = {
            Text(
                text = stringResource(UiR.string.player_subtitles_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(ThumbShape)
                        .clickable { onSelect(null) }
                        .padding(horizontal = 10.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(UiR.string.player_subtitles_off),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (activeTrack == null) FontWeight.Bold else FontWeight.Normal,
                        color = if (activeTrack == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                    if (activeTrack == null) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                tracks.forEach { track ->
                    val isSelected = activeTrack?.url == track.url
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ThumbShape)
                            .clickable { onSelect(track) }
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (track.isAutoGenerated) {
                                stringResource(UiR.string.player_subtitles_auto, track.languageName)
                            } else {
                                track.languageName
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                if (onLoadLocal != null || (onExportActive != null && activeTrack != null)) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                    if (onLoadLocal != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(ThumbShape)
                                .clickable { onLoadLocal() }
                                .padding(horizontal = 10.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(UiR.string.player_subtitles_load_local),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (onExportActive != null && activeTrack != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(ThumbShape)
                                .clickable { onExportActive() }
                                .padding(horizontal = 10.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SaveAlt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(UiR.string.player_subtitles_save_local),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(UiR.string.common_close))
            }
        }
    )
}

@Composable
private fun HudActionChip(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (highlighted) accent.copy(alpha = 0.25f) else GlassFill,
        border = BorderStroke(1.dp, if (highlighted) accent else GlassBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (highlighted) accent else Color.White,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1
            )
            if (highlighted) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
            }
        }
    }
}

@Composable
private fun GestureHudPill(hud: GestureHudState) {
    val icon = when (hud.kind) {
        GestureHudKind.BRIGHTNESS -> Icons.Rounded.BrightnessHigh
        GestureHudKind.VOLUME -> Icons.AutoMirrored.Rounded.VolumeUp
        GestureHudKind.REWIND -> Icons.Rounded.Replay10
        GestureHudKind.FORWARD -> Icons.Rounded.Forward10
    }
    val text = when (hud.kind) {
        GestureHudKind.BRIGHTNESS -> stringResource(UiR.string.player_brightness, hud.percent)
        GestureHudKind.VOLUME -> stringResource(UiR.string.player_volume, hud.percent)
        GestureHudKind.REWIND -> "-10s"
        GestureHudKind.FORWARD -> "+10s"
    }
    Surface(
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = Color.White
            )
        }
    }
}

@Composable
private fun QualityPickerDialog(
    streams: List<StreamInfo>,
    activeStream: StreamInfo?,
    onDismiss: () -> Unit,
    onSelect: (StreamInfo) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = CardShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        title = {
            Text(
                text = stringResource(UiR.string.player_quality),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                streams.forEach { stream ->
                    val isActive = activeStream?.url == stream.url
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ThumbShape)
                            .clickable { onSelect(stream) }
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (stream.isAudioOnly) {
                                    stringResource(UiR.string.player_quality_audio_only)
                                } else {
                                    formatStreamLabel(stream)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            val detail = buildList {
                                stream.format?.uppercase()?.let(::add)
                                stream.bitrate?.takeIf { it > 0 }?.let { add("${it / 1000} kbps") }
                            }.joinToString(" • ")
                            if (detail.isNotEmpty()) {
                                Text(
                                    text = detail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (isActive) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(UiR.string.common_close))
            }
        }
    )
}

@Composable
private fun SleepTimerDialog(
    state: PlaybackState,
    onDismiss: () -> Unit,
    onSelectMinutes: (Int) -> Unit,
    onSelectEndOfMedia: () -> Unit,
    onCancelTimer: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = CardShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        title = {
            Text(
                text = stringResource(UiR.string.player_sleep_timer),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SLEEP_PRESET_MINUTES.forEach { minutes ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ThumbShape)
                            .clickable { onSelectMinutes(minutes) }
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(UiR.string.player_sleep_minutes, minutes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(ThumbShape)
                        .clickable(onClick = onSelectEndOfMedia)
                        .padding(horizontal = 10.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(UiR.string.player_sleep_end_of_media),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (state.sleepAtEndOfMedia) FontWeight.Bold else FontWeight.Normal,
                        color = if (state.sleepAtEndOfMedia) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                    if (state.sleepAtEndOfMedia) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (state.hasSleepTimer) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ThumbShape)
                            .clickable(onClick = onCancelTimer)
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(UiR.string.player_sleep_off),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(UiR.string.common_cancel))
            }
        }
    )
}

internal fun buildSelectableStreams(available: List<StreamInfo>): List<StreamInfo> {
    fun isHttps(s: StreamInfo) = s.url.startsWith("https://", ignoreCase = true)
    fun isImage(s: StreamInfo): Boolean {
        val mime = s.mimeType?.lowercase().orEmpty()
        val fmt = s.format?.lowercase().orEmpty()
        return mime.startsWith("image/") || fmt in setOf("jpg", "jpeg", "png", "webp", "gif")
    }
    fun heightOf(s: StreamInfo): Int =
        QUALITY_HEIGHT_REGEX.find(s.quality.orEmpty())?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0

    val httpsStreams = available.filter { isHttps(it) && !isImage(it) }
    val hasAnyAudio = httpsStreams.any { it.isAudioOnly }

    val videos = httpsStreams
        .filter { !it.isAudioOnly && (it.isProgressive || it.companionAudio(httpsStreams) != null || hasAnyAudio) }
        .groupBy { it.quality?.trim()?.lowercase().orEmpty() }
        .values
        .map { group ->
            group.maxWith(
                compareBy<StreamInfo>(
                    { it.isProgressive },
                    { it.format.equals("mp4", ignoreCase = true) },
                    { it.bitrate ?: 0 }
                )
            )
        }
        .sortedByDescending { heightOf(it) }

    val bestAudio = httpsStreams
        .filter { it.isAudioOnly }
        .maxWithOrNull(
            compareBy<StreamInfo>(
                { it.format.equals("m4a", ignoreCase = true) || it.mimeType?.contains("mp4", ignoreCase = true) == true },
                { it.bitrate ?: 0 }
            )
        )

    return buildList {
        addAll(videos)
        if (bestAudio != null) add(bestAudio)
    }
}

private fun formatStreamLabel(stream: StreamInfo): String =
    stream.quality?.takeIf { it.isNotBlank() } ?: stream.format?.uppercase() ?: "Stream"

@Composable
private fun FrostedHudIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    visualSize: Dp = 42.dp,
    iconSize: Dp = 20.dp
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(maxOf(visualSize, 48.dp))
    ) {
        Box(
            modifier = Modifier
                .size(visualSize)
                .clip(CircleShape)
                .background(GlassFill)
                .border(1.dp, GlassBorder, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
private fun SourceStatusPill(
    label: String,
    accentColor: Color,
    darkOverlay: Boolean
) {
    Surface(
        shape = HudPillShape,
        color = if (darkOverlay) accentColor.copy(alpha = 0.18f) else accentColor.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f))
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.6.sp),
            fontWeight = FontWeight.Bold,
            color = if (darkOverlay) accentColor else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun PlayerErrorPill(
    message: String,
    darkOverlay: Boolean = false
) {
    Surface(
        shape = CardShape,
        color = if (darkOverlay) {
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.92f)
        } else {
            MaterialTheme.colorScheme.errorContainer
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }
}

@Composable
private fun VideoSurfaceView(
    aspectRatio: Float,
    fillScreen: Boolean,
    onAttachSurface: (SurfaceHolder?) -> Unit
) {
    val safeRatio = aspectRatio.coerceIn(0.4f, 2.5f)
    DisposableEffect(Unit) {
        onDispose { onAttachSurface(null) }
    }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds(),
        contentAlignment = Alignment.Center
    ) {
        val containerRatio = if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else safeRatio
        val (videoWidth, videoHeight) = if (!fillScreen) {
            if (safeRatio > containerRatio) {
                maxWidth to (maxWidth / safeRatio)
            } else {
                (maxHeight * safeRatio) to maxHeight
            }
        } else {
            if (safeRatio > containerRatio) {
                (maxHeight * safeRatio) to maxHeight
            } else {
                maxWidth to (maxWidth / safeRatio)
            }
        }

        AndroidView(
            modifier = Modifier.size(width = videoWidth, height = videoHeight),
            factory = { context ->
                SurfaceView(context).apply {
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) {
                            onAttachSurface(holder)
                        }

                        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                            onAttachSurface(holder)
                        }

                        override fun surfaceDestroyed(holder: SurfaceHolder) {
                            onAttachSurface(null)
                        }
                    })
                }
            }
        )
    }
}

@Composable
private fun SeekProgressBar(
    positionMs: Long,
    durationMs: Long,
    onSeekTo: (Long) -> Unit,
    labelColor: Color,
    isDarkOverlay: Boolean = false,
    showTimeRow: Boolean = true
) {
    val maxDuration = durationMs.coerceAtLeast(1L).toFloat()
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember(positionMs, durationMs) {
        mutableFloatStateOf((positionMs.toFloat() / maxDuration).coerceIn(0f, 1f))
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Slider(
            value = dragFraction,
            onValueChange = { fraction ->
                isDragging = true
                dragFraction = fraction
            },
            onValueChangeFinished = {
                isDragging = false
                onSeekTo((dragFraction * maxDuration).toLong())
            },
            enabled = durationMs > 0L,
            colors = if (isDarkOverlay) {
                SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                    disabledThumbColor = Color.White.copy(alpha = 0.45f),
                    disabledInactiveTrackColor = Color.White.copy(alpha = 0.16f)
                )
            } else {
                SliderDefaults.colors()
            }
        )
        if (showTimeRow) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val shownPos = if (isDragging) (dragFraction * maxDuration).toLong() else positionMs
                Text(
                    text = formatPlaybackTime(shownPos),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = labelColor
                )
                Text(
                    text = formatPlaybackTime(durationMs),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = labelColor
                )
            }
        }
    }
}

@Composable
private fun SpeedSelectorRow(
    selectedSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
    labelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    isDarkOverlay: Boolean = false
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(UiR.string.player_speed),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = labelColor
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SUPPORTED_PLAYBACK_SPEEDS.forEach { speed ->
                val selected = kotlin.math.abs(selectedSpeed - speed) < 0.01f
                val label = if (speed == 1.0f || speed == 2.0f) "${speed.toInt()}x" else "${speed}x"
                val containerColor = when {
                    selected -> MaterialTheme.colorScheme.primary
                    isDarkOverlay -> Color.White.copy(alpha = 0.14f)
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                }
                val contentColor = when {
                    selected -> MaterialTheme.colorScheme.onPrimary
                    isDarkOverlay -> Color.White
                    else -> MaterialTheme.colorScheme.onSurface
                }
                val borderColor = when {
                    selected -> MaterialTheme.colorScheme.primary
                    isDarkOverlay -> Color.White.copy(alpha = 0.28f)
                    else -> MaterialTheme.colorScheme.outlineVariant
                }
                Surface(
                    selected = selected,
                    onClick = { onSelectSpeed(speed) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp),
                    shape = ChipShape,
                    color = containerColor,
                    contentColor = contentColor,
                    border = BorderStroke(1.dp, borderColor)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaCoverThumb(
    filePath: String?,
    thumbnailUrl: String?,
    mimeType: String? = null,
    selectedFormat: String? = null,
    shape: Shape = ThumbShape,
    fallbackIconSize: Dp = 24.dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center
    ) {
        val cleanThumbnailUrl = thumbnailUrl?.takeIf { it.isNotBlank() }
        val resolvedModel = rememberMediaCoverModel(
            filePath = filePath,
            thumbnailUrl = cleanThumbnailUrl,
            mimeType = mimeType,
            selectedFormat = selectedFormat
        )
        var fallbackToThumbnail by remember(filePath, cleanThumbnailUrl, mimeType, selectedFormat) {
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
            modifier = Modifier.fillMaxSize(),
            error = {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(fallbackIconSize)
                    )
                }
            }
        )
    }
}

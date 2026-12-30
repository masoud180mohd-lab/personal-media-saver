package com.mediasaver.feature.history.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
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
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.mediasaver.core.model.PlaybackState
import com.mediasaver.core.model.SUPPORTED_PLAYBACK_SPEEDS
import com.mediasaver.core.model.formatPlaybackTime
import com.mediasaver.core.ui.R as UiR
import com.mediasaver.core.ui.theme.CardShape
import com.mediasaver.core.ui.theme.ChipShape
import com.mediasaver.core.ui.theme.ThumbShape
import com.mediasaver.core.ui.util.rememberIsReduceMotionEnabled
import com.mediasaver.core.ui.util.rememberMediaCoverModel
import kotlinx.coroutines.delay

private val MiniPlayerShape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
private val HudPillShape = RoundedCornerShape(8.dp)
private val GlassFill = Color.Black.copy(alpha = 0.44f)
private val GlassBorder = Color.White.copy(alpha = 0.22f)
private val StreamAccent = Color(0xFF38BDF8)
private val OfflineAccent = Color(0xFF34D399)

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
    onOpenExternal: () -> Unit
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
            onOpenExternal = onOpenExternal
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
    modifier: Modifier = Modifier
) {
    val item = state.currentItem ?: return
    val isStream = item.filePath?.startsWith("https://", ignoreCase = true) == true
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
    onClose: () -> Unit
) {
    val item = state.currentItem ?: return
    val isStream = item.filePath?.startsWith("https://", ignoreCase = true) == true
    val reduceMotion = rememberIsReduceMotionEnabled()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val hostStatusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val hostNavBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var showControls by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var isFullscreen by rememberSaveable { mutableStateOf(false) }
    var fillScreen by rememberSaveable { mutableStateOf(false) }

    val bumpControlsTimer: () -> Unit = {
        showControls = true
        interactionTick++
    }

    LaunchedEffect(showControls, interactionTick, state.isPlaying, state.isBuffering, state.errorMessage) {
        if (showControls && state.isPlaying && !state.isBuffering && state.errorMessage == null) {
            delay(3_500L)
            showControls = false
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
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        if (showControls) {
                            showControls = false
                        } else {
                            bumpControlsTimer()
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                VideoSurfaceView(
                    aspectRatio = aspectRatio,
                    fillScreen = fillScreen,
                    onAttachSurface = onAttachSurface
                )

                if (state.isBuffering && !showControls) {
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

                AnimatedVisibility(
                    visible = showControls,
                    enter = fadeIn(tween(if (reduceMotion) 0 else 200)),
                    exit = fadeOut(tween(if (reduceMotion) 0 else 200)),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.28f))
                    ) {
                        // Top frosted HUD bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent)
                                    )
                                )
                                .padding(
                                    top = if (isFullscreen) 12.dp else topInset + 10.dp,
                                    start = 16.dp,
                                    end = 12.dp,
                                    bottom = 20.dp
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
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
                                Text(
                                    text = "${formatPlaybackTime(state.positionMs)} / ${formatPlaybackTime(state.durationMs)}",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    fontWeight = FontWeight.Medium,
                                    color = Color.White
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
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
                                        visualSize = 40.dp,
                                        iconSize = 20.dp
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
                                        visualSize = 40.dp,
                                        iconSize = 22.dp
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
    }
}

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

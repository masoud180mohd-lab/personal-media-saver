package com.mediasaver.feature.status

import android.media.MediaPlayer
import android.net.Uri
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.mediasaver.core.model.StatusMediaType
import com.mediasaver.core.model.WhatsAppStatus
import com.mediasaver.core.ui.R as UiR
import com.mediasaver.core.ui.util.shimmerBackground
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.Locale

@Composable
fun StatusPreviewDialog(
    statuses: List<WhatsAppStatus>,
    initialIndex: Int,
    savingStatusId: String?,
    onSaveStatus: (WhatsAppStatus) -> Unit,
    onShareStatus: (WhatsAppStatus) -> Unit,
    onExtractAudio: ((WhatsAppStatus) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    if (statuses.isEmpty()) return
    val hostStatusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val hostNavBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val topInset = maxOf(WindowInsets.statusBars.asPaddingValues().calculateTopPadding(), hostStatusTop)
        val bottomInset = maxOf(WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(), hostNavBottom)

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color.Black
        ) {
            StatusPreviewContent(
                statuses = statuses,
                initialIndex = initialIndex,
                savingStatusId = savingStatusId,
                onSaveStatus = onSaveStatus,
                onShareStatus = onShareStatus,
                onExtractAudio = onExtractAudio,
                onDismiss = onDismiss,
                topInset = topInset,
                bottomInset = bottomInset
            )
        }
    }
}

@Composable
fun StatusPreviewContent(
    statuses: List<WhatsAppStatus>,
    initialIndex: Int,
    savingStatusId: String?,
    onSaveStatus: (WhatsAppStatus) -> Unit,
    onShareStatus: (WhatsAppStatus) -> Unit,
    onExtractAudio: ((WhatsAppStatus) -> Unit)? = null,
    onDismiss: () -> Unit,
    topInset: Dp = 0.dp,
    bottomInset: Dp = 0.dp
) {
    if (statuses.isEmpty()) return
    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, statuses.lastIndex),
        pageCount = { statuses.size }
    )
    val currentStatus = statuses.getOrNull(pagerState.currentPage) ?: return
    var showChrome by remember { mutableStateOf(true) }
    var isCurrentPageZoomed by remember { mutableStateOf(false) }

    LaunchedEffect(pagerState.currentPage) {
        isCurrentPageZoomed = false
    }

    val bottomActionClearance = maxOf(bottomInset + 16.dp, 36.dp)

    Box(modifier = Modifier.fillMaxSize()) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !isCurrentPageZoomed,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val status = statuses[page]
            val mediaUri = Uri.parse(status.savedPath?.takeIf { it.isNotBlank() } ?: status.uriString)
            if (status.mediaType == StatusMediaType.VIDEO) {
                InlineStatusVideoPlayer(
                    uri = mediaUri,
                    isActivePage = pagerState.currentPage == page,
                    showControls = showChrome,
                    bottomControlsPadding = bottomActionClearance + 68.dp,
                    onToggleControls = { showChrome = !showChrome }
                )
            } else {
                ZoomableStatusImage(
                    uri = mediaUri,
                    contentDescription = status.fileName,
                    onZoomChanged = { zoomed ->
                        if (pagerState.currentPage == page) {
                            isCurrentPageZoomed = zoomed
                        }
                    },
                    onTap = { showChrome = !showChrome }
                )
            }
        }

        AnimatedVisibility(
            visible = showChrome,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                        )
                    )
                    .padding(top = topInset + 8.dp, start = 16.dp, end = 12.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(
                            UiR.string.status_preview_counter,
                            pagerState.currentPage + 1,
                            statuses.size
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    if (currentStatus.isSaved) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = stringResource(UiR.string.status_saved),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }

                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(UiR.string.common_close),
                        tint = Color.White
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = showChrome,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                        )
                    )
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = 20.dp,
                        bottom = bottomActionClearance
                    ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { onShareStatus(currentStatus) },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.45f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(UiR.string.status_share),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (onExtractAudio != null && currentStatus.mediaType == StatusMediaType.VIDEO) {
                    FilledIconButton(
                        onClick = { onExtractAudio(currentStatus) },
                        enabled = savingStatusId == null,
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = Color.White.copy(alpha = 0.16f),
                            contentColor = Color.White
                        ),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = stringResource(UiR.string.history_extract_audio),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                val isSavingThis = savingStatusId == currentStatus.id
                Button(
                    onClick = { onSaveStatus(currentStatus) },
                    enabled = !currentStatus.isSaved && savingStatusId == null,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        disabledContainerColor = if (currentStatus.isSaved) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                        disabledContentColor = if (currentStatus.isSaved) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            Color.White.copy(alpha = 0.5f)
                        }
                    ),
                    modifier = Modifier.weight(1.3f)
                ) {
                    when {
                        isSavingThis -> {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(UiR.string.status_saving),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        currentStatus.isSaved -> {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(UiR.string.status_saved),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        else -> {
                            Icon(
                                imageVector = Icons.Rounded.SaveAlt,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(UiR.string.status_save),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoomableStatusImage(
    uri: Uri,
    contentDescription: String,
    onZoomChanged: (Boolean) -> Unit,
    onTap: () -> Unit
) {
    var scale by remember(uri) { mutableFloatStateOf(1f) }
    var offset by remember(uri) { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .pointerInput(uri) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = {
                        val target = if (scale > 1.2f) 1f else 2.5f
                        scale = target
                        offset = Offset.Zero
                        onZoomChanged(target > 1.05f)
                    }
                )
            }
            .pointerInput(uri) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pointerCount = event.changes.count { it.pressed }
                        if (pointerCount > 1 || scale > 1.05f) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val newScale = (scale * zoomChange).coerceIn(1f, 4f)
                            val maxX = (containerSize.width * (newScale - 1f)) / 2f
                            val maxY = (containerSize.height * (newScale - 1f)) / 2f
                            val newOffset = if (newScale <= 1.05f) {
                                Offset.Zero
                            } else {
                                Offset(
                                    x = (offset.x + panChange.x).coerceIn(-maxX, maxX),
                                    y = (offset.y + panChange.y).coerceIn(-maxY, maxY)
                                )
                            }
                            if (zoomChange != 1f || panChange != Offset.Zero || newScale != scale) {
                                scale = if (newScale <= 1.02f) 1f else newScale
                                offset = newOffset
                                onZoomChanged(scale > 1.05f)
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        SubcomposeAsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(uri)
                .crossfade(true)
                .build(),
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            loading = {
                Box(modifier = Modifier.fillMaxSize().shimmerBackground())
            },
            error = {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.PhotoLibrary,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.5f),
                        modifier = Modifier.size(56.dp)
                    )
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y
                )
        )
    }
}

@Composable
private fun InlineStatusVideoPlayer(
    uri: Uri,
    isActivePage: Boolean,
    showControls: Boolean,
    bottomControlsPadding: Dp,
    onToggleControls: () -> Unit
) {
    val context = LocalContext.current
    var surfaceHolder by remember { mutableStateOf<SurfaceHolder?>(null) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var isPrepared by remember(uri, isActivePage) { mutableStateOf(false) }
    var isPlaying by remember(uri, isActivePage) { mutableStateOf(false) }
    var isMuted by remember(uri, isActivePage) { mutableStateOf(false) }
    var durationMs by remember(uri, isActivePage) { mutableLongStateOf(0L) }
    var positionMs by remember(uri, isActivePage) { mutableLongStateOf(0L) }
    var aspectRatio by remember(uri) { mutableFloatStateOf(9f / 16f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember(positionMs, durationMs) {
        val denom = durationMs.coerceAtLeast(1L).toFloat()
        mutableFloatStateOf((positionMs.toFloat() / denom).coerceIn(0f, 1f))
    }

    DisposableEffect(uri, isActivePage) {
        if (!isActivePage) {
            onDispose {}
        } else {
            val mp = runCatching {
                MediaPlayer().apply {
                    setDataSource(context, uri)
                    isLooping = true
                    surfaceHolder?.let { runCatching { setDisplay(it) } }
                    setOnVideoSizeChangedListener { _, w, h ->
                        if (w > 0 && h > 0) {
                            aspectRatio = (w.toFloat() / h.toFloat()).coerceIn(0.4f, 2.5f)
                        }
                    }
                    setOnPreparedListener { prepared ->
                        isPrepared = true
                        durationMs = prepared.duration.coerceAtLeast(0).toLong()
                        val volume = if (isMuted) 0f else 1f
                        runCatching { prepared.setVolume(volume, volume) }
                        runCatching { prepared.start() }
                        isPlaying = runCatching { prepared.isPlaying }.getOrDefault(false)
                    }
                    prepareAsync()
                }
            }.getOrNull()
            mediaPlayer = mp
            onDispose {
                isPrepared = false
                isPlaying = false
                mediaPlayer = null
                mp?.let { player ->
                    runCatching { player.setDisplay(null) }
                    runCatching { player.stop() }
                    runCatching { player.reset() }
                    runCatching { player.release() }
                }
            }
        }
    }

    LaunchedEffect(surfaceHolder, mediaPlayer) {
        val mp = mediaPlayer ?: return@LaunchedEffect
        runCatching { mp.setDisplay(surfaceHolder) }
    }

    LaunchedEffect(isActivePage, isPrepared, isPlaying) {
        while (isActive && isActivePage && isPrepared && isPlaying) {
            mediaPlayer?.let { mp ->
                runCatching {
                    positionMs = mp.currentPosition.coerceAtLeast(0).toLong()
                    isPlaying = mp.isPlaying
                }
            }
            delay(250L)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(uri) {
                detectTapGestures(onTap = { onToggleControls() })
            },
        contentAlignment = Alignment.Center
    ) {
        if (isActivePage) {
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(aspectRatio),
                factory = { ctx ->
                    SurfaceView(ctx).apply {
                        holder.addCallback(object : SurfaceHolder.Callback {
                            override fun surfaceCreated(holder: SurfaceHolder) {
                                surfaceHolder = holder
                            }

                            override fun surfaceChanged(holder: SurfaceHolder, f: Int, w: Int, h: Int) {
                                surfaceHolder = holder
                            }

                            override fun surfaceDestroyed(holder: SurfaceHolder) {
                                surfaceHolder = null
                            }
                        })
                    }
                }
            )
        }

        if (isActivePage && !isPrepared) {
            CircularProgressIndicator(color = Color.White)
        }

        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                FilledIconButton(
                    onClick = {
                        val mp = mediaPlayer ?: return@FilledIconButton
                        if (!isPrepared) return@FilledIconButton
                        runCatching {
                            if (mp.isPlaying) {
                                mp.pause()
                                isPlaying = false
                            } else {
                                mp.start()
                                isPlaying = true
                            }
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(64.dp),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.6f),
                        contentColor = Color.White
                    )
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(
                            if (isPlaying) UiR.string.player_pause else UiR.string.player_play
                        ),
                        modifier = Modifier.size(36.dp)
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp)
                        .padding(bottom = bottomControlsPadding)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val shownPos = if (isDragging) {
                            (dragFraction * durationMs.coerceAtLeast(1L)).toLong()
                        } else {
                            positionMs
                        }
                        Text(
                            text = "${formatStatusDuration(shownPos)} / ${formatStatusDuration(durationMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                        IconButton(
                            onClick = {
                                val nextMuted = !isMuted
                                isMuted = nextMuted
                                val vol = if (nextMuted) 0f else 1f
                                mediaPlayer?.let { runCatching { it.setVolume(vol, vol) } }
                            }
                        ) {
                            Icon(
                                imageVector = if (isMuted) {
                                    Icons.AutoMirrored.Rounded.VolumeOff
                                } else {
                                    Icons.AutoMirrored.Rounded.VolumeUp
                                },
                                contentDescription = stringResource(
                                    if (isMuted) UiR.string.status_unmute else UiR.string.status_mute
                                ),
                                tint = Color.White
                            )
                        }
                    }

                    Slider(
                        value = dragFraction,
                        onValueChange = { fraction ->
                            isDragging = true
                            dragFraction = fraction
                        },
                        onValueChangeFinished = {
                            isDragging = false
                            val targetMs = (dragFraction * durationMs.coerceAtLeast(1L)).toInt()
                            mediaPlayer?.let { mp ->
                                if (isPrepared) {
                                    runCatching { mp.seekTo(targetMs) }
                                    positionMs = targetMs.toLong()
                                }
                            }
                        },
                        enabled = durationMs > 0L
                    )
                }
            }
        }
    }
}

private fun formatStatusDuration(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}

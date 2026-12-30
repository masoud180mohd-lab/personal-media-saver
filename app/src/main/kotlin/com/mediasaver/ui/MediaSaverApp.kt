package com.mediasaver.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.mediasaver.core.domain.usecase.EnqueueDownloadUseCase
import com.mediasaver.core.domain.usecase.GetActiveDownloadsUseCase
import com.mediasaver.core.domain.usecase.GetDownloadHistoryUseCase
import com.mediasaver.core.model.DownloadStatus
import com.mediasaver.core.model.DownloadTask
import com.mediasaver.core.model.PlaybackState
import com.mediasaver.core.model.companionAudio
import com.mediasaver.core.model.error.AppError
import com.mediasaver.core.ui.R as UiR
import com.mediasaver.core.ui.util.rememberIsReduceMotionEnabled
import com.mediasaver.feature.download.DownloadScreen
import com.mediasaver.feature.history.HistoryScreen
import com.mediasaver.feature.history.openMediaExternally
import com.mediasaver.feature.history.player.FullAudioPlayerSheet
import com.mediasaver.feature.history.player.InAppPlaybackController
import com.mediasaver.feature.history.player.InAppVideoPlayerDialog
import com.mediasaver.feature.history.player.MiniAudioPlayerBar
import com.mediasaver.feature.history.player.PipVideoSurface
import com.mediasaver.feature.home.HomeScreen
import com.mediasaver.feature.settings.SettingsScreen
import com.mediasaver.feature.status.StatusBrowserScreen
import com.mediasaver.ui.navigation.Screen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaSaverApp(
    sharedUrl: String?,
    getActiveDownloadsUseCase: GetActiveDownloadsUseCase,
    getDownloadHistoryUseCase: GetDownloadHistoryUseCase? = null,
    enqueueDownloadUseCase: EnqueueDownloadUseCase? = null,
    playbackController: InAppPlaybackController? = null,
    isInPipMode: Boolean = false,
    onEnterPip: ((Float) -> Unit)? = null,
    onRequestBiometricAuth: ((title: String, subtitle: String, onResult: (Boolean, String?) -> Unit) -> Unit)? = null,
    onVaultVisibleChanged: ((Boolean) -> Unit)? = null,
    onSharedUrlConsumed: () -> Unit = {},
    navController: NavHostController = rememberNavController()
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: Screen.Home.route

    val activeDownloads by getActiveDownloadsUseCase().collectAsState(initial = emptyList())
    val activeCount = activeDownloads.size

    val completedDownloads = if (getDownloadHistoryUseCase != null) {
        getDownloadHistoryUseCase().collectAsState(initial = emptyList()).value
    } else {
        emptyList()
    }

    val playbackState by playbackController?.state?.collectAsState()
        ?: remember { mutableStateOf(PlaybackState()) }
    val videoAspectRatio by playbackController?.videoAspectRatio?.collectAsState()
        ?: remember { mutableFloatStateOf(16f / 9f) }
    var showFullAudioPlayer by remember { mutableStateOf(false) }

    val isSettingsOpen = currentRoute == Screen.Settings.route
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var awaitingSecondBackExit by remember { mutableStateOf(false) }
    val pressBackAgainToast = stringResource(UiR.string.nav_press_back_again_exit)

    LaunchedEffect(awaitingSecondBackExit) {
        if (awaitingSecondBackExit) {
            delay(2_000L)
            awaitingSecondBackExit = false
        }
    }

    BackHandler(
        enabled = currentRoute == Screen.Home.route &&
            !showFullAudioPlayer &&
            !(playbackState.hasActiveItem && playbackState.isVideo) &&
            !awaitingSecondBackExit
    ) {
        awaitingSecondBackExit = true
        Toast.makeText(context, pressBackAgainToast, Toast.LENGTH_SHORT).show()
    }
    val downloadQueuedToast = stringResource(UiR.string.player_download_queued)
    val duplicateToast = stringResource(UiR.string.home_duplicate_item)
    val muxErrorToast = stringResource(UiR.string.error_muxing_failed)
    val subtitleLoadedToast = stringResource(UiR.string.player_subtitle_loaded)
    val subtitleLoadFailedToast = stringResource(UiR.string.player_subtitle_load_failed)
    val subtitleSavedToast = stringResource(UiR.string.player_subtitle_saved)
    val subtitleSaveFailedToast = stringResource(UiR.string.player_subtitle_save_failed)

    val loadSubtitleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null && playbackController != null) {
            val displayName = resolveDisplayName(context, uri)
            playbackController.loadLocalSubtitle(uri.toString(), displayName) { loaded ->
                Toast.makeText(
                    context,
                    if (loaded) subtitleLoadedToast else subtitleLoadFailedToast,
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val exportSubtitleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/vtt")
    ) { uri: Uri? ->
        if (uri != null && playbackController != null) {
            playbackController.exportActiveSubtitleToUri(uri.toString()) { saved ->
                Toast.makeText(
                    context,
                    if (saved) subtitleSavedToast else subtitleSaveFailedToast,
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val continueItem = remember(completedDownloads, playbackState.hasActiveItem, playbackState.isPlaying) {
        val recent = playbackController?.getMostRecentResumableEntry() ?: return@remember null
        val match = completedDownloads.firstOrNull {
            it.id == recent.first && !it.filePath.isNullOrBlank() &&
                !it.filePath.orEmpty().startsWith("https://", ignoreCase = true)
        } ?: return@remember null
        match to recent.second
    }

    val downloadCurrentStream: (() -> Unit)? =
        if (enqueueDownloadUseCase != null && playbackState.isRemoteStream && playbackState.activeStream != null) {
            {
                val current = playbackState.currentItem
                val requested = playbackState.activeStream
                if (current != null && requested != null) {
                    val audio = if (requested.isVideoOnly) {
                        requested.companionAudio(playbackState.availableStreams)
                    } else {
                        null
                    }
                    val primary = if (requested.isVideoOnly && audio == null) {
                        playbackState.availableStreams.firstOrNull { it.isProgressive }
                    } else {
                        requested
                    }
                    if (primary == null) {
                        Toast.makeText(context, muxErrorToast, Toast.LENGTH_SHORT).show()
                    } else {
                        val task = DownloadTask(
                            id = UUID.randomUUID().toString(),
                            url = current.url,
                            platform = current.platform,
                            mediaId = current.mediaId,
                            title = current.title,
                            thumbnailUrl = primary.thumbnailUrl ?: current.thumbnailUrl,
                            status = DownloadStatus.QUEUED,
                            selectedQuality = primary.quality,
                            selectedFormat = primary.format,
                            mimeType = primary.mimeType,
                            totalBytes = primary.fileSize,
                            durationSeconds = current.durationSeconds,
                            artist = current.artist
                        )
                        coroutineScope.launch {
                            try {
                                enqueueDownloadUseCase(task, primary, audio)
                                Toast.makeText(context, downloadQueuedToast, Toast.LENGTH_SHORT).show()
                            } catch (_: AppError.DuplicateDownload) {
                                Toast.makeText(context, duplicateToast, Toast.LENGTH_SHORT).show()
                            } catch (e: Exception) {
                                Toast.makeText(
                                    context,
                                    e.localizedMessage ?: downloadQueuedToast,
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }
                }
            }
        } else {
            null
        }

    // Android PiP renders the Activity root window instead of Dialogs.
    if (isInPipMode && playbackState.hasActiveItem && playbackState.isVideo) {
        PipVideoSurface(
            aspectRatio = videoAspectRatio,
            onAttachSurface = { holder -> playbackController?.attachVideoSurface(holder) }
        )
        return
    }

    LaunchedEffect(playbackState.hasActiveItem, playbackState.isVideo) {
        if (!playbackState.hasActiveItem || playbackState.isVideo) {
            showFullAudioPlayer = false
        }
    }

    LaunchedEffect(sharedUrl) {
        if (!sharedUrl.isNullOrBlank() && currentRoute != Screen.Home.route) {
            navController.navigate(Screen.Home.route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
            }
        }
    }

    val isReduceMotion = rememberIsReduceMotionEnabled()
    val density = LocalDensity.current
    val slideOffsetPx = remember(density) { density.run { 12.dp.roundToPx() } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = when {
                            isSettingsOpen -> stringResource(UiR.string.nav_settings)
                            else -> stringResource(UiR.string.nav_app_name)
                        },
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium
                    )
                },
                navigationIcon = {
                    if (isSettingsOpen) {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(UiR.string.common_back)
                            )
                        }
                    }
                },
                actions = {
                    if (!isSettingsOpen) {
                        IconButton(onClick = { navController.navigate(Screen.Settings.route) }) {
                            Icon(
                                Icons.Rounded.Settings,
                                contentDescription = stringResource(UiR.string.nav_settings),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            Column {
                if (playbackState.hasActiveItem && !playbackState.isVideo && !isSettingsOpen) {
                    MiniAudioPlayerBar(
                        state = playbackState,
                        onExpand = { showFullAudioPlayer = true },
                        onTogglePlayPause = { playbackController?.togglePlayPause() },
                        onClose = { playbackController?.stop() }
                    )
                }
                AnimatedVisibility(visible = !isSettingsOpen) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Screen.bottomNavItems.forEach { screen ->
                            val selected = currentRoute == screen.route
                            val screenLabel = when (screen) {
                                Screen.Home -> stringResource(UiR.string.nav_home)
                                Screen.Downloads -> stringResource(UiR.string.nav_downloads)
                                Screen.History -> stringResource(UiR.string.nav_history)
                                Screen.Status -> stringResource(UiR.string.nav_status)
                                Screen.Settings -> stringResource(UiR.string.nav_settings)
                            }

                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    if (currentRoute != screen.route) {
                                        navController.navigate(screen.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                },
                                icon = {
                                    if (screen == Screen.Downloads && activeCount > 0) {
                                        BadgedBox(
                                            badge = {
                                                Badge {
                                                    Text("$activeCount")
                                                }
                                            }
                                        ) {
                                            Icon(screen.icon, contentDescription = screenLabel)
                                        }
                                    } else {
                                        Icon(screen.icon, contentDescription = screenLabel)
                                    }
                                },
                                label = { Text(screenLabel) }
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Home.route,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            enterTransition = {
                if (isReduceMotion) fadeIn(tween(0)) else fadeIn(tween(250)) + slideInHorizontally(tween(250)) { slideOffsetPx }
            },
            exitTransition = {
                if (isReduceMotion) fadeOut(tween(0)) else fadeOut(tween(200)) + slideOutHorizontally(tween(200)) { -slideOffsetPx }
            },
            popEnterTransition = {
                if (isReduceMotion) fadeIn(tween(0)) else fadeIn(tween(250)) + slideInHorizontally(tween(250)) { -slideOffsetPx }
            },
            popExitTransition = {
                if (isReduceMotion) fadeOut(tween(0)) else fadeOut(tween(200)) + slideOutHorizontally(tween(200)) { slideOffsetPx }
            }
        ) {
            composable(Screen.Home.route) {
                HomeScreen(
                    initialSharedUrl = sharedUrl,
                    onSharedUrlConsumed = onSharedUrlConsumed,
                    onNavigateToDownloads = {
                        navController.navigate(Screen.Downloads.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                        }
                    },
                    continueItem = continueItem,
                    onResumeContinue = playbackController?.let { controller ->
                        { task ->
                            val isAudio = task.mimeType?.startsWith("audio/", ignoreCase = true) == true ||
                                task.selectedFormat?.lowercase() in setOf("m4a", "mp3", "aac", "ogg", "opus")
                            controller.play(task, listOf(task), isVideo = !isAudio)
                            if (isAudio) {
                                showFullAudioPlayer = true
                            }
                        }
                    },
                    onPlayInApp = playbackController?.let { controller ->
                        { task, queue, isVideo, companionAudioUrl, availableStreams, activeStream, availableSubtitles ->
                            controller.play(
                                task = task,
                                queue = queue,
                                isVideo = isVideo,
                                companionAudioUrl = companionAudioUrl,
                                availableStreams = availableStreams,
                                activeStream = activeStream,
                                availableSubtitles = availableSubtitles
                            )
                            if (!isVideo) {
                                showFullAudioPlayer = true
                            }
                        }
                    }
                )
            }

            composable(Screen.Downloads.route) {
                DownloadScreen()
            }

            composable(Screen.History.route) {
                val vaultTitle = stringResource(UiR.string.vault_auth_title)
                val vaultSubtitle = stringResource(UiR.string.vault_auth_subtitle)
                val vaultUnavailable = stringResource(UiR.string.app_lock_no_credential)
                HistoryScreen(
                    onPlayInApp = playbackController?.let { controller ->
                        { task, queue, isVideo ->
                            controller.play(task, queue, isVideo)
                            if (!isVideo) {
                                showFullAudioPlayer = true
                            }
                        }
                    },
                    onRequestVaultAuth = onRequestBiometricAuth?.let { auth ->
                        { callback ->
                            auth(vaultTitle, vaultSubtitle) { ok, err ->
                                if (!ok && err == null) {
                                    Toast.makeText(context, vaultUnavailable, Toast.LENGTH_SHORT).show()
                                } else if (!ok && !err.isNullOrBlank()) {
                                    Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                                }
                                callback(ok)
                            }
                        }
                    },
                    onVaultVisibleChanged = onVaultVisibleChanged
                )
            }

            composable(Screen.Status.route) {
                StatusBrowserScreen()
            }

            composable(Screen.Settings.route) {
                val lockTitle = stringResource(UiR.string.app_lock_prompt_title)
                val lockEnableSub = stringResource(UiR.string.app_lock_prompt_enable_subtitle)
                val lockDisableSub = stringResource(UiR.string.app_lock_prompt_disable_subtitle)
                SettingsScreen(
                    onRequestAppLockToggle = onRequestBiometricAuth?.let { auth ->
                        { targetEnabled, onVerified ->
                            auth(
                                lockTitle,
                                if (targetEnabled) lockEnableSub else lockDisableSub,
                                onVerified
                            )
                        }
                    }
                )
            }
        }
    }

    if (showFullAudioPlayer && playbackState.hasActiveItem && !playbackState.isVideo) {
        FullAudioPlayerSheet(
            state = playbackState,
            onDismiss = { showFullAudioPlayer = false },
            onTogglePlayPause = { playbackController?.togglePlayPause() },
            onSeekTo = { playbackController?.seekTo(it) },
            onRewind10 = { playbackController?.seekBy(-10_000L) },
            onForward10 = { playbackController?.seekBy(10_000L) },
            onPrevious = { playbackController?.playPrevious() },
            onNext = { playbackController?.playNext() },
            onSelectSpeed = { playbackController?.setSpeed(it) },
            onOpenExternal = {
                playbackState.currentItem?.let { item ->
                    openMediaExternally(context, item)
                }
            },
            onDownloadCurrent = downloadCurrentStream,
            onSetSleepTimerMinutes = playbackController?.let { controller ->
                { mins -> controller.setSleepTimerMinutes(mins) }
            },
            onSetSleepAtEndOfMedia = playbackController?.let { controller ->
                { controller.setSleepAtEndOfMedia() }
            },
            onCancelSleepTimer = playbackController?.let { controller ->
                { controller.cancelSleepTimer() }
            },
            onCycleAbLoop = playbackController?.let { controller ->
                { controller.cycleAbLoop() }
            },
            onClearAbLoop = playbackController?.let { controller ->
                { controller.clearAbLoop() }
            },
            onSelectEqPreset = playbackController?.let { controller ->
                { preset -> controller.setEqPreset(preset) }
            },
            onPlayFromQueue = playbackController?.let { controller ->
                { downloadId -> controller.playFromQueue(downloadId) }
            }
        )
    }

    if (playbackState.hasActiveItem && playbackState.isVideo) {
        InAppVideoPlayerDialog(
            state = playbackState,
            aspectRatio = videoAspectRatio,
            onAttachSurface = { holder -> playbackController?.attachVideoSurface(holder) },
            onTogglePlayPause = { playbackController?.togglePlayPause() },
            onSeekTo = { playbackController?.seekTo(it) },
            onRewind10 = { playbackController?.seekBy(-10_000L) },
            onForward10 = { playbackController?.seekBy(10_000L) },
            onSelectSpeed = { playbackController?.setSpeed(it) },
            onOpenExternal = {
                playbackState.currentItem?.let { item ->
                    playbackController?.pause()
                    openMediaExternally(context, item)
                }
            },
            onClose = { playbackController?.stop() },
            onEnterPip = onEnterPip?.let { enterPip ->
                { enterPip(videoAspectRatio) }
            },
            onSwitchToBackgroundAudio = playbackController?.let { controller ->
                {
                    controller.switchToBackgroundAudio()
                    showFullAudioPlayer = false
                }
            },
            onSelectQuality = playbackController?.let { controller ->
                { stream -> controller.switchQuality(stream) }
            },
            onDownloadCurrent = downloadCurrentStream,
            onSetSleepTimerMinutes = playbackController?.let { controller ->
                { mins -> controller.setSleepTimerMinutes(mins) }
            },
            onSetSleepAtEndOfMedia = playbackController?.let { controller ->
                { controller.setSleepAtEndOfMedia() }
            },
            onCancelSleepTimer = playbackController?.let { controller ->
                { controller.cancelSleepTimer() }
            },
            onSelectSubtitle = playbackController?.let { controller ->
                { track -> controller.selectSubtitleTrack(track) }
            },
            onLoadLocalSubtitle = playbackController?.let {
                { loadSubtitleLauncher.launch(arrayOf("text/vtt", "application/x-subrip", "text/plain", "*/*")) }
            },
            onExportActiveSubtitle = playbackController?.let {
                {
                    val activeTrack = playbackState.activeSubtitleTrack
                    val baseTitle = playbackState.currentItem?.title?.replace(Regex("""[^\w\- ]+"""), "")
                        ?.trim()?.take(40)?.ifBlank { "subtitles" } ?: "subtitles"
                    val lang = activeTrack?.languageCode?.ifBlank { "cc" } ?: "cc"
                    val ext = activeTrack?.format?.takeIf { it == "srt" || it == "vtt" } ?: "vtt"
                    exportSubtitleLauncher.launch("${baseTitle}_${lang}.$ext")
                }
            },
            onCycleAbLoop = playbackController?.let { controller ->
                { controller.cycleAbLoop() }
            },
            onClearAbLoop = playbackController?.let { controller ->
                { controller.clearAbLoop() }
            },
            onSelectEqPreset = playbackController?.let { controller ->
                { preset -> controller.setEqPreset(preset) }
            },
            onPlayFromQueue = playbackController?.let { controller ->
                { downloadId -> controller.playFromQueue(downloadId) }
            }
        )
    }
}

private fun resolveDisplayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
}.getOrNull()

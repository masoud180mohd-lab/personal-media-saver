package com.mediasaver.feature.history.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState as AndroidPlaybackState
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.SurfaceHolder
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes as Media3AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import coil.imageLoader
import coil.request.ImageRequest
import com.mediasaver.core.common.WebVttSrtParser
import com.mediasaver.core.model.AudioEqPreset
import com.mediasaver.core.model.DownloadTask
import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.PlaybackState
import com.mediasaver.core.model.SUPPORTED_PLAYBACK_SPEEDS
import com.mediasaver.core.model.StreamInfo
import com.mediasaver.core.model.SubtitleCue
import com.mediasaver.core.model.SubtitleTrack
import com.mediasaver.core.model.companionAudio
import com.mediasaver.core.ui.R as UiR
import com.mediasaver.core.ui.util.extractEmbeddedAudioCoverBytesSync
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single controller managing in-app audio/video playback via Media3 ExoPlayer,
 * supporting offline files, live adaptive online streams (MergingMediaSource),
 * live quality switching, background audio handoff, sleep timer, speed control,
 * position resume, audio focus, and MediaSession integration.
 */
@OptIn(UnstableApi::class)
@Singleton
class InAppPlaybackController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val positionStore: PlaybackPositionStore,
    private val okHttpClient: OkHttpClient
) {
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private val _state = MutableStateFlow(
        PlaybackState(
            playbackSpeed = positionStore.getPlaybackSpeed(),
            eqPreset = positionStore.getEqPreset()
        )
    )
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val _videoAspectRatio = MutableStateFlow(16f / 9f)
    val videoAspectRatio: StateFlow<Float> = _videoAspectRatio.asStateFlow()

    private val _coverArt = MutableStateFlow<Bitmap?>(null)
    val coverArt: StateFlow<Bitmap?> = _coverArt.asStateFlow()

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val audioEffectsController = AudioEffectsController()
    private var exoPlayer: ExoPlayer? = null
    private var activeCompanionAudioUrl: String? = null
    private var activeIsRemote: Boolean = false
    private var hasAppliedInitialResume: Boolean = false
    private var pendingResumePosMs: Long = 0L
    private var surfaceHolder: SurfaceHolder? = null
    private var progressJob: Job? = null
    private var coverArtJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var subtitleFetchJob: Job? = null
    @Volatile
    private var activeSubtitleCues: List<SubtitleCue> = emptyList()
    @Volatile
    private var activeSubtitleRawText: String? = null
    private var lastPersistedAtMs = 0L
    private var hasAudioFocus = false
    private var noisyReceiverRegistered = false

    private val mediaSession: MediaSession by lazy {
        MediaSession(context, "PersonalMediaSaverPlayback").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { resume() }
                override fun onPause() { pause() }
                override fun onStop() { stop() }
                override fun onSeekTo(pos: Long) { seekTo(pos) }
                override fun onSkipToNext() { playNext() }
                override fun onSkipToPrevious() { playPrevious() }
                override fun onFastForward() { seekBy(10_000L) }
                override fun onRewind() { seekBy(-10_000L) }
            }, Handler(Looper.getMainLooper()))
            isActive = true
        }
    }

    val mediaSessionToken: MediaSession.Token
        get() = mediaSession.sessionToken

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> pause()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> pause()
        }
    }

    private val focusRequest: AudioFocusRequest by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setOnAudioFocusChangeListener(audioFocusListener)
            .build()
    }

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                pause()
            }
        }
    }

    fun getMostRecentResumableEntry(): Pair<String, Long>? = positionStore.getMostRecentEntry()

    fun play(
        task: DownloadTask,
        queue: List<DownloadTask> = listOf(task),
        isVideo: Boolean,
        companionAudioUrl: String? = null,
        availableStreams: List<StreamInfo> = emptyList(),
        activeStream: StreamInfo? = null,
        availableSubtitles: List<SubtitleTrack> = emptyList()
    ) {
        val path = task.filePath?.takeIf { it.isNotBlank() }
        if (path == null) {
            _state.update {
                PlaybackState(
                    currentItem = task,
                    queue = queue.ifEmpty { listOf(task) },
                    isVideo = isVideo,
                    playbackSpeed = it.playbackSpeed,
                    errorMessage = context.getString(UiR.string.player_playback_error),
                    availableStreams = availableStreams,
                    activeStream = activeStream,
                    sleepTimerEndEpochMs = it.sleepTimerEndEpochMs,
                    sleepAtEndOfMedia = it.sleepAtEndOfMedia,
                    eqPreset = it.eqPreset
                )
            }
            return
        }

        val current = _state.value
        val existing = exoPlayer
        if (current.currentItem?.id == task.id &&
            current.isVideo == isVideo &&
            activeCompanionAudioUrl == companionAudioUrl &&
            existing != null &&
            current.errorMessage == null
        ) {
            if (!current.isPlaying) resume()
            return
        }

        saveCurrentPositionNow()
        releasePlayer()
        subtitleFetchJob?.cancel()
        subtitleFetchJob = null
        activeSubtitleCues = emptyList()
        activeSubtitleRawText = null

        val isRemoteStream = isHttpsUrl(path)
        val effectiveQueue = if (queue.any { it.id == task.id }) queue else listOf(task) + queue
        val resumePos = if (isRemoteStream) 0L else positionStore.getPositionMs(task.id)
        val speed = positionStore.getPlaybackSpeed()

        activeCompanionAudioUrl = companionAudioUrl
        activeIsRemote = isRemoteStream
        hasAppliedInitialResume = false
        pendingResumePosMs = resumePos.coerceAtLeast(0L)

        _state.value = PlaybackState(
            currentItem = task,
            queue = effectiveQueue,
            isVideo = isVideo,
            isPlaying = false,
            isBuffering = true,
            positionMs = resumePos,
            durationMs = (task.durationSeconds ?: 0) * 1000L,
            playbackSpeed = speed,
            errorMessage = null,
            availableStreams = availableStreams,
            activeStream = activeStream,
            sleepTimerEndEpochMs = current.sleepTimerEndEpochMs,
            sleepAtEndOfMedia = current.sleepAtEndOfMedia,
            availableSubtitles = availableSubtitles,
            eqPreset = current.eqPreset
        )

        if (!isVideo) {
            loadAudioCoverArt(task)
            runCatching {
                ContextCompat.startForegroundService(context, AudioPlaybackService.startIntent(context))
            }
        } else {
            coverArtJob?.cancel()
            _coverArt.value = null
            updateMediaSessionMetadata(task, null)
            runCatching { context.stopService(AudioPlaybackService.stopIntent(context)) }
        }

        try {
            val media3AudioAttrs = Media3AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(if (isVideo) C.AUDIO_CONTENT_TYPE_MOVIE else C.AUDIO_CONTENT_TYPE_MUSIC)
                .build()

            val player = ExoPlayer.Builder(context)
                .setAudioAttributes(media3AudioAttrs, /* handleAudioFocus = */ false)
                .build()

            player.addListener(object : Player.Listener {
                override fun onAudioSessionIdChanged(audioSessionId: Int) {
                    if (exoPlayer !== player) return
                    audioEffectsController.attachAndApply(audioSessionId, _state.value.eqPreset)
                }

                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    if (exoPlayer !== player) return
                    if (videoSize.width > 0 && videoSize.height > 0) {
                        _videoAspectRatio.value =
                            (videoSize.width * videoSize.pixelWidthHeightRatio) / videoSize.height.toFloat()
                    }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (exoPlayer !== player) return
                    when (playbackState) {
                        Player.STATE_BUFFERING -> {
                            _state.update { it.copy(isBuffering = true) }
                            updateMediaSessionState()
                        }

                        Player.STATE_READY -> {
                            val rawDuration = player.duration
                            val duration = if (rawDuration != C.TIME_UNSET && rawDuration > 0L) {
                                rawDuration
                            } else {
                                _state.value.durationMs
                            }
                            var pos = player.currentPosition.coerceAtLeast(0L)
                            if (!hasAppliedInitialResume) {
                                hasAppliedInitialResume = true
                                if (!activeIsRemote && pendingResumePosMs > 0L) {
                                    val clampedResume = if (duration > 0L && pendingResumePosMs >= duration - 2_000L) {
                                        0L
                                    } else {
                                        pendingResumePosMs
                                    }
                                    if (clampedResume > 0L) {
                                        player.seekTo(clampedResume)
                                        pos = clampedResume
                                    }
                                }
                            }
                            _state.update {
                                it.copy(
                                    isBuffering = false,
                                    durationMs = duration,
                                    positionMs = pos,
                                    errorMessage = null
                                )
                            }
                            audioEffectsController.attachAndApply(player.audioSessionId, _state.value.eqPreset)
                            updateMediaSessionMetadata(_state.value.currentItem, _coverArt.value)
                            updateMediaSessionState()
                        }

                        Player.STATE_ENDED -> {
                            val finished = _state.value
                            if (!activeIsRemote) {
                                finished.currentItem?.let { positionStore.clearPosition(it.id) }
                            }
                            stopProgressTicker()

                            if (finished.sleepAtEndOfMedia) {
                                _state.update {
                                    it.copy(
                                        isPlaying = false,
                                        isBuffering = false,
                                        sleepAtEndOfMedia = false,
                                        sleepTimerEndEpochMs = null,
                                        positionMs = it.durationMs.coerceAtLeast(0L)
                                    )
                                }
                                updateMediaSessionState()
                            } else if (!finished.isVideo && finished.hasNext) {
                                playNext()
                            } else {
                                _state.update {
                                    it.copy(
                                        isPlaying = false,
                                        isBuffering = false,
                                        positionMs = it.durationMs.coerceAtLeast(0L)
                                    )
                                }
                                updateMediaSessionState()
                            }
                        }

                        Player.STATE_IDLE -> Unit
                    }
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (exoPlayer !== player) return
                    _state.update {
                        it.copy(
                            isPlaying = isPlaying,
                            isBuffering = if (isPlaying) false else it.isBuffering
                        )
                    }
                    if (isPlaying) {
                        startProgressTicker()
                    } else {
                        stopProgressTicker()
                    }
                    updateMediaSessionState()
                }

                override fun onPlayerError(error: PlaybackException) {
                    if (exoPlayer !== player) return
                    Log.w(TAG, "Playback error: ${error.errorCodeName}", error)
                    stopProgressTicker()
                    _state.update {
                        it.copy(
                            isBuffering = false,
                            isPlaying = false,
                            errorMessage = context.getString(UiR.string.player_playback_error)
                        )
                    }
                    updateMediaSessionState()
                }
            })

            val mediaSource = if (!isRemoteStream) {
                val uri = when {
                    path.startsWith("content://") || path.startsWith("file://") -> Uri.parse(path)
                    else -> {
                        val file = File(path)
                        require(file.exists()) { "Media file does not exist" }
                        Uri.fromFile(file)
                    }
                }
                ProgressiveMediaSource.Factory(DefaultDataSource.Factory(context))
                    .createMediaSource(MediaItem.fromUri(uri))
            } else {
                buildRemoteMediaSource(
                    platform = task.platform,
                    primaryUrl = path,
                    companionAudioUrl = if (isVideo) companionAudioUrl else null
                )
            }

            if (isVideo) {
                surfaceHolder?.let { player.setVideoSurfaceHolder(it) }
            }

            player.playbackParameters = PlaybackParameters(speed.coerceIn(0.5f, 2.5f))
            player.setMediaSource(mediaSource)

            val focusGranted = requestAudioFocus()
            if (focusGranted) {
                registerNoisyReceiver()
            }
            exoPlayer = player
            player.playWhenReady = focusGranted
            player.prepare()
            updateMediaSessionState()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to initialize ExoPlayer", e)
            releasePlayer()
            _state.update {
                it.copy(
                    isBuffering = false,
                    isPlaying = false,
                    errorMessage = context.getString(UiR.string.player_playback_error)
                )
            }
            updateMediaSessionState()
        }
    }

    fun switchQuality(target: StreamInfo) {
        val current = _state.value
        val item = current.currentItem ?: return
        val player = exoPlayer ?: return
        if (!isHttpsUrl(target.url)) return

        val resumePos = currentPlayerPositionMs()
        val wasPlaying = current.isPlaying || player.playWhenReady
        val newIsVideo = !target.isAudioOnly
        val streams = current.availableStreams

        val companionUrl = if (target.isVideoOnly) {
            target.companionAudio(streams)?.takeIf { isHttpsUrl(it.url) }?.url
                ?: bestHttpsAudio(streams)?.url
        } else {
            null
        }
        if (target.isVideoOnly && companionUrl == null) {
            Log.w(TAG, "Cannot switch to adaptive video without companion audio")
            return
        }

        val updatedTask = item.copy(
            filePath = target.url,
            selectedQuality = target.quality,
            selectedFormat = target.format,
            mimeType = target.mimeType,
            thumbnailUrl = target.thumbnailUrl ?: item.thumbnailUrl
        )

        activeCompanionAudioUrl = companionUrl
        activeIsRemote = true
        hasAppliedInitialResume = true
        pendingResumePosMs = 0L

        try {
            val newSource = buildRemoteMediaSource(
                platform = updatedTask.platform,
                primaryUrl = target.url,
                companionAudioUrl = if (newIsVideo) companionUrl else null
            )

            _state.update {
                it.copy(
                    currentItem = updatedTask,
                    isVideo = newIsVideo,
                    isBuffering = true,
                    positionMs = resumePos,
                    activeStream = target,
                    errorMessage = null
                )
            }

            if (!newIsVideo) {
                player.setVideoSurfaceHolder(null)
                loadAudioCoverArt(updatedTask)
                runCatching {
                    ContextCompat.startForegroundService(context, AudioPlaybackService.startIntent(context))
                }
            } else {
                coverArtJob?.cancel()
                _coverArt.value = null
                runCatching { context.stopService(AudioPlaybackService.stopIntent(context)) }
                surfaceHolder?.let { player.setVideoSurfaceHolder(it) }
                updateMediaSessionMetadata(updatedTask, null)
            }

            player.setMediaSource(newSource, resumePos)
            player.prepare()
            player.playWhenReady = wasPlaying && requestAudioFocus()
            updateMediaSessionState()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to switch stream quality", e)
            _state.update {
                it.copy(
                    isBuffering = false,
                    errorMessage = context.getString(UiR.string.player_playback_error)
                )
            }
            updateMediaSessionState()
        }
    }

    fun switchToBackgroundAudio() {
        val current = _state.value
        val item = current.currentItem ?: return
        if (!current.isVideo) return

        if (current.isRemoteStream) {
            val audioStream = bestHttpsAudio(current.availableStreams)
            if (audioStream != null && exoPlayer != null) {
                switchQuality(audioStream)
                return
            }
        }

        exoPlayer?.setVideoSurfaceHolder(null)
        _state.update { it.copy(isVideo = false) }
        loadAudioCoverArt(item)
        runCatching {
            ContextCompat.startForegroundService(context, AudioPlaybackService.startIntent(context))
        }
        updateMediaSessionState()
    }

    fun selectSubtitleTrack(track: SubtitleTrack?) {
        subtitleFetchJob?.cancel()
        subtitleFetchJob = null
        activeSubtitleCues = emptyList()
        activeSubtitleRawText = null
        if (track == null || (!isHttpsUrl(track.url) && !track.url.startsWith("content://"))) {
            _state.update { it.copy(activeSubtitleTrack = null, activeSubtitleText = null) }
            return
        }
        _state.update { it.copy(activeSubtitleTrack = track, activeSubtitleText = null) }
        subtitleFetchJob = scope.launch {
            val fetchResult: Result<Pair<String, List<SubtitleCue>>> = withContext(Dispatchers.IO) {
                runCatching {
                    val rawText = if (track.url.startsWith("content://")) {
                        readBoundedTextFromUri(track.url)
                    } else {
                        val request = Request.Builder()
                            .url(track.url)
                            .header("Accept", "text/vtt, text/plain, */*")
                            .build()
                        okHttpClient.newCall(request).execute().use { response ->
                            if (!response.isSuccessful) {
                                throw IOException("HTTP ${response.code}")
                            }
                            val body = response.body ?: throw IOException("Empty subtitle body")
                            if (body.source().request(MAX_SUBTITLE_BYTES + 1L)) {
                                throw IOException("Subtitle too large")
                            }
                            body.string()
                        }
                    }
                    rawText to WebVttSrtParser.parse(rawText)
                }
            }
            fetchResult.exceptionOrNull()?.let { error ->
                if (error is CancellationException) throw error
            }
            if (_state.value.activeSubtitleTrack?.url == track.url) {
                fetchResult
                    .onSuccess { (rawText, cues) ->
                        activeSubtitleRawText = rawText
                        activeSubtitleCues = cues
                        updateActiveSubtitleForPosition(currentPlayerPositionMs())
                    }
                    .onFailure {
                        activeSubtitleRawText = null
                        activeSubtitleCues = emptyList()
                        _state.update { it.copy(activeSubtitleTrack = null, activeSubtitleText = null) }
                    }
            }
        }
    }

    fun loadLocalSubtitle(
        uriString: String,
        displayName: String? = null,
        onResult: (Boolean) -> Unit = {}
    ) {
        if (!uriString.startsWith("content://") && !uriString.startsWith("file://")) {
            onResult(false)
            return
        }
        subtitleFetchJob?.cancel()
        subtitleFetchJob = null
        subtitleFetchJob = scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val rawText = readBoundedTextFromUri(uriString)
                    val cues = WebVttSrtParser.parse(rawText)
                    check(cues.isNotEmpty()) { "No valid subtitle cues found." }
                    rawText to cues
                }
            }
            result.exceptionOrNull()?.let { if (it is CancellationException) throw it }
            result
                .onSuccess { (rawText, cues) ->
                    val ext = displayName?.substringAfterLast('.', "")?.lowercase()
                        ?.takeIf { it == "srt" || it == "vtt" } ?: "vtt"
                    val label = displayName?.substringBeforeLast('.')?.trim()
                        ?.takeIf { it.isNotEmpty() } ?: "Local Subtitles"
                    val localTrack = SubtitleTrack(
                        languageCode = "local",
                        languageName = label,
                        url = uriString,
                        format = ext,
                        isAutoGenerated = false
                    )
                    activeSubtitleRawText = rawText
                    activeSubtitleCues = cues
                    _state.update { current ->
                        val updatedTracks = (current.availableSubtitles.filterNot { it.url == uriString }) + localTrack
                        current.copy(
                            availableSubtitles = updatedTracks,
                            activeSubtitleTrack = localTrack
                        )
                    }
                    updateActiveSubtitleForPosition(currentPlayerPositionMs())
                    onResult(true)
                }
                .onFailure {
                    onResult(false)
                }
        }
    }

    fun exportActiveSubtitleToUri(uriString: String, onResult: (Boolean) -> Unit = {}) {
        val raw = activeSubtitleRawText?.takeIf { it.isNotBlank() }
        if (raw == null || !uriString.startsWith("content://")) {
            onResult(false)
            return
        }
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val out = context.contentResolver.openOutputStream(Uri.parse(uriString))
                        ?: return@runCatching false
                    out.use { dst ->
                        dst.write(raw.toByteArray(Charsets.UTF_8))
                    }
                    true
                }.getOrDefault(false)
            }
            onResult(ok)
        }
    }

    private fun readBoundedTextFromUri(uriString: String): String {
        val uri = Uri.parse(uriString)
        val input = if (uriString.startsWith("file://")) {
            File(requireNotNull(uri.path) { "Invalid file URI" }).inputStream()
        } else {
            context.contentResolver.openInputStream(uri)
                ?: throw IOException("Could not open subtitle file.")
        }
        return input.use { stream ->
            val maxAllowed = MAX_SUBTITLE_BYTES.toInt()
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(8 * 1024)
            var total = 0
            while (true) {
                val read = stream.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxAllowed) throw IOException("Subtitle file exceeds 2 MB limit.")
                out.write(buf, 0, read)
            }
            String(out.toByteArray(), Charsets.UTF_8)
        }
    }

    private fun updateActiveSubtitleForPosition(positionMs: Long) {
        val nextText = if (activeSubtitleCues.isEmpty()) {
            null
        } else {
            WebVttSrtParser.findActiveCue(activeSubtitleCues, positionMs)?.text
        }
        if (_state.value.activeSubtitleText != nextText) {
            _state.update { it.copy(activeSubtitleText = nextText) }
        }
    }

    fun setSleepTimerMinutes(minutes: Int) {
        if (minutes <= 0) {
            cancelSleepTimer()
            return
        }
        sleepTimerJob?.cancel()
        val durationMs = minutes * 60_000L
        val endEpochMs = System.currentTimeMillis() + durationMs
        _state.update {
            it.copy(sleepTimerEndEpochMs = endEpochMs, sleepAtEndOfMedia = false)
        }
        sleepTimerJob = scope.launch {
            delay(durationMs)
            pause()
            _state.update { it.copy(sleepTimerEndEpochMs = null, sleepAtEndOfMedia = false) }
            sleepTimerJob = null
        }
    }

    fun setSleepAtEndOfMedia() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _state.update {
            it.copy(sleepTimerEndEpochMs = null, sleepAtEndOfMedia = true)
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _state.update {
            it.copy(sleepTimerEndEpochMs = null, sleepAtEndOfMedia = false)
        }
    }

    fun togglePlayPause() {
        if (_state.value.isPlaying) pause() else resume()
    }

    fun pause() {
        exoPlayer?.playWhenReady = false
        stopProgressTicker()
        saveCurrentPositionNow()
        _state.update { it.copy(isPlaying = false) }
        updateMediaSessionState()
    }

    fun resume() {
        val current = _state.value
        val item = current.currentItem ?: return
        val player = exoPlayer
        if (player != null && player.playbackState != Player.STATE_IDLE && current.errorMessage == null) {
            if (!requestAudioFocus()) {
                _state.update { it.copy(isPlaying = false) }
                updateMediaSessionState()
                return
            }
            registerNoisyReceiver()
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0L)
            }
            player.playWhenReady = true
            updateMediaSessionState()
        } else {
            play(
                task = item,
                queue = current.queue,
                isVideo = current.isVideo,
                companionAudioUrl = activeCompanionAudioUrl,
                availableStreams = current.availableStreams,
                activeStream = current.activeStream,
                availableSubtitles = current.availableSubtitles
            )
        }
    }

    fun seekTo(positionMs: Long) {
        val player = exoPlayer ?: return
        if (player.playbackState == Player.STATE_IDLE) return
        val duration = _state.value.durationMs.coerceAtLeast(0L)
        val clamped = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        player.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
        updateActiveSubtitleForPosition(clamped)
        if (!activeIsRemote) {
            _state.value.currentItem?.let { positionStore.savePositionMs(it.id, clamped, duration) }
        }
        updateMediaSessionState()
    }

    fun seekBy(deltaMs: Long) {
        seekTo(currentPlayerPositionMs() + deltaMs)
    }

    fun setSpeed(speed: Float) {
        val normalized = SUPPORTED_PLAYBACK_SPEEDS.minByOrNull { kotlin.math.abs(it - speed) } ?: 1.0f
        positionStore.savePlaybackSpeed(normalized)
        _state.update { it.copy(playbackSpeed = normalized) }
        exoPlayer?.playbackParameters = PlaybackParameters(normalized)
        updateMediaSessionState()
    }

    fun setEqPreset(preset: AudioEqPreset) {
        positionStore.saveEqPreset(preset)
        _state.update { it.copy(eqPreset = preset) }
        val sessionId = exoPlayer?.audioSessionId ?: C.AUDIO_SESSION_ID_UNSET
        audioEffectsController.attachAndApply(sessionId, preset)
    }

    fun cycleAbLoop() {
        val current = _state.value
        val pos = currentPlayerPositionMs()
        val (nextA, nextB) = nextAbLoopState(
            loopStartMs = current.loopStartMs,
            loopEndMs = current.loopEndMs,
            positionMs = pos,
            durationMs = current.durationMs
        )
        _state.update { it.copy(loopStartMs = nextA, loopEndMs = nextB) }
    }

    fun clearAbLoop() {
        _state.update { it.copy(loopStartMs = null, loopEndMs = null) }
    }

    fun playFromQueue(downloadId: String) {
        val current = _state.value
        if (current.currentItem?.id == downloadId) return
        val target = current.queue.firstOrNull { it.id == downloadId } ?: return
        play(target, current.queue, current.isVideo)
    }

    fun playNext() {
        val current = _state.value
        val activeId = current.currentItem?.id ?: return
        val idx = current.queue.indexOfFirst { it.id == activeId }
        if (idx in 0 until current.queue.lastIndex) {
            play(current.queue[idx + 1], current.queue, current.isVideo)
        }
    }

    fun playPrevious() {
        val current = _state.value
        if (currentPlayerPositionMs() > 5_000L) {
            seekTo(0L)
            return
        }
        val activeId = current.currentItem?.id ?: return
        val idx = current.queue.indexOfFirst { it.id == activeId }
        if (idx > 0) {
            play(current.queue[idx - 1], current.queue, current.isVideo)
        } else {
            seekTo(0L)
        }
    }

    fun attachVideoSurface(holder: SurfaceHolder?) {
        surfaceHolder = holder
        val player = exoPlayer ?: return
        if (_state.value.isVideo) {
            player.setVideoSurfaceHolder(holder)
        }
    }

    fun stop() {
        saveCurrentPositionNow()
        cancelSleepTimer()
        subtitleFetchJob?.cancel()
        subtitleFetchJob = null
        activeSubtitleCues = emptyList()
        activeSubtitleRawText = null
        coverArtJob?.cancel()
        _coverArt.value = null
        releasePlayer()
        abandonAudioFocus()
        unregisterNoisyReceiver()
        activeCompanionAudioUrl = null
        activeIsRemote = false
        hasAppliedInitialResume = false
        pendingResumePosMs = 0L
        _state.value = PlaybackState(
            playbackSpeed = positionStore.getPlaybackSpeed(),
            eqPreset = positionStore.getEqPreset()
        )
        mediaSession.setMetadata(null)
        updateMediaSessionState()
        runCatching { context.stopService(AudioPlaybackService.stopIntent(context)) }
    }

    private fun buildRemoteMediaSource(
        platform: PlatformId,
        primaryUrl: String,
        companionAudioUrl: String?
    ): MediaSource {
        val okHttpFactory = OkHttpDataSource.Factory(okHttpClient)
            .setDefaultRequestProperties(buildOnlineStreamHeaders(platform))
        val remoteFactory = DataSource.Factory {
            ChunkedRangeDataSource(okHttpFactory.createDataSource())
        }
        val primarySource = ProgressiveMediaSource.Factory(remoteFactory)
            .createMediaSource(MediaItem.fromUri(Uri.parse(primaryUrl)))
        return if (companionAudioUrl != null && isHttpsUrl(companionAudioUrl)) {
            val audioSource = ProgressiveMediaSource.Factory(remoteFactory)
                .createMediaSource(MediaItem.fromUri(Uri.parse(companionAudioUrl)))
            MergingMediaSource(/* adjustPeriodTimeOffsets = */ true, primarySource, audioSource)
        } else {
            primarySource
        }
    }

    private fun bestHttpsAudio(streams: List<StreamInfo>): StreamInfo? =
        streams.filter { isHttpsUrl(it.url) && it.isAudioOnly }
            .maxWithOrNull(
                compareBy<StreamInfo>(
                    { it.format.equals("m4a", ignoreCase = true) || it.mimeType?.contains("mp4", ignoreCase = true) == true },
                    { it.bitrate ?: 0 }
                )
            )

    private fun currentPlayerPositionMs(): Long {
        val player = exoPlayer
        return if (player != null && player.playbackState != Player.STATE_IDLE) {
            player.currentPosition.coerceAtLeast(0L)
        } else {
            _state.value.positionMs
        }
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val player = exoPlayer
                if (player != null && player.playbackState != Player.STATE_IDLE) {
                    val rawPos = player.currentPosition.coerceAtLeast(0L)
                    val dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0L }
                    val snapshot = _state.value
                    val loopA = snapshot.loopStartMs
                    val loopB = snapshot.loopEndMs
                    val pos = if (loopA != null && loopB != null && loopB > loopA && rawPos >= loopB) {
                        player.seekTo(loopA)
                        loopA
                    } else {
                        rawPos
                    }
                    _state.update {
                        it.copy(
                            positionMs = pos,
                            durationMs = dur ?: it.durationMs,
                            isPlaying = player.isPlaying
                        )
                    }
                    updateActiveSubtitleForPosition(pos)
                    val now = System.currentTimeMillis()
                    if (!activeIsRemote && now - lastPersistedAtMs >= POSITION_SAVE_INTERVAL_MS) {
                        lastPersistedAtMs = now
                        _state.value.currentItem?.let { item ->
                            positionStore.savePositionMs(item.id, pos, _state.value.durationMs)
                        }
                    }
                }
                delay(if (_state.value.hasActiveLoop) LOOP_TICK_INTERVAL_MS else NORMAL_TICK_INTERVAL_MS)
            }
        }
    }

    private fun stopProgressTicker() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun saveCurrentPositionNow() {
        val current = _state.value
        val item = current.currentItem ?: return
        val player = exoPlayer ?: return
        if (activeIsRemote || player.playbackState == Player.STATE_IDLE) return
        val pos = currentPlayerPositionMs()
        positionStore.savePositionMs(item.id, pos, current.durationMs)
    }

    private fun releasePlayer() {
        stopProgressTicker()
        audioEffectsController.release()
        val player = exoPlayer
        exoPlayer = null
        if (player != null) {
            runCatching { player.setVideoSurfaceHolder(null) }
            runCatching { player.stop() }
            runCatching { player.release() }
        }
    }

    private fun requestAudioFocus(): Boolean {
        if (hasAudioFocus) return true
        val res = audioManager.requestAudioFocus(focusRequest)
        hasAudioFocus = (res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        return hasAudioFocus
    }

    private fun abandonAudioFocus() {
        if (!hasAudioFocus) return
        runCatching { audioManager.abandonAudioFocusRequest(focusRequest) }
        hasAudioFocus = false
    }

    private fun registerNoisyReceiver() {
        if (noisyReceiverRegistered) return
        runCatching {
            ContextCompat.registerReceiver(
                context,
                noisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            noisyReceiverRegistered = true
        }
    }

    private fun unregisterNoisyReceiver() {
        if (!noisyReceiverRegistered) return
        runCatching { context.unregisterReceiver(noisyReceiver) }
        noisyReceiverRegistered = false
    }

    private fun updateMediaSessionState() {
        val s = _state.value
        val stateCode = when {
            !s.hasActiveItem -> AndroidPlaybackState.STATE_STOPPED
            s.isBuffering -> AndroidPlaybackState.STATE_BUFFERING
            s.isPlaying -> AndroidPlaybackState.STATE_PLAYING
            else -> AndroidPlaybackState.STATE_PAUSED
        }
        val actions = AndroidPlaybackState.ACTION_PLAY or
            AndroidPlaybackState.ACTION_PAUSE or
            AndroidPlaybackState.ACTION_PLAY_PAUSE or
            AndroidPlaybackState.ACTION_SEEK_TO or
            AndroidPlaybackState.ACTION_FAST_FORWARD or
            AndroidPlaybackState.ACTION_REWIND or
            AndroidPlaybackState.ACTION_SKIP_TO_NEXT or
            AndroidPlaybackState.ACTION_SKIP_TO_PREVIOUS or
            AndroidPlaybackState.ACTION_STOP

        mediaSession.setPlaybackState(
            AndroidPlaybackState.Builder()
                .setActions(actions)
                .setState(stateCode, s.positionMs, if (s.isPlaying) s.playbackSpeed else 0f)
                .build()
        )
    }

    private fun loadAudioCoverArt(task: DownloadTask) {
        coverArtJob?.cancel()
        _coverArt.value = null
        updateMediaSessionMetadata(task, null)
        coverArtJob = scope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                val isRemote = isHttpsUrl(task.filePath.orEmpty())
                val embedded = if (isRemote) null else extractEmbeddedAudioCoverBytesSync(context, task.filePath)
                embedded?.let(::decodeBoundedBitmap) ?: task.thumbnailUrl
                    ?.takeIf { it.isNotBlank() }
                    ?.let { url ->
                        runCatching {
                            val result = context.imageLoader.execute(
                                ImageRequest.Builder(context)
                                    .data(url)
                                    .size(MAX_COVER_ART_PX)
                                    .allowHardware(false)
                                    .build()
                            )
                            (result.drawable as? BitmapDrawable)?.bitmap
                        }.getOrNull()
                    }
            }
            if (_state.value.currentItem?.id == task.id) {
                _coverArt.value = bitmap
                updateMediaSessionMetadata(task, bitmap)
            }
        }
    }

    private fun decodeBoundedBitmap(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > MAX_COVER_ART_PX ||
            bounds.outHeight / sampleSize > MAX_COVER_ART_PX
        ) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun updateMediaSessionMetadata(task: DownloadTask?, bitmap: Bitmap?) {
        if (task == null) {
            mediaSession.setMetadata(null)
            return
        }
        val duration = _state.value.durationMs.takeIf { it > 0L }
            ?: ((task.durationSeconds ?: 0) * 1000L)
        val builder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, task.title.orEmpty())
            .putString(MediaMetadata.METADATA_KEY_ARTIST, task.artist.orEmpty())
            .putString(MediaMetadata.METADATA_KEY_ALBUM, task.album.orEmpty())
            .putLong(MediaMetadata.METADATA_KEY_DURATION, duration)
        if (bitmap != null) {
            builder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, bitmap)
        }
        mediaSession.setMetadata(builder.build())
    }

    companion object {
        private const val TAG = "InAppPlayback"
        private const val POSITION_SAVE_INTERVAL_MS = 5_000L
        private const val NORMAL_TICK_INTERVAL_MS = 500L
        private const val LOOP_TICK_INTERVAL_MS = 250L
        private const val MIN_LOOP_SPAN_MS = 500L
        private const val MAX_COVER_ART_PX = 512
        private const val MAX_SUBTITLE_BYTES = 2L * 1024L * 1024L

        internal fun nextAbLoopState(
            loopStartMs: Long?,
            loopEndMs: Long?,
            positionMs: Long,
            durationMs: Long
        ): Pair<Long?, Long?> {
            val safePos = positionMs.coerceAtLeast(0L).let { pos ->
                if (durationMs > 0L) pos.coerceAtMost(durationMs) else pos
            }
            return when {
                loopStartMs == null -> safePos to null
                loopEndMs == null -> {
                    val delta = kotlin.math.abs(safePos - loopStartMs)
                    if (delta < MIN_LOOP_SPAN_MS) {
                        val fallbackEnd = if (durationMs > 0L) {
                            (loopStartMs + 1_000L).coerceAtMost(durationMs)
                        } else {
                            loopStartMs + 1_000L
                        }
                        if (fallbackEnd > loopStartMs) loopStartMs to fallbackEnd else null to null
                    } else if (safePos < loopStartMs) {
                        safePos to loopStartMs
                    } else {
                        loopStartMs to safePos
                    }
                }
                else -> null to null
            }
        }

        internal fun isHttpsUrl(url: String): Boolean = url.startsWith("https://", ignoreCase = true)

        internal fun buildOnlineStreamHeaders(platform: PlatformId): Map<String, String> {
            val origin = when (platform) {
                PlatformId.YOUTUBE -> "https://www.youtube.com"
                PlatformId.TIKTOK -> "https://www.tiktok.com"
                PlatformId.INSTAGRAM -> "https://www.instagram.com"
                PlatformId.FACEBOOK -> "https://www.facebook.com"
                PlatformId.TWITTER -> "https://x.com"
                PlatformId.PINTEREST -> "https://www.pinterest.com"
                PlatformId.REDDIT -> "https://www.reddit.com"
                PlatformId.SOUNDCLOUD -> "https://soundcloud.com"
                else -> null
            }
            return buildMap {
                put(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
                )
                put("Accept", "*/*")
                if (origin != null) {
                    put("Origin", origin)
                    put("Referer", "$origin/")
                }
            }
        }
    }
}

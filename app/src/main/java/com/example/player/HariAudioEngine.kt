package com.example.player

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.data.music.JioSaavnApiClient
import com.example.data.music.PlaybackType
import com.example.data.music.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

private const val PLAYER_TAG = "HariAudioEngine"

enum class RepeatMode { OFF, ALL, ONE }

enum class SleepTimerAction(val label: String) {
    PAUSE("Pause playback"),
    FADE_OUT("Fade out smoothly"),
    STOP_AFTER_TRACK("Stop after current track")
}

data class PlaybackPositionState(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L
)

data class PlaybackUiState(
    val currentTrack: Track? = null,
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val activeQuality: String = "320kbps",
    val preferredQuality: String = "320kbps",
    val volume: Float = 1.0f,
    val isMuted: Boolean = false,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val autoplayEnabled: Boolean = true,
    val crossfadeSeconds: Int = 0,
    val playbackSpeed: Float = 1.0f,
    val sleepTimerRemainingSec: Int = 0,
    val sleepTimerAction: SleepTimerAction = SleepTimerAction.PAUSE,
    val stopAfterCurrentTrack: Boolean = false,
    val equalizerState: EqualizerState = EqualizerState(),
    val recommendationSource: String = "",
    val preloadedUpcomingCount: Int = 0,
    val errorMessage: String? = null
)

class HariAudioEngine(
    private val context: Context,
    private val musicApi: JioSaavnApiClient,
    private val onTrackPlayed: (Track, Int) -> Unit,
    private val resolveProviderTrack: (suspend (Track) -> Track?)? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var playerInstance: ExoPlayer? = null
    private val eqManager = HariEqualizerManager()

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private val _playbackPosition = MutableStateFlow(PlaybackPositionState())
    val playbackPosition: StateFlow<PlaybackPositionState> = _playbackPosition.asStateFlow()

    private var positionJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var preloadJob: Job? = null
    private var loadTrackJob: Job? = null
    private var mediaController: MediaController? = null

    private var transitioningFromTrackId: String? = null
    private var recoveryAttemptsForTrack: Int = 0
    private var trackPlayStartMs: Long = 0L
    private var loggedCurrentTrackHistory: Boolean = false
    private var lastBaseVolume: Float = 1.0f

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                attachEqualizerIfReady()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    _state.update { it.copy(isBuffering = true) }
                }
                Player.STATE_READY -> {
                    val p = playerInstance
                    val dur = (p?.duration ?: 0L).coerceAtLeast(0L)
                    val effectiveDur = if (dur > 0L) dur else (_state.value.currentTrack?.durationSec?.times(1000L) ?: 0L)
                    _playbackPosition.value = PlaybackPositionState(
                        positionMs = (p?.currentPosition ?: 0L).coerceAtLeast(0L),
                        durationMs = effectiveDur
                    )
                    _state.update {
                        it.copy(
                            isBuffering = false,
                            durationMs = effectiveDur,
                            errorMessage = null
                        )
                    }
                    recoveryAttemptsForTrack = 0
                    attachEqualizerIfReady()
                }
                Player.STATE_ENDED -> {
                    // Secondary fallback end-of-track trigger
                    handleTrackEndTransition("STATE_ENDED")
                }
                Player.STATE_IDLE -> {
                    _state.update { it.copy(isBuffering = false) }
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.e(PLAYER_TAG, "Playback error: ${error.errorCodeName} - ${error.message}", error)
            val current = _state.value.currentTrack
            val pos = (playerInstance?.currentPosition ?: 0L).coerceAtLeast(0L)
            if (current != null && !current.isLocal && recoveryAttemptsForTrack < 2) {
                recoveryAttemptsForTrack++
                scope.launch { resurrectAndResume(pos) }
            } else {
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        errorMessage = "Playback error (${error.errorCodeName}). Tap Play to retry or skip."
                    )
                }
            }
        }
    }

    init {
        scope.launch {
            // Allow MainActivity's initial SurfaceSyncGroup frame to commit before disk cache & ExoPlayer setup
            delay(250L)
            HariPlayerHolder.warmCacheOnIo(context)
            ensurePlayer()
            bindMediaSessionService()
            startPositionMonitor()
        }
    }

    private fun ensurePlayer(): ExoPlayer {
        return playerInstance ?: HariPlayerHolder.getOrCreatePlayer(context).also { created ->
            playerInstance = created
            created.addListener(playerListener)
            created.volume = if (_state.value.isMuted) 0f else lastBaseVolume
            created.playbackParameters = PlaybackParameters(_state.value.playbackSpeed)
        }
    }

    private fun bindMediaSessionService() {
        try {
            val sessionToken = SessionToken(
                context.applicationContext,
                ComponentName(context.applicationContext, HariMediaPlaybackService::class.java)
            )
            val future = MediaController.Builder(context.applicationContext, sessionToken).buildAsync()
            future.addListener({
                try {
                    mediaController = future.get()
                } catch (e: Exception) {
                    Log.w(PLAYER_TAG, "MediaController connection deferred: ${e.message}")
                }
            }, ContextCompat.getMainExecutor(context.applicationContext))
        } catch (e: Exception) {
            Log.w(PLAYER_TAG, "MediaSessionService binding skipped: ${e.message}")
        }
    }

    private fun ensureServiceStarted() {
        try {
            val intent = Intent(context.applicationContext, HariMediaPlaybackService::class.java)
            context.applicationContext.startService(intent)
        } catch (_: Exception) {
            // MediaSessionService auto-promotes when media playback is active
        }
    }

    @OptIn(UnstableApi::class)
    private fun attachEqualizerIfReady() {
        val sessionId = playerInstance?.audioSessionId ?: 0
        if (sessionId != 0) {
            val eqState = eqManager.attachToAudioSession(sessionId)
            _state.update { it.copy(equalizerState = eqState) }
        }
    }

    private fun startPositionMonitor() {
        if (positionJob?.isActive == true) return
        positionJob = scope.launch {
            while (isActive) {
                val p = playerInstance
                val current = _state.value.currentTrack
                if (p != null && current != null && (p.isPlaying || p.playbackState == Player.STATE_READY)) {
                    val pos = p.currentPosition.coerceAtLeast(0L)
                    val dur = p.duration.takeIf { it > 0L }
                        ?: (current.durationSec * 1000L)

                    // Update dedicated high-frequency flow ONLY so root app UI does not recompose 7x/sec
                    val prev = _playbackPosition.value
                    if (prev.positionMs != pos || prev.durationMs != dur) {
                        _playbackPosition.value = PlaybackPositionState(pos, dur)
                    }

                    // Log listening history once track has been actively played for >= 12s
                    if (!loggedCurrentTrackHistory && p.isPlaying && pos >= 12_000L) {
                        loggedCurrentTrackHistory = true
                        onTrackPlayed(current, (pos / 1000L).toInt().coerceAtLeast(15))
                    }

                    // Primary near-end automatic transition trigger & smooth crossfade volume ramp
                    if (p.isPlaying && dur > 3_000L) {
                        val remainingMs = dur - pos
                        val cfMs = _state.value.crossfadeSeconds * 1000L
                        if (cfMs > 0L && remainingMs in 500L..cfMs) {
                            val factor = (remainingMs.toFloat() / cfMs.toFloat()).coerceIn(0.15f, 1.0f)
                            if (!_state.value.isMuted) {
                                p.volume = lastBaseVolume * factor
                            }
                        }
                        if (remainingMs <= 650L) {
                            handleTrackEndTransition("NEAR_END")
                        }
                    }
                }
                delay(if (p?.isPlaying == true) 160L else 400L)
            }
        }
    }

    private fun handleTrackEndTransition(trigger: String) {
        val st = _state.value
        val current = st.currentTrack ?: return
        if (transitioningFromTrackId == current.id) return
        transitioningFromTrackId = current.id

        if (!loggedCurrentTrackHistory) {
            loggedCurrentTrackHistory = true
            val playedSec = ((playerInstance?.currentPosition ?: 0L) / 1000L).toInt().coerceAtLeast(1)
            onTrackPlayed(current, playedSec)
        }

        if (st.stopAfterCurrentTrack) {
            _state.update { it.copy(stopAfterCurrentTrack = false, sleepTimerRemainingSec = 0) }
            playerInstance?.pause()
            playerInstance?.seekTo(0L)
            transitioningFromTrackId = null
            return
        }

        if (st.repeatMode == RepeatMode.ONE) {
            scope.launch {
                val p = ensurePlayer()
                p.volume = if (_state.value.isMuted) 0f else lastBaseVolume
                p.seekTo(0L)
                p.play()
                delay(800L)
                transitioningFromTrackId = null
            }
            return
        }

        Log.d(PLAYER_TAG, "Track end transition ($trigger) from ${current.title}")
        skipToNext(autoTriggered = true)
    }

    fun playTrack(track: Track, newQueue: List<Track>? = null) {
        val updatedQueue = if (!newQueue.isNullOrEmpty()) {
            if (newQueue.any { it.id == track.id }) newQueue else listOf(track) + newQueue
        } else if (_state.value.queue.any { it.id == track.id }) {
            _state.value.queue
        } else {
            listOf(track) + _state.value.queue
        }
        val idx = updatedQueue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        _state.update {
            it.copy(
                queue = updatedQueue,
                currentIndex = idx,
                errorMessage = null
            )
        }
        loadAndPlayTrack(track, startPositionMs = 0L)
        scheduleUpcomingPreload(updatedQueue, idx)
    }

    private fun loadAndPlayTrack(track: Track, startPositionMs: Long) {
        loadTrackJob?.cancel()
        loadTrackJob = scope.launch {
            transitioningFromTrackId = null
            loggedCurrentTrackHistory = false
            trackPlayStartMs = System.currentTimeMillis()
            val estimatedDur = track.durationSec * 1000L
            _playbackPosition.value = PlaybackPositionState(
                positionMs = startPositionMs,
                durationMs = estimatedDur
            )

            // Guard non-direct playback types: NEVER pretend Spotify/YouTube/unavailable tracks play in ExoPlayer
            if (!track.isLocal && track.playbackType != PlaybackType.DIRECT_STREAM) {
                playerInstance?.pause()
                playerInstance?.stop()
                _state.update {
                    it.copy(
                        currentTrack = track,
                        isBuffering = false,
                        isPlaying = false,
                        positionMs = 0L,
                        durationMs = estimatedDur,
                        activeQuality = track.playbackType.badgeLabel,
                        errorMessage = null
                    )
                }
                return@launch
            }

            _state.update {
                it.copy(
                    currentTrack = track,
                    isBuffering = true,
                    positionMs = startPositionMs,
                    durationMs = estimatedDur,
                    errorMessage = null
                )
            }

            if (playerInstance == null) {
                HariPlayerHolder.warmCacheOnIo(context)
            }

            val needsFullDetails = !track.isLocal && (
                track.streamOptions.isEmpty() ||
                    (track.sourceProvider.equals("JioSaavn", ignoreCase = true) &&
                        (track.durationSec <= 0 || track.artist.equals("Unknown Artist", ignoreCase = true)))
                )
            val resolvedTrack = if (needsFullDetails) {
                val customResolved = resolveProviderTrack?.invoke(track)
                val fetched = customResolved ?: if (track.sourceProvider.equals("JioSaavn", ignoreCase = true)) {
                    musicApi.fetchSongDetails(track.id).getOrNull()
                } else {
                    null
                }
                if (fetched != null) {
                    fetched.copy(
                        streamOptions = fetched.streamOptions.ifEmpty { track.streamOptions },
                        artworkUrl = fetched.artworkUrl.ifBlank { track.artworkUrl },
                        artist = fetched.artist.takeIf { it.isNotBlank() && !it.equals("Unknown Artist", true) } ?: track.artist,
                        album = fetched.album.ifBlank { track.album },
                        durationSec = if (fetched.durationSec > 0) fetched.durationSec else track.durationSec
                    )
                } else {
                    track
                }
            } else {
                track
            }

            if (!resolvedTrack.isLocal && resolvedTrack.playbackType != PlaybackType.DIRECT_STREAM) {
                playerInstance?.pause()
                _state.update {
                    it.copy(
                        currentTrack = resolvedTrack,
                        isBuffering = false,
                        isPlaying = false,
                        activeQuality = resolvedTrack.playbackType.badgeLabel,
                        errorMessage = null
                    )
                }
                return@launch
            }

            val streamOption = musicApi.getBestStreamUrl(resolvedTrack, _state.value.preferredQuality)
            if (streamOption == null || streamOption.url.isBlank()) {
                _state.update {
                    it.copy(
                        isBuffering = false,
                        isPlaying = false,
                        errorMessage = resolvedTrack.playbackNote.ifBlank {
                            "No playable audio stream returned by ${resolvedTrack.sourceProvider} for \"${resolvedTrack.title}\"."
                        }
                    )
                }
                return@launch
            }

            // Update track inside queue with freshly resolved metadata/streams
            _state.update { st ->
                val updatedQueue = st.queue.map { if (it.id == resolvedTrack.id) resolvedTrack else it }
                st.copy(
                    currentTrack = resolvedTrack,
                    queue = updatedQueue,
                    activeQuality = streamOption.quality
                )
            }

            val p = ensurePlayer()
            startPositionMonitor()
            ensureServiceStarted()
            val metadata = MediaMetadata.Builder()
                .setTitle(resolvedTrack.title)
                .setArtist(resolvedTrack.artist)
                .setAlbumTitle(resolvedTrack.album)
                .apply {
                    if (resolvedTrack.artworkUrl.startsWith("http")) {
                        setArtworkUri(Uri.parse(resolvedTrack.artworkUrl))
                    }
                }
                .build()

            val mediaItem = MediaItem.Builder()
                .setMediaId(resolvedTrack.id)
                .setUri(streamOption.url)
                .setMediaMetadata(metadata)
                .build()

            p.volume = if (_state.value.isMuted) 0f else lastBaseVolume
            p.playbackParameters = PlaybackParameters(_state.value.playbackSpeed)
            p.setMediaItem(mediaItem)
            p.prepare()
            if (startPositionMs > 0L) {
                p.seekTo(startPositionMs)
            }
            p.play()
        }
    }

    /**
     * Equivalent to MyTunes resurrectAndResume(targetPosition):
     * Refreshes an expired CDN stream URL, re-arms the persistent ExoPlayer,
     * restores playback position, and resumes cleanly.
     */
    suspend fun resurrectAndResume(targetPositionMs: Long) {
        val current = _state.value.currentTrack ?: return
        Log.w(PLAYER_TAG, "Resurrecting stream for ${current.title} at ${targetPositionMs}ms")
        _state.update { it.copy(isBuffering = true, errorMessage = "Refreshing audio stream...") }
        val refreshed = musicApi.refreshTrackStream(current.id).getOrNull() ?: current
        loadAndPlayTrack(refreshed, startPositionMs = targetPositionMs)
    }

    fun togglePlayPause() {
        val current = _state.value.currentTrack ?: return
        if (!current.isLocal && current.playbackType != PlaybackType.DIRECT_STREAM) {
            return
        }
        val p = playerInstance
        if (p == null) {
            loadAndPlayTrack(current, startPositionMs = _playbackPosition.value.positionMs)
            return
        }
        if (p.isPlaying) {
            p.pause()
        } else {
            if (p.playbackState == Player.STATE_IDLE || p.playbackState == Player.STATE_ENDED) {
                loadAndPlayTrack(current, startPositionMs = if (p.playbackState == Player.STATE_ENDED) 0L else _playbackPosition.value.positionMs)
            } else {
                p.play()
            }
        }
    }

    fun pause() {
        if (playerInstance?.isPlaying == true) playerInstance?.pause()
    }

    fun seekTo(positionMs: Long) {
        val dur = _playbackPosition.value.durationMs.takeIf { it > 0L }
            ?: _state.value.durationMs.coerceAtLeast(1L)
        val clamped = positionMs.coerceIn(0L, dur)
        playerInstance?.seekTo(clamped)
        _playbackPosition.value = PlaybackPositionState(positionMs = clamped, durationMs = dur)
    }

    fun skipForward15s() = seekTo(_playbackPosition.value.positionMs + 15_000L)

    fun skipBackward15s() = seekTo(_playbackPosition.value.positionMs - 15_000L)

    fun skipToNext(autoTriggered: Boolean = false) {
        val st = _state.value
        val queue = st.queue
        if (queue.isEmpty()) {
            transitioningFromTrackId = null
            return
        }

        val nextIndex = if (st.shuffleEnabled && queue.size > 1) {
            val candidates = queue.indices.filter { it != st.currentIndex }
            candidates.random()
        } else {
            st.currentIndex + 1
        }

        if (nextIndex in queue.indices) {
            val nextTrack = queue[nextIndex]
            _state.update { it.copy(currentIndex = nextIndex) }
            loadAndPlayTrack(nextTrack, 0L)
            scheduleUpcomingPreload(queue, nextIndex)
            return
        }

        if (st.repeatMode == RepeatMode.ALL) {
            _state.update { it.copy(currentIndex = 0) }
            loadAndPlayTrack(queue[0], 0L)
            return
        }

        // Smart Autoplay: fetch similar songs when queue finishes
        val seedTrack = st.currentTrack
        if (st.autoplayEnabled && seedTrack != null && !seedTrack.isLocal) {
            scope.launch {
                _state.update { it.copy(isBuffering = true) }
                val rec = musicApi.fetchRecommendations(seedTrack, limit = 15).getOrNull()
                val existingIds = _state.value.queue.map { it.id }.toSet()
                val fresh = rec?.tracks?.filter { it.id !in existingIds }.orEmpty()
                if (fresh.isNotEmpty()) {
                    val newQueue = _state.value.queue + fresh
                    val newIdx = _state.value.queue.size
                    _state.update {
                        it.copy(
                            queue = newQueue,
                            currentIndex = newIdx,
                            recommendationSource = rec?.sourceLabel.orEmpty()
                        )
                    }
                    loadAndPlayTrack(fresh.first(), 0L)
                    scheduleUpcomingPreload(newQueue, newIdx)
                } else {
                    transitioningFromTrackId = null
                    _state.update { it.copy(isBuffering = false, isPlaying = false) }
                }
            }
        } else {
            transitioningFromTrackId = null
            if (autoTriggered) {
                playerInstance?.pause()
                _state.update { it.copy(isPlaying = false) }
            }
        }
    }

    fun skipToPrevious() {
        if (_playbackPosition.value.positionMs > 4_000L) {
            seekTo(0L)
            return
        }
        val st = _state.value
        val prevIndex = st.currentIndex - 1
        if (prevIndex in st.queue.indices) {
            _state.update { it.copy(currentIndex = prevIndex) }
            loadAndPlayTrack(st.queue[prevIndex], 0L)
        } else {
            seekTo(0L)
        }
    }

    fun playFromQueue(index: Int) {
        val queue = _state.value.queue
        if (index in queue.indices) {
            _state.update { it.copy(currentIndex = index) }
            loadAndPlayTrack(queue[index], 0L)
            scheduleUpcomingPreload(queue, index)
        }
    }

    fun addToQueue(track: Track) {
        _state.update { st ->
            if (st.queue.any { it.id == track.id }) st
            else st.copy(queue = st.queue + track)
        }
        if (_state.value.currentTrack == null) {
            playTrack(track)
        }
    }

    fun playNext(track: Track) {
        _state.update { st ->
            val cleaned = st.queue.filterNot { it.id == track.id }.toMutableList()
            val insertAt = (st.currentIndex + 1).coerceIn(0, cleaned.size)
            cleaned.add(insertAt, track)
            val newCurrentIdx = st.currentTrack?.let { cur -> cleaned.indexOfFirst { it.id == cur.id } } ?: -1
            st.copy(queue = cleaned, currentIndex = newCurrentIdx)
        }
        if (_state.value.currentTrack == null) {
            playTrack(track)
        }
    }

    fun removeFromQueue(index: Int) {
        _state.update { st ->
            if (index !in st.queue.indices || index == st.currentIndex) return@update st
            val updated = st.queue.toMutableList().apply { removeAt(index) }
            val adjustedIdx = if (index < st.currentIndex) st.currentIndex - 1 else st.currentIndex
            st.copy(queue = updated, currentIndex = adjustedIdx)
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        _state.update { st ->
            if (fromIndex !in st.queue.indices || toIndex !in st.queue.indices) return@update st
            val mutable = st.queue.toMutableList()
            val item = mutable.removeAt(fromIndex)
            mutable.add(toIndex, item)
            val newIdx = st.currentTrack?.let { cur -> mutable.indexOfFirst { it.id == cur.id } } ?: st.currentIndex
            st.copy(queue = mutable, currentIndex = newIdx)
        }
    }

    fun clearUpcomingQueue() {
        _state.update { st ->
            val current = st.currentTrack ?: return@update st.copy(queue = emptyList(), currentIndex = -1)
            st.copy(queue = listOf(current), currentIndex = 0)
        }
    }

    fun toggleShuffle() {
        _state.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
    }

    fun cycleRepeatMode() {
        _state.update { st ->
            val next = when (st.repeatMode) {
                RepeatMode.OFF -> RepeatMode.ALL
                RepeatMode.ALL -> RepeatMode.ONE
                RepeatMode.ONE -> RepeatMode.OFF
            }
            st.copy(repeatMode = next)
        }
    }

    fun setVolume(value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        lastBaseVolume = clamped
        playerInstance?.volume = if (_state.value.isMuted) 0f else clamped
        _state.update { it.copy(volume = clamped, isMuted = clamped == 0f) }
    }

    fun toggleMute() {
        val nextMuted = !_state.value.isMuted
        playerInstance?.volume = if (nextMuted) 0f else lastBaseVolume
        _state.update { it.copy(isMuted = nextMuted) }
    }

    fun setPreferredQuality(quality: String) {
        _state.update { it.copy(preferredQuality = quality) }
        val current = _state.value.currentTrack
        val p = playerInstance
        if (p != null && current != null && !current.isLocal && current.streamOptions.isNotEmpty()) {
            val pos = p.currentPosition.coerceAtLeast(0L)
            val wasPlaying = p.isPlaying
            loadAndPlayTrack(current, pos)
            if (!wasPlaying) p.pause()
        }
    }

    fun setAutoplay(enabled: Boolean) {
        _state.update { it.copy(autoplayEnabled = enabled) }
    }

    fun setCrossfadeSeconds(seconds: Int) {
        _state.update { it.copy(crossfadeSeconds = seconds.coerceIn(0, 12)) }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        playerInstance?.playbackParameters = PlaybackParameters(clamped)
        _state.update { it.copy(playbackSpeed = clamped) }
    }

    fun applyEqualizerPreset(presetName: String): EqualizerState {
        val eqState = eqManager.applyPreset(presetName)
        _state.update { it.copy(equalizerState = eqState) }
        return eqState
    }

    fun setEqualizerBand(bandIndex: Int, dbLevel: Int): EqualizerState {
        val eqState = eqManager.setBandLevel(bandIndex, dbLevel)
        _state.update { it.copy(equalizerState = eqState) }
        return eqState
    }

    fun setBassBoost(strength: Int): EqualizerState {
        val eqState = eqManager.setBassBoost(strength)
        _state.update { it.copy(equalizerState = eqState) }
        return eqState
    }

    fun setSleepTimer(minutes: Int, action: SleepTimerAction) {
        sleepTimerJob?.cancel()
        if (action == SleepTimerAction.STOP_AFTER_TRACK) {
            _state.update {
                it.copy(
                    sleepTimerRemainingSec = 0,
                    sleepTimerAction = action,
                    stopAfterCurrentTrack = true
                )
            }
            return
        }
        if (minutes <= 0) {
            cancelSleepTimer()
            return
        }
        val totalSec = minutes * 60
        _state.update {
            it.copy(
                sleepTimerRemainingSec = totalSec,
                sleepTimerAction = action,
                stopAfterCurrentTrack = false
            )
        }
        sleepTimerJob = scope.launch {
            var remaining = totalSec
            while (remaining > 0 && isActive) {
                delay(1000L)
                remaining--
                _state.update { it.copy(sleepTimerRemainingSec = remaining) }
                if (action == SleepTimerAction.FADE_OUT && remaining <= 10 && !_state.value.isMuted) {
                    playerInstance?.volume = lastBaseVolume * (remaining / 10f).coerceAtLeast(0.05f)
                }
            }
            if (isActive) {
                playerInstance?.pause()
                playerInstance?.volume = if (_state.value.isMuted) 0f else lastBaseVolume
                _state.update { it.copy(sleepTimerRemainingSec = 0) }
            }
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        playerInstance?.volume = if (_state.value.isMuted) 0f else lastBaseVolume
        _state.update { it.copy(sleepTimerRemainingSec = 0, stopAfterCurrentTrack = false) }
    }

    /**
     * Gentle upcoming stream pre-resolution deferred until the active track has buffered,
     * keeping network bandwidth uncontested for instant, lag-free playback start.
     */
    private fun scheduleUpcomingPreload(queue: List<Track>, currentIndex: Int, lookahead: Int = 6, chunkSize: Int = 3) {
        preloadJob?.cancel()
        val upcoming = queue.drop(currentIndex + 1).take(lookahead)
            .filter {
                !it.isLocal &&
                    it.playbackType == PlaybackType.DIRECT_STREAM &&
                    it.streamOptions.isEmpty() &&
                    it.sourceProvider.equals("JioSaavn", ignoreCase = true)
            }
        if (upcoming.isEmpty()) {
            val readyCount = queue.drop(currentIndex + 1).take(lookahead).count { it.streamOptions.isNotEmpty() || it.isLocal }
            _state.update { it.copy(preloadedUpcomingCount = readyCount) }
            return
        }
        preloadJob = scope.launch(Dispatchers.IO) {
            // Give ExoPlayer uncontested bandwidth to buffer the active song first
            delay(3_500L)
            val semaphore = Semaphore(2)
            var resolved = 0
            for (chunk in upcoming.chunked(chunkSize)) {
                val results = chunk.map { track ->
                    async {
                        semaphore.withPermit {
                            try {
                                musicApi.fetchSongDetails(track.id).getOrNull()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                null
                            }
                        }
                    }
                }.awaitAll().filterNotNull()

                if (results.isNotEmpty()) {
                    val mapById = results.associateBy { it.id }
                    resolved += results.size
                    _state.update { st ->
                        st.copy(
                            queue = st.queue.map { mapById[it.id] ?: it },
                            preloadedUpcomingCount = resolved
                        )
                    }
                }
            }
        }
    }

    fun dismissError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun shutdown() {
        loadTrackJob?.cancel()
        positionJob?.cancel()
        sleepTimerJob?.cancel()
        preloadJob?.cancel()
        playerInstance?.removeListener(playerListener)
        eqManager.release()
        try {
            mediaController?.release()
        } catch (_: Exception) {
        }
    }
}

package com.fczcaster.core.audio.music

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.fczcaster.core.audio.buffer.PcmRingBuffer
import com.fczcaster.core.common.AppLogger
import com.fczcaster.core.model.MusicPlayerSettings
import com.fczcaster.core.model.PlaybackState
import com.fczcaster.core.model.RepeatMode
import com.fczcaster.core.model.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/**
 * Single ExoPlayer decodes each track once. [PcmTapAudioProcessor] copies PCM into the
 * broadcast mixer while passing audio through to the device speaker.
 */
@UnstableApi
@Singleton
class MusicPlayerEngine @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pcmTap = PcmTapAudioProcessor()

    /** Broadcast (mixer) format. The tap delivers exactly this, via Sonic + channel mixing. */
    @Volatile private var outputSampleRate = 44100
    @Volatile private var outputChannels = 2
    @Volatile private var pcmBuffer = PcmRingBuffer(outputSampleRate * outputChannels * 4, outputChannels)
    private var renderersFactory: PcmTapRenderersFactory? = null
    private val settingsRef = AtomicReference(MusicPlayerSettings())
    private val duckMultiplierRef = AtomicReference(1f)
    private var queue: List<Track> = emptyList()
    private var queueIndex = 0
    private var player: ExoPlayer? = null
    /** Unplayable files skipped in a row (main thread only). */
    private var skippedAfterError = 0

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    var onQueueIndexChanged: ((Int, Track) -> Unit)? = null

    private val positionTicker = object : Runnable {
        override fun run() {
            updatePlaybackState()
            if (player?.isPlaying == true) {
                mainHandler.postDelayed(this, 500L)
            }
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            updatePlaybackState()
            if (isPlaying) startPositionTicker() else stopPositionTicker()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_READY -> {
                    applyVolume()
                    updatePlaybackState()
                }
                Player.STATE_ENDED -> handleTrackEnded()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            AppLogger.e(TAG, "Playback error: ${error.message}", error)
            stopPositionTicker()
            // One damaged / deleted / unsupported file must not leave the show with dead air:
            // move on to the next song, but give up after a few so a broken library can't loop.
            val wantedToPlay = player?.playWhenReady == true
            if (wantedToPlay && queue.size > 1 && skippedAfterError < MAX_ERROR_SKIPS) {
                skippedAfterError++
                AppLogger.w(TAG, "Skipping unplayable track: ${queue.getOrNull(queueIndex)?.title}")
                advanceOrStop()
            } else {
                _playbackState.update { it.copy(isPlaying = false, isPaused = false) }
            }
        }
    }

    init {
        pcmTap.onPcmTap = { samples, length ->
            pcmBuffer.write(samples, 0, length)
        }
        mainHandler.post { ensurePlayer() }
    }

    private fun ensurePlayer(): ExoPlayer {
        check(Looper.myLooper() == Looper.getMainLooper()) {
            "ExoPlayer must be accessed on the main thread"
        }
        player?.let { return it }

        val dataSourceFactory = DefaultDataSource.Factory(context)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val factory = PcmTapRenderersFactory(context, pcmTap, outputSampleRate, outputChannels)
        renderersFactory = factory
        return ExoPlayer.Builder(context)
            .setMediaSourceFactory(mediaSourceFactory)
            .setRenderersFactory(factory)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
            .also { exoPlayer ->
                exoPlayer.setAudioAttributes(audioAttrs, false)
                exoPlayer.addListener(playerListener)
                applyVolume(exoPlayer)
                player = exoPlayer
            }
    }

    private fun applyVolume(target: ExoPlayer? = player) {
        val settings = settingsRef.get()
        val duck = duckMultiplierRef.get()
        target?.volume = if (settings.muted) 0f else settings.volume * duck
    }

    fun setDuckMultiplier(multiplier: Float) {
        val clamped = multiplier.coerceIn(0f, 1f)
        val previous = duckMultiplierRef.get()
        if (previous == clamped) return
        duckMultiplierRef.set(clamped)
        // Stream duck is applied in the mix loop on PCM. ExoPlayer volume is only for
        // phone monitoring — skip tiny mid-ramp updates so rapid duck chatter doesn't
        // sound like crackle/"shor" in the handset speaker.
        val delta = kotlin.math.abs(previous - clamped)
        if (delta < 0.03f && clamped in 0.15f..0.97f) return
        runOnMain { applyVolume() }
    }

    private inline fun runOnMain(crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post { block() }
        }
    }

    private fun startPositionTicker() {
        mainHandler.removeCallbacks(positionTicker)
        mainHandler.post(positionTicker)
    }

    private fun stopPositionTicker() {
        mainHandler.removeCallbacks(positionTicker)
    }

    fun setPlayerSettings(settings: MusicPlayerSettings) {
        settingsRef.set(settings)
        runOnMain { applyVolume() }
    }

    fun setQueue(tracks: List<Track>, startIndex: Int = 0, autoPlay: Boolean = false) {
        runOnMain {
            val previousTrack = queue.getOrNull(queueIndex)
            queue = tracks
            queueIndex = startIndex.coerceIn(0, maxOf(0, tracks.size - 1))
            if (tracks.isEmpty()) {
                _playbackState.value = PlaybackState() // otherwise the removed song stays on the player
                return@runOnMain
            }
            if (autoPlay) skippedAfterError = 0
            val targetTrack = tracks.getOrNull(queueIndex)
            val exoPlayer = player
            // Queuing a track (e.g. a single tap that just adds it to the queue) must not
            // interrupt whatever is already loaded/playing at this same index — only reload
            // when autoPlay is requested or the target track actually differs from what's
            // currently loaded.
            val alreadyLoaded = exoPlayer != null &&
                exoPlayer.mediaItemCount > 0 &&
                targetTrack != null &&
                previousTrack != null &&
                (previousTrack.id == targetTrack.id && targetTrack.id != 0L || previousTrack.uri == targetTrack.uri)
            if (autoPlay || !alreadyLoaded) {
                loadTrackAt(queueIndex, autoPlay)
            }
        }
    }

    fun play() {
        runOnMain {
            if (queue.isEmpty()) return@runOnMain
            skippedAfterError = 0
            val exoPlayer = ensurePlayer()
            // After a playback error ExoPlayer is idle and needs prepare() again.
            if (exoPlayer.mediaItemCount == 0 || exoPlayer.playerError != null) {
                loadTrackAt(queueIndex, autoPlay = true)
            } else {
                exoPlayer.playWhenReady = true
                exoPlayer.play()
                startPositionTicker()
            }
            updatePlaybackState()
        }
    }

    fun pause() {
        runOnMain {
            val exoPlayer = ensurePlayer()
            exoPlayer.playWhenReady = false
            exoPlayer.pause()
            stopPositionTicker()
            updatePlaybackState()
        }
    }

    fun stop() {
        runOnMain {
            val exoPlayer = ensurePlayer()
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            pcmBuffer.clear()
            stopPositionTicker()
            _playbackState.update { it.copy(isPlaying = false, isPaused = false, positionMs = 0L) }
        }
    }

    fun previous() {
        runOnMain {
            if (queue.isEmpty()) return@runOnMain
            val exoPlayer = ensurePlayer()
            queueIndex = if (exoPlayer.currentPosition > 3000) {
                queueIndex
            } else {
                (queueIndex - 1).let { if (it < 0) queue.lastIndex else it }
            }
            loadTrackAt(queueIndex, autoPlay = true)
        }
    }

    fun next() {
        runOnMain {
            if (queue.isEmpty()) return@runOnMain
            skippedAfterError = 0
            queueIndex = nextIndex(shuffle = settingsRef.get().shuffle)
            loadTrackAt(queueIndex, autoPlay = true)
        }
    }

    fun seekTo(positionMs: Long) {
        runOnMain {
            ensurePlayer().seekTo(positionMs.coerceAtLeast(0L))
            updatePlaybackState()
        }
    }

    fun seekBy(deltaMs: Long) {
        runOnMain {
            val exoPlayer = ensurePlayer()
            val duration = exoPlayer.duration.takeIf { it > 0 }
                ?: _playbackState.value.durationMs.takeIf { it > 0 }
            val target = (exoPlayer.currentPosition + deltaMs).coerceAtLeast(0L)
            val clamped = if (duration != null && duration > 0) {
                target.coerceAtMost(duration)
            } else {
                target
            }
            exoPlayer.seekTo(clamped)
            updatePlaybackState()
        }
    }

    fun readPcm(destination: ShortArray, length: Int): Int = pcmBuffer.read(destination, length)

    /** Drift-controlled read for the realtime mixer (see PcmRingBuffer.readPaced). */
    fun readPcmPaced(destination: ShortArray, length: Int, targetSamples: Int, highWaterSamples: Int): Int =
        pcmBuffer.readPaced(destination, length, targetSamples, highWaterSamples)

    /**
     * Must be called before the mixer starts and whenever the stream sample rate / channel
     * count changes. Re-prepares the current item at the same position so the new
     * Sonic / channel-mixing parameters take effect mid-track (a ~100 ms gap on air).
     */
    fun setBroadcastFormat(sampleRate: Int, channels: Int) {
        runOnMain {
            if (sampleRate == outputSampleRate && channels == outputChannels) return@runOnMain
            outputSampleRate = sampleRate
            outputChannels = channels
            pcmBuffer = PcmRingBuffer(sampleRate * channels * 4, channels)
            renderersFactory?.configureOutput(sampleRate, channels)
            val exoPlayer = player ?: return@runOnMain
            if (exoPlayer.mediaItemCount > 0) {
                val position = exoPlayer.currentPosition
                val wasPlaying = exoPlayer.playWhenReady
                exoPlayer.stop()
                exoPlayer.prepare()
                exoPlayer.seekTo(position)
                exoPlayer.playWhenReady = wasPlaying
            }
            AppLogger.i(TAG, "Music tap output -> ${sampleRate}Hz/${channels}ch")
        }
    }

    /** Thread-safe — reads snapshot StateFlow, never touches ExoPlayer (main-thread only). */
    fun isPlayingForStream(): Boolean = _playbackState.value.isPlaying

    fun release() {
        runOnMain {
            stopPositionTicker()
            player?.release()
            player = null
        }
    }

    private fun loadTrackAt(index: Int, autoPlay: Boolean) {
        val track = queue.getOrNull(index) ?: return
        val exoPlayer = ensurePlayer()
        queueIndex = index
        pcmBuffer.clear()
        val mediaItem = MediaItem.fromUri(Uri.parse(track.uri))
        exoPlayer.setMediaItem(mediaItem)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = autoPlay
        if (autoPlay) {
            exoPlayer.play()
            startPositionTicker()
        } else {
            exoPlayer.pause()
            stopPositionTicker()
        }
        _playbackState.update {
            it.copy(
                title = track.title,
                artist = track.artist,
                albumArtUri = track.albumArtUri,
                durationMs = if (track.durationMs > 0) track.durationMs else it.durationMs,
                isPlaying = autoPlay,
                isPaused = !autoPlay,
                positionMs = 0L
            )
        }
        onQueueIndexChanged?.invoke(index, track)
        AppLogger.i(TAG, if (autoPlay) "Playing: ${track.title}" else "Loaded: ${track.title}")
    }

    private fun handleTrackEnded() {
        skippedAfterError = 0
        val settings = settingsRef.get()
        when (settings.repeatMode) {
            RepeatMode.ONE -> {
                val exoPlayer = ensurePlayer()
                exoPlayer.seekTo(0)
                exoPlayer.play()
            }
            RepeatMode.ALL, RepeatMode.OFF -> advanceOrStop()
        }
    }

    /** Next track, or stop at the end of the queue when repeat and shuffle are off. */
    private fun advanceOrStop() {
        val settings = settingsRef.get()
        queueIndex = nextIndex(settings.shuffle)
        if (queueIndex == 0 && settings.repeatMode == RepeatMode.OFF && !settings.shuffle) {
            stop()
        } else {
            loadTrackAt(queueIndex, autoPlay = true)
        }
    }

    private fun nextIndex(shuffle: Boolean): Int {
        if (queue.isEmpty()) return 0
        return if (shuffle) {
            Random.nextInt(queue.size)
        } else {
            (queueIndex + 1) % queue.size
        }
    }

    private fun updatePlaybackState() {
        val exoPlayer = player ?: return
        val duration = exoPlayer.duration.takeIf { it > 0 } ?: _playbackState.value.durationMs
        _playbackState.update {
            it.copy(
                isPlaying = exoPlayer.isPlaying,
                isPaused = !exoPlayer.isPlaying && exoPlayer.playbackState == Player.STATE_READY,
                positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                durationMs = duration.coerceAtLeast(0L)
            )
        }
    }

    companion object {
        private const val TAG = "MusicPlayerEngine"
        private const val MAX_ERROR_SKIPS = 5
    }
}

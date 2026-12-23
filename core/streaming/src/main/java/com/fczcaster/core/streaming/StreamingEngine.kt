package com.fczcaster.core.streaming

import android.os.Process
import com.fczcaster.core.audio.mixer.AudioMixerEngine
import com.fczcaster.core.common.AppLogger
import com.fczcaster.core.model.AudioEncoderType
import com.fczcaster.core.model.ConnectionStatus
import com.fczcaster.core.model.ServerType
import com.fczcaster.core.model.StreamConfig
import com.fczcaster.core.model.StreamStatus
import com.fczcaster.core.streaming.encoder.AacEncoder
import com.fczcaster.core.streaming.encoder.AudioEncoder
import com.fczcaster.core.streaming.encoder.Mp3Encoder
import com.fczcaster.core.streaming.protocol.IcecastClient
import com.fczcaster.core.streaming.protocol.ShoutcastClient
import com.fczcaster.core.streaming.protocol.StreamClient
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min

/**
 * Pipeline:  mix thread --(pooled PCM frames, non-blocking)--> FCZ-Stream thread: encode + socket write
 *
 * Changes vs. the original:
 *  1. ENCODING MOVED OFF THE MIX THREAD. LAME (and the AAC encoder's 2 x 10 ms dequeue waits)
 *     ran inside the mixer callback. The encoder is now owned by one thread, so the
 *     encode/flush/release races behind the native LAME SIGSEGV workaround cannot happen,
 *     and the AAC path no longer stalls the mixer.
 *  2. PCM is dropped BEFORE the encoder, not MP3 bytes after it. Dropping 20 ms LAME output
 *     chunks cut through MP3 frames and broke the bit reservoir (main_data_begin points into
 *     frames that were thrown away), so listeners got corrupt frames after every stall.
 *  3. STALL WATCHDOG. Java sockets have no write timeout. On a Wi-Fi <-> 4G hand-over a write
 *     on the dead socket can block for minutes while the UI shows LIVE. If a write takes longer
 *     than [WRITE_STALL_TIMEOUT_MS] the socket is aborted from another thread, which forces an
 *     exception and a reconnect.
 *  4. NETWORK CALLBACK hooks ([onNetworkLost] / [onNetworkAvailable]): abort at once on loss and
 *     reconnect the moment a network returns, instead of waiting for TCP to notice.
 *  5. AUDIO SURVIVES SHORT DROPS. The PCM queue keeps filling during reconnect (up to
 *     bufferSizeMs), and the backlog is sent when the new connection opens, so a 2 s hand-over
 *     loses nothing. Icecast relays a burst without speeding playback up, so the old
 *     "skip to live" trimming threw audio away for no audible benefit.
 *  6. Unlimited reconnect with capped exponential backoff (1 s .. 15 s) while autoReconnect is
 *     on. The old code gave up for good after 5 tries (about 75 s).
 *  7. TELEMETRY: upload kbps, buffer health %, dropped frames, reconnect count, published at
 *     1 Hz. The old code called StateFlow.update after every 20 ms write (50 recompositions/s).
 */
@Singleton
class StreamingEngine @Inject constructor() {
    private val configRef = AtomicReference<StreamConfig?>(null)
    private var encoder: AudioEncoder = Mp3Encoder()
    @Volatile private var client: StreamClient = IcecastClient(encoder)
    private var mixerEngine: AudioMixerEngine? = null
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var reconnectJob: Job? = null
    private var telemetryJob: Job? = null
    private var watchdogJob: Job? = null
    private val connectMutex = Mutex()
    private val userDisconnected = AtomicBoolean(true)
    @Volatile private var encodedTap: ((ByteArray) -> Unit)? = null

    // ---- network state ----
    @Volatile private var networkAvailable = true
    @Volatile private var networkGeneration = 0

    // ---- PCM hand-off: fixed pool, array-backed queues => no per-frame allocation ----
    private class PcmFrame(var data: ShortArray = ShortArray(0), var length: Int = 0)
    private val freeFrames = ArrayBlockingQueue<PcmFrame>(POOL_FRAMES)
    private val readyFrames = ArrayBlockingQueue<PcmFrame>(POOL_FRAMES)
    @Volatile private var maxQueuedFrames = 50
    @Volatile private var acceptingPcm = false

    // ---- stream thread ----
    private var streamThread: Thread? = null
    @Volatile private var streamThreadRunning = false
    @Volatile private var writeStartedAtNs = 0L

    // ---- telemetry ----
    private val droppedFrames = AtomicLong(0)
    @Volatile private var connectedAt = 0L
    private var lastBytesSample = 0L
    @Volatile private var reconnectCount = 0

    private val _streamStatus = MutableStateFlow(StreamStatus())
    val streamStatus: StateFlow<StreamStatus> = _streamStatus.asStateFlow()

    init {
        repeat(POOL_FRAMES) { freeFrames.offer(PcmFrame()) }
    }

    /** Called on the MIX thread every 20 ms. Never blocks, never allocates in steady state. */
    private val mixerListener: (ShortArray, Int) -> Unit = { pcm, length ->
        if (acceptingPcm) {
            if (readyFrames.size >= maxQueuedFrames) {
                readyFrames.poll()?.let {
                    freeFrames.offer(it)
                    droppedFrames.incrementAndGet()
                }
            }
            val frame = freeFrames.poll() ?: readyFrames.poll()?.also { droppedFrames.incrementAndGet() }
            if (frame != null) {
                if (frame.data.size < length) frame.data = ShortArray(length) // only on first use / format change
                System.arraycopy(pcm, 0, frame.data, 0, length)
                frame.length = length
                if (!readyFrames.offer(frame)) freeFrames.offer(frame)
            }
        }
    }

    /** Port the live audio connection uses (0 = none). */
    fun sourcePort(): Int = client.port()

    fun setSongTitleState(state: com.fczcaster.core.model.SongTitleState) {
        _streamStatus.update { it.copy(songTitle = state) }
    }

    /** Deprecated path: tee of encoded bytes. Prefer ShowRecorder fed from the mixer (independent of network). */
    fun setEncodedTap(tap: ((ByteArray) -> Unit)?) {
        encodedTap = tap
    }

    fun attachMixer(engine: AudioMixerEngine, @Suppress("UNUSED_PARAMETER") coroutineScope: CoroutineScope) {
        mixerEngine?.removeOnMixedPcmListener(mixerListener)
        mixerEngine = engine
        // add (not set): the old setOnMixedPcmListener() wiped every other listener, e.g. a recorder.
        engine.addOnMixedPcmListener(mixerListener)
    }

    // ------------------------------------------------------------------ network hooks

    /** Wire to ConnectivityManager.NetworkCallback.onLost / when no validated network remains. */
    fun onNetworkLost() {
        networkAvailable = false
        if (_streamStatus.value.connectionStatus == ConnectionStatus.LIVE) {
            AppLogger.w(TAG, "Network lost — aborting socket for fast reconnect")
            client.abort()
        }
    }

    /** Wire to NetworkCallback.onAvailable / onCapabilitiesChanged(VALIDATED). */
    fun onNetworkAvailable() {
        networkAvailable = true
        networkGeneration++
    }

    // ------------------------------------------------------------------ connect / disconnect

    suspend fun connect(config: StreamConfig) {
        connectMutex.withLock {
            userDisconnected.set(false)
            reconnectJob?.cancel()
            reconnectCount = 0
            droppedFrames.set(0)
            configRef.set(config)
            maxQueuedFrames = (config.sanitized().bufferSizeMs / FRAME_MS).coerceIn(5, POOL_FRAMES - 2)
            _streamStatus.update {
                StreamStatus(connectionStatus = ConnectionStatus.CONNECTING)
            }
            stopStreamThread()
            recycleQueuedFrames()
            acceptingPcm = true // start buffering immediately; audio during the handshake is kept
            mixerEngine?.setStreamLive(true)
            val result = withContext(Dispatchers.IO) {
                openConnection(config)
            }
            if (userDisconnected.get()) {
                // END was pressed during the handshake: disconnect() is waiting on this mutex and
                // cleans up. Going LIVE here left the UI stuck on air after the show was ended.
                AppLogger.i(TAG, "Connect finished after the user ended the show; closing")
            } else if (result.isSuccess) {
                onConnected(config)
            } else if (config.autoReconnect && !userDisconnected.get()) {
                val cause = result.exceptionOrNull()?.message ?: "Connection failed"
                AppLogger.w(TAG, "Initial connect failed: $cause — retrying")
                _streamStatus.update { it.copy(errorMessage = "$cause — retrying…") }
                scheduleReconnect()
            } else {
                val error = result.exceptionOrNull()?.message ?: "Connection failed"
                goOffline(error)
                AppLogger.e(TAG, "Stream connect failed: $error")
            }
        }
    }

    suspend fun disconnect() {
        userDisconnected.set(true)
        reconnectJob?.cancel()
        watchdogJob?.cancel()
        telemetryJob?.cancel()
        acceptingPcm = false
        _streamStatus.update { StreamStatus(connectionStatus = ConnectionStatus.OFFLINE) }
        mixerEngine?.setStreamLive(false)
        withContext(Dispatchers.IO) {
            connectMutex.withLock {
                stopStreamThread()
                recycleQueuedFrames()
                try {
                    val tail = encoder.flush()
                    if (tail.isNotEmpty() && client.isConnected()) {
                        client.write(tail)
                        client.flush()
                    }
                } catch (e: Exception) {
                    AppLogger.w(TAG, "Final flush failed: ${e.message}")
                }
                runCatching { client.disconnect() }
                runCatching { encoder.release() }
                // Repeat the reset: a connect that held the mutex may have published LIVE and
                // restarted these jobs after the first reset above.
                reconnectJob?.cancel()
                watchdogJob?.cancel()
                telemetryJob?.cancel()
                acceptingPcm = false
                mixerEngine?.setStreamLive(false)
                _streamStatus.value = StreamStatus(connectionStatus = ConnectionStatus.OFFLINE)
            }
        }
        AppLogger.i(TAG, "Stream disconnected")
    }

    private fun onConnected(config: StreamConfig) {
        connectedAt = System.currentTimeMillis()
        lastBytesSample = 0L
        startStreamThread()
        val serverLabel = when (config.serverType) {
            ServerType.ICECAST -> {
                val c = config.sanitized()
                "Icecast ${if (c.useTls) "https" else "http"}://${c.host}:${c.port}${c.mountPoint}"
            }
            ServerType.SHOUTCAST -> {
                val sid = config.shoutcastStreamId.trim().ifBlank { "1" }
                if (sid == "1") "Shoutcast ${config.host}:${config.port}"
                else "Shoutcast ${config.host}:${config.port} (stream $sid)"
            }
        }
        _streamStatus.update {
            it.copy(
                connectionStatus = ConnectionStatus.LIVE,
                serverInfo = serverLabel,
                errorMessage = null,
                reconnectCount = reconnectCount
            )
        }
        startWatchdog()
        startTelemetry()
        AppLogger.i(TAG, "Stream live ($serverLabel), backlog=${readyFrames.size} frames")
    }

    /**
     * Encoder setup + handshake. Never throws: an encoder that cannot start (no AAC codec, LAME
     * init failure) used to escape from the reconnect coroutine and crash the app, or leave the
     * status stuck on CONNECTING.
     */
    private fun openConnection(config: StreamConfig): Result<Unit> = try {
        setupEncoder(config)
        client.connect(config)
    } catch (e: Exception) {
        AppLogger.e(TAG, "Encoder / connection setup failed", e)
        Result.failure(e)
    }

    /** Must only be called while the stream thread is stopped. */
    private fun setupEncoder(config: StreamConfig) {
        runCatching { client.abort() }
        runCatching { encoder.release() }
        encoder = when (config.encoderType) {
            AudioEncoderType.MP3 -> Mp3Encoder()
            AudioEncoderType.AAC -> AacEncoder()
        }
        encoder.configure(config.sampleRate, config.channels, config.bitrate, config.encoderType)
        client = when (config.serverType) {
            ServerType.ICECAST -> IcecastClient(encoder)
            ServerType.SHOUTCAST -> ShoutcastClient(encoder)
        }
    }

    // ------------------------------------------------------------------ stream thread

    private fun startStreamThread() {
        stopStreamThread()
        streamThreadRunning = true
        streamThread = Thread(::streamLoop, "FCZ-Stream").apply { start() }
    }

    private fun stopStreamThread() {
        val t = streamThread ?: return
        streamThreadRunning = false
        streamThread = null
        if (Thread.currentThread() === t) return
        t.join(STOP_GRACE_MS)
        if (t.isAlive) {
            // Blocked in a socket write: closing the socket is the only way to unblock it.
            client.abort()
            t.join(STOP_FORCE_MS)
        }
    }

    private fun streamLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        var failures = 0
        while (streamThreadRunning) {
            val frame = try {
                readyFrames.poll(POLL_MS, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                break
            } ?: continue

            val encoded = try {
                encoder.encode(frame.data, frame.length)
            } finally {
                freeFrames.offer(frame)
            }
            if (encoded.isEmpty()) continue
            encodedTap?.invoke(encoded)

            writeStartedAtNs = System.nanoTime()
            try {
                client.write(encoded)
                client.flush()
                failures = 0
            } catch (e: Exception) {
                if (!streamThreadRunning) break
                failures++
                AppLogger.e(TAG, "Stream write failed ($failures/$MAX_WRITE_FAILURES)", e)
                if (failures >= MAX_WRITE_FAILURES) {
                    streamThreadRunning = false
                    val reason = e.message ?: "Connection lost"
                    engineScope.launch { handleDisconnect(reason) }
                    break
                }
            } finally {
                writeStartedAtNs = 0L
            }
        }
    }

    // ------------------------------------------------------------------ failure / reconnect

    private suspend fun handleDisconnect(message: String) {
        if (userDisconnected.get()) return
        val config = configRef.get() ?: return
        watchdogJob?.cancel()
        connectMutex.withLock {
            stopStreamThread()
            runCatching { client.abort() }
        }
        if (!config.autoReconnect) {
            goOffline(message)
            return
        }
        // Keep acceptingPcm = true: the queue keeps buffering so a short drop loses no audio.
        _streamStatus.update {
            it.copy(connectionStatus = ConnectionStatus.CONNECTING, errorMessage = "$message — reconnecting…")
        }
        scheduleReconnect()
    }

    private fun scheduleReconnect() {
        val config = configRef.get() ?: return
        if (userDisconnected.get()) return
        reconnectJob?.cancel()
        reconnectJob = engineScope.launch {
            var delayMs = INITIAL_RECONNECT_MS
            var attempt = 0
            while (isActive && !userDisconnected.get() && attempt < MAX_RECONNECT_ATTEMPTS) {
                attempt++
                val gen = networkGeneration
                var waited = 0L
                while (waited < delayMs && isActive) {
                    _streamStatus.update {
                        it.copy(
                            connectionStatus = ConnectionStatus.CONNECTING,
                            errorMessage = if (!networkAvailable) "Waiting for network…"
                            else "Reconnecting (attempt $attempt) in ${(delayMs - waited + 999) / 1000}s…"
                        )
                    }
                    delay(WAIT_TICK_MS)
                    waited += WAIT_TICK_MS
                    if (networkGeneration != gen && networkAvailable) break // network came back: go now
                }
                if (!networkAvailable) continue // do not burn attempts or grow backoff offline
                if (userDisconnected.get()) return@launch

                val result = connectMutex.withLock {
                    if (userDisconnected.get()) return@launch
                    val attemptResult = withContext(Dispatchers.IO) { openConnection(config) }
                    // Go live while still holding the mutex, so disconnect() cannot slip in between.
                    if (attemptResult.isSuccess && !userDisconnected.get()) {
                        reconnectCount++
                        onConnected(config)
                    }
                    attemptResult
                }
                if (result.isSuccess) return@launch
                val cause = result.exceptionOrNull()?.message ?: "failed"
                AppLogger.w(TAG, "Reconnect attempt $attempt failed: $cause")
                _streamStatus.update { it.copy(errorMessage = "$cause — retrying") }
                delayMs = min(delayMs * 2, MAX_RECONNECT_MS)
            }
            if (!userDisconnected.get()) goOffline("Auto-reconnect gave up after $attempt attempts")
        }
    }

    private fun goOffline(message: String?) {
        acceptingPcm = false
        mixerEngine?.setStreamLive(false)
        watchdogJob?.cancel()
        telemetryJob?.cancel()
        recycleQueuedFrames()
        _streamStatus.update { it.copy(connectionStatus = ConnectionStatus.OFFLINE, errorMessage = message) }
    }

    // ------------------------------------------------------------------ watchdog / telemetry

    private fun startWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = engineScope.launch {
            while (isActive && _streamStatus.value.connectionStatus == ConnectionStatus.LIVE) {
                delay(WATCHDOG_TICK_MS)
                val started = writeStartedAtNs
                if (started != 0L) {
                    val stalledMs = (System.nanoTime() - started) / 1_000_000L
                    if (stalledMs > WRITE_STALL_TIMEOUT_MS) {
                        AppLogger.w(TAG, "Socket write stalled ${stalledMs}ms — aborting connection")
                        client.abort() // write() now throws -> stream thread -> handleDisconnect
                    }
                }
            }
        }
    }

    private fun startTelemetry() {
        telemetryJob?.cancel()
        telemetryJob = engineScope.launch {
            lastBytesSample = client.bytesSent()
            while (isActive && !userDisconnected.get()) {
                delay(1000L)
                val live = _streamStatus.value.connectionStatus == ConnectionStatus.LIVE
                val bytes = client.bytesSent()
                val kbps = if (live) ((bytes - lastBytesSample).coerceAtLeast(0L) * 8 / 1000).toInt() else 0
                lastBytesSample = bytes
                val queued = readyFrames.size
                val health = (100 - queued * 100 / maxQueuedFrames.coerceAtLeast(1)).coerceIn(0, 100)
                _streamStatus.update {
                    it.copy(
                        uptimeMillis = if (live) System.currentTimeMillis() - connectedAt else it.uptimeMillis,
                        bytesSent = bytes,
                        uploadKbps = kbps,
                        bufferHealthPercent = health,
                        droppedFrames = droppedFrames.get(),
                        reconnectCount = reconnectCount
                    )
                }
            }
        }
    }

    private fun recycleQueuedFrames() {
        while (true) {
            val f = readyFrames.poll() ?: break
            freeFrames.offer(f)
        }
    }

    companion object {
        private const val TAG = "StreamingEngine"
        private const val FRAME_MS = 20
        /** 128 x 20 ms = 2.56 s ceiling for bufferSizeMs (pool memory ~450 KB at 44.1k stereo). */
        private const val POOL_FRAMES = 128
        private const val POLL_MS = 100L
        private const val MAX_WRITE_FAILURES = 3
        private const val WRITE_STALL_TIMEOUT_MS = 4_000L
        private const val WATCHDOG_TICK_MS = 500L
        private const val STOP_GRACE_MS = 300L
        private const val STOP_FORCE_MS = 700L
        private const val INITIAL_RECONNECT_MS = 1_000L
        private const val MAX_RECONNECT_MS = 15_000L
        private const val WAIT_TICK_MS = 250L
        /** Effectively unlimited while autoReconnect is on; lower it if you want a give-up. */
        private const val MAX_RECONNECT_ATTEMPTS = Int.MAX_VALUE
    }
}

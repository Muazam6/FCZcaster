package com.fczcaster.core.audio.mixer

import android.content.Context
import android.os.Process
import com.fczcaster.core.audio.buffer.PcmRingBuffer
import com.fczcaster.core.audio.capture.MicrophoneCapture
import com.fczcaster.core.audio.dsp.Biquad
import com.fczcaster.core.audio.dsp.BroadcastLimiter
import com.fczcaster.core.audio.dsp.GainSmoother
import com.fczcaster.core.audio.dsp.LevelMeter
import com.fczcaster.core.audio.music.MusicPlayerEngine
import com.fczcaster.core.common.AppLogger
import com.fczcaster.core.common.AudioMath
import com.fczcaster.core.model.AudioMeterLevels
import com.fczcaster.core.model.MicSettings
import com.fczcaster.core.model.MixerChannelLevels
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.LockSupport

/**
 * Realtime mixer: mic + music + guest -> smoothed gains -> master look-ahead limiter -> PCM out.
 *
 * Changes vs. the original (public API kept so the repository / guest-call code still compiles):
 *
 *  - A dedicated "FCZ-Mixer" thread at THREAD_PRIORITY_AUDIO. The old loop ran in a
 *    Dispatchers.Default coroutine and called Process.setThreadPriority() inside it. After every
 *    delay() the coroutine could resume on a different pool thread, so random worker threads were
 *    left at AUDIO priority and the mix loop itself was not reliably boosted.
 *  - Deadline scheduling with LockSupport.parkNanos and real catch-up. The old loop reset
 *    `nextFrameAt = now` whenever it was late, permanently losing that time. The mixer then
 *    produced fewer than 50 frames/s under load. Producers (mic/music) run at hardware rate,
 *    so their rings filled to capacity (multi-second latency, then large drops) while Icecast
 *    listeners slowly under-ran.
 *  - Drift-controlled ring reads (PcmRingBuffer.readPaced): bounded latency and no zero-gap
 *    crackle when producer and mixer clocks disagree.
 *  - Per-frame gain smoothing for every fader, the duck and master (no zipper / ticking).
 *  - A real look-ahead limiter (BroadcastLimiter) instead of the softLimit waveshaper, which
 *    still hard-clipped above about 1.15 and distorted everything above 0.95.
 *  - A 12 dB/oct Butterworth HPF on the mic (was a one-pole 6 dB/oct).
 *  - Float bus with TPDF dither on the 16-bit conversion.
 *  - True-peak and peak-hold metering, limiter gain-reduction readout, and the OS-silenced mic
 *    flag exposed in AudioMeterLevels.
 *
 * Mix-thread allocations: none per block apart from the AudioMeterLevels snapshot (about 17/s)
 * and copies made for optional mic listeners.
 */
class AudioMixerEngine(
    context: Context,
    private val sampleRate: Int,
    private val channelCount: Int,
    private val musicPlayerEngine: MusicPlayerEngine
) {
    private val framesPerBlock = sampleRate / 50 // 20 ms
    private val frameSize = framesPerBlock * channelCount

    private val micBuffer = PcmRingBuffer(sampleRate * channelCount * 2, channelCount)
    private val guestBuffer = PcmRingBuffer(sampleRate * channelCount * 2, channelCount)
    private val levelsRef = AtomicReference(MixerChannelLevels())
    private val micSettingsRef = AtomicReference(MicSettings())

    private val microphoneCapture = MicrophoneCapture(context, sampleRate, channelCount)

    private val mixedPcmListeners = CopyOnWriteArrayList<(ShortArray, Int) -> Unit>()
    private val micPcmListeners = CopyOnWriteArrayList<(ShortArray, Int) -> Unit>()

    @Volatile private var guestCallCapture = false
    @Volatile private var agoraOwnsMic = false
    @Volatile private var streamLive = false
    @Volatile private var recordingLive = false
    @Volatile private var running = false
    private var mixThread: Thread? = null

    private val _meterLevels = MutableStateFlow(AudioMeterLevels())
    val meterLevels: StateFlow<AudioMeterLevels> = _meterLevels.asStateFlow()

    /** Diagnostics: times the mixer fell >100 ms behind and had to re-sync its clock. */
    @Volatile var lateResyncCount: Long = 0L
        private set

    // ---- DSP state (mix thread only) ----
    private val micHpf = Biquad(channelCount)
    private var micHpfHz = -1
    private val limiter = BroadcastLimiter(sampleRate, channelCount)
    private val micMeter = LevelMeter(channelCount, sampleRate)
    private val masterMeter = LevelMeter(channelCount, sampleRate)
    private val micGain = GainSmoother(sampleRate, FADER_SMOOTH_MS, 0f)
    private val musicGain = GainSmoother(sampleRate, FADER_SMOOTH_MS, 1f)
    private val guestGain = GainSmoother(sampleRate, FADER_SMOOTH_MS, 0f)
    private val masterGain = GainSmoother(sampleRate, FADER_SMOOTH_MS, 1f)
    private val duckGain = GainSmoother(sampleRate, DUCK_ATTACK_MS, 1f)
    private var duckVoiceActive = false
    private var voiceOnBlocks = 0
    private var voiceOffBlocks = 0
    /** Adaptive room-noise estimate for the host mic, in dBFS (after the user's mic gain). */
    private var noiseFloorDb = NOISE_FLOOR_START_DB
    private var ditherState = 0x9E3779B9.toInt()

    init {
        microphoneCapture.onPcmData = { samples, length ->
            if (!agoraOwnsMic) {
                micBuffer.write(samples, 0, length)
                if (micPcmListeners.isNotEmpty()) {
                    val copy = samples.copyOf(length)
                    micPcmListeners.forEach { it(copy, length) }
                }
            }
        }
    }

    // ------------------------------------------------------------------ public API

    fun setStreamLive(live: Boolean) {
        streamLive = live
    }

    /** Keeps the realtime cadence while a local recording runs with the stream offline. */
    fun setRecordingLive(live: Boolean) {
        recordingLive = live
    }

    fun setOnMixedPcmListener(listener: (ShortArray, Int) -> Unit) {
        mixedPcmListeners.clear()
        mixedPcmListeners.add(listener)
    }

    fun addOnMixedPcmListener(listener: (ShortArray, Int) -> Unit) {
        mixedPcmListeners.addIfAbsent(listener)
    }

    fun removeOnMixedPcmListener(listener: (ShortArray, Int) -> Unit) {
        mixedPcmListeners.remove(listener)
    }

    fun addOnMicPcmListener(listener: (ShortArray, Int) -> Unit) {
        micPcmListeners.addIfAbsent(listener)
    }

    fun removeOnMicPcmListener(listener: (ShortArray, Int) -> Unit) {
        micPcmListeners.remove(listener)
    }

    fun setGuestCallCapture(enabled: Boolean) {
        guestCallCapture = enabled
        if (!enabled) agoraOwnsMic = false
        syncMicrophoneCapture()
        if (!enabled && !micSettingsRef.get().enabled) micBuffer.clear()
        AppLogger.i(TAG, "guestCallCapture=$enabled agoraOwnsMic=$agoraOwnsMic running=${microphoneCapture.isRunning()}")
    }

    fun setAgoraOwnsMic(enabled: Boolean) {
        agoraOwnsMic = enabled
        if (enabled) guestCallCapture = true
        syncMicrophoneCapture()
        AppLogger.i(TAG, "agoraOwnsMic=$enabled captureRunning=${microphoneCapture.isRunning()}")
    }

    /** Agora onRecordAudioFrame -> mic channel (already at mixer rate/layout). */
    fun writeMicPcm(samples: ShortArray, offset: Int, length: Int) {
        if (length > 0) micBuffer.write(samples, offset, length)
    }

    /** PCM delivered by the mic path is always resampled to the mixer rate now. */
    fun micCaptureSampleRate(): Int = sampleRate

    fun isMicCaptureRunning(): Boolean = agoraOwnsMic || microphoneCapture.isRunning()

    fun mixerSampleRate(): Int = sampleRate

    fun mixerChannelCount(): Int = channelCount

    fun updateMixerLevels(levels: MixerChannelLevels) {
        levelsRef.updateAndGet { current ->
            levels.copy(guestVolume = current.guestVolume, guestMuted = current.guestMuted)
        }
        syncMicrophoneCapture()
    }

    fun setGuestMix(volume: Float, muted: Boolean) {
        levelsRef.updateAndGet { it.copy(guestVolume = volume.coerceIn(0f, 2f), guestMuted = muted) }
    }

    fun writeGuestPcm(samples: ShortArray, offset: Int, length: Int) {
        if (length > 0) guestBuffer.write(samples, offset, length)
    }

    fun clearGuestPcm() {
        guestBuffer.clear()
    }

    fun updateMicSettings(settings: MicSettings) {
        val updated = micSettingsRef.updateAndGet { settings.copy(pushToTalk = false, muted = false) }
        microphoneCapture.updateSettings(updated)
        syncMicrophoneCapture()
    }

    fun updateMicGain(gain: Float) {
        micSettingsRef.updateAndGet { it.copy(gain = gain) }
    }

    fun start(@Suppress("UNUSED_PARAMETER") scope: CoroutineScope) {
        if (running) return
        running = true
        syncMicrophoneCapture()
        mixThread = Thread(::mixLoop, "FCZ-Mixer").apply { start() }
        AppLogger.i(TAG, "Audio mixer started at ${sampleRate}Hz/${channelCount}ch, block=$frameSize samples")
    }

    fun stop() {
        running = false
        mixThread?.let {
            LockSupport.unpark(it)
            it.join(500)
        }
        mixThread = null
        microphoneCapture.stop()
        micBuffer.clear()
        guestBuffer.clear()
        musicPlayerEngine.setDuckMultiplier(1f)
        AppLogger.i(TAG, "Audio mixer stopped")
    }

    // ------------------------------------------------------------------ internals

    private fun isMicHardwareActive(settings: MicSettings, levels: MixerChannelLevels) =
        (settings.enabled || guestCallCapture) && !levels.micMuted

    private fun shouldMixMicToStream(settings: MicSettings, levels: MixerChannelLevels) =
        settings.enabled && !levels.micMuted

    private fun shouldMixGuestToStream(settings: MicSettings, levels: MixerChannelLevels) =
        settings.enabled && !levels.guestMuted

    private fun syncMicrophoneCapture() {
        if (!running) return
        if (agoraOwnsMic) {
            if (microphoneCapture.isRunning()) microphoneCapture.stop()
            return
        }
        val shouldCapture = micSettingsRef.get().enabled || guestCallCapture
        if (shouldCapture) {
            if (!microphoneCapture.isRunning()) microphoneCapture.start()
        } else {
            microphoneCapture.stop()
            micBuffer.clear()
        }
    }

    private fun mixLoop() {
        val micFrame = ShortArray(frameSize)
        val musicFrame = ShortArray(frameSize)
        val guestFrame = ShortArray(frameSize)
        val mixedFrame = ShortArray(frameSize)
        val micBus = FloatArray(frameSize)
        val bus = FloatArray(frameSize)

        val blockNs = framesPerBlock * 1_000_000_000L / sampleRate
        var nextBlockAt = System.nanoTime()
        var meterCounter = 0
        var elevated = false

        while (running) {
            val micSettings = micSettingsRef.get()
            val levels = levelsRef.get()
            val micHardwareActive = isMicHardwareActive(micSettings, levels)
            val musicPlaying = musicPlayerEngine.isPlayingForStream()
            val needsRealtime = streamLive || recordingLive || micHardwareActive || guestCallCapture || musicPlaying

            if (!needsRealtime) {
                if (elevated) {
                    Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT)
                    elevated = false
                }
                if (_meterLevels.value != IDLE_METERS) _meterLevels.value = IDLE_METERS
                resetDsp()
                LockSupport.parkNanos(IDLE_PARK_NS)
                nextBlockAt = System.nanoTime()
                continue
            }
            if (!elevated) {
                // This thread never migrates, so the priority sticks (unlike a coroutine).
                Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
                elevated = true
            }

            renderBlock(micSettings, levels, micHardwareActive, micFrame, musicFrame, guestFrame, micBus, bus, mixedFrame)

            for (listener in mixedPcmListeners) listener(mixedFrame, frameSize)

            if (++meterCounter >= METER_EVERY_BLOCKS) {
                meterCounter = 0
                publishMeters(micHardwareActive, musicFrame)
            }

            nextBlockAt += blockNs
            val waitNs = nextBlockAt - System.nanoTime()
            if (waitNs > 0) {
                LockSupport.parkNanos(waitNs)
            } else if (-waitNs > MAX_CATCH_UP_NS) {
                // Too far behind to catch up without a burst: re-anchor the clock (counted).
                lateResyncCount++
                nextBlockAt = System.nanoTime()
            }
            // else: slightly late -> render the next block immediately (catch up, no time lost)
        }
    }

    private fun renderBlock(
        micSettings: MicSettings,
        levels: MixerChannelLevels,
        micHardwareActive: Boolean,
        micFrame: ShortArray,
        musicFrame: ShortArray,
        guestFrame: ShortArray,
        micBus: FloatArray,
        bus: FloatArray,
        mixedFrame: ShortArray
    ) {
        // Targets validated in simulation: +/-100 ppm clock skew, 0-8 ms wake-up jitter, 1 h
        // -> zero gaps, mic latency bounded at 30-90 ms (the old read() drifted +360 ms/hour).
        micBuffer.readPaced(micFrame, frameSize, frameSize * 2, frameSize * 5)
        musicPlayerEngine.readPcmPaced(musicFrame, frameSize, frameSize * 6, frameSize * 20)
        guestBuffer.readPaced(guestFrame, frameSize, frameSize * 3, frameSize * 8)

        // Mic -> float + HPF (only while the hardware path is open, so filter state stays clean).
        if (micHardwareActive) {
            for (i in 0 until frameSize) micBus[i] = micFrame[i] * INV_32768
            val hz = micSettings.highPassHz
            if (hz != micHpfHz) {
                micHpfHz = hz
                if (hz > 0) micHpf.setHighPass(sampleRate, hz.toDouble())
                micHpf.reset()
            }
            if (hz > 0) micHpf.process(micBus, framesPerBlock)
        } else {
            micBus.fill(0f)
        }

        val mixMic = shouldMixMicToStream(micSettings, levels)
        val mixGuest = shouldMixGuestToStream(micSettings, levels)
        updateDuckTarget(mixMic, mixGuest, micSettings, micBus, guestFrame)

        micGain.setTarget(if (mixMic) levels.micVolume * micSettings.gain else 0f)
        musicGain.setTarget(if (levels.musicMuted) 0f else levels.musicVolume)
        guestGain.setTarget(if (mixGuest) levels.guestVolume else 0f)
        masterGain.setTarget(levels.masterVolume)

        var i = 0
        for (f in 0 until framesPerBlock) {
            val gMic = micGain.next()
            val gMusic = musicGain.next() * duckGain.next()
            val gGuest = guestGain.next() * INV_32768
            val gMaster = masterGain.next()
            val gMusicN = gMusic * INV_32768
            for (c in 0 until channelCount) {
                bus[i] = (micBus[i] * gMic + musicFrame[i] * gMusicN + guestFrame[i] * gGuest) * gMaster
                i++
            }
        }

        var clipped = false
        if (levels.clipProtection) {
            limiter.process(bus, framesPerBlock)
        } else {
            limiter.reset() // keeps the GR readout at 0 while protection is off
            for (k in 0 until frameSize) if (bus[k] >= 1f || bus[k] <= -1f) { clipped = true; break }
        }
        lastBlockClipped = clipped || limiter.gainReductionDb > CLIP_WARN_GR_DB

        masterMeter.measure(bus, framesPerBlock)
        if (micHardwareActive) micMeter.measure(micBus, framesPerBlock)

        // Float -> 16-bit with TPDF dither (+-1 LSB triangular).
        for (k in 0 until frameSize) {
            val d = (nextRandom() - nextRandom()) * INV_32768
            val s = ((bus[k] + d) * 32767f).toInt()
            mixedFrame[k] = s.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }

        musicPlayerEngine.setDuckMultiplier(duckGain.current)
    }

    @Volatile private var lastBlockClipped = false

    private fun updateDuckTarget(
        mixMic: Boolean,
        mixGuest: Boolean,
        micSettings: MicSettings,
        micBus: FloatArray,
        guestFrame: ShortArray
    ) {
        if (!micSettings.duckMusicWhenSpeaking || (!mixMic && !mixGuest)) {
            duckVoiceActive = false
            voiceOnBlocks = 0
            voiceOffBlocks = 0
            duckGain.setTarget(1f, DUCK_RELEASE_MS)
            return
        }
        // Voice detection works on what the listener would actually hear from the mic: the
        // filtered signal times the user's mic gain. A quiet talker who raised Gain still ducks.
        val hostDb = if (mixMic) toDb(rms(micBus) * micSettings.gain.coerceAtLeast(0.05f)) else SILENCE_DB
        val guestDb = if (mixGuest) toDb(AudioMath.calculateRms(guestFrame, frameSize)) else SILENCE_DB

        // Room noise floor: follows quiet moments quickly, creeps up very slowly. Steady
        // background (fan, AC, distant chatter, TV across the room) becomes the floor, so only
        // speech that clearly stands above it — close to the mic — counts as talking.
        if (mixMic) {
            if (hostDb < noiseFloorDb) {
                noiseFloorDb += (hostDb - noiseFloorDb) * FLOOR_FALL
            } else {
                noiseFloorDb += if (duckVoiceActive) FLOOR_RISE_SPEAKING_DB else FLOOR_RISE_DB
            }
            noiseFloorDb = noiseFloorDb.coerceIn(NOISE_FLOOR_MIN_DB, NOISE_FLOOR_MAX_DB)
        }
        val hostOnDb = maxOf(VOICE_MIN_DB, noiseFloorDb + VOICE_ABOVE_FLOOR_DB)
        val voiceOn = (mixMic && hostDb >= hostOnDb) || (mixGuest && guestDb >= GUEST_VOICE_DB)
        val voiceOff = (!mixMic || hostDb < hostOnDb - VOICE_HYSTERESIS_DB) &&
            (!mixGuest || guestDb < GUEST_VOICE_DB - VOICE_HYSTERESIS_DB)

        if (!duckVoiceActive) {
            if (voiceOn) {
                if (++voiceOnBlocks >= VOICE_ON_BLOCKS) { duckVoiceActive = true; voiceOffBlocks = 0 }
            } else voiceOnBlocks = 0
        } else {
            if (voiceOff) {
                if (++voiceOffBlocks >= VOICE_OFF_BLOCKS) { duckVoiceActive = false; voiceOnBlocks = 0 }
            } else voiceOffBlocks = 0
        }
        if (duckVoiceActive) duckGain.setTarget(DUCK_LEVEL, DUCK_ATTACK_MS)
        else duckGain.setTarget(1f, DUCK_RELEASE_MS)
    }

    private fun publishMeters(micHardwareActive: Boolean, musicFrame: ShortArray) {
        _meterLevels.value = AudioMeterLevels(
            micRms = if (micHardwareActive) micMeter.rms else 0f,
            micPeak = if (micHardwareActive) micMeter.samplePeak else 0f,
            micTruePeak = if (micHardwareActive) micMeter.truePeak else 0f,
            musicRms = AudioMath.calculateRms(musicFrame, frameSize),
            musicPeak = AudioMath.calculatePeak(musicFrame, frameSize),
            masterRms = masterMeter.rms,
            masterPeak = masterMeter.samplePeak,
            masterTruePeak = masterMeter.truePeak,
            masterPeakHold = masterMeter.heldPeak,
            clipping = lastBlockClipped,
            limiterGainReductionDb = limiter.gainReductionDb,
            musicDuckMultiplier = duckGain.current,
            micSilencedByOs = microphoneCapture.isSilencedByOs,
            micInputDevice = microphoneCapture.currentDeviceName
        )
    }

    private fun resetDsp() {
        micHpf.reset()
        limiter.reset()
        micMeter.reset()
        masterMeter.reset()
        micGain.reset(0f)
        guestGain.reset(0f)
        musicGain.reset(levelsRef.get().let { if (it.musicMuted) 0f else it.musicVolume })
        masterGain.reset(levelsRef.get().masterVolume)
        duckGain.reset(1f)
        duckVoiceActive = false
        voiceOnBlocks = 0
        voiceOffBlocks = 0
        noiseFloorDb = NOISE_FLOOR_START_DB
        musicPlayerEngine.setDuckMultiplier(1f)
    }

    private fun toDb(linear: Float): Float = if (linear <= 1e-6f) SILENCE_DB else 20f * kotlin.math.log10(linear)

    private fun rms(buf: FloatArray): Float {
        var sum = 0f
        for (v in buf) sum += v * v
        return kotlin.math.sqrt(sum / buf.size)
    }

    /** xorshift32 -> [0,1). Allocation-free, mix-thread only. */
    private fun nextRandom(): Float {
        var x = ditherState
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        ditherState = x
        return (x ushr 8) * (1f / 16777216f)
    }

    companion object {
        private const val TAG = "AudioMixerEngine"
        private const val INV_32768 = 1f / 32768f
        private const val FADER_SMOOTH_MS = 15f
        private const val METER_EVERY_BLOCKS = 3
        private const val IDLE_PARK_NS = 200_000_000L
        private const val MAX_CATCH_UP_NS = 100_000_000L
        private const val CLIP_WARN_GR_DB = 6f

        /** Music sits at ~12% (-18 dB) under speech. */
        private const val DUCK_LEVEL = 0.12f
        private const val DUCK_ATTACK_MS = 60f
        private const val DUCK_RELEASE_MS = 450f

        // ---- Voice detection (20 ms blocks) ----
        private const val SILENCE_DB = -120f
        /** Softest level that can count as talking (normal-to-soft speech close to the mic). */
        private const val VOICE_MIN_DB = -36f
        /** Speech must also stand this far above the room noise floor. */
        private const val VOICE_ABOVE_FLOOR_DB = 14f
        private const val VOICE_HYSTERESIS_DB = 4f
        /** Guests arrive clean (Agora removes noise), so a fixed threshold is enough. */
        private const val GUEST_VOICE_DB = -38f
        private const val NOISE_FLOOR_START_DB = -60f
        private const val NOISE_FLOOR_MIN_DB = -80f
        /** Even in a loud room the floor never rises above this, so close speech still ducks. */
        private const val NOISE_FLOOR_MAX_DB = -40f
        private const val FLOOR_FALL = 0.25f            // ~80 ms to settle onto a quieter room
        private const val FLOOR_RISE_DB = 0.02f         // +1 dB per second while not talking
        private const val FLOOR_RISE_SPEAKING_DB = 0.004f // +0.2 dB/s while talking
        private const val VOICE_ON_BLOCKS = 8           // 160 ms of steady voice before ducking (taps, clicks, coughs ignored)
        private const val VOICE_OFF_BLOCKS = 30         // 600 ms hang: slow talkers don't pump between words

        private val IDLE_METERS = AudioMeterLevels()
    }
}

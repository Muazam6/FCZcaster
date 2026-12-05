package com.fczcaster.core.model

/**
 * How the OS should treat the microphone signal.
 *  VOICE  - AudioSource.MIC + optional platform NS/AEC/AGC (phone mic, untreated room).
 *  STUDIO - AudioSource.VOICE_RECOGNITION: flat response, platform AGC/NS off by CDD
 *           requirement. Best default for a decent external mic.
 *  RAW    - AudioSource.UNPROCESSED where the device reports support (else STUDIO);
 *           stereo capture allowed (USB interfaces / mixers feeding line level).
 */
enum class MicSourceMode { VOICE, STUDIO, RAW }

data class MicSettings(
    val enabled: Boolean = false,
    val pushToTalk: Boolean = false,
    val pushToTalkActive: Boolean = false,
    val muted: Boolean = false,
    val gain: Float = 1.0f,
    /** Only honoured in VOICE mode. Off by default: platform NS smears music and external mics. */
    val noiseReduction: Boolean = false,
    /**
     * Only honoured in VOICE mode. An AEC attached to a MIC-source session has no playback
     * reference on most devices, so it either does nothing or gates speech. Off by default.
     */
    val echoCancellation: Boolean = false,
    /** Off by default — OEM AGC often lifts room hiss between words. Use Gain instead. */
    val automaticGainControl: Boolean = false,
    /** When mic is live, lower music while the RJ is speaking. */
    val duckMusicWhenSpeaking: Boolean = true,
    val sourceMode: MicSourceMode = MicSourceMode.STUDIO,
    /** AudioDeviceInfo.id of the preferred input, 0 = follow system routing. */
    val preferredInputDeviceId: Int = 0,
    /** High-pass corner in Hz (0 = off). 80 Hz suits speech; use 40-60 for music sources. */
    val highPassHz: Int = 80
)

data class MusicPlayerSettings(
    val volume: Float = 1.0f,
    val muted: Boolean = false,
    val shuffle: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val fadeInMs: Int = 0,
    val fadeOutMs: Int = 0,
    val crossfadeMs: Int = 0
)

enum class RepeatMode {
    OFF,
    ONE,
    ALL
}

data class MixerChannelLevels(
    val micVolume: Float = 1.0f,
    val micMuted: Boolean = false,
    val musicVolume: Float = 1.0f,
    val musicMuted: Boolean = false,
    val masterVolume: Float = 1.0f,
    /** Look-ahead master limiter (ceiling -1 dBFS). When off, overs hard-clip and are flagged. */
    val clipProtection: Boolean = true,
    /** Guest call channel (session-only; not persisted). */
    val guestVolume: Float = 1.0f,
    val guestMuted: Boolean = false
)

data class AudioMeterLevels(
    val micRms: Float = 0f,
    val micPeak: Float = 0f,
    val micTruePeak: Float = 0f,
    val musicRms: Float = 0f,
    val musicPeak: Float = 0f,
    val masterRms: Float = 0f,
    val masterPeak: Float = 0f,
    /** Inter-sample peak estimate of the master bus (after limiter). */
    val masterTruePeak: Float = 0f,
    /** Held master peak for the UI peak tick (1.5 s hold, 20 dB/s fall). */
    val masterPeakHold: Float = 0f,
    /** True when the bus clipped (limiter off) or the limiter is pulling more than 6 dB. */
    val clipping: Boolean = false,
    /** Current master limiter gain reduction in dB (0 = idle). */
    val limiterGainReductionDb: Float = 0f,
    /** 1.0 = full music level; lower while RJ is speaking. */
    val musicDuckMultiplier: Float = 1f,
    /** Android silenced our AudioRecord (phone call, another app with priority). */
    val micSilencedByOs: Boolean = false,
    /** Product name of the input device currently feeding the mic channel. */
    val micInputDevice: String = ""
)

data class PlaybackState(
    val isPlaying: Boolean = false,
    val isPaused: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val title: String = "",
    val artist: String = "",
    val albumArtUri: String? = null
)

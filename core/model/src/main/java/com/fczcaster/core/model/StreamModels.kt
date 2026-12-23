package com.fczcaster.core.model

enum class ServerType {
    ICECAST,
    SHOUTCAST
}

enum class ConnectionStatus {
    OFFLINE,
    CONNECTING,
    LIVE
}

enum class AudioEncoderType {
    MP3,
    AAC
}

/** Icecast source handshake. AUTO = HTTP/1.1 PUT (Icecast >= 2.4), falling back to SOURCE. */
enum class IcecastProtocol { AUTO, PUT, SOURCE }

enum class RecordingFormat {
    /** Own MP3 encoder, 192 kbps or more. ~1.4 MB/min; plays everywhere; crash-safe. */
    MP3,
    /** ADTS AAC from an independent MediaCodec. ~1 MB/min at 128 kbps; crash-safe (self-framing). */
    AAC_ADTS,
    /** 16-bit PCM WAV, lossless. ~10 MB/min at 44.1 kHz stereo. */
    WAV
}

enum class Bitrate(val kbps: Int) {
    KBPS_64(64),
    KBPS_96(96),
    KBPS_128(128),
    KBPS_192(192),
    KBPS_256(256),
    KBPS_320(320);

    companion object {
        fun fromKbps(value: Int): Bitrate = entries.firstOrNull { it.kbps == value } ?: KBPS_128
    }
}

enum class SampleRate(val hz: Int) {
    RATE_44100(44100),
    RATE_48000(48000);

    companion object {
        fun fromHz(value: Int): SampleRate = entries.firstOrNull { it.hz == value } ?: RATE_44100
    }
}

enum class AudioChannels(val count: Int) {
    MONO(1),
    STEREO(2)
}

data class StreamConfig(
    val serverType: ServerType = ServerType.ICECAST,
    val host: String = "",
    val port: Int = 8000,
    // Icecast-specific
    val mountPoint: String = "/stream",
    val username: String = "source",
    val password: String = "",
    val useTls: Boolean = false,
    val icecastProtocol: IcecastProtocol = IcecastProtocol.AUTO,
    // Shoutcast-specific (DJ password uses password field; SID for multi-stream servers)
    val shoutcastStreamId: String = "1",
    val shoutcastDjName: String = "",
    val shoutcastPublic: Boolean = false,
    // Shared metadata
    val streamName: String = "FCZCaster Live",
    val streamDescription: String = "Live broadcast from FCZCaster",
    val streamGenre: String = "Various",
    val streamUrl: String = "https://www.friendchatzone.com",
    val bitrate: Bitrate = Bitrate.KBPS_128,
    val sampleRate: SampleRate = SampleRate.RATE_44100,
    val channels: AudioChannels = AudioChannels.STEREO,
    val encoderType: AudioEncoderType = AudioEncoderType.MP3,
    val autoReconnect: Boolean = true,
    /** Network-stall tolerance: PCM frames held while the socket is blocked (50..2000 ms). */
    val bufferSizeMs: Int = 1000,
    /** Push "Artist - Title" to the server when the track changes. */
    val sendTrackMetadata: Boolean = true,
    val showRecordingEnabled: Boolean = false,
    val showRecordingFolderUri: String = "",
    val recordingFormat: RecordingFormat = RecordingFormat.MP3
) {
    /** Normalize host/mount/credentials so Connect is less sensitive to copy-paste noise. */
    fun sanitized(): StreamConfig {
        val rawHost = host.trim()
        val tlsFromUrl = rawHost.startsWith("https://", ignoreCase = true)
        var cleanHost = rawHost
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore('/')
            .trim()
        if (cleanHost.contains('@')) {
            cleanHost = cleanHost.substringAfterLast('@')
        }
        val cleanMount = mountPoint.trim().let { raw ->
            when {
                raw.isBlank() -> "/stream"
                raw.startsWith("/") -> raw
                else -> "/$raw"
            }
        }
        return copy(
            host = cleanHost,
            mountPoint = cleanMount,
            username = username.trim(),
            password = password.trim(),
            useTls = useTls || tlsFromUrl,
            shoutcastStreamId = shoutcastStreamId.trim().ifBlank { "1" },
            shoutcastDjName = shoutcastDjName.trim(),
            streamName = streamName.trim().ifBlank { "FCZCaster Live" },
            streamDescription = streamDescription.trim(),
            streamGenre = streamGenre.trim(),
            streamUrl = streamUrl.trim(),
            bufferSizeMs = bufferSizeMs.coerceIn(50, 2000)
        )
    }

    /** True when switching between these configs needs the mixer rebuilt (rate/channels). */
    fun audioFormatDiffers(other: StreamConfig?): Boolean =
        other == null || other.sampleRate != sampleRate || other.channels != channels
}

/** What happened to the song title we sent to the server. */
enum class SongTitleState {
    IDLE,
    SENDING,
    /** The server's own status page shows it. */
    SHOWN,
    /** Accepted, but the server has no page to double-check. */
    SENT,
    REFUSED
}

data class StreamStatus(
    val connectionStatus: ConnectionStatus = ConnectionStatus.OFFLINE,
    val uptimeMillis: Long = 0L,
    val serverInfo: String = "",
    val bytesSent: Long = 0L,
    val errorMessage: String? = null,
    /** Measured payload upload rate over the last second (kbps). */
    val uploadKbps: Int = 0,
    /** 100 = PCM hand-off queue empty (live edge), 0 = full (network stalled, dropping). */
    val bufferHealthPercent: Int = 100,
    /** PCM frames (20 ms each) dropped because the network could not keep up. */
    val droppedFrames: Long = 0L,
    val reconnectCount: Int = 0,
    val songTitle: SongTitleState = SongTitleState.IDLE
)

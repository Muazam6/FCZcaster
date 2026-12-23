package com.fczcaster.core.model

enum class ThemeMode {
    LIGHT,
    DARK,
    SYSTEM
}

/** Tint used by the light theme. Never pure white: each one is a soft colour wash. (Dark = Slate.) */
enum class LightTint {
    ICE,
    SAND,
    LILAC
}

/** Selectable accent color palettes — lets users personalize the app beyond the default teal. */
enum class AccentColor {
    TEAL,
    OCEAN,
    PURPLE,
    CRIMSON,
    EMERALD,
    SUNSET
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val accentColor: AccentColor = AccentColor.OCEAN,
    val streamConfig: StreamConfig = StreamConfig(),
    val micSettings: MicSettings = MicSettings(),
    val musicSettings: MusicPlayerSettings = MusicPlayerSettings(),
    val mixerLevels: MixerChannelLevels = MixerChannelLevels(),
    val lastPlaylistId: Long? = null,
    /** Base URL of the VPS fczcaster API (guest invite links), e.g. https://your-host.example/fczcaster/ */
    val guestCallApiBaseUrl: String = "https://www.friendchatzone.com/fczcaster/",
    /** Saved Icecast / SHOUTcast servers. Empty on first run: the current streamConfig becomes "Main". */
    val serverProfiles: List<ServerProfile> = emptyList(),
    /** [ServerProfile.id] of the profile copied into [streamConfig]. */
    val activeProfileId: String = "",
    /** RJ / DJ name shown on the Studio display (set in Setup). */
    val presenterName: String = "",
    /** Absolute path of the presenter photo copied into app storage ("" = none). */
    val presenterPhotoPath: String = "",
    /** Colour of the light theme (Setup › Appearance). */
    val lightTint: LightTint = LightTint.ICE,
    /** Page turns, springs and the moving sound graphics. Off = calm, saves battery. */
    val animations: Boolean = true
)

/**
 * One saved broadcast server (connection fields only — quality settings stay global).
 * Stored as JSON in DataStore.
 */
data class ServerProfile(
    val id: String,
    val name: String,
    val serverType: ServerType = ServerType.ICECAST,
    val host: String = "",
    val port: Int = 8000,
    val mountPoint: String = "/stream",
    val username: String = "source",
    val password: String = "",
    val useTls: Boolean = false,
    val icecastProtocol: IcecastProtocol = IcecastProtocol.AUTO,
    val shoutcastStreamId: String = "1",
    val shoutcastDjName: String = "",
    val shoutcastPublic: Boolean = false
) {
    fun applyTo(config: StreamConfig): StreamConfig = config.copy(
        serverType = serverType,
        host = host,
        port = port,
        mountPoint = mountPoint,
        username = username,
        password = password,
        useTls = useTls,
        icecastProtocol = icecastProtocol,
        shoutcastStreamId = shoutcastStreamId,
        shoutcastDjName = shoutcastDjName,
        shoutcastPublic = shoutcastPublic
    )

    companion object {
        fun from(id: String, name: String, config: StreamConfig) = ServerProfile(
            id = id,
            name = name,
            serverType = config.serverType,
            host = config.host,
            port = config.port,
            mountPoint = config.mountPoint,
            username = config.username,
            password = config.password,
            useTls = config.useTls,
            icecastProtocol = config.icecastProtocol,
            shoutcastStreamId = config.shoutcastStreamId,
            shoutcastDjName = config.shoutcastDjName,
            shoutcastPublic = config.shoutcastPublic
        )
    }
}

enum class GuestCallPhase {
    IDLE,
    CREATING,
    WAITING,
    CONNECTED,
    ENDING,
    ERROR
}

data class GuestCallUiState(
    val phase: GuestCallPhase = GuestCallPhase.IDLE,
    val inviteCode: String = "",
    val inviteUrl: String = "",
    /** Mute guest/caller voice (host hear + stream mix). */
    val guestMuted: Boolean = false,
    /** Mute host mic toward guest only (stream can still get host via Mic On). */
    val hostMutedToGuest: Boolean = false,
    val guestVolume: Float = 1.0f,
    /** Live guest count in the invite room (0…maxGuests). */
    val guestCount: Int = 0,
    /** Cap from server config (1 = classic 1-to-1). */
    val maxGuests: Int = 5,
    val message: String = "",
    val error: String? = null,
    /** Everyone currently in the room (server list merged with live Agora presence). */
    val guests: List<GuestParticipant> = emptyList(),
    /** 0..1 combined level of all guests (for the GUEST channel meter). */
    val guestLevel: Float = 0f
)

/** One guest in the call room. [uid] is the Agora uid (2001, 2002, …). */
data class GuestParticipant(
    val uid: Int,
    val name: String,
    val joinedAtMs: Long = 0L,
    /** Host has muted this guest (not heard by host or on air). */
    val muted: Boolean = false,
    /** 0..1 live voice level from Agora. */
    val level: Float = 0f,
    /** Guest's audio is actually present in the Agora channel. */
    val connected: Boolean = true
)

data class LogEntry(
    val id: Long = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val level: LogLevel,
    val tag: String,
    val message: String
)

enum class LogLevel {
    DEBUG,
    INFO,
    WARN,
    ERROR
}

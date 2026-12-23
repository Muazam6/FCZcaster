package com.fczcaster.core.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import com.fczcaster.core.model.AccentColor
import com.fczcaster.core.model.AppSettings
import com.fczcaster.core.model.AudioChannels
import com.fczcaster.core.model.AudioEncoderType
import com.fczcaster.core.model.Bitrate
import com.fczcaster.core.model.IcecastProtocol
import com.fczcaster.core.model.LightTint
import com.fczcaster.core.model.MicSourceMode
import com.fczcaster.core.model.RecordingFormat
import com.fczcaster.core.model.MicSettings
import com.fczcaster.core.model.MixerChannelLevels
import com.fczcaster.core.model.MusicPlayerSettings
import com.fczcaster.core.model.RepeatMode
import com.fczcaster.core.model.SampleRate
import com.fczcaster.core.model.ServerType
import com.fczcaster.core.model.ServerProfile
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import com.google.gson.reflect.TypeToken
import com.fczcaster.core.model.StreamConfig
import com.fczcaster.core.model.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "fczcaster_settings",
    // A half-written file (battery died while saving) resets settings instead of crashing every launch.
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

@Singleton
class SettingsDataStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    /**
     * Every save writes ALL settings, so read-change-write must be one step. Without this, two
     * quick changes (e.g. mic + fader) could each start from the old values and undo the other.
     */
    private val writeMutex = Mutex()

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val schema = prefs[PreferencesKeys.SETTINGS_SCHEMA] ?: 1
        AppSettings(
            // Schema 4: the new look opens once in Ice blue for everyone (older versions saved the dark
            // theme without asking). Anything chosen after that is kept.
            themeMode = if (schema < 4) ThemeMode.LIGHT else enumOr(prefs[PreferencesKeys.THEME_MODE], ThemeMode.LIGHT),
            // Schema 3: the accent now colours every main button. Teal was the untouched old default.
            accentColor = enumOr(prefs[PreferencesKeys.ACCENT_COLOR], AccentColor.OCEAN)
                .let { if (schema < 3 && it == AccentColor.TEAL) AccentColor.OCEAN else it },
            lightTint = enumOr(prefs[PreferencesKeys.LIGHT_TINT], LightTint.ICE),
            animations = prefs[PreferencesKeys.ANIMATIONS] ?: true,
            streamConfig = StreamConfig(
                serverType = enumOr(prefs[PreferencesKeys.SERVER_TYPE], ServerType.ICECAST),
                host = prefs[PreferencesKeys.HOST] ?: "",
                port = prefs[PreferencesKeys.PORT] ?: 8000,
                mountPoint = prefs[PreferencesKeys.MOUNT_POINT] ?: "/stream",
                username = prefs[PreferencesKeys.USERNAME] ?: "source",
                password = prefs[PreferencesKeys.PASSWORD] ?: "",
                shoutcastStreamId = prefs[PreferencesKeys.SHOUTCAST_STREAM_ID] ?: "1",
                shoutcastDjName = prefs[PreferencesKeys.SHOUTCAST_DJ_NAME] ?: "",
                shoutcastPublic = prefs[PreferencesKeys.SHOUTCAST_PUBLIC] ?: false,
                streamName = prefs[PreferencesKeys.STREAM_NAME] ?: "FCZCaster Live",
                streamDescription = prefs[PreferencesKeys.STREAM_DESCRIPTION] ?: "Live broadcast from FCZCaster",
                streamGenre = prefs[PreferencesKeys.STREAM_GENRE] ?: "Various",
                streamUrl = prefs[PreferencesKeys.STREAM_URL] ?: "https://www.friendchatzone.com",
                bitrate = Bitrate.fromKbps(prefs[PreferencesKeys.BITRATE] ?: 128),
                sampleRate = SampleRate.fromHz(prefs[PreferencesKeys.SAMPLE_RATE] ?: 44100),
                channels = if ((prefs[PreferencesKeys.CHANNELS] ?: 2) == 1) AudioChannels.MONO else AudioChannels.STEREO,
                encoderType = enumOr(prefs[PreferencesKeys.ENCODER_TYPE], AudioEncoderType.MP3),
                autoReconnect = prefs[PreferencesKeys.AUTO_RECONNECT] ?: true,
                // Old default (100 ms) was far too small to ride out a mobile hand-over.
                bufferSizeMs = (prefs[PreferencesKeys.BUFFER_SIZE_MS] ?: 1000).let { if (schema < 2) maxOf(it, 1000) else it },
                useTls = prefs[PreferencesKeys.USE_TLS] ?: false,
                icecastProtocol = enumOr(prefs[PreferencesKeys.ICECAST_PROTOCOL], IcecastProtocol.AUTO),
                sendTrackMetadata = prefs[PreferencesKeys.SEND_TRACK_METADATA] ?: true,
                // Schema 5: MP3 recording arrived. AAC was the untouched old default; WAV was a choice.
                recordingFormat = enumOr(prefs[PreferencesKeys.RECORDING_FORMAT], RecordingFormat.MP3)
                    .let { if (schema < 5 && it == RecordingFormat.AAC_ADTS) RecordingFormat.MP3 else it },
                showRecordingEnabled = prefs[PreferencesKeys.SHOW_RECORDING_ENABLED] ?: false,
                showRecordingFolderUri = prefs[PreferencesKeys.SHOW_RECORDING_FOLDER_URI] ?: ""
            ),
            micSettings = MicSettings(
                enabled = prefs[PreferencesKeys.MIC_ENABLED] ?: false,
                pushToTalk = prefs[PreferencesKeys.MIC_PUSH_TO_TALK] ?: false,
                muted = prefs[PreferencesKeys.MIC_MUTED] ?: false,
                gain = prefs[PreferencesKeys.MIC_GAIN] ?: 1.0f,
                // Schema 2: platform NS/AEC default off (they smear music + external mics).
                noiseReduction = if (schema < 2) false else prefs[PreferencesKeys.MIC_NOISE_REDUCTION] ?: false,
                echoCancellation = if (schema < 2) false else prefs[PreferencesKeys.MIC_ECHO_CANCELLATION] ?: false,
                automaticGainControl = prefs[PreferencesKeys.MIC_AGC] ?: false,
                duckMusicWhenSpeaking = prefs[PreferencesKeys.MIC_DUCK_MUSIC] ?: true,
                sourceMode = enumOr(prefs[PreferencesKeys.MIC_SOURCE_MODE], MicSourceMode.STUDIO),
                preferredInputDeviceId = prefs[PreferencesKeys.MIC_PREFERRED_DEVICE_ID] ?: 0,
                highPassHz = prefs[PreferencesKeys.MIC_HPF_HZ] ?: 80
            ),
            musicSettings = MusicPlayerSettings(
                volume = prefs[PreferencesKeys.MUSIC_VOLUME] ?: 1.0f,
                muted = prefs[PreferencesKeys.MUSIC_MUTED] ?: false,
                shuffle = prefs[PreferencesKeys.MUSIC_SHUFFLE] ?: false,
                repeatMode = enumOr(prefs[PreferencesKeys.MUSIC_REPEAT], RepeatMode.OFF),
                fadeInMs = prefs[PreferencesKeys.MUSIC_FADE_IN] ?: 0,
                fadeOutMs = prefs[PreferencesKeys.MUSIC_FADE_OUT] ?: 0,
                crossfadeMs = prefs[PreferencesKeys.MUSIC_CROSSFADE] ?: 0
            ),
            mixerLevels = MixerChannelLevels(
                micVolume = prefs[PreferencesKeys.MIXER_MIC_VOLUME] ?: 1.0f,
                micMuted = prefs[PreferencesKeys.MIXER_MIC_MUTED] ?: false,
                musicVolume = prefs[PreferencesKeys.MIXER_MUSIC_VOLUME] ?: 1.0f,
                musicMuted = prefs[PreferencesKeys.MIXER_MUSIC_MUTED] ?: false,
                masterVolume = prefs[PreferencesKeys.MIXER_MASTER_VOLUME] ?: 1.0f,
                clipProtection = prefs[PreferencesKeys.MIXER_CLIP_PROTECTION] ?: true
            ),
            lastPlaylistId = prefs[PreferencesKeys.LAST_PLAYLIST_ID],
            guestCallApiBaseUrl = prefs[PreferencesKeys.GUEST_CALL_API_BASE_URL]
                ?.takeIf { it.isNotBlank() }
                ?: "https://www.friendchatzone.com/fczcaster/",
            serverProfiles = decodeProfiles(prefs[PreferencesKeys.SERVER_PROFILES_JSON]),
            activeProfileId = prefs[PreferencesKeys.ACTIVE_PROFILE_ID].orEmpty(),
            presenterName = prefs[PreferencesKeys.PRESENTER_NAME].orEmpty(),
            presenterPhotoPath = prefs[PreferencesKeys.PRESENTER_PHOTO_PATH].orEmpty()
        ).also { loaded ->
            // Keep sync cache in lockstep so the next cold start paints the right theme first.
            ThemeAppearanceCache.write(context, loaded.themeMode, loaded.accentColor, loaded.lightTint)
        }
    }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        writeMutex.withLock { write(transform(settings.first())) }
    }

    suspend fun saveSettings(settings: AppSettings) {
        writeMutex.withLock { write(settings) }
    }

    private suspend fun write(settings: AppSettings) {
        ThemeAppearanceCache.write(context, settings.themeMode, settings.accentColor, settings.lightTint)
        context.dataStore.edit { prefs ->
            prefs[PreferencesKeys.THEME_MODE] = settings.themeMode.name
            prefs[PreferencesKeys.ACCENT_COLOR] = settings.accentColor.name
            prefs[PreferencesKeys.LIGHT_TINT] = settings.lightTint.name
            prefs[PreferencesKeys.ANIMATIONS] = settings.animations
            prefs[PreferencesKeys.SERVER_TYPE] = settings.streamConfig.serverType.name
            prefs[PreferencesKeys.HOST] = settings.streamConfig.host
            prefs[PreferencesKeys.PORT] = settings.streamConfig.port
            prefs[PreferencesKeys.MOUNT_POINT] = settings.streamConfig.mountPoint
            prefs[PreferencesKeys.USERNAME] = settings.streamConfig.username
            prefs[PreferencesKeys.PASSWORD] = settings.streamConfig.password
            prefs[PreferencesKeys.SHOUTCAST_STREAM_ID] = settings.streamConfig.shoutcastStreamId
            prefs[PreferencesKeys.SHOUTCAST_DJ_NAME] = settings.streamConfig.shoutcastDjName
            prefs[PreferencesKeys.SHOUTCAST_PUBLIC] = settings.streamConfig.shoutcastPublic
            prefs[PreferencesKeys.STREAM_URL] = settings.streamConfig.streamUrl
            prefs[PreferencesKeys.STREAM_NAME] = settings.streamConfig.streamName
            prefs[PreferencesKeys.STREAM_DESCRIPTION] = settings.streamConfig.streamDescription
            prefs[PreferencesKeys.STREAM_GENRE] = settings.streamConfig.streamGenre
            prefs[PreferencesKeys.BITRATE] = settings.streamConfig.bitrate.kbps
            prefs[PreferencesKeys.SAMPLE_RATE] = settings.streamConfig.sampleRate.hz
            prefs[PreferencesKeys.CHANNELS] = settings.streamConfig.channels.count
            prefs[PreferencesKeys.ENCODER_TYPE] = settings.streamConfig.encoderType.name
            prefs[PreferencesKeys.AUTO_RECONNECT] = settings.streamConfig.autoReconnect
            prefs[PreferencesKeys.BUFFER_SIZE_MS] = settings.streamConfig.bufferSizeMs
            prefs[PreferencesKeys.SHOW_RECORDING_ENABLED] = settings.streamConfig.showRecordingEnabled
            prefs[PreferencesKeys.SHOW_RECORDING_FOLDER_URI] = settings.streamConfig.showRecordingFolderUri
            prefs[PreferencesKeys.RECORDING_FORMAT] = settings.streamConfig.recordingFormat.name
            prefs[PreferencesKeys.USE_TLS] = settings.streamConfig.useTls
            prefs[PreferencesKeys.ICECAST_PROTOCOL] = settings.streamConfig.icecastProtocol.name
            prefs[PreferencesKeys.SEND_TRACK_METADATA] = settings.streamConfig.sendTrackMetadata
            prefs[PreferencesKeys.SETTINGS_SCHEMA] = CURRENT_SCHEMA

            prefs[PreferencesKeys.MIC_ENABLED] = settings.micSettings.enabled
            prefs[PreferencesKeys.MIC_PUSH_TO_TALK] = settings.micSettings.pushToTalk
            prefs[PreferencesKeys.MIC_MUTED] = settings.micSettings.muted
            prefs[PreferencesKeys.MIC_GAIN] = settings.micSettings.gain
            prefs[PreferencesKeys.MIC_NOISE_REDUCTION] = settings.micSettings.noiseReduction
            prefs[PreferencesKeys.MIC_ECHO_CANCELLATION] = settings.micSettings.echoCancellation
            prefs[PreferencesKeys.MIC_AGC] = settings.micSettings.automaticGainControl
            prefs[PreferencesKeys.MIC_DUCK_MUSIC] = settings.micSettings.duckMusicWhenSpeaking
            prefs[PreferencesKeys.MIC_SOURCE_MODE] = settings.micSettings.sourceMode.name
            prefs[PreferencesKeys.MIC_PREFERRED_DEVICE_ID] = settings.micSettings.preferredInputDeviceId
            prefs[PreferencesKeys.MIC_HPF_HZ] = settings.micSettings.highPassHz

            prefs[PreferencesKeys.MUSIC_VOLUME] = settings.musicSettings.volume
            prefs[PreferencesKeys.MUSIC_MUTED] = settings.musicSettings.muted
            prefs[PreferencesKeys.MUSIC_SHUFFLE] = settings.musicSettings.shuffle
            prefs[PreferencesKeys.MUSIC_REPEAT] = settings.musicSettings.repeatMode.name
            prefs[PreferencesKeys.MUSIC_FADE_IN] = settings.musicSettings.fadeInMs
            prefs[PreferencesKeys.MUSIC_FADE_OUT] = settings.musicSettings.fadeOutMs
            prefs[PreferencesKeys.MUSIC_CROSSFADE] = settings.musicSettings.crossfadeMs

            prefs[PreferencesKeys.MIXER_MIC_VOLUME] = settings.mixerLevels.micVolume
            prefs[PreferencesKeys.MIXER_MIC_MUTED] = settings.mixerLevels.micMuted
            prefs[PreferencesKeys.MIXER_MUSIC_VOLUME] = settings.mixerLevels.musicVolume
            prefs[PreferencesKeys.MIXER_MUSIC_MUTED] = settings.mixerLevels.musicMuted
            prefs[PreferencesKeys.MIXER_MASTER_VOLUME] = settings.mixerLevels.masterVolume
            prefs[PreferencesKeys.MIXER_CLIP_PROTECTION] = settings.mixerLevels.clipProtection
            prefs[PreferencesKeys.GUEST_CALL_API_BASE_URL] = settings.guestCallApiBaseUrl
            prefs[PreferencesKeys.SERVER_PROFILES_JSON] = gson.toJson(settings.serverProfiles.map { ProfileJson.from(it) })
            prefs[PreferencesKeys.ACTIVE_PROFILE_ID] = settings.activeProfileId
            prefs[PreferencesKeys.PRESENTER_NAME] = settings.presenterName
            prefs[PreferencesKeys.PRESENTER_PHOTO_PATH] = settings.presenterPhotoPath

            settings.lastPlaylistId?.let { prefs[PreferencesKeys.LAST_PLAYLIST_ID] = it }
        }
    }

    suspend fun saveMusicFolderUri(uri: String?) {
        context.dataStore.edit { prefs ->
            if (uri != null) {
                prefs[PreferencesKeys.MUSIC_FOLDER_URI] = uri
            } else {
                prefs.remove(PreferencesKeys.MUSIC_FOLDER_URI)
            }
        }
    }

    val musicFolderUri: Flow<String?> = context.dataStore.data.map { it[PreferencesKeys.MUSIC_FOLDER_URI] }

    private val gson = Gson()

    private fun decodeProfiles(raw: String?): List<ServerProfile> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val type = object : TypeToken<List<ProfileJson>>() {}.type
            val list: List<ProfileJson>? = gson.fromJson(raw, type)
            list.orEmpty().mapNotNull { it.toModel() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Gson-friendly mirror of [ServerProfile] (nullable fields, enums as strings). */
    private data class ProfileJson(
        @SerializedName("id") val id: String? = null,
        @SerializedName("name") val name: String? = null,
        @SerializedName("serverType") val serverType: String? = null,
        @SerializedName("host") val host: String? = null,
        @SerializedName("port") val port: Int? = null,
        @SerializedName("mountPoint") val mountPoint: String? = null,
        @SerializedName("username") val username: String? = null,
        @SerializedName("password") val password: String? = null,
        @SerializedName("useTls") val useTls: Boolean? = null,
        @SerializedName("icecastProtocol") val icecastProtocol: String? = null,
        @SerializedName("shoutcastStreamId") val shoutcastStreamId: String? = null,
        @SerializedName("shoutcastDjName") val shoutcastDjName: String? = null,
        @SerializedName("shoutcastPublic") val shoutcastPublic: Boolean? = null
    ) {
        fun toModel(): ServerProfile? {
            val pid = id?.takeIf { it.isNotBlank() } ?: return null
            return ServerProfile(
                id = pid,
                name = name?.takeIf { it.isNotBlank() } ?: "Server",
                serverType = ServerType.entries.firstOrNull { it.name == serverType } ?: ServerType.ICECAST,
                host = host.orEmpty(),
                port = port ?: 8000,
                mountPoint = mountPoint ?: "/stream",
                username = username ?: "source",
                password = password.orEmpty(),
                useTls = useTls ?: false,
                icecastProtocol = IcecastProtocol.entries.firstOrNull { it.name == icecastProtocol } ?: IcecastProtocol.AUTO,
                shoutcastStreamId = shoutcastStreamId ?: "1",
                shoutcastDjName = shoutcastDjName.orEmpty(),
                shoutcastPublic = shoutcastPublic ?: false
            )
        }

        companion object {
            fun from(p: ServerProfile) = ProfileJson(
                id = p.id, name = p.name, serverType = p.serverType.name, host = p.host, port = p.port,
                mountPoint = p.mountPoint, username = p.username, password = p.password, useTls = p.useTls,
                icecastProtocol = p.icecastProtocol.name, shoutcastStreamId = p.shoutcastStreamId,
                shoutcastDjName = p.shoutcastDjName, shoutcastPublic = p.shoutcastPublic
            )
        }
    }

    private inline fun <reified T : Enum<T>> enumOr(raw: String?, default: T): T =
        raw?.let { name -> enumValues<T>().firstOrNull { it.name == name } } ?: default

    private companion object {
        const val CURRENT_SCHEMA = 5
    }
}

package com.fczcaster.core.data.preferences

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey

object PreferencesKeys {
    val SERVER_TYPE = stringPreferencesKey("server_type")
    val HOST = stringPreferencesKey("host")
    val PORT = intPreferencesKey("port")
    val MOUNT_POINT = stringPreferencesKey("mount_point")
    val USERNAME = stringPreferencesKey("username")
    val PASSWORD = stringPreferencesKey("password")
    val SHOUTCAST_STREAM_ID = stringPreferencesKey("shoutcast_stream_id")
    val SHOUTCAST_DJ_NAME = stringPreferencesKey("shoutcast_dj_name")
    val SHOUTCAST_PUBLIC = booleanPreferencesKey("shoutcast_public")
    val STREAM_URL = stringPreferencesKey("stream_url")
    val STREAM_NAME = stringPreferencesKey("stream_name")
    val STREAM_DESCRIPTION = stringPreferencesKey("stream_description")
    val STREAM_GENRE = stringPreferencesKey("stream_genre")
    val BITRATE = intPreferencesKey("bitrate")
    val SAMPLE_RATE = intPreferencesKey("sample_rate")
    val CHANNELS = intPreferencesKey("channels")
    val ENCODER_TYPE = stringPreferencesKey("encoder_type")
    val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
    val BUFFER_SIZE_MS = intPreferencesKey("buffer_size_ms")
    val SHOW_RECORDING_ENABLED = booleanPreferencesKey("show_recording_enabled")
    val SHOW_RECORDING_FOLDER_URI = stringPreferencesKey("show_recording_folder_uri")
    val RECORDING_FORMAT = stringPreferencesKey("recording_format")
    val USE_TLS = booleanPreferencesKey("use_tls")
    val ICECAST_PROTOCOL = stringPreferencesKey("icecast_protocol")
    val SEND_TRACK_METADATA = booleanPreferencesKey("send_track_metadata")

    val THEME_MODE = stringPreferencesKey("theme_mode")
    val ACCENT_COLOR = stringPreferencesKey("accent_color")
    val LIGHT_TINT = stringPreferencesKey("light_tint")
    val ANIMATIONS = booleanPreferencesKey("animations")

    val MIC_ENABLED = booleanPreferencesKey("mic_enabled")
    val MIC_PUSH_TO_TALK = booleanPreferencesKey("mic_push_to_talk")
    val MIC_MUTED = booleanPreferencesKey("mic_muted")
    val MIC_GAIN = floatPreferencesKey("mic_gain")
    val MIC_NOISE_REDUCTION = booleanPreferencesKey("mic_noise_reduction")
    val MIC_ECHO_CANCELLATION = booleanPreferencesKey("mic_echo_cancellation")
    val MIC_AGC = booleanPreferencesKey("mic_agc")
    val MIC_DUCK_MUSIC = booleanPreferencesKey("mic_duck_music")
    val MIC_SOURCE_MODE = stringPreferencesKey("mic_source_mode")
    val MIC_PREFERRED_DEVICE_ID = intPreferencesKey("mic_preferred_device_id")
    val MIC_HPF_HZ = intPreferencesKey("mic_hpf_hz")
    /** Bumped when defaults change in a way existing installs must pick up once. */
    val SETTINGS_SCHEMA = intPreferencesKey("settings_schema")

    val MUSIC_VOLUME = floatPreferencesKey("music_volume")
    val MUSIC_MUTED = booleanPreferencesKey("music_muted")
    val MUSIC_SHUFFLE = booleanPreferencesKey("music_shuffle")
    val MUSIC_REPEAT = stringPreferencesKey("music_repeat")
    val MUSIC_FADE_IN = intPreferencesKey("music_fade_in")
    val MUSIC_FADE_OUT = intPreferencesKey("music_fade_out")
    val MUSIC_CROSSFADE = intPreferencesKey("music_crossfade")

    val MIXER_MIC_VOLUME = floatPreferencesKey("mixer_mic_volume")
    val MIXER_MIC_MUTED = booleanPreferencesKey("mixer_mic_muted")
    val MIXER_MUSIC_VOLUME = floatPreferencesKey("mixer_music_volume")
    val MIXER_MUSIC_MUTED = booleanPreferencesKey("mixer_music_muted")
    val MIXER_MASTER_VOLUME = floatPreferencesKey("mixer_master_volume")
    val MIXER_CLIP_PROTECTION = booleanPreferencesKey("mixer_clip_protection")

    val GUEST_CALL_API_BASE_URL = stringPreferencesKey("guest_call_api_base_url")
    val SERVER_PROFILES_JSON = stringPreferencesKey("server_profiles_json")
    val ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")
    val PRESENTER_NAME = stringPreferencesKey("presenter_name")
    val PRESENTER_PHOTO_PATH = stringPreferencesKey("presenter_photo_path")

    val MUSIC_FOLDER_URI = stringPreferencesKey("music_folder_uri")
    val LAST_PLAYLIST_ID = longPreferencesKey("last_playlist_id")
}

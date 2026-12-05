package com.fczcaster.core.data.repository

import com.fczcaster.core.data.preferences.SettingsDataStore
import com.fczcaster.core.domain.repository.SettingsRepository
import com.fczcaster.core.model.AppSettings
import com.fczcaster.core.model.MicSettings
import com.fczcaster.core.model.MixerChannelLevels
import com.fczcaster.core.model.MusicPlayerSettings
import com.fczcaster.core.model.StreamConfig
import com.fczcaster.core.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsRepositoryImpl @Inject constructor(
    private val dataStore: SettingsDataStore
) : SettingsRepository {
    override val settings: Flow<AppSettings> = dataStore.settings
    override val musicFolderUri: Flow<String?> = dataStore.musicFolderUri

    override suspend fun saveSettings(settings: AppSettings) = dataStore.saveSettings(settings)

    override suspend fun updateStreamConfig(config: StreamConfig) {
        dataStore.update { it.copy(streamConfig = config) }
    }

    override suspend fun updateThemeMode(mode: ThemeMode) {
        dataStore.update { it.copy(themeMode = mode) }
    }

    override suspend fun updateMicSettings(settings: MicSettings) {
        dataStore.update { it.copy(micSettings = settings) }
    }

    override suspend fun updateMusicSettings(settings: MusicPlayerSettings) {
        dataStore.update { it.copy(musicSettings = settings) }
    }

    override suspend fun updateMixerLevels(levels: MixerChannelLevels) {
        dataStore.update { it.copy(mixerLevels = levels) }
    }

    override suspend fun updateGuestCallApiBaseUrl(url: String) {
        dataStore.update { it.copy(guestCallApiBaseUrl = url.trim()) }
    }

    override suspend fun saveMusicFolderUri(uri: String?) = dataStore.saveMusicFolderUri(uri)
}

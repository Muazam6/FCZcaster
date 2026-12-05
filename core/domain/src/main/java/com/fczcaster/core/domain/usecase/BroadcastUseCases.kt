package com.fczcaster.core.domain.usecase

import com.fczcaster.core.domain.repository.BroadcastRepository
import com.fczcaster.core.domain.repository.SettingsRepository
import com.fczcaster.core.model.MixerChannelLevels
import com.fczcaster.core.model.StreamConfig
import kotlinx.coroutines.flow.first
import javax.inject.Inject

class ConnectStreamUseCase @Inject constructor(
    private val broadcastRepository: BroadcastRepository,
    private val settingsRepository: SettingsRepository
) {
    suspend operator fun invoke(config: StreamConfig? = null) {
        val streamConfig = config ?: settingsRepository.settings.first().streamConfig
        settingsRepository.updateStreamConfig(streamConfig)
        broadcastRepository.connect(streamConfig)
    }
}

class DisconnectStreamUseCase @Inject constructor(
    private val broadcastRepository: BroadcastRepository
) {
    suspend operator fun invoke() = broadcastRepository.disconnect()
}

class UpdateMixerLevelsUseCase @Inject constructor(
    private val broadcastRepository: BroadcastRepository,
    private val settingsRepository: SettingsRepository
) {
    suspend operator fun invoke(levels: MixerChannelLevels) {
        broadcastRepository.updateMixerLevels(levels)
        settingsRepository.updateMixerLevels(levels)
    }
}

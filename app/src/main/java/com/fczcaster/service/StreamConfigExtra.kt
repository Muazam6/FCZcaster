package com.fczcaster.service

import android.os.Parcelable
import com.fczcaster.core.model.AudioChannels
import com.fczcaster.core.model.AudioEncoderType
import com.fczcaster.core.model.Bitrate
import com.fczcaster.core.model.SampleRate
import com.fczcaster.core.model.ServerType
import com.fczcaster.core.model.StreamConfig
import kotlinx.parcelize.Parcelize

@Parcelize
data class StreamConfigExtra(
    val serverType: String,
    val host: String,
    val port: Int,
    val mountPoint: String,
    val username: String,
    val password: String,
    val shoutcastStreamId: String,
    val shoutcastDjName: String,
    val shoutcastPublic: Boolean,
    val streamName: String,
    val streamDescription: String,
    val streamGenre: String,
    val streamUrl: String,
    val bitrateKbps: Int,
    val sampleRateHz: Int,
    val channelCount: Int,
    val encoderType: String,
    val autoReconnect: Boolean,
    val bufferSizeMs: Int
) : Parcelable {
    fun toModel(): StreamConfig = StreamConfig(
        serverType = ServerType.valueOf(serverType),
        host = host,
        port = port,
        mountPoint = mountPoint,
        username = username,
        password = password,
        shoutcastStreamId = shoutcastStreamId,
        shoutcastDjName = shoutcastDjName,
        shoutcastPublic = shoutcastPublic,
        streamName = streamName,
        streamDescription = streamDescription,
        streamGenre = streamGenre,
        streamUrl = streamUrl,
        bitrate = Bitrate.fromKbps(bitrateKbps),
        sampleRate = SampleRate.fromHz(sampleRateHz),
        channels = if (channelCount == 1) AudioChannels.MONO else AudioChannels.STEREO,
        encoderType = AudioEncoderType.valueOf(encoderType),
        autoReconnect = autoReconnect,
        bufferSizeMs = bufferSizeMs
    )

    companion object {
        fun from(config: StreamConfig) = StreamConfigExtra(
            serverType = config.serverType.name,
            host = config.host,
            port = config.port,
            mountPoint = config.mountPoint,
            username = config.username,
            password = config.password,
            shoutcastStreamId = config.shoutcastStreamId,
            shoutcastDjName = config.shoutcastDjName,
            shoutcastPublic = config.shoutcastPublic,
            streamName = config.streamName,
            streamDescription = config.streamDescription,
            streamGenre = config.streamGenre,
            streamUrl = config.streamUrl,
            bitrateKbps = config.bitrate.kbps,
            sampleRateHz = config.sampleRate.hz,
            channelCount = config.channels.count,
            encoderType = config.encoderType.name,
            autoReconnect = config.autoReconnect,
            bufferSizeMs = config.bufferSizeMs
        )
    }
}

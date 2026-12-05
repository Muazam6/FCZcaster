package com.fczcaster.core.streaming.encoder

import com.fczcaster.core.model.AudioEncoderType
import com.fczcaster.core.model.AudioChannels
import com.fczcaster.core.model.Bitrate
import com.fczcaster.core.model.SampleRate

interface AudioEncoder {
    val mimeType: String
    fun configure(
        sampleRate: SampleRate,
        channels: AudioChannels,
        bitrate: Bitrate,
        encoderType: AudioEncoderType
    )
    fun encode(pcm: ShortArray, length: Int): ByteArray
    fun flush(): ByteArray
    fun release()
}

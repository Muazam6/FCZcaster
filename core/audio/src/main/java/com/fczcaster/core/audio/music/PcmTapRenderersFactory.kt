package com.fczcaster.core.audio.music

import android.content.Context
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink

/**
 * Audio chain:  decoder -> [to 16-bit] -> ChannelMixing(N -> mixer ch) -> Sonic(-> mixer Hz)
 *               -> PcmTap -> AudioTrack (speaker / headphones)
 *
 * WHY (critical bug in the original): PcmTapAudioProcessor copied PCM in the TRACK's native
 * format straight into a mixer ring that assumes the mixer's rate and layout. Nothing converted
 * between them:
 *   - a 48 kHz file (most AAC/M4A, and many downloaded MP3s) on a 44.1 kHz stream plays
 *     8.8% fast and sharp ON AIR, and its ring keeps overflowing (skips)
 *   - a mono file on a stereo stream is read as interleaved L/R pairs: double speed, octave up
 *   - picking 48 kHz or mono in Stream Settings broke every normal 44.1 kHz stereo track
 *
 * Sonic's resampler and ChannelMixingAudioProcessor are Media3's own, so the speaker output and
 * the broadcast tap are both in exactly the mixer format.
 *
 * Changing the broadcast format: call [configureOutput] and then re-prepare the player
 * (MusicPlayerEngine.setBroadcastFormat does this). Processors pick up new parameters on their
 * next configure(), which happens on prepare/track change.
 */
@UnstableApi
class PcmTapRenderersFactory(
    context: Context,
    private val pcmTap: PcmTapAudioProcessor,
    outputSampleRate: Int,
    outputChannels: Int
) : DefaultRenderersFactory(context) {

    private val channelMixer = ChannelMixingAudioProcessor()
    private val resampler = SonicAudioProcessor()

    init {
        setEnableDecoderFallback(true)
        setExtensionRendererMode(EXTENSION_RENDERER_MODE_PREFER)
        configureOutput(outputSampleRate, outputChannels)
    }

    fun configureOutput(sampleRate: Int, channels: Int) {
        // Matrices for the common inputs. Inputs with other counts (e.g. 5.1 AAC) are not
        // handled by ChannelMixingMatrix.create(); add a custom downmix matrix if you need them.
        for (input in 1..2) {
            channelMixer.putChannelMixingMatrix(ChannelMixingMatrix.create(input, channels))
        }
        resampler.setOutputSampleRateHz(sampleRate)
    }

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
    ): AudioSink {
        return DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(false) // keeps the chain 16-bit, which Sonic requires
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioProcessors(arrayOf(channelMixer, resampler, pcmTap))
            .build()
    }
}

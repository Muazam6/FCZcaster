package com.fczcaster.core.audio.dsp

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Block level meter: sample peak, RMS and an inter-sample ("true") peak estimate.
 *
 * True peak is estimated with 4x Catmull-Rom interpolation between samples (per channel, with
 * state carried across blocks). It is not a full ITU-R BS.1770 polyphase meter, but it catches
 * the inter-sample overs that sample-peak meters miss. Those overs are what clip MP3/AAC
 * decoders on listeners' phones even when the meter here never showed red.
 *
 * Peak hold: [heldPeak] holds for [holdMs] then falls at 20 dB/s, so the UI can draw a
 * broadcast-style peak tick without its own timers.
 */
class LevelMeter(
    private val channelCount: Int,
    private val sampleRate: Int,
    private val holdMs: Int = 1500
) {
    private val h0 = FloatArray(channelCount) // x[n-3]
    private val h1 = FloatArray(channelCount) // x[n-2]
    private val h2 = FloatArray(channelCount) // x[n-1]

    var rms: Float = 0f; private set
    var samplePeak: Float = 0f; private set
    var truePeak: Float = 0f; private set
    var heldPeak: Float = 0f; private set
    var overs: Int = 0; private set

    private var holdRemainingFrames = 0

    fun reset() {
        h0.fill(0f); h1.fill(0f); h2.fill(0f)
        rms = 0f; samplePeak = 0f; truePeak = 0f; heldPeak = 0f; overs = 0
        holdRemainingFrames = 0
    }

    /** [buffer] normalized float interleaved. */
    fun measure(buffer: FloatArray, frames: Int) {
        val ch = channelCount
        var sum = 0.0
        var sp = 0f
        var tp = 0f
        var over = 0
        var i = 0
        for (f in 0 until frames) {
            for (c in 0 until ch) {
                val x3 = buffer[i++]
                val a = abs(x3)
                sum += (x3 * x3).toDouble()
                if (a > sp) sp = a
                if (a >= 0.999f) over++
                // Interpolate between x1 (h1) and x2 (h2) using x0..x3 (Catmull-Rom).
                val x0 = h0[c]; val x1 = h1[c]; val x2 = h2[c]
                tp = maxOf(tp, abs(catmull(x0, x1, x2, x3, 0.25f)))
                tp = maxOf(tp, abs(catmull(x0, x1, x2, x3, 0.5f)))
                tp = maxOf(tp, abs(catmull(x0, x1, x2, x3, 0.75f)))
                h0[c] = x1; h1[c] = x2; h2[c] = x3
            }
        }
        val n = frames * ch
        rms = if (n > 0) sqrt(sum / n).toFloat() else 0f
        samplePeak = sp
        truePeak = maxOf(tp, sp)
        overs = over

        if (truePeak >= heldPeak) {
            heldPeak = truePeak
            holdRemainingFrames = sampleRate * holdMs / 1000
        } else if (holdRemainingFrames > 0) {
            holdRemainingFrames -= frames
        } else {
            // 20 dB/s fall = x0.1 per second.
            val perBlock = Math.pow(0.1, frames.toDouble() / sampleRate).toFloat()
            heldPeak = maxOf(truePeak, heldPeak * perBlock)
        }
    }

    private fun catmull(p0: Float, p1: Float, p2: Float, p3: Float, t: Float): Float {
        val t2 = t * t
        val t3 = t2 * t
        return 0.5f * ((2f * p1) + (-p0 + p2) * t +
            (2f * p0 - 5f * p1 + 4f * p2 - p3) * t2 +
            (-p0 + 3f * p1 - 3f * p2 + p3) * t3)
    }
}

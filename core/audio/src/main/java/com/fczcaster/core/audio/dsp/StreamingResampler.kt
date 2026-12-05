package com.fczcaster.core.audio.dsp

/**
 * Stateful interleaved resampler + channel adapter for continuous streams.
 *
 * The originals (AudioMath.resampleInterleaved, GuestCallController.feedHostMicToMixer) resampled
 * every 10 ms chunk in isolation: the fractional phase was thrown away at each chunk edge and the
 * first sample of each chunk was re-anchored. That gives a periodic discontinuity
 * (100 Hz buzz plus rate error), and a fresh ShortArray was allocated per call.
 *
 * Here the phase and the last input frame carry across calls, so output is continuous, and the
 * output buffer is reused.
 *
 * Interpolation is linear. That is fine for the rare fallback case where AudioRecord could not
 * open at the mixer rate. The preferred path is to let AudioFlinger (mic) or Media3 Sonic
 * (music) resample, which this refactor does.
 */
class StreamingResampler(private val inChannels: Int, private val outChannels: Int) {
    private var step = 1.0 // input frames per output frame
    private var pos = 0.0 // read position, relative to frame index -1 == `last`
    private val last = FloatArray(inChannels)
    private val frame0 = FloatArray(inChannels)
    private val frame1 = FloatArray(inChannels)

    var output: ShortArray = ShortArray(0)
        private set

    var isPassthrough: Boolean = true
        private set

    fun configure(inRate: Int, outRate: Int) {
        step = inRate.toDouble() / outRate
        isPassthrough = inRate == outRate && inChannels == outChannels
        reset()
    }

    fun reset() {
        pos = 0.0
        last.fill(0f)
    }

    /**
     * Converts [length] interleaved input samples. Returns the number of output samples
     * written to [output] (valid until the next call).
     */
    fun process(input: ShortArray, length: Int): Int {
        val inFrames = length / inChannels
        if (inFrames <= 0) return 0
        val maxOut = ((inFrames + 2) / step).toInt() + 2
        if (output.size < maxOut * outChannels) output = ShortArray(maxOut * outChannels)

        var o = 0
        var p = pos
        val limit = (inFrames - 1).toDouble()
        while (p < limit) {
            val i0 = kotlin.math.floor(p).toInt() // >= -1
            val frac = (p - i0).toFloat()
            readFrame(input, i0, frame0)
            readFrame(input, i0 + 1, frame1)
            writeFrame(o, frac)
            o += outChannels
            p += step
        }
        pos = p - inFrames
        // New `last` = input frame inFrames-1.
        val base = (inFrames - 1) * inChannels
        for (c in 0 until inChannels) last[c] = input[base + c].toFloat()
        return o
    }

    private fun readFrame(input: ShortArray, index: Int, dst: FloatArray) {
        if (index < 0) {
            System.arraycopy(last, 0, dst, 0, inChannels)
        } else {
            val base = index * inChannels
            for (c in 0 until inChannels) dst[c] = input[base + c].toFloat()
        }
    }

    private fun writeFrame(outIndex: Int, frac: Float) {
        if (outChannels == inChannels) {
            for (c in 0 until outChannels) {
                output[outIndex + c] = clamp(frame0[c] + (frame1[c] - frame0[c]) * frac)
            }
        } else if (inChannels == 1) {
            val s = clamp(frame0[0] + (frame1[0] - frame0[0]) * frac)
            for (c in 0 until outChannels) output[outIndex + c] = s
        } else {
            // Downmix to mono (equal-power would be -3 dB; -6 dB average keeps headroom).
            var a = 0f
            var b = 0f
            for (c in 0 until inChannels) { a += frame0[c]; b += frame1[c] }
            a /= inChannels; b /= inChannels
            val s = clamp(a + (b - a) * frac)
            for (c in 0 until outChannels) output[outIndex + c] = s
        }
    }

    private fun clamp(v: Float): Short =
        v.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
}

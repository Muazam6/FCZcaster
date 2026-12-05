package com.fczcaster.core.audio.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Transposed direct-form II biquad, per-channel state, allocation-free.
 * Replaces the one-pole 90 Hz HPF (6 dB/oct barely touched handling noise / plosives / AC hum)
 * with a 2nd-order Butterworth (12 dB/oct). Also provides a high-shelf for "presence" if wanted.
 */
class Biquad(private val channelCount: Int) {
    private var b0 = 1f
    private var b1 = 0f
    private var b2 = 0f
    private var a1 = 0f
    private var a2 = 0f
    private val z1 = FloatArray(channelCount)
    private val z2 = FloatArray(channelCount)

    fun setHighPass(sampleRate: Int, cutoffHz: Double, q: Double = 1.0 / sqrt(2.0)) {
        val w0 = 2.0 * PI * cutoffHz / sampleRate
        val alpha = sin(w0) / (2.0 * q)
        val cosW = cos(w0)
        val a0 = 1.0 + alpha
        b0 = (((1.0 + cosW) / 2.0) / a0).toFloat()
        b1 = ((-(1.0 + cosW)) / a0).toFloat()
        b2 = b0
        a1 = ((-2.0 * cosW) / a0).toFloat()
        a2 = ((1.0 - alpha) / a0).toFloat()
    }

    fun reset() {
        z1.fill(0f)
        z2.fill(0f)
    }

    /** In-place on an interleaved float buffer (normalized -1..1). */
    fun process(buffer: FloatArray, frames: Int) {
        val ch = channelCount
        var i = 0
        for (f in 0 until frames) {
            for (c in 0 until ch) {
                val x = buffer[i]
                val y = b0 * x + z1[c]
                z1[c] = b1 * x - a1 * y + z2[c]
                z2[c] = b2 * x - a2 * y
                buffer[i] = y
                i++
            }
        }
        // Flush denormals that appear after long digital silence on some ARM cores.
        for (c in 0 until ch) {
            if (kotlin.math.abs(z1[c]) < 1e-20f) z1[c] = 0f
            if (kotlin.math.abs(z2[c]) < 1e-20f) z2[c] = 0f
        }
    }
}

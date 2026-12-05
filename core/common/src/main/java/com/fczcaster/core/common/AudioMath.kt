package com.fczcaster.core.common

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

object AudioMath {
    fun clamp(value: Float, min: Float = 0f, max: Float = 1f): Float =
        value.coerceIn(min, max)

    fun linearToDb(linear: Float): Float {
        if (linear <= 0f) return -96f
        return (20f * log10(linear)).coerceAtLeast(-96f)
    }

    fun calculateRms(samples: ShortArray, length: Int): Float {
        if (length <= 0) return 0f
        var sum = 0.0
        for (i in 0 until length) {
            val normalized = samples[i] / 32768.0
            sum += normalized * normalized
        }
        return sqrt(sum / length).toFloat()
    }

    fun calculatePeak(samples: ShortArray, length: Int): Float {
        if (length <= 0) return 0f
        var peak = 0
        for (i in 0 until length) {
            peak = maxOf(peak, abs(samples[i].toInt()))
        }
        return peak / 32768f
    }

    fun applyGain(sample: Short, gain: Float): Short {
        val scaled = (sample * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
        return scaled.toShort()
    }

    fun softLimit(sample: Float, threshold: Float = 0.95f): Float {
        val absSample = abs(sample)
        if (absSample <= threshold) return sample
        val sign = if (sample >= 0) 1f else -1f
        val excess = absSample - threshold
        return sign * (threshold + excess / (1f + excess * 4f))
    }

    fun mixSamples(a: Short, b: Short): Short {
        val mixed = a.toInt() + b.toInt()
        return mixed.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }

    fun resampleLinear(
        input: ShortArray,
        inputLength: Int,
        inputRate: Int,
        outputRate: Int
    ): ShortArray {
        if (inputRate == outputRate) return input.copyOf(inputLength)
        val ratio = inputRate.toDouble() / outputRate
        val outputLength = (inputLength / ratio).toInt()
        val output = ShortArray(outputLength)
        for (i in 0 until outputLength) {
            val srcIndex = i * ratio
            val index0 = srcIndex.toInt().coerceIn(0, inputLength - 1)
            val index1 = (index0 + 1).coerceAtMost(inputLength - 1)
            val frac = srcIndex - index0
            val sample = input[index0] * (1 - frac) + input[index1] * frac
            output[i] = sample.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return output
    }

    /**
     * Linear resample for interleaved PCM (mono or stereo). Preserves channel pairing
     * so a capture-rate fallback does not pitch-shift or scramble L/R.
     */
    fun resampleInterleaved(
        input: ShortArray,
        inputLength: Int,
        channelCount: Int,
        inputRate: Int,
        outputRate: Int
    ): ShortArray {
        val channels = channelCount.coerceAtLeast(1)
        if (inputRate == outputRate || inputLength < channels) {
            return input.copyOf(inputLength)
        }
        val inFrames = inputLength / channels
        if (inFrames <= 0) return ShortArray(0)
        val outFrames = maxOf(1, ((inFrames.toLong() * outputRate) / inputRate).toInt())
        val output = ShortArray(outFrames * channels)
        val ratio = inputRate.toDouble() / outputRate
        for (frame in 0 until outFrames) {
            val src = frame * ratio
            val i0 = src.toInt().coerceIn(0, inFrames - 1)
            val i1 = (i0 + 1).coerceAtMost(inFrames - 1)
            val frac = (src - i0).toFloat()
            val dst = frame * channels
            val s0 = i0 * channels
            val s1 = i1 * channels
            for (c in 0 until channels) {
                val a = input[s0 + c].toFloat()
                val b = input[s1 + c].toFloat()
                output[dst + c] = (a + (b - a) * frac).toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
            }
        }
        return output
    }
}

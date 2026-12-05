package com.fczcaster.core.audio.dsp

import kotlin.math.exp

/**
 * One-pole gain ramp, advanced once per FRAME (all channels of a frame share one gain).
 *
 * Why: the original mixer read fader / duck / master values once per 20 ms block and applied
 * them as a constant. Every change then becomes a step at a block boundary -> "zipper" noise
 * when dragging faders and audible ticks while ducking ramps (the "shor" DJs reported).
 */
class GainSmoother(private val sampleRate: Int, timeMs: Float = 10f, initial: Float = 1f) {
    private var coef = coefFor(timeMs)
    var current: Float = initial
        private set
    var target: Float = initial
        private set

    fun setTarget(value: Float) {
        target = value
    }

    /** Change ramp speed (e.g. fast duck attack, slow release) without a jump. */
    fun setTarget(value: Float, timeMs: Float) {
        target = value
        coef = coefFor(timeMs)
    }

    fun reset(value: Float) {
        current = value
        target = value
    }

    /** Next per-frame gain. Snaps when within -100 dB of target to stop denormal tails. */
    fun next(): Float {
        val c = target + (current - target) * coef
        current = if (kotlin.math.abs(c - target) < 1e-5f) target else c
        return current
    }

    val isSettled: Boolean get() = current == target

    private fun coefFor(timeMs: Float): Float {
        val frames = (timeMs.coerceAtLeast(0.1f) * 0.001f * sampleRate)
        return exp(-1.0 / frames).toFloat()
    }
}

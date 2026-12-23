package com.fczcaster.feature.dashboard.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * One clock for everything that moves for as long as a show lasts (sound ring, red waves, playing
 * bars, landscape). They all change in the same frame, about 30 times a second, so the phone draws
 * 30 pictures a second instead of 60 to 120. Full speed only while a finger spins the ring.
 * With nothing moving, or the app in the background, it stops completely.
 */
@Stable
class FczTicker {
    /** Time of the last beat. Read it while drawing. */
    val nanos = mutableLongStateOf(0L)

    internal val users = mutableIntStateOf(0)
    private val steps = ArrayList<(Long) -> Boolean>()

    /** [step] runs right before each beat; it returns true to ask for full speed. */
    internal fun add(step: (Long) -> Boolean) {
        steps.add(step)
        users.intValue++
    }

    internal fun remove(step: (Long) -> Boolean) {
        if (steps.remove(step)) users.intValue--
    }

    internal suspend fun run() {
        snapshotFlow { users.intValue > 0 }.distinctUntilChanged().collectLatest { needed ->
            while (needed) {
                var fast = false
                withFrameNanos { now ->
                    for (i in steps.indices) if (steps[i](now)) fast = true
                    nanos.longValue = now
                }
                // The next screen refresh after this pause lands about 33 ms after the last one.
                if (!fast) delay(27)
            }
        }
    }

    /** Position 0..1 inside a loop of [periodMs]. */
    fun loop(periodMs: Int, offset: Float = 0f): Float {
        val period = periodMs * 1_000_000L
        return ((nanos.longValue % period).toFloat() / period + offset) % 1f
    }
}

val LocalFczTicker = staticCompositionLocalOf { FczTicker() }

/** Created once by the app theme. */
@Composable
fun rememberFczTicker(): FczTicker {
    val ticker = remember { FczTicker() }
    LaunchedEffect(ticker) { ticker.run() }
    return ticker
}

/** Keeps the shared clock running while this is on screen, for simple loops. */
@Composable
fun fczTicking(): FczTicker {
    val ticker = LocalFczTicker.current
    DisposableEffect(ticker) {
        val step: (Long) -> Boolean = { false }
        ticker.add(step)
        onDispose { ticker.remove(step) }
    }
    return ticker
}

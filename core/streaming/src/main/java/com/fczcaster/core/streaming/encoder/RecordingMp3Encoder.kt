package com.fczcaster.core.streaming.encoder

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * MP3 encoder for show recordings, written in plain Kotlin.
 *
 * Why not LAME: the LAME library in this app keeps ONE encoder for the whole process (see
 * [Mp3Encoder]). A second one for the recording would take it away from the live stream and
 * silence the station. This class shares nothing with the stream.
 *
 * MPEG-1 Layer III, 44.1 / 48 kHz, mono or stereo (left/right or mid/side per frame), constant
 * bitrate. Every frame stands alone (no bit reservoir), so a recording cut short by a dead battery
 * plays to its last frame. Not thread-safe: use it from the recorder thread only.
 */
class RecordingMp3Encoder(sampleRateHz: Int, private val channels: Int, private val kbps: Int) {
    private val rateIndex = if (sampleRateHz == 48000) 1 else 0
    private val sampleRate = if (rateIndex == 1) 48000 else 44100
    private val bitrateIndex = BITRATES.indexOf(kbps).also { require(it > 0) { "Unsupported MP3 bitrate $kbps" } }
    private val sfb = if (rateIndex == 1) SFB_48 else SFB_44
    private val sideBytes = if (channels == 1) 17 else 32
    /** Lines above this are left out: their bits are worth more lower down. */
    private val topLine = min(576, ((if (kbps / channels >= 80) 19_000 else if (kbps / channels >= 56) 16_500 else 14_000) / (sampleRate / 1152.0)).toInt() and 1.inv())

    private val pcm = Array(channels) { FloatArray(FRAME) }
    private var pcmFill = 0
    private val fifo = Array(channels) { FloatArray(1024) }
    private var fifoPos = 512
    private val prevSub = Array(channels) { FloatArray(576) } // [band * 18 + slot]
    private val curSub = Array(channels) { FloatArray(576) }
    private val xr = Array(2) { Array(channels) { FloatArray(576) } }
    private val gran = Array(2) { Array(channels) { Granule() } }
    private var padAcc = 0

    private class Granule {
        val ix = IntArray(576)
        val sf = IntArray(22)
        var gain = 0; var sfComp = 0; var bigValues = 0; var count1End = 0; var count1Table = 0
        val table = IntArray(3); var region0 = 0; var region1 = 0; var r1 = 0; var r2 = 0
        var bits = 0 // scalefactors + spectrum
        fun copyFrom(o: Granule) {
            o.ix.copyInto(ix); o.sf.copyInto(sf); o.table.copyInto(table)
            gain = o.gain; sfComp = o.sfComp; bigValues = o.bigValues; count1End = o.count1End; count1Table = o.count1Table
            region0 = o.region0; region1 = o.region1; r1 = o.r1; r2 = o.r2; bits = o.bits
        }
    }

    // ------------------------------------------------------------------ output bits

    private var out = ByteArray(16 * 1024)
    private var outLen = 0
    private var acc = 0L
    private var accBits = 0

    private fun put(value: Int, n: Int) {
        if (n == 0) return
        acc = (acc shl n) or (value.toLong() and ((1L shl n) - 1))
        accBits += n
        while (accBits >= 8) {
            accBits -= 8
            if (outLen == out.size) out = out.copyOf(out.size * 2)
            out[outLen++] = (acc shr accBits).toByte()
        }
    }

    // ------------------------------------------------------------------ public

    /** Interleaved 16-bit PCM in, whole MP3 frames out (often empty: a frame is 1152 samples). */
    fun encode(input: ShortArray, length: Int): ByteArray {
        outLen = 0
        val n = length / channels
        for (i in 0 until n) {
            for (c in 0 until channels) pcm[c][pcmFill] = input[i * channels + c] / 32768f
            if (++pcmFill == FRAME) { encodeFrame(); pcmFill = 0 }
        }
        return out.copyOf(outLen)
    }

    /** Pushes the last samples out with silence behind them. */
    fun finish(): ByteArray = encode(ShortArray((2 * FRAME - pcmFill) * channels), (2 * FRAME - pcmFill) * channels)

    // ------------------------------------------------------------------ one frame

    private fun encodeFrame() {
        for (g in 0..1) analyse(g)
        var ms = false
        if (channels == 2) {
            var side = 0.0; var mid = 0.0; var left = 0.0; var right = 0.0
            for (g in 0..1) for (i in 0 until topLine) {
                val l = xr[g][0][i]; val r = xr[g][1][i]
                mid += abs(l + r); side += abs(l - r); left += abs(l); right += abs(r)
            }
            // Fewer bits as mid/side? (sum of magnitudes tracks the Huffman cost)
            ms = (mid + side) * 0.7071 < (left + right) * 0.93
            if (ms) for (g in 0..1) for (i in 0 until 576) {
                val l = xr[g][0][i]; val r = xr[g][1][i]
                xr[g][0][i] = (l + r) * SQRT_HALF; xr[g][1][i] = (l - r) * SQRT_HALF
            }
        }

        padAcc += 144_000 * kbps % sampleRate
        val pad = if (padAcc >= sampleRate) { padAcc -= sampleRate; 1 } else 0
        val frameBytes = 144_000 * kbps / sampleRate + pad
        val budget = (frameBytes - 4 - sideBytes) * 8

        // Share the frame by how much each part needs, then hand on what is left over.
        val parts = 2 * channels
        var needSum = 0f
        for (g in 0..1) for (c in 0 until channels) { need[g * channels + c] = demand(g, c); needSum += need[g * channels + c] }
        var left = budget; var needLeft = needSum
        for (g in 0..1) for (c in 0 until channels) {
            val k = g * channels + c
            val after = parts - 1 - k
            val share = if (after == 0) left else {
                val fair = left / (after + 1)
                (if (needLeft > 0f) (left * (need[k] / needLeft)).toInt() else fair).coerceIn(fair * 2 / 5, max(fair, left - after * fair / 2))
            }
            quantise(g, c, min(min(share, left), 4095))
            left -= gran[g][c].bits
            needLeft -= need[k]
        }

        val start = outLen
        put(0x7FF, 11); put(3, 2); put(1, 2); put(1, 1)
        put(bitrateIndex, 4); put(rateIndex, 2); put(pad, 1); put(0, 1)
        put(if (channels == 1) 3 else 1, 2); put(if (ms) 2 else 0, 2); put(0, 1); put(1, 1); put(0, 2)
        put(0, 9); put(0, if (channels == 1) 5 else 3)
        for (c in 0 until channels) put(0, 4)
        for (g in 0..1) for (c in 0 until channels) {
            val gr = gran[g][c]
            put(gr.bits, 12); put(gr.bigValues, 9); put(gr.gain, 8); put(gr.sfComp, 4); put(0, 1)
            for (t in gr.table) put(t, 5)
            put(gr.region0, 4); put(gr.region1, 3); put(0, 1); put(0, 1); put(gr.count1Table, 1)
        }
        for (g in 0..1) for (c in 0 until channels) writeSpectrum(gran[g][c], xr[g][c])
        if (accBits > 0) put(0, 8 - accBits)
        while (outLen - start < frameBytes) put(0, 8)
        check(outLen - start == frameBytes) { "MP3 frame overflow" }
    }

    private val need = FloatArray(4)

    // ------------------------------------------------------------------ filterbank + MDCT

    private val y = FloatArray(64)
    private val mdctIn = FloatArray(36)

    private fun analyse(g: Int) {
        val base = g * 576
        val savedPos = fifoPos
        for (c in 0 until channels) {
            fifoPos = savedPos
            val x = fifo[c]; val sub = curSub[c]; val prev = prevSub[c]; val res = xr[g][c]
            for (slot in 0 until 18) {
                // x[fifoPos] is the newest sample; the buffer slides down and wraps by copying.
                if (fifoPos < 32) { x.copyInto(x, 1024 - 480, fifoPos, fifoPos + 480); fifoPos = 1024 - 480 }
                fifoPos -= 32
                val from = base + slot * 32
                for (i in 0 until 32) x[fifoPos + 31 - i] = pcm[c][from + i]
                for (i in 0 until 64) {
                    var s = 0f
                    var k = i
                    while (k < 512) { s += WINDOW[k] * x[fifoPos + k]; k += 64 }
                    y[i] = s
                }
                for (b in 0 until 32) {
                    val row = b * 33
                    // cos((2b+1)(i-16)pi/64) is even around i = 16 and odd around i = 48
                    var s = y[16]
                    for (j in 1..16) s += COS_BANK[row + j] * (y[16 + j] + y[16 - j])
                    for (j in 17..31) s += COS_BANK[row + j] * (y[16 + j] - y[80 - j])
                    sub[b * 18 + slot] = if (b and 1 == 1 && slot and 1 == 1) -s else s
                }
            }
            for (b in 0 until 32) {
                val o = b * 18
                for (i in 0 until 18) { mdctIn[i] = prev[o + i] * LONG_WIN[i]; mdctIn[i + 18] = sub[o + i] * LONG_WIN[i + 18] }
                for (m in 0 until 18) {
                    var s = 0f
                    val row = m * 36
                    for (i in 0 until 36) s += mdctIn[i] * COS_MDCT[row + i]
                    res[o + m] = s
                }
                if (b > 0) for (k in 0 until 8) {
                    val up = res[o - 1 - k]; val lo = res[o + k]
                    res[o - 1 - k] = up * ALIAS_CS[k] + lo * ALIAS_CA[k]
                    res[o + k] = lo * ALIAS_CS[k] - up * ALIAS_CA[k]
                }
            }
            sub.copyInto(prev)
        }
    }

    // ------------------------------------------------------------------ how much noise is allowed

    private val allowed = Array(4) { FloatArray(22) }
    private val energy = FloatArray(22)

    /** Fills the allowed noise per band; returns the rough number of bits this part needs. */
    private fun demand(g: Int, c: Int): Float {
        val x = xr[g][c]; val thr = allowed[g * channels + c]
        for (b in 0 until 22) {
            var e = 0f
            for (i in sfb[b] until min(sfb[b + 1], topLine)) e += x[i] * x[i]
            energy[b] = e
        }
        var bits = 0f
        for (b in 0 until 22) {
            val width = sfb[b + 1] - sfb[b]
            // Loud bands hide noise in their neighbours, more upwards than downwards.
            var m = energy[b]
            if (b > 0) m = max(m, energy[b - 1] * 0.05f)
            if (b > 1) m = max(m, energy[b - 2] * 0.004f)
            if (b < 21) m = max(m, energy[b + 1] * 0.006f)
            thr[b] = max(m * MASK[b], width * HEARING_FLOOR)
            if (energy[b] > thr[b]) bits += width * ln(energy[b] / thr[b])
        }
        return bits
    }

    // ------------------------------------------------------------------ quantiser

    private val x34 = FloatArray(576)
    private val work = Granule()

    private fun quantise(g: Int, c: Int, budget: Int) {
        val x = xr[g][c]; val best = gran[g][c]; val thr = allowed[g * channels + c]
        var peak = 0f
        for (i in 0 until 576) {
            val a = if (i < topLine) abs(x[i]) else 0f
            x34[i] = sqrt(a * sqrt(a)); peak = max(peak, x34[i])
        }
        work.sf.fill(0); work.sfComp = 0
        if (peak < 1e-7f) {
            work.gain = 210; work.ix.fill(0); countBits(work); best.copyFrom(work)
            return
        }
        var bestCost = Float.MAX_VALUE
        for (round in 0 until MAX_ROUNDS) {
            val comp = scalefactorChoice(work.sf)
            if (comp < 0) break
            work.sfComp = comp
            val sfBits = 11 * SLEN1[comp] + 10 * SLEN2[comp]
            // The smallest gain (finest steps) that fits the budget.
            var lo = 0; var hi = 255
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (fill(work, mid, peak) && countBits(work) + sfBits <= budget) hi = mid else lo = mid + 1
            }
            if (!fill(work, lo, peak)) break
            work.gain = lo
            work.bits = countBits(work) + sfBits
            if (work.bits > budget) break

            var cost = 0f; var over = 0
            for (b in 0 until 22) {
                val to = min(sfb[b + 1], topLine)
                if (sfb[b] >= to) { noisy[b] = false; continue }
                val step = STEP[work.gain] * SF_DOWN[work.sf[b]]
                var noise = 0f
                for (i in sfb[b] until to) {
                    val d = abs(x[i]) - POW43[work.ix[i]] * step
                    noise += d * d
                }
                noisy[b] = noise > thr[b]
                if (noisy[b]) { over++; cost += ln(noise / thr[b]) * (if (b == 21) 0.5f else 1f) }
            }
            if (cost < bestCost) { bestCost = cost; best.copyFrom(work) }
            if (over == 0) break
            var raised = 0
            for (b in 0 until 21) if (noisy[b]) { work.sf[b]++; raised++ }
            if (raised == 0 || (0 until 21).all { work.sf[it] > 0 }) break
        }
        if (bestCost == Float.MAX_VALUE) { // cannot happen with a sane budget; stay valid anyway
            work.sf.fill(0); work.sfComp = 0; work.ix.fill(0); work.gain = 210; countBits(work); best.copyFrom(work)
        }
    }

    private val noisy = BooleanArray(22)

    /** Quantises everything with this gain. False when a value would be too big to write. */
    private fun fill(gr: Granule, gain: Int, peak: Float): Boolean {
        val scale = INV_STEP34[gain]
        if (peak * scale * SF_UP34[gr.sf.max()] > 8190f) return false
        val ix = gr.ix
        for (b in 0 until 22) {
            val m = scale * SF_UP34[gr.sf[b]]
            for (i in sfb[b] until sfb[b + 1]) ix[i] = (x34[i] * m + 0.4054f).toInt()
        }
        return true
    }

    private fun scalefactorChoice(sf: IntArray): Int {
        var a = 0; var b = 0
        for (i in 0 until 11) a = max(a, sf[i])
        for (i in 11 until 21) b = max(b, sf[i])
        var best = -1; var bits = Int.MAX_VALUE
        for (k in 0 until 16) if (a < (1 shl SLEN1[k]) && b < (1 shl SLEN2[k])) {
            val n = 11 * SLEN1[k] + 10 * SLEN2[k]
            if (n < bits) { bits = n; best = k }
        }
        return best
    }

    /** Splits the spectrum into regions, picks code tables, returns the bits (without scalefactors). */
    private fun countBits(gr: Granule): Int {
        val ix = gr.ix
        var end = 576
        while (end > 1 && ix[end - 1] == 0 && ix[end - 2] == 0) end -= 2
        var a = 0; var b = 0; var big = end
        while (big > 3 && ix[big - 1] <= 1 && ix[big - 2] <= 1 && ix[big - 3] <= 1 && ix[big - 4] <= 1) {
            val p = ix[big - 4] * 8 + ix[big - 3] * 4 + ix[big - 2] * 2 + ix[big - 1]
            a += QUAD_A_LEN[p]; b += 4 + ones(p)
            big -= 4
        }
        gr.count1End = end; gr.bigValues = big / 2
        gr.count1Table = if (b < a) 1 else 0
        var bits = min(a, b)
        gr.table.fill(0); gr.region0 = 0; gr.region1 = 0; gr.r1 = 0; gr.r2 = 0
        if (big > 0) {
            var last = 0
            while (last < 22 && sfb[last] < big) last++ // bands the big values reach into
            gr.region0 = REGION0[last]; gr.region1 = REGION1[last]
            gr.r1 = min(sfb[gr.region0 + 1], big)
            gr.r2 = min(sfb[gr.region0 + gr.region1 + 2], big)
            bits += pickTable(gr, 0, 0, gr.r1) + pickTable(gr, 1, gr.r1, gr.r2) + pickTable(gr, 2, gr.r2, big)
        }
        gr.bits = bits
        return bits
    }

    private fun ones(p: Int) = Integer.bitCount(p)

    private fun pickTable(gr: Granule, region: Int, from: Int, to: Int): Int {
        if (from >= to) { gr.table[region] = 0; return 0 }
        val ix = gr.ix
        var top = 0
        for (i in from until to) if (ix[i] > top) top = ix[i]
        if (top == 0) { gr.table[region] = 0; return 0 }
        if (top <= 15) {
            var best = Int.MAX_VALUE
            for (t in CANDIDATES[top]) {
                val h = TABLES[t]!!
                var s = 0; var i = from
                while (i < to) { s += h.cost[ix[i] * h.size + ix[i + 1]]; i += 2 }
                if (s < best) { best = s; gr.table[region] = t }
            }
            return best
        }
        var t1 = 16; while (LINBITS[t1] < 13 && top - 15 >= (1 shl LINBITS[t1])) t1++
        var t2 = 24; while (LINBITS[t2] < 13 && top - 15 >= (1 shl LINBITS[t2])) t2++
        val h1 = TABLES[16]!!; val h2 = TABLES[24]!!
        var s1 = 0; var s2 = 0; var esc = 0; var i = from
        while (i < to) {
            var p = ix[i]; var q = ix[i + 1]
            if (p > 14) { p = 15; esc++ }
            if (q > 14) { q = 15; esc++ }
            s1 += h1.cost[p * 16 + q]; s2 += h2.cost[p * 16 + q]
            i += 2
        }
        s1 += esc * LINBITS[t1]; s2 += esc * LINBITS[t2]
        gr.table[region] = if (s2 < s1) t2 else t1
        return min(s1, s2)
    }

    private fun writeSpectrum(gr: Granule, x: FloatArray) {
        for (b in 0 until 11) put(gr.sf[b], SLEN1[gr.sfComp])
        for (b in 11 until 21) put(gr.sf[b], SLEN2[gr.sfComp])
        val ix = gr.ix
        val big = gr.bigValues * 2
        var i = 0
        while (i < big) {
            val t = gr.table[if (i < gr.r1) 0 else if (i < gr.r2) 1 else 2]
            if (t != 0) {
                val h = TABLES[if (t >= 24) 24 else if (t >= 16) 16 else t]!!
                val lin = LINBITS[t]
                val p = if (lin > 0) min(ix[i], 15) else ix[i]
                val q = if (lin > 0) min(ix[i + 1], 15) else ix[i + 1]
                val k = p * h.size + q
                put(h.code[k], h.len[k])
                if (lin > 0 && p == 15) put(ix[i] - 15, lin)
                if (p != 0) put(if (x[i] < 0f) 1 else 0, 1)
                if (lin > 0 && q == 15) put(ix[i + 1] - 15, lin)
                if (q != 0) put(if (x[i + 1] < 0f) 1 else 0, 1)
            }
            i += 2
        }
        while (i < gr.count1End) {
            val p = ix[i] * 8 + ix[i + 1] * 4 + ix[i + 2] * 2 + ix[i + 3]
            if (gr.count1Table == 1) put(15 - p, 4) else put(QUAD_A_CODE[p], QUAD_A_LEN[p] - ones(p))
            for (k in i until i + 4) if (ix[k] != 0) put(if (x[k] < 0f) 1 else 0, 1)
            i += 4
        }
    }

    // ------------------------------------------------------------------ tables (ISO 11172-3)

    private class Huff(val size: Int, lens: String, codes: String) {
        val len = parse(lens, 36)
        val code = parse(codes, 36)
        /** Code length plus the sign bits. */
        val cost = IntArray(len.size) { len[it] + (if (it / size > 0) 1 else 0) + (if (it % size > 0) 1 else 0) }
    }

    companion object {
        const val FRAME = 1152
        private const val MAX_ROUNDS = 10
        private const val SQRT_HALF = 0.70710677f
        private const val HEARING_FLOOR = 1e-11f
        private val BITRATES = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
        private val SFB_44 = intArrayOf(0, 4, 8, 12, 16, 20, 24, 30, 36, 44, 52, 62, 74, 90, 110, 134, 162, 196, 238, 288, 342, 418, 576)
        private val SFB_48 = intArrayOf(0, 4, 8, 12, 16, 20, 24, 30, 36, 42, 50, 60, 72, 88, 106, 128, 156, 190, 230, 276, 330, 384, 576)
        private val SLEN1 = intArrayOf(0, 0, 0, 0, 3, 1, 1, 1, 2, 2, 2, 3, 3, 3, 4, 4)
        private val SLEN2 = intArrayOf(0, 1, 2, 3, 0, 1, 2, 3, 1, 2, 3, 1, 2, 3, 2, 3)
        private val REGION0 = intArrayOf(0, 0, 0, 0, 0, 0, 1, 1, 1, 2, 2, 2, 3, 3, 3, 4, 4, 4, 5, 5, 5, 6, 6)
        private val REGION1 = intArrayOf(0, 0, 0, 0, 0, 1, 1, 1, 2, 2, 3, 3, 4, 4, 4, 5, 5, 6, 6, 6, 7, 7, 7)
        private val LINBITS = IntArray(16) + intArrayOf(1, 2, 3, 4, 6, 8, 10, 13, 4, 5, 6, 7, 8, 9, 11, 13)
        private val CANDIDATES = Array(16) { top ->
            when {
                top <= 1 -> intArrayOf(1)
                top <= 2 -> intArrayOf(2, 3)
                top <= 3 -> intArrayOf(5, 6)
                top <= 5 -> intArrayOf(7, 8, 9)
                top <= 7 -> intArrayOf(10, 11, 12)
                else -> intArrayOf(13, 15)
            }
        }
        private val QUAD_A_LEN = intArrayOf(1, 5, 5, 7, 5, 8, 7, 9, 5, 7, 7, 9, 7, 9, 9, 10) // with signs
        private val QUAD_A_CODE = intArrayOf(1, 5, 4, 5, 6, 5, 4, 4, 7, 3, 6, 0, 7, 2, 3, 1)

        /** Allowed noise against the band's own energy: strict low down, looser at the top. */
        private val MASK = FloatArray(22) { b -> 10f.pow(-(2.3f - 1.3f * b / 21f)) }

        private val POW43 = FloatArray(8208) { it.toDouble().pow(4.0 / 3.0).toFloat() }
        private val STEP = FloatArray(256) { 2.0.pow((it - 210) / 4.0).toFloat() }
        private val INV_STEP34 = FloatArray(256) { 2.0.pow(-(it - 210) * 3.0 / 16.0).toFloat() }
        private val SF_DOWN = FloatArray(17) { 2.0.pow(-it / 2.0).toFloat() }
        private val SF_UP34 = FloatArray(17) { 2.0.pow(it * 3.0 / 8.0).toFloat() }

        private val COS_BANK = FloatArray(32 * 33) { cos((2 * (it / 33) + 1) * (it % 33) * PI / 64).toFloat() }
        private val LONG_WIN = FloatArray(36) { sin(PI / 36 * (it + 0.5)).toFloat() }
        private val COS_MDCT = FloatArray(18 * 36) {
            (cos(PI / 72 * (2 * (it % 36) + 19) * (2 * (it / 36) + 1)) / 9).toFloat()
        }
        private val ALIAS = doubleArrayOf(-0.6, -0.535, -0.33, -0.185, -0.095, -0.041, -0.0142, -0.0037)
        private val ALIAS_CS = FloatArray(8) { (1 / sqrt(1 + ALIAS[it] * ALIAS[it])).toFloat() }
        private val ALIAS_CA = FloatArray(8) { (ALIAS[it] / sqrt(1 + ALIAS[it] * ALIAS[it])).toFloat() }

        private fun parse(s: String, radix: Int): IntArray = s.trim().split(' ').map { it.toInt(radix) }.toIntArray()

        /** First half of the symmetric 512-tap filter, in units of 1/65536 (synthesis scale). */
        private val WINDOW: FloatArray = run {
            val half = parse(
        "0 -1 -1 -1 -1 -1 -1 -2 -2 -2 -2 -3 -3 -4 -4 -5 -5 -6 -7 -7 -8 -9 -10 -11 -13 -14 -16 -17 -19 -21 -24 " +
        "-26 -29 -31 -35 -38 -41 -45 -49 -53 -58 -63 -68 -73 -79 -85 -91 -97 -104 -111 -117 -125 -132 -139 " +
        "-147 -154 -161 -169 -176 -183 -190 -196 -202 -208 213 218 222 225 227 228 228 227 224 221 215 208 " +
        "200 189 177 163 146 127 106 83 57 29 -2 -36 -72 -111 -153 -197 -244 -294 -347 -401 -459 -519 -581 " +
        "-645 -711 -779 -848 -919 -991 -1064 -1137 -1210 -1283 -1356 -1428 -1498 -1567 -1634 -1698 -1759 " +
        "-1817 -1870 -1919 -1962 -2001 -2032 -2057 -2075 -2085 -2087 -2080 -2063 2037 2000 1952 1893 1822 " +
        "1739 1644 1535 1414 1280 1131 970 794 605 402 185 -45 -288 -545 -814 -1095 -1388 -1692 -2006 -2330 " +
        "-2663 -3004 -3351 -3705 -4063 -4425 -4788 -5153 -5517 -5879 -6237 -6589 -6935 -7271 -7597 -7910 " +
        "-8209 -8491 -8755 -8998 -9219 -9416 -9585 -9727 -9838 -9916 -9959 -9966 -9935 -9863 -9750 -9592 " +
        "-9389 -9139 -8840 -8492 -8092 -7640 -7134 6574 5959 5288 4561 3776 2935 2037 1082 70 -998 -2122 " +
        "-3300 -4533 -5818 -7154 -8540 -9975 -11455 -12980 -14548 -16155 -17799 -19478 -21189 -22929 -24694 " +
        "-26482 -28289 -30112 -31947 -33791 -35640 -37489 -39336 -41176 -43006 -44821 -46617 -48390 -50137 " +
        "-51853 -53534 -55178 -56778 -58333 -59838 -61289 -62684 -64019 -65290 -66494 -67629 -68692 -69679 " +
        "-70590 -71420 -72169 -72835 -73415 -73908 -74313 -74630 -74856 -74992 75038 ", 10)
            fun sign(i: Int) = if ((i / 64) and 1 == 1) -1f else 1f
            FloatArray(512) { i ->
                val j = if (i <= 256) i else 512 - i
                half[j] / 65536f / 32f * sign(i) * sign(j)
            }
        }

        private val TABLES: Array<Huff?> = arrayOfNulls<Huff>(25).also { t ->
            val ids = intArrayOf(1, 2, 3, 5, 6, 7, 8, 9, 10, 11, 12, 13, 15, 16, 24)
            huffTables().forEachIndexed { i, h -> t[ids[i]] = h }
        }

        private fun huffTables() = listOf(
        Huff(2, /* table 1 */
        "1 3 2 3 ",
        "1 1 1 0 "),
        Huff(3, /* table 2 */
        "1 3 6 3 3 5 5 5 6 ",
        "1 2 1 3 1 1 3 2 0 "),
        Huff(3, /* table 3 */
        "2 2 6 3 2 5 5 5 6 ",
        "3 2 1 1 1 1 3 2 0 "),
        Huff(4, /* table 5 */
        "1 3 6 7 3 3 6 7 6 6 7 8 7 6 7 8 ",
        "1 2 6 5 3 1 4 4 7 5 7 1 6 1 1 0 "),
        Huff(4, /* table 6 */
        "3 3 5 7 3 2 4 5 4 4 5 6 6 5 6 7 ",
        "7 3 5 1 6 2 3 2 5 4 4 1 3 3 2 0 "),
        Huff(6, /* table 7 */
        "1 3 6 8 8 9 3 4 6 7 7 8 6 5 7 8 8 9 7 7 8 9 9 9 7 7 8 9 9 a 8 8 9 a a a ",
        "1 2 a j g a 3 3 7 a 5 3 b 4 d h 8 4 c b i f b 2 7 6 9 e 3 1 6 4 5 3 2 0 "),
        Huff(6, /* table 8 */
        "2 3 6 8 8 9 3 2 4 8 8 8 6 4 6 8 8 9 8 8 8 9 9 a 8 7 8 9 a a 9 8 9 9 b b ",
        "3 4 6 i c 5 5 1 2 g 9 3 7 3 5 e 7 3 j h f d a 4 d 5 8 b 5 1 c 4 4 1 1 0 "),
        Huff(6, /* table 9 */
        "3 3 5 6 8 9 3 3 4 5 6 8 4 4 5 6 7 8 6 5 6 7 7 8 7 6 7 7 8 9 8 7 8 8 9 9 ",
        "7 5 9 e f 7 6 4 5 5 6 7 7 6 8 8 8 5 f 6 9 a 5 1 b 7 9 6 4 1 e 4 6 2 6 0 "),
        Huff(8, /* table 10 */
        "1 3 6 8 9 9 9 a 3 4 6 7 8 9 8 8 6 6 7 8 9 a 9 9 7 7 8 9 a a 9 a 8 8 9 a a a a a 9 9 a a b b a b 8 8 9 a a a b " +
        "b 9 8 9 a a b b b ",
        "1 2 a n z u c h 3 3 8 c i l c 7 b 9 f l w 14 j 6 e d m y 1a n i 7 k j x 1b r m 9 3 v m 15 q l k 5 3 e d a b g " +
        "6 5 1 9 8 7 8 4 4 2 0 "),
        Huff(8, /* table 11 */
        "2 3 5 7 8 9 8 9 3 3 4 6 8 8 7 8 5 5 6 7 8 9 8 8 7 6 7 9 8 a 8 9 8 8 8 9 9 a 9 a 8 8 9 a a b a b 8 7 7 8 9 a a " +
        "a 8 7 8 9 a a a a ",
        "3 4 a o y x l f 5 3 4 a w h b a b 7 d i u v k 5 p b j 1n r i c 5 z x v 1m u g 7 5 s q w j h f 8 e e c 9 d e 9 " +
        "4 1 b 4 6 6 6 3 2 0 "),
        Huff(8, /* table 12 */
        "4 3 5 7 8 9 9 9 3 3 4 5 7 7 8 8 5 4 5 6 7 8 7 8 6 5 6 6 7 8 8 8 7 6 7 7 8 8 8 9 8 7 8 8 8 9 8 9 8 7 7 8 8 9 9 " +
        "a 9 8 8 9 9 9 9 a ",
        "9 6 g x 15 13 12 q 7 5 6 9 n g q b h 7 b e l u a 7 h a f c i s e 5 w d m j i g 9 5 14 h v t h d 4 2 r c b f a " +
        "7 4 1 r c 8 c 6 3 1 0 "),
        Huff(16, /* table 13 */
        "1 4 6 7 8 9 9 a 9 a b b c c d d 3 4 6 7 8 8 9 9 9 9 a a b c c c 6 6 7 8 9 9 a a 9 a a b b c d d 7 7 8 9 9 a a " +
        "a a b b b b c d d 8 7 9 9 a a b b a b b c c d d e 9 8 9 a a a b b b b c b d d e e 9 9 a a b b b b b c c c d d " +
        "e e a 9 a b b b c c c c d d d e g g 9 8 9 a a b b c c c c d d e f f a 9 a a b b b d c d d e e e g f a a a b b " +
        "c c d c d e d e f g h b a a b c c c c d d d e f f f g b b b c c d c d e e f f f g g g c b c d d d e e e e e f " +
        "g f g g d c c d d d f e e h f f f h g g c c d e e e f e f f g g j i j g ",
        "1 5 e l y 1f 1a 1z 16 1g 1w 1g 1v 18 17 j 3 4 c j v q 18 x v o w o v z m e f d n 10 1n 1d 25 1t t 14 u 14 r x " +
        "16 g m k 11 1p 1k 27 21 1s 17 24 1k 11 q v p e z g 1o 1l 2p 23 36 2j 1i 21 1j 15 1c 1h n o 1m r 1e 2o 24 1y 2l " +
        "2c 25 1m 27 t 22 1d 15 h 1b 19 26 22 37 2m 2i 27 1x 2b 1z 1e 1n 12 10 f 20 y 1k 2n 2k 2d 2j 2i 2e 21 25 1t 1f " +
        "18 17 16 17 k u 18 1j 26 20 2f 26 1p 1a 1i 11 u k g 1h p 15 11 18 1n 1i 29 1u 24 1l 1i 11 i 13 b z x v 1l 16 " +
        "2a 20 28 1b 1m 1j l m q 12 m 1h p n 12 1y 1o 1f 10 1j q y n r e 9 7 y w s 13 1d 23 u 1g 1c 14 1g s i h 9 5 19 " +
        "l y 1s 1k 1e 1d 19 v j c f a 7 6 3 1c n k 13 10 z 1h l g n d a 6 1 4 2 g f h r p k t b h c g 8 1 1 0 1 "),
        Huff(16, /* table 15 */
        "3 4 5 7 7 8 9 9 9 a a b b b c d 4 3 5 6 7 7 8 8 8 9 9 a a a b b 5 5 5 6 7 7 8 8 8 9 9 a a b b b 6 6 6 7 7 8 8 " +
        "9 9 9 a a a b b b 7 6 7 7 8 8 9 9 9 9 a a a b b b 8 7 7 8 8 8 9 9 9 9 a a b b b c 9 7 8 8 8 9 9 9 9 a a a b b " +
        "c c 9 8 8 9 9 9 9 a a a a a b b b c 9 8 8 9 9 9 9 a a a a b b c c c 9 8 9 9 9 9 a a a b b b b c c c a 9 9 9 a " +
        "a a a a b b b b c d c a 9 9 9 a a a a b b b b c c c d b a 9 a a a b b b b b b c c d d b a a a a b b b b c c c " +
        "c c d d c b b b b b b b c c c c d d c d c b b b b b b c c c c c d d d d ",
        "7 c i 1h 1b 24 3g 30 2h 3f 30 3b 2z 29 3e 1r d 5 g r 1a 10 1p 1f 16 1y 1g 2b 1t 15 1n 10 j h f o 15 y 1n 1c 14 " +
        "1s 1e 26 1q 28 1k x t s p 17 13 1r 1j 2l 24 1n 2l 20 1i 23 1e t 1g m 16 14 1v 1l 2n 27 20 1l 2h 1x 1d 1u 1a r " +
        "25 11 z 1u 1m 1g 2j 22 1q 1c 27 1r 2i 1q 14 12 3h w 1o 1k 1e 2k 26 1t 1j 2f 1z 1f 21 1f 1y u 31 1h 1d 2m 2g 23 " +
        "1u 3e 2j 21 1k 16 1s 18 l p 2i 17 15 25 21 1r 1k 2k 25 1u 1b 1v 1c 1h 10 k 1z y 1v 1o 1m 1d 2g 24 1v 2y 1z 1i " +
        "12 13 n f 31 1h 1f 1b 2i 2a 1m 1l 1c 20 1l 15 n r 1q 9 2e 16 14 11 1y 1s 1g 17 1y 1j 16 p t i b b 3a 1w u 1j " +
        "1e 1a 22 1t 1d 13 o g m d e 7 2j 18 13 12 y 1r 1g 19 v 1g s j e 8 9 3 3f 1o 1m 1h 1b 17 w m 11 o h c f a 2 1 " +
        "1z 11 y u s k h q l g a 6 8 6 2 0 "),
        Huff(16, /* table 16 */
        "1 4 6 8 9 9 a a b b b c c c d 9 3 4 6 7 8 9 9 9 a a a b c b c 8 6 6 7 8 9 9 a a b a b b b c c 9 8 7 8 9 9 a a " +
        "a b b c c c d d a 9 8 9 9 a a b b b c c c d d d 9 9 8 9 9 a b b c b c c d d d e a a 9 9 a b b b b c c c c d d " +
        "e a a 9 a a b b b c c d d d d f f a a a a b b b c c d d d d e e e a b a a b b c c d d d d e d e d b b b a b c " +
        "c c c d e e e f f e a c b b b c c d e e e e e e d e b c c c c c d d d d f e e e e g b e c c c d d e e e g f f " +
        "f h f b d d b c e e d e e f g f h f e b 9 8 8 9 9 a a a b b b b b b b 8 ",
        "1 5 e 18 22 1r 32 2l 4s 45 3u 6q 69 5f ag h 3 4 c k z 1q 1h 1b 2b 23 1w 3b 5l 2z 5r 9 f d n 12 1v 1m 2v 2i 4h " +
        "20 3j 39 32 5t 5q g 19 l 13 1x 1s 36 2r 2f 4e 3w 70 5w 5j ar a5 q 23 10 1w 1t 37 2t 4z 4k 4b 7c 6u 6a az am a2 " +
        "9 1u u 1n 1k 2u 55 4t 7d 3y 71 6g b4 as ai cd g 33 1i 1g 2s 54 4y 4g 3p 75 6s 6c 61 ap a6 jv a 2q 1c 2j 2g 4l " +
        "4d 44 79 6w bb b1 ac ak op ok 8 2d 2c 29 4f 4c 3z 78 6x bv b5 aw an k7 jt jo 7 4a 24 21 3x 3n 74 6t bu ba ay " +
        "ao kf 9z jq 9s b 3v 3l 1v 3h 6v 6h 6d 63 ax kn kh k0 ol oi c7 4 6r 3c 3a 37 6b 67 b0 kq km kg k1 js jm 67 c4 6 " +
        "5m 68 66 62 60 at aq al a4 oo cb jn c8 c5 1c0 4 kr 5v 5u 5s aa aj ke k3 ju 1c7 oj od oc 2o3 o1 2 ah a9 2u 57 " +
        "k6 k2 9y jr jp o2 1c6 o7 2o2 o6 c2 0 c a 7 b a h b 9 d c a 7 5 3 1 3 "),
        Huff(16, /* table 24 */
        "4 4 6 7 8 9 9 a a b b b b b c 9 4 4 5 6 7 8 8 9 9 9 a a a a a 8 6 5 6 7 7 8 8 9 9 9 9 a a a b 7 7 6 7 7 8 8 8 " +
        "9 9 9 9 a a a a 7 8 7 7 8 8 8 8 9 9 9 a a a a b 7 9 7 8 8 8 8 9 9 9 9 a a a a a 7 9 8 8 8 8 9 9 9 9 a a a a a " +
        "b 7 a 8 8 8 9 9 9 9 a a a a a b b 8 a 9 9 9 9 9 9 9 9 a a a a b b 8 a 9 9 9 9 9 9 a a a a a b b b 8 b 9 9 9 9 " +
        "a a a a a a b b b b 8 b a 9 9 9 a a a a a a b b b b 8 b a a a a a a a a a b b b b b 8 b a a a a a a a b b b b " +
        "b b b 8 c a a a a a a b b b b b b b b 8 8 7 7 7 7 7 7 7 7 7 7 8 8 8 8 4 ",
        "f d 1a 28 42 7a 6w c2 bu il i5 i1 h9 ed so 2g e c l 12 1z 3m 3e 60 5t 5i 93 9l 8v 89 7r 16 1b m 15 22 1w 3k 3c " +
        "65 5r 5e 52 9g 8r 87 f1 i 29 13 23 1y 3q 3h 38 64 5o 5a 4y 91 8n 85 7j g 43 20 1x 3r 3j 3a 34 5u 5k 58 9s 8z " +
        "8i 7x f0 e 7b 1u 3l 3i 3b 36 5y 5m 5c 50 9h 8t 8d 7t 7a c 6x 3f 3d 39 35 5z 5q 5f 55 9n 96 8k 83 7k eg a c3 37 " +
        "33 31 5v 5n 5g 57 9t 98 8p 8a 7v er al h bv 5w 5s 5p 5l 5d 56 4x 4p 8w 8f 7y 7g ea ah g 9b 5j 5h 5b 59 51 4u " +
        "99 8x 8h 81 7n eh aj ab b ik 54 53 4z 4v 9k 97 8q 8g 82 7p eq an ad a6 a i4 9m 4r 4o 4k 8u 8l 8b 7z 7o 7b e9 " +
        "af a8 a2 6 i0 8y 8s 8o 8j 8e 84 7w 7h 79 e8 ag aa a4 9z 4 h8 8c 88 86 80 7u 7l 7e eb ak ae a9 a5 a1 9x 2 sp 7s " +
        "7q 7m 7f 7c 77 am ai ac a7 a3 a0 9y 9w 0 17 k j h f d b 9 7 6 4 7 5 3 1 3 ")
        )
    }
}

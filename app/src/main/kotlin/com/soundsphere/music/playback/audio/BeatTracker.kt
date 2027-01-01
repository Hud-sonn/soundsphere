/**
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.playback.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** A steady pulse: one beat falls on [anchorUs] and on every multiple of [periodUs] before and after it. */
data class BeatGrid(
    val anchorUs: Long,
    val periodUs: Long,
) {
    /** How far the beat at [positionUs] has run, from 0 on the beat to just under 1 before the next. */
    fun phaseAt(positionUs: Long): Float = Math.floorMod(positionUs - anchorUs, periodUs).toFloat() / periodUs
}

/**
 * Finds the pulse of the last seconds of music: a hundred times a second it measures how much louder the sound got in
 * twenty pitch ranges, and then looks for the tempo at which those rises repeat, up to eight beats apart. The long
 * distances tell the real tempo from a rhythm played across it.
 *
 * Audio arrives ahead of what is heard, in bursts. Everything is therefore kept on the clock of the audio itself, and
 * whoever reads [grid] compares it with the position that is playing. Calls must come from one thread; [grid] can be
 * read from any.
 */
class BeatTracker {
    @Volatile
    var grid: BeatGrid? = null
        private set

    private val spectrum = Spectrum(WINDOW)
    private val recent = FloatArray(WINDOW)
    private val levels = Array(3) { FloatArray(BANDS) }

    private val rises = FloatArray(HISTORY)
    private val ordered = FloatArray(HISTORY)
    private val likeness = FloatArray(MAX_LAG)
    private var hops = 0L

    private var sampleRate = 0
    private var hopFrames = 1
    private var startUs = 0L
    private var frames = 0L

    fun reset() {
        grid = null
        hops = 0
        frames = 0
    }

    /** Adds [frameCount] frames, the first of which plays at [positionUs]. [sample] returns a mono sample from -1 to 1. */
    inline fun add(
        positionUs: Long,
        rate: Int,
        frameCount: Int,
        sample: (Int) -> Float,
    ) {
        begin(positionUs, rate)
        for (frame in 0 until frameCount) addSample(sample(frame))
    }

    @PublishedApi
    internal fun begin(
        positionUs: Long,
        rate: Int,
    ) {
        val expectedUs = startUs + frames * 1_000_000 / max(sampleRate, 1)
        if (rate != sampleRate || frames == 0L || abs(positionUs - expectedUs) > MAX_GAP_US) {
            reset()
            sampleRate = rate
            hopFrames = (rate * HOP_SECONDS).roundToInt()
            startUs = positionUs
        }
    }

    @PublishedApi
    internal fun addSample(value: Float) {
        recent[(frames++ % WINDOW).toInt()] = value
        if (frames >= WINDOW && (frames - WINDOW) % hopFrames == 0L) endHop()
    }

    private fun endHop() {
        val now = levels[(hops % 3).toInt()]
        val before = levels[((hops + 1) % 3).toInt()]
        spectrum.measure(recent, (frames % WINDOW).toInt(), now)
        var rise = 0f
        if (hops >= 2) for (band in 0 until BANDS) rise += max(0f, now[band] - before[band])
        rises[(hops++ % HISTORY).toInt()] = rise / BANDS
        if (hops >= MIN_HOPS && hops % HOPS_PER_SEARCH == 0L) grid = findPulse()
    }

    private fun findPulse(): BeatGrid? {
        val count = min(hops, HISTORY.toLong()).toInt()
        keepPeaks(count)
        val whole = product(count, 0)
        if (whole < 1e-6f) return null
        for (lag in 0 until MAX_LAG) likeness[lag] = if (lag < count) product(count, lag) / whole else 0f

        var bestBpm = 0f
        var bestFit = 0f
        var bestScore = 0f
        var bpm = MIN_BPM
        while (bpm < MAX_BPM) {
            val fit = fit(60 / (bpm * HOP_SECONDS))
            // Half and double of a tempo fit nearly as well. Leaning to a comfortable dancing speed settles it.
            val score = fit * exp(-0.5f * (log2(bpm / PREFERRED_BPM) / 0.8f).pow(2))
            if (score > bestScore) {
                bestScore = score
                bestFit = fit
                bestBpm = bpm
            }
            bpm += 0.5f
        }
        if (bestFit < MIN_FIT) return null

        val period = 60 / (bestBpm * HOP_SECONDS)
        // The middle of the window that saw the sound rise, one hop back because a rise spans two.
        val hop = hops - 1 - latestBeat(count, period)
        val frame = hop * hopFrames + WINDOW / 2 - hopFrames
        return BeatGrid(anchorUs = startUs + frame * 1_000_000 / sampleRate, periodUs = (60_000_000 / bestBpm).toLong())
    }

    /** Puts the rises in order of time and leaves only what stands out from the half second around it. */
    private fun keepPeaks(count: Int) {
        val first = hops - count
        val reach = PEAK_REACH
        var nearby = 0f
        for (i in 0 until min(reach, count)) nearby += rises[((first + i) % HISTORY).toInt()]
        var total = 0f
        for (i in 0 until count) {
            if (i + reach < count) nearby += rises[((first + i + reach) % HISTORY).toInt()]
            if (i - reach - 1 >= 0) nearby -= rises[((first + i - reach - 1) % HISTORY).toInt()]
            ordered[i] = max(0f, rises[((first + i) % HISTORY).toInt()] - nearby / (2 * reach + 1))
            total += ordered[i]
        }
        val mean = total / count
        for (i in 0 until count) ordered[i] -= mean
    }

    private fun product(
        count: Int,
        lag: Int,
    ): Float {
        var sum = 0f
        for (i in lag until count) sum += ordered[i] * ordered[i - lag]
        return sum
    }

    /** How well the music repeats after one, two, three, four and eight beats of [period] hops. */
    private fun fit(period: Float): Float {
        var sum = 0f
        for (i in REPEATS.indices) sum += REPEAT_WEIGHTS[i] * smoothLikeness(period * REPEATS[i])
        return sum / REPEAT_WEIGHTS.sum()
    }

    private fun smoothLikeness(lag: Float): Float {
        val at = min(lag, MAX_LAG - 3f)
        val low = at.toInt()
        val part = at - low
        return (1 - part) * smoothLikeness(low) + part * smoothLikeness(low + 1)
    }

    private fun smoothLikeness(lag: Int) = 0.25f * likeness[lag - 1] + 0.5f * likeness[lag] + 0.25f * likeness[lag + 1]

    /** How many hops ago the latest beat was. */
    private fun latestBeat(
        count: Int,
        period: Float,
    ): Int {
        var best = 0
        var bestSum = Float.NEGATIVE_INFINITY
        for (offset in 0 until period.toInt()) {
            var sum = 0f
            var weight = 1f
            var at = (count - 2 - offset).toFloat()
            while (at >= 1f) {
                val i = at.roundToInt()
                sum += weight * (ordered[i] + 0.5f * (ordered[i - 1] + ordered[i + 1]))
                at -= period
                weight *= 0.93f
            }
            if (sum > bestSum) {
                bestSum = sum
                best = offset + 1
            }
        }
        return best
    }

    private companion object {
        const val WINDOW = 1024
        const val BANDS = 20
        const val HOP_SECONDS = 0.01f
        const val HISTORY = 1500
        const val MIN_HOPS = 300L
        const val HOPS_PER_SEARCH = 100L
        const val MAX_LAG = 660
        const val PEAK_REACH = 25
        const val MIN_BPM = 60f
        const val MAX_BPM = 190f
        const val PREFERRED_BPM = 115f
        const val MIN_FIT = 0.065f
        const val MAX_GAP_US = 100_000L
        val REPEATS = intArrayOf(1, 2, 3, 4, 8)
        val REPEAT_WEIGHTS = floatArrayOf(1f, 1f, 0.5f, 1f, 0.7f)
    }
}

/** Measures how loud each of a number of pitch ranges is in [size] samples, a power of two. Reuses its memory. */
private class Spectrum(
    private val size: Int,
) {
    private val real = FloatArray(size)
    private val imaginary = FloatArray(size)
    private val fade = FloatArray(size) { 0.5f - 0.5f * cos(2 * PI * it / (size - 1)).toFloat() }
    private val cosines = FloatArray(size / 2) { cos(2 * PI * it / size).toFloat() }
    private val sines = FloatArray(size / 2) { -sin(2 * PI * it / size).toFloat() }
    private val swapped = IntArray(size) { Integer.reverse(it) ushr (32 - Integer.numberOfTrailingZeros(size)) }

    /** [samples] is a ring whose oldest sample is at [start]. */
    fun measure(
        samples: FloatArray,
        start: Int,
        levels: FloatArray,
    ) {
        for (i in 0 until size) {
            real[swapped[i]] = samples[(start + i) and (size - 1)] * fade[i]
            imaginary[i] = 0f
        }
        transform()
        // Ranges widen with pitch, as hearing does, but each has at least one step of the spectrum.
        val growth = (size / 2.0).pow(1.0 / levels.size)
        var from = 1
        for (band in levels.indices) {
            val to = growth.pow(band + 1).roundToInt().coerceIn(from + 1, size / 2)
            var sum = 0f
            for (i in from until to) sum += sqrt(real[i] * real[i] + imaginary[i] * imaginary[i])
            levels[band] = ln(1 + 20 * sum / (to - from))
            from = to
        }
    }

    private fun transform() {
        var half = 1
        while (half < size) {
            val turn = size / (2 * half)
            for (block in 0 until size step 2 * half) {
                for (i in 0 until half) {
                    val a = block + i
                    val b = a + half
                    val c = cosines[i * turn]
                    val s = sines[i * turn]
                    val r = real[b] * c - imaginary[b] * s
                    val m = real[b] * s + imaginary[b] * c
                    real[b] = real[a] - r
                    imaginary[b] = imaginary[a] - m
                    real[a] += r
                    imaginary[a] += m
                }
            }
            half *= 2
        }
    }
}

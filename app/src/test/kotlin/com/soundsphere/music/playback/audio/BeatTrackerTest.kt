/**
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.playback.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

class BeatTrackerTest {
    private val rate = 44_100

    /** A kick on every beat, a quieter hat between beats and a little noise. */
    private fun drums(
        bpm: Double,
        firstBeat: Double,
        random: Random,
    ): (Double) -> Float {
        val period = 60 / bpm
        return { time ->
            val sinceKick = (time - firstBeat).mod(period)
            val sinceHat = (time - firstBeat + period / 2).mod(period)
            val kick = 0.7 * exp(-sinceKick * 18) * sin(2 * PI * 60 * sinceKick)
            val hat = 0.12 * exp(-sinceHat * 60) * (random.nextDouble() * 2 - 1)
            (kick + hat + 0.02 * (random.nextDouble() * 2 - 1)).toFloat()
        }
    }

    private fun BeatTracker.play(
        startUs: Long,
        seconds: Double,
        sound: (Double) -> Float,
    ) {
        val frames = (seconds * rate).toInt()
        for (first in 0 until frames step 1024) {
            val positionUs = startUs + first * 1_000_000L / rate
            add(positionUs, rate, min(1024, frames - first)) { sound(startUs / 1e6 + (first + it).toDouble() / rate) }
        }
    }

    private fun assertOnBeat(
        grid: BeatGrid,
        beatSeconds: Double,
    ) {
        val phase = grid.phaseAt((beatSeconds * 1_000_000).toLong())
        assertTrue("phase $phase at $beatSeconds", min(phase, 1 - phase) < 0.1f)
    }

    @Test
    fun `finds tempo and beat`() {
        for (bpm in listOf(90.0, 104.0, 128.0, 150.0)) {
            val tracker = BeatTracker()
            tracker.play(20_000_000, 8.0, drums(bpm, 20.13, Random(1)))
            val grid = tracker.grid
            assertNotNull("no beat at $bpm", grid)
            assertEquals(bpm, 60e6 / grid!!.periodUs, bpm * 0.02)
            assertOnBeat(grid, 20.13 + 12 * 60 / bpm)
        }
    }

    @Test
    fun `slow songs may count double but stay on the beat`() {
        val tracker = BeatTracker()
        tracker.play(20_000_000, 8.0, drums(75.0, 20.13, Random(1)))
        val bpm = 60e6 / tracker.grid!!.periodUs
        assertEquals(75.0, if (bpm > 110) bpm / 2 else bpm, 1.5)
        assertOnBeat(tracker.grid!!, 20.13 + 9 * 60 / 75.0)
    }

    @Test
    fun `starts again after a jump in the song`() {
        val tracker = BeatTracker()
        tracker.play(0, 8.0, drums(120.0, 0.0, Random(1)))
        assertNotNull(tracker.grid)
        tracker.play(60_000_000, 1.0, drums(90.0, 60.2, Random(1)))
        assertNull(tracker.grid)
        tracker.play(61_000_000, 7.0, drums(90.0, 60.2, Random(1)))
        assertOnBeat(tracker.grid!!, 60.2 + 9 * 60 / 90.0)
    }

    @Test
    fun `finds no beat in silence or steady noise`() {
        val silent = BeatTracker()
        silent.play(0, 8.0) { 0f }
        assertNull(silent.grid)
        for (seed in 1..6) {
            val random = Random(seed)
            val noisy = BeatTracker()
            noisy.play(0, 8.0) { random.nextFloat() - 0.5f }
            assertNull("beat in noise $seed", noisy.grid)
        }
    }
}

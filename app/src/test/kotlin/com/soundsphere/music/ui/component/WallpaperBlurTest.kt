/*
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.ui.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperBlurTest {
    private val white = 0xFFFFFFFF.toInt()
    private val black = 0xFF000000.toInt()

    @Test
    fun `plain picture keeps its color`() {
        val color = 0xFF336699.toInt()
        val pixels = IntArray(20 * 10) { color }
        blurPixels(pixels, 20, 10, 16)
        assertTrue(pixels.all { it == color })
    }

    @Test
    fun `hard edge becomes a smooth ramp`() {
        val pixels = IntArray(40 * 4) { if (it % 40 < 20) black else white }
        blurPixels(pixels, 40, 4, 3)
        val row = pixels.take(40).map { it and 0xFF }
        assertEquals(row.sorted(), row)
        assertEquals(0, row.first())
        assertEquals(255, row.last())
        assertTrue(row[19] in 60..130 && row[20] in 125..195)
    }
}

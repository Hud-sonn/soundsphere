/*
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ServerTimestampTest {
    private val lagos = ZoneId.of("Africa/Lagos")

    @Test
    fun `server times become local time`() {
        val expected = LocalDateTime.of(2026, 1, 1, 13, 0)
        for (value in listOf("2026-01-01T12:00:00Z", "2026-01-01T12:00:00+00:00", "2026-01-01T12:00:00", "2026-01-01T14:00:00+02:00")) {
            assertEquals(expected, parseServerTimestamp(value, lagos))
        }
        assertNull(parseServerTimestamp("nope", lagos))
        assertNull(parseServerTimestamp(null, lagos))
    }
}

/*
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.api

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class BackendResponsesTest {
    @Test
    fun `missing values are null, not text`() {
        val json = JSONObject("""{"a":null,"b":"","c":"x"}""")
        assertNull(json.optStringOrNull("a"))
        assertNull(json.optStringOrNull("b"))
        assertNull(json.optStringOrNull("missing"))
        assertEquals("x", json.optStringOrNull("c"))
    }

    @Test
    fun `only temporary failures are retryable`() {
        assertTrue(IOException().isRetryable())
        assertTrue(BackendException("", 503).isRetryable())
        assertTrue(BackendException("", 429).isRetryable())
        assertFalse(BackendException("", 409).isRetryable())
        assertFalse(UnauthorizedException("").isRetryable())
    }
}

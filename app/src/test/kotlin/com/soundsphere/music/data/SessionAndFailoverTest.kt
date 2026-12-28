/*
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.data

import com.soundsphere.music.BuildConfig
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class SessionAndFailoverTest {
    private val day = 86_400L
    private val now = 1_800_000_000L

    private fun token(claims: String) =
        "h." + Base64.getUrlEncoder().withoutPadding().encodeToString(claims.toByteArray()) + ".s"

    private fun refreshes(claims: String) = shouldRefreshToken(token(claims), now)

    @After
    fun tearDown() {
        BackendEndpoint.clock = { Long.MAX_VALUE }
        BackendEndpoint.current()
    }

    @Test
    fun `token is renewed once a day old`() {
        val expires = now + 80 * day
        assertFalse(refreshes("""{"iat":${now - 3600},"exp":$expires}"""))
        assertTrue(refreshes("""{"iat":${now - 2 * day},"exp":$expires}"""))
    }

    @Test
    fun `older tokens are renewed in their last days`() {
        assertFalse(refreshes("""{"exp":${now + 7 * day - 60}}"""))
        assertTrue(refreshes("""{"exp":${now + 5 * day}}"""))
    }

    @Test
    fun `dead or unreadable tokens are left alone`() {
        assertFalse(refreshes("""{"iat":${now - 90 * day},"exp":${now - 1}}"""))
        assertFalse(shouldRefreshToken("nonsense", now))
    }

    @Test
    fun `primary is tried again after a while`() {
        var time = 0L
        BackendEndpoint.clock = { time }
        assertEquals(BuildConfig.API_BASE_URL, BackendEndpoint.current())
        BackendEndpoint.markFailure()
        time = BackendEndpoint.RETRY_PRIMARY_MS - 1
        assertEquals(BuildConfig.API_FALLBACK_BASE_URL, BackendEndpoint.current())
        time = BackendEndpoint.RETRY_PRIMARY_MS
        assertEquals(BuildConfig.API_BASE_URL, BackendEndpoint.current())
    }
}

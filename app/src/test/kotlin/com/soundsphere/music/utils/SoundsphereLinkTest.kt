/*
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.utils

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class SoundsphereLinkTest {
    private fun parse(url: String) = Uri.parse(url).toSoundsphereLink()

    @Test
    fun `reads app and web links`() {
        val playlist = SoundsphereLink.SharedPlaylist("tok_1")
        assertEquals(playlist, parse("soundsphere://p/tok_1"))
        assertEquals(playlist, parse(playlistInviteUrl("tok_1")))
        assertEquals(playlist, parse("https://share.soundsphere.name.ng/b/tok_1"))
        assertEquals(playlist, parse("https://soundsphere.name.ng/p.html?token=tok_1"))

        val song = SoundsphereLink.Song("abc")
        assertEquals(song, parse("soundsphere://song/abc"))
        assertEquals(song, parse("https://share.soundsphere.name.ng/s/abc"))

        val room = SoundsphereLink.ListenRoom("ABCD1234")
        assertEquals(room, parse("soundsphere://listen?code=ABCD1234"))
        assertEquals(room, parse(listenInviteUrl("ABCD1234")))
    }

    @Test
    fun `ignores links without a target and other sites`() {
        assertNull(parse("https://soundsphere.name.ng/"))
        assertNull(parse("https://share.soundsphere.name.ng/p/"))
        assertNull(parse("https://music.youtube.com/playlist?list=abc"))
    }
}

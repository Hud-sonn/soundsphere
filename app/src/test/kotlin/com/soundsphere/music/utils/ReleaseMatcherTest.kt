/*
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.utils

import com.soundsphere.innertube.models.AlbumItem
import com.soundsphere.innertube.models.Artist
import com.soundsphere.music.api.FeedRelease
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseMatcherTest {
    private fun release(artist: String, title: String) =
        FeedRelease(
            artistName = artist,
            source = "itunes",
            sourceId = "1",
            title = title,
            releaseDate = null,
            albumType = "single",
            artwork = null,
            url = null,
            trackCount = 1,
        )

    private fun album(title: String, vararg artists: String) =
        AlbumItem(
            browseId = "b",
            playlistId = "p",
            title = title,
            artists = artists.map { Artist(name = it, id = null) },
            thumbnail = "",
        )

    @Test
    fun `store extras in the title don't matter`() {
        assertTrue(album("Laho II", "Shallipopi").isRelease(release("Shallipopi", "Laho II (feat. Burna Boy) - Single")))
        assertTrue(album("Don't Stop", "Tems").isRelease(release("TEMS", "Don’t Stop - EP")))
    }

    @Test
    fun `joint credits match either artist`() {
        assertTrue(album("Real", "Wizkid & Asake").isRelease(release("Asake", "Real")))
        assertTrue(album("Real", "Wizkid", "Asake").isRelease(release("Asake", "Real")))
    }

    @Test
    fun `other artists and versions are refused`() {
        assertFalse(album("Real", "Someone Else").isRelease(release("Asake", "Real")))
        assertFalse(album("Real (Remix)", "Asake").isRelease(release("Asake", "Real")))
        assertFalse(album("Real", "Asakeba").isRelease(release("Asake", "Real")))
    }
}

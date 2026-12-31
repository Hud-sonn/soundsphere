/*
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.ui.screens.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {
    private val names = mapOf(1 to "Appearance", 2 to "Lyrics text size", 3 to "Player and audio", 4 to "Audio quality")
    private val pages =
        listOf(
            SettingsPage(title = 1, route = "look", entries = listOf(2)),
            SettingsPage(title = 3, route = "player", entries = listOf(4)),
        )

    private fun search(query: String) = searchSettings(query, pages, names::getValue)

    @Test
    fun `finds a setting whatever the case and word order`() {
        val match = search(" SIZE lyr ").single()
        assertEquals("Lyrics text size", match.title)
        assertEquals("look", match.route)
    }

    @Test
    fun `settings named after the query come before the rest of the page`() {
        assertEquals(listOf("Audio quality", "Player and audio"), search("audio").map { it.title }.sorted())
        assertEquals("Player and audio", search("player").first().title)
    }

    @Test
    fun `blank or unknown queries find nothing`() {
        assertTrue(search("  ").isEmpty())
        assertTrue(search("zzz").isEmpty())
    }
}

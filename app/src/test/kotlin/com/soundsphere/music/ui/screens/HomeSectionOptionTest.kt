package com.soundsphere.music.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeSectionOptionTest {
    private val sections =
        listOf(
            HomeSection.SpeedDial,
            HomeSection.RecentlyPlayed,
            HomeSection.BlendPlaylists,
            HomeSection.QuickPicks,
            HomeSection.DailyDiscover,
            HomeSection.KeepListening,
            HomeSection.AccountPlaylists,
            HomeSection.ForgottenFavorites,
            HomeSection.FromTheCommunity,
            HomeSection.SimilarRecommendation(0),
            HomeSection.SimilarRecommendation(12),
            HomeSection.HomePageSection(3),
            HomeSection.MoodAndGenres,
            HomeSection.FeedReleases,
            HomeSection.FeedConcerts,
        )

    @Test
    fun `every section on Home can be switched off`() {
        assertEquals(HomeSectionOption.entries.map { it.id }.toSet(), sections.map { it.optionId }.toSet())
    }

    @Test
    fun `hidden by default are real sections and most stay visible`() {
        val ids = HomeSectionOption.entries.map { it.id }
        assertTrue(ids.containsAll(DefaultHiddenHomeSections))
        assertTrue(DefaultHiddenHomeSections.size < ids.size / 2)
    }
}

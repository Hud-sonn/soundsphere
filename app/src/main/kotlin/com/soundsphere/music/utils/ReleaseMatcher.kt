/**
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.utils

import com.soundsphere.innertube.YouTube
import com.soundsphere.innertube.models.AlbumItem
import com.soundsphere.innertube.models.SongItem
import com.soundsphere.innertube.models.YTItem
import com.soundsphere.music.api.FeedRelease

private val featuring = Regex("""[(\[]\s*(feat|ft|featuring|with)\b[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
private val releaseType = Regex("""\s+-\s+(single|ep)$""", RegexOption.IGNORE_CASE)
private val notWord = Regex("""[^\p{L}\p{N}]+""")

/**
 * Finds a release from the feed, which only knows its iTunes or Deezer page, on
 * YouTube Music. Null when nothing there is clearly the same release, so the
 * wrong song never plays.
 */
suspend fun findReleaseOnYouTube(release: FeedRelease): Result<YTItem?> =
    runCatching {
        val query = "${release.artistName} ${release.title.replace(releaseType, "")}"
        val albums = YouTube.search(query, YouTube.SearchFilter.FILTER_ALBUM).getOrThrow().items
        albums.firstOrNull { it.isRelease(release) }
            ?: YouTube
                .search(query, YouTube.SearchFilter.FILTER_SONG)
                .getOrThrow()
                .items
                .firstOrNull { it.isRelease(release) }
    }

internal fun YTItem.isRelease(release: FeedRelease): Boolean {
    val artists =
        when (this) {
            is AlbumItem -> artists.orEmpty()
            is SongItem -> artists
            else -> return false
        }
    val wantedArtist = release.artistName.simplified()
    return title.simplified() == release.title.simplified() &&
        artists.any { artist ->
            val name = artist.name.simplified()
            // Joint credits come as one name on some releases ("Wizkid & Asake").
            " $name ".contains(" $wantedArtist ") || " $wantedArtist ".contains(" $name ")
        }
}

private fun String.simplified() =
    replace(featuring, "").trim().replace(releaseType, "").lowercase().replace(notWord, " ").trim()

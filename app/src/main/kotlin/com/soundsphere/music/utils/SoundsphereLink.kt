/**
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.utils

import android.net.Uri

private const val SHARE_URL = "https://share.soundsphere.name.ng"
private val WEB_HOSTS = setOf("soundsphere.name.ng", "share.soundsphere.name.ng")

fun playlistInviteUrl(shareToken: String) = "$SHARE_URL/p/$shareToken"

fun listenInviteUrl(roomCode: String) = "$SHARE_URL/l/$roomCode"

/** Something a Soundsphere link can open. */
sealed interface SoundsphereLink {
    data class SharedPlaylist(val token: String) : SoundsphereLink

    data class Song(val videoId: String) : SoundsphereLink

    data class ListenRoom(val code: String) : SoundsphereLink
}

/** Whether this link belongs to Soundsphere, even if it opens nothing in particular. */
fun Uri.isSoundsphereLink() = scheme == "soundsphere" || host in WEB_HOSTS

/**
 * Reads `soundsphere://p/{token}` and `https://share.soundsphere.name.ng/p/{token}`
 * style links, plus the older `p.html?token=` page.
 */
fun Uri.toSoundsphereLink(): SoundsphereLink? {
    if (!isSoundsphereLink()) return null
    val parts = if (scheme == "soundsphere") listOfNotNull(host) + pathSegments else pathSegments
    val id = parts.getOrNull(1)
    return when (parts.firstOrNull()) {
        "p", "p.html", "playlist", "b" ->
            (getQueryParameter("token") ?: id)?.ifBlank { null }?.let { SoundsphereLink.SharedPlaylist(it) }
        "s", "song", "watch" ->
            (getQueryParameter("v") ?: id)?.ifBlank { null }?.let { SoundsphereLink.Song(it) }
        "l", "listen" ->
            (getQueryParameter("code") ?: getQueryParameter("room") ?: id)?.ifBlank { null }
                ?.let { SoundsphereLink.ListenRoom(it) }
        else -> null
    }
}

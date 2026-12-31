/**
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.data

import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.io.File

/**
 * What the server held after the last sync. Something that was there then and is
 * gone now was removed on another device; something this phone has that was never
 * there is a local change and stays.
 */
data class SyncSnapshot(
    val likes: Set<String> = emptySet(),
    val artists: Set<String> = emptySet(),
    /** Server playlist id to the ids of its songs. */
    val playlists: Map<String, Set<String>> = emptyMap(),
) {
    fun toJson(): String =
        JSONObject()
            .put("likes", JSONArray(likes))
            .put("artists", JSONArray(artists))
            .put("playlists", JSONObject(playlists.mapValues { JSONArray(it.value) }))
            .toString()

    companion object {
        /** An empty answer after more than this many items is more likely a fault than a clean-out. */
        private const val MAX_REMOVED_AT_ONCE = 10

        fun fromJson(json: String): SyncSnapshot {
            val root = JSONObject(json)
            val playlists = root.getJSONObject("playlists")
            return SyncSnapshot(
                likes = root.getJSONArray("likes").toIdSet(),
                artists = root.getJSONArray("artists").toIdSet(),
                playlists = playlists.keys().asSequence().associateWith { playlists.getJSONArray(it).toIdSet() },
            )
        }

        fun isSuspicious(before: Set<String>, now: Set<String>) = now.isEmpty() && before.size > MAX_REMOVED_AT_ONCE

        fun removedElsewhere(before: Set<String>, now: Set<String>): Set<String> =
            if (isSuspicious(before, now)) emptySet() else before - now

        private fun JSONArray.toIdSet() = (0 until length()).mapTo(mutableSetOf()) { getString(it) }.toSet()
    }
}

/** Keeps the [SyncSnapshot] in its own file; it is too large for the settings store. */
class SyncSnapshotStore(private val file: File) {
    @Volatile
    private var cached: SyncSnapshot? = null

    fun read(): SyncSnapshot =
        cached ?: (
            runCatching { SyncSnapshot.fromJson(file.readText()) }.getOrDefault(SyncSnapshot())
        ).also { cached = it }

    @Synchronized
    fun update(change: (SyncSnapshot) -> SyncSnapshot) {
        val before = read()
        val after = change(before)
        if (after == before) return
        cached = after
        val temp = File(file.path + ".tmp")
        runCatching {
            temp.writeText(after.toJson())
            check(temp.renameTo(file)) { "rename failed" }
        }.onFailure { Timber.w(it, "Saving the sync snapshot failed") }
    }

    @Synchronized
    fun clear() {
        cached = SyncSnapshot()
        file.delete()
    }
}

/**
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.api

import com.soundsphere.music.data.BackendEndpoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit

/** Track metadata as stored server-side in the `tracks` table. */
data class SyncTrack(
    val id: String,
    val title: String,
    val artist: String = "",
    val album: String? = null,
    val duration: Int = 0,
    val artworkUrl: String? = null,
    val source: String = "youtube",
    val genre: String? = null,
    val year: Int? = null,
)

data class SyncPlaylistTrack(
    val position: Int,
    val addedAt: String?,
    val track: SyncTrack,
    val addedByUserId: String? = null,
)

data class SyncPlaylist(
    val id: String,
    val name: String,
    val coverUrl: String?,
    val createdAt: String?,
    val updatedAt: String?,
    val trackCount: Int,
    val tracks: List<SyncPlaylistTrack>,
    val isCollaborative: Boolean = false,
)

data class SyncLikedEntry(
    val likedAt: String?,
    val track: SyncTrack,
)

/** Uniqueness score computed server-side from opt-in taste profiles. */
data class SyncUniqueness(
    val score: Int,
    val rarity: String,
    val minutesPercentile: Int,
    val contributors: Int,
)

/** Subscription state read for unlocking premium right after checkout. */
data class SyncSubscriptionStatus(
    val tier: String,
    val isPro: Boolean,
    val expiresAt: String?,
    val status: String,
)

data class SyncHistoryEntry(
    val playedAt: String?,
    val track: SyncTrack,
)

/** One bounded "recently played" recency entry (song or container). */
data class SyncRecentlyPlayedEntry(
    val sourceType: String,
    val sourceId: String,
    val sourceName: String?,
    val sourceThumbnail: String?,
    val playedAt: String?,
)

/** Detected artist for the AI playlist flow (browse id links to the artist page). */
data class SyncArtist(
    val name: String,
    val browseId: String,
)

/** Owner of a shared playlist (public endpoint never exposes user ids). */
data class SharedPlaylistOwner(
    val username: String,
    val avatarUrl: String? = null,
)

/** A playlist fetched through the public share link (no auth). */
data class SharedPlaylist(
    val id: String,
    val name: String,
    val coverUrl: String?,
    val trackCount: Int,
    val tracks: List<SyncPlaylistTrack>,
    val owner: SharedPlaylistOwner,
    val isCollaborative: Boolean = false,
    val memberCount: Int = 1,
)

/** A new release from the feed cache. */
data class FeedRelease(
    val artistName: String,
    val source: String,
    val sourceId: String,
    val title: String,
    val releaseDate: String?,
    val albumType: String,
    val artwork: String?,
    val url: String?,
    val trackCount: Int,
)

/** An upcoming concert from the feed cache. */
data class FeedEvent(
    val source: String,
    val sourceId: String,
    val title: String,
    val artistName: String?,
    val url: String?,
    val startTime: String?,
    val endTime: String?,
    val venue: String?,
    val city: String?,
    val country: String?,
    val image: String?,
    val ticketUrl: String?,
    val soldOut: Boolean,
    val description: String?,
)

/**
 * Client for the /user/ account-sync API. Every call requires the Bearer
 * token stored by [AuthRepository]. HTTP 401 surfaces as
 * [UnauthorizedException] so the caller can drop the session; all other
 * failures come back as [BackendException] with a readable message.
 */
object SyncService {
    private val client =
        OkHttpClient
            .Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

    // Generating a playlist can take the server about a minute.
    private val aiClient = client.newBuilder().readTimeout(90, TimeUnit.SECONDS).build()
    private val JSON = "application/json; charset=utf-8".toMediaType()

    private fun errorMessage(body: String?, code: Int): String {
        val detail =
            try {
                JSONObject(body ?: "").optStringOrNull("detail").orEmpty()
            } catch (e: Exception) {
                null
            }
        return if (!detail.isNullOrBlank()) detail else "HTTP $code"
    }

    private fun trackJson(track: SyncTrack): JSONObject =
        JSONObject()
            .put("id", track.id)
            .put("title", track.title)
            .put("artist", track.artist)
            .put("album", track.album ?: JSONObject.NULL)
            .put("duration", track.duration)
            .put("artwork_url", track.artworkUrl ?: JSONObject.NULL)
            .put("source", track.source)
            .put("genre", track.genre ?: JSONObject.NULL)
            .put("year", track.year ?: JSONObject.NULL)

    private fun parseTrack(json: JSONObject): SyncTrack =
        SyncTrack(
            id = json.optStringOrNull("id").orEmpty(),
            title = json.optStringOrNull("title").orEmpty(),
            artist = json.optStringOrNull("artist").orEmpty(),
            album = json.optStringOrNull("album"),
            duration = json.optInt("duration", 0),
            artworkUrl = json.optStringOrNull("artwork_url"),
            source = json.optStringOrNull("source") ?: "youtube",
            genre = json.optStringOrNull("genre"),
            year = if (json.has("year") && !json.isNull("year")) json.optInt("year") else null,
        )

    private fun parsePlaylist(json: JSONObject): SyncPlaylist {
        val tracks = parsePlaylistTracks(json)
        return SyncPlaylist(
            id = json.optStringOrNull("id").orEmpty(),
            name = json.optStringOrNull("name").orEmpty(),
            coverUrl = json.optStringOrNull("cover_url"),
            createdAt = json.optStringOrNull("created_at"),
            updatedAt = json.optStringOrNull("updated_at"),
            trackCount = json.optInt("track_count", tracks.size),
            tracks = tracks,
            isCollaborative = json.optBoolean("is_collaborative", false),
        )
    }

    private fun parsePlaylistTracks(json: JSONObject): List<SyncPlaylistTrack> {
        val tracks = mutableListOf<SyncPlaylistTrack>()
        val arr = json.optJSONArray("tracks")
        for (i in 0 until (arr?.length() ?: 0)) {
            val item = arr?.optJSONObject(i) ?: continue
            val trackJson = item.optJSONObject("track") ?: continue
            tracks.add(
                SyncPlaylistTrack(
                    position = item.optInt("position", 0),
                    addedAt = item.optStringOrNull("added_at"),
                    track = parseTrack(trackJson),
                    addedByUserId = item.optStringOrNull("added_by_user_id"),
                ),
            )
        }
        return tracks
    }

    /**
     * Executes an authenticated request, mapping 401 to [UnauthorizedException].
     * On a network-level failure the request is retried once against the
     * fallback backend host (see [BackendEndpoint]) so a dead primary domain
     * never breaks sync.
     */
    private suspend fun execute(
        token: String,
        method: String,
        path: String,
        jsonBody: JSONObject? = null,
        httpClient: OkHttpClient = client,
    ): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                attempt(token, method, path, jsonBody, BackendEndpoint.current(), httpClient)
            } catch (e: IOException) {
                // A timed-out AI request may still be running and already counts
                // towards the daily limit, so never send it twice.
                if (httpClient === aiClient && e is InterruptedIOException) {
                    return@withContext Result.failure(e)
                }
                BackendEndpoint.markFailure()
                try {
                    attempt(token, method, path, jsonBody, BackendEndpoint.fallback(), httpClient)
                } catch (e2: IOException) {
                    Result.failure(e2)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private fun attempt(
        token: String,
        method: String,
        path: String,
        jsonBody: JSONObject?,
        base: String,
        httpClient: OkHttpClient,
    ): Result<String> =
        httpClient.newCall(authRequest(token, method, path, jsonBody, base)).execute().use { response ->
            val body = response.body?.string()
            if (response.isSuccessful) {
                Result.success(body ?: "")
            } else {
                val message = errorMessage(body, response.code)
                if (response.code == 401) {
                    Result.failure(UnauthorizedException(message))
                } else {
                    Result.failure(BackendException(message, response.code))
                }
            }
        }

    private fun authRequest(
        token: String,
        method: String,
        path: String,
        jsonBody: JSONObject? = null,
        base: String = BackendEndpoint.current(),
    ): Request {
        val builder = Request.Builder().url("$base$path").header("Authorization", "Bearer $token")
        when (method) {
            "GET" -> builder.get()
            "DELETE" -> builder.delete()
            else -> builder.method(method, jsonBody.toString().toRequestBody(JSON))
        }
        return builder.build()
    }

    // ===== Liked tracks =====

    suspend fun getLiked(token: String): Result<List<SyncLikedEntry>> {
        val response = execute(token, "GET", "/user/liked")
        return response.mapCatching { body ->
            val arr = JSONObject(body).optJSONArray("tracks") ?: return@mapCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val track = item.optJSONObject("track") ?: continue
                    add(
                        SyncLikedEntry(
                            likedAt = item.optStringOrNull("liked_at"),
                            track = parseTrack(track),
                        ),
                    )
                }
            }
        }
    }

    suspend fun likeTrack(token: String, track: SyncTrack): Result<Unit> {
        val response = execute(token, "POST", "/user/liked/${track.id}", trackJson(track))
        return response.map { Unit }
    }

    suspend fun unlikeTrack(token: String, trackId: String): Result<Unit> {
        val response = execute(token, "DELETE", "/user/liked/$trackId")
        return response.map { Unit }
    }

    // ===== Playlists =====

    suspend fun getPlaylists(token: String): Result<List<SyncPlaylist>> {
        val response = execute(token, "GET", "/user/playlists")
        return response.mapCatching { body ->
            // The server returns a bare JSON array of playlist objects.
            val arr = JSONArray(body)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { add(parsePlaylist(it)) }
                }
            }
        }
    }

    suspend fun createPlaylist(token: String, name: String, isCollaborative: Boolean = false): Result<SyncPlaylist> {
        val body = JSONObject().put("name", name).put("is_collaborative", isCollaborative)
        val response = execute(token, "POST", "/user/playlists", body)
        return response.mapCatching { parsePlaylist(JSONObject(it)) }
    }

    suspend fun renamePlaylist(token: String, serverId: String, name: String): Result<Unit> {
        val body = JSONObject().put("name", name)
        val response = execute(token, "PUT", "/user/playlists/$serverId", body)
        return response.map { Unit }
    }

    suspend fun updatePlaylist(
        token: String,
        serverId: String,
        name: String? = null,
        coverUrl: String? = null,
        isCollaborative: Boolean? = null,
    ): Result<Unit> {
        val body = JSONObject()
        if (name != null) body.put("name", name)
        if (coverUrl != null) body.put("cover_url", coverUrl)
        if (isCollaborative != null) body.put("is_collaborative", isCollaborative)
        val response = execute(token, "PUT", "/user/playlists/$serverId", body)
        return response.map { Unit }
    }

    suspend fun deletePlaylist(token: String, serverId: String): Result<Unit> {
        val response = execute(token, "DELETE", "/user/playlists/$serverId")
        return response.map { Unit }
    }

    /** Adds songs with their positions. Returns how many didn't fit the playlist's limit. */
    suspend fun addPlaylistTracks(
        token: String,
        serverId: String,
        tracks: List<Pair<SyncTrack, Int?>>,
    ): Result<Int> {
        val items = JSONArray()
        tracks.forEach { (track, position) ->
            items.put(JSONObject().put("track", trackJson(track)).put("position", position ?: JSONObject.NULL))
        }
        val body = JSONObject().put("tracks", items)
        val response = execute(token, "POST", "/user/playlists/$serverId/tracks/bulk", body)
        return response.mapCatching { JSONObject(it).optInt("over_limit") }
    }

    suspend fun removePlaylistTrack(token: String, serverId: String, trackId: String): Result<Unit> {
        val response = execute(token, "DELETE", "/user/playlists/$serverId/tracks/$trackId")
        return response.map { Unit }
    }

    /** Gets (or lazily creates) the unguessable share token for an owned playlist. Idempotent. */
    suspend fun getShareToken(token: String, serverId: String): Result<String> {
        val response = execute(token, "POST", "/user/playlists/$serverId/share")
        return response.mapCatching { JSONObject(it).optStringOrNull("share_token").orEmpty() }
    }

    /** Revokes sharing; every existing shared link immediately dies. */
    suspend fun unsharePlaylist(token: String, serverId: String): Result<Unit> {
        val response = execute(token, "DELETE", "/user/playlists/$serverId/share")
        return response.map { Unit }
    }

    // ===== Shared playlists (public, no auth) =====

    /** Fetches a shared playlist by its public share token. No auth required. */
    suspend fun getSharedPlaylist(shareToken: String): Result<SharedPlaylist> =
        withContext(Dispatchers.IO) {
            try {
                fetchShared(shareToken, BackendEndpoint.current())
            } catch (e: IOException) {
                BackendEndpoint.markFailure()
                try {
                    fetchShared(shareToken, BackendEndpoint.fallback())
                } catch (e2: IOException) {
                    Result.failure(e2)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private fun fetchShared(shareToken: String, base: String): Result<SharedPlaylist> {
        val request = Request.Builder().url("$base/share/playlists/${shareToken.trim()}").get().build()
        return client.newCall(request).execute().use { response ->
            val body = response.body?.string()
            if (!response.isSuccessful) {
                return Result.failure(BackendException(errorMessage(body, response.code), response.code))
            }
            val json = JSONObject(body)
            val owner = json.optJSONObject("owner")
            Result.success(
                SharedPlaylist(
                    id = json.optStringOrNull("id").orEmpty(),
                    name = json.optStringOrNull("name").orEmpty(),
                    coverUrl = json.optStringOrNull("cover_url"),
                    trackCount = json.optInt("track_count", 0),
                    tracks = parsePlaylistTracks(json),
                    owner =
                        SharedPlaylistOwner(
                            username = owner?.optStringOrNull("username").orEmpty().orEmpty(),
                            avatarUrl = owner?.optStringOrNull("avatar_url").orEmpty().orEmpty().ifBlank { null },
                        ),
                    isCollaborative = json.optBoolean("is_collaborative", false),
                    memberCount = json.optInt("member_count", 1),
                ),
            )
        }
    }

    suspend fun joinBlend(token: String, shareToken: String): Result<Unit> {
        val response = execute(token, "POST", "/share/playlists/${shareToken.trim()}/join")
        return response.map { Unit }
    }

    suspend fun getCollaborators(token: String, playlistId: String): Result<List<BlendCollaborator>> {
        val response = execute(token, "GET", "/user/playlists/$playlistId/collaborators")
        return response.mapCatching { body ->
            val arr = JSONObject(body).optJSONArray("collaborators") ?: return@mapCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        BlendCollaborator(
                            userId = obj.optStringOrNull("user_id").orEmpty(),
                            username = obj.optStringOrNull("username").orEmpty(),
                            avatarUrl = obj.optStringOrNull("avatar_url"),
                            isOwner = obj.optBoolean("is_owner", false),
                            addedAt = obj.optStringOrNull("added_at"),
                            isSelf = obj.optBoolean("is_self", false),
                        ),
                    )
                }
            }
        }
    }

    data class BlendCollaborator(
        val userId: String,
        val username: String,
        val avatarUrl: String?,
        val isOwner: Boolean,
        val addedAt: String? = null,
        val isSelf: Boolean = false,
    )

    suspend fun removeCollaborator(token: String, serverId: String, targetUserId: String): Result<Unit> {
        val response = execute(token, "DELETE", "/user/playlists/$serverId/collaborators/$targetUserId")
        return response.map { Unit }
    }

    data class AppNotification(
        val id: String,
        val title: String,
        val body: String,
        val type: String,
        val read: Boolean,
        val createdAt: String?,
        val data: Map<String, String>?,
    )

    suspend fun getNotifications(token: String): Result<List<AppNotification>> {
        val response = execute(token, "GET", "/user/notifications")
        return response.mapCatching { body ->
            val arr = JSONObject(body).optJSONArray("notifications") ?: return@mapCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val dataObj = obj.optJSONObject("data")
                    val dataMap = dataObj?.keys()?.asSequence()?.associateWith { dataObj.optString(it) }
                    add(
                        AppNotification(
                            id = obj.optStringOrNull("id").orEmpty(),
                            title = obj.optStringOrNull("title").orEmpty(),
                            body = obj.optStringOrNull("body").orEmpty(),
                            type = obj.optStringOrNull("type").orEmpty(),
                            read = obj.optBoolean("read", false),
                            createdAt = obj.optStringOrNull("created_at"),
                            data = dataMap,
                        ),
                    )
                }
            }
        }
    }

    suspend fun markNotificationRead(token: String, id: String): Result<Unit> {
        val response = execute(token, "PUT", "/user/notifications/$id/read", JSONObject())
        return response.map { Unit }
    }

    // ===== History =====

    suspend fun getHistory(token: String): Result<List<SyncHistoryEntry>> {
        val response = execute(token, "GET", "/user/history")
        return response.mapCatching { body ->
            val arr = JSONObject(body).optJSONArray("history") ?: return@mapCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val track = item.optJSONObject("track") ?: continue
                    add(
                        SyncHistoryEntry(
                            playedAt = item.optStringOrNull("played_at"),
                            track = parseTrack(track),
                        ),
                    )
                }
            }
        }
    }

    suspend fun addHistory(
        token: String,
        track: SyncTrack,
        playedAt: String,
    ): Result<Unit> {
        val body = JSONObject().put("track", trackJson(track)).put("played_at", playedAt)
        val response = execute(token, "POST", "/user/history", body)
        return response.map { Unit }
    }

    // ===== Recently played =====

    suspend fun getRecentlyPlayed(token: String): Result<List<SyncRecentlyPlayedEntry>> {
        val response = execute(token, "GET", "/user/recently-played")
        return response.mapCatching { body ->
            val arr = JSONObject(body).optJSONArray("recently_played") ?: return@mapCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    add(
                        SyncRecentlyPlayedEntry(
                            sourceType = item.optStringOrNull("source_type").orEmpty(),
                            sourceId = item.optStringOrNull("source_id").orEmpty(),
                            sourceName = item.optStringOrNull("source_name"),
                            sourceThumbnail = item.optStringOrNull("source_thumbnail"),
                            playedAt = item.optStringOrNull("played_at"),
                        ),
                    )
                }
            }
        }
    }

    suspend fun addRecentlyPlayed(
        token: String,
        sourceType: String,
        sourceId: String,
        sourceName: String?,
        sourceThumbnail: String?,
        playedAt: String,
    ): Result<Unit> {
        val body =
            JSONObject()
                .put("source_type", sourceType)
                .put("source_id", sourceId)
                .put("source_name", sourceName ?: JSONObject.NULL)
                .put("source_thumbnail", sourceThumbnail ?: JSONObject.NULL)
                .put("played_at", playedAt)
        val response = execute(token, "POST", "/user/recently-played", body)
        return response.map { Unit }
    }

    suspend fun clearRecentlyPlayed(token: String): Result<Unit> {
        val response = execute(token, "DELETE", "/user/recently-played")
        return response.map { Unit }
    }

    // ===== Followed artists =====

    data class SyncFollowedArtist(        val id: String,
        val name: String,
        val followedAt: String?,
    )

    suspend fun getFollowedArtists(token: String): Result<List<SyncFollowedArtist>> {
        val response = execute(token, "GET", "/user/follows")
        return response.mapCatching { body ->
            val arr = JSONObject(body).optJSONArray("artists") ?: return@mapCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    add(
                        SyncFollowedArtist(
                            id = item.optStringOrNull("id").orEmpty(),
                            name = item.optStringOrNull("name").orEmpty(),
                            followedAt = item.optStringOrNull("followed_at"),
                        ),
                    )
                }
            }
        }
    }

    suspend fun followArtist(token: String, artistId: String, artistName: String): Result<Unit> {
        val body = JSONObject().put("artist_name", artistName)
        val response = execute(token, "POST", "/user/follows/$artistId", body)
        return response.map { Unit }
    }

    suspend fun unfollowArtist(token: String, artistId: String): Result<Unit> {
        val response = execute(token, "DELETE", "/user/follows/$artistId")
        return response.map { Unit }
    }

    // ===== Taste profile / uniqueness (opt-in) =====

    suspend fun uploadTasteProfile(
        token: String,
        totalMinutes: Long,
        uniqueArtists: Int,
        topArtists: List<String>,
    ): Result<Unit> {
        val body =
            JSONObject()
                .put("total_minutes", totalMinutes)
                .put("unique_artists", uniqueArtists)
                .put("top_artists", JSONArray(topArtists))
        val response = execute(token, "POST", "/stats/profile", body)
        return response.map { Unit }
    }

    suspend fun getUniqueness(token: String): Result<SyncUniqueness> {
        val response = execute(token, "GET", "/stats/uniqueness")
        return response.mapCatching { body ->
            val obj = JSONObject(body)
            SyncUniqueness(
                score = obj.optInt("score"),
                rarity = obj.optStringOrNull("rarity").orEmpty(),
                minutesPercentile = obj.optInt("minutes_percentile"),
                contributors = obj.optInt("contributors"),
            )
        }
    }

    suspend fun deleteTasteProfile(token: String): Result<Unit> {
        val response = execute(token, "DELETE", "/stats/profile")
        return response.map { Unit }
    }

    // ===== Paystack checkout =====

    data class PaystackInit(
        val authorizationUrl: String,
        val reference: String,
    )

    suspend fun initializePaystack(token: String, planCode: String): Result<PaystackInit> {
        val body = JSONObject().put("plan_code", planCode)
        val response = execute(token, "POST", "/paystack/initialize", body)
        return response.mapCatching { responseBody ->
            val obj = JSONObject(responseBody)
            PaystackInit(
                authorizationUrl = obj.optStringOrNull("authorization_url").orEmpty(),
                reference = obj.optStringOrNull("reference").orEmpty(),
            ).takeIf { it.authorizationUrl.isNotBlank() && it.reference.isNotBlank() }
                ?: throw Exception("Bad checkout response")
        }
    }

    suspend fun verifyPaystack(token: String, reference: String): Result<Boolean> {
        val body = JSONObject().put("reference", reference)
        val response = execute(token, "POST", "/paystack/verify", body)
        return response.mapCatching { responseBody ->
            val obj = JSONObject(responseBody)
            obj.optStringOrNull("status").orEmpty() == "success" && obj.optStringOrNull("tier").orEmpty() == "premium"
        }
    }

    suspend fun getSubscriptionStatus(token: String): Result<SyncSubscriptionStatus> {
        val response = execute(token, "GET", "/paystack/status")
        return response.mapCatching { responseBody ->
            val obj = JSONObject(responseBody)
            SyncSubscriptionStatus(
                tier = obj.optStringOrNull("tier") ?: "free",
                isPro = obj.optBoolean("is_pro", false),
                expiresAt = obj.optStringOrNull("expires_at"),
                status = obj.optStringOrNull("status") ?: "active",
            )
        }
    }

    // ===== Settings =====

    suspend fun getSettings(token: String): Result<Map<String, Any?>> {
        val response = execute(token, "GET", "/user/settings")
        return response.mapCatching { body ->
            val obj = JSONObject(body).optJSONObject("settings") ?: return@mapCatching emptyMap()
            obj.keys().asSequence().associateWith { key ->
                when {
                    obj.isNull(key) -> null
                    else -> obj.get(key)
                }
            }
        }
    }

    suspend fun updateSettings(token: String, settings: Map<String, Any?>): Result<Unit> {
        val jsonBody = JSONObject()
        settings.forEach { (k, v) -> jsonBody.put(k, v ?: JSONObject.NULL) }
        val body = JSONObject().put("settings", jsonBody)
        val response = execute(token, "PUT", "/user/settings", body)
        return response.map { Unit }
    }

    // ===== AI playlist =====

    /** Asks the server to generate + resolve a playlist from a prompt (Groq key lives server-side). */
    suspend fun generateAiPlaylist(
        token: String,
        prompt: String,
        count: Int = 30,
        artist: String? = null,
        mixSimilar: Boolean = false,
    ): Result<List<SyncTrack>> {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.length < 3) {
            return Result.failure(Exception("AI prompt is too short"))
        }
        val body =
            JSONObject()
                .put("prompt", cleanPrompt.take(1024))
                .put("count", count)
                .put("artist", artist ?: JSONObject.NULL)
                .put("mix_similar", mixSimilar)
        val response = execute(token, "POST", "/ai/generate-playlist", body, aiClient)
        return response.mapCatching { body ->
            val arr = JSONObject(body).optJSONArray("tracks") ?: return@mapCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { add(parseTrack(it)) }
                }
            }
        }
    }

    /** Best-effort artist detection for the AI playlist flow (one search, no LLM). */
    suspend fun detectArtist(token: String, prompt: String): Result<SyncArtist?> {
        val body = JSONObject().put("prompt", prompt)
        val response = execute(token, "POST", "/ai/detect-artist", body)
        return response.mapCatching { body ->
            val artist = JSONObject(body).optJSONObject("artist") ?: return@mapCatching null
            SyncArtist(
                name = artist.optStringOrNull("name").orEmpty(),
                browseId = artist.optStringOrNull("browse_id").orEmpty(),
            ).takeIf { it.name.isNotBlank() }
        }
    }

    // ===== Feed (new releases + upcoming concerts) =====

    suspend fun getFeedReleases(token: String): Result<List<FeedRelease>> {
        val response = execute(token, "GET", "/feed/releases")
        return response.mapCatching { body ->
            val arr = JSONObject(body).optJSONArray("releases") ?: return@mapCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    add(
                        FeedRelease(
                            artistName = item.optStringOrNull("artist_name").orEmpty(),
                            source = item.optStringOrNull("source").orEmpty(),
                            sourceId = item.optStringOrNull("source_id").orEmpty(),
                            title = item.optStringOrNull("title").orEmpty(),
                            releaseDate = item.optStringOrNull("release_date"),
                            albumType = item.optStringOrNull("album_type").orEmpty(),
                            artwork = item.optStringOrNull("artwork"),
                            url = item.optStringOrNull("url"),
                            trackCount = item.optInt("track_count", 0),
                        ),
                    )
                }
            }
        }
    }

    suspend fun getFeedEvents(token: String): Result<List<FeedEvent>> {
        val response = execute(token, "GET", "/feed/events")
        return response.mapCatching { body ->
            parseFeedEvents(body)
        }
    }

    suspend fun getFeedDiscoverEvents(token: String): Result<List<FeedEvent>> {
        val response = execute(token, "GET", "/feed/events/discover")
        return response.mapCatching { body ->
            parseFeedEvents(body)
        }
    }

    private fun parseFeedEvents(body: String): List<FeedEvent> {
        val arr = JSONObject(body).optJSONArray("events") ?: return emptyList()
        return buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    add(
                        FeedEvent(
                            source = item.optStringOrNull("source").orEmpty(),
                            sourceId = item.optStringOrNull("source_id").orEmpty(),
                            title = item.optStringOrNull("title").orEmpty(),
                            artistName = item.optStringOrNull("artist_name"),
                            url = item.optStringOrNull("url"),
                            startTime = item.optStringOrNull("start_time"),
                            endTime = item.optStringOrNull("end_time"),
                            venue = item.optStringOrNull("venue"),
                            city = item.optStringOrNull("city"),
                            country = item.optStringOrNull("country"),
                            image = item.optStringOrNull("image"),
                            ticketUrl = item.optStringOrNull("ticket_url"),
                            soldOut = item.optBoolean("sold_out", false),
                            description = item.optStringOrNull("description"),
                        ),
                    )
                }
            }
        }
    }

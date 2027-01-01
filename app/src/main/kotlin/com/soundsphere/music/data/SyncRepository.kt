/**
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.data

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.soundsphere.music.R
import com.soundsphere.music.api.AuthService
import com.soundsphere.music.api.BackendException
import com.soundsphere.music.api.SyncArtist
import com.soundsphere.music.api.SyncHistoryEntry
import com.soundsphere.music.api.SyncPlaylist
import com.soundsphere.music.api.SyncService
import com.soundsphere.music.api.SyncTrack
import com.soundsphere.music.api.SyncUniqueness
import com.soundsphere.music.api.UnauthorizedException
import com.soundsphere.music.api.isRetryable
import com.soundsphere.music.constants.AiPlaylistConsentKey
import com.soundsphere.music.constants.FollowBackfillDoneKey
import com.soundsphere.music.constants.DarkModeKey
import com.soundsphere.music.constants.DynamicThemeKey
import com.soundsphere.music.constants.HideExplicitKey
import com.soundsphere.music.constants.PauseListenHistoryKey
import com.soundsphere.music.constants.PauseSearchHistoryKey
import com.soundsphere.music.constants.PureBlackKey
import com.soundsphere.music.constants.SelectedThemeColorKey
import com.soundsphere.music.constants.SoundsphereAvatarUrlKey
import com.soundsphere.music.constants.SoundsphereEmailKey
import com.soundsphere.music.constants.SoundsphereUsernameKey
import com.soundsphere.music.db.MusicDatabase
import com.soundsphere.music.db.entities.Event
import com.soundsphere.music.db.entities.PlaylistEntity
import com.soundsphere.music.db.entities.PlaylistSongMap
import com.soundsphere.music.db.entities.RecentlyPlayedEntity
import com.soundsphere.music.db.entities.SongEntity
import com.soundsphere.music.utils.NetworkConnectivityObserver
import com.soundsphere.music.utils.dataStore
import com.soundsphere.music.utils.safeDataStoreEdit
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import timber.log.Timber
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async
import androidx.annotation.StringRes

/**
 * Master switch for the paywall.
 *
 * While false, Pro features are unlocked for everyone and no purchase UI is
 * offered; the server still enforces every real cap, so this only changes what
 * the app shows. Flip to true once billing is live.
 */
const val PAYMENTS_ENABLED = false

/**
 * Background account-data sync with the Soundsphere backend (/user endpoints).
 *
 * This is intentionally decoupled from the YouTube/Metrolist sync pipeline
 * (`SyncUtils`): it only touches its own DataStore key and the backend JWT,
 * never the YouTube session cookies or account keys.
 *
 * Semantics are local-first with a union merge:
 *  - local changes are pushed to the server immediately (write-through),
 *    retried a few times with backoff, and never block the UI;
 *  - pulls add remote data locally, and remove a like, followed artist, playlist
 *    or playlist song only when the server had it at the last sync and no longer
 *    does ([SyncSnapshot]). Things the server never had are never deleted;
 *  - on HTTP 401 the stored token is cleared and the account gate reappears
 *    (the MainActivity auth effect reacts to [AuthRepository.isLoggedIn]).
 */
@Singleton
class SyncRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val authRepository: AuthRepository,
    private val database: MusicDatabase,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Serializes full pulls so concurrent triggers (like toggles, periodic sync)
    // can't interleave or leave isSyncing stuck mid-flight.
    private val pullMutex = Mutex()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _lastSyncError = MutableStateFlow<String?>(null)
    val lastSyncError: StateFlow<String?> = _lastSyncError.asStateFlow()

    /**
     * Premium subscription flag, refreshed at startup and after checkout.
     * UI hint only — the server enforces caps, rooted clients bypass UI.
     */
    private val _isPremium = MutableStateFlow(false)
    val isPremium: StateFlow<Boolean> = _isPremium.asStateFlow()

    fun refreshPremiumStatus() {
        if (!PAYMENTS_ENABLED) {
            _isPremium.value = false
            return
        }
        scope.launch {
            val token = authRepository.getToken()
            if (token == null) {
                _isPremium.value = false
                return@launch
            }
            SyncService.getSubscriptionStatus(token)
                .onSuccess { _isPremium.value = it.isPro }
                .onFailure { /* keep last known; offline keeps working */ }
        }
    }

    /**
     * Sliding session: swap the stored token for a fresh one once it is a day old,
     * so anyone who keeps opening the app is never signed out.
     */
    fun refreshSessionIfNeeded() {
        scope.launch {
            val token = authRepository.getToken() ?: return@launch
            if (!shouldRefreshToken(token)) return@launch
            AuthService.refreshSession(token)
                .onSuccess { fresh ->
                    // The user may have signed out or switched accounts meanwhile.
                    if (authRepository.getToken() == token) authRepository.saveToken(fresh)
                }
                .onFailure { /* keep old token until it truly dies */ }
        }
    }

    private val _notifications = MutableStateFlow<List<SyncService.AppNotification>>(emptyList())
    val notifications: StateFlow<List<SyncService.AppNotification>> = _notifications.asStateFlow()

    suspend fun refreshNotifications(): Result<Unit> {
        val token = sessionToken() ?: return Result.failure(Exception("Not signed in"))
        return SyncService.getNotifications(token)
            .onSuccess { _notifications.value = it }
            .onFailure { handleFailure(it) }
            .map { }
    }

    /** Marks everything as read; stops at the first failure so the rest stays unread. */
    fun markNotificationsRead() {
        scope.launch {
            val token = sessionToken() ?: return@launch
            for (id in _notifications.value.filterNot { it.read }.map { it.id }) {
                if (SyncService.markNotificationRead(token, id).onFailure { handleFailure(it) }.isFailure) break
                _notifications.update { list -> list.map { if (it.id == id) it.copy(read = true) else it } }
            }
        }
    }

    /** The playlist on this phone that belongs to a playlist id on the server. */
    fun localPlaylistId(serverId: String): String? =
        _serverPlaylistIds.value.entries.firstOrNull { it.value == serverId }?.key

    private val _serverPlaylistIds = MutableStateFlow<Map<String, String>>(emptyMap())

    // Server ids of playlists deleted on this device, so pulls don't bring them back.
    private val deletedPlaylists = StoredIds(DELETED_PLAYLISTS_KEY)

    /** Emits when a synced playlist was deleted and a slot freed; value = current unsynced local playlists. */
    private val _playlistSlotFreed = kotlinx.coroutines.flow.MutableSharedFlow<List<PlaylistEntity>>(
        extraBufferCapacity = 1,
    )
    val playlistSlotFreed: kotlinx.coroutines.flow.SharedFlow<List<PlaylistEntity>> = _playlistSlotFreed

    fun canSyncNewPlaylist(): Boolean = _serverPlaylistIds.value.size < PLAYLIST_SYNC_LIMIT

    suspend fun getUnsyncedPlaylists(): List<PlaylistEntity> {
        val syncedIds = _serverPlaylistIds.value.keys
        return database.playlistEntitiesByNameAsc().filter { it.id !in syncedIds }
    }

    // Outbox: changes stay in these sets, across restarts, until the server has
    // accepted them or refused them for good. Pulls leave the affected rows alone
    // so stale server data never undoes them.
    private val pendingLikes = StoredIds(PENDING_LIKES_KEY)
    private val pendingPlaylists = StoredIds(PENDING_PLAYLISTS_KEY) // created or renamed, local ids
    private val pendingPlaylistDeletes = StoredIds(PENDING_PLAYLIST_DELETES_KEY) // server ids
    private val pendingTrackAdds = StoredIds(PENDING_PLAYLIST_TRACK_ADDS_KEY) // "playlistId|songId"
    private val pendingTrackRemoves = StoredIds(PENDING_PLAYLIST_TRACK_REMOVES_KEY) // "playlistId|songId"
    private val pendingHistory = StoredIds(PENDING_HISTORY_KEY) // "songId|time played"

    private val snapshots = SyncSnapshotStore(File(context.filesDir, "sync_snapshot.json"))

    // Playlist changes depend on each other (create before add), so they go out in order.
    private val playlistMutex = Mutex()
    private val historyMutex = Mutex()
    private val ownerMutex = Mutex()
    private var syncOwner: String? = null

    /** Ids kept in memory and mirrored to the settings store. */
    private inner class StoredIds(private val key: Preferences.Key<String>) {
        private val ids = MutableStateFlow<Set<String>>(emptySet())
        val value: Set<String> get() = ids.value
        val size: Flow<Int> = ids.map { it.size }

        operator fun contains(id: String) = id in ids.value

        fun load(prefs: Preferences) = ids.update { parseIdSet(prefs[key]) + it }

        fun add(vararg items: String) = change { it + items }

        fun remove(vararg items: String) = change { it - items.toSet() }

        fun change(transform: (Set<String>) -> Set<String>) {
            ids.update(transform)
            scope.launch {
                stateLoaded.join()
                // Reads the latest value, so writes that overlap still end up right.
                context.safeDataStoreEdit { it[key] = setIdToJson(ids.value) }
            }
        }

        fun clear(prefs: MutablePreferences) {
            ids.value = emptySet()
            prefs.remove(key)
        }
    }

    private val storedIds =
        listOf(
            deletedPlaylists,
            pendingLikes,
            pendingPlaylists,
            pendingPlaylistDeletes,
            pendingTrackAdds,
            pendingTrackRemoves,
            pendingHistory,
        )

    /** How many changes still have to reach the server. */
    val pendingChanges: StateFlow<Int> =
        combine((storedIds - deletedPlaylists).map { it.size }) { it.sum() }
            .stateIn(scope, SharingStarted.Eagerly, 0)

    /** When everything last synced without a problem, in epoch milliseconds. */
    val lastSyncedAt: StateFlow<Long?> =
        context.dataStore.data
            .map { it[LAST_SYNCED_KEY] }
            .stateIn(scope, SharingStarted.Eagerly, null)

    /**
     * Account-level settings that follow the user across devices. Playback and
     * device-specific preferences are intentionally excluded.
     */
    private val syncedSettingsKeys: List<Pair<Preferences.Key<*>, String>> =
        listOf(
            Pair<Preferences.Key<*>, String>(DarkModeKey, "dark_mode"),
            Pair<Preferences.Key<*>, String>(SelectedThemeColorKey, "theme_color"),
            Pair<Preferences.Key<*>, String>(PureBlackKey, "pure_black"),
            Pair<Preferences.Key<*>, String>(DynamicThemeKey, "dynamic_theme"),
            Pair<Preferences.Key<*>, String>(AiPlaylistConsentKey, AI_CONSENT_SETTING),
            Pair<Preferences.Key<*>, String>(HideExplicitKey, "hide_explicit"),
            Pair<Preferences.Key<*>, String>(PauseListenHistoryKey, "pause_listen_history"),
            Pair<Preferences.Key<*>, String>(PauseSearchHistoryKey, "pause_search_history"),
        )

    private fun syncedSettings(prefs: Preferences): Map<String, Any?> = syncedSettingsKeys.associate { (key, name) -> name to prefs[key] }

    private val stateLoaded: Job =
        scope.launch {
            val prefs = context.dataStore.data.first()
            _serverPlaylistIds.value = parsePlaylistMap(prefs[PLAYLIST_MAP_KEY])
            storedIds.forEach { it.load(prefs) }
        }

    init {
        // Watch the key settings and push changes to the server (debounced).
        // The last-pushed snapshot is only recorded while signed in, so the
        // current values are re-pushed after a fresh login.
        scope.launch {
            var lastPushed: Map<String, Any?>? = null
            context.dataStore.data
                .map(::syncedSettings)
                .distinctUntilChanged()
                .debounce(1500)
                .collect { settings ->
                    if (authRepository.getToken() == null || settings == lastPushed) return@collect
                    lastPushed = settings
                    pushSettings(settings)
                }
        }
        // Changes made offline go out as soon as there is a connection again.
        scope.launch {
            NetworkConnectivityObserver(context).networkStatus
                .distinctUntilChanged()
                .drop(1) // the state at launch, when a full sync runs anyway
                .debounce(RECONNECT_DELAY_MS)
                .filter { connected -> connected && pendingChanges.value > 0 }
                .collect {
                    val token = sessionToken() ?: return@collect
                    pullMutex.withLock { runPullStage("pending changes") { sendPendingChanges(token) } }
                }
        }
    }

    /** Session token, once the saved sync state is available. */
    private suspend fun sessionToken(): String? {
        stateLoaded.join()
        return authRepository.getToken()?.also { claimSyncState(it) }
    }

    /**
     * The saved sync state (playlist mapping and unsent changes) belongs to one
     * account. It survives an expired session, so nothing is lost when the same
     * user signs in again, and is dropped when someone else does.
     */
    private suspend fun claimSyncState(token: String) =
        ownerMutex.withLock {
            val userId = tokenClaims(token)?.optString("sub").orEmpty()
            if (userId.isEmpty() || userId == syncOwner) return@withLock
            val previousOwner = context.dataStore.data.first()[SYNC_OWNER_KEY]
            if (previousOwner != null && previousOwner != userId) clearAllSyncState()
            context.safeDataStoreEdit { it[SYNC_OWNER_KEY] = userId }
            syncOwner = userId
        }

    // ===== Public API (fire-and-forget, called from UI / service) =====

    /** Full pull after login or app start: likes, playlists and history. */
    fun onLoggedIn() {
        scope.launch { pullAll() }
    }

    fun syncNow() = onLoggedIn()

    /**
     * Caches the Soundsphere account profile (email + username + avatar) fetched from
     * /auth/me or the login response so the sidebar can show the signed-in user even
     * when no YouTube account is linked. Fire-and-forget.
     */
    fun cacheAccountProfile(email: String, username: String, avatarUrl: String? = null) {
        scope.launch {
            context.safeDataStoreEdit { prefs ->
                if (email.isNotBlank()) prefs[SoundsphereEmailKey] = email
                if (username.isNotBlank()) prefs[SoundsphereUsernameKey] = username
                if (!avatarUrl.isNullOrBlank()) {
                    prefs[SoundsphereAvatarUrlKey] = avatarUrl
                } else if (prefs[SoundsphereAvatarUrlKey] == "null") {
                    // Older versions saved a missing avatar as the text "null".
                    prefs.remove(SoundsphereAvatarUrlKey)
                }
            }
        }
    }

    /** Called from every like/unlike path (funnelled through SyncUtils.likeSong). */
    fun likeChanged(song: SongEntity) {
        if (!isLoggedIn) return
        pendingLikes.add(song.id)
        scope.launch { sessionToken()?.let { pushLike(it, song) } }
    }

    /** Called when a playback event is recorded locally. */
    fun historyAdded(songId: String) {
        if (!isLoggedIn) return
        val play = "$songId|${Instant.now()}"
        pendingHistory.change { (it + play).toList().takeLast(MAX_PENDING_HISTORY).toSet() }
        scope.launch { sessionToken()?.let { sendPendingHistory(it) } }
    }

    /**
     * Called when a "recently played" entry is recorded locally (a song that was
     * actually listened to, or a playlist/album/artist playback started from).
     * Fire-and-forget; the server upserts on (user, type, id) so replaying the
     * same item just moves it to the top.
     */
    fun recentlyPlayedAdded(entry: RecentlyPlayedEntity) {
        scope.launch { pushRecentlyPlayed(entry) }
    }

    fun playlistCreated(playlist: PlaylistEntity) = queuePlaylist(playlist)

    /** For callers whose own coroutine scope may already be gone, such as a closing dialog. */
    fun playlistCreated(playlistId: String) {
        scope.launch { database.playlist(playlistId).first()?.playlist?.let { queuePlaylist(it) } }
    }

    fun playlistRenamed(playlist: PlaylistEntity) = queuePlaylist(playlist)

    private fun queuePlaylist(playlist: PlaylistEntity) {
        if (!isLoggedIn) return
        pendingPlaylists.add(playlist.id)
        launchPlaylistPush { token ->
            pushPlaylist(token, playlist)
            sendPendingTrackAdds(token)
        }
    }

    fun playlistDeleted(playlist: PlaylistEntity) {
        if (!isLoggedIn) return
        pendingPlaylists.remove(playlist.id)
        dropPendingTracks(playlist.id)
        markPlaylistDeleted(playlist.id)
        launchPlaylistPush { token ->
            // Again: a create that was still running may have finished meanwhile.
            markPlaylistDeleted(playlist.id)
            sendPendingPlaylistDeletes(token)
        }
    }

    /**
     * Called after songs were added to a playlist on this device. Playlists linked
     * to YouTube sync through YouTube instead and are skipped.
     */
    fun playlistTracksAdded(playlist: PlaylistEntity, songIds: List<String>) {
        if (!isLoggedIn || playlist.browseId != null || songIds.isEmpty()) return
        pendingTrackAdds.change { it + songIds.map { songId -> trackKey(playlist.id, songId) } }
        launchPlaylistPush { sendPendingTrackAdds(it) }
    }

    fun playlistTrackRemoved(playlistId: String, songId: String) {
        if (!isLoggedIn) return
        val key = trackKey(playlistId, songId)
        pendingTrackAdds.remove(key)
        pendingTrackRemoves.add(key)
        launchPlaylistPush { sendPendingTrackRemoves(it) }
    }

    private fun launchPlaylistPush(block: suspend (token: String) -> Unit) {
        scope.launch {
            playlistMutex.withLock { sessionToken()?.let { block(it) } }
        }
    }

    // ===== Pull (server -> local, union merge) =====

    private suspend fun pullAll() {
        // Queue behind any in-flight pull instead of silently dropping a
        // login-triggered sync: the whole point of onLoggedIn() is that the
        // account data must reach this device, so a concurrent pull must never
        // swallow it.
        pullMutex.withLock {
            val token = sessionToken() ?: return@withLock
            _isSyncing.value = true
            _lastSyncError.value = null
            try {
                // Each stage is isolated so one failed pull (e.g. a malformed
                // remote row) can never abort the rest of the sync.
                runPullStage("pending changes") { sendPendingChanges(token) }
                runPullStage("likes") { pullLikes(token) }
                runPullStage("playlists") { playlistMutex.withLock { pullPlaylists(token) } }
                runPullStage("history") { pullHistory(token) }
                runPullStage("recently played") { pullRecentlyPlayed(token) }
                runPullStage("followed artists") { pullFollowedArtists(token) }
                runPullStage("settings") { pullSettings(token) }
                refreshNotifications()
                if (_lastSyncError.value == null && authRepository.getToken() != null) {
                    context.safeDataStoreEdit { it[LAST_SYNCED_KEY] = System.currentTimeMillis() }
                }
            } finally {
                _isSyncing.value = false
            }
        }
    }

    private suspend fun runPullStage(stage: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            Timber.w(e, "Pull stage '$stage' failed; continuing with remaining stages")
            _lastSyncError.value = e.message ?: "Pull $stage failed"
        }
    }

    /**
     * Sends everything left over from earlier. Each step returns false when the
     * server can't be reached, which ends the round instead of waiting out the
     * retries for every single change.
     */
    private suspend fun sendPendingChanges(token: String) {
        val playlistsSent =
            playlistMutex.withLock {
                sendPendingPlaylists(token) &&
                    sendPendingPlaylistDeletes(token) &&
                    sendPendingTrackRemoves(token) &&
                    sendPendingTrackAdds(token)
            }
        if (playlistsSent && sendPendingLikes(token)) sendPendingHistory(token)
    }

    private suspend fun sendPendingLikes(token: String): Boolean {
        for (songId in pendingLikes.value) {
            val song = database.songEntity(songId)
            if (song == null) {
                pendingLikes.remove(songId)
            } else if (!pushLike(token, song)) {
                return false
            }
        }
        return true
    }

    private suspend fun sendPendingPlaylists(token: String): Boolean {
        for (id in pendingPlaylists.value) {
            val playlist = database.playlist(id).first()?.playlist
            if (playlist == null) {
                pendingPlaylists.remove(id)
            } else if (!pushPlaylist(token, playlist)) {
                return false
            }
        }
        return true
    }

    private suspend fun sendPendingPlaylistDeletes(token: String): Boolean {
        for (serverId in pendingPlaylistDeletes.value) {
            val result = retryNetwork { SyncService.deletePlaylist(token, serverId) }
            val gone = result.isSuccess || result.isNotFound()
            if (!gone && !isSettled(result, "Delete playlist failed for $serverId")) return false
            pendingPlaylistDeletes.remove(serverId)
            if (gone) {
                // Slot freed: offer to sync a playlist that is only on this device.
                val unsynced = getUnsyncedPlaylists()
                if (unsynced.isNotEmpty()) _playlistSlotFreed.tryEmit(unsynced)
            }
        }
        return true
    }

    private suspend fun sendPendingTrackRemoves(token: String): Boolean {
        for (key in pendingTrackRemoves.value) {
            val songId = key.substringAfter('|')
            val serverId = serverIdOrNull(key.substringBefore('|'))
            if (serverId != null) {
                val result = retryNetwork { SyncService.removePlaylistTrack(token, serverId, songId) }
                if (!result.isNotFound() && !isSettled(result, "Remove playlist track failed for $songId")) return false
            }
            pendingTrackRemoves.remove(key)
        }
        return true
    }

    private suspend fun sendPendingTrackAdds(token: String): Boolean {
        val byPlaylist = pendingTrackAdds.value.groupBy { it.substringBefore('|') }
        for ((playlistId, keys) in byPlaylist) {
            for (chunk in keys.chunked(MAX_TRACKS_PER_REQUEST)) {
                if (!sendTrackAdds(token, playlistId, chunk)) return false
            }
        }
        return true
    }

    private suspend fun sendTrackAdds(token: String, playlistId: String, chunk: List<String>): Boolean {
        // Removed again, or its playlist was deleted or full, while this ran.
        val keys = chunk.filter { it in pendingTrackAdds }
        // Without a server id the playlist isn't synced; creating it queues all its songs.
        val serverId = serverIdOrNull(playlistId)
        val tracks =
            keys.mapNotNull { key ->
                val songId = key.substringAfter('|')
                // Forward the LOCAL position so the server order matches what the
                // user sees (Top/bottom setting).
                syncTrack(songId)?.let { it to database.playlistTrackPosition(playlistId, songId) }
            }
        if (serverId != null && tracks.isNotEmpty()) {
            val result = retryNetwork { SyncService.addPlaylistTracks(token, serverId, tracks) }
            if (!isSettled(result, "Push playlist songs failed for $playlistId")) return false
            if (result.isFailure || result.getOrDefault(0) > 0) {
                // The playlist is gone or full, so the rest can't be added either.
                if (result.isSuccess) _lastSyncError.value = context.getString(R.string.playlist_sync_songs_limit)
                dropPendingAdds(playlistId)
            }
        }
        pendingTrackAdds.remove(*keys.toTypedArray())
        return true
    }

    private suspend fun sendPendingHistory(token: String): Boolean =
        historyMutex.withLock {
            for (play in pendingHistory.value) {
                val songId = play.substringBefore('|')
                val track = syncTrack(songId)
                if (track != null) {
                    val result = retryNetwork { SyncService.addHistory(token, track, play.substringAfter('|')) }
                    if (!isSettled(result, "Push history failed for $songId")) return@withLock false
                }
                pendingHistory.remove(play)
            }
            true
        }

    /**
     * True when a push needs no further attempt: it was accepted, or refused in a
     * way that retrying won't change. False when it should stay in the outbox.
     */
    private fun isSettled(result: Result<*>, failureMessage: String): Boolean {
        val error = result.exceptionOrNull() ?: return true
        if (handleFailure(error)) return false
        reportError(failureMessage, error)
        return !error.isRetryable()
    }

    private fun Result<*>.isNotFound() = (exceptionOrNull() as? BackendException)?.code == 404

    private suspend fun pullLikes(token: String) {
        val result = retryNetwork { SyncService.getLiked(token) }
        if (result.isFailure) {
            if (handleFailure(result.exceptionOrNull())) return
            reportError("Pull likes failed", result.exceptionOrNull())
            return
        }
        val now = LocalDateTime.now()
        val serverIds = result.getOrThrow().mapTo(mutableSetOf()) { it.track.id }
        val knownIds = snapshots.read().likes
        for (id in SyncSnapshot.removedElsewhere(knownIds, serverIds)) {
            if (id in pendingLikes) continue
            val local = database.songEntity(id) ?: continue
            if (local.liked) database.update(local.copy(liked = false, likedDate = null))
        }
        for (entry in result.getOrThrow()) {
            val remote = entry.track
            // Local offline intent wins until it reaches the server
            if (remote.id in pendingLikes) continue
            val likedDate = parseServerTimestamp(entry.likedAt) ?: now
            val local = database.songEntity(remote.id)
            if (local == null) {
                database.insertSongWithArtists(
                    remote.toSongEntity(liked = true, likedDate = likedDate),
                    listOfNotNull(remote.artist.takeIf { it.isNotBlank() }),
                )
            } else if (!local.liked) {
                database.update(local.copy(liked = true, likedDate = local.likedDate ?: likedDate))
            }
        }
        if (!SyncSnapshot.isSuspicious(knownIds, serverIds)) snapshots.update { it.copy(likes = serverIds) }
    }

    private suspend fun pullPlaylists(token: String) {
        val result = retryNetwork { SyncService.getPlaylists(token) }
        if (result.isFailure) {
            if (handleFailure(result.exceptionOrNull())) return
            reportError("Pull playlists failed", result.exceptionOrNull())
            return
        }
        val serverTracks = result.getOrThrow().associate { p -> p.id to p.tracks.mapTo(mutableSetOf()) { it.track.id }.toSet() }
        val knownTracks = snapshots.read().playlists
        for (serverId in SyncSnapshot.removedElsewhere(knownTracks.keys, serverTracks.keys)) removeDeletedPlaylist(serverId)

        val localPlaylists = database.playlistEntitiesByNameAsc().toMutableList()
        // Reverse the localId -> serverId mapping into serverId -> localId so a
        // pulled server playlist resolves to its existing local copy by id
        // first, instead of always falling through to a (collision-prone) name
        // match. The map is mutated as new playlists are created below.
        val serverIdToLocalId =
            _serverPlaylistIds.value.entries.associate { (localId, serverId) -> serverId to localId }.toMutableMap()
        for (server in result.getOrThrow()) {
            // Tombstone: skip playlists the user explicitly deleted on this device
            // (unless they joined that Blend again, which stores it under its server id).
            if (server.id in deletedPlaylists && localPlaylists.none { it.id == server.id }) continue
            // 1) Exact match through the persisted mapping. This is the primary
            //    key: it keeps a renamed remote playlist bound to the same local
            //    copy and stops two same-named server playlists (e.g. "nf home"
            //    created on two devices) from collapsing into one local row.
            val mappedLocalId = serverIdToLocalId[server.id]
            val existing =
                mappedLocalId?.let { localId -> localPlaylists.firstOrNull { it.id == localId } }
                    // 2) Name fallback only when the candidate local playlist is
                    //    not already claimed by a different server playlist.
                    ?: localPlaylists.firstOrNull {
                        it.name == server.name && _serverPlaylistIds.value[it.id] == null
                    }
            val local: PlaylistEntity
            if (existing == null) {
                // New remote playlist. A bookmark timestamp is required: every
                // Library playlist query filters on bookmarkedAt IS NOT NULL, so
                // without it pulled playlists would be stored yet never shown.
                local =
                    PlaylistEntity(
                        name = server.name,
                        bookmarkedAt = LocalDateTime.now(),
                        isLocal = true,
                        isCollaborative = server.isCollaborative,
                        thumbnailUrl = server.coverUrl,
                    )
                database.insert(local)
                localPlaylists.add(local)
            } else {
                local = existing
                var updated = local
                // A rename or Blend switch still waiting to be sent wins over the server.
                val hasPendingEdit = local.id in pendingPlaylists
                if (!hasPendingEdit && local.name != server.name) updated = updated.copy(name = server.name, lastUpdateTime = LocalDateTime.now())
                if (!hasPendingEdit && local.isCollaborative != server.isCollaborative) updated = updated.copy(isCollaborative = server.isCollaborative)
                if (local.thumbnailUrl != server.coverUrl && (server.coverUrl != null || local.thumbnailUrl == "null")) updated = updated.copy(thumbnailUrl = server.coverUrl)
                if (updated != local) database.update(updated)
            }
            savePlaylistMapping(local.id, server.id)
            serverIdToLocalId[server.id] = local.id

            val removedTracks = SyncSnapshot.removedElsewhere(knownTracks[server.id].orEmpty(), serverTracks.getValue(server.id))
            for (songId in removedTracks) {
                if (trackKey(local.id, songId) !in pendingTrackAdds) database.deleteSongFromPlaylist(local.id, songId)
            }
            val existingSongIds = database.playlistSongIds(local.id).toSet()
            for (playlistTrack in server.tracks) {
                val remote = playlistTrack.track
                if (remote.id in existingSongIds) {
                    // Heal attribution on rows saved before added_by existed.
                    val remoteAddedBy = playlistTrack.addedByUserId
                    if (remoteAddedBy != null) {
                        database.backfillTrackAddedBy(local.id, remote.id, remoteAddedBy)
                    }
                    continue
                }
                // Offline delete wins — don't re-add a track that is pending delete
                if (trackKey(local.id, remote.id) in pendingTrackRemoves) continue
                if (database.songEntity(remote.id) == null) {
                    database.insertSongWithArtists(
                        remote.toSongEntity(liked = false, likedDate = null),
                        listOfNotNull(remote.artist.takeIf { it.isNotBlank() }),
                    )
                }
                if (remote.id !in existingSongIds) {
                    database.insert(
                        PlaylistSongMap(
                            playlistId = local.id,
                            songId = remote.id,
                            position = playlistTrack.position,
                            addedByUserId = playlistTrack.addedByUserId,
                        ),
                    )
                }
            }
        }
        if (!SyncSnapshot.isSuspicious(knownTracks.keys, serverTracks.keys)) {
            snapshots.update { snapshot ->
                snapshot.copy(
                    playlists =
                        serverTracks.mapValues { (id, tracks) ->
                            knownTracks[id]?.takeIf { SyncSnapshot.isSuspicious(it, tracks) } ?: tracks
                        },
                )
            }
        }
    }

    /** The playlist was deleted on another device, or the user is no longer in that Blend. */
    private suspend fun removeDeletedPlaylist(serverId: String) {
        val localId = localPlaylistId(serverId) ?: serverId
        // An edit made here that hasn't been sent yet keeps the playlist.
        if (localId in pendingPlaylists || pendingTrackAdds.value.any { it.substringBefore('|') == localId }) return
        val playlist = database.playlist(localId).first()?.playlist
        removePlaylistMapping(localId)
        dropPendingTracks(localId)
        if (playlist != null) database.delete(playlist)
    }

    private suspend fun pullHistory(token: String) {
        val result = retryNetwork { SyncService.getHistory(token) }
        if (result.isFailure) {
            if (handleFailure(result.exceptionOrNull())) return
            reportError("Pull history failed", result.exceptionOrNull())
            return
        }
        val existingSongIds = database.events().first().map { it.event.songId }.toSet()
        for (entry in result.getOrThrow()) {
            val remote = entry.track
            if (remote.id in existingSongIds) continue
            if (database.songEntity(remote.id) == null) {
                database.insertSongWithArtists(
                    remote.toSongEntity(liked = false, likedDate = null),
                    listOfNotNull(remote.artist.takeIf { it.isNotBlank() }),
                )
            }
            database.insert(
                Event(
                    songId = remote.id,
                    timestamp = parseServerTimestamp(entry.playedAt) ?: LocalDateTime.now(),
                    playTime = 0L,
                ),
            )
        }
    }

    // ===== Push (local -> server, write-through) =====

    /**
     * Replace-with-latest pull: unlike the union-merge stages, recently played is
     * a bounded recency list, so the local table is fully replaced by the server's
     * most recent snapshot. Old entries fall away on every device instead of
     * accumulating forever.
     */
    private suspend fun pullRecentlyPlayed(token: String) {
        val result = retryNetwork { SyncService.getRecentlyPlayed(token) }
        if (result.isFailure) {
            if (handleFailure(result.exceptionOrNull())) return
            reportError("Pull recently played failed", result.exceptionOrNull())
            return
        }
        val remote = result.getOrThrow()
            .filter { it.sourceType.isNotBlank() && it.sourceId.isNotBlank() }
            .map { entry ->
                RecentlyPlayedEntity(
                    id = java.util.UUID.randomUUID().toString(),
                    sourceType = entry.sourceType,
                    sourceId = entry.sourceId,
                    sourceName = entry.sourceName,
                    sourceThumbnail = entry.sourceThumbnail,
                    playedAt = parseServerTimestamp(entry.playedAt) ?: LocalDateTime.now(),
                )
            }
        database.withTransaction {
            // Replace-with-latest: the whole local table mirrors the server's
            // most recent snapshot; old entries fall away on every device.
            database.clearRecentlyPlayed()
            database.insertRecentlyPlayed(remote)
        }
    }

    /** Returns false when the like should be sent again later. */
    private suspend fun pushLike(token: String, song: SongEntity): Boolean {
        val result =
            retryNetwork {
                if (song.liked) {
                    SyncService.likeTrack(token, syncTrack(song.id) ?: song.toSyncTrack(artist = ""))
                } else {
                    SyncService.unlikeTrack(token, song.id)
                }
            }
        val settled = isSettled(result, "Push like failed for ${song.id}")
        if (settled) {
            pendingLikes.remove(song.id)
        } else if (isLoggedIn) {
            pendingLikes.add(song.id)
        }
        return settled
    }

    private suspend fun pushRecentlyPlayed(entry: RecentlyPlayedEntity) {
        val token = authRepository.getToken() ?: return
        val result =
            retryNetwork {
                SyncService.addRecentlyPlayed(
                    token = token,
                    sourceType = entry.sourceType,
                    sourceId = entry.sourceId,
                    sourceName = entry.sourceName,
                    sourceThumbnail = entry.sourceThumbnail,
                    playedAt = Instant.now().toString(),
                )
            }
        if (result.isFailure) {
            // Best-effort: a missed recently-played push is harmless, the next
            // play of the same item re-upserts it. Never queue retries.
            if (handleFailure(result.exceptionOrNull())) return
            reportError("Push recently played failed for ${entry.sourceType}:${entry.sourceId}", result.exceptionOrNull())
        }
    }

    /**
     * Creates the playlist on the server, or updates its name and Blend state.
     * Songs of a new playlist are queued for [sendPendingTrackAdds]. Returns false
     * when it should be sent again later. Call with [playlistMutex] held.
     */
    private suspend fun pushPlaylist(token: String, playlist: PlaylistEntity): Boolean {
        val serverId = serverIdOrNull(playlist.id)
        val result: Result<*> =
            if (serverId != null) {
                retryNetwork {
                    SyncService.updatePlaylist(
                        token,
                        serverId,
                        name = playlist.name,
                        isCollaborative = true.takeIf { playlist.isCollaborative },
                    )
                }
            } else {
                // Deleted again before it was ever sent.
                if (playlist.id !in pendingPlaylists) return true
                retryNetwork { SyncService.createPlaylist(token, playlist.name, playlist.isCollaborative) }
                    .onSuccess { created ->
                        savePlaylistMapping(playlist.id, created.id)
                        val songKeys = database.playlistSongIds(playlist.id).map { trackKey(playlist.id, it) }
                        pendingTrackAdds.change { it + songKeys }
                    }
            }
        val settled = isSettled(result, "Push playlist failed for ${playlist.id}")
        if (settled) pendingPlaylists.remove(playlist.id)
        return settled
    }

    private fun markPlaylistDeleted(localId: String) {
        val serverId = serverIdOrNull(localId) ?: return
        deletedPlaylists.add(serverId)
        pendingPlaylistDeletes.add(serverId)
        scope.launch { removePlaylistMapping(localId) }
    }

    private fun dropPendingTracks(playlistId: String) {
        dropPendingAdds(playlistId)
        pendingTrackRemoves.change { keys -> keys.filterNot { it.substringBefore('|') == playlistId }.toSet() }
    }

    private fun dropPendingAdds(playlistId: String) =
        pendingTrackAdds.change { keys -> keys.filterNot { it.substringBefore('|') == playlistId }.toSet() }

    fun playlistCoverChanged(playlistId: String, coverUrl: String) {
        scope.launch { pushPlaylistCover(playlistId, coverUrl) }
    }

    private suspend fun pushPlaylistCover(playlistId: String, coverUrl: String) {
        val token = authRepository.getToken() ?: return
        // Joined Blends store the server id locally but never got a mapping entry —
        // fall back to the id itself instead of silently dropping the push.
        val serverId = serverIdOrNull(playlistId) ?: playlistId
        val result = retryNetwork { SyncService.updatePlaylist(token, serverId, coverUrl = coverUrl) }
        if (result.isFailure) {
            if (handleFailure(result.exceptionOrNull())) return
            reportError("Push playlist cover failed for $playlistId", result.exceptionOrNull())
        }
    }

    fun makeBlend(playlistId: String) {
        scope.launch { pushMakeBlend(playlistId) }
    }

    suspend fun getBlendCollaborators(playlistId: String): Result<List<SyncService.BlendCollaborator>> {
        val token = authRepository.getToken() ?: return Result.failure(Exception("Not logged in"))
        // Callers pass the LOCAL id; the backends only know the SERVER id.
        // Joined Blends use the server id locally already, so passthrough is safe.
        val serverId = serverIdOrNull(playlistId) ?: playlistId
        // All Blend data lives on the primary backend. The blend backend is an
        // empty spare until replication exists — main first, blend as fallback.
        val primary = SyncService.getCollaborators(token, serverId)
        if (primary.isSuccess) return primary
        if (!com.soundsphere.music.api.BlendEndpoint.isConfigured()) return primary
        return com.soundsphere.music.api.BlendService.getCollaborators(token, serverId)
    }

    /** Owner removes a member, or a member leaves (self). Server enforces owner-or-self. */
    suspend fun removeBlendMember(playlistId: String, targetUserId: String): Result<Unit> {
        val token = authRepository.getToken() ?: return Result.failure(Exception("Not logged in"))
        val serverId = serverIdOrNull(playlistId) ?: playlistId
        return SyncService.removeCollaborator(token, serverId, targetUserId)
    }

    private suspend fun pushMakeBlend(playlistId: String) {
        val playlist = database.playlist(playlistId).first()?.playlist ?: return
        queuePlaylist(playlist.copy(isCollaborative = true))
    }

    /** Promote a local-only playlist into the freed sync slot. */
    fun promoteLocalPlaylist(playlist: PlaylistEntity) = queuePlaylist(playlist)

    // ===== Playlist id mapping (local "LP..." id <-> server uuid) =====

    private suspend fun savePlaylistMapping(localId: String, serverId: String) {
        _serverPlaylistIds.update { it + (localId to serverId) }
        context.safeDataStoreEdit { it[PLAYLIST_MAP_KEY] = mapToJson(_serverPlaylistIds.value) }
    }

    private suspend fun removePlaylistMapping(localId: String) {
        _serverPlaylistIds.update { it - localId }
        context.safeDataStoreEdit { it[PLAYLIST_MAP_KEY] = mapToJson(_serverPlaylistIds.value) }
    }

    /**
     * Server id of a playlist, or null when it is not synced yet. Joined Blends are
     * stored under their server id, while ids made on this device start with "LP".
     */
    private fun serverIdOrNull(playlistId: String): String? =
        _serverPlaylistIds.value[playlistId] ?: playlistId.takeUnless { it.startsWith("LP") }

    /** Whether the user is signed in to a Soundsphere account. */
    val isLoggedIn: Boolean
        get() = authRepository.isLoggedIn.value

    /**
     * Gets the server-side share token for a synced playlist, creating it on
     * first share (idempotent). A playlist that isn't on the server yet is sent
     * there first. Fails when the user isn't signed in or the server refuses it.
     */
    suspend fun getPlaylistShareToken(localPlaylistId: String): Result<String> {
        val token = sessionToken() ?: return Result.failure(Exception("Not signed in"))
        val serverId =
            serverIdOrNull(localPlaylistId)
                ?: createForSharing(token, localPlaylistId)
                ?: return Result.failure(Exception("Playlist not synced"))
        return retryNetwork { SyncService.getShareToken(token, serverId) }
    }

    private suspend fun createForSharing(token: String, playlistId: String): String? {
        val playlist = database.playlist(playlistId).first()?.playlist ?: return null
        if (playlist.browseId != null) return null
        playlistMutex.withLock {
            if (serverIdOrNull(playlistId) == null) {
                pendingPlaylists.add(playlistId)
                pushPlaylist(token, playlist)
            }
        }
        launchPlaylistPush { sendPendingTrackAdds(it) }
        return serverIdOrNull(playlistId)
    }

    private fun trackKey(playlistId: String, songId: String) = "$playlistId|$songId"

    private suspend fun clearAllSyncState() {
        _serverPlaylistIds.value = emptyMap()
        _notifications.value = emptyList()
        snapshots.clear()
        context.safeDataStoreEdit { prefs ->
            prefs.remove(PLAYLIST_MAP_KEY)
            prefs.remove(LAST_SYNCED_KEY)
            storedIds.forEach { it.clear(prefs) }
        }
    }

    // ===== Helpers =====

    private suspend fun <T> retryNetwork(block: suspend () -> Result<T>): Result<T> {
        var attempt = 0
        while (true) {
            val result = block()
            if (result.isSuccess || attempt >= MAX_RETRIES) return result
            // Only connection and server trouble can pass within seconds. A rate
            // limit lasts longer, and other refusals never change by retrying.
            val error = result.exceptionOrNull()
            if (error?.isRetryable() != true || (error as? BackendException)?.code == 429) return result
            attempt++
            delay(RETRY_DELAY_MS * attempt)
        }
    }

    /** True when the failure was an expired/revoked token (session was cleared). */
    private fun handleFailure(error: Throwable?): Boolean {
        if (error is UnauthorizedException) {
            authRepository.clearToken()
            return true
        }
        return false
    }

    private fun reportError(message: String, error: Throwable?) {
        Timber.w(error, message)
        _lastSyncError.value = error?.message ?: message
    }

    /** Song with its artist names; the server shares this data with every user. */
    private suspend fun syncTrack(songId: String): SyncTrack? {
        val song = database.song(songId).first() ?: return null
        val positions = song.artistMaps.associate { it.artistId to it.position }
        val artist = song.artists.sortedBy { positions[it.id] }.joinToString { it.name }
        return song.song.toSyncTrack(artist)
    }

    private fun SongEntity.toSyncTrack(artist: String): SyncTrack =
        SyncTrack(
            id = id,
            title = title,
            artist = artist.take(MAX_ARTIST_LENGTH),
            album = albumName,
            duration = duration.coerceAtLeast(0),
            artworkUrl = thumbnailUrl,
            source = "youtube",
            year = year,
        )

    private fun SyncTrack.toSongEntity(
        liked: Boolean,
        likedDate: LocalDateTime?,
    ): SongEntity =
        SongEntity(
            id = id,
            title = title,
            duration = duration,
            thumbnailUrl = artworkUrl,
            albumName = album,
            year = year,
            liked = liked,
            likedDate = likedDate,
        )

    private fun mapToJson(map: Map<String, String>): String {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        return obj.toString()
    }

    // ===== Followed artists =====

    fun artistFollowChanged(artistId: String, artistName: String, isFollowed: Boolean) {
        scope.launch { pushArtistFollow(artistId, artistName, isFollowed) }
    }

    private suspend fun pullFollowedArtists(token: String) {
        val result = retryNetwork { SyncService.getFollowedArtists(token) }
        if (result.isFailure) {
            if (handleFailure(result.exceptionOrNull())) return
            reportError("Pull followed artists failed", result.exceptionOrNull())
            return
        }
        val serverIds = result.getOrThrow().mapTo(mutableSetOf()) { it.id }
        val knownIds = snapshots.read().artists
        for (id in SyncSnapshot.removedElsewhere(knownIds, serverIds)) {
            val local = database.artistEntity(id) ?: continue
            if (local.bookmarkedAt != null) database.update(local.copy(bookmarkedAt = null))
        }
        for (remote in result.getOrThrow()) {
            val local = database.artistEntity(remote.id)
            if (local == null) {
                database.insert(
                    com.soundsphere.music.db.entities.ArtistEntity(
                        id = remote.id,
                        name = remote.name,
                        bookmarkedAt = parseServerTimestamp(remote.followedAt) ?: LocalDateTime.now(),
                    ),
                )
            } else if (local.bookmarkedAt == null) {
                database.update(local.copy(bookmarkedAt = parseServerTimestamp(remote.followedAt) ?: LocalDateTime.now()))
            }
        }
        if (!SyncSnapshot.isSuspicious(knownIds, serverIds)) snapshots.update { it.copy(artists = serverIds) }
    }

    /**
     * One-time backfill: push locally-subscribed artists that predate the
     * backend follow sync (the artist-screen subscribe path never wrote
     * `followed_artists`, so the feed cron sees an empty table).
     *
     * Idempotent (server upserts on `user_id,artist_id`), runs once per
     * install via [FollowBackfillDoneKey]. Skipped while logged out and
     * retried next launch on transient failures; stops at the account cap.
     */
    suspend fun backfillFollows() {
        if (context.dataStore.data.first()[FollowBackfillDoneKey] == true) return
        val token = authRepository.getToken() ?: return
        val candidates =
            database.artistsByNameAsc().first()
                .filter {
                    it.artist.bookmarkedAt != null &&
                        !it.artist.isPodcastChannel &&
                        it.artist.name.isNotBlank()
                }
        if (candidates.isEmpty()) {
            context.safeDataStoreEdit { it[FollowBackfillDoneKey] = true }
            return
        }
        var consecutiveFailures = 0
        for (artist in candidates) {
            val result = retryNetwork {
                SyncService.followArtist(token, artist.artist.id, artist.artist.name)
            }
            if (result.isSuccess) {
                consecutiveFailures = 0
                continue
            }
            val err = result.exceptionOrNull()
            if (handleFailure(err)) return // 401: session cleared, retry next launch
            if (err?.message?.contains("limit reached", ignoreCase = true) == true) {
                break // cap hit: keep what landed, stop pushing
            }
            consecutiveFailures++
            if (consecutiveFailures >= 3) return // likely offline: retry next launch
        }
        context.safeDataStoreEdit { it[FollowBackfillDoneKey] = true }
    }

    // ===== Taste profile / uniqueness (opt-in) =====

    suspend fun uploadTasteProfile(
        totalMinutes: Long,
        uniqueArtists: Int,
        topArtists: List<String>,
    ): Result<Unit> {
        val token = authRepository.getToken() ?: return Result.failure(Exception("Not signed in"))
        return SyncService.uploadTasteProfile(token, totalMinutes, uniqueArtists, topArtists)
    }

    suspend fun fetchUniqueness(): Result<SyncUniqueness> {
        val token = authRepository.getToken() ?: return Result.failure(Exception("Not signed in"))
        return SyncService.getUniqueness(token)
    }

    suspend fun deleteTasteProfile(): Result<Unit> {
        val token = authRepository.getToken() ?: return Result.failure(Exception("Not signed in"))
        return SyncService.deleteTasteProfile(token)
    }

    /**
     * Compute aggregates from the local library and upload the taste profile.
     * Only call when the user opted in ([UniquenessOptInKey]). Sends at most
     * 10 artist names + minute totals — never track-level data.
     */
    suspend fun syncTasteProfile(): Result<Unit> {
        val token = authRepository.getToken() ?: return Result.failure(Exception("Not signed in"))
        val artists =
            database.mostPlayedArtists(
                fromTimeStamp = LocalDateTime.now().minusDays(365),
                limit = 500,
            ).first()
        val top = artists.take(10).map { it.title }.filter { it.isNotBlank() }
        if (top.isEmpty()) return Result.failure(Exception("Nothing to upload yet"))
        val minutes = artists.sumOf { (it.timeListened ?: 0).toLong() } / 60000L
        return SyncService.uploadTasteProfile(token, minutes, artists.size, top)
    }

    private suspend fun pushArtistFollow(artistId: String, artistName: String, isFollowed: Boolean) {        val token = authRepository.getToken() ?: return
        val result = retryNetwork {
            if (isFollowed) {
                SyncService.followArtist(token, artistId, artistName)
            } else {
                SyncService.unfollowArtist(token, artistId)
            }
        }
        if (result.isFailure) {
            if (handleFailure(result.exceptionOrNull())) return
            val err = result.exceptionOrNull()
            if (err?.message?.contains("limit reached", ignoreCase = true) == true) {
                _lastSyncError.value = err.message
                Timber.w("Follow limit reached for $artistId")
                return
            }
            reportError("Push artist follow failed for $artistId", err)
        }
    }

    // ===== Settings =====

    private suspend fun pullSettings(token: String) {
        val result = retryNetwork { SyncService.getSettings(token) }
        if (result.isFailure) {
            if (handleFailure(result.exceptionOrNull())) return
            reportError("Pull settings failed", result.exceptionOrNull())
            return
        }
        val remoteSettings = result.getOrThrow()
        if (remoteSettings.isEmpty()) return
        // Apply synced settings from the server, skipping keys whose local value
        // already matches (so unchanged snapshots don't churn the DataStore).
        context.safeDataStoreEdit { prefs ->
            for ((name, value) in remoteSettings) {
                when (name) {
                    "dark_mode" ->
                        (value as? String)?.takeIf { it != prefs[DarkModeKey] }?.let { prefs[DarkModeKey] = it }

                    "theme_color" ->
                        (value as? Number)?.toInt()?.takeIf { it != prefs[SelectedThemeColorKey] }
                            ?.let { prefs[SelectedThemeColorKey] = it }

                    "pure_black" ->
                        (value as? Boolean)?.takeIf { it != prefs[PureBlackKey] }?.let { prefs[PureBlackKey] = it }

                    "dynamic_theme" ->
                        (value as? Boolean)?.takeIf { it != prefs[DynamicThemeKey] }?.let { prefs[DynamicThemeKey] = it }

                    AI_CONSENT_SETTING ->
                        (value as? Boolean)?.takeIf { it != prefs[AiPlaylistConsentKey] }
                            ?.let { prefs[AiPlaylistConsentKey] = it }

                    "hide_explicit" ->
                        (value as? Boolean)?.takeIf { it != prefs[HideExplicitKey] }?.let { prefs[HideExplicitKey] = it }

                    "pause_listen_history" ->
                        (value as? Boolean)?.takeIf { it != prefs[PauseListenHistoryKey] }
                            ?.let { prefs[PauseListenHistoryKey] = it }

                    "pause_search_history" ->
                        (value as? Boolean)?.takeIf { it != prefs[PauseSearchHistoryKey] }
                            ?.let { prefs[PauseSearchHistoryKey] = it }
                }
            }
        }
    }

    private suspend fun pushSettings(settings: Map<String, Any?>) {
        val token = authRepository.getToken() ?: return
        val result = retryNetwork { SyncService.updateSettings(token, settings) }
        if (result.isFailure) {
            if (handleFailure(result.exceptionOrNull())) return
            reportError("Push settings failed", result.exceptionOrNull())
        }
    }

    // ===== AI playlist =====

    /** Records that the user agreed. Returns once the server knows, because it refuses to make a playlist before that. */
    suspend fun agreeToAiPlaylists(): Result<Unit> {
        val token = authRepository.getToken() ?: return Result.failure(Exception("Not signed in"))
        // The server replaces all settings at once, so the others go along.
        val settings = syncedSettings(context.dataStore.data.first()) + (AI_CONSENT_SETTING to true)
        val result = retryNetwork { SyncService.updateSettings(token, settings) }
        if (result.isSuccess) {
            context.safeDataStoreEdit { it[AiPlaylistConsentKey] = true }
        } else {
            handleFailure(result.exceptionOrNull())
        }
        return result
    }

    /**
     * Lets the server make a playlist from [prompt] and saves it. Returns null when no songs fit.
     * Runs to the end even if the screen that asked is closed, because every attempt counts
     * towards the daily limit.
     */
    suspend fun createAiPlaylist(
        prompt: String,
        artist: String? = null,
        mixSimilar: Boolean = false,
        name: String = aiPlaylistName(prompt),
    ): Result<PlaylistEntity?> =
        scope
            .async {
                val token = authRepository.getToken() ?: return@async Result.failure(Exception("Not signed in"))
                SyncService
                    .generateAiPlaylist(token, prompt.trim(), artist = artist, mixSimilar = mixSimilar)
                    .onFailure { error ->
                        if (isAiConsentMissing(error)) {
                            context.safeDataStoreEdit { it[AiPlaylistConsentKey] = false }
                        } else {
                            handleFailure(error)
                        }
                    }.mapCatching { tracks -> tracks.takeIf { it.isNotEmpty() }?.let { saveAiPlaylist(name, it) } }
            }.await()

    private suspend fun saveAiPlaylist(
        name: String,
        tracks: List<SyncTrack>,
    ): PlaylistEntity {
        val now = LocalDateTime.now()
        val playlist = PlaylistEntity(name = name, bookmarkedAt = now, isLocal = true)
        database.withTransaction {
            insert(playlist)
            tracks.forEachIndexed { index, track ->
                insertSongWithArtists(
                    SongEntity(
                        id = track.id,
                        title = track.title,
                        duration = track.duration,
                        thumbnailUrl = track.artworkUrl,
                        albumName = track.album,
                        year = track.year,
                        inLibrary = now,
                    ),
                    listOf(track.artist),
                )
                insert(PlaylistSongMap(playlistId = playlist.id, songId = track.id, position = index))
            }
        }
        playlistCreated(playlist)
        return playlist
    }

    /** Best-effort artist detection for the AI playlist flow. */
    suspend fun detectArtist(prompt: String): Result<SyncArtist?> {
        val token = authRepository.getToken() ?: return Result.failure(Exception("Not signed in"))
        val result = retryNetwork { SyncService.detectArtist(token, prompt) }
        if (result.isFailure) {
            handleFailure(result.exceptionOrNull())
        }
        return result
    }

    private fun parsePlaylistMap(json: String?): Map<String, String> {
        if (json.isNullOrBlank()) return emptyMap()
        return try {
            val obj = JSONObject(json)
            obj.keys().asSequence().associateWith { obj.getString(it) }
        } catch (e: Exception) {
            Timber.w(e, "Failed to parse playlist map")
            emptyMap()
        }
    }

    private fun setIdToJson(ids: Set<String>): String {
        val array = org.json.JSONArray()
        ids.forEach { array.put(it) }
        return array.toString()
    }

    private fun parseIdSet(json: String?): Set<String> {
        if (json.isNullOrBlank()) return emptySet()
        return try {
            val array = org.json.JSONArray(json)
            buildSet { for (i in 0 until array.length()) add(array.getString(i)) }
        } catch (e: Exception) {
            Timber.w(e, "Failed to parse pending like set")
            emptySet()
        }
    }

    private companion object {
        const val MAX_RETRIES = 3
        const val RETRY_DELAY_MS = 1_000L
        const val PLAYLIST_SYNC_LIMIT = 20
        const val MAX_PENDING_HISTORY = 200
        const val MAX_ARTIST_LENGTH = 512
        const val MAX_TRACKS_PER_REQUEST = 100
        const val RECONNECT_DELAY_MS = 3000L
        val SYNC_OWNER_KEY = stringPreferencesKey("soundsphereSyncOwner")
        val LAST_SYNCED_KEY = longPreferencesKey("soundsphereLastSyncedAt")
        val PLAYLIST_MAP_KEY = stringPreferencesKey("sync_playlist_map")
        val PENDING_LIKES_KEY = stringPreferencesKey("sync_pending_like_pushes")
        val DELETED_PLAYLISTS_KEY = stringPreferencesKey("sync_deleted_playlists")
        val PENDING_PLAYLIST_TRACK_REMOVES_KEY = stringPreferencesKey("sync_pending_playlist_removes")
        val PENDING_PLAYLISTS_KEY = stringPreferencesKey("sync_pending_playlists")
        val PENDING_PLAYLIST_DELETES_KEY = stringPreferencesKey("sync_pending_playlist_deletes")
        val PENDING_PLAYLIST_TRACK_ADDS_KEY = stringPreferencesKey("sync_pending_playlist_adds")
        val PENDING_HISTORY_KEY = stringPreferencesKey("sync_pending_history")
    }
}

/**
 * Whether a session token should be swapped for a fresh one: a day after it was
 * issued, or, for older tokens that don't say when that was, in their last 6 days.
 */
internal fun shouldRefreshToken(token: String, nowSeconds: Long = Instant.now().epochSecond): Boolean {
    val claims = tokenClaims(token) ?: return false
    val expires = claims.optLong("exp")
    if (expires <= nowSeconds) return false
    val issued = claims.optLong("iat")
    val day = 86_400L
    return if (issued > 0) nowSeconds - issued > day else expires - nowSeconds < 6 * day
}

/** What the session token says about itself; not proof of anything, the server checks that. */
private fun tokenClaims(token: String): JSONObject? =
    runCatching {
        JSONObject(String(java.util.Base64.getUrlDecoder().decode(token.split(".")[1])))
    }.getOrNull()

/** Server times are UTC unless they say otherwise; the app stores local time. */
internal fun parseServerTimestamp(value: String?, zone: ZoneId = ZoneId.systemDefault()): LocalDateTime? {
    if (value.isNullOrBlank()) return null
    val time =
        runCatching { OffsetDateTime.parse(value) }
            .recoverCatching { LocalDateTime.parse(value).atOffset(ZoneOffset.UTC) }
            .getOrNull()
    return time?.atZoneSameInstant(zone)?.toLocalDateTime()
}

private const val AI_CONSENT_SETTING = "ai_playlist_consent"
private const val MAX_AI_PLAYLIST_NAME = 60

internal fun aiPlaylistName(prompt: String): String {
    val name = prompt.trim()
    return if (name.length > MAX_AI_PLAYLIST_NAME) name.take(MAX_AI_PLAYLIST_NAME - 1).trimEnd() + "…" else name
}

/** Whether the server refused because the user hasn't agreed to AI playlists on this account. */
fun isAiConsentMissing(error: Throwable): Boolean = error.message?.contains("consent", ignoreCase = true) == true

@StringRes
fun aiPlaylistErrorMessage(error: Throwable): Int {
    val message = error.message.orEmpty()
    return when {
        message.contains("not signed in", ignoreCase = true) -> R.string.ai_playlist_sign_in
        message.contains("not enabled", ignoreCase = true) -> R.string.ai_playlist_not_enabled
        message.contains("limit", ignoreCase = true) -> R.string.ai_playlist_limit_reached
        else -> R.string.ai_playlist_failed
    }
}

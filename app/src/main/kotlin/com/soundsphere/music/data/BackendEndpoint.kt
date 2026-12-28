/**
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.data

import android.os.SystemClock
import com.soundsphere.music.BuildConfig
import timber.log.Timber

/**
 * Single source of truth for the backend base URL with automatic failover.
 *
 * Requests start on [BuildConfig.API_BASE_URL] — the production domain
 * `api.soundsphere.name.ng` — and fall back to
 * [BuildConfig.API_FALLBACK_BASE_URL] (the onrender.com host) as soon as a
 * network-level failure proves the primary unreachable. The fallback is
 * used for a few minutes, which keeps the app from waiting on a dead primary
 * for every request, and then the primary gets another try.
 *
 * Callers: SyncService and AuthService. Debug builds
 * may point the primary at a local dev server via `AUTH_DEV_BASE_URL`; the
 * fallback stays the production onrender host so a dev server that dies
 * never bricks the app.
 */
object BackendEndpoint {

    /** How long to stay on the fallback before trying the primary again. */
    internal const val RETRY_PRIMARY_MS = 5 * 60_000L

    internal var clock: () -> Long = SystemClock::elapsedRealtime

    @Volatile
    private var primaryFailedAt: Long? = null

    /** The base URL to use for the next request. */
    fun current(): String {
        val failedAt = primaryFailedAt ?: return BuildConfig.API_BASE_URL
        if (clock() - failedAt < RETRY_PRIMARY_MS) return fallback()
        primaryFailedAt = null
        return BuildConfig.API_BASE_URL
    }

    /** The host for the single retry after a network-level failure. */
    fun fallback(): String = BuildConfig.API_FALLBACK_BASE_URL

    /** Called when a request fails at the network layer (IOException). */
    fun markFailure() {
        if (primaryFailedAt == null) {
            Timber.w("BackendEndpoint: primary unreachable, using ${fallback()} for a while")
            primaryFailedAt = clock()
        }
    }
}

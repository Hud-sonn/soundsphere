/**
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.api

import org.json.JSONObject
import java.io.IOException

/** The backend answered with an error status other than 401. */
class BackendException(message: String, val code: Int) : Exception(message)

/** Whether the same request could succeed later: no connection, server trouble or rate limit. */
fun Throwable.isRetryable(): Boolean =
    when (this) {
        is BackendException -> code >= 500 || code == 408 || code == 429
        else -> this is IOException
    }

/** `optString` returns the text "null" for a JSON null; this returns a real null. */
internal fun JSONObject.optStringOrNull(name: String): String? =
    if (isNull(name)) null else optString(name).ifBlank { null }

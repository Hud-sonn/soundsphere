/**
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.api

import android.os.Build
import com.soundsphere.music.BuildConfig
import com.soundsphere.music.data.BackendEndpoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import timber.log.Timber
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Sends a crash report, only when the user asks for it. Reports are anonymous:
 * no session token or account details are included.
 */
object CrashReportService {
    // Limits of the /admin/crashes/ingest endpoint.
    private const val MAX_STACK_TRACE = 16_384
    private const val MAX_MESSAGE = 1_024
    private const val MAX_NAME = 128

    private val client by lazy {
        OkHttpClient.Builder().callTimeout(60, TimeUnit.SECONDS).build()
    }

    suspend fun send(crashLog: String, exception: String?, message: String?, thread: String?): Boolean =
        withContext(Dispatchers.IO) {
            val body = reportJson(crashLog, exception, message, thread).toString()
            try {
                post(BackendEndpoint.current(), body)
            } catch (e: IOException) {
                Timber.w(e, "Crash report failed, trying the fallback host")
                try {
                    post(BackendEndpoint.fallback(), body)
                } catch (e2: IOException) {
                    false
                }
            }
        }

    private fun post(base: String, body: String): Boolean {
        val request =
            Request.Builder()
                .url("$base/admin/crashes/ingest")
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()
        return client.newCall(request).execute().use { it.isSuccessful }
    }

    internal fun reportJson(crashLog: String, exception: String?, message: String?, thread: String?): JSONObject =
        JSONObject()
            .put("app_version", BuildConfig.VERSION_NAME)
            .put("app_version_code", BuildConfig.VERSION_CODE)
            .put("flavor", BuildConfig.FLAVOR.take(32))
            .put("os", "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})".take(MAX_NAME))
            .put("device_model", Build.MODEL.orEmpty().take(MAX_NAME))
            .put("manufacturer", Build.MANUFACTURER.orEmpty().take(MAX_NAME))
            .put("exception", exception.orEmpty().take(MAX_NAME))
            .put("message", message.orEmpty().take(MAX_MESSAGE))
            .put("stack_trace", crashLog.take(MAX_STACK_TRACE))
            .put("thread_name", thread.orEmpty().take(MAX_NAME))
            .put("fatal", true)
}

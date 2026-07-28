package com.detekfit.airsignal_flutter

import android.util.Log
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import kotlin.math.min
import kotlin.math.pow

/**
 * HTTPS JSON client for Airsignal **collect + engagement** APIs (receive path only).
 *
 * Auth: `X-Notify-App-Id` only. Never sends `nsk_...` REST keys.
 * JSON: camelCase.
 *
 * Collect:
 * - GET  /config/firebase
 * - POST /subscribers
 * - POST /subscribers/{id}/heartbeat
 * - POST /subscribers/{id}/sessions
 * - POST /subscribers/{id}/unsubscribe[?pushOnly=true]
 * - PUT/DELETE /subscribers/{id}/tags
 * - PUT/DELETE /subscribers/{id}/aliases[/{key}]
 * - POST /devices (optional attach)
 *
 * Engagement:
 * - POST /notifications/{notifyNotificationId}/events
 */
internal class AirsignalApiClient(
    private val appId: String,
    private val apiBaseUrl: String,
    private val sdkVersion: String,
    private val maxRetries: Int = 3,
) {
    private val v1Base = "$apiBaseUrl/v1"

    fun fetchFirebaseConfig(): JSONObject {
        return requestJson("GET", "/config/firebase", body = null, retryable = true)
    }

    /** Upsert subscriber + optional fcmToken + device. No tags/aliases here. */
    fun upsertSubscriber(body: JSONObject): JSONObject {
        return requestJson("POST", "/subscribers", body, retryable = true)
    }

    fun heartbeat(subscriberId: String, body: JSONObject) {
        requestJson(
            "POST",
            "/subscribers/$subscriberId/heartbeat",
            body,
            retryable = true,
            allowEmpty = true,
        )
    }

    fun recordSession(subscriberId: String, body: JSONObject) {
        requestJson(
            "POST",
            "/subscribers/$subscriberId/sessions",
            body,
            retryable = true,
            allowEmpty = true,
        )
    }

    /**
     * Soft unsubscribe. Use [pushOnly]=true to leave email channel unchanged.
     */
    fun softUnsubscribe(subscriberId: String, pushOnly: Boolean = true) {
        val path =
            if (pushOnly) {
                "/subscribers/$subscriberId/unsubscribe?pushOnly=true"
            } else {
                "/subscribers/$subscriberId/unsubscribe"
            }
        requestJson(
            "POST",
            path,
            JSONObject(),
            retryable = true,
            allowEmpty = true,
        )
    }

    fun putTags(subscriberId: String, body: JSONObject): JSONObject {
        return requestJson(
            "PUT",
            "/subscribers/$subscriberId/tags",
            body,
            retryable = true,
            allowEmpty = true,
        )
    }

    fun deleteTags(subscriberId: String, body: JSONObject) {
        requestJson(
            "DELETE",
            "/subscribers/$subscriberId/tags",
            body,
            retryable = true,
            allowEmpty = true,
        )
    }

    fun putAliases(subscriberId: String, aliases: JSONObject): JSONObject {
        return requestJson(
            "PUT",
            "/subscribers/$subscriberId/aliases",
            JSONObject().put("aliases", aliases),
            retryable = true,
            allowEmpty = true,
        )
    }

    fun putAlias(subscriberId: String, key: String, value: String): JSONObject {
        return requestJson(
            "PUT",
            "/subscribers/$subscriberId/aliases/${encodePath(key)}",
            JSONObject().put("value", value),
            retryable = true,
            allowEmpty = true,
        )
    }

    fun deleteAlias(subscriberId: String, key: String) {
        requestJson(
            "DELETE",
            "/subscribers/$subscriberId/aliases/${encodePath(key)}",
            body = null,
            retryable = true,
            allowEmpty = true,
        )
    }

    fun attachDevice(body: JSONObject): JSONObject {
        return requestJson("POST", "/devices", body, retryable = true)
    }

    /**
     * Engagement analytics: received / clicked / buttonClicked.
     * Idempotent per subscriber+type on the server.
     */
    fun trackNotificationEvent(notifyNotificationId: String, body: JSONObject) {
        requestJson(
            "POST",
            "/notifications/$notifyNotificationId/events",
            body,
            retryable = true,
            allowEmpty = true,
        )
    }

    private fun encodePath(segment: String): String {
        return java.net.URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
    }

    private fun requestJson(
        method: String,
        path: String,
        body: JSONObject?,
        retryable: Boolean,
        allowEmpty: Boolean = false,
    ): JSONObject {
        val attempts = if (retryable) maxRetries.coerceAtLeast(1) else 1
        var lastError: Exception? = null

        for (attempt in 1..attempts) {
            try {
                return sendOnce(method, path, body, allowEmpty)
            } catch (e: AirsignalHttpException) {
                lastError = e
                val retry = e.statusCode == 408 || e.statusCode == 429 || e.statusCode >= 500
                if (!retryable || !retry || attempt >= attempts) {
                    throw e
                }
                backoff(attempt)
            } catch (e: Exception) {
                lastError = e
                if (!retryable || attempt >= attempts) {
                    throw e
                }
                backoff(attempt)
            }
        }
        throw lastError ?: IllegalStateException("Airsignal API request failed")
    }

    private fun sendOnce(
        method: String,
        path: String,
        body: JSONObject?,
        allowEmpty: Boolean,
    ): JSONObject {
        val url = URL("$v1Base$path")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            // HttpURLConnection rejects DELETE+body unless we override.
            if (method == "DELETE" || method == "PUT" || method == "PATCH") {
                requestMethod = method
            } else {
                requestMethod = method
            }
            connectTimeout = 15_000
            readTimeout = 30_000
            doInput = true
            doOutput = body != null && method != "GET"
            setRequestProperty("Accept", "application/json")
            setRequestProperty("X-Notify-App-Id", appId)
            setRequestProperty("User-Agent", "airsignal_flutter/$sdkVersion")
            // Never set Authorization / nsk_ keys.
        }

        try {
            if (connection.doOutput && body != null) {
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                OutputStreamWriter(connection.outputStream, StandardCharsets.UTF_8).use { writer ->
                    writer.write(body.toString())
                    writer.flush()
                }
            }

            val status = connection.responseCode
            val stream =
                if (status in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream ?: connection.inputStream
                }
            val responseBody =
                stream?.use { input ->
                    BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).readText()
                } ?: ""

            if (status !in 200..299) {
                Log.e(TAG, "HTTP $method $path -> $status body=$responseBody")
                throw AirsignalHttpException(status, responseBody)
            }

            if (responseBody.isBlank()) {
                if (allowEmpty) {
                    return JSONObject()
                }
                throw AirsignalHttpException(status, "Empty response body")
            }

            return JSONObject(responseBody)
        } finally {
            connection.disconnect()
        }
    }

    private fun backoff(attempt: Int) {
        val ms = min(8000.0, 250.0 * 2.0.pow((attempt - 1).toDouble())).toLong()
        try {
            Thread.sleep(ms)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    companion object {
        private const val TAG = "AirsignalApi"
    }
}

internal class AirsignalHttpException(
    val statusCode: Int,
    val body: String,
) : Exception("Airsignal API failed with status $statusCode${if (body.isBlank()) "" else ": $body"}")

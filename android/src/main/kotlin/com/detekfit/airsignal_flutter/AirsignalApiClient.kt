package com.detekfit.airsignal_flutter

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
 * Auth: `X-AirSignal-App-Id` only. Never sends `nsk_...` REST keys.
 * JSON: camelCase.
 *
 * Collect:
 * - GET  /config/push
 * - POST /subscribers
 * - POST /subscribers/login
 * - POST /subscribers/logout
 * - POST /subscribers/{id}/heartbeat
 * - POST /subscribers/{id}/sessions
 * - POST /subscribers/{id}/unsubscribe[?pushOnly=true]
 * - PUT/DELETE /subscribers/{id}/tags
 * - PUT/DELETE /subscribers/{id}/aliases[/{key}]
 * - POST /subscriptions (push-channel attach after upsert; `/devices` unused)
 *
 * Engagement:
 * - POST /notifications/{airsignalNotificationId}/events
 */
internal class AirsignalApiClient(
    private val appId: String,
    private val apiBaseUrl: String,
    private val sdkVersion: String,
    private val maxRetries: Int = 3,
    private val connectTimeoutMs: Int = 5_000,
    private val readTimeoutMs: Int = 10_000,
) {
    private val v1Base = "$apiBaseUrl/v1"

    /** Push client options for SDK bootstrap. */
    fun fetchPushConfig(): JSONObject {
        return requestJson("GET", "/config/push", body = null, retryable = true)
    }

    /** Upsert subscriber + optional push token + device metadata. No tags/aliases here. */
    fun upsertSubscriber(body: JSONObject): JSONObject {
        return requestJson("POST", "/subscribers", body, retryable = true)
    }

    /** Switch this device onto the account for externalId. */
    fun login(body: JSONObject): JSONObject {
        return requestJson("POST", "/subscribers/login", body, retryable = true)
    }

    /** Leave identified account; this device becomes anonymous. */
    fun logout(body: JSONObject): JSONObject {
        return requestJson("POST", "/subscribers/logout", body, retryable = true)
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

    fun deleteAlias(subscriberId: String, key: String) {
        requestJson(
            "DELETE",
            "/subscribers/$subscriberId/aliases/${encodePath(key)}",
            body = null,
            retryable = true,
            allowEmpty = true,
        )
    }

    /**
     * Upsert a channel subscription (typically push).
     * Live preferred route: `POST /v1/subscriptions` only (no `/devices`).
     */
    fun upsertSubscription(body: JSONObject): JSONObject {
        return requestJson("POST", "/subscriptions", body, retryable = true)
    }

    /**
     * Engagement analytics: clicked / buttonClicked.
     * Idempotent per subscriber+type on the server.
     */
    fun trackNotificationEvent(airsignalNotificationId: String, body: JSONObject) {
        requestJson(
            "POST",
            "/notifications/$airsignalNotificationId/events",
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
            requestMethod = method
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            doInput = true
            doOutput = body != null && method != "GET"
            setRequestProperty("Accept", "application/json")
            setRequestProperty("X-AirSignal-App-Id", appId)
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
                throw AirsignalHttpException.fromResponse(status, responseBody)
            }

            if (responseBody.isBlank()) {
                if (allowEmpty) {
                    return JSONObject()
                }
                throw AirsignalHttpException.fromResponse(status, "Empty response body")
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
}

/**
 * HTTP failure from Airsignal collect/engagement.
 *
 * [code] is the machine-readable API `error.code` when present (e.g. `appNotFound`).
 * [message] never embeds raw response bodies (redaction / host DX).
 */
internal class AirsignalHttpException(
    val statusCode: Int,
    val code: String? = null,
    override val message: String,
) : Exception(message) {
    val isCollectAuthFailure: Boolean
        get() = AirsignalApiErrorParser.isCollectAuthCode(code)

    companion object {
        fun fromResponse(statusCode: Int, responseBody: String): AirsignalHttpException {
            val parsed = AirsignalApiErrorParser.parse(responseBody)
            val code = parsed.code
            val message =
                when {
                    code != null && AirsignalApiErrorParser.isCollectAuthCode(code) ->
                        AirsignalApiErrorParser.defaultMessage(code)
                    code != null ->
                        AirsignalApiErrorParser.defaultMessage(code)
                    else -> "Airsignal request failed."
                }
            return AirsignalHttpException(
                statusCode = statusCode,
                code = code,
                message = AirsignalLogSanitizer.sanitize(message),
            )
        }
    }
}
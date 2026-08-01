package com.detekfit.airsignal_flutter

import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Keeps host-facing logs branded: strip collect host / URLs / `/v1` paths.
 * The SDK still dials the fixed Airsignal host internally — this only affects log text.
 */
internal object AirsignalLogSanitizer {
    private val urlPattern =
        Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)
    private val hostPattern =
        Regex("""(?i)\bapi\.airsignal\.dev\b""")
    private val pathPattern =
        Regex("""/v1/[A-Za-z0-9_\-./?=&%]*""")

    fun sanitize(message: String): String {
        var out = message
        out = urlPattern.replace(out, "[host]")
        out = hostPattern.replace(out, "[host]")
        out = pathPattern.replace(out, "[path]")
        return out
    }

    /** Branded one-liner for catch blocks — never echoes raw host / URL text. */
    fun describeFailure(error: Throwable): String {
        return when (error) {
            is AirsignalHttpException -> {
                val code = error.code
                when {
                    !code.isNullOrBlank() -> "request failed ($code)"
                    error.statusCode == 429 -> "rate limited — will retry"
                    error.statusCode == 408 -> "request timed out"
                    error.statusCode >= 500 -> "service temporarily unavailable"
                    error.statusCode in 400..499 -> "request rejected"
                    else -> "request failed"
                }
            }
            is UnknownHostException,
            is ConnectException,
            -> "couldn't reach Airsignal"
            is SocketTimeoutException -> "Airsignal request timed out"
            is SSLException -> "secure connection to Airsignal failed"
            else -> {
                val raw = error.message?.takeIf { it.isNotBlank() }
                if (raw != null) sanitize(raw) else "unexpected error"
            }
        }
    }
}

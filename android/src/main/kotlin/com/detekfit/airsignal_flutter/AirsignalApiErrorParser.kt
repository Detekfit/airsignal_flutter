package com.detekfit.airsignal_flutter

import org.json.JSONObject

/**
 * Parses Airsignal API error bodies into a stable machine [code] + [message].
 *
 * Nested (collect auth): `{ "error": { "code": "appNotFound", "message": "..." } }`
 * Flat (some routes): `{ "error": "subscriberNotFound" }`
 *
 * Prefer [code] for branching — never parse free-form message text.
 */
internal data class ParsedApiError(
    val code: String?,
    val message: String?,
)

internal object AirsignalApiErrorParser {
    const val CODE_INVALID_APP_ID = "invalidAppId"
    const val CODE_APP_NOT_FOUND = "appNotFound"
    const val CODE_APP_DISABLED = "appDisabled"
    const val CODE_PUSH_TOKEN_IN_USE = "pushTokenInUse"

    private val collectAuthCodes =
        setOf(
            CODE_INVALID_APP_ID,
            CODE_APP_NOT_FOUND,
            CODE_APP_DISABLED,
        )

    fun isCollectAuthCode(code: String?): Boolean {
        return code != null && collectAuthCodes.contains(code)
    }

    fun isPushTokenInUse(code: String?, statusCode: Int = 0): Boolean {
        return code == CODE_PUSH_TOKEN_IN_USE || statusCode == 409
    }

    fun parse(responseBody: String): ParsedApiError {
        if (responseBody.isBlank()) {
            return ParsedApiError(code = null, message = null)
        }
        return try {
            parseJson(JSONObject(responseBody))
        } catch (_: Exception) {
            ParsedApiError(code = null, message = null)
        }
    }

    fun parseJson(json: JSONObject): ParsedApiError {
        if (!json.has("error")) {
            return ParsedApiError(code = null, message = null)
        }
        val errorValue = json.get("error")
        when (errorValue) {
            is JSONObject -> {
                val code = errorValue.optString("code", "").ifBlank { null }
                val message = errorValue.optString("message", "").ifBlank { null }
                return ParsedApiError(code = code, message = message)
            }
            is String -> {
                val code = errorValue.trim().ifBlank { null }
                return ParsedApiError(code = code, message = null)
            }
            else -> return ParsedApiError(code = null, message = null)
        }
    }

    /** Host-facing message for known collect-auth codes (does not echo raw HTTP bodies). */
    fun defaultMessage(code: String): String {
        return when (code) {
            CODE_INVALID_APP_ID -> "Missing or invalid Airsignal app id."
            CODE_APP_NOT_FOUND -> "Airsignal app not found for the given app id."
            CODE_APP_DISABLED -> "This Airsignal app is disabled."
            CODE_PUSH_TOKEN_IN_USE -> "Push token already in use — refreshing."
            else -> "Airsignal API request failed."
        }
    }
}

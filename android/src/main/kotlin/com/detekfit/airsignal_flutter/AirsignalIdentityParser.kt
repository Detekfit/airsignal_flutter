package com.detekfit.airsignal_flutter

import org.json.JSONArray
import org.json.JSONObject

/**
 * Parses multi-channel upsert / subscription responses into identity fields.
 *
 * Prefer short / current wire names; dual-read legacy aliases during transition.
 */
internal data class ParsedIdentity(
    val subscriberId: String? = null,
    val pushSubscriptionId: String? = null,
    val emailSubscriptionId: String? = null,
    val pushToken: String? = null,
)

internal object AirsignalIdentityParser {
    /** Outbound token fields: preferred `pushToken`; also send short `token` (API dual-reads). */
    fun putTokenFields(body: JSONObject, token: String) {
        body.put("pushToken", token)
        body.put("token", token)
    }

    /** Dual-read: `token` → `pushToken` → `fcmToken`. */
    fun readToken(obj: JSONObject): String? {
        return obj.optString("token", "").ifBlank {
            obj.optString("pushToken", "").ifBlank {
                obj.optString("fcmToken", "")
            }
        }.ifBlank { null }
    }

    fun parseUpsertResponse(response: JSONObject): ParsedIdentity {
        var subscriberId = readSubscriberId(response)
        var pushSubscriptionId: String? = null
        var emailSubscriptionId: String? = null
        var pushToken: String? = null

        val subscriber = response.optJSONObject("subscriber")
        if (subscriber != null) {
            val channels = subscriber.optJSONObject("channels")
            if (channels != null) {
                channels.optJSONObject("push")?.let { push ->
                    pushSubscriptionId = readSubscriptionId(push) ?: pushSubscriptionId
                    pushToken = readToken(push) ?: pushToken
                    if (subscriberId.isNullOrBlank()) {
                        subscriberId = push.optString("subscriberId", "").ifBlank { null }
                    }
                }
                channels.optJSONObject("email")?.let { email ->
                    emailSubscriptionId = readSubscriptionId(email) ?: emailSubscriptionId
                }
            }
        }

        mergeSubscriptions(response.optJSONArray("subscriptions")) { channel, obj ->
            when (channel) {
                "push" -> {
                    pushSubscriptionId = readSubscriptionId(obj) ?: pushSubscriptionId
                    pushToken = readToken(obj) ?: pushToken
                    if (subscriberId.isNullOrBlank()) {
                        subscriberId = obj.optString("subscriberId", "").ifBlank { null }
                    }
                }
                "email" -> {
                    emailSubscriptionId = readSubscriptionId(obj) ?: emailSubscriptionId
                }
            }
        }

        // Compat: device / devices (push only) — fill gaps only.
        response.optJSONObject("device")?.let { device ->
            if (pushSubscriptionId.isNullOrBlank()) {
                pushSubscriptionId = readSubscriptionId(device)
            }
            if (pushToken.isNullOrBlank()) {
                pushToken = readToken(device)
            }
            if (subscriberId.isNullOrBlank()) {
                subscriberId = device.optString("subscriberId", "").ifBlank { null }
            }
        }
        mergeSubscriptions(response.optJSONArray("devices")) { _, obj ->
            if (pushSubscriptionId.isNullOrBlank()) {
                pushSubscriptionId = readSubscriptionId(obj)
            }
            if (pushToken.isNullOrBlank()) {
                pushToken = readToken(obj)
            }
            if (subscriberId.isNullOrBlank()) {
                subscriberId = obj.optString("subscriberId", "").ifBlank { null }
            }
        }

        // Attach / subscription endpoint may return a flat push row.
        if (pushSubscriptionId.isNullOrBlank()) {
            val flatChannel = response.optString("channel", "")
            if (flatChannel.isBlank() || flatChannel == "push") {
                pushSubscriptionId = readSubscriptionId(response)
            }
        }
        if (emailSubscriptionId.isNullOrBlank()) {
            if (response.optString("channel", "") == "email") {
                emailSubscriptionId = readSubscriptionId(response)
            }
        }
        if (pushToken.isNullOrBlank()) {
            pushToken = readToken(response)
        }
        if (subscriberId.isNullOrBlank()) {
            subscriberId = response.optString("subscriberId", "").ifBlank { null }
        }

        return ParsedIdentity(
            subscriberId = subscriberId,
            pushSubscriptionId = pushSubscriptionId,
            emailSubscriptionId = emailSubscriptionId,
            pushToken = pushToken,
        )
    }

    private fun readSubscriberId(response: JSONObject): String? {
        val subscriber = response.optJSONObject("subscriber")
        if (subscriber != null) {
            val id = subscriber.optString("id", "").ifBlank {
                subscriber.optString("subscriberId", "")
            }
            if (id.isNotBlank()) {
                return id
            }
        }
        return response.optString("subscriberId", "").ifBlank {
            // Root `id` only when there is no nested subscriber (legacy flat upsert).
            if (subscriber == null) {
                response.optString("id", "")
            } else {
                ""
            }
        }.ifBlank { null }
    }

    private fun readSubscriptionId(obj: JSONObject): String? {
        return obj.optString("subscriptionId", "").ifBlank {
            obj.optString("id", "")
        }.ifBlank { null }
    }

    private fun mergeSubscriptions(
        array: JSONArray?,
        onEntry: (channel: String, obj: JSONObject) -> Unit,
    ) {
        if (array == null) {
            return
        }
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val channel = obj.optString("channel", "push").ifBlank { "push" }
            onEntry(channel, obj)
        }
    }
}

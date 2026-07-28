package com.detekfit.airsignal_flutter

import org.json.JSONObject

/** Builds camelCase `/subscribers/{id}/sessions` bodies. */
internal object AirsignalSessionPayload {
    const val MAX_DURATION_SECONDS = 86_400L

    fun build(
        type: String,
        subscriptionId: String,
        durationSeconds: Long? = null,
    ): JSONObject {
        val json =
            JSONObject()
                .put("type", type)
                .put("subscriptionId", subscriptionId)
        if (durationSeconds != null) {
            val clamped = durationSeconds.coerceIn(0L, MAX_DURATION_SECONDS)
            json.put("durationSeconds", clamped)
            json.put("usageSeconds", clamped)
        }
        return json
    }

    fun durationSeconds(startedAtMs: Long, endedAtMs: Long): Long {
        if (startedAtMs <= 0L || endedAtMs < startedAtMs) {
            return 0L
        }
        return ((endedAtMs - startedAtMs) / 1000L).coerceIn(0L, MAX_DURATION_SECONDS)
    }
}

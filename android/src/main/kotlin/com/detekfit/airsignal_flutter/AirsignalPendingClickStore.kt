package com.detekfit.airsignal_flutter

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

internal object AirsignalPendingClickStore {
    private const val PREFS = "airsignal_flutter_pending_click"
    private const val KEY_PAYLOAD = "payload"
    private const val KEY_STORED_AT = "storedAt"
    internal const val TTL_MS = 24L * 60 * 60 * 1000

    private val lock = Any()

    fun store(context: Context, payload: Map<String, Any?>) {
        synchronized(lock) {
            try {
                context.applicationContext
                    .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_PAYLOAD, encode(payload))
                    .putLong(KEY_STORED_AT, System.currentTimeMillis())
                    .commit()
            } catch (_: Exception) {
            }
        }
    }

    fun take(context: Context): Map<String, Any?>? {
        synchronized(lock) {
            return try {
                val prefs =
                    context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val raw = prefs.getString(KEY_PAYLOAD, null)
                val storedAt = prefs.getLong(KEY_STORED_AT, 0L)
                prefs.edit().remove(KEY_PAYLOAD).remove(KEY_STORED_AT).commit()
                if (raw == null || !isFresh(System.currentTimeMillis(), storedAt)) {
                    null
                } else {
                    decode(raw)
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    internal fun isFresh(now: Long, storedAt: Long): Boolean {
        if (storedAt <= 0L) {
            return false
        }
        val age = now - storedAt
        return age in 0..TTL_MS
    }

    internal fun encode(payload: Map<String, Any?>): String {
        return (toJson(payload) as JSONObject).toString()
    }

    internal fun decode(raw: String): Map<String, Any?>? {
        val parsed = fromJson(JSONObject(raw))
        @Suppress("UNCHECKED_CAST")
        return parsed as? Map<String, Any?>
    }

    private fun toJson(value: Any?): Any {
        return when (value) {
            null -> JSONObject.NULL
            is Map<*, *> ->
                JSONObject().apply {
                    for ((key, nested) in value) {
                        if (key != null) {
                            put(key.toString(), toJson(nested))
                        }
                    }
                }
            is Iterable<*> ->
                JSONArray().apply {
                    for (nested in value) {
                        put(toJson(nested))
                    }
                }
            is Boolean, is Int, is Long, is Double, is String -> value
            else -> value.toString()
        }
    }

    private fun fromJson(value: Any?): Any? {
        return when (value) {
            null, JSONObject.NULL -> null
            is JSONObject -> {
                val out = LinkedHashMap<String, Any?>()
                for (key in value.keys()) {
                    out[key] = fromJson(value.get(key))
                }
                out
            }
            is JSONArray -> (0 until value.length()).map { fromJson(value.get(it)) }
            else -> value
        }
    }
}

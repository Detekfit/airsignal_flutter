package com.detekfit.airsignal_flutter

import android.content.Context
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * One-time click tokens issued when a tray notification is posted.
 *
 * The non-exported [AirsignalNotificationOpenReceiver] forwards the token to the
 * launcher activity. [AirsignalFlutterPlugin] only emits a click after consuming
 * a valid token — forged launcher intents without a real token are ignored.
 *
 * Tokens are kept in memory and mirrored to prefs so they survive process death
 * between post and tap.
 */
internal object AirsignalClickTokens {
    private const val PREFS = "airsignal_flutter_click_tokens"
    private const val MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000 // 7 days
    private val memory = ConcurrentHashMap.newKeySet<String>()

    fun issue(context: Context): String {
        prune(context)
        val token = UUID.randomUUID().toString()
        memory.add(token)
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong(token, System.currentTimeMillis())
            .apply()
        return token
    }

    /** Returns true once; subsequent calls for the same token return false. */
    fun consume(context: Context, token: String?): Boolean {
        if (token.isNullOrBlank()) {
            return false
        }
        val removedMemory = memory.remove(token)
        val prefs =
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val removedPrefs = prefs.contains(token)
        if (removedPrefs) {
            prefs.edit().remove(token).apply()
        }
        return removedMemory || removedPrefs
    }

    private fun prune(context: Context) {
        val prefs =
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val editor = prefs.edit()
        var changed = false
        for ((key, issuedAt) in prefs.all) {
            if (issuedAt is Long && now - issuedAt > MAX_AGE_MS) {
                editor.remove(key)
                memory.remove(key)
                changed = true
            }
        }
        if (changed) {
            editor.apply()
        }
    }
}

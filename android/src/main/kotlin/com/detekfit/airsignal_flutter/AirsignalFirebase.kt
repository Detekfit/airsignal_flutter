package com.detekfit.airsignal_flutter

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import org.json.JSONObject

/**
 * OneSignal-style FCM bootstrap: initialize Firebase with [FirebaseOptions]
 * from Airsignal (`GET /v1/config/firebase`), not host `google-services.json`.
 *
 * Service-account JSON stays on the Airsignal server for **send** only.
 */
internal object AirsignalFirebase {
    private const val TAG = "AirsignalFirebase"

    /**
     * Ensures the default [FirebaseApp] exists using programmatic options.
     * Returns false if options are incomplete.
     */
    fun ensureInitialized(context: Context, options: FirebaseOptions): Boolean {
        val appContext = context.applicationContext
        if (FirebaseApp.getApps(appContext).isNotEmpty()) {
            return true
        }
        return try {
            FirebaseApp.initializeApp(appContext, options)
            Log.i(TAG, "FirebaseApp initialized with programmatic options (no google-services.json)")
            true
        } catch (e: Exception) {
            Log.e(TAG, "FirebaseApp.initializeApp failed: ${e.message}")
            false
        }
    }

    /** Restore Firebase from last cached Airsignal config (MessagingService cold start). */
    fun ensureFromCache(context: Context): Boolean {
        val storage = AirsignalStorage(context)
        val options = storage.readFirebaseOptions() ?: return false
        return ensureInitialized(context, options)
    }

    fun messaging(context: Context): FirebaseMessaging {
        ensureFromCache(context)
        return FirebaseMessaging.getInstance()
    }

    fun optionsFromJson(json: JSONObject): FirebaseOptions? {
        val root = json.optJSONObject("firebase") ?: json
        val apiKey = root.optString("apiKey", "").trim()
        val applicationId = root.optString("appId", "").ifBlank {
            root.optString("applicationId", "")
        }.trim()
        val projectId = root.optString("projectId", "").trim()
        val gcmSenderId = root.optString("gcmSenderId", "").ifBlank {
            root.optString("messagingSenderId", "")
        }.trim()
        val storageBucket = root.optString("storageBucket", "").trim().ifBlank { null }

        if (apiKey.isEmpty() || applicationId.isEmpty() || projectId.isEmpty() || gcmSenderId.isEmpty()) {
            Log.e(
                TAG,
                "Incomplete firebase config (need apiKey, appId, projectId, gcmSenderId)",
            )
            return null
        }

        val builder =
            FirebaseOptions.Builder()
                .setApiKey(apiKey)
                .setApplicationId(applicationId)
                .setProjectId(projectId)
                .setGcmSenderId(gcmSenderId)
        if (storageBucket != null) {
            builder.setStorageBucket(storageBucket)
        }
        return builder.build()
    }
}

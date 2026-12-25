package com.detekfit.airsignal_flutter

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import org.json.JSONObject

/**
 * Bootstraps the push transport using client options from Airsignal
 * (`GET /v1/config/push`).
 *
 * Send credentials stay on the Airsignal server only.
 */
internal object AirsignalPushBootstrap {
    /**
     * Ensures the default push app exists using programmatic options from Airsignal.
     *
     * If a default app already exists for a **different** project/sender, returns false
     * so we do not register a foreign push token against Airsignal.
     */
    @Synchronized
    fun ensureInitialized(context: Context, options: FirebaseOptions): Boolean {
        val appContext = context.applicationContext
        val existing = FirebaseApp.getApps(appContext)
        if (existing.isNotEmpty()) {
            return try {
                val current = FirebaseApp.getInstance().options
                val matches =
                    current.projectId == options.projectId &&
                        current.gcmSenderId == options.gcmSenderId
                if (!matches) {
                    AirsignalSdk.getInstance(appContext).log(
                        "error",
                        "Host push project (${current.projectId}) does not match " +
                            "Airsignal push project (${options.projectId}). " +
                            "Push will not work until the host uses Airsignal's push " +
                            "config or removes its own default push app.",
                    )
                }
                matches
            } catch (e: Exception) {
                AirsignalSdk.getInstance(appContext).log(
                    "error",
                    "Push app already present but unreadable: " +
                        AirsignalLogSanitizer.describeFailure(e),
                )
                false
            }
        }
        return try {
            FirebaseApp.initializeApp(appContext, options)
            true
        } catch (e: Exception) {
            AirsignalSdk.getInstance(appContext).log(
                "error",
                "Push app initialize failed: ${AirsignalLogSanitizer.describeFailure(e)}",
            )
            false
        }
    }

    /** Restore push client options from last cached Airsignal config (cold start). */
    fun ensureFromCache(context: Context): Boolean {
        val storage = AirsignalStorage(context)
        val options = storage.readPushClientOptions() ?: return false
        return ensureInitialized(context, options)
    }

    fun messaging(context: Context): FirebaseMessaging {
        ensureFromCache(context)
        return FirebaseMessaging.getInstance()
    }

    fun optionsFromJson(json: JSONObject): FirebaseOptions? {
        val root = pushConfigRoot(json)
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

    /** Prefers `push`, then legacy `firebase`, then flat root. */
    fun pushConfigRoot(json: JSONObject): JSONObject {
        return json.optJSONObject("push")
            ?: json.optJSONObject("firebase")
            ?: json
    }
}

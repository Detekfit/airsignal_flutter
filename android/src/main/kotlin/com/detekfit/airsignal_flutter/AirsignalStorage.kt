package com.detekfit.airsignal_flutter

import android.content.Context
import android.content.SharedPreferences
import java.util.UUID

/**
 * Local persistence for subscriber id, **internal** subscription UUIDs, and profile meta.
 *
 * - [subscriberId] — public (send targeting / dashboard); exposed to host apps
 * - [subscriptionId] — SDK-internal **push** subscription UUID; never exposed via MethodChannel
 * - [emailSubscriptionId] — optional email-channel subscription UUID; never exposed
 *
 * Soft-unsubscribe only — never hard-deletes server records from the SDK.
 */
internal class AirsignalStorage(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var appId: String?
        get() = prefs.getString(KEY_APP_ID, null)
        set(value) = prefs.edit().putString(KEY_APP_ID, value).apply()

    var apiBaseUrl: String?
        get() = prefs.getString(KEY_API_BASE_URL, null)
        set(value) = prefs.edit().putString(KEY_API_BASE_URL, value).apply()

    var subscriberId: String?
        get() = prefs.getString(KEY_SUBSCRIBER_ID, null)
        set(value) {
            if (value.isNullOrEmpty()) {
                prefs.edit().remove(KEY_SUBSCRIBER_ID).apply()
            } else {
                prefs.edit().putString(KEY_SUBSCRIBER_ID, value).apply()
            }
        }

    /**
     * SDK-internal **push** subscription UUID (`subscriptionId` in Airsignal JSON).
     * Generated once per install/app and resent on upsert for device uniqueness.
     */
    var subscriptionId: String
        get() {
            val existing = prefs.getString(KEY_SUBSCRIPTION_ID, null)
            if (!existing.isNullOrBlank()) {
                return existing
            }
            val created = UUID.randomUUID().toString()
            prefs.edit().putString(KEY_SUBSCRIPTION_ID, created).apply()
            return created
        }
        set(value) {
            if (value.isBlank()) {
                return
            }
            prefs.edit().putString(KEY_SUBSCRIPTION_ID, value).apply()
        }

    /**
     * Optional email-channel subscription UUID from upsert (`channels.email` /
     * `subscriptions[]` where `channel=email`). Never exposed to host apps.
     */
    var emailSubscriptionId: String?
        get() = prefs.getString(KEY_EMAIL_SUBSCRIPTION_ID, null)
        set(value) {
            if (value.isNullOrEmpty()) {
                prefs.edit().remove(KEY_EMAIL_SUBSCRIPTION_ID).apply()
            } else {
                prefs.edit().putString(KEY_EMAIL_SUBSCRIPTION_ID, value).apply()
            }
        }

    var externalId: String?
        get() = prefs.getString(KEY_EXTERNAL_ID, null)
        set(value) {
            if (value.isNullOrEmpty()) {
                prefs.edit().remove(KEY_EXTERNAL_ID).apply()
            } else {
                prefs.edit().putString(KEY_EXTERNAL_ID, value).apply()
            }
        }

    var email: String?
        get() = prefs.getString(KEY_EMAIL, null)
        set(value) {
            if (value.isNullOrEmpty()) {
                prefs.edit().remove(KEY_EMAIL).apply()
            } else {
                prefs.edit().putString(KEY_EMAIL, value).apply()
            }
        }

    var name: String?
        get() = prefs.getString(KEY_NAME, null)
        set(value) {
            if (value.isNullOrEmpty()) {
                prefs.edit().remove(KEY_NAME).apply()
            } else {
                prefs.edit().putString(KEY_NAME, value).apply()
            }
        }

    var phone: String?
        get() = prefs.getString(KEY_PHONE, null)
        set(value) {
            if (value.isNullOrEmpty()) {
                prefs.edit().remove(KEY_PHONE).apply()
            } else {
                prefs.edit().putString(KEY_PHONE, value).apply()
            }
        }

    /** Push channel enabled (maps OS permission / opt-in → `pushEnabled`). */
    var pushEnabled: Boolean
        get() {
            if (prefs.contains(KEY_PUSH_ENABLED)) {
                return prefs.getBoolean(KEY_PUSH_ENABLED, false)
            }
            // Migrate from pre-0.2.0 key.
            return prefs.getBoolean("subscribed", false)
        }
        set(value) =
            prefs.edit()
                .putBoolean(KEY_PUSH_ENABLED, value)
                .remove("subscribed")
                .apply()

    /** User called optOut / denied permission — don't auto-enable push on token refresh. */
    var explicitlyOptedOut: Boolean
        get() = prefs.getBoolean(KEY_EXPLICIT_OPT_OUT, false)
        set(value) = prefs.edit().putBoolean(KEY_EXPLICIT_OPT_OUT, value).apply()

    var pushToken: String?
        get() = prefs.getString(KEY_FCM_TOKEN, null)
        set(value) {
            if (value.isNullOrEmpty()) {
                prefs.edit().remove(KEY_FCM_TOKEN).apply()
            } else {
                prefs.edit().putString(KEY_FCM_TOKEN, value).apply()
            }
        }

    /** Persist foreground tray preference across process restarts (default true). */
    var showNotificationOnForeground: Boolean
        get() = prefs.getBoolean(KEY_SHOW_NOTIFICATION_ON_FOREGROUND, true)
        set(value) =
            prefs.edit().putBoolean(KEY_SHOW_NOTIFICATION_ON_FOREGROUND, value).apply()

    /** Whether the host has been shown the POST_NOTIFICATIONS prompt at least once. */
    var permissionPrompted: Boolean
        get() = prefs.getBoolean(KEY_PERMISSION_PROMPTED, false)
        set(value) = prefs.edit().putBoolean(KEY_PERMISSION_PROMPTED, value).apply()

    var activeSessionStartedAtMs: Long
        get() = prefs.getLong(KEY_SESSION_STARTED_AT_MS, 0L)
        set(value) {
            val editor = prefs.edit()
            if (value <= 0L) {
                editor.remove(KEY_SESSION_STARTED_AT_MS)
            } else {
                editor.putLong(KEY_SESSION_STARTED_AT_MS, value)
            }
            editor.commit()
        }

    var lastSessionBackgroundedAtMs: Long
        get() = prefs.getLong(KEY_SESSION_BACKGROUNDED_AT_MS, 0L)
        set(value) {
            val editor = prefs.edit()
            if (value <= 0L) {
                editor.remove(KEY_SESSION_BACKGROUNDED_AT_MS)
            } else {
                editor.putLong(KEY_SESSION_BACKGROUNDED_AT_MS, value)
            }
            editor.commit()
        }

    fun clearActiveSession() {
        prefs.edit()
            .remove(KEY_SESSION_STARTED_AT_MS)
            .remove(KEY_SESSION_BACKGROUNDED_AT_MS)
            .commit()
    }

    fun savePushClientOptions(
        apiKey: String,
        applicationId: String,
        projectId: String,
        gcmSenderId: String,
        storageBucket: String?,
    ) {
        val editor =
            prefs.edit()
                .putString(KEY_FB_API_KEY, apiKey)
                .putString(KEY_FB_APP_ID, applicationId)
                .putString(KEY_FB_PROJECT_ID, projectId)
                .putString(KEY_FB_GCM_SENDER_ID, gcmSenderId)
        if (storageBucket.isNullOrBlank()) {
            editor.remove(KEY_FB_STORAGE_BUCKET)
        } else {
            editor.putString(KEY_FB_STORAGE_BUCKET, storageBucket)
        }
        editor.apply()
    }

    fun readPushClientOptions(): com.google.firebase.FirebaseOptions? {
        val apiKey = prefs.getString(KEY_FB_API_KEY, null) ?: return null
        val applicationId = prefs.getString(KEY_FB_APP_ID, null) ?: return null
        val projectId = prefs.getString(KEY_FB_PROJECT_ID, null) ?: return null
        val gcmSenderId = prefs.getString(KEY_FB_GCM_SENDER_ID, null) ?: return null
        val storageBucket = prefs.getString(KEY_FB_STORAGE_BUCKET, null)
        val builder =
            com.google.firebase.FirebaseOptions.Builder()
                .setApiKey(apiKey)
                .setApplicationId(applicationId)
                .setProjectId(projectId)
                .setGcmSenderId(gcmSenderId)
        if (!storageBucket.isNullOrBlank()) {
            builder.setStorageBucket(storageBucket)
        }
        return builder.build()
    }

    fun clearIdentity() {
        // Clears profile fields only. Never removes subscriberId / push subscriptionId.
        prefs.edit()
            .remove(KEY_EXTERNAL_ID)
            .remove(KEY_EMAIL)
            .remove(KEY_NAME)
            .remove(KEY_PHONE)
            .remove(KEY_EMAIL_SUBSCRIPTION_ID)
            .apply()
    }

    fun clearPushClientOptions() {
        prefs.edit()
            .remove(KEY_FB_API_KEY)
            .remove(KEY_FB_APP_ID)
            .remove(KEY_FB_PROJECT_ID)
            .remove(KEY_FB_GCM_SENDER_ID)
            .remove(KEY_FB_STORAGE_BUCKET)
            .apply()
    }

    /** Public snapshot for host apps — never includes [subscriptionId]. */
    fun subscriptionMap(): Map<String, Any?> =
        mapOf(
            "subscriberId" to subscriberId,
            "token" to pushToken,
            "optedIn" to pushEnabled,
        )

    companion object {
        private const val PREFS_NAME = "airsignal_flutter"
        private const val KEY_APP_ID = "appId"
        private const val KEY_API_BASE_URL = "apiBaseUrl"
        private const val KEY_SUBSCRIBER_ID = "subscriberId"
        private const val KEY_SUBSCRIPTION_ID = "subscriptionId"
        private const val KEY_EMAIL_SUBSCRIPTION_ID = "emailSubscriptionId"
        private const val KEY_EXTERNAL_ID = "externalId"
        private const val KEY_EMAIL = "email"
        private const val KEY_NAME = "name"
        private const val KEY_PHONE = "phone"
        private const val KEY_PUSH_ENABLED = "pushEnabled"
        private const val KEY_EXPLICIT_OPT_OUT = "explicitlyOptedOut"
        private const val KEY_FCM_TOKEN = "fcmToken"
        private const val KEY_SHOW_NOTIFICATION_ON_FOREGROUND = "showNotificationOnForeground"
        private const val KEY_PERMISSION_PROMPTED = "permissionPrompted"
        private const val KEY_SESSION_STARTED_AT_MS = "activeSessionStartedAtMs"
        private const val KEY_SESSION_BACKGROUNDED_AT_MS = "lastSessionBackgroundedAtMs"
        private const val KEY_FB_API_KEY = "firebaseApiKey"
        private const val KEY_FB_APP_ID = "firebaseAppId"
        private const val KEY_FB_PROJECT_ID = "firebaseProjectId"
        private const val KEY_FB_GCM_SENDER_ID = "firebaseGcmSenderId"
        private const val KEY_FB_STORAGE_BUCKET = "firebaseStorageBucket"
    }
}

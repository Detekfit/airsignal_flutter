package com.detekfit.airsignal_flutter

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.firebase.FirebaseApp
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Native Airsignal SDK coordinator: FCM token, collect HTTP, sessions, engagement, persistence.
 *
 * Collect + engagement only. Never send APIs. Never embeds `nsk_...` — App ID auth only.
 *
 * Identity:
 * - [subscriberId] public — persist + resend; expose to host apps
 * - [subscriptionId] SDK-internal device UUID — persist privately; never expose
 * - [externalId] optional login; many devices → one subscriber
 */
internal class AirsignalSdk private constructor(
    private val context: Context,
) {
    private val storage = AirsignalStorage(context)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val syncing = AtomicBoolean(false)

    @Volatile
    private var appId: String? = null

    @Volatile
    private var apiBaseUrl: String? = null

    @Volatile
    private var sdkVersion: String = "0.3.0"

    @Volatile
    private var logLevel: String = "warn"

    @Volatile
    private var sessionActive: Boolean = false

    @Volatile
    private var sessionStartedAtMs: Long = 0L

    var eventSink: EventSink? = null

    interface EventSink {
        fun onSubscriptionChanged(subscription: Map<String, Any?>)
    }

    fun initialize(appId: String, apiBaseUrl: String, sdkVersion: String) {
        val previousAppId = storage.appId
        if (previousAppId != null && previousAppId != appId) {
            storage.subscriberId = null
            storage.clearIdentity()
            // New app → new internal device id.
            storage.subscriptionId = java.util.UUID.randomUUID().toString()
        }

        this.appId = appId
        this.apiBaseUrl = apiBaseUrl
        this.sdkVersion = sdkVersion
        storage.appId = appId
        storage.apiBaseUrl = apiBaseUrl

        // Touch subscriptionId so it is generated before first upsert.
        storage.subscriptionId

        executor.execute {
            try {
                ensureFirebaseFromAirsignal()
                fetchTokenAndSync()
            } catch (e: Exception) {
                log(
                    "error",
                    "initialize push bootstrap failed: ${e.message}. " +
                        "Airsignal Settings → Sync FCM client config from Google. " +
                        "SDK will NOT register until FCM token is available.",
                )
            }
        }
    }

    fun setLogLevel(level: String) {
        logLevel = level
    }

    /**
     * Link [externalId] to the current device subscriber.
     * Does **not** flip pushEnabled — identity only.
     * Upsert always resends subscriberId + subscriptionId.
     */
    fun setExternalId(externalId: String) {
        storage.externalId = externalId
        if (!storage.fcmToken.isNullOrBlank()) {
            syncSubscription()
        } else {
            // Still try register path so token+identity land together when ready.
            fetchTokenAndSync()
        }
        emitSubscription()
    }

    fun logout() {
        storage.explicitlyOptedOut = true
        storage.pushEnabled = false
        softUnsubscribeOnly(pushOnly = true)
    }

    fun setEmail(email: String) {
        storage.email = email.ifBlank { null }
        if (!storage.fcmToken.isNullOrBlank()) {
            syncSubscription()
        }
    }

    fun setName(name: String) {
        storage.name = name.ifBlank { null }
        if (!storage.fcmToken.isNullOrBlank()) {
            syncSubscription()
        }
    }

    fun setPhone(phone: String) {
        storage.phone = phone.ifBlank { null }
        if (!storage.fcmToken.isNullOrBlank()) {
            syncSubscription()
        }
    }

    fun onPermissionResult(granted: Boolean) {
        storage.explicitlyOptedOut = !granted
        storage.pushEnabled = granted
        if (granted) {
            fetchTokenAndSync()
        } else {
            softUnsubscribeOnly(pushOnly = true)
        }
    }

    fun optOut() {
        storage.explicitlyOptedOut = true
        storage.pushEnabled = false
        softUnsubscribeOnly(pushOnly = true)
    }

    fun optIn() {
        storage.explicitlyOptedOut = false
        storage.pushEnabled = true
        fetchTokenAndSync()
    }

    fun onNewToken(token: String) {
        if (token.isBlank()) {
            return
        }
        storage.fcmToken = token
        if (!storage.explicitlyOptedOut) {
            storage.pushEnabled = true
            syncSubscription()
        } else if (storage.subscriberId != null) {
            heartbeat()
        }
        emitSubscription()
    }

    fun addTagsMapped(tags: Map<String, String>) {
        val id = storage.subscriberId
        if (id == null) {
            log("warn", "addTags skipped: no subscriberId yet")
            return
        }
        executor.execute {
            try {
                val body =
                    JSONObject().put(
                        "tags",
                        JSONObject().also { obj ->
                            for ((k, v) in tags) {
                                obj.put(k, v)
                            }
                        },
                    )
                apiOrNull()?.putTags(id, body)
                log("info", "tags upserted (mapped) count=${tags.size}")
            } catch (e: Exception) {
                log("error", "addTags failed: ${e.message}")
            }
        }
    }

    fun addTagValues(values: List<String>) {
        val id = storage.subscriberId
        if (id == null) {
            log("warn", "addTags skipped: no subscriberId yet")
            return
        }
        executor.execute {
            try {
                val arr = JSONArray()
                for (v in values) {
                    arr.put(v)
                }
                apiOrNull()?.putTags(id, JSONObject().put("values", arr))
                log("info", "tags upserted (values) count=${values.size}")
            } catch (e: Exception) {
                log("error", "addTags failed: ${e.message}")
            }
        }
    }

    fun removeTags(keys: List<String>?, values: List<String>?) {
        val id = storage.subscriberId
        if (id == null) {
            log("warn", "removeTags skipped: no subscriberId yet")
            return
        }
        executor.execute {
            try {
                val body = JSONObject()
                if (!keys.isNullOrEmpty()) {
                    val arr = JSONArray()
                    keys.forEach { arr.put(it) }
                    body.put("keys", arr)
                } else if (!values.isNullOrEmpty()) {
                    val arr = JSONArray()
                    values.forEach { arr.put(it) }
                    body.put("values", arr)
                } else {
                    return@execute
                }
                apiOrNull()?.deleteTags(id, body)
                log("info", "tags removed")
            } catch (e: Exception) {
                log("error", "removeTags failed: ${e.message}")
            }
        }
    }

    fun addAlias(key: String, value: String) {
        val id = storage.subscriberId
        if (id == null) {
            log("warn", "addAlias skipped: no subscriberId yet")
            return
        }
        executor.execute {
            try {
                apiOrNull()?.putAlias(id, key, value)
                log("info", "alias set key=$key")
            } catch (e: Exception) {
                log("error", "addAlias failed: ${e.message}")
            }
        }
    }

    fun addAliases(aliases: Map<String, String>) {
        val id = storage.subscriberId
        if (id == null) {
            log("warn", "addAliases skipped: no subscriberId yet")
            return
        }
        executor.execute {
            try {
                val obj = JSONObject()
                for ((k, v) in aliases) {
                    obj.put(k, v)
                }
                apiOrNull()?.putAliases(id, obj)
                log("info", "aliases upserted count=${aliases.size}")
            } catch (e: Exception) {
                log("error", "addAliases failed: ${e.message}")
            }
        }
    }

    fun removeAlias(key: String) {
        val id = storage.subscriberId
        if (id == null) {
            log("warn", "removeAlias skipped: no subscriberId yet")
            return
        }
        executor.execute {
            try {
                apiOrNull()?.deleteAlias(id, key)
                log("info", "alias removed key=$key")
            } catch (e: Exception) {
                log("error", "removeAlias failed: ${e.message}")
            }
        }
    }

    /**
     * Report engagement for dashboard Delivered / clicks / CTR.
     * [type]: received | clicked | buttonClicked
     */
    fun trackEngagement(
        notifyNotificationId: String,
        type: String,
        buttonId: String? = null,
    ) {
        if (notifyNotificationId.isBlank()) {
            return
        }
        val subscriberId = storage.subscriberId ?: return
        executor.execute {
            try {
                val body =
                    JSONObject().apply {
                        put("type", type)
                        put("subscriberId", subscriberId)
                        put("platform", "android")
                        if (type == "received") {
                            put("subscriptionId", storage.subscriptionId)
                        }
                        if (type == "buttonClicked" && !buttonId.isNullOrBlank()) {
                            put("buttonId", buttonId)
                        }
                    }
                apiOrNull()?.trackNotificationEvent(notifyNotificationId, body)
                log("verbose", "engagement $type id=$notifyNotificationId")
            } catch (e: Exception) {
                log("warn", "engagement $type failed: ${e.message}")
            }
        }
    }

    private fun softUnsubscribeOnly(pushOnly: Boolean) {
        val id = storage.subscriberId
        executor.execute {
            try {
                if (id != null) {
                    apiOrNull()?.softUnsubscribe(id, pushOnly = pushOnly)
                }
            } catch (e: Exception) {
                log("warn", "softUnsubscribe failed: ${e.message}")
            }
            if (storage.subscriberId != null && !storage.fcmToken.isNullOrBlank()) {
                syncSubscription()
            }
            emitSubscription()
        }
    }

    fun appResumed() {
        startSessionIfNeeded()
        heartbeat()
    }

    fun appPaused() {
        endSessionIfNeeded()
    }

    fun getPushSubscription(): Map<String, Any?> = storage.subscriptionMap()

    private fun startSessionIfNeeded() {
        val id = storage.subscriberId ?: return
        if (sessionActive) {
            return
        }
        sessionActive = true
        sessionStartedAtMs = System.currentTimeMillis()
        executor.execute {
            try {
                apiOrNull()?.recordSession(
                    id,
                    JSONObject()
                        .put("type", "start")
                        .put("subscriptionId", storage.subscriptionId),
                )
                log("verbose", "session start")
            } catch (e: Exception) {
                log("warn", "session start failed: ${e.message}")
            }
        }
    }

    private fun endSessionIfNeeded() {
        val id = storage.subscriberId ?: return
        if (!sessionActive) {
            return
        }
        val started = sessionStartedAtMs
        sessionActive = false
        sessionStartedAtMs = 0L
        val duration =
            if (started > 0) {
                ((System.currentTimeMillis() - started) / 1000L).coerceAtLeast(1)
            } else {
                1L
            }
        executor.execute {
            try {
                apiOrNull()?.recordSession(
                    id,
                    JSONObject()
                        .put("type", "end")
                        .put("subscriptionId", storage.subscriptionId)
                        .put("durationSeconds", duration)
                        .put("usageSeconds", duration),
                )
                log("verbose", "session end duration=${duration}s")
            } catch (e: Exception) {
                log("warn", "session end failed: ${e.message}")
            }
        }
    }

    private fun fetchTokenAndSync() {
        try {
            if (!ensureFirebaseFromAirsignal()) {
                log(
                    "error",
                    "Firebase not ready — NO fcmToken. Fix: Airsignal Settings → " +
                        "Sync FCM client config from Google. Skipping register.",
                )
                return
            }
            AirsignalFirebase.messaging(context).token
                .addOnSuccessListener { token ->
                    if (token.isNullOrBlank()) {
                        log("error", "FCM returned empty token — skipping register")
                        return@addOnSuccessListener
                    }
                    storage.fcmToken = token
                    log("info", "FCM token obtained (${token.take(12)}…)")
                    if (!storage.explicitlyOptedOut) {
                        storage.pushEnabled = true
                    }
                    syncSubscription()
                }
                .addOnFailureListener { e ->
                    log("error", "FCM token fetch failed: ${e.message}")
                }
        } catch (e: Exception) {
            log("error", "FCM registration failed: ${e.message}")
        }
    }

    private fun ensureFirebaseFromAirsignal(): Boolean {
        if (FirebaseApp.getApps(context).isNotEmpty()) {
            return true
        }

        val client = apiOrNull()
        if (client != null) {
            try {
                val json = client.fetchFirebaseConfig()
                val options = AirsignalFirebase.optionsFromJson(json)
                if (options != null) {
                    cacheFirebaseOptions(json)
                    return AirsignalFirebase.ensureInitialized(context, options)
                }
            } catch (e: Exception) {
                log("warn", "GET /config/firebase failed: ${e.message}")
            }
        }

        val cached = storage.readFirebaseOptions()
        if (cached != null) {
            log("info", "Using cached Firebase options")
            return AirsignalFirebase.ensureInitialized(context, cached)
        }
        return false
    }

    private fun cacheFirebaseOptions(json: JSONObject) {
        val root = json.optJSONObject("firebase") ?: json
        val apiKey = root.optString("apiKey", "")
        val applicationId =
            root.optString("appId", "").ifBlank { root.optString("applicationId", "") }
        val projectId = root.optString("projectId", "")
        val gcmSenderId =
            root.optString("gcmSenderId", "").ifBlank {
                root.optString("messagingSenderId", "")
            }
        val storageBucket = root.optString("storageBucket", "").ifBlank { null }
        if (apiKey.isNotBlank() && applicationId.isNotBlank() &&
            projectId.isNotBlank() && gcmSenderId.isNotBlank()
        ) {
            storage.saveFirebaseOptions(
                apiKey = apiKey,
                applicationId = applicationId,
                projectId = projectId,
                gcmSenderId = gcmSenderId,
                storageBucket = storageBucket,
            )
        }
    }

    /**
     * POST /v1/subscribers upsert — no tags/aliases.
     * Always resends public [subscriberId] + internal [subscriptionId].
     */
    private fun syncSubscription() {
        if (appId.isNullOrBlank() || apiBaseUrl.isNullOrBlank()) {
            return
        }
        val token = storage.fcmToken
        if (token.isNullOrBlank()) {
            log("warn", "Skip upsert: fcmToken missing")
            return
        }

        executor.execute {
            if (!syncing.compareAndSet(false, true)) {
                return@execute
            }
            try {
                val client = apiOrNull() ?: return@execute
                val device = DeviceCollector.collect(context, sdkVersion)
                val body =
                    JSONObject().apply {
                        storage.subscriberId?.let { put("subscriberId", it) }
                        put("subscriptionId", storage.subscriptionId)
                        storage.externalId?.let { put("externalId", it) }
                        storage.email?.let { put("email", it) }
                        storage.name?.let { put("name", it) }
                        storage.phone?.let { put("phone", it) }
                        put("fcmToken", token)
                        put("pushEnabled", storage.pushEnabled)
                        put("device", device)
                    }

                val response = client.upsertSubscriber(body)
                persistIdentityFromResponse(response)

                // Defense in depth: ensure device row with internal subscriptionId.
                try {
                    val attach =
                        client.attachDevice(
                            JSONObject().apply {
                                storage.subscriberId?.let { put("subscriberId", it) }
                                put("subscriptionId", storage.subscriptionId)
                                storage.externalId?.let { put("externalId", it) }
                                put("fcmToken", token)
                                put("pushEnabled", storage.pushEnabled)
                                put("device", device)
                            },
                        )
                    persistDeviceId(attach)
                } catch (e: Exception) {
                    log("warn", "attachDevice fallback: ${e.message}")
                }

                log(
                    "info",
                    "subscriber upserted id=${storage.subscriberId} " +
                        "fcmToken=yes externalId=${storage.externalId} " +
                        "pushEnabled=${storage.pushEnabled}",
                )
                emitSubscription()
                startSessionIfNeeded()
            } catch (e: Exception) {
                log("error", "subscriber sync failed: ${e.message}")
            } finally {
                syncing.set(false)
            }
        }
    }

    private fun persistIdentityFromResponse(response: JSONObject) {
        val subscriber = response.optJSONObject("subscriber") ?: response
        val id = subscriber.optString("id", "")
        if (id.isNotBlank()) {
            storage.subscriberId = id
        }
        val device = response.optJSONObject("device")
        if (device != null) {
            persistDeviceId(device)
        }
    }

    private fun persistDeviceId(obj: JSONObject) {
        val sid =
            obj.optString("subscriptionId", "").ifBlank {
                obj.optString("id", "")
            }
        if (sid.isNotBlank()) {
            storage.subscriptionId = sid
        }
        if (storage.subscriberId.isNullOrBlank()) {
            val sub = obj.optString("subscriberId", "")
            if (sub.isNotBlank()) {
                storage.subscriberId = sub
            }
        }
    }

    private fun heartbeat() {
        val id = storage.subscriberId ?: return
        if (appId.isNullOrBlank() || apiBaseUrl.isNullOrBlank()) {
            return
        }
        executor.execute {
            try {
                val client = apiOrNull() ?: return@execute
                val body =
                    JSONObject().apply {
                        put("subscriptionId", storage.subscriptionId)
                        storage.fcmToken?.let { put("fcmToken", it) }
                        put("pushEnabled", storage.pushEnabled)
                        put("device", DeviceCollector.collect(context, sdkVersion))
                    }
                client.heartbeat(id, body)
                log("verbose", "heartbeat ok")
            } catch (e: Exception) {
                log("warn", "heartbeat failed: ${e.message}")
            }
        }
    }

    private fun apiOrNull(): AirsignalApiClient? {
        val id = appId
        val base = apiBaseUrl
        if (id.isNullOrBlank() || base.isNullOrBlank()) {
            return null
        }
        return AirsignalApiClient(id, base, sdkVersion)
    }

    private fun emitSubscription() {
        val snapshot = storage.subscriptionMap()
        mainHandler.post {
            eventSink?.onSubscriptionChanged(snapshot)
        }
    }

    private fun log(level: String, message: String) {
        val order = listOf("none", "error", "warn", "info", "verbose")
        val current = order.indexOf(logLevel).coerceAtLeast(0)
        val msgLevel = order.indexOf(level).coerceAtLeast(0)
        if (msgLevel == 0 || current == 0 || msgLevel > current) {
            return
        }
        when (level) {
            "error" -> Log.e(TAG, message)
            "warn" -> Log.w(TAG, message)
            "info" -> Log.i(TAG, message)
            else -> Log.d(TAG, message)
        }
    }

    companion object {
        private const val TAG = "AirsignalSdk"

        @Volatile
        private var instance: AirsignalSdk? = null

        fun getInstance(context: Context): AirsignalSdk {
            val existing = instance
            if (existing != null) {
                return existing
            }
            return synchronized(this) {
                instance ?: AirsignalSdk(context.applicationContext).also { instance = it }
            }
        }

        /** Extract notifyNotificationId from FCM data / extras map. */
        fun extractAirsignalNotificationId(payload: Map<String, Any?>): String? {
            val direct =
                payload["notifyNotificationId"]?.toString()?.takeIf { it.isNotBlank() }
            if (direct != null) {
                return direct
            }
            val data = payload["data"]
            if (data is Map<*, *>) {
                return data["notifyNotificationId"]?.toString()?.takeIf { it.isNotBlank() }
            }
            return null
        }
    }
}

package com.detekfit.airsignal_flutter

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Native Airsignal SDK coordinator: push token, collect HTTP, sessions, engagement, persistence.
 *
 * Collect + engagement only. Never send APIs. Never embeds `nsk_...` — App ID auth only.
 *
 * Identity:
 * - [subscriberId] public — persist + resend; expose to host apps
 * - [subscriptionId] SDK-internal **push** subscription UUID — persist privately; never expose
 * - [emailSubscriptionId] optional email-channel UUID — persist privately; never expose
 * - [externalId] optional login; many devices → one subscriber
 */
internal class AirsignalSdk private constructor(
    private val context: Context,
) {
    private val storage = AirsignalStorage(context)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val syncing = AtomicBoolean(false)
    private val pendingResync = AtomicBoolean(false)

    @Volatile
    private var appId: String? = storage.appId

    @Volatile
    private var apiBaseUrl: String? = storage.apiBaseUrl

    @Volatile
    private var sdkVersion: String = "0.4.1"

    @Volatile
    private var logLevel: String = "warn"

    /**
     * In-memory session state. Host apps never see start/end/duration —
     * only Dart lifecycle → [appResumed] / [appPaused].
     *
     * ~30s grace:
     * - [appPaused] schedules a local `type: end` after [SESSION_GRACE_MS].
     * - Resume within the grace window cancels that end and keeps the same session
     *   (no new `type: start`).
     * - Resume after the end posts (or process death) POSTs a new `type: start`.
     */
    @Volatile
    private var sessionActive: Boolean = false

    @Volatile
    private var sessionStartedAtMs: Long = 0L

    /** Wall clock when the last session ended on pause; 0 = no grace window. */
    @Volatile
    private var lastBackgroundedAtMs: Long = 0L

    private var pendingEndSession: Runnable? = null

    /**
     * True while the process is in the foreground (ProcessLifecycleOwner).
     * Defaults to false until lifecycle observes ON_START — safer for tray gating
     * before Dart [initialize] wires observers.
     */
    @Volatile
    private var isInForeground: Boolean = false

    @Volatile
    private var sessionLifecycleEnabled: Boolean = false

    /**
     * When true, post a system tray notification even if the app is foreground.
     * Default true. Persisted so the messaging service always sees the latest value.
     */
    var showNotificationOnForeground: Boolean
        get() = storage.showNotificationOnForeground
        set(value) {
            storage.showNotificationOnForeground = value
        }

    /**
     * Always open https `launchUrl` on body clicks. Not host-configurable.
     */
    val openLaunchUrlAutomatically: Boolean
        get() = true

    var eventSink: EventSink? = null

    interface EventSink {
        fun onSubscriptionChanged(subscription: Map<String, Any?>)
    }

    init {
        // Observe process foreground for tray gating even before Dart initialize().
        mainHandler.post {
            try {
                androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.addObserver(
                    object : androidx.lifecycle.DefaultLifecycleObserver {
                        override fun onStart(owner: androidx.lifecycle.LifecycleOwner) {
                            isInForeground = true
                            if (sessionLifecycleEnabled) {
                                appResumed()
                            }
                        }

                        override fun onStop(owner: androidx.lifecycle.LifecycleOwner) {
                            isInForeground = false
                            if (sessionLifecycleEnabled) {
                                appPaused()
                            }
                        }
                    },
                )
            } catch (e: Exception) {
                log("warn", "ProcessLifecycleOwner unavailable: ${e.message}")
            }
        }
    }

    fun initialize(appId: String, apiBaseUrl: String, sdkVersion: String) {
        val previousAppId = storage.appId
        if (previousAppId != null && previousAppId != appId) {
            storage.subscriberId = null
            storage.clearIdentity()
            storage.pushToken = null
            storage.clearPushClientOptions()
            // New app → new internal push subscription id.
            storage.subscriptionId = java.util.UUID.randomUUID().toString()
            storage.emailSubscriptionId = null
            storage.clearActiveSession()
        }

        this.appId = appId
        this.apiBaseUrl = apiBaseUrl
        this.sdkVersion = sdkVersion
        storage.appId = appId
        storage.apiBaseUrl = apiBaseUrl

        // Touch subscriptionId so it is generated before first upsert.
        storage.subscriptionId

        // Blocking on the caller's worker thread (plugin already off main).
        ensurePushBootstrap(rethrowCollectAuth = true)
        sessionLifecycleEnabled = true

        executor.execute {
            try {
                fetchTokenAndSync()
            } catch (e: Exception) {
                log(
                    "error",
                    "initialize push registration failed: ${e.message}. " +
                        "SDK will NOT register until a push token is available.",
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
        if (!storage.pushToken.isNullOrBlank()) {
            syncSubscription()
        } else {
            // Still try register path so token+identity land together when ready.
            fetchTokenAndSync()
        }
        emitSubscription()
    }

    fun setEmail(email: String) {
        storage.email = email.ifBlank { null }
        if (!storage.pushToken.isNullOrBlank()) {
            syncSubscription()
        }
    }

    fun setName(name: String) {
        storage.name = name.ifBlank { null }
        if (!storage.pushToken.isNullOrBlank()) {
            syncSubscription()
        }
    }

    fun setPhone(phone: String) {
        storage.phone = phone.ifBlank { null }
        if (!storage.pushToken.isNullOrBlank()) {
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
        // Do not force pushEnabled until OS notification permission is granted.
        val notificationsEnabled =
            androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
        storage.pushEnabled = notificationsEnabled
        if (notificationsEnabled) {
            fetchTokenAndSync()
        } else {
            emitSubscription()
        }
    }

    fun onNewToken(token: String) {
        if (token.isBlank()) {
            return
        }
        storage.pushToken = token
        if (!storage.explicitlyOptedOut) {
            val notificationsEnabled =
                androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
            storage.pushEnabled = notificationsEnabled
            if (notificationsEnabled) {
                syncSubscription()
            }
        } else if (storage.subscriberId != null) {
            heartbeat()
        }
        emitSubscription()
    }

    /** @return false when the device is not registered yet (no subscriberId). */
    fun addTagsMapped(tags: Map<String, String>): Boolean {
        val id = storage.subscriberId
        if (id == null) {
            log("warn", "addTags skipped: no subscriberId yet")
            return false
        }
        executor.execute {
            try {
                val client = apiOrNull()
                if (client == null) {
                    log("error", "addTags failed: SDK not configured (missing appId/apiBaseUrl)")
                    return@execute
                }
                val body =
                    JSONObject().put(
                        "tags",
                        JSONObject().also { obj ->
                            for ((k, v) in tags) {
                                obj.put(k, v)
                            }
                        },
                    )
                client.putTags(id, body)
                log("verbose", "tags upserted (mapped) count=${tags.size}")
            } catch (e: Exception) {
                log("error", "addTags failed: ${e.message}")
            }
        }
        return true
    }

    /** @return false when the device is not registered yet (no subscriberId). */
    fun addTagValues(values: List<String>): Boolean {
        val id = storage.subscriberId
        if (id == null) {
            log("warn", "addTags skipped: no subscriberId yet")
            return false
        }
        executor.execute {
            try {
                val client = apiOrNull()
                if (client == null) {
                    log("error", "addTags failed: SDK not configured (missing appId/apiBaseUrl)")
                    return@execute
                }
                val arr = JSONArray()
                for (v in values) {
                    arr.put(v)
                }
                client.putTags(id, JSONObject().put("values", arr))
                log("verbose", "tags upserted (values) count=${values.size}")
            } catch (e: Exception) {
                log("error", "addTags failed: ${e.message}")
            }
        }
        return true
    }

    /** @return false when the device is not registered yet (no subscriberId). */
    fun removeTags(keys: List<String>?, values: List<String>?): Boolean {
        val id = storage.subscriberId
        if (id == null) {
            log("warn", "removeTags skipped: no subscriberId yet")
            return false
        }
        executor.execute {
            try {
                val client = apiOrNull()
                if (client == null) {
                    log("error", "removeTags failed: SDK not configured (missing appId/apiBaseUrl)")
                    return@execute
                }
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
                client.deleteTags(id, body)
                log("verbose", "tags removed")
            } catch (e: Exception) {
                log("error", "removeTags failed: ${e.message}")
            }
        }
        return true
    }

    /** @return false when the device is not registered yet (no subscriberId). */
    fun addAliases(aliases: Map<String, String>): Boolean {
        val id = storage.subscriberId
        if (id == null) {
            log("warn", "addAliases skipped: no subscriberId yet")
            return false
        }
        executor.execute {
            try {
                val client = apiOrNull()
                if (client == null) {
                    log("error", "addAliases failed: SDK not configured (missing appId/apiBaseUrl)")
                    return@execute
                }
                val obj = JSONObject()
                for ((k, v) in aliases) {
                    obj.put(k, v)
                }
                client.putAliases(id, obj)
                log("verbose", "aliases upserted count=${aliases.size}")
            } catch (e: Exception) {
                log("error", "addAliases failed: ${e.message}")
            }
        }
        return true
    }

    /** @return false when the device is not registered yet (no subscriberId). */
    fun removeAlias(key: String): Boolean {
        val id = storage.subscriberId
        if (id == null) {
            log("warn", "removeAlias skipped: no subscriberId yet")
            return false
        }
        executor.execute {
            try {
                val client = apiOrNull()
                if (client == null) {
                    log("error", "removeAlias failed: SDK not configured (missing appId/apiBaseUrl)")
                    return@execute
                }
                client.deleteAlias(id, key)
                log("verbose", "alias removed key=$key")
            } catch (e: Exception) {
                log("error", "removeAlias failed: ${e.message}")
            }
        }
        return true
    }

    /**
     * Report engagement for dashboard Delivered / clicks / CTR.
     * [type]: received | clicked | buttonClicked
     *
     * Always includes public [subscriberId] and internal [subscriptionId] (device)
     * when known so the server can set notification_events.device_id and click counts.
     */
    fun trackEngagement(
        notifyNotificationId: String,
        type: String,
        buttonId: String? = null,
    ) {
        if (notifyNotificationId.isBlank()) {
            return
        }
        // Rehydrate from storage if this process was started by a push before Dart initialize.
        if (appId.isNullOrBlank()) {
            appId = storage.appId
        }
        if (apiBaseUrl.isNullOrBlank()) {
            apiBaseUrl = storage.apiBaseUrl
        }
        if (apiOrNull() == null) {
            log("warn", "engagement $type skipped: SDK not configured id=$notifyNotificationId")
            return
        }
        val subscriberId = storage.subscriberId
        executor.execute {
            try {
                val body =
                    JSONObject().apply {
                        put("type", type)
                        if (!subscriberId.isNullOrBlank()) {
                            put("subscriberId", subscriberId)
                        }
                        put("platform", "android")
                        val subscriptionId = storage.subscriptionId
                        if (subscriptionId.isNotBlank()) {
                            put("subscriptionId", subscriptionId)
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
            if (storage.subscriberId != null && !storage.pushToken.isNullOrBlank()) {
                syncSubscription()
            }
            emitSubscription()
        }
    }

    fun appResumed() {
        isInForeground = true
        pendingEndSession?.let { mainHandler.removeCallbacks(it) }
        pendingEndSession = null

        val backgroundedAt = lastBackgroundedAtMs
        lastBackgroundedAtMs = 0L
        val withinGrace =
            backgroundedAt > 0L &&
                (System.currentTimeMillis() - backgroundedAt) < SESSION_GRACE_MS

        if (withinGrace && sessionActive) {
            storage.lastSessionBackgroundedAtMs = 0L
            log("verbose", "session grace: continued without new start")
        } else {
            finalizeOrphanedSessionIfNeeded()
            startSessionIfNeeded()
        }
        heartbeat()
    }

    fun appPaused() {
        isInForeground = false
        if (!sessionActive) {
            return
        }
        val now = System.currentTimeMillis()
        lastBackgroundedAtMs = now
        storage.lastSessionBackgroundedAtMs = now
        pendingEndSession?.let { mainHandler.removeCallbacks(it) }
        val end = Runnable {
            pendingEndSession = null
            endSessionIfNeeded(blocking = false)
        }
        pendingEndSession = end
        mainHandler.postDelayed(end, SESSION_GRACE_MS)
    }

    fun flushSessionEnd() {
        pendingEndSession?.let { mainHandler.removeCallbacks(it) }
        pendingEndSession = null
        endSessionIfNeeded(blocking = true)
    }

    fun getPushSubscription(): Map<String, Any?> = storage.subscriptionMap()

    fun isAppInForeground(): Boolean = isInForeground

    fun log(level: String, message: String) {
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

    private fun startSessionIfNeeded() {
        val id = storage.subscriberId ?: return
        val subscriptionId = storage.subscriptionId
        if (subscriptionId.isBlank()) {
            return
        }
        if (sessionActive) {
            return
        }
        sessionActive = true
        sessionStartedAtMs = System.currentTimeMillis()
        lastBackgroundedAtMs = 0L
        storage.activeSessionStartedAtMs = sessionStartedAtMs
        storage.lastSessionBackgroundedAtMs = 0L
        val body = AirsignalSessionPayload.build(type = "start", subscriptionId = subscriptionId)
        executor.execute {
            try {
                apiOrNull()?.recordSession(id, body)
                log("info", "session start subscriptionId=${subscriptionId.take(8)}…")
            } catch (e: AirsignalHttpException) {
                log("warn", "session start failed: HTTP ${e.statusCode} ${e.code ?: ""}".trim())
            } catch (e: Exception) {
                log("warn", "session start failed: ${e.message}")
            }
        }
    }

    private fun endSessionIfNeeded(blocking: Boolean) {
        val started =
            when {
                sessionStartedAtMs > 0L -> sessionStartedAtMs
                storage.activeSessionStartedAtMs > 0L -> storage.activeSessionStartedAtMs
                else -> 0L
            }
        if (started <= 0L) {
            clearSessionState()
            return
        }
        val id = storage.subscriberId
        val subscriptionId = storage.subscriptionId
        val nowMs = System.currentTimeMillis()
        val bgMs = storage.lastSessionBackgroundedAtMs
        val endedAt = if (bgMs in 1 until nowMs) bgMs else nowMs
        val durationSeconds = AirsignalSessionPayload.durationSeconds(started, endedAt)
        clearSessionState()
        if (id.isNullOrBlank() || subscriptionId.isBlank()) {
            log("warn", "session end skipped: missing subscriberId/subscriptionId")
            return
        }
        val body =
            AirsignalSessionPayload.build(
                type = "end",
                subscriptionId = subscriptionId,
                durationSeconds = durationSeconds,
            )
        val post = {
            try {
                apiOrNull()?.recordSession(id, body)
                log("info", "session end duration=${durationSeconds}s")
            } catch (e: AirsignalHttpException) {
                log("warn", "session end failed: HTTP ${e.statusCode} ${e.code ?: ""}".trim())
            } catch (e: Exception) {
                log("warn", "session end failed: ${e.message}")
            }
        }
        if (blocking) {
            val latch = java.util.concurrent.CountDownLatch(1)
            executor.execute {
                try {
                    post()
                } finally {
                    latch.countDown()
                }
            }
            try {
                latch.await(4, java.util.concurrent.TimeUnit.SECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        } else {
            executor.execute { post() }
        }
    }

    private fun finalizeOrphanedSessionIfNeeded() {
        val hasActive = sessionActive || storage.activeSessionStartedAtMs > 0L
        if (!hasActive) {
            return
        }
        endSessionIfNeeded(blocking = false)
    }

    private fun clearSessionState() {
        sessionActive = false
        sessionStartedAtMs = 0L
        lastBackgroundedAtMs = 0L
        storage.clearActiveSession()
    }

    private fun fetchTokenAndSync() {
        try {
            if (!ensurePushBootstrap()) {
                log(
                    "error",
                    "Push transport not ready — no push token. Fix: Airsignal Settings → " +
                        "Sync push client config. Skipping register.",
                )
                return
            }
            AirsignalPushBootstrap.messaging(context).token
                .addOnSuccessListener { token ->
                    if (token.isNullOrBlank()) {
                        log("error", "Empty push token — skipping register")
                        return@addOnSuccessListener
                    }
                    storage.pushToken = token
                    log("info", "Push token obtained (${token.take(12)}…)")
                    if (!storage.explicitlyOptedOut) {
                        val notificationsEnabled =
                            androidx.core.app.NotificationManagerCompat
                                .from(context)
                                .areNotificationsEnabled()
                        storage.pushEnabled = notificationsEnabled
                    }
                    syncSubscription()
                }
                .addOnFailureListener { e ->
                    log("error", "Push token fetch failed: ${e.message}")
                }
        } catch (e: Exception) {
            log("error", "Push registration failed: ${e.message}")
        }
    }

    private fun ensurePushBootstrap(rethrowCollectAuth: Boolean = false): Boolean {
        val client = apiOrNull()
        if (client != null) {
            try {
                val json = client.fetchPushConfig()
                val options = AirsignalPushBootstrap.optionsFromJson(json)
                if (options != null) {
                    cachePushClientOptions(json)
                    return AirsignalPushBootstrap.ensureInitialized(context, options)
                }
                log("error", "Incomplete push client config from Airsignal")
            } catch (e: AirsignalHttpException) {
                if (e.isCollectAuthFailure) {
                    log("error", "Collect auth failed: ${e.code} — ${e.message}")
                    if (rethrowCollectAuth) {
                        throw e
                    }
                    return false
                }
                log("warn", "Push client config fetch failed: ${e.message}")
            } catch (e: Exception) {
                log("warn", "Push client config fetch failed: ${e.message}")
            }
        }

        val cached = storage.readPushClientOptions()
        if (cached != null) {
            log("verbose", "Using cached push client options")
            return AirsignalPushBootstrap.ensureInitialized(context, cached)
        }
        return false
    }

    private fun cachePushClientOptions(json: JSONObject) {
        val root = AirsignalPushBootstrap.pushConfigRoot(json)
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
            storage.savePushClientOptions(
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
     * Always resends public [subscriberId] + internal push [subscriptionId].
     */
    private fun syncSubscription() {
        // Rehydrate if a push woke the process before Dart initialize().
        if (appId.isNullOrBlank()) {
            appId = storage.appId
        }
        if (apiBaseUrl.isNullOrBlank()) {
            apiBaseUrl = storage.apiBaseUrl
        }
        if (appId.isNullOrBlank() || apiBaseUrl.isNullOrBlank()) {
            log("warn", "Skip upsert: appId/apiBaseUrl missing (initialize not persisted yet)")
            return
        }
        val token = storage.pushToken
        if (token.isNullOrBlank()) {
            log("warn", "Skip upsert: push token missing")
            return
        }

        executor.execute {
            if (!syncing.compareAndSet(false, true)) {
                pendingResync.set(true)
                return@execute
            }
            try {
                do {
                    pendingResync.set(false)
                    val client = apiOrNull()
                    if (client == null) {
                        log("error", "subscriber sync failed: SDK not configured")
                        break
                    }
                    val latestToken = storage.pushToken
                    if (latestToken.isNullOrBlank()) {
                        log("warn", "Skip upsert: push token missing")
                        break
                    }
                    val device = DeviceCollector.collect(context, sdkVersion)
                    val body =
                        JSONObject().apply {
                            storage.subscriberId?.let { put("subscriberId", it) }
                            put("subscriptionId", storage.subscriptionId)
                            storage.externalId?.let { put("externalId", it) }
                            storage.email?.let { put("email", it) }
                            storage.name?.let { put("name", it) }
                            storage.phone?.let { put("phone", it) }
                            AirsignalIdentityParser.putTokenFields(this, latestToken)
                            put("pushEnabled", storage.pushEnabled)
                            put("device", device)
                        }

                    val response = client.upsertSubscriber(body)
                    persistIdentityFromResponse(response)

                    try {
                        val attachBody =
                            JSONObject().apply {
                                storage.subscriberId?.let { put("subscriberId", it) }
                                put("subscriptionId", storage.subscriptionId)
                                put("channel", "push")
                                storage.externalId?.let { put("externalId", it) }
                                AirsignalIdentityParser.putTokenFields(this, latestToken)
                                put("pushEnabled", storage.pushEnabled)
                                put("device", device)
                            }
                        val attach = client.upsertSubscription(attachBody)
                        persistIdentityFromResponse(attach)
                    } catch (e: AirsignalHttpException) {
                        handleUpsertSubscriptionError(e)
                    } catch (e: Exception) {
                        log("warn", "upsertSubscription soft fail: ${e.message}")
                    }

                    log("info", "user synced")
                    emitSubscription()
                    if (isInForeground) {
                        startSessionIfNeeded()
                    }
                } while (pendingResync.get())
            } catch (e: Exception) {
                log("error", "subscriber sync failed: ${e.message}")
            } finally {
                syncing.set(false)
                if (pendingResync.get()) {
                    syncSubscription()
                }
            }
        }
    }

    /**
     * Soft-handle subscription attach failures.
     * - 409 `pushTokenInUse` → refresh token and queue another sync
     * - 5xx / 502 → warn only (best-effort; never fails initialize)
     * - other 4xx with `error.code` → typed warn
     */
    private fun handleUpsertSubscriptionError(e: AirsignalHttpException) {
        if (AirsignalApiErrorParser.isPushTokenInUse(e.code, e.statusCode)) {
            log("warn", "pushTokenInUse — refreshing push token and retrying sync")
            storage.pushToken = null
            pendingResync.set(true)
            fetchTokenAndSync()
            return
        }
        if (e.statusCode >= 500) {
            log("warn", "upsertSubscription soft fail (HTTP ${e.statusCode}): ${e.message}")
            return
        }
        val code = e.code
        if (!code.isNullOrBlank()) {
            log("warn", "upsertSubscription failed ($code): ${e.message}")
        } else {
            log("warn", "upsertSubscription soft fail: ${e.message}")
        }
    }

    private fun persistIdentityFromResponse(response: JSONObject) {
        val parsed = AirsignalIdentityParser.parseUpsertResponse(response)
        if (!parsed.subscriberId.isNullOrBlank()) {
            storage.subscriberId = parsed.subscriberId
        }
        if (!parsed.pushSubscriptionId.isNullOrBlank()) {
            storage.subscriptionId = parsed.pushSubscriptionId
        }
        if (!parsed.emailSubscriptionId.isNullOrBlank()) {
            storage.emailSubscriptionId = parsed.emailSubscriptionId
        }
        if (!parsed.pushToken.isNullOrBlank() && storage.pushToken.isNullOrBlank()) {
            // Only fill a missing local token from the server — never overwrite a fresher device token.
            storage.pushToken = parsed.pushToken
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
                        val subscriptionId = storage.subscriptionId
                        if (subscriptionId.isNotBlank()) {
                            put("subscriptionId", subscriptionId)
                        }
                        storage.pushToken?.let { AirsignalIdentityParser.putTokenFields(this, it) }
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
        if (appId.isNullOrBlank()) {
            appId = storage.appId
        }
        if (apiBaseUrl.isNullOrBlank()) {
            apiBaseUrl = storage.apiBaseUrl
        }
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

    companion object {
        private const val TAG = "AirsignalSdk"

        /** Session boundary: resumes within this window reuse the prior session. */
        private const val SESSION_GRACE_MS = 30_000L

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

        /** Extract notifyNotificationId / notificationId from push payload / extras map. */
        fun extractAirsignalNotificationId(payload: Map<String, Any?>): String? {
            val keys = listOf(
                "notifyNotificationId",
                "notificationId",
                "notify_notification_id",
                "notification_id",
                "id",
                "_id",
            )
            for (k in keys) {
                val v = payload[k]?.toString()?.takeIf { it.isNotBlank() }
                if (v != null) return v
            }
            val data = payload["data"]
            if (data is Map<*, *>) {
                for (k in keys) {
                    val v = data[k]?.toString()?.takeIf { it.isNotBlank() }
                    if (v != null) return v
                }
            }
            return null
        }
    }
}

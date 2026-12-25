package com.detekfit.airsignal_flutter

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.firebase.FirebaseOptions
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
 * - [externalId] set via [login]; many devices → one subscriber
 *
 * [login] / [logout] throw on failure — never a silent success — so [storage]
 * only persists the new identity after the server confirms.
 */
internal class AirsignalSdk private constructor(
    private val context: Context,
) {
    private val storage = AirsignalStorage(context)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val configExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val configRefreshed = AtomicBoolean(false)
    private val syncing = AtomicBoolean(false)
    private val pendingResync = AtomicBoolean(false)

    @Volatile
    private var appId: String? = storage.appId

    @Volatile
    private var apiBaseUrl: String? = storage.apiBaseUrl

    @Volatile
    private var sdkVersion: String = "0.5.1"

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
                logFailure("verbose", "ProcessLifecycleOwner unavailable", e)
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

        sessionLifecycleEnabled = true

        // Hosts await initialize before their first frame: keep every network call in here.
        executor.execute {
            try {
                fetchTokenAndSync()
            } catch (e: Exception) {
                log(
                    "error",
                    "initialize push registration failed: ${AirsignalLogSanitizer.describeFailure(e)}. " +
                        "SDK will NOT register until a push token is available.",
                )
            }
        }
    }

    fun setLogLevel(level: String) {
        logLevel = level
    }

    /**
     * Switch user context to [externalId] (user context switch — identity only).
     * Does **not** flip pushEnabled.
     * Runs on the caller thread (plugin already uses a background executor).
     *
     * Throws when the SDK is not configured or the request fails — never a silent
     * success. [storage.externalId] is only persisted after the server confirms.
     */
    fun login(externalId: String) {
        val trimmed = externalId.trim()
        if (trimmed.isEmpty()) {
            return
        }
        ensureConfigured()
        ensureRegisteredForIdentity()
        try {
            val client = apiOrNull() ?: throw IllegalStateException("SDK not configured")
            val body =
                JSONObject().apply {
                    put("externalId", trimmed)
                    storage.subscriberId?.let { put("subscriberId", it) }
                    put("subscriptionId", storage.subscriptionId)
                    storage.pushToken?.let { AirsignalIdentityParser.putTokenFields(this, it) }
                }
            val response = client.login(body)
            persistIdentityFromResponse(response)
            storage.externalId = trimmed
            log("verbose", "login ok externalId=$trimmed subscriberId=${storage.subscriberId}")
            emitSubscription()
        } catch (e: Exception) {
            logFailure("error", "login failed", e)
            throw e
        }
    }

    /**
     * Leave identified account; this device becomes anonymous.
     * Does **not** soft-unsubscribe.
     * Runs on the caller thread (plugin already uses a background executor).
     *
     * Throws when the SDK is not configured or the request fails — never a silent
     * success. [storage.externalId] is only cleared after the server confirms.
     */
    fun logout() {
        ensureConfigured()
        ensureRegisteredForIdentity()
        try {
            val client = apiOrNull() ?: throw IllegalStateException("SDK not configured")
            val body =
                JSONObject().apply {
                    storage.subscriberId?.let { put("subscriberId", it) }
                    put("subscriptionId", storage.subscriptionId)
                    storage.pushToken?.let { AirsignalIdentityParser.putTokenFields(this, it) }
                }
            val response = client.logout(body)
            persistIdentityFromResponse(response)
            storage.externalId = null
            log("verbose", "logout ok subscriberId=${storage.subscriberId}")
            emitSubscription()
        } catch (e: Exception) {
            logFailure("error", "logout failed", e)
            throw e
        }
    }

    private fun ensureConfigured() {
        if (appId.isNullOrBlank()) {
            appId = storage.appId
        }
        if (apiBaseUrl.isNullOrBlank()) {
            apiBaseUrl = storage.apiBaseUrl
        }
    }

    /** Blocking upsert when we have a push token but no subscriber yet (before login/logout). */
    private fun ensureRegisteredForIdentity() {
        if (!storage.subscriberId.isNullOrBlank()) {
            return
        }
        val token = storage.pushToken
        if (token.isNullOrBlank()) {
            return
        }
        val client = apiOrNull() ?: return
        try {
            val device = collectDeviceForWire()
            val body =
                JSONObject().apply {
                    put("subscriptionId", storage.subscriptionId)
                    storage.email?.let { put("email", it) }
                    storage.name?.let { put("name", it) }
                    storage.phone?.let { put("phone", it) }
                    AirsignalIdentityParser.putTokenFields(this, token)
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
                        AirsignalIdentityParser.putTokenFields(this, token)
                        put("pushEnabled", storage.pushEnabled)
                        put("device", device)
                    }
                val attach = client.upsertSubscription(attachBody)
                persistIdentityFromResponse(attach)
            } catch (e: Exception) {
                logFailure("verbose", "ensureRegistered attach soft-failed", e)
            }
        } catch (e: Exception) {
            logFailure("verbose", "ensureRegistered upsert soft-failed", e)
        }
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
            log("verbose", "addTags skipped: no subscriberId yet")
            return false
        }
        executor.execute {
            try {
                val client = apiOrNull()
                if (client == null) {
                    log("error", "addTags failed: SDK not configured")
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
                logFailure("error", "addTags failed", e)
            }
        }
        return true
    }

    /** @return false when the device is not registered yet (no subscriberId). */
    fun addTagValues(values: List<String>): Boolean {
        val id = storage.subscriberId
        if (id == null) {
            log("verbose", "addTags skipped: no subscriberId yet")
            return false
        }
        executor.execute {
            try {
                val client = apiOrNull()
                if (client == null) {
                    log("error", "addTags failed: SDK not configured")
                    return@execute
                }
                val arr = JSONArray()
                for (v in values) {
                    arr.put(v)
                }
                client.putTags(id, JSONObject().put("values", arr))
                log("verbose", "tags upserted (values) count=${values.size}")
            } catch (e: Exception) {
                logFailure("error", "addTags failed", e)
            }
        }
        return true
    }

    /** @return false when the device is not registered yet (no subscriberId). */
    fun removeTags(keys: List<String>?, values: List<String>?): Boolean {
        val id = storage.subscriberId
        if (id == null) {
            log("verbose", "removeTags skipped: no subscriberId yet")
            return false
        }
        executor.execute {
            try {
                val client = apiOrNull()
                if (client == null) {
                    log("error", "removeTags failed: SDK not configured")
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
                logFailure("error", "removeTags failed", e)
            }
        }
        return true
    }

    /** @return false when the device is not registered yet (no subscriberId). */
    fun addAliases(aliases: Map<String, String>): Boolean {
        val id = storage.subscriberId
        if (id == null) {
            log("verbose", "addAliases skipped: no subscriberId yet")
            return false
        }
        executor.execute {
            try {
                val client = apiOrNull()
                if (client == null) {
                    log("error", "addAliases failed: SDK not configured")
                    return@execute
                }
                val obj = JSONObject()
                for ((k, v) in aliases) {
                    obj.put(k, v)
                }
                client.putAliases(id, obj)
                log("verbose", "aliases upserted count=${aliases.size}")
            } catch (e: Exception) {
                logFailure("error", "addAliases failed", e)
            }
        }
        return true
    }

    /** @return false when the device is not registered yet (no subscriberId). */
    fun removeAlias(key: String): Boolean {
        val id = storage.subscriberId
        if (id == null) {
            log("verbose", "removeAlias skipped: no subscriberId yet")
            return false
        }
        executor.execute {
            try {
                val client = apiOrNull()
                if (client == null) {
                    log("error", "removeAlias failed: SDK not configured")
                    return@execute
                }
                client.deleteAlias(id, key)
                log("verbose", "alias removed key=$key")
            } catch (e: Exception) {
                logFailure("error", "removeAlias failed", e)
            }
        }
        return true
    }

    /**
     * Report engagement for dashboard clicks / CTR.
     * [type]: clicked | buttonClicked
     * Delivered is counted server-side from FCM accept — do not send "received".
     *
     * Always includes public [subscriberId] and internal [subscriptionId] (device)
     * when known so the server can set notification_events.device_id and click counts.
     */
    fun trackEngagement(
        airsignalNotificationId: String,
        type: String,
        buttonId: String? = null,
    ) {
        if (airsignalNotificationId.isBlank()) {
            return
        }
        if (type != "clicked" && type != "buttonClicked") {
            log("verbose", "engagement skipped unsupported type=$type id=$airsignalNotificationId")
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
            log("verbose", "engagement $type skipped: SDK not configured id=$airsignalNotificationId")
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
                apiOrNull()?.trackNotificationEvent(airsignalNotificationId, body)
                log("verbose", "engagement $type id=$airsignalNotificationId")
            } catch (e: Exception) {
                logFailure("verbose", "engagement $type failed", e)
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
                logFailure("warn", "opt-out failed", e)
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
        val safe = AirsignalLogSanitizer.sanitize(message)
        when (level) {
            "error" -> Log.e(TAG, safe)
            "warn" -> Log.w(TAG, safe)
            "info" -> Log.i(TAG, safe)
            else -> Log.d(TAG, safe)
        }
    }

    private fun logFailure(level: String, what: String, error: Throwable) {
        log(level, "$what: ${AirsignalLogSanitizer.describeFailure(error)}")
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
                log("verbose", "session start")
            } catch (e: AirsignalHttpException) {
                logFailure("verbose", "session start failed", e)
            } catch (e: Exception) {
                logFailure("verbose", "session start failed", e)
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
            log("verbose", "session end skipped: missing subscriberId/subscriptionId")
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
                log("verbose", "session end")
            } catch (e: AirsignalHttpException) {
                logFailure("verbose", "session end failed", e)
            } catch (e: Exception) {
                logFailure("verbose", "session end failed", e)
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
                    log("verbose", "push token ready")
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
                    logFailure("error", "Push token fetch failed", e)
                }
        } catch (e: Exception) {
            logFailure("error", "Push registration failed", e)
        }
    }

    private fun ensurePushBootstrap(): Boolean {
        val cached = storage.readPushClientOptions()
        if (cached != null && AirsignalPushBootstrap.ensureInitialized(context, cached)) {
            refreshPushConfigOnce()
            return true
        }
        val fetched = fetchPushClientOptions() ?: return false
        return AirsignalPushBootstrap.ensureInitialized(context, fetched)
    }

    /** Updates the saved options for the next launch; the running push app keeps its own. */
    private fun refreshPushConfigOnce() {
        if (!configRefreshed.compareAndSet(false, true)) {
            return
        }
        configExecutor.execute {
            if (fetchPushClientOptions() == null) {
                configRefreshed.set(false)
            }
        }
    }

    private fun fetchPushClientOptions(): FirebaseOptions? {
        val client = apiOrNull() ?: return null
        try {
            val json = client.fetchPushConfig()
            val options = AirsignalPushBootstrap.optionsFromJson(json)
            if (options != null) {
                cachePushClientOptions(json)
                configRefreshed.set(true)
                return options
            }
            log("error", "Incomplete push client config from Airsignal")
        } catch (e: AirsignalHttpException) {
            if (e.isCollectAuthFailure) {
                log("error", "Collect auth failed: ${e.code}")
            } else {
                logFailure("verbose", "Push setup failed", e)
            }
        } catch (e: Exception) {
            logFailure("verbose", "Push setup failed", e)
        }
        return null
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
            log("verbose", "Skip sync: not initialized yet")
            return
        }
        val token = storage.pushToken
        if (token.isNullOrBlank()) {
            log("verbose", "Skip sync: push token missing")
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
                        log("error", "couldn't sync with Airsignal: SDK not configured")
                        break
                    }
                    val latestToken = storage.pushToken
                    if (latestToken.isNullOrBlank()) {
                        log("verbose", "Skip sync: push token missing")
                        break
                    }
                    val device = collectDeviceForWire()
                    val body =
                        JSONObject().apply {
                            storage.subscriberId?.let { put("subscriberId", it) }
                            put("subscriptionId", storage.subscriptionId)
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
                                AirsignalIdentityParser.putTokenFields(this, latestToken)
                                put("pushEnabled", storage.pushEnabled)
                                put("device", device)
                            }
                        val attach = client.upsertSubscription(attachBody)
                        persistIdentityFromResponse(attach)
                    } catch (e: AirsignalHttpException) {
                        handleUpsertSubscriptionError(e)
                    } catch (e: Exception) {
                        logFailure("verbose", "subscription sync soft-failed", e)
                    }

                    log("verbose", "user synced")
                    emitSubscription()
                    if (isInForeground) {
                        startSessionIfNeeded()
                    }
                } while (pendingResync.get())
            } catch (e: Exception) {
                logFailure("error", "couldn't sync with Airsignal", e)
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
            logFailure("verbose", "subscription sync soft-failed", e)
            return
        }
        val code = e.code
        if (!code.isNullOrBlank()) {
            log("warn", "subscription sync failed ($code)")
        } else {
            logFailure("verbose", "subscription sync soft-failed", e)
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
                        put("device", collectDeviceForWire())
                    }
                client.heartbeat(id, body)
                log("verbose", "heartbeat ok")
            } catch (e: Exception) {
                logFailure("verbose", "heartbeat failed", e)
            }
        }
    }

    private fun collectDeviceForWire(): JSONObject {
        return DeviceCollector.collect(context, sdkVersion)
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
        private const val TAG = "Airsignal"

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

        /** Prefer `airsignalNotificationId`; dual-read legacy aliases during transition. */
        fun extractAirsignalNotificationId(payload: Map<String, Any?>): String? {
            val keys = listOf(
                "airsignalNotificationId",
                "notifyNotificationId",
                "notificationId",
                "airsignal_notification_id",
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

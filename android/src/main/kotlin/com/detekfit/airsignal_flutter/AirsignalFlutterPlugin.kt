package com.detekfit.airsignal_flutter

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.flutter.embedding.engine.plugins.FlutterPlugin
import io.flutter.embedding.engine.plugins.activity.ActivityAware
import io.flutter.embedding.engine.plugins.activity.ActivityPluginBinding
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import io.flutter.plugin.common.MethodChannel.MethodCallHandler
import io.flutter.plugin.common.MethodChannel.Result
import io.flutter.plugin.common.PluginRegistry
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Thin Flutter MethodChannel bridge.
 *
 * Native [AirsignalSdk] owns push delivery (client options from Airsignal),
 * `/v1` collect HTTP, persistence, and heartbeats.
 * Host apps need **only** `airsignal_flutter`.
 */
class AirsignalFlutterPlugin :
    FlutterPlugin,
    MethodCallHandler,
    ActivityAware,
    PluginRegistry.RequestPermissionsResultListener,
    PluginRegistry.NewIntentListener {
    private lateinit var channel: MethodChannel
    private var applicationContext: Context? = null
    private var activity: Activity? = null
    private var activityBinding: ActivityPluginBinding? = null
    private var permissionResult: Result? = null
    private val bg = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    /** Click that opened the app before Dart was ready (cold start / process death). */
    @Volatile
    private var pendingLaunchPayload: Map<String, Any?>? = null

    /** True after Dart called initialize (method handler is attached). */
    @Volatile
    private var dartReady: Boolean = false

    override fun onAttachedToEngine(flutterPluginBinding: FlutterPlugin.FlutterPluginBinding) {
        applicationContext = flutterPluginBinding.applicationContext
        channel = MethodChannel(
            flutterPluginBinding.binaryMessenger,
            CHANNEL_NAME,
        )
        channel.setMethodCallHandler(this)
        instance = this
        ensureDefaultChannel(flutterPluginBinding.applicationContext)

        val sdk = AirsignalSdk.getInstance(flutterPluginBinding.applicationContext)
        // Best-effort: restore cached push client options before initialize() finishes.
        AirsignalPushBootstrap.ensureFromCache(flutterPluginBinding.applicationContext)
        sdk.eventSink =
            object : AirsignalSdk.EventSink {
                override fun onSubscriptionChanged(subscription: Map<String, Any?>) {
                    mainHandler.post {
                        if (this@AirsignalFlutterPlugin::channel.isInitialized) {
                            channel.invokeMethod("onSubscriptionChanged", subscription)
                        }
                    }
                }
            }
    }

    override fun onMethodCall(
        call: MethodCall,
        result: Result,
    ) {
        val ctx = applicationContext
        if (ctx == null) {
            result.error("no_context", "Plugin not attached", null)
            return
        }
        val sdk = AirsignalSdk.getInstance(ctx)

        when (call.method) {
            "initialize" -> {
                val appId = call.argument<String>("appId")?.trim().orEmpty()
                val apiBaseUrl = call.argument<String>("apiBaseUrl")?.trim().orEmpty()
                val sdkVersion = call.argument<String>("sdkVersion") ?: "0.5.0"
                if (appId.isEmpty() || apiBaseUrl.isEmpty()) {
                    result.error(
                        "invalid_args",
                        "appId and apiBaseUrl are required",
                        null,
                    )
                    return
                }
                val logLevel = call.argument<String>("logLevel")
                if (!logLevel.isNullOrBlank()) {
                    sdk.setLogLevel(logLevel)
                }
                sdk.showNotificationOnForeground =
                    call.argument<Boolean>("showNotificationOnForeground") ?: true
                ensureDefaultChannel(ctx)
                bg.execute {
                    try {
                        sdk.initialize(appId, apiBaseUrl, sdkVersion)
                        mainHandler.post {
                            dartReady = true
                            result.success(null)
                            mainHandler.post { flushPendingClick() }
                        }
                    } catch (e: AirsignalHttpException) {
                        val code = e.code?.takeIf { AirsignalApiErrorParser.isCollectAuthCode(it) }
                            ?: "initialize_failed"
                        mainHandler.post {
                            result.error(
                                code,
                                AirsignalLogSanitizer.sanitize(
                                    e.message ?: AirsignalLogSanitizer.describeFailure(e),
                                ),
                                null,
                            )
                        }
                    } catch (e: Exception) {
                        mainHandler.post {
                            result.error(
                                "initialize_failed",
                                AirsignalLogSanitizer.describeFailure(e),
                                null,
                            )
                        }
                    }
                }
            }

            "getLaunchNotification" -> {
                val pending = pendingLaunchPayload
                pendingLaunchPayload = null
                result.success(pending)
            }

            "login" -> {
                val externalId = call.argument<String>("externalId")?.trim().orEmpty()
                if (externalId.isEmpty()) {
                    result.error("invalid_args", "externalId is required", null)
                    return
                }
                bg.execute {
                    try {
                        sdk.login(externalId)
                        mainHandler.post { result.success(null) }
                    } catch (e: Exception) {
                        mainHandler.post {
                            result.error(
                                "login_failed",
                                AirsignalLogSanitizer.describeFailure(e),
                                null,
                            )
                        }
                    }
                }
            }

            "logout" -> {
                bg.execute {
                    try {
                        sdk.logout()
                        mainHandler.post { result.success(null) }
                    } catch (e: Exception) {
                        mainHandler.post {
                            result.error(
                                "logout_failed",
                                AirsignalLogSanitizer.describeFailure(e),
                                null,
                            )
                        }
                    }
                }
            }

            "requestPermission" -> {
                val fallback = call.argument<Boolean>("fallbackToSettings") ?: true
                requestPermission(sdk, result, fallbackToSettings = fallback)
            }

            "getPermissionStatus" -> result.success(currentPermissionStatus())

            "setEmail" -> {
                val email = call.argument<String>("email") ?: ""
                bg.execute {
                    sdk.setEmail(email)
                    mainHandler.post { result.success(null) }
                }
            }

            "setName" -> {
                val name = call.argument<String>("name") ?: ""
                bg.execute {
                    sdk.setName(name)
                    mainHandler.post { result.success(null) }
                }
            }

            "setPhone" -> {
                val phone = call.argument<String>("phone") ?: ""
                bg.execute {
                    sdk.setPhone(phone)
                    mainHandler.post { result.success(null) }
                }
            }

            "addTags" -> {
                bg.execute {
                    val tagsMap = call.argument<Map<String, Any?>>("tags")
                    val values = call.argument<List<Any?>>("values")
                    val ok =
                        if (tagsMap != null && tagsMap.isNotEmpty()) {
                            val mapped = LinkedHashMap<String, String>()
                            for ((k, v) in tagsMap) {
                                if (v != null) {
                                    mapped[k] = v.toString()
                                }
                            }
                            sdk.addTagsMapped(mapped)
                        } else if (values != null && values.isNotEmpty()) {
                            sdk.addTagValues(
                                values.mapNotNull {
                                    it?.toString()?.takeIf { s -> s.isNotBlank() }
                                },
                            )
                        } else {
                            true
                        }
                    mainHandler.post {
                        if (ok) {
                            result.success(null)
                        } else {
                            result.error(
                                "not_registered",
                                "Subscriber not registered yet — wait for initialize / token sync",
                                null,
                            )
                        }
                    }
                }
            }

            "removeTags" -> {
                bg.execute {
                    val keys = call.argument<List<Any?>>("keys")?.mapNotNull {
                        it?.toString()?.takeIf { s -> s.isNotBlank() }
                    }
                    val values = call.argument<List<Any?>>("values")?.mapNotNull {
                        it?.toString()?.takeIf { s -> s.isNotBlank() }
                    }
                    val ok = sdk.removeTags(keys, values)
                    mainHandler.post {
                        if (ok) {
                            result.success(null)
                        } else {
                            result.error(
                                "not_registered",
                                "Subscriber not registered yet — wait for initialize / token sync",
                                null,
                            )
                        }
                    }
                }
            }

            "addAliases" -> {
                bg.execute {
                    val aliases = call.argument<Map<String, Any?>>("aliases") ?: emptyMap()
                    val mapped = LinkedHashMap<String, String>()
                    for ((k, v) in aliases) {
                        if (v != null) {
                            mapped[k] = v.toString()
                        }
                    }
                    val ok = sdk.addAliases(mapped)
                    mainHandler.post {
                        if (ok) {
                            result.success(null)
                        } else {
                            result.error(
                                "not_registered",
                                "Subscriber not registered yet — wait for initialize / token sync",
                                null,
                            )
                        }
                    }
                }
            }

            "removeAlias" -> {
                val key = call.argument<String>("key")?.trim().orEmpty()
                if (key.isEmpty()) {
                    result.error("invalid_args", "key is required", null)
                    return
                }
                bg.execute {
                    val ok = sdk.removeAlias(key)
                    mainHandler.post {
                        if (ok) {
                            result.success(null)
                        } else {
                            result.error(
                                "not_registered",
                                "Subscriber not registered yet — wait for initialize / token sync",
                                null,
                            )
                        }
                    }
                }
            }

            "optOut" -> {
                bg.execute {
                    sdk.optOut()
                    mainHandler.post { result.success(null) }
                }
            }

            "optIn" -> {
                bg.execute {
                    sdk.optIn()
                    mainHandler.post { result.success(null) }
                }
            }

            "getPushSubscription" -> result.success(sdk.getPushSubscription())

            "setLogLevel" -> {
                val level = call.argument<String>("level") ?: "warn"
                sdk.setLogLevel(level)
                result.success(null)
            }

            "appResumed" -> {
                sdk.appResumed()
                result.success(null)
            }

            "appPaused" -> {
                sdk.appPaused()
                result.success(null)
            }

            "flushSessionEnd" -> {
                bg.execute {
                    sdk.flushSessionEnd()
                    mainHandler.post { result.success(null) }
                }
            }

            "getPlatformVersion" -> result.success("Android ${Build.VERSION.RELEASE}")

            else -> result.notImplemented()
        }
    }

    override fun onDetachedFromEngine(binding: FlutterPlugin.FlutterPluginBinding) {
        channel.setMethodCallHandler(null)
        dartReady = false
        applicationContext?.let { ctx ->
            val sdk = AirsignalSdk.getInstance(ctx)
            if (sdk.eventSink != null) {
                sdk.eventSink = null
            }
        }
        if (instance === this) {
            instance = null
        }
        applicationContext = null
    }

    override fun onAttachedToActivity(binding: ActivityPluginBinding) {
        activity = binding.activity
        activityBinding = binding
        binding.addRequestPermissionsResultListener(this)
        binding.addOnNewIntentListener(this)
        handleLaunchIntent(binding.activity.intent)
    }

    override fun onDetachedFromActivityForConfigChanges() {
        detachActivity()
    }

    override fun onReattachedToActivityForConfigChanges(binding: ActivityPluginBinding) {
        onAttachedToActivity(binding)
    }

    override fun onDetachedFromActivity() {
        applicationContext?.let { AirsignalSdk.getInstance(it).flushSessionEnd() }
        detachActivity()
    }

    private fun detachActivity() {
        activityBinding?.removeRequestPermissionsResultListener(this)
        activityBinding?.removeOnNewIntentListener(this)
        activityBinding = null
        activity = null
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ): Boolean {
        if (requestCode != PERMISSION_REQUEST_CODE) {
            return false
        }
        val pending = permissionResult ?: return false
        permissionResult = null
        val granted =
            grantResults.isNotEmpty() &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED
        applicationContext?.let { AirsignalSdk.getInstance(it).onPermissionResult(granted) }
        pending.success(granted)
        return true
    }

    override fun onNewIntent(intent: Intent): Boolean {
        activity?.intent = intent
        return handleLaunchIntent(intent)
    }

    private fun requestPermission(
        sdk: AirsignalSdk,
        result: Result,
        fallbackToSettings: Boolean,
    ) {
        val ctx = applicationContext
        if (ctx == null) {
            result.success(false)
            return
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            val enabled = NotificationManagerCompat.from(ctx).areNotificationsEnabled()
            sdk.onPermissionResult(enabled)
            result.success(enabled)
            return
        }

        val granted =
            ContextCompat.checkSelfPermission(
                ctx,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            sdk.onPermissionResult(true)
            result.success(true)
            return
        }

        val act = activity
        if (act == null) {
            result.success(false)
            return
        }

        val storage = AirsignalStorage(ctx)
        val shouldShowRationale =
            ActivityCompat.shouldShowRequestPermissionRationale(
                act,
                Manifest.permission.POST_NOTIFICATIONS,
            )
        if (fallbackToSettings && storage.permissionPrompted && !shouldShowRationale) {
            try {
                val settings =
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                act.startActivity(settings)
            } catch (_: Exception) {
                val fallback =
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", ctx.packageName, null)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                act.startActivity(fallback)
            }
            result.success(false)
            return
        }

        if (permissionResult != null) {
            result.error(
                "permission_in_progress",
                "Permission request already in progress",
                null,
            )
            return
        }

        permissionResult = result
        storage.permissionPrompted = true
        ActivityCompat.requestPermissions(
            act,
            arrayOf(Manifest.permission.POST_NOTIFICATIONS),
            PERMISSION_REQUEST_CODE,
        )
    }

    private fun currentPermissionStatus(): String {
        val ctx = applicationContext ?: return "notDetermined"
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            when (
                ContextCompat.checkSelfPermission(
                    ctx,
                    Manifest.permission.POST_NOTIFICATIONS,
                )
            ) {
                PackageManager.PERMISSION_GRANTED -> "granted"
                else -> {
                    val storage = AirsignalStorage(ctx)
                    if (storage.permissionPrompted) "denied" else "notDetermined"
                }
            }
        } else {
            if (NotificationManagerCompat.from(ctx).areNotificationsEnabled()) {
                "granted"
            } else {
                "denied"
            }
        }
    }

    private fun handleLaunchIntent(intent: Intent?): Boolean {
        if (intent == null) {
            return false
        }
        val extras = intent.extras ?: return false
        if (extras.getBoolean(EXTRA_CLICK_CONSUMED, false)) {
            return false
        }

        val isOurClick = extras.getBoolean(EXTRA_AIRSIGNAL_CLICK, false)
        val isNotificationClick = isOurClick || isNotificationClickIntent(extras)

        if (!isNotificationClick) {
            return false
        }

        val ctx = applicationContext ?: return false
        val payload = hashMapOf<String, Any?>()
        for (key in extras.keySet()) {
            if (key == EXTRA_CLICK_CONSUMED ||
                key == EXTRA_AIRSIGNAL_CLICK ||
                key == EXTRA_CLICK_TOKEN ||
                key == EXTRA_NOTIFICATION_ID
            ) {
                continue
            }
            payload[key] = sanitizeForChannel(extras.get(key))
        }
        payload["data"] = extractHostAdditionalData(payload)

        intent.putExtra(EXTRA_CLICK_CONSUMED, true)
        activity?.intent = intent

        // SDK-owned tray: trampoline already engaged + opened destination; app path only emits Dart.
        if (isOurClick) {
            val token = extras.getString(EXTRA_CLICK_TOKEN)
            if (!AirsignalClickTokens.consume(ctx, token)) {
                AirsignalSdk.getInstance(ctx).log("warn", "invalid click token")
                return false
            }
            emitClick(payload)
            return true
        }

        try {
            val opened = AirsignalClickProcessor.handle(ctx, payload)
            if (opened == AirsignalClickProcessor.OpenResult.OpenedBrowser) {
                dismissHostAfterSystemOpen()
            }
        } catch (e: Exception) {
            AirsignalSdk.getInstance(ctx).log(
                "warn",
                "couldn't open notification: ${AirsignalLogSanitizer.describeFailure(e)}",
            )
            return false
        }
        return true
    }

    internal fun emitForeground(
        payload: Map<String, Any?>,
        onDecision: ((Boolean) -> Unit)?,
    ) {
        val safe = sanitizeMapForChannel(payload)
        mainHandler.post {
            if (!this::channel.isInitialized || !dartReady) {
                onDecision?.invoke(false)
                return@post
            }
            val settled = AtomicBoolean(false)
            fun finish(prevented: Boolean) {
                if (settled.compareAndSet(false, true)) {
                    onDecision?.invoke(prevented)
                }
            }
            channel.invokeMethod(
                "onForegroundWillDisplay",
                safe,
                object : Result {
                    override fun success(result: Any?) {
                        val map = result as? Map<*, *>
                        finish(map?.get("preventDefault") == true)
                    }

                    override fun error(
                        errorCode: String,
                        errorMessage: String?,
                        errorDetails: Any?,
                    ) {
                        finish(false)
                    }

                    override fun notImplemented() {
                        finish(false)
                    }
                },
            )
            if (onDecision != null) {
                mainHandler.postDelayed({ finish(false) }, FOREGROUND_DECISION_TIMEOUT_MS)
            }
        }
    }

    internal fun emitClick(payload: Map<String, Any?>) {
        val safe = sanitizeMapForChannel(payload)
        mainHandler.post {
            if (dartReady && this::channel.isInitialized) {
                channel.invokeMethod("onNotificationClick", safe)
            } else {
                pendingLaunchPayload = safe
            }
        }
    }

    private fun dismissHostAfterSystemOpen() {
        val act = activity ?: return
        try {
            @Suppress("DEPRECATION")
            act.overridePendingTransition(0, 0)
            act.finishAndRemoveTask()
        } catch (_: Exception) {
            try {
                act.finish()
            } catch (_: Exception) {
            }
        }
    }

    private fun flushPendingClick() {
        val pending =
            pendingLaunchPayload
                ?: applicationContext?.let { AirsignalPendingClickStore.take(it) }
                ?: return
        pendingLaunchPayload = null
        if (this::channel.isInitialized) {
            channel.invokeMethod("onNotificationClick", sanitizeMapForChannel(pending))
        }
    }

    companion object {
        const val CHANNEL_NAME: String = "com.detekfit.airsignal_flutter/methods"
        internal const val EXTRA_AIRSIGNAL_CLICK: String = "airsignal_flutter_click"
        internal const val EXTRA_CLICK_TOKEN: String = "airsignal_flutter_click_token"
        internal const val EXTRA_NOTIFICATION_ID: String = "airsignal_flutter_notification_id"
        private const val EXTRA_CLICK_CONSUMED: String = "airsignal_flutter_click_consumed"
        private const val PERMISSION_REQUEST_CODE: Int = 5131348
        private const val CHANNEL_ID: String = "airsignal_push"
        private const val FOREGROUND_DECISION_TIMEOUT_MS: Long = 2_000L

        @Volatile
        internal var instance: AirsignalFlutterPlugin? = null

        /**
         * Delivers a click whose tap opened the browser instead of the app.
         * Dart may not be running, so the click is persisted for the next launch.
         */
        internal fun deliverDetachedClick(context: Context, payload: Map<String, Any?>) {
            val plugin = instance
            if (plugin != null && plugin.dartReady) {
                plugin.emitClick(payload)
            } else {
                AirsignalPendingClickStore.store(context, sanitizeMapForChannel(payload))
            }
        }

        internal fun isNotificationClickIntent(extras: android.os.Bundle): Boolean {
            if (extras.getBoolean(EXTRA_AIRSIGNAL_CLICK, false)) {
                return true
            }
            if (extras.containsKey("google.message_id") ||
                extras.containsKey("gcm.message_id") ||
                extras.containsKey("from") ||
                extras.containsKey("airsignalNotificationId") ||
                extras.containsKey("notifyNotificationId") ||
                extras.containsKey("notificationId") ||
                extras.containsKey("airsignal_notification_id") ||
                extras.containsKey("notify_notification_id") ||
                extras.containsKey("launchUrl")
            ) {
                return true
            }
            return false
        }

        /**
         * Custom Airsignal send `data` keys only.
         * Excludes platform transport extras and Airsignal reserved fields
         * (those are read as typed notification fields, not additionalData).
         */
        internal fun extractHostAdditionalData(source: Map<String, Any?>): Map<String, Any?> {
            val out = LinkedHashMap<String, Any?>()
            val nested = source["data"]
            val candidates: Map<String, Any?> =
                if (nested is Map<*, *>) {
                    val m = LinkedHashMap<String, Any?>()
                    for ((k, v) in nested) {
                        if (k != null) {
                            m[k.toString()] = v
                        }
                    }
                    for ((k, v) in source) {
                        if (k != "data") {
                            m.putIfAbsent(k, v)
                        }
                    }
                    m
                } else {
                    source
                }
            for ((key, value) in candidates) {
                if (key == "data") continue
                if (isPlatformOrReservedDataKey(key)) continue
                out[key] = value
            }
            return out
        }

        internal fun isPlatformOrReservedDataKey(key: String): Boolean {
            val k = key.trim()
            if (k.isEmpty()) return true
            val lower = k.lowercase()
            if (lower == "from" ||
                lower == "collapse_key" ||
                lower == "google.message_id" ||
                lower == "gcm.message_id" ||
                lower.startsWith("google.") ||
                lower.startsWith("gcm.") ||
                lower.startsWith("com.google.")
            ) {
                return true
            }
            if (RESERVED_DATA_KEYS.contains(k)) {
                return true
            }
            if (lower.startsWith("airsignal_flutter")) {
                return true
            }
            return false
        }

        private val RESERVED_DATA_KEYS =
            setOf(
                "title",
                "body",
                "heading",
                "content",
                "launchUrl",
                "url",
                "imageUrl",
                "actionId",
                "notifyActionId",
                "notificationId",
                "airsignalNotificationId",
                "notifyNotificationId",
                "androidButtons",
            )

        /**
         * [StandardMessageCodec] cannot encode Android [android.os.Bundle] (and several
         * other platform types). Push click intents often nest Bundles in extras — convert
         * everything to codec-safe Maps/Lists/primitives before MethodChannel invoke.
         */
        internal fun sanitizeMapForChannel(input: Map<String, Any?>): Map<String, Any?> {
            val out = LinkedHashMap<String, Any?>()
            for ((key, value) in input) {
                out[key] = sanitizeForChannel(value)
            }
            return out
        }

        internal fun sanitizeForChannel(value: Any?): Any? {
            return when (value) {
                null -> null
                is Boolean, is Int, is Long, is Double -> value
                is Float -> value.toDouble()
                is Number -> value.toDouble()
                is String -> value
                is CharSequence -> value.toString()
                is ByteArray -> value
                is IntArray -> value.toList()
                is LongArray -> value.toList()
                is DoubleArray -> value.toList()
                is FloatArray -> value.map { it.toDouble() }
                is BooleanArray -> value.toList()
                is Array<*> -> value.map { sanitizeForChannel(it) }
                is android.os.Bundle -> {
                    val map = LinkedHashMap<String, Any?>()
                    for (key in value.keySet()) {
                        map[key] = sanitizeForChannel(value.get(key))
                    }
                    map
                }
                is Map<*, *> -> {
                    val map = LinkedHashMap<String, Any?>()
                    for ((k, v) in value) {
                        if (k != null) {
                            map[k.toString()] = sanitizeForChannel(v)
                        }
                    }
                    map
                }
                is Iterable<*> -> value.map { sanitizeForChannel(it) }
                else -> value.toString()
            }
        }

        private fun ensureDefaultChannel(context: Context?) {
            if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                return
            }
            val manager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing != null) {
                existing.name = "AirSignal Push"
                existing.description = "AirSignal push notifications"
                manager.createNotificationChannel(existing)
                return
            }
            val channel =
                NotificationChannel(
                    CHANNEL_ID,
                    "AirSignal Push",
                    NotificationManager.IMPORTANCE_HIGH,
                )
            channel.description = "AirSignal push notifications"
            channel.enableVibration(true)
            channel.vibrationPattern = longArrayOf(0, 250, 250, 250)
            channel.enableLights(true)
            manager.createNotificationChannel(channel)
        }
    }
}

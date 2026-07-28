package com.detekfit.airsignal_flutter

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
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

/**
 * Thin Flutter MethodChannel bridge.
 *
 * Native [AirsignalSdk] owns FCM (programmatic FirebaseOptions from Airsignal),
 * `/v1` collect HTTP, persistence, and heartbeats.
 * Host apps need **only** `airsignal_flutter` — no `google-services.json`,
 * no Google Services Gradle plugin, no `firebase_messaging`.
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
        // Best-effort: restore cached Firebase options before initialize() finishes.
        AirsignalFirebase.ensureFromCache(flutterPluginBinding.applicationContext)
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
                val sdkVersion = call.argument<String>("sdkVersion") ?: "0.1.0"
                if (appId.isEmpty() || apiBaseUrl.isEmpty()) {
                    result.error(
                        "invalid_args",
                        "appId and apiBaseUrl are required",
                        null,
                    )
                    return
                }
                ensureDefaultChannel(ctx)
                bg.execute {
                    try {
                        sdk.initialize(appId, apiBaseUrl, sdkVersion)
                        mainHandler.post {
                            dartReady = true
                            flushPendingClick()
                            result.success(null)
                        }
                    } catch (e: Exception) {
                        mainHandler.post {
                            result.error("initialize_failed", e.message, null)
                        }
                    }
                }
            }

            "getLaunchNotification" -> {
                val pending = pendingLaunchPayload
                pendingLaunchPayload = null
                result.success(pending)
            }

            "setExternalId" -> {
                val externalId = call.argument<String>("externalId")?.trim().orEmpty()
                if (externalId.isEmpty()) {
                    result.error("invalid_args", "externalId is required", null)
                    return
                }
                bg.execute {
                    sdk.setExternalId(externalId)
                    mainHandler.post { result.success(null) }
                }
            }

            "logout" -> {
                bg.execute {
                    sdk.logout()
                    mainHandler.post { result.success(null) }
                }
            }

            "requestPermission" -> requestPermission(sdk, result)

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
                    if (tagsMap != null && tagsMap.isNotEmpty()) {
                        val mapped = LinkedHashMap<String, String>()
                        for ((k, v) in tagsMap) {
                            if (v != null) {
                                mapped[k] = v.toString()
                            }
                        }
                        sdk.addTagsMapped(mapped)
                    } else if (values != null && values.isNotEmpty()) {
                        sdk.addTagValues(values.mapNotNull { it?.toString()?.takeIf { s -> s.isNotBlank() } })
                    }
                    mainHandler.post { result.success(null) }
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
                    sdk.removeTags(keys, values)
                    mainHandler.post { result.success(null) }
                }
            }

            "addAlias" -> {
                val key = call.argument<String>("key")?.trim().orEmpty()
                val value = call.argument<String>("value")?.trim().orEmpty()
                if (key.isEmpty() || value.isEmpty()) {
                    result.error("invalid_args", "key and value are required", null)
                    return
                }
                bg.execute {
                    sdk.addAlias(key, value)
                    mainHandler.post { result.success(null) }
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
                    sdk.addAliases(mapped)
                    mainHandler.post { result.success(null) }
                }
            }

            "removeAlias" -> {
                val key = call.argument<String>("key")?.trim().orEmpty()
                if (key.isEmpty()) {
                    result.error("invalid_args", "key is required", null)
                    return
                }
                bg.execute {
                    sdk.removeAlias(key)
                    mainHandler.post { result.success(null) }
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

            "getPlatformVersion" -> result.success("Android ${Build.VERSION.RELEASE}")

            else -> result.notImplemented()
        }
    }

    override fun onDetachedFromEngine(binding: FlutterPlugin.FlutterPluginBinding) {
        channel.setMethodCallHandler(null)
        dartReady = false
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

        if (permissionResult != null) {
            result.error(
                "permission_in_progress",
                "Permission request already in progress",
                null,
            )
            return
        }

        permissionResult = result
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
                else -> "denied"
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

        // Require a push-ish marker so normal launcher intents are ignored.
        val isPush =
            extras.getBoolean(EXTRA_AIRSIGNAL_CLICK, false) ||
                extras.containsKey("google.message_id") ||
                extras.containsKey("gcm.message_id") ||
                extras.containsKey("google.sent_time") ||
                extras.containsKey("notificationId") ||
                (extras.containsKey("from") &&
                    (extras.containsKey("title") ||
                        extras.containsKey("body") ||
                        extras.size() > 2)) ||
                extras.containsKey("title") ||
                extras.containsKey("body")

        if (!isPush) {
            return false
        }

        val payload = hashMapOf<String, Any?>()
        for (key in extras.keySet()) {
            if (key == EXTRA_CLICK_CONSUMED || key == EXTRA_AIRSIGNAL_CLICK) {
                continue
            }
            payload[key] = extras.get(key)
        }
        val data = hashMapOf<String, Any?>()
        for ((key, value) in payload) {
            if (key != "title" && key != "body" && key != "notificationId" && key != "data") {
                data[key] = value
            }
        }
        if (!payload.containsKey("data")) {
            payload["data"] = data
        }

        // Prevent re-delivery on config change / recreate.
        intent.putExtra(EXTRA_CLICK_CONSUMED, true)
        activity?.intent = intent

        emitClick(payload)
        return true
    }

    internal fun emitToken(token: String) {
        applicationContext?.let { AirsignalSdk.getInstance(it).onNewToken(token) }
    }

    internal fun emitForeground(payload: Map<String, Any?>) {
        mainHandler.post {
            if (this::channel.isInitialized && dartReady) {
                channel.invokeMethod("onForegroundWillDisplay", payload)
            }
        }
    }

    internal fun emitClick(payload: Map<String, Any?>) {
        // Engagement: open / action button (dashboard CTR).
        val ctx = applicationContext
        if (ctx != null) {
            val notifyId = AirsignalSdk.extractAirsignalNotificationId(payload)
            if (!notifyId.isNullOrBlank()) {
                val actionId =
                    payload["actionId"]?.toString()?.takeIf { it.isNotBlank() }
                        ?: (payload["data"] as? Map<*, *>)?.get("actionId")?.toString()
                val sdk = AirsignalSdk.getInstance(ctx)
                if (!actionId.isNullOrBlank()) {
                    sdk.trackEngagement(notifyId, "buttonClicked", buttonId = actionId)
                } else {
                    sdk.trackEngagement(notifyId, "clicked")
                }
            }
        }

        mainHandler.post {
            if (dartReady && this::channel.isInitialized) {
                channel.invokeMethod("onNotificationClick", payload)
            } else {
                // App opened from killed state before Flutter initialize().
                pendingLaunchPayload = payload
            }
        }
    }

    private fun flushPendingClick() {
        val pending = pendingLaunchPayload ?: return
        pendingLaunchPayload = null
        if (this::channel.isInitialized) {
            channel.invokeMethod("onNotificationClick", pending)
        }
    }

    companion object {
        const val CHANNEL_NAME: String = "com.detekfit.airsignal_flutter/methods"
        internal const val EXTRA_AIRSIGNAL_CLICK: String = "airsignal_flutter_click"
        private const val EXTRA_CLICK_CONSUMED: String = "airsignal_flutter_click_consumed"
        private const val PERMISSION_REQUEST_CODE: Int = 5131348
        private const val CHANNEL_ID: String = "airsignal_default"

        @Volatile
        internal var instance: AirsignalFlutterPlugin? = null

        private fun ensureDefaultChannel(context: Context?) {
            if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                return
            }
            val manager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) != null) {
                return
            }
            val channel =
                NotificationChannel(
                    CHANNEL_ID,
                    "Airsignal",
                    NotificationManager.IMPORTANCE_DEFAULT,
                )
            channel.description = "Airsignal push notifications"
            manager.createNotificationChannel(channel)
        }
    }
}

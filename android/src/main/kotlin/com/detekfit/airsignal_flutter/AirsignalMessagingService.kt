package com.detekfit.airsignal_flutter

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Receives push messages and bridges them to Flutter / [AirsignalSdk].
 * Supports imageUrl, launchUrl, and androidButtons from Airsignal send payloads.
 */
class AirsignalMessagingService : FirebaseMessagingService() {
    private val io = Executors.newSingleThreadExecutor()

    override fun onCreate() {
        super.onCreate()
        AirsignalPushBootstrap.ensureFromCache(applicationContext)
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        // Single path: SDK owns persistence + upsert.
        AirsignalSdk.getInstance(applicationContext).onNewToken(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)

        val payload = HashMap<String, Any?>()
        payload["notificationId"] = message.messageId
        payload.putAll(message.data)

        message.notification?.let { notification ->
            if (notification.title != null) {
                payload["title"] = notification.title
            }
            if (notification.body != null) {
                payload["body"] = notification.body
            }
            if (notification.imageUrl != null) {
                payload["imageUrl"] = notification.imageUrl
            }
        }

        payload["data"] =
            AirsignalFlutterPlugin.extractHostAdditionalData(
                HashMap<String, Any?>(message.data),
            )

        val sdk = AirsignalSdk.getInstance(applicationContext)
        val plugin = AirsignalFlutterPlugin.instance
        val showFg = sdk.showNotificationOnForeground
        val inFg = sdk.isAppInForeground()

        fun showTrayIfNeeded(preventDefault: Boolean) {
            val shouldShowTray =
                when {
                    plugin == null -> true
                    !inFg -> true
                    preventDefault -> false
                    else -> showFg
                }
            if (shouldShowTray) {
                showLocalNotification(payload)
            }
        }

        if (plugin != null && inFg) {
            plugin.emitForeground(payload) { prevented ->
                showTrayIfNeeded(prevented)
            }
        } else {
            plugin?.emitForeground(payload, onDecision = null)
            showTrayIfNeeded(preventDefault = false)
        }
    }

    private fun showLocalNotification(payload: Map<String, Any?>) {
        ensureChannel()
        val title = payload["title"]?.toString() ?: "Airsignal"
        val body = payload["body"]?.toString() ?: ""
        val imageUrl = payload["imageUrl"]?.toString()
        val launchUrl = payload["launchUrl"]?.toString()
        val notificationId =
            (
                AirsignalSdk.extractAirsignalNotificationId(payload)?.hashCode()
                    ?: System.currentTimeMillis().toInt()
            ).let { if (it == 0) System.currentTimeMillis().toInt() else it }

        val contentIntent = buildContentIntent(payload, title, body, launchUrl, notificationId)
        val builder =
            NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(resolveSmallIcon())
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(contentIntent)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(
                    NotificationCompat.DEFAULT_SOUND or
                        NotificationCompat.DEFAULT_VIBRATE or
                        NotificationCompat.DEFAULT_LIGHTS,
                )
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

        addActionButtons(builder, payload, notificationId)

        val sdk = AirsignalSdk.getInstance(applicationContext)

        fun post() {
            try {
                if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) {
                    sdk.log("warn", "notifications disabled")
                    return
                }
                NotificationManagerCompat.from(this).notify(notificationId, builder.build())
            } catch (e: Exception) {
                sdk.log(
                    "warn",
                    "couldn't show notification: ${AirsignalLogSanitizer.describeFailure(e)}",
                )
            }
        }

        if (!imageUrl.isNullOrBlank()) {
            io.execute {
                val bitmap = downloadBitmap(imageUrl)
                if (bitmap != null) {
                    builder.setLargeIcon(bitmap)
                    builder.setStyle(
                        NotificationCompat.BigPictureStyle()
                            .bigPicture(bitmap)
                            .bigLargeIcon(null as Bitmap?)
                            .setSummaryText(body),
                    )
                }
                post()
            }
        } else {
            post()
        }
    }

    private fun resolveSmallIcon(): Int {
        val res = resources
        val pkg = packageName
        // Prefer host-overridable names first so the plugin's bundled icon does not win.
        val candidates =
            listOf(
                "notification_icon",
                "ic_notification",
                "ic_stat_notify",
                "ic_stat_airsignal",
            )
        for (name in candidates) {
            val id = res.getIdentifier(name, "drawable", pkg)
            if (id != 0) return id
        }
        return applicationInfo.icon.takeIf { it != 0 }
            ?: android.R.drawable.ic_dialog_info
    }

    private fun buildContentIntent(
        payload: Map<String, Any?>,
        title: String,
        body: String,
        launchUrl: String?,
        requestCode: Int,
    ): PendingIntent {
        val clickToken = AirsignalClickTokens.issue(this)
        val intent =
            newTrampolineIntent(requestCode).apply {
                action = ACTION_NOTIFICATION_OPEN
                putExtra(AirsignalFlutterPlugin.EXTRA_CLICK_TOKEN, clickToken)
                putExtra("title", title)
                putExtra("body", body)
                if (!launchUrl.isNullOrBlank()) {
                    putExtra("launchUrl", launchUrl)
                }
                putExtrasFromPayload(this, payload)
            }

        return PendingIntent.getActivity(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** Base intent for the invisible click trampoline; one instance at a time. */
    private fun newTrampolineIntent(notificationId: Int): Intent {
        return Intent(this, AirsignalNotificationOpenActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP,
            )
            putExtra(AirsignalFlutterPlugin.EXTRA_AIRSIGNAL_CLICK, true)
            putExtra(AirsignalFlutterPlugin.EXTRA_NOTIFICATION_ID, notificationId)
        }
    }

    private fun addActionButtons(
        builder: NotificationCompat.Builder,
        payload: Map<String, Any?>,
        baseId: Int,
    ) {
        val raw = payload["androidButtons"]?.toString() ?: return
        try {
            val arr = JSONArray(raw)
            for (i in 0 until minOf(arr.length(), 3)) {
                val obj = arr.getJSONObject(i)
                val id = obj.optString("id", "")
                val label = obj.optString("label", "")
                if (id.isBlank() || label.isBlank()) continue

                val clickToken = AirsignalClickTokens.issue(this)
                val actionIntent =
                    newTrampolineIntent(baseId).apply {
                        // Distinct action keeps each button's extras from replacing the others.
                        action = "$ACTION_NOTIFICATION_OPEN.$i"
                        putExtra(AirsignalFlutterPlugin.EXTRA_CLICK_TOKEN, clickToken)
                        putExtra("actionId", id)
                        putExtrasFromPayload(this, payload)
                    }

                val pending =
                    PendingIntent.getActivity(
                        this,
                        baseId + i + 1,
                        actionIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                builder.addAction(0, label, pending)
            }
        } catch (_: Exception) {
            // Ignore malformed button JSON.
        }
    }

    private fun putExtrasFromPayload(intent: Intent, payload: Map<String, Any?>) {
        for ((key, value) in payload) {
            if (value == null || key == "data") continue
            when (value) {
                is String -> intent.putExtra(key, value)
                is Boolean -> intent.putExtra(key, value)
                is Int -> intent.putExtra(key, value)
                is Long -> intent.putExtra(key, value)
                else -> intent.putExtra(key, value.toString())
            }
        }
    }

    private fun downloadBitmap(url: String): Bitmap? {
        return try {
            val uri = URL(url.trim())
            val scheme = uri.protocol?.lowercase()
            if (scheme != "https") {
                return null
            }
            val connection = (uri.openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 8_000
                instanceFollowRedirects = true
                requestMethod = "GET"
            }
            try {
                val code = connection.responseCode
                if (code !in 200..299) {
                    return null
                }
                val length = connection.contentLength
                if (length > MAX_IMAGE_BYTES) {
                    return null
                }
                connection.inputStream.use { input ->
                    val bounded = BoundedInputStream(input, MAX_IMAGE_BYTES.toLong())
                    val options =
                        BitmapFactory.Options().apply {
                            inJustDecodeBounds = true
                        }
                    val bytes = bounded.readBytes()
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                    options.inSampleSize =
                        calculateInSampleSize(options, MAX_IMAGE_EDGE, MAX_IMAGE_EDGE)
                    options.inJustDecodeBounds = false
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                }
            } finally {
                connection.disconnect()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun calculateInSampleSize(
        options: BitmapFactory.Options,
        reqWidth: Int,
        reqHeight: Int,
    ): Int {
        val (height, width) = options.outHeight to options.outWidth
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            var halfHeight = height / 2
            var halfWidth = width / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return
        }
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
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
        channel.setSound(
            android.provider.Settings.System.DEFAULT_NOTIFICATION_URI,
            android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        manager.createNotificationChannel(channel)
    }

    /** Caps bytes read from a remote image to avoid OOM / stalls. */
    private class BoundedInputStream(
        private val input: java.io.InputStream,
        private val maxBytes: Long,
    ) : java.io.InputStream() {
        private var readCount = 0L

        override fun read(): Int {
            if (readCount >= maxBytes) {
                throw java.io.IOException("image exceeds max size")
            }
            val value = input.read()
            if (value >= 0) {
                readCount++
            }
            return value
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (readCount >= maxBytes) {
                throw java.io.IOException("image exceeds max size")
            }
            val allowed = minOf(len.toLong(), maxBytes - readCount).toInt()
            val n = input.read(b, off, allowed)
            if (n > 0) {
                readCount += n
            }
            return n
        }

        override fun close() {
            input.close()
        }
    }

    companion object {
        private const val CHANNEL_ID = "airsignal_push"
        private const val ACTION_NOTIFICATION_OPEN =
            "com.detekfit.airsignal_flutter.NOTIFICATION_OPEN"
        private const val MAX_IMAGE_BYTES = 1_500_000
        private const val MAX_IMAGE_EDGE = 1024
    }
}

package com.detekfit.airsignal_flutter

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import org.json.JSONArray
import java.net.URL
import java.util.concurrent.Executors

/**
 * Receives FCM messages and bridges them to Flutter / [AirsignalSdk].
 * Supports imageUrl, launchUrl, and androidButtons from Airsignal send payloads.
 */
class AirsignalFirebaseMessagingService : FirebaseMessagingService() {
    private val io = Executors.newSingleThreadExecutor()

    override fun onCreate() {
        super.onCreate()
        AirsignalFirebase.ensureFromCache(applicationContext)
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        AirsignalSdk.getInstance(applicationContext).onNewToken(token)
        AirsignalFlutterPlugin.instance?.emitToken(token)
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

        payload["data"] = HashMap<String, Any?>(message.data)

        // Engagement: confirmed receive/display (foreground or tray).
        val notifyId = AirsignalSdk.extractAirsignalNotificationId(payload)
        if (!notifyId.isNullOrBlank()) {
            AirsignalSdk.getInstance(applicationContext)
                .trackEngagement(notifyId, "received")
        }

        val plugin = AirsignalFlutterPlugin.instance
        if (plugin != null) {
            plugin.emitForeground(payload)
        } else {
            showLocalNotification(payload)
        }
    }

    private fun showLocalNotification(payload: Map<String, Any?>) {
        ensureChannel()
        val title = payload["title"]?.toString() ?: "Airsignal"
        val body = payload["body"]?.toString() ?: ""
        val imageUrl = payload["imageUrl"]?.toString()
        val launchUrl = payload["launchUrl"]?.toString()
        val notificationId =
            (payload["notificationId"]?.hashCode() ?: System.currentTimeMillis()).toInt()

        val contentIntent = buildContentIntent(payload, launchUrl, notificationId)
        val builder =
            NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(applicationInfo.icon)
                .setContentTitle(title)
                .setContentText(body)
                .setAutoCancel(true)
                .setContentIntent(contentIntent)
                .setPriority(NotificationCompat.PRIORITY_HIGH)

        addActionButtons(builder, payload, notificationId)

        if (!imageUrl.isNullOrBlank()) {
            io.execute {
                val bitmap = downloadBitmap(imageUrl)
                if (bitmap != null) {
                    builder.setLargeIcon(bitmap)
                    builder.setStyle(
                        NotificationCompat.BigPictureStyle()
                            .bigPicture(bitmap)
                            .bigLargeIcon(null as Bitmap?),
                    )
                }
                try {
                    NotificationManagerCompat.from(this).notify(notificationId, builder.build())
                } catch (_: SecurityException) {
                }
            }
        } else {
            try {
                NotificationManagerCompat.from(this).notify(notificationId, builder.build())
            } catch (_: SecurityException) {
            }
        }
    }

    private fun buildContentIntent(
        payload: Map<String, Any?>,
        launchUrl: String?,
        requestCode: Int,
    ): PendingIntent? {
        val intent =
            if (!launchUrl.isNullOrBlank() &&
                (launchUrl.startsWith("http://") || launchUrl.startsWith("https://"))
            ) {
                Intent(Intent.ACTION_VIEW, Uri.parse(launchUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra(AirsignalFlutterPlugin.EXTRA_AIRSIGNAL_CLICK, true)
                    putExtrasFromPayload(this, payload)
                }
            } else {
                packageManager.getLaunchIntentForPackage(packageName)?.apply {
                    action = Intent.ACTION_MAIN
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    addFlags(
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_NEW_TASK,
                    )
                    putExtra(AirsignalFlutterPlugin.EXTRA_AIRSIGNAL_CLICK, true)
                    if (!launchUrl.isNullOrBlank()) {
                        putExtra("launchUrl", launchUrl)
                    }
                    putExtrasFromPayload(this, payload)
                }
            } ?: return null

        return PendingIntent.getActivity(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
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

                val actionIntent =
                    packageManager.getLaunchIntentForPackage(packageName)?.apply {
                        action = Intent.ACTION_MAIN
                        addCategory(Intent.CATEGORY_LAUNCHER)
                        addFlags(
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                Intent.FLAG_ACTIVITY_NEW_TASK,
                        )
                        putExtra(AirsignalFlutterPlugin.EXTRA_AIRSIGNAL_CLICK, true)
                        putExtra("actionId", id)
                        putExtrasFromPayload(this, payload)
                    } ?: continue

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
            URL(url).openStream().use { BitmapFactory.decodeStream(it) }
        } catch (_: Exception) {
            null
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return
        }
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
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

    companion object {
        private const val CHANNEL_ID = "airsignal_default"
    }
}

package com.detekfit.airsignal_flutter

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationManagerCompat

/**
 * Handles notification body/action taps from local notifications.
 *
 * Single delivery path:
 * 1) Cancel the tray notification (content + action taps)
 * 2) Bring the host launcher forward with click extras + one-time token
 * 3) [AirsignalFlutterPlugin.handleLaunchIntent] consumes the token and emits once
 *
 * Never calls [AirsignalFlutterPlugin.emitClick] directly — that caused warm-tap
 * double delivery via onNewIntent.
 */
class AirsignalNotificationOpenReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) {
            return
        }
        val extras = intent.extras ?: return
        val payload = HashMap<String, Any?>()
        for (key in extras.keySet()) {
            payload[key] = AirsignalFlutterPlugin.sanitizeForChannel(extras.get(key))
        }
        payload["data"] = AirsignalFlutterPlugin.extractHostAdditionalData(payload)

        val notificationId =
            extras.getInt(AirsignalFlutterPlugin.EXTRA_NOTIFICATION_ID, Int.MIN_VALUE)
        if (notificationId != Int.MIN_VALUE) {
            try {
                NotificationManagerCompat.from(context).cancel(notificationId)
            } catch (_: Exception) {
                // Best-effort dismiss.
            }
        }

        bringAppToForeground(context, payload, extras)
    }

    private fun bringAppToForeground(
        context: Context,
        payload: Map<String, Any?>,
        sourceExtras: android.os.Bundle,
    ) {
        val clickToken =
            sourceExtras.getString(AirsignalFlutterPlugin.EXTRA_CLICK_TOKEN)
                ?: return

        val launch =
            context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP,
                )
                putExtra(AirsignalFlutterPlugin.EXTRA_AIRSIGNAL_CLICK, true)
                putExtra(AirsignalFlutterPlugin.EXTRA_CLICK_TOKEN, clickToken)
                for ((k, v) in payload) {
                    if (v == null ||
                        k == "data" ||
                        k == AirsignalFlutterPlugin.EXTRA_CLICK_TOKEN ||
                        k == AirsignalFlutterPlugin.EXTRA_AIRSIGNAL_CLICK ||
                        k == AirsignalFlutterPlugin.EXTRA_NOTIFICATION_ID
                    ) {
                        continue
                    }
                    when (v) {
                        is String -> putExtra(k, v)
                        is Boolean -> putExtra(k, v)
                        is Int -> putExtra(k, v)
                        is Long -> putExtra(k, v)
                        else -> putExtra(k, v.toString())
                    }
                }
            } ?: return
        try {
            context.startActivity(launch)
        } catch (e: Exception) {
            AirsignalSdk.getInstance(context).log(
                "warn",
                "bringAppToForeground failed: ${AirsignalLogSanitizer.describeFailure(e)}",
            )
        }
    }

    companion object {
        /** Opens https launchUrl/url with application context + NEW_TASK. */
        internal fun openLaunchUrl(context: Context, payload: Map<String, Any?>) {
            val sdk = AirsignalSdk.getInstance(context)
            if (!sdk.openLaunchUrlAutomatically) {
                return
            }
            val actionId =
                payload["actionId"]?.toString()?.takeIf { it.isNotBlank() }
                    ?: (payload["data"] as? Map<*, *>)?.get("actionId")?.toString()
            if (!actionId.isNullOrBlank()) {
                return
            }
            val raw =
                payload["launchUrl"]?.toString()?.takeIf { it.isNotBlank() }
                    ?: payload["url"]?.toString()?.takeIf { it.isNotBlank() }
                    ?: (payload["data"] as? Map<*, *>)?.get("launchUrl")?.toString()
                    ?: (payload["data"] as? Map<*, *>)?.get("url")?.toString()
                    ?: return
            var uri = Uri.parse(raw.trim())
            if (uri.scheme.isNullOrBlank()) {
                uri = Uri.parse("https://$raw")
            }
            val scheme = uri.scheme?.lowercase()
            if (scheme != "https") {
                sdk.log("info", "skip non-https launchUrl")
                return
            }
            try {
                val view =
                    Intent(Intent.ACTION_VIEW, uri).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                context.applicationContext.startActivity(view)
                sdk.log("verbose", "opened launchUrl host=${uri.host}")
            } catch (e: Exception) {
                sdk.log(
                    "warn",
                    "open launchUrl failed: ${AirsignalLogSanitizer.describeFailure(e)}",
                )
            }
        }
    }
}

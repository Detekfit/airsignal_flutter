package com.detekfit.airsignal_flutter

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Invisible open target for Airsignal-posted notifications.
 * Content [PendingIntent] points here — never the host launcher.
 */
class AirsignalNotificationOpenActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dispatch(intent)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        dispatch(intent)
    }

    private fun dispatch(intent: Intent?) {
        try {
            handleClick(intent)
        } finally {
            finish()
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun handleClick(intent: Intent?) {
        val extras = intent?.extras ?: return
        val ctx = applicationContext
        val sdk = AirsignalSdk.getInstance(ctx)

        val token = extras.getString(AirsignalFlutterPlugin.EXTRA_CLICK_TOKEN)
        if (!AirsignalClickTokens.consume(ctx, token)) {
            sdk.log("warn", "invalid click token")
            return
        }

        val notificationId =
            extras.getInt(AirsignalFlutterPlugin.EXTRA_NOTIFICATION_ID, Int.MIN_VALUE)
        val payload = readPayload(extras)
        AirsignalClickProcessor.handle(
            ctx,
            payload,
            notificationId = notificationId.takeUnless { it == Int.MIN_VALUE },
        )
    }

    private fun readPayload(extras: Bundle): Map<String, Any?> {
        val payload = HashMap<String, Any?>()
        for (key in extras.keySet()) {
            if (key == AirsignalFlutterPlugin.EXTRA_CLICK_TOKEN ||
                key == AirsignalFlutterPlugin.EXTRA_AIRSIGNAL_CLICK ||
                key == AirsignalFlutterPlugin.EXTRA_NOTIFICATION_ID
            ) {
                continue
            }
            payload[key] = AirsignalFlutterPlugin.sanitizeForChannel(extras.get(key))
        }
        payload["data"] = AirsignalFlutterPlugin.extractHostAdditionalData(payload)
        return payload
    }
}

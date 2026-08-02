package com.detekfit.airsignal_flutter

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationManagerCompat

/** Single path for notification open: engage, then browser or app. */
internal object AirsignalClickProcessor {
    enum class OpenResult {
        OpenedBrowser,
        OpenedApp,
        None,
    }

    fun handle(
        context: Context,
        payload: Map<String, Any?>,
        notificationId: Int? = null,
    ): OpenResult {
        val ctx = context.applicationContext
        val sdk = AirsignalSdk.getInstance(ctx)

        if (notificationId != null && notificationId != Int.MIN_VALUE) {
            try {
                NotificationManagerCompat.from(ctx).cancel(notificationId)
            } catch (_: Exception) {
            }
        }

        val actionId = AirsignalClickDestination.readActionId(payload)
        trackEngagement(sdk, payload, actionId)

        return when (val destination = AirsignalClickDestination.resolve(payload, actionId)) {
            is AirsignalClickDestination.Destination.Browser ->
                openBrowser(ctx, sdk, destination.url, payload)
            AirsignalClickDestination.Destination.App ->
                openHostApp(ctx, sdk, payload)
        }
    }

    private fun trackEngagement(
        sdk: AirsignalSdk,
        payload: Map<String, Any?>,
        actionId: String?,
    ) {
        val notifyId =
            AirsignalSdk.extractAirsignalNotificationId(payload)?.takeIf { it.isNotBlank() }
                ?: return
        if (!actionId.isNullOrBlank()) {
            sdk.trackEngagement(notifyId, "buttonClicked", buttonId = actionId)
        } else {
            sdk.trackEngagement(notifyId, "clicked")
        }
    }

    private fun openBrowser(
        ctx: Context,
        sdk: AirsignalSdk,
        url: String,
        payload: Map<String, Any?>,
    ): OpenResult {
        val uri = Uri.parse(url)
        val view =
            Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        try {
            ctx.startActivity(view)
        } catch (e: Exception) {
            sdk.log(
                "warn",
                "couldn't open link: ${AirsignalLogSanitizer.describeFailure(e)}",
            )
            return openHostApp(ctx, sdk, payload)
        }
        AirsignalFlutterPlugin.deliverDetachedClick(ctx, payload)
        return OpenResult.OpenedBrowser
    }

    private fun openHostApp(
        ctx: Context,
        sdk: AirsignalSdk,
        payload: Map<String, Any?>,
    ): OpenResult {
        val launch =
            ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP,
                )
                putExtra(AirsignalFlutterPlugin.EXTRA_AIRSIGNAL_CLICK, true)
                putExtra(
                    AirsignalFlutterPlugin.EXTRA_CLICK_TOKEN,
                    AirsignalClickTokens.issue(ctx),
                )
                for ((key, value) in payload) {
                    if (value == null || key == "data") continue
                    when (value) {
                        is String -> putExtra(key, value)
                        is Boolean -> putExtra(key, value)
                        is Int -> putExtra(key, value)
                        is Long -> putExtra(key, value)
                        else -> putExtra(key, value.toString())
                    }
                }
            } ?: return OpenResult.None
        try {
            ctx.startActivity(launch)
            return OpenResult.OpenedApp
        } catch (e: Exception) {
            sdk.log(
                "warn",
                "couldn't open app: ${AirsignalLogSanitizer.describeFailure(e)}",
            )
            return OpenResult.None
        }
    }
}

package com.detekfit.airsignal_flutter

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import org.json.JSONObject
import java.util.TimeZone
import java.util.Locale

/** Collects device / app metadata for camelCase Airsignal payloads. */
internal object DeviceCollector {
    fun collect(context: Context, sdkVersion: String): JSONObject {
        val appVersion =
            try {
                val info = context.packageManager.getPackageInfo(context.packageName, 0)
                @Suppress("DEPRECATION")
                info.versionName ?: "unknown"
            } catch (_: PackageManager.NameNotFoundException) {
                "unknown"
            }

        return JSONObject()
            .put("platform", "android")
            .put("model", Build.MODEL)
            .put("os", "Android ${Build.VERSION.RELEASE}")
            .put("appVersion", appVersion)
            .put("sdkVersion", sdkVersion)
            .put("language", Locale.getDefault().toLanguageTag())
            .put("timezone", TimeZone.getDefault().id)
    }
}

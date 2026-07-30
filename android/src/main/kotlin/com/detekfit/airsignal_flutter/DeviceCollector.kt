package com.detekfit.airsignal_flutter

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import org.json.JSONObject
import java.util.Locale
import java.util.TimeZone

/** Collects device / app metadata for camelCase Airsignal payloads. */
internal object DeviceCollector {
    fun collect(context: Context, sdkVersion: String): JSONObject {
        val appVer =
            try {
                val info = context.packageManager.getPackageInfo(context.packageName, 0)
                @Suppress("DEPRECATION")
                info.versionName ?: "unknown"
            } catch (_: PackageManager.NameNotFoundException) {
                "unknown"
            }

        return buildDeviceJson(
            platform = "android",
            model = Build.MODEL,
            os = "Android ${Build.VERSION.RELEASE}",
            appVer = appVer,
            sdkVer = sdkVersion,
            language = Locale.getDefault().toLanguageTag(),
            timezone = TimeZone.getDefault().id,
        )
    }

    /**
     * Builds the nested `device` object.
     * Prefers short wire names (`appVer` / `sdkVer`); dual-writes legacy
     * `appVersion` / `sdkVersion` during the backend transition.
     */
    fun buildDeviceJson(
        platform: String,
        model: String,
        os: String,
        appVer: String,
        sdkVer: String,
        language: String,
        timezone: String,
    ): JSONObject {
        return JSONObject()
            .put("platform", platform)
            .put("model", model)
            .put("os", os)
            .put("appVer", appVer)
            .put("sdkVer", sdkVer)
            .put("appVersion", appVer)
            .put("sdkVersion", sdkVer)
            .put("language", language)
            .put("timezone", timezone)
    }
}

package com.detekfit.airsignal_flutter

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.TelephonyManager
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
            country = resolveCountry(context),
        )
    }

    /**
     * Builds the nested `device` object.
     * Prefers short wire names (`appVer` / `sdkVer`); dual-writes legacy
     * `appVersion` / `sdkVersion` during the backend transition.
     * Always includes [country].
     */
    fun buildDeviceJson(
        platform: String,
        model: String,
        os: String,
        appVer: String,
        sdkVer: String,
        language: String,
        timezone: String,
        country: String,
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
            .put("country", country)
    }

    /** Locale country, then network ISO; always returns a non-null string (may be ""). */
    fun resolveCountry(context: Context): String {
        val localeCountry = Locale.getDefault().country.trim().uppercase(Locale.US)
        if (localeCountry.isNotEmpty()) {
            return localeCountry
        }
        return try {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            tm?.networkCountryIso?.trim()?.uppercase(Locale.US).orEmpty()
        } catch (_: Exception) {
            ""
        }
    }
}

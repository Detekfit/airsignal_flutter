package com.detekfit.airsignal_flutter

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import org.json.JSONObject
import java.util.Locale
import java.util.TimeZone

internal object DeviceCollector {
    fun collect(context: Context, sdkVersion: String): JSONObject {
        val appVer =
            try {
                val info =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        context.packageManager.getPackageInfo(
                            context.packageName,
                            PackageManager.PackageInfoFlags.of(0),
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        context.packageManager.getPackageInfo(context.packageName, 0)
                    }
                info.versionName ?: "unknown"
            } catch (_: PackageManager.NameNotFoundException) {
                "unknown"
            }

        return buildDeviceJson(
            platform = "android",
            model = readDeviceName(context).name,
            os = "Android ${Build.VERSION.RELEASE}",
            appVer = appVer,
            sdkVer = sdkVersion,
            language = Locale.getDefault().toLanguageTag(),
            timezone = TimeZone.getDefault().id,
        )
    }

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

    internal fun readDeviceName(context: Context): ResolvedDeviceName {
        return resolveDeviceName(
            globalName = readGlobalDeviceName(context),
            marketName = readOemMarketName(),
            modelFallback = Build.MODEL,
        )
    }

    internal data class ResolvedDeviceName(
        val name: String,
        val source: String,
    )

    internal fun resolveDeviceName(
        globalName: String?,
        marketName: String?,
        modelFallback: String?,
    ): ResolvedDeviceName {
        val model = modelFallback?.trim().orEmpty()
        val global = globalName?.trim().orEmpty()
        val market = marketName?.trim().orEmpty()

        if (global.isNotEmpty() && !global.equals(model, ignoreCase = true)) {
            return ResolvedDeviceName(global, "settings")
        }
        if (market.isNotEmpty() && !market.equals(model, ignoreCase = true)) {
            return ResolvedDeviceName(market, "market")
        }
        if (global.isNotEmpty()) {
            return ResolvedDeviceName(global, "settings")
        }
        return ResolvedDeviceName(model.ifEmpty { "unknown" }, "model")
    }

    private fun readGlobalDeviceName(context: Context): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) {
            return null
        }
        return try {
            Settings.Global.getString(
                context.contentResolver,
                Settings.Global.DEVICE_NAME,
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun readOemMarketName(): String? {
        for (key in OEM_MARKET_NAME_KEYS) {
            val value = systemProperty(key)
            if (!value.isNullOrBlank()) {
                return value
            }
        }
        return null
    }

    private fun systemProperty(key: String): String? {
        return try {
            val clazz = Class.forName("android.os.SystemProperties")
            val get = clazz.getMethod("get", String::class.java, String::class.java)
            (get.invoke(null, key, "") as? String)?.trim()?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    private val OEM_MARKET_NAME_KEYS =
        listOf(
            "ro.product.marketname",
            "ro.vendor.oplus.market.name",
            "ro.product.odm.marketname",
            "ro.config.marketing_name",
            "ro.product.vendor.marketname",
        )
}

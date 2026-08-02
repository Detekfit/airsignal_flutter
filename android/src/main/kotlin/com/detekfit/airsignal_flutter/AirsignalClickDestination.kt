package com.detekfit.airsignal_flutter

internal object AirsignalClickDestination {
    sealed interface Destination {
        data class Browser(val url: String) : Destination

        object App : Destination
    }

    fun resolve(payload: Map<String, Any?>, actionId: String?): Destination {
        if (!actionId.isNullOrBlank()) {
            return Destination.App
        }
        val url = normalizeHttpsUrl(readLaunchUrl(payload)) ?: return Destination.App
        return Destination.Browser(url)
    }

    fun readActionId(payload: Map<String, Any?>): String? {
        return readString(payload, "actionId")
    }

    fun readLaunchUrl(payload: Map<String, Any?>): String? {
        return readString(payload, "launchUrl") ?: readString(payload, "url")
    }

    internal fun normalizeHttpsUrl(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) {
            return null
        }
        val candidate =
            if (trimmed.contains("://")) trimmed else "https://$trimmed"
        if (!candidate.startsWith("https://", ignoreCase = true)) {
            return null
        }
        if (candidate.length <= "https://".length) {
            return null
        }
        return candidate
    }

    private fun readString(payload: Map<String, Any?>, key: String): String? {
        payload[key]?.toString()?.takeIf { it.isNotBlank() }?.let { return it }
        val nested = payload["data"] as? Map<*, *> ?: return null
        return nested[key]?.toString()?.takeIf { it.isNotBlank() }
    }
}

package com.detekfit.airsignal_flutter

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.json.JSONArray
import org.json.JSONObject

internal class AirsignalIdentityParserTest {
    @Test
    fun putTokenFields_prefersPushTokenAndAlsoSendsToken() {
        val body = JSONObject()
        AirsignalIdentityParser.putTokenFields(body, "abc")
        assertEquals("abc", body.getString("pushToken"))
        assertEquals("abc", body.getString("token"))
    }

    @Test
    fun readToken_prefersTokenThenPushTokenThenFcmToken() {
        assertEquals(
            "t1",
            AirsignalIdentityParser.readToken(JSONObject().put("token", "t1").put("pushToken", "t2")),
        )
        assertEquals(
            "t2",
            AirsignalIdentityParser.readToken(JSONObject().put("pushToken", "t2").put("fcmToken", "t3")),
        )
        assertEquals("t3", AirsignalIdentityParser.readToken(JSONObject().put("fcmToken", "t3")))
        assertNull(AirsignalIdentityParser.readToken(JSONObject()))
    }

    @Test
    fun parseUpsertResponse_readsChannelsAndSubscriptions() {
        val response =
            JSONObject()
                .put(
                    "subscriber",
                    JSONObject()
                        .put("id", "sub-1")
                        .put(
                            "channels",
                            JSONObject()
                                .put(
                                    "push",
                                    JSONObject()
                                        .put("subscriptionId", "push-1")
                                        .put("token", "tok-a"),
                                )
                                .put(
                                    "email",
                                    JSONObject().put("id", "email-1"),
                                ),
                        ),
                )
                .put(
                    "subscriptions",
                    JSONArray()
                        .put(
                            JSONObject()
                                .put("channel", "push")
                                .put("subscriptionId", "push-2")
                                .put("pushToken", "tok-b"),
                        )
                        .put(
                            JSONObject()
                                .put("channel", "email")
                                .put("subscriptionId", "email-2"),
                        ),
                )
                .put(
                    "device",
                    JSONObject().put("subscriptionId", "push-legacy"),
                )

        val parsed = AirsignalIdentityParser.parseUpsertResponse(response)
        assertEquals("sub-1", parsed.subscriberId)
        // Prefer channels/subscriptions over legacy device.
        assertEquals("push-2", parsed.pushSubscriptionId)
        assertEquals("email-2", parsed.emailSubscriptionId)
        assertEquals("tok-b", parsed.pushToken)
    }

    @Test
    fun parseUpsertResponse_compatDevicesArray() {
        val response =
            JSONObject()
                .put("subscriberId", "sub-9")
                .put(
                    "devices",
                    JSONArray().put(
                        JSONObject()
                            .put("id", "dev-1")
                            .put("fcmToken", "legacy-tok"),
                    ),
                )

        val parsed = AirsignalIdentityParser.parseUpsertResponse(response)
        assertEquals("sub-9", parsed.subscriberId)
        assertEquals("dev-1", parsed.pushSubscriptionId)
        assertEquals("legacy-tok", parsed.pushToken)
    }

    @Test
    fun parseUpsertResponse_flatPushAttach() {
        val response =
            JSONObject()
                .put("channel", "push")
                .put("subscriptionId", "push-flat")
                .put("subscriberId", "sub-flat")
                .put("token", "tok-flat")

        val parsed = AirsignalIdentityParser.parseUpsertResponse(response)
        assertEquals("sub-flat", parsed.subscriberId)
        assertEquals("push-flat", parsed.pushSubscriptionId)
        assertEquals("tok-flat", parsed.pushToken)
        assertNull(parsed.emailSubscriptionId)
    }
}

internal class AirsignalClickDestinationTest {
    private fun payload(vararg pairs: Pair<String, Any?>): Map<String, Any?> = mapOf(*pairs)

    @Test
    fun resolve_opensBrowserForHttpsLaunchUrl() {
        val destination =
            AirsignalClickDestination.resolve(
                payload("launchUrl" to "https://example.com/a"),
                actionId = null,
            )

        assertEquals(
            AirsignalClickDestination.Destination.Browser("https://example.com/a"),
            destination,
        )
    }

    @Test
    fun resolve_promotesBareHostToHttps() {
        val destination =
            AirsignalClickDestination.resolve(payload("url" to " example.com "), actionId = null)

        assertEquals(
            AirsignalClickDestination.Destination.Browser("https://example.com"),
            destination,
        )
    }

    @Test
    fun resolve_readsLaunchUrlFromNestedData() {
        val destination =
            AirsignalClickDestination.resolve(
                payload("data" to mapOf("launchUrl" to "https://nested.example")),
                actionId = null,
            )

        assertEquals(
            AirsignalClickDestination.Destination.Browser("https://nested.example"),
            destination,
        )
    }

    @Test
    fun resolve_opensAppForNonHttpsOrMissingUrl() {
        assertEquals(
            AirsignalClickDestination.Destination.App,
            AirsignalClickDestination.resolve(
                payload("launchUrl" to "http://example.com"),
                actionId = null,
            ),
        )
        assertEquals(
            AirsignalClickDestination.Destination.App,
            AirsignalClickDestination.resolve(
                payload("launchUrl" to "myapp://deep/link"),
                actionId = null,
            ),
        )
        assertEquals(
            AirsignalClickDestination.Destination.App,
            AirsignalClickDestination.resolve(payload("title" to "hi"), actionId = null),
        )
    }

    @Test
    fun resolve_actionButtonAlwaysOpensApp() {
        assertEquals(
            AirsignalClickDestination.Destination.App,
            AirsignalClickDestination.resolve(
                payload("launchUrl" to "https://example.com"),
                actionId = "reply",
            ),
        )
    }
}

internal class AirsignalPendingClickStoreTest {
    @Test
    fun encodeDecode_roundTripsNestedPayload() {
        val payload =
            mapOf<String, Any?>(
                "title" to "Hello",
                "airsignalNotificationId" to "n-1",
                "data" to mapOf("orderId" to "42"),
                "tags" to listOf("a", "b"),
            )

        val decoded = AirsignalPendingClickStore.decode(
            AirsignalPendingClickStore.encode(payload),
        )

        assertEquals("Hello", decoded?.get("title"))
        assertEquals("n-1", decoded?.get("airsignalNotificationId"))
        assertEquals(mapOf("orderId" to "42"), decoded?.get("data"))
        assertEquals(listOf("a", "b"), decoded?.get("tags"))
    }

    @Test
    fun isFresh_rejectsExpiredMissingAndFutureStamps() {
        val now = 1_000_000_000L
        assertTrue(AirsignalPendingClickStore.isFresh(now, now - 1_000L))
        assertFalse(
            AirsignalPendingClickStore.isFresh(
                now,
                now - AirsignalPendingClickStore.TTL_MS - 1L,
            ),
        )
        assertFalse(AirsignalPendingClickStore.isFresh(now, 0L))
        assertFalse(AirsignalPendingClickStore.isFresh(now, now + 5_000L))
    }
}

internal class DeviceCollectorTest {
    @Test
    fun buildDeviceJson_prefersShortNamesAndDualWritesLegacy() {
        val json =
            DeviceCollector.buildDeviceJson(
                platform = "android",
                model = "Pixel",
                os = "Android 15",
                appVer = "1.2.3",
                sdkVer = "0.4.1",
                language = "en-US",
                timezone = "Asia/Dhaka",
            )

        assertEquals("1.2.3", json.getString("appVer"))
        assertEquals("0.4.1", json.getString("sdkVer"))
        assertEquals("1.2.3", json.getString("appVersion"))
        assertEquals("0.4.1", json.getString("sdkVersion"))
        assertEquals("android", json.getString("platform"))
    }

    @Test
    fun resolveDeviceName_prefersSettingsWhenDifferentFromModel() {
        val resolved =
            DeviceCollector.resolveDeviceName(
                globalName = "John's phone",
                marketName = "Xiaomi 11T Pro",
                modelFallback = "M2101K6P",
            )
        assertEquals("John's phone", resolved.name)
        assertEquals("settings", resolved.source)
    }

    @Test
    fun resolveDeviceName_usesMarketNameWhenSettingsEqualsModel() {
        val resolved =
            DeviceCollector.resolveDeviceName(
                globalName = "M2101K6P",
                marketName = "Xiaomi 11T Pro",
                modelFallback = "M2101K6P",
            )
        assertEquals("Xiaomi 11T Pro", resolved.name)
        assertEquals("market", resolved.source)
    }

    @Test
    fun resolveDeviceName_fallsBackToModelWhenNamesMissing() {
        assertEquals(
            "M2101K6P",
            DeviceCollector.resolveDeviceName(
                globalName = null,
                marketName = null,
                modelFallback = "M2101K6P",
            ).name,
        )
        assertEquals(
            "unknown",
            DeviceCollector.resolveDeviceName(
                globalName = "  ",
                marketName = null,
                modelFallback = null,
            ).name,
        )
    }
}

package com.detekfit.airsignal_flutter

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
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
                country = "BD",
            )

        assertEquals("1.2.3", json.getString("appVer"))
        assertEquals("0.4.1", json.getString("sdkVer"))
        assertEquals("1.2.3", json.getString("appVersion"))
        assertEquals("0.4.1", json.getString("sdkVersion"))
        assertEquals("BD", json.getString("country"))
        assertEquals("android", json.getString("platform"))
    }

    @Test
    fun buildDeviceJson_alwaysIncludesCountry() {
        val withCountry =
            DeviceCollector.buildDeviceJson(
                platform = "android",
                model = "Pixel",
                os = "Android 15",
                appVer = "1.0.0",
                sdkVer = "0.4.1",
                language = "en",
                timezone = "UTC",
                country = "BD",
            )
        assertEquals("BD", withCountry.getString("country"))

        val blankCountry =
            DeviceCollector.buildDeviceJson(
                platform = "android",
                model = "Pixel",
                os = "Android 15",
                appVer = "1.0.0",
                sdkVer = "0.4.1",
                language = "en",
                timezone = "UTC",
                country = "",
            )
        assertEquals(true, blankCountry.has("country"))
        assertEquals("", blankCountry.getString("country"))
    }
}

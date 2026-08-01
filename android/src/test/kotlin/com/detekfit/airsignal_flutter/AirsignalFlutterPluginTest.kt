package com.detekfit.airsignal_flutter

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class AirsignalFlutterPluginTest {
    @Test
    fun sanitizeForChannel_keepsPrimitives() {
        assertEquals("hello", AirsignalFlutterPlugin.sanitizeForChannel("hello"))
        assertEquals(3, AirsignalFlutterPlugin.sanitizeForChannel(3))
        assertEquals(true, AirsignalFlutterPlugin.sanitizeForChannel(true))
    }

    @Test
    fun isPlatformOrReservedDataKey_stripsFcmAndReserved() {
        assertTrue(AirsignalFlutterPlugin.isPlatformOrReservedDataKey("google.message_id"))
        assertTrue(AirsignalFlutterPlugin.isPlatformOrReservedDataKey("airsignalNotificationId"))
        assertTrue(AirsignalFlutterPlugin.isPlatformOrReservedDataKey("notifyNotificationId"))
        assertTrue(AirsignalFlutterPlugin.isPlatformOrReservedDataKey("title"))
        assertFalse(AirsignalFlutterPlugin.isPlatformOrReservedDataKey("plan"))
    }

    @Test
    fun extractHostAdditionalData_keepsCustomOnly() {
        val source =
            mapOf<String, Any?>(
                "title" to "Hello",
                "airsignalNotificationId" to "n1",
                "notifyNotificationId" to "legacy",
                "plan" to "pro",
                "google.message_id" to "m1",
            )
        val data = AirsignalFlutterPlugin.extractHostAdditionalData(source)
        assertEquals(mapOf("plan" to "pro"), data)
    }
}

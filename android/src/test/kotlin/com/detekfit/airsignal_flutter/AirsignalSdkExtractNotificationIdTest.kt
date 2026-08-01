package com.detekfit.airsignal_flutter

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

internal class AirsignalSdkExtractNotificationIdTest {
    @Test
    fun prefersAirsignalNotificationId() {
        val id =
            AirsignalSdk.extractAirsignalNotificationId(
                mapOf(
                    "airsignalNotificationId" to "as-1",
                    "notifyNotificationId" to "legacy",
                    "notificationId" to "fcm",
                ),
            )
        assertEquals("as-1", id)
    }

    @Test
    fun dualReadsLegacyNotifyNotificationId() {
        assertEquals(
            "legacy",
            AirsignalSdk.extractAirsignalNotificationId(
                mapOf("notifyNotificationId" to "legacy"),
            ),
        )
    }

    @Test
    fun readsNestedDataMap() {
        assertEquals(
            "nested",
            AirsignalSdk.extractAirsignalNotificationId(
                mapOf("data" to mapOf("airsignalNotificationId" to "nested")),
            ),
        )
    }

    @Test
    fun returnsNullWhenMissing() {
        assertNull(AirsignalSdk.extractAirsignalNotificationId(mapOf("title" to "Hi")))
    }
}

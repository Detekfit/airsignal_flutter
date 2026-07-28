package com.detekfit.airsignal_flutter

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

internal class AirsignalSessionPayloadTest {
    @Test
    fun build_start_includesSubscriptionId() {
        val json = AirsignalSessionPayload.build(type = "start", subscriptionId = "sub-push-1")
        assertEquals("start", json.getString("type"))
        assertEquals("sub-push-1", json.getString("subscriptionId"))
        assertFalse(json.has("durationSeconds"))
        assertFalse(json.has("usageSeconds"))
    }

    @Test
    fun build_end_clampsAndDualWritesDuration() {
        val json =
            AirsignalSessionPayload.build(
                type = "end",
                subscriptionId = "sub-push-1",
                durationSeconds = 183,
            )
        assertEquals("end", json.getString("type"))
        assertEquals(183, json.getLong("durationSeconds"))
        assertEquals(183, json.getLong("usageSeconds"))

        val clamped =
            AirsignalSessionPayload.build(
                type = "end",
                subscriptionId = "sub-push-1",
                durationSeconds = 999_999,
            )
        assertEquals(86_400L, clamped.getLong("durationSeconds"))
        assertEquals(86_400L, clamped.getLong("usageSeconds"))
    }

    @Test
    fun durationSeconds_fromWallClock() {
        assertEquals(0L, AirsignalSessionPayload.durationSeconds(0L, 5_000L))
        assertEquals(183L, AirsignalSessionPayload.durationSeconds(1_000L, 1_000L + 183_000L))
        assertEquals(
            86_400L,
            AirsignalSessionPayload.durationSeconds(1L, 1L + 200_000_000L),
        )
    }
}

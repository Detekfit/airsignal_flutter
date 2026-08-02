package com.detekfit.airsignal_flutter

import java.net.UnknownHostException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class AirsignalLogSanitizerTest {
    @Test
    fun sanitize_stripsHostUrlAndPath() {
        val raw =
            "failed https://api.airsignal.dev/v1/subscribers " +
                "path /v1/config/push host=api.airsignal.dev"
        val safe = AirsignalLogSanitizer.sanitize(raw)
        assertFalse(safe.contains("api.airsignal.dev"))
        assertFalse(safe.contains("/v1/"))
        assertTrue(safe.contains("[host]"))
        assertTrue(safe.contains("[path]"))
        assertEquals(
            "failed [host] path [path] host=[host]",
            safe,
        )
    }

    @Test
    fun describeFailure_networkIsBranded() {
        assertEquals(
            "couldn't reach Airsignal",
            AirsignalLogSanitizer.describeFailure(
                UnknownHostException("Unable to resolve host \"api.airsignal.dev\""),
            ),
        )
    }

    @Test
    fun describeFailure_httpUsesCode() {
        val ex =
            AirsignalHttpException(
                statusCode = 404,
                code = "appNotFound",
                message = "ignored",
            )
        assertEquals("request failed (appNotFound)", AirsignalLogSanitizer.describeFailure(ex))
    }

    @Test
    fun describeFailure_unexpectedIsBranded() {
        assertEquals(
            "unexpected error",
            AirsignalLogSanitizer.describeFailure(RuntimeException("com.vendor.SecretDetail")),
        )
    }
}

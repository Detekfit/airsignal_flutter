package com.detekfit.airsignal_flutter

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.json.JSONObject

internal class AirsignalApiErrorParserTest {
    @Test
    fun parse_nestedCollectAuthError() {
        val body =
            """{"error":{"code":"appNotFound","message":"No Airsignal app found for the given app id."}}"""
        val parsed = AirsignalApiErrorParser.parse(body)
        assertEquals(AirsignalApiErrorParser.CODE_APP_NOT_FOUND, parsed.code)
        assertEquals("No Airsignal app found for the given app id.", parsed.message)
        assertTrue(AirsignalApiErrorParser.isCollectAuthCode(parsed.code))
    }

    @Test
    fun parse_invalidAppIdAndDisabled() {
        assertEquals(
            AirsignalApiErrorParser.CODE_INVALID_APP_ID,
            AirsignalApiErrorParser.parse(
                """{"error":{"code":"invalidAppId","message":"Missing header."}}""",
            ).code,
        )
        assertEquals(
            AirsignalApiErrorParser.CODE_APP_DISABLED,
            AirsignalApiErrorParser.parse(
                """{"error":{"code":"appDisabled","message":"Disabled."}}""",
            ).code,
        )
    }

    @Test
    fun parse_flatStringError() {
        val parsed = AirsignalApiErrorParser.parse("""{"error":"subscriberNotFound"}""")
        assertEquals("subscriberNotFound", parsed.code)
        assertNull(parsed.message)
        assertFalse(AirsignalApiErrorParser.isCollectAuthCode(parsed.code))
    }

    @Test
    fun parse_blankOrInvalid_returnsEmpty() {
        assertNull(AirsignalApiErrorParser.parse("").code)
        assertNull(AirsignalApiErrorParser.parse("not-json").code)
        assertNull(AirsignalApiErrorParser.parseJson(JSONObject()).code)
    }

    @Test
    fun httpException_fromResponse_usesCodeWithoutRawBody() {
        val ex =
            AirsignalHttpException.fromResponse(
                404,
                """{"error":{"code":"appNotFound","message":"No app."}}""",
            )
        assertEquals(404, ex.statusCode)
        assertEquals("appNotFound", ex.code)
        assertEquals(
            AirsignalApiErrorParser.defaultMessage("appNotFound"),
            ex.message,
        )
        assertTrue(ex.isCollectAuthFailure)
        assertFalse(ex.message!!.contains("{"))
        assertFalse(ex.message!!.contains("api.airsignal"))
    }

    @Test
    fun isPushTokenInUse_matchesCodeOr409() {
        assertTrue(AirsignalApiErrorParser.isPushTokenInUse("pushTokenInUse", 409))
        assertTrue(AirsignalApiErrorParser.isPushTokenInUse(null, 409))
        assertFalse(AirsignalApiErrorParser.isPushTokenInUse("appNotFound", 404))
    }
}

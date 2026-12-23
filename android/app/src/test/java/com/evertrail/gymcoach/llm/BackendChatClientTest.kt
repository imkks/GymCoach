package com.evertrail.gymcoach.llm

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackendChatClientTest {

    // --- URL validation ---------------------------------------------------

    @Test
    fun httpsUrlNormalizes() {
        val r = validateCoachBackendUrl("  https://Chat.Example.com:8443/api/  ")
        assertEquals(
            CoachBackendUrlResult.Valid("https://chat.example.com:8443/api", false), r
        )
    }

    @Test
    fun httpAllowedOnlyForLocalAndLanDev() {
        assertEquals(
            CoachBackendUrlResult.Valid("http://localhost:8000", true),
            validateCoachBackendUrl("http://localhost:8000/")
        )
        assertEquals(
            CoachBackendUrlResult.Valid("http://192.168.1.20:8000", true),
            validateCoachBackendUrl("http://192.168.1.20:8000")
        )
        assertTrue(
            validateCoachBackendUrl("http://10.0.0.5:8000")
                is CoachBackendUrlResult.Valid
        )
        assertTrue(
            validateCoachBackendUrl("http://172.16.0.9:8000")
                is CoachBackendUrlResult.Valid
        )
        // Public http, and the 172.32 boundary just outside private range.
        assertTrue(
            validateCoachBackendUrl("http://chat.example.com")
                is CoachBackendUrlResult.Invalid
        )
        assertTrue(
            validateCoachBackendUrl("http://172.32.0.9:8000")
                is CoachBackendUrlResult.Invalid
        )
        assertTrue(
            validateCoachBackendUrl("http://8.8.8.8:8000")
                is CoachBackendUrlResult.Invalid
        )
    }

    @Test
    fun invalidUrlsRejected() {
        for (bad in listOf(
            "",
            "chat.example.com",
            "ftp://chat.example.com",
            "https://user:pass@chat.example.com",
            "https://chat.example.com?key=abc",
            "https://chat.example.com#frag",
            "https://chat example.com",
            "https://chat.example.com:99999",
            "https://"
        )) {
            assertTrue(
                "expected Invalid for <$bad>",
                validateCoachBackendUrl(bad) is CoachBackendUrlResult.Invalid
            )
        }
    }

    // --- Request body -----------------------------------------------------

    @Test
    fun requestBodyNeverContainsSystemRole() {
        val body = buildChatRequestBody(
            listOf(
                ChatMessage(ChatRole.USER, "[data] score 85/100"),
                ChatMessage(ChatRole.USER, "What do I fix?")
            ),
            sessionId = null
        )
        val obj = JSONObject(body)
        assertFalse(obj.has("session_id"))
        assertEquals(false, obj.getBoolean("stream"))
        val messages = obj.getJSONArray("messages")
        assertEquals(2, messages.length())
        for (i in 0 until messages.length()) {
            assertEquals("user", messages.getJSONObject(i).getString("role"))
        }
        assertFalse(body.contains("system"))
    }

    @Test
    fun requestBodyCarriesSessionId() {
        val body = buildChatRequestBody(
            listOf(ChatMessage(ChatRole.USER, "And for beginners?")),
            sessionId = "sess_123"
        )
        assertEquals("sess_123", JSONObject(body).getString("session_id"))
    }

    // --- Response parsing / error mapping ---------------------------------

    @Test
    fun successResponseParses() {
        val r = parseChatResponse(
            200,
            """{"reply":"Brace first.","session_id":"sess_1",""" +
                """"usage":{"prompt_tokens":10,"completion_tokens":5,"total_tokens":15}}"""
        )
        assertEquals(
            BackendChatResult.Success(BackendChatReply("Brace first.", "sess_1", 15)), r
        )
    }

    @Test
    fun emptyOrGarbageSuccessIsServerError() {
        for (body in listOf("", "not json", """{"reply":"  "}""")) {
            val r = parseChatResponse(200, body)
            assertTrue(r is BackendChatResult.Failure)
            assertTrue(
                (r as BackendChatResult.Failure).error is BackendChatError.Server
            )
        }
    }

    @Test
    fun structuredErrorsMapToTypedErrors() {
        fun err(status: Int, code: String): BackendChatError {
            val r = parseChatResponse(
                status, """{"error":{"code":"$code","message":"m-$code"}}"""
            )
            return (r as BackendChatResult.Failure).error
        }
        assertEquals(BackendChatError.Auth, err(401, "unauthorized"))
        assertEquals(BackendChatError.RateLimited, err(429, "rate_limited"))
        assertEquals(BackendChatError.BudgetExceeded, err(402, "budget_exceeded"))
        assertEquals(
            BackendChatError.Server("session_not_found", "m-session_not_found", 404),
            err(404, "session_not_found")
        )
        assertEquals(
            BackendChatError.Server("provider_unavailable", "m-provider_unavailable", 503),
            err(503, "provider_unavailable")
        )
    }

    @Test
    fun unstructuredErrorsMapByStatus() {
        fun err(status: Int): BackendChatError =
            (parseChatResponse(status, "<html>oops</html>")
                as BackendChatResult.Failure).error
        assertEquals(BackendChatError.Auth, err(401))
        assertEquals(BackendChatError.RateLimited, err(429))
        assertEquals(BackendChatError.BudgetExceeded, err(402))
        val server = err(500) as BackendChatError.Server
        assertEquals(500, server.httpStatus)
    }
}

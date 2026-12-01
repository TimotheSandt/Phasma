package com.phasma.launcher.widgets

import com.phasma.launcher.testing.tokenRepositoryOf
import org.junit.Assert.assertEquals
import org.junit.Test

class TokenPlaceholdersTest {

    private val tokens = mapOf("TOKEN_F1" to "abc123", "CITY" to "Paris")

    @Test
    fun `known placeholder is replaced`() {
        assertEquals("Bearer abc123", TokenPlaceholders.resolve("Bearer {{TOKEN_F1}}", tokens::get))
    }

    @Test
    fun `unknown placeholder is kept as is`() {
        assertEquals("Bearer {{NOPE}}", TokenPlaceholders.resolve("Bearer {{NOPE}}", tokens::get))
    }

    @Test
    fun `every occurrence is replaced, mixed with unknown ones`() {
        assertEquals(
            "abc123/Paris/abc123/{{X}}",
            TokenPlaceholders.resolve("{{TOKEN_F1}}/{{CITY}}/{{TOKEN_F1}}/{{X}}", tokens::get),
        )
    }

    @Test
    fun `values are inserted literally`() {
        val lookup = { _: String -> "a\$1\\b" }
        assertEquals("x=a\$1\\b", TokenPlaceholders.resolve("x={{K}}", lookup))
    }

    @Test
    fun `text without valid placeholder is unchanged`() {
        val input = "{{ SPACED }} {SINGLE} {{with-dash}} {{}}"
        assertEquals(input, TokenPlaceholders.resolve(input) { "!" })
    }

    @Test
    fun `keysIn lists distinct keys in order`() {
        assertEquals(listOf("B", "A"), TokenPlaceholders.keysIn("{{B}} {{A}} {{B}}").toList())
    }

    @Test
    fun `TokenRepository resolveTokensFor uses tokens bound to the origin and keeps the others`() {
        val repo = tokenRepositoryOf()
        val origin = "https://api.example:443"
        repo.setToken("TOKEN_F1", "abc123")
        repo.setAllowedOrigins("TOKEN_F1", setOf(origin))
        repo.setToken("ELSEWHERE", "zzz")
        repo.setAllowedOrigins("ELSEWHERE", setOf("https://other.example:443"))
        assertEquals(
            "abc123|abc123|{{OTHER}}|{{ELSEWHERE}}",
            repo.resolveTokensFor("{{TOKEN_F1}}|{{TOKEN_F1}}|{{OTHER}}|{{ELSEWHERE}}", origin),
        )
        repo.removeToken("TOKEN_F1")
        assertEquals("{{TOKEN_F1}}", repo.resolveTokensFor("{{TOKEN_F1}}", origin))
    }

    @Test
    fun `requiredTokenKeys reads url, websocket url and headers`() {
        val config = JsonWidgetParser().parse(
            """
            {
              "id": "w", "label": "W",
              "api": {
                "url": "https://a/{{CITY}}?k={{KEY}}",
                "webSocketUrl": "wss://a/{{WS}}",
                "headers": { "Authorization": "Bearer {{KEY}}", "X-{{HNAME}}": "1" }
              },
              "fields": [ { "id": "f", "jsonPath": "$.f", "label": "F" } ]
            }
            """.trimIndent()
        )
        assertEquals(setOf("CITY", "KEY", "WS", "HNAME"), config.requiredTokenKeys())
    }

    @Test
    fun `requiredTokenKeys is empty without placeholder`() {
        val config = ApiWidgetConfig("w", "W", ApiConfig(url = "https://a"), emptyList())
        assertEquals(emptySet<String>(), config.requiredTokenKeys())
    }
}

package com.phasma.launcher.widgets

import com.phasma.launcher.testing.tokenRepositoryOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TokenOriginsTest {

    @Test
    fun `origin is scheme, host and port, with the default port made explicit`() {
        assertEquals("https://api.example:443", TokenOrigins.of("https://API.example/v1?key={{K}}"))
        assertEquals("http://api.example:80", TokenOrigins.of("http://api.example/{{K}}/x"))
        assertEquals("https://api.example:8443", TokenOrigins.of("https://api.example:8443/"))
    }

    @Test
    fun `a placeholder in the scheme, host or port, or an invalid url, has no origin`() {
        assertNull(TokenOrigins.of("https://{{K}}.example/x"))
        assertNull(TokenOrigins.of("https://api.{{K}}/x"))
        assertNull(TokenOrigins.of("https://api.example:{{PORT}}/x"))
        assertNull(TokenOrigins.of("{{SCHEME}}://api.example/x"))
        assertNull(TokenOrigins.of("ftp://api.example/x"))
        assertNull(TokenOrigins.of("pas une url"))
    }

    @Test
    fun `display hides the default port`() {
        assertEquals("api.example", TokenOrigins.display("https://api.example:443"))
        assertEquals("api.example:8443", TokenOrigins.display("https://api.example:8443"))
    }

    @Test
    fun `bound origins are stored with the token, removed with it, and never listed as tokens`() {
        val repo = tokenRepositoryOf(mapOf("K" to "v"))
        assertNull(repo.allowedOrigins("K"))
        assertFalse(repo.isAllowed("K", "https://a:443"))

        repo.setAllowedOrigins("K", setOf("https://a:443", "https://b:443"))
        assertEquals(setOf("https://a:443", "https://b:443"), repo.allowedOrigins("K"))
        assertTrue(repo.isAllowed("K", "https://b:443"))
        assertEquals(setOf("K"), repo.getAllTokenKeys())

        repo.removeToken("K")
        assertNull(repo.allowedOrigins("K"))
        assertFalse(repo.isAllowed("K", "https://a:443"))
        assertEquals(emptySet<String>(), repo.getAllTokenKeys())
    }

    @Test
    fun `an origin without its token allows nothing`() {
        val repo = tokenRepositoryOf(origins = mapOf("K" to setOf("https://a:443")))
        assertFalse(repo.isAllowed("K", "https://a:443"))
    }
}

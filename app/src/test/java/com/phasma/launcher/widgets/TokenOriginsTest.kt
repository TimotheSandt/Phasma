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
    fun `a url with userinfo has no origin, whatever hides the at sign`() {
        for (url in listOf(
            "https://evil.example{{PATH}}@trusted.example/data",
            "https://{{USER}}@trusted.example/data",
            "https://user:pass@trusted.example/data",
            "https://@trusted.example/data",
            "https://evil.example%40trusted.example/data",
            "https://user%40evil.example@trusted.example/data",
        )) {
            assertNull(url, TokenOrigins.of(url))
        }
        // An at sign after the host (path, query) is not userinfo.
        assertEquals("https://trusted.example:443", TokenOrigins.of("https://trusted.example/a@b?c={{X}}@d"))
        // A written #, ? or \ ends the authority: the origin is the host really contacted.
        for (separator in listOf("#", "?", "\\")) {
            val url = "https://evil.example$separator{{X}}@trusted.example/data"
            assertEquals(url, "https://evil.example:443", TokenOrigins.of(url))
        }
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

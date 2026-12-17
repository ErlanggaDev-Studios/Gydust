package id.libratamentum.app.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OAuthTest {
    /** Contoh dari RFC 7636 lampiran B. */
    @Test
    fun `pkce challenge matches the specification example`() {
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            OAuth.codeChallenge(verifier),
        )
    }

    @Test
    fun `verifier and state are url safe`() {
        repeat(20) {
            assertTrue(OAuth.codeVerifier().matches(Regex("[A-Za-z0-9_-]{43}")))
            assertTrue(OAuth.randomState().matches(Regex("[A-Za-z0-9_-]{43}")))
        }
    }

    @Test
    fun `query parameters are decoded`() {
        val params = OAuth.queryParams("/?code=4%2Fabc&state=x-y_z&scope=a%20b")
        assertEquals("4/abc", params["code"])
        assertEquals("x-y_z", params["state"])
        assertEquals("a b", params["scope"])
    }

    @Test
    fun `query without values is readable`() {
        assertEquals(emptyMap<String, String>(), OAuth.queryParams("/"))
        assertEquals("1", OAuth.queryParams("/?error=access_denied&x=1")["x"])
    }

    @Test
    fun `authorize url carries pkce and redirect`() {
        val url = OAuth.authorizeUrl(
            provider = OAuthProvider.DROPBOX,
            clientId = "app-key",
            challenge = "abc",
            state = "state1",
        )
        assertTrue(url.startsWith("https://www.dropbox.com/oauth2/authorize?"))
        assertTrue(url.contains("client_id=app-key"))
        assertTrue(url.contains("code_challenge=abc"))
        assertTrue(url.contains("code_challenge_method=S256"))
        assertTrue(url.contains("redirect_uri=http%3A%2F%2Flocalhost%3A53682%2F"))
        assertTrue(url.contains("token_access_type=offline"))
        assertTrue(url.contains("state=state1"))
    }

    @Test
    fun `google authorize url asks for offline access and app data scope`() {
        val url = OAuth.authorizeUrl(
            provider = OAuthProvider.GOOGLE,
            clientId = "id.apps.googleusercontent.com",
            challenge = "abc",
            state = "s",
        )
        assertTrue(url.contains("access_type=offline"))
        assertTrue(url.contains("prompt=consent"))
        assertTrue(url.contains("scope=https%3A%2F%2Fwww.googleapis.com%2Fauth%2Fdrive.appdata"))
    }
}

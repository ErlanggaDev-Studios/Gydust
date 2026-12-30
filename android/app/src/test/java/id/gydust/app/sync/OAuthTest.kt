package id.gydust.app.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.URL

class OAuthTest {
    private fun httpGet(url: String): Pair<Int, String> {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 3_000
        connection.readTimeout = 3_000
        return try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            code to body
        } finally {
            connection.disconnect()
        }
    }

    private data class LoopbackOutcome(
        val code: String?,
        val error: Throwable?,
        val events: List<String>,
        val browserResponse: Pair<Int, String>?,
        val callbacks: Int = 0,
    )

    /** Jalankan waitForCode di thread terpisah; openBrowser memicu permintaan HTTP di thread lain. */
    private fun runLoopback(
        path: String,
        expectedState: String = "state1",
        timeoutMs: Int = 5_000,
        openBrowser: ((String) -> Unit)? = null,
    ): LoopbackOutcome {
        val events = ArrayList<String>()
        var code: String? = null
        var error: Throwable? = null
        var response: Pair<Int, String>? = null
        var callbacks = 0
        val browserThreads = ArrayList<Thread>()
        val worker = Thread {
            try {
                code = OAuth.waitForCode(
                    authUrl = "https://accounts.google.com/o/oauth2/v2/auth?x=1",
                    expectedState = expectedState,
                    openBrowser = { url ->
                        events += "open:$url"
                        if (openBrowser != null) {
                            openBrowser(url)
                        } else {
                            val browser = Thread {
                                response = httpGet("http://127.0.0.1:${OAuth.PORT}$path")
                            }
                            browserThreads += browser
                            browser.start()
                        }
                    },
                    timeoutMs = timeoutMs,
                    onListening = { events += "listen" },
                    onCallback = {
                        callbacks += 1
                        events += "callback"
                    },
                )
            } catch (e: Throwable) {
                error = e
            }
        }
        worker.start()
        worker.join(10_000)
        browserThreads.forEach { it.join(5_000) }
        assertFalse("waitForCode masih berjalan", worker.isAlive)
        return LoopbackOutcome(code, error, events, response, callbacks)
    }

    @Test
    fun `loopback sudah listen sebelum peramban dibuka lalu mengembalikan kode`() {
        val outcome = runLoopback("/?code=4%2Fabc&state=state1")
        assertNull(outcome.error)
        assertEquals("4/abc", outcome.code)
        assertEquals(
            listOf("listen", "open:https://accounts.google.com/o/oauth2/v2/auth?x=1", "callback"),
            outcome.events,
        )
        assertEquals(1, outcome.callbacks)
        val response = outcome.browserResponse
        assertEquals(200, response?.first)
        assertTrue(response?.second.orEmpty().contains("Akun tersambung"))
        assertTrue(response?.second.orEmpty().contains("libratamentum://oauth/done"))
    }

    @Test
    fun `loopback menampilkan halaman galat dan error_description dari Google`() {
        val outcome = runLoopback("/?error=invalid_grant&error_description=redirect_uri%20mismatch")
        val error = outcome.error
        assertTrue(error is SyncException)
        assertEquals("Google menolak: invalid_grant (redirect_uri mismatch).", error?.message)
        assertEquals(1, outcome.callbacks)
        val response = outcome.browserResponse
        assertEquals(200, response?.first)
        assertTrue(response?.second.orEmpty().contains("invalid_grant"))
        assertTrue(response?.second.orEmpty().contains("redirect_uri mismatch"))
    }

    @Test
    fun `loopback mengabaikan permintaan tanpa kode lalu tetap menunggu`() {
        val events = ArrayList<String>()
        val browserThreads = ArrayList<Thread>()
        var code: String? = null
        var error: Throwable? = null
        val worker = Thread {
            try {
                code = OAuth.waitForCode(
                    authUrl = "https://accounts.google.com/o/oauth2/v2/auth?x=1",
                    expectedState = "state1",
                    openBrowser = {
                        events += "open"
                        val extra = Thread {
                            httpGet("http://127.0.0.1:${OAuth.PORT}/favicon.ico")
                            events += "favicon"
                            httpGet("http://127.0.0.1:${OAuth.PORT}/?code=abc&state=state1")
                        }
                        browserThreads += extra
                        extra.start()
                    },
                    timeoutMs = 5_000,
                    onListening = { events += "listen" },
                )
            } catch (e: Throwable) {
                error = e
            }
        }
        worker.start()
        worker.join(10_000)
        browserThreads.forEach { it.join(5_000) }
        assertNull(error)
        assertEquals("abc", code)
        assertEquals(listOf("listen", "open", "favicon"), events)
    }

    @Test
    fun `loopback tetap menunggu setelah koneksi spekulatif ditutup lalu menerima kode`() {
        val outcome = runLoopback("/?code=abc&state=state1", openBrowser = { url ->
            Thread {
                // Chrome bisa membuka koneksi tanpa mengirim permintaan lalu menutupnya.
                java.net.Socket("127.0.0.1", OAuth.PORT).close()
                Thread.sleep(150)
                httpGet(url.replace("https://accounts.google.com/o/oauth2/v2/auth?x=1", "http://127.0.0.1:${OAuth.PORT}/?code=abc&state=state1"))
            }.start()
        })
        assertNull(outcome.error)
        assertEquals("abc", outcome.code)
        assertEquals(1, outcome.callbacks)
    }

    @Test
    fun `loopback menunggu lama saat pengguna butuh waktu di halaman Google`() {
        val outcome = runLoopback("/?code=lambat&state=state1", timeoutMs = 5_000, openBrowser = {
            Thread {
                Thread.sleep(600)
                httpGet("http://127.0.0.1:${OAuth.PORT}/?code=lambat&state=state1")
            }.start()
        })
        assertNull(outcome.error)
        assertEquals("lambat", outcome.code)
        assertEquals(1, outcome.callbacks)
    }

    @Test
    fun `loopback melaporkan Batal dari Google dan tetap memanggil onCallback`() {
        val outcome = runLoopback("/?error=access_denied")
        assertTrue(outcome.error is SyncException)
        assertEquals("Izin akun dibatalkan.", outcome.error?.message)
        assertEquals(1, outcome.callbacks)
        assertTrue(outcome.browserResponse?.second.orEmpty().contains("Sambungan dibatalkan"))
        assertTrue(outcome.browserResponse?.second.orEmpty().contains("libratamentum://oauth/done"))
    }

    @Test
    fun `loopback gagal setelah waktu tunggu habis`() {
        val started = System.currentTimeMillis()
        val outcome = runLoopback("/", timeoutMs = 200, openBrowser = {})
        val elapsed = System.currentTimeMillis() - started
        assertTrue(outcome.error is SyncException)
        assertTrue(outcome.error?.message.orEmpty().contains("Waktu menunggu izin Google habis"))
        assertTrue("timeout terlalu lama: $elapsed ms", elapsed < 3_000)
        assertEquals(0, outcome.callbacks)
    }

    @Test
    fun `loopback melaporkan port yang sedang dipakai`() {
        val blocker = ServerSocket()
        blocker.reuseAddress = true
        blocker.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), OAuth.PORT))
        try {
            val outcome = runLoopback("/", timeoutMs = 500, openBrowser = {})
            assertTrue(outcome.error is SyncException)
            assertTrue(outcome.error?.message.orEmpty().contains("Port ${OAuth.PORT} tidak bisa dibuka"))
            assertTrue(outcome.events.isEmpty())
        } finally {
            blocker.close()
        }
    }

    @Test
    fun `loopback meng-escape HTML di halaman balasan`() {
        val outcome = runLoopback(
            "/?error=invalid_request&error_description=%3Cscript%3Ealert(%22x%22)%3C%2Fscript%3E%26%3Cb%3E'"
        )
        assertTrue(outcome.error is SyncException)
        val html = outcome.browserResponse?.second.orEmpty()
        assertFalse(html.contains("<script>alert"))
        assertFalse(html.contains("<b>"))
        assertTrue(html.contains("&lt;script&gt;alert(&quot;x&quot;)&lt;/script&gt;&amp;&lt;b&gt;&#39;"))
    }

    @Test
    fun `loopback menolak state yang tidak cocok`() {
        val outcome = runLoopback("/?code=abc&state=salah", expectedState = "benar")
        assertTrue(outcome.error is SyncException)
        assertTrue(outcome.error?.message.orEmpty().contains("tidak cocok"))
        assertTrue(outcome.browserResponse?.second.orEmpty().contains("Permintaan tidak cocok"))
        assertEquals(1, outcome.callbacks)
    }

    @Test
    fun `token baru memakai refresh token lama bila Google tidak mengirim yang baru`() {
        val existing = OAuthTokens("akses-lama", "refresh-lama", 1_000L)
        val fresh = OAuthTokens("akses-baru", "", 2_000L)
        val merged = OAuth.mergeTokens(fresh, existing)
        assertEquals("akses-baru", merged.accessToken)
        assertEquals("refresh-lama", merged.refreshToken)
        assertEquals(2_000L, merged.expiresAt)
        val withNew = OAuth.mergeTokens(OAuthTokens("a", "refresh-baru", 3_000L), existing)
        assertEquals("refresh-baru", withNew.refreshToken)
        val withoutOld = OAuth.mergeTokens(fresh, null)
        assertEquals("", withoutOld.refreshToken)
        assertEquals("akses-baru", withoutOld.accessToken)
    }

    @Test
    fun `badan galat token menampilkan error dan error_description tanpa token`() {
        val body = """{"error":"invalid_request","error_description":"client_secret is missing.","access_token":"rahasia"}"""
        val parsed = OAuth.oauthErrorBody(body)
        assertEquals("invalid_request (client_secret is missing.)", parsed)
        assertFalse(parsed.contains("rahasia"))
        assertEquals(
            "Google menolak: invalid_grant (redirect_uri mismatch).",
            OAuth.oauthErrorMessage("invalid_grant", "redirect_uri mismatch"),
        )
        assertEquals("Izin akun dibatalkan.", OAuth.oauthErrorMessage("access_denied"))
    }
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
        assertTrue(url.contains("prompt=select_account"))
        assertFalse(url.contains("prompt=consent"))
        assertFalse(url.contains("consent"))
        assertTrue(url.contains("scope=https%3A%2F%2Fwww.googleapis.com%2Fauth%2Fdrive.appdata"))
        assertTrue(url.contains("redirect_uri=http%3A%2F%2F127.0.0.1%3A53682%2F"))
        assertTrue(url.contains("code_challenge_method=S256"))
    }
}

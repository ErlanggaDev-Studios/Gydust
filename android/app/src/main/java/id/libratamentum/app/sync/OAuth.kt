package id.libratamentum.app.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

data class OAuthTokens(val accessToken: String, val refreshToken: String, val expiresAt: Long)

/**
 * OAuth 2.0 dengan PKCE dan pengalihan ke loopback.
 *
 * Aplikasi membuka peramban, lalu menunggu satu permintaan di
 * `http://127.0.0.1:53682/`. Cara ini tidak butuh pustaka tambahan dan tidak
 * membocorkan rahasia ke peramban. Port tetap supaya bisa didaftarkan sekali di
 * konsol penyedia.
 */
enum class OAuthProvider(
    val authEndpoint: String,
    val tokenEndpoint: String,
    val redirectUri: String,
    val scope: String,
    val extraAuth: Map<String, String> = emptyMap(),
) {
    GOOGLE(
        authEndpoint = "https://accounts.google.com/o/oauth2/v2/auth",
        tokenEndpoint = "https://oauth2.googleapis.com/token",
        redirectUri = "http://127.0.0.1:53682/",
        scope = "https://www.googleapis.com/auth/drive.appdata",
        extraAuth = mapOf("access_type" to "offline", "prompt" to "consent"),
    ),
    DROPBOX(
        authEndpoint = "https://www.dropbox.com/oauth2/authorize",
        tokenEndpoint = "https://api.dropboxapi.com/oauth2/token",
        redirectUri = "http://localhost:53682/",
        scope = "",
        extraAuth = mapOf("token_access_type" to "offline"),
    ),
}

object OAuth {
    const val PORT = 53682

    private val json = Json { ignoreUnknownKeys = true }

    fun randomState(): String = randomToken()

    fun codeVerifier(): String = randomToken()

    /** S256 sesuai RFC 7636. */
    fun codeChallenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    private fun randomToken(): String {
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun authorizeUrl(
        provider: OAuthProvider,
        clientId: String,
        challenge: String,
        state: String,
    ): String {
        val params = linkedMapOf(
            "client_id" to clientId,
            "response_type" to "code",
            "redirect_uri" to provider.redirectUri,
            "code_challenge" to challenge,
            "code_challenge_method" to "S256",
            "state" to state,
        )
        if (provider.scope.isNotBlank()) params["scope"] = provider.scope
        params.putAll(provider.extraAuth)
        val query = params.entries.joinToString("&") { (key, value) ->
            "${Net.encode(key)}=${Net.encode(value)}"
        }
        return "${provider.authEndpoint}?$query"
    }

    /**
     * Buka [authUrl] lewat [openBrowser], lalu tunggu balasan peramban.
     * Mengembalikan kode otorisasi. Fungsi ini memblokir thread pemanggil.
     */
    fun waitForCode(
        authUrl: String,
        expectedState: String,
        openBrowser: (String) -> Unit,
        timeoutMs: Int = 180_000,
    ): String {
        val server = ServerSocket()
        try {
            server.reuseAddress = true
            server.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), PORT), 1)
        } catch (_: IOException) {
            runCatching { server.close() }
            throw SyncException(
                "Port $PORT tidak bisa dibuka. Tutup aplikasi lain yang memakainya lalu coba lagi."
            )
        }
        try {
            openBrowser(authUrl)
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                server.soTimeout = 1_000
                val connection: Socket = try {
                    server.accept()
                } catch (_: SocketTimeoutException) {
                    continue
                }
                val code = connection.use { answerBrowser(it, expectedState) }
                if (code != null) return code
            }
            throw SyncException("Waktu sambungan habis. Coba lagi.")
        } finally {
            runCatching { server.close() }
        }
    }

    /** Balas satu permintaan peramban. Mengembalikan kode bila ada, atau `null`. */
    private fun answerBrowser(connection: Socket, expectedState: String): String? {
        connection.soTimeout = 5_000
        val reader = BufferedReader(
            InputStreamReader(connection.getInputStream(), Charsets.UTF_8)
        )
        val requestLine = try {
            reader.readLine().orEmpty()
        } catch (_: SocketTimeoutException) {
            return null
        }
        // Baca sisa header supaya peramban menerima balasan dengan benar.
        var line = reader.readLine()
        var guard = 0
        while (line != null && line.isNotEmpty() && guard < 64) {
            line = reader.readLine()
            guard += 1
        }
        val target = requestLine.split(' ').getOrNull(1).orEmpty()
        if (!target.startsWith("/")) {
            writePage(connection, "Menunggu…", "Kembali ke Libratamentum.")
            return null
        }
        val params = queryParams(target)
        val error = params["error"].orEmpty()
        val code = params["code"].orEmpty()
        if (error.isNotBlank()) {
            writePage(connection, "Sambungan dibatalkan", "Kembali ke Libratamentum untuk mencoba lagi.")
            throw SyncException(
                if (error == "access_denied") "Izin akun dibatalkan." else "Penyedia menolak: $error."
            )
        }
        if (code.isBlank()) {
            writePage(connection, "Menunggu…", "Kembali ke Libratamentum.")
            return null
        }
        if (params["state"].orEmpty() != expectedState) {
            writePage(connection, "Permintaan tidak cocok", "Coba sambungkan lagi dari Libratamentum.")
            throw SyncException("Balasan peramban tidak cocok. Coba sambungkan lagi.")
        }
        writePage(
            connection,
            "Akun tersambung",
            "Libratamentum sudah bisa memakai akun ini. Tutup tab ini dan kembali ke aplikasi.",
        )
        return code
    }

    private fun writePage(connection: Socket, title: String, body: String) {
        val html = """
            <!doctype html><html lang="id"><meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <title>$title</title>
            <body style="font-family:system-ui,sans-serif;background:#F4EFE4;color:#241F18;padding:40px">
            <h1 style="font-size:22px">$title</h1>
            <p style="font-size:15px">$body</p>
            </body></html>
        """.trimIndent()
        val bytes = html.toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 200 OK\r\n" +
            "Content-Type: text/html; charset=utf-8\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Connection: close\r\n\r\n"
        connection.getOutputStream().use { output ->
            output.write(head.toByteArray(Charsets.US_ASCII))
            output.write(bytes)
            output.flush()
        }
    }

    /** Parameter kueri dari target permintaan HTTP, misalnya `/?code=abc&state=xyz`. */
    internal fun queryParams(target: String): Map<String, String> {
        val query = target.substringAfter('?', "")
        if (query.isBlank()) return emptyMap()
        return query.split('&')
            .filter { it.isNotBlank() }
            .mapNotNull { part ->
                val key = Net.decode(part.substringBefore('='))
                val value = Net.decode(part.substringAfter('=', ""))
                if (key.isBlank()) null else key to value
            }
            .toMap()
    }

    fun exchange(
        provider: OAuthProvider,
        clientId: String,
        clientSecret: String,
        code: String,
        verifier: String,
    ): OAuthTokens {
        val fields = linkedMapOf(
            "grant_type" to "authorization_code",
            "code" to code,
            "client_id" to clientId,
            "redirect_uri" to provider.redirectUri,
            "code_verifier" to verifier,
        )
        if (clientSecret.isNotBlank()) fields["client_secret"] = clientSecret
        val response = Net.call(
            method = "POST",
            url = provider.tokenEndpoint,
            headers = mapOf("Content-Type" to "application/x-www-form-urlencoded"),
            body = Net.form(fields),
        )
        if (!response.ok) {
            throw SyncException("Sambungan akun ditolak (${response.code}). ${Net.describe(response.text)}")
        }
        return parseTokens(response.text)
    }

    fun refresh(
        provider: OAuthProvider,
        clientId: String,
        clientSecret: String,
        refreshToken: String,
    ): OAuthTokens {
        if (refreshToken.isBlank()) {
            throw SyncException("Akun belum tersambung. Tekan Sambungkan dulu.")
        }
        val fields = linkedMapOf(
            "grant_type" to "refresh_token",
            "refresh_token" to refreshToken,
            "client_id" to clientId,
        )
        if (clientSecret.isNotBlank()) fields["client_secret"] = clientSecret
        val response = Net.call(
            method = "POST",
            url = provider.tokenEndpoint,
            headers = mapOf("Content-Type" to "application/x-www-form-urlencoded"),
            body = Net.form(fields),
        )
        if (!response.ok) {
            throw SyncException(
                "Token akun tidak bisa diperbarui (${response.code}). Sambungkan ulang akun.",
                response.code,
            )
        }
        return parseTokens(response.text)
    }

    private fun parseTokens(text: String): OAuthTokens {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
            ?: throw SyncException("Balasan token tidak bisa dibaca.")
        val access = (root["access_token"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        if (access.isBlank()) throw SyncException("Penyedia tidak mengirim token akses.")
        val refresh = (root["refresh_token"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val seconds = (root["expires_in"] as? JsonPrimitive)?.longOrNull ?: 3_600L
        return OAuthTokens(
            accessToken = access,
            refreshToken = refresh,
            expiresAt = System.currentTimeMillis() + seconds.coerceIn(60L, 86_400L) * 1_000L,
        )
    }
}

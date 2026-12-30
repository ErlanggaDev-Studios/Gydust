package id.gydust.app.sync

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
        // Jangan pakai prompt=consent: Google menampilkan halaman persetujuan ulang
        // ("sudah memiliki beberapa akses") yang bisa macet. select_account hanya
        // memilih akun; bila izin sudah ada, Google langsung redirect dengan kode.
        extraAuth = mapOf("access_type" to "offline", "prompt" to "select_account"),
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

    /** Pesan galat dari field `error` dan `error_description`. Tidak pernah memuat token. */
    internal fun oauthErrorMessage(error: String, description: String = "", providerName: String = "Google"): String {
        if (error == "access_denied") return "Izin akun dibatalkan."
        val detail = description.trim()
        return if (detail.isNotEmpty()) "$providerName menolak: $error ($detail)." else "$providerName menolak: $error."
    }

    /** Ambil `error` dan `error_description` dari badan balasan endpoint token. */
    internal fun oauthErrorBody(text: String): String {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
            ?: return Net.describe(text)
        val error = (root["error"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val description = (root["error_description"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        if (error.isBlank()) return Net.describe(text)
        val joined = if (description.isNotBlank()) "$error ($description)" else error
        return joined.take(300)
    }

    /**
     * Buka [authUrl] lewat [openBrowser], lalu tunggu balasan peramban.
     * Mengembalikan kode otorisasi. Server loopback sudah listen sebelum [openBrowser]
     * dipanggil dan ditutup setelah kode didapat atau waktu habis. Wajib dipanggil
     * dari thread latar (bukan main thread).
     */
    fun waitForCode(
        authUrl: String,
        expectedState: String,
        openBrowser: (String) -> Unit,
        timeoutMs: Int = 300_000,
        providerName: String = "Google",
        onListening: () -> Unit = {},
        onCallback: () -> Unit = {},
    ): String {
        val server = ServerSocket()
        try {
            server.reuseAddress = true
            server.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), PORT), 8)
        } catch (error: IOException) {
            runCatching { server.close() }
            throw SyncException(
                "Port $PORT tidak bisa dibuka. Tutup aplikasi lain yang memakainya lalu coba lagi."
            )
        }
        try {
            onListening()
            try {
                openBrowser(authUrl)
            } catch (_: Exception) {
                throw SyncException("Peramban tidak bisa dibuka. Pasang peramban lalu coba lagi.")
            }
            val deadline = System.currentTimeMillis() + timeoutMs
            while (true) {
                if (Thread.currentThread().isInterrupted) throw InterruptedException()
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0) break
                server.soTimeout = minOf(1_000L, remaining.coerceAtLeast(1L)).toInt()
                val connection: Socket = try {
                    server.accept()
                } catch (_: SocketTimeoutException) {
                    continue
                } catch (error: IOException) {
                    throw SyncException("Sambungan loopback gagal: ${error.message ?: "galat jaringan"}.")
                }
                val code = try {
                    connection.use { answerBrowser(it, expectedState, providerName, onCallback) }
                } catch (error: SyncException) {
                    throw error
                } catch (_: IOException) {
                    // Koneksi spekulatif peramban bisa putus sebelum mengirim permintaan.
                    // Abaikan dan tetap tunggu.
                    null
                }
                if (code != null) return code
            }
            throw SyncException("Waktu menunggu izin $providerName habis. Coba lagi.")
        } finally {
            runCatching { server.close() }
        }
    }

    /** Balas satu permintaan peramban. Mengembalikan kode bila ada, atau `null`. */
    private fun answerBrowser(
        connection: Socket,
        expectedState: String,
        providerName: String,
        onCallback: () -> Unit,
    ): String? {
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
            runCatching { writePage(connection, "Menunggu…", "Kembali ke Gydust.") }
            return null
        }
        val params = queryParams(target)
        val error = params["error"].orEmpty()
        val description = params["error_description"].orEmpty()
        val code = params["code"].orEmpty()
        if (error.isNotBlank()) {
            val message = oauthErrorMessage(error, description, providerName)
            val title = if (error == "access_denied") "Sambungan dibatalkan" else "Sambungan gagal"
            runCatching {
                writePage(connection, title, "$message Kembali ke Gydust untuk mencoba lagi.")
            }
            onCallback()
            throw SyncException(message)
        }
        if (code.isBlank()) {
            runCatching { writePage(connection, "Menunggu…", "Kembali ke Gydust.") }
            return null
        }
        if (params["state"].orEmpty() != expectedState) {
            runCatching {
                writePage(connection, "Permintaan tidak cocok", "Coba sambungkan lagi dari Gydust.")
            }
            onCallback()
            throw SyncException("Balasan peramban tidak cocok. Coba sambungkan lagi.")
        }
        runCatching {
            writePage(
                connection,
                "Akun tersambung",
                "Gydust sudah bisa memakai akun ini. Kembali ke aplikasi.",
                autoClose = true,
            )
        }
        onCallback()
        return code
    }

    private fun escapeHtml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")

    private fun writePage(connection: Socket, title: String, body: String, autoClose: Boolean = false) {
        val script = if (autoClose) {
            "<script>setTimeout(function(){window.close();},1200);</script>"
        } else {
            ""
        }
        val safeTitle = escapeHtml(title)
        val safeBody = escapeHtml(body)
        val html = """
            <!doctype html><html lang="id"><meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <title>$safeTitle</title>
            <body style="font-family:system-ui,sans-serif;background:#F4EFE4;color:#241F18;padding:40px">
            <h1 style="font-size:22px">$safeTitle</h1>
            <p style="font-size:15px">$safeBody</p>
            <p><a href="libratamentum://oauth/done" style="font-size:15px;color:#2D5A3D;font-weight:600">Kembali ke Gydust</a></p>
            $script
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

    /**
     * Gabungkan token baru dengan token lama. Google bisa tidak mengirim refresh token
     * saat izin sudah pernah diberikan tanpa `prompt=consent`; pakai refresh token lama
     * bila ada. Bila keduanya kosong, tetap tersambung dengan access token (sesi 1 jam).
     */
    internal fun mergeTokens(fresh: OAuthTokens, existing: OAuthTokens?): OAuthTokens = OAuthTokens(
        accessToken = fresh.accessToken,
        refreshToken = fresh.refreshToken.ifBlank { existing?.refreshToken.orEmpty() },
        expiresAt = fresh.expiresAt,
    )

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
            val detail = oauthErrorBody(response.text)
            val suffix = if (detail.isBlank()) "" else " $detail"
            throw SyncException("Sambungan akun ditolak (${response.code}).$suffix")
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
            val detail = oauthErrorBody(response.text)
            val suffix = if (detail.isBlank()) "" else " $detail"
            throw SyncException(
                "Token akun tidak bisa diperbarui (${response.code}).$suffix Sambungkan ulang akun.",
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

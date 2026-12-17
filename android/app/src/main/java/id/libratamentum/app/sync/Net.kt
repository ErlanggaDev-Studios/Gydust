package id.libratamentum.app.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Base64

/** Galat sinkronisasi dengan kode HTTP bila ada. */
class SyncException(message: String, val code: Int = 0) : IOException(message)

/**
 * Pemanggil HTTP kecil di atas [HttpURLConnection].
 *
 * Tidak ada pustaka jaringan tambahan: aplikasi tetap ringan dan tidak menambah
 * dependensi yang harus diaudit. Semua panggilan berjalan di thread IO.
 */
internal object Net {
    private const val USER_AGENT = "Libratamentum-Android (+https://github.com/ErlanggaDev-Studios/Libratamentum)"
    private const val MAX_BYTES = 64 * 1024 * 1024
    private const val TIMEOUT_MS = 25_000

    data class Response(val code: Int, val bytes: ByteArray) {
        val text: String get() = String(bytes, Charsets.UTF_8)
        val ok: Boolean get() = code in 200..299
    }

    fun call(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: ByteArray? = null,
        contentType: String? = null,
        timeoutMs: Int = TIMEOUT_MS,
    ): Response {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = timeoutMs
            connection.readTimeout = timeoutMs
            connection.instanceFollowRedirects = true
            connection.requestMethod = method
            connection.setRequestProperty("User-Agent", USER_AGENT)
            headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            if (body != null) {
                connection.doOutput = true
                if (contentType != null) {
                    connection.setRequestProperty("Content-Type", contentType)
                }
                connection.setFixedLengthStreamingMode(body.size)
                connection.outputStream.use { it.write(body) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val bytes = stream?.let { readLimited(it) } ?: ByteArray(0)
            return Response(code, bytes)
        } finally {
            connection.disconnect()
        }
    }

    private fun readLimited(stream: InputStream): ByteArray = stream.use { input ->
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            out.write(buffer, 0, read)
            if (out.size() > MAX_BYTES) throw SyncException("Berkas dari server terlalu besar.")
        }
        out.toByteArray()
    }

    /** Pesan galat dari badan JSON penyedia, atau teks mentah bila tidak ada. */
    fun describe(text: String): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ""
        val message = runCatching {
            val root = Json.parseToJsonElement(trimmed) as? JsonObject ?: return@runCatching null
            when (val error = root["error"]) {
                is JsonObject -> (error["message"] as? JsonPrimitive)?.contentOrNull
                is JsonPrimitive -> error.contentOrNull
                else -> null
            } ?: (root["message"] as? JsonPrimitive)?.contentOrNull
                ?: (root["error_summary"] as? JsonPrimitive)?.contentOrNull
        }.getOrNull()
        return (message ?: trimmed).take(300)
    }

    fun fail(response: Response, action: String): Nothing {
        val detail = describe(response.text)
        val suffix = if (detail.isBlank()) "" else " $detail"
        throw SyncException("$action gagal (${response.code}).$suffix", response.code)
    }

    fun form(fields: Map<String, String>): ByteArray =
        fields.entries.joinToString("&") { (key, value) -> "${encode(key)}=${encode(value)}" }
            .toByteArray(Charsets.UTF_8)

    fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    fun decode(value: String): String = runCatching {
        URLDecoder.decode(value, "UTF-8")
    }.getOrDefault(value)

    fun base64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    fun base64(text: String): String = base64(text.toByteArray(Charsets.UTF_8))

    /** Menerima base64 dengan baris baru, seperti balasan GitHub Contents API. */
    fun unbase64(value: String): ByteArray = Base64.getMimeDecoder().decode(value)
}

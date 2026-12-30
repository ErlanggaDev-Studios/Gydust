package id.gydust.app.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.OffsetDateTime

/** Transport HTTP sempit supaya DriveFile bisa diuji dengan transport palsu. */
internal fun interface HttpTransport {
    fun call(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: ByteArray?,
    ): Net.Response
}

internal object NetTransport : HttpTransport {
    override fun call(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: ByteArray?,
    ): Net.Response = Net.call(method, url, headers, body)
}

internal data class RemoteState(
    val id: String,
    val title: String,
    val etag: String,
    val text: String,
)

internal enum class WriteResult { OK, CONFLICT, FALLBACK }

internal data class WriteOutcome(
    val result: WriteResult,
    val id: String = "",
    val etag: String = "",
)

/**
 * Klien Google Drive API v2 untuk berkas kanonik `libratamentum.json` di
 * `appDataFolder`. Drive API v2 dipakai karena menegakkan `If-Match`; bila
 * Google membalas 412, pemanggil menarik ulang, menggabung, lalu menulis lagi.
 *
 * Bila `If-Match` tidak didukung (400/405/501), rencana cadangan memakai berkas
 * per perangkat `libratamentum-<deviceId>.json` yang tidak saling menimpa.
 */
internal class DriveFile(
    private val transport: HttpTransport,
    private val tokens: TokenSource,
) {
    data class Item(
        val id: String,
        val title: String,
        val etag: String,
        val modifiedDate: String = "",
    )

    fun deviceTitle(deviceId: String): String = DEVICE_PREFIX + deviceId + ".json"

    /** Semua berkas data di appDataFolder (kanonik dan berkas perangkat). */
    fun readAll(): List<RemoteState> {
        val result = mutableListOf<RemoteState>()
        for (item in listItems()) {
            if (!isDataFile(item.title)) continue
            val response = call("GET", "$FILES/${item.id}?alt=media")
            if (response.code == 404) continue
            if (!response.ok) Net.fail(response, "Unduh dari Google Drive")
            result += RemoteState(item.id, item.title, item.etag, response.text)
        }
        return result
    }

    /** Tulis berkas kanonik tanpa salinan ganda. */
    fun writeCanonical(text: String, current: RemoteState?): WriteOutcome {
        if (current != null) {
            val response = call(
                method = "PUT",
                url = "$UPLOAD/${current.id}?uploadType=media",
                headers = mapOf(
                    "If-Match" to current.etag,
                    "Content-Type" to "application/json; charset=utf-8",
                ),
                body = text.toByteArray(Charsets.UTF_8),
            )
            when {
                response.code == 412 -> return WriteOutcome(WriteResult.CONFLICT)
                response.code == 400 || response.code == 405 || response.code == 501 -> return WriteOutcome(WriteResult.FALLBACK)
                !response.ok -> Net.fail(response, "Unggah ke Google Drive")
                else -> {
                    deleteDuplicates(Providers.FILE_NAME, current.id)
                    val meta = parseFileMeta(response.text)
                    return WriteOutcome(WriteResult.OK, meta.first.ifBlank { current.id }, meta.second)
                }
            }
        }
        val created = create(Providers.FILE_NAME, text)
        if (created.first.isNotBlank()) deleteDuplicates(Providers.FILE_NAME, created.first)
        return WriteOutcome(WriteResult.OK, created.first, created.second)
    }

    /** Tulis berkas milik perangkat ini saja, untuk rencana cadangan. */
    fun writeDevice(deviceId: String, text: String, current: RemoteState?): WriteOutcome {
        val title = deviceTitle(deviceId)
        if (current != null) {
            val response = call(
                method = "PUT",
                url = "$UPLOAD/${current.id}?uploadType=media",
                headers = mapOf(
                    "If-Match" to current.etag,
                    "Content-Type" to "application/json; charset=utf-8",
                ),
                body = text.toByteArray(Charsets.UTF_8),
            )
            when {
                response.code == 412 -> return WriteOutcome(WriteResult.CONFLICT)
                !response.ok -> Net.fail(response, "Unggah ke Google Drive")
                else -> {
                    deleteDuplicates(title, current.id)
                    val meta = parseFileMeta(response.text)
                    return WriteOutcome(WriteResult.OK, meta.first.ifBlank { current.id }, meta.second)
                }
            }
        }
        val created = create(title, text)
        if (created.first.isNotBlank()) deleteDuplicates(title, created.first)
        return WriteOutcome(WriteResult.OK, created.first, created.second)
    }

    private fun parseFileMeta(responseText: String): Pair<String, String> = runCatching {
        val obj = Json.parseToJsonElement(responseText) as? JsonObject
        obj?.string("id").orEmpty() to obj?.string("etag").orEmpty()
    }.getOrDefault("" to "")

    /** Sisakan satu berkas untuk judul itu supaya kedua perangkat membaca berkas yang sama. */
    private fun deleteDuplicates(title: String, keepId: String) {
        runCatching {
            listItems()
                .filter { it.title == title && it.id != keepId }
                .forEach { delete(it.id) }
        }
    }

    private fun create(title: String, text: String): Pair<String, String> {
        val boundary = "libratamentum-${System.currentTimeMillis()}"
        val metadata = """{"title":"$title","parents":[{"id":"appDataFolder"}]}"""
        val prefix = "--$boundary\r\n" +
            "Content-Type: application/json; charset=UTF-8\r\n\r\n" +
            metadata + "\r\n" +
            "--$boundary\r\n" +
            "Content-Type: application/json; charset=UTF-8\r\n\r\n"
        val suffix = "\r\n--$boundary--\r\n"
        val body = prefix.toByteArray(Charsets.UTF_8) +
            text.toByteArray(Charsets.UTF_8) +
            suffix.toByteArray(Charsets.UTF_8)
        val response = call(
            method = "POST",
            url = "$UPLOAD?uploadType=multipart&fields=id,etag",
            headers = mapOf("Content-Type" to "multipart/related; boundary=$boundary"),
            body = body,
        )
        if (!response.ok) Net.fail(response, "Unggah ke Google Drive")
        return parseFileMeta(response.text)
    }

    private fun delete(id: String) {
        runCatching { call("DELETE", "$FILES/$id") }
    }

    fun listItems(): List<Item> {
        val fields = Net.encode("nextPageToken,items(id,title,etag,modifiedDate)")
        val query = Net.encode("trashed=false")
        val result = mutableListOf<Item>()
        var pageToken: String? = null
        while (true) {
            val tokenQuery = if (pageToken.isNullOrBlank()) "" else "&pageToken=${Net.encode(pageToken)}"
            val response = call(
                "GET",
                "$FILES?spaces=appDataFolder&q=$query&maxResults=100&fields=$fields$tokenQuery",
            )
            if (!response.ok) Net.fail(response, "Cari berkas di Google Drive")
            val root = runCatching { Json.parseToJsonElement(response.text) as? JsonObject }.getOrNull()
                ?: throw SyncException("Balasan Google Drive tidak bisa dibaca.")
            val items = root["items"] as? JsonArray
            if (items != null) {
                result += items.mapNotNull { element ->
                    val item = element as? JsonObject ?: return@mapNotNull null
                    val id = item.string("id") ?: return@mapNotNull null
                    if (id.isBlank()) return@mapNotNull null
                    Item(
                        id = id,
                        title = item.string("title").orEmpty(),
                        etag = item.string("etag").orEmpty(),
                        modifiedDate = item.string("modifiedDate").orEmpty(),
                    )
                }
            }
            val next = root.string("nextPageToken").orEmpty()
            if (next.isBlank() || next == pageToken) break
            pageToken = next
        }
        // Urutkan dari modifiedDate terbaru supaya salinan kembar tidak salah dibaca.
        // Parse waktu RFC3339 agar offset zona waktu yang berbeda tetap terurut benar.
        return result.sortedWith(
            compareByDescending<Item> { modifiedAt(it) }
                .thenByDescending { it.modifiedDate }
                .thenByDescending { it.id },
        )
    }

    private fun modifiedAt(item: Item): Long = runCatching {
        OffsetDateTime.parse(item.modifiedDate).toInstant().toEpochMilli()
    }.getOrDefault(Long.MIN_VALUE)

    private fun isDataFile(title: String): Boolean =
        title == Providers.FILE_NAME || (title.startsWith(DEVICE_PREFIX) && title.endsWith(".json"))

    private fun call(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: ByteArray? = null,
    ): Net.Response {
        var response = transport.call(
            method,
            url,
            headers + Providers.bearer(tokens.accessToken(false)),
            body,
        )
        if (response.code == 401) {
            tokens.invalidate()
            response = transport.call(
                method,
                url,
                headers + Providers.bearer(tokens.accessToken(true)),
                body,
            )
        }
        return response
    }

    private companion object {
        const val FILES = "https://www.googleapis.com/drive/v2/files"
        const val UPLOAD = "https://www.googleapis.com/upload/drive/v2/files"
        const val DEVICE_PREFIX = "libratamentum-"
    }
}

private fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull

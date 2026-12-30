package id.gydust.app.sync

import id.gydust.app.data.AppData
import id.gydust.app.data.Book
import id.gydust.app.data.Chapter
import id.gydust.app.data.Settings
import id.gydust.app.data.SyncSettings
import id.gydust.app.data.sanitizeForExport
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class SyncEngineTest {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun book() = Book(id = "b1", title = "Buku", createdAt = 1L, updatedAt = 1L)

    private fun chapter(id: String, body: String, updatedAt: Long = 10L) = Chapter(
        id = id,
        bookId = "b1",
        title = "Bab $id",
        body = body,
        markdown = false,
        createdAt = 1L,
        updatedAt = updatedAt,
    )

    private fun data(vararg chapters: Chapter) = AppData(
        books = listOf(book()),
        chapters = chapters.toList(),
        settings = Settings(),
    )

    private fun jsonOf(data: AppData): String =
        json.encodeToString(AppData.serializer(), sanitizeForExport(data))

    private class FakeVault(var tokens: OAuthTokens? = null) : TokenVault {
        override fun read(): OAuthTokens? = tokens
        override fun write(tokens: OAuthTokens) {
            this.tokens = tokens
        }

        override fun clear() {
            tokens = null
        }
    }

    private class FakeHost(var data: AppData, var clock: Long = 10_000L) : EngineHost {
        val patches = mutableListOf<SyncSettings>()
        override fun exportJson(): String = throw UnsupportedOperationException()
        override fun applySyncJson(text: String): MergeReport = throw UnsupportedOperationException()
        override fun updateSync(patch: (SyncSettings) -> SyncSettings) {
            val current = patches.lastOrNull() ?: SyncSettings()
            val next = patch(current)
            patches += next
        }
        override fun now(): Long = clock
    }

    private class RealHost(private val codec: Json, var data: AppData, var clock: Long = 10_000L) : EngineHost {
        var patches = 0
        var lastSyncAt = 0L
        override fun exportJson(): String =
            codec.encodeToString(AppData.serializer(), sanitizeForExport(data))

        override fun applySyncJson(text: String): MergeReport {
            val remote = codec.decodeFromString(AppData.serializer(), text)
            val (merged, conflicts) = Merge.mergeWith(data, remote, clock)
            val report = Merge.report(data, merged, conflicts)
            data = merged
            return report
        }

        override fun updateSync(patch: (SyncSettings) -> SyncSettings) {
            patches += 1
            lastSyncAt = patch(SyncSettings()).lastSyncAt
        }

        override fun now(): Long = clock
    }

    private class FakeDrive {
        data class File(
            val id: String,
            val title: String,
            var etag: String,
            var text: String,
            var modifiedDate: String = "",
        )

        val files = mutableListOf<File>()
        val calls = mutableListOf<Triple<String, String, Map<String, String>>>()
        var beforePut: (() -> Unit)? = null
        var rejectIfMatch = false
        private var seq = 0

        fun handle(method: String, url: String, headers: Map<String, String>, body: ByteArray?): Net.Response {
            calls += Triple(method, url, headers)
            return when {
                method == "GET" && url.contains("/drive/v2/files?") -> {
                    val items = files.joinToString(",") {
                        "{\"id\":\"${it.id}\",\"title\":\"${it.title}\",\"etag\":\"${it.etag}\"," +
                            "\"modifiedDate\":\"${it.modifiedDate}\"}"
                    }
                    response(200, "{\"items\":[$items]}")
                }
                method == "GET" && url.contains("alt=media") -> {
                    val id = url.substringAfter("/drive/v2/files/").substringBefore("?")
                    val file = files.firstOrNull { it.id == id } ?: return response(404, "")
                    response(200, file.text)
                }
                method == "POST" && url.contains("/upload/drive/v2/files?") -> {
                    val raw = String(body ?: ByteArray(0), Charsets.UTF_8)
                    val file = File(
                        id = "f${++seq}",
                        title = multipartTitle(raw),
                        etag = "etag-${++seq}",
                        text = multipartContent(raw),
                    )
                    files += file
                    response(200, "{\"id\":\"${file.id}\"}")
                }
                method == "PUT" && url.contains("/upload/drive/v2/files/") -> {
                    val id = url.substringAfter("/upload/drive/v2/files/").substringBefore("?")
                    val file = files.firstOrNull { it.id == id } ?: return response(404, "")
                    beforePut?.invoke()
                    if (rejectIfMatch) return response(405, "{}")
                    val ifMatch = headers["If-Match"]
                    if (ifMatch != null && ifMatch != file.etag) return response(412, "")
                    file.text = String(body ?: ByteArray(0), Charsets.UTF_8)
                    file.etag = "etag-${++seq}"
                    response(200, "{\"id\":\"${file.id}\"}")
                }
                method == "DELETE" -> response(204, "")
                else -> response(404, "")
            }
        }

        private fun response(code: Int, text: String) =
            Net.Response(code, text.toByteArray(Charsets.UTF_8))

        private fun multipartTitle(raw: String): String =
            Regex("\"title\":\"([^\"]+)\"").find(raw)?.groupValues?.get(1).orEmpty()

        private fun multipartContent(raw: String): String {
            val marker = "\r\n\r\n"
            val first = raw.indexOf(marker)
            val second = raw.indexOf(marker, first + marker.length)
            val end = raw.lastIndexOf("\r\n--")
            return if (second >= 0 && end > second) raw.substring(second + marker.length, end) else ""
        }
    }

    private fun transport(drive: FakeDrive, intercept: (String, String, Map<String, String>) -> Net.Response? = { _, _, _ -> null }) =
        HttpTransport { method, url, headers, body ->
            intercept(method, url, headers) ?: drive.handle(method, url, headers, body)
        }

    private fun engine(
        drive: FakeDrive,
        host: RealHost,
        vault: FakeVault = FakeVault(OAuthTokens("akses", "segar", Long.MAX_VALUE)),
        store: KeyValueStore = MemoryStore(),
        deviceId: String = "dev1",
        transport: HttpTransport = transport(drive),
    ): SyncEngine {
        val source = VaultTokenSource(vault, { throw SyncException("tidak perlu refresh") }, clock = { 1_000L })
        val file = DriveFile(transport, source)
        return SyncEngine(host = host, drive = file, deviceId = deviceId, store = store)
    }

    @Test
    fun `412 diulang tarik gabung tulis lalu berhasil`() {
        val drive = FakeDrive()
        val remote = FakeDrive.File("f1", Providers.FILE_NAME, "etag-1", jsonOf(data(chapter("c1", "jauh", 40L))))
        drive.files += remote
        var mutated = false
        drive.beforePut = {
            if (!mutated) {
                mutated = true
                remote.text = jsonOf(data(chapter("c1", "jauh", 40L), chapter("c2", "dari luar", 50L)))
                remote.etag = "etag-luar"
            }
        }
        // Lokal lebih baru, jadi hasil gabung berbeda dari Drive dan harus ditulis.
        val host = RealHost(json, data(chapter("c1", "lokal", 60L)))
        val engine = engine(drive, host)
        engine.syncNow()
        val puts = drive.calls.count { it.first == "PUT" }
        assertEquals(2, puts)
        assertEquals("", engine.state.lastError)
        assertEquals(listOf("c1", "c2"), host.data.chapters.map { it.id }.sorted())
        assertEquals("lokal", host.data.chapters.first { it.id == "c1" }.body)
        assertTrue(remote.text.contains("\"c2\""))
    }

    @Test
    fun `412 tiga kali gagal dengan pesan`() {
        val drive = FakeDrive()
        val remote = FakeDrive.File("f1", Providers.FILE_NAME, "etag-1", jsonOf(data(chapter("c1", "jauh", 5L))))
        drive.files += remote
        drive.beforePut = { remote.etag = "etag-${System.nanoTime()}" }
        val host = RealHost(json, data(chapter("c1", "lokal", 20L)))
        val engine = engine(drive, host)
        engine.syncNow()
        assertEquals(3, drive.calls.count { it.first == "PUT" })
        assertTrue(engine.state.lastError.contains("sering berubah"))
        assertTrue(engine.state.pending || !engine.state.busy)
    }

    @Test
    fun `offline menyimpan antrean lalu online berhasil`() {
        val drive = FakeDrive()
        val host = RealHost(json, data(chapter("c1", "lokal", 20L)))
        var offline = true
        val engine = engine(
            drive = drive,
            host = host,
            transport = transport(drive) { _, _, _ ->
                if (offline) throw IOException("offline")
                null
            },
        )
        engine.markLocalChange()
        assertTrue(engine.state.pending)
        engine.syncNow()
        assertTrue(engine.state.pending)
        assertTrue(engine.state.lastError.contains("Tidak ada sambungan"))
        assertTrue(drive.files.isEmpty())

        offline = false
        engine.syncNow()
        assertFalse(engine.state.pending)
        assertEquals("", engine.state.lastError)
        assertEquals(1, drive.files.size)
        assertTrue(drive.files.single().text.contains("\"c1\""))
    }

    @Test
    fun `401 memicu refresh token lalu mengulang`() {
        val drive = FakeDrive()
        drive.files += FakeDrive.File("f1", Providers.FILE_NAME, "etag-1", jsonOf(data(chapter("c1", "jauh", 40L))))
        val vault = FakeVault(OAuthTokens("lama", "segar", 1_000_000L))
        var refreshes = 0
        val source = VaultTokenSource(
            vault = vault,
            refresh = { refreshToken ->
                refreshes += 1
                assertEquals("segar", refreshToken)
                OAuthTokens("baru", "segar2", 2_000_000L)
            },
            clock = { 1_000L },
        )
        var rejected = false
        val file = DriveFile(
            transport = transport(drive) { _, _, headers ->
                if (headers["Authorization"] == "Bearer lama" && !rejected) {
                    rejected = true
                    Net.Response(401, ByteArray(0))
                } else {
                    null
                }
            },
            tokens = source,
        )
        val host = RealHost(json, data(chapter("c1", "lokal", 20L)))
        val engine = SyncEngine(host = host, drive = file, deviceId = "dev1")
        engine.syncNow()
        assertEquals(1, refreshes)
        assertEquals("baru", vault.tokens?.accessToken)
        assertEquals("", engine.state.lastError)
    }

    @Test
    fun `If-Match tidak didukung memakai berkas per perangkat`() {
        val drive = FakeDrive()
        drive.files += FakeDrive.File("f1", Providers.FILE_NAME, "etag-1", jsonOf(data(chapter("c1", "jauh", 5L))))
        drive.rejectIfMatch = true
        val host = RealHost(json, data(chapter("c1", "lokal", 20L)))
        val engine = engine(drive, host, deviceId = "hp1")
        engine.syncNow()
        assertEquals("", engine.state.lastError)
        assertTrue(drive.files.any { it.title == "libratamentum-hp1.json" })
        val own = drive.files.first { it.title == "libratamentum-hp1.json" }
        assertTrue(own.text.contains("lokal"))
    }

    @Test
    fun `syncNow melebihi batas waktu gagal dengan pesan dan busy kembali false`() {
        val drive = FakeDrive()
        val host = RealHost(json, data(chapter("c1", "lokal", 20L)))
        val transport = transport(drive) { _, _, _ ->
            host.clock += 60_000L
            null
        }
        val engine = engine(drive, host, transport = transport)
        engine.syncNow()
        assertFalse(engine.state.busy)
        assertTrue(engine.state.lastError.contains("batas waktu"))
        assertTrue(engine.state.pending || !engine.state.busy)
    }

    @Test
    fun `busy kembali false walau terjadi galat tak terduga`() {
        val drive = FakeDrive()
        val host = object : EngineHost {
            override fun exportJson(): String = throw AssertionError("boom")
            override fun applySyncJson(text: String): MergeReport = throw AssertionError("boom")
            override fun updateSync(patch: (SyncSettings) -> SyncSettings) = Unit
            override fun now(): Long = 10_000L
        }
        val source = VaultTokenSource(
            FakeVault(OAuthTokens("akses", "segar", Long.MAX_VALUE)),
            { throw SyncException("tidak perlu refresh") },
            clock = { 1_000L },
        )
        val engine = SyncEngine(
            host = host,
            drive = DriveFile(transport(drive), source),
            deviceId = "dev1",
            store = MemoryStore(),
        )
        try {
            engine.syncNow()
        } catch (_: AssertionError) {
            // Galat tak terduga boleh naik, tetapi kunci busy harus sudah dilepas.
        }
        assertFalse(engine.state.busy)
    }

    @Test
    fun `pollOnce tanpa perubahan tetap memperbarui waktu sinkron`() {
        val drive = FakeDrive()
        drive.files += FakeDrive.File("f1", Providers.FILE_NAME, "etag-1", jsonOf(data(chapter("c1", "sama", 10L))))
        val store = MemoryStore().also { it.put("etag:f1", "etag-1") }
        val host = RealHost(json, data(chapter("c1", "sama", 10L)), clock = 20_000L)
        val engine = engine(drive, host, store = store)
        engine.pollOnce()
        assertFalse(engine.state.busy)
        assertEquals(20_000L, engine.state.lastSyncAt)
        assertEquals(20_000L, host.lastSyncAt)
        assertEquals("", engine.state.lastError)
    }

    @Test
    fun `If-Match memilih berkas kanonik dengan modifiedDate terbaru`() {
        val drive = FakeDrive()
        val lama = FakeDrive.File(
            "f1",
            Providers.FILE_NAME,
            "etag-lama",
            jsonOf(data(chapter("c1", "jauh", 5L))),
            "2026-01-01T01:00:00Z",
        )
        val baru = FakeDrive.File(
            "f2",
            Providers.FILE_NAME,
            "etag-baru",
            jsonOf(data(chapter("c1", "jauh", 5L))),
            "2026-01-03T01:00:00Z",
        )
        drive.files += lama
        drive.files += baru
        val host = RealHost(json, data(chapter("c1", "lokal", 20L)))
        val engine = engine(drive, host)
        engine.syncNow()
        assertEquals("", engine.state.lastError)
        assertTrue(drive.calls.any { it.first == "PUT" && it.second.contains("/f2?") })
        assertFalse(drive.calls.any { it.first == "PUT" && it.second.contains("/f1?") })
        assertTrue(baru.text.contains("lokal"))
    }

    @Test
    fun `APK upload remote berubah dari web tidak ditimpa`() {
        val drive = FakeDrive()
        val baseBook = book()
        val testBook = Book(id = "b2", title = "Test 1", createdAt = 2L, updatedAt = 2L)
        val remoteText = jsonOf(AppData(books = listOf(baseBook, testBook), chapters = emptyList(), settings = Settings()))
        drive.files += FakeDrive.File("f1", Providers.FILE_NAME, "etag-web", remoteText)
        // Etag disimpan cocok dengan remote supaya tarikan biasa terlewat, tetapi
        // dorongan tetap harus menggabungkan isi remote sebelum menulis.
        val store = MemoryStore().also { it.put("etag:f1", "etag-web") }
        val host = RealHost(json, AppData(books = listOf(baseBook), chapters = emptyList(), settings = Settings()), clock = 20_000L)
        val engine = engine(drive, host, store = store)
        engine.syncNow()
        val remote = drive.files.first { it.title == Providers.FILE_NAME }
        assertTrue(remote.text.contains("Test 1"))
        assertTrue(host.data.books.any { it.title == "Test 1" })
    }

    @Test
    fun `revoke memanggil endpoint Google dan token kosong diabaikan`() {
        var seen = ""
        val transport = HttpTransport { method, url, _, _ ->
            seen = "$method $url"
            Net.Response(200, ByteArray(0))
        }
        assertTrue(revokeGoogleToken(transport, "abc"))
        assertTrue(seen.startsWith("POST https://oauth2.googleapis.com/revoke?token=abc"))
        assertFalse(revokeGoogleToken(transport, ""))
    }
}

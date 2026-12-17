package id.libratamentum.app.export

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Uji ujung ke ujung dengan server lokal. Jalankan server di android/fontpacks/out:
 * python3 -m http.server 8099
 * Lewati otomatis bila server tidak hidup, jadi CI tidak bergantung jaringan.
 *
 * Alamat katalog dan paket tidak diuji dari internet: di sini cukup alamat lokal.
 */
class FontPacksLocalTest {

    private val base = "http://127.0.0.1:8099/"

    private fun get(path: String): ByteArray? = runCatching {
        val connection = URL(base + path).openConnection() as HttpURLConnection
        connection.connectTimeout = 2000
        connection.readTimeout = 5000
        try {
            if (connection.responseCode !in 200..299) null else connection.inputStream.readBytes()
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    private fun hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun `katalog lokal berisi lima paket dengan hash dan alamat`() {
        val body = get("packs.json")
        assumeTrue("Server lokal tidak hidup, tes dilewati.", body != null)
        val packs = FontPacks.parseIndex(String(body!!))
        assertEquals(5, packs.size)
        assertEquals(
            listOf("klasik", "puisi", "catatan", "nonfiksi", "judul"),
            packs.map { it.key },
        )
        packs.forEach { pack ->
            assertTrue("${pack.key} tanpa hash", pack.sha256.length == 64)
            assertTrue("${pack.key} terlalu besar", pack.bytes < 16_000_000)
            assertTrue("${pack.key} tanpa huruf", pack.fonts.isNotEmpty())
        }
    }

    @Test
    fun `setiap paket unduh cocok dengan hash lalu terbaca`() {
        val body = get("packs.json")
        assumeTrue("Server lokal tidak hidup, tes dilewati.", body != null)
        for (pack in FontPacks.parseIndex(String(body!!))) {
            val archive = get("${pack.key}.libratamentumfont")
            assertTrue("${pack.key} tidak terunduh", archive != null)
            assertEquals(pack.bytes, archive!!.size.toLong())
            assertTrue("${pack.key} hash tidak cocok", FontPacks.sha256Matches(archive, pack.sha256))
            val files = FontPacks.entries(archive)
            // Tiap huruf punya 1-2 berkas gaya (lisensi tidak masuk hitungan ini).
            for (name in pack.fonts) {
                val slug = name.lowercase().replace(" ", "-")
                val count = files.keys.count { it.startsWith("fonts/$slug-") }
                assertTrue("$slug di ${pack.key} tanpa berkas", count >= 1)
                assertTrue("$slug di ${pack.key} terlalu banyak berkas", count <= 3)
            }
            files.forEach { (path, data) ->
                assertTrue("$path bukan font", data.size > 1_000)
                assertTrue("$path kosong", data.copyOfRange(0, 4).any { it != 0.toByte() })
            }
            // Isi pack.json harus menyebut huruf yang sama dengan katalog.
            val manifest = Json { ignoreUnknownKeys = true }.decodeFromString<FontPackManifest>(
                String(FontPacks.manifest(archive)!!),
            )
            assertEquals(pack.fonts, manifest.fonts.map { it.label })
        }
    }

    @Test
    fun `berkas rusak ditolak hash`() {
        val body = get("packs.json")
        assumeTrue("Server lokal tidak hidup, tes dilewati.", body != null)
        val pack = FontPacks.parseIndex(String(body!!)).first()
        val archive = get("${pack.key}.libratamentumfont")!!.copyOf()
        archive[archive.size / 2] = (archive[archive.size / 2] + 1).toByte()
        assertTrue(!FontPacks.sha256Matches(archive, pack.sha256))
        assertTrue(hex(archive) != pack.sha256)
    }

    @Test
    fun `katalog salah bentuk ditolak dengan pesan`() {
        assumeTrue("tes murni, tidak butuh server", true)
        val error = runCatching { FontPacks.parseIndex("<html>404</html>") }.exceptionOrNull()
        assertTrue("HTML harus ditolak", error is kotlinx.serialization.SerializationException)
    }
}

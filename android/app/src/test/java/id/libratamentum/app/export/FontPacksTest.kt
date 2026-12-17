package id.libratamentum.app.export

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class FontPacksTest {

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { stream ->
            for ((name, data) in entries) {
                stream.putNextEntry(ZipEntry(name))
                stream.write(data)
                stream.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private val ttf = byteArrayOf(0, 1, 0, 0) + ByteArray(2000) { it.toByte() }

    @Test
    fun `hanya berkas ttf di folder fonts yang dipakai`() {
        val archive = zip(
            "pack.json" to "{}".toByteArray(),
            "fonts/lora-regular.ttf" to ttf,
            "licenses/lora.txt" to "OFL".toByteArray(),
            "fonts/../evil.ttf" to ttf,
            "readme.txt" to "halo".toByteArray(),
        )
        val files = FontPacks.entries(archive)
        assertEquals(setOf("fonts/lora-regular.ttf"), files.keys)
    }

    @Test
    fun `pack json dibaca sebagai daftar huruf`() {
        val manifest = """
            {"pack":"klasik","fonts":[
              {"key":"literata","label":"Literata","license":"OFL-1.1"},
              {"key":"lora","label":"Lora"}
            ]}
        """.trimIndent()
        val archive = zip("pack.json" to manifest.toByteArray())
        val decoded = Json { ignoreUnknownKeys = true }
            .decodeFromString<FontPackManifest>(String(FontPacks.manifest(archive)!!))
        assertEquals("klasik", decoded.pack)
        assertEquals(listOf("Literata", "Lora"), decoded.fonts.map { it.label })
    }

    @Test
    fun `katalog tanpa berkas pack json dianggap tidak lengkap`() {
        assertNull(FontPacks.manifest(zip("fonts/lora-regular.ttf" to ttf)))
    }

    @Test
    fun `alamat boleh daftar atau satu teks`() {
        val daftar = FontPacks.parseIndex(
            """{"packs":[{"key":"a","label":"A","url":["https://x/1","https://x/2"]}]}""",
        )
        assertEquals(listOf("https://x/1", "https://x/2"), daftar.first().url)
        val satu = FontPacks.parseIndex(
            """{"packs":[{"key":"a","label":"A","url":"https://x/1"}]}""",
        )
        assertEquals(listOf("https://x/1"), satu.first().url)
        val kosong = FontPacks.parseIndex("""{"packs":[{"key":"a","label":"A","url":""}]}""")
        assertEquals(emptyList<String>(), kosong.first().url)
    }

    @Test
    fun `hash isi paket dicocokkan tanpa peduli huruf besar`() {
        val archive = zip("pack.json" to "{}".toByteArray())
        val real = java.security.MessageDigest.getInstance("SHA-256").digest(archive)
            .joinToString("") { "%02x".format(it) }
        assertTrue(FontPacks.sha256Matches(archive, real))
        assertTrue(FontPacks.sha256Matches(archive, real.uppercase()))
        assertTrue(!FontPacks.sha256Matches(archive, "00".repeat(32)))
    }
}

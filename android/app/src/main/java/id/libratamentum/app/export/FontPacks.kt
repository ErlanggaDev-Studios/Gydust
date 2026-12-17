package id.libratamentum.app.export

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/** Satu baris di katalog paket. */
@Serializable
data class FontPackEntry(val key: String, val label: String, val license: String = "")

/** Isi pack.json di dalam berkas .libratamentumfont. */
@Serializable
data class FontPackManifest(
    val pack: String = "",
    val fonts: List<FontPackEntry> = emptyList(),
)

/** Satu paket di katalog packs.json. */
@Serializable
data class FontPack(
    val key: String,
    val label: String,
    val detail: String = "",
    val fonts: List<String> = emptyList(),
    val bytes: Long = 0,
    val sha256: String = "",
    /** Satu atau lebih alamat. Dicoba berurutan. */
    val url: List<String> = emptyList(),
)

@Serializable
data class FontPackIndex(val version: Int = 1, val packs: List<FontPack> = emptyList())

/**
 * Paket font yang diunduh pengguna. Font masuk ke folder yang sama dengan font
 * impor, jadi ekspor dan editor langsung bisa memakainya.
 *
 * Jaringan hanya dipakai saat tombol unduh ditekan.
 */
object FontPacks {
    /** Katalog ada di rilis GitHub tag fontpack-v1. Jangan hapus tag itu. */
    const val CATALOG_URL =
        "https://github.com/ErlanggaDev-Studios/Libratamentum/releases/download/fontpack-v1/packs.json"

    private const val MAX_BYTES = 16_000_000
    private val json = Json { ignoreUnknownKeys = true }
    private val urlAsText = Regex("\"url\"\\s*:\\s*\"([^\"]*)\"")

    /** Ada internet dan jaringan sudah terhubung. */
    fun online(context: Context): Boolean = runCatching {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(false)

    fun catalog(): List<FontPack> = String(fetch(CATALOG_URL), Charsets.UTF_8).let(::parseIndex)

    /** Katalog dari teks JSON. Dipakai aplikasi dan unit test. */
    internal fun parseIndex(text: String): List<FontPack> =
        json.decodeFromString<FontPackIndex>(urlAsList(text)).packs

    /** Alamat boleh ditulis sebagai teks satu alamat; bentuk itu dijadikan daftar. */
    internal fun urlAsList(text: String): String = urlAsText.replace(text) { match ->
        val value = match.groupValues[1]
        if (value.isBlank()) "\"url\": []" else "\"url\": [\"$value\"]"
    }

    /** Unduh lalu pasang. Berkas rusak ditolak utuh. */
    fun download(
        context: Context,
        pack: FontPack,
        onProgress: (Float) -> Unit = {},
    ): List<ImportResult> {
        if (pack.url.isEmpty()) throw IOException("Paket ini belum punya alamat unduhan.")
        var failure: IOException? = null
        for (address in pack.url) {
            try {
                val archive = fetch(address, onProgress)
                return install(context, archive, pack)
            } catch (error: IOException) {
                failure = error
            }
        }
        throw failure ?: IOException("Paket font tidak bisa diunduh.")
    }

    private fun fetch(address: String, onProgress: (Float) -> Unit = {}): ByteArray {
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.instanceFollowRedirects = true
        try {
            if (connection.responseCode !in 200..299) {
                throw IOException("Server membalas ${connection.responseCode}.")
            }
            val total = connection.contentLengthLong
            val out = ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    if (out.size() > MAX_BYTES) throw IOException("Berkas paket terlalu besar.")
                    if (total > 0) onProgress((out.size().toFloat() / total).coerceIn(0f, 1f))
                }
            }
            return out.toByteArray()
        } finally {
            connection.disconnect()
        }
    }

    /** Pasang isi paket yang sudah diunduh. */
    fun install(context: Context, archive: ByteArray, pack: FontPack): List<ImportResult> {
        if (archive.size < 4_000) throw IOException("Berkas paket terlalu kecil.")
        if (pack.sha256.isNotBlank() && !sha256Matches(archive, pack.sha256)) {
            throw IOException("Berkas paket rusak. Silakan unduh ulang.")
        }
        val files = entries(archive)
        val manifestBytes = manifest(archive) ?: throw IOException("Paket font tidak lengkap.")
        val manifest = json.decodeFromString<FontPackManifest>(String(manifestBytes, Charsets.UTF_8))
        if (manifest.fonts.isEmpty()) throw IOException("Paket ini tidak berisi font.")
        val installed = mutableListOf<ImportResult>()
        for (font in manifest.fonts) {
            val bytes = files.entries
                .firstOrNull { (path, _) -> path.startsWith("fonts/${font.key}-") }
                ?.value ?: continue
            installed += ExportFonts.install(context, bytes, font.label).getOrThrow()
        }
        if (installed.none { !it.duplicate }) {
            throw IOException("Semua font di paket ini sudah terpasang.")
        }
        return installed
    }

    internal fun sha256Matches(archive: ByteArray, expected: String): Boolean {
        val digest = MessageDigest.getInstance("SHA-256").digest(archive)
        return digest.joinToString("") { "%02x".format(it) }.equals(expected, ignoreCase = true)
    }

    /** Berkas font di dalam paket, berdasarkan path. Aman dari path aneh. */
    internal fun entries(archive: ByteArray): Map<String, ByteArray> {
        val files = LinkedHashMap<String, ByteArray>()
        ZipInputStream(archive.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                if (entry.isDirectory || !name.endsWith(".ttf") || !name.startsWith("fonts/")) continue
                if (name.contains("..")) continue
                files[name] = zip.readBytes()
            }
        }
        return files
    }

    internal fun manifest(archive: ByteArray): ByteArray? =
        ZipInputStream(archive.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name == "pack.json") return@use zip.readBytes()
            }
            null
        }
}

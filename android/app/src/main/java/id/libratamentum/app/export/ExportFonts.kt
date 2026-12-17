package id.libratamentum.app.export

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import android.text.TextPaint
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Typeface as ComposeTypeface
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap

/** Satu huruf yang bisa dipakai saat ekspor. */
data class ExportFont(
    val key: String,
    val label: String,
    /** Contoh: "fonts/literata". Berkas gaya: -regular, -bold, -italic. */
    val assetBase: String? = null,
    /** Berkas font milik pengguna. Satu berkas untuk semua gaya. */
    val file: File? = null,
) {
    val custom: Boolean get() = file != null
}

/** Sumber bentuk huruf untuk PDF dan gambar. */
class ExportTypeface(private val resolve: (bold: Boolean, italic: Boolean) -> Typeface) {
    fun face(bold: Boolean, italic: Boolean): Typeface = resolve(bold, italic)

    companion object {
        val System = ExportTypeface { bold, italic ->
            Typeface.create(Typeface.SERIF, typefaceStyle(bold, italic))
        }

        /**
         * Muat empat gaya sekali. Menggambar naskah memanggil ini ratusan kali,
         * jadi jangan membaca daftar berkas font berulang kali.
         */
        fun of(context: Context, key: String): ExportTypeface {
            val faces = arrayOf(
                ExportFonts.typeface(context, key),
                ExportFonts.typeface(context, key, bold = true),
                ExportFonts.typeface(context, key, italic = true),
                ExportFonts.typeface(context, key, bold = true, italic = true),
            )
            return ExportTypeface { bold, italic ->
                faces[(if (bold) 2 else 0) + (if (italic) 1 else 0)]
            }
        }
    }
}

/** Hasil impor. [duplicate] berarti font yang sama sudah ada, jadi tidak disimpan lagi. */
class ImportResult(val font: ExportFont, val duplicate: Boolean)

/**
 * Huruf untuk berkas ekspor: lima huruf buku bawaan dan huruf yang diimpor
 * pengguna. Naskah dan editor tidak pernah memakai huruf ini.
 *
 * Semua huruf bawaan berlisensi SIL Open Font License. Lisensinya ada di
 * assets/fonts/licenses.
 */
object ExportFonts {
    /** Setelan "tanya setiap ekspor". */
    const val ASK = "ask"

    /** Batas jumlah font milik pengguna. */
    const val MAX_CUSTOM = 10

    private const val DIR = "exportfonts"

    val bundled = listOf(
        ExportFont("literata", "Literata", "fonts/literata"),
        ExportFont("garamond", "EB Garamond", "fonts/garamond"),
        ExportFont("lora", "Lora", "fonts/lora"),
        ExportFont("merriweather", "Merriweather", "fonts/merriweather"),
        ExportFont("crimson", "Crimson Pro", "fonts/crimson"),
    )

    private val cache = ConcurrentHashMap<String, Typeface>()

    fun defaultKey(): String = bundled.first().key

    fun folder(context: Context): File = File(context.filesDir, DIR).apply { mkdirs() }

    fun custom(context: Context): List<ExportFont> = folder(context).listFiles()
        ?.filter { it.isFile && it.extension.equals("ttf", true) }
        ?.sortedBy { it.nameWithoutExtension.lowercase() }
        ?.map { ExportFont("user:" + it.nameWithoutExtension, it.nameWithoutExtension, file = it) }
        .orEmpty()

    fun all(context: Context): List<ExportFont> = bundled + custom(context)

    fun find(context: Context, key: String): ExportFont? = all(context).firstOrNull { it.key == key }

    /**
     * Huruf untuk [key] dengan gaya yang diminta.
     * Bila berkas tidak ada atau rusak, kembali ke serif sistem.
     */
    fun typeface(
        context: Context,
        key: String,
        bold: Boolean = false,
        italic: Boolean = false,
    ): Typeface {
        val font = find(context, key)
            ?: return Typeface.create(Typeface.SERIF, typefaceStyle(bold, italic))
        if (font.custom) {
            val base = cached(context, font, "regular")
            return if (bold || italic) {
                Typeface.create(base, typefaceStyle(bold, italic)) ?: base
            } else {
                base
            }
        }
        return when {
            bold && italic -> Typeface.create(cached(context, font, "bold"), Typeface.ITALIC)
            bold -> cached(context, font, "bold")
            italic -> cached(context, font, "italic")
            else -> cached(context, font, "regular")
        }
    }

    private fun cached(context: Context, font: ExportFont, style: String): Typeface {
        val cacheKey = "${font.key}:$style"
        cache[cacheKey]?.let { return it }
        val loaded = runCatching {
            if (font.assetBase != null) {
                val name = "${font.assetBase}-$style.ttf"
                runCatching { Typeface.createFromAsset(context.assets, name) }
                    .getOrElse { Typeface.createFromAsset(context.assets, "${font.assetBase}-regular.ttf") }
            } else {
                Typeface.createFromFile(font.file)
            }
        }.getOrNull() ?: Typeface.SERIF
        cache[cacheKey] = loaded
        return loaded
    }

    /** Huruf Android Compose untuk berkas font pengguna, dipakai contoh tulisan dan editor. */
    fun composeFamily(path: String): FontFamily =
        FontFamily(ComposeTypeface(Typeface.createFromFile(path)))

    /**
     * Huruf pratinjau dari dalam aplikasi, dipakai layar Paket font supaya bentuk
     * huruf terlihat sebelum paket diunduh. Mengembalikan null bila berkas tidak ada.
     */
    fun composeAssetFamily(context: Context, asset: String): FontFamily? = runCatching {
        FontFamily(ComposeTypeface(Typeface.createFromAsset(context.assets, asset)))
    }.getOrNull()

    /** Berkas huruf versi biasa untuk disisipkan ke EPUB. */
    fun embed(context: Context, key: String): ByteArray? {
        val font = find(context, key) ?: return null
        return runCatching {
            if (font.assetBase != null) {
                context.assets.open("${font.assetBase}-regular.ttf").use { it.readBytes() }
            } else {
                font.file?.readBytes()
            }
        }.getOrNull()
    }

    /** Impor font pengguna dari SAF. Nama berkas dipakai sebagai kunci. */
    fun import(context: Context, uri: Uri, name: String): Result<ImportResult> = runCatching {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Berkas font tidak bisa dibuka.")
        require(bytes.size >= 1_000) { "Berkas font terlalu kecil." }
        require(bytes.size <= 20_000_000) { "Berkas font terlalu besar." }
        require(looksLikeFont(bytes)) { "Berkas ini bukan font TrueType atau OpenType." }
        // Pakai nama keluarga dari dalam berkas font, bukan nama berkas unduhan.
        val family = familyName(bytes) ?: safeName(name)
        // Nama sama dengan huruf bawaan: itu font yang sama, tidak perlu disimpan.
        val bundledSame = bundled.firstOrNull { it.label.equals(family, ignoreCase = true) }
        if (bundledSame != null) return@runCatching ImportResult(bundledSame, duplicate = true)
        // Isi berkas yang sama persis sudah ada: jangan simpan salinan kedua.
        val same = custom(context).firstOrNull { existing ->
            runCatching { existing.file?.readBytes()?.contentEquals(bytes) }.getOrNull() == true
        }
        if (same != null) return@runCatching ImportResult(same, duplicate = true)
        val file = File(folder(context), "$family.ttf")
        file.writeBytes(bytes)
        cache.remove("user:$family:regular")
        val loaded = runCatching { Typeface.createFromFile(file) }.getOrNull()
        if (loaded == null) {
            file.delete()
            error("Font tidak bisa dibaca. Coba berkas lain.")
        }
        ImportResult(ExportFont("user:$family", family, file = file), duplicate = false)
    }

    /**
     * Pasang font dari isi berkas yang sudah dibaca, misalnya font dari paket
     * unduhan. Isinya diperiksa sama seperti impor dari berkas.
     */
    fun install(context: Context, bytes: ByteArray, name: String): Result<ImportResult> = runCatching {
        require(bytes.size >= 1_000) { "Berkas font terlalu kecil." }
        require(bytes.size <= 20_000_000) { "Berkas font terlalu besar." }
        require(looksLikeFont(bytes)) { "Berkas ini bukan font TrueType atau OpenType." }
        val family = familyName(bytes) ?: safeName(name)
        val bundledSame = bundled.firstOrNull { it.label.equals(family, ignoreCase = true) }
        if (bundledSame != null) return@runCatching ImportResult(bundledSame, duplicate = true)
        val same = custom(context).firstOrNull { existing ->
            runCatching { existing.file?.readBytes()?.contentEquals(bytes) }.getOrNull() == true
        }
        if (same != null) return@runCatching ImportResult(same, duplicate = true)
        // Nama keluarga bisa sama dengan font lain yang sudah ada; pakai nama unik.
        var familyName = safeName(family)
        var counter = 2
        while (File(folder(context), "$familyName.ttf").exists()) {
            familyName = safeName("${family} $counter")
            counter += 1
        }
        val file = File(folder(context), "$familyName.ttf")
        file.writeBytes(bytes)
        cache.remove("user:$familyName:regular")
        val loaded = runCatching { Typeface.createFromFile(file) }.getOrNull()
        if (loaded == null) {
            file.delete()
            error("Font tidak bisa dibaca. Coba berkas lain.")
        }
        ImportResult(ExportFont("user:$familyName", familyName, file = file), duplicate = false)
    }

    fun remove(context: Context, key: String) {
        if (!key.startsWith("user:")) return
        val name = key.removePrefix("user:")
        File(folder(context), "$name.ttf").delete()
        cache.keys.filter { it.startsWith("$key:") }.forEach { cache.remove(it) }
    }

    /** Berkas ini benar-benar font TTF/OTF, dilihat dari isi berkasnya. */
    fun isFontFile(context: Context, uri: Uri): Boolean = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val head = ByteArray(4)
            // Kumpulan font (.ttc) bukan satu berkas OTF/TTF, jadi dilewati.
            stream.read(head) == 4 && looksLikeFont(head) &&
                String(head, Charsets.US_ASCII) != "ttcf"
        } ?: false
    }.getOrDefault(false)

    /** Nama berkas asli dari SAF, tanpa ekstensi. */
    fun displayName(context: Context, uri: Uri): String? {
        val columns = arrayOf(OpenableColumns.DISPLAY_NAME)
        return runCatching {
            context.contentResolver.query(uri, columns, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
    }

    /**
     * Karakter di [text] yang tidak ada di huruf [key].
     * Ekspor tanpa karakter itu bisa menampilkan kotak kosong.
     */
    fun missing(
        context: Context,
        key: String,
        text: String,
        maxChars: Int = 200_000,
    ): List<String> {
        val paint = TextPaint().apply { typeface = typeface(context, key) }
        val missing = mutableListOf<String>()
        val checked = HashSet<String>()
        val limit = minOf(text.length, maxChars)
        var index = 0
        while (index < limit) {
            val code = text.codePointAt(index)
            index += Character.charCount(code)
            if (Character.isWhitespace(code) || Character.isISOControl(code)) continue
            val char = String(Character.toChars(code))
            if (!checked.add(char)) continue
            if (!runCatching { paint.hasGlyph(char) }.getOrDefault(true)) missing += char
            if (missing.size >= 12) break
        }
        return missing
    }

    /** Nama aman untuk berkas: tanpa garis miring atau karakter terlarang. */
    private fun safeName(value: String): String = value
        .replace(Regex("[\\\\/:*?\"<>|]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(48)
        .ifBlank { "Font" }

    /** Nama keluarga (nameID 1) atau nama lengkap (nameID 4) dari tabel name TTF/OTF. */
    internal fun familyName(bytes: ByteArray): String? {
        if (bytes.size < 12) return null
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        val tables = buffer.getShort(4).toInt() and 0xFFFF
        var nameTable = -1
        for (index in 0 until tables) {
            val record = 12 + index * 16
            if (record + 16 > bytes.size) break
            if (String(bytes, record, 4, Charsets.US_ASCII) == "name") {
                nameTable = buffer.getInt(record + 8)
                break
            }
        }
        if (nameTable < 0 || nameTable + 6 > bytes.size) return null
        val count = buffer.getShort(nameTable + 2).toInt() and 0xFFFF
        val strings = nameTable + (buffer.getShort(nameTable + 4).toInt() and 0xFFFF)
        var full: String? = null
        for (index in 0 until count) {
            val record = nameTable + 6 + index * 12
            if (record + 12 > bytes.size) break
            val platform = buffer.getShort(record).toInt() and 0xFFFF
            val nameId = buffer.getShort(record + 6).toInt() and 0xFFFF
            val length = buffer.getShort(record + 8).toInt() and 0xFFFF
            val offset = strings + (buffer.getShort(record + 10).toInt() and 0xFFFF)
            if (nameId != 1 && nameId != 4) continue
            if (offset < 0 || offset + length > bytes.size) continue
            val text = when (platform) {
                0, 3 -> String(bytes, offset, length, Charsets.UTF_16BE)
                1 -> String(bytes, offset, length, Charsets.US_ASCII)
                else -> continue
            }
            val clean = safeName(text)
            if (clean.isBlank() || clean.any { it.code < 32 }) continue
            if (nameId == 1) return clean
            if (full == null) full = clean
        }
        return full
    }

    private fun looksLikeFont(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val tag = String(bytes, 0, 4, Charsets.US_ASCII)
        if (tag == "OTTO" || tag == "true" || tag == "ttcf") return true
        return bytes[0].toInt() == 0 && bytes[1].toInt() == 1
    }
}

internal fun typefaceStyle(bold: Boolean, italic: Boolean): Int = when {
    bold && italic -> Typeface.BOLD_ITALIC
    bold -> Typeface.BOLD
    italic -> Typeface.ITALIC
    else -> Typeface.NORMAL
}

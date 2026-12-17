package id.libratamentum.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.AtomicFile
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/**
 * Gambar sampul buku disimpan sebagai berkas JPEG di folder `covers` milik aplikasi.
 *
 * [Book.coverImage] hanya menyimpan nama berkas, jadi cadangan JSON tetap kecil.
 * Lebar gambar dibatasi 1.200 px supaya hemat memori di rak buku.
 */
object CoverFiles {
    private const val MAX_WIDTH = 1200
    private const val SOURCE_WIDTH = 1600

    private fun folder(context: Context, bookId: String) =
        File(File(context.filesDir, "covers"), bookId)

    private fun file(context: Context, bookId: String, name: String) =
        File(folder(context, bookId), File(name).name)

    /** Perkecil gambar, ubah ke JPEG, lalu simpan. Mengembalikan nama berkas baru. */
    fun save(context: Context, bookId: String, image: ByteArray): String {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(image, 0, image.size, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Berkas ini bukan gambar." }

        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_WIDTH) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeByteArray(image, 0, image.size, options)
            ?: throw IllegalArgumentException("Gambar tidak bisa dibaca.")
        val scale = (MAX_WIDTH.toFloat() / decoded.width).coerceAtMost(1f)
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            decoded
        }

        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 86, out)
        if (scaled !== decoded) scaled.recycle()
        decoded.recycle()

        val name = "sampul-${UUID.randomUUID()}.jpg"
        write(context, bookId, name, out.toByteArray())
        return name
    }

    /**
     * Simpan gambar asli sebelum dipotong, supaya potongannya bisa diatur ulang.
     * Nama berkas diturunkan dari nama sampul.
     */
    fun saveSource(context: Context, bookId: String, coverName: String, image: ByteArray) {
        val bitmap = decode(image, SOURCE_WIDTH) ?: return
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        bitmap.recycle()
        write(context, bookId, sourceName(coverName), out.toByteArray())
    }

    /** Nama berkas gambar asli untuk sebuah nama sampul. */
    fun sourceName(coverName: String): String =
        "asli-" + coverName.removePrefix("sampul-")

    private fun write(context: Context, bookId: String, name: String, bytes: ByteArray) {
        folder(context, bookId).mkdirs()
        val atomic = AtomicFile(file(context, bookId, name))
        val stream = atomic.startWrite()
        try {
            stream.write(bytes)
            atomic.finishWrite(stream)
        } catch (error: Exception) {
            atomic.failWrite(stream)
            throw error
        }
    }

    private fun decode(image: ByteArray, maxWidth: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(image, 0, image.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxWidth) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeByteArray(image, 0, image.size, options) ?: return null
        val scale = (maxWidth.toFloat() / decoded.width).coerceAtMost(1f)
        return if (scale < 1f) {
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1),
                true,
            ).also { decoded.recycle() }
        } else {
            decoded
        }
    }

    fun read(context: Context, bookId: String, name: String): ByteArray? {
        val file = file(context, bookId, name)
        return if (file.isFile) file.readBytes() else null
    }

    fun delete(context: Context, bookId: String, name: String) {
        file(context, bookId, name).delete()
    }

    fun deleteAll(context: Context, bookId: String) {
        folder(context, bookId).deleteRecursively()
    }
}

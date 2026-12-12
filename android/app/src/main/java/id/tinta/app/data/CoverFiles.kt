package id.tinta.app.data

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

        val dir = folder(context, bookId)
        dir.mkdirs()
        val name = "sampul-${UUID.randomUUID()}.jpg"
        val atomic = AtomicFile(file(context, bookId, name))
        val stream = atomic.startWrite()
        try {
            stream.write(out.toByteArray())
            atomic.finishWrite(stream)
        } catch (error: Exception) {
            atomic.failWrite(stream)
            throw error
        }
        return name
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

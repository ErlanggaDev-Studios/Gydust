package id.tinta.app.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

/**
 * Cadangan JSON otomatis ke folder pilihan pengguna lewat Storage Access Framework.
 *
 * Berkas memakai satu nama tetap, jadi cadangan tidak menumpuk dan isi terbaru
 * selalu menimpa isi lama. Izin folder disimpan dengan izin persistable, sehingga
 * tetap berlaku setelah aplikasi dibuka ulang atau dipasang ulang.
 */
object AutoBackup {
    const val FILE_NAME = "tinta-cadangan.json"

    /** Tulis [json] ke [documentUri] bila masih bisa dibuka, atau buat berkas baru di [treeUri]. */
    fun write(context: Context, treeUri: String, documentUri: String, json: String): Uri? {
        if (treeUri.isBlank()) return null
        val bytes = json.toByteArray(Charsets.UTF_8)
        val resolver = context.contentResolver

        if (documentUri.isNotBlank()) {
            val existing = runCatching { Uri.parse(documentUri) }.getOrNull()
            if (existing != null && writeTo(resolver, existing, bytes)) return existing
        }

        val tree = runCatching { Uri.parse(treeUri) }.getOrNull() ?: return null
        // Folder bisa menolak nama yang sama; beri akhiran angka bila perlu.
        val created = runCatching {
            DocumentsContract.createDocument(
                resolver,
                tree,
                "application/json",
                FILE_NAME,
            )
        }.getOrNull() ?: return null
        return if (writeTo(resolver, created, bytes)) created else null
    }

    private fun writeTo(
        resolver: android.content.ContentResolver,
        uri: Uri,
        bytes: ByteArray,
    ): Boolean = runCatching {
        // "wt" memotong isi lama supaya berkas tidak berisi sisa cadangan sebelumnya.
        resolver.openOutputStream(uri, "wt")?.use { stream ->
            stream.write(bytes)
            stream.flush()
        } ?: return@runCatching false
        true
    }.getOrDefault(false)
}

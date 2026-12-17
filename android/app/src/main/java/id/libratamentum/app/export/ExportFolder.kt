package id.libratamentum.app.export

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Folder ekspor pilihan pengguna lewat Storage Access Framework.
 *
 * Semua berkas ekspor (PDF, DOCX, EPUB, HTML, PNG, Markdown, TXT) masuk ke satu
 * folder itu tanpa dialog simpan. Nama berkas sama dengan yang disarankan, dan
 * berkas dengan nama sama ditimpa, jadi folder tidak dipenuhi salinan " (1)".
 */
object ExportFolder {
    /** Folder tujuan untuk ekspor berikutnya, atau null bila belum dipilih. */
    fun tree(uri: String): Uri? = if (uri.isBlank()) null else runCatching { Uri.parse(uri) }.getOrNull()

    /** Nama folder yang bisa dibaca, misalnya "Documents/Libratamentum". */
    fun label(uri: String): String {
        val path = runCatching { Uri.parse(uri).lastPathSegment.orEmpty() }.getOrDefault("")
        return path.substringAfterLast(':').ifBlank { path.ifBlank { uri } }
    }

    /**
     * Buat berkas [name] di [treeUri], atau timpa berkas dengan nama yang sama.
     * Mengembalikan URI berkas, atau null bila folder menolak.
     */
    suspend fun open(context: Context, treeUri: String, mime: String, name: String): Uri? =
        withContext(Dispatchers.IO) {
            val tree = tree(treeUri) ?: return@withContext null
            val resolver = context.contentResolver
            val existing = find(resolver, tree, name, mime)
            if (existing != null) return@withContext existing
            runCatching {
                DocumentsContract.createDocument(resolver, tree, mime, name)
            }.getOrNull()
        }

    /** Tulis [bytes] ke berkas baru di [treeUri]. */
    suspend fun write(
        context: Context,
        treeUri: String,
        mime: String,
        name: String,
        bytes: ByteArray,
    ): Result<Unit> = runCatching {
        val uri = open(context, treeUri, mime, name) ?: error("Folder ekspor tidak bisa dibuka.")
        withContext(Dispatchers.IO) {
            val stream = context.contentResolver.openOutputStream(uri, "wt")
                ?: error("Berkas tujuan tidak bisa dibuka.")
            stream.use { it.write(bytes) }
        }
        Unit
    }

    private fun find(resolver: ContentResolver, tree: Uri, name: String, mime: String): Uri? {
        val parent = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return null
        val children = runCatching {
            DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
        }.getOrNull() ?: return null
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        var fallback: Uri? = null
        runCatching {
            resolver.query(children, columns, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0) ?: continue
                    val display = cursor.getString(1) ?: continue
                    val type = cursor.getString(2).orEmpty()
                    if (type == DocumentsContract.Document.MIME_TYPE_DIR) continue
                    if (!display.equals(name, ignoreCase = true)) continue
                    val uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                    // Tipe sama berarti bisa ditimpa langsung.
                    if (type == mime) return uri
                    if (fallback == null) fallback = uri
                }
            }
        }
        // Tipe berbeda (mis. berkas .txt kosong): tetap timpa supaya nama tidak berganda.
        return fallback
    }

    /** Ukuran berkas, untuk cadangan atau keterangan di Setelan. */
    fun sizeOf(resolver: ContentResolver, uri: Uri): Long = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getLong(0) else 0L
        } ?: 0L
    }.getOrDefault(0L)
}

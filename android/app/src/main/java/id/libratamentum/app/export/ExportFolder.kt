package id.libratamentum.app.export

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Tahap kegagalan folder ekspor, masing-masing dengan pesan yang jelas. */
internal enum class ExportFolderStage(val message: String) {
    NO_FOLDER("Folder ekspor belum dipilih atau alamatnya tidak sah. Pilih folder di Setelan."),
    PARENT("Folder ekspor tidak bisa diakses. Pilih ulang folder di Setelan."),
    LIST("Isi folder ekspor tidak bisa dibaca. Pilih ulang folder di Setelan."),
    CREATE("Berkas baru tidak bisa dibuat di folder ekspor. Pastikan folder masih bisa ditulis."),
    OPEN_STREAM("Berkas tujuan tidak bisa dibuka untuk ditulis."),
    WRITE("Berkas gagal ditulis ke folder ekspor."),
}

internal class ExportFolderException(val stage: ExportFolderStage, cause: Throwable? = null) :
    Exception(stage.message, cause)

/**
 * Alur murni pencarian dan pembuatan dokumen di folder SAF.
 * Dipisah dari kelas Android supaya bisa diuji di JVM tanpa perangkat.
 */
internal object ExportDocumentResolver {
    sealed interface Outcome<out T> {
        data class Ready<T>(val uri: T) : Outcome<T>
        data class Failed(val stage: ExportFolderStage) : Outcome<Nothing>
    }

    fun <T> resolve(
        tree: T?,
        existing: () -> T?,
        createParent: (T) -> T?,
        create: (T) -> T?,
    ): Outcome<T> {
        if (tree == null) return Outcome.Failed(ExportFolderStage.NO_FOLDER)
        val found = try {
            existing()
        } catch (_: Throwable) {
            return Outcome.Failed(ExportFolderStage.LIST)
        }
        // Nama yang sama dipakai ulang supaya tidak ada salinan ganda.
        if (found != null) return Outcome.Ready(found)
        val parent = try {
            createParent(tree)
        } catch (_: Throwable) {
            null
        } ?: return Outcome.Failed(ExportFolderStage.PARENT)
        val created = try {
            // createDocument butuh document URI induk, bukan tree URI mentah.
            create(parent)
        } catch (_: Throwable) {
            null
        } ?: return Outcome.Failed(ExportFolderStage.CREATE)
        return Outcome.Ready(created)
    }
}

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
     * Mengembalikan URI berkas, atau Result gagal dengan pesan sesuai tahap.
     */
    suspend fun open(context: Context, treeUri: String, mime: String, name: String): Result<Uri> =
        withContext(Dispatchers.IO) {
            val tree = tree(treeUri)
                ?: return@withContext Result.failure(ExportFolderException(ExportFolderStage.NO_FOLDER))
            val resolver = context.contentResolver
            val outcome = ExportDocumentResolver.resolve(
                tree = tree,
                existing = { find(resolver, tree, name, mime) },
                createParent = { parentTree ->
                    val parentId = DocumentsContract.getTreeDocumentId(parentTree)
                    if (parentId.isBlank()) null
                    else DocumentsContract.buildDocumentUriUsingTree(parentTree, parentId)
                },
                create = { parent ->
                    DocumentsContract.createDocument(resolver, parent, mime, name)
                },
            )
            when (outcome) {
                is ExportDocumentResolver.Outcome.Ready -> Result.success(outcome.uri)
                is ExportDocumentResolver.Outcome.Failed ->
                    Result.failure(ExportFolderException(outcome.stage))
            }
        }

    /** Tulis [bytes] ke berkas baru di [treeUri]. */
    suspend fun write(
        context: Context,
        treeUri: String,
        mime: String,
        name: String,
        bytes: ByteArray,
    ): Result<Unit> = runCatching {
        val uri = open(context, treeUri, mime, name).getOrThrow()
        withContext(Dispatchers.IO) {
            val stream = try {
                context.contentResolver.openOutputStream(uri, "wt")
            } catch (error: Throwable) {
                throw ExportFolderException(ExportFolderStage.OPEN_STREAM, error)
            } ?: throw ExportFolderException(ExportFolderStage.OPEN_STREAM)
            try {
                stream.use { it.write(bytes) }
            } catch (error: Throwable) {
                throw ExportFolderException(ExportFolderStage.WRITE, error)
            }
        }
        Unit
    }

    private fun find(resolver: ContentResolver, tree: Uri, name: String, mime: String): Uri? {
        val parent = DocumentsContract.getTreeDocumentId(tree)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        var fallback: Uri? = null
        val cursor = resolver.query(children, columns, null, null, null)
            ?: error("Isi folder ekspor tidak bisa dibaca.")
        cursor.use {
            while (it.moveToNext()) {
                val id = it.getString(0) ?: continue
                val display = it.getString(1) ?: continue
                val type = it.getString(2).orEmpty()
                if (type == DocumentsContract.Document.MIME_TYPE_DIR) continue
                if (!display.equals(name, ignoreCase = true)) continue
                val uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                // Tipe sama berarti bisa ditimpa langsung.
                if (type == mime) return uri
                if (fallback == null) fallback = uri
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

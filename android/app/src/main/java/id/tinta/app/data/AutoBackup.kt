package id.tinta.app.data

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns

/**
 * Cadangan JSON otomatis ke folder pilihan pengguna lewat Storage Access Framework.
 *
 * Berkas memakai satu nama tetap, jadi cadangan tidak menumpuk dan isi terbaru
 * selalu menimpa isi lama. Izin folder disimpan dengan izin persistable, sehingga
 * tetap berlaku setelah aplikasi dibuka ulang atau dipasang ulang.
 */
object AutoBackup {
    const val FILE_NAME = "tinta-cadangan.json"

    /**
     * Tulis [json] ke [documentUri] bila masih bisa dibuka, atau pakai berkas
     * dengan nama [FILE_NAME] di [treeUri]. Berkas yang sudah ada ditimpa,
     * bukan dibuat ulang, jadi tidak pernah muncul "tinta-cadangan (2).json".
     *
     * [known] berisi URI berkas yang sudah tercatat atau sudah dicoba pada
     * putaran ini. Berkas kembar dengan akhiran angka dilewati agar cadangan
     * tidak menumpuk.
     */
    fun write(
        context: Context,
        treeUri: String,
        documentUri: String,
        json: String,
        known: Set<String> = emptySet(),
    ): Uri? {
        if (treeUri.isBlank()) return null
        val bytes = json.toByteArray(Charsets.UTF_8)
        val resolver = context.contentResolver

        // 1. Berkas yang sudah tercatat: tulis langsung ke sana.
        if (documentUri.isNotBlank()) {
            val existing = runCatching { Uri.parse(documentUri) }.getOrNull()
            if (existing != null && writeTo(resolver, existing, bytes)) return existing
        }

        // 2. Cari berkas dengan nama tetap di folder, lalu timpa.
        val tree = runCatching { Uri.parse(treeUri) }.getOrNull() ?: return null
        val found = findByName(resolver, tree, known)
        if (found != null && writeTo(resolver, found, bytes)) return found

        // 3. Belum ada: buat sekali.
        val created = runCatching {
            DocumentsContract.createDocument(resolver, tree, "application/json", FILE_NAME)
        }.getOrNull() ?: return null
        return if (writeTo(resolver, created, bytes)) created else null
    }

    /** URI berkas cadangan yang sudah ada di [treeUri], untuk dipakai menimpa. */
    fun existing(context: Context, treeUri: String, known: Set<String> = emptySet()): Uri? {
        if (treeUri.isBlank()) return null
        val tree = runCatching { Uri.parse(treeUri) }.getOrNull() ?: return null
        return findByName(context.contentResolver, tree, known)
    }

    /**
     * Berkas di [tree] yang cocok dengan [FILE_NAME], baik nama persis maupun
     * kembarannya seperti "tinta-cadangan (2).json" buatan aplikasi lain.
     */
    private fun findByName(resolver: ContentResolver, tree: Uri, known: Set<String>): Uri? {
        val parent = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return null
        val children = runCatching {
            DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
        }.getOrNull() ?: return null
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val matches = mutableListOf<Pair<String, Uri>>()
        runCatching {
            resolver.query(children, columns, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    if (!isBackupName(name)) continue
                    val uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                    matches += name to uri
                }
            }
        }
        if (matches.isEmpty()) return null
        matches.firstOrNull { it.first == FILE_NAME }?.let { return it.second }
        // Kembaran dari versi lama ikut dipakai, kecuali sudah tercatat atau sudah dicoba.
        return matches.firstOrNull { it.second.toString() !in known }?.second
    }

    /** Nama berkas cadangan: nama tetap, atau kembarannya dengan akhiran angka. */
    fun isBackupName(name: String): Boolean {
        val lower = name.lowercase()
        if (!lower.endsWith(".json")) return false
        val base = lower.removeSuffix(".json").trim()
        if (base == "tinta-cadangan") return true
        return base.startsWith("tinta-cadangan (") && base.endsWith(")")
    }

    /** Hitung ukuran berkas cadangan yang ada, untuk ditampilkan di Setelan. */
    fun sizeOf(resolver: ContentResolver, uriString: String): Long {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return 0L
        return runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getLong(0) else 0L
            } ?: 0L
        }.getOrDefault(0L)
    }

    private fun writeTo(resolver: ContentResolver, uri: Uri, bytes: ByteArray): Boolean = runCatching {
        // "wt" memotong isi lama supaya berkas tidak berisi sisa cadangan sebelumnya.
        resolver.openOutputStream(uri, "wt")?.use { stream ->
            stream.write(bytes)
            stream.flush()
        } ?: return@runCatching false
        true
    }.getOrDefault(false)
}

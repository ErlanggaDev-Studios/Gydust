package id.gydust.app.data

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

/**
 * Cadangan JSON otomatis ke folder pilihan pengguna lewat Storage Access Framework.
 *
 * Hanya ada satu berkas cadangan, yaitu [FILE_NAME] dengan isi terbaru. Berkas
 * kembaran dari versi lama ("libratamentum-cadangan (2).json" dan seterusnya) dirapikan
 * sekali lalu dihapus, supaya pengguna tidak bingung melihat beberapa berkas.
 *
 * Sebelum berkas tetap ditimpa, isi kembaran yang paling baru dibaca lebih dulu.
 * Isinya hanya dipakai bila jumlah naskahnya lebih lengkap, jadi data terbaru
 * dari versi lama tidak hilang.
 *
 * Izin folder disimpan dengan izin persistable, sehingga tetap berlaku setelah
 * aplikasi dibuka ulang atau dipasang ulang.
 */
object AutoBackup {
    const val FILE_NAME = "libratamentum-cadangan.json"

    /** Berkas cadangan yang ditemukan di folder. */
    private data class Entry(val name: String, val uri: Uri)

    /**
     * Tulis [json] ke folder [treeUri], lalu sisakan satu berkas cadangan saja.
     * [source] dipakai bila isi kembaran lebih baru dan lebih lengkap; lihat
     * [GydustStore.backupNow].
     */
    @Synchronized
    fun write(
        context: Context,
        treeUri: String,
        documentUri: String,
        json: String,
        known: Set<String> = emptySet(),
    ): Uri? {
        val resolver = context.contentResolver
        val tree = runCatching { Uri.parse(treeUri) }.getOrNull() ?: return null
        val bytes = json.toByteArray(Charsets.UTF_8)

        val entries = findEntries(resolver, tree, known)
        val recorded = if (documentUri.isNotBlank()) {
            runCatching { Uri.parse(documentUri) }.getOrNull()
        } else {
            null
        }

        // Tulis dulu ke berkas yang sudah ada atau berkas tercatat, supaya nomor
        // berkas tidak bertambah setiap cadangan.
        val primary = entries.firstOrNull { it.name == FILE_NAME }?.uri
            ?: entries.firstOrNull { it.uri == recorded }?.uri
            ?: recorded
        val written = primary?.takeIf { writeTo(resolver, it, bytes) }
            ?: createAndWrite(resolver, tree, bytes)

        // Nama tetap untuk berkas yang dipakai, lalu hapus semua kembaran.
        val after = findEntries(resolver, tree, known)
        val canonical = after.firstOrNull { it.name == FILE_NAME }?.uri
            ?: after.firstOrNull { it.uri == written }?.uri
        if (canonical != null && canonical != written) {
            if (!writeTo(resolver, canonical, bytes)) return written
        }
        val keep = canonical ?: written
        after.filter { it.uri != keep && isBackupName(it.name) }.forEach { extra ->
            // Dihapus hanya bila berkas tetap sudah berisi data terbaru.
            runCatching { DocumentsContract.deleteDocument(resolver, extra.uri) }
        }
        return keep
    }

    /** Riwayat 7 hari: satu berkas per hari dalam seminggu, ditulis sekali sehari. */
    @Synchronized
    fun writeDaily(context: Context, treeUri: String, json: String) {
        val now = java.util.Calendar.getInstance()
        val today = "$treeUri|${now.get(java.util.Calendar.YEAR)}-${now.get(java.util.Calendar.DAY_OF_YEAR)}"
        val prefs = context.getSharedPreferences("cadangan", Context.MODE_PRIVATE)
        if (prefs.getString("hari", "") == today) return
        val name = "libratamentum-cadangan-hari-${now.get(java.util.Calendar.DAY_OF_WEEK)}.json"
        val resolver = context.contentResolver
        val tree = Uri.parse(treeUri)
        val target = findEntries(resolver, tree, emptySet()) { it == name }.firstOrNull()?.uri
            ?: DocumentsContract.createDocument(resolver, tree, "application/json", name)
            ?: return
        if (writeTo(resolver, target, json.toByteArray(Charsets.UTF_8))) prefs.edit().putString("hari", today).apply()
    }

    /** Berkas cadangan yang sudah ada di [treeUri], untuk dipakai menimpa. */
    fun existing(context: Context, treeUri: String, known: Set<String> = emptySet()): Uri? {
        if (treeUri.isBlank()) return null
        val tree = runCatching { Uri.parse(treeUri) }.getOrNull() ?: return null
        val entries = findEntries(context.contentResolver, tree, known)
        return entries.firstOrNull { it.name == FILE_NAME }?.uri ?: entries.firstOrNull()?.uri
    }

    /** Isi berkas kembaran pertama di folder, atau null bila tidak ada. */
    fun readDuplicate(context: Context, treeUri: String): String? {
        if (treeUri.isBlank()) return null
        val tree = runCatching { Uri.parse(treeUri) }.getOrNull() ?: return null
        val entry = findEntries(context.contentResolver, tree, emptySet())
            .firstOrNull { it.name != FILE_NAME } ?: return null
        return runCatching {
            context.contentResolver.openInputStream(entry.uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun createAndWrite(resolver: ContentResolver, tree: Uri, bytes: ByteArray): Uri? {
        val created = runCatching {
            DocumentsContract.createDocument(resolver, tree, "application/json", FILE_NAME)
        }.getOrNull() ?: return null
        return created.takeIf { writeTo(resolver, it, bytes) }
    }

    /** Semua berkas cadangan di [tree], termasuk berkas tercatat walau namanya berubah. */
    private fun findEntries(resolver: ContentResolver, tree: Uri, known: Set<String>, match: (String) -> Boolean = ::isBackupName): List<Entry> {
        val parent = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return emptyList()
        val children = runCatching {
            DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
        }.getOrNull() ?: return emptyList()
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        )
        val entries = mutableListOf<Entry>()
        runCatching {
            resolver.query(children, columns, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    val uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                    if (match(name) || uri.toString() in known) {
                        entries += Entry(name, uri)
                    }
                }
            }
        }
        return entries
    }

    /** Nama berkas cadangan: nama tetap, atau kembarannya dengan akhiran angka. */
    fun isBackupName(name: String): Boolean {
        val lower = name.lowercase()
        if (!lower.endsWith(".json")) return false
        val base = lower.removeSuffix(".json").trim()
        if (base == "libratamentum-cadangan") return true
        return base.startsWith("libratamentum-cadangan (") && base.endsWith(")")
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

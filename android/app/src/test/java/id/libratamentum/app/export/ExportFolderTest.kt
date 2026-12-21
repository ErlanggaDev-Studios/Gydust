package id.libratamentum.app.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Uji alur folder ekspor tanpa perangkat Android. */
class ExportFolderTest {

    private val tree = "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FLibratamentum"
    private val parent = "$tree/document/primary%3ADocuments%2FLibratamentum"
    private val created = "$tree/document/primary%3ADocuments%2FLibratamentum%2Fcatatan.pdf"

    @Test
    fun `berkas bernama sama dipakai ulang tanpa membuat salinan`() {
        var createCalls = 0
        val outcome = ExportDocumentResolver.resolve(
            tree = tree,
            existing = { created },
            createParent = { error("tidak perlu membuat induk") },
            create = { createCalls += 1; error("tidak boleh membuat berkas baru") },
        )
        assertEquals(ExportDocumentResolver.Outcome.Ready(created), outcome)
        assertEquals(0, createCalls)
    }

    @Test
    fun `folder kosong membuat berkas memakai document URI induk bukan tree URI`() {
        var parentSeen: String? = null
        var createSeen: String? = null
        val outcome = ExportDocumentResolver.resolve(
            tree = tree,
            existing = { null },
            createParent = { parent },
            create = { input ->
                parentSeen = input
                createSeen = input
                created
            },
        )
        assertEquals(ExportDocumentResolver.Outcome.Ready(created), outcome)
        assertEquals(parent, createSeen)
        assertNotEquals(tree, parentSeen)
        assertTrue("URI induk harus dokumen, bukan tree mentah", parentSeen!!.contains("/document/"))
    }

    @Test
    fun `folder belum dipilih memberi tahap NO_FOLDER`() {
        var called = false
        val outcome = ExportDocumentResolver.resolve<String>(
            tree = null,
            existing = { called = true; null },
            createParent = { called = true; null },
            create = { called = true; null },
        )
        assertEquals(ExportDocumentResolver.Outcome.Failed(ExportFolderStage.NO_FOLDER), outcome)
        assertTrue(!called)
    }

    @Test
    fun `gagal membaca isi folder memberi tahap LIST dan tidak membuat berkas`() {
        var created = false
        val outcome = ExportDocumentResolver.resolve(
            tree = tree,
            existing = { error("query ditolak") },
            createParent = { parent },
            create = { created = true; created.toString() },
        )
        assertEquals(ExportDocumentResolver.Outcome.Failed(ExportFolderStage.LIST), outcome)
        assertTrue(!created)
    }

    @Test
    fun `document URI induk tidak bisa dibangun memberi tahap PARENT`() {
        val outcome = ExportDocumentResolver.resolve(
            tree = tree,
            existing = { null },
            createParent = { null },
            create = { error("tidak boleh dipanggil") },
        )
        assertEquals(ExportDocumentResolver.Outcome.Failed(ExportFolderStage.PARENT), outcome)
    }

    @Test
    fun `provider menolak membuat berkas memberi tahap CREATE`() {
        val outcome = ExportDocumentResolver.resolve(
            tree = tree,
            existing = { null },
            createParent = { parent },
            create = { null },
        )
        assertEquals(ExportDocumentResolver.Outcome.Failed(ExportFolderStage.CREATE), outcome)
    }

    @Test
    fun `setiap tahap gagal punya pesan sendiri`() {
        val messages = ExportFolderStage.entries.map { it.message }
        assertEquals(messages.size, messages.toSet().size)
        assertTrue(ExportFolderStage.NO_FOLDER.message.contains("Folder ekspor"))
        assertTrue(ExportFolderStage.CREATE.message.contains("tidak bisa dibuat"))
    }
}

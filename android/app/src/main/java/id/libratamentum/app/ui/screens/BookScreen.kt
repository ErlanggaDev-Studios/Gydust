package id.libratamentum.app.ui.screens

// Layar buku Libratamentum: state layar, pemilih sampul, dan pemanggilan dialog buku.

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.libratamentum.app.data.Chapter
import id.libratamentum.app.data.LibratamentumStore
import id.libratamentum.app.data.Volume
import id.libratamentum.app.export.BookExport
import id.libratamentum.app.export.ExportCoverStore
import id.libratamentum.app.ui.components.ConfirmDialog
import id.libratamentum.app.ui.components.CoverCropDialog
import id.libratamentum.app.ui.components.EmptyPanel
import id.libratamentum.app.ui.components.ExportSheet
import id.libratamentum.app.ui.components.LibratamentumTopBar
import id.libratamentum.app.ui.theme.LocalLibratamentumColors

@Composable
fun BookScreen(
    store: LibratamentumStore,
    bookId: String,
    onBack: () -> Unit,
    onOpenChapter: (String) -> Unit,
) {
    val data by store.state.collectAsStateWithLifecycle()
    val colors = LocalLibratamentumColors.current
    val book = data.books.firstOrNull { it.id == bookId }
    var showAddChapter by remember { mutableStateOf(false) }
    var showAddVolume by remember { mutableStateOf(false) }
    var deleteBook by remember { mutableStateOf(false) }
    // Urungkan hapus: pesan + aksi yang dijalankan bila tombolnya diketuk.
    val snackbar = remember { SnackbarHostState() }
    var undoMessage by remember { mutableStateOf("") }
    var pendingUndo by remember { mutableStateOf<(() -> Unit)?>(null) }
    var deleteVolume by remember { mutableStateOf<String?>(null) }
    var deleteChapter by remember { mutableStateOf<Chapter?>(null) }
    var moveChapter by remember { mutableStateOf<Chapter?>(null) }
    var moveToBook by remember { mutableStateOf<Chapter?>(null) }
    var renameVolume by remember { mutableStateOf<Volume?>(null) }
    var showExport by remember { mutableStateOf(false) }
    var editAuthor by remember { mutableStateOf(false) }
    // Gambar yang sedang diatur potongannya sebelum disimpan sebagai sampul.
    var cropBytes by remember { mutableStateOf<ByteArray?>(null) }

    val context = LocalContext.current
    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
        if (bytes == null) {
            Toast.makeText(context, "Gambar tidak bisa dibaca.", Toast.LENGTH_LONG).show()
        } else {
            cropBytes = bytes
        }
    }

    if (book == null) {
        Scaffold(
            containerColor = colors.bg,
            topBar = { LibratamentumTopBar("Buku", onBack = onBack) },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).padding(20.dp)) {
                EmptyPanel(
                    title = "Buku tidak ditemukan",
                    body = "Buku ini mungkin sudah dihapus dari perangkat.",
                    actionLabel = "Kembali ke pustaka",
                    onAction = onBack,
                )
            }
        }
        return
    }

    val chapters = data.chapters
        .filter { it.bookId == book.id && it.deletedAt == null }
        .sortedBy { it.order }

    BookContent(
        store = store,
        book = book,
        chapters = chapters,
        onBack = onBack,
        onOpenChapter = onOpenChapter,
        onAddChapter = { showAddChapter = true },
        onEditAuthor = { editAuthor = true },
        onAddVolume = { showAddVolume = true },
        onPickCover = {
            imagePicker.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        },
        onAdjustCover = {
            val source = store.coverSource(book.id)
            if (source == null) {
                Toast.makeText(context, "Gambar sampul tidak terbaca.", Toast.LENGTH_LONG).show()
            } else {
                cropBytes = source
            }
        },
        onRemoveCover = { store.removeBookCover(book.id) },
        onExport = {
            ExportCoverStore.load(context, book, store.authorFor(book))
            showExport = true
        },
        onDeleteBook = { deleteBook = true },
        snackbar = snackbar,
        undoMessage = undoMessage,
        onUndo = { pendingUndo?.invoke() },
        onRenameVolume = { renameVolume = it },
        onDeleteVolume = { deleteVolume = it },
        onDeleteChapter = { deleteChapter = it },
        onMoveChapter = { moveChapter = it },
        onMoveBook = { moveToBook = it },
    )

    if (showExport) {
        ExportSheet(
            // Gambar sampul sudah dibaca saat menu ekspor ditekan.
            document = BookExport.book(book, data.chapters),
            store = store,
            onDismiss = {
                showExport = false
                ExportCoverStore.clear()
            },
        )
    }

    val pendingCrop = cropBytes
    if (pendingCrop != null) {
        CoverCropDialog(
            image = pendingCrop,
            onCancel = { cropBytes = null },
            onConfirm = { cropped ->
                cropBytes = null
                val saved = store.setBookCover(book.id, cropped, pendingCrop)
                Toast.makeText(
                    context,
                    if (saved) "Sampul dipasang." else "Sampul tidak bisa disimpan.",
                    Toast.LENGTH_SHORT,
                ).show()
            },
        )
    }

    if (showAddChapter) {
        AddChapterDialog(
            volumes = book.volumes,
            onDismiss = { showAddChapter = false },
            onSubmit = { title, volumeId ->
                val id = store.createChapter(book.id, volumeId, title)
                showAddChapter = false
                onOpenChapter(id)
            },
        )
    }

    if (showAddVolume) {
        AddVolumeDialog(
            onDismiss = { showAddVolume = false },
            onSubmit = { title ->
                store.addVolume(book.id, title)
                showAddVolume = false
            },
        )
    }

    if (editAuthor) {
        AuthorDialog(
            initial = book.author,
            placeholder = store.authorFor(book),
            onDismiss = { editAuthor = false },
            onAuthorChange = { author ->
                store.updateBook(book.id, book.title, book.tags, book.cover, author)
            },
        )
    }

    if (deleteBook) {
        ConfirmDialog(
            title = "Hapus “${book.title}”?",
            message = "Seluruh bab dan riwayat di buku ini akan hilang permanen dari perangkat.",
            confirmLabel = "Hapus buku",
            destructive = true,
            onDismiss = { deleteBook = false },
            onConfirm = {
                val backup = store.state.value
                store.deleteBook(book.id)
                deleteBook = false
                undoMessage = "Buku “${book.title}” dihapus."
                pendingUndo = { store.restoreBookSnapshot(backup) }
                onBack()
            },
        )
    }

    deleteVolume?.let { volumeId ->
        val volume = book.volumes.firstOrNull { it.id == volumeId }
        ConfirmDialog(
            title = "Hapus bagian?",
            message = "Bab di dalam “${volume?.title ?: "bagian ini"}” tidak dihapus; mereka dipindahkan ke Tanpa bagian.",
            confirmLabel = "Hapus bagian",
            destructive = true,
            onDismiss = { deleteVolume = null },
            onConfirm = {
                store.deleteVolume(book.id, volumeId)
                deleteVolume = null
            },
        )
    }

    deleteChapter?.let { chapter ->
        ConfirmDialog(
            title = "Pindahkan ke sampah?",
            message = "“${chapter.title}” bisa dipulihkan dari Sampah di Setelan.",
            confirmLabel = "Pindahkan",
            destructive = true,
            onDismiss = { deleteChapter = null },
            onConfirm = {
                store.deleteChapter(chapter.id)
                deleteChapter = null
                undoMessage = "“${chapter.title}” dipindah ke sampah."
                pendingUndo = { store.restoreChapter(chapter.id) }
            },
        )
    }

    moveChapter?.let { chapter ->
        MoveChapterDialog(
            volumes = book.volumes,
            currentVolumeId = chapter.volumeId,
            onDismiss = { moveChapter = null },
            onSubmit = { volumeId ->
                store.moveChapter(chapter.id, volumeId)
                moveChapter = null
            },
        )
    }

    moveToBook?.let { chapter ->
        MoveToBookDialog(
            books = data.books,
            currentBookId = book.id,
            onDismiss = { moveToBook = null },
            onSubmit = { bookId, volumeId ->
                store.moveChapterToBook(chapter.id, bookId, volumeId)
                moveToBook = null
            },
        )
    }

    renameVolume?.let { volume ->
        RenameVolumeDialog(
            initial = volume.title,
            onDismiss = { renameVolume = null },
            onSubmit = { title ->
                store.renameVolume(book.id, volume.id, title)
                renameVolume = null
            },
        )
    }
}

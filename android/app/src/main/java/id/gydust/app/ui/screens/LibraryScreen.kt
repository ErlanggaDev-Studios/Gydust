package id.gydust.app.ui.screens

// Layar pustaka Gydust: state layar, pemilih sampul, dan pemanggilan dialog buku.

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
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
import id.gydust.app.data.Book
import id.gydust.app.data.GydustStore
import id.gydust.app.export.BookExport
import id.gydust.app.export.ExportCoverStore
import id.gydust.app.sync.SyncManager
import id.gydust.app.ui.components.ConfirmDialog
import id.gydust.app.ui.components.CoverCropDialog
import id.gydust.app.ui.components.ExportSheet
import id.gydust.app.ui.components.IconAction
import id.gydust.app.ui.components.ImportDialog
import id.gydust.app.ui.components.GydustTopBar
import id.gydust.app.ui.components.UndoSnackbar
import id.gydust.app.ui.components.rememberEntranceGate
import id.gydust.app.ui.components.rememberMotionEnabled
import id.gydust.app.ui.theme.LocalGydustColors

@Composable
fun LibraryScreen(
    store: GydustStore,
    onOpenBook: (String) -> Unit,
    onOpenChapter: (String) -> Unit,
    onSearch: () -> Unit,
    onStats: () -> Unit,
    onSettings: () -> Unit,
) {
    val data by store.state.collectAsStateWithLifecycle()
    val colors = LocalGydustColors.current
    val motion = rememberMotionEnabled()
    val entrance = rememberEntranceGate(motion, maxIndex = 5, durationMillis = 320, staggerMillis = 16, tailMillis = 60)
    var showCreate by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Book?>(null) }
    var deleting by remember { mutableStateOf<Book?>(null) }
    // Urungkan hapus buku: pesan + aksi yang dijalankan bila tombolnya diketuk.
    val snackbar = remember { SnackbarHostState() }
    var undoMessage by remember { mutableStateOf("") }
    var pendingUndo by remember { mutableStateOf<(() -> Unit)?>(null) }
    var exporting by remember { mutableStateOf<Book?>(null) }
    // Buku dan gambar yang sedang diatur potongannya sebelum disimpan sebagai sampul.
    var cropTarget by remember { mutableStateOf<Book?>(null) }
    var cropBytes by remember { mutableStateOf<ByteArray?>(null) }

    val activeBooks = data.books.filter { it.deletedAt == null }
    val activeBookIds = activeBooks.map { it.id }.toSet()
    val lastChapter = data.settings.lastDocId?.let { id ->
        data.chapters.firstOrNull { it.id == id && it.deletedAt == null && it.bookId in activeBookIds }
    }
    val lastBook = lastChapter?.let { chapter ->
        activeBooks.firstOrNull { it.id == chapter.bookId }
    }

    val context = LocalContext.current
    val backupPrefs = remember { context.getSharedPreferences("libratamentum-backup", Context.MODE_PRIVATE) }
    var backupDismissed by remember { mutableStateOf(backupPrefs.getBoolean("reminderDismissed", false)) }
    var backupText by remember { mutableStateOf("") }
    val backupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(backupText.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                store.updateSettings { it.copy(lastBackupAt = System.currentTimeMillis()) }
                Toast.makeText(context, "Cadangan tersimpan.", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, "Gagal menyimpan cadangan.", Toast.LENGTH_LONG).show()
            }
        }
    }

    val lastBackupAt = data.settings.lastBackupAt
    val backupOverdue = lastBackupAt == 0L ||
        System.currentTimeMillis() - lastBackupAt >= BACKUP_REMINDER_DAYS * DAY_MILLIS
    val driveConnected = data.settings.sync.enabled &&
        data.settings.sync.provider == "drive" &&
        SyncManager.hasGoogleAccount(context)
    val showBackupReminder = backupOverdue && !backupDismissed && !driveConnected

    fun backupNow() {
        if (data.settings.backupFolder.isNotBlank() && store.backupFresh()) {
            Toast.makeText(context, "Cadangan diperbarui di folder pilihan.", Toast.LENGTH_SHORT).show()
        } else if (data.settings.backupFolder.isNotBlank()) {
            Toast.makeText(
                context,
                store.backupFailure().ifBlank { "Cadangan gagal ditulis." },
                Toast.LENGTH_LONG,
            ).show()
        } else {
            backupText = store.exportBackupJson()
            backupLauncher.launch("libratamentum-cadangan.json")
        }
    }

    var coverTarget by remember { mutableStateOf<Book?>(null) }
    // Gambar sampul yang dipilih dari dialog buku baru, menunggu disimpan bersama buku.
    var draftCover by remember { mutableStateOf<ByteArray?>(null) }
    var draftSource by remember { mutableStateOf<ByteArray?>(null) }
    var draftCropping by remember { mutableStateOf(false) }
    // true bila pemilih galeri dibuka untuk buku yang belum disimpan.
    var draftPicking by remember { mutableStateOf(false) }
    val coverPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val target = coverTarget
        coverTarget = null
        val forDraft = draftPicking
        draftPicking = false
        if (uri == null) return@rememberLauncherForActivityResult
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
        if (bytes == null) {
            Toast.makeText(context, "Gambar tidak bisa dibaca.", Toast.LENGTH_LONG).show()
        } else if (forDraft) {
            draftSource = bytes
            draftCropping = true
        } else if (target != null) {
            cropTarget = target
            cropBytes = bytes
        }
    }

    Scaffold(
        containerColor = colors.bg,
        snackbarHost = {
            UndoSnackbar(
                host = snackbar,
                message = undoMessage,
                onUndo = { pendingUndo?.invoke() },
            )
        },
        topBar = {
            GydustTopBar(
                title = "Gydust",
                subtitle = "Pustaka",
                actions = {
                    IconAction(Icons.Default.FileUpload, "Impor buku") { importing = true }
                    IconAction(Icons.Default.Search, "Cari", onClick = onSearch)
                    IconAction(Icons.Default.BarChart, "Statistik", onClick = onStats)
                    IconAction(Icons.Default.Settings, "Setelan", onClick = onSettings)
                    IconAction(Icons.Default.Add, "Buku baru") { showCreate = true }
                },
            )
        },
    ) { padding ->
        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().padding(padding)) {
            LibraryList(
                data = data,
                entrance = entrance,
                lastChapter = lastChapter,
                lastBook = lastBook,
                lastBackupAt = lastBackupAt,
                showBackupCard = showBackupReminder,
                onBackup = { backupNow() },
                onDismissBackup = {
                    backupDismissed = true
                    backupPrefs.edit().putBoolean("reminderDismissed", true).apply()
                },
                onOpenBook = onOpenBook,
                onOpenChapter = onOpenChapter,
                onCreateBook = { showCreate = true },
                onEditBook = { editing = it },
                onCoverBook = { book ->
                    coverTarget = book
                    coverPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onAdjustCover = { book ->
                    val source = store.coverSource(book.id)
                    if (source == null) {
                        Toast.makeText(context, "Gambar sampul tidak terbaca.", Toast.LENGTH_LONG).show()
                    } else {
                        cropTarget = book
                        cropBytes = source
                    }
                },
                onRemoveCover = { store.removeBookCover(it.id) },
                onExportBook = { book ->
                    ExportCoverStore.load(context, book, store.authorFor(book))
                    exporting = book
                },
                onDeleteBook = { deleting = it },
            )
        }
    }

    val pendingCrop = cropBytes
    val cropBook = cropTarget
    if (pendingCrop != null && cropBook != null) {
        CoverCropDialog(
            image = pendingCrop,
            onCancel = {
                cropTarget = null
                cropBytes = null
            },
            onConfirm = { cropped ->
                cropTarget = null
                cropBytes = null
                val saved = store.setBookCover(cropBook.id, cropped, pendingCrop)
                Toast.makeText(
                    context,
                    if (saved) "Sampul dipasang." else "Sampul tidak bisa disimpan.",
                    Toast.LENGTH_SHORT,
                ).show()
            },
        )
    }

    exporting?.let { book ->
        ExportSheet(
            document = BookExport.book(book, data.chapters),
            store = store,
            onDismiss = {
                exporting = null
                ExportCoverStore.clear()
            },
        )
    }

    if (importing) {
        ImportDialog(
            store = store,
            onDismiss = { importing = false },
            onOpenBook = onOpenBook,
        )
    }

    if (showCreate || editing != null) {
        // Ejaan pertama yang tersimpan dipakai sebagai ejaan resmi tag.
        val knownTags = activeBooks
            .flatMap { it.tags }
            .distinctBy { it.lowercase() }
            .take(12)
        BookEditorDialog(
            initial = editing,
            knownTags = knownTags,
            onDismiss = {
                showCreate = false
                editing = null
            },
            defaultAuthor = data.settings.profile.penName,
            cover = draftCover,
            onPickCover = {
                draftPicking = true
                coverPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onClearCover = {
                draftCover = null
                draftSource = null
            },
            onSubmit = { title, author, tags, cover ->
                val saved = draftCover
                val source = draftSource
                draftCover = null
                draftSource = null
                if (editing == null) {
                    val id = store.createBook(title, tags, cover)
                    store.updateBook(id, title, tags, cover, author)
                    if (saved != null) store.setBookCover(id, saved, source)
                    showCreate = false
                    onOpenBook(id)
                } else {
                    store.updateBook(editing!!.id, title, tags, cover, author)
                    if (saved != null) store.setBookCover(editing!!.id, saved, source)
                    editing = null
                }
            },
        )
    }

    val draftImage = draftSource ?: draftCover
    if (draftCropping && draftImage != null) {
        CoverCropDialog(
            image = draftImage,
            onCancel = { draftCropping = false },
            onConfirm = { cropped ->
                draftCover = cropped
                draftCropping = false
            },
        )
    }

    deleting?.let { book ->
        ConfirmDialog(
            title = "Hapus “${book.title}”?",
            message = "Buku beserta bab dan riwayatnya akan dipindahkan ke Sampah. Kamu bisa memulihkannya nanti.",
            confirmLabel = "Hapus buku",
            destructive = true,
            onDismiss = { deleting = null },
            onConfirm = {
                store.deleteBook(book.id)
                deleting = null
                undoMessage = "Buku “${book.title}” dipindahkan ke Sampah."
                pendingUndo = { store.restoreBook(book.id) }
            },
        )
    }
}

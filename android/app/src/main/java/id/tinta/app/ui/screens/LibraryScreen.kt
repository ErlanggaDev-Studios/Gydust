package id.tinta.app.ui.screens

import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HideImage
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.tinta.app.data.Book
import id.tinta.app.data.TintaStore
import id.tinta.app.export.BookExport
import id.tinta.app.export.ExportCoverStore
import id.tinta.app.ui.components.BookCover
import id.tinta.app.ui.components.ConfirmDialog
import id.tinta.app.ui.components.CoverCropDialog
import id.tinta.app.ui.components.EmptyPanel
import androidx.compose.animation.core.Spring
import id.tinta.app.ui.components.EntranceFrom
import id.tinta.app.ui.components.ExportSheet
import id.tinta.app.ui.components.IconAction
import id.tinta.app.ui.components.PrimaryButton
import id.tinta.app.ui.components.ShakeBox
import id.tinta.app.ui.components.TagPill
import id.tinta.app.ui.components.TintaTextField
import id.tinta.app.ui.components.TintaEaseSoft
import id.tinta.app.ui.components.TintaEaseStandard
import id.tinta.app.ui.components.TintaTopBar
import id.tinta.app.ui.components.UndoSnackbar
import id.tinta.app.ui.components.dialogEntrance
import id.tinta.app.ui.components.coverMenuLabel
import id.tinta.app.ui.components.entrance
import id.tinta.app.ui.components.rememberEntranceGate
import id.tinta.app.ui.components.rememberMotionEnabled
import id.tinta.app.ui.theme.CoverGradients
import id.tinta.app.ui.theme.LocalTintaColors
import id.tinta.app.util.Text

@Composable
fun LibraryScreen(
    store: TintaStore,
    onOpenBook: (String) -> Unit,
    onOpenChapter: (String) -> Unit,
    onSearch: () -> Unit,
    onStats: () -> Unit,
    onSettings: () -> Unit,
) {
    val data by store.state.collectAsStateWithLifecycle()
    val colors = LocalTintaColors.current
    val motion = rememberMotionEnabled()
    val entrance = rememberEntranceGate(motion, maxIndex = 5, durationMillis = 320, staggerMillis = 16, tailMillis = 60)
    var showCreate by remember { mutableStateOf(false) }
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

    val lastChapter = data.settings.lastDocId?.let { id ->
        data.chapters.firstOrNull { it.id == id && it.deletedAt == null }
    }
    val lastBook = lastChapter?.let { chapter ->
        data.books.firstOrNull { it.id == chapter.bookId }
    }

    val context = LocalContext.current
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
            backupText = store.exportJson()
            backupLauncher.launch("tinta-cadangan.json")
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
            TintaTopBar(
                title = "Tinta",
                subtitle = "Pustaka",
                actions = {
                    IconAction(Icons.Default.Search, "Cari", onClick = onSearch)
                    IconAction(Icons.Default.BarChart, "Statistik", onClick = onStats)
                    IconAction(Icons.Default.Settings, "Setelan", onClick = onSettings)
                    IconAction(Icons.Default.Add, "Buku baru") { showCreate = true }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (backupOverdue) {
                item {
                    Box(
                        Modifier.entrance(
                            play = entrance,
                            index = 0,
                            from = EntranceFrom.TOP,
                            distance = 14.dp,
                            staggerMillis = 16,
                            maxIndex = 5,
                            springDamping = 0.86f,
                            springStiffness = Spring.StiffnessMediumLow,
                        ),
                    ) {
                        BackupReminderCard(
                            lastBackupAt = lastBackupAt,
                            onBackup = { backupNow() },
                        )
                    }
                }
            }

            if (lastChapter != null && lastBook != null) {
                item {
                    Box(
                        Modifier.entrance(
                            play = entrance,
                            index = 1,
                            from = EntranceFrom.TOP,
                            distance = 14.dp,
                            staggerMillis = 16,
                            maxIndex = 5,
                            springDamping = 0.86f,
                            springStiffness = Spring.StiffnessMediumLow,
                        ),
                    ) {
                        ResumeCard(
                            book = lastBook,
                            chapterTitle = if (lastChapter.title.isBlank()) "Tanpa judul" else lastChapter.title,
                            updated = Text.relative(lastChapter.updatedAt),
                            onClick = { onOpenChapter(lastChapter.id) },
                        )
                    }
                }
            }

            item {
                Box(
                    Modifier.entrance(
                        play = entrance,
                        index = 2,
                        from = EntranceFrom.START,
                        distance = 8.dp,
                        durationMillis = 220,
                        staggerMillis = 16,
                        maxIndex = 5,
                        easing = TintaEaseStandard,
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Rak buku", style = MaterialTheme.typography.headlineSmall, color = colors.ink)
                        Text("${data.books.size} buku", style = MaterialTheme.typography.labelSmall, color = colors.muted)
                    }
                }
            }

            if (data.books.isEmpty()) {
                item {
                    Box(
                        Modifier.entrance(
                            play = entrance,
                            index = 3,
                            from = EntranceFrom.TOP,
                            distance = 16.dp,
                            staggerMillis = 16,
                            maxIndex = 5,
                            springDamping = 0.88f,
                            springStiffness = Spring.StiffnessMedium,
                        ),
                    ) {
                        EmptyPanel(
                            title = "Rakmu masih kosong",
                            body = "Mulai satu buku. Tidak perlu judul yang sempurna — judul bisa diubah kapan saja.",
                            actionLabel = "Buat buku pertama",
                            onAction = { showCreate = true },
                        )
                    }
                }
            } else {
                itemsIndexed(data.books, key = { _, book -> book.id }) { index, book ->
                    val chapters = data.chapters.filter { it.bookId == book.id && it.deletedAt == null }
                    Box(
                        Modifier.entrance(
                            play = entrance,
                            index = index + 3,
                            from = EntranceFrom.TOP,
                            distance = 14.dp,
                            staggerMillis = 16,
                            maxIndex = 5,
                            springDamping = 0.86f,
                            springStiffness = Spring.StiffnessMediumLow,
                        ),
                    ) {
                        BookRow(
                            book = book,
                            author = store.authorFor(book),
                            chapterCount = chapters.size,
                            wordCount = chapters.sumOf { Text.wordCount(it.body) },
                            onClick = { onOpenBook(book.id) },
                            onEdit = { editing = book },
                            onCover = {
                                coverTarget = book
                                coverPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onAdjustCover = {
                                val source = store.coverSource(book.id)
                                if (source == null) {
                                    Toast.makeText(context, "Gambar sampul tidak terbaca.", Toast.LENGTH_LONG).show()
                                } else {
                                    cropTarget = book
                                    cropBytes = source
                                }
                            },
                            onRemoveCover = { store.removeBookCover(book.id) },
                            onExport = {
                                ExportCoverStore.load(context, book, store.authorFor(book))
                                exporting = book
                            },
                            onDelete = { deleting = book },
                        )
                    }
                }
            }

            item {
                Box(
                    Modifier
                        .entrance(
                            play = entrance,
                            index = data.books.size + 3,
                            from = EntranceFrom.BOTTOM,
                            distance = 10.dp,
                            durationMillis = 220,
                            staggerMillis = 16,
                            maxIndex = 5,
                            easing = TintaEaseSoft,
                        )
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.accentSoft)
                        .padding(16.dp)
                ) {
                    Column {
                        Text(
                            "Semua terbuka",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.accent,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Tidak ada akun, iklan, atau versi Pro. Datamu tinggal di perangkat ini.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.muted,
                        )
                    }
                }
            }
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

    if (showCreate || editing != null) {
                // Ejaan pertama yang tersimpan dipakai sebagai ejaan resmi tag.
        // Ejaan pertama yang tersimpan dipakai sebagai ejaan resmi tag.
        val knownTags = data.books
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
            message = "Seluruh bab dan riwayat di dalam buku ini akan dihapus permanen dari perangkat. Tindakan ini tidak bisa dibatalkan.",
            confirmLabel = "Hapus buku",
            destructive = true,
            onDismiss = { deleting = null },
            onConfirm = {
                val backup = store.state.value
                store.deleteBook(book.id)
                deleting = null
                undoMessage = "Buku “${book.title}” dihapus."
                pendingUndo = { store.restoreBookSnapshot(backup) }
            },
        )
    }
}

private const val BACKUP_REMINDER_DAYS = 5L
private const val DAY_MILLIS = 24L * 60L * 60L * 1000L

@Composable
private fun BackupReminderCard(lastBackupAt: Long, onBackup: () -> Unit) {
    val colors = LocalTintaColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.accentSoft)
            .padding(16.dp)
    ) {
        Text(
            "Cadangkan tulisanmu",
            style = MaterialTheme.typography.titleMedium,
            color = colors.accent,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            if (lastBackupAt == 0L) {
                "Belum pernah ada cadangan. Satu berkas cadangan menyelamatkan seluruh tulisan " +
                    "bila aplikasi di-uninstall atau data aplikasi dibersihkan."
            } else {
                "Cadangan terakhir: ${Text.relative(lastBackupAt)}. Sudah lebih dari " +
                    "$BACKUP_REMINDER_DAYS hari. Simpan cadangan lagi sekarang."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = colors.muted,
        )
        Spacer(Modifier.height(12.dp))
        PrimaryButton(
            text = "Cadangkan sekarang",
            onClick = onBackup,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ResumeCard(book: Book, chapterTitle: String, updated: String, onClick: () -> Unit) {
    val colors = LocalTintaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BookCover(book, Modifier.width(45.dp).height(60.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "LANJUTKAN",
                style = MaterialTheme.typography.labelSmall,
                color = colors.accent,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                chapterTitle,
                style = MaterialTheme.typography.titleMedium,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${book.title} · $updated",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(Icons.Default.ArrowForward, contentDescription = null, tint = colors.accent)
    }
}

@Composable
private fun BookRow(
    book: Book,
    author: String,
    chapterCount: Int,
    wordCount: Int,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onCover: () -> Unit,
    onAdjustCover: () -> Unit,
    onRemoveCover: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = LocalTintaColors.current
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surface)
            .clickable(onClick = onClick)
            .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BookCover(book, Modifier.width(46.dp).height(62.dp))
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(
                book.title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                author,
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (book.tags.isNotEmpty()) {
                Spacer(Modifier.height(5.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    book.tags.take(3).forEach { TagPill(it) }
                }
            }
            Spacer(Modifier.height(5.dp))
            Text(
                "$chapterCount bab · $wordCount kata",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = "Menu buku", tint = colors.muted)
            }
            DropdownMenu(
                expanded = menu,
                onDismissRequest = { menu = false },
                containerColor = colors.surface,
            ) {
                DropdownMenuItem(
                    text = { Text("Ubah buku", color = colors.ink) },
                    leadingIcon = { Icon(Icons.Default.Edit, null, tint = colors.muted) },
                    onClick = {
                        menu = false
                        onEdit()
                    },
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            coverMenuLabel(book.coverImage.isNotBlank()),
                            color = colors.ink,
                        )
                    },
                    leadingIcon = { Icon(Icons.Default.Image, null, tint = colors.muted) },
                    onClick = {
                        menu = false
                        onCover()
                    },
                )
                if (book.coverImage.isNotBlank()) {
                    DropdownMenuItem(
                        text = { Text("Atur potongan sampul…", color = colors.ink) },
                        leadingIcon = { Icon(Icons.Default.Crop, null, tint = colors.muted) },
                        onClick = {
                            menu = false
                            onAdjustCover()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Hapus gambar sampul", color = colors.ink) },
                        leadingIcon = { Icon(Icons.Default.HideImage, null, tint = colors.muted) },
                        onClick = {
                            menu = false
                            onRemoveCover()
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Ekspor buku…", color = colors.ink) },
                    leadingIcon = { Icon(Icons.Default.IosShare, null, tint = colors.muted) },
                    onClick = {
                        menu = false
                        onExport()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Hapus buku", color = colors.danger) },
                    leadingIcon = { Icon(Icons.Default.Delete, null, tint = colors.danger) },
                    onClick = {
                        menu = false
                        onDelete()
                    },
                )
            }
        }
    }
}

@Composable
private fun BookEditorDialog(
    initial: Book?,
    knownTags: List<String>,
    defaultAuthor: String,
    cover: ByteArray?,
    onPickCover: () -> Unit,
    onClearCover: () -> Unit,
    onDismiss: () -> Unit,
    onSubmit: (String, String, List<String>, Int) -> Unit,
) {
    val colors = LocalTintaColors.current
    var title by remember(initial?.id) { mutableStateOf(initial?.title.orEmpty()) }
    var author by remember(initial?.id) { mutableStateOf(initial?.author.orEmpty()) }
    var tags by remember(initial?.id) { mutableStateOf(initial?.tags?.joinToString(", ").orEmpty()) }
    // Warna sampul (indeks gradien). Gambar sampul ada di parameter [cover].
    var coverIndex by remember(initial?.id) { mutableIntStateOf(initial?.cover ?: 0) }
    val titleFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { titleFocus.requestFocus() } }
    // Dinaikkan tiap kali Simpan ditekan dengan judul kosong, untuk memicu getaran.
    var shake by remember { mutableIntStateOf(0) }
    val typedTags = remember(tags) { parseTags(tags) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.dialogEntrance(),
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        textContentColor = colors.muted,
        title = {
            Text(
                if (initial == null) "Buku baru" else "Ubah buku",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column {
                ShakeBox(shake = shake) {
                    TintaTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = "Judul buku",
                        placeholder = "",
                        clearable = true,
                        modifier = Modifier.focusRequester(titleFocus),
                    )
                }
                if (shake > 0 && title.isBlank()) {
                    Text(
                        "Judul belum diisi.",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                    )
                    Spacer(Modifier.height(6.dp))
                }
                if (defaultAuthor.isNotBlank()) {
                    Text(
                        "Penulis: $defaultAuthor (dari Setelan)",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                // Nama pena di Setelan dipakai langsung. Kolom penulis hanya muncul
                // bila profil belum diisi, atau bila buku sudah punya nama sendiri.
                val askAuthor = defaultAuthor.isBlank() ||
                    initial == null || initial.author.isNotBlank()
                if (askAuthor) {
                    TintaTextField(
                        value = author,
                        onValueChange = { author = it },
                        label = "Penulis",
                        placeholder = "Tanpa penulis",
                    )
                    Spacer(Modifier.height(10.dp))
                }
                Spacer(Modifier.height(10.dp))
                TintaTextField(
                    value = tags,
                    clearable = true,
                    // Samakan ejaan tag yang diketik dengan tag lama, agar tidak ada "Fiksi" dan "fiksi".
                    onValueChange = { raw ->
                        tags = raw.split(",").joinToString(", ") { part ->
                            val trimmed = part.trimStart()
                            knownTags.firstOrNull {
                                it.length == trimmed.length && it.equals(trimmed, ignoreCase = true)
                            } ?: part
                        }
                    },
                    label = "Tag (pisahkan dengan koma)",
                    placeholder = "",
                )
                Text(
                    "Spasi ganda dan tag kembar dirapikan otomatis. Maksimal enam tag.",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                )
                if (knownTags.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Tag yang pernah dipakai", style = MaterialTheme.typography.labelSmall, color = colors.muted)
                    Spacer(Modifier.height(5.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        knownTags.forEach { tag ->
                            // Ketuk: nyalakan. Ketuk lagi: matikan. Huruf besar/kecil tidak dibedakan.
                            val on = typedTags.any { it.equals(tag, ignoreCase = true) }
                            Box(
                                Modifier.clickable {
                                    tags = if (on) {
                                        typedTags.filterNot { it.equals(tag, ignoreCase = true) }
                                            .joinToString(", ")
                                    } else {
                                        (typedTags + tag).joinToString(", ")
                                    }
                                },
                            ) {
                                TagPill(tag, selected = on)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Gambar sampul", style = MaterialTheme.typography.labelLarge, color = colors.ink)
                    if (cover != null) {
                        TextButton(onClick = onClearCover) {
                            Text("Hapus gambar", color = colors.muted)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                CoverPickRow(cover = cover, onPick = onPickCover)
                Spacer(Modifier.height(16.dp))
                Text("Warna sampul", style = MaterialTheme.typography.labelLarge, color = colors.ink)
                Spacer(Modifier.height(9.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CoverGradients.forEachIndexed { index, gradient ->
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(gradient))
                                .then(
                                    if (coverIndex == index) Modifier.border(2.dp, colors.accent, CircleShape)
                                    else Modifier
                                )
                                .clickable { coverIndex = index },
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "Judul dan sampul hanya untukmu. Tidak ada data yang dikirim keluar.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
            }
        },
        confirmButton = {
            // Tombol tetap bisa diketuk saat judul kosong, supaya kolom judul bergetar
            // dan pengguna tahu apa yang kurang. Tombol tampil redup.
            TextButton(
                onClick = {
                    if (title.isBlank()) {
                        shake += 1
                    } else {
                        onSubmit(title, author, parseTags(tags), coverIndex)
                    }
                },
                colors = ButtonDefaults.textButtonColors(
                    contentColor = if (title.isNotBlank()) colors.accent else colors.muted.copy(alpha = 0.4f),
                    disabledContentColor = colors.muted.copy(alpha = 0.4f),
                ),
            ) {
                Text("Simpan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal", color = colors.muted) }
        },
    )
}

/** Pilih gambar sampul dari galeri, atau ganti dan hapus bila sudah ada. */
@Composable
private fun CoverPickRow(cover: ByteArray?, onPick: () -> Unit) {
    val colors = LocalTintaColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onPick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val image = remember(cover) { cover?.let { decodeCover(it) } }
        Box(
            Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.bg),
            contentAlignment = Alignment.Center,
        ) {
            if (image != null) {
                Image(
                    bitmap = image,
                    contentDescription = "Gambar sampul",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Default.AddPhotoAlternate,
                    contentDescription = null,
                    tint = colors.muted,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            if (cover == null) "Pilih dari galeri" else "Ganti sampul",
            style = MaterialTheme.typography.bodyLarge,
            color = colors.ink,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Baca gambar untuk pratinjau kecil. Gagal baca tidak menghentikan dialog. */
private fun decodeCover(bytes: ByteArray): ImageBitmap? =
    runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()

/** Rapikan tag: buang spasi pinggir dan entri kosong, satukan yang kembar. */
private fun parseTags(raw: String): List<String> =
    raw.split(",")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinctBy { it.lowercase() }
        .take(6)

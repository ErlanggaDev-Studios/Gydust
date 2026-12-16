package id.tinta.app.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HideImage
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.tinta.app.data.Book
import id.tinta.app.data.Chapter
import id.tinta.app.data.Volume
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
import id.tinta.app.ui.components.TagPill
import id.tinta.app.ui.components.TintaEaseSoft
import id.tinta.app.ui.components.TintaEaseStandard
import id.tinta.app.ui.components.TintaTextField
import id.tinta.app.ui.components.TintaTopBar
import id.tinta.app.ui.components.UndoSnackbar
import id.tinta.app.ui.components.coverMenuLabel
import id.tinta.app.ui.components.dialogEntrance
import id.tinta.app.ui.components.entrance
import id.tinta.app.ui.components.rememberEntranceGate
import id.tinta.app.ui.components.rememberMotionEnabled
import id.tinta.app.ui.theme.LocalTintaColors
import id.tinta.app.util.Text

@Composable
fun BookScreen(
    store: TintaStore,
    bookId: String,
    onBack: () -> Unit,
    onOpenChapter: (String) -> Unit,
) {
    val data by store.state.collectAsStateWithLifecycle()
    val colors = LocalTintaColors.current
    val motion = rememberMotionEnabled()
    val entrance = rememberEntranceGate(motion, maxIndex = 5, durationMillis = 260, staggerMillis = 12, delayMillis = 20, tailMillis = 60)
    val book = data.books.firstOrNull { it.id == bookId }
    var showAddChapter by remember { mutableStateOf(false) }
    var showAddVolume by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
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
            topBar = { TintaTopBar("Buku", onBack = onBack) },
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
    val entries = structureEntries(book, chapters)
    fun volumeKey(chapter: Chapter): String? =
        chapter.volumeId?.takeIf { id -> book.volumes.any { volume -> volume.id == id } }

    // Tukar posisi dengan tetangga di bagian yang sama, lalu simpan urutan seluruh buku.
    fun shiftChapter(chapter: Chapter, delta: Int, group: List<Chapter>) {
        val local = group.indexOfFirst { it.id == chapter.id }
        val neighbour = group.getOrNull(local + delta) ?: return
        val ids = chapters.map { it.id }.toMutableList()
        val from = ids.indexOf(chapter.id)
        val to = ids.indexOf(neighbour.id)
        if (from < 0 || to < 0) return
        ids[from] = neighbour.id
        ids[to] = chapter.id
        store.reorderChapters(book.id, ids)
    }

    fun shiftVolume(volumeId: String, delta: Int) {
        val ids = book.volumes.map { it.id }.toMutableList()
        val index = ids.indexOf(volumeId)
        val target = index + delta
        if (index < 0 || target !in ids.indices) return
        val moved = ids[index]
        ids[index] = ids[target]
        ids[target] = moved
        store.reorderVolumes(book.id, ids)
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
                title = book.title,
                subtitle = "${chapters.size} bab · ${chapters.sumOf { Text.wordCount(it.body) }} kata",
                onBack = onBack,
                actions = {
                    IconAction(Icons.Default.Add, "Bab baru") { showAddChapter = true }
                    Box {
                        IconAction(Icons.Default.MoreVert, "Menu buku") { showMenu = true }
                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false },
                            containerColor = colors.surface,
                        ) {
                            DropdownMenuItem(
                                text = { Text("Ubah penulis buku…", color = colors.ink) },
                                leadingIcon = { Icon(Icons.Default.Person, null, tint = colors.muted) },
                                onClick = {
                                    showMenu = false
                                    editAuthor = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Tambah bagian", color = colors.ink) },
                                onClick = {
                                    showMenu = false
                                    showAddVolume = true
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
                                    showMenu = false
                                    imagePicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                            )
                            if (book.coverImage.isNotBlank()) {
                                DropdownMenuItem(
                                    text = { Text("Atur potongan sampul…", color = colors.ink) },
                                    leadingIcon = { Icon(Icons.Default.Crop, null, tint = colors.muted) },
                                    onClick = {
                                        showMenu = false
                                        val source = store.coverSource(book.id)
                                        if (source == null) {
                                            Toast.makeText(context, "Gambar sampul tidak terbaca.", Toast.LENGTH_LONG).show()
                                        } else {
                                            cropBytes = source
                                        }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Hapus gambar sampul", color = colors.ink) },
                                    leadingIcon = { Icon(Icons.Default.HideImage, null, tint = colors.muted) },
                                    onClick = {
                                        showMenu = false
                                        store.removeBookCover(book.id)
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Ekspor buku…", color = colors.ink) },
                                leadingIcon = { Icon(Icons.Default.IosShare, null, tint = colors.muted) },
                                onClick = {
                                    showMenu = false
                                    ExportCoverStore.load(context, book, store.authorFor(book))
                                    showExport = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Hapus buku", color = colors.danger) },
                                onClick = {
                                    showMenu = false
                                    deleteBook = true
                                },
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(
                    modifier = Modifier
                        .entrance(
                            play = entrance,
                            index = 0,
                            from = EntranceFrom.TOP,
                            distance = 12.dp,
                            staggerMillis = 12,
                            maxIndex = 5,
                            springDamping = 0.9f,
                            springStiffness = Spring.StiffnessMedium,
                        )
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.surface)
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BookCover(book, Modifier.width(52.dp).height(70.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            store.authorFor(book),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(4.dp))
                        if (book.tags.isNotEmpty()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                book.tags.forEach { TagPill(it) }
                            }
                            Spacer(Modifier.height(7.dp))
                        }
                        Text(
                            "Dibuat ${Text.shortDate(book.createdAt)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "Tersunting ${Text.relative(book.updatedAt)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                    }
                }
            }

            if (chapters.isEmpty()) {
                item {
                    Box(
                        Modifier.entrance(
                            play = entrance,
                            index = 1,
                            from = EntranceFrom.START,
                            distance = 12.dp,
                            durationMillis = 220,
                            staggerMillis = 12,
                            maxIndex = 5,
                            easing = TintaEaseStandard,
                        ),
                    ) {
                        EmptyPanel(
                            title = "Belum ada bab",
                            body = "Tambahkan bab pertama. Kamu bisa mulai menulis tanpa judul yang rapi.",
                            actionLabel = "Tulis bab pertama",
                            onAction = { showAddChapter = true },
                        )
                    }
                }
            } else {
                itemsIndexed(entries, key = { _, entry -> entry.key }) { index, entry ->
                    Column(
                        Modifier
                            .animateItem()
                            .entrance(
                                play = entrance,
                                index = index + 1,
                                from = if (entry is StructureEntry.Header) EntranceFrom.START else EntranceFrom.END,
                                distance = if (entry is StructureEntry.Header) 8.dp else 10.dp,
                                durationMillis = if (entry is StructureEntry.Header) 200 else 220,
                                staggerMillis = 12,
                                maxIndex = 5,
                                easing = if (entry is StructureEntry.Header) TintaEaseStandard else TintaEaseSoft,
                            ),
                    ) {
                        when (entry) {
                            is StructureEntry.Header -> {
                                val volume = book.volumes.firstOrNull { it.id == entry.volumeId }
                                val position = book.volumes.indexOfFirst { it.id == entry.volumeId }
                                SectionHeader(
                                    title = volume?.title ?: "Tanpa bagian",
                                    count = chapters.count { volumeKey(it) == entry.volumeId },
                                    canUp = position > 0,
                                    canDown = position >= 0 && position < book.volumes.lastIndex,
                                    onUp = { volume?.let { shiftVolume(it.id, -1) } },
                                    onDown = { volume?.let { shiftVolume(it.id, 1) } },
                                    onRename = { volume?.let { renameVolume = it } },
                                    onDelete = { volume?.let { deleteVolume = it.id } },
                                )
                            }
                            is StructureEntry.Doc -> {
                                val chapter = entry.chapter
                                val docs = chapters.filter { volumeKey(it) == volumeKey(chapter) }
                                val indexInGroup = docs.indexOfFirst { it.id == chapter.id }
                                ChapterRow(
                                    chapter = chapter,
                                    canUp = indexInGroup > 0,
                                    canDown = indexInGroup in 0 until docs.lastIndex,
                                    onClick = { onOpenChapter(chapter.id) },
                                    onUp = { shiftChapter(chapter, -1, docs) },
                                    onDown = { shiftChapter(chapter, 1, docs) },
                                    onMove = { moveChapter = chapter },
                                    onMoveBook = { moveToBook = chapter },
                                    onDuplicate = { store.duplicateChapter(chapter.id)?.let(onOpenChapter) },
                                    onDelete = { deleteChapter = chapter },
                                )
                            }
                        }
                    }
                }

                item {
                    Box(
                        Modifier.entrance(
                            play = entrance,
                            index = entries.size + 1,
                            from = EntranceFrom.BOTTOM,
                            distance = 8.dp,
                            durationMillis = 200,
                            staggerMillis = 12,
                            maxIndex = 5,
                            easing = TintaEaseStandard,
                        ),
                    ) {
                        SecondaryAddButton(
                            text = "Tambah bab",
                            onClick = { showAddChapter = true },
                        )
                    }
                }
            }
        }
    }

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

private sealed interface StructureEntry {
    val key: String

    data class Header(val volumeId: String?) : StructureEntry {
        override val key: String get() = "header-${volumeId ?: "none"}"
    }

    data class Doc(val chapter: Chapter) : StructureEntry {
        override val key: String get() = "doc-${chapter.id}"
    }
}

/** Daftar datar header bagian dan bab, sesuai urutan yang tampil. */
private fun structureEntries(book: Book, chapters: List<Chapter>): List<StructureEntry> = buildList {
    book.volumes.forEach { volume ->
        add(StructureEntry.Header(volume.id))
        chapters.filter { it.volumeId == volume.id }.forEach { add(StructureEntry.Doc(it)) }
    }
    val orphans = chapters.filter { chapter -> book.volumes.none { it.id == chapter.volumeId } }
    if (orphans.isNotEmpty()) {
        add(StructureEntry.Header(null))
        orphans.forEach { add(StructureEntry.Doc(it)) }
    }
}

@Composable
private fun SecondaryAddButton(text: String, onClick: () -> Unit) {
    val colors = LocalTintaColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surface)
            .clickable(onClick = onClick)
            .padding(vertical = 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = colors.accent)
    }
}

@Composable
private fun SectionHeader(
    title: String,
    count: Int,
    canUp: Boolean,
    canDown: Boolean,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = LocalTintaColors.current
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 9.dp, bottom = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.ink,
            modifier = Modifier.weight(1f),
        )
        Text(
            "$count",
            style = MaterialTheme.typography.labelSmall,
            color = colors.muted,
        )
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(
                    Icons.Default.MoreVert,
                    contentDescription = "Menu bagian",
                    tint = colors.muted,
                )
            }
            DropdownMenu(
                expanded = menu,
                onDismissRequest = { menu = false },
                containerColor = colors.surface,
            ) {
                DropdownMenuItem(
                    text = { Text("Naikkan bagian", color = colors.ink) },
                    leadingIcon = { Icon(Icons.Default.ArrowUpward, null, tint = colors.muted) },
                    enabled = canUp,
                    onClick = {
                        menu = false
                        onUp()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Turunkan bagian", color = colors.ink) },
                    leadingIcon = { Icon(Icons.Default.ArrowDownward, null, tint = colors.muted) },
                    enabled = canDown,
                    onClick = {
                        menu = false
                        onDown()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Ganti nama bagian", color = colors.ink) },
                    leadingIcon = { Icon(Icons.Default.Edit, null, tint = colors.muted) },
                    onClick = {
                        menu = false
                        onRename()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Hapus bagian", color = colors.danger) },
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
private fun ChapterRow(
    chapter: Chapter,
    canUp: Boolean,
    canDown: Boolean,
    onClick: () -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onMove: () -> Unit,
    onMoveBook: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = LocalTintaColors.current
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surface)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, top = 13.dp, bottom = 13.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                chapter.title.ifBlank { "Tanpa judul" },
                style = MaterialTheme.typography.titleMedium,
                color = colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "${Text.wordCount(chapter.body)} kata · ${Text.relative(chapter.updatedAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )
        }
        Icon(Icons.Default.ArrowForward, contentDescription = null, tint = colors.border)
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = "Menu bab", tint = colors.muted)
            }
            DropdownMenu(
                expanded = menu,
                onDismissRequest = { menu = false },
                containerColor = colors.surface,
            ) {
                DropdownMenuItem(
                    text = { Text("Naikkan", color = if (canUp) colors.ink else colors.muted) },
                    leadingIcon = { Icon(Icons.Default.ArrowUpward, null, tint = colors.muted) },
                    enabled = canUp,
                    onClick = {
                        menu = false
                        onUp()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Turunkan", color = if (canDown) colors.ink else colors.muted) },
                    leadingIcon = { Icon(Icons.Default.ArrowDownward, null, tint = colors.muted) },
                    enabled = canDown,
                    onClick = {
                        menu = false
                        onDown()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Pindah bagian", color = colors.ink) },
                    leadingIcon = { Icon(Icons.Default.DriveFileMove, null, tint = colors.muted) },
                    onClick = {
                        menu = false
                        onMove()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Pindah ke buku lain…", color = colors.ink) },
                    leadingIcon = { Icon(Icons.Default.LibraryBooks, null, tint = colors.muted) },
                    onClick = {
                        menu = false
                        onMoveBook()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Duplikat", color = colors.ink) },
                    leadingIcon = { Icon(Icons.Default.ContentCopy, null, tint = colors.muted) },
                    onClick = {
                        menu = false
                        onDuplicate()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Pindahkan ke sampah", color = colors.danger) },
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
private fun AddChapterDialog(
    volumes: List<id.tinta.app.data.Volume>,
    onDismiss: () -> Unit,
    onSubmit: (String, String?) -> Unit,
) {
    val colors = LocalTintaColors.current
    var title by remember { mutableStateOf("") }
    var volumeId by remember { mutableStateOf<String?>(volumes.firstOrNull()?.id) }
    val titleFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { titleFocus.requestFocus() } }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.dialogEntrance(),
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        textContentColor = colors.muted,
        title = { Text("Bab baru", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                TintaTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = "Judul bab",
                    placeholder = "Bisa diubah nanti",
                    modifier = Modifier.focusRequester(titleFocus),
                )
                if (volumes.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Text("Masukkan ke", style = MaterialTheme.typography.labelLarge, color = colors.ink)
                    Spacer(Modifier.height(6.dp))
                    Column {
                        val options = listOf<Pair<String?, String>>(null to "Tanpa bagian") +
                            volumes.map { it.id to it.title }
                        options.forEach { (id, label) ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { volumeId = id }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = volumeId == id,
                                    onClick = { volumeId = id },
                                    colors = RadioButtonDefaults.colors(selectedColor = colors.accent),
                                )
                                Text(label, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSubmit(title, volumeId) },
                enabled = title.isNotBlank(),
            ) {
                Text("Tulis", color = if (title.isNotBlank()) colors.accent else colors.muted)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal", color = colors.muted) }
        },
    )
}

@Composable
private fun AuthorDialog(
    initial: String,
    placeholder: String,
    onDismiss: () -> Unit,
    onAuthorChange: (String) -> Unit,
) {
    val colors = LocalTintaColors.current
    var author by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.dialogEntrance(),
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        title = { Text("Penulis buku", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                TintaTextField(
                    value = author,
                    // Simpan langsung supaya judul dan sampul tidak ikut berubah bila diubah di tempat lain.
                    onValueChange = { value ->
                        author = value
                        onAuthorChange(value)
                    },
                    label = "Nama penulis",
                    placeholder = placeholder,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "Kosongkan untuk memakai nama pena dari profil penulis di Setelan.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Selesai", color = colors.accent)
            }
        },
    )
}

@Composable
private fun AddVolumeDialog(onDismiss: () -> Unit, onSubmit: (String) -> Unit) {
    val colors = LocalTintaColors.current
    var title by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.dialogEntrance(),
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        title = { Text("Bagian baru", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                TintaTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = "Nama bagian",
                    placeholder = "Bagian I",
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "Bagian membantu mengelompokkan bab. Kamu bisa memindahkan bab kapan saja.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSubmit(title) },
                enabled = title.isNotBlank(),
            ) {
                Text("Tambah", color = if (title.isNotBlank()) colors.accent else colors.muted)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal", color = colors.muted) }
        },
    )
}

@Composable
private fun RenameVolumeDialog(
    initial: String,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    val colors = LocalTintaColors.current
    var title by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.dialogEntrance(),
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        title = { Text("Ganti nama bagian", style = MaterialTheme.typography.titleLarge) },
        text = {
            TintaTextField(
                value = title,
                onValueChange = { title = it },
                label = "Nama bagian",
            )
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(title) }, enabled = title.isNotBlank()) {
                Text("Simpan", color = if (title.isNotBlank()) colors.accent else colors.muted)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal", color = colors.muted) }
        },
    )
}

@Composable
private fun MoveToBookDialog(
    books: List<Book>,
    currentBookId: String,
    onDismiss: () -> Unit,
    onSubmit: (String, String?) -> Unit,
) {
    val colors = LocalTintaColors.current
    val targets = books.filter { it.id != currentBookId }
    var selectedBook by remember(targets) { mutableStateOf(targets.firstOrNull()?.id) }
    var selectedVolume by remember(selectedBook) { mutableStateOf<String?>(null) }
    val volumes = targets.firstOrNull { it.id == selectedBook }?.volumes.orEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.dialogEntrance(),
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        title = { Text("Pindah ke buku lain", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                if (targets.isEmpty()) {
                    Text(
                        "Belum ada buku lain. Buat buku baru dulu di rak buku.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                }
                targets.forEach { book ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { selectedBook = book.id }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selectedBook == book.id,
                            onClick = { selectedBook = book.id },
                            colors = RadioButtonDefaults.colors(selectedColor = colors.accent),
                        )
                        Text(book.title, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                    }
                }
                if (volumes.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text("Bagian di buku tujuan", style = MaterialTheme.typography.labelLarge, color = colors.ink)
                    Row(
                        Modifier.fillMaxWidth().clickable { selectedVolume = null }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selectedVolume == null,
                            onClick = { selectedVolume = null },
                            colors = RadioButtonDefaults.colors(selectedColor = colors.accent),
                        )
                        Text("Tanpa bagian", style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                    }
                    volumes.forEach { volume ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { selectedVolume = volume.id }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = selectedVolume == volume.id,
                                onClick = { selectedVolume = volume.id },
                                colors = RadioButtonDefaults.colors(selectedColor = colors.accent),
                            )
                            Text(volume.title, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { selectedBook?.let { onSubmit(it, selectedVolume) } },
                enabled = selectedBook != null,
            ) {
                Text(
                    "Pindahkan",
                    color = if (selectedBook != null) colors.accent else colors.muted,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal", color = colors.muted) }
        },
    )
}

@Composable
private fun MoveChapterDialog(
    volumes: List<id.tinta.app.data.Volume>,
    currentVolumeId: String?,
    onDismiss: () -> Unit,
    onSubmit: (String?) -> Unit,
) {
    val colors = LocalTintaColors.current
    var selected by remember { mutableStateOf(currentVolumeId) }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.dialogEntrance(),
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        title = { Text("Pindah bagian", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                val options = (listOf<Pair<String?, String>>(null to "Tanpa bagian") +
                    volumes.map { it.id to it.title })
                options.forEach { (id, label) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { selected = id }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selected == id,
                            onClick = { selected = id },
                            colors = RadioButtonDefaults.colors(selectedColor = colors.accent),
                        )
                        Text(label, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(selected) }) {
                Text("Pindahkan", color = colors.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal", color = colors.muted) }
        },
    )
}

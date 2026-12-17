package id.libratamentum.app.ui.screens

// Isi layar buku: scaffold, header buku, daftar bagian/bab, dan animasi masuk.

import androidx.compose.animation.core.Spring
import androidx.compose.foundation.background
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.libratamentum.app.data.Book
import id.libratamentum.app.data.Chapter
import id.libratamentum.app.data.LibratamentumStore
import id.libratamentum.app.data.Volume
import id.libratamentum.app.ui.components.BookCover
import id.libratamentum.app.ui.components.EmptyPanel
import id.libratamentum.app.ui.components.EntranceFrom
import id.libratamentum.app.ui.components.TagPill
import id.libratamentum.app.ui.components.LibratamentumEaseSoft
import id.libratamentum.app.ui.components.LibratamentumEaseStandard
import id.libratamentum.app.ui.components.UndoSnackbar
import id.libratamentum.app.ui.components.entrance
import id.libratamentum.app.ui.components.rememberEntranceGate
import id.libratamentum.app.ui.components.rememberMotionEnabled
import id.libratamentum.app.ui.theme.LocalLibratamentumColors
import id.libratamentum.app.util.Text

@Composable
internal fun BookContent(
    store: LibratamentumStore,
    book: Book,
    chapters: List<Chapter>,
    onBack: () -> Unit,
    onOpenChapter: (String) -> Unit,
    onAddChapter: () -> Unit,
    onEditAuthor: () -> Unit,
    onAddVolume: () -> Unit,
    onPickCover: () -> Unit,
    onAdjustCover: () -> Unit,
    onRemoveCover: () -> Unit,
    onExport: () -> Unit,
    onDeleteBook: () -> Unit,
    snackbar: SnackbarHostState,
    undoMessage: String,
    onUndo: () -> Unit,
    onRenameVolume: (Volume) -> Unit,
    onDeleteVolume: (String) -> Unit,
    onDeleteChapter: (Chapter) -> Unit,
    onMoveChapter: (Chapter) -> Unit,
    onMoveBook: (Chapter) -> Unit,
) {
    val colors = LocalLibratamentumColors.current
    val motion = rememberMotionEnabled()
    val entrance = rememberEntranceGate(motion, maxIndex = 5, durationMillis = 260, staggerMillis = 12, delayMillis = 20, tailMillis = 60)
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
                onUndo = onUndo,
            )
        },
        topBar = {
            BookTopBar(
                book = book,
                chapterCount = chapters.size,
                wordCount = chapters.sumOf { Text.wordCount(it.body) },
                onBack = onBack,
                onAddChapter = onAddChapter,
                onEditAuthor = onEditAuthor,
                onAddVolume = onAddVolume,
                onPickCover = onPickCover,
                onAdjustCover = onAdjustCover,
                onRemoveCover = onRemoveCover,
                onExport = onExport,
                onDelete = onDeleteBook,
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
                            easing = LibratamentumEaseStandard,
                        ),
                    ) {
                        EmptyPanel(
                            title = "Belum ada bab",
                            body = "Tambahkan bab pertama. Kamu bisa mulai menulis tanpa judul yang rapi.",
                            actionLabel = "Tulis bab pertama",
                            onAction = onAddChapter,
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
                                easing = if (entry is StructureEntry.Header) LibratamentumEaseStandard else LibratamentumEaseSoft,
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
                                    onRename = { volume?.let(onRenameVolume) },
                                    onDelete = { entry.volumeId?.let(onDeleteVolume) },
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
                                    onMove = { onMoveChapter(chapter) },
                                    onMoveBook = { onMoveBook(chapter) },
                                    onDuplicate = { store.duplicateChapter(chapter.id)?.let(onOpenChapter) },
                                    onDelete = { onDeleteChapter(chapter) },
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
                            easing = LibratamentumEaseStandard,
                        ),
                    ) {
                        SecondaryAddButton(
                            text = "Tambah bab",
                            onClick = onAddChapter,
                        )
                    }
                }
            }
        }
    }
}

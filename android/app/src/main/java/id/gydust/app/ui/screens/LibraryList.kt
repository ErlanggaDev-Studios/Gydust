package id.gydust.app.ui.screens

// Daftar pustaka Gydust: pengingat cadangan, kartu lanjutkan, rak buku, dan footer.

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import id.gydust.app.data.AppData
import id.gydust.app.data.Book
import id.gydust.app.data.Chapter
import id.gydust.app.ui.components.EmptyPanel
import id.gydust.app.ui.components.EntranceFrom
import id.gydust.app.ui.components.GydustEaseSoft
import id.gydust.app.ui.components.GydustEaseStandard
import id.gydust.app.ui.components.entrance
import id.gydust.app.ui.theme.LocalGydustColors
import id.gydust.app.util.Text

@Composable
internal fun LibraryList(
    data: AppData,
    entrance: Boolean,
    lastChapter: Chapter?,
    lastBook: Book?,
    lastBackupAt: Long,
    showBackupCard: Boolean,
    onBackup: () -> Unit,
    onDismissBackup: () -> Unit,
    onOpenBook: (String) -> Unit,
    onOpenChapter: (String) -> Unit,
    onCreateBook: () -> Unit,
    onEditBook: (Book) -> Unit,
    onCoverBook: (Book) -> Unit,
    onAdjustCover: (Book) -> Unit,
    onRemoveCover: (Book) -> Unit,
    onExportBook: (Book) -> Unit,
    onDeleteBook: (Book) -> Unit,
) {
    val colors = LocalGydustColors.current
    val books = data.books.filter { it.deletedAt == null }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showBackupCard) {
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
                        onBackup = onBackup,
                        onDismiss = onDismissBackup,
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
                    easing = GydustEaseStandard,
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
                    Text("${books.size} buku", style = MaterialTheme.typography.labelSmall, color = colors.muted)
                }
            }
        }

        if (books.isEmpty()) {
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
                        onAction = onCreateBook,
                    )
                }
            }
        } else {
            itemsIndexed(books, key = { _, book -> book.id }) { index, book ->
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
                        author = storeAuthorFor(data, book),
                        chapterCount = chapters.size,
                        wordCount = chapters.sumOf { Text.wordCount(it.body) },
                        onClick = { onOpenBook(book.id) },
                        onEdit = { onEditBook(book) },
                        onCover = { onCoverBook(book) },
                        onAdjustCover = { onAdjustCover(book) },
                        onRemoveCover = { onRemoveCover(book) },
                        onExport = { onExportBook(book) },
                        onDelete = { onDeleteBook(book) },
                    )
                }
            }
        }

        item {
            Box(
                Modifier
                    .entrance(
                        play = entrance,
                        index = books.size + 3,
                        from = EntranceFrom.BOTTOM,
                        distance = 10.dp,
                        durationMillis = 220,
                        staggerMillis = 16,
                        maxIndex = 5,
                        easing = GydustEaseSoft,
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

private fun storeAuthorFor(data: AppData, book: Book): String =
    book.author.ifBlank { data.settings.profile.penName }.ifBlank { "Tanpa penulis" }

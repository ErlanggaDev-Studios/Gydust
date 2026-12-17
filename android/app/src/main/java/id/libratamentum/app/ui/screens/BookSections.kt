package id.libratamentum.app.ui.screens

// Bagian struktural layar buku: entri bagian/bab, header bagian, dan baris bab.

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
import id.libratamentum.app.data.Book
import id.libratamentum.app.data.Chapter
import id.libratamentum.app.data.Volume
import id.libratamentum.app.data.LibratamentumStore
import id.libratamentum.app.export.BookExport
import id.libratamentum.app.export.ExportCoverStore
import id.libratamentum.app.ui.components.BookCover
import id.libratamentum.app.ui.components.ConfirmDialog
import id.libratamentum.app.ui.components.CoverCropDialog
import id.libratamentum.app.ui.components.EmptyPanel
import androidx.compose.animation.core.Spring
import id.libratamentum.app.ui.components.EntranceFrom
import id.libratamentum.app.ui.components.ExportSheet
import id.libratamentum.app.ui.components.IconAction
import id.libratamentum.app.ui.components.PrimaryButton
import id.libratamentum.app.ui.components.TagPill
import id.libratamentum.app.ui.components.LibratamentumEaseSoft
import id.libratamentum.app.ui.components.LibratamentumEaseStandard
import id.libratamentum.app.ui.components.LibratamentumTextField
import id.libratamentum.app.ui.components.LibratamentumTopBar
import id.libratamentum.app.ui.components.UndoSnackbar
import id.libratamentum.app.ui.components.coverMenuLabel
import id.libratamentum.app.ui.components.dialogEntrance
import id.libratamentum.app.ui.components.entrance
import id.libratamentum.app.ui.components.rememberEntranceGate
import id.libratamentum.app.ui.components.rememberMotionEnabled
import id.libratamentum.app.ui.theme.LocalLibratamentumColors
import id.libratamentum.app.util.Text


internal sealed interface StructureEntry {
    val key: String

    data class Header(val volumeId: String?) : StructureEntry {
        override val key: String get() = "header-${volumeId ?: "none"}"
    }

    data class Doc(val chapter: Chapter) : StructureEntry {
        override val key: String get() = "doc-${chapter.id}"
    }
}

/** Daftar datar header bagian dan bab, sesuai urutan yang tampil. */
internal fun structureEntries(book: Book, chapters: List<Chapter>): List<StructureEntry> = buildList {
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
internal fun SecondaryAddButton(text: String, onClick: () -> Unit) {
    val colors = LocalLibratamentumColors.current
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
internal fun SectionHeader(
    title: String,
    count: Int,
    canUp: Boolean,
    canDown: Boolean,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = LocalLibratamentumColors.current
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
internal fun ChapterRow(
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
    val colors = LocalLibratamentumColors.current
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


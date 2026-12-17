package id.libratamentum.app.ui.screens

// Dialog pindah naskah buku: pindah bagian dan pindah ke buku lain.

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


@Composable
internal fun MoveToBookDialog(
    books: List<Book>,
    currentBookId: String,
    onDismiss: () -> Unit,
    onSubmit: (String, String?) -> Unit,
) {
    val colors = LocalLibratamentumColors.current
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
internal fun MoveChapterDialog(
    volumes: List<id.libratamentum.app.data.Volume>,
    currentVolumeId: String?,
    onDismiss: () -> Unit,
    onSubmit: (String?) -> Unit,
) {
    val colors = LocalLibratamentumColors.current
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

package id.libratamentum.app.ui.screens

// Dialog bab dan bagian buku: bab baru, penulis, bagian baru, ganti nama bagian.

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
internal fun AddChapterDialog(
    volumes: List<id.libratamentum.app.data.Volume>,
    onDismiss: () -> Unit,
    onSubmit: (String, String?) -> Unit,
) {
    val colors = LocalLibratamentumColors.current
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
                LibratamentumTextField(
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
internal fun AuthorDialog(
    initial: String,
    placeholder: String,
    onDismiss: () -> Unit,
    onAuthorChange: (String) -> Unit,
) {
    val colors = LocalLibratamentumColors.current
    var author by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.dialogEntrance(),
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        title = { Text("Penulis buku", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                LibratamentumTextField(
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
internal fun AddVolumeDialog(onDismiss: () -> Unit, onSubmit: (String) -> Unit) {
    val colors = LocalLibratamentumColors.current
    var title by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.dialogEntrance(),
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        title = { Text("Bagian baru", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                LibratamentumTextField(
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
internal fun RenameVolumeDialog(
    initial: String,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    val colors = LocalLibratamentumColors.current
    var title by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.dialogEntrance(),
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        title = { Text("Ganti nama bagian", style = MaterialTheme.typography.titleLarge) },
        text = {
            LibratamentumTextField(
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


package id.libratamentum.app.ui.screens

// Dialog buku pustaka: buku baru/ubah, pemilih sampul, dan parser tag.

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
import id.libratamentum.app.data.Book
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
import id.libratamentum.app.ui.components.ShakeBox
import id.libratamentum.app.ui.components.TagPill
import id.libratamentum.app.ui.components.LibratamentumTextField
import id.libratamentum.app.ui.components.LibratamentumEaseSoft
import id.libratamentum.app.ui.components.LibratamentumEaseStandard
import id.libratamentum.app.ui.components.LibratamentumTopBar
import id.libratamentum.app.ui.components.UndoSnackbar
import id.libratamentum.app.ui.components.dialogEntrance
import id.libratamentum.app.ui.components.coverMenuLabel
import id.libratamentum.app.ui.components.entrance
import id.libratamentum.app.ui.components.rememberEntranceGate
import id.libratamentum.app.ui.components.rememberMotionEnabled
import id.libratamentum.app.ui.theme.CoverGradients
import id.libratamentum.app.ui.theme.LocalLibratamentumColors
import id.libratamentum.app.util.Text


@Composable
internal fun BookEditorDialog(
    initial: Book?,
    knownTags: List<String>,
    defaultAuthor: String,
    cover: ByteArray?,
    onPickCover: () -> Unit,
    onClearCover: () -> Unit,
    onDismiss: () -> Unit,
    onSubmit: (String, String, List<String>, Int) -> Unit,
) {
    val colors = LocalLibratamentumColors.current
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
                    LibratamentumTextField(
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
                    LibratamentumTextField(
                        value = author,
                        onValueChange = { author = it },
                        label = "Penulis",
                        placeholder = "Tanpa penulis",
                    )
                    Spacer(Modifier.height(10.dp))
                }
                Spacer(Modifier.height(10.dp))
                LibratamentumTextField(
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
    val colors = LocalLibratamentumColors.current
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

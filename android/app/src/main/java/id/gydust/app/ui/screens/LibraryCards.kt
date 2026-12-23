package id.gydust.app.ui.screens

// Kartu pustaka Gydust: pengingat cadangan, kartu lanjutkan, dan baris buku.

import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.filled.Close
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
import id.gydust.app.data.Book
import id.gydust.app.data.GydustStore
import id.gydust.app.export.BookExport
import id.gydust.app.export.ExportCoverStore
import id.gydust.app.ui.components.BookCover
import id.gydust.app.ui.components.ConfirmDialog
import id.gydust.app.ui.components.CoverCropDialog
import id.gydust.app.ui.components.EmptyPanel
import androidx.compose.animation.core.Spring
import id.gydust.app.ui.components.EntranceFrom
import id.gydust.app.ui.components.ExportSheet
import id.gydust.app.ui.components.IconAction
import id.gydust.app.ui.components.PrimaryButton
import id.gydust.app.ui.components.ShakeBox
import id.gydust.app.ui.components.TagPill
import id.gydust.app.ui.components.GydustTextField
import id.gydust.app.ui.components.GydustEaseSoft
import id.gydust.app.ui.components.GydustEaseStandard
import id.gydust.app.ui.components.GydustTopBar
import id.gydust.app.ui.components.UndoSnackbar
import id.gydust.app.ui.components.dialogEntrance
import id.gydust.app.ui.components.coverMenuLabel
import id.gydust.app.ui.components.entrance
import id.gydust.app.ui.components.rememberEntranceGate
import id.gydust.app.ui.components.rememberMotionEnabled
import id.gydust.app.ui.theme.CoverGradients
import id.gydust.app.ui.theme.LocalGydustColors
import id.gydust.app.util.Text


internal const val BACKUP_REMINDER_DAYS = 5L
internal const val DAY_MILLIS = 24L * 60L * 60L * 1000L

@Composable
internal fun BackupReminderCard(lastBackupAt: Long, onBackup: () -> Unit, onDismiss: () -> Unit) {
    val colors = LocalGydustColors.current
    Box(Modifier.fillMaxWidth()) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.accentSoft)
                .padding(start = 16.dp, top = 16.dp, bottom = 16.dp, end = 44.dp)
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
        IconButton(
            onClick = onDismiss,
            modifier = Modifier.align(Alignment.TopEnd).padding(2.dp),
        ) {
            Icon(
                Icons.Default.Close,
                contentDescription = "Tutup pengingat cadangan",
                tint = colors.muted,
            )
        }
    }
}

@Composable
internal fun ResumeCard(book: Book, chapterTitle: String, updated: String, onClick: () -> Unit) {
    val colors = LocalGydustColors.current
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BookRow(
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
    val colors = LocalGydustColors.current
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surface)
            .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .combinedClickable(onClick = onClick, onLongClick = { menu = true })
                .padding(end = 4.dp),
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


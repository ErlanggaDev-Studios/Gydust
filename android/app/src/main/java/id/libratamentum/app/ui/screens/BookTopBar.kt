package id.libratamentum.app.ui.screens

// Bilah atas layar buku: judul, statistik, dan menu aksi buku.

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.HideImage
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import id.libratamentum.app.data.Book
import id.libratamentum.app.ui.components.IconAction
import id.libratamentum.app.ui.components.LibratamentumTopBar
import id.libratamentum.app.ui.components.coverMenuLabel
import id.libratamentum.app.ui.theme.LocalLibratamentumColors

@Composable
internal fun BookTopBar(
    book: Book,
    chapterCount: Int,
    wordCount: Int,
    onBack: () -> Unit,
    onAddChapter: () -> Unit,
    onEditAuthor: () -> Unit,
    onAddVolume: () -> Unit,
    onPickCover: () -> Unit,
    onAdjustCover: () -> Unit,
    onRemoveCover: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = LocalLibratamentumColors.current
    var showMenu by remember { mutableStateOf(false) }
    LibratamentumTopBar(
        title = book.title,
        subtitle = "$chapterCount bab · $wordCount kata",
        onBack = onBack,
        actions = {
            IconAction(Icons.Default.Add, "Bab baru", onClick = onAddChapter)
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
                            onEditAuthor()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Tambah bagian", color = colors.ink) },
                        onClick = {
                            showMenu = false
                            onAddVolume()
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
                            onPickCover()
                        },
                    )
                    if (book.coverImage.isNotBlank()) {
                        DropdownMenuItem(
                            text = { Text("Atur potongan sampul…", color = colors.ink) },
                            leadingIcon = { Icon(Icons.Default.Crop, null, tint = colors.muted) },
                            onClick = {
                                showMenu = false
                                onAdjustCover()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Hapus gambar sampul", color = colors.ink) },
                            leadingIcon = { Icon(Icons.Default.HideImage, null, tint = colors.muted) },
                            onClick = {
                                showMenu = false
                                onRemoveCover()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Ekspor buku…", color = colors.ink) },
                        leadingIcon = { Icon(Icons.Default.IosShare, null, tint = colors.muted) },
                        onClick = {
                            showMenu = false
                            onExport()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Hapus buku", color = colors.danger) },
                        onClick = {
                            showMenu = false
                            onDelete()
                        },
                    )
                }
            }
        },
    )
}

package id.libratamentum.app.ui.components

// Sampul buku dan elemen kecil Libratamentum: tag, tombol bulat, titik warna, label baris.

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.libratamentum.app.data.Book
import id.libratamentum.app.data.CoverFiles
import id.libratamentum.app.ui.theme.CoverGradients
import id.libratamentum.app.ui.theme.LocalLibratamentumColors

@Composable
fun BookCover(book: Book, modifier: Modifier = Modifier) {
    val gradient = CoverGradients[Math.floorMod(book.cover, CoverGradients.size)]
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Brush.linearGradient(gradient)),
    ) {
        if (book.coverImage.isNotBlank()) {
            // Sampul milik pengguna tampil apa adanya, tanpa huruf awal atau label libratamentum.
            CoverArt(
                bookId = book.id,
                name = book.coverImage,
                modifier = Modifier.matchParentSize(),
            )
        } else {
            // Ukuran tulisan sampul tidak mengikuti skala huruf sistem supaya
            // huruf awal dan merek tidak bertabrakan atau meluber dari kartu.
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = density.density, fontScale = 1f),
            ) {
                Box(Modifier.matchParentSize()) {
                    Box(
                        Modifier
                            .align(Alignment.CenterStart)
                            .fillMaxHeight()
                            .width(3.dp)
                            .background(Color.White.copy(alpha = 0.22f)),
                    )
                    Text(
                        text = book.title.trim().take(1).uppercase(),
                        color = Color(0xFFFFFCF5),
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 22.sp,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.align(Alignment.Center),
                    )
                    Text(
                        text = "libratamentum",
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = 6.sp,
                        letterSpacing = 0.4.sp,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp),
                    )
                }
            }
        }
    }
}

/** Gambar sampul dari berkas buku, atau warnanya bila gambar hilang. */
@Composable
fun CoverArt(bookId: String, name: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    // Flash disk berisi berkas gambar, jadi gambar tidak cacheable dari disk.
    val bytes = remember(bookId, name) { runCatching { CoverFiles.read(context, bookId, name) }.getOrNull() }
    val bitmap = remember(bookId, name, bytes) {
        bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
    }
    if (bitmap == null) {
        Box(modifier.background(LocalLibratamentumColors.current.accentSoft))
        return
    }
    Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = null,
        modifier = modifier,
        contentScale = ContentScale.Crop,
    )
}

@Composable
fun TagPill(text: String, selected: Boolean = false) {
    val colors = LocalLibratamentumColors.current
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = if (selected) colors.onAccent else colors.accent,
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) colors.accent else colors.accentSoft)
            // Bingkai emas (aksen) saat chip menyala.
            .then(if (selected) Modifier.border(1.dp, colors.accent, CircleShape) else Modifier)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    )
}

@Composable
fun RoundAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    selected: Boolean = false,
) {
    val colors = LocalLibratamentumColors.current
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(if (selected) colors.accentSoft else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (selected) colors.accent else colors.muted,
            modifier = Modifier.size(19.dp),
        )
    }
}

@Composable
fun Dot(color: Color, selected: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(if (selected) 28.dp else 22.dp)
            .clip(CircleShape)
            .background(color)
            .clickable(onClick = onClick),
    )
}

@Composable
fun RowLabel(title: String, trailing: String? = null) {
    val colors = LocalLibratamentumColors.current
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = colors.ink)
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.labelSmall, color = colors.muted)
        }
    }
}

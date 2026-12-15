package id.tinta.app.ui.components

import android.graphics.BitmapFactory

import androidx.compose.foundation.Image
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.tinta.app.data.Book
import id.tinta.app.data.CoverFiles
import id.tinta.app.ui.theme.CoverGradients
import id.tinta.app.ui.theme.LocalTintaColors
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TintaTopBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = LocalTintaColors.current
    TopAppBar(
        title = {
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                        maxLines = 1,
                    )
                }
            }
        },
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Kembali",
                        tint = colors.ink,
                    )
                }
            }
        },
        actions = actions,
        windowInsets = WindowInsets(0, 0, 0, 0),
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
    )
}

@Composable
fun IconAction(
    icon: ImageVector,
    label: String,
    tint: Color = LocalTintaColors.current.ink,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** Tampilkan tanda centang sebentar setelah aksi berhasil. */
    done: Boolean = false,
) {
    val colors = LocalTintaColors.current
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp).animateContentSize(tween(durationMillis = 120)),
        enabled = enabled && !done,
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = if (done) colors.accent else colors.ink),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (done) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(if (done) "Tersimpan" else text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun TintaTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    /** Dipanggil setelah isian dikosongkan lewat tombol X. */
    onClear: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
    placeholder: String? = null,
    /** Tombol X untuk mengosongkan isian. Tampil hanya bila ada teks. */
    clearable: Boolean = false,
) {
    val colors = LocalTintaColors.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, style = MaterialTheme.typography.labelLarge) },
        placeholder = placeholder?.let {
            { Text(it, style = MaterialTheme.typography.bodyLarge, color = colors.muted) }
        },
        trailingIcon = if (clearable && value.isNotEmpty()) {
            {
                IconButton(
                    onClick = {
                        onValueChange("")
                        onClear?.invoke()
                    },
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Kosongkan $label",
                        tint = colors.muted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        } else {
            null
        },
        modifier = modifier.fillMaxWidth(),
        singleLine = singleLine,
        minLines = minLines,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.ink),
        shape = RoundedCornerShape(10.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = colors.surface,
            unfocusedContainerColor = colors.surface,
            focusedBorderColor = colors.accent,
            unfocusedBorderColor = colors.border,
            focusedLabelColor = colors.accent,
            unfocusedLabelColor = colors.muted,
            cursorColor = colors.accent,
        ),
    )
}

/**
 * Angka yang bergulir dari nilai lama ke [target] selama [millis].
 * Dipakai penghitung kata dan statistik. Angka tidak pernah berkedip ke nol.
 */
@Composable
fun AnimatedCount(
    target: Int,
    millis: Int = 220,
    style: TextStyle = MaterialTheme.typography.labelSmall,
    color: Color = LocalTintaColors.current.muted,
    /** Mulai dari nol saat pertama tampil, dipakai layar Statistik. */
    fromZero: Boolean = false,
) {
    var shown by remember { mutableIntStateOf(if (fromZero) 0 else target) }
    LaunchedEffect(target) {
        // Jangan animasi kalau selisih kecil: 60 kata per ketikan tidak perlu digulir.
        val from = shown
        if (from == target) return@LaunchedEffect
        val steps = minOf(18, kotlin.math.abs(target - from).coerceAtLeast(1))
        val stepMillis = millis / steps
        repeat(steps) { index ->
            val value = from + ((target - from) * (index + 1)) / steps
            shown = value
            delay(stepMillis.toLong())
        }
        shown = target
    }
    Text(
        text = shown.toString(),
        style = style,
        color = color,
    )
}

/**
 * Teks yang bertukar saat nilainya berubah, misalnya "Menyimpan…" ke "Tersimpan".
 * Durasi dipendekkan agar tidak terasa menunggu.
 */
@Composable
fun SwapText(
    text: String,
    style: TextStyle = MaterialTheme.typography.labelSmall,
    color: Color = LocalTintaColors.current.muted,
    modifier: Modifier = Modifier,
) {
    Crossfade(
        targetState = text,
        animationSpec = tween(durationMillis = 150),
        label = "swapText",
        modifier = modifier,
    ) { current ->
        Text(current, style = style, color = color, maxLines = 1)
    }
}

/**
 * Tombol utama yang berubah menjadi tanda centang setelah berhasil.
 * [done] diatur pemanggil selama sekitar 1,2 detik.
 */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    done: Boolean = false,
) {
    val colors = LocalTintaColors.current
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp).animateContentSize(tween(durationMillis = 120)),
        enabled = enabled && !done,
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (done) colors.accentSoft else colors.accent,
            contentColor = if (done) colors.accent else colors.onAccent,
            disabledContainerColor = colors.muted.copy(alpha = 0.3f),
            disabledContentColor = colors.surface,
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (done) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(if (done) "Tersimpan" else text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Lama tanda centang tampil sebelum kembali seperti semula. */
const val DONE_MILLIS = 1_200L

/**
 * Pesan Urungkan di bawah layar. [message] dan [action] dipanggil berurutan,
 * jadi hindari memanggil dua snackbar pada saat yang sama.
 */
@Composable
fun UndoSnackbar(
    host: SnackbarHostState,
    message: String,
    actionLabel: String = "Urungkan",
    onUndo: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(message) {
        if (message.isBlank()) return@LaunchedEffect
        val result = host.showSnackbar(
            message = message,
            actionLabel = actionLabel,
            withDismissAction = true,
            duration = SnackbarDuration.Short,
        )
        if (result == SnackbarResult.ActionPerformed) onUndo()
    }
    SnackbarHost(host) { data ->
        Snackbar(
            containerColor = LocalTintaColors.current.surface,
            contentColor = LocalTintaColors.current.ink,
            actionColor = LocalTintaColors.current.accent,
            snackbarData = data,
        )
    }
}

/**
 * Bingkai yang bergetar sekali ke kiri dan kanan selama [millis].
 * Dipakai saat judul wajib diisi tetapi masih kosong. Tidak ada efek lain.
 */
@Composable
fun ShakeBox(
    shake: Int,
    modifier: Modifier = Modifier,
    millis: Int = 240,
    content: @Composable () -> Unit,
) {
    val half = millis / 2
    // Nilai target berganti tiap [shake] naik, jadi animasi diputar ulang.
    val step = if (shake == 0) 0f else 1f
    val progress by animateFloatAsState(
        targetValue = step,
        animationSpec = if (shake == 0) {
            tween(durationMillis = 0)
        } else {
            keyframes {
                durationMillis = millis
                // Kanan, kiri, lalu berhenti. Hanya tiga gerak pendek.
                0f at 0 using LinearEasing
                1f at half using LinearEasing
                -1f at half + half / 2 using LinearEasing
                0f at millis using LinearEasing
            }
        },
        label = "shakeX",
    )
    val offset = progress * 7f
    Box(modifier.graphicsLayer { translationX = offset * density }) { content() }
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
) {
    val colors = LocalTintaColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.entrance(
            from = EntranceFrom.BOTTOM,
            distance = 16.dp,
            durationMillis = 240,
        ),
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        textContentColor = colors.muted,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = { Text(message, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    confirmLabel,
                    color = if (destructive) colors.danger else colors.accent,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal", color = colors.muted)
            }
        },
    )
}

@Composable
fun DangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = LocalTintaColors.current
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.danger,
            contentColor = colors.surface,
            disabledContainerColor = colors.danger.copy(alpha = 0.35f),
            disabledContentColor = colors.surface,
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** Konfirmasi tindakan permanen dengan mengetik kata kunci lebih dulu. */
@Composable
fun TypeToConfirmDialog(
    title: String,
    message: String,
    keyword: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalTintaColors.current
    var typed by remember { mutableStateOf("") }
    val matches = typed.trim().equals(keyword, ignoreCase = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.entrance(
            from = EntranceFrom.BOTTOM,
            distance = 16.dp,
            durationMillis = 240,
        ),
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        textContentColor = colors.muted,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                Text(message, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(14.dp))
                TintaTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    label = "Ketik $keyword untuk melanjutkan",
                    placeholder = keyword,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Tindakan ini tidak bisa dibatalkan.",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.danger,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = matches) {
                Text(
                    confirmLabel,
                    color = if (matches) colors.danger else colors.muted,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal", color = colors.muted)
            }
        },
    )
}

@Composable
fun EmptyPanel(
    title: String,
    body: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = LocalTintaColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .padding(horizontal = 22.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            color = colors.ink,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            body,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.muted,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(18.dp))
            PrimaryButton(actionLabel, onAction)
        }
    }
}

@Composable
fun BookCover(book: Book, modifier: Modifier = Modifier) {
    val gradient = CoverGradients[Math.floorMod(book.cover, CoverGradients.size)]
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Brush.linearGradient(gradient)),
    ) {
        if (book.coverImage.isNotBlank()) {
            // Sampul milik pengguna tampil apa adanya, tanpa huruf awal atau label tinta.
            CoverArt(
                bookId = book.id,
                name = book.coverImage,
                modifier = Modifier.matchParentSize(),
            )
        } else {
            Box(
                Modifier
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
                modifier = Modifier.align(Alignment.Center),
            )
            Text(
                text = "tinta",
                color = Color.White.copy(alpha = 0.62f),
                fontSize = 7.sp,
                letterSpacing = 1.sp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(5.dp),
            )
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
        Box(modifier.background(LocalTintaColors.current.accentSoft))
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
    val colors = LocalTintaColors.current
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
    val colors = LocalTintaColors.current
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
    val colors = LocalTintaColors.current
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

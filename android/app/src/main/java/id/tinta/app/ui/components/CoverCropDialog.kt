package id.tinta.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import id.tinta.app.ui.theme.LocalTintaColors
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/** Lebar dan tinggi berkas sampul hasil potong, sama dengan sampul PNG ekspor. */
private const val OUT_WIDTH = 900
private const val OUT_HEIGHT = 1200

/** Lebar maksimum gambar yang dibaca untuk pratinjau. */
private const val READ_WIDTH = 2400

/**
 * Atur potongan gambar sampul. Pengguna menggeser dan memperbesar gambar,
 * lalu hasilnya dipotong ke bentuk 3:4.
 *
 * Dialog ini milik Tinta, jadi tidak membuka aplikasi penyunting gambar lain.
 */
@Composable
fun CoverCropDialog(
    image: ByteArray,
    onCancel: () -> Unit,
    onConfirm: (ByteArray) -> Unit,
) {
    val colors = LocalTintaColors.current
    val bitmap = remember(image) { decode(image) }
    val width = 220.dp
    val height = width * (OUT_HEIGHT.toFloat() / OUT_WIDTH)
    val boxWidth = with(LocalDensity.current) { width.toPx() }
    val boxHeight = with(LocalDensity.current) { height.toPx() }

    var zoom by remember(image) { mutableFloatStateOf(1f) }
    var offset by remember(image) { mutableStateOf(Offset.Zero) }

    AlertDialog(
        onDismissRequest = onCancel,
        modifier = Modifier.entrance(
            from = EntranceFrom.BOTTOM,
            distance = 16.dp,
            durationMillis = 240,
        ),
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        textContentColor = colors.muted,
        title = { Text("Atur potongan sampul", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                Text(
                    "Geser gambar, cubit, atau pakai pengatur di bawah. Bagian di dalam bingkai menjadi sampul.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
                Spacer(Modifier.height(14.dp))
                if (bitmap == null) {
                    Text("Gambar tidak bisa dibaca.", color = colors.danger)
                } else {
                    val preview = remember(bitmap) { bitmap.asImageBitmap() }
                    Box(
                        modifier = Modifier
                            .size(width, height)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.accentSoft)
                            .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                            .pointerInput(bitmap, boxWidth, boxHeight) {
                                detectTransformGestures { _, pan, gestureZoom, _ ->
                                    val next = (zoom * gestureZoom).coerceIn(1f, 3f)
                                    zoom = next
                                    offset = clampOffset(bitmap, boxWidth, boxHeight, next, offset + pan)
                                }
                            },
                    ) {
                        Canvas(Modifier.size(width, height)) {
                            val factor = max(size.width / bitmap.width, size.height / bitmap.height) * zoom
                            val drawnWidth = bitmap.width * factor
                            val drawnHeight = bitmap.height * factor
                            val left = (size.width - drawnWidth) / 2f + offset.x
                            val top = (size.height - drawnHeight) / 2f + offset.y
                            drawImage(
                                image = preview,
                                srcOffset = IntOffset.Zero,
                                srcSize = IntSize(bitmap.width, bitmap.height),
                                dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                                dstSize = IntSize(drawnWidth.roundToInt(), drawnHeight.roundToInt()),
                                filterQuality = FilterQuality.Medium,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("Perbesaran", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                        Spacer(Modifier.size(10.dp))
                        Slider(
                            value = zoom,
                            onValueChange = { value ->
                                zoom = value
                                offset = clampOffset(bitmap, boxWidth, boxHeight, value, offset)
                            },
                            valueRange = 1f..3f,
                            modifier = Modifier.weight(1f),
                            colors = SliderDefaults.colors(
                                thumbColor = colors.accent,
                                activeTrackColor = colors.accent,
                                inactiveTrackColor = colors.border,
                            ),
                        )
                        Spacer(Modifier.size(10.dp))
                        Text(
                            "${(zoom * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.ink,
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (bitmap != null) {
                TextButton(
                    onClick = { onConfirm(crop(bitmap, boxWidth, boxHeight, zoom, offset)) },
                ) {
                    Text("Pakai sampul", color = colors.accent)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) { Text("Batal", color = colors.muted) }
        },
    )
}

/** Batas geser, supaya tepi gambar tidak masuk ke dalam bingkai. */
private fun clampOffset(bitmap: Bitmap, width: Float, height: Float, zoom: Float, offset: Offset): Offset {
    val factor = max(width / bitmap.width, height / bitmap.height) * zoom
    val maxX = ((bitmap.width * factor - width) / 2f).coerceAtLeast(0f)
    val maxY = ((bitmap.height * factor - height) / 2f).coerceAtLeast(0f)
    return Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
}

/** Potong bagian di dalam bingkai pada ukuran akhir 900 × 1200 piksel. */
private fun crop(bitmap: Bitmap, width: Float, height: Float, zoom: Float, offset: Offset): ByteArray {
    val factor = max(width / bitmap.width, height / bitmap.height) * zoom
    val left = (width - bitmap.width * factor) / 2f + offset.x
    val top = (height - bitmap.height * factor) / 2f + offset.y
    val startX = (-left / factor).roundToInt().coerceIn(0, bitmap.width - 1)
    val startY = (-top / factor).roundToInt().coerceIn(0, bitmap.height - 1)
    val endX = ((-left + width) / factor).roundToInt().coerceIn(startX + 1, bitmap.width)
    val endY = ((-top + height) / factor).roundToInt().coerceIn(startY + 1, bitmap.height)

    val out = Bitmap.createBitmap(OUT_WIDTH, OUT_HEIGHT, Bitmap.Config.ARGB_8888)
    Canvas(out).drawBitmap(
        bitmap,
        Rect(startX, startY, endX, endY),
        Rect(0, 0, OUT_WIDTH, OUT_HEIGHT),
        Paint(Paint.FILTER_BITMAP_FLAG),
    )
    val bytes = ByteArrayOutputStream()
    out.compress(Bitmap.CompressFormat.JPEG, 88, bytes)
    out.recycle()
    return bytes.toByteArray()
}

/** Baca gambar untuk pratinjau, diperkecil bila sangat besar. */
private fun decode(image: ByteArray): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(image, 0, image.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= READ_WIDTH) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeByteArray(image, 0, image.size, options)
}

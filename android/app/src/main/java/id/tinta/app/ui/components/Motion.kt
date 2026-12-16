package id.tinta.app.ui.components

import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Token kurva Tinta. Dipilih dari panduan publik:
 * - Ease-out/decelerate: Material 3 emphasized decelerate dan Fluent decelerate.
 * - Ease-in-out: Material 3 emphasized / Fluent easy ease untuk perubahan dua arah.
 * - Soft-out: easeOutCubic untuk elemen kecil yang ingin terasa ringan.
 * - Ease-in: hanya untuk batang grafik 7 hari yang diminta melambat lalu mempercepat.
 */
val TintaEaseOut = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
val TintaEaseStandard = CubicBezierEasing(0.2f, 0f, 0f, 1f)
val TintaEaseSoft = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
val TintaEaseInOut = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)
val TintaBarEase = CubicBezierEasing(0.5f, 0f, 0.9f, 0.55f)

/** Nama lama dipertahankan agar pemanggil lama tetap jelas. */
val TintaEntranceEase = TintaEaseOut

enum class EntranceFrom {
    TOP,
    BOTTOM,
    START,
    END,
}

/**
 * Menghormati pengaturan Android "Remove animations" (ANIMATOR_DURATION_SCALE = 0).
 * Nilainya ikut berubah bila pengguna mengubah setelan saat aplikasi terbuka.
 */
@Composable
fun rememberMotionEnabled(): Boolean {
    val context = LocalContext.current
    val resolver = context.contentResolver
    var enabled by remember(resolver) { mutableStateOf(readAnimatorScale(resolver) > 0f) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                enabled = readAnimatorScale(resolver) > 0f
            }
        }
        resolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            false,
            observer,
        )
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return enabled
}

private fun readAnimatorScale(resolver: ContentResolver): Float =
    runCatching {
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }.getOrDefault(1f)

/**
 * Gerbang animasi masuk layar. Bernilai true hanya selama animasi pembuka
 * berjalan, lalu false. Item lazy yang baru muncul saat scroll tidak ikut
 * menganimasikan diri lagi.
 *
 * [durationMillis] adalah durasi terlama satu elemen. Total gerbang =
 * delay + maxIndex * stagger + duration + tail.
 */
@Composable
fun rememberEntranceGate(
    animate: Boolean,
    key: Any? = Unit,
    maxIndex: Int = 5,
    durationMillis: Int = 240,
    staggerMillis: Int = 14,
    delayMillis: Int = 0,
    tailMillis: Int = 70,
): Boolean {
    var open by remember(key) { mutableStateOf(animate) }
    LaunchedEffect(key, animate) {
        if (!animate) {
            open = false
            return@LaunchedEffect
        }
        open = true
        val span = delayMillis + maxIndex * staggerMillis + durationMillis + tailMillis
        delay(span.toLong())
        open = false
    }
    return animate && open
}

/**
 * Animasi masuk satu kali: fade + geser kecil + skala opsional, hanya di
 * graphicsLayer (fase draw, tanpa recomposition per frame).
 *
 * [springDamping] diisi untuk gerak pantul kecil. Kosongkan untuk memakai
 * tween dengan [easing].
 */
@Composable
fun Modifier.entrance(
    play: Boolean = true,
    index: Int = 0,
    from: EntranceFrom = EntranceFrom.TOP,
    distance: Dp = 10.dp,
    durationMillis: Int = 240,
    staggerMillis: Int = 14,
    maxIndex: Int = 5,
    delayMillis: Int = 0,
    easing: Easing = TintaEaseOut,
    springDamping: Float? = null,
    springStiffness: Float = Spring.StiffnessMedium,
    scaleFrom: Float = 1f,
): Modifier {
    val motion = rememberMotionEnabled()
    val active = play && motion
    val progress = remember { Animatable(if (active) 0f else 1f) }
    LaunchedEffect(active) {
        if (active) {
            val wait = (delayMillis + index.coerceIn(0, maxIndex) * staggerMillis).toLong()
            if (wait > 0) delay(wait)
            if (springDamping != null) {
                progress.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = springDamping,
                        stiffness = springStiffness,
                    ),
                )
            } else {
                progress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = durationMillis,
                        easing = easing,
                    ),
                )
            }
        } else {
            progress.snapTo(1f)
        }
    }
    val px = with(LocalDensity.current) { distance.toPx() }
    val shiftX = when (from) {
        EntranceFrom.START -> -px
        EntranceFrom.END -> px
        else -> 0f
    }
    val shiftY = when (from) {
        EntranceFrom.TOP -> -px
        EntranceFrom.BOTTOM -> px
        else -> 0f
    }
    return this.graphicsLayer {
        val value = progress.value
        alpha = value.coerceIn(0f, 1f)
        translationX = (1f - value) * shiftX
        translationY = (1f - value) * shiftY
        if (scaleFrom != 1f) {
            val scale = scaleFrom + (1f - scaleFrom) * value
            scaleX = scale
            scaleY = scale
        }
    }
}

/**
 * Dialog dan lembar: naik pendek dari bawah dengan skala sangat kecil agar
 * terasa muncul dari permukaan, bukan bergeser jauh. 200 ms, ease-out lembut.
 */
@Composable
fun Modifier.dialogEntrance(): Modifier = entrance(
    from = EntranceFrom.BOTTOM,
    distance = 12.dp,
    durationMillis = 200,
    easing = TintaEaseSoft,
    scaleFrom = 0.98f,
)

/** Batang grafik tumbuh dari bawah lewat scaleY di graphicsLayer. */
@Composable
fun GrowFromBottom(
    play: Boolean,
    index: Int = 0,
    durationMillis: Int = 260,
    staggerMillis: Int = 12,
    delayMillis: Int = 150,
    easing: Easing = TintaBarEase,
    maxIndex: Int = 6,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val motion = rememberMotionEnabled()
    val active = play && motion
    val progress = remember { Animatable(if (active) 0f else 1f) }
    LaunchedEffect(active) {
        if (active) {
            val wait = (delayMillis + index.coerceIn(0, maxIndex) * staggerMillis).toLong()
            if (wait > 0) delay(wait)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = durationMillis,
                    easing = easing,
                ),
            )
        } else {
            progress.snapTo(1f)
        }
    }
    Box(
        modifier.graphicsLayer {
            val value = progress.value
            scaleY = 0.02f + 0.98f * value
            transformOrigin = TransformOrigin(0f, 1f)
        },
    ) {
        content()
    }
}

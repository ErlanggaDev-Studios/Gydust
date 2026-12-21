package id.libratamentum.app.ui.components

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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Token kurva Libratamentum. Dipilih dari panduan publik:
 * - Masuk layar / scroll-reveal: Material 3 emphasized decelerate, 450-600 ms.
 * - Keluar layar: Material 3 emphasized accelerate, 180-220 ms.
 * - Ease-in-out: Material 3 emphasized / Fluent easy ease untuk perubahan dua arah.
 * - Soft-out: easeOutCubic untuk elemen kecil yang ingin terasa ringan.
 * - Ease-in: hanya untuk batang grafik 7 hari yang diminta melambat lalu mempercepat.
 */
val LibratamentumEaseOut = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
val LibratamentumEaseExit = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
val LibratamentumEaseStandard = CubicBezierEasing(0.2f, 0f, 0f, 1f)
val LibratamentumEaseSoft = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
val LibratamentumEaseInOut = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)
val LibratamentumBarEase = CubicBezierEasing(0.5f, 0f, 0.9f, 0.55f)

/** Kurva lembut yang sama dengan EASE_SOFT di web untuk semua scroll-reveal. */
val LibratamentumEntranceEase = LibratamentumEaseSoft

/** Batas durasi masuk dan keluar yang dipakai semua animasi Libratamentum. */
const val LIBRATAMENTUM_ENTER_MIN_MILLIS = 450
const val LIBRATAMENTUM_ENTER_MAX_MILLIS = 600
const val LIBRATAMENTUM_ENTER_MILLIS = 560
const val LIBRATAMENTUM_EXIT_MILLIS = 200
const val LIBRATAMENTUM_STAGGER_MIN_MILLIS = 24
const val LIBRATAMENTUM_STAGGER_MAX_MILLIS = 40
const val LIBRATAMENTUM_STAGGER_MILLIS = 28

enum class EntranceFrom {
    TOP,
    BOTTOM,
    START,
    END,
}

/**
 * Alpha item daftar. Konten tidak pernah disembunyikan hanya karena posisi
 * belum diketahui atau deteksi viewport gagal: nilai aman selalu 1.
 */
internal fun entranceAlpha(
    canReveal: Boolean,
    motion: Boolean,
    progress: Float,
    exitAlpha: Float,
): Float {
    if (!motion || !canReveal) return 1f
    return (progress.coerceIn(0f, 1f) * exitAlpha.coerceIn(0f, 1f))
}

/**
 * Pudar item yang keluar lewat atas. Baru mencapai 0 setelah seluruh tinggi
 * item melewati batas atas, jadi item yang masih terlihat tidak hilang.
 */
internal fun revealExitAlpha(topPx: Float, heightPx: Float): Float {
    if (topPx >= 0f) return 1f
    val height = heightPx.coerceAtLeast(1f)
    return (1f + topPx / height).coerceIn(0f, 1f)
}

/** Item dianggap terlihat hanya bila viewport valid dan ada bagian di dalamnya. */
internal fun isRevealVisible(topPx: Float, bottomPx: Float, viewportHeightPx: Float): Boolean =
    viewportHeightPx > 0f && bottomPx > 0f && topPx < viewportHeightPx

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
 * berjalan, lalu false. Item lazy yang baru muncul saat scroll tetap
 * dianimasikan oleh [entrance] saat masuk viewport.
 *
 * [durationMillis] adalah durasi terlama satu elemen. Total gerbang =
 * delay + maxIndex * stagger + duration + tail.
 */
@Composable
fun rememberEntranceGate(
    animate: Boolean,
    key: Any? = Unit,
    maxIndex: Int = 5,
    durationMillis: Int = LIBRATAMENTUM_ENTER_MILLIS,
    staggerMillis: Int = LIBRATAMENTUM_STAGGER_MILLIS,
    delayMillis: Int = 0,
    tailMillis: Int = 100,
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
 * Animasi masuk + scroll-reveal satu item: fade + geser kecil + skala opsional,
 * hanya di graphicsLayer (fase draw, tanpa recomposition per frame).
 *
 * Item mulai terlihat saat masuk viewport (fade + geser naik). Bila digulir
 * keluar lewat atas layar, alpha turun bertahap mengikuti posisinya. Semua
 * durasi masuk dikunci 450-600 ms dengan kurva ease-out lembut; gerbang layar
 * hanya mengatur stagger awal.
 */
@Composable
fun Modifier.entrance(
    play: Boolean = true,
    index: Int = 0,
    from: EntranceFrom = EntranceFrom.TOP,
    distance: Dp = 18.dp,
    durationMillis: Int = LIBRATAMENTUM_ENTER_MILLIS,
    staggerMillis: Int = LIBRATAMENTUM_STAGGER_MILLIS,
    maxIndex: Int = 5,
    delayMillis: Int = 0,
    easing: Easing = LibratamentumEaseSoft,
    springDamping: Float? = null,
    springStiffness: Float = Spring.StiffnessMedium,
    scaleFrom: Float = 1f,
): Modifier {
    val motion = rememberMotionEnabled()
    val duration = durationMillis.coerceIn(LIBRATAMENTUM_ENTER_MIN_MILLIS, LIBRATAMENTUM_ENTER_MAX_MILLIS)
    val stagger = staggerMillis.coerceIn(LIBRATAMENTUM_STAGGER_MIN_MILLIS, LIBRATAMENTUM_STAGGER_MAX_MILLIS)
    // Status "pernah terlihat" disimpan per item LazyColumn supaya item yang
    // digulir balik tidak dianimasikan ulang walau sempat keluar komposisi.
    val seen = rememberSaveable { mutableStateOf(false) }
    val progress = remember { Animatable(if (motion && !seen.value) 0f else 1f) }
    // false = posisi belum diketahui; graphicsLayer menampilkan alpha 1.
    var positionKnown by remember { mutableStateOf(false) }
    var inViewport by remember { mutableStateOf(false) }
    val exitAlpha = remember { mutableFloatStateOf(1f) }
    val view = LocalView.current
    val gate by rememberUpdatedState(play)
    LaunchedEffect(motion, positionKnown, inViewport) {
        if (!motion) {
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        // Jangan pernah memulai atau menahan animasi tanpa bukti item terlihat.
        if (!positionKnown || !inViewport) return@LaunchedEffect
        if (seen.value) {
            // Sudah pernah terlihat: langsung tampil tanpa animasi masuk ulang.
            if (progress.value != 1f) progress.snapTo(1f)
            return@LaunchedEffect
        }
        seen.value = true
        // Saat masuk lewat scroll biasa, item sudah terpisah waktunya secara alami.
        if (gate) {
            val wait = (delayMillis + index.coerceIn(0, maxIndex) * stagger).toLong()
            if (wait > 0) delay(wait)
        }
        // Easing lembut dikunci sama dengan web (EASE_SOFT), apa pun parameter pemanggil.
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = duration,
                easing = LibratamentumEaseSoft,
            ),
        )
    }
    val px = with(LocalDensity.current) { distance.toPx() }
    val exitShift = with(LocalDensity.current) { 10.dp.toPx() }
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
    return this
        .onGloballyPositioned { coordinates ->
            val viewportHeight = view.height.toFloat()
            val rect = coordinates.boundsInWindow()
            if (viewportHeight <= 0f || rect.width <= 0f || rect.height <= 0f) {
                // Posisi belum valid: biarkan state aman (alpha 1) yang berlaku.
                return@onGloballyPositioned
            }
            if (!positionKnown) positionKnown = true
            val visible = isRevealVisible(rect.top, rect.bottom, viewportHeight)
            if (inViewport != visible) inViewport = visible
            // Koordinat relatif terhadap induk daftar untuk pudar saat keluar atas.
            val parentTop = coordinates.parentLayoutCoordinates?.boundsInWindow()?.top
            val relativeTop = if (parentTop != null) rect.top - parentTop else rect.top
            val boundary = parentTop ?: 0f
            val fade = if (rect.bottom > boundary) {
                revealExitAlpha(relativeTop, rect.height)
            } else {
                1f
            }
            if (exitAlpha.floatValue != fade) exitAlpha.floatValue = fade
        }
        .graphicsLayer {
            val canReveal = positionKnown && inViewport
            alpha = entranceAlpha(canReveal, motion, progress.value, exitAlpha.floatValue)
            if (!motion || !canReveal) {
                translationX = 0f
                translationY = 0f
                scaleX = 1f
                scaleY = 1f
                return@graphicsLayer
            }
            val value = progress.value.coerceIn(0f, 1f)
            val fade = exitAlpha.floatValue.coerceIn(0f, 1f)
            val enterShift = 1f - value
            translationX = enterShift * shiftX
            translationY = enterShift * shiftY - (1f - fade) * exitShift
            if (scaleFrom != 1f) {
                val scale = scaleFrom + (1f - scaleFrom) * value
                scaleX = scale
                scaleY = scale
            }
        }
}

/**
 * Dialog dan lembar: naik pendek dari bawah dengan skala sangat kecil agar
 * terasa muncul dari permukaan. 520 ms, ease-out lembut.
 */
@Composable
fun Modifier.dialogEntrance(): Modifier = entrance(
    from = EntranceFrom.BOTTOM,
    distance = 16.dp,
    durationMillis = 520,
    easing = LibratamentumEaseSoft,
    scaleFrom = 0.98f,
)

/** Batang grafik tumbuh dari bawah lewat scaleY di graphicsLayer. */
@Composable
fun GrowFromBottom(
    play: Boolean,
    index: Int = 0,
    durationMillis: Int = 520,
    staggerMillis: Int = LIBRATAMENTUM_STAGGER_MILLIS,
    delayMillis: Int = 150,
    easing: Easing = LibratamentumBarEase,
    maxIndex: Int = 6,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val motion = rememberMotionEnabled()
    val active = play && motion
    val duration = durationMillis.coerceIn(LIBRATAMENTUM_ENTER_MIN_MILLIS, LIBRATAMENTUM_ENTER_MAX_MILLIS)
    val stagger = staggerMillis.coerceIn(LIBRATAMENTUM_STAGGER_MIN_MILLIS, LIBRATAMENTUM_STAGGER_MAX_MILLIS)
    val progress = remember { Animatable(if (active) 0f else 1f) }
    LaunchedEffect(active) {
        if (active) {
            val wait = (delayMillis + index.coerceIn(0, maxIndex) * stagger).toLong()
            if (wait > 0) delay(wait)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = duration,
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

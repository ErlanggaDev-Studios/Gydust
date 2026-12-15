package id.tinta.app.ui.components

import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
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
 * Kurva masuk khas Tinta: emphasized decelerate Material 3.
 * Mulai cepat lalu berhenti pelan, cocok untuk elemen yang baru tampil.
 */
val TintaEntranceEase = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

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
 */
@Composable
fun rememberEntranceGate(
    animate: Boolean,
    key: Any? = Unit,
    maxIndex: Int = 8,
    durationMillis: Int = 280,
    staggerMillis: Int = 38,
): Boolean {
    var open by remember(key) { mutableStateOf(animate) }
    LaunchedEffect(key, animate) {
        if (!animate) {
            open = false
            return@LaunchedEffect
        }
        open = true
        delay((durationMillis + maxIndex * staggerMillis + 80).toLong())
        open = false
    }
    return animate && open
}

/**
 * Animasi masuk satu kali: fade + geser kecil, hanya alpha dan translation
 * di graphicsLayer (fase draw, tanpa recomposition per frame).
 */
@Composable
fun Modifier.entrance(
    play: Boolean = true,
    index: Int = 0,
    from: EntranceFrom = EntranceFrom.TOP,
    distance: Dp = 18.dp,
    durationMillis: Int = 280,
    staggerMillis: Int = 38,
    maxIndex: Int = 8,
    springy: Boolean = false,
): Modifier {
    val motion = rememberMotionEnabled()
    val active = play && motion
    val progress = remember { Animatable(if (active) 0f else 1f) }
    LaunchedEffect(active) {
        if (active) {
            val wait = (index.coerceIn(0, maxIndex) * staggerMillis).toLong()
            if (wait > 0) delay(wait)
            if (springy) {
                progress.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.84f,
                        stiffness = Spring.StiffnessMedium,
                    ),
                )
            } else {
                progress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = durationMillis,
                        easing = TintaEntranceEase,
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
    }
}

/** Batang grafik tumbuh dari bawah lewat scaleY di graphicsLayer. */
@Composable
fun GrowFromBottom(
    play: Boolean,
    index: Int = 0,
    durationMillis: Int = 320,
    staggerMillis: Int = 38,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val motion = rememberMotionEnabled()
    val active = play && motion
    val progress = remember { Animatable(if (active) 0f else 1f) }
    LaunchedEffect(active) {
        if (active) {
            val wait = (index.coerceIn(0, 8) * staggerMillis).toLong()
            if (wait > 0) delay(wait)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = durationMillis,
                    easing = TintaEntranceEase,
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

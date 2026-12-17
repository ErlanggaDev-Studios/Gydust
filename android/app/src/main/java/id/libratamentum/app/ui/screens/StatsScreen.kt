package id.libratamentum.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.libratamentum.app.data.LibratamentumStore
import id.libratamentum.app.ui.components.LibratamentumTextField
import id.libratamentum.app.ui.components.LibratamentumTopBar
import id.libratamentum.app.ui.components.AnimatedCount
import id.libratamentum.app.ui.components.EntranceFrom
import id.libratamentum.app.ui.components.GrowFromBottom
import id.libratamentum.app.ui.components.LibratamentumEaseOut
import id.libratamentum.app.ui.components.LibratamentumEaseSoft
import id.libratamentum.app.ui.components.LibratamentumEaseStandard
import id.libratamentum.app.ui.components.dialogEntrance
import id.libratamentum.app.ui.components.entrance
import id.libratamentum.app.ui.components.rememberEntranceGate
import id.libratamentum.app.ui.components.rememberMotionEnabled
import id.libratamentum.app.ui.theme.LocalLibratamentumColors
import id.libratamentum.app.util.Text
import java.time.LocalDate

@Composable
fun StatsScreen(store: LibratamentumStore, onBack: () -> Unit) {
    val data by store.state.collectAsStateWithLifecycle()
    val colors = LocalLibratamentumColors.current
    val motion = rememberMotionEnabled()
    val entrance = rememberEntranceGate(motion, maxIndex = 6, durationMillis = 320, staggerMillis = 16, tailMillis = 80)
    val alive = data.chapters.filter { it.deletedAt == null }
    val totalWords = alive.sumOf { Text.wordCount(it.body) }
    val daily = data.daily.associate { it.date to it.words }
    val today = LocalDate.now()
    val todayWords = daily[today.toString()] ?: 0
    val goal = data.settings.dailyGoal.coerceAtLeast(1)
    val streakStart = if (todayWords > 0) today else today.minusDays(1)
    var streak = 0
    var cursor = streakStart
    while ((daily[cursor.toString()] ?: 0) > 0) {
        streak++
        cursor = cursor.minusDays(1)
    }
    val days = (83 downTo 0).map { today.minusDays(it.toLong()) }
    val recent = alive.sortedByDescending { it.updatedAt }.take(5)
    val activeDays = data.daily.count { it.words > 0 }
    val week = (6 downTo 0).map { today.minusDays(it.toLong()) }
    val weekMax = week.maxOf { daily[it.toString()] ?: 0 }.coerceAtLeast(1)
    var editGoal by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = colors.bg,
        topBar = { LibratamentumTopBar("Statistik", subtitle = "Ritme menulismu", onBack = onBack) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(
                    Modifier
                        .entrance(
                            play = entrance,
                            index = 0,
                            from = EntranceFrom.BOTTOM,
                            distance = 10.dp,
                            durationMillis = 300,
                            staggerMillis = 16,
                            maxIndex = 6,
                            easing = LibratamentumEaseOut,
                        )
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.surface)
                        .padding(18.dp)
                ) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        // Angka bergulir naik dari nol saat layar pertama tampil.
                        AnimatedCount(
                            target = todayWords,
                            millis = 420,
                            style = MaterialTheme.typography.headlineLarge,
                            color = colors.ink,
                            fromZero = motion,
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            "/ $goal kata hari ini",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.muted,
                            modifier = Modifier.padding(bottom = 5.dp),
                        )
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { editGoal = true }) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = "Ubah target harian",
                                tint = colors.accent,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { (todayWords.toFloat() / goal).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = colors.accent,
                        trackColor = colors.bg,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (todayWords >= goal) "Target hari ini tercapai. Simpan energimu untuk besok."
                        else "${goal - todayWords} kata lagi menuju target. Tidak harus selesai hari ini.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                }
            }

            item {
                Row(
                    Modifier.entrance(
                        play = entrance,
                        index = 1,
                        from = EntranceFrom.TOP,
                        distance = 10.dp,
                        durationMillis = 240,
                        staggerMillis = 14,
                        maxIndex = 4,
                        easing = LibratamentumEaseSoft,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StatCard("Runtutan", "$streak hari", "hari berisi tulisan", Modifier.weight(1f))
                    StatCard("Hari aktif", "$activeDays", "hari ada tulisan", Modifier.weight(1f))
                }
            }
            item {
                Row(
                    Modifier.entrance(
                        play = entrance,
                        index = 2,
                        from = EntranceFrom.TOP,
                        distance = 10.dp,
                        durationMillis = 240,
                        staggerMillis = 14,
                        maxIndex = 4,
                        easing = LibratamentumEaseSoft,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StatCard("Total kata", "$totalWords", "seluruh pustaka", Modifier.weight(1f))
                    StatCard("Naskah", "${alive.size}", "aktif", Modifier.weight(1f))
                    StatCard("Buku", "${data.books.size}", "di rak", Modifier.weight(1f))
                }
            }

            item {
                Column(
                    Modifier
                        .entrance(
                            play = entrance,
                            index = 3,
                            from = EntranceFrom.START,
                            distance = 10.dp,
                            durationMillis = 240,
                            staggerMillis = 16,
                            maxIndex = 6,
                            easing = LibratamentumEaseStandard,
                        )
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.surface)
                        .padding(16.dp)
                ) {
                    Text("7 hari terakhir", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "Jumlah kata per hari. Batang kosong berarti belum menulis.",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        week.forEachIndexed { barIndex, day ->
                            val words = daily[day.toString()] ?: 0
                            val barHeight = (10 + 70 * (words.toFloat() / weekMax)).dp
                            Column(
                                Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    "$words",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.muted,
                                    maxLines = 1,
                                )
                                Spacer(Modifier.height(4.dp))
                                Box(
                                    Modifier.fillMaxWidth().height(80.dp),
                                    contentAlignment = Alignment.BottomCenter,
                                ) {
                                    GrowFromBottom(
                                        play = entrance,
                                        index = barIndex,
                                        durationMillis = 260,
                                        staggerMillis = 12,
                                        delayMillis = 150,
                                        maxIndex = 6,
                                    ) {
                                        Box(
                                            Modifier
                                                .fillMaxWidth()
                                                .height(barHeight)
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(
                                                    if (words > 0) colors.accent
                                                    else colors.border.copy(alpha = 0.30f)
                                                )
                                        )
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    dayLabel(day),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.muted,
                                )
                            }
                        }
                    }
                }
            }

            item {
                Column(
                    Modifier
                        .entrance(
                            play = entrance,
                            index = 4,
                            from = EntranceFrom.BOTTOM,
                            distance = 8.dp,
                            durationMillis = 260,
                            staggerMillis = 16,
                            maxIndex = 6,
                            easing = LibratamentumEaseOut,
                            scaleFrom = 0.985f,
                        )
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.surface)
                        .padding(16.dp)
                ) {
                    Text("12 minggu terakhir", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                    Spacer(Modifier.height(3.dp))
                    Text("Setiap kotak satu hari. Makin pekat, makin banyak kata.", style = MaterialTheme.typography.labelSmall, color = colors.muted)
                    Spacer(Modifier.height(12.dp))
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        days.chunked(7).forEach { week ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                week.forEach { day ->
                                    val words = daily[day.toString()] ?: 0
                                    val ratio = (words.toFloat() / goal).coerceIn(0f, 1f)
                                    val color = when {
                                        words == 0 -> colors.border.copy(alpha = 0.30f)
                                        ratio < 0.25f -> colors.accent.copy(alpha = 0.28f)
                                        ratio < 0.55f -> colors.accent.copy(alpha = 0.50f)
                                        ratio < 0.9f -> colors.accent.copy(alpha = 0.74f)
                                        else -> colors.accent
                                    }
                                    Box(
                                        Modifier
                                            .size(14.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(color)
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Sedikit", style = MaterialTheme.typography.labelSmall, color = colors.muted)
                        Spacer(Modifier.width(6.dp))
                        listOf(0.28f, 0.50f, 0.74f, 1f).forEach { alpha ->
                            Box(
                                Modifier
                                    .padding(horizontal = 2.dp)
                                    .size(10.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(colors.accent.copy(alpha = alpha))
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("Banyak", style = MaterialTheme.typography.labelSmall, color = colors.muted)
                    }
                }
            }

            item {
                Text(
                    "Terakhir disentuh",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                    modifier = Modifier
                        .entrance(
                            play = entrance,
                            index = 5,
                            from = EntranceFrom.START,
                            distance = 8.dp,
                            durationMillis = 200,
                            staggerMillis = 16,
                            maxIndex = 6,
                            easing = LibratamentumEaseStandard,
                        )
                        .padding(top = 5.dp),
                )
            }
            itemsIndexed(recent, key = { _, chapter -> chapter.id }) { index, chapter ->
                val book = data.books.firstOrNull { it.id == chapter.bookId }
                Row(
                    Modifier
                        .entrance(
                            play = entrance,
                            index = index + 6,
                            from = EntranceFrom.START,
                            distance = 8.dp,
                            durationMillis = 220,
                            staggerMillis = 12,
                            maxIndex = 5,
                            easing = LibratamentumEaseSoft,
                        )
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            chapter.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${book?.title ?: "Tanpa buku"} · ${Text.wordCount(chapter.body)} kata",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                    }
                    Text(
                        Text.relative(chapter.updatedAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                    )
                }
            }
        }
    }

    if (editGoal) {
        GoalDialog(
            current = goal,
            onDismiss = { editGoal = false },
            onSave = { value ->
                store.updateSettings { it.copy(dailyGoal = value) }
                editGoal = false
            },
        )
    }
}

@Composable
private fun GoalDialog(
    current: Int,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit,
) {
    val colors = LocalLibratamentumColors.current
    var draft by remember { mutableStateOf(current.toString()) }
    val parsed = draft.trim().toIntOrNull()
    val valid = parsed != null && parsed in 50..10_000
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.dialogEntrance(),
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        textContentColor = colors.muted,
        title = { Text("Target harian", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                Text(
                    "Target ini juga dipakai di Setelan dan menentukan warna peta panas.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
                Spacer(Modifier.height(12.dp))
                LibratamentumTextField(
                    value = draft,
                    onValueChange = { draft = it.filter { char -> char.isDigit() }.take(5) },
                    label = "Kata per hari",
                    placeholder = "500",
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    if (valid) "Antara 50 dan 10.000 kata." else "Isi angka 50 sampai 10.000.",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (valid) colors.muted else colors.danger,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { parsed?.let(onSave) },
                enabled = valid,
            ) {
                Text("Simpan", color = if (valid) colors.accent else colors.muted)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal", color = colors.muted) }
        },
    )
}

private fun dayLabel(day: LocalDate): String =
    listOf("Sen", "Sel", "Rab", "Kam", "Jum", "Sab", "Min")[day.dayOfWeek.value - 1]

@Composable
private fun StatCard(label: String, value: String, sub: String, modifier: Modifier = Modifier) {
    val colors = LocalLibratamentumColors.current
    Column(
        modifier
            .clip(RoundedCornerShape(15.dp))
            .background(colors.surface)
            .padding(15.dp)
    ) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = colors.muted)
        Spacer(Modifier.height(5.dp))
        Text(value, style = MaterialTheme.typography.headlineSmall, color = colors.ink, fontWeight = FontWeight.SemiBold)
        Text(sub, style = MaterialTheme.typography.labelSmall, color = colors.muted)
    }
}

package id.libratamentum.app.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.libratamentum.app.data.LibratamentumStore
import id.libratamentum.app.export.ExportFonts
import id.libratamentum.app.export.FontPack
import id.libratamentum.app.export.FontPacks
import id.libratamentum.app.ui.components.EntranceFrom
import id.libratamentum.app.ui.components.PrimaryButton
import id.libratamentum.app.ui.components.SecondaryButton
import id.libratamentum.app.ui.components.LibratamentumEaseSoft
import id.libratamentum.app.ui.components.LibratamentumEaseStandard
import id.libratamentum.app.ui.components.LibratamentumTopBar
import id.libratamentum.app.ui.components.entrance
import id.libratamentum.app.ui.components.rememberEntranceGate
import id.libratamentum.app.ui.components.rememberMotionEnabled
import id.libratamentum.app.ui.theme.LocalLibratamentumColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Daftar paket font. Jaringan hanya dipakai saat tombol Unduh ditekan.
 * Tanpa internet, unduhan berhenti dengan petunjuk membuka setelan jaringan.
 */
@Composable
fun FontPacksScreen(
    store: LibratamentumStore,
    onBack: () -> Unit,
) {
    val colors = LocalLibratamentumColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val data by store.state.collectAsStateWithLifecycle()
    val motion = rememberMotionEnabled()
    val screenEntrance = rememberEntranceGate(motion, maxIndex = 1, durationMillis = 220, staggerMillis = 12, tailMillis = 50)

    var packs by remember { mutableStateOf<List<FontPack>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var offline by remember { mutableStateOf(false) }
    val progress = remember { mutableStateMapOf<String, Float>() }
    var refresh by remember { mutableStateOf(0) }

    // Font yang sudah terpasang: kunci user:<nama>.
    val installed = remember(refresh, data.settings.exportFont) {
        ExportFonts.custom(context).associateBy { it.label.lowercase() }
    }
    // Daftar paket datang dari katalog; animasi dimulai saat daftar itu tiba.
    val packEntrance = rememberEntranceGate(
        animate = motion,
        key = packs,
        maxIndex = 4,
        durationMillis = 250,
        staggerMillis = 14,
        tailMillis = 60,
    )
    val installedEntrance = rememberEntranceGate(
        animate = motion,
        key = installed.keys,
        maxIndex = 1,
        durationMillis = 220,
        staggerMillis = 12,
        tailMillis = 50,
    )

    suspend fun load() {
        loading = true
        loadError = null
        val online = withContext(Dispatchers.IO) { FontPacks.online(context) }
        if (!online) {
            offline = true
            loading = false
            return
        }
        val result = withContext(Dispatchers.IO) { runCatching { FontPacks.catalog() } }
        result.onSuccess {
            packs = it
            offline = false
            loadError = null
        }.onFailure {
            loadError = it.message ?: "Katalog paket tidak bisa diunduh."
        }
        loading = false
    }

    // Muat sekali saat layar dibuka.
    LaunchedEffect(Unit) { load() }

    fun download(pack: FontPack) {
        scope.launch {
            if (!withContext(Dispatchers.IO) { FontPacks.online(context) }) {
                offline = true
                return@launch
            }
            progress[pack.key] = 0f
            val result = withContext(Dispatchers.IO) {
                runCatching { FontPacks.download(context, pack) { value -> progress[pack.key] = value } }
            }
            progress.remove(pack.key)
            result.onSuccess { refresh += 1 }
                .onFailure { loadError = it.message ?: "Paket font gagal dipasang." }
        }
    }

    Scaffold(
        containerColor = colors.bg,
        topBar = {
            LibratamentumTopBar("Paket font", subtitle = "Unduhan, sekali pasang", onBack = onBack)
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "Libratamentum tetap offline. Internet hanya dipakai saat kamu menekan Unduh. " +
                        "Setelah terpasang, font langsung bisa dipakai di editor dan ekspor.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                    modifier = Modifier.entrance(
                        play = screenEntrance,
                        index = 0,
                        from = EntranceFrom.TOP,
                        distance = 8.dp,
                        durationMillis = 200,
                        staggerMillis = 12,
                        maxIndex = 1,
                        easing = LibratamentumEaseStandard,
                    ),
                )
            }

            if (offline) {
                item {
                    PackCard {
                        Text("Kamu sedang offline", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Unduh paket font butuh internet. Nyalakan WiFi atau data seluler dulu, " +
                                "lalu coba lagi.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.muted,
                        )
                        Spacer(Modifier.height(12.dp))
                        PrimaryButton("Buka pengaturan jaringan", {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_WIRELESS_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                        SecondaryButton("Coba lagi", {
                            offline = false
                            scope.launch { load() }
                        }, modifier = Modifier.fillMaxWidth())
                    }
                }
            } else if (loading) {
                item {
                    Text(
                        "Memuat katalog…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                        modifier = Modifier.entrance(play = screenEntrance, index = 1, from = EntranceFrom.BOTTOM, distance = 8.dp, durationMillis = 200, staggerMillis = 12, maxIndex = 1, easing = LibratamentumEaseSoft),
                    )
                }
            } else if (packs.isNotEmpty()) {
                packs.forEachIndexed { index, pack ->
                    item(key = pack.key) {
                        val value = progress[pack.key]
                        PackCard(
                            modifier = Modifier.entrance(
                                play = packEntrance,
                                index = index,
                                from = EntranceFrom.BOTTOM,
                                distance = 12.dp,
                                durationMillis = 250,
                                staggerMillis = 14,
                                maxIndex = 4,
                                easing = LibratamentumEaseSoft,
                            ),
                        ) {
                            Text(pack.label, style = MaterialTheme.typography.titleMedium, color = colors.ink)
                            Spacer(Modifier.height(3.dp))
                            Text(pack.detail, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                pack.fonts.joinToString(" · ") + "  •  " + sizeLabel(pack.bytes),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.muted,
                            )
                            Spacer(Modifier.height(12.dp))
                            // Font terpasang dipakai lebih dulu. Kalau paket belum
                            // diunduh, pakai pratinjau kecil dari assets/fontpacks.
                            val sample = remember(pack.key, refresh) {
                                val installedFont = pack.fonts.firstNotNullOfOrNull { name ->
                                    installed[name.lowercase()]
                                }
                                installedFont?.file?.path?.let { path ->
                                    runCatching { ExportFonts.composeFamily(path) }.getOrNull()
                                } ?: ExportFonts.composeAssetFamily(
                                    context,
                                    "fontpacks/${pack.key}-preview.ttf",
                                )
                            }
                            Text(
                                "Menulis adalah cara berpikir. Libratamentum menemanimu.",
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = 19.sp,
                                    fontFamily = sample,
                                ),
                                color = colors.ink,
                            )
                            Spacer(Modifier.height(12.dp))
                            when {
                                value != null -> Column {
                                    LinearProgressIndicator(
                                        progress = { value },
                                        modifier = Modifier.fillMaxWidth(),
                                        color = colors.accent,
                                        trackColor = colors.border.copy(alpha = 0.4f),
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        "Mengunduh ${(value * 100).toInt()}%",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.muted,
                                    )
                                }
                                pack.url.isEmpty() -> Text(
                                    "Paket ini belum bisa diunduh.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.muted,
                                )
                                else -> {
                                    val allInstalled = pack.fonts.all { installed.containsKey(it.lowercase()) }
                                    if (allInstalled) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                "Terpasang",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = colors.accent,
                                            )
                                        }
                                    } else {
                                        PrimaryButton("Unduh", { download(pack) }, modifier = Modifier.fillMaxWidth())
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (loadError != null) {
                item {
                    PackCard(
                        modifier = Modifier.entrance(
                            play = packEntrance,
                            index = 0,
                            from = EntranceFrom.BOTTOM,
                            distance = 12.dp,
                            durationMillis = 250,
                            staggerMillis = 14,
                            maxIndex = 4,
                            easing = LibratamentumEaseSoft,
                        ),
                    ) {
                        Text("Gagal memuat", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                        Spacer(Modifier.height(4.dp))
                        Text(loadError ?: "", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                        Spacer(Modifier.height(12.dp))
                        SecondaryButton("Coba lagi", { scope.launch { load() } }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            if (installed.isNotEmpty()) {
                item {
                    SectionTitle(
                        "Font terpasang",
                        Modifier.entrance(play = installedEntrance, index = 0, from = EntranceFrom.START, distance = 8.dp, durationMillis = 200, staggerMillis = 12, maxIndex = 1, easing = LibratamentumEaseStandard),
                    )
                }
                item {
                    PackCard(
                        modifier = Modifier.entrance(
                            play = installedEntrance,
                            index = 1,
                            from = EntranceFrom.BOTTOM,
                            distance = 10.dp,
                            durationMillis = 220,
                            staggerMillis = 12,
                            maxIndex = 1,
                            easing = LibratamentumEaseSoft,
                        ),
                    ) {
                        installed.values.sortedBy { it.label.lowercase() }.forEach { font ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        store.updateSettings { it.copy(exportFont = font.key) }
                                    }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    font.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (data.settings.exportFont == font.key) colors.accent else colors.ink,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Ketuk untuk memakai font ini di PDF, EPUB, dan gambar.",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = LocalLibratamentumColors.current.muted,
        modifier = modifier.padding(top = 8.dp, start = 2.dp),
    )
}

@Composable
private fun PackCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = LocalLibratamentumColors.current
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .padding(16.dp),
    ) { content() }
}

private fun sizeLabel(bytes: Long): String {
    if (bytes <= 0) return ""
    return if (bytes < 1_000_000) "${(bytes + 999) / 1000} KB"
    else String.format(java.util.Locale("id", "ID"), "%.1f MB", bytes / 1_000_000f)
}

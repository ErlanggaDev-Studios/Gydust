package id.gydust.app.ui.screens

// Bagian setelan lainnya: sinkronisasi cloud, folder ekspor, zona bahaya, dan tentang.

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.gydust.app.data.Settings
import id.gydust.app.data.AuthorProfile
import id.gydust.app.data.GydustStore
import id.gydust.app.export.ExportFolder
import id.gydust.app.export.BookExport
import id.gydust.app.export.ExportFonts
import id.gydust.app.ui.components.ConfirmDialog
import id.gydust.app.ui.components.DONE_MILLIS
import id.gydust.app.ui.components.DangerButton
import id.gydust.app.ui.components.EntranceFrom
import id.gydust.app.ui.components.ExportSheet
import id.gydust.app.ui.components.PrimaryButton
import id.gydust.app.ui.components.TypeToConfirmDialog
import id.gydust.app.ui.components.SecondaryButton
import id.gydust.app.ui.components.GydustEaseSoft
import id.gydust.app.ui.components.GydustEaseStandard
import id.gydust.app.ui.components.GydustTextField
import id.gydust.app.ui.components.GydustTopBar
import id.gydust.app.ui.components.entrance
import id.gydust.app.ui.components.rememberEntranceGate
import id.gydust.app.ui.components.rememberMotionEnabled
import id.gydust.app.ui.theme.LocalGydustColors
import id.gydust.app.ui.theme.GydustColors
import id.gydust.app.ui.theme.GydustPalettes
import id.gydust.app.util.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

import androidx.compose.foundation.lazy.LazyListScope

internal fun LazyListScope.settingsMoreSection(
    entrance: Boolean,
    colors: GydustColors,
    store: GydustStore,
    context: Context,
    settings: Settings,
    onSync: () -> Unit,
    onPickExportFolder: () -> Unit,
    onReset: () -> Unit,
) {
            item { SettingsSectionLabel("Sinkronisasi", Modifier.entrance(play = entrance, index = 9, from = EntranceFrom.START, distance = 6.dp, durationMillis = 180, staggerMillis = 10, maxIndex = 6, easing = GydustEaseStandard)) }
            item {
                SettingCard(modifier = Modifier.entrance(play = entrance, index = 10, from = EntranceFrom.TOP, distance = 8.dp, durationMillis = 230, staggerMillis = 10, maxIndex = 6, easing = GydustEaseSoft)) {
                    Text("Cadangan ke cloud sendiri", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Salin cadangan JSON ke Google Drive, Dropbox, WebDAV, repo GitHub privat, " +
                            "atau perangkat lain di Wi-Fi yang sama. Tidak ada server Gydust.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        when {
                            !settings.sync.enabled -> "Belum aktif"
                            settings.sync.lastError.isNotBlank() -> "Gagal: ${settings.sync.lastError}"
                            settings.sync.provider == "drive" && settings.sync.lastSyncAt > 0 ->
                                "Tersambung. Sinkron terakhir: ${Text.relative(settings.sync.lastSyncAt)}"
                            settings.sync.provider == "drive" -> "Tersambung ke Google Drive"
                            settings.sync.lastSyncAt > 0 ->
                                "Sinkron terakhir: ${Text.relative(settings.sync.lastSyncAt)}"
                            else -> "Aktif, belum pernah sinkron"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (settings.sync.lastError.isBlank()) colors.accent else colors.danger,
                    )
                    Spacer(Modifier.height(8.dp))
                    SecondaryButton(
                        "Atur sinkronisasi",
                        onClick = onSync,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            item { SettingsSectionLabel("Folder ekspor", Modifier.entrance(play = entrance, index = 11, from = EntranceFrom.START, distance = 6.dp, durationMillis = 180, staggerMillis = 10, maxIndex = 6, easing = GydustEaseStandard)) }
            item {
                SettingCard(modifier = Modifier.entrance(play = entrance, index = 12, from = EntranceFrom.TOP, distance = 8.dp, durationMillis = 230, staggerMillis = 10, maxIndex = 6, easing = GydustEaseSoft)) {
                    Text("Semua ekspor ke satu folder", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Pilih satu folder, misalnya Documents/Gydust atau folder Google Drive. " +
                            "PDF, Word, EPUB, HTML, gambar, Markdown, dan TXT langsung masuk ke sana " +
                            "tanpa dialog simpan. Berkas dengan nama sama ditimpa.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (settings.exportFolder.isNotBlank()) {
                            "Folder: ${ExportFolder.label(settings.exportFolder)}"
                        } else {
                            "Folder: belum dipilih. Gydust akan bertanya sekali saat ekspor pertama."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (settings.exportFolder.isNotBlank()) colors.accent else colors.muted,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryButton(
                            if (settings.exportFolder.isBlank()) "Pilih folder" else "Ganti folder",
                            onClick = { onPickExportFolder() },
                            modifier = Modifier.weight(1f),
                        )
                        if (settings.exportFolder.isNotBlank()) {
                            SecondaryButton(
                                "Lepas",
                                onClick = { store.updateSettings { it.copy(exportFolder = "") } },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Kalau dilepas, Gydust bertanya lokasi setiap kali ekspor.",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                    )
                }
            }

            item { SettingsSectionLabel("Zona bahaya", Modifier.entrance(play = entrance, index = 13, from = EntranceFrom.START, distance = 6.dp, durationMillis = 180, staggerMillis = 10, maxIndex = 6, easing = GydustEaseStandard)) }
            item {
                SettingCard(modifier = Modifier.entrance(play = entrance, index = 14, from = EntranceFrom.TOP, distance = 8.dp, durationMillis = 230, staggerMillis = 10, maxIndex = 6, easing = GydustEaseSoft)) {
                    Text(
                        "Hapus semua data",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.danger,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Seluruh buku, naskah, riwayat, dan statistik dihapus dari perangkat. " +
                            "Buat cadangan lebih dulu.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                    Spacer(Modifier.height(12.dp))
                    DangerButton(
                        text = "Hapus semua data",
                        onClick = onReset,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            item { SettingsSectionLabel("Tentang", Modifier.entrance(play = entrance, index = 15, from = EntranceFrom.START, distance = 6.dp, durationMillis = 180, staggerMillis = 10, maxIndex = 6, easing = GydustEaseStandard)) }
            item {
                SettingCard(modifier = Modifier.entrance(play = entrance, index = 16, from = EntranceFrom.TOP, distance = 8.dp, durationMillis = 230, staggerMillis = 10, maxIndex = 6, easing = GydustEaseSoft)) {
                    Text("Gydust $GYDUST_VERSION", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Editor menulis untuk naskah panjang. Tulis buku, cerpen, puisi, atau catatan " +
                            "harian tanpa gangguan.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Semua tulisan tinggal di HP-mu sebagai berkas JSON. Tidak ada akun dan tidak ada " +
                            "analitik. Internet hanya dipakai saat kamu mengunduh paket font.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Aplikasi ini dibuat oleh Erlangga Dev Studios dengan Kotlin dan Jetpack Compose. " +
                            "Kodenya terbuka, jadi siapa pun bisa membaca dan memeriksanya.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Data tidak dienkripsi dan tidak ada kunci aplikasi. Jangan simpan tulisan rahasia " +
                            "di perangkat yang tidak aman.",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("Dukung Gydust", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Gydust tetap gratis tanpa iklan. Kalau mau, kamu bisa memberi dukungan lewat Trakteer.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                    Spacer(Modifier.height(8.dp))
                    SecondaryButton(
                        "Buka Trakteer",
                        onClick = { openUrl(context, "https://trakteer.id/erlanggadev_studio/tip?open=true") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    LinkRow(
                        label = "GitHub",
                        value = "ErlanggaDev-Studios",
                        onClick = { openUrl(context, "https://github.com/ErlanggaDev-Studios") },
                    )
                    LinkRow(
                        label = "Kode sumber",
                        value = "ErlanggaDev-Studios/Libratamentum",
                        onClick = { openUrl(context, "https://github.com/ErlanggaDev-Studios/Libratamentum") },
                    )
                }
            }
}

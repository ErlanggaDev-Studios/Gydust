package id.libratamentum.app.ui.screens

// Bagian setelan data: cadangan JSON, pulihkan, ekspor pustaka, cadangan otomatis, dan sampah.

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
import id.libratamentum.app.data.Settings
import id.libratamentum.app.data.AuthorProfile
import id.libratamentum.app.data.LibratamentumStore
import id.libratamentum.app.export.ExportFolder
import id.libratamentum.app.export.BookExport
import id.libratamentum.app.export.ExportFonts
import id.libratamentum.app.ui.components.ConfirmDialog
import id.libratamentum.app.ui.components.DONE_MILLIS
import id.libratamentum.app.ui.components.DangerButton
import id.libratamentum.app.ui.components.EntranceFrom
import id.libratamentum.app.ui.components.ExportSheet
import id.libratamentum.app.ui.components.PrimaryButton
import id.libratamentum.app.ui.components.TypeToConfirmDialog
import id.libratamentum.app.ui.components.SecondaryButton
import id.libratamentum.app.ui.components.LibratamentumEaseSoft
import id.libratamentum.app.ui.components.LibratamentumEaseStandard
import id.libratamentum.app.ui.components.LibratamentumTextField
import id.libratamentum.app.ui.components.LibratamentumTopBar
import id.libratamentum.app.ui.components.entrance
import id.libratamentum.app.ui.components.rememberEntranceGate
import id.libratamentum.app.ui.components.rememberMotionEnabled
import id.libratamentum.app.ui.theme.LocalLibratamentumColors
import id.libratamentum.app.ui.theme.LibratamentumColors
import id.libratamentum.app.ui.theme.LibratamentumPalettes
import id.libratamentum.app.util.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

import androidx.compose.foundation.lazy.LazyListScope

internal fun LazyListScope.settingsDataSection(
    entrance: Boolean,
    colors: LibratamentumColors,
    store: LibratamentumStore,
    context: Context,
    settings: Settings,
    backupDone: Boolean,
    trashCount: Int,
    onBackupJson: () -> Unit,
    onRestore: () -> Unit,
    onShowExport: () -> Unit,
    onPickBackupFolder: () -> Unit,
    onTrash: () -> Unit,
) {
            item { SettingsSectionLabel("Data", Modifier.entrance(play = entrance, index = 7, from = EntranceFrom.START, distance = 6.dp, durationMillis = 180, staggerMillis = 10, maxIndex = 6, easing = LibratamentumEaseStandard)) }
            item {
                SettingCard(modifier = Modifier.entrance(play = entrance, index = 8, from = EntranceFrom.TOP, distance = 8.dp, durationMillis = 230, staggerMillis = 10, maxIndex = 6, easing = LibratamentumEaseSoft)) {
                    Text("Cadangan lokal", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Data tinggal di perangkat ini. Buat cadangan JSON sebelum membersihkan data aplikasi atau berganti ponsel.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (settings.lastBackupAt > 0) {
                            "Cadangan terakhir: ${Text.relative(settings.lastBackupAt)}"
                        } else {
                            "Cadangan terakhir: belum pernah"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (settings.lastBackupAt > 0) colors.muted else colors.danger,
                    )

                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Tombol berubah jadi centang 1,2 detik setelah berkas tersimpan.
                        SecondaryButton(
                            "Cadangkan JSON",
                            done = backupDone,
                            onClick = {
                                onBackupJson()
                            },
                            modifier = Modifier.weight(1f),
                        )
                        SecondaryButton(
                            "Pulihkan",
                            onClick = { onRestore() },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    SecondaryButton(
                        "Ekspor pustaka",
                        onClick = onShowExport,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Cadangan otomatis",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.ink,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Libratamentum menulis satu berkas cadangan ke folder pilihanmu, misalnya " +
                            "Documents/LibratamentumBackup atau folder Google Drive. Berkas itu ditimpa " +
                            "otomatis tiap ada perubahan dan saat aplikasi ditutup, tanpa menekan simpan. " +
                            "Tulisan tetap aman saat aplikasi di-uninstall atau data aplikasi dibersihkan.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                    Spacer(Modifier.height(10.dp))
                    SettingSwitch(
                        label = "Aktifkan cadangan otomatis",
                        detail = "Satu berkas libratamentum-cadangan.json di folder itu. " +
                            "Libratamentum menimpanya sendiri tiap ada perubahan dan saat aplikasi ditutup, " +
                            "jadi berkas tidak berganda.",
                        checked = settings.autoBackup,
                        onChange = { on ->
                            if (on && settings.backupFolder.isBlank()) {
                                onPickBackupFolder()
                            } else {
                                store.updateSettings { it.copy(autoBackup = on) }
                            }
                        },
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (settings.backupFolder.isNotBlank()) {
                            "Folder: ${backupFolderLabel(settings.backupFolder)}"
                        } else {
                            "Folder: belum dipilih"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryButton(
                            if (settings.backupFolder.isBlank()) "Pilih folder" else "Ganti folder",
                            onClick = { onPickBackupFolder() },
                            modifier = Modifier.weight(1f),
                        )
                        SecondaryButton(
                            "Cadangkan sekarang",
                            onClick = {
                                if (settings.backupFolder.isBlank()) {
                                    onPickBackupFolder()
                                } else if (store.backupFresh()) {
                                    Toast.makeText(context, "Cadangan diperbarui.", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(
                                        context,
                                        store.backupFailure().ifBlank { "Cadangan gagal ditulis." },
                                        Toast.LENGTH_LONG,
                                    ).show()
                                }
                            },
                            enabled = settings.backupFolder.isNotBlank(),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onTrash)
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Sampah",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.ink,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "$trashCount naskah",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                    }
                }
            }

}

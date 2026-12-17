package id.libratamentum.app.ui.screens

// Bagian setelan huruf ekspor: pilih huruf, font milikmu, impor font, dan opsi tanya.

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
import id.libratamentum.app.export.ExportFont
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

internal fun LazyListScope.settingsFontSection(
    entrance: Boolean,
    colors: LibratamentumColors,
    store: LibratamentumStore,
    settings: Settings,
    customFonts: List<ExportFont>,
    onFontPacks: () -> Unit,
    onImportFont: () -> Unit,
    onRemoveFont: (String) -> Unit,
) {
            item { SettingsSectionLabel("Huruf ekspor", Modifier.entrance(play = entrance, index = 5, from = EntranceFrom.START, distance = 6.dp, durationMillis = 180, staggerMillis = 10, maxIndex = 6, easing = LibratamentumEaseStandard)) }
            item {
                SettingCard(modifier = Modifier.entrance(play = entrance, index = 6, from = EntranceFrom.TOP, distance = 8.dp, durationMillis = 230, staggerMillis = 10, maxIndex = 6, easing = LibratamentumEaseSoft)) {
                    Text("Huruf untuk berkas ekspor", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Dipakai di PDF, EPUB, dan gambar. Naskah dan editor tidak berubah.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ExportFonts.bundled.forEach { font ->
                            FilterChip(
                                selected = settings.exportFont == font.key,
                                onClick = {
                                    store.updateSettings { it.copy(exportFont = font.key) }
                                },
                                label = { Text(font.label) },
                                colors = filterChipColors(),
                            )
                        }
                    }

                    if (customFonts.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "Font editor",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(
                                selected = settings.editorFontKey.isEmpty(),
                                onClick = { store.updateSettings { it.copy(editorFontKey = "") } },
                                label = { Text("Bawaan") },
                                colors = filterChipColors(),
                            )
                            customFonts.forEach { font ->
                                FilterChip(
                                    selected = settings.editorFontKey == font.key,
                                    onClick = { store.updateSettings { it.copy(editorFontKey = font.key) } },
                                    label = { Text(font.label) },
                                    colors = filterChipColors(),
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "Font milikmu",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                        customFonts.forEach { font ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        store.updateSettings { it.copy(exportFont = font.key) }
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    font.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (settings.exportFont == font.key) colors.accent else colors.ink,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(onClick = { onRemoveFont(font.key) }) {
                                    Icon(Icons.Default.Close, contentDescription = "Hapus font", tint = colors.muted)
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    SecondaryButton(
                        "Paket font",
                        onClick = onFontPacks,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    SecondaryButton(
                        "Impor font (TTF/OTF)",
                        onClick = { onImportFont() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Bisa pilih beberapa berkas sekaligus, maksimal ${ExportFonts.MAX_CUSTOM} font.",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                    )
                    SettingSwitch(
                        label = "Tanya setiap ekspor",
                        detail = "Kalau dimatikan, huruf terpilih langsung dipakai.",
                        checked = settings.exportFont == ExportFonts.ASK,
                        onChange = { ask ->
                            store.updateSettings {
                                it.copy(
                                    exportFont = if (ask) ExportFonts.ASK else ExportFonts.defaultKey(),
                                )
                            }
                        },
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "DOCX dan HTML memakai huruf standar berkasnya, jadi huruf ekspor tidak " +
                            "berlaku di kedua format itu. PDF, EPUB, dan gambar tetap mengikuti huruf pilihan.",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Huruf bawaan: Literata, EB Garamond, Lora, Merriweather, Crimson Pro. " +
                            "Semuanya berlisensi SIL Open Font License.",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                    )
                }
            }

}

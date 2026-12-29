package id.gydust.app.ui.screens

// Bagian setelan tampilan: tema, huruf editor, ukuran, jarak, target, dan frasa cepat.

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

internal fun LazyListScope.settingsAppearanceSection(
    entrance: Boolean,
    colors: GydustColors,
    store: GydustStore,
    settings: Settings,
) {
            item { SettingsSectionLabel("Tampilan", Modifier.entrance(play = entrance, index = 3, from = EntranceFrom.START, distance = 6.dp, durationMillis = 180, staggerMillis = 10, maxIndex = 6, easing = GydustEaseStandard)) }
            item {
                SettingCard(modifier = Modifier.entrance(play = entrance, index = 4, from = EntranceFrom.TOP, distance = 8.dp, durationMillis = 230, staggerMillis = 10, maxIndex = 6, easing = GydustEaseSoft)) {
                    Text("Tema", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GydustPalettes.forEach { palette ->
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.bg)
                                    .border(
                                        width = if (settings.theme == palette.key) 2.dp else 1.dp,
                                        color = if (settings.theme == palette.key) palette.accent else palette.border,
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .clickable {
                                        store.updateSettings { it.copy(theme = palette.key) }
                                    }
                                    .padding(vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(
                                    Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(palette.accent)
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    palette.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.ink,
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(18.dp))
                    Text(
                        "Jenis huruf editor",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.ink,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("serif" to "Serif", "sans" to "Sans", "mono" to "Mono").forEach { (key, label) ->
                            FilterChip(
                                selected = settings.font == key,
                                onClick = { store.updateSettings { it.copy(font = key) } },
                                label = { Text(label) },
                                colors = filterChipColors(),
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    SettingSlider(
                        label = "Ukuran huruf",
                        value = "${settings.fontSize.toInt()} sp",
                        valueFloat = settings.fontSize,
                        range = 14f..26f,
                        onChange = { value -> store.updateSettings { it.copy(fontSize = value) } },
                    )
                    SettingSlider(
                        label = "Jarak baris",
                        value = String.format(Locale("id", "ID"), "%.2f", settings.lineHeight),
                        valueFloat = settings.lineHeight,
                        range = 1.3f..2.4f,
                        onChange = { value -> store.updateSettings { it.copy(lineHeight = value) } },
                    )
                    SettingSlider(
                        label = "Lebar naskah",
                        value = "${settings.widthDp} dp",
                        valueFloat = settings.widthDp.toFloat(),
                        range = 480f..960f,
                        onChange = { value ->
                            store.updateSettings { it.copy(widthDp = (value / 40).toInt() * 40) }
                        },
                    )
                    SettingSlider(
                        label = "Jarak antarparagraf (pratinjau)",
                        value = String.format(Locale("id", "ID"), "%.1f", settings.paragraphSpacing),
                        valueFloat = settings.paragraphSpacing,
                        range = 0f..1.5f,
                        onChange = { value ->
                            store.updateSettings { it.copy(paragraphSpacing = (value * 10).toInt() / 10f) }
                        },
                    )
                    SettingSlider(
                        label = "Target kata harian",
                        value = "${settings.dailyGoal} kata",
                        valueFloat = settings.dailyGoal.toFloat(),
                        range = 100f..2000f,
                        onChange = { value ->
                            store.updateSettings {
                                it.copy(
                                    dailyGoal = (value / 50).toInt() * 50,
                                    sync = it.sync.copy(portableUpdatedAt = System.currentTimeMillis()),
                                )
                            }
                        },
                    )
                    SettingSwitch(
                        label = "Garis bantu baris",
                        detail = "Garis tipis di bawah tiap baris naskah.",
                        checked = settings.rulings,
                        onChange = { value -> store.updateSettings { it.copy(rulings = value) } },
                    )

                    Spacer(Modifier.height(18.dp))
                    Text("Frasa cepat", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "Frasa tampil di bilah editor. Ketuk × untuk menghapus.",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                    )
                    settings.phrases.forEach { phrase ->
                        Row(
                            Modifier.fillMaxWidth().padding(top = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                phrase,
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.ink,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { store.removePhrase(phrase) }) {
                                Icon(Icons.Default.Close, contentDescription = "Hapus frasa", tint = colors.muted)
                            }
                        }
                    }
                    var newPhrase by remember { mutableStateOf("") }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            GydustTextField(
                                value = newPhrase,
                                onValueChange = { newPhrase = it },
                                label = "Frasa baru",
                            )
                        }
                        TextButton(
                            onClick = {
                                store.addPhrase(newPhrase)
                                newPhrase = ""
                            },
                            enabled = newPhrase.isNotBlank(),
                        ) {
                            Text(
                                "Tambah",
                                color = if (newPhrase.isNotBlank()) colors.accent else colors.muted,
                            )
                        }
                    }
                }
            }

}

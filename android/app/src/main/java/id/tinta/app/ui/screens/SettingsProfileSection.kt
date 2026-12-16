package id.tinta.app.ui.screens

// Bagian setelan profil penulis: banner gratis dan isian nama pena.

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
import id.tinta.app.data.Settings
import id.tinta.app.data.AuthorProfile
import id.tinta.app.data.TintaStore
import id.tinta.app.export.ExportFolder
import id.tinta.app.export.BookExport
import id.tinta.app.export.ExportFonts
import id.tinta.app.ui.components.ConfirmDialog
import id.tinta.app.ui.components.DONE_MILLIS
import id.tinta.app.ui.components.DangerButton
import id.tinta.app.ui.components.EntranceFrom
import id.tinta.app.ui.components.ExportSheet
import id.tinta.app.ui.components.PrimaryButton
import id.tinta.app.ui.components.TypeToConfirmDialog
import id.tinta.app.ui.components.SecondaryButton
import id.tinta.app.ui.components.TintaEaseSoft
import id.tinta.app.ui.components.TintaEaseStandard
import id.tinta.app.ui.components.TintaTextField
import id.tinta.app.ui.components.TintaTopBar
import id.tinta.app.ui.components.entrance
import id.tinta.app.ui.components.rememberEntranceGate
import id.tinta.app.ui.components.rememberMotionEnabled
import id.tinta.app.ui.theme.LocalTintaColors
import id.tinta.app.ui.theme.TintaColors
import id.tinta.app.ui.theme.TintaPalettes
import id.tinta.app.util.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

import androidx.compose.foundation.lazy.LazyListScope

internal fun LazyListScope.settingsProfileSection(
    entrance: Boolean,
    colors: TintaColors,
    store: TintaStore,
    profile: AuthorProfile,
) {
            item {
                Column(
                    Modifier
                        .entrance(
                            play = entrance,
                            index = 0,
                            from = EntranceFrom.START,
                            distance = 12.dp,
                            durationMillis = 280,
                            staggerMillis = 10,
                            maxIndex = 6,
                            easing = TintaEaseSoft,
                        )
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.accentSoft)
                        .padding(18.dp)
                ) {
                    Text(
                        "Gratis selamanya. Bukan uji coba.",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.accent,
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        "Riwayat, pencarian, Markdown, ekspor, dan seluruh tema terbuka tanpa akun, iklan, atau kunci fitur.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                }
            }

            item { SettingsSectionLabel("Profil penulis", Modifier.entrance(play = entrance, index = 1, from = EntranceFrom.START, distance = 6.dp, durationMillis = 180, staggerMillis = 10, maxIndex = 6, easing = TintaEaseStandard)) }
            item {
                SettingCard(modifier = Modifier.entrance(play = entrance, index = 2, from = EntranceFrom.TOP, distance = 8.dp, durationMillis = 230, staggerMillis = 10, maxIndex = 6, easing = TintaEaseSoft)) {
                    Text("Nama pena", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Nama ini dipakai sebagai penulis di sampul dan berkas ekspor buku yang belum " +
                            "punya nama penulis sendiri.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                    Spacer(Modifier.height(12.dp))
                    TintaTextField(
                        value = profile.penName,
                        onValueChange = { value ->
                            store.updateProfile { it.copy(penName = value.take(60)) }
                        },
                        label = "Nama pena",
                        placeholder = "Nama yang tercetak di buku",
                    )
                    Spacer(Modifier.height(10.dp))
                    TintaTextField(
                        value = profile.fullName,
                        onValueChange = { value ->
                            store.updateProfile { it.copy(fullName = value.take(80)) }
                        },
                        label = "Nama lengkap (opsional)",
                        placeholder = "Nama asli untuk catatanmu",
                    )
                    Spacer(Modifier.height(10.dp))
                    TintaTextField(
                        value = profile.bio,
                        onValueChange = { value ->
                            store.updateProfile { it.copy(bio = value.take(300)) }
                        },
                        label = "Tentang penulis (opsional)",
                        placeholder = "Satu atau dua kalimat",
                        singleLine = false,
                        minLines = 3,
                    )
                }
            }

}

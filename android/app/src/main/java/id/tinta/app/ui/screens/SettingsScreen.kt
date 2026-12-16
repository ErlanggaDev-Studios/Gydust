package id.tinta.app.ui.screens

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
import id.tinta.app.ui.theme.TintaPalettes
import id.tinta.app.util.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun SettingsScreen(
    store: TintaStore,
    onBack: () -> Unit,
    onTrash: () -> Unit,
    onFontPacks: () -> Unit,
    onSync: () -> Unit,
) {
    val data by store.state.collectAsStateWithLifecycle()
    val colors = LocalTintaColors.current
    val context = LocalContext.current
    val motion = rememberMotionEnabled()
    val entrance = rememberEntranceGate(motion, maxIndex = 6, durationMillis = 240, staggerMillis = 10, tailMillis = 50)
    val settings = data.settings
    val profile = settings.profile
    var confirmReset by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf<String?>(null) }
    var backupText by remember { mutableStateOf("") }
    // true sesudah berkas cadangan tertulis, supaya tombol menampilkan centang.
    var backupDone by remember { mutableStateOf(false) }
    var showExport by remember { mutableStateOf(false) }
    val trashCount = data.chapters.count { it.deletedAt != null }
    val scope = rememberCoroutineScope()
    var fontRefresh by remember { mutableStateOf(0) }
    val customFonts = remember(fontRefresh, settings.exportFont) {
        ExportFonts.custom(context)
    }

    val backupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(backupText.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                // Simpan waktu cadangan supaya pengingat di halaman utama tahu kapan terakhir.
                store.updateSettings { it.copy(lastBackupAt = System.currentTimeMillis()) }
                backupDone = true
                scope.launch {
                    delay(DONE_MILLIS)
                    backupDone = false
                }
                Toast.makeText(context, "Cadangan JSON tersimpan.", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, "Gagal menyimpan cadangan.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val exportFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            store.updateSettings { it.copy(exportFolder = uri.toString()) }
            Toast.makeText(
                context,
                "Folder ekspor: ${ExportFolder.label(uri.toString())}.",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    val backupFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            store.updateSettings {
                it.copy(
                    autoBackup = true,
                    backupFolder = uri.toString(),
                    backupDocUri = "",
                )
            }
            // Berkas yang sudah ada di folder itu ditimpa, bukan dibuat baru.
            val saved = store.backupFresh()
            Toast.makeText(
                context,
                if (saved) "Cadangan otomatis aktif."
                else "Folder dipilih, tetapi cadangan belum bisa ditulis.",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.onSuccess { importText = it }
                .onFailure {
                    Toast.makeText(context, "Gagal membaca berkas.", Toast.LENGTH_SHORT).show()
                }
        }
    }

    val fontLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                var imported = 0
                var duplicates = 0
                var skipped = 0
                var full = false
                var failure: String? = null
                withContext(Dispatchers.IO) {
                    for (uri in uris) {
                        val used = ExportFonts.custom(context).size
                        if (used >= ExportFonts.MAX_CUSTOM) {
                            full = true
                            break
                        }
                        // Berkas selain TTF/OTF dilewati, tidak diimpor.
                        if (!ExportFonts.isFontFile(context, uri)) {
                            skipped += 1
                            continue
                        }
                        val fontName = ExportFonts.displayName(context, uri) ?: "Font ${used + 1}"
                        ExportFonts.import(context, uri, fontName)
                            .onSuccess { if (it.duplicate) duplicates += 1 else imported += 1 }
                            .onFailure { failure = it.message ?: "Gagal mengimpor font." }
                    }
                }
                fontRefresh += 1
                val notes = mutableListOf<String>()
                if (imported > 0) notes += "$imported font diimpor."
                if (duplicates > 0) notes += "$duplicates font sudah ada, tidak diimpor lagi."
                if (skipped > 0) notes += "$skipped berkas bukan OTF/TTF tidak ikut."
                if (full) notes += "Maksimal ${ExportFonts.MAX_CUSTOM} font. Hapus satu dulu."
                if (notes.isEmpty()) notes += failure ?: "Tidak ada font yang diimpor."
                Toast.makeText(context, notes.joinToString(" "), Toast.LENGTH_LONG).show()
            }
        }
    }

    fun removeFont(key: String) {
        ExportFonts.remove(context, key)
        fontRefresh += 1
        if (settings.exportFont == key) {
            store.updateSettings { it.copy(exportFont = ExportFonts.ASK) }
        }
    }

    Scaffold(
        containerColor = colors.bg,
        topBar = { TintaTopBar("Setelan", subtitle = "Semua terbuka", onBack = onBack) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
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

            item { SectionLabel("Profil penulis", Modifier.entrance(play = entrance, index = 1, from = EntranceFrom.START, distance = 6.dp, durationMillis = 180, staggerMillis = 10, maxIndex = 6, easing = TintaEaseStandard)) }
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

            item { SectionLabel("Tampilan", Modifier.entrance(play = entrance, index = 3, from = EntranceFrom.START, distance = 6.dp, durationMillis = 180, staggerMillis = 10, maxIndex = 6, easing = TintaEaseStandard)) }
            item {
                SettingCard(modifier = Modifier.entrance(play = entrance, index = 4, from = EntranceFrom.TOP, distance = 8.dp, durationMillis = 230, staggerMillis = 10, maxIndex = 6, easing = TintaEaseSoft)) {
                    Text("Tema", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TintaPalettes.forEach { palette ->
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
                            store.updateSettings { it.copy(dailyGoal = (value / 50).toInt() * 50) }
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
                            TintaTextField(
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

            item { SectionLabel("Huruf ekspor", Modifier.entrance(play = entrance, index = 5, from = EntranceFrom.START, distance = 6.dp, durationMillis = 180, staggerMillis = 10, maxIndex = 6, easing = TintaEaseStandard)) }
            item {
                SettingCard(modifier = Modifier.entrance(play = entrance, index = 6, from = EntranceFrom.TOP, distance = 8.dp, durationMillis = 230, staggerMillis = 10, maxIndex = 6, easing = TintaEaseSoft)) {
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
                                IconButton(onClick = { removeFont(font.key) }) {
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
                        onClick = { fontLauncher.launch(arrayOf("*/*")) },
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

            item { SectionLabel("Data", Modifier.entrance(play = entrance, index = 7, from = EntranceFrom.START, distance = 6.dp, durationMillis = 180, staggerMillis = 10, maxIndex = 6, easing = TintaEaseStandard)) }
            item {
                SettingCard(modifier = Modifier.entrance(play = entrance, index = 8, from = EntranceFrom.TOP, distance = 8.dp, durationMillis = 230, staggerMillis = 10, maxIndex = 6, easing = TintaEaseSoft)) {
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
                                backupText = store.exportJson()
                                backupLauncher.launch("tinta-cadangan.json")
                            },
                            modifier = Modifier.weight(1f),
                        )
                        SecondaryButton(
                            "Pulihkan",
                            onClick = { importLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    SecondaryButton(
                        "Ekspor pustaka",
                        onClick = { showExport = true },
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
                        "Tinta menulis satu berkas cadangan ke folder pilihanmu, misalnya " +
                            "Documents/TintaBackup atau folder Google Drive. Berkas itu ditimpa " +
                            "otomatis tiap ada perubahan dan saat aplikasi ditutup, tanpa menekan simpan. " +
                            "Tulisan tetap aman saat aplikasi di-uninstall atau data aplikasi dibersihkan.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                    Spacer(Modifier.height(10.dp))
                    SettingSwitch(
                        label = "Aktifkan cadangan otomatis",
                        detail = "Satu berkas tinta-cadangan.json di folder itu. " +
                            "Tinta menimpanya sendiri tiap ada perubahan dan saat aplikasi ditutup, " +
                            "jadi berkas tidak berganda.",
                        checked = settings.autoBackup,
                        onChange = { on ->
                            if (on && settings.backupFolder.isBlank()) {
                                backupFolderLauncher.launch(null)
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
                            onClick = { backupFolderLauncher.launch(null) },
                            modifier = Modifier.weight(1f),
                        )
                        SecondaryButton(
                            "Cadangkan sekarang",
                            onClick = {
                                if (settings.backupFolder.isBlank()) {
                                    backupFolderLauncher.launch(null)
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

            item { SectionLabel("Sinkronisasi", Modifier.entrance(play = entrance, index = 9, from = EntranceFrom.START, distance = 6.dp, durationMillis = 180, staggerMillis = 10, maxIndex = 6, easing = TintaEaseStandard)) }
            item {
                SettingCard(modifier = Modifier.entrance(play = entrance, index = 10, from = EntranceFrom.TOP, distance = 8.dp, durationMillis = 230, staggerMillis = 10, maxIndex = 6, easing = TintaEaseSoft)) {
                    Text("Cadangan ke cloud sendiri", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Salin cadangan JSON ke Google Drive, Dropbox, WebDAV, repo GitHub privat, " +
                            "atau perangkat lain di Wi-Fi yang sama. Tidak ada server Tinta.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        when {
                            !settings.sync.enabled -> "Belum aktif"
                            settings.sync.lastError.isNotBlank() -> "Gagal: ${settings.sync.lastError}"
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

            item { SectionLabel("Folder ekspor", Modifier.entrance(play = entrance, index = 11, from = EntranceFrom.START, distance = 6.dp, durationMillis = 180, staggerMillis = 10, maxIndex = 6, easing = TintaEaseStandard)) }
            item {
                SettingCard(modifier = Modifier.entrance(play = entrance, index = 12, from = EntranceFrom.TOP, distance = 8.dp, durationMillis = 230, staggerMillis = 10, maxIndex = 6, easing = TintaEaseSoft)) {
                    Text("Semua ekspor ke satu folder", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Pilih satu folder, misalnya Documents/Tinta atau folder Google Drive. " +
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
                            "Folder: belum dipilih. Tinta akan bertanya sekali saat ekspor pertama."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (settings.exportFolder.isNotBlank()) colors.accent else colors.muted,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryButton(
                            if (settings.exportFolder.isBlank()) "Pilih folder" else "Ganti folder",
                            onClick = { exportFolderLauncher.launch(null) },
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
                        "Kalau dilepas, Tinta bertanya lokasi setiap kali ekspor.",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                    )
                }
            }

            item { SectionLabel("Zona bahaya", Modifier.entrance(play = entrance, index = 13, from = EntranceFrom.START, distance = 6.dp, durationMillis = 180, staggerMillis = 10, maxIndex = 6, easing = TintaEaseStandard)) }
            item {
                SettingCard(modifier = Modifier.entrance(play = entrance, index = 14, from = EntranceFrom.TOP, distance = 8.dp, durationMillis = 230, staggerMillis = 10, maxIndex = 6, easing = TintaEaseSoft)) {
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
                        onClick = { confirmReset = true },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            item { SectionLabel("Tentang", Modifier.entrance(play = entrance, index = 15, from = EntranceFrom.START, distance = 6.dp, durationMillis = 180, staggerMillis = 10, maxIndex = 6, easing = TintaEaseStandard)) }
            item {
                SettingCard(modifier = Modifier.entrance(play = entrance, index = 16, from = EntranceFrom.TOP, distance = 8.dp, durationMillis = 230, staggerMillis = 10, maxIndex = 6, easing = TintaEaseSoft)) {
                    Text("Tinta 1.4.1", style = MaterialTheme.typography.titleMedium, color = colors.ink)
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
                    LinkRow(
                        label = "GitHub",
                        value = "ErlanggaDev-Studios",
                        onClick = { openUrl(context, "https://github.com/ErlanggaDev-Studios") },
                    )
                    LinkRow(
                        label = "Kode sumber",
                        value = "ErlanggaDev-Studios/Tinta",
                        onClick = { openUrl(context, "https://github.com/ErlanggaDev-Studios/Tinta") },
                    )
                }
            }
        }
    }

    if (showExport) {
        ExportSheet(
            document = BookExport.library(data),
            store = store,
            onDismiss = { showExport = false },
        )
    }

    if (confirmReset) {
        TypeToConfirmDialog(
            title = "Hapus semua data?",
            message = "Seluruh buku, naskah, riwayat, dan statistik akan dihapus dari perangkat. " +
                "Buat cadangan JSON terlebih dahulu jika masih diperlukan.",
            keyword = "HAPUS",
            confirmLabel = "Hapus permanen",
            onDismiss = { confirmReset = false },
            onConfirm = {
                store.resetAll()
                confirmReset = false
                Toast.makeText(context, "Semua data dihapus.", Toast.LENGTH_SHORT).show()
            },
        )
    }

    importText?.let { text ->
        ConfirmDialog(
            title = "Pulihkan cadangan?",
            message = "Data saat ini akan diganti dengan isi berkas cadangan. Tindakan ini tidak bisa dibatalkan.",
            confirmLabel = "Pulihkan",
            destructive = true,
            onDismiss = { importText = null },
            onConfirm = {
                store.importJson(text)
                    .onSuccess {
                        Toast.makeText(context, "Cadangan dipulihkan.", Toast.LENGTH_SHORT).show()
                    }
                    .onFailure {
                        Toast.makeText(context, it.message ?: "Berkas cadangan tidak valid.", Toast.LENGTH_LONG).show()
                    }
                importText = null
            },
        )
    }
}

@Composable
private fun LinkRow(label: String, value: String, onClick: () -> Unit) {
    val colors = LocalTintaColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.ink,
            modifier = Modifier.weight(1f),
        )
        Text(
            value,
            style = MaterialTheme.typography.labelSmall,
            color = colors.accent,
        )
    }
}

/** Nama folder SAF yang bisa dibaca: "primary:Documents/TintaBackup" menjadi "Documents/TintaBackup". */
private fun backupFolderLabel(uri: String): String {
    val path = Uri.parse(uri).lastPathSegment.orEmpty()
    return path.substringAfterLast(':').ifBlank { path.ifBlank { uri } }
}

/** Buka tautan di peramban. Kalau tidak ada peramban, abaikan saja. */
private fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

@Composable
private fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = LocalTintaColors.current.muted,
        fontWeight = FontWeight.Bold,
        modifier = modifier.padding(top = 8.dp, start = 2.dp),
    )
}

@Composable
private fun SettingCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalTintaColors.current
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .padding(16.dp),
        content = content,
    )
}

@Composable
private fun SettingSlider(
    label: String,
    value: String,
    valueFloat: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    val colors = LocalTintaColors.current
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.ink, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.labelSmall, color = colors.accent)
    }
    Slider(
        value = valueFloat.coerceIn(range),
        onValueChange = onChange,
        valueRange = range,
        colors = SliderDefaults.colors(
            thumbColor = colors.accent,
            activeTrackColor = colors.accent,
            inactiveTrackColor = colors.border.copy(alpha = 0.45f),
        ),
    )
}

@Composable
private fun SettingSwitch(
    label: String,
    detail: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val colors = LocalTintaColors.current
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
            Text(detail, style = MaterialTheme.typography.labelSmall, color = colors.muted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.accent,
                uncheckedThumbColor = colors.muted,
                uncheckedTrackColor = colors.border.copy(alpha = 0.4f),
            ),
        )
    }
}

@Composable
private fun filterChipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = LocalTintaColors.current.accentSoft,
    selectedLabelColor = LocalTintaColors.current.accent,
    labelColor = LocalTintaColors.current.muted,
)

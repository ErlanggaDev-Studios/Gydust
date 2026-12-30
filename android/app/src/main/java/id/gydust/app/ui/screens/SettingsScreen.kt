package id.gydust.app.ui.screens

// Layar setelan Gydust: state layar, launcher berkas/font, dan dialog setelan.

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.gydust.app.data.GydustStore
import id.gydust.app.export.BookExport
import id.gydust.app.export.ExportFolder
import id.gydust.app.export.ExportFonts
import id.gydust.app.ui.components.ConfirmDialog
import id.gydust.app.ui.components.DONE_MILLIS
import id.gydust.app.ui.components.ExportSheet
import id.gydust.app.ui.components.GydustTopBar
import id.gydust.app.ui.components.TypeToConfirmDialog
import id.gydust.app.ui.components.rememberEntranceGate
import id.gydust.app.ui.components.rememberMotionEnabled
import id.gydust.app.ui.theme.LocalGydustColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Versi tampilan aplikasi; samakan dengan build.gradle.kts dan package.json. */
internal const val GYDUST_VERSION = "1.7.9"

@Composable
fun SettingsScreen(
    store: GydustStore,
    onBack: () -> Unit,
    onTrash: () -> Unit,
    onFontPacks: () -> Unit,
    onSync: () -> Unit,
) {
    val data by store.state.collectAsStateWithLifecycle()
    val colors = LocalGydustColors.current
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
    val deletedBookIds = data.books.filter { it.deletedAt != null }.map { it.id }.toSet()
    val trashCount = deletedBookIds.size + data.chapters.count {
        it.deletedAt != null && it.bookId !in deletedBookIds
    }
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
        topBar = { GydustTopBar("Setelan", subtitle = "Semua terbuka", onBack = onBack) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            settingsProfileSection(
                entrance = entrance,
                colors = colors,
                store = store,
                profile = profile,
            )
            settingsAppearanceSection(
                entrance = entrance,
                colors = colors,
                store = store,
                settings = settings,
            )
            settingsFontSection(
                entrance = entrance,
                colors = colors,
                store = store,
                settings = settings,
                customFonts = customFonts,
                onFontPacks = onFontPacks,
                onImportFont = { fontLauncher.launch(arrayOf("*/*")) },
                onRemoveFont = { removeFont(it) },
            )
            settingsDataSection(
                entrance = entrance,
                colors = colors,
                store = store,
                context = context,
                settings = settings,
                backupDone = backupDone,
                trashCount = trashCount,
                onBackupJson = {
                    backupText = store.exportBackupJson()
                    backupLauncher.launch("libratamentum-cadangan.json")
                },
                onRestore = { importLauncher.launch(arrayOf("*/*")) },
                onShowExport = { showExport = true },
                onPickBackupFolder = { backupFolderLauncher.launch(null) },
                onTrash = onTrash,
            )
            settingsMoreSection(
                entrance = entrance,
                colors = colors,
                store = store,
                context = context,
                settings = settings,
                onSync = onSync,
                onPickExportFolder = { exportFolderLauncher.launch(null) },
                onReset = { confirmReset = true },
            )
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

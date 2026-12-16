package id.tinta.app.ui.components

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.automirrored.filled.TextSnippet
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.tinta.app.data.TintaStore
import id.tinta.app.export.CoverRender
import id.tinta.app.export.ExportDocument
import id.tinta.app.export.ExportFolder
import id.tinta.app.export.ExportFont
import id.tinta.app.export.ExportFonts
import id.tinta.app.export.ExportFormat
import id.tinta.app.export.ExportTheme
import id.tinta.app.export.ExportTypeface
import id.tinta.app.export.ExportWriter
import id.tinta.app.export.ImageExport
import id.tinta.app.export.usesFont
import id.tinta.app.ui.components.entrance
import id.tinta.app.ui.components.TintaEaseSoft
import id.tinta.app.ui.components.TintaEaseStandard
import id.tinta.app.ui.components.dialogEntrance
import id.tinta.app.ui.components.rememberEntranceGate
import id.tinta.app.ui.components.rememberMotionEnabled
import id.tinta.app.ui.theme.LocalTintaColors
import id.tinta.app.ui.theme.TintaColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val COVER_WIDTH = 900

/**
 * Lembar ekspor bersama. Dipakai Editor, Buku, Rak buku, dan Setelan.
 *
 * Format yang membawa bentuk huruf (PDF, EPUB, gambar) memakai satu langkah
 * tambahan untuk memilih huruf. Huruf itu hanya masuk ke berkas ekspor;
 * naskah, editor, dan setelan tampilan tidak berubah.
 *
 * Berkas ditulis lewat SAF, jadi tidak perlu izin penyimpanan.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportSheet(
    document: ExportDocument,
    store: TintaStore,
    onDismiss: () -> Unit,
) {
    val colors = LocalTintaColors.current
    // Dokumen disusun ulang dengan gambar sampul yang benar-benar ada di perangkat.
    val resolved = remember(document) {
        val cover = document.cover
        if (cover == null) {
            document
        } else {
            document.copy(cover = cover.copy(image = CoverRender.image(cover.image)?.let { bitmap ->
                CoverRender.jpeg(bitmap, COVER_WIDTH).also { bitmap.recycle() }
            }))
        }
    }
    val theme = remember(colors) { colors.toExportTheme() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val data by store.state.collectAsStateWithLifecycle()
    val settings = data.settings
    val empty = document.sections.isEmpty()

    val fonts = remember(settings.exportFont) { ExportFonts.all(context) }
    val savedFont = settings.exportFont
        .takeIf { key -> key != ExportFonts.ASK && fonts.any { it.key == key } }

    var step by remember { mutableStateOf<ExportFormat?>(null) }
    var pending by remember { mutableStateOf<ExportFormat?>(null) }
    var pendingFont by remember { mutableStateOf(ExportFonts.defaultKey()) }
    var fontKey by remember { mutableStateOf(savedFont ?: ExportFonts.defaultKey()) }
    var rememberFont by remember { mutableStateOf(false) }
    var showHelp by remember { mutableStateOf(false) }
    var showTip by remember { mutableStateOf(!settings.seenExportFontTip) }
    var archive by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val motion = rememberMotionEnabled()
    val sheetEntrance = rememberEntranceGate(
        animate = motion,
        key = step,
        maxIndex = 3,
        durationMillis = 220,
        staggerMillis = 14,
        tailMillis = 60,
    )
    // true sesudah berkas berhasil disimpan, supaya tombol menampilkan centang.
    var done by remember { mutableStateOf(false) }
    // Format yang menunggu folder ekspor dipilih pengguna.
    var waitingFolder by remember { mutableStateOf<ExportFormat?>(null) }
    // Format terakhir yang pernah diekspor, untuk tombol “Simpan ke lokasi lain”.
    var lastFormat by remember { mutableStateOf<ExportFormat?>(null) }
    var missing by remember { mutableStateOf(emptyList<String>()) }

    // Panjang gambar diukur di luar thread UI. 0 berarti belum siap.
    var pngPages by remember(document, theme, fontKey) { mutableStateOf(0) }
    LaunchedEffect(document, theme, fontKey) {
        pngPages = if (empty) {
            0
        } else {
            withContext(Dispatchers.Default) {
                ImageExport.pageCount(resolved, theme, ExportTypeface.of(context, fontKey))
            }
        }
    }

    // Karakter yang tidak ada di huruf pilihan.
    val sample = remember(document) {
        document.sections.joinToString("\n") { it.markdown }.take(200_000)
    }
    LaunchedEffect(step, fontKey) {
        missing = if (step == null) {
            emptyList()
        } else {
            withContext(Dispatchers.Default) { ExportFonts.missing(context, fontKey, sample) }
        }
    }

    fun finishSaved(key: String, remember: Boolean) {
        if (remember) {
            store.updateSettings { it.copy(exportFont = key) }
        }
    }

    fun dismissTip() {
        showTip = false
        if (!settings.seenExportFontTip) {
            store.updateSettings { it.copy(seenExportFontTip = true) }
        }
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        val format = pending
        if (uri == null || format == null) {
            pending = null
        } else {
            busy = true
            scope.launch {
                val saved = ExportWriter.save(
                    context = context,
                    uri = uri,
                    document = resolved,
                    format = format,
                    theme = theme,
                    archive = archive,
                    fontKey = pendingFont,
                )
                busy = false
                pending = null
                saved.onSuccess {
                    finishSaved(pendingFont, rememberFont)
                    // Tanda centang di tombol selama 1,2 detik, lalu sheet ditutup.
                    done = true
                    delay(DONE_MILLIS)
                    done = false
                    Toast.makeText(context, "Berkas tersimpan.", Toast.LENGTH_SHORT).show()
                    onDismiss()
                }.onFailure { error ->
                    Toast.makeText(
                        context,
                        error.message ?: "Gagal menyimpan berkas.",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
    }

    // Folder ekspor sudah dipilih: tulis langsung ke sana, tanpa dialog simpan.
    fun saveToFolder(format: ExportFormat, key: String, folder: String) {
        val willArchive = format == ExportFormat.PNG && pngPages > 1
        archive = willArchive
        lastFormat = format
        busy = true
        scope.launch {
            val saved = runCatching {
                val bytes = withContext(Dispatchers.Default) {
                    ExportWriter.build(
                        context = context,
                        document = resolved,
                        format = format,
                        theme = theme,
                        archive = willArchive,
                        fontKey = key,
                    )
                }
                ExportFolder.write(
                    context = context,
                    treeUri = folder,
                    mime = ExportWriter.mime(format, willArchive),
                    name = ExportWriter.suggestedName(document.title, format, willArchive),
                    bytes = bytes,
                ).getOrThrow()
            }
            busy = false
            saved.onSuccess {
                finishSaved(key, rememberFont)
                done = true
                delay(DONE_MILLIS)
                done = false
                Toast.makeText(
                    context,
                    "Berkas tersimpan di ${ExportFolder.label(folder)}.",
                    Toast.LENGTH_SHORT,
                ).show()
                onDismiss()
            }.onFailure { error ->
                Toast.makeText(
                    context,
                    error.message ?: "Gagal menyimpan berkas di folder ekspor.",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    val folderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        val format = waitingFolder
        waitingFolder = null
        if (uri == null || format == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        store.updateSettings { it.copy(exportFolder = uri.toString()) }
        saveToFolder(format, pendingFont, uri.toString())
    }

    fun save(format: ExportFormat, key: String) {
        pendingFont = key
        val folder = settings.exportFolder
        if (folder.isNotBlank()) {
            saveToFolder(format, key, folder)
            return
        }
        // Belum ada folder ekspor: minta sekali, lalu semua ekspor memakai folder itu.
        waitingFolder = format
        folderLauncher.launch(null)
    }

    /** Simpan dengan dialog berkas, dipakai bila pengguna ingin memilih lokasi lain. */
    fun saveTo(format: ExportFormat, key: String) {
        val willArchive = format == ExportFormat.PNG && pngPages > 1
        archive = willArchive
        pending = format
        pendingFont = key
        lastFormat = format
        launcher.launch(
            Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = ExportWriter.mime(format, willArchive)
                putExtra(
                    Intent.EXTRA_TITLE,
                    ExportWriter.suggestedName(document.title, format, willArchive),
                )
            }
        )
    }

    fun choose(format: ExportFormat) {
        if (!format.usesFont()) {
            save(format, ExportFonts.defaultKey())
            return
        }
        val saved = savedFont
        if (saved != null) {
            save(format, saved)
        } else {
            fontKey = ExportFonts.defaultKey()
            step = format
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = colors.surface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp)
        ) {
            val format = step
            if (format == null) {
                Text(
                    "Ekspor",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.ink,
                    modifier = Modifier.entrance(
                        play = sheetEntrance,
                        index = 0,
                        from = EntranceFrom.TOP,
                        distance = 10.dp,
                        durationMillis = 200,
                        staggerMillis = 14,
                        maxIndex = 3,
                        easing = TintaEaseStandard,
                    ),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    when {
                        empty -> "Belum ada naskah untuk diekspor."
                        document.sections.size == 1 -> "${document.wordCount} kata · 7 format"
                        else -> "${document.sections.size} bab · ${document.wordCount} kata · 7 format"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                    modifier = Modifier.entrance(
                        play = sheetEntrance,
                        index = 1,
                        from = EntranceFrom.TOP,
                        distance = 8.dp,
                        durationMillis = 200,
                        staggerMillis = 14,
                        maxIndex = 3,
                        easing = TintaEaseSoft,
                    ),
                )
                if (savedFont != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Huruf terkunci: ${fonts.firstOrNull { it.key == savedFont }?.label ?: savedFont}. " +
                            "Matikan “Tanya setiap ekspor” di Setelan untuk memilih ulang.",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.accent,
                        modifier = Modifier.entrance(
                            play = sheetEntrance,
                            index = 2,
                            from = EntranceFrom.TOP,
                            distance = 6.dp,
                            durationMillis = 180,
                            staggerMillis = 14,
                            maxIndex = 3,
                            easing = TintaEaseStandard,
                        ),
                    )
                }
                Spacer(Modifier.height(14.dp))

                if (done) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            "Berkas tersimpan",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.accent,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }

                if (busy) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = colors.accent,
                        trackColor = colors.accentSoft,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Menyiapkan berkas…",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.accent,
                    )
                    Spacer(Modifier.height(6.dp))
                }

                ExportFormat.entries.forEachIndexed { index, entry ->
                    val waitingForPages = entry == ExportFormat.PNG && pngPages == 0
                    ExportRow(
                        format = entry,
                        pngPages = pngPages,
                        enabled = !busy && !empty && !waitingForPages,
                        onClick = { choose(entry) },
                        modifier = Modifier.entrance(
                            play = sheetEntrance,
                            index = index + 3,
                            from = EntranceFrom.BOTTOM,
                            distance = 10.dp,
                            durationMillis = 220,
                            staggerMillis = 14,
                            maxIndex = 3,
                            easing = TintaEaseSoft,
                        ),
                    )
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    if (settings.exportFolder.isNotBlank()) {
                        "Disimpan langsung ke folder ${ExportFolder.label(settings.exportFolder)}. " +
                            "Ubah folder di Setelan → Folder ekspor."
                    } else {
                        "Folder ekspor dipilih sekali, lalu semua berkas masuk ke sana sendiri. " +
                            "Tidak ada data yang dikirim keluar."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (settings.exportFolder.isNotBlank()) colors.accent else colors.muted,
                    modifier = Modifier.entrance(
                        play = sheetEntrance,
                        index = 4,
                        from = EntranceFrom.BOTTOM,
                        distance = 8.dp,
                        durationMillis = 200,
                        staggerMillis = 14,
                        maxIndex = 3,
                        easing = TintaEaseStandard,
                    ),
                )
                if (settings.exportFolder.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    TextButton(
                        onClick = {
                            val format = lastFormat ?: ExportFormat.PDF
                            saveTo(format, savedFont ?: ExportFonts.defaultKey())
                        },
                        enabled = !busy && !empty,
                    ) {
                        Text("Simpan ke lokasi lain…", color = colors.muted)
                    }
                }
            } else {
                Box(
                    Modifier.entrance(
                        play = sheetEntrance,
                        index = 0,
                        from = EntranceFrom.START,
                        distance = 10.dp,
                        durationMillis = 220,
                        staggerMillis = 14,
                        maxIndex = 3,
                        easing = TintaEaseSoft,
                    ),
                ) {
                    FontStep(
                        format = format,
                        fonts = fonts,
                        selected = fontKey,
                        missing = missing,
                        rememberFont = rememberFont,
                        busy = busy,
                        waiting = format == ExportFormat.PNG && pngPages == 0,
                        onSelect = { fontKey = it },
                        onRemember = { rememberFont = it },
                        onHelp = { showHelp = true },
                        onBack = { step = null },
                        onExport = { save(format, fontKey) },
                    )
                }
            }
        }
    }

    if (showHelp) {
        HelpDialog(onDismiss = { showHelp = false })
    }

    if (showTip && step != null) {
        AlertDialog(
            onDismissRequest = { dismissTip() },
            modifier = Modifier.dialogEntrance(),
            containerColor = colors.surface,
            titleContentColor = colors.ink,
            textContentColor = colors.muted,
            title = { Text("Huruf ekspor", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    "Sekarang kamu bisa memilih huruf untuk PDF, EPUB, dan gambar. " +
                        "Pilihan ini hanya dipakai di berkas ekspor. Naskah dan editor tidak berubah. " +
                        "Kalau tidak yakin, pakai pilihan Disarankan.",
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
            confirmButton = {
                TextButton(onClick = { dismissTip() }) {
                    Text("Mengerti", color = colors.accent)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        dismissTip()
                        showHelp = true
                    }
                ) {
                    Text("Cara kerja", color = colors.muted)
                }
            },
        )
    }
}

@Composable
private fun FontStep(
    format: ExportFormat,
    fonts: List<ExportFont>,
    selected: String,
    missing: List<String>,
    rememberFont: Boolean,
    busy: Boolean,
    waiting: Boolean,
    onSelect: (String) -> Unit,
    onRemember: (Boolean) -> Unit,
    onHelp: () -> Unit,
    onBack: () -> Unit,
    onExport: () -> Unit,
) {
    val colors = LocalTintaColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, enabled = !busy) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Kembali ke daftar format",
                tint = colors.ink,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                "Huruf untuk ${format.label}",
                style = MaterialTheme.typography.titleLarge,
                color = colors.ink,
            )
            Text(
                "Hanya dipakai di berkas ekspor",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )
        }
        IconButton(onClick = onHelp, enabled = !busy) {
            Icon(
                Icons.AutoMirrored.Filled.HelpOutline,
                contentDescription = "Penjelasan huruf ekspor",
                tint = colors.muted,
            )
        }
    }

    Spacer(Modifier.height(8.dp))
    Text(
        "Naskah, editor, dan setelan tampilan tidak berubah. Huruf ini hanya masuk ke berkas " +
            "yang kamu simpan.",
        style = MaterialTheme.typography.bodyMedium,
        color = colors.muted,
    )

    if (busy) {
        Spacer(Modifier.height(12.dp))
        LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth(),
            color = colors.accent,
            trackColor = colors.accentSoft,
        )
    }

    Spacer(Modifier.height(12.dp))
    fonts.forEach { font ->
        FontRow(
            font = font,
            selected = font.key == selected,
            recommended = font.key == ExportFonts.defaultKey(),
            enabled = !busy,
            onClick = { onSelect(font.key) },
        )
    }

    Spacer(Modifier.height(6.dp))
    Text(
        "Punya font sendiri? Impor berkas TTF atau OTF di Setelan → Huruf ekspor.",
        style = MaterialTheme.typography.labelSmall,
        color = colors.muted,
    )

    if (missing.isNotEmpty()) {
        Spacer(Modifier.height(12.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.accentSoft)
                .padding(12.dp)
        ) {
            Text(
                "Huruf ini tidak punya ${missing.size} karakter di naskahmu",
                style = MaterialTheme.typography.titleMedium,
                color = colors.accent,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                "Contoh: ${missing.joinToString(" ")}",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.ink,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                "Karakter itu bisa tampil sebagai kotak kosong. Pakai huruf lain, atau tetap ekspor.",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )
        }
    }

    Spacer(Modifier.height(8.dp))
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = !busy) { onRemember(!rememberFont) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "Selalu pakai huruf ini",
                style = MaterialTheme.typography.titleMedium,
                color = colors.ink,
            )
            Text(
                "Ekspor berikutnya langsung memakai huruf ini tanpa bertanya.",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )
        }
        Switch(
            checked = rememberFont,
            onCheckedChange = onRemember,
            enabled = !busy,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.accent,
                uncheckedThumbColor = colors.muted,
                uncheckedTrackColor = colors.accentSoft,
            ),
        )
    }

    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBack, enabled = !busy) {
            Text("Kembali", color = colors.muted)
        }
        Spacer(Modifier.weight(1f))
        PrimaryButton(
            text = if (missing.isEmpty()) "Ekspor" else "Tetap ekspor",
            onClick = onExport,
            enabled = !busy && !waiting,
        )
    }
}

@Composable
private fun FontRow(
    font: ExportFont,
    selected: Boolean,
    recommended: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalTintaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick,
            enabled = enabled,
        )
        Column(Modifier.weight(1f)) {
            Text(
                font.label,
                style = MaterialTheme.typography.titleMedium,
                color = if (enabled) colors.ink else colors.muted,
            )
            val detail = when {
                recommended -> "Disarankan · huruf buku, ikut disimpan di EPUB"
                font.custom -> "Font milikmu"
                else -> "Huruf buku bawaan"
            }
            Text(detail, style = MaterialTheme.typography.labelSmall, color = colors.muted)
        }
    }
}

@Composable
private fun HelpDialog(onDismiss: () -> Unit) {
    val colors = LocalTintaColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.dialogEntrance(),
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        textContentColor = colors.muted,
        title = { Text("Cara kerja huruf ekspor", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                Text(
                    "1. Kamu memilih huruf hanya untuk berkas ekspor. Naskah dan editor tetap " +
                        "memakai setelan Tampilan.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "2. PDF dan gambar menggambar teks langsung dengan huruf pilihan. EPUB " +
                        "menyimpan berkas huruf di dalam e-book.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "3. Pembaca e-book dan aplikasi lain masih bisa menimpa huruf itu. Word dan " +
                        "HTML hanya menyimpan nama huruf, jadi bentuknya bisa berbeda di perangkat lain.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "4. Kalau sebuah karakter tidak ada di huruf itu, Tinta memberi tahu sebelum " +
                        "menyimpan. Kamu tetap bisa melanjutkan.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Huruf bawaan: Literata, EB Garamond, Lora, Merriweather, dan Crimson Pro. " +
                        "Semuanya berlisensi SIL Open Font License.",
                    style = MaterialTheme.typography.labelSmall,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Font hasil impor disisipkan ke EPUB. Pastikan lisensi font itu mengizinkan " +
                        "penyematan.",
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup", color = colors.accent)
            }
        },
    )
}

@Composable
private fun ExportRow(
    format: ExportFormat,
    pngPages: Int,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalTintaColors.current
    val detail = when {
        format != ExportFormat.PNG -> format.detail
        pngPages == 0 -> "Menghitung panjang gambar…"
        pngPages > 1 -> "Naskah panjang: $pngPages gambar dalam satu ZIP"
        else -> format.detail
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.accentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = format.icon(),
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(19.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                format.label,
                style = MaterialTheme.typography.titleMedium,
                color = if (enabled) colors.ink else colors.muted,
            )
            Text(detail, style = MaterialTheme.typography.labelSmall, color = colors.muted)
        }
        Icon(
            Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            tint = colors.border,
            modifier = Modifier.size(16.dp),
        )
    }
}

private fun ExportFormat.icon(): ImageVector = when (this) {
    ExportFormat.PDF -> Icons.Default.PictureAsPdf
    ExportFormat.DOCX -> Icons.Default.Description
    ExportFormat.EPUB -> Icons.AutoMirrored.Filled.MenuBook
    ExportFormat.HTML -> Icons.Default.Code
    ExportFormat.PNG -> Icons.Default.Image
    ExportFormat.MARKDOWN -> Icons.AutoMirrored.Filled.TextSnippet
    ExportFormat.TEXT -> Icons.AutoMirrored.Filled.Notes
}

private fun TintaColors.toExportTheme(): ExportTheme = ExportTheme(
    bg = bg.toArgb(),
    surface = surface.toArgb(),
    ink = ink.toArgb(),
    muted = muted.toArgb(),
    accent = accent.toArgb(),
    accentSoft = accentSoft.toArgb(),
    border = border.toArgb(),
)

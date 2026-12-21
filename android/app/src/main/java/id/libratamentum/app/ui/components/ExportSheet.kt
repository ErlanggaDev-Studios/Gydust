package id.libratamentum.app.ui.components

// Lembar ekspor Libratamentum: state, aksi simpan, dan kerangka bottom sheet.

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.libratamentum.app.data.LibratamentumStore
import id.libratamentum.app.export.CoverRender
import id.libratamentum.app.export.ExportDocument
import id.libratamentum.app.export.ExportFolder
import id.libratamentum.app.export.ExportFonts
import id.libratamentum.app.export.ExportFormat
import id.libratamentum.app.export.ExportWriter
import id.libratamentum.app.export.ImageExport
import id.libratamentum.app.export.ExportTypeface
import id.libratamentum.app.export.usesFont
import id.libratamentum.app.ui.theme.LocalLibratamentumColors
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
    store: LibratamentumStore,
    onDismiss: () -> Unit,
) {
    val colors = LocalLibratamentumColors.current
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
                ExportFormatStep(
                    document = document,
                    settings = settings,
                    fonts = fonts,
                    savedFont = savedFont,
                    empty = empty,
                    done = done,
                    busy = busy,
                    pngPages = pngPages,
                    sheetEntrance = sheetEntrance,
                    lastFormat = lastFormat,
                    onChoose = { choose(it) },
                    onSaveTo = { entry, key -> saveTo(entry, key) },
                )
            } else {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .entrance(
                            play = sheetEntrance,
                            index = 0,
                            from = EntranceFrom.START,
                            distance = 10.dp,
                            durationMillis = 220,
                            staggerMillis = 14,
                            maxIndex = 3,
                            easing = LibratamentumEaseSoft,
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
        ExportTipDialog(
            onDismiss = { dismissTip() },
            onHelp = {
                dismissTip()
                showHelp = true
            },
        )
    }
}

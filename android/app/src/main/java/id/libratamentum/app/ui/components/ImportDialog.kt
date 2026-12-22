package id.libratamentum.app.ui.components

// Dialog impor buku Android: pilih berkas, baca/OCR lokal dengan progres dan
// tombol batal, pratinjau bab, pilih buku baru atau tambah ke buku yang ada,
// lalu simpan lewat store. Sidik berkas disimpan lokal untuk mencegah impor ganda.

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.libratamentum.app.data.LibratamentumStore
import id.libratamentum.app.import.ImportBookInput
import id.libratamentum.app.import.ImportDraft
import id.libratamentum.app.import.ImportException
import id.libratamentum.app.import.ImportLimits
import id.libratamentum.app.import.buildOcrImportDraft
import id.libratamentum.app.import.importBaseName
import id.libratamentum.app.import.importFingerprint
import id.libratamentum.app.import.importFormatFromFilename
import id.libratamentum.app.import.importMaxBytes
import id.libratamentum.app.import.importTitleFromFilename
import id.libratamentum.app.import.readImport
import id.libratamentum.app.ui.theme.LocalLibratamentumColors
import id.libratamentum.app.util.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import kotlin.coroutines.coroutineContext

private const val IMPORT_PREFS = "libratamentum_impor"
private const val IMPORT_PREFS_KEY = "fingerprints"

private fun displayName(context: Context, uri: Uri): String {
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val name = cursor.getString(0)
                if (!name.isNullOrBlank()) return name
            }
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/') ?: "berkas"
}

private fun seenFingerprints(context: Context): Set<String> =
    context.getSharedPreferences(IMPORT_PREFS, Context.MODE_PRIVATE)
        .getStringSet(IMPORT_PREFS_KEY, emptySet())?.toSet() ?: emptySet()

private fun rememberFingerprint(context: Context, fingerprint: String) {
    if (fingerprint.isBlank()) return
    val prefs = context.getSharedPreferences(IMPORT_PREFS, Context.MODE_PRIVATE)
    val next = (prefs.getStringSet(IMPORT_PREFS_KEY, emptySet()) ?: emptySet()).toMutableSet()
    next += fingerprint
    while (next.size > 200) next.remove(next.first())
    prefs.edit().putStringSet(IMPORT_PREFS_KEY, next).apply()
}

private fun wordCount(text: String): Int =
    text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }

@Composable
fun ImportDialog(
    store: LibratamentumStore,
    onDismiss: () -> Unit,
    onOpenBook: (String) -> Unit,
) {
    val colors = LocalLibratamentumColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val data by store.state.collectAsStateWithLifecycle()
    var step by remember { mutableStateOf("pick") }
    var error by remember { mutableStateOf("") }
    var progressText by remember { mutableStateOf("Membaca berkas…") }
    var draft by remember { mutableStateOf<ImportDraft?>(null) }
    var title by remember { mutableStateOf("") }
    var author by remember { mutableStateOf("") }
    var destination by remember { mutableStateOf("new") }
    var duplicateTitle by remember { mutableStateOf<String?>(null) }
    var force by remember { mutableStateOf(false) }
    var savedBookId by remember { mutableStateOf("") }
    var savedTitle by remember { mutableStateOf("") }
    var savedCount by remember { mutableStateOf(0) }
    var job by remember { mutableStateOf<Job?>(null) }

    fun startImport(uris: List<Uri>) {
        if (uris.isEmpty()) return
        error = ""
        draft = null
        duplicateTitle = null
        force = false
        destination = "new"
        step = "reading"
        progressText = "Membaca berkas…"
        job = scope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) {
                    val files = uris.map { uri ->
                        val name = displayName(context, uri)
                        val format = importFormatFromFilename(name)
                            ?: throw ImportException("Format berkas tidak didukung. Pakai PDF, DOCX, EPUB, HTML, Markdown, TXT, atau gambar PNG/JPG/WebP.")
                        val bytes = try {
                            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                ?: throw ImportException("Berkas “$name” tidak bisa dibaca.")
                        } catch (_: FileNotFoundException) {
                            throw ImportException("Berkas “$name” tidak bisa dibaca.")
                        }
                        if (bytes.isEmpty()) throw ImportException("Berkas “$name” kosong (0 byte).")
                        val limit = importMaxBytes(format)
                        if (bytes.size > limit) {
                            throw ImportException("Berkas “$name” terlalu besar (batas ${limit / (1024 * 1024)} MB untuk format ini).")
                        }
                        Triple(name, bytes, format)
                    }
                    val allImages = files.all { it.third == "image" }
                    if (files.size > 1 && !allImages) {
                        throw ImportException("Pilih satu berkas untuk format dokumen, atau beberapa gambar sekaligus untuk OCR.")
                    }
                    if (allImages && files.size > ImportLimits.OCR_PAGES) {
                        throw ImportException("Terlalu banyak gambar (maksimal ${ImportLimits.OCR_PAGES} gambar per impor).")
                    }
                    coroutineContext.ensureActive()
                    if (allImages && files.size > 1) {
                        val pages = mutableListOf<String>()
                        var totalBytes = 0
                        files.forEachIndexed { index, (name, bytes, _) ->
                            coroutineContext.ensureActive()
                            withContext(Dispatchers.Main) {
                                progressText = "Membaca gambar ${index + 1} dari ${files.size}…"
                            }
                            val single = readImport(name, bytes, importFingerprint(bytes), context)
                            pages += single.chapters.joinToString("\n") { it.body }
                            totalBytes += bytes.size
                        }
                        val combinedPrint = importFingerprint(
                            files.joinToString("-") { importFingerprint(it.second) }.toByteArray(),
                        )
                        buildOcrImportDraft(
                            pages = pages,
                            title = importTitleFromFilename(files.first().first),
                            fileName = files.first().first,
                            fileBytes = totalBytes,
                            fingerprint = combinedPrint,
                        )
                    } else {
                        val (name, bytes, _) = files.first()
                        withContext(Dispatchers.Main) { progressText = "Membaca “$name”…" }
                        readImport(name, bytes, importFingerprint(bytes), context)
                    }
                }
                coroutineContext.ensureActive()
                val seen = seenFingerprints(context).contains(loaded.fingerprint)
                draft = loaded
                title = loaded.title
                author = loaded.author
                duplicateTitle = if (seen) loaded.title else null
                step = "preview"
            } catch (cause: Exception) {
                if (cause is kotlinx.coroutines.CancellationException) {
                    step = "pick"
                    return@launch
                }
                error = cause.message ?: "Berkas gagal diimpor."
                step = "pick"
            } finally {
                job = null
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        startImport(uris)
    }

    val busy = step == "reading"

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        textContentColor = colors.muted,
        title = {
            Text(
                when (step) {
                    "preview" -> "Pratinjau impor"
                    "done" -> "Impor selesai"
                    else -> "Impor buku & naskah"
                },
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                when (step) {
                    "pick" -> {
                        Text(
                            "PDF, DOCX, EPUB, HTML, Markdown, TXT, atau gambar PNG/JPG/WebP dengan OCR lokal " +
                                "(Indonesia + Inggris). Batas: teks 10 MB, paket 50 MB, gambar 20 MB, maksimal " +
                                "${ImportLimits.OCR_PAGES} gambar. Semua diproses di perangkat ini.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.muted,
                        )
                        Spacer(Modifier.height(10.dp))
                        if (error.isNotBlank()) {
                            Text("Impor gagal", style = MaterialTheme.typography.labelLarge, color = colors.ink)
                            Text(error, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                        }
                    }
                    "reading" -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(20.dp), color = colors.accent, strokeWidth = 2.dp)
                            Spacer(Modifier.size(10.dp))
                            Text(progressText, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                        }
                    }
                    "preview" -> {
                        val current = draft
                        if (current != null) {
                            val cover = remember(current.coverImage) {
                                current.coverImage?.let { bytes ->
                                    runCatching {
                                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                                    }.getOrNull()
                                }
                            }
                            if (cover != null) {
                                Image(
                                    bitmap = cover,
                                    contentDescription = "Sampul hasil ekstraksi",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(width = 64.dp, height = 92.dp),
                                )
                                Spacer(Modifier.height(8.dp))
                            }
                            val words = current.chapters.sumOf { wordCount(it.body) }
                            Text(
                                "${current.format.uppercase()} · ${current.fileName} · $words kata · ${current.chapters.size} bab",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.muted,
                            )
                            current.warnings.forEach { warning ->
                                Spacer(Modifier.height(4.dp))
                                Text(warning, style = MaterialTheme.typography.labelSmall, color = colors.muted)
                            }
                            if (duplicateTitle != null) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "Berkas ini pernah diimpor sebagai “$duplicateTitle”. Periksa dulu supaya tidak ganda.",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.ink,
                                )
                                Row(
                                    Modifier.fillMaxWidth().clickable { force = !force },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(checked = force, onCheckedChange = { force = it })
                                    Text("Tetap impor", style = MaterialTheme.typography.bodyMedium, color = colors.ink)
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            LibratamentumTextField(
                                value = title,
                                onValueChange = { title = it },
                                label = "Judul buku",
                                placeholder = "",
                            )
                            Spacer(Modifier.height(8.dp))
                            LibratamentumTextField(
                                value = author,
                                onValueChange = { author = it },
                                label = "Penulis (opsional)",
                                placeholder = "Tanpa penulis",
                            )
                            Spacer(Modifier.height(10.dp))
                            Text("Tujuan", style = MaterialTheme.typography.labelLarge, color = colors.ink)
                            Row(
                                Modifier.fillMaxWidth().clickable { destination = "new" },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = destination == "new", onClick = { destination = "new" })
                                Text("Buku baru", style = MaterialTheme.typography.bodyMedium, color = colors.ink)
                            }
                            data.books.forEach { book ->
                                Row(
                                    Modifier.fillMaxWidth().clickable { destination = book.id },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(selected = destination == book.id, onClick = { destination = book.id })
                                    Text(
                                        "Tambahkan ke: ${book.title}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text("Daftar bab", style = MaterialTheme.typography.labelLarge, color = colors.ink)
                            current.chapters.forEach { chapter ->
                                Column(Modifier.padding(vertical = 3.dp)) {
                                    Text(chapter.title, style = MaterialTheme.typography.bodyMedium, color = colors.ink)
                                    Text(
                                        "${wordCount(chapter.body)} kata",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.muted,
                                    )
                                }
                            }
                            if (error.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(error, style = MaterialTheme.typography.labelSmall, color = colors.muted)
                            }
                        }
                    }
                    "done" -> {
                        Text(
                            "“$savedTitle” tersimpan dengan $savedCount bab. Buku ini ikut sinkronisasi, " +
                                "cadangan, riwayat, pencarian, dan ekspor seperti buku biasa.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.muted,
                        )
                    }
                }
            }
        },
        confirmButton = {
            when (step) {
                "pick" -> TextButton(onClick = { picker.launch(arrayOf("*/*")) }) {
                    Text("Pilih berkas", color = colors.accent)
                }
                "reading" -> TextButton(onClick = {
                    job?.cancel()
                    job = null
                    step = "pick"
                    Toast.makeText(context, "Impor dibatalkan.", Toast.LENGTH_SHORT).show()
                }) {
                    Text("Batal", color = colors.muted)
                }
                "preview" -> TextButton(
                    enabled = duplicateTitle == null || force,
                    onClick = {
                        val current = draft ?: return@TextButton
                        try {
                            val bookId: String
                            val count: Int
                            if (destination == "new") {
                                bookId = store.importBook(
                                    ImportBookInput(
                                        title = title,
                                        author = author,
                                        coverImage = current.coverImage,
                                        coverSource = current.coverSource,
                                        chapters = current.chapters,
                                    ),
                                )
                                count = current.chapters.size
                            } else {
                                bookId = destination
                                count = store.appendImportedChapters(destination, current.chapters)
                            }
                            rememberFingerprint(context, current.fingerprint)
                            savedBookId = bookId
                            savedTitle = store.book(bookId)?.title ?: title.ifBlank { current.title }
                            savedCount = count
                            error = ""
                            step = "done"
                        } catch (cause: Exception) {
                            error = cause.message ?: "Buku gagal disimpan."
                        }
                    },
                ) {
                    Text(
                        if (destination == "new") "Simpan sebagai buku" else "Tambahkan bab",
                        color = if (duplicateTitle == null || force) colors.accent else colors.muted.copy(alpha = 0.4f),
                    )
                }
                "done" -> TextButton(onClick = {
                    val bookId = savedBookId
                    onDismiss()
                    if (bookId.isNotBlank()) onOpenBook(bookId)
                }) {
                    Text("Buka buku", color = colors.accent)
                }
            }
        },
        dismissButton = {
            if (step == "preview") {
                TextButton(onClick = { step = "pick"; error = "" }) {
                    Text("Pilih berkas lain", color = colors.muted)
                }
            } else if (step == "done") {
                TextButton(onClick = onDismiss) { Text("Selesai", color = colors.muted) }
            } else if (step == "pick") {
                TextButton(onClick = onDismiss) { Text("Tutup", color = colors.muted) }
            }
        },
    )
}

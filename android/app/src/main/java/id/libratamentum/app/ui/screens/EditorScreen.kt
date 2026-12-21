package id.libratamentum.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.libratamentum.app.data.RichStyle
import id.libratamentum.app.data.LibratamentumStore
import id.libratamentum.app.export.BookExport
import id.libratamentum.app.export.ExportFonts
import id.libratamentum.app.ui.components.ConfirmDialog
import id.libratamentum.app.ui.components.ExportSheet
import id.libratamentum.app.ui.components.IconAction
import id.libratamentum.app.ui.components.RichPreview
import id.libratamentum.app.ui.components.LibratamentumTextField
import id.libratamentum.app.ui.components.AnimatedCount
import id.libratamentum.app.ui.components.SwapText
import id.libratamentum.app.ui.components.LibratamentumTopBar
import id.libratamentum.app.ui.editor.RichVisualTransformation
import id.libratamentum.app.ui.editor.activeLineStyle
import id.libratamentum.app.ui.editor.editorTextStyle
import id.libratamentum.app.ui.editor.inlineStylesAt
import id.libratamentum.app.ui.editor.normalizeSpans
import id.libratamentum.app.ui.editor.spansAfterEdit
import id.libratamentum.app.ui.editor.toggleInlineStyle
import id.libratamentum.app.ui.editor.toggleLineStyle
import id.libratamentum.app.ui.theme.LocalLibratamentumColors
import id.libratamentum.app.util.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

@Composable
fun EditorScreen(
    store: LibratamentumStore,
    chapterId: String,
    onBack: () -> Unit,
    onHistory: () -> Unit,
) {
    val data by store.state.collectAsStateWithLifecycle()
    val colors = LocalLibratamentumColors.current
    val chapter = data.chapters.firstOrNull { it.id == chapterId && it.deletedAt == null }
    val book = chapter?.let { current -> data.books.firstOrNull { it.id == current.bookId } }
    val context = LocalContext.current

    if (chapter == null) {
        Scaffold(
            containerColor = colors.bg,
            topBar = { LibratamentumTopBar("Naskah", onBack = onBack) },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).padding(20.dp)) {
                Text(
                    "Naskah ini tidak ada atau sudah dipindahkan ke sampah.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.muted,
                )
            }
        }
        return
    }

    var value by remember(chapterId) {
        mutableStateOf(TextFieldValue(chapter.body, TextRange(chapter.body.length)))
    }
    var spans by remember(chapterId) {
        mutableStateOf(normalizeSpans(chapter.spans, chapter.body.length))
    }
    /** Gaya untuk ketikan berikutnya; null berarti mengikuti posisi kursor. */
    var pen by remember(chapterId) { mutableStateOf<Set<RichStyle>?>(null) }
    var title by remember(chapterId) { mutableStateOf(chapter.title) }
    var preview by remember(chapterId) { mutableStateOf(false) }
    var focusMode by remember(chapterId) { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showPhraseDialog by remember { mutableStateOf(false) }
    var showFontDialog by remember { mutableStateOf(false) }
    var showExport by remember { mutableStateOf(false) }

    val latestText by rememberUpdatedState(value.text)
    val latestSpans by rememberUpdatedState(spans)
    val latestTitle by rememberUpdatedState(title)

    fun save() {
        store.updateChapterBody(chapterId, value.text, spans)
        store.updateChapterTitle(chapterId, title)
    }

    DisposableEffect(chapterId) {
        onDispose {
            store.updateChapterBody(chapterId, latestText, latestSpans)
            store.updateChapterTitle(chapterId, latestTitle)
        }
    }

    // Saat aplikasi pindah ke latar (Home/Recent), tulis teks yang masih menunggu
    // jeda 550 ms lalu simpan ke berkas, tanpa menunggu timer debounce selesai.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, chapterId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                store.updateChapterBody(chapterId, latestText, latestSpans)
                store.updateChapterTitle(chapterId, latestTitle)
                store.flush()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(chapterId) {
        store.snapshotIfChanged(chapterId)
        while (isActive) {
            delay(120_000)
            store.snapshotIfChanged(chapterId)
        }
    }

    LaunchedEffect(value.text, spans) {
        delay(550)
        store.updateChapterBody(chapterId, value.text, spans)
    }
    LaunchedEffect(title) {
        delay(550)
        store.updateChapterTitle(chapterId, title)
    }

    val words = remember(value.text) { Text.wordCount(value.text) }
    val saved = value.text == chapter.body && spans == chapter.spans
    val status = if (saved) "Tersimpan" else "Menyimpan…"

    val effectiveStyles = pen ?: inlineStylesAt(spans, value.selection)
    val boldActive = RichStyle.BOLD in effectiveStyles
    val italicActive = RichStyle.ITALIC in effectiveStyles
    val lineStyle = activeLineStyle(spans, value.text, value.selection)
    val headingActive = lineStyle == RichStyle.HEADING
    val bulletActive = lineStyle == RichStyle.BULLET
    val quoteActive = lineStyle == RichStyle.QUOTE

    fun toggleInline(style: RichStyle) {
        val selection = value.selection
        if (selection.collapsed) {
            val current = pen ?: inlineStylesAt(spans, selection)
            pen = if (style in current) current - style else current + style
        } else {
            spans = toggleInlineStyle(spans, value.text, selection, style)
            pen = null
        }
    }

    fun toggleLine(style: RichStyle) {
        spans = toggleLineStyle(spans, value.text, value.selection, style)
    }

    fun insert(text: String) {
        val next = insertAtCursor(value, text)
        spans = spansAfterEdit(value.text, next.text, spans, emptySet())
        value = next
    }

    // Huruf paket terpasang menggantikan serif/sans/mono bila dipilih di Setelan.
    val editorFamily = remember(data.settings.editorFontKey, data.settings.font) {
        val key = data.settings.editorFontKey
        val file = if (key.startsWith("user:")) {
            ExportFonts.find(context, key)?.file
        } else null
        when {
            file != null -> ExportFonts.composeFamily(file.path)
            data.settings.font == "sans" -> FontFamily.SansSerif
            data.settings.font == "mono" -> FontFamily.Monospace
            else -> FontFamily.Serif
        }
    }

    val richVisual = remember(spans, colors, data.settings.fontSize) {
        RichVisualTransformation(spans, colors, data.settings.fontSize)
    }

    Scaffold(
        containerColor = colors.editor,
        topBar = {
            LibratamentumTopBar(
                title = book?.title ?: "Menulis",
                subtitle = status,
                onBack = {
                    save()
                    store.snapshotIfChanged(chapterId)
                    onBack()
                },
                actions = {
                    IconAction(Icons.Default.History, "Riwayat") {
                        save()
                        onHistory()
                    }
                    IconAction(Icons.Default.IosShare, "Ekspor") {
                        store.updateChapterBody(chapterId, value.text, spans)
                        showExport = true
                    }
                    Box {
                        IconAction(Icons.Default.MoreVert, "Menu naskah") { menu = true }
                        DropdownMenu(
                            expanded = menu,
                            onDismissRequest = { menu = false },
                            containerColor = colors.surface,
                        ) {
                            DropdownMenuItem(
                                text = { Text("Riwayat versi", color = colors.ink) },
                                leadingIcon = { Icon(Icons.Default.History, null, tint = colors.muted) },
                                onClick = {
                                    menu = false
                                    save()
                                    onHistory()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(if (preview) "Kembali menulis" else "Pratinjau", color = colors.ink) },
                                leadingIcon = {
                                    Icon(
                                        if (preview) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        null,
                                        tint = colors.muted,
                                    )
                                },
                                onClick = {
                                    menu = false
                                    preview = !preview
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(if (focusMode) "Keluar mode fokus" else "Mode fokus", color = colors.ink) },
                                leadingIcon = { Icon(Icons.Default.VisibilityOff, null, tint = colors.muted) },
                                onClick = {
                                    menu = false
                                    focusMode = !focusMode
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Ganti font", color = colors.ink) },
                                leadingIcon = { Icon(Icons.Default.FormatSize, null, tint = colors.muted) },
                                onClick = {
                                    menu = false
                                    showFontDialog = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Bagikan teks", color = colors.ink) },
                                leadingIcon = { Icon(Icons.Default.Share, null, tint = colors.muted) },
                                onClick = {
                                    menu = false
                                    shareText(context, title, value.text)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Ekspor…", color = colors.ink) },
                                leadingIcon = { Icon(Icons.Default.IosShare, null, tint = colors.muted) },
                                onClick = {
                                    menu = false
                                    store.updateChapterBody(chapterId, value.text, spans)
                                    showExport = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Pindahkan ke sampah", color = colors.danger) },
                                leadingIcon = { Icon(Icons.Default.Delete, null, tint = colors.danger) },
                                onClick = {
                                    menu = false
                                    confirmDelete = true
                                },
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (!focusMode) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surface)
                        .imePadding(),
                ) {
                    if (!preview) {
                        FormatBar(
                            boldActive = boldActive,
                            italicActive = italicActive,
                            headingActive = headingActive,
                            bulletActive = bulletActive,
                            quoteActive = quoteActive,
                            onToggleBold = { toggleInline(RichStyle.BOLD) },
                            onToggleItalic = { toggleInline(RichStyle.ITALIC) },
                            onToggleHeading = { toggleLine(RichStyle.HEADING) },
                            onToggleBullet = { toggleLine(RichStyle.BULLET) },
                            onToggleQuote = { toggleLine(RichStyle.QUOTE) },
                            onInsert = { text -> insert(text) },
                        )
                        QuickPhraseBar(
                            phrases = data.settings.phrases,
                            onInsert = { phrase -> insert(phrase) },
                            onAdd = { showPhraseDialog = true },
                        )
                    }
                    EditorBottomBar(
                        preview = preview,
                        onTogglePreview = { preview = !preview },
                        onPhrase = { showPhraseDialog = true },
                        words = words,
                        chars = value.text.length,
                    )
                    // Jarak aman dari baris atas papan ketik, supaya label bilah tidak terpotong.
                    Spacer(Modifier.height(4.dp))
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (!focusMode) {
                BasicTextField(
                    value = title,
                    onValueChange = { title = it.replace("\n", "") },
                    singleLine = true,
                    textStyle = editorTextStyle(
                        fontFamily = FontFamily.Serif,
                        fontSizeSp = 25f,
                        lineHeightSp = 32f,
                        color = colors.ink,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    decorationBox = { inner ->
                        Box {
                            if (title.isBlank()) {
                                Text(
                                    "Tanpa judul",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = colors.muted.copy(alpha = 0.7f),
                                )
                            }
                            inner()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 22.dp, end = 22.dp, top = 14.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AnimatedCount(words, style = MaterialTheme.typography.labelSmall, color = colors.muted)
                        Text(
                            " kata",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                    }
                    Text("·", color = colors.border)
                    Text(
                        "sekitar ${Text.readingMinutes(words)} menit baca",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                    )
                    Spacer(Modifier.weight(1f))
                    SwapText(
                        text = status,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (saved) colors.muted else colors.accent,
                    )
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.border.copy(alpha = 0.45f))
                )
            }

            if (preview) {
                RichPreview(
                    body = value.text,
                    spans = spans,
                    paragraphSpacing = data.settings.paragraphSpacing,
                    modifier = Modifier
                        .weight(1f)
                        .widthIn(max = data.settings.widthDp.dp)
                        .fillMaxWidth()
                        .align(Alignment.CenterHorizontally),
                )
            } else {
                BasicTextField(
                    value = value,
                    onValueChange = { next ->
                        if (next.text != value.text) {
                            spans = spansAfterEdit(value.text, next.text, spans, effectiveStyles)
                        } else if (next.selection != value.selection) {
                            pen = null
                        }
                        value = next
                    },
                    visualTransformation = richVisual,
                    textStyle = editorTextStyle(
                        fontFamily = editorFamily,
                        fontSizeSp = data.settings.fontSize,
                        lineHeightSp = data.settings.fontSize * data.settings.lineHeight,
                        color = colors.ink,
                    ),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    decorationBox = { inner ->
                        Box {
                            if (value.text.isBlank()) {
                                Text(
                                    "Mulai menulis…",
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontFamily = FontFamily.Serif,
                                        fontSize = data.settings.fontSize.sp,
                                    ),
                                    color = colors.muted.copy(alpha = 0.55f),
                                )
                            }
                            inner()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .widthIn(max = data.settings.widthDp.dp)
                        .fillMaxWidth()
                        .align(Alignment.CenterHorizontally)
                        .drawBehind {
                            if (!data.settings.rulings) return@drawBehind
                            val step = (data.settings.fontSize * data.settings.lineHeight).sp.toPx()
                            if (step < 2f) return@drawBehind
                            val stroke = 1.dp.toPx()
                            var y = step
                            var guard = 0
                            while (y < size.height && guard++ < 600) {
                                drawLine(
                                    color = colors.border.copy(alpha = 0.45f),
                                    start = Offset(0f, y),
                                    end = Offset(size.width, y),
                                    strokeWidth = stroke,
                                )
                                y += step
                            }
                        }
                        .padding(horizontal = 22.dp, vertical = 16.dp),
                )
            }

        }
    }

    if (showExport) {
        ExportSheet(
            document = BookExport.chapter(
                chapter.copy(title = title, body = value.text, spans = spans)
            ),
            store = store,
            onDismiss = { showExport = false },
        )
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Pindahkan ke sampah?",
            message = "Naskah “${chapter.title}” bisa dipulihkan dari Sampah di Setelan.",
            confirmLabel = "Pindahkan",
            destructive = true,
            onDismiss = { confirmDelete = false },
            onConfirm = {
                store.updateChapterBody(chapterId, value.text, spans)
                store.deleteChapter(chapterId)
                confirmDelete = false
                onBack()
            },
        )
    }

    if (showFontDialog) {
        val customFonts = ExportFonts.custom(context)
        val baseOptions = listOf(
            "serif" to "Serif",
            "sans" to "Sans",
            "mono" to "Mono",
        )
        AlertDialog(
            onDismissRequest = { showFontDialog = false },
            containerColor = colors.surface,
            titleContentColor = colors.ink,
            title = { Text("Ganti font", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        "Huruf ini hanya mengubah tampilan saat menulis. Huruf ekspor tidak berubah.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                    Spacer(Modifier.height(10.dp))
                    baseOptions.forEach { (value, label) ->
                        val selected = data.settings.editorFontKey.isEmpty() && data.settings.font == value
                        EditorFontChoiceRow(label, selected) {
                            store.updateSettings { it.copy(font = value, editorFontKey = "") }
                            showFontDialog = false
                        }
                    }
                    if (customFonts.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Font milikmu",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                        Spacer(Modifier.height(4.dp))
                        customFonts.forEach { font ->
                            val selected = data.settings.editorFontKey == font.key
                            EditorFontChoiceRow(font.label, selected) {
                                store.updateSettings { it.copy(editorFontKey = font.key) }
                                showFontDialog = false
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFontDialog = false }) {
                    Text("Tutup", color = colors.accent)
                }
            },
        )
    }

    if (showPhraseDialog) {
        var phrase by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPhraseDialog = false },
            containerColor = colors.surface,
            titleContentColor = colors.ink,
            title = { Text("Frasa cepat", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column {
                    Text(
                        "Ketuk frasa di bawah editor untuk menyisipkannya. Tambahkan frasa yang sering kamu pakai.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                    Spacer(Modifier.height(12.dp))
                    LibratamentumTextField(
                        value = phrase,
                        onValueChange = { phrase = it },
                        label = "Frasa baru",
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        store.addPhrase(phrase)
                        phrase = ""
                        showPhraseDialog = false
                    },
                    enabled = phrase.isNotBlank(),
                ) {
                    Text("Tambah", color = if (phrase.isNotBlank()) colors.accent else colors.muted)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPhraseDialog = false }) {
                    Text("Tutup", color = colors.muted)
                }
            },
        )
    }
}

@Composable
private fun EditorFontChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalLibratamentumColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.accentSoft else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (selected) colors.accent else colors.ink,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Text("Aktif", style = MaterialTheme.typography.labelSmall, color = colors.accent)
        }
    }
}

@Composable
private fun EditorBottomBar(
    preview: Boolean,
    onTogglePreview: () -> Unit,
    onPhrase: () -> Unit,
    words: Int,
    chars: Int,
) {
    val colors = LocalLibratamentumColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                "$words kata · $chars karakter",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
                modifier = Modifier.weight(1f),
            )
            Text(
                "Frasa",
                style = MaterialTheme.typography.labelLarge,
                color = colors.accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onPhrase)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
            )
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(if (preview) colors.accentSoft else colors.bg)
                    .clickable(onClick = onTogglePreview)
                    .padding(horizontal = 11.dp, vertical = 7.dp)
            ) {
                Text(
                    if (preview) "Tulis" else "Pratinjau",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (preview) colors.accent else colors.muted,
                )
            }
        }
    }
}

@Composable
private fun FormatBar(
    boldActive: Boolean,
    italicActive: Boolean,
    headingActive: Boolean,
    bulletActive: Boolean,
    quoteActive: Boolean,
    onToggleBold: () -> Unit,
    onToggleItalic: () -> Unit,
    onToggleHeading: () -> Unit,
    onToggleBullet: () -> Unit,
    onToggleQuote: () -> Unit,
    onInsert: (String) -> Unit,
) {
    val colors = LocalLibratamentumColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FormatChip("B", active = boldActive, bold = true, onClick = onToggleBold)
        FormatChip("I", active = italicActive, italic = true, onClick = onToggleItalic)
        FormatChip("H2", active = headingActive, serif = true, onClick = onToggleHeading)
        FormatChip("•", active = bulletActive, onClick = onToggleBullet)
        FormatChip("Kutip", active = quoteActive, onClick = onToggleQuote)
        FormatChip("“”") { onInsert("“”") }
        FormatChip("—") { onInsert("—") }
        FormatChip("…") { onInsert("…") }
        FormatChip("Tanggal") {
            onInsert(SimpleDateFormat("d MMMM yyyy", Locale("id", "ID")).format(Date()))
        }
    }
}

@Composable
private fun FormatChip(
    label: String,
    active: Boolean = false,
    bold: Boolean = false,
    italic: Boolean = false,
    serif: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = LocalLibratamentumColors.current
    val shape = RoundedCornerShape(8.dp)
    Text(
        label,
        style = MaterialTheme.typography.labelLarge.copy(
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
            fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
            fontFamily = if (serif) FontFamily.Serif else FontFamily.SansSerif,
        ),
        color = if (active) colors.accent else colors.ink,
        modifier = Modifier
            .clip(shape)
            .background(if (active) colors.accentSoft else colors.bg)
            .border(1.dp, if (active) colors.accent else Color.Transparent, shape)
            .clickable(onClick = onClick)
            .semantics {
                selected = active
                role = Role.Button
            }
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

@Composable
private fun QuickPhraseBar(
    phrases: List<String>,
    onInsert: (String) -> Unit,
    onAdd: () -> Unit,
) {
    val colors = LocalLibratamentumColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Sisipkan",
            style = MaterialTheme.typography.labelSmall,
            color = colors.muted,
        )
        phrases.forEach { phrase ->
            Text(
                phrase,
                style = MaterialTheme.typography.labelSmall,
                color = colors.ink,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.bg)
                    .clickable { onInsert(phrase) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
        Text(
            "+",
            style = MaterialTheme.typography.labelLarge,
            color = colors.accent,
            modifier = Modifier
                .clip(CircleShape)
                .background(colors.accentSoft)
                .clickable(onClick = onAdd)
                .padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

private fun insertAtCursor(value: TextFieldValue, insert: String): TextFieldValue {
    val start = min(value.selection.start, value.selection.end).coerceAtLeast(0)
    val end = max(value.selection.start, value.selection.end).coerceAtMost(value.text.length)
    val next = value.text.replaceRange(start, end, insert)
    // Komposisi IME menunjuk teks lama; buang setelah penyisipan programatik.
    return value.copy(text = next, selection = TextRange(start + insert.length), composition = null)
}

private fun shareText(context: android.content.Context, title: String, body: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title.ifBlank { "Tanpa judul" })
        putExtra(Intent.EXTRA_TEXT, body)
    }
    context.startActivity(Intent.createChooser(intent, "Bagikan naskah"))
}

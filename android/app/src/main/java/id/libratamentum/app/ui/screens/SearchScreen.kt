package id.libratamentum.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.libratamentum.app.data.Chapter
import id.libratamentum.app.data.LibratamentumStore
import id.libratamentum.app.ui.components.ConfirmDialog
import id.libratamentum.app.ui.components.EmptyPanel
import id.libratamentum.app.ui.components.EntranceFrom
import id.libratamentum.app.ui.components.ShakeBox
import id.libratamentum.app.ui.components.UndoSnackbar
import id.libratamentum.app.ui.components.LibratamentumTextField
import id.libratamentum.app.ui.components.TagPill
import id.libratamentum.app.ui.components.LibratamentumEaseOut
import id.libratamentum.app.ui.components.LibratamentumEaseSoft
import id.libratamentum.app.ui.components.LibratamentumEaseStandard
import id.libratamentum.app.ui.components.LibratamentumTopBar
import id.libratamentum.app.ui.components.entrance
import id.libratamentum.app.ui.components.rememberEntranceGate
import id.libratamentum.app.ui.components.rememberMotionEnabled
import id.libratamentum.app.ui.theme.LocalLibratamentumColors
import id.libratamentum.app.ui.theme.LibratamentumColors
import id.libratamentum.app.util.Text
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.min

private const val MAX_PER_CHAPTER = 500
private const val MAX_HITS = 200

private data class SearchHit(
    val chapter: Chapter,
    val count: Int,
    val snippet: String,
    val capped: Boolean = false,
)

@Composable
fun SearchScreen(
    store: LibratamentumStore,
    onBack: () -> Unit,
    onOpenChapter: (String) -> Unit,
) {
    val data by store.state.collectAsStateWithLifecycle()
    val colors = LocalLibratamentumColors.current
    val context = LocalContext.current
    val motion = rememberMotionEnabled()
    val entrance = rememberEntranceGate(motion, maxIndex = 2, durationMillis = 220, staggerMillis = 12, tailMillis = 50)
    var query by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var caseSensitive by remember { mutableStateOf(false) }
    var regexMode by remember { mutableStateOf(false) }
    var bookFilter by remember { mutableStateOf<String?>(null) }
    // Tag pilihan. Buku yang punya tag ini ikut masuk, walau kata kunci kosong.
    var tagFilter by remember { mutableStateOf<String?>(null) }
    var confirmReplace by remember { mutableStateOf(false) }
    var invalidShake by remember { mutableIntStateOf(0) }
    // Ganti pola yang salah memicu getar baru; pola yang sama tidak diulang.
    var lastInvalid by remember { mutableStateOf("") }

    // Urungkan ganti massal: pesan muncul sebentar dengan tombol Urungkan.
    val snackbar = remember { SnackbarHostState() }
    var undoMessage by remember { mutableStateOf("") }

    val allTags = remember(data.books) {
        data.books.flatMap { it.tags }.distinctBy { it.lowercase() }.sortedBy { it.lowercase() }
    }
    val tagBooks = remember(tagFilter, data.books) {
        tagFilter?.let { wanted ->
            data.books.filter { book -> book.tags.any { it.equals(wanted, ignoreCase = true) } }
        }.orEmpty()
    }
    val tagBookIds = remember(tagBooks) { tagBooks.map { it.id }.toSet() }

    // Jeda singkat mencegah pola regex setengah jadi dijalankan di setiap ketikan.
    var debouncedQuery by remember { mutableStateOf("") }
    LaunchedEffect(query) {
        delay(280)
        debouncedQuery = query
    }

    val pattern = remember(debouncedQuery, regexMode, caseSensitive) {
        if (debouncedQuery.isBlank()) null
        else runCatching {
            Regex(
                if (regexMode) debouncedQuery else Regex.escape(debouncedQuery),
                if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE),
            )
        }.getOrNull()
    }
    // Pola yang cocok dengan teks kosong membuat pencarian tidak berguna dan lambat.
    val zeroWidth = pattern?.matches("") == true
    val invalid = debouncedQuery.isNotBlank() && (pattern == null || zeroWidth)

    // Getar baru hanya saat pola salah berbeda dari yang sudah digetarkan.
    LaunchedEffect(invalid, debouncedQuery) {
        val wrong = invalid && debouncedQuery != lastInvalid
        if (wrong) {
            lastInvalid = debouncedQuery
            invalidShake += 1
        } else if (!invalid) {
            lastInvalid = ""
        }
    }

    // Tag, buku, dan kata kunci dipakai bersamaan (AND).
    val tagOnly = tagFilter != null && debouncedQuery.isBlank()
    val hits = remember(pattern, data.chapters, bookFilter, tagFilter, tagBookIds) {
        if (pattern == null || zeroWidth) emptyList()
        else data.chapters
            .filter {
                it.deletedAt == null &&
                    (bookFilter == null || it.bookId == bookFilter) &&
                    (tagFilter == null || it.bookId in tagBookIds)
            }
            .mapNotNull { chapter ->
                // Pola yang sudah valid pun bisa ditolak mesin regex; jangan sampai layar membeku.
                val matches = runCatching {
                    pattern.findAll(chapter.body).take(MAX_PER_CHAPTER + 1).toList()
                }.getOrDefault(emptyList())
                if (matches.isEmpty()) null
                else {
                    val first = matches.first().range.first
                    val start = max(0, first - 55)
                    val end = min(chapter.body.length, first + 130)
                    SearchHit(
                        chapter = chapter,
                        count = min(matches.size, MAX_PER_CHAPTER),
                        snippet = chapter.body.substring(start, end).replace(Regex("\\s+"), " ").trim(),
                        capped = matches.size > MAX_PER_CHAPTER,
                    )
                }
            }
            .sortedByDescending { it.count }
            .take(MAX_HITS)
    }
    val total = hits.sumOf { it.count }
    // Hasil muncul satu per satu setiap kata kunci atau filter berubah.
    val resultGate = rememberEntranceGate(
        animate = motion,
        key = Triple(debouncedQuery, tagFilter, bookFilter),
        maxIndex = 4,
        durationMillis = 200,
        staggerMillis = 14,
        tailMillis = 50,
    )

    Scaffold(
        containerColor = colors.bg,
        snackbarHost = {
            UndoSnackbar(
                host = snackbar,
                message = undoMessage,
                onUndo = {
                    val restored = store.undoReplace()
                    Toast.makeText(
                        context,
                        "$restored naskah dikembalikan.",
                        Toast.LENGTH_SHORT,
                    ).show()
                },
            )
        },
        topBar = { LibratamentumTopBar("Cari & ganti", subtitle = "Lintas buku", onBack = onBack) },
    ) { padding ->
        val listState = rememberLazyListState()
        // Saat kata kunci atau tag diganti, kembali ke atas supaya hasil pertama terlihat.
        LaunchedEffect(debouncedQuery, tagFilter, bookFilter) {
            if (debouncedQuery.isNotBlank() || tagFilter != null) {
                listState.scrollToItem(0)
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                LibratamentumTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = "Kata atau pola",
                    placeholder = "Cari di semua naskah",
                    clearable = true,
                    modifier = Modifier.entrance(
                        play = entrance,
                        index = 0,
                        from = EntranceFrom.TOP,
                        distance = 12.dp,
                        durationMillis = 220,
                        staggerMillis = 12,
                        maxIndex = 2,
                        easing = LibratamentumEaseOut,
                    ),
                    // X mengosongkan kata kunci dan langsung memperlihatkan hasil lagi.
                    onClear = { debouncedQuery = "" },
                )
            }
            item {
                Row(
                    modifier = Modifier
                        .entrance(play = entrance, index = 1, from = EntranceFrom.START, distance = 8.dp, durationMillis = 200, staggerMillis = 12, maxIndex = 2, easing = LibratamentumEaseStandard)
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = caseSensitive,
                        onClick = { caseSensitive = !caseSensitive },
                        label = { Text("Aa") },
                        colors = chipColors(),
                    )
                    FilterChip(
                        selected = regexMode,
                        onClick = { regexMode = !regexMode },
                        label = { Text(".* regex") },
                        colors = chipColors(),
                    )
                    FilterChip(
                        selected = bookFilter == null,
                        onClick = { bookFilter = null },
                        label = { Text("Semua buku") },
                        colors = chipColors(),
                    )
                    data.books.forEach { book ->
                        FilterChip(
                            selected = bookFilter == book.id,
                            onClick = { bookFilter = book.id },
                            label = { Text(book.title, maxLines = 1) },
                            colors = chipColors(),
                        )
                    }
                }
            }

            if (allTags.isNotEmpty()) {
                item {
                    Column(
                        Modifier.entrance(play = entrance, index = 2, from = EntranceFrom.END, distance = 8.dp, durationMillis = 180, staggerMillis = 12, maxIndex = 2, easing = LibratamentumEaseSoft),
                    ) {
                        Text("Filter tag", style = MaterialTheme.typography.labelSmall, color = colors.muted)
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            allTags.forEach { tag ->
                                val on = tagFilter.equals(tag, ignoreCase = true) && tagFilter != null
                                Box(
                                    Modifier.clickable {
                                        tagFilter = if (on) null else tag
                                    },
                                ) {
                                    TagPill(tag, selected = on)
                                }
                            }
                        }
                    }
                }
            }

            if (invalid) {
                item {
                    // Pola baru yang salah memicu getar sekali, agar mata tertuju ke pesan.
                    Box(
                        Modifier.entrance(play = resultGate, index = 0, from = EntranceFrom.TOP, distance = 8.dp, durationMillis = 180,
                            staggerMillis = 14, maxIndex = 4, easing = LibratamentumEaseStandard),
                    ) {
                        ShakeBox(shake = invalidShake) {
                            Text(
                                if (zeroWidth) "Pola tidak boleh cocok dengan teks kosong, misalnya .*"
                                else "Pola regex tidak valid. Periksa tanda kurung dan garis miring.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.danger,
                            )
                        }
                    }
                }
            } else if (tagOnly) {
                item {
                    Text(
                        "${tagBooks.size} buku berlabel “$tagFilter”. Ketuk kata kunci untuk mencari di dalamnya.",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                        modifier = Modifier.entrance(play = resultGate, index = 0, from = EntranceFrom.BOTTOM, distance = 8.dp, durationMillis = 180, staggerMillis = 14, maxIndex = 4, easing = LibratamentumEaseSoft),
                    )
                }
                if (tagBooks.isEmpty()) {
                    item {
                        Box(Modifier.entrance(play = resultGate, index = 1, from = EntranceFrom.BOTTOM, distance = 10.dp, durationMillis = 200, staggerMillis = 14, maxIndex = 4, easing = LibratamentumEaseSoft)) {
                            EmptyPanel(
                                title = "Tidak ada buku dengan tag ini",
                                body = "Tambahkan tag itu ke sebuah buku lewat menu Ubah buku.",
                            )
                        }
                    }
                } else {
                    itemsIndexed(tagBooks, key = { _, book -> "tag-" + book.id }) { index, book ->
                        val chapters = data.chapters.filter {
                            it.bookId == book.id && it.deletedAt == null
                        }
                        Column(
                            Modifier
                                .entrance(play = resultGate, index = index + 1, from = EntranceFrom.BOTTOM, distance = 10.dp, durationMillis = 200,
                                    staggerMillis = 14, maxIndex = 4, easing = LibratamentumEaseSoft)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.surface)
                                .clickable { bookFilter = book.id }
                                .padding(14.dp),
                        ) {
                            Text(book.title, style = MaterialTheme.typography.titleMedium, color = colors.ink)
                            Spacer(Modifier.height(3.dp))
                            Text(
                                "${chapters.size} naskah • ${book.tags.joinToString(", ")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.muted,
                            )
                        }
                    }
                }
            } else if (query.isNotBlank()) {
                item {
                    Text(
                        "$total kecocokan di ${hits.size} naskah",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                        modifier = Modifier.entrance(play = resultGate, index = 0, from = EntranceFrom.TOP, distance = 8.dp, durationMillis = 180, staggerMillis = 14, maxIndex = 4, easing = LibratamentumEaseStandard),
                    )
                }
            } else {
                item {
                    Box(Modifier.entrance(play = entrance, index = 2, from = EntranceFrom.BOTTOM, distance = 10.dp, durationMillis = 220, staggerMillis = 12, maxIndex = 2, easing = LibratamentumEaseSoft)) {
                        EmptyPanel(
                            title = "Cari di seluruh pustaka",
                            body = "Ketik kata untuk menemukan naskah. Nyalakan regex atau bedakan huruf besar-kecil bila perlu.",
                        )
                    }
                }
            }

            if (query.isNotBlank() && !invalid) {
                item {
                    Row(
                        modifier = Modifier.entrance(play = resultGate, index = 1, from = EntranceFrom.BOTTOM, distance = 10.dp, durationMillis = 200, staggerMillis = 14, maxIndex = 4, easing = LibratamentumEaseSoft),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(Modifier.weight(1f)) {
                            LibratamentumTextField(
                                value = replacement,
                                onValueChange = { replacement = it },
                                label = "Ganti dengan",
                                placeholder = "Boleh kosong",
                                clearable = true,
                            )
                        }
                        TextButton(
                            onClick = { confirmReplace = true },
                            enabled = total > 0,
                        ) {
                            Text(
                                "Ganti semua",
                                color = if (total > 0) colors.accent else colors.muted,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            itemsIndexed(hits, key = { _, hit -> hit.chapter.id }) { index, hit ->
                val book = data.books.firstOrNull { it.id == hit.chapter.bookId }
                Column(
                    modifier = Modifier
                        .entrance(
                            play = resultGate,
                            index = index + 2,
                            from = EntranceFrom.BOTTOM,
                            distance = 10.dp,
                            durationMillis = 200,
                            staggerMillis = 14,
                            maxIndex = 4,
                            easing = LibratamentumEaseSoft,
                        )
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(13.dp))
                        .background(colors.surface)
                        .clickable { onOpenChapter(hit.chapter.id) }
                        .padding(15.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            hit.chapter.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            if (hit.capped) "${hit.count}+" else "${hit.count}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.accent,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.accentSoft)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    Text(
                        "${book?.title ?: "Tanpa buku"} · ${Text.relative(hit.chapter.updatedAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        snippetText(hit.snippet, pattern, colors),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    if (confirmReplace) {
        val affectedBooks = hits
            .map { it.chapter.bookId }
            .distinct()
            .mapNotNull { id -> data.books.firstOrNull { it.id == id }?.title }
        val bookText = affectedBooks.take(4).joinToString(", ") +
            if (affectedBooks.size > 4) ", dan ${affectedBooks.size - 4} buku lain" else ""
        ConfirmDialog(
            title = "Ganti $total kecocokan?",
            message = "Teks akan diganti di ${hits.size} naskah" +
                when {
                    bookFilter != null -> " di buku ${affectedBooks.firstOrNull() ?: "ini"}"
                    tagFilter != null -> " di ${affectedBooks.size} buku berlabel “$tagFilter”: $bookText"
                    else -> " pada ${affectedBooks.size} buku: $bookText"
                } +
                ". Versi sebelum penggantian otomatis disimpan ke Riwayat masing-masing naskah.",
            confirmLabel = "Ganti semua",
            destructive = true,
            onDismiss = { confirmReplace = false },
            onConfirm = {
                confirmReplace = false
                val changed = store.replaceAll(
                    query = query,
                    replacement = replacement,
                    regex = regexMode,
                    caseSensitive = caseSensitive,
                    bookId = bookFilter,
                    tag = tagFilter,
                )
                if (changed < 0) {
                    Toast.makeText(context, "Pola regex tidak valid.", Toast.LENGTH_SHORT).show()
                } else if (changed > 0) {
                    undoMessage = "$changed kecocokan diganti."
                } else {
                    Toast.makeText(context, "Tidak ada teks yang diganti.", Toast.LENGTH_SHORT).show()
                }
            },
        )
    }
}

private fun snippetText(snippet: String, pattern: Regex?, colors: LibratamentumColors): AnnotatedString {
    val text = "…$snippet…"
    if (pattern == null) return AnnotatedString(text)
    val match = runCatching { pattern.find(snippet) }.getOrNull() ?: return AnnotatedString(text)
    if (match.range.isEmpty()) return AnnotatedString(text)
    val start = match.range.first + 1
    val end = match.range.last + 2
    return buildAnnotatedString {
        append(text)
        addStyle(
            SpanStyle(
                background = colors.accentSoft,
                color = colors.ink,
                fontWeight = FontWeight.SemiBold,
            ),
            start,
            end,
        )
    }
}

@Composable
private fun chipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = LocalLibratamentumColors.current.accentSoft,
    selectedLabelColor = LocalLibratamentumColors.current.accent,
    labelColor = LocalLibratamentumColors.current.muted,
)

package id.tinta.app.data

import android.content.Context
import android.util.AtomicFile
import id.tinta.app.ui.editor.ReplaceEdit
import id.tinta.app.ui.editor.markdownToRich
import id.tinta.app.ui.editor.normalizeSpans
import id.tinta.app.ui.editor.spansAfterReplace
import id.tinta.app.util.Text
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class TintaStore(context: Context) {
    private val file = File(context.filesDir, "tinta.json")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var saveJob: Job? = null
    private val writeLock = Any()

    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppData> = _state.asStateFlow()

    private fun load(): AppData {
        if (!file.exists()) {
            // Naskah contoh masih memakai penanda Markdown, jadi selalu dimigrasikan.
            val seeded = migrate(Seed.create().copy(schema = 1))
            saveNow(seeded)
            return seeded
        }
        val decoded = try {
            json.decodeFromString(AppData.serializer(), file.readText())
        } catch (_: Exception) {
            runCatching { file.copyTo(File(file.parentFile, "tinta-rusak.json"), overwrite = true) }
            val seeded = migrate(Seed.create().copy(schema = 1))
            saveNow(seeded)
            return seeded
        }
        if (decoded.schema >= 2) return decoded
        val migrated = migrate(decoded)
        saveNow(migrated)
        return migrated
    }

    /**
     * Cadangan versi 1 menyimpan penanda Markdown di [Chapter.body].
     * Versi ini memindahkannya ke [StyleSpan] supaya teks murni tanpa `**`.
     */
    private fun migrate(data: AppData): AppData {
        if (data.schema >= 2) return data
        return data.copy(
            schema = 2,
            chapters = data.chapters.map { chapter ->
                val (text, spans) = markdownToRich(chapter.body)
                chapter.copy(body = text, spans = spans, markdown = true)
            },
            snapshots = data.snapshots.map { snapshot ->
                val (text, spans) = markdownToRich(snapshot.body)
                snapshot.copy(body = text, spans = spans)
            },
        )
    }

    private fun encode(data: AppData): String =
        json.encodeToString(AppData.serializer(), data)

    private fun saveNow(data: AppData) {
        synchronized(writeLock) {
            val atomic = AtomicFile(file)
            val stream = atomic.startWrite()
            try {
                stream.write(encode(data).toByteArray(Charsets.UTF_8))
                atomic.finishWrite(stream)
            } catch (error: Exception) {
                atomic.failWrite(stream)
                throw error
            }
        }
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(400)
            runCatching { saveNow(_state.value) }
        }
    }

    fun flush() {
        saveJob?.cancel()
        runCatching { synchronized(writeLock) { saveNow(_state.value) } }
    }

    fun update(transform: (AppData) -> AppData) {
        val next = transform(_state.value)
        _state.value = next
        scheduleSave()
    }

    private fun now(): Long = System.currentTimeMillis()

    private fun chapterOf(data: AppData, id: String): Chapter? =
        data.chapters.firstOrNull { it.id == id && it.deletedAt == null }

    fun book(id: String): Book? = _state.value.books.firstOrNull { it.id == id }

    fun chapter(id: String): Chapter? = chapterOf(_state.value, id)

    fun addWords(daily: List<DayStat>, delta: Int): List<DayStat> {
        if (delta <= 0) return daily
        val today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
        val existing = daily.firstOrNull { it.date == today }
        return if (existing == null) daily + DayStat(today, delta)
        else daily.map { if (it.date == today) it.copy(words = it.words + delta) else it }
    }

    fun createBook(title: String, tags: List<String>, cover: Int): String {
        val stamp = now()
        val id = UUID.randomUUID().toString()
        update { data ->
            data.copy(
                books = data.books + Book(
                    id = id,
                    title = title.ifBlank { "Tanpa judul" },
                    tags = tags.map { it.trim() }.filter { it.isNotEmpty() }.take(6),
                    cover = cover,
                    createdAt = stamp,
                    updatedAt = stamp,
                )
            )
        }
        return id
    }

    fun updateBook(id: String, title: String, tags: List<String>, cover: Int) {
        update { data ->
            data.copy(
                books = data.books.map {
                    if (it.id == id) it.copy(
                        title = title.ifBlank { "Tanpa judul" },
                        tags = tags.map { tag -> tag.trim() }.filter { tag -> tag.isNotEmpty() }.take(6),
                        cover = cover,
                        updatedAt = now(),
                    ) else it
                }
            )
        }
    }

    fun deleteBook(id: String) {
        val chapterIds = _state.value.chapters.filter { it.bookId == id }.map { it.id }.toSet()
        update { data ->
            data.copy(
                books = data.books.filterNot { it.id == id },
                chapters = data.chapters.filterNot { it.bookId == id },
                snapshots = data.snapshots.filterNot { it.chapterId in chapterIds },
                settings = data.settings.copy(
                    lastDocId = data.settings.lastDocId?.takeIf { it !in chapterIds }
                ),
            )
        }
    }

    fun addVolume(bookId: String, title: String) {
        update { data ->
            data.copy(
                books = data.books.map {
                    if (it.id == bookId) it.copy(
                        volumes = it.volumes + Volume(UUID.randomUUID().toString(), title.ifBlank { "Bagian baru" }),
                        updatedAt = now(),
                    ) else it
                }
            )
        }
    }

    fun deleteVolume(bookId: String, volumeId: String) {
        update { data ->
            data.copy(
                books = data.books.map {
                    if (it.id == bookId) it.copy(
                        volumes = it.volumes.filterNot { volume -> volume.id == volumeId },
                        updatedAt = now(),
                    ) else it
                },
                chapters = data.chapters.map {
                    if (it.bookId == bookId && it.volumeId == volumeId) it.copy(volumeId = null) else it
                },
            )
        }
    }

    fun createChapter(bookId: String, volumeId: String?, title: String): String {
        val stamp = now()
        val id = UUID.randomUUID().toString()
        update { data ->
            val order = (data.chapters.filter { it.bookId == bookId }.maxOfOrNull { it.order } ?: -1) + 1
            data.copy(
                chapters = data.chapters + Chapter(
                    id = id,
                    bookId = bookId,
                    volumeId = volumeId,
                    title = title.ifBlank { "Bab tanpa judul" },
                    order = order,
                    createdAt = stamp,
                    updatedAt = stamp,
                ),
                books = data.books.map {
                    if (it.id == bookId) it.copy(updatedAt = stamp) else it
                },
                settings = data.settings.copy(lastDocId = id),
            )
        }
        return id
    }

    fun updateChapterTitle(id: String, title: String) {
        if (chapterOf(_state.value, id) == null) return
        val stamp = now()
        update { data ->
            data.copy(
                chapters = data.chapters.map {
                    if (it.id == id) it.copy(title = title.ifBlank { "Bab tanpa judul" }, updatedAt = stamp) else it
                },
                books = data.books.map {
                    if (it.id == chapterOf(data, id)?.bookId) it.copy(updatedAt = stamp) else it
                },
                settings = data.settings.copy(lastDocId = id),
            )
        }
    }

    fun updateChapterBody(id: String, body: String, spans: List<StyleSpan>) {
        val data = _state.value
        val chapter = chapterOf(data, id) ?: return
        val safe = normalizeSpans(spans, body.length)
        if (chapter.body == body && chapter.spans == safe) return
        val delta = (Text.wordCount(body) - Text.wordCount(chapter.body)).coerceAtLeast(0)
        val stamp = now()
        update { current ->
            current.copy(
                chapters = current.chapters.map {
                    if (it.id == id) it.copy(body = body, spans = safe, updatedAt = stamp) else it
                },
                daily = addWords(current.daily, delta),
                books = current.books.map {
                    if (it.id == chapter.bookId) it.copy(updatedAt = stamp) else it
                },
                settings = current.settings.copy(lastDocId = id),
            )
        }
    }

    fun moveChapter(id: String, volumeId: String?) {
        update { data ->
            data.copy(chapters = data.chapters.map {
                if (it.id == id) it.copy(volumeId = volumeId, updatedAt = now()) else it
            })
        }
    }

    /** Urutan bab per buku. Id yang tidak disebut tetap di belakang, urut lama. */
    fun reorderChapters(bookId: String, orderedIds: List<String>) {
        if (orderedIds.isEmpty()) return
        update { data ->
            val index = orderedIds.withIndex().associate { (position, id) -> id to position }
            val live = data.chapters
                .filter { it.bookId == bookId && it.deletedAt == null }
                .sortedBy { it.order }
            var next = orderedIds.size
            val fallback = live
                .filterNot { it.id in index }
                .associate { chapter -> chapter.id to next++ }
            data.copy(
                chapters = data.chapters.map { chapter ->
                    if (chapter.bookId != bookId || chapter.deletedAt != null) chapter
                    else chapter.copy(order = index[chapter.id] ?: fallback[chapter.id] ?: chapter.order)
                }
            )
        }
    }

    fun reorderVolumes(bookId: String, orderedIds: List<String>) {
        update { data ->
            data.copy(
                books = data.books.map { book ->
                    if (book.id != bookId) book
                    else {
                        val byId = book.volumes.associateBy { it.id }
                        val ordered = orderedIds.mapNotNull { byId[it] } +
                            book.volumes.filterNot { it.id in orderedIds }
                        book.copy(volumes = ordered, updatedAt = now())
                    }
                }
            )
        }
    }

    fun renameVolume(bookId: String, volumeId: String, title: String) {
        update { data ->
            data.copy(
                books = data.books.map { book ->
                    if (book.id != bookId) book
                    else book.copy(
                        volumes = book.volumes.map { volume ->
                            if (volume.id == volumeId) volume.copy(title = title.ifBlank { "Bagian baru" })
                            else volume
                        },
                        updatedAt = now(),
                    )
                }
            )
        }
    }

    /** Pindah bab ke buku lain, ke urutan paling akhir di buku itu. */
    fun moveChapterToBook(id: String, bookId: String, volumeId: String?) {
        val chapter = chapterOf(_state.value, id) ?: return
        if (chapter.bookId == bookId) {
            moveChapter(id, volumeId)
            return
        }
        val stamp = now()
        update { data ->
            val order = (data.chapters.filter { it.bookId == bookId }.maxOfOrNull { it.order } ?: -1) + 1
            data.copy(
                chapters = data.chapters.map {
                    if (it.id == id) it.copy(bookId = bookId, volumeId = volumeId, order = order, updatedAt = stamp)
                    else it
                },
                books = data.books.map {
                    if (it.id == bookId) it.copy(updatedAt = stamp) else it
                },
            )
        }
    }

    /** Hapus permanen semua naskah di sampah beserta riwayatnya. */
    fun emptyTrash() {
        val deletedIds = _state.value.chapters.filter { it.deletedAt != null }.map { it.id }.toSet()
        if (deletedIds.isEmpty()) return
        update { data ->
            data.copy(
                chapters = data.chapters.filterNot { it.id in deletedIds },
                snapshots = data.snapshots.filterNot { it.chapterId in deletedIds },
                settings = data.settings.copy(
                    lastDocId = data.settings.lastDocId?.takeIf { it !in deletedIds }
                ),
            )
        }
    }

    fun duplicateChapter(id: String): String? {
        val data = _state.value
        val source = chapterOf(data, id) ?: return null
        val stamp = now()
        val newId = UUID.randomUUID().toString()
        update { current ->
            val order = (current.chapters.filter { it.bookId == source.bookId }.maxOfOrNull { it.order } ?: -1) + 1
            current.copy(
                chapters = current.chapters + source.copy(
                    id = newId,
                    title = "${source.title} (salinan)",
                    order = order,
                    createdAt = stamp,
                    updatedAt = stamp,
                ),
                settings = current.settings.copy(lastDocId = newId),
            )
        }
        return newId
    }

    fun deleteChapter(id: String) {
        val stamp = now()
        update { data ->
            data.copy(
                chapters = data.chapters.map {
                    if (it.id == id) it.copy(deletedAt = stamp) else it
                },
                settings = data.settings.copy(lastDocId = data.settings.lastDocId?.takeIf { it != id }),
            )
        }
    }

    fun restoreChapter(id: String) {
        update { data ->
            data.copy(chapters = data.chapters.map {
                if (it.id == id) it.copy(deletedAt = null, updatedAt = now()) else it
            })
        }
    }

    fun purgeChapter(id: String) {
        update { data ->
            data.copy(
                chapters = data.chapters.filterNot { it.id == id },
                snapshots = data.snapshots.filterNot { it.chapterId == id },
                settings = data.settings.copy(lastDocId = data.settings.lastDocId?.takeIf { it != id }),
            )
        }
    }

    fun openChapter(id: String) {
        val chapter = chapterOf(_state.value, id) ?: return
        snapshotIfChanged(id)
        update { data -> data.copy(settings = data.settings.copy(lastDocId = id)) }
    }

    private fun withSnapshot(data: AppData, chapter: Chapter, kind: String): AppData {
        if (chapter.body.isBlank()) return data
        val latest = data.snapshots.filter { it.chapterId == chapter.id }.maxByOrNull { it.createdAt }
        if (kind == "auto" && latest != null && latest.body == chapter.body && latest.spans == chapter.spans) {
            return data
        }
        val snapshot = Snapshot(
            id = UUID.randomUUID().toString(),
            chapterId = chapter.id,
            body = chapter.body,
            kind = kind,
            createdAt = now(),
            title = chapter.title,
            spans = chapter.spans,
        )
        val others = data.snapshots.filterNot { it.chapterId == chapter.id }
        val kept = (listOf(snapshot) + data.snapshots.filter { it.chapterId == chapter.id })
            .sortedByDescending { it.createdAt }
            .take(40)
        return data.copy(snapshots = others + kept)
    }

    fun snapshotIfChanged(id: String) {
        val data = _state.value
        val chapter = chapterOf(data, id) ?: return
        update { current -> withSnapshot(current, chapter, "auto") }
    }

    fun manualSnapshot(id: String) {
        val chapter = chapterOf(_state.value, id) ?: return
        update { data -> withSnapshot(data, chapter, "manual") }
    }

    fun snapshotsFor(id: String): List<Snapshot> =
        _state.value.snapshots.filter { it.chapterId == id }.sortedByDescending { it.createdAt }

    fun restoreSnapshot(snapshotId: String) {
        val data = _state.value
        val snapshot = data.snapshots.firstOrNull { it.id == snapshotId } ?: return
        val chapter = chapterOf(data, snapshot.chapterId) ?: return
        update { current ->
            val safe = withSnapshot(current, chapter, "sebelum-pulih")
            safe.copy(
                chapters = safe.chapters.map {
                    if (it.id == chapter.id) it.copy(
                        body = snapshot.body,
                        spans = normalizeSpans(snapshot.spans, snapshot.body.length),
                        title = snapshot.title.ifBlank { it.title },
                        updatedAt = now(),
                    ) else it
                },
            )
        }
    }

    fun replaceAll(
        query: String,
        replacement: String,
        regex: Boolean,
        caseSensitive: Boolean,
        bookId: String?,
    ): Int {
        if (query.isEmpty()) return 0
        val pattern = try {
            val options = if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
            if (regex) Regex(query, options) else Regex(Regex.escape(query), options)
        } catch (_: Exception) {
            return -1
        }
        if (pattern.matches("")) return -1
        var count = 0
        update { data ->
            val changed = mutableListOf<Chapter>()
            val kept = data.chapters.map { chapter ->
                if (chapter.deletedAt != null || (bookId != null && chapter.bookId != bookId)) return@map chapter
                val replaced = replaceWithEdits(pattern, chapter.body, replacement) ?: return@map chapter
                count += replaced.edits.size
                val updated = chapter.copy(
                    body = replaced.text,
                    spans = spansAfterReplace(chapter.body, replaced.text, chapter.spans, replaced.edits),
                    updatedAt = now(),
                )
                changed += chapter
                updated
            }
            if (changed.isEmpty()) return@update data
            var next = data.copy(chapters = kept)
            changed.forEach { next = withSnapshot(next, it, "sebelum-ganti") }
            next
        }
        return count
    }

    /** Ganti semua kecocokan dan catat posisi lama/baru tiap bagian. */
    private fun replaceWithEdits(pattern: Regex, body: String, replacement: String): Replaced? {
        val matcher = pattern.toPattern().matcher(body)
        val builder = StringBuilder(body.length)
        val edits = mutableListOf<ReplaceEdit>()
        var lastEnd = 0
        while (matcher.find()) {
            val newStart = builder.length + (matcher.start() - lastEnd)
            matcher.appendReplacement(builder, replacement)
            edits += ReplaceEdit(matcher.start(), matcher.end(), newStart, builder.length)
            lastEnd = matcher.end()
        }
        if (edits.isEmpty()) return null
        matcher.appendTail(builder)
        return Replaced(builder.toString(), edits)
    }

    private data class Replaced(val text: String, val edits: List<ReplaceEdit>)

    fun updateSettings(transform: (Settings) -> Settings) {
        update { data -> data.copy(settings = transform(data.settings)) }
    }

    fun addPhrase(phrase: String) {
        if (phrase.isBlank()) return
        updateSettings { settings ->
            settings.copy(phrases = (settings.phrases + phrase.trim()).distinct().take(20))
        }
    }

    fun removePhrase(phrase: String) {
        updateSettings { settings -> settings.copy(phrases = settings.phrases - phrase) }
    }

    fun exportJson(): String = json.encodeToString(
        AppData.serializer(),
        _state.value.copy(settings = _state.value.settings.copy(lastDocId = null))
    )

    fun importJson(text: String): Result<Unit> = runCatching {
        val parsed = json.decodeFromString(AppData.serializer(), text)
        require(parsed.schema in 1..2) { "Versi cadangan tidak dikenal." }
        require(parsed.books.isNotEmpty() || parsed.chapters.isEmpty()) { "Cadangan tidak berisi buku." }
        val migrated = migrate(parsed)
        saveNow(migrated)
        _state.value = migrated
    }

    fun resetAll() {
        val empty = AppData(settings = Settings())
        saveNow(empty)
        _state.value = empty
    }
}

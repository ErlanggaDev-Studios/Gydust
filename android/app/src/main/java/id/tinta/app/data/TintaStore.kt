package id.tinta.app.data

import android.content.Context
import android.util.AtomicFile
import id.tinta.app.ui.editor.ReplaceEdit
import id.tinta.app.ui.editor.markdownToRich
import id.tinta.app.ui.editor.normalizeSpans
import id.tinta.app.ui.editor.spansAfterReplace
import id.tinta.app.sync.Merge
import id.tinta.app.sync.MergeReport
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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.util.UUID
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private const val MAX_SNAPSHOTS = 40
private const val CURRENT_SCHEMA = 2
private const val DAY_MILLIS = 24L * 60L * 60L * 1000L

/** Jeda cadangan otomatis sesudah ada perubahan, supaya tidak menulis terlalu sering. */
private const val BACKUP_DEBOUNCE_MILLIS = 30_000L

class TintaStore(context: Context) {
    private val appContext = context.applicationContext
    private val file = File(context.filesDir, "tinta.json")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var saveJob: Job? = null
    private var backupJob: Job? = null
    private val writeLock = Any()
    // Cadangan otomatis tidak boleh dua-duanya menulis berkas pada waktu bersamaan.
    private val backupLock = Any()
    @Volatile private var lastBackupJson: String? = null
    @Volatile private var lastBackupFailure = ""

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
        scheduleBackup()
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
                    tags = normalizeTags(tags),
                    cover = cover,
                    createdAt = stamp,
                    updatedAt = stamp,
                )
            )
        }
        return id
    }

    fun updateBook(id: String, title: String, tags: List<String>, cover: Int, author: String = "") {
        update { data ->
            data.copy(
                books = data.books.map {
                    if (it.id == id) it.copy(
                        title = title.ifBlank { "Tanpa judul" },
                        author = author.trim(),
                        tags = normalizeTags(tags),
                        cover = cover,
                        updatedAt = now(),
                    ) else it
                }
            )
        }
    }

    /**
     * Simpan berkas gambar sampul lalu pasang ke buku.
     * [source] adalah gambar asli sebelum dipotong; dipakai untuk mengatur ulang potongan.
     * Gagal membaca gambar mengembalikan false.
     */
    fun setBookCover(id: String, image: ByteArray, source: ByteArray? = null): Boolean {
        if (book(id) == null) return false
        val name = runCatching { CoverFiles.save(appContext, id, image) }.getOrNull() ?: return false
        val previous = book(id)?.coverImage.orEmpty()
        if (source != null) runCatching { CoverFiles.saveSource(appContext, id, name, source) }
        update { data ->
            data.copy(
                books = data.books.map {
                    if (it.id == id) it.copy(coverImage = name, updatedAt = now()) else it
                }
            )
        }
        if (previous.isNotBlank() && previous != name) {
            CoverFiles.delete(appContext, id, previous)
            CoverFiles.delete(appContext, id, CoverFiles.sourceName(previous))
        }
        return true
    }

    /** Gambar asli sampul untuk mengatur ulang potongan, atau sampulnya sendiri bila tidak ada. */
    fun coverSource(id: String): ByteArray? {
        val name = book(id)?.coverImage.orEmpty()
        if (name.isBlank()) return null
        return CoverFiles.read(appContext, id, CoverFiles.sourceName(name))
            ?: CoverFiles.read(appContext, id, name)
    }

    fun removeBookCover(id: String) {
        val previous = book(id)?.coverImage.orEmpty()
        if (previous.isBlank()) return
        update { data ->
            data.copy(
                books = data.books.map {
                    if (it.id == id) it.copy(coverImage = "", updatedAt = now()) else it
                }
            )
        }
        CoverFiles.delete(appContext, id, previous)
        CoverFiles.delete(appContext, id, CoverFiles.sourceName(previous))
    }

    fun deleteBook(id: String) {
        CoverFiles.deleteAll(appContext, id)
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

    /** Spasi dipangkas, entri kosong dibuang, dan tag kembar (tanpa beda huruf) disatukan. */
    private fun normalizeTags(tags: List<String>): List<String> =
        tags.map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .take(6)

    /**
     * Versi pengaman sebelum pemulihan atau penggantian massal.
     *
     * Isi yang sama tidak membuat kartu kembar: versi manual hanya menaikkan label
     * versi terakhir. Saat kuota tercapai, versi MANUAL tidak ikut tergeser; hanya
     * versi otomatis yang dipotong sampai total 40.
     */
    private fun withSnapshot(data: AppData, chapter: Chapter, kind: String): AppData {
        if (chapter.body.isBlank()) return data
        val own = data.snapshots.filter { it.chapterId == chapter.id }
        val latest = own.maxByOrNull { it.createdAt }
        val same = latest != null &&
            latest.body == chapter.body &&
            latest.spans == chapter.spans &&
            latest.title == chapter.title
        if (same) {
            if (kind == "manual" && latest.kind != "manual") {
                val promoted = latest.copy(kind = "manual", createdAt = now())
                return data.copy(
                    snapshots = data.snapshots.map { if (it.id == promoted.id) promoted else it }
                )
            }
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
        val merged = (listOf(snapshot) + own).sortedByDescending { it.createdAt }
        val manual = merged.filter { it.kind == "manual" }
        val automatic = merged
            .filterNot { it.kind == "manual" }
            .take((MAX_SNAPSHOTS - manual.size).coerceAtLeast(0))
        val kept = (manual + automatic).sortedByDescending { it.createdAt }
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

    /**
     * Ganti teks di semua naskah terpilih. [tag] membatasi ke buku yang punya tag itu.
     * Kata kunci kosong hanya diperbolehkan bila [tag] diisi: hasilnya 0 perubahan.
     */
    fun replaceAll(
        query: String,
        replacement: String,
        regex: Boolean,
        caseSensitive: Boolean,
        bookId: String?,
        tag: String? = null,
    ): Int {
        if (query.isEmpty()) return 0
        // Tag tanpa kata kunci tidak bisa mengganti apa pun.
        val allowedBooks = tag?.let { wanted ->
            _state.value.books.filter { book ->
                book.tags.any { it.equals(wanted, ignoreCase = true) }
            }.map { it.id }.toSet()
        }
        lastReplace = null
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
                if (allowedBooks != null && chapter.bookId !in allowedBooks) return@map chapter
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
        if (count > 0) lastReplace = count
        return count
    }

    /**
     * Jumlah perubahan pada penggantian teks massal terakhir.
     * Angka bukan nol berarti tombol Urungkan tersedia.
     */
    var lastReplace: Int? = null
        private set

    /** Ambil kembali isi naskah sebelum penggantian massal terakhir. */
    fun undoReplace(): Int {
        val newest = _state.value.snapshots
            .filter { it.kind == "sebelum-ganti" }
            .groupBy { it.chapterId }
            .mapNotNull { (_, versions) -> versions.maxByOrNull { it.createdAt } }
        var restored = 0
        for (version in newest) {
            val chapter = chapterOf(_state.value, version.chapterId) ?: continue
            updateChapterBody(version.chapterId, version.body, version.spans)
            if (version.title.isNotBlank()) updateChapterTitle(chapter.id, version.title)
            // Buang versi itu agar Urungkan berikutnya tidak mengembalikan hal sama.
            update { data ->
                data.copy(snapshots = data.snapshots.filterNot { it.id == version.id })
            }
            restored += 1
        }
        lastReplace = null
        return restored
    }

    /** Pasang kembali buku beserta bab, bagian, dan riwayatnya dari salinan [state]. */
    fun restoreBookSnapshot(state: AppData) {
        update { data ->
            val missingBooks = state.books.filter { saved -> data.books.none { it.id == saved.id } }
            if (missingBooks.isEmpty()) return@update data
            val ids = missingBooks.map { it.id }.toSet()
            data.copy(
                books = data.books + missingBooks,
                chapters = data.chapters.filterNot { it.bookId in ids } +
                    state.chapters.filter { it.bookId in ids },
                snapshots = data.snapshots + state.snapshots.filter { snap ->
                    state.chapters.any { it.id == snap.chapterId && it.bookId in ids }
                },
                settings = data.settings.copy(
                    lastDocId = state.settings.lastDocId?.takeIf { doc ->
                        state.chapters.any { it.id == doc && it.bookId in ids }
                    } ?: data.settings.lastDocId,
                ),
            )
        }
    }

    /** Ganti semua kecocokan dan catat posisi lama/baru tiap bagian. */
    private fun replaceWithEdits(pattern: Regex, body: String, replacement: String): Replaced? {
        val matcher = pattern.toPattern().matcher(body)
        // StringBuffer, bukan StringBuilder: overload Matcher untuk StringBuilder baru
        // ada di API 34, sedangkan minSdk aplikasi 26.
        val builder = StringBuffer(body.length)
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

    fun updateProfile(transform: (AuthorProfile) -> AuthorProfile) {
        updateSettings { settings -> settings.copy(profile = transform(settings.profile)) }
    }

    /**
     * Nama penulis untuk sampul dan ekspor: nama di buku, lalu nama pena
     * di profil, dan terakhir "Tanpa penulis".
     */
    fun authorFor(book: Book): String =
        book.author.ifBlank { _state.value.settings.profile.penName }.ifBlank { "Tanpa penulis" }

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
        // Versi skema ikut di dalam berkas, supaya pemulihan lintas versi APK
        // bisa memilih migrasi yang benar.
        _state.value.copy(
            schema = CURRENT_SCHEMA,
            settings = _state.value.settings.copy(
                lastDocId = null,
                // Kata sandi dan token tidak ikut ke berkas cadangan atau cloud.
                // Berkas ini bisa dibagikan atau tersimpan di repo publik.
                sync = _state.value.settings.sync.copy(
                    webdavPassword = "",
                    githubToken = "",
                    clientSecret = "",
                    accessToken = "",
                    refreshToken = "",
                    tokenExpiresAt = 0L,
                ),
            ),
        )
    )

    /**
     * Tulis cadangan ke folder SAF yang sudah dipilih.
     *
     * Satu berkas `tinta-cadangan.json` selalu ditimpa, termasuk berkas kembar
     * dari versi lama. Nama berkas baru hanya dibuat bila belum ada sama sekali.
     */
    fun backupNow(): Boolean {
        val settings = _state.value.settings
        if (settings.backupFolder.isBlank()) return false
        val json = exportJson()
        return synchronized(backupLock) {
            val known = setOf(settings.backupDocUri).filter { it.isNotBlank() }.toSet()
            val uri = runCatching {
                AutoBackup.write(appContext, settings.backupFolder, settings.backupDocUri, json, known)
            }.getOrNull()
            if (uri == null) {
                lastBackupFailure = "Cadangan gagal ditulis. Periksa folder atau jaringan."
                return@synchronized false
            }
            lastBackupJson = json
            lastBackupFailure = ""
            updateSettings {
                it.copy(lastBackupAt = System.currentTimeMillis(), backupDocUri = uri.toString())
            }
            true
        }
    }

    /** Pesan kegagalan cadangan terakhir, kosong berarti tidak ada masalah. */
    fun backupFailure(): String = lastBackupFailure

    /**
     * Cadangkan sekarang bila isinya berubah sejak cadangan terakhir.
     * Mengembalikan true bila tidak ada yang perlu ditulis.
     */
    private fun backupIfChanged(): Boolean {
        val settings = _state.value.settings
        if (!settings.autoBackup || settings.backupFolder.isBlank()) return true
        if (exportJson() == lastBackupJson) return true
        return backupNow()
    }

    /**
     * Jadwalkan cadangan sesudah jeda singkat. Setiap perubahan menunda jadwal,
     * jadi menulis lancar menghasilkan satu cadangan, bukan banyak.
     */
    private fun scheduleBackup() {
        val settings = _state.value.settings
        if (!settings.autoBackup || settings.backupFolder.isBlank()) return
        backupJob?.cancel()
        backupJob = scope.launch {
            delay(BACKUP_DEBOUNCE_MILLIS)
            runCatching { backupIfChanged() }
        }
    }

    /** Dipanggil saat aplikasi tampil lagi; menulis cadangan yang tertunda. */
    fun requestAutoBackup() {
        scope.launch { runCatching { backupIfChanged() } }
    }

    /**
     * Dipanggil saat aplikasi ke latar: simpan ke berkas, lalu cadangkan segera
     * bila ada perubahan. Berjalan di thread lain supaya layar tidak tersendat.
     */
    fun backupOnBackground() {
        val settings = _state.value.settings
        if (!settings.autoBackup || settings.backupFolder.isBlank()) return
        scope.launch { runCatching { backupIfChanged() } }
    }

    /**
     * Pakai cadangan di folder bila isinya lebih lengkap dari data sekarang.
     * Dipakai sebelum cadangan pertama menimpa berkas lama atau kembarannya.
     */
    private fun adoptRicherBackup() {
        val settings = _state.value.settings
        if (settings.backupFolder.isBlank()) return
        val candidates = listOfNotNull(
            runCatching { AutoBackup.readDuplicate(appContext, settings.backupFolder) }.getOrNull(),
            lastBackupJson,
        )
        for (text in candidates) {
            val loaded = runCatching {
                json.decodeFromString(AppData.serializer(), text)
            }.getOrNull() ?: continue
            val current = _state.value
            val worth = loaded.chapters.size > current.chapters.size ||
                (loaded.chapters.size == current.chapters.size &&
                    loaded.schema > current.schema)
            if (!worth) continue
            // Data yang ada sekarang disimpan sebagai salinan supaya tetap bisa dipulihkan.
            runCatching {
                file.copyTo(File(file.parentFile, "tinta-sebelum-cadangan.json"), overwrite = true)
            }
            _state.value = loaded.copy(schema = CURRENT_SCHEMA)
            // Simpan segera, karena berkas lama mungkin milik pemakaian sebelumnya.
            flush()
            return
        }
    }

    /** Samakan berkas cadangan dengan data sekarang, dipakai sesudah folder dipilih. */
    fun backupFresh(): Boolean {
        adoptRicherBackup()
        return backupNow()
    }

    private fun JsonObject.text(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.number(key: String): Long =
        (this[key] as? JsonPrimitive)?.longOrNull ?: 0L

    private fun JsonObject.decimal(key: String): Float? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.toFloatOrNull()

    private fun JsonObject.flag(key: String): Boolean =
        (this[key] as? JsonPrimitive)?.booleanOrNull ?: false

    private fun JsonObject.items(key: String): List<JsonObject> =
        (this[key] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()

    private fun JsonObject.strings(key: String): List<String> =
        (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList()

    /**
     * Cadangan web memakai `docs` dan `volumes` terpisah.
     * Cadangan Android memakai `chapters` dan volume di dalam buku.
     */
    private fun fromWebBackup(root: JsonObject): AppData {
        val volumesByBook = root.items("volumes").groupBy { it.text("bookId") }
        val books = root.items("books").mapNotNull { item ->
            val id = item.text("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            Book(
                id = id,
                title = item.text("title")?.takeIf { it.isNotBlank() } ?: "Tanpa judul",
                tags = item.strings("tags"),
                cover = webCoverColor(item.text("color")),
                author = item.text("author").orEmpty(),
                coverImage = runCatching {
                    val data = item.text("coverImage") ?: return@runCatching ""
                    val separator = data.indexOf(',')
                    CoverFiles.save(appContext, id, decodeBase64(data.substring(separator + 1)))
                }.getOrDefault(""),
                volumes = (volumesByBook[id] ?: emptyList())
                    .sortedBy { it.number("order") }
                    .mapNotNull { volume ->
                        val volumeId = volume.text("id")?.takeIf { it.isNotBlank() }
                            ?: return@mapNotNull null
                        Volume(volumeId, volume.text("title") ?: "Bagian baru")
                    },
                createdAt = item.number("createdAt").takeIf { it > 0 } ?: now(),
                updatedAt = item.number("updatedAt").takeIf { it > 0 } ?: now(),
            )
        }
        require(books.isNotEmpty()) { "Cadangan tidak berisi buku." }
        val bookIds = books.map { it.id }.toSet()
        val volumeIds = books.flatMap { it.volumes }.map { it.id }.toSet()

        val markdownDocs = root.items("docs")
            .filter { it.flag("markdown") }
            .mapNotNull { it.text("id") }
            .toSet()
        val chapters = root.items("docs").mapNotNull { item ->
            val id = item.text("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val bookId = item.text("bookId") ?: return@mapNotNull null
            if (bookId !in bookIds) return@mapNotNull null
            val body = item.text("body").orEmpty()
            val (text, spans) = if (id in markdownDocs) markdownToRich(body) else body to emptyList()
            Chapter(
                id = id,
                bookId = bookId,
                volumeId = item.text("volumeId")?.takeIf { it in volumeIds },
                title = item.text("title")?.takeIf { it.isNotBlank() } ?: "Tanpa judul",
                body = text,
                markdown = false,
                spans = spans,
                order = item.number("order").toInt(),
                createdAt = item.number("createdAt").takeIf { it > 0 } ?: now(),
                updatedAt = item.number("updatedAt").takeIf { it > 0 } ?: now(),
                deletedAt = item.number("deletedAt").takeIf { it > 0 },
            )
        }
        val chapterIds = chapters.map { it.id }.toSet()

        val snapshots = root.items("snapshots").mapNotNull { item ->
            val chapterId = item.text("docId") ?: return@mapNotNull null
            if (chapterId !in chapterIds) return@mapNotNull null
            val body = item.text("body").orEmpty()
            val (text, spans) = if (chapterId in markdownDocs) markdownToRich(body) else body to emptyList()
            Snapshot(
                id = item.text("id") ?: "$chapterId-${item.number("createdAt")}",
                chapterId = chapterId,
                body = text,
                title = item.text("title").orEmpty(),
                spans = spans,
                kind = when (item.text("reason")) {
                    "manual" -> "manual"
                    "before-restore" -> "sebelum-pulih"
                    else -> "auto"
                },
                createdAt = item.number("createdAt").takeIf { it > 0 } ?: now(),
            )
        }

        val daily = (root["stats"] as? JsonObject)?.mapNotNull { (date, value) ->
            val words = (value as? JsonPrimitive)?.longOrNull?.toInt() ?: return@mapNotNull null
            if (words <= 0) return@mapNotNull null
            DayStat(date, words)
        }?.sortedBy { it.date } ?: emptyList()

        val raw = root["settings"] as? JsonObject
        val settings = Settings(
            theme = when (raw?.text("theme")) {
                "sepia" -> "sepia"
                "night" -> "malam"
                "graphite" -> "grafit"
                else -> "kertas"
            },
            fontSize = raw?.decimal("fontSize")?.takeIf { it > 0f } ?: 19f,
            lineHeight = raw?.decimal("lineHeight")?.takeIf { it > 0f } ?: 1.75f,
            font = raw?.text("font")?.takeIf { it in setOf("serif", "sans", "mono") } ?: "serif",
            dailyGoal = raw?.number("dailyGoal")?.takeIf { it > 0 }?.toInt() ?: 500,
            widthDp = raw?.number("pageWidth")?.takeIf { it > 0 }?.toInt() ?: 720,
            paragraphSpacing = raw?.decimal("paragraphSpacing")?.let { it / 24f } ?: 0.6f,
            rulings = raw?.flag("rulings") ?: false,
            phrases = raw?.strings("phrases")?.takeIf { it.isNotEmpty() } ?: DEFAULT_PHRASES,
            lastDocId = null,
        )

        return AppData(
            schema = 2,
            books = books,
            chapters = chapters,
            snapshots = snapshots,
            daily = daily,
            settings = settings,
        )
    }

    /** Cadangan web menyimpan warna sampul sebagai nama; Android memakai urutan gradien. */
    private fun webCoverColor(color: String?): Int = when (color) {
        "ink" -> 1
        "moss" -> 2
        "plum" -> 3
        "sun" -> 4
        else -> 0
    }

    private fun decodeBase64(value: String): ByteArray =
        android.util.Base64.decode(value.trim(), android.util.Base64.DEFAULT)

    /**
     * Baca teks cadangan menjadi [AppData]. Bentuk web (`docs`) dan Android
     * (`chapters`) sama-sama diterima, jadi sinkronisasi bisa memakai berkas lama.
     */
    private fun parseBackup(text: String): AppData {
        val root = json.parseToJsonElement(text) as? JsonObject
            ?: throw IllegalArgumentException("Berkas cadangan tidak valid.")
        return when {
            root["chapters"] is JsonArray -> {
                val parsed = json.decodeFromJsonElement(AppData.serializer(), root)
                require(parsed.schema in 1..CURRENT_SCHEMA) {
                    "Cadangan ini berasal dari versi Tinta yang lebih baru. Perbarui aplikasi dulu."
                }
                require(parsed.books.isNotEmpty() || parsed.chapters.isEmpty()) {
                    "Cadangan tidak berisi buku."
                }
                migrate(parsed)
            }
            root["docs"] is JsonArray -> fromWebBackup(root)
            else -> throw IllegalArgumentException("Berkas ini bukan cadangan Tinta.")
        }
    }

    fun importJson(text: String): Result<Unit> = runCatching {
        val data = parseBackup(text)
        saveNow(data)
        _state.value = data
    }

    /**
     * Gabungkan cadangan dari perangkat atau cloud lain ke pustaka ini.
     * Tidak ada tulisan yang dihapus; hanya data yang lebih baru menimpa.
     */
    fun applySyncJson(text: String): Result<MergeReport> = runCatching {
        val remote = parseBackup(text)
        synchronized(writeLock) {
            val local = _state.value
            val merged = Merge.merge(local, remote)
            val report = Merge.report(local, merged)
            if (merged != local) saveNow(merged)
            _state.value = merged
            report
        }
    }

    fun resetAll() {
        val empty = AppData(settings = Settings())
        saveNow(empty)
        _state.value = empty
    }
}

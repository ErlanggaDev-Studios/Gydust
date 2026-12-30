package id.gydust.app.data

// Inti penyimpanan Gydust: state aplikasi, muat/simpan berkas, dan jembatan
// ke file operasi buku, naskah, snapshot, setelan, statistik, serta cadangan.

import android.content.Context
import android.util.AtomicFile
import id.gydust.app.import.ImportBookInput
import id.gydust.app.import.ImportChapter
import id.gydust.app.ui.editor.markdownToRich
import id.gydust.app.sync.MergeReport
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

internal const val CURRENT_SCHEMA = 3
internal const val MAX_SNAPSHOTS = 40
/** Tombstone disimpan 90 hari di cloud. */
internal const val TOMBSTONE_TTL_MILLIS = 90L * 24 * 3600 * 1000

/**
 * Migrasi skema 1/2 ke skema 3 tanpa Android, supaya bisa diuji di JVM.
 * Skema 1 memindahkan penanda Markdown ke [StyleSpan]; skema 3 menambah
 * tombstone dan membuang tombstone yang sudah lewat 90 hari.
 */
internal fun migrateData(data: AppData, now: Long): AppData {
    if (data.schema >= CURRENT_SCHEMA) return data
    val upTo2 = if (data.schema >= 2) data else data.copy(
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
    return if (upTo2.schema >= CURRENT_SCHEMA) upTo2 else upTo2.copy(
        schema = CURRENT_SCHEMA,
        tombstones = upTo2.tombstones.fresh(now),
    )
}

/** Penanda hapus permanen yang masih berlaku (belum kedaluwarsa). */
internal fun List<Tombstone>.fresh(now: Long): List<Tombstone> =
    this.filter { now - it.deletedAt < TOMBSTONE_TTL_MILLIS }

internal fun List<Tombstone>.put(id: String, kind: String, at: Long, now: Long): List<Tombstone> =
    fresh(now).filterNot { it.id == id && it.kind == kind } + Tombstone(id, kind, at)

internal fun List<Tombstone>.remove(id: String): List<Tombstone> =
    filterNot { it.id == id }

/** Tombstone untuk buku ini atau bab mana pun di dalamnya. */
internal fun Tombstone.matches(bookId: String, chapterBookId: (String) -> String?): Boolean =
    (kind == "book" && id == bookId) || (kind == "chapter" && chapterBookId(id) == bookId)

class GydustStore(context: Context) {
    internal val appContext = context.applicationContext
    internal val file = File(context.filesDir, "libratamentum.json")
    internal val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }
    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var saveJob: Job? = null
    internal val writeLock = Any()

    /** Dipanggil setiap data lokal berubah, dipakai mesin sinkronisasi Google Drive. */
    internal var onLocalChange: (() -> Unit)? = null

    private val books = StoreBooks(this)
    private val chapters = StoreChapters(this)
    private val snapshots = StoreSnapshots(this)
    private val settingsStore = StoreSettings(this)
    private val stats = StoreStats(this)
    private val backup = StoreBackup(this)
    private val imports = StoreImport(this)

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
            runCatching { file.copyTo(File(file.parentFile, "libratamentum-rusak.json"), overwrite = true) }
            val seeded = migrate(Seed.create().copy(schema = 1))
            saveNow(seeded)
            return seeded
        }
        if (decoded.schema >= CURRENT_SCHEMA) return decoded
        val migrated = migrate(decoded)
        saveNow(migrated)
        return migrated
    }

    /**
     * Cadangan versi 1 menyimpan penanda Markdown di [Chapter.body].
     * Versi ini memindahkannya ke [StyleSpan] supaya teks murni tanpa `**`.
     */
    internal fun migrate(data: AppData): AppData = migrateData(data, System.currentTimeMillis())

    internal fun saveNow(data: AppData) {
        synchronized(writeLock) {
            val atomic = AtomicFile(file)
            val stream = atomic.startWrite()
            try {
                stream.write(json.encodeToString(AppData.serializer(), data).toByteArray(Charsets.UTF_8))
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
        synchronized(writeLock) {
            _state.value = transform(_state.value)
        }
        scheduleSave()
        backup.scheduleBackup()
        onLocalChange?.invoke()
    }

    internal fun now(): Long = System.currentTimeMillis()

    internal fun chapterOf(data: AppData, id: String): Chapter? =
        data.chapters.firstOrNull { chapter ->
            chapter.id == id && chapter.deletedAt == null &&
                data.books.any { it.id == chapter.bookId && it.deletedAt == null }
        }

    internal fun currentData(): AppData = _state.value

    internal fun setCurrent(data: AppData) {
        _state.value = data
    }

    internal fun adoptState(data: AppData) {
        _state.value = data
        flush()
    }

    fun book(id: String): Book? = _state.value.books.firstOrNull { it.id == id && it.deletedAt == null }

    fun chapter(id: String): Chapter? = chapterOf(_state.value, id)

    internal fun activeBook(data: AppData, id: String): Book? =
        data.books.firstOrNull { it.id == id && it.deletedAt == null }

    fun addWords(daily: List<DayStat>, delta: Int): List<DayStat> = stats.addWords(daily, delta)

    fun createBook(title: String, tags: List<String>, cover: Int): String =
        books.createBook(title, tags, cover)

    fun updateBook(id: String, title: String, tags: List<String>, cover: Int, author: String = "") =
        books.updateBook(id, title, tags, cover, author)

    /** Simpan buku hasil impor sebagai buku biasa; mengembalikan ID buku baru. */
    fun importBook(input: ImportBookInput): String = imports.importBook(input)

    /** Tambahkan bab hasil impor ke akhir buku yang ada; mengembalikan jumlah bab. */
    fun appendImportedChapters(bookId: String, chapters: List<ImportChapter>): Int =
        imports.appendToBook(bookId, chapters)

    fun setBookCover(id: String, image: ByteArray, source: ByteArray? = null): Boolean =
        books.setBookCover(id, image, source)

    fun coverSource(id: String): ByteArray? = books.coverSource(id)

    fun removeBookCover(id: String) = books.removeBookCover(id)

    fun deleteBook(id: String) = books.deleteBook(id)

    fun restoreBook(id: String) = books.restoreBook(id)

    fun purgeBook(id: String) = books.purgeBook(id)

    fun addVolume(bookId: String, title: String) = books.addVolume(bookId, title)

    fun deleteVolume(bookId: String, volumeId: String) = books.deleteVolume(bookId, volumeId)

    fun reorderVolumes(bookId: String, orderedIds: List<String>) =
        books.reorderVolumes(bookId, orderedIds)

    fun renameVolume(bookId: String, volumeId: String, title: String) =
        books.renameVolume(bookId, volumeId, title)

    fun restoreBookSnapshot(state: AppData) = books.restoreBookSnapshot(state)

    fun createChapter(bookId: String, volumeId: String?, title: String): String =
        chapters.createChapter(bookId, volumeId, title)

    fun updateChapterTitle(id: String, title: String) = chapters.updateChapterTitle(id, title)

    fun updateChapterBody(id: String, body: String, spans: List<StyleSpan>) =
        chapters.updateChapterBody(id, body, spans)

    fun moveChapter(id: String, volumeId: String?) = chapters.moveChapter(id, volumeId)

    fun reorderChapters(bookId: String, orderedIds: List<String>) =
        chapters.reorderChapters(bookId, orderedIds)

    fun moveChapterToBook(id: String, bookId: String, volumeId: String?) =
        chapters.moveChapterToBook(id, bookId, volumeId)

    fun emptyTrash() = chapters.emptyTrash()

    fun duplicateChapter(id: String): String? = chapters.duplicateChapter(id)

    fun deleteChapter(id: String) = chapters.deleteChapter(id)

    fun restoreChapter(id: String) = chapters.restoreChapter(id)

    fun purgeChapter(id: String) = chapters.purgeChapter(id)

    fun openChapter(id: String) = chapters.openChapter(id)

    fun snapshotIfChanged(id: String) = snapshots.snapshotIfChanged(id)

    fun manualSnapshot(id: String) = snapshots.manualSnapshot(id)

    fun snapshotsFor(id: String): List<Snapshot> = snapshots.snapshotsFor(id)

    fun restoreSnapshot(snapshotId: String) = snapshots.restoreSnapshot(snapshotId)

    /**
     * Jumlah perubahan pada penggantian teks massal terakhir.
     * Angka bukan nol berarti tombol Urungkan tersedia.
     */
    var lastReplace: Int? = null
        private set

    internal fun markLastReplace(value: Int?) {
        lastReplace = value
    }

    fun replaceAll(
        query: String,
        replacement: String,
        regex: Boolean,
        caseSensitive: Boolean,
        bookId: String?,
        tag: String? = null,
    ): Int = snapshots.replaceAll(query, replacement, regex, caseSensitive, bookId, tag)

    fun undoReplace(): Int = snapshots.undoReplace()

    fun updateProfile(transform: (AuthorProfile) -> AuthorProfile) =
        settingsStore.updateProfile(transform)

    fun authorFor(book: Book): String = settingsStore.authorFor(book)

    fun updateSettings(transform: (Settings) -> Settings) = settingsStore.updateSettings(transform)

    fun addPhrase(phrase: String) = settingsStore.addPhrase(phrase)

    fun removePhrase(phrase: String) = settingsStore.removePhrase(phrase)

    fun exportBackupJson(): String = backup.exportBackupJson()

    fun exportJson(): String = backup.exportJson()

    fun backupNow(): Boolean = backup.backupNow()

    fun backupFailure(): String = backup.backupFailure()

    fun requestAutoBackup() = backup.requestAutoBackup()

    fun backupOnBackground() = backup.backupOnBackground()

    fun backupFresh(): Boolean = backup.backupFresh()

    fun importJson(text: String): Result<Unit> = backup.importJson(text)

    fun conflicts(): List<ConflictItem> = backup.conflicts()

    fun dismissConflicts(id: String? = null) = backup.dismissConflicts(id)

    fun applySyncJson(text: String): Result<MergeReport> = backup.applySyncJson(text)

    fun saveSyncBase(text: String) = backup.saveSyncBaseJson(text)

    fun sameSyncContent(text: String): Boolean = backup.sameSyncContent(text)

    fun resetAll() = backup.resetAll()
}

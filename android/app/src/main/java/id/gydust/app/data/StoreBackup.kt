package id.gydust.app.data

// Cadangan Gydust: ekspor/impor JSON, cadangan otomatis SAF, sinkronisasi, dan reset.

import id.gydust.app.ui.editor.markdownToRich
import id.gydust.app.sync.Merge
import id.gydust.app.sync.MergeReport
import kotlinx.serialization.Serializable
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.io.File

/** Satu bab yang versi kalahnya tersimpan sebagai snapshot `konflik`. */
@Serializable
data class ConflictItem(
    val id: String,
    val chapterId: String,
    val title: String = "",
    val at: Long = 0L,
)

@Serializable
internal data class ConflictList(val items: List<ConflictItem> = emptyList())

/** Jeda cadangan otomatis sesudah ada perubahan, supaya tidak menulis terlalu sering. */
private const val BACKUP_DEBOUNCE_MILLIS = 30_000L

/**
 * Bersihkan data untuk ekspor atau cloud: tanpa kata sandi, token, Client ID,
 * dan tanpa penanda naskah terakhir. Bisa diuji tanpa Android.
 */
internal fun sanitizeForExport(data: AppData): AppData = data.copy(
    schema = CURRENT_SCHEMA,
    settings = data.settings.copy(
        lastDocId = null,
        backupDocUri = "",
        sync = data.settings.sync.copy(
            webdavPassword = "",
            githubToken = "",
            clientId = "",
            clientSecret = "",
            accessToken = "",
            refreshToken = "",
            tokenExpiresAt = 0L,
        ),
    ),
)

internal class StoreBackup(private val store: GydustStore) {
    private var backupJob: Job? = null
    // Cadangan otomatis tidak boleh dua-duanya menulis berkas pada waktu bersamaan.
    private val backupLock = Any()
    @Volatile private var lastBackupJson: String? = null
    @Volatile private var lastBackupFailure = ""

    /** Daftar konflik yang belum ditutup, untuk ikut berkas cloud (bukan cadangan lokal). */
    fun pendingConflicts(): List<ConflictItem> = conflicts()

    private fun encodeExport(data: AppData, readerLastDocId: String?): String {
        val base = store.json.encodeToJsonElement(
            AppData.serializer(),
            sanitizeForExport(data),
        ) as JsonObject
        val docId = readerLastDocId?.trim().orEmpty()
        val withReader = if (docId.isNotEmpty()) {
            JsonObject(base + ("readerLastDocId" to JsonPrimitive(docId)))
        } else {
            base
        }
        return store.json.encodeToString(JsonObject.serializer(), withReader)
    }

    private fun embedCoversForExport(books: List<Book>): List<Book> = books.map { book ->
        val name = book.coverImage
        if (name.isBlank() || name.startsWith("data:image/")) return@map book
        val bytes = runCatching { CoverFiles.read(store.appContext, book.id, name) }.getOrNull()
            ?: return@map book.copy(coverImage = "")
        val mime = when (name.substringAfterLast('.', "").lowercase()) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            else -> "image/jpeg"
        }
        book.copy(
            coverImage = "data:$mime;base64," +
                android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP),
        )
    }

    private fun extractRemoteCovers(local: AppData, remote: AppData): AppData {
        val localById = local.books.associateBy { it.id }
        return remote.copy(
            books = remote.books.map { book ->
                val image = book.coverImage
                if (!image.startsWith("data:image/")) return@map book
                val saved = runCatching {
                    val separator = image.indexOf(',')
                    if (separator < 0) return@runCatching null
                    CoverFiles.save(store.appContext, book.id, decodeBase64(image.substring(separator + 1)))
                }.getOrNull()
                if (saved != null) book.copy(coverImage = saved)
                else book.copy(coverImage = localById[book.id]?.coverImage.orEmpty())
            },
        )
    }

    fun exportJson(): String {
        val current = store.currentData()
        val withCovers = current.copy(books = embedCoversForExport(current.books))
        // Versi skema ikut di dalam berkas, supaya pemulihan lintas versi APK
        // bisa memilih migrasi yang benar.
        return encodeExport(withCovers, current.settings.lastDocId)
    }

    fun exportBackupJson(): String {
        val current = store.currentData()
        return encodeExport(
            current.copy(books = embedCovers(store.appContext, current.books)),
            current.settings.lastDocId,
        )
    }

    /**
     * Tulis cadangan ke folder SAF yang sudah dipilih.
     *
     * Satu berkas `libratamentum-cadangan.json` selalu ditimpa, termasuk berkas kembar
     * dari versi lama. Nama berkas baru hanya dibuat bila belum ada sama sekali.
     */
    fun backupNow(): Boolean {
        val settings = store.currentData().settings
        if (settings.backupFolder.isBlank()) return false
        val lean = exportJson()
        val json = exportBackupJson()
        return synchronized(backupLock) {
            val known = setOf(settings.backupDocUri).filter { it.isNotBlank() }.toSet()
            val uri = runCatching {
                AutoBackup.write(store.appContext, settings.backupFolder, settings.backupDocUri, json, known)
            }.getOrNull()
            if (uri == null) {
                lastBackupFailure = "Cadangan gagal ditulis. Periksa folder atau jaringan."
                return@synchronized false
            }
            runCatching { AutoBackup.writeDaily(store.appContext, settings.backupFolder, json) }
            lastBackupJson = lean
            lastBackupFailure = ""
            store.updateSettings {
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
        val settings = store.currentData().settings
        if (!settings.autoBackup || settings.backupFolder.isBlank()) return true
        if (exportJson() == lastBackupJson) return true
        return backupNow()
    }

    /**
     * Jadwalkan cadangan sesudah jeda singkat. Setiap perubahan menunda jadwal,
     * jadi menulis lancar menghasilkan satu cadangan, bukan banyak.
     */
    fun scheduleBackup() {
        val settings = store.currentData().settings
        if (!settings.autoBackup || settings.backupFolder.isBlank()) return
        backupJob?.cancel()
        backupJob = store.scope.launch {
            delay(BACKUP_DEBOUNCE_MILLIS)
            runCatching { backupIfChanged() }
        }
    }

    /** Dipanggil saat aplikasi tampil lagi; menulis cadangan yang tertunda. */
    fun requestAutoBackup() {
        store.scope.launch { runCatching { backupIfChanged() } }
    }

    /**
     * Dipanggil saat aplikasi ke latar: simpan ke berkas, lalu cadangkan segera
     * bila ada perubahan. Berjalan di thread lain supaya layar tidak tersendat.
     */
    fun backupOnBackground() {
        val settings = store.currentData().settings
        if (!settings.autoBackup || settings.backupFolder.isBlank()) return
        store.scope.launch { runCatching { backupIfChanged() } }
    }

    /**
     * Pakai cadangan di folder bila isinya lebih lengkap dari data sekarang.
     * Dipakai sebelum cadangan pertama menimpa berkas lama atau kembarannya.
     */
    private fun adoptRicherBackup() {
        val settings = store.currentData().settings
        if (settings.backupFolder.isBlank()) return
        val candidates = listOfNotNull(
            runCatching { AutoBackup.readDuplicate(store.appContext, settings.backupFolder) }.getOrNull(),
            lastBackupJson,
        )
        for (text in candidates) {
            val loaded = runCatching {
                store.json.decodeFromString(AppData.serializer(), text)
            }.getOrNull() ?: continue
            val current = store.currentData()
            val worth = loaded.chapters.size > current.chapters.size ||
                (loaded.chapters.size == current.chapters.size &&
                    loaded.schema > current.schema)
            if (!worth) continue
            // Data yang ada sekarang disimpan sebagai salinan supaya tetap bisa dipulihkan.
            runCatching {
                store.file.copyTo(File(store.file.parentFile, "libratamentum-sebelum-cadangan.json"), overwrite = true)
            }
            store.adoptState(extractCovers(store.appContext, loaded).copy(schema = CURRENT_SCHEMA))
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
                    CoverFiles.save(store.appContext, id, decodeBase64(data.substring(separator + 1)))
                }.getOrDefault(""),
                coverSource = item.text("coverSource"),
                volumes = (volumesByBook[id] ?: emptyList())
                    .sortedBy { it.number("order") }
                    .mapNotNull { volume ->
                        val volumeId = volume.text("id")?.takeIf { it.isNotBlank() }
                            ?: return@mapNotNull null
                        Volume(volumeId, volume.text("title") ?: "Bagian baru")
                    },
                createdAt = item.number("createdAt").takeIf { it > 0 } ?: store.now(),
                updatedAt = item.number("updatedAt").takeIf { it > 0 } ?: store.now(),
                deletedAt = item.number("deletedAt").takeIf { it > 0 },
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
                createdAt = item.number("createdAt").takeIf { it > 0 } ?: store.now(),
                updatedAt = item.number("updatedAt").takeIf { it > 0 } ?: store.now(),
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
                createdAt = item.number("createdAt").takeIf { it > 0 } ?: store.now(),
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
            schema = CURRENT_SCHEMA,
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
        val root = store.json.parseToJsonElement(text) as? JsonObject
            ?: throw IllegalArgumentException("Berkas cadangan tidak valid.")
        return when {
            root["chapters"] is JsonArray -> {
                val parsed = store.json.decodeFromJsonElement(AppData.serializer(), root)
                require(parsed.schema in 1..CURRENT_SCHEMA) {
                    "Cadangan ini berasal dari versi Gydust yang lebih baru. Perbarui aplikasi dulu."
                }
                require(parsed.books.isNotEmpty() || parsed.chapters.isEmpty()) {
                    "Cadangan tidak berisi buku."
                }
                store.migrate(parsed)
            }
            root["docs"] is JsonArray -> fromWebBackup(root)
            else -> throw IllegalArgumentException("Berkas ini bukan cadangan Gydust.")
        }
    }

    fun importJson(text: String): Result<Unit> = runCatching {
        val data = extractCovers(store.appContext, parseBackup(text))
        store.saveNow(data)
        store.setCurrent(data)
    }

    /**
     * Gabungkan cadangan dari perangkat atau cloud lain ke pustaka ini.
     * Tidak ada tulisan yang dihapus; hanya data yang lebih baru menimpa.
     */
    fun applySyncJson(text: String): Result<MergeReport> = runCatching {
        val parsed = parseBackup(text)
        synchronized(store.writeLock) {
            val local = store.currentData()
            val base = readSyncBase()
            val now = store.now()
            val remote = extractRemoteCovers(local, parsed)
            val (merged, conflicts) = Merge.mergeWith(local, remote, now, base)
            val report = Merge.report(local, merged, conflicts)
            if (merged != local) store.saveNow(merged)
            store.setCurrent(merged)
            // Simpan keadaan cloud yang baru dibaca sebagai data dasar untuk gabung berikutnya.
            writeSyncBase(remote)
            if (conflicts.isNotEmpty()) recordConflicts(merged.chapters, conflicts)
            report
        }
    }

    /**
     * Konflik yang belum ditutup pengguna dicatat lokal di `libratamentum-konflik.json`.
     * Daftar ini tidak ikut disinkronkan; catatan tetap ada sampai pengguna menutupnya.
     */
    internal fun recordConflicts(chapters: List<Chapter>, ids: List<String>) {
        if (ids.isEmpty()) return
        val file = File(store.appContext.filesDir, CONFLICTS_FILE)
        val existing = runCatching { store.json.decodeFromString(ConflictList.serializer(), file.readText()) }.getOrNull()
        val titles = chapters.associate { it.id to it.title }
        val next = (existing?.items.orEmpty() + ids.map { id ->
            val chapterId = id.removePrefix("konflik-").substringBeforeLast("-")
            ConflictItem(
                id = id,
                chapterId = chapterId,
                title = titles[chapterId].orEmpty(),
                at = store.now(),
            )
        }).distinctBy { it.id }.takeLast(50)
        runCatching {
            val text = store.json.encodeToString(ConflictList.serializer(), ConflictList(next))
            val tmp = File(file.parentFile, "$CONFLICTS_FILE.tmp")
            tmp.writeText(text)
            tmp.renameTo(file)
        }
    }

    /** Daftar konflik yang belum ditutup. */
    fun conflicts(): List<ConflictItem> {
        val file = File(store.appContext.filesDir, CONFLICTS_FILE)
        return runCatching { store.json.decodeFromString(ConflictList.serializer(), file.readText()).items }
            .getOrDefault(emptyList())
    }

    /** Tutup satu konflik, atau semua bila [id] null. */
    fun dismissConflicts(id: String? = null) {
        val file = File(store.appContext.filesDir, CONFLICTS_FILE)
        val left = conflicts().filterNot { id == null || it.id == id }
        runCatching {
            val text = store.json.encodeToString(ConflictList.serializer(), ConflictList(left))
            val tmp = File(file.parentFile, "$CONFLICTS_FILE.tmp")
            tmp.writeText(text)
            tmp.renameTo(file)
        }
    }

    /** Keadaan cloud saat terakhir dibaca, hanya di perangkat ini. */
    private fun readSyncBase(): AppData? {
        val file = File(store.appContext.filesDir, SYNC_BASE_FILE)
        if (!file.exists()) return null
        return runCatching { parseBackup(file.readText()) }.getOrNull()
    }

    internal fun saveSyncBaseJson(text: String) {
        runCatching {
            val data = parseBackup(text)
            synchronized(store.writeLock) {
                writeSyncBase(data)
            }
        }
    }

    /** Apakah isi cadangan di cloud sudah sama dengan data sinkron lokal. */
    internal fun sameSyncContent(text: String): Boolean = runCatching {
        val local = store.currentData()
        val remote = extractRemoteCovers(local, parseBackup(text))
        syncSignature(local) == syncSignature(remote)
    }.getOrDefault(false)

    /** Sidik data yang ikut sinkron, tanpa setelan perangkat dan token. */
    private fun syncSignature(data: AppData): String {
        val safe = sanitizeForExport(data)
        val normalized = AppData(
            schema = CURRENT_SCHEMA,
            books = embedCoversForExport(safe.books),
            chapters = safe.chapters,
            snapshots = safe.snapshots,
            daily = safe.daily.sortedBy { it.date },
            tombstones = safe.tombstones.sortedWith(compareBy({ it.kind }, { it.id }, { it.deletedAt })),
            settings = Settings(
                profile = safe.settings.profile,
                phrases = safe.settings.phrases,
                dailyGoal = safe.settings.dailyGoal,
                exportFont = safe.settings.exportFont,
                sync = SyncSettings(portableUpdatedAt = safe.settings.sync.portableUpdatedAt),
            ),
        )
        return store.json.encodeToString(AppData.serializer(), normalized)
    }

    private fun writeSyncBase(data: AppData) {
        val file = File(store.appContext.filesDir, SYNC_BASE_FILE)
        runCatching {
            val text = store.json.encodeToString(AppData.serializer(), sanitizeForExport(data))
            val tmp = File(file.parentFile, "$SYNC_BASE_FILE.tmp")
            tmp.writeText(text)
            tmp.renameTo(file)
        }
    }

    private companion object {
        const val CONFLICTS_FILE = "libratamentum-konflik.json"
        const val SYNC_BASE_FILE = "libratamentum-syncbase.json"
    }

    fun resetAll() {
        val empty = AppData(settings = Settings())
        store.saveNow(empty)
        store.setCurrent(empty)
    }
}

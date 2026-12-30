package id.gydust.app.sync

import id.gydust.app.data.SyncSettings

/** Keadaan mesin sinkronisasi untuk ditampilkan di layar Sinkronisasi. */
internal data class EngineState(
    val busy: Boolean = false,
    val connected: Boolean = false,
    val pending: Boolean = false,
    val lastSyncAt: Long = 0L,
    val lastError: String = "",
    val message: String = "",
)

/** Jembatan ke penyimpanan aplikasi, dipisah supaya mesin bisa diuji tanpa Android. */
internal interface EngineHost {
    fun exportJson(): String
    fun applySyncJson(text: String): MergeReport
    fun updateSync(patch: (SyncSettings) -> SyncSettings)
    fun saveSyncBase(text: String) {}
    /** Apakah isi cadangan di cloud sudah sama dengan data sinkron lokal. */
    fun sameContent(text: String): Boolean = exportJson() == text
    fun now(): Long
}

/**
 * Mesin sinkronisasi Google Drive (sama dengan mesin web):
 * - tarik dan gabung berkas yang etag-nya berubah;
 * - dorong lokal dengan `If-Match` (412 -> tarik, gabung, tulis ulang, maks 3 kali);
 * - bila `If-Match` tidak didukung, pakai berkas per perangkat;
 * - antrean offline tetap tersimpan sampai berhasil.
 */
internal class SyncEngine(
    private val host: EngineHost,
    private val drive: DriveFile,
    private val deviceId: String,
    private val store: KeyValueStore = MemoryStore(),
    private val onState: (EngineState) -> Unit = {},
    private val syncTimeoutMs: Long = SYNC_TIMEOUT_MS,
) {
    var state: EngineState = EngineState()
        private set

    private val syncLock = Any()
    /** Aktif hanya di thread mesin selama ia menulis data, bukan berdasarkan jeda waktu. */
    private val engineWriting = ThreadLocal<Boolean>()

    /** Naik setiap ada perubahan pengguna; mencegah antrean terhapus saat unggahan berjalan. */
    @Volatile private var localRevision = 0

    private fun update(transform: (EngineState) -> EngineState) {
        state = transform(state)
        onState(state)
    }

    fun markConnected(connected: Boolean) {
        update { it.copy(connected = connected) }
    }

    /** Pulihkan antrean offline yang tersimpan sebelum aplikasi ditutup. */
    fun restorePending() {
        if (store.get(KEY_PENDING) == "1") update { it.copy(pending = true) }
    }

    /** Tandai perubahan lokal; SyncManager mengunggahnya setelah jeda 2 detik. */
    fun markLocalChange() {
        if (engineWriting.get() == true) return
        localRevision++
        store.put(KEY_PENDING, "1")
        update { it.copy(pending = true) }
    }

    private fun <T> engineWrite(block: () -> T): T {
        engineWriting.set(true)
        try {
            return block()
        } finally {
            engineWriting.set(false)
        }
    }

    /**
     * Tarik, gabung, lalu dorong. Aman dipanggil berulang. Selalu berakhir
     * dengan `busy = false` (sukses atau gagal) dan punya batas waktu.
     */
    fun syncNow() {
        synchronized(syncLock) {
            if (state.busy) return
            update { it.copy(busy = true, message = "Menyinkronkan…", lastError = "") }
        }
        val startedAt = host.now()
        val revisionAtStart = localRevision
        try {
            checkDeadline(startedAt)
            // Selalu baca dan gabungkan isi Drive dulu, lalu tulis hanya bila berbeda.
            pushWithCas(startedAt)
            val stamp = host.now()
            val changedMeanwhile = localRevision != revisionAtStart
            if (!changedMeanwhile) store.remove(KEY_PENDING)
            engineWrite { host.updateSync { it.copy(lastSyncAt = stamp, lastError = "") } }
            update {
                it.copy(
                    busy = false,
                    pending = changedMeanwhile,
                    lastSyncAt = stamp,
                    lastError = "",
                    message = "Tersinkron.",
                )
            }
        } catch (error: Exception) {
            val message = messageOf(error)
            runCatching { engineWrite { host.updateSync { it.copy(lastError = message) } } }
            update { it.copy(busy = false, lastError = message, message = message) }
        } finally {
            // Jamin tombol aktif lagi walau terjadi galat tak terduga.
            if (state.busy) update { it.copy(busy = false) }
        }
    }

    private fun checkDeadline(startedAt: Long) {
        if (host.now() - startedAt > syncTimeoutMs) {
            throw SyncException("Sinkronisasi melebihi batas waktu. Coba lagi.")
        }
    }

    /** Polling: unduh hanya berkas yang etag-nya berubah. */
    fun pollOnce(): MergeReport? {
        if (state.busy) return null
        var changed: MergeReport? = null
        try {
            changed = pullFiles()
            if (state.pending) {
                syncNow()
                return changed
            }
            val stamp = host.now()
            engineWrite { host.updateSync { it.copy(lastSyncAt = stamp, lastError = "") } }
            update {
                it.copy(
                    connected = true,
                    lastSyncAt = stamp,
                    lastError = "",
                    message = if (changed != null) "Perubahan baru digabung." else "Tersinkron.",
                )
            }
        } catch (error: Exception) {
            if (error is SyncException && (error.code == 400 || error.code == 401)) {
                update { it.copy(connected = false, lastError = error.message.orEmpty()) }
            }
        }
        return changed
    }

    private fun pullFiles(): MergeReport? {
        val files = drive.readAll()
        var changed: MergeReport? = null
        for (file in files) {
            if (store.get(etagKey(file.id)) == file.etag) continue
            val report = engineWrite { host.applySyncJson(file.text) }
            store.put(etagKey(file.id), file.etag)
            if (report.changed) changed = report
        }
        return changed
    }

    private fun pushWithCas(startedAt: Long) {
        for (attempt in 1..MAX_CAS_ATTEMPTS) {
            checkDeadline(startedAt)
            val files = drive.readAll()
            for (file in files) {
                engineWrite { host.applySyncJson(file.text) }
                store.put(etagKey(file.id), file.etag)
            }
            checkDeadline(startedAt)
            val fallback = store.get(KEY_FALLBACK) == "1"
            val targetTitle = if (fallback) drive.deviceTitle(deviceId) else Providers.FILE_NAME
            val target = files.firstOrNull { it.title == targetTitle }
            // Isi lokal yang sudah digabung sama dengan berkas di Drive: tidak perlu menulis.
            if (target != null && host.sameContent(target.text)) return
            val text = host.exportJson()
            val outcome = if (fallback) {
                drive.writeDevice(deviceId, text, target)
            } else {
                drive.writeCanonical(text, target)
            }
            when (outcome.result) {
                WriteResult.OK -> {
                    host.saveSyncBase(text)
                    if (outcome.id.isNotBlank() && outcome.etag.isNotBlank()) {
                        store.put(etagKey(outcome.id), outcome.etag)
                    } else {
                        val fresh = runCatching {
                            drive.listItems().firstOrNull { it.title == targetTitle }
                        }.getOrNull()
                        if (fresh != null && fresh.etag.isNotBlank()) {
                            store.put(etagKey(fresh.id), fresh.etag)
                        }
                    }
                    return
                }
                WriteResult.CONFLICT -> {
                    // Sisi lain menulis lebih dulu: ulangi tarik -> gabung -> tulis.
                }
                WriteResult.FALLBACK -> {
                    store.put(KEY_FALLBACK, "1")
                }
            }
        }
        throw SyncException("Berkas di Google Drive sering berubah. Coba lagi sebentar.")
    }

    private fun etagKey(id: String): String = "etag:$id"

    private fun messageOf(error: Throwable): String = when (error) {
        is SyncException -> error.message ?: "Sinkronisasi gagal."
        is java.io.IOException -> "Tidak ada sambungan. Periksa internet lalu coba lagi."
        else -> error.message ?: "Sinkronisasi gagal."
    }

    internal companion object {
        const val MAX_CAS_ATTEMPTS = 3
        const val SYNC_TIMEOUT_MS = 45_000L
        const val KEY_FALLBACK = "fallback"
        const val KEY_PENDING = "pending"
    }
}

internal class MemoryStore : KeyValueStore {
    private val map = mutableMapOf<String, String>()

    override fun get(key: String): String? = map[key]

    override fun put(key: String, value: String) {
        map[key] = value
    }

    override fun remove(key: String) {
        map.remove(key)
    }
}

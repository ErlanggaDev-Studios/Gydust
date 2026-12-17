package id.libratamentum.app.sync

import android.content.Context
import android.content.Intent
import android.net.Uri
import id.libratamentum.app.data.SyncSettings
import id.libratamentum.app.data.LibratamentumStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

enum class SyncProvider(val key: String, val label: String) {
    OFF("off", "Nonaktif"),
    WEBDAV("webdav", "WebDAV"),
    DRIVE("drive", "Google Drive"),
    DROPBOX("dropbox", "Dropbox"),
    GITHUB("github", "GitHub"),
    LAN("lan", "Jaringan lokal"),
    ;

    val usesOAuth: Boolean get() = this == DRIVE || this == DROPBOX
    val oauthProvider: OAuthProvider? get() = when (this) {
        DRIVE -> OAuthProvider.GOOGLE
        DROPBOX -> OAuthProvider.DROPBOX
        else -> null
    }

    companion object {
        fun of(key: String?): SyncProvider = entries.firstOrNull { it.key == key } ?: OFF
    }
}

enum class SyncDirection { BOTH, PULL, PUSH }

/**
 * Pengatur sinkronisasi. Semua pekerjaan jaringan berjalan di thread IO dan
 * tidak pernah menahan layar. Satu sinkronisasi pada satu waktu.
 */
object SyncManager {
    data class Status(
        val running: Boolean = false,
        val message: String = "",
        val lastSyncAt: Long = 0L,
    )

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    /** Sinkronisasi manual. Hasil akhir ada di [status] dan di [SyncSettings.lastError]. */
    fun sync(context: Context, store: LibratamentumStore, direction: SyncDirection = SyncDirection.BOTH): Job =
        scope.launch { run(store, direction) }

    /** Dipanggil saat aplikasi dibuka: tarik dan gabungkan diam-diam. */
    fun autoOnOpen(context: Context, store: LibratamentumStore) {
        val settings = store.state.value.settings.sync
        if (!settings.enabled || !settings.mergeOnOpen) return
        if (System.currentTimeMillis() - settings.lastSyncAt < 30_000) return
        scope.launch { run(store, SyncDirection.BOTH, quiet = true) }
    }

    /** Dipanggil saat aplikasi ditutup: unggah cadangan terbaru diam-diam. */
    fun autoOnClose(context: Context, store: LibratamentumStore) {
        val settings = store.state.value.settings.sync
        if (!settings.enabled || !settings.uploadOnClose) return
        // Layar mati dan pindah aplikasi sama-sama memicu onStop; jangan unggah berulang.
        if (System.currentTimeMillis() - settings.lastSyncAt < 60_000) return
        scope.launch { run(store, SyncDirection.PUSH, quiet = true) }
    }

    /** Sambungkan akun Google Drive atau Dropbox lewat peramban. */
    suspend fun connect(context: Context, store: LibratamentumStore): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val settings = store.state.value.settings.sync
                val provider = SyncProvider.of(settings.provider)
                val oauth = provider.oauthProvider
                    ?: throw SyncException("Penyedia ini tidak memakai akun OAuth.")
                if (settings.clientId.isBlank()) {
                    throw SyncException("Isi Client ID dulu, lalu tekan Sambungkan.")
                }
                val verifier = OAuth.codeVerifier()
                val state = OAuth.randomState()
                val url = OAuth.authorizeUrl(provider = oauth, clientId = settings.clientId.trim(), challenge = OAuth.codeChallenge(verifier), state = state)
                // runInterruptible menutup port loopback bila layar ditinggalkan.
                val code = runInterruptible {
                    OAuth.waitForCode(
                        authUrl = url,
                        expectedState = state,
                        openBrowser = { address -> openBrowser(context, address) },
                    )
                }
                val tokens = OAuth.exchange(
                    provider = oauth,
                    clientId = settings.clientId.trim(),
                    clientSecret = settings.clientSecret.trim(),
                    code = code,
                    verifier = verifier,
                )
                store.updateSettings {
                    it.copy(
                        sync = it.sync.copy(
                            enabled = true,
                            accessToken = tokens.accessToken,
                            refreshToken = tokens.refreshToken,
                            tokenExpiresAt = tokens.expiresAt,
                            lastError = "",
                        )
                    )
                }
            }
        }

    /** Lepas token akun tanpa menghapus pengaturan lain. */
    fun disconnect(store: LibratamentumStore) {
        store.updateSettings {
            it.copy(
                sync = it.sync.copy(
                    accessToken = "",
                    refreshToken = "",
                    tokenExpiresAt = 0L,
                    lastError = "",
                )
            )
        }
    }

    /** Uji kredensial tanpa menyentuh data: unduh berkas bila ada. */
    fun test(store: LibratamentumStore): Job = scope.launch {
        runCatching {
            val settings = store.state.value.settings.sync
            val remote = Providers.of(settings, OAuthToken(store))
            val text = remote.download()
            if (text == null) {
                "Sambungan berhasil. Belum ada cadangan di sana."
            } else {
                "Sambungan berhasil. Cadangan ditemukan (${text.length} karakter)."
            }
        }.fold(
            onSuccess = { message -> _status.value = _status.value.copy(running = false, message = message) },
            onFailure = { error ->
                val message = messageOf(error)
                store.updateSettings { it.copy(sync = it.sync.copy(lastError = message)) }
                _status.value = _status.value.copy(running = false, message = message)
            },
        )
    }

    private suspend fun run(store: LibratamentumStore, direction: SyncDirection, quiet: Boolean = false) {
        mutex.withLock {
            val settings = store.state.value.settings.sync
            val provider = SyncProvider.of(settings.provider)
            if (!settings.enabled || provider == SyncProvider.OFF) {
                if (!quiet) _status.value = Status(message = "Sinkronisasi belum aktif.")
                return
            }
            if (provider == SyncProvider.LAN) {
                if (!quiet) _status.value = Status(message = "Jaringan lokal disinkronkan dari layar Sinkronisasi.")
                return
            }
            _status.value = Status(running = true, message = "Menyinkronkan…", lastSyncAt = settings.lastSyncAt)
            try {
                store.flush()
                val remote = Providers.of(settings, OAuthToken(store))
                var pulled = 0
                if (direction != SyncDirection.PUSH) {
                    val text = remote.download()
                    if (text != null) pulled = store.applySyncJson(text).getOrThrow().let {
                        it.newBooks + it.newChapters + it.changedChapters
                    }
                }
                if (direction != SyncDirection.PULL) {
                    store.flush()
                    remote.upload(store.exportJson())
                }
                val stamp = System.currentTimeMillis()
                store.updateSettings {
                    it.copy(sync = it.sync.copy(lastSyncAt = stamp, lastError = ""))
                }
                val message = if (direction == SyncDirection.PULL) {
                    "Unduhan selesai. $pulled perubahan digabung."
                } else {
                    "Cadangan tersimpan di ${provider.label}."
                }
                _status.value = Status(running = false, message = message, lastSyncAt = stamp)
            } catch (error: Exception) {
                val message = messageOf(error)
                store.updateSettings { it.copy(sync = it.sync.copy(lastError = message)) }
                _status.value = _status.value.copy(running = false, message = message)
            }
        }
    }

    private fun messageOf(error: Throwable): String = when (error) {
        is SyncException -> error.message ?: "Sinkronisasi gagal."
        is IOException -> "Tidak ada sambungan. Periksa internet lalu coba lagi."
        else -> error.message ?: "Sinkronisasi gagal."
    }

    private fun openBrowser(context: Context, url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    /** Token OAuth dengan pembaruan otomatis dan simpan ke setelan. */
    private class OAuthToken(private val store: LibratamentumStore) : TokenSource {
        override fun accessToken(force: Boolean): String {
            val settings = store.state.value.settings.sync
            val fresh = !force &&
                settings.accessToken.isNotBlank() &&
                System.currentTimeMillis() < settings.tokenExpiresAt - 120_000
            if (fresh) return settings.accessToken
            val provider = SyncProvider.of(settings.provider).oauthProvider
                ?: throw SyncException("Penyedia tidak memakai akun OAuth.")
            val tokens = OAuth.refresh(
                provider = provider,
                clientId = settings.clientId.trim(),
                clientSecret = settings.clientSecret.trim(),
                refreshToken = settings.refreshToken,
            )
            store.updateSettings {
                it.copy(
                    sync = it.sync.copy(
                        accessToken = tokens.accessToken,
                        refreshToken = tokens.refreshToken.ifBlank { it.sync.refreshToken },
                        tokenExpiresAt = tokens.expiresAt,
                    )
                )
            }
            return tokens.accessToken
        }

        override fun invalidate() = Unit
    }
}

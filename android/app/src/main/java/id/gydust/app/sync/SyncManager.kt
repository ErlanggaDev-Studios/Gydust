package id.gydust.app.sync

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.browser.customtabs.CustomTabsIntent
import id.gydust.app.BuildConfig
import id.gydust.app.MainActivity
import id.gydust.app.data.GydustStore
import id.gydust.app.data.SyncSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID
import kotlin.random.Random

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
 *
 * Google Drive memakai [SyncEngine]: token di Android Keystore, berkas kanonik
 * dengan CAS, polling 8 detik saat aplikasi terlihat, antrean dorong 2 detik.
 */
object SyncManager {
    data class Status(
        val running: Boolean = false,
        val message: String = "",
        val lastSyncAt: Long = 0L,
        val connected: Boolean = false,
        val pending: Boolean = false,
        val lastError: String = "",
    )

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    private val engineLock = Any()

    @Volatile private var engine: SyncEngine? = null
    @Volatile private var foreground = false
    private var pollJob: Job? = null
    private var pushJob: Job? = null
    private var prefsStore: PrefsStore? = null
    private var deviceId: String = ""

    private const val POLL_MS = 8_000L
    private const val JITTER_MS = 2_000L
    private const val PUSH_DEBOUNCE_MS = 2_000L

    /** Sinkronisasi manual. Hasil akhir ada di [status] dan di [SyncSettings.lastError]. */
    fun sync(context: Context, store: GydustStore, direction: SyncDirection = SyncDirection.BOTH): Job =
        scope.launch {
            val settings = store.state.value.settings.sync
            if (SyncProvider.of(settings.provider) == SyncProvider.DRIVE) {
                if (!settings.enabled) {
                    _status.value = _status.value.copy(running = false, message = "Sinkronisasi belum aktif.")
                    return@launch
                }
                try {
                    val current = engineFor(context, store)
                    current.syncNow()
                } catch (error: Throwable) {
                    val message = messageOf(error)
                    runCatching {
                        store.updateSettings { it.copy(sync = it.sync.copy(lastError = message)) }
                    }
                    _status.value = _status.value.copy(running = false, message = message, lastError = message)
                } finally {
                    val current = engine
                    if (_status.value.running && (current == null || !current.state.busy)) {
                        _status.value = _status.value.copy(running = false)
                    }
                }
            } else {
                runLegacy(store, direction)
            }
        }

    /** Dipanggil saat aplikasi terlihat: mulai polling 8 detik dan tarik perubahan. */
    fun onForeground(context: Context, store: GydustStore) {
        foreground = true
        // Pengguna kembali ke aplikasi (misalnya menutup tab atau menekan Batal) tanpa
        // balasan loopback: hentikan login yang menunggu supaya tombol tidak macet.
        cancelGoogleLoginIfWaiting()
        val settings = store.state.value.settings.sync
        if (!settings.enabled || SyncProvider.of(settings.provider) != SyncProvider.DRIVE) {
            autoOnOpen(context, store)
            return
        }
        val current = engineFor(context, store)
        if (TokenStore(context).read() == null) {
            current.markConnected(false)
            _status.value = _status.value.copy(connected = false)
            return
        }
        current.markConnected(true)
        current.restorePending()
        startPolling(context, store)
        scope.launch { current.pollOnce() }
    }

    /** Dipanggil saat aplikasi ke latar: hentikan polling dan unggah antrean. */
    fun onBackground(context: Context, store: GydustStore) {
        foreground = false
        pollJob?.cancel()
        pollJob = null
        val settings = store.state.value.settings.sync
        if (!settings.enabled || SyncProvider.of(settings.provider) != SyncProvider.DRIVE) {
            autoOnClose(context, store)
            return
        }
        val current = engineFor(context, store)
        if (current.state.pending || prefsStore?.get(KEY_PENDING) == "1") {
            scope.launch { current.syncNow() }
        }
    }

    /** Beri tahu mesin ada perubahan lokal; unggah setelah jeda 2 detik. */
    fun notifyLocalChange(context: Context, store: GydustStore) {
        val settings = store.state.value.settings.sync
        if (!settings.enabled || SyncProvider.of(settings.provider) != SyncProvider.DRIVE) return
        val current = engineFor(context, store)
        current.markLocalChange()
        if (!current.state.pending) return
        pushJob?.cancel()
        pushJob = scope.launch {
            delay(PUSH_DEBOUNCE_MS)
            if (current.state.pending) current.syncNow()
        }
    }

    private fun startPolling(context: Context, store: GydustStore) {
        pollJob?.cancel()
        val current = engineFor(context, store)
        pollJob = scope.launch {
            while (isActive && foreground) {
                delay(POLL_MS + Random.nextLong(0L, JITTER_MS))
                if (!foreground) break
                val settings = store.state.value.settings.sync
                if (!settings.enabled || SyncProvider.of(settings.provider) != SyncProvider.DRIVE) continue
                current.pollOnce()
            }
        }
    }

    private fun engineFor(context: Context, store: GydustStore): SyncEngine {
        val appContext = context.applicationContext
        val (currentPrefs, currentDeviceId, existing) = synchronized(engineLock) {
            val prefs = prefsStore ?: PrefsStore(appContext, "libratamentum-drive").also { prefsStore = it }
            if (deviceId.isBlank()) {
                deviceId = prefs.get(KEY_DEVICE)?.takeIf { it.isNotBlank() }
                    ?: UUID.randomUUID().toString().replace("-", "").take(12).also { prefs.put(KEY_DEVICE, it) }
            }
            Triple(prefs, deviceId, engine)
        }
        if (existing != null) {
            migrateLegacyTokens(appContext, store)
            return existing
        }
        // Migrasi token di luar engineLock karena updateSettings bisa memicu onLocalChange -> engineFor.
        migrateLegacyTokens(appContext, store)
        return synchronized(engineLock) {
            engine?.let { return@synchronized it }
            val vault = TokenStore(appContext)
            val clientId = BuildConfig.GOOGLE_CLIENT_ID.trim()
            val clientSecret = BuildConfig.GOOGLE_CLIENT_SECRET.trim()
            val tokenSource = VaultTokenSource(
                vault = vault,
                refresh = { refreshToken ->
                    OAuth.refresh(
                        provider = OAuthProvider.GOOGLE,
                        clientId = clientId,
                        clientSecret = clientSecret,
                        refreshToken = refreshToken,
                    )
                },
            )
            val drive = DriveFile(NetTransport, tokenSource)
            val host = object : EngineHost {
                override fun exportJson(): String = store.exportJson()

                override fun applySyncJson(text: String): MergeReport =
                    store.applySyncJson(text).getOrThrow()

                override fun updateSync(patch: (SyncSettings) -> SyncSettings) {
                    store.updateSettings { it.copy(sync = patch(it.sync)) }
                }

                override fun saveSyncBase(text: String) {
                    store.saveSyncBase(text)
                }

                override fun sameContent(text: String): Boolean = store.sameSyncContent(text)

                override fun now(): Long = System.currentTimeMillis()
            }
            val created = SyncEngine(
                host = host,
                drive = drive,
                deviceId = currentDeviceId,
                store = currentPrefs,
                onState = { state ->
                    _status.value = Status(
                        running = state.busy,
                        message = state.message,
                        lastSyncAt = state.lastSyncAt,
                        connected = state.connected,
                        pending = state.pending,
                        lastError = state.lastError,
                    )
                },
            )
            engine = created
            created
        }
    }

    /** Token lama di `libratamentum.json` dipindah ke penyimpanan terenkripsi lalu dihapus dari JSON. */
    private fun migrateLegacyTokens(context: Context, store: GydustStore) {
        val settings = store.state.value.settings.sync
        val hasLegacy = settings.accessToken.isNotBlank() || settings.refreshToken.isNotBlank()
        if (!hasLegacy) return
        val vault = TokenStore(context)
        if (vault.read() == null && (settings.refreshToken.isNotBlank() || settings.accessToken.isNotBlank())) {
            vault.write(
                OAuthTokens(
                    accessToken = settings.accessToken,
                    refreshToken = settings.refreshToken,
                    expiresAt = settings.tokenExpiresAt,
                ),
            )
        }
        store.updateSettings {
            it.copy(sync = it.sync.copy(accessToken = "", refreshToken = "", tokenExpiresAt = 0L))
        }
    }

    /** Dipanggil saat aplikasi dibuka untuk penyedia lama: tarik dan gabungkan diam-diam. */
    private fun autoOnOpen(context: Context, store: GydustStore) {
        val settings = store.state.value.settings.sync
        if (!settings.enabled || !settings.mergeOnOpen) return
        if (System.currentTimeMillis() - settings.lastSyncAt < 30_000) return
        scope.launch { runLegacy(store, SyncDirection.BOTH, quiet = true) }
    }

    /** Dipanggil saat aplikasi ditutup untuk penyedia lama: unggah cadangan terbaru diam-diam. */
    private fun autoOnClose(context: Context, store: GydustStore) {
        val settings = store.state.value.settings.sync
        if (!settings.enabled || !settings.uploadOnClose) return
        if (System.currentTimeMillis() - settings.lastSyncAt < 60_000) return
        scope.launch { runLegacy(store, SyncDirection.PUSH, quiet = true) }
    }

    /** Sambungkan akun Google Drive (PKCE loopback, Client ID dari BuildConfig) atau Dropbox lama. */
    suspend fun connect(context: Context, store: GydustStore): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val settings = store.state.value.settings.sync
                val provider = SyncProvider.of(settings.provider)
                if (provider == SyncProvider.DRIVE) {
                    connectGoogle(context, store)
                    return@runCatching
                }
                val oauth = provider.oauthProvider
                    ?: throw SyncException("Penyedia ini tidak memakai akun OAuth.")
                if (settings.clientId.isBlank()) {
                    throw SyncException("Isi Client ID dulu, lalu tekan Sambungkan.")
                }
                val verifier = OAuth.codeVerifier()
                val state = OAuth.randomState()
                val url = OAuth.authorizeUrl(
                    provider = oauth,
                    clientId = settings.clientId.trim(),
                    challenge = OAuth.codeChallenge(verifier),
                    state = state,
                )
                val code = runInterruptible {
                    OAuth.waitForCode(
                        authUrl = url,
                        expectedState = state,
                        openBrowser = { address -> openBrowser(context, address) },
                        providerName = if (oauth == OAuthProvider.GOOGLE) "Google" else "Dropbox",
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
                        ),
                    )
                }
            }
        }

    /** Ada token Google tersimpan di Android Keystore. */
    fun hasGoogleAccount(context: Context): Boolean = TokenStore(context).read() != null

    private var googleLoginJob: Deferred<Unit>? = null
    @Volatile private var googleWaitingForBrowser = false

    private const val GOOGLE_LOGIN_TIMEOUT_MS = 300_000

    /** Batalkan login yang masih menunggu balasan peramban (tab ditutup atau Batal). */
    private fun cancelGoogleLoginIfWaiting() {
        if (!googleWaitingForBrowser) return
        val job = synchronized(this) { googleLoginJob } ?: return
        googleWaitingForBrowser = false
        if (job.isActive) job.cancel()
    }

    /** Bawa aplikasi kembali ke depan setelah peramban mengirim balasan loopback. */
    private fun returnToApp(context: Context) {
        runCatching {
            val intent = Intent(context, MainActivity::class.java)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP,
                )
            context.startActivity(intent)
        }
    }

    /** Login Google (PKCE loopback, client secret Desktop app bila diisi); token disimpan di Android Keystore. */
    suspend fun connectGoogle(context: Context, store: GydustStore) {
        val appContext = context.applicationContext
        // Login berjalan di scope aplikasi (IO), bukan scope layar: server loopback tidak
        // ikut mati saat Activity pause atau peramban dibuka. Panggilan ganda memakai job yang sama.
        val job = synchronized(this) {
            googleLoginJob?.takeIf { it.isActive }
                ?: scope.async { performGoogleLogin(appContext, store) }.also { googleLoginJob = it }
        }
        job.await()
    }

    private suspend fun performGoogleLogin(context: Context, store: GydustStore) {
        val waiting = "Menunggu izin Google..."
        try {
            val clientId = BuildConfig.GOOGLE_CLIENT_ID.trim()
            val clientSecret = BuildConfig.GOOGLE_CLIENT_SECRET.trim()
            if (clientId.isBlank()) {
                throw SyncException("Client ID Google belum diisi di konfigurasi build (GOOGLE_CLIENT_ID).")
            }
            val verifier = OAuth.codeVerifier()
            val state = OAuth.randomState()
            val url = OAuth.authorizeUrl(
                provider = OAuthProvider.GOOGLE,
                clientId = clientId,
                challenge = OAuth.codeChallenge(verifier),
                state = state,
            )
            _status.value = _status.value.copy(message = "Menyiapkan sambungan...", lastError = "")
            val existing = TokenStore(context).read()
            googleWaitingForBrowser = true
            val code = try {
                runInterruptible {
                    OAuth.waitForCode(
                        authUrl = url,
                        expectedState = state,
                        openBrowser = { address -> openBrowser(context, address) },
                        timeoutMs = GOOGLE_LOGIN_TIMEOUT_MS,
                        providerName = "Google",
                        onListening = {
                            _status.value = _status.value.copy(message = waiting, lastError = "")
                        },
                        onCallback = {
                            googleWaitingForBrowser = false
                            returnToApp(context)
                        },
                    )
                }
            } finally {
                googleWaitingForBrowser = false
            }
            val fresh = OAuth.exchange(
                provider = OAuthProvider.GOOGLE,
                clientId = clientId,
                clientSecret = clientSecret,
                code = code,
                verifier = verifier,
            )
            val tokens = OAuth.mergeTokens(fresh, existing)
            TokenStore(context).write(tokens)
            store.updateSettings {
                it.copy(
                    sync = it.sync.copy(
                        enabled = true,
                        provider = SyncProvider.DRIVE.key,
                        accessToken = "",
                        refreshToken = "",
                        tokenExpiresAt = 0L,
                        lastError = "",
                    ),
                )
            }
            val current = engineFor(context, store)
            current.markConnected(true)
            _status.value = _status.value.copy(message = "Akun Google tersambung.", lastError = "")
            if (foreground) {
                startPolling(context, store)
                scope.launch { current.pollOnce() }
            }
        } catch (error: kotlinx.coroutines.CancellationException) {
            googleWaitingForBrowser = false
            _status.value = _status.value.copy(message = "Masuk dibatalkan.", lastError = "")
            throw error
        } catch (error: Exception) {
            googleWaitingForBrowser = false
            val message = messageOf(error)
            _status.value = _status.value.copy(message = message, lastError = message)
            throw error
        }
    }

    /**
     * Putuskan akun hanya di perangkat ini: hapus token dan antrean lokal.
     * Izin di Google tidak dicabut supaya perangkat lain dengan akun yang sama
     * tetap bisa tersambung.
     */
    fun disconnect(context: Context, store: GydustStore): Job = scope.launch {
        val appContext = context.applicationContext
        val vault = TokenStore(appContext)
        val settings = store.state.value.settings.sync
        if (SyncProvider.of(settings.provider) == SyncProvider.DRIVE || vault.read() != null) {
            vault.clear()
            prefsStore?.clear()
            deviceId = ""
            pollJob?.cancel()
            pollJob = null
            pushJob?.cancel()
            pushJob = null
            engine?.markConnected(false)
            engine = null
            _status.value = Status(message = "Akun Google diputuskan.")
        }
        store.updateSettings {
            it.copy(
                sync = it.sync.copy(
                    enabled = false,
                    provider = SyncProvider.OFF.key,
                    accessToken = "",
                    refreshToken = "",
                    tokenExpiresAt = 0L,
                    lastError = "",
                ),
            )
        }
    }

    /** Uji kredensial tanpa menyentuh data: unduh berkas bila ada. */
    fun test(context: Context, store: GydustStore): Job = scope.launch {
        runCatching {
            val settings = store.state.value.settings.sync
            if (SyncProvider.of(settings.provider) == SyncProvider.DRIVE) {
                val vault = TokenStore(context)
                if (vault.read() == null) throw SyncException("Akun Google belum tersambung. Tekan Masuk dengan Google.")
                val clientId = BuildConfig.GOOGLE_CLIENT_ID.trim()
                val clientSecret = BuildConfig.GOOGLE_CLIENT_SECRET.trim()
                val tokenSource = VaultTokenSource(
                    vault = vault,
                    refresh = { refreshToken ->
                        OAuth.refresh(OAuthProvider.GOOGLE, clientId, clientSecret, refreshToken)
                    },
                )
                val files = DriveFile(NetTransport, tokenSource).readAll()
                if (files.isEmpty()) {
                    "Sambungan berhasil. Belum ada cadangan di Google Drive."
                } else {
                    "Sambungan berhasil. ${files.size} berkas cadangan ditemukan."
                }
            } else {
                val remote = Providers.of(settings, LegacyOAuthToken(store))
                val text = remote.download()
                if (text == null) {
                    "Sambungan berhasil. Belum ada cadangan di sana."
                } else {
                    "Sambungan berhasil. Cadangan ditemukan (${text.length} karakter)."
                }
            }
        }.fold(
            onSuccess = { message ->
                _status.value = _status.value.copy(message = message, lastError = "")
            },
            onFailure = { error ->
                val message = messageOf(error)
                store.updateSettings { it.copy(sync = it.sync.copy(lastError = message)) }
                _status.value = _status.value.copy(message = message, lastError = message)
            },
        )
    }

    private suspend fun runLegacy(store: GydustStore, direction: SyncDirection, quiet: Boolean = false) {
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
            _status.value = _status.value.copy(running = true, message = "Menyinkronkan…", lastError = "")
            try {
                store.flush()
                val remote = Providers.of(settings, LegacyOAuthToken(store))
                var pulled = 0
                if (direction != SyncDirection.PUSH) {
                    val text = remote.download()
                    if (text != null) {
                        pulled = store.applySyncJson(text).getOrThrow().let {
                            it.newBooks + it.newChapters + it.changedChapters
                        }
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
                _status.value = _status.value.copy(running = false, message = message, lastSyncAt = stamp)
            } catch (error: Exception) {
                val message = messageOf(error)
                store.updateSettings { it.copy(sync = it.sync.copy(lastError = message)) }
                _status.value = _status.value.copy(running = false, message = message, lastError = message)
            }
        }
    }

    private fun messageOf(error: Throwable): String = when (error) {
        is SyncException -> error.message ?: "Sinkronisasi gagal."
        is IOException -> "Tidak ada sambungan. Periksa internet lalu coba lagi."
        else -> error.message ?: "Sinkronisasi gagal."
    }

    const val LOGIN_TAB_REQUEST = 1001
    var host: java.lang.ref.WeakReference<android.app.Activity>? = null
    @Volatile private var tabOpenedAt = 0L
    /** Tab login ditutup sebelum selesai. Hasil yang langsung datang (peramban tanpa tab sebagian) diabaikan. */
    fun onLoginTabClosed() {
        if (SystemClock.elapsedRealtime() - tabOpenedAt > 2_000) cancelGoogleLoginIfWaiting()
    }
    /** Tab 85% layar: aplikasi tetap terlihat di belakangnya, sehingga tidak dibekukan. */
    private fun openBrowser(context: Context, url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = host?.get() ?: return context.startActivity(intent)
        activity.runOnUiThread {
            runCatching {
                val height = (activity.resources.displayMetrics.heightPixels * 0.85).toInt()
                val tab = CustomTabsIntent.Builder()
                    .setInitialActivityHeightPx(height, CustomTabsIntent.ACTIVITY_HEIGHT_FIXED)
                    .build()
                tab.intent.data = Uri.parse(url)
                tabOpenedAt = SystemClock.elapsedRealtime()
                activity.startActivityForResult(tab.intent, LOGIN_TAB_REQUEST)
            }.onFailure { runCatching { context.startActivity(intent) } }
        }
    }

    /** Token OAuth penyedia lama dengan pembaruan otomatis dan simpan ke setelan. */
    private class LegacyOAuthToken(private val store: GydustStore) : TokenSource {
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
                    ),
                )
            }
            return tokens.accessToken
        }

        override fun invalidate() = Unit
    }

    private const val KEY_DEVICE = "deviceId"
    private const val KEY_PENDING = "pending"
}

package id.gydust.app.ui.screens

import android.net.nsd.NsdManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.gydust.app.BuildConfig
import id.gydust.app.data.ConflictItem
import id.gydust.app.data.GydustStore
import id.gydust.app.data.SyncSettings
import id.gydust.app.sync.LanDevice
import id.gydust.app.sync.LanSync
import id.gydust.app.sync.SyncDirection
import id.gydust.app.sync.SyncManager
import id.gydust.app.sync.SyncProvider
import id.gydust.app.ui.components.DangerButton
import id.gydust.app.ui.components.EntranceFrom
import id.gydust.app.ui.components.GydustEaseOut
import id.gydust.app.ui.components.GydustEaseSoft
import id.gydust.app.ui.components.GydustEaseStandard
import id.gydust.app.ui.components.GydustTextField
import id.gydust.app.ui.components.GydustTopBar
import id.gydust.app.ui.components.PrimaryButton
import id.gydust.app.ui.components.SecondaryButton
import id.gydust.app.ui.components.entrance
import id.gydust.app.ui.components.rememberEntranceGate
import id.gydust.app.ui.components.rememberMotionEnabled
import id.gydust.app.ui.theme.LocalGydustColors
import id.gydust.app.util.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Sinkronisasi: kartu utama Google Drive satu tombol, daftar konflik lokal,
 * dan penyedia lama (WebDAV, GitHub, Dropbox, jaringan lokal) di bagian
 * "Pilihan lain (lanjutan)".
 */
@Composable
fun SyncScreen(store: GydustStore, onBack: () -> Unit) {
    val data by store.state.collectAsStateWithLifecycle()
    val settings = data.settings.sync
    val status by SyncManager.status.collectAsStateWithLifecycle()
    val lan by LanSync.state.collectAsStateWithLifecycle()
    val colors = LocalGydustColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val motion = rememberMotionEnabled()
    val entrance = rememberEntranceGate(
        animate = motion,
        key = settings.provider,
        maxIndex = 4,
        durationMillis = 260,
        staggerMillis = 12,
        delayMillis = 20,
        tailMillis = 60,
    )
    val provider = SyncProvider.of(settings.provider)
    var discovery by remember { mutableStateOf<NsdManager.DiscoveryListener?>(null) }
    var devices by remember { mutableStateOf<List<LanDevice>>(emptyList()) }
    var selected by remember { mutableStateOf<LanDevice?>(null) }
    var lanCode by remember { mutableStateOf("") }
    var legacyOpen by remember { mutableStateOf(provider != SyncProvider.OFF && provider != SyncProvider.DRIVE) }
    var googleConnected by remember { mutableStateOf(SyncManager.hasGoogleAccount(context)) }
    var googleBusy by remember { mutableStateOf(false) }
    val googleClientId = BuildConfig.GOOGLE_CLIENT_ID.trim()
    var conflicts by remember { mutableStateOf(store.conflicts()) }

    LaunchedEffect(status.connected, status.lastSyncAt, status.message, settings.provider) {
        googleConnected = SyncManager.hasGoogleAccount(context)
        conflicts = store.conflicts()
    }

    fun update(transform: (SyncSettings) -> SyncSettings) {
        store.updateSettings { it.copy(sync = transform(it.sync)) }
    }

    LaunchedEffect(settings.enabled, settings.provider) {
        SyncManager.onForeground(context.applicationContext, store)
    }

    DisposableEffect(Unit) {
        onDispose {
            discovery?.let { LanSync.stopDiscovery(context, it) }
            LanSync.stop()
        }
    }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }

    fun loginGoogle() {
        if (googleBusy) return
        googleBusy = true
        scope.launch {
            try {
                SyncManager.connectGoogle(context, store)
                googleBusy = false
                googleConnected = SyncManager.hasGoogleAccount(context)
                toast("Akun Google tersambung. Sinkronisasi aktif.")
            } catch (error: kotlinx.coroutines.CancellationException) {
                googleBusy = false
                googleConnected = SyncManager.hasGoogleAccount(context)
                if (SyncManager.status.value.message.contains("dibatalkan")) {
                    toast("Masuk dibatalkan.")
                }
                throw error
            } catch (error: Exception) {
                googleBusy = false
                googleConnected = SyncManager.hasGoogleAccount(context)
                toast(error.message ?: "Masuk gagal.")
            }
        }
    }

    Scaffold(
        containerColor = colors.bg,
        topBar = {
            GydustTopBar(
                "Sinkronisasi",
                subtitle = when {
                    !settings.enabled -> "Nonaktif"
                    googleConnected -> SyncProvider.DRIVE.label
                    else -> provider.label
                },
                onBack = onBack,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(
                    Modifier
                        .entrance(play = entrance, index = 0, from = EntranceFrom.END, distance = 12.dp, durationMillis = 280, staggerMillis = 12, maxIndex = 4, easing = GydustEaseOut)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.accentSoft)
                        .padding(18.dp)
                ) {
                    Text(
                        "Cadanganmu, tempatmu sendiri.",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.accent,
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        "Gydust menyimpan satu berkas JSON di folder aplikasi Google Drive milikmu. " +
                            "Tidak ada server Gydust dan tidak ada akun Gydust.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                }
            }

            item {
                SectionLabel(
                    "Google Drive",
                    Modifier.entrance(play = entrance, index = 1, from = EntranceFrom.END, distance = 6.dp, durationMillis = 180, staggerMillis = 12, maxIndex = 4, easing = GydustEaseStandard),
                )
            }
            item {
                Card(Modifier.entrance(play = entrance, index = 2, from = EntranceFrom.END, distance = 10.dp, durationMillis = 240, staggerMillis = 12, maxIndex = 4, easing = GydustEaseSoft)) {
                    if (googleConnected) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (status.connected) "Tersambung" else "Terputus",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.accent,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                when {
                                    status.running -> "Menyinkronkan..."
                                    status.lastSyncAt > 0 -> "Terakhir sinkron ${Text.relative(status.lastSyncAt)}"
                                    settings.lastSyncAt > 0 -> "Terakhir sinkron ${Text.relative(settings.lastSyncAt)}"
                                    else -> "Belum pernah sinkron"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.muted,
                            )
                        }
                        if (status.lastError.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                status.lastError,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.danger,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        PrimaryButton(
                            if (status.running) "Menyinkronkan..." else "Sinkronkan sekarang",
                            onClick = {
                                if (!settings.enabled || settings.provider != "drive") {
                                    update { it.copy(enabled = true, provider = "drive") }
                                    SyncManager.onForeground(context.applicationContext, store)
                                }
                                SyncManager.sync(context, store)
                            },
                            enabled = !status.running,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        SecondaryButton(
                            "Masuk ulang",
                            onClick = { loginGoogle() },
                            enabled = !googleBusy && !status.running,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (googleBusy) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                status.message.ifBlank { "Menunggu izin Google..." },
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.muted,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        TextButton(
                            onClick = {
                                if (googleBusy) return@TextButton
                                googleBusy = true
                                scope.launch {
                                    SyncManager.disconnect(context, store).join()
                                    googleBusy = false
                                    googleConnected = SyncManager.hasGoogleAccount(context)
                                    conflicts = store.conflicts()
                                    toast("Akun Google diputuskan di perangkat ini.")
                                }
                            },
                            enabled = !googleBusy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Putuskan akun", color = colors.danger)
                        }
                        Hint(
                            "Data disimpan di folder aplikasi Google Drive milikmu. Tarik otomatis tiap 8 detik " +
                                "selama aplikasi terbuka.",
                        )
                    } else {
                        PrimaryButton(
                            if (googleBusy) status.message.ifBlank { "Menunggu izin Google..." } else "Masuk dengan Google",
                            onClick = { loginGoogle() },
                            enabled = googleClientId.isNotBlank() && !googleBusy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (googleBusy) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Setujui izin di peramban. Jendela ini menunggu balasan Google. Kembali ke aplikasi untuk membatalkan.",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.muted,
                            )
                        }
                        Hint(
                            if (googleClientId.isNotBlank()) {
                                "Setelah masuk, sinkronisasi aktif otomatis. Gydust hanya meminta folder aplikasi Drive."
                            } else {
                                "Client ID Google belum diisi di konfigurasi build (GOOGLE_CLIENT_ID)."
                            },
                        )
                        if (status.lastError.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(status.lastError, style = MaterialTheme.typography.labelSmall, color = colors.danger)
                        }
                    }
                }
            }

            if (conflicts.isNotEmpty()) {
                item { SectionLabel("Konflik (${conflicts.size})", Modifier.entrance(play = entrance, index = 2, from = EntranceFrom.END, distance = 6.dp, durationMillis = 180, staggerMillis = 12, maxIndex = 4, easing = GydustEaseStandard)) }
                item {
                    Card {
                        Text(
                            "Bab yang sama diubah di dua perangkat. Versi yang kalah disimpan sebagai riwayat " +
                                "berjenis konflik; tutup catatan ini setelah kamu memeriksanya.",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                        Spacer(Modifier.height(6.dp))
                        conflicts.forEach { conflict: ConflictItem ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    conflict.title.ifBlank { conflict.chapterId },
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.ink,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = {
                                        store.dismissConflicts(conflict.id)
                                        conflicts = store.conflicts()
                                    },
                                ) {
                                    Text("Tutup", color = colors.accent)
                                }
                            }
                        }
                        if (conflicts.size > 1) {
                            Spacer(Modifier.height(4.dp))
                            SecondaryButton(
                                "Tutup semua",
                                onClick = {
                                    store.dismissConflicts()
                                    conflicts = store.conflicts()
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            item {
                Text(
                    (if (legacyOpen) "▾ " else "▸ ") + "Pilihan lain (lanjutan)",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.muted,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { legacyOpen = !legacyOpen }
                        .padding(start = 2.dp, top = 8.dp, bottom = 2.dp),
                )
            }

            if (legacyOpen) {
                item { SectionLabel("Penyedia", Modifier.entrance(play = entrance, index = 1, from = EntranceFrom.END, distance = 6.dp, durationMillis = 180, staggerMillis = 12, maxIndex = 4, easing = GydustEaseStandard)) }
                item {
                    Card(Modifier.entrance(play = entrance, index = 2, from = EntranceFrom.END, distance = 10.dp, durationMillis = 240, staggerMillis = 12, maxIndex = 4, easing = GydustEaseSoft)) {
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SyncProvider.entries.filter { it != SyncProvider.DRIVE }.forEach { option ->
                                val selectedChip = settings.provider == option.key
                                FilterChip(
                                    selected = selectedChip,
                                    onClick = {
                                        if (option.key != settings.provider) {
                                            discovery?.let {
                                                LanSync.stopDiscovery(context, it)
                                                discovery = null
                                            }
                                            if (option != SyncProvider.LAN) LanSync.stop()
                                            update {
                                                it.copy(
                                                    enabled = option != SyncProvider.OFF,
                                                    provider = option.key,
                                                    accessToken = "",
                                                    refreshToken = "",
                                                    tokenExpiresAt = 0L,
                                                    lastError = "",
                                                )
                                            }
                                        }
                                    },
                                    label = { Text(option.label, style = MaterialTheme.typography.labelLarge) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = colors.accentSoft,
                                        selectedLabelColor = colors.accent,
                                        labelColor = colors.muted,
                                    ),
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            when (provider) {
                                SyncProvider.OFF -> "Pilih penyedia untuk mulai menyinkronkan."
                                SyncProvider.WEBDAV -> "Satu berkas di server Nextcloud, Synology, atau WebDAV lain."
                                SyncProvider.DRIVE -> "Google Drive memakai kartu utama di atas."
                                SyncProvider.DROPBOX -> "Satu berkas /libratamentum.json di Dropbox milikmu."
                                SyncProvider.GITHUB -> "Commit diam-diam ke satu repo privat."
                                SyncProvider.LAN -> "Ponsel dan perangkat lain di Wi-Fi yang sama, tanpa internet."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                    }
                }

                if (provider == SyncProvider.WEBDAV) {
                    item { SectionLabel("WebDAV", Modifier.entrance(play = entrance, index = 3, from = EntranceFrom.END, distance = 6.dp, durationMillis = 180, staggerMillis = 12, maxIndex = 4, easing = GydustEaseStandard)) }
                    item {
                        Card(Modifier.entrance(play = entrance, index = 4, from = EntranceFrom.END, distance = 10.dp, durationMillis = 240, staggerMillis = 12, maxIndex = 4, easing = GydustEaseSoft)) {
                            GydustTextField(
                                value = settings.webdavUrl,
                                onValueChange = { value -> update { it.copy(webdavUrl = value.trim()) } },
                                label = "Alamat berkas",
                                placeholder = "https://cloud.example.com/remote.php/dav/files/nama/Gydust/libratamentum.json",
                            )
                            Spacer(Modifier.height(8.dp))
                            GydustTextField(
                                value = settings.webdavUser,
                                onValueChange = { value -> update { it.copy(webdavUser = value.trim()) } },
                                label = "Nama pengguna",
                            )
                            Spacer(Modifier.height(8.dp))
                            GydustTextField(
                                value = settings.webdavPassword,
                                onValueChange = { value -> update { it.copy(webdavPassword = value) } },
                                label = "Kata sandi aplikasi",
                            )
                            Hint(
                                "Pakai kata sandi aplikasi dari pengaturan server, bukan kata sandi akun. " +
                                    "Berkas dibuat sendiri bila foldernya sudah ada.",
                            )
                        }
                    }
                }

                if (provider == SyncProvider.GITHUB) {
                    item { SectionLabel("GitHub", Modifier.entrance(play = entrance, index = 3, from = EntranceFrom.END, distance = 6.dp, durationMillis = 180, staggerMillis = 12, maxIndex = 4, easing = GydustEaseStandard)) }
                    item {
                        Card(Modifier.entrance(play = entrance, index = 4, from = EntranceFrom.END, distance = 10.dp, durationMillis = 240, staggerMillis = 12, maxIndex = 4, easing = GydustEaseSoft)) {
                            GydustTextField(
                                value = settings.githubRepo,
                                onValueChange = { value -> update { it.copy(githubRepo = value.trim()) } },
                                label = "Repo (pemilik/nama)",
                                placeholder = "namamu/libratamentum-cadangan",
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                GydustTextField(
                                    value = settings.githubPath,
                                    onValueChange = { value -> update { it.copy(githubPath = value.trim()) } },
                                    label = "Berkas",
                                    modifier = Modifier.weight(1f),
                                )
                                GydustTextField(
                                    value = settings.githubBranch,
                                    onValueChange = { value -> update { it.copy(githubBranch = value.trim()) } },
                                    label = "Cabang",
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            GydustTextField(
                                value = settings.githubToken,
                                onValueChange = { value -> update { it.copy(githubToken = value.trim()) } },
                                label = "Token akses",
                            )
                            Hint(
                                "Buat token halus dengan izin Contents: Read and write untuk satu repo " +
                                    "privat. Token hanya tersimpan di perangkat ini.",
                            )
                        }
                    }
                }

                if (provider == SyncProvider.DROPBOX) {
                    item { SectionLabel("Dropbox", Modifier.entrance(play = entrance, index = 3, from = EntranceFrom.END, distance = 6.dp, durationMillis = 180, staggerMillis = 12, maxIndex = 4, easing = GydustEaseStandard)) }
                    item {
                        Card(Modifier.entrance(play = entrance, index = 4, from = EntranceFrom.END, distance = 10.dp, durationMillis = 240, staggerMillis = 12, maxIndex = 4, easing = GydustEaseSoft)) {
                            GydustTextField(
                                value = settings.clientId,
                                onValueChange = { value -> update { it.copy(clientId = value.trim()) } },
                                label = "App key",
                            )
                            Spacer(Modifier.height(8.dp))
                            GydustTextField(
                                value = settings.clientSecret,
                                onValueChange = { value -> update { it.copy(clientSecret = value.trim()) } },
                                label = "App secret (opsional)",
                            )
                            Hint(
                                "Buat app di Dropbox App Console dengan izin files.content.read dan " +
                                    "files.content.write, lalu tambahkan http://localhost:53682/ di " +
                                    "Redirect URIs.",
                            )
                            Spacer(Modifier.height(10.dp))
                            if (settings.refreshToken.isBlank()) {
                                PrimaryButton(
                                    "Sambungkan akun",
                                    onClick = {
                                        scope.launch {
                                            val result = SyncManager.connect(context, store)
                                            result.onSuccess { toast("Akun tersambung.") }
                                                .onFailure { toast(it.message ?: "Sambungan gagal.") }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = settings.clientId.isNotBlank() && !status.running,
                                )
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "Akun tersambung",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.accent,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(
                                        onClick = {
                                            scope.launch {
                                                SyncManager.disconnect(context, store).join()
                                                toast("Akun dilepas.")
                                            }
                                        },
                                    ) {
                                        Text("Lepas", color = colors.danger)
                                    }
                                }
                            }
                        }
                    }
                }

                if (provider == SyncProvider.LAN) {
                    item { SectionLabel("Jaringan lokal", Modifier.entrance(play = entrance, index = 3, from = EntranceFrom.END, distance = 6.dp, durationMillis = 180, staggerMillis = 12, maxIndex = 4, easing = GydustEaseStandard)) }
                    item {
                        Card(Modifier.entrance(play = entrance, index = 4, from = EntranceFrom.END, distance = 10.dp, durationMillis = 240, staggerMillis = 12, maxIndex = 4, easing = GydustEaseSoft)) {
                            Text(
                                "Tuan rumah",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.ink,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Perangkat ini menunggu perangkat lain di Wi-Fi yang sama. " +
                                    "Keduanya harus membuka layar ini.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.muted,
                            )
                            Spacer(Modifier.height(10.dp))
                            if (lan.running) {
                                Text(
                                    lan.code.chunked(3).joinToString(" "),
                                    style = MaterialTheme.typography.headlineLarge.copy(fontFamily = FontFamily.Monospace),
                                    color = colors.accent,
                                )
                                Text(
                                    "Port ${lan.port}. Masukkan kode ini di perangkat satunya.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.muted,
                                )
                                Spacer(Modifier.height(8.dp))
                                SecondaryButton(
                                    "Hentikan",
                                    onClick = { LanSync.stop() },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else {
                                PrimaryButton(
                                    "Mulai jadi tuan rumah",
                                    onClick = {
                                        LanSync.start(context, store)
                                            .onFailure { toast(it.message ?: "Tidak bisa memulai.") }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            if (lan.message.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    lan.message,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.muted,
                                )
                            }

                            Spacer(Modifier.height(16.dp))
                            Text(
                                "Perangkat lain",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.ink,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Cari perangkat Gydust di Wi-Fi ini, masukkan kode dari perangkat itu, " +
                                    "lalu pilih arah sinkronisasi.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.muted,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SecondaryButton(
                                    if (discovery == null) "Cari perangkat" else "Berhenti mencari",
                                    onClick = {
                                        val listener = discovery
                                        if (listener != null) {
                                            LanSync.stopDiscovery(context, listener)
                                            discovery = null
                                        } else {
                                            devices = emptyList()
                                            selected = null
                                            discovery = LanSync.discover(
                                                context = context,
                                                onFound = { device ->
                                                    if (devices.none { it.host == device.host && it.port == device.port }) {
                                                        devices = devices + device
                                                    }
                                                },
                                                onDone = { message ->
                                                    discovery = null
                                                    if (message != null) toast(message)
                                                },
                                            )
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (devices.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                devices.forEach { device ->
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { selected = device }
                                            .background(
                                                if (selected == device) colors.accentSoft else colors.bg
                                            )
                                            .padding(horizontal = 10.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            device.name,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = colors.ink,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(
                                            if (selected == device) "Dipilih" else device.host,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected == device) colors.accent else colors.muted,
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            GydustTextField(
                                value = lanCode,
                                onValueChange = { value -> lanCode = value.filter { it.isDigit() }.take(6) },
                                label = "Kode pasangan",
                                placeholder = "6 angka",
                                clearable = true,
                            )
                            Spacer(Modifier.height(8.dp))
                            val target = selected
                            val ready = target != null && lanCode.length == 6
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PrimaryButton(
                                    "Ambil & gabung",
                                    onClick = {
                                        target?.let { device ->
                                            scope.launch {
                                                val result = withContext(Dispatchers.IO) {
                                                    LanSync.pull(store, device, lanCode)
                                                }
                                                result.onSuccess { toast("Digabung. ${it.text}") }
                                                    .onFailure { toast(it.message ?: "Gagal mengambil data.") }
                                            }
                                        }
                                    },
                                    enabled = ready,
                                    modifier = Modifier.weight(1f),
                                )
                                SecondaryButton(
                                    "Kirim",
                                    onClick = {
                                        target?.let { device ->
                                            scope.launch {
                                                val result = withContext(Dispatchers.IO) {
                                                    LanSync.push(store, device, lanCode)
                                                }
                                                result.onSuccess { toast("Terkirim. ${it.text}") }
                                                    .onFailure { toast(it.message ?: "Gagal mengirim data.") }
                                            }
                                        }
                                    },
                                    enabled = ready,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Hint(
                                "Data bergerak langsung antar perangkat. Kode pasangan dikirim tanpa " +
                                    "enkripsi, jadi pakai hanya di Wi-Fi rumah yang dipercaya.",
                            )
                        }
                    }
                }

                if (provider != SyncProvider.OFF && provider != SyncProvider.LAN && provider != SyncProvider.DRIVE) {
                    item { SectionLabel("Jadwal", Modifier.entrance(play = entrance, index = 5, from = EntranceFrom.END, distance = 6.dp, durationMillis = 180, staggerMillis = 12, maxIndex = 4, easing = GydustEaseStandard)) }
                    item {
                        Card(Modifier.entrance(play = entrance, index = 6, from = EntranceFrom.END, distance = 10.dp, durationMillis = 240, staggerMillis = 12, maxIndex = 4, easing = GydustEaseSoft)) {
                            SwitchRow(
                                title = "Unggah saat aplikasi ditutup",
                                detail = "Cadangan JSON dikirim diam-diam ke ${provider.label}.",
                                checked = settings.uploadOnClose,
                                onChange = { value -> update { it.copy(uploadOnClose = value) } },
                            )
                            Spacer(Modifier.height(8.dp))
                            SwitchRow(
                                title = "Tarik dan gabung saat dibuka",
                                detail = "Perubahan dari perangkat lain diambil tanpa menimpa tulisan lokal.",
                                checked = settings.mergeOnOpen,
                                onChange = { value -> update { it.copy(mergeOnOpen = value) } },
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    if (settings.lastSyncAt > 0) {
                                        "Sinkron terakhir: ${Text.relative(settings.lastSyncAt)}"
                                    } else {
                                        "Belum pernah sinkron"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.muted,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    "Gratis, tanpa server Gydust",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.accent,
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PrimaryButton(
                                    "Sinkronkan",
                                    onClick = { SyncManager.sync(context, store) },
                                    enabled = !status.running,
                                    modifier = Modifier.weight(1f),
                                )
                                SecondaryButton(
                                    "Uji",
                                    onClick = { SyncManager.test(context, store) },
                                    enabled = !status.running,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SecondaryButton(
                                    "Unggah",
                                    onClick = { SyncManager.sync(context, store, SyncDirection.PUSH) },
                                    enabled = !status.running,
                                    modifier = Modifier.weight(1f),
                                )
                                SecondaryButton(
                                    "Unduh & gabung",
                                    onClick = { SyncManager.sync(context, store, SyncDirection.PULL) },
                                    enabled = !status.running,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    if (status.message.isNotBlank() || settings.lastError.isNotBlank()) {
                        item {
                            val error = status.message.ifBlank { settings.lastError }
                            Column(
                                Modifier
                                    .entrance(play = entrance, index = 7, from = EntranceFrom.END, distance = 8.dp, durationMillis = 220, staggerMillis = 12, maxIndex = 4, easing = GydustEaseStandard)
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.surface)
                                    .padding(14.dp)
                            ) {
                                Text(
                                    if (status.running) "Menyinkronkan…" else error,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (status.running) colors.muted else colors.danger,
                                )
                            }
                        }
                    }

                    item {
                        DangerButton(
                            "Matikan sinkronisasi",
                            modifier = Modifier
                                .entrance(play = entrance, index = 8, from = EntranceFrom.END, distance = 8.dp, durationMillis = 220, staggerMillis = 12, maxIndex = 4, easing = GydustEaseStandard)
                                .fillMaxWidth(),
                            onClick = {
                                update { it.copy(enabled = false, provider = "off") }
                                toast("Sinkronisasi dimatikan. Data lokal tetap ada.")
                            },
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Token Google Drive disimpan terenkripsi di Android Keystore. " +
                                "Kata sandi penyedia lama disimpan di berkas aplikasi. Jangan pakai perangkat bersama.",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Card(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalGydustColors.current
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .padding(16.dp),
        content = content,
    )
}

@Composable
private fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
        color = LocalGydustColors.current.muted,
        modifier = modifier.padding(start = 2.dp, top = 6.dp),
    )
}

@Composable
private fun Hint(text: String) {
    val colors = LocalGydustColors.current
    Spacer(Modifier.height(6.dp))
    Text(text, style = MaterialTheme.typography.labelSmall, color = colors.muted)
}

@Composable
private fun SwitchRow(
    title: String,
    detail: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val colors = LocalGydustColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
            Text(detail, style = MaterialTheme.typography.labelSmall, color = colors.muted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.accent,
                uncheckedThumbColor = colors.muted,
                uncheckedTrackColor = colors.border,
            ),
        )
    }
}

package id.gydust.app.sync

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import id.gydust.app.data.GydustStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicInteger

data class LanDevice(val name: String, val host: String, val port: Int) {
    val label: String get() = "$name · $host:$port"
}

/**
 * Sinkronisasi antar perangkat di Wi-Fi yang sama, tanpa internet.
 *
 * Satu perangkat menjadi tuan rumah: membuka port TCP dan mengumumkan diri
 * lewat mDNS (`_libratamentum._tcp`). Perangkat lain menemukannya, mengirim kode
 * pasangan 6 angka, lalu menerima atau mengirim cadangan JSON. Data digabung
 * dengan aturan [Merge], jadi tulisan di kedua perangkat tetap ada.
 *
 * Kode pasangan dikirim tanpa enkripsi, sama seperti nama Wi-Fi. Ini hanya
 * untuk jaringan rumah yang dipercaya.
 */
object LanSync {
    const val SERVICE_TYPE = "_libratamentum._tcp"
    private const val FIRST_PORT = 8765
    private const val PORT_TRIES = 6
    private const val MAX_FAILED_CODES = 8

    data class ServerState(
        val running: Boolean = false,
        val code: String = "",
        val port: Int = 0,
        val message: String = "",
    )

    private val _state = MutableStateFlow(ServerState())
    val state: StateFlow<ServerState> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Melindungi sesi server dan semua kolomnya dari start/stop/handle yang bersamaan. */
    private val lock = Any()
    private var server: ServerSocket? = null
    private var discoveryManager: NsdManager? = null
    private var registration: NsdManager.RegistrationListener? = null
    private var acceptJob: Job? = null
    private var store: GydustStore? = null
    private var pairingCode = ""
    private val failedCodes = AtomicInteger(0)

    /** Mulai menjadi tuan rumah. Hasilnya kode pasangan di [state]. */
    fun start(context: Context, store: GydustStore): Result<Unit> = runCatching {
        synchronized(lock) {
            if (server != null) return@runCatching
            val socket = openServer()
            server = socket
            val manager = context.getSystemService(NsdManager::class.java)
                ?: throw SyncException("Perangkat ini tidak mendukung pencarian layanan Wi-Fi.")
            this.store = store
            pairingCode = code()
            failedCodes.set(0)
            register(manager, socket.localPort)
            acceptJob = scope.launch { acceptLoop(socket) }
            _state.value = ServerState(
                running = true,
                code = pairingCode,
                port = socket.localPort,
                message = "Menunggu perangkat lain di Wi-Fi yang sama.",
            )
        }
    }.onFailure { error ->
        synchronized(lock) {
            closeServerLocked()
            _state.value = ServerState(message = error.message ?: "Tidak bisa membuka jaringan.")
        }
    }

    fun stop() {
        synchronized(lock) {
            closeServerLocked()
            _state.value = ServerState()
        }
    }

    private fun closeServerLocked() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { server?.close() }
        server = null
        store = null
        pairingCode = ""
        failedCodes.set(0)
        val manager = discoveryManager
        val listener = registration
        if (manager != null && listener != null) {
            runCatching { manager.unregisterService(listener) }
        }
        discoveryManager = null
        registration = null
    }

    private fun openServer(): ServerSocket {
        var last: IOException? = null
        for (port in FIRST_PORT until FIRST_PORT + PORT_TRIES) {
            try {
                val socket = ServerSocket()
                socket.reuseAddress = true
                socket.bind(InetSocketAddress(port), 4)
                return socket
            } catch (error: IOException) {
                last = error
            }
        }
        throw SyncException(
            "Tidak ada port kosong untuk sinkronisasi. Tutup aplikasi lain lalu coba lagi." +
                (last?.message?.let { " ($it)" } ?: ""),
        )
    }

    private fun register(manager: NsdManager, port: Int) {
        val info = NsdServiceInfo().apply {
            serviceName = "Gydust ${Build.MODEL ?: "Android"}"
            serviceType = SERVICE_TYPE
            setPort(port)
            setAttribute("device", Build.MODEL ?: "Android")
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                _state.update { current ->
                    if (current.running) {
                        current.copy(message = "Siap. Perangkat lain bisa menemukan Gydust di Wi-Fi ini.")
                    } else {
                        current
                    }
                }
            }

            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                _state.update { current ->
                    if (current.running) {
                        current.copy(message = "Pengumuman Wi-Fi gagal ($errorCode). Coba mulai ulang.")
                    } else {
                        current
                    }
                }
            }

            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit

            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        discoveryManager = manager
        registration = listener
    }

    private suspend fun acceptLoop(socket: ServerSocket) {
        while (currentCoroutineContext().isActive) {
            val client = try {
                socket.accept()
            } catch (_: IOException) {
                break
            }
            scope.launch { handle(client) }
        }
    }

    private fun handle(client: Socket) {
        client.use { connection ->
            connection.soTimeout = 15_000
            val request = runCatching {
                Json.parseToJsonElement(String(Frames.read(connection.getInputStream()), Charsets.UTF_8))
                    as? JsonObject
            }.getOrNull()
            if (request == null) {
                respond(connection, ok = false, error = "Permintaan tidak bisa dibaca.")
                return
            }
            val code = (request["code"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            if (!sameCode(code)) {
                if (failedCodes.incrementAndGet() >= MAX_FAILED_CODES) {
                    respond(connection, ok = false, error = "Kode salah terlalu sering. Server dihentikan.")
                    stop()
                    return
                }
                respond(connection, ok = false, error = "Kode pasangan salah.")
                return
            }
            val local = synchronized(lock) { store }
            if (local == null) {
                respond(connection, ok = false, error = "Server sedang berhenti.")
                return
            }
            val action = (request["action"] as? JsonPrimitive)?.contentOrNull ?: "pull"
            if (action == "push") {
                val data = request["data"]
                if (data == null) {
                    respond(connection, ok = false, error = "Data tidak ikut terkirim.")
                    return
                }
                val report = local.applySyncJson(data.toString())
                val error = report.exceptionOrNull()?.message
                if (error != null) {
                    respond(connection, ok = false, error = error)
                    return
                }
                respond(
                    connection,
                    ok = true,
                    data = local.exportJson(),
                    message = report.getOrNull()?.text,
                )
            } else {
                respond(connection, ok = true, data = local.exportJson())
            }
        }
    }

    private fun respond(
        connection: Socket,
        ok: Boolean,
        error: String? = null,
        data: String? = null,
        message: String? = null,
    ) {
        runCatching {
            val payload = buildJsonObject {
                put("ok", ok)
                if (message != null) put("message", message)
                if (error != null) put("error", error)
                if (data != null) put("data", Json.parseToJsonElement(data))
            }
            Frames.write(connection.getOutputStream(), payload.toString().toByteArray(Charsets.UTF_8))
        }
    }

    private fun sameCode(value: String): Boolean {
        val expected = synchronized(lock) { pairingCode }
        if (expected.isEmpty()) return false
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            value.trim().toByteArray(Charsets.UTF_8),
        )
    }

    private fun code(): String {
        val random = SecureRandom()
        return (100_000 + random.nextInt(900_000)).toString()
    }

    /** Cari perangkat Gydust lain di jaringan ini. [onDone] dipanggil saat pencarian berhenti. */
    fun discover(
        context: Context,
        onFound: (LanDevice) -> Unit,
        onDone: (String?) -> Unit,
    ): NsdManager.DiscoveryListener? {
        val manager = context.getSystemService(NsdManager::class.java)
        if (manager == null) {
            onDone("Perangkat ini tidak mendukung pencarian layanan Wi-Fi.")
            return null
        }
        val pending = ArrayDeque<NsdServiceInfo>()
        val lock = Any()
        var resolving = false
        fun resolveNext() {
            val next = synchronized(lock) {
                if (resolving) return
                if (pending.isEmpty()) return
                resolving = true
                pending.removeFirst()
            }
            manager.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    synchronized(lock) { resolving = false }
                    resolveNext()
                }

                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    synchronized(lock) { resolving = false }
                    hostOf(serviceInfo)?.let { host ->
                        onFound(
                            LanDevice(
                                name = serviceInfo.serviceName ?: "Perangkat Gydust",
                                host = host,
                                port = serviceInfo.port,
                            )
                        )
                    }
                    resolveNext()
                }
            })
        }
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit

            override fun onServiceFound(info: NsdServiceInfo) {
                if (info.serviceType.orEmpty().trimEnd('.') != SERVICE_TYPE.trimEnd('.')) return
                synchronized(lock) { pending.addLast(info) }
                resolveNext()
            }

            override fun onServiceLost(info: NsdServiceInfo) = Unit

            override fun onDiscoveryStopped(serviceType: String) {
                onDone(null)
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                onDone("Pencarian gagal dimulai ($errorCode).")
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                onDone("Pencarian gagal dihentikan ($errorCode).")
            }
        }
        runCatching {
            manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            onDone("Pencarian gagal dimulai. Periksa Wi-Fi.")
            return null
        }
        return listener
    }

    fun stopDiscovery(context: Context, listener: NsdManager.DiscoveryListener) {
        runCatching {
            context.getSystemService(NsdManager::class.java)?.stopServiceDiscovery(listener)
        }
    }

    private fun hostOf(info: NsdServiceInfo): String? {
        if (Build.VERSION.SDK_INT >= 34) {
            return info.hostAddresses.firstOrNull()?.hostAddress
        }
        @Suppress("DEPRECATION")
        return info.host?.hostAddress
    }

    /** Ambil cadangan dari [device], gabungkan, lalu simpan. */
    fun pull(store: GydustStore, device: LanDevice, code: String): Result<MergeReport> = runCatching {
        val data = exchange(device, code, "pull", null)
        store.applySyncJson(data).getOrThrow()
    }

    /** Kirim pustaka ini ke [device], lalu gabungkan balasan yang sudah digabung di sana. */
    fun push(store: GydustStore, device: LanDevice, code: String): Result<MergeReport> = runCatching {
        store.flush()
        val merged = exchange(device, code, "push", store.exportJson())
        store.applySyncJson(merged).getOrThrow()
    }

    private fun exchange(device: LanDevice, code: String, action: String, data: String?): String {
        val request = buildJsonObject {
            put("code", code.trim())
            put("action", action)
            if (data != null) put("data", Json.parseToJsonElement(data))
        }
        Socket().use { socket ->
            socket.connect(InetSocketAddress(device.host, device.port), 8_000)
            socket.soTimeout = 30_000
            Frames.write(socket.getOutputStream(), request.toString().toByteArray(Charsets.UTF_8))
            val response = Json.parseToJsonElement(
                String(Frames.read(socket.getInputStream()), Charsets.UTF_8)
            ) as? JsonObject ?: throw SyncException("Balasan perangkat tidak bisa dibaca.")
            val ok = (response["ok"] as? JsonPrimitive)?.booleanOrNull == true
            if (!ok) {
                throw SyncException(
                    (response["error"] as? JsonPrimitive)?.contentOrNull ?: "Perangkat menolak."
                )
            }
            val payload = response["data"] ?: throw SyncException("Perangkat tidak mengirim data.")
            return payload.toString()
        }
    }
}

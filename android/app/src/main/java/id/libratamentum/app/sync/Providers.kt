package id.libratamentum.app.sync

import id.libratamentum.app.data.SyncSettings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** Satu tujuan cadangan: berkas JSON tunggal di cloud atau repo. */
internal interface RemoteFile {
    /** Isi berkas, atau `null` bila belum ada. */
    fun download(): String?

    /** Tulis [text] sebagai isi penuh berkas. */
    fun upload(text: String)
}

internal object Providers {
    const val FILE_NAME = "libratamentum.json"
    const val GITHUB_MESSAGE = "Libratamentum: sinkronkan pustaka"

    fun of(settings: SyncSettings, tokens: TokenSource): RemoteFile = when (settings.provider) {
        "webdav" -> WebDavFile(settings.webdavUrl, settings.webdavUser, settings.webdavPassword)
        "github" -> GitHubFile(
            repo = settings.githubRepo,
            path = settings.githubPath,
            branch = settings.githubBranch,
            token = settings.githubToken,
        )
        "drive" -> LegacyDriveFile(tokens)
        "dropbox" -> DropboxFile(tokens)
        else -> throw SyncException("Pilih penyedia sinkronisasi dulu.")
    }

    /** URL induk untuk MKCOL WebDAV, misalnya `.../Libratamentum/` dari `.../Libratamentum/libratamentum.json`. */
    internal fun parentUrl(url: String): String {
        val clean = url.substringBefore('?').trimEnd('/')
        val slash = clean.lastIndexOf('/')
        return if (slash <= "https://".length) clean + "/" else clean.substring(0, slash + 1)
    }

    /** `owner/repo` yang sah, atau pesan galat. */
    internal fun repoPath(value: String): String {
        val repo = value.trim().trim('/')
        val parts = repo.split('/')
        if (parts.size != 2 || parts.any { it.isBlank() }) {
            throw SyncException("Isi repo dengan bentuk pemilik/nama, misalnya namamu/libratamentum-cadangan.")
        }
        return repo
    }

    internal fun filePath(value: String): String =
        value.trim().trim('/').ifBlank { FILE_NAME }

    internal fun bearer(token: String): Map<String, String> = mapOf("Authorization" to "Bearer $token")
}

/** Sumber token akses yang bisa memperbarui token sendiri. */
internal interface TokenSource {
    fun accessToken(force: Boolean = false): String
    fun invalidate()
}

/** WebDAV: satu berkas JSON di server milik pengguna (Nextcloud, Synology, dan lain-lain). */
internal class WebDavFile(
    url: String,
    private val user: String,
    private val password: String,
) : RemoteFile {
    private val target = url.trim()
    private val auth = "Basic " + Net.base64("$user:$password")

    init {
        if (target.isEmpty() || !(target.startsWith("https://") || target.startsWith("http://"))) {
            throw SyncException("Alamat WebDAV harus diawali https:// atau http://.")
        }
    }

    private fun headers(): Map<String, String> = mapOf("Authorization" to auth)

    override fun download(): String? {
        val response = Net.call("GET", target, headers())
        if (response.code == 404) return null
        if (response.code == 401 || response.code == 403) {
            throw SyncException("WebDAV menolak kata sandi. Periksa nama pengguna dan sandi aplikasi.", response.code)
        }
        if (!response.ok) Net.fail(response, "Unduh dari WebDAV")
        return response.text
    }

    override fun upload(text: String) {
        val body = text.toByteArray(Charsets.UTF_8)
        val type = mapOf("Content-Type" to "application/json; charset=utf-8")
        val response = Net.call("PUT", target, headers() + type, body)
        if (response.code == 404 || response.code == 409) {
            // HttpURLConnection tidak bisa mengirim MKCOL, jadi folder dibuat pengguna.
            throw SyncException(
                "Folder ${Providers.parentUrl(target)} belum ada di server. Buat foldernya dulu, lalu coba lagi.",
                response.code,
            )
        }
        if (!response.ok) Net.fail(response, "Unggah ke WebDAV")
    }
}

/** GitHub: satu berkas JSON di repo privat milik pengguna, lewat Contents API. */
internal class GitHubFile(
    repo: String,
    path: String,
    branch: String,
    private val token: String,
) : RemoteFile {
    private val repoPath = Providers.repoPath(repo)
    private val filePath = Providers.filePath(path)
    private val branchName = branch.trim().ifBlank { "main" }
    private val api = "https://api.github.com/repos/$repoPath/contents/$filePath"

    init {
        if (token.isBlank()) throw SyncException("Isi token GitHub dulu.")
    }

    private fun headers(): Map<String, String> = mapOf(
        "Authorization" to "Bearer $token",
        "Accept" to "application/vnd.github+json",
        "X-GitHub-Api-Version" to "2022-11-28",
    )

    override fun download(): String? {
        val response = Net.call("GET", "$api?ref=${Net.encode(branchName)}", headers())
        if (response.code == 404) return null
        if (response.code == 401) throw SyncException("Token GitHub ditolak. Buat token baru.", 401)
        if (!response.ok) Net.fail(response, "Unduh dari GitHub")
        val element = runCatching { Json.parseToJsonElement(response.text) }.getOrNull()
        if (element is JsonArray) {
            throw SyncException("Path di repo menunjuk folder, bukan berkas. Isi dengan libratamentum.json.")
        }
        val root = element as? JsonObject ?: throw SyncException("Balasan GitHub tidak bisa dibaca.")
        val encoding = root.string("encoding").orEmpty()
        val content = root.string("content").orEmpty()
        if (encoding != "base64" || content.isBlank()) {
            throw SyncException("Berkas di GitHub terlalu besar untuk Contents API. Pakai berkas lain.")
        }
        return String(Net.unbase64(content), Charsets.UTF_8)
    }

    override fun upload(text: String) {
        val current = Net.call("GET", "$api?ref=${Net.encode(branchName)}", headers())
        val sha = when {
            current.code == 404 -> null
            current.ok -> {
                val element = runCatching { Json.parseToJsonElement(current.text) }.getOrNull()
                (element as? JsonObject)?.string("sha")
            }
            current.code == 401 -> throw SyncException("Token GitHub ditolak. Buat token baru.", 401)
            else -> Net.fail(current, "Periksa berkas GitHub")
        }
        val payload = buildJsonObject {
            put("message", Providers.GITHUB_MESSAGE)
            put("content", Net.base64(text))
            put("branch", branchName)
            if (sha != null) put("sha", sha)
        }
        val response = Net.call(
            method = "PUT",
            url = api,
            headers = headers() + mapOf("Content-Type" to "application/json"),
            body = payload.toString().toByteArray(Charsets.UTF_8),
        )
        if (!response.ok) Net.fail(response, "Unggah ke GitHub")
    }
}

/**
 * Google Drive di folder aplikasi tersembunyi (`appDataFolder`), jadi berkas
 * tidak terlihat di Drive biasa dan tidak memakai kuota folder pengguna.
 *
 * Drive API hanya menerima PATCH untuk memperbarui berkas, sedangkan
 * HttpURLConnection tidak mendukung PATCH. Karena itu berkas baru ditulis lalu
 * salinan lama dihapus. Bila penghapusan gagal, unduhan memilih berkas terbaru
 * dan unggahan berikutnya membersihkan salinan itu.
 */
internal class LegacyDriveFile(private val tokens: TokenSource) : RemoteFile {
    private val api = "https://www.googleapis.com/drive/v3/files"
    private val upload = "https://www.googleapis.com/upload/drive/v3/files"

    override fun download(): String? {
        val id = newestId() ?: return null
        var response = Net.call("GET", "$api/$id?alt=media", Providers.bearer(tokens.accessToken()))
        if (response.code == 401) {
            tokens.invalidate()
            response = Net.call("GET", "$api/$id?alt=media", Providers.bearer(tokens.accessToken(true)))
        }
        if (response.code == 404) return null
        if (!response.ok) Net.fail(response, "Unduh dari Google Drive")
        return response.text
    }

    override fun upload(text: String) {
        val old = ids()
        val boundary = "libratamentum" + System.currentTimeMillis()
        val metadata = """{"name":"${Providers.FILE_NAME}","parents":["appDataFolder"]}"""
        val prefix = "--$boundary\r\n" +
            "Content-Type: application/json; charset=UTF-8\r\n\r\n" +
            metadata + "\r\n" +
            "--$boundary\r\n" +
            "Content-Type: application/json; charset=UTF-8\r\n\r\n"
        val suffix = "\r\n--$boundary--\r\n"
        val body = prefix.toByteArray(Charsets.UTF_8) +
            text.toByteArray(Charsets.UTF_8) +
            suffix.toByteArray(Charsets.UTF_8)
        var response = Net.call(
            method = "POST",
            url = "$upload?uploadType=multipart&fields=id",
            headers = Providers.bearer(tokens.accessToken()) +
                mapOf("Content-Type" to "multipart/related; boundary=$boundary"),
            body = body,
        )
        if (response.code == 401) {
            tokens.invalidate()
            response = Net.call(
                method = "POST",
                url = "$upload?uploadType=multipart&fields=id",
                headers = Providers.bearer(tokens.accessToken(true)) +
                    mapOf("Content-Type" to "multipart/related; boundary=$boundary"),
                body = body,
            )
        }
        if (!response.ok) Net.fail(response, "Unggah ke Google Drive")
        // Salinan lama dihapus setelah berkas baru tersimpan. Gagal menghapus
        // tidak membatalkan unggahan yang sudah berhasil.
        old.forEach { id ->
            runCatching { Net.call("DELETE", "$api/$id", Providers.bearer(tokens.accessToken())) }
        }
    }

    private fun ids(): List<String> {
        val query = Net.encode("name='${Providers.FILE_NAME}' and trashed=false")
        var response = Net.call(
            "GET",
            "$api?spaces=appDataFolder&q=$query&fields=files(id,modifiedTime)&orderBy=${Net.encode("modifiedTime desc")}&pageSize=20",
            Providers.bearer(tokens.accessToken()),
        )
        if (response.code == 401) {
            tokens.invalidate()
            response = Net.call(
                "GET",
                "$api?spaces=appDataFolder&q=$query&fields=files(id,modifiedTime)&orderBy=${Net.encode("modifiedTime desc")}&pageSize=20",
                Providers.bearer(tokens.accessToken(true)),
            )
        }
        if (!response.ok) Net.fail(response, "Cari berkas di Google Drive")
        val root = runCatching { Json.parseToJsonElement(response.text) as? JsonObject }.getOrNull()
            ?: throw SyncException("Balasan Google Drive tidak bisa dibaca.")
        val files = root["files"] as? JsonArray ?: return emptyList()
        return files.mapNotNull { (it as? JsonObject)?.string("id") }
    }

    private fun newestId(): String? = ids().firstOrNull()
}

/** Dropbox: satu berkas `/libratamentum.json` di akun pengguna. */
internal class DropboxFile(private val tokens: TokenSource) : RemoteFile {
    private val content = "https://content.dropboxapi.com/2/files/download"
    private val uploadUrl = "https://content.dropboxapi.com/2/files/upload"
    private val path = "/${Providers.FILE_NAME}"

    override fun download(): String? {
        val arg = """{"path":"$path"}"""
        var response = Net.call(
            "POST",
            content,
            Providers.bearer(tokens.accessToken()) + mapOf("Dropbox-API-Arg" to arg),
        )
        if (response.code == 401) {
            tokens.invalidate()
            response = Net.call(
                "POST",
                content,
                Providers.bearer(tokens.accessToken(true)) + mapOf("Dropbox-API-Arg" to arg),
            )
        }
        if (response.code == 409) return null
        if (!response.ok) Net.fail(response, "Unduh dari Dropbox")
        return response.text
    }

    override fun upload(text: String) {
        val arg = """{"path":"$path","mode":"overwrite","autorename":false,"mute":true}"""
        val headers = mapOf(
            "Dropbox-API-Arg" to arg,
            "Content-Type" to "application/octet-stream",
        )
        var response = Net.call(
            "POST",
            uploadUrl,
            Providers.bearer(tokens.accessToken()) + headers,
            text.toByteArray(Charsets.UTF_8),
        )
        if (response.code == 401) {
            tokens.invalidate()
            response = Net.call(
                "POST",
                uploadUrl,
                Providers.bearer(tokens.accessToken(true)) + headers,
                text.toByteArray(Charsets.UTF_8),
            )
        }
        if (!response.ok) Net.fail(response, "Unggah ke Dropbox")
    }
}

private fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull

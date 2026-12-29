package id.gydust.app.data

import kotlinx.serialization.Serializable

val DEFAULT_PHRASES = listOf("“", "”", "—", "…", "Tiba-tiba,", "Sementara itu,")

@Serializable
data class Volume(
    val id: String,
    val title: String,
)

@Serializable
data class Book(
    val id: String,
    val title: String,
    /** Nama penulis di sampul dan berkas ekspor. Kosong berarti ikut nama pena di profil. */
    val author: String = "",
    val tags: List<String> = emptyList(),
    val cover: Int = 0,
    /** Nama berkas gambar sampul di folder `covers`, kosong berarti sampul warna. */
    val coverImage: String = "",
    /** Sumber gambar sampul (mis. dari Web) agar tidak hilang saat sinkronisasi. */
    val coverSource: String? = null,
    val volumes: List<Volume> = emptyList(),
    val createdAt: Long,
    val updatedAt: Long,
    /** Waktu buku dipindahkan ke Sampah; null berarti buku aktif. */
    val deletedAt: Long? = null,
)

/** Gaya yang melekat pada rentang karakter. Tidak ada penanda di dalam teks. */
@Serializable
enum class RichStyle { BOLD, ITALIC, CODE, HEADING, BULLET, QUOTE }

/**
 * Satu rentang gaya pada [Chapter.body].
 *
 * [start] dan [end] adalah indeks karakter pada teks murni, [end] tidak ikut.
 * Gaya baris (HEADING, BULLET, QUOTE) menutupi satu baris tanpa karakter baris baru.
 */
@Serializable
data class StyleSpan(
    val start: Int,
    val end: Int,
    val style: RichStyle,
)

@Serializable
data class Chapter(
    val id: String,
    val bookId: String,
    val volumeId: String? = null,
    val title: String,
    val body: String = "",
    /** Tidak dipakai lagi; disimpan agar cadangan lama tetap terbaca. */
    val markdown: Boolean = true,
    /** Rentang gaya untuk [body]. Teks tetap murni tanpa penanda Markdown. */
    val spans: List<StyleSpan> = emptyList(),
    val order: Int = 0,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

@Serializable
data class Snapshot(
    val id: String,
    val chapterId: String,
    val body: String,
    val kind: String = "auto",
    val createdAt: Long,
    val title: String = "",
    val spans: List<StyleSpan> = emptyList(),
)

/** Penanda hapus permanen untuk buku atau bab, disimpan 90 hari di cloud. */
@Serializable
data class Tombstone(
    val id: String,
    /** "book", "chapter", atau "volume". */
    val kind: String,
    val deletedAt: Long,
)

@Serializable
data class DayStat(
    val date: String,
    val words: Int,
)

@Serializable
data class Settings(
    val theme: String = "kertas",
    val fontSize: Float = 19f,
    val lineHeight: Float = 1.75f,
    val font: String = "serif",
    val dailyGoal: Int = 500,
    val widthDp: Int = 720,
    val paragraphSpacing: Float = 0.6f,
    val rulings: Boolean = false,
    val phrases: List<String> = DEFAULT_PHRASES,
    val lastDocId: String? = null,
    /** "ask" berarti tanya huruf setiap kali ekspor. */
    val exportFont: String = "ask",
    val seenExportFontTip: Boolean = false,
    /** Cadangan harian otomatis ke folder pilihan pengguna (SAF). */
    val autoBackup: Boolean = false,
    /** URI folder SAF, kosong berarti belum dipilih. */
    val backupFolder: String = "",
    /** URI berkas cadangan di folder itu, supaya penulisan berikutnya menimpa berkas yang sama. */
    val backupDocUri: String = "",
    val lastBackupAt: Long = 0L,
    /** URI folder SAF untuk semua berkas ekspor. Kosong berarti tanya setiap ekspor. */
    val exportFolder: String = "",
    /** Kunci font terpasang untuk editor. Kosong berarti ikut [font]. */
    val editorFontKey: String = "",
    /** Profil penulis dipakai sebagai nama penulis bawaan di setiap buku. */
    val profile: AuthorProfile = AuthorProfile(),
    /** Setelan sinkronisasi. Semua kredensial disimpan di berkas JSON lokal ini. */
    val sync: SyncSettings = SyncSettings(),
)

/**
 * Setelan sinkronisasi cadangan JSON ke cloud milik pengguna.
 *
 * Token OAuth disimpan sebagai teks biasa di `filesDir/libratamentum.json`, sama seperti
 * isi naskah. Tidak ada akun Gydust dan tidak ada server perantara.
 */
@Serializable
data class SyncSettings(
    val enabled: Boolean = false,
    /** Kunci penyedia: off, webdav, drive, dropbox, github, lan. */
    val provider: String = "off",
    /** Unggah diam-diam saat aplikasi ditutup. */
    val uploadOnClose: Boolean = true,
    /** Tarik dan gabung saat aplikasi dibuka. */
    val mergeOnOpen: Boolean = true,
    val webdavUrl: String = "",
    val webdavUser: String = "",
    val webdavPassword: String = "",
    val githubRepo: String = "",
    val githubPath: String = "libratamentum.json",
    val githubBranch: String = "main",
    val githubToken: String = "",
    /** Client ID aplikasi OAuth milik pengguna (Google Cloud atau Dropbox App Console). */
    val clientId: String = "",
    /** Hanya untuk Google tipe "Desktop app". Dropbox dengan PKCE boleh kosong. */
    val clientSecret: String = "",
    val accessToken: String = "",
    val refreshToken: String = "",
    val tokenExpiresAt: Long = 0L,
    val lastSyncAt: Long = 0L,
    /** Pesan galat terakhir. Kosong berarti sinkronisasi terakhir berhasil. */
    val lastError: String = "",
    /** Waktu perubahan setelan portabel terakhir, untuk merge cloud. */
    val portableUpdatedAt: Long = 0L,
)

@Serializable
data class AuthorProfile(
    /** Nama yang dicetak di sampul dan berkas ekspor. */
    val penName: String = "",
    /** Nama asli. Hanya untuk catatan pemilik profil. */
    val fullName: String = "",
    val bio: String = "",
)

@Serializable
data class AppData(
    val schema: Int = CURRENT_SCHEMA,
    val books: List<Book> = emptyList(),
    val chapters: List<Chapter> = emptyList(),
    val snapshots: List<Snapshot> = emptyList(),
    val daily: List<DayStat> = emptyList(),
    val tombstones: List<Tombstone> = emptyList(),
    val settings: Settings = Settings(),
)

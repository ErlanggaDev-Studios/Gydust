package id.libratamentum.app.export

/**
 * Sampul yang dicetak di depan berkas ekspor buku.
 *
 * [image] adalah gambar sampul pilihan pengguna (JPEG). Bila kosong, sampul
 * dibuat dari warna gradien dan judul supaya tiap buku tetap punya sampul.
 */
data class ExportCover(
    val title: String,
    val author: String,
    /** Warna atas dan bawah gradien, format ARGB. */
    val colorTop: Int,
    val colorBottom: Int,
    /** Warna huruf di sampul. */
    val ink: Int,
    val image: ByteArray? = null,
) {
    // ByteArray dibandingkan per isi, bukan per referensi.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ExportCover) return false
        return title == other.title &&
            author == other.author &&
            colorTop == other.colorTop &&
            colorBottom == other.colorBottom &&
            ink == other.ink &&
            (image?.contentEquals(other.image ?: ByteArray(0)) ?: (other.image == null))
    }

    override fun hashCode(): Int {
        var result = title.hashCode()
        result = 31 * result + author.hashCode()
        result = 31 * result + colorTop
        result = 31 * result + colorBottom
        result = 31 * result + ink
        result = 31 * result + (image?.contentHashCode() ?: 0)
        return result
    }
}

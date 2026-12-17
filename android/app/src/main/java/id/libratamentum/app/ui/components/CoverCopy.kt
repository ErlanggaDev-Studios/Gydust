package id.libratamentum.app.ui.components

/**
 * Teks menu sampul. Buku yang sudah punya gambar sampul memakai "Ganti",
 * buku yang belum punya memakai "Pasang".
 */
fun coverMenuLabel(hasCover: Boolean): String =
    if (hasCover) "Ganti gambar sampul…" else "Pasang gambar sampul…"

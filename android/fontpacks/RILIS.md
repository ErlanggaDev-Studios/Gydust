# Panduan rilis paket font (`fontpack-v1`)

Aplikasi mengunduh katalog dan paket dari **rilis GitHub** dengan tag `fontpack-v1`:

```
https://github.com/ErlanggaDev-Studios/Libratamentum/releases/download/fontpack-v1/packs.json
https://github.com/ErlanggaDev-Studios/Libratamentum/releases/download/fontpack-v1/klasik.libratamentumfont
https://github.com/ErlanggaDev-Studios/Libratamentum/releases/download/fontpack-v1/puisi.libratamentumfont
https://github.com/ErlanggaDev-Studios/Libratamentum/releases/download/fontpack-v1/catatan.libratamentumfont
https://github.com/ErlanggaDev-Studios/Libratamentum/releases/download/fontpack-v1/nonfiksi.libratamentumfont
https://github.com/ErlanggaDev-Studios/Libratamentum/releases/download/fontpack-v1/judul.libratamentumfont
```

**Status: rilis sudah terbit (11 Desember 2026).** Keenam alamat di atas membalas
`200`, dan SHA-256 berkas yang terunduh cocok dengan `packs.json`. Langkah di bawah
hanya perlu diulang bila isi paket berubah (pakai tag baru).

Kalau rilis ini hilang, layar **Setelan → Paket font** menampilkan "Gagal memuat".

## Berkas yang harus diunggah

Ambil dari folder [`packs/`](packs/) di repo ini. Enam berkas, total sekitar 2,1 MB.

| Berkas | Ukuran (byte) | SHA-256 |
| --- | --- | --- |
| `packs.json` | 2289 | lihat isi berkas |
| `klasik.libratamentumfont` | 586199 | `c6f918b1eefcca05b6fd55f59eb816ac2a858edea5d6c2ae62c352af54f605f4` |
| `puisi.libratamentumfont` | 950366 | `7400b5f0bb5b3591161fd772864056f7eb59f70b36421b6e4542ba5a10c1ce68` |
| `catatan.libratamentumfont` | 93243 | `2b9a524ac3daaa4e6d1ca19eb90c29290febdb33c4e89568b250cdd6e14f8230` |
| `nonfiksi.libratamentumfont` | 285056 | `60aa1f0463172f6bf36f1efb20b03bdd57b575d4ee8c4f0be83744d02447ac48` |
| `judul.libratamentumfont` | 197232 | `3ca3ff562bcb8c37908b18e590a77e26679e53196dc645950c6ddec10c18c85f` |

Angka di dalam `packs.json` **harus** sama dengan berkas yang diunggah. Kalau berbeda,
aplikasi menolak paket dengan pesan "Berkas paket rusak".

Periksa hash sebelum mengunggah:

```bash
cd android/fontpacks/packs
sha256sum *.libratamentumfont
```

## Langkah membuat rilis

1. Buka https://github.com/ErlanggaDev-Studios/Libratamentum/releases/new
2. Isi **Choose a tag** dengan `fontpack-v1`, lalu klik **Create new tag: fontpack-v1
   on publish**.
3. Isi **Release title**: `Paket font 1`.
4. Isi deskripsi, misalnya:
   ```
   Paket font Libratamentum: Klasik Buku, Puisi & Surat, Tulisan Cepat, Naskah Klasik, Aksen Judul.
   Semua font berlisensi SIL Open Font License 1.1.
   Jangan hapus rilis ini. Aplikasi membaca katalog dari sini.
   ```
5. Di bagian **Attach binaries**, unggah keenam berkas dari `android/fontpacks/packs/`:
   `packs.json` dan lima `.libratamentumfont`.
6. Klik **Publish release**.
7. **Cek**: rilis harus bertanda **Latest** atau setidaknya ada, dan keenam berkas
   muncul di daftar Assets. Jangan menandai rilis ini sebagai *pre-release*; itu tidak
   masalah, tetapi lebih rapi bila bukan.

## Cara memeriksa setelah rilis jadi

Jalankan di terminal. Setiap perintah harus membalas `200`.

```bash
BASE=https://github.com/ErlanggaDev-Studios/Libratamentum/releases/download/fontpack-v1
for f in packs.json klasik.libratamentumfont puisi.libratamentumfont catatan.libratamentumfont nonfiksi.libratamentumfont judul.libratamentumfont; do
  printf '%s ' "$f"
  curl -sIL -o /dev/null -w '%{http_code} %{size_download}\n' "$BASE/$f"
done
```

Lalu cocokkan ukuran yang terunduh dengan tabel di atas. Kalau `packs.json` terbaca
sebagai halaman HTML, berarti nama berkas salah atau rilis belum dipublikasikan.

## Kalau nanti isi paket berubah

Jangan menimpa berkas di tag `fontpack-v1`. Rilis lama tetap dipakai pengguna yang
belum memperbarui aplikasi.

1. Ubah `make_packs.py`, lalu bangun ulang:
   ```bash
   python3 android/fontpacks/make_packs.py <folder-sumber-font>
   ```
2. Ubah `PACK_TAG` di `make_packs.py` menjadi `fontpack-v2`, bangun ulang lagi.
3. Ubah `CATALOG_URL` di
   `android/app/src/main/java/id/libratamentum/app/export/FontPacks.kt` ke tag baru.
4. Naikkan versi aplikasi.
5. Commit dan push ke `main`, lalu buat rilis `fontpack-v2` dengan berkas baru.
6. Biarkan rilis `fontpack-v1` tetap ada.

## Larangan

Lihat [`RULE.md`](../../RULE.md). Rilis `fontpack-v1` tidak boleh dihapus, dan berkasnya
tidak boleh diganti dengan nama yang sama.

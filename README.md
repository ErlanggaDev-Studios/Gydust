# Libratamentum

Aplikasi menulis **Android native** dengan Kotlin dan Jetpack Compose. Buku, bagian, bab,
editor tanpa gangguan dengan simpan otomatis, riwayat versi, pencarian lintas buku,
statistik, Markdown, tema, ekspor lokal, dan sinkronisasi opsional — semuanya terbuka.
Tanpa akun, iklan, analitik, atau versi Pro. Jaringan hanya dipakai untuk paket font dan
sinkronisasi yang kamu nyalakan sendiri.

Dibangun ulang secara **clean-room** dari fitur publik aplikasi menulis. Nama, palet, ikon,
sampul, dan seluruh teks dibuat untuk Libratamentum. Tidak ada kode, aset, logo, font, atau teks
milik aplikasi lain yang dipakai.

## Unduh APK dari GitHub Actions

Setiap push ke `main` yang menyentuh proyek Android membangun **APK release bertanda tangan**,
menjalankan unit test dan lint, lalu mengunggahnya sebagai artefak Actions (disimpan 30 hari):

1. Buka [Actions → Android build](https://github.com/ErlanggaDev-Studios/Pure-writer/actions/workflows/android.yml).
2. Pilih run terbaru yang hijau.
3. Di bagian **Artifacts**, unduh `libratamentum-android-release` (zip berisi APK release +
   `SHA256SUMS.txt`) atau `libratamentum-source` (arsip sumber).

APK release ditandatangani dengan keystore Anda sendiri. Keystore **tidak pernah** masuk git;
workflow membacanya dari empat repository secret: `LIBRATAMENTUM_KEYSTORE_BASE64` (keystore yang
sudah di-base64), `LIBRATAMENTUM_STORE_PASSWORD`, `LIBRATAMENTUM_KEY_ALIAS`, dan `LIBRATAMENTUM_KEY_PASSWORD`.
Selama secret belum diisi, workflow tetap hijau tetapi hanya menghasilkan APK unsigned yang
tidak diunggah, dan menampilkan peringatan di ringkasan run.

Tidak ada APK biner di git. Debug build tidak diunggah lagi karena hanya berguna untuk
diagnostik dan tidak sebagus build release saat dipasang di perangkat.

## Paket font (Writer's Font Pack)

Setelan → Huruf ekspor → **Paket font** menampilkan lima paket font yang bisa diunduh
langsung dari aplikasi: Klasik Buku, Puisi & Surat, Tulisan Cepat, Naskah Klasik, dan
Aksen Judul. Semua font berlisensi SIL Open Font License.

- Internet hanya dipakai saat tombol **Unduh** ditekan. Tanpa internet, aplikasi menampilkan
  petunjuk untuk membuka pengaturan jaringan. Android tidak mengizinkan aplikasi menyalakan
  WiFi sendiri.
- Berkas paket diperiksa dengan SHA-256 sebelum dipasang. Berkas rusak ditolak utuh.
- Setelah terpasang, font muncul di editor (Setelan → Jenis huruf editor) dan di ekspor.
- Aplikasi mengunduh dari rilis GitHub tag **`fontpack-v1`**. Berkas sumbernya ada di
  [`android/fontpacks/packs/`](android/fontpacks/packs/) untuk diunggah ke rilis itu.
  Panduannya ada di [`android/fontpacks/RILIS.md`](android/fontpacks/RILIS.md).
  Jangan hapus rilis atau foldernya. Lihat [`RULE.md`](RULE.md).

Versi web memakai paket yang sama. Karena rilis GitHub tidak mengirim header CORS,
salinan berkasnya ada di `public/fontpacks/` dan ikut ke `dist/fontpacks/`. Deploy seluruh
isi `dist/` (bukan hanya `index.html`), lalu pilih font di Setelan → Paket font.

Membangun ulang paket:

```bash
python3 android/fontpacks/make_packs.py <folder-sumber-font>
```

## Build native

Prasyarat: JDK 17, Android SDK Platform 35, Build-Tools 35.0.0.

```bash
cd android
./gradlew :app:assembleDebug     # APK di app/build/outputs/apk/debug/
./gradlew :app:lintDebug
```

Atau buka `android/` di Android Studio. Detail arsitektur, CI, dan batas versi ada di
[`android/README.md`](android/README.md).

## Fitur native

- Pustaka dengan sampul generatif, tag, dan kartu lanjutkan.
- Buku → bagian → bab; buat, ubah, duplikat, pindah bagian, seret untuk mengubah urutan,
  sampah + pulihkan.
- Editor: simpan otomatis, hitungan kata/karakter, estimasi baca, empat tema, tiga font,
  ukuran dan jarak baris, mode fokus.
- Markdown per naskah dengan pratinjau aman, bilah format, dan frasa cepat.
- Riwayat otomatis/manual, diff baris, pemulihan dengan versi pengaman.
- Cari & ganti lintas buku: filter buku, beda huruf, regex, konfirmasi ganti massal.
- Statistik: target harian, runtutan, total kata, peta panas 12 minggu.
- Bagikan teks, simpan Markdown, cadangkan/pulihkan JSON penuh.
- Sinkronisasi cadangan JSON ke Google Drive (folder aplikasi tersembunyi), Dropbox,
  WebDAV, repo GitHub privat, atau perangkat lain di Wi-Fi yang sama. Unggah diam-diam
  saat aplikasi ditutup dan gabung otomatis saat dibuka. Tidak ada server Libratamentum.
- Penyimpanan lokal atomik di `filesDir/libratamentum.json`; tanpa database, tanpa server.

## Sinkronisasi

Setelan → **Sinkronisasi** menawarkan empat tujuan. Semua bersifat pilihan dan mati secara
bawaan; Libratamentum tidak punya server sendiri.

| Tujuan | Yang perlu disiapkan |
| --- | --- |
| WebDAV | Alamat berkas di server (Nextcloud, Synology, dan lain-lain), nama pengguna, kata sandi aplikasi. |
| Google Drive | OAuth client tipe **Desktop app** dari Google Cloud Console, Google Drive API aktif, redirect `http://127.0.0.1:53682/`. Berkas masuk ke folder aplikasi tersembunyi. |
| Dropbox | App di Dropbox App Console dengan izin `files.content.read` dan `files.content.write`, redirect `http://localhost:53682/`, lalu App key. |
| GitHub | Token halus dengan izin **Contents: Read and write** pada satu repo privat, pemilik/nama repo, dan cabang. |
| Jaringan lokal | Dua perangkat di Wi-Fi yang sama. Satu menjadi tuan rumah dan menampilkan kode 6 angka; perangkat lain mencari, memasukkan kode, lalu memilih **Ambil & gabung** atau **Kirim**. |

Satu berkas JSON diunggah utuh. Saat mengunduh, Libratamentum menggabungkan data: buku, bab, dan
riwayat digabung menurut `id`, dan data dengan `updatedAt` lebih baru menang. Statistik
harian memakai angka terbesar, dan setelan perangkat tidak diubah. Tombol **Uji** hanya
membaca berkas tanpa menulis apa pun.

## Batas yang diketahui

- APK sudah **dibangun dan lolos lint**, tetapi belum dijalankan di emulator/perangkat pada
  lingkungan ini. Lakukan smoke test perangkat sebelum menganggapnya siap rilis.
- Paket font baru diuji lewat unit test dan uji jaringan terpisah. Tampilan unduhan belum
  dilihat di perangkat.
- Sinkronisasi sudah dibangun tetapi belum dijalankan di dua perangkat atau ke akun cloud
  sungguhan pada lingkungan ini. Uji sambungan dari layar Sinkronisasi sebelum dipakai.
- Satu berkas JSON ditulis utuh setiap sinkronisasi. Gambar sampul tidak ikut karena
  tersimpan sebagai berkas terpisah, bukan di dalam JSON.
- Tidak ada kunci aplikasi palsu; JSON lokal dan token sinkronisasi tidak dienkripsi.
- Belum ada tombol undo/redo khusus; teks memakai undo platform dan riwayat versi.
- Markdown adalah subset aman, bukan CommonMark penuh.

## Prototipe web

Rebuild web sebelumnya tetap disimpan sebagai prototipe di `src/` dan dapat dijalankan
dengan `npm run dev`. Prototipe itu bukan lagi artefak utama. Dokumen recon, desain, QA,
brand, dan paritas web ada di [`replica/`](replica/); catatan build native ada di
[`replica/native.md`](replica/native.md).

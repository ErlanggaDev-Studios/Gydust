# Libratamentum — Android native

Aplikasi menulis **Kotlin + Jetpack Compose** yang berjalan sepenuhnya di perangkat:
tidak ada WebView, akun, iklan, atau analytics. Izin jaringan hanya dipakai untuk paket font
dan sinkronisasi opsional yang dinyalakan pengguna. Semua fitur yang ada terbuka tanpa
paywall.

## Build

Prasyarat: JDK 17, Android SDK Platform 35, Build-Tools 35.0.0.

```bash
cd android
./gradlew :app:assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

Atau buka folder `android/` di Android Studio. `gradle.properties` membatasi memori Gradle
(1,5 GB) supaya bisa dibangun di mesin kecil.

Perintah di atas membuat **debug build**, ditandatangani dengan debug key. Untuk APK release
bertanda tangan, siapkan `android/keystore.properties` (`storeFile`, `storePassword`,
`keyAlias`, `keyPassword`) lalu jalankan `./gradlew :app:assembleRelease`. Tanpa berkas itu,
release build hanya menghasilkan APK **unsigned**.

## CI / unduh APK

Workflow [`.github/workflows/android.yml`](../.github/workflows/android.yml) berjalan pada
push ke `main` (atau manual lewat **Run workflow**): build dan lint APK **release**,
verifikasi tanda tangan, lalu unggah `libratamentum-android-release` (APK + checksum) dan
`libratamentum-source` (arsip sumber). Keystore diambil dari secret `LIBRATAMENTUM_KEYSTORE_BASE64`,
`LIBRATAMENTUM_STORE_PASSWORD`, `LIBRATAMENTUM_KEY_ALIAS`, dan `LIBRATAMENTUM_KEY_PASSWORD`. Tanpa secret itu build
tetap jalan, tetapi APK tidak diunggah. Unduh dari tab
**Actions → Android build → run terbaru → Artifacts**. Artefak disimpan 30 hari; binary
build tidak disimpan di git.

### Jika build release gagal di tahap tanda tangan

Galat Gradle `Failed to read key ... Given final block not properly padded` berarti kata
sandi kunci tidak cocok dengan keystore. Keystore PKCS12 hanya menyimpan satu kata sandi,
jadi `LIBRATAMENTUM_KEY_PASSWORD` harus sama dengan `LIBRATAMENTUM_STORE_PASSWORD`. Workflow memeriksa
keystore lebih dulu dengan cara yang sama seperti Gradle: bila `LIBRATAMENTUM_KEY_PASSWORD` tidak
membuka kunci, kata sandi store dipakai dan job mencetak peringatan. Bila pesan menyebut
kata sandi store salah atau alias tidak ada, keystore dan secret berasal dari pasangan
berbeda: buat ulang keempat secret sekaligus dari satu keystore dengan
`scripts/setup-signing.sh`.

## Fitur

- Pustaka buku dengan sampul gradien generatif, tag, dan kartu "Lanjutkan".
- Buku → bagian → bab; buat, ubah, duplikat, pindahkan, dan hapus ke sampah.
- Editor fokus: simpan otomatis (debounce 550 ms), judul, jumlah kata/karakter, estimasi
  waktu baca, empat tema, tiga tumpukan font, ukuran dan jarak baris.
- Markdown per naskah: pratinjau aman (heading, tebal/miring, kode, kutipan, daftar, garis),
  bilah format, dan sisipan frasa cepat.
- Riwayat: snapshot otomatis saat buka, tiap dua menit, manual, dan sebelum pemulihan;
  diff baris; pulihkan dengan versi pengaman.
- Cari lintas buku: filter buku, beda huruf besar/kecil, regex, dan ganti semua dengan
  konfirmasi + snapshot.
- Statistik: target harian, runtutan, total kata, peta panas 12 minggu, naskah terakhir.
- Ekspor: PDF, DOCX, EPUB, HTML, PNG, Markdown, dan TXT per bab, per buku, dan seluruh
  pustaka; bagikan teks; cadangkan/pulihkan JSON penuh.
- Huruf ekspor: lima huruf buku bawaan (Literata, EB Garamond, Lora, Merriweather, Crimson
  Pro) dan impor font TTF/OTF. Pilihan hanya dipakai di PDF, EPUB, dan gambar; naskah tidak
  berubah, dan karakter yang hilang diberitahukan sebelum menyimpan.
- Setelan tampilan: lebar naskah, jarak paragraf pratinjau, garis bantu baris, dan editor
  frasa cepat.
- Struktur: seret pegangan di baris bab atau header bagian untuk mengubah urutan; bab bisa
  diseret ke bagian lain. Naik/turunkan lewat menu tetap ada, begitu juga ganti nama bagian,
  pindah bab ke buku lain, dan kosongkan sampah sekaligus.
- Cari: batas kecocokan per naskah, tolak pola nol-lebar, dan sorot kecocokan pertama.
- Statistik: grafik 7 hari dan kartu hari aktif.
- Penyimpanan lokal JSON atomik di `filesDir/libratamentum.json`; simpan segera saat aplikasi
  dijeda, dan cadangan harian ke folder pilihan (SAF) beserta waktu cadangan terakhir.
- Sinkronisasi (Setelan → Sinkronisasi): Google Drive folder aplikasi, Dropbox, WebDAV,
  repo GitHub privat, atau perangkat lain lewat Wi-Fi dengan kode pasangan 6 angka.
  Data digabung per `id` dan `updatedAt`, jadi tidak ada tulisan yang hilang.
  Unggah otomatis saat aplikasi ditutup, tarik dan gabung saat dibuka.

## Struktur

```
app/src/main/java/id/libratamentum/app/
  MainActivity.kt          activity + Compose root
  data/                    model, seed, LibratamentumStore (JSON + StateFlow)
  ui/LibratamentumApp.kt           Navigation Compose routes
  ui/screens/              Pustaka, Buku, Editor, Riwayat, Cari, Statistik, Setelan, Sampah
  ui/components/           top bar, kontrol, sampul, Markdown
  ui/theme/                empat palet + tipografi
  util/                    kata/tanggal, diff baris
```

Tidak ada dependensi database: satu berkas JSON cukup untuk pustaka pribadi dan membuat
cadangan mudah diperiksa. Untuk pustaka yang sangat besar, migrasi ke Room/IndexedDB
setara (SQLite) adalah langkah berikutnya.

## Batas versi 1.0

- Belum dijalankan di emulator/perangkat pada lingkungan build ini; yang diverifikasi baru
  kompilasi, lint, penandatanganan debug, dan metadata APK. Lakukan smoke test di perangkat
  sebelum menganggapnya siap rilis.
- Sinkronisasi sudah dikompilasi dan diuji logikanya lewat unit test, tetapi belum dijalankan
  di dua perangkat atau ke akun cloud sungguhan pada lingkungan ini.
- Belum ada tombol undo/redo khusus; teks memakai undo bawaan platform. Riwayat versi tetap
  tersedia.
- Markdown adalah subset aman, bukan CommonMark penuh. Tidak ada upload gambar.
- JSON tidak dienkripsi dan tidak ada kunci aplikasi. Itu tidak akan memberi keamanan nyata
  pada perangkat yang tidak aman, jadi fitur semu itu tidak ditawarkan.
- Saat dua salinan aplikasi menulis bersamaan (misalnya dua profil), berkas terakhir menang;
  tidak ada merge.

Rencana berikutnya: Room/SQLite + migrasi, undo/redo, PDF cetak, EPUB/DOCX, dan pengujian
instrumentasi di perangkat.

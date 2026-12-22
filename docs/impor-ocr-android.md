# Catatan pilihan OCR Android untuk impor gambar

Tanggal: 22 Desember 2026. Tahap 4 rilis 1.6.0.

## Keputusan

Android memakai **ML Kit Text Recognition v2 model Latin yang dibundel**
(`com.google.mlkit:text-recognition:16.0.1`, model ada di dalam APK, gratis,
berjalan offline tanpa layanan Play Services saat dipakai). Web memakai
Tesseract.js dengan data bahasa `ind` dan `eng` dari `tessdata_fast` yang
dibundel di `public/ocr/`.

## Metode uji

Putra meminta ML Kit bundled dan Tesseract4Android diuji dengan gambar contoh
berteks Indonesia dan Inggris yang sama, lalu pilih yang lebih akurat. VM
pengembangan ini tidak punya perangkat Android, emulator, JDK, atau Android SDK,
jadi kedua mesin **tidak bisa dijalankan di sini** untuk membandingkan hasil
pengenalan pada gambar yang sama. Sesuai persetujuan Putra, keputusan memakai
bukti benchmark publik yang sah, dan keterbatasannya dicatat di bawah.

## Bukti yang dipakai

1. **Studi akademik SIBGRAPI 2025 (Anais Estendidos)**: "Avaliação de OCR
   Embarcado para Dispositivos Móveis: Desempenho, Privacidade e Usabilidade".
   848 contoh kata nyata dari lingkungan kota dibandingkan untuk Vision OCR,
   MLKit Mobile, dan Tesseract Mobile dengan/tanpa praproses. Hasil: Vision OCR
   terbaik, **MLKit kedua, Tesseract ketiga** (walau Tesseract memakai praproses
   yang dioptimalkan). Sumber: https://sol.sbc.org.br/index.php/sibgrapi_estendido/article/view/38292
2. **Perbandingan pada perangkat yang sama (Android OCR Lab, Dynamsoft)**:
   ML Kit Text Recognition v2 16.0.1 (Latin bundled) melawan Tesseract 5.5.1
   lewat Tesseract4Android 4.9.0 (`tessdata_fast` Inggris). Pada struk uji
   1400 × 1420 px, ML Kit membaca semua teks dengan tepat (termasuk nomor kartu
   dan kolom harga) dan lebih cepat (median 147 ms vs 235 ms), sedangkan
   Tesseract salah membaca nomor kartu dan menggabungkan kolom harga. Catatan:
   ini blog vendor (Dynamsoft menjual OCR), satu gambar, bahasa Inggris.
   Sumber: https://github.com/yushulx/android-tesseract-ocr dan
   https://www.dynamsoft.com/codepool/making-an-android-ocr-application-with-tesseract.html
3. **Dokumentasi resmi ML Kit**: model Latin bundled menambah sekitar 4 MB per
   arsitektur per skrip, model langsung tersedia tanpa unduhan, dan bahasa
   Latin yang didukung mencakup Inggris dan Indonesia. Sumber:
   https://developers.google.com/ml-kit/vision/text-recognition/v2/android dan
   https://developers.google.com/ml-kit/vision/text-recognition/v2/languages
4. **Bukti lain yang mendukung**: uji OCR terbuka (2026) melaporkan Tesseract
   CER 6,1% pada halaman buku lama dua kolom, jadi Tesseract tetap layak untuk
   naskah cetak bersih, tetapi bukan pemenang pada bukti di atas.

## Keterbatasan bukti

- Tidak ada uji lokal pada gambar berbahasa Indonesia dan Inggris yang sama.
- Benchmark publik di atas tidak khusus bahasa Indonesia; dukungan bahasa
  Indonesia mengandalkan skrip Latin yang sama dan daftar bahasa resmi ML Kit.
- Tesseract4Android memakai lisensi Apache-2.0 dan terbuka; ML Kit memakai
  lisensi milik Google dan tidak terbuka. Keputusan ini mengejar akurasi sesuai
  permintaan Putra, bukan kebebasan lisensi.
- OCR hanya membaca teks cetak; tulisan tangan dan aksara non-Latin tidak
  dikenali oleh model Latin.
- Uji manual yang masih perlu: impor satu gambar berteks Indonesia dan satu
  gambar berteks Inggris di HP Android, lalu bandingkan dengan hasil web.

## Jika Putra ingin ganti ke Tesseract4Android

Titik ganti hanya `ImportOcr.kt` (`recognizeImage`): tambah dependensi
`cz.adaptech.tesseract4android:tesseract4android`, letakkan
`ind.traineddata` + `eng.traineddata` di aset, lalu panggil
`TessBaseAPI` di tempat `TextRecognition.getClient`. Kontrak
`buildOcrImportDraft` dan `readImageImport` tidak perlu berubah.

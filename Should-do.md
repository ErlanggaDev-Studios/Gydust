Tahap 4: samakan versi web dengan Android, plus audit UX padding per platform. Ikuti urutan ini dengan ketat.

LANGKAH PERTAMA, WAJIB SEBELUM APA PUN:
1. Tulis ulang seluruh isi pesan ini persis kata per kata, 100% sama, mulai dari baris pertama sampai baris terakhir, ke file `Should-do.md` di akar repo. Jangan diparafrase, jangan ditambah, jangan dikurangi.
2. Commit file itu saja, misalnya `docs: tambahkan Should-do.md berisi perintah Tahap 4`, lalu push ke `origin/main` (hanya `main`, tanpa force push). Commit lokal `1029255` ikut ter-push bila perlu. Baru setelah push berhasil, lanjut ke langkah berikutnya. Ini cadangan: kalau sesi habis di tengah jalan, perintah ini tetap ada di repo.

Konteks: Tinta 1.4.1 (versionCode 11) sudah rilis, commit Tahap 1-3 ada di `1029255` (file Android sudah dipecah, `INDEX.md` dan aturan `RULE.md` sudah ada). Perilaku dan fitur Android tidak boleh berubah.

Yang dikerjakan:
1. Riset referensi UX padding/margin profesional dari beberapa sumber publik dan open source sebelum menulis kode web: Material 3 (layout, window size class, spacing), Apple HIG (layout, safe area, ukuran sentuh), Fluent 2 (grid, spacing, density), dokumentasi web responsif (web.dev, MDN, media/container queries), sistem spacing 4/8 pt, batas lebar bacaan, ritme vertikal. Kumpulkan angka konkretnya.
2. Terapkan tiga jenis tampilan yang UX-nya berbeda: ponsel, desktop mobile (tampilan mobile saat dibuka di desktop atau jendela sempit), dan komputer asli (desktop layar lebar). Atur padding, margin, lebar konten, dan jarak antar elemen berbeda per jenis tampilan supaya nyaman dan terlihat profesional. Deteksi lewat lebar viewport dan kemampuan pointer, bukan user agent.
3. Samakan isi dan perilaku web (`src/`) dengan Android 1.4.1 terbaru: layar, teks, aksi, penyimpanan lokal, dialog, ekspor, pencarian, statistik, sampah, sinkronisasi, paket font, setelan. Jangan menambah library baru.
4. Terapkan animasi masuk yang selaras dengan Android (kurva dan durasi per layar; grafik batang 7 hari mulai dengan jeda lalu kurva lambat-ke-cepat; editor tanpa animasi saat mengetik; hormati `prefers-reduced-motion`).
5. Perbarui `INDEX.md`: untuk setiap file web dan file Android yang berubah, tambahkan rangkuman satu baris yang cukup jelas supaya AI tahu isi file tanpa membukanya, termasuk batasnya (misal "untuk setelan, bukan animasi"). Ikuti aturan `RULE.md`.
6. Verifikasi: `npm run build` (atau typecheck yang tersedia) lulus, Android `./gradlew :app:testDebugUnitTest :app:lintDebug --no-daemon` lulus (125 test, 0 gagal, lint 0 error), `./gradlew :app:assembleRelease --no-daemon` sukses.
7. Versi: naikkan `versionName` ke "1.4.2" dan `versionCode` ke 12 di `android/app/build.gradle.kts`, samakan tulisan versi di `package.json`, `package-lock.json`, `src/screens/Settings.tsx`, `SettingsScreen.kt`, `.github/workflows/android.yml`, README/RULE bila menyebut.
8. Commit bertahap dan push ke `origin/main` saja, tanpa force push, tanpa branch baru di remote. Pastikan GitHub Actions sukses dan APK bertanda tangan terunggah.
9. Lapor: hasil riset UX padding dan keputusan angka per platform, daftar perubahan web, file yang diubah, hasil build/test/lint Android dan web, hash commit, hasil `git ls-remote origin main`, dan link run Actions. Kalau satu perintah gagal dua kali, berhenti dan laporkan errornya.

Revisi animasi Tinta ke 1.4.3. Ikuti urutan ini dengan ketat.

LANGKAH PERTAMA, WAJIB SEBELUM APA PUN:
1. Tulis ulang seluruh isi pesan ini persis kata per kata, 100% sama, mulai baris pertama sampai baris terakhir, ke `Should-do.md` di akar repo (ganti isi lama). Jangan diparafrase, jangan ditambah, jangan dikurangi.
2. Commit file itu saja, lalu push ke `origin/main` dulu. Baru lanjut ke langkah berikutnya.

SAMAKAN REPO DULU:
3. Repo asli sekarang ada di `https://github.com/orishop001-create/Tinta` dan sudah di `a837c64` (1.4.2, versionCode 12, web sudah disamakan dengan Android, `INDEX.md` sudah mencakup web). Salin/clone repo itu, jadikan isi workspace sama persis dengan `main` di sana, baru mulai bekerja. Jangan bekerja dari versi lama.

Masalah yang dilaporkan Putra: animasi 1.4.2 kurang smooth dan terasa terburu-buru di semua bagian. Yang paling pengen diterapkan adalah animasi gulir ala web: saat halaman digulir ke bawah, item yang masuk layar muncul dengan animasi halus, dan item yang sudah lewat di atas layar berangsur hilang saat keluar. Terapkan di semua layar yang bisa digulir, baik Android maupun web.

Yang dikerjakan:
1. Riset singkat contoh scroll-reveal dan durasi/kurva yang terasa premium (misal referensi Material motion, Apple, Fluent, artikel tentang scroll-driven animation). Ambil angka yang masuk akal.
2. Android: untuk daftar yang bisa digulir (daftar pustaka, setelan, bab di layar buku, pencarian, statistik, riwayat, sampah, font pack, dan daftar panjang lain), item yang masuk viewport muncul halus (fade + geser naik sedikit, bisa stagger antar item), dan item yang keluar di atas layar berangsur pudar/keluar halus. Pakai mekanisme ringan (misal `LazyColumn` dengan `graphicsLayer`, state per item), jangan bikin scroll tersendat atau memicu recomposition berlebihan. Hormati `ANIMATOR_DURATION_SCALE=0`.
3. Web: terapkan hal yang sama di semua layar yang bisa digulir: item muncul saat masuk viewport (fade + rise + stagger), memudar saat keluar di atas. Pakai `IntersectionObserver` atau CSS `animation-timeline: view()` dengan fallback aman. Jangan bikin layout shift. Hormati `prefers-reduced-motion`.
4. Perbaiki animasi lain yang terasa buru-buru: perpanjang masuk layar dan transisi sekitar 450-600 ms dengan ease-out lembut, keluar 180-220 ms, kurva tidak monoton, tetap responsif. Editor saat mengetik tetap tanpa animasi.
5. Jangan mengubah fitur, teks, perilaku, atau tampilan statis lain. Perbarui `INDEX.md` untuk file yang berubah sesuai `RULE.md`.
6. Verifikasi: `./gradlew :app:testDebugUnitTest :app:lintDebug --no-daemon` (125 test lulus, 0 gagal, lint 0 error), `./gradlew :app:assembleRelease --no-daemon` sukses, dan build web (`npm run build` atau typecheck) lulus. Jangan pakai `assembleDebug`.
7. Naikkan versi ke `1.4.3` dan `versionCode` 13 di `android/app/build.gradle.kts`, samakan di `package.json`, `package-lock.json`, `src/screens/Settings.tsx`, `SettingsScreen.kt`, `.github/workflows/android.yml`, README/RULE bila menyebut.
8. Commit bertahap dan push ke `origin/main` saja (tanpa force push, tanpa branch baru di remote). Kalau repo yang di-push bukan orishop001-create/Tinta, sebutkan dengan jelas repo mana yang di-push dan pastikan kode 1.4.2 dari orishop sudah ikut masuk.
9. Lapor: hasil riset, perubahan animasi per layar (Android dan web), durasi/kurva yang dipakai, file yang diubah, hasil test/lint/build, hash commit, dan link run Actions. Kalau satu perintah gagal dua kali, berhenti dan laporkan errornya.

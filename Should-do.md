Perbaiki bug 1.4.3: setelah APK 1.4.3 dipasang di HP, layar Pustaka kosong total. Yang terlihat hanya bilah atas ("Tinta / Pustaka" dan ikon cari, statistik, setelan, plus), isi daftar buku tidak muncul sama sekali. Kemungkinan besar scroll-reveal di `Motion.kt` membuat item tetap alpha 0 karena `inView`/`boundsInParent` tidak pernah dianggap terlihat, atau `exitAlpha` dihitung 0.

LANGKAH PERTAMA, WAJIB SEBELUM APA PUN:
1. Tulis ulang seluruh isi pesan ini persis kata per kata, 100% sama, mulai baris pertama sampai baris terakhir, ke `Should-do.md` di akar repo (ganti isi lama). Jangan diparafrase, jangan ditambah, jangan dikurangi.
2. Commit file itu saja, lalu push ke `origin/main` dulu. Baru lanjut ke langkah berikutnya.

Konteks: repo `ErlanggaDev-Studios/Tinta` main sudah di `b90e83a` (1.4.3, versionCode 13). Sebelum mengubah apa pun, pastikan workspace sama dengan `main` terbaru. Jangan pakai `assembleDebug`.

Yang dikerjakan:
1. Cari penyebab layar kosong di `android/app/src/main/java/id/tinta/app/ui/components/Motion.kt`. Perbaiki supaya item selalu terlihat: konten tidak boleh bergantung pada `onGloballyPositioned` untuk menjadi terlihat. Kalau posisi belum diketahui, tampilkan item (alpha 1) atau mulai animasi masuk dari state awal yang aman. Scroll-reveal hanya boleh menambah animasi halus saat item masuk viewport dan memudar saat keluar lewat atas, tidak boleh menyembunyikan konten.
2. Periksa semua layar Android yang memakai `Modifier.entrance` (pustaka, layar buku, setelan, pencarian, statistik, riwayat, sampah, paket font, sinkronisasi) supaya tidak ada yang kosong atau hilang. Pastikan juga daftar yang lebih pendek dari layar tetap tampil.
3. Pastikan versi web (`src/lib/motion.ts` dan CSS) tidak punya masalah serupa: elemen harus terlihat walau IntersectionObserver belum jalan atau tidak didukung.
4. Tambahkan test unit untuk logika alpha/visibilitas di Motion.kt bila memungkinkan, atau minimal pastikan test yang ada tetap lulus.
5. Verifikasi dengan perintah yang sama seperti CI: `./gradlew :app:assembleRelease :app:testReleaseUnitTest :app:lintDebug --no-daemon --stacktrace` harus sukses semua (125 test lulus, lint 0 error), dan `npm run build` lulus.
6. Naikkan versi ke `1.4.4` dan `versionCode` 14 di `android/app/build.gradle.kts`, samakan di `package.json`, `package-lock.json`, `src/screens/Settings.tsx`, `SettingsScreen.kt`, `src/components/Shell.tsx`, `.github/workflows/android.yml`, README/RULE bila menyebut. Perbarui `INDEX.md` sesuai `RULE.md`.
7. Commit dan push ke `origin/main` saja (tanpa force push, tanpa branch baru di remote). Pastikan GitHub Actions sukses.
8. Lapor: penyebab layar kosong, perbaikannya, file yang diubah, hasil test/lint/build, hash commit, dan link run Actions. Kalau satu perintah gagal dua kali, berhenti dan laporkan errornya.
Kerjakan fitur sinkronisasi Google Drive antara Android dan web Libratamentum sampai rilis 1.5.0 (versionCode 15). Rencana di bawah sudah disetujui Putra.

CATATAN KEADAAN REPO SAAT INI (17 Desember 2026, sudah diverifikasi dari kode):
1. Rename Tinta -> Libratamentum sudah masuk main, commit `1ce9abb`. Jangan ganti nama lagi.
2. Masih ada sisa nama lama di tempat-tempat ini, perbaiki sambil jalan:
   - `.github/workflows/android.yml` masih menulis `libratamentum-1.4.4-source.zip` (2 tempat) dan belum mengambil versi dari `build.gradle.kts`. Ubah supaya nama arsip sumber mengikuti `versionName` di `build.gradle.kts`, sama seperti langkah Periksa versi APK.
   - `src/screens/Settings.tsx`, `src/components/Shell.tsx`, `package.json`, `LIBRATAMENTUM_VERSION` di `SettingsScreen.kt`, dan `versionName`/`versionCode` di `build.gradle.kts` masih 1.4.4. Naikkan bersama di Tahap 7.
3. Signing: workflow memakai 4 secret `LIBRATAMENTUM_*`. Keystore lama `tinta-release.jks` tidak ada lagi di repo dan tidak bisa dibuat ulang. Keystore baru dibuat dengan alias `libratamentum`, dan Putra mengisi ulang keempat secret. Alias peka huruf besar/kecil: `LIBRATAMENTUM_KEY_ALIAS` harus `libratamentum`. Pastikan `LIBRATAMENTUM_KEYSTORE_BASE64` tidak kosong sebelum rilis. Jangan memakai secret `TINTA_*`, jangan menaruh keystore atau kata sandi di repo.
4. Perbaikan kecil workflow yang boleh dikerjakan di Tahap 0: bila `LIBRATAMENTUM_KEYSTORE_BASE64` kosong, langkah Periksa versi APK sekarang mencari `app-release.apk` lalu gagal walaupun build unsigned berhasil. Untuk build unsigned, periksa `app-release-unsigned.apk` saja; untuk build bertanda tangan tetap wajib `app-release.apk`.

KONTEKS REPO:
Repo `ErlanggaDev-Studios/Libratamentum` (dan salinannya di `orishop001-create/Libratamentum`) main terbaru 1.4.4, commit `1ce9abb` (di atas `d1a213e`). Sebelum mulai, pastikan workspace sama dengan main terbaru. Baca `INDEX.md`, `RULE.md`, `sync/Providers.kt`, `sync/OAuth.kt`, `sync/SyncManager.kt`, `sync/Merge.kt`, `src/lib/sync.ts`, `src/screens/Sync.tsx`, `src/lib/store.tsx`. Jangan pakai `assembleDebug`. Hormati `RULE.md` dan perbarui `INDEX.md` untuk file baru atau berubah.

TUJUAN:
Putra ingin sinkronisasi yang mudah dipahami orang awam, gratis untuk banyak pengguna (tanpa kuota bersama), dan cukup realtime dengan jeda beberapa detik. Keputusan Putra: pakai Google Drive saja, tanpa Supabase, tanpa server Libratamentum, tanpa QR.

KEPUTUSAN DESAIN YANG DISETUJUI:
1. Pengalaman pengguna: layar Sinkronisasi disederhanakan, kartu utama hanya tombol "Masuk dengan Google". Setelah login sync otomatis aktif. Saat tersambung tampil status ("Tersambung", "Menyinkronkan...", "Terakhir sinkron ..."), tombol "Masuk ulang" bila token dicabut, dan "Putuskan akun". Penyedia lama (WebDAV, GitHub, Dropbox, LAN) tetap ada di bagian tertutup "Pilihan lain (lanjutan)" supaya pengguna lama tidak kehilangan data.
2. Satu format data: skema 3, berkas cloud tunggal `libratamentum.json` di `appDataFolder`. Isinya `books`, `chapters`, `snapshots`, `daily` seperti skema 2, ditambah `tombstones` (`{id, kind, deletedAt}` untuk buku/bab yang dihapus permanen, disimpan 90 hari) dan `settings` portabel (`profile`, `phrases`, `dailyGoal`, `exportFont`, `updatedAt`). Setelan perangkat (tema, huruf, ukuran, folder cadangan, setelan sync) tidak ikut disinkronkan. `coverImage` disamakan menjadi data URL JPEG kecil maksimal 512 px di kedua sisi (Android ubah dari nama berkas saat ekspor dan simpan lagi ke folder `covers` saat impor). Kredensial dan setelan sync tidak pernah masuk `libratamentum.json` cloud maupun ekspor JSON. Skema naik ke 3; aplikasi 1.4.4 menolak skema lebih baru, jadi kedua perangkat perlu 1.5.0.
3. Sinkronisasi: tarikan tiap 8 detik saat aplikasi terbuka dan online (jeda acak kecil, berhenti saat aplikasi tidak terlihat), baru unduh bila berubah. Dorongan: perubahan lokal disimpan dulu (local-first), diantrekan, diunggah setelah jeda sekitar 2 detik saat online; offline tetap lokal dan dicoba lagi. Cek revisi: satu berkas kanonik ID tetap, sebelum menulis ambil metadata `etag` dan isi, tulis dengan `If-Match: <etag>`, bila Google balas 412 ulangi tarik -> gabung -> tulis maksimal 3 kali. Catatan: Drive API v3 tidak menegakkan `If-Match`; usulan memakai Drive API v2 untuk baca/tulis berkas kanonik, dan bila tidak cocok rencana cadangannya berkas per perangkat `libratamentum-<deviceId>.json` yang digabung semua sisi tanpa saling menimpa.
4. Merge per bab: aturan sama di Android dan web. `updatedAt` terbaru menang, riwayat digabung, statistik pakai angka terbesar, bab yatim dibuang. Bila bab sama diubah di dua sisi sejak sync terakhir, versi yang kalah disimpan sebagai snapshot berjenis `konflik` dan dicatat di daftar konflik lokal di layar Sinkronisasi sampai pengguna menutupnya. Hapus ke sampah memakai `deletedAt`; hapus permanen, hapus buku, dan kosongkan sampah membuat tombstone; pulihkan menghapus tombstone; merge membuang item yang tombstone-nya lebih baru dari `updatedAt`.
5. Kredensial: hanya scope `https://www.googleapis.com/auth/drive.appdata`.
6. Login web tanpa rahasia: Authorization Code + PKCE lewat redirect halaman, tanpa `client_secret`; `client_id` web pengenal publik. Redirect URI harus sama persis (skema, host, port, path), HTTPS wajib kecuali localhost; JavaScript origin tanpa path; kode dikembalikan di query `?code=...&state=...` karena router hash tidak mengirim `#` ke Google. Tahap 0 wajib menguji apakah token endpoint Google menerima klien Web tanpa secret dan mengeluarkan refresh token; bila ditolak, rencana cadangan Google Identity Services token model (access token di memori, login ulang tiap sesi browser, sync berkala selama tab terbuka). Access token di memori, refresh token di IndexedDB asal aplikasi, bukan di `libratamentum.v1`, tidak ikut ekspor; tombol Putuskan menghapus token lalu memanggil endpoint revoke Google. Tidak ada skrip pihak ketiga.
7. Android: pakai loopback PKCE yang sudah ada (`OAuth.kt`) dengan Client ID publik di BuildConfig, OAuth client tipe Desktop app redirect `http://127.0.0.1:53682/`, tanpa Play Services dan tanpa SHA-1. Token dipindah dari `libratamentum.json` ke penyimpanan terenkripsi Android Keystore (AES-GCM). Putuskan akun mencabut token di Google lalu menghapus salinan lokal.
8. Biaya: tanpa biaya server; berkas di `appDataFolder` memakai kuota Drive masing-masing pengguna. Consent screen harus dipublikasikan ke Production untuk publik; mode Testing hanya 100 penguji dan refresh token kedaluwarsa 7 hari. Scope `drive.appdata` kemungkinan perlu verifikasi Google; bila belum selesai aplikasi tetap bisa dipakai penguji terdaftar.

YANG BELUM ADA DARI PUTRA:
1. Alamat web produksi Libratamentum sudah ada dan di-hosting, tapi alamat persisnya belum dikasih. Jangan mengarang URL; sediakan konfigurasi yang gampang diisi (variabel build / BuildConfig) dan tanyakan ke Putra di akhir bila benar-benar perlu untuk redirect URI.
2. Client ID publik belum ada. Rancang kode supaya Client ID bisa diisi lewat konfigurasi, semua test memakai nilai palsu, sehingga seluruh pekerjaan bisa selesai tanpa menunggu Putra. Jangan menaruh client secret di repo.
3. Pastikan keempat secret `LIBRATAMENTUM_*` sudah terisi benar sebelum Tahap 7 (workflow rilis butuh `LIBRATAMENTUM_KEYSTORE_BASE64` yang tidak kosong). Kalau masih kosong, lapor ke Putra, jangan ubah workflow untuk memakai secret lama.

TAHAPAN KERJA:
Tahap 0: pastikan workspace sama dengan main terbaru (`1ce9abb`), lalu kerjakan perbaikan kecil workflow di bagian CATATAN KEADAAN REPO. Uji tiga asumsi dengan akun Google uji bila memungkinkan: PKCE web tanpa secret + refresh, `If-Match` Drive v2 membalas 412, CORS upload. Bila tidak bisa menguji dengan akun asli, catat dan pakai rencana cadangan dengan aman.
Tahap 1: format skema 3, tombstone, konflik, merge per bab, aturan setelan portabel. Android: `Models.kt`, `LibratamentumStore.kt`, `StoreBooks.kt`, `StoreChapters.kt`, `StoreSnapshots.kt`, `StoreBackup.kt`, `Merge.kt`. Web: `types.ts`, `defaults.ts`, `backup.ts`, `store.tsx`, modul merge baru. Test merge/tombstone/konflik/migrasi di kedua sisi.
Tahap 2: penyimpanan token aman Android + revoke, klien Drive dengan CAS revisi, antrean lokal, polling foreground 8 detik, notifikasi perubahan lokal. File: `sync/DriveFile.kt` (baru), `sync/SyncEngine.kt` (baru), `sync/TokenStore.kt` (baru), `SyncManager.kt`, `Providers.kt`, `OAuth.kt`, `MainActivity.kt`, `StoreBackup.kt`. Unit test dengan transport palsu: 412 retry, offline lalu online, 401 refresh, tombol putuskan.
Tahap 3: UI Android satu tombol: masuk, status, masuk ulang, putuskan; Client ID dari BuildConfig; penyedia lama dilipat ke "lanjutan". File: `SyncScreen.kt`, `SettingsMoreSection.kt`, `build.gradle.kts`.
Tahap 4: mesin sync web: PKCE tanpa secret, token di IndexedDB, Drive CAS, polling 8 detik saat terlihat, antrean offline, flush saat tab disembunyikan. File: `src/lib/tokens.ts` (baru), `src/lib/syncEngine.ts` (baru), `sync.ts`, `App.tsx`. Test dengan `fetch` palsu dan timer palsu.
Tahap 5: UI web satu tombol: masuk, status, masuk ulang, putuskan; sembunyikan penyedia lain di "lanjutan". File: `Sync.tsx`, `Settings.tsx`, `index.html`.
Tahap 6: test lengkap dan kasus tepi: login gagal/batal, offline, konflik dua perangkat, hapus buku/sampah, dua perangkat nyata. Tambah test runner web Vitest (`package.json`, `package-lock.json`). Test Android baru juga.
Tahap 7: rilis 1.5.0 / versionCode 15, dokumentasi, commit, push, pantau Actions. File: `build.gradle.kts`, `package.json`, `package-lock.json`, `Settings.tsx`, `Shell.tsx`, `SettingsScreen.kt`, `.github/workflows/android.yml`, `INDEX.md`, `RULE.md`. Perbarui juga nomor versi yang masih 1.4.4 di semua file itu. Pastikan workflow rilis memakai secret `LIBRATAMENTUM_*` yang sudah terisi.

RENCANA PENGUJIAN:
Web (unit, Vitest baru): merge per bab, konflik menghasilkan snapshot `konflik` + catatan, tombstone menghapus/memulihkan, hapus buku berantai, setelan portabel, ekspor tanpa token, CAS 412 diulang, offline lalu unggah saat online, token tidak masuk `libratamentum.v1`, state OAuth tidak cocok, login ditolak/dibatalkan, polling berhenti saat tab tersembunyi.
Android (JUnit): semua kasus yang sama, migrasi skema 2 -> 3, `SyncEngine` dengan transport dan jam palsu (412, offline, 401 refresh, revoke), ekspor tanpa token dan tanpa Client ID. Test lama (131) tetap lulus.
Build: `npm run build` dan `./gradlew :app:assembleRelease :app:testReleaseUnitTest :app:lintDebug --no-daemon --stacktrace` dari folder `android/`.
Manual dengan akun Google uji: login pertama di HP lalu web; edit bab di HP dan web bergantian; edit bab sama saat offline lalu online (konflik tercatat, teks tidak hilang); hapus permanen dan kosongkan sampah lalu cek di perangkat lain; putuskan akun lalu pastikan token dicabut; login gagal, offline, dan dua perangkat online dalam jeda 8 detik.

ATURAN PELAKSANAAN:
Jangan mengubah fitur lain di luar kebutuhan sinkronisasi. Langkah pertama: tulis ulang seluruh isi pesan ini persis kata per kata, 100% sama, mulai baris pertama sampai baris terakhir, ke `Should-do.md` di akar repo (ganti isi lama), jangan diparafrase, jangan ditambah, jangan dikurangi. Commit file itu saja, lalu push ke `origin/main`. Commit bertahap dan push ke `origin/main` saja, tanpa force push dan tanpa branch baru di remote. Pantau GitHub Actions sampai sukses. Kalau ada langkah yang butuh akun Google asli atau data yang hanya Putra punya (alamat web, Client ID, login nyata), kerjakan semua bagian lain dulu, lalu lapor apa yang masih menunggu Putra. Kalau satu perintah gagal dua kali, berhenti dan laporkan errornya. Di akhir, lapor lengkap: semua tahap, file berubah, hasil test/lint/build, hash commit, link Actions, dan apa yang Putra masih perlu isi atau uji di HP/browser.
Lanjutkan pengerjaan Should-do.md sekarang sampai tuntas. Sebelum mulai, pastikan workspace sama dengan main terbaru.

LANGKAH PERTAMA: tambahkan seluruh isi pesan ini persis kata per kata, 100% sama dari baris pertama sampai terakhir, ke akhir `Should-do.md` (jangan ubah isi lama), lalu commit file itu saja dan push ke `origin/main` dulu. Baru kerjakan sisanya.

Status terakhir: Tahap 1 dan Tahap 4 plus sebagian Tahap 5 sudah selesai di main. Rencana lengkap ada di Should-do.md. Kerjakan sisanya:
1. Tahap 2/3 Android: `TokenStore.kt` (token di Android Keystore AES-GCM, dipindah dari tinta.json), `DriveFile.kt` (Drive API v2, berkas kanonik di appDataFolder, If-Match, 412 ulang maksimal 3x, rencana cadangan berkas per perangkat), `SyncEngine.kt` (tarik tiap 8 detik saat terlihat, jeda dorong sekitar 2 detik, antrean offline, 401 refresh), `SyncScreen.kt` satu tombol "Masuk dengan Google" dengan status, "Masuk ulang", "Putuskan akun" (revoke ke Google), penyedia lama dilipat ke "Pilihan lain (lanjutan)", Client ID dari BuildConfig, daftar konflik. Samakan perilaku dengan yang sudah ada di web.
2. Tahap 6: test Android untuk sync (transport dan jam palsu: 412, offline, 401 refresh, revoke, migrasi skema 2 ke 3, ekspor tanpa token) dan test web dengan Vitest (merge, konflik, tombstone, setelan portabel, CAS, offline, token tidak masuk penyimpanan data, state OAuth) plus `package.json` dan lockfile. Test lama harus tetap lulus.
3. Tahap 7: naikkan versi ke 1.5.0 dan versionCode 15 di semua tempat yang disebut Should-do.md, perbarui `INDEX.md` dan dokumentasi, lalu rilis.
4. Verifikasi: `npm run build`, semua test web, dan `./gradlew :app:assembleRelease :app:testReleaseUnitTest :app:lintDebug --no-daemon --stacktrace` dari folder `android/`. Kalau VM tidak sanggup mengompilasi Android, jalankan per tugas satu per satu dengan satu pekerja dan hemat RAM; kalau tetap gagal, push lalu pantau GitHub Actions, perbaiki sampai sukses. Jangan pakai `assembleDebug`.

Requirements dari Putra: Client ID OAuth Google dan alamat web produksi belum diberikan, jadi pakai konfigurasi kosong yang gampang diisi (BuildConfig / variabel build) dan nilai palsu untuk test. Jangan mengarang nilai asli, jangan menaruh client secret. Untuk Android pakai OAuth client tipe Desktop app dengan loopback `http://127.0.0.1:53682/`.

Commit bertahap dan push ke `origin/main` saja, tanpa force push dan tanpa branch baru di remote. Jangan mengubah fitur lain. Kalau satu perintah gagal dua kali, berhenti dan lapor. Di akhir lapor: yang selesai, file berubah, hasil test/lint/build, hash commit, link Actions, dan apa yang masih perlu diisi atau diuji Putra di HP, browser, dan Google Cloud Console.

Rencana fitur impor buku dan naskah (7 format): Buat rencana dulu, JANGAN tulis kode dulu. Tunggu persetujuan Putra.

Tujuan: Libratamentum bisa mengimpor buku/naskah dari 7 jenis berkas yang sama dengan format ekspornya: PDF, DOCX, EPUB, HTML, Markdown, TXT, dan gambar (PNG/JPG/WebP). Hasil impor menjadi buku biasa dengan bab-bab yang bisa diedit dengan editor Libratamentum, lalu ikut sinkronisasi dan bisa diekspor ulang. Berlaku untuk web dan Android.

Putra juga mau gambar diproses dengan OCR supaya teks di dalam gambar bisa diedit. Pilih OCR lokal yang jalan tanpa server berbayar dan tanpa mengirim isi buku ke layanan luar, misalnya pustaka lokal di browser untuk web dan pustaka lokal/ML Kit di Android. Pastikan bahasa Indonesia dan Inggris didukung serta jelaskan batasannya. Putra melihat Libratamentum sebagai aplikasi offline tanpa server yang menghargai privasi penulis, jadi jangan menambah backend baru.

Rencana harus mencakup:
1. Cara membaca tiap format di web dan Android, termasuk pustaka yang dipakai dan lisensinya, serta cara menjaga agar isi tidak hilang.
2. Pemetaan ke format internal: judul buku, penulis, daftar bab (pecah berdasarkan heading atau daftar isi), judul bab, paragraf, heading, tebal, miring, kutipan, daftar, dan pemisah. Jelaskan format apa yang bisa mempertahankan gaya dan apa yang jatuh ke teks biasa.
3. OCR gambar: alur unggah, deteksi bahasa atau pilihan bahasa, pemecahan halaman menjadi bab, progres, batal, dan penanganan berkas besar.
4. Alur UI di web dan Android: tombol Impor di Pustaka, pemilih berkas, layar pratinjau sebelum disimpan, pilihan membuat buku baru, progres, galat per format, dan pencegahan impor ganda.
5. Penanganan berkas besar dan memori, batas ukuran yang wajar, validasi berkas rusak atau bukan format yang didukung, serta nama berkas dari pengguna.
6. Sampul dan metadata: ambil sampul dari EPUB/PDF/DOCX bila ada, dan cara menyimpan sampul hasil impor agar cocok dengan sampul buku yang ada.
7. Integrasi: buku hasil impor harus menjadi buku normal dengan ID unik, ikut sinkronisasi per bab, cadangan, sampah, riwayat, pencarian, dan ekspor. Jangan ubah perilaku sinkronisasi dan ekspor yang sudah berjalan.
8. Tidak boleh merusak fitur yang sudah ada. Jangan menambah backend atau layanan berbayar. Jaga privasi: isi buku tidak dikirim ke server mana pun.
9. Pengujian: unit test web dan Android, fixture contoh untuk tiap format, kasus gagal, OCR gambar sederhana, build web, CI Android, dan langkah uji manual di HP dan browser.
10. Pembagian tahap kerja yang masuk akal dan bisa disetujui Putra lebih dulu. Sebut file yang kemungkinan disentuh dan risiko utamanya. Perbarui INDEX.md dan naikkan versionName/versionCode di android/app/build.gradle.kts saat implementasi.

Aturan pelaksanaan:
- Mulai dari `main` terbaru. Jangan mulai menulis kode sebelum rencana disetujui Putra. Kirim rencana lewat `/plan` dan tunggu jawaban.
- Setelah rencana disetujui, kerjakan bertahap di web dan Android, commit dan push ke `main` saja tanpa force push dan tanpa branch baru di remote, lalu pantau GitHub Actions sampai sukses.
- Jangan pakai `assembleDebug`; build release Android memakai keystore yang ada dan jangan ubah konfigurasi signing.
- Kalau satu perintah gagal dua kali, berhenti dan laporkan errornya.
- Di akhir lapor: yang selesai, file berubah, hasil test/lint/build, hash commit, link Actions, dan apa yang masih perlu diuji Putra di HP atau browser.

Persetujuan rencana impor buku 7 format dan OCR: Putra menyetujui rencana. Keputusan Putra:
1. OCR Android: uji dulu ML Kit bundled dan Tesseract4Android dengan gambar contoh berteks Indonesia dan Inggris yang sama, bandingkan hasil pengenalannya, lalu pilih yang lebih akurat. Catat metode dan hasil uji yang dipakai. Kalau tidak bisa diuji di perangkat, gunakan benchmark resmi yang sah, jelaskan keterbatasannya, dan pilih yang bukti akurasinya lebih kuat.
2. Versi: naikkan sekali di tahap akhir ke 1.6.0 / versionCode berikutnya.
Mulai kerjakan tahap 0 sekarang dari main terbaru. Jangan mulai fitur lain. Simpan pesan persetujuan ini persis kata per kata ke akhir Should-do.md, commit dan push dulu sebelum mulai. Ikuti rencana yang sudah disetujui, commit dan push tiap tahap ke main, pantau CI sampai hijau. Lapor di akhir: hasil tiap tahap, pilihan OCR dan bukti ujinya, file berubah, hasil test/build/CI, hash commit, link Actions, dan langkah uji untuk Putra.

Perbaikan batch baru: dua bug Web di Setelan, bug #19 dan #20 dari daftar bug. Kerjakan berdua sekaligus sekarang dari `main` terbaru (commit `f49c47c`, versi 1.6.0 / versionCode 16). Jangan ubah fitur lain di luar dua bug ini.

LATAR BELAKANG:
Di layar Setelan web, konten yang mendekati batas atas atau bawah area gulir sekarang terpotong tajam oleh bilah atas/bawah. Kartu "Hapus semua data" juga memudar sampai hampir hilang padahal masih terlihat di layar, lalu muncul mendadak lagi dengan warna merah penuh saat digulir balik. Putra melihat ini di HP lewat rekaman layar. Perbaikan scroll-reveal sebelumnya (bug #2) sudah ada di kode, jadi jangan sampai rusak lagi.

BUG #19: Web: konten Setelan terpotong tajam di atas dan bawah area gulir
- Gejala: saat menggulir halaman Setelan, konten di bagian bawah terlihat terpotong mendadak oleh bilah navigasi bawah, dan konten di atas juga terpotong tajam di batas atas area gulir.
- Seharusnya: beri efek pudar (fade out) pada konten yang sudah mendekati batas atas dan bawah area gulir, jadi konten menghilang halus sebelum menyentuh batas, tidak terpotong tajam. Berlaku untuk bilah atas dan bawah.

BUG #20: Web: kartu "Hapus semua data" muncul dan hilang mendadak saat digulir
- Gejala: saat halaman Setelan digulir, kartu "Hapus semua data" di atas bagian Tentang memudar sampai hampir hilang padahal kartunya masih terlihat di layar. Saat digulir balik, kartu muncul mendadak dengan warna merah penuh.
- Seharusnya: kartu tetap terlihat penuh selama masih di dalam area baca, lalu memudar halus hanya saat benar-benar melewati batas atas atau bawah layar, mengikuti aturan fade tepi di bug #19.

ARAHAN TEKNIS:
- Pakai efek mask/gradient fade di tepi area gulir (atas dan bawah) untuk #19, dengan tinggi pudar yang wajar dan tidak memakan konten. Pastikan konten di tengah area baca tetap 100% jelas.
- Untuk #20, cari penyebab kartu memudar terlalu awal (kemungkinan logika reveal/opacity yang memakai posisi atau threshold yang salah, misalnya opacity dihitung dari posisi relatif dengan margin terlalu besar, atau kartu kena efek exit yang sama dengan item lain). Perbaiki supaya kartu penuh selama berada di dalam area baca dan hanya pudar di tepi mengikuti aturan #19.
- Hormati reduced motion. Jangan mengganggu scroll-reveal yang sudah benar di bagian lain.
- Bug ini berlabel Web. Jangan ubah kode Android kecuali memang terbukti perlu; kalau ternyata logika bersama dipakai Android dan ikut berubah, jelaskan dan jalankan test Android juga.
- Perbarui `INDEX.md` bila ada file berubah.

VERSI:
Naikkan versi bersamaan ke 1.6.1 / versionCode 17 di semua tempat yang biasa dinaikkan (termasuk `android/app/build.gradle.kts`, `package.json`, `package-lock.json`, teks versi di `Settings.tsx`, `Shell.tsx`). Jangan ubah konfigurasi signing dan jangan pakai `assembleDebug`. Build release Android memakai keystore yang ada.

VERIFIKASI:
Jalankan `npm run build` dan `npm test` di web. Kalau ada test baru untuk logika fade/opacity ini, tambahkan. Push ke `origin/main` saja, tanpa force push dan tanpa branch baru di remote. Pantau GitHub Actions sampai sukses. Kalau satu perintah gagal dua kali, berhenti dan laporkan errornya.

LANGKAH PERTAMA WAJIB:
Tambahkan seluruh isi pesan ini persis kata per kata, 100% sama, dari baris pertama sampai terakhir, ke akhir `Should-do.md` (jangan ubah isi lama), lalu commit file itu saja dan push ke `origin/main` dulu. Baru kerjakan sisanya.

Di akhir lapor: yang selesai untuk #19 dan #20, penyebab masing-masing, file berubah, hasil test/build/CI, hash commit, link Actions, dan langkah uji untuk Putra di browser HP.


Ganti nama tampilan aplikasi dari "Libratamentum" menjadi "Gydust". Kerjakan dari `main` terbaru (commit `fbac5e0`, versi 1.6.1 / versionCode 17).
BATASAN KERAS, JANGAN DILANGGAR:
- Jangan sentuh apa pun yang berhubungan dengan build dan workflow. Artinya: konfigurasi signing di `android/app/build.gradle.kts` (keystore, secret, password, keyAlias, storeFile, pemanggilan keystore), file keystore, `.github/workflows/`, variabel secret, `applicationId`, namespace dan nama package Kotlin/Java, nama folder repo, nama project Vercel, serta URL `libratamentum.vercel.app` dan `drive.appdata`. Semua itu dibiarkan persis seperti sekarang. Pengecualiannya hanya `versionCode` dan `versionName` untuk naik versi, dan nama tampilan aplikasi Android (`android:label` / app_name), itu bagian UI.
- Jangan mengubah logika sync, fitur, atau tampilan lain di luar teks nama aplikasi.
YANG DIGANTI (hanya teks yang terlihat pengguna):
- Semua tulisan "Libratamentum" yang tampil di UI web dan Android menjadi "Gydust": judul halaman/tab web, nama di manifest/PWA, header dan pojok kiri atas, teks nama aplikasi di Android, halaman About/Setelan, dialog, empty state, onboarding, teks deskripsi aplikasi, dan sebagainya.
- Tulisan "LIBRATAMENTUM" atau variasi huruf besar/kecilnya di sampul default buku menjadi "GYDUST" atau "Gydust" sesuai gaya tampilan masing-masing.
- Teks pada file legal/README/dokumentasi internal yang bukan tampilan aplikasi boleh tetap, kecuali nama aplikasi yang tampil ke pengguna. Jangan ganti nama di komentar kode atau nama file/identifier.
- Kalau ada teks semacam "Tentang Libratamentum", "Libratamentum tidak mengirim data", "© Libratamentum", ganti juga jadi "Gydust".
SEKALIAN PERBAIKI BUG #21 di web (masih terbuka di daftar bug):
- Judul "Gydust" di header harus tampil utuh dan rapi di layar HP sempit, tidak pecah jadi dua baris canggung dan tidak terpotong di samping tombol atas.
- Tulisan "Gydust" di sampul default buku harus tampil utuh, tidak terpotong kiri dan kanan di semua ukuran kartu buku.
- Pastikan nama baru yang lebih pendek ini muat di header dan sampul default Android juga, dan cek layar lain yang memakai header/sampul default yang sama.
VERSI:
Naikkan versi bersamaan ke 1.6.2 / versionCode 18 di tempat yang biasa dinaikkan (termasuk `android/app/build.gradle.kts`, `package.json`, `package-lock.json`, teks versi di UI Setelan web dan Android). Jangan pakai `assembleDebug`. Build release memakai keystore yang ada.
VERIFIKASI:
Cari sisa kata "Libratamentum" dan pastikan yang tersisa hanya di identifier, komentar, dokumentasi internal, atau bagian yang memang tidak tampil ke pengguna. Jalankan `npm run build` dan `npm test`, push ke `origin/main` saja, tanpa force push dan tanpa branch baru di remote. Pantau GitHub Actions sampai sukses. Kalau satu perintah gagal dua kali, berhenti dan laporkan errornya.
LANGKAH PERTAMA WAJIB:
Tambahkan seluruh isi pesan ini persis kata per kata, 100% sama, dari baris pertama sampai terakhir, ke akhir `Should-do.md` (jangan ubah isi lama), lalu commit file itu saja dan push ke `origin/main` dulu. Baru kerjakan sisanya.
Di akhir lapor: daftar tempat yang diganti, daftar sisa kata "Libratamentum" yang sengaja dibiarkan beserta alasannya, perbaikan #21, file berubah, hasil test/build/CI, hash commit, link Actions, dan langkah uji untuk Putra di browser HP dan APK.

Kerjakan langsung sekarang sampai selesai dan CI hijau, jangan berhenti di rencana. Repo `ErlanggaDev-Studios/Libratamentum`, branch `main` (saat ini `e233273`, CI hijau).

Tujuan: ganti nama aplikasi menjadi "Gydust" secara tuntas di seluruh kode aplikasi (web dan Android), termasuk identifier Kotlin, bukan cuma teks UI. Sekarang rename internal juga boleh dan memang diminta.

Yang HARUS diubah:
1. Ganti semua sisa nama "Libratamentum" yang masih ada sebagai nama aplikasi/fitur di kode web dan Android menjadi "Gydust": teks UI, judul, header, halaman, dialog, komentar, dan identifier Kotlin (fungsi, class, composeable, import, variabel, konstanta, nama file, nama drawable/resource non-build). Contoh konkret: `LibratamentumTopBar` di `android/app/src/main/java/id/libratamentum/app/ui/components/TopBar.kt` dan semua import/pemanggilan di layar lain (`SettingsScreen.kt`, `BookScreen.kt`, `BookTopBar.kt`, `EditorScreen.kt`, `BookChapterDialogs.kt`, `BookMoveDialogs.kt`, `BookSections.kt`, dll.) diganti jadi `GydustTopBar`. Sebelumnya import di Settings sudah dikembalikan ke `LibratamentumTopBar` di commit `e233273`; sekarang ganti sekaligus di definisi dan seluruh pemanggilnya supaya konsisten dan tetap bisa di-compile.
2. Ganti juga nama file Kotlin di folder `ui/` yang mengandung "Libratamentum" (misalnya `TopBar.kt` isinya bebas, tapi kalau ada file atau composable bernama `Libratamentum*`, ganti ke `Gydust*` dan update semua referensinya), variabel warna/tema seperti `LocalLibratamentumColors`, dan teks/konstanta nama aplikasi lain di UI.
3. Web: ganti sisa kata "Libratamentum" yang tampil atau dipakai sebagai nama aplikasi di `src/` jadi "Gydust".

Yang TIDAK BOLEH DISENTUH sama sekali (batasan keras):
- `android/app/build.gradle.kts` bagian signing: keystore, secret, password, keyAlias, storeFile, pemanggilan keystore. Jangan buat keystore baru, jangan ubah signing.
- `.github/workflows/`, variabel secret, file keystore.
- `applicationId` dan namespace serta nama package Kotlin (`id.libratamentum.app`) tetap. Jangan rename package atau pindah folder package.
- URL `libratamentum.vercel.app`, nama project Vercel, `drive.appdata`, dan hal yang berhubungan dengan OAuth/sync.
- Jangan jalankan `assembleDebug`.
- Jangan ubah logika sync, fitur, atau tampilan lain di luar nama aplikasi.

Versi: naikkan bersamaan ke 1.6.3 / versionCode 19 di `android/app/build.gradle.kts`, `package.json`, `package-lock.json`, dan teks versi UI Setelan web dan Android.

Langkah pertama wajib: tempel seluruh isi pesan ini persis kata per kata ke akhir `Should-do.md` (jangan ubah isi lama), commit file itu saja, push ke `origin/main`. Lalu baru kerjakan sisanya.

Verifikasi sebelum push:
- Cari sisa "Libratamentum" di `android/app/src` dan `src`; sisanya hanya boleh ada di package `id.libratamentum.app`, identifier yang terikat build/package, signing, URL, dokumentasi internal, atau file yang memang dilarang di atas.
- Jalankan compile check Kotlin (`compileDebugKotlin`, jangan `assembleDebug`) dan pastikan tidak ada error import atau referensi. Periksa manual bahwa setiap fungsi/composable yang di-rename punya definisi dan semua pemanggilnya ikut diganti.
- Jalankan `npm run build` dan `npm test` untuk web.

Lalu commit dan push hanya ke `main` (tanpa force push, tanpa branch baru di remote), pantau GitHub Actions sampai sukses. Kalau satu perintah gagal dua kali, berhenti dan laporkan errornya. Di akhir laporkan: daftar identifier/file yang di-rename, file yang diubah, hash commit, link Actions, dan langkah uji.

Bug baru di web Gydust, langsung perbaiki sampai CI hijau. Repo `ErlanggaDev-Studios/Libratamentum`, main terbaru `bdb0b03` (versi 1.6.3/19).

Gejala (di web, browser HP): saat membuka naskah buku (route `#/tulis/...`), isi bab sempat tampil normal, lalu seluruh teks memudar sampai hampir hilang/kosong sebentar, baru header judul bab (misalnya "Bab 1 — Kereta Terlambat") dan teks muncul lagi. Jadi ada kedip/fade kosong saat mount halaman editor. Urutan yang terekam di layar: teks tampil, muncul status "Tersimpan", teks memudar ke kosong, header bab muncul, teks tampil lagi. Semua terjadi dalam sekitar 2-4 detik.

Dugaan awal: animasi masuk (`rememberEntranceGate` atau fade/transisi mount) di layar editor/reader web main dua kali atau ter-reset oleh perubahan state (misalnya saat data bab selesai dimuat atau status simpan berubah), sehingga konten di-fade ulang. Cek juga apakah konten dirender ulang dengan key berbeda saat bab dimuat.

Yang harus dikerjakan:
1. Telusuri layar editor/naskah web dan animasi masuknya, cari penyebab teks memudar kosong saat membuka bab.
2. Perbaiki supaya naskah langsung tampil stabil tanpa kedip/fade kosong. Kalau perlu, animasi masuk hanya sekali saat halaman pertama dibuka, dan tidak diulang saat data bab atau status simpan berubah.
3. Pastikan tidak merusak transisi antar bab, scroll, atau editor Android (Android tidak boleh diubah perilakunya).
4. Jangan sentuh signing, keystore, `.github/workflows/`, `applicationId`, package `id.libratamentum.app`, URL, atau hal sync/OAuth.

Versi: naikkan bersamaan ke 1.6.4 / versionCode 20 di `android/app/build.gradle.kts`, `package.json`, `package-lock.json`, dan teks versi UI Setelan web dan Android.

Langkah pertama wajib: tempel seluruh isi pesan ini persis kata per kata ke akhir `Should-do.md` (jangan ubah isi lama), commit file itu saja, push ke `origin/main`.

Verifikasi: jalankan `npm run build` dan `npm test`, tambahkan test kalau memungkinkan untuk memastikan editor tidak remount/fade ulang saat data bab dimuat. Jangan jalankan `assembleDebug`. Push ke `main` saja tanpa force push, pantau GitHub Actions sampai sukses. Kalau satu perintah gagal dua kali, berhenti dan laporkan errornya. Di akhir laporkan penyebab, file yang diubah, hash commit, link Actions, dan langkah uji.

Lanjut tiga perubahan berikut di repo `ErlanggaDev-Studios/Gydust` (nama repo sudah diganti dari Libratamentum), main terbaru `2d68586`, versi 1.6.4/20. Kerjakan semuanya, lalu push ke `main` dan pastikan CI hijau.

BATASAN KERAS, JANGAN DILANGGAR: jangan sentuh konfigurasi signing di `android/app/build.gradle.kts` (keystore, storeFile, keyAlias, password, pemanggilan keystore), file keystore, `.github/workflows/`, nama secret `LIBRATAMENTUM_*`, URL `gydust.vercel.app`, `drive.appdata`, dan nama file data/sync/OAuth (`libratamentum.json`, `libratamentum-cadangan.json`, prefs, skema `libratamentum://`, `_libratamentum._tcp`). Jangan jalankan `assembleDebug`.

1) README.md
- Ganti judul dan semua teks yang menyebut aplikasi "Libratamentum" menjadi "Gydust".
- JANGAN ganti nama secret `LIBRATAMENTUM_KEYSTORE_BASE64`, `LIBRATAMENTUM_STORE_PASSWORD`, `LIBRATAMENTUM_KEY_ALIAS`, `LIBRATAMENTUM_KEY_PASSWORD`, `LIBRATAMENTUM_GOOGLE_CLIENT_ID`, `LIBRATAMENTUM_GOOGLE_CLIENT_SECRET`, dan nama artifact `libratamentum-android-release` / `libratamentum-source`, karena itu masih dipakai.
- Betulkan link di README yang salah menunjuk ke repo `ErlanggaDev-Studios/Pure-writer` supaya mengarah ke repo Gydust yang benar.

2) Ganti package dan applicationId Android
- `applicationId` dan `namespace` dari `id.libratamentum.app` menjadi `id.gydust.app`.
- Pindahkan seluruh source Kotlin dari `android/app/src/main/java/id/libratamentum/app/` ke `android/app/src/main/java/id/gydust/app/`, lalu update semua `package` dan `import id.libratamentum...` menjadi `id.gydust...`. Pastikan tidak ada file yang tertinggal di folder lama.
- Update `android/app/src/main/AndroidManifest.xml` (nama activity, theme, intent filter) dan resource yang menyebut package lama kalau ada.
- Update `test` sumber (unit test) yang mengimpor package lama.
- Nama file data, prefs, skema deep link, dan URL tetap seperti sekarang, hanya package yang berubah.

3) Client ID Google untuk Android
- Di `android/gradle.properties`, ganti `libratamentum.googleClientId` menjadi `555058152873-iq5o4alpi2hrlalfusddve3p85mghqnv.apps.googleusercontent.com` (OAuth client Desktop baru di project Google Cloud "Gydust"). Jangan taruh client secret di repo.
- Update dokumentasi yang masih menulis Client ID lama kalau ada.

Versi: naikkan bersamaan ke 1.6.5 / versionCode 21 di `android/app/build.gradle.kts`, `package.json`, `package-lock.json`, teks versi UI Setelan web dan Android.

Langkah pertama wajib: tempel seluruh isi pesan ini persis kata per kata ke akhir `Should-do.md` (jangan ubah isi lama), commit file itu saja, push ke `origin/main`.

Verifikasi sebelum push:
- `./gradlew compileDebugKotlin --no-daemon` dan `./gradlew :app:testDebugUnitTest --no-daemon` sukses.
- `npm run build` dan `npm test` sukses.
- Cari sisa `id.libratamentum` di kode dan manifest; harus nol.

Push hanya ke `main` tanpa force push, pantau GitHub Actions sampai sukses. Kalau satu perintah gagal dua kali, berhenti dan laporkan errornya. Di akhir laporkan file yang diubah, hash commit, link Actions, dan langkah uji.

Kerjakan tiga perbaikan UI/sync berikut di web dan Android repo `ErlanggaDev-Studios/Gydust` (main terbaru `84d5523`, versi 1.6.5/21), lalu push ke `main` dan pastikan CI hijau. Efisien: kalau CI sudah hijau, langsung selesai dan lapor singkat.

BATASAN KERAS: jangan sentuh signing, keystore, `.github/workflows/`, nama secret `LIBRATAMENTUM_*`, package `id.gydust.app`, URL `gydust.vercel.app`, `drive.appdata`, atau nama file data/sync/OAuth (`libratamentum.json`, dll). Jangan jalankan `assembleDebug`.

1) Tombol tutup "x" pada kartu "Cadangkan tulisanmu"
- Saat ini kartu "Cadangkan tulisanmu / Cadangkan sekarang" di halaman Pustaka (web dan Android) selalu tampil dan ganggu, padahal Google Drive sudah tersambung.
- Tambahkan tombol "x" kecil di pojok kanan atas kartu itu supaya bisa ditutup.
- Kalau Google Drive tersambung, kartu cadangan manual ini tidak perlu muncul sama sekali (atau minimal bisa ditutup permanen dan ingat pilihan itu).
- Simpan status tutup di penyimpanan lokal (localStorage web, prefs Android), jangan hilang saat reload.

2) Sinkronisasi Google Drive otomatis
- Pemilik merasa masih harus menekan "Sinkronkan sekarang" secara manual; di kartu tertulis "Terakhir sinkron 5 menit lalu" padahal teks bantuan bilang tarik otomatis tiap 8 detik selama tab terbuka.
- Perbaiki supaya sinkronisasi Drive benar-benar berjalan otomatis tanpa tap: tarik dan dorong otomatis saat tersambung dan tab/aplikasi aktif, status "Terakhir sinkron ..." ikut terupdate.
- Telusuri penyebab auto-sync tidak jalan (misalnya timer berhenti, sesi dianggap habis, atau update waktu tidak tersimpan) dan perbaiki di web dan Android.

3) Animasi tombol "Sinkronkan sekarang"
- Animasi/pulse pada tombol itu hanya saat pengguna menekannya, jangan beranimasi terus-menerus.

Versi: naikkan bersamaan ke 1.6.6 / versionCode 22 di `android/app/build.gradle.kts`, `package.json`, `package-lock.json`, teks versi UI Setelan web dan Android.

Langkah pertama wajib: tempel seluruh isi pesan ini persis kata per kata ke akhir `Should-do.md` (jangan ubah isi lama), commit file itu saja, push ke `origin/main`.

Verifikasi: `curl`/unit test untuk logika auto-sync kalau memungkinkan, `npm run build`, `npm test`, `./gradlew compileDebugKotlin --no-daemon`, `./gradlew :app:testDebugUnitTest --no-daemon`. Push ke `main` tanpa force push, pantau CI sampai sukses. Kalau satu perintah gagal dua kali, berhenti dan laporkan. Laporan akhir singkat: penyebab auto-sync, file berubah, hash commit, link Actions.

Tugas kecil: ganti Client ID Google untuk Android di repo `ErlanggaDev-Studios/Gydust` (main terbaru `675e9fc`, versi 1.6.6/22), lalu push ke `main` dan pastikan CI hijau. Efisien, kalau CI hijau langsung selesai dan lapor singkat.

1) Di `android/gradle.properties`, ganti `libratamentum.googleClientId` menjadi:
`555058152873-fminkkdrvm8kfl53a1jjpk5cdhvvo2ld.apps.googleusercontent.com`
(client OAuth Desktop app baru di project Google Cloud "Gydust"; client lama sudah tidak valid sehingga login Google di APK gagal dengan `invalid_client`).
2) Jangan taruh client secret di repo. Secret baru sudah diisi di GitHub Actions secret `LIBRATAMENTUM_GOOGLE_CLIENT_SECRET`.
3) Update dokumentasi yang masih menulis Client ID lama (`555058152873-iq5o4...` atau `1009059076571-...`) kalau ada, secukupnya, tanpa mengubah penjelasan lain.
4) Naikkan versi bersamaan ke 1.6.7 / versionCode 23 di `android/app/build.gradle.kts`, `package.json`, `package-lock.json`, dan teks versi UI Setelan web dan Android.

BATASAN: jangan sentuh signing, keystore, `.github/workflows/`, nama secret `LIBRATAMENTUM_*`, package `id.gydust.app`, URL, atau file data/sync. Jangan jalankan `assembleDebug`.

Langkah pertama wajib: tempel seluruh isi pesan ini persis kata per kata ke akhir `Should-do.md` (jangan ubah isi lama), commit file itu saja, push ke `origin/main`.

Verifikasi: `./gradlew compileDebugKotlin --no-daemon` dan `npm run build` sukses, lalu push ke `main` tanpa force push dan pantau CI sampai sukses. Konfirmasi di laporan bahwa APK hasil CI memuat Client ID baru (workflow punya langkah cek Client ID di APK). Laporan singkat: hash commit dan link Actions.

Kerjakan tugas berikut di repo `ErlanggaDev-Studios/Gydust` (main terbaru, cek dulu `git fetch`), lalu push ke `main` dan pastikan CI hijau. Efisien: kalau CI sudah hijau, langsung selesai dan lapor singkat.

LANGKAH 0 (diusahakan, best effort): coba pasang Android emulator di lingkungan ini untuk smoke test aplikasi Gydust langsung (misalnya `sdkmanager` + `avdmanager` dengan system image tanpa Play Store, atau cara lain yang cocok). Kalau perlu unduhan besar, izin tidak tersedia, atau gagal dalam usaha wajar, SKIP saja dan lanjut ke tugas utama. Jangan habiskan waktu di sini. Kalau berhasil jalan, pakai untuk mengecek perubahan UI di bawah.

TUGAS UTAMA:

1) Bug: hapus buku di Android langsung hilang, tidak masuk Sampah
- Saat pengguna menghapus buku di Android, buku itu hilang permanen dan tidak bisa dipulihkan.
- Perbaiki supaya buku yang dihapus masuk Sampah (soft delete dengan `deletedAt`), bisa dipulihkan dan dihapus permanen dari layar Sampah, seperti bab. Pastikan daftar Sampah menampilkan buku juga (atau naskah yang dihapus) dan hitungannya benar.
- Perilaku hapus bab yang sudah ada tidak boleh rusak.

2) Sinkronisasi hapus buku dan bab (web + Android), aturan strict newest
- Saat ini merge sinkronisasi tidak menghapus tulisan di perangkat lain (Merge.kt: gabungkan tanpa menghapus). Tambahkan supaya penghapusan ikut tersinkron.
- Aturan strict: bandingkan berdasarkan data sinkronisasi terakhir. Untuk id yang sama, yang menang murni waktu terbaru: kalau `deletedAt` lebih baru dari `updatedAt` di sisi lain, hapus yang menang; kalau versi tulisan lebih baru, tulisan yang menang dan tidak jadi dihapus.
- Berlaku untuk buku dan bab, di web (`syncEngine.ts` / `sync.ts` / merge) dan Android (`Merge.kt`, `Merge` terkait, `SyncEngine.kt`, `SyncManager.kt`). Tombstone tetap punya masa simpan (90 hari) supaya penghapusan tidak menyebar terus.
- Yang kalah karena terhapus harus tetap bisa dipulihkan dari Sampah di perangkat tempat penghapusan menang, dan di perangkat lain buku/bab yang dihapus masuk Sampah juga (bukan hilang tanpa jejak), supaya bisa dipulihkan kalau pengguna mengubah pikiran.
- Tambahkan unit test untuk kasus: hapus lebih baru dari edit, edit lebih baru dari hapus, hapus di satu sisi saat sisi lain tidak punya data, dan pemulihan dari Sampah.

3) Tekan lama kartu buku di Pustaka Android
- Di layar Pustaka Android, tekan lama (long-press) pada kartu buku memunculkan menu yang sama dengan menekan tombol titik tiga (Ubah buku, Pasang gambar sampul, Ekspor buku, Hapus buku).
- Tap biasa tetap membuka buku seperti sekarang.
- Pastikan haptic/feedback standar wajar dan tidak bentrok dengan tombol titik tiga.

BATASAN KERAS: jangan sentuh signing, keystore, `.github/workflows/`, nama secret `LIBRATAMENTUM_*`, package `id.gydust.app`, URL `gydust.vercel.app`, `drive.appdata`, nama file data/sync/OAuth (`libratamentum.json`, dll), dan Client ID di `android/gradle.properties`. Jangan jalankan `assembleDebug`.

Versi: naikkan bersamaan ke 1.6.8 / versionCode 24 di `android/app/build.gradle.kts`, `package.json`, `package-lock.json`, teks versi UI Setelan web dan Android.

Langkah pertama wajib: tempel seluruh isi pesan ini persis kata per kata ke akhir `Should-do.md` (jangan ubah isi lama), commit file itu saja, push ke `origin/main`.

Verifikasi: `npm run build`, `npm test`, `./gradlew compileDebugKotlin --no-daemon`, `./gradlew :app:testDebugUnitTest --no-daemon`. Push ke `main` tanpa force push, pantau CI sampai sukses. Kalau satu perintah gagal dua kali, berhenti dan laporkan. Laporan akhir singkat: hasil percobaan emulator (berhasil/skip), file berubah, hash commit, link Actions.

Lanjutan. `main` sekarang di `8c4ed2f` (versi 1.6.8/24, CI hijau). Emulator sudah terbukti tidak bisa (tidak ada `/dev/kvm`), jadi jangan coba lagi.

Langkah pertama wajib: tempel seluruh isi pesan ini persis kata per kata ke akhir `Should-do.md` (jangan ubah isi lama), commit file itu saja, push ke `origin/main`, baru kerjakan sisanya.

Yang harus dikerjakan sekarang: uji dan rapikan, secukupnya, jangan ekstrem dan jangan buang waktu.

1) Tes stress singkat dan efektif
- Web: jalankan aplikasi (dev server/preview) lalu skrip/uji otomatis kalau bisa, atau minimal unit test, untuk: menulis ratusan paragraf dalam satu bab, simpan, buka ulang, ekspor semua format (PDF, DOCX, EPUB, HTML, MD, TXT), impor balik, hapus buku lalu pulihkan dari Sampah, dan sync (merge strict newest). Pastikan tidak ada data hilang atau crash.
- Android: cukup uji unit untuk logika store/merge/sampah kalau belum cukup cakupannya. Jangan jalankan `assembleDebug`. `compileDebugKotlin` dan `:app:testDebugUnitTest` wajib lulus.

2) Tes visual secukupnya: cari bug scroll, navigasi, dan animasi
- Fokus: (a) scroll di Pustaka dan di editor (termasuk saat keyboard muncul), (b) navigasi antar layar dan tombol back, (c) animasi yang patah, dobel, atau nge-lag, termasuk animasi buka bab di editor dan animasi tombol saat ditekan.
- Untuk web, cek di browser sungguhan: buka tiap layar, scroll cepat dan lambat, buka-tutup bab berkali-kali, tekan tombol sync, buka Sampah, dan perhatikan apakah ada kedip kosong, lompatan posisi, atau animasi dobel.
- Untuk Android, karena tidak ada emulator, audit kode di layar yang baru diubah (`LibraryScreen.kt`, `LibraryCards.kt`, `LibraryList.kt`, `BookScreen.kt`, `EditorScreen.kt`, `TrashScreen.kt`, `SettingsScreen.kt`) untuk pola animasi/scroll yang berisiko (misalnya animasi dipicu ulang saat recompose, `LaunchedEffect` dengan key salah, `animateItemPlacement`, nested scroll, atau konten yang dirender dua kali). Perbaiki yang jelas berisiko.

3) Perbaiki temuan yang dirasa cukup. Kalau setelah pengecekan ternyata tidak ada bug berarti, cukup katakan begitu dan jangan mengarang perubahan.

4) Setelah semua beres: naikkan versi ke 1.7.0 / versionCode 25 di `android/app/build.gradle.kts`, `package.json`, `package-lock.json`, dan teks versi Setelan web serta Android.

BATASAN KERAS tetap: jangan sentuh signing, keystore, `.github/workflows/`, nama secret `LIBRATAMENTUM_*`, package `id.gydust.app`, URL `gydust.vercel.app`, `drive.appdata`, nama file data/sync/OAuth, dan Client ID di `android/gradle.properties`. Jangan force push, jangan bikin branch baru di remote.

Verifikasi akhir: `npm run build`, `npm test`, `./gradlew compileDebugKotlin --no-daemon`, `./gradlew :app:testDebugUnitTest --no-daemon`. Push ke `main` dan pastikan CI hijau. Laporan akhir singkat: apa yang dites, bug apa yang ditemukan dan diperbaiki, yang sengaja tidak diperbaiki, hash commit, link Actions. Kalau CI hijau, langsung selesai.

Tugas kecil di repo `ErlanggaDev-Studios/Gydust` (main terbaru, cek `git fetch` dulu), lalu push ke `main` dan pastikan CI hijau. Prompt ini tetap untuk repo Gydust; Gydust Reader adalah aplikasi pembaca pendamping yang memakai project Google Cloud yang sama.

Aturan kerja:
- Simpan prompt ini verbatim di `Should-do.md`, tapi JANGAN push hanya untuk file itu. Kerjakan tugasnya dulu, lalu commit dan push sekali bersama perbaikannya, supaya CI tidak jalan sia-sia.
- Jangan sentuh keystore, signing, `.github/workflows/`, nama secret `LIBRATAMENTUM_*`, package `id.gydust.app`, URL `gydust.vercel.app`, maupun file data/sync/OAuth yang tidak berkaitan.
- Commit dan push hanya ke `main`, tanpa force push.
- Naikkan `versionName` dan `versionCode` bersamaan: 1.7.1 / 26.
- Pakai build rilis bertanda tangan, bukan debug. Jangan pakai `assembleDebug` untuk paket rilis.
- Jangan menulis nilai secret apa pun di kode atau laporan.

Tugas:
1. Ganti `libratamentum.googleClientId` di `android/gradle.properties` dari `555058152873-fminkkdrvm8kfl53a1jjpk5cdhvvo2ld.apps.googleusercontent.com` ke `555058152873-1pbum84tleg639lbso1gsupg2ec5h3jp.apps.googleusercontent.com`.
2. Cari sisa pemakaian client ID Desktop lama (`...fminkk...`) di kode Android yang dipakai login Google, lalu ganti semuanya ke ID baru. Client Web (`...fsbav6...`) jangan diubah.
3. Pastikan login Google lewat peramban di Android memakai client ID baru dan tetap membaca secret dari tempat yang sama (`LIBRATAMENTUM_GOOGLE_CLIENT_SECRET`). Nama secret dan cara pembacaan secret di workflow jangan diubah.
4. Jalankan compile check dan tes yang ada sebelum push.
5. Pastikan CI hijau dan rilis APK versi 1.7.1 terbit.

Laporan singkat: commit, file yang diubah, hasil tes, link APK rilis 1.7.1, dan hal yang perlu dites Putra di HP.

---

Konteks repo: kamu bekerja di repo `ErlanggaDev-Studios/Gydust` (main terbaru, commit `3b81bac`, versi 1.7.1/26). Gydust adalah editor naskah Android (Kotlin/Compose) + web (React/TS), sinkronisasi Drive lewat `drive.appdata`, tanpa akun/iklan. Pemilik repo baru membuat project Google Cloud baru "Gydust Projects" untuk Gydust dan alat pasangannya Gydust Reader (https://github.com/ErlanggaDev-Studios/Gydust-reader).

Aturan kerja:
- Tulis prompt ini ke `Should-do.md`, commit lokal dulu, lalu kerjakan langsung. Jangan push commit yang isinya cuma dokumen; push sekali bersama perbaikan.
- Jangan sentuh keystore, signing, `.github/workflows/`, nama secret `LIBRATAMENTUM_*`, package `id.gydust.app`, URL `gydust.vercel.app`, nama file data/sync/OAuth, atau client secret di repo.
- Pakai build release bertanda tangan. Sebelum push: compile check dan tes. Sesudah push: cek CI hijau.
- Naikkan `versionName` dan `versionCode` bersamaan. Commit/push hanya ke `main`, tanpa force push.

Tugas: pindahkan Gydust Android ke OAuth client Desktop project baru.
1. Di `android/gradle.properties`, ganti `libratamentum.googleClientId` dari `555058152873-1pbum84tleg639lbso1gsupg2ec5h3jp.apps.googleusercontent.com` ke `91905330576-4ku4q4qaeo1jc46uekca44rgeoek3fch.apps.googleusercontent.com`. Secret client barunya sudah dipasang pemilik di GitHub secret `LIBRATAMENTUM_GOOGLE_CLIENT_SECRET`; workflow sudah membacanya, jangan diubah.
2. Perbarui `INDEX.md` dan catatan lain yang menyebut client ID Desktop lama, secukupnya.
3. Naikkan versi ke 1.7.2 / 27 di `android/app/build.gradle.kts`, `package.json`, `package-lock.json`, `src/screens/Settings.tsx`, `src/components/Shell.tsx`, `SettingsScreen.kt`.
4. Jangan ubah client ID web di kode repo ini; web diatur lewat env Vercel oleh pemilik.

Akhiri dengan: commit hash, hasil build/tes, link run CI hijau dan nama artefak APK rilis, plus hal yang perlu dicek pemilik di HP.

# Bug & Issues — Laporan Audit Kode Gydust

- **Tanggal audit:** 31 Desember 2026
- **Versi repo yang diaudit:** 1.7.9 (`478226b`)
- **Metode:** audit read-only oleh 6 sub-agen paralel (API/OAuth, core lib & sinkronisasi, import/ekspor & parser, UI React/CSS, Android Kotlin, build/test/CI/dokumentasi), lalu diverifikasi langsung pada kode.
- **Status perintah:**
  - `npm test` — **lulus**, 16 file test, 149 test.
  - `npm run typecheck` — **gagal di toolchain**, bukan error tipe: `typescript@7.0.2` tidak menyediakan `@typescript/typescript-android-arm64` untuk Termux/Android. Karena itu error tipe kode belum terverifikasi.
- **Tidak ada kode yang diubah dalam audit ini.**

## Ringkasan

| Severity | Jumlah |
|---|---|
| Kritis | 2 |
| Tinggi | 22 |
| Sedang | 22 |
| Rendah | 15 |

---

# Kritis

## K-01 — Keystore rilis ter-commit di riwayat git dan masih dapat diambil dari `main`

- **Lokasi/bukti:** commit `db106fb` menambahkan `final.b64`; commit `9d82c3c` menghapusnya. `git show db106fb:final.b64` menghasilkan 4.174 byte setelah base64-decode dengan header PKCS#12 (`30 82 10 4a 02 01 03 ...`). Commit `db106fb` masih ancestor `main` dan `origin/main` (`478226b`).
- **Penjelasan:** `.gitignore` saat ini hanya mencegah commit baru. Menghapus berkas di commit berikutnya tidak menghapus objek dari riwayat git; siapa pun yang meng-clone repo dapat mengekstrak keystore penandatanganan APK.
- **Dampak:** jika kata sandi keystore diketahui/lemah, penyerang dapat menandatangani APK palsu dengan identitas aplikasi.
- **Saran:** anggap kunci lama bocor. Buat keystore baru (`android/scripts/setup-signing.sh`), ganti keempat secret GitHub (`LIBRATAMENTUM_KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`), rilis ulang dengan kunci baru, lalu koordinasikan pembersihan riwayat (`git filter-repo`/BFG). `RULE.md` melarang force-push ke `main`, jadi rotasi kunci adalah prioritas utama.

## K-02 — Data pengguna bisa terhapus permanen saat `libratamentum.v1` gagal dibaca

- **Lokasi:** `src/lib/store.tsx:194-202`, `src/lib/store.tsx:292-301`, `src/lib/backup.ts:349-351`.
- **Bukti:** `loadInitial()` menangkap semua error `parseBackup()` — termasuk JSON rusak dan `schema > SCHEMA_VERSION` — lalu mengembalikan `seedData()`. Efek `firstSave` setelah mount langsung memanggil `saveNow(dataRef.current)` sehingga data contoh menimpa `libratamentum.v1`.
- **Dampak:** naskah pengguna hilang permanen hanya karena rollback versi aplikasi, localStorage rusak sebagian, atau error parsing sementara.
- **Saran:** bedakan “key belum ada” (boleh seed) dari “gagal parse”. Simpan nilai mentah, tampilkan UI pemulihan, blokir penulisan bila skema lebih baru, dan jangan panggil `saveNow` sebelum pengguna memilih reset. Tambahkan test untuk JSON rusak dan skema lebih baru.

---

# Tinggi

## T-01 — ZIP bomb: dekompresi tanpa batas sebelum validasi ukuran

- **Lokasi:** `src/lib/zip.ts:151-156`, `src/lib/import/package.ts:12-21`, `src/lib/fonts.ts:238-246`.
- **Bukti:** `readZip` membuka setiap entri deflate dengan `new Response(stream).arrayBuffer()` tanpa batas per-entri/total. `readImportZip` baru menjumlahkan `files.values()` setelah semua entri selesai didekompresi; `installArchive` memanggil `readZip` tanpa batas sama sekali.
- **Dampak:** ZIP kecil (DOCX/EPUB/font pack jahat) dapat mengalokasikan memori berukuran GB dan membuat tab crash/OOM sebelum pengecekan `zipUncompressedBytes`/`zipEntries` berjalan. Versi Android (`ImportZip.kt`) sudah memeriksa total saat streaming.
- **Saran:** baca stream bertahap dengan `reader.read()` dan hentikan segera bila melewati batas total/entri; batasi rasio kompresi; hitung entri sebelum dekompresi; teruskan batas ketat yang sama ke `installArchive`.

## T-02 — XSS pada ekspor HTML lewat `coverImage`, injeksi CSS lewat nama font, dan pemuatan URL eksternal otomatis

- **Lokasi:** `src/lib/export.ts:160-169`, `src/lib/backup.ts:165,239`, `src/components/Cover.tsx:22-23`, `src/lib/covers.ts:53-59`.
- **Bukti:** `buildHtml()` menyisipkan `<img src="${doc.cover.image}" ...>` tanpa `escapeHtml`. `normalizeBook()`/`fromWebBackup()` menerima `coverImage` string apa pun; nilai `x" onerror="alert(1)` keluar dari atribut dan mengeksekusi script saat HTML ekspor dibuka. `fontStack()` hanya menghapus tanda kutip tunggal sehingga label font kustom dapat keluar dari CSS. Di aplikasi, `<img src>` memuat URL eksternal dari backup/sinkron saat pustaka dirender.
- **Dampak:** stored XSS pada artefak HTML ekspor; injeksi CSS/`@import`; permintaan jaringan otomatis tanpa aksi pengguna (melanggar prinsip offline `RULE.md:75-77`); ekspor PDF/gambar bisa gagal karena CORS.
- **Saran:** validasi `coverImage` hanya `data:image/(png|jpeg|webp);base64,...` dengan batas ukuran saat normalisasi/impor/sinkron; escape atribut `src` dan `alt`; batasi nama font ke karakter aman CSS; tambahkan test payload kutip/HTML dan URL eksternal.

## T-03 — Token Dropbox masih disimpan di localStorage `libratamentum.v1`

- **Lokasi:** `src/lib/sync.ts:321-325,359-364`, `src/lib/store.tsx:1024-1035`, `src/lib/backup.ts:92-95`, `src/lib/tokens.ts:55-73`; test `src/lib/tokens.test.ts:62-69`, `src/lib/backup.test.ts:411-429`.
- **Bukti:** `completeOAuth()` dan `refreshTokens()` menulis `accessToken`/`refreshToken`/`tokenExpiresAt` lewat `updateSync()` ke `settings.sync`, yang dipersist ke localStorage. `cleanupLegacyDropboxStorage()` sengaja mengembalikan `false` bila `provider === "dropbox"`, dan `normalizeSync()` mempertahankan token Dropbox. Test mengunci perilaku ini.
- **Dampak:** melanggar `RULE.md:110-111` dan `:143-144` (“Token Dropbox lama tetap di IndexedDB `libratamentum-tokens`, bukan di `libratamentum.v1`”). Refresh token berumur panjang tersimpan plaintext di localStorage, mudah dibaca skrip same-origin/XSS atau ekstensi.
- **Saran:** keluarkan token dari `SyncSettings`/`libratamentum.v1`; simpan token Dropbox di IndexedDB `libratamentum-tokens` (atau backend/cookie); `cleanupLegacyDropboxStorage()` harus selalu menghapus field token apa pun provider-nya; perbarui test yang saat ini mengharapkan token dipertahankan.

## T-04 — RichEditor menimpa hasil sinkronisasi dengan teks lama

- **Lokasi:** `src/components/RichEditor.tsx:95-115,199-207`, `src/lib/store.tsx:719-730,1099-1112`, `src/lib/syncEngine.ts:611-612`.
- **Bukti:** efek sinkronisasi state lokal editor hanya bergantung pada `[chapterId]`. Saat mesin Drive menarik dan menggabungkan bab yang sedang terbuka, `body`/`spans` berubah di store tetapi `text`/`localSpans`/`textRef` di editor tetap lama. Ketikan berikutnya memakai `textRef.current` lama lalu memanggil `updateChapterBody()` sehingga menimpa hasil gabungan.
- **Dampak:** kehilangan edit dari perangkat lain atau hasil merge sinkronisasi tanpa peringatan.
- **Saran:** sinkronkan `text`/`spans` ketika prop `body`/`spans` berubah dari luar (dengan pelacakan dirty/fokus dan pemulihan caret), atau gunakan versi/ID revisi; jangan emit dari ref yang sudah basi.

## T-05 — Sinkronisasi web tanpa timeout; `busy` bisa terkunci dan error latar tertelan

- **Lokasi:** `src/lib/syncEngine.ts:124-139,367-389,588-657,791-814`, `src/lib/sync.ts:101-415`, `src/screens/Sync.tsx:258-261`.
- **Bukti:** semua `fetch()` di jalur sinkronisasi tidak memakai `AbortController`/batas waktu. `runSync()` menyetel `busy: true` dan baru melepas di `finally`; koneksi menggantung membuat `finally` tak tercapai. Jika `running` sudah ada, `runSync(true)` mengembalikan promise latar; catch hanya melaporkan error bila `userInitiated || announced || ServiceError`, sehingga `SyncError`/jaringan pada tahap awal `announced=false` ditelan. `SyncScreen` hanya menampilkan `engine.lastError` dan tombol memanggil `void syncEngineNow()` tanpa `.catch`. `stopEngine()` tidak membatalkan `running`/fetch.
- **Dampak:** melanggar `RULE.md:150-151` (“syncNow wajib selalu berakhir sukses atau gagal dengan pesan jelas, punya batas waktu, selalu melepas status sibuk”). Satu request menggantung mengunci `busy` dan menghentikan polling; setelah sync dinonaktifkan request lama tetap bisa menulis data.
- **Saran:** tambahkan timeout/`AbortController` (25 dtk per HTTP, 45 dtk total), batalkan dan abaikan hasil setelah `stopEngine`; antrekan permintaan pengguna; selalu set `lastError`/`message`; tampilkan `engine.message` di UI.

## T-06 — `importData()` menimpa seluruh setelan perangkat dan membawa rahasia dari backup

- **Lokasi:** `src/lib/store.tsx:1090-1097`, `src/lib/backup.ts:73-100`, `src/screens/Settings.tsx:417-425`.
- **Bukti:** `importData(text)` menjalankan `parseBackup(text)` lalu `saveNow(parsed); commit(parsed)`. `normalizeSync()` menyalin `provider`, `enabled`, `webdavPassword`, `githubToken`, `clientSecret`, token Dropbox, dan `lastSyncAt` langsung dari berkas. Tidak ada preservasi setelan lokal perangkat.
- **Dampak:** memulihkan cadangan diam-diam mematikan/mengganti sinkronisasi dan menghapus kredensial lokal; backup lama/manual dapat menyuntikkan token/rahasia ke localStorage. `libratamentum.syncbase` dan daftar konflik lama tidak di-reset sehingga sinkron berikutnya memakai base usang.
- **Saran:** saat impor, pertahankan `settings.sync` dan setelan perangkat (`theme`, `font`, folder cadangan, `lastDocId`); sanitasi token/rahasia; reset/perbarui syncbase dan konflik setelah impor.

## T-07 — Gagal simpan localStorage dan syncbase diabaikan, status tetap “saved”

- **Lokasi:** `src/lib/store.tsx:157-163,272-280,303-320`.
- **Bukti:** catch pada `saveNow()` tetap memanggil `setSaveStatus("saved")` dan hanya toast; `flush` saat `pagehide`/`visibilitychange` menelan error; `saveSyncBase()` menelan error kuota.
- **Dampak:** pengguna melihat status tersimpan padahal perubahan terakhir hanya di memori dan hilang saat reload. Kegagalan syncbase membuat base usang dan memicu konflik palsu pada sinkron berikutnya.
- **Saran:** jangan set `"saved"` bila `setItem` gagal; tampilkan error persisten + retry; pindahkan data besar (cover/snapshot) ke IndexedDB; simpan syncbase ringkas atau tangani error dengan benar. Tambahkan test `QuotaExceededError`.

## T-08 — `mergeReport()` melewatkan perubahan konten dengan timestamp sama

- **Lokasi:** `src/lib/backup.ts:580-585,697-727`, `src/lib/store.tsx:1108-1112`.
- **Bukti:** `changedChapters`/`changedBooks` hanya membandingkan `updatedAt` dan `deletedAt`, bukan `body`, `spans`, `title`, `order`, `volumeId`, atau daftar `volumes`. Contoh: lokal bab kosong `updatedAt=100`, remote bab terisi `updatedAt=100`; `chooseChapter()` memilih remote (bab kosong kalah), tetapi `mergeReport()` melihat timestamp sama → `changed=false`, hasil merge tidak di-commit dan `pushWithCas()` dapat mengunggah versi lokal kosong menimpa remote.
- **Dampak:** perubahan remote yang sah diabaikan dan dapat tertimpa data lama.
- **Saran:** bandingkan isi struktur (body/spans/title/order/volumeId/volumes/tags/cover/bookId/dll.), atau selalu commit bila hasil merge berbeda secara struktural.

## T-09 — Tidak ada fallback berkas per perangkat saat `If-Match` tidak didukung (web)

- **Lokasi:** `src/lib/syncEngine.ts:400-476,664-683`.
- **Bukti:** `writeRemote()` hanya menangani balasan `412`; status lain seperti `400`/`405`/`501` langsung dilempar sebagai `SyncError`. `readRemote()`/`listFileIds()` hanya mencari judul `libratamentum.json`, tidak membaca/menggabungkan `libratamentum-<deviceId>.json`.
- **Dampak:** melanggar `RULE.md:114-116`; di lingkungan yang menolak `If-Match`, sinkron gagal terus-menerus tanpa jalur cadangan.
- **Saran:** tangani 400/405/501 dengan beralih ke berkas per perangkat (seperti `DriveFile.kt` Android), gabungkan semua berkas perangkat saat membaca, tambahkan test fallback.

## T-10 — Path traversal `bookId` di Android dapat menulis/menghapus di luar folder sampul

- **Lokasi:** `android/app/src/main/java/id/gydust/app/data/CoverFiles.kt:21-25,110-120`, `data/StoreBackup.kt:96-111,259-273`, `data/StoreChapters.kt:136-146`, `data/StoreBooks.kt:126-131`.
- **Bukti:** `folder(context, bookId) = File(File(context.filesDir, "covers"), bookId)` memakai `bookId` mentah. `extractRemoteCovers()`/`fromWebBackup()` memanggil `CoverFiles.save(..., book.id, ...)` dari JSON cloud/impor; `emptyTrash()`/`purgeBook()` memanggil `deleteAll(...)` yang berakhir `deleteRecursively()`.
- **Dampak:** JSON cadangan/sinkron dengan book id `..` atau `../..` dapat menulis di luar `covers/` dan saat Sampah dikosongkan menghapus seluruh isi `filesDir` (termasuk `libratamentum.json`).
- **Saran:** validasi `bookId` saat parsing (`[A-Za-z0-9_-]{1,64}` atau UUID), tolak `..`, `/`, `\`, path absolut; normalisasi `canonicalFile` dan pastikan berada di bawah `covers/` sebelum save/read/delete; jangan pakai `bookId` mentah untuk path.

## T-11 — Android: beberapa berkas cloud + `syncBase` per berkas menyebabkan rollback data

- **Lokasi:** `android/app/src/main/java/id/gydust/app/sync/DriveFile.kt:66-75,174-213,219-220`, `sync/SyncEngine.kt:154-173`, `data/StoreBackup.kt:417-433`.
- **Bukti:** `readAll()` mengembalikan semua `libratamentum.json` dan `libratamentum-*.json` tanpa deduplikasi. `pullFiles()`/`pushWithCas()` memanggil `applySyncJson(file.text)` untuk setiap berkas; `applySyncJson()` membaca `readSyncBase()` lalu menulis `writeSyncBase(remote)` setelah tiap berkas.
- **Dampak:** bila ada salinan kembar atau beberapa berkas perangkat, berkas kedua (lebih lama) dibandingkan dengan base = berkas pertama (lebih baru). Karena lokal == base dan remote berbeda, aturan “hanya satu sisi berubah” memilih berkas lama dan menimpa suntingan baru.
- **Saran:** deduplikasi berkas kanonik per judul dengan memilih `modifiedDate` terbaru; gabungkan semua berkas perangkat dengan satu base tetap (dibaca sekali); tulis `syncBase` sekali setelah batch selesai, bukan per berkas.

## T-12 — Android: race `SyncEngine`, antrean pending bocor, dan disconnect tidak membatalkan sync

- **Lokasi:** `android/app/src/main/java/id/gydust/app/sync/SyncEngine.kt:41-53,86-99,127-152`, `sync/SyncManager.kt:92-118,160-171,472-499`, `data/GydustStore.kt:147-154,166-173,305-317`, `data/StoreBackup.kt:206-228,407-411,539-543`.
- **Bukti:** `state` tidak `@Volatile`/tidak dilindungi lock; `syncNow()` hanya memegang `syncLock` saat cek/set `busy` lalu melepasnya sebelum jaringan; `pollOnce()` mengecek `busy` tanpa lock dan tidak menyetel `busy`. Di akhir `syncNow()`: `changedMeanwhile = localRevision != revisionAtStart`, lalu `store.remove(KEY_PENDING)` terpisah — suntingan di antara keduanya dapat kehilangan flag pending. `disconnect()` menyetel `engine = null` tanpa membatalkan job. `notifyLocalChange()` langsung return bila sync nonaktif/provider bukan DRIVE; `importJson()`, `adoptState()`, `resetAll()` tidak memanggil `onLocalChange`; `pollOnce()` hanya push bila `state.pending`.
- **Dampak:** `pollOnce` dan `syncNow` bisa berjalan bersamaan; suntingan lokal bisa hilang dari antrean; impor/reset/hasil merge tidak pernah diunggah; sync yang berjalan tetap mengunggah data setelah akun diputus.
- **Saran:** serialkan seluruh `syncNow`/`pollOnce` dengan satu `Mutex`; lindungi state dengan lock/`StateFlow.update`; gunakan `AtomicLong` dan hapus `pending` secara atomik hanya bila revisi tidak berubah; batalkan job pada `disconnect()`; tandai pending lewat satu helper untuk semua jalur mutasi termasuk `importJson`/`adoptState`/`resetAll` dan hasil merge polling.

## T-13 — Android: kredensial penyedia lama disimpan plaintext dan ditampilkan tanpa masking

- **Lokasi:** `android/app/src/main/java/id/gydust/app/data/Models.kt:120-158`, `data/StoreSettings.kt:22-24`, `sync/SyncManager.kt:333-343,622-648`, `ui/screens/SyncScreen.kt:445-449,484-488,507-511`, `ui/components/TextFields.kt:36-42`.
- **Bukti:** hanya token Google yang memakai `TokenStore` AES-GCM/Keystore (`TokenStore.kt:50-102`). Token Dropbox (`accessToken`, `refreshToken`), `clientSecret`, `githubToken`, `webdavPassword` tersimpan di `SyncSettings` (file JSON lokal) dan ditampilkan apa adanya di `GydustTextField` tanpa `PasswordVisualTransformation`.
- **Dampak:** kebocoran kredensial lewat backup perangkat/akses file atau orang yang melihat layar; token Dropbox tidak mendapat perlindungan Keystore seperti token Google.
- **Saran:** perluas `TokenVault`/Keystore untuk semua token/secret, minimal `EncryptedSharedPreferences`; tambahkan masking/password field di UI. (`sanitizeForExport` sudah menghapus kredensial dari ekspor JSON — pertahankan.)

## T-14 — ReDoS/kuadratik di parser inline Markdown

- **Lokasi:** `src/lib/import/markdown.ts:72-88`.
- **Bukti:** untuk setiap karakter `[`, kode menjalankan `/^\[([^\]]*)\]\([^)]*\)/.exec(source.slice(i))` (dan varian `![`). Jika tidak ada `]`, `[^\]]*` memindai sisa string; diulang untuk setiap `[` → O(n²). Batas impor teks 10 MB (`types.ts:25`) memberi ruang input masif; `parseMarkdownInline` dipanggil untuk tiap baris/blok.
- **Dampak:** berkas Markdown berisi ribuan `[` tanpa penutup membuat parser menggantung CPU browser (UI tidak responsif).
- **Saran:** ganti regex slice-per-karakter dengan pemindaian linear memakai `indexOf("]", i + 1)` dan `indexOf(")", close)`; majukan indeks melewati link valid; batasi panjang scan per baris.

## T-15 — Round-trip Markdown saat ekspor merusak teks literal

- **Lokasi:** `src/lib/richtext.ts:461-495`, `src/lib/blocks.ts:36-117`, `src/lib/export.ts:175-176,227,233-253`, `src/lib/docx.ts:124-125`, `src/lib/epub.ts:148-149`, `src/lib/canvas.ts:342`.
- **Bukti:** `richToMarkdown()` menulis body apa adanya tanpa escape karakter Markdown, lalu semua ekspor mem-parse ulang dengan `parseBlocks`/`inlineRuns`. Body berisi literal `*`, `**`, backtick, baris `# ...`, `- ...`, atau `---` berubah menjadi gaya/heading/bullet/rule; impor Markdown yang meng-escape `\*` menghasilkan body berisi `*`, lalu ekspor berikutnya salah menafsirkannya.
- **Dampak:** korupsi isi naskah pada ekspor PDF/DOCX/EPUB/HTML/gambar/teks polos/Markdown.
- **Saran:** escape karakter meta Markdown khusus (`\`, `*`, `_`, backtick, serta prefix baris `#`, `>`, `-`, `+`, `1.`) di `richToMarkdown`, atau bangun `Block`/`Run` langsung dari `body` + `spans` tanpa serialisasi Markdown; tambahkan test round-trip.

## T-16 — Paket font: jaringan otomatis saat layar dibuka dan verifikasi integritas bisa dilewati (web + Android)

- **Lokasi web:** `src/screens/FontPacks.tsx:39-59,125-128`, `src/lib/fonts.ts:188-212,227,238-246,343-345,421-430`.
- **Lokasi Android:** `android/app/src/main/java/id/gydust/app/ui/screens/FontPacksScreen.kt:100-121,152`, `export/FontPacks.kt:54,66-70,97-105,126-143,152-174`.
- **Bukti:** `useEffect`/`LaunchedEffect(Unit)` memanggil `load()` → `fetch(CATALOG_URL)` saat layar dibuka; setiap preview web juga memuat `fontpacks/<key>-preview.ttf` lewat `FontFace` tanpa aksi pengguna. Verifikasi SHA-256 bersyarat: bila `sha256` kosong, paket langsung diterima. `readZip`/`FontPacks.entries()` tanpa batas dekompresi; `fetch(address)` menerima URL apa pun dari katalog.
- **Dampak:** melanggar prinsip offline/pemicu pengguna `RULE.md:67-77` dan teks UI “Internet hanya dipakai saat kamu menekan Unduh”; integritas paket bisa dilewati; ZIP bomb dapat OOM; URL katalog dapat mengarah ke host lain.
- **Saran:** muat katalog/pratinjau hanya setelah aksi eksplisit pengguna atau pakai salinan lokal; wajibkan `sha256` 64 heksadesimal dan selalu cocok; batasi entri/ukuran dekompresi; izinkan hanya `https://` ke host rilis yang diharapkan.

## T-17 — Jaringan otomatis saat sync nonaktif dan pemilihan provider memaksa `enabled: true`

- **Lokasi web:** `src/screens/Sync.tsx:119-127,170-181`, `src/lib/syncEngine.ts:323-331,124-138`, `src/App.tsx:159-166`.
- **Lokasi Android:** `android/app/src/main/java/id/gydust/app/data/Models.kt:132-138`, `ui/screens/SyncScreen.kt:380-400,736-748`, `sync/SyncManager.kt:121-141,173-185,436-446`.
- **Bukti:** efek mount `Sync.tsx` memanggil `isGoogleConnected()` tanpa memeriksa `settings.sync.enabled`/provider, memicu `POST /api/auth/refresh` walau sync mati. `selectProvider()` langsung menyetel `enabled: key !== "off"`; di Android, memilih provider lama mengubah `enabled = option != OFF` tanpa sakelar, dan login Google langsung `enabled = true` + polling tiap 8 detik. Default `uploadOnClose`/`mergeOnOpen` Android adalah `true`.
- **Dampak:** melanggar `RULE.md:72-77` (offline default, jaringan hanya dipicu pengguna) dan menambah pemakaian jaringan/baterai.
- **Saran:** panggil `isGoogleConnected()` hanya bila sync Drive aktif atau setelah aksi eksplisit; jangan ubah `enabled` saat memilih provider; sediakan sakelar aktif terpisah dan mulai mesin/polling hanya setelah pengguna menyalakannya; set default `uploadOnClose`/`mergeOnOpen = false`.

## T-18 — Impor PDF tidak bisa dibatalkan dan tanpa batas halaman

- **Lokasi:** `src/lib/import/index.ts:73`, `src/lib/import/pdf.ts:106-157,176-208`.
- **Bukti:** `ReadImportOptions.signal` diteruskan ke OCR tetapi tidak ke `readPdfBytes`; `PdfReadOptions` tidak punya `signal`. Loop `for (number=1; number<=doc.numPages; number++)` memproses semua halaman, menyimpan semua string di `pages`, dan `assertTextBudget` baru berjalan di `makeDraft` setelah seluruh PDF selesai. `loadingTask.destroy()` hanya di `finally`.
- **Dampak:** PDF banyak halaman/teks sangat panjang menghabiskan CPU/memori; pembatalan di `ImportSheet` hanya mengubah UI; parsing tetap berjalan dan terus memanggil `onProgress`.
- **Saran:** tambahkan `signal` ke `PdfReadOptions`; listener abort memanggil `loadingTask.destroy()`; cek `signal.aborted` tiap halaman; batasi jumlah halaman; akumulasi panjang teks per halaman dan lempar `ImportError` segera saat melewati `IMPORT_LIMITS.textChars`.

## T-19 — Android: batas waktu `syncNow` 45 detik tidak ditegakkan; tiap HTTP bisa ~50 detik

- **Lokasi:** `android/app/src/main/java/id/gydust/app/sync/Net.kt:28,43-47`, `sync/SyncEngine.kt:93-96,120-124,154-173`, `sync/DriveFile.kt:66-75`.
- **Bukti:** `TIMEOUT_MS = 25_000` diset sebagai `connectTimeout` dan `readTimeout` terpisah, sehingga satu panggilan bisa ~50 detik. `checkDeadline()` hanya dicek sebelum/sesudah `readAll()`/write; `readAll()` mengunduh semua berkas satu per satu dan `pollOnce()` tanpa deadline.
- **Dampak:** melanggar `RULE.md:150-151`; status sibuk bisa bertahan jauh lebih lama dari 45 detik.
- **Saran:** gunakan satu deadline absolut (`withTimeout`/sisa waktu) dan teruskan ke setiap `Net.call`; set total call timeout (bukan connect+read 25 dtk terpisah); cek deadline di dalam loop `readAll()`/`pushWithCas()`.

## T-20 — Web memakai `prompt=consent`, bertentangan dengan `RULE.md`

- **Lokasi:** `src/lib/syncEngine.ts:175-185` (baris 181), test `src/lib/syncEngine.test.ts:230`, acuan `RULE.md:97-98`.
- **Bukti:** `beginGoogleLogin()` menyusun `prompt: "consent"`; RULE mewajibkan `prompt=select_account`, bukan `consent`. Test justru meng-assert `"consent"`.
- **Dampak:** pengguna yang sudah memberi izin bisa dipaksa melewati layar persetujuan ulang setiap login; kepatuhan aturan rusak dan test mengunci perilaku salah.
- **Saran:** ganti ke `prompt: "select_account"`, perbarui test, verifikasi alur refresh token setelah logout/re-login.

## T-21 — Android: “Putuskan akun” tidak mencabut token Google dan tidak selalu membersihkan SharedPreferences

- **Lokasi:** `android/app/src/main/java/id/gydust/app/sync/SyncManager.kt:472-499`, `sync/TokenStore.kt:104-115`, acuan `RULE.md:113,145`.
- **Bukti:** `revokeGoogleToken()` ada tetapi tidak pernah dipanggil. `disconnect()` hanya `vault.clear()`, `prefsStore?.clear()`, `deviceId = ""`; bila `prefsStore` belum diinisialisasi, SharedPreferences `libratamentum-drive` (etag/pending/deviceId) tersisa.
- **Dampak:** refresh token tetap valid di Google setelah pengguna mengira akun diputus; sisa etag/pending/deviceId memengaruhi sesi akun berikutnya. `RULE.md:113` mewajibkan revoke, sedangkan `:145` hanya untuk sesi web — aturan perlu diselaraskan.
- **Saran:** tetapkan kebijakan sesuai RULE; bila revoke diwajibkan, panggil `revokeGoogleToken` dengan token dari vault sebelum `vault.clear()` (token di body POST, bukan query string); selalu buat `PrefsStore(appContext, "libratamentum-drive").clear()` dan pertimbangkan hapus `libratamentum-syncbase.json`.

## T-22 — Android: WebDAV menerima `http://` dan redirect otomatis pada endpoint ber-kredensial

- **Lokasi:** `android/app/src/main/java/id/gydust/app/sync/Providers.kt:76-80,84-106`, `sync/Net.kt:43-50`, `sync/OAuth.kt:322-327,351-356`, `AndroidManifest.xml:15`.
- **Bukti:** `WebDavFile` mengizinkan `http://` dan mengirim `Authorization: Basic ...`; `Net.call` menyetel `instanceFollowRedirects = true` untuk semua panggilan termasuk exchange/refresh token OAuth (body berisi `client_secret`/`refresh_token`).
- **Dampak:** kredensial WebDAV dapat terkirim tanpa TLS; redirect lintas host pada endpoint ber-kredensial berisiko meneruskan header/body sensitif ke host lain.
- **Saran:** tolak `http://` di `WebDavFile` (wajib `https://`); nonaktifkan redirect otomatis untuk endpoint token/API ber-kredensial atau tangani redirect manual hanya same-origin/https; tambahkan `res/xml/network_security_config.xml` eksplisit `cleartextTrafficPermitted="false"`.

---

# Sedang

## S-01 — Ekspor DOCX menghilangkan judul/penulis untuk buku bersampul gradien

- **Lokasi:** `src/lib/docx.ts:77,89-106`, `src/lib/export.ts:79-87`.
- **Bukti:** `documentForBook` selalu mengisi `cover` (walau `coverImage` kosong). `buildDocx` hanya menyisipkan gambar jika `doc.cover?.image` ada, tetapi header judul/penulis hanya dibuat jika `if (!doc.cover)` — untuk buku bersampul bawaan tidak ada sampul, judul, maupun penulis. Jika hanya satu bab yang judulnya sama dengan judul buku, judul bab juga dihilangkan (`docx.ts:110-120`).
- **Dampak:** data penting hilang di DOCX hasil ekspor buku bersampul gradien.
- **Saran:** ubah kondisi header menjadi `if (!image)` atau render sampul gradien/teks judul untuk DOCX.

## S-02 — `paginateFlow` tidak memecah blok raksasa di awal halaman; konten terpotong saat ekspor

- **Lokasi:** `src/lib/canvas.ts:401-433`, `src/lib/export.ts:285-295`.
- **Bukti:** logika pemecahan `if (height > pageHeight && block.lines.length > 1)` berada di dalam `if (current.length > 0 && used + height > pageHeight)`. Jika blok besar datang saat `current.length === 0`, blok langsung dimasukkan utuh. `buildFlow` membungkus satu baris panjang menjadi banyak `lines` dalam satu blok (`blocks.ts:90-116` + `wrapRuns`).
- **Dampak:** bagian bawah teks terpotong/hilang tanpa peringatan pada PDF dan PNG (kanvas tinggi tetap, `pdf.ts:149-163`; gambar dipotong di `IMG_MAX_PAGE=9000`, `export.ts:294`).
- **Saran:** tangani blok `height > pageHeight` sebelum push, terlepas dari `current.length`; pecah per baris; uji paragraf panjang tanpa newline.

## S-03 — OCR multi-gambar: batas total byte hilang, memori 30×20 MB, abort pasca-recognize terlewat

- **Lokasi:** `src/lib/import/ocr.ts:157-195`, `src/components/ImportSheet.tsx:110-125`.
- **Bukti:** `readImageList` tidak memeriksa ukuran per gambar/total; `ImportSheet` hanya cek tiap berkas ≤20 MB lalu memuat semua paralel dengan `Promise.all(files.map(file => file.arrayBuffer()))` (hingga 600 MB). Setelah `await recognize(...)` gambar terakhir, tidak ada cek `options.signal?.aborted` sebelum `pages.push` dan `buildOcrDraft`.
- **Dampak:** OOM pada perangkat mobile untuk banyak gambar besar; impor yang dibatalkan saat halaman terakhir masih mengembalikan draf seolah berhasil.
- **Saran:** terapkan batas byte per gambar/total di `readImageList`, baca berkas satu per satu di UI, cek `signal.aborted` sebelum/sesudah setiap `await recognize`, pakai `IMPORT_LIMITS.ocrPages` alih-alih literal `30`.

## S-04 — Sampul dari ZIP diubah menjadi data URL tanpa batas ukuran/dimensi

- **Lokasi:** `src/lib/import/package.ts:37-49`, `src/lib/import/docx.ts:224-232`, `src/lib/import/epub.ts:122-131`, `src/lib/covers.ts:23-49`.
- **Bukti:** `coverDataUrl` menerima seluruh byte entri sampul sampai batas dekompresi paket (200 MB) lalu membuat base64 via `String.fromCharCode` + `btoa`, tanpa cek ukuran/dimensi/magic. `jpegFromDataUrl` untuk DOCX dipanggil tanpa `maxWidth` (`docx.ts:77`).
- **Dampak:** lonjakan memori/storage quota, freeze saat impor atau ekspor DOCX/EPUB/PDF.
- **Saran:** batasi byte sampul (3–5 MB), validasi MIME dan magic bytes, batasi dimensi/piksel sebelum decode, downscale konsisten (mis. `maxWidth` 1200), tolak sampul gagal.

## S-05 — Deteksi DRM EPUB salah menolak font-obfuscation dan bisa lolos untuk enkripsi parsial

- **Lokasi:** `src/lib/import/epub.ts:65-70`.
- **Bukti:** pengecekan hanya regex `/EncryptedData/i && /CipherReference/i` pada `META-INF/encryption.xml`. EPUB valid dengan obfuscation font standar IDPF/Adobe memakai elemen itu dengan `Algorithm="http://www.idpf.org/2008/embedding"`, sehingga ditolak. Sebaliknya `EncryptedData` tanpa `CipherReference` lolos.
- **Dampak:** banyak EPUB sah gagal diimpor; konten terenkripsi bisa diimpor sebagai sampah.
- **Saran:** parse XML `encryption.xml`, periksa `EncryptionMethod/@Algorithm` dan `CipherReference/@URI`; izinkan algoritma obfuscation font dikenal, tolak hanya bila resource spine/konten terenkripsi.

## S-06 — Penanganan encoding teks/XML tidak konsisten

- **Lokasi:** `src/lib/import/text.ts:10-27`, `src/lib/import/docx.ts:13,169,176`, `src/lib/import/epub.ts:13,153,159`.
- **Bukti:** saat UTF-8 dengan BOM gagal decode ketat, fallback `windows-1252` memakai `bytes` asli termasuk BOM (`text.ts:25`), hasil diawali `ï»¿`. Satu byte tidak valid membuat seluruh berkas UTF-8 jatuh ke windows-1252 dan merusak multibyte lain. DOCX/EPUB memakai `TextDecoder()` default UTF-8 untuk semua XML/XHTML, mengabaikan BOM UTF-16 atau deklarasi encoding.
- **Dampak:** mojibake/karakter pengganti pada naskah lama atau EPUB/DOCX non-UTF-8; rusak permanen setelah disimpan.
- **Saran:** fallback windows-1252 memakai `withoutBom`; deteksi BOM UTF-16/UTF-8 dan baca deklarasi `encoding="..."`; gunakan helper decode yang sama untuk TXT/DOCX/EPUB; tambah test BOM, byte invalid, UTF-16.

## S-07 — Paket font: verifikasi SHA bisa dilewati dan pembacaan file/stream tidak selalu dibatasi

- **Lokasi:** `src/lib/fonts.ts:147-163,227,238-246,343-345`.
- **Bukti:** `if (pack.sha256 && ...)` melewati verifikasi bila `sha256` kosong; `bytesOf` branch tanpa `response.body` langsung `response.arrayBuffer()` tanpa cek `MAX_BYTES`; saat streaming melewati batas, `reader.cancel()` tidak dipanggil; `importCustomFont` menjalankan `await file.arrayBuffer()` sebelum cek ukuran.
- **Dampak:** paket tanpa hash diterima tanpa integritas; file/response besar memicu lonjakan memori.
- **Saran:** wajibkan `sha256` hex 64 karakter dan gagal bila kosong; cek `file.size` sebelum `arrayBuffer()`; terapkan `MAX_BYTES` di kedua jalur response dan `cancel()` reader; gunakan batas entri/ukuran ZIP yang sama.

## S-08 — Hash URL dengan percent-encoding rusak membuat aplikasi crash

- **Lokasi:** `src/lib/router.ts:18-50,75-85,102-125`.
- **Bukti:** `parseRoute()` memanggil `decodeURIComponent(id)` tanpa try/catch (baris 30, 32, 34). Dipanggil di initializer `useState` dan listener `hashchange`. Hash seperti `#/tulis/%E0%A4%A` melempar `URIError` → layar blank tanpa error boundary. `navigate()`/`routeUrl()` juga tidak meng-encode path/query.
- **Dampak:** tautan/bookmark rusak atau URL yang diedit pengguna membuat seluruh aplikasi gagal dimuat alih-alih `notfound`; karakter khusus dapat memotong rute.
- **Saran:** bungkus decode dengan helper fallback aman (atau `notfound`), encode segmen/query di `navigate()`, tangani `popstate`, tambah test malformed encoding.

## S-09 — ID snapshot konflik dapat bertabrakan dan menghilangkan versi kalah

- **Lokasi:** `src/lib/backup.ts:453-474,632-643`, `src/lib/store.tsx:1121-1123`.
- **Bukti:** ID snapshot konflik deterministik `konflik-${chapterId}-${loser.updatedAt}`. `mergeSnapshots()` hanya menambahkan snapshot bila ID belum ada; daftar konflik di store dideduplikasi berdasarkan ID. Konflik lain dengan timestamp loser sama tetapi isi berbeda dibuang diam-diam.
- **Dampak:** versi kalah tidak tersimpan di riwayat konflik.
- **Saran:** gunakan ID unik (uid/acak) atau sertakan hash isi loser; bila ID sama tetapi isi berbeda, buat ID baru; tambah test konflik beruntun dengan timestamp sama.

## S-10 — Modal bertumpuk memakai ID duplikat, Escape menutup semua dialog, fokus tidak dipulihkan

- **Lokasi:** `src/components/Modal.tsx:37-69,84-85,91-95`, `src/components/ExportSheet.tsx:207-209,407-409,428-430`.
- **Bukti:** `Modal` memakai `id="modal-title"`/`id="modal-description"` tetap; `ExportSheet` merender Modal utama sekaligus Modal tip/help; semua Modal memasang listener `keydown` di `document`, sehingga Escape memanggil `onClose()` semua lapisan. Efek cleanup tidak menyimpan/mengembalikan `document.activeElement`.
- **Dampak:** `aria-labelledby` menunjuk judul salah, screen reader bingung, Escape menutup sheet induk saat hanya menutup tip, fokus hilang.
- **Saran:** gunakan `useId()` untuk ID unik, kelola stack modal agar hanya dialog teratas menangani Escape/focus trap, pulihkan fokus ke pemicu, pertimbangkan `inert` pada latar.

## S-11 — Cadangan otomatis web tidak pernah jalan saat sync aktif & listener izin bocor

- **Lokasi:** `src/App.tsx:46-50,237-267`, `src/lib/syncEngine.ts:743-747`, `src/lib/store.tsx:1024-1035`.
- **Bukti:** `backupKey()` memakai `exportJson()` yang menyertakan `settings.sync.lastSyncAt`. `pollOnce()` memperbarui `lastSyncAt` setiap poll (~8 detik) via `updateSync`, sehingga `data` berubah dan efek auto-backup membersihkan timer 30 detik lalu memulai ulang. Saat izin folder hilang, `window.addEventListener("click", ..., { once: true })` di baris 248 tidak disimpan/dibersihkan dan callback tidak memeriksa ulang `autoBackup`/`backupFolder`.
- **Dampak:** auto-backup tertunda terus selama Drive sync aktif; setelah auto-backup dimatikan, klik berikutnya masih bisa menulis cadangan.
- **Saran:** keluarkan status sinkronisasi (`lastSyncAt`, `lastError`, dll.) dari `backupKey` dan/atau jangan persist `lastSyncAt` setiap poll; simpan referensi listener klik di ref, hapus saat cleanup/nonaktif, cek ulang setelan di handler.

## S-12 — Setiap ketikan meng-clone seluruh pustaka dan merender ulang seluruh overlay baris

- **Lokasi:** `src/lib/store.tsx:283-286,719-730`, `src/components/RichEditor.tsx:199-207,230-273`.
- **Bukti:** `updateChapterBody()` dipanggil setiap `onChange` dan menjalankan `cloneData()` yang menyalin semua buku, bab, snapshot, spans, dan array lain; `commit()` memperbarui context sehingga semua konsumen re-render. `RichEditor` membuat ulang seluruh baris overlay (`lines.map()`) setiap ketikan.
- **Dampak:** naskah panjang atau banyak snapshot membuat ketikan lag dan konsumsi CPU/memori naik.
- **Saran:** update copy-on-write hanya pada bab/buku/hari terkait; debounce/throttle teks ke store (flush saat blur/unmount); kurangi kerja overlay (render baris terlihat saja atau memo per baris).

## S-13 — Cookie sesi API tidak memiliki kedaluwarsa yang ditegakkan server

- **Lokasi:** `api/_lib/session.ts:7,52-62,65-96`, `api/auth/refresh.ts:72-95`.
- **Bukti:** payload terenkripsi hanya berisi refresh token; `Max-Age=2592000` hanya ditegakkan peramban. Tidak ada `iat`/`exp` di ciphertext yang divalidasi saat dekripsi.
- **Dampak:** cookie yang pernah bocor/disalin dapat di-replay ke `/api/auth/refresh` melewati 30 hari selama refresh token Google masih valid; tidak bisa diinvalidasi server-side.
- **Saran:** format `v2` dengan payload `{ refreshToken, issuedAt, expiresAt }` (atau AAD versi + masa berlaku), tolak dekripsi bila kedaluwarsa; pertimbangkan rotasi kunci (`kid`).

## S-14 — Race condition rotasi refresh token dan logout (API)

- **Lokasi:** `api/auth/refresh.ts:72-105`.
- **Bukti:** dua permintaan refresh bersamaan membaca cookie lama yang sama. Bila Google memutar refresh token, respons A menyimpan token baru lewat `Set-Cookie`, respons B mendapat `invalid_grant` lalu `expired(request)` mengirim `Max-Age=0` — menghapus cookie baru. Refresh yang selesai setelah `/api/auth/logout` juga dapat menulis ulang cookie sesi.
- **Dampak:** logout tidak stabil, sesi hilang acak, token rotasi hilang.
- **Saran:** serialisasi refresh lintas-tab di klien (Web Locks/BroadcastChannel/localStorage lease) dan batalkan refresh saat logout; di backend jangan langsung menghapus cookie pada `invalid_grant` bila ada indikasi rotasi bersamaan; pertimbangkan `sid`/versi sesi di cookie.

## S-15 — Panggilan endpoint token Google tanpa timeout

- **Lokasi:** `api/_lib/google.ts:27-40`.
- **Bukti:** `fetch(GOOGLE_TOKEN_ENDPOINT, ...)` tanpa `signal`/`AbortSignal.timeout`. `RULE.md:150-151` menyebut tiap panggilan HTTP 25 detik.
- **Dampak:** bila Google lambat/hang, fungsi serverless menggantung sampai timeout platform (504 tanpa pesan jelas).
- **Saran:** tambahkan `signal: AbortSignal.timeout(25_000)`, petakan `TimeoutError`/`AbortError` ke `GoogleUnavailableError` (502) dengan pesan ramah; tambah test.

## S-16 — Validasi `redirectUri`, `code`, dan `codeVerifier` terlalu lemah

- **Lokasi:** `api/auth/token.ts:76-87`.
- **Bukti:** validasi hanya `new URL(redirectUri)` dan regex `/^https?:$/`, sehingga menerima `http://` tanpa TLS, origin/path/query sembarang, bahkan `https://user:pass@host`. Tidak ada batas panjang/format untuk `code` dan `codeVerifier` (PKCE seharusnya 43–128 karakter base64url).
- **Dampak:** tidak ada open redirect langsung karena Google mencocokkan `redirect_uri` terdaftar, tetapi backend tidak dibatasi ke origin aplikasi, membolehkan downgrade HTTP di produksi, dan membuka input tak terbatas.
- **Saran:** bandingkan `redirectUri` dengan origin + pathname aplikasi dari `request.url` atau allowlist env; wajib HTTPS kecuali localhost pengembangan; tolak user/password dan query/hash tak terduga; validasi `codeVerifier` base64url 43–128 dan batasi panjang `code`/`redirectUri`.

## S-17 — Body JSON `null` menyebabkan TypeError tak tertangkap (500)

- **Lokasi:** `api/auth/token.ts:70-80`.
- **Bukti:** `await request.json()` untuk body `null` berhasil dan menghasilkan `payload = null`; akses `payload.code` di baris 76 berada di luar `try/catch` sehingga melempar `TypeError` → 500, bukan 400 `invalid_request`.
- **Dampak:** input JSON valid non-objek memicu error runtime tak terkendali dan log error platform.
- **Saran:** cek `typeof payload === "object" && payload !== null && !Array.isArray(payload)`; bungkus parsing + ekstraksi field; tambah test `null`, array, string, angka, body kosong.

## S-18 — Tidak ada pembatasan laju pada endpoint autentikasi

- **Lokasi:** `api/auth/token.ts:39-110`, `api/auth/refresh.ts:41-95`.
- **Bukti:** kedua endpoint POST publik tanpa autentikasi/rate limit; setiap request memicu panggilan ke Google memakai `client_secret` server; `/api/auth/refresh` dapat dipanggil berulang dengan cookie acak/rusak.
- **Dampak:** penyalahgunaan kuota Google OAuth, potensi DoS biaya/kuota.
- **Saran:** terapkan rate limit per IP/sesi (Vercel Firewall/WAF atau edge), tolak cookie tidak valid sebelum memanggil Google, batasi ukuran body request.

## S-19 — Tidak ada proxy `/api` di Vite untuk pengembangan lokal

- **Lokasi:** `vite.config.ts:8-16`, `src/lib/syncEngine.ts:33-35,124-133`, `.env.example:1-5`.
- **Bukti:** klien memanggil path relatif `/api/auth/token`, `/api/auth/refresh`, `/api/auth/logout`, tetapi `vite.config.ts` tidak punya `server.proxy` dan tidak ada skrip yang menjalankan fungsi `api/` saat `npm run dev`/`preview`.
- **Dampak:** alur login/sesi Google tidak dapat diuji di dev lokal; request `/api/auth/*` ditangani Vite (404/HTML) sehingga muncul error “Balasan server sesi tidak valid” atau gagal jaringan.
- **Saran:** tambahkan `server.proxy` dan `preview.proxy` untuk `/api` ke server lokal (`vercel dev`/adapter Node) beserta skrip npm, atau plugin Vite yang memanggil handler `api/`; dokumentasikan di README/.env.example.

## S-20 — Android: deep link `libratamentum://oauth/*` diekspor tanpa validasi path; dapat membatalkan login

- **Lokasi:** `android/app/src/main/AndroidManifest.xml:29-34`, `MainActivity.kt:52-57`, `sync/SyncManager.kt:121-125,355-361`.
- **Bukti:** intent filter hanya membatasi `scheme=libratamentum` dan `host=oauth` tanpa path. `MainActivity.onStart()` memanggil `SyncManager.onForeground()` yang selalu `cancelGoogleLoginIfWaiting()`; `MainActivity` tidak memeriksa data intent.
- **Dampak:** aplikasi/tautan lain dapat memicu `libratamentum://oauth/apa-saja` untuk membawa aplikasi ke depan dan membatalkan login Google yang sedang menunggu (DoS ringan).
- **Saran:** batasi intent filter ke path `/done`, verifikasi `intent.data` di `MainActivity`/`onNewIntent`, jangan panggil `cancelGoogleLoginIfWaiting()` untuk deep link tidak valid/eksternal.

## S-21 — Android: `sameSyncContent()` menyimpan ulang sampul sebelum membandingkan isi

- **Lokasi:** `android/app/src/main/java/id/gydust/app/data/StoreBackup.kt:96-111,497-501`, `data/CoverFiles.kt:28-57`.
- **Bukti:** `sameSyncContent()` memanggil `extractRemoteCovers()` yang menyimpan ulang sampul base64 melalui `CoverFiles.save()` (re-encode JPEG + nama acak) sebelum membandingkan `syncSignature`.
- **Dampak:** data sama bisa dianggap berbeda, memicu unggahan ulang dan menumpuk berkas sampul yatim di `covers/`.
- **Saran:** bandingkan sampul tanpa menulis ulang; normalisasi/hash isi sampul sebelum menyimpan; bersihkan berkas yatim.

## S-22 — Android: `bookId`/impor & kredensial — lihat juga T-10, T-13; ringkasan lain

- **Lokasi:** `android/app/src/main/java/id/gydust/app/data/StoreBackup.kt:96-111,259-273`, `sync/SyncManager.kt:472-499`.
- **Bukti:** lihat T-10 (path traversal) dan T-11/T-12 (sinkronisasi). Temuan ini dicatat sebagai pengingat bahwa validasi `bookId` dan pembersihan state harus dilakukan di lapisan data, bukan hanya UI.
- **Saran:** terapkan validasi terpusat di parser JSON/sinkron.

---

# Rendah & Infrastruktur

## R-01 — `.env` dan `.env.*` tidak di-ignore

- **Lokasi:** `.gitignore:1-13`, `.env.example:1-13`.
- **Bukti:** `.gitignore` hanya memuat `*.local`; tidak ada `.env`, `.env.*`, atau `!.env.example`. Vite membaca berkas `.env`.
- **Dampak:** developer berisiko meng-commit `GYDUST_SESSION_SECRET`/`GOOGLE_CLIENT_SECRET` nyata.
- **Saran:** tambahkan `.env`, `.env.*`, `!.env.example`; pastikan `keystore.properties` tetap ter-ignore.

## R-02 — CI tidak menjalankan typecheck/test/build web dan API

- **Lokasi:** `.github/workflows/android.yml:3-8,203`.
- **Bukti:** hanya ada satu workflow; trigger hanya `push` ke `main` path `android/**` atau workflow itu sendiri, tanpa `pull_request`; hanya Gradle `:app:testReleaseUnitTest` yang dijalankan. `npm run typecheck`, `npm test` (149 test), dan `npm run build` tidak pernah dijalankan CI.
- **Dampak:** regresi backend OAuth, mesin sinkronisasi, impor, atau error tipe lolos ke deployment.
- **Saran:** tambahkan workflow `ci.yml` untuk `push` dan `pull_request` pada path `src/**`, `api/**`, `package*.json`, `vite.config.ts`, `tsconfig.json`, `index.html`; jalankan `npm ci`, `npm run typecheck`, `npm test`, `npm run build` (Node versi tetap).

## R-03 — TypeScript 7.0.2 tidak mendukung Termux/Android; typecheck & build gagal lokal

- **Lokasi:** `package.json:9-10,28`.
- **Bukti:** `Error: Unable to resolve @typescript/typescript-android-arm64` di `node_modules/typescript/lib/getExePath.js:53`; daftar `optionalDependencies` `typescript@7.0.2` tidak memuat target Android. `build` diawali `tsc --noEmit`.
- **Dampak:** typecheck lokal dan `npm run build` tidak bisa dijalankan di lingkungan ini; Vitest hanya transpile tanpa typecheck dan CI tidak menjalankan typecheck, sehingga error tipe bisa tak terdeteksi.
- **Saran:** pin TypeScript ke 5.x berbasis JS (atau sediakan environment didukung), tambahkan typecheck di CI Linux, dokumentasikan prasyarat di README.

## R-04 — Respons 503 membocorkan detail konfigurasi internal

- **Lokasi:** `api/auth/token.ts:54-66`, `api/auth/refresh.ts:56-67`, `api/_lib/session.ts:32-44`.
- **Bukti:** `errorResponse(503, ..., error.message)` meneruskan pesan `SessionConfigError` mentah ke klien: menyebut nama env `GYDUST_SESSION_SECRET`, format 32 byte base64, dan Vercel.
- **Dampak:** information disclosure untuk pengguna tak terautentikasi; memudahkan pemetaan deployment. Tidak membocorkan nilai secret.
- **Saran:** kirim pesan generik ke klien; simpan detail hanya di `console.error`; sanitasi `error_description` Google yang perlu diteruskan.

## R-05 — Pemeriksaan origin mengizinkan request tanpa header `Origin`

- **Lokasi:** `api/_lib/http.ts:36-45`.
- **Bukti:** `if (!origin) return null;` — request tanpa `Origin` dianggap sah. `/api/auth/token` tidak membutuhkan cookie sehingga `SameSite=Lax` tidak membantu.
- **Dampak:** pada klien/peramban yang tidak mengirim `Origin`, berpotensi login CSRF: korban diikat ke akun Google penyerang.
- **Saran:** untuk endpoint POST browser, wajibkan `Origin` yang cocok atau periksa `Sec-Fetch-Site: same-origin` (fallback terkontrol); pertahankan penolakan origin asing.

## R-06 — Ketidaksesuaian env Client ID backend dengan RULE.md

- **Lokasi:** `api/_lib/env.ts:22-25`, `.env.example:1-3`, `RULE.md:103-106`.
- **Bukti:** RULE menyatakan backend membaca client ID/secret dari env var Vercel tanpa awalan `VITE_`, tetapi `googleClientIdFromEnv()` membaca `VITE_GOOGLE_CLIENT_ID` sebagai fallback; `.env.example` mendokumentasikan `VITE_GOOGLE_CLIENT_ID` sebagai dibaca backend. Client secret aman (tidak ada fallback `VITE_*`).
- **Dampak:** kebingungan konfigurasi deploy dan risiko ketidakcocokan client ID bundle browser vs server.
- **Saran:** selaraskan kode dan dokumen: backend hanya `GOOGLE_CLIENT_ID`, `.env.example` memisahkan variabel build vs server, perbarui RULE.md bila pengecualian client ID publik memang disengaja.

## R-07 — Verifikasi Client ID Android di CI hanya membaca `gradle.properties`

- **Lokasi:** `.github/workflows/android.yml:251-255` vs `android/app/build.gradle.kts:28-40`, `RULE.md:87-89`.
- **Bukti:** build mendukung fallback env `LIBRATAMENTUM_GOOGLE_CLIENT_ID` (workflow juga meneruskannya di baris 194), tetapi langkah verifikasi APK mewajibkan `libratamentum.googleClientId` ada di `gradle.properties`.
- **Dampak:** rotasi Client ID lewat secret CI tanpa mengubah `gradle.properties` membuat build valid gagal di verifikasi.
- **Saran:** verifikasi terhadap nilai efektif dengan prioritas sama seperti `configValue()`.

## R-08 — Android release minify dimatikan

- **Lokasi:** `android/app/build.gradle.kts:73-76`, `android/app/proguard-rules.pro`.
- **Bukti:** `isMinifyEnabled = false`; `proguard-rules.pro` ada tapi tidak efektif.
- **Dampak:** APK lebih besar dan nama kelas/`BuildConfig` lebih mudah dibaca (client secret Android memang ikut APK menurut desain `RULE.md:93-94`, jadi minify bukan pengaman utama).
- **Saran:** aktifkan R8/minify dan `shrinkResources` untuk release setelah smoke test; jaga aturan keep serialization.

## R-09 — Konfigurasi Vite meng-inline seluruh aset ke satu berkas

- **Lokasi:** `vite.config.ts:17-21`, `src/main.tsx:2-3`.
- **Bukti:** `assetsInlineLimit: 100_000_000` + `viteSingleFile`; fontsource ~1,9 MB, `public/ocr` 12 MB, `public/fonts` 4 MB, `public/fontpacks` 2,2 MB. Aset yang diimpor ikut di-base64 ke `index.html`; aset `public` tetap disalin terpisah.
- **Dampak:** `index.html` membesar dan waktu muat/parse meningkat.
- **Saran:** turunkan `assetsInlineLimit`, muat font dari `public/fonts`, ukur ukuran `dist/` setelah build.

## R-10 — Ketidaksesuaian dokumentasi dengan kode

- **Lokasi:** `README.md:90` (menyebut “empat tujuan”, padahal tabel baris 93–99 dan `src/lib/sync.ts:20-24` berisi lima: WebDAV, Google Drive, Dropbox, GitHub, Jaringan lokal); `android/README.md:85-86,97,112` (masih menyebut `LibratamentumStore`/`ui/LibratamentumApp.kt`, padahal `data/GydustStore.kt:67`/`ui/GydustApp.kt:29`; masih “Batas versi 1.0” dan rencana EPUB/DOCX padahal sudah ada); `INDEX.md:10,53,232` (6 kemunculan nama lama); `android/.../export/FontPacks.kt:51-52`, `RULE.md:27`, `android/fontpacks/RILIS.md:6` (URL katalog memakai repo lama `ErlanggaDev-Studios/Libratamentum`; remote aktual `ErlanggaDev-Studios/Gydust`, saat audit masih redirect 200 tetapi rapuh); `README.md:120-125` (hanya `npm run dev`, tanpa `npm install`/`npm test`/`typecheck`/`build`).
- **Dampak:** kontributor salah mencari berkas/perintah; aturan INDEX dilanggar.
- **Saran:** perbarui dokumentasi dan INDEX; jika URL katalog sengaja dipertahankan karena rilis `fontpack-v1`, catat alasannya secara eksplisit.

## R-11 — Operasi async/timer UI tidak dibersihkan saat unmount

- **Lokasi:** `src/components/ImportSheet.tsx:74-88,140-158`, `src/components/Toasts.tsx:22-51`, `src/components/BookDialog.tsx:85-88`.
- **Bukti:** efek `ImportSheet` hanya membatalkan `abortRef` ketika prop `open` menjadi false dan tidak punya cleanup unmount; timer toast tidak disimpan/di-clear; `setTimeout` shake `BookDialog` juga tidak dibersihkan.
- **Dampak:** pekerjaan latar dan timer berlanjut setelah unmount, update state pada komponen hilang, pemborosan sumber daya.
- **Saran:** kembalikan cleanup dari efek `ImportSheet` (`abortRef.current?.abort()`), kumpulkan timer di ref/Set dan bersihkan saat unmount, sama untuk `BookDialog`.

## R-12 — Akses `sessionStorage` OAuth tanpa penjagaan

- **Lokasi:** `src/lib/syncEngine.ts:338,355`, `src/App.tsx:142-145`.
- **Bukti:** `sessionStorage.getItem("libratamentum.oauth")` dipanggil langsung di luar try/catch pada cabang Dropbox; `completeOAuth()` juga membaca/menghapus `sessionStorage` tanpa penjagaan.
- **Dampak:** bila storage diblokir, efek dapat melempar `SecurityError` dan menghentikan alur OAuth.
- **Saran:** bungkus seluruh akses `sessionStorage` dengan helper try/catch atau fallback aman.

## R-13 — Tombol naik/turun bab memakai indeks global lintas bagian

- **Lokasi:** `src/screens/BookView.tsx:136-139,769-777,386-388,415-417`, `src/lib/store.tsx:735-767`.
- **Bukti:** `renderChapterRow()` memakai `orderIndex` (indeks datar lintas volume) untuk mengaktifkan “Naikkan”/“Turunkan”, padahal peta `chapterNumbers` yang dihitung benar per indeks global tidak dipakai (`void chapterNumbers`). Bab pertama di bagian kedua bisa mengaktifkan “Naikkan” dan bab terakhir bagian pertama mengaktifkan “Turunkan”, tetapi `moveChapter()` hanya menukar posisi di daftar datar lalu menomori ulang tanpa mengubah `volumeId`.
- **Dampak:** menu menampilkan aksi yang tidak mengubah urutan terlihat; `order`/`updatedAt` bab ikut berubah.
- **Saran:** gunakan batas per volume/`chapterNumbers` untuk menentukan enabled; batasi `moveChapter()` agar hanya menukar bab dalam bagian yang sama atau pindahkan volume secara eksplisit.

## R-14 — Detail kecil impor/OCR/PDF

- **Lokasi:** `src/lib/import/ocr.ts:144-146,179,184`, `src/lib/import/pdf.ts:20-22`, `src/lib/import/html.ts:49,102-165`.
- **Bukti:** `readImageBytes` membuang progres OCR dengan `() => undefined` lalu hanya memanggil `onProgress(1,1)`; `readImageList` mencampur satuan progres `(overall,1)` dan `(index+1, files.length)`; `pdf.ts` membuat blob URL worker sekali seumur modul dan tidak pernah `revokeObjectURL`; `html.ts` mengganti semua whitespace menjadi spasi di `inlineOf` sehingga newline di `<pre>` hilang, dan rekursi DOM sangat bersarang berpotensi `RangeError`.
- **Dampak:** progres tidak akurat, kebocoran blob URL kecil, format `<pre>` berubah, error tak terduga pada HTML ekstrem.
- **Saran:** perbaiki satuan progres, cabut blob URL saat unload, pertahankan whitespace `<pre>`, batasi kedalaman rekursi dan lempar `ImportError`.

## R-15 — Cakupan test belum menyentuh area berisiko dan sebagian test mengunci perilaku salah

- **Lokasi:** test yang ada: 16 file/149 test. Tidak ada test khusus untuk `src/lib/sync.ts` (547 baris; provider WebDAV/Dropbox/GitHub), `src/lib/richtext.ts` (496 baris; parsing/sanitasi Markdown), `src/lib/fonts.ts` (489 baris; katalog/paket font), `src/lib/export.ts` (415 baris), `docx.ts`, `pdf.ts`, `zip.ts`, `blocks.ts`, komponen/screen UI, dan validasi `redirectUri` `api/auth/token.ts:82-87`. `store.tsx` (loadInitial fallback seed, kuota, importData, applySync, saveSyncBase) juga belum diuji.
- **Bukti perilaku salah yang dikunci test:** `src/lib/syncEngine.test.ts:230` meng-assert `prompt=consent`; `src/lib/tokens.test.ts:62-69` dan `src/lib/backup.test.ts:411-429` mengharapkan token Dropbox aktif dipertahankan di `libratamentum.v1`.
- **Dampak:** regresi XSS, sinkronisasi, checksum font, ekspor, dan keamanan lolos tanpa deteksi.
- **Saran:** prioritaskan test untuk sanitasi `richtext`, provider/error `sync.ts`, checksum/impor font, ekspor DOCX/PDF, validasi `redirectUri`, store; perbaiki test yang mengunci perilaku melanggar RULE; tambahkan laporan coverage di CI.

---

# Hal yang sudah baik

- Tidak ada `dangerouslySetInnerHTML`/`innerHTML` di UI; tidak ada WebView/`addJavascriptInterface` di Android.
- Token Google Drive Android terenkripsi AES-GCM Android Keystore (`TokenStore.kt:50-102`); scope `drive.appdata`, PKCE S256, `state`, loopback `127.0.0.1:53682` listen sebelum peramban, timeout 300 detik, `prompt=select_account` sudah sesuai (`OAuth.kt:37-46,124-178`).
- Cookie sesi API dienkripsi AES-256-GCM dengan IV acak 12 byte per enkripsi, AAD, validasi panjang kunci 32 byte, penolakan ciphertext rusak; refresh token tidak dikembalikan di body JSON, tidak masuk log; semua respons `Cache-Control: no-store`; cookie HttpOnly/Secure/SameSite=Lax; logout `Max-Age=0` (`session.ts`, `token.ts`, `refresh.ts`, `http.ts`).
- `sanitizeForExport`/`exportJson` menghapus token dan rahasia dari ekspor (`backup.ts:386-410`).
- `AndroidManifest.xml` memakai `allowBackup="false"`, `usesCleartextTraffic="false"`, hanya `MainActivity` yang diekspor (plus deep link yang perlu diperketat); `CATALOG_URL` sesuai RULE dan 5 preview font ada di assets; `ImportZip` membatasi jumlah entri dan total ukuran dekompresi; tidak ada dependensi analytics/iklan di `build.gradle.kts`.
- Versi `1.7.9` konsisten di `package.json`, `src/screens/Settings.tsx:864`, `SettingsScreen.kt:43`, dan `android/app/build.gradle.kts:52`; workflow memverifikasi `versionName` APK secara dinamis.
- Workflow Android menjalankan `assembleRelease`, `testReleaseUnitTest`, dan `lintDebug`, serta membersihkan keystore dan `keystore.properties` di akhir job (`android.yml:203,303-306`).
- `npm test` lulus 149 test; tidak ada berkas berubah selama audit.

---

*Laporan ini dibuat dari audit read-only. Tidak ada nilai secret, token, atau isi keystore yang dimuat dalam dokumen ini.*

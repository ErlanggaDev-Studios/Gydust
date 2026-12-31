# INDEX.md — peta kode Libratamentum (Android + web)

Peta ini membantu menemukan file dan fungsi yang perlu diubah. Setiap perubahan
kode atau pemindahan file **wajib** memperbarui peta ini (lihat `RULE.md`).

## Mau ubah apa → file + fungsi

| Mau ubah apa | File | Fungsi / simbol utama |
|---|---|---|
| State aplikasi, muat/simpan JSON, migrasi skema | `android/app/src/main/java/id/gydust/app/data/LibratamentumStore.kt` | `LibratamentumStore`, `load`, `saveNow`, `update`, `migrate`, `flush` |
| Operasi buku, sampul, bagian/volume | `android/app/src/main/java/id/gydust/app/data/StoreBooks.kt` | `StoreBooks.createBook`, `updateBook`, `setBookCover`, `addVolume`, `renameVolume`, `deleteVolume`, `restoreBookSnapshot` |
| Operasi bab: buat, ubah, pindah, urut, duplikat, sampah | `android/app/src/main/java/id/gydust/app/data/StoreChapters.kt` | `StoreChapters.createChapter`, `updateChapterBody`, `moveChapter`, `reorderChapters`, `duplicateChapter`, `deleteChapter`, `restoreChapter`, `openChapter` |
| Snapshot, pulihkan versi, ganti teks massal | `android/app/src/main/java/id/gydust/app/data/StoreSnapshots.kt` | `StoreSnapshots.snapshotIfChanged`, `manualSnapshot`, `restoreSnapshot`, `replaceAll`, `undoReplace` |
| Profil penulis, setelan, frasa cepat, nama penulis | `android/app/src/main/java/id/gydust/app/data/StoreSettings.kt` | `StoreSettings.updateProfile`, `updateSettings`, `addPhrase`, `removePhrase`, `authorFor` |
| Statistik kata harian | `android/app/src/main/java/id/gydust/app/data/StoreStats.kt` | `StoreStats.addWords` |
| Cadangan JSON, cadangan otomatis, sinkronisasi, reset | `android/app/src/main/java/id/gydust/app/data/StoreBackup.kt` | `StoreBackup.exportJson`, `importJson`, `backupNow`, `backupFresh`, `applySyncJson`, `resetAll` |
| Layar buku dan state-nya | `android/app/src/main/java/id/gydust/app/ui/screens/BookScreen.kt` | `BookScreen` |
| Isi daftar buku (header, bagian, bab) | `android/app/src/main/java/id/gydust/app/ui/screens/BookContent.kt` | `BookContent` |
| Bilah atas dan menu buku | `android/app/src/main/java/id/gydust/app/ui/screens/BookTopBar.kt` | `BookTopBar` |
| Header bagian dan baris bab | `android/app/src/main/java/id/gydust/app/ui/screens/BookSections.kt` | `StructureEntry`, `structureEntries`, `SectionHeader`, `ChapterRow`, `SecondaryAddButton` |
| Dialog bab/bagian buku | `android/app/src/main/java/id/gydust/app/ui/screens/BookChapterDialogs.kt` | `AddChapterDialog`, `AuthorDialog`, `AddVolumeDialog`, `RenameVolumeDialog` |
| Dialog pindah bab/buku | `android/app/src/main/java/id/gydust/app/ui/screens/BookMoveDialogs.kt` | `MoveChapterDialog`, `MoveToBookDialog` |
| Layar pustaka dan state-nya | `android/app/src/main/java/id/gydust/app/ui/screens/LibraryScreen.kt` | `LibraryScreen` |
| Daftar pustaka dan footer | `android/app/src/main/java/id/gydust/app/ui/screens/LibraryList.kt` | `LibraryList` |
| Kartu pengingat cadangan, lanjutkan, baris buku | `android/app/src/main/java/id/gydust/app/ui/screens/LibraryCards.kt` | `BackupReminderCard`, `ResumeCard`, `BookRow` |
| Dialog buku baru/ubah dan sampul | `android/app/src/main/java/id/gydust/app/ui/screens/LibraryBookDialog.kt` | `BookEditorDialog`, `CoverPickRow`, `decodeCover`, `parseTags` |
| Layar setelan dan state-nya | `android/app/src/main/java/id/gydust/app/ui/screens/SettingsScreen.kt` | `SettingsScreen` |
| Bagian profil penulis | `android/app/src/main/java/id/gydust/app/ui/screens/SettingsProfileSection.kt` | `settingsProfileSection` |
| Bagian tampilan dan frasa cepat | `android/app/src/main/java/id/gydust/app/ui/screens/SettingsAppearanceSection.kt` | `settingsAppearanceSection` |
| Bagian huruf ekspor | `android/app/src/main/java/id/gydust/app/ui/screens/SettingsFontSection.kt` | `settingsFontSection` |
| Bagian data, cadangan, sampah | `android/app/src/main/java/id/gydust/app/ui/screens/SettingsDataSection.kt` | `settingsDataSection` |
| Bagian sinkronisasi, folder ekspor, zona bahaya, tentang | `android/app/src/main/java/id/gydust/app/ui/screens/SettingsMoreSection.kt` | `settingsMoreSection` |
| Komponen kecil setelan | `android/app/src/main/java/id/gydust/app/ui/screens/SettingsComponents.kt` | `SettingCard`, `SettingSlider`, `SettingSwitch`, `SettingsSectionLabel`, `LinkRow`, `filterChipColors` |
| Animasi masuk dan scroll-reveal Android | `android/app/src/main/java/id/gydust/app/ui/components/Motion.kt` | `Modifier.entrance`, `entranceAlpha`, `revealExitAlpha`, `isRevealVisible`, `rememberEntranceGate`, `rememberMotionEnabled` |
| Lembar ekspor dan state-nya | `android/app/src/main/java/id/gydust/app/ui/components/ExportSheet.kt` | `ExportSheet` |
| Langkah pilih format ekspor | `android/app/src/main/java/id/gydust/app/ui/components/ExportFormatStep.kt` | `ExportFormatStep`, `ExportRow`, `ExportFormat.icon`, `LibratamentumColors.toExportTheme` |
| Langkah pilih huruf ekspor | `android/app/src/main/java/id/gydust/app/ui/components/ExportFontStep.kt` | `FontStep`, `FontRow` |
| Dialog bantuan/tip ekspor | `android/app/src/main/java/id/gydust/app/ui/components/ExportDialogs.kt` | `ExportTipDialog`, `HelpDialog` |
| Bilah atas dan tombol ikon | `android/app/src/main/java/id/gydust/app/ui/components/TopBar.kt` | `LibratamentumTopBar`, `IconAction` |
| Tombol utama/sekunder/berbahaya | `android/app/src/main/java/id/gydust/app/ui/components/Buttons.kt` | `PrimaryButton`, `SecondaryButton`, `DangerButton`, `DONE_MILLIS` |
| Kolom teks | `android/app/src/main/java/id/gydust/app/ui/components/TextFields.kt` | `LibratamentumTextField` |
| Penghitung angka dan teks berganti | `android/app/src/main/java/id/gydust/app/ui/components/Counters.kt` | `AnimatedCount`, `SwapText` |
| Sampul, tag, tombol bulat, label | `android/app/src/main/java/id/gydust/app/ui/components/Covers.kt` | `BookCover`, `CoverArt`, `TagPill`, `RoundAction`, `Dot`, `RowLabel` |
| Snackbar urungkan, getaran, panel kosong | `android/app/src/main/java/id/gydust/app/ui/components/Feedback.kt` | `UndoSnackbar`, `ShakeBox`, `EmptyPanel` |
| Dialog konfirmasi | `android/app/src/main/java/id/gydust/app/ui/components/Dialogs.kt` | `ConfirmDialog`, `TypeToConfirmDialog` |
| Sesi login Google web, enkripsi cookie, refresh token server | `api/auth/token.ts`, `api/auth/refresh.ts`, `api/auth/logout.ts`, `api/_lib/session.ts`, `api/_lib/google.ts`, `api/_lib/env.ts`, `api/_lib/http.ts` | `handler`, `encryptRefreshToken`, `decryptRefreshToken`, `sessionCookieHeader`, `exchangeAuthorizationCode`, `refreshGoogleAccessToken` |
| Login Google web, access token di memori, refresh otomatis | `src/lib/syncEngine.ts`, `src/App.tsx`, `src/screens/Sync.tsx` | `beginGoogleLogin`, `completeGoogleLogin`, `ensureAccessToken`, `isGoogleConnected`, `disconnectGoogle` |

## Lokasi lama → baru

| Lama | Baru |
|---|---|
| `data/LibratamentumStore.kt` (bagian state, buku, bab, snapshot, setelan, statistik, cadangan) | `data/LibratamentumStore.kt` (inti + facade), `data/StoreBooks.kt`, `data/StoreChapters.kt`, `data/StoreSnapshots.kt`, `data/StoreSettings.kt`, `data/StoreStats.kt`, `data/StoreBackup.kt` |
| `ui/components/Ui.kt` | `ui/components/TopBar.kt`, `Buttons.kt`, `TextFields.kt`, `Counters.kt`, `Feedback.kt`, `Dialogs.kt`, `Covers.kt` |
| `ui/screens/BookScreen.kt` (bagian isi, bilah atas, bagian, dialog) | `ui/screens/BookScreen.kt`, `BookContent.kt`, `BookTopBar.kt`, `BookSections.kt`, `BookChapterDialogs.kt`, `BookMoveDialogs.kt` |
| `ui/screens/LibraryScreen.kt` (bagian daftar, kartu, dialog) | `ui/screens/LibraryScreen.kt`, `LibraryList.kt`, `LibraryCards.kt`, `LibraryBookDialog.kt` |
| `ui/screens/SettingsScreen.kt` (bagian per topik, komponen) | `ui/screens/SettingsScreen.kt`, `SettingsProfileSection.kt`, `SettingsAppearanceSection.kt`, `SettingsFontSection.kt`, `SettingsDataSection.kt`, `SettingsMoreSection.kt`, `SettingsComponents.kt` |
| `ui/components/ExportSheet.kt` (bagian format, huruf, dialog) | `ui/components/ExportSheet.kt`, `ExportFormatStep.kt`, `ExportFontStep.kt`, `ExportDialogs.kt` |

## Ringkasan isi tiap file baru

### Data

- `StoreStats.kt` → statistik harian: tambah jumlah kata ke catatan tanggal hari ini.
- `StoreSettings.kt` → setelan, profil penulis, frasa cepat, nama penulis.
- `StoreBooks.kt` → buku, sampul, bagian/volume, pulihkan snapshot buku.
- `StoreChapters.kt` → bab: buat, ubah judul/isi, pindah, urut, duplikat, sampah, buka.
- `StoreSnapshots.kt` → snapshot bab, pulihkan versi, ganti teks massal, urungkan ganti.
- `StoreBackup.kt` → ekspor/impor JSON, cadangan otomatis SAF, cadangan web, sinkronisasi gabung, reset.

### Layar

- `BookContent.kt` → isi layar buku: scaffold, header buku, daftar bagian/bab, animasi masuk.
- `BookTopBar.kt` → bilah atas buku: judul, statistik, menu aksi buku.
- `BookSections.kt` → entri bagian/bab, header bagian, baris bab, tombol tambah sekunder.
- `BookChapterDialogs.kt` → dialog bab baru, penulis, bagian baru, ganti nama bagian.
- `BookMoveDialogs.kt` → dialog pindah bagian dan pindah ke buku lain.
- `LibraryList.kt` → daftar pustaka: pengingat cadangan, kartu lanjutkan, rak buku, footer.
- `LibraryCards.kt` → kartu pengingat cadangan, kartu lanjutkan, baris buku.
- `LibraryBookDialog.kt` → dialog buku baru/ubah, pemilih sampul, parser tag.
- `SettingsProfileSection.kt` → banner gratis dan isian profil penulis.
- `SettingsAppearanceSection.kt` → tema, huruf editor, ukuran, jarak, target harian, frasa cepat.
- `SettingsFontSection.kt` → huruf ekspor, font milikmu, impor font, opsi tanya tiap ekspor.
- `SettingsDataSection.kt` → cadangan JSON, pulihkan, ekspor pustaka, cadangan otomatis, sampah.
- `SettingsMoreSection.kt` → sinkronisasi cloud, folder ekspor, zona bahaya, tentang.
- `SettingsComponents.kt` → kartu, label, slider, switch, baris tautan, util setelan.

### Komponen

- `TopBar.kt` → bilah atas dan tombol ikon.
- `Buttons.kt` → tombol utama, sekunder, berbahaya, penanda centang sementara.
- `TextFields.kt` → kolom teks dengan label, placeholder, tombol kosongkan.
- `Counters.kt` → penghitung angka bergulir dan teks bertukar halus.
- `Feedback.kt` → snackbar urungkan, getaran validasi, panel kosong.
- `Dialogs.kt` → dialog konfirmasi biasa dan konfirmasi ketik kata kunci.
- `Covers.kt` → sampul buku, tag, tombol bulat, titik warna, label baris.
- `ExportFormatStep.kt` → langkah pilih format ekspor, baris format, ikon, tema ekspor.
- `ExportFontStep.kt` → langkah pilih huruf ekspor, peringatan karakter, tombol ekspor.
- `ExportDialogs.kt` → dialog bantuan dan tip huruf ekspor.

## Perubahan 1.4.4 (Android + web): perbaikan visibilitas scroll-reveal

| File | Ringkasan dan batas |
|---|---|
| `android/app/src/main/java/id/gydust/app/ui/components/Motion.kt` | `entrance()` tidak lagi menyembunyikan item saat posisi belum diketahui atau deteksi viewport gagal; alpha aman 1 lewat `entranceAlpha`, visibilitas dihitung dari `boundsInWindow` + tinggi jendela, pudar keluar baru nol setelah item melewati atas penuh (`revealExitAlpha`); animasi dilanjutkan bila terputus; batas: hanya gerak, tidak mengubah konten. |
| `android/app/src/test/java/id/gydust/app/ui/components/MotionVisibilityTest.kt` | Test unit alpha/visibilitas: posisi belum diketahui, animasi mati, pudar keluar, viewport kosong, daftar pendek; batas: logika murni `Motion.kt`. |
| `src/styles/app.css` | Konten `.enter` terlihat secara bawaan; animasi masuk hanya lewat `.is-in` setelah IntersectionObserver menandai item, sehingga tidak ada konten tersembunyi bila observer belum jalan/tidak didukung; batas: hanya gaya gerak. |
| `src/lib/motion.ts` | Dokumentasi perilaku aman `useScrollReveal` tanpa `reveal-ready` yang menyembunyikan konten; batas: hanya gerak. |
| `android/app/build.gradle.kts` | `versionCode` 14 dan `versionName` "1.4.4"; batas: hanya konfigurasi build. |
| `android/app/src/main/java/id/gydust/app/ui/screens/SettingsScreen.kt`, `SettingsMoreSection.kt` | Konstanta `LIBRATAMENTUM_VERSION = "1.4.4"` di `SettingsScreen.kt`; teks kartu Tentang memakai konstanta itu; batas: hanya versi tampilan. |
| `src/screens/Settings.tsx`, `src/components/Shell.tsx` | Teks versi menjadi 1.4.4; batas: hanya teks tampilan. |
| `package.json`, `package-lock.json`, `.github/workflows/android.yml` | Versi 1.4.4 dan nama arsip sumber `libratamentum-1.4.4-source.zip`; batas: metadata rilis. |

## Perubahan 1.4.3 (Android + web): animasi scroll-reveal

| File | Ringkasan dan batas |
|---|---|
| `android/app/src/main/java/id/gydust/app/ui/components/Motion.kt` | Token gerak baru (`LIBRATAMENTUM_ENTER_MIN_MILLIS`–`LIBRATAMENTUM_ENTER_MAX_MILLIS` 450–600 ms, `LIBRATAMENTUM_EXIT_MILLIS` 200 ms, `LIBRATAMENTUM_STAGGER_MILLIS` 28 ms, `LibratamentumEaseExit`); `entrance()` kini scroll-reveal (fade + naik saat masuk viewport, pudar bertahap saat keluar lewat atas, memakai `boundsInParent` + `graphicsLayer`, tanpa recomposition per frame, tetap menghormati `ANIMATOR_DURATION_SCALE=0`); `rememberEntranceGate`, `dialogEntrance`, `GrowFromBottom` memakai durasi lebih panjang; batas: hanya gerak, tidak mengubah konten. |
| `android/app/src/main/java/id/gydust/app/ui/screens/SettingsMoreSection.kt` | Teks versi kartu Tentang menjadi "Libratamentum 1.4.3"; batas: hanya teks tampilan. |
| `android/app/build.gradle.kts` | `versionCode` 13 dan `versionName` "1.4.3"; batas: hanya konfigurasi build. |
| `src/lib/motion.ts` | Token durasi masuk 450–600 ms, keluar 200 ms, stagger 28 ms; `entranceStyle` mengunci durasi; hook baru `useScrollReveal` memakai `IntersectionObserver` (fade + rise + stagger) dan listener scroll pasif rAF untuk pudar bertahap saat keluar lewat atas; menghormati `prefers-reduced-motion`; batas: hanya gerak, bukan tata letak. |
| `src/App.tsx` | Memanggil `useScrollReveal(route.name)` agar semua elemen `.enter` di layar yang bisa digulir ikut scroll-reveal; batas: hanya orkestrasi gerak. |
| `src/styles/app.css` | Mengganti animasi `.enter` menjadi transisi scroll-reveal (`.reveal-ready`, `.is-in`, `.is-leaving`, `.is-out`), memanjangkan `fadeIn`, `dialogEnter`, `sheetEnter`, `menuIn`, `toastIn`, dan batang grafik ke 450–560 ms dengan ease-out; fallback `prefers-reduced-motion`; batas: hanya gaya gerak. |
| `src/styles/tokens.css` | Menambah token `--ease-exit` untuk kurva keluar; batas: variabel saja. |
| `src/screens/Settings.tsx`, `src/components/Shell.tsx` | Teks versi menjadi 1.4.3; batas: hanya teks tampilan. |
| `package.json`, `package-lock.json`, `.github/workflows/android.yml` | Versi 1.4.3 dan nama arsip sumber `libratamentum-1.4.3-source.zip`; batas: metadata rilis. |

## Perubahan 1.4.2 (Android)

| File | Ringkasan dan batas |
|---|---|
| `android/app/build.gradle.kts` | Naikkan `versionCode` ke 12 dan `versionName` ke "1.4.2"; batas: hanya konfigurasi build, bukan perilaku aplikasi. |
| `android/app/src/main/java/id/gydust/app/ui/screens/SettingsMoreSection.kt` | Teks versi di kartu Tentang menjadi "Libratamentum 1.4.2"; batas: hanya teks tampilan, logika setelan tidak berubah. |
| `.github/workflows/android.yml` | Nama arsip sumber menjadi `libratamentum-1.4.2-source.zip`; batas: hanya CI rilis, tidak memengaruhi aplikasi. |

## Peta web (`src/` dan aset) — Tahap 4

Web sekarang memakai model data skema 2 yang sama dengan Android 1.4.1+, disimpan di
`localStorage` dengan kunci `libratamentum.v1`. Tiga jenis tampilan (`phone`, `desktop-mobile`,
`desktop`) dipilih dari lebar viewport dan kemampuan pointer di `src/lib/motion.ts`.

### Akar dan aset

| File | Ringkasan dan batas |
|---|---|
| `index.html` | Kerangka HTML tunggal, memuat `#root` dan skrip tema awal; batas: tanpa logika aplikasi. |
| `vite.config.ts` | Konfigurasi Vite + plugin singlefile, base `./`; batas: hanya build web. |
| `package.json` | Dependensi dan skrip (`dev`, `build`, `typecheck`, `preview`, `test`), versi 1.5.0; batas: bukan kode fitur. |
| `public/fonts/` | 15 TTF bawaan (Literata, Lora, Merriweather, Crimson, Garamond) + lisensi untuk ekspor dan pratinjau; batas: aset huruf, bukan katalog paket. |
| `public/fontpacks/` | `packs.json`, lima paket `.libratamentumfont`, dan lima pratinjau `*-preview.ttf`; batas: katalog lokal, unduhan memakai URL rilis GitHub. |

### `src/lib` — logika dan data

| File | Ringkasan dan batas |
|---|---|
| `src/lib/types.ts` | Tipe model skema 2: `AppData`, `Book`, `Volume`, `Chapter`, `Snapshot`, `Settings`, `SyncSettings`; batas: hanya tipe, tanpa logika. |
| `src/lib/defaults.ts` | Konstanta bawaan (`STORAGE_KEY`, `SCHEMA_VERSION`, `MAX_SNAPSHOTS`, `DEFAULT_PHRASES`, `DEFAULT_SYNC`, `DEFAULT_SETTINGS`, `emptyData`); batas: nilai awal saja, bukan penyimpanan. |
| `src/lib/text.ts` | Util teks dan tanggal: `uid`, `countWords`, `readingMinutes`, `shortDate`/`formatDate`, `relative`, `snippet`, `slugify`, `dayKey`, `daysBack`, unduhan berkas; batas: bukan ekspor kaya atau render. |
| `src/lib/richtext.ts` | Olah gaya rentang teks (`StyleSpan`): normalisasi, `lineStyleOf`, `lineRuns`, toggle tebal/miring/kode/judul/butir/kutipan; batas: tanpa render dan tanpa animasi. |
| `src/lib/blocks.ts` | Parser blok markdown sederhana (`parseBlocks`, `inlineRuns`) untuk ekspor; batas: hanya format blok dasar, bukan mesin markdown lengkap. |
| `src/lib/seed.ts` | Data contoh awal saat penyimpanan kosong; batas: hanya isi contoh, tidak dipanggil setelah data ada. |
| `src/lib/store.tsx` | Provider React state aplikasi, muat/simpan `localStorage`, migrasi, CRUD buku/bab/bagian/snapshot/sampah/setelan/statistik, undo, daftar konflik lokal (`libratamentum.konflik`); batas: penyimpanan lokal saja, tanpa jaringan. |
| `src/lib/router.ts` | Router hash satu halaman (`navigate`, `back`, rute pustaka/buku/editor/riwayat/cari/statistik/sampah/setelan/sinkron/paket font); batas: tanpa riwayat server. |
| `src/lib/motion.ts` | Token kurva dan durasi animasi Android, `useDisplayMode` (viewport + pointer), `useEntranceGate`, `entranceStyle`, `barEntranceStyle`, `useReducedMotion`; batas: hanya gerak dan deteksi tampilan, bukan tata letak. |
| `src/lib/fonts.ts` | Katalog paket font, impor/hapus font pengguna (IndexedDB, maks 10), daftar font ekspor, pemuatan TTF via `FontFace`; batas: tidak menggambar halaman atau PDF. |
| `src/lib/folders.ts` | Akses folder lokal File System Access API (`pickFolder`, `getFolder`, `writeToFolder`, `readFromFolder`, izin tulis); batas: hanya browser yang mendukung, tanpa fallback. |
| `src/lib/backup.ts` | Normalisasi setelan/data, `parseBackup`, `exportJson` (tanpa token, client ID, dan rahasia), `mergeDataWithConflicts`, `mergeData`, `mergeReport`, `cloneData`; batas: logika gabung data saja, tanpa panggilan jaringan. |
| `src/lib/sync.ts` | Sinkronisasi cloud lewat `fetch`: WebDAV, GitHub, Google Drive, Dropbox (OAuth PKCE redirect), tes koneksi, unduh/unggah cadangan; batas: LAN Android-only dan tunduk CORS/penyedia. |
| `src/lib/covers.ts` | Palet sampul, `jpegFromDataUrl`, `loadImage`, `drawCover` untuk sampul buku dan ekspor; batas: hanya menggambar sampul 3:4, bukan isi halaman. |
| `src/lib/canvas.ts` | Ukuran halaman PDF/gambar, metrik, `wrapRuns`, `buildFlow`, `drawFlowBlock`, `paginateFlow`; batas: mesin gambar kanvas, tanpa menulis berkas. |
| `src/lib/pdf.ts` | `buildPdf` (halaman A4 JPEG + perakitan PDF manual) dan `coverForDoc`; batas: PDF berbasis gambar, bukan teks vektor yang bisa dicari. |
| `src/lib/docx.ts` | `buildDocx` menyusun DOCX (paragraf, gaya, gambar sampul) tanpa pustaka luar; batas: fitur Word dasar, tanpa daftar isi otomatis. |
| `src/lib/epub.ts` | `buildEpub` menyusun EPUB 3 (XHTML, CSS, TTF tertanam) dalam ZIP manual; batas: tanpa validasi EPUB eksternal dan navigasi bawaan sederhana. |
| `src/lib/export.ts` | Daftar format ekspor, `documentForBook`/`documentForChapter`/`documentForLibrary`, `buildExport` (PDF, DOCX, EPUB, HTML, PNG/ZIP, MD, TXT), estimasi gambar; batas: orkestrasi ekspor, menggambar diserahkan ke `canvas`/`pdf`/`docx`/`epub`. |
| `src/lib/zip.ts` | Penulis arsip ZIP tanpa kompresi (CRC32, lokal header, central directory); batas: hanya membuat ZIP, tanpa membaca ZIP. |
| `src/lib/diff.ts` | Diff baris LCS (`diffLines`, `diffStats`) untuk riwayat versi; batas: hanya diff per baris, bukan per kata. |
| `src/lib/toast.ts` | Saluran pesan toast dan snackbar (`toast`, `showSnackbar`, langganan React); batas: hanya antrean pesan, tanpa komponen tampilan. |

### `src/components` — komponen bersama

| File | Ringkasan dan batas |
|---|---|
| `src/components/Shell.tsx` | Kerangka aplikasi: sidebar desktop, navigasi bawah ponsel/desktop-mobile, konten halaman; batas: hanya tata letak, rute diatur `App.tsx`. |
| `src/components/TopBar.tsx` | Bilah atas (`TopBar`) dengan tombol kembali, judul, subjudul, aksi, dan `IconAction`; batas: komponen tampilan, tanpa navigasi sendiri. |
| `src/components/Modal.tsx` | `Modal` (dialog/sheet, fokus, Escape), `ConfirmDialog`, `TypeToConfirmDialog`; batas: hanya dialog, tanpa logika aksi. |
| `src/components/Menu.tsx` | Menu dropdown berbasis `<details>` (`Menu`, `MenuItem`, `MenuLabel`, `MenuSeparator`); batas: hanya menu, bukan dialog. |
| `src/components/Toasts.tsx` | Tampilan toast dan snackbar urungkan dari `toast.ts`; batas: hanya presentasi, tanpa aksi data. |
| `src/components/EmptyState.tsx` | Panel kosong berikon, judul, teks, dan aksi; batas: tampilan saja. |
| `src/components/Cover.tsx` | `BookCover`: sampul gambar atau sampul buatan (warna, judul, penanda) ukuran sm/md/lg; batas: hanya tampilan, pemotongan di dialog terpisah. |
| `src/components/BookDialog.tsx` | Dialog buku baru/ubah dengan templat sampul, pemilih gambar, tag, dan `readFileAsDataUrl`; batas: formulir saja, penyimpanan lewat store. |
| `src/components/CoverCropDialog.tsx` | Dialog potong/geser/zoom sampul 3:4 di kanvas; batas: hanya sampul, bukan editor gambar umum. |
| `src/components/RichEditor.tsx` | Penyunting WYSIWYG (textarea transparan + lapisan gaya, bilah format, bilah frasa, pratinjau `RichPreview`); batas: tanpa animasi saat mengetik dan simulasi tebal/miring mempertahankan metrik kursor. |
| `src/components/ExportSheet.tsx` | Lembar ekspor: langkah format (7 format), langkah huruf, dialog bantuan/tip, simpan ke folder; batas: UI ekspor, proses berkas di `lib/export.ts`. |

### `src/screens` — layar

| File | Ringkasan dan batas |
|---|---|
| `src/screens/Library.tsx` | Pustaka: pengingat cadangan, kartu lanjutkan, rak buku, menu buku, ekspor, cadangan cepat; batas: tampilan pustaka, operasi data di store. |
| `src/screens/BookView.tsx` | Detail buku: sampul, bagian/volume, daftar bab, dialog tambah/ubah/pindah/hapus/urut, ekspor buku; batas: bukan penyunting isi bab. |
| `src/screens/Editor.tsx` | Penyunting bab: judul, isi, mode fokus, pratinjau, simpan otomatis, frasa cepat, riwayat versi, ekspor bab; batas: tanpa animasi saat mengetik; gambar kanvas di lib. |
| `src/screens/History.tsx` | Riwayat versi bab: daftar snapshot, pratinjau, diff, pulihkan, snapshot manual; batas: hanya riwayat bab ini, maks 40 snapshot diatur store. |
| `src/screens/Search.tsx` | Pencarian global judul/isi dengan filter tag, sorotan hasil, dan ganti teks massal dengan urungkan; batas: pencarian lokal dalam data tersimpan. |
| `src/screens/Stats.tsx` | Statistik menulis: hari ini, kartu ringkasan, grafik batang 7 hari (animasi jeda + kurva lambat-ke-cepat), peta panas 84 hari, bab terakhir; batas: hanya membaca catatan statistik. |
| `src/screens/Trash.tsx` | Sampah bab: daftar, pulihkan, hapus permanen; batas: bab di sampah hanya dari buku yang masih ada. |
| `src/screens/Settings.tsx` | Setelan: tema, huruf editor, ukuran, jarak, tujuan harian, frasa cepat, huruf ekspor, impor/hapus font, cadangan, folder ekspor, tentang, info versi 1.5.0; batas: UI setelan, IO berkas di lib. |
| `src/screens/Sync.tsx` | Sinkronisasi: kartu utama Google Drive satu tombol (masuk, status, masuk ulang, putuskan), daftar konflik lokal, penyedia lama (WebDAV, GitHub, Dropbox, jaringan lokal) dilipat di "Pilihan lain (lanjutan)"; batas: tanpa penyedia LAN di web. |
| `src/screens/FontPacks.tsx` | Paket font: katalog, pratinjau, unduh dengan progres, daftar terpasang, hapus font pengguna; batas: memakai katalog lokal dan rilis GitHub, tanpa unggah. |
| `src/screens/NotFound.tsx` | Halaman rute tidak dikenal dengan tombol kembali ke pustaka; batas: tampilan saja. |

### Akar `src` dan gaya

| File | Ringkasan dan batas |
|---|---|
| `src/App.tsx` | Akar aplikasi: tema, judul dokumen, rute, penyelesaian OAuth, tarik saat buka, dorong saat tutup, cadangan otomatis 30 detik; batas: orkestrasi, layar di `screens/`. |
| `src/main.tsx` | Titik masuk React, memasang `App` dan mengimpor CSS; batas: tanpa logika fitur. |
| `src/styles/tokens.css` | Token warna empat tema (kertas, sepia, malam, grafit), tipografi, radius, dan token ukuran tiga tampilan (`phone`, `desktop-mobile`, `desktop`); batas: variabel saja, tanpa komponen. |
| `src/styles/app.css` | Seluruh gaya komponen layar, animasi masuk `.enter` dan batang, dialog/sheet, responsif per `[data-display]`, mode fokus, `prefers-reduced-motion`; batas: tanpa logika; angka padding mengikuti token. |

### Lokasi lama → baru (web)

| Lama | Baru |
|---|---|
| `src/lib/markdown.ts`, `src/lib/typeset.ts`, `src/lib/blocks.ts` (prototipe) | `src/lib/blocks.ts` (parser blok), `src/lib/canvas.ts`, `src/lib/pdf.ts`, `src/lib/docx.ts`, `src/lib/epub.ts` |
| `src/components/FontPacksSection.tsx`, `MoveDocDialog.tsx`, `PageHeader.tsx` | `src/screens/FontPacks.tsx`, `src/components/BookDialog.tsx`, `src/components/TopBar.tsx` |

### Catatan rilis 1.5.0 (Tahap 1, skema 3)

| File | Ringkasan dan batas |
|---|---|
| `android/.../data/Models.kt`, `src/lib/types.ts` | Tambah `Tombstone`, `AppData.tombstones`, `SyncSettings.portableUpdatedAt`, dan jenis snapshot `konflik`; batas: model data saja. |
| `android/.../data/LibratamentumStore.kt`, `.../StoreBooks.kt`, `.../StoreChapters.kt` | `CURRENT_SCHEMA = 3`, migrasi 1/2→3; hapus buku/bab dan kosongkan sampah membuat tombstone; pulihkan menghapus tombstone; batas: operasi lokal. |
| `android/.../sync/Merge.kt`, `src/lib/backup.ts` | `mergeWith`/`mergeDataWithConflicts` menggabungkan tombstone (90 hari), membuat snapshot `konflik` untuk bab yang bentrok, dan setelan portabel memakai `portableUpdatedAt`; batas: penggabungan data, tanpa UI. |
| `android/.../data/StoreBackup.kt`, `.../StoreSettings.kt` | Catat konflik lokal ke `libratamentum-konflik.json`; perubahan profil/frasa menaikkan `portableUpdatedAt`; batas: belum ada layar konflik. |
| `src/lib/store.tsx` | `deleteBook`/`restoreBook`/`purgeChapter`/`emptyTrash`/`restoreChapter` memakai tombstone; `applySync` memakai `mergeDataWithConflicts`; `updateProfile` menaikkan `portableUpdatedAt`; batas: daftar konflik web belum tampil di UI. |
| `android/.../ui/components/Covers.kt`, `src/styles/app.css` | Teks merek `libratamentum` di sampul dibuat satu baris (`maxLines = 1`, `softWrap = false`; web `white-space: nowrap`) dan diperkecil untuk sampul kecil; batas: hanya tampilan sampul. |

### Catatan rilis 1.5.0 (Tahap 4/5 web, mesin sinkronisasi Google Drive)

| File | Ringkasan dan batas |
|---|---|
| `src/lib/tokens.ts` | Pembersih token OAuth lama: `clearTokens` menghapus kunci di IndexedDB `libratamentum-tokens`, `cleanupLegacyDropboxStorage` menghapus token Dropbox lama di `libratamentum.v1` saat penyedia bukan Dropbox, `cleanupLegacyDropboxTokens` menjalankan keduanya saat aplikasi mulai tanpa menyentuh token Google atau data sinkron; batas: pembersihan saja, tanpa logika OAuth. |
| `src/lib/syncEngine.ts` | Login Google Identity Services token model (`VITE_GOOGLE_CLIENT_ID`), access token di memori, tanpa refresh token, sinkron selama tab terbuka, login ulang saat sesi habis (rincian revisi di bawah); berkas kanonik `libratamentum.json` lewat Drive API v2 dengan `If-Match` dan ulang maks 3 kali saat 412, tarik tiap 8 detik + jeda acak saat tab terlihat, antrean dorong 2 detik, unggah saat tab disembunyikan, putuskan akun mencabut token; batas: hanya Google Drive, penyedia lain tetap di `sync.ts`. |
| `src/App.tsx` | Menyelesaikan login Google (`?code=&state=`), menjalankan `startEngine` saat `provider === "drive"` dan `enabled`, memberi tahu mesin saat data lokal berubah; batas: orkestrasi saja. |
| `src/screens/Sync.tsx` | Kartu utama Google Drive: "Masuk dengan Google", status "Tersambung"/"Menyinkronkan...", "Masuk ulang", "Putuskan akun", tombol sinkron manual; penyedia lain diberi judul "Pilihan lain (lanjutan)"; batas: daftar konflik dan dolongan penuh penyedia lain belum ada. |
| `.env.example` | Contoh variabel build `VITE_GOOGLE_CLIENT_ID`; batas: contoh saja, tanpa rahasia. |

## Perubahan 1.5.0 (Tahap 2/3/6/7 Android, web, rilis)

| File | Ringkasan dan batas |
|---|---|
| `android/.../sync/TokenStore.kt` | Baru. `TokenVault`, `KeyValueStore`/`PrefsStore`, `TokenStore` (AES-GCM Android Keystore, SharedPreferences `libratamentum-tokens`), `VaultTokenSource` (refresh otomatis saat kedaluwarsa/401), `revokeGoogleToken`; batas: token saja, tanpa UI. |
| `android/.../sync/DriveFile.kt` | Baru. `HttpTransport`/`NetTransport`, `DriveFile` Drive API v2 di `appDataFolder`: `readAll`, `writeCanonical` dengan `If-Match` (412 -> `WriteResult.CONFLICT`, 400/405/501 -> `FALLBACK`), `writeDevice` berkas per perangkat `libratamentum-<deviceId>.json`, hapus salinan ganda, refresh 401; batas: transport jaringan, tanpa antrean. |
| `android/.../sync/SyncEngine.kt` | Baru. `EngineState`, `EngineHost`, `SyncEngine`: `syncNow` (tarik -> gabung -> tulis CAS maks 3 kali), `pollOnce`, `markLocalChange` (antrean offline tersimpan di `KeyValueStore`), `restorePending`, fallback per perangkat; batas: logika murni tanpa Android, jam dan transport lewat parameter. |
| `android/.../sync/SyncManager.kt` | Google Drive memakai `SyncEngine` dan `TokenStore`; `connectGoogle` PKCE loopback dengan Client ID `BuildConfig.GOOGLE_CLIENT_ID` dan client secret `BuildConfig.GOOGLE_CLIENT_SECRET` (untuk OAuth client Desktop app); `disconnect` mencabut token lalu menghapus lokal; `onForeground`/`onBackground` (polling 8 detik + jeda acak, henti saat latar, unggah antrean), `notifyLocalChange` jeda 2 detik, migrasi token lama dari `libratamentum.json` ke TokenStore; penyedia lama tetap di jalur lama; batas: orkestrasi Android. |
| `android/.../sync/Providers.kt` | `DriveFile` lama diganti nama `LegacyDriveFile`; hanya untuk penyedia lama dan uji; batas: tidak dipakai jalur Google baru. |
| `android/.../data/LibratamentumStore.kt`, `StoreBackup.kt` | `onLocalChange` hook; `migrateData(data, now)` murni untuk migrasi skema 1/2 -> 3; `sanitizeForExport` membersihkan token, client ID, rahasia, `lastDocId`, `backupDocUri`; batas: data saja. |
| `android/.../MainActivity.kt` | Memasang `store.onLocalChange` dan memanggil `SyncManager.onForeground`/`onBackground`; batas: siklus hidup saja. |
| `android/.../ui/screens/SyncScreen.kt` | Kartu utama Google Drive satu tombol (Masuk dengan Google, status Tersambung/Menyinkronkan, Sinkronkan sekarang, Masuk ulang, Putuskan akun), daftar konflik lokal dengan Tutup/Tutup semua, penyedia lama dilipat di "Pilihan lain (lanjutan)", Client ID dari `BuildConfig.GOOGLE_CLIENT_ID`; batas: UI, logika di SyncManager. |
| `android/app/build.gradle.kts` | `versionCode` 15, `versionName` "1.5.0", `buildConfigField` `GOOGLE_CLIENT_ID` dari `libratamentum.googleClientId`/env `LIBRATAMENTUM_GOOGLE_CLIENT_ID` dan `GOOGLE_CLIENT_SECRET` dari `libratamentum.googleClientSecret`/env `LIBRATAMENTUM_GOOGLE_CLIENT_SECRET`; batas: konfigurasi build. |
| `android/app/src/test/java/id/gydust/app/sync/SyncEngineTest.kt` | Baru. Test transport dan jam palsu: 412 diulang lalu berhasil, 412 tiga kali gagal, offline lalu online, 401 refresh token, fallback berkas per perangkat, revoke; batas: unit test JVM. |
| `android/app/src/test/java/id/gydust/app/data/SyncDataTest.kt` | Baru. Test migrasi skema 2 -> 3, migrasi markdown skema 1, skema 3 tetap, ekspor tanpa token/Client ID/penanda terakhir; batas: unit test JVM. |
| `src/lib/syncEngine.ts`, `src/lib/store.tsx`, `src/screens/Sync.tsx`, `src/App.tsx`, `src/styles/app.css` | Daftar konflik lokal web (`libratamentum.konflik`), penyedia lama dalam `<details>`, error login `access_denied` ditangani, Google Drive tidak lewat jalur lama saat buka/tutup, gaya ringkasan lanjutan dan baris konflik; batas: web Google Drive saja. |
| `src/lib/backup.ts` | `exportJson` ikut mengosongkan `clientId` selain token dan rahasia; batas: ekspor. |
| `src/lib/backup.test.ts`, `src/lib/syncEngine.test.ts` | Baru. 22 test Vitest: merge per bab, konflik, tombstone, setelan portabel, ekspor tanpa token, PKCE tanpa secret, state OAuth salah, izin dibatalkan, putuskan akun revoke, CAS 412 diulang, offline lalu online, 401 refresh, polling berhenti saat tab tersembunyi; batas: test unit. |
| `package.json`, `package-lock.json` | Versi 1.5.0, devDependency `vitest`, skrip `test`; batas: metadata dan test runner. |
| `src/screens/Settings.tsx`, `src/components/Shell.tsx`, `android/.../SettingsScreen.kt`, `android/.../SettingsMoreSection.kt` | Teks versi menjadi 1.5.0; kartu Sinkronisasi menampilkan status "Tersambung ke Google Drive" untuk penyedia drive; batas: teks tampilan. |
| `RULE.md` | Aturan sinkronisasi Google Drive 1.5.0 (scope `drive.appdata`, PKCE loopback, token Keystore/IndexedDB, Client ID Desktop app + client secret lewat env/CI secret tanpa commit); batas: dokumentasi. |

### Revisi rilis 1.5.0: Client ID Desktop app + client secret Android

| File | Ringkasan dan batas |
|---|---|
| `android/gradle.properties` | `libratamentum.googleClientId` diisi Client ID OAuth client Desktop app (`91905330576-4ku4q4qaeo1jc46uekca44rgeoek3fch.apps.googleusercontent.com`); batas: konfigurasi build, bukan Client ID web. |
| `android/app/build.gradle.kts` | Helper `configValue`/`buildConfigString`; `BuildConfig.GOOGLE_CLIENT_SECRET` dari `libratamentum.googleClientSecret` atau env `LIBRATAMENTUM_GOOGLE_CLIENT_SECRET`; batas: konfigurasi build. |
| `android/.../sync/SyncManager.kt` | `connectGoogle`, refresh di `engineFor`, dan `test` meneruskan `BuildConfig.GOOGLE_CLIENT_SECRET` ke `OAuth.exchange`/`OAuth.refresh`; batas: hanya alur Google Android. |
| `.github/workflows/android.yml` | Meneruskan secret `LIBRATAMENTUM_GOOGLE_CLIENT_ID` dan `LIBRATAMENTUM_GOOGLE_CLIENT_SECRET` ke langkah build, peringatan bila secret kosong, cek Client ID ada di APK; batas: CI rilis. |
| `RULE.md`, `INDEX.md` | Aturan dan peta diperbarui untuk Client ID Desktop app dan client secret via env/CI; batas: dokumentasi. |

### Revisi rilis 1.5.0: login Google web pindah ke Identity Services (token model)

Penyebab: OAuth client Web Google mewajibkan `client_secret` di endpoint token walau memakai PKCE (`invalid_request: client_secret is missing`), dan secret tidak boleh ada di web. Kode tidak ditukar dua kali (sesi pengalihan dihapus sebelum tukar).

| File | Ringkasan dan batas |
|---|---|
| `src/lib/syncEngine.ts` | Login Google memakai Google Identity Services `initTokenClient` (skrip `https://accounts.google.com/gsi/client` dimuat sekali), access token hanya di memori, tanpa refresh token; `beginGoogleLogin` memakai satu janji berjalan (aman StrictMode/render ulang); `googleErrorMessage` menampilkan `error` dan `error_description` di pesan dan `console.error`; sesi habis/401 → minta masuk ulang; `disconnectGoogle` mencabut access token; `setGoogleTokenForTest`; batas: hanya Drive web, tidak ada client secret. |
| `src/screens/Sync.tsx` | Setelah `beginGoogleLogin` berhasil: aktifkan `provider: "drive"`, tandai tersambung, toast; teks status menjelaskan sesi berakhir saat tab dimuat ulang; batas: UI Google Drive web. |
| `src/App.tsx` | Menghapus cabang pengalihan OAuth Google; pengalihan Dropbox lama tetap; mesin mulai bila `isGoogleConnected()` benar; batas: inisialisasi. |
| `src/lib/syncEngine.test.ts` | Test GIS: token tanpa client secret dan tanpa redirect, satu permintaan untuk panggilan ganda, pesan galat `Google menolak: invalid_grant (redirect_uri mismatch)` + `console.error`, format pesan, redirect URI persis tanpa hash/query, putuskan akun revoke, 401 → sesi habis; total 23 test dengan `backup.test.ts`; batas: unit test. |
| `RULE.md`, `INDEX.md` | Aturan web (token model GIS, token di memori) dan peta diperbarui; batas: dokumentasi. |

### Revisi rilis 1.5.0: login Google Android loopback di thread latar

Penyebab: `SyncScreen.loginGoogle` memanggil `SyncManager.connectGoogle` dari scope layar (Main). `OAuth.waitForCode` menjalankan socket loopback di main thread → Android melempar `NetworkOnMainThreadException` tepat setelah peramban dibuka; server ditutup, pesan gagal muncul cepat, lalu balasan Google ke `127.0.0.1:53682` ditolak.

| File | Ringkasan dan batas |
|---|---|
| `android/.../sync/OAuth.kt` | `waitForCode` listen `127.0.0.1:53682` sebelum `openBrowser` dengan callback `onListening`, backlog 8, timeout dihitung dari sisa waktu, tutup server di `finally`; halaman sukses dengan `window.close()`; galat Google menampilkan `error` dan `error_description`; `oauthErrorBody` untuk badan galat token; pesan `Waktu menunggu izin Google habis`; batas: alur loopback OAuth. |
| `android/.../sync/SyncManager.kt` | `connectGoogle` menjalankan `performGoogleLogin` di scope aplikasi (IO) sehingga tidak ikut batal saat Activity pause/browser dibuka; status `Menyiapkan sambungan...` → `Menunggu izin Google...` → sukses/galat; panggilan ganda memakai job yang sama; batas: orkestrasi login Google/Dropbox. |
| `android/.../ui/screens/SyncScreen.kt` | Tidak lagi memakai `runCatching` yang menelan `CancellationException`; menampilkan status menunggu "Menunggu izin Google..." selama login; toast gagal hanya setelah galat nyata; batas: UI layar Sinkronisasi. |
| `android/app/src/test/java/id/gydust/app/sync/OAuthTest.kt` | Test loopback nyata: listen sebelum browser, halaman sukses dan kode, halaman galat + `error_description`, permintaan tanpa kode diabaikan, timeout, port terpakai, state salah, parsing `error`/`error_description` tanpa token; batas: unit test JVM. |
| `RULE.md`, `INDEX.md` | Aturan dan peta diperbarui untuk login loopback di thread latar; batas: dokumentasi. |

### Revisi rilis 1.5.0: aturan gabung konflik sinkronisasi (web + Android)

Penyebab: penggabungan lama menganggap setiap perbedaan bab sebagai konflik dan memilih versi dengan `updatedAt` terbaru saja. Bab kosong bisa mengalahkan bab terisi, satu sisi yang tidak berubah ikut dianggap konflik, dan jumlah kata tidak dipakai saat waktu ubah hampir sama.

| File | Ringkasan dan batas |
|---|---|
| `src/lib/backup.ts` | `mergeDataWithConflicts(local, remote, now, base)` dan `mergeData` menerima data dasar opsional; `chooseChapter` menerapkan urutan: isi sama → bukan konflik, salah satu di sampah → bukan konflik, satu sisi kosong → versi terisi menang tanpa konflik, hanya satu sisi berubah dari `base` → versi itu menang tanpa konflik, selain itu waktu ubah terbaru menang dan versi kalah menjadi snapshot `konflik`; `chapterByTime` memakai jumlah kata lebih banyak bila selisih waktu di bawah 1 menit lalu waktu lalu lokal; metadata buku tetap memakai `updatedAt` terbaru dan bagian digabung; batas: logika gabung data saja, tanpa jaringan. |
| `src/lib/store.tsx` | `SYNC_BASE_KEY` `libratamentum.syncbase` menyimpan keadaan cloud terakhir yang dibaca (`exportJson(remote)` di `applySync`, tanpa token/rahasia), dipakai sebagai `base` saat gabung berikutnya; batas: data dasar lokal saja, tidak ikut ekspor/sinkron. |
| `android/.../sync/Merge.kt` | Logika sama dengan web: `mergeWith(local, remote, now, base)` dan `merge(local, remote, base)`, `chooseChapter`, `chapterByTime` (jendela 1 menit, `Text.wordCount`), metadata buku `updatedAt` terbaru; batas: logika gabung murni. |
| `android/.../data/StoreBackup.kt` | `readSyncBase`/`writeSyncBase` menyimpan keadaan cloud terakhir di `libratamentum-syncbase.json` (disaring `sanitizeForExport`) dan meneruskannya ke `Merge.mergeWith` di `applySyncJson`; batas: data dasar lokal saja, tidak ikut ekspor/sinkron. |
| `src/lib/backup.test.ts`, `android/app/src/test/java/id/gydust/app/sync/MergeTest.kt` | Test aturan: buku/bab satu sisi digabung, bab kosong kalah tanpa konflik, satu sisi tidak berubah dari data dasar bukan konflik, dua sisi berubah → waktu terbaru menang + riwayat konflik, selisih di bawah 1 menit → jumlah kata menentukan, selisih lebih dari 1 menit → waktu terbaru menang, metadata buku terbaru menang; batas: unit test. |
| `RULE.md`, `INDEX.md` | Aturan gabung sinkronisasi dan peta file diperbarui; batas: dokumentasi. |

### Revisi rilis 1.5.0: login Google Android dengan akun yang sudah punya izin

Penyebab: `OAuthProvider.GOOGLE` memaksa `prompt=consent` setiap login. Bila akun sudah pernah memberi izin (misalnya lewat web), Google menampilkan halaman persetujuan ulang "Libratamentum sudah memiliki beberapa akses" yang di peramban ponsel bisa macet dengan tombol redup dan tidak pernah redirect. Halaman juga tidak punya jalan kembali ke aplikasi.

| File | Ringkasan dan batas |
|---|---|
| `android/.../sync/OAuth.kt` | `OAuthProvider.GOOGLE` memakai `prompt=select_account` tanpa `prompt=consent`; `waitForCode` timeout 300 detik, abaikan koneksi peramban yang putus sebelum mengirim data, panggil `onCallback` saat Google mengirim kode/galat/state salah, halaman balasan memuat tautan `libratamentum://oauth/done`; `mergeTokens` memakai refresh token lama bila Google tidak mengirim yang baru; batas: alur loopback OAuth. |
| `android/.../sync/SyncManager.kt` | `performGoogleLogin` memakai `runInterruptible` + timeout 300 detik, membawa aplikasi ke depan lewat `returnToApp` saat balasan loopback diterima, `onForeground` membatalkan login yang masih menunggu bila pengguna kembali tanpa balasan (tab ditutup/Batal), status "Masuk dibatalkan."; token disimpan lewat `mergeTokens`; batas: orkestrasi login Google. |
| `android/.../ui/screens/SyncScreen.kt` | Menangani pembatalan login: reset `googleBusy`, tampilkan toast "Masuk dibatalkan.", teks menunggu menyebut kembali ke aplikasi untuk membatalkan; batas: UI layar Sinkronisasi. |
| `android/app/src/main/AndroidManifest.xml` | `MainActivity` `launchMode=singleTask` dan intent-filter `libratamentum://oauth` untuk tautan kembali dari halaman balasan; batas: manifest. |
| `android/app/src/test/java/id/gydust/app/sync/OAuthTest.kt` | Test `prompt=select_account` tanpa `consent`, `onCallback` pada kode/galat/Batal/state salah, koneksi spekulatif putus lalu tetap menunggu, callback lambat, tautan kembali, `mergeTokens`; batas: unit test JVM. |
| `RULE.md`, `INDEX.md` | Aturan dan peta diperbarui untuk login Google tanpa `prompt=consent` dan jalan kembali ke aplikasi; batas: dokumentasi. |

### Revisi rilis 1.5.0: sesi Google web bertahan, putus akun hanya lokal, sinkron selalu berakhir

Penyebab: token Google web hanya disimpan di memori tab (hilang saat tab dimuat ulang/ditutup); tombol "Putuskan akun" di Android dan web mencabut izin di Google sehingga mengganggu perangkat lain; antrean perubahan lokal tidak tersimpan saat mesin belum aktif dan mesin tidak dimulai bila token belum pulih; sinkron Android bisa meninggalkan `busy` true tanpa batas waktu.

| File | Ringkasan dan batas |
|---|---|
| `src/lib/syncEngine.ts` | Token Google disimpan di IndexedDB (`saveTokens`/`readTokens`) dan dipulihkan saat start; token kedaluwarsa disambung ulang senyap memakai GIS `prompt: ""` dengan jeda coba 30 detik dan batas waktu 15 detik; `isGoogleConnected` dan `googleAccessToken` memakai jalur ini; `disconnectGoogle` hanya menghapus salinan lokal tanpa mencabut izin Google; antrean lokal disimpan di `localStorage` `libratamentum.drive.pending` dan tetap tercatat walau mesin belum aktif; `syncNow` mendorong bila sidik isi lokal berbeda dari cloud walau penanda antrean hilang; daftar berkas diurutkan `modifiedDate` terbaru dan salinan kanonik kembar dibersihkan; batas: mesin Drive web. |
| `src/App.tsx` | Mesin sinkronisasi Drive selalu dimulai saat `enabled` + `provider: "drive"`, tanpa menunggu `isGoogleConnected()`; pemulihan token dan sambung ulang senyap ditangani mesin; batas: inisialisasi. |
| `src/screens/Sync.tsx` | Teks status menjelaskan sesi bertahan saat tab dimuat ulang dan sambung ulang otomatis; toast putus akun menyebut hanya perangkat ini; batas: teks UI kartu Google Drive. |
| `android/.../sync/SyncManager.kt` | `disconnect` tidak memanggil `revokeGoogleToken`, hanya menghapus token/antrean lokal; `sync` membungkus galat `Throwable` dan memastikan status `running` kembali false; `engineFor` memakai ulang mesin yang sudah dibuat selama migrasi token; batas: orkestrasi sinkron. |
| `android/.../sync/SyncEngine.kt` | `syncNow` selalu melepas `busy` di `finally`, punya batas waktu 45 detik (`SYNC_TIMEOUT_MS`) dengan pesan "Sinkronisasi melebihi batas waktu", dan dilindungi kunci agar satu sinkron berjalan; `pushWithCas` memeriksa batas waktu; batas: mesin Drive Android. |
| `android/.../sync/DriveFile.kt` | `writeCanonical` dan `writeDevice` menghapus salinan kembar berjudul sama setelah unggah sukses; batas: klien Drive API v2. |
| `android/.../ui/screens/SyncScreen.kt` | Toast putus akun: "Akun Google diputuskan di perangkat ini."; batas: teks UI. |
| `src/lib/syncEngine.test.ts` | Test regresi: token tersimpan di IndexedDB dan pulih setelah reload tanpa popup, token kedaluwarsa disambung ulang senyap `prompt: ""`, gagal senyap tidak memaksa tersambung, putus akun tidak memanggil revoke Google, buku "Test 1" yang tertunda saat mesin belum aktif tetap terunggah, data lokal berbeda tetap didorong walau penanda antrean hilang; total 38 test dengan `backup.test.ts`; batas: unit test. |
| `android/app/src/test/java/id/gydust/app/sync/SyncEngineTest.kt` | Test regresi: sinkron melebihi batas waktu gagal dengan pesan dan `busy` false, `busy` tetap dilepas pada galat tak terduga; batas: unit test JVM. |
| `RULE.md`, `INDEX.md` | Aturan sesi web, putus akun lokal, dan batas waktu sinkron ditambahkan; batas: dokumentasi. |

### Revisi rilis 1.5.0: tombol Back web, fokus dialog, dan huruf turun editor Android

Penyebab: tombol Back di editor web memakai `navigate` sehingga mendorong entri riwayat baru (Back bolak-balik antara buku dan editor); efek `Modal` bergantung pada `onClose` inline sehingga fokus direbut panel tiap ketikan; gaya teks editor Android memakai `LineHeightStyle.Trim.Both` bawaan Compose yang memangkas ruang bawah baris terakhir.

| File | Ringkasan dan batas |
|---|---|
| `src/lib/router.ts` | `navigate` memakai `history.pushState` dengan penanda kedalaman; `back(fallback)` memakai `history.back()` bila ada riwayat aplikasi, atau `replaceState` ke `fallback` bila halaman dibuka langsung, jadi tidak ada entri riwayat ganda; batas: router hash web. |
| `src/screens/Editor.tsx` | Tombol Back editor memakai `back(\`buku/${book.id}\`)`, bukan `navigate`, sehingga kembali satu langkah ke halaman sebelumnya; batas: navigasi layar editor. |
| `src/components/Modal.tsx` | `onClose` disimpan di ref dan efek hanya bergantung pada `open`; fokus panel tidak direbut bila fokus sudah ada di dalam dialog; batas: komponen dialog bersama. |
| `android/.../ui/editor/RichText.kt` | Helper `editorTextStyle` memakai `LineHeightStyle(alignment = Proportional, trim = Trim.None)` dan `PlatformTextStyle(includeFontPadding = false)` agar ekor huruf di baris terakhir tidak terpotong; batas: gaya teks editor. |
| `android/.../ui/screens/EditorScreen.kt` | Judul dan isi editor memakai `editorTextStyle`; batas: pengaturan gaya teks field editor. |
| `src/lib/router.test.ts` | Test regresi: Back dari editor ke buku lalu pustaka tanpa menambah riwayat, halaman yang dibuka langsung memakai `replaceState`, navigasi ke hash sama tidak menambah entri; batas: unit test. |
| `android/app/src/test/java/id/gydust/app/ui/editor/EditorTextStyleTest.kt` | Test regresi: gaya editor memakai `Trim.None` dan `includeFontPadding = false`, ukuran judul dan garis sesuai; batas: unit test JVM. |

### Revisi rilis 1.5.0: teks lembar ekspor Android, rute Pustaka/Beranda web, dan editor Android lancar

Penyebab: langkah pilih huruf pada `ExportSheet` membungkus `FontStep` dengan `Box`, sehingga semua teks dan baris di dalamnya ditumpuk di satu titik; tombol Pustaka dan layar pustaka web memakai dua alamat berbeda (`#/pustaka` dikenali sebagai rute tidak dikenal, sedangkan rak buku ada di `#/`); setiap ketikan di editor Android menghitung ulang kata dengan Regex, memindai seluruh naskah untuk gaya baris aktif, dan memindai seluruh rentang untuk normalisasi, ditambah aktivitas utama ikut recomposition tiap data berubah.

| File | Ringkasan dan batas |
|---|---|
| `android/.../ui/components/ExportSheet.kt` | Langkah `FontStep` dibungkus `Column` (bukan `Box`) sehingga semua teks dan baris tersusun vertikal tanpa tumpang tindih, termasuk saat ukuran huruf sistem diperbesar; batas: tata letak lembar ekspor. |
| `src/lib/router.ts` | `#/` adalah rak buku kanonik; `pustaka` dan `beranda` dikenali sebagai rute rak buku, `navigate` mengarahkan keduanya ke `#/`, dan `libraryAliasTarget` dipakai untuk mengganti hash alias lama; batas: router hash web. |
| `src/App.tsx` | Mengganti hash alias lama (`#/pustaka`, `#/beranda`) ke `#/` dengan `replaceState` tanpa menambah riwayat; batas: orkestrasi rute. |
| `src/components/Shell.tsx` | Tombol merek dan tautan Pustaka memakai alamat kanonik `#/`; batas: navigasi kerangka. |
| `src/screens/Library.tsx` | Judul, penulis, dan tag buku memakai nilai cadangan aman supaya teks `undefined` tidak pernah tampil di rak buku; batas: tampilan pustaka. |
| `android/.../util/Text.kt` | `wordCount` menghitung kata dalam satu kali baca tanpa Regex atau daftar sementara; hasil sama dengan aturan spasi ASCII sebelumnya; batas: util kata. |
| `android/.../ui/editor/RichText.kt` | `normalizeSpans` mengelompokkan rentang sekali dan mencari posisi baris dengan pencarian biner; `activeLineStyle` hanya membaca baris kursor; `spansAfterEdit` memakai jalur cepat untuk teks tanpa gaya dan memakai ulang posisi baris baru; `richTransformed` mengelompokkan gaya baris sekali per awal baris; batas: logika penyunting, hasil gaya tidak berubah. |
| `android/.../MainActivity.kt` | Aktivitas hanya mengamati perubahan tema (bukan seluruh data), sehingga penyimpanan naskah tidak menggambar ulang kerangka aplikasi; batas: siklus hidup dan tema. |
| `src/lib/router.test.ts` | Test regresi: `#/`, `#/pustaka`, dan `#/beranda` adalah rak buku yang sama, `navigate("pustaka")`/`navigate("beranda")` ke `#/` tanpa entri ganda, `libraryAliasTarget` hanya mengubah alias lama; batas: unit test. |
| `android/app/src/test/java/id/gydust/app/util/TextTest.kt` | Test regresi: `wordCount` untuk teks kosong, spasi ganda, baris baru, tab, spasi non-ASCII, dan naskah 2000 kata; batas: unit test JVM. |
| `android/app/src/test/java/id/gydust/app/ui/editor/RichTextTest.kt` | Test regresi: gaya baris kursor di baris terakhir naskah 3000 baris, ketikan di akhir naskah panjang menjaga gaya lain, jalur cepat tanpa gaya, dan beberapa gaya baris pada pratinjau; batas: unit test JVM. |

### Revisi rilis 1.5.0: ekspor PDF/gambar web, tebal EPUB, dan folder ekspor Android

Penyebab: `wrapRuns` di `canvas.ts` memasukkan run asli (teks masih satu paragraf penuh) untuk token spasi, sehingga tiap spasi menggambar ulang seluruh teks dan hasil PDF/gambar berganda; EPUB menyematkan satu font bobot normal tanpa penjaga, jadi pembaca e-book menebalkan heading dan `<strong>` dengan tebal tiruan yang tampak dobel; `ExportFolder.open` memanggil `DocumentsContract.createDocument` dengan tree URI mentah sehingga provider SAF menolak saat folder masih kosong, dan semua kegagalan memakai pesan umum yang sama.

| File | Ringkasan dan batas |
|---|---|
| `src/lib/canvas.ts` | Cabang token spasi di `wrapRuns` memakai potongan teks spasi sendiri (`{ ...token.run, text: token.text }`) seperti token kata; dipakai bersama oleh ekspor PDF dan gambar PNG/ZIP; batas: tata letak teks canvas. |
| `src/lib/epub.ts` | Saat font disisipkan, `@font-face` memakai `font-weight:400` dan CSS menambahkan `font-synthesis:none` serta aturan `h1,h2,h3,h4,strong,b{font-weight:400;...}` agar e-reader tidak membuat tebal tiruan; tanpa font sisipan bobot tebal tetap bawaan; markup XHTML/OPF tidak berubah; batas: gaya EPUB. |
| `android/.../export/ExportFolder.kt` | `createDocument` memakai document URI induk dari `DocumentsContract.buildDocumentUriUsingTree(tree, getTreeDocumentId(tree))`; berkas bernama sama dipakai ulang lalu ditimpa sehingga tidak ada duplikat; tahap gagal dibedakan (`NO_FOLDER`, `PARENT`, `LIST`, `CREATE`, `OPEN_STREAM`, `WRITE`) dengan pesan masing-masing lewat `ExportDocumentResolver` yang murni; batas: penulisan folder SAF. |
| `src/lib/canvas.test.ts` | Test regresi `wrapRuns`: spasi memakai potongannya sendiri, setiap kata muncul sekali, gaya tebal tetap, kata panjang dipecah per karakter; batas: unit test dengan canvas palsu. |
| `src/lib/epub.test.ts` | Test regresi EPUB: CSS menonaktifkan tebal tiruan saat font disisipkan, tidak mengubah bobot tanpa font, semua item manifest OPF ada di dalam ZIP, dan XHTML tetap seimbang; batas: unit test. |
| `android/app/src/test/java/id/gydust/app/export/ExportFolderTest.kt` | Test regresi tanpa perangkat: berkas bernama sama dipakai ulang tanpa membuat salinan, folder kosong membuat berkas dengan document URI induk (bukan tree URI), dan tiap tahap gagal memberi tahap/pesan berbeda; batas: unit test JVM. |

### Revisi rilis 1.5.0: sesi Google pasif, izin folder cadangan, langkah ekspor web, menu kartu, dan ganti font editor

Penyebab: `refreshConnected`/`silentGoogleToken` memanggil `requestAccessToken({ prompt: "" })` otomatis saat mesin dimuat atau tab kembali tampil sehingga GIS bisa membuka alur pilih akun; efek cadangan otomatis di `App.tsx` dan flush saat halaman ditutup memanggil `writeToFolder` yang meminta izin `requestPermission` otomatis; tombol Kembali langkah huruf `ExportSheet` hanya mengubah `step` tanpa membersihkan `done` sehingga layar "Berkas tersimpan" tetap menutupi langkah format; panel menu di dalam kartu `.book-row` terjebak stacking context kartu lain; editor web dan Android belum punya menu ganti font di menu titik tiga.

| File | Ringkasan dan batas |
|---|---|
| `src/lib/syncEngine.ts` | Tidak ada lagi permintaan token otomatis (`silentGoogleToken` dihapus); token kedaluwarsa hanya menurunkan status dan menampilkan pesan pasif `GOOGLE_SESSION_EXPIRED_MESSAGE` = "Sesi Google habis, tekan Masuk ulang."; 401 menandai sesi habis tanpa memanggil GIS; sambung ulang hanya lewat `beginGoogleLogin` dari tombol pengguna; batas: mesin Drive web. |
| `src/lib/syncEngine.test.ts` | Test regresi: token kedaluwarsa tidak memanggil GIS saat mesin dimuat atau tab kembali tampil, status pasif tampil, sambung ulang hanya lewat aksi pengguna, pesan 401 memakai koma; total 16 test; batas: unit test. |
| `src/screens/Sync.tsx` | Status pasif "Sesi Google habis, tekan Masuk ulang." tampil saat tidak tersambung dan tombol berubah menjadi "Masuk ulang"; teks bantuan menyebut sambung ulang hanya lewat tombol; batas: UI sinkronisasi web. |
| `src/lib/folders.ts` | `ensureFolderPermission(handle, prompt)` hanya memanggil `queryPermission` saat `prompt` false; `folderPermission`/`hasFolderPermission` cek izin tanpa prompt; `writeToFolder` menerima opsi `{ prompt: false }` dan membaca folder memakai cek tanpa prompt; prompt tetap ada untuk aksi pengguna langsung; batas: folder File System Access web. |
| `src/App.tsx` | Cadangan otomatis dan flush saat halaman ditutup mengecek `hasFolderPermission` dulu lalu menulis dengan `prompt: false`; bila izin belum granted cadangan dilewati dan toast status jeda muncul sekali; batas: efek cadangan otomatis. |
| `src/screens/Settings.tsx` | Bagian cadangan otomatis menampilkan status "Izin folder belum diberikan. Cadangan otomatis dijeda..." berdasarkan `folderPermission` tanpa prompt; tombol "Cadangkan sekarang" tetap meminta izin karena aksi pengguna; batas: UI setelan data. |
| `src/lib/folders.test.ts` | Test regresi izin folder: granted tidak meminta prompt, tanpa prompt izin belum diberikan dilewati, aksi pengguna meminta izin sekali, izin ditolak berarti gagal; batas: unit test. |
| `src/components/ExportSheet.tsx` | `backToFormat` membersihkan `done` dan `error` lalu kembali ke langkah format; dipakai tombol Kembali header dan footer sehingga layar selesai tidak menutupi langkah sebelumnya dan dialog tidak tertutup; batas: navigasi langkah ekspor web. |
| `src/components/Menu.tsx`, `src/styles/app.css` | Saat menu terbuka, kartu `.book-row` induk diberi kelas `menu-open` (dan selektor `:has`) dengan `z-index: 80`, sehingga panel menu tampil di atas semua kartu; tidak ada perubahan perilaku menu lain; batas: lapisan menu kartu rak buku. |
| `src/lib/editorFont.ts`, `src/lib/editorFont.test.ts` | Pilihan huruf editor terdiri dari Serif/Sans/Mono dan font milik pengguna; `editorFontPatch` hanya mengubah `font`/`editorFontKey` dan tidak menyentuh `exportFont`; 3 test regresi; batas: logika pilihan font editor. |
| `src/screens/Editor.tsx`, `src/styles/app.css` | Menu titik tiga editor mendapat item "Ganti font" yang membuka dialog pilihan font; memilih langsung menyimpan setelan dan mengubah tampilan editor; batas: menu editor web. |
| `android/.../ui/screens/EditorScreen.kt` | Menu titik tiga editor mendapat item "Ganti font" dengan dialog Serif/Sans/Mono dan font milik pengguna; `editorFamily` ikut dihitung ulang saat `settings.font` berubah; batas: menu editor Android. |

### Revisi rilis 1.5.0: scroll-reveal konsisten, sampul default Android, status sinkron web stabil

Penyebab: (1) web menampilkan `.enter` sebelum observer menandai `is-in` sehingga berkedip, lalu menghapus `is-in` saat item keluar-atas sehingga item beranimasi ulang saat digulir balik; easing masuk bercampur (`EASE_OUT`/spring) dan Android memakai easing berbeda serta `started` hilang saat item LazyColumn keluar komposisi; (2) `BookCover` default memakai `Text` yang ikut `fontScale` sehingga saat ukuran huruf sistem besar huruf awal dan merek meluber/bertabrakan; (3) `syncNow` selalu menulis `busy`/`Menyinkronkan…` sebelum tahu ada perubahan, dan efek signature di `App.tsx` memicu `markLocalChange()` untuk perubahan yang bukan isi.

| File | Ringkasan dan batas |
|---|---|
| `src/lib/reveal.ts`, `src/lib/motion.test.ts` | Logika murni `planRevealEnter`/`planRevealExit` (item pernah terlihat tidak dianimasikan ulang) dan 4 test regresi token durasi/easing 450–600 ms, keluar 180–220 ms, easing lembut, siklus masuk/keluar; batas: logika reveal web. |
| `src/lib/motion.ts`, `src/styles/app.css` | `useScrollReveal` memakai `useLayoutEffect`, melacak `seen` per elemen, menambah `reveal-ready`/`is-seen` agar item belum terlihat tidak berkedip, item yang kembali tampil tanpa animasi masuk ulang, keluar lewat atas memakai 200 ms `--ease-exit`; semua masuk memakai `EASE_SOFT` yang sama dengan Android; reduced motion tetap menampilkan semua item statis; batas: gerak scroll-reveal web. |
| `android/.../ui/components/Motion.kt`, `MotionVisibilityTest.kt` | `entrance()` memakai `LibratamentumEaseSoft`/`LibratamentumEntranceEase`, status pernah terlihat disimpan `rememberSaveable` agar item LazyColumn yang digulir balik tidak beranimasi ulang; test token durasi/easing; tetap menghormati `ANIMATOR_DURATION_SCALE=0`; batas: gerak scroll-reveal Android. |
| `android/.../ui/components/Covers.kt` | `BookCover` default membungkus isi dengan `LocalDensity` `fontScale = 1f` dan `Box.matchParentSize`, huruf awal serta merek `maxLines=1, softWrap=false`, tetap ter-clip di kartu; batas: tampilan sampul default Android. |
| `src/lib/syncEngine.ts`, `src/App.tsx` | `runSync(userInitiated)`: `syncNow()` (pengguna) selalu menampilkan "Menyinkronkan…", `syncInBackground()` hanya menampilkan "Menyinkronkan…" bila ada antrean/unggahan atau tarikan yang mengubah data, tarik tanpa perubahan tidak menyentuh `busy`/`message`/waktu; `pollOnce` yang berubah berakhir "Tersinkron." + waktu; efek signature `App.tsx` hanya memanggil `markLocalChange()` saat signature benar-benar berbeda; batas: mesin sinkron web. |
| `src/lib/syncEngine.test.ts` | 3 test regresi baru: tarik latar tanpa perubahan label tetap, tarik latar berubah menampilkan proses lalu "Tersinkron.", tombol sinkron pengguna menampilkan "Menyinkronkan…"; total 19 test; batas: unit test. |
| `INDEX.md` | Peta dan catatan revisi diperbarui; batas: dokumentasi. |

### Revisi rilis 1.5.0: tebal tiruan EPUB Android

Penyebab: perbaikan EPUB web (`font-weight:400`, `font-synthesis:none`, aturan penjaga heading/`strong`) belum disalin ke `EpubExport.kt`; CSS Android masih memakai `font-weight:normal` tanpa `font-synthesis:none` sehingga e-reader membuat tebal tiruan pada font sisipan.

| File | Ringkasan dan batas |
|---|---|
| `android/.../export/EpubExport.kt` | `style(embedded)` kini sama dengan web: saat font disipan, `@font-face` memakai `font-weight:400`, `body` mendapat `font-weight:400;font-synthesis:none;-webkit-font-synthesis:none;`, dan ada aturan `h1,h2,h3,h4,strong,b{font-weight:400;font-synthesis:none;-webkit-font-synthesis:none;}`; tanpa font sisipan CSS tidak berubah; markup XHTML/OPF tidak diubah; batas: gaya EPUB Android. |
| `android/app/src/test/java/id/gydust/app/export/ExportFormatsTest.kt` | 2 test regresi baru: CSS dengan font sisipan memuat `@font-face` `font-weight:400`, penjaga `body`, dan penjaga heading/`strong`; CSS tanpa font tidak memuat `@font-face`/`font-synthesis`/`font-weight:400` dan tetap memakai tumpukan Georgia; batas: unit test JVM. |

## Tahap 0 impor buku 7 format (rilis 1.6.0, web + Android)

| File | Ringkasan dan batas |
|---|---|
| `src/lib/import/types.ts` | Baru. Kontrak impor: `ImportFormat`, `IMPORT_FORMATS`, `IMPORT_LIMITS` (teks 10 MB, paket 50 MB, gambar 20 MB, 30 halaman OCR, 5.000 entri ZIP, 200 MB isi ZIP, 5 juta karakter, judul 120), `ImportChapter`, `ImportDraft`, `ImportError`; batas: tipe dan konstanta saja, tanpa pembaca berkas. |
| `src/lib/import/plain.ts` | Baru. `formatFromFilename`, `maxBytesFor`, `titleFromFilename`, `cleanBookTitle`, `cleanChapterTitle`, `normalizeChapter`, `normalizeChapters`, `assertHasContent`, `assertTextBudget`, `makeDraft`, `fingerprintBytes` (SHA-256, cadangan FNV tanpa SubtleCrypto); batas: hanya utilitas bersama, pembaca format ada di tahap berikutnya. |
| `src/lib/store.tsx` | `ImportInput` dan aksi `importBook`: satu commit membuat buku biasa (`b-…`), bab berurutan (`c-…`, tanpa volume, `markdown: false`, gaya dinormalisasi), `lastDocId` ke bab pertama, sampul data URL diterima apa adanya; menolak naskah tanpa teks dengan `ImportError`; batas: impor data saja, tidak mengubah sinkronisasi/ekspor. |
| `src/lib/import/contract.test.ts` | Baru. Test kerangka: deteksi 7 format + ekstensi asing, path nama berkas, batas ukuran per format, judul dari nama berkas, normalisasi gaya, naskah kosong dan terlalu panjang ditolak; batas: unit test logika kontrak. |
| `android/.../import/ImportModels.kt` | Baru. Cermin kontrak web: `ImportLimits`, `ImportException`, `ImportChapter`, `ImportBookInput`, `ImportDraft`, `importFormatFromFilename`, `importMaxBytes`, `importTitleFromFilename`, `cleanBookTitle`, `normalizeImportChapter(s)`, `makeImportDraft`, `buildImportedData` (buku + bab berurutan + `lastDocId`, tanpa menambah statistik harian); batas: logika murni tanpa Android. |
| `android/.../data/StoreImport.kt` | Baru. `StoreImport.importBook`: satu `store.update` menyimpan buku dan semua bab, lalu sampul opsional lewat `setBookCover`; kegagalan sampul tidak membatalkan buku; batas: penyimpanan saja. |
| `android/.../data/LibratamentumStore.kt` | Tambah `importBook(input: ImportBookInput): String` lewat `StoreImport`; batas: facade store, operasi lain tidak berubah. |
| `android/app/src/test/java/id/gydust/app/import/ImportContractTest.kt` | Baru. Test kerangka Android: deteksi format, batas ukuran, judul, normalisasi gaya bab, penolakan naskah kosong/terlalu panjang, `buildImportedData` menghasilkan buku biasa dengan bab berurutan dan `lastDocId`; batas: unit test JVM. |

## Tahap 1 impor buku 7 format (rilis 1.6.0, web + Android): TXT, Markdown, HTML

| File | Ringkasan dan batas |
|---|---|
| `src/lib/import/lines.ts` | Baru. `InlineRun`, `ImportLine`, `assembleLines` (baris bergaya → teks bab + `StyleSpan`, baris = paragraf dipisah `\n`), `chaptersFromLines`; batas: penyusun bersama, tanpa pembaca berkas. |
| `src/lib/import/text.ts` | Baru. `decodeText` (UTF-16/UTF-8 BOM, fallback windows-1252), `readTxtText`: pecah bab dari baris `BAB/Chapter/Bagian/Part/Prolog/Epilog`, rapatkan baris kosong, teks polos tanpa gaya; batas: TXT saja. |
| `src/lib/import/markdown.ts` | Baru. `parseMarkdownInline`, `readMarkdownText`: front matter `title/author/indic`, bab dari heading teratas, subheading → `HEADING`, kutipan, daftar (termasuk bernomor → `BULLET`), kode inline/blok, pemisah → `* * *`, tautan/gambar diambil teksnya; batas: tanpa tabel dan gambar. |
| `src/lib/import/html.ts` | Baru. `readHtmlText` memakai `DOMParser`: judul `<title>`/h1, penulis `<meta name=author>`, bab dari heading teratas, `p/blockquote/ul/ol/pre/hr`, tebal/miring/kode, `script/style` dibuang; batas: tanpa gambar, tautan, dan warna. |
| `src/lib/import/index.ts` | Baru. `readImportFile(fileName, bytes, options)`: deteksi format, tolak 0 byte/ekstensi asing/terlalu besar, hitung sidik SHA-256, arahkan ke pembaca TXT/Markdown/HTML; format lain ditolak sebagai belum didukung sampai tahapnya; batas: orkestrasi pembaca web. |
| `src/lib/import/__fixtures__/sample.txt`, `sample.md`, `sample.html` | Fixture contoh tiga format teks; batas: data uji saja. |
| `src/lib/import/readers.test.ts` | Baru. Test TXT, Markdown, HTML: pecah bab, judul/penulis, gaya (tebal, miring, kutipan, butir, heading, kode), pemisah, script dibuang, BOM/Windows-1252, berkas kosong/terlalu besar/ekstensi asing; batas: unit test Vitest. |
| `android/.../import/ImportLines.kt` | Baru. Cermin `lines.ts`: `InlineRun`, `ImportLine`, `assembleImportLines`, `chaptersFromImportLines`; batas: penyusun bersama. |
| `android/.../import/ImportText.kt` | Baru. `decodeImportText`, `readTxtImport` dengan aturan penanda bab yang sama dengan web; batas: TXT saja. |
| `android/.../import/ImportMarkdown.kt` | Baru. `parseMarkdownInline`, `readMarkdownImport` dengan aturan sama dengan web; batas: tanpa tabel dan gambar. |
| `android/.../import/ImportHtml.kt` | Baru. `readHtmlImport` memakai Jsoup (MIT): aturan blok dan gaya sama dengan web; batas: tanpa gambar, tautan, warna. |
| `android/.../import/ImportReader.kt` | Baru. `importFingerprint` (SHA-256), `readImport(fileName, bytes, fingerprint)`: validasi format/ukuran/0 byte lalu arahkan ke pembaca TXT/Markdown/HTML; format lain menyusul; batas: orkestrasi pembaca Android. |
| `android/app/build.gradle.kts` | Tambah dependensi `org.jsoup:jsoup:1.18.3` (MIT) untuk pembaca HTML; batas: dependensi saja, signing tidak berubah. |
| `android/app/src/test/resources/import/sample.*` | Fixture contoh TXT, Markdown, HTML untuk test Android; batas: data uji. |
| `android/app/src/test/java/id/gydust/app/import/ImportReadersTest.kt` | Baru. Test TXT, Markdown, HTML Android setara web, termasuk BOM/Windows-1252, berkas kosong/terlalu besar, ekstensi asing; batas: unit test JVM. |

## Tahap 2 impor buku 7 format (rilis 1.6.0, web + Android): DOCX, EPUB, sampul

| File | Ringkasan dan batas |
|---|---|
| `src/lib/import/package.ts` | Baru. `readImportZip` (buka paket + batas 5.000 entri/200 MB isi, tolak ZIP rusak/kosong), `zipEntry` tanpa peduli huruf besar, `coverDataUrl` (data URL JPEG/PNG/WebP/GIF), `mimeFromName`; batas: hanya paket ZIP dan sampul, dipakai DOCX/EPUB web. |
| `src/lib/import/docx.ts` | Baru. `readDocxBytes`: baca `word/document.xml`, `styles.xml` (heading/outline), `docProps/core.xml` (judul/penulis), paragraf, heading, butir (`w:numPr`), tebal/miring/kode; bab dipecah pada heading teratas; sampul dari `docProps/thumbnail.jpeg/png`; batas: tabel, gambar isi, catatan kaki, dan header/footer tidak diimpor. |
| `src/lib/import/epub.ts` | Baru. `readEpubBytes`: tolak EPUB ber-DRM (`encryption.xml`), baca `container.xml`, OPF (judul, penulis, manifest, spine, sampul `cover-image`/`meta cover`/nama cover), tiap XHTML spine jadi bab (satu spine dipecah per heading) memakai `parseHtmlDocument`; batas: gambar, CSS, catatan kaki, dan nav dokumen tidak diimpor. |
| `src/lib/import/html.ts` | Refaktor: ekspor `parseHtmlDocument`, `htmlBlocksToRawChapters`, `htmlBlockToLine` supaya dipakai EPUB; perilaku pembaca HTML tidak berubah. |
| `src/lib/import/index.ts` | Arahkan `docx` dan `epub` ke pembaca baru; format PDF dan gambar masih ditolak sampai tahapnya. |
| `src/lib/import/formats.test.ts` | Baru. Test DOCX (metadata, bab, heading, butir, tebal/miring, thumbnail, tanpa isi/rusak) dan EPUB (metadata, bab spine, satu spine, sampul, DRM, rusak) dengan fixture ZIP dibentuk di test; batas: unit test Vitest (jsdom). |
| `android/.../import/ImportZip.kt` | Baru. `readImportZip` (ZipInputStream, batas 5.000 entri/200 MB isi, tolak paket rusak/kosong), `zipEntryOf`; batas: pembaca paket saja. |
| `android/.../import/ImportXml.kt` | Baru. Pembantu XML berbasis Jsoup (`parseImportXml`, nama lokal tag/atribut tanpa awalan namespace) supaya DOCX/EPUB bisa diuji di JVM; batas: utilitas XML saja. |
| `android/.../import/ImportHtml.kt` | Refaktor: ekspor `HtmlBlock`, `ParsedHtml`, `parseHtmlImport`, `htmlBlocksToRawChapters`, `htmlBlockToImportLine` untuk dipakai EPUB; perilaku pembaca HTML tidak berubah. |
| `android/.../import/ImportDocx.kt` | Baru. `readDocxImport`: aturan sama dengan DOCX web (heading, butir, tebal/miring/kode, judul/penulis core.xml, thumbnail sampul); batas: sama dengan web. |
| `android/.../import/ImportEpub.kt` | Baru. `readEpubImport`: aturan sama dengan EPUB web (tolak DRM, OFP/manifest/spine/sampul, XHTML per bab atau pecah heading bila satu spine); batas: sama dengan web. |
| `android/.../import/ImportReader.kt` | Arahkan `docx` dan `epub` ke pembaca baru; PDF dan gambar menyusul. |
| `android/app/src/test/java/id/gydust/app/import/ImportBinaryTest.kt` | Baru. Test DOCX/EPUB Android (ZIP dibentuk dengan ZipOutputStream): metadata, bab, heading, butir, gaya, sampul, EPUB satu spine, DRM, paket rusak; batas: unit test JVM. |

## Tahap 3 impor buku 7 format (rilis 1.6.0, web + Android): PDF + sampul

| File | Ringkasan dan batas |
|---|---|
| `src/lib/import/pdf.ts` | Baru. `readPdfBytes` memakai pdf.js legacy (Apache-2.0, worker dibundel dari teks `?raw` lewat Blob URL), `pdfItemsToLines` menyusun baris dari posisi potongan teks, `buildPdfDraft` memecah bab dari penanda BAB/Chapter/Bagian/Prolog/Epilog; metadata judul/penulis dari Info PDF; halaman 1 dirender jadi sampul JPEG ≤ 600 px (opsional, gagal = tanpa sampul); PDF pindai dan berkata sandi ditolak; batas: hanya teks & paragraf, tanpa gambar/kolom. |
| `src/lib/import/pdf.test.ts` | Baru. Test pdf.js: penggabungan potongan sebaris, baca PDF berteks + metadata + bab, tolak PDF pindaian, PDF rusak, dan draf satu bab; batas: unit test Vitest (node). |
| `src/lib/import/text.ts` | Ekspor `looksLikeHeading` agar dipakai pembaca PDF; perilaku TXT tidak berubah. |
| `src/lib/import/index.ts` | Arahkan `pdf` ke `readPdfBytes` dengan progres per halaman; tambah opsi `onProgress`; paket `pdfjs-dist` ditambah di `package.json`/lockfile (dependensi `tesseract.js` ikut tercatat untuk tahap 4). |
| `android/.../import/ImportPdf.kt` | Baru. `buildPdfImportDraft` (logika murni: teks per halaman → bab, tolak PDF tanpa lapisan teks), `readPdfImport` memakai PdfBox-Android (Apache-2.0) untuk teks + metadata dan `PdfRenderer` untuk sampul JPEG ≤ 600 px (butuh konteks; gagal = tanpa sampul); PDF berkata sandi/rusak ditolak. |
| `android/.../import/ImportReader.kt` | Tambah parameter `context` opsional dan arahkan `pdf` ke `readPdfImport`; pemanggil JVM tetap bisa memakai default null. |
| `android/.../MainActivity.kt` | Panggil `PDFBoxResourceLoader.init(applicationContext)` sekali saat aktivitas dibuat; batas: inisialisasi sumber daya PdfBox saja. |
| `android/app/build.gradle.kts` | Tambah `com.tom-roush:pdfbox-android:2.0.27.0` (Apache-2.0); signing tidak diubah. |
| `android/app/src/test/java/id/gydust/app/import/ImportPdfTest.kt` | Baru. Test logika PDF Android: pecah bab, satu bab tanpa penanda, tolak teks kosong, teruskan sampul; batas: ekstraksi PdfBox/PdfRenderer diuji di perangkat. |

## Tahap 4 impor buku 7 format (rilis 1.6.0, web + Android): OCR gambar lokal

| File | Ringkasan dan batas |
|---|---|
| `src/lib/import/ocr.ts` | Baru. `readImageBytes` dan `readImageList` (maks. 30 gambar) memakai Tesseract.js (Apache-2.0) yang dimuat dinamis; worker, inti WASM SIMD LSTM, dan data bahasa `ind`/`eng` diambil dari `public/ocr/` aplikasi sendiri (tanpa server); bahasa `ind+eng`/`ind`/`eng`; batalkan lewat `AbortSignal` (worker dihentikan); `buildOcrDraft` memecah bab dari penanda BAB/Chapter/Prosa/Epilog; magic bytes PNG/JPEG/WebP divalidasi; teks kosong/gambar rusak ditolak; batas: hanya teks polos, tanpa tata letak. |
| `public/ocr/` | Berkas lokal OCR: `worker.min.js`, `tesseract-core-simd-lstm.wasm.js` + `.wasm`, `ind.traineddata`, `eng.traineddata` (lisensi Apache-2.0; data dari `tessdata_fast`). Batas: butuh peramban dengan WebAssembly SIMD; berkas ikut disalin ke `dist/ocr/` saat build. |
| `src/lib/import/ocr.test.ts` | Baru. Test OCR dengan mesin tiruan: pecah bab, bahasa bawaan `ind+eng` dan pilihan `eng`, tolak gambar rusak tanpa memanggil OCR, tolak teks kosong, pembatalan, banyak gambar jadi satu buku, batas 30 gambar; batas: mesin Tesseract asli diuji manual di peramban. |
| `src/lib/import/index.ts` | Arahkan `image` ke OCR dan ekspor `readImageList`, `buildOcrDraft`, `OcrLanguage`; `package.json`/lockfile memuat `tesseract.js`. |
| `android/.../import/ImportOcr.kt` | Baru. `assertImageMagic`, `buildOcrImportDraft` (logika murni), `readImageImport` dan `readImagesImport` (maks. 30 gambar) memakai ML Kit Text Recognition v2 model Latin bundled (lisensi ML Kit, offline, tanpa jaringan); batas: tulisan tangan/non-Latin tidak dikenali, pipeline ML Kit diuji di perangkat. |
| `android/.../import/ImportReader.kt` | Arahkan `image` ke `readImageImport` dengan konteks aplikasi; batas: orkestrasi format. |
| `android/app/build.gradle.kts` | Tambah `com.google.mlkit:text-recognition:16.0.1`; signing tidak diubah. |
| `android/app/src/test/java/id/gydust/app/import/ImportOcrTest.kt` | Baru. Test logika OCR Android: pecah bab, satu bab tanpa penanda, teks kosong ditolak, magic bytes PNG/JPG dan penolakan berkas lain; batas: ML Kit diuji di perangkat. |
| `docs/impor-ocr-android.md` | Baru. Catatan metode, bukti benchmark publik (SIBGRAPI 2025, perbandingan perangkat yang sama Dynamsoft, dokumentasi ML Kit), keterbatasan (tidak diuji di perangkat, benchmark tidak khusus Indonesia, lisensi ML Kit), dan cara ganti ke Tesseract4Android; batas: dokumentasi keputusan. |

## Tahap 5 impor buku 7 format (rilis 1.6.0, web + Android): UI impor

| File | Ringkasan dan batas |
|---|---|
| `src/components/ImportSheet.tsx` | Baru. Lembar impor web: tombol Pilih berkas (satu dokumen atau beberapa gambar PNG/JPG/WebP), pilihan bahasa OCR, validasi ekstensi/ukuran/jumlah (30 gambar), progres halaman, tombol Batal (AbortController), pratinjau sebelum simpan (sampul ekstraksi, peringatan format, daftar bab + jumlah kata, judul & penulis bisa diubah), tujuan Buku baru atau tambah ke buku yang ada, peringatan impor ganda dari sidik SHA-256 di kunci lokal `libratamentum.impor` (tidak ikut sinkron) dengan centang "Tetap impor", selesai + Buka buku; batas: UI impor web, logika baca di lib/import. |
| `src/lib/store.tsx` | Tambah `appendImportedChapters(bookId, chapters)`: menambah bab hasil impor berurutan di akhir buku yang ada tanpa mengubah bab lama; batas: aksi store, skema data tidak berubah. |
| `src/screens/Library.tsx`, `src/styles/app.css` | Tambah tombol Impor buku (ikon FileUp) di bilah atas Pustaka dan pasang `ImportSheet`; tambah gaya kecil pratinjau impor; batas: UI pustaka, fitur lain tidak berubah. |
| `android/.../data/StoreImport.kt`, `LibratamentumStore.kt` | Tambah `appendImportedChapters` / `StoreImport.appendToBook`: menambah bab hasil impor di akhir buku yang ada (gaya dinormalisasi, urutan lanjut, statistik harian tidak berubah); batas: penyimpanan saja. |
| `android/.../ui/components/ImportDialog.kt` | Baru. Dialog impor Android: pemilih berkas (OpenMultipleDocuments, baca lewat contentResolver + nama berkas), validasi ekstensi/ukuran/jumlah, baca pakai coroutine IO dengan progres dan tombol Batal (job.cancel), OCR multi-gambar berurutan, pratinjau (sampul ByteArray, peringatan, jumlah kata, judul/penulis, tujuan Buku baru/tambah ke buku, daftar bab), pencegahan impor ganda lewat SharedPreferences `libratamentum_impor`, selesai + Buka buku; batas: UI impor Android, logika baca di package import. |
| `android/.../ui/screens/LibraryScreen.kt` | Tambah tombol Impor buku (Icons.Default.FileUpload) di bilah atas Pustaka dan tampilkan `ImportDialog`; batas: UI pustaka, fitur lain tidak berubah. |

## Tahap 6 impor buku 7 format (rilis 1.6.0): versi dan penutup

| File | Ringkasan dan batas |
|---|---|
| `android/app/build.gradle.kts` | `versionCode` 15 → 16, `versionName` "1.5.0" → "1.6.0"; signing dan konfigurasi lain tidak berubah. |
| `package.json`, `package-lock.json` | Versi 1.5.0 → 1.6.0 (dependensi `pdfjs-dist` dan `tesseract.js` sudah masuk di tahap 3/4). |
| `src/screens/Settings.tsx`, `src/components/Shell.tsx`, `android/.../SettingsScreen.kt` | Teks versi tampilan menjadi 1.6.0; batas: teks tampilan saja. |
| `INDEX.md` | Tambah bagian tahap 6 (versi) dan catatan rilis 1.6.0; riwayat lama tidak dihapus. |

## Perbaikan web Setelan bug #19 dan #20 (rilis 1.6.1)

| File | Ringkasan dan batas |
|---|---|
| `src/lib/reveal.ts`, `src/lib/motion.ts`, `src/lib/motion.test.ts` | `planRevealExit` menerima opsi `stayFull`: elemen `.enter--stay` tidak pernah memudar/bergeser sendiri saat keluar layar (`is-leaving`/`is-out` dilewati), tetap penuh selama terbaca; scroll-reveal layar lain tidak berubah. Tambah 1 test untuk opsi ini. Batas: logika reveal web. |
| `src/screens/Settings.tsx`, `src/styles/app.css` | Kartu dan label Setelan memakai `enter enter--stay` (#20). Tambah lapisan pudar tepi tetap `.settings-edge-fade` atas dan bawah dengan tinggi 20px, warna latar tema `--bg`, tanpa menangkap sentuhan; pudar atas baru tampil setelah halaman digulir, transisi dimatikan saat reduced motion (#19). Batas: hanya layar Setelan web. |
| `package.json`, `package-lock.json`, `android/app/build.gradle.kts`, `src/screens/Settings.tsx`, `src/components/Shell.tsx`, `android/.../SettingsScreen.kt` | Versi 1.6.1 dan `versionCode` 17; signing tidak berubah. |
| `INDEX.md` | Tambah bagian perbaikan bug #19 dan #20. |


## Uji stress, audit visual, dan rilis 1.7.0

| File | Ringkasan dan batas |
|---|---|
| `src/lib/store.tsx`, `src/lib/backup.ts`, `src/lib/export.ts`, `src/lib/import/*` | Tidak diubah. Diuji di peramban sungguhan: 300 paragraf satu bab, simpan, muat ulang, ekspor Markdown/TXT/HTML/DOCX/EPUB/PDF, impor balik kelima format berteks utuh, hapus buku ke Sampah lalu pulihkan, dan merge strict newest (hapus menang, suntingan lebih baru menang, pulihkan menang atas tombstone). PDF ekspor berupa gambar tanpa lapisan teks, jadi impor balik PDF ditolak dengan pesan OCR; tidak diubah. |
| `src/styles/app.css` | Perbaikan navigasi bawah: aturan `:root[data-display="desktop-mobile"] .bottom-nav` dinaikkan spesifisitasnya supaya `left: 50%` dan `transform: translateX(-50%)` tidak dikalahkan aturan dasar; sebelumnya bilah navigasi bergeser setengah lebar ke kiri di mode desktop-mobile. |
| `android/.../data/StoreChapters.kt` | `updateChapterTitle` berhenti lebih awal bila judul sama, jadi membuka bab tidak menaikkan `updatedAt` bab/buku dan tidak membuat versi lama menang saat sinkronisasi strict newest. |
| `android/app/build.gradle.kts`, `package.json`, `package-lock.json`, `src/screens/Settings.tsx`, `src/components/Shell.tsx`, `android/.../ui/screens/SettingsScreen.kt` | Versi 1.7.0 dan `versionCode` 25; signing dan konfigurasi lain tidak berubah. |
| `INDEX.md` | Tambah bagian uji stress, audit visual, dan rilis 1.7.0. |

### Audit Android tanpa emulator

Layar `LibraryScreen.kt`, `LibraryCards.kt`, `LibraryList.kt`, `BookScreen.kt`, `EditorScreen.kt`, `TrashScreen.kt`, `SettingsScreen.kt` diperiksa: `entrance` memakai `graphicsLayer` dan `LaunchedEffect(motion, positionKnown, inViewport)` dengan status `rememberSaveable` per item `LazyColumn`, tidak ada `animateItemPlacement` maupun animasi yang dipicu ulang oleh recompose; temuan yang diperbaiki hanya `updateChapterTitle` di atas.

## Ganti Client ID Google Android dan rilis 1.7.1

| File | Ringkasan dan batas |
|---|---|
| `android/gradle.properties` | `libratamentum.googleClientId` diganti ke Client ID OAuth Desktop app baru `555058152873-1pbum84tleg639lbso1gsupg2ec5h3jp.apps.googleusercontent.com` (lalu ke `91905330576-4ku4q4qaeo1jc46uekca44rgeoek3fch.apps.googleusercontent.com` di 1.7.2). Login Google Android membaca ID lewat `BuildConfig.GOOGLE_CLIENT_ID`; secret tetap dari `LIBRATAMENTUM_GOOGLE_CLIENT_SECRET`. Client ID web tidak diubah. |
| `android/app/build.gradle.kts`, `package.json`, `package-lock.json`, `src/screens/Settings.tsx`, `src/components/Shell.tsx`, `android/.../ui/screens/SettingsScreen.kt` | Versi 1.7.1 dan `versionCode` 26; signing dan konfigurasi lain tidak berubah. |
| `INDEX.md` | Tambah bagian ganti Client ID Google Android dan rilis 1.7.1. |

## Pindah ke OAuth client Desktop project "Gydust Projects" dan rilis 1.7.2

| File | Ringkasan dan batas |
|---|---|
| `android/gradle.properties` | `libratamentum.googleClientId` diganti ke `91905330576-4ku4q4qaeo1jc46uekca44rgeoek3fch.apps.googleusercontent.com` (OAuth Desktop app project "Gydust Projects"). Secret tetap dari GitHub secret `LIBRATAMENTUM_GOOGLE_CLIENT_SECRET` lewat workflow yang sama. Client ID web tidak diubah. |
| `android/app/build.gradle.kts`, `package.json`, `package-lock.json`, `src/screens/Settings.tsx`, `src/components/Shell.tsx`, `android/.../ui/screens/SettingsScreen.kt` | Versi 1.7.2 dan `versionCode` 27; signing dan konfigurasi lain tidak berubah. |
| `INDEX.md` | Tambah bagian pindah ke OAuth client Desktop project baru dan rilis 1.7.2. |

## Backend sesi Google web: refresh token di cookie HttpOnly (rilis 1.7.4)

Penyebab: OAuth app masih berstatus Testing sehingga refresh token Google berumur 7 hari, dan client secret tidak boleh ada di JavaScript peramban. Login web pindah ke Authorization Code + PKCE lewat redirect, ditukar di Vercel Functions.

| File | Ringkasan dan batas |
|---|---|
| `api/auth/token.ts` | Baru. `POST /api/auth/token`: terima `code`, `redirectUri`, `codeVerifier`; tukar ke Google memakai client ID/secret dari env var server; simpan refresh token di cookie `gydust_session` (HttpOnly, Secure, SameSite=Lax, Max-Age 30 hari) terenkripsi AES-256-GCM; balas `accessToken` + `expiresAt` saja; `Cache-Control: no-store`. |
| `api/auth/refresh.ts` | Baru. `POST /api/auth/refresh`: baca dan dekripsi cookie, minta access token baru ke Google; simpan refresh token pengganti bila Google memutarnya; 401 + hapus cookie bila cookie tidak ada/rusak/ditolak Google; 502 tanpa hapus cookie bila Google 5xx; 503 bila env belum lengkap; hanya mengembalikan access token. |
| `api/auth/logout.ts` | Baru. `POST /api/auth/logout`: hapus cookie sesi dengan `Max-Age=0`, `no-store`. |
| `api/_lib/session.ts` | Baru. Enkripsi/dekripsi cookie AES-256-GCM (`v1.iv.cipher`), validasi `GYDUST_SESSION_SECRET` 32 byte base64, pembacaan/penulisan atribut cookie. |
| `api/_lib/google.ts` | Baru. `exchangeAuthorizationCode`, `refreshGoogleAccessToken`, pesan galat Google yang aman; client secret hanya dikirim ke endpoint token Google dari server. |
| `api/_lib/env.ts` | Baru. Membaca `GOOGLE_CLIENT_ID`/`VITE_GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`/`GYDUST_GOOGLE_CLIENT_SECRET`, dan `GYDUST_SESSION_SECRET`. |
| `api/_lib/http.ts` | Baru. Respons JSON `Cache-Control: no-store`, tolak non-POST (405), tolak Origin asing (403). |
| `src/lib/syncEngine.ts` | Login Google berubah ke Authorization Code + PKCE (`beginGoogleLogin` mengalihkan halaman, `completeGoogleLogin` menukar kode ke `/api/auth/token`); access token hanya di memori; token kedaluwarsa/401 memanggil `/api/auth/refresh`; 401 dari refresh menampilkan `GOOGLE_SESSION_EXPIRED_MESSAGE`; galat jaringan/5xx menjadi `ServiceError` yang ditampilkan, bukan diabaikan; `disconnectGoogle` memanggil `/api/auth/logout`; token lama di IndexedDB tidak dipakai lagi. |
| `src/App.tsx` | Menyelesaikan login Google setelah redirect, mengaktifkan `provider: "drive"`, dan menampilkan galat backend di setelan; pengalihan Dropbox lama tetap. |
| `src/screens/Sync.tsx` | Login Google mengalihkan halaman (tanpa GIS); teks status menjelaskan sesi cookie dan refresh otomatis lewat server. |
| `tsconfig.json` | `include` ditambah `api` supaya fungsi server ikut typecheck. |
| `.env.example` | Tambah contoh `GYDUST_SESSION_SECRET` dan `GOOGLE_CLIENT_SECRET` (server saja), plus catatan `VITE_GOOGLE_CLIENT_ID`. |
| `src/lib/syncEngine.test.ts` | Test diubah ke alur PKCE + backend: redirect tanpa client secret, kirim code+verifier ke `/api/auth/token`, access token tidak masuk localStorage, state salah ditolak, 503 backend menampilkan pesan, pulih lewat `/api/auth/refresh`, 401 → sesi habis, logout memanggil `/api/auth/logout`; 26 test. |
| `api/_tests/session.test.ts`, `api/_tests/auth.test.ts` | Baru. 23 test unit: enkripsi/dekripsi cookie, cookie rusak/kunci salah, atribut HttpOnly/Secure/SameSite, handler token/refresh/logout dengan jaringan Google tiruan, rotasi refresh token, 401/502/503, 405/403, tidak ada refresh token di balasan, `Cache-Control: no-store`. |
| `RULE.md`, `INDEX.md` | Aturan sesi web dan peta file diperbarui untuk backend sesi Google. |

## Tautan donasi Trakteer dan rilis 1.7.5

| File | Ringkasan dan batas |
|---|---|
| `src/screens/Settings.tsx` | Kartu Tentang: blok "Dukung Gydust" dengan kalimat bahwa Gydust tetap gratis tanpa iklan dan tautan Trakteer yang terbuka di tab baru (`target="_blank" rel="noopener noreferrer"`), memakai gaya kartu yang ada; teks versi 1.7.5. |
| `src/components/Shell.tsx` | Teks versi sidebar menjadi 1.7.5. |
| `android/.../ui/screens/SettingsMoreSection.kt` | Kartu Tentang: blok "Dukung Gydust" dan tombol "Buka Trakteer" yang membuka tautan lewat `openUrl` (Intent `ACTION_VIEW` ke peramban, bukan WebView). |
| `android/.../ui/screens/SettingsScreen.kt` | `GYDUST_VERSION` menjadi "1.7.5". |
| `android/app/build.gradle.kts`, `package.json`, `package-lock.json` | Versi 1.7.5 dan `versionCode` 30; signing dan konfigurasi lain tidak berubah. |
| `INDEX.md` | Tambah bagian tautan donasi Trakteer dan rilis 1.7.5. |

## Perbaikan bug T1: perubahan cloud non-bab hilang di web (rilis 1.7.6)

Penyebab: `mergeReport` hanya menghitung buku/bab/riwayat baru atau berubah. Perubahan lain dari cloud (penghapusan, statistik harian, setelan portabel, tombstone) tidak dianggap perubahan, sehingga `applySync` di `src/lib/store.tsx` tidak menyimpan hasil gabung dan dorongan berikutnya menimpa cloud.

| File | Ringkasan dan batas |
|---|---|
| `src/lib/backup.ts` | `mergeReport` ikut menghitung item yang dihapus (buku/bab/riwayat), statistik harian, setelan portabel (profil, frasa, target, huruf ekspor, `portableUpdatedAt`), dan tombstone lewat `countRemoved`, `dailyKey`, `stoneKey`, `portableKey`; teks laporan menyebut jenis perubahan itu. Hanya logika laporan gabung; aturan gabung tidak berubah. |
| `src/lib/backup.test.ts` | Tambah blok `mergeReport: perubahan selain bab dan buku` (setelan, statistik, tombstone dari cloud dianggap perubahan; data sama bukan perubahan). |
| `android/app/build.gradle.kts`, `package.json`, `package-lock.json`, `src/screens/Settings.tsx`, `src/components/Shell.tsx`, `android/.../ui/screens/SettingsScreen.kt` | Versi 1.7.6 dan `versionCode` 31; signing dan konfigurasi lain tidak berubah. |
| `INDEX.md` | Tambah bagian perbaikan bug T1 dan rilis 1.7.6. |

## Perbaikan sinkron Drive Android: tulis hanya bila berbeda dan gagal 412 (rilis 1.7.7)

Penyebab: `syncNow` berhenti mendorong saat `pending` false, sehingga data lokal yang lebih baru atau perubahan yang belum punya penanda antrean tidak pernah ditulis; sebaliknya, tanpa perbandingan isi, dorongan bisa menulis ulang berkas yang isinya sama. Sekarang `syncNow` selalu membaca dan menggabungkan isi Drive, lalu menulis hanya bila isi lokal hasil gabung berbeda dari berkas di Drive (atau berkas belum ada). Tulis tetap memakai `If-Match`, 412 diulang tarik -> gabung -> tulis maksimal 3 kali, dan rencana cadangan berkas per perangkat tetap berlaku bila `If-Match` tidak didukung.

| File | Ringkasan dan batas |
|---|---|
| `android/.../sync/SyncEngine.kt` | `EngineHost.sameContent` (bawaan: bandingkan JSON), `syncNow` selalu memakai jalur baca-gabung-tulis, dan `pushWithCas` melewati tulis bila isi berkas target sudah sama dengan data lokal hasil gabung; batas: mesin Drive Android. |
| `android/.../data/StoreBackup.kt`, `GydustStore.kt`, `sync/SyncManager.kt` | Tambah `sameSyncContent`/`syncSignature`: sidik data yang ikut sinkron (buku dengan sampul tertanam, bab, riwayat, statistik, tombstone, setelan portabel) tanpa setelan perangkat; dipakai `EngineHost.sameContent`; batas: perbandingan isi sebelum tulis. |
| `android/app/src/test/java/id/gydust/app/sync/SyncEngineTest.kt` | Skenario 412 memakai bab lokal yang lebih baru supaya dorongan benar-benar terjadi; ekspektasi 2 PUT, hasil gabung, dan perlindungan data web tetap diuji. Batas: unit test JVM. |
| `android/app/build.gradle.kts`, `package.json`, `package-lock.json`, `src/screens/Settings.tsx`, `src/components/Shell.tsx`, `android/.../ui/screens/SettingsScreen.kt` | Versi 1.7.7 dan `versionCode` 32; signing dan konfigurasi lain tidak berubah. |
| `INDEX.md` | Tambah bagian perbaikan sinkron Drive Android dan rilis 1.7.7. |

## Perbaikan bug tingkat sedang: urutan Drive, galat polling, kunci LAN, backup (rilis 1.7.8)

Ringkasan: `DriveFile.listItems` mengurutkan berkas dengan waktu RFC3339 terbaru dan urutan itu dipakai saat memilih berkas kanonik; `pollOnce` web melaporkan galat jaringan/5xx/401 ke status; sesi `LanSync` dilindungi satu kunci untuk start/stop/handle tanpa menahan kunci saat kerja jaringan; `android:allowBackup="false"` tetap mematikan backup otomatis berkas sensitif (sudah dari 1.7.7, kini dicatat).

| File | Ringkasan dan batas |
|---|---|
| `android/.../sync/DriveFile.kt` | `listItems` mengurutkan `Item` dari `modifiedDate` terbaru (parse RFC3339 agar offset zona waktu benar, tanggal kosong di belakang, tie-break stabil); `readAll`/pemilihan berkas kanonik memakai urutan itu. Batas: klien Drive Android. |
| `android/app/src/test/java/id/gydust/app/sync/DriveFileTest.kt`, `SyncEngineTest.kt` | Tes urutan lintas halaman dan offset waktu, urutan `readAll`, serta pemilihan berkas kanonik terbaru untuk `If-Match`. Batas: unit test JVM. |
| `src/lib/syncEngine.ts`, `src/lib/syncEngine.test.ts` | Perilaku `pollOnce` yang sudah melaporkan galat non-401 diuji: error jaringan dan 5xx masuk `lastError`/`updateSync`, lalu polling berikutnya pulih; batas: tes web. |
| `android/.../sync/LanSync.kt` | Satu `lock` melindungi `server`, `store`, `pairingCode`, `discoveryManager`, `registration`, `acceptJob`, dan perubahan state saat start/stop/handle; callback mDNS memakai `_state.update` dan tidak menimpa state yang sudah berhenti; kunci dilepas sebelum kerja jaringan `applySyncJson`/`exportJson`. Batas: sesi server LAN. |
| `android/app/src/main/AndroidManifest.xml` | Tidak diubah: `allowBackup="false"` sudah mematikan backup otomatis seluruh data aplikasi (termasuk token dan preferensi). Batas: manifest. |
| `android/app/build.gradle.kts`, `package.json`, `package-lock.json`, `src/screens/Settings.tsx`, `src/components/Shell.tsx`, `android/.../ui/screens/SettingsScreen.kt` | Versi 1.7.8 dan `versionCode` 33; signing dan konfigurasi lain tidak berubah. |
| `INDEX.md` | Tambah bagian perbaikan bug tingkat sedang dan rilis 1.7.8. |

## Perbaikan bug tingkat rendah: escaping halaman OAuth dan sisa token Dropbox (rilis 1.7.9)

Ringkasan: halaman balasan login loopback OAuth sudah meng-escape semua nilai dinamis (`escapeHtml` untuk judul dan isi), dan kini ada tes regresi untuk masukan berisi HTML/script. Token Dropbox lama dihapus dari `libratamentum.v1` (localStorage) dan IndexedDB `libratamentum-tokens` saat aplikasi mulai, saat data dimuat/dimigrasi, dan saat penyedia diganti; token Google (cookie sesi) serta data sinkron tetap utuh.

| File | Ringkasan dan batas |
|---|---|
| `android/.../sync/OAuth.kt`, `android/app/src/test/java/id/gydust/app/sync/OAuthTest.kt` | `escapeHtml` mengubah `&`, `<`, `>`, `"`, `'` untuk judul dan isi halaman balasan loopback; tes baru memastikan `error_description` berisi `<script>`, `<b>`, `&`, `"`, `'` tampil ter-escape dan tidak menjadi HTML. Batas: halaman balasan loopback. |
| `src/lib/tokens.ts`, `src/lib/tokens.test.ts` | `cleanupLegacyDropboxStorage` menghapus `accessToken`, `refreshToken`, `tokenExpiresAt` di `libratamentum.v1` bila penyedia bukan Dropbox tanpa menyentuh buku, setelan, etag, antrean, atau cookie Google; `cleanupLegacyDropboxTokens` juga menghapus kunci `dropbox` di IndexedDB `libratamentum-tokens`; tes baru untuk hapus, pertahankan Dropbox aktif, dan data rusak. Batas: pembersihan token. |
| `src/lib/backup.ts`, `src/lib/backup.test.ts` | `normalizeSync` mengosongkan token OAuth hasil migrasi bila penyedia bukan Dropbox dan mempertahankannya bila Dropbox aktif; tes migrasi `parseBackup`. Batas: normalisasi data. |
| `src/lib/store.tsx` | Saat mulai memanggil `cleanupLegacyDropboxTokens`; `updateSync` mengosongkan token OAuth bila penyedia bukan Dropbox. Batas: orkestrasi penyimpanan web. |
| `src/screens/Sync.tsx` | Teks bantuan Dropbox menyebut token disimpan di perangkat ini. Batas: teks tampilan. |
| `android/app/build.gradle.kts`, `package.json`, `package-lock.json`, `src/screens/Settings.tsx`, `src/components/Shell.tsx`, `android/.../ui/screens/SettingsScreen.kt` | Versi 1.7.9 dan `versionCode` 34; signing dan konfigurasi lain tidak berubah. |
| `INDEX.md` | Tambah bagian perbaikan bug tingkat rendah dan rilis 1.7.9. |

## Laporan audit kode (`Bug&issues.md`)

Ringkasan: laporan audit read-only 6 area (API/OAuth, core lib & sinkronisasi, import/ekspor, UI React, Android, build/test/CI/dokumentasi) berisi temuan Kritis/Tinggi/Sedang/Rendah beserta lokasi berkas, bukti, dampak, dan saran. Tidak ada kode yang diubah.

| File | Ringkasan dan batas |
|---|---|
| `Bug&issues.md` | Baru. Laporan audit kode Gydust 1.7.9: 2 Kritis, 22 Tinggi, 22 Sedang, 15 Rendah, plus hal yang sudah baik dan status test; batas: dokumen temuan, belum berisi perbaikan kode. |
| `INDEX.md` | Tambah entri laporan audit `Bug&issues.md`. |

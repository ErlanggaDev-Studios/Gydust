# INDEX.md — peta kode Tinta Android

Peta ini membantu menemukan file dan fungsi yang perlu diubah. Setiap perubahan
kode atau pemindahan file **wajib** memperbarui peta ini (lihat `RULE.md`).

## Mau ubah apa → file + fungsi

| Mau ubah apa | File | Fungsi / simbol utama |
|---|---|---|
| State aplikasi, muat/simpan JSON, migrasi skema | `android/app/src/main/java/id/tinta/app/data/TintaStore.kt` | `TintaStore`, `load`, `saveNow`, `update`, `migrate`, `flush` |
| Operasi buku, sampul, bagian/volume | `android/app/src/main/java/id/tinta/app/data/StoreBooks.kt` | `StoreBooks.createBook`, `updateBook`, `setBookCover`, `addVolume`, `renameVolume`, `deleteVolume`, `restoreBookSnapshot` |
| Operasi bab: buat, ubah, pindah, urut, duplikat, sampah | `android/app/src/main/java/id/tinta/app/data/StoreChapters.kt` | `StoreChapters.createChapter`, `updateChapterBody`, `moveChapter`, `reorderChapters`, `duplicateChapter`, `deleteChapter`, `restoreChapter`, `openChapter` |
| Snapshot, pulihkan versi, ganti teks massal | `android/app/src/main/java/id/tinta/app/data/StoreSnapshots.kt` | `StoreSnapshots.snapshotIfChanged`, `manualSnapshot`, `restoreSnapshot`, `replaceAll`, `undoReplace` |
| Profil penulis, setelan, frasa cepat, nama penulis | `android/app/src/main/java/id/tinta/app/data/StoreSettings.kt` | `StoreSettings.updateProfile`, `updateSettings`, `addPhrase`, `removePhrase`, `authorFor` |
| Statistik kata harian | `android/app/src/main/java/id/tinta/app/data/StoreStats.kt` | `StoreStats.addWords` |
| Cadangan JSON, cadangan otomatis, sinkronisasi, reset | `android/app/src/main/java/id/tinta/app/data/StoreBackup.kt` | `StoreBackup.exportJson`, `importJson`, `backupNow`, `backupFresh`, `applySyncJson`, `resetAll` |
| Layar buku dan state-nya | `android/app/src/main/java/id/tinta/app/ui/screens/BookScreen.kt` | `BookScreen` |
| Isi daftar buku (header, bagian, bab) | `android/app/src/main/java/id/tinta/app/ui/screens/BookContent.kt` | `BookContent` |
| Bilah atas dan menu buku | `android/app/src/main/java/id/tinta/app/ui/screens/BookTopBar.kt` | `BookTopBar` |
| Header bagian dan baris bab | `android/app/src/main/java/id/tinta/app/ui/screens/BookSections.kt` | `StructureEntry`, `structureEntries`, `SectionHeader`, `ChapterRow`, `SecondaryAddButton` |
| Dialog bab/bagian buku | `android/app/src/main/java/id/tinta/app/ui/screens/BookChapterDialogs.kt` | `AddChapterDialog`, `AuthorDialog`, `AddVolumeDialog`, `RenameVolumeDialog` |
| Dialog pindah bab/buku | `android/app/src/main/java/id/tinta/app/ui/screens/BookMoveDialogs.kt` | `MoveChapterDialog`, `MoveToBookDialog` |
| Layar pustaka dan state-nya | `android/app/src/main/java/id/tinta/app/ui/screens/LibraryScreen.kt` | `LibraryScreen` |
| Daftar pustaka dan footer | `android/app/src/main/java/id/tinta/app/ui/screens/LibraryList.kt` | `LibraryList` |
| Kartu pengingat cadangan, lanjutkan, baris buku | `android/app/src/main/java/id/tinta/app/ui/screens/LibraryCards.kt` | `BackupReminderCard`, `ResumeCard`, `BookRow` |
| Dialog buku baru/ubah dan sampul | `android/app/src/main/java/id/tinta/app/ui/screens/LibraryBookDialog.kt` | `BookEditorDialog`, `CoverPickRow`, `decodeCover`, `parseTags` |
| Layar setelan dan state-nya | `android/app/src/main/java/id/tinta/app/ui/screens/SettingsScreen.kt` | `SettingsScreen` |
| Bagian profil penulis | `android/app/src/main/java/id/tinta/app/ui/screens/SettingsProfileSection.kt` | `settingsProfileSection` |
| Bagian tampilan dan frasa cepat | `android/app/src/main/java/id/tinta/app/ui/screens/SettingsAppearanceSection.kt` | `settingsAppearanceSection` |
| Bagian huruf ekspor | `android/app/src/main/java/id/tinta/app/ui/screens/SettingsFontSection.kt` | `settingsFontSection` |
| Bagian data, cadangan, sampah | `android/app/src/main/java/id/tinta/app/ui/screens/SettingsDataSection.kt` | `settingsDataSection` |
| Bagian sinkronisasi, folder ekspor, zona bahaya, tentang | `android/app/src/main/java/id/tinta/app/ui/screens/SettingsMoreSection.kt` | `settingsMoreSection` |
| Komponen kecil setelan | `android/app/src/main/java/id/tinta/app/ui/screens/SettingsComponents.kt` | `SettingCard`, `SettingSlider`, `SettingSwitch`, `SettingsSectionLabel`, `LinkRow`, `filterChipColors` |
| Lembar ekspor dan state-nya | `android/app/src/main/java/id/tinta/app/ui/components/ExportSheet.kt` | `ExportSheet` |
| Langkah pilih format ekspor | `android/app/src/main/java/id/tinta/app/ui/components/ExportFormatStep.kt` | `ExportFormatStep`, `ExportRow`, `ExportFormat.icon`, `TintaColors.toExportTheme` |
| Langkah pilih huruf ekspor | `android/app/src/main/java/id/tinta/app/ui/components/ExportFontStep.kt` | `FontStep`, `FontRow` |
| Dialog bantuan/tip ekspor | `android/app/src/main/java/id/tinta/app/ui/components/ExportDialogs.kt` | `ExportTipDialog`, `HelpDialog` |
| Bilah atas dan tombol ikon | `android/app/src/main/java/id/tinta/app/ui/components/TopBar.kt` | `TintaTopBar`, `IconAction` |
| Tombol utama/sekunder/berbahaya | `android/app/src/main/java/id/tinta/app/ui/components/Buttons.kt` | `PrimaryButton`, `SecondaryButton`, `DangerButton`, `DONE_MILLIS` |
| Kolom teks | `android/app/src/main/java/id/tinta/app/ui/components/TextFields.kt` | `TintaTextField` |
| Penghitung angka dan teks berganti | `android/app/src/main/java/id/tinta/app/ui/components/Counters.kt` | `AnimatedCount`, `SwapText` |
| Sampul, tag, tombol bulat, label | `android/app/src/main/java/id/tinta/app/ui/components/Covers.kt` | `BookCover`, `CoverArt`, `TagPill`, `RoundAction`, `Dot`, `RowLabel` |
| Snackbar urungkan, getaran, panel kosong | `android/app/src/main/java/id/tinta/app/ui/components/Feedback.kt` | `UndoSnackbar`, `ShakeBox`, `EmptyPanel` |
| Dialog konfirmasi | `android/app/src/main/java/id/tinta/app/ui/components/Dialogs.kt` | `ConfirmDialog`, `TypeToConfirmDialog` |

## Lokasi lama → baru

| Lama | Baru |
|---|---|
| `data/TintaStore.kt` (bagian state, buku, bab, snapshot, setelan, statistik, cadangan) | `data/TintaStore.kt` (inti + facade), `data/StoreBooks.kt`, `data/StoreChapters.kt`, `data/StoreSnapshots.kt`, `data/StoreSettings.kt`, `data/StoreStats.kt`, `data/StoreBackup.kt` |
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

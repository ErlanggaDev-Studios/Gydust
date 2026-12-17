# Rencana — fitur native yang belum terpasang

Dibaca dari kode: 20 file Kotlin, 5.410 baris (`android/app/src`). Dokumen ini mencatat
apa yang **sudah ada**, apa yang **belum terpasang**, dan **di mana** penambahannya
ditaruh. Belum ada kode yang diubah.

Referensi export web: `src/lib/export.ts`. Catatan jujur: web hanya pernah mengekspor
TXT, MD, HTML, PNG, dan print-PDF. DOCX dan EPUB tertulis **missing** di
`replica/parity.md`, jadi tidak ada kode lama yang bisa disalin. Keduanya dibuat baru.

## 1. Kondisi kode sekarang

| area | file | isi |
| --- | --- | --- |
| model | `data/Models.kt` | Book, Volume, Chapter, Snapshot, DayStat, Settings, AppData |
| simpan | `data/LibratamentumStore.kt` | JSON atomik, `StateFlow`, 400 ms debounce, snapshot 40/bab |
| navigasi | `ui/LibratamentumApp.kt` | 8 rute: library, book, editor, history, search, stats, settings, trash |
| editor | `ui/screens/EditorScreen.kt` | autosave 550 ms, Markdown visual, format bar, frasa, pratinjau, mode fokus, bagikan teks, ekspor MD |
| Markdown | `ui/editor/MarkdownEditing.kt` | parser rentang + visual transform + toggle inline/blok |
| pratinjau | `ui/components/Markdown.kt` | render Compose: heading, kutipan, daftar, aturan |
| util | `util/Text.kt`, `util/Diff.kt` | kata, tanggal, slug, escapeHtml; diff LCS 700 baris |

Ekspor yang berjalan hari ini hanya **dua**: `Bagikan teks` (ACTION_SEND text/plain) dan
`Ekspor Markdown` (`CreateDocument("text/markdown")`). Tidak ada PDF, gambar, HTML, DOCX,
EPUB. Tidak ada `FileProvider`, tidak ada izin tambahan, tidak ada dependensi dokumen.

## 2. Fitur yang belum terpasang

Urut dari yang sudah setengah jadi sampai yang belum ada sama sekali.

### 2.1 Sudah disiapkan, belum dipasang (kode mati)

| simbol | lokasi | artinya |
| --- | --- | --- |
| `Text.escapeHtml` | `util/Text.kt:51` | siap untuk ekspor HTML, belum dipanggil |
| `Text.dayKey(time)` | `util/Text.kt:19` | parameter `time` diabaikan; selalu tanggal hari ini |
| `LibratamentumStore.removePhrase` | `data/LibratamentumStore.kt:407` | hapus frasa tidak punya tombol di UI |
| `RoundAction`, `Dot`, `RowLabel` | `ui/components/Ui.kt:308,333,344` | komponen aksi bulat, titik sampul, label baris; tidak dipakai |

`RoundAction` dan `Dot` cocok untuk bilah ekspor dan pemilih sampul. Jangan dihapus dulu.

### 2.2 Ekspor (permintaan utama)

| format | status | catatan teknis |
| --- | --- | --- |
| MD | ada (per bab) | perlu ekspor per buku dan per pustaka |
| TXT | belum | buang penanda Markdown |
| HTML | belum | butuh markdown → HTML; `escapeHtml` sudah ada |
| PNG | belum | `Bitmap` + `Canvas` + `StaticLayout`, warna tema dari `LibratamentumColors` |
| PDF | belum | `android.graphics.pdf.PdfDocument`, A4, nomor halaman; tanpa library |
| DOCX | belum | zip OOXML minimal: `[Content_Types].xml`, `_rels`, `word/document.xml` |
| EPUB 3 | belum | zip: `mimetype` (stored), `container.xml`, `content.opf`, `nav.xhtml`, xhtml |

DOCX dan EPUB cukup dengan `java.util.zip.ZipOutputStream`. Tidak perlu dependensi baru,
sesuai aturan proyek (tanpa jaringan, APK kecil).

### 2.3 Editor

- Lebar kolom naskah (520–960 dp) — belum ada di `Settings`.
- Jarak antarparagraf — belum ada.
- Mode mesin tik (kursor di tengah) — belum ada.
- Garis bantu baris — belum ada.
- Progres target harian di editor — baru ada di Statistik.
- Tombol undo/redo khusus — hanya undo platform.
- Bilah format: belum ada kode inline, tautan, garis pemisah, daftar bernomor, H1/H3.
- Blok kode ```` ``` ```` dan tautan belum dirender di pratinjau.

### 2.4 Struktur buku

- Urutkan ulang bab dan bagian (drag atau naik/turun) — `order` ada, aksinya tidak.
- Ganti nama bagian — `renameVolume` tidak ada; bagian hanya bisa dibuat dan dihapus.
- Pindah bab ke buku lain — hanya antar bagian dalam satu buku.
- Kosongkan sampah — hanya hapus satu per satu (`emptyTrash` tidak ada).
- Riwayat: `Snapshot` tidak menyimpan judul, jadi restore tidak mengembalikan judul.

### 2.5 Pustaka, cari, statistik, setelan

- Pustaka: kotak cari dan saringan tag di rak belum ada (hanya layar Cari global).
- Cari: tidak ada batas jumlah kecocokan dan tidak ada tolak pola nol-lebar; pola regex
  panjang bisa membuat UI lambat. Sorotan `<mark>` tidak ada (snippet teks biasa).
- Statistik: belum ada grafik 7 hari dan kartu "hari aktif".
- Setelan: belum ada kontrol lebar, jarak paragraf, mesin tik, garis bantu; belum ada
  editor daftar frasa (tambah/hapus); belum ada ekspor pustaka.
- `importJson` menerima berkas besar tanpa batas ukuran dan tanpa cek isi yang ketat.

## 3. Tempat penempatan yang disarankan

### 3.1 Paket baru `id.libratamentum.app.export/`

Satu paket, satu tugas per file. Layar tidak menyimpan logika format.

```
export/
  ExportFormat.kt     enum TXT, MD, HTML, PNG, PDF, DOCX, EPUB + mime + saran nama
  MarkdownHtml.kt     markdown -> fragmen HTML + kerangka dokumen HTML berdiri sendiri
  TextExport.kt       TXT (tanpa penanda) dan MD per bab
  BookExport.kt       gabung bab urut volume -> satu isi untuk buku/pustaka
  ImageExport.kt      Bitmap PNG, kunci 15.000 px, opsi pecah beberapa gambar
  PdfExport.kt        PdfDocument A4, margin, nomor halaman
  DocxExport.kt       zip OOXML minimal (heading, tebal, miring, daftar)
  EpubExport.kt       zip EPUB 3 minimal (satu bab, beberapa bab, atau satu buku)
  ExportWriter.kt     tulis byte ke Uri SAF + Toast; satu tempat untuk error
```

Alasan: `EditorScreen.kt` sudah 695 baris. Logika dokumen tidak boleh masuk ke layar.

### 3.2 Komponen UI ekspor

`ui/components/ExportSheet.kt`: `ModalBottomSheet` berisi daftar format (ikon, label,
keterangan), catatan jumlah kata/halaman, dan status sibuk. Satu komponen, tiga pemanggil:
layar Editor, layar Buku, Setelan.

Kaitkan launcher SAF di komponen ini, bukan di layar. Pola yang ada sekarang (launcher
di layar + `exportBody` state) tidak bisa menampung tujuh MIME.

### 3.3 Titik masuk per layar

| layar | perubahan |
| --- | --- |
| Editor `⋮` | ganti `Ekspor Markdown` jadi `Ekspor…` yang membuka `ExportSheet`; hapus `exportBody` + launcher lokal |
| Editor top bar | ikon Share (sudah diimpor) jadi tombol buka sheet |
| Buku `⋮` | tambah `Ekspor buku…` setelah `Tambah bagian` |
| Pustaka `⋮` buku | tambah `Ekspor buku…` di menu yang sudah ada |
| Setelan → Data | tambah `Ekspor pustaka` (MD) dan `Ekspor pustaka` (EPUB) |
| Setelan → Tampilan | tambah slider lebar, jarak paragraf, saklar mesin tik dan garis bantu |

### 3.4 Model dan store

`Settings` dapat field baru dengan nilai bawaan supaya `libratamentum.json` lama tetap terbaca
(`ignoreUnknownKeys` dan `encodeDefaults` sudah aktif, jadi aman):

```
widthDp: Int = 720
paragraphSpacing: Float = 0.6f
typewriter: Boolean = false
rulings: Boolean = false
```

`LibratamentumStore` dapat aksi baru: `reorderChapters(bookId, ids)`, `reorderVolumes(bookId, ids)`,
`renameVolume(bookId, volumeId, title)`, `emptyTrash()`, `moveChapterToBook(id, bookId, volumeId?)`.
`Snapshot` dapat `title: String = ""` agar restore mengembalikan judul.

### 3.5 Berbagi berkas hasil ekspor

Untuk `Bagikan PDF` langsung (bukan simpan ke folder), tambah `FileProvider` di
`AndroidManifest.xml` + `res/xml/file_paths.xml`, tulis ke `cacheDir/ekspor/`, lalu
`ACTION_SEND` dengan `content://`. `androidx.core.content.FileProvider` sudah tersedia
lewat `core-ktx`. Tanpa ini, "simpan ke folder" lewat SAF sudah cukup dan tidak perlu izin.

### 3.6 Penempatan yang sudah dikonfirmasi dan dipasang (batch 1)

| layar | tombol | hasil |
| --- | --- | --- |
| Editor, bilah atas | ikon bagikan | buka `ExportSheet` untuk bab yang sedang ditulis |
| Editor, menu `⋮` | `Ekspor…` | sama; item `Ekspor Markdown` lama diganti |
| Buku, menu `⋮` | `Ekspor buku…` | semua bab buku, urut bagian lalu nomor |
| Rak buku, menu `⋮` tiap buku | `Ekspor buku…` | sama, tanpa membuka buku |
| Setelan → Data | `Ekspor pustaka` | semua buku dan bab jadi satu dokumen |

`ExportSheet` menangani tujuh format dalam satu tempat. Launcher memakai
`ACTION_CREATE_DOCUMENT`, jadi MIME berubah per format tanpa mengganti kontrak.
Untuk PNG, panjang gambar diukur di thread latar; naskah yang tidak muat dalam satu
gambar aman disimpan sebagai beberapa PNG di satu ZIP (tanpa memperkecil teks).

## 4. Follow-up yang disarankan

Urut kerja. Setiap tahap bisa dibangun dan diuji sendiri.

1. **Fondasi ekspor** — `ExportFormat`, `ExportWriter`, `MarkdownHtml`, `TextExport`.
   Hasil: TXT, MD, HTML per bab dan per buku.
2. **PDF** — `PdfExport` + tombol di `ExportSheet`. Tanpa library, jadi risiko kecil.
3. **Gambar** — `ImageExport` dengan warna tema dan kunci tinggi 15.000 px. Pecah
   beberapa gambar masuk tahap 7.
4. **DOCX dan EPUB** — `DocxExport`, `EpubExport`, `BookExport` untuk multi-bab.
5. **Setelan tampilan** — field `Settings` baru, kontrol di kartu Tampilan, editor
   membaca lebar/jarak/mesin tik/garis bantu.
6. **Struktur** — aksi store reorder, ganti nama bagian, pindah antar buku, kosongkan
   sampah; tombol naik/turun (lebih aman dari drag untuk aksesibilitas).
7. **Penyempurnaan** — pecah gambar panjang, batas kecocokan cari, tolak regex nol-lebar,
   sorotan hasil, grafik 7 hari, editor frasa di Setelan, ekspor pustaka, FileProvider.
8. **Bukti** — unit test murni untuk `MarkdownHtml`, `TxtExport`, `DocxExport`, `EpubExport`
   (zip dibuka ulang dan tag diperiksa), lalu smoke test perangkat untuk dialog SAF.

Prasyarat uji: JDK 17 dan Android SDK Platform 35 belum tentu ada di mesin ini.
`./gradlew :app:testDebugUnitTest` adalah check terkecil untuk tahap 1 dan 4.

## 6. Status batch 1 (tahap 1–4)

Selesai dan terpasang:

- `export/`: `ExportFormat`, `ExportDocument`, `MarkdownHtml`, `TextExport`,
  `BookExport`, `PdfExport`, `ImageExport`, `SpanText`, `TextLayouts`, `DocxExport`,
  `EpubExport`, `ExportWriter`.
- `ui/components/ExportSheet.kt` + tombol di Editor, Buku, Rak buku, dan Setelan.
- 7 format: PDF, DOCX, EPUB, HTML, PNG, Markdown, TXT.
- Unit test `ExportFormatsTest`: parser Markdown, TXT, bagian zip DOCX, mimetype dan
  manifest EPUB.

Verifikasi mesin: `./gradlew :app:testDebugUnitTest :app:assembleDebug` → BUILD
SUCCESSFUL, APK debug 17,2 MB. Belum diverifikasi di perangkat: dialog SAF, hasil PDF/PNG
terbuka benar, DOCX di Word, EPUB di pembaca e-book.

Batch 2 (tahap 5–8) belum dimulai. Menunggu persetujuan.

### 6.1 Hasil cross-check batch 1

- EPUB normal dan EPUB tanpa bab: `epubcheck 5.1.0` → 0 fatal, 0 error, 0 warning.
- DOCX dibuka `python-docx`: gaya Title, Heading 1, Body Text, List Paragraph, Quote
  terbaca; 13 paragraf untuk contoh uji.
- HTML terbaca sebagai XML; judul `&` dan `<` ter-escape.
- Lint menemukan dua error di kode baru, sudah diperbaiki: konstanta
  `setBreakStrategy` lama dan `produceState` yang tidak sesuai aturan Compose.
- Bug lain yang diperbaiki: EPUB tanpa bab tidak valid; bab dengan Markdown mati
  tetap ditafsirkan sebagai Markdown; lembar ekspor tidak bisa digulir; TXT memakai
  `***` untuk garis pemisah.
- Belum terverifikasi: render PDF dan PNG (butuh runtime Android), dialog SAF, dan
  berkas dibuka di Word/LibreOffice/pembaca EPUB sungguhan.

## 7. Status batch 2 (tahap 5–8)

Selesai:

- Setelan tampilan: `widthDp`, `paragraphSpacing`, `rulings` di `Settings`; slider dan
  saklar di Setelan; editor membaca lebar, garis bantu, dan jarak pratinjau.
- Editor frasa di Setelan: tambah dan hapus frasa.
- Struktur: `reorderChapters`, `reorderVolumes`, `renameVolume`, `moveChapterToBook`,
  `emptyTrash`; menu naik/turun/ganti nama di layar Buku; pindah bab antar buku; tombol
  kosongkan sampah.
- Riwayat: `Snapshot.title` ikut disimpan dan dikembalikan saat pulihkan.
- Cari: batas 500 kecocokan per naskah dan 200 naskah, tolak pola yang cocok dengan teks
  kosong, sorot kecocokan di cuplikan, dan tolak pola nol-lebar di ganti semua.
- Statistik: grafik 7 hari dan kartu hari aktif.

Ditunda dengan alasan:

- Mode mesin tik: butuh kendali gulir kursor sendiri. `BasicTextField` hanya menjaga
  kursor tetap terlihat, tidak di tengah. Perlu editor khusus dan uji perangkat.
- `FileProvider` untuk "bagikan berkas": belum perlu, karena simpan lewat SAF sudah
  berjalan tanpa izin tambahan.

Check: `:app:lintDebug`, `:app:testDebugUnitTest`, dan `:app:assembleRelease` (unsigned
di mesin ini; CI menandatangani dengan keystore dari secret).

## 5. Risiko

- Ekspor tanpa library berarti format harus benar. DOCX/EPUB yang salah tidak terbuka.
  Uji dengan membuka zip dan memeriksa `[Content_Types].xml` dan `mimetype`.
- PDF panjang bisa memakan RAM. Tulis halaman per halaman, jangan satu bitmap besar.
- Emulator tidak tersedia di lingkungan ini, jadi dialog SAF dan hasil berkas hanya bisa
  diverifikasi di perangkat lewat smoke test.
- Nama "Libratamentum" belum lolos cek merek (`replica/brand.md`); tidak berubah karena rencana ini.

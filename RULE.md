# RULE.md — aturan untuk agen dan kontributor

Baca ini sebelum mengubah repo, terutama sebelum menyentuh paket font atau rilis.

## Jangan hapus rilis paket font

Paket font Libratamentum disajikan dari rilis GitHub dengan tag **`fontpack-v1`**:

- `packs.json` — katalog yang dibaca aplikasi.
- `klasik.libratamentumfont`, `puisi.libratamentumfont`, `catatan.libratamentumfont`,
  `nonfiksi.libratamentumfont`, `judul.libratamentumfont` — paket font.

**Dilarang:**

- Menghapus rilis atau tag `fontpack-v1`.
- Memindahkan tag `fontpack-v1` ke commit lain.
- Mengganti berkas di rilis itu dengan nama yang sama.
- Menghapus folder `android/fontpacks/packs/`. Folder itu berisi berkas yang
  diunggah ke rilis, dan dipakai untuk membangun ulang.
- Menghapus folder `android/app/src/main/assets/fontpacks/`. Folder itu berisi
  font pratinjau kecil, supaya bentuk huruf terlihat sebelum paket diunduh.
  Setiap paket butuh `<kunci>-preview.ttf`; tanpa itu contoh tulisan kembali ke
  huruf bawaan.
- Mengubah `CATALOG_URL` di `FontPacks.kt` tanpa alasan yang jelas.

Aplikasi menunjuk `CATALOG_URL` di `FontPacks.kt`:
`https://github.com/ErlanggaDev-Studios/Libratamentum/releases/download/fontpack-v1/packs.json`.
Kalau rilis itu hilang, unduhan font berhenti untuk semua pengguna Libratamentum.

## Cara membuat atau memperbarui paket font

Panduan lengkap ada di [`android/fontpacks/RILIS.md`](android/fontpacks/RILIS.md).

Ringkasnya:

1. Ubah daftar paket di `android/fontpacks/make_packs.py`.
2. Bangun ulang dari akar repo:
   ```bash
   python3 android/fontpacks/make_packs.py <folder-sumber-font>
   ```
   Skrip menulis `android/fontpacks/packs/` dan `packs.json`, termasuk hash.
   Hasilnya stabil: dua kali bangun menghasilkan byte yang sama.
3. Buat font pratinjau, lalu commit hasil keduanya:
   ```bash
   python3 android/fontpacks/make_previews.py
   ```
   Commit `android/fontpacks/packs/` dan `android/app/src/main/assets/fontpacks/`.
4. Unggah keenam berkas ke rilis. Untuk isi baru, pakai tag baru (`fontpack-v2`),
   jangan menimpa tag lama.
5. Naikkan versi aplikasi bila isi paket berubah.

Skrip mengunci font variabel ke berat 400 (regular) dan 700 (tebal), menulis ulang
nama keluarga, dan memakai cap waktu tetap. Tanpa itu, font seperti Bitter dan Josefin
Sans tersimpan di berat tipis dan hash berubah di setiap pembangunan.

Kalau `packs.json` dan berkas di rilis tidak cocok, aplikasi menolak paket karena
SHA-256 tidak sama.

## Lisensi

Semua font di paket berlisensi SIL Open Font License 1.1. Teks lisensinya ikut
di dalam setiap paket di `licenses/`. Jangan menambah font yang lisensinya tidak
mengizinkan penyebaran ulang.

## Jaringan

Izin `INTERNET` dipakai untuk tiga hal, semuanya dipicu pengguna:

1. Mengunduh paket font lewat tombol "Unduh" di Setelan → Paket font.
2. Sinkronisasi cadangan ke penyedia yang dipilih di Setelan → Sinkronisasi
   (Google Drive, Dropbox, WebDAV, GitHub, atau perangkat lain di Wi-Fi).
3. Sinkronisasi otomatis saat aplikasi dibuka atau ditutup, hanya bila pengguna
   menyalakan sakelar di layar Sinkronisasi.

Tetaplah offline secara bawaan: `sync.enabled` bernilai `false` dan `provider`
bernilai `off`. Jangan menambah analitik, iklan, telemetri, atau panggilan
jaringan yang berjalan tanpa tindakan pengguna.

Jangan menaruh token atau kata sandi di log, pesan galat, atau commit.

## Sinkronisasi Google Drive (1.5.0)

- Scope OAuth hanya `https://www.googleapis.com/auth/drive.appdata`.
- Login memakai PKCE dengan loopback `http://127.0.0.1:53682/` (Android) atau redirect web.
  Jangan pernah menaruh client secret di repo; nilai secret hanya masuk saat build lewat
  secret CI/env, bukan berkas yang di-commit.
- Android: pakai OAuth client Google tipe Desktop app (bukan Client ID web). Client ID di
  `android/gradle.properties` `libratamentum.googleClientId` atau env
  `LIBRATAMENTUM_GOOGLE_CLIENT_ID`; masuk ke `BuildConfig.GOOGLE_CLIENT_ID`.
  Google mewajibkan `client_secret` untuk tukar/perbarui token Desktop app; nilainya dari
  env `LIBRATAMENTUM_GOOGLE_CLIENT_SECRET` atau properti Gradle
  `libratamentum.googleClientSecret` (di CI: secret `LIBRATAMENTUM_GOOGLE_CLIENT_SECRET`),
  masuk ke `BuildConfig.GOOGLE_CLIENT_SECRET`. Secret ini ikut di APK (milik app terpasang),
  tetapi tidak dipakai di web dan tidak boleh di-commit.
  Login loopback berjalan di scope aplikasi (IO), bukan thread utama/scope layar: server
  `127.0.0.1:53682` listen sebelum peramban dibuka dan tetap hidup selama menunggu (300 detik).
  URL otorisasi Google memakai `prompt=select_account`, bukan `prompt=consent`, supaya akun
  yang sudah punya izin tidak macet di halaman persetujuan ulang. Saat balasan loopback
  diterima, aplikasi dibawa ke depan; tautan `libratamentum://oauth/done` di halaman balasan
  menjadi jalan kembali cadangan. Bila pengguna kembali ke aplikasi tanpa balasan (tab ditutup
  atau Batal), login yang menunggu dibatalkan.
  Token OAuth disimpan terenkripsi di Android Keystore (AES-GCM), bukan di `libratamentum.json`.
- Web: Client ID di variabel build `VITE_GOOGLE_CLIENT_ID` (hanya Client ID). Login Google
  memakai Authorization Code + PKCE lewat redirect halaman; kode ditukar di backend
  `api/auth/token` yang membaca client ID dan client secret dari env var Vercel (tanpa
  awalan `VITE_`). Refresh token disimpan di cookie HttpOnly, Secure, SameSite=Lax yang
  dienkripsi AES-256-GCM dengan kunci `GYDUST_SESSION_SECRET` (32 byte acak, base64), bukan
  database. Access token hanya di memori tab; saat kedaluwarsa web memanggil
  `api/auth/refresh`, dan 401 berarti pengguna harus masuk ulang. Client secret tidak pernah
  dikirim ke atau dibaca JavaScript peramban. Token Dropbox lama tetap di IndexedDB
  `libratamentum-tokens`, bukan di `libratamentum.v1`.
- Token, client ID, dan rahasia tidak ikut ekspor JSON atau berkas cloud.
- Putuskan akun mencabut token di Google lalu menghapus salinan lokal.
- Berkas kanonik `libratamentum.json` di `appDataFolder` memakai Drive API v2 dengan
  `If-Match`; 412 diulang tarik -> gabung -> tulis maksimal 3 kali. Bila `If-Match`
  tidak didukung, pakai berkas per perangkat `libratamentum-<deviceId>.json`.

## Aturan gabung sinkronisasi (web + Android)

Logika sama di `src/lib/backup.ts` (`mergeDataWithConflicts`) dan
`android/.../sync/Merge.kt` (`Merge.mergeWith`):

1. Buku dan bab yang hanya ada di satu sisi selalu digabung semua; tidak ada konflik.
2. Bab yang isi kosong kalah dari bab yang terisi, tanpa konflik.
3. Bila ada data dasar sinkron terakhir (keadaan cloud terakhir yang dibaca, disimpan lokal
   di `libratamentum.syncbase` / `libratamentum-syncbase.json`) dan hanya satu sisi yang
   mengubah bab, versi yang berubah menang, tanpa konflik.
4. Bila kedua sisi mengubah bab yang sama, waktu ubah terbaru menang. Versi kalah disimpan
   sebagai riwayat berjenis `konflik`.
5. Bila selisih waktu ubah di bawah 1 menit (termasuk sama persis), jumlah kata lebih banyak
   menjadi penentu; bila sama, waktu terbaru lalu data lokal. Jangan memakai jumlah kata
   sebagai penentu utama karena suntingan yang memangkas teks lebih pendek.
6. Metadata buku (judul, sampul, penulis, dan lainnya) memakai versi dengan waktu ubah
   terbaru; daftar bagian tetap digabung.
7. Data dasar sinkron hanya di perangkat, tidak ikut ekspor JSON atau berkas cloud.
   Jangan menaruh token atau rahasia di dalamnya.

## Aturan sesi dan antrean sinkronisasi

- Sesi Google web: refresh token di cookie HttpOnly terenkripsi yang diatur backend
  `/api/auth/*`; access token hanya di memori. Saat tab dimuat ulang atau access token
  kedaluwarsa, web meminta `/api/auth/refresh`. Bila backend belum dikonfigurasi atau gagal
  5xx, tampilkan pesan jelas dan jangan hentikan sinkronisasi diam-diam. Token tidak boleh
  masuk `libratamentum.v1`, localStorage, atau ekspor JSON.
- "Putuskan akun" hanya memutus perangkat itu: panggil `/api/auth/logout` untuk menghapus
  cookie sesi, hapus salinan lokal, tanpa memanggil endpoint revoke Google, supaya perangkat
  lain dengan akun yang sama tetap tersambung.
- Perubahan lokal selalu tercatat di antrean (web: `libratamentum.drive.pending`; Android:
  SharedPreferences `pending`) walau mesin sedang tidak aktif, dan diunggah setelah sesi pulih.
- `syncNow` wajib selalu berakhir sukses atau gagal dengan pesan jelas, punya batas waktu
  (Android 45 detik; tiap panggilan HTTP 25 detik), dan selalu melepas status sibuk di `finally`.
- Kedua perangkat memakai berkas kanonik `libratamentum.json` di `appDataFolder`; salinan
  kembar berjudul sama dihapus setelah unggah sukses, dan pembacaan memilih `modifiedDate` terbaru.

## Git

- Commit dan push hanya ke `main`.
- Jangan memaksa push (`push --force`) ke `main`.
- Jangan meng-commit keystore, kata sandi, atau kunci rahasia.

## Peta kode (INDEX.md)

- Setiap perubahan kode atau pemindahan file **wajib** memperbarui `INDEX.md` di akar repo.
- Perbarui tabel "Mau ubah apa → file + fungsi", daftar "Lokasi lama → baru", dan
  ringkasan satu baris untuk file baru/pecahan.
- Jangan menambah file baru tanpa mencatatnya di `INDEX.md`.

## Android

- `versionCode` dan `versionName` di `android/app/build.gradle.kts` naik bersama.
- Nomor yang sama dipakai di `package.json`, `src/screens/Settings.tsx`,
  `android/app/src/main/java/id/gydust/app/ui/screens/SettingsScreen.kt`,
  dan nama berkas artefak di `.github/workflows/android.yml`.

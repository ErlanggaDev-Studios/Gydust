# RULE.md — aturan untuk agen dan kontributor

Baca ini sebelum mengubah repo, terutama sebelum menyentuh rilis GitHub.

## Jangan hapus paket font

Paket font Tinta hidup di rilis GitHub dengan tag **`fontpack-v1`**:

- `packs.json` — katalog yang dibaca aplikasi.
- `klasik.tintafont`, `puisi.tintafont`, `catatan.tintafont`,
  `nonfiksi.tintafont`, `judul.tintafont` — paket font.

**Dilarang:**

- Menghapus rilis atau tag `fontpack-v1`.
- Memindahkan tag `fontpack-v1` ke commit lain.
- Mengganti berkas paket dengan nama yang sama di tag itu.
- Mengubah `android/app/src/main/java/id/tinta/app/export/FontPacks.kt` bagian
  `CATALOG_URL` tanpa alasan yang jelas.

Aplikasi menunjuk `CATALOG_URL` di `FontPacks.kt`:
`https://github.com/ErlanggaDev-Studios/Tinta/releases/download/fontpack-v1/packs.json`.
Kalau tag itu dihapus, unduhan font berhenti untuk semua pengguna Tinta.

## Cara menambah atau memperbarui paket font

1. Ubah daftar paket di `android/fontpacks/make_packs.py`.
2. Bangun ulang paket:
   ```bash
   python3 android/fontpacks/make_packs.py <folder-sumber-font> android/fontpacks/out
   ```
3. Isi `url` setiap paket di `packs.json` dengan alamat GitHub Releases:
   `https://github.com/ErlanggaDev-Studios/Tinta/releases/download/fontpack-v1/<kunci>.tintafont`.
   Alamat kedua boleh ditambah sebagai cadangan.
4. Buat tag baru, misalnya `fontpack-v2`. Jangan menimpa `fontpack-v1`.
5. Perbarui `CATALOG_URL` di `FontPacks.kt` ke tag baru. Naikkan versi aplikasi.
6. Biarkan rilis `fontpack-v1` tetap ada.

## Lisensi

Semua font di paket berlisensi SIL Open Font License 1.1. Teks lisensinya ikut
di dalam setiap paket di `licenses/`. Jangan menambah font yang lisensinya tidak
mengizinkan penyebaran ulang.

## Jaringan

Tinta offline. Izin `INTERNET` hanya untuk mengunduh paket font lewat tombol
"Unduh" di Setelan → Paket font. Jangan menambah pemanggilan jaringan lain
(analitik, iklan, sinkronisasi, telemetri).

## Git

- Commit dan push hanya ke `main`.
- Jangan memaksa push (`push --force`) ke `main`.
- Jangan meng-commit keystore, kata sandi, atau kunci rahasia.

## Android

- `versionCode` dan `versionName` di `android/app/build.gradle.kts` naik bersama.
- Nomor yang sama dipakai di `package.json`, `Settings.tsx`, `SettingsScreen.kt`,
  dan nama berkas artefak di `.github/workflows/android.yml`.

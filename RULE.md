# RULE.md — aturan untuk agen dan kontributor

Baca ini sebelum mengubah repo, terutama sebelum menyentuh berkas paket font.

## Jangan hapus paket font

Paket font Tinta ada di dalam repo, di folder **`android/fontpacks/packs/`**:

- `packs.json` — katalog yang dibaca aplikasi.
- `klasik.tintafont`, `puisi.tintafont`, `catatan.tintafont`,
  `nonfiksi.tintafont`, `judul.tintafont` — paket font.

**Dilarang:**

- Menghapus folder itu atau salah satu berkasnya.
- Mengganti isi berkas paket tanpa memperbarui `sha256` dan `bytes` di `packs.json`.
  Aplikasi menolak berkas yang hash-nya tidak cocok.
- Mengganti nama berkas paket tanpa memperbarui `url` di `packs.json`.
- Mengubah `CATALOG_URL` di `FontPacks.kt` tanpa alasan yang jelas.
- Menambahkan aturan `.gitignore` yang membuat folder itu tidak ikut di-commit.

Aplikasi menunjuk `CATALOG_URL` di `FontPacks.kt`:
`https://raw.githubusercontent.com/ErlanggaDev-Studios/Tinta/main/android/fontpacks/packs/packs.json`.
Kalau berkasnya hilang dari `main`, unduhan font berhenti untuk semua pengguna.

## Cara menambah atau memperbarui paket font

1. Ubah daftar paket di `android/fontpacks/make_packs.py`.
2. Bangun ulang paket dari akar repo:
   ```bash
   python3 android/fontpacks/make_packs.py <folder-sumber-font>
   ```
   Skrip menulis ulang `android/fontpacks/packs/` dan `packs.json`, termasuk hash.
3. Commit berkas yang berubah ke `main`, termasuk `.tintafont` dan `packs.json`.
4. Naikkan versi aplikasi bila isi paket berubah.

Skrip mengunci font variabel ke berat 400 (regular) dan 700 (tebal), lalu menulis
ulang nama keluarga. Tanpa itu, font seperti Bitter dan Josefin Sans tersimpan di
berat tipis dan tidak dikenali Android sebagai satu keluarga.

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

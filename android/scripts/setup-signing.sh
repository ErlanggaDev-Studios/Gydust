#!/usr/bin/env bash
# Membuat keystore rilis baru lalu menyimpannya sebagai repository secret.
# Jalankan manual di GitHub Codespaces atau Termux — JANGAN di CI.
# File ini tidak memuat rahasia apa pun: keystore dibuat saat dijalankan.
set -euo pipefail

REPO="${1:-$(gh repo view --json nameWithOwner -q .nameWithOwner)}"
ALIAS="libratamentum"
# Di Codespaces, taruh keystore di folder repo agar muncul di file explorer dan
# bisa diunduh. Pola *.jks sudah masuk .gitignore sehingga tidak ikut ter-commit.
if [ -n "${CODESPACES:-}" ]; then
  OUT="$PWD/libratamentum-release.jks"
else
  OUT="${TMPDIR:-/tmp}/libratamentum-release.jks"
fi

command -v keytool >/dev/null 2>&1 || {
  echo "keytool tidak ditemukan. Di Codespaces jalankan:"
  echo "  sudo apt-get update && sudo apt-get install -y openjdk-17-jdk-headless"
  exit 1
}
command -v gh >/dev/null 2>&1 || { echo "GitHub CLI (gh) tidak ditemukan."; exit 1; }
command -v openssl >/dev/null 2>&1 || { echo "openssl tidak ditemukan."; exit 1; }
gh auth status >/dev/null 2>&1 || { echo "Belum login. Jalankan: gh auth login"; exit 1; }
[ -e "$OUT" ] && { echo "$OUT sudah ada. Hapus dulu: rm -f $OUT"; exit 1; }

PASS="$(openssl rand -hex 24)"
keytool -genkeypair -keystore "$OUT" -storetype PKCS12 \
  -alias "$ALIAS" -keyalg RSA -keysize 4096 -validity 10000 \
  -dname "CN=Libratamentum, O=Libratamentum, C=ID" \
  -storepass "$PASS" -keypass "$PASS" >/dev/null 2>&1

printf '%s' "$(base64 -w0 "$OUT")" | gh secret set LIBRATAMENTUM_KEYSTORE_BASE64 --repo "$REPO"
printf '%s' "$PASS" | gh secret set LIBRATAMENTUM_STORE_PASSWORD --repo "$REPO"
printf '%s' "$PASS" | gh secret set LIBRATAMENTUM_KEY_PASSWORD --repo "$REPO"
printf '%s' "$ALIAS" | gh secret set LIBRATAMENTUM_KEY_ALIAS --repo "$REPO"

cat <<MSG

Selesai: empat secret sudah diisi untuk $REPO.

SIMPAN SEKARANG — nilai ini tidak ditampilkan lagi:
  password : $PASS
  keystore : $OUT

Langkah berikutnya:
  1. Di file explorer Codespaces, klik kanan "$(basename "$OUT")" lalu Download,
     simpan di Drive atau password manager bersama password di atas.
  2. Hapus dari mesin: rm -f "$OUT"
  3. Jangan pernah commit file keystore; file ini hanya untuk cadangan.
MSG

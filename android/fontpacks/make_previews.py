#!/usr/bin/env python3
"""Buat font pratinjau kecil untuk layar Paket font.

Jalankan dari akar repo setelah paket dibangun:
  python3 android/fontpacks/make_previews.py

Skrip membaca android/fontpacks/packs/*.libratamentumfont, mengambil huruf pertama tiap
paket, lalu memotongnya ke karakter Latin dasar. Hasilnya ditulis ke
android/app/src/main/assets/fontpacks/<kunci>-preview.ttf (sekitar 10-20 KB per
berkas) dan ikut di-commit.

Pratinjau ini hanya untuk contoh tulisan di layar Paket font, supaya pengguna
melihat bentuk huruf sebelum mengunduh. Font asli tetap datang dari paket.
"""
import io
import json
import sys
import zipfile
from pathlib import Path

from fontTools import subset
from fontTools.ttLib import TTFont

PACKS = ("klasik", "puisi", "catatan", "nonfiksi", "judul")
OUT = Path("android/app/src/main/assets/fontpacks")

# Latin dasar + tanda kutip melengkung dan pisah, cukup untuk contoh tulisan.
UNICODES = list(range(0x20, 0x7F)) + [0x2018, 0x2019, 0x201C, 0x201D, 0x2013, 0x2014, 0x2026]

# Cap waktu tetap: pratinjau tidak berubah kalau dibangun ulang.
FIXED_TIME = 3849984000


def preview(data: bytes) -> bytes:
    font = TTFont(io.BytesIO(data))
    options = subset.Options()
    options.name_IDs = ["*"]
    options.name_languages = ["*"]
    options.layout_features = ["kern", "liga"]
    options.notdef_outline = True
    options.recalc_bounds = True
    options.drop_tables += ["DSIG"]
    subsetter = subset.Subsetter(options=options)
    subsetter.populate(unicodes=UNICODES)
    subsetter.subset(font)
    font["head"].modified = FIXED_TIME
    if hasattr(font, "recalcTimestamp"):
        font.recalcTimestamp = False
    out = io.BytesIO()
    font.save(out, reorderTables=False)
    return out.getvalue()


def main() -> None:
    packs = Path("android/fontpacks/packs")
    if not packs.is_dir():
        raise SystemExit(f"Folder paket tidak ada: {packs}. Jalankan make_packs.py dulu.")
    OUT.mkdir(parents=True, exist_ok=True)
    total = 0
    for key in PACKS:
        source = packs / f"{key}.libratamentumfont"
        with zipfile.ZipFile(source) as zf:
            manifest = json.loads(zf.read("pack.json"))
            first = manifest["fonts"][0]["key"]
            data = zf.read(f"fonts/{first}-regular.ttf")
        small = preview(data)
        target = OUT / f"{key}-preview.ttf"
        target.write_bytes(small)
        total += len(small)
        print(f"{target.name:24} {len(small):>7} bytes  ({first})")
    print(f"total {total} bytes di {OUT}")
    if total > 400_000:
        print("PERINGATAN: total pratinjau melebihi 400 KB. Periksa ukuran APK.", file=sys.stderr)


if __name__ == "__main__":
    main()

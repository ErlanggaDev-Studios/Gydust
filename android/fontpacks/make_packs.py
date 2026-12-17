#!/usr/bin/env python3
"""Bangun paket font Libratamentum (.libratamentumfont) dan packs.json.

Jalankan dari akar repo:
  python3 android/fontpacks/make_packs.py <folder-sumber> [folder-keluar]

Bawaan folder-keluar adalah android/fontpacks/packs, yang ikut di-commit.
Berkas di folder itu dipakai aplikasi hanya setelah diunggah ke rilis GitHub
tag fontpack-v1. Langkahnya ada di android/fontpacks/RILIS.md.

Setelah membangun paket, jalankan juga:
  python3 android/fontpacks/make_previews.py
Skrip itu membuat font pratinjau di android/app/src/main/assets/fontpacks.

<folder-sumber> berisi subfolder per font dari https://github.com/google/fonts
(lisensi SIL Open Font License, teksnya ada di OFL.txt tiap subfolder).

Font variabel dikunci ke satu berat: 400 untuk regular, 700 untuk tebal.
Tanpa ini, font seperti Bitter dan Josefin Sans tersimpan di berat tipis
atau hitam. Nama di dalam berkas juga diganti agar Android mengenalinya
sebagai satu keluarga.

Isi zip .libratamentumfont:
  pack.json             {"pack": "<kunci>", "fonts": [{"key","label","license"}...]}
  fonts/<huruf>-<gaya>.ttf   gaya: regular, bold, italic
  licenses/<huruf>.txt
"""
import hashlib
import io
import json
import re
import sys
import zipfile
from pathlib import Path

from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

# nama -> (subfolder sumber, gaya -> berkas). Gaya yang tidak ada memakai regular.
FONTS = {
    "Source Serif 4": ("sourceserif4", {
        "regular": "SourceSerif4.ttf", "italic": "SourceSerif4-Italic.ttf"}),
    "Vollkorn": ("vollkorn", {
        "regular": "Vollkorn.ttf", "italic": "Vollkorn-Italic.ttf"}),
    "Libre Baskerville": ("librebaskerville", {
        "regular": "LibreBaskerville.ttf", "italic": "LibreBaskerville-Italic.ttf"}),
    "Cormorant Garamond": ("cormorantgaramond", {
        "regular": "CormorantGaramond.ttf", "italic": "CormorantGaramond-Italic.ttf"}),
    "Spectral": ("spectral", {
        "regular": "Spectral-Regular.ttf", "bold": "Spectral-Bold.ttf",
        "italic": "Spectral-Italic.ttf"}),
    "IM Fell English": ("imfellenglish", {
        "regular": "IMFeENrm28P.ttf", "italic": "IMFeENit28P.ttf"}),
    "Atkinson Hyperlegible": ("atkinsonhyperlegible", {
        "regular": "AtkinsonHyperlegible-Regular.ttf",
        "bold": "AtkinsonHyperlegible-Bold.ttf",
        "italic": "AtkinsonHyperlegible-Italic.ttf"}),
    "Fraunces": ("fraunces", {
        "regular": "Fraunces.ttf", "italic": "Fraunces-Italic.ttf"}),
    "Bitter": ("bitter", {"regular": "Bitter.ttf", "italic": "Bitter-Italic.ttf"}),
    "Josefin Sans": ("josefinsans", {
        "regular": "JosefinSans.ttf", "italic": "JosefinSans-Italic.ttf"}),
    "Cinzel": ("cinzel", {"regular": "Cinzel.ttf"}),
}

# Aplikasi mengunduh dari rilis GitHub. Berkas di repo hanya untuk diunggah.
PACK_TAG = "fontpack-v1"
PACK_BASE = (
    "https://github.com/ErlanggaDev-Studios/Libratamentum/releases/download/"
    f"{PACK_TAG}/"
)

PACKS = [
    ("klasik", "Klasik Buku", "Novel dan naskah sastra. Bersih, hangat, tegas.",
     ["Source Serif 4", "Vollkorn", "Libre Baskerville"]),
    ("puisi", "Puisi & Surat", "Tipis dan anggun untuk puisi, surat, dan fragmen pendek.",
     ["Cormorant Garamond", "Spectral", "IM Fell English"]),
    ("catatan", "Tulisan Cepat", "Bentuk huruf sangat jelas. Nyaman untuk menulis lama.",
     ["Atkinson Hyperlegible"]),
    ("nonfiksi", "Naskah Klasik", "Kokoh untuk non-fiksi, esai, dan catatan panjang.",
     ["Fraunces", "Bitter"]),
    ("judul", "Aksen Judul", "Untuk judul bab dan judul buku yang kuat.",
     ["Josefin Sans", "Cinzel", "Fraunces"]),
]

WEIGHT = {"regular": 400, "bold": 700, "italic": 400}
# Detik sejak 1904-01-01 (format head.modified) untuk 2026-01-01 00:00 UTC.
FIXED_TIME = 3849984000
ITALIC = {"italic"}
# Os/2 fsSelection: bit 5 = bold, bit 0 = italic.
FIXED_FAMILIES = {
    "Fraunces": "Fraunces",
    "Josefin Sans": "Josefin Sans",
    "Bitter": "Bitter",
    "Cormorant Garamond": "Cormorant Garamond",
    "IM FELL English": "IM Fell English",
}


def slug(name: str) -> str:
    return name.lower().replace(" ", "-")


def style_name(gaya: str) -> str:
    return {"regular": "Regular", "bold": "Bold", "italic": "Italic"}[gaya]


def fix_style(path: Path, data: bytes, family: str, gaya: str) -> bytes:
    """Kunci berat dan beri nama keluarga yang benar. Berkas non-variabel tetap diubah namanya."""
    font = TTFont(io.BytesIO(data))
    if "fvar" in font:
        axes = {}
        for axis in font["fvar"].axes:
            if axis.axisTag == "wght":
                axes["wght"] = WEIGHT[gaya]
            elif axis.axisTag == "opsz":
                axes["opsz"] = axis.defaultValue
            else:
                # SOFT dan WONK: pakai nilai tengah agar tidak terlalu ekstrem.
                axes[axis.axisTag] = axis.defaultValue
        font = instancer.instantiateVariableFont(font, axes, updateFontNames=False)

    name = font["name"]
    sub = style_name(gaya)
    # Nama penuh memakai spasi besar untuk sebagian font (Fraunces 9pt Black).
    family = FIXED_FAMILIES.get(family, family)
    for record in list(name.names):
        if record.nameID in (1, 2, 3, 4, 16, 17, 21, 22):
            if record.nameID in (1, 16):
                value = family if record.nameID == 1 else family + " Libratamentum"
            elif record.nameID in (2, 17):
                if record.nameID == 2 and gaya == "regular":
                    value = "Regular"
                elif record.nameID == 2:
                    value = "Bold" if gaya == "bold" else "Italic"
                else:
                    value = sub
            elif record.nameID == 3:
                value = f"{family}-{sub};Libratamentum"
            elif record.nameID == 4:
                value = f"{family} {sub}"
            else:
                value = sub
            name.setName(value, record.nameID, record.platformID,
                         record.platEncID, record.langID)

    os2 = font["OS/2"]
    os2.usWeightClass = WEIGHT[gaya]
    italic = gaya == "italic"
    if italic:
        os2.fsSelection = (os2.fsSelection | 1) & ~(1 << 5)
        font["head"].macStyle |= 2
    else:
        os2.fsSelection = (os2.fsSelection & ~1)
        if gaya == "bold":
            os2.fsSelection |= 1 << 5
            font["head"].macStyle |= 1
        else:
            os2.fsSelection &= ~(1 << 5)
            font["head"].macStyle &= ~1

    # Cap waktu tetap. Tanpa ini, hash berubah tiap kali dibangun ulang.
    font["head"].modified = FIXED_TIME
    out = io.BytesIO()
    # Jangan biarkan fontTools menimpa head.modified dengan jam sekarang.
    if hasattr(font, "recalcTimestamp"):
        font.recalcTimestamp = False
    font.save(out, reorderTables=False)
    return out.getvalue()


def main() -> None:
    if len(sys.argv) not in (2, 3):
        raise SystemExit(__doc__)
    src = Path(sys.argv[1])
    out = Path(sys.argv[2]) if len(sys.argv) == 3 else Path("android/fontpacks/packs")
    out.mkdir(parents=True, exist_ok=True)

    files = {}
    for name, (folder, styles) in FONTS.items():
        entry = {}
        for gaya, file in styles.items():
            raw = (src / folder / file).read_bytes()
            if raw[:4] not in (b"\x00\x01\x00\x00", b"OTTO", b"true"):
                raise SystemExit(f"Bukan TTF/OTF: {folder}/{file}")
            entry[f"fonts/{slug(name)}-{gaya}.ttf"] = fix_style(
                src / folder / file, raw, name, gaya)
        entry[f"licenses/{slug(name)}.txt"] = (src / folder / "OFL.txt").read_bytes()
        files[name] = entry
        print(f"  siap {name}")

    catalog = []
    for key, label, detail, names in PACKS:
        manifest = {"pack": key, "fonts": [
            {"key": slug(n), "label": n, "license": "OFL-1.1"} for n in names]}
        target = out / f"{key}.libratamentumfont"
        with zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED) as zf:
            # Waktu tetap supaya hash tidak berubah walau dibangun ulang.
            for path, data in [("pack.json", json.dumps(
                    manifest, ensure_ascii=False, indent=2).encode()), *(
                    (p, d) for n in names for p, d in files[n].items())]:
                info = zipfile.ZipInfo(path, date_time=(2026, 1, 1, 0, 0, 0))
                info.compress_type = zipfile.ZIP_DEFLATED
                zf.writestr(info, data)
        data = target.read_bytes()
        catalog.append({
            "key": key, "label": label, "detail": detail, "fonts": names,
            "bytes": len(data), "sha256": hashlib.sha256(data).hexdigest(),
            "url": [PACK_BASE + target.name],
        })
        print(f"{target.name:22} {len(data):>9} bytes  {len(names)} huruf")

    (out / "packs.json").write_text(
        json.dumps({"version": 1, "packs": catalog}, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8")
    print("packs.json siap")


if __name__ == "__main__":
    main()

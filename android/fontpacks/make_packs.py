#!/usr/bin/env python3
"""Bangun paket font Tinta (.tintafont) dan packs.json.

Jalankan: python3 android/fontpacks/make_packs.py <folder-sumber> <folder-keluar>

<folder-sumber> berisi subfolder per font dari https://github.com/google/fonts
(lisensi SIL Open Font License, teksnya ada di OFL.txt tiap subfolder).

Isi zip .tintafont:
  pack.json             {"pack": "<kunci>", "fonts": [{"key","label","license"}...]}
  fonts/<huruf>-<gaya>.ttf   gaya: regular, bold, italic
  licenses/<huruf>.txt
"""
import hashlib
import json
import sys
import zipfile
from pathlib import Path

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


def slug(name: str) -> str:
    return name.lower().replace(" ", "-")


def main() -> None:
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    src, out = Path(sys.argv[1]), Path(sys.argv[2])
    out.mkdir(parents=True, exist_ok=True)

    files = {}  # nama -> {"fonts/...": bytes, "licenses/...": bytes}
    for name, (folder, styles) in FONTS.items():
        entry = {}
        for style, file in styles.items():
            data = (src / folder / file).read_bytes()
            if data[:4] not in (b"\x00\x01\x00\x00", b"OTTO", b"true"):
                raise SystemExit(f"Bukan TTF/OTF: {folder}/{file}")
            entry[f"fonts/{slug(name)}-{style}.ttf"] = data
        entry[f"licenses/{slug(name)}.txt"] = (src / folder / "OFL.txt").read_bytes()
        files[name] = entry

    catalog = []
    for key, label, detail, names in PACKS:
        manifest = {"pack": key, "fonts": [
            {"key": slug(n), "label": n, "license": "OFL-1.1"} for n in names]}
        target = out / f"{key}.tintafont"
        with zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED) as zf:
            zf.writestr("pack.json", json.dumps(manifest, ensure_ascii=False, indent=2))
            for name in names:
                for path, data in files[name].items():
                    zf.writestr(path, data)
        data = target.read_bytes()
        catalog.append({
            "key": key, "label": label, "detail": detail, "fonts": names,
            "bytes": len(data), "sha256": hashlib.sha256(data).hexdigest(), "url": [],
        })
        print(f"{target.name:22} {len(data):>9} bytes  {len(names)} huruf")

    (out / "packs.json").write_text(
        json.dumps({"version": 1, "packs": catalog}, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8")
    print("packs.json siap")


if __name__ == "__main__":
    main()

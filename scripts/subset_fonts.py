#!/usr/bin/env python3
"""
Dinle v1.4.0 — Font alt kümeleme ve Türkçe karakter doğrulama betiği.

Kullanım:
  python3 -m venv .venv-fonts && source .venv-fonts/bin/activate
  pip install fonttools
  python3 scripts/subset_fonts.py --input raw_fonts --output app/src/main/res/font
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path
from fontTools.subset import main as pyftsubset_main
from fontTools.ttLib import TTFont

# Basic Latin, Latin-1 (ÇÖÜÂÎÛ, «»), Latin Extended-A (ĞğİıŞş + Avrupa dilleri),
# Genel Noktalama (“”‘’—–…), Para Birimleri (₺€), ™ ve −
UNICODES = ",".join([
    "U+0020-007E",
    "U+00A0-00FF",
    "U+0100-017F",
    "U+02BB-02BC",
    "U+02C6",
    "U+02DA",
    "U+02DC",
    "U+2000-206F",
    "U+20A0-20CF",
    "U+2122",
    "U+2212",
])

# Türkçe `fi` ligatür koruması için `locl` zorunludur.
LAYOUT_FEATURES = "kern,liga,clig,calt,locl,mark,mkmk"

REQUIRED_TR_CHARS = "ÇçĞğİıÖöŞşÜüÂâÎîÛû"
OPTIONAL_TYPO_CHARS = "₺—–“”‘’…"

# Android res/font/<ad>.(ttf|otf) -> ham dosya adı adayları (static/ klasöründen)
# Not: Literata zaten gömülü, Roboto ise Android sistem fontudur (0 KB).
FONT_MAP: dict[str, list[str]] = {
    # A. Serif (Literata hariç)
    "merriweather_regular": ["Merriweather-Regular.ttf", "Merriweather_24pt-Regular.ttf"],
    "merriweather_italic": ["Merriweather-Italic.ttf", "Merriweather_24pt-Italic.ttf"],
    "merriweather_bold": ["Merriweather-Bold.ttf", "Merriweather_24pt-Bold.ttf"],
    "merriweather_bold_italic": ["Merriweather-BoldItalic.ttf", "Merriweather_24pt-BoldItalic.ttf"],

    "source_serif_4_regular": ["SourceSerif4-Regular.ttf", "SourceSerif4_24pt-Regular.ttf"],
    "source_serif_4_italic": ["SourceSerif4-Italic.ttf", "SourceSerif4_24pt-Italic.ttf"],
    "source_serif_4_bold": ["SourceSerif4-Bold.ttf", "SourceSerif4_24pt-Bold.ttf"],
    "source_serif_4_bold_italic": ["SourceSerif4-BoldItalic.ttf", "SourceSerif4_24pt-BoldItalic.ttf"],

    "lora_regular": ["Lora-Regular.ttf"],
    "lora_italic": ["Lora-Italic.ttf"],
    "lora_bold": ["Lora-Bold.ttf"],
    "lora_bold_italic": ["Lora-BoldItalic.ttf"],

    # B. Sans-Serif (Roboto sistem fontu)
    "source_sans_3_regular": ["SourceSans3-Regular.ttf"],
    "source_sans_3_italic": ["SourceSans3-Italic.ttf"],
    "source_sans_3_bold": ["SourceSans3-Bold.ttf"],
    "source_sans_3_bold_italic": ["SourceSans3-BoldItalic.ttf"],

    "pt_sans_regular": ["PTSans-Regular.ttf"],
    "pt_sans_italic": ["PTSans-Italic.ttf"],
    "pt_sans_bold": ["PTSans-Bold.ttf"],
    "pt_sans_bold_italic": ["PTSans-BoldItalic.ttf"],

    "noto_sans_regular": ["NotoSans-Regular.ttf"],
    "noto_sans_italic": ["NotoSans-Italic.ttf"],
    "noto_sans_bold": ["NotoSans-Bold.ttf"],
    "noto_sans_bold_italic": ["NotoSans-BoldItalic.ttf"],

    # C. Erişilebilirlik
    "atkinson_hyperlegible_regular": [
        "AtkinsonHyperlegibleNext-Regular.ttf",
        "AtkinsonHyperlegible-Regular.ttf",
    ],
    "atkinson_hyperlegible_italic": [
        "AtkinsonHyperlegibleNext-Italic.ttf",
        "AtkinsonHyperlegible-Italic.ttf",
    ],
    "atkinson_hyperlegible_bold": [
        "AtkinsonHyperlegibleNext-Bold.ttf",
        "AtkinsonHyperlegible-Bold.ttf",
    ],
    "atkinson_hyperlegible_bold_italic": [
        "AtkinsonHyperlegibleNext-BoldItalic.ttf",
        "AtkinsonHyperlegible-BoldItalic.ttf",
    ],

    "opendyslexic_regular": ["OpenDyslexic-Regular.otf", "OpenDyslexic-Regular.ttf"],
    "opendyslexic_italic": ["OpenDyslexic-Italic.otf", "OpenDyslexic-Italic.ttf"],
    "opendyslexic_bold": ["OpenDyslexic-Bold.otf", "OpenDyslexic-Bold.ttf"],
    "opendyslexic_bold_italic": ["OpenDyslexic-BoldItalic.otf", "OpenDyslexic-BoldItalic.ttf"],

    # D. Monospace
    "roboto_mono_regular": ["RobotoMono-Regular.ttf"],
    "roboto_mono_italic": ["RobotoMono-Italic.ttf"],
    "roboto_mono_bold": ["RobotoMono-Bold.ttf"],
    "roboto_mono_bold_italic": ["RobotoMono-BoldItalic.ttf"],

    "source_code_pro_regular": ["SourceCodePro-Regular.ttf"],
    "source_code_pro_italic": ["SourceCodePro-Italic.ttf"],
    "source_code_pro_bold": ["SourceCodePro-Bold.ttf"],
    "source_code_pro_bold_italic": ["SourceCodePro-BoldItalic.ttf"],

    # E. Dekoratif (Alice: tek ağırlık, Comfortaa: italiksiz)
    "alice_regular": ["Alice-Regular.ttf"],
    "comfortaa_regular": ["Comfortaa-Regular.ttf"],
    "comfortaa_bold": ["Comfortaa-Bold.ttf"],
}


def find_source(input_dir: Path, candidates: list[str]) -> Path | None:
    lower_candidates = {c.lower() for c in candidates}
    for path in input_dir.rglob("*"):
        if path.is_file() and path.name.lower() in lower_candidates:
            return path
    return None


def inspect_font(font_path: Path) -> tuple[bool, list[str], list[str], bool]:
    with TTFont(font_path) as font:
        is_variable = "fvar" in font
        cmap = font.getBestCmap() or {}
        missing_tr = [ch for ch in REQUIRED_TR_CHARS if ord(ch) not in cmap]
        missing_typo = [ch for ch in OPTIONAL_TYPO_CHARS if ord(ch) not in cmap]
        has_locl = False
        if "GSUB" in font and font["GSUB"].table.FeatureList:
            has_locl = any(
                f.FeatureTag == "locl"
                for f in font["GSUB"].table.FeatureList.FeatureRecord
            )
    return is_variable, missing_tr, missing_typo, has_locl


def subset_one(src: Path, dst: Path) -> None:
    args = [
        str(src),
        f"--output-file={dst}",
        f"--unicodes={UNICODES}",
        f"--layout-features={LAYOUT_FEATURES}",
        "--recommended-glyphs",
        "--name-IDs=0,1,2,4,6,16,17",
        "--drop-tables+=DSIG",
    ]
    pyftsubset_main(args)


def main() -> int:
    parser = argparse.ArgumentParser(description="Dinle v1.4.0 font subsetter")
    parser.add_argument("--input", type=Path, required=True, help="Ham TTF/OTF klasörü")
    parser.add_argument("--output", type=Path, required=True, help="Hedef app/src/main/res/font klasörü")
    parser.add_argument("--strict-tr", action="store_true", help="Türkçe karakter eksiğinde hata kodu dön")
    args = parser.parse_args()

    if not args.input.is_dir():
        print(f"Hata: Girdi klasörü bulunamadı: {args.input}", file=sys.stderr)
        return 1

    args.output.mkdir(parents=True, exist_ok=True)

    total_in = 0
    total_out = 0
    missing_files: list[str] = []
    tr_warnings: list[str] = []
    var_warnings: list[str] = []

    print(f"{'Hedef Dosya':<38} {'Ham':>7} {'AltKüme':>8} {'locl':>5}  Durum")
    print("-" * 82)

    for res_name, candidates in FONT_MAP.items():
        src = find_source(args.input, candidates)
        if src is None:
            missing_files.append(f"{res_name} ({', '.join(candidates)})")
            print(f"{res_name:<38} {'YOK':>7} {'-':>8} {'-':>5}  BULUNAMADI")
            continue

        is_var, _, _, _ = inspect_font(src)
        if is_var:
            var_warnings.append(f"{res_name} -> {src.name}")

        ext = src.suffix.lower()
        dst = args.output / f"{res_name}{ext}"
        subset_one(src, dst)

        in_kb = src.stat().st_size / 1024
        out_kb = dst.stat().st_size / 1024
        total_in += src.stat().st_size
        total_out += dst.stat().st_size

        _, missing_tr, missing_typo, has_locl = inspect_font(dst)
        status_parts = []
        if is_var:
            status_parts.append("UYARI:VARIABLE")
        if missing_tr:
            tr_warnings.append(f"{dst.name}: eksik TR {''.join(missing_tr)}")
            status_parts.append(f"EKSIK_TR:{''.join(missing_tr)}")
        else:
            status_parts.append("TR_OK")
        if missing_typo:
            status_parts.append(f"opsiyonel_eksik:{''.join(missing_typo)}")

        locl_str = "evet" if has_locl else "yok"
        print(f"{dst.name:<38} {in_kb:>6.0f}K {out_kb:>7.0f}K {locl_str:>5}  {' | '.join(status_parts)}")

    print("-" * 82)
    print(f"Toplam: {total_in / 1024 / 1024:.2f} MB -> {total_out / 1024 / 1024:.2f} MB")

    if missing_files:
        print("\nEksik kaynak dosyalar:")
        for item in missing_files:
            print(f"  - {item}")

    if var_warnings:
        print("\nDeğişken font uyarısı (Google Fonts ZIP içindeki static/ klasörünü kullanın):")
        for item in var_warnings:
            print(f"  - {item}")

    if tr_warnings:
        print("\nTürkçe karakter eksiği bulunan fontlar:")
        for item in tr_warnings:
            print(f"  - {item}")

    if missing_files or var_warnings or (args.strict_tr and tr_warnings):
        return 2
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

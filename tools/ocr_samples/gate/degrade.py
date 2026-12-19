"""Makes degraded copies of team-written OCR samples (Day 7, M1 and O1).

Usage: python3 -I tools/ocr_samples/gate/degrade.py <out folder> <image> [<image> ...]
Variants per image: q40 (JPEG quality 40), half (50% down then up), blur (Gaussian radius 1.5),
rot3 (3 degrees, white fill), wa (WhatsApp-like: longest side at most 1600 px, JPEG quality 70).
"""
import os
import sys

from PIL import Image, ImageFilter


def variants(img):
    img = img.convert("RGB")
    w, h = img.size
    yield "q40", img, 40
    yield "half", img.resize((max(1, w // 2), max(1, h // 2)), Image.BILINEAR).resize((w, h), Image.BILINEAR), None
    yield "blur", img.filter(ImageFilter.GaussianBlur(1.5)), None
    yield "rot3", img.rotate(3, resample=Image.BICUBIC, expand=True, fillcolor=(255, 255, 255)), None
    scale = min(1.0, 1600 / max(w, h))
    small = img.resize((max(1, round(w * scale)), max(1, round(h * scale))), Image.LANCZOS) if scale < 1 else img
    yield "wa", small, 70


def main():
    out = sys.argv[1]
    os.makedirs(out, exist_ok=True)
    for path in sys.argv[2:]:
        base = os.path.splitext(os.path.basename(path))[0]
        with Image.open(path) as src:
            for tag, img, quality in variants(src):
                if quality is None:
                    name = f"{base}__{tag}.png"
                    img.save(os.path.join(out, name))
                else:
                    name = f"{base}__{tag}.jpg"
                    img.save(os.path.join(out, name), quality=quality)
                print(name, img.size[0], "x", img.size[1])


if __name__ == "__main__":
    main()

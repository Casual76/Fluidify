"""Scrive l'icona di Fluidify in tutte le risorse dell'app, telefono e orologio, e quella dello Store.

    python tools/icon.py

Gli originali sono app/icon-src/icona-giorno.png e icona-notte.png: 2160 px, il quadro intero da 108 dp. Come sono
nati (le onde, il vetro della F) sta in docs/piano-4.0/icona-nuova.

L'icona adattiva ha il disegno intero nel primo piano, onde comprese: la F e' di vetro e quello che si vede dentro sono
le onde dietro, piegate. Su due strati un lanciatore che li muove li staccherebbe. Lo sfondo e' solo il colore che
c'e' dove il disegno non arriva.
Di notte il telefono prende mipmap-night. L'orologio no: li' lo sfondo e' sempre nero e la parte alta sparirebbe.
"""
import os
from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "app", "icon-src")
DENSITIES = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}


def visible(img):
    """Il centro da 72 dp, quello che un lanciatore fa vedere."""
    n = img.width
    return img.crop((n // 6, n // 6, n - n // 6, n - n // 6))


def masked(img, px, radius):
    """Ritagliata coi bordi lisci; radius in parti del lato."""
    k = 8
    mask = Image.new("L", (px * k, px * k), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, px * k - 1, px * k - 1), radius * px * k, fill=255)
    out = img.resize((px, px), Image.LANCZOS).convert("RGBA")
    out.putalpha(mask.resize((px, px), Image.LANCZOS))
    return out


def save(img, *path):
    path = os.path.join(ROOT, *path)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path, optimize=True)


day = Image.open(os.path.join(SRC, "icona-giorno.png")).convert("RGB")
night = Image.open(os.path.join(SRC, "icona-notte.png")).convert("RGB")
for name, scale in DENSITIES.items():
    full, small = round(108 * scale), round(48 * scale)
    for module, art, folder in (("app", day, "mipmap-"), ("wear", day, "mipmap-"), ("app", night, "mipmap-night-")):
        res = (module, "src", "main", "res", folder + name)
        save(art.resize((full, full), Image.LANCZOS), *res, "ic_launcher_foreground.png")
        if folder == "mipmap-":
            save(masked(visible(art), small, 0.27), *res, "ic_launcher.png")
            save(masked(visible(art), small, 0.5), *res, "ic_launcher_round.png")
save(visible(day).resize((512, 512), Image.LANCZOS), "store", "icon.png")

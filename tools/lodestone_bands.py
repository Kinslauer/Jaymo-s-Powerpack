"""Draws the lodestones' gold (Andy's pick, 2026-12-24: "dark red bands through their gold").

Reads the Solmeri's Gravitas textures (the arm coats solmeri_0-4 and veins, the whole body's, and the three plate shapes) and writes a
lodestone copy of each beside it (solmeri_lode_<n>.png, solmeri_lode_veins_<n>.png, plate_solmeri_<shape>_lode.png):
every BAND_EVERY-th row of gold, BAND_ROWS rows deep, turned a dark iron red with the gold's own shading kept.
The glow masks are left as they are. Run from the repo root: python3 tools/lodestone_bands.py
"""
from pathlib import Path

from PIL import Image

DIR = Path("kingdoms/src/main/resources/assets/jaymoskingdoms/textures/entity/valor")
BAND_EVERY, BAND_ROWS = 4, 1
DARK, LIGHT = (46, 8, 10), (150, 34, 30)


def band(src: Path, dst: Path) -> None:
    im = Image.open(src).convert("RGBA")
    w, h = im.size
    px = im.load()
    for y in range(h):
        if y % BAND_EVERY >= BAND_ROWS:
            continue
        for x in range(w):
            r, g, b, a = px[x, y]
            if a == 0:
                continue
            t = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
            px[x, y] = tuple(round(DARK[i] + (LIGHT[i] - DARK[i]) * t) for i in range(3)) + (a,)
    im.save(dst)


def main() -> None:
    for n in range(5):
        band(DIR / f"solmeri_{n}.png", DIR / f"solmeri_lode_{n}.png")
        band(DIR / f"solmeri_veins_{n}.png", DIR / f"solmeri_lode_veins_{n}.png")
    band(DIR / "solmeri_whole.png", DIR / "solmeri_lode_whole.png")
    for shape in ("bands", "scales", "long"):
        band(DIR / f"plate_solmeri_{shape}.png", DIR / f"plate_solmeri_{shape}_lode.png")


if __name__ == "__main__":
    main()

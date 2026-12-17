"""A convict's brand (Brands, BrandLook): a 64x64 skin-shaped overlay, a seared mark on the right cheek.

Run from the repo root: python3 kingdoms/tools/gen_crime_brand.py
Writes kingdoms/src/main/resources/assets/jaymoskingdoms/textures/entity/crime_brand.png
"""
from pathlib import Path

from PIL import Image

OUT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/jaymoskingdoms/textures/entity/crime_brand.png"
# the head's front face on a 64x64 skin is x 8..15, y 8..15; the wearer's right cheek is the viewer's left, under the eye
SEAR = (92, 34, 26, 235)
RAW = (138, 58, 46, 220)
RIM = (176, 112, 96, 140)
# a small seared cross under the eye (the eyes sit on row 12)
MARK = {
    (9, 13): SEAR, (10, 13): RAW,
    (9, 14): RAW, (10, 14): SEAR,
}
RIMS = [(8, 13), (11, 14), (11, 13), (8, 14)]


def main() -> None:
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    px = img.load()
    for (x, y), c in MARK.items():
        px[x, y] = c
    for x, y in RIMS:
        if px[x, y][3] == 0:
            px[x, y] = RIM
    OUT.parent.mkdir(parents=True, exist_ok=True)
    img.save(OUT)
    print("wrote", OUT)


if __name__ == "__main__":
    main()

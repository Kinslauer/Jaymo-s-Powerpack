"""Welts on a flogged back (Hearings, WeltsLook): a 64x64 skin-shaped overlay, stripes across the body's back face only.

Run from the repo root: python3 kingdoms/tools/gen_welts.py
Writes kingdoms/src/main/resources/assets/jaymoskingdoms/textures/entity/welts.png
"""
import random
from pathlib import Path

from PIL import Image

OUT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/jaymoskingdoms/textures/entity/welts.png"
# the body's back face on a 64x64 skin: x 32..39, y 20..31
X0, X1, Y0, Y1 = 32, 40, 20, 32
RAW = (150, 28, 30, 235)
EDGE = (196, 92, 88, 150)


def main() -> None:
    rnd = random.Random(1217)
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    px = img.load()
    # six strokes, crossing at a slant from shoulder to hip, each a raw line with paler swollen edges
    for k in range(6):
        y_start = Y0 + 1 + k * 2 + rnd.choice((0, 0, 1))
        slope = rnd.choice((-0.5, -0.35, 0.35, 0.5))
        for x in range(X0, X1):
            if rnd.random() < 0.12:
                continue  # (a gap where the lash skipped)
            y = round(y_start + (x - X0 - 3.5) * slope)
            if Y0 <= y < Y1:
                px[x, y] = RAW
            for dy in (-1, 1):
                yy = y + dy
                if Y0 <= yy < Y1 and px[x, yy][3] == 0 and rnd.random() < 0.6:
                    px[x, yy] = EDGE
    OUT.parent.mkdir(parents=True, exist_ok=True)
    img.save(OUT)
    print("wrote", OUT)


if __name__ == "__main__":
    main()

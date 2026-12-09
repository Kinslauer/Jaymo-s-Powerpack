"""(Z Fighter beat sheet V1) The demon folk's horn texture: 16x16, dark horn, ridged, paler toward the tip.

Box 0,0 (2x3x2, the base) and box 8,0 (1x2.5x1, the tip). Run from the repo root.
"""
from PIL import Image

OUT = "kingdoms/src/main/resources/assets/jaymoskingdoms/textures/entity/heritage/demon_horn.png"


def main():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    for y in range(16):
        for x in range(16):
            tip = x >= 8
            # base: near black with a red-brown cast; tip: paler bone grey; ridges every other row
            base = (52, 36, 34) if not tip else (96, 84, 78)
            ridge = -10 if y % 2 == 0 else 6
            shade = (x * 7 + y * 3) % 5 - 2
            px[x, y] = tuple(max(0, min(255, c + ridge + shade * 2)) for c in base) + (255,)
    img.save(OUT)


if __name__ == "__main__":
    main()

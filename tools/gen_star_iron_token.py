"""Draws the Farwatch's star-iron token (item icon, 16x16, our own art): a dark disc of star iron with a rim, a ring cut into it
and a four-pointed star let in, lit from the top left. Writes the model and item definition too. Run it from the root:

    python -I tools/gen_star_iron_token.py
"""
import json
import math
import os

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "jaymospowers")
NAME = "star_iron_token"
OUTLINE = (18, 16, 30, 255)
RIM = ((186, 182, 214, 255), (122, 116, 158, 255), (70, 64, 104, 255))
FACE = ((78, 72, 112, 255), (56, 50, 86, 255), (40, 35, 64, 255))
CUT = (30, 26, 50, 255)
STAR = ((255, 250, 232, 255), (238, 220, 255, 255), (170, 150, 226, 255))


def main():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y in range(16):
        for x in range(16):
            dx, dy = x - 7.5, y - 7.5
            d = math.hypot(dx, dy)
            lit = -(dx + dy)
            tone = 0 if lit > 3.5 else 2 if lit < -3.5 else 1
            if d < 5.0:
                img.putpixel((x, y), CUT if 4.2 < d else FACE[tone])
            elif d < 6.4:
                img.putpixel((x, y), RIM[tone])
            elif d < 7.5:
                img.putpixel((x, y), OUTLINE)
    # the star: four long points round a bright middle
    for i in range(4):
        for j in (7, 8):
            for x, y in ((j, 7 - i), (j, 8 + i), (7 - i, j), (8 + i, j)):
                if i == 3 and j == 8:
                    continue
                img.putpixel((x, y), STAR[0 if i == 0 else 1 if i < 3 else 2])
    for x, y in ((6, 6), (9, 6), (6, 9), (9, 9)):
        img.putpixel((x, y), STAR[2])
    img.save(os.path.join(ASSETS, "textures", "item", NAME + ".png"))
    for folder, body in (("models/item", {"parent": "minecraft:item/generated", "textures": {"layer0": f"jaymospowers:item/{NAME}"}}),
                         ("items", {"model": {"type": "minecraft:model", "model": f"jaymospowers:item/{NAME}"}})):
        with open(os.path.join(ASSETS, *folder.split("/"), NAME + ".json"), "w", encoding="utf-8", newline="\n") as f:
            json.dump(body, f, indent=2)
            f.write("\n")


if __name__ == "__main__":
    main()

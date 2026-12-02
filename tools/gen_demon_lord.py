"""Writes the Master of the Abyss's skin (textures/entity/demon_lord.png): the rogue tyrant's skin
(textures/entity/rogue_fighter/tyrant.png) palette-swapped, its shading kept, to a bruised crimson, darker in shadow.
A stand-in until the art agent gives him his own look. Safe to run again:

    python3 -I tools/gen_demon_lord.py
"""
import colorsys
import os

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ENTITY = os.path.join(ROOT, "src", "main", "resources", "assets", "jaymospowers", "textures", "entity")
# (hue in shadow, hue in light, saturation in shadow, in light, brightness scale)
SWAP = (0.97, 1.02, 0.70, 0.45, 0.80)


def main():
    h0, h1, s0, s1, dim = SWAP
    im = Image.open(os.path.join(ENTITY, "rogue_fighter", "tyrant.png")).convert("RGBA")
    px = im.load()
    for y in range(im.size[1]):
        for x in range(im.size[0]):
            r, g, b, a = px[x, y]
            if not a:
                continue
            _, _, v = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)
            v = min(1.0, v * dim)
            r2, g2, b2 = colorsys.hsv_to_rgb((h0 + (h1 - h0) * v) % 1.0, s0 + (s1 - s0) * v, v)
            px[x, y] = (round(r2 * 255), round(g2 * 255), round(b2 * 255), a)
    im.save(os.path.join(ENTITY, "demon_lord.png"))


if __name__ == "__main__":
    main()

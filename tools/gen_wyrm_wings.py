#!/usr/bin/env python3
"""Paints the Xenoform Wyrm's and the Elder Wyrm's wings (client/wings/SkinWings.java, worn by EnderBody.java).

How each wing is built comes from assets/jaymospowers/wings/<name>.json, which the game reads too. The skin is painted as the wing
lies held out still and seen from above, `dense` texels to a model pixel, with two rows each of arm, finger and claw colours
under it: the painter Kingdoms' dragons have (kingdoms/tools/gen_dragon_wings.py), in these two's colours. All our own work.

Writes textures/entity/xenoform_<name>_wings.png, and the Elder's violet cracks alone in xenoform_elder_wyrm_wings_glow.png.
Run from the repository root:  python3 tools/gen_wyrm_wings.py
"""
import json
import math
import os
import sys

from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
sys.path.insert(0, os.path.join(ROOT, "kingdoms", "tools"))
from gen_dragon_wings import STRIP, cells, laid, noise, pick, rgb, spot  # noqa: E402

ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "jaymospowers")
# colours: skin (dark to light), bone (dark to light), the free edge's (the cracks' too, dim to bright, if it has any), claws
SKINS = {
    "wyrm": dict(seed=21, mem=["0b0b0d", "101012", "151517", "1b1b1e", "232327"], bone=["4a4a4a", "666666", "8a8a8a"],
                 seam=["070708", "050506", "040405"], tip="b9b9b9", cracks=False),
    "elder_wyrm": dict(seed=22, mem=["120a1c", "180e26", "201331", "2a1a40", "372353"], bone=["3b3540", "5a5261", "8c8298"],
                       seam=["a04cff", "b76dff", "d6a6ff"], tip="e3d4ff", cracks=True),
}


def paint(name, s):
    """The skin, and the cracks alone."""
    with open(os.path.join(ASSETS, "wings", name + ".json")) as f:
        w = json.load(f)
    seed = s["seed"]
    own, width, height = laid(w)
    mem, bone, seam, tip = [rgb(c) for c in s["mem"]], [rgb(c) for c in s["bone"]], [rgb(c) for c in s["seam"]], rgb(s["tip"])
    scale, last = w["fingers"][0], len(w["fingers"]) - 1
    skin, lit = Image.new("RGBA", (width, height)), Image.new("RGBA", (width, height))
    for (x, y), (bay, u, v) in own.items():
        sail, u, v = bay == last, max(0, min(1, u)), max(0, min(1, v))
        edge = 1 - v
        length = scale * 0.5 if sail else w["fingers"][bay]
        gap = min((1 - u) * 40, u * 40, v * 30) if sail else min(u, 1 - u) * v * length * 0.5
        # light runs out from the bones to the middle of each bay, in streaks along it
        l = 1.1 + min(1, gap / (scale * 0.13)) * 1.4 + (noise(u * 9 + bay * 17, v * 2.5, seed) - 0.5) * 1.7 + (noise(x / 5, y / 5, seed + 1) - 0.5) * 0.8
        if v < 0.16:
            l -= 1
        # veins: off each finger, slanting down to the free edge
        if abs((v * length / (scale * 0.16) + abs(u - 0.5) * 2.2 + noise(u * 3, v * 3 + bay * 5, seed + 2) * 0.5) % 1 - 0.5) > 0.455 and gap > 1.2:
            l -= 1.1
        tatter = spot(math.floor(u * max(5, math.floor((60 if sail else length * 0.5) / 3 + 0.5))) + bay * 31, 3, seed)
        if edge < 0.02 + tatter * 0.06 and min(u, 1 - u) > 0.05:
            continue
        c, glows = mem[pick(l)], False
        if edge < 0.09 + tatter * 0.03:
            c, glows = seam[0], s["cracks"]
        if s["cracks"] and noise(x / 16, y / 16, seed + 3) > 0.42 \
                and cells(x + 5 * noise(x / 9, y / 9, seed + 7), y + 5 * noise(x / 9, y / 9, seed + 8), seed, 34) < 1:
            c, glows = seam[min(2, math.floor(noise(x / 7, y / 7, seed + 3) * 3.4))], True
        skin.putpixel((x, y), c + (255,))
        if glows:
            lit.putpixel((x, y), c + (255,))
    for k in range(3):
        for r in range(2):
            for x in range(width):
                c = bone[max(0, min(2, r + (spot(x >> 1, k, seed) > 0.62)))] if k < 2 else tip if r else tuple(math.floor(q * 0.8 + 0.5) for q in tip)
                skin.putpixel((x, height - STRIP + k * 2 + r), c + (255,))
    return skin, lit


def main():
    out = os.path.join(ASSETS, "textures", "entity", "xenoform_%s_wings%s.png")
    for name, s in SKINS.items():
        skin, lit = paint(name, s)
        skin.save(out % (name, ""), optimize=True)
        if s["cracks"]:
            lit.save(out % (name, "_glow"), optimize=True)
        print(name, skin.size)


if __name__ == "__main__":
    main()

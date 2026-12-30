#!/usr/bin/env python3
"""The other two shapes the Reef King draws the Living Blade in, an axe and a whip, painted in the blade's own five colours
(textures/item/reef/living_blade.png is the Black Panther Mod's, CC0 1.0; these are ours).

    python3 tools/gen_living_blade_shapes.py
"""
import os

from PIL import Image

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "jaymospowers", "textures", "item", "reef")
RAMP = {"1": (26, 4, 6), "2": (42, 5, 8), "3": (110, 11, 18), "4": (217, 22, 34)}
AXE = [
    "................",
    "....4433........",
    "...4433333......",
    "..443333333.332.",
    "..43333333333321",
    ".443333222333321",
    ".43333222333321.",
    ".4333222.332321.",
    ".433322.332.321.",
    "..4332.332..321.",
    "...42.332..3321.",
    ".....332..3321..",
    "....342...221...",
    "...332..........",
    "..332...........",
    "..21............",
]
WHIP = [
    "................",
    ".....33443......",
    "...332..1332....",
    "..32......132...",
    ".32...333..32...",
    ".3...32.13.132..",
    ".3..32...3..3...",
    ".32.3...32.132..",
    "..3.332332.32...",
    "..32.1331.32....",
    "...332..332.....",
    "....14442.......",
    "....332.........",
    "...332..........",
    "..342...........",
    "..21............",
]
for name, grid in (("axe", AXE), ("whip", WHIP)):
    image = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(grid):
        for x, c in enumerate(row):
            if c in RAMP:
                image.putpixel((x, y), RAMP[c] + (255,))
    image.save(os.path.join(OUT, "living_blade_%s.png" % name))

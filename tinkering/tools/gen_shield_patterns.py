#!/usr/bin/env python3
"""Draws the small shield icons of the banner patterns the game gained after Tinkers' Construct drew its own.

Run from tinkering/. Tones are those of Tinkers' other small patterns; the shield colours them by the dye.
"""
from PIL import Image

LIGHT, SHADE = (240, 240, 240, 255), (212, 212, 212, 255)
PATTERNS = {
	"flow": ["######", "#....#", "#.##.#", "#.#..#", "#.####", "#....."],
	"guster": ["..##..", "..++..", "######", ".++++.", "..##..", "..+..."],
}
FOLDERS = ["travelers/shield/banner", "plate/shield/banner_small"]

for name, rows in PATTERNS.items():
	icon = Image.new("RGBA", (16, 16))
	for y, row in enumerate(rows):
		for x, cell in enumerate(row):
			if cell != ".":
				icon.putpixel((5 + x, 5 + y), LIGHT if cell == "#" else SHADE)
	for folder in FOLDERS:
		icon.save(f"src/main/resources/assets/tconstruct/textures/item/tool/armor/{folder}/{name}.png")

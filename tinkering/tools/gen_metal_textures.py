#!/usr/bin/env python3
"""Draws the ore, ingots, blocks, molten metal and trim colours of ardite and alumite from Tinkers' own cobalt and steel.

Run from tinkering/. Ardite's ingot, nugget and storage block are Tinkers' (they still ship with the mod, unused); the
rest is recoloured here. The part textures of tools and armour are made in game, by the client command
`/tconstruct generate part_textures missing tconstruct:<metal>`.
"""
import shutil
from pathlib import Path

from PIL import Image

ROOT = Path("src/main/resources/assets/tconstruct/textures")

# darkest to lightest, eight tones each
ARDITE = ["4B0A05", "721106", "99290A", "B84410", "D66113", "E88317", "F2B124", "FFD56A"]
ALUMITE = ["1E1C33", "2C2A44", "4A4468", "6E5F80", "967C9B", "C49AAE", "EBC4C8", "FFF0E8"]


def rgb(tone):
	return tuple(int(tone[i:i + 2], 16) for i in (0, 2, 4))


def ramp(tones, at):
	"""The colour at 0..1 along the tones"""
	place = max(0.0, min(1.0, at)) * (len(tones) - 1)
	low = min(int(place), len(tones) - 2)
	a, b = rgb(tones[low]), rgb(tones[low + 1])
	return tuple(round(x + (y - x) * (place - low)) for x, y in zip(a, b))


def light(pixel):
	return 0.3 * pixel[0] + 0.59 * pixel[1] + 0.11 * pixel[2]


def recolour(source, target, tones, picks=lambda p: True, low=0.0, high=1.0, turn=None):
	"""Spreads the picked pixels of a texture over the tones by brightness, keeping the rest"""
	image = Image.open(ROOT / f"{source}.png").convert("RGBA")
	if turn is not None:
		image = image.transpose(turn)
	pixels = list(image.getdata())
	picked = [light(p) for p in pixels if p[3] and picks(p)]
	least, span = min(picked), max(max(picked) - min(picked), 1)
	image.putdata([
		ramp(tones, low + (high - low) * (light(p) - least) / span) + (p[3],) if p[3] and picks(p) else p
		for p in pixels])
	path = ROOT / f"{target}.png"
	path.parent.mkdir(parents=True, exist_ok=True)
	image.save(path)


def blue(pixel):
	"""The cobalt in cobalt ore, not the netherrack around it"""
	return pixel[2] > pixel[0]


MIRROR = Image.Transpose.FLIP_LEFT_RIGHT

recolour("block/cobalt_ore", "block/ardite_ore", ARDITE, picks=blue, low=0.12, turn=MIRROR)
recolour("item/materials/raw_cobalt", "item/materials/raw_ardite", ARDITE, turn=MIRROR)
recolour("block/storage/raw_cobalt", "block/storage/raw_ardite", ARDITE, low=0.12, turn=MIRROR)
recolour("item/materials/cobalt_ingot", "item/materials/alumite_ingot", ALUMITE, low=0.12)
recolour("item/materials/cobalt_nugget", "item/materials/alumite_nugget", ALUMITE, low=0.12)
recolour("block/storage/steel", "block/storage/alumite", ALUMITE, low=0.3)

for metal, tones, folder, low in [("ardite", ARDITE, "ore", 0.45), ("alumite", ALUMITE, "alloy", 0.6)]:
	recolour("trims/color_palettes/cobalt", f"trims/color_palettes/{metal}", ["000000"] + tones[1:])
	for flow in ("still", "flowing", "camera"):
		target = f"fluid/molten/{folder}/{metal}/{flow}"
		recolour(f"fluid/molten/{flow}", target, tones, low=low)
		if flow != "camera":
			shutil.copyfile(ROOT / f"fluid/molten/{flow}.png.mcmeta", ROOT / f"{target}.png.mcmeta")

"""The Gatekeeper's clothes for each stage of his real fight, beside the white that tools/recolour_gatekeeper.py makes: his first, black cloth
with silver trim (Eternal Starlight's own colours for him, MIT, LeoMinecraftModding), and his last, the Kingslayer's red, white and gold.

Usage: python3 -I tools/gatekeeper_looks.py <original skin.png> <original overlay.png>     (from the root; the originals are in git)"""
import random, sys
from pathlib import Path
from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent))
from gen_false_gatekeeper import AT, hood

HEAD = (0, 0, 32, 16)


def light(c):
	return (c[0] * 3 + c[1] * 6 + c[2]) / 10


def king(img, skin):
	"""Navy cloth to red, dark panels to white, silver trim to gold. His head is bare: all of it as dark as his face."""
	out = img.copy()
	for y in range(img.height):
		for x in range(img.width):
			r, g, b, a = img.getpixel((x, y))
			if a == 0:
				continue
			on_head = y < 16 and (x < 32 or not skin)
			if on_head and skin:
				if (r, g, b) == (255, 255, 255) or light((r, g, b)) > 150:
					continue
				v = 9 + (x * 7 + y * 3) % 5 + (5 if y < 9 else 0)
				out.putpixel((x, y), (v, v - 3, v + 7, a))
				continue
			if on_head:
				out.putpixel((x, y), (0, 0, 0, 0))
				continue
			l = light((r, g, b))
			if l > 95 and not skin:
				c = (min(255, int(120 + l * 0.52)), min(255, int(82 + l * 0.46)), int(22 + l * 0.22))
			elif b - min(r, g) > 8:
				c = (int(104 + l * 1.6), int(16 + l * 0.42), int(20 + l * 0.42))
			elif skin and l < 3:
				continue
			else:
				v = int(min(236, 176 + l * 0.7))
				c = (v, v - 3, v - 10)
			out.putpixel((x, y), (*c, a))
	return out


def cloak(cloth, trim, seed):
	"""As the white one: the cloth on the left (four folds down it, each 7 rows on from the last, the last one hemmed), the tendrils' black on the right."""
	rnd = random.Random(seed)
	out = Image.open(AT / "the_gatekeeper_cloak.png").convert("RGBA")
	for y in range(64):
		for x in range(32):
			shade = 1.0 - (y % 32) * 0.008 - (0.14 if x % 5 == 0 else 0.0) + rnd.uniform(-0.05, 0.05)
			out.putpixel((x, y), (*(max(0, min(255, int(v * shade))) for v in cloth), 255))
	for i in range(4):
		wide = 10 + i
		for x0 in (1, 2 + wide):
			rows = range(i * 7 + 1, i * 7 + (6 if i == 3 else 7))
			for y in rows:
				for x in (x0, x0 + wide - 1):
					out.putpixel((x, y), (*trim, 255))
			if i == 3:
				for x in range(x0, x0 + wide):
					out.putpixel((x, i * 7 + 5), (*trim, 255))
					if x % 2:
						out.putpixel((x, i * 7 + 4), (*(int(v * 0.8) for v in trim), 255))
	return out


if __name__ == "__main__":
	skin, overlay = (Image.open(p).convert("RGBA") for p in sys.argv[1:3])
	skin.save(AT / "gatekeeper_dark.png")
	overlay.save(AT / "gatekeeper_dark_overlay.png")
	cloak((30, 30, 48), (150, 162, 186), 11).save(AT / "gatekeeper_dark_cloak.png")
	hood(overlay)[0].save(AT / "false_gatekeeper_dark_hood.png")
	king(skin, True).save(AT / "gatekeeper_king.png")
	king(overlay, False).save(AT / "gatekeeper_king_overlay.png")
	cloak((168, 26, 30), (232, 184, 74), 13).save(AT / "gatekeeper_king_cloak.png")

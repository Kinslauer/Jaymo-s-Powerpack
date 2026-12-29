"""The Gatekeeper's white (after the Quiet One's cloak in the Long Defence film): recolours Eternal Starlight's own skin and
clothes for him (MIT, LeoMinecraftModding) from the originals in git, and draws the cloak's texture.

Usage: python tools/recolour_gatekeeper.py <original skin.png> <original overlay.png> <out folder>
The navy cloth goes white, the dark panels go to plate grey, the silver trim goes black; his dark face and white eyes stay."""
import colorsys, random, sys
from PIL import Image

FACE = (8, 8, 16, 16)


def recolour(img, skin):
	out = img.copy()
	for y in range(img.height):
		for x in range(img.width):
			r, g, b, a = img.getpixel((x, y))
			if a == 0 or skin and FACE[0] <= x < FACE[2] and FACE[1] <= y < FACE[3]:
				continue
			light, blue = (r * 3 + g * 6 + b) / 10, b - min(r, g)
			if light > 95 and not skin:
				v = int(20 + (255 - light) * 0.16)
				c = (v, v, v + 3)
			elif blue > 8:
				v = int(min(236, 172 + light * 1.35))
				c = (v, v - 2, v - 9)
			elif skin and light < 3:
				continue
			else:
				v = int(84 + light * 0.75)
				c = (v, v + 1, v + 5)
			out.putpixel((x, y), (*c, a))
	return out


def cloak():
	"""Left half: white cloth, frayed darker at the hem. Right half: the tendrils, white as the Quiet One's, with grey strands wound round them."""
	rnd = random.Random(7)
	out = Image.new("RGBA", (64, 64))
	for y in range(64):
		for x in range(64):
			if x < 32:
				v = 226 - (y % 32) // 2 - (10 if x % 5 == 0 else 0) + rnd.randint(-4, 4)
				c = (v, v - 2, v - 9)
			else:
				strand = (x + y // 2) % 9
				v = 222 + rnd.randint(-4, 4) - (46 if strand == 0 else 20 if strand == 1 else 0)
				c = (v, v - 2, v - 8)
			out.putpixel((x, y), (*c, 255))
	return out


if __name__ == "__main__":
	skin, overlay, to = sys.argv[1:4]
	recolour(Image.open(skin).convert("RGBA"), True).save(f"{to}/the_gatekeeper.png")
	recolour(Image.open(overlay).convert("RGBA"), False).save(f"{to}/the_gatekeeper_overlay.png")
	cloak().save(f"{to}/the_gatekeeper_cloak.png")

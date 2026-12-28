"""A false Gatekeeper's pictures, from the Gatekeeper's own clothes (the_gatekeeper_overlay.png; Eternal Starlight's, MIT, recoloured by
tools/recolour_gatekeeper.py): the light that shows through its seam, its hood in two halves with the works that were in it, and their glow.

Usage: python3 -I tools/gen_false_gatekeeper.py     (from the root; run it again when his clothes change)"""
from pathlib import Path
from PIL import Image

AT = Path(__file__).resolve().parent.parent / "kingdoms/src/main/resources/assets/jaymoskingdoms/textures/entity/starlight"
LIGHT, HOT = (255, 166, 61, 255), (255, 226, 160, 255)
STEEL = [(38, 40, 46, 255), (58, 61, 69, 255), (84, 88, 98, 255), (118, 123, 134, 255)]
# the crack down the front of him, a pixel to a row, from his crown to his belt (the column, on a face eight wide)
HEAD_CRACK = [4, 4, 3, 3, 4, 4, 3, 4]
CHEST_CRACK = [4, 3, 3, 4, 5, 4, 4, 3]
CROWN_CRACK = [4, 3, 4, 4, 5, 4, 4, 4]


def seam(clothes):
	"""Drawn over his clothes, on whichever of their two layers is outermost at each place."""
	out = Image.new("RGBA", (64, 64))

	def light(x, y, over, colour):
		if clothes.getpixel(over)[3]:
			out.putpixel(over, colour)
		elif clothes.getpixel((x, y))[3]:
			out.putpixel((x, y), colour)

	for i, c in enumerate(CROWN_CRACK):
		light(8 + c, i, (40 + c, i), LIGHT)
	for i, c in enumerate(HEAD_CRACK):
		light(8 + c, 8 + i, (40 + c, 8 + i), HOT if i in (2, 5) else LIGHT)
	for i, c in enumerate(CHEST_CRACK):
		light(20 + c, 20 + i, (20 + c, 36 + i), HOT if i == 3 else LIGHT)
	return out


def hood(clothes):
	"""The two halves (each a box 4 by 8 by 8: at 0,0 and 0,20) and the works (5 by 6 by 6 at 32,0; their neck 3 by 2 by 3 at 32,16)."""
	out, glow = Image.new("RGBA", (64, 64)), Image.new("RGBA", (64, 64))
	head = clothes.crop((0, 0, 32, 16))
	head.alpha_composite(clothes.crop((32, 0, 64, 16)))

	def put(box, to):
		out.paste(head.crop(box), to)

	# his right half: its side, the front's first four across, the back's last four
	put((0, 8, 8, 16), (0, 8))
	put((8, 8, 12, 16), (8, 8))
	put((28, 8, 32, 16), (20, 8))
	put((8, 0, 12, 8), (8, 0))
	put((16, 0, 20, 8), (12, 0))
	# and his left
	put((12, 8, 16, 16), (8, 28))
	put((16, 8, 24, 16), (12, 28))
	put((24, 8, 28, 16), (20, 28))
	put((12, 0, 16, 8), (8, 20))
	put((20, 0, 24, 8), (12, 20))
	# where they came apart: a steel frame, lit along its edge
	for x0, y0 in ((12, 8), (0, 28)):
		for y in range(8):
			for x in range(8):
				edge = x in (0, 7) or y in (0, 7)
				rib = x in (2, 5) or y == 4
				out.putpixel((x0 + x, y0 + y), STEEL[2 if edge else 1 if rib else 0])
				if edge and (x + y) % 3:
					glow.putpixel((x0 + x, y0 + y), LIGHT)
	# the works: plates, a lit slit where its eyes are, lamps up its back
	for y in range(12):
		for x in range(22):
			if y < 6 and not 6 <= x < 16:
				continue
			out.putpixel((32 + x, y), STEEL[3 if y == 6 else 0 if x in (5, 11, 16) else 1 if y % 3 == 2 else 2])
	for x in range(6, 11):
		out.putpixel((32 + x, 8), STEEL[0])
		glow.putpixel((32 + x, 8), HOT if x in (7, 9) else LIGHT)
	for x, y in ((38, 11), (40, 11), (42, 11), (50, 8), (52, 8), (50, 10), (52, 10), (40, 2), (40, 4), (34, 9), (45, 9)):
		glow.putpixel((x, y), LIGHT)
	for y in range(5):
		for x in range(12):
			if y < 3 and not 3 <= x < 9:
				continue
			out.putpixel((32 + x, 16 + y), STEEL[1 if x % 2 else 0])
	return out, glow


if __name__ == "__main__":
	clothes = Image.open(AT / "the_gatekeeper_overlay.png").convert("RGBA")
	seam(clothes).save(AT / "false_gatekeeper_seam.png")
	halves, lit = hood(clothes)
	halves.save(AT / "false_gatekeeper_hood.png")
	lit.save(AT / "false_gatekeeper_hood_glow.png")

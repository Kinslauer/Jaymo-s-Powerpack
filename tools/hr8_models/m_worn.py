"""The endless bandolier's worn look: a strap across the chest with three flasks of toxin and a brass clasp, as a worn look
(assets/jaymospowers/worn_looks.json, read by client/baubles/WornLooks: parts on the body bone with vanilla box UVs).
The entry is merged into the file; tools/gen_worn_looks.py rewrites that file from its own table, so its look for this item
has to be kept there too if that generator is run."""
from __future__ import annotations

import json
import math
import os

from PIL import Image

from .common import ALL, POWERS, box_faces, colours, note, save_png

ID = "jaymospowers:endless_bandolier"
STRAP = dict(uv=[0, 0], frm=[-1.5, -7.5, -2.0], size=[3, 15, 4], inflate=0.35, fit=False)
FLASKS = [dict(uv=[16, 0], frm=[-1.0, y, -3.7], size=[2, 3, 2], inflate=0.0, fit=False) for y in (-5.0, -1.0, 3.0)]
CLASP = dict(uv=[16, 8], frm=[-1.0, 6.2, -3.0], size=[2, 2, 1], inflate=0.0, fit=False)


def texture():
	img = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
	px = img.load()
	L, LD, B, G, V = ALL["leather"], ALL["leatherdk"], ALL["brass"], ALL["glass"], ALL["venom"]

	def fill(box, fn):
		u, v = box["uv"]
		w, h, d = box["size"]
		for name, (x, y, fw, fh) in box_faces(u, v, w, h, d).items():
			for j in range(fh):
				for i in range(fw):
					c = fn(name, i, j, fw, fh)
					if c:
						px[x + i, y + j] = tuple(c) + (255,)
	fill(STRAP, lambda n, i, j, w, h: (L[4] if n == "top" else LD[1] if n == "bottom" else (B[4] if j % 4 == 1 and i == w // 2 and n == "front" else L[3] if j % 4 else L[2])))
	fill(FLASKS[0], lambda n, i, j, w, h: (V[5] if n == "top" else V[2] if n == "bottom" else (LD[4] if j == 0 else G[5] if i == 0 else V[4] if j == 1 else V[3])))
	fill(CLASP, lambda n, i, j, w, h: B[5] if (i + j) % 2 == 0 else B[3])
	return img


def build():
	img = texture()
	save_png(img, os.path.join(POWERS, "textures", "entity", "worn", "endless_bandolier.png"))
	path = os.path.join(POWERS, "worn_looks.json")
	with open(path, encoding="utf-8") as f:
		looks = json.load(f)
	looks[ID] = {
		"texture": "jaymospowers:textures/entity/worn/endless_bandolier.png", "width": 64, "height": 32, "hide_cape": False,
		"parts": [{"bone": "body", "pivot": [0, 6.0, 0], "rot": [0, 0, round(-math.radians(36), 4)],
			"boxes": [STRAP] + FLASKS + [CLASP], "swing": None, "sides": "right", "armour": "chest", "children": []}]}
	with open(path, "w", encoding="utf-8", newline="\n") as f:
		json.dump(looks, f, indent=1)
		f.write("\n")
	note(id="endless_bandolier_worn", group="T-D3 endless bandolier (worn)", kind="worn look entry jaymospowers:endless_bandolier in worn_looks.json (one body part: strap, three flasks, clasp) + texture",
		files=["worn_looks.json (entry added)", "textures/entity/worn/endless_bandolier.png"], colours=colours(img))
	return img

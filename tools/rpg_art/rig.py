"""A model of jointed boxes with its own texture and its own movements, written as the game's BbModel reads them
(kingdoms' client/bb/BbModel.java: assets/jaymoskingdoms/bbmodels/<name>.json and textures/entity/bb/<name>.png).

Everything is in the game's model space: y down, the feet at 24, the front toward -z, sixteen to a block. A box is given in its bone's own
space; a painter (kit.solid and its like) says each texel, one to a unit.
"""
from __future__ import annotations

import json
import math
import os

import numpy as np
from PIL import Image

from . import kit
from .preview import rot


class Rig:
	def __init__(self, width=64, height=64):
		self.w, self.h = width, height
		self.bones, self.boxes, self.cells, self.shelf, self.anims = {}, [], {}, [0, 0, 0], {}

	def bone(self, name, pivot=(0, 0, 0), parent=None, turn=(0, 0, 0)):
		"""A joint at `pivot` in its parent's space, resting at `turn` (degrees). Parents before children."""
		assert parent is None or parent in self.bones, parent
		self.bones[name] = (parent, tuple(pivot), tuple(turn))
		return self

	def _room(self, bw, bh):
		x, y, tall = self.shelf
		if x + bw > self.w:
			x, y, tall = 0, y + tall, 0
		assert y + bh <= self.h, f"the texture is full: {y + bh} > {self.h}"
		self.shelf = [x + bw, y, max(tall, bh)]
		return x, y

	def box(self, bone, pos, size, paint, grow=0.0, pivot=None, turn=None, pair=False):
		"""A box on a bone; with a pivot its place and turn are about that. `pair`: its mirror image too, on the left_ bone of a right_ one."""
		self._box(bone, pos, size, paint, grow, pivot, turn, False)
		if pair:
			m = (-pos[0] - size[0], pos[1], pos[2])
			self._box(bone.replace("right_", "left_"), m, size, paint, grow, pivot and (-pivot[0], pivot[1], pivot[2]), turn and (turn[0], -turn[1], -turn[2]), True)
		return self

	def _box(self, bone, pos, size, paint, grow, pivot, turn, flip):
		assert bone in self.bones, bone
		w, h, d = (int(math.ceil(s)) for s in size)
		u, v = self._room(2 * (w + d), h + d)
		for face, (fx, fy, fw, fh) in kit.faces(u, v, w, h, d).items():
			for y in range(fh):
				for x in range(fw):
					f = {"right": "left", "left": "right"}.get(face, face) if flip else face
					self.cells[(fx + x, fy + y)] = paint(f, fw - 1 - x if flip else x, y, fw, fh)
		self.boxes.append((bone, tuple(pos), tuple(size), (w, h, d), (u, v), grow, pivot or (0, 0, 0), turn or (0, 0, 0)))

	def anim(self, name, length, *tracks, loop=True):
		"""`tracks`: (bone, "rot" | "pos" | "scale", [(seconds, x, y, z), ...]), eased from key to key."""
		for bone, _, _ in tracks:
			assert bone in self.bones, bone
		self.anims[name] = (length, loop, tracks)
		return self

	def texture(self, *ramps):
		img = Image.new("RGBA", (self.w, self.h), (0, 0, 0, 0))
		for p, ch in self.cells.items():
			img.putpixel(p, kit.ink(ch, ramps))
		return img

	def _quads(self, box):
		_, pos, size, (w, h, d), (u, v), g, pivot, turn = box
		x0, y0, z0 = (p - g for p in pos)
		x1, y1, z1 = (p + s + g for p, s in zip(pos, size))
		m, off = rot(turn), np.array(pivot, float)
		# corners in the game's own order; a corner's texel edge follows from where it is
		order = {"front": ((1, 0, 0), (0, 0, 0), (0, 1, 0), (1, 1, 0)), "back": ((0, 0, 1), (1, 0, 1), (1, 1, 1), (0, 1, 1)),
			"right": ((0, 0, 0), (0, 0, 1), (0, 1, 1), (0, 1, 0)), "left": ((1, 0, 1), (1, 0, 0), (1, 1, 0), (1, 1, 1)),
			"top": ((0, 0, 0), (1, 0, 0), (1, 0, 1), (0, 0, 1)), "bottom": ((0, 1, 1), (1, 1, 1), (1, 1, 0), (0, 1, 0))}
		normal = {"front": (0, 0, -1), "back": (0, 0, 1), "right": (-1, 0, 0), "left": (1, 0, 0), "top": (0, -1, 0), "bottom": (0, 1, 0)}
		at = {"front": lambda c: (c[0], c[1]), "back": lambda c: (1 - c[0], c[1]), "right": lambda c: (1 - c[2], c[1]), "left": lambda c: (c[2], c[1]),
			"top": lambda c: (c[0], 1 - c[2]), "bottom": lambda c: (c[0], 1 - c[2])}
		out, uv = [], kit.faces(u, v, w, h, d)
		for face, corners in order.items():
			fx, fy, fw, fh = uv[face]
			quad = []
			for c in corners:
				p = off + m @ np.array([(x0, x1)[c[0]], (y0, y1)[c[1]], (z0, z1)[c[2]]], float)
				a, b = at[face](c)
				quad += [round(float(q), 3) + 0.0 for q in p] + [round((fx + a * fw) / self.w, 5), round((fy + b * fh) / self.h, 5)]
			out.append(quad + [round(float(q), 4) + 0.0 for q in m @ np.array(normal[face], float)])
		return out

	def write(self, name, *ramps, texture=True):
		names = list(self.bones)
		bones = []
		for n, (parent, pivot, turn) in self.bones.items():
			quads = [q for b in self.boxes if b[0] == n for q in self._quads(b)]
			bones.append({"name": n, "parent": -1 if parent is None else names.index(parent), "pivot": list(pivot), "rot": [round(math.radians(a), 4) for a in turn], "quads": quads})
		anims = {k: {"len": length, "loop": "loop" if loop else "once", "tracks": [{"bone": b, "ch": ch, "keys": [list(key) + [1] for key in keys]} for b, ch, keys in tracks]}
			for k, (length, loop, tracks) in self.anims.items()}
		path = os.path.join(kit.KINGDOMS, "bbmodels", name + ".json")
		with open(path, "w", encoding="utf-8", newline="\n") as f:
			f.write('{"tex": [%d, %d], "bones": [\n' % (self.w, self.h))
			f.write(",\n".join(' {"name": %s, "parent": %d, "pivot": %s, "rot": %s, "quads": [%s]}' % (json.dumps(b["name"]), b["parent"], json.dumps(b["pivot"]), json.dumps(b["rot"]),
				",\n  ".join(json.dumps(q) for q in b["quads"])) for b in bones))
			f.write("\n], \"anims\": " + json.dumps(anims) + "}\n")
		if texture:
			img = self.texture(*ramps)
			kit.save(img, kit.KINGDOMS, "textures", "entity", "bb", name + ".png")
			return img

	# ---- for the previews ---------------------------------------------------------------------------------------------------------------

	def pose(self, anim=None, t=0.0):
		"""Each bone's way from its own space to the model's, `t` seconds into an animation (keys eased by a straight line: near enough)."""
		add = {}
		if anim:
			length, _, tracks = self.anims[anim]
			for bone, ch, keys in tracks:
				s = t % length
				a = max((k for k in keys if k[0] <= s), key=lambda k: k[0], default=keys[0])
				b = min((k for k in keys if k[0] >= s), key=lambda k: k[0], default=keys[-1])
				f = 0 if b[0] == a[0] else (s - a[0]) / (b[0] - a[0])
				add[(bone, ch)] = [x + (y - x) * f for x, y in zip(a[1:], b[1:])]
		frames = {}
		for n, (parent, pivot, turn) in self.bones.items():
			up = frames[parent] if parent else (lambda p: p)
			at = np.array(pivot, float) + np.array(add.get((n, "pos"), (0, 0, 0)), float)
			m = rot([a + b for a, b in zip(turn, add.get((n, "rot"), (0, 0, 0)))])
			k = np.array(add.get((n, "scale"), (1, 1, 1)), float)
			frames[n] = lambda p, up=up, at=at, m=m, k=k: up(at + m @ (np.asarray(p, float) * k))
		return frames

	def draw(self, scene, img, frames):
		for bone, pos, size, whole, uv, g, pivot, turn in self.boxes:
			m, off, f = rot(turn), np.array(pivot, float), frames[bone]
			k = np.array(size, float) / np.array(whole, float)
			scene.box(img, uv, whole, (0, 0, 0), 0, lambda p, m=m, off=off, f=f, pos=pos, size=size, k=k, g=g: f(off + m @ (np.array(pos) - g + p * k * (1 + 2 * g / np.array(size)))))

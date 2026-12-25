"""Draws what the game would: a player in a set's worn layers and raised pieces, seen from the front and the back, and sheets of
icons. For the PR's previews only; nothing here ships."""
from __future__ import annotations

import math
import os

import numpy as np
from PIL import Image, ImageDraw

from . import kit

PIVOT = {"head": (0, 0, 0), "body": (0, 0, 0), "right_arm": (-5, 2, 0), "left_arm": (5, 2, 0), "right_leg": (-1.9, 12, 0), "left_leg": (1.9, 12, 0)}
SHADE = {"top": 1.0, "bottom": 0.55, "front": 0.86, "back": 0.86, "right": 0.68, "left": 0.68}
BODY = [("head", (-4, -8, -4), (8, 8, 8), "head", False), ("body", (-4, 0, -2), (8, 12, 4), "body", False),
	("right_arm", (-3, -2, -2), (4, 12, 4), "arm", False), ("left_arm", (-1, -2, -2), (4, 12, 4), "arm", True),
	("right_leg", (-2, 0, -2), (4, 12, 4), "leg", False), ("left_leg", (-2, 0, -2), (4, 12, 4), "leg", True)]
POSE = {"right_arm": (0, 0, 4), "left_arm": (0, 0, -4)}


def rot(deg):
	x, y, z = (math.radians(a) for a in deg)
	rx = np.array([[1, 0, 0], [0, math.cos(x), -math.sin(x)], [0, math.sin(x), math.cos(x)]])
	ry = np.array([[math.cos(y), 0, math.sin(y)], [0, 1, 0], [-math.sin(y), 0, math.cos(y)]])
	rz = np.array([[math.cos(z), -math.sin(z), 0], [math.sin(z), math.cos(z), 0], [0, 0, 1]])
	return rz @ ry @ rx


class Scene:
	def __init__(self, yaw=0.0, pitch=0.0, scale=8, size=(260, 330), centre=(0, 7, 0)):
		self.m = rot((pitch, 0, 0)) @ rot((0, yaw, 0))
		self.scale, self.size, self.centre = scale, size, np.array(centre, float)
		self.rgb = np.zeros((size[1], size[0], 4), np.uint8)
		self.z = np.full((size[1], size[0]), 1e9)

	def quad(self, o, u, v, tex, bright):
		"""A textured parallelogram: corner o, edges u (texture x) and v (texture y)."""
		o = self.m @ (np.asarray(o, float) - self.centre)
		u, v = self.m @ np.asarray(u, float), self.m @ np.asarray(v, float)
		s = self.scale
		ox, oy = o[0] * s + self.size[0] / 2, o[1] * s + self.size[1] / 2
		a, b, c, d = u[0] * s, v[0] * s, u[1] * s, v[1] * s
		det = a * d - b * c
		if abs(det) < 1e-6:
			return
		xs, ys = [ox, ox + a, ox + b, ox + a + b], [oy, oy + c, oy + d, oy + c + d]
		x0, x1 = max(0, int(min(xs))), min(self.size[0] - 1, int(max(xs)) + 1)
		y0, y1 = max(0, int(min(ys))), min(self.size[1] - 1, int(max(ys)) + 1)
		if x1 < x0 or y1 < y0:
			return
		gx, gy = np.meshgrid(np.arange(x0, x1 + 1) + 0.5 - ox, np.arange(y0, y1 + 1) + 0.5 - oy)
		p, q = (d * gx - b * gy) / det, (a * gy - c * gx) / det
		inside = (p >= 0) & (p < 1) & (q >= 0) & (q < 1)
		h, w = tex.shape[:2]
		col = tex[np.clip((q * h).astype(int), 0, h - 1), np.clip((p * w).astype(int), 0, w - 1)]
		depth = o[2] + p * u[2] + q * v[2]
		zb = self.z[y0:y1 + 1, x0:x1 + 1]
		hit = inside & (col[..., 3] > 25) & (depth < zb - 1e-4)
		zb[hit] = depth[hit]
		out = col.astype(float).copy()
		out[..., :3] *= bright
		out[..., 3] = 255
		self.rgb[y0:y1 + 1, x0:x1 + 1][hit] = out[hit].astype(np.uint8)

	def box(self, tex, uv, size, pos, grow, frame, flip=False):
		"""A box with vanilla's box UV, in `frame` (a function from the box's space to the model's)."""
		w, h, d = size
		x0, y0, z0 = (p - grow for p in pos)
		x1, y1, z1 = pos[0] + w + grow, pos[1] + h + grow, pos[2] + d + grow
		a = np.asarray(tex)
		corner = {"front": ((x0, y0, z0), (1, 0, 0), (0, 1, 0)), "right": ((x0, y0, z1), (0, 0, -1), (0, 1, 0)), "left": ((x1, y0, z0), (0, 0, 1), (0, 1, 0)),
			"back": ((x1, y0, z1), (-1, 0, 0), (0, 1, 0)), "top": ((x0, y0, z1), (1, 0, 0), (0, 0, -1)), "bottom": ((x0, y1, z1), (1, 0, 0), (0, 0, -1))}
		ext = np.array([x1 - x0, y1 - y0, z1 - z0])
		for face, (fx, fy, fw, fh) in kit.faces(uv[0], uv[1], w, h, d).items():
			src = face
			if flip:
				src = {"right": "left", "left": "right"}.get(face, face)
				fx, fy, fw, fh = kit.faces(uv[0], uv[1], w, h, d)[src]
			t = a[fy:fy + fh, fx:fx + fw]
			if t.size == 0 or not t[..., 3].any():
				continue
			if flip:
				t = t[:, ::-1]
			o, u, v = corner[face]
			u, v = np.array(u) * ext, np.array(v) * ext
			p0, p1, p2 = frame(np.array(o, float)), frame(np.array(o, float) + u), frame(np.array(o, float) + v)
			n = np.cross(p1 - p0, p2 - p0)
			n = self.m @ (n / (np.linalg.norm(n) or 1))
			light = 0.62 + 0.38 * max(0.0, float(np.dot(-n if n[2] > 0 else n, np.array([-0.35, -0.75, -0.55]) / 0.995)))
			self.quad(p0, p1 - p0, p2 - p0, t, light)

	def image(self):
		return Image.fromarray(self.rgb, "RGBA")


def skin():
	"""A plain mannequin: a face, a grey shirt, dark trousers."""
	img = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
	px = img.load()
	for part, colour in (("head", (196, 150, 118)), ("body", (104, 112, 122)), ("arm", (196, 150, 118)), ("leg", (66, 70, 92))):
		for fx, fy, fw, fh in kit.faces(*kit.BOX[part]).values():
			for y in range(fh):
				for x in range(fw):
					px[fx + x, fy + y] = colour + (255,)
	for x in (9, 14):
		px[x, 12] = (240, 240, 240, 255)
	for x in (10, 13):
		px[x, 12] = (60, 70, 120, 255)
	for y in range(8, 10):
		for x in range(0, 32):
			px[x, y] = (84, 58, 40, 255)
	for y in range(0, 8):
		for x in range(8, 16):
			px[x, y] = (84, 58, 40, 255)
	for y in range(8, 15):
		for x in range(24, 32):
			px[x, y] = (84, 58, 40, 255)
	return img


def frame_of(bone, pivot=None, r=None):
	base = np.array(PIVOT[bone], float)
	turn = rot(POSE.get(bone, (0, 0, 0)))
	inner = rot(r) if r else np.eye(3)
	off = np.array(pivot, float) if pivot else np.zeros(3)
	return lambda p: base + turn @ (off + inner @ p)


def figure(scene, worn=None, legs=None, raised=(), slots=("head", "chest", "legs", "feet")):
	base = skin()
	for bone, pos, size, part, flip in BODY:
		u, v = kit.BOX[part][:2]
		scene.box(base, (u, v), size, pos, 0, frame_of(bone), flip)
		if legs is not None and part in ("body", "leg") and "legs" in slots:
			scene.box(legs, (u, v), size, pos, 0.5, frame_of(bone), flip)
		slot = {"head": "head", "body": "chest", "arm": "chest", "leg": "feet"}[part]
		if worn is not None and slot in slots:
			scene.box(worn, (u, v), size, pos, 0.9 if part == "leg" else 1.0, frame_of(bone), flip)
	for shape, tex in raised:
		for p in shape.pieces:
			if p["slot"] in slots:
				r = [math.degrees(a) for a in p["rot"]] if "rot" in p else None
				scene.box(tex, p["uv"], p["size"], p["pos"], p.get("grow", 0), frame_of(p["bone"], p.get("pivot"), r))


def look_boxes(scene, look, tex, over=(1.22, 1.04, 1.5)):
	"""A worn look (worn_looks.json) on the body, pushed out over a chestplate as the game does."""
	def walk(part, frame):
		r, p = rot([math.degrees(a) for a in part["rot"]]), np.array(part["pivot"], float)
		stretch = np.array(over if part["armour"] else (1, 1, 1), float)
		here = lambda q, frame=frame: frame(p + r @ (stretch * q))
		for b in part["boxes"]:
			size = [math.ceil(v) for v in b["size"]]
			k = np.array(b["size"]) / np.array(size)
			frm = np.array(b["frm"], float)
			scene.box(tex, b["uv"], size, (0, 0, 0), 0, lambda q, k=k, frm=frm: here(frm + q * k))
		for c in part["children"]:
			walk(c, here)
	for part in look["parts"]:
		walk(part, frame_of("body"))


def held_model(scene, elements, img, frame):
	"""A cube item model's elements (16 to a block, y up) drawn through `frame` from model space."""
	a = np.asarray(img.convert("RGBA"))
	k = a.shape[1] / 16
	for e in elements:
		(x0, y0, z0), (x1, y1, z1) = e["from"], e["to"]
		turn = lambda q: q
		if "rotation" in e:
			r = e["rotation"]
			org, m = np.array(r["origin"], float), rot([r["angle"] if r["axis"] == ax else 0 for ax in "xyz"])
			turn = lambda q, org=org, m=m: org + m @ (q - org)
		corner = {"south": ((x0, y1, z1), (x1, y1, z1), (x0, y0, z1)), "north": ((x1, y1, z0), (x0, y1, z0), (x1, y0, z0)), "west": ((x0, y1, z0), (x0, y1, z1), (x0, y0, z0)),
			"east": ((x1, y1, z1), (x1, y1, z0), (x1, y0, z1)), "up": ((x0, y1, z0), (x1, y1, z0), (x0, y1, z1)), "down": ((x0, y0, z1), (x1, y0, z1), (x0, y0, z0))}
		for face, spec in e["faces"].items():
			u0, v0, u1, v1 = (c * k for c in spec["uv"])
			t = a[int(min(v0, v1)):max(int(np.ceil(max(v0, v1))), int(min(v0, v1)) + 1), int(min(u0, u1)):max(int(np.ceil(max(u0, u1))), int(min(u0, u1)) + 1)]
			t = t[:, ::-1] if u1 < u0 else t
			t = t[::-1] if v1 < v0 else t
			p0, p1, p2 = (frame(turn(np.array(c, float))) for c in corner[face])
			n = scene.m @ np.cross(p1 - p0, p2 - p0)
			n = n / (np.linalg.norm(n) or 1)
			light = 1.0 if e.get("light_emission") else 0.62 + 0.38 * max(0.0, float(np.dot(-n if n[2] > 0 else n, np.array([-0.35, -0.75, -0.55]) / 0.995)))
			scene.quad(p0, p1 - p0, p2 - p0, t, light)


HANDHELD = {"thirdperson_righthand": {"rotation": [0, -90, 55], "translation": [0, 4.0, 0.5], "scale": [0.85, 0.85, 0.85]}}


def in_hand(display=None, left=False):
	"""From an item model's space to the figure's, as ItemInHandLayer puts it in the right (or left) hand."""
	d = (display or HANDHELD)
	t = d.get("thirdperson_lefthand") if left else None
	t = t or d["thirdperson_righthand"]
	r, tr, sc = list(t["rotation"]), list(t["translation"]), np.array(t["scale"], float)
	if left:
		r, tr = [r[0], -r[1], -r[2]] if "thirdperson_lefthand" not in d else r, [-tr[0], tr[1], tr[2]] if "thirdperson_lefthand" not in d else tr
	# the game turns x, then y, then z about fixed axes of the hand (a quaternion rotationXYZ)
	a, b, c = (math.radians(v) for v in r)
	mx = np.array([[1, 0, 0], [0, math.cos(a), -math.sin(a)], [0, math.sin(a), math.cos(a)]])
	my = np.array([[math.cos(b), 0, math.sin(b)], [0, 1, 0], [-math.sin(b), 0, math.cos(b)]])
	mz = np.array([[math.cos(c), -math.sin(c), 0], [math.sin(c), math.cos(c), 0], [0, 0, 1]])
	m = mx @ my @ mz
	arm = frame_of("left_arm" if left else "right_arm")
	flip = rot((-90, 0, 0)) @ rot((0, 180, 0))
	side = -1 if left else 1
	return lambda q: arm(flip @ (np.array([side * 1.0, 2.0, -10.0]) + np.array(tr, float) + m @ (sc * (q - 8.0))))


def views(worn, legs, raised=(), scale=8, yaws=(28, 205), pitch=12, size=None, extra=None):
	size = size or (int(30 * scale), int(43 * scale))
	out = Image.new("RGBA", (size[0] * len(yaws), size[1]), (0, 0, 0, 0))
	for i, yaw in enumerate(yaws):
		s = Scene(yaw, pitch, scale, size, (0, 7.5, 0))
		figure(s, worn, legs, raised)
		if extra:
			extra(s)
		out.alpha_composite(s.image(), (i * size[0], 0))
	return out


def board(tiles, path, cols, title="", bg=(118, 122, 128), text=(20, 22, 26)):
	"""A labelled sheet of pictures [(label, image)], each row as tall as its tallest."""
	pad = 10
	cw = max(im.width for _, im in tiles) + pad
	lines = [tiles[i:i + cols] for i in range(0, len(tiles), cols)]
	tall = [max(im.height for _, im in row) + 22 for row in lines]
	head = 26 if title else 6
	out = Image.new("RGB", (cw * cols + pad, sum(tall) + head + pad), bg)
	d = ImageDraw.Draw(out)
	if title:
		d.text((pad, 8), title, fill=text)
	y = head
	for row, h in zip(lines, tall):
		for i, (label, im) in enumerate(row):
			x = pad + i * cw
			d.text((x, y + 2), label, fill=text)
			out.paste(im, (x, y + 16), im)
		y += h
	os.makedirs(os.path.dirname(path) or ".", exist_ok=True)
	out.save(path)
	return path


def big(img, k=8):
	return img.resize((img.width * k, img.height * k), Image.NEAREST)

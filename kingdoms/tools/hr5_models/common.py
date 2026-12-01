"""Shared pieces for the Hunter's Road 5 models: palettes from vstyle MAT ramps, hand-placed surface painters (no noise,
no gradients), a rig builder that packs one UV rect per distinct box, a keyframe-pose animation writer and exporters."""
from __future__ import annotations

import json
import os
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.dirname(HERE))

from corpse_eaters.common import (  # noqa: E402,F401
	ART_DIR, ASSETS, MAT, ROOT, Z, IndexedSheet, RigBuilder, export_java_block_json, paint_claw_tip, paint_shaded_box,
	to_bbmodel, uid,
)

# ---------------------------------------------------------------- ramps (darkest 0 -> lightest 6), all from vstyle MAT steps
M = MAT
STONE = M["stone"]
DIAMOND = M["diamond"]
IRON = M["iron"]
SLATE = [M["iron"][0], M["netherite"][1], M["netherite"][2], M["netherite"][3], M["netherite"][4], M["netherite"][5], M["netherite"][6]]
ICE_HIDE = list(M["iron"])
ICE_CRYSTAL = [M["diamond"][1], M["diamond"][2], M["diamond"][3], M["diamond"][4], M["diamond"][5], M["diamond"][6], M["iron"][6]]
ICE_PALE = [M["iron"][1], M["iron"][2], M["diamond"][3], M["iron"][3], M["iron"][4], M["iron"][5], M["iron"][6]]
MOSS = [M["diamond"][0], M["diamond"][1], M["diamond"][2], M["wood"][2], M["wood"][3], M["wood"][4], M["wood"][5]]
BARK = list(M["wood"])
LICHEN = [M["stone"][1], M["stone"][2], M["stone"][3], M["stone"][4], M["stone"][5], M["stone"][6], M["iron"][5]]
BONE = [M["stone"][0], M["stone"][1], M["stone"][2], M["stone"][3], M["stone"][4], M["stone"][5], M["iron"][5]]
FOAM = [M["iron"][2], M["iron"][3], M["iron"][4], M["iron"][4], M["iron"][5], M["iron"][5], M["iron"][6]]
BLOOD = [M["copper"][0], M["copper"][1], M["copper"][2], M["copper"][3], M["copper"][3], M["copper"][3], M["copper"][3]]
AMBER = [M["gold"][0], M["gold"][1], M["gold"][2], M["gold"][3], M["gold"][4], M["gold"][4], M["gold"][5]]
FROST_EYES = [M["diamond"][1], M["diamond"][2], M["diamond"][3], M["diamond"][4], M["diamond"][5], M["diamond"][5], M["diamond"][6]]
RUST = [M["wood"][0], M["copper"][0], M["copper"][1], M["copper"][2], M["copper"][3], M["gold"][1], M["gold"][2]]
STEEL = list(M["iron"])
CLAY = [M["wood"][0], M["copper"][0], M["copper"][1], M["copper"][2], M["copper"][3], M["copper"][3], M["copper"][3]]
DULL_STEEL = [M["iron"][0], M["iron"][1], M["iron"][2], M["iron"][3], M["iron"][3], M["iron"][4], M["iron"][4]]
OCHRE = [M["wood"][2], M["wood"][3], M["wood"][4], M["wood"][5], M["wood"][6], M["wood"][6], M["wood"][6]]
DIRT = [M["wood"][0], M["wood"][1], M["wood"][2], M["wood"][3], M["wood"][3], M["wood"][4], M["wood"][5]]
HIDE_PALE = [M["netherite"][0], M["netherite"][1], M["netherite"][2], M["netherite"][3], M["netherite"][4], M["netherite"][5], M["netherite"][6]]


def tag(name):
	def deco(fn):
		fn.tag = name
		return fn
	return deco


def _faces(rects, names=("north", "south", "east", "west")):
	for n in names:
		x0, y0, x1, y1 = rects[n]
		yield n, x0, y0, x1 - x0, y1 - y0


# ---------------------------------------------------------------- surface painters (fixed patterns, never noise)
def p_face(brow_row=1, eye_row=2, eye_slot="eyes", tusks=False, slot="hide"):
	"""Heavy brow bar, two small eyes, nostrils and a bared tooth row on the front face."""
	@tag(f"face{brow_row}{eye_row}{eye_slot}{tusks}{slot}")
	def fn(sheet, rects):
		x0, y0, x1, y1 = rects["north"]
		w, h = x1 - x0, y1 - y0
		er = min(h - 2, eye_row)
		for lx in range(w):
			sheet.put(x0 + lx, y0 + min(h - 1, brow_row), slot, 1)
			if er != brow_row:
				sheet.put(x0 + lx, y0 + er, slot, 2)
		if w >= 5:
			sheet.put(x0 + 1, y0 + er, eye_slot, 4)
			sheet.put(x1 - 2, y0 + er, eye_slot, 4)
			if w >= 8:
				sheet.put(x0 + 2, y0 + er, eye_slot, 2)
				sheet.put(x1 - 3, y0 + er, eye_slot, 2)
		if h >= 5 and w >= 4:
			sheet.put(x0 + (w - 1) // 2, y0 + er + 1, slot, 0)
			sheet.put(x0 + w // 2, y0 + er + 1, slot, 0)
		if tusks and h >= 6 and w >= 6:
			for lx in range(1, w - 1, 2):
				sheet.put(x0 + lx, y1 - 1, "bone", 5)
				sheet.put(x0 + lx + 1, y1 - 1, slot, 1)
	return fn


def p_folds(slot="hide", every=4):
	"""Dark horizontal skin folds across the sides, a lit lip under each."""
	@tag(f"folds{slot}{every}")
	def fn(sheet, rects):
		for n, x0, y0, w, h in _faces(rects):
			for ly in range(2, h - 1, every):
				for lx in range(w):
					sheet.put(x0 + lx, y0 + ly, slot, 2 if lx % 4 != 3 else 3)
					sheet.put(x0 + lx, y0 + ly + 1, slot, 4)
	return fn


def p_plates(slot="growth"):
	"""Slab plates divided by dark cracks, each plate lit on its upper rim."""
	@tag(f"plates{slot}")
	def fn(sheet, rects):
		for n, x0, y0, w, h in _faces(rects, ("north", "south", "east", "west", "up")):
			for ly in range(h):
				for lx in range(w):
					row = ly // 4
					off = 2 if row % 2 else 0
					col = (lx + off) // 5
					if (lx + off) % 5 == 4 or ly % 4 == 3:
						step = 1
					elif ly % 4 == 0:
						step = 5
					else:
						step = 4 if (row + col) % 2 == 0 else 3
					sheet.put(x0 + lx, y0 + ly, slot, step)
	return fn


def p_moss(slot="growth"):
	"""Moss mat: clumps of 2x2 in three shades, a ragged drip along the lower edge."""
	@tag(f"moss{slot}")
	def fn(sheet, rects):
		for n, x0, y0, w, h in _faces(rects, ("north", "south", "east", "west", "up")):
			for ly in range(h):
				for lx in range(w):
					k = ((lx // 2) * 3 + (ly // 2) * 5) % 6
					step = 2 if k in (0, 3) else (4 if k == 1 else 3)
					if n != "up" and ly == h - 1 and lx % 3 != 1:
						step = 1
					sheet.put(x0 + lx, y0 + ly, slot, step)
	return fn


def p_crystal(slot="growth"):
	"""Ice facets: a lit diagonal split with a dark seam and a white glint."""
	@tag(f"crystal{slot}")
	def fn(sheet, rects):
		for n, x0, y0, w, h in _faces(rects, ("north", "south", "east", "west", "up")):
			for ly in range(h):
				for lx in range(w):
					d = lx + ly
					mid = (w + h) // 2
					if d == mid:
						step = 2
					elif d < mid:
						step = 6 if n == "up" else 5
					else:
						step = 4 if n == "up" else 3
					if lx == 0 and ly == 0:
						step = 6
					sheet.put(x0 + lx, y0 + ly, slot, step)
	return fn


def p_fur(slot="hide", lit=4):
	"""Shaggy pelt: two-pixel strands in two near shades, a ragged zig-zag hem."""
	@tag(f"fur{slot}{lit}")
	def fn(sheet, rects):
		for n, x0, y0, w, h in _faces(rects, ("north", "south", "east", "west", "up")):
			for ly in range(h):
				for lx in range(w):
					step = lit if ((lx // 2) + (ly // 4)) % 3 else lit - 1
					if n != "up" and ly >= h - 2 and (lx // 2 + ly) % 2 == 0:
						step = max(1, lit - 2)
					elif n != "up" and ly == 0:
						step = lit + 1
					sheet.put(x0 + lx, y0 + ly, slot, max(0, min(6, step)))
	return fn


def p_wraps(slot="cloth"):
	"""Cloth or leather wraps: diagonal bands with a dark seam."""
	@tag(f"wraps{slot}")
	def fn(sheet, rects):
		for n, x0, y0, w, h in _faces(rects, ("north", "south", "east", "west", "up", "down")):
			for ly in range(h):
				for lx in range(w):
					d = (lx + ly) % 6
					sheet.put(x0 + lx, y0 + ly, slot, 1 if d == 5 else (4 if d < 3 else 3))
	return fn


def p_scrap(slot="steel", rust="rust"):
	"""Scavenged plate: lit top rim, rivets in the corners, stepped rust along the lower edge."""
	@tag(f"scrap{slot}{rust}")
	def fn(sheet, rects):
		for n, x0, y0, w, h in _faces(rects, ("north", "south", "east", "west", "up")):
			for ly in range(h):
				for lx in range(w):
					step = 5 if ly == 0 else (4 if ly < h // 2 else 3)
					if lx in (0, w - 1):
						step = 2
					if h >= 4 and w >= 4 and ly in (1, h - 2) and lx in (1, w - 2):
						step = 6
					sheet.put(x0 + lx, y0 + ly, slot, step)
					if ly >= h - 2 and h >= 4 and ((lx // 2 + ly) % 3 == 0):
						sheet.put(x0 + lx, y0 + ly, rust, 3 if ly == h - 2 else 2)
	return fn


def p_chain(slot="steel"):
	"""Chain links: alternating end-on and side-on links with dark holes."""
	@tag(f"chain{slot}")
	def fn(sheet, rects):
		for n, x0, y0, w, h in _faces(rects, ("north", "south", "east", "west", "up", "down")):
			for ly in range(h):
				for lx in range(w):
					seg = (ly + (2 if n in ("east", "west") else 0)) % 4
					hole = seg in (1, 2) and 0 < lx < w - 1
					sheet.put(x0 + lx, y0 + ly, slot, 0 if hole else (5 if seg == 0 else 3))
	return fn


def p_spike(slot="growth"):
	"""Horn, spike or thorn: dark base stepping to a light tip down each face."""
	@tag(f"spike{slot}")
	def fn(sheet, rects):
		for n, x0, y0, w, h in _faces(rects):
			for ly in range(h):
				step = min(6, 2 + (ly * 4) // max(1, h - 1))
				for lx in range(w):
					sheet.put(x0 + lx, y0 + ly, slot, step)
		for n in ("up", "down"):
			x0, y0, x1, y1 = rects[n]
			for y in range(y0, y1):
				for x in range(x0, x1):
					sheet.put(x, y, slot, 5 if n == "up" else 2)
	return fn


@tag("ribs")
def p_ribs(sheet, rects):
	"""Ribs under tight skin: a lit bone arc every second row on the chest, spine knobs behind."""
	x0, y0, x1, y1 = rects["north"]
	w, h = x1 - x0, y1 - y0
	for ly in range(1, h - 1, 2):
		for lx in range(1, w - 1):
			sheet.put(x0 + lx, y0 + ly, "hide", 5 if lx not in ((w - 1) // 2, w // 2) else 2)
			sheet.put(x0 + lx, y0 + ly + 1, "hide", 1)
	sx0, sy0, sx1, sy1 = rects["south"]
	for ly in range(1, sy1 - sy0 - 1, 2):
		sheet.put(sx0 + (sx1 - sx0) // 2, sy0 + ly, "bone", 5)


@tag("eyebar")
def p_eye_bar(sheet, rects):
	"""Bloodshot eye band (rabid): blood-dark with a hot pixel each side."""
	x0, y0, x1, y1 = rects["north"]
	w, h = x1 - x0, y1 - y0
	for ly in range(h):
		for lx in range(w):
			sheet.put(x0 + lx, y0 + ly, "blood", 2 if ly != h // 2 else 1)
	for ex in (1, w - 2):
		sheet.put(x0 + ex, y0 + h // 2, "eyes", 5)
		sheet.put(x0 + ex + (1 if ex == 1 else -1), y0 + h // 2, "blood", 5)


@tag("foam")
def p_foam(sheet, rects):
	"""Rabid froth: pale clumps with a shadow row."""
	for n, x0, y0, w, h in _faces(rects, ("north", "south", "east", "west", "up")):
		for ly in range(h):
			for lx in range(w):
				k = ((lx // 2) + (ly // 2)) % 3
				sheet.put(x0 + lx, y0 + ly, "foam", 5 if k == 0 else (4 if k == 1 else 3))
				if ly == h - 1:
					sheet.put(x0 + lx, y0 + ly, "foam", 2)


# ---------------------------------------------------------------- rig
class Rig(RigBuilder):
	"""RigBuilder that packs one UV rectangle per distinct box (size, slot, painter, shading), shared by mirrored limbs."""

	def box(self, bone, tag_, frm, to, slot, detail=None, mirror=False, rotation=Z, origin=None, shade=None, inflate=0.0):
		sx, sy, sz = (max(1, int(round(abs(to[i] - frm[i])))) for i in range(3))
		shade = dict(shade or {})
		dtag = getattr(detail, "tag", getattr(detail, "__name__", "")) if detail else ""
		k = f"{sx}x{sy}x{sz}|{slot}|{dtag}|{sorted(shade.items())}"
		rects = self.uv(k, sx, sy, sz, slot, detail_fn=detail, **shade)
		return self.cube(bone, tag_, frm, to, rects, mirror=mirror, rotation=rotation, origin=origin, inflate=inflate)

	def pair(self, bone, tag_, frm, to, slot, detail=None, rotation=Z, origin=None, **kw):
		"""A cube on right_<bone> (+x) and its mirror on left_<bone>, from the right one's coordinates."""
		rb = f"right_{bone}" if f"right_{bone}" in self.bones else bone
		lb = f"left_{bone}" if f"left_{bone}" in self.bones else bone
		self.box(rb, tag_ + "_r", frm, to, slot, detail, rotation=rotation, origin=origin, **kw)
		lrot = (rotation[0], -rotation[1], -rotation[2])
		lorg = None if origin is None else (-origin[0], origin[1], origin[2])
		self.box(lb, tag_ + "_l", (-to[0], frm[1], frm[2]), (-frm[0], to[1], to[2]), slot, detail, mirror=True,
			rotation=lrot, origin=lorg, **kw)

	def lr_bone(self, name, parent, pivot, rotation=Z):
		rp = f"right_{parent}" if f"right_{parent}" in self.bones else parent
		lp = f"left_{parent}" if f"left_{parent}" in self.bones else parent
		self.bone(f"right_{name}", rp, pivot, rotation)
		self.bone(f"left_{name}", lp, (-pivot[0], pivot[1], pivot[2]), (rotation[0], -rotation[1], -rotation[2]))


# ---------------------------------------------------------------- animation from poses
HIDE = 0.001


def LR(name, rot, pos=None):
	"""Entries for right_<name> and left_<name>: rotation mirrored (y and z negated), position x negated."""
	d = {f"right_{name}": rot, f"left_{name}": (rot[0], -rot[1], -rot[2])}
	if pos is not None:
		d[f"right_{name}@"] = pos
		d[f"left_{name}@"] = (-pos[0], pos[1], pos[2])
	return d


def LRo(name, right, left):
	return {f"right_{name}": right, f"left_{name}": left}


def S(*dicts):
	out = {}
	for d in dicts:
		out.update(d)
	return out


def anim(model, short, length, loop, keys, hide=(), interp="catmullrom", hold=False):
	"""keys: [(t, {bone: (rx, ry, rz), 'bone@': (px, py, pz), 'bone*': (sx, sy, sz)})] (offsets from the rest pose).
	A looping move closes on its first key; a one-off move starts and ends at rest for every bone it touches
	(hold=True keeps its last pose). hide: bones scaled to nothing for the whole move."""
	keys = sorted(((round(t, 4), dict(d)) for t, d in keys), key=lambda k: k[0])
	rest = lambda b: (1, 1, 1) if b.endswith("*") else Z  # noqa: E731
	if loop == "loop":
		if keys[-1][0] < length:
			keys.append((length, dict(keys[0][1])))
	else:
		touched = {b for _, d in keys for b in d}
		first = dict(keys[0][1]) if keys[0][0] == 0 else {}
		for b in touched:
			first.setdefault(b, rest(b))
		if keys[0][0] == 0:
			keys[0] = (0.0, first)
		else:
			keys.insert(0, (0.0, first))
		if not hold and keys[-1][0] < length:
			keys.append((length, {b: rest(b) for b in touched}))
	tracks = {}
	for t, d in keys:
		for b, v in d.items():
			ch = "position" if b.endswith("@") else ("scale" if b.endswith("*") else "rotation")
			if ch == "rotation":
				v = (-v[0], -v[1], v[2])  # keyframes are ModelPart angles: write the +x = forward, +z = out (right side) way round
			tracks.setdefault(b.rstrip("@*"), {}).setdefault(ch, []).append((t, tuple(v)))
	for h in hide:
		tracks.setdefault(h, {})["scale"] = [(0.0, (HIDE,) * 3), (length, (HIDE,) * 3)]
	return {"name": f"animation.{model}.{short}", "short": short, "length": length,
		"loop": "loop" if loop == "loop" else ("hold" if hold else "once"), "tracks": tracks, "interp": interp}


# ---------------------------------------------------------------- export
def run_geckolib(art_path, name, anims, drop=frozenset(), anim_prefix=None):
	rename = ",".join(f"{a['short']}=animation.{anim_prefix or name}.{a['short']}" for a in anims)
	cmd = [sys.executable, "-I", os.path.join(ROOT, "tools", "bbmodel_geckolib.py"), art_path, ASSETS, name, "--rename", rename]
	if drop:
		cmd += ["--drop", ",".join(sorted(drop))]
	subprocess.run(cmd, check=True, stdout=subprocess.DEVNULL)


def descendants(rig, roots):
	out = set(roots)
	changed = True
	while changed:
		changed = False
		for b, p in rig.bone_parents.items():
			if p in out and b not in out:
				out.add(b)
				changed = True
	return out


def colours(img):
	return len({img.getpixel((x, y))[:3] for y in range(img.height) for x in range(img.width) if img.getpixel((x, y))[3] > 0})


def write_bbmodel(rig, anims, palette, name=None):
	bb = to_bbmodel(rig, anims, palette)
	os.makedirs(ART_DIR, exist_ok=True)
	path = os.path.join(ART_DIR, f"{name or rig.name}.bbmodel")
	with open(path, "w", encoding="utf-8", newline="\n") as f:
		json.dump(bb, f, indent="\t")
	return path


def gait(length, thigh, bend, arm, bob, twist=0.0, forearm=14.0, base=None, legs=("thigh", "shin", "foot"), arms=("arm", "forearm"),
		turn=("waist", "chest"), foot=8.0, counter=("head",), lift=1.0):
	"""Four keys of a two-legged stride: right foot forward at 0, passing at a quarter (left leg lifting), left foot forward
	at a half, passing at three quarters (right leg lifting). Arms swing against the legs, the body dips at each footfall
	and rises as a leg passes, waist and chest twist against the hips and the head turns back against them."""
	th, sh, ft = legs
	am, fa = arms
	keys = []
	for i, frac in enumerate((0.0, 0.25, 0.5, 0.75)):
		d = dict(base or {})
		ph = (1, 0, -1, 0)[i]
		if ph:
			d.update(LRo(th, (thigh * ph, 0, 0), (-thigh * ph * 0.8, 0, 0)))
			d.update(LRo(sh, (-bend * (0.1 if ph > 0 else 0.35), 0, 0), (-bend * (0.35 if ph > 0 else 0.1), 0, 0)))
			d.update(LRo(ft, (-foot * ph, 0, 0), (foot * ph, 0, 0)))
			d.update(LRo(am, (-arm * ph, 0, 0), (arm * ph, 0, 0)))
			d.update(LRo(fa, (forearm * (0.5 if ph > 0 else 1.0), 0, 0), (forearm * (1.0 if ph > 0 else 0.5), 0, 0)))
			d["root@"] = (0, -bob, 0)
		else:
			ur, ul = (i == 3), (i == 1)
			d.update(LRo(th, (thigh * 0.45 * lift if ur else 0.0, 0, 0), (thigh * 0.45 * lift if ul else 0.0, 0, 0)))
			d.update(LRo(sh, (-bend if ur else -bend * 0.1, 0, 0), (-bend if ul else -bend * 0.1, 0, 0)))
			d.update(LRo(ft, (foot if ur else 0, 0, 0), (foot if ul else 0, 0, 0)))
			d.update(LRo(am, (0, 0, 0), (0, 0, 0)))
			d.update(LRo(fa, (forearm * 0.8, 0, 0), (forearm * 0.8, 0, 0)))
			d["root@"] = (0, bob * 0.6, 0)
		tw = twist * ph
		for j, b in enumerate(turn):
			rx, _, rz = d.get(b, (0, 0, 0))
			d[b] = (rx, -tw * (1.0 if j else 0.6), rz)
		for b in counter:
			rx, _, rz = d.get(b, (0, 0, 0))
			d[b] = (rx, tw * 0.8, rz)
		keys.append((length * frac, d))
	return keys

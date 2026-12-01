"""Blockbench rigs for the Hunter's Road 8 models: a RigBuilder that packs one UV rectangle per distinct box, a keyframe
animation writer, and exporters (the .bbmodel source, GeckoLib geo and animation through tools/bbmodel_geckolib.py, and
vanilla block-model JSON). Built on kingdoms/tools/corpse_eaters/common.py, the same base the Hunter's Road 3 to 5 models
use."""
from __future__ import annotations

import json
import os
import subprocess
import sys
import tempfile

from .common import ART_DIR, ROOT

sys.path.insert(0, os.path.join(ROOT, "kingdoms", "tools"))
from corpse_eaters.common import (  # noqa: E402,F401
	IndexedSheet, RigBuilder, Z, export_java_block_json, paint_shaded_box, to_bbmodel,
)

HIDE = 0.001


def tag(name):
	def deco(fn):
		fn.tag = name
		return fn
	return deco


class Rig(RigBuilder):
	"""RigBuilder that packs one UV rectangle per distinct box (size, slot, painter, shading)."""

	def box(self, bone, tag_, frm, to, slot, detail=None, mirror=False, rotation=Z, origin=None, shade=None, inflate=0.0):
		sx, sy, sz = (max(1, int(round(abs(to[i] - frm[i])))) for i in range(3))
		shade = dict(shade or {})
		dtag = getattr(detail, "tag", getattr(detail, "__name__", "")) if detail else ""
		k = f"{sx}x{sy}x{sz}|{slot}|{dtag}|{sorted(shade.items())}"
		rects = self.uv(k, sx, sy, sz, slot, detail_fn=detail, **shade)
		return self.cube(bone, tag_, frm, to, rects, mirror=mirror, rotation=rotation, origin=origin, inflate=inflate)


def S(*dicts):
	out = {}
	for d in dicts:
		out.update(d)
	return out


def anim(model, short, length, loop, keys, hide=(), interp="catmullrom", hold=False):
	"""keys: [(t, {bone: (rx, ry, rz), 'bone@': (px, py, pz), 'bone*': (sx, sy, sz)})] (offsets from the rest pose; the
	game's ModelPart way for rotations). A looping move closes on its first key; a one-off move starts and ends at rest
	for every bone it touches (hold=True keeps its last pose). hide: bones scaled to nothing for the whole move."""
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
				v = (-v[0], -v[1], v[2])
			tracks.setdefault(b.rstrip("@*"), {}).setdefault(ch, []).append((t, tuple(v)))
	for h in hide:
		tracks.setdefault(h, {})["scale"] = [(0.0, (HIDE,) * 3), (length, (HIDE,) * 3)]
	return {"name": f"animation.{model}.{short}", "short": short, "length": length,
		"loop": "loop" if loop == "loop" else ("hold" if hold else "once"), "tracks": tracks, "interp": interp}


def write_bbmodel(rig, anims, palette, name=None, namespace="jaymospowers"):
	bb = to_bbmodel(rig, anims, palette)
	bb["credit"] = "Original Reason-style art for Jaymo's Powers; no external assets used."
	for t in bb["textures"]:
		t["namespace"] = namespace
	os.makedirs(ART_DIR, exist_ok=True)
	path = os.path.join(ART_DIR, f"{name or rig.name}.bbmodel")
	with open(path, "w", encoding="utf-8", newline="\n") as f:
		json.dump(bb, f, indent="\t")
	return path


def geckolib(art_path, name, anims, drop=frozenset(), anim_prefix=None):
	"""Runs tools/bbmodel_geckolib.py into a scratch folder; returns (geo dict, animation dict or None). The caller writes
	them where the item or block wants them (geckolib/models/<kind>/ and geckolib/animations/<kind>/)."""
	rename = ",".join(f"{a['short']}=animation.{anim_prefix or name}.{a['short']}" for a in anims)
	with tempfile.TemporaryDirectory() as tmp:
		cmd = [sys.executable, "-I", os.path.join(ROOT, "tools", "bbmodel_geckolib.py"), art_path, tmp, name]
		if rename:
			cmd += ["--rename", rename]
		if drop:
			cmd += ["--drop", ",".join(sorted(drop))]
		subprocess.run(cmd, check=True, stdout=subprocess.DEVNULL)
		with open(os.path.join(tmp, "geckolib", "models", "entity", f"{name}.geo.json"), encoding="utf-8") as f:
			geo = json.load(f)
		ap = os.path.join(tmp, "geckolib", "animations", "entity", f"{name}.animation.json")
		animd = None
		if os.path.exists(ap):
			with open(ap, encoding="utf-8") as f:
				animd = json.load(f)
	return geo, animd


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


def dump_min(path, data):
	"""GeckoLib files are written compact on one line, as the other geo files in the repo are."""
	os.makedirs(os.path.dirname(path), exist_ok=True)
	with open(path, "w", encoding="utf-8", newline="\n") as f:
		json.dump(data, f, separators=(",", ":"))
		f.write("\n")
	return os.path.relpath(path, ROOT)

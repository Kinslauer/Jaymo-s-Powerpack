#!/usr/bin/env python3
"""
Hunter's Road 5 models (Kingdoms art only): the troll (rock, ice and forest kinds, calm or rabid), the burrow-imp and its
warrior, the frost giant, the frost anchor (item, back model, thrown model, icon) and the troll hold props.

Follows docs/Vanilla-Style.md (the Reason look): every colour is a step of a tools/vanilla_style/vstyle.py MAT ramp, no
noise, no gradients, no half-transparent pixels, lit from above, variants are palette swaps on one UV layout.

Run from the repository root:
  python3 -I kingdoms/tools/gen_hr5_models.py [--only troll,imp,giant,anchor,props] [--preview docs/previews/hunters-road-5-models]
"""
from __future__ import annotations

import os
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

from hr5_models import preview as pv  # noqa: E402
from hr5_models.common import ASSETS, ART_DIR, ROOT, colours, descendants, run_geckolib, write_bbmodel  # noqa: E402

ANIM_DIR = os.path.join(ASSETS, "geckolib", "animations", "entity")
GEO_DIR = os.path.join(ASSETS, "geckolib", "models", "entity")
TEX_DIR = os.path.join(ASSETS, "textures", "entity")
MANIFEST: list[dict] = []


def rm(path):
	if os.path.exists(path):
		os.remove(path)


def note(**kw):
	MANIFEST.append(kw)


def export_family(rig, anims, palettes, family, variants, tex_for):
	"""One bbmodel with every variant bone; one shared animation file (<family>.animation.json) and, per variant, a geo
	with only that variant's bones and its texture. variants: {geo name: set of bones to drop}; tex_for: geo name -> palette key."""
	art = write_bbmodel(rig, anims, palettes[next(iter(palettes))], family)
	run_geckolib(art, family, anims)
	rm(os.path.join(GEO_DIR, f"{family}.geo.json"))
	rm(os.path.join(TEX_DIR, f"{family}.png"))
	for geo, drop in variants.items():
		run_geckolib(art, geo, anims, descendants(rig, drop), anim_prefix=family)
		rm(os.path.join(ANIM_DIR, f"{geo}.animation.json"))
		rm(os.path.join(TEX_DIR, f"{geo}.png"))
	for pk, pal in palettes.items():
		img = rig.sheet.render(pal)
		path = os.path.join(TEX_DIR, f"{family}_{pk}.png")
		os.makedirs(os.path.dirname(path), exist_ok=True)
		img.save(path)
		print(f"texture {family}_{pk}: {img.width}x{img.height}, {colours(img)} colours")
	return art


def do_troll(preview_dir):
	from hr5_models import mob_troll as T
	rig, anims = T.build()
	variants = {}
	for kind in T.KINDS:
		others = {T.KIND_BONE[k] for k in T.KINDS if k != kind}
		variants[f"troll_{kind}"] = others | {"rabid"}
		variants[f"troll_{kind}_rabid"] = others
	art = export_family(rig, anims, T.PALETTES, "troll", variants, None)
	bones = {g: len(rig.bones) - len(descendants(rig, d)) for g, d in variants.items()}
	note(model="troll", geos=list(variants), anim_file="troll.animation.json", textures=[f"troll_{k}.png" for k in T.KINDS],
		bones=list(rig.bones), bone_counts=bones, anims=[(a["short"], a["length"], a["loop"]) for a in anims])
	if preview_dir:
		with tempfile.TemporaryDirectory() as tmp:
			groups = [
				("moves", [("idle 0.0", "idle", 0.0, 2), ("idle 1.6", "idle", 1.6, 1), ("walk 0.0", "walk", 0.0, 1), ("walk 0.3", "walk", 0.3, 1),
					("run 0.0", "run", 0.0, 1), ("run 0.16", "run", 0.16, 1), ("attack windup", "attack", 0.5, 1), ("attack smash", "attack", 0.72, 1)], {"held_rock"}),
				("moves_throw", [("throw pry", "throw", 0.55, 1), ("throw lift", "throw", 1.0, 1), ("throw wind", "throw", 1.4, 1), ("throw release", "throw", 1.64, 1)], set()),
				("moves_social", [("drink offer", "drink", 1.0, 2), ("drink sip", "drink", 2.2, 1), ("sit", "sit", 0.0, 1), ("wait", "wait", 0.8, 2),
					("guard", "guard", 0.0, 2), ("guard side", "guard", 0.6, 1), ("barter", "barter", 0.7, 2), ("roar", "roar", 0.55, 2)], {"held_rock"}),
			]
			for kind in T.KINDS:
				tex = os.path.join(TEX_DIR, f"troll_{kind}.png")
				others = {T.KIND_BONE[k] for k in T.KINDS if k != kind} | {"rabid"}
				for suffix, fr, extra in groups:
					pv.moves(art, tmp, f"troll_{kind}_{suffix}", tex, fr, os.path.join(preview_dir, f"troll_{kind}_{suffix}.png"),
						f"troll ({kind}) - key frames", drop=others | extra)
				pv.bake(art, tmp, f"troll_{kind}_rest", others | {"held_rock"})
				pv.rest_sheet(tmp, f"troll_{kind}_rest", tex, os.path.join(preview_dir, f"troll_{kind}_rest.png"))
			kinds_all = set(T.KIND_BONE.values())
			pv.moves(art, tmp, "troll_rabid", os.path.join(TEX_DIR, "troll_forest.png"),
				[("calm idle", "idle", 0.0, 2), ("rabid idle", "idle", 0.0, 2), ("rabid roar open", "roar", 0.55, 2), ("rabid roar side", "roar", 0.55, 1), ("rabid run", "run", 0.1, 1)],
				os.path.join(preview_dir, "troll_rabid_variants.png"), "troll (forest) - calm, then rabid toggle on", drop=(kinds_all - {T.KIND_BONE["forest"]}) | {"held_rock"})
	return art


def export_single(rig, anims, palette, name):
	art = write_bbmodel(rig, anims, palette, name)
	run_geckolib(art, name, anims)
	img = rig.sheet.render(palette)
	img.save(os.path.join(TEX_DIR, f"{name}.png"))
	print(f"exported {name}: {len(rig.bones)} bones, {len(rig.elements)} cubes, {img.width}x{img.height}, {colours(img)} colours")
	note(model=name, geos=[name], anim_file=f"{name}.animation.json", textures=[f"{name}.png"], bones=list(rig.bones),
		bone_counts={name: len(rig.bones)}, anims=[(a["short"], a["length"], a["loop"]) for a in anims])
	return art


def do_imps(preview_dir):
	from hr5_models import mob_imps as I
	out = {}
	for warrior in (False, True):
		rig, anims = I.build(warrior)
		name = rig.name
		art = export_single(rig, anims, I.PALETTES[name], name)
		out[name] = art
		if preview_dir:
			tex = os.path.join(TEX_DIR, f"{name}.png")
			with tempfile.TemporaryDirectory() as tmp:
				if warrior:
					fr = [("idle 0.0", "idle", 0.0, 2), ("idle 0.65", "idle", 0.65, 1), ("walk 0.0", "walk", 0.0, 1), ("walk 0.25", "walk", 0.25, 1),
						("run 0.0", "run", 0.0, 1), ("run 0.14", "run", 0.14, 1), ("attack windup", "attack", 0.3, 1), ("attack chop", "attack", 0.42, 1),
						("rally raise", "rally", 0.75, 2), ("rally roar", "rally", 1.1, 1), ("emerge burst", "emerge", 0.8, 2), ("emerge climb", "emerge", 0.55, 1)]
				else:
					fr = [("idle 0.0", "idle", 0.0, 2), ("idle 0.5", "idle", 0.5, 1), ("walk 0.0", "walk", 0.0, 1), ("walk 0.2", "walk", 0.2, 1),
						("run 0.0", "run", 0.0, 1), ("run 0.115", "run", 0.115, 1), ("attack windup", "attack", 0.16, 1), ("attack slash", "attack", 0.27, 1),
						("burrow dig", "burrow", 0.25, 2), ("burrow dive", "burrow", 0.55, 1), ("burrow sinking", "burrow", 0.9, 1), ("emerge burst", "emerge", 0.55, 1),
						("emerge land", "emerge", 0.8, 2), ("flee 0.0", "flee", 0.0, 1), ("flee 0.105", "flee", 0.105, 2), ("flee 0.21", "flee", 0.21, 1)]
				pv.moves(art, tmp, name, tex, fr, os.path.join(preview_dir, f"{name}_moves.png"), f"{name} - key frames")
				pv.bake(art, tmp, name + "_rest", {"dirt"})
				pv.rest_sheet(tmp, name + "_rest", tex, os.path.join(preview_dir, f"{name}_rest.png"))
	return out


def main(argv):
	only = set(argv[argv.index("--only") + 1].split(",")) if "--only" in argv else {"troll", "imp", "giant", "anchor", "props"}
	pdir = argv[argv.index("--preview") + 1] if "--preview" in argv else None
	if pdir:
		pdir = os.path.join(ROOT, pdir) if not os.path.isabs(pdir) else pdir
	if "troll" in only:
		do_troll(pdir)
	if "imp" in only:
		do_imps(pdir)


if __name__ == "__main__":
	main(sys.argv[1:])

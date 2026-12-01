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

import json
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
			others = (kinds_all - {T.KIND_BONE["forest"]}) | {"held_rock"}
			ftex = os.path.join(TEX_DIR, "troll_forest.png")
			pv.bake(art, tmp, "troll_calm", others | {"rabid"})
			pv.bake(art, tmp, "troll_rabid", others)
			cards = [("calm idle", pv.panel(tmp, "troll_calm", "idle", 0.0, 2, ftex)), ("rabid idle", pv.panel(tmp, "troll_rabid", "idle", 0.0, 2, ftex)),
				("rabid idle side", pv.panel(tmp, "troll_rabid", "idle", 0.8, 1, ftex)), ("rabid roar", pv.panel(tmp, "troll_rabid", "roar", 0.55, 2, ftex)),
				("rabid run", pv.panel(tmp, "troll_rabid", "run", 0.1, 1, ftex))]
			pv.strip(cards, os.path.join(preview_dir, "troll_rabid_variants.png"), "troll (forest) - calm, then the rabid toggle on")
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


def do_giant(preview_dir):
	from hr5_models import mob_giant as G
	rig, anims = G.build()
	art = export_single(rig, anims, G.PALETTE, G.NAME)
	if preview_dir:
		tex = os.path.join(TEX_DIR, f"{G.NAME}.png")
		with tempfile.TemporaryDirectory() as tmp:
			groups = [
				("moves", [("idle 0.0", "idle", 0.0, 2), ("idle 1.0", "idle", 1.0, 1), ("walk 0.0", "walk", 0.0, 1), ("walk 0.45", "walk", 0.45, 1),
					("run 0.0", "run", 0.0, 1), ("run 0.25", "run", 0.25, 1), ("charge 0.0", "charge", 0.0, 1), ("charge 0.2", "charge", 0.2, 2)]),
				("moves_anchor", [("swing windup", "anchor_swing", 0.7, 3), ("swing mid", "anchor_swing", 0.95, 3), ("swing end", "anchor_swing", 1.25, 3), ("swing follow", "anchor_swing", 1.5, 2),
					("slam raised", "anchor_slam", 0.9, 1), ("slam impact", "anchor_slam", 1.18, 1), ("throw windup", "anchor_throw", 0.55, 1), ("throw out", "anchor_throw", 0.8, 1),
					("throw hold", "anchor_throw", 1.2, 2), ("haul mid", "anchor_haul", 0.55, 1), ("haul home", "anchor_haul", 0.95, 1), ("haul catch", "anchor_haul", 1.2, 1)]),
				("moves_leap", [("leap crouch", "leap", 0.42, 1), ("leap spring", "leap", 0.6, 1), ("leap air", "leap", 1.0, 1), ("land impact", "land", 0.16, 1),
					("rage roar", "snow_rage", 0.5, 2), ("rage pound", "snow_rage", 0.85, 2), ("rage peak", "snow_rage", 2.2, 2), ("rage idle", "rage_idle", 0.4, 2)]),
			]
			for suffix, fr in groups:
				pv.moves(art, tmp, f"{G.NAME}_{suffix}", tex, fr, os.path.join(preview_dir, f"{G.NAME}_{suffix}.png"), f"frost_giant - key frames")
			pv.bake(art, tmp, G.NAME + "_rest")
			pv.rest_sheet(tmp, G.NAME + "_rest", tex, os.path.join(preview_dir, f"{G.NAME}_rest.png"))
	return art


def write_json(path, data):
	os.makedirs(os.path.dirname(path), exist_ok=True)
	with open(path, "w", encoding="utf-8", newline="\n") as f:
		json.dump(data, f, indent="\t")
		f.write("\n")


def do_anchor(preview_dir):
	from hr5_models import anchor_item as AI
	from hr5_models.common import export_java_block_json, to_bbmodel
	tex_dir = os.path.join(ASSETS, "textures", "item")
	os.makedirs(tex_dir, exist_ok=True)
	ic = AI.icon()
	ic.save(os.path.join(tex_dir, "frost_anchor.png"))
	print(f"icon frost_anchor: {ic.width}x{ic.height}, {colours(ic)} colours")

	rig = AI.build_item()
	art_item = write_bbmodel(rig, [], AI.PALETTE, "frost_anchor")
	img = rig.sheet.render(AI.PALETTE)
	img.save(os.path.join(tex_dir, "frost_anchor_model.png"))
	print(f"texture frost_anchor_model: {img.width}x{img.height}, {colours(img)} colours")
	base = export_java_block_json(rig, "item/frost_anchor_model")
	base.pop("parent", None)
	held = dict(base)
	held["display"] = {
		"thirdperson_righthand": {"rotation": [0, 90, 0], "translation": [0, 3, 1], "scale": [1.0, 1.0, 1.0]},
		"thirdperson_lefthand": {"rotation": [0, -90, 0], "translation": [0, 3, 1], "scale": [1.0, 1.0, 1.0]},
		"firstperson_righthand": {"rotation": [0, 90, 10], "translation": [1.5, 3, 1], "scale": [0.9, 0.9, 0.9]},
		"firstperson_lefthand": {"rotation": [0, -90, -10], "translation": [1.5, 3, 1], "scale": [0.9, 0.9, 0.9]},
		"ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.8, 0.8, 0.8]},
		"fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [1.0, 1.0, 1.0]},
		"on_shelf": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [1.0, 1.0, 1.0]},
	}
	back = dict(base)
	back["display"] = {
		"fixed": {"rotation": [0, 90, 50], "translation": [0, 0, 0], "scale": [1.0, 1.0, 1.0]},
		"thirdperson_righthand": {"rotation": [0, 90, 50], "translation": [0, 0, 0], "scale": [1.0, 1.0, 1.0]},
	}
	mdir = os.path.join(ASSETS, "models", "item")
	write_json(os.path.join(mdir, "frost_anchor_held.json"), held)
	write_json(os.path.join(mdir, "frost_anchor_back.json"), back)
	write_json(os.path.join(mdir, "frost_anchor.json"), {"parent": "minecraft:item/generated", "textures": {"layer0": "jaymoskingdoms:item/frost_anchor"}})
	write_json(os.path.join(ASSETS, "items", "frost_anchor.json"), {"model": {
		"type": "minecraft:select", "property": "minecraft:display_context",
		"cases": [{"when": ["gui"], "model": {"type": "minecraft:model", "model": "jaymoskingdoms:item/frost_anchor"}}],
		"fallback": {"type": "minecraft:model", "model": "jaymoskingdoms:item/frost_anchor_held"}}})

	trig, tanims = AI.build_thrown()
	art_thrown = write_bbmodel(trig, tanims, AI.PALETTE, "frost_anchor_thrown")
	run_geckolib(art_thrown, "frost_anchor_thrown", tanims)
	timg = trig.sheet.render(AI.PALETTE)
	timg.save(os.path.join(TEX_DIR, "frost_anchor_thrown.png"))
	print(f"exported frost_anchor_thrown: {len(trig.bones)} bones, {len(trig.elements)} cubes, {timg.width}x{timg.height}, {colours(timg)} colours")
	note(model="frost_anchor", geos=["models/item/frost_anchor_held.json", "models/item/frost_anchor_back.json", "models/item/frost_anchor.json (icon)"],
		anim_file="", textures=["item/frost_anchor.png", "item/frost_anchor_model.png"], bones=list(rig.bones), bone_counts={"frost_anchor": len(rig.bones)}, anims=[])
	note(model="frost_anchor_thrown", geos=["frost_anchor_thrown"], anim_file="frost_anchor_thrown.animation.json", textures=["frost_anchor_thrown.png"],
		bones=list(trig.bones), bone_counts={"frost_anchor_thrown": len(trig.bones)}, anims=[(a["short"], a["length"], a["loop"]) for a in tanims])
	if preview_dir:
		with tempfile.TemporaryDirectory() as tmp:
			pv.moves(art_thrown, tmp, "frost_anchor_thrown", os.path.join(TEX_DIR, "frost_anchor_thrown.png"),
				[("fly 0.0", "fly", 0.0, 1), ("fly 0.125", "fly", 0.125, 1), ("fly 0.25", "fly", 0.25, 2), ("stuck 0.1", "stuck", 0.1, 1), ("stuck 0.4", "stuck", 0.4, 2), ("haul 0.17", "haul", 0.17, 1)],
				os.path.join(preview_dir, "frost_anchor_thrown_moves.png"), "frost_anchor_thrown - key frames")
		cards = []
		from PIL import Image
		sys.path.insert(0, os.path.join(ROOT, "kingdoms", "tools"))
		import bbmodel_render
		for yaw in (35, 90, 145, 0):
			cards.append((f"held model yaw {yaw}", bbmodel_render.render(art_item, yaw=float(yaw), scale=14.0)))
		cards.append(("inventory icon x16", ic.resize((256, 256), Image.NEAREST)))
		pv.strip(cards, os.path.join(preview_dir, "frost_anchor_item.png"), "frost_anchor - item model and icon")
	return art_item


def do_props(preview_dir):
	from hr5_models import props as PR
	from hr5_models.common import export_java_block_json
	out = {}
	for rig in (PR.build_toll_sign(), PR.build_bone_pile()):
		name = rig.name
		pal = PR.PALETTES[name]
		art = write_bbmodel(rig, [], pal, name)
		img = rig.sheet.render(pal)
		path = os.path.join(ASSETS, "textures", "block", f"{name}.png")
		os.makedirs(os.path.dirname(path), exist_ok=True)
		img.save(path)
		write_json(os.path.join(ASSETS, "models", "block", f"{name}.json"), export_java_block_json(rig, f"block/{name}"))
		print(f"exported {name}: {len(rig.elements)} cubes, {img.width}x{img.height}, {colours(img)} colours")
		note(model=name, geos=[f"models/block/{name}.json"], anim_file="", textures=[f"block/{name}.png"], bones=list(rig.bones), bone_counts={name: len(rig.bones)}, anims=[])
		out[name] = art
	if preview_dir:
		sys.path.insert(0, os.path.join(ROOT, "kingdoms", "tools"))
		import bbmodel_render
		cards = []
		for name, art in out.items():
			for yaw in (35, 125):
				cards.append((f"{name} yaw {yaw}", bbmodel_render.render(art, yaw=float(yaw), scale=14.0)))
		pv.strip(cards, os.path.join(preview_dir, "troll_props.png"), "troll hold props: toll sign and bone pile")
	return out


def do_lineup(preview_dir):
	"""One lineup of every mob at the same scale, standing on one ground line, with block rulers."""
	art = lambda n: os.path.join(ART_DIR, f"{n}.bbmodel")  # noqa: E731
	tex = lambda n: os.path.join(TEX_DIR, f"{n}.png")  # noqa: E731
	kinds = ("kind_rock", "kind_ice", "kind_forest")
	def troll_hide(k):
		return tuple(x for x in kinds if x != f"kind_{k}") + ("rabid", "held_rock")
	items = [
		("imp", art("burrow_imp"), ("dirt",), tex("burrow_imp")),
		("imp warrior", art("burrow_imp_warrior"), ("dirt",), tex("burrow_imp_warrior")),
		("troll rock", art("troll"), troll_hide("rock"), tex("troll_rock")),
		("troll ice", art("troll"), troll_hide("ice"), tex("troll_ice")),
		("troll forest", art("troll"), troll_hide("forest"), tex("troll_forest")),
		("frost giant", art("frost_giant"), (), tex("frost_giant")),
	]
	pv.scale_lineup(items, os.path.join(preview_dir, "hunters_road_5_scale_lineup.png"),
		"Hunter's Road 5 - imps, trolls and the frost giant at one scale (1 block = 16 units)", scale=5.0)


def print_manifest():
	for m in MANIFEST:
		print("MANIFEST", m["model"], len(m["bones"]), "bones", m["bone_counts"])


def main(argv):
	only = set(argv[argv.index("--only") + 1].split(",")) if "--only" in argv else {"troll", "imp", "giant", "anchor", "props"}
	pdir = argv[argv.index("--preview") + 1] if "--preview" in argv else None
	if pdir:
		pdir = os.path.join(ROOT, pdir) if not os.path.isabs(pdir) else pdir
	if "troll" in only:
		do_troll(pdir)
	if "imp" in only:
		do_imps(pdir)
	if "giant" in only:
		do_giant(pdir)
	if "anchor" in only:
		do_anchor(pdir)
	if "props" in only:
		do_props(pdir)
	if pdir and {"troll", "imp", "giant"} <= only:
		do_lineup(pdir)
	print_manifest()


if __name__ == "__main__":
	main(sys.argv[1:])

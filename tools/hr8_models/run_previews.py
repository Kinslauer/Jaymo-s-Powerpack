"""Preview sheets for the Hunter's Road 8 models, written to docs/previews/hunters-road-8-models/."""
from __future__ import annotations

import os
import sys

from PIL import Image

from . import common as C
from .common import KINGDOMS, POWERS, PREVIEW_DIR, ROOT, ART_DIR, sheet_grid

sys.path.insert(0, os.path.join(ROOT, "kingdoms", "tools"))
import bbmodel_render  # noqa: E402

OUT = []


def out(name):
	return os.path.join(PREVIEW_DIR, name)


def keep(path):
	OUT.append(path)
	print("rendered", path)


def tex(rel):
	return Image.open(os.path.join(POWERS, rel)).convert("RGBA")


def dyed(tiller, rest, colour):
	"""The tiller layer (greys) multiplied by a dye colour, the rest of the crossbow over it, as the item model draws it."""
	t = tiller.copy()
	px = t.load()
	for y in range(t.height):
		for x in range(t.width):
			r, g, b, a = px[x, y]
			if a:
				px[x, y] = (r * colour[0] // 255, g * colour[1] // 255, b * colour[2] // 255, 255)
	t.alpha_composite(rest)
	return t


def bolts_and_crossbow():
	from . import m_bolts as B
	tiles = []
	for k in B.KINDS:
		for oiled in (False, True):
			n = k + ("_oiled" if oiled else "")
			tiles.append((n.replace("_bolt", "") or "plain", tex(f"textures/item/hunters_gear/{n}.png")))
	keep(sheet_grid(tiles, out("bolts_icons.png"), 5, (16 * 8, 16 * 8), "E2 bolts: plain, blunt, piercing, exploding, broadhead (each plain and oiled)", scale=8))
	ent = []
	for k in B.KINDS:
		for oiled in (False, True):
			n = k + ("_oiled" if oiled else "")
			ent.append((n, tex(f"textures/entity/projectiles/{n}.png")))
	keep(sheet_grid(ent, out("bolts_in_flight.png"), 5, (32 * 5, 32 * 5), "E2 bolts: in-flight textures (vanilla's arrow layout, 32x32)", scale=5))
	dyes = [("undyed", (160, 101, 64)), ("red", (176, 46, 38)), ("blue", (60, 68, 170)), ("green", (94, 124, 22)), ("white", (249, 255, 254)), ("black", (29, 29, 33))]
	tiles = []
	for state in ("hunters_crossbow", "hunters_crossbow_spanned", "hunters_crossbow_loaded_plain", "hunters_crossbow_loaded_exploding_oiled"):
		for name, col in dyes[:3] if state != "hunters_crossbow" else dyes:
			t = tex(f"textures/item/hunters_gear/{state}_tiller.png")
			r = tex(f"textures/item/hunters_gear/{state}.png")
			tiles.append((f"{state[16:] or 'rest'} / {name}", dyed(t, r, col)))
	for st in ("winding_0", "winding_1", "winding_2"):
		tiles.append((st, dyed(tex(f"textures/item/hunters_gear/hunters_crossbow_{st}_tiller.png"), tex(f"textures/item/hunters_gear/hunters_crossbow_{st}.png"), dyes[1][1])))
	keep(sheet_grid(tiles, out("hunters_crossbow_states.png"), 6, (16 * 8, 16 * 8), "E3 hunter's crossbow: rest, winding, spanned and loaded states, the tiller layer dyed (red, blue, green shown)", scale=8))


def armour():
	from . import m_armour as A
	worn = {}
	icons = {}
	for key, (title, icon_fn, sheet_fn) in A.SETS.items():
		a, b = sheet_fn()
		worn[key] = (a.render(A.RAMPS), b.render(A.RAMPS))
		for p in A.PIECES:
			icons[(key, p)] = icon_fn(p)
	tiles = []
	for key in A.SETS:
		for p in A.PIECES:
			tiles.append((f"{key[:10]} {p[:5]}", icons[(key, p)]))
	keep(sheet_grid(tiles, out("armour_icons.png"), 4, (16 * 8, 16 * 8), "E4 armour icons: light hunter's leathers, the alchemist's coat, heavy hunter's mail", scale=8))
	dl = []
	for key in A.SETS:
		ia, ib = worn[key]
		for back in (False, True):
			full = Image.new("RGBA", (16, 32))
			full.alpha_composite(C.doll(ib, back))
			full.alpha_composite(C.doll(ia, back))
			dl.append((f"{key} {'back' if back else 'front'}", full))
	keep(sheet_grid(dl, out("armour_worn.png"), 6, (16 * 9, 32 * 9), "E4 armour worn (humanoid + leggings layers composed on a flat figure)", scale=9))
	sheets = []
	for key in A.SETS:
		sheets.append((key + " humanoid", worn[key][0]))
		sheets.append((key + " leggings", worn[key][1]))
	keep(sheet_grid(sheets, out("armour_worn_sheets.png"), 2, (64 * 6, 32 * 6), "E4 armour worn sheets (64x32 each layer)", scale=6))


def plague():
	from . import m_plague as P
	tiles = []
	for suffix, look in (("", "base"), ("_netherite", "netherite")):
		name = "plague_doctor_armor" + suffix
		art = os.path.join(ART_DIR, name + ".bbmodel")
		tex_path = os.path.join(KINGDOMS, "textures", "armor", name + ".png")
		hide = () if suffix else ("plates_head", "plates_body", "plates_arm_r", "plates_arm_l", "plates_leg_r", "plates_leg_l")
		for yaw in (32, 150, 212):
			tiles.append((f"{name[19:] or 'base'} yaw {yaw}", bbmodel_render.render(art, hide=hide, yaw=yaw, scale=8.0, tex=tex_path)))
	w = max(t.width for _, t in tiles)
	h = max(t.height for _, t in tiles)
	keep(sheet_grid(tiles, out("plague_outfit.png"), 3, (w, h), "T-E1 plague doctor's outfit and the late netherite-grade look (the armour bones on their own, no player under them)"))
	icons = []
	for suffix in ("", "_netherite"):
		for piece in P.PIECES:
			icons.append((piece + suffix, P.icon(piece, bool(suffix))))
	mask = Image.open(os.path.join(KINGDOMS, "textures", "item", "plague_doctor_mask.png")).convert("RGBA")
	icons.append(("the existing mask", mask))
	keep(sheet_grid(icons, out("plague_outfit_icons.png"), 5, (16 * 8, 16 * 8), "T-E1 icons beside the existing plague doctor's mask", scale=8))


def barding():
	from . import pv_barding
	keep(pv_barding.preview(out("barding.png")))


def arms():
	from . import m_arms as M
	imgs = M.build()
	big = [(k, v) for k, v in imgs.items() if v.width == 32]
	keep(sheet_grid(big, out("blades.png"), 5, (32 * 8, 32 * 8), "E6 the four named blades (working ids) and the keen toxin blade, each its own silhouette", scale=8))
	small = [(k, v) for k, v in imgs.items() if v.width == 16]
	keep(sheet_grid(small, out("club_saw_flail_arms.png"), 5, (16 * 8, 16 * 8), "T-E6 venom club, bone saw, flail (icon and held); T-D3 scalpel, bandolier, plans; T-E2 silver steel", scale=8))


def hidden_at(an, t):
	"""The bones an animation has scaled to nothing at time t (the preview renderer ignores scale)."""
	hid = set()
	for bone, ch in an["tracks"].items():
		ks = ch.get("scale")
		if not ks:
			continue
		ks = sorted(ks)
		v = ks[0][1][0]
		for (t0, a), (t1, b) in zip(ks, ks[1:]):
			if t0 <= t <= t1:
				f = 0 if t1 == t0 else (t - t0) / (t1 - t0)
				v = a[0] + (b[0] - a[0]) * f
				break
		else:
			v = ks[-1][1][0] if t > ks[-1][0] else ks[0][1][0]
		if v < 0.05:
			hid.add(bone)
	return hid


def forge():
	art = os.path.join(ART_DIR, "alchemical_forge.bbmodel")
	tiles = []
	for look, name in (("alchemical_forge", "unlit"), ("alchemical_forge_lit", "lit (working)")):
		tp = os.path.join(POWERS, "textures", "block", look + ".png")
		for yaw in (32, 212):
			lo = bbmodel_render.render(art, hide=("upper",), yaw=yaw, scale=9.0, tex=tp)
			up = bbmodel_render.render(art, hide=("lower",), yaw=yaw, scale=9.0, tex=tp)
			w = max(lo.width, up.width)
			im = Image.new("RGBA", (w, lo.height + up.height - 20), (0, 0, 0, 0))
			im.alpha_composite(lo, ((w - lo.width) // 2, up.height - 20))
			im.alpha_composite(up, ((w - up.width) // 2, 0))
			tiles.append((f"{name} yaw {yaw}", im))
	tiles.append(("plans (item)", tex("textures/item/hunters_gear/alchemical_forge_plans.png").resize((128, 128), Image.NEAREST)))
	w = max(t.width for _, t in tiles)
	h = max(t.height for _, t in tiles)
	keep(sheet_grid(tiles, out("alchemical_forge.png"), 5, (w, h), "T-D3 the alchemical forge: both halves stacked, unlit and lit, and its found plans"))


def cyclebow():
	from . import m_cyclebow as M
	rig = M.build_rig()
	an = M.anims()
	by = {a["short"]: a for a in an}
	art = os.path.join(ART_DIR, "gun_cyclebow.bbmodel")

	def shot(name, t, yaw):
		hid = hidden_at(by[name], t)
		return bbmodel_render.render(art, hide=tuple(hid), anim=name, t=t, yaw=yaw, scale=15.0)
	tiles = [(f"idle yaw {y}", shot("idle", 0.0, y)) for y in (0, 40, 90, 140, 180)] + [(f"spent yaw {y}", shot("spent", 0.0, y)) for y in (0, 40)]
	tiles.append(("icon", M.icon().resize((128, 128), Image.NEAREST)))
	w = max(t.width for _, t in tiles)
	h = max(t.height for _, t in tiles)
	keep(sheet_grid(tiles, out("cyclebow_rest.png"), 4, (w, h), "T-E4 the cyclebow, loaded (three bolts, string drawn) and spent, from every side"))

	def strip(title, fname, picks, yaw=0, cols=4):
		cards = [(f"{n} {t:.2f}s", shot(n, t, yaw)) for n, t in picks]
		w = max(c[1].width for c in cards)
		h = max(c[1].height for c in cards)
		keep(sheet_grid(cards, out(fname), cols, (w, h), title))
	strip("T-E4 fire: trigger, string snaps and the bolt leaves, limbs spring, lever throws and the drum turns, string draws again (three bolts to two)",
		"cyclebow_fire.png", [("fire", t) for t in (0.0, 0.05, 0.09, 0.13, 0.30, 0.50, 0.62, 0.74, 0.86, 0.95)] + [("fire_1", 0.09), ("fire_1", 0.2)], cols=4)
	strip("T-E4 loading each bolt: the bolt slides into the top chamber, the drum turns; the third load draws the string",
		"cyclebow_load.png", [("load_1", t) for t in (0.0, 0.2, 0.3, 0.6, 0.78)] + [("load_2", t) for t in (0.2, 0.6, 0.78)] + [("load_3", t) for t in (0.2, 0.6, 0.9, 1.05)], cols=4)
	strip("T-E4 cartridge load (all three at once) and cycle (the drum turns a third)",
		"cyclebow_cartridge_cycle.png", [("cartridge_load", t) for t in (0.0, 0.2, 0.3, 0.4, 0.5, 0.65, 0.85, 1.2)] + [("cycle", t) for t in (0.0, 0.1, 0.25, 0.4)], cols=4)
	strip("T-E4 draw (swung into the hand), aim and the reload loop", "cyclebow_draw_aim_reload.png",
		[("draw", t) for t in (0.0, 0.15, 0.25, 0.36, 0.45)] + [("aim", 0.5)] + [("reload", t) for t in (0.0, 0.55, 0.95, 1.2, 1.6, 1.8)], cols=4)


def run():
	os.makedirs(PREVIEW_DIR, exist_ok=True)
	for fn in (bolts_and_crossbow, armour, plague, barding, arms, forge, cyclebow):
		fn()

"""Generates the Pillared folk's bronze arms (Mythos & Mortals port, track p1: A3, A4, A5) for Jaymo's Powers:
  - bronze_round_shield  3D dished bronze round shield (loot only, repaired with bronze, painted with bearer's realm sigil)
  - bronze_leaf_spear    3D long bronze-headed spear (thrown and picked back up, pattern-forged from bronze)
  - bronze_legion_sword  3D leaf-bladed bronze short sword (pattern-forged from bronze)

Sources from Mythos & Mortals (Darkblade2017, MIT; licenses/mythos-and-mortals/) live in tools/bbmodels/mythos-and-mortals/.
Run from the repo root:

    python -I tools/gen_bronze_arms.py
"""
import copy
import json
import math
import os
import sys

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(ROOT, "tools"))
import gen_gear_picks as gear  # noqa: E402
import gen_war_arms as war  # noqa: E402

SRC = os.path.join(ROOT, "tools", "bbmodels", "mythos-and-mortals")
ASSETS = war.ASSETS
DATA = war.DATA
MCDATA = war.MCDATA
rgb = gear.rgb

BRONZE_PAL = {"#": rgb("6a4418"), "x": rgb("b07a34"), "o": rgb("e8b868")}


def write(path, obj):
	war.write(path, obj)


def clean_bronze_shield_texture():
	"""Builds the plain dished bronze round shield texture (64x64) from Mythos' athenian_shield.png, replacing the
	painted owl pixels on the front face (x in 17..32, y in 16..31) with hammered bronze matching the rest of the dish."""
	img = Image.open(os.path.join(SRC, "athenian_shield.png")).convert("RGBA")
	px = img.load()
	# Sample the hammered bronze dish pixels on the front face (excluding the blue/white/grey owl)
	cx, cy = 24.5, 23.5
	bronze_by_r = {}
	for y in range(16, 32):
		for x in range(17, 33):
			r, g, b, a = px[x, y]
			if a == 0:
				continue
			# Bronze is warm (r > b + 20 and r >= g); the owl is white/grey/blue
			if r > b + 20 and r >= g:
				ring = round(math.hypot(x - cx, y - cy))
				bronze_by_r.setdefault(ring, []).append((r, g, b, a))

	def pick_bronze(x, y):
		ring = round(math.hypot(x - cx, y - cy))
		for d in (0, 1, -1, 2, -2, 3, -3, 4):
			cands = bronze_by_r.get(ring + d)
			if cands:
				return cands[(x * 7 + y * 13) % len(cands)]
		return (138, 92, 38, 255)

	for y in range(16, 32):
		for x in range(17, 33):
			r, g, b, a = px[x, y]
			if a > 0 and not (r > b + 20 and r >= g):
				px[x, y] = pick_bronze(x, y)

	out = os.path.join(ASSETS, "textures", "entity", "bronze_round_shield.png")
	os.makedirs(os.path.dirname(out), exist_ok=True)
	img.save(out)


def build_bronze_shield():
	clean_bronze_shield_texture()
	src = json.load(open(os.path.join(SRC, "athenian_shield.json"), encoding="utf-8"))
	display = copy.deepcopy(src["display"])
	base = {
		"gui_light": "front",
		"textures": {"particle": "jaymospowers:entity/bronze_round_shield"},
		"display": display,
	}
	write(os.path.join(ASSETS, "models", "item", "armory", "bronze_round_shield.json"), base)

	blocking_display = copy.deepcopy(display)
	blocking_display["firstperson_righthand"] = {"rotation": [-5, -165, 5], "translation": [-1.5, -5.5, 4.0], "scale": [2.1, 2.1, 2.1]}
	blocking_display["firstperson_lefthand"] = {"rotation": [-5, 165, -5], "translation": [-1.5, -5.5, 4.0], "scale": [2.1, 2.1, 2.05]}
	blocking_display["thirdperson_righthand"] = {"rotation": [45, -135, 0], "translation": [-1.0, -1.0, 2.5], "scale": [0.95, 0.95, 0.95]}
	blocking_display["thirdperson_lefthand"] = {"rotation": [45, -225, 0], "translation": [-1.0, -1.0, 2.5], "scale": [0.95, 0.95, 0.95]}
	blocking = {
		"gui_light": "front",
		"textures": {"particle": "jaymospowers:entity/bronze_round_shield"},
		"display": blocking_display,
	}
	write(os.path.join(ASSETS, "models", "item", "armory", "bronze_round_shield_blocking.json"), blocking)

	write(os.path.join(ASSETS, "items", "bronze_round_shield.json"), {
		"model": {
			"type": "minecraft:condition",
			"property": "minecraft:using_item",
			"on_false": {
				"type": "minecraft:special",
				"base": "jaymospowers:item/armory/bronze_round_shield",
				"model": {"type": "jaymospowers:bronze_round_shield"},
			},
			"on_true": {
				"type": "minecraft:special",
				"base": "jaymospowers:item/armory/bronze_round_shield_blocking",
				"model": {"type": "jaymospowers:bronze_round_shield"},
			},
		}
	})


def build_bronze_spear():
	# 3D model + texture from Mythos' dori_spear, 2D GUI icon from spear_sprite
	Image.open(os.path.join(SRC, "dori_spear.png")).convert("RGBA").save(
		os.path.join(ASSETS, "textures", "item", "armory", "bronze_leaf_spear.png"))
	Image.open(os.path.join(SRC, "spear_sprite.png")).convert("RGBA").save(
		os.path.join(ASSETS, "textures", "item", "armory", "bronze_leaf_spear_gui.png"))

	model = json.load(open(os.path.join(SRC, "dori_spear.json"), encoding="utf-8"))
	model["textures"] = {
		"0": "jaymospowers:item/armory/bronze_leaf_spear",
		"particle": "jaymospowers:item/armory/bronze_leaf_spear",
	}
	write(os.path.join(ASSETS, "models", "item", "armory", "bronze_leaf_spear.json"), model)
	write(os.path.join(ASSETS, "models", "item", "armory", "bronze_leaf_spear_gui.json"), {
		"parent": "minecraft:item/generated",
		"textures": {"layer0": "jaymospowers:item/armory/bronze_leaf_spear_gui"},
	})
	write(os.path.join(ASSETS, "items", "bronze_leaf_spear.json"), {
		"model": {
			"type": "minecraft:select",
			"property": "minecraft:display_context",
			"cases": [{
				"when": ["gui", "fixed"],
				"model": {"type": "minecraft:model", "model": "jaymospowers:item/armory/bronze_leaf_spear_gui"},
			}],
			"fallback": {"type": "minecraft:model", "model": "jaymospowers:item/armory/bronze_leaf_spear"},
		}
	})


def build_bronze_sword():
	Image.open(os.path.join(SRC, "xifos_sword.png")).convert("RGBA").save(
		os.path.join(ASSETS, "textures", "item", "armory", "bronze_legion_sword.png"))

	model = json.load(open(os.path.join(SRC, "xifos_sword.json"), encoding="utf-8"))
	model["textures"] = {
		"0": "jaymospowers:item/armory/bronze_legion_sword",
		"particle": "jaymospowers:item/armory/bronze_legion_sword",
	}
	disp = model.setdefault("display", {})
	if "thirdperson_lefthand" not in disp and "thirdperson_righthand" in disp:
		disp["thirdperson_lefthand"] = copy.deepcopy(disp["thirdperson_righthand"])
	if "firstperson_lefthand" not in disp and "firstperson_righthand" in disp:
		disp["firstperson_lefthand"] = copy.deepcopy(disp["firstperson_righthand"])
	write(os.path.join(ASSETS, "models", "item", "armory", "bronze_legion_sword.json"), model)
	write(os.path.join(ASSETS, "items", "bronze_legion_sword.json"), {
		"model": {"type": "minecraft:model", "model": "jaymospowers:item/armory/bronze_legion_sword"}
	})


def bronze_part_model(part, metal, rows):
	pal = BRONZE_PAL if metal == "bronze" else gear.STONE
	img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
	for y, row in enumerate(rows):
		assert len(row) == 16, (part, y)
		for x, c in enumerate(row):
			if c in pal:
				img.putpixel((x, y), pal[c])
	rel = gear.PART_DIR + part + "_" + metal
	gear.save(img, rel)
	gear.model(rel, rel)
	return {"type": "minecraft:model", "model": "jaymospowers:" + rel}


def build_parts():
	parts = {
		"bronze_leaf_spear_head": ("Bronze Spear Head", war.rows_of([
			lambda a, b: 0.5 <= a <= 3.5 and abs(b) <= 0.8,
			lambda a, b: 3.5 <= a <= 12.5 and abs(b) <= 2.1 * math.sin(math.pi * min(1.0, (a - 3.5) / 9.0 * 1.15)) ** 0.7 * (1.0 - 0.55 * (a - 3.5) / 9.0) + 0.2],
			2, 13)),
		"bronze_legion_sword_blade": ("Bronze Short Blade", war.rows_of([
			lambda a, b: 0.5 <= a <= 2.0 and abs(b) <= 0.5,
			lambda a, b: 2.0 <= a <= 12.0 and abs(b) <= (1.1 + 0.45 * math.sin(math.pi * (a - 2.0) / 10.0)) * min(1.0, (12.0 - a) * 0.45 + 0.1)],
			1, 14)),
	}
	lang_parts = {}
	for part, (name, rows) in parts.items():
		stone = bronze_part_model(part, "stone", rows)
		bronze = bronze_part_model(part, "bronze", rows)
		node = {
			"type": "minecraft:select",
			"property": "minecraft:custom_model_data",
			"index": 0,
			"cases": [{"when": "stone", "model": stone}, {"when": "bronze", "model": bronze}],
			"fallback": bronze,
		}
		write(os.path.join(ASSETS, "items", part + ".json"), {"model": gear.hot(node)})
		lang_parts["item.jaymospowers." + part] = name
	return lang_parts


def build_data_and_lang(lang_parts):
	stab = lambda mult, sound: {
		"hitbox": "FORWARD_BOX", "damage_multiplier": mult, "angle": 0, "upswing": 0.4,
		"animation": "bettercombat:one_handed_stab", "swing_sound": {"id": sound},
	}
	cut = lambda side, mult: {
		"hitbox": "HORIZONTAL_PLANE", "damage_multiplier": mult, "angle": 90, "upswing": 0.45,
		"animation": "bettercombat:one_handed_slash_horizontal_" + side, "swing_sound": {"id": "bettercombat:sword_slash"},
	}
	write(os.path.join(DATA, "weapon_attributes", "bronze_legion_sword.json"), {
		"attributes": {
			"range_bonus": -0.25, "category": "sword",
			"attacks": [stab(1.0, "bettercombat:rapier_stab"), stab(1.0, "bettercombat:rapier_stab"), cut("right", 0.9)],
		}
	})
	write(os.path.join(DATA, "weapon_attributes", "bronze_leaf_spear.json"), {
		"attributes": {
			"range_bonus": 1.0, "category": "spear",
			"attacks": [stab(1.0, "bettercombat:spear_stab"), stab(1.05, "bettercombat:spear_stab"), stab(1.15, "bettercombat:spear_stab")],
		}
	})

	war.merge_tag(os.path.join(MCDATA, "tags", "item", "swords.json"),
		["jaymospowers:bronze_legion_sword", "jaymospowers:bronze_leaf_spear"])
	war.merge_tag(os.path.join(MCDATA, "tags", "item", "enchantable", "durability.json"),
		["jaymospowers:bronze_round_shield"])
	war.merge_tag(os.path.join(DATA, "tags", "item", "enchantable", "shield.json"),
		["jaymospowers:bronze_round_shield"])

	lang = {
		"weapon_metal.jaymospowers.bronze": "Bronze",
		"item.jaymospowers.bronze_round_shield": "Pillared Bronze Round Shield",
		"item.jaymospowers.bronze_leaf_spear": "Pillared Bronze Spear",
		"item.jaymospowers.bronze_legion_sword": "Pillared Bronze Short Sword",
	}
	lang.update(lang_parts)
	write(os.path.join(ASSETS, "lang", "parts", "bronze_arms.json"), lang)


def main():
	build_bronze_shield()
	build_bronze_spear()
	build_bronze_sword()
	lang_parts = build_parts()
	build_data_and_lang(lang_parts)
	print("Generated bronze arms assets and data.")


if __name__ == "__main__":
	main()

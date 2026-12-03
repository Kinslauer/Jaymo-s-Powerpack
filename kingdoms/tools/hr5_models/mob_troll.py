"""The troll in three kinds (rock, ice, forest) on one shared UV layout, with a rabid toggle and a throwable rock bone.

One rig, three palettes: the kind bones (kind_rock, kind_ice, kind_forest) and the rabid bone are separate groups, so each
exported geo keeps only its own. Moves are listed in ANIM_NAMES."""
from __future__ import annotations

from .common import (
	AMBER, BARK, DIAMOND, BLOOD, BONE, DIRT, FOAM, FROST_EYES, ICE_CRYSTAL, ICE_HIDE, ICE_PALE, LICHEN, MOSS, SLATE, STONE,
	IndexedSheet, LR, LRo, Rig, S, Z, anim, gait, p_crystal, p_eye_bar, p_face, p_foam, p_folds, p_moss, p_plates, p_spike, p_wraps,
	paint_claw_tip,
)

NAME = "troll"
KINDS = ("rock", "ice", "forest")

PALETTES = {
	"rock": {"hide": STONE, "belly": SLATE, "bone": BONE, "growth": [STONE[0], STONE[1], STONE[3], STONE[4], STONE[5], STONE[6], BONE[6]],
		"cloth": BARK, "eyes": AMBER, "blood": BLOOD, "foam": FOAM, "rock": STONE, "dirt": DIRT},
	"ice": {"hide": ICE_HIDE, "belly": list(DIAMOND), "bone": BONE, "growth": ICE_CRYSTAL,
		"cloth": BARK, "eyes": FROST_EYES, "blood": BLOOD, "foam": FOAM, "rock": STONE, "dirt": DIRT},
	"forest": {"hide": BARK, "belly": LICHEN, "bone": BONE, "growth": MOSS,
		"cloth": SLATE, "eyes": AMBER, "blood": BLOOD, "foam": FOAM, "rock": STONE, "dirt": DIRT},
}

KIND_BONE = {k: f"kind_{k}" for k in KINDS}
ANIM_NAMES = ("idle", "walk", "run", "attack", "throw", "drink", "sit", "wait", "guard", "barter", "roar")


def build():
	sheet = IndexedSheet(128, 192)
	b = Rig(NAME, sheet)
	b.bone("root", None, (0, 0, 0))

	# hips and loincloth
	b.bone("waist", "root", (0, 18, 0.5))
	b.box("waist", "pelvis", (-7, 15, -4.5), (7, 24, 4.5), "hide", p_folds("hide"))
	b.box("waist", "belt", (-7.4, 20.5, -4.9), (7.4, 23.2, 4.9), "cloth", p_wraps("cloth"))
	b.box("waist", "flap_front", (-5, 12, -5.5), (5, 21, -4.5), "cloth", p_wraps("cloth"))
	b.box("waist", "flap_back", (-5, 13, 4.5), (5, 21, 5.5), "cloth", p_wraps("cloth"))

	# legs: thigh, shin, foot with toe claws
	b.lr_bone("thigh", "waist", (4.6, 18, 0.5))
	b.pair("thigh", "thigh", (1.2, 9, -3.6), (8, 19.5, 4.4), "hide", p_folds("hide", 5))
	b.lr_bone("shin", "thigh", (4.6, 9.5, 0.5))
	b.pair("shin", "calf", (1.6, 2.6, -3.2), (7.6, 10, 3.8), "hide", p_folds("hide", 4))
	b.lr_bone("foot", "shin", (4.6, 3, 0.5))
	b.pair("foot", "sole", (1.2, 0, -6), (8, 3.4, 3.6), "belly")
	for i, dx in enumerate((1.4, 3.7, 6.0)):
		b.pair("foot", f"toe{i}", (dx, 0, -8.2), (dx + 1.8, 2, -5.8), "bone", p_spike("bone"))

	# trunk
	b.bone("belly", "waist", (0, 19, 0), (-8, 0, 0))
	b.box("belly", "gut", (-7.6, 19, -6.4), (7.6, 29, 5.6), "belly", p_folds("belly", 3))
	b.bone("chest", "belly", (0, 28, -0.5), (-14, 0, 0))
	b.box("chest", "thorax", (-9, 28, -6), (9, 40, 5.2), "hide", p_folds("hide", 4))
	b.box("chest", "hump", (-6.5, 38, -1.5), (6.5, 44, 7), "hide", p_folds("hide", 3))
	for i, (zy, zz) in enumerate(((33, 5.2), (37, 6.4), (41, 7.2))):
		b.box("chest", f"knob{i}", (-1.2, zy, zz), (1.2, zy + 2.8, zz + 2.4), "bone", p_spike("bone"), rotation=(-25, 0, 0), origin=(0, zy, zz))

	# neck, head, jaw
	b.bone("neck", "chest", (0, 38, -3.5))
	b.box("neck", "neck", (-3.8, 36.5, -7), (3.8, 42, -0.5), "hide")
	b.bone("head", "neck", (0, 40.5, -5.5), (4, 0, 0))
	b.box("head", "skull", (-4.6, 40, -11), (4.6, 48, -2.5), "hide", p_face(brow_row=2, eye_row=3, eye_slot="eyes"))
	b.box("head", "nose", (-1.9, 41, -14), (1.9, 44.6, -11), "hide")
	b.box("head", "brow", (-5.2, 45.6, -12), (5.2, 47.8, -9.4), "hide", p_folds("hide", 2))
	b.pair("head", "ear", (4.4, 43, -6.2), (8.6, 47.6, -4.6), "hide", rotation=(0, 24, -14), origin=(4.4, 45, -5.4))
	b.bone("jaw", "head", (0, 40.8, -4.6))
	b.box("jaw", "chin", (-4.2, 37.2, -11.2), (4.2, 41, -4), "hide", p_folds("hide", 5))
	b.pair("jaw", "tusk", (2.4, 40.2, -10.8), (3.8, 45.2, -9.4), "bone", p_spike("bone"), rotation=(-8, 0, -6), origin=(3, 40.4, -10))

	# arms: knuckle-dragger's, long
	b.lr_bone("arm", "chest", (11.8, 37.5, 0), (4, 0, 4))
	b.pair("arm", "upper", (9.4, 26.5, -3.4), (14.8, 39, 3.4), "hide", p_folds("hide", 4))
	b.lr_bone("forearm", "arm", (12.2, 27, 0), (8, 0, 0))
	b.pair("forearm", "lower", (9, 16.6, -3.8), (15.4, 28, 3.8), "hide", p_folds("hide", 4))
	b.pair("forearm", "wrap", (8.7, 18.5, -4.1), (15.7, 22.5, 4.1), "cloth", p_wraps("cloth"))
	b.lr_bone("hand", "forearm", (12.2, 17, 0))
	b.pair("hand", "fist", (9.4, 9.6, -4.2), (15, 17.8, 4), "belly", p_folds("belly", 3))
	for i, dz in enumerate((-3.4, -0.9, 1.6)):
		b.pair("hand", f"claw{i}", (10.0, 6.4, dz - 0.4), (11.8, 10, dz + 1.4), "bone", p_spike("bone"))

	# kind groups on the chest
	b.bone("kind_rock", "chest", (0, 34, 0))
	for i, (y0, w) in enumerate(((27.5, 5), (33, 6.4), (38.5, 5.6))):
		b.box("kind_rock", f"slab{i}", (-w, y0, 5.2), (w, y0 + 5.4, 8), "growth", p_plates("growth"))
	b.pair("kind_rock", "boulder", (8.2, 37.6, -4), (15.6, 43.4, 4), "growth", p_plates("growth"))
	b.bone("kind_ice", "chest", (0, 34, 0))
	for i, (zy, zz, h) in enumerate(((29, 5.4, 7), (33, 5.6, 9), (37.5, 6.4, 10), (41, 6.6, 8))):
		b.box("kind_ice", f"spire{i}", (-1.8, zy, zz), (1.8, zy + h, zz + 3.6), "growth", p_crystal("growth"), rotation=(-32, 0, 0), origin=(0, zy, zz))
	b.pair("kind_ice", "shard", (9.4, 40, -1.6), (13, 48, 2), "growth", p_crystal("growth"), rotation=(0, 0, -18), origin=(11, 40, 0))
	b.pair("kind_ice", "shard_front", (10.4, 38, -5.4), (13.4, 44, -2.4), "growth", p_crystal("growth"), rotation=(-20, 0, -12), origin=(11.5, 38, -4))
	b.bone("kind_forest", "chest", (0, 34, 0))
	b.box("kind_forest", "mantle", (-10.2, 37.6, -4.8), (10.2, 42.2, 7.8), "growth", p_moss("growth"))
	b.box("kind_forest", "drape", (-7.2, 27, 5.2), (7.2, 38.4, 7.6), "growth", p_moss("growth"))
	b.pair("kind_forest", "tuft", (9, 34.5, -4.2), (15.6, 38.8, 4.2), "growth", p_moss("growth"))
	b.pair("kind_forest", "twig", (7.5, 41.8, -2.4), (9.5, 49, -0.6), "cloth", p_spike("cloth"), rotation=(0, 0, -16), origin=(8, 42, -1.5))

	# rabid toggle (on the head): bloodshot eyes, froth, matted ridge
	b.bone("rabid", "head", (0, 44, -8))
	b.box("rabid", "eyes", (-4.3, 42.6, -11.7), (4.3, 45, -11), "blood", p_eye_bar)
	b.box("rabid", "froth", (-3.6, 38.4, -12.6), (3.6, 40.6, -11.2), "foam", p_foam)
	b.pair("rabid", "drool", (2.4, 35.2, -12.4), (3.6, 38.6, -11.2), "foam", p_foam)
	b.box("rabid", "mat", (-2, 47.8, -9), (2, 50, -2.6), "blood", p_spike("blood"))

	# the rock it pries from the ground and throws
	b.bone("held_rock", "right_hand", (12.2, 11, -3))
	b.box("held_rock", "boulder", (7.6, 5.4, -11.4), (17, 15, -2), "rock", p_plates("rock"))
	b.box("held_rock", "clod", (9.5, 3.4, -9.6), (15, 7, -4), "dirt", p_moss("dirt"))

	return b, anims(b)


def _ar(x, z=0.0):
	return (x, 0, z)


def anims(b):
	a = []
	hid = ("held_rock",)

	def A(short, length, loop, keys, hide=hid, **kw):
		a.append(anim(NAME, short, length, loop, keys, hide=hide, **kw))

	# ---- idle: slow breathing, head sway, jaw slack, arms hanging
	A("idle", 3.2, "loop", [
		(0.0, S({"chest": (0, 0, 0), "belly": (0, 0, 0), "head": (2, -9, 0), "jaw": (4, 0, 0)}, LR("arm", (0, 0, 0)), LR("forearm", (4, 0, 0)), {"root@": (0, 0, 0)})),
		(0.8, S({"chest": (-3, 3, 0), "belly": (-2, 0, 0), "head": (-1, 2, 2), "jaw": (9, 0, 0), "root@": (0, 0.4, 0)}, LR("arm", (-3, 0, 2)), LR("forearm", (8, 0, 0)))),
		(1.6, S({"chest": (-1, 0, 0), "belly": (0, 0, 0), "head": (3, 9, -1), "jaw": (5, 0, 0), "root@": (0, 0, 0)}, LR("arm", (1, 0, 0)), LR("forearm", (5, 0, 0)))),
		(2.4, S({"chest": (-4, -3, 0), "belly": (-2, 0, 0), "head": (0, 2, 2), "jaw": (10, 0, 0), "root@": (0, 0.4, 0)}, LR("arm", (-3, 0, 2)), LR("forearm", (9, 0, 0)))),
	])

	# ---- walk and run
	A("walk", 1.2, "loop", gait(1.2, 26, 40, 20, 0.9, twist=7, forearm=16, base={"chest": (-3, 0, 0), "head": (2, 0, 0), "jaw": (6, 0, 0)}))
	A("run", 0.64, "loop", gait(0.64, 42, 62, 38, 1.8, twist=10, forearm=34, foot=14,
		base={"chest": (-14, 0, 0), "belly": (-6, 0, 0), "head": (6, 0, 0), "jaw": (16, 0, 0)}))

	# ---- attack: two-handed smash
	A("attack", 1.1, "once", [
		(0.0, {}),
		(0.42, S({"chest": (20, 0, 0), "belly": (8, 0, 0), "head": (-6, 0, 0), "jaw": (22, 0, 0), "root@": (0, -1.5, 0)},
			LR("arm", (150, 0, -16)), LR("forearm", (22, 0, 0)), LR("thigh", (-8, 0, 0)), LR("shin", (14, 0, 0)))),
		(0.52, S({"chest": (24, 0, 0), "belly": (10, 0, 0), "head": (-8, 0, 0), "jaw": (26, 0, 0), "root@": (0, -1.5, 0)},
			LR("arm", (160, 0, -18)), LR("forearm", (26, 0, 0)), LR("thigh", (-8, 0, 0)), LR("shin", (14, 0, 0)))),
		(0.68, S({"chest": (-40, 0, 0), "belly": (-16, 0, 0), "head": (-14, 0, 0), "jaw": (34, 0, 0), "root@": (0, -3, -3)},
			LR("arm", (66, 0, -6)), LR("forearm", (14, 0, 0)), LR("thigh", (22, 0, 0)), LR("shin", (-24, 0, 0)))),
		(0.82, S({"chest": (-38, 0, 0), "belly": (-14, 0, 0), "head": (-10, 0, 0), "jaw": (20, 0, 0), "root@": (0, -3, -3)},
			LR("arm", (62, 0, -6)), LR("forearm", (12, 0, 0)), LR("thigh", (22, 0, 0)), LR("shin", (-24, 0, 0)))),
	])

	# ---- throw: bends, pries a rock from the ground, heaves it overhead and hurls it
	rk = lambda s: {"held_rock*": (s, s, s)}  # noqa: E731
	A("throw", 2.4, "once", hide=(), keys=[
		(0.0, S(rk(HIDE_S))),
		(0.4, S({"chest": (-44, 0, 0), "belly": (-22, 0, 0), "head": (14, 0, 0), "root@": (0, -9, -4), "jaw": (14, 0, 0)},
			LR("thigh", (46, 0, 0)), LR("shin", (-62, 0, 0)), LR("foot", (14, 0, 0)), LR("arm", (86, 0, -8)), LR("forearm", (16, 0, 0)),
			rk(HIDE_S))),
		(0.55, S({"chest": (-46, 0, 0), "belly": (-22, 0, 0), "head": (16, 0, 0), "root@": (0, -9.5, -4), "jaw": (20, 0, 0)},
			LR("thigh", (48, 0, 0)), LR("shin", (-64, 0, 0)), LR("foot", (14, 0, 0)), LR("arm", (92, 0, -14)), LR("forearm", (18, 0, 0)),
			rk(0.45))),
		(1.0, S({"chest": (-22, 0, 0), "belly": (-10, 0, 0), "head": (6, 0, 0), "root@": (0, -6, -2), "jaw": (28, 0, 0)},
			LR("thigh", (34, 0, 0)), LR("shin", (-48, 0, 0)), LR("foot", (10, 0, 0)), LR("arm", (110, 0, -22)), LR("forearm", (34, 0, 0)),
			rk(1.0))),
		(1.4, S({"chest": (26, 0, 0), "belly": (10, 0, 0), "head": (-10, 0, 0), "root@": (0, -2, 2), "jaw": (30, 0, 0)},
			LR("thigh", (-12, 0, 0)), LR("shin", (16, 0, 0)), LR("arm", (168, 0, -20)), LR("forearm", (24, 0, 0)), rk(1.0))),
		(1.62, S({"chest": (-32, 0, 0), "belly": (-12, 0, 0), "head": (-6, 0, 0), "root@": (0, -2, -4), "jaw": (38, 0, 0)},
			LR("thigh", (24, 0, 0)), LR("shin", (-20, 0, 0)), LR("arm", (64, 0, -6)), LR("forearm", (6, 0, 0)), rk(1.0))),
		(1.66, S({"chest": (-30, 0, 0), "belly": (-12, 0, 0), "root@": (0, -2, -4)}, LR("arm", (60, 0, -6)), rk(HIDE_S))),
	])

	# ---- drink: holds a hand out for the offered drink, takes it to its mouth, tips the head back
	A("drink", 3.0, "once", [
		(0.0, {}),
		(0.55, S({"chest": (-6, 6, 0), "head": (6, 8, 0), "jaw": (10, 0, 0)}, {"right_arm": (74, 0, -4), "right_forearm": (34, 0, 0), "right_hand": (10, 0, 0)},
			{"left_arm": (-6, 0, 6)})),
		(1.1, S({"chest": (-6, 6, 0), "head": (6, 8, 0), "jaw": (12, 0, 0)}, {"right_arm": (78, 0, -4), "right_forearm": (38, 0, 0), "right_hand": (12, 0, 0)},
			{"left_arm": (-6, 0, 6)})),
		(1.6, S({"chest": (4, 0, 0), "head": (-24, 0, 0), "jaw": (30, 0, 0)}, {"right_arm": (60, 0, -10), "right_forearm": (118, 0, 0), "right_hand": (-30, 0, 0)},
			{"left_arm": (10, 0, 8), "left_forearm": (20, 0, 0)})),
		(2.2, S({"chest": (6, 0, 0), "head": (-30, 0, 0), "jaw": (36, 0, 0)}, {"right_arm": (58, 0, -10), "right_forearm": (124, 0, 0), "right_hand": (-34, 0, 0)},
			{"left_arm": (10, 0, 8), "left_forearm": (20, 0, 0)})),
		(2.6, S({"chest": (-2, 0, 0), "head": (6, -6, 0), "jaw": (4, 0, 0)}, {"right_arm": (20, 0, 0), "right_forearm": (30, 0, 0)}, {"left_arm": (-4, 0, 3)})),
	])

	# ---- sit and wait
	sit_base = S({"root@": (0, -11, 3), "waist": (-6, 0, 0), "belly": (-4, 0, 0)},
		LR("thigh", (72, 0, 8)), LR("shin", (-70, 0, 0)), LR("foot", (-8, 0, 0)))
	A("sit", 3.6, "loop", [
		(0.0, S(sit_base, {"chest": (-10, 0, 0), "head": (14, -6, 0), "jaw": (6, 0, 0)}, LR("arm", (48, 0, -8)), LR("forearm", (22, 0, 0)))),
		(1.2, S(sit_base, {"chest": (-12, 2, 0), "head": (16, 3, 0), "jaw": (9, 0, 0)}, LR("arm", (47, 0, -7)), LR("forearm", (24, 0, 0)))),
		(2.4, S(sit_base, {"chest": (-9, -2, 0), "head": (12, 8, 0), "jaw": (6, 0, 0)}, LR("arm", (49, 0, -8)), LR("forearm", (20, 0, 0)))),
	])
	A("wait", 3.2, "loop", [
		(0.0, S(sit_base, {"chest": (-6, 0, 0), "head": (0, -18, 0), "jaw": (8, 0, 0)}, {"right_arm": (56, 0, -14), "right_forearm": (120, 0, 0), "right_hand": (-20, 0, 0)},
			{"left_arm": (46, 0, 6), "left_forearm": (24, 0, 0)})),
		(0.8, S(sit_base, {"chest": (-7, 0, 0), "head": (-4, 0, 3), "jaw": (6, 0, 0)}, {"right_arm": (56, 0, -14), "right_forearm": (122, 0, 0), "right_hand": (-20, 0, 0)},
			{"left_arm": (46, 0, 6), "left_forearm": (24, 0, 0)})),
		(1.6, S(sit_base, {"chest": (-6, 0, 0), "head": (2, 20, 0), "jaw": (8, 0, 0)}, {"right_arm": (56, 0, -14), "right_forearm": (120, 0, 0), "right_hand": (-20, 0, 0)},
			{"left_arm": (46, 0, 6), "left_forearm": (24, 0, 0)})),
		(2.4, S(sit_base, {"chest": (-8, 0, 0), "head": (8, 4, 0), "jaw": (10, 0, 0)}, {"right_arm": (56, 0, -14), "right_forearm": (118, 0, 0), "right_hand": (-20, 0, 0)},
			{"left_arm": (46, 0, 6), "left_forearm": (24, 0, 0)})),
	])

	# ---- guard stance: wide knees-bent stand, fists up in front
	g = S({"root@": (0, -4.5, 0), "waist": (0, 0, 0)}, LR("thigh", (22, 0, 14)), LR("shin", (-36, 0, -6)), LR("foot", (14, 0, -8)))
	A("guard", 2.4, "loop", [
		(0.0, S(g, {"chest": (-8, 6, 0), "belly": (-2, 0, 0), "head": (6, -4, 0), "jaw": (2, 0, 0)}, LR("arm", (58, 0, -14)), LR("forearm", (96, 0, 0)), LR("hand", (-20, 0, 0)))),
		(0.6, S(g, {"chest": (-10, 2, 0), "belly": (-2, 0, 0), "head": (8, 4, 0), "jaw": (6, 0, 0), "root@": (0, -5.2, 0)}, LR("arm", (62, 0, -14)), LR("forearm", (100, 0, 0)), LR("hand", (-20, 0, 0)))),
		(1.2, S(g, {"chest": (-8, -6, 0), "belly": (-2, 0, 0), "head": (6, 4, 0), "jaw": (2, 0, 0)}, LR("arm", (58, 0, -14)), LR("forearm", (96, 0, 0)), LR("hand", (-20, 0, 0)))),
		(1.8, S(g, {"chest": (-10, -2, 0), "belly": (-2, 0, 0), "head": (8, -4, 0), "jaw": (6, 0, 0), "root@": (0, -5.2, 0)}, LR("arm", (62, 0, -14)), LR("forearm", (100, 0, 0)), LR("hand", (-20, 0, 0)))),
	])

	# ---- barter: one palm out and rubbing thumb on fingers, a shrug, a nod to the price
	A("barter", 2.8, "loop", [
		(0.0, S({"chest": (-4, 0, 0), "head": (-4, -4, 0), "jaw": (4, 0, 0)}, {"right_arm": (68, 0, -6), "right_forearm": (44, 0, 0), "right_hand": (-18, 0, 0)},
			{"left_arm": (-4, 0, 8), "left_forearm": (12, 0, 0)})),
		(0.7, S({"chest": (-6, 4, 0), "head": (6, 4, 3), "jaw": (10, 0, 0)}, {"right_arm": (72, 0, -4), "right_forearm": (50, 0, 0), "right_hand": (-4, 0, 0)},
			{"left_arm": (18, 0, 24), "left_forearm": (50, 0, 0)})),
		(1.4, S({"chest": (-2, 0, 0), "head": (10, 0, 0), "jaw": (4, 0, 0)}, {"right_arm": (68, 0, -6), "right_forearm": (44, 0, 0), "right_hand": (-18, 0, 0)},
			{"left_arm": (-4, 0, 8), "left_forearm": (12, 0, 0)})),
		(2.1, S({"chest": (-6, -4, 0), "head": (-2, 8, -3), "jaw": (10, 0, 0)}, {"right_arm": (72, 0, -4), "right_forearm": (50, 0, 0), "right_hand": (-4, 0, 0)},
			{"left_arm": (10, 0, 30), "left_forearm": (36, 0, 0)})),
	])

	# ---- roar (rabid): head thrown back, jaw wide, arms flung out, shaking
	A("roar", 1.8, "once", [
		(0.0, {}),
		(0.3, S({"chest": (14, 0, 0), "belly": (6, 0, 0), "head": (-30, 0, 0), "jaw": (44, 0, 0), "root@": (0, -1, 0)},
			LR("arm", (24, 0, 56)), LR("forearm", (46, 0, 0)), LR("thigh", (6, 0, 10)))),
		(0.55, S({"chest": (16, 3, 0), "belly": (6, 0, 0), "head": (-34, 6, 0), "jaw": (50, 0, 0), "root@": (0, -1.2, 0)},
			LR("arm", (28, 0, 62)), LR("forearm", (50, 0, 0)), LR("thigh", (6, 0, 10)))),
		(0.8, S({"chest": (14, -3, 0), "belly": (6, 0, 0), "head": (-30, -6, 0), "jaw": (46, 0, 0), "root@": (0, -1, 0)},
			LR("arm", (24, 0, 58)), LR("forearm", (46, 0, 0)), LR("thigh", (6, 0, 10)))),
		(1.05, S({"chest": (16, 3, 0), "belly": (6, 0, 0), "head": (-34, 6, 0), "jaw": (50, 0, 0), "root@": (0, -1.2, 0)},
			LR("arm", (28, 0, 62)), LR("forearm", (50, 0, 0)), LR("thigh", (6, 0, 10)))),
		(1.4, S({"chest": (-6, 0, 0), "head": (4, 0, 0), "jaw": (20, 0, 0)}, LR("arm", (10, 0, 20)), LR("forearm", (20, 0, 0)))),
	])
	return a


HIDE_S = 0.001

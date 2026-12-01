"""The frost giant: the ice-cave arena boss, swinging an anchor on a chain.

A hunched, long-armed hulk in a shaggy white pelt with a hanging beard, antlers of ice and a crest of ice along its spine that
grows when it snows, one fist always gripping the chain. It does not share the Arctic Giant's shape (an upright block body,
shard cloud and crown, geckolib/models/entity/aether_giant.geo.json): this one stoops forward, hangs its arms to the knee,
has a huge pelt-draped hump, bowed legs, a beard and a swinging weapon."""
from __future__ import annotations

from .anchor import add_anchor, add_chain
from .common import (
	BARK, BONE, DULL_STEEL, FROST_EYES, ICE_CRYSTAL, RUST, SLATE, STEEL, IndexedSheet, LR, LRo, Rig, S, anim, gait, p_crystal,
	p_face, p_folds, p_fur, p_spike, p_wraps,
)

NAME = "frost_giant"
PALETTE = {"hide": SLATE, "fur": STEEL, "bone": BONE, "ice": ICE_CRYSTAL, "eyes": FROST_EYES, "steel": DULL_STEEL, "rust": RUST,
	"cloth": BARK}
ANIM_NAMES = ("idle", "walk", "run", "anchor_swing", "anchor_slam", "anchor_throw", "anchor_haul", "charge", "leap", "land", "snow_rage", "rage_idle")
LINK = 9.0
CHAIN_REST = (0.0, 65.0, 30.0, 5.0)  # chain_1..4 resting bend (the chain lies along the ground ahead of the fist)
ANCHOR_G = 1.5


def build():
	sheet = IndexedSheet(256, 320)
	b = Rig(NAME, sheet)
	b.bone("root", None, (0, 0, 0))

	# legs: bowed, in fur boots
	b.lr_bone("thigh", "root", (9.5, 38, 0))
	b.pair("thigh", "thigh", (4.2, 19, -6.8), (14.6, 39, 7.6), "hide", p_folds("hide", 5), rotation=(0, 0, 0))
	b.pair("thigh", "pelt", (3.6, 24, -7.6), (15.2, 36, 8.4), "fur", p_fur("fur", 4))
	b.lr_bone("shin", "thigh", (10, 20, 0.6))
	b.pair("shin", "calf", (5.2, 6, -5.8), (14.6, 20.6, 6.8), "hide", p_folds("hide", 4))
	b.pair("shin", "boot", (4.4, 0, -6.4), (15.4, 9, 7.4), "fur", p_fur("fur", 4))
	b.lr_bone("foot", "shin", (10, 5, 0.6))
	b.pair("foot", "sole", (3.8, 0, -11), (15.8, 4.2, 7.8), "cloth", p_wraps("cloth"))
	for i, dx in enumerate((4.6, 8.4, 12.2)):
		b.pair("foot", f"toe{i}", (dx, 0, -13.4), (dx + 2.6, 3, -10.8), "bone", p_spike("bone"))

	# hips, pelt skirt and the trunk
	b.bone("waist", "root", (0, 38, 0.5))
	b.box("waist", "pelvis", (-13.5, 33, -8), (13.5, 44, 9), "hide", p_folds("hide", 4))
	b.box("waist", "skirt", (-14.4, 26, -9.4), (14.4, 36, 10.4), "fur", p_fur("fur", 4))
	b.box("waist", "belt", (-14, 36, -9), (14, 40, 10), "cloth", p_wraps("cloth"))
	b.bone("chest", "waist", (0, 43, 0), (-16, 0, 0))
	b.box("chest", "thorax", (-17.5, 43, -10), (17.5, 69, 10.5), "hide", p_folds("hide", 5))
	b.box("chest", "hump", (-19.5, 62, -6), (19.5, 75, 11), "fur", p_fur("fur", 4))
	b.box("chest", "mantle", (-23, 66, -11), (23, 73, 12), "fur", p_fur("fur", 5))
	b.box("chest", "pelt_back", (-15, 38, 10.5), (15, 68, 13.5), "fur", p_fur("fur", 4))
	b.box("chest", "pelt_front", (-9, 44, -12), (9, 66, -10), "fur", p_fur("fur", 3))
	b.box("chest", "strap", (-18, 56, -10.8), (18, 60, 11), "cloth", p_wraps("cloth"))

	b.bone("neck", "chest", (0, 70, -5))
	b.box("neck", "neck", (-7, 67, -10), (7, 78, 0), "hide")
	b.bone("head", "neck", (0, 74, -7), (14, 0, 0))
	b.box("head", "skull", (-8.5, 73, -18), (8.5, 88, -3), "hide", p_face(brow_row=3, eye_row=5, eye_slot="eyes", tusks=False))
	b.box("head", "brow", (-9.5, 82, -19.4), (9.5, 86, -14), "hide", p_folds("hide", 2))
	b.box("head", "nose", (-3, 74.6, -21), (3, 82, -18), "hide")
	b.box("head", "scalp", (-8, 86, -16), (8, 89, -2), "fur", p_fur("fur", 4))
	# antlers of ice
	b.pair("head", "beam", (7.6, 84, -12), (10.6, 96, -8.6), "ice", p_crystal("ice"), rotation=(0, 0, -22.5), origin=(9, 84, -10))
	b.pair("head", "prong", (12.4, 94, -11.4), (15, 106, -8.8), "ice", p_crystal("ice"), rotation=(0, 0, 22.5), origin=(13.5, 94, -10))
	b.pair("head", "brow_tine", (9, 88, -17), (11.6, 96, -14.6), "ice", p_crystal("ice"), rotation=(-22.5, 0, -22.5), origin=(10, 88, -16))
	b.bone("jaw", "head", (0, 75, -7))
	b.box("jaw", "chin", (-8, 69, -18.5), (8, 75.4, -4), "hide", p_folds("hide", 3))
	b.pair("jaw", "tusk", (4.4, 74, -18), (7, 82, -15.4), "bone", p_spike("bone"), rotation=(-0.0, 0, 0))
	b.bone("beard", "head", (0, 74, -17))
	b.box("beard", "beard_top", (-8.4, 56, -20), (8.4, 74, -13.6), "fur", p_fur("fur", 4))
	b.box("beard", "beard_low", (-6, 44, -21.4), (6, 57, -15), "fur", p_fur("fur", 3))
	b.box("beard", "beard_tip", (-3, 36, -21.4), (3, 45, -17), "fur", p_fur("fur", 3))

	# arms: very long, the right one thicker (it swings the anchor)
	for side, thick in (("right", 1.0), ("left", 0.92)):
		pass
	b.lr_bone("arm", "chest", (22.5, 68, 0), (6, 0, 6))
	b.pair("arm", "upper", (16.4, 45, -7.6), (28.6, 70, 7.6), "hide", p_folds("hide", 5))
	b.pair("arm", "cuff", (15.8, 48, -8.4), (29.2, 56, 8.4), "fur", p_fur("fur", 4))
	b.lr_bone("forearm", "arm", (23, 47, 0), (12, 0, 0))
	b.pair("forearm", "lower", (16.8, 27, -7.8), (29.2, 48, 7.8), "hide", p_folds("hide", 5))
	b.pair("forearm", "wrap", (16.4, 29, -8.4), (29.6, 37, 8.4), "cloth", p_wraps("cloth"))
	b.lr_bone("hand", "forearm", (23, 28, 0))
	b.pair("hand", "fist", (16.4, 15, -8), (29.6, 29, 8), "hide", p_folds("hide", 4))
	for i, dz in enumerate((-6.4, -2.2, 2.0)):
		b.pair("hand", f"knuckle{i}", (17.4, 11, dz), (21.4, 16, dz + 3.4), "bone", p_spike("bone"))

	# the crest of ice (grows with the snow)
	b.bone("ice_crest", "chest", (0, 58, 11))
	for i, (y, h, z) in enumerate(((46, 11, 13.2), (53, 14, 13.8), (60, 17, 14.6), (67, 15, 14.2), (72, 10, 12.8))):
		b.box("ice_crest", f"spire{i}", (-2.6, y, z), (2.6, y + h, z + 5), "ice", p_crystal("ice"), rotation=(-22.5, 0, 0), origin=(0, y, z))
	for i, (x, y) in enumerate(((-9, 62), (9, 62), (-13, 54), (13, 54))):
		b.box("ice_crest", f"side{i}", (x - 2, y, 12.6), (x + 2, y + 10, 16.6), "ice", p_crystal("ice"), rotation=(-22.5, 0, 0), origin=(x, y, 12.6))

	# the chain, hanging from the right fist, and the anchor on its end
	link = [round(LINK, 3)] * 4
	pivots = [(23, 16, 0)]
	b.bone("chain_1", "right_hand", (23, 15, 0), (CHAIN_REST[0], 0, 0))
	add_chain(b, "chain_1", LINK, 3.2, 23, 15, 0)
	for k in (2, 3, 4):
		b.bone(f"chain_{k}", f"chain_{k - 1}", (23, 15 - LINK * (k - 1), 0), (CHAIN_REST[k - 1], 0, 0))
		add_chain(b, f"chain_{k}", LINK, 3.2, 23, 15 - LINK * (k - 1), 0)
	ay = 15 - LINK * 4
	b.bone("anchor", "chain_4", (23, ay, 0), (-9, 0, 0))
	add_anchor(b, "anchor", ANCHOR_G, off=(23, ay - 2.5 * ANCHOR_G + 2.5 * ANCHOR_G, 0))
	return b, anims(b)


def anims(b):
	a = []

	def A(short, length, loop, keys, hide=(), **kw):
		a.append(anim(NAME, short, length, loop, keys, hide=hide, **kw))

	def straight(extra=0.0):
		"""Keys that cancel the chain's resting bend (chain along one line from the fist) and the anchor's tilt."""
		return {"chain_2": (-CHAIN_REST[1], 0, 0), "chain_3": (-CHAIN_REST[2], 0, 0), "chain_4": (-CHAIN_REST[3] + extra, 0, 0), "anchor": (9, 0, 0)}

	def sway(t0, amp=1.0):
		return {"chain_1": (4 * amp, 0, 0), "chain_2": (-5 * amp, 0, 0), "chain_3": (6 * amp, 0, 0), "chain_4": (-4 * amp, 0, 0)}

	body_idle = lambda c, h, j, bd: {"chest": c, "head": h, "jaw": j, "beard": bd}  # noqa: E731
	crest = lambda s: {"ice_crest*": (s, s, s)}  # noqa: E731

	# ---- idle: heaving breath, slow head swing, anchor dragging, beard swaying
	A("idle", 4.0, "loop", [
		(0.0, S(body_idle((0, 0, 0), (4, -12, 0), (3, 0, 0), (0, 0, 0)), LR("arm", (0, 0, 0)), LR("forearm", (6, 0, 0)), sway(0), crest(1.0), {"root@": (0, 0, 0)})),
		(1.0, S(body_idle((-3, 4, 0), (0, 2, 2), (9, 0, 0), (-5, 0, 0)), LR("arm", (-3, 0, 2)), LR("forearm", (10, 0, 0)), sway(1), crest(1.04), {"root@": (0, 0.8, 0)})),
		(2.0, S(body_idle((-1, 0, 0), (5, 12, -1), (3, 0, 0), (0, 0, 0)), LR("arm", (1, 0, 0)), LR("forearm", (6, 0, 0)), sway(-1), crest(1.0), {"root@": (0, 0, 0)})),
		(3.0, S(body_idle((-4, -4, 0), (0, 0, 2), (10, 0, 0), (5, 0, 0)), LR("arm", (-3, 0, 2)), LR("forearm", (10, 0, 0)), sway(0.5), crest(1.04), {"root@": (0, 0.8, 0)})),
	])
	# ---- walk and run (the anchor drags and bounces behind)
	walk = gait(1.8, 24, 36, 16, 1.4, twist=6, forearm=14, base={"chest": (-3, 0, 0), "jaw": (4, 0, 0)}, foot=6)
	for i, (t, d) in enumerate(walk):
		d.update({"chain_1": (10 * (1 if i % 2 else -1), 0, 0), "chain_2": (-6, 0, 0), "beard": (6 * (1 if i % 2 else -1), 0, 0)})
	A("walk", 1.8, "loop", walk)
	run = gait(1.0, 38, 56, 30, 2.4, twist=9, forearm=28, base={"chest": (-12, 0, 0), "head": (6, 0, 0), "jaw": (14, 0, 0)}, foot=10)
	for i, (t, d) in enumerate(run):
		d.update({"chain_1": (-30, 0, 0), "chain_2": (-20, 0, 0), "chain_3": (-10, 0, 0), "beard": (-14, 0, 0)})
	A("run", 1.0, "loop", run)

	# ---- anchor swing, wide: twisted back with the arm flung out, then a flat sweep round
	A("anchor_swing", 2.4, "once", [
		(0.0, {}),
		(0.7, S({"chest": (10, 74, 0), "waist": (0, 30, 0), "head": (-4, -20, 0), "jaw": (22, 0, 0), "root@": (0, -2, 0)}, {"right_arm": (6, 0, 88), "right_forearm": (-10, 0, 0), "left_arm": (-20, 0, -30)},
			LR("thigh", (6, 0, 12)), LR("shin", (-10, 0, 0)), straight(), {"chain_1": (0, 0, 40), "chain_2": (0, 0, 26), "chain_3": (0, 0, 20)})),
		(0.95, S({"chest": (-8, -6, 0), "waist": (0, -4, 0), "head": (6, 6, 0), "jaw": (34, 0, 0), "root@": (0, -3, -4)}, {"right_arm": (6, 0, 92), "right_forearm": (-6, 0, 0), "left_arm": (30, 0, -50)},
			LR("thigh", (14, 0, 14)), LR("shin", (-18, 0, 0)), straight(), {"chain_1": (0, 0, -6), "chain_2": (0, 0, -22), "chain_3": (0, 0, -30), "chain_4": (0, 0, -20)})),
		(1.25, S({"chest": (-8, -82, 0), "waist": (0, -28, 0), "head": (8, 30, 0), "jaw": (26, 0, 0), "root@": (0, -2, -2)}, {"right_arm": (6, 0, 88), "right_forearm": (-6, 0, 0), "left_arm": (20, 0, -40)},
			LR("thigh", (6, 0, 12)), LR("shin", (-10, 0, 0)), straight(), {"chain_1": (0, 0, 14), "chain_2": (0, 0, 24), "chain_3": (0, 0, 30), "chain_4": (0, 0, 20)})),
		(1.5, S({"chest": (-6, -90, 0), "waist": (0, -32, 0), "head": (6, 36, 0), "jaw": (12, 0, 0)}, {"right_arm": (6, 0, 80), "left_arm": (10, 0, -30)}, LR("thigh", (4, 0, 10)), straight(), {"chain_1": (0, 0, 24), "chain_2": (0, 0, 30), "chain_3": (0, 0, 26)})),
	])

	# ---- anchor slam: heaved over the head, brought down in front
	A("anchor_slam", 2.6, "once", [
		(0.0, {}),
		(0.9, S({"chest": (24, 0, 0), "waist": (6, 0, 0), "head": (-18, 0, 0), "jaw": (34, 0, 0), "root@": (0, -1, 2), "beard": (10, 0, 0)}, {"right_arm": (172, 0, 6), "right_forearm": (18, 0, 0), "left_arm": (120, 0, -26), "left_forearm": (20, 0, 0)},
			LR("thigh", (-10, 0, 8)), LR("shin", (14, 0, 0)), {"chain_1": (-28, 0, 0), "chain_2": (-70, 0, 0), "chain_3": (-24, 0, 0), "chain_4": (-8, 0, 0), "anchor": (-14, 0, 0)})),
		(1.18, S({"chest": (-40, 0, 0), "waist": (-10, 0, 0), "head": (-14, 0, 0), "jaw": (40, 0, 0), "root@": (0, -6, -8), "beard": (-26, 0, 0)}, {"right_arm": (52, 0, 4), "right_forearm": (6, 0, 0), "left_arm": (50, 0, -22), "left_forearm": (30, 0, 0)},
			LR("thigh", (30, 0, 8)), LR("shin", (-34, 0, 0)), straight(), {"chain_1": (30, 0, 0), "chain_2": (6, 0, 0)})),
		(1.4, S({"chest": (-36, 0, 0), "waist": (-8, 0, 0), "head": (-10, 0, 0), "jaw": (22, 0, 0), "root@": (0, -5, -8)}, {"right_arm": (48, 0, 4), "left_arm": (46, 0, -22), "left_forearm": (30, 0, 0)},
			LR("thigh", (30, 0, 8)), LR("shin", (-34, 0, 0)), {"chain_1": (22, 0, 0), "chain_3": (-8, 0, 0)})),
		(1.7, S({"chest": (-26, 0, 0), "head": (-6, 0, 0), "root@": (0, -3, -4)}, {"right_arm": (36, 0, 4), "left_arm": (30, 0, -14)}, LR("thigh", (16, 0, 6)), LR("shin", (-18, 0, 0)))),
	])

	# ---- anchor throw (the chain runs out straight, the anchor a long way off) and haul back
	out = S(straight(), {"chain_1*": (1.0, 3.4, 1.0), "anchor*": (1.0, 1 / 3.4, 1.0)})
	A("anchor_throw", 1.5, "once", hold=True, keys=[
		(0.0, {}),
		(0.55, S({"chest": (20, -44, 0), "waist": (4, -14, 0), "head": (-10, 16, 0), "jaw": (22, 0, 0), "root@": (0, -2, 3)}, {"right_arm": (-50, 0, 24), "right_forearm": (30, 0, 0), "left_arm": (30, 0, -24)},
			LR("thigh", (-10, 0, 8)), {"chain_1": (-20, 0, 0), "chain_2": (-30, 0, 0), "chain_3": (-30, 0, 0)})),
		(0.8, S({"chest": (-26, 14, 0), "waist": (-6, 6, 0), "head": (-2, -6, 0), "jaw": (40, 0, 0), "root@": (0, -3, -6)}, {"right_arm": (92, 0, 4), "right_forearm": (2, 0, 0), "left_arm": (-20, 0, -26)},
			LR("thigh", (22, 0, 8)), LR("shin", (-26, 0, 0)), out)),
		(1.05, S({"chest": (-22, 8, 0), "waist": (-4, 4, 0), "head": (0, -4, 0), "jaw": (20, 0, 0), "root@": (0, -2, -4)}, {"right_arm": (96, 0, 4), "left_arm": (-10, 0, -26)},
			LR("thigh", (18, 0, 8)), LR("shin", (-22, 0, 0)), out)),
		(1.5, S({"chest": (-20, 6, 0), "waist": (-4, 4, 0), "head": (0, -4, 0), "jaw": (14, 0, 0), "root@": (0, -2, -4)}, {"right_arm": (96, 0, 4), "left_arm": (-10, 0, -26)},
			LR("thigh", (18, 0, 8)), LR("shin", (-22, 0, 0)), out)),
	])
	A("anchor_haul", 1.6, "once", keys=[
		(0.0, S({"chest": (-20, 6, 0), "waist": (-4, 4, 0), "jaw": (14, 0, 0), "root@": (0, -2, -4)}, {"right_arm": (96, 0, 4), "left_arm": (-10, 0, -26)}, LR("thigh", (18, 0, 8)), LR("shin", (-22, 0, 0)), out)),
		(0.55, S({"chest": (14, -4, 0), "waist": (4, -4, 0), "head": (-8, 0, 0), "jaw": (30, 0, 0), "root@": (0, -3, 4)}, {"right_arm": (50, 0, 8), "right_forearm": (70, 0, 0), "left_arm": (60, 0, -20), "left_forearm": (40, 0, 0)},
			LR("thigh", (-16, 0, 8)), LR("shin", (20, 0, 0)), S(straight(), {"chain_1*": (1.0, 2.0, 1.0), "anchor*": (1.0, 0.5, 1.0)}))),
		(0.95, S({"chest": (16, 0, 0), "waist": (4, 0, 0), "head": (-6, 0, 0), "jaw": (20, 0, 0), "root@": (0, -2, 4)}, {"right_arm": (30, 0, 8), "right_forearm": (60, 0, 0), "left_arm": (40, 0, -20), "left_forearm": (30, 0, 0)},
			LR("thigh", (-10, 0, 8)), LR("shin", (14, 0, 0)), S(straight(), {"chain_1*": (1.0, 1.0, 1.0), "chain_1": (0, 0, 0), "anchor*": (1.0, 1.0, 1.0)}))),
		(1.2, S({"chest": (-6, 0, 0), "head": (2, 0, 0), "root@": (0, -3, -2)}, {"right_arm": (20, 0, 6), "right_forearm": (20, 0, 0)}, {"chain_1": (30, 0, 0), "chain_2": (10, 0, 0), "chain_3": (-14, 0, 0), "anchor": (-18, 0, 0)})),
	])

	# ---- charge: head down, arms swept back, anchor trailing and flying
	charge = gait(0.8, 40, 58, 8, 2.8, twist=5, forearm=10, foot=10, counter=("head",),
		base={"chest": (-26, 0, 0), "waist": (-6, 0, 0), "head": (14, 0, 0), "jaw": (34, 0, 0), "beard": (-24, 0, 0)})
	for t, d in charge:
		d.update({"right_arm": (-52, 0, 14), "left_arm": (-44, 0, -12), "right_forearm": (10, 0, 0), "left_forearm": (10, 0, 0),
			"chain_1": (-44, 0, 0), "chain_2": (-34, 0, 0), "chain_3": (-24, 0, 0), "chain_4": (-10, 0, 0)})
	A("charge", 0.8, "loop", charge)

	# ---- leap (crouch, spring, airborne tuck held) and land
	A("leap", 1.3, "once", hold=True, keys=[
		(0.0, {}),
		(0.42, S({"root@": (0, -16, 3), "chest": (-34, 0, 0), "waist": (-10, 0, 0), "head": (16, 0, 0), "jaw": (20, 0, 0), "beard": (-10, 0, 0)}, LR("thigh", (64, 0, 14)), LR("shin", (-84, 0, 0)), LR("foot", (22, 0, 0)),
			LR("arm", (-56, 0, 10)), LR("forearm", (14, 0, 0)), {"chain_1": (-30, 0, 0), "chain_2": (-30, 0, 0)})),
		(0.6, S({"root@": (0, 6, -2), "chest": (8, 0, 0), "waist": (4, 0, 0), "head": (-14, 0, 0), "jaw": (36, 0, 0), "beard": (24, 0, 0)}, LR("thigh", (-6, 0, 8)), LR("shin", (4, 0, 0)), LR("foot", (-30, 0, 0)),
			LR("arm", (160, 0, 12)), LR("forearm", (14, 0, 0)), {"chain_1": (20, 0, 0), "chain_2": (-24, 0, 0)})),
		(0.95, S({"root@": (0, 10, -4), "chest": (-14, 0, 0), "head": (-6, 0, 0), "jaw": (30, 0, 0), "beard": (20, 0, 0)}, LR("thigh", (50, 0, 10)), LR("shin", (-62, 0, 0)), LR("foot", (12, 0, 0)),
			LR("arm", (130, 0, 14)), LR("forearm", (20, 0, 0)), {"chain_1": (-14, 0, 0), "chain_2": (-20, 0, 0)})),
		(1.3, S({"root@": (0, 9, -5), "chest": (-18, 0, 0), "head": (-4, 0, 0), "jaw": (30, 0, 0), "beard": (24, 0, 0)}, LR("thigh", (46, 0, 10)), LR("shin", (-58, 0, 0)), LR("foot", (12, 0, 0)),
			LR("arm", (116, 0, 14)), LR("forearm", (20, 0, 0)), {"chain_1": (-8, 0, 0), "chain_2": (-14, 0, 0)})),
	])
	A("land", 1.2, "once", [
		(0.0, S({"root@": (0, 9, -5), "chest": (-18, 0, 0), "jaw": (30, 0, 0)}, LR("thigh", (46, 0, 10)), LR("shin", (-58, 0, 0)), LR("arm", (116, 0, 14)), LR("forearm", (20, 0, 0)))),
		(0.16, S({"root@": (0, -14, 0), "chest": (-34, 0, 0), "waist": (-8, 0, 0), "head": (14, 0, 0), "jaw": (14, 0, 0), "beard": (30, 0, 0)}, LR("thigh", (62, 0, 16)), LR("shin", (-80, 0, 0)), LR("foot", (20, 0, 0)),
			LR("arm", (20, 0, 36)), LR("forearm", (10, 0, 0)), {"chain_1": (28, 0, 0), "chain_2": (10, 0, 0)})),
		(0.4, S({"root@": (0, -11, 0), "chest": (-30, 0, 0), "waist": (-6, 0, 0), "head": (10, 0, 0), "jaw": (8, 0, 0), "beard": (-12, 0, 0)}, LR("thigh", (56, 0, 16)), LR("shin", (-74, 0, 0)), LR("foot", (18, 0, 0)),
			LR("arm", (24, 0, 30)), LR("forearm", (10, 0, 0)))),
		(0.8, S({"root@": (0, -3, 0), "chest": (-12, 0, 0), "head": (2, 0, 0)}, LR("thigh", (18, 0, 8)), LR("shin", (-22, 0, 0)), LR("arm", (8, 0, 8)))),
	])

	# ---- snow-rage: head thrown back, chest pounded, the ice crest swelling; then a looping heave while it lasts
	pound = lambda r, l: S({"right_arm": r, "right_forearm": (110, 0, 0), "left_arm": l, "left_forearm": (110, 0, 0)})  # noqa: E731
	A("snow_rage", 2.8, "once", [
		(0.0, crest(1.0)),
		(0.5, S({"chest": (24, 0, 0), "waist": (6, 0, 0), "head": (-34, 0, 0), "jaw": (50, 0, 0), "root@": (0, 0, 0), "beard": (16, 0, 0)}, LR("arm", (20, 0, 52)), LR("forearm", (50, 0, 0)), crest(1.5))),
		(0.85, S({"chest": (18, 4, 0), "head": (-32, 6, 0), "jaw": (52, 0, 0), "root@": (0, 0.8, 0)}, pound((70, 0, -14), (50, 0, 30)), crest(1.7))),
		(1.15, S({"chest": (-6, -3, 0), "head": (-10, 0, 0), "jaw": (30, 0, 0), "root@": (0, -1.5, 0)}, pound((52, 0, -24), (70, 0, 14)), crest(1.8))),
		(1.5, S({"chest": (18, 4, 0), "head": (-32, 6, 0), "jaw": (52, 0, 0), "root@": (0, 0.8, 0)}, pound((70, 0, -14), (50, 0, 30)), crest(1.9))),
		(1.85, S({"chest": (-6, -3, 0), "head": (-10, 0, 0), "jaw": (30, 0, 0), "root@": (0, -1.5, 0)}, pound((52, 0, -24), (70, 0, 14)), crest(1.9))),
		(2.2, S({"chest": (26, 0, 0), "waist": (6, 0, 0), "head": (-36, 0, 0), "jaw": (56, 0, 0), "root@": (0, 1, 0), "beard": (20, 0, 0)}, LR("arm", (24, 0, 58)), LR("forearm", (50, 0, 0)), crest(1.9))),
		(2.8, S({"chest": (-8, 0, 0), "head": (6, 0, 0), "jaw": (12, 0, 0)}, LR("arm", (4, 0, 8)), crest(1.5))),
	], hold=False)
	A("rage_idle", 1.6, "loop", [
		(0.0, S({"chest": (-12, 0, 0), "head": (8, -6, 0), "jaw": (16, 0, 0), "root@": (0, -1, 0), "beard": (-8, 0, 0)}, LR("arm", (22, 0, 14)), LR("forearm", (34, 0, 0)), LR("thigh", (6, 0, 8)), LR("shin", (-10, 0, 0)), crest(1.7), sway(1.5))),
		(0.4, S({"chest": (-6, 3, 0), "head": (2, 3, 0), "jaw": (30, 0, 0), "root@": (0, 0.4, 0), "beard": (8, 0, 0)}, LR("arm", (16, 0, 18)), LR("forearm", (30, 0, 0)), LR("thigh", (6, 0, 8)), LR("shin", (-10, 0, 0)), crest(1.9), sway(-1.5))),
		(0.8, S({"chest": (-12, 0, 0), "head": (8, 6, 0), "jaw": (16, 0, 0), "root@": (0, -1, 0), "beard": (-8, 0, 0)}, LR("arm", (22, 0, 14)), LR("forearm", (34, 0, 0)), LR("thigh", (6, 0, 8)), LR("shin", (-10, 0, 0)), crest(1.7), sway(1.5))),
		(1.2, S({"chest": (-6, -3, 0), "head": (2, -3, 0), "jaw": (30, 0, 0), "root@": (0, 0.4, 0), "beard": (8, 0, 0)}, LR("arm", (16, 0, 18)), LR("forearm", (30, 0, 0)), LR("thigh", (6, 0, 8)), LR("shin", (-10, 0, 0)), crest(1.9), sway(-1.5))),
	])
	return a

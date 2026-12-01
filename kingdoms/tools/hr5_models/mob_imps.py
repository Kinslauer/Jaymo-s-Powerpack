"""The burrow-imp (small, wiry, digging) and its warrior (bigger, armoured in scavenged bits).

Both are bipeds that go to all fours to run, with swept-back ears, long picking claws and a thin spurred tail. The warrior is
the same skeleton drawn 1.6 times over and broader, with a bucket helm, a pauldron, a plate, a lid-shield and a cleaver."""
from __future__ import annotations

from .common import (
	AMBER, BARK, BONE, CLAY, DIRT, DULL_STEEL, M, OCHRE, RUST, SLATE, IndexedSheet, LR, LRo, Rig, S, anim, gait, p_crystal, p_face, p_folds,
	p_moss, p_ribs, p_scrap, p_spike, p_wraps,
)

WARRIOR_HIDE = [M["wood"][0], M["wood"][1], M["wood"][2], M["wood"][3], M["wood"][4], M["copper"][2], M["copper"][3]]
PALETTES = {
	"burrow_imp": {"hide": CLAY, "belly": OCHRE, "bone": BONE, "cloth": SLATE, "eyes": AMBER, "dirt": DIRT,
		"steel": DULL_STEEL, "rust": RUST},
	"burrow_imp_warrior": {"hide": WARRIOR_HIDE, "belly": CLAY, "bone": BONE, "cloth": BARK, "eyes": AMBER, "dirt": DIRT,
		"steel": DULL_STEEL, "rust": RUST},
}
IMP_ANIMS = ("idle", "walk", "run", "attack", "burrow", "emerge", "flee")
WARRIOR_ANIMS = ("idle", "walk", "run", "attack", "rally", "emerge")


def build(warrior: bool):
	name = "burrow_imp_warrior" if warrior else "burrow_imp"
	K, W = (1.6, 1.22) if warrior else (1.0, 1.0)
	sheet = IndexedSheet(128, 160) if warrior else IndexedSheet(96, 80)
	b = Rig(name, sheet)

	def p(x, y, z):
		return (round(x * K * W, 3), round(y * K, 3), round(z * K, 3))

	def box(bone, tag, frm, to, slot, detail=None, **kw):
		b.box(bone, tag, p(*frm), p(*to), slot, detail, **{k: (p(*v) if k == "origin" else v) for k, v in kw.items()})

	def pair(bone, tag, frm, to, slot, detail=None, origin=None, **kw):
		b.pair(bone, tag, p(*frm), p(*to), slot, detail, origin=p(*origin) if origin else None, **kw)

	b.bone("root", None, (0, 0, 0))
	b.bone("body", "root", p(0, 9.5, 0.4))
	box("body", "pelvis", (-2.7, 8, -2), (2.7, 12.2, 2.4), "hide", p_folds("hide", 3))
	box("body", "rag", (-2.9, 6.4, -2.3), (2.9, 10, -1.9), "cloth", p_wraps("cloth"))
	b.bone("chest", "body", p(0, 12, 0), (-24, 0, 0))
	box("chest", "ribs", (-3.1, 12, -2.5), (3.1, 17.6, 2.5), "hide", p_ribs)
	for i, (y, z) in enumerate(((13.4, 2.4), (15.2, 2.5), (17, 2.4))):
		box("chest", f"knob{i}", (-0.6, y, z), (0.6, y + 1.6, z + 1.3), "bone", p_spike("bone"), rotation=(-20, 0, 0), origin=(0, y, z))
	box("chest", "scarf", (-3.4, 16.6, -2.8), (3.4, 18.2, 2.8), "cloth", p_wraps("cloth"))

	b.bone("head", "chest", p(0, 17.4, -1.6), (14, 0, 0))
	box("head", "skull", (-3, 17.2, -5.2), (3, 22.6, -0.2), "hide", p_face(brow_row=1, eye_row=2))
	box("head", "snout", (-1.7, 17.6, -8.6), (1.7, 20.2, -5), "hide", p_folds("hide", 3))
	box("head", "nose", (-0.9, 19.6, -9.2), (0.9, 20.6, -8.5), "belly")
	pair("head", "horn", (1.2, 22.4, -3.8), (2.2, 24.6, -2.8), "bone", p_spike("bone"), rotation=(-10, 0, -10), origin=(1.7, 22.4, -3.3))
	b.bone("jaw", "head", p(0, 18, -4.4))
	box("jaw", "chin", (-1.9, 16.6, -8.2), (1.9, 18.2, -3.6), "hide")
	pair("jaw", "fang", (0.7, 18.1, -8), (1.5, 19.6, -7.2), "bone", p_spike("bone"))
	b.lr_bone("ear", "head", p(2.9, 21, -2.2))
	pair("ear", "flap", (2.9, 19.2, -3), (8.8, 25.6, -2.2), "belly", p_folds("belly", 3), rotation=(0, 28, -22), origin=(2.9, 21, -2.6))
	pair("ear", "rim", (2.9, 25.2, -3), (8.4, 25.9, -2.2), "hide", rotation=(0, 28, -22), origin=(2.9, 21, -2.6))

	b.lr_bone("arm", "chest", p(3.8, 16.8, -0.6), (6, 0, 6))
	pair("arm", "upper", (2.9, 11, -1.3), (4.9, 17.2, 1.0), "hide", p_folds("hide", 3))
	b.lr_bone("forearm", "arm", p(3.9, 11.2, -0.1), (10, 0, 0))
	pair("forearm", "lower", (2.7, 5.4, -1.4), (5.1, 11.6, 1.2), "hide", p_folds("hide", 3))
	pair("forearm", "wrap", (2.6, 8, -1.5), (5.2, 10, 1.3), "cloth", p_wraps("cloth"))
	b.lr_bone("hand", "forearm", p(3.9, 5.8, -0.1))
	pair("hand", "palm", (2.4, 3, -1.7), (5.3, 6, 1.7), "belly")
	for i, z in enumerate((-1.5, -0.2, 1.1)):
		pair("hand", f"claw{i}", (2.5, -0.4, z), (3.5, 3.2, z + 0.9), "bone", p_spike("bone"), rotation=(-12, 0, 0), origin=(3, 3, z))

	b.lr_bone("thigh", "body", p(2.3, 9.6, 0.5))
	pair("thigh", "thigh", (1.0, 4.8, -1.5), (3.7, 10, 2.1), "hide", p_folds("hide", 3))
	b.lr_bone("shin", "thigh", p(2.5, 5.2, 0.6))
	pair("shin", "calf", (1.3, 1.6, -1.0), (3.7, 5.6, 1.8), "hide", p_folds("hide", 3))
	b.lr_bone("foot", "shin", p(2.5, 1.8, 0.5))
	pair("foot", "paw", (0.8, 0, -3.8), (4.2, 2, 1.8), "belly")
	for i, dx in enumerate((1.0, 2.2, 3.4)):
		pair("foot", f"toe{i}", (dx, 0, -5.4), (dx + 0.9, 1, -3.8), "bone", p_spike("bone"))

	b.bone("tail1", "body", p(0, 9.8, 2.2), (-14, 0, 0))
	box("tail1", "t1", (-1, 8.8, 2.2), (1, 10.8, 6.2), "hide", p_folds("hide", 2))
	b.bone("tail2", "tail1", p(0, 9.8, 6.2), (-8, 0, 0))
	box("tail2", "t2", (-0.8, 8.9, 6.2), (0.8, 10.5, 10.2), "hide", p_folds("hide", 2))
	if not warrior:
		b.bone("tail3", "tail2", p(0, 9.7, 10.2), (-6, 0, 0))
		box("tail3", "spur", (-1.5, 8.6, 10.2), (1.5, 10, 13.6), "bone", p_spike("bone"))
	else:
		box("tail2", "spur", (-1.4, 8.7, 10.2), (1.4, 10.1, 13.4), "steel", p_scrap("steel"))

	b.bone("dirt", "root", (0, 0, 0))
	for i, (x, y, z, s) in enumerate(((-4, 0, -3, 2.6), (3.6, 0, -4.2, 3.2), (0, 2, -6, 2.2), (-3.5, 3.4, 1.5, 2.4), (4.4, 3, 1, 2.6), (0.5, 5, -2, 2.0))):
		b.box("dirt", f"clod{i}", (x * K - s * K / 2, y * K, z * K - s * K / 2), (x * K + s * K / 2, y * K + s * K * 0.8, z * K + s * K / 2), "dirt", p_moss("dirt"))

	if warrior:
		b.bone("helm", "head", p(0, 22, -2.6))
		box("helm", "bucket", (-3.5, 21.4, -5.8), (3.5, 25.4, 0.6), "steel", p_scrap("steel"))
		box("helm", "brim", (-3.9, 21.2, -6.2), (3.9, 22.2, 1), "rust", p_scrap("rust", "steel"))
		pair("helm", "horn", (3.4, 22, -3.8), (4.6, 24, -2.6), "bone", p_spike("bone"), rotation=(0, 0, -50), origin=(3.8, 22.4, -3.2))
		box("chest", "plate", (-3.5, 12.4, -3.3), (3.5, 17.2, -2.5), "steel", p_scrap("steel"))
		box("chest", "bones", (-3.2, 14.6, -3.9), (3.2, 15.8, -3.3), "bone", p_wraps("cloth"))
		pair("arm", "pauldron", (3.1, 15.4, -2.4), (6.6, 18.2, 2.2), "rust", p_scrap("rust", "steel"))
		pair("forearm", "bracer", (2.6, 6.4, -1.6), (5.2, 9, 1.4), "steel", p_scrap("steel"))
		b.bone("shield", "left_forearm", p(-5.4, 8, -0.2))
		box("shield", "lid", (-7.6, 3.6, -4), (-5.6, 11.6, 3.6), "steel", p_scrap("steel"))
		box("shield", "boss", (-8.4, 6.2, -1.2), (-7.6, 9, 1.2), "rust", p_scrap("rust", "steel"))
		b.bone("cleaver", "right_hand", p(3.9, 4, -0.1), (-16, 0, 0))
		box("cleaver", "haft", (3.4, 1.6, -0.7), (4.4, 7.2, 0.5), "cloth", p_wraps("cloth"))
		box("cleaver", "blade", (3.1, -3.6, -3.4), (4.7, 3.6, 0.7), "steel", p_scrap("steel"))
		box("cleaver", "edge", (3.2, -3.8, -3.9), (4.6, 1.4, -3.3), "steel", p_scrap("steel"))
		box("cleaver", "notch", (3.1, -3, 0.7), (4.7, -1.8, 1.4), "rust", p_scrap("rust", "steel"))

	return b, (warrior_anims(b, name) if warrior else imp_anims(b, name))


def imp_anims(b, name):
	a = []

	def A(short, length, loop, keys, hide=("dirt",), **kw):
		a.append(anim(name, short, length, loop, keys, hide=hide, **kw))

	ears = lambda o, y=0: S(LRo("ear", (0, y + o, -o * 0.6), (0, -(y + o), o * 0.6)))  # noqa: E731
	A("idle", 2.0, "loop", [
		(0.0, S({"head": (4, -10, 0), "chest": (0, 0, 0), "jaw": (2, 0, 0), "tail1": (0, 10, 0), "tail2": (0, 8, 0), "tail3": (0, 6, 0)}, ears(0), LR("forearm", (6, 0, 0)), LR("hand", (-10, 0, 0)))),
		(0.5, S({"head": (-6, -2, 3), "chest": (-3, 0, 0), "jaw": (10, 0, 0), "tail1": (0, 0, 0), "tail2": (0, -4, 0), "tail3": (0, -6, 0)}, ears(12), LR("forearm", (10, 0, 0)), LR("hand", (14, 0, 0)))),
		(1.0, S({"head": (6, 10, 0), "chest": (0, 2, 0), "jaw": (2, 0, 0), "tail1": (0, -10, 0), "tail2": (0, -8, 0), "tail3": (0, -6, 0)}, ears(-6), LR("forearm", (4, 0, 0)), LR("hand", (-14, 0, 0)))),
		(1.5, S({"head": (-4, 4, -3), "chest": (-2, 0, 0), "jaw": (8, 0, 0), "tail1": (0, 0, 0), "tail2": (0, 4, 0), "tail3": (0, 6, 0)}, ears(8), LR("forearm", (8, 0, 0)), LR("hand", (10, 0, 0)))),
	])
	tail_walk = lambda amp: {"tail1": (0, amp, 0), "tail2": (0, -amp, 0)}  # noqa: E731
	A("walk", 0.8, "loop", gait(0.8, 30, 46, 26, 0.5, twist=8, forearm=14, base={"chest": (-4, 0, 0), "head": (-4, 0, 0), "tail1": (0, 0, 0)}))
	A("run", 0.46, "loop", [
		(0.0, S({"chest": (-34, 0, 0), "head": (24, 0, 0), "jaw": (14, 0, 0), "root@": (0, -1.0, -1.0), "tail1": (10, 0, 0), "tail2": (6, 0, 0), "tail3": (6, 0, 0)},
			LRo("arm", (70, 0, 4), (-30, 0, -4)), LR("forearm", (8, 0, 0)), LRo("thigh", (-46, 0, 0), (40, 0, 0)), LRo("shin", (-30, 0, 0), (-56, 0, 0)), LRo("foot", (14, 0, 0), (-8, 0, 0)), ears(14))),
		(0.115, S({"chest": (-38, 0, 0), "head": (20, 0, 0), "jaw": (12, 0, 0), "root@": (0, 1.8, -2.0), "tail1": (14, 0, 0), "tail2": (8, 0, 0), "tail3": (8, 0, 0)},
			LRo("arm", (20, 0, 4), (20, 0, -4)), LR("forearm", (8, 0, 0)), LRo("thigh", (0, 0, 0), (0, 0, 0)), LRo("shin", (-20, 0, 0), (-20, 0, 0)), LRo("foot", (8, 0, 0), (8, 0, 0)), ears(18))),
		(0.23, S({"chest": (-34, 0, 0), "head": (24, 0, 0), "jaw": (14, 0, 0), "root@": (0, -1.0, -1.0), "tail1": (10, 0, 0), "tail2": (6, 0, 0), "tail3": (6, 0, 0)},
			LRo("arm", (-30, 0, 4), (70, 0, -4)), LR("forearm", (8, 0, 0)), LRo("thigh", (40, 0, 0), (-46, 0, 0)), LRo("shin", (-56, 0, 0), (-30, 0, 0)), LRo("foot", (-8, 0, 0), (14, 0, 0)), ears(14))),
		(0.345, S({"chest": (-38, 0, 0), "head": (20, 0, 0), "jaw": (12, 0, 0), "root@": (0, 1.8, -2.0), "tail1": (14, 0, 0), "tail2": (8, 0, 0), "tail3": (8, 0, 0)},
			LRo("arm", (20, 0, 4), (20, 0, -4)), LR("forearm", (8, 0, 0)), LRo("thigh", (0, 0, 0), (0, 0, 0)), LRo("shin", (-20, 0, 0), (-20, 0, 0)), LRo("foot", (8, 0, 0), (8, 0, 0)), ears(18))),
	])
	A("attack", 0.62, "once", [
		(0.0, {}),
		(0.16, S({"chest": (14, 0, 0), "head": (-8, 0, 0), "jaw": (30, 0, 0), "root@": (0, 0, 1.0)}, LRo("arm", (-150, 0, 20), (-80, 0, -10)), LR("forearm", (-20, 0, 0)), LR("thigh", (-10, 0, 0)))),
		(0.27, S({"chest": (-26, 0, 0), "head": (14, 0, 0), "jaw": (36, 0, 0), "root@": (0, -0.5, -3.0)}, LRo("arm", (88, 0, 4), (-30, 0, -6)), LR("forearm", (8, 0, 0)), LR("thigh", (16, 0, 0)), LR("shin", (-14, 0, 0)))),
		(0.4, S({"chest": (-18, 0, 0), "head": (8, 0, 0), "jaw": (6, 0, 0), "root@": (0, -0.5, -2.0)}, LRo("arm", (30, 0, 4), (60, 0, -4)), LRo("forearm", (10, 0, 0), (20, 0, 0)), LR("thigh", (14, 0, 0)))),
		(0.5, S({"chest": (-24, 0, 0), "head": (12, 0, 0), "jaw": (30, 0, 0), "root@": (0, -0.5, -3.0)}, LRo("arm", (-20, 0, 4), (86, 0, -4)), LR("forearm", (8, 0, 0)), LR("thigh", (16, 0, 0)))),
	])
	A("burrow", 1.3, "once", hold=True, hide=(), keys=[
		(0.0, {"dirt*": (0.001,) * 3}),
		(0.25, S({"chest": (-18, 0, 0), "head": (-18, 0, 0), "jaw": (20, 0, 0), "root@": (0, 0, 0), "dirt*": (0.5, 0.5, 0.5)}, LR("arm", (-120, 0, 18)), LR("forearm", (-30, 0, 0)), LR("thigh", (12, 0, 0)), LR("shin", (-24, 0, 0)))),
		(0.55, S({"root": (-70, 0, 0), "root@": (0, -3, -4), "chest": (-14, 0, 0), "head": (6, 0, 0), "dirt*": (1.0, 1.0, 1.0)}, LR("arm", (84, 0, 10)), LR("forearm", (-14, 0, 0)), LR("thigh", (28, 0, 0)), LR("shin", (-30, 0, 0)), {"tail1": (-10, 0, 0)})),
		(0.9, S({"root": (-82, 0, 0), "root@": (0, -16, -9), "chest": (-14, 0, 0), "dirt*": (1.0, 1.0, 1.0)}, LR("arm", (110, 0, 10)), LRo("thigh", (-30, 0, 0), (-10, 0, 0)), LRo("shin", (-40, 0, 0), (-14, 0, 0)), {"tail1": (-20, 0, 0)})),
		(1.3, S({"root": (-86, 0, 0), "root@": (0, -26, -12), "dirt*": (0.001,) * 3}, LR("arm", (120, 0, 10)))),
	])
	A("emerge", 1.1, "once", hide=(), keys=[
		(0.0, S({"root": (-86, 0, 0), "root@": (0, -26, -12), "dirt*": (0.001,) * 3}, LR("arm", (120, 0, 10)))),
		(0.3, S({"root": (-78, 0, 0), "root@": (0, -12, -8), "dirt*": (0.8, 0.8, 0.8)}, LR("arm", (150, 0, 24)), {"head": (10, 0, 0)})),
		(0.55, S({"root": (-30, 0, 0), "root@": (0, 3, -3), "chest": (-10, 0, 0), "head": (-14, 0, 0), "jaw": (36, 0, 0), "dirt*": (1.0, 1.0, 1.0)}, LR("arm", (-150, 0, 30)), LR("forearm", (-20, 0, 0)), LR("thigh", (14, 0, 0)), LR("shin", (-28, 0, 0)))),
		(0.8, S({"root": (4, 0, 0), "root@": (0, 0, 0), "chest": (6, 0, 0), "jaw": (20, 0, 0), "dirt*": (0.6, 0.6, 0.6)}, LR("arm", (-60, 0, 36)), LR("thigh", (-8, 0, 0)), LR("shin", (8, 0, 0)), ears(14))),
		(1.1, {"dirt*": (0.001,) * 3}),
	])
	A("flee", 0.42, "loop", [
		(0.0, S({"chest": (-26, 0, 0), "head": (16, 24, 0), "jaw": (30, 0, 0), "root@": (0, -0.4, 0), "tail1": (16, 0, 0), "tail2": (10, 0, 0), "tail3": (10, 0, 0)},
			LRo("arm", (-110, 0, 40), (-30, 0, -40)), LRo("forearm", (-30, 0, 0), (-10, 0, 0)), LRo("thigh", (-52, 0, 0), (44, 0, 0)), LRo("shin", (-26, 0, 0), (-64, 0, 0)), LRo("foot", (14, 0, 0), (-10, 0, 0)), LRo("ear", (0, 40, -30), (0, -40, 30)))),
		(0.105, S({"chest": (-30, 0, 0), "head": (14, 26, 0), "jaw": (28, 0, 0), "root@": (0, 2.0, 0), "tail1": (20, 0, 0), "tail2": (12, 0, 0), "tail3": (12, 0, 0)},
			LRo("arm", (-70, 0, 46), (-70, 0, -46)), LR("forearm", (-18, 0, 0)), LRo("thigh", (0, 0, 0), (0, 0, 0)), LRo("shin", (-30, 0, 0), (-30, 0, 0)), LRo("ear", (0, 44, -34), (0, -44, 34)))),
		(0.21, S({"chest": (-26, 0, 0), "head": (16, 24, 0), "jaw": (30, 0, 0), "root@": (0, -0.4, 0), "tail1": (16, 0, 0), "tail2": (10, 0, 0), "tail3": (10, 0, 0)},
			LRo("arm", (-30, 0, 40), (-110, 0, -40)), LRo("forearm", (-10, 0, 0), (-30, 0, 0)), LRo("thigh", (44, 0, 0), (-52, 0, 0)), LRo("shin", (-64, 0, 0), (-26, 0, 0)), LRo("foot", (-10, 0, 0), (14, 0, 0)), LRo("ear", (0, 40, -30), (0, -40, 30)))),
		(0.315, S({"chest": (-30, 0, 0), "head": (14, 26, 0), "jaw": (28, 0, 0), "root@": (0, 2.0, 0), "tail1": (20, 0, 0), "tail2": (12, 0, 0), "tail3": (12, 0, 0)},
			LRo("arm", (-70, 0, 46), (-70, 0, -46)), LR("forearm", (-18, 0, 0)), LRo("thigh", (0, 0, 0), (0, 0, 0)), LRo("shin", (-30, 0, 0), (-30, 0, 0)), LRo("ear", (0, 44, -34), (0, -44, 34)))),
	])
	return a


def warrior_anims(b, name):
	a = []

	def A(short, length, loop, keys, hide=("dirt",), **kw):
		a.append(anim(name, short, length, loop, keys, hide=hide, **kw))

	grip = S({"cleaver": (-10, 0, 0)})
	A("idle", 2.6, "loop", [
		(0.0, S({"head": (4, -8, 0), "chest": (0, 0, 0), "jaw": (3, 0, 0), "tail1": (0, 8, 0), "tail2": (0, 6, 0), "root@": (0, 0, 0)}, LRo("arm", (4, 0, 2), (-2, 0, 2)), LRo("forearm", (24, 0, 0), (10, 0, 0)), LRo("ear", (0, 0, 0), (0, 0, 0)), grip)),
		(0.65, S({"head": (-4, 0, 2), "chest": (-4, 2, 0), "jaw": (8, 0, 0), "tail1": (0, 0, 0), "tail2": (0, -4, 0), "root@": (0, 0.4, 0)}, LRo("arm", (0, 0, 3), (-4, 0, 3)), LRo("forearm", (30, 0, 0), (14, 0, 0)), LRo("ear", (0, 10, -6), (0, -10, 6)), grip)),
		(1.3, S({"head": (5, 9, 0), "chest": (-1, 0, 0), "jaw": (3, 0, 0), "tail1": (0, -8, 0), "tail2": (0, -6, 0), "root@": (0, 0, 0)}, LRo("arm", (4, 0, 2), (-2, 0, 2)), LRo("forearm", (24, 0, 0), (10, 0, 0)), LRo("ear", (0, 0, 0), (0, 0, 0)), grip)),
		(1.95, S({"head": (-3, 3, -2), "chest": (-4, -2, 0), "jaw": (8, 0, 0), "tail1": (0, 0, 0), "tail2": (0, 4, 0), "root@": (0, 0.4, 0)}, LRo("arm", (0, 0, 3), (-4, 0, 3)), LRo("forearm", (28, 0, 0), (12, 0, 0)), LRo("ear", (0, 8, -5), (0, -8, 5)), grip)),
	])
	A("walk", 1.0, "loop", gait(1.0, 24, 38, 16, 0.7, twist=7, forearm=16, base={"chest": (-6, 0, 0), "head": (-4, 0, 0), "cleaver": (-10, 0, 0), "shield": (0, 0, 0)}))
	A("run", 0.56, "loop", gait(0.56, 40, 60, 30, 1.2, twist=9, forearm=28, foot=12, base={"chest": (-20, 0, 0), "belly": (0, 0, 0), "head": (10, 0, 0), "jaw": (16, 0, 0), "cleaver": (-10, 0, 0)}))
	A("attack", 0.9, "once", [
		(0.0, {}),
		(0.3, S({"chest": (16, 0, 0), "head": (-10, 0, 0), "jaw": (26, 0, 0), "root@": (0, -0.5, 1.0)}, {"right_arm": (170, 0, 10), "right_forearm": (20, 0, 0), "left_arm": (50, 0, -20), "left_forearm": (70, 0, 0)}, LR("thigh", (-8, 0, 0)), LR("shin", (10, 0, 0)))),
		(0.4, S({"chest": (-28, 0, 0), "head": (12, 0, 0), "jaw": (34, 0, 0), "root@": (0, -1.2, -3.0)}, {"right_arm": (60, 0, 4), "right_forearm": (10, 0, 0), "left_arm": (60, 0, -20), "left_forearm": (70, 0, 0)}, LR("thigh", (22, 0, 0)), LR("shin", (-24, 0, 0)))),
		(0.62, S({"chest": (-24, 0, 0), "head": (10, 0, 0), "jaw": (14, 0, 0), "root@": (0, -1.2, -3.0)}, {"right_arm": (56, 0, 4), "right_forearm": (8, 0, 0), "left_arm": (60, 0, -20), "left_forearm": (70, 0, 0)}, LR("thigh", (22, 0, 0)), LR("shin", (-24, 0, 0)))),
	])
	A("rally", 2.0, "once", [
		(0.0, {}),
		(0.4, S({"chest": (14, 0, 0), "head": (-30, 0, 0), "jaw": (44, 0, 0), "root@": (0, 0, 0)}, {"right_arm": (170, 0, 14), "right_forearm": (10, 0, 0), "left_arm": (150, 0, -30), "left_forearm": (-10, 0, 0)},
			LRo("ear", (0, 30, -24), (0, -30, 24)), LR("thigh", (0, 0, 8)))),
		(0.75, S({"chest": (18, 4, 0), "head": (-34, 6, 0), "jaw": (50, 0, 0), "root@": (0, 0.8, 0)}, {"right_arm": (176, 0, 14), "right_forearm": (14, 0, 0), "left_arm": (156, 0, -30), "left_forearm": (-10, 0, 0)},
			LRo("ear", (0, 34, -28), (0, -34, 28)), LR("thigh", (0, 0, 8)), {"tail1": (-16, 0, 0)})),
		(1.1, S({"chest": (14, -4, 0), "head": (-30, -6, 0), "jaw": (46, 0, 0), "root@": (0, 0, 0)}, {"right_arm": (170, 0, 14), "right_forearm": (10, 0, 0), "left_arm": (150, 0, -30), "left_forearm": (-10, 0, 0)},
			LRo("ear", (0, 30, -24), (0, -30, 24)), LR("thigh", (0, 0, 8)))),
		(1.45, S({"chest": (18, 4, 0), "head": (-34, 6, 0), "jaw": (50, 0, 0), "root@": (0, 0.8, 0)}, {"right_arm": (176, 0, 14), "right_forearm": (14, 0, 0), "left_arm": (156, 0, -30), "left_forearm": (-10, 0, 0)},
			LRo("ear", (0, 34, -28), (0, -34, 28)), LR("thigh", (0, 0, 8)))),
	])
	A("emerge", 1.5, "once", hide=(), keys=[
		(0.0, S({"root": (-86, 0, 0), "root@": (0, -42, -18), "dirt*": (0.001,) * 3}, LR("arm", (120, 0, 10)))),
		(0.4, S({"root": (-70, 0, 0), "root@": (0, -22, -12), "dirt*": (0.8, 0.8, 0.8)}, LR("arm", (150, 0, 24)))),
		(0.8, S({"root": (-24, 0, 0), "root@": (0, 6, -5), "chest": (-10, 0, 0), "head": (-16, 0, 0), "jaw": (36, 0, 0), "dirt*": (1.1, 1.1, 1.1)}, {"right_arm": (-160, 0, 20), "left_arm": (-120, 0, -30)}, LR("thigh", (14, 0, 0)), LR("shin", (-28, 0, 0)))),
		(1.1, S({"root": (6, 0, 0), "root@": (0, -1, 0), "chest": (8, 0, 0), "jaw": (22, 0, 0), "dirt*": (0.6, 0.6, 0.6)}, {"right_arm": (-50, 0, 20), "left_arm": (-30, 0, -26)}, LR("thigh", (-10, 0, 0)), LR("shin", (12, 0, 0)))),
		(1.5, {"dirt*": (0.001,) * 3}),
	])
	return a

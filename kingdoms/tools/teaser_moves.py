"""
The teaser's own moves for the film actor (tools/gen_film_actor.py adds them to humanoid_moves.py's; the draugr has no
use for them). Rotations and positions as humanoid_moves.py has them.

The hosts' are poses of the upper body alone, so the legs keep running under them: a spear levelled, a weapon held high
and shaken, the farmer's hoe couched like a pike, a drummer's two strokes, a horn at the mouth, a standard carried in
both fists, a weapon shaken overhead on the march; and a seat in the saddle with a lance. The knight's two are his whole
performance, baked from the drawn film by tools/bake_teaser_knight.py (tools/teaser_knight.json).
"""
import json
import math
import os

from humanoid_moves import anim, v

HERE = os.path.dirname(os.path.abspath(__file__))
# moves that go round, that end held, and that are over when they're done: films/Moves.java lists them the same way
LOOPS = ("charge_level", "charge_level_low", "charge_raise", "host_shake")
HOLDS = ("charge_fork", "drum_right", "drum_left", "horn_blow", "bear_standard", "ride", "ride_leap", "teaser_knight", "teaser_knight_out")


def clip(name, loop, frames):
	"""frames: [(seconds, {bone: x | (x, y, z), "bone@": a position})]."""
	tracks = {}
	for t, pose in frames:
		for bone, val in pose.items():
			channel = "rotation"
			if bone.endswith("@"):
				bone, channel = bone[:-1], "position"
			tracks.setdefault(bone, {}).setdefault(channel, []).append((t, v(val)))
	return anim(name, frames[-1][0], loop, tracks)


def drum(name, right):
	"""One stroke: both sticks up, this hand's down on the skin a tenth of a second in, and up again."""
	def arms(down_right, down_left):
		return {"right_arm": (132 - 70 * down_right, -14, 10), "right_forearm": 46 - 22 * down_right,
				"left_arm": (132 - 70 * down_left, 14, -10), "left_forearm": 46 - 22 * down_left, "waist": 6}
	a, b = (1.0, 0.0) if right else (0.0, 1.0)
	return clip(name, "hold", [(0, arms(0, 0)), (0.06, arms(0.45 * a, 0.45 * b)), (0.1, arms(a, b)), (0.16, arms(0.6 * a, 0.6 * b)), (0.3, arms(0, 0)),
							   (0.4, arms(0, 0))])


def ride(name, lean):
	"""In the saddle: the thighs out and forward, the shins down, the reins in the left fist, the lance couched under the right arm."""
	return clip(name, "hold", [(t, {"right_leg": (62, -26, 8), "left_leg": (62, 26, -8), "right_shin": -72, "left_shin": -72, "waist": -lean,
									 "body": -lean * 0.5, "head": lean * 1.2, "left_arm": (38, 16, -4), "left_forearm": 48, "right_arm": (-6, 0, 10),
									 "right_forearm": 84, "right_hand": -84 - 6 + 11 + lean * 1.5, "root@": (0, 0, 0)}) for t in (0, 0.5)])


def knight():
	with open(os.path.join(HERE, "teaser_knight.json"), encoding="utf-8") as f:
		data = json.load(f)
	out = []
	for name, bones in data["clips"].items():
		tracks = {bone: {ch: [(k[0], tuple(k[1:])) for k in keys] for ch, keys in chans.items()} for bone, chans in bones.items()}
		length = max(keys[-1][0] for chans in tracks.values() for keys in chans.values())
		# (sampled densely and thinned to what a straight line between keys still follows: read straight, not curved)
		out.append(dict(anim(name, length, "hold", tracks), lerp="linear"))
	return out, data["sheath"]


def moves():
	out = []
	# a spear levelled at the run: the arm low, the fist turned so the point leads, the shoulders set behind it
	# (the fist is turned against the lean of the run he is in, so the point stays level: one for the run, one for the low sprint)
	for name, fist in (("charge_level", (-47.8, 14.3, -3.2)), ("charge_level_low", (-30.9, 11.7, -0.8))):
		out.append(clip(name, "loop", [(t, {"right_arm": (-8 + 3 * s, -6, 4), "right_forearm": 78, "right_hand": (fist[0] - 4 * s, fist[1], fist[2]),
											"waist": (-12, -14, 0)}) for t, s in ((0, 0), (0.35, 1), (0.7, 0), (1.05, -1), (1.4, 0))]))
	# a weapon held high and shaken as he comes
	out.append(clip("charge_raise", "loop", [(1.3 * i / 8, {"right_arm": (158 + 10 * math.sin(a), 0, 8 + 8 * math.sin(3 * a)),
															"right_forearm": 24 + 14 * math.sin(2 * a), "left_arm": (48, 18, -6), "left_forearm": 62})
											 for i, a in ((i, 2 * math.pi * i / 8) for i in range(9))]))
	# the farmer: his hoe couched in both fists, his head down behind it
	fork = {"right_arm": (20, -10, 0), "right_forearm": 62, "right_hand": (-61.9, -9.9, 3.6), "left_arm": (42, 24, 0), "left_forearm": 38,
			"waist": (-9, 10, 0), "body": -4, "head": (17, -8, 0)}
	out.append(clip("charge_fork", "hold", [(0, fork), (0.4, fork)]))
	out.append(drum("drum_right", True))
	out.append(drum("drum_left", False))
	horn = {"right_arm": (96.8, 21, -13.7), "right_forearm": 0, "right_hand": (30, 60, 0), "waist": 12, "head": 20}
	out.append(clip("horn_blow", "hold", [(0, horn), (0.4, horn)]))
	bear = {"right_arm": 62, "right_forearm": 62, "left_arm": (70, 34, 0), "left_forearm": 40}
	out.append(clip("bear_standard", "hold", [(0, bear), (0.4, bear)]))
	out.append(clip("host_shake", "loop", [(1.2566 * i / 8, {"right_arm": 140 + 10 * math.sin(2 * math.pi * i / 8), "right_forearm": 26}) for i in range(9)]))
	out.append(ride("ride", 12.0))
	out.append(ride("ride_leap", 20.0))
	baked, _ = knight()
	return out + baked


def sheath():
	"""Where a sheathed sword sits on the hip: {origin, rotation} of the bone that carries it, under the waist."""
	return knight()[1]

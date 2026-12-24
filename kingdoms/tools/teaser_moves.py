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
LOOPS = ("charge_level", "charge_level_low", "charge_raise", "host_shake", "town_hoe", "town_talk", "town_sell", "town_hammer", "town_cheer",
		 "town_clap", "town_dance", "town_caper")
HOLDS = ("charge_fork", "drum_right", "drum_left", "horn_blow", "bear_standard", "ride", "ride_leap", "teaser_knight", "teaser_knight_out", "town_sit",
		 "town_sit_hand", "town_sit_slip", "town_bow", "town_read", "town_lead", "town_carry", "town_look_up", "town_chained", "town_leap", "town_tame")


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
	return out + town() + baked


def wave(length, steps, pose):
	"""A loop: pose(a) at steps + 1 moments round the circle (a from 0 to 2 pi)."""
	return [(length * i / steps, pose(2 * math.pi * i / steps)) for i in range(steps + 1)]


def town():
	"""
	The city's people (the teaser's Kingdoms part). Most are the upper body's alone, so a man talks, sells or carries
	standing or walking; the seats, the bow, the chains, the fool's caper and his leap are the whole body's.
	"""
	sin = math.sin
	out = []
	# a hoe swung up in both fists and chopped into the row, the back bent to it
	out.append(clip("town_hoe", "loop", [
		(0, {"right_arm": (40, -8, 0), "right_forearm": 30, "left_arm": (32, 18, 0), "left_forearm": 36, "waist": -28, "body": -10, "head": 8}),
		(0.35, {"right_arm": (58, -8, 0), "right_forearm": 44, "left_arm": (50, 18, 0), "left_forearm": 50, "waist": -18, "body": -6, "head": 4}),
		(0.75, {"right_arm": (104, -8, 0), "right_forearm": 42, "left_arm": (88, 18, 0), "left_forearm": 52, "waist": -4, "body": 0, "head": -4}),
		(0.95, {"right_arm": (70, -8, 0), "right_forearm": 30, "left_arm": (60, 18, 0), "left_forearm": 38, "waist": -20, "body": -8, "head": 4}),
		(1.1, {"right_arm": (38, -8, 0), "right_forearm": 28, "left_arm": (30, 18, 0), "left_forearm": 34, "waist": -30, "body": -10, "head": 8}),
		(1.4, {"right_arm": (40, -8, 0), "right_forearm": 30, "left_arm": (32, 18, 0), "left_forearm": 36, "waist": -28, "body": -10, "head": 8})]))
	# talking: a hand that says it too, a nod now and then
	out.append(clip("town_talk", "loop", wave(2.4, 8, lambda a: {
		"right_arm": (34 + 12 * sin(a), 0, 8 + 4 * sin(2 * a)), "right_forearm": 62 + 18 * sin(2 * a + 0.6), "left_arm": (10, 0, -6),
		"left_forearm": 24 + 6 * sin(a), "head": (-3 + 4 * sin(2 * a), 6 * sin(a), 0), "body": (0, 4 * sin(a), 0)})))
	# selling: his goods held out to whoever passes, weighed in the hand
	out.append(clip("town_sell", "loop", wave(3.0, 8, lambda a: {
		"right_arm": (62 + 8 * sin(a), -10 + 8 * sin(a / 1.0), 6), "right_forearm": 30 + 10 * sin(2 * a), "left_arm": (26, 0, -4), "left_forearm": 78,
		"waist": -5 + 2 * sin(a), "head": (-2, 10 * sin(a), 0)})))
	# a hammer brought down on the work his other hand holds
	out.append(clip("town_hammer", "loop", [
		(0, {"right_arm": (48, 0, 6), "right_forearm": 34, "left_arm": (40, 6, -6), "left_forearm": 58, "waist": -16, "head": -6}),
		(0.3, {"right_arm": (122, 0, 8), "right_forearm": 64, "left_arm": (40, 6, -6), "left_forearm": 58, "waist": -8, "head": -2}),
		(0.44, {"right_arm": (44, 0, 6), "right_forearm": 30, "left_arm": (40, 6, -6), "left_forearm": 58, "waist": -17, "head": -6}),
		(0.52, {"right_arm": (52, 0, 6), "right_forearm": 38, "left_arm": (40, 6, -6), "left_forearm": 58, "waist": -15, "head": -6}),
		(0.8, {"right_arm": (48, 0, 6), "right_forearm": 34, "left_arm": (40, 6, -6), "left_forearm": 58, "waist": -16, "head": -6})]))
	# both fists in the air
	out.append(clip("town_cheer", "loop", wave(0.9, 6, lambda a: {
		"right_arm": (152 + 10 * sin(a), 0, 14), "right_forearm": 22 + 12 * sin(a), "left_arm": (150 + 10 * sin(a + 0.8), 0, -14),
		"left_forearm": 22 + 12 * sin(a + 0.8), "head": 10, "body": 3})))
	# clapping in time
	out.append(clip("town_clap", "loop", wave(0.5, 4, lambda a: {
		"right_arm": (62, -20 - 10 * sin(a), 0), "right_forearm": 62, "left_arm": (62, 20 + 10 * sin(a), 0), "left_forearm": 62,
		"head": (2, 0, 3 * sin(a))})))
	# round the fire: the arms out to the neighbours on either hand, the shoulders swung with the step
	out.append(clip("town_dance", "loop", wave(1.0, 8, lambda a: {
		"right_arm": (14, 0, 72 + 10 * sin(2 * a)), "right_forearm": 26, "left_arm": (14, 0, -72 - 10 * sin(2 * a)), "left_forearm": 26,
		"waist": (0, 10 * sin(a), 3 * sin(a)), "head": (4, -8 * sin(a), 0)})))
	# the fool: a knee up and the other, the arms thrown about, the head on one side and then the other
	out.append(clip("town_caper", "loop", wave(0.8, 8, lambda a: {
		"right_leg": (36 + 36 * sin(a), 0, 0), "right_shin": -40 - 40 * sin(a), "left_leg": (36 - 36 * sin(a), 0, 0), "left_shin": -40 + 40 * sin(a),
		"right_arm": (70 - 70 * sin(a), 0, 30), "right_forearm": 40, "left_arm": (70 + 70 * sin(a), 0, -30), "left_forearm": 40,
		"waist": (-4, 0, 8 * sin(a)), "head": (0, 0, 14 * sin(a)), "root@": (0, 1.2 + 1.2 * sin(2 * a - 1.2), 0)})))
	# sat: the thighs forward on the seat, the shins down, the hands on the knees
	sat = {"right_leg": (86, -7, 2), "left_leg": (86, 7, -2), "right_shin": -86, "left_shin": -86, "root@": (0, -5, 0), "left_arm": (34, 0, -6),
		   "left_forearm": 46, "waist": 4}
	out.append(clip("town_sit", "hold", [(t, dict(sat, right_arm=(34, 0, 6), right_forearm=46)) for t in (0, 0.4)]))
	# sat, a hand lifted: he has heard enough, or grants it
	out.append(clip("town_sit_hand", "hold", [
		(0, dict(sat, right_arm=(34, 0, 6), right_forearm=46)), (0.5, dict(sat, right_arm=(74, 0, 16), right_forearm=72, head=(2, -4, 0))),
		(0.9, dict(sat, right_arm=(72, 0, 16), right_forearm=70, head=(2, -4, 0)))]))
	# sat, and something under his face gives: a shiver through the head, then it hangs to one side
	still = dict(sat, right_arm=(34, 0, 6), right_forearm=46)
	out.append(clip("town_sit_slip", "hold", [
		(0, dict(still, head=(0, 0, 0))), (0.1, dict(still, head=(0, 0, 3))), (0.2, dict(still, head=(0, 0, -3))), (0.3, dict(still, head=(0, 0, 3))),
		(0.45, dict(still, head=(0, 0, -2))), (1.05, dict(still, head=(-4, 0, 15))), (1.7, dict(still, head=(-4, 0, 15)))]))
	# a bow from the waist, a hand to the breast
	out.append(clip("town_bow", "hold", [
		(0, {"waist": 0, "body": 0, "head": 0, "right_arm": 0, "right_forearm": 0, "left_arm": 0}),
		(0.45, {"waist": -34, "body": -18, "head": -16, "right_arm": (34, -22, 0), "right_forearm": 96, "left_arm": (-16, 0, -8)}),
		(0.8, {"waist": -32, "body": -17, "head": -15, "right_arm": (34, -22, 0), "right_forearm": 96, "left_arm": (-16, 0, -8)})]))
	# a book or a roll held open in both hands and read from
	read = {"right_arm": (26, -8, 0), "right_forearm": 52, "left_arm": (26, 8, 0), "left_forearm": 52, "head": -16}
	out.append(clip("town_read", "hold", [(0, read), (0.4, read)]))
	# a beast led: the arm back to its halter
	lead = {"right_arm": (-30, 0, 12), "right_forearm": 12, "body": (0, 6, 0)}
	out.append(clip("town_lead", "hold", [(0, lead), (0.4, lead)]))
	# a sack or a crate carried before him in both arms
	carry = {"right_arm": (44, -10, 0), "right_forearm": 72, "left_arm": (44, 10, 0), "left_forearm": 72, "waist": 4}
	out.append(clip("town_carry", "hold", [(0, carry), (0.4, carry)]))
	# he looks up from his row: the hoe grounded at his side like a staff, his sleeve across his brow, then his head round to the gate
	staff = {"right_arm": (4, 0, 14), "right_forearm": 16, "right_hand": 30, "left_forearm": 0}
	out.append(clip("town_look_up", "hold", [
		(0, dict(staff, left_arm=(0, 0, 0), waist=-5, head=(-3, 0, 0))),
		(0.3, dict(staff, left_arm=(40, 8, 0), left_forearm=40, waist=-4, head=(-2, 2, 0))),
		(0.65, dict(staff, left_arm=(122, 24, 0), left_forearm=92, waist=-3, head=(0, 8, 0))),
		(0.95, dict(staff, left_arm=(118, 14, 0), left_forearm=96, waist=-2, head=(1, 12, 0))),
		(1.3, dict(staff, left_arm=(50, 6, 0), left_forearm=40, waist=-2, head=(2, 20, 0))),
		(1.7, dict(staff, left_arm=(0, 0, 0), left_forearm=0, waist=-1, head=(2, 24, 0))),
		(2.1, dict(staff, left_arm=(0, 0, 0), left_forearm=0, waist=-1, head=(2, 24, 0)))]))
	# on his knees, hung from the wall by both wrists, the head down
	chained = {"right_leg": 50, "right_shin": -140, "left_leg": 50, "left_shin": -140, "root@": (0, -6, 0), "right_arm": (8, 0, 128), "right_forearm": 10,
			   "left_arm": (8, 0, -128), "left_forearm": 10, "waist": -12, "body": -6, "head": -30}
	# (he hangs, then lifts his head to whoever has come, and looks them over)
	out.append(clip("town_chained", "hold", [(0, chained), (0.35, chained), (0.9, dict(chained, head=(4, 0, 0), waist=-9)),
		(1.2, dict(chained, head=(4, 0, 0), waist=-9)), (1.8, dict(chained, head=(4, 10, 0), waist=-9)), (5.2, dict(chained, head=(2, 10, 0), waist=-10))]))
	# the fool's leap at whoever watches: flung up and out, the arms wide, the knees tucked
	out.append(clip("town_leap", "hold", [
		(0, {"right_leg": 30, "right_shin": -70, "left_leg": 30, "left_shin": -70, "right_arm": (-30, 0, 16), "left_arm": (-30, 0, -16), "waist": -16, "head": 10}),
		(0.18, {"right_leg": 66, "right_shin": -104, "left_leg": 40, "left_shin": -96, "right_arm": (150, 0, 44), "right_forearm": 14,
				"left_arm": (150, 0, -44), "left_forearm": 14, "waist": -10, "head": 18}),
		(0.5, {"right_leg": 70, "right_shin": -108, "left_leg": 44, "left_shin": -100, "right_arm": (154, 0, 48), "right_forearm": 12,
			   "left_arm": (154, 0, -48), "left_forearm": 12, "waist": -8, "head": 20})]))
	# a hand held out to a beast, low and open
	tame = {"right_arm": (58, 0, 8), "right_forearm": 20, "head": 8, "left_arm": (6, 0, -8)}
	out.append(clip("town_tame", "hold", [(0, {"right_arm": 0, "right_forearm": 0, "head": 0, "left_arm": 0}), (0.7, tame), (1.1, tame)]))
	return out


def sheath():
	"""Where a sheathed sword sits on the hip: {origin, rotation} of the bone that carries it, under the waist."""
	return knight()[1]

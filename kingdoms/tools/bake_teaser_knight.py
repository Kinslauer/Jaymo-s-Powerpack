"""
The teaser's knight, carried over from the drawn film to the game's film actor bone for bone.

The drawn film (its source is not in this repository: pass its `src` folder, which needs the client jar's assets beside
it as its own build.sh lays them out) poses the pack's own film actor rig, so a pose there is a pose here. This samples
the knight's whole performance on the frozen field (he slows out of the charge, looks about, lifts his helm off behind
his shield, sheathes his sword, passes the helm to his sword hand and lets the shield fall; then, in the ending, walks
out past the last of them with his open hand held out) and writes:

  tools/teaser_knight.json   the two clips' keyframes (tools/teaser_moves.py makes animations of them), and where the
                             "sheath" bone rests on the hip (tools/gen_film_actor.py)
  .../client/films/TeaserKnight.java   where he stands and which way he faces on every tick, and the shield's fall

Usage: python3 kingdoms/tools/bake_teaser_knight.py /path/to/teaser/src
"""
import json
import math
import os
import sys

import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = sys.argv[1] if len(sys.argv) > 1 else "/root/video/teaser/src"
sys.path.insert(0, SRC)
os.chdir(SRC)
import opening as op  # noqa: E402
import ents  # noqa: E402

RIG = op.RIG
I = RIG.index
BODY = ["right_leg", "right_shin", "left_leg", "left_shin", "waist", "body", "head", "right_arm", "right_forearm", "left_arm",
		"left_forearm", "left_hand", "cape_0", "cape_1", "cape_2", "cape_3"]
GRIP = np.array([6.0, 13.5, -0.5]) / 16.0
TICK = 0.05


def full(m):
	return np.concatenate([m, [[0, 0, 0, 1]]])


def angles(r):
	"""Rz Ry Rx (the rig's order), degrees."""
	u, _, v = np.linalg.svd(r)
	r = u @ v
	return np.degrees([math.atan2(r[2, 1], r[2, 2]), -math.asin(max(-1.0, min(1.0, r[2, 0]))), math.atan2(r[1, 0], r[0, 0])])


def sample(him, t):
	"""One instant: every baked bone's {rotation, position}, where he stands, the way he faces."""
	e = him(t)
	pose, world = e["pose"], e["M"]
	out = {}
	for b in BODY:
		out[b] = (np.degrees(pose[I[b], :3]), None)
	# the root: its own bob, and the lean of his whole body as he runs (about his middle in the drawn film)
	s = e.get("scale", 1.0)
	base = np.concatenate([ents.turn(e["yaw"]) * s, np.array(e["at"], float)[:, None]], 1)
	local = np.linalg.inv(full(base)) @ full(world[I["root"]])
	out["root"] = (angles(local[:3, :3]), local[:3, 3] * 16.0)
	# the sword hand: wherever the sword has to be (in his fist, then led down to the scabbard and home)
	local = np.linalg.inv(full(world[I["right_forearm"]])) @ full(e["sword"])
	pivot = RIG.pivot[I["right_hand"]]
	out["right_hand"] = (angles(local[:3, :3]), (local @ np.append(GRIP, 1))[:3] * 16.0 - pivot)
	# the helm: on his head, then in the hand that has it
	local = np.linalg.inv(full(world[I["root"]])) @ full(e["helm"])
	out["prop"] = (angles(local[:3, :3]), local[:3, 3] * 16.0)
	# where a sheathed sword sits on the hip (the same from the moment it is home)
	local = np.linalg.inv(full(world[I["waist"]])) @ full(e["sword"])
	sheath = (angles(local[:3, :3]), (local @ np.append(GRIP, 1))[:3] * 16.0)
	shield = e["shield"]
	return out, e["at"], e["yaw"], sheath, shield, s


def check(him, t):
	"""The baked sword hand, solved again by the rig, is where the drawn sword was."""
	e = him(t)
	bones, _, _, _, _, _ = sample(him, t)
	pose = e["pose"].copy()
	rot, pos = bones["right_hand"]
	pose[I["right_hand"], :3] = np.radians(rot)
	pose[I["right_hand"], 3:] = pos
	e2 = dict(e, pose=pose)
	ents.place(e2)
	got, want = e2["M"][I["right_hand"]], e["sword"]
	return float(np.abs(got @ np.append(GRIP, 1) - want @ np.append(GRIP, 1)).max()), float(np.abs(got[:, :3] - want[:, :3]).max())


def clip(him, times):
	tracks = {}
	for t in times:
		bones, _, _, _, _, _ = sample(him, t)
		for b, (rot, pos) in bones.items():
			tr = tracks.setdefault(b, {"rotation": [], "position": []})
			tr["rotation"].append(rot)
			if pos is not None:
				tr["position"].append(pos)
	out = {}
	for b, tr in tracks.items():
		out[b] = {}
		# (no turn of more than half a circle between one sample and the next)
		rot = np.degrees(np.unwrap(np.radians(np.array(tr["rotation"])), axis=0))
		rows = {"rotation": rot}
		if tr["position"]:
			rows["position"] = np.array(tr["position"])
		for ch, a in rows.items():
			jump = float(np.abs(np.diff(a, axis=0)).max()) if len(a) > 1 else 0.0
			if ch == "rotation" and jump > 60.0:
				print("  warning: %s turns %.0f degrees between samples" % (b, jump))
			keys = [(times[i] - times[0], a[i]) for i in thin(times, a, 0.35 if ch == "rotation" else 0.04)]
			out[b][ch] = [[round(float(t), 3)] + [round(float(x), 2) for x in v] for t, v in keys]
	return out


def thin(times, a, most):
	"""The samples to keep so that a straight line from each to the next is never further than `most` from one left out."""
	keep = [0, len(a) - 1]
	todo = [(0, len(a) - 1)]
	while todo:
		i, j = todo.pop()
		if j - i < 2:
			continue
		u = (np.array(times[i + 1:j]) - times[i]) / (times[j] - times[i])
		off = np.abs(a[i + 1:j] - (a[i] + (a[j] - a[i]) * u[:, None])).max(axis=1)
		k = int(off.argmax())
		if off[k] > most:
			keep.append(i + 1 + k)
			todo += [(i, i + 1 + k), (i + 1 + k, j)]
	return sorted(keep)


def path(him, t0, ticks):
	rows = []
	for k in range(ticks + 1):
		e = him(t0 + k * TICK)
		rows.append((e["at"][0], e["at"][2], e["yaw"]))
	return rows


def java(name, rows, per=8):
	flat = ["%sF" % (("%.3f" % v).rstrip("0").rstrip(".") or "0") for row in rows for v in row]
	wide = per * len(rows[0])
	lines = ["\t\t" + ", ".join(flat[i:i + wide]) for i in range(0, len(flat), wide)]
	return "\tstatic final float[] %s = {\n%s};\n" % (name, ",\n".join(lines))


def main():
	op.build()
	stop = op.STOP
	start, end = stop - 0.6, op.END
	times = [float(t) for t in np.arange(start, end + 1e-6, 0.05)]
	print("opening: %d samples from %.2f to %.2f" % (len(times), times[0], times[-1]))
	print("  sword hand check (blocks, axes):", [tuple(round(x, 5) for x in check(op.him, t)) for t in (stop + 1, op.OUT + 0.6, op.HOME_ + 0.5)])
	data = {"start_tick": int(round(start * 20)), "clips": {"teaser_knight": clip(op.him, times)}}
	_, _, _, sheath, _, _ = sample(op.him, op.HOME_ + 1.0)
	data["sheath"] = {"origin": [round(float(x), 3) for x in sheath[1]], "rotation": [round(float(x), 2) for x in sheath[0]]}
	first = int(round(start * 20))
	walk = path(op.him, first * TICK, int(round(end * 20)) - first)
	# his shield: its middle and its axes on each tick, strapped to his forearm and then let go, until it lies still
	drop, c = int(math.ceil(op.DROP * 20)), np.array([-9.7, 17.5, -2.0]) / 16.0
	fall = []
	for k in range(first, int(round((op.LAND + 0.7) * 20)) + 1):
		e = op.him(k * TICK)
		m, s = e["shield"], e.get("scale", 1.0)
		mid = m @ np.append(c, 1)
		r = m[:, :3] / s
		u, _, v = np.linalg.svd(r)
		r = u @ v
		# as a quaternion (x, y, z, w)
		w = math.sqrt(max(0.0, 1 + r[0, 0] + r[1, 1] + r[2, 2])) / 2
		if w > 1e-6:
			q = ((r[2, 1] - r[1, 2]) / (4 * w), (r[0, 2] - r[2, 0]) / (4 * w), (r[1, 0] - r[0, 1]) / (4 * w), w)
		else:
			x = math.sqrt(max(0.0, 1 + r[0, 0] - r[1, 1] - r[2, 2])) / 2
			q = (x, (r[0, 1] + r[1, 0]) / (4 * x), (r[0, 2] + r[2, 0]) / (4 * x), 0.0)
		fall.append((mid[0], mid[1] - float(op.G.ground(mid[0], mid[2])), mid[2], *q))
	# the ending: the same man, on his way out
	import ending as en
	en.ready()
	etimes = [float(t) for t in np.arange(0.0, en.CUT + 0.25, 0.05)]
	print("ending: %d samples" % len(etimes))
	data["clips"]["teaser_knight_out"] = clip(en.him, etimes)
	out = path(en.him, 0.0, int(round((en.CUT + 0.2) * 20)))
	with open(os.path.join(HERE, "teaser_knight.json"), "w", encoding="utf-8", newline="\n") as f:
		json.dump(data, f, separators=(",", ":"))
	text = ("package com.jaymoskingdoms.client.films;\n\n/**\n * The teaser's knight: where he stands and which way he faces on each tick ({ahead, aside, the way he faces in radians,\n"
			" * 0 along the stage), while his baked performance plays; and his shield, on his arm and falling. Written by tools/bake_teaser_knight.py\n"
			" * from the drawn film: not edited by hand.\n */\nfinal class TeaserKnight {\n"
			"\t/** The film's tick {@link #WALK} starts on (his clip \"teaser_knight\" starts with it). */\n\tstatic final int FROM = %d;\n"
			"\t/** The tick his shield leaves his arm. {@link #SHIELD} has it on every tick from {@link #FROM}: {ahead, up over the ground, aside, and how it is turned (x, y, z, w)}. */\n"
			"\tstatic final int DROP = %d;\n" % (first, drop))
	text += java("WALK", walk) + java("OUT", out) + java("SHIELD", fall, 2) + "\n\tprivate TeaserKnight() {\n\t}\n}\n"
	dest = os.path.join(HERE, "..", "src", "client", "java", "com", "jaymoskingdoms", "client", "films", "TeaserKnight.java")
	with open(dest, "w", encoding="utf-8", newline="\n") as f:
		f.write(text)
	print("wrote teaser_knight.json (%d KB) and TeaserKnight.java" % (os.path.getsize(os.path.join(HERE, "teaser_knight.json")) // 1024))
	print("sheath:", data["sheath"], " beats (ticks): OFF %d FREE %d OUT %d HOME %d PASS %d DROP %d LAND %d"
		  % tuple(int(round(x * 20)) for x in (op.OFF, op.FREE, op.OUT, op.HOME_, op.PASS, op.DROP, op.LAND)))


if __name__ == "__main__":
	main()

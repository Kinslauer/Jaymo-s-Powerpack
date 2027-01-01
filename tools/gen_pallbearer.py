"""The Pallbearer, the Reef King's giant: its boxes, its skin and its glow, all our own.

python3 tools/gen_pallbearer.py                 writes PallParts.java and the two pictures
python3 tools/gen_pallbearer.py --views DIR POSE  draws a stance from the six sides tools/model_qa wants (front, 45_deg, side, back,
                                                high_132, low_-32), posed by the game's own PallBody (needs JDK 25 and joml on the class path: JOML)

Each box is (bone, x, y, z, w, h, d, stuff): in its bone's own space, x to its left, y up, z forward, in the model's units.
"""
import math
import os
import random
import subprocess
import sys

import numpy as np
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ART = os.path.join(ROOT, "src/main/resources/assets/jaymospowers/textures/entity")
JAVA = os.path.join(ROOT, "src/main/java/com/jaymospowers/power/web/pall")
SIZE = 512
PELVIS, CHEST, HEAD, CLOAK, THIGH, SHIN, FOOT, ARM, FOREARM, HAND = 0, 1, 2, 3, 4, 6, 8, 10, 12, 14
PAIRED = (THIGH, SHIN, FOOT, ARM, FOREARM, HAND)

# what's under the black is pale and long dead; the black lies over it in plates
BOXES = [
	(PELVIS, -14, -8, -8, 28, 17, 16, "flesh"),
	(PELVIS, -8, -18, 6, 16, 22, 5, "plate"),
	(PELVIS, -19, -10, -9, 7, 15, 18, "plate"),
	(PELVIS, 12, -10, -9, 7, 15, 18, "plate"),
	(PELVIS, -10, -16, -12, 20, 20, 5, "plate"),
	(CHEST, -10, -2, -6, 20, 17, 13, "belly"),
	(CHEST, -20, 12, -11, 40, 27, 22, "ribs"),
	(CHEST, 2, 15, 9, 19, 21, 5, "plate"),
	(CHEST, -21, 15, 9, 19, 21, 5, "plate"),
	(CHEST, -22, 14, -14, 44, 25, 5, "plate"),
	(CHEST, -14, 36, -10, 28, 8, 20, "plate"),
	(CHEST, -3, 30, -22, 6, 12, 10, "spike"),
	(CHEST, -3, 16, -20, 6, 9, 8, "spike"),
	(HEAD, -4, -6, -5, 8, 10, 9, "flesh"),
	(HEAD, -5, 1, -4, 10, 15, 10, "face"),
	(HEAD, -6, 7, -7, 12, 11, 11, "plate"),
	(HEAD, -8, -3, -8, 4, 15, 12, "plate"),
	(HEAD, 4, -3, -8, 4, 15, 12, "plate"),
	(CLOAK, -20, -66, -1, 9, 68, 2, "drape"),
	(CLOAK, -10, -84, -2, 10, 86, 2, "drape"),
	(CLOAK, 1, -78, -1, 9, 80, 2, "drape"),
	(CLOAK, 11, -60, -2, 9, 62, 2, "drape"),
	(THIGH, -7, -34, -7, 14, 38, 14, "flesh"),
	(THIGH, -9, -28, -4, 18, 24, 13, "plate"),
	(SHIN, -6, -34, -6, 12, 34, 12, "flesh"),
	(SHIN, -7, -6, -7, 14, 11, 14, "raw"),
	(SHIN, -8, -30, -1, 16, 23, 10, "plate"),
	(SHIN, -7, -26, -10, 14, 17, 6, "plate"),
	(FOOT, -7, -3, -7, 14, 7, 14, "raw"),
	(FOOT, -8, -8, -10, 16, 7, 27, "plate"),
	(FOOT, -8, -8, 17, 4, 5, 7, "spike"),
	(FOOT, -2, -8, 17, 4, 5, 9, "spike"),
	(FOOT, 4, -8, 17, 4, 5, 7, "spike"),
	(ARM, -5, -32, -5, 10, 34, 10, "flesh"),
	(ARM, -9, -11, -10, 18, 18, 20, "plate"),
	(ARM, -7, 7, -7, 14, 5, 14, "plate"),
	(FOREARM, -5, -32, -5, 10, 34, 10, "flesh"),
	(FOREARM, -7, -30, -7, 14, 23, 14, "plate"),
	(FOREARM, -3, -4, -12, 6, 8, 8, "spike"),
	(HAND, -6, -11, -5, 12, 12, 10, "flesh"),
	(HAND, -6, -23, -4, 3, 13, 4, "spike"),
	(HAND, -2, -25, -4, 4, 15, 4, "spike"),
	(HAND, 3, -23, -4, 3, 13, 4, "spike"),
	(HAND, -3, -17, 3, 4, 10, 4, "spike"),
]


def pack():
	"""Where each box's net goes on the sheet: tallest first, along shelves."""
	spots, order = {}, sorted(range(len(BOXES)), key=lambda i: -(BOXES[i][5] + BOXES[i][6]))
	x = y = tall = 0
	for i in order:
		w, h, d = BOXES[i][4:7]
		wide, high = 2 * (w + d), h + d
		if x + wide > SIZE:
			x, y, tall = 0, y + tall, 0
		spots[i] = (x, y)
		x, tall = x + wide, max(tall, high)
	assert y + tall <= SIZE, y + tall
	return spots


def faces(u, v, w, h, d):
	"""The game's own net: each side's corner and size, and how lit it is from above."""
	return {"top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d), "right": (u, v + d, d, h), "front": (u + d, v + d, w, h),
		"left": (u + d + w, v + d, d, h), "back": (u + 2 * d + w, v + d, w, h)}


SHADE = {"top": 1.18, "front": 1.0, "left": 0.9, "right": 0.9, "back": 0.86, "bottom": 0.66}
BASE = {"plate": (34, 29, 42), "spike": (27, 23, 34), "flesh": (62, 54, 66), "belly": (54, 44, 56), "ribs": (58, 48, 60), "raw": (74, 22, 30), "face": (96, 90, 98), "drape": (20, 17, 25)}


def vein(rng, glow, box, x, y, angle, length, bright):
	"""One crooked thread of red within {@code box}, forking as it goes."""
	fx, fy, fw, fh = box
	while length > 0:
		ix, iy = int(x), int(y)
		if not (0 <= ix < fw and 0 <= iy < fh):
			return
		at = (fy + iy, fx + ix)
		glow[at] = np.maximum(glow[at], bright)
		angle += rng.uniform(-0.5, 0.5)
		x, y, length = x + math.cos(angle), y + math.sin(angle), length - 1
		if rng.random() < 0.1 and length > 5:
			vein(rng, glow, box, x, y, angle + rng.choice((-1.0, 1.0)), length * 0.55, bright * 0.8)


def paint():
	rng = random.Random(41)
	skin = np.zeros((SIZE, SIZE, 4), np.float32)
	glow = np.zeros((SIZE, SIZE), np.float32)
	for i, (u, v) in pack().items():
		bone, _, _, _, w, h, d, stuff = BOXES[i]
		for side, box in faces(u, v, w, h, d).items():
			fx, fy, fw, fh = box
			base = np.array(BASE[stuff], np.float32) * SHADE[side]
			for y in range(fh):
				for x in range(fw):
					c = base * (1.0 + rng.choice((-0.10, -0.04, 0.0, 0.0, 0.05)))
					edge = min(x, y, fw - 1 - x, fh - 1 - y)
					if stuff in ("plate", "spike"):
						# a lit rim above and to the left, a dark one below and to the right, and a seam across the big ones
						if y == 0 or x == 0:
							c = c * 1.55 + 7
						elif y == fh - 1 or x == fw - 1:
							c = c * 0.5
						elif edge == 1 and y <= 1:
							c = c * 1.2
						if fh >= 16 and side in ("front", "back", "left", "right") and (y - fh // 2) in (0, 1):
							c = c * (0.55 if y == fh // 2 else 1.35)
					elif stuff in ("flesh", "belly", "ribs"):
						# sinew: long darker strands, and ribs across the chest
						if (x * 5 + y // 7) % 4 == 0:
							c = c * 0.82
						if stuff == "ribs" and side in ("front", "left", "right", "back") and y % 5 in (3, 4):
							c = c * 0.6
						if y > fh - 3 or edge == 0:
							c = c * 0.8
					elif stuff == "face":
						# no face: one smooth pale front, sunk a little where eyes would be
						if side == "front":
							c = c * (1.12 - 0.35 * abs(x - (fw - 1) / 2) / fw)
							if fh - 12 <= y <= fh - 10 and (2 <= x <= 5 or fw - 6 <= x <= fw - 3):
								c = c * 0.78
						if edge == 0:
							c = c * 0.72
					elif stuff == "raw":
						if (x + y * 2) % 5 == 0:
							c = c * 1.3
						if edge == 0:
							c = c * 0.6
					a = 255
					if stuff == "drape" and side in ("front", "back"):
						# torn at its hem
						torn = 5 + (x * 7 + bone * 3 + i * 5) % 13
						if y > fh - torn or (y > fh * 0.55 and (x * 3 + y // 9 + i) % 11 == 0):
							a = 0
						if x % 3 == 0:
							c = c * 1.25
					elif stuff == "drape" and side in ("left", "right", "bottom") and (side == "bottom" or y > fh - 6):
						a = 0
					skin[fy + y, fx + x] = (*np.clip(c, 0, 255), a)
			# the red in it: thick where it can be hurt and over its heart, thin everywhere else
			if stuff == "raw":
				for _ in range(max(2, fw * fh // 14)):
					vein(rng, glow, box, rng.uniform(0, fw), rng.uniform(0, fh), rng.uniform(0, 6.28), rng.uniform(4, 12), 255)
			elif stuff == "ribs" and side == "front":
				for _ in range(16):
					vein(rng, glow, box, fw / 2 + rng.uniform(-1, 1), fh * 0.5 + rng.uniform(-5, 5), rng.uniform(0, 6.28), rng.uniform(8, 26), 255)
				glow[fy + 4:fy + fh - 4, fx + fw // 2 - 1:fx + fw // 2 + 1] = 255
			elif stuff in ("plate", "flesh", "belly", "ribs") and side != "bottom" and fw * fh > 90:
				for _ in range(max(1, fw * fh // 210)):
					edge = rng.choice((0, 1))
					vein(rng, glow, box, 0.5 if edge else rng.uniform(0, fw), rng.uniform(0, fh) if edge else 0.5, 0.3 if edge else 1.3, rng.uniform(8, 24), 205 if stuff == "plate" else 150)
			elif stuff == "face" and side == "front":
				vein(rng, glow, box, fw / 2, 0.5, 1.57, 15, 190)
	light = np.zeros((SIZE, SIZE, 4), np.uint8)
	lit = (glow > 0) & (skin[..., 3] > 0)
	hot = glow / 255.0
	light[..., 0], light[..., 1], light[..., 2] = np.clip(230 * hot, 0, 255), np.clip(34 * hot, 0, 255), np.clip(44 * hot, 0, 255)
	light[~lit] = 0
	light[lit, 3] = 255
	# (the same thread dark in the skin under it, so it reads where the glow is off)
	skin[lit, :3] = skin[lit, :3] * 0.35 + np.array((104, 12, 20))
	return Image.fromarray(skin.clip(0, 255).astype(np.uint8), "RGBA"), Image.fromarray(light, "RGBA")


def write():
	skin, light = paint()
	skin.save(os.path.join(ART, "pallbearer.png"))
	light.save(os.path.join(ART, "pallbearer_glow.png"))
	rows = []
	for i, (u, v) in sorted(pack().items()):
		bone, x, y, z, w, h, d, stuff = BOXES[i]
		for one in ((bone, bone + 1) if bone in PAIRED else (bone,)):
			rows.append("\t\t{%d, %d, %d, %d, %d, %d, %d, %d, %d}," % (one, x, y, z, w, h, d, u, v))
	with open(os.path.join(JAVA, "PallParts.java"), "w", newline="\n") as out:
		out.write("package com.jaymospowers.power.web.pall;\n\n/** The boxes {@link PallBody}'s bones carry, written by {@code tools/gen_pallbearer.py}: change them there. */\n"
			"public final class PallParts {\n\t/** The skin's size. */\n\tpublic static final int SHEET = %d;\n"
			"\t/** Each: its bone; its corner (left, up, forward) and size in the bone's own space; and where its net is on the skin. */\n"
			"\tpublic static final int[][] BOXES = {\n%s\n\t};\n\n\tprivate PallParts() {\n\t}\n}\n" % (SIZE, "\n".join(rows)))


# ---- looking at it without the game -----------------------------------------------------------------------------------

def stances():
	"""Every stance PallBody knows, from the game's own code."""
	out = os.path.join("/tmp", "pall_classes")
	java = os.environ.get("JAVA_HOME", "/opt/jdk25")
	subprocess.run([java + "/bin/javac", "-cp", os.environ["JOML"], "-d", out, os.path.join(JAVA, "PallBody.java")], check=True)
	text = subprocess.run([java + "/bin/java", "-cp", out + ":" + os.environ["JOML"], "com.jaymospowers.power.web.pall.PallBody"], check=True, capture_output=True, text=True).stdout
	poses = {}
	for line in text.splitlines():
		name, bone, *rest = line.split()
		poses.setdefault(name, {})[int(bone)] = [float(n) for n in rest]
	return poses


def turned(q):
	x, y, z, w = q
	return np.array([[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)], [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
		[2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]])


def draw(pose, yaw, up, size=640, sun=(0.4, 0.8, 0.5), spot=(0, 66, 0), span=175.0, headless=False):
	skin = np.asarray(Image.open(os.path.join(ART, "pallbearer.png")).convert("RGBA")).astype(np.float32)
	light = np.asarray(Image.open(os.path.join(ART, "pallbearer_glow.png")).convert("RGBA")).astype(np.float32)
	a, b = math.radians(yaw), math.radians(up)
	# the eye looks at it from in front at yaw 0
	back = np.array([math.sin(a) * math.cos(b), math.sin(b), math.cos(a) * math.cos(b)])
	right = np.array([math.cos(a), 0, -math.sin(a)])
	above = np.cross(back, right)
	sun = np.array(sun) / np.linalg.norm(sun)
	image, depth = np.zeros((size, size, 4), np.float32), np.full((size, size), -1e9)
	scale = size / span
	for i, (u, v) in pack().items():
		bone, x, y, z, w, h, d, stuff = BOXES[i]
		for one in ((bone, bone + 1) if bone in PAIRED else (bone,)):
			if headless and one == HEAD:
				continue
			p = pose[one]
			m, o = turned(p[3:7]) @ np.diag((1.0, p[7], 1.0)), np.array(p[:3])
			# side: its corner of the net, then along u and along v, and which way it faces
			for side, c, du, dv, n in (("front", (x, y + h, z + d), (1, 0, 0), (0, -1, 0), (0, 0, 1)), ("back", (x + w, y + h, z), (-1, 0, 0), (0, -1, 0), (0, 0, -1)),
				("right", (x, y + h, z), (0, 0, 1), (0, -1, 0), (-1, 0, 0)), ("left", (x + w, y + h, z + d), (0, 0, -1), (0, -1, 0), (1, 0, 0)),
				("top", (x, y + h, z), (1, 0, 0), (0, 0, 1), (0, 1, 0)), ("bottom", (x, y, z), (1, 0, 0), (0, 0, 1), (0, -1, 0))):
				normal = m @ np.array(n, float)
				if normal @ back <= 1e-4:
					continue
				fx, fy, fw, fh = faces(u, v, w, h, d)[side]
				corner, eu, ev = m @ np.array(c, float) + o - np.array(spot), m @ np.array(du, float), m @ np.array(dv, float)
				# solve each pixel it covers back to its texel
				A = np.array([[eu @ right, ev @ right], [-(eu @ above), -(ev @ above)]]) * scale
				if abs(np.linalg.det(A)) < 1e-6:
					continue
				base = np.array([corner @ right * scale + size / 2, -(corner @ above) * scale + size / 2])
				ends = np.array([base + A @ np.array(q, float) for q in ((0, 0), (fw, 0), (0, fh), (fw, fh))])
				x0, y0 = np.maximum(np.floor(ends.min(0)).astype(int), 0)
				x1, y1 = np.minimum(np.ceil(ends.max(0)).astype(int), size)
				if x0 >= x1 or y0 >= y1:
					continue
				gx, gy = np.meshgrid(np.arange(x0, x1) + 0.5, np.arange(y0, y1) + 0.5)
				back_to = np.linalg.inv(A)
				tu = back_to[0, 0] * (gx - base[0]) + back_to[0, 1] * (gy - base[1])
				tv = back_to[1, 0] * (gx - base[0]) + back_to[1, 1] * (gy - base[1])
				inside = (tu >= 0) & (tu < fw) & (tv >= 0) & (tv < fh)
				far = corner @ back + tu * (eu @ back) + tv * (ev @ back)
				ty, tx = np.clip(fy + tv.astype(int), 0, SIZE - 1), np.clip(fx + tu.astype(int), 0, SIZE - 1)
				texel, lamp = skin[ty, tx], light[ty, tx]
				take = inside & (texel[..., 3] > 127) & (far > depth[y0:y1, x0:x1])
				bright = 0.62 + 0.62 * max(0.0, normal @ sun)
				colour = np.clip(texel[..., :3] * bright, 0, 255)
				colour = np.where(lamp[..., 3:] > 0, np.maximum(colour, lamp[..., :3]), colour)
				image[y0:y1, x0:x1][take] = np.concatenate([colour, np.full(colour.shape[:2] + (1,), 255.0)], -1)[take]
				depth[y0:y1, x0:x1][take] = far[take]
	return Image.fromarray(image.astype(np.uint8), "RGBA")


def views(where, name):
	os.makedirs(where, exist_ok=True)
	pose = stances()[name]
	for file, yaw, up, sun in (("front", 0, 0, (0.4, 0.8, 0.5)), ("45_deg", 45, 0, (0.4, 0.8, 0.5)), ("side", 90, 0, (0.4, 0.8, 0.5)), ("back", 180, 0, (0.4, 0.8, 0.5)),
		("high_132", 132, 26, (-0.6, 0.7, -0.2)), ("low_-32", -32, -17, (-0.6, 0.7, -0.2))):
		draw(pose, yaw, up, sun=sun).save(os.path.join(where, file + ".png"))


if __name__ == "__main__":
	if len(sys.argv) > 3 and sys.argv[1] == "--views":
		views(sys.argv[2], sys.argv[3])
	else:
		write()

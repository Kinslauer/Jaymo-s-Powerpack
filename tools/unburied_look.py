"""Draws the Unburied (the headless giant over the Black Reef) as the game's blocks make it, from the six sides tools/model_qa wants.

JOML=path/to/joml.jar python3 tools/unburied_look.py DIR     writes front, 45_deg, side, back, high_132 and low_-32 .png (needs JDK 25)

front looks at its feet end a little from above, as somebody flying up to it would. Each sleeper's place is drawn in yellow, its neck in white.
"""
import math
import os
import subprocess
import sys
import tempfile

import numpy as np
from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
WEB = os.path.join(ROOT, "src/main/java/com/jaymospowers/power/web")
COLOURS = {2: (214, 214, 204), 3: (150, 142, 140), 4: (34, 30, 40), 5: (112, 22, 30), 6: (190, 176, 146), 7: (255, 60, 52), 8: (250, 220, 60), 9: (255, 255, 255)}
VIEWS = {"front": (0, 20), "45_deg": (45, 20), "side": (90, 20), "back": (180, 20), "high_132": (132, 56), "low_-32": (-32, -28)}
SIZE = 640


def blocks():
	joml, java = os.environ["JOML"], os.environ.get("JAVA_HOME", "/opt/jdk25")
	with tempfile.TemporaryDirectory() as out:
		subprocess.run([java + "/bin/javac", "-d", out, "-cp", joml, WEB + "/pall/PallBody.java", WEB + "/pall/PallParts.java", WEB + "/reef/ReefShape.java", WEB + "/reef/UnburiedShape.java"], check=True, stderr=subprocess.DEVNULL)
		said = subprocess.run([java + "/bin/java", "-cp", out + os.pathsep + joml, "com.jaymospowers.power.web.reef.UnburiedShape"], check=True, capture_output=True, text=True).stdout
	all_ = {}
	for line in said.splitlines():
		words = line.split()
		if words[0] == "seat":
			x, y, z = map(int, words[1:])
			all_[x, y, z] = all_[x, y + 1, z] = 8
		elif words[0] == "neck":
			x, y, z = map(int, words[1:])
			for down in range(40):
				all_[x, y - down, z] = 9
		elif words[0] != "blocks":
			x, y, z, what = map(int, words)
			all_[x, y, z] = what
		else:
			print(line)
	return all_


def draw(all_, yaw, tip):
	a, b = math.radians(yaw), math.radians(tip)
	# right, up and toward the eye, for an eye that far round it and up
	right = np.array([math.cos(a), 0, -math.sin(a)])
	eye = np.array([math.sin(a) * math.cos(b), math.sin(b), math.cos(a) * math.cos(b)])
	up = np.cross(eye, right)
	at = np.array(list(all_.keys()), float)
	what = list(all_.values())
	middle = np.array([0.0, 2.0, -5.0])
	scale = SIZE / 215.0
	flat = np.stack([(at - middle) @ right, (at - middle) @ up], 1) * [scale, -scale] + SIZE / 2
	image = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
	pen = ImageDraw.Draw(image)
	faces = []
	for axis in range(3):
		n = np.zeros(3)
		n[axis] = 1.0 if eye[axis] > 0 else -1.0
		if abs(eye[axis]) < 1e-3:
			continue
		u, v = np.roll(n, 1), np.roll(n, 2)
		square = [(n + u * i + v * j) * 0.5 for i, j in ((-1, -1), (1, -1), (1, 1), (-1, 1))]
		light = (1.0 if n[1] > 0 else 0.5) if axis == 1 else 0.8 if axis == 0 else 0.68
		faces.append((tuple(int(c) for c in n), [(float(p @ right) * scale, -float(p @ up) * scale) for p in square], light))
	places = list(all_.keys())
	for i in np.argsort(at @ eye):
		x, y, z = places[i]
		r, g, b_ = COLOURS[what[i]]
		rough = 0.94 + 0.12 * ((x * 7 + y * 13 + z * 5) % 5) / 4
		for n, square, light in faces:
			if (x + n[0], y + n[1], z + n[2]) in all_:
				continue
			k = (1.0 if what[i] in (7, 8, 9) else light) * rough
			pen.polygon([(flat[i][0] + p[0], flat[i][1] + p[1]) for p in square], fill=(min(255, int(r * k)), min(255, int(g * k)), min(255, int(b_ * k)), 255))
	return image


if __name__ == "__main__":
	os.makedirs(sys.argv[1], exist_ok=True)
	them = blocks()
	for name, (yaw, tip) in VIEWS.items():
		draw(them, yaw, tip).save(os.path.join(sys.argv[1], name + ".png"))

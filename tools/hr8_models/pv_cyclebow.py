"""Preview renders of the cyclebow: a Blockbench project (cubes with per-face UVs, bones, keyframes) drawn texel by texel with the
game's own face lighting (vanilla's two lights mixed 0.4 + 0.6 per face normal), bone position, rotation and scale keyframes at
a time of one animation, and any camera: the side-on sheet views, a held view placed through the item's transformation and
display matrix with vanilla's first-person hand offset and a perspective camera."""
from __future__ import annotations

import base64
import io
import json
import math

from PIL import Image, ImageChops, ImageDraw

FACES = {
	"north": ((1, 1, 0), (0, 1, 0), (0, 0, 0), (1, 0, 0)), "south": ((0, 1, 1), (1, 1, 1), (1, 0, 1), (0, 0, 1)),
	"east": ((1, 1, 1), (1, 1, 0), (1, 0, 0), (1, 0, 1)), "west": ((0, 1, 0), (0, 1, 1), (0, 0, 1), (0, 0, 0)),
	"up": ((0, 1, 0), (1, 1, 0), (1, 1, 1), (0, 1, 1)), "down": ((0, 0, 1), (1, 0, 1), (1, 0, 0), (0, 0, 0)),
}
L0 = (0.2, 1.0, -0.7)
L1 = (-0.2, 1.0, 0.7)


def norm(v):
	n = math.sqrt(sum(a * a for a in v)) or 1.0
	return [a / n for a in v]


L0, L1 = norm(L0), norm(L1)


def rot(rx, ry, rz):
	a, b, c = (math.radians(v) for v in (rx, ry, rz))
	ca, sa, cb, sb, cc, sc = math.cos(a), math.sin(a), math.cos(b), math.sin(b), math.cos(c), math.sin(c)
	X = [[1, 0, 0], [0, ca, -sa], [0, sa, ca]]
	Y = [[cb, 0, sb], [0, 1, 0], [-sb, 0, cb]]
	Z = [[cc, -sc, 0], [sc, cc, 0], [0, 0, 1]]
	return mm(mm(Z, Y), X)


def mm(A, B):
	return [[sum(A[i][k] * B[k][j] for k in range(3)) for j in range(3)] for i in range(3)]


def mv(A, v):
	return [sum(A[i][k] * v[k] for k in range(3)) for i in range(3)]


def sample(kfs, t, default):
	if not kfs:
		return default
	kfs = sorted(kfs, key=lambda k: k[0])
	if t <= kfs[0][0]:
		return kfs[0][1]
	for (t0, v0), (t1, v1) in zip(kfs, kfs[1:]):
		if t <= t1:
			f = (t - t0) / (t1 - t0) if t1 > t0 else 0
			return [a + (b - a) * f for a, b in zip(v0, v1)]
	return kfs[-1][1]


class Model:
	def __init__(self, path, tex=None):
		self.d = json.load(open(path))
		d = self.d
		self.cubes = {e["uuid"]: e for e in d["elements"]}
		src = Image.open(tex) if tex else Image.open(io.BytesIO(base64.b64decode(d["textures"][0]["source"].split(",", 1)[1])))
		self.tex = src.convert("RGBA")
		self.bones = {}

		def walk(node, parent):
			self.bones[node["uuid"]] = (node, parent)
			for ch in node["children"]:
				if isinstance(ch, dict):
					walk(ch, node["uuid"])
		for n in d["outliner"]:
			walk(n, None)
		self.names = {n["name"]: u for u, (n, _) in self.bones.items()}

	def tracks(self, anim):
		out = {}
		if not anim:
			return out
		a = next(x for x in self.d["animations"] if x["name"].split(".")[-1] == anim)
		for bu, an in a["animators"].items():
			for k in an["keyframes"]:
				p = k["data_points"][0]
				v = [float(p["x"]), float(p["y"]), float(p["z"])]
				if k["channel"] == "rotation":
					v[1] = -v[1]
				out.setdefault((bu, k["channel"]), []).append((float(k["time"]), v))
		return out

	def bone_fn(self, bu, tracks, t, cache):
		if bu in cache:
			return cache[bu]
		node, parent = self.bones[bu]
		r = sample(tracks.get((bu, "rotation")), t, [0, 0, 0])
		p = sample(tracks.get((bu, "position")), t, [0, 0, 0])
		s = sample(tracks.get((bu, "scale")), t, [1, 1, 1])
		rest = node.get("rotation") or [0, 0, 0]
		R = mm(rot(*rest), rot(*r))
		piv = node["origin"]
		up = self.bone_fn(parent, tracks, t, cache) if parent else None

		def f(v):
			q = [(v[i] - piv[i]) * s[i] for i in range(3)]
			q = mv(R, q)
			q = [q[i] + piv[i] + p[i] for i in range(3)]
			return up(q) if up else q
		f.hidden = (max(s) < 0.05) or (up is not None and getattr(up, "hidden", False))
		cache[bu] = f
		return f

	def quads(self, anim=None, t=0.0, hide=(), post=None):
		"""[(corners (4 x 3, model space after posing, post-transformed), colour, normal)] for every texel of every visible face."""
		tracks = self.tracks(anim)
		cache = {}
		px = self.tex.load()
		out = []
		for bu, (node, _) in self.bones.items():
			W = self.bone_fn(bu, tracks, t, cache)
			if W.hidden or node["name"] in hide:
				continue
			skip = False
			a = self.bones[bu][1]
			while a:
				if self.bones[a][0]["name"] in hide:
					skip = True
				a = self.bones[a][1]
			if skip:
				continue
			for ch in node["children"]:
				if isinstance(ch, dict):
					continue
				e = self.cubes[ch]
				g = e.get("inflate", 0)
				lo = [e["from"][i] - g for i in range(3)]
				hi = [e["to"][i] + g for i in range(3)]
				er = e.get("rotation") or [0, 0, 0]
				ER = rot(*er) if any(er) else None
				eo = e.get("origin") or [0, 0, 0]

				def place(c):
					if ER:
						c = mv(ER, [c[i] - eo[i] for i in range(3)])
						c = [c[i] + eo[i] for i in range(3)]
					c = W(c)
					return post(c) if post else c
				centre = place([(lo[i] + hi[i]) / 2 for i in range(3)])
				for name, corners in FACES.items():
					face = e["faces"].get(name)
					if not face or face.get("texture") is None:
						continue
					u0, v0, u1, v1 = face["uv"]
					c = [place([(lo, hi)[pick[i]][i] for i in range(3)]) for pick in corners]
					n = norm([(c[1][1] - c[0][1]) * (c[3][2] - c[0][2]) - (c[1][2] - c[0][2]) * (c[3][1] - c[0][1]),
						(c[1][2] - c[0][2]) * (c[3][0] - c[0][0]) - (c[1][0] - c[0][0]) * (c[3][2] - c[0][2]),
						(c[1][0] - c[0][0]) * (c[3][1] - c[0][1]) - (c[1][1] - c[0][1]) * (c[3][0] - c[0][0])])
					mid = [sum(p_[i] for p_ in c) / 4 for i in range(3)]
					if sum(n[i] * (mid[i] - centre[i]) for i in range(3)) < 0:
						n = [-a_ for a_ in n]
					nu, nv = max(1, round(abs(u1 - u0))), max(1, round(abs(v1 - v0)))
					for iu in range(nu):
						for iv in range(nv):
							tx = int(min(u0, u1) + (iu if u1 >= u0 else nu - 1 - iu))
							ty = int(min(v0, v1) + (iv if v1 >= v0 else nv - 1 - iv))
							if not (0 <= tx < self.tex.width and 0 <= ty < self.tex.height):
								continue
							r_, g_, b_, a_ = px[tx, ty]
							if a_ < 8:
								continue

							def at(fu, fv):
								top = [c[0][i] + (c[1][i] - c[0][i]) * fu for i in range(3)]
								bot = [c[3][i] + (c[2][i] - c[3][i]) * fu for i in range(3)]
								return [top[i] + (bot[i] - top[i]) * fv for i in range(3)]
							q = [at(iu / nu, iv / nv), at((iu + 1) / nu, iv / nv), at((iu + 1) / nu, (iv + 1) / nv), at(iu / nu, (iv + 1) / nv)]
							out.append((q, (r_, g_, b_), n))
		return out


def light(n):
	a = max(0.0, sum(n[i] * L0[i] for i in range(3)))
	b = max(0.0, sum(n[i] * L1[i] for i in range(3)))
	return min(1.0, (a + b) * 0.6 + 0.4)


def draw(quads, scale, persp=None, size=None, background=(0, 0, 0, 0), pad=6, cull=True, frame=None, extent=False):
	"""quads in camera space (X right, Y up, Z toward the viewer). persp = focal length in px for a camera at the origin (objects at
	negative Z), else orthographic. size = (w, h) with the origin at its centre, else the picture is cropped to the model."""
	vis = []
	for q, col, n in quads:
		mid = [sum(p[i] for p in q) / 4 for i in range(3)]
		if cull:
			view = (-mid[0], -mid[1], -mid[2]) if persp else (0, 0, 1)
			if sum(n[i] * view[i] for i in range(3)) <= 0:
				continue
		k = light(n)
		vis.append((mid[2], q, (int(col[0] * k), int(col[1] * k), int(col[2] * k), 255)))
	if not vis:
		return (0, 0, 0, 0) if extent else Image.new("RGBA", (8, 8), background)

	def proj(p):
		if persp:
			z = min(-1e-3, p[2])
			return (p[0] * persp / -z, -p[1] * persp / -z)
		return (p[0] * scale, -p[1] * scale)
	pts = [[proj(p) for p in q] for _, q, _ in vis]
	if extent:
		xs = [p[0] for q in pts for p in q]
		ys = [p[1] for q in pts for p in q]
		return min(xs), min(ys), max(xs), max(ys)
	if frame:
		ox, oy, W, Hh = frame
	elif size:
		W, Hh = size
		ox, oy = W / 2, Hh / 2
	else:
		xs = [p[0] for q in pts for p in q]
		ys = [p[1] for q in pts for p in q]
		ox, oy = pad - min(xs), pad - min(ys)
		W, Hh = int(max(xs) - min(xs)) + 2 * pad, int(max(ys) - min(ys)) + 2 * pad
	img = Image.new("RGBA", (int(W), int(Hh)), background)
	d = ImageDraw.Draw(img)
	for (z, q, col), pp in sorted(zip(vis, pts), key=lambda x: x[0][0]):
		d.polygon([(ox + p[0], oy + p[1]) for p in pp], fill=col)
	return img


def sheet_view(model, anim=None, t=0.0, yaw=35.0, pitch=-12.0, scale=15.0, hide=(), frame=None, extent=False):
	"""The old sheet camera: out front at -z looking back (model +x on the left), a little from above, turned by yaw."""
	view = mm(rot(pitch, 0, 0), rot(0, yaw, 0))

	def post(c):
		q = mv(view, c)
		return [-q[0], q[1], -q[2]]
	return draw(model.quads(anim, t, hide, post), scale, frame=frame, extent=extent)


def common_frame(model, poses, yaw, pitch, scale, pad=8):
	"""One (origin x, origin y, width, height) that holds the model in every (anim, t) pose from one camera, so a strip of poses
	keeps the gun still in each tile."""
	bx = [sheet_view(model, a, t, yaw, pitch, scale, extent=True) for a, t in poses]
	x0, y0 = min(b[0] for b in bx), min(b[1] for b in bx)
	x1, y1 = max(b[2] for b in bx), max(b[3] for b in bx)
	return pad - x0, pad - y0, int(x1 - x0) + 2 * pad, int(y1 - y0) + 2 * pad


def item_post(frame, pivot, centre, scale):
	"""model px -> item px: centre + scale * F * (v - pivot)."""
	def f(c):
		d = [c[i] - pivot[i] for i in range(3)]
		return [centre[i] + scale * sum(frame[i][j] * d[j] for j in range(3)) for i in range(3)]
	return f


def held(model, frame, pivot, centre, scale, display, anim=None, t=0.0, hand=(0.56, -0.52, -0.72), size=(2560, 1440), focal=1030.0, bg=(112, 160, 208, 255), margin=24, autocrop=False):
	"""The model in the right hand in first person: model px -> item px by the item's frame, -> blocks, vanilla's item display
	(translate, rotate X.Y.Z, scale, about the item's middle), the first-person hand offset and a perspective camera."""
	place = item_post(frame, pivot, centre, scale)
	rx, ry, rz = display["rotation"]
	R = mm(rot(rx, 0, 0), mm(rot(0, ry, 0), rot(0, 0, rz)))
	tr = [v / 16 for v in display["translation"]]
	sc = display["scale"]

	def post(c):
		p = [v / 16 - 0.5 for v in place(c)]
		p = mv(R, [p[i] * sc[i] for i in range(3)])
		p = [p[i] + tr[i] + hand[i] for i in range(3)]
		return p
	img = draw(model.quads(anim, t, (), post), 1.0, persp=focal, size=size, background=bg, cull=True)
	flat = Image.new("RGBA", img.size, bg)
	box = ImageChops.difference(img.convert("RGB"), flat.convert("RGB")).getbbox()
	if box and autocrop:
		img = img.crop((max(0, box[0] - margin), max(0, box[1] - margin), min(img.width, box[2] + margin), min(img.height, box[3] + margin)))
	return img


def item_bounds(model, frame, pivot, centre, scale, poses):
	"""(min, max) of the item-space (px) box of the model over some (anim, t, hide) poses."""
	place = item_post(frame, pivot, centre, scale)
	lo, hi = [1e9] * 3, [-1e9] * 3
	for anim, t, hide in poses:
		for q, _, _ in model.quads(anim, t, hide, place):
			for p in q:
				for i in range(3):
					lo[i] = min(lo[i], p[i])
					hi[i] = max(hi[i], p[i])
	return lo, hi

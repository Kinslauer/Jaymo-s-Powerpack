"""
Draws a TaCZ gun the way TaCZ: Refabricated draws it, for checking a gunpack's guns before they go in game: first person
(the player's own arms on the gun's lefthand_pos / righthand_pos, from the idle_view or iron_view node), third person
(the gun on the thirdperson_hand node, in a player's hand at the shoulder) and the ground and frame nodes.

The maths is TaCZ's own, read from its jar (BedrockModel, BedrockPart, the model listeners, FirstPersonRenderGunEvent,
GunItemRendererWrapper, RightHandRender) and vanilla's (AvatarRenderer.renderHand): bone pivots with y turned over,
rotations in z-y-x order, animation rotations as an extra quaternion, positions as offsets (y negated), scales set;
the tracks the default state machine plays (static_idle under everything, static_bolt_caught over it once the gun is
empty, the main track (reload, inspect, draw) over both, and the shot added on top: rotations and positions added,
scales multiplied).

    python -I tools/tacz_preview.py <gunpack assets dir> <gun> <out.png> [pose ...]

A pose is "<view>:<animation>@<seconds>[+<animation>@<seconds>...]", the view one of fp (first person at idle_view),
aim (first person at iron_view), tp (third person), ground, side (the bare model from the right); an animation name
after the first is layered as the state machine layers it (static_bolt_caught replaces, shoot is added). With no
poses: idle, aim, fire, reload frames and third person, as one sheet.
"""
import json
import math
import os
import re
import sys

from PIL import Image, ImageDraw, ImageFont

# ---- small linear algebra (4x4 row-major, column vectors) ----------------------------------------------------------


def ident():
	return [[1.0 if i == j else 0.0 for j in range(4)] for i in range(4)]


def mul(a, b):
	return [[sum(a[i][k] * b[k][j] for k in range(4)) for j in range(4)] for i in range(4)]


def tr(x, y, z):
	m = ident()
	m[0][3], m[1][3], m[2][3] = x, y, z
	return m


def sc(x, y, z):
	m = ident()
	m[0][0], m[1][1], m[2][2] = x, y, z
	return m


def rx(a):
	c, s = math.cos(a), math.sin(a)
	return [[1, 0, 0, 0], [0, c, -s, 0], [0, s, c, 0], [0, 0, 0, 1]]


def ry(a):
	c, s = math.cos(a), math.sin(a)
	return [[c, 0, s, 0], [0, 1, 0, 0], [-s, 0, c, 0], [0, 0, 0, 1]]


def rz(a):
	c, s = math.cos(a), math.sin(a)
	return [[c, -s, 0, 0], [s, c, 0, 0], [0, 0, 1, 0], [0, 0, 0, 1]]


def apply(m, p):
	x, y, z = p
	return (m[0][0] * x + m[0][1] * y + m[0][2] * z + m[0][3],
			m[1][0] * x + m[1][1] * y + m[1][2] * z + m[1][3],
			m[2][0] * x + m[2][1] * y + m[2][2] * z + m[2][3])


def euler_rot(x, y, z):
	"""TaCZ's MathUtil.toQuaternion(pitch x, yaw y, roll z) as a matrix: Rz * Ry * Rx."""
	return mul(rz(z), mul(ry(y), rx(x)))


# ---- files ----------------------------------------------------------------------------------------------------------


def load_json(path):
	with open(path, encoding="utf-8") as f:
		text = f.read()
	return json.loads(re.sub(r"^\s*//.*$", "", text, flags=re.M))


class Bone:
	def __init__(self, b):
		self.name = b["name"]
		self.parent = b.get("parent")
		self.pivot = [float(v) for v in b.get("pivot", [0, 0, 0])]
		self.rotation = [math.radians(float(v)) for v in b.get("rotation", [0, 0, 0])]
		self.cubes = b.get("cubes", [])
		self.children = []


class Geo:
	def __init__(self, path):
		g = load_json(path)["minecraft:geometry"][0]
		d = g["description"]
		self.tw, self.th = d["texture_width"], d["texture_height"]
		self.bones = {}
		self.order = []
		for b in g["bones"]:
			bone = Bone(b)
			self.bones[bone.name] = bone
			self.order.append(bone.name)
		self.roots = []
		for name in self.order:
			bone = self.bones[name]
			if bone.parent:
				self.bones[bone.parent].children.append(bone)
			else:
				self.roots.append(bone)

	def local(self, bone):
		"""TaCZ's BedrockModel.convertPivot: (x, y, z) of the part in its parent, y turned over."""
		px, py, pz = bone.pivot
		if bone.parent:
			qx, qy, qz = self.bones[bone.parent].pivot
			return px - qx, qy - py, pz - qz
		return px, 24.0 - py, pz

	def path(self, name):
		out = []
		bone = self.bones.get(name)
		while bone is not None:
			out.append(bone)
			bone = self.bones.get(bone.parent) if bone.parent else None
		return list(reversed(out))


# ---- animation ------------------------------------------------------------------------------------------------------


def vec(v):
	if isinstance(v, (int, float)):
		return [float(v)] * 3
	if isinstance(v, dict):
		v = v.get("post", v.get("pre"))
		return vec(v)
	return [float(x) for x in v]


def sample(channel, t):
	"""A keyframed channel at time t (linear between keys, catmull-rom where a key asks for it)."""
	if not isinstance(channel, dict) or "post" in channel or "pre" in channel:
		return vec(channel)
	keys = sorted((float(k), v) for k, v in channel.items())
	if t <= keys[0][0]:
		return vec(keys[0][1])
	if t >= keys[-1][0]:
		return vec(keys[-1][1])
	for i in range(len(keys) - 1):
		t0, v0 = keys[i]
		t1, v1 = keys[i + 1]
		if t0 <= t <= t1:
			f = 0.0 if t1 == t0 else (t - t0) / (t1 - t0)
			a, b = vec(v0), vec(v1)
			smooth = isinstance(v0, dict) and v0.get("lerp_mode") == "catmullrom" or isinstance(v1, dict) and v1.get("lerp_mode") == "catmullrom"
			if smooth:
				p0 = vec(keys[i - 1][1]) if i > 0 else a
				p3 = vec(keys[i + 2][1]) if i + 2 < len(keys) else b
				f2, f3 = f * f, f * f * f
				return [0.5 * (2 * b1 + (-a0 + c1) * f + (2 * a0 - 5 * b1 + 4 * c1 - d1) * f2 + (-a0 + 3 * b1 - 3 * c1 + d1) * f3)
						for a0, b1, c1, d1 in zip(p0, a, b, p3)]
			return [x + (y - x) * f for x, y in zip(a, b)]
	return vec(keys[-1][1])


class Pose:
	"""Per bone: an offset (blocks), an extra rotation (radians, x y z) and a scale, as TaCZ's listeners leave them."""

	def __init__(self):
		self.offset = {}
		self.rot = {}
		self.scale = {}
		# a turn added after the animation's (the jam clear's cant on the root), as a matrix
		self.extra = {}

	def layer(self, anim, t, blend):
		for name, chans in anim.get("bones", {}).items():
			if "rotation" in chans:
				v = [math.radians(a) for a in sample(chans["rotation"], t)]
				if blend:
					o = self.rot.get(name, [0.0, 0.0, 0.0])
					v = [a + b for a, b in zip(o, v)]
				self.rot[name] = v
			if "position" in chans:
				p = sample(chans["position"], t)
				v = [p[0] / 16.0, -p[1] / 16.0, p[2] / 16.0]
				if blend:
					o = self.offset.get(name, [0.0, 0.0, 0.0])
					v = [a + b for a, b in zip(o, v)]
				self.offset[name] = v
			if "scale" in chans:
				s = sample(chans["scale"], t)
				if blend:
					o = self.scale.get(name, [1.0, 1.0, 1.0])
					s = [a * b for a, b in zip(o, s)]
				self.scale[name] = s


def build_pose(anims, layers, geo=None, style=0):
	"""layers: [(name, t)]: the first and static_bolt_caught and main-track ones replace, shoot and the movement ones add;
	jam_misfire, jam_eject and jam_feed at a share of the clear (0 to 1) add the pack's jam clear (JamPose) on top."""
	pose = Pose()
	for i, (name, t) in enumerate(layers):
		if name.startswith("jam_"):
			jam_pose(geo, pose, {"jam_misfire": 1, "jam_eject": 2, "jam_feed": 3}[name], t, style)
			continue
		anim = anims.get(name)
		if anim is None:
			raise SystemExit(f"no animation {name}")
		blend = name == "shoot" or name.startswith(("walk", "run", "idle"))
		pose.layer(anim, t, blend)
	return pose


# ---- the jam clear (the port's client/limb/JamPose, the same sums) ---------------------------------------------------

JAM_CANT, JAM_TURN = 38.0, 14.0
JAM_TRAVEL_SHARE, JAM_TRAVEL_MIN, JAM_TRAVEL_MAX = 0.12, 0.02, 0.1
JAM_OVER_TOP, JAM_MAG_DROP = 0.035, 0.2
JAM_SHOULDER = 0.6
JAM_RACK = [r"^(?!.*carry).*(charg|pull_handle|bolthandle|bolt_pull|^handle$|_handle$).*", r"^slide$",
			r"^(?!.*(release|lock)).*slide.*", r"^pump$|.*_pump$", r"^bolt$",
			r"^(?!.*(release|cover|rotate|fix|in_bolt)).*bolt.*", r"^hammer$"]


def ease(t, a, b):
	if t <= a:
		return 0.0
	if t >= b:
		return 1.0
	x = (t - a) / (b - a)
	return x * x * (3.0 - 2.0 * x)


def bump(t, a, b, c, d):
	return ease(t, a, b) * (1.0 - ease(t, c, d))


def jam_phases(kind, t):
	"""(cant, reach rack, reach magazine, rack, drop, magazine hidden) at t, as JamPose.Phases.at."""
	if kind == 3:
		reach_mag = max(bump(t, 0.10, 0.20, 0.30, 0.36), bump(t, 0.62, 0.70, 0.82, 0.90))
		reach_rack = bump(t, 0.30, 0.38, 0.62, 0.70)
		drop = bump(t, 0.20, 0.30, 0.72, 0.82)
		rack = bump(t, 0.40, 0.46, 0.48, 0.53) + bump(t, 0.54, 0.59, 0.60, 0.65)
		return bump(t, 0.0, 0.12, 0.88, 1.0), reach_rack, reach_mag, rack, drop, drop > 0.98 and reach_rack > 0.5
	return bump(t, 0.0, 0.2, 0.8, 1.0), bump(t, 0.15, 0.32, 0.62, 0.8), 0.0, bump(t, 0.36, 0.47, 0.5, 0.6), 0.0, False


def jam_chain(geo, pose, name):
	"""From the root's space to the bone's (the root left out), as JamPose.chain."""
	m = ident()
	path = geo.path(name)
	names = [b.name for b in path]
	start = names.index("root") + 1 if "root" in names else 0
	for b in path[start:]:
		x, y, z = geo.local(b)
		m = mul(m, tr(*pose.offset.get(b.name, [0.0, 0.0, 0.0])))
		m = mul(m, tr(x / 16.0, y / 16.0, z / 16.0))
		m = mul(m, mul(rz(b.rotation[2]), mul(ry(b.rotation[1]), rx(b.rotation[0]))))
		r = pose.rot.get(b.name)
		if r:
			m = mul(m, euler_rot(*r))
		if b.name in pose.extra:
			m = mul(m, pose.extra[b.name])
		m = mul(m, sc(*pose.scale.get(b.name, [1.0, 1.0, 1.0])))
	return m


def jam_pos(geo, pose, name):
	return list(apply(jam_chain(geo, pose, name), (0.0, 0.0, 0.0)))


def jam_arm_point(right, along):
	"""A point on the first-person arm's middle line in its hand bone, as draw_arm draws it: JamPose.armPoint (9 = the fist,
	-2 = the arm's top, towards the shoulder)."""
	side = -1.0 if right else 1.0
	m = mul(rz(math.pi), mul(tr(side * 5 / 16.0, 2 / 16.0, 0.0), rz(-0.1 * side)))
	return list(apply(m, (side / 16.0, along / 16.0, 0.0)))


def jam_fist(right=False):
	return jam_arm_point(right, 9.0)


def mat3(m):
	return [[m[i][j] for j in range(3)] for i in range(3)]


def mat4(r):
	return [[r[0][0], r[0][1], r[0][2], 0], [r[1][0], r[1][1], r[1][2], 0], [r[2][0], r[2][1], r[2][2], 0], [0, 0, 0, 1]]


def rotation_to(a, b):
	"""The shortest turn taking unit a onto unit b (4x4)."""
	cx = [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]]
	s = math.sqrt(sum(v * v for v in cx))
	c = max(-1.0, min(1.0, sum(x * y for x, y in zip(a, b))))
	if s < 1e-6:
		return ident()
	return axis_angle([v / s for v in cx], math.atan2(s, c))


def unit(v):
	n = math.sqrt(sum(x * x for x in v))
	return [x / n for x in v] if n > 1e-9 else list(v)


def jam_middle(geo, pose, name):
	"""The middle of what the bone and the bones under it draw (as the model has them), as JamPose.middle: a bone's pivot
	needn't be anywhere near its cubes."""
	lo, hi = [1e9] * 3, [-1e9] * 3
	todo = [geo.bones[name]]
	while todo:
		bone = todo.pop()
		todo.extend(bone.children)
		for c in bone.cubes:
			o, sz = c["origin"], c["size"]
			for i in range(3):
				lo[i] = min(lo[i], o[i])
				hi[i] = max(hi[i], o[i] + sz[i])
	if lo[0] > hi[0]:
		return jam_pos(geo, pose, name)
	px, py, pz = geo.bones[name].pivot
	cx, cy, cz = [(a + b) * 0.5 for a, b in zip(lo, hi)]
	return list(apply(jam_chain(geo, pose, name), ((cx - px) / 16.0, (py - cy) / 16.0, (cz - pz) / 16.0)))


def inv3(m):
	a = [[m[i][j] for j in range(3)] for i in range(3)]
	det = (a[0][0] * (a[1][1] * a[2][2] - a[1][2] * a[2][1]) - a[0][1] * (a[1][0] * a[2][2] - a[1][2] * a[2][0])
		   + a[0][2] * (a[1][0] * a[2][1] - a[1][1] * a[2][0]))
	if abs(det) < 1e-12:
		return [[1, 0, 0], [0, 1, 0], [0, 0, 1]]
	c = [[(a[(j + 1) % 3][(i + 1) % 3] * a[(j + 2) % 3][(i + 2) % 3] - a[(j + 1) % 3][(i + 2) % 3] * a[(j + 2) % 3][(i + 1) % 3]) / det
		  for j in range(3)] for i in range(3)]
	return c


def jam_nudge(geo, pose, name, by):
	if sum(v * v for v in by) < 1e-10:
		return
	local = list(by)
	parent = geo.bones[name].parent
	if parent and parent != "root":
		inv = inv3(jam_chain(geo, pose, parent))
		local = [sum(inv[i][k] * by[k] for k in range(3)) for i in range(3)]
	o = pose.offset.get(name, [0.0, 0.0, 0.0])
	pose.offset[name] = [o[i] + local[i] for i in range(3)]


def axis_angle(axis, a):
	x, y, z = axis
	c, s, t = math.cos(a), math.sin(a), 1 - math.cos(a)
	return [[t * x * x + c, t * x * y - s * z, t * x * z + s * y, 0], [t * x * y + s * z, t * y * y + c, t * y * z - s * x, 0],
			[t * x * z - s * y, t * y * z + s * x, t * z * z + c, 0], [0, 0, 0, 1]]


def jam_style(assets, gun):
	"""0 a long gun, 1 a pistol, 2 a pump (a manual shotgun), from the gun's index and data files: JamPose's style."""
	data = os.path.join(os.path.dirname(os.path.dirname(os.path.normpath(assets))), "data", os.path.basename(os.path.normpath(assets)))
	try:
		index = open(os.path.join(data, "index", "guns", gun + ".json")).read()
		kind = re.search(r'"type"\s*:\s*"(\w+)"', index).group(1)
	except (OSError, AttributeError):
		return 0
	try:
		bolt = re.search(r'"bolt"\s*:\s*"(\w+)"', open(os.path.join(data, "data", "guns", gun + "_data.json")).read()).group(1)
	except (OSError, AttributeError):
		bolt = ""
	return 1 if kind == "pistol" else 2 if kind == "shotgun" and bolt == "manual_action" else 0


def jam_shoulder(geo, pose, name, right):
	"""Where the arm drawn on the hand bone comes from (JAM_SHOULDER back up it from the fist), as JamPose.shoulder."""
	m = jam_chain(geo, pose, name)
	fist = apply(m, jam_fist(right))
	arm = unit([t - f for t, f in zip(apply(m, jam_arm_point(right, -2.0)), fist)])
	return [f + a * JAM_SHOULDER for f, a in zip(fist, arm)]


def jam_aim(geo, pose, name, right, target, shoulder, q, centre):
	"""The arm on the hand bone turned about its fist to reach back to its shoulder once the gun is canted by q about
	centre, its fist then put at target (before the cant): JamPose.aim."""
	m = jam_chain(geo, pose, name)
	fist = apply(m, jam_fist(right))
	arm = unit([t - f for t, f in zip(apply(m, jam_arm_point(right, -2.0)), fist)])
	seen = [c + v for c, v in zip(centre, apply(q, [x - c for x, c in zip(target, centre)]))]
	qt = [[q[j][i] for j in range(3)] for i in range(3)]
	want = [sum(qt[i][k] * (shoulder[k] - seen[k]) for k in range(3)) for i in range(3)]
	if sum(v * v for v in want) < 1e-8:
		return
	r3 = mat3(rotation_to(arm, unit(want)))
	node = mat3(m)
	ni = inv3(node)
	local = [[sum(ni[i][a] * sum(r3[a][b] * node[b][j] for b in range(3)) for a in range(3)) for j in range(3)] for i in range(3)]
	pose.extra[name] = mul(pose.extra.get(name, ident()), mat4(local))
	now = list(apply(jam_chain(geo, pose, name), jam_fist(right)))
	jam_nudge(geo, pose, name, [a - b for a, b in zip(target, now)])


def jam_pose(geo, pose, kind, t, style=0):
	"""The jam clear at share t of it, added to the pose (JamPose.apply)."""
	b = geo.bones
	if "lefthand_pos" not in b or "righthand_pos" not in b or "root" not in b:
		return
	names = list(b)
	rack = None
	for pat in JAM_RACK:
		for n in names:
			if re.match(pat, n.lower()):
				rack = n
				break
		if rack:
			break
	bolt = next((n for n in names if n.lower() == "bolt" and n != rack), None)
	if bolt and rack and (rack in [x.name for x in geo.path(bolt)] or bolt in [x.name for x in geo.path(rack)]):
		bolt = None
	muzzle = "muzzle_pos" if "muzzle_pos" in b else ("muzzle_flash" if "muzzle_flash" in b else None)
	cant, reach_rack, reach_mag, racked, drop, mag_hidden = jam_phases(kind, t)
	grip = jam_pos(geo, pose, "righthand_pos")
	hand = list(apply(jam_chain(geo, pose, "lefthand_pos"), jam_fist()))
	shoulder = jam_shoulder(geo, pose, "lefthand_pos", False)
	grip_fist = list(apply(jam_chain(geo, pose, "righthand_pos"), jam_fist(True)))
	grip_shoulder = jam_shoulder(geo, pose, "righthand_pos", True)
	muz = jam_pos(geo, pose, muzzle) if muzzle else [grip[0], grip[1], grip[2] - 0.5]
	up = [0.0, -1.0, 0.0]
	back = [g - m for g, m in zip(grip, muz)]
	length = math.sqrt(sum(v * v for v in back))
	d = sum(x * y for x, y in zip(back, up))
	back = [x - u * d for x, u in zip(back, up)]
	bl = math.sqrt(sum(v * v for v in back))
	if length < 1e-4 or bl < 1e-4:
		return
	back = [v / bl for v in back]
	travel = min(max(length * JAM_TRAVEL_SHARE, JAM_TRAVEL_MIN), JAM_TRAVEL_MAX)
	pull = [v * travel * racked for v in back]
	if rack and style == 2:
		hold = [h + p for h, p in zip(hand, pull)]
		jam_nudge(geo, pose, rack, pull)
	elif rack:
		hold = [p + q for p, q in zip(jam_middle(geo, pose, rack), pull)]
		jam_nudge(geo, pose, rack, pull)
		hold = [h + u * JAM_OVER_TOP * (1.0 if style == 1 else 0.5) for h, u in zip(hold, up)]
	else:
		hold = [(g + h) * 0.5 + u * JAM_OVER_TOP + p for g, h, u, p in zip(grip, hand, up, pull)]
	if bolt:
		jam_nudge(geo, pose, bolt, pull)
	dropped = [-u * JAM_MAG_DROP * drop for u in up]
	mag_at = [p + q for p, q in zip(jam_middle(geo, pose, "magazine") if "magazine" in b else hand, dropped)]
	if "magazine" in b:
		jam_nudge(geo, pose, "magazine", dropped)
		if mag_hidden:
			pose.scale["magazine"] = [0.0, 0.0, 0.0]
	move = [(h - c) * reach_rack + (m - c) * reach_mag for h, m, c in zip(hold, mag_at, hand)]
	jam_nudge(geo, pose, "lefthand_pos", move)
	q = mul(axis_angle(up, math.radians(JAM_TURN * cant)), axis_angle(back, math.radians(JAM_CANT * cant)))
	centre = [(g + m) * 0.5 for g, m in zip(grip, muz)]
	# both arms still reach back to their shoulders, which don't cant with the gun
	jam_aim(geo, pose, "lefthand_pos", False, [c + m for c, m in zip(hand, move)], shoulder, q, centre)
	jam_aim(geo, pose, "righthand_pos", True, grip_fist, grip_shoulder, q, centre)
	if cant > 0:
		turned = apply(q, centre)
		shift = [c - u for c, u in zip(centre, turned)]
		root = b["root"]
		own = mul(rz(root.rotation[2]), mul(ry(root.rotation[1]), rx(root.rotation[0])))
		r = pose.rot.get("root")
		if r:
			own = mul(own, euler_rot(*r))
		if "root" in pose.extra:
			own = mul(own, pose.extra["root"])
		shift = list(apply(own, shift))
		o = pose.offset.get("root", [0.0, 0.0, 0.0])
		pose.offset["root"] = [o[i] + shift[i] for i in range(3)]
		pose.extra["root"] = mul(pose.extra.get("root", ident()), q)


# ---- drawing --------------------------------------------------------------------------------------------------------


def clip_near(pts, zmax):
	"""The polygon {@code pts} cut to the part in front of the plane z = zmax (Sutherland-Hodgman)."""
	out = []
	for i, a in enumerate(pts):
		b = pts[(i + 1) % len(pts)]
		ain, bin_ = a[2] <= zmax, b[2] <= zmax
		if ain:
			out.append(a)
		if ain != bin_:
			f = (zmax - a[2]) / (b[2] - a[2])
			out.append(tuple(a[k] + (b[k] - a[k]) * f for k in range(3)))
	return out


class Canvas:
	"""Coloured quads in view space (camera at 0, looking down -z), sorted far to near and filled."""

	def __init__(self, w, h, fov=70.0, ortho=None):
		self.w, self.h = w, h
		self.f = (h / 2) / math.tan(math.radians(fov) / 2)
		self.ortho = ortho
		self.quads = []

	def project(self, p):
		x, y, z = p
		if self.ortho:
			return self.w / 2 + x * self.ortho, self.h / 2 - y * self.ortho
		d = max(1e-4, -z)
		return self.w / 2 + self.f * x / d, self.h / 2 - self.f * y / d

	NEAR = 0.05

	def quad(self, pts, colour, out):
		ln = math.sqrt(sum(x * x for x in out)) or 1.0
		n = [x / ln for x in out]
		centre = [sum(p[i] for p in pts) / len(pts) for i in range(3)]
		if not self.ortho:
			# the camera's near plane cuts the face (as the game's does), it doesn't drop it
			pts = clip_near(pts, -self.NEAR)
			if len(pts) < 3:
				return
			if centre[2] > -self.NEAR:
				centre = [sum(p[i] for p in pts) / len(pts) for i in range(3)]
		view = [0, 0, 1] if self.ortho else [-c for c in centre]
		facing = sum(n[i] * view[i] for i in range(3))
		light = 0.55 + 0.45 * max(0.0, n[0] * -0.3 + n[1] * 0.8 + n[2] * 0.5)
		shade = tuple(max(0, min(255, int(ch * light))) for ch in colour[:3])
		depth = centre[2] if not self.ortho else centre[2]
		self.quads.append((depth, [self.project(p) for p in pts], shade + (colour[3] if len(colour) > 3 else 255,), facing))

	def draw(self, img):
		dr = ImageDraw.Draw(img, "RGBA")
		for depth, pts, colour, facing in sorted(self.quads, key=lambda q: q[0]):
			if facing <= 0 or colour[3] == 0:
				continue
			dr.polygon(pts, fill=colour)


def face_uv(cube, face, tw, th):
	"""The texture rectangle (u, v, du, dv in texels) of one face of a cube: per-face uv, or box uv."""
	uv = cube.get("uv", [0, 0])
	if isinstance(uv, dict):
		f = uv.get(face)
		if not f:
			return None
		u, v = f["uv"]
		du, dv = f.get("uv_size", [0, 0])
		return u, v, du, dv
	w, h, d = cube["size"]
	u, v = uv
	return {"north": (u + d, v + d, w, h), "south": (u + 2 * d + w, v + d, w, h), "east": (u, v + d, d, h),
			"west": (u + d + w, v + d, d, h), "up": (u + d, v, w, d), "down": (u + d + w, v + d, w, -d)}[face]


def texel(tex, u, v):
	w, h = tex.size
	x = max(0, min(w - 1, int(math.floor(u))))
	y = max(0, min(h - 1, int(math.floor(v))))
	return tex.getpixel((x, y))


# the corners of each face in the box's own 0..1 cube, ordered so that u runs from the first corner to the second and
# v from the first to the fourth
FACES = {
	"north": [(1, 1, 0), (0, 1, 0), (0, 0, 0), (1, 0, 0)],
	"south": [(0, 1, 1), (1, 1, 1), (1, 0, 1), (0, 0, 1)],
	"east": [(0, 1, 0), (0, 1, 1), (0, 0, 1), (0, 0, 0)],
	"west": [(1, 1, 1), (1, 1, 0), (1, 0, 0), (1, 0, 1)],
	"up": [(1, 1, 1), (0, 1, 1), (0, 1, 0), (1, 1, 0)],
	"down": [(1, 0, 0), (0, 0, 0), (0, 0, 1), (1, 0, 1)],
}


def draw_box(canvas, m, lo, hi, colour_at, steps):
	"""A box from lo to hi (part-local blocks, y down as TaCZ has it) through m; colour_at(face, fu, fv) per cell."""
	mid = apply(m, [(lo[k] + hi[k]) / 2 for k in range(3)])
	for face, corners in FACES.items():
		nu, nv = steps(face)
		pts = [(lo[0] + (hi[0] - lo[0]) * c[0], hi[1] - (hi[1] - lo[1]) * c[1], lo[2] + (hi[2] - lo[2]) * c[2]) for c in corners]
		fc = apply(m, [sum(p[k] for p in pts) / 4 for k in range(3)])
		out = [fc[k] - mid[k] for k in range(3)]
		for i in range(nu):
			for j in range(nv):
				def at(a, b):
					top = [pts[0][k] + (pts[1][k] - pts[0][k]) * a for k in range(3)]
					bot = [pts[3][k] + (pts[2][k] - pts[3][k]) * a for k in range(3)]
					return apply(m, [top[k] + (bot[k] - top[k]) * b for k in range(3)])
				a0, a1, b0, b1 = i / nu, (i + 1) / nu, j / nv, (j + 1) / nv
				colour = colour_at(face, (i + 0.5) / nu, (j + 0.5) / nv)
				if colour is None or colour[3] < 8:
					continue
				canvas.quad([at(a0, b0), at(a1, b0), at(a1, b1), at(a0, b1)], colour, out)


def render_part(canvas, geo, bone, m, pose, tex, hide, arm_skin):
	if bone.name in hide:
		return
	x, y, z = geo.local(bone)
	off = pose.offset.get(bone.name, [0.0, 0.0, 0.0])
	m = mul(m, tr(*off))
	m = mul(m, tr(x / 16.0, y / 16.0, z / 16.0))
	m = mul(m, mul(rz(bone.rotation[2]), mul(ry(bone.rotation[1]), rx(bone.rotation[0]))))
	r = pose.rot.get(bone.name)
	if r:
		m = mul(m, euler_rot(*r))
	if bone.name in pose.extra:
		m = mul(m, pose.extra[bone.name])
	s = pose.scale.get(bone.name, [1.0, 1.0, 1.0])
	m = mul(m, sc(*s))
	if bone.name in ("righthand_pos", "lefthand_pos"):
		if arm_skin is not None:
			draw_arm(canvas, mul(m, rz(math.pi)), bone.name == "righthand_pos", arm_skin)
		return
	if abs(s[0]) < 1e-4 and abs(s[1]) < 1e-4 and abs(s[2]) < 1e-4:
		return
	for cube in bone.cubes:
		draw_cube(canvas, geo, bone, cube, m, tex)
	for child in bone.children:
		render_part(canvas, geo, child, m, pose, tex, hide, arm_skin)


def draw_cube(canvas, geo, bone, cube, m, tex):
	ox, oy, oz = cube["origin"]
	w, h, d = cube["size"]
	inf = cube.get("inflate", 0.0)
	px, py, pz = bone.pivot
	if "rotation" in cube:
		cx, cy, cz = cube.get("pivot", [0, 0, 0])
		r = [math.radians(v) for v in cube["rotation"]]
		m = mul(m, tr((cx - px) / 16.0, (py - cy) / 16.0, (cz - pz) / 16.0))
		m = mul(m, mul(rz(r[2]), mul(ry(r[1]), rx(r[0]))))
		px, py, pz = cx, cy, cz
	x0, y0, z0 = ox - px, py - oy - h, oz - pz
	lo = ((x0 - inf) / 16.0, (y0 - inf) / 16.0, (z0 - inf) / 16.0)
	hi = ((x0 + w + inf) / 16.0, (y0 + h + inf) / 16.0, (z0 + d + inf) / 16.0)

	def rect(face):
		return face_uv(cube, face, geo.tw, geo.th)

	def steps(face):
		r = rect(face)
		if r is None or tex is None:
			return 1, 1
		return max(1, min(12, int(math.ceil(abs(r[2]) - 1e-6)))), max(1, min(12, int(math.ceil(abs(r[3]) - 1e-6))))

	def colour_at(face, fu, fv):
		r = rect(face)
		if r is None:
			return None
		if tex is None:
			return (150, 150, 150, 255)
		u, v, du, dv = r
		sx, sy = tex.size[0] / geo.tw, tex.size[1] / geo.th
		return texel(tex, (u + du * fu) * sx, (v + dv * fv) * sy)

	draw_box(canvas, m, lo, hi, colour_at, steps)


def draw_arm(canvas, m, right, skin):
	"""Vanilla's first-person arm (AvatarRenderer.renderHand): wide arm, pivot (-5, 2, 0) or (5, 2, 0), z rotation 0.1."""
	px = -5.0 if right else 5.0
	m = mul(m, tr(px / 16.0, 2 / 16.0, 0.0))
	m = mul(m, rz(0.1 if right else -0.1))
	x0 = -3.0 if right else -1.0
	lo = (x0 / 16.0, -2 / 16.0, -2 / 16.0)
	hi = ((x0 + 4) / 16.0, 10 / 16.0, 2 / 16.0)

	def colour_at(face, fu, fv):
		# a ModelPart is y down: the arm hangs from its shoulder (y -2, "up") to its fist (y 10, "down")
		if face == "down":
			return skin["fist"]
		if face == "up":
			return skin["sleeve"]
		return skin["sleeve"] if fv < 0.45 else skin["skin"]

	draw_box(canvas, m, lo, hi, colour_at, lambda face: (2, 16))


SKIN = {"skin": (214, 170, 132, 255), "fist": (190, 146, 110, 255), "sleeve": (66, 82, 120, 255)}


def node_inverse(geo, name):
	"""FirstPersonRenderGunEvent.getPositioningNodeInverse for the path to node {@code name}."""
	m = ident()
	for bone in reversed(geo.path(name)):
		m = mul(m, rx(-bone.rotation[0]))
		m = mul(m, ry(-bone.rotation[1]))
		m = mul(m, rz(-bone.rotation[2]))
		x, y, z = geo.local(bone)
		if bone.parent:
			m = mul(m, tr(-x / 16.0, -y / 16.0, -z / 16.0))
		else:
			m = mul(m, tr(-x / 16.0, 1.5 - y / 16.0, -z / 16.0))
	return m


def first_person(geo, node):
	"""GunItemRendererWrapper.renderFirstPerson: up 1.5, turned over, the view node's inverse (about y 1.5)."""
	m = mul(tr(0, 1.5, 0), rz(math.pi))
	return mul(m, mul(tr(0, 1.5, 0), mul(node_inverse(geo, node), tr(0, -1.5, 0))))


def positioned(geo, node, scale=(1.0, 1.0, 1.0)):
	"""GunItemRendererWrapper.renderByItem for ground/fixed/third person: the node's inverse, then the display scale."""
	m = mul(tr(0.5, 2.0, 0.5), sc(-1, -1, 1))
	m = mul(m, tr(0, 1.5, 0))
	for bone in reversed(geo.path(node)):
		m = mul(m, rx(-bone.rotation[0]))
		m = mul(m, ry(-bone.rotation[1]))
		m = mul(m, rz(-bone.rotation[2]))
		x, y, z = geo.local(bone)
		if bone.parent:
			m = mul(m, tr(-x * scale[0] / 16.0, -y * scale[1] / 16.0, -z * scale[2] / 16.0))
		else:
			m = mul(m, tr(-x * scale[0] / 16.0, (1.5 - y / 16.0) * scale[1], -z * scale[2] / 16.0))
	m = mul(m, tr(0, -1.5, 0))
	m = mul(m, tr(0, 1.5, 0))
	m = mul(m, sc(*scale))
	return mul(m, tr(0, -1.5, 0))


# Where the "lock" close-up is centred (a Bedrock point on the gun): a flintlock's cock, frizzen and pan; a caller can move
# it (gen_tacz_flintlocks puts it on the handgonne's touch-hole)
LOCK_CENTRE = (-1.5, 10.5, 1.5)


def render_view(geo, tex, pose, view, size, fov=70.0, display_scale=None, hold="default"):
	w, h = size
	img = Image.new("RGBA", size, (150, 172, 196, 255))
	if view in ("fp", "aim", "out"):
		canvas = Canvas(w, h, fov)
		m = first_person(geo, "iron_view" if view == "aim" else "idle_view")
		if view == "out":
			# the same first-person scene seen from outside, front-right and a little above (to check where the hands
			# hold): turned about a point half a block ahead of the eye, and backed off
			pivot = (0.05, -0.2, -0.7)
			cam = mul(tr(0, 0, -1.7), mul(rx(math.radians(18)), mul(ry(math.radians(-70)), tr(-pivot[0], -pivot[1], -pivot[2]))))
			m = mul(cam, m)
			canvas = Canvas(w, h, 50.0)
		for root in geo.roots:
			if root.name in ("camera", "view", "positioning"):
				continue
			render_part(canvas, geo, root, m, pose, tex, set(), SKIN)
	elif view in ("side", "lock"):
		canvas = Canvas(w, h, ortho=w / 1.9 if view == "side" else w * 1.4)
		# the bare model from its right side (the lock side), muzzle to the left, centred; "lock" is a close-up on the
		# lock (the middle of its cock, frizzen and pan) with the hands left out
		m = mul(ry(-math.pi / 2), mul(sc(1, -1, 1), tr(0, -1.5, 0)))
		m = mul(rx(0), m)
		m = mul(tr(0, 0.0, -5), mul(ry(math.pi), m))
		hide = {"righthand", "lefthand"} if view == "lock" else set()
		for root in geo.roots:
			if root.name in ("camera", "view", "positioning"):
				continue
			render_part(canvas, geo, root, m, pose, tex, hide, None)
		if view == "side":
			centre(canvas, w, h)
		else:
			rest = Pose()
			p = point_on(geo, rest, "gun", LOCK_CENTRE, m)
			x, y = canvas.project(p)
			canvas.quads = [(d, [(a + w / 2 - x, b + h / 2 - y) for a, b in pts], c, f) for d, pts, c, f in canvas.quads]
	else:
		canvas = Canvas(w, h, 50.0)
		third_person(canvas, geo, tex, pose, view, display_scale or {}, hold)
	canvas.draw(img)
	return img


def point_on(geo, pose, bone, p, m):
	"""A Bedrock-space point on {@code bone}, through the pose and the transform {@code m} the roots are drawn with."""
	for b in geo.path(bone):
		x, y, z = geo.local(b)
		m = mul(m, tr(*pose.offset.get(b.name, [0.0, 0.0, 0.0])))
		m = mul(m, tr(x / 16.0, y / 16.0, z / 16.0))
		m = mul(m, mul(rz(b.rotation[2]), mul(ry(b.rotation[1]), rx(b.rotation[0]))))
		r = pose.rot.get(b.name)
		if r:
			m = mul(m, euler_rot(*r))
		if b.name in pose.extra:
			m = mul(m, pose.extra[b.name])
		m = mul(m, sc(*pose.scale.get(b.name, [1.0, 1.0, 1.0])))
	px, py, pz = geo.bones[bone].pivot
	return apply(m, ((p[0] - px) / 16.0, (py - p[1]) / 16.0, (p[2] - pz) / 16.0))


def centre(canvas, w, h):
	xs = [p[0] for q in canvas.quads for p in q[1]]
	ys = [p[1] for q in canvas.quads for p in q[1]]
	if not xs:
		return
	dx = w / 2 - (min(xs) + max(xs)) / 2
	dy = h / 2 - (min(ys) + max(ys)) / 2
	canvas.quads = [(d, [(x + dx, y + dy) for x, y in pts], c, f) for d, pts, c, f in canvas.quads]


# ---- third person ---------------------------------------------------------------------------------------------------
# A player (wide model, y up, 1/16 blocks) standing at the origin facing -z, seen from the front-right; the right arm
# raised to the shoulder the way TaCZ's rifle_default third-person pose holds a long gun (both arms forward, the right
# hand at the cheek, the left out along the stock). The gun hangs from the right hand as vanilla's ItemInHandLayer
# hangs an item (the arm's end, turned -90 about x and 180 about y, 1/16 in and 2/16 down... then TaCZ's item display
# and its thirdperson_hand node).

PLAYER = {
	"body": ((-4, 12, -2), (4, 24, 2), (60, 90, 140, 255)),
	"head": ((-4, 24, -4), (4, 32, 4), (196, 150, 112, 255)),
	"right_leg": ((-4, 0, -2), (0, 12, 2), (50, 50, 90, 255)),
	"left_leg": ((0, 0, -2), (4, 12, 2), (50, 50, 90, 255)),
}


# a gun display's third_person_animation for a pistol held in one hand (Jaymo's Powers registers it with TaCZ)
HOLD_ONE_HAND = "jaymospowers_one_hand"
TPR_YAW = 70


def third_person(canvas, geo, tex, pose, view, display_scale, hold="default"):
	# camera: 3.2 blocks back, at chest height, looking at the player from the front-right
	# ("tpr": from the right, behind the shoulder, to see the gun hand; "tpb"/"tprb": the same with a pistol in each
	# hand, a brace, both held out: TaczOneHand and TaczTwinPistolHandMixin)
	brace = view in ("tpb", "tprb") and hold == HOLD_ONE_HAND
	view = {"tpb": "tp", "tprb": "tpr"}.get(view, view)
	yaw = math.radians(-125 if view == "tp" else TPR_YAW if view == "tpr" else -90)
	cam = mul(tr(0, -0.15, -3.3), mul(rx(math.radians(12)), mul(ry(yaw), tr(0, -1.4, 0))))
	if view == "ground":
		cam = mul(tr(0, -0.1, -1.6), mul(rx(math.radians(35)), mul(ry(math.radians(-60)), tr(-0.5, -0.1, -0.5))))
		m = mul(cam, positioned(geo, "ground", display_scale.get("ground", (1, 1, 1))))
		for root in geo.roots:
			if root.name in ("camera", "view", "positioning"):
				continue
			render_part(canvas, geo, root, m, pose, tex, set(), None)
		# the block it lies on
		draw_box(canvas, mul(cam, tr(0, 0, 0)), (0, -1, 0), (1, 0, 1), lambda f, u, v: (110, 150, 80, 255), lambda f: (4, 4))
		return
	for name, (lo, hi, colour) in PLAYER.items():
		draw_box(canvas, cam, [v / 16 for v in lo], [v / 16 for v in hi], lambda f, u, v, c=colour: c, lambda f: (1, 2))
	# arms: shoulder pivots (-5, 22, 0) and (5, 22, 0), y up; the pose turns them forward (x), across (y), out (z)
	arms = {"right": ((-5, 22, 0), (-90.0, -8.0, 0.0)), "left": ((5, 22, 0), (-82.0, 38.0, 0.0))}
	if hold == HOLD_ONE_HAND:
		# Jaymo's Powers' one-handed hold (TaczOneHand): the right arm out straight, the left down at the side
		arms = {"right": ((-5, 22, 0), (-88.0, -4.0, 0.0)), "left": ((5, 22, 0), (-88.0, 4.0, 0.0) if brace else (0.0, 0.0, -4.0))}
	for side, (piv, (ax, ay, az)) in arms.items():
		m = mul(cam, tr(piv[0] / 16, piv[1] / 16, piv[2] / 16))
		# a ModelPart turns z-y-x; its x and y here are the y-down part's, so negate for y up
		m = mul(m, mul(rz(math.radians(-az)), mul(ry(math.radians(-ay)), rx(math.radians(ax)))))
		x0 = -3 if side == "right" else -1
		draw_box(canvas, m, (x0 / 16, -10 / 16, -2 / 16), ((x0 + 4) / 16, 2 / 16, 2 / 16),
				 lambda f, u, v: (60, 90, 140, 255) if v < 0.5 else (196, 150, 112, 255), lambda f: (1, 3))
		if side == "right" or brace:
			# ItemInHandLayer: the arm's own transform, then rotate x -90, y 180, translate (1/16 left for the right
			# hand... (-1/16 for the right arm, +1/16 for the left), 2/16, -10/16) in the y-down part; here y up
			hand = mul(m, sc(1, -1, 1))
			hand = mul(hand, rx(math.radians(-90)))
			hand = mul(hand, ry(math.pi))
			hand = mul(hand, tr((-1 if side == "right" else 1) / 16, 2 / 16, -10 / 16))
			# TaCZ's modern_kinetic_gun item model draws itself (builtin): its display context transform is the
			# vanilla default for a 3D item, then renderByItem (centred on the block: -0.5)
			hand = mul(hand, tr(-0.5, -0.5, -0.5))
			gm = mul(hand, positioned(geo, "thirdperson_hand", display_scale.get("thirdperson", (1, 1, 1))))
			for root in geo.roots:
				if root.name in ("camera", "view", "positioning"):
					continue
				render_part(canvas, geo, root, gm, pose, tex, {"lefthand", "righthand"}, None)


# ---- the sheet ------------------------------------------------------------------------------------------------------


def parse(spec):
	view, _, rest = spec.partition(":")
	layers = []
	for part in rest.split("+") if rest else []:
		name, _, t = part.partition("@")
		layers.append((name, float(t or 0)))
	return view, layers


def main(argv):
	if len(argv) < 4:
		raise SystemExit(__doc__)
	assets, gun, out = argv[1], argv[2], argv[3]
	specs = argv[4:]
	ns = os.path.basename(os.path.normpath(assets))
	display = load_json(os.path.join(assets, "display", "guns", f"{gun}_display.json"))
	model = display["model"].split(":", 1)[1]
	texture = display["texture"].split(":", 1)[1]
	geo = Geo(os.path.join(assets, "geo_models", model + ".json"))
	tex_path = os.path.join(assets, "textures", texture + ".png")
	tex = Image.open(tex_path).convert("RGBA") if os.path.exists(tex_path) else None
	anims = load_json(os.path.join(assets, "animations", display["animation"].split(":", 1)[1] + ".animation.json"))["animations"]
	zoom_fov = float(display.get("zoom_model_fov", 70))
	scales = display.get("transform", {}).get("scale", {})
	if not specs:
		specs = ["fp:static_idle@0", "aim:static_idle@0", "fp:static_idle@0+static_bolt_caught@0+shoot@0.03",
				 "fp:static_idle@0+static_bolt_caught@0", "tp:static_idle@0", "ground:static_idle@0"]
	frames = []
	for spec in specs:
		view, layers = parse(spec)
		pose = build_pose(anims, layers or [("static_idle", 0)], geo, jam_style(assets, gun))
		img = render_view(geo, tex, pose, view, (480, 270), zoom_fov if view == "aim" else 70.0, scales,
						  display.get("third_person_animation", "default"))
		frames.append((spec, img))
	cols = 3 if len(frames) > 2 else len(frames)
	rows = (len(frames) + cols - 1) // cols
	sheet = Image.new("RGBA", (480 * cols, 290 * rows), (30, 30, 34, 255))
	dr = ImageDraw.Draw(sheet)
	try:
		font = ImageFont.load_default()
	except OSError:
		font = None
	for i, (spec, img) in enumerate(frames):
		x, y = (i % cols) * 480, (i // cols) * 290
		sheet.paste(img, (x, y + 20))
		dr.text((x + 6, y + 4), spec, fill=(235, 235, 235, 255), font=font)
	sheet.convert("RGB").save(out)
	print(out)


if __name__ == "__main__":
	main(sys.argv)

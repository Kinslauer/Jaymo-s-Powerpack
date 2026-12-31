"""Bake Xanu from Black Reef v2 for the pack's animated Blockbench renderer.

Runs with Python's standard library alone. Body dimensions, paint and pivots
come from the film's king2 rig. Front locks, back mane and mantle ribbons are
two-segment chains driven by a traveling rooftop wind wave, and the ember and
seams bake into an emissive mask.
"""

import base64
import json
import math
import struct
import uuid
import zlib
from pathlib import Path


class Vec:
    __slots__ = ("x", "y", "z")

    def __init__(self, x, y, z):
        self.x = float(x)
        self.y = float(y)
        self.z = float(z)

    def __add__(self, o):
        return Vec(self.x + o.x, self.y + o.y, self.z + o.z)

    def __sub__(self, o):
        return Vec(self.x - o.x, self.y - o.y, self.z - o.z)

    def __mul__(self, k):
        return Vec(self.x * k, self.y * k, self.z * k)

    __rmul__ = __mul__

    def rgb(self):
        return (
            max(0, min(255, int(self.x * 285))),
            max(0, min(255, int(self.y * 285))),
            max(0, min(255, int(self.z * 285))),
            255,
        )


def V(x, y, z):
    return Vec(x, y, z)


class Canvas:
    """Minimal RGBA image buffer with pure-Python PNG export."""

    def __init__(self, w, h):
        self.w = w
        self.h = h
        self.buf = bytearray(w * h * 4)

    def putpixel(self, xy, rgba):
        i = (xy[1] * self.w + xy[0]) * 4
        self.buf[i : i + 4] = bytes(rgba)

    def save(self, path):
        raw = bytearray()
        stride = self.w * 4
        for row_y in range(self.h):
            raw.append(0)
            start = row_y * stride
            raw.extend(self.buf[start : start + stride])

        def chunk(tag, data):
            crc = zlib.crc32(tag + data) & 0xFFFFFFFF
            return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", crc)

        ihdr = struct.pack(">IIBBBBB", self.w, self.h, 8, 6, 0, 0, 0)
        png = (
            b"\x89PNG\r\n\x1a\n"
            + chunk(b"IHDR", ihdr)
            + chunk(b"IDAT", zlib.compress(bytes(raw), 9))
            + chunk(b"IEND", b"")
        )
        path.write_bytes(png)


PALE, SHADE, INK, INK2, HAIRC = (
    V(0.43, 0.41, 0.435),
    V(0.4, 0.37, 0.42),
    V(0.03, 0.027, 0.04),
    V(0.075, 0.065, 0.095),
    V(0.8, 0.81, 0.9),
)


def h2(*a):
    return (
        math.sin(sum((v * k for v, k in zip(a, (12.9898, 78.233, 37.719, 9.17)))) + 4.1)
        * 43758.5453
        % 1
    )


root = Path(__file__).resolve().parents[1] / "src/main/resources/assets/jaymospowers"
tex = root / "textures/entity/symbiote_models"
im = Canvas(256, 256)
glow = Canvas(256, 256)
groups = {}
nodes = {}
elements = []
x = y = 1
row = 0


def uid(k):
    return str(uuid.uuid5(uuid.NAMESPACE_URL, "jaymos:xanu/" + str(k)))


def bone(name, org, parent=None):
    groups[name] = {"uuid": uid(name), "name": name, "origin": [round(v, 3) for v in org]}
    nodes[name] = {"uuid": uid(name), "children": []}
    if parent:
        nodes[parent]["children"].append(nodes[name])


bone("waist", [0, 16, 0])
bone("body", [0, 20, 0], "waist")
bone("head", [0, 31.5, -0.5], "body")
for g, s in ((1, "right"), (-1, "left")):
    bone(s + "_arm", [g * 7.6, 28.5, 0], "body")
    bone(s + "_forearm", [g * 9.4, 22.5, 0], s + "_arm")
    bone(s + "_leg", [g * 2.9, 16, 0], "waist")
    bone(s + "_shin", [g * 2.9, 8, 0], s + "_leg")


def bx(bone_name, c, s, paint, taper=1, rotation=(0, 0, 0)):
    global x, y, row
    cx, cy, cz = float(c[0]), float(c[1]), float(c[2])
    sx, sy, sz = float(s[0]) * (1 + taper) / 2, float(s[1]), float(s[2])
    n = uid(len(elements))
    nodes[bone_name]["children"].append(n)
    faces = {}
    for f, k in enumerate(("south", "north", "east", "west", "up", "down")):
        w, h = [
            max(1, round(v))
            for v in (
                (sx, sy) if f < 2 else (sz, sy) if f < 4 else (sx, sz)
            )
        ]
        if bone_name == "head" and s[1] == 7.4:
            w = h = 8
        if x + w >= 256:
            x = 1
            y += row + 2
            row = 0
        assert y + h < 256, f"Atlas overflow at y={y}, h={h}"
        for j in range(h):
            for i in range(w):
                a = paint(f, i, j, w, h)
                if a is None:
                    continue
                if isinstance(a, Vec):
                    rgb = a.rgb()
                    emissive = False
                else:
                    rgb = (
                        max(0, min(255, int(a[0] * 285))),
                        max(0, min(255, int(a[1] * 285))),
                        max(0, min(255, int(a[2] * 285))),
                        255,
                    )
                    emissive = len(a) > 3
                im.putpixel((x + i, y + j), rgb)
                if emissive:
                    glow.putpixel((x + i, y + j), rgb)
        faces[k] = {"uv": [x, y, x + w, y + h], "texture": 0}
        x += w + 2
        row = max(row, h)
    elements.append(
        {
            "uuid": n,
            "name": bone_name,
            "type": "cube",
            "from": [round(cx - sx / 2, 3), round(cy - sy / 2, 3), round(cz - sz / 2, 3)],
            "to": [round(cx + sx / 2, 3), round(cy + sy / 2, 3), round(cz + sz / 2, 3)],
            "rotation": list(rotation),
            "origin": [round(cx, 3), round(cy, 3), round(cz, 3)],
            "faces": faces,
        }
    )


def skin(k, *s):
    return PALE * (k * (0.95 + 0.09 * h2(*s)))


def ink(k, *s):
    return (INK + (INK2 - INK) * h2(*s)) * k


FACE_ = [
    "pppppppp",
    "pdppppdp",
    "pkdppdkp",
    "sskddkss",
    "pkrssrkp",
    "pspppPsp",
    "pspmmpsp",
    "ssppppss",
]


def head(f, u, v, nu, nv):
    if f != 1:
        return skin(0.9, u, v, f)
    c = FACE_[min(v, 7)][min(u, 7)]
    return (
        {
            "p": skin(1.02, u, v),
            "P": skin(1.02, u, v),
            "k": V(0.03, 0.02, 0.035),
            "d": skin(0.5, u, v),
            "s": skin(0.72, u, v),
            "m": V(0.17, 0.1, 0.13),
        }.get(c, None)
        if c != "r"
        else (1.0, 0.12, 0.1, 1.8)
    )


def chest(f, u, v, nu, nv):
    if f == 0:
        d = abs(u + 0.5 - nu / 2)
        return ink(1.5 if d < 1 and v % 2 else 1.0, u, v, 7)
    if f != 1:
        return ink(1.0, u, v, f) if f != 4 else skin(0.9, u, v)
    d = abs(u + 0.5 - nu / 2)
    open_ = d < 4.6 - 0.3 * v or v < 1
    if not open_:
        return ink(1.6 if d < 5.6 - 0.3 * v and h2(u, v) > 0.4 else 1.0, u, v, 3)
    if v in (6,) and d > 0.6:
        return skin(0.7, u, v)
    if d < 0.6:
        return skin(0.8, u, v)
    if h2(u * 3, v * 5) > 0.86 and v > 1:
        return ink(2.2, u, v)
    return skin(1.08 if v in (2, 3) else 0.98, u, v)


def belly(f, u, v, nu, nv):
    d = abs(u + 0.5 - nu / 2)
    if f == 1 and d < 3.1 - 0.15 * v:
        return skin(0.72 if d < 0.6 or v % 3 == 2 else 0.98, u, v, 2)
    return ink(1.3 if (u + v) % 4 == 0 else 1.0, u, v, 5)


def arm(side):
    def p(f, u, v, nu, nv):
        if v < 5:
            edge = v > 3 - 2 * h2(u, f)
            return (
                skin(1.05 if v < 2 else 0.95, u, v, f)
                if f in (1, 2, 3, 0, 4) and (not edge)
                else ink(1.3, u, v, f)
            )
        return ink(1.2 if (v + u) % 3 == 0 else 0.9, u, v, f)

    return p


def dark(k=1.0):
    def p(f, u, v, nu, nv):
        e = 1.7 if u in (0, nu - 1) and f < 2 or v == 0 else 1.0
        return ink(k * e, u, v, f)

    return p


def leg(f, u, v, nu, nv):
    return ink(1.8 if f == 1 and u in (1, nu - 2) and v % 4 else 1.0, u, v, f)


def hairp(f, u, v, nu, nv):
    return HAIRC * ((0.74 + 0.26 * h2(u * 1.7, 1, f)) * (1 - 0.05 * (v % 3 == 0)))


def make():
    H = 35.5
    bx("head", (0, H, -0.5), (6.4, 7.4, 6.6), head, 0.88)
    bx("head", (0, H - 3.3, -3.4), (3.2, 1.2, 0.7), lambda *a: skin(0.98, *a[:3]))
    bx("head", (0, H - 0.3, -3.75), (0.9, 1.5, 0.5), lambda *a: skin(1.0, *a[:3]))
    bx("head", (0, H + 3.7, -0.1), (7.6, 1.7, 7.6), hairp, 1.0)
    bx("head", (0, H + 4.5, 0.4), (5.6, 0.9, 5.6), hairp)
    bx("head", (0, H + 0.2, 3.1), (7.4, 7.2, 1.7), hairp)
    for g in (1, -1):
        bx("head", (g * 3.5, H + 0.8, 0.9), (1.0, 6.4, 5.2), hairp)
        bx("head", (g * 2.5, H + 3.1, -3.9), (2.4, 1.0, 0.8), hairp)
        bx("head", (g * 3.3, H + 2.0, -3.7), (0.8, 3.2, 0.9), hairp)
    bx("body", (0, 30.8, 0), (5.2, 3.0, 5.2), lambda f, u, v, a, b: skin(0.86, u, v, f))
    bx(
        "body",
        (0, 30.0, 0.6),
        (11.0, 1.6, 5.4),
        lambda f, u, v, a, b: skin(0.95, u, v, f) if f in (1, 4) else ink(1.0, u, v, f),
    )
    bx("body", (0, 25.0, 0), (14.6, 9.0, 7.4), chest, 0.84)
    for g in (1, -1):
        bx(
            "body",
            (g * 3.0, 26.2, -3.9),
            (5.2, 4.0, 1.1),
            lambda f, u, v, a, b: skin(1.1 - 0.07 * v, u, v, f),
            0.92,
        )
    bx("waist", (0, 18.4, 0), (10.6, 5.4, 6.0), belly, 0.92)
    bx("waist", (0, 15.7, 0), (11.4, 2.4, 6.6), dark(1.4))
    for g, s in ((1, "right"), (-1, "left")):
        bx(
            s + "_arm",
            (g * 9.4, 27.2, 0),
            (6.4, 5.6, 6.6),
            lambda f, u, v, a, b: (
                skin(1.06 - 0.03 * v, u, v, f)
                if v < 4 - 2 * h2(u, f, 3)
                else ink(1.3, u, v, f)
            ),
            0.86,
        )
        bx(s + "_arm", (g * 9.4, 24.0, 0), (5.2, 5.0, 5.4), arm(g), 0.9)
        bx(s + "_forearm", (g * 9.4, 19.6, -0.1), (5.4, 6.6, 5.6), dark(1.1), 0.72)
        bx(s + "_forearm", (g * 11.6, 20.6, 0.6), (1.2, 5.0, 2.4), dark(2.0), 0.5)
        bx(s + "_forearm", (g * 9.4, 15.0, -0.3), (4.2, 3.4, 4.6), dark(1.5), 0.86)
        bx(s + "_leg", (g * 3.0, 12.0, 0), (5.8, 8.4, 6.4), leg, 0.82)
        bx(s + "_shin", (g * 3.0, 4.8, 0.2), (4.8, 7.0, 5.4), leg, 0.82)
        bx(s + "_shin", (g * 3.0, 7.8, -2.7), (3.4, 2.6, 1.4), dark(2.1), 0.7)
        bx(s + "_shin", (g * 3.0, 0.9, -0.9), (4.8, 1.8, 7.6), dark(1.4))


make()
for g in (1, -1):
    s = "right" if g == 1 else "left"
    for bonepart, xx, yy, zz in [
        ("_forearm", 9.4, 20, -2.98),
        ("_leg", 3.4, 12, -3.28),
        ("_shin", 3.4, 4, -2.59),
    ]:
        for j in range(2):
            bx(
                s + bonepart,
                (g * xx, yy + 1.35 - j * 2.7, zz),
                (0.21, 3, 0.16),
                lambda *a: (0.85, 0.26, 0.13, 1),
                rotation=(0, 0, g * (21 if j == 0 else -21)),
            )
    # Front/side locks: all four frame the temples and sweep organically back past the cheekbones/shoulders in the wind.
    for i in range(4):
        root_name = f"lock{g}_{i}"
        tip_name = f"lock{g}_{i}_tip"
        rz0 = -4.25 + i * 0.62
        rx0 = 3.65 + i * 0.46
        bone(root_name, [g * rx0, 38.0 + i * 0.16, rz0], "head")
        bone(tip_name, [g * (rx0 + 0.72), 30.6 + i * 0.22, rz0 + 0.15], root_name)
        segs = [
            (rx0 + 0.15, 35.9, rz0 - 0.12, 1.20, 5.1, -2, 8),
            (rx0 + 0.52, 32.1, rz0 + 0.08, 1.08, 4.7, -5, 5),
            (rx0 + 0.85, 28.2, rz0 + 0.42, 0.90, 4.5, -9, 1),
            (rx0 + 1.02, 24.5, rz0 + 1.05, 0.64, 3.8, -13, -2),
            (rx0 + 1.05, 21.5, rz0 + 1.85, 0.40, 2.7, -16, -2),
        ]
        for j, (xx, yy, zz, ww, hh, seg_rx, seg_rz) in enumerate(segs):
            target = root_name if j < 2 else tip_name
            bx(
                target,
                (g * xx, yy + i * 0.30, zz),
                (ww, hh, 0.55),
                lambda *a, i=i, j=j: HAIRC * (0.98 - 0.08 * i - 0.055 * j),
                rotation=(seg_rx, 0, g * seg_rz),
            )
    # Back mane: two-segment white-to-black curtains streaming behind the shoulders.
    for i in range(5):
        root_name = f"mane{g}_{i}"
        tip_name = f"mane{g}_{i}_tip"
        bone(root_name, [g * (0.55 + i * 0.92), 36.2, 3.45], "head")
        bone(tip_name, [g * (0.65 + i * 0.96), 24.4 + i * 0.25, 5.45 + i * 0.18], root_name)
        for j in range(4):
            target = root_name if j < 2 else tip_name
            bx(
                target,
                (
                    g * (0.48 + i * 0.95 + j * 0.08),
                    33.8 - j * 5.8 + i * 0.32,
                    4.45 + j * 1.08 + i * 0.18,
                ),
                (1.75 - j * 0.18, 6.5, 0.9),
                lambda *a, i=i, j=j: (
                    HAIRC * (0.96 - i * 0.045 - j * 0.05) if j < 3 else INK2 * 1.6
                ),
                rotation=(-10 - j * 3, 0, g * 2),
            )
    # Dark back mantle tendrils: two-segment ribbons rippling in the same breeze.
    for i in range(3):
        root_name = f"mantle{g}_{i}"
        tip_name = f"mantle{g}_{i}_tip"
        bone(root_name, [g * (4.8 + i * 0.6), 28.2, 3.1], "body")
        bone(tip_name, [g * (6.2 + i * 1.5), 17.5, 6.4 + i * 0.9], root_name)
        for j in range(3):
            target = root_name if j < 2 else tip_name
            bx(
                target,
                (g * (5.5 + i * 1.15 + j * (0.55 + i * 0.7)), 25.0 - j * 5.9, 4.1 + j * 2.1 + i * 0.9),
                (1.5 - 0.36 * j, 7.0, 1.15),
                dark(1.7),
                rotation=(-18 - j * 4, 0, g * (5 + i * 7)),
            )

for g in (1, -1):
    for dy in (-1, 1):
        bx(
            "body",
            (g * 1.65, 24.6 + dy * 0.86, -4.65),
            (4, 0.34, 0.26),
            lambda *a: (1, 0.48, 0.13, 1),
            rotation=(0, 0, g * dy * 28),
        )
bx(
    "body",
    (0, 24.6, -4.75),
    (1.3, 1.3, 0.32),
    lambda *a: (1, 0.9, 0.52, 1),
    rotation=(0, 0, 45),
)
for g in (-1, 1):
    bx(
        "head",
        (g * 1.36, 35, -3.95),
        (1.95, 0.42, 0.22),
        lambda *a: (1, 0.06, 0.03, 1),
        rotation=(0, 0, g * 10),
    )


def hair_wind(k, t, mode):
    """Traveling rooftop wind wave for two-segment locks, mane and mantle."""
    tip = k.endswith("_tip")
    base_name = k[:-4] if tip else k
    idx = int(base_name.split("_")[-1])
    side = -1 if "-1_" in base_name else 1
    # Unified cross-breeze (sweeping back +Z and slightly to Xanu's right +X) with staggered strand phase.
    phase = t * math.tau - idx * 0.68 - (0.0 if side > 0 else 0.95)
    lag = -1.18 if tip else 0.0
    gust = math.sin(phase + lag)
    cross = math.sin(phase + lag + 0.45)
    twist = math.sin(phase + lag - 0.35)
    if base_name.startswith("lock"):
        # Unified wind sweep past the cheekbones and over the collar/shoulders, synchronized with the back mane.
        back = (-11 if mode == "walk" else -14 if mode == "attack" else -6) - idx * 2.2
        clear = side * (4.0 if idx < 2 else 7.0)
        if tip:
            return [
                (back * 0.75) - 9.0 * gust,
                6.5 * twist,
                9.5 + 9.5 * cross,
            ]
        return [
            back - 5.0 * gust,
            4.0 * twist,
            clear + 8.0 + 6.0 * cross,
        ]
    if base_name.startswith("mane"):
        back = (-20 if mode == "walk" else -24 if mode == "attack" else -13) - idx * 1.4
        if tip:
            return [
                (back * 0.85) - 12.5 * gust,
                5.5 * twist,
                6.0 + 9.0 * cross,
            ]
        return [
            back - 7.5 * gust,
            3.5 * twist,
            6.5 + 5.0 * cross,
        ]
    # Mantle ribbons: heavier dark tendrils undulating behind the shoulders.
    back = (-18 if mode == "walk" else -22 if mode == "attack" else -11) - idx * 2.0
    if tip:
        return [
            (back * 0.75) - 11.0 * gust,
            4.0 * twist,
            5.0 + 10.0 * cross,
        ]
    return [
        back - 6.0 * gust,
        2.5 * twist,
        4.5 + 6.0 * cross,
    ]


animations = []
STEPS = 16
for mode, dur in [("idle", 3.0), ("walk", 1.2), ("attack", 1.0)]:
    anim = {}
    for k in groups:
        keys = []
        for i in range(STEPS + 1):
            t = i / STEPS
            v = math.sin(t * math.tau)
            g = -1 if k.startswith("left") else 1
            r = [0.0, 0.0, 0.0]
            if k == "body":
                r = [1.5 * v, 0.0, 0.0] if mode != "attack" else [8.0 * v, 26.0 * v, 0.0]
            if k.endswith("_leg") and mode == "walk":
                r = [g * 30.0 * v, 0.0, g * 2.0]
            if k.endswith("_shin") and mode == "walk":
                r = [-max(0.0, g * 24.0 * v), 0.0, 0.0]
            if k.endswith("_arm"):
                r = [8.0 - g * (23.0 if mode == "walk" else 3.0) * v, 0.0, g * 9.0]
            if k.endswith("_forearm"):
                r = [12.0 + v * 4.0, 0.0, 0.0]
            if mode == "attack" and k == "right_arm":
                # Smooth 16-step overhead cleave curve matching the original 8-step silhouette.
                swing = (10, 29, 48, 78, 108, 122, 130, 112, 86, 58, 32, 20, 12, 10, 8, 9, 10)[i]
                r = [float(swing), 0.0, 18.0]
            if k.startswith(("mane", "lock", "mantle")):
                r = hair_wind(k, t, mode)
            keys.append(
                {
                    "channel": "rotation",
                    "time": round(t * dur, 4),
                    "interpolation": "linear",
                    "data_points": [
                        {"x": round(r[0], 3), "y": round(r[1], 3), "z": round(r[2], 3)}
                    ],
                }
            )
        anim[uid(k)] = {"name": k, "type": "bone", "keyframes": keys}
    animations.append({"name": mode, "length": dur, "loop": "loop", "animators": anim})

im.save(tex / "xanu.png")
glow.save(tex / "xanu_emissive.png")
d = {
    "meta": {"format_version": "5.0", "model_format": "free"},
    "resolution": {"width": 256, "height": 256},
    "elements": elements,
    "groups": list(groups.values()),
    "outliner": [nodes["waist"]],
    "animations": animations,
    "textures": [
        {
            "name": "xanu.png",
            "source": "data:image/png;base64,"
            + base64.b64encode((tex / "xanu.png").read_bytes()).decode(),
        }
    ],
}
(root / "symbiote_models/xanu.bbmodel").write_text(json.dumps(d, separators=(",", ":")))
print("xanu baked:", len(elements), "elements,", len(groups), "bones")

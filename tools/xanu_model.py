"""Bake Xanu from Black Reef v2 for the pack's animated Blockbench renderer.

Run with Python, Pillow and NumPy. Body dimensions, paint and pivots come from
the film's king2 rig. Group simulated hair ribbons into animated locks
and bake the ember and seams into an emissive mask.
"""

import base64
import json
import math
import uuid
from pathlib import Path

import numpy as np
from PIL import Image


def V(*args):
    return np.array(args)


PALE, SHADE, INK, INK2, HAIRC = (
    V(0.43, 0.41, 0.435),
    V(0.4, 0.37, 0.42),
    V(0.03, 0.027, 0.04),
    V(0.075, 0.065, 0.095),
    V(0.8, 0.81, 0.9),
)
h2 = lambda *a: (
    math.sin(sum((x * k for x, k in zip(a, (12.9898, 78.233, 37.719, 9.17)))) + 4.1)
    * 43758.5453
    % 1
)
root = Path(__file__).resolve().parents[1] / "src/main/resources/assets/jaymospowers"
tex = root / "textures/entity/symbiote_models"
im = Image.new("RGBA", (256, 256))
glow = Image.new("RGBA", im.size)
groups = {}
nodes = {}
elements = []
x = y = 1
row = 0


def uid(k):
    return str(uuid.uuid5(uuid.NAMESPACE_URL, "jaymos:xanu/" + str(k)))


def bone(name, org, parent=None):
    groups[name] = {"uuid": uid(name), "name": name, "origin": org}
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


def bx(bone, c, s, paint, taper=1, rotation=(0, 0, 0)):
    global x, y, row
    c = np.array(c)
    s = np.array(s, float)
    s[0] *= (1 + taper) / 2
    n = uid(len(elements))
    nodes[bone]["children"].append(n)
    faces = {}
    for f, k in enumerate(("south", "north", "east", "west", "up", "down")):
        w, h = [
            max(1, round(v))
            for v in (
                (s[0], s[1]) if f < 2 else (s[2], s[1]) if f < 4 else (s[0], s[2])
            )
        ]
        if bone == "head" and s[1] == 7.4:
            w = h = 8
        if x + w >= 256:
            x = 1
            y += row + 2
            row = 0
        assert y + h < 256
        for j in range(h):
            for i in range(w):
                a = paint(f, i, j, w, h)
                if a is None:
                    continue
                rgb = tuple(np.clip(np.array(a[:3]) * 285, 0, 255).astype(int)) + (255,)
                im.putpixel((x + i, y + j), rgb)
                if len(a) > 3:
                    glow.putpixel((x + i, y + j), rgb)
        faces[k] = {"uv": [x, y, x + w, y + h], "texture": 0}
        x += w + 2
        row = max(row, h)
    elements.append(
        {
            "uuid": n,
            "name": bone,
            "type": "cube",
            "from": (c - s / 2).round(3).tolist(),
            "to": (c + s / 2).round(3).tolist(),
            "rotation": list(rotation),
            "origin": c.round(3).tolist(),
            "faces": faces,
        }
    )


def skin(k, *s):
    return PALE * k * (0.95 + 0.09 * h2(*s))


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
        else np.array([1.0, 0.12, 0.1, 1.8])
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
    return HAIRC * (0.74 + 0.26 * h2(u * 1.7, 1, f)) * (1 - 0.05 * (v % 3 == 0))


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
    for i in range(4):
        name = "lock" + str(g) + "_" + str(i)
        bone(name, [g * 3.1, 38, -4], "head")
        for j, (xx, yy, zz, ww, hh, rz) in enumerate(
            [
                (3.15, 36.4, -4.4, 1.25, 5.8, 23),
                (4.28, 31.55, -5, 1.15, 5, 1),
                (3.95, 27.1, -5.6, 0.9, 4.8, -9),
                (3.3, 23.2, -5.7, 0.58, 3.65, -10),
                (2.85, 20.45, -5.6, 0.35, 2.4, -7),
            ]
        ):
            bx(
                name,
                (g * (xx + i * 0.55), yy + i * 0.6, zz + i * 0.39),
                (ww, hh, 0.55),
                lambda *a, i=i, j=j: HAIRC * (0.98 - 0.09 * i - 0.06 * j),
                rotation=(0, 0, g * rz),
            )
    for i in range(5):
        name = "mane" + str(g) + "_" + str(i)
        bone(name, [g * i, 36, 3.4], "head")
        for j in range(4):
            bx(
                name,
                (
                    g * (0.45 + i * 0.95 + j * 0.08),
                    34 - j * 6 + i * 0.34,
                    4.4 + j * 0.94 + i * 0.18,
                ),
                (1.75 - j * 0.18, 6.6, 0.9),
                lambda *a, i=i, j=j: (
                    HAIRC * (0.96 - i * 0.045 - j * 0.05) if j < 3 else INK2 * 1.6
                ),
                rotation=(-9, 0, g * 3),
            )
    for i in range(3):
        name = "mantle" + str(g) + "_" + str(i)
        bone(name, [g * 5, 28, 3], "body")
        for j in range(3):
            bx(
                name,
                (g * (5.5 + i * 1.2 + j * (0.65 + i)), 25 - j * 6, 4 + j * 2 + i),
                (1.5 - 0.38 * j, 7.2, 1.2),
                dark(1.7),
                rotation=(-18, 0, g * (6 + i * 9)),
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
animations = []
for mode, dur in [("idle", 3), ("walk", 1.2), ("attack", 1)]:
    anim = {}
    for k in groups:
        keys = []
        for i in range(9):
            t = i / 8
            v = math.sin(t * math.tau)
            g = -1 if k.startswith("left") else 1
            r = [0, 0, 0]
            if k == "body":
                r = [1.5 * v, 0, 0] if mode != "attack" else [8 * v, 26 * v, 0]
            if k.endswith("_leg") and mode == "walk":
                r = [g * 30 * v, 0, g * 2]
            if k.endswith("_shin") and mode == "walk":
                r = [-max(0, g * 24 * v), 0, 0]
            if k.endswith("_arm"):
                r = [8 - g * (23 if mode == "walk" else 3) * v, 0, g * 9]
            if k.endswith("_forearm"):
                r = [12 + v * 4, 0, 0]
            if mode == "attack" and k == "right_arm":
                r = [(10, 48, 108, 130, 86, 32, 12, 8, 10)[i], 0, 18]
            if k.startswith(("mane", "lock", "mantle")):
                a = math.sin(t * math.tau + int(k[-1]) * 1.2)
                r = [
                    (5 if k.startswith("mantle") else 2) * a,
                    0,
                    a * (10 if k.startswith("mantle") else 3),
                ]
            keys.append(
                {
                    "channel": "rotation",
                    "time": t * dur,
                    "interpolation": "linear",
                    "data_points": [dict(zip("xyz", r))],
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
print(len(elements), len(groups))

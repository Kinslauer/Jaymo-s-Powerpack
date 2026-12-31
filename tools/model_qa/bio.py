"""BioForms neutral poses. Keep transforms paired with the game renderer."""

from importlib.util import module_from_spec, spec_from_file_location
from math import acos, atan2, cos, hypot, pi, sin
from pathlib import Path

import numpy as np
from PIL import Image
from scenes import BODY, Scene, rot, uv


def legs(form, side, direction):
    # Dreadplate's two-link stance at zero stride.
    spread, length = (0.39, 7.75) if form == 0 else (0.085, 7)
    down = 12 / cos(spread) if form == 0 else 12
    out = direction * 3.2
    aim = atan2(out, down)
    bend = direction * acos(hypot(out, down) / (2 * length))
    a = rot(aim + bend, 0, -side * spread)
    b = rot(aim - bend, 0, -side * spread)
    hip = np.array([side * 2.35, 11, direction * 2.6])
    knee = hip + a @ [0, length, 0]
    toe = knee + b @ [0, length, 0]
    flip = rot(y=pi if direction == 1 else 0)
    width = [0.32, 0.89, 1][form]
    scale = np.diag([width, 1, width])
    return {
        "rear": (hip, a @ scale @ np.diag([1, length / 12, 1])),
        "shin": (knee, b @ flip @ scale @ np.diag([1, length / 7, 1])),
        "foot": (toe, flip @ scale),
    }


def pose(name, f, modern):
    tank = name == "dreadplate"
    woven = name == "hearthwoven"
    dims = {
        "seamed": [(1, 1, 1, 0), (1.14, 1.14, 1.14, 0.98), (1, 1, 1, 0)],
        "brassbound": [(1, 1.14, 0.9, 0), (1.20, 1.18, 1.18, 1.16), (1.04, 1.04, 1.04, 0.24)],
        "opaline": [(0.94, 0.9, 0.9, -0.34), (1.16, 1.14, 1.14, 0.92), (1, 0.96, 0.96, 0)],
        "hearthwoven": [(1, 1, 1, 0), (1.12, 1.18, 1.04, 0.76), (1, 1, 1, 0)],
        "dreadplate": [(0.25, 0.34, 0.34, 0.15), (1.24, 0.96, 0.96, 1.50), (1.12, 1.08, 1.08, 0.72)],
    }
    body, right, left, shift = dims[name if modern else "seamed"][f]
    if modern and f == 1 and not tank and not woven:
        body *= 1.08
        right *= 1.04
        left *= 1.04
        shift += 0.48
    bones = {}
    for bone, (pos, _, _, _) in BODY.items():
        O = np.array(pos, dtype=float)
        scale = {"body": body, "rarm": right, "larm": left}.get(bone, 1)
        R = np.diag([scale, 1.0, scale])
        if bone.endswith("arm"):
            O[0] += shift * (-1 if bone == "rarm" else 1)
        if tank:
            if bone == "head":
                R *= [0.68, 0.83, 1][f]
            if bone.endswith("leg"):
                O, R = legs(f, 1 if bone == "lleg" else -1, -1)["rear"]
        if modern and f == 1:
            mass = 0.5 if woven else 1
            if bone == "head":
                O += np.array([0, 1.65 if tank else 1.1, -3.3 if tank else -2.2]) * mass
            if bone.endswith("arm"):
                r = bone == "rarm"
                O += np.array([0, -1.25 if r else -0.55, -1.2 if r else -0.7]) * mass
                k = 1 + 0.14 * mass if r else 1
                R = R @ np.diag([k, 1 + (0.23 if r else 0.14) * mass, k])
        if f == 0 and not tank and not woven:
            if bone == "head":
                O += [0, 1.2, -1.6]
            if bone.endswith("arm"):
                O[2] -= 0.8
                R = rot(-0.25) @ R
        bones[bone] = O, R
    return bones


def biobuilt(repo, name, f):
    if f not in range(3):
        raise ValueError("Form must be 0, 1 or 2")
    spec = spec_from_file_location("bio_assets", repo / "kingdoms/tools/gen_bio_forms.py")
    g = module_from_spec(spec)
    spec.loader.exec_module(g)
    modern = hasattr(g, "WING_PARTS")
    if name not in g.PALETTES and name not in getattr(g, "RAMPS", {}):
        raise ValueError(f"{name} unavailable in this checkout")
    s = Scene()
    out = Path(g.OUT)
    skin = Image.new("RGBA", (64, 64), (108, 123, 140, 255))
    if name != "hearthwoven" or f != 2:
        tex = Image.open(out / f"{name}_{f}_skin.png").convert("RGBA")
        skin = Image.alpha_composite(skin, tex) if name == "hearthwoven" else tex
    s.texture(skin)
    bones = pose(name, f, modern)
    for bone, (_, pos, size, _) in BODY.items():
        s.box(bone, *bones[bone], pos, size, g.SKIN[bone])
    if name == "hearthwoven" and f == 2:
        return s.finish()
    _, _, layout, tail, sting = g.build(name, f)
    parts = s.texture(Image.open(out / f"{name}_{f}_parts.png"))
    for bone, label, pivot, rotation, boxes, parent in layout:
        if bone in ("rear", "shin", "foot"):
            hosts = [
                (f"{label}.{a}.{d}", *legs(f, a, d)[bone])
                for a in (-1, 1)
                for d in ((1,) if bone == "rear" else (-1, 1))
            ]
        else:
            O, R = bones[parent or bone]
            if name == "dreadplate" and bone == "body" and f < 2:
                R = rot()
            hosts = [(label, O, R)]
        for key, O, R in hosts:
            bones[key] = O + R @ pivot, R @ rot(*rotation)
            for u, v, w, h, d, x, y, z, _ in boxes:
                s.box(key, *bones[key], (x, y, z), (w, h, d), uv(u, v, w, h, d), parts)
    if name == "opaline" and modern:
        wing = s.texture(Image.open(out / "opaline_wings.png"))

        def piece(key, kind, O, R):
            for u, v, w, h, d, x, y, z in g.WING_PARTS[kind]:
                s.box(key, O, R, (x, y, z), (w, h, d), uv(u, v, w, h, d), wing)

        if f == 2:
            for side in (-1, 1):
                piece(
                    f"cover.{side}",
                    "case",
                    [side * 2.55, 1.4, 5.3],
                    rot(y=-side * 0.54) @ rot(0.09) @ rot(z=-side * 2.105),
                )
                for i, angle in enumerate([2.38, 1.60, 0.89]):
                    beat = sin(26 * 0.83 - i * 0.44)
                    O = np.array([side * 2.45, 2 + i * 1.3, 3.4 + i * 0.45])
                    R = (
                        rot(y=-side * (0.36 + 0.29 * beat))
                        @ rot(z=-side * (angle + 0.09 * beat))
                        * [1.09, 1, 0.79][i]
                    )
                    piece(f"{side}.{i}.spar", "spar", O, R)
                    piece(f"{side}.{i}.fan", "fan", O + R @ [0, 9.6, 0], R @ rot(z=-side * (0.13 * beat)))
    if tail:
        t = g.TAILS[f]
        length, thick, taper, bends = (t[k] for k in ("length", "thick", "taper", "bends"))
        if modern and name == "brassbound":
            length, thick, taper, bends = [
                (2.8, 1.8, 0.96, [-0.95, -0.1, 0, 0.12, 0.23, 0.32, 0.32, 0.24, 0.14, 0.1]),
                (3.2, 3.2, 0.95, [-0.35, 0.19, 0.32, 0.42, 0.43, 0.47, 0.47]),
            ][f]
        if modern and name == "opaline":
            length, thick, taper, bends = [
                (2.9, 2.1, 0.95, [-0.27, 0.12, 0.18, 0.23, 0.28, 0.31, 0.33, 0.39, 0.43, 0.45]),
                (3.1, 3.4, 0.94, [-0.58, 0.18, 0.27, 0.32, 0.35, 0.4, 0.43]),
            ][f]
        O, R = bones["body"]
        O = O + R @ [0, 10.5, 1.8]
        for i, angle in enumerate(bends):
            R = R @ rot(angle)
            s.box(
                f"segment.{i}",
                O,
                R @ np.diag([thick / 4, thick / 4, length / 3]),
                (-2, -2, 0),
                g.SEGMENT,
                uv(*tail, *g.SEGMENT),
                parts,
            )
            O = O + R @ [0, 0, length]
            R = R * taper
        if modern and name == "opaline" and f == 1:
            for side in (-1, 1):
                for i, l in enumerate([1.09, 1, 0.79]):
                    Q = R @ rot(1.57) @ rot(z=-side * (0.46 + i * 0.34))
                    piece(f"bud.{side}.{i}", "bud", O + Q @ [0, 1.5, 0], Q @ np.diag([0.8, l, 0.8]))
        if modern and name in ("opaline", "brassbound") and f == 1:
            radius = 2.7 if name == "opaline" else 1.9
            R = R @ np.diag([radius, radius, 1.6])
        for coords, (w, h, d, x, y, z) in zip(sting, g.STING):
            s.box("sting", O, R, (x, y, z), (w, h, d), uv(*coords, w, h, d), parts)
    return s.finish()

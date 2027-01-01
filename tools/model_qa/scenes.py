"""Scene adapters. Model space uses y down and the front at negative z."""

import base64
import io
import json
from math import cos, sin
from pathlib import Path

import numpy as np
from PIL import Image


def rot(x=0, y=0, z=0):
    return (
        np.array([[cos(z), -sin(z), 0], [sin(z), cos(z), 0], [0, 0, 1]])
        @ np.array([[cos(y), 0, sin(y)], [0, 1, 0], [-sin(y), 0, cos(y)]])
        @ np.array([[1, 0, 0], [0, cos(x), -sin(x)], [0, sin(x), cos(x)]])
    )


def uv(u, v, w, h, d):
    return {
        "top": (u + d, v, w, d),
        "bottom": (u + d + w, v, w, d),
        "right": (u, v + d, d, h),
        "front": (u + d, v + d, w, h),
        "left": (u + d + w, v + d, d, h),
        "back": (u + 2 * d + w, v + d, w, h),
    }


class Scene:
    def __init__(self):
        self.items = []
        self.textures = []
        self.height = 0

    def texture(self, img):
        offset = self.height
        self.height += img.height
        self.textures.append(img.convert("RGBA"))
        return offset

    def box(self, name, origin, matrix, pos, size, faces, offset=0):
        self.items.append(
            {
                "name": name,
                "origin": np.asarray(origin).tolist(),
                "matrix": np.asarray(matrix).tolist(),
                "pos": list(pos),
                "size": list(size),
                "uv": {k: [u, v + offset, w, h] for k, (u, v, w, h) in faces.items()},
            }
        )

    def finish(self):
        if not self.items:
            raise ValueError("No supported geometry")
        atlas = Image.new("RGBA", (max(t.width for t in self.textures), self.height))
        y = 0
        for t in self.textures:
            atlas.paste(t, (0, y))
            y += t.height
        return self.items, np.asarray(atlas)[:, :, [2, 1, 0, 3]].copy()


HERITAGE = Path("kingdoms/src/main/resources/assets/jaymoskingdoms")
BODY = {
    "head": ((0, 0, 0), (-4, -8, -4), (8, 8, 8), (0, 0)),
    "body": ((0, 0, 0), (-4, 0, -2), (8, 12, 4), (16, 16)),
    "rarm": ((-5, 2, 0), (-3, -2, -2), (4, 12, 4), (40, 16)),
    "larm": ((5, 2, 0), (-1, -2, -2), (4, 12, 4), (32, 48)),
    "rleg": ((-2, 12, 0), (-2, 0, -2), (4, 12, 4), (16, 48)),
    "lleg": ((2, 12, 0), (-2, 0, -2), (4, 12, 4), (0, 16)),
}


def looks(repo):
    return json.loads((repo / HERITAGE / "heritage_faces/looks.json").read_text(encoding="utf8"))["looks"]


def heritage(repo, key, form):
    """Match HeritageFaces.form's inset and rotated child pivots against a constant mannequin."""
    s = Scene()
    neutral = s.texture(Image.new("RGBA", (64, 64), (108, 123, 140, 255)))
    for name, (o, p, d, t) in BODY.items():
        s.box(name, o, rot(), p, d, uv(*t, *d), neutral)
    f = looks(repo)[key]["forms"][form]
    sheet = Image.open(repo / HERITAGE / "textures/entity/heritage/faces" / (f["tex"] + ".png"))
    if list(sheet.size) != f["sheet"]:
        raise ValueError("Sheet size disagrees with looks.json")
    offset = s.texture(sheet)
    for n, b in enumerate(f["boxes"]):
        bone = {"right_arm": "rarm", "left_arm": "larm", "head": "head"}[b[0]]
        pivot = b[10:13] if len(b) > 10 else [0, 0, 0]
        rotation = rot(*np.radians(b[13:16]))
        s.box(
            f"{bone}.{n}",
            np.add(BODY[bone][0], pivot),
            rotation,
            np.add(b[1:4], 0.02),
            np.subtract(b[4:7], 0.04),
            uv(*b[7:9], *b[4:7]),
            offset,
        )
    return s.finish()


def blockbench(path):
    """Rest pose of a single embedded texture project with rectangular per-face UVs."""
    d = json.loads(path.read_text(encoding="utf8"))
    if len(d["textures"]) != 1:
        raise ValueError("Use rendered views for multi-texture models")
    tex = d["textures"][0]
    data = tex.get("source", "")
    if not data.startswith("data:image/"):
        raise ValueError("Embed the Blockbench texture first")
    image = Image.open(io.BytesIO(base64.b64decode(data.split(",", 1)[1])))
    s = Scene()
    s.texture(image)
    sx, sy = [image.size[i] / d["resolution"][k] for i, k in enumerate(("width", "height"))]
    cubes = {b["uuid"]: b for b in d["elements"]}
    groups = {b["uuid"]: b for b in d.get("groups", [])}
    axes = np.diag([-1, -1, 1])
    mapping = {
        "north": "front",
        "south": "back",
        "east": "right",
        "west": "left",
        "up": "top",
        "down": "bottom",
    }

    def visit(node, origin, matrix):
        group = isinstance(node, dict)
        b = {**groups.get(node["uuid"], {}), **node} if group else cubes[node]
        if b.get("export") is False or b.get("visibility") is False:
            return
        pivot = np.array(b.get("origin") or [0, 0, 0])
        R = rot(*np.radians(b.get("rotation") or [0, 0, 0]))
        O = origin + matrix @ (pivot - R @ pivot)
        M = matrix @ R
        if group:
            for child in node["children"]:
                visit(child, O, M)
            return
        if b.get("type", "cube") != "cube":
            raise ValueError("Use rendered views for non-cube elements")
        g = b.get("inflate", 0)
        low, high = np.array(b["from"]) - g, np.array(b["to"]) + g
        if np.any(high <= low):
            raise ValueError("Use rendered views for flat or inverted cubes")
        faces = {}
        for key, face in b["faces"].items():
            if face.get("texture") is None:
                continue
            if face.get("rotation", 0):
                raise ValueError("Use rendered views for rotated face UVs")
            u, v, r, t = face["uv"]
            if key in ("up", "down"):
                u, r = r, u
            faces[mapping[key]] = (u * sx, v * sy, (r - u) * sx, (t - v) * sy)
        if faces:
            s.box(b["uuid"], O, M @ axes, [-high[0], -high[1], low[2]], high - low, faces)

    for node in d["outliner"]:
        visit(node, np.zeros(3), axes)
    return s.finish()


def item_model(path):
    """A Minecraft JSON block or item model of box elements: its parents, its textures (one sheet each) and rotations."""
    path = Path(path)
    parts = path.resolve().parts
    if "assets" not in parts:
        raise ValueError("Give a model inside an assets folder")
    assets = Path(*parts[: len(parts) - parts[::-1].index("assets")])

    def file(ref, kind, ext):
        ns, _, rest = ref.partition(":") if ":" in ref else ("minecraft", "", ref)
        return assets / ns / kind / (rest + ext)

    textures, elements, d = {}, None, json.loads(path.read_text(encoding="utf8"))
    while True:
        textures = {**d.get("textures", {}), **textures}
        if elements is None and "elements" in d:
            elements = d["elements"]
        if "parent" not in d:
            break
        d = json.loads(file(d["parent"], "models", ".json").read_text(encoding="utf8"))
    if not elements:
        raise ValueError("No box elements: use rendered views for flat or built-in models")

    def resolve(ref, seen=()):
        if ref.startswith("#"):
            key = ref[1:]
            if key in seen or key not in textures:
                raise ValueError("Unresolved texture " + ref)
            return resolve(textures[key], seen + (key,))
        return ref

    s = Scene()
    sheets = {}
    axes = np.diag([-1, -1, 1])
    mapping = {"north": "front", "south": "back", "east": "right", "west": "left", "up": "top", "down": "bottom"}
    turn = {"x": 0, "y": 1, "z": 2}
    for n, e in enumerate(elements):
        low, high = np.array(e["from"], float), np.array(e["to"], float)
        r = e.get("rotation") or {}
        angles = [0.0, 0.0, 0.0]
        if r.get("angle"):
            angles[turn[r["axis"]]] = r["angle"]
        pivot = np.array(r.get("origin", [8, 8, 8]), float)
        R = rot(*np.radians(angles))
        O = axes @ (pivot - R @ pivot)
        M = axes @ R
        faces = {}
        for key, face in e.get("faces", {}).items():
            if face.get("rotation", 0):
                raise ValueError("Use rendered views for rotated face UVs")
            ref = resolve(face["texture"])
            if ref not in sheets:
                img = Image.open(file(ref, "textures", ".png"))
                sheets[ref] = (s.texture(img), img.width / 16, img.height / 16)
            offset, sx, sy = sheets[ref]
            u, v, u2, v2 = face.get("uv") or {
                "north": (16 - high[0], 16 - high[1], 16 - low[0], 16 - low[1]),
                "south": (low[0], 16 - high[1], high[0], 16 - low[1]),
                "east": (16 - high[2], 16 - high[1], 16 - low[2], 16 - low[1]),
                "west": (low[2], 16 - high[1], high[2], 16 - low[1]),
                "up": (low[0], low[2], high[0], high[2]),
                "down": (low[0], 16 - high[2], high[0], 16 - low[2]),
            }[key]
            if key in ("up", "down"):
                u, u2 = u2, u
            # (a mirrored face runs its UV backwards: a negative width or height, its start nudged inside the face)
            eps = 1e-6
            faces[mapping[key]] = (
                u * sx - (eps if u2 < u else 0),
                v * sy + offset - (eps if v2 < v else 0),
                (u2 - u) * sx,
                (v2 - v) * sy,
            )
        size = np.maximum(high - low, 0.02)
        if faces:
            s.box(f"element.{n}", O, M, [-low[0] - size[0], -low[1] - size[1], low[2]], size, faces)
    return s.finish()


def export(repo, model):
    if model.startswith("face:"):
        key, index = model[5:].rsplit(":", 1)
        return heritage(repo, key, int(index))
    if model.startswith("bio:"):
        from bio import biobuilt

        _, name, form = model.split(":")
        return biobuilt(repo, name, int(form))
    if model.endswith(".bbmodel"):
        return blockbench(repo / model)
    if model.startswith("item:"):
        return item_model(repo / model[5:])
    raise ValueError("Choose face:k:dragonblood:0, bio:seamed:2, a .bbmodel, item:<path to a model .json> or views")

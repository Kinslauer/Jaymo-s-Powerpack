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
    raise ValueError("Choose face:k:dragonblood:0, bio:seamed:2, a .bbmodel or views")

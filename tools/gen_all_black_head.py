#!/usr/bin/env python3
"""Gives the All-Black symbiote armour its head: a closed war helm in the suit's own plates.

The armour came with a body, arms and legs but no head. This adds the Head bone (or remakes it, if it's there) to
symbiote_models/all_black.bbmodel. Every plate is cut from art the suit already has, so its texture and its reveal
stages need nothing new; only the eyes are drawn, on a free corner of the glow texture.

    python3 tools/gen_all_black_head.py           write the model and the glow
    python3 tools/gen_all_black_head.py --check   fail if either isn't what this makes
"""
import io
import json
import sys
import uuid
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src/main/resources/assets/jaymospowers"
MODEL = ASSETS / "symbiote_models/all_black.bbmodel"
GLOW = ASSETS / "textures/entity/symbiote_models/all_black_emissive.png"
SPACE = uuid.UUID("5d0d2b0e-6f0c-4a53-9a55-0a11b1ac0000")

# where the plates are cut from, on the suit's texture (x, y, width, height)
PLATE = (24, 29, 16, 8)  # the shins' banded plates
CHEST = (28, 4, 8, 5)  # the breastplate
SHOULDER = (40, 22, 8, 5)
DARK = (31, 29, 2, 12)  # the seams between plates
EDGE = (16, 20, 6, 4)  # plain lit metal
# the eyes: nothing there on the suit's own texture, so only the glow shows
EYE = (56, 0, 4, 1)
EYE_ROWS = (((236, 242, 255), (206, 216, 238), (150, 164, 196), (84, 96, 126)),)


def cut(area, w, h):
    """A piece of this area the size of a face, or as much of it as there is."""
    x, y, aw, ah = area
    return [x, y, x + max(1, min(aw, round(w))), y + max(1, min(ah, round(h)))]


def box(name, lo, hi, art, origin=(0, 0, 0), turn=(0, 0, 0), side=None):
    w, h, d = (hi[i] - lo[i] for i in range(3))
    side = side or art
    faces = {"north": cut(art, w, h), "south": cut(art, w, h), "east": cut(side, d, h), "west": cut(side, d, h),
             "up": cut(side, w, d), "down": cut(DARK, w, d)}
    return {"name": name, "box_uv": False, "render_order": "default", "locked": False, "export": True, "scope": 0,
            "allow_mirror_modeling": True, "from": list(lo), "to": list(hi), "autouv": 0, "color": 0,
            "origin": list(origin), "rotation": list(turn),
            "faces": {k: {"uv": v, "texture": 0} for k, v in faces.items()}, "type": "cube",
            "uuid": str(uuid.uuid5(SPACE, name))}


def pair(name, lo, hi, art, origin, turn, side=None):
    """The same plate on both sides."""
    flip = box(name + " left", (-hi[0], lo[1], lo[2]), (-lo[0], hi[1], hi[2]), art,
               (-origin[0], origin[1], origin[2]), (turn[0], -turn[1], -turn[2]), side)
    return [box(name + " right", lo, hi, art, origin, turn, side), flip]


def head():
    parts = [box("skull", (-4, 24, -4), (4, 32, 4), DARK, side=PLATE)]
    # a ridge down the middle of the face, leaning out over the chin
    parts += [box("keel", (-0.6, 23.4, -5), (0.6, 30.5, -4), EDGE, (0, 30.5, -4), (-4, 0, 0))]
    # brows that come down to it, and the eyes under them
    parts += pair("brow", (0.3, 28.6, -5.1), (4.9, 30.4, -3.6), CHEST, (0.3, 28.6, -4), (0, -6, 20))
    parts += pair("eye", (1.1, 27.75, -4.25), (3.9, 28.3, -4.05), EYE, (0.9, 27.6, -4), (0, 0, 20))
    # the cheeks: two plates, one over the other, drawn back along the jaw
    parts += pair("cheek", (0.9, 24.2, -4.6), (4.2, 26.9, -3.9), SHOULDER, (4.2, 25, -4), (0, -10, 14))
    parts += pair("jaw", (3.7, 23, -4.5), (4.7, 27.6, 1.5), PLATE, (4.2, 27, 0), (10, 0, 5))
    # teeth of plate past the chin
    parts += pair("tine", (1, 22.5, -4.7), (1.8, 25, -4.1), EDGE, (1.4, 25, -4.4), (-6, 0, 6))
    parts += pair("outer tine", (2.5, 22.9, -4.6), (3.3, 25, -4), EDGE, (2.9, 25, -4.3), (-6, 0, 10))
    # the crown: blades swept back off the brow
    parts += [box("crest", (-0.5, 31, -4.6), (0.5, 33.4, 6.5), PLATE, (0, 31, -4.6), (-16, 0, 0))]
    parts += pair("blade", (2.2, 31, -4.2), (3, 32.8, 6), PLATE, (2.6, 31, -4.2), (-13, 9, -8))
    parts += pair("temple", (4, 28.9, -2.6), (4.8, 30.9, 7), PLATE, (4.2, 29.9, -2.6), (-12, 14, 0))
    # plates lapped down the back of the neck
    parts += [box("nape", (-3.6, 28, 3.9), (3.6, 31.5, 4.8), SHOULDER, (0, 31.5, 4), (-4, 0, 0)),
              box("collar", (-3.2, 24, 3.8), (3.2, 28.6, 4.6), CHEST, (0, 28.6, 4), (-6, 0, 0))]
    return parts


def model(text):
    d = json.loads(text)
    root = d["outliner"][0]
    bone = str(uuid.uuid5(SPACE, "Head"))
    parts = head()
    mine = {str(uuid.uuid5(SPACE, p["name"])) for p in parts}
    old = [c for c in root["children"] if isinstance(c, dict) and c["uuid"] == bone]
    for c in old:
        mine.update(c["children"])
        root["children"].remove(c)
    d["elements"] = [e for e in d["elements"] if e["uuid"] not in mine] + parts
    d["groups"] = [g for g in d["groups"] if g["uuid"] != bone]
    like = next(g for g in d["groups"] if g["name"] == "Body")
    d["groups"].append({**like, "name": "Head", "uuid": bone, "origin": [0, 24, 0], "children": []})
    root["children"].insert(0, {"uuid": bone, "isOpen": False, "children": [p["uuid"] for p in parts]})
    return json.dumps(d, separators=(",", ":"), ensure_ascii=False)


def glow():
    im = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    for y, row in enumerate(EYE_ROWS):
        for x, c in enumerate(row):
            im.putpixel((EYE[0] + x, EYE[1] + y), c + (255,))
    return im


def main():
    before = MODEL.read_text(encoding="utf-8")
    after, lit = model(before), glow()
    if "--check" in sys.argv[1:]:
        same = before == after and Image.open(GLOW).convert("RGBA").tobytes() == lit.tobytes()
        print("the All-Black head is as it's made" if same else "the All-Black head isn't what tools/gen_all_black_head.py makes")
        return 0 if same else 1
    MODEL.write_text(after, encoding="utf-8")
    out = io.BytesIO()
    lit.save(out, "PNG", optimize=True)
    GLOW.write_bytes(out.getvalue())
    print("wrote", MODEL.relative_to(ROOT), "and", GLOW.relative_to(ROOT))
    return 0


if __name__ == "__main__":
    sys.exit(main())

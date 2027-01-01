"""Gives the symbiote forms tongues that hang (Andy, 2027-01-01, of the straight tapering ones they came with: "they look
like carrot noses on a snowman").

Every form with a tongue has the same rig, Tongue > Tongue_1 > ... > Tongue_4, and its animations turn those bones. The bones
and the animations stay. What hangs on them is made here: a broad flat tongue that comes out over the teeth, falls over the
jaw and lifts at its tip, with a groove down the middle, a paler rim and a few wet glints, on a free patch of each form's sheet.

Can be run again: it takes out whatever is on those bones first. tools/symbiote_colours.py paints the sheets from the first
art, which has no such patch, so it runs this after itself. Run from the project root:
python3 tools/symbiote_tongues.py [form ...]
"""
import json
import re
import sys
import uuid
from pathlib import Path

import numpy as np
from PIL import Image

ASSETS = Path(__file__).resolve().parents[1] / "src/main/resources/assets/jaymospowers"
TEX = ASSETS / "textures/entity/symbiote_models"

# the turn each of the four bones has at rest, downward, in degrees
REST = (0, -6, -34, -30)
# the two whose mouths are shut, and whose bones nothing turns: lower, out between the lips, and straight down the chin
SHUT = {"nexus": 1.05, "febris": 0.5}
SHUT_REST = (0, 0, -50, -26)
# on each bone, back to front: (length, width, thickness, how far it is turned down from the one behind it)
PARTS = (
    ((2.9, 2.6, 1.0, 0),),
    ((1.6, 2.8, 0.95, 0), (1.5, 2.7, 0.9, 14)),
    ((1.5, 2.6, 0.85, 0), (1.6, 2.4, 0.8, 14)),
    ((1.5, 2.1, 0.7, 0), (1.4, 1.7, 0.6, -14), (1.1, 1.0, 0.5, -26)),
)
# how far a part runs back into the one behind, so no gap opens at a bend
LAP = 0.3
# the patch: the top, the underside, then the two thin sides, root at the foot of it
WIDE, SIDE = 5, 1
LONG = 16

# dark to light: the groove and the root, the flesh, the rim, a glint
RED = ((66, 8, 15), (112, 14, 22), (154, 22, 30), (190, 40, 44), (238, 138, 128))
RAMPS = {
    "cyanide": ((104, 98, 104), (150, 144, 148), (190, 185, 187), (220, 216, 216), (252, 250, 248)),
    "nexus": ((14, 14, 18), (30, 30, 37), (48, 48, 57), (74, 74, 85), (170, 170, 180)),
    "voidborn": ((52, 24, 96), (88, 44, 148), (126, 72, 192), (164, 110, 222), (226, 200, 250)),
}
RAMPS["eclipse"] = RAMPS["cyanide"]


def patch(ramp):
    """The patch's pixels, tip at the top."""
    groove, flesh, mid, rim, glint = (np.array(c, float) for c in ramp)
    out = np.zeros((LONG, 2 * WIDE + 2 * SIDE, 4))
    out[..., 3] = 255
    for y in range(LONG):
        root = y / (LONG - 1)
        for x in range(WIDE):
            edge = abs(x - 2)
            top = (groove, mid, rim)[edge]
            under = (mid, flesh, flesh)[edge]
            dark = 1 - 0.45 * max(0.0, root - 0.45) / 0.55
            if edge == 0 and y < 2:
                top = mid
            # (buds: a little uneven, the same on every form)
            top = top * (0.93 + 0.14 * ((x * 7 + y * 5) % 4) / 3)
            out[y, x, :3] = top * dark
            out[y, WIDE + x, :3] = under * dark * 0.85
        out[y, 2 * WIDE:, :3] = flesh * (1 - 0.35 * root)
    for y, x in ((2, 3), (3, 3), (6, 1), (7, 1), (9, 3)):
        out[y, x, :3] = glint
    return np.clip(np.round(out), 0, 255).astype(np.uint8)


def chains(model):
    """Every tongue: its four bones from root to tip, as (outliner node, the record its name and turn are kept in)."""
    groups = {g["uuid"]: g for g in model.get("groups", [])}
    found = []

    def record(node):
        return groups.get(node["uuid"], node)

    def walk(node):
        if isinstance(node, str):
            return
        if re.fullmatch(r"Tongue\d?", record(node).get("name", "")):
            chain, at = [], node
            while at is not None:
                at = next((c for c in at.get("children", []) if isinstance(c, dict) and re.fullmatch(r"Tongue_\d", record(c).get("name", ""))), None)
                if at is not None:
                    chain.append((at, record(at)))
            if len(chain) == 4:
                found.append(chain)
                return
        for child in node.get("children", []):
            walk(child)

    for node in model["outliner"]:
        walk(node)
    return found


def free(model, sheet, size):
    """The top left of a patch of the sheet no face is drawn from and nothing is painted on, as low and as far right as there is."""
    used = np.array(sheet)[..., 3] > 0
    for e in model["elements"]:
        for f in e.get("faces", {}).values():
            if "uv" in f and "from" in e:
                u0, v0, u1, v1 = f["uv"]
                used[int(min(v0, v1)):int(np.ceil(max(v0, v1))), int(min(u0, u1)):int(np.ceil(max(u0, u1)))] = True
    h, w = size
    for y in range(used.shape[0] - h, -1, -1):
        for x in range(used.shape[1] - w, -1, -1):
            if not used[y:y + h, x:x + w].any():
                return x, y
    raise SystemExit("no room on the sheet of " + model["name"])


def hang(form, number, chain, x, y):
    """The parts of one tongue, put on its bones."""
    made, run, total = [], 0.0, sum(p[0] for bone in PARTS for p in bone)
    for b, (node, bone) in enumerate(chain):
        ox, oy, oz = (float(c) for c in bone["origin"])
        bone["rotation"] = [(SHUT_REST if form in SHUT else REST)[b], 0, 0]
        # (the middle of its back edge, and how far down it has turned so far, both in the bone's own space)
        at, turn = np.array([oy - SHUT.get(form, 0), oz]), 0.0
        for p, (length, wide, thick, bend) in enumerate(PARTS[b]):
            turn += bend
            tip, root = y + LONG * (1 - (run + length) / total), y + LONG * (1 - run / total)
            hinge = [ox, round(at[0], 4), round(at[1], 4)]
            lap = LAP if b or p else 0
            sides = x + 2 * WIDE
            # (each a hair narrower than the one behind it is not enough at the widest: nudged, so no two sides share a plane)
            nudge = 0.01 * ((b + p) % 2)
            part = {
                "name": "tongue", "box_uv": False, "rescale": False, "locked": False, "light_emission": 0, "render_order": "default",
                "allow_mirror_modeling": True,
                "from": [round(ox - wide / 2 - nudge, 4), round(hinge[1] - thick / 2, 4), round(hinge[2] - length, 4)],
                "to": [round(ox + wide / 2 + nudge, 4), round(hinge[1] + thick / 2, 4), round(hinge[2] + lap, 4)],
                "autouv": 0, "color": 0, "origin": hinge, "rotation": [-turn, 0, 0],
                "faces": {
                    "north": {"uv": [x + 1, round(tip, 3), x + WIDE - 1, round(tip + 0.9, 3)], "texture": 0},
                    "south": {"uv": [x, round(root - 0.9, 3), x + WIDE, round(root, 3)], "texture": 0},
                    "east": {"uv": [sides, round(root, 3), sides + 1, round(tip, 3)], "rotation": 90, "texture": 0},
                    "west": {"uv": [sides + 1, round(tip, 3), sides + 2, round(root, 3)], "rotation": 90, "texture": 0},
                    "up": {"uv": [x, round(tip, 3), x + WIDE, round(root, 3)], "texture": 0},
                    "down": {"uv": [x + WIDE, round(root, 3), x + 2 * WIDE, round(tip, 3)], "texture": 0},
                },
                "type": "cube", "uuid": str(uuid.uuid5(uuid.NAMESPACE_URL, f"jaymospowers:{form}/tongue{number}/{b}.{p}")),
            }
            made.append(part)
            node["children"].insert(p, part["uuid"])
            a = np.radians(-turn)
            at = at + length * np.array([np.sin(a), -np.cos(a)])
            run += length
    return made


def give(form):
    path = ASSETS / f"symbiote_models/{form}.bbmodel"
    model = json.loads(path.read_text(encoding="utf-8"))
    tongues = chains(model)
    if not tongues:
        return False
    sheet = Image.open(TEX / f"{form}.png").convert("RGBA")
    if sheet.size != (model["resolution"]["width"], model["resolution"]["height"]):
        raise SystemExit(f"{form}: the sheet isn't a texel to a unit")
    old = [c for chain in tongues for node, _ in chain for c in node["children"] if isinstance(c, str)]
    ours = [e for e in model["elements"] if e["uuid"] in old]
    again = ours[0]["name"] == "tongue"
    texels = np.zeros(sheet.size[::-1], bool)
    for e in ours:
        u0, v0, u1, v1 = e["faces"]["up"]["uv"]
        texels[int(min(v0, v1)):int(np.ceil(max(v0, v1))), int(min(u0, u1)):int(np.ceil(max(u0, u1)))] = True
    for chain in tongues:
        for node, _ in chain:
            node["children"] = [c for c in node["children"] if not isinstance(c, str)]
    model["elements"] = [e for e in model["elements"] if e["uuid"] not in old]

    art = patch(RAMPS.get(form, RED))
    if again:
        # (the patch it has, painted or wiped by the colours since)
        u = ours[0]["faces"]["up"]["uv"]
        x, y = int(u[0]), int(round(u[3])) - LONG
    else:
        x, y = free(model, sheet, art.shape[:2])
    for i, chain in enumerate(tongues):
        model["elements"] += hang(form, i, chain, x, y)
    path.write_text(json.dumps(model, separators=(",", ":"), ensure_ascii=False), encoding="utf-8")

    sheet.paste(Image.fromarray(art, "RGBA"), (x, y))
    sheet.save(TEX / f"{form}.png", optimize=True)
    stages = sorted((TEX / f"{form}_transform").glob("stage_*.png"))
    for i, stage in enumerate(stages):
        # (it comes with the last of the skin, as the face closes)
        im = Image.open(stage).convert("RGBA")
        blank = Image.new("RGBA", (art.shape[1], art.shape[0]))
        im.paste(Image.fromarray(art, "RGBA") if i >= 0.7 * (len(stages) - 1) else blank, (x, y))
        im.save(stage, optimize=True)
    return True


def main(forms):
    given = [f for f in forms or sorted(p.stem for p in (ASSETS / "symbiote_models").glob("*.bbmodel")) if give(f)]
    print("tongues on", len(given), "forms:", *given)


if __name__ == "__main__":
    main(sys.argv[1:])

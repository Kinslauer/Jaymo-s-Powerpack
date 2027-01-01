"""Generate Beithir's revamped Imp Demon symbiote model, textures, emissive mask, transform stages and micro-tendrils.

Zero-dependency pure Python. Produces a hunched, horned, digitigrade obsidian-and-crimson imp demon
with jointed bat-imp wings and a barbed spade-tipped tail for SymbioteBbModel.
"""

import json
import math
import struct
import uuid
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/jaymospowers"
TEX_DIR = ROOT / "textures/entity/symbiote_models"
MODEL_PATH = ROOT / "symbiote_models/beithir.bbmodel"


def clamp(v):
    return max(0, min(255, int(round(v))))


def h2(*a):
    return math.sin(sum(v * k for v, k in zip(a, (12.9898, 78.233, 37.719, 9.17))) + 2.7) * 43758.5453 % 1


class Canvas:
    def __init__(self, w, h):
        self.w = w
        self.h = h
        self.buf = bytearray(w * h * 4)

    def put(self, x, y, rgba):
        if 0 <= x < self.w and 0 <= y < self.h:
            i = (y * self.w + x) * 4
            self.buf[i : i + 4] = bytes(rgba)

    def get(self, x, y):
        i = (y * self.w + x) * 4
        return tuple(self.buf[i : i + 4])

    def save(self, path):
        path.parent.mkdir(parents=True, exist_ok=True)
        raw = bytearray()
        stride = self.w * 4
        for py in range(self.h):
            raw.append(0)
            s = py * stride
            raw.extend(self.buf[s : s + stride])

        def chunk(tag, data):
            return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

        ihdr = struct.pack(">IIBBBBB", self.w, self.h, 8, 6, 0, 0, 0)
        path.write_bytes(
            b"\x89PNG\r\n\x1a\n"
            + chunk(b"IHDR", ihdr)
            + chunk(b"IDAT", zlib.compress(bytes(raw), 9))
            + chunk(b"IEND", b"")
        )


# Strictly black, crimson red and bone white palette.
OBS0 = (15, 11, 14)
OBS1 = (28, 20, 24)
OBS2 = (46, 32, 36)
RED0 = (88, 12, 16)
RED1 = (146, 20, 24)
RED2 = (198, 36, 36)
RED3 = (238, 68, 56)
BONE0 = (182, 174, 170)
BONE1 = (228, 222, 218)
WHITE = (248, 244, 244)

im = Canvas(256, 256)
glow = Canvas(256, 256)
groups = {}
nodes = {}
elements = []
ax = ay = 1
row_h = 0


def uid(k):
    return str(uuid.uuid5(uuid.NAMESPACE_URL, "jaymos:beithir_imp/" + str(k)))


def bone(name, org, parent=None, rot=(0, 0, 0)):
    groups[name] = {
        "uuid": uid(name),
        "name": name,
        "origin": [round(float(v), 3) for v in org],
        "rotation": [round(float(v), 3) for v in rot],
    }
    nodes[name] = {"uuid": uid(name), "children": []}
    if parent:
        nodes[parent]["children"].append(nodes[name])


def lerp_rgb(a, b, t):
    return (clamp(a[0] + (b[0] - a[0]) * t), clamp(a[1] + (b[1] - a[1]) * t), clamp(a[2] + (b[2] - a[2]) * t))


def bx(bone_name, center, size, paint, rotation=(0, 0, 0)):
    global ax, ay, row_h
    cx, cy, cz = float(center[0]), float(center[1]), float(center[2])
    sx, sy, sz = float(size[0]), float(size[1]), float(size[2])
    eid = uid(len(elements))
    nodes[bone_name]["children"].append(eid)
    faces = {}
    for f, k in enumerate(("south", "north", "east", "west", "up", "down")):
        w, h = [max(1, round(v)) for v in ((sx, sy) if f < 2 else (sz, sy) if f < 4 else (sx, sz))]
        if bone_name == "head" and sy >= 5.5 and sx >= 5.5:
            w = max(w, 7)
            h = max(h, 7)
        if ax + w >= 256:
            ax = 1
            ay += row_h + 2
            row_h = 0
        assert ay + h < 256, f"Beithir atlas overflow at y={ay}, h={h}"
        for j in range(h):
            for i in range(w):
                res = paint(f, i, j, w, h)
                if res is None:
                    continue
                if len(res) == 4:
                    rgb = (res[0], res[1], res[2], 255)
                    em = res[3]
                else:
                    rgb = (res[0], res[1], res[2], 255)
                    em = False
                im.put(ax + i, ay + j, rgb)
                if em:
                    glow.put(ax + i, ay + j, rgb)
        faces[k] = {"uv": [ax, ay, ax + w, ay + h], "texture": 0}
        ax += w + 2
        row_h = max(row_h, h)
    elements.append(
        {
            "uuid": eid,
            "name": bone_name,
            "type": "cube",
            "from": [round(cx - sx / 2, 3), round(cy - sy / 2, 3), round(cz - sz / 2, 3)],
            "to": [round(cx + sx / 2, 3), round(cy + sy / 2, 3), round(cz + sz / 2, 3)],
            "rotation": [round(float(v), 3) for v in rotation],
            "origin": [round(cx, 3), round(cy, 3), round(cz, 3)],
            "faces": faces,
        }
    )


def imp_flesh(f, u, v, w, h):
    n = h2(u, v, f)
    vein = (u * 3 + v * 2 + f) % 7 == 0
    if vein and n > 0.35:
        return RED1 if n > 0.65 else RED0
    return OBS2 if n > 0.72 else OBS1 if n > 0.25 else OBS0


def imp_crimson(f, u, v, w, h):
    n = h2(u, v, f + 9)
    if (u + v * 2) % 5 == 0 and n > 0.5:
        return OBS1
    return RED2 if n > 0.6 else RED1 if n > 0.2 else RED0


def imp_chest(f, u, v, w, h):
    n = h2(u, v, f + 3)
    if f == 1:  # north front chest: glowing crimson core behind black rib bars
        dx = abs(u + 0.5 - w / 2.0)
        if dx < 1.6 and 1 <= v <= h - 2:
            if v % 2 == 0 and dx > 0.6:
                return OBS1
            return (RED3[0], RED3[1], RED3[2], True) if dx < 0.8 else (RED2[0], RED2[1], RED2[2], True)
        if v % 2 == 1 and dx < 3.4:
            return OBS0
        return RED1 if n > 0.55 else OBS1
    return imp_flesh(f, u, v, w, h)


def imp_face(f, u, v, w, h):
    if f != 1:
        return imp_crimson(f, u, v, w, h) if v > h // 2 else imp_flesh(f, u, v, w, h)
    # Slanted menacing white/crimson demon eyes on the north face
    cx = w / 2.0
    dx = abs(u + 0.5 - cx)
    # Eyes sit around v = 2..3, sloping inward down toward nose
    eye_row = 2 if dx >= 1.8 else 3
    if 1.0 <= dx <= 2.9 and v == eye_row:
        return (WHITE[0], WHITE[1], WHITE[2], True) if dx < 2.2 else (RED3[0], RED3[1], RED3[2], True)
    if v >= h - 2 and dx < 2.6:
        return BONE1 if (u % 2 == 0) else OBS0
    return imp_crimson(f, u, v, w, h) if dx < 1.3 else imp_flesh(f, u, v, w, h)


def horn_paint(f, u, v, w, h):
    t = v / max(1, h - 1)
    # Smooth charred-obsidian to dark-bone gradient (no zebra striping).
    return lerp_rgb(OBS0, BONE0, t * 0.65) if t > 0.35 else (OBS1 if (u + v) % 4 == 0 else OBS0)


def wing_membrane(f, u, v, w, h):
    n = h2(u, v, f + 17)
    edge = v == h - 1 or u == w - 1
    if edge:
        return RED2 if n > 0.35 else RED1
    vein = (u * 2 - v) % 6 == 0
    return OBS1 if vein and n > 0.55 else (RED1 if n > 0.45 else RED0)


def bone_claw(f, u, v, w, h):
    return WHITE if v == h - 1 else BONE1 if (u + v) % 2 == 0 else BONE0


# --- Skeleton hierarchy (Blockbench Y-up, facing -Z, feet at y=0) ---
bone("waist", [0, 12.5, 0.5])
bone("body", [0, 14.5, 0.5], "waist")
bone("head", [0, 23.8, -1.6], "body")
bone("jaw", [0, 24.4, -1.8], "head")

for g, side in ((1, "right"), (-1, "left")):
    bone(f"{side}_arm", [g * 5.6, 22.5, -0.4], "body")
    bone(f"{side}_forearm", [g * 6.4, 15.8, -1.2], f"{side}_arm")
    bone(f"{side}_leg", [g * 2.5, 12.4, 0.4], "waist")
    bone(f"{side}_shin", [g * 2.6, 6.8, 2.2], f"{side}_leg")
    bone(f"{side}_wing_inner", [g * 2.2, 22.0, 2.6], "body")
    bone(f"{side}_wing_outer", [g * 9.8, 26.8, 5.2], f"{side}_wing_inner")

bone("tail_0", [0, 12.2, 2.6], "waist")
bone("tail_1", [0, 11.2, 7.0], "tail_0")
bone("tail_2", [0, 10.6, 11.6], "tail_1")

# --- Geometry ---
# Pelvis & hunched ribbed torso
bx("waist", (0, 12.6, 0.4), (6.4, 3.6, 4.4), imp_flesh)
bx("body", (0, 16.5, 0.2), (6.6, 4.2, 4.4), imp_flesh)
bx("body", (0, 20.6, -0.4), (9.0, 5.8, 5.4), imp_chest)
bx("body", (0, 23.6, -0.6), (4.2, 2.2, 3.8), imp_crimson)
# Dorsal back spines along the hunched spine
for idx, (yy, zz, sz) in enumerate([(22.8, 2.5, 2.4), (20.2, 2.9, 2.8), (17.6, 2.9, 2.4), (15.0, 2.6, 1.8)]):
    bx("body", (0, yy, zz), (1.1, 1.2, sz), horn_paint, rotation=(-22, 0, 0))
# Shoulder muscle crests
for g in (1, -1):
    bx("body", (g * 4.4, 23.2, -0.2), (2.6, 2.0, 4.2), imp_crimson, rotation=(0, 0, g * -18))

# Snarling imp head, jaw, fangs, pointed ears, and swept-back curved demon horns
bx("head", (0, 27.2, -2.0), (6.4, 5.6, 6.2), imp_face)
bx("head", (0, 29.8, -1.6), (5.4, 1.6, 5.4), imp_flesh)
bx("head", (0, 26.2, -4.8), (4.8, 1.8, 1.8), imp_crimson)  # upper snout
bx("jaw", (0, 24.4, -4.2), (4.6, 1.4, 4.2), imp_flesh)
bx("jaw", (0, 24.9, -5.8), (1.0, 0.8, 2.6), imp_crimson)  # tongue
for fx in (-1.6, -0.5, 0.6, 1.6):
    bx("jaw", (fx, 25.3, -6.1), (0.6, 1.1, 0.6), bone_claw)
for g in (1, -1):
    # Long pointed imp ears flaring out and back
    bx("head", (g * 4.2, 27.6, -1.6), (2.6, 1.2, 1.6), imp_crimson, rotation=(8, g * -24, g * 18))
    bx("head", (g * 6.0, 28.4, -0.8), (2.2, 0.8, 1.0), imp_flesh, rotation=(10, g * -32, g * 24))
    # Swept-back 3-segment curved demon horns (overlapping roots so zero gaps from any angle)
    bx("head", (g * 2.4, 30.6, -1.6), (1.7, 3.0, 1.7), horn_paint, rotation=(-18, 0, g * 18))
    bx("head", (g * 3.1, 32.8, -0.4), (1.3, 3.2, 1.3), horn_paint, rotation=(-36, 0, g * 22))
    bx("head", (g * 3.6, 34.4, 1.1), (0.85, 3.0, 0.85), bone_claw, rotation=(-52, 0, g * 14))

# Sinewy clawed arms & digitigrade imp legs
for g, side in ((1, "right"), (-1, "left")):
    bx(f"{side}_arm", (g * 6.0, 21.8, -0.4), (3.4, 4.2, 3.6), imp_crimson)
    bx(f"{side}_arm", (g * 6.3, 18.2, -0.8), (2.6, 4.4, 2.8), imp_flesh, rotation=(8, 0, 0))
    bx(f"{side}_arm", (g * 6.5, 16.2, 0.7), (1.0, 1.6, 2.2), horn_paint, rotation=(-35, 0, 0))  # elbow barb
    bx(f"{side}_forearm", (g * 6.4, 13.4, -2.0), (2.4, 5.4, 2.6), imp_crimson, rotation=(20, 0, 0))
    bx(f"{side}_forearm", (g * 6.4, 10.2, -3.2), (2.2, 2.2, 2.4), imp_flesh)
    for c_i, dz in enumerate((-1.0, 0.0, 1.0)):
        bx(f"{side}_forearm", (g * (6.2 + (c_i - 1) * 0.25), 8.2, -3.6 + dz * 0.75), (0.65, 2.8, 0.65), bone_claw, rotation=(16, 0, g * -10))

    # Digitigrade legs: forward thigh -> rear hock -> clawed foot
    bx(f"{side}_leg", (g * 2.5, 10.0, 0.8), (3.4, 5.8, 3.8), imp_flesh, rotation=(24, 0, 0))
    bx(f"{side}_leg", (g * 2.6, 7.6, 2.2), (2.8, 2.8, 3.0), imp_crimson, rotation=(-18, 0, 0))
    bx(f"{side}_shin", (g * 2.6, 4.2, 1.2), (2.4, 5.8, 2.6), imp_flesh, rotation=(-22, 0, 0))
    bx(f"{side}_shin", (g * 2.6, 1.0, -0.4), (3.0, 1.8, 4.6), imp_crimson)
    for tx in (-0.9, 0.0, 0.9):
        bx(f"{side}_shin", (g * 2.6 + tx, 0.65, -3.2), (0.7, 1.0, 1.8), bone_claw)

    # Jointed bat-imp wings (inner arm + continuous membrane; outer forearm/fingers + continuous membrane)
    # Inner arm bone & inner sail sealed flush to back
    bx(f"{side}_wing_inner", (g * 6.0, 24.4, 3.9), (8.6, 1.3, 1.3), horn_paint, rotation=(0, g * -18, g * 32))
    bx(f"{side}_wing_inner", (g * 5.6, 21.0, 4.2), (8.2, 6.8, 0.6), wing_membrane, rotation=(0, g * -18, g * 16))
    bx(f"{side}_wing_inner", (g * 3.0, 18.2, 3.4), (4.2, 6.4, 0.6), wing_membrane, rotation=(0, g * -14, 0))
    # Wrist thumb claw
    bx(f"{side}_wing_outer", (g * 10.2, 28.4, 5.0), (1.0, 2.6, 1.0), bone_claw, rotation=(14, 0, g * -18))
    # Outer leading bone + 3 splayed finger struts + continuous overlapping crimson membranes
    bx(f"{side}_wing_outer", (g * 13.8, 25.4, 6.4), (9.0, 1.1, 1.1), horn_paint, rotation=(0, g * -16, g * -18))
    bx(f"{side}_wing_outer", (g * 13.6, 22.0, 6.5), (9.0, 7.2, 0.6), wing_membrane, rotation=(0, g * -16, g * -10))
    bx(f"{side}_wing_outer", (g * 12.2, 18.6, 6.2), (7.6, 6.8, 0.6), wing_membrane, rotation=(0, g * -16, g * -28))
    bx(f"{side}_wing_outer", (g * 13.2, 21.8, 6.6), (8.2, 0.85, 0.85), horn_paint, rotation=(0, g * -16, g * -36))
    bx(f"{side}_wing_outer", (g * 11.4, 18.8, 6.0), (7.6, 0.8, 0.8), horn_paint, rotation=(0, g * -16, g * -60))

# Articulated 3-segment barbed demon tail (continuous overlapping joints)
bx("tail_0", (0, 11.7, 4.8), (1.6, 1.6, 5.2), imp_flesh, rotation=(-12, 0, 0))
bx("tail_1", (0, 10.9, 9.3), (1.3, 1.3, 5.4), imp_crimson, rotation=(-6, 0, 0))
bx("tail_2", (0, 10.9, 13.8), (1.0, 1.0, 5.2), imp_flesh, rotation=(10, 0, 0))
# Barbed spade tip
bx("tail_2", (0, 11.6, 16.6), (2.8, 0.8, 2.8), imp_crimson, rotation=(10, 45, 0))
bx("tail_2", (0, 11.8, 17.9), (1.0, 0.7, 1.6), bone_claw, rotation=(10, 0, 0))

# --- Animations (exact names expected by SymbioteSuitRenderer) ---
animations = []
STEPS = 12
for mode, dur, loop_mode in [
    ("Idle", 2.4, "loop"),
    ("Walk", 1.0, "loop"),
    ("Run", 0.65, "loop"),
    ("Attack1", 0.6, "loop"),
    ("Bite1", 0.55, "loop"),
    ("Transform on", 0.8, "once"),
]:
    anim = {}
    for k in groups:
        keys = []
        for i in range(STEPS + 1):
            t = i / STEPS
            s = math.sin(t * math.tau)
            c = math.cos(t * math.tau)
            g = 1 if k.startswith("right") else -1
            r = [0.0, 0.0, 0.0]
            if k == "body":
                if mode == "Idle":
                    r = [-10.0 + 3.0 * s, 0.0, 0.0]
                elif mode == "Walk":
                    r = [-14.0 + 4.0 * s, 6.0 * s, 0.0]
                elif mode == "Run":
                    r = [-26.0 + 6.0 * s, 8.0 * s, 0.0]
                elif mode == "Attack1":
                    r = [-16.0 - 14.0 * s, 24.0 * s, 0.0]
                elif mode == "Bite1":
                    r = [-12.0 - 18.0 * s, 0.0, 0.0]
                elif mode == "Transform on":
                    r = [-32.0 * (1.0 - t) - 10.0 * t, 0.0, 0.0]
            elif k == "head":
                r = [10.0 - 3.0 * s, 0.0, 3.0 * c] if mode == "Idle" else [14.0, 0.0, 4.0 * s]
                if mode == "Bite1":
                    r = [6.0 - 16.0 * s, 0.0, 0.0]
            elif k == "jaw":
                if mode in ("Bite1", "Attack1"):
                    r = [-8.0 - 26.0 * max(0.0, s), 0.0, 0.0]
                elif mode == "Transform on":
                    r = [-30.0 * math.sin(t * math.pi), 0.0, 0.0]
                else:
                    r = [-6.0 - 6.0 * (0.5 + 0.5 * s), 0.0, 0.0]
            elif k.endswith("_leg"):
                if mode == "Walk":
                    r = [g * 28.0 * s, 0.0, 0.0]
                elif mode == "Run":
                    r = [g * 44.0 * s, 0.0, 0.0]
            elif k.endswith("_shin"):
                if mode in ("Walk", "Run"):
                    r = [-max(0.0, g * (22.0 if mode == "Walk" else 36.0) * s), 0.0, 0.0]
            elif k.endswith("_arm"):
                if mode == "Attack1":
                    r = [38.0 + g * 58.0 * s, g * 18.0 * c, g * 20.0]
                elif mode == "Run":
                    r = [22.0 - g * 34.0 * s, 0.0, g * 14.0]
                elif mode == "Walk":
                    r = [12.0 - g * 20.0 * s, 0.0, g * 10.0]
                else:
                    r = [14.0 + 4.0 * s, 0.0, g * 10.0]
            elif k.endswith("_forearm"):
                r = [18.0 + 8.0 * s, 0.0, 0.0] if mode != "Attack1" else [28.0 + 20.0 * c, 0.0, 0.0]
            elif k.endswith("_wing_inner"):
                amp = 22.0 if mode in ("Run", "Attack1") else 10.0
                r = [0.0, g * (16.0 + amp * s), g * (8.0 + amp * 0.6 * c)]
            elif k.endswith("_wing_outer"):
                amp = 26.0 if mode in ("Run", "Attack1") else 12.0
                r = [0.0, g * (10.0 + amp * math.sin(t * math.tau - 0.7)), g * (6.0 * c)]
            elif k == "tail_0":
                r = [-6.0 + 6.0 * c, 22.0 * s, 0.0]
            elif k == "tail_1":
                r = [4.0 * s, 26.0 * math.sin(t * math.tau - 0.9), 0.0]
            elif k == "tail_2":
                r = [8.0 * c, 32.0 * math.sin(t * math.tau - 1.8), 0.0]
            keys.append(
                {
                    "channel": "rotation",
                    "time": round(t * dur, 4),
                    "interpolation": "linear",
                    "data_points": [{"x": round(r[0], 3), "y": round(r[1], 3), "z": round(r[2], 3)}],
                }
            )
        anim[uid(k)] = {"name": k, "type": "bone", "keyframes": keys}
    animations.append({"name": mode, "length": dur, "loop": loop_mode, "animators": anim})

# Save base texture & emissive mask
im.save(TEX_DIR / "beithir.png")
glow.save(TEX_DIR / "beithir_emissive.png")

# Generate 11 progressive cellular transform stages (stage_00 .. stage_10)
stage_dir = TEX_DIR / "beithir_transform"
for stage in range(11):
    st = Canvas(256, 256)
    frac = stage / 10.0
    for py in range(256):
        for px in range(256):
            rgba = im.get(px, py)
            if rgba[3] == 0:
                continue
            threshold = 0.15 * h2(px // 3, py // 3, 5) + 0.85 * (1.0 - py / 256.0)
            if stage == 10 or (frac > 0.0 and threshold <= frac * 1.05):
                st.put(px, py, rgba)
    st.save(stage_dir / f"stage_{stage:02d}.png")

# Generate 16x16 micro-tendril texture (obsidian with crimson veins)
micro = Canvas(16, 16)
for py in range(16):
    for px in range(16):
        n = h2(px, py, 19)
        if (px + py * 2) % 5 == 0:
            col = RED2 if n > 0.45 else RED1
        else:
            col = OBS2 if n > 0.7 else OBS1 if n > 0.25 else OBS0
        micro.put(px, py, (col[0], col[1], col[2], 255))
micro.save(TEX_DIR / "micro_tendril_beithir.png")

# Save Blockbench v5 model JSON
model = {
    "meta": {"format_version": "5.0", "model_format": "free"},
    "name": "Beithir Imp Demon",
    "resolution": {"width": 256, "height": 256},
    "elements": elements,
    "groups": list(groups.values()),
    "outliner": [nodes["waist"]],
    "animations": animations,
    "textures": [{"name": "beithir.png", "source": ""}],
}
MODEL_PATH.write_text(json.dumps(model, separators=(",", ":")))
print(f"beithir imp demon written: {len(elements)} cubes, {len(groups)} bones, 11 transform stages")

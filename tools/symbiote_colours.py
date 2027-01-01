"""Paints the symbiote forms in white, red or black (Andy, 2026-12-31: "they all should now be either white, red or
black. except for netherrack and voidborn"; 2027-01-01: gold, not red, on Golden Knight's white, and Prince white with
red). Beithir (tools/beithir_imp_demon.py) and Xanu (tools/xanu_model.py) have their
own generators.

Works from the original art as it was committed (SOURCE), so it can be run again after changing a colour below:

- by material: each form's own hues are its materials (RULES), and a whole material goes to one ramp, its lights and darks
  kept in order and spread over the ramp. Nothing is cut into another colour by how bright it is, which is what turns
  shading into speckle.
- then shaded: each face of the model is lit from the top left and darkens toward its foot (shade), so big flat faces
  have some form.
- the glow is made again for each body. The ones it came with were drawn for other layouts (armour sheets of 512x1024 and
  64x64 over bodies laid out at 128x128) and lit patches of skin at random. Now only the eyes glow, and what GLOW names.
- the reveal stages are the finished skin, cut to what each stage showed.

Run from the project root, with numpy and Pillow:  python3 tools/symbiote_colours.py [form ...]
"""
import io
import json
import subprocess
import sys
from pathlib import Path

import numpy as np
from PIL import Image

import symbiote_tongues

ROOT = Path(__file__).resolve().parents[1]
ASSETS = "src/main/resources/assets/jaymospowers/"
TEX = ASSETS + "textures/entity/symbiote_models/"
SOURCE = "492cc3d801"

RAMPS = {
    "black": [(7, 7, 10), (13, 13, 17), (21, 21, 27), (31, 31, 38), (43, 43, 52), (61, 61, 71), (90, 91, 102)],
    "red": [(30, 4, 8), (62, 7, 12), (98, 11, 16), (138, 17, 20), (174, 23, 24), (203, 34, 31), (228, 56, 46)],
    "dark_red": [(17, 4, 7), (34, 5, 9), (55, 7, 12), (80, 9, 14), (108, 13, 17), (140, 20, 22), (178, 34, 32)],
    "gold": [(140, 92, 12), (176, 122, 16), (206, 148, 22), (228, 172, 32), (242, 194, 48), (250, 212, 78), (255, 232, 130)],
    "white": [(74, 72, 78), (116, 114, 120), (156, 154, 158), (190, 188, 190), (214, 212, 212), (234, 232, 230), (250, 248, 245)],
    # a white skin whose own darks were black: its shading kept, never down to slate
    "pale": [(128, 126, 132), (156, 154, 159), (180, 178, 182), (202, 200, 202), (220, 218, 217), (236, 234, 232), (250, 248, 245)],
    # one material running from skin to what shines through it
    "black_to_red": [(8, 8, 11), (20, 16, 21), (38, 18, 23), (78, 12, 18), (136, 15, 19), (192, 26, 26), (236, 58, 46)],
    "black_to_white": [(9, 9, 12), (20, 20, 25), (34, 34, 41), (58, 57, 65), (150, 148, 152), (220, 218, 218), (250, 248, 245)],
}

# form: {hue range in degrees (from, to): ramp}. A third number is how bright it is at least (a tongue among dark flesh); the
# first rule to name a pixel has it. A hue no rule names, and every grey, keeps its value as a plain grey.
RULES = {
    "agent": {}, "all_black": {(200, 300): "black"}, "guardian": {(325, 20): "red"}, "negative": {(0, 60): "red"},
    "ravok": {(0, 60): "red"}, "vespera": {(0, 60): "red"},
    "biohazard": {(60, 150): "black_to_red"},
    "corpus": {(285, 300): "red", (330, 20): "red", (260, 330): "black", (60, 200): "red", (20, 60): "red"},
    "cyanide": {(140, 220): "red", (220, 280): "black", (300, 30): "dark_red"},
    "eclipse": {(0, 60): "black_to_white"},
    "febris": {(20, 50): "black", (345, 20): "red", (50, 160): "dark_red"},
    "golden_knight": {(20, 70): "gold"},
    "hybrid": {(210, 335): "black", (335, 20): "red"},
    "hyperion": {(330, 12): "white", (310, 330): "white", (250, 310): "black", (12, 70): "red"},
    "juggernaut": {(330, 20): "red"},
    "maeve": {(230, 300): "dark_red", (0, 30): "black"},
    "maul": {(330, 20): "red", (280, 330): "red"},
    "mirra": {(200, 250): "white", (320, 20): "red", (250, 320): "red"},
    "nexus": {(265, 330): "black", (0, 70): "white"},
    "nyctus": {(230, 335): "black", (335, 20): "red"},
    "orryx": {(90, 200): "red", (10, 60): "red", (210, 240): "black"},
    "plasma": {(255, 330): "red"},
    "praetyr": {(50, 180): "black", (310, 20): "red"},
    "predator": {(310, 330, 0.6): "red", (330, 30): "red", (280, 330): "black"},
    "prince": {(30, 70, 0.35): "red", (30, 70): "pale", (330, 20): "red"},
    "reaper": {(250, 320): "black", (320, 20): "red"},
    "thalasel": {(305, 345): "red", (230, 305): "black", (15, 60): "white", (345, 15): "dark_red"},
    "vaelthorn": {(230, 300): "black", (10, 60): "white"},
    "vharaxis": {(330, 15): "black", (30, 70): "red"},
    "viridian": {(120, 200): "black", (240, 300): "red", (310, 20): "dark_red"},
}
# how strong a hue has to be to count as one (else it is a grey): 0.18 but for the pale eyes in a strong skin
PLAIN = {"cyanide": 0.5}
# forms whose skin runs down into black: a pixel too dark to have a hue goes with the material of this hue
DARK = {"prince": 50}
# what glows besides the eyes: the brightest of these materials (from this far up its ramp)
GLOW = {"biohazard": ((60, 150), 0.96), "plasma": ((255, 330), 0.9), "nyctus": ((335, 20), 0.55)}
# faces at least this big each way (texels) are shaded; the light's edge, the shaded edge and the foot of the face (of the ramp)
SHADE_MIN, LIT, SHADED, FOOT = 4, 0.07, 0.06, 0.13


def git(path):
    out = subprocess.run(["git", "show", SOURCE + ":" + path], cwd=ROOT, capture_output=True)
    return out.stdout if out.returncode == 0 else None


def image(path):
    data = git(path)
    return None if data is None else np.array(Image.open(io.BytesIO(data)).convert("RGBA"))


def save(path, pixels):
    Image.fromarray(pixels.astype(np.uint8), "RGBA").save(ROOT / path, optimize=True)


def hsv(rgb):
    c = rgb.astype(float) / 255.0
    hi, lo = c.max(-1), c.min(-1)
    d = np.where(hi > lo, hi - lo, 1.0)
    r, g, b = c[..., 0], c[..., 1], c[..., 2]
    h = np.where(hi == r, (g - b) / d % 6, np.where(hi == g, (b - r) / d + 2, (r - g) / d + 4)) * 60
    return np.where(hi > lo, h, 0.0), np.where(hi > 0, (hi - lo) / np.maximum(hi, 1e-6), 0.0), hi


def within(h, span, v=None):
    a, b = span[:2]
    if len(span) > 2:
        return within(h, span[:2]) & (v >= span[2])
    return (h >= a) & (h < b) if a < b else (h >= a) | (h < b)


def ramp(name, t):
    stops = np.array(RAMPS[name], float)
    p = np.clip(t, 0, 1) * (len(stops) - 1)
    i = np.minimum(p.astype(int), len(stops) - 2)
    return stops[i] + (stops[i + 1] - stops[i]) * (p - i)[..., None]


def grey(v):
    """A grey of this value: a hair cool in the darks, neutral in the lights."""
    return np.stack([v * 255, v * 255, v * 255 + 5 * (1 - v)], -1)


def tones(value, solid):
    """Where each pixel of a material sits on its ramp: its own lights and darks, spread out."""
    v = value[solid]
    lo, hi = np.percentile(v, [2, 98])
    if hi - lo < 0.02:
        return np.full(value.shape, 0.5)
    levels, counts = np.unique(np.round(v, 3), return_counts=True)
    rank = (np.cumsum(counts) - counts / 2) / counts.sum()
    return 0.7 * np.clip((value - lo) / (hi - lo), 0, 1) + 0.3 * np.interp(value, levels, rank)


def faces(model):
    """Every face's texels: (bone is the head's, face name, height of the face's middle, x0, y0, x1, y1)."""
    elements = {e["uuid"]: e for e in model["elements"]}
    groups = {g["uuid"]: g for g in model.get("groups", [])}
    out = []

    def walk(node, head):
        if isinstance(node, str):
            e = elements.get(node)
            if e and "from" in e:
                for name, f in e["faces"].items():
                    if "uv" in f:
                        u0, v0, u1, v1 = f["uv"]
                        out.append((head, name, e["from"][1], e["to"][1], min(u0, u1), min(v0, v1), max(u0, u1), max(v0, v1)))
            return
        name = groups.get(node["uuid"], node).get("name", "")
        for child in node.get("children", []):
            walk(child, head or name.lower() == "head")

    for node in model["outliner"]:
        walk(node, False)
    return out


def shade(size, res, rects):
    """How far up (or down) its ramp each texel moves for the light on its face."""
    light = np.zeros(size)
    done = np.zeros(size, bool)
    sx, sy = size[1] / res[0], size[0] / res[1]
    for _, name, _, _, u0, v0, u1, v1 in sorted(rects, key=lambda r: -(r[6] - r[4]) * (r[7] - r[5])):
        x0, x1, y0, y1 = int(round(u0 * sx)), int(round(u1 * sx)), int(round(v0 * sy)), int(round(v1 * sy))
        if x1 - x0 < SHADE_MIN or y1 - y0 < SHADE_MIN or done[y0:y1, x0:x1].any():
            continue
        done[y0:y1, x0:x1] = True
        part = light[y0:y1, x0:x1]
        if name in ("north", "south", "east", "west"):
            part -= np.linspace(-FOOT * 0.35, FOOT, y1 - y0)[:, None]
        part[0, :] += LIT
        part[:, 0] += LIT * 0.6
        part[-1, :] -= SHADED
        part[:, -1] -= SHADED
    return light


def skin(form, pixels, light):
    """The form's new colours for these pixels, and how far up its ramp each one is, by hue range."""
    h, s, v = hsv(pixels[..., :3])
    solid = pixels[..., 3] > 0
    value = 0.5 * v + 0.5 * (pixels[..., :3] @ [0.299, 0.587, 0.114]) / 255.0
    plain = (s < PLAIN.get(form, 0.18)) | (v < 0.07)
    out = grey(np.clip(np.where(plain, v, value) + light * 0.45, 0, 1))
    if form in DARK:
        deep = solid & (v < 0.07)
        h, plain = np.where(deep, DARK[form], h), plain & ~deep
    where, taken = {}, np.zeros(h.shape, bool)
    for span, name in RULES[form].items():
        mine = solid & ~plain & ~taken & within(h, span, v)
        taken |= mine
        if mine.any():
            t = np.clip(tones(value, mine) + light, 0, 1)
            out[mine] = ramp(name, t)[mine]
            where[span] = (mine, t)
    new = pixels.copy()
    new[..., :3] = np.clip(np.round(out), 0, 255)
    new[~solid] = 0
    return new, where


def paint(form):
    model = json.loads(git(ASSETS + f"symbiote_models/{form}.bbmodel"))
    base = image(TEX + form + ".png")
    res = (model["resolution"]["width"], model["resolution"]["height"])
    rects = faces(model)
    new, where = skin(form, base, shade(base.shape[:2], res, rects))
    lit = eyes(form, base, rects, res)
    dark = lit & (new[..., 0] < 1.25 * new[..., 2].astype(int))
    new[dark, :3] = np.maximum(new[dark, :3], ramp("white", np.array([0.95])).astype(np.uint8))
    save(TEX + form + ".png", new)

    if git(TEX + form + "_emissive.png") is not None:
        save(TEX + form + "_emissive.png", glow(form, new, lit, where))

    micro = image(TEX + f"micro_tendril_{form}.png")
    if micro is not None:
        save(TEX + f"micro_tendril_{form}.png", skin(form, micro, 0.0)[0])

    stages = []
    while (stage := image(TEX + f"{form}_transform/stage_{len(stages):02d}.png")) is not None:
        stages.append(stage)
    # (a stage drawn for this sheet shows part of it halfway through)
    half = stages[len(stages) // 2] if stages else None
    fits = stages and half.shape == base.shape and ((half[..., 3] > 0) & (base[..., 3] > 0)).sum() < 0.95 * (base[..., 3] > 0).sum()
    spread = blobs(base.shape[:2])
    for i, stage in enumerate(stages):
        shown = stage[..., 3] > 0 if fits else spread < i / max(1, len(stages) - 1)
        cut = new.copy()
        cut[~shown] = 0
        save(TEX + f"{form}_transform/stage_{i:02d}.png", cut)
    return new


def blobs(size):
    """0 to 1 over the sheet in soft patches, evenly spread: for a reveal whose own stages were drawn for another sheet."""
    rng = np.random.default_rng(7)
    total = np.zeros(size)
    for cells, much in ((8, 1.0), (16, 0.6), (64, 0.25)):
        noise = Image.fromarray(rng.random((cells, cells)).astype(np.float32))
        total += much * np.array(noise.resize((size[1], size[0]), Image.Resampling.BICUBIC))
    return total.ravel().argsort().argsort().reshape(size) / total.size


# the eyes, on the front of the head: {form: (their hue in the original art, or None for white; how bright they are at
# least; how far up the head they start, so teeth stay dark)}
EYES = {
    "guardian": (None, 0.75, 0.35), "agent": (None, 0.6, 0.35), "nyctus": (None, 0.85, 0.3), "hybrid": (None, 0.85, 0.35),
    "eclipse": ((10, 60), 0.75, 0.4), "nexus": ((10, 70), 0.85, 0.35), "vaelthorn": ((230, 300), 0.7, 0.3),
    "viridian": ((240, 300), 0.8, 0.35), "reaper": ((10, 60), 0.75, 0.2),
    "juggernaut": (None, 0.8, 0.3), "cyanide": (None, 0.9, 0.35),
    "thalasel": (None, 0.9, 0.35), "ravok": ((0, 60), 0.5, 0.3), "vespera": ((20, 70), 0.3, 0.3), "orryx": ((10, 60), 0.8, 0.3),
    "golden_knight": ((20, 70), 0.9, 0.3),
}


def eyes(form, base, rects, res):
    """The texels of its eyes."""
    lit = np.zeros(base.shape[:2], bool)
    if form not in EYES:
        return lit
    h, s, v = hsv(base[..., :3])
    span, least, above = EYES[form]
    plain = PLAIN.get(form, 0.3)
    pick = (base[..., 3] > 0) & (v >= least) & ((s < plain) if span is None else within(h, span) & (s >= 0.18))
    sx, sy = base.shape[1] / res[0], base.shape[0] / res[1]
    top, bottom = max(r[3] for r in rects if r[0]), min(r[2] for r in rects if r[0])
    line = bottom + (top - bottom) * above
    for head, name, low, high, u0, v0, u1, v1 in rects:
        if not head or name != "north" or high <= line:
            continue
        x0, x1, y0, y1 = int(round(u0 * sx)), int(round(u1 * sx)), int(round(v0 * sy)), int(round(v1 * sy))
        if high - low > 0.01:
            y1 = min(y1, y0 + int(round((high - max(low, line)) / (high - low) * (y1 - y0))))
        lit[y0:y1, x0:x1] |= pick[y0:y1, x0:x1]
    return lit


def glow(form, new, lit, where):
    lit = lit.copy()
    if form in GLOW:
        span, least = GLOW[form]
        if span in where:
            mine, t = where[span]
            lit |= mine & (t >= least)
    out = np.zeros_like(new)
    colour = new[lit, :3].astype(float)
    out[lit, :3] = np.clip(colour * (255 / np.maximum(colour.max(-1, keepdims=True), 1) * 0.6 + 0.4), 0, 255)
    out[lit, 3] = 255
    return out


def main(forms):
    for form in forms or RULES:
        paint(form)
    print("painted", len(forms or RULES), "forms")
    # (the sheets are painted from the first art, which has no such tongue on it)
    symbiote_tongues.main(forms or list(RULES))


if __name__ == "__main__":
    main(sys.argv[1:])

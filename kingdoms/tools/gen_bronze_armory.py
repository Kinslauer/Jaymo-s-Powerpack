"""The Pillared folk's two bronze panoplies (Bronze and Sellswords, k1), ported from Mythos & Mortals (Darkblade2017, MIT:
licenses/mythos-and-mortals/). Run from kingdoms/: python -I tools/gen_bronze_armory.py

  crested_bronze  the light set: Mythos' first panoply. A closed bronze helm with a horsehair crest standing fore and aft,
                  a muscle cuirass, a skirt of linen strips over bronze greaves, and sandals.
  heavy_bronze    the heavy set: Mythos' second panoply, the same cut in darker bronze with a red crest and skirt.

Sources, as they are in the mod's jar (tools/bbmodels/mythos-and-mortals/): each helm's item model and texture, the two
worn layers, and the cuirass, skirt and sandal pictures. The crest and the skirt are split off in greyscale so they take
dye (the rest is the mod's art, unchanged).

Writes, for each set:
  armory/<set>.json, textures/entity/armory/<set>[_cloth].png   the helm rebuilt box for box on the wearer's head, where
                                                                vanilla drew the mod's item model (ArmoryLayer draws it)
  textures/entity/equipment/humanoid[_leggings]/<set>*.png      the worn layers, the skirt a dyeable layer of its own
  equipment/<set>.json
  models/item/<set>_helmet.json, textures/item/<set>_helmet[_crest].png   the helm's 3D picture (the mod's model), its
                                                                crest tinted by the helmet's dye
  textures/item/<set>_<piece>.png, models/item/, items/          the other pictures (the skirt tinted by the leggings' dye)
  recipe/<set>_<piece>_dyed.json                                 dyeing the helmet and the leggings
The pieces themselves are forged on the Smithing Anvil from bronze (Jaymo's Powers' ArmourForging), never crafted.
"""
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_armory as ga  # noqa: E402
from PIL import Image  # noqa: E402

SRC = os.path.join("..", "tools", "bbmodels", "mythos-and-mortals")
# our set: the mod's name for its panoply (its files' prefix)
SETS = {
    "crested_bronze": "athenian",
    "heavy_bronze": "spartan",
}
# the greyscale a cloth pixel of the mod's main cloth colour becomes (the rest scale with their brightness)
CLOTH_GREY = 200


def lum(c):
    return 0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2]


def is_cloth(c):
    """The crest's and skirt's dyed horsehair and linen: the mod's blue, or its red (the bronze is brown or tan)."""
    r, g, b = c[:3]
    return c[3] > 0 and (b > r + 25 or (r > g + 60 and r > b + 60))


def cloth_colours(images):
    """The cloth's main colour (its commonest pixel) in the images, and the dye tint that greyscale times gives it back."""
    counts = {}
    for img in images:
        for c in img.get_flattened_data():
            if is_cloth(c):
                counts[c[:3]] = counts.get(c[:3], 0) + 1
    main = max(counts, key=counts.get)
    tint = tuple(min(255, round(v * 255 / CLOTH_GREY)) for v in main)
    return main, tint


def grey(c, main):
    g = min(255, round(lum(c) / lum(main) * CLOTH_GREY))
    return (g, g, g, 255)


def split(img, main):
    """The image without its cloth, and its cloth alone in greyscale."""
    base, cloth = img.copy(), Image.new("RGBA", img.size, (0, 0, 0, 0))
    bp, cp, sp = base.load(), cloth.load(), img.load()
    for y in range(img.size[1]):
        for x in range(img.size[0]):
            c = sp[x, y]
            if is_cloth(c):
                bp[x, y] = (0, 0, 0, 0)
                cp[x, y] = grey(c, main)
    return base, cloth


def signed(rgb):
    """An opaque colour as the signed int the JSON formats take."""
    v = 0xFF000000 | (rgb[0] << 16) | (rgb[1] << 8) | rgb[2]
    return v - (1 << 32)


# ------------------------------------------------------------------------------------------------- the helm on the head
# Vanilla drew the mod's helm (a non-armour head item) through its head layer: the item model's head display (translation
# 0, 1.5, 5 and scale 1.55) inside the layer's own turn and scale (down 0.25, turned half round, scaled 0.625, y and z
# flipped). On the head bone, in model pixels, a point of the item model (0-16) lands at:
K = 0.96875  # 1.55 * 0.625


def head_point(v):
    x, y, z = v
    return (-(x - 8) * K, -4.9375 - (y - 8) * K, 3.125 + (z - 8) * K)


# Each head axis follows the model axis of the same name, x and y turned the other way.
FLIP = (True, True, False)
# A head box's faces (gen_armory's box UV names): the axis it lies across, and whether it's the far side of it.
HEAD_FACES = {"right": (0, False), "left": (0, True), "top": (1, False), "bottom": (1, True), "front": (2, False), "back": (2, True)}
# The model's faces by axis and side.
MODEL_FACES = {(0, False): "west", (0, True): "east", (1, False): "down", (1, True): "up", (2, False): "north", (2, True): "south"}


def head_fractions(face, x, y, fw, fh):
    """Where the centre of pixel (x, y) of a head box's face lies, as fractions of the box along x, y and z (vanilla box UV)."""
    a, b = (x + 0.5) / fw, (y + 0.5) / fh
    return {
        "top": (a, 0.0, b),
        "bottom": (a, 1.0, 1.0 - b),
        "front": (a, b, 0.0),
        "back": (1.0 - a, b, 1.0),
        "right": (0.0, b, 1.0 - a),
        "left": (1.0, b, a),
    }[face]


def model_uv(face, p, f, t):
    """Where on a block-model face the point p lies, as fractions (s, t) of its uv (vanilla's automatic uv's directions)."""
    def frac(i, reverse=False):
        span = t[i] - f[i]
        if span == 0:
            return 0.5
        q = (p[i] - f[i]) / span
        return 1.0 - q if reverse else q

    return {
        "north": (frac(0, True), frac(1, True)),
        "south": (frac(0), frac(1, True)),
        "east": (frac(2, True), frac(1, True)),
        "west": (frac(2), frac(1, True)),
        "up": (frac(0), frac(2)),
        "down": (frac(0), frac(2, True)),
    }[face]


def sample(el, tex, face, x, y, fw, fh):
    """The mod's texel under pixel (x, y) of a head box's face, or None where it has none."""
    f, t = el["from"], el["to"]
    fr = head_fractions(face, x, y, fw, fh)
    p = [f[i] + ((1.0 - fr[i]) if FLIP[i] else fr[i]) * (t[i] - f[i]) for i in range(3)]
    axis, far = HEAD_FACES[face]
    mface = MODEL_FACES[(axis, far != FLIP[axis])]
    spec = el["faces"].get(mface)
    if spec is None:
        return None
    u0, v0, u1, v1 = spec["uv"]
    s, tt = model_uv(mface, p, f, t)
    scale = tex.size[0] / 16.0
    px = (u0 + s * (u1 - u0)) * scale
    py = (v0 + tt * (v1 - v0)) * scale
    lo_x, hi_x = sorted((u0 * scale, u1 * scale))
    lo_y, hi_y = sorted((v0 * scale, v1 * scale))
    if hi_x - lo_x < 1 or hi_y - lo_y < 1:
        return None
    px = int(min(max(px, lo_x), hi_x - 1))
    py = int(min(max(py, lo_y), hi_y - 1))
    c = tex.getpixel((px, py))
    return c if c[3] > 0 else None


def element_has(el, tex, cloth):
    """Whether any of the element's faces shows cloth (or, cloth False, bronze)."""
    scale = tex.size[0] / 16.0
    for spec in el["faces"].values():
        u0, v0, u1, v1 = spec["uv"]
        x0, x1 = sorted((int(u0 * scale), int(u1 * scale)))
        y0, y1 = sorted((int(v0 * scale), int(v1 * scale)))
        for yy in range(y0, max(y1, y0 + 1)):
            for xx in range(x0, max(x1, x0 + 1)):
                c = tex.getpixel((min(xx, tex.size[0] - 1), min(yy, tex.size[1] - 1)))
                if c[3] > 0 and is_cloth(c) == cloth:
                    return True
    return False


# How far each of the helm's five boxes stands out (in order: the cheek band, the crest, the crest's ridge, its stalk, the
# bowl), so boxes that share a face don't flicker where both are painted. The crest has no thickness of its own.
GROW = (0.04, 0.03, 0.0, 0.02, 0.0)


def helm_pieces(model, tex, main):
    pieces = []
    for i, el in enumerate(model["elements"]):
        f, t = el["from"], el["to"]
        a, b = head_point(f), head_point(t)
        centre = [(a[k] + b[k]) / 2 for k in range(3)]
        size = [round(abs(t[k] - f[k])) for k in range(3)]
        pos = [round(centre[k] - size[k] / 2, 4) for k in range(3)]
        for cloth in (False, True):
            if not element_has(el, tex, cloth):
                continue
            p = ga.P("head", "head", pos, size, "cloth" if cloth else "bronze", layer="cloth" if cloth else "main",
                     grow=GROW[i] + (0.005 if cloth else 0.0))
            p["src"] = (el, tex, cloth, main)
            pieces.append(p)
    return pieces


_plain_deco = ga.deco_pixel


def deco_pixel(p, face, x, y, fw, fh, c):
    """The ported helm's pixels: the mod's texel (its bronze on the main layer, its crest in greyscale on the cloth)."""
    if "src" not in p:
        return _plain_deco(p, face, x, y, fw, fh, c)
    el, tex, cloth, main = p["src"]
    s = sample(el, tex, face, x, y, fw, fh)
    if s is None or is_cloth(s) != cloth:
        return None
    return grey(s, main) if cloth else s


ga.deco_pixel = deco_pixel


# -------------------------------------------------------------------------------------------------- the helm's picture

def spread(img, gap=4.5):
    """Pushes an icon's shades apart round their mean until no two are under {gap} apart in brightness (Mythos' heavy helm
    is six bronzes a hair apart, which the PR art check reads as a soft gradient); the look stays, with more contrast."""
    lum = lambda c: 0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2]
    px = [p for p in img.get_flattened_data() if p[3]]
    shades = sorted({lum(p) for p in px})
    gaps = [b - a for a, b in zip(shades, shades[1:])]
    if not gaps or min(gaps) >= gap:
        return img
    k = gap / min(gaps)
    mean = [sum(p[i] for p in px) / len(px) for i in range(3)]
    out = img.copy()
    for y in range(img.height):
        for x in range(img.width):
            r, g, b, a = img.getpixel((x, y))
            if a:
                out.putpixel((x, y), tuple(max(0, min(255, round(m + (v - m) * k))) for v, m in zip((r, g, b), mean)) + (a,))
    return out


def helm_item(name, model, tex, main, tint):
    base, crest = split(tex, main)
    base = spread(base)
    d = os.path.join(ga.ASSETS, "textures", "item")
    base.save(os.path.join(d, f"{name}_helmet.png"))
    crest.save(os.path.join(d, f"{name}_helmet_crest.png"))
    elements = []
    for el in model["elements"]:
        if element_has(el, tex, False):
            elements.append(dict(el, faces={k: dict(v, texture="#0") for k, v in el["faces"].items()}))
    for el in model["elements"]:
        if element_has(el, tex, True):
            elements.append(dict(el, faces={k: dict(v, texture="#1", tintindex=0) for k, v in el["faces"].items()}))
    out = {
        "texture_size": model["texture_size"],
        "gui_light": model.get("gui_light", "front"),
        "textures": {"0": f"{ga.NS}:item/{name}_helmet", "1": f"{ga.NS}:item/{name}_helmet_crest",
                     "particle": f"{ga.NS}:item/{name}_helmet"},
        "elements": elements,
        "display": model["display"],
    }
    with open(os.path.join(ga.ASSETS, "models", "item", f"{name}_helmet.json"), "w") as f:
        json.dump(out, f, indent=1)
    items(name, "helmet", tint)


def items(name, piece, tint=None):
    model = {"type": "minecraft:model", "model": f"{ga.NS}:item/{name}_{piece}"}
    if tint is not None:
        model["tints"] = [{"type": "minecraft:dye", "default": signed(tint)}]
    with open(os.path.join(ga.ASSETS, "items", f"{name}_{piece}.json"), "w") as f:
        json.dump({"model": model}, f, indent=2)


def flat_item(name, piece, img, main=None, tint=None):
    """A picture; with a tint, its cloth on layer0 in greyscale (dyed) and the rest on layer1."""
    d = os.path.join(ga.ASSETS, "textures", "item")
    textures = {}
    if tint is None:
        img.save(os.path.join(d, f"{name}_{piece}.png"))
        textures["layer0"] = f"{ga.NS}:item/{name}_{piece}"
    else:
        base, cloth = split(img, main)
        cloth.save(os.path.join(d, f"{name}_{piece}.png"))
        base.save(os.path.join(d, f"{name}_{piece}_overlay.png"))
        textures["layer0"] = f"{ga.NS}:item/{name}_{piece}"
        textures["layer1"] = f"{ga.NS}:item/{name}_{piece}_overlay"
    with open(os.path.join(ga.ASSETS, "models", "item", f"{name}_{piece}.json"), "w") as f:
        json.dump({"parent": "minecraft:item/generated", "textures": textures}, f, indent=2)
    items(name, piece, tint)


def dye_recipe(name, piece):
    item_id = f"{ga.NS}:{name}_{piece}"
    d = os.path.join(ga.DATA, "recipe")
    with open(os.path.join(d, f"{name}_{piece}_dyed.json"), "w") as f:
        json.dump({"type": "minecraft:crafting_dye", "dye": "#minecraft:dyes", "group": "dyed_armor",
                   "result": {"id": item_id}, "target": item_id}, f, indent=2)


def load(name):
    return Image.open(os.path.join(SRC, name)).convert("RGBA")


def build(name, src):
    model = json.load(open(os.path.join(SRC, f"{src}_helmet.json")))
    helm = load(f"{src}_helmet.png")
    layer1, layer2 = load(f"{src}_layer_1.png"), load(f"{src}_layer_2.png")
    main, tint = cloth_colours([helm, layer2])
    # the helm on the head, its crest dyed by the helmet's colour (or the set's own)
    ga.write_extras(name, dict(cloth=(tint[0] << 16) | (tint[1] << 8) | tint[2], pieces=helm_pieces(model, helm, main)))
    # the worn layers: the cuirass, arm bands and sandals as they are; the leggings' skirt split off to take dye
    legs, skirt = split(layer2, main)
    ga.flat(name, layer1, legs, extra_layers=[("skirt", "humanoid_leggings", skirt, signed(tint))])
    # the pictures
    helm_item(name, model, helm, main, tint)
    flat_item(name, "chestplate", load(f"{src}_chestplate.png"))
    flat_item(name, "leggings", load(f"{src}_leggings.png"), main, tint)
    flat_item(name, "boots", load(f"{src}_sandals.png"))
    dye_recipe(name, "helmet")
    dye_recipe(name, "leggings")
    print(name, "cloth", "%06x" % ((tint[0] << 16) | (tint[1] << 8) | tint[2]), "from the mod's", "%02x%02x%02x" % main)


if __name__ == "__main__":
    for set_name, mod_name in SETS.items():
        build(set_name, mod_name)

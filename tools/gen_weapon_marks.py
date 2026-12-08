"""
Weapons that remember (Andy's pick A7, after Fable): the marks a vanilla sword or axe earns (WeaponDeeds in Kingdoms),
drawn on the item in the inventory and in hand.

* A stain (3 innocents killed with it; it never washes) or a polish (a merciful blade: spared many, never an innocent)
  over the blade or the axe head, and up to 5 small notches in its edge, one for each captain it brought down.
* The server sets custom_model_data string 0 to "deeds_<plain|stain|polish>_<notches>" on the stack.

Writes:
* Kingdoms: the overlay sprites (textures/item/deeds), a flat model for every mark (the item's own sprite as layer0, the
  overlays as layers 1 and 2), and minecraft/items/<sword or axe>.json choosing between them (used when Powers' 3D items
  pack is off).
* Powers' built-in 3D items pack (held_3d, on by default, which overrides those item definitions): the overlays
  voxelised a hair proud of the 3D blade, and the pack's sword and axe definitions wrapped so the marks show flat in the
  inventory and solid in hand. tools/gen_held_3d.py calls this again whenever it rebuilds the pack.

Run from the project root:  python -I tools/gen_weapon_marks.py <path to the Minecraft 26.3 client jar>
"""
import io
import json
import os
import sys
import zipfile

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
KINGDOMS = os.path.join(ROOT, "kingdoms", "src", "main", "resources", "assets")
PACK = os.path.join(ROOT, "src", "main", "resources", "resourcepacks", "held_3d")
NS = "jaymoskingdoms"
TIERS = ["wooden", "stone", "copper", "iron", "golden", "diamond", "netherite"]
KINDS = ["sword", "axe"]
STATES = ["plain", "stain", "polish"]
NOTCHES = 5
FLAT = ["gui", "ground", "fixed", "on_shelf"]
# 3D: the blade's thickness in gen_held_3d.py (sword 1.25, axe 2.0 pixels); overlays sit a hair proud of it
HEAD = {"sword": 1.25, "axe": 2.0}
PROUD_STATE, PROUD_NOTCH = 0.12, 0.24

STAIN_SHADES = [(56, 16, 12), (86, 26, 18), (122, 44, 30)]
POLISH = (236, 244, 255)
NICK = (214, 214, 206)


def write(path, data, compact=False):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        if compact:
            json.dump(data, f, separators=(",", ":"))
        else:
            json.dump(data, f, indent=2)
            f.write("\n")


def opaque(px):
    return px[3] >= 128


def blend(c, to, t):
    return tuple(int(round(c[i] * (1 - t) + to[i] * t)) for i in range(3))


def noise(x, y, salt):
    """A steady 0..1 per pixel, the same on every run."""
    n = (x * 73856093) ^ (y * 19349663) ^ (salt * 83492791)
    n = (n ^ (n >> 13)) * 1274126177 & 0xFFFFFFFF
    return (n & 0xFFFF) / 0xFFFF


class Sprites:
    def __init__(self, jar_path):
        self.jar = zipfile.ZipFile(jar_path)
        stick = self.sprite("minecraft:item/stick")
        self.stick = {stick.getpixel((x, y))[:3] for y in range(16) for x in range(16) if opaque(stick.getpixel((x, y)))}

    def sprite(self, ident):
        path = ident.split(":", 1)[1]
        return Image.open(io.BytesIO(self.jar.read(f"assets/minecraft/textures/{path}.png"))).convert("RGBA")


def blade_mask(sprites, kind):
    """The metal of an iron sword's blade or an iron axe's head (every tier has the same shape)."""
    img = sprites.sprite(f"minecraft:item/iron_{kind}")
    mask = set()
    for y in range(16):
        for x in range(16):
            px = img.getpixel((x, y))
            if not opaque(px) or px[:3] in sprites.stick:
                continue
            if kind == "sword" and not (x >= 6 and y <= 9 and 13 <= x + y <= 18):
                continue  # the guard
            mask.add((x, y))
    return mask


def edge_spots(mask, kind):
    """Five places along the cutting edge for notches, from the tip down (pixels with open air beside them)."""
    def open_air(x, y):
        return (x, y) not in mask

    if kind == "sword":
        # the lower-right edge of the diagonal blade, tip (top right) to guard
        edge = [(x, y) for (x, y) in mask if open_air(x + 1, y) and open_air(x, y + 1)]
        edge.sort(key=lambda p: p[1])
        edge = [p for p in edge if p[1] >= 2]  # not the very tip
    else:
        # the axe's bit: its right-hand side
        edge = [(x, y) for (x, y) in mask if open_air(x + 1, y)]
        edge = [p for p in edge if p[0] >= 10]
        edge.sort(key=lambda p: (p[1], -p[0]))
    if len(edge) <= NOTCHES:
        return edge
    step = (len(edge) - 1) / (NOTCHES - 1)
    return [edge[int(round(i * step))] for i in range(NOTCHES)]


def inward(p, kind):
    x, y = p
    return (x - 1, y) if kind == "axe" else (x - 1, y - 1)


def overlay_state(base, mask, state, kind, wood=False):
    out = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for (x, y) in mask:
        c = base.getpixel((x, y))[:3]
        if state == "stain":
            # patchy, thicker towards the hilt
            near_hilt = (y / 15.0) if kind == "sword" else (1 - x / 15.0)
            if noise(x, y, 7) < 0.45 + 0.4 * near_hilt:
                # three dried-blood shades by how light the metal is under it (no soft steps between pixels)
                lum = 0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2]
                shade = STAIN_SHADES[0 if lum < 90 else 1 if lum < 170 else 2]
                out.putpixel((x, y), (*(blend(shade, (0, 0, 0), 0.25) if noise(x, y, 3) < 0.3 else shade), 255))
        else:
            gleam = 0.3
            if kind == "sword" and x + y in (15, 16):
                gleam = 0.55  # a bright line down the middle
            if kind == "axe" and noise(x, y, 5) < 0.25:
                gleam = 0.5
            out.putpixel((x, y), (*blend(c, POLISH, gleam * (0.45 if wood else 1.0)), 255))  # wood takes a sheen, not a shine
    return out


def overlay_notches(base, mask, spots, n, kind):
    out = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for p in spots[:n]:
        out.putpixel(p, (*NICK, 255))  # bright bare metal where the edge's outline was bitten out
        q = inward(p, kind)
        if q in mask:
            c = base.getpixel(q)[:3]
            out.putpixel(q, (*blend(c, (20, 20, 20), 0.55), 255))  # its shadow
    return out


def mark_names():
    for state in STATES:
        for n in range(NOTCHES + 1):
            if state != "plain" or n:
                yield state, n


def flat(sprites):
    """Kingdoms' overlays, flat models and the vanilla item definitions that choose between them."""
    tex_dir = os.path.join(KINGDOMS, NS, "textures", "item", "deeds")
    os.makedirs(tex_dir, exist_ok=True)
    count = 0
    for kind in KINDS:
        mask = blade_mask(sprites, kind)
        spots = edge_spots(mask, kind)
        for tier in TIERS:
            item = f"{tier}_{kind}"
            base = sprites.sprite(f"minecraft:item/{item}")
            for state in ("stain", "polish"):
                overlay_state(base, mask, state, kind, tier == "wooden").save(os.path.join(tex_dir, f"{item}_{state}.png"))
            for n in range(1, NOTCHES + 1):
                overlay_notches(base, mask, spots, n, kind).save(os.path.join(tex_dir, f"{item}_notch{n}.png"))
            cases = []
            for state, n in mark_names():
                layers = [f"minecraft:item/{item}"]
                if state != "plain":
                    layers.append(f"{NS}:item/deeds/{item}_{state}")
                if n:
                    layers.append(f"{NS}:item/deeds/{item}_notch{n}")
                model = {"parent": "minecraft:item/handheld", "textures": {f"layer{i}": t for i, t in enumerate(layers)}}
                write(os.path.join(KINGDOMS, NS, "models", "item", "deeds", f"{item}_{state}_{n}.json"), model)
                cases.append({"when": f"deeds_{state}_{n}", "model": {"type": "minecraft:model", "model": f"{NS}:item/deeds/{item}_{state}_{n}"}})
                count += 1
            write(os.path.join(KINGDOMS, "minecraft", "items", f"{item}.json"),
                  {"model": {"type": "minecraft:select", "property": "minecraft:custom_model_data", "index": 0, "cases": cases,
                             "fallback": {"type": "minecraft:model", "model": f"minecraft:item/{item}"}}})
    return count


# ----- the 3D pack ----------------------------------------------------------------------------------------------------
def voxels(img, var, depth):
    """Every opaque pixel of an overlay as a small block, as gen_held_3d.py's elements() makes the item itself."""
    out = []
    for y in range(16):
        x = 0
        while x < 16:
            if not opaque(img.getpixel((x, y))):
                x += 1
                continue
            start = x
            while x < 16 and opaque(img.getpixel((x, y))):
                x += 1
            z0, z1 = 8 - depth / 2, 8 + depth / 2
            row = [start, y, x, y + 1]
            faces = {
                "south": {"uv": row}, "north": {"uv": [x, y, start, y + 1]}, "up": {"uv": row}, "down": {"uv": row},
                "west": {"uv": [start, y, start + 1, y + 1]}, "east": {"uv": [x - 1, y, x, y + 1]},
            }
            for face in faces.values():
                face["texture"] = "#" + var
            out.append({"from": [start, 16 - (y + 1), z0], "to": [x, 16 - y, z1], "faces": faces})
    return out


def held(sprites):
    """The 3D pack's overlay models, and its sword and axe definitions wrapped to show the marks."""
    if not os.path.isdir(PACK):
        return 0
    tex_dir = os.path.join(KINGDOMS, NS, "textures", "item", "deeds")
    count = 0
    for kind in KINDS:
        for tier in TIERS:
            item = f"{tier}_{kind}"
            base_id = f"jaymospowers:item/held_3d/minecraft/{item}"
            base_path = os.path.join(PACK, "assets", "jaymospowers", "models", "item", "held_3d", "minecraft", item + ".json")
            if not os.path.exists(base_path):
                continue
            base = json.load(open(base_path, encoding="utf-8"))

            def overlay_model(name, depth):
                img = Image.open(os.path.join(tex_dir, name + ".png")).convert("RGBA")
                model = {"parent": base.get("parent", "minecraft:item/handheld"), "gui_light": "front",
                         "textures": {"m": f"{NS}:item/deeds/{name}", "particle": f"minecraft:item/{item}"},
                         "elements": voxels(img, "m", depth)}
                if "display" in base:
                    model["display"] = base["display"]
                write(os.path.join(PACK, "assets", "jaymospowers", "models", "item", "held_3d", "deeds", name + ".json"), model, compact=True)
                return f"jaymospowers:item/held_3d/deeds/{name}"

            states = {s: overlay_model(f"{item}_{s}", HEAD[kind] + PROUD_STATE) for s in ("stain", "polish")}
            notches = {n: overlay_model(f"{item}_notch{n}", HEAD[kind] + PROUD_NOTCH) for n in range(1, NOTCHES + 1)}
            flat_cases, held_cases = [], []
            for state, n in mark_names():
                flat_cases.append({"when": f"deeds_{state}_{n}", "model": {"type": "minecraft:model", "model": f"{NS}:item/deeds/{item}_{state}_{n}"}})
                parts = [{"type": "minecraft:model", "model": base_id}]
                if state != "plain":
                    parts.append({"type": "minecraft:model", "model": states[state]})
                if n:
                    parts.append({"type": "minecraft:model", "model": notches[n]})
                held_cases.append({"when": f"deeds_{state}_{n}", "model": {"type": "minecraft:composite", "models": parts}})
                count += 1
            definition = {"model": {
                "type": "minecraft:select", "property": "minecraft:display_context",
                "cases": [{"when": FLAT, "model": {"type": "minecraft:select", "property": "minecraft:custom_model_data", "index": 0,
                                                   "cases": flat_cases, "fallback": {"type": "minecraft:model", "model": f"minecraft:item/{item}"}}}],
                "fallback": {"type": "minecraft:select", "property": "minecraft:custom_model_data", "index": 0, "cases": held_cases,
                             "fallback": {"type": "minecraft:model", "model": base_id}}}}
            write(os.path.join(PACK, "assets", "minecraft", "items", item + ".json"), definition)
    return count


def run(jar_path):
    sprites = Sprites(jar_path)
    a = flat(sprites)
    b = held(sprites)
    print(a, "flat marks,", b, "held marks")


if __name__ == "__main__":
    run(sys.argv[1])

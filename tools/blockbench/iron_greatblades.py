"""The iron claymore and iron longsword in 3D (Andy's sword picks, 2026-12-09: "an iron variant should try a 3d model").

Our own cube models, built here the way one would in Blockbench, painted in the colours of Spartan Weaponry's iron
greatsword and longsword sprites (Apache 2.0, src/main/resources/licenses/spartan-weaponry), which stay their flat
icons. The shapes follow two CC0 models, used only to look at:
* the claymore after Mev Lyshkin's claymore (OpenGameArt, CC0): a long grip with a ring halfway, a heavy guard whose
  quillons sweep up toward the blade and end in knobs, a narrow ricasso, a long blade tapering to its point;
* the longsword after Quaternius' 2016 medieval weapons LongSword (CC0): a straight cross guard, a fuller down the
  blade, a wheel pommel.

They live in the built-in "3D items" pack (resourcepacks/held_3d, on by default): flat in the inventory, frames and
on the ground, solid in the hand, like the pack's other weapons. Each is drawn on the sprite's own diagonal, from its
pommel at the bottom left corner to its tip at the top right, so it uses the flat item's hand poses unchanged and sits
in the fist exactly where the sprite does: every cube is turned the same 45 degrees about z (a quillon that sweeps up
is turned its sweep more, about its own middle).

Each has its own 32x32 texture with a real layout (the blade's faces run its whole length), so the blood a cut leaves
(client/blood/BloodItemOverlay paints a copy of a modelled item's texture) lands as spots, not stripes.

Run from the repo root: python3 -I tools/blockbench/iron_greatblades.py   (tools/gen_held_3d.py runs it too)
"""
import json
import math
import os

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
PACK = os.path.join(ROOT, "src", "main", "resources", "resourcepacks", "held_3d", "assets", "jaymospowers")
NS = "jaymospowers"
FLAT = ["gui", "ground", "fixed", "on_shelf"]

# Spartan Weaponry's iron sprites' colours: outline, steel dark to light, and the grip's leather
OUTLINE = (24, 24, 24)
STEEL = [(68, 68, 68), (107, 107, 107), (150, 150, 150), (190, 190, 190), (216, 216, 216), (255, 255, 255)]
LEATHER = [(84, 39, 22), (158, 73, 42), (198, 92, 53)]

# BloodItemOverlay draws blood on a model's own faces only if it's over 0.15 of a block (2.4 pixels) deep; thinner,
# it lays the flat sprite's blood in front of it as if it were a sprite
POMMEL_DEPTH = 2.6
# the sprite's diagonal: pommel at the bottom left corner of the 16 square, tip at the top right
LENGTH = 16 * math.sqrt(2)
TURN = -45.0


# ----- the texture -----------------------------------------------------------------------------------------------------
# regions (pixels of the 32x32 texture): name -> (x0, y0, x1, y1)
BLADE, EDGE, METAL, GRIP, RING, DARK = "blade", "edge", "metal", "grip", "ring", "dark"
REGIONS = {
    BLADE: (0, 0, 8, 32),    # the blade's flat, across its width (u) and down its whole length (v)
    EDGE: (8, 0, 10, 32),    # its sharpened edges
    METAL: (10, 0, 18, 8),   # guard and pommel steel
    GRIP: (10, 8, 14, 32),   # the leather wrap, its turns down v
    RING: (14, 8, 18, 12),   # a bright fitting (the grip's ring, ferrule)
    DARK: (18, 0, 22, 4),    # the shade inside a fuller or under the guard
}


def texture(blade_across):
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    x0, y0, x1, y1 = REGIONS[BLADE]
    for x in range(x0, x1):
        for y in range(y0, y1):
            img.putpixel((x, y), blade_across[x - x0] + (255,))
    # a few darker nicks and lighter glints along the blade, as the sprite's pixels have
    for y in range(y0, y1, 5):
        img.putpixel((x0 + 1 + (y * 3) % 5, y), STEEL[2] + (255,))
    x0, y0, x1, y1 = REGIONS[EDGE]
    for y in range(y0, y1):
        img.putpixel((x0, y), STEEL[4] + (255,))
        img.putpixel((x0 + 1, y), STEEL[5] + (255,) if y % 7 == 3 else STEEL[3] + (255,))
    x0, y0, x1, y1 = REGIONS[METAL]
    for x in range(x0, x1):
        for y in range(y0, y1):
            dx, dy = x - x0, y - y0
            shade = 2 if 0 < dx < 7 and 0 < dy < 7 else 1
            if dx + dy in (3, 4):
                shade = 3
            if dx == 0 or dy == 7:
                shade = 0
            img.putpixel((x, y), STEEL[shade] + (255,))
    x0, y0, x1, y1 = REGIONS[GRIP]
    for x in range(x0, x1):
        for y in range(y0, y1):
            turn = (y - y0 + (x - x0)) % 4  # the wrap runs round at a slant
            c = LEATHER[0] if turn == 0 else LEATHER[2] if turn == 2 and x - x0 in (1, 2) else LEATHER[1]
            img.putpixel((x, y), c + (255,))
    x0, y0, x1, y1 = REGIONS[RING]
    for x in range(x0, x1):
        for y in range(y0, y1):
            img.putpixel((x, y), (STEEL[4] if y - y0 < 2 else STEEL[2]) + (255,))
    x0, y0, x1, y1 = REGIONS[DARK]
    for x in range(x0, x1):
        for y in range(y0, y1):
            img.putpixel((x, y), STEEL[1] + (255,))
    return img


def uv(region, a=0.0, b=1.0):
    """A region's UVs (model units, 16 = the whole texture), only the part a..b down its length."""
    x0, y0, x1, y1 = REGIONS[region]
    k = 16 / 32
    return [x0 * k, (y0 + (y1 - y0) * a) * k, x1 * k, (y0 + (y1 - y0) * b) * k]


# ----- the cubes -------------------------------------------------------------------------------------------------------
# A piece is laid out upright, centred on x = z = 8, its length from d = 0 at the pommel's end to LENGTH at the tip;
# y = 8 is the middle of the length, so the whole turns about the item's centre onto the diagonal.
def y_of(d):
    return 8 - LENGTH / 2 + d


def faces_of(material, along=None):
    """Each face's region: a blade's flats take the blade's picture for the stretch `along` (a..b of its length)."""
    if material == BLADE:
        a, b = along
        flat = {"uv": uv(BLADE, 1 - b, 1 - a)}
        edge = {"uv": uv(EDGE, 1 - b, 1 - a)}
        return {"north": flat, "south": flat, "east": edge, "west": edge, "up": {"uv": uv(EDGE, 0, 0.05)},
                "down": {"uv": uv(EDGE, 0.95, 1)}}
    if material == GRIP:
        a, b = along or (0, 1)
        side = {"uv": uv(GRIP, a, b)}
        return {f: dict(side) for f in ("north", "south", "east", "west")} | {"up": {"uv": uv(GRIP, 0, 0.1)},
                                                                              "down": {"uv": uv(GRIP, 0, 0.1)}}
    return {f: {"uv": uv(material)} for f in ("north", "south", "east", "west", "up", "down")}


def cube(x0, d0, z0, x1, d1, z1, material, along=None, lean=0.0):
    """One cube from (x0, d0, z0) to (x1, d1, z1) in the upright layout; `lean` turns it further about its own
    centre (a quillon sweeping up)."""
    return {"from": [x0, y_of(d0), z0], "to": [x1, y_of(d1), z1], "material": material, "along": along, "lean": lean}


def centred(w, d0, d1, t, material, along=None):
    return cube(8 - w / 2, d0, 8 - t / 2, 8 + w / 2, d1, 8 + t / 2, material, along)


def turned(point, angle, origin):
    a = math.radians(angle)
    x, y = point[0] - origin[0], point[1] - origin[1]
    return origin[0] + x * math.cos(a) - y * math.sin(a), origin[1] + x * math.sin(a) + y * math.cos(a)


def element(c):
    """A cube as a model element on the diagonal: turned TURN about the item's centre, and a leaning cube (a quillon)
    turned its lean more about its own centre."""
    (x0, y0, z0), (x1, y1, z1) = c["from"], c["to"]
    faces = faces_of(c["material"], c["along"])
    if c["lean"]:
        cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
        nx, ny = turned((cx, cy), TURN, (8, 8))
        hx, hy = (x1 - x0) / 2, (y1 - y0) / 2
        origin = [round(nx, 4), round(ny, 4), 8]
        f, t = [nx - hx, ny - hy, z0], [nx + hx, ny + hy, z1]
    else:
        origin = [8, 8, 8]
        f, t = [x0, y0, z0], [x1, y1, z1]
    for face in faces.values():
        face["texture"] = "#0"
    return {"from": [round(v, 4) for v in f], "to": [round(v, 4) for v in t],
            "rotation": {"angle": TURN + c["lean"], "axis": "z", "origin": origin}, "faces": faces}


def blade(segments, d_start, d_end, t):
    """Blade cubes from a list of (d0, d1, width): each takes its stretch of the blade's picture."""
    span = d_end - d_start
    out = []
    for d0, d1, w in segments:
        out.append(centred(w, d0, d1, t, BLADE, ((d0 - d_start) / span, (d1 - d_start) / span)))
    return out


def claymore():
    L = LENGTH  # 22.6
    cubes = [
        # pommel: a round knob (POMMEL_DEPTH thick, so the blood is drawn on the model's own faces) and its cap
        centred(1.4, 0.0, 0.3, 1.4, METAL),
        centred(2.0, 0.3, 1.5, POMMEL_DEPTH, METAL),
        centred(2.4, 0.5, 1.3, 2.0, METAL),
        centred(1.4, 1.5, 1.8, 1.4, RING),
        # the long grip, a ring halfway
        centred(1.1, 1.8, 3.9, 1.1, GRIP, (0.0, 0.45)),
        centred(1.35, 3.9, 4.25, 1.35, RING),
        centred(1.1, 4.25, 6.3, 1.1, GRIP, (0.5, 0.95)),
        # the guard's block and its langets
        centred(2.2, 6.3, 7.2, 1.7, METAL),
        centred(1.2, 7.2, 8.0, 1.9, DARK),
    ]
    # quillons sweeping up toward the blade from the guard's sides, a knob on each end
    reach, bar, sweep = 3.0, 0.8, 22.5
    for side in (-1, 1):
        lean = sweep * side
        sin, cos = math.sin(math.radians(sweep)), math.cos(math.radians(sweep))
        # the bar's inner end at the guard's side, level with the guard; its middle half its reach further out and up
        inner_x, inner_d = 8 + side * 0.9, 6.75
        mx, md = inner_x + side * cos * reach / 2, inner_d + sin * reach / 2
        cubes.append(cube(mx - reach / 2, md - bar / 2, 8 - bar / 2, mx + reach / 2, md + bar / 2, 8 + bar / 2, METAL, lean=lean))
        ex, ed = inner_x + side * cos * reach, inner_d + sin * reach
        cubes.append(cube(ex - 0.55, ed - 0.55, 7.45, ex + 0.55, ed + 0.55, 8.55, METAL, lean=lean))
    # a narrow ricasso, then the blade tapering to its point
    blade_from = 7.2
    cubes += blade([(7.2, 8.6, 1.45), (8.6, 13.0, 1.95), (13.0, 17.5, 1.8), (17.5, 20.4, 1.6),
                    (20.4, 21.3, 1.2), (21.3, 22.0, 0.8), (22.0, L, 0.4)], blade_from, L, 0.55)
    return cubes


def longsword():
    L = LENGTH
    cubes = [
        # wheel pommel: two crossed blocks make the disc, the tang's peened end a bright boss on both its faces
        # (POMMEL_DEPTH through, so the blood is drawn on the model's own faces)
        centred(2.4, 0.2, 1.8, 1.2, METAL),
        centred(1.6, 0.0, 2.0, 1.2, METAL),
        centred(0.8, 0.6, 1.4, POMMEL_DEPTH, RING),
        # grip and its ferrule under the guard
        centred(1.15, 2.0, 5.8, 1.15, GRIP, (0.05, 0.95)),
        centred(1.4, 5.8, 6.2, 1.4, RING),
        # the straight cross guard
        centred(7.0, 6.2, 7.1, 1.1, METAL),
        centred(7.6, 6.35, 6.95, 0.8, METAL),
    ]
    blade_from = 7.1
    segments = [(7.1, 12.0, 2.3), (12.0, 17.0, 2.1), (17.0, 20.0, 1.9), (20.0, 21.2, 1.4), (21.2, 22.0, 0.9), (22.0, L, 0.4)]
    cubes += blade(segments, blade_from, L, 0.6)
    # the fuller: a dark groove inset down both flats of the blade's first two thirds
    for d0, d1 in ((7.6, 12.0), (12.0, 17.5)):
        cubes.append(centred(0.5, d0, d1, 0.64, DARK, None))
    return cubes


# the claymore's blade: a ridge down the middle catching the light; the longsword's: bright flats either side of the fuller
CLAYMORE_ACROSS = [STEEL[1], STEEL[2], STEEL[4], STEEL[5], STEEL[4], STEEL[3], STEEL[2], STEEL[1]]
LONGSWORD_ACROSS = [STEEL[1], STEEL[3], STEEL[4], STEEL[5], STEEL[5], STEEL[4], STEEL[3], STEEL[1]]


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def build(name, cubes, across):
    tex_id = f"{NS}:item/held_3d/blades/{name}"
    img = texture(across)
    path = os.path.join(PACK, "textures", "item", "held_3d", "blades", name + ".png")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)
    flat = os.path.join(ROOT, "src", "main", "resources", "assets", NS, "models", "item", "armory", name + ".json")
    with open(flat, encoding="utf-8") as f:
        display = json.load(f)["display"]
    model = {
        "credit": "Our own cubes; colours from Spartan Weaponry's iron sprite (Apache 2.0)",
        "textures": {"0": tex_id, "particle": tex_id},
        "elements": [element(c) for c in cubes],
        # the flat item's own hand poses: the model lies on the sprite's diagonal
        "display": display,
    }
    write(os.path.join(PACK, "models", "item", "held_3d", "blades", name + ".json"), model)
    write(os.path.join(PACK, "items", name + ".json"),
          {"model": {"type": "minecraft:select", "property": "minecraft:display_context",
                     "cases": [{"when": FLAT, "model": {"type": "minecraft:model", "model": f"{NS}:item/armory/{name}"}}],
                     "fallback": {"type": "minecraft:model", "model": f"{NS}:item/held_3d/blades/{name}"}}})
    return len(model["elements"])


def main():
    print("iron_claymore", build("iron_claymore", claymore(), CLAYMORE_ACROSS), "elements;",
          "iron_longsword", build("iron_longsword", longsword(), LONGSWORD_ACROSS), "elements")


if __name__ == "__main__":
    main()

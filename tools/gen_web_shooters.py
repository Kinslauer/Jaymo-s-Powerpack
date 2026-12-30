"""Generates the web shooter assets (0.12.3): the Web Shooter (a pair of silver wrist shooters) and Web Cartridge item
textures and their item model files, the worn shooters' entity textures (cuff, nozzle, cartridge boxes of
client/power/web/WebShootersClient, and the other shapes' of WebShooterShapes), the braided web line's strand texture, and the two crafting recipes.
Hand-drawn pixel grids and simple formulas, our own art (the idea is from a Spider-Man mod video; nothing copied).
Run from the project root:  python -I tools/gen_web_shooters.py
"""
import json
import re
from pathlib import Path

from PIL import Image

PROJECT = Path(__file__).resolve().parent.parent / "src" / "main" / "resources"
ROOT = PROJECT / "assets" / "jaymospowers"
DATA = PROJECT / "data" / "jaymospowers"

PALETTE = {
    ".": (0, 0, 0, 0),
    "d": (46, 50, 60, 255),     # outline
    "o": (84, 90, 104, 255),    # deep steel
    "g": (124, 130, 144, 255),  # shadowed steel
    "s": (172, 178, 190, 255),  # steel
    "h": (222, 228, 236, 255),  # bright steel
    "b": (252, 253, 255, 255),  # glint
    "n": (30, 32, 38, 255),     # nozzle bore
    "r": (224, 48, 58, 255),    # the power's red: the trigger pad
    "w": (246, 248, 252, 255),  # web fluid
    "f": (214, 222, 236, 255),  # web fluid, in shade
    "c": (170, 200, 220, 150),  # glass
}

# the pair: two upright cuffs, a red trigger pad and a fluid window on each, the nozzle under it
SHOOTER = [
    "................",
    "................",
    "..dddd....dddd..",
    ".dbhhsd..dbhhsd.",
    ".dhssgd..dhssgd.",
    ".dhrrgd..dhrrgd.",
    ".dhssgd..dhssgd.",
    ".dswfgd..dswfgd.",
    ".dswfgd..dswfgd.",
    ".dhssgd..dhssgd.",
    ".dgggod..dgggod.",
    "..dond....dond..",
    "...dd......dd...",
    "................",
    "................",
    "................",
]

# one cartridge: a glass tube of web fluid between two steel caps
CARTRIDGE = [
    "................",
    "......dddd......",
    ".....dbhsgd.....",
    ".....dddddd.....",
    ".....dcwwfd.....",
    ".....dcwwfd.....",
    ".....dcwffd.....",
    ".....dcwffd.....",
    ".....dcwwfd.....",
    ".....dcwwfd.....",
    ".....dddddd.....",
    ".....dhssgd.....",
    "......dnnd......",
    ".......dd.......",
    "................",
    "................",
]


def draw(grid):
    img = Image.new("RGBA", (16, 16))
    for y, row in enumerate(grid):
        assert len(row) == 16, (y, row)
        for x, ch in enumerate(row):
            img.putpixel((x, y), PALETTE[ch])
    return img


def item(name, grid):
    tex = ROOT / "textures" / "item" / f"{name}.png"
    tex.parent.mkdir(parents=True, exist_ok=True)
    draw(grid).save(tex)
    model = ROOT / "models" / "item" / f"{name}.json"
    model.write_text(json.dumps({"parent": "minecraft:item/generated", "textures": {"layer0": f"jaymospowers:item/{name}"}}, indent=2) + "\n")
    definition = ROOT / "items" / f"{name}.json"
    definition.write_text(json.dumps({"model": {"type": "minecraft:model", "model": f"jaymospowers:item/{name}"}}, indent=2) + "\n")


def fill_box(img, u, v, w, h, d, side, top, bottom):
    """Paints a model box's texture (the vanilla cube layout from (u, v)): side(x, y) for the four sides, top/bottom flat."""
    for x in range(d, d + w):
        for y in range(0, d):
            img.putpixel((u + x, v + y), top)
            img.putpixel((u + x + w, v + y), bottom)
    for x in range(0, 2 * (w + d)):
        for y in range(h):
            img.putpixel((u + x, v + d + y), side(x, y))


def worn_texture():
    """The worn shooters (32x32): a 5x3x5 cuff, a 2x2x2 nozzle and a 2x3x2 cartridge."""
    img = Image.new("RGBA", (32, 32))
    steel = PALETTE["s"]

    def cuff(x, y):
        # bevelled bands: bright along the top edge, a dark seam at the bottom, a red trigger pad on one face
        if y == 0:
            return PALETTE["h"]
        if y == 2:
            return PALETTE["g"]
        if 6 <= x <= 8:
            return PALETTE["r"]
        return PALETTE["b"] if x % 5 == 1 else steel
    fill_box(img, 0, 0, 5, 3, 5, cuff, PALETTE["g"], PALETTE["o"])

    def nozzle(x, y):
        return PALETTE["o"] if y == 0 else PALETTE["g"]
    fill_box(img, 0, 10, 2, 2, 2, nozzle, PALETTE["g"], PALETTE["n"])

    def cartridge(x, y):
        return PALETTE["h"] if y == 0 else PALETTE["w"] if x % 4 != 3 else PALETTE["f"]
    fill_box(img, 0, 16, 2, 3, 2, cartridge, PALETTE["h"], PALETTE["g"])
    path = ROOT / "textures" / "entity" / "web_shooter.png"
    path.parent.mkdir(parents=True, exist_ok=True)
    img.save(path)


SHAPES = PROJECT.parent.parent.parent / "src" / "client" / "java" / "com" / "jaymospowers" / "client" / "power" / "web" / "WebShooterShapes.java"


def looks_texture():
    """The other shapes' sheet (64x64), painted from WebShooterShapes.java's own box(...) lines: dyed boxes in grey (the
    dye tints them), steel ones in the palette's steel. Boxes that share a net are painted once."""
    img = Image.new("RGBA", (64, 64))
    grey = {4: (250, 250, 252, 255), 3: (232, 233, 236, 255), 2: (208, 210, 214, 255), 1: (170, 172, 178, 255), 0: (122, 124, 132, 255)}
    num = r"(-?[0-9.]+)F?"
    found = re.findall(r"^\t\tbox\(Shape\.(\w+), (true|false), " + ", ".join([num] * 9) + r"\);", SHAPES.read_text(encoding="utf-8"), re.M)
    assert len(found) == SHAPES.read_text(encoding="utf-8").count("\t\tbox(Shape."), "a box line wasn't read"
    owner = {}
    for shape, dyed, u, v, x, y, z, w, h, d, grow in found:
        u, v, w, h, d = (int(n) for n in (u, v, w, h, d))
        dyed = dyed == "true"
        key = (u, v, w, h, d, dyed)
        if key in owner:
            continue
        owner[key] = shape
        for px in range(u, u + 2 * (w + d)):
            for py in range(v, v + d + h):
                if py >= v + d or u + d <= px < u + d + 2 * w:
                    assert img.getpixel((px, py))[3] == 0, ("two nets overlap", shape, u, v)

        def side(sx, sy, w=w, h=h, d=d, dyed=dyed):
            # which face, and how far along it: right (d), front (w), left (d), back (w)
            face, along, across = ("right", sx, d) if sx < d else ("front", sx - d, w) if sx < d + w \
                else ("left", sx - d - w, d) if sx < 2 * d + w else ("back", sx - 2 * d - w, w)
            if h == 1:
                k = 3 if along in (0, across - 1) else 2
            elif sy == 0:
                k = 4
            elif sy == h - 1:
                k = 0
            elif across >= 5 and along in (0, across - 1):
                k = 3 if along == 0 else 1
            else:
                k = 2
            if h >= 6 and across >= 5:  # the bracer: two seams between its plates, a rivet at each end of a plate
                k = 1 if sy in (2, 4) else k
                if sy == 3 and along in (0, across - 1):
                    k = 4
            if w == 1 and h == 4 and d == 4 and face == "right":  # the dial's face: a round rim, its corners cut
                corner = along in (0, 3) and sy in (0, 3)
                if corner:
                    return (0, 0, 0, 0)
                k = 4 if sy == 0 or along == 0 else 0 if sy == 3 or along == 3 else 1
            if w == 1 and h == 4 and d == 1:  # a barrel: bright, a dark band round its middle and its mouth
                k = 0 if sy in (1, 3) else 3
            return grey[k] if dyed else PALETTE["ogshb"[k]]
        fill_box(img, u, v, w, h, d, side, grey[4] if dyed else PALETTE["h"], grey[0] if dyed else PALETTE["n"] if w * d <= 4 else PALETTE["o"])
    img.save(ROOT / "textures" / "entity" / "web_shooter_looks.png")


def rope_texture():
    """One strand of the braided web line (16x16): across it (u) solid in the middle and see-through at the edges,
    along it (v) fine fibres twisting round it, repeating every 4 pixels so any quarter of it tiles."""
    alpha = [40, 95, 160, 210, 236, 248, 255, 255, 255, 255, 248, 236, 210, 160, 95, 40]
    img = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            fibre = (x + y) % 4 == 0
            shade = 214 if fibre else 252 if (x + y) % 4 == 2 else 240
            # a little cooler toward the edges, as it rounds away
            edge = abs(x - 7.5) / 7.5
            img.putpixel((x, y), (int(shade - 14 * edge), int(shade - 10 * edge), int(min(255, shade + 2)), alpha[x]))
    img.save(ROOT / "textures" / "entity" / "web_rope.png")


def recipes():
    out = DATA / "recipe"
    out.mkdir(parents=True, exist_ok=True)
    (out / "web_shooter.json").write_text(json.dumps({
        "type": "minecraft:crafting_shaped",
        "category": "equipment",
        "key": {"I": "minecraft:iron_ingot", "R": "minecraft:redstone", "S": "minecraft:string"},
        "pattern": ["I I", "RSR", "I I"],
        "result": {"id": "jaymospowers:web_shooter"},
    }, indent=2) + "\n")
    (out / "web_cartridge.json").write_text(json.dumps({
        "type": "minecraft:crafting_shapeless",
        "category": "equipment",
        "ingredients": ["minecraft:string", "minecraft:string", "minecraft:slime_ball", "minecraft:glass_bottle"],
        "result": {"id": "jaymospowers:web_cartridge"},
    }, indent=2) + "\n")


if __name__ == "__main__":
    item("web_shooter", SHOOTER)
    item("web_cartridge", CARTRIDGE)
    worn_texture()
    looks_texture()
    rope_texture()
    recipes()

"""Writes the Rig's finishes (our own art, drawn here): a painted layer over the suit's plates for each finish a wearer
can earn (`rig/RigFinish`).

    python -I tools/gen_rig_finishes.py

Each is `textures/entity/rig/finish_<name>.png`, on the suit's UVs: only pixels that are plate in `suit.png` (and neither a
light in `suit_glow.png` nor trim in `suit_trim.png`) are painted, so it fits every frame. Run `tools/gen_rig.py` and
`tools/gen_rig_frames.py` first if the suit's plates change.

The Gatekeeper's is the exception: it covers the whole suit, lights and trim too, and brings lights of its own
(`finish_gatekeeper_lights.png` and, for the back rig, `back_lights.png`, in greys for the lights' colour to tint: white,
unless the Forge gave it others) and a
cowl and cloak (`gatekeeper_cloak.png`, on the boxes of client `RigKeeperCloak`).
"""
import os
import random
import sys

from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_rig  # noqa: E402

RIG = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "jaymospowers", "textures", "entity",
    "rig")


def plates():
    suit = Image.open(os.path.join(RIG, "suit.png")).convert("RGBA")
    glow = Image.open(os.path.join(RIG, "suit_glow.png")).convert("RGBA")
    trim = Image.open(os.path.join(RIG, "suit_trim.png")).convert("RGBA")
    w, h = suit.size
    mask = {(x, y) for x in range(w) for y in range(h)
        if suit.getpixel((x, y))[3] > 0 and glow.getpixel((x, y))[3] == 0 and trim.getpixel((x, y))[3] == 0}
    return w, h, mask


def save(name, w, h, pixels):
    image = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    for (x, y), rgb in pixels.items():
        image.putpixel((x, y), rgb + (255,))
    image.save(os.path.join(RIG, "finish_" + name + ".png"))


def deepwalker(w, h, mask):
    """Veins of light, branching across the plates (drawn lit)."""
    rng = random.Random(7101)
    pixels = {}
    cells = sorted(mask)
    for _ in range(len(cells) // 55):
        x, y = rng.choice(cells)
        dx, dy = rng.choice([(1, 0), (-1, 0), (0, 1), (0, -1)])
        for step in range(rng.randint(5, 13)):
            if (x, y) not in mask:
                break
            pixels[(x, y)] = (0x29, 0xDF, 0xEB) if step % 4 else (0xB8, 0xFF, 0xF6)
            if rng.random() < 0.35:
                dx, dy = (dy, dx) if rng.random() < 0.5 else (-dy, -dx)
            x, y = x + dx, y + dy
    for (x, y) in list(pixels):
        # a dim edge beside each vein
        for n in ((x + 1, y), (x, y + 1)):
            if n in mask and n not in pixels and rng.random() < 0.3:
                pixels[n] = (0x0A, 0x5F, 0x6C)
    return pixels


def skybreaker(w, h, mask):
    """Swept bands of pale sky and white, as if the air had polished them on."""
    pixels = {}
    for (x, y) in mask:
        band = (x + 2 * y) % 14
        if band < 1:
            pixels[(x, y)] = (0xF4, 0xFA, 0xFF)
        elif band < 3:
            pixels[(x, y)] = (0x9C, 0xC8, 0xF2)
    return pixels


def last_stand(w, h, mask):
    """Soot and scorching in blotches, embers still lit at their edges."""
    rng = random.Random(4402)
    grid = {(gx, gy): rng.random() for gx in range(w // 4 + 2) for gy in range(h // 4 + 2)}

    def noise(x, y):
        gx, gy, fx, fy = x // 4, y // 4, (x % 4) / 4.0, (y % 4) / 4.0
        top = grid[(gx, gy)] * (1 - fx) + grid[(gx + 1, gy)] * fx
        bottom = grid[(gx, gy + 1)] * (1 - fx) + grid[(gx + 1, gy + 1)] * fx
        return top * (1 - fy) + bottom * fy

    pixels = {}
    for (x, y) in mask:
        n = noise(x, y)
        if n > 0.62:
            pixels[(x, y)] = (0x1B, 0x1A, 0x1C) if rng.random() < 0.7 else (0x2C, 0x26, 0x23)
        elif n > 0.57:
            pixels[(x, y)] = (0xE8, 0x66, 0x2A) if rng.random() < 0.22 else (0x3A, 0x30, 0x2B)
    return pixels


# -- the Gatekeeper's: gunmetal, thin lit seams on the plates' edges, no light on the chest
GUNMETAL, GUNMETAL_2, GUNMETAL_LO = (60, 65, 75), (50, 55, 64), (34, 37, 44)
EDGE_TOP, EDGE_LOW, GROOVE = (98, 106, 119), (27, 29, 35), (20, 22, 27)
WEAVE, WEAVE_RIB = (27, 28, 35), (22, 23, 29)
SEAM_LIT, SEAM_SOFT, EYES = (232, 238, 246), (146, 152, 163), (244, 250, 255)
# which row of a plate's sides is lit
SEAM_ROWS = {("chest", "plate"): 10, ("pauldron", "plate"): 3, ("gauntlet", "plate"): 5, ("thigh", "plate2"): 8, ("shin", "plate"): 4}
JETS = ("repulsor", "sole", "nozzle")


def keeper_texel(plate, right, kind, face, x, y, w, h):
    """One texel of the Gatekeeper's Rig: its colour, and whether it's lit. `plate` is its name with the side off,
    `right` whether it's the right one."""
    side = face in gen_rig.SIDES
    if kind == "under":
        return (WEAVE_RIB if y % 6 == 5 else WEAVE), False
    if kind in JETS:
        # what pushes him along still burns, white as the rest
        c, lit = gen_rig.suit_texel(kind, face, x, y, w, h)
        return ((max(c),) * 3, True) if lit else (GROOVE, False)
    if kind == "helm_face" and face == "front":
        # two slits for eyes in a dark face, as his own are
        if y in (5, 6) and (3 <= x <= 6 or w - 7 <= x <= w - 4):
            return EYES, True
        return (GROOVE if 2 <= y <= 11 else GUNMETAL_LO), False
    # the seams, a texel each, just clear of the bands that cover a plate's end: along the lower edge of the chest, the
    # shoulders, the gauntlets, the thighs and the shins
    if (plate, kind) in SEAM_ROWS and (side if plate != "chest" else face == "front") and y == SEAM_ROWS[(plate, kind)]:
        return SEAM_LIT, True
    # and up the outer sides of the chest
    if plate == "chest" and kind == "plate" and face == "front" and x == (3 if right else w - 4) and 3 <= y < h - 2:
        return SEAM_SOFT, True
    # and down the spine
    if kind == "spine" and face == "back" and x in (1, w - 2) and 2 <= y < h - 2:
        return SEAM_SOFT, True
    if kind == "piston":
        return ((104, 111, 124) if side and y < h // 2 else GUNMETAL_LO), False
    base = GUNMETAL_2 if kind in ("plate2", "abs", "ring", "core", "helm_back", "spine") else GUNMETAL
    if kind == "trim":
        base = (74, 80, 91)
    if side:
        if y == 0:
            return EDGE_TOP, False
        if y == h - 1:
            return EDGE_LOW, False
        if h >= 10 and y == h // 2 and kind != "helm_face":
            return GROOVE, False
        if kind in ("grille", "port", "pod", "vent") and y % 2:
            return GROOVE, False
        # the lower half of a plate turns away from the light
        return (tuple(int(c * 0.88) for c in base) if y > h * 0.6 else base), False
    if face == "bottom":
        return GUNMETAL_LO, False
    return (EDGE_TOP if x in (0, w - 1) or y in (0, h - 1) else tuple(int(c * 1.12) for c in base)), False


def gatekeeper():
    gen_rig.suit_pack()
    size = (gen_rig.SUIT_W * gen_rig.SUIT_DENSITY, gen_rig.SUIT_H * gen_rig.SUIT_DENSITY)
    paint, lights = (Image.new("RGBA", size, (0, 0, 0, 0)) for _ in range(2))
    for part, box in gen_rig.suit_boxes():
        w, h, d = box["size"]
        name = part["name"][:-2] if part["name"].endswith(("_r", "_l")) else part["name"]
        for face, (fx, fy, fw, fh) in gen_rig.box_faces(*box["uv"], w, h, d, gen_rig.SUIT_DENSITY).items():
            for y in range(fh):
                for x in range(fw):
                    c, lit = keeper_texel(name, part["name"].endswith("_r"), box["paint"], face, x, y, fw, fh)
                    paint.putpixel((fx + x, fy + y), c + (255,))
                    if lit:
                        lights.putpixel((fx + x, fy + y), (max(c),) * 3 + (255,))
    paint.save(os.path.join(RIG, "finish_gatekeeper.png"))
    lights.save(os.path.join(RIG, "finish_gatekeeper_lights.png"))
    back = Image.open(os.path.join(RIG, "back_glow.png")).convert("RGBA")
    white = Image.new("RGBA", back.size, (0, 0, 0, 0))
    white.paste((255, 255, 255, 255), (0, 0), back.getchannel("A").point(lambda a: 255 if a else 0))
    white.save(os.path.join(RIG, "back_lights.png"))
    print("gatekeeper", sum(lights.getchannel("A").histogram()[1:]), "lit")


# the cowl and the cloak: (u, v), (w, h, d), what it is; the same boxes as client RigKeeperCloak
CLOAK_W = CLOAK_H = 128
CLOAK_BOXES = [((0, 0), (12, 21, 1), "cloak"), ((28, 0), (12, 2, 3), "yoke"), ((0, 24), (12, 1, 11), "top"), ((26, 14), (8, 1, 9), "crown"), ((0, 38), (1, 9, 11), "side"),
    ((26, 38), (10, 9, 1), "back"), ((28, 6), (10, 4, 4), "down")]
CLOTH, CLOTH_FOLD, CLOTH_LIT, LINING, HEM, BRIM = (31, 31, 47), (23, 23, 36), (40, 40, 60), (15, 15, 23), (88, 95, 113), (52, 53, 74)


def cloak_texel(kind, face, x, y, w, h):
    if kind == "cloak":
        if face in ("front", "back"):
            if face == "front":
                return LINING if x % 7 else CLOTH_FOLD
            if y >= h - 2:
                return HEM if y == h - 2 else CLOTH_FOLD
            # folds, straight at the shoulders and wider to the hem
            fold = (x + (1 if y > h * 0.55 and x > w / 2 else 0)) % 8
            return CLOTH_FOLD if fold in (0, 1) else CLOTH_LIT if fold == 4 else CLOTH
        return CLOTH_FOLD
    if kind in ("top", "side") and face == "front":
        # the edge round his face
        return BRIM
    if kind == "side":
        return CLOTH_FOLD if x % 9 == 0 or y >= h - 1 else CLOTH_LIT if y == 0 else CLOTH
    if kind == "down" and face == "top":
        return BRIM if x in (0, w - 1) or y in (0, h - 1) else LINING
    if face == "bottom":
        return LINING
    return CLOTH_LIT if y == 0 else CLOTH_FOLD if y == h - 1 or x % 9 == 0 else CLOTH


def cloak():
    out = Image.new("RGBA", (CLOAK_W, CLOAK_H), (0, 0, 0, 0))
    for (u, v), (w, h, d), kind in CLOAK_BOXES:
        for face, (fx, fy, fw, fh) in gen_rig.box_faces(u, v, w, h, d, 2).items():
            for y in range(fh):
                for x in range(fw):
                    assert out.getpixel((fx + x, fy + y))[3] == 0, (kind, face)
                    out.putpixel((fx + x, fy + y), cloak_texel(kind, face, x, y, fw, fh) + (255,))
    out.save(os.path.join(RIG, "gatekeeper_cloak.png"))


def main():
    w, h, mask = plates()
    # each finish is laid out in model pixels (the suit's sheet is drawn at two texels to one: gen_rig.SUIT_DENSITY), so
    # its veins, bands and blotches keep their size, then spread back over the plate texels under each pixel
    k = 2
    coarse = {(x // k, y // k) for (x, y) in mask}
    for name, paint in (("deepwalker", deepwalker), ("skybreaker", skybreaker), ("last_stand", last_stand)):
        small = paint(w // k, h // k, coarse)
        pixels = {(x, y): small[(x // k, y // k)] for (x, y) in mask if (x // k, y // k) in small}
        save(name, w, h, pixels)
        print(name, len(pixels), "of", len(mask))
    gatekeeper()
    cloak()


if __name__ == "__main__":
    main()

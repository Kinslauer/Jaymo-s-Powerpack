"""Checks the Solmeri's gold plate pictures (docs/Solmere-Art-Brief.md, part 3) and draws an arm in each shape at each size.

Run: python tools/valor_check.py [--sheet out.png]
Exits 1 if any picture is missing or has a fault. Needs Pillow.
"""
import os
import sys

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
TEXTURES = os.path.join(HERE, "..", "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms")
VALOR = os.path.join(TEXTURES, "textures", "entity", "valor")
WEARER = os.path.join(TEXTURES, "skins", "clothing", "solmeri", "folk_m_suit_0.png")
SHAPES = ("bands", "scales", "long")
COVER = (3, 6, 8, 12, 12)
MOST_COLOURS = 7
WHITE = (255, 255, 255, 255)
SKIN = (190, 142, 110, 255)
BACKDROP = (104, 107, 112, 255)


def box(x0, y0, x1, y1):
    """Every pixel from (x0, y0) to (x1, y1), both ends in."""
    return {(x, y) for x in range(x0, x1 + 1) for y in range(y0, y1 + 1)}


def coat_areas(rank):
    """Where a coat must be painted, and where it may be."""
    must, may = set(), set()
    for x, y in ((40, 20), (32, 52)):
        rows = COVER[rank]
        slack = 0 if rows == 12 else 1
        must |= box(x, y + 12 - rows + slack, x + 15, y + 11)
        may |= box(x, y + 12 - rows - slack, x + 15, y + 11)
    may |= box(47, 16, 51, 19) | box(39, 48, 43, 51)
    must |= box(48, 16, 51, 19) | box(40, 48, 43, 51)
    if rank >= 3:
        tops = box(44, 16, 47, 19) | box(36, 48, 39, 51)
        must |= tops
        may |= tops
    if rank == 4:
        for part in ((20, 16, 21, 19), (26, 16, 27, 19), (16, 20, 19, 22), (28, 20, 31, 22), (20, 20, 21, 23), (26, 20, 27, 23),
                     (32, 20, 33, 23), (38, 20, 39, 23)):
            may |= box(*part)
    return must, may


PLATE_FACES = box(2, 2, 9, 9) | box(12, 2, 19, 9)
PLATE_EDGES = box(2, 0, 17, 1) | box(0, 2, 1, 9) | box(10, 2, 11, 9)


def painted(img):
    return {(x, y) for x in range(img.width) for y in range(img.height) if img.getpixel((x, y))[3]}


def load(name):
    path = os.path.join(VALOR, name + ".png")
    return Image.open(path).convert("RGBA") if os.path.exists(path) else None


def faults(name, img, size, may, must=frozenset(), white_on=None):
    if img is None:
        return ["is missing"]
    if img.size != size:
        return [f"is {img.width}x{img.height}, not {size[0]}x{size[1]}"]
    out, on = [], painted(img)
    pixels = {img.getpixel(p) for p in on}
    if not on:
        out.append("is empty")
    if any(p[3] != 255 for p in pixels):
        out.append("has half-transparent pixels")
    if on - may:
        out.append(f"paints {len(on - may)} pixels outside its area, such as {min(on - may)}")
    if must - on:
        out.append(f"leaves {len(must - on)} pixels bare, such as {min(must - on)}")
    if white_on is not None:
        if pixels - {WHITE}:
            out.append("has pixels that are not pure white")
        if on - white_on:
            out.append(f"glows on {len(on - white_on)} pixels its picture leaves bare, such as {min(on - white_on)}")
    elif len(pixels) > MOST_COLOURS:
        out.append(f"has {len(pixels)} colours (at most {MOST_COLOURS})")
    return out


def check():
    bad = 0
    names = []
    for rank in range(5):
        must, may = coat_areas(rank)
        coat = load(f"solmeri_{rank}")
        names.append((f"solmeri_{rank}", faults("", coat, (64, 64), may, must)))
        names.append((f"solmeri_veins_{rank}", faults("", load(f"solmeri_veins_{rank}"), (64, 64), may, white_on=painted(coat) if coat else set())))
    for shape in SHAPES:
        plate = load(f"plate_solmeri_{shape}")
        found = faults("", plate, (32, 16), PLATE_FACES | PLATE_EDGES, PLATE_EDGES)
        if plate and plate.size == (32, 16) and plate.crop((2, 2, 10, 10)).tobytes() != plate.crop((12, 2, 20, 10)).tobytes():
            found.append("has two different faces")
        names.append((f"plate_solmeri_{shape}", found))
        names.append((f"plate_solmeri_{shape}_glow", faults("", load(f"plate_solmeri_{shape}_glow"), (32, 16), PLATE_FACES,
                                                             white_on=painted(plate) if plate else set())))
    for name, found in names:
        bad += bool(found)
        print(name + ": " + ("; ".join(found) if found else "ok"))
    return bad


def places(shape):
    """Each plate on one face of the arm, the hand's first: middle across, top edge down from the shoulder, width, height."""
    out = []
    if shape == "bands":
        y = 10.6
        while y >= 0:
            out.append((2.0, y, 4.4, 1.3))
            y -= 2.6
    elif shape == "scales":
        y, row = 10.4, 0
        while y >= -0.2:
            u = -1.3 + (0.65 if row % 2 else 0.0)
            while u <= 1.35:
                out.append((2.0 + u, y, 1.6, 1.6))
                u += 1.3
            y -= 1.1
            row += 1
    else:
        for y, h in ((9.2, 2.6), (5.6, 4.4), (2.2, 4.4), (-0.6, 4.0)):
            out += [(1.0, y, 2.1, h), (3.0, y, 2.1, h)]
    return out


def arm(shape, rank, side, k=16):
    """The right arm from its front (side 4) or its outer face (side 0), k pixels to a pixel, plates laid flat on it."""
    out = Image.new("RGBA", (7 * k, 15 * k), BACKDROP)

    def paste(img, x, y, w, h):
        img = img.resize((max(1, round(w * k)), max(1, round(h * k))), Image.NEAREST)
        out.alpha_composite(img, (round((x + 1.5) * k), round((y + 1.5) * k)))

    paste(Image.new("RGBA", (4, 12), SKIN), 0, 0, 4, 12)
    for picture in (Image.open(WEARER).convert("RGBA"), load(f"solmeri_{rank}")):
        if picture:
            paste(picture.crop((40 + side, 20, 44 + side, 32)), 0, 0, 4, 12)
    plate = load(f"plate_solmeri_{shape}")
    if plate:
        for u, y, w, h in places(shape):
            if y >= 12 - COVER[rank] - 0.01 or rank == 4:
                paste(plate.crop((12, 2, 20, 10)), u - w / 2, y, w, h)
    return out


def sheet(path):
    k = 16
    cell_w, cell_h = 7 * k, 15 * k
    out = Image.new("RGBA", (cell_w * 10, cell_h * len(SHAPES)), BACKDROP)
    for row, shape in enumerate(SHAPES):
        for rank in range(5):
            out.paste(arm(shape, rank, 4), (cell_w * rank * 2, cell_h * row))
            out.paste(arm(shape, rank, 0), (cell_w * (rank * 2 + 1), cell_h * row))
    out.save(path)
    print("drew " + path + ": rows are bands, scales, long; for each size 0 to 4, the arm's front then its outer side")


if __name__ == "__main__":
    wrong = check()
    if "--sheet" in sys.argv:
        sheet(sys.argv[sys.argv.index("--sheet") + 1])
    sys.exit(1 if wrong else 0)

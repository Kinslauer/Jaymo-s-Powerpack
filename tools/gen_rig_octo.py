"""The Octo Core's art (Jaymo's Powers, rig/RigOcto, client rig/RigOctoClient).

Run from the repo root: python3 tools/gen_rig_octo.py

- textures/entity/rig/octo.png (64x32) and octo_glow.png: the four arms' sheet. The Rig's gunmetal ramp (the same five
  shades as tools/gen_rig.py), placed as fixed plates and seams, never per-pixel noise (docs/Vanilla-Style.md): the shoulder
  strut at 0,0, the forearm at 0,12, the spine mount at 0,24, the elbow joint at 12,24 (lit cyan: it glows), the claw hub
  at 22,24, the prongs at 22,28, and the telescoping rods that slide out of the struts at 24,0 (upper) and 24,12 (fore):
  polished steel, lighter than the plates, with no seams. Each cube's box faces are painted lit on top, darker underneath.
  The pressure tank slung between the arms (rig/RigOctoTank) at 44,0, steel with two copper bands and a lit gauge on its
  outer face (in the glow pass too), and its copper valve at 44,10.
- textures/item/rig/octo_core.png (16x16): the Core's icon with the four arms curling out of its corners, painted pixel by
  pixel from the Core's own icon and palette.
- textures/item/rig/octo_tank.png (16x16): the pressure tank, upright, with its valve, copper bands and gauge.
"""
import os

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "jaymospowers")

SEAM = (30, 32, 38)
PLATE_LO = (52, 56, 64)
PLATE = (78, 84, 94)
PLATE_HI = (112, 120, 132)
PLATE_TOP = (140, 148, 160)
GLOW = (90, 230, 255)
GLOW_DIM = (40, 140, 170)
WHITE = (220, 255, 255)
COPPER_LO = (120, 64, 40)
COPPER = (176, 98, 60)
COPPER_HI = (222, 142, 92)


def box(im, u, v, w, h, d, glow=None, lit=False, rod=False):
    """Paints one cube's UV layout (vanilla's box unwrap) at u, v: w wide, h high, d deep, in whole pixels."""
    w, h, d = max(1, round(w)), max(1, round(h)), max(1, round(d))
    faces = {
        "top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d),
        "right": (u, v + d, d, h), "front": (u + d, v + d, w, h), "left": (u + d + w, v + d, d, h), "back": (u + d + w + d, v + d, w, h),
    }
    for face, (fx, fy, fw, fh) in faces.items():
        for y in range(fh):
            for x in range(fw):
                if rod:
                    # polished steel: a bright line along the top edge, the rest light plate
                    c = PLATE_TOP if y == 0 or face == "top" else PLATE if face == "bottom" else PLATE_HI
                elif lit:
                    c = WHITE if (x + y) % 3 == 0 and face in ("top", "front") else GLOW
                elif face == "top":
                    c = PLATE_TOP if y == 0 else PLATE_HI
                elif face == "bottom":
                    c = PLATE_LO
                else:
                    # a plate every 4 pixels along the length, a seam between, the upper edge catching the light
                    along = x if face in ("right", "left") else y
                    if along % 4 == 3:
                        c = SEAM
                    elif y == 0:
                        c = PLATE_HI
                    elif y == fh - 1:
                        c = PLATE_LO
                    else:
                        c = PLATE
                im.putpixel((fx + x, fy + y), c + (255,))
                if lit and glow is not None:
                    glow.putpixel((fx + x, fy + y), c + (255,))


def arms():
    im = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    glow = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    box(im, 0, 0, 2, 2, 9)          # shoulder strut
    box(im, 0, 12, 1.5, 1.5, 8)     # forearm
    box(im, 0, 24, 3, 3, 2)         # the mount on the spine
    box(im, 12, 24, 2.5, 2.5, 2.5, glow, lit=True)  # the elbow joint, lit
    box(im, 22, 24, 2, 2, 1.5)      # claw hub
    box(im, 22, 28, 0.8, 0.8, 3)    # prong
    box(im, 24, 0, 1.2, 1.2, 9, rod=True)   # the upper rod, out of the shoulder strut
    box(im, 24, 12, 1, 1, 8, rod=True)      # the fore rod, out of the forearm
    # a lit strip down each strut's outer face: the servo line (in the glow pass too)
    for y in range(9, 11):
        for x in range(0, 9, 4):
            for img in (im, glow):
                img.putpixel((x + 1, y), GLOW_DIM + (255,))
    tank(im, glow)
    im.save(os.path.join(ASSETS, "textures", "entity", "rig", "octo.png"))
    glow.save(os.path.join(ASSETS, "textures", "entity", "rig", "octo_glow.png"))


def tank(im, glow):
    """The pressure tank (3 wide, 6 high, 3 deep at 44,0) and its valve (1 a side at 44,10)."""
    box(im, 44, 0, 3, 6, 3, rod=True)
    # two copper bands round its sides, a row from the top and a row from the bottom
    for fx in range(44, 56):
        for y in (4, 7):
            c = COPPER_HI if fx in (47, 48) else COPPER_LO if fx in (52, 54, 55) else COPPER
            im.putpixel((fx, y), c + (255,))
    # the gauge on the outer face (+z, the box's back face at 53,3): a lit dial with a white needle
    for (x, y), c in {(53, 5): GLOW_DIM, (54, 5): WHITE, (55, 5): GLOW_DIM, (54, 6): GLOW_DIM}.items():
        im.putpixel((x, y), c + (255,))
        glow.putpixel((x, y), c + (255,))
    # the valve on top
    for y in range(10, 12):
        for x in range(44, 48):
            im.putpixel((x, y), (COPPER_HI if y == 10 else COPPER) + (255,))


# The Core's icon, smaller, with an arm out of each corner ending in a lit claw: A seam, B lit plate, C plate, D low plate, E dim glow, F glow core.
ICON = [
    "EE............EE",
    "EAB..........DAE",
    ".AAB........DAA.",
    "..AABAAAAAADAA..",
    "...ABBBBBBBBA...",
    "...ABCCAACCDA...",
    "...ABCAEEACDA...",
    "...ABAEFFEADA...",
    "...ABCAEEACDA...",
    "...ABCCAACCDA...",
    "...ABCCCCCCDA...",
    "..AACDDDDDDDAA..",
    ".AAC.AAEEAA.DAA.",
    "EAC..........DAE",
    "EE............EE",
    "................",
]
ICON_COLOURS = {"A": SEAM, "B": PLATE_HI, "C": PLATE, "D": PLATE_LO, "E": GLOW_DIM, "F": WHITE}


# The pressure tank's icon: A seam, B lit steel, C steel, D low steel, K lit copper, L copper, M low copper, E dim glow, F white.
TANK_ICON = [
    "................",
    "......KLLM......",
    ".......LM.......",
    ".....AAAAAA.....",
    "....ABBCCCDA....",
    "....AKKLLLMA....",
    "....ABBCCCDA....",
    "....ABAEEADA....",
    "....ABEFFEDA....",
    "....ABAEEADA....",
    "....ABBCCCDA....",
    "....ABBCCCDA....",
    "....AKKLLLMA....",
    "....ABBCCCDA....",
    ".....AAAAAA.....",
    "................",
]
TANK_COLOURS = {"A": SEAM, "B": PLATE_TOP, "C": PLATE_HI, "D": PLATE, "K": COPPER_HI, "L": COPPER, "M": COPPER_LO, "E": GLOW_DIM, "F": WHITE}


def tank_icon():
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(TANK_ICON):
        for x, ch in enumerate(row):
            if ch in TANK_COLOURS:
                im.putpixel((x, y), TANK_COLOURS[ch] + (255,))
    im.save(os.path.join(ASSETS, "textures", "item", "rig", "octo_tank.png"))


# The steam work harness (SteamHarness): two brass arms up from a copper boiler on leather straps, a puff off its valve.
HARNESS_ICON = [
    "................",
    ".BB..........BB.",
    "B..B........B..B",
    ".BB..........BB.",
    "..H..........H..",
    "..H.....W....H..",
    "...H...W....H...",
    "...JH...J..HJ...",
    "....H..AJA.H....",
    ".....HAAAAH.....",
    "....LAKCCKAL....",
    "....LAKMMKAL....",
    "....LAKCCKAL....",
    "....LAKMMKAL....",
    ".....AAAAAA.....",
    "................",
]
HARNESS_COLOURS = {"B": (236, 200, 116), "H": (198, 150, 72), "J": (128, 90, 40), "A": (44, 34, 26), "K": (206, 116, 62),
                   "C": (232, 150, 92), "M": (142, 72, 40), "L": (112, 72, 42), "W": (236, 236, 228)}


def harness_icon():
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(HARNESS_ICON):
        for x, ch in enumerate(row):
            if ch in HARNESS_COLOURS:
                im.putpixel((x, y), HARNESS_COLOURS[ch] + (255,))
    im.save(os.path.join(ASSETS, "textures", "item", "rig", "steam_harness.png"))


def icon():
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(ICON):
        for x, ch in enumerate(row):
            if ch in ICON_COLOURS:
                im.putpixel((x, y), ICON_COLOURS[ch] + (255,))
    im.save(os.path.join(ASSETS, "textures", "item", "rig", "octo_core.png"))


if __name__ == "__main__":
    arms()
    icon()
    tank_icon()
    harness_icon()

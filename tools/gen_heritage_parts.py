"""Beastfolk and Sylvan model-part textures (Kingdoms 0.7.490): the ears, tails, legs, crest and sprigs that used to be
painted flat on the skin are real model parts now (client BeastParts), each design with its own 64x64 sheet:

parts/<key>.png       - the sheet (vanilla-style 16px-scale pixel art, nothing copied)
parts/<key>_glow.png  - drawn emissive over it (the Kitsune's fire-tipped tails)

One layout for every design (u, v, w, h, d of each box, as BeastParts builds them; a box's unwrap is 2d+2w wide, d+h tall):
  ear0 3x2x1 (0,0)   ear1 2x2x1 (0,3)   ear2 1x2x1 (0,6)      stacked up into a pointed ear
  tail 3x3x4 (0,16)  tail tip 3x3x4 (16,16)                    one segment of a tail, and the last
  crest 1x4x1 (28,24)   twig trunk 1x4x1 (34,24)   twig 1x3x1 (40,24)   leaf plane 3x3x0 (46,24)
  leg 1x1x6 (0,34)                                              a spider leg's segment
  cogtail: the tail box is a steel segment with a brass collar, the tip box a spring blade
(The Avian's, Sprite's and Faerie's wings are painted by kingdoms/tools/gen_creature_wings.py.)
Run from the project root:  python -I tools/gen_heritage_parts.py
"""
import os
from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), "..", "kingdoms", "src", "main", "resources", "assets",
                   "jaymoskingdoms", "textures", "entity", "heritage", "parts")
os.makedirs(OUT, exist_ok=True)

EAR0, EAR1, EAR2 = (0, 0, 3, 2, 1), (0, 3, 2, 2, 1), (0, 6, 1, 2, 1)
TAIL, TIP = (0, 16, 3, 3, 4), (16, 16, 3, 3, 4)
CREST, TRUNK, TWIG, LEAF = (28, 24, 1, 4, 1), (34, 24, 1, 4, 1), (40, 24, 1, 3, 1), (46, 24, 3, 3, 0)
LEG = (0, 34, 1, 1, 6)


def faces(u, v, w, h, d):
    """A box's six unwrapped faces: name -> (x, y, width, height)."""
    return {"top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d), "right": (u, v + d, d, h), "front": (u + d, v + d, w, h),
            "left": (u + d + w, v + d, d, h), "back": (u + 2 * d + w, v + d, w, h)}


def paint(img, box, fn):
    """fn(face, x, y, w, h) -> colour or None, for every pixel of the box's unwrap (x, y local to the face)."""
    for name, (fx, fy, fw, fh) in faces(*box).items():
        for y in range(fh):
            for x in range(fw):
                c = fn(name, x, y, fw, fh)
                if c:
                    img.putpixel((fx + x, fy + y), c)


def shade(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c[:3]) + (c[3] if len(c) > 3 else 255,)


def opaque(c):
    return tuple(c[:3]) + (255,)


def ear(img, pal):
    fur, inner, tip = pal["fur"], pal["inner"], pal["tip"]

    def level(n):
        def f(face, x, y, w, h):
            if n == 2:  # the point
                return tip if face != "bottom" else shade(fur[1], 0.8)
            if face == "front" and y > 0 and (x == 1 or w == 2):  # the inside of the ear, below its rim
                return inner
            return fur[(x + y) % len(fur)]
        return f
    for n, box in enumerate((EAR0, EAR1, EAR2)):
        paint(img, box, level(n))


def tail(img, pal, box, last):
    fur, tip, band = pal["fur"], pal["tip"], pal.get("band")
    scales = pal.get("scales")

    def f(face, x, y, w, h):
        if last:
            if face in ("front", "back"):
                return shade(tip, 0.85)
            return shade(tip, 1.0 if (x + y) % 3 else 0.9)
        if scales:
            if face == "bottom":
                return scales["belly"] if (x + y) % 2 else shade(scales["belly"], 0.88)
            edge = (x + y) % 2
            return scales["edge"] if edge else scales["fur"][(x // 2 + y // 2) % len(scales["fur"])]
        # bands run round the tail: along z, which is v on the top/bottom faces and u on the sides
        along = y if face in ("top", "bottom") else x if face in ("left", "right") else 0
        c = fur[(along + x + y) % len(fur)]
        if band and face not in ("front", "back") and along % 3 == 1:
            c = band
        return c
    paint(img, box, f)


def cog_tail(img, pal):
    """The Cogtail's graft: steel plates with a brass collar at each joint, and a spring blade for the tip."""
    steel, brass, seam, edge = pal["steel"], pal["brass"], pal["seam"], pal["edge"]

    def seg(face, x, y, w, h):
        if face in ("front", "back"):
            return seam if (x + y) % 2 else brass
        along = y if face in ("top", "bottom") else x
        if along == 0:
            return brass
        if face == "bottom":
            return seam if along % 2 else shade(steel[0], 0.8)
        return steel[(along + x + y) % len(steel)] if along != 3 else shade(steel[1], 0.75)

    def blade(face, x, y, w, h):
        along = y if face in ("top", "bottom") else x
        if along == 0:
            return brass
        if face == "top" or (face in ("left", "right") and y == 0):
            return edge
        return steel[(x + y) % len(steel)]
    paint(img, TAIL, seg)
    paint(img, TIP, blade)


def crest(img, pal):
    prim, tip = pal["prim"], pal["wtip"]
    paint(img, CREST, lambda face, x, y, w, h: tip if (face in ("front", "back", "left", "right") and y == 0) else prim[(y + x) % 3])


def leg(img, pal):
    dark, band = pal["dark"], pal["band"]
    paint(img, LEG, lambda face, x, y, w, h: band if ((x if face in ("left", "right") else y) % 4 == 3) else dark[(x + y) % 3])


def sprig(img, pal):
    bark, leaf = pal["bark"], pal["leaf"]
    paint(img, TRUNK, lambda face, x, y, w, h: bark[(x + y) % 3])
    paint(img, TWIG, lambda face, x, y, w, h: bark[(x + y + 1) % 3])
    fx, fy, fw, fh = faces(*LEAF)["front"]
    bx, by, bw, bh = faces(*LEAF)["back"]
    for fxx, fyy in ((fx, fy), (bx, by)):
        for y in range(fh):
            for x in range(fw):
                if (x == 0 or x == fw - 1) and y == 0:
                    continue  # rounded corners
                img.putpixel((fxx + x, fyy + y), leaf[2] if x == 1 else leaf[(x + y) % 2])


def blank():
    return Image.new("RGBA", (64, 64), (0, 0, 0, 0))


def rgb(*a):
    return tuple(a) + (255,)


FUR_BEAST = [rgb(146, 102, 60), rgb(166, 120, 72), rgb(184, 140, 88)]
FUR_WOLF = [rgb(112, 112, 116), rgb(92, 92, 98), rgb(136, 134, 132)]
FUR_FOX = [rgb(214, 106, 40), rgb(190, 84, 30), rgb(226, 124, 52)]
FEATHER = [rgb(92, 70, 52), rgb(120, 92, 64), rgb(70, 52, 40)]
SCALES = [rgb(70, 130, 68), rgb(52, 104, 56), rgb(92, 154, 80)]
FIRE = rgb(120, 200, 255)

DESIGNS = {
    "beastfolk": {"fur": FUR_BEAST, "inner": rgb(214, 160, 150), "tip": rgb(226, 200, 160), "parts": ("ear", "tail")},
    "canine": {"fur": FUR_WOLF, "inner": rgb(70, 60, 64), "tip": rgb(208, 204, 196), "parts": ("ear", "tail")},
    "feline": {"fur": [rgb(190, 144, 84), rgb(176, 130, 76)], "inner": rgb(228, 150, 156), "tip": rgb(96, 64, 40), "band": rgb(96, 64, 40),
               "parts": ("ear", "tail")},
    "kitsune": {"fur": FUR_FOX, "inner": rgb(60, 36, 36), "tip": rgb(246, 238, 226), "parts": ("ear", "tail"), "glow_tip": FIRE},
    "avian": {"fur": FEATHER[:2], "tip": rgb(240, 232, 214), "prim": FEATHER,
              "wtip": rgb(240, 232, 214), "parts": ("crest", "tail")},
    "arachnid": {"dark": [rgb(48, 36, 52), rgb(66, 50, 60), rgb(34, 26, 40)], "band": rgb(150, 116, 80), "parts": ("leg",)},
    "serpen": {"fur": SCALES[:2], "tip": rgb(216, 208, 150), "scales": {"fur": SCALES, "edge": rgb(34, 72, 44), "belly": rgb(216, 208, 150)},
               "parts": ("tail",)},
    "cogtail": {"steel": [rgb(150, 160, 170), rgb(126, 136, 148), rgb(170, 178, 186)], "brass": rgb(184, 142, 64), "seam": rgb(58, 62, 70),
                "edge": rgb(226, 234, 240), "parts": ("cogtail",)},
    "dryad": {"bark": [rgb(98, 72, 48), rgb(80, 58, 38), rgb(116, 88, 58)], "leaf": [rgb(86, 150, 46), rgb(122, 184, 64), rgb(168, 232, 96)],
              "parts": ("sprig",)},
}

for key, pal in DESIGNS.items():
    img, glow = blank(), blank()
    parts = pal["parts"]
    if "ear" in parts:
        ear(img, pal)
    if "tail" in parts:
        tail(img, pal, TAIL, False)
        tail(img, pal, TIP, True)
        if pal.get("glow_tip"):
            paint(glow, TIP, lambda face, x, y, w, h: pal["glow_tip"])
    if "cogtail" in parts:
        cog_tail(img, pal)
    if "crest" in parts:
        crest(img, pal)
    if "leg" in parts:
        leg(img, pal)
    if "sprig" in parts:
        sprig(img, pal)
    img.save(os.path.join(OUT, key + ".png"))
    if glow.getbbox():
        glow.save(os.path.join(OUT, key + "_glow.png"))
print("Heritage parts written to", os.path.normpath(OUT))

"""Draws the 24 wayfarers' own clothes (Andy's Wayfarers patch 8 pick r2: a fixed look for each, drawn under the Reason
look rules) from the 'outfit' of each in data/jaymoskingdoms/wayfarer_looks.json, as MCA clothing: 64x64 in the humanoid
layout, the head left bare for the villager's own face and hair, and no skin painted, so their own hands show.

Reason look (docs/Vanilla-Style.md): every colour is one step of a five-shade ramp made from the outfit's colour; tops of
parts are the light step, fronts and backs the middle, sides one step down, undersides the dark end; hems, seams and
edges are the darkest step of the cloth they finish; patterns (quilting, patches, studs, stars, beads) are fixed shapes,
never noise.

Run from the kingdoms project root: python -I tools/gen_wayfarer_looks.py [--mca <unpacked MCA jar> [--ihg <unpacked
Immersive Hair Growth jar>]]
With --mca it also writes front and back previews of each wayfarer (MCA's skin and face, tinted roughly as the game tints
them, under the clothes, with our beard; with --ihg, Immersive Hair Growth's 3D hair as it draws it on them, at rest) to build/wayfarer-looks/<id>.png and a contact sheet to build/wayfarer-looks.png.
"""
import json
import os
import sys

from PIL import Image

LOOKS = "src/main/resources/data/jaymoskingdoms/wayfarer_looks.json"
OUT = "src/main/resources/assets/jaymoskingdoms/skins/clothing/wayfarer/{}.png"
PREVIEW = "build/wayfarer-looks"


# ---- colour ---------------------------------------------------------------------------------------------------------

def rgb(hex_colour):
    h = hex_colour.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def ramp(colour):
    """Five steps: 0 lightest (tops), 2 the colour itself (fronts), 4 darkest (hems, undersides, outlines)."""
    c = rgb(colour) if isinstance(colour, str) else colour
    out = []
    for f in (1.22, 1.1, 1.0, 0.8, 0.62):
        out.append(tuple(max(0, min(255, round(v * f + (8 if f > 1 else 0)))) for v in c) + (255,))
    return out


# ---- the 64x64 humanoid layout ----------------------------------------------------------------------------------------

def box(ox, oy, w, h, d):
    """The faces of a box on the sheet: name -> (x, y, width, height)."""
    return {"top": (ox + d, oy, w, d), "bottom": (ox + d + w, oy, w, d), "right": (ox, oy + d, d, h),
            "front": (ox + d, oy + d, w, h), "left": (ox + d + w, oy + d, d, h), "back": (ox + 2 * d + w, oy + d, w, h)}


PARTS = {"body": box(16, 16, 8, 12, 4), "rarm": box(40, 16, 4, 12, 4), "larm": box(32, 48, 4, 12, 4),
         "rleg": box(0, 16, 4, 12, 4), "lleg": box(16, 48, 4, 12, 4)}
# which step of the ramp each face takes
FACE_STEP = {"top": 1, "front": 2, "back": 2, "right": 3, "left": 3, "bottom": 4}
SIDES = ("front", "back", "right", "left")


class Sheet:
    """Paints cloth onto the parts by row: each pixel is a ramp and a step, the step picked by the face it is on."""

    def __init__(self):
        self.img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))

    def put(self, part, face, x, y, colour, step=None, shift=0):
        fx, fy, fw, fh = PARTS[part][face]
        if 0 <= x < fw and 0 <= y < fh:
            r = ramp(colour)
            s = FACE_STEP[face] if step is None else step
            self.img.putpixel((fx + x, fy + y), r[max(0, min(4, s + shift))])

    def rows(self, part, y0, y1, colour, faces=SIDES, shift=0, cols=None):
        """Rows y0..y1-1 of the part's side faces (and its top if y0 is 0, its bottom if y1 reaches the end)."""
        for face in faces:
            fw, fh = PARTS[part][face][2:]
            for y in range(max(0, y0), min(fh, y1)):
                for x in range(fw):
                    if cols is None or x in cols:
                        self.put(part, face, x, y, colour, shift=shift)
        fh = PARTS[part]["front"][3]
        if y0 <= 0 and "front" in faces:
            self.cap(part, "top", colour)
        if y1 >= fh and "front" in faces:
            self.cap(part, "bottom", colour)

    def cap(self, part, face, colour):
        fw, fh = PARTS[part][face][2:]
        for y in range(fh):
            for x in range(fw):
                self.put(part, face, x, y, colour)

    def hem(self, part, y, colour, faces=SIDES):
        """A hem: one row in the cloth's darkest step."""
        for face in faces:
            fw = PARTS[part][face][2]
            for x in range(fw):
                self.put(part, face, x, y, colour, step=4)


ARMS, LEGS = ("rarm", "larm"), ("rleg", "lleg")


def clear_part(s, part, faces=SIDES, y0=0, y1=12):
    for face in faces:
        fx, fy, fw, fh = PARTS[part][face]
        for y in range(y0, min(fh, y1)):
            for x in range(fw):
                s.img.putpixel((fx + x, fy + y), (0, 0, 0, 0))


# ---- the pieces of an outfit ------------------------------------------------------------------------------------------

SKIRTED = ("skirt", "robe")
# how far down the legs each over-garment's own skirt reaches (rows of the legs)
OVER_DOWN = {"gambeson": 4, "kirtle": 0, "jerkin": 3, "gown": 0, "vest": 0, "robe": 0, "smock": 5, "tunic": 4,
             "surcoat": 6, "jacket": 3, "doublet": 2, "coat": 9, "shawl": 0}
# over-garments with their own sleeves (the rest show the shirt's)
SLEEVED = ("gambeson", "gown", "robe", "smock", "tunic", "jacket", "doublet", "coat")
# open down the middle of the front, showing the shirt
OPEN = ("jerkin", "vest", "jacket", "coat")
SLEEVE_END = 10  # sleeves stop two rows short of the end: the hands are the villager's own


def legs(s, o):
    lg = o["legs"]
    kind, colour = lg["kind"], lg["colour"]
    boot = o.get("boot_height", 2)
    end = 12 - boot
    for p in LEGS:
        if kind == "stockings":
            for y in range(end):
                s.rows(p, y, y + 1, lg["stripe"] if y % 4 >= 2 else colour)
        else:
            s.rows(p, 0, end, colour)
            if kind == "breeches" and end > 7:
                # the knee band, and the hose below it a step down
                s.hem(p, 7, colour)
                s.rows(p, 8, end, colour, shift=1)
        if kind in SKIRTED:
            s.hem(p, end - 1, colour)
    # a skirt hangs as one: the inner faces of the legs are the cloth too, the front a single sheet
    if kind in SKIRTED:
        for y in range(end):
            for x in range(4):
                s.put("rleg", "left", x, y, colour, step=4 if y == end - 1 else 3)
                s.put("lleg", "right", x, y, colour, step=4 if y == end - 1 else 3)


def boots(s, o):
    colour, h = o["boots"], o.get("boot_height", 2)
    for p in LEGS:
        s.rows(p, 12 - h, 12, colour)
        s.cap(p, "bottom", colour)
        if h >= 4:
            # the turned-down cuff catches the light
            for face in SIDES:
                for x in range(4):
                    s.put(p, face, x, 12 - h, colour, step=1)
        s.hem(p, 11, colour)


def shirt(s, o):
    c = o["shirt"]
    s.rows("body", 0, 12, c)
    for p in ARMS:
        if o.get("sleeves") == "rolled":
            s.rows(p, 0, 4, c)
            # the roll: a lighter band
            for face in SIDES:
                for x in range(4):
                    s.put(p, face, x, 4, c, step=1)
            s.cap(p, "top", c)
        else:
            s.rows(p, 0, SLEEVE_END, c)
            s.hem(p, SLEEVE_END - 1, c)


def over(s, o):
    ov = o.get("over")
    if not ov:
        return
    kind, c, trim = ov["kind"], ov["colour"], ov.get("trim")
    edge = trim or c
    open_cols = (3, 4) if kind in OPEN else ()
    # the body
    for face in SIDES:
        fw = PARTS["body"][face][2]
        for y in range(12):
            for x in range(fw):
                if face == "front" and x in open_cols and y < 11:
                    continue
                if kind == "shawl" and not shawl_covers(face, x, y):
                    continue
                if kind == "surcoat" and face in ("right", "left"):
                    continue
                s.put("body", face, x, y, c)
    s.cap("body", "top", c)
    if open_cols:
        # the opening's edges in the trim
        for y in range(11):
            s.put("body", "front", 2, y, edge, step=3 if trim else 4)
            s.put("body", "front", 5, y, edge, step=3 if trim else 4)
    # sleeves
    if kind in SLEEVED:
        for p in ARMS:
            s.rows(p, 0, SLEEVE_END, c)
            s.hem(p, SLEEVE_END - 1, edge if trim else c)
            if trim:
                for face in SIDES:
                    for x in range(4):
                        s.put(p, face, x, SLEEVE_END - 1, trim, step=2)
    elif kind == "shawl":
        for p in ARMS:
            s.rows(p, 0, 4, c)
            for face in SIDES:
                for x in range(4):
                    s.put(p, face, x, 3, trim or c, step=3)
    elif kind in ("jerkin", "vest", "surcoat"):
        # armholes: the shoulder rows of the arm get a dark edge of the garment
        for p in ARMS:
            for x in range(4):
                s.put(p, "top", x, 0, c)
    # its skirt down the legs
    down = OVER_DOWN.get(kind, 0)
    for p in LEGS:
        for face in SIDES:
            for y in range(down):
                for x in range(4):
                    if kind in OPEN and face == "front" and ((p == "rleg" and x == 3) or (p == "lleg" and x == 0)):
                        s.put(p, face, x, y, edge, step=3)
                        continue
                    s.put(p, face, x, y, c)
        if down:
            s.hem(p, down - 1, edge)
    # trims: hem of the body (if it stops at the waist), and the robe's stripe down the front
    if kind in ("gown", "robe") and trim:
        end = 12 - o.get("boot_height", 1)
        if kind == "robe":
            # a robe's edging runs down the middle of the front; a gown's only finishes the hem, cuffs and neck
            for y in range(12):
                s.put("body", "front", 3, y, trim)
                s.put("body", "front", 4, y, trim)
            for y in range(end):
                s.put("rleg", "front", 3, y, trim)
                s.put("lleg", "front", 0, y, trim)
        for p in LEGS:
            for face in SIDES:
                for x in range(4):
                    s.put(p, face, x, end - 1, trim, step=3)
    if kind == "gown" and trim:
        # the neckline
        for x in range(1, 7):
            s.put("body", "front", x, 0, trim, step=1)
    if kind == "kirtle":
        # a square neckline showing the shirt
        for x in range(2, 6):
            s.put("body", "front", x, 0, o["shirt"])
            s.put("body", "front", x, 1, o["shirt"])
    if kind == "surcoat" and trim:
        # a band across the chest, front and back
        for face in ("front", "back"):
            for x in range(8):
                for y in (3, 4):
                    s.put("body", face, x, y, trim)
    if kind == "doublet" and trim:
        for face in SIDES:
            fw = PARTS["body"][face][2]
            for x in range(fw):
                s.put("body", face, x, 0, trim, step=2)


def shawl_covers(face, x, y):
    if face == "back":
        # a point down the back
        return y < 4 or (y < 9 and abs(x - 3.5) < 9 - y)
    if face == "front":
        # over the shoulders and down each side of the chest
        return y < 2 or (y < 9 and (x < 2 or x > 5)) or (y < 4 and x in (2, 5))
    return y < 6


def apron(s, o):
    c = o.get("apron")
    if not c:
        return
    top = 2 if o.get("over") is None or o["over"]["kind"] != "kirtle" or o.get("pattern") != "earth_hem" else 7
    for y in range(top, 12):
        for x in range(1, 7):
            s.put("body", "front", x, y, c)
    if top < 7:
        # the bib's neck strap
        for y in range(top):
            s.put("body", "front", 1, y, c, step=3)
            s.put("body", "front", 6, y, c, step=3)
            for x in range(4):
                s.put("body", "right", x, y, c, step=3) if x == 1 else None
    end = min(9, 12 - o.get("boot_height", 1) - 1)
    for y in range(end):
        for x in range(4):
            if (p_x := x) is not None:
                s.put("rleg", "front", p_x, y, c, step=4 if y == end - 1 else 2)
                s.put("lleg", "front", p_x, y, c, step=4 if y == end - 1 else 2)


def belt(s, o):
    c = o.get("belt")
    if not c:
        return
    wide = o["legs"]["kind"] == "robe"
    for y in ((7, 8) if wide else (7,)):
        for face in SIDES:
            fw = PARTS["body"][face][2]
            for x in range(fw):
                s.put("body", face, x, y, c)
    if not wide:
        # a buckle
        s.put("body", "front", 3, 7, c, step=0)
    else:
        # the knot and its tails
        s.put("body", "front", 5, 9, c, step=3)
        s.put("body", "front", 5, 10, c, step=3)
        s.put("body", "front", 6, 9, c, step=3)


def strap(s, o):
    c = o.get("strap")
    if not c:
        return
    # over the right shoulder to the left hip, and back up behind
    for y in range(8):
        s.put("body", "front", y, y, c)
        s.put("body", "back", 7 - y, y, c)
    s.put("body", "top", 0, 3, c)
    s.put("body", "top", 1, 3, c)
    # the bag at the left hip
    for y in range(8, 11):
        for x in range(3):
            s.put("body", "left", x, y, c, step=2 if y < 10 else 4)


def extras(s, o):
    if o.get("pouch"):
        c = o["pouch"]
        for y in (8, 9):
            for x in (5, 6):
                s.put("body", "front", x, y, c, step=2 if y == 8 else 3)
    if o.get("coil"):
        c = o["coil"]
        for (x, y) in ((1, 8), (2, 8), (0, 9), (3, 9), (1, 10), (2, 10)):
            s.put("body", "left", x, y, c)
    if o.get("tool"):
        # a hammer at the right hip: haft and head
        for y in range(8, 12):
            s.put("body", "right", 1, y, "#6a4a2e")
        for x in range(3):
            s.put("body", "right", x, 8, o["tool"])
    if o.get("bracers"):
        c = o["bracers"]
        for p in ARMS:
            s.rows(p, 6, 9, c)
            s.hem(p, 8, c)


PATCH = ("#8a7a5a", "#5a6a7a", "#7a4a3a")


def pattern(s, o):
    p = o.get("pattern")
    ov = o.get("over") or {}
    c = ov.get("colour", o["shirt"])
    if p == "quilting":
        for face in SIDES:
            fw = PARTS["body"][face][2]
            for y in range(12):
                for x in range(fw):
                    if y % 3 == 2 or x % 3 == 1:
                        s.put("body", face, x, y, c, shift=1)
        for arm in ARMS:
            for face in SIDES:
                for y in range(2, SLEEVE_END - 1, 3):
                    for x in range(4):
                        s.put(arm, face, x, y, c, shift=1)
    elif p == "patched_knees":
        for leg in LEGS:
            for y in (6, 7):
                for x in (1, 2):
                    s.put(leg, "front", x, y, PATCH[0])
    elif p in ("patches", "patches_mud"):
        for (x, y), col in zip(((1, 3), (5, 8)), PATCH):
            for dx in (0, 1):
                for dy in (0, 1):
                    s.put("body", "front", x + dx, y + dy, col)
        for dy in (0, 1):
            s.put("rarm", "front", 1, 3 + dy, PATCH[2])
            s.put("rarm", "front", 2, 3 + dy, PATCH[2])
        s.put("body", "back", 2, 5, PATCH[1])
        s.put("body", "back", 3, 5, PATCH[1])
        if p == "patches_mud":
            mud = "#6e5a3c"
            for leg in LEGS:
                for (x, y) in ((0, 11), (1, 10), (2, 11), (3, 11), (1, 11)):
                    s.put(leg, "front", x, y, mud)
                    s.put(leg, "back", x, y, mud)
    elif p == "earth_hem":
        end = 12 - o.get("boot_height", 1)
        for leg in LEGS:
            for face in SIDES:
                for y in (end - 2, end - 1):
                    for x in range(4):
                        s.put(leg, face, x, y, "#5a4632", step=3 if y == end - 2 else 4)
    elif p == "soot_cuffs":
        for arm in ARMS:
            for face in SIDES:
                for y in (SLEEVE_END - 2, SLEEVE_END - 1):
                    for x in range(4):
                        s.put(arm, face, x, y, "#3e3c3a", step=2 if y == SLEEVE_END - 2 else 3)
    elif p == "stars":
        silver = ov.get("trim", "#b8bcc8")
        for part, face, x, y in (("body", "front", 1, 2), ("body", "front", 6, 5), ("body", "back", 2, 3),
                                 ("body", "back", 5, 8), ("rarm", "front", 2, 4), ("larm", "front", 1, 6),
                                 ("rleg", "front", 1, 4), ("lleg", "front", 2, 7), ("rleg", "back", 2, 2),
                                 ("lleg", "back", 1, 5)):
            s.put(part, face, x, y, silver, step=0)
    elif p == "mail_sleeves":
        mail = o["shirt"]
        for arm in ARMS:
            for face in SIDES:
                for y in range(SLEEVE_END):
                    for x in range(4):
                        s.put(arm, face, x, y, mail, step=1 if (x + y) % 2 == 0 else 2)
        for face in ("right", "left"):
            for y in range(12):
                for x in range(4):
                    s.put("body", face, x, y, mail, step=1 if (x + y) % 2 == 0 else 2)
        for leg in LEGS:
            for face in SIDES:
                for y in range(6, 12 - o.get("boot_height", 4)):
                    for x in range(4):
                        s.put(leg, face, x, y, mail, step=1 if (x + y) % 2 == 0 else 2)
    elif p == "studs":
        # a column of studs down each side of the opening, a row across the back
        for y in (1, 3, 5, 9):
            s.put("body", "front", 1, y, "#c4c6cc", step=1)
            s.put("body", "front", 6, y, "#c4c6cc", step=1)
        for x in (1, 3, 4, 6):
            s.put("body", "back", x, 2, "#c4c6cc", step=1)
    elif p == "collar":
        white = ov.get("trim", "#ece8dc")
        for face in SIDES:
            fw = PARTS["body"][face][2]
            for x in range(fw):
                s.put("body", face, x, 0, white, step=1)
        for x in (2, 5):
            s.put("body", "front", x, 1, white, step=2)
        for arm in ARMS:
            for face in SIDES:
                for x in range(4):
                    s.put(arm, face, x, SLEEVE_END - 1, white, step=2)
    elif p == "big_patch":
        for y in range(4, 8):
            for x in range(4, 7):
                s.put("body", "front", x, y, "#a89a70", step=4 if y in (4, 7) or x in (4, 6) else 2)
    elif p == "pockets":
        trim = ov.get("trim", c)
        for (x0, y0) in ((0, 2), (6, 2), (0, 8), (6, 8)):
            for dx in (0, 1):
                s.put("body", "front", x0 + dx, y0, trim, step=3)
                s.put("body", "front", x0 + dx, y0 + 1, trim, step=2)
        for leg in LEGS:
            s.put(leg, "right" if leg == "rleg" else "left", 1, 4, trim, step=3)
            s.put(leg, "right" if leg == "rleg" else "left", 2, 4, trim, step=3)
    elif p == "buttons":
        gold = ov.get("trim", "#d0a83a")
        for y in (1, 3, 5, 9):
            s.put("body", "front", 4, y, gold, step=1)
        for x in range(8):
            s.put("body", "front", x, 0, o["shirt"], step=1) if x in (3, 4) else None
    elif p == "parti":
        other = o["parti"]
        for face in ("front", "back"):
            for y in range(12):
                for x in range(4, 8) if face == "front" else range(0, 4):
                    if y in (7,) and o.get("belt"):
                        continue
                    s.put("body", face, x, y, other)
        for y in range(12):
            for x in range(4):
                s.put("body", "left", x, y, other)
        s.rows("larm", 0, SLEEVE_END, other)
        s.hem("larm", SLEEVE_END - 1, other)
        down = OVER_DOWN["tunic"]
        s.rows("lleg", 0, down, other)
        s.hem("lleg", down - 1, other)
    elif p == "bone_beads":
        for face in SIDES:
            fw = PARTS["body"][face][2]
            for x in range(fw):
                s.put("body", face, x, 7, "#d8d0bc", step=1 if x % 2 == 0 else 3)
        # the sash in the trim's purple below the beads
        trim = ov.get("trim", "#4a2a5a")
        for y in (8, 9, 10):
            s.put("body", "front", 5, y, trim)
            s.put("body", "front", 6, y, trim, step=3)


def draw(o):
    s = Sheet()
    shirt(s, o)
    legs(s, o)
    over(s, o)
    pattern(s, o)
    apron(s, o)
    belt(s, o)
    if o.get("pattern") == "bone_beads":
        pattern(s, {**o, "pattern": "bone_beads"})
    strap(s, o)
    extras(s, o)
    boots(s, o)
    if o.get("pattern") == "patches_mud":
        pattern(s, o)
    # the hands are the villager's own: the last rows and the underside of each arm stay clear
    for p in ARMS:
        clear_part(s, p, y0=SLEEVE_END if o.get("sleeves") != "rolled" else 5)
        fx, fy, fw, fh = PARTS[p]["bottom"]
        for y in range(fh):
            for x in range(fw):
                s.img.putpixel((fx + x, fy + y), (0, 0, 0, 0))
    return s.img


# ---- previews -----------------------------------------------------------------------------------------------------------

def tint(img, colour):
    """Multiply a texture by a colour, as the game tints its greyscale layers."""
    out = img.copy()
    px = out.load()
    for y in range(out.height):
        for x in range(out.width):
            r, g, b, a = px[x, y]
            if a:
                px[x, y] = (r * colour[0] // 255, g * colour[1] // 255, b * colour[2] // 255, a)
    return out


def colormap(path, x, y):
    cm = Image.open(path).convert("RGB")
    return cm.getpixel((round(max(0, min(1, x)) * (cm.width - 1)), round(max(0, min(1, y)) * (cm.height - 1))))


# ---- the hair, as Immersive Hair Growth draws it (HairLooks.appearance, its HairModelNames) -----------------------------

TIES = {"untied": None, "bun": (1, 1, "bun"), "two_tails": (2, 1, "ponytail"), "braid": (1, 2, "ponytail"),
        "queue": (1, 2, "ponytail"), "two_braids": (2, 2, "ponytail"), "topknot": (1, 0, "bun"), "two_buns": (2, 1, "bun"),
        "ponytail": (1, 1, "ponytail")}
POSES = ("top", "mid", "bottom")


def ihg_length(rows):
    """HairGrowth.looksLength: rows of hair as the mod's length, 0 (bald) to 8."""
    if rows <= -4:
        return 0
    for limit, n in ((-2, 1), (1, 2), (4, 3), (6, 4), (8, 5), (10, 6), (12, 7)):
        if rows < limit:
            return n
    return 8


def ihg_models(hair):
    """The mod's model names for {hair}, first choice first, and its bangs model (or None)."""
    length = ihg_length(hair["length"])
    tie = TIES.get(hair["tie"])
    base = f"{hair['structure']}_{length}"
    if tie and length >= 4:
        length = max(4, min(5, length))
        base = f"{hair['structure']}_{length}"
        count, pose, kind = tie
        pose = POSES.index(hair["pose"]) if hair.get("pose") in POSES else pose
        chain = [f"{base}_tie{count}_{POSES[pose]}_{kind}", f"{base}_tie{count}_mid_ponytail", base]
        bangs = f"{base}_bangs_{hair['bangs']}" if hair.get("bangs", 0) > 0 else None
        return chain, bangs
    style = hair.get("comb", 0)
    if style > 0 and 3 <= length <= 5:
        return [f"{base}_style_{style}", base], None
    return [base], None


def rot_matrix(axis, deg):
    import math
    a = math.radians(deg)
    c, s_ = math.cos(a), math.sin(a)
    if axis == "x":
        return ((1, 0, 0), (0, c, -s_), (0, s_, c))
    if axis == "y":
        return ((c, 0, s_), (0, 1, 0), (-s_, 0, c))
    return ((c, -s_, 0), (s_, c, 0), (0, 0, 1))


def mat_vec(m, v):
    return tuple(sum(m[i][k] * v[k] for k in range(3)) for i in range(3))


def element_quads(e):
    """The six faces of a model element as corner lists (model units) and their normals."""
    f, t = e["from"], e["to"]
    inf = e.get("inflate", 0)
    x0, y0, z0 = (a - inf for a in f)
    x1, y1, z1 = (a + inf for a in t)
    corners = {"north": [(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0)],
               "south": [(x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)],
               "west": [(x0, y0, z0), (x0, y0, z1), (x0, y1, z1), (x0, y1, z0)],
               "east": [(x1, y0, z0), (x1, y0, z1), (x1, y1, z1), (x1, y1, z0)],
               "up": [(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)],
               "down": [(x0, y0, z0), (x1, y0, z0), (x1, y0, z1), (x0, y0, z1)]}
    normals = {"north": (0, 0, -1), "south": (0, 0, 1), "west": (-1, 0, 0), "east": (1, 0, 0), "up": (0, 1, 0), "down": (0, -1, 0)}
    r = e.get("rotation")
    mats = []
    origin = (8, 8, 8)
    if isinstance(r, dict):
        origin = r.get("origin", origin)
        if "axis" in r:
            mats = [rot_matrix(r["axis"], r.get("angle", 0))]
        else:
            # Blockbench's free rotation: X, then Y, then Z
            mats = [rot_matrix("x", r.get("x", 0)), rot_matrix("y", r.get("y", 0)), rot_matrix("z", r.get("z", 0))]
    out = []
    for face in e.get("faces", {}):
        if face not in corners:
            continue
        pts, n = corners[face], normals[face]
        for m in mats:
            pts = [tuple(a + b for a, b in zip(mat_vec(m, tuple(p - o for p, o in zip(pt, origin))), origin)) for pt in pts]
            n = mat_vec(m, n)
        out.append((pts, n))
    return out


def raster_hair(ihg, hair, scale, side):
    """The hair drawn from the front or the back: (an RGBA image 16x32 figure pixels at {scale}, its depth per pixel)."""
    import numpy as np
    root = ihg + "/assets/immersivehairgrowth/models/entity/hair/"
    chain, bangs = ihg_models(hair)
    names = [next((n for n in chain if os.path.exists(root + n + ".json")), None)]
    if bangs and os.path.exists(root + bangs + ".json"):
        names.append(bangs)
    W, H = 16 * scale, 32 * scale
    depth = np.full((H, W), np.inf)
    shade = np.zeros((H, W))
    for name in names:
        if not name:
            continue
        for e in json.load(open(root + name + ".json"))["elements"]:
            for pts, n in element_quads(e):
                # front: the face looks at -z (the model's north), the figure's right on the left; back: mirrored
                if side == "front":
                    sp = [((16 - x) * scale, (16 - y) * scale, z) for x, y, z in pts]
                else:
                    sp = [(x * scale, (16 - y) * scale, -z) for x, y, z in pts]
                nx, ny, nz = n
                b = nx * nx * 0.62 + ny * ny * (1.0 if ny > 0 else 0.5) + nz * nz * 0.82
                for tri in ((sp[0], sp[1], sp[2]), (sp[0], sp[2], sp[3])):
                    (ax, ay, az), (bx, by, bz), (cx, cy, cz) = tri
                    x0, x1 = int(max(0, min(ax, bx, cx))), int(min(W - 1, max(ax, bx, cx)) + 1)
                    y0, y1 = int(max(0, min(ay, by, cy))), int(min(H - 1, max(ay, by, cy)) + 1)
                    if x0 >= x1 or y0 >= y1:
                        continue
                    det = (by - cy) * (ax - cx) + (cx - bx) * (ay - cy)
                    if abs(det) < 1e-9:
                        continue
                    gx, gy = np.meshgrid(np.arange(x0, x1) + 0.5, np.arange(y0, y1) + 0.5)
                    l1 = ((by - cy) * (gx - cx) + (cx - bx) * (gy - cy)) / det
                    l2 = ((cy - ay) * (gx - cx) + (ax - cx) * (gy - cy)) / det
                    l3 = 1 - l1 - l2
                    inside = (l1 >= 0) & (l2 >= 0) & (l3 >= 0)
                    z = l1 * az + l2 * bz + l3 * cz
                    sub = depth[y0:y1, x0:x1]
                    win = inside & (z < sub)
                    sub[win] = z[win]
                    shade[y0:y1, x0:x1][win] = b
    colour = np.array(rgb(hair["colour"])) * (223 / 255)
    img = np.zeros((H, W, 4), dtype=np.uint8)
    hit = np.isfinite(depth)
    # four fixed shades, as the game's flat lighting gives them
    steps = np.clip(np.round(shade * 4) / 4, 0.5, 1.0)
    img[..., :3] = np.clip(colour[None, None, :] * steps[..., None] * 1.25, 0, 255).astype(np.uint8)
    img[..., 3] = np.where(hit, 255, 0)
    return Image.fromarray(img, "RGBA"), depth


def beard_layer(look):
    days = look["hair"].get("beard", 0)
    stage = "full" if days >= 12 else "short" if days >= 5 else "stubble" if days >= 1 else None
    if not stage:
        return None
    return tint(Image.open(f"src/main/resources/assets/jaymoskingdoms/skins/beard/{stage}.png").convert("RGBA"),
                tuple(min(255, int(c * 1.35)) for c in rgb(look["hair"]["colour"])))


def full_skin(mca, wid, look, clothes):
    g = look["genes"]
    female = g.get("breast", 0) > 0
    sex = "female" if female else "male"
    skins = sorted(f for f in os.listdir(f"{mca}/assets/mca/skins/skin/{sex}") if f.endswith("_classic.png") or
                   (f[0].isdigit() and "_" not in f))
    plain = [f for f in skins if "_" not in f]
    sk = Image.open(f"{mca}/assets/mca/skins/skin/{sex}/{plain[min(len(plain) - 1, int(g['skin'] * len(plain)))]}").convert("RGBA")
    skin_col = colormap(f"{mca}/assets/mca/textures/colormap/villager_skin.png", g["hemoglobin"], g["melanin"])
    lift = tuple(min(255, int(c * 1.2)) for c in skin_col)
    img = tint(sk, lift)
    faces = sorted(f for f in os.listdir(f"{mca}/assets/mca/skins/face/normal") if f[0].isdigit())
    face = Image.open(f"{mca}/assets/mca/skins/face/normal/{faces[min(len(faces) - 1, int(g['face'] * len(faces)))]}").convert("RGBA")
    img.alpha_composite(face)
    img.alpha_composite(clothes)
    beard = beard_layer(look)
    if beard:
        img.alpha_composite(beard)
    return img


def flat(skin, side):
    """A front (or back) view of a 64x64 skin, inner and outer layers, 16x32."""
    out = Image.new("RGBA", (16, 32), (0, 0, 0, 0))
    if side == "front":
        cuts = [((8, 8, 8, 8), (4, 0)), ((40, 8, 8, 8), (4, 0)), ((20, 20, 8, 12), (4, 8)), ((20, 36, 8, 12), (4, 8)),
                ((44, 20, 4, 12), (0, 8)), ((44, 36, 4, 12), (0, 8)), ((36, 52, 4, 12), (12, 8)),
                ((52, 52, 4, 12), (12, 8)), ((4, 20, 4, 12), (4, 20)), ((4, 36, 4, 12), (4, 20)),
                ((20, 52, 4, 12), (8, 20)), ((4, 52, 4, 12), (8, 20))]
    else:
        cuts = [((24, 8, 8, 8), (4, 0)), ((56, 8, 8, 8), (4, 0)), ((32, 20, 8, 12), (4, 8)), ((32, 36, 8, 12), (4, 8)),
                ((52, 20, 4, 12), (12, 8)), ((52, 36, 4, 12), (12, 8)), ((44, 52, 4, 12), (0, 8)),
                ((60, 52, 4, 12), (0, 8)), ((12, 20, 4, 12), (8, 20)), ((12, 36, 4, 12), (8, 20)),
                ((28, 52, 4, 12), (4, 20)), ((12, 52, 4, 12), (4, 20))]
    for (x, y, w, h), (dx, dy) in cuts:
        out.alpha_composite(skin.crop((x, y, x + w, y + h)), (dx, dy))
    return out


def with_hair(ihg, figure, look, scale, side):
    """{figure} (16x32 at {scale}) with the hair over it where the hair is nearer: the head's face is 4 in front of its
    middle, the body's 2."""
    import numpy as np
    if not ihg:
        return figure
    hair, depth = raster_hair(ihg, look["hair"], scale, side)
    fig = np.array(figure)
    surface = np.full(depth.shape, np.inf)
    h = 32 * scale
    surface[:h][fig[..., 3] > 0] = 6 if side == "front" else -10
    surface[:8 * scale][fig[:8 * scale, :, 3] > 0] = 4 if side == "front" else -12
    show = np.array(hair)[..., 3] > 0
    show &= depth < surface
    out = np.zeros(depth.shape + (4,), dtype=np.uint8)
    out[:h] = fig
    out[show] = np.array(hair)[show]
    return Image.fromarray(out, "RGBA")


def previews(mca, looks, drawn, ihg=None):
    os.makedirs(PREVIEW, exist_ok=True)
    scale = 8
    cells = []
    for wid, img in drawn.items():
        skin = full_skin(mca, wid, looks[wid], img)
        front = with_hair(ihg, flat(skin, "front").resize((16 * scale, 32 * scale), Image.NEAREST), looks[wid], scale, "front")
        back = with_hair(ihg, flat(skin, "back").resize((16 * scale, 32 * scale), Image.NEAREST), looks[wid], scale, "back")
        cell = Image.new("RGBA", (16 * scale * 2 + 3 * scale, front.height + 2 * scale), (54, 58, 64, 255))
        cell.alpha_composite(front, (scale, scale))
        cell.alpha_composite(back, (16 * scale + 2 * scale, scale))
        cell.save(f"{PREVIEW}/{wid}.png")
        cells.append(cell)
    cols = 6
    w, h = cells[0].size
    sheet = Image.new("RGBA", (w * cols, h * ((len(cells) + cols - 1) // cols)), (40, 42, 46, 255))
    for i, c in enumerate(cells):
        sheet.alpha_composite(c, ((i % cols) * w, (i // cols) * h))
    sheet.save(PREVIEW + ".png")
    print("previews in", PREVIEW)


def main():
    looks = {k: v for k, v in json.load(open(LOOKS)).items() if not k.startswith("_")}
    drawn = {}
    for wid, look in looks.items():
        img = draw(look["outfit"])
        path = OUT.format(wid)
        os.makedirs(os.path.dirname(path), exist_ok=True)
        img.save(path)
        drawn[wid] = img
    print("drew", len(drawn), "outfits")
    if "--mca" in sys.argv:
        ihg = sys.argv[sys.argv.index("--ihg") + 1] if "--ihg" in sys.argv else None
        previews(sys.argv[sys.argv.index("--mca") + 1], looks, drawn, ihg)


if __name__ == "__main__":
    main()

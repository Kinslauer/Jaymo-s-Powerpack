"""Our own undead skins for the future's dead (Chrono's Los Perrito future), and the texture of their tails.

Every one of the future's dead is Warrior-born: the city's own people, still in the clothes they died in.

- civilian_<n>.png (COUNT of them): the plain zombies' skins.
- husk_<n>.png (COUNT of them): the husks', the same city's people dried out: leathery skin, sun-bleached cloth, dust
  instead of grime.
- dead_tail.png: the materials their mangled tails are drawn from (client/power/chrono/FutureDeadTail.java): matted
  fur, fur torn half away, bare flesh, bone, char, a rag, a cut end, a sinew strand and a bone splinter, each a box-UV
  patch at the place the Java bakes it from (TAIL_PARTS below; keep the two in step).

Each skin is a 64x64 zombie texture (the game's humanoid layout: head, hat, body, right arm, right leg; the left limbs
mirror the right). An outfit is drawn row by row down each part, then rotted: grey-green skin, sunken eyes, torn
cloth showing flesh, blood and grime. Some carry their line's marks on the face: a Battle-scarred's old scars or a
Warpainted's ochre bands. Seeded, so reruns give the same files.

    python3 tools/gen_future_zombies.py
"""
import os
import random
from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "jaymospowers", "textures",
                   "entity", "future")
COUNT = 32

SKINS = [(122, 140, 110), (138, 146, 128), (112, 128, 118), (150, 150, 136), (104, 118, 96), (128, 120, 112),
         (96, 104, 92), (140, 132, 118)]
# a husk's skin: the same people dried to leather (one for each of SKINS, so a husk rolls the same way a zombie does)
HUSK_SKINS = [(150, 126, 92), (138, 116, 86), (162, 138, 100), (128, 106, 78), (144, 120, 84), (156, 132, 98),
              (120, 100, 74), (148, 128, 96)]
HAIR = [(40, 32, 26), (70, 52, 34), (24, 22, 20), (120, 96, 60), (90, 86, 80), (140, 120, 80), (60, 30, 22), None]
FLESH = (110, 30, 28)
BLOOD = (78, 14, 14)
# a husk's: dried dark, and the dust it's caked in
HUSK_FLESH = (104, 58, 40)
HUSK_BLOOD = (84, 46, 30)
GRIME = (70, 64, 52)
DUST = (176, 156, 116)
# Warrior-born marks: the Warpainted's ochre, a Battle-scarred's old scar tissue (shares out of every 8 skins)
OCHRE = (196, 104, 52)
SCAR = (176, 150, 136)
WARPAINTED, SCARRED = 2, 2

# outfits: top, bottoms, shoes, extras
OUTFITS = [
    dict(top=(60, 80, 140), sleeves="short", legs=(48, 64, 104), legtype="long", shoes=(40, 36, 34), extra=None),       # tee + jeans
    dict(top=(40, 42, 50), sleeves="long", legs=(36, 38, 44), legtype="long", shoes=(20, 18, 18), extra="tie"),         # suit
    dict(top=(110, 110, 112), sleeves="long", legs=(50, 62, 96), legtype="long", shoes=(220, 220, 220), extra="hood"),  # hoodie
    dict(top=(40, 56, 96), sleeves="short", legs=(36, 48, 84), legtype="long", shoes=(20, 20, 24), extra="police"),     # police
    dict(top=(110, 170, 160), sleeves="short", legs=(110, 170, 160), legtype="long", shoes=(220, 220, 220), extra="scrubs"),
    dict(top=(220, 200, 40), sleeves="short", legs=(70, 68, 60), legtype="long", shoes=(90, 60, 30), extra="hivis"),    # builder
    dict(top=(200, 200, 196), sleeves="none", legs=(150, 130, 90), legtype="shorts", shoes=(200, 60, 50), extra=None),   # tank + shorts
    dict(top=(150, 50, 70), sleeves="short", legs=(150, 50, 70), legtype="skirt", shoes=(30, 24, 24), extra=None),      # dress
    dict(top=(230, 230, 226), sleeves="long", legs=(30, 30, 34), legtype="long", shoes=(20, 20, 20), extra="apron"),     # waiter
    dict(top=(120, 40, 40), sleeves="long", legs=(60, 70, 110), legtype="long", shoes=(80, 56, 36), extra="flannel"),   # flannel
    dict(top=(70, 110, 60), sleeves="short", legs=(160, 140, 100), legtype="long", shoes=(60, 44, 30), extra=None),     # khakis
    dict(top=(180, 150, 200), sleeves="long", legs=(40, 40, 46), legtype="long", shoes=(30, 30, 34), extra=None),       # sweater
    dict(top=(240, 120, 30), sleeves="short", legs=(240, 120, 30), legtype="long", shoes=(30, 30, 30), extra="jumpsuit"),
    dict(top=(30, 30, 32), sleeves="short", legs=(46, 46, 50), legtype="long", shoes=(30, 30, 30), extra="band"),       # black tee
    dict(top=(200, 60, 50), sleeves="none", legs=(40, 40, 120), legtype="shorts", shoes=(240, 240, 240), extra="jersey"),
    dict(top=(90, 70, 50), sleeves="long", legs=(56, 48, 40), legtype="long", shoes=(40, 30, 22), extra="coat"),       # coat
    dict(top=(34, 30, 30), sleeves="long", legs=(46, 58, 92), legtype="long", shoes=(30, 24, 20), extra="leather"),     # leather jacket
    dict(top=(40, 60, 150), sleeves="long", legs=(40, 60, 150), legtype="long", shoes=(230, 230, 230), extra="stripes"),  # tracksuit
    dict(top=(236, 234, 228), sleeves="long", legs=(60, 60, 64), legtype="long", shoes=(30, 30, 30), extra="chef"),     # chef's whites
    dict(top=(40, 80, 60), sleeves="short", legs=(40, 80, 60), legtype="long", shoes=(24, 24, 24), extra="medic"),      # paramedic
    dict(top=(60, 64, 70), sleeves="short", legs=(30, 32, 36), legtype="long", shoes=(20, 20, 20), extra="guard"),      # security
    dict(top=(220, 214, 200), sleeves="long", legs=(50, 46, 50), legtype="skirt", shoes=(60, 20, 24), extra=None),      # blouse + skirt
    dict(top=(150, 140, 120), sleeves="short", legs=(52, 76, 120), legtype="long", shoes=(80, 56, 36), extra="overalls"),
    dict(top=(230, 200, 40), sleeves="long", legs=(40, 44, 56), legtype="long", shoes=(40, 36, 34), extra="raincoat"),
    dict(top=(230, 120, 40), sleeves="short", legs=(230, 120, 40), legtype="long", shoes=(40, 50, 120), extra="gi"),    # dojo gi
    dict(top=(70, 84, 56), sleeves="long", legs=(40, 40, 44), legtype="long", shoes=(30, 26, 22), extra="bomber"),      # bomber jacket
    dict(top=(96, 100, 104), sleeves="long", legs=(96, 100, 104), legtype="long", shoes=(30, 26, 22), extra="grease"),   # coveralls
    dict(top=(236, 238, 240), sleeves="long", legs=(56, 56, 60), legtype="long", shoes=(40, 30, 22), extra="labcoat"),
    dict(top=(130, 96, 120), sleeves="long", legs=(80, 70, 60), legtype="skirt", shoes=(50, 40, 30), extra="cardigan"),
    dict(top=(170, 40, 40), sleeves="long", legs=(36, 36, 40), legtype="long", shoes=(30, 30, 30), extra="puffer"),     # puffer jacket
    dict(top=(110, 80, 50), sleeves="short", legs=(110, 80, 50), legtype="shorts", shoes=(40, 30, 22), extra="delivery"),
    dict(top=(200, 200, 196), sleeves="none", legs=(150, 30, 30), legtype="shorts", shoes=(220, 220, 220), extra="fighter"),  # tank + fight trunks
]

# The tail's materials (FutureDeadTail.java bakes the same boxes from the same places): name -> (u, v, w, h, d).
TAIL_TEXTURE = (64, 32)
TAIL_PARTS = {
    "fur": (0, 0, 2, 2, 3), "mangy": (12, 0, 2, 2, 3), "flesh": (24, 0, 2, 2, 3), "bone": (36, 0, 2, 2, 3),
    "char": (48, 0, 2, 2, 3), "rag": (0, 8, 3, 3, 2), "cut": (12, 8, 2, 2, 3), "strand": (24, 8, 1, 1, 3),
    "splinter": (36, 8, 1, 1, 2),
}
DEAD_FUR = (124, 96, 70)
TAIL_FLESH = (118, 74, 70)
TAIL_BONE = (214, 204, 176)
TAIL_CHAR = (34, 28, 26)
RAG = (150, 140, 116)
RAW = (128, 34, 32)


def faces(u, v, w, h, d):
    """The six faces of a box at (u, v): name -> (x, y, width, height)."""
    return {"top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d), "right": (u, v + d, d, h),
            "front": (u + d, v + d, w, h), "left": (u + d + w, v + d, d, h), "back": (u + d + w + d, v + d, w, h)}


def shade(c, k):
    return tuple(max(0, min(255, int(round(x * k)))) for x in c)


def mix(a, b, t):
    return tuple(int(round(a[i] * (1 - t) + b[i] * t)) for i in range(3))


class Painter:
    def __init__(self):
        self.img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))

    def put(self, x, y, c, a=255):
        self.img.putpixel((x, y), (c[0], c[1], c[2], a))

    def box(self, u, v, w, h, d, colour):
        """colour(face, x, y) -> rgb, where y runs 0..h-1 down the sides (top/bottom get y = -1 / h)."""
        for name, (fx, fy, fw, fh) in faces(u, v, w, h, d).items():
            for i in range(fw):
                for j in range(fh):
                    y = -1 if name == "top" else h if name == "bottom" else j
                    c = colour(name, i, y, fw)
                    if c is not None:
                        self.put(fx + i, fy + j, lit(c, name, i, j, fw, fh))


def lit(base, face, x, y, w, h):
    if face == "top":
        return shade(base, 1.18)
    if face == "bottom":
        return shade(base, 0.52)
    step = 3 if face == "front" else 2
    if y == 0 or (x == 0 and y < h//2):
        step += 1
    elif x == w-1 or y == h-1 or (h == 12 and x == 1 and y in (6, 7)):
        step -= 1
    return shade(base, (0.52, 0.69, 0.85, 1, 1.18)[step])


def make(index, husk=False):
    r = random.Random(0xF00D + index * 7919 + (0x5A11 if husk else 0))
    p = Painter()
    skin = (HUSK_SKINS if husk else SKINS)[r.randrange(len(SKINS))]
    skin = shade(skin, 1.18)
    hair = HAIR[r.randrange(len(HAIR))]
    o = OUTFITS[index % len(OUTFITS)]
    hair_rows = r.choice([1, 2, 2, 3])
    long_hair = hair is not None and r.random() < 0.3
    flesh, blood = (HUSK_FLESH, HUSK_BLOOD) if husk else (FLESH, BLOOD)

    def head(face, x, y, fw):
        c = skin
        if hair is not None:
            if face == "top" or (face != "bottom" and y < hair_rows) or (long_hair and face in ("back", "left", "right") and y < 7):
                return hair
        if face == "front":
            if y == 2 and x in (1, 2, 5, 6):
                return shade(skin, 0.69)
            if y == 3 and x in (1, 2, 5, 6):
                return (26, 22, 22)                       # sunken sockets
            if y == 4 and x in (1, 6):
                return (40, 30, 30)
            if y == 4 and x in (2, 5):
                return (210, 200, 150) if index % 3 else (20, 18, 18)  # clouded eyes
            if y == 5 and x in (3, 4):
                return shade(skin, 0.7)                   # nose shadow
            if y == 6 and 2 <= x <= 5:
                if x == 2 + index % 4 and index % 3:
                    return (222, 202, 160)
                return (60, 12, 12) if x in (3, 4) else (90, 26, 24)
            if y == 7 and x == 3 + index % 2 and index % 3:
                return blood
        if face == "right" and x in (2, 3) and y in (4, 5):
            return flesh
        return c

    def cloth(base, x, y, face):
        return mix(base, DUST, 0.17) if husk else base

    def body(face, x, y, fw):
        top = o["top"]
        extra = o["extra"]
        if face == "top":
            return skin if x in (3, 4) and o["sleeves"] != "long" else cloth(top, x, y, face)
        if face == "bottom":
            return cloth(o["legs"], x, 0, face)
        if y >= 10 and o["legtype"] != "skirt" and extra not in ("jumpsuit", "scrubs"):
            c = cloth(o["legs"], x, y, face)                 # waistband
            return (40, 30, 24) if y == 10 and face == "front" and x in (3, 4) else c
        c = cloth(top, x, y, face)
        if face == "front":
            if extra not in ("tie", "coat", "hood", "labcoat", "cardigan", "gi"):
                if (x in (2, 5) and y == 0) or (x in (3, 4) and y == 1):
                    return shade(c, 0.69)
            if y == 0 and x in (3, 4):
                return skin                   # neck
            if extra == "tie" and x in (3, 4) and y >= 1:
                return (120, 20, 26) if y < 9 else (90, 14, 20)
            if extra == "tie" and x in (2, 5) and y < 3:
                return (226, 226, 220)                       # shirt collar
            if extra == "police" and y == 2 and x == 1:
                return (200, 170, 60)                        # badge
            if extra == "hivis" and y in (4, 8):
                return (200, 200, 200)
            if extra == "apron" and 3 <= y <= 11 and 1 <= x <= 6:
                return cloth((40, 38, 36), x, y, face)
            if extra == "coat" and x in (3, 4):
                return cloth((60, 48, 36), x, y, face)
            if extra == "coat" and x == 2 and y in (3, 6, 9):
                return (30, 24, 20)
            if extra == "band" and 3 <= y <= 5 and 2 <= x <= 5:
                return (200, 200, 190) if y == 4 or x in (3, 4) else c
            if extra == "jersey" and 3 <= y <= 5 and x in (3, 4):
                return (240, 240, 240)
            if extra == "hood" and 4 <= y <= 6 and 1 <= x <= 6:
                return shade(top, 0.75)                      # pocket
            extra_front = front_extra(extra, x, y, face, c)
            if extra_front is not None:
                return extra_front
        if extra == "hood" and face == "back" and y <= 2:
            return shade(top, 0.8)
        if extra == "flannel" and (x % 3 == 0 or y % 3 == 0):
            return shade(c, 0.6)
        if extra == "hivis" and y in (4, 8):
            return (200, 200, 200)
        if extra == "puffer" and y % 3 == 2:
            return shade(c, 0.7)                             # quilted rows, all round
        if extra == "medic" and y in (5, 6):
            return cloth((220, 200, 40), x, y, face)         # reflective band
        if extra == "delivery" and face == "back" and 2 <= y <= 4 and 2 <= x <= 5:
            return cloth((220, 180, 40), x, y, face)         # the firm's mark
        if extra == "grease" and x in (1, 2) and y in (6, 7):
            return shade(c, 0.45)
        return c

    def front_extra(extra, x, y, face, c):
        """Details on the fronts of the newer outfits."""
        if extra == "leather":
            if x == 4 and y >= 1:
                return (150, 150, 150)                       # zip
            if y <= 1 and x in (1, 2, 5, 6):
                return shade(o["top"], 1.5)                  # collar
        elif extra == "chef" and x in (2, 5) and y in (2, 4, 6, 8):
            return (40, 40, 40)                              # two rows of buttons
        elif extra == "medic" and 2 <= y <= 4 and 2 <= x <= 5 and (x in (3, 4) or y == 3):
            return (210, 210, 210)                           # the cross
        elif extra == "guard":
            if y == 2 and x == 6:
                return (200, 170, 60)
            if y == 9:
                return (24, 22, 20)                          # belt
        elif extra == "overalls":
            if x in (1, 6) and y < 4:
                return cloth(o["legs"], x, y, face)          # straps
            if y >= 4:
                return cloth(o["legs"], x, y, face)          # bib
        elif extra == "raincoat" and x == 3 and y in (2, 5, 8):
            return (40, 40, 40)
        elif extra == "gi":
            if (x == y + 1 or x == 6 - y) and y < 6:
                return (226, 214, 190)                       # the crossed collar
            if y == 8:
                return (30, 30, 34)                          # belt
        elif extra == "bomber":
            if y == 0 and x in (1, 2, 5, 6):
                return (220, 110, 40)                        # its orange lining
            if x in (3, 4):
                return shade(c, 0.75)
        elif extra == "labcoat" and x in (3, 4):
            return cloth((56, 56, 60), x, y, face)           # the shirt under it
        elif extra == "cardigan":
            if x in (3, 4):
                return cloth((220, 210, 190), x, y, face)
            if x == 2 and y % 3 == 1:
                return (60, 40, 40)
        elif extra == "fighter" and y == 9:
            return (150, 30, 30)
        return None

    def arm(face, x, y, fw):
        sleeves = o["sleeves"]
        sleeve_end = {"none": 0, "short": 4, "long": 11}[sleeves]
        if face == "top":
            return cloth(o["top"], x, 0, face) if sleeves != "none" else skin
        if face == "bottom" or y >= sleeve_end:
            if y >= 11 or face == "bottom":
                if o["extra"] == "fighter":
                    return cloth((220, 220, 214), x, y, face)  # hand wraps
                return shade(skin, 0.85)      # hand
            return skin
        c = cloth(o["top"], x, y, face)
        if o["extra"] == "flannel" and (x % 3 == 0 or y % 3 == 0):
            c = shade(c, 0.6)
        if o["extra"] == "hivis" and y == 2:
            c = (200, 200, 200)
        if o["extra"] == "stripes" and face in ("left", "right") and x == 1:
            c = (230, 230, 230)
        if o["extra"] == "puffer" and y % 3 == 2:
            c = shade(c, 0.7)
        if o["extra"] == "leather" and y == 10:
            c = shade(c, 1.5)
        return c

    def leg(face, x, y, fw):
        if face == "bottom" or y >= 11:
            return cloth(o["shoes"], x, 0, face)
        if y == 10 and o["legtype"] != "shorts":
            return cloth(o["shoes"], x, y, face)
        end = {"long": 10, "shorts": 5, "skirt": 4}[o["legtype"]]
        if face != "top" and y >= end:
            return skin
        c = cloth(o["legs"], x, y, face)
        if o["extra"] == "police" and face in ("left", "right") and x == 1:
            return (200, 170, 60)
        if o["extra"] == "stripes" and face in ("left", "right") and x == 1:
            return (230, 230, 230)
        if o["extra"] == "grease" and x in (1, 2) and y in (6, 7):
            return shade(c, 0.45)
        return c

    p.box(0, 0, 8, 8, 8, head)
    p.box(16, 16, 8, 12, 4, body)
    p.box(40, 16, 4, 12, 4, arm)
    p.box(0, 16, 4, 12, 4, leg)
    # caps on the hat layer now and then
    if o["extra"] == "police" or r.random() < 0.15:
        cap = (30, 40, 80) if o["extra"] == "police" else r.choice([(160, 30, 30), (30, 30, 30), (40, 90, 160)])
        for name, (fx, fy, fw, fh) in faces(32, 0, 8, 8, 8).items():
            for i in range(fw):
                for j in range(fh):
                    if name == "top" or (name in ("front", "back", "left", "right") and j < 2):
                        p.put(fx + i, fy + j, lit(cap, name, i, j, fw, fh))

    # rot: torn cloth showing flesh, blood, grime (a husk's dust)
    img = p.img
    cuts = (((0, 0), (1, 0), (1, 1), (2, 1)), ((0, 0), (0, 1), (0, 2)),
            ((0, 0), (1, 0)), ((0, 1), (1, 1), (1, 0)))
    for box in ((16, 16, 8, 12, 4), (40, 16, 4, 12, 4), (0, 16, 4, 12, 4)):
        # Mirrored limbs share their marks. Keep most of the wear on the outside.
        for face in ("front", "back", "right"):
            if face == "front" and box[2] == 4 and r.random() < 0.65:
                continue
            u, v, w, h = faces(*box)[face]
            cut = r.choice(cuts)
            x = r.randrange(w - max(dx for dx, dy in cut))
            y = r.randrange(5 if box[0] == 0 else 2, h-3)
            colour = r.choice((flesh, blood, DUST if husk else GRIME))
            for dx, dy in cut:
                p.put(u+x+dx, v+y+dy, colour if not dy else shade(colour, 0.76))
    marks(img, index, husk)
    return img


def marks(img, index, husk):
    """A Warrior-born line's marks on some faces (their own seed, so the outfit and rot above don't change)."""
    r = random.Random(0xB0A7 + index * 104729 + (0x5A11 if husk else 0))
    roll = r.randrange(8)
    if roll < WARPAINTED:
        # ochre bands under the eyes and down the chin
        for x in (1, 2, 5, 6):
            img.putpixel((8 + x, 8 + 5), mix(img.getpixel((8 + x, 13))[:3], OCHRE, 0.75) + (255,))
        if r.random() < 0.5:
            for y in (6, 7):
                img.putpixel((8 + 3, 8 + y), mix(img.getpixel((11, 8 + y))[:3], OCHRE, 0.7) + (255,))
                img.putpixel((8 + 4, 8 + y), mix(img.getpixel((12, 8 + y))[:3], OCHRE, 0.7) + (255,))
    elif roll < WARPAINTED + SCARRED:
        # an old scar across an eye, and one down the arm
        sx = r.choice([0, 4])
        for k in range(4):
            x, y = sx + k, 2 + k
            if y in (3, 4) and x in (2, 5):
                continue
            img.putpixel((8 + x, 8 + y), mix(img.getpixel((8 + x, 8 + y))[:3], SCAR, 0.7) + (255,))
        ax = 44 + r.randrange(4)
        for y in range(23, 27):
            c = img.getpixel((ax, y))
            img.putpixel((ax, y), mix(c[:3], SCAR, 0.5) + (255,))


def tail_texture():
    """The tail's materials, each a box-UV patch (TAIL_PARTS)."""
    img = Image.new("RGBA", TAIL_TEXTURE)
    for name, base in (("fur", DEAD_FUR), ("mangy", DEAD_FUR), ("flesh", TAIL_FLESH),
                       ("bone", TAIL_BONE), ("char", TAIL_CHAR), ("rag", RAG),
                       ("cut", DEAD_FUR), ("strand", TAIL_FLESH), ("splinter", TAIL_BONE)):
        for face, (u, v, w, h) in faces(*TAIL_PARTS[name]).items():
            for x in range(w):
                for y in range(h):
                    c = base
                    if name == "mangy" and x+y < 2:
                        c = TAIL_FLESH
                    elif name == "bone" and face in ("left", "right") and x == 1:
                        c = shade(base, 0.55)
                    elif name in ("cut", "splinter", "flesh") and face == "back":
                        c = TAIL_BONE if name == "cut" and (x, y) == (0, 1) else RAW
                    elif name in ("char", "rag") and face == "right" and y == 0:
                        c = BLOOD
                    img.putpixel((u+x, v+y), lit(c, face, x, y, w, h) + (255,))
    return img


def main():
    os.makedirs(OUT, exist_ok=True)
    for i in range(COUNT):
        make(i).save(os.path.join(OUT, "civilian_%d.png" % i))
        make(i, husk=True).save(os.path.join(OUT, "husk_%d.png" % i))
    tail_texture().save(os.path.join(OUT, "dead_tail.png"))
    print("wrote %d civilian and %d husk skins and dead_tail.png to %s" % (COUNT, COUNT, os.path.normpath(OUT)))


if __name__ == "__main__":
    main()

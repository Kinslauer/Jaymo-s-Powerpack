"""Karma's marks on a player (Kingdoms, Andy's picks A1 and E13): overlays on the 64x64 player skin layout, drawn
see-through over the skin (client.KarmaLook), stronger at each of the three stages. The head (every side, so the face
doesn't end in a line at the ears) and the hands (the bottom three rows of each arm, all four sides, and the palm) get a
wash; the face front gets the weight's own marks.

light.png  - warm, healthy skin: a soft golden wash, the cheeks a little warmer.
blood.png  - grey pallor: a cold grey wash, dark rings under the eyes, hollow cheeks.
malice.png - sallow skin: a yellow-green wash, a low dark brow over the eyes (they look narrower), a crooked mouth line.
coarse.png - a hard-lived face (purity worn down): a ruddy flush on the cheeks and nose, broken veins, blotches.

The face front is (8,8)-(16,16); the stock eyes sit on row 12 at columns 9-10 and 13-14, the mouth near row 14.
Nothing is copied. Run from the project root:  python -I tools/gen_karma_marks.py
"""
import os
import random
from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), "..", "kingdoms", "src", "main", "resources", "assets",
                   "jaymoskingdoms", "textures", "entity", "karma")
os.makedirs(OUT, exist_ok=True)
rng = random.Random(2603)

HEAD = (0, 8, 32, 16)            # the head's four sides
HEAD_TOP = (8, 0, 24, 8)         # top and bottom
HANDS = ((40, 29, 56, 32), (32, 61, 48, 64))   # bottom three rows of each arm, all four sides
PALMS = ((47, 16, 52, 20), (39, 48, 44, 52))   # each hand's bottom face (classic and slim)
EYES_L, EYES_R = (9, 10), (13, 14)
EYE_ROW = 12


def wash(img, rgb, alpha):
    for x0, y0, x1, y1 in (HEAD, HEAD_TOP) + HANDS + PALMS:
        for y in range(y0, y1):
            for x in range(x0, x1):
                img.putpixel((x, y), rgb + (alpha,))


def put(img, x, y, rgb, alpha):
    img.putpixel((x, y), rgb + (alpha,))


def light():
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    wash(img, (255, 214, 150), 46)
    for x, y in ((8, 13), (9, 13), (14, 13), (15, 13)):
        put(img, x, y, (255, 170, 130), 70)
    return img


def blood():
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    wash(img, (150, 152, 150), 92)
    for xs in (EYES_L, EYES_R):
        for x in xs:
            put(img, x, EYE_ROW + 1, (52, 40, 48), 175)
            put(img, x, EYE_ROW + 2, (90, 80, 88), 95)
    for x, y in ((8, 14), (15, 14)):
        put(img, x, y, (96, 98, 96), 130)
    return img


def malice():
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    wash(img, (196, 190, 110), 78)
    for xs in (EYES_L, EYES_R):
        for x in xs:
            put(img, x, EYE_ROW - 1, (52, 40, 26), 190)
    # the inner ends of the brows pulled down (a scowl), the mouth's line crooked
    put(img, 10, EYE_ROW - 1, (40, 30, 20), 215)
    put(img, 13, EYE_ROW - 1, (40, 30, 20), 215)
    put(img, 11, 14, (90, 70, 50), 120)
    put(img, 12, 15, (90, 70, 50), 120)
    return img


def coarse():
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    wash(img, (190, 120, 110), 30)
    for x, y in ((8, 13), (9, 13), (9, 14), (14, 13), (14, 14), (15, 13), (11, 13), (12, 13)):
        put(img, x, y, (190, 70, 70), 150)
    # broken veins and blotches
    for _ in range(9):
        x, y = rng.randint(8, 15), rng.randint(9, 15)
        if y == EYE_ROW and (x in EYES_L or x in EYES_R):
            continue
        put(img, x, y, (150, 50, 60), rng.choice((70, 100, 130)))
    return img


for name, make in (("light", light), ("blood", blood), ("malice", malice), ("coarse", coarse)):
    make().save(os.path.join(OUT, name + ".png"))
print("wrote", OUT)

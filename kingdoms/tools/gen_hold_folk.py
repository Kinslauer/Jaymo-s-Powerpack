"""
The people who work in the Farwatch's hold (Powers' farwatch.hold.HoldCrowd), all our own, four of each:

- clerk: a midnight waistcoat with brass buttons over a pale shirt, sleeve garters, a dark tie, the Farwatch's star-iron pin.
- snuffer: an ash-grey robe to the floor under a black mantle, a brass snuffer on a chain, soot on the hem.
- medic: a pale smock buttoned at the shoulder, a sash with a pouch, sleeves turned up.
- bench: a midnight robe with a pale mantle and a star on its breast, for whoever sits in the hearing room.
- hand: the bay's and the workshop's, a boiler suit with a leather apron and thick gloves, a rag at the belt.

Run from the kingdoms project root: python -I tools/gen_hold_folk.py (also writes build/hold-folk-preview.png).
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_pirates as sea  # noqa: E402
import gen_uniforms as uni  # noqa: E402
import gen_zfighter_outfits as zf  # noqa: E402

BODY, JACKET, ARMS, SLEEVES, LEGS, SIDES = sea.BODY, sea.JACKET, sea.ARMS, sea.SLEEVES, sea.LEGS, sea.SIDES
BRASS, STAR = (196, 150, 62), (214, 206, 236)


def clerk(shirt, waistcoat, tie, trousers, seed):
    def draw(img, rnd, tone):
        sea.box(img, BODY, shirt, 4, rnd)
        for arm in ARMS:
            sea.box(img, arm, shirt, 4, rnd)
            sea.rows(img, arm, 3, 1, waistcoat, 4, rnd)
        sea.hands(img, rnd, tone)
        sea.legs(img, rnd, trousers, (30, 26, 28))
        for side in SIDES:
            x, y, w, h = BODY[side]
            sea.paint(img, (x, y + 1, w, h - 3), waistcoat, 5, rnd)
        fx, fy, fw, fh = BODY["front"]
        # open at the neck in a V, a tie down it, four buttons, a watch chain and the pin
        for y in range(4):
            for x in range(fx + 3 - (3 - y) // 2, fx + 5 + (3 - y) // 2):
                sea.px(img, x, fy + y, shirt)
        for y in range(5):
            sea.px(img, fx + 3 + (1 if y % 2 else 0), fy + y, tie)
            sea.px(img, fx + 4 - (1 if y % 2 else 0), fy + y, sea.shade(tie, 14))
        for y in (5, 7, 9):
            sea.px(img, fx + 4, fy + y, BRASS)
        for x in (fx + 5, fx + 6):
            sea.px(img, x, fy + 7, sea.shade(BRASS, 20))
        sea.px(img, fx + 1, fy + 3, STAR)
        for side in SIDES:
            x, y, w, h = BODY[side]
            sea.paint(img, (x, y + h - 2, w, 1), sea.shade(waistcoat, -18), 3, rnd)
    return zf.drawn(draw, seed)


def snuffer(robe, mantle, seed):
    def draw(img, rnd, tone):
        zf.robe(img, rnd, robe, 5)
        sea.hands(img, rnd, tone)
        zf.skirt_layer(img, rnd, sea.shade(robe, -10))
        for side in SIDES:
            x, y, w, h = JACKET[side]
            sea.paint(img, (x, y, w, 5), mantle, 5, rnd)
        sea.paint(img, JACKET["top"], mantle, 5, rnd)
        for sleeve in SLEEVES:
            for side in SIDES:
                x, y, w, h = sleeve[side]
                sea.paint(img, (x, y, w, 4), mantle, 5, rnd)
            sea.paint(img, sleeve["top"], mantle, 5, rnd)
        sea.rows(img, BODY, 8, 1, sea.shade(robe, -34), 4, rnd)
        fx, fy, fw, fh = BODY["front"]
        # the snuffer on its chain, and soot where the hem trails
        for y in range(5, 9):
            sea.px(img, fx + 5, fy + y, BRASS)
        for x, y in ((4, 9), (5, 9), (6, 9), (5, 10)):
            sea.px(img, fx + x, fy + y, sea.shade(BRASS, -20))
        for leg in LEGS:
            sea.rows(img, leg, 10, 2, (34, 32, 36), 8, rnd)
    return zf.drawn(draw, seed)


def bench(robe, mantle, seed):
    def draw(img, rnd, tone):
        zf.robe(img, rnd, robe, 4)
        sea.hands(img, rnd, tone)
        zf.skirt_layer(img, rnd, sea.shade(robe, -8))
        for part in (JACKET, *SLEEVES):
            for side in SIDES:
                x, y, w, h = part[side]
                sea.paint(img, (x, y, w, 3), mantle, 4, rnd)
                sea.paint(img, (x, y + 3, w, 1), BRASS, 6, rnd)
            sea.paint(img, part["top"], mantle, 4, rnd)
        fx, fy, fw, fh = JACKET["front"]
        for x, y in ((3, 5), (4, 5), (2, 6), (5, 6), (3, 7), (4, 7), (3, 6), (4, 6)):
            sea.px(img, fx + x, fy + y, STAR if y == 6 and x in (3, 4) else BRASS)
        for y in range(8, 12):
            sea.px(img, fx + 3, fy + y, sea.shade(robe, 26))
    return zf.drawn(draw, seed)


def medic(smock, sash, trousers, seed):
    def draw(img, rnd, tone):
        sea.box(img, BODY, smock, 4, rnd)
        zf.sleeves_short(img, rnd, smock, tone, 6)
        sea.legs(img, rnd, trousers, (70, 52, 40))
        for leg in LEGS:
            sea.rows(img, leg, 0, 4, smock, 4, rnd)
        sea.rows(img, BODY, 8, 2, sash, 5, rnd)
        fx, fy, fw, fh = BODY["front"]
        for y in range(1, 8, 2):
            sea.px(img, fx + 1, fy + y, BRASS)
        for x, y in ((5, 9), (6, 9), (5, 10), (6, 10)):
            sea.px(img, fx + x, fy + y, sea.LEATHER)
        sea.px(img, fx + 6, fy + 3, STAR)
        for arm in ARMS:
            sea.rows(img, arm, 5, 1, sea.shade(smock, -24), 3, rnd)
    return zf.drawn(draw, seed)


def hand(suit, apron, rag, seed):
    def draw(img, rnd, tone):
        sea.box(img, BODY, suit, 6, rnd)
        for arm in ARMS:
            sea.box(img, arm, suit, 6, rnd)
        sea.hands(img, rnd, tone)
        sea.legs(img, rnd, suit, (44, 34, 28))
        for arm in ARMS:
            for side in SIDES:
                x, y, w, h = arm[side]
                sea.paint(img, (x, y + h - 4, w, 4), sea.shade(apron, -20), 5, rnd)
            sea.paint(img, arm["bottom"], sea.shade(apron, -20), 5, rnd)
        fx, fy, fw, fh = BODY["front"]
        sea.paint(img, (fx + 1, fy + 3, 6, 9), apron, 6, rnd)
        for x in (fx + 1, fx + 6):
            sea.paint(img, (x, fy, 1, 3), sea.shade(apron, -14), 4, rnd)
        for leg in LEGS:
            x, y, w, h = leg["front"]
            sea.paint(img, (x, y, w, 5), apron, 6, rnd)
        sea.rows(img, BODY, 9, 1, sea.shade(apron, -34), 4, rnd)
        for y in range(9, 12):
            sea.px(img, fx + 6, fy + y, rag)
        sea.px(img, fx + 2, fy + 5, BRASS)
        sea.px(img, fx + 5, fy + 1, STAR)
    return zf.drawn(draw, seed)


def all_outfits():
    out = {}
    uni.numbered(out, "hold/clerk", [clerk((214, 208, 194), (38, 40, 66), (92, 34, 40), (46, 42, 50), 9701), clerk((206, 212, 214), (52, 38, 60), (40, 60, 96), (40, 40, 46), 9702),
                                     clerk((222, 214, 190), (34, 54, 58), (120, 86, 34), (54, 46, 42), 9703), clerk((200, 200, 208), (56, 36, 40), (50, 50, 58), (36, 38, 48), 9704)])
    uni.numbered(out, "hold/snuffer", [snuffer((104, 102, 108), (30, 28, 34), 9711), snuffer((92, 92, 104), (36, 30, 40), 9712), snuffer((116, 110, 104), (34, 30, 28), 9713),
                                       snuffer((84, 86, 92), (24, 26, 32), 9714)])
    uni.numbered(out, "hold/bench", [bench((30, 30, 52), (206, 198, 178), 9741), bench((40, 28, 44), (198, 194, 190), 9742), bench((26, 38, 46), (210, 200, 172), 9743),
                                     bench((36, 32, 38), (190, 186, 196), 9744)])
    uni.numbered(out, "hold/medic", [medic((222, 218, 206), (60, 120, 116), (84, 78, 74), 9721), medic((210, 214, 212), (130, 60, 66), (70, 72, 82), 9722),
                                     medic((226, 220, 200), (70, 84, 140), (90, 80, 66), 9723), medic((212, 206, 214), (120, 96, 48), (74, 70, 78), 9724)])
    uni.numbered(out, "hold/hand", [hand((62, 70, 84), (110, 78, 50), (180, 60, 48), 9731), hand((76, 66, 58), (92, 66, 46), (60, 110, 150), 9732), hand((58, 72, 64), (122, 90, 60), (200, 170, 90), 9733),
                                    hand((70, 64, 80), (100, 72, 54), (150, 150, 156), 9734)])
    return out


if __name__ == "__main__":
    outfits = all_outfits()
    for name, img in outfits.items():
        uni.save(img, name)
    uni.preview(outfits, "build/hold-folk-preview.png")

"""Paints the Spared's machine (SparedMachine, client SparedMachineModel) and the two crates that go over its line, with their item files.
The boxes are the model's own (texture offsets and sizes), so change them together.

Run from the kingdoms project root: python3 tools/gen_spared_things.py
"""
import json
import os
import random

from PIL import Image

ASSETS = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "src", "main", "resources", "assets", "jaymoskingdoms")


def rgb(h):
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


SLATE = [rgb("8a96a6"), rgb("5d6877"), rgb("444d5a"), rgb("2e353f"), rgb("1c2027")]
BRASS = [rgb("f0c878"), rgb("cf9a4a"), rgb("a87434"), rgb("7a5026"), rgb("4e321a")]
LAMP = [rgb("ffd9c2"), rgb("ff7a4a"), rgb("c0341c"), rgb("5a140e")]
ROPE = [rgb("d8c08a"), rgb("b2935a"), rgb("866a3c")]


def faces(u, v, w, h, d):
    return {"top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d), "right": (u, v + d, d, h), "front": (u + d, v + d, w, h),
            "left": (u + d + w, v + d, d, h), "back": (u + 2 * d + w, v + d, w, h)}


def box(img, u, v, w, h, d, ramp, wear=None):
    f = faces(u, v, w, h, d)
    for name, shade in (("top", 0), ("front", 1), ("left", 1), ("right", 2), ("back", 2), ("bottom", 3)):
        x, y, fw, fh = f[name]
        for j in range(fh):
            for i in range(fw):
                s = shade + (1 if fh > 1 and j == fh - 1 else 0) - (1 if j == 0 and shade else 0)
                if wear and wear.random() < 0.12:
                    s += 1
                img.putpixel((x + i, y + j), ramp[max(0, min(s, len(ramp) - 1))])
    return f


def machine():
    r = random.Random(7)
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    put = img.putpixel
    f = box(img, 0, 0, 8, 6, 8, SLATE, r)
    for name in ("front", "left", "right", "back"):
        x, y, w, h = f[name]
        for i in range(w):
            put((x + i, y + 1), BRASS[2 if i % 2 else 1])
        for i in (1, w - 2):
            put((x + i, y + 4), SLATE[4])
    box(img, 0, 14, 2, 11, 2, SLATE[1:], r)
    box(img, 32, 0, 8, 1, 5, BRASS)
    box(img, 8, 14, 1, 7, 3, SLATE, r)
    f = box(img, 0, 28, 5, 5, 8, SLATE, r)
    for name in ("left", "right"):
        x, y, w, h = f[name]
        for i in range(w):
            put((x + i, y + 2), SLATE[4])
        put((x + 4, y + 2), BRASS[0])
    box(img, 26, 28, 2, 2, 10, SLATE[1:])
    f = box(img, 18, 14, 3, 3, 2, BRASS)
    x, y, w, h = f["front"]
    put((x + 1, y + 1), SLATE[4])
    f = box(img, 28, 14, 3, 2, 3, SLATE)
    x, y, w, h = f["front"]
    for i in range(3):
        for j in range(2):
            put((x + i, y + j), LAMP[1 if i == 1 else 2])
    put((x + 1, y), LAMP[0])
    box(img, 40, 14, 4, 4, 3, BRASS)
    # the rope: turns of it, with the gaps left clear
    f = faces(0, 42, 6, 6, 4)
    for name, (x, y, w, h) in f.items():
        if name in ("front", "back"):
            continue
        across = name in ("top", "bottom")
        for j in range(h):
            for i in range(w):
                n = j if across else i
                if n != 1:
                    put((x + i, y + j), ROPE[(i + j) % 3])
    return img


def arms():
    r = random.Random(11)
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    put = img.putpixel
    f = box(img, 0, 0, 6, 10, 2, SLATE, r)
    for name in ("front", "back"):
        x, y, w, h = f[name]
        for i, j in ((0, 0), (w - 1, 0), (0, h - 1), (w - 1, h - 1)):
            put((x + i, y + j), BRASS[1])
        for j in range(2, h - 2):
            put((x + w // 2, y + j), LAMP[2] if j % 2 else LAMP[1])
    box(img, 16, 0, 3, 4, 2, BRASS)
    box(img, 26, 0, 3, 3, 3, BRASS)
    for u, n in ((0, 14), (8, 15)):
        f = box(img, u, 12, 2, n, 2, SLATE, r)
        for name in ("front", "left", "right", "back"):
            x, y, w, h = f[name]
            for j in range(1, h, 3):
                for i in range(w):
                    put((x + i, y + j), SLATE[4])
    box(img, 38, 0, 3, 2, 3, BRASS)
    box(img, 50, 0, 1, 5, 1, SLATE[1:])
    box(img, 16, 8, 3, 2, 3, SLATE[1:])
    return img


PARTS = [
    "................",
    "................",
    "....sss.........",
    "...sSSSs..bb....",
    "..sSkkkSs.bBb...",
    "..sSk.kSs..bBb..",
    "..sSkkkSs...bBb.",
    "...sSSSs..kkkb..",
    "....sss..kttTk..",
    ".........ktTTk..",
    "...bb....kTTUk..",
    "..bBBbbbbbkkk...",
    "..bBcccccBb.....",
    "...bbbbbbb......",
    "................",
    "................",
]


def parts():
    ink = {"s": SLATE[2], "S": SLATE[0], "k": SLATE[4], "b": BRASS[3], "B": BRASS[0], "c": BRASS[1], "t": LAMP[0], "T": LAMP[1], "U": LAMP[2]}
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(PARTS):
        for x, c in enumerate(row):
            if c != ".":
                img.putpixel((x, y), ink[c])
    return img


LETTER = [
    "................",
    "................",
    "...pppppppppp...",
    "..pPPPPPPPPPPq..",
    "..pPiiiiPiiPPq..",
    "..pPPPPPPPPPPq..",
    "..pPiiPiiiiPPq..",
    "..qPPPPPPPPPPq..",
    "..qqPPPPPPPPqq..",
    "..pPqqPrrPqqPq..",
    "..pPPPrRRrPPPq..",
    "..pPPPrRgrPPPq..",
    "..pPPPPrrPPPPq..",
    "..qqqqqqqqqqqq..",
    "................",
    "................",
]
ROLL = [
    "................",
    "................",
    "..LLLLLLLLLLL...",
    ".LlllllllllllD..",
    ".LlBllllllBllDp.",
    ".LllllllllllLDp.",
    ".LllBBBBBBlllDp.",
    ".LllBiiiiBlllDp.",
    ".LllBBBBBBlllDp.",
    ".LlllllllllllDp.",
    ".LlllllllllllDp.",
    ".LlBllllllBllDp.",
    ".LlllllllllllDp.",
    ".DDDDDDDDDDDDDp.",
    "..pppppppppppp..",
    "................",
]
STILL = [
    "................",
    "......kkkk......",
    ".....kSssSk.....",
    "....kSwwwwsk....",
    "...kSwwggwwsk...",
    "...kswgeegwsk...",
    "...kswgeegwsk...",
    "...ksswggwssk...",
    "....kssssssk....",
    ".....kksskk.....",
    "......kbbk......",
    "......kbbk......",
    "......kbck......",
    "......kbck......",
    ".......kk.......",
    "................",
]
CASE = [
    "................",
    "................",
    "...........kk...",
    "..........kBbk..",
    ".........kBBbck.",
    "........kBBbck..",
    ".......kBBbck...",
    "......kBBbck....",
    ".....kBBbck.....",
    "....kBBbck......",
    "...kbBbck.......",
    "..kcbbck........",
    "..kecck.........",
    "...kkk..........",
    "................",
    "................",
]


def drawn(rows, ink):
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c != ".":
                img.putpixel((x, y), ink[c])
    return img


def crate(ramp, cloth, mark):
    """A slatted crate from a little above, corded, with something of its own side's showing under the lid."""
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    put = img.putpixel
    for y in range(4, 15):
        for x in range(1, 15):
            slat = (y - 4) % 4
            c = ramp[1] if slat == 0 else ramp[3] if slat == 3 else ramp[2]
            if x in (1, 14):
                c = ramp[3]
            if x in (2, 13):
                c = ramp[1 if slat != 3 else 2]
            if y == 14:
                c = ramp[4]
            put((x, y), c)
    for x in range(2, 14):
        put((x, 3), cloth[0] if x % 3 else cloth[1])
        if 3 < x < 12:
            put((x, 2), cloth[1] if x % 4 else cloth[0])
    for y in range(3, 15):
        put((5, y), ROPE[y % 3])
        put((10, y), ROPE[(y + 1) % 3])
    for x, y in mark:
        put((x, y), cloth[0])
    return img


WOOD_E = [rgb("b9a184"), rgb("94795b"), rgb("765c43"), rgb("58432f"), rgb("35271b")]
WOOD_W = [rgb("d2ab6c"), rgb("b08748"), rgb("8b6734"), rgb("664a24"), rgb("3e2c15")]


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(json.dumps(data, indent=2, ensure_ascii=False) + "\n")


def main():
    machine().save(os.path.join(ASSETS, "textures", "entity", "spared_machine.png"))
    arms().save(os.path.join(ASSETS, "textures", "entity", "spared_arms.png"))
    crates = {"spared_east_crate": crate(WOOD_E, (rgb("9fd6e0"), rgb("4d5866")), [(7, 8), (8, 8), (7, 9), (8, 9), (7, 10), (8, 10)]),
              "spared_west_crate": crate(WOOD_W, (rgb("ece4d0"), rgb("7f8f56")), [(7, 9), (8, 8), (7, 8), (8, 10), (8, 9)]),
              "spared_parts": parts(),
              "spared_letter": drawn(LETTER, {"p": rgb("f3e9cf"), "P": rgb("e3d5b1"), "q": rgb("b8a47c"), "i": rgb("6a5a48"), "r": rgb("7c1f24"), "R": rgb("b53a38"), "g": rgb("e08a72")}),
              "spared_roll": drawn(ROLL, {"L": rgb("8a96a6"), "l": rgb("4d5866"), "D": rgb("2e353f"), "B": BRASS[1], "i": rgb("9fd6e0"), "p": rgb("e3d5b1")}),
              "spared_still": drawn(STILL, {"k": rgb("23262e"), "S": rgb("f2f4f6"), "s": rgb("a9b4bd"), "w": rgb("dce4ea"), "g": rgb("7c8791"), "e": rgb("2e353f"), "b": rgb("d9d2c0"), "c": rgb("a89f88")}),
              "spared_case": drawn(CASE, {"k": rgb("3a2413"), "B": BRASS[0], "b": BRASS[1], "c": BRASS[2], "e": BRASS[4]})}
    for name, img in crates.items():
        img.save(os.path.join(ASSETS, "textures", "item", name + ".png"))
        write(os.path.join(ASSETS, "models", "item", name + ".json"), {"parent": "minecraft:item/generated", "textures": {"layer0": "jaymoskingdoms:item/" + name}})
        write(os.path.join(ASSETS, "items", name + ".json"), {"model": {"type": "minecraft:model", "model": "jaymoskingdoms:item/" + name}})


if __name__ == "__main__":
    main()

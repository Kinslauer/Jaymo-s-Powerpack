"""Draws what the three peoples of Lastlight wear (docs/Far-Shore-Plan.md), as MCA clothing pictures (64x64, wide arms, no head or skin):
the Orrish in undyed wool with a green sash and an apron, the Veth in long dark coats buttoned with glass, the Sarn in striped jerseys and
sea boots. Four of each.

    python3 -I tools/gen_shore_clothes.py [sheet.png]
    python3 -I tools/clothing_check.py kingdoms/src/main/resources/assets/jaymoskingdoms/skins/clothing/shore/*.png
"""
import importlib.util
import os
import sys

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
_spec = importlib.util.spec_from_file_location("clothing_check", os.path.join(HERE, "clothing_check.py"))
cc = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(cc)
OUT = os.path.join(HERE, "..", "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms", "skins", "clothing", "shore")


def h(*a):
    n = 2166136261
    for v in a:
        n = (n ^ (v & 0xFFFF)) * 16777619 & 0xFFFFFFFF
    return ((n ^ n >> 15) & 0xFF) / 255.0


class Suit:
    def __init__(self):
        self.im = Image.new("RGBA", (64, 64))

    def paint(self, part, draw, raised=False, rows=None):
        """draw(side, i, y, w) -> a colour or None; i runs along the side, y down from the part's top."""
        base, up, w, hh, d = cc.PARTS[part]
        for side, (x, y, fw, fh) in cc.faces(up if raised else base, w, hh, d).items():
            for i in range(fw):
                for j in range(fh):
                    c = draw(side, i, j if side not in ("top", "bottom") else (0 if side == "top" else hh - 1), fw)
                    if c is None or rows and side not in ("top", "bottom") and not rows[0] <= j < rows[1] or rows and side == "bottom" and rows[1] < hh or rows and side == "top" and rows[0] > 0:
                        continue
                    self.im.putpixel((x + i, y + j), c + (255,))


def tone(c, k):
    return tuple(max(0, min(255, round(v * k))) for v in c)


def cloth(c, salt, weave=0.09):
    """Its colour, in four shades: folds down it, darker at the sides and the hem."""
    def at(side, i, y, w):
        k = 1.0 - (0.1 if side in ("left", "right") else 0.16 if side == "back" else 0.0) * 0.6
        k += (h(salt, i, y // 3) - 0.5) * 2 * weave
        return tone(c, round(k / 0.07) * 0.07)
    return at


def orrish(n):
    s, wool = Suit(), ((196, 178, 146), (178, 150, 112), (204, 190, 164), (160, 140, 110))[n]
    sash, apron, breech, boot = (92, 118, 62), ((132, 96, 62), (118, 104, 84), (140, 88, 60), (112, 92, 70))[n], (110, 88, 64), (70, 50, 36)
    top, a, b, g = cloth(wool, n), cloth(apron, n + 9), cloth(breech, n + 5), cloth(sash, n + 7)
    s.paint("body", lambda f, i, y, w: g(f, i, y, w) if 7 <= y < 9 else (tone(wool, 0.62) if f == "front" and y < 3 and i in (3, 4) else top(f, i, y, w)))
    s.paint("body", lambda f, i, y, w: a(f, i, y, w) if f == "front" and y >= 4 and 1 <= i <= 6 and not (y < 7 and i in (1, 6)) else tone(apron, 0.8) if f == "back" and y == 7 else None, True)
    for arm in ("right arm", "left arm"):
        s.paint(arm, lambda f, i, y, w: tone(wool, 0.78) if y == 6 else top(f, i, y, w), rows=(0, 7))
        s.paint(arm, lambda f, i, y, w: tone(sash, 0.9) if y == 0 and f != "bottom" else None, True, rows=(0, 1)) if n % 2 else None
    for leg in ("right leg", "left leg"):
        s.paint(leg, lambda f, i, y, w: tone(boot, 1.18 if y == 8 else 0.9 + 0.2 * h(n, i, y)) if y >= 8 else b(f, i, y, w))
        s.paint(leg, lambda f, i, y, w: a(f, i, y, w) if f == "front" and y < 4 else None, True, rows=(0, 4))
    return s.im


def veth(n):
    s, coat = Suit(), ((46, 50, 64), (58, 56, 74), (40, 52, 60), (64, 62, 68))[n]
    line, glass = ((126, 168, 196), (168, 150, 200), (120, 190, 186), (190, 196, 206))[n], (206, 236, 246)
    c = cloth(coat, n + 20, 0.06)
    s.paint("body", lambda f, i, y, w: (glass if y % 3 == 1 else tone(line, 0.8)) if f == "front" and i == 4 else line if y == 0 and f != "top" else tone(coat, 0.7) if y == 7 else c(f, i, y, w))
    s.paint("body", lambda f, i, y, w: tone(coat, 1.25) if y < 2 and f != "bottom" else tone(line, 0.9) if f == "front" and y == 2 and i in (1, 6) else None, True, rows=(0, 3))
    for arm in ("right arm", "left arm"):
        s.paint(arm, lambda f, i, y, w: line if y == 9 else tone(coat, 0.8) if y > 9 else c(f, i, y, w), rows=(0, 11))
        s.paint(arm, lambda f, i, y, w: tone(coat, 1.2) if y < 3 else None, True, rows=(0, 3)) if n % 2 == 0 else None
    for leg in ("right leg", "left leg"):
        s.paint(leg, lambda f, i, y, w: tone((30, 30, 36), 0.9 + 0.25 * h(n, i, y)) if y >= 10 else tone(coat, 0.75))
        inner = 3 if leg == "right leg" else 0
        s.paint(leg, lambda f, i, y, w: line if y == 8 else (tone(line, 0.7) if f == "front" and i == inner else c(f, i, y, w)), True, rows=(0, 9))
    return s.im


def sarn(n):
    s = Suit()
    dark, pale = ((36, 52, 84), (92, 36, 40), (30, 70, 72), (52, 44, 60))[n], (222, 212, 188)
    rope, wide, boot = (188, 156, 98), ((142, 78, 48), (70, 74, 84), (150, 112, 62), (96, 84, 70))[n], (40, 38, 40)
    d, p, t = cloth(dark, n + 40), cloth(pale, n + 41, 0.05), cloth(wide, n + 42)
    s.paint("body", lambda f, i, y, w: rope if y == 9 else t(f, i, y, w) if y > 9 else p(f, i, y, w) if y % 3 == 1 else d(f, i, y, w))
    s.paint("body", lambda f, i, y, w: tone(rope, 0.85) if f == "front" and i == 2 and 9 <= y < 12 else tone(dark, 1.3) if y == 0 and f not in ("top", "bottom") else None, True)
    for arm in ("right arm", "left arm"):
        s.paint(arm, lambda f, i, y, w: tone(dark, 0.8) if y == 9 else p(f, i, y, w) if y % 3 == 1 else d(f, i, y, w), rows=(0, 10 if n % 2 else 7))
    for leg in ("right leg", "left leg"):
        s.paint(leg, lambda f, i, y, w: tone(boot, 0.95 + 0.3 * h(n, i, y)) if y >= 7 else t(f, i, y, w))
        s.paint(leg, lambda f, i, y, w: tone(boot, 1.5) if y == 6 else None, True, rows=(6, 7))
    return s.im


def main():
    os.makedirs(OUT, exist_ok=True)
    made = []
    for name, draw in (("orr", orrish), ("veth", veth), ("sarn", sarn)):
        for n in range(4):
            path = os.path.join(OUT, f"{name}_{n}.png")
            draw(n).save(path)
            made.append(path)
    print(len(made), "pictures")
    if len(sys.argv) > 1:
        sheet = Image.new("RGBA", (12 * 20 * 4, 2 * 34 * 4), (120, 140, 120, 255))
        for i, path in enumerate(made):
            im = Image.open(path).convert("RGBA")
            for j, side in enumerate(("front", "back")):
                v = cc.view(im, side)
                body = Image.new("RGBA", v.size)
                for x in range(16):
                    for y in range(32):
                        on = (4 <= x < 12) if y < 8 else y < 20 or 4 <= x < 12
                        if on:
                            body.putpixel((x, y), (205, 160, 130, 255))
                body.alpha_composite(v)
                sheet.paste(body.resize((64, 128), 0), (i * 80 + 8, j * 136 + 4))
        sheet.save(sys.argv[1])


if __name__ == "__main__":
    main()

"""The Weapon Cast's own picture (Andy's sword picks, 2026-12-09): the cast of a weapon head that has no cast picture
of its own (most of them) used to borrow the small blade's. It now shows a whole sword's hollow in a gold plate, drawn
in Long Time No Sword's cast style (Zoran Zarev, MIT; its notice is
src/main/resources/assets/jaymospowers/textures/item/tinkering/cast/LICENSE-LongTimeNoSword.txt): its five golds, light
streaks running corner to corner, the hollow's upper left rim in shadow and its lower right rim catching the light.

Writes textures/item/tinkering/cast/weapon_cast.png; tools/weapon_parts_assets.py points the Weapon Cast's fallback at it.
Run from the repo root: python3 -I tools/weapon_cast_picture.py
"""
import os

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "src", "main", "resources", "assets", "jaymospowers", "textures", "item", "tinkering", "cast",
                   "weapon_cast.png")
# Long Time No Sword's cast golds, lightest to darkest
GOLD = {"a": (254, 255, 189), "b": (253, 245, 95), "c": (252, 226, 78), "e": (244, 199, 48), "d": (237, 173, 23)}

# the hollow: a sword lying corner to corner, pommel at the bottom left, tip at the top right
BLADE = [(x, 15 - x) for x in range(6, 12)] + [(x + 1, 15 - x) for x in range(6, 12)] + [(12, 3)]
GUARD = [(3, 7), (4, 8), (5, 9), (6, 10), (7, 11)]
GRIP = [(4, 10), (3, 11), (2, 12)]
POMMEL = [(1, 13), (2, 13), (1, 12)]
HOLLOW = set(BLADE + GUARD + GRIP + POMMEL)


def plate(x, y):
    """The plate: a light top and left edge, a dark bottom and right edge, and streaks running corner to corner."""
    if y == 15 or x == 15:
        return "d"
    if y == 0 or x == 0:
        return "a" if (x + y) % 5 else "b"
    band = (x + y) % 6
    return "bccbee"[band] if (x - y) % 4 else "c"


def main():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y in range(16):
        for x in range(16):
            if (x, y) in HOLLOW:
                continue
            c = plate(x, y)
            # the hollow's walls: in shadow under its upper left rim, lit along its lower right one
            if (x + 1, y) in HOLLOW or (x, y + 1) in HOLLOW:
                c = "d"
            elif (x - 1, y) in HOLLOW or (x, y - 1) in HOLLOW:
                c = "a"
            img.putpixel((x, y), GOLD[c] + (255,))
    img.save(OUT)


if __name__ == "__main__":
    main()

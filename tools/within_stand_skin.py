"""Paints the Within editor's figures as wooden armour stands (Andy's swing picks, 2026-12-17: "can you make it look like
an armor stand doing the swings?"): a player skin whose boxes are clear but for an armour stand's sticks and planks, so
the swings play on a stand that still wears your armour.

    python3 -I tools/within_stand_skin.py

Writes src/main/resources/assets/jaymospowers/textures/entity/within_stand.png (64x64, the classic wide layout). The
player model draws its skin translucent, so every pixel left clear is see-through: each arm and leg is a 2-pixel stick
down the middle of its box, the trunk a shoulder plank, two body sticks and a hip plank, and the head is left empty (a
stand's helmet sits on nothing). The overlay layers are all clear. The wood is our own oak-brown, painted here.
"""
import os
import random

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "src", "main", "resources", "assets", "jaymospowers", "textures", "entity", "within_stand.png")

# the wood: light grain, mid, dark grain, and the end grain on the stick ends
WOOD = [(176, 140, 86), (160, 126, 76), (141, 109, 64), (122, 92, 53)]
END = (110, 82, 47)


def wood(rng, x, y):
    """A wood pixel: grain runs down the stick, so the shade follows the column more than the row."""
    shade = x % 2 + (1 if rng.random() < 0.3 else 0) + (1 if y % 5 == 0 and rng.random() < 0.5 else 0)
    return WOOD[min(3, shade)] + (255,)


def fill(img, rng, x0, y0, w, h, end=False):
    for x in range(x0, x0 + w):
        for y in range(y0, y0 + h):
            img.putpixel((x, y), END + (255,) if end else wood(rng, x, y))


def box_faces(u, v, w, h, d):
    """The faces of a box at (u, v) in the skin, w wide, h tall, d deep: top, bottom, right, front, left, back."""
    return {
        "top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d),
        "right": (u, v + d, d, h), "front": (u + d, v + d, w, h),
        "left": (u + d + w, v + d, d, h), "back": (u + d + w + d, v + d, w, h),
    }


def stick(img, rng, u, v, w=4, h=12, d=4):
    """A limb box drawn as a 2-pixel stick down its middle, end grain on its ends."""
    faces = box_faces(u, v, w, h, d)
    for name in ("right", "front", "left", "back"):
        x, y, fw, fh = faces[name]
        fill(img, rng, x + fw // 2 - 1, y, 2, fh)
    for name in ("top", "bottom"):
        x, y, fw, fh = faces[name]
        fill(img, rng, x + fw // 2 - 1, y + fh // 2 - 1, 2, 2, end=True)


def trunk(img, rng):
    """The body box (8 wide, 12 tall, 4 deep): a shoulder plank on top, two body sticks, a hip plank at the bottom."""
    faces = box_faces(16, 16, 8, 12, 4)
    for name in ("front", "back"):
        x, y, fw, fh = faces[name]
        fill(img, rng, x, y, fw, 3)                 # shoulder plank
        fill(img, rng, x + 1, y + 3, 2, 7)          # the body sticks
        fill(img, rng, x + fw - 3, y + 3, 2, 7)
        fill(img, rng, x + 1, y + 10, fw - 2, 2)    # hip plank
    for name in ("right", "left"):
        x, y, fw, fh = faces[name]
        fill(img, rng, x, y, fw, 3)
        fill(img, rng, x + 1, y + 3, 2, 7)
        fill(img, rng, x + 1, y + 10, 2, 2)
    x, y, fw, fh = faces["top"]
    fill(img, rng, x, y, fw, fh, end=True)
    x, y, fw, fh = faces["bottom"]
    fill(img, rng, x + 1, y + 1, fw - 2, 2, end=True)


def main():
    rng = random.Random(17)
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    trunk(img, rng)
    stick(img, rng, 40, 16)   # right arm
    stick(img, rng, 32, 48)   # left arm
    stick(img, rng, 0, 16)    # right leg
    stick(img, rng, 16, 48)   # left leg
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    img.save(OUT)
    print("wrote", os.path.relpath(OUT, ROOT))


if __name__ == "__main__":
    main()

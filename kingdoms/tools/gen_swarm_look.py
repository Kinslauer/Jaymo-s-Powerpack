"""The Swarm heritage's look (Andy's nanite pick B6): a faint seam light under the skin while their nanites are at work.
Same layout as tools/gen_race_looks.py (overlays on the 64x64 player skin layout). The skin layer is left empty: a Swarm
passes for human, so nothing shows until the glow layer lights (HeritageLooks.mood, only while a power is in use).

  swarm_skin.png   empty
  swarm_glow.png   amethyst seams: rings round the forearms and upper arms, a line down each arm's outer side, a seam
                   down the chest from the collarbones, and a thin line under each cheekbone

Everything is our own. Run from the kingdoms folder:  python -I tools/gen_swarm_look.py
"""
import os
from PIL import Image

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "jaymoskingdoms",
                   "textures", "entity", "heritage")

ARMS = ((40, 56, 20), (32, 48, 52))
BRIGHT, DIM = (214, 168, 255, 255), (156, 96, 230, 255)


def blank():
    return Image.new("RGBA", (64, 64), (0, 0, 0, 0))


def put(img, x, y, c):
    if 0 <= x < 64 and 0 <= y < 64:
        img.putpixel((x, y), c)


glow = blank()
for x0, x1, y0 in ARMS:
    for r in range(12):  # rows up from the hand
        y = y0 + 11 - r
        for col in range(x1 - x0):
            if r in (2, 8):
                put(glow, x0 + col, y, BRIGHT if col % 4 == 1 else DIM)
            elif col == 1 and 2 < r < 8 or col == 9 and r > 8:
                put(glow, x0 + col, y, DIM)
# the chest: a seam from each collarbone meeting in the middle, then down
for i in range(4):
    put(glow, 20 + i, 20 + i // 2, DIM)
    put(glow, 27 - i, 20 + i // 2, DIM)
for y in range(22, 31):
    put(glow, 23 + (y % 2), y, BRIGHT if y % 3 == 0 else DIM)
# under each cheekbone (the head's front face)
for x, y in ((8, 13), (9, 14), (15, 13), (14, 14)):
    put(glow, x, y, DIM)

blank().save(os.path.join(OUT, "swarm_skin.png"))
glow.save(os.path.join(OUT, "swarm_glow.png"))

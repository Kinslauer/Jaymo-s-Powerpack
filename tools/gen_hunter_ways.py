#!/usr/bin/env python3
"""Draws the Hunter's four bar icons (16x16, hand-placed pixel grids, placeholder art in the gen_hunter_signs.py style:
no black outline, the outline is the darkest shade of each colour, light from the top-left, no half-transparent pixels).

Output: kingdoms/src/main/resources/assets/jaymoskingdoms/textures/spell/hunt_<name>.png
"""
import os
from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), "..", "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms",
                   "textures", "spell")

# lunge: a blade thrust to the upper right, three speed streaks behind it
LUNGE = ("a#3d4452 b#8a93a6 c#c9d1de d#f4f8ff e#5a3c22 f#9a6a3a g#6f8fb8", [
    "................",
    "............aa..",
    "...........abda.",
    "..........abdca.",
    ".........abdca..",
    "........abdca...",
    ".......abdca....",
    "......abdca.....",
    "..g..abdca......",
    ".g..aabca.......",
    "g..aefaa........",
    "..g.aefa........",
    ".g.aef.a........",
    "g..aea..........",
    "..aa............",
    "................",
])

# overhead: a blade pointing down, raised in a gold arc
OVERHEAD = ("a#3d4452 b#8a93a6 c#c9d1de d#f4f8ff e#5a3c22 f#9a6a3a g#c9a43a h#f2d878", [
    "......aaaa......",
    "......aefa......",
    "....aaaefaaa....",
    "...gaeeffffa....",
    "..g.aaabcaaa.g..",
    ".h....abca....h.",
    ".h....abda....h.",
    "g.....abda.....g",
    "g.....abda.....g",
    "......abda......",
    "......abda......",
    "......abca......",
    "......abca......",
    ".......aba......",
    ".......aa.......",
    "................",
])

# spin: a ring of cuts round a point, the blade's edge pale
SPIN = ("a#3d4452 b#8a93a6 c#c9d1de d#f4f8ff", [
    "................",
    ".....aaaaaa.....",
    "...aabccccdaa...",
    "..abcaa..aaddba.",
    ".abca......a.da.",
    ".aca.........ba.",
    "abca..........a.",
    "aca....aa.......",
    "aca....aa....aca",
    ".............aca",
    ".a..........acba",
    ".ab.........aca.",
    ".ad.a......acba.",
    ".abddaa..aacba..",
    "...aadccccbaa...",
    ".....aaaaaa.....",
])

# trance: an amber eye, wide, with a hot heart
TRANCE = ("a#6a3a0e b#b8641a c#f0a030 d#ffd878 e#2a1606", [
    "................",
    "................",
    "................",
    ".....aaaaaa.....",
    "...aabbbbbbaa...",
    "..abbccccccbba..",
    ".abccddeeddccba.",
    "abccddeeeeddccba",
    "abccddeeeeddccba",
    ".abccddeeddccba.",
    "..abbccccccbba..",
    "...aabbbbbbaa...",
    ".....aaaaaa.....",
    "................",
    "................",
    "................",
])

ICONS = {"lunge": LUNGE, "overhead": OVERHEAD, "spin": SPIN, "trance": TRANCE}


def draw(name, spec):
    pal_text, rows = spec
    pal = {}
    for item in pal_text.split():
        pal[item[0]] = tuple(int(item[2 + i * 2:4 + i * 2], 16) for i in range(3)) + (255,)
    assert len(rows) == 16, name
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        assert len(row) == 16, (name, y, row)
        for x, ch in enumerate(row):
            if ch != ".":
                img.putpixel((x, y), pal[ch])
    return img


def main():
    os.makedirs(OUT, exist_ok=True)
    for name, spec in ICONS.items():
        draw(name, spec).save(os.path.join(OUT, "hunt_" + name + ".png"))


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Draws the five Hunter's sign icons (16x16, hand-placed pixel grids, Vanilla-Style rules: no black outline, the outline
is the darkest shade of each colour, light from the top-left, five to eighteen colours, no half-transparent pixels).

Output: kingdoms/src/main/resources/assets/jaymoskingdoms/textures/gui/sign/<name>.png
"""
import os
from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), "..", "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms",
                   "textures", "gui", "sign")

# shove: three streaks of wind, each curling over at its end
SHOVE = ("a#3a5f86 b#6fa3d4 c#bfe0f5 d#f2faff", [
    "................",
    "................",
    "...aaaaaa.......",
    "..abccccbaa.....",
    ".abcddddcbba....",
    ".abbbbbbbcbba...",
    "..aaaaaaabcba...",
    ".........abba...",
    "..aaaaaaaaaa....",
    ".abccccccccba...",
    "abcddddddcbba...",
    "abbbbbbbbbba....",
    ".aaaaaaaaaa.....",
    "....aaaaaa......",
    "...abccba.......",
    "....aaaa........",
])

# flame: a teardrop of fire, hot heart
FLAME = ("a#7a1f0e b#d4491a c#f28a1f d#f8c93a e#fff2b0", [
    "................",
    ".......aa.......",
    "......abba......",
    "......abba......",
    ".....abbcba.....",
    ".....abccba.....",
    "....abbccbba....",
    "...abbccdcbba...",
    "...abccddcbba...",
    "..abccddddcbba..",
    "..abccddeddcba..",
    "..abccdeeedcba..",
    "..abccddeddcba..",
    "...abccddddcba..",
    "....abbccccba...",
    ".....aabbbaa....",
])

# ward: a small kite shield, gold rim, pale face, a mark on it
WARD = ("a#7a5a1a b#c9a43a c#ecd27a d#fff0b8 e#8fa8c8 f#c8dcf0", [
    "................",
    "..aaaaaaaaaaaa..",
    ".abddddddddddba.",
    ".abceeeeeeeecba.",
    ".abceffffffecba.",
    ".abceffeeffecba.",
    ".abceffeeffecba.",
    ".abceffffffecba.",
    ".abceeeeeeeecba.",
    "..abceeeeeecba..",
    "..abbceeeecbba..",
    "...abbceecbba...",
    "....abbccbba....",
    ".....abbbba.....",
    "......aaaa......",
    "................",
])

# glyph: a ring of marks on the ground with a cross-hatched knot in it
GLYPH = ("a#2f5a24 b#5a9a3e c#8ed05f d#cdf29a", [
    "................",
    "................",
    "....aaaaaaaa....",
    "..aabbbbbbbbaa..",
    ".abbccccccccbba.",
    ".abcc..dd..ccba.",
    "abcc..dccd..ccba",
    "abc..dcddcd..cba",
    "abc..dcddcd..cba",
    "abcc..dccd..ccba",
    ".abcc..dd..ccba.",
    ".abbccccccccbba.",
    "..aabbbbbbbbaa..",
    "....aaaaaaaa....",
    "................",
    "................",
])

# charm: a feather on a knotted cord (a calming charm)
CHARM = ("a#3c6a3a b#6aa55a c#9fd89a d#d6f3c8 e#7a5a34 f#b0885a", [
    "................",
    "..........aa....",
    ".........abca...",
    "........abcdca..",
    ".......abcdcba..",
    "......abcdcba...",
    ".....abcdcbba...",
    "....abcdcba.....",
    "...abcdcba......",
    "..abccbba.......",
    "..abbbaa........",
    ".eefa...........",
    "ef..fa..........",
    "e....fa.........",
    "ef..fa..........",
    ".eef............",
])

ICONS = {"shove": SHOVE, "flame": FLAME, "ward": WARD, "glyph": GLYPH, "charm": CHARM}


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
        draw(name, spec).save(os.path.join(OUT, name + ".png"))


if __name__ == "__main__":
    main()

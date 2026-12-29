"""Draws the Farwatch's own clothes from the 'outfit' of each in data/jaymoskingdoms/farwatch_looks.json, just as
gen_wayfarer_looks.py draws the wayfarers' (the same outfits, ramps and rules), with the star-iron pin all of them wear over
the heart.

Run from the kingdoms project root: python3 tools/gen_farwatch_looks.py
"""
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_wayfarer_looks as wayfarers  # noqa: E402

LOOKS = "src/main/resources/data/jaymoskingdoms/farwatch_looks.json"
OUT = "src/main/resources/assets/jaymoskingdoms/skins/clothing/farwatch/{}.png"
# the pin: a four-pointed star of star iron
PIN = ((5, 1, "#ba92e8"), (4, 2, "#7a52ac"), (5, 2, "#eedcff"), (6, 2, "#7a52ac"), (5, 3, "#7a52ac"))


def main():
    with open(LOOKS, encoding="utf-8") as f:
        looks = json.load(f)
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    x0, y0, _, _ = wayfarers.PARTS["body"]["front"]
    for who, look in looks.items():
        if who.startswith("_"):
            continue
        img = wayfarers.draw(look["outfit"])
        for x, y, colour in PIN if look["outfit"].get("pin", True) else ():
            img.putpixel((x0 + x, y0 + y), wayfarers.rgb(colour) + (255,))
        img.save(OUT.format(who))
        print("drew", who)


if __name__ == "__main__":
    main()

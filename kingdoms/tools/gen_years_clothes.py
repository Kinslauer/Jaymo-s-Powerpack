"""Draws what the people of the Tinkerer's city wear (Powers' past.TinkererYears), with gen_wayfarer_looks.py's outfits: pale, plain,
well cut cloth with one bright edge to it.

Run from the kingdoms project root: python3 tools/gen_years_clothes.py
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_wayfarer_looks as wayfarers  # noqa: E402

OUT = "src/main/resources/assets/jaymoskingdoms/skins/clothing/years/{}.png"


def outfit(shirt, kind, colour, trim, legs, boots, belt):
    return {"shirt": shirt, "sleeves": "long", "over": {"kind": kind, "colour": colour, "trim": trim}, "belt": belt,
            "legs": {"kind": "breeches", "colour": legs}, "boots": boots, "boot_height": 2}


OUTFITS = [
    outfit("#f2f2ee", "coat", "#e4e8ea", "#4fc3d9", "#5a6670", "#d8dcde", "#4fc3d9"),
    outfit("#dfe9ec", "jacket", "#7fb8c9", "#f5f7f7", "#e6e8e8", "#8c979c", "#f0f0ea"),
    outfit("#f7f3ea", "tunic", "#f0c8b4", "#d9745a", "#8a7f86", "#f0eae2", "#d9745a"),
    outfit("#e9ede4", "vest", "#9fc79a", "#f5f7f0", "#6f7a70", "#dfe4dc", "#5e8c62"),
    outfit("#eceaf2", "robe", "#b9aede", "#f4f0ff", "#cfcadd", "#a49ac4", "#6d5fa8"),
    outfit("#f5f0dc", "doublet", "#f1d679", "#ffffff", "#7a7468", "#efe6cc", "#b98f2e"),
]


def main():
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    for i, one in enumerate(OUTFITS):
        wayfarers.draw(one).save(OUT.format(i))
        print("drew", i)


if __name__ == "__main__":
    main()

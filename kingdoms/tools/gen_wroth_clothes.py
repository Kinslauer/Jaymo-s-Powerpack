"""Draws what the people of the Wroth wear (four for a hold's crew, two for its ruler), with gen_wayfarer_looks.py's own
outfits, ramps and rules: black and rust, patched and scorched, a ruler's trimmed with bone.

Run from the kingdoms project root: python3 tools/gen_wroth_clothes.py
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_wayfarer_looks as wayfarers  # noqa: E402

OUT = "src/main/resources/assets/jaymoskingdoms/skins/clothing/wroth/{}.png"
COAL, RUST, ASH, BONE, BLOOD, HIDE = "#26232a", "#6e2f22", "#5a5452", "#d8cdb4", "#7c1f22", "#453329"
OUTFITS = {
    "crew_0": {"shirt": ASH, "sleeves": "rolled", "over": {"kind": "jerkin", "colour": COAL, "trim": RUST}, "belt": "#1a1618",
               "legs": {"kind": "breeches", "colour": HIDE}, "boots": "#1a1618", "boot_height": 4, "pattern": "soot_cuffs"},
    "crew_1": {"shirt": COAL, "sleeves": "long", "over": {"kind": "gambeson", "colour": RUST, "trim": "#1a1618"}, "belt": HIDE,
               "legs": {"kind": "hose", "colour": COAL}, "boots": HIDE, "boot_height": 5, "bracers": ASH},
    "crew_2": {"shirt": BLOOD, "sleeves": "rolled", "over": {"kind": "jerkin", "colour": HIDE, "trim": ASH}, "belt": "#1a1618",
               "legs": {"kind": "breeches", "colour": COAL}, "boots": "#1a1618", "boot_height": 4, "strap": "#1a1618"},
    "crew_3": {"shirt": COAL, "sleeves": "long", "over": {"kind": "coat", "colour": ASH, "trim": BLOOD}, "belt": "#1a1618",
               "legs": {"kind": "breeches", "colour": "#2c2526"}, "boots": "#1a1618", "boot_height": 4, "pattern": "soot_cuffs"},
    "ruler_0": {"shirt": "#1a1618", "sleeves": "long", "over": {"kind": "coat", "colour": COAL, "trim": BONE}, "belt": BONE,
                "legs": {"kind": "breeches", "colour": "#1a1618"}, "boots": "#1a1618", "boot_height": 6, "bracers": BONE},
    "ruler_1": {"shirt": COAL, "sleeves": "long", "over": {"kind": "gambeson", "colour": BLOOD, "trim": BONE}, "belt": "#1a1618",
                "legs": {"kind": "hose", "colour": "#1a1618"}, "boots": COAL, "boot_height": 6, "bracers": "#1a1618", "strap": BONE},
}


def main():
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    for name, outfit in OUTFITS.items():
        wayfarers.draw(outfit).save(OUT.format(name))


if __name__ == "__main__":
    main()

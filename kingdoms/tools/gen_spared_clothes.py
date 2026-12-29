"""Draws what the people of the Spared wear, with gen_wayfarer_looks.py's own outfits, ramps and rules: east of the line slate and
brass, buttoned up and all alike; west of it moss and undyed linen, mended, no two alike; and the foundry's hands in leather and soot.

Run from the kingdoms project root: python3 tools/gen_spared_clothes.py
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_wayfarer_looks as wayfarers  # noqa: E402

OUT = "src/main/resources/assets/jaymoskingdoms/skins/clothing/spared/{}.png"
SLATE, IRON, BRASS, CHALK, INK = "#4d5866", "#363c47", "#b08d45", "#cfd0c8", "#23262e"
MOSS, LINEN, BARK, FERN, CLAY = "#5c6b3f", "#cbbf9f", "#5a4430", "#7f8f56", "#9a6040"
SOOT, HIDE = "#2b2828", "#6b4b30"


def suit(shirt, over, colour, trim, legs, belt=INK, boots=INK, height=4, **more):
    return {"shirt": shirt, "sleeves": more.pop("sleeves", "long"), "over": {"kind": over, "colour": colour, "trim": trim}, "belt": belt,
            "legs": {"kind": more.pop("leg", "breeches"), "colour": legs}, "boots": boots, "boot_height": height, **more}


OUTFITS = {
    "east_0": suit(CHALK, "coat", SLATE, BRASS, IRON),
    "east_1": suit(CHALK, "jerkin", SLATE, IRON, IRON, belt=BRASS),
    "east_2": suit(SLATE, "coat", IRON, CHALK, SLATE),
    "east_3": suit(CHALK, "gambeson", IRON, BRASS, SLATE, leg="hose"),
    "guard_0": suit(IRON, "gambeson", SLATE, BRASS, INK, height=6, bracers=INK),
    "guard_1": suit(INK, "gambeson", IRON, BRASS, SLATE, height=6, bracers=BRASS, strap=INK),
    "clerk": suit(CHALK, "coat", INK, BRASS, IRON, belt=BRASS),
    "seer": suit(CHALK, "coat", CHALK, SLATE, SLATE, belt=SLATE),
    "lord": suit(INK, "coat", IRON, BRASS, INK, belt=BRASS, height=6, bracers=BRASS),
    "west_0": suit(LINEN, "jerkin", MOSS, BARK, BARK, belt=BARK, boots=BARK, sleeves="rolled"),
    "west_1": suit(FERN, "jerkin", BARK, LINEN, MOSS, belt=LINEN, boots=BARK, sleeves="rolled"),
    "west_2": suit(LINEN, "gambeson", CLAY, LINEN, BARK, belt=BARK, boots=BARK),
    "west_3": suit(CLAY, "coat", FERN, BARK, BARK, belt=BARK, boots=BARK),
    "hunter_0": suit(MOSS, "gambeson", BARK, CLAY, MOSS, belt=INK, boots=BARK, height=6, bracers=BARK, strap=CLAY),
    "hunter_1": suit(BARK, "jerkin", MOSS, CLAY, BARK, belt=INK, boots=BARK, height=6, bracers=CLAY),
    "boss": suit(CHALK, "coat", SOOT, BRASS, IRON, belt=HIDE, boots=INK, height=5, bracers=HIDE, strap=HIDE),
    "robber_0": suit(SOOT, "gambeson", CLAY, INK, SLATE, belt=BRASS, boots=INK, height=6, bracers=HIDE, strap=INK),
    "robber_1": suit(CLAY, "jerkin", INK, HIDE, HIDE, belt=HIDE, boots=INK, height=5, bracers=INK),
    "head": suit(LINEN, "coat", MOSS, LINEN, BARK, belt=CLAY, boots=BARK, height=5),
    "hand_0": suit(SOOT, "jerkin", HIDE, SOOT, SOOT, belt=SOOT, boots=SOOT, sleeves="rolled", pattern="soot_cuffs"),
    "hand_1": suit(CHALK, "jerkin", SOOT, HIDE, HIDE, belt=HIDE, boots=SOOT, sleeves="rolled", pattern="soot_cuffs"),
}


def main():
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    for name, outfit in OUTFITS.items():
        wayfarers.draw(outfit).save(OUT.format(name))


if __name__ == "__main__":
    main()

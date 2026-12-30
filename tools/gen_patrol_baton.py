"""The Farwatch Patrol's baton (power/zfighter/PatrolBaton): a dark rod with a bound grip and a star-iron head with the light in it, painted as a pixel grid
to docs/Vanilla-Style.md (16x16, no black outline, light from the top-left), with its model and item.
Run from the repository root: python3 tools/gen_patrol_baton.py
"""
import json
import os

from PIL import Image

ASSETS = "src/main/resources/assets/jaymospowers"

INK = {
    # the rod, the grip's leather, silver fittings, and the violet light
    "a": (24, 22, 32), "b": (42, 39, 54), "c": (66, 62, 82), "d": (98, 92, 118),
    "l": (58, 36, 32), "m": (92, 60, 48), "n": (126, 84, 64),
    "s": (92, 90, 106), "t": (152, 150, 166), "u": (214, 212, 222),
    "v": (74, 42, 120), "w": (130, 88, 200), "x": (190, 150, 240), "y": (244, 232, 255),
}

BATON = """
.............wv.
............wyxv
...........wxyxv
..........utxxv.
.........dctvv..
........dcbts...
.......dcba.....
......dcba......
.....utba.......
....utsa........
...nmts.........
..nmlls.........
..mnml..........
.tslml..........
.usll...........
..s.............
"""


def main():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    rows = BATON.strip("\n").split("\n")
    assert len(rows) == 16 and all(len(row) == 16 for row in rows)
    for y, row in enumerate(rows):
        for x, ink in enumerate(row):
            if ink != ".":
                img.putpixel((x, y), INK[ink] + (255,))
    img.save(os.path.join(ASSETS, "textures", "item", "patrol_baton.png"))
    for folder, body in (("models/item", {"parent": "minecraft:item/handheld", "textures": {"layer0": "jaymospowers:item/patrol_baton"}}),
                         ("items", {"model": {"type": "minecraft:model", "model": "jaymospowers:item/patrol_baton"}})):
        with open(os.path.join(ASSETS, *folder.split("/"), "patrol_baton.json"), "w", encoding="utf-8", newline="\n") as f:
            json.dump(body, f, indent=2)
            f.write("\n")


if __name__ == "__main__":
    main()

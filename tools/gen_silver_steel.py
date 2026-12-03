"""Writes the Tinkering assets of silver steel (Hunter's Road, patch 8, "T-E2"), after tools/gen_star_metals.py:

* every iron part and tool layer palette-swapped (cool pale blue-steel, silver's brightness), its models, and a case beside
  iron's in each item definition;
* its molten metal (block frames and the smeltery gauge);
* the hot ingot's case.

The ingot's and nugget's own art (textures/item/tinkering/silver_steel_*.png and their items and models) is the models patch's,
and is left as it is. Run after tools/gen_star_metals.py:

    python3 -I tools/gen_silver_steel.py

Safe to run again (every file is overwritten, every edit is idempotent).
"""
import json
import os
import sys

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import gen_star_metals as gsm  # noqa: E402

METAL = "silver_steel"
# iron's shading kept, its colour swapped: (hue in shadow, hue in light, saturation in shadow, in light, brightness scale)
gsm.METALS[METAL] = (0.59, 0.57, 0.24, 0.08, 1.12)
# molten look: (hue, hue gain with brightness, saturation, saturation loss with brightness, base brightness, gain)
gsm.MOLTEN[METAL] = (0.58, 0.0, 0.30, 0.20, 0.50, 0.50)


def molten():
    block_dir = os.path.join(gsm.ASSETS, "textures", "block", "tinkering")
    src = os.path.join(block_dir, "molten", "iron.png")
    hot = gsm.molten(Image.open(src), METAL)
    hot.save(os.path.join(block_dir, "molten", METAL + ".png"))
    with open(src + ".mcmeta") as f:
        meta = f.read()
    with open(os.path.join(block_dir, "molten", METAL + ".png.mcmeta"), "w", encoding="utf-8", newline="\n") as f:
        f.write(meta)
    gui = os.path.join(gsm.ASSETS, "textures", "gui", "tinkering", "molten")
    os.makedirs(gui, exist_ok=True)
    hot.crop((0, 0, 16, 16)).save(os.path.join(gui, METAL + ".png"))


def hot_ingot():
    path = os.path.join(gsm.ASSETS, "items", "hot_ingot.json")
    definition = json.load(open(path))
    cases = definition["model"]["cases"]
    if not any(c["when"] == METAL for c in cases):
        bog = next(c for c in cases if c["when"] == "bog_iron")
        cases.append({"when": METAL, "model": json.loads(json.dumps(bog["model"]).replace("bog_iron_ingot", METAL + "_ingot"))})
        gsm.write(path, definition)


def main():
    gsm.tinker_material(METAL)
    molten()
    hot_ingot()


if __name__ == "__main__":
    main()

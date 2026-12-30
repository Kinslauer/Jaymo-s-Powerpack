"""The kindling bundle (com.jaymospowers.ground.Kindling): its 16x16 item art in the vanilla stick's colours (split sticks
with curled shavings, bound in plant string), its models, the recipe of two sticks side by side, and the campfire recipe
that makes a torch of a stick. Our own art. Run from the repo root: python -I tools/gen_kindling.py"""
import json
import os

from PIL import Image

ROOT = os.path.join("src", "main", "resources")
ASSETS = os.path.join(ROOT, "assets", "jaymospowers")
DATA = os.path.join(ROOT, "data", "jaymospowers")

PALETTE = {
    ".": (0, 0, 0, 0),
    "k": (40, 30, 11, 255),     # the stick's outline
    "d": (73, 54, 21, 255),
    "m": (104, 78, 30, 255),
    "l": (137, 103, 39, 255),
    "w": (196, 160, 96, 255),   # split wood
    "p": (226, 198, 138, 255),  # a fresh shaving
    "s": (142, 175, 84, 255),   # plant string
    "t": (81, 106, 53, 255),
}

BUNDLE = [
    "................",
    "..........kk.kk.",
    ".......kkklmkwk.",
    "......kwpklmkmk.",
    "......kpklmkwdk.",
    ".....kpklmkwmk..",
    "....pkktsskmdk..",
    "...pwk.kttsskk..",
    "..pk.klmktttsk..",
    "...kklmkwmkkk...",
    "..klmkkwmdk.p...",
    ".klmkkwmdk.kpp..",
    ".kmkkwmdk..kwpk.",
    ".kkkwmdk....kk..",
    "..kwmdk.........",
    "..kkkk..........",
]


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


def main():
    img = Image.new("RGBA", (16, 16))
    for y, row in enumerate(BUNDLE):
        assert len(row) == 16, (y, row)
        for x, ch in enumerate(row):
            img.putpixel((x, y), PALETTE[ch])
    path = os.path.join(ASSETS, "textures", "item", "ground", "kindling.png")
    img.save(path)
    write(os.path.join(ASSETS, "models", "item", "ground", "kindling.json"),
          {"parent": "minecraft:item/generated", "textures": {"layer0": "jaymospowers:item/ground/kindling"}})
    write(os.path.join(ASSETS, "items", "kindling.json"),
          {"model": {"type": "minecraft:model", "model": "jaymospowers:item/ground/kindling"}})
    write(os.path.join(DATA, "recipe", "ground", "kindling.json"),
          {"type": "minecraft:crafting_shaped", "category": "misc", "pattern": ["SS"], "key": {"S": "minecraft:stick"},
           "result": {"id": "jaymospowers:kindling"}})
    # (as long as a stick dropped in a fire takes: Kindling.TORCH_TICKS)
    write(os.path.join(DATA, "recipe", "ground", "torch_from_stick_over_a_fire.json"),
          {"type": "minecraft:campfire_cooking", "category": "misc", "cookingtime": 600, "experience": 0.0,
           "ingredient": "minecraft:stick", "result": {"id": "minecraft:torch"}})


if __name__ == "__main__":
    main()

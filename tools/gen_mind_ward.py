"""Draws and writes the shut eye (src/main/java/com/jaymospowers/baubles/MindWard.java): its 16x16 art in the pack's palette, its
item model and item definition, its crafting recipe and its lang part. Run it from the root:

    python -I tools/gen_mind_ward.py
"""
import json
import os

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "src", "main", "resources")
ASSETS = os.path.join(RES, "assets", "jaymospowers")
DATA = os.path.join(RES, "data", "jaymospowers")


def rgb(h):
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


# a closed eyelid in silver on a loop of string: shine, silver, shade, the lid's line, its lashes
INK = {
    "s": rgb("d8d2c0"), "t": rgb("a89f88"),
    "w": rgb("f4f7ff"), "l": rgb("c9d3e6"), "m": rgb("93a0ba"), "d": rgb("5d6880"),
    "k": rgb("272c3a"), "a": rgb("a678f1"),
}
ART = [
    ".....kkkkkk.....",
    "....kssssttk....",
    "....ksk..ktk....",
    "....ksk..ktk....",
    ".....ksk.tk.....",
    "....kkkaakkk....",
    "..kkwwlaallmkk..",
    ".kwwlllllllmmdk.",
    "kwllllllllllmmdk",
    "kwdllllllllllddk",
    ".kldddllllddddk.",
    "..kkmmddddmdkk..",
    ".k..kkkkkkkk..k.",
    "...k..k..k..k...",
    "..k...k..k...k..",
    "................",
]


def charm():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(ART):
        assert len(row) == 16, row
        for x, c in enumerate(row):
            if c != ".":
                img.putpixel((x, y), INK[c])
    return img


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(json.dumps(data, indent=2, ensure_ascii=False) + "\n")


def main():
    charm().save(os.path.join(ASSETS, "textures", "item", "bauble", "shut_eye.png"))
    write(os.path.join(ASSETS, "models", "item", "shut_eye.json"),
          {"parent": "minecraft:item/generated", "textures": {"layer0": "jaymospowers:item/bauble/shut_eye"}})
    write(os.path.join(ASSETS, "items", "shut_eye.json"), {"model": {"type": "minecraft:model", "model": "jaymospowers:item/shut_eye"}})
    write(os.path.join(DATA, "recipe", "baubles", "shut_eye.json"), {
        "type": "minecraft:crafting_shaped",
        "category": "equipment",
        "key": {"S": "minecraft:string", "C": "minecraft:copper_ingot", "E": "minecraft:spider_eye", "A": "minecraft:amethyst_shard"},
        "pattern": [" S ", "CEC", " A "],
        "result": {"id": "jaymospowers:shut_eye", "count": 1},
    })
    write(os.path.join(ASSETS, "lang", "parts", "mind_ward.json"), {
        "item.jaymospowers.shut_eye": "The Shut Eye",
        "tooltip.jaymospowers.shut_eye": "Worn, nobody can get into your head",
        "jei.jaymospowers.shut_eye": "Worn in the charm slot, it keeps other minds out of yours. Cortex can't read you or fill your eyes with "
            "visions, a mage's sight passes over you, and no charm, command or harpy's song takes hold. A shove is still a shove. Take it off "
            "to let somebody in. Craft it with a spider eye, two copper ingots, string and an amethyst shard.",
    })


if __name__ == "__main__":
    main()

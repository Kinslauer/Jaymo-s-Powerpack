#!/usr/bin/env python3
"""Draws the Wroth's mist net and monster jerky, and writes their models, loot and recipe. Run from the repo's root."""
import json, os, random
from PIL import Image

A, D = "src/main/resources/assets/jaymospowers/", "src/main/resources/data/jaymospowers/"


def save(path, what):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    if isinstance(what, Image.Image):
        what.save(path)
    else:
        with open(path, "w") as f:
            f.write(json.dumps(what, indent=2) + "\n")


def net():
    """Loose weave, a few tears, darker where it's wet at the hem."""
    rnd, img = random.Random(7), Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            warp, weft = x % 2 == 0, y % 2 == (x // 3) % 2
            if not (warp or weft):
                continue
            base = (196, 188, 170) if warp else (178, 169, 150)
            wet = max(0, y - 9) * 6
            n = rnd.randint(-9, 9)
            img.putpixel((x, y), tuple(max(0, c - wet + n) for c in base) + (255,))
    for x, y, w, h in ((3, 4, 2, 3), (10, 8, 3, 2), (12, 2, 1, 2), (6, 12, 2, 2)):
        for i in range(w):
            for j in range(h):
                img.putpixel((x + i, y + j), (0, 0, 0, 0))
    for x in range(16):
        img.putpixel((x, 0), (120, 104, 82, 255))
    return img


def jerky():
    """A bent strip of dark meat with a pale hair or two still on it, and a joint of leg."""
    img = Image.new("RGBA", (16, 16))
    rows = {3: (9, 12), 4: (8, 13), 5: (7, 13), 6: (6, 12), 7: (5, 11), 8: (4, 10), 9: (4, 9), 10: (3, 8), 11: (3, 7), 12: (4, 6)}
    pal = [(58, 28, 24), (84, 40, 32), (108, 54, 40), (134, 74, 52)]
    rnd = random.Random(3)
    for y, (a, b) in rows.items():
        for x in range(a, b + 1):
            edge = x in (a, b) or y in (3, 12)
            c = pal[0] if edge else pal[1 + (x + y * 2 + rnd.randint(0, 1)) % 3]
            img.putpixel((x, y), c + (255,))
    for x, y in ((12, 2), (13, 3), (2, 10), (3, 9), (9, 4), (6, 8)):
        img.putpixel((x, y), (168, 158, 132, 255))
    return img


def main():
    save(A + "textures/block/mist_net.png", net())
    save(A + "textures/item/monster_jerky.png", jerky())
    parts = ("cap", "cap_alt", "post", "post_ends", "side", "side_alt")
    for part in parts:
        save(A + f"models/block/mist_net_{part}.json", {"parent": f"minecraft:block/template_bars_{part}",
             "textures": {k: "jaymospowers:block/mist_net" for k in ("bars", "edge", "particle")}})
    model = lambda part, y=0: {"model": f"jaymospowers:block/mist_net_{part}", **({"y": y} if y else {})}
    only = lambda side: {s: str(s == side).lower() for s in ("north", "east", "south", "west")}
    save(A + "blockstates/mist_net.json", {"multipart": [
        {"apply": model("post_ends")}, {"apply": model("post"), "when": only("")},
        {"apply": model("cap"), "when": only("north")}, {"apply": model("cap", 90), "when": only("east")},
        {"apply": model("cap_alt"), "when": only("south")}, {"apply": model("cap_alt", 90), "when": only("west")},
        {"apply": model("side"), "when": {"north": "true"}}, {"apply": model("side", 90), "when": {"east": "true"}},
        {"apply": model("side_alt"), "when": {"south": "true"}}, {"apply": model("side_alt", 90), "when": {"west": "true"}}]})
    for name, layer in (("mist_net", "block/mist_net"), ("monster_jerky", "item/monster_jerky")):
        save(A + f"models/item/{name}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"jaymospowers:{layer}"}})
        save(A + f"items/{name}.json", {"model": {"type": "minecraft:model", "model": f"jaymospowers:item/{name}"}})
    save(D + "loot_table/blocks/mist_net.json", {"type": "minecraft:block", "pools": [{"condition": {"type": "minecraft:survives_explosion"},
         "entries": [{"type": "minecraft:item", "name": "jaymospowers:mist_net"}], "rolls": 1}], "random_sequence": "jaymospowers:blocks/mist_net"})
    save(D + "recipe/mist_net.json", {"type": "minecraft:crafting_shaped", "category": "misc", "pattern": ["SSS", "TTT", "TTT"],
         "key": {"S": "minecraft:stick", "T": "minecraft:string"}, "result": {"count": 6, "id": "jaymospowers:mist_net"}})


if __name__ == "__main__":
    main()

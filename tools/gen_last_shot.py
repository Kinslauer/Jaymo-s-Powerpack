"""Draws and writes the last shot (src/main/java/com/jaymospowers/gear/LastShot.java): its 16x16 art, its item files, recipe and
lang part. Run it from the root:

    python -I tools/gen_last_shot.py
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


# a thumb-long barrel lying corner to corner: dark bore, iron tube, two brass bands, a copper cap and a wire ring to pull
INK = {"k": rgb("1c1c22"), "a": rgb("d6dae0"), "b": rgb("9aa0ab"), "c": rgb("666c78"), "y": rgb("f0c878"), "z": rgb("a87434"),
       "p": rgb("e08a5a"), "q": rgb("9a4f2e"), "w": rgb("c9ccd4")}
ART = [
    "................",
    "..........kkk...",
    ".........kabck..",
    "........kabkkc..",
    ".......kabbkkk..",
    "......kyabbck...",
    ".....kyzzbck....",
    "....kabzzck.....",
    "...kabbbck......",
    "..kyabbck.......",
    "..kpyzck........",
    "..kpqzk.........",
    ".wwkqk..........",
    "w..wk...........",
    "w..w............",
    ".ww.............",
]


def art():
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
    art().save(os.path.join(ASSETS, "textures", "item", "last_shot.png"))
    write(os.path.join(ASSETS, "models", "item", "last_shot.json"),
          {"parent": "minecraft:item/generated", "textures": {"layer0": "jaymospowers:item/last_shot"}})
    write(os.path.join(ASSETS, "items", "last_shot.json"), {"model": {"type": "minecraft:model", "model": "jaymospowers:item/last_shot"}})
    write(os.path.join(DATA, "recipe", "last_shot.json"), {
        "type": "minecraft:crafting_shaped",
        "category": "equipment",
        "key": {"I": "minecraft:iron_nugget", "G": "minecraft:gunpowder", "C": "minecraft:copper_nugget", "R": "minecraft:redstone"},
        "pattern": ["  I", "IG ", "CR "],
        "result": {"id": "jaymospowers:last_shot", "count": 1},
    })
    write(os.path.join(ASSETS, "lang", "parts", "last_shot.json"), {
        "item.jaymospowers.last_shot": "Last Shot",
        "tooltip.jaymospowers.last_shot": "Use it to hide it on you. No search finds it",
        "message.jaymospowers.last_shot.hidden": "Nobody will find that. It's under Utility when I need it",
        "message.jaymospowers.last_shot.one": "I've already got one hidden on me",
        "screen.jaymospowers.action_wheel.last_shot": "Last shot",
        "screen.jaymospowers.action_wheel.last_shot.desc": "Fire the barrel hidden on you where you look. It hits hard, once, and everyone near hears it. "
            "With nobody in the way it breaks the shackle or the cell lock holding you.",
        "jei.jaymospowers.last_shot": "One shot in a barrel no longer than your thumb. Use it to hide it on you: it leaves your pack, so no guard, jailer "
            "or captor finds it, and it's still on you if you wake in chains. Fire it with Last shot on the ] wheel, under Utility. Up close it hits "
            "hard and leaves whoever it hits reeling. In a shackle, or facing the door of your cell, it breaks the lock. You can hide one at a time.",
    })


if __name__ == "__main__":
    main()

"""
Fishing rods without the line painted on them, for a hand to hold: the client hangs a swinging line, float and hook from
the tip instead (client/fishing/RodSwing). Nothing is painted: the models show the rods' own sprites, less the line.

Writes, for Jaymo's Powers and Jaymo's Kitchen:
* models/item/held/<rod>.json for the cane pole, spinning rod and ledger rod: their cast sprite one pixel thick, as the
  game draws a flat item, without the stub of line at its tip;
* items/<rod>.json: that model in a hand, today's flat ones everywhere else (inventory, ground, frame, shelf);
* items/held/fishing_rod.json: what the game's own rod shows in a hand (HeldRodModelMixin), its cast model; in Powers'
  3D items pack (held_3d), the 3D one.
The Tinkers rod's definition comes from tools/tinkering_assets.py (its cast layers in a hand); the metal and netherite
rods' sprites never had a line.

Run from the project root:  python3 -I tools/gen_rod_lines.py
"""
import json
import os

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RESOURCES = {
    "jaymospowers": os.path.join(ROOT, "src", "main", "resources"),
    "jaymoskitchen": os.path.join(ROOT, "kitchen", "src", "main", "resources"),
}
RODS = ["cane_pole", "spinning_rod", "ledger_rod"]
HANDS = ["thirdperson_lefthand", "thirdperson_righthand", "firstperson_lefthand", "firstperson_righthand"]
LINE = (220, 220, 220)  # the line's colour in these three sprites


def write(path, data, compact=False):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        if compact:
            json.dump(data, f, separators=(",", ":"))
        else:
            json.dump(data, f, indent=2)
            f.write("\n")


def elements(img):
    """Each row's runs of rod pixels as a block one pixel thick, sides coloured by the pixels they border."""
    rod = lambda x, y: 0 <= x < 16 and 0 <= y < 16 and img.getpixel((x, y))[3] >= 128 and img.getpixel((x, y))[:3] != LINE
    out = []
    for y in range(16):
        x = 0
        while x < 16:
            if not rod(x, y):
                x += 1
                continue
            start = x
            while rod(x, y):
                x += 1
            row = [start, y, x, y + 1]
            faces = {"south": row, "north": [x, y, start, y + 1], "up": row, "down": row,
                     "west": [start, y, start + 1, y + 1], "east": [x - 1, y, x, y + 1]}
            out.append({"from": [start, 15 - y, 7.5], "to": [x, 16 - y, 8.5],
                        "faces": {side: {"uv": uv, "texture": "#layer0"} for side, uv in faces.items()}})
    return out


def model(ident):
    return {"type": "minecraft:model", "model": ident}


def main():
    for ns, res in RESOURCES.items():
        assets = os.path.join(res, "assets", ns)
        for name in RODS:
            sprite = f"{ns}:item/{name}_cast"
            img = Image.open(os.path.join(assets, "textures", "item", name + "_cast.png")).convert("RGBA")
            if img.size != (16, 16):
                raise SystemExit(f"{sprite} isn't 16x16")
            write(os.path.join(assets, "models", "item", "held", name + ".json"),
                  {"parent": "minecraft:item/handheld_rod", "textures": {"layer0": sprite, "particle": sprite},
                   "gui_light": "front", "elements": elements(img)}, compact=True)
            flat = {"type": "minecraft:condition", "property": "minecraft:fishing_rod/cast",
                    "on_true": model(f"{ns}:item/{name}_cast"), "on_false": model(f"{ns}:item/{name}")}
            write(os.path.join(assets, "items", name + ".json"),
                  {"model": {"type": "minecraft:select", "property": "minecraft:display_context",
                             "cases": [{"when": HANDS, "model": model(f"{ns}:item/held/{name}")}], "fallback": flat}})
        write(os.path.join(assets, "items", "held", "fishing_rod.json"), {"model": model("minecraft:item/fishing_rod_cast")})
    write(os.path.join(RESOURCES["jaymospowers"], "resourcepacks", "held_3d", "assets", "jaymospowers", "items", "held", "fishing_rod.json"),
          {"model": model("jaymospowers:item/held_3d/minecraft/fishing_rod_cast")})


if __name__ == "__main__":
    main()

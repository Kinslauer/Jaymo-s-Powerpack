"""The hover box's sprites, the same in the three mods (UiStyle / Ui / KitchenUi.TIP).

    python3 tools/gen_hover_box.py      (needs Pillow)

Andy's menu picks (2026-12-03): the hover boxes take our dark panel, the H menu's look; since the UI overhaul (picks k2,
k3, 2026-12-30) that is the HUD kit's plate: warm near-black, a 1 px bronze line with a bracket at each corner, no stripe. Writes
textures/gui/sprites/tooltip/hover_background.png and hover_frame.png (with their .mcmeta) into each mod. Vanilla draws a
tooltip's sprites 12 px out from its text (3 px of padding, 9 px of margin), so pixel 12 of a sprite is the text's edge:
the panel starts at pixel 8 and the line sits on pixel 9, with 3 px brackets at its corners.

The same two pictures also go into the Reason look's built-in pack (resourcepacks/vanilla_style) as vanilla's own tooltip
box (minecraft:tooltip/background and frame), so every item tooltip is the kit's plate on the Reason look (pick m1); the
vanilla looks, which switch that pack off, keep vanilla's.
"""
import json
import os

from PIL import Image

ROOT = os.path.join(os.path.dirname(__file__), "..")
MODS = {
    "jaymospowers": "src/main/resources",
    "jaymoskingdoms": "kingdoms/src/main/resources",
    "jaymoskitchen": "kitchen/src/main/resources",
}
SIZE = 100
PANEL = (20, 16, 12, 245)
RIM = (132, 106, 58, 255)
TICK = (206, 166, 88, 255)
ARM = 3


def background():
    im = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    for x in range(8, SIZE - 8):
        for y in range(8, SIZE - 8):
            im.putpixel((x, y), PANEL)
    return im


def frame():
    im = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    lo, hi = 9, SIZE - 10
    for i in range(lo, hi + 1):
        im.putpixel((lo, i), RIM)
        im.putpixel((hi, i), RIM)
        im.putpixel((i, lo), RIM)
        im.putpixel((i, hi), RIM)
    for k in range(ARM):
        for cx, cy, dx, dy in ((lo, lo, 1, 1), (hi, lo, -1, 1), (lo, hi, 1, -1), (hi, hi, -1, -1)):
            im.putpixel((cx + dx * k, cy), TICK)
            im.putpixel((cx, cy + dy * k), TICK)
    return im


def meta(border, stretch):
    scaling = {"type": "nine_slice", "width": SIZE, "height": SIZE, "border": border}
    if stretch:
        scaling["stretch_inner"] = True
    return json.dumps({"gui": {"scaling": scaling}}, indent=4) + "\n"


def write(out, prefix):
    os.makedirs(out, exist_ok=True)
    background().save(os.path.join(out, prefix + "background.png"))
    frame().save(os.path.join(out, prefix + "frame.png"))
    with open(os.path.join(out, prefix + "background.png.mcmeta"), "w", encoding="utf-8") as f:
        f.write(meta(9, False))
    with open(os.path.join(out, prefix + "frame.png.mcmeta"), "w", encoding="utf-8") as f:
        f.write(meta(10, True))


def main():
    for ns, res in MODS.items():
        write(os.path.join(ROOT, res, "assets", ns, "textures", "gui", "sprites", "tooltip"), "hover_")
    write(os.path.join(ROOT, "src", "main", "resources", "resourcepacks", "vanilla_style", "assets", "minecraft", "textures", "gui",
                       "sprites", "tooltip"), "")


if __name__ == "__main__":
    main()

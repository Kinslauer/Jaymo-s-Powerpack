"""The hover box's sprites, the same in the three mods (UiStyle / Ui / KitchenUi.TIP).

    python3 tools/gen_hover_box.py      (needs Pillow)

Andy's menu picks (2026-12-03): the hover boxes take "our dark panel with the bronze stripe", the H menu's look. Writes
textures/gui/sprites/tooltip/hover_background.png and hover_frame.png (with their .mcmeta) into each mod. Vanilla draws a
tooltip's sprites 12 px out from its text (3 px of padding, 9 px of margin), so pixel 12 of a sprite is the text's edge:
the panel starts at pixel 8, the rim sits on pixel 9, and the bronze stripe takes pixels 8 and 9 along the top, two
pixels clear of the title.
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
PANEL = (17, 18, 21, 245)
RIM = (47, 50, 54, 255)
BRONZE = (215, 154, 82, 255)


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
        im.putpixel((i, hi), RIM)
    for x in range(8, SIZE - 8):
        im.putpixel((x, 8), BRONZE)
        im.putpixel((x, 9), BRONZE)
    return im


def meta(border, stretch):
    scaling = {"type": "nine_slice", "width": SIZE, "height": SIZE, "border": border}
    if stretch:
        scaling["stretch_inner"] = True
    return json.dumps({"gui": {"scaling": scaling}}, indent=4) + "\n"


def main():
    for ns, res in MODS.items():
        out = os.path.join(ROOT, res, "assets", ns, "textures", "gui", "sprites", "tooltip")
        os.makedirs(out, exist_ok=True)
        background().save(os.path.join(out, "hover_background.png"))
        frame().save(os.path.join(out, "hover_frame.png"))
        with open(os.path.join(out, "hover_background.png.mcmeta"), "w", encoding="utf-8") as f:
            f.write(meta(9, False))
        with open(os.path.join(out, "hover_frame.png.mcmeta"), "w", encoding="utf-8") as f:
            f.write(meta(10, True))


if __name__ == "__main__":
    main()

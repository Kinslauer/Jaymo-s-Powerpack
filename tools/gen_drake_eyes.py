#!/usr/bin/env python3
"""The white eyes of the Black Reef's drakes (power/web/DrakeBody.java), and the pale drake's amber ones: a sheet laid over Raevyx's own
as it's drawn, coloured where his eyes are and clear everywhere else. It only reads which pixels of his eyes are painted; nothing of his is copied, and his files are left alone.

    python3 tools/gen_drake_eyes.py
"""
import json
import os

from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
SAINTS = os.path.join(ROOT, "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms")
OUT = os.path.join(ROOT, "src", "main", "resources", "assets", "jaymospowers", "textures", "entity")
EYES = {"reef_drake_eyes": (250, 252, 255, 255), "pale_drake_eyes": (255, 176, 72, 255)}


def main():
    skin = Image.open(os.path.join(SAINTS, "textures", "entity", "saints", "raevyx", "raevyx.png")).convert("RGBA")
    with open(os.path.join(SAINTS, "geckolib", "models", "entity", "saints", "raevyx.geo.json"), encoding="utf8") as f:
        geometry = json.load(f)["minecraft:geometry"][0]
    eyes = next(bone for bone in geometry["bones"] if bone["name"] == "eyeballs")
    for name, colour in EYES.items():
        sheet = Image.new("RGBA", skin.size)
        for cube in eyes["cubes"]:
            u, v = (int(c) for c in cube["uv"])
            w, h, d = (int(-(-s // 1)) for s in cube["size"])
            for x in range(u, min(skin.width, u + 2 * (w + d))):
                for y in range(v, min(skin.height, v + h + d)):
                    if skin.getpixel((x, y))[3] > 20:
                        sheet.putpixel((x, y), colour)
        out = os.path.join(OUT, name + ".png")
        sheet.save(out, optimize=True)
        print(out, sheet.getbbox(), os.path.getsize(out))


if __name__ == "__main__":
    main()

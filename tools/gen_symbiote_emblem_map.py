"""Where each texel of the symbiote's big body faces front or back (for the costume emblem across its chest).

    python3 -I tools/gen_symbiote_emblem_map.py

Andy (2026-11-29): "the insignia should take whatever the player made for their costume and enlargen it across the
chest". The client (costume/SymbioteEmblem) paints the player's 16x16 emblem onto the big body through this map, so it
wraps the pecs, abs and back the way a mark on the goo would, instead of a flat patch floating off them.

Writes textures/entity/web_symbiote_hulk_chest.png, MAP_SCALE times the big body's own sheet (web_symbiote_hulk.png,
tools/gen_web_hulk.py, whose boxes and packing this reuses) each way, so an emblem keeps its pixels. For every texel on a
front (-z) or back (+z) face of a box on the body: red is the texel's x in the body's space, green its y, both in
UNITs of a pixel from (X0, Y0) (SymbioteEmblem reads them back); blue is FRONT or BACK. Everything else is clear.
"""
import os
import sys

from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_web_hulk as hulk  # noqa: E402

MAP_SCALE = 4
X0, Y0, UNIT = -12.75, 0.0, 10  # SymbioteEmblem.HULK_X0, HULK_Y0, HULK_UNIT
FRONT, BACK = 255, 128
OUT = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "src", "main", "resources", "assets",
                   "jaymospowers", "textures", "entity", "web_symbiote_hulk_chest.png")


def main():
    hulk.pack(hulk.BOXES)
    hulk.twins()
    img = Image.new("RGBA", (hulk.TEX_W * MAP_SCALE, hulk.TEX_H * MAP_SCALE), (0, 0, 0, 0))
    count = 0
    neck = hulk.JOINTS[("body",)][1]
    for b in hulk.BODY:
        if b["path"] != ("body",):
            continue
        for name, side in (("front", FRONT), ("back", BACK)):
            fx, fy, fw, fh = hulk.faces(b)[name]
            for ty in range(fh * MAP_SCALE):
                for tx in range(fw * MAP_SCALE):
                    # the texel's middle, in the face's pixels (layout_point adds the half pixel itself, and has y up)
                    (x, y, _), _ = hulk.layout_point(b, name, (tx + 0.5) / MAP_SCALE - 0.5, (ty + 0.5) / MAP_SCALE - 0.5)
                    r = round((x - X0) * UNIT)
                    g = round((neck - y - Y0) * UNIT)
                    if 0 <= r <= 255 and 0 <= g <= 255:
                        img.putpixel((fx * MAP_SCALE + tx, fy * MAP_SCALE + ty), (r, g, side, 255))
                        count += 1
    img.save(OUT)
    print(OUT, count, "texels")


if __name__ == "__main__":
    main()

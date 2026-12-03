"""
Ports Celestial Ascent's Titan armour (by lonitys; treated as GNU GPL v3, see
kingdoms/src/main/resources/licenses/celestialascent/NOTICE) into Kingdoms for titans/TitanArmour (rows A1 and A2).
Only the Titan set: not the Imperial, Stellar, Void or Ascendant armour.

- geo/item/armor/titan_armor.geo.json becomes three models, one for each stage of a piece (Armor Model API draws a
  model as it is, so the stage parts are left out instead of hidden): assets/jaymoskingdoms/geo/titan_armour.geo.json
  (stage one: no stage2_ or stage3_ bones), titan_armour_stage2.geo.json (no stage3_ bones) and
  titan_armour_stage3.geo.json (all of it).
- textures/item/armor/titan_armor_<element>.png and its _glowmask become textures/armor/titan_armour_<element>.png and
  _glowmask, as they are.
- textures/item/titan_<piece>.png, the one icon a piece has there, becomes four icons, one in each element's colour
  (textures/item/<element>_titan_<piece>.png), and each gets its item model and item definition.

Run from the project root with the source's assets folder:
    python3 -I kingdoms/tools/titan_armour_port.py <celestial ascent>/src/main/resources/assets/celestialascent
"""
import json
import os
import shutil
import sys

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
ASSETS = os.path.join(ROOT, "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms")
# the element colours of titans/Element (StormTitan.COLOR and the rest)
ELEMENTS = {"storm": 0xFFE45C, "frost": 0x9FE8FF, "tide": 0x3FA9FF, "magma": 0xFF7A2E}
PIECES = ("helmet", "chestplate", "leggings", "boots")
# how much of the element's colour goes into an icon
TINT = 0.55


def models(src):
    with open(os.path.join(src, "geo", "item", "armor", "titan_armor.geo.json")) as f:
        geo = json.load(f)
    for stage, leave_out in ((1, ("stage2_", "stage3_")), (2, ("stage3_",)), (3, ())):
        out = json.loads(json.dumps(geo))
        g = out["minecraft:geometry"][0]
        g["description"]["identifier"] = "geometry.titan_armour" + ("" if stage == 1 else "_stage%d" % stage)
        g["bones"] = [b for b in g["bones"] if not b["name"].startswith(leave_out)] if leave_out else g["bones"]
        name = "titan_armour" + ("" if stage == 1 else "_stage%d" % stage) + ".geo.json"
        with open(os.path.join(ASSETS, "geo", name), "w") as f:
            json.dump(out, f, indent=1)


def textures(src):
    os.makedirs(os.path.join(ASSETS, "textures", "armor"), exist_ok=True)
    for element in ELEMENTS:
        for suffix in ("", "_glowmask"):
            shutil.copyfile(os.path.join(src, "textures", "item", "armor", "titan_armor_%s%s.png" % (element, suffix)),
                            os.path.join(ASSETS, "textures", "armor", "titan_armour_%s%s.png" % (element, suffix)))


def tinted(icon, colour):
    out = icon.copy()
    px = out.load()
    tr, tg, tb = (colour >> 16) & 255, (colour >> 8) & 255, colour & 255
    for y in range(out.height):
        for x in range(out.width):
            r, g, b, a = px[x, y]
            if a == 0:
                continue
            light = (r * 0.3 + g * 0.59 + b * 0.11) / 255.0
            px[x, y] = (round(r * (1 - TINT) + tr * light * TINT), round(g * (1 - TINT) + tg * light * TINT),
                        round(b * (1 - TINT) + tb * light * TINT), a)
    return out


def icons(src):
    for piece in PIECES:
        icon = Image.open(os.path.join(src, "textures", "item", "titan_%s.png" % piece)).convert("RGBA")
        for element, colour in ELEMENTS.items():
            name = "%s_titan_%s" % (element, piece)
            tinted(icon, colour).save(os.path.join(ASSETS, "textures", "item", name + ".png"))
            with open(os.path.join(ASSETS, "models", "item", name + ".json"), "w") as f:
                json.dump({"parent": "minecraft:item/generated", "textures": {"layer0": "jaymoskingdoms:item/" + name}}, f, indent="\t")
                f.write("\n")
            with open(os.path.join(ASSETS, "items", name + ".json"), "w") as f:
                json.dump({"model": {"type": "minecraft:model", "model": "jaymoskingdoms:item/" + name}}, f, indent="\t")
                f.write("\n")


if __name__ == "__main__":
    source = sys.argv[1]
    models(source)
    textures(source)
    icons(source)

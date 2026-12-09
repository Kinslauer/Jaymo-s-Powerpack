"""The commissioned officer's armour (Mythos k9) from Mercenaries & Artificers' Artillerist armour (CC0, cleannrooster).

Copies its GeckoLib model and art unchanged except by script:
- the green stone, plume and trim are taken out into a grey "seal" mask, tinted at draw time with the realm's colour
  (the piece's dyed colour); under it they are left grey;
- the steel look is the iron one with its greys shifted cool and darker; netherite is M&A's own.

Usage: python3 kingdoms/tools/gen_officer_armour.py <path to the M&A jar>
"""
import io
import json
import os
import sys
import zipfile

from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "jaymoskingdoms")
PIECES = {"helmet": "head", "chestplate": "chest", "leggings": "legs", "boots": "feet"}
# the brightest green in M&A's art: the seal mask's white
TOP = 224


def green(p):
    r, g, b, a = p
    return a > 0 and g > r + 15 and g > b + 15


def split(im):
    """(base with the green turned grey, the grey seal mask)."""
    im = im.convert("RGBA")
    base, mask = im.copy(), Image.new("RGBA", im.size, (0, 0, 0, 0))
    px, bp, mp = im.load(), base.load(), mask.load()
    for y in range(im.height):
        for x in range(im.width):
            p = px[x, y]
            if green(p):
                v = max(0, min(255, round(p[1] * 255 / TOP)))
                mp[x, y] = (v, v, v, p[3])
                g = round(v * 0.55)
                bp[x, y] = (g, g, g, p[3])
    return base, mask


def steel(im):
    """Iron's greys shifted cool and a little darker; the leather and everything coloured stays."""
    im = im.copy()
    px = im.load()
    for y in range(im.height):
        for x in range(im.width):
            r, g, b, a = px[x, y]
            if a and max(r, g, b) - min(r, g, b) <= 12 and max(r, g, b) > 40:
                px[x, y] = (round(r * 0.78), round(g * 0.84), min(255, round(b * 0.96)), a)
    return im


def save(im, *path):
    out = os.path.join(ROOT, *path)
    os.makedirs(os.path.dirname(out), exist_ok=True)
    im.save(out)


def write(obj, *path):
    out = os.path.join(ROOT, *path)
    os.makedirs(os.path.dirname(out), exist_ok=True)
    with open(out, "w") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


def main(jar):
    z = zipfile.ZipFile(jar)
    img = lambda p: Image.open(io.BytesIO(z.read("assets/artificers/" + p)))
    geo = json.loads(z.read("assets/artificers/geo/artillerist.geo.json"))
    write(geo, "geo", "officer.geo.json")
    iron, seal = split(img("textures/armor/artillerist.png"))
    nether, _ = split(img("textures/armor/artilleristnetherite.png"))
    save(iron, "textures", "armor", "officer_iron.png")
    save(steel(iron), "textures", "armor", "officer_steel.png")
    save(nether, "textures", "armor", "officer_netherite.png")
    save(seal, "textures", "armor", "officer_seal.png")
    default = -16777216 | (157 << 16) | (224 << 8) | 157
    for tier, src in (("iron", "artificer_%s"), ("steel", "artificer_%s"), ("netherite", "artificer_netherite_%s")):
        for piece, ma in PIECES.items():
            name = "officer_%s_%s" % (tier, piece)
            base, mask = split(img("textures/item/" + (src % ma) + ".png"))
            save(steel(base) if tier == "steel" else base, "textures", "item", name + ".png")
            save(mask, "textures", "item", name + "_seal.png")
            write({"parent": "minecraft:item/generated", "textures": {"layer0": "jaymoskingdoms:item/" + name,
                   "layer1": "jaymoskingdoms:item/" + name + "_seal"}}, "models", "item", name + ".json")
            write({"model": {"type": "minecraft:model", "model": "jaymoskingdoms:item/" + name,
                   "tints": [{"type": "minecraft:constant", "value": -1}, {"type": "minecraft:dye", "default": default}]}},
                  "items", name + ".json")


if __name__ == "__main__":
    main(sys.argv[1])

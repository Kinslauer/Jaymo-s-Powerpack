"""The named weapons (Kingdoms' NamedWeapons): Feudal Chronicles' eight Kensei weapons, by Tanner Staheli, ported by permission.

    python -I tools/feudal_legends.py <unzipped feudal_chronicles jar>

Copies each one's model (geometry and hand poses unchanged) and its art into our namespace, under
models/item/legends, textures/item/legends and items/legends. The Blade of the Kensei is the family blade of the
heirloom start (models/item/family_blade.json keeps its name; its texture was ported before). The Kanabo of Otakemaru
stands on the studded clubs' kanabo (tools/feudal_clubs.py). Their netherite versions and blocking poses are left out.
Idempotent: run it again and nothing changes.
"""
import json
import os
import sys

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, "..", "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms")
NS = "jaymoskingdoms:"
# each named weapon: the shape it stands on (None: a model of its own), the folder its art is in
LEGENDS = {
    "naginata_of_the_nobushi": ("naginata", "naginata"),
    "odachi_of_the_shugodai": ("odachi", "odachi"),
    "yari_of_the_taisho": ("yari", "yari"),
    "tanto_of_tamatori_hime": ("tanto", "tanto"),
    "tetsubo_of_the_hatamoto": ("tetsubo", "tetsubo"),
    "kanabo_of_otakemaru": ("kanabo", "kanabo"),
    "splitting_axe_of_kintaro": (None, ""),
}
SHAPES = ["naginata", "odachi", "yari", "tanto", "tetsubo"]


def save(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    text = json.dumps(obj, indent=2) + "\n"
    if os.path.isfile(path) and open(path, encoding="utf8").read() == text:
        return
    with open(path, "w", encoding="utf8", newline="\n") as f:
        f.write(text)


def art(src, rel, out):
    os.makedirs(os.path.dirname(out), exist_ok=True)
    im = Image.open(os.path.join(src, "textures", "item", rel + ".png")).convert("RGBA")
    # (a few all-but-clear stray pixels in the naginata's sheet: clear, as the game draws them anyway)
    im.putalpha(im.getchannel("A").point(lambda a: 255 if a >= 128 else 0))
    im.save(out)


def ours(textures, folder, name):
    """{@code textures} of one of Feudal's models, pointed at our copies of its art."""
    out = {}
    for key, value in textures.items():
        path = value.split(":", 1)[-1].removeprefix("item/")
        out[key] = NS + "item/legends/" + os.path.basename(path) if not value.startswith("#") else value
    return out


def main(feudal):
    src = os.path.join(feudal, "assets", "feudal_chronicles")
    models = os.path.join(src, "models", "item")
    out_tex = os.path.join(ASSETS, "textures", "item", "legends")
    for shape in SHAPES:
        d = json.load(open(os.path.join(models, shape + ".json"), encoding="utf8"))
        # (its own texture slot, named by a path nothing loads: the legend's model fills it)
        key = "0" if d["textures"].get("particle") == "#0" else "1"
        d["textures"] = {"particle": "#" + key}
        save(os.path.join(ASSETS, "models", "item", "legends", shape + ".json"), d)
    for name, (shape, folder) in LEGENDS.items():
        d = json.load(open(os.path.join(models, name + ".json"), encoding="utf8"))
        for key, value in d["textures"].items():
            if not value.startswith("#"):
                rel = value.split(":", 1)[-1].removeprefix("item/")
                art(src, rel, os.path.join(out_tex, os.path.basename(rel) + ".png"))
        d["textures"] = ours(d["textures"], folder, name)
        if shape is not None:
            d["parent"] = NS + ("item/kanabo/kanabo" if shape == "kanabo" else "item/legends/" + shape)
        save(os.path.join(ASSETS, "models", "item", "legends", name + ".json"), d)
        save(os.path.join(ASSETS, "items", "legends", name + ".json"), {"model": {"type": "minecraft:model", "model": NS + "item/legends/" + name}})

    # the Blade of the Kensei, as the family blade: its own shape, on the art already ported as the family blade's
    d = json.load(open(os.path.join(models, "blade_of_the_kensei.json"), encoding="utf8"))
    d["textures"] = {"1": NS + "item/family_blade", "particle": NS + "item/family_blade"}
    save(os.path.join(ASSETS, "models", "item", "family_blade.json"), d)


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    main(sys.argv[1])

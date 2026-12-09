"""Draws the Tinkering pike's layers (head and handle, 32px) from Mercenaries and Artificers' iron pike sprite (CC0,
licenses/mercenaries-and-artificers), kept as tools/data/mna_pike_iron.png. The sprite's grey head and its shaft are
split into two layers; each pixel's tone is mapped onto a material's own colours, read off the sword's head and handle
sprites already in the repo (the iron sprite's grey tones line up pixel for pixel with every other material's), so a
pike's head takes its blade's material and its shaft its handles'. It also writes the held-long model (M&A's
pike_base display) and the item definition. Run it after tinkering_assets.py (which clears the tinkering folders and
calls this at its end):

    python -I tools/gen_tinker_pike.py
"""
import glob
import json
import os
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "jaymospowers")
TEX = os.path.join(ASSETS, "textures", "item", "tinkering")
OUT = os.path.join(TEX, "pike")
MODELS = os.path.join(ASSETS, "models", "item", "tinkering")
SOURCE = os.path.join(ROOT, "tools", "data", "mna_pike_iron.png")
NS = "jaymospowers"

# M&A's iron pike: its grey head (and butt cap) onto Tinkers' grey ramp, its painted and bare wood shaft onto a handle's
HEAD_TONES = {(38, 38, 37): 53, (68, 68, 68): 94, (71, 71, 70): 94, (104, 104, 103): 130, (149, 150, 148): 168,
              (187, 188, 186): 216, (253, 255, 252): 255}
HANDLE_TONES = {(40, 29, 10): 53, (73, 0, 0): 53, (72, 54, 22): 94, (73, 54, 22): 94, (127, 0, 0): 94,
                (103, 79, 30): 168, (104, 78, 30): 168, (153, 76, 76): 168,
                (135, 102, 38): 216, (136, 103, 39): 216, (138, 103, 39): 216}


def palette(kind, material):
    """Grey tone -> material colour, from the sword's sprite of this kind in iron and in the material."""
    iron = Image.open(os.path.join(TEX, "sword", f"{kind}_iron.png")).convert("RGBA")
    im = Image.open(os.path.join(TEX, "sword", f"{kind}_{material}.png")).convert("RGBA")
    out = {}
    for y in range(iron.height):
        for x in range(iron.width):
            g, c = iron.getpixel((x, y)), im.getpixel((x, y))
            if g[3] and c[3] and g[0] not in out:
                out[g[0]] = c[:3]
    return out


def colour(pal, tone):
    return pal[tone] if tone in pal else pal[min(pal, key=lambda t: abs(t - tone))]


def layer(src, tones, pal):
    out = Image.new("RGBA", src.size, (0, 0, 0, 0))
    for y in range(src.height):
        for x in range(src.width):
            p = src.getpixel((x, y))
            if p[3] and p[:3] in tones:
                out.putpixel((x, y), colour(pal, tones[p[:3]]) + (255,))
    return out


def materials(kind):
    return sorted(os.path.basename(f)[len(kind) + 1:-4] for f in glob.glob(os.path.join(TEX, "sword", kind + "_*.png"))
                  if "_broken" not in f)


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def main():
    src = Image.open(SOURCE).convert("RGBA")
    unknown = {p[:3] for p in src.get_flattened_data() if p[3]} - set(HEAD_TONES) - set(HANDLE_TONES)
    if unknown:
        raise SystemExit("unmapped colours in the pike sprite: %s" % sorted(unknown))
    os.makedirs(OUT, exist_ok=True)
    # held long like M&A's pike (its pike_base.json display)
    write(os.path.join(MODELS, "pike_tool.json"), {
        "parent": "minecraft:item/generated", "gui_light": "front",
        "display": {
            "gui": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1.15, 1.15, 1]},
            "ground": {"translation": [0, 2, 0], "scale": [1, 1, 0.5]},
            "head": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [1, 1, 0.5]},
            "thirdperson_righthand": {"rotation": [0, -90, 55], "translation": [0, 7.5, 0.5], "scale": [1.7, 1.7, 0.85]},
            "thirdperson_lefthand": {"rotation": [0, 90, -55], "translation": [0, 7.5, 0.5], "scale": [1.7, 1.7, 0.85]},
            "firstperson_righthand": {"rotation": [0, -90, 25], "translation": [1.13, 3.2, 1.13], "scale": [1.4, 1.4, 0.68]},
            "firstperson_lefthand": {"rotation": [0, 90, -25], "translation": [1.13, 3.2, 1.13], "scale": [1.4, 1.4, 0.68]},
            "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [2, 2, 1]}}})
    models = []
    # (layer, sword sprite kind, tones, which part's material: 0 the blade, 1 the first handle)
    for name, kind, tones, index in (("handle", "handle", HANDLE_TONES, 1), ("head", "head", HEAD_TONES, 0)):
        mats = materials(kind)
        for mat in mats:
            layer(src, tones, palette(kind, mat)).save(os.path.join(OUT, f"{name}_{mat}.png"))
            write(os.path.join(MODELS, "pike", f"{name}_{mat}.json"),
                  {"parent": NS + ":item/tinkering/pike_tool", "textures": {"layer0": f"{NS}:item/tinkering/pike/{name}_{mat}"}})

        def ref(mat, name=name):
            return {"type": "minecraft:model", "model": f"{NS}:item/tinkering/pike/{name}_{mat}"}
        models.append({"type": "minecraft:select", "property": "minecraft:custom_model_data", "index": index,
                       "cases": [{"when": m, "model": ref(m)} for m in mats], "fallback": ref("iron")})
    write(os.path.join(ASSETS, "items", "tinker_pike.json"), {"model": {"type": "minecraft:composite", "models": models}})


if __name__ == "__main__":
    main()

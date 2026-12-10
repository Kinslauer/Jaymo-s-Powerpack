"""Writes the tool-part art of the four dagger metals (cobalt, manyullyn, queen's slime, hepatizon; TinkerMaterial,
Tinkering.registerDaggerMetals), which came in with their ingots, ore and alloys but no part pictures:

* every iron part and tool layer recoloured into each metal (iron's shading kept, its hue and depth taken from the
  metal's ingot icon), its model, and a case for the metal beside iron's in each item definition.

The art under textures/item/tinkering is Tinkers' Construct's (MIT, see license_tinkers_construct.txt); this only
recolours iron's, the way tools/gen_bog_iron.py made bog iron. Their ingots, molten frames and hot-ingot cases already
exist. Run after tools/tinkering_assets.py, tools/gen_steel.py and tools/gen_bog_iron.py:

    python3 -I tools/gen_dagger_metals.py

Safe to run again (every file is overwritten, every edit is idempotent).
"""
import colorsys
import json
import os
import sys

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import gen_steel  # noqa: E402

ROOT = os.path.dirname(HERE)
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "jaymospowers")

# per metal: hue (the ingot's average), saturation in the shadows and in the light, and how dark it sits next to iron
METALS = {
    "cobalt": (0.605, 0.70, 0.45, 0.85),
    "manyullyn": (0.786, 0.65, 0.42, 0.74),
    "queen_slime": (0.333, 0.50, 0.30, 0.95),
    "hepatizon": (0.923, 0.55, 0.35, 0.70),
}
# other materials whose ids end in _iron: their textures also end in _iron.png and must not be read as iron's
IRON_KINDS = ("pig_iron", "rust_iron", "ice_iron", "bog_iron", "null_iron")
# the tool kinds made since gen_steel listed them (bog iron covers the pike too); armour plating already has these metals
DIRS = gen_steel.TINKER_DIRS + ["pike"]
ITEMS = gen_steel.TINKER_ITEMS + ["tinker_pike"]


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2, ensure_ascii=False)
        f.write("\n")


def recolour(im, metal):
    hue, s_dark, s_light, dim = METALS[metal]
    im = im.convert("RGBA")
    px = im.load()
    for y in range(im.size[1]):
        for x in range(im.size[0]):
            r, g, b, a = px[x, y]
            if not a:
                continue
            _, _, v = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)
            v = min(1.0, v * dim)
            s = s_dark + (s_light - s_dark) * v
            r2, g2, b2 = colorsys.hsv_to_rgb(hue, s, v)
            px[x, y] = (round(r2 * 255), round(g2 * 255), round(b2 * 255), a)
    return im


def is_iron(name):
    return name.endswith("_iron.png") and not any(name.endswith("_" + kind + ".png") for kind in IRON_KINDS)


def parts(metal):
    tex = os.path.join(ASSETS, "textures", "item", "tinkering")
    models = os.path.join(ASSETS, "models", "item", "tinkering")
    count = 0
    for folder in DIRS:
        for name in sorted(os.listdir(os.path.join(tex, folder))):
            if not is_iron(name):
                continue
            base = name[:-len("_iron.png")]
            recolour(Image.open(os.path.join(tex, folder, name)), metal).save(os.path.join(tex, folder, base + "_" + metal + ".png"))
            model = json.load(open(os.path.join(models, folder, base + "_iron.json")))
            model["textures"]["layer0"] = model["textures"]["layer0"][:-len("_iron")] + "_" + metal
            write(os.path.join(models, folder, base + "_" + metal + ".json"), model)
            count += 1
    return count


def add_cases(node, metal):
    if isinstance(node, list):
        for child in node:
            add_cases(child, metal)
        return
    if not isinstance(node, dict):
        return
    cases = node.get("cases")
    if node.get("property") == "minecraft:custom_model_data" and isinstance(cases, list):
        whens = [c.get("when") for c in cases]
        if "iron" in whens and metal not in whens:
            iron = cases[whens.index("iron")]
            text = json.dumps(iron["model"]).replace("_iron\"", "_" + metal + "\"")
            cases.append({"when": metal, "model": json.loads(text)})
    for value in node.values():
        add_cases(value, metal)


def main():
    for metal in METALS:
        print(metal, "sprites:", parts(metal))
    for item in ITEMS:
        path = os.path.join(ASSETS, "items", item + ".json")
        definition = json.load(open(path))
        for metal in METALS:
            add_cases(definition, metal)
        write(path, definition)


if __name__ == "__main__":
    main()

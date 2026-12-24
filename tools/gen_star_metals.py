"""Writes the assets of the great crater's two metals, glimmer and null iron, as Tinkering materials (like tools/gen_bog_iron.py):

* every iron part and tool layer palette-swapped (glimmer: pale violet; null iron: dark slate), its models, and a case beside
  iron's in each item definition;
* each ingot, its molten metal (block frames and the smeltery gauge), the hot ingot's case;
* for null iron only, the four armour pieces (icons from vanilla's iron ones, worn layers from vanilla's iron layers) and
  their equipment asset.

The two ore blocks' textures are the Black Panther Mod's (CC0, licenses/black-panther-mod/), renamed by hand, not made here.
Names live in lang/parts/black-panther-p1.json. Run after tools/gen_bog_iron.py, pointing at a 26.3 client jar:

    python3 -I tools/gen_star_metals.py /path/to/26.3.jar

Safe to run again (every file is overwritten, every edit is idempotent).
"""
# The tool and part layers, and the seared and smeltery blocks, this used to draw belong to Jaymo's Tinkering now
# (tools/tinkering_art.py and tinkering_data.py make ours): take those steps out before running it again.
import colorsys
import io
import json
import os
import sys
import zipfile

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import gen_steel  # noqa: E402

ROOT = os.path.dirname(HERE)
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "jaymospowers")
NS = "jaymospowers"
OTHER_IRONS = ("_pig_iron.png", "_rust_iron.png", "_ice_iron.png", "_bog_iron.png", "_null_iron.png")

# (hue in shadow, hue in light, saturation in shadow, in light, brightness scale): iron's shading kept, colour swapped
METALS = {
    "glimmer": (0.74, 0.78, 0.55, 0.28, 1.0),
    "null_iron": (0.62, 0.60, 0.22, 0.12, 0.50),
}
# molten look: (hue, hue gain with brightness, saturation, saturation loss with brightness, base brightness, gain)
MOLTEN = {
    "glimmer": (0.76, 0.02, 0.70, 0.40, 0.55, 0.45),
    "null_iron": (0.60, 0.0, 0.22, 0.10, 0.30, 0.40),
}
ARMOURED = ("null_iron",)


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2, ensure_ascii=False)
        f.write("\n")


def swapped(im, metal):
    h0, h1, s0, s1, dim = METALS[metal]
    im = im.convert("RGBA")
    px = im.load()
    for y in range(im.size[1]):
        for x in range(im.size[0]):
            r, g, b, a = px[x, y]
            if not a:
                continue
            _, _, v = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)
            v = min(1.0, v * dim)
            r2, g2, b2 = colorsys.hsv_to_rgb(h0 + (h1 - h0) * v, s0 + (s1 - s0) * v, v)
            px[x, y] = (round(r2 * 255), round(g2 * 255), round(b2 * 255), a)
    return im


def molten(im, metal):
    h, hg, s, sl, v0, vg = MOLTEN[metal]
    im = im.convert("RGBA")
    px = im.load()
    for y in range(im.size[1]):
        for x in range(im.size[0]):
            r, g, b, a = px[x, y]
            _, _, v = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)
            r2, g2, b2 = colorsys.hsv_to_rgb(h + hg * v, s - sl * v, v0 + vg * v)
            px[x, y] = (round(r2 * 255), round(g2 * 255), round(b2 * 255), a)
    return im


def ref(model):
    return {"model": {"type": "minecraft:model", "model": model}}


def tinker_material(metal):
    tex = os.path.join(ASSETS, "textures", "item", "tinkering")
    models = os.path.join(ASSETS, "models", "item", "tinkering")
    count = 0
    for folder in gen_steel.TINKER_DIRS:
        for name in sorted(os.listdir(os.path.join(tex, folder))):
            if not name.endswith("_iron.png") or name.endswith(OTHER_IRONS):
                continue
            base = name[:-len("_iron.png")]
            swapped(Image.open(os.path.join(tex, folder, name)), metal).save(os.path.join(tex, folder, base + "_" + metal + ".png"))
            model = json.load(open(os.path.join(models, folder, base + "_iron.json")))
            model["textures"]["layer0"] = model["textures"]["layer0"][:-len("_iron")] + "_" + metal
            write(os.path.join(models, folder, base + "_" + metal + ".json"), model)
            count += 1

    def add_case(node):
        if isinstance(node, list):
            for child in node:
                add_case(child)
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
            add_case(value)

    for item in gen_steel.TINKER_ITEMS:
        path = os.path.join(ASSETS, "items", item + ".json")
        definition = json.load(open(path))
        add_case(definition)
        write(path, definition)
    print(metal, "sprites:", count)


def items(jar, metal):
    pieces = ["helmet", "chestplate", "leggings", "boots"]
    with zipfile.ZipFile(jar) as z:
        def vanilla(rel):
            return Image.open(io.BytesIO(z.read("assets/minecraft/textures/" + rel + ".png"))).convert("RGBA")

        tink = os.path.join(ASSETS, "textures", "item", "tinkering")
        swapped(vanilla("item/iron_ingot"), metal).save(os.path.join(tink, metal + "_ingot.png"))
        if metal in ARMOURED:
            armour = os.path.join(ASSETS, "textures", "item", "armor")
            os.makedirs(armour, exist_ok=True)
            for piece in pieces:
                swapped(vanilla("item/iron_" + piece), metal).save(os.path.join(armour, metal + "_" + piece + ".png"))
            eq = os.path.join(ASSETS, "textures", "entity", "equipment")
            for layer in ("humanoid", "humanoid_leggings"):
                os.makedirs(os.path.join(eq, layer), exist_ok=True)
                swapped(vanilla("entity/equipment/" + layer + "/iron"), metal).save(os.path.join(eq, layer, metal + ".png"))
    block_dir = os.path.join(ASSETS, "textures", "block", "tinkering")
    src = os.path.join(block_dir, "molten", "iron.png")
    hot = molten(Image.open(src), metal)
    hot.save(os.path.join(block_dir, "molten", metal + ".png"))
    with open(src + ".mcmeta") as f:
        meta = f.read()
    with open(os.path.join(block_dir, "molten", metal + ".png.mcmeta"), "w", encoding="utf-8", newline="\n") as f:
        f.write(meta)
    hot.crop((0, 0, 16, 16)).save(os.path.join(ASSETS, "textures", "gui", "tinkering", "molten", metal + ".png"))

    write(os.path.join(ASSETS, "models", "item", "tinkering", metal + "_ingot.json"),
          {"parent": "minecraft:item/generated", "textures": {"layer0": NS + ":item/tinkering/" + metal + "_ingot"}})
    write(os.path.join(ASSETS, "items", metal + "_ingot.json"), ref(NS + ":item/tinkering/" + metal + "_ingot"))
    if metal in ARMOURED:
        for piece in pieces:
            write(os.path.join(ASSETS, "models", "item", "armor", metal + "_" + piece + ".json"),
                  {"parent": "minecraft:item/generated", "textures": {"layer0": NS + ":item/armor/" + metal + "_" + piece}})
            write(os.path.join(ASSETS, "items", metal + "_" + piece + ".json"), ref(NS + ":item/armor/" + metal + "_" + piece))
        write(os.path.join(ASSETS, "equipment", metal + ".json"),
              {"layers": {"humanoid": [{"texture": NS + ":" + metal}], "humanoid_leggings": [{"texture": NS + ":" + metal}]}})
    hot_path = os.path.join(ASSETS, "items", "hot_ingot.json")
    hot_def = json.load(open(hot_path))
    hot_cases = hot_def["model"]["cases"]
    if not any(c["when"] == metal for c in hot_cases):
        bog = next(c for c in hot_cases if c["when"] == "bog_iron")
        hot_cases.append({"when": metal, "model": json.loads(json.dumps(bog["model"]).replace("bog_iron_ingot", metal + "_ingot"))})
        write(hot_path, hot_def)


def main():
    if len(sys.argv) != 2 or not os.path.isfile(sys.argv[1]):
        sys.exit(__doc__)
    for metal in METALS:
        tinker_material(metal)
        items(sys.argv[1], metal)


if __name__ == "__main__":
    main()

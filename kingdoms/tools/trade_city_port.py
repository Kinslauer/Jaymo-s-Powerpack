"""
Ports Celestial Ascent's trade cities (by lonitys; treated as GNU GPL v3, see
kingdoms/src/main/resources/licenses/celestialascent/NOTICE) into Kingdoms as jaymoskingdoms:trade_city_<style>, the way
titan_shrine_port.py ports the shrines.

Each of the five styles (plains, desert, savanna, taiga, snowy) keeps its walled core, its roads and its outskirts block
for block. What changes:
- the city's own blocks change namespace (celestialascent:bank_counter becomes jaymoskingdoms:bank_counter, and so on for
  the shop stall, quest board, relic pedestal, celestial crystal and titan anvil; TradeCityBlocks);
- the jigsaw names and pools move to jaymoskingdoms:trade_city/<style>/...;
- the villagers and iron golems the source stands in its core are taken out: our own people move in once the city is
  loaded and out of sight (TradeCities, MCA's villagers with MCA).
The files stay in their own data version (1.21.1): the game upgrades a template as it loads it.

It also writes the worldgen around them (pools, the five structures, their biome tags, the structure set and the
jaymoskingdoms:trade_city structure tag) and copies the six blocks' models, block states and textures.

Run from the project root with the source's resources folder (the one holding assets/ and data/):
    python3 -I kingdoms/tools/trade_city_port.py <celestial ascent>/src/main/resources [<generated resources>]
"""
import importlib.util
import json
import os
import shutil
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
RES = os.path.join(ROOT, "kingdoms", "src", "main", "resources")
DATA = os.path.join(RES, "data", "jaymoskingdoms")
ASSETS = os.path.join(RES, "assets", "jaymoskingdoms")
STYLES = ("plains", "desert", "savanna", "taiga", "snowy")
BLOCKS = ("bank_counter", "shop_stall", "quest_board", "relic_pedestal", "celestial_crystal", "titan_anvil")
# the source draws these two's floating parts with a renderer; the full model holds them standing still
FULL_MODEL = {"relic_pedestal": "relic_pedestal", "celestial_crystal": "celestial_crystal"}
BIOMES = {
    "plains": ["minecraft:plains", "minecraft:sunflower_plains", "minecraft:meadow"],
    "desert": ["minecraft:desert"],
    "savanna": ["minecraft:savanna", "minecraft:savanna_plateau"],
    "taiga": ["minecraft:taiga", "minecraft:old_growth_pine_taiga", "minecraft:old_growth_spruce_taiga"],
    "snowy": ["minecraft:snowy_plains", "minecraft:snowy_taiga"],
}


def nbt():
    """The NBT reader and writer of tools/church_of_sin_port.py."""
    spec = importlib.util.spec_from_file_location("nbt_port", os.path.join(ROOT, "tools", "church_of_sin_port.py"))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def rename(text):
    """A jigsaw's name, target or pool, or a template's location, in our namespace."""
    text = text.replace("celestialascent:city/", "jaymoskingdoms:trade_city/")
    return text.replace("celestialascent:", "jaymoskingdoms:trade_city_")


def port_template(n, src, out):
    root = n.load(src)
    body = root[1]
    renamed = 0
    for entry in body["palette"][1][1]:
        name = entry[1]["Name"]
        if name[1].startswith("celestialascent:"):
            block = name[1].split(":", 1)[1]
            if block not in BLOCKS:
                raise SystemExit("a block from elsewhere in %s: %s" % (src, name[1]))
            name[1] = "jaymoskingdoms:" + block
            renamed += 1
        elif not name[1].startswith("minecraft:"):
            raise SystemExit("a block from elsewhere in %s: %s" % (src, name[1]))
    jigsaws = 0
    for block in body["blocks"][1][1]:
        tag = block[1].get("nbt")
        if tag is None:
            continue
        for key in ("name", "target", "pool"):
            if key in tag[1] and isinstance(tag[1][key][1], str) and "celestialascent:" in tag[1][key][1]:
                tag[1][key][1] = rename(tag[1][key][1])
                jigsaws += 1
    people = 0
    if "entities" in body:
        people = len(body["entities"][1][1])
        body["entities"] = [9, [10, []]]
    os.makedirs(os.path.dirname(out), exist_ok=True)
    n.save(root, out)
    return renamed, jigsaws, people


def port_pool(src, out):
    with open(src, encoding="utf-8") as f:
        pool = json.load(f)
    pool["fallback"] = rename(pool["fallback"])
    for e in pool["elements"]:
        e["element"]["location"] = rename(e["element"]["location"])
    os.makedirs(os.path.dirname(out), exist_ok=True)
    with open(out, "w", encoding="utf-8") as f:
        json.dump(pool, f, indent=2)
        f.write("\n")


def write_json(path, value):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        json.dump(value, f, indent=2)
        f.write("\n")


def worldgen():
    for style in STYLES:
        write_json(os.path.join(DATA, "worldgen", "structure", "trade_city_%s.json" % style), {
            "type": "jaymoskingdoms:trade_city",
            "biomes": "#jaymoskingdoms:has_structure/trade_city_%s" % style,
            "step": "surface_structures",
            "spawn_overrides": {},
            "terrain_adaptation": "beard_thin",
            "start_pool": "jaymoskingdoms:trade_city/%s/core" % style,
            "size": 6,
            "max_distance_from_center": 112,
            "core_radius": 31,
            "ground_level": 0,
            "max_spread": 6,
        })
        write_json(os.path.join(DATA, "tags", "worldgen", "biome", "has_structure", "trade_city_%s.json" % style),
                   {"values": BIOMES[style]})
    write_json(os.path.join(DATA, "worldgen", "structure_set", "trade_cities.json"), {
        "structures": [{"structure": "jaymoskingdoms:trade_city_%s" % s, "weight": 1} for s in STYLES],
        "placement": {
            "type": "minecraft:random_spread",
            "spacing": 48,
            "separation": 20,
            "salt": 715264217,
            "exclusion_zone": {"other_set": "minecraft:villages", "chunk_count": 8},
        },
    })
    write_json(os.path.join(DATA, "tags", "worldgen", "structure", "trade_city.json"),
               {"values": ["jaymoskingdoms:trade_city_%s" % s for s in STYLES]})


def art(res, generated):
    tex_src = os.path.join(res, "assets", "celestialascent", "textures", "block")
    copied = 0
    for name in sorted(os.listdir(tex_src)):
        if name.endswith(".png") and any(name.startswith(b) for b in BLOCKS):
            os.makedirs(os.path.join(ASSETS, "textures", "block"), exist_ok=True)
            shutil.copyfile(os.path.join(tex_src, name), os.path.join(ASSETS, "textures", "block", name))
            copied += 1
    for block in BLOCKS:
        model = FULL_MODEL.get(block, block)
        with open(os.path.join(res, "assets", "celestialascent", "models", "block", model + ".json"), encoding="utf-8") as f:
            text = f.read().replace("celestialascent:", "jaymoskingdoms:")
        os.makedirs(os.path.join(ASSETS, "models", "block"), exist_ok=True)
        with open(os.path.join(ASSETS, "models", "block", block + ".json"), "w", encoding="utf-8") as f:
            f.write(text)
        with open(os.path.join(generated, "assets", "celestialascent", "blockstates", block + ".json"), encoding="utf-8") as f:
            state = json.load(f)
        for variant in state["variants"].values():
            variant["model"] = "jaymoskingdoms:block/" + block
        write_json(os.path.join(ASSETS, "blockstates", block + ".json"), state)
        write_json(os.path.join(ASSETS, "items", block + ".json"),
                   {"model": {"type": "minecraft:model", "model": "jaymoskingdoms:block/" + block}})
    print("copied %d textures, %d models" % (copied, len(BLOCKS)))


def main():
    res = sys.argv[1]
    generated = sys.argv[2] if len(sys.argv) > 2 else os.path.join(os.path.dirname(res), "..", "generated", "resources")
    n = nbt()
    src_root = os.path.join(res, "data", "celestialascent", "structure", "city")
    out_root = os.path.join(DATA, "structure", "trade_city")
    total = [0, 0, 0, 0]
    for style in STYLES:
        for dirpath, _, files in os.walk(os.path.join(src_root, style)):
            for name in sorted(files):
                if not name.endswith(".nbt"):
                    continue
                src = os.path.join(dirpath, name)
                rel = os.path.relpath(src, src_root)
                r, j, p = port_template(n, src, os.path.join(out_root, rel))
                total[0] += 1
                total[1] += r
                total[2] += j
                total[3] += p
        pool_src = os.path.join(res, "data", "celestialascent", "worldgen", "template_pool", "city", style)
        for name in sorted(os.listdir(pool_src)):
            port_pool(os.path.join(pool_src, name), os.path.join(DATA, "worldgen", "template_pool", "trade_city", style, name))
    worldgen()
    art(res, generated)
    print("wrote %d templates (%d blocks renamed, %d jigsaw fields moved, %d people taken out)" % tuple(total))


if __name__ == "__main__":
    main()

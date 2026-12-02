"""
Ports Celestial Ascent's Ruined Capital and its three Celestial Sanctums (by lonitys; treated as GNU GPL v3, see
kingdoms/src/main/resources/licenses/celestialascent/NOTICE) into Kingdoms, the way titan_shrine_port.py ports the
titans' shrines, and writes our own void island (the Void Sovereign's crumbling island over the End's void) and the
worldgen files that place all five.

- jaymoskingdoms:ruined_capital/capital: the source's capital block for block. Its three pylons become our
  jaymoskingdoms:imperial_pylon (unlit; their craft/trade/throne kinds are dropped: all three are lit the same way and all
  three open the throne hall), its barrier and Empty Throne move to our namespace, and the relic pedestal (the source's
  relic dealer's work block, which we don't have) becomes a purpur pillar.
- jaymoskingdoms:<boss>_sanctum/sanctum for the astral seraph, nebula leviathan and sun herald: the source's floating
  sanctum islands, their starstone, stardust ore, star crystals and altar moved to our namespace.
- jaymoskingdoms:void_island/island: ours, drawn here (no template in the source, whose Abyss is a dimension): a lens of
  abyssal stone, flat on top and hanging to a point below, threaded with void essence ore.

The templates stay in the source's data version (1.21.1): the game upgrades a template as it loads it.

Run from the project root with the source's templates folder:
    python3 -I kingdoms/tools/celestial_bosses_port.py <celestial ascent>/data/celestialascent/structure
"""
import importlib.util
import json
import math
import os
import random
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
DATA = os.path.join(ROOT, "kingdoms", "src", "main", "resources", "data", "jaymoskingdoms")
NS = "jaymoskingdoms"


def nbt():
    """The NBT reader and writer of tools/church_of_sin_port.py."""
    spec = importlib.util.spec_from_file_location("nbt_port", os.path.join(ROOT, "tools", "church_of_sin_port.py"))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def port(n, path, out, rename):
    """Copies the template at path to out, each block in rename turned to (new name, properties to keep or set)."""
    root = n.load(path)
    renamed = 0
    for entry in root[1]["palette"][1][1]:
        compound = entry[1]
        name = compound["Name"][1]
        if name in rename:
            new, props = rename[name]
            compound["Name"][1] = new
            old = compound.get("Properties", [n.COMPOUND, {}])[1]
            kept = {}
            for key, value in props.items():
                if value is None:
                    if key in old:
                        kept[key] = old[key]
                else:
                    kept[key] = [n.STRING, value]
            if kept:
                compound["Properties"] = [n.COMPOUND, kept]
            elif "Properties" in compound:
                del compound["Properties"]
            renamed += 1
        elif not name.startswith("minecraft:"):
            raise SystemExit("a block from elsewhere in %s: %s" % (path, name))
    n.save(root, out)
    print("wrote %s (%d palette entries renamed)" % (os.path.relpath(out, ROOT), renamed))


def void_island(n, out):
    """Our void island: 41 across, abyssal stone flat on top at y 20, hanging to a point below, with void essence ore."""
    rnd = random.Random(3000)
    size, top, radius = 41, 20, 19.5
    c = size // 2
    palette = ["minecraft:air", NS + ":abyssal_stone", NS + ":void_essence_ore", "minecraft:crying_obsidian", "minecraft:obsidian"]
    blocks = []
    # a wobble on the rim and the underside, from a few low waves
    waves = [(rnd.uniform(0, 6.28), rnd.randint(2, 5), rnd.uniform(0.04, 0.10)) for _ in range(4)]
    for x in range(size):
        for z in range(size):
            dx, dz = x - c, z - c
            ang = math.atan2(dz, dx)
            rim = radius * (1 + sum(a * math.sin(k * ang + p) for p, k, a in waves))
            r = math.hypot(dx, dz) / rim
            if r >= 1.0:
                continue
            surface = top + (1 if rnd.random() < 0.15 and r < 0.85 else 0) - (1 if r > 0.9 else 0)
            depth = int(round(19 * (1 - r ** 1.4) * rnd.uniform(0.85, 1.1))) + 1
            for y in range(max(0, surface - depth), surface + 1):
                inner = y < surface and r < 0.92
                roll = rnd.random()
                if roll < (0.075 if inner else 0.025):
                    state = 2
                elif roll < (0.085 if inner else 0.03):
                    state = 3
                else:
                    state = 1
                blocks.append((x, y, z, state))
    # a ring of obsidian marks where the island's heart is
    for k in range(12):
        a = 2 * math.pi * k / 12
        blocks.append((c + round(math.cos(a) * 4), top, c + round(math.sin(a) * 4), 4))
    height = top + 2
    seen = {}
    for x, y, z, s in blocks:
        seen[(x, y, z)] = s
    root = [n.COMPOUND, {
        "DataVersion": [n.INT, 3955],
        "size": [n.LIST, [n.INT, [[n.INT, size], [n.INT, height], [n.INT, size]]]],
        "palette": [n.LIST, [n.COMPOUND, [[n.COMPOUND, {"Name": [n.STRING, p]}] for p in palette]]],
        "blocks": [n.LIST, [n.COMPOUND, [[n.COMPOUND, {"pos": [n.LIST, [n.INT, [[n.INT, x], [n.INT, y], [n.INT, z]]]], "state": [n.INT, s]}]
            for (x, y, z), s in sorted(seen.items())]]],
        "entities": [n.LIST, [n.END, []]],
    }]
    n.save(root, out)
    print("wrote %s (%d blocks)" % (os.path.relpath(out, ROOT), len(seen)))


def write(path, obj):
    full = os.path.join(DATA, path)
    os.makedirs(os.path.dirname(full), exist_ok=True)
    with open(full, "w", encoding="utf-8", newline="\n") as f:
        f.write(json.dumps(obj, indent=2) + "\n")


def jigsaw(name, height, project, adaptation):
    s = {"type": "minecraft:jigsaw", "biomes": "#%s:has_structure/%s" % (NS, name), "step": "surface_structures",
         "terrain_adaptation": adaptation, "spawn_overrides": {}, "start_pool": "%s:%s" % (NS, name), "size": 1,
         "start_height": {"absolute": height}}
    if project:
        s["project_start_to_heightmap"] = "WORLD_SURFACE_WG"
    s["max_distance_from_center"] = 80
    s["use_expansion_hack"] = False
    return s


def placed(name, template, height, project, adaptation, check, spacing, separation, salt, biomes):
    """An open_sky structure (stars/OpenSkyStructure) round a jigsaw of one template, its pool, set and biome tag."""
    outer = {"type": "%s:open_sky" % NS, "biomes": "#%s:has_structure/%s" % (NS, name), "step": "surface_structures",
             "spawn_overrides": {}, "structure": jigsaw(name, height, project, adaptation)}
    outer.update(check)
    write("worldgen/structure/%s.json" % name, outer)
    write("worldgen/template_pool/%s.json" % name, {"name": "%s:%s" % (NS, name), "fallback": "minecraft:empty", "elements": [
        {"element": {"element_type": "minecraft:single_pool_element", "processors": "minecraft:empty", "projection": "rigid",
                     "location": "%s:%s/%s" % (NS, name, template)}, "weight": 1}]})
    write("worldgen/structure_set/%s.json" % name, {"structures": [{"structure": "%s:%s" % (NS, name), "weight": 1}],
        "placement": {"type": "minecraft:random_spread", "spacing": spacing, "separation": separation, "salt": salt}})
    write("tags/worldgen/biome/has_structure/%s.json" % name, {"values": biomes})


# the Aether's biomes (Jaymo's Powers' tag; optional, so a world without the Aether loads)
AETHER = [{"id": "#jaymospowers:is_aether", "required": False}]
OUTER_END = ["minecraft:end_highlands", "minecraft:end_midlands", "minecraft:end_barrens", "minecraft:small_end_islands"]


def worldgen():
    # the capital stands on the outer islands' high ground, never over the void (the source's could)
    placed("ruined_capital", "capital", -5, True, "beard_thin",
           {"needs": "ground", "reach": 26, "low": 45, "spread": 8}, 28, 12, 715262001, ["minecraft:end_highlands", "minecraft:end_midlands"])
    # the sanctums float in open Aether sky: the seraph's high over the upper islets, the herald's between the lowland
    # tops and the islets, the leviathan's down among the open sky under the islands
    placed("seraph_sanctum", "sanctum", 250, False, "none", {"needs": "open", "reach": 16, "low": 248, "high": 282}, 22, 8, 715263101, AETHER)
    placed("herald_sanctum", "sanctum", 140, False, "none", {"needs": "open", "reach": 16, "low": 138, "high": 172}, 22, 8, 715263103, AETHER)
    placed("leviathan_sanctum", "sanctum", 40, False, "none", {"needs": "open", "reach": 28, "low": 30, "high": 100}, 22, 8, 715263102, AETHER)
    # the void island hangs below the outer islands' tops, clear of them, over the void
    placed("void_island", "island", 18, False, "none", {"needs": "open", "reach": 24, "low": 10, "high": 44}, 30, 12, 715264001, OUTER_END)


def main():
    n = nbt()
    src = sys.argv[1]
    pylon = ("%s:imperial_pylon" % NS, {"lit": "false"})
    port(n, os.path.join(src, "empire", "ruined_capital.nbt"), os.path.join(DATA, "structure", "ruined_capital", "capital.nbt"), {
        "celestialascent:imperial_pylon": pylon,
        "celestialascent:imperial_barrier": ("%s:imperial_barrier" % NS, {}),
        "celestialascent:empty_throne": ("%s:empty_throne" % NS, {"facing": None}),
        "celestialascent:relic_pedestal": ("minecraft:purpur_pillar", {"axis": "y"}),
    })
    for boss in ("seraph", "leviathan", "herald"):
        rename = {"celestialascent:%s" % b: ("%s:%s" % (NS, b), {}) for b in ("starstone", "starlit_starstone", "stardust_ore", "starstone_bricks")}
        rename["celestialascent:star_crystal"] = ("%s:star_crystal" % NS, {"facing": None, "waterlogged": None})
        rename["celestialascent:%s_altar" % boss] = ("%s:%s_altar" % (NS, boss), {"facing": None})
        port(n, os.path.join(src, "stars", "%s_sanctum.nbt" % boss), os.path.join(DATA, "structure", "%s_sanctum" % boss, "sanctum.nbt"), rename)
    void_island(n, os.path.join(DATA, "structure", "void_island", "island.nbt"))
    worldgen()


if __name__ == "__main__":
    main()

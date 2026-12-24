"""Writes the ground of Solmere round its homeland (docs/Hidden-World-Plan.md): the sea its people carved, the big wild
islands past it, and the small island the tower of light stands on.

The homeland itself is a fetched map (SolmereMap, chunks x -1136..911, z -832..1007), so nothing here shapes it: this ground
begins where the map's last chunk ends, and the game leans the sea bed and the land to meet it.

  worldgen/density_function/solmere/*   the Overworld's own shaping, with how far inland a place is (continents) redrawn as
                                        rings round the homeland, and how worn and how ridged it is levelled under the tower
  worldgen/noise_settings/solmere.json, worldgen/material_rule/solmere.json, worldgen/biome/solmere_*.json
  dimension/solmere.json, dimension_type/solmere.json

Its day is tools/gen_far_days.py's. The homeland's place here must match com.jaymospowers.power.zfighter.solmere.Solmere, and
the tower's the fixed placement in kingdoms/.../structure_set/light_tower.json.

Run: python3 tools/gen_solmere.py [path to the 26.3 minecraft jar]  (found in the Gradle caches when left out)
"""
import glob, json, os, sys, zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.join(HERE, "..", "src", "main", "resources", "data", "jaymospowers")
# the homeland's middle (blocks); the carved sea runs out to SEA_TO, and the wild country is all itself from LAND_FROM on
CENTRE = (-112, 88)
SEA_TO, LAND_FROM = 1500, 2100
# how far inland the carved sea is (between the Overworld's shallow sea and its deep: no islet breaks it), and how the wild country's own is drawn: the noise's grain
# (the Overworld's is 0.25: larger is smaller islands), how much land against sea, and how sharply the two part (1: long
# stretches of drowned flats)
SEA, GRAIN, MORE_LAND, PARTED = -0.48, 0.36, 0.06, 1.8
# the tower of light's island: its middle, all land within the first, back to sea by the second
TOWER = (200, -1300)
TOWER_LAND, TOWER_SHORE = 105, 165
TOWER_INLAND, TOWER_EROSION, TOWER_RIDGE = 0.02, 0.5, 0.35
# how hard its ground is held to its own height (the Overworld's is 4 to 6: hills and hollows of 30 blocks)
TOWER_HOLD = 40.0
# and that height, in blocks (the sea's is 62)
TOWER_GROUND = 67
# all land stands this much higher over the sea than the Overworld's, or its flats are half ponds (128 blocks to the unit)
LIFT = 0.05


def jar():
    if len(sys.argv) > 1:
        return sys.argv[1]
    found = glob.glob(os.path.expanduser("~/.gradle/caches/fabric-loom/minecraftMaven/net/minecraft/minecraft-common-deobf/26.3/*.jar"))
    found += glob.glob(os.path.join(HERE, "..", ".gradle", "loom-cache", "**", "minecraft-common*26.3.jar"), recursive=True)
    if not found:
        sys.exit("no 26.3 jar found: run ./gradlew genSources, or pass the jar's path")
    return found[0]


JAR = zipfile.ZipFile(jar())


def vanilla(path):
    return json.loads(JAR.read("data/minecraft/" + path + ".json"))


def write(path, data):
    path = os.path.join(ROOT, path + ".json")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", newline="\n") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


# ---------------------------------------------------------------- density functions

def f(kind, **args):
    return dict({"type": "minecraft:" + kind}, **args)


def both(kind, left, right):
    return f(kind, left=left, right=right)


def away(axis, middle, unit, most):
    """How far along the axis from the middle, in units, squared (held at `most` units)."""
    line = f("gradient", axis=axis, from_coordinate=middle - unit * most, from_value=-float(most), to_coordinate=middle + unit * most, to_value=float(most))
    return f("square", input=line)


def ring(middle, unit, most, zero_at, one_at):
    """0 out to (or from) `zero_at` blocks from the middle, 1 from (or within) `one_at`, by the square of the distance."""
    z, o = (zero_at / unit) ** 2, (one_at / unit) ** 2
    d2 = both("add", away("x", middle[0], unit, most), away("z", middle[1], unit, most))
    return f("clamp", input=both("mul", both("add", d2, -z), 1.0 / (o - z)), min=0.0, max=1.0)


def cached(x):
    return f("cache", input=x)


def lerp(alpha, first, second):
    return f("lerp", alpha=alpha, first=first, second=second)


COPIED = ["chunk_surface_level", "depth", "factor", "final_density", "jaggedness", "offset", "preliminary_surface_level", "ridges_folded", "sloped_cheese"]
OWN = COPIED + ["continents", "erosion", "ridges"]


def ours(tree):
    """The same, reading Solmere's own shaping wherever it read the Overworld's."""
    if isinstance(tree, dict):
        return {ours(k): ours(v) for k, v in tree.items()}
    if isinstance(tree, list):
        return [ours(v) for v in tree]
    if isinstance(tree, str) and tree.startswith("minecraft:overworld/") and tree[len("minecraft:overworld/"):] in OWN:
        return "jaymospowers:solmere/" + tree[len("minecraft:overworld/"):]
    return tree


def shaping():
    for name in COPIED:
        write("worldgen/density_function/solmere/" + name, ours(vanilla("worldgen/density_function/overworld/" + name)))
    tower = "jaymospowers:solmere/tower_island"
    write("worldgen/density_function/solmere/tower_island", cached(ring(TOWER, 100, 3, TOWER_SHORE, TOWER_LAND)))
    noise = f("noise", noise="minecraft:continentalness", shift_x="minecraft:shift_x", shift_z="minecraft:shift_z", xz_scale=GRAIN, y_scale=0.0)
    wild = both("add", MORE_LAND, both("mul", noise, PARTED))
    write("worldgen/density_function/solmere/continents", cached(lerp(tower, lerp(ring(CENTRE, 1000, 8, SEA_TO, LAND_FROM), SEA, wild), TOWER_INLAND)))
    write("worldgen/density_function/solmere/erosion", cached(lerp(tower, "minecraft:overworld/erosion", TOWER_EROSION)))
    write("worldgen/density_function/solmere/ridges", cached(lerp(tower, "minecraft:overworld/ridges", TOWER_RIDGE)))
    for name, flat in (("factor", TOWER_HOLD), ("jaggedness", 0.0)):
        wilds = ours(vanilla("worldgen/density_function/overworld/" + name))["input"]
        write("worldgen/density_function/solmere/" + name, cached(lerp(tower, wilds, flat)))
    offset = ours(vanilla("worldgen/density_function/overworld/offset"))
    inland = f("clamp", input=both("mul", both("add", "jaymospowers:solmere/continents", 0.16), 10.0), min=0.0, max=1.0)
    offset["input"]["second"] = lerp(tower, both("add", offset["input"]["second"], both("mul", inland, LIFT)), (TOWER_GROUND - 128) / 128.0)
    write("worldgen/density_function/solmere/offset", offset)
    # no cave opens under the tower
    density = ours(vanilla("worldgen/density_function/overworld/final_density"))
    whole = density["left"]
    whole["right"] = lerp(tower, whole["right"], 64.0)
    slide = whole["left"]["input"]["input"]["left"]["input"]["second"]
    slide["second"] = lerp(tower, slide["second"], "jaymospowers:solmere/sloped_cheese")
    write("worldgen/density_function/solmere/final_density", density)
    settings = ours(vanilla("worldgen/noise_settings/overworld"))
    settings["material_rule"] = "jaymospowers:solmere"
    write("worldgen/noise_settings/solmere", settings)


# ---------------------------------------------------------------- the ground's top

def ground():
    def when(cond, then):
        return {"type": "minecraft:condition", "if_true": cond, "then_run": then}
    sand = when({"type": "minecraft:biome", "biome_is": ["jaymospowers:solmere_shore", "jaymospowers:solmere_sea"]},
        when({"type": "minecraft:above_preliminary_surface"},
            {"type": "minecraft:sequence", "sequence": [
                when("minecraft:on_floor", "minecraft:overworld/sand_or_sandstone_if_ceiling"),
                when("minecraft:under_floor", "minecraft:overworld/sand_or_sandstone_if_ceiling"),
                when("minecraft:deep_under_floor", {"type": "minecraft:block", "result_state": "minecraft:sandstone"})]}))
    write("worldgen/material_rule/solmere", {"type": "minecraft:sequence", "sequence": ["minecraft:bedrock_floor", sand, "minecraft:overworld"]})


# ---------------------------------------------------------------- its country

def between(low, high):
    return {"type": "minecraft:uniform", "min_inclusive": low, "max_inclusive": high}


def beast(kind, count, weight):
    return {"type": "minecraft:" + kind, "count": count, "weight": weight}


# name: the Overworld's country it is grown like, its water, and the plain animals that live there (Jaymo's Kingdoms adds the rest)
COUNTRY = {
    "sea": ("ocean", "#1f74b8", None),
    "shore": ("beach", "#1f74b8", None),
    "grassland": ("meadow", "#1f74b8", [beast("horse", between(2, 6), 6), beast("goat", between(2, 4), 6), beast("rabbit", between(2, 4), 4)]),
    "wilds": ("dark_forest", "#1b659f", [beast("wolf", 4, 10), beast("pig", 4, 6), beast("fox", between(1, 3), 4)]),
    "giant_pines": ("old_growth_pine_taiga", "#1b659f", [beast("wolf", 4, 12), beast("fox", between(2, 4), 6), beast("rabbit", between(2, 3), 4)]),
    "heights": ("windswept_hills", "#1b659f", [beast("goat", between(2, 5), 12), beast("wolf", between(2, 4), 6)]),
}
SPAWNS = "minecraft:gameplay/natural_mob_spawns"


def country():
    for name, (like, water, animals) in COUNTRY.items():
        biome = vanilla("worldgen/biome/" + like)
        biome["effects"] = dict(biome["effects"], water_color=water)
        # no pool of lava lies open in the woods (one beside the tower would burn its wool)
        biome["features"] = [[feature for feature in step if feature != "minecraft:lake_lava_surface"] for step in biome["features"]]
        if animals is not None:
            biome["attributes"][SPAWNS]["argument"]["spawns_by_category"]["creature"] = animals
        write("worldgen/biome/solmere_" + name, biome)


def world():
    whole = (-2.0, 2.0)

    def place(name, continentalness=whole, erosion=whole, temperature=whole, humidity=whole):
        return {"biome": "jaymospowers:solmere_" + name, "parameters": {
            "temperature": list(temperature), "humidity": list(humidity), "continentalness": list(continentalness), "erosion": list(erosion),
            "weirdness": list(whole), "depth": list(whole), "offset": 0.0}}
    land, high, low = (-0.11, 2.0), (-2.0, -0.35), (-0.35, 2.0)
    write("dimension/solmere", {"type": "jaymospowers:solmere", "generator": {"type": "minecraft:noise", "settings": "jaymospowers:solmere",
        "biome_source": {"type": "minecraft:multi_noise", "biomes": [
            place("sea", (-2.0, -0.19)),
            place("shore", (-0.19, -0.11)),
            place("heights", land, high),
            place("grassland", land, low, humidity=(-2.0, -0.05)),
            place("giant_pines", land, low, (-2.0, 0.0), (-0.05, 2.0)),
            place("wilds", land, low, (0.0, 2.0), (-0.05, 2.0)),
        ]}}})
    kind = vanilla("dimension_type/overworld")
    kind["default_clock"] = "jaymospowers:solmere"
    kind["timelines"] = "#jaymospowers:in_solmere"
    write("dimension_type/solmere", kind)


if __name__ == "__main__":
    shaping()
    ground()
    country()
    world()

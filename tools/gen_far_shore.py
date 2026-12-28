"""Writes the assets and data of the Far Shore's six worlds (com.jaymospowers.power.zfighter.farshore; docs/Far-Shore-Plan.md): their
dimensions, skies and biomes, their loose rocks, their first metals' ingots and still melts, the recipes, and the lang of all of it.
Run from the repository root, then the Tinkering tools, which make the rest of each metal out of these:

    python3 -I tools/gen_far_shore.py && python3 -I tools/tinkering_data.py && python3 -I tools/tinkering_art.py

The ids must match ShoreWorld, FarWorld, Molten and TinkerMaterial.
"""
import json
import os
import shutil
import sys

sys.dont_write_bytecode = True
HERE = os.path.dirname(os.path.abspath(__file__))
os.chdir(os.path.dirname(HERE))
sys.path.insert(0, HERE)

from PIL import Image  # noqa: E402

import gen_farworld as far  # noqa: E402
import gen_ground_rocks as rocks  # noqa: E402

NS, ASSETS, DATA, RES, write = far.NS, far.ASSETS, far.DATA, far.RES, far.write

# world, its name, first metal, its name, the metal's ramp (dark to light), the world's rock (base, fleck)
WORLDS = [
    ("halfday", "Halfday", "duskiron", "Duskiron", [(34, 22, 48), (92, 52, 86), (196, 108, 72), (255, 206, 128)], ((122, 92, 88), (222, 150, 92))),
    ("fathom", "Fathom", "tidesteel", "Tidesteel", [(10, 44, 58), (28, 104, 118), (88, 178, 178), (206, 244, 232)], ((62, 96, 98), (138, 200, 184))),
    ("twain", "Twain", "twinsilver", "Twinsilver", [(52, 58, 62), (118, 138, 128), (190, 190, 176), (252, 236, 224)], ((150, 148, 136), (206, 128, 92))),
    ("cullet", "Cullet", "stormglass", "Stormglass", [(22, 52, 74), (70, 140, 172), (150, 220, 232), (242, 255, 255)], ((206, 190, 150), (170, 236, 240))),
    ("longbone", "Longbone", "marrowsteel", "Marrowsteel", [(70, 22, 24), (146, 82, 70), (214, 188, 158), (252, 242, 222)], ((206, 194, 164), (134, 44, 44))),
    ("works", "the Works", "gearbrass", "Gearbrass", [(48, 30, 12), (128, 88, 30), (206, 158, 62), (255, 226, 142)], ((70, 64, 66), (224, 140, 52))),
]
# sky, haze, the light in the dark places, and each biome's (key, sky, haze, water, warmth); clouds
SKIES = {
    "halfday": ("#241c30", "#8a6a62", 170.0, "#66c8a8a0", [
        ("halfday_night", "Halfday's Night", "#0a0c1c", "#2a3248", "#3a5a8a", -0.5),
        ("halfday_frost", "Halfday's Frost", "#2a2848", "#6a6880", "#3f6a9a", 0.0),
        ("halfday_evening", "Halfday's Evening", "#8a5a72", "#d89a6a", "#4a86a8", 0.7),
        ("halfday_dry", "Halfday's Dry", "#d08a5a", "#e8b078", "#6a9a8a", 1.4),
        ("halfday_noon", "Halfday's Noon", "#f0a050", "#ffd08a", "#8aa070", 2.0)]),
    "fathom": ("#101c1c", "#7fa0a0", 230.0, "#a0c8d8d4", [("fathom", "Fathom", "#5f9aa8", "#8fc0bc", "#1f6a78", 0.8)]),
    "twain": ("#1c1a18", "#9a8878", 1000.0, "#00000000", [
        ("twain_green", "Twain, the Green Land", "#4a5a5c", "#a8a890", "#3f7a9a", 0.8), ("twain_red", "Twain, the Red Land", "#5c4a48", "#b89a80", "#5a7a8a", 1.0)]),
    "cullet": ("#22242c", "#c8b890", 260.0, "#e0585c74", [("cullet", "Cullet", "#7a7a94", "#d0c4a4", "#6ab8c0", 1.8)]),
    "longbone": ("#241414", "#8a6458", 210.0, "#80b88878", [("longbone", "Longbone", "#a06a5a", "#b48a74", "#7a2a2a", 0.9)]),
    "works": ("#241812", "#5a4438", 180.0, "#c0302822", [("works", "The Works", "#4a342a", "#6a4c3a", "#4a4a3a", 1.0)]),
}
ABOUT = {
    "halfday": ("Gravity: like home", "One side burns under a noon that never ends, the other freezes under stars. Between them runs a strip of evening, and people live along it."),
    "fathom": ("Gravity: like home", "All sea. Mats of weed as big as fields drift on it, with trees on them, and the ore is on the drowned peaks far down."),
    "twain": ("Gravity: turns over halfway", "Two lands facing each other across the sky. Go up far enough and up becomes down."),
    "cullet": ("Gravity: like home", "A desert melted to glass by lightning that never stops. The ground hums before each strike. Move."),
    "longbone": ("Gravity: like home", "Hills of hide, ribs like bridges, caves that were never dug. It's the body of something, and it isn't quite dead."),
    "works": ("Gravity: like home", "Halls without end, still running. Nobody is left who knows what it all makes."),
}
MUSIC = {"creative": {"max_delay": 24000, "min_delay": 12000, "sound": "minecraft:music.creative"}, "default": {"max_delay": 24000, "min_delay": 12000, "sound": "minecraft:music.game"}}
# (no night there: anyone tired may lie down)
BED = {"can_set_spawn": "always", "can_sleep": "when_dark", "error_message": {"translate": "block.minecraft.bed.no_sleep"}}


def dimensions():
    write(os.path.join(DATA, "tags", "timeline", "in_far_shore.json"), {"values": ["#minecraft:universal"]})
    for key, *_ in WORLDS:
        ambient, haze, high, cloud, biomes = SKIES[key]
        write(os.path.join(DATA, "dimension", key + ".json"), {"type": NS + ":" + key, "generator": {
            "type": NS + ":far_shore", "world": key, "biomes": [NS + ":" + b[0] for b in biomes]}})
        write(os.path.join(DATA, "dimension_type", key + ".json"), {
            "ambient_light": 0.12 if key in ("works", "longbone") else 0.05,
            "attributes": {
                "minecraft:audio/ambient_sounds": {"mood": {"block_search_extent": 8, "offset": 2.0, "sound": "minecraft:ambient.cave", "tick_delay": 6000}},
                "minecraft:audio/background_music": MUSIC,
                "minecraft:gameplay/bed_rule": BED,
                "minecraft:gameplay/nether_portal_spawns_piglin": False,
                "minecraft:gameplay/respawn_anchor_works": False,
                "minecraft:gameplay/straw_bed_rule": {**BED, "can_set_spawn": "never", "destroy_on_leave": True},
                "minecraft:visual/ambient_light_color": ambient,
                "minecraft:visual/cloud_color": cloud,
                "minecraft:visual/cloud_height": high,
                "minecraft:visual/fog_color": haze,
                "minecraft:visual/sky_color": biomes[len(biomes) // 2][2],
                # (its own sun is drawn by FarShoreSky; ours and its moon are kept under the ground)
                "minecraft:visual/moon_angle": 180.0,
                "minecraft:visual/sun_angle": 180.0,
            },
            "coordinate_scale": 1.0, "default_clock": "minecraft:overworld", "has_ceiling": False, "has_ender_dragon_fight": False, "has_fixed_time": True,
            "has_skylight": True, "height": 384, "infiniburn": "#minecraft:infiniburn_overworld", "logical_height": 384, "min_y": -64,
            "monster_spawn_block_light_limit": 0, "monster_spawn_light_level": 0, "timelines": "#" + NS + ":in_far_shore"})
        for biome, _, sky, fog, water, warm in biomes:
            write(os.path.join(DATA, "worldgen", "biome", biome + ".json"), {
                "attributes": {
                    # (what lives there comes by ShoreLife)
                    "minecraft:gameplay/natural_mob_spawns": {"argument": {"spawn_costs": {}, "spawns_by_category": {c: [] for c in (
                        "ambient", "axolotls", "creature", "misc", "monster", "underground_water_creature", "water_ambient", "water_creature")}}, "modifier": "overlay"},
                    "minecraft:visual/sky_color": sky, "minecraft:visual/fog_color": fog},
                "carvers": [], "downfall": 0.4, "effects": {"water_color": water}, "features": [[] for _ in range(11)],
                "has_precipitation": False, "temperature": warm})


def metals():
    tinkering = os.path.join(ASSETS, "textures", "item", "tinkering")
    molten = os.path.join(ASSETS, "textures", "fluid", "molten")
    hot_path = os.path.join(ASSETS, "items", "hot_ingot.json")
    hot = json.load(open(hot_path))
    cases = hot["model"]["cases"]
    template = next(c for c in cases if c["when"] == "amber_bronze")
    colours_path = os.path.join(ASSETS, "mantle", "colors.json")
    colours = json.load(open(colours_path))
    for _, _, metal, _, ramp, _ in WORLDS:
        far.ramped(Image.open(os.path.join(tinkering, "amethyst_bronze_ingot.png")), ramp).save(os.path.join(tinkering, metal + "_ingot.png"))
        write(os.path.join(ASSETS, "models", "item", "tinkering", metal + "_ingot.json"),
              {"parent": "minecraft:item/generated", "textures": {"layer0": f"{NS}:item/tinkering/{metal}_ingot"}})
        write(os.path.join(ASSETS, "items", metal + "_ingot.json"), {"model": {"type": "minecraft:model", "model": f"{NS}:item/tinkering/{metal}_ingot"}})
        if not any(c["when"] == metal for c in cases):
            cases.append({"when": metal, "model": json.loads(json.dumps(template["model"]).replace("amber_bronze", metal))})
        # the melt: amber bronze's, in its own colours, a little brighter (tinkering_art.py makes the flowing one and the camera's)
        os.makedirs(os.path.join(molten, metal), exist_ok=True)
        far.ramped(Image.open(os.path.join(molten, "amber_bronze", "still.png")), [far.shade(c, 1.12) for c in ramp]).save(os.path.join(molten, metal, "still.png"))
        shutil.copyfile(os.path.join(molten, "amber_bronze", "still.png.mcmeta"), os.path.join(molten, metal, "still.png.mcmeta"))
        colours["material." + NS][metal] = "#%02X%02X%02X" % far.ramp_at(ramp, 0.78)
    for trait, colour in (("duskward", "#E8A060"), ("tidal", "#6FC8C0"), ("twinned", "#D8D0C0"), ("gathering", "#A8F0F8"), ("knitting", "#D89080"), ("wound", "#E8C060")):
        colours["modifier." + NS][trait] = colour
    write(hot_path, hot)
    write(colours_path, colours)


def ground():
    for i, (key, _, metal, _, _, (base, fleck)) in enumerate(WORLDS):
        block = key + "_rock"
        # (in few shades, as vanilla's stone is)
        far.png(far.stone(base, fleck, 200 + i).convert("RGB").quantize(14, dither=Image.Dither.NONE).convert("RGBA"), "block/farworld/" + block)
        rocks.blockstate(block, "rocks", len(rocks.ROCKS), block)
        rocks.models(block, "rocks", len(rocks.ROCKS), f"{NS}:block/farworld/{block}")
        write(os.path.join(ASSETS, "items", block + ".json"), {"model": {"type": "minecraft:model", "model": f"{NS}:block/ground/{block}_1"}})
        rocks.loot(block, f"{NS}:{block}", "rocks", len(rocks.ROCKS))
        write(os.path.join(DATA, "recipe", "farworld", metal + "_ingot.json"), {
            "type": "minecraft:crafting_shaped", "category": "misc", "key": {"R": f"{NS}:{key}_rock", "I": "minecraft:iron_ingot"},
            "pattern": ["RRR", " I "], "result": {"id": f"{NS}:{metal}_ingot"}})


def lang():
    keys = {}
    for key, name, metal, called, _, _ in WORLDS:
        title = name[0].upper() + name[1:]
        keys[f"space.{NS}.dest.{key}"] = title
        keys[f"space.{NS}.{key}.gravity"], keys[f"space.{NS}.{key}.about"] = ABOUT[key]
        keys[f"block.{NS}.{key}_rock"] = ("Works" if key == "works" else name) + " Rock"
        keys[f"item.{NS}.{metal}_ingot"] = called + " Ingot"
        keys[f"material.{NS}.{metal}"] = called
        keys[f"molten.{NS}.{metal}"] = "Molten " + called
        keys[f"jei.{NS}.first_metal.{metal}"] = (f"The first metal of {name}, out on the Far Shore. Tap its stone with a pick to show the ore. Knap this from three of its loose rocks and an "
            "iron ingot; it melts in the smeltery and is cast and forged. A tool with a head of any one of the Far Shore's six metals works the ore of all six.")
        for biome, biome_name, *_ in SKIES[key][4]:
            keys[f"biome.{NS}.{biome}"] = biome_name
    keys[f"message.{NS}.gearbrass.wound"] = "Wound up."
    keys[f"message.{NS}.far_shore.beat"] = "Something far below you beats, once."
    keys[f"screen.{NS}.zfighter_space.far_shore"] = "The Far Shore"
    keys[f"screen.{NS}.zfighter_space.our_sun"] = "Our own sun"
    write(os.path.join(ASSETS, "lang", "parts", "far_shore_worlds.json"), keys)


if __name__ == "__main__":
    dimensions()
    metals()
    ground()
    lang()

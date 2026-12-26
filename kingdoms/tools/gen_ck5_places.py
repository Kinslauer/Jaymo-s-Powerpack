#!/usr/bin/env python3
"""
Convert all ck-5 Bedrock .mcstructure builds from Chims_Knights_updated.mcaddon into Java .nbt structure
templates and write the Mohknee worldgen structure, structure_set and biome tag JSONs.

Never extracts or commits raw Bedrock files. Skips his villagers, iron golem, training dummy, steel scrap/molten
steel, and damage numbers. Uses our own names for clans and places (cr3).

Run from repo root:
    python kingdoms/tools/gen_ck5_places.py
"""
import json
import os
import sys
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
sys.path.insert(0, os.path.join(ROOT, "tools"))
import mcstructure_to_nbt as conv  # noqa: E402

MCADDON = os.environ.get("MCADDON", r"C:\Users\toopo\Downloads\Chims_Knights_updated.mcaddon")
NS = "jaymoskingdoms"
RES = os.path.join(ROOT, "kingdoms", "src", "main", "resources")
DATA = os.path.join(RES, "data", NS)


def own(name: str) -> str:
    return f"{NS}:{name}"


def write_json(path: str, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


def convert_one(z: zipfile.ZipFile, src: str, rel_out: str, banner_color: str = "red"):
    out_path = os.path.join(DATA, "structure", rel_out)
    os.makedirs(os.path.dirname(out_path), exist_ok=True)
    raw = z.read(src)
    nbt = conv.convert_bytes(raw, keep_air=False, banner_color=banner_color, persistent_leaves=True)
    with open(out_path, "wb") as f:
        f.write(nbt)


def convert_all(z: zipfile.ZipFile) -> int:
    count = 0
    # 1. Large fortress -> three variants: crimson clan seat, ebon clan seat, outlaw castle
    for name, color in (
        ("ck5/crimson_clan_fort.nbt", "red"),
        ("ck5/ebon_clan_fort.nbt", "black"),
        ("ck5/outlaw_castle.nbt", "gray"),
    ):
        convert_one(z, "BP/structures/forts/large_yakedo_fort.mcstructure", name, banner_color=color)
        count += 1

    # 2. Japanese castle (keep + walls + corner + gatehouse)
    castle_map = {
        "BP/structures/japanese_castle/japanese_keep_piece.mcstructure": "ck5/castle/keep.nbt",
        "BP/structures/japanese_castle/walls/japanese_gatehouse.mcstructure": "ck5/castle/gatehouse.nbt",
        "BP/structures/japanese_castle/walls/wall1.mcstructure": "ck5/castle/wall1.nbt",
        "BP/structures/japanese_castle/walls/wall2.mcstructure": "ck5/castle/wall2.nbt",
        "BP/structures/japanese_castle/walls/wall3.mcstructure": "ck5/castle/wall3.nbt",
        "BP/structures/japanese_castle/walls/wall_corner.mcstructure": "ck5/castle/wall_corner.nbt",
        "BP/structures/japanese_castle/walls/wall_start.mcstructure": "ck5/castle/wall_start.nbt",
    }
    for src, dst in castle_map.items():
        convert_one(z, src, dst, banner_color="red")
        count += 1

    # 3. War camps (mustering camps for both clans)
    camp_pieces = {
        "BP/structures/japanese_camp/walls/camp_walls1.mcstructure": "walls",
        "BP/structures/japanese_camp/camp_root.mcstructure": "root",
        "BP/structures/japanese_camp/training_range.mcstructure": "training_range",
        "BP/structures/japanese_camp/soldier_tent.mcstructure": "soldier_tent",
        "BP/structures/japanese_camp/stable_module.mcstructure": "stable",
        "BP/structures/japanese_camp/blacksmith_module.mcstructure": "blacksmith",
    }
    for clan, color in (("crimson", "red"), ("ebon", "black")):
        for src, short in camp_pieces.items():
            convert_one(z, src, f"ck5/camp/{clan}_{short}.nbt", banner_color=color)
            count += 1

    # 4. Cemeteries & lone pagoda (+ bamboo patch)
    convert_one(z, "BP/structures/cemeteries/yakedo_cemetery.mcstructure", "ck5/crimson_cemetery.nbt", banner_color="red")
    convert_one(z, "BP/structures/cemeteries/yugure_cemetery.mcstructure", "ck5/ebon_cemetery.nbt", banner_color="black")
    convert_one(z, "BP/structures/cemeteries/ruined_cemetery.mcstructure", "ck5/ruined_cemetery.nbt", banner_color="gray")
    convert_one(z, "BP/structures/knights/lone_pagoda.mcstructure", "ck5/lone_pagoda.nbt", banner_color="red")
    convert_one(z, "BP/structures/knights/bamboo_patch.mcstructure", "ck5/bamboo_patch.nbt", banner_color="red")
    count += 5

    # 5. Blossom village additions: markets, wells, houses, decors (skipping villagers & iron golem!)
    village_map = {
        "BP/structures/japanese_village/town_centers/japanese_market1.mcstructure": "ck5/village/market.nbt",
        "BP/structures/japanese_village/common/well_bottom.mcstructure": "ck5/village/well.nbt",
        "BP/structures/japanese_village/houses/bamboo_strike.mcstructure": "ck5/village/bamboo_strike.nbt",
        "BP/structures/japanese_village/houses/japan_house1.mcstructure": "ck5/village/house.nbt",
        "BP/structures/japanese_village/houses/large_japan_house1.mcstructure": "ck5/village/large_house.nbt",
        "BP/structures/japanese_village/decors/brazier1.mcstructure": "ck5/village/brazier.nbt",
        "BP/structures/japanese_village/decors/hay_stack.mcstructure": "ck5/village/hay_stack.nbt",
        "BP/structures/japanese_village/decors/shrine.mcstructure": "ck5/village/shrine.nbt",
        "BP/structures/japanese_village/plains_lamp_1.mcstructure": "ck5/village/lamp.nbt",
    }
    for src, dst in village_map.items():
        convert_one(z, src, dst, banner_color="red")
        count += 1

    return count


def write_structures():
    sdir = os.path.join(DATA, "worldgen", "structure")
    ssdir = os.path.join(DATA, "worldgen", "structure_set")
    tdir = os.path.join(DATA, "tags", "worldgen", "biome", "has_structure")

    # Biome tags (Mohknee-only: our 5 ck-4 Mohknee biomes)
    write_json(os.path.join(tdir, "mohknee_clan_fort.json"), {
        "replace": False,
        "values": [own("banner_meadows"), own("plume_plains"), own("high_fir_woods")],
    })
    write_json(os.path.join(tdir, "mohknee_wild_ruin.json"), {
        "replace": False,
        "values": [own("high_fir_woods"), own("rimeleaf_woods"), own("spider_lily_vale"), own("banner_meadows")],
    })
    write_json(os.path.join(tdir, "mohknee_war_camp.json"), {
        "replace": False,
        "values": [own("banner_meadows"), own("plume_plains")],
    })

    # 1. Clan forts (crimson & ebon seats)
    for name in ("crimson_clan_fort", "ebon_clan_fort"):
        write_json(os.path.join(sdir, f"{name}.json"), {
            "type": own("ready_steading"),
            "biomes": f"#{own('has_structure/mohknee_clan_fort')}",
            "step": "surface_structures",
            "terrain_adaptation": "beard_box",
            "spawn_overrides": {},
            "templates": [own(f"ck5/{name}")],
            "ground": [0],
            "underfill": True,
        })
    write_json(os.path.join(ssdir, "mohknee_clan_forts.json"), {
        "structures": [
            {"structure": own("crimson_clan_fort"), "weight": 1},
            {"structure": own("ebon_clan_fort"), "weight": 1},
        ],
        "placement": {
            "type": "minecraft:random_spread",
            "spacing": 72,
            "separation": 36,
            "salt": 519283741,
        },
    })

    # 2. Outlaw castle (1-2 on Mohknee; ck-7 puts the warlord in it)
    write_json(os.path.join(sdir, "mohknee_outlaw_castle.json"), {
        "type": own("ready_steading"),
        "biomes": f"#{own('has_structure/mohknee_clan_fort')}",
        "step": "surface_structures",
        "terrain_adaptation": "beard_box",
        "spawn_overrides": {},
        "templates": [own("ck5/outlaw_castle")],
        "ground": [0],
        "underfill": True,
    })
    write_json(os.path.join(ssdir, "mohknee_outlaw_castles.json"), {
        "structures": [{"structure": own("mohknee_outlaw_castle"), "weight": 1}],
        "placement": {
            "type": "minecraft:random_spread",
            "spacing": 110,
            "separation": 60,
            "salt": 519283742,
        },
    })

    # 3. High castle (japanese_castle: keep + gatehouse + walls + corners)
    write_json(os.path.join(sdir, "mohknee_high_castle.json"), {
        "type": own("ready_steading"),
        "biomes": f"#{own('has_structure/mohknee_clan_fort')}",
        "step": "surface_structures",
        "terrain_adaptation": "beard_box",
        "spawn_overrides": {},
        "parts": [
            {"template": own("ck5/castle/keep"), "ground": 0, "dx": 0, "dz": 0},
            {"template": own("ck5/castle/gatehouse"), "ground": 0, "dx": 0, "dz": 40},
            {"template": own("ck5/castle/wall_corner"), "ground": 0, "dx": -24, "dz": 40},
            {"template": own("ck5/castle/wall_corner"), "ground": 0, "dx": 24, "dz": 40},
            {"template": own("ck5/castle/wall1"), "ground": 0, "dx": -14, "dz": 40},
            {"template": own("ck5/castle/wall2"), "ground": 0, "dx": 14, "dz": 40},
        ],
        "underfill": True,
        "together": True,
    })
    write_json(os.path.join(ssdir, "mohknee_high_castles.json"), {
        "structures": [{"structure": own("mohknee_high_castle"), "weight": 1}],
        "placement": {
            "type": "minecraft:random_spread",
            "spacing": 96,
            "separation": 48,
            "salt": 519283743,
        },
    })

    # 4. War camps (crimson & ebon mustering camps)
    for clan in ("crimson", "ebon"):
        write_json(os.path.join(sdir, f"mohknee_war_camp_{clan}.json"), {
            "type": own("ready_steading"),
            "biomes": f"#{own('has_structure/mohknee_war_camp')}",
            "step": "surface_structures",
            "terrain_adaptation": "beard_box",
            "spawn_overrides": {},
            "parts": [
                {"template": own(f"ck5/camp/{clan}_walls"), "ground": 0, "dx": 0, "dz": 0},
                {"template": own(f"ck5/camp/{clan}_root"), "ground": 0, "dx": 0, "dz": 0},
                {"template": own(f"ck5/camp/{clan}_training_range"), "ground": 0, "dx": -15, "dz": -12},
                {"template": own(f"ck5/camp/{clan}_soldier_tent"), "ground": 0, "dx": 15, "dz": -12},
                {"template": own(f"ck5/camp/{clan}_stable"), "ground": 0, "dx": -15, "dz": 12},
                {"template": own(f"ck5/camp/{clan}_blacksmith"), "ground": 0, "dx": 15, "dz": 12},
            ],
            "underfill": True,
            "together": True,
        })
    write_json(os.path.join(ssdir, "mohknee_war_camps.json"), {
        "structures": [
            {"structure": own("mohknee_war_camp_crimson"), "weight": 1},
            {"structure": own("mohknee_war_camp_ebon"), "weight": 1},
        ],
        "placement": {
            "type": "minecraft:random_spread",
            "spacing": 56,
            "separation": 28,
            "salt": 519283744,
        },
    })

    # 5. Ruined cemetery in the wilds
    write_json(os.path.join(sdir, "mohknee_ruined_cemetery.json"), {
        "type": own("ready_steading"),
        "biomes": f"#{own('has_structure/mohknee_wild_ruin')}",
        "step": "surface_structures",
        "terrain_adaptation": "beard_box",
        "spawn_overrides": {},
        "templates": [own("ck5/ruined_cemetery")],
        "ground": [0],
        "underfill": True,
    })
    write_json(os.path.join(ssdir, "mohknee_ruined_cemeteries.json"), {
        "structures": [{"structure": own("mohknee_ruined_cemetery"), "weight": 1}],
        "placement": {
            "type": "minecraft:random_spread",
            "spacing": 44,
            "separation": 20,
            "salt": 519283745,
        },
    })

    # 6. Lone pagoda + bamboo patches in the wilds
    write_json(os.path.join(sdir, "mohknee_lone_pagoda.json"), {
        "type": own("ready_steading"),
        "biomes": f"#{own('has_structure/mohknee_wild_ruin')}",
        "step": "surface_structures",
        "terrain_adaptation": "beard_box",
        "spawn_overrides": {},
        "parts": [
            {"template": own("ck5/lone_pagoda"), "ground": 0, "dx": 0, "dz": 0},
            {"template": own("ck5/bamboo_patch"), "ground": 0, "dx": -34, "dz": -20},
            {"template": own("ck5/bamboo_patch"), "ground": 0, "dx": 34, "dz": 16},
            {"template": own("ck5/bamboo_patch"), "ground": 0, "dx": -22, "dz": 34},
        ],
        "underfill": True,
        "together": True,
    })
    write_json(os.path.join(ssdir, "mohknee_lone_pagodas.json"), {
        "structures": [{"structure": own("mohknee_lone_pagoda"), "weight": 1}],
        "placement": {
            "type": "minecraft:random_spread",
            "spacing": 64,
            "separation": 32,
            "salt": 519283746,
        },
    })


def main():
    with zipfile.ZipFile(MCADDON) as z:
        n = convert_all(z)
    write_structures()
    print(f"ck-5 places generated: {n} converted .nbt structures, 8 ready_steading structures, 6 structure sets.")


if __name__ == "__main__":
    main()

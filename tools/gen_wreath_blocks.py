#!/usr/bin/env python3
"""Generates step 8 assets and data for the Farwatch wreaths:
- 9 star-iron brazier beacons (shared knee-high brazier model + 9 elemental cores, loot tables, survival recipes)
- Star-Iron Citadel Core (star-iron cage model, loot table, survival recipe)
- Solmeri Gilding (16px Reason-style carved gold-on-dark-stone block, loot table, survival recipe)
- Wayfarer's Conduit Staff (16px Reason-style diagonal staff icon, item model, survival recipe)

Run from the repo root: python3 tools/gen_wreath_blocks.py
"""
import json
from pathlib import Path
from PIL import Image

ASSETS = Path("src/main/resources/assets/jaymospowers")
DATA = Path("src/main/resources/data/jaymospowers")

# Same 4-step elemental ramps as gen_sigil_wreaths.py (dark, mid, light, white) + crafting focus item
WREATHS = {
    "verdant_resolve": (("0f3d1f", "2f9a4a", "7fe08a", "e8ffe2"), "minecraft:emerald"),
    "azure_hope": (("0d3566", "2b86e0", "7cc6ff", "eafaff"), "minecraft:prismarine_crystals"),
    "crimson_wrath": (("5a0d08", "d8321f", "ff9a3a", "fff3c4"), "minecraft:blaze_powder"),
    "amber_dread": (("5c4300", "e8b41c", "ffe66b", "fffff0"), "minecraft:lightning_rod"),
    "ochre_avarice": (("4d1503", "c2500f", "ff8a3c", "ffe0bd"), "minecraft:gold_ingot"),
    "indigo_mercy": (("1c1f66", "5560e6", "a5b0ff", "f3f4ff"), "minecraft:breeze_rod"),
    "violet_devotion": (("3a1a63", "9a55e0", "d3a8ff", "fbf3ff"), "minecraft:blue_ice"),
    "ashen_eclipse": (("101015", "3d3947", "8a8399", "e6defa"), "minecraft:echo_shard"),
    "starlight_dawn": (("8a7440", "e8cf8a", "fff2c9", "ffffff"), "minecraft:golden_apple"),
}

# Star-iron ramp (dark indigo-slate metal, no pure black)
STAR_IRON = {"1": "1a1d28", "2": "2a2f40", "3": "41485e", "4": "626b87", "5": "8a94b0"}
# Vanilla-aligned gold ramp (no black outlines)
GOLD = {"a": "5c3c0d", "b": "996717", "c": "d9a326", "d": "f5d24c", "e": "fff29c"}


def paint(rows, palette):
    assert len(rows) == 16 and all(len(r) == 16 for r in rows), [len(r) for r in rows]
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch != ".":
                img.putpixel((x, y), tuple(bytes.fromhex(palette[ch])) + (255,))
    return img


def write_json(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=2) + "\n", encoding="utf-8", newline="\n")


def block_loot(block_id):
    return {
        "type": "minecraft:block",
        "pools": [{
            "rolls": 1,
            "entries": [{"type": "minecraft:item", "name": f"jaymospowers:{block_id}"}],
            "conditions": [{"condition": "minecraft:survives_explosion"}],
        }],
    }


def main():
    tex_block = ASSETS / "textures/block"
    tex_item = ASSETS / "textures/item"
    tex_block.mkdir(parents=True, exist_ok=True)
    tex_item.mkdir(parents=True, exist_ok=True)

    # 1. Shared star-iron brazier textures (hand-crafted 16x16 pixel grids)
    brazier_iron = [
        "4444444444444443",
        "4333333333333322",
        "4353333223335322",
        "4333333223333322",
        "3222222112222221",
        "4444333333334432",
        "4333222222223322",
        "3332222222222321",
        "3322244334422221",
        "3322243223422221",
        "3322232112322221",
        "3222222112222211",
        "4443333223333322",
        "4333333223333221",
        "3222222112222211",
        "2111111111111111",
    ]
    paint(brazier_iron, STAR_IRON).save(tex_block / "wreath_brazier_iron.png")

    brazier_top = [
        "4444444444444443",
        "4544333333334532",
        "4432222222222322",
        "4321111111111222",
        "4321111111111222",
        "4321122222211222",
        "4321121111211222",
        "4321121111211222",
        "4321121111211222",
        "4321121111211222",
        "4321122222211222",
        "4321111111111222",
        "4321111111111222",
        "3322222222222221",
        "3243333333333421",
        "2222222222222211",
    ]
    paint(brazier_top, STAR_IRON).save(tex_block / "wreath_brazier_top.png")

    # 2. Elemental core texture per wreath (clean diamond-faceted glow crystal)
    core_grid = [
        "1111112222111111",
        "1111223333221111",
        "1112334444332111",
        "1123444444443211",
        "1234433443344321",
        "1234334444334321",
        "2344344444434432",
        "2344444444444432",
        "2344444444444432",
        "2344344444434432",
        "1234334444334321",
        "1234433443344321",
        "1123444444443211",
        "1112334444332111",
        "1111223333221111",
        "1111112222111111",
    ]

    # Shared knee-high star-iron brazier model (real silhouette, not a cube)
    write_json(ASSETS / "models/block/wreath_beacon_base.json", {
        "parent": "minecraft:block/block",
        "textures": {
            "iron": "jaymospowers:block/wreath_brazier_iron",
            "top": "jaymospowers:block/wreath_brazier_top",
            "particle": "jaymospowers:block/wreath_brazier_iron",
        },
        "elements": [
            # stepped base plinth
            {"from": [3, 0, 3], "to": [13, 2, 13], "faces": {f: {"texture": "#iron"} for f in ("north", "south", "east", "west", "up", "down")}},
            # central fluted stem
            {"from": [6, 2, 6], "to": [10, 6, 10], "faces": {f: {"texture": "#iron"} for f in ("north", "south", "east", "west")}},
            # bowl floor
            {"from": [3, 6, 3], "to": [13, 8, 13], "faces": {
                "north": {"texture": "#iron"}, "south": {"texture": "#iron"}, "east": {"texture": "#iron"}, "west": {"texture": "#iron"},
                "up": {"texture": "#top"}, "down": {"texture": "#iron"},
            }},
            # four bowl walls
            {"from": [2, 7, 2], "to": [14, 10, 4], "faces": {f: {"texture": "#iron"} for f in ("north", "south", "east", "west", "up", "down")}},
            {"from": [2, 7, 12], "to": [14, 10, 14], "faces": {f: {"texture": "#iron"} for f in ("north", "south", "east", "west", "up", "down")}},
            {"from": [2, 7, 4], "to": [4, 10, 12], "faces": {f: {"texture": "#iron"} for f in ("north", "south", "east", "west", "up", "down")}},
            {"from": [12, 7, 4], "to": [14, 10, 12], "faces": {f: {"texture": "#iron"} for f in ("north", "south", "east", "west", "up", "down")}},
            # floating elemental crystal/flame in the bowl (fullbright)
            {"from": [6, 9, 6], "to": [10, 14, 10], "shade": False, "faces": {f: {"texture": "#core"} for f in ("north", "south", "east", "west", "up", "down")}},
        ],
    })

    for name, (tones, focus) in WREATHS.items():
        bid = f"{name}_beacon"
        paint(core_grid, dict(zip("1234", tones))).save(tex_block / f"wreath_beacon_core_{name}.png")
        write_json(ASSETS / f"models/block/{bid}.json", {
            "parent": "jaymospowers:block/wreath_beacon_base",
            "textures": {"core": f"jaymospowers:block/wreath_beacon_core_{name}"},
        })
        write_json(ASSETS / f"blockstates/{bid}.json", {"variants": {"": {"model": f"jaymospowers:block/{bid}"}}})
        write_json(ASSETS / f"models/item/{bid}.json", {"parent": f"jaymospowers:block/{bid}"})
        write_json(ASSETS / f"items/{bid}.json", {"model": {"type": "minecraft:model", "model": f"jaymospowers:item/{bid}"}})
        write_json(DATA / f"loot_table/blocks/{bid}.json", block_loot(bid))
        write_json(DATA / f"recipe/{bid}.json", {
            "type": "minecraft:crafting_shaped",
            "category": "misc",
            "pattern": [
                " A ",
                "IFI",
                "III",
            ],
            "key": {
                "A": "minecraft:amethyst_shard",
                "F": focus,
                "I": "jaymospowers:star_metal_ingot",
            },
            "result": {"id": f"jaymospowers:{bid}", "count": 1},
        })

    # 3. Star-Iron Citadel Core (cage of star iron + gold trim round a suspended starlight heart)
    core_frame_pal = {**STAR_IRON, **GOLD}
    core_frame = [
        "cccc44444444cccc",
        "cdcb43333334bcdb",
        "ccba32222223abcc",
        "cbaa21111112aabc",
        "4321111111111234",
        "4321123443211234",
        "4321134dd4311234",
        "432114deed411234",
        "432114deed411234",
        "4321134dd4311234",
        "4321123443211234",
        "4321111111111234",
        "bbaa21111112aabb",
        "bcba32222223abcb",
        "bdcb32222223bcdb",
        "bbbb22222222bbbb",
    ]
    paint(core_frame, core_frame_pal).save(tex_block / "citadel_core_frame.png")
    paint(core_grid, dict(zip("1234", WREATHS["starlight_dawn"][0]))).save(tex_block / "citadel_core_heart.png")

    write_json(ASSETS / "models/block/citadel_core.json", {
        "parent": "minecraft:block/block",
        "textures": {
            "frame": "jaymospowers:block/citadel_core_frame",
            "heart": "jaymospowers:block/citadel_core_heart",
            "particle": "jaymospowers:block/citadel_core_frame",
        },
        "elements": [
            # bottom and top plinths
            {"from": [0, 0, 0], "to": [16, 3, 16], "faces": {f: {"texture": "#frame"} for f in ("north", "south", "east", "west", "up", "down")}},
            {"from": [0, 13, 0], "to": [16, 16, 16], "faces": {f: {"texture": "#frame"} for f in ("north", "south", "east", "west", "up", "down")}},
            # four star-iron corner pillars
            {"from": [0, 3, 0], "to": [3, 13, 3], "faces": {f: {"texture": "#frame"} for f in ("north", "south", "east", "west")}},
            {"from": [13, 3, 0], "to": [16, 13, 3], "faces": {f: {"texture": "#frame"} for f in ("north", "south", "east", "west")}},
            {"from": [0, 3, 13], "to": [3, 13, 16], "faces": {f: {"texture": "#frame"} for f in ("north", "south", "east", "west")}},
            {"from": [13, 3, 13], "to": [16, 13, 16], "faces": {f: {"texture": "#frame"} for f in ("north", "south", "east", "west")}},
            # suspended glowing starlight heart
            {"from": [4, 4, 4], "to": [12, 12, 12], "shade": False, "faces": {f: {"texture": "#heart"} for f in ("north", "south", "east", "west", "up", "down")}},
        ],
    })
    write_json(ASSETS / "blockstates/citadel_core.json", {"variants": {"": {"model": "jaymospowers:block/citadel_core"}}})
    write_json(ASSETS / "models/item/citadel_core.json", {"parent": "jaymospowers:block/citadel_core"})
    write_json(ASSETS / "items/citadel_core.json", {"model": {"type": "minecraft:model", "model": "jaymospowers:item/citadel_core"}})
    write_json(DATA / "loot_table/blocks/citadel_core.json", block_loot("citadel_core"))
    write_json(DATA / "recipe/citadel_core.json", {
        "type": "minecraft:crafting_shaped",
        "category": "misc",
        "pattern": [
            "MIM",
            "INI",
            "MIM",
        ],
        "key": {
            "M": "jaymospowers:meteoric_iron",
            "I": "jaymospowers:star_metal_ingot",
            "N": "minecraft:nether_star",
        },
        "result": {"id": "jaymospowers:citadel_core", "count": 1},
    })

    # 4. Solmeri Gilding (gold architectural inlay over dark star-carved stone, clean 16px Reason style)
    gild_grid = [
        "eddddddddddddddc",
        "dcbbbbbbbbbbbbba",
        "db122222222221ba",
        "db21aaccddcaa1ba",
        "db2a32222223ab2a",
        "db2c22cdec22cb2a",
        "db2c2cd22dc2cb2a",
        "db2d2ce22ec2db2a",
        "db2d2ce22ec2db2a",
        "db2c2cd22dc2cb2a",
        "db2c22cdec22cb2a",
        "db2a32222223ab2a",
        "db21aaccddcaa1ba",
        "db122222222221ba",
        "dbbbbbbbbbbbbbba",
        "caaaaaaaaaaaaaaa",
    ]
    paint(gild_grid, core_frame_pal).save(tex_block / "solmeri_gilding.png")
    write_json(ASSETS / "models/block/solmeri_gilding.json", {
        "parent": "minecraft:block/cube_all",
        "textures": {"all": "jaymospowers:block/solmeri_gilding"},
    })
    write_json(ASSETS / "blockstates/solmeri_gilding.json", {"variants": {"": {"model": "jaymospowers:block/solmeri_gilding"}}})
    write_json(ASSETS / "models/item/solmeri_gilding.json", {"parent": "jaymospowers:block/solmeri_gilding"})
    write_json(ASSETS / "items/solmeri_gilding.json", {"model": {"type": "minecraft:model", "model": "jaymospowers:item/solmeri_gilding"}})
    write_json(DATA / "loot_table/blocks/solmeri_gilding.json", block_loot("solmeri_gilding"))
    write_json(DATA / "recipe/solmeri_gilding.json", {
        "type": "minecraft:crafting_shaped",
        "category": "building",
        "pattern": [
            " G ",
            "GIG",
            " G ",
        ],
        "key": {
            "G": "minecraft:gold_ingot",
            "I": "jaymospowers:star_metal_ingot",
        },
        "result": {"id": "jaymospowers:solmeri_gilding", "count": 8},
    })

    # 5. Wayfarer's Conduit Staff (16x16 diagonal Reason-style icon: star-iron shaft, gold collar, indigo Mercy head)
    mercy = dict(zip("pqrs", WREATHS["indigo_mercy"][0]))
    staff_pal = {**STAR_IRON, **GOLD, **mercy}
    staff_grid = [
        "...........pp...",
        "..........pqsp..",
        ".........pqrrsp.",
        ".........prrqrp.",
        "........pqrqrqp.",
        "........pqpqqp..",
        "........cdpp....",
        ".......43cb.....",
        "......432a......",
        ".....4321.......",
        "....4321........",
        "...4321.........",
        "..4321..........",
        ".cd21...........",
        ".cb1............",
        ".a..............",
    ]
    paint(staff_grid, staff_pal).save(tex_item / "wayfarer_staff.png")
    write_json(ASSETS / "models/item/wayfarer_staff.json", {
        "parent": "minecraft:item/handheld",
        "textures": {"layer0": "jaymospowers:item/wayfarer_staff"},
    })
    write_json(ASSETS / "items/wayfarer_staff.json", {"model": {"type": "minecraft:model", "model": "jaymospowers:item/wayfarer_staff"}})
    write_json(DATA / "recipe/wayfarer_staff.json", {
        "type": "minecraft:crafting_shaped",
        "category": "equipment",
        "pattern": [
            " AM",
            " BA",
            "I  ",
        ],
        "key": {
            "A": "minecraft:amethyst_shard",
            "M": "jaymospowers:meteoric_iron",
            "B": "minecraft:breeze_rod",
            "I": "jaymospowers:star_metal_ingot",
        },
        "result": {"id": "jaymospowers:wayfarer_staff", "count": 1},
    })
    print("Generated all step 8 wreath blocks, staff, models, loot tables and recipes.")


if __name__ == "__main__":
    main()

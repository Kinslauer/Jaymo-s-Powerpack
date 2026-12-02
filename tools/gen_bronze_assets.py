"""Generate the bronze panoply asset files for mythos-k1."""
import json
import os

ROOT = "C:/Users/toopo/wt/mythos-k1"
KINGDOMS_RES = os.path.join(ROOT, "kingdoms", "src", "main", "resources")
ASSETS = os.path.join(KINGDOMS_RES, "assets", "jaymoskingdoms")
DATA = os.path.join(KINGDOMS_RES, "data", "jaymoskingdoms")
NS = "jaymoskingdoms"

def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", newline="\n") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")

PIECES = ["helmet", "chestplate", "leggings", "boots"]
SET_NAMES = {
    "crested_bronze": {
        "helmet": "Crested Bronze Helm",
        "chestplate": "Crested Bronze Cuirass",
        "leggings": "Crested Bronze Skirt",
        "boots": "Crested Bronze Greaves",
    },
    "heavy_bronze": {
        "helmet": "Heavy Bronze Helm",
        "chestplate": "Heavy Bronze Cuirass",
        "leggings": "Heavy Bronze Tassets",
        "boots": "Heavy Bronze Sabatons",
    },
}

lang = {}

# 1. Item models and item files
for set_name in SET_NAMES:
    for piece in PIECES:
        item_id = f"{set_name}_{piece}"
        lang[f"item.{NS}.{item_id}"] = SET_NAMES[set_name][piece]
        write(os.path.join(ASSETS, "models", "item", f"{item_id}.json"), {
            "parent": "minecraft:item/generated",
            "textures": {"layer0": f"{NS}:item/{item_id}"}
        })
        write(os.path.join(ASSETS, "items", f"{item_id}.json"), {
            "model": {"type": "minecraft:model", "model": f"{NS}:item/{item_id}"}
        })

# 2. Equipment JSON files
for set_name in SET_NAMES:
    write(os.path.join(ASSETS, "equipment", f"{set_name}.json"), {
        "layers": {
            "humanoid": [{"texture": f"{NS}:{set_name}"}],
            "humanoid_leggings": [{"texture": f"{NS}:{set_name}"}]
        }
    })

# 3. Armory JSON files (3D models - head only)
for set_name in SET_NAMES:
    crest_height = 4 if set_name == "crested_bronze" else 6
    model = {
        "texture_size": [64, 64],
        "cloth_texture_size": [64, 32],
        "cloth_color": 0xB87333,
        "pieces": [
            {
                "slot": "head",
                "bone": "head",
                "layer": "main",
                "pos": [-6, -8, -6],
                "size": [12, 4, 12],
                "uv": [0, 0]
            },
            {
                "slot": "head",
                "bone": "head",
                "layer": "main",
                "pos": [-7, -5, -7],
                "size": [14, 1, 14],
                "uv": [0, 12]
            },
            {
                "slot": "head",
                "bone": "head",
                "layer": "main",
                "pos": [-1, -8 - crest_height, -5],
                "size": [2, crest_height, 10],
                "uv": [0, 20]
            },
            {
                "slot": "head",
                "bone": "head",
                "layer": "main",
                "pos": [-5, -6, -6],
                "size": [10, 3, 1],
                "uv": [16, 20]
            },
        ]
    }
    write(os.path.join(ASSETS, "armory", f"{set_name}.json"), model)

# 4. Recipe files
RECIPE_KEYS = {
    "X": "minecraft:copper_ingot",
    "L": "minecraft:leather",
}
RECIPES = {
    "helmet": ["LLL", "LXL"],
    "chestplate": ["L L", "LXL", "LLL"],
    "leggings": ["LXL", "L L", "L L"],
    "boots": ["L L", "X X"],
}
TAG_MAP = {
    "helmet": "head_armor",
    "chestplate": "chest_armor",
    "leggings": "leg_armor",
    "boots": "foot_armor",
}
tag_values = {
    "head_armor": [],
    "chest_armor": [],
    "leg_armor": [],
    "foot_armor": [],
}

for set_name in SET_NAMES:
    for piece, pattern in RECIPES.items():
        item_id = f"{set_name}_{piece}"
        recipe = {
            "type": "minecraft:crafting_shaped",
            "category": "equipment",
            "key": dict(RECIPE_KEYS),
            "pattern": pattern,
            "result": {"id": f"{NS}:{item_id}"}
        }
        write(os.path.join(DATA, "recipe", f"{item_id}.json"), recipe)
        tag_values[TAG_MAP[piece]].append(f"{NS}:{item_id}")

# 5. Tag files: use tools/add_bronze_tags.py instead (don't overwrite existing tag files)

# 6. Lang file
write(os.path.join(ASSETS, "lang", "parts", "bronze.json"), lang)

print("Generated all asset files")
print(f"Lang keys: {len(lang)}")
for k in sorted(lang.keys()):
    print(f"  {k}: {lang[k]}")

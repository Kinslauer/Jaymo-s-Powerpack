"""Add the bronze panoply items to the existing armour slot tag files."""
import json
import os

ROOT = "C:/Users/toopo/wt/mythos-k1"
TAGS_DIR = os.path.join(ROOT, "kingdoms", "src", "main", "resources", "data", "minecraft", "tags", "item")

ADDITIONS = {
    "head_armor.json": ["jaymoskingdoms:crested_bronze_helmet", "jaymoskingdoms:heavy_bronze_helmet"],
    "chest_armor.json": ["jaymoskingdoms:crested_bronze_chestplate", "jaymoskingdoms:heavy_bronze_chestplate"],
    "leg_armor.json": ["jaymoskingdoms:crested_bronze_leggings", "jaymoskingdoms:heavy_bronze_leggings"],
    "foot_armor.json": ["jaymoskingdoms:crested_bronze_boots", "jaymoskingdoms:heavy_bronze_boots"],
}

for filename, items in ADDITIONS.items():
    path = os.path.join(TAGS_DIR, filename)
    with open(path) as f:
        data = json.load(f)
    values = data.get("values", [])
    for item in items:
        if item not in values:
            values.append(item)
    data["values"] = values
    with open(path, "w", newline="\n") as f:
        json.dump(data, f, indent=2)
        f.write("\n")
    print(f"Updated {filename}: added {len(items)} items")

print("Done")

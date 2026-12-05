"""Build the inhabited terrace over the low western steps of each vanilla Ancient City centre."""
import json
from pathlib import Path

from small_structures import Grid, Tag, nbt, template

DATA = Path(__file__).resolve().parents[1] / "kingdoms/src/main/resources/data"
NS = DATA / "jaymoskingdoms"


def save_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2) + "\n", encoding="utf-8")


def vector(kind, values):
    return Tag(nbt.LIST, (kind, [Tag(kind, v) for v in values]))


def resident(x, z, role, title):
    return Tag(nbt.COMPOUND, {
        "pos": vector(nbt.DOUBLE, (x + .5, 11., z + .5)),
        "blockPos": vector(nbt.INT, (x, 11, z)),
        "nbt": Tag(nbt.COMPOUND, {
            "id": Tag(nbt.STRING, "jaymoskingdoms:folk"),
            "role": Tag(nbt.INT, role),
            "CustomName": Tag(nbt.STRING, title),
            "Tags": vector(nbt.STRING, ["deepborn_landing"]),
            "Silent": Tag(nbt.BYTE, 1),
            "PersistenceRequired": Tag(nbt.BYTE, 1),
        }),
    })


def house(grid, z, workstation, bed_color):
    for x in range(4, 10):
        for row in range(7):
            for y in range(11, 16):
                edge = x in (4, 9) or row in (0, 6)
                block = "polished_deepslate" if edge else "air"
                if y == 15:
                    block = "deepslate_tile_slab"
                elif x == 4 and row == 3 and y <= 12:
                    block = "air"
                elif y == 12 and row in (1, 5) and x == 4:
                    block = "iron_bars"
                grid.put(x, y, z + row, block)
    grid.put(8, 11, z + 1, workstation)
    grid.put(6, 11, z + 5, "soul_lantern")
    for row, part in [(3, "foot"), (4, "head")]:
        grid.put(8, 11, z + row, bed_color + "_bed", {"facing": "south", "part": part})


def build():
    grid = Grid(10, 16, 39)
    for z in range(2, 39):
        for x in range(10):
            for y in range(8, 11):
                grid.put(x, y, z, "gray_wool" if x in (2, 3) and y == 10 else "deepslate_bricks")
            for y in range(11, 15):
                grid.clear(x, y, z)
    for z, work, color in [(3, "stonecutter", "gray"), (11, "loom", "cyan"),
                            (23, "smoker", "brown"), (31, "cartography_table", "blue")]:
        house(grid, z, work, color)
    # At the central crossing, descend west to meet the original city's steps.
    for x in range(3):
        for z in range(19, 22):
            y = 7 + x
            grid.put(x, y, z, "deepslate_brick_stairs", {"facing": "east"})
            for above in range(y + 1, 11):
                grid.clear(x, above, z)
    grid.put(5, 11, 16, "suspicious_gravel", data={
        "id": Tag(nbt.STRING, "minecraft:brushable_block"),
        "LootTable": Tag(nbt.STRING, "jaymoskingdoms:archaeology/listening_streets")})
    # These three door fittings survive in chronological order along the lane.
    grid.put(3, 13, 5, "bell", {"attachment": "single_wall", "facing": "east"})
    grid.put(4, 13, 13, "gray_wool")
    grid.put(3, 13, 13, "bell", {"attachment": "single_wall", "facing": "east"})
    grid.put(4, 12, 25, "chiseled_deepslate")
    for z, lines in [(7, ["QUARRY LANDING", "Hands free?", "Face a neighbour.", "Ask with a palm."]),
                     (15, ["MENDERS", "Chest: kin", "Sweep: passage", "Palms apart: watch"]),
                     (27, ["COMMON KITCHEN", "Palm up: where?", "Hand low: before?", "Hand high: I tell."]),
                     (35, ["WATCH ROOM", "Keep the hands", "of your neighbour", "in sight."])]:
        grid.put(3, 12, z, "spruce_wall_sign", {"facing": "west"}, {
            "id": Tag(nbt.STRING, "minecraft:sign"),
            "front_text": Tag(nbt.COMPOUND, {"messages": vector(nbt.STRING, lines),
                                            "has_glowing_text": Tag(nbt.BYTE, 1)}),
        })
    grid.entities.extend([resident(6, 6, 9, "Quarry Keeper"), resident(6, 14, 5, "Wool Mender"),
                          resident(6, 34, 4, "Landing Watcher")])
    root = template(grid)
    for entry in root["palette"].v[1]:
        state = entry.v
        state["id"] = state.pop("Name")
        if "Properties" in state:
            state["properties"] = state.pop("Properties")
    nbt.save(str(NS / "structure/deepborn/listening_streets.nbt"), root)
    # The first element supplies every vanilla connector. The terrace fits inside
    # its bounding box, so attached walls and roads retain their original space.
    def piece(location, processor):
        return dict(element_type="minecraft:single_pool_element", location=location,
                    processors=processor, projection="rigid")
    streets = piece("jaymoskingdoms:deepborn/listening_streets", "minecraft:empty")
    starts = []
    for i in range(1, 4):
        center = piece(f"minecraft:ancient_city/city_center/city_center_{i}", "minecraft:ancient_city_start_degradation")
        starts.append(dict(weight=1, element=dict(element_type="minecraft:list_pool_element",
                                                  projection="rigid", elements=[center, streets])))
    save_json(DATA / "minecraft/worldgen/template_pool/ancient_city/city_center.json",
              dict(fallback="minecraft:empty", elements=starts))
    save_json(NS / "loot_table/archaeology/listening_streets.json",
              dict(type="minecraft:archaeology", pools=[dict(rolls=1, entries=[
                  dict(type="minecraft:item", name="minecraft:friend_pottery_sherd")])]))


if __name__ == "__main__":
    build()

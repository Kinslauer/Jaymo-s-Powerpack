"""Ports Mythos & Mortals' minotaur arena (MIT, see licenses/mythos-and-mortals) to Kingdoms' minotaur hall.

    python3 -I tools/port_minotaur_hall.py <path to>/mythosmortals-1.0.4-1.20.1.jar

Reads `data/mythosmortals/structures/minotaur_arena.nbt` out of the jar (never runs it) and writes
`kingdoms/src/main/resources/data/jaymoskingdoms/structure/minotaur_hall/hall.nbt`:
- Mythos' marble blocks become Jaymo's Kitchen's marble (golden marble its gold-veined marble), its amphorae Kitchen's.
- Its centaur banners carry our horseman pattern (Mythos' banner art isn't ported).
- Its one data marker ("mob:mythosmortals:minotaur") becomes air with our hall minotaur stood on that spot.
- Its decorated pots hold our hall loot (loot_table/chests/minotaur_hall.json).
Everything else (layout, vanilla blocks, skulls, candles, the 39x7x39 room) is as Mythos built it.
"""
import importlib.util
import os
import sys
import tempfile
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "kingdoms", "src", "main", "resources", "data", "jaymoskingdoms", "structure", "minotaur_hall", "hall.nbt")

_spec = importlib.util.spec_from_file_location("illager_sites_port", os.path.join(ROOT, "tools", "illager_sites_port.py"))
nbt = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(nbt)
Tag = nbt.Tag

BLOCKS = {
    "mythosmortals:marble_pillar": "jaymoskitchen:marble_pillar",
    "mythosmortals:smooth_marble": "jaymoskitchen:smooth_marble",
    "mythosmortals:marble_bricks": "jaymoskitchen:marble_bricks",
    "mythosmortals:smooth_golden_marble": "jaymoskitchen:gold_veined_marble",
    "mythosmortals:greek_amphora": "jaymoskitchen:amphora",
}
PROPERTIES = {"jaymoskitchen:amphora": {"sealed": "false"}}
PATTERNS = {"mythosmortals:centaur": "jaymoskingdoms:horseman"}
MARKER = "mob:mythosmortals:minotaur"
MOB = "jaymoskingdoms:hall_minotaur"
LOOT = "jaymoskingdoms:chests/minotaur_hall"


def main(jar):
    with tempfile.TemporaryDirectory() as tmp:
        with zipfile.ZipFile(jar) as z:
            z.extract("data/mythosmortals/structures/minotaur_arena.nbt", tmp)
        root = nbt.load(os.path.join(tmp, "data/mythosmortals/structures/minotaur_arena.nbt"))

    palette = root["palette"].v[1]
    for entry in palette:
        name = entry.v["Name"].v
        if name in BLOCKS:
            entry.v["Name"] = Tag(nbt.STRING, BLOCKS[name])
            if BLOCKS[name] in PROPERTIES:
                entry.v["Properties"] = Tag(nbt.COMPOUND, {k: Tag(nbt.STRING, v) for k, v in PROPERTIES[BLOCKS[name]].items()})
        elif name.startswith("mythosmortals:"):
            raise SystemExit("no stand-in for " + name)
    air = next(i for i, e in enumerate(palette) if e.v["Name"].v == "minecraft:air")

    stood = []
    for block in root["blocks"].v[1]:
        b = block.v
        data = b.get("nbt")
        if data is None:
            continue
        d = data.v
        kind = d["id"].v
        if kind == "minecraft:structure_block":
            if d.get("metadata") is None or d["metadata"].v != MARKER:
                raise SystemExit("unknown marker " + str(d.get("metadata") and d["metadata"].v))
            b["state"] = Tag(nbt.INT, air)
            del b["nbt"]
            stood.append([p.v for p in b["pos"].v[1]])
        elif kind == "minecraft:banner":
            for pattern in d["patterns"].v[1]:
                old = pattern.v["pattern"].v
                if old not in PATTERNS:
                    raise SystemExit("no stand-in for banner pattern " + old)
                pattern.v["pattern"] = Tag(nbt.STRING, PATTERNS[old])
        elif kind == "minecraft:decorated_pot":
            d["LootTable"] = Tag(nbt.STRING, LOOT)

    entities = root["entities"].v[1]
    for x, y, z in stood:
        pos = Tag(nbt.LIST, (nbt.DOUBLE, [Tag(nbt.DOUBLE, x + 0.5), Tag(nbt.DOUBLE, float(y)), Tag(nbt.DOUBLE, z + 0.5)]))
        entities.append(Tag(nbt.COMPOUND, {
            "blockPos": Tag(nbt.LIST, (nbt.INT, [Tag(nbt.INT, x), Tag(nbt.INT, y), Tag(nbt.INT, z)])),
            "pos": pos,
            "nbt": Tag(nbt.COMPOUND, {"id": Tag(nbt.STRING, MOB), "Pos": pos, "PersistenceRequired": Tag(nbt.BYTE, 1)}),
        }))
    root["entities"] = Tag(nbt.LIST, (nbt.COMPOUND, entities))
    nbt.save(OUT, root)
    print(OUT, "minotaurs stood:", stood)


if __name__ == "__main__":
    main(sys.argv[1])

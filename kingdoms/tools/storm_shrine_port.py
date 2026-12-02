"""
Ports Celestial Ascent's storm shrine (by lonitys; treated as GNU GPL v3, see
kingdoms/src/main/resources/licenses/celestialascent/NOTICE) into Kingdoms as jaymoskingdoms:storm_shrine.

The template is kept block for block; only its altar changes namespace (celestialascent:storm_altar becomes
jaymoskingdoms:storm_altar, titans/StormAltarBlock). The file stays in its own data version (1.21.1): the game upgrades a
template as it loads it.

Run from the project root with the source's template:
    python3 -I kingdoms/tools/storm_shrine_port.py <celestial ascent>/data/celestialascent/structure/shrines/storm_shrine.nbt
"""
import importlib.util
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
OUT = os.path.join(ROOT, "kingdoms", "src", "main", "resources", "data", "jaymoskingdoms", "structure", "storm_shrine", "shrine.nbt")
RENAME = {"celestialascent:storm_altar": "jaymoskingdoms:storm_altar"}


def nbt():
    """The NBT reader and writer of tools/church_of_sin_port.py."""
    spec = importlib.util.spec_from_file_location("nbt_port", os.path.join(ROOT, "tools", "church_of_sin_port.py"))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def main():
    n = nbt()
    root = n.load(sys.argv[1])
    renamed = 0
    for entry in root[1]["palette"][1][1]:
        name = entry[1]["Name"]
        if name[1] in RENAME:
            name[1] = RENAME[name[1]]
            renamed += 1
        elif not name[1].startswith("minecraft:"):
            raise SystemExit("a block from elsewhere in the shrine: " + name[1])
    n.save(root, OUT)
    print("wrote %s (%d block renamed)" % (os.path.relpath(OUT, ROOT), renamed))


if __name__ == "__main__":
    main()

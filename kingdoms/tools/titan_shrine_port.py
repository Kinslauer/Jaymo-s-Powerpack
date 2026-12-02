"""
Ports Celestial Ascent's frost, tide and magma shrines (by lonitys; treated as GNU GPL v3, see
kingdoms/src/main/resources/licenses/celestialascent/NOTICE) into Kingdoms as jaymoskingdoms:<element>_shrine, the way
storm_shrine_port.py ports the storm shrine.

Each template is kept block for block; only its altar changes namespace (celestialascent:<element>_altar becomes
jaymoskingdoms:<element>_altar, titans/TitanAltarBlock). The file stays in its own data version (1.21.1): the game
upgrades a template as it loads it.

Run from the project root with the source's templates folder:
    python3 -I kingdoms/tools/titan_shrine_port.py <celestial ascent>/data/celestialascent/structure/shrines
"""
import importlib.util
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
OUT = os.path.join(ROOT, "kingdoms", "src", "main", "resources", "data", "jaymoskingdoms", "structure")
ELEMENTS = ("frost", "tide", "magma")


def nbt():
    """The NBT reader and writer of tools/church_of_sin_port.py."""
    spec = importlib.util.spec_from_file_location("nbt_port", os.path.join(ROOT, "tools", "church_of_sin_port.py"))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def port(n, folder, element):
    root = n.load(os.path.join(folder, element + "_shrine.nbt"))
    rename = {"celestialascent:%s_altar" % element: "jaymoskingdoms:%s_altar" % element}
    renamed = 0
    for entry in root[1]["palette"][1][1]:
        name = entry[1]["Name"]
        if name[1] in rename:
            name[1] = rename[name[1]]
            renamed += 1
        elif not name[1].startswith("minecraft:"):
            raise SystemExit("a block from elsewhere in the %s shrine: %s" % (element, name[1]))
    out = os.path.join(OUT, element + "_shrine", "shrine.nbt")
    os.makedirs(os.path.dirname(out), exist_ok=True)
    n.save(root, out)
    print("wrote %s (%d block renamed)" % (os.path.relpath(out, ROOT), renamed))


def main():
    n = nbt()
    for element in ELEMENTS:
        port(n, sys.argv[1], element)


if __name__ == "__main__":
    main()

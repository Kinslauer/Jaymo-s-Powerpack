#!/usr/bin/env python3
# Finds loot "condition" fields that name a predicate file nobody ships.
"""Checks every data JSON for a loot condition written as a bare name ("condition": "minecraft:survives_explosion").

In 26.3 a pool's, entry's or function's "condition" is an object, {"type": "minecraft:survives_explosion"}. A bare
name there is read as a link to a predicate file (data/<ns>/predicate/<path>.json); when no such file exists the
server can't load its registries and won't start ("Unbound values in registry ... minecraft:predicate").

    python3 tools/predicate_check.py          exit 1 and list the files when any are found
    python3 tools/predicate_check.py --fix    rewrite them as {"type": ...} objects
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SOURCES = ["src/main/resources", "kingdoms/src/main/resources", "kitchen/src/main/resources", "ports"]
# the predicate files 26.3 itself ships (data/minecraft/predicate/ in the game jar)
VANILLA = {"minecraft:tool/can_silk_touch", "minecraft:tool/can_shear", "minecraft:block/fast_cooking"}
# keys only a pool, entry or function has: an old-style condition object ({"condition": "minecraft:x", ...} in a
# "conditions" list) has none of them, and Fabric's load conditions use "fabric:" names
OWNER_KEYS = ("rolls", "entries", "type", "function")


def json_files():
    for src in SOURCES:
        yield from (p for p in (ROOT / src).rglob("*.json") if "/data/" in p.as_posix())


def known_predicates():
    known = set(VANILLA)
    for p in json_files():
        rel = p.as_posix().split("/data/", 1)[1]
        ns, kind, path = (rel.split("/", 2) + ["", ""])[:3]
        if kind == "predicate":
            known.add(f"{ns}:{path[:-5]}")
    return known


def bare(node, known, out):
    if isinstance(node, dict):
        v = node.get("condition")
        if isinstance(v, str) and not v.startswith("fabric:") and v not in known and any(k in node for k in OWNER_KEYS):
            out.append(v)
        for x in node.values():
            bare(x, known, out)
    elif isinstance(node, list):
        for x in node:
            bare(x, known, out)
    return out


def main():
    fix = "--fix" in sys.argv
    known = known_predicates()
    found = []
    for p in json_files():
        try:
            names = bare(json.loads(p.read_text(encoding="utf-8")), known, [])
        except (ValueError, OSError):
            continue
        if not names:
            continue
        found.append((p.relative_to(ROOT).as_posix(), names))
        if fix:
            text = p.read_text(encoding="utf-8")
            for n in set(names):
                text = re.sub(r'("condition"\s*:\s*)"' + re.escape(n) + '"', r'\1{ "type": "' + n + '" }', text)
            json.loads(text)
            p.write_text(text, encoding="utf-8", newline="")
    if found and not fix:
        print(f"Loot conditions written as a bare name the server can't find ({len(found)} files; the server won't "
              f"start). Write them as {{\"type\": \"<name>\"}} (python3 tools/predicate_check.py --fix):")
        for rel, names in found:
            print(f"  {rel}: {', '.join(sorted(set(names)))}")
        return 1
    print(f"Fixed {len(found)} files." if fix else "Loot conditions: all fine.")
    return 0


if __name__ == "__main__":
    sys.exit(main())

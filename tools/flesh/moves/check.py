#!/usr/bin/env python3
"""Checks the rows of these files against the source they name (classes, fields, constants, how many things a method or record
takes), and that their sums can be read. Nothing is run.

    python check.py <a checkout of the version> [file.json ...]"""
import json
import pathlib
import re
import sys

root = pathlib.Path(sys.argv[1])
here = pathlib.Path(__file__).resolve().parent
files = [pathlib.Path(f) for f in sys.argv[2:]] or sorted(here.glob("*.json"))
WHERE = [root / m / "src" / s / "java" for m in ("", "kitchen", "kingdoms", "tinkering") for s in ("main", "client")]
texts, bad, WORDS = {}, [], {"t", "now", "id", "pi", "min", "max", "sin", "cos", "abs", "floor", "clamp", "ease"}


def text(name):
    name = name.split("$")[0]
    if name not in texts:
        found = [w / (name.replace(".", "/") + ".java") for w in WHERE]
        texts[name] = next((f.read_text(encoding="utf-8") for f in found if f.exists()), None)
    return texts[name]


def count(inside):
    inside = re.sub(r"<[^<>]*>", "", re.sub(r"<[^<>]*>", "", inside)).strip()
    return inside.count(",") + 1 if inside else 0


def takes(source, head):
    return [count(m[1]) for m in re.finditer(head + r"\s*\(((?:[^()]|\([^()]*\))*)\)", source)]


def look(row, v):
    def no(why):
        bad.append(f"{row}: {why}")
    if isinstance(v, list):
        for each in v:
            look(row, each)
        return
    if isinstance(v, str) and v.startswith("="):
        for word in re.findall(r"[A-Za-z]\w*", v.replace("{name}", "").replace("{NAME}", "")):
            if word not in WORDS:
                no(f"no {word} in {v}")
        if v.count("(") != v.count(")"):
            no(f"brackets in {v}")
    if not isinstance(v, dict):
        return
    for field in ("attach", "put", "state", "field", "enum"):
        if field in v and "{" not in v[field]:
            kind, _, name = v[field].rpartition(".")
            source = text(kind)
            if kind.startswith("net.minecraft"):
                continue
            if source is None:
                no(f"no class {kind}")
            elif not re.search(r"\b" + re.escape(name) + r"\b", source):
                no(f"no {name} in {kind}")
    if "call" in v and "on" not in v and not v["call"].startswith("net.minecraft"):
        kind, _, name = v["call"].rpartition(".")
        source = text(kind)
        n = len(v.get("with", []))
        if source is None:
            no(f"no class {kind}")
        elif n not in takes(source, r"\bstatic\b[^;={]*?\b" + re.escape(name)):
            no(f"no static {v['call']} of {n}")
    if "make" in v and not v["make"].startswith(("net.minecraft", "java")):
        source = text(v["make"])
        name = re.split(r"[.$]", v["make"])[-1]
        n = len(v.get("with", []))
        if source is None:
            no(f"no class {v['make']}")
        elif n not in takes(source, r"\b(?:record\s+)?" + name) :
            no(f"no {v['make']} of {n}")
    for key, each in v.items():
        look(row, each)


seen = set()
for file in files:
    for row in json.loads(file.read_text(encoding="utf-8")):
        name = row.get("class") or row.get("act")
        if name in seen:
            bad.append(f"{name}: twice")
        seen.add(name)
        if "class" in row and text(row["class"]) is None:
            bad.append(f"{name}: no such class")
        if not row.get("why") and not row.get("steps") and not row.get("names") and not row.get("keys"):
            bad.append(f"{name}: no steps and no why")
        look(name, row)
print(len(seen), "rows;", len(bad), "wrong")
print("\n".join(bad))
sys.exit(bool(bad))

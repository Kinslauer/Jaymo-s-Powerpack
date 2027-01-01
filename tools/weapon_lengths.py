"""Measures how far each weapon's tip is drawn from the hand, for the new fight's blade (fight/Style).

    python tools/weapon_lengths.py             # rewrites assets/jaymospowers/fight/weapon_lengths.json

Reads every item model of ours, the eastern arms of Jaymo's Kingdoms (KINGDOMS), vanilla's and Balkon's WeaponMod's (from Gradle's caches: build once first), lays it in
the right hand by its third-person display, and writes the distance from the hand to its top in blocks at a player's
size. Items drawn by code (the trident) aren't in the file: they take their style's length.
"""
import glob
import io
import json
import math
import os
import re
import sys
import zipfile

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, "..", "src", "main", "resources", "assets")
OUT = os.path.join(ASSETS, "jaymospowers", "fight", "weapon_lengths.json")
KINGDOMS_ASSETS = os.path.join(HERE, "..", "kingdoms", "src", "main", "resources", "assets")
# Kingdoms' arms that are measured: the arms of the east and those that came with them (Kingdoms' EasternArms).
KINGDOMS = re.compile(r"_(katana|tachi|odachi|wakizashi|ninjato|naginata|yari|jian|dao|dadao|sai|scimitar|arming_sword|bardiche|scythe|bo_staff|kanabo)$|^bo_staff$|^bosun_anchor$")
CACHE = os.path.expanduser("~/.gradle/caches")
PLAYER_SCALE = 0.9375
WORDS = re.compile(r"sword|axe|dagger|mace|hammer|spear|halberd|glaive|staff|rapier|knife|blade|pike|katana|sickle|flail|club|lance|falchion|sab(er|re)|"
                   r"cutlass|scythe|cleaver|claymore|kunai|hatchet|javelin|scimitar|machete|estoc|sai|maul|partisan|naginata|bardiche|corbin|tanto|dirk")
NOT = re.compile(r"pickaxe|spawn_egg|_head$|waxed|_tip$|schematic|sulfur_spike|^jaymospowers:held/")
JARS = []


def read(ns, path):
    for assets in (ASSETS, KINGDOMS_ASSETS):
        file = os.path.join(assets, ns, path)
        if os.path.isfile(file):
            with open(file, "rb") as f:
                return f.read()
    for jar in JARS:
        try:
            return jar.read("assets/%s/%s" % (ns, path))
        except KeyError:
            pass
    return None


def split(name):
    return name.split(":") if ":" in name else ("minecraft", name)


def model(name):
    """The model with its parents' textures, display and elements filled in."""
    ns, path = split(name)
    raw = read(ns, "models/%s.json" % path)
    if raw is None:
        return {}
    data = json.loads(raw)
    parent = data.get("parent")
    if not parent or "builtin" in parent:
        return data
    base = model(parent)
    out = dict(base)
    for part in ("textures", "display"):
        out[part] = {**base.get(part, {}), **data.get(part, {})}
    if "elements" in data:
        out["elements"] = data["elements"]
    return out


def held(node):
    """The model an item definition draws in the right hand of a body standing still, or None if code draws it."""
    if isinstance(node, str):
        return node
    kind = node.get("type", "").replace("minecraft:", "")
    if kind == "model":
        return node["model"]
    if kind == "select":
        if "display_context" in node.get("property", ""):
            for case in node["cases"]:
                when = case["when"]
                if "thirdperson_righthand" in ([when] if isinstance(when, str) else when):
                    return held(case["model"])
        return held(node["fallback"] if "fallback" in node else node["cases"][0]["model"])
    if kind == "condition":
        return held(node["on_false"])
    if kind == "range_dispatch":
        return held(node["fallback"] if "fallback" in node else node["entries"][0]["model"])
    if kind == "composite":
        return held(node["models"][0])
    return None


def turn(v, angles):
    """v turned by a display's rotation (about z, then y, then x)."""
    x, y, z = v
    a, b, c = (math.radians(q) for q in angles)
    x, y = x * math.cos(c) - y * math.sin(c), x * math.sin(c) + y * math.cos(c)
    x, z = x * math.cos(b) + z * math.sin(b), -x * math.sin(b) + z * math.cos(b)
    y, z = y * math.cos(a) - z * math.sin(a), y * math.sin(a) + z * math.cos(a)
    return x, y, z


def points(data):
    """The model's corners, or its sprite's painted pixels, in model pixels; and whether it's a sprite."""
    if "elements" in data:
        out = []
        for element in data["elements"]:
            for i in range(8):
                p = [element["to" if i >> k & 1 else "from"][k] for k in range(3)]
                rotation = element.get("rotation")
                if rotation and "axis" in rotation:
                    origin = rotation["origin"]
                    angles = [0, 0, 0]
                    angles["xyz".index(rotation["axis"])] = rotation["angle"]
                    q = turn([p[k] - origin[k] for k in range(3)], angles)
                    p = [q[k] + origin[k] for k in range(3)]
                out.append(p)
        return out, False
    texture = data.get("textures", {}).get("layer0")
    if isinstance(texture, dict):
        texture = texture.get("sprite")
    raw = texture and read(split(texture)[0], "textures/%s.png" % split(texture)[1])
    if not raw:
        return [], True
    image = Image.open(io.BytesIO(raw)).convert("RGBA")
    size = image.size[0]
    alpha = image.getchannel("A").load()
    step = 16 / size
    return [((x + 0.5) * step, 16 - (y + 0.5) * step, 8) for x in range(size) for y in range(size) if alpha[x, y] > 25], True


def length(ns, path):
    """Blocks from the hand to the item's tip, or None if its model can't be read."""
    raw = read(ns, "items/%s.json" % path)
    name = raw and held(json.loads(raw)["model"])
    if not name:
        return None
    data = model(name)
    shape, sprite = points(data)
    if not shape:
        return None
    display = data.get("display", {}).get("thirdperson_righthand", {})
    move, scale = display.get("translation", [0, 0, 0]), display.get("scale", [1, 1, 1])
    placed = []
    for p in shape:
        v = turn([(p[k] - 8) * scale[k] for k in range(3)], display.get("rotation", [0, 0, 0]))
        placed.append([v[k] + move[k] for k in range(3)])
    placed.sort(key=lambda q: -q[1])
    top = placed[:max(1, len(placed) // 25) if sprite else 1]
    tip = [sum(q[k] for q in top) / len(top) for k in range(3)]
    return round(math.dist(tip, (0, 0, 0)) / 16 * PLAYER_SCALE, 2)


def main():
    for pattern in ("fabric-loom/**/minecraft-merged-deobf-26.3.jar", "modules-2/**/balkons-weaponmod-legacy-Fabric-26.3-*.jar"):
        found = [f for f in glob.glob(os.path.join(CACHE, pattern), recursive=True) if "sources" not in f]
        if not found:
            sys.exit("No %s in Gradle's caches: build once first." % pattern)
        JARS.append(zipfile.ZipFile(found[0]))
    ours = os.path.join(ASSETS, "jaymospowers", "items")
    names = {"jaymospowers:" + os.path.relpath(os.path.join(d, f), ours)[:-5].replace(os.sep, "/") for d, _, files in os.walk(ours) for f in files}
    for jar in JARS:
        for entry in jar.namelist():
            match = re.fullmatch(r"assets/([a-z_]+)/items/(.+)\.json", entry)
            if match:
                names.add("%s:%s" % match.groups())
    theirs = os.path.join(KINGDOMS_ASSETS, "jaymoskingdoms", "items")
    chosen = {"jaymoskingdoms:" + f[:-5] for f in os.listdir(theirs) if KINGDOMS.search(f[:-5])}
    names |= chosen
    out = {}
    for name in sorted(names):
        if name in chosen or WORDS.search(name.split(":")[1]) and not NOT.search(name):
            blocks = length(*name.split(":"))
            if blocks is not None and blocks >= 0.3:
                out[name] = min(blocks, 2.4)
    with open(OUT, "w", encoding="utf-8", newline="\n") as f:
        f.write("{\n" + ",\n".join("\t%s: %s" % (json.dumps(k), v) for k, v in out.items()) + "\n}\n")
    print(len(out), "weapons measured")


if __name__ == "__main__":
    main()

"""The fishing villages' shore things (Kingdoms' ShoreThings): Feudal Chronicles' basket, fishing net and boiling pot, by
Tanner Staheli, ported by permission.

    python -I tools/feudal_shore.py <unzipped feudal_chronicles jar>

Copies their models (geometry unchanged) and art into our namespace (models/block/shore, textures/block/shore). The art
they draw on that Feudal ships as its own repaint of vanilla's (the cauldron, the composter, the flower pot) comes with them,
so they look as Feudal drew them; planks stay vanilla's. Writes blockstates, items, names, recipes, loot and tags.
Idempotent: run it again and nothing changes.
"""
import json
import os
import sys

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, "..", "kingdoms", "src", "main", "resources")
ASSETS = os.path.join(RES, "assets", "jaymoskingdoms")
DATA = os.path.join(RES, "data")
NS = "jaymoskingdoms:"
MODELS = ["basket", "basket2", "basket3", "basket4", "fishing_net", "boiling_pot", "boiling_pot_hanging"]
KEEP_VANILLA = {"block/oak_planks", "block/spruce_planks"}


def save(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    text = json.dumps(obj, indent=2) + "\n"
    if os.path.isfile(path) and open(path, encoding="utf8").read() == text:
        return
    with open(path, "w", encoding="utf8", newline="\n") as f:
        f.write(text)


def few_colours(im, most=80, to=64):
    if len({p for p in im.getdata() if p[3]}) <= most:
        return im
    alpha = im.getchannel("A")
    out = im.convert("RGB").quantize(to, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.NONE).convert("RGBA")
    out.putalpha(alpha)
    return out


def add_tag(rel, values):
    path = os.path.join(DATA, rel + ".json")
    raw = open(path, "rb").read() if os.path.isfile(path) else b""
    d = json.loads(raw) if raw else {"replace": False, "values": []}
    for v in values:
        if v not in d["values"]:
            d["values"].append(v)
    nl = "\r\n" if b"\r\n" in raw else "\n"
    text = json.dumps(d, indent=2).replace("\n", nl) + nl
    if raw.decode("utf8") != text:
        with open(path, "w", encoding="utf8", newline="") as f:
            f.write(text)


def main(feudal):
    root = os.path.join(feudal, "assets")
    out_tex = os.path.join(ASSETS, "textures", "block", "shore")
    os.makedirs(out_tex, exist_ok=True)

    def texture(ref):
        ns, _, path = ref.rpartition(":")
        ns = ns or "minecraft"
        if ns == "minecraft" and path in KEEP_VANILLA:
            return "minecraft:" + path
        name = os.path.basename(path)
        im = Image.open(os.path.join(root, ns, "textures", path + ".png")).convert("RGBA")
        im.putalpha(im.getchannel("A").point(lambda a: 255 if a >= 128 else 0))
        im = few_colours(im)
        dst = os.path.join(out_tex, name + ".png")
        if not (os.path.isfile(dst) and Image.open(dst).convert("RGBA").tobytes() == im.tobytes()):
            im.save(dst)
        return NS + "block/shore/" + name

    for m in MODELS:
        d = json.load(open(os.path.join(root, "feudal_chronicles", "models", "block", m + ".json"), encoding="utf8"))
        for k in ("credit", "format_version", "groups"):
            d.pop(k, None)
        d["textures"] = {k: v if v.startswith("#") else texture(v) for k, v in d.get("textures", {}).items()}
        # (faces Feudal left on "#missing", hidden ones in the pot's lid, would draw the missing texture: they go)
        for e in d.get("elements", []):
            e["faces"] = {f: v for f, v in e["faces"].items() if v["texture"].lstrip("#") in d["textures"]}
        save(os.path.join(ASSETS, "models", "block", "shore", m + ".json"), d)

    shore = NS + "block/shore/"
    save(os.path.join(ASSETS, "blockstates", "basket.json"), {"variants": {
        "count=%d" % n: {"model": shore + ("basket" if n == 1 else "basket%d" % n)} for n in range(1, 5)}})
    turn = {"north": 90, "east": 0, "south": 270, "west": 180}
    save(os.path.join(ASSETS, "blockstates", "fishing_net.json"), {"variants": {
        "facing=%s,upper=%s" % (f, u): dict({"model": shore + "fishing_net"}, **({"y": y} if y else {}))
        for u in ("false", "true") for f, y in turn.items()}})
    save(os.path.join(ASSETS, "blockstates", "boiling_pot.json"), {"variants": {
        "hanging=false": {"model": shore + "boiling_pot"}, "hanging=true": {"model": shore + "boiling_pot_hanging"}}})
    for name in ("basket", "fishing_net", "boiling_pot"):
        save(os.path.join(ASSETS, "items", name + ".json"), {"model": {"type": "minecraft:model", "model": shore + name}})
    save(os.path.join(ASSETS, "lang", "parts", "shore.json"), {
        "block.jaymoskingdoms.basket": "Basket", "block.jaymoskingdoms.fishing_net": "Fishing Net",
        "block.jaymoskingdoms.boiling_pot": "Boiling Pot", "container.jaymoskingdoms.boiling_pot": "Boiling Pot"})

    loot = os.path.join(DATA, "jaymoskingdoms", "loot_table", "blocks")
    # (a basket stack drops each of its baskets; a net drops from the half broken, the other going with it, so once)
    save(os.path.join(loot, "basket.json"), {"type": "minecraft:block", "pools": [{"entries": [{"type": "minecraft:item", "modifier": [
        {"type": "minecraft:set_count", "condition": {"type": "minecraft:match_block", "blocks": NS + "basket", "state": {"count": str(n)}}, "count": n}
        for n in range(2, 5)] + [{"type": "minecraft:explosion_decay"}], "name": NS + "basket"}], "rolls": 1}], "random_sequence": NS + "blocks/basket"})
    save(os.path.join(loot, "fishing_net.json"), {"type": "minecraft:block", "pools": [{"condition": {"type": "minecraft:survives_explosion"},
        "entries": [{"type": "minecraft:item", "name": NS + "fishing_net"}], "rolls": 1}], "random_sequence": NS + "blocks/fishing_net"})
    save(os.path.join(loot, "boiling_pot.json"), {"type": "minecraft:block", "pools": [{"condition": {"type": "minecraft:survives_explosion"},
        "entries": [{"type": "minecraft:item", "name": NS + "boiling_pot"}], "rolls": 1}], "random_sequence": NS + "blocks/boiling_pot"})

    recipes = os.path.join(DATA, "jaymoskingdoms", "recipe", "shore")
    # (Feudal's own recipes, our names)
    save(os.path.join(recipes, "basket.json"), {"type": "minecraft:crafting_shapeless", "category": "misc",
        "ingredients": ["minecraft:composter"], "result": {"count": 4, "id": NS + "basket"}})
    save(os.path.join(recipes, "fishing_net.json"), {"type": "minecraft:crafting_shaped", "category": "misc",
        "pattern": ["/#/", "/ /"], "key": {"#": "minecraft:string", "/": "minecraft:stick"}, "result": {"count": 1, "id": NS + "fishing_net"}})
    save(os.path.join(recipes, "boiling_pot.json"), {"type": "minecraft:crafting_shaped", "category": "misc",
        "pattern": ["/", "#", "W"], "key": {"/": "minecraft:iron_chain", "#": "minecraft:smoker", "W": "minecraft:water_bucket"},
        "result": {"count": 1, "id": NS + "boiling_pot"}})
    add_tag("minecraft/tags/block/mineable/axe", [NS + "basket", NS + "fishing_net"])
    add_tag("minecraft/tags/block/mineable/pickaxe", [NS + "boiling_pot"])


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    main(sys.argv[1])

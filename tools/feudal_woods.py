"""Paper walls, sliding doors and tansu in every wood (Kingdoms' BlossomWoods): Feudal Chronicles' shoji and tansu, by
Tanner Staheli, ported by permission.

    python -I tools/feudal_woods.py <unzipped feudal_chronicles jar>

For each of its eleven woods: the paper wall (a pane) in its three patterns, the sliding door and the tansu, with their
models and art; and for its six woods of its own, their planks, with stairs and slabs. Where Feudal draws a vanilla wood
(its own repaint of oak's planks, say), ours draws vanilla's, so a wall matches the planks it is built with. Its torn and
aged paper, its open frames, trapdoors, double and triple doors and other door patterns are left out.
Writes blockstates, models, items, art, names, recipes, loot and tags. Idempotent: run it again and nothing changes.
"""
import json
import os
import re
import sys

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, "..", "kingdoms", "src", "main", "resources")
ASSETS = os.path.join(RES, "assets", "jaymoskingdoms")
DATA = os.path.join(RES, "data")
NS = "jaymoskingdoms:"
FC = "feudal_chronicles:"

# ours, Feudal's, the vanilla wood it is (None: a wood of Feudal's own), its name, and (its own) the dye its planks are stained with
WOODS = [
    ("oak", "oak", "oak", "Oak", None),
    ("birch", "birch", "birch", "Birch", None),
    ("mangrove", "mangrove", "mangrove", "Mangrove", None),
    ("bamboo", "bamboo", "bamboo", "Bamboo", None),
    ("cherry", "sakura", "cherry", "Cherry", None),
    ("black_pine", "black_pine", None, "Black Pine", "black_dye"),
    ("keyaki", "keyaki", None, "Keyaki", "orange_dye"),
    ("kiso", "kiso", None, "Kiso Cypress", "brown_dye"),
    ("red_maple", "bloodgood", None, "Red Maple", "red_dye"),
    ("dark_cedar", "dark_cedar", None, "Dark Cedar", "gray_dye"),
    ("weeping_willow", "weeping_willow", None, "Weeping Willow", "cyan_dye"),
]
PATTERNS = [("", "Paper Wall"), ("checkered_", "Checkered Paper Wall"), ("paly_", "Striped Paper Wall")]


class Port:
    def __init__(self, feudal):
        self.src = os.path.join(feudal, "assets", "feudal_chronicles")
        self.rename = {}  # feudal wood name -> ours, in paths
        for ours, fc, vanilla, _, _ in WOODS:
            self.rename[fc] = ours
        self.vanilla = {fc: vanilla for _, fc, vanilla, _, _ in WOODS if vanilla}
        self.done = set()

    def ours(self, path):
        """A Feudal path (block/x/name) with its wood named as ours names it."""
        head, _, name = path.rpartition("/")
        for fc, ours in self.rename.items():
            if name.startswith(fc + "_") and fc != ours:
                name = ours + name[len(fc):]
                break
        return (head + "/" if head else "") + name

    def texture(self, ref):
        if not ref.startswith(FC):
            return ref
        path = ref[len(FC):]
        m = re.fullmatch(r"block/([a-z_]+)_planks", path)
        if m and m.group(1) in self.vanilla:
            return "minecraft:block/" + self.vanilla[m.group(1)] + "_planks"
        kind, _, rest = path.partition("/")
        out = kind + "/woods/" + self.ours(rest)
        png = os.path.join(self.src, "textures", path + ".png")
        dst = os.path.join(ASSETS, "textures", out + ".png")
        if dst not in self.done:
            self.done.add(dst)
            os.makedirs(os.path.dirname(dst), exist_ok=True)
            im = Image.open(png).convert("RGBA")
            im.putalpha(im.getchannel("A").point(lambda a: 255 if a >= 128 else 0))
            save_png(few_colours(im), dst)
        return NS + out

    def model(self, ref):
        """Our copy of Feudal's model {@code ref} (and of its parents and art), by reference."""
        if not ref.startswith(FC):
            return ref
        path = ref[len(FC):]
        kind, _, rest = path.partition("/")
        out = kind + "/woods/" + self.ours(rest)
        dst = os.path.join(ASSETS, "models", out + ".json")
        if dst not in self.done:
            self.done.add(dst)
            d = json.load(open(os.path.join(self.src, "models", path + ".json"), encoding="utf8"))
            d.pop("credit", None)
            d.pop("format_version", None)
            if "parent" in d:
                d["parent"] = self.model(d["parent"])
            if "textures" in d:
                d["textures"] = {k: self.texture(v) if not v.startswith("#") else v for k, v in d["textures"].items()}
            save(dst, d)
        return NS + out

    def state(self, name):
        return json.load(open(os.path.join(self.src, "blockstates", name + ".json"), encoding="utf8"))


def save(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    text = json.dumps(obj, indent=2, ensure_ascii=False) + "\n"
    if os.path.isfile(path) and open(path, encoding="utf8").read() == text:
        return
    with open(path, "w", encoding="utf8", newline="\n") as f:
        f.write(text)


def few_colours(im, most=80, to=64):
    """{@code im} in at most {@code most} colours, as the pack's art keeps to (tools/art_audit.py): its nearest {@code to}, undithered."""
    if len({p for p in im.getdata() if p[3]}) <= most:
        return im
    alpha = im.getchannel("A")
    rgb = im.convert("RGB").quantize(to, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.NONE).convert("RGB")
    out = rgb.convert("RGBA")
    out.putalpha(alpha)
    return out


def save_png(im, path):
    if os.path.isfile(path):
        old = Image.open(path).convert("RGBA")
        if old.size == im.size and old.tobytes() == im.tobytes():
            return
    im.save(path)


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


def item(name, model):
    save(os.path.join(ASSETS, "items", name + ".json"), {"model": {"type": "minecraft:model", "model": model}})


def loot(name, pools):
    save(os.path.join(DATA, "jaymoskingdoms", "loot_table", "blocks", name + ".json"),
         {"type": "minecraft:block", "pools": pools, "random_sequence": NS + "blocks/" + name})


def drops_self(name):
    loot(name, [{"condition": {"type": "minecraft:survives_explosion"}, "entries": [{"type": "minecraft:item", "name": NS + name}], "rolls": 1}])


def recipe(name, d):
    save(os.path.join(DATA, "jaymoskingdoms", "recipe", "woods", name + ".json"), d)


def shaped(pattern, key, result, count=1, category="building"):
    return {"type": "minecraft:crafting_shaped", "category": category, "pattern": pattern, "key": key,
            "result": {"count": count, "id": NS + result}}


def main(feudal):
    port = Port(feudal)
    lang = {}
    walls, doors, tansus, planks, stairs, slabs = [], [], [], [], [], []
    for ours, fc, vanilla, label, dye in WOODS:
        plank = "minecraft:" + vanilla + "_planks" if vanilla else NS + ours + "_planks"

        # its own planks, stairs and slabs
        if vanilla is None:
            tex = port.texture(FC + "block/" + fc + "_planks")
            p, st, sl = ours + "_planks", ours + "_stairs", ours + "_slab"
            save(os.path.join(ASSETS, "models", "block", "woods", p + ".json"), {"parent": "minecraft:block/cube_all", "textures": {"all": tex}})
            for suffix, parent in (("", "minecraft:block/stairs"), ("_inner", "minecraft:block/inner_stairs"), ("_outer", "minecraft:block/outer_stairs")):
                save(os.path.join(ASSETS, "models", "block", "woods", st + suffix + ".json"),
                     {"parent": parent, "textures": {"bottom": tex, "top": tex, "side": tex}})
            for suffix, parent in (("", "minecraft:block/slab"), ("_top", "minecraft:block/slab_top")):
                save(os.path.join(ASSETS, "models", "block", "woods", sl + suffix + ".json"),
                     {"parent": parent, "textures": {"bottom": tex, "top": tex, "side": tex}})
            save(os.path.join(ASSETS, "blockstates", p + ".json"), {"variants": {"": {"model": NS + "block/woods/" + p}}})
            save(os.path.join(ASSETS, "blockstates", st + ".json"), stair_states(NS + "block/woods/" + st))
            save(os.path.join(ASSETS, "blockstates", sl + ".json"), {"variants": {
                "type=bottom": {"model": NS + "block/woods/" + sl}, "type=top": {"model": NS + "block/woods/" + sl + "_top"},
                "type=double": {"model": NS + "block/woods/" + p}}})
            for n in (p, st, sl):
                item(n, NS + "block/woods/" + n)
            lang["block.jaymoskingdoms." + p] = label + " Planks"
            lang["block.jaymoskingdoms." + st] = label + " Stairs"
            lang["block.jaymoskingdoms." + sl] = label + " Slab"
            drops_self(p)
            drops_self(st)
            loot(sl, [{"bonus_rolls": 0.0, "entries": [{"type": "minecraft:item", "name": NS + sl, "functions": [
                {"function": "minecraft:set_count", "add": False, "count": 2.0,
                 "conditions": [{"condition": "minecraft:block_state_property", "block": NS + sl, "properties": {"type": "double"}}]},
                {"function": "minecraft:explosion_decay"}]}], "rolls": 1.0}])
            recipe(p, shaped(["PPP", "PDP", "PPP"], {"P": "#minecraft:planks", "D": "minecraft:" + dye}, p, 8))
            recipe(st, shaped(["P  ", "PP ", "PPP"], {"P": NS + p}, st, 4))
            recipe(sl, shaped(["PPP"], {"P": NS + p}, sl, 6))
            planks.append(NS + p)
            stairs.append(NS + st)
            slabs.append(NS + sl)

        # the paper wall, in each pattern: a pane
        for pat, what in PATTERNS:
            name = ours + "_" + pat + "shoji"
            state = port.state(fc + "_" + pat + "shoji_frame")
            parts = []
            for part in state["multipart"]:
                when = dict(part.get("when", {}))
                if when.pop("damaged", "1") != "1" or when.pop("aged", "false") != "false":
                    continue
                apply = dict(part["apply"])
                apply["model"] = port.model(apply["model"])
                parts.append({"when": when, "apply": apply} if when else {"apply": apply})
            save(os.path.join(ASSETS, "blockstates", name + ".json"), {"multipart": parts})
            pane = port.texture(FC + "block/shoji_frame/" + fc + "_" + pat + "shoji_frame")
            save(os.path.join(ASSETS, "models", "item", "woods", name + ".json"), {"parent": "minecraft:item/generated", "textures": {"layer0": pane}})
            item(name, NS + "item/woods/" + name)
            lang["block.jaymoskingdoms." + name] = label + " " + what
            drops_self(name)
            walls.append(NS + name)
        plain = NS + ours + "_shoji"
        recipe(ours + "_shoji", shaped(["WPW", "WPW"], {"W": plank, "P": "minecraft:paper"}, ours + "_shoji", 6))
        recipe(ours + "_checkered_shoji", {"type": "minecraft:crafting_shapeless", "category": "building",
                                          "ingredients": [plain, "minecraft:stick"], "result": {"count": 1, "id": NS + ours + "_checkered_shoji"}})
        recipe(ours + "_paly_shoji", {"type": "minecraft:crafting_shapeless", "category": "building",
                                     "ingredients": [plain, "minecraft:stick", "minecraft:stick"], "result": {"count": 1, "id": NS + ours + "_paly_shoji"}})

        # the sliding door
        name = ours + "_sliding_door"
        state = port.state(fc + "_shoji_door")
        save(os.path.join(ASSETS, "blockstates", name + ".json"),
             {"variants": {k: dict(v, model=port.model(v["model"])) for k, v in state["variants"].items()}})
        item_model = json.load(open(os.path.join(port.src, "models", "item", fc + "_shoji_door.json"), encoding="utf8"))
        save(os.path.join(ASSETS, "models", "item", "woods", name + ".json"),
             {"parent": "minecraft:item/generated", "textures": {"layer0": port.texture(item_model["textures"]["layer0"])}})
        item(name, NS + "item/woods/" + name)
        lang["block.jaymoskingdoms." + name] = label + " Sliding Door"
        loot(name, [{"condition": {"type": "minecraft:survives_explosion"}, "entries": [{"type": "minecraft:item", "name": NS + name,
                    "condition": {"type": "minecraft:match_block", "blocks": NS + name, "state": {"half": "lower"}}}], "rolls": 1}])
        recipe(name, shaped(["PP", "PP", "WW"], {"W": plank, "P": "minecraft:paper"}, name, 3))
        doors.append(NS + name)

        # the tansu (it stands level: looking up or down it faces you as well)
        name = ours + "_tansu"
        state = port.state(fc + "_tansu_cabinet")
        variants = {k: dict(v, model=port.model(v["model"])) for k, v in state["variants"].items()}
        for up in ("up", "down"):
            for shut in ("false", "true"):
                variants["facing=" + up + ",open=" + shut] = dict(variants["facing=north,open=" + shut])
        save(os.path.join(ASSETS, "blockstates", name + ".json"), {"variants": variants})
        item(name, port.model(FC + "block/" + fc + "_tansu_cabinet"))
        lang["block.jaymoskingdoms." + name] = label + " Tansu"
        drops_self(name)
        recipe(name, shaped(["WWW", "WCW", "WWW"], {"W": plank, "C": "minecraft:chest"}, name, 3, "misc"))
        tansus.append(NS + name)

    save(os.path.join(ASSETS, "lang", "parts", "woods.json"), lang)
    add_tag("jaymoskingdoms/tags/block/tansu", [NS + "tansu"] + tansus)
    add_tag("jaymoskingdoms/tags/block/paper_walls", [NS + "shoji"] + walls)
    add_tag("minecraft/tags/block/mineable/axe", walls + doors + tansus + planks + stairs + slabs)
    add_tag("minecraft/tags/block/wooden_doors", doors)
    add_tag("minecraft/tags/item/wooden_doors", doors)
    for kind in ("block", "item"):
        add_tag("minecraft/tags/" + kind + "/planks", planks)
        add_tag("minecraft/tags/" + kind + "/wooden_stairs", stairs)
        add_tag("minecraft/tags/" + kind + "/wooden_slabs", slabs)


def stair_states(m):
    """Vanilla's stairs blockstate, for model {@code m}."""
    out = {}
    rot = {"east": 0, "south": 90, "west": 180, "north": 270}
    for facing, y in rot.items():
        for half in ("bottom", "top"):
            for shape in ("straight", "inner_left", "inner_right", "outer_left", "outer_right"):
                model = m + ("_inner" if shape.startswith("inner") else "_outer" if shape.startswith("outer") else "")
                yy = y
                if shape in ("inner_left", "outer_left") and half == "bottom" or shape in ("inner_right", "outer_right") and half == "top":
                    yy = (y + 270) % 360
                v = {"model": model}
                if half == "top":
                    v["x"] = 180
                if yy:
                    v["y"] = yy
                if half == "top" or yy:
                    v["uvlock"] = True
                out["facing=" + facing + ",half=" + half + ",shape=" + shape] = v
    return {"variants": out}


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    main(sys.argv[1])

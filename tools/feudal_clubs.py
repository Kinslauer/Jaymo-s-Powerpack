"""The studded clubs (Kingdoms' StuddedClubs): Feudal Chronicles' kanabo, by Tanner Staheli, ported by permission.

    python -I tools/feudal_clubs.py <unzipped feudal_chronicles jar>

Copies its kanabo model (geometry and hand poses unchanged) and its art into our namespace, draws the steel studs from
the iron ones, and writes the items, names, recipes and tags. Its wooden kanabo (an eku, an oar) and the legend's own
kanabo are left out. Idempotent: run it again and nothing changes.
"""
import json
import os
import sys

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
KINGDOMS = os.path.join(HERE, "..", "kingdoms", "src", "main", "resources")
ASSETS = os.path.join(KINGDOMS, "assets", "jaymoskingdoms")
DATA = os.path.join(KINGDOMS, "data")
NS = "jaymoskingdoms:"
TIERS = ["stone", "iron", "golden", "steel", "diamond", "netherite"]
LABELS = {"stone": "Stone", "iron": "Iron", "golden": "Golden", "steel": "Steel", "diamond": "Diamond", "netherite": "Netherite"}
# (Feudal's steel-free tiers; steel takes iron's body and its own studs)
SHEETS = {"iron": "iron", "golden": "golden", "diamond": "diamond", "netherite": "netherite", "steel": "iron"}
# the steel studs: iron's greys, darker and cooler (folded steel's blue-grey)
STEEL = [(0x3d, 0x43, 0x4d), (0x51, 0x59, 0x65), (0x67, 0x70, 0x7d), (0x80, 0x8a, 0x97), (0x9b, 0xa5, 0xb0), (0xb4, 0xbd, 0xc7), (0x2c, 0x31, 0x38)]


def save(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    text = json.dumps(obj, indent=2) + "\n"
    if os.path.isfile(path) and open(path, encoding="utf8").read() == text:
        return
    with open(path, "w", encoding="utf8", newline="\n") as f:
        f.write(text)


def add_tag(rel, values):
    path = os.path.join(DATA, rel + ".json")
    d = json.load(open(path, encoding="utf8")) if os.path.isfile(path) else {"replace": False, "values": []}
    raw = open(path, "rb").read() if os.path.isfile(path) else b""
    for v in values:
        if v not in d["values"]:
            d["values"].append(v)
    nl = "\r\n" if b"\r\n" in raw else "\n"
    text = json.dumps(d, indent=2).replace("\n", nl) + nl
    if raw.decode("utf8") != text:
        with open(path, "w", encoding="utf8", newline="") as f:
            f.write(text)


def main(feudal):
    src = os.path.join(feudal, "assets", "feudal_chronicles")
    models = os.path.join(src, "models", "item")
    tex = os.path.join(src, "textures", "item", "kanabo")
    out_tex = os.path.join(ASSETS, "textures", "item", "kanabo")
    os.makedirs(out_tex, exist_ok=True)

    shape = json.load(open(os.path.join(models, "kanabo.json"), encoding="utf8"))
    shape["textures"] = {"particle": "#0"}
    save(os.path.join(ASSETS, "models", "item", "kanabo", "kanabo.json"), shape)
    stone = json.load(open(os.path.join(models, "stone_kanabo.json"), encoding="utf8"))
    # (its stone one draws on the stone sword's art as Feudal repaints it, which it ships in minecraft's namespace: ours has it as its own)
    stone["textures"] = {"1": NS + "item/kanabo/stone_studs", "2": NS + "item/kanabo/stone_kanabo", "particle": NS + "item/kanabo/stone_kanabo"}
    save(os.path.join(ASSETS, "models", "item", "kanabo", "stone_kanabo.json"), stone)
    vanilla = os.path.join(feudal, "assets", "minecraft", "textures", "item")
    Image.open(os.path.join(vanilla, "customtools", "stone_sword2.png")).convert("RGBA").save(os.path.join(out_tex, "stone_studs.png"))
    Image.open(os.path.join(vanilla, "stone_sword.png")).convert("RGBA").save(os.path.join(out_tex, "stone_kanabo.png"))

    for tier, sheet in SHEETS.items():
        Image.open(os.path.join(tex, sheet + "_kanabo.png")).convert("RGBA").save(os.path.join(out_tex, tier + "_kanabo.png"))
        studs = Image.open(os.path.join(tex, sheet + ".png")).convert("RGBA")
        if tier == "steel":
            # each grey of iron's studs takes the steel grey of its brightness
            greys = sorted({p[:3] for p in studs.getdata() if p[3]}, key=sum)
            ramp = sorted(STEEL, key=sum)
            swap = {g: ramp[min(len(ramp) - 1, round(i * (len(ramp) - 1) / max(1, len(greys) - 1)))] for i, g in enumerate(greys)}
            studs.putdata([swap[p[:3]] + (p[3],) if p[3] else p for p in studs.getdata()])
        studs.save(os.path.join(out_tex, tier + "_studs.png"))
        save(os.path.join(ASSETS, "models", "item", "kanabo", tier + "_kanabo.json"), {
            "parent": NS + "item/kanabo/kanabo",
            "textures": {"0": NS + "item/kanabo/" + tier + "_kanabo", "1": NS + "item/kanabo/" + tier + "_studs"}})

    lang = {}
    for tier in TIERS:
        name = tier + "_kanabo"
        save(os.path.join(ASSETS, "items", name + ".json"), {"model": {"type": "minecraft:model", "model": NS + "item/kanabo/" + name}})
        lang["item.jaymoskingdoms." + name] = LABELS[tier] + " Studded Club"
    save(os.path.join(ASSETS, "lang", "parts", "studded_clubs.json"), lang)

    recipes = os.path.join(DATA, "jaymoskingdoms", "recipe", "studded_clubs")
    save(os.path.join(recipes, "stone_kanabo.json"), {
        "type": "minecraft:crafting_shaped", "category": "equipment",
        "key": {"M": "#minecraft:stone_tool_materials", "S": "minecraft:stick", "L": "minecraft:oak_log"},
        "pattern": [" M", "ML", "S "], "result": {"id": NS + "stone_kanabo"}})
    save(os.path.join(recipes, "netherite_kanabo_smithing.json"), {
        "type": "minecraft:smithing_transform", "addition": "#minecraft:netherite_tool_materials", "base": NS + "steel_kanabo",
        "result": {"id": NS + "netherite_kanabo"}, "template": "minecraft:netherite_upgrade_smithing_template"})

    every = [NS + t + "_kanabo" for t in TIERS]
    add_tag("jaymoskingdoms/tags/item/studded_clubs", every)
    for rel in ("jaymospowers/tags/item/through_guard", "jaymospowers/tags/item/crushing", "jaymoskingdoms/tags/item/bludgeons",
                "jaymoskingdoms/tags/item/form_blunt", "jaymoskingdoms/tags/item/two_handed", "minecraft/tags/item/enchantable/melee_weapon",
                "minecraft/tags/item/enchantable/weapon", "minecraft/tags/item/enchantable/durability", "minecraft/tags/item/enchantable/fire_aspect",
                "minecraft/tags/item/enchantable/vanishing"):
        add_tag(rel, ["#" + NS + "studded_clubs"])
    add_tag("jaymospowers/tags/item/unmendable", [NS + "stone_kanabo"])


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    main(sys.argv[1])

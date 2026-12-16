"""Draws the lashing on crude Tinkering mattocks, swords and javelins (stone, flint or wooden heads; Andy, 2026-12-16:
stone tools should be "the tinkers tools with the visible binding", and the three without a binding part get one drawn).
The pickaxe's own binding sprite (string, vine or leather) is moved onto where each tool's head meets its handle, and a
layer that picks it by the custom model data string after the tool's parts (ToolStats writes it for crude heads only)
goes on top of every look in the item definition. Run it after tinkering_assets.py (which clears the tinkering folders
and calls this at its end):

    python -I tools/gen_crude_lashing.py
"""
import json
import os

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "jaymospowers")
TEX = os.path.join(ASSETS, "textures", "item", "tinkering")
MODELS = os.path.join(ASSETS, "models", "item", "tinkering")
NS = "jaymospowers"

BINDERS = ["string", "vine", "leather"]
# tool -> (its parts, so the lashing's string index; [(name, canvas size, shift of the pickaxe binding, parent)])
# The shifts were picked by eye so the wrap's cross sits over the head-and-handle joint (the sword's over its guard).
TOOLS = {
    "mattock": (3, [("lashing", 16, (-1, 1), "minecraft:item/handheld")]),
    "sword": (3, [("lashing", 16, (-6, 5), "minecraft:item/handheld")]),
    "javelin": (4, [("lashing", 16, (-2, 1), "minecraft:item/handheld"),
                    ("lashing_large", 32, (4, 9), NS + ":item/tinkering/large_tool")]),
}


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def sprites():
    for tool, (_, looks) in TOOLS.items():
        for name, size, (dx, dy), parent in looks:
            for binder in BINDERS:
                src = Image.open(os.path.join(TEX, "pickaxe", "binding_" + binder + ".png")).convert("RGBA")
                out = Image.new("RGBA", (size, size))
                for y in range(src.height):
                    for x in range(src.width):
                        px = src.getpixel((x, y))
                        if px[3] and 0 <= x + dx < size and 0 <= y + dy < size:
                            out.putpixel((x + dx, y + dy), px)
                rel = tool + "/" + name + "_" + binder
                out.save(os.path.join(TEX, rel + ".png"))
                write(os.path.join(MODELS, rel + ".json"),
                      {"parent": parent, "textures": {"layer0": NS + ":item/tinkering/" + rel}})


def lashing(tool, name, index):
    return {"type": "minecraft:select", "property": "minecraft:custom_model_data", "index": index,
            "cases": [{"when": b, "model": {"type": "minecraft:model", "model": NS + ":item/tinkering/" + tool + "/" + name + "_" + b}}
                      for b in BINDERS],
            "fallback": {"type": "minecraft:empty"}}


def is_lashing(node):
    return node.get("type") == "minecraft:select" and any(
        "/lashing" in json.dumps(c.get("model")) for c in node.get("cases", []))


def lash(node, tool, index, large):
    """Puts the lashing on top of every composite under {@code node} (the big-in-hand ones get the large one)."""
    if isinstance(node, list):
        for child in node:
            lash(child, tool, index, large)
        return
    if not isinstance(node, dict):
        return
    if node.get("type") == "minecraft:composite":
        models = [m for m in node["models"] if not is_lashing(m)]
        big = large and "_large_" in json.dumps(models)
        models.append(lashing(tool, "lashing_large" if big else "lashing", index))
        node["models"] = models
        return
    for value in node.values():
        lash(value, tool, index, large)


def items():
    for tool, (index, looks) in TOOLS.items():
        path = os.path.join(ASSETS, "items", "tinker_" + tool + ".json")
        with open(path, encoding="utf-8") as f:
            definition = json.load(f)
        lash(definition, tool, index, len(looks) > 1)
        write(path, definition)


def main():
    sprites()
    items()


if __name__ == "__main__":
    main()

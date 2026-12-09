"""The Kitchen sawpit's block model (vanilla textures only; Andy, 2026-12-09: "Here, vanilla textures only").

A low spruce trestle (four legs and two cross beams) carrying a long two-handled saw. The saw points north (the way the block
faces) and runs out over the log in the block in front: its near handle stands up behind the trestle, its far handle pokes up
over the top of that log as if the blade were down in the cut. Each stroke (blockstate `sawn` 0-5) moves the saw: even
strokes pushed out toward the log, odd ones pulled back.

Writes models/block/sawpit.json (the trestle), sawpit_saw_<n>.json (the saw at stroke n), sawpit_item.json (both, for the
item) and the multipart blockstate. Run: python3 tools/gen_sawpit_model.py
"""
import json
import os

ROOT = os.path.join(os.path.dirname(__file__), "..", "kitchen", "src", "main", "resources", "assets", "jaymoskitchen")
STROKES = 6
# how far (pixels, along z) the saw is pulled back at each stroke: pushed out on even strokes, pulled back on odd ones
PULL = [0, 4, 0, 4, 0, 4]

def box(frm, to, tex, uvs=None):
    """An element; faces get explicit uvs (from the box's own size, kept inside 0-16) so parts past the block edge map cleanly."""
    x0, y0, z0 = frm
    x1, y1, z1 = to
    def span(a, b):
        w = b - a
        lo = a % 16 if w < 16 else 0
        lo = min(lo, 16 - min(w, 16))
        return lo, lo + min(w, 16)
    faces = {}
    for face, (ua, ub, va, vb) in {
        "north": (*span(16 - x1, 16 - x0), *span(16 - y1, 16 - y0)),
        "south": (*span(x0, x1), *span(16 - y1, 16 - y0)),
        "east": (*span(16 - z1, 16 - z0), *span(16 - y1, 16 - y0)),
        "west": (*span(z0, z1), *span(16 - y1, 16 - y0)),
        "up": (*span(x0, x1), *span(z0, z1)),
        "down": (*span(x0, x1), *span(16 - z1, 16 - z0)),
    }.items():
        t = tex[face] if isinstance(tex, dict) else tex
        faces[face] = {"uv": [ua, va, ub, vb], "texture": t}
    return {"from": list(frm), "to": list(to), "faces": faces}

def trestle():
    els = []
    # four legs: stripped spruce, the cut end on top
    leg = {f: "#leg" for f in ("north", "south", "east", "west")}
    leg.update({"up": "#leg_top", "down": "#leg_top"})
    for x in (2, 12):
        for z in (2, 12):
            els.append(box((x, 0, z), (x + 2, 7, z + 2), leg))
    # two cross beams (east-west) the saw rests across
    beam = {f: "#beam" for f in ("north", "south", "up", "down")}
    beam.update({"east": "#beam_end", "west": "#beam_end"})
    for z in (2, 12):
        els.append(box((1, 7, z), (15, 9, z + 2), beam))
    # a stringer down each side, tying the frames (low, between the legs)
    for x in (2, 12):
        els.append(box((x, 3, 4), (x + 2, 4, 12), "#leg"))
    # guide pegs either side of the saw on each beam
    for z in (2, 12):
        for x in (6.5, 8.75):
            els.append(box((x, 9, z + 0.5), (x + 0.75, 11.5, z + 1.5), "#handle"))
    return els

def saw(pull):
    els = []
    # the blade: thin iron, 2.5 high, resting on the beams between the pegs, from the near handle out over the log in front
    near, far = 17 + pull, -13 + pull
    els.append(box((7.75, 9, far), (8.25, 11.5, near), "#blade"))
    # near handle: an upright peg behind the trestle
    els.append(box((7.25, 8, near - 0.5), (8.75, 14, near + 1), "#handle"))
    # far handle: up over the log's top, as if the blade were down in the cut
    els.append(box((7.25, 9, far - 1.5), (8.75, 19, far), "#handle"))
    return els

TEXTURES = {
    "leg": "minecraft:block/stripped_spruce_log",
    "leg_top": "minecraft:block/stripped_spruce_log_top",
    "beam": "minecraft:block/spruce_log",
    "beam_end": "minecraft:block/spruce_log_top",
    "handle": "minecraft:block/stripped_dark_oak_log",
    "blade": "minecraft:block/iron_block",
    "particle": "minecraft:block/spruce_log",
}

def write(name, data):
    path = os.path.join(ROOT, "models", "block", name + ".json")
    with open(path, "w", encoding="utf-8") as f:
        json.dump(data, f, indent=2)
        f.write("\n")

def main():
    write("sawpit", {"parent": "minecraft:block/block", "textures": TEXTURES, "elements": trestle()})
    for n in range(STROKES):
        write(f"sawpit_saw_{n}", {"textures": TEXTURES, "elements": saw(PULL[n])})
    # the item: both, drawn smaller in a slot or frame since the saw runs well past the block
    write("sawpit_item", {"parent": "minecraft:block/block", "textures": TEXTURES, "elements": trestle() + saw(0),
        "display": {"gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [0.42, 0.42, 0.42]},
            "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]}}})
    parts = []
    for facing, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
        rot = {"y": y} if y else {}
        parts.append({"when": {"facing": facing}, "apply": {"model": "jaymoskitchen:block/sawpit", **rot}})
        for n in range(STROKES):
            parts.append({"when": {"facing": facing, "sawn": str(n)}, "apply": {"model": f"jaymoskitchen:block/sawpit_saw_{n}", **rot}})
    with open(os.path.join(ROOT, "blockstates", "sawpit.json"), "w", encoding="utf-8") as f:
        json.dump({"multipart": parts}, f, indent=2)
        f.write("\n")
    with open(os.path.join(ROOT, "items", "sawpit.json"), "w", encoding="utf-8") as f:
        json.dump({"model": {"type": "minecraft:model", "model": "jaymoskitchen:block/sawpit_item"}}, f, indent=2)
        f.write("\n")

if __name__ == "__main__":
    main()

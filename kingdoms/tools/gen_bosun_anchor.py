"""Build the drowned bosun's anchor: the held model, which the throw draws too, and the chain's end left in the fist.

Run python -I kingdoms/tools/gen_bosun_anchor.py, then tools/weapon_lengths.py.
"""
import json
import random
import sys
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools"))
from blockbench.display import display

ASSETS = ROOT / "kingdoms/src/main/resources/assets/jaymoskingdoms"
# Each material is an 8x8 patch of the 32x32 sheet: dark to light, then the chance of each.
MATERIALS = {
    "iron": (["#23282b", "#2f3639", "#3d4649", "#515b5d"], [3, 6, 5, 1]),
    "rust": (["#3a2620", "#57321f", "#7a4424", "#9a5c2d"], [3, 6, 5, 2]),
    "worn": (["#3d4649", "#556164", "#6f7d7e", "#8f9c9a"], [2, 5, 5, 2]),
    "wood": (["#33281f", "#463628", "#574534", "#6b5742"], [3, 6, 4, 1]),
    "rope": (["#5b4a31", "#7a6644", "#94805a", "#ad9a72"], [3, 5, 5, 2]),
    "weed": (["#1f2f1c", "#2c4425", "#3d5b2e", "#55763b"], [3, 5, 5, 2]),
    "shell": (["#8a8674", "#aaa691", "#c9c5b0", "#e2dfcd"], [2, 4, 5, 3]),
    "chain": (["#1d2224", "#2b3134", "#3a4346", "#586264"], [3, 5, 5, 2]),
}
NAMES = list(MATERIALS)


def sheet():
    rng = random.Random(9)
    image = Image.new("RGB", (32, 32))
    for i, (ramp, weights) in enumerate(MATERIALS.values()):
        ox, oy = i % 4 * 8, i // 4 * 8
        for y in range(8):
            for x in range(8):
                shade = rng.choices(range(4), weights)[0]
                if NAMES[i] == "wood":
                    shade = (x * 3 + (y > 4)) % 3 + (rng.random() < .15)
                elif NAMES[i] == "rope":
                    shade = (x + y) % 4 if (x + y) % 4 < 3 else 1
                image.putpixel((ox + x, oy + y), tuple(bytes.fromhex(ramp[shade][1:])))
    return image


elements = []


def part(x, y, z, width, height, depth, material, axis=None, angle=0, pivot=None):
    """A box centred on x and z about the shank, standing on y. Each face takes as much of its patch as it's wide."""
    i = NAMES.index(material)
    u, v = i % 4 * 4, i // 4 * 4
    shift = len(elements) * 7 % 5 * .5

    def face(w, h):
        w, h = min(4, max(.5, w / 2)), min(4, max(.5, h / 2))
        du, dv = min(shift, 4 - w), min(shift, 4 - h)
        return {"uv": [round(u + du, 3), round(v + dv, 3), round(u + du + w, 3), round(v + dv + h, 3)], "texture": "#material"}

    element = {
        "from": [round(8 + x - width / 2, 3), round(y, 3), round(8 + z - depth / 2, 3)],
        "to": [round(8 + x + width / 2, 3), round(y + height, 3), round(8 + z + depth / 2, 3)],
        "faces": {"north": face(width, height), "south": face(width, height), "east": face(depth, height),
                  "west": face(depth, height), "up": face(width, depth), "down": face(width, depth)},
    }
    if angle:
        px, py, pz = pivot or (x, y + height / 2, z)
        element["rotation"] = {"axis": axis, "angle": angle, "origin": [round(8 + px, 3), round(py, 3), round(8 + pz, 3)]}
    elements.append(element)


# the shank: square iron, thicker toward the crown, bound in rope where the hands go
part(0, -9, 0, 1.7, 22, 1.7, "iron")
part(0, 12.5, 0, 2.3, 11, 2.1, "iron")
part(0, 14, 0, 2.42, 1.1, 2.22, "rust")
part(0, 18.4, 0, 2.38, .7, 2.18, "rust")
for i in range(11):
    part(0, -5.6 + i * 1.25, 0, 2.14, 1.02, 2.14, "rope", "z", -6)
part(.9, 7.3, .7, .5, 2.6, .5, "rope", "z", 18)

# the stock: a short wooden bar through the shank's end, banded, crosswise to the flukes as a real one is
part(0, -9.2, 0, 2.2, 2.2, 9.4, "wood")
part(0, -9.35, 0, 2.5, 2.5, 2.6, "rust")
for side in (-1, 1):
    part(0, -9.3, side * 3.7, 2.4, 2.4, .8, "iron")

# the ring, and two links of its chain hanging
for side in (-1, 1):
    part(side * 1.75, -13, 0, .8, 3.6, .8, "iron")
part(0, -10.1, 0, 3.4, .8, .8, "iron")
part(0, -13.9, 0, 3.4, .8, .8, "iron")
for side in (-1, 1):
    part(0, -15.6, side * .75, .6, 2.4, .6, "chain")
part(0, -15.9, 0, .6, .6, 2, "chain")

# the crown, and two arms sweeping back from it in three steps, each to a broad spade of a fluke
part(0, 22.6, 0, 3.6, 3.4, 2.7, "iron")
part(0, 25.4, 0, 2.2, 1.3, 2.2, "worn")
for side in (-1, 1):
    part(side * 2.9, 22.9, 0, 4.4, 2.5, 2.3, "iron", "z", side * -14)
    part(side * 6.1, 21.1, 0, 4.4, 2.2, 2.1, "iron", "z", side * -36)
    part(side * 8.5, 16.3, 0, 1.8, 5.2, 1.9, "iron", "z", side * 20)
    # the fluke: a plate across the arm, drawn to a worn point
    for along, height, depth, material in ((0, 4.6, 6, "rust"), (2.9, 1.8, 4.2, "worn"), (4.4, 1.7, 2.2, "worn")):
        part(side * (7.5 + along * .342), 18.2 - along * .94 - height / 2, 0, 1, height, depth, material, "z", side * 20)

# what the sea put on it
for x, y, z, size in ((1.25, 15.8, .5, .9), (1.3, 16.9, -.3, .6), (-1.3, 21, .3, .8), (-4.6, 24.2, .6, .9), (-5.5, 23.5, -.4, .6),
                      (4.1, 24.2, -.5, .7), (1, 26, .8, .7), (-8.9, 18.6, .4, .8)):
    part(x, y, z, size, size, size, "shell", "y", 20)
for x, y, z, length, angle in ((1.3, 13.6, .9, 4.2, 5), (-4.2, 17.4, 1.1, 5, -4), (5.2, 17.3, -.9, 4.6, 6), (-.9, 15.4, -1.2, 5.6, 3)):
    part(x, y, z, .7, length, .25, "weed", "z", angle)


def save(name, transforms):
    model = {"textures": {"material": "jaymoskingdoms:item/bosun_anchor", "particle": "#material"}, "display": transforms, "elements": elements}
    (ASSETS / f"models/item/{name}.json").write_text(json.dumps(model, separators=(",", ":")) + "\n", encoding="utf-8", newline="\n")


sheet().save(ASSETS / "textures/item/bosun_anchor.png")
save("bosun_anchor", display(tp=.85, fp=.62, gui=.47, center_y=5.5, grip_y=0))

# what's left in the fist while the anchor's out: the chain's end, three links standing and two hanging
elements.clear()
for i in range(5):
    y = -5 + i * 2.1
    for side in (-1, 1):
        across = (side * .85, 0) if i % 2 else (0, side * .85)
        part(across[0], y, across[1], .6, 2.6, .6, "chain")
    for end in (y - .3, y + 2.3):
        part(0, end, 0, 2.3 if i % 2 else .6, .6, .6 if i % 2 else 2.3, "chain")
save("bosun_anchor_out", display(tp=.85, fp=.62, gui=.9, center_y=0, grip_y=0))

anchor, out = ({"type": "minecraft:model", "model": f"jaymoskingdoms:item/{name}"} for name in ("bosun_anchor", "bosun_anchor_out"))
(ASSETS / "items/bosun_anchor.json").write_text(json.dumps({"model": {
    "type": "minecraft:condition", "property": "minecraft:custom_model_data", "index": 0, "on_true": out, "on_false": anchor}}, indent=2) + "\n",
    encoding="utf-8", newline="\n")

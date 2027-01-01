"""Build the Blade of Dark Water and the Kingdoms whaling harpoon. Run python -I tools/gen_tide_blade.py."""
import json
import sys
from pathlib import Path

from PIL import Image

TOOLS = Path(__file__).resolve().parent
sys.path.insert(0, str(TOOLS))
from blockbench.display import display

ASSETS = TOOLS.parent / "src/main/resources/assets/jaymospowers"
PALETTE = {
    "ink": "#101831", "wrap": "#22355b", "deep": "#153a71", "swell": "#17679b",
    "surf": "#3ebac8", "moon": "#adf4f5", "foam": "#edffff", "brass": "#ae713f",
    "gold": "#ffce78", "rim": "#455b85",
}

# How far the harpoon points ahead of straight up from the forearm. An upright model leaning past 22.5 degrees is
# nearer a sprite's diagonal, and HeldLine would lay it 45 degrees off its strokes.
LEAN = 22


def make_atlas():
    atlas = Image.new("RGB", (16, 16), next(iter(PALETTE.values())))
    for i, color in enumerate(PALETTE.values()):
        x, y = i % 4 * 4, i // 4 * 4
        atlas.paste(color, (x, y, x + 4, y + 4))
    return atlas


currents = ["deep", "swell", "surf", "moon"]
elements = []


def part(x, y, width, height, depth, color, angle=0, pivot=None):
    """Position relative to the grip centre, with matching bevels on both sides."""
    v, u = divmod(list(PALETTE).index(color), 4)
    uv = [4 * u + 1, 4 * v + 1, 4 * u + 3, 4 * v + 3]
    element = {
        "from": [round(8 + x - width / 2, 3), y, round(8 - depth / 2, 3)],
        "to": [round(8 + x + width / 2, 3), round(y + height, 3), round(8 + depth / 2, 3)],
        "faces": {side: {"uv": uv, "texture": "#material"} for side in "north south east west up down".split()},
    }
    if color in currents and y >= 5.7:
        lane = 12 + currents.index(color)
        for side in ("north", "south", "east", "west"):
            element["faces"][side] = {
                "uv": [round((25.5 - y - height) * .8, 3), lane, round((25.5 - y) * .8, 3), lane + 1],
                "rotation": 90, "texture": "#material",
            }
    if angle:
        element["rotation"] = {"axis": "z", "angle": angle, "origin": pivot or [8 + x, y + height / 2, 8]}
    elements.append(element)


def save(name, texture, image, transforms):
    model = {
        "textures": {"material": f"{ASSETS.name}:item/{texture}", "particle": "#material"},
        "display": transforms,
        "elements": elements,
    }
    image.save(ASSETS / f"textures/item/{texture}.png")
    (ASSETS / f"models/item/{name}.json").write_text(
        json.dumps(model, separators=(",", ":")) + "\n", encoding="utf-8", newline="\n")
    elements.clear()


# Dark binding over rayskin, with the pale diamonds visible between turns.
part(0, -4, 1.36, 8, 1.22, "ink")
for y in range(-3, 4):
    part(0, y - .28, .56, .56, 1.26, "surf" if y % 2 else "rim", 45)
part(0, -4.5, 1.6, .65, 1.45, "wrap")
part(0, -3.85, 1.5, .22, 1.4, "gold")
part(0, 3.62, 1.52, .38, 1.42, "brass")

# A stepped oval tsuba with a narrow brass lip.
for width, depth, step in [(4.6, 1.9, 0), (3.6, 3.1, .02), (2.2, 3.9, .04)]:
    part(0, 4 - step, width, .48 + step, depth, "ink")
    part(0, 4.48, width, .16 + step, depth, "gold")
part(0, 4.64, 1.95, .8, 1.1, "brass")
part(0, 5.44, 1.85, .28, 1, "gold")

# Each run of water turns about its heel. Consecutive facets overlap slightly
# and thin towards the point so the seams cannot fight for the same plane.
for x, y, length, angle, depth in [(0, 5.7, 8, 0, .68), (0, 13.58, 6, -5, .62), (.51, 19.42, 3.8, -11, .56)]:
    pivot = [8 + x, y, 8]
    for offset, width, thickness, color in [
        (.63, .4, 1, "ink"), (.08, .7, .98, "deep"), (-.42, .3, .8, "swell"),
        (-.68, .22, .58, "surf"), (-.91, .24, .32, "moon"),
    ]:
        part(x + offset, y, width, length, depth * thickness, color, angle, pivot)
    part(x - .24, y + length * .44, .24, length * .33, depth + .02, "swell", angle, pivot)
    part(x - .91, y + length * .32, .21, length * .23, depth * .36, "foam", angle, pivot)

# The cutting edge sweeps into the spine at the kissaki.
part(1.55, 22.88, .97, 1.46, .47, "deep", -11, [9.55, 22.88, 8])
part(.42, 22.91, .39, 2.54, .51, "moon", -45, [8.42, 22.91, 8])
part(2.13, 24.25, .36, .65, .53, "foam", -22.5)

# The bottom quarter of each frame carries four moving strips. The hilt
# samples only the static swatches. UVs run from the point back to the guard.
frames = Image.new("RGB", (16, 16 * 16))
for tick in range(16):
    frame = make_atlas()
    for lane, color in enumerate(currents):
        ramp = [color, currents[min(lane + 1, 3)], "foam" if lane >= 2 else "surf"]
        for x in range(16):
            phase = (x + tick + lane) % 16
            shade = 2 if phase == 0 else 1 if phase in (1, 2, 8, 9) else 0
            frame.putpixel((x, 12 + lane), tuple(bytes.fromhex(PALETTE[ramp[shade]][1:])))
    frames.paste(frame, (0, tick * 16))
(ASSETS / "textures/item/tide_blade.png.mcmeta").write_text(
    '{"animation":{"frametime":2,"interpolate":true}}\n', encoding="utf-8", newline="\n")
save("tide_blade", "tide_blade", frames, display(tp=.604, fp=.49, gui=.64, center_y=10, grip_y=0))

# Round beads of ink stretch as they leave the blade and break up as they fall.
drops = [
    (2, 4, 4, 6, 6, 4, 4, 2),
    (0, 2, 4, 6, 6, 4, 2, 0),
    (0, 0, 2, 4, 4, 2, 0, 0),
]
sprites = []
for index, widths in enumerate(drops):
    bead = Image.new("RGBA", (8, 8))
    for y, width in enumerate(widths):
        if width:
            bead.paste("white", (4 - width // 2, y, 4 + width // 2, y + 1))
    bead.save(ASSETS / f"textures/particle/magic/drop_{index}.png")
    sprites.append(f"jaymospowers:magic/drop_{index}")
(ASSETS / "particles/magic_drop.json").write_text(
    json.dumps({"textures": sprites}, indent=2) + "\n", encoding="utf-8", newline="\n")

currents = []
ASSETS = TOOLS.parent / "kingdoms/src/main/resources/assets/jaymoskingdoms"
PALETTE = {
    "iron": "#293446", "steel": "#657889", "silver": "#a7c3c9", "edge": "#e7fafa",
    "wood": "#653931", "grain": "#a26343", "red": "#a03632", "cord": "#69202c",
    "linen": "#ead7b6", "copper": "#cd8350", "verdigris": "#3b9489",
}

# Ash shaft, butt shoe, whipping and two short tails on the line knot.
part(0, -10, 1.16, 24, 1.16, "wood")
part(-.3, -9.8, .26, 23.6, 1.18, "grain")
part(0, -11, 1.45, 1.4, 1.45, "iron")
part(0, -9.65, 1.5, .36, 1.5, "copper")
part(0, -4.2, 1.44, 8.4, 1.44, "cord")
for i in range(9):
    part(0, -3.94 + .9 * i, 1.52, .68, 1.5, "red", -9)
for y in (-4.62, 4.18):
    part(0, y, 1.67, .46, 1.66, "linen")
part(0, 9.8, 1.53, 1.34, 1.53, "linen")
part(1.14, 8.02, .56, 2.66, .62, "linen", 25)
part(1.78, 6.98, .48, 1.38, .48, "red", 9)
part(0, 11.12, 1.72, 2.6, 1.72, "iron")
for y in (11.26, 13.14):
    part(0, y, 1.84, .42, 1.84, "copper")
part(0, 12, .68, .68, 1.78, "verdigris", 45)

# Long centre rib and two swept, backward-facing barbs with open notches.
part(0, 13.68, 1.22, 6.7, 1.02, "steel")
part(-.32, 13.7, .34, 6.62, 1.06, "silver")
for sign in (-1, 1):
    part(sign * 1.38, 13.75, .83, 4.7, .75, "steel", sign * 32)
    part(sign * 1.68, 13.88, .3, 4.7, .78, "edge", sign * 32)
    part(sign * .68, 17.64, .55, 3.28, .82, "silver", sign * 13)
    part(sign * .31, 20.08, .45, 1.96, .58, "edge", sign * 12)
save("whaling_harpoon", "whaling_harpoon", make_atlas(),
     display(tp=.86, fp=.64, gui=.56, center_y=5.5, grip_y=0, tilt=-LEAN, fp_tilt=-12))

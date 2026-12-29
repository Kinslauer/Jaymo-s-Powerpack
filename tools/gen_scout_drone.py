"""Paints the realms' scout drone (kingdoms ScoutDrone, client ScoutDroneModel) and its core, and writes the core's item files.
The boxes below are the model's own (texture offsets and sizes), so change them together. Run it from the root:

    python -I tools/gen_scout_drone.py
"""
import json
import os

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms")


def rgb(h):
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


BRASS = [rgb("f0c878"), rgb("cf9a4a"), rgb("a87434"), rgb("7a5026"), rgb("4e321a")]
IRON = [rgb("b8bcc4"), rgb("7f8590"), rgb("4c515c")]
GLASS = [rgb("e2fffb"), rgb("6fe0d8"), rgb("2f8f96"), rgb("173f4c")]


def faces(u, v, w, h, d):
    """The six faces of a box's texture: name -> (x, y, width, height)."""
    return {"top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d), "right": (u, v + d, d, h), "front": (u + d, v + d, w, h),
            "left": (u + d + w, v + d, d, h), "back": (u + 2 * d + w, v + d, w, h)}


def plate(img, box, ramp, lit):
    """A plate: its middle tone, a lit top edge and left edge, a dark bottom edge."""
    x, y, w, h = box
    for j in range(h):
        for i in range(w):
            c = ramp[lit]
            if h > 1 and j == h - 1:
                c = ramp[min(lit + 1, len(ramp) - 1)]
            elif j == 0:
                c = ramp[max(lit - 1, 0)]
            img.putpixel((x + i, y + j), c)


def box(img, u, v, w, h, d, ramp):
    f = faces(u, v, w, h, d)
    for name, shade in (("top", 0), ("front", 1), ("left", 1), ("right", 2), ("back", 2), ("bottom", 3)):
        plate(img, f[name], ramp, min(shade, len(ramp) - 1))
    return f


def drone():
    img = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    put = img.putpixel
    # the body: riveted plates, a seam round its middle
    f = box(img, 0, 0, 6, 5, 7, BRASS)
    for name in ("front", "left", "right", "back"):
        x, y, w, h = f[name]
        for i in range(w):
            put((x + i, y + 2), BRASS[3])
        for i in (0, w - 1):
            put((x + i, y + 1), BRASS[4])
            put((x + i, y + 3), BRASS[4])
    # the eye: a glass lens in an iron ring
    f = box(img, 0, 12, 3, 3, 2, IRON)
    x, y, w, h = f["front"]
    for j in range(3):
        for i in range(3):
            put((x + i, y + j), GLASS[1])
    put((x, y), GLASS[0])
    put((x + 1, y + 1), GLASS[3])
    put((x + 2, y + 2), GLASS[2])
    # the cap, the two arms and the hubs
    box(img, 10, 12, 4, 1, 4, BRASS[1:])
    box(img, 0, 17, 5, 1, 1, IRON)
    box(img, 26, 0, 1, 2, 1, IRON)
    # a rotor: two blades across a clear square, on both its faces
    for left in (7, 14):
        for i in range(7):
            put((left + i, 19 + 3), IRON[1] if i % 6 else IRON[2])
            if 0 < i < 6:
                put((left + i, 19 + (2 if i < 3 else 4)), IRON[0])
    # the tail fin, a red pennon with a brass edge, on both its faces
    for left in (32, 36):
        for j in range(4):
            for i in range(4):
                if i + abs(j - 1.5) < 4.5:
                    put((left + i, 4 + j), rgb("a8322a") if 0 < j < 3 else BRASS[2])
    return img


CORE = [
    "................",
    "................",
    ".....kkkkk......",
    "...kkaabbckk....",
    "..kaabbbbbcck...",
    "..kabkkkkkbck...",
    ".kabkgggtkkccd..",
    ".kbkggttttkccd..",
    ".kbkgtttkttkcd..",
    ".kbkttkktttkcd..",
    ".kbbkttktukcdd..",
    "..kbbktuukcdd...",
    "..dbccckkccdd...",
    "...ddccccdd.....",
    ".....ddddd......",
    "................",
]


def core():
    ink = {"k": rgb("2b1d12"), "d": BRASS[4], "a": BRASS[0], "b": BRASS[1], "c": BRASS[2], "g": GLASS[0], "t": GLASS[1], "u": GLASS[2]}
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(CORE):
        for x, c in enumerate(row):
            if c != ".":
                img.putpixel((x, y), ink[c])
    return img


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(json.dumps(data, indent=2, ensure_ascii=False) + "\n")


def main():
    drone().save(os.path.join(ASSETS, "textures", "entity", "scout_drone.png"))
    core().save(os.path.join(ASSETS, "textures", "item", "scout_core.png"))
    write(os.path.join(ASSETS, "models", "item", "scout_core.json"),
          {"parent": "minecraft:item/generated", "textures": {"layer0": "jaymoskingdoms:item/scout_core"}})
    write(os.path.join(ASSETS, "items", "scout_core.json"), {"model": {"type": "minecraft:model", "model": "jaymoskingdoms:item/scout_core"}})


if __name__ == "__main__":
    main()

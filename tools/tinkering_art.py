#!/usr/bin/env python3
"""Draws our own tool materials (tools/tinkering_metals.py) onto every tinkers' tool, part and armour piece: Tinkers' own
grey pictures (tinkering/, MIT) run through each metal's colours, as Tinkers' generator does for its own. Also our pike
and crossguard in every material whose look is a plain palette, the Part Builder's pictures of our weapon heads, and our
molten metals' flowing and camera pictures from their still ones.

    python3 -I tools/tinkering_art.py

Safe to run again. Data goes with it: tools/tinkering_data.py.
"""
import json
import os
import sys

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from tinkering_metals import FLUIDS, MATERIALS, ramp, stats_of  # noqa: E402

ROOT = os.path.dirname(HERE)
TINKERS = os.path.join(ROOT, "tinkering/src/main/resources/assets/tconstruct")
OUT = os.path.join(ROOT, "src/main/resources/assets")
PIKE = [("head", "head"), ("handle", "handle")]


def table(colours):
    """The colour for each of the 256 greys, blended between a palette's steps."""
    out = []
    for grey in range(256):
        low = max((c for c in colours if c[0] <= grey), key=lambda c: c[0])
        high = min((c for c in colours if c[0] >= grey), key=lambda c: c[0], default=low)
        share = 0 if high[0] == low[0] else (grey - low[0]) / (high[0] - low[0])
        out.append(tuple(round(a + (b - a) * share) for a, b in zip(low[1], high[1])))
    return out


def recolour(image, colours):
    look = table(colours)
    out = image.copy()
    px = out.load()
    for y in range(out.height):
        for x in range(out.width):
            r, g, b, a = px[x, y]
            if a:
                grey = max(r, g, b)
                new = look[grey]
                px[x, y] = new + (a,) if r == g == b else tuple(round(n * c / grey) for n, c in zip(new, (r, g, b))) + (a,)
    return out


def texture(ident):
    space, path = ident.split(":")
    base = TINKERS if space == "tconstruct" else os.path.join(OUT, space)
    return os.path.join(base, "textures", path)


def save(image, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    image.save(path)


def materials():
    parts = json.load(open(os.path.join(TINKERS, "tinkering/generator_part_textures.json"), encoding="utf-8"))["parts"]
    drawn = 0
    for name, data in MATERIALS.items():
        kinds = {"tconstruct:" + s for s in stats_of(name)}
        fallbacks = ["metal"] if data["cast"] else ["bone", "rock"]
        for part in parts:
            if part["stat_type"] not in kinds:
                continue
            base = texture(part["path"])
            grey = next((p for p in [base + "_" + f + ".png" for f in fallbacks] + [base + ".png"] if os.path.exists(p)), None)
            if grey is None:
                continue
            path = os.path.join(OUT, "tconstruct/textures", part["path"].split(":")[1] + "_jaymospowers_" + name + ".png")
            save(recolour(Image.open(grey).convert("RGBA"), ramp(name)), path)
            if os.path.exists(grey + ".mcmeta"):
                open(path + ".mcmeta", "w").write(open(grey + ".mcmeta").read())
            drawn += 1
    return drawn


def pikes():
    """Our pike's grey pictures are the drawn ones; every material Tinkers' colours by a plain palette gets its own."""
    folder = os.path.join(OUT, "jaymospowers/textures/item/tool/pike")
    looks = {"jaymospowers_" + m: (ramp(m), set(stats_of(m))) for m in MATERIALS}
    infos = os.path.join(TINKERS, "tinkering/materials")
    # (a look of a material, copper/oxidized.json, is pictured as copper_oxidized)
    for file in sorted(os.path.relpath(os.path.join(where, f), infos) for where, _, files in os.walk(infos) for f in files):
        info = json.load(open(os.path.join(infos, file), encoding="utf-8"))
        generator = info.get("generator", {})
        mapping = generator.get("transformer", {})
        if mapping.get("type") != "tconstruct:recolor_sprite" or mapping["color_mapping"].get("type") != "tconstruct:grey_to_color":
            continue
        colours = [(int(g), tuple(int(c[i:i + 2], 16) for i in (2, 4, 6))) for g, c in mapping["color_mapping"]["palette"].items()]
        if min(g for g, _ in colours) > 0:
            colours.insert(0, (0, (0, 0, 0)))
        looks["tconstruct_" + file[:-5].replace(os.sep, "_")] = (sorted(colours), {s.split(":")[1] for s in generator["supported_stats"]})
    for part, kind in PIKE:
        grey = Image.open(os.path.join(folder, part + ".png")).convert("RGBA")
        for look, (colours, kinds) in looks.items():
            if kind in kinds:
                save(recolour(grey, colours), os.path.join(folder, part + "_" + look + ".png"))
    crossguard(looks)
    return len(looks)


def crossguard(looks):
    """The crossguard in every material a handle can be made of, and its two sand casts (the part's shape pressed in)."""
    folder = os.path.join(OUT, "jaymospowers/textures/item/tool/parts")
    base = Image.open(os.path.join(folder, "crossguard.png")).convert("RGBA")
    for look, (colours, kinds) in looks.items():
        if "handle" in kinds:
            save(recolour(base, colours), os.path.join(folder, "crossguard_" + look + ".png"))
    for sand in ("sand", "red_sand"):
        cast = Image.open(os.path.join(TINKERS, "textures/item/%s_cast/blank.png" % sand)).convert("RGBA")
        px, shape = cast.load(), base.load()
        for y in range(16):
            for x in range(16):
                if shape[x, y][3]:
                    px[x, y] = (0, 0, 0, 0)
        save(cast, os.path.join(OUT, "jaymospowers/textures/item/tinkering/cast/crossguard_%s.png" % sand))


def outline(image):
    """A Part Builder button's picture: the edge of a part, in the dark grey Tinkers draws its own with."""
    image = image.convert("RGBA")
    out = Image.new("RGBA", (16, 16))
    solid = lambda x, y: 0 <= x < 16 and 0 <= y < 16 and image.getpixel((x, y))[3] > 0
    for y in range(16):
        for x in range(16):
            if solid(x, y) and not all(solid(x + i, y + j) for i, j in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                out.putpixel((x, y), (50, 50, 50, 255))
    return out


def patterns():
    heads = os.path.join(OUT, "jaymospowers/textures/item/tinkering/weapon_part")
    to = os.path.join(OUT, "jaymospowers/textures/gui/tinker_pattern")
    recipes = os.path.join(ROOT, "src/main/resources/data/jaymospowers/recipe/tinkering/heads")
    parts = sorted(f[:-5] for f in os.listdir(recipes))
    for part in parts:
        save(outline(Image.open(os.path.join(heads, part + "_stone.png"))), os.path.join(to, part + ".png"))
    save(outline(Image.open(os.path.join(OUT, "jaymospowers/textures/item/tool/parts/crossguard.png"))), os.path.join(to, "crossguard.png"))
    return len(parts)


def molten():
    """Our still pictures are drawn; the flowing and camera ones follow their colours."""
    base = os.path.join(TINKERS, "textures/fluid/molten")
    greys = Image.open(os.path.join(base, "still.png")).convert("RGB")
    count = 0
    for name in list(FLUIDS) + [m for m, d in MATERIALS.items() if d["cast"]]:
        folder = os.path.join(OUT, "jaymospowers/textures/fluid/molten", name)
        still = Image.open(os.path.join(folder, "still.png")).convert("RGB")
        a, b = greys.load(), still.load()
        seen = {}
        for y in range(min(greys.height, still.height)):
            for x in range(16):
                seen.setdefault(max(a[x, y]), []).append(b[x, y])
        colours = [(g, tuple(sorted(c[i] for c in v)[len(v) // 2] for i in range(3))) for g, v in seen.items()]
        colours.sort()
        if colours[0][0] > 0:
            colours.insert(0, (0, colours[0][1]))
        if colours[-1][0] < 255:
            colours.append((255, colours[-1][1]))
        for picture in ("flowing", "camera"):
            save(recolour(Image.open(os.path.join(base, picture + ".png")).convert("RGBA"), colours), os.path.join(folder, picture + ".png"))
            if os.path.exists(os.path.join(base, picture + ".png.mcmeta")):
                open(os.path.join(folder, picture + ".png.mcmeta"), "w").write(open(os.path.join(base, picture + ".png.mcmeta")).read())
        count += 1
    return count


if __name__ == "__main__":
    print(materials(), "material pictures,", pikes(), "pike and crossguard looks,", patterns(), "pattern pictures,", molten(), "molten metals")

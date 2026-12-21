#!/usr/bin/env python3
"""
The wild goose (Andy's migration picks, 2026-12-21): its shape and sheet, spawn egg, raw and roast goose icons, item
models, loot, names and its honking call. All our own: the shape is boxes for CreatureModel.java (written as
assets/jaymoskingdoms/creature_models/wild_goose.json through tools/gen_creatures.py), painted in clean ramps (the Reason
look, docs/Vanilla-Style.md: no per-pixel noise, light from above, markings as shapes), the icons painted as shade grids
with tools/vanilla_style/vstyle.py, and the call synthesized from scratch with numpy and encoded with ffmpeg (libvorbis).
Run from kingdoms/:

    python3 -I tools/gen_wild_geese.py
"""
import json
import os
import subprocess
import sys
import tempfile
import wave

import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.join(HERE, "..", "..")
sys.path.insert(0, os.path.join(REPO, "tools"))
sys.path.insert(0, os.path.join(REPO, "tools", "vanilla_style"))
sys.path.insert(0, HERE)
import gen_creatures as gc  # noqa: E402
import vanilla_egg  # noqa: E402
import vstyle  # noqa: E402

ASSETS = gc.ROOT
DATA = os.path.join(ASSETS, "..", "..", "data", "jaymoskingdoms")
P = gc.P

# ---- the shape -------------------------------------------------------------------------------------------------------
# Ground is y=24; boxes are [x, y, z, width, height, depth] from the pivot; a child's pivot is from its parent's.
# A grey-brown goose with a black neck and head, a white cheek strap, a pale breast, a white rump band and dark feet.
# "flyneck"/"flyhead" stretch the neck out ahead in flight, "beatL"/"beatR" are slow deep wingbeats, "tuckR"/"tuckL"
# legs swing on the ground and fold back in flight (CreatureModel.java).
PARTS = [
    P("body", [0, 16, 0], [-3, -3, -6, 6, 6, 12], style="goose_body"),
    P("neck", [0, -2, -5], [-1, -8, -1, 2, 8, 2], "flyneck", "goose_black", "body"),
    P("head", [0, -8, 0], [-1.5, -2.5, -3, 3, 3, 4], "flyhead", "goose_head", "neck", eyes=dict(c="#0c0c0e", at=[1, 0], s=[1, 1])),
    P("bill", [0, -1, -3], [-0.5, -0.5, -3, 1, 1, 3], "", "goose_bill", "head"),
    P("wingL", [3, -2, -1], [0, 0, -4, 10, 1, 9], "beatL", "goose_wing", "body"),
    P("wingR", [-3, -2, -1], [-10, 0, -4, 10, 1, 9], "beatR", "goose_wing", "body"),
    P("tail", [0, -2, 6], [-2, -1, 0, 4, 2, 3], "", "goose_tail", "body"),
    P("legR", [-1.5, 19, 0], [-0.5, 0, -0.5, 1, 5, 1], "tuckR", "goose_foot"),
    P("legL", [1.5, 19, 0], [-0.5, 0, -0.5, 1, 5, 1], "tuckL", "goose_foot"),
    P("footR", [0, 4, 0], [-1, 0, -2, 2, 1, 2], "", "goose_foot", "legR"),
    P("footL", [0, 4, 0], [-1, 0, -2, 2, 1, 2], "", "goose_foot", "legL"),
]

# ramps, dark to light (4 steps each): every pixel is one of these
RAMPS = {
    "brown": ["4a3e32", "62523f", "7a6750", "93806a"],
    "pale": ["8c8172", "a89c8a", "c4b8a4", "dcd2c0"],
    "white": ["b9b6ae", "d6d3cb", "ebe8e0", "f8f6f0"],
    "black": ["0f0f11", "1a1a1d", "26262a", "333338"],
    "foot": ["17171a", "222226", "2e2e33", "3a3a40"],
}


def rgb(name, step):
    return gc.hexc(RAMPS[name][step]) + (255,)


def lit(face):
    """the ramp step a face gets: top the light end, sides the middle, underside darker (light from above)"""
    return {"top": 3, "bottom": 0}.get(face, 2 if face in ("front", "left") else 1)


def pixel(style, face, fx, fy, w, h, pal, rng):
    s = lit(face)
    if style == "goose_body":
        # grey-brown back with pale edged bars across it (clean stripes), a pale breast and belly, a white rump
        if face == "bottom":
            return rgb("pale", 1)
        if face == "front":
            return rgb("pale", 2)
        if face == "back":
            return rgb("white", 2) if fy > 0.35 else rgb("brown", 1)
        if face in ("left", "right") and fy > 0.6:
            return rgb("pale", 1 + (fy < 0.8))
        bar = int(fy * h if face == "top" else fx * w) % 3 == 0
        return rgb("pale", 1) if bar and face == "top" else rgb("brown", s - (1 if bar else 0))
    if style == "goose_black":
        return rgb("black", s)
    if style == "goose_head":
        # black, with the white strap from the cheek down under the chin
        if face in ("left", "right") and 0.25 < fx < 0.8 and fy > 0.3:
            return rgb("white", 2)
        if face == "bottom":
            return rgb("white", 1)
        return rgb("black", s)
    if style == "goose_bill":
        return rgb("black", max(0, s - 1))
    if style == "goose_wing":
        # brown coverts, the dark flight feathers along the trailing edge, a pale bar between
        along = fy if face in ("top", "bottom") else fx if face in ("left", "right") else 0.0
        if along > 0.72:
            return rgb("black", 2 if face == "top" else 1)
        if 0.6 < along <= 0.72:
            return rgb("pale", 2)
        return rgb("brown", 2 if face == "top" else 0)
    if style == "goose_tail":
        return rgb("white", 2) if face in ("top", "front") else rgb("black", 2)
    if style == "goose_foot":
        return rgb("foot", s)
    return gc.pixel(style, face, fx, fy, w, h, pal, rng)


# ---- icons -------------------------------------------------------------------------------------------------------------
# a dressed goose: the body, two drumsticks with bone ends, a little skin fold at the neck
BIRD = """
................
................
.......bbbb.....
.....bbbbbbbb...
....bbbbbbbbbb..
...bbbbbbbbbbbb.
...bbbbbbbbbbbb.
..bbbbbbbbbbbbb.
..bbbbbbbbbbbbb.
.lllbbbbbbbbbb..
lllllbbbbbbblll.
lllll.bbbbbllll.
.lll.......llll.
.oo.........lll.
oo...........oo.
o.............oo
"""
RAW = {"b": vstyle.ramp("8a5a4c", "b97c68", "d4988a", "e3ae9e", "ecc2b4", "f3d3c7", "f9e4dc"),
       "l": vstyle.ramp("7e5044", "a66c5c", "c88a7a", "d9a090", "e4b4a6", "eec6ba", "f6dad0"),
       "o": vstyle.ramp("8c8478", "b8b0a2", "d8d2c6", "e6e1d6", "eeeae2", "f6f3ee", "ffffff")}
ROAST = {"b": vstyle.ramp("3e1c08", "6a3210", "8e4a18", "b0661f", "c9842c", "dca044", "ecc06a"),
         "l": vstyle.ramp("3a1a08", "62300f", "844416", "a45c1c", "bf7a28", "d49640", "e6b660"),
         "o": RAW["o"]}


def icons():
    for name, ramps, glint in (("raw_goose", RAW, [(5, 5), (6, 4)]), ("cooked_goose", ROAST, [(5, 5), (6, 4), (4, 6)])):
        im = vstyle.parts(BIRD, ramps, glints={"b": glint}, order=["l", "o", "b"])
        im.save(os.path.join(gc.ITEMS, name + ".png"))
        with open(os.path.join(ASSETS, "items", name + ".json"), "w") as f:
            json.dump({"model": {"type": "minecraft:model", "model": "jaymoskingdoms:item/" + name}}, f, indent=2)
            f.write("\n")
        with open(os.path.join(ASSETS, "models", "item", name + ".json"), "w") as f:
            json.dump({"parent": "minecraft:item/generated", "textures": {"layer0": "jaymoskingdoms:item/" + name}}, f, indent=2)
            f.write("\n")


def egg():
    vanilla_egg.save(os.path.join(gc.ITEMS, "wild_goose_spawn_egg.png"), gc.hexc("7a6750"), gc.hexc("1a1a1d"))
    with open(os.path.join(ASSETS, "items", "wild_goose_spawn_egg.json"), "w") as f:
        json.dump({"model": {"type": "minecraft:model", "model": "jaymoskingdoms:item/wild_goose_spawn_egg"}}, f, indent=2)
        f.write("\n")
    with open(os.path.join(ASSETS, "models", "item", "wild_goose_spawn_egg.json"), "w") as f:
        json.dump({"parent": "minecraft:item/generated", "textures": {"layer0": "jaymoskingdoms:item/wild_goose_spawn_egg"}}, f, indent=2)
        f.write("\n")


# ---- loot, recipes, names --------------------------------------------------------------------------------------------

def count(item, least, most, cooked_if_burning=False):
    # (26.3 loot: each function is a "modifier" with a "type", its test a "condition" with a "type")
    modifiers = [{"type": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": least, "max": most}}]
    if cooked_if_burning:
        modifiers.append({"type": "minecraft:furnace_smelt", "condition": {"type": "minecraft:entity_properties", "entity": "this",
                          "predicate": {"minecraft:flags": {"is_on_fire": True}}}})
    modifiers.append({"type": "minecraft:enchanted_count_increase", "enchantment": "minecraft:looting",
                      "count": {"type": "minecraft:uniform", "min": 0.0, "max": 1.0}})
    return {"rolls": 1, "entries": [{"type": "minecraft:item", "name": item, "modifier": modifiers}]}


def data():
    loot = {"type": "minecraft:entity", "pools": [count("minecraft:feather", 1, 3), count("jaymoskingdoms:raw_goose", 1, 1, True)]}
    with open(os.path.join(DATA, "loot_table", "entities", "wild_goose.json"), "w") as f:
        json.dump(loot, f, indent=2)
        f.write("\n")
    for kind, time, rec in (("smelting", 200, "wild_goose_roast"), ("smoking", 100, "wild_goose_roast_smoking"),
                            ("campfire_cooking", 600, "wild_goose_roast_campfire")):
        with open(os.path.join(DATA, "recipe", rec + ".json"), "w") as f:
            json.dump({"type": "minecraft:" + kind, "category": "food", "ingredient": "jaymoskingdoms:raw_goose",
                       "result": {"id": "jaymoskingdoms:cooked_goose"}, "experience": 0.35, "cookingtime": time}, f, indent=2)
            f.write("\n")
    lang = {
        "entity.jaymoskingdoms.wild_goose": "Wild Goose",
        "item.jaymoskingdoms.wild_goose_spawn_egg": "Wild Goose Spawn Egg",
        "item.jaymoskingdoms.raw_goose": "Raw Goose",
        "item.jaymoskingdoms.cooked_goose": "Roast Goose",
        "subtitles.jaymoskingdoms.wild_goose.honk": "Goose honks",
        "subtitles.jaymoskingdoms.wild_goose.hurt": "Goose hurts",
        "subtitles.jaymoskingdoms.wild_goose.death": "Goose dies",
    }
    with open(os.path.join(ASSETS, "lang", "parts", "wild_geese.json"), "w") as f:
        json.dump(lang, f, indent=2)
        f.write("\n")


# ---- the call ----------------------------------------------------------------------------------------------------------
SR = 44100
SOUNDS = os.path.join(ASSETS, "sounds", "wild_goose")


def honk(rng, f0, length, nasal):
    """one honk: a buzzy, nasal tone that starts a little high and falls, with a hard start and a quick fade"""
    t = np.arange(int(length * SR)) / SR
    pitch = f0 * (1.0 + 0.12 * np.exp(-t * 18.0)) * (1.0 + 0.01 * np.sin(2 * np.pi * 6.0 * t))
    phase = 2 * np.pi * np.cumsum(pitch) / SR
    tone = sum((1.0 / k ** 0.6) * np.sin(k * phase + rng.uniform(0, 6.28)) for k in range(1, 18))
    spec = np.fft.rfft(tone)
    f = np.fft.rfftfreq(len(tone), 1.0 / SR)
    gain = 0.05 + sum(a / (1.0 + ((f - c) / bw) ** 2) for c, bw, a in ((nasal, 180, 1.0), (nasal * 2.1, 260, 0.7), (3100, 500, 0.35)))
    gain /= 1.0 + (f / 4500.0) ** 4
    tone = np.fft.irfft(spec * gain, len(tone))
    env = np.minimum(1.0, t / 0.012) * np.exp(-np.maximum(0.0, t - length * 0.55) * 22.0)
    noise = rng.normal(0, 1, len(t)) * np.exp(-t * 60.0) * 0.15
    return (tone / (np.max(np.abs(tone)) + 1e-9) + noise) * env


def write_ogg(path, x):
    x = x / (np.max(np.abs(x)) + 1e-9) * 0.85
    pcm = (x * 32767).astype(np.int16)
    with tempfile.TemporaryDirectory() as tmp:
        w = os.path.join(tmp, "a.wav")
        with wave.open(w, "wb") as out:
            out.setnchannels(1)
            out.setsampwidth(2)
            out.setframerate(SR)
            out.writeframes(pcm.tobytes())
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", w, "-c:a", "libvorbis", "-q:a", "4", path], check=True)


def sounds():
    os.makedirs(SOUNDS, exist_ok=True)
    rng = np.random.default_rng(1221)
    # the honks: one, or the two-note "ah-honk", at a few pitches
    for i, (notes, f0, nasal) in enumerate((((0.2,), 330, 900), ((0.11, 0.2), 360, 1000), ((0.18,), 300, 820),
                                             ((0.1, 0.17), 390, 1080))):
        parts = []
        for j, n in enumerate(notes):
            parts.append(honk(rng, f0 * (0.9 if j == 0 and len(notes) > 1 else 1.0), n, nasal))
            parts.append(np.zeros(int(0.05 * SR)))
        write_ogg(os.path.join(SOUNDS, "honk_%d.ogg" % (i + 1)), np.concatenate(parts))
    # hurt: a sharp, higher squawk; death: a falling, broken honk
    write_ogg(os.path.join(SOUNDS, "hurt.ogg"), honk(rng, 470, 0.14, 1300))
    write_ogg(os.path.join(SOUNDS, "death.ogg"), np.concatenate([honk(rng, 380, 0.16, 1000), np.zeros(int(0.04 * SR)),
                                                                 honk(rng, 280, 0.3, 760)]))


def main():
    spec = dict(scale=0.85, translucent=False, palette=("#7a6750", "#1a1a1d"), parts=PARTS)
    gc.pixel = pixel
    gc.build("wild_goose", spec)
    egg()
    icons()
    data()
    sounds()
    print("wild goose: shape, sheet, egg, icons, loot, recipes, names, calls")


if __name__ == "__main__":
    main()

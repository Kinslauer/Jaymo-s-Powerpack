"""The songbirds of the blossom lands (Kingdoms' blossomland.Songbird): Feudal Chronicles' five birds by Tanner Staheli,
ported by permission.

    python -I tools/feudal_birds.py <unzipped feudal_chronicles jar>

Feudal draws them over vanilla's parrot: one shape (an entity-model file) and five sheets. This turns that shape, in the
pose it stands in, into a shape file for CreatureModel (creature_models/songbird.json) and takes the five sheets as they
are. Left out: the blinking eyelids and the parrot's dance. Their calls in Feudal are cut from a commercial album, so none
of those come: the songs here are our own, made from scratch below and encoded with ffmpeg. Also writes the spawn egg,
loot, names and the sounds.json entries. Run it again and the shapes, sheets and data come out the same.
"""
import json
import os
import subprocess
import sys
import tempfile
import wave

import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "..", "kingdoms", "tools"))
import vanilla_egg  # noqa: E402

RES = os.path.join(HERE, "..", "kingdoms", "src", "main", "resources")
ASSETS = os.path.join(RES, "assets", "jaymoskingdoms")
DATA = os.path.join(RES, "data", "jaymoskingdoms")
SHEETS = {"redstart": "red_blue", "flycatcher": "blue", "white_eye": "green", "oriole": "yellow_blue", "tit": "grey"}


def save(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf8", newline="\n") as f:
        f.write(json.dumps(obj, indent=2) + "\n")


# ---- the shape -------------------------------------------------------------------------------------------------------

def find(part, name):
    if part.get("id") == name:
        return part
    for s in part.get("submodels", []):
        got = find(s, name)
        if got:
            return got
    return None


def shape(feudal):
    """The model file has x and y upside down to the game's; a box there is [x, y, z, w, h, d] from its part's pivot. The
    body's own boxes, and what hangs straight off it, are measured from the ground under it, its pivot 3 up. Where its
    parts sit and lean standing still is what its animation lines give with nothing moving."""
    with open(os.path.join(feudal, "assets", "minecraft", "optifine", "cem", "parrot.jem"), encoding="utf8") as f:
        body = next(m for m in json.load(f)["models"] if m["id"] == "body" and m.get("boxes"))
    parts, lift = [], 3.0

    def boxes(src, name, parent, pivot, rot, anim, up=0.0, extra=()):
        src_boxes = list(src.get("boxes", [])) + list(extra)
        for i, b in enumerate(src_boxes):
            x, y, z, w, h, d = b["coordinates"]
            first = i == 0
            # (a hair narrower where two boxes share a side, so they don't flicker)
            thin = 0.02 if name == "tail" else 0.0
            parts.append(dict(name=name if first else name + str(i + 1), parent=parent if first else name,
                              pivot=[round(v, 3) for v in pivot] if first else [0, 0, 0],
                              box=[round(-x - w + thin / 2, 3), round(-y - h + up, 3), z, w - thin, h, d], uv=b["textureOffset"],
                              anim=anim if first else "", rot=rot if first else None))

    boxes(body, "body", None, [0, 21, 1], [27.5, 0, 0], "birdbody", lift)
    boxes(find(body, "head2"), "head", "body", [0, -8 + lift, 0.8], [-27.5, 0, 0], "birdhead")
    boxes(find(body, "feathers"), "crest", "head", [0, -3, -1.75], [-15, 0, 0], "")
    for side, sign in (("left", 1), ("right", -1)):
        letter = side[0].upper()
        joint = find(body, side + "_wing_rotation2")
        tip = [dict(b, textureOffset=MIRRORED) for s in joint.get("submodels", []) for b in s["boxes"]]
        # (a joint of nothing at the shoulder, which the beat turns; the wing is set on it back to front, as Feudal has it)
        parts.append(dict(name="shoulder" + letter, parent="body", pivot=[1.5 * sign, -7 + lift, -0.3], box=[0, 0, 0, 0, 0, 0], uv=[0, 0],
                          anim="songwing" + letter, rot=[5, -8 * sign, 3 * sign]))
        boxes(joint, "wing" + letter, "shoulder" + letter, [0, 0.5, 1], [0, 180, 0], "", 0.0, tip)
        boxes(find(body, side + "_leg2"), "leg" + letter, "body", [0.8 * sign, -3.3 + lift, -0.3], [-29, 5 * sign, -2 * sign], "tuck" + letter)
    boxes(find(body, "tail2"), "tail", "body", [0, 0.469, 1.945], [20, 0, 0], "")
    save(os.path.join(ASSETS, "creature_models", "songbird.json"), dict(width=64, height=64, scale=0.8, translucent=False, parts=parts))


# the right wing's tip is the left's the other way round: its faces are laid out again, flipped, on an empty bit of the sheet
TIP, MIRRORED, TIP_SIZE = (12, 59), [40, 40], (1, 3, 2)


def mirrored_tip(im):
    w, h, d = TIP_SIZE
    (u, v), (mu, mv) = TIP, MIRRORED
    faces = {"up": (d, 0, w, d), "down": (d + w, 0, w, d), "right": (0, d, d, h), "front": (d, d, w, h), "left": (d + w, d, d, h), "back": (2 * d + w, d, w, h)}
    for to, frm in (("up", "up"), ("down", "down"), ("front", "front"), ("back", "back"), ("left", "right"), ("right", "left")):
        x, y, fw, fh = faces[frm]
        piece = im.crop((u + x, v + y, u + x + fw, v + y + fh)).transpose(Image.Transpose.FLIP_LEFT_RIGHT)
        im.paste(piece, (mu + faces[to][0], mv + faces[to][1]))


def sheets(feudal):
    for kind, src in SHEETS.items():
        im = Image.open(os.path.join(feudal, "assets", "minecraft", "textures", "entity", "parrot", "parrot_%s.png" % src)).convert("RGBA")
        assert im.size == (64, 64) and not im.crop((40, 40, 48, 46)).getbbox(), kind
        mirrored_tip(im)
        im.save(os.path.join(ASSETS, "textures", "entity", "creatures", "songbird_%s.png" % kind))


# ---- the songs: our own ----------------------------------------------------------------------------------------------

SR = 44100


def note(f0, f1, length, bend=1.0, warble=0.0, rate=40.0, soft=0.0, buzz=0.0):
    """One whistled note sliding from f0 to f1 Hz: nearly a pure tone, as a small bird's is, swelling and dying away."""
    t = np.linspace(0, 1, int(length * SR), endpoint=False)
    f = f0 + (f1 - f0) * t ** bend + warble * np.sin(2 * np.pi * rate * t * length)
    phase = 2 * np.pi * np.cumsum(f) / SR
    tone = np.sin(phase) + 0.12 * np.sin(2 * phase) + 0.03 * np.sin(3 * phase)
    if buzz:
        tone *= 1.0 - buzz * (0.5 + 0.5 * np.sin(2 * np.pi * 90.0 * t * length))
    return tone * np.sin(np.pi * t) ** 0.6 * (1.0 - soft)


def gap(length):
    return np.zeros(int(length * SR))


def line(*items):
    return np.concatenate([gap(i) if isinstance(i, float) else i for i in items])


def songs():
    """Each sings as its real kind does: the oriole low, slow and fluting; the flycatcher a clear whistle falling away into
    quick pips; the redstart a few sharp ticks and a trill; the tit thin high "si-si-si" and a dry churr; the white-eye a
    long quick warble that hurries up and down."""
    rng = np.random.default_rng(5)
    tick = lambda f: note(f, f * 0.8, 0.018)  # noqa: E731
    out = {}
    out["oriole"] = [
        line(note(1250, 1750, 0.17), 0.05, note(1900, 1700, 0.13), 0.04, note(1700, 2150, 0.15), 0.05, note(2200, 1180, 0.38, 0.7)),
        line(note(1500, 2050, 0.2), 0.06, note(1450, 1300, 0.14), 0.05, note(1900, 1250, 0.34, 0.8)),
        line(note(1300, 1500, 0.12), 0.05, note(1750, 2100, 0.14), 0.05, note(1600, 1850, 0.12), 0.06, note(2250, 1400, 0.42, 0.6)),
    ]
    out["flycatcher"] = [
        line(note(3600, 3500, 0.28), 0.07, note(3200, 3050, 0.24), 0.06, *[x for i in range(5) for x in (note(2900 - 90 * i, 2600 - 90 * i, 0.07), 0.035)],
             note(4400, 4200, 0.06), 0.03, note(4400, 4100, 0.06)),
        line(note(3900, 3700, 0.3), 0.06, *[x for i in range(6) for x in (note(3300 - 110 * i, 3050 - 110 * i, 0.06), 0.03)], note(2500, 2900, 0.16)),
    ]
    out["redstart"] = [
        line(*[x for _ in range(4) for x in (tick(5200), 0.11)], 0.05, *[x for i in range(9) for x in (note(4300 + 60 * i, 3800 + 60 * i, 0.028), 0.014)]),
        line(note(4700, 4900, 0.1), 0.06, tick(5000), 0.09, tick(5000), 0.1, *[x for i in range(12) for x in (note(4600 - 50 * i, 4100 - 50 * i, 0.024), 0.012)]),
    ]
    out["tit"] = [
        line(*[x for i in range(3) for x in (note(7100, 7400, 0.075, soft=0.15 * i), 0.06)]),
        line(*[x for i in range(4) for x in (note(7300, 7000, 0.06), 0.05)], 0.08, note(4100, 3700, 0.24, buzz=0.9)),
    ]
    runs = []
    for _ in range(3):
        f, piece = 3600.0, []
        for _ in range(16):
            g = float(np.clip(f + rng.uniform(-900, 900), 2700, 5000))
            piece += [note(f, g, rng.uniform(0.05, 0.1), warble=rng.uniform(0, 160)), float(rng.uniform(0.008, 0.03))]
            f = g
        runs.append(line(*piece))
    out["white_eye"] = runs
    out["hurt"] = [line(note(5200, 3600, 0.08), 0.02, note(4800, 3200, 0.07))]
    return out


def write_ogg(path, x):
    x = np.concatenate([x / np.max(np.abs(x)) * 0.8, gap(0.03)])
    with tempfile.TemporaryDirectory() as tmp:
        wav = os.path.join(tmp, "a.wav")
        with wave.open(wav, "wb") as out:
            out.setnchannels(1)
            out.setsampwidth(2)
            out.setframerate(SR)
            out.writeframes((x * 32767).astype(np.int16).tobytes())
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav, "-map_metadata", "-1", "-c:a", "libvorbis", "-q:a", "4", path], check=True)


def sounds():
    folder = os.path.join(ASSETS, "sounds", "songbird")
    os.makedirs(folder, exist_ok=True)
    entries = {}
    for kind, takes in songs().items():
        names = []
        for i, x in enumerate(takes):
            write_ogg(os.path.join(folder, "%s_%d.ogg" % (kind, i + 1)), x)
            names.append("jaymoskingdoms:songbird/%s_%d" % (kind, i + 1))
        # a song is heard a good way off, well before the bird is seen
        entries["songbird." + kind] = {"subtitle": "subtitles.jaymoskingdoms.songbird." + kind,
                                       "sounds": names if kind == "hurt" else [{"name": n, "attenuation_distance": 48} for n in names]}
    path = os.path.join(ASSETS, "sounds.json")
    with open(path, encoding="utf8", newline="") as f:
        raw = f.read()
    nl = "\r\n" if "\r\n" in raw else "\n"
    missing = {k: v for k, v in entries.items() if '"%s"' % k not in raw}
    if missing:
        block = json.dumps(missing, indent="\t")[2:-2].replace("\n", nl)
        cut = raw.rstrip().rindex("}")
        raw = raw[:cut].rstrip() + "," + nl + block + nl + raw[cut:]
        json.loads(raw)
        with open(path, "w", encoding="utf8", newline="") as f:
            f.write(raw)


def things():
    item = "songbird_spawn_egg"
    vanilla_egg.save(os.path.join(ASSETS, "textures", "item", item + ".png"), (150, 178, 62), (232, 148, 32))
    save(os.path.join(ASSETS, "items", item + ".json"), {"model": {"type": "minecraft:model", "model": "jaymoskingdoms:item/" + item}})
    save(os.path.join(ASSETS, "models", "item", item + ".json"), {"parent": "minecraft:item/generated", "textures": {"layer0": "jaymoskingdoms:item/" + item}})
    save(os.path.join(DATA, "loot_table", "entities", "songbird.json"), {"type": "minecraft:entity", "pools": [{"rolls": 1, "entries": [
        {"type": "minecraft:item", "name": "minecraft:feather", "modifier": [{"type": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": 0, "max": 1}}]}]}]})
    lang = {"entity.jaymoskingdoms.songbird": "Songbird", "item.jaymoskingdoms.songbird_spawn_egg": "Songbird Spawn Egg"}
    for kind, name in (("redstart", "Redstart"), ("flycatcher", "Flycatcher"), ("white_eye", "White-Eye"), ("oriole", "Oriole"), ("tit", "Long-Tailed Tit")):
        lang["entity.jaymoskingdoms.songbird." + kind] = name
        lang["subtitles.jaymoskingdoms.songbird." + kind] = name + " sings"
    lang["subtitles.jaymoskingdoms.songbird.hurt"] = "Songbird hurts"
    save(os.path.join(ASSETS, "lang", "parts", "songbirds.json"), lang)


def main(feudal):
    shape(feudal)
    sheets(feudal)
    sounds()
    things()
    print("songbirds: shape, 5 sheets, songs, egg, loot, names")


if __name__ == "__main__":
    main(sys.argv[1])

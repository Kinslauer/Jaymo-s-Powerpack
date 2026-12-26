"""Turns the oni of theblackchimera's Chimera's Knights (a Bedrock model and its animations) into our Pyre Keeper: an editable
Blockbench project, and the files GeckoLib draws it from. His pack itself is never committed; he allows its use here.

    python -I tools/bedrock_geckolib.py <the pack's resource folder>

Writes kingdoms/art/pyre_keeper.bbmodel, its geo, animations and texture, the texture's glowing pixels on a sheet of their own
(his skin marks them by being half clear), its boss bar and the outlaw lord's, the frames of his fire and the shadow he leaps from as particles, and its
sounds (made mono, so they come from where it stands; needs ffmpeg).
"""
import base64
import io
import json
import math
import os
import site
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.append(HERE)
sys.path.append(site.getusersitepackages())
from PIL import Image  # noqa: E402

import bbmodel_geckolib  # noqa: E402
from bedrock_fight_clips import Track, read  # noqa: E402

NAME = "pyre_keeper"
KINGDOMS = os.path.join(HERE, "..", "kingdoms")
ASSETS = os.path.join(KINGDOMS, "src", "main", "resources", "assets", "jaymoskingdoms")
#: his bones' names, where ours say more; the ones left out are his particle markers
BONES = {"rightItem": "weapon", "bone8": "glare", "bone9": "breath", "head3": "helmet_back"}
DROP = ("bone3", "locator")
#: shown only while it leaps
HIDDEN = ("glare", "breath")
ANIMATIONS = {"samurai_odachi.idle": "idle", "samurai_odachi.move": "walk", "samurai_odachi.attacktotarget": "run", "samurai_odachi.block": "guard_1",
              "samurai_odachi.block2": "guard_2", "samurai_odachi.block3": "guard_3", "samurai_odachi.attack_0": "sweep", "samurai_odachi.attack_1": "thrust",
              "samurai_odachi.attack": "cuts", "samurai_odachi.attack_2": "whirl", "oni_odachi.attack": "fire_cuts", "oni_odachi.attack_2": "fire_whirl",
              "oni_odachi.jump": "leap", "oni.draw_weapon": "draw"}
LOOPS = ("idle", "walk", "run")
BARS = {"rogue_swordsman": "pyre_keeper", "eastern_warlord": "outlaw_lord"}
SOUNDS = {"oni.ogg": "growl", "oni_die.ogg": "death", "oni_laugh.ogg": "laugh", **{"swing_flaming/swing_fire%d.wav" % n: "fire_swing_%d" % n for n in (1, 2, 3, 4)}}


def uid(n):
    return "7c1e0000-0000-4000-8000-%012x" % n


def png(image):
    out = io.BytesIO()
    image.save(out, "PNG")
    return "data:image/png;base64," + base64.b64encode(out.getvalue()).decode()


def keyframes(channel, data, length):
    """His keys, the curved stretches between them told in small straight steps."""
    track, times = Track(data), []
    for a, b in zip(track.keys, track.keys[1:]):
        times.append(a[0])
        if a[3] or b[3]:
            steps = max(1, round((b[0] - a[0]) / 0.05))
            times += [a[0] + (b[0] - a[0]) * i / steps for i in range(1, steps)]
    times.append(track.keys[-1][0])
    out = []
    for t in times:
        # (a key that jumps, from one value to another at once)
        jump = next((k for k in track.keys if k[0] == t and k[1] != k[2]), None)
        points = [jump[1], jump[2]] if jump else [track.at(t)]
        if out and not jump and len(times) > 2 and t != times[-1] and points == out[-1]["data_points_"]:
            continue
        out.append({"channel": channel, "time": round(t, 4), "interpolation": "linear", "data_points_": points,
                    "data_points": [dict(zip("xyz", [round(v, 3) for v in p])) for p in points]})
    for k in out:
        del k["data_points_"]
    return out


def unfolded(cube, mirror):
    """A cube's faces, those of one told only by the corner of its net spelled out."""
    if isinstance(cube["uv"], dict):
        return cube["uv"]
    u, v = cube["uv"]
    w, h, d = (math.floor(c) for c in cube["size"])
    faces = {"north": (u + d, v + d, w, h), "east": (u, v + d, d, h), "south": (u + 2 * d + w, v + d, w, h), "west": (u + d + w, v + d, d, h),
             "up": (u + d, v, w, d), "down": (u + d + w, v + d, w, -d)}
    if cube.get("mirror", mirror):
        faces["east"], faces["west"] = faces["west"], faces["east"]
        faces = {side: (a + c, b, -c, e) for side, (a, b, c, e) in faces.items()}
    return {side: {"uv": [a, b], "uv_size": [c, e]} for side, (a, b, c, e) in faces.items() if c and e}


def project(geo, animations, skin):
    n = [1]

    def new():
        n[0] += 1
        return uid(n[0])

    elements, groups, nodes, outliner = [], [], {}, []
    for bone in geo["bones"]:
        if bone["name"] in DROP:
            continue
        name = BONES.get(bone["name"], bone["name"])
        p, r = bone.get("pivot", [0, 0, 0]), bone.get("rotation", [0, 0, 0])
        group = {"name": name, "uuid": new(), "origin": [-p[0], p[1], p[2]], "rotation": [-r[0], -r[1], r[2]], "export": True}
        node = {"uuid": group["uuid"], "children": []}
        groups.append(group)
        nodes[name] = node
        parent = BONES.get(bone.get("parent"), bone.get("parent"))
        (nodes[parent]["children"] if parent else outliner).append(node)
        for i, cube in enumerate(bone.get("cubes", [])):
            o, s = cube["origin"], cube["size"]
            q, t = cube.get("pivot", [0, 0, 0]), cube.get("rotation", [0, 0, 0])
            faces = {}
            for side, uv in unfolded(cube, bone.get("mirror", False)).items():
                (a, b), (c, d) = uv["uv"], uv["uv_size"]
                faces[side] = {"uv": [a + c, b + d, a, b] if side in ("up", "down") else [a, b, a + c, b + d], "texture": 0}
                if uv.get("uv_rotation"):
                    faces[side]["rotation"] = uv["uv_rotation"]
            element = {"name": "%s_%d" % (name, i), "type": "cube", "uuid": new(), "from": [-(o[0] + s[0]), o[1], o[2]], "to": [-o[0], o[1] + s[1], o[2] + s[2]],
                       "origin": [-q[0], q[1], q[2]], "rotation": [-t[0], -t[1], t[2]], "faces": faces, "box_uv": False}
            if cube.get("inflate"):
                element["inflate"] = cube["inflate"]
            elements.append(element)
            node["children"].append(element["uuid"])
    ids = {g["name"]: g["uuid"] for g in groups}
    moves = []
    for his, ours in ANIMATIONS.items():
        a = animations["animation." + his]
        length, animators = float(a["animation_length"]), {}
        for bone, parts in a["bones"].items():
            name = BONES.get(bone, bone)
            if name in ids:
                keys = [k for channel in ("rotation", "position", "scale") if channel in parts for k in keyframes(channel, parts[channel], length)]
                animators[ids[name]] = {"name": name, "type": "bone", "keyframes": keys}
        for name in HIDDEN:
            if ids[name] not in animators:
                animators[ids[name]] = {"name": name, "type": "bone", "keyframes": keyframes("scale", 0, length)}
        moves.append({"uuid": new(), "name": ours, "loop": "loop" if ours in LOOPS else "hold", "length": length, "snapping": 20, "animators": animators})
    return {"meta": {"format_version": "5.0", "model_format": "bedrock", "box_uv": False}, "name": NAME, "resolution": {"width": skin.width, "height": skin.height},
            "elements": elements, "groups": groups, "outliner": outliner, "animations": moves,
            "textures": [{"name": NAME + ".png", "uuid": new(), "id": "0", "uv_width": skin.width, "uv_height": skin.height, "source": png(skin)}]}


def main():
    pack = sys.argv[1]
    geo = read(os.path.join(pack, "models", "entity", "the_oni.json"))["minecraft:geometry"][0]
    animations = read(os.path.join(pack, "animations", "odachi_wielding.animation.json"))["animations"]
    raw = Image.open(os.path.join(pack, "textures", "entity", "the_oni", "the_oni.png")).convert("RGBA")
    # his half-clear pixels are the ones that glow: whole on the skin, and alone on the sheet laid over it at full light
    skin, glow = raw.copy(), Image.new("RGBA", raw.size)
    s, g = skin.load(), glow.load()
    lit = 0
    for y in range(raw.height):
        for x in range(raw.width):
            r, gr, b, a = s[x, y]
            if 0 < a < 255:
                s[x, y] = (r, gr, b, 255)
                g[x, y] = (r, gr, b, 255)
                lit += 1
    data = project(geo, animations, skin)
    with open(os.path.join(KINGDOMS, "art", NAME + ".bbmodel"), "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, separators=(",", ":"))
    out, moves, sheet = bbmodel_geckolib.convert(data, NAME)
    for path, what in ((("geckolib", "models", "entity", NAME + ".geo.json"), out), (("geckolib", "animations", "entity", NAME + ".animation.json"), moves)):
        with open(os.path.join(ASSETS, *path), "w", encoding="utf-8", newline="\n") as f:
            json.dump(what, f, separators=(",", ":"))
    sheet.save(os.path.join(ASSETS, "textures", "entity", NAME + ".png"))
    glow.save(os.path.join(ASSETS, "textures", "entity", NAME + "_glow.png"))
    # the bars: his are drawn on a sheet the height of his whole screen, the bar itself 5 pixels down its middle
    bars = os.path.join(ASSETS, "textures", "gui", "sprites", "boss_bar")
    os.makedirs(bars, exist_ok=True)
    for his, ours in BARS.items():
        for part in ("empty", "filled"):
            folder = os.path.join(pack, "textures", "ui", "bossbars", his + "_bossbar")
            found = next(n for n in sorted(os.listdir(folder)) if part in n and n.endswith(".png"))
            image = Image.open(os.path.join(folder, found)).convert("RGBA")
            image.crop((0, 65, 174, 70)).save(os.path.join(bars, "%s_%s.png" % (ours, "background" if part == "empty" else "progress")))
    # his fire is 32 frames one under another; ours are a sprite each
    his, particles = os.path.join(pack, "textures", "particles"), os.path.join(ASSETS, "textures", "particle")
    fire = Image.open(os.path.join(his, "fire", "fire.png")).convert("RGBA")
    frames = fire.height // fire.width
    for i in range(frames):
        fire.crop((0, i * fire.width, fire.width, (i + 1) * fire.width)).save(os.path.join(particles, "pyre_fire_%d.png" % i))
    Image.open(os.path.join(his, "shadow.png")).convert("RGBA").save(os.path.join(particles, "pyre_shadow.png"))
    for name, sprites in (("pyre_fire", ["pyre_fire_%d" % i for i in range(frames)]), ("pyre_shadow", ["pyre_shadow"])):
        with open(os.path.join(ASSETS, "particles", name + ".json"), "w", encoding="utf-8", newline="\n") as f:
            json.dump({"textures": ["jaymoskingdoms:" + s for s in sprites]}, f, indent=2)
            f.write("\n")
    sounds = os.path.join(ASSETS, "sounds", NAME)
    os.makedirs(sounds, exist_ok=True)
    for theirs, ours in SOUNDS.items():
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", os.path.join(pack, "sounds", "the_oni", theirs), "-map_metadata", "-1", "-ac", "1",
                        "-c:a", "libvorbis", "-q:a", "4", "-fflags", "+bitexact", "-flags:a", "+bitexact", os.path.join(sounds, ours + ".ogg")], check=True)
    print(len(data["elements"]), "cubes,", len(data["groups"]), "bones,", lit, "glowing pixels")


if __name__ == "__main__":
    main()

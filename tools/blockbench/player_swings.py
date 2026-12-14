"""Player swings keyed in Blockbench: the rig, the way in and out, and the checks.

    python -I tools/blockbench/player_swings.py seed NAME          a swing's Emotecraft source as a file to import
    python -I tools/blockbench/player_swings.py export FILE        Blockbench's GeckoLib export into player_animations
    python -I tools/blockbench/player_swings.py --check            every swing in SWINGS, and the item preview's maths

The rig is `art/player_swings/player_swings.bbmodel` (format: GeckoLib Animated Model), with Player Animation Library's
bones at PAL's pivots (its docs' bone table, in Blockbench's axes: up +Y, forward -Z, the player's right +X): body (the
whole player, about the hips), torso, head, right_arm, left_arm, right_leg, left_leg, and right_item / left_item at the
hand's grip, where the held sword sits as vanilla's third-person hand puts it. Each swing is an animation in it.
Blockbench shows every bone of PAL's as the game does except the held item, which PAL turns in its own axis order:
load `tools/blockbench/pal_item_preview.js` as a Blockbench plugin and the item turns as in game too.

Working on a swing:
1. New swing from an old one: `seed NAME` writes `art/player_swings/NAME.seed.animation.json` (the same keys, eased and
   timed the same, read through PAL's own loader). In Blockbench, Animate tab, File > Import Animations, pick it.
2. Key it. Set the animation's snapping (Animation properties) to 120, its most: Blockbench rounds key times to the
   snapping on export, so at 24 or 20 a snap-back key (a spin ended on a whole turn and snapped to 0 a moment later, so
   it doesn't unwind as the swing fades out) merges into the spin's last key. Keep such a key 1/120 s after the one it
   follows (`seed` puts them there). Don't key at 0 s: PAL's fade in from the vanilla pose (beginTick) needs the first
   key later.
3. File > Export > Export GeckoLib Animations (or the MCP's geckolib_export_animations), then `export FILE`. Blockbench
   drops the player_animation_library block, so `export` puts it back from SWINGS (beginTick, endTick: Better Combat
   times the swing from endTick, PAL fades it out after it) and writes `player_animations/NAME.json`, then checks it.
4. Save the .bbmodel: it's the source.

Facts this rests on (read from PAL 1.2.8's jar): a Bedrock file's rotations are degrees and go straight onto the
model's parts (xRot = x), positions with y up, seconds x 20 = ticks, a key's easing shapes the stretch ending at it;
`body` turns the whole player about the hips; Emotecraft's `torso` loads as `body`.
"""
import glob
import json
import math
import os
import random
import re
import subprocess
import sys
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
ANIMS = os.path.join(REPO, "src", "main", "resources", "assets", "jaymospowers", "player_animations")
ART = os.path.join(REPO, "art", "player_swings")
BUILD = os.path.join(REPO, "build", "pal-harness")
PLUGIN = os.path.join(HERE, "pal_item_preview.js")
GRADLE = os.path.join(os.path.expanduser("~"), ".gradle", "caches", "modules-2", "files-2.1")

AUTHOR = "Jaymo's Powers"
# name -> the Emotecraft swing it was seeded from, and what its player_animation_library block says
SWINGS = {
    "sword_twirl_slash_bb": dict(source="sword_twirl_slash", beginTick=9.0, endTick=20.0,
                                 description="Sword: twirl it at your side, then cut across (keyed in Blockbench)"),
}
PAL_BONES = {"body", "torso", "head", "right_arm", "left_arm", "right_leg", "left_leg", "right_item", "left_item",
             "cape", "elytra"}


# ---- PAL, run from its own jar ----

def _newest(pattern):
    found = glob.glob(os.path.join(GRADLE, pattern))
    if not found:
        raise SystemExit(f"not in the gradle cache: {pattern} (build the mod once to fetch it)")
    return max(found, key=lambda p: [int(x) if x.isdigit() else 0 for x in re.split(r"[.-]", os.path.basename(p))])


def classpath():
    gradle = open(os.path.join(REPO, "build.gradle"), encoding="utf-8").read()
    pal_id = re.search(r"maven\.modrinth:player-animation-library:(\w+)", gradle).group(1)
    pal = _newest(f"maven.modrinth/player-animation-library/{pal_id}/*/player-animation-library-{pal_id}.jar")
    nested = os.path.join(BUILD, "nested")
    os.makedirs(nested, exist_ok=True)
    jars = [pal]
    with zipfile.ZipFile(pal) as z:
        for n in z.namelist():
            if n.startswith("META-INF/jars/") and n.endswith(".jar"):
                out = os.path.join(nested, os.path.basename(n))
                if not os.path.exists(out):
                    with open(out, "wb") as f:
                        f.write(z.read(n))
                jars.append(out)
    for lib in ("com.google.code.gson/gson/*/*/gson-*.jar", "it.unimi.dsi/fastutil/*/*/fastutil-*.jar",
                "org.joml/joml/*/*/joml-*.jar", "org.slf4j/slf4j-api/*/*/slf4j-api-*.jar"):
        jars.append(_newest(lib))
    return [j for j in jars if not j.endswith("-sources.jar")]


def pal(*args):
    cp = classpath()
    classes = os.path.join(BUILD, "classes")
    src = os.path.join(HERE, "pal", "PalTool.java")
    built = os.path.join(classes, "PalTool.class")
    if not os.path.exists(built) or os.path.getmtime(built) < os.path.getmtime(src):
        os.makedirs(classes, exist_ok=True)
        subprocess.run(["javac", "-nowarn", "-cp", os.pathsep.join(cp), "-d", classes, src], check=True,
                       capture_output=True)
    run = subprocess.run(["java", "-cp", os.pathsep.join(cp + [classes]), "PalTool", *args], capture_output=True,
                         text=True, encoding="utf-8")
    if run.returncode:
        raise SystemExit(f"PAL failed on {args}:\n{run.stderr}")
    return run.stdout


def pal_dump(path):
    return json.loads(pal("dump", path))[path]


# ---- the commands ----

def seed(name):
    swing = SWINGS[name]
    source = os.path.join(ANIMS, swing["source"] + ".json")
    os.makedirs(ART, exist_ok=True)
    out = os.path.join(ART, name + ".seed.animation.json")
    pal("tobedrock", source, out, name)
    doc = json.load(open(out, encoding="utf-8"))
    moved = 0
    for bone, channels in doc["animations"][name]["bones"].items():
        for ch, keys in channels.items():
            # Blockbench exports key times on a 1/120 s grid; a key PAL had a hair after the last (a spin's snap to 0, a
            # hold that carries the next easing) goes on the next grid point, so the export keeps both
            times = sorted(keys, key=float)
            placed = {}
            for t in times:
                n = float(t) * 120
                grid = round(n) if abs(n - round(n)) < 1e-6 else math.ceil(n)
                if grid in placed:
                    raise SystemExit(f"{name}: {bone} {ch} keys {placed[grid]} and {t} both land on {grid}/120 s")
                placed[grid] = t
                moved += grid != round(n) or abs(n - round(n)) >= 1e-6
            channels[ch] = {("%.6f" % (g / 120)).rstrip("0").rstrip(".") if g % 120 else "%d.0" % (g // 120):
                            keys[t] for g, t in sorted(placed.items())}
    with open(out, "w", encoding="utf-8", newline="\n") as f:
        json.dump(doc, f, indent=1)
        f.write("\n")
    print(f"wrote {os.path.relpath(out, REPO)} ({moved} keys moved onto Blockbench's 1/120 s grid): import it in "
          "Blockbench (Animate tab, File > Import Animations), then set the animation's snapping to 120")


def export(path):
    doc = json.load(open(path, encoding="utf-8"))
    names = list(doc.get("animations", {}))
    unknown = [n for n in names if n not in SWINGS]
    if unknown:
        raise SystemExit(f"not in SWINGS (add them there first): {unknown}")
    for name in names:
        anim = doc["animations"][name]
        swing = SWINGS[name]
        anim.setdefault("loop", "play_once")
        anim["player_animation_library"] = {
            "author": AUTHOR, "description": swing["description"], "beginTick": swing["beginTick"],
            "endTick": swing["endTick"], "applyBendToOtherBones": True}
        out = {"format_version": doc.get("format_version", "1.8.0"), "animations": {name: anim}}
        target = os.path.join(ANIMS, name + ".json")
        with open(target, "w", encoding="utf-8", newline="\n") as f:
            json.dump(out, f, indent=1)
            f.write("\n")
        print(f"wrote {os.path.relpath(target, REPO)}")
    problems = check_swings(names)
    for p in problems:
        print(p)
    sys.exit(1 if problems else 0)


def check_swings(names):
    problems = []
    for name in names:
        swing = SWINGS[name]
        path = os.path.join(ANIMS, name + ".json")
        if not os.path.exists(path):
            problems.append(f"{name}: no {os.path.relpath(path, REPO)} (run export)")
            continue
        anims = pal_dump(path)
        if name not in anims:
            problems.append(f"{name}: PAL loads {list(anims)} from it, not {name}")
            continue
        a = anims[name]
        for k in ("beginTick", "endTick"):
            if a["data"].get(k) != swing[k]:
                problems.append(f"{name}: {k} is {a['data'].get(k)}, SWINGS says {swing[k]}")
        if a["length"] < swing["endTick"]:
            problems.append(f"{name}: {a['length']} ticks long, shorter than its endTick {swing['endTick']}")
        for bone, channels in a["bones"].items():
            if bone not in PAL_BONES:
                problems.append(f"{name}: bone {bone!r} isn't one of PAL's player bones")
            for ch, axes in channels.items():
                for axis, keys in axes.items():
                    if keys and keys[0][0] <= 0:
                        problems.append(f"{name}: {bone} {ch} {axis} keyed at 0 s, which stops the fade in")
        source = os.path.join(ANIMS, swing["source"] + ".json")
        if os.path.exists(source):
            moved, changed, total = changes(pal_dump(source)[swing["source"]], a)
            print(f"{name}, against {swing['source']}: {len(changed)} of {total} axis keys changed, {moved} only moved "
                  f"onto Blockbench's 1/120 s grid")
            for line in changed:
                print("  " + line)
    return problems


GRID_TICKS = 20 / 120  # Blockbench's finest key spacing (snapping is capped at 120 a second)


def changes(old, new):
    """Each axis key of the swing that differs from its source, as PAL holds both. A key that only moved later by less
    than Blockbench's grid (a hold or snap key PAL had a hair after the one before it) counts as moved, not changed."""
    moved, changed, total = 0, [], 0
    for bone in sorted(set(old["bones"]) | set(new["bones"])):
        for ch in ("rotation", "position", "scale"):
            for axis in "xyz":
                a = old["bones"].get(bone, {}).get(ch, {}).get(axis, [])
                b = new["bones"].get(bone, {}).get(ch, {}).get(axis, [])
                total += max(len(a), len(b))
                for i in range(max(len(a), len(b))):
                    ka = a[i] if i < len(a) else None
                    kb = b[i] if i < len(b) else None
                    if ka is None or kb is None:
                        changed.append(f"{bone} {ch} {axis}: key {i} {'added' if ka is None else 'gone'}")
                        continue
                    same = abs(ka[2] - kb[2]) <= 2e-4 and ka[3] == kb[3]
                    dt = kb[0] - ka[0]
                    if same and abs(dt) <= 1e-3:
                        continue
                    if same and 0 < dt <= GRID_TICKS + 1e-3:
                        moved += 1
                        continue
                    changed.append(f"{bone} {ch} {axis} at tick {ka[0]:g}: {ka[2]:.4g} {ka[3]} -> "
                                   f"tick {kb[0]:g}: {kb[2]:.4g} {kb[3]}")
    return moved, changed, total


# ---- the item preview's maths, against the game's ----

def _mat(axis, a):
    c, s = math.cos(a), math.sin(a)
    return {"x": [[1, 0, 0], [0, c, -s], [0, s, c]], "y": [[c, 0, s], [0, 1, 0], [-s, 0, c]],
            "z": [[c, -s, 0], [s, c, 0], [0, 0, 1]]}[axis]


def _mm(*ms):
    out = [[1 if i == j else 0 for j in range(3)] for i in range(3)]
    for m in ms:
        out = [[sum(out[i][k] * m[k][j] for k in range(3)) for j in range(3)] for i in range(3)]
    return out


def _t(m):
    return [list(r) for r in zip(*m)]


def _euler(args, order):
    """three.js Euler(x, y, z, order) as a matrix: 'ZYX' is Z * Y * X, 'XYZ' is X * Y * Z."""
    x, y, z = args
    return _mm(*(_mat(o.lower(), {"X": x, "Y": y, "Z": z}[o]) for o in order))


def check_plugin():
    """The plugin's turn for random keys against PAL's: vanilla's hand turn, then Z(-y) Y(-z) X(-x), in the game's axes."""
    js = open(PLUGIN, encoding="utf-8").read()
    hand_m = re.search(r"new THREE\.Euler\(Math\.PI / 2, Math\.PI, 0, 'XYZ'\)", js)
    own_m = re.search(r"new THREE\.Euler\((-?)v\[(\d)\] \* d, (-?)v\[(\d)\] \* d, (-?)v\[(\d)\] \* d, '(\w+)'\)", js)
    if not hand_m or not own_m:
        return ["pal_item_preview.js: its two Euler turns aren't where this check reads them"]
    g = own_m.groups()
    spec = [(g[0] == "-", int(g[1])), (g[2] == "-", int(g[3])), (g[4] == "-", int(g[5]))]
    order = g[6]
    flip = _mat("z", math.pi)  # the game's model axes (Y down, right on -X) to Blockbench's
    hand_game = _mm(_mat("x", math.radians(-90)), _mat("y", math.radians(180)))
    hand_bb = _euler((math.pi / 2, math.pi, 0), "XYZ")
    rng = random.Random(7)
    worst = 0.0
    for _ in range(200):
        rx, ry, rz = (rng.uniform(-math.pi, math.pi) for _ in range(3))  # a key as the file holds it, in radians
        v = (-rx, -ry, rz)  # as Blockbench holds it
        own = _euler([(-1 if neg else 1) * v[i] for neg, i in spec], order)
        plugin = _mm(hand_bb, own, _t(hand_bb))
        pal_turn = _mm(_mat("z", -ry), _mat("y", -rz), _mat("x", -rx))
        game = _mm(flip, hand_game, pal_turn, _t(hand_game), _t(flip))
        worst = max(worst, max(abs(plugin[i][j] - game[i][j]) for i in range(3) for j in range(3)))
    print(f"item preview: worst matrix error {worst:.2e} over 200 random keys")
    return [] if worst < 1e-9 else [f"pal_item_preview.js turns the item unlike PAL (worst error {worst:.3f})"]


def main():
    args = sys.argv[1:]
    if args[:1] == ["seed"] and len(args) == 2:
        seed(args[1])
    elif args[:1] == ["export"] and len(args) == 2:
        export(args[1])
    elif args == ["--check"]:
        problems = check_plugin() + check_swings(list(SWINGS))
        for p in problems:
            print(p)
        print(f"{len(SWINGS)} swings checked, {len(problems)} problems")
        sys.exit(1 if problems else 0)
    else:
        print(__doc__)
        sys.exit(2)


if __name__ == "__main__":
    main()

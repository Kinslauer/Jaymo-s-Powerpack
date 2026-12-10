"""Converts Fiery Combat's third-person clips into Player Animation Library files.

    python3 -I ports/fiery-combat/convert_animations.py            (from the repo root)
    python3 -I ports/fiery-combat/convert_animations.py --kitchen  (Jaymo's Kitchen's copy, with the attack clips)

Source: fieryabyss's Fiery Combat add-on (`upstream.mcaddon`, credit and permission in `licenses/fiery-combat/CREDIT.md`):
`animations/fiery/override/humanoid.<weapon>.tpp.animation.json` and `humanoid.action.tpp.animation.json`. For each of
the four weapons (sword, rapier, greatsword, gauntlet) it takes base_pose, move_pose, base_guard, move_guard, parry_1 and
parry_2, and from the shared file stunned, roll and roll_backward. Output: one file per clip,
`fiery_<weapon>_<clip>.json` and `fiery_<clip>.json`, in Jaymo's Powers' and Jaymo's Kingdoms' `player_animations`
(the animation is named like its file, so its id is `jaymospowers:fiery_sword_base_guard` and so on).

What it had to do (checked against Player Animation Library 1.2.8's own loader and renderer, read from its jar and source):
 * Fiery's values are Molang, `v.is_first_person ? 0 : (x)`. The first-person half is theirs (every bone zeroed); ours
   keeps x. The clips are never played in first person (the mods leave it to the player's own arm).
 * Bedrock's rig is a tree (root > waist > body > head, arms; root > legs; an arm > its item). Player Animation Library
   poses the model's flat parts (torso = the body part, head, arms, legs; each item) and a bone it animates replaces the
   vanilla value. So every part gets its whole chain composed in: each keyframe time (and a few between) the chain's
   matrices are multiplied, the part's rotation read out as the model's own Euler order (Z, Y, X) and its pivot's
   travel as the part's position. Pivots are the Bedrock humanoid's (a waist turning on the hips, not the neck).
 * Rotations are read as the model's own angles (Bedrock's file values for the x, y and z of an arm are the same
   direction as `ModelPart`'s; the library's own `torso`, `head`, arm and leg bones go straight onto the parts).
 * A bone no one in the chain moves is left out, so the vanilla walk, look and swing still show through it.
 * The head keeps looking where its owner looks: its rotation axes are written `pal.disabled` (the library's own switch
   for "leave this axis to the vanilla pose") in the stances, guards and parries, and its position still follows the body.
 * The clips with `loop` in Fiery (poses) hold their last frame here, so a stance that steps in over 0.25 s stays stepped in.
"""
import importlib.util
import json
import math
import os
import re
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
OUT_DIRS = [
    os.path.join(ROOT, "src", "main", "resources", "assets", "jaymospowers", "player_animations"),
    os.path.join(ROOT, "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms", "player_animations"),
]
WEAPONS = ["sword", "rapier", "greatsword", "gauntlet"]
CLIPS = ["base_pose", "move_pose", "base_guard", "move_guard", "parry_1", "parry_2"]
SHARED = ["stunned", "roll", "roll_backward"]
# (Jaymo's Kitchen, `--kitchen`: its own combat mode's strings swing these too; Andy's Vanilla+ pick, 2026-12-10)
ATTACKS = {
    "sword": ["attack_1", "attack_2", "attack_3", "sprint_attack", "slam_attack_0", "slam_attack_1"],
    "greatsword": ["attack_1", "attack_2", "attack_3", "slam_attack_0", "slam_attack_1"],
    "rapier": ["attack_1", "attack_2", "attack_3", "attack_4", "sprint_attack"],
    "gauntlet": ["attack_1", "attack_2", "attack_3", "attack_4", "sprint_attack"],
}
KITCHEN_OUT = os.path.join(ROOT, "kitchen", "src", "main", "resources", "assets", "jaymoskitchen", "player_animations")
# clips where the head follows the body completely (a stunned head hangs, a roll tumbles it)
HEAD_FOLLOWS = {"stunned", "roll", "roll_backward"}
LOOPING = {"base_pose", "move_pose", "base_guard", "move_guard", "stunned"}
STEP = 0.05  # no more than this many seconds between samples

# Fiery's rig: the Bedrock humanoid, in the model's own space (x as in Bedrock, y down from the shoulders: 24 - Bedrock y,
# z as in Bedrock). bone -> (parent, pivot)
RIG = {
    "root": (None, (0.0, 24.0, 0.0)),
    "waist": ("root", (0.0, 12.0, 0.0)),
    "body": ("waist", (0.0, 0.0, 0.0)),
    "head": ("body", (0.0, 0.0, 0.0)),
    "rightArm": ("body", (-5.0, 2.0, 0.0)),
    "leftArm": ("body", (5.0, 2.0, 0.0)),
    "rightItem": ("rightArm", (-6.0, 9.0, 1.0)),
    "leftItem": ("leftArm", (6.0, 9.0, 1.0)),
    "rightLeg": ("root", (-1.9, 12.0, 0.0)),
    "leftLeg": ("root", (1.9, 12.0, 0.0)),
}
# the library's bones, the rig bone each is, and whether it's a part of the model (its pivot travels) or an item (local only)
PAL_BONES = [
    ("torso", "body"), ("head", "head"), ("right_arm", "rightArm"), ("left_arm", "leftArm"),
    ("right_leg", "rightLeg"), ("left_leg", "leftLeg"), ("right_item", "rightItem"), ("left_item", "leftItem"),
]
ITEMS = {"right_item", "left_item"}

VALUE = re.compile(r"^\s*(?:v|variable)\.is_first_person\s*\?\s*0\s*:\s*\((.*)\)\s*$")


# the one value that isn't a number: the roll's root turns the body to the way it travels (Molang over the body's yaw and
# velocity, which the library can't read). It's left at 0 here: the roll goes the way the body already faces, and the
# mods that play it turn the body to its way first, as their own dodges do.
DROPPED = []
WOBBLES = []


def number(raw):
    if isinstance(raw, (int, float)):
        return float(raw)
    m = VALUE.match(raw)
    inner = m.group(1) if m else raw
    try:
        return float(inner)
    except ValueError:
        if "query.body_y_rotation" in inner and "position_delta" in inner:
            DROPPED.append(inner)
            return 0.0
        if "query.anim_time" in inner and re.fullmatch(r"[-+*/().\d\s]*(math\.(sin|cos)\(query\.anim_time\*[\d.]+\)[-+*/().\d\s]*)+", inner):
            # a charge's shake (a sine over the clip's time): held at its middle, the shake left out (the library's own
            # Molang can't be written per keyframe here)
            WOBBLES.append(inner)
            held = re.sub(r"math\.sin\(query\.anim_time\*[\d.]+\)", "0", inner)
            held = re.sub(r"math\.cos\(query\.anim_time\*[\d.]+\)", "0", held)
            return float(eval(held, {"__builtins__": {}}, {}))
        raise SystemExit(f"a value this converter can't read: {raw!r}")


def vec(raw):
    return [number(v) for v in raw]


class Channel:
    """One bone's one channel: static, or keyed by time, linearly interpolated and held at both ends."""

    def __init__(self, raw):
        if isinstance(raw, dict):
            self.keys = sorted((float(t), vec(v)) for t, v in raw.items())
        else:
            self.keys = [(0.0, vec(raw))]

    def times(self):
        return [t for t, _ in self.keys] if len(self.keys) > 1 else []

    def at(self, t):
        keys = self.keys
        if t <= keys[0][0]:
            return list(keys[0][1])
        for (t0, v0), (t1, v1) in zip(keys, keys[1:]):
            if t <= t1:
                k = 0.0 if t1 == t0 else (t - t0) / (t1 - t0)
                return [a + (b - a) * k for a, b in zip(v0, v1)]
        return list(keys[-1][1])


def load_clip(animation):
    bones = {}
    for name, channels in animation.get("bones", {}).items():
        if name not in RIG:
            raise SystemExit(f"unknown bone {name!r}: the rig table needs it")
        bones[name] = {ch: Channel(channels[ch]) for ch in ("rotation", "position") if ch in channels}
    return bones


# ---- the little matrix library (3x3 rotation + translation, plain lists) --------------------------------------------
def rot_zyx(x, y, z):
    """Rz * Ry * Rx, angles in radians: the model's own order."""
    ca, sa, cb, sb, cc, sc = math.cos(x), math.sin(x), math.cos(y), math.sin(y), math.cos(z), math.sin(z)
    return [[cb * cc, sa * sb * cc - ca * sc, ca * sb * cc + sa * sc],
            [cb * sc, sa * sb * sc + ca * cc, ca * sb * sc - sa * cc],
            [-sb, sa * cb, ca * cb]]


def mul(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]


def apply(r, v):
    return [sum(r[i][k] * v[k] for k in range(3)) for i in range(3)]


class Pose:
    """A rotation and the place the origin goes: p -> r p + t."""

    def __init__(self, r, t):
        self.r, self.t = r, t

    def then(self, other):
        """self applied after other (self * other)."""
        return Pose(mul(self.r, other.r), [a + b for a, b in zip(apply(self.r, other.t), self.t)])

    def point(self, p):
        return [a + b for a, b in zip(apply(self.r, p), self.t)]


def local(bone, channels, t):
    """T(pivot) * T(position) * R(rotation) * T(-pivot), the bone's own motion about its pivot."""
    pivot = RIG[bone][1]
    rot = channels["rotation"].at(t) if "rotation" in channels else [0.0, 0.0, 0.0]
    pos = channels["position"].at(t) if "position" in channels else [0.0, 0.0, 0.0]
    r = rot_zyx(*(math.radians(a) for a in rot))
    shift = [pos[0], -pos[1], pos[2]]  # Bedrock's y is up
    around = apply(r, [-pivot[0], -pivot[1], -pivot[2]])
    return Pose(r, [pivot[i] + shift[i] + around[i] for i in range(3)])


def world(bone, bones, t, cache):
    if bone in cache:
        return cache[bone]
    parent = RIG[bone][0]
    own = local(bone, bones.get(bone, {}), t)
    pose = own if parent is None else world(parent, bones, t, cache).then(own)
    cache[bone] = pose
    return pose


def euler(r, anchor):
    """The model's (x, y, z) angles of a rotation, the equivalent triple nearest {@code anchor}."""
    y = -math.asin(max(-1.0, min(1.0, r[2][0])))
    if abs(math.cos(y)) > 1e-6:
        x = math.atan2(r[2][1], r[2][2])
        z = math.atan2(r[1][0], r[0][0])
    else:  # gimbal: all of it on x
        z = 0.0
        x = math.atan2(-r[1][2], r[1][1])
    options = [(x, y, z), (x + math.pi, math.pi - y, z + math.pi)]
    best = None
    for o in options:
        fitted = [o[i] + 2 * math.pi * round((anchor[i] - o[i]) / (2 * math.pi)) for i in range(3)]
        cost = sum((fitted[i] - anchor[i]) ** 2 for i in range(3))
        if best is None or cost < best[0]:
            best = (cost, fitted)
    return best[1]


def sample_times(bones, length):
    times = {0.0, length}
    for channels in bones.values():
        for channel in channels.values():
            times.update(channel.times())
    ordered = sorted(t for t in times if 0.0 <= t <= length)
    out = []
    for a, b in zip(ordered, ordered[1:]):
        out.append(a)
        steps = max(1, math.ceil((b - a) / STEP - 1e-9))
        out.extend(a + (b - a) * i / steps for i in range(1, steps))
    out.append(ordered[-1])
    return out


def moved(rig_bone, bones):
    """Whether this bone or anything above it in the rig is animated."""
    while rig_bone is not None:
        if rig_bone in bones:
            return True
        rig_bone = RIG[rig_bone][0]
    return False


def convert(name, animation, head_follows):
    bones = load_clip(animation)
    declared = float(animation.get("animation_length", 0))
    if declared >= 100.0:
        # The sentinel is sometimes also a final key at 1000. Drop that artificial endpoint, not the real last pose.
        for channels in bones.values():
            for channel in channels.values():
                channel.keys = [key for key in channel.keys if key[0] < 100.0] or channel.keys[:1]
    keyed = [t for ch in bones.values() for c in ch.values() for t in c.times()]
    last_key = max(keyed) if keyed else 0.0
    # PAL already holds the last frame; sampling the sentinel would add hundreds of thousands of identical keys.
    length = last_key if declared >= 100.0 and keyed else max(declared, last_key)
    if not keyed:
        length = 1.0
    times = sample_times(bones, length) if keyed else [0.0, length]
    out_bones = {}
    for pal, rig_bone in PAL_BONES:
        if pal in ITEMS and rig_bone not in bones or not moved(rig_bone, bones):
            continue
        rotations, positions = [], []
        previous = None
        for t in times:
            if pal in ITEMS:
                # an item turns in the hand: its own channel only (its position is in the item's frame, left to vanilla)
                channels = bones.get(rig_bone, {})
                rot = channels["rotation"].at(t) if "rotation" in channels else [0.0, 0.0, 0.0]
                angles = [math.radians(a) for a in rot]
                shift = [0.0, 0.0, 0.0]
            else:
                pose = world(rig_bone, bones, t, {})
                pivot = RIG[rig_bone][1]
                own = bones.get(rig_bone, {}).get("rotation")
                anchor = previous or ([math.radians(a) for a in own.at(t)] if own else [0.0, 0.0, 0.0])
                angles = euler(pose.r, anchor)
                where = pose.point(pivot)
                shift = [where[0] - pivot[0], -(where[1] - pivot[1]), where[2] - pivot[2]]
            previous = angles
            rotations.append([math.degrees(a) for a in angles])
            positions.append(shift)
        entry = {}
        keep_look = pal == "head" and not head_follows
        travels = pal not in ITEMS and any(any(abs(v) > 1e-4 for v in p) for p in positions)
        if keep_look and not travels:
            continue  # nothing of the head's is left to say: vanilla's look and place stay
        entry["rotation"] = track(times, rotations, disabled=keep_look)
        if travels:
            entry["position"] = track(times, positions)
        out_bones[pal] = entry
    animation_out = {
        "loop": "hold_on_last_frame" if name in LOOPING else "play_once",
        "animation_length": round(length if length > 0 else 1.0, 4),
        "bones": out_bones,
    }
    return animation_out


def track(times, values, disabled=False):
    if disabled:
        return ["pal.disabled", "pal.disabled", "pal.disabled"]
    if all(max(abs(a - b) for a, b in zip(v, values[0])) < 1e-3 for v in values):
        return [round(v, 4) for v in values[0]]
    frames = {}
    rounded = [[round(c, 4) for c in v] for v in values]
    for i, (t, v) in enumerate(zip(times, rounded)):
        if 0 < i < len(rounded) - 1:
            same_before = all(abs(a - b) < 1e-3 for a, b in zip(v, rounded[i - 1]))
            same_after = all(abs(a - b) < 1e-3 for a, b in zip(v, rounded[i + 1]))
            if same_before and same_after:
                continue
        # Keep the last sample of a held value. Without it PAL linearly drifts from the previous change to the next
        # one instead of holding until that next key's motion begins.
        frames["%.4f" % t] = {"vector": v, "easing": "linear"}
    return frames


def load_addon():
    spec = importlib.util.spec_from_file_location("fiery_unpack", os.path.join(HERE, "unpack.py"))
    unpack = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(unpack)
    out = tempfile.mkdtemp(prefix="fiery-addon-")
    unpack.main(out)
    return os.path.join(out, "rp", "animations", "fiery", "override")


def write(path, name, animation):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    doc = {"format_version": "1.8.0", "animations": {name: animation}}
    with open(path, "w", newline="\n") as f:
        json.dump(doc, f, indent=1)
        f.write("\n")


def main():
    kitchen = "--kitchen" in sys.argv[1:]
    source = load_addon()

    def read(fname):
        with open(os.path.join(source, fname), encoding="utf-8") as f:
            return json.load(f)["animations"]

    jobs = []
    for weapon in WEAPONS:
        anims = read(f"humanoid.{weapon}.tpp.animation.json")
        for clip in CLIPS:
            jobs.append((f"fiery_{weapon}_{clip}", clip, anims[f"animation.fiery_combat.humanoid.{weapon}.{clip}"]))
        if kitchen:
            for clip in ATTACKS[weapon]:
                jobs.append((f"fiery_{weapon}_{clip}", clip, anims[f"animation.fiery_combat.humanoid.{weapon}.{clip}"]))
    shared = read("humanoid.action.tpp.animation.json")
    for clip in SHARED:
        jobs.append((f"fiery_{clip}", clip, shared[f"animation.fiery_combat.humanoid.{clip}"]))
    count = 0
    for name, clip, animation in jobs:
        converted = convert(clip, animation, clip in HEAD_FOLLOWS)
        for out in [KITCHEN_OUT] if kitchen else OUT_DIRS:
            write(os.path.join(out, name + ".json"), name, converted)
            count += 1
    print(f"{len(jobs)} clips, {count} files written")
    if WOBBLES:
        print(f"shakes held still: {len(set(WOBBLES))} value(s)")
    if DROPPED:
        print(f"left at 0 (Molang the library can't read): {len(set(DROPPED))} value(s): {sorted(set(DROPPED))}")


if __name__ == "__main__":
    main()

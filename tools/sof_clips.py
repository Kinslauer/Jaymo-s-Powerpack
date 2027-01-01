"""Converts Spirit of Fight's hammer clips into Player Animation Library files for Jaymo's Kingdoms.

    python3 -I tools/sof_clips.py PATH/TO/SpiritOfFight-1.21.1-0.0.2.jar     (from the repo root)

Source: SolarMoon's Spirit of Fight (GPL-3.0, github.com/SolarMoonQAQ/Spirit-of-Fight, Modrinth HJyANn6k), the jar's
`spark_modules/spirit_of_fight.default/animations/minecraft/entity/player/fight_skill/`. The clips are GPL, so they go
only into Jaymo's Kingdoms (`licenses/spirit-of-fight`), never Powers or Kitchen; Powers plays them by id when Kingdoms
is there (combat.HammerSet). Andy's picks, 2026-12-18: their hammer string, second grip's moves, carry poses and guard; the one-handed axe's
string; both weapons' sprint and jump blows; the hammer's heavy dodges; their heavy hit reactions (h1); the vindicator's combat idle, walk and three attacks (m9); the bow's set (Andy's bow picks).

What it does (the math is Fiery's converter's, ports/fiery-combat/convert_animations.py, checked against Player Animation
Library 1.2.8's loader and renderer):
 * Their rig is Spark Core's Bedrock humanoid: root > body (hips, 16 up) > waist (12 up, the torso's cube) > head, arms;
   the legs under body; an item under its arm. The library poses the model's flat parts, each about its own pivot (the
   torso about the neck), so every part gets its whole chain composed in and its pivot's travel written as its position.
 * Their keys are Catmull-Rom (`lerp_mode`, `pre`/`post`) as well as linear: sampled every 0.05 s and written linear.
 * Their `timeline` (the Molang scripts: hit boxes, steps, sounds) is left out: HammerSet holds what the blows need of it
   (when each lands, when the next may start, the whirlwind's turns).
 * The head keeps looking where its owner looks (its rotation `pal.disabled`) except in the whirlwind, which spins it.
 * The walking, sprinting and moving-guard clips leave the legs to the vanilla walk, which follows any direction and pace.
   The vindicator's own walk carries its whole body half a block ahead of itself, so its hips are put back over those legs.
 * The guard is their block as the middle line; the high and low lines are it with both arms raised or lowered.
"""
import importlib.util
import json
import math
import os
import sys
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
_spec = importlib.util.spec_from_file_location("fiery_convert", os.path.join(ROOT, "ports", "fiery-combat", "convert_animations.py"))
FIERY = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(FIERY)

OUT = os.path.join(ROOT, "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms", "player_animations")
BASE = "spark_modules/spirit_of_fight.default/animations/minecraft/entity/player/fight_skill/"
STEP = 0.05

# their rig, in the model's own space (x as in Bedrock, y down from the shoulders: 24 - Bedrock y): bone -> (parent, pivot)
RIG = {
    "root": (None, (0.0, 24.0, 0.0)),
    "body": ("root", (0.0, 8.0, 0.0)),
    "waist": ("body", (0.0, 12.0, 0.0)),
    "head": ("waist", (0.0, 0.0, 0.0)),
    "rightArm": ("waist", (-5.0, 2.0, 0.0)),
    "leftArm": ("waist", (5.0, 2.0, 0.0)),
    "rightItem": ("rightArm", (-5.5, 10.0, 0.0)),
    "leftItem": ("leftArm", (5.5, 10.0, 0.0)),
    "rightLeg": ("body", (-1.9, 12.0, 0.0)),
    "leftLeg": ("body", (1.9, 12.0, 0.0)),
}
# the library's parts: its bone, the rig bone it is, and the pivot the library turns it about
PARTS = [
    ("torso", "waist", (0.0, 0.0, 0.0)), ("head", "head", (0.0, 0.0, 0.0)),
    ("right_arm", "rightArm", (-5.0, 2.0, 0.0)), ("left_arm", "leftArm", (5.0, 2.0, 0.0)),
    ("right_leg", "rightLeg", (-1.9, 12.0, 0.0)), ("left_leg", "leftLeg", (1.9, 12.0, 0.0)),
    ("right_item", "rightItem", None), ("left_item", "leftItem", None),
]
LEGS = {"right_leg", "left_leg"}

# (our clip, their file, their clip, loops, legs kept, head follows, arms' extra pitch in degrees)
JOBS = [
    # the string: chop, ram with the head, wide swipe, the leaping slam (Andy's a1)
    ("sof_hammer_chop", "hammer/hammer.ability.default.json", "hammer.default.combo.1", False, True, False, 0.0),
    ("sof_hammer_ram_thrust", "hammer/hammer.ability.default.json", "hammer.default.combo.2", False, True, False, 0.0),
    ("sof_hammer_swipe", "hammer/hammer.ability.special.json", "hammer.special.combo.1", False, True, False, 0.0),
    ("sof_hammer_slam", "hammer/hammer.ability.default.json", "hammer.default.combo.3", False, True, False, 0.0),
    # their second grip's own blows, learnt and put in a string (Andy's q1)
    ("sof_hammer_overhead", "hammer/hammer.ability.special.json", "hammer.special.combo.2", False, True, False, 0.0),
    ("sof_hammer_whirl", "hammer/hammer.ability.special.json", "hammer.special.combo.3", False, True, True, 0.0),
    # carried in combat mode (Andy's a9)
    ("sof_hammer_idle", "hammer/hammer.states.json", "state.hammer.default.land.idle", True, True, False, 0.0),
    ("sof_hammer_walk", "hammer/hammer.states.json", "state.hammer.default.land.move", True, False, False, 0.0),
    ("sof_hammer_walk_back", "hammer/hammer.states.json", "state.hammer.default.land.move_back", True, False, False, 0.0),
    ("sof_hammer_sprint", "hammer/hammer.states.json", "state.hammer.default.land.sprint", True, False, False, 0.0),
    ("sof_hammer_jump", "hammer/hammer.states.json", "state.hammer.default.jump", False, False, False, 0.0),
    ("sof_hammer_fall", "fightskill_hammer.json", "EntityState/hammer_fall", True, False, False, 0.0),
    # the guard: their block as the middle line, raised and lowered for the high and low (Andy's a10)
    ("sof_hammer_guard", "fightskill_hammer.json", "hammer:guard", True, True, False, 0.0),
    ("sof_hammer_guard_high", "fightskill_hammer.json", "hammer:guard", True, True, False, -30.0),
    ("sof_hammer_guard_low", "fightskill_hammer.json", "hammer:guard", True, True, False, 25.0),
    ("sof_hammer_move_guard", "fightskill_hammer.json", "hammer:guard", True, False, False, 0.0),
    ("sof_hammer_move_guard_high", "fightskill_hammer.json", "hammer:guard", True, False, False, -30.0),
    ("sof_hammer_move_guard_low", "fightskill_hammer.json", "hammer:guard", True, False, False, 25.0),
    # the sprint and jump blows (Andy's a6, a7): the hammer's running shoulder ram and leaping smash
    ("sof_hammer_sprint_ram", "hammer/hammer.ability.default.json", "hammer.default.sprint", False, True, False, 0.0),
    ("sof_hammer_jump_smash", "hammer/hammer.ability.default.json", "hammer.default.jump", False, True, False, 0.0),
    # the heavy dodges, four ways, for a hammer or a war axe in hand (Andy's a8)
    ("sof_hammer_dodge_forward", "hammer/hammer.ability.default.json", "hammer.default.dodge.forward", False, True, True, 0.0),
    ("sof_hammer_dodge_backward", "hammer/hammer.ability.default.json", "hammer.default.dodge.backward", False, True, True, 0.0),
    ("sof_hammer_dodge_left", "hammer/hammer.ability.default.json", "hammer.default.dodge.left", False, True, True, 0.0),
    ("sof_hammer_dodge_right", "hammer/hammer.ability.default.json", "hammer.default.dodge.right", False, True, True, 0.0),
    # the one-handed axe's string (Andy's a5): two chops, then the three cuts as its finisher; its sprint and jump blows
    ("sof_axe_chop", "axe/axe.skill.default.json", "axe.default.combo.1", False, True, False, 0.0),
    ("sof_axe_overhead", "axe/axe.skill.default.json", "axe.default.combo.2", False, True, False, 0.0),
    ("sof_axe_cuts", "axe/axe.skill.default.json", "axe.default.combo.3", False, True, False, 0.0),
    ("sof_axe_sprint_swing", "axe/axe.skill.default.json", "axe.default.sprint", False, True, False, 0.0),
    ("sof_axe_jump_chop", "axe/axe.skill.default.json", "axe.default.jump", False, True, False, 0.0),
    # the bow's string (Andy's bow picks b1): the spin shot, the limb jab, the spinning kick, the spin and long shot
    ("sof_bow_spin_shot", "bow/bow.ability.default.json", "bow.default.combo.1", False, True, True, 0.0),
    ("sof_bow_jab", "bow/bow.ability.default.json", "bow.default.combo.2", False, True, False, 0.0),
    ("sof_bow_kick", "bow/bow.ability.default.json", "bow.default.combo.3", False, True, True, 0.0),
    ("sof_bow_long_shot", "bow/bow.ability.default.json", "bow.default.combo.4", False, True, True, 0.0),
    # the aimed stance (s1): the hop that takes it up (and shoots), its three shots, the backflip back out (and shoots)
    ("sof_bow_take_aim", "bow/bow.ability.default.json", "bow.default.switch", False, True, False, 0.0),
    ("sof_bow_aimed_shot", "bow/bow.ability.special.json", "bow.special.combo.1", False, True, False, 0.0),
    ("sof_bow_cartwheel_shot", "bow/bow.ability.special.json", "bow.special.combo.2", False, True, True, 0.0),
    ("sof_bow_turn_shot", "bow/bow.ability.special.json", "bow.special.combo.3", False, True, True, 0.0),
    ("sof_bow_flip_out", "bow/bow.ability.special.json", "bow.special.switch", False, True, True, 0.0),
    # the backflip shot in the air (s2) and the sliding shot at a run (s3)
    ("sof_bow_backflip_shot", "bow/bow.ability.special.json", "bow.special.jump", False, True, True, 0.0),
    ("sof_bow_slide_shot", "bow/bow.ability.special.json", "bow.special.sprint", False, True, False, 0.0),
    # carried in combat mode, in either stance (m1)
    ("sof_bow_idle", "bow/bow.states.json", "state.bow.default.land.idle", True, True, False, 0.0),
    ("sof_bow_walk", "bow/bow.states.json", "state.bow.default.land.move", True, False, False, 0.0),
    ("sof_bow_walk_back", "bow/bow.states.json", "state.bow.default.land.move_back", True, False, False, 0.0),
    ("sof_bow_sprint", "bow/bow.states.json", "state.bow.default.land.sprint", True, False, False, 0.0),
    ("sof_bow_jump", "bow/bow.states.json", "state.bow.default.jump", False, False, False, 0.0),
    ("sof_bow_aimed_idle", "bow/bow.states.json", "state.bow.special.land.idle", True, True, False, 0.0),
    ("sof_bow_aimed_walk", "bow/bow.states.json", "state.bow.special.land.move", True, False, False, 0.0),
    ("sof_bow_aimed_walk_back", "bow/bow.states.json", "state.bow.special.land.move_back", True, False, False, 0.0),
    ("sof_bow_aimed_sprint", "bow/bow.states.json", "state.bow.special.land.sprint", True, False, False, 0.0),
    ("sof_bow_aimed_jump", "bow/bow.states.json", "state.bow.special.jump", False, False, False, 0.0),
]

# their heavy hit reactions (Andy's h1: heavy hits play theirs, by the blow, the part struck and the side; light hits keep
# our flinch): from the player's hit_animations/, a path starting "../" being beside fight_skill/
HITS = {"chop": ["jaw", "head_left", "head_right", "body_left", "body_right", ("leg_left2", "leg_left"), "leg_right"],
        "stab": ["head_left", "head_right", "body_left", "body_right", "leg_left", "leg_right"],
        "swipe": ["head_left", "head_right", "body_left", "body_right", "leg_left", "leg_right"],
        "upstroke": ["head_left", "head_right", "body_left", "body_right", "leg_left", "leg_right"]}
for _blow, _places in HITS.items():
    for _place in _places:
        _theirs, _ours = _place if isinstance(_place, tuple) else (_place, _place)
        JOBS.append((f"sof_hit_heavy_{_blow}_{_ours}", f"../hit_animations/hit_heavy_{_blow}.json", f"hit.heavy_{_blow}.{_theirs}",
                     False, True, True, 0.0))


# (Andy's m9) the vindicator's own: the vanilla illager rig, the body owning the torso and the arms about the neck
VINDICATOR_BASE = "spark_modules/spirit_of_fight.default/animations/minecraft/entity/vindicator/"
VINDICATOR_RIG = {
    "root": (None, (0.0, 24.0, 0.0)),
    "body": ("root", (0.0, 0.0, 0.0)),
    "head": ("body", (0.0, 0.0, 0.0)),
    "rightArm": ("body", (-5.0, 2.0, 0.0)),
    "leftArm": ("body", (5.0, 2.0, 0.0)),
    "nose": ("head", (0.0, 0.0, 0.0)),
    "rightItem": ("rightArm", (-5.5, 10.0, 0.0)),
    "leftItem": ("leftArm", (5.5, 10.0, 0.0)),
    "rightLeg": ("root", (-2.0, 12.0, 0.0)),
    "leftLeg": ("root", (2.0, 12.0, 0.0)),
}
VINDICATOR_PARTS = [
    ("torso", "body", (0.0, 0.0, 0.0)), ("head", "head", (0.0, 0.0, 0.0)),
    ("right_arm", "rightArm", (-5.0, 2.0, 0.0)), ("left_arm", "leftArm", (5.0, 2.0, 0.0)),
    ("right_leg", "rightLeg", (-2.0, 12.0, 0.0)), ("left_leg", "leftLeg", (2.0, 12.0, 0.0)),
    ("right_item", "rightItem", None), ("left_item", "leftItem", None),
]
VINDICATOR_JOBS = [
    ("sof_vindicator_idle", "state.json", "EntityState/idle_combat", True, True, False, 0.0),
    ("sof_vindicator_walk", "state.json", "EntityState/walk_combat", True, False, False, 0.0),
    ("sof_vindicator_swipe", "attack.json", "attack_swipe", False, True, True, 0.0),
    ("sof_vindicator_counter", "attack.json", "attack_counter", False, True, True, 0.0),
    ("sof_vindicator_sprint", "attack.json", "attack_sprint", False, True, True, 0.0),
]


class Channel:
    """One bone's one channel: static, or keyed (linear or Catmull-Rom, Bedrock's `pre`/`post`), held at both ends."""

    def __init__(self, raw, extra=(0.0, 0.0, 0.0)):
        self.extra = extra
        if isinstance(raw, dict):
            keys = []
            for t, v in raw.items():
                if isinstance(v, dict):
                    post = [float(c) for c in v.get("post", v.get("pre"))]
                    pre = [float(c) for c in v.get("pre", post)]
                    keys.append((float(t), pre, post, v.get("lerp_mode") == "catmullrom"))
                else:
                    vec = [float(c) for c in v]
                    keys.append((float(t), vec, vec, False))
            self.keys = sorted(keys, key=lambda k: k[0])
        else:
            vec = [float(c) for c in raw]
            self.keys = [(0.0, vec, vec, False)]

    def times(self):
        return [k[0] for k in self.keys] if len(self.keys) > 1 else []

    def at(self, t):
        keys = self.keys
        if t <= keys[0][0]:
            return self._plus(keys[0][2])
        for i in range(1, len(keys)):
            t1 = keys[i][0]
            if t > t1:
                continue
            t0 = keys[i - 1][0]
            k = 0.0 if t1 == t0 else (t - t0) / (t1 - t0)
            a, b = keys[i - 1][2], keys[i][1]
            if not keys[i - 1][3] and not keys[i][3]:
                return self._plus([x + (y - x) * k for x, y in zip(a, b)])
            p0 = keys[i - 2][2] if i >= 2 else a
            p3 = keys[i + 1][1] if i + 1 < len(keys) else b
            k2, k3 = k * k, k * k * k
            return self._plus([0.5 * (2 * p1 + (-q0 + p2) * k + (2 * q0 - 5 * p1 + 4 * p2 - q3) * k2 + (-q0 + 3 * p1 - 3 * p2 + q3) * k3)
                               for q0, p1, p2, q3 in zip(p0, a, b, p3)])
        return self._plus(keys[-1][2])

    def _plus(self, v):
        return [a + b for a, b in zip(v, self.extra)]


def load(animation, pitch):
    bones = {}
    for name, channels in animation.get("bones", {}).items():
        if name not in RIG:
            raise SystemExit(f"unknown bone {name!r}: the rig table needs it")
        out = {}
        for ch in ("rotation", "position"):
            if ch in channels:
                extra = (pitch, 0.0, 0.0) if ch == "rotation" and name in ("rightArm", "leftArm") else (0.0, 0.0, 0.0)
                out[ch] = Channel(channels[ch], extra)
        if pitch and name in ("rightArm", "leftArm") and "rotation" not in out:
            out["rotation"] = Channel([0.0, 0.0, 0.0], (pitch, 0.0, 0.0))
        bones[name] = out
    if pitch:
        for arm in ("rightArm", "leftArm"):
            bones.setdefault(arm, {"rotation": Channel([0.0, 0.0, 0.0], (pitch, 0.0, 0.0))})
    return bones


def local(bone, channels, t):
    """T(pivot) * T(position) * R(rotation) * T(-pivot), the bone's own motion about its pivot."""
    pivot = RIG[bone][1]
    rot = channels["rotation"].at(t) if "rotation" in channels else [0.0, 0.0, 0.0]
    pos = channels["position"].at(t) if "position" in channels else [0.0, 0.0, 0.0]
    r = FIERY.rot_zyx(*(math.radians(a) for a in rot))
    shift = [pos[0], -pos[1], pos[2]]  # Bedrock's y is up
    around = FIERY.apply(r, [-pivot[0], -pivot[1], -pivot[2]])
    return FIERY.Pose(r, [pivot[i] + shift[i] + around[i] for i in range(3)])


def world(bone, bones, t, cache):
    if bone in cache:
        return cache[bone]
    parent = RIG[bone][0]
    own = local(bone, bones.get(bone, {}), t)
    pose = own if parent is None else world(parent, bones, t, cache).then(own)
    cache[bone] = pose
    return pose


def moved(bone, bones):
    while bone is not None:
        if bone in bones:
            return True
        bone = RIG[bone][0]
    return False


def samples(bones, length):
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


def convert(animation, loops, legs, head_follows, pitch):
    bones = load(animation, pitch)
    length = float(animation.get("animation_length", 0.0)) or 1.0
    keyed = any(c.times() for ch in bones.values() for c in ch.values())
    times = samples(bones, length) if keyed else [0.0, length]
    out = {}
    for pal, bone, pivot in PARTS:
        if pal in LEGS and not legs:
            continue
        if pivot is None and bone not in bones or not moved(bone, bones):
            continue
        rotations, positions, previous = [], [], None
        for t in times:
            if pivot is None:
                # an item turns in the hand: its own channel only
                channel = bones[bone].get("rotation")
                angles = [math.radians(a) for a in (channel.at(t) if channel else [0.0, 0.0, 0.0])]
                shift = [0.0, 0.0, 0.0]
            else:
                pose = world(bone, bones, t, {})
                own = bones.get(bone, {}).get("rotation")
                anchor = previous or ([math.radians(a) for a in own.at(t)] if own else [0.0, 0.0, 0.0])
                angles = FIERY.euler(pose.r, anchor)
                where = pose.point(pivot)
                shift = [where[0] - pivot[0], -(where[1] - pivot[1]), where[2] - pivot[2]]
                if not legs and RIG is VINDICATOR_RIG:
                    hips = world("body", bones, t, {}).point((0.0, 12.0, 0.0))
                    shift[0] -= hips[0]
                    shift[2] -= hips[2]
            previous = angles
            rotations.append([math.degrees(a) for a in angles])
            positions.append(shift)
        entry = {}
        keep_look = pal == "head" and not head_follows
        travels = pivot is not None and any(any(abs(v) > 1e-4 for v in p) for p in positions)
        if keep_look and not travels:
            continue
        entry["rotation"] = FIERY.track(times, rotations, disabled=keep_look)
        if travels:
            entry["position"] = FIERY.track(times, positions)
        out[pal] = entry
    return {"loop": True if loops else "play_once", "animation_length": round(length, 4), "bones": out}


def main():
    if len(sys.argv) < 2:
        raise SystemExit(__doc__)
    with zipfile.ZipFile(sys.argv[1]) as jar:
        files = {}
        for name, fname, clip, loops, legs, head, pitch in JOBS:
            if fname not in files:
                path = BASE[:BASE.rstrip("/").rfind("/") + 1] + fname[3:] if fname.startswith("../") else BASE + fname
                files[fname] = json.loads(jar.read(path).decode("utf-8"))["animations"]
            FIERY.write(os.path.join(OUT, name + ".json"), name, convert(files[fname][clip], loops, legs, head, pitch))
        global RIG, PARTS
        RIG, PARTS = VINDICATOR_RIG, VINDICATOR_PARTS
        vfiles = {}
        for name, fname, clip, loops, legs, head, pitch in VINDICATOR_JOBS:
            if fname not in vfiles:
                vfiles[fname] = json.loads(jar.read(VINDICATOR_BASE + fname).decode("utf-8"))["animations"]
            FIERY.write(os.path.join(OUT, name + ".json"), name, convert(vfiles[fname][clip], loops, legs, head, pitch))
    print(f"{len(JOBS) + len(VINDICATOR_JOBS)} clips written to {os.path.relpath(OUT, ROOT)}")


if __name__ == "__main__":
    main()

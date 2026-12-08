"""Writes the fighting NPCs' stance clips (Kingdoms NpcStances): several stances for each of Fiery Combat's four weapon
sets, a breather, and the release out of a stance.

    python3 -I kingdoms/tools/gen_npc_stances.py

Andy's picks (2026-12-08, the NPC ponder page): "Two to four stances per weapon kind, eased between every few seconds,
with small weight shifts, re-grips and half steps in between", from "Fiery's clip, plus our own older fighting stance
(the one Fiery replaced), plus new variants I make from them". So for each weapon set (sword, greatsword, rapier,
gauntlet) this writes, into Kingdoms' player_animations:

- npc_<w>_stance_0: Fiery's own stance (the last frame of fiery_<w>_base_pose), alive;
- npc_<w>_stance_1: our older stance, Jaymo's Powers' ArmedPose (its ONE_STILL, TWO_STILL or FIST numbers), alive;
- npc_<w>_stance_2: Fiery's stance lowered: arms down a little, shoulders squarer, knees a little bent;
- npc_<w>_stance_3: Fiery's stance pressed: arms up a little, leaning in, the feet set wider;
- npc_<w>_breather: winded, bent forward, the weapon hanging, heaving for breath (its head stays free to watch you);
- npc_release (one for all): every part handed back to the game, faded into on the way out of a stance.

"Alive" is a four-second loop over the stance: breathing, the weight going from foot to foot, a half step out and back
with each foot in turn, and one re-grip (the hand turning on the hilt and settling). Every wave is whole over the loop,
so it never jumps where it starts again.

The clips are Bedrock animation JSON as Fiery's are (read by Player Animation Library): degrees, a part's rotation as
the game turns it (x below 0 lifts an arm forward, a torso's x above 0 leans it forward, its y above 0 brings the left
shoulder forward), its position in pixels. The head's rotation is left to the game ("pal.disabled"), so it keeps
looking at the foe.
"""
import json
import math
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ANIMS = os.path.join(ROOT, "src", "main", "resources", "assets", "jaymoskingdoms", "player_animations")
WEAPONS = ("sword", "greatsword", "rapier", "gauntlet")
BONES = ("torso", "head", "right_arm", "left_arm", "right_leg", "left_leg", "right_item")
LOOP = 4.0
STEP = 0.2
BREATH_LOOP = 2.0
OFF = "pal.disabled"


def last(value):
    """A channel's value at the end of a clip: a plain vector, or its last keyframe's."""
    if isinstance(value, dict):
        key = max(value, key=float)
        frame = value[key]
        return list(frame["vector"] if isinstance(frame, dict) else frame)
    return list(value)


def fiery_stance(weapon):
    """{bone: {"rotation": [...], "position": [...]}} as Fiery's stance ends."""
    with open(os.path.join(ANIMS, f"fiery_{weapon}_base_pose.json")) as f:
        clip = next(iter(json.load(f)["animations"].values()))
    pose = {}
    for bone, channels in clip["bones"].items():
        pose[bone] = {ch: last(v) for ch, v in channels.items()}
    for bone in BONES:
        pose.setdefault(bone, {})
        if bone != "right_item":
            pose[bone].setdefault("rotation", [0.0, 0.0, 0.0])
            pose[bone].setdefault("position", [0.0, 0.0, 0.0])
    pose["head"]["rotation"] = [OFF, OFF, OFF]
    return pose


def copy(pose):
    return {b: {ch: list(v) for ch, v in chans.items()} for b, chans in pose.items()}


def add(pose, bone, channel, delta):
    values = pose[bone].setdefault(channel, [0.0, 0.0, 0.0])
    pose[bone][channel] = [v if v == OFF else v + d for v, d in zip(values, delta)]


# Jaymo's Powers' ArmedPose, standing (radians, the game's signs, a right-hander's), carried over as it draws them.
ARMED_ONE = {"right_arm": (-0.75, -0.25, 0.1), "left_arm": (0.25, 0.0, -0.25)}
ARMED_TWO = {"right_arm": (-0.95, -0.35, 0.0), "left_arm": (-1.0, 0.75, 0.0)}
ARMED_FIST = {"right_arm": (-1.35, -0.38, 0.08), "left_arm": (-1.2, 0.35, -0.08)}
ARMED_YAW, ARMED_DROP, ARMED_STRIDE, ARMED_SPREAD, FIST_LEAN = -0.3, 0.6, 0.2, 0.08, 0.08


def armed_stance(weapon):
    """Our older stance: the weapon shoulder forward, the blade out ahead, the feet set fore and aft."""
    arms = {"greatsword": ARMED_TWO, "gauntlet": ARMED_FIST}.get(weapon, ARMED_ONE)
    yaw = ARMED_YAW
    lean = FIST_LEAN if weapon == "gauntlet" else 0.0
    pose = fiery_stance(weapon)
    drop = -ARMED_DROP
    pose["torso"] = {"rotation": [math.degrees(lean), math.degrees(yaw), 0.0], "position": [0.0, drop, 0.0]}
    pose["head"]["position"] = [0.0, drop, 0.0]
    for side, x in (("right_arm", -5.0), ("left_arm", 5.0)):
        pitch, turn, roll = arms[side]
        # the torso doesn't carry the arms round with it: each shoulder is set where the turned torso has it
        dx = x * math.cos(yaw) - x
        dz = -x * math.sin(yaw)
        pose[side] = {"rotation": [math.degrees(pitch), math.degrees(turn), math.degrees(roll)],
                      "position": [round(dx, 4), drop, round(dz, 4)]}
    stride, spread = math.degrees(ARMED_STRIDE), math.degrees(ARMED_SPREAD)
    pose["right_leg"] = {"rotation": [-stride, 0.0, spread], "position": [0.0, 0.0, 0.0]}
    pose["left_leg"] = {"rotation": [stride, 0.0, -spread], "position": [0.0, 0.0, 0.0]}
    return pose


def lowered(weapon):
    pose = fiery_stance(weapon)
    add(pose, "right_arm", "rotation", (16.0, 0.0, 0.0))
    add(pose, "left_arm", "rotation", (12.0, 0.0, 0.0))
    pose["torso"]["rotation"][1] *= 0.7
    for bone in ("torso", "head", "right_arm", "left_arm"):
        add(pose, bone, "position", (0.0, -0.6, 0.0))
    add(pose, "right_leg", "rotation", (-6.0, 0.0, 0.0))
    add(pose, "left_leg", "rotation", (6.0, 0.0, 0.0))
    return pose


def pressed(weapon):
    pose = fiery_stance(weapon)
    add(pose, "right_arm", "rotation", (-10.0, 0.0, 0.0))
    add(pose, "left_arm", "rotation", (-8.0, 0.0, 0.0))
    add(pose, "torso", "rotation", (5.0, 0.0, 0.0))
    add(pose, "torso", "position", (0.0, -0.3, -0.4))
    add(pose, "head", "position", (0.0, -0.3, -0.4))
    add(pose, "right_leg", "rotation", (-5.0, 0.0, 3.0))
    add(pose, "left_leg", "rotation", (5.0, 0.0, -3.0))
    return pose


def breather(weapon):
    """Winded: bent over, the weapon arm hanging, the other hand toward the knee."""
    pose = fiery_stance(weapon)
    pose["torso"] = {"rotation": [14.0, pose["torso"]["rotation"][1] * 0.4, 0.0], "position": [0.0, -1.2, -1.0]}
    pose["head"]["position"] = [0.0, -1.2, -2.2]
    pose["right_arm"] = {"rotation": [-12.0, -6.0, 8.0], "position": [0.0, -1.2, -2.0]}
    pose["left_arm"] = {"rotation": [-28.0, 10.0, -6.0], "position": [0.0, -1.2, -2.0]}
    pose["right_leg"] = {"rotation": [-8.0, 0.0, 4.0], "position": [0.0, 0.0, 0.0]}
    pose["left_leg"] = {"rotation": [6.0, 0.0, -4.0], "position": [0.0, 0.0, 0.0]}
    if "right_item" in pose and "rotation" in pose["right_item"]:
        pose["right_item"]["rotation"] = [p * 0.3 for p in pose["right_item"]["rotation"]]
    return pose


def bump(t, start, end):
    """0 outside start..end, rising smoothly to 1 at the middle and back."""
    if t <= start or t >= end:
        return 0.0
    return math.sin(math.pi * (t - start) / (end - start)) ** 2


def alive(pose, t, seed):
    """The stance at t seconds into its loop: breath, weight from foot to foot, a half step each side, a re-grip."""
    p = copy(pose)
    breath = math.sin(2 * math.pi * t / 2.0)
    weight = math.sin(2 * math.pi * (t / LOOP + seed))
    add(p, "torso", "rotation", (1.2 * breath, 0.0, 1.0 * weight))
    add(p, "right_arm", "rotation", (2.5 * breath, 0.0, 0.0))
    add(p, "left_arm", "rotation", (-2.0 * breath, 0.0, 0.0))
    for bone in ("torso", "head", "right_arm", "left_arm"):
        add(p, bone, "position", (0.35 * weight, 0.15 * breath, 0.0))
    # a half step out and back with one foot, then the other
    a = (0.6 + seed * 1.6) % LOOP
    right = bump(t, a, a + 0.8) if a + 0.8 <= LOOP else bump((t - a) % LOOP, 0.0, 0.8)
    b = (a + 2.0) % LOOP
    left = bump(t, b, b + 0.8) if b + 0.8 <= LOOP else bump((t - b) % LOOP, 0.0, 0.8)
    add(p, "right_leg", "rotation", (-7.0 * right, 0.0, 1.5 * weight))
    add(p, "right_leg", "position", (0.0, 0.4 * right, -0.6 * right))
    add(p, "left_leg", "rotation", (-7.0 * left, 0.0, 1.5 * weight))
    add(p, "left_leg", "position", (0.0, 0.4 * left, -0.6 * left))
    # the re-grip: the hand turns on the hilt and settles
    g = (2.4 + seed * 0.9) % (LOOP - 0.6)
    grip = bump(t, g, g + 0.5)
    add(p, "right_arm", "rotation", (-2.0 * grip, 6.0 * grip, 0.0))
    if "right_item" in p:
        add(p, "right_item", "rotation", (0.0, 0.0, 16.0 * grip))
    return p


def heaving(pose, t):
    """Heavy breaths, a second each: the back rises and falls."""
    p = copy(pose)
    breath = math.sin(2 * math.pi * t / 1.0)
    add(p, "torso", "rotation", (2.5 * breath, 0.0, 0.0))
    add(p, "right_arm", "rotation", (1.5 * breath, 0.0, 0.0))
    add(p, "left_arm", "rotation", (1.5 * breath, 0.0, 0.0))
    for bone in ("torso", "head", "right_arm", "left_arm"):
        add(p, bone, "position", (0.0, 0.35 * breath, 0.0))
    return p


def keyed(frames, length):
    """[(t, pose)] into Bedrock bones: a channel that never changes is written once, else keyed at every frame."""
    bones = {}
    for bone in frames[0][1]:
        out = {}
        for channel in frames[0][1][bone]:
            values = [f[1][bone][channel] for f in frames]
            if all(v == values[0] for v in values):
                out[channel] = [v if v == OFF else round(v, 4) for v in values[0]]
            else:
                out[channel] = {f"{t:.4f}": {"vector": [v if v == OFF else round(v, 4) for v in f[1][bone][channel]],
                                             "easing": "linear"} for t, f in zip([fr[0] for fr in frames], frames)}
        if out:
            bones[bone] = out
    return bones


def write(name, loop, length, bones):
    with open(os.path.join(ANIMS, name + ".json"), "w", newline="\n") as f:
        json.dump({"format_version": "1.8.0", "animations": {name: {"loop": loop, "animation_length": length, "bones": bones}}},
                  f, indent=1)
        f.write("\n")


def looped(name, pose, seed):
    frames = []
    steps = int(round(LOOP / STEP))
    for i in range(steps + 1):
        t = i * STEP
        frames.append((t, alive(pose, t % LOOP, seed)))
    write(name, True, LOOP, keyed(frames, LOOP))


def main():
    for w in WEAPONS:
        looped(f"npc_{w}_stance_0", fiery_stance(w), 0.0)
        looped(f"npc_{w}_stance_1", armed_stance(w), 0.25)
        looped(f"npc_{w}_stance_2", lowered(w), 0.5)
        looped(f"npc_{w}_stance_3", pressed(w), 0.75)
        frames = [(i * STEP, heaving(breather(w), i * STEP)) for i in range(int(round(BREATH_LOOP / STEP)) + 1)]
        write(f"npc_{w}_breather", True, BREATH_LOOP, keyed(frames, BREATH_LOOP))
    release = {bone: {"rotation": [OFF, OFF, OFF], "position": [OFF, OFF, OFF]} for bone in BONES if bone != "right_item"}
    write("npc_release", "hold_on_last_frame", 0.5, release)
    print("wrote", len(WEAPONS) * 5 + 1, "clips to", ANIMS)


if __name__ == "__main__":
    main()

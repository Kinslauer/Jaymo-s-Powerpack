"""Writes Jaymo's Armory's own Better Combat animations and attack combos.

    python -I tools/combat_animations.py

Animations go to assets/jaymospowers/player_animations (the Emotecraft JSON that Better Combat's animations use, read
by Player Animation Library): ticks, radians, and each part's pose as pitch/yaw/roll plus its pivot x/y/z in model
pixels. Arm pitch below 0 lifts the arm forward; roll above 0 swings the hand toward the player's right; the head
and arms follow the torso. On `rightItem` the roll spins the held item round the forearm, which is how the
quarterstaff twirls (its model is held by the middle, see armory_assets.py), the pitch flips it end over end, and the
yaw only turns it about its own length.

Combos go to data/jaymospowers/weapon_attributes/combo_*.json; each weapon's own file names one as its parent (the
Armory's from armory_assets.py, the rest from OTHER_WEAPONS here). Better
Combat lands the hit at `upswing` of the swing, and plays an animation so that its endTick is the end of the swing.
A spin can't unwind on the way back to rest, so every spin ends on a whole turn and snaps back to 0 in the same
instant (`snap`), which looks the same.
"""
import json
import math
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "src", "main", "resources")
ANIMS = os.path.join(RES, "assets", "jaymospowers", "player_animations")
ATTRS = os.path.join(RES, "data", "jaymospowers", "weapon_attributes")
NS = "jaymospowers"
TURN = 2 * math.pi

CHANNELS = ("pitch", "yaw", "roll", "x", "y", "z")
REST = {
    "head": {}, "torso": {}, "rightItem": {},
    "rightArm": {"x": -5, "y": 2}, "leftArm": {"x": 5, "y": 2},
    "rightLeg": {"x": -1.9, "y": 12}, "leftLeg": {"x": 1.9, "y": 12},
}


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", newline="\n") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


def animation(name, description, begin, end, stop, frames):
    """frames: (tick, easing into this frame, {part: {channel: value}}). A part keeps its last value for channels a
    frame leaves out. The format eases the stretch after a keyframe by that keyframe's easing, hence the shift."""
    last = {}
    moves = []
    leaving = [f[1] for f in frames[1:]] + ["EASEINOUTQUAD"]
    for (tick, _, parts), easing in zip(frames, leaving):
        for part, pose in parts.items():
            now = {**REST[part], **last.get(part, {}), **pose}
            last[part] = now
            for ch in CHANNELS:
                moves.append({"tick": tick, "easing": easing, "turn": 0, part: {ch: round(now.get(ch, 0.0), 4)}})
    write(os.path.join(ANIMS, name + ".json"), {
        "name": name, "author": "Jaymo's Powers", "description": description,
        "emote": {"isLoop": "false", "returnTick": 2, "beginTick": begin, "endTick": end, "stopTick": stop,
                  "degrees": False, "moves": moves}})


def snap(tick, parts):
    """The instant after `tick`: a spin that just finished whole turns goes back to 0 (or the given values)."""
    return (round(tick + 0.05, 2), "LINEAR", parts)


def hold(*parts):
    """Keep these parts where they are at this frame (else they drift toward the next keyframe early)."""
    return {part: {} for part in parts}


def spin(start, end, total, steps, part, channel, extra=None):
    """Frames turning `part`'s `channel` from 0 to `total` between ticks, starting from rest and slowing to a stop at
    the end: the keys are spaced along an ease-in-out curve, the first stretch eases in, the last eases out, and the
    ones between are straight (an eased curve on each would stop the spin at every key). `extra(f)` adds more parts
    turning with it at fraction f of the way (a whirl's torso and feet)."""
    frames = []
    for i in range(1, steps + 1):
        u = i / steps
        f = u * u * (3 - 2 * u)
        easing = "EASEINQUAD" if i == 1 else "EASEOUTQUAD" if i == steps else "LINEAR"
        parts = {part: {channel: total * f}}
        if extra:
            parts.update(extra(f))
        frames.append((round(start + (end - start) * u, 2), easing, parts))
    return frames


# --- the quarterstaff ---------------------------------------------------------------------------------------------
# (0.15.42) Every animation here was re-keyed: a wind-up before the hit and a follow-through after it, the head looking
# toward the blade, the torso and the legs (a step or a weight shift) in on it, and eased curves. The hit's own
# keyframe, beginTick, endTick and stopTick are as they were (Better Combat's damage window hangs on them).

STAFF_GUARD = {
    "rightArm": {"pitch": -0.85, "yaw": -0.25, "roll": 0.15, "z": -0.8},
    "leftArm": {"pitch": -1.05, "yaw": 0.35, "roll": 0.9, "x": 5.2, "z": -1.2},
}
STANCE_REST = {"head": {"pitch": 0, "yaw": 0}, "rightLeg": {"pitch": 0, "yaw": 0, "z": 0},
               "leftLeg": {"pitch": 0, "yaw": 0, "z": 0}}


def staff_twirl_front():
    """Draw the staff back, step in and let go with the left hand, and spin it like a propeller in front of you, twice
    round."""
    coil = {"rightArm": {"pitch": -0.95, "yaw": 0.3, "roll": 0.1, "x": -5, "y": 2, "z": -0.4},
            "leftArm": {"pitch": -0.8, "yaw": 0.3, "roll": 0.5, "x": 5, "y": 2, "z": -0.6},
            "torso": {"yaw": -0.3, "pitch": 0.05}, "rightItem": {"roll": 0},
            "head": {"pitch": 0.15, "yaw": -0.1},
            "rightLeg": {"pitch": 0.2}, "leftLeg": {"pitch": -0.05}}
    reach = {"rightArm": {"pitch": -1.5, "yaw": -0.15, "roll": 0.0, "x": -5, "y": 2, "z": -1.2},
             "leftArm": {"pitch": -0.35, "yaw": 0.0, "roll": -0.45, "x": 5, "y": 2, "z": 0},
             "torso": {"yaw": 0.2, "pitch": -0.08}, "rightItem": {"roll": 0},
             "head": {"pitch": 0.2, "yaw": 0.1},
             "rightLeg": {"pitch": 0.25}, "leftLeg": {"pitch": -0.3}}
    frames = [(2, "EASEOUTQUAD", coil), (4, "EASEINOUTQUAD", reach)]
    # 2 turns, quick in the middle, ticks 4..16
    twirl = spin(4, 16, 2 * TURN, 6, "rightItem", "roll")
    # tick 10: push in, the weight onto the front foot
    twirl[2][2].update({"rightArm": {"z": -2.2, "pitch": -1.55}, "torso": {"yaw": -0.1},
                        "leftLeg": {"pitch": -0.4}, "rightLeg": {"pitch": 0.3}})
    twirl[-1][2].update(hold("rightArm", "leftArm", "torso", "head", "rightLeg", "leftLeg"))
    frames += twirl
    frames.append(snap(16, {"rightItem": {"roll": 0}}))
    # carried on round into the guard
    frames.append((18, "EASEOUTQUAD", {"torso": {"yaw": -0.2, "pitch": 0.02}, "head": {"yaw": -0.05},
                                       "rightArm": {"pitch": -1.0, "z": -1.0}}))
    frames.append((20, "EASEINOUTQUAD", {**STAFF_GUARD, "torso": {"yaw": 0, "pitch": 0}, **STANCE_REST}))
    animation("staff_twirl_front", "Quarterstaff: twirl in front like a propeller", 4, 20, 28, frames)


def staff_whirlwind():
    """Wind up the other way, then the staff held out to the right, still twirling, as you turn a full circle."""
    coil = {"rightArm": {"pitch": -0.55, "yaw": 0.2, "roll": 0.85, "x": -5, "y": 2, "z": 0},
            "leftArm": {"pitch": -0.5, "yaw": 0, "roll": -0.6, "x": 5, "y": 2, "z": 0},
            "torso": {"yaw": 1.1, "pitch": 0.05}, "rightItem": {"roll": 0}, "head": {"yaw": -0.2, "pitch": 0.1},
            "rightLeg": {"pitch": -0.35, "yaw": 0.4}, "leftLeg": {"pitch": 0.35, "yaw": 0.4}}
    out = {"rightArm": {"pitch": -0.15, "yaw": 0, "roll": 1.45, "x": -5, "y": 2, "z": 0},
           "leftArm": {"pitch": -0.1, "yaw": 0, "roll": -1.25, "x": 5, "y": 2, "z": 0}}
    frames = [
        (3, "EASEOUTQUAD", coil),
        (5, "EASEINOUTQUAD", {**out, "torso": {"yaw": 0.7, "pitch": -0.05}, "rightItem": {"roll": 0},
                              "head": {"yaw": -0.45, "pitch": 0.05},
                              "rightLeg": {"pitch": -0.25, "yaw": 0.3}, "leftLeg": {"pitch": 0.25, "yaw": 0.3}}),
    ]
    # the body: 0.7 -> 0.7 - 1 turn (clockwise from above) between ticks 5 and 15, the staff twirls once with it
    frames += spin(5, 15, TURN, 5, "rightItem", "roll", lambda f: {
        "torso": {"yaw": 0.7 - TURN * f}, "rightLeg": {"yaw": 0.3 - 0.6 * f}, "leftLeg": {"yaw": 0.3 - 0.6 * f}})
    frames[-1][2].update(hold("rightArm", "leftArm", "head"))
    frames.append(snap(15, {"torso": {"yaw": 0.7}, "rightItem": {"roll": 0}}))
    # the turn carries on past, then settles
    frames.append((17, "EASEOUTQUAD", {"torso": {"yaw": 0.3, "pitch": 0.02}, "head": {"yaw": -0.15},
                                       "rightArm": {"pitch": -0.5, "roll": 1.0}, "leftArm": {"roll": -0.8},
                                       "rightLeg": {"pitch": -0.1, "yaw": -0.1}, "leftLeg": {"pitch": 0.1, "yaw": -0.1}}))
    frames.append((20, "EASEINOUTQUAD", {**STAFF_GUARD, "torso": {"yaw": 0, "pitch": 0}, **STANCE_REST}))
    animation("staff_whirlwind", "Quarterstaff: spin round a full circle with the staff out and twirling", 6, 20, 28,
              frames)


def staff_twirl_overhead():
    """Dip, spin the staff flat over your head like a helicopter, twice round, arch back, and bring it down hard."""
    dip = {"rightArm": {"pitch": -0.7, "yaw": -0.2, "roll": 0.15, "x": -5, "y": 2, "z": -0.8},
           "leftArm": {"pitch": -0.9, "yaw": 0.3, "roll": 0.8, "x": 5.2, "y": 2, "z": -1.2},
           "torso": {"pitch": -0.15, "yaw": 0}, "rightItem": {"roll": 0}, "head": {"pitch": 0.1},
           "rightLeg": {"pitch": -0.15}, "leftLeg": {"pitch": -0.15}}
    up = {"rightArm": {"pitch": -2.65, "yaw": 0, "roll": 0.15, "x": -5, "y": 2, "z": -1},
          "leftArm": {"pitch": -1.9, "yaw": 0, "roll": -0.55, "x": 5, "y": 2, "z": -0.5},
          "torso": {"pitch": 0.08, "yaw": 0}, "rightItem": {"roll": 0}, "head": {"pitch": -0.45},
          "rightLeg": {"pitch": 0}, "leftLeg": {"pitch": 0}}
    frames = [(1.5, "EASEOUTQUAD", dip), (3, "EASEINOUTQUAD", up)]
    frames += spin(3, 11, 2 * TURN, 8, "rightItem", "roll")
    frames[-1][2].update(hold("rightArm", "leftArm", "torso", "head", "rightLeg", "leftLeg"))
    frames.append(snap(11, {"rightItem": {"roll": 0}}))
    # the wind-up: arched back, staff high behind the head, weight on the back foot
    frames.append((12, "EASEOUTQUAD", {"rightArm": {"pitch": -2.95, "z": -0.6}, "leftArm": {"pitch": -2.3},
                                       "torso": {"pitch": 0.28}, "head": {"pitch": -0.3},
                                       "rightLeg": {"pitch": 0.15}, "leftLeg": {"pitch": -0.2}}))
    strike = {"rightArm": {"pitch": -1.0, "yaw": -0.2, "roll": 0.1, "z": -2},
              "leftArm": {"pitch": -0.95, "yaw": 0.35, "roll": 0.9, "x": 5.2, "z": -1.5},
              "torso": {"pitch": -0.45, "y": -0.3}, "head": {"pitch": 0.35},
              "rightLeg": {"pitch": -0.35}, "leftLeg": {"pitch": 0.3, "z": 1.5}}
    frames.append((13, "EASEINQUAD", strike))
    # follow-through: the staff carries on down a little, then comes back up
    frames.append((15, "EASEOUTQUAD", {"rightArm": {"pitch": -0.75, "z": -2.2}, "leftArm": {"pitch": -0.7},
                                       "torso": {"pitch": -0.55, "y": -0.35}, "head": {"pitch": 0.4}}))
    frames.append((20, "EASEINOUTQUAD", {**STAFF_GUARD, "torso": {"pitch": 0, "y": 0}, **STANCE_REST}))
    animation("staff_twirl_overhead", "Quarterstaff: helicopter twirl over the head into an overhead strike", 3, 20, 28,
              frames)


# --- others -------------------------------------------------------------------------------------------------------

def polearm_whirl():
    """Coil, then a long blade held low and out to the right, swept round a full circle (glaive, war scythe)."""
    coil = {"rightArm": {"pitch": -0.5, "yaw": 0.75, "roll": 0.3, "x": -5, "y": 2, "z": 0},
            "leftArm": {"pitch": -0.8, "yaw": 0.8, "roll": 0.8, "x": 5, "y": 2, "z": -1.0},
            "torso": {"yaw": 1.3, "pitch": -0.05}, "head": {"yaw": -0.35, "pitch": 0.2},
            "rightLeg": {"pitch": -0.3, "yaw": 0.45}, "leftLeg": {"pitch": 0.35, "yaw": 0.45}}
    low = {"rightArm": {"pitch": -0.75, "yaw": 0.45, "roll": 0.35, "x": -5, "y": 2, "z": -0.5},
           "leftArm": {"pitch": -0.95, "yaw": 0.55, "roll": 0.95, "x": 5, "y": 2, "z": -1.5},
           "torso": {"yaw": 0.9, "pitch": -0.15}, "head": {"yaw": -0.45, "pitch": 0.25},
           "rightLeg": {"pitch": -0.2, "yaw": 0.35}, "leftLeg": {"pitch": 0.3, "yaw": 0.35}}
    frames = [(3, "EASEOUTQUAD", coil), (6, "EASEINOUTQUAD", low)]
    # the blade swept round: torso and feet, 6..14 (the torso's own yaw is the turn; nothing else spins)
    sweep = spin(6, 14, -TURN, 4, "torso", "yaw", lambda f: {
        "rightLeg": {"yaw": 0.35 - 0.7 * f}, "leftLeg": {"yaw": 0.35 - 0.7 * f}})
    for frame in sweep:
        frame[2]["torso"]["yaw"] += 0.9
    sweep[-1][2].update(hold("rightArm", "leftArm", "head"))
    frames += sweep
    frames.append(snap(14, {"torso": {"yaw": 0.9}}))
    frames.append((17, "EASEOUTQUAD", {"torso": {"yaw": 0.4, "pitch": -0.08}, "head": {"yaw": -0.2, "pitch": 0.1},
                                       "rightLeg": {"pitch": -0.1, "yaw": -0.15}, "leftLeg": {"pitch": 0.15, "yaw": -0.15}}))
    frames.append((20, "EASEINOUTQUAD", {"torso": {"yaw": 0, "pitch": 0}, **STANCE_REST}))
    animation("polearm_whirl", "Polearm: blade held low, swept round a full circle", 6, 20, 28, frames)


def dagger_flip():
    """Flip the knife end over end in your hand, catch it, draw back, and lunge into the stab."""
    ready = {"rightArm": {"pitch": -0.95, "yaw": 0.35, "roll": 0.2, "x": -5, "y": 2, "z": -1},
             "leftArm": {"pitch": -0.3, "roll": -0.3}, "rightItem": {"pitch": 0, "roll": 0},
             "torso": {"yaw": -0.35}, "head": {"pitch": 0.3, "yaw": -0.2},
             "rightLeg": {"pitch": 0.1}, "leftLeg": {"pitch": -0.1}}
    frames = [(3, "EASEOUTQUAD", ready)]
    frames += spin(3, 8, -TURN, 4, "rightItem", "pitch")  # the same way it then turns into the stab
    frames[-1][2].update(hold("rightArm", "leftArm", "torso", "head", "rightLeg", "leftLeg"))
    frames.append(snap(8, {"rightItem": {"pitch": 0}}))
    # caught and drawn back: the shoulder turned away, the weight on the back foot
    frames.append((9.5, "EASEOUTQUAD", {"rightArm": {"pitch": -0.7, "yaw": 0.55, "z": 0.2},
                                        "torso": {"yaw": -0.55}, "head": {"pitch": 0.05, "yaw": 0.1},
                                        "rightLeg": {"pitch": 0.25}, "leftLeg": {"pitch": -0.2}}))
    # into Better Combat's own one-handed stab, lunging off the front foot
    stab = {"rightArm": {"pitch": -1.68, "yaw": 0.85, "roll": 0.18, "x": -5.57, "y": 1.58, "z": -2.68},
            "rightItem": {"pitch": -1.38, "roll": 1.56, "x": 0.98, "y": -2.08, "z": -1.78},
            "leftArm": {"pitch": 0.3, "roll": -0.98, "x": 5.3, "y": 3.26, "z": 0.42},
            "torso": {"yaw": 0.85, "pitch": -0.39, "roll": -0.42}, "head": {"pitch": 0.15, "yaw": -0.35},
            "rightLeg": {"pitch": 0.4}, "leftLeg": {"pitch": -0.5, "z": -1}}
    frames.append((11, "EASEINQUAD", stab))
    # driven on through, then drawn back a little
    frames.append((14, "EASEOUTQUAD", {"rightArm": {"pitch": -1.6, "z": -3.1}, "torso": {"yaw": 0.95, "pitch": -0.42},
                                       "head": {"yaw": -0.4}, "leftLeg": {"pitch": -0.55}}))
    frames.append((20, "EASEINOUTQUAD", {"torso": {"yaw": 0.6, "pitch": -0.3, "roll": -0.3}, **STANCE_REST}))
    animation("dagger_flip", "Dagger: flip the knife in the hand, then stab", 3, 20, 28, frames)


def sword_twirl_slash():
    """Spin the sword like a wheel at your side, wind up, then a stepping cut from left to right (Better Combat's own
    cut), carried through."""
    side = {"rightArm": {"pitch": -0.55, "yaw": 0, "roll": 0.35, "x": -5, "y": 2, "z": -0.5},
            "leftArm": {"pitch": -0.2, "roll": -0.25}, "rightItem": {"roll": 0}, "torso": {"yaw": -0.2},
            "head": {"pitch": 0.25, "yaw": -0.3},
            "rightLeg": {"pitch": 0.1}, "leftLeg": {"pitch": -0.1}}
    frames = [(1, "EASEOUTQUAD", side)]
    frames += spin(1, 7, TURN, 4, "rightItem", "roll")
    frames[-1][2].update(hold("rightArm", "leftArm", "torso", "head", "rightLeg", "leftLeg"))
    frames.append(snap(7, {"rightItem": {"roll": 0}}))
    wound = {"rightArm": {"pitch": -1.42, "yaw": -0.91, "roll": 0.21, "x": -4.9, "y": 2.17, "z": -2.4},
             "rightItem": {"pitch": -0.71, "roll": 1.43, "x": 0.51, "y": -2.19, "z": -0.09},
             "leftArm": {"pitch": 0.6, "yaw": -0.54, "roll": -0.28, "x": 5, "y": 2, "z": 0},
             "torso": {"yaw": 0.99, "pitch": 0.1, "roll": 0.06}, "head": {"pitch": 0.1, "yaw": 0.35},
             "rightLeg": {"pitch": 0.25}, "leftLeg": {"pitch": -0.3}}
    frames.append((9, "EASEINOUTQUAD", wound))
    frames.append((11, "EASEINQUAD", {
        "rightArm": {"pitch": -1.77, "yaw": -0.05, "roll": 0.06, "x": -3.8, "y": 1.91, "z": -3.69},
        "rightItem": {"pitch": -1.22, "roll": 1.58, "x": 1.05, "y": -1.99, "z": -0.04},
        "leftArm": {"pitch": 0.48, "yaw": -0.46, "roll": -0.4}, "torso": {"yaw": 0.03, "pitch": -0.2, "roll": 0},
        "head": {"pitch": 0.15, "yaw": 0}, "rightLeg": {"pitch": 0.35}, "leftLeg": {"pitch": -0.45, "z": -1}}))
    frames.append((15, "EASEOUTQUAD", {
        "rightArm": {"pitch": -2.38, "yaw": 1.2, "roll": -0.8, "x": -5, "y": 1.9, "z": -1.95},
        "torso": {"yaw": -0.49, "pitch": -0.19}, "head": {"yaw": -0.3}}))
    frames.append((20, "EASEINOUTQUAD", {"rightArm": {"pitch": -1.7, "yaw": 0.7, "roll": -0.4},
                                         "torso": {"yaw": -0.3, "pitch": -0.1}, **STANCE_REST}))
    animation("sword_twirl_slash", "Sword: twirl it at your side, then cut across", 9, 20, 28, frames)


def sword_whirl():
    """Wind up the other way, then sword arm straight out, blade along it, and a full turn on the spot, carried on."""
    coil = {"rightArm": {"pitch": -0.55, "yaw": 0.3, "roll": 0.85, "x": -5, "y": 2, "z": 0},
            "leftArm": {"pitch": -0.5, "yaw": 0, "roll": -0.5, "x": 5, "y": 2, "z": 0},
            "rightItem": {"pitch": -0.8},
            "torso": {"yaw": 1.1, "pitch": 0.0}, "head": {"yaw": -0.2, "pitch": 0.1},
            "rightLeg": {"pitch": -0.3, "yaw": 0.4}, "leftLeg": {"pitch": 0.3, "yaw": 0.4}}
    out = {"rightArm": {"pitch": -0.1, "yaw": 0, "roll": 1.45, "x": -5, "y": 2, "z": 0},
           "leftArm": {"pitch": -0.2, "yaw": 0, "roll": -0.9, "x": 5, "y": 2, "z": 0},
           "rightItem": {"pitch": -1.4},
           "torso": {"yaw": 0.7, "pitch": -0.05}, "head": {"yaw": -0.45, "pitch": 0.05},
           "rightLeg": {"pitch": -0.2, "yaw": 0.3}, "leftLeg": {"pitch": 0.25, "yaw": 0.3}}
    frames = [(3, "EASEOUTQUAD", coil), (5, "EASEINOUTQUAD", out)]
    turn = spin(5, 15, -TURN, 5, "torso", "yaw", lambda f: {
        "rightLeg": {"yaw": 0.3 - 0.6 * f}, "leftLeg": {"yaw": 0.3 - 0.6 * f}})
    for frame in turn:
        frame[2]["torso"]["yaw"] += 0.7
    turn[-1][2].update(hold("rightArm", "leftArm", "rightItem", "head"))
    frames += turn
    frames.append(snap(15, {"torso": {"yaw": 0.7}}))
    frames.append((17, "EASEOUTQUAD", {"torso": {"yaw": 0.3}, "head": {"yaw": -0.2},
                                       "rightArm": {"pitch": -0.4, "roll": 0.9},
                                       "rightLeg": {"pitch": -0.1, "yaw": -0.1}, "leftLeg": {"pitch": 0.1, "yaw": -0.1}}))
    frames.append((20, "EASEINOUTQUAD", {"torso": {"yaw": 0, "pitch": 0}, "rightItem": {"pitch": 0},
                                         "rightArm": {"pitch": -0.6, "roll": 0.3}, "leftArm": {"pitch": 0, "roll": -0.2},
                                         **STANCE_REST}))
    animation("sword_whirl", "Sword: spin round a full circle with the blade out", 6, 20, 28, frames)


def axe_flip_chop():
    """Raise the axe, flip it end over end in the hand, rear back, and chop straight down with a step (Better Combat's
    own slam)."""
    up = {"rightArm": {"pitch": -2.9, "yaw": 0.1, "roll": 0.2, "x": -5, "y": 1.5, "z": 0.5},
          "leftArm": {"pitch": -0.6, "roll": -0.3}, "rightItem": {"pitch": 0},
          "torso": {"pitch": 0.3, "yaw": 0}, "head": {"pitch": -0.45, "yaw": -0.1},
          "rightLeg": {"pitch": 0.1}, "leftLeg": {"pitch": -0.05}}
    frames = [(2, "EASEOUTQUAD", up)]
    frames += spin(2, 7, -TURN, 4, "rightItem", "pitch")
    frames[-1][2].update(hold("rightArm", "leftArm", "torso", "head", "rightLeg", "leftLeg"))
    frames.append(snap(7, {"rightItem": {"pitch": 0}}))
    frames.append((9, "EASEINOUTQUAD", {
        "rightArm": {"pitch": -3.81, "yaw": 0.41, "roll": 0.25, "x": -5, "y": 1.06, "z": 1.67},
        "rightItem": {"pitch": 0.05, "roll": -0.14, "yaw": -0.41, "x": -0.55, "y": 0.09, "z": -0.27},
        "leftArm": {"pitch": -1.31, "yaw": -0.06, "roll": -0.22, "x": 5, "y": 2, "z": 0},
        "torso": {"pitch": 0.51, "y": 0, "z": 0}, "head": {"pitch": -0.3, "yaw": 0},
        "rightLeg": {"pitch": 0.2}, "leftLeg": {"pitch": -0.35}}))
    frames.append((11, "EASEINQUAD", {
        "rightArm": {"pitch": -1.53, "yaw": -0.47, "roll": 0.21, "x": -4.96, "y": 2.25, "z": -2.08},
        "rightItem": {"pitch": -0.29, "roll": -0.24, "yaw": -0.4, "x": -0.23, "y": 0.2, "z": -1.92},
        "leftArm": {"pitch": 0.26, "yaw": -1.05, "roll": -1.3, "x": 5.03},
        "torso": {"pitch": -0.95, "y": -0.15, "z": -0.35}, "head": {"pitch": 0.45},
        "rightLeg": {"pitch": 0.45}, "leftLeg": {"pitch": -0.5, "z": -1.5}}))
    # carried down through the chop, then the weight comes back
    frames.append((14, "EASEOUTQUAD", {"rightArm": {"pitch": -1.25, "z": -1.9}, "torso": {"pitch": -1.05, "y": -0.13, "z": -0.33},
                                       "head": {"pitch": 0.5}}))
    frames.append((20, "EASEINOUTQUAD", {"torso": {"pitch": -1.0, "y": -0.11, "z": -0.3}, "head": {"pitch": 0.3},
                                         "rightLeg": {"pitch": 0.3}, "leftLeg": {"pitch": -0.35, "z": -1}}))
    animation("axe_flip_chop", "Axe: flip it in the raised hand, then chop down", 9, 20, 28, frames)


# --- 2026-12-10: more attacks, so every weapon kind has at least four (Andy, "More animations?") ------------------------
# Better Combat's unused swings went in first; these are for what it had nothing for. Each winds up by its beginTick, lands
# two ticks later (the hit, at its upswing) and carries through to endTick, as the Armory's own do.

def pommel_strike():
    """One-handed: turn the blade back over the forearm and drive the pommel straight into the face, stepping in."""
    wound = {"rightArm": {"pitch": -1.47, "yaw": -0.51, "roll": 0.0, "x": -5.85, "y": 1.46, "z": 0.3},
             "rightItem": {"pitch": 1.1, "roll": 0.0, "yaw": 0.0},
             "leftArm": {"pitch": -1.2, "yaw": -0.4, "roll": 0.3},
             "torso": {"yaw": -0.49, "pitch": 0.13, "roll": -0.1}, "head": {"yaw": -0.45, "pitch": 0.09},
             "rightLeg": {"yaw": -0.5, "pitch": 0.1}, "leftLeg": {"yaw": -0.5, "pitch": 0.08}}
    strike = {"rightArm": {"pitch": -1.97, "yaw": 0.44, "roll": -0.02, "x": -4.54, "y": 0.6, "z": -4.88},
              "rightItem": {"pitch": 1.25},
              "leftArm": {"pitch": -1.5, "yaw": 0.7, "roll": 0.23},
              "torso": {"yaw": 0.41, "pitch": -0.44, "roll": 0}, "head": {"yaw": 0.37, "pitch": -0.46},
              "rightLeg": {"yaw": 0.45, "pitch": -0.31}, "leftLeg": {"yaw": 0.33, "pitch": -0.55, "z": -0.5}}
    frames = [(6, "EASEOUTQUAD", wound), (8, "EASEINOUTQUAD", hold("rightArm", "rightItem", "torso")),
              (10, "EASEINQUAD", strike),
              # driven on through, the hilt still up, then the blade turns back down into the guard
              (13, "EASEOUTQUAD", {"rightArm": {"pitch": -1.85, "z": -4.2}, "torso": {"pitch": -0.38}}),
              (20, "EASEINOUTQUAD", {"rightArm": {"pitch": -1.66, "yaw": 0.31, "x": -5.03, "y": 2.3, "z": -2.09},
                                     "rightItem": {"pitch": 0}, "leftArm": {"pitch": -1.0, "yaw": 0.3},
                                     "torso": {"yaw": 0.3, "pitch": -0.12}, **STANCE_REST})]
    animation("pommel_strike", "One-handed: drive the pommel into the face", 8, 20, 28, frames)


def knee_strike():
    """Close in (Hellish Quart picks, 2026-12-12): the off hand takes the foe's shoulder and the right knee is driven up
    into the body, the weapon held back out of the way, the blow at tick 6."""
    grab = {"rightArm": {"pitch": -0.35, "yaw": 0.2, "roll": 0.15, "z": 0.8}, "rightItem": {"pitch": 0.4},
            "leftArm": {"pitch": -1.55, "yaw": 0.25, "roll": -0.1, "z": -1.2},
            "torso": {"pitch": 0.12, "yaw": -0.15}, "head": {"pitch": 0.1},
            "rightLeg": {"pitch": 0.35}, "leftLeg": {"pitch": -0.1}}
    knee = {"rightArm": {"pitch": -0.2, "yaw": 0.3, "roll": 0.2, "z": 1.2},
            "leftArm": {"pitch": -1.25, "yaw": 0.15, "roll": -0.05, "z": -0.6},
            "torso": {"pitch": -0.22, "yaw": 0.05}, "head": {"pitch": 0.25},
            "rightLeg": {"pitch": -1.75, "yaw": 0.05, "z": -2.0}, "leftLeg": {"pitch": 0.15}}
    frames = [(3, "EASEOUTQUAD", grab), (4, "EASEINOUTQUAD", hold("rightLeg", "torso")), (6, "EASEINQUAD", knee),
              # held up a moment, then the foot comes back down into the guard
              (9, "EASEOUTQUAD", {"rightLeg": {"pitch": -1.45, "z": -1.6}, "torso": {"pitch": -0.18}}),
              (15, "EASEINOUTQUAD", {"rightArm": {"pitch": -1.66, "yaw": 0.31, "roll": 0.0, "x": -5.03, "y": 2.3, "z": -2.09},
                                     "rightItem": {"pitch": 0}, "leftArm": {"pitch": -1.0, "yaw": 0.3, "roll": 0.0, "z": 0.0},
                                     "torso": {"yaw": 0.3, "pitch": -0.12}, "head": {"pitch": 0.0},
                                     "rightLeg": {"pitch": 0.0, "yaw": 0.0, "z": 0.0}, **STANCE_REST})]
    animation("knee_strike", "Close in: the off hand on the shoulder, the right knee into the body", 6, 15, 20, frames)


def elbow_strike():
    """Close in (Hellish Quart picks, 2026-12-12): the weapon arm folds and the elbow is swung across into the face, the
    blade pointing back over the shoulder, the blow at tick 6."""
    cock = {"rightArm": {"pitch": -1.35, "yaw": -0.75, "roll": 0.55, "x": -5.2, "y": 2.0, "z": 1.0},
            "rightItem": {"pitch": 1.4, "roll": 0.0},
            "leftArm": {"pitch": -0.9, "yaw": 0.35, "roll": 0.1},
            "torso": {"yaw": -0.55, "pitch": 0.08}, "head": {"yaw": -0.35},
            "rightLeg": {"yaw": -0.45, "pitch": 0.2}, "leftLeg": {"yaw": -0.45, "pitch": -0.1}}
    elbow = {"rightArm": {"pitch": -1.6, "yaw": 0.85, "roll": -0.4, "x": -4.4, "y": 1.6, "z": -2.6},
             "rightItem": {"pitch": 1.55},
             "leftArm": {"pitch": -0.7, "yaw": -0.2, "roll": -0.25},
             "torso": {"yaw": 0.6, "pitch": -0.2}, "head": {"yaw": 0.3, "pitch": -0.1},
             "rightLeg": {"yaw": 0.4, "pitch": 0.25}, "leftLeg": {"yaw": 0.35, "pitch": -0.45, "z": -0.8}}
    frames = [(3, "EASEOUTQUAD", cock), (4, "EASEINOUTQUAD", hold("rightArm", "rightItem", "torso")), (6, "EASEINQUAD", elbow),
              (9, "EASEOUTQUAD", {"rightArm": {"yaw": 1.0, "z": -2.2}, "torso": {"yaw": 0.7}}),
              (15, "EASEINOUTQUAD", {"rightArm": {"pitch": -1.66, "yaw": 0.31, "roll": 0.0, "x": -5.03, "y": 2.3, "z": -2.09},
                                     "rightItem": {"pitch": 0}, "leftArm": {"pitch": -1.0, "yaw": 0.3, "roll": 0.0},
                                     "torso": {"yaw": 0.3, "pitch": -0.12}, "head": {"yaw": 0.0, "pitch": 0.0}, **STANCE_REST})]
    animation("elbow_strike", "Close in: the weapon arm folded and the elbow swung into the face", 6, 15, 20, frames)


def wrist_cut():
    """A sabre's wrist cut (Hellish Quart picks, 2026-12-12): no wind-up but the wrist, the point flicked down onto the
    foe's sword hand and back up into guard, the blow at tick 4. Strung four in a row it is a string of quick cuts."""
    cock = {"rightArm": {"pitch": -1.75, "yaw": 0.2, "roll": 0.1, "x": -4.8, "y": 2.0, "z": -2.6},
            "rightItem": {"pitch": -0.2, "roll": 1.5},
            "leftArm": {"pitch": 0.35, "yaw": -0.4, "roll": -0.35},
            "torso": {"yaw": 0.2, "pitch": -0.05}, "head": {"yaw": 0.1},
            "rightLeg": {"yaw": 0.15, "pitch": 0.2}, "leftLeg": {"yaw": 0.15, "pitch": -0.25}}
    flick = {"rightArm": {"pitch": -1.45, "yaw": 0.05, "roll": 0.0, "x": -4.4, "y": 1.9, "z": -3.4},
             "rightItem": {"pitch": -1.35, "roll": 1.55},
             "torso": {"yaw": 0.05, "pitch": -0.15}, "head": {"yaw": 0.0, "pitch": 0.05},
             "leftLeg": {"pitch": -0.35, "z": -0.6}}
    frames = [(2, "EASEOUTQUAD", cock), (4, "EASEINQUAD", flick),
              (6, "EASEOUTQUAD", {"rightItem": {"pitch": -1.0}, "rightArm": {"pitch": -1.55}}),
              (12, "EASEINOUTQUAD", {"rightArm": {"pitch": -1.66, "yaw": 0.31, "roll": 0.0, "x": -5.03, "y": 2.3, "z": -2.09},
                                     "rightItem": {"pitch": 0, "roll": 1.5}, "leftArm": {"pitch": 0.3, "yaw": -0.3, "roll": -0.3},
                                     "torso": {"yaw": 0.3, "pitch": -0.12}, "head": {"yaw": 0.0, "pitch": 0.0}, **STANCE_REST})]
    animation("wrist_cut", "A sabre's wrist cut: the point flicked down onto the sword hand", 4, 8, 12, frames)


def hanging_cut():
    """The hanging blow (Hellish Quart picks, 2026-12-12): a step aside to the left with the sword hand raised over the
    head and the point hanging down past the face, then the edge brought over and down onto the foe, the blow at tick 10."""
    hang = {"rightArm": {"pitch": -2.85, "yaw": 0.45, "roll": 0.2, "x": -4.6, "y": 1.6, "z": -1.2},
            "rightItem": {"pitch": 1.25, "roll": 1.5},
            "leftArm": {"pitch": -0.6, "yaw": 0.4, "roll": -0.2},
            "torso": {"yaw": -0.35, "pitch": 0.05, "roll": 0.12}, "head": {"yaw": 0.2, "pitch": -0.05},
            "rightLeg": {"yaw": -0.3, "pitch": 0.1, "x": 1.0}, "leftLeg": {"yaw": -0.3, "pitch": -0.2, "x": 1.2}}
    over = {"rightArm": {"pitch": -2.4, "yaw": 0.1, "roll": 0.0, "x": -4.4, "y": 1.6, "z": -2.4},
            "rightItem": {"pitch": -0.4, "roll": 1.55}, "torso": {"yaw": -0.1, "pitch": -0.1}}
    down = {"rightArm": {"pitch": -1.2, "yaw": 0.05, "roll": 0.0, "x": -4.2, "y": 1.9, "z": -3.6},
            "rightItem": {"pitch": -1.45, "roll": 1.55},
            "leftArm": {"pitch": 0.4, "yaw": -0.4, "roll": -0.4},
            "torso": {"yaw": 0.1, "pitch": -0.35, "roll": 0.0}, "head": {"yaw": 0.0, "pitch": 0.15},
            "rightLeg": {"yaw": 0.0, "pitch": 0.3, "x": 0.0}, "leftLeg": {"yaw": 0.0, "pitch": -0.5, "z": -1.0, "x": 0.0}}
    frames = [(6, "EASEOUTQUAD", hang), (8, "EASEINOUTQUAD", over), (10, "EASEINQUAD", down),
              (13, "EASEOUTQUAD", {"rightArm": {"pitch": -0.9}, "rightItem": {"pitch": -1.2}, "torso": {"pitch": -0.4}}),
              (20, "EASEINOUTQUAD", {"rightArm": {"pitch": -1.66, "yaw": 0.31, "roll": 0.0, "x": -5.03, "y": 2.3, "z": -2.09},
                                     "rightItem": {"pitch": 0, "roll": 1.5}, "leftArm": {"pitch": 0.3, "yaw": -0.3, "roll": -0.3},
                                     "torso": {"yaw": 0.3, "pitch": -0.12, "roll": 0.0}, "head": {"yaw": 0.0, "pitch": 0.0},
                                     **STANCE_REST})]
    animation("hanging_cut", "The hanging blow: a step aside, the hand high and the point down, then a cut down", 10, 15, 22, frames)


def backhand_cut():
    """One-handed: the blade raised high over the left shoulder, then a backhand cut falling across to the right hip."""
    wound = {"rightArm": {"pitch": -2.6, "yaw": -0.95, "roll": 0.35, "x": -4.9, "y": 2.0, "z": -1.6},
             "rightItem": {"pitch": -0.4, "roll": 1.43, "yaw": 0.0},
             "leftArm": {"pitch": 0.5, "yaw": -0.5, "roll": -0.3},
             "torso": {"yaw": 0.95, "pitch": 0.15, "roll": 0.1}, "head": {"yaw": 0.6, "pitch": -0.1},
             "rightLeg": {"yaw": 0.9, "pitch": -0.05}, "leftLeg": {"yaw": 0.9, "pitch": 0.2}}
    strike = {"rightArm": {"pitch": -1.65, "yaw": 0.1, "roll": 0.0, "x": -3.9, "y": 1.9, "z": -3.5},
              "rightItem": {"pitch": -1.25, "roll": 1.58},
              "leftArm": {"pitch": 0.45, "yaw": -0.45, "roll": -0.4},
              "torso": {"yaw": 0.0, "pitch": -0.25, "roll": -0.05}, "head": {"yaw": 0.0, "pitch": 0.1},
              "rightLeg": {"yaw": 0.0, "pitch": 0.25}, "leftLeg": {"yaw": 0.0, "pitch": -0.5, "z": -1.2}}
    frames = [(6, "EASEOUTQUAD", wound), (8, "EASEINOUTQUAD", hold("rightArm", "rightItem", "torso", "head")),
              (10, "EASEINQUAD", strike),
              # carried down and across to the right hip
              (14, "EASEOUTQUAD", {"rightArm": {"pitch": -0.75, "yaw": 0.95, "roll": -0.5, "z": -1.4},
                                   "rightItem": {"pitch": -1.0}, "torso": {"yaw": -0.5, "pitch": -0.3},
                                   "head": {"yaw": -0.3}}),
              (20, "EASEINOUTQUAD", {"rightArm": {"pitch": -0.9, "yaw": 0.6, "roll": -0.3, "x": -5, "y": 2, "z": -1},
                                     "rightItem": {"pitch": -0.3, "roll": 0.5},
                                     "torso": {"yaw": -0.3, "pitch": -0.1, "roll": 0}, "head": {"yaw": -0.15, "pitch": 0},
                                     **STANCE_REST})]
    animation("backhand_cut", "One-handed: a high backhand cut falling across the body", 8, 20, 28, frames)


def spinning_cut():
    """One-handed: turn your back on the foe, a full turn on the lead foot with the blade raised, and chop down as you
    come round."""
    coil = {"rightArm": {"pitch": -1.3, "yaw": 0.4, "roll": 0.6, "x": -5, "y": 2, "z": 0},
            "rightItem": {"pitch": -0.6, "roll": 0.0, "yaw": 0.0},
            "leftArm": {"pitch": -0.4, "yaw": 0.0, "roll": -0.6},
            "torso": {"yaw": -0.5, "pitch": 0.05}, "head": {"yaw": 0.3, "pitch": 0.1},
            "rightLeg": {"pitch": 0.2, "yaw": -0.3}, "leftLeg": {"pitch": -0.2, "yaw": -0.3}}
    frames = [(2, "EASEOUTQUAD", coil)]
    # a full turn to the left, ticks 2..8, the blade lifting high as it comes round
    turn = spin(2, 8, TURN, 4, "torso", "yaw", lambda f: {
        "rightLeg": {"yaw": -0.3 + 0.6 * f}, "leftLeg": {"yaw": -0.3 + 0.6 * f},
        "rightArm": {"pitch": -1.3 - 1.4 * f, "roll": 0.6 - 0.4 * f}})
    for frame in turn:
        frame[2]["torso"]["yaw"] += -0.5
    turn[-1][2].update(hold("leftArm", "head", "rightItem"))
    frames += turn
    frames.append(snap(8, {"torso": {"yaw": -0.5}}))
    # the chop, landing as the body comes square
    frames.append((10, "EASEINQUAD", {
        "rightArm": {"pitch": -1.53, "yaw": -0.47, "roll": 0.21, "x": -4.96, "y": 2.25, "z": -2.08},
        "rightItem": {"pitch": -0.29, "roll": -0.24, "yaw": -0.4},
        "leftArm": {"pitch": 0.26, "yaw": -1.05, "roll": -1.3},
        "torso": {"yaw": 0.0, "pitch": -0.8, "y": -0.15, "z": -0.35}, "head": {"yaw": 0, "pitch": 0.4},
        "rightLeg": {"pitch": 0.4, "yaw": 0}, "leftLeg": {"pitch": -0.5, "yaw": 0, "z": -1.2}}))
    frames.append((14, "EASEOUTQUAD", {"rightArm": {"pitch": -1.2, "z": -1.9}, "torso": {"pitch": -0.9}}))
    frames.append((20, "EASEINOUTQUAD", {"rightArm": {"pitch": -0.9, "yaw": 0, "roll": 0, "x": -5, "y": 2, "z": -1},
                                         "rightItem": {"pitch": 0, "roll": 0, "yaw": 0},
                                         "leftArm": {"pitch": -0.3, "yaw": 0, "roll": -0.3},
                                         "torso": {"pitch": -0.2, "y": 0, "z": 0}, "head": {"pitch": 0.1},
                                         **STANCE_REST}))
    animation("spinning_cut", "One-handed: a full turn, then chop down coming round", 8, 20, 28, frames)


def rising_cut():
    """Two-handed: the blade low by the right knee, then cut rising up through the foe to high over the left shoulder."""
    low = {"rightArm": {"pitch": -0.55, "yaw": 0.35, "roll": 0.1, "x": -4.8, "y": 1.6, "z": -1.5},
           "leftArm": {"pitch": -0.65, "yaw": 0.6, "roll": 0.5, "x": 4.06, "y": 2.1, "z": -2.41},
           "rightItem": {"pitch": -0.9, "yaw": -0.2, "roll": -0.1},
           "torso": {"yaw": 0.45, "pitch": -0.45, "roll": 0}, "head": {"yaw": -0.3, "pitch": 0.35},
           "rightLeg": {"pitch": 0.3, "yaw": 0.2}, "leftLeg": {"pitch": -0.3, "yaw": 0.2}}
    strike = {"rightArm": {"pitch": -1.55, "yaw": -0.2, "roll": 0.1, "z": -2.0},
              "leftArm": {"pitch": -1.45, "yaw": 0.45, "roll": 0.4, "z": -2.4},
              "rightItem": {"pitch": -0.2, "yaw": -0.2, "roll": -0.2},
              "torso": {"yaw": -0.05, "pitch": -0.05}, "head": {"yaw": -0.05, "pitch": -0.05},
              "rightLeg": {"pitch": -0.35, "yaw": 0}, "leftLeg": {"pitch": 0.1, "yaw": 0}}
    frames = [(6, "EASEOUTQUAD", low), (8, "EASEINOUTQUAD", hold("rightArm", "leftArm", "rightItem", "torso")),
              (10, "EASEINQUAD", strike),
              # carried on up and over the left shoulder, leaning back into it
              (13, "EASEOUTQUAD", {"rightArm": {"pitch": -2.45, "yaw": -0.45}, "leftArm": {"pitch": -2.3, "yaw": 0.75},
                                   "rightItem": {"pitch": 0.5}, "torso": {"yaw": -0.35, "pitch": 0.25},
                                   "head": {"pitch": -0.35}}),
              (20, "EASEINOUTQUAD", {"rightArm": {"pitch": -1.1, "yaw": -0.2, "roll": 0, "z": -1.0},
                                     "leftArm": {"pitch": -1.0, "yaw": 0.4, "roll": 0.4, "z": -1.5},
                                     "rightItem": {"pitch": 0, "yaw": 0, "roll": 0},
                                     "torso": {"yaw": 0, "pitch": 0}, **STANCE_REST})]
    animation("rising_cut", "Two-handed: a cut rising from low right to high left", 8, 20, 28, frames)


def overhead_chop():
    """Two-handed: both hands high behind the head, rocked back onto the rear foot, then a chop straight down with a
    step, the knees bending under it (a reaper's stroke)."""
    up = {"rightArm": {"pitch": -3.1, "yaw": 0.3, "roll": 0.2, "x": -5, "y": 1.06, "z": 1.2},
          "leftArm": {"pitch": -3.0, "yaw": -0.35, "roll": -0.3, "x": 5, "y": 1.06, "z": 1.2},
          "rightItem": {"pitch": 0.3, "yaw": -0.3, "roll": -0.1},
          "torso": {"pitch": 0.35, "yaw": 0.0}, "head": {"pitch": -0.4},
          "rightLeg": {"pitch": 0.3}, "leftLeg": {"pitch": -0.15}}
    strike = {"rightArm": {"pitch": -1.35, "yaw": -0.25, "roll": 0.3, "x": -4.96, "y": 2.25, "z": -2.08},
              "leftArm": {"pitch": -1.4, "yaw": 0.35, "roll": -0.3, "x": 5.03, "y": 2.4, "z": -2.12},
              "rightItem": {"pitch": -0.35, "yaw": -0.4, "roll": -0.24},
              "torso": {"pitch": -0.75, "y": -0.2, "z": -0.3}, "head": {"pitch": 0.45},
              "rightLeg": {"pitch": 0.45}, "leftLeg": {"pitch": -0.65, "z": -1.4}}
    frames = [(5, "EASEOUTQUAD", up), (8, "EASEINOUTQUAD", hold("rightArm", "leftArm", "torso", "head")),
              (10, "EASEINQUAD", strike),
              (14, "EASEOUTQUAD", {"rightArm": {"pitch": -1.0}, "leftArm": {"pitch": -1.05},
                                   "torso": {"pitch": -0.9, "y": -0.25}, "head": {"pitch": 0.5}}),
              (20, "EASEINOUTQUAD", {"rightArm": {"pitch": -1.0, "yaw": -0.2, "z": -1.0},
                                     "leftArm": {"pitch": -1.0, "yaw": 0.3, "z": -1.2},
                                     "rightItem": {"pitch": 0, "yaw": 0, "roll": 0},
                                     "torso": {"pitch": -0.1, "y": 0, "z": 0}, "head": {"pitch": 0.1},
                                     **STANCE_REST})]
    animation("overhead_chop", "Two-handed: an overhead chop straight down", 8, 20, 28, frames)


def shove_thrust():
    """Two-handed polearm: shoulder-shove the foe off you with the shaft held across, draw back, and lunge into a
    thrust."""
    shove = {"rightArm": {"pitch": -1.2, "yaw": 0.3, "roll": 0.0, "x": -5, "y": 2, "z": -1.5},
             "leftArm": {"pitch": -1.25, "yaw": -0.3, "roll": 0.0, "x": 5, "y": 2, "z": -1.5},
             "rightItem": {"pitch": -0.3, "yaw": 0.0, "roll": 1.48},
             "torso": {"yaw": 0.2, "pitch": -0.25}, "head": {"yaw": -0.15, "pitch": 0.1},
             "rightLeg": {"pitch": 0.35}, "leftLeg": {"pitch": -0.45, "z": -1.0}}
    drawn = {"rightArm": {"yaw": 0.5, "roll": 0.0, "y": 2.0, "z": 1.71, "x": -3.98, "pitch": -1.55},
             "leftArm": {"roll": -0.14, "yaw": 1.28, "pitch": -1.66, "y": 1.98, "z": -2.64, "x": 3.67},
             "rightItem": {"x": -2.35, "z": 0.31, "y": -1.99, "pitch": 0.19, "yaw": -0.02, "roll": 1.48},
             "torso": {"yaw": -1.03, "roll": 0.15, "pitch": -0.17, "z": -0.14}, "head": {"yaw": -1.04, "pitch": -0.09},
             "rightLeg": {"yaw": 0.44, "pitch": 0.15}, "leftLeg": {"yaw": -1.03, "pitch": -0.05, "z": 0.14}}
    thrust = {"rightArm": {"yaw": -0.14, "roll": 0.08, "y": 1.86, "z": -1.32, "x": -5.08, "pitch": -1.94},
              "leftArm": {"roll": -0.22, "yaw": 0.83, "pitch": -2.04, "y": 1.54, "z": -3.42, "x": 3.08},
              "rightItem": {"x": 1.98, "z": -0.81, "y": -1.8, "pitch": -1.97, "yaw": -0.19, "roll": 1.58},
              "torso": {"yaw": 0.4, "roll": 0.0, "pitch": -0.54, "y": -0.1, "z": -0.26}, "head": {"yaw": 0.34, "pitch": -0.58},
              "rightLeg": {"yaw": 0.33, "pitch": -0.57}, "leftLeg": {"yaw": 0.02, "pitch": 0.25, "z": -1.06}}
    frames = [(3, "EASEINQUAD", shove),
              (5, "EASEOUTQUAD", {"rightArm": {"z": -2.2}, "leftArm": {"z": -2.2}, "torso": {"pitch": -0.3}}),
              (8, "EASEINOUTQUAD", drawn), (10, "EASEINQUAD", thrust),
              (13, "EASEOUTQUAD", {"rightArm": {"pitch": -1.69, "z": -1.07}, "leftArm": {"pitch": -1.72, "z": -2.6},
                                   "torso": {"pitch": -0.48}}),
              (20, "EASEINOUTQUAD", {"rightArm": {"yaw": -0.82, "roll": -0.24, "x": -5, "y": 2, "z": 0, "pitch": -1.07},
                                     "leftArm": {"roll": 0.49, "yaw": 0.36, "pitch": -1.04, "x": 5, "y": 2, "z": 0},
                                     "torso": {"yaw": 0, "pitch": 0, "roll": 0, "y": 0, "z": 0},
                                     "head": {"yaw": 0, "pitch": 0}, **STANCE_REST})]
    animation("shove_thrust", "Polearm: shove with the shaft, then lunge into a thrust", 8, 20, 28, frames)


# --- combos -------------------------------------------------------------------------------------------------------

# --- tail moves (Andy's tail fighting picks, 2026-12-14) -------------------------------------------------------------
# The body's part of a tail blow (combat.tail.TailClash): the tail itself is drawn by the tail's own renderer, swung by
# combat.tail.TailStrike. Every one lands at tick 6 and is back in the guard by 15, like the close blows.
GUARD_BACK = {"rightArm": {"pitch": -1.0, "yaw": 0.3, "roll": 0.0, "x": -5, "y": 2, "z": 0},
              "leftArm": {"pitch": -1.0, "yaw": -0.3, "roll": 0.0, "x": 5, "y": 2, "z": 0},
              "torso": {"pitch": 0.0, "yaw": 0.0, "roll": 0.0, "y": 0}, "head": {"pitch": 0.0, "yaw": 0.0},
              "rightLeg": {"pitch": 0.0, "yaw": 0.0, "roll": 0.0, "z": 0, "y": 12},
              "leftLeg": {"pitch": 0.0, "yaw": 0.0, "roll": 0.0, "z": 0, "y": 12}}


def tail_sweep():
    """Low tail sweep: drop into a crouch on the hands and turn the whole body round once, the tail sweeping the ring."""
    low = {"torso": {"pitch": 0.55, "y": 3.0}, "head": {"pitch": -0.4},
           "rightArm": {"pitch": -0.25, "roll": 0.5}, "leftArm": {"pitch": -0.25, "roll": -0.5},
           "rightLeg": {"pitch": -1.1, "z": -1.5}, "leftLeg": {"pitch": 0.6, "yaw": 0.3}}
    frames = [(2, "EASEOUTQUAD", low)]
    frames += spin(2, 9, TURN, 4, "torso", "yaw")
    frames += [snap(9, {"torso": {"yaw": 0}}), (15, "EASEINOUTQUAD", GUARD_BACK)]
    animation("tail_sweep", "Low tail sweep: crouched on the hands, one turn of the body, the tail round the ring", 6, 15, 20, frames)


def tail_lash():
    """Tail lash: lean in and drop the near shoulder so the tail can come over it at long reach."""
    cock = {"torso": {"pitch": -0.15, "yaw": 0.35}, "head": {"yaw": -0.2},
            "rightArm": {"pitch": -0.9, "yaw": 0.4}, "leftArm": {"pitch": -1.2, "yaw": -0.1},
            "rightLeg": {"pitch": 0.25}, "leftLeg": {"pitch": -0.2}}
    lash = {"torso": {"pitch": 0.45, "yaw": -0.2, "roll": 0.15}, "head": {"pitch": -0.35, "yaw": 0.1},
            "rightArm": {"pitch": -0.4, "yaw": 0.2, "roll": 0.3}, "leftArm": {"pitch": -0.5, "roll": -0.3},
            "rightLeg": {"pitch": -0.35, "z": -1.0}, "leftLeg": {"pitch": 0.35}}
    frames = [(3, "EASEOUTQUAD", cock), (6, "EASEINQUAD", lash), (9, "EASEOUTQUAD", hold("torso", "head")),
              (15, "EASEINOUTQUAD", GUARD_BACK)]
    animation("tail_lash", "Tail lash: the body leans in under the tail coming over the shoulder", 6, 15, 20, frames)


def tail_brace():
    """Tail-braced kick: sit back on the tail, both feet come up off the ground together and drive forward."""
    sit = {"torso": {"pitch": -0.35, "y": 4.0}, "head": {"pitch": 0.25},
           "rightArm": {"pitch": -0.5, "roll": 0.45}, "leftArm": {"pitch": -0.5, "roll": -0.45},
           "rightLeg": {"pitch": -0.9, "z": -1.0}, "leftLeg": {"pitch": -0.9, "z": -1.0}}
    kick = {"torso": {"pitch": -0.75, "y": 3.0}, "head": {"pitch": 0.45},
            "rightArm": {"pitch": 0.3, "roll": 0.7}, "leftArm": {"pitch": 0.3, "roll": -0.7},
            "rightLeg": {"pitch": -1.65, "z": -2.4, "x": -1.2}, "leftLeg": {"pitch": -1.65, "z": -2.4, "x": 1.2}}
    frames = [(3, "EASEOUTQUAD", sit), (6, "EASEINQUAD", kick), (9, "EASEOUTQUAD", hold("rightLeg", "leftLeg", "torso")),
              (15, "EASEINOUTQUAD", GUARD_BACK)]
    animation("tail_brace", "Tail-braced kick: sat back on the tail, both feet driven forward", 6, 15, 20, frames)


def tail_stab():
    """Scorpion stab: hunch over a foe on the ground, the tail arched over the head drives down into them."""
    arch = {"torso": {"pitch": -0.2}, "head": {"pitch": 0.2},
            "rightArm": {"pitch": -0.7, "roll": 0.35}, "leftArm": {"pitch": -0.7, "roll": -0.35},
            "rightLeg": {"pitch": 0.2}, "leftLeg": {"pitch": -0.3, "z": -0.8}}
    stab = {"torso": {"pitch": 0.5}, "head": {"pitch": 0.55},
            "rightArm": {"pitch": -0.2, "roll": 0.5}, "leftArm": {"pitch": -0.2, "roll": -0.5},
            "rightLeg": {"pitch": 0.35}, "leftLeg": {"pitch": -0.55, "z": -1.4}}
    frames = [(3, "EASEOUTQUAD", arch), (6, "EASEINQUAD", stab), (9, "EASEOUTQUAD", hold("torso", "head")),
              (15, "EASEINOUTQUAD", GUARD_BACK)]
    animation("tail_stab", "Scorpion stab: hunched over the foe, the arched tail driven down", 6, 15, 20, frames)


def tail_coil():
    """Tail coil grab: turn the hips out so the tail reaches round low for an ankle, then twist back to pull."""
    reach = {"torso": {"yaw": -0.7, "pitch": 0.2}, "head": {"yaw": 0.5},
             "rightArm": {"pitch": -0.8, "yaw": 0.3}, "leftArm": {"pitch": -1.1},
             "rightLeg": {"yaw": -0.5, "pitch": 0.2}, "leftLeg": {"yaw": -0.5, "pitch": -0.25}}
    pull = {"torso": {"yaw": 0.45, "pitch": -0.1}, "head": {"yaw": -0.1},
            "rightArm": {"pitch": -1.2, "yaw": -0.2}, "leftArm": {"pitch": -0.8, "yaw": 0.4},
            "rightLeg": {"yaw": 0.3, "pitch": -0.2}, "leftLeg": {"yaw": 0.3, "pitch": 0.3}}
    frames = [(3, "EASEOUTQUAD", reach), (6, "EASEINQUAD", pull), (9, "EASEOUTQUAD", hold("torso")),
              (15, "EASEINOUTQUAD", GUARD_BACK)]
    animation("tail_coil", "Tail coil grab: the hips turned out for the ankle, then twisted back to pull", 6, 15, 20, frames)


def tail_throw():
    """Tail throw: crouch as the tail coils the foe, then rise and turn hard to fling them over."""
    load = {"torso": {"pitch": 0.35, "yaw": 0.6, "y": 2.0}, "head": {"yaw": -0.4},
            "rightArm": {"pitch": -0.6, "roll": 0.4}, "leftArm": {"pitch": -0.6, "roll": -0.4},
            "rightLeg": {"pitch": -0.6, "z": -1.0}, "leftLeg": {"pitch": 0.4}}
    fling = {"torso": {"pitch": -0.3, "yaw": -0.9, "y": 0.0}, "head": {"yaw": 0.4, "pitch": -0.2},
             "rightArm": {"pitch": -1.6, "yaw": -0.4, "roll": -0.3}, "leftArm": {"pitch": -1.3, "yaw": 0.5},
             "rightLeg": {"pitch": 0.3}, "leftLeg": {"pitch": -0.4, "yaw": -0.3}}
    frames = [(3, "EASEOUTQUAD", load), (6, "EASEINQUAD", fling), (9, "EASEOUTQUAD", hold("torso", "rightArm")),
              (15, "EASEINOUTQUAD", GUARD_BACK)]
    animation("tail_throw", "Tail throw: crouched while the tail coils, then risen and turned to fling", 6, 15, 20, frames)


def attack(hitbox, damage, animation, sound, angle=None, upswing=0.5, **extra):
    a = {"hitbox": hitbox, "damage_multiplier": damage}
    if angle is not None:
        a["angle"] = angle
    a.update(upswing=upswing, animation=animation if ":" in animation else "bettercombat:" + animation,
             swing_sound={"id": "bettercombat:" + sound})
    a.update(extra)
    return a


H, V, F = "HORIZONTAL_PLANE", "VERTICAL_PLANE", "FORWARD_BOX"
DUAL_STAB = attack(F, 1.4, "dual_handed_stab", "dagger_slash", 150,
                   conditions=["DUAL_WIELDING_SAME_CATEGORY", "MAIN_HAND_ONLY"])

# A saved string pick (combat/StringPicks) is an attack's place in its combo, so a combo's attacks never move: a new one
# goes after the rest. Where it goes after the finisher (the attack the default string ends on), list that finisher and
# what follows it in BetterCombatClash's PICKS_AFTER_FINISHER, or the default string ends on the new one instead.
COMBOS = {
    # twirl, sweep, whirlwind, jab, helicopter into a strike
    "quarterstaff": {"range_bonus": 0.5, "two_handed": True, "category": "battlestaff", "attacks": [
        attack(V, 0.8, NS + ":staff_twirl_front", "staff_spin", 100, 0.5),
        attack(H, 1.0, "two_handed_slash_horizontal_left", "staff_slash", 180),
        attack(H, 1.2, NS + ":staff_whirlwind", "staff_spin", 360, 0.5),
        attack(F, 0.9, "two_handed_stab_right", "staff_stab"),
        attack(V, 1.5, NS + ":staff_twirl_overhead", "staff_slam", 150, 0.6),
    ]},
    # Still Water (the combat-animation trial's moves, tools/combat_trial): from its own guard, a first cut falling
    # right to left, cross cut, half-sword thrust, a heavy overhead
    "longsword": {"range_bonus": 0.25, "two_handed": True, "pose": NS + ":longsword_guard",
                  "category": "claymore", "attacks": [
        attack(V, 0.9, NS + ":longsword_first_cut", "claymore_swing", 150),
        attack(H, 1.0, "two_handed_slash_horizontal_left", "claymore_swing", 150),
        attack(F, 1.1, "two_handed_stab_right", "claymore_stab", 0),
        attack(V, 1.2, NS + ":longsword_heavy_overhead", "claymore_slam", 150, 0.6),
    ]},
    # wide sweeps and a crushing overhead
    "claymore": {"range_bonus": 0.25, "two_handed": True, "pose": "bettercombat:pose_two_handed_sword",
                 "category": "claymore", "attacks": [
        attack(H, 0.8, "two_handed_slash_horizontal_right", "claymore_swing", 180),
        attack(H, 1.0, "two_handed_slash_horizontal_left", "claymore_swing", 180),
        attack(V, 1.4, "two_handed_slam_heavy", "claymore_slam", 150),
        attack(V, 1.1, NS + ":rising_cut", "claymore_swing", 150),
    ]},
    "broadsword": {"range_bonus": 0, "category": "sword", "attacks": [
        attack(H, 1.0, "one_handed_slash_horizontal_right", "sword_slash", 120),
        attack(V, 1.1, "one_handed_uppercut_right", "sword_slash", 120),
        attack(H, 1.0, "one_handed_slash_horizontal_left", "sword_slash", 120),
        attack(V, 1.3, "one_handed_slam", "sword_slash", 90),
        attack(F, 1.1, NS + ":pommel_strike", "mace_slash", 0),
    ]},
    # fencing: cut, cut, lunge (the finisher), then a rising cut and the guard driven into the face
    "saber": {"range_bonus": 0, "category": "cutlass", "attacks": [
        attack(H, 0.9, "one_handed_slash_horizontal_right", "rapier_slash", 120),
        attack(H, 0.9, "one_handed_slash_horizontal_left", "rapier_slash", 120),
        attack(F, 1.2, "one_handed_stab", "rapier_stab", 0),
        attack(V, 1.0, "one_handed_uppercut_right", "rapier_slash", 120),
        attack(F, 1.0, NS + ":pommel_strike", "mace_slash", 0),
    ]},
    # hacking: sideways cut, quick chop, backhand, and a spinning chop
    "machete": {"range_bonus": -0.25, "category": "cutlass", "attacks": [
        attack(H, 0.9, "one_handed_slash_horizontal_right", "sword_slash", 120),
        attack(V, 1.0, "one_handed_slam_instant", "axe_slash", 90, 0.4),
        attack(H, 0.9, "one_handed_slash_horizontal_left", "sword_slash", 120),
        attack(V, 1.2, NS + ":spinning_cut", "axe_slash", 90, 0.5),
    ]},
    # quick chop, backhand, the full chop (the finisher), then a high backhand falling across
    "cleaver": {"range_bonus": -0.25, "category": "axe", "attacks": [
        attack(V, 1.1, "one_handed_slam_instant", "axe_slash", 90, 0.4),
        attack(H, 0.9, "one_handed_slash_horizontal_left", "axe_slash", 120),
        attack(V, 1.3, "one_handed_slam", "mace_slam", 90, 0.4),
        attack(V, 1.0, NS + ":backhand_cut", "axe_slash", 120, 0.5),
    ]},
    "hatchet": {"range_bonus": -0.25, "category": "axe", "attacks": [
        attack(H, 1.0, "one_handed_slash_horizontal_right", "axe_slash", 90, 0.3),
        attack(H, 1.0, "one_handed_slash_horizontal_left", "axe_slash", 90, 0.3),
        attack(V, 1.2, "one_handed_slam", "axe_slash", 90, 0.4),
        attack(V, 1.0, NS + ":backhand_cut", "axe_slash", 90, 0.5),
    ]},
    "war_axe": {"range_bonus": 0, "two_handed": True, "pose": "bettercombat:pose_two_handed_heavy",
                "category": "heavy_axe", "attacks": [
        attack(H, 1.0, "two_handed_slash_horizontal_right", "double_axe_swing", 180),
        attack(V, 1.4, "two_handed_slam_heavy", "hammer_slam", 150),
        attack(H, 1.1, "two_handed_spin", "double_axe_swing", 360),
        attack(V, 1.1, NS + ":rising_cut", "double_axe_swing", 150),
    ]},
    "glaive": {"range_bonus": 0.5, "two_handed": True, "pose": "bettercombat:pose_two_handed_polearm",
               "category": "glaive", "attacks": [
        attack(V, 0.8, "two_handed_slash_vertical_right", "glaive_slash_quick", 150),
        attack(V, 0.8, "two_handed_slash_vertical_left", "glaive_slash_quick", 150),
        attack(H, 1.3, NS + ":polearm_whirl", "glaive_slash_slow", 360),
        attack(H, 1.2, "two_handed_slash_horizontal_right", "glaive_slash_slow", 180),
    ]},
    "war_scythe": {"range_bonus": 0.5, "two_handed": True, "pose": "bettercombat:pose_two_handed_scythe",
                   "category": "scythe", "attacks": [
        attack(H, 1.0, "two_handed_slash_horizontal_right", "scythe_slash", 150),
        attack(H, 1.0, "two_handed_slash_horizontal_left", "scythe_slash", 150),
        attack(H, 1.3, NS + ":polearm_whirl", "scythe_slash", 360),
        attack(V, 1.2, NS + ":overhead_chop", "scythe_slash", 150),
    ]},
    # flanged mace and cudgels: swing, uppercut, overhead (the finisher), backswing
    "mace": {"range_bonus": -0.25, "category": "mace", "attacks": [
        attack(H, 0.8, "one_handed_slash_horizontal_right", "mace_slash", 150),
        attack(V, 1.0, "one_handed_uppercut_right", "mace_slash", 90),
        attack(V, 1.4, "one_handed_slam", "mace_slam", 90),
        attack(H, 0.9, "one_handed_slash_horizontal_left", "mace_slash", 150),
    ]},
    # daggers and knives: cut, flip and stab, backhand
    "dagger": {"range_bonus": -0.5, "two_handed": False, "category": "dagger", "attacks": [
        attack(H, 0.9, "one_handed_slash_horizontal_right", "dagger_slash", 150),
        attack(F, 1.2, NS + ":dagger_flip", "dagger_slash", 0, 0.55),
        attack(H, 0.9, "one_handed_slash_horizontal_left", "dagger_slash", 150),
        DUAL_STAB,
        # (Better Combat's switch-blade cut: the knife turned in the hand as it cuts; the last when not dual wielding)
        attack(H, 1.2, "one_handed_slash_switch_blade_right", "dagger_slash", 150),
    ]},
    "ninjato": {"range_bonus": 0, "two_handed": True, "pose": "bettercombat:pose_two_handed_katana",
                "category": "katana", "attacks": [
        attack(H, 0.8, "two_handed_slash_horizontal_right", "katana_slash", 120),
        attack(V, 1.2, "two_handed_slash_vertical_left", "katana_slash", 120),
        attack(F, 1.0, "two_handed_stab_right", "katana_slash", 0),
        attack(V, 1.2, "two_handed_slash_vertical_right", "katana_slash", 120),
    ]},
    # skewers and spears: thrusts, the shaft swept sideways, then a shove off and a lunging thrust
    "spear": {"range_bonus": 1, "two_handed": True, "pose": "bettercombat:pose_two_handed_polearm",
              "category": "spear", "attacks": [
        attack(F, 1.0, "two_handed_stab_right", "spear_stab", 0),
        attack(F, 1.0, "two_handed_stab_left", "spear_stab", 0),
        attack(H, 0.7, "two_handed_slash_horizontal_right", "staff_slash", 120),
        attack(F, 1.2, NS + ":shove_thrust", "spear_stab", 0),
    ]},
    # vanilla swords: cut, twirl and cut back, thrust, spin (the finisher), pommel
    "sword": {"range_bonus": 0, "category": "sword", "attacks": [
        attack(H, 1.0, "one_handed_slash_horizontal_right", "sword_slash", 120),
        # the twirl re-keyed in Blockbench (tools/blockbench/player_swings.py), from sword_twirl_slash below
        attack(H, 1.0, NS + ":sword_twirl_slash_bb", "sword_slash", 120, 0.55),
        attack(F, 1.0, "one_handed_stab", "sword_slash", 0),
        attack(H, 1.1, NS + ":sword_whirl", "sword_slash", 360),
        attack(F, 1.0, NS + ":pommel_strike", "mace_slash", 0),
    ]},
    # vanilla axes: two cuts, flip it overhead and chop (the finisher), a rising hack
    "axe": {"range_bonus": -0.25, "category": "axe", "attacks": [
        attack(H, 1.0, "one_handed_slash_horizontal_right", "axe_slash", 90, 0.3),
        attack(H, 1.0, "one_handed_slash_horizontal_left", "axe_slash", 90, 0.3),
        attack(V, 1.3, NS + ":axe_flip_chop", "axe_slash", 90, 0.55),
        attack(V, 1.1, "one_handed_uppercut_right", "axe_slash", 90, 0.5),
    ]},
}


# weapons outside the Armory (its own are written by armory_assets.py): Wind's Sora's Daggers, and vanilla swords and
# axes (Better Combat would otherwise give them its plain presets)
TIERS = ("wooden", "stone", "copper", "iron", "golden", "diamond", "netherite")
OTHER_WEAPONS = {
    **{NS + ":" + d: "dagger" for d in ("soras_dagger", "soras_dagger_gold", "soras_dagger_diamond",
                                        "soras_dagger_tempest")},
    **{f"minecraft:{t}_sword": "sword" for t in TIERS},
    **{f"minecraft:{t}_axe": "axe" for t in TIERS},
}


def main():
    for make in (staff_twirl_front, staff_whirlwind, staff_twirl_overhead, polearm_whirl, dagger_flip,
                 sword_twirl_slash, sword_whirl, axe_flip_chop,
                 pommel_strike, backhand_cut, spinning_cut, rising_cut, overhead_chop, shove_thrust,
                 knee_strike, elbow_strike, wrist_cut, hanging_cut,
                 tail_sweep, tail_lash, tail_brace, tail_stab, tail_coil, tail_throw):
        make()
    for name, attributes in COMBOS.items():
        write(os.path.join(ATTRS, "combo_" + name + ".json"), {"attributes": attributes})
    for item, combo in OTHER_WEAPONS.items():
        ns, path = item.split(":")
        write(os.path.join(RES, "data", ns, "weapon_attributes", path + ".json"), {"parent": NS + ":combo_" + combo})


if __name__ == "__main__":
    main()

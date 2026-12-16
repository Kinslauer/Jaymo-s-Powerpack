"""Generates our combat mode's dash and evasive motions for Player Animation Library (assets/jaymospowers/player_animations).

Original poses, made for Reason's own fight core (combat.Fighting) when Combo Clash came out: the short dash every way
(the forward and back ones are the poses our old forward and back dash had, moved onto the torso the Fiery clips turn
the body by), and the evasive's hop back out of a stun. Each is eased in over IN seconds, held, and eased out to the end.
Run from the project root:  python -I tools/gen_fight_motions.py
"""
import json
import os

STEP = 0.05
# name: (length s, ease in s, ease out from s, {bone: (pitch, yaw, roll)})
MOTIONS = {
    # a lunge: leaning in, the left leg reaching ahead and planted, the right trailing, the hands up in front
    "fight_dash_front": (0.5, 0.15, 0.25, {"torso": (20, 0, 0), "left_leg": (-40, 0, 0), "right_leg": (14, 0, 0),
                                           "left_arm": (-58, 14, 6), "right_arm": (-46, -14, -6), "head": (-18, 0, 0)}),
    # a step away: leaning back off the right leg planted behind, the left toe lifting ahead, the hands up
    "fight_dash_back": (0.5, 0.15, 0.25, {"torso": (-12, 0, 0), "right_leg": (24, 0, 0), "left_leg": (-14, 0, 0),
                                          "left_arm": (-40, 14, 6), "right_arm": (-32, -14, -6), "head": (8, 0, 0)}),
    # a side step to the left: the body leant into it, the left leg reaching out, the right pushing off, hands up
    "fight_dash_left": (0.5, 0.12, 0.25, {"torso": (6, 10, -12), "left_leg": (0, 0, -22), "right_leg": (0, 0, 8),
                                          "left_arm": (-44, 10, -18), "right_arm": (-50, -10, 10), "head": (0, -8, 8)}),
    # the same to the right
    "fight_dash_right": (0.5, 0.12, 0.25, {"torso": (6, -10, 12), "right_leg": (0, 0, 22), "left_leg": (0, 0, -8),
                                           "right_arm": (-44, -10, 18), "left_arm": (-50, 10, -10), "head": (0, 8, -8)}),
    # the evasive: thrown back off both feet out of a stun, knees up, arms flung out for balance, then down on them again
    "fight_evasive": (0.6, 0.08, 0.35, {"torso": (-24, 0, 0), "right_leg": (-48, 0, 4), "left_leg": (-30, 0, -4),
                                        "right_arm": (-120, -16, 34), "left_arm": (-120, 16, -34), "head": (14, 0, 0)}),
}


def ease(t, length, ease_in, out_from):
    k = min(1.0, t / ease_in) if t < out_from else (length - t) / (length - out_from)
    k = max(0.0, min(1.0, k))
    return k * k * (3 - 2 * k)


def build(length, ease_in, out_from, pose):
    keys = [round(i * STEP, 4) for i in range(round(length / STEP) + 1)]
    bones = {}
    for bone, angles in pose.items():
        bones[bone] = {"rotation": {f"{t:.4f}": {"vector": [round(a * ease(t, length, ease_in, out_from), 4) for a in angles],
                                                 "easing": "linear"} for t in keys}}
    return {"loop": "play_once", "animation_length": length, "bones": bones}


def main():
    folder = "src/main/resources/assets/jaymospowers/player_animations"
    os.makedirs(folder, exist_ok=True)
    for name, (length, ease_in, out_from, pose) in MOTIONS.items():
        path = os.path.join(folder, name + ".json")
        with open(path, "w", newline="\n") as f:
            json.dump({"format_version": "1.8.0", "animations": {name: build(length, ease_in, out_from, pose)}}, f, indent=1)
            f.write("\n")
        print("wrote", path)


if __name__ == "__main__":
    main()

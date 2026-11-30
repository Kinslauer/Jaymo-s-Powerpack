"""Generates our forward and back dash motions for Combo Clash's player (assets/jaymospowers/animations/clash_dash.json).

Original poses. The root turns about the feet, so a leg's angle to the ground is the root's plus its own; they're picked so
the planted foot stays on the ground and the other only lifts. Eased in over IN seconds, held, and eased out to the end.
Prints how far each foot is off the ground at the fullest. Run from the project root:  python -I tools/gen_clash_dash.py
"""
import json
import math
import os

LENGTH, IN, OUT_FROM, STEP = 0.5, 0.15, 0.25, 0.05
POSES = {
    # a lunge: leaning in, the left leg reaching ahead and planted, the right trailing with its foot lifting off
    "dash_front": {"root": (20, 0, 0), "left_leg": (-40, 0, 0), "right_leg": (14, 0, 0), "left_arm": (-58, 14, 6),
                   "right_arm": (-46, -14, -6), "head": (-18, 0, 0)},
    # a step away: leaning back off the right leg planted behind, the left toe lifting ahead, the hands up
    "dash_back": {"root": (-12, 0, 0), "right_leg": (24, 0, 0), "left_leg": (-14, 0, 0), "left_arm": (-40, 14, 6),
                  "right_arm": (-32, -14, -6), "head": (8, 0, 0)},
}


def ease(t):
    k = min(1.0, t / IN) if t < OUT_FROM else (LENGTH - t) / (LENGTH - OUT_FROM)
    return k * k * (3 - 2 * k)


animations = {}
for name, pose in POSES.items():
    bones = {}
    for bone, angles in pose.items():
        keys = [i * STEP for i in range(round(LENGTH / STEP) + 1)]
        bones[bone] = {"rotation": {f"{t:.2f}": [round(a * ease(t), 3) for a in angles] for t in keys}}
    animations[name] = {"animation_length": LENGTH, "bones": bones}
    for leg in ("left_leg", "right_leg"):
        lifts = []
        for i in range(11):
            e = ease(i * STEP)
            root = math.radians(pose["root"][0] * e)
            lifts.append(12 * math.cos(root) - 12 * math.cos(root + math.radians(pose[leg][0] * e)))
        print(f"{name} {leg}: {min(lifts):.2f} to {max(lifts):.2f} px off the ground")
        assert min(lifts) > -0.2

path = "src/main/resources/assets/jaymospowers/animations/clash_dash.json"
os.makedirs(os.path.dirname(path), exist_ok=True)
with open(path, "w", newline="\n") as f:
    json.dump({"format_version": "1.8.0", "animations": animations}, f, indent="\t")
    f.write("\n")

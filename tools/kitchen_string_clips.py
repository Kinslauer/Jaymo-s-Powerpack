"""Writes Kitchen's extra string clips: the swings and punches a Vanilla+ string can be set to beyond its family's own
Fiery ones (Kitchen pw/combat/StringMoves; Andy's Vanilla+ picks, 2026-12-11).

    python -I tools/kitchen_string_clips.py

They go to kitchen/src/main/resources/assets/jaymoskitchen/player_animations/string_<id>.json, in the same Emotecraft
JSON that tools/combat_animations.py writes for the main pack (Player Animation Library reads both it and Fiery's
Bedrock clips). Each clip's blow lands at StringMoves' clipPeak tick: 10 for the main pack's six weapon swings, 6 to 8
for our own remakes, 4 for a punch (5 for the double jab), and Kitchen's string plays it faster or slower so the blow
comes as the server lands it.

- The six weapon swings are the main pack's own (combat_animations.py), written again under Kitchen's names.
- The quick chop, rising hack and switch-blade cut are ours, in place of Better Combat's, which aren't ours to ship.
- The sixteen punches are the main pack's boxer's punches, each a clip from an orthodox guard (left foot and left hand
  forward; a left-handed player's is mirrored by Kitchen). Body shots aim low with the knees bent.
"""
import importlib.util
import os

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
KITCHEN_ANIMS = os.path.join(ROOT, "kitchen", "src", "main", "resources", "assets", "jaymoskitchen", "player_animations")

spec = importlib.util.spec_from_file_location("combat_animations", os.path.join(HERE, "combat_animations.py"))
ca = importlib.util.module_from_spec(spec)
spec.loader.exec_module(ca)

# the main pack's six, written under Kitchen's names (StringMoves ids)
RENAMED = {"pommel_strike": "pommel_strike", "backhand_cut": "backhand_cut", "spinning_cut": "spinning_chop",
           "rising_cut": "rising_cut", "overhead_chop": "overhead_chop", "shove_thrust": "shove_thrust",
           # (Hellish Quart picks) the close blows inside arm's length (CloseBlows), never picked into a string
           "knee_strike": "knee_strike", "elbow_strike": "elbow_strike",
           # (Hellish Quart picks) the sabre's wrist cut and the hanging blow, picked into sword and rapier strings
           "wrist_cut": "wrist_cut", "hanging_cut": "hanging_cut"}
_animation = ca.animation


def kitchen_animation(name, description, begin, end, stop, frames):
    """combat_animations.animation, into Kitchen's folder as string_<id>."""
    ca.ANIMS = KITCHEN_ANIMS
    _animation("string_" + RENAMED.get(name, name), description, begin, end, stop, frames)


ca.animation = kitchen_animation
animation = kitchen_animation
hold, spin, snap, TURN, STANCE_REST = ca.hold, ca.spin, ca.snap, ca.TURN, ca.STANCE_REST


# --- our own remakes ------------------------------------------------------------------------------------------------

def quick_chop():
    """One-handed: snap the weapon up over the shoulder and chop straight down, no flourish, the blow at tick 6."""
    up = {"rightArm": {"pitch": -3.0, "yaw": 0.25, "roll": 0.2, "x": -5, "y": 1.3, "z": 0.6},
          "rightItem": {"pitch": 0.0, "roll": 0.0, "yaw": 0.0},
          "leftArm": {"pitch": -0.9, "yaw": -0.2, "roll": -0.2},
          "torso": {"pitch": 0.28, "yaw": 0.05}, "head": {"pitch": -0.25, "yaw": 0},
          "rightLeg": {"pitch": 0.15}, "leftLeg": {"pitch": -0.1}}
    chop = {"rightArm": {"pitch": -1.53, "yaw": -0.47, "roll": 0.21, "x": -4.96, "y": 2.25, "z": -2.08},
            "rightItem": {"pitch": -0.29, "roll": -0.24, "yaw": -0.4},
            "leftArm": {"pitch": 0.2, "yaw": -0.8, "roll": -1.0},
            "torso": {"pitch": -0.75, "yaw": 0, "y": -0.15, "z": -0.3}, "head": {"pitch": 0.4},
            "rightLeg": {"pitch": 0.35}, "leftLeg": {"pitch": -0.4, "z": -1.0}}
    frames = [(3, "EASEOUTQUAD", up), (4, "EASEINOUTQUAD", hold("rightArm", "torso")), (6, "EASEINQUAD", chop),
              (9, "EASEOUTQUAD", {"rightArm": {"pitch": -1.25}, "torso": {"pitch": -0.85}}),
              (16, "EASEINOUTQUAD", {"rightArm": {"pitch": -0.9, "yaw": 0, "roll": 0, "x": -5, "y": 2, "z": -1},
                                     "rightItem": {"pitch": 0, "roll": 0, "yaw": 0},
                                     "leftArm": {"pitch": -0.3, "yaw": 0, "roll": -0.2},
                                     "torso": {"pitch": -0.1, "y": 0, "z": 0}, "head": {"pitch": 0.05}, **STANCE_REST})]
    animation("quick_chop", "One-handed: a quick chop straight down", 4, 16, 22, frames)


def rising_hack():
    """One-handed: the weapon dropped low behind the hip, then hacked up through the foe from below, rising onto the toes."""
    low = {"rightArm": {"pitch": -0.25, "yaw": -0.35, "roll": 0.35, "x": -5, "y": 2, "z": 0.8},
           "rightItem": {"pitch": -0.6, "roll": 0.0, "yaw": 0.0},
           "leftArm": {"pitch": -0.7, "yaw": -0.3, "roll": -0.3},
           "torso": {"yaw": -0.4, "pitch": -0.3}, "head": {"yaw": 0.2, "pitch": 0.3},
           "rightLeg": {"pitch": 0.3}, "leftLeg": {"pitch": -0.35, "z": -0.8}}
    strike = {"rightArm": {"pitch": -1.75, "yaw": 0.2, "roll": 0.1, "x": -4.6, "y": 1.9, "z": -3.0},
              "rightItem": {"pitch": -0.9},
              "leftArm": {"pitch": -0.4, "yaw": -0.2, "roll": -0.4},
              "torso": {"yaw": 0.25, "pitch": 0.0}, "head": {"yaw": -0.1, "pitch": -0.1},
              "rightLeg": {"pitch": 0.1}, "leftLeg": {"pitch": -0.2, "z": -0.6}}
    frames = [(5, "EASEOUTQUAD", low), (6, "EASEINOUTQUAD", hold("rightArm", "torso")), (8, "EASEINQUAD", strike),
              (11, "EASEOUTQUAD", {"rightArm": {"pitch": -2.6, "yaw": 0.35}, "rightItem": {"pitch": -0.3},
                                   "torso": {"pitch": 0.2, "yaw": 0.35}, "head": {"pitch": -0.3}}),
              (18, "EASEINOUTQUAD", {"rightArm": {"pitch": -0.9, "yaw": 0, "roll": 0, "x": -5, "y": 2, "z": -1},
                                     "rightItem": {"pitch": 0, "roll": 0, "yaw": 0},
                                     "leftArm": {"pitch": -0.3, "yaw": 0, "roll": -0.2},
                                     "torso": {"pitch": 0, "yaw": 0}, "head": {"pitch": 0, "yaw": 0}, **STANCE_REST})]
    animation("rising_hack", "One-handed: a hack rising up from below the hip", 6, 18, 24, frames)


def switch_blade_cut():
    """One-handed: the blade turned over in the hand as the arm draws across the body, then cut back out through the
    foe, and turned home again."""
    across = {"rightArm": {"pitch": -1.25, "yaw": -0.9, "roll": 0.2, "x": -4.9, "y": 2.1, "z": -1.6},
              "rightItem": {"pitch": -0.7, "roll": 0.0, "yaw": 0.0},
              "leftArm": {"pitch": 0.4, "yaw": -0.4, "roll": -0.3},
              "torso": {"yaw": 0.8, "pitch": 0.05}, "head": {"yaw": -0.5, "pitch": 0.05},
              "rightLeg": {"pitch": 0.1, "yaw": 0.6}, "leftLeg": {"pitch": 0.15, "yaw": 0.6}}
    frames = [(2, "EASEOUTQUAD", across)]
    # the blade turned over in the hand, a half turn, while the arm is across
    frames += spin(2, 6, TURN / 2, 3, "rightItem", "roll")
    frames[-1][2].update(hold("rightArm", "leftArm", "torso", "head", "rightLeg", "leftLeg"))
    strike = {"rightArm": {"pitch": -1.65, "yaw": 0.3, "roll": 0.05, "x": -4.2, "y": 1.9, "z": -3.4},
              "rightItem": {"pitch": -1.2, "roll": TURN / 2},
              "leftArm": {"pitch": 0.45, "yaw": -0.45, "roll": -0.4},
              "torso": {"yaw": 0.0, "pitch": -0.2}, "head": {"yaw": 0, "pitch": 0.1},
              "rightLeg": {"pitch": 0.3, "yaw": 0}, "leftLeg": {"pitch": -0.4, "yaw": 0, "z": -1.0}}
    frames.append((8, "EASEINQUAD", strike))
    frames.append((11, "EASEOUTQUAD", {"rightArm": {"pitch": -1.9, "yaw": 1.0, "roll": -0.4}, "torso": {"yaw": -0.4},
                                       "head": {"yaw": 0.25}}))
    # turned home again on the way back
    frames.append((15, "EASEINOUTQUAD", {"rightItem": {"pitch": -0.4, "roll": TURN}}))
    frames.append(snap(15, {"rightItem": {"roll": 0}}))
    frames.append((18, "EASEINOUTQUAD", {"rightArm": {"pitch": -0.9, "yaw": 0, "roll": 0, "x": -5, "y": 2, "z": -1},
                                         "rightItem": {"pitch": 0, "roll": 0, "yaw": 0},
                                         "leftArm": {"pitch": -0.3, "yaw": 0, "roll": -0.2},
                                         "torso": {"pitch": 0, "yaw": 0}, "head": {"pitch": 0, "yaw": 0}, **STANCE_REST}))
    animation("switch_blade_cut", "One-handed: turn the blade over in the hand, then cut back out", 6, 18, 24, frames)


# --- the punches ----------------------------------------------------------------------------------------------------
# An orthodox guard: the left side forward, both fists up by the chin, the elbows in. Arm pitch -1.57 is level ahead;
# a right arm's yaw above 0 aims it in toward the middle (a left arm's below 0); torso yaw above 0 brings the right
# shoulder forward. The lead (left) hand throws the jab and the lead hooks and uppercut; the rear (right) the rest.

GUARD = {"rightArm": {"pitch": -1.35, "yaw": 0.45, "roll": 0.0, "x": -5, "y": 2, "z": -1.0},
         "leftArm": {"pitch": -1.5, "yaw": -0.25, "roll": 0.0, "x": 5, "y": 2, "z": -2.0},
         "rightItem": {}, "torso": {"yaw": -0.3, "pitch": 0.05, "roll": 0.0, "y": 0.0, "z": 0.0},
         "head": {"yaw": 0.0, "pitch": 0.1},
         "rightLeg": {"pitch": 0.25, "yaw": -0.1, "z": 0.8}, "leftLeg": {"pitch": -0.25, "yaw": -0.1, "z": -0.8}}
# a body shot: the knees bent, the trunk down over them, the head kept up behind the guard
BENT = {"torso": {"pitch": -0.38, "y": -0.6}, "head": {"pitch": -0.2},
        "rightLeg": {"pitch": 0.5}, "leftLeg": {"pitch": -0.5}}
# the arm that isn't punching tucks tighter to the chin
REAR_TUCK = {"rightArm": {"pitch": -1.4, "yaw": 0.55, "z": -0.6}}
LEAD_TUCK = {"leftArm": {"pitch": -1.45, "yaw": -0.45, "z": -0.8}}


def merge(*poses):
    out = {}
    for pose in poses:
        for part, values in pose.items():
            out[part] = {**out.get(part, {}), **values}
    return out


def punch(name, description, wind, strike, follow=None, peak=4, flick=None):
    """A punch from the guard: wound up at {peak - 2}, landing at {peak}, held a tick, home to the guard by {peak + 5}.
    `flick`: a first jab out and back before the wind-up (the double jab)."""
    frames = [(0, "LINEAR", GUARD)]
    if flick:
        frames.append((1.5, "EASEOUTQUAD", flick))
        frames.append((2.5, "EASEINOUTQUAD", merge(GUARD, wind)))
    else:
        frames.append((peak - 2, "EASEOUTQUAD", merge(GUARD, wind)))
    frames.append((peak, "EASEINQUAD", merge(GUARD, strike)))
    frames.append((peak + 1, "EASEOUTQUAD", merge(GUARD, strike, follow or {})))
    frames.append((peak + 5, "EASEINOUTQUAD", GUARD))
    animation(name, description, peak - 2, peak + 5, peak + 8, frames)


def straight_rear(arm_pitch=-1.62, reach=-4.6, lean=-0.12, extra=None):
    return merge({"rightArm": {"pitch": arm_pitch, "yaw": 0.15, "x": -4.4, "y": 1.9, "z": reach},
                  "torso": {"yaw": 0.4, "pitch": lean}, "rightLeg": {"yaw": 0.35}}, LEAD_TUCK, extra or {})


def straight_lead(arm_pitch=-1.62, reach=-4.6, extra=None):
    return merge({"leftArm": {"pitch": arm_pitch, "yaw": -0.1, "x": 4.6, "y": 1.9, "z": reach},
                  "torso": {"yaw": -0.55, "pitch": -0.05}}, REAR_TUCK, extra or {})


COIL_REAR = {"torso": {"yaw": -0.45}, "rightArm": {"z": -0.4}}
COIL_LEAD = {"torso": {"yaw": -0.15}, "leftArm": {"z": -1.2}}


def punches():
    # ---- straights
    punch("jab", "Punch: the lead hand straight out", COIL_LEAD, straight_lead())
    punch("double_jab", "Punch: a flick of the jab, then the real one", COIL_LEAD, straight_lead(), peak=5,
          flick=merge(GUARD, straight_lead(reach=-3.2)))
    punch("body_jab", "Punch: the jab to the body, knees bent", merge(COIL_LEAD, {"torso": {"pitch": -0.15}}),
          straight_lead(arm_pitch=-1.15, extra=BENT))
    punch("cross", "Punch: the rear hand straight through", COIL_REAR, straight_rear())
    punch("straight", "Punch: the long rear straight, leant into", COIL_REAR,
          straight_rear(reach=-5.2, lean=-0.3, extra={"leftLeg": {"pitch": -0.4, "z": -1.4}}))
    punch("pull_counter", "Punch: lean back off the blow, then the rear hand straight back in",
          merge(COIL_REAR, {"torso": {"pitch": 0.3}, "head": {"pitch": -0.2}, "rightLeg": {"pitch": 0.4}}),
          straight_rear(lean=-0.2))
    punch("step_straight", "Punch: the rear straight as the lead foot steps in", COIL_REAR,
          straight_rear(reach=-5.0, lean=-0.35, extra={"leftLeg": {"pitch": -0.6, "z": -2.6}, "rightLeg": {"pitch": 0.45}}))
    punch("body_cross", "Punch: the cross to the body, knees bent", merge(COIL_REAR, {"torso": {"pitch": -0.15}}),
          straight_rear(arm_pitch=-1.15, extra=BENT))
    # ---- hooks: the arm out wide, swept in level as the body turns through
    lead_hook_wind = {"leftArm": {"pitch": -1.2, "yaw": 0.35, "roll": -0.9, "z": -1.0}, "torso": {"yaw": -0.05}}
    lead_hook = merge({"leftArm": {"pitch": -1.48, "yaw": -0.65, "roll": -0.55, "x": 4.6, "z": -2.4},
                       "torso": {"yaw": -0.75}, "leftLeg": {"yaw": -0.45}}, REAR_TUCK)
    punch("lead_hook", "Punch: a tight lead hook", lead_hook_wind, lead_hook)
    punch("lead_body_hook", "Punch: the lead hook dug in under the ribs", merge(lead_hook_wind, {"torso": {"pitch": -0.15}}),
          merge(lead_hook, {"leftArm": {"pitch": -1.05}}, BENT))
    punch("check_hook", "Punch: a lead hook thrown pivoting off the line",
          lead_hook_wind, merge(lead_hook, {"torso": {"yaw": -1.05}, "rightLeg": {"yaw": -0.9, "z": 1.8}, "leftLeg": {"yaw": -0.8}}),
          follow={"torso": {"yaw": -1.15}, "rightLeg": {"yaw": -1.0}})
    rear_hook_wind = {"rightArm": {"pitch": -1.2, "yaw": -0.35, "roll": 0.9, "z": 0.2}, "torso": {"yaw": -0.5}}
    rear_hook = merge({"rightArm": {"pitch": -1.48, "yaw": 0.7, "roll": 0.55, "x": -4.6, "z": -2.4},
                       "torso": {"yaw": 0.5}, "rightLeg": {"yaw": 0.45}}, LEAD_TUCK)
    punch("rear_hook", "Punch: a tight rear hook", rear_hook_wind, rear_hook)
    # ---- rising: the fist dropped and the knees dipped, then driven up
    punch("uppercut", "Punch: the rear uppercut",
          {"rightArm": {"pitch": -0.45, "yaw": 0.3, "z": 0.0}, "torso": {"pitch": -0.25, "yaw": -0.4}, "rightLeg": {"pitch": 0.45}},
          merge({"rightArm": {"pitch": -2.35, "yaw": 0.35, "x": -4.6, "z": -2.0}, "torso": {"pitch": 0.12, "yaw": 0.3},
                 "head": {"pitch": -0.1}}, LEAD_TUCK))
    punch("lead_uppercut", "Punch: the lead uppercut",
          {"leftArm": {"pitch": -0.45, "yaw": -0.3, "z": -0.6}, "torso": {"pitch": -0.25, "yaw": -0.15}, "leftLeg": {"pitch": -0.45}},
          merge({"leftArm": {"pitch": -2.35, "yaw": -0.35, "x": 4.6, "z": -2.4}, "torso": {"pitch": 0.12, "yaw": -0.6},
                 "head": {"pitch": -0.1}}, REAR_TUCK))
    punch("shovel_hook", "Punch: half hook, half uppercut, scooped in under the ribs off the lead hand",
          merge({"leftArm": {"pitch": -0.55, "yaw": 0.1, "roll": -0.45, "z": -0.6}, "torso": {"pitch": -0.2, "yaw": -0.1}}),
          merge({"leftArm": {"pitch": -1.3, "yaw": -0.6, "roll": -0.25, "x": 4.6, "z": -2.2}, "torso": {"yaw": -0.7}}, BENT, REAR_TUCK))
    # ---- the overhand: drawn up over the shoulder, looped down over the top
    punch("overhand", "Punch: the rear hand looped over the top of the guard",
          {"rightArm": {"pitch": -2.75, "yaw": -0.2, "roll": 0.45, "z": 1.0}, "torso": {"yaw": -0.45, "pitch": 0.12}},
          merge({"rightArm": {"pitch": -1.42, "yaw": 0.5, "roll": 0.15, "x": -4.4, "z": -3.6},
                 "torso": {"yaw": 0.45, "pitch": -0.45, "roll": -0.1}, "head": {"pitch": -0.25},
                 "leftLeg": {"pitch": -0.45, "z": -1.4}, "rightLeg": {"pitch": 0.4}}, LEAD_TUCK))


def main():
    os.makedirs(KITCHEN_ANIMS, exist_ok=True)
    for make in (ca.pommel_strike, ca.backhand_cut, ca.spinning_cut, ca.rising_cut, ca.overhead_chop, ca.shove_thrust,
                 ca.knee_strike, ca.elbow_strike, ca.wrist_cut, ca.hanging_cut,
                 quick_chop, rising_hack, switch_blade_cut, punches):
        make()


if __name__ == "__main__":
    main()

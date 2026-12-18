"""Writes the sprint attacks' own clips: one running move for each kind of weapon, the three bare-handed ones (one per
guard line), the katana's and ninjato's cuts, each power bare-handed and the fighting styles.

    python -I tools/sprint_clips.py

Andy (2026-12-17, on the steering picks): "there should be unique sprint attacks"; on the card, new running moves per
weapon kind drawn by our clip tool; and his sprint picks the same night: a click while sprinting opens the string with
the move for what's in hand (combat.SprintAttacks). Each clip is the Emotecraft JSON Better Combat plays, written as
tools/launcher_clips.py writes the launchers (with tools/combat_animations.py's helpers), and lands its blow at tick 8
of 20 like them, so it peaks at 0.4 of the swing (`combat.SprintAttacks#PEAK`). Every one comes in off the run: the
body leans into it, and a leap lifts the whole body (`body` y, in blocks, up), a slide drops it.

His notes: the claw with one claw rakes one-handed; bare hands get all three (the superman punch high, the flying knee
in the middle, the shoulder charge low, by the guard line, which bare-handed is the boxing style); the side cut goes to
the katana and the ninjato makes it two quick slashes; the sword keeps the leaping cut.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import combat_animations  # noqa: E402
from combat_animations import animation, hold, snap  # noqa: E402
from launcher_clips import ONE_HAND_GUARD, TWO_HAND_GUARD, BARE_GUARD  # noqa: E402

# the whole body's lift and drop (a leap, a slide): Emotecraft's "body" part, which our REST didn't list
combat_animations.REST.setdefault("body", {})

HIT, END, STOP = 8, 20, 26
BODY_REST = {"body": {"pitch": 0, "yaw": 0, "roll": 0, "y": 0}}
# the run's lean the clip starts from: the torso forward, the legs mid-stride
RUN = {"torso": {"pitch": 0.25}, "rightLeg": {"pitch": -0.6}, "leftLeg": {"pitch": 0.5}, "body": {"pitch": 0.1, "y": 0}}


def sprint(name, description, gather, strike, follow, guard, between=None, after=None):
    """Off the run (tick 0), gathered by tick 4, held to the blow at tick 8, carried on, then back to `guard`.
    `between` replaces the hold between the gather and the blow (a leap's rise); `after` adds frames after the
    follow-through (a second cut)."""
    frames = [(0, "LINEAR", RUN), (4, "EASEOUTQUAD", gather)]
    frames += between if between else [(6, "EASEINOUTQUAD", hold(*gather.keys()))]
    frames.append((HIT, "EASEINQUAD", strike))
    frames.append((11, "EASEOUTQUAD", follow))
    if after:
        frames += after
    frames.append((END, "EASEINOUTQUAD", {**guard, **BODY_REST}))
    animation(name, description, HIT - 2, END, STOP, frames)


def leap(height, pitch=0.15):
    """The rise of a leap between the gather and the blow: up to `height` blocks at tick 6, still up at the blow."""
    return [(6, "EASEOUTQUAD", {"body": {"y": height, "pitch": pitch}})]


# --- the weapons ----------------------------------------------------------------------------------------------------

def dagger():
    """A knee slide in under the foe, the knife driven up into the gut as the slide runs out."""
    gather = {"body": {"y": -0.45, "pitch": -0.15}, "rightLeg": {"pitch": -1.45, "z": -2.0}, "leftLeg": {"pitch": 1.1},
              "torso": {"pitch": -0.25}, "rightArm": {"pitch": -0.4, "yaw": 0.3, "z": 0.6},
              "leftArm": {"pitch": -0.9, "yaw": -0.4, "roll": -0.4}, "head": {"pitch": 0.2}}
    strike = {"body": {"y": -0.4, "pitch": -0.1}, "rightArm": {"pitch": -1.9, "yaw": 0.1, "z": -2.4},
              "rightItem": {"pitch": -0.3}, "torso": {"pitch": 0.05, "yaw": 0.25}, "head": {"pitch": -0.2}}
    follow = {"body": {"y": -0.2}, "rightArm": {"pitch": -2.2, "z": -2.0}, "torso": {"pitch": 0.1}}
    sprint("sprint_dagger", "Sprint attack, dagger: a knee slide and a stab up into the gut", gather, strike, follow,
           ONE_HAND_GUARD)


def claw():
    """A leap in, both claws raised high, raked down together through the foe."""
    gather = {"rightArm": {"pitch": -2.8, "yaw": -0.3, "roll": 0.4}, "leftArm": {"pitch": -2.8, "yaw": 0.3, "roll": -0.4},
              "torso": {"pitch": -0.2}, "head": {"pitch": -0.2}, "rightLeg": {"pitch": 0.4}, "leftLeg": {"pitch": -0.7},
              "body": {"y": 0.15}}
    strike = {"rightArm": {"pitch": -0.5, "yaw": 0.2, "roll": 0.2}, "leftArm": {"pitch": -0.5, "yaw": -0.2, "roll": -0.2},
              "torso": {"pitch": 0.45}, "head": {"pitch": 0.25}, "rightLeg": {"pitch": -0.3}, "leftLeg": {"pitch": 0.3},
              "body": {"y": 0.05, "pitch": 0.2}}
    follow = {"rightArm": {"pitch": -0.1}, "leftArm": {"pitch": -0.1}, "torso": {"pitch": 0.5}, "body": {"y": 0}}
    sprint("sprint_claw", "Sprint attack, claws: a leap and both raked down", gather, strike, follow, BARE_GUARD,
           between=leap(0.55))


def claw_one():
    """With one claw: the same leap, the one claw raised and raked down, the bare hand flung back for balance."""
    gather = {"rightArm": {"pitch": -2.9, "yaw": -0.2, "roll": 0.3}, "leftArm": {"pitch": 0.5, "roll": -0.6},
              "torso": {"pitch": -0.2, "yaw": -0.3}, "head": {"pitch": -0.2, "yaw": 0.2}, "rightLeg": {"pitch": 0.4},
              "leftLeg": {"pitch": -0.7}, "body": {"y": 0.15}}
    strike = {"rightArm": {"pitch": -0.4, "yaw": 0.35, "roll": 0.2}, "leftArm": {"pitch": 0.3, "roll": -0.4},
              "torso": {"pitch": 0.45, "yaw": 0.35}, "head": {"pitch": 0.25, "yaw": -0.2}, "rightLeg": {"pitch": -0.3},
              "leftLeg": {"pitch": 0.3}, "body": {"y": 0.05, "pitch": 0.2}}
    follow = {"rightArm": {"pitch": -0.1, "yaw": 0.5}, "torso": {"pitch": 0.5, "yaw": 0.45}, "body": {"y": 0}}
    sprint("sprint_claw_one", "Sprint attack, one claw: a leap and one claw raked down", gather, strike, follow,
           BARE_GUARD, between=leap(0.55))


def fist():
    """The superman punch: a hop off the back foot, the back leg kicked out behind, the right fist thrown long."""
    gather = {"rightArm": {"pitch": -0.6, "yaw": 0.3, "roll": 0.3, "z": 1.2}, "leftArm": {"pitch": -1.4, "yaw": -0.2},
              "torso": {"pitch": 0.1, "yaw": -0.45}, "head": {"yaw": 0.35}, "rightLeg": {"pitch": 0.9},
              "leftLeg": {"pitch": -0.5}, "body": {"y": 0.1}}
    strike = {"rightArm": {"pitch": -1.6, "yaw": 0.0, "roll": 0.0, "z": -3.2}, "leftArm": {"pitch": -0.5, "yaw": 0.3},
              "torso": {"pitch": 0.3, "yaw": 0.45}, "head": {"pitch": -0.1, "yaw": -0.3}, "rightLeg": {"pitch": 1.2},
              "leftLeg": {"pitch": -0.3}, "body": {"y": 0.25, "pitch": 0.25}}
    follow = {"rightArm": {"pitch": -1.55, "z": -2.6}, "torso": {"pitch": 0.25, "yaw": 0.4}, "body": {"y": 0.05}}
    sprint("sprint_fist", "Sprint attack, bare hands (high): the superman punch", gather, strike, follow, BARE_GUARD,
           between=leap(0.35, 0.2))


def fist_knee():
    """The flying knee: off the left foot, the right knee driven up into the foe, both hands pulling its head down."""
    gather = {"rightArm": {"pitch": -1.6, "yaw": -0.2}, "leftArm": {"pitch": -1.6, "yaw": 0.2},
              "torso": {"pitch": -0.15}, "rightLeg": {"pitch": 0.6}, "leftLeg": {"pitch": -0.3}, "body": {"y": 0.1}}
    strike = {"rightArm": {"pitch": -1.3, "yaw": -0.35, "z": -1.2}, "leftArm": {"pitch": -1.3, "yaw": 0.35, "z": -1.2},
              "torso": {"pitch": 0.25}, "head": {"pitch": 0.2}, "rightLeg": {"pitch": -1.9, "z": -2.0},
              "leftLeg": {"pitch": 0.35}, "body": {"y": 0.45, "pitch": -0.1}}
    follow = {"rightLeg": {"pitch": -1.2}, "torso": {"pitch": 0.2}, "body": {"y": 0.15}}
    sprint("sprint_fist_knee", "Sprint attack, bare hands (middle): the flying knee", gather, strike, follow,
           BARE_GUARD, between=leap(0.5, -0.05))


def fist_shoulder():
    """The shoulder charge: dropped low, the left shoulder leading, driven through the foe off the legs."""
    gather = {"rightArm": {"pitch": -0.6, "roll": 0.3}, "leftArm": {"pitch": -0.9, "yaw": 0.6, "roll": -0.3},
              "torso": {"pitch": 0.45, "yaw": 0.7}, "head": {"pitch": -0.2, "yaw": -0.6}, "rightLeg": {"pitch": 0.6},
              "leftLeg": {"pitch": -0.7}, "body": {"y": -0.15, "pitch": 0.2}}
    strike = {"rightArm": {"pitch": -0.3, "roll": 0.2}, "leftArm": {"pitch": -0.5, "yaw": 0.8, "roll": -0.2, "z": -1.0},
              "torso": {"pitch": 0.55, "yaw": 0.785}, "head": {"pitch": -0.3, "yaw": -0.7}, "rightLeg": {"pitch": 0.9},
              "leftLeg": {"pitch": -0.9}, "body": {"y": -0.1, "pitch": 0.3}}
    follow = {"torso": {"pitch": 0.4, "yaw": 0.6}, "body": {"y": 0, "pitch": 0.15}}
    sprint("sprint_fist_shoulder", "Sprint attack, bare hands (low): the shoulder charge", gather, strike, follow,
           BARE_GUARD)


def sword():
    """The leaping cut: a jump in, the sword raised over the head, cut straight down as the feet come back down."""
    gather = {"rightArm": {"pitch": -3.0, "yaw": 0.1, "roll": 0.1}, "rightItem": {"pitch": 0.3},
              "leftArm": {"pitch": -2.2, "yaw": 0.2, "roll": -0.3}, "torso": {"pitch": -0.2}, "head": {"pitch": -0.15},
              "rightLeg": {"pitch": 0.5}, "leftLeg": {"pitch": -0.8}, "body": {"y": 0.15}}
    strike = {"rightArm": {"pitch": -0.9, "yaw": 0.0, "z": -1.6}, "rightItem": {"pitch": -0.2},
              "leftArm": {"pitch": -0.6, "yaw": -0.2}, "torso": {"pitch": 0.4}, "head": {"pitch": 0.2},
              "rightLeg": {"pitch": -0.5}, "leftLeg": {"pitch": 0.4}, "body": {"y": 0.0, "pitch": 0.15}}
    follow = {"rightArm": {"pitch": -0.4}, "torso": {"pitch": 0.45}, "body": {"y": -0.1}}
    sprint("sprint_sword", "Sprint attack, sword: a leap in and a cut straight down", gather, strike, follow,
           ONE_HAND_GUARD, between=leap(0.6))


def katana():
    """The running side cut: drawn back across the left hip on the run and cut flat right to left past the foe."""
    gather = {"rightArm": {"pitch": -1.1, "yaw": 0.9, "roll": 0.2, "z": 0.8}, "rightItem": {"pitch": -0.2},
              "leftArm": {"pitch": -1.0, "yaw": 0.8, "roll": -0.2}, "torso": {"yaw": 0.8, "pitch": 0.2},
              "head": {"yaw": -0.6}, "rightLeg": {"pitch": -0.5}, "leftLeg": {"pitch": 0.6}, "body": {"y": -0.05}}
    strike = {"rightArm": {"pitch": -1.5, "yaw": -0.9, "roll": 0.0, "z": -2.2}, "rightItem": {"pitch": -0.1},
              "leftArm": {"pitch": -0.8, "yaw": -0.4}, "torso": {"yaw": -0.8, "pitch": 0.25}, "head": {"yaw": 0.4},
              "rightLeg": {"pitch": 0.5}, "leftLeg": {"pitch": -0.6}, "body": {"y": -0.1, "yaw": -0.2}}
    follow = {"rightArm": {"pitch": -1.3, "yaw": -1.3}, "torso": {"yaw": -1.0}, "body": {"y": 0, "yaw": -0.3}}
    sprint("sprint_katana", "Sprint attack, katana: a running cut flat across", gather, strike, follow, TWO_HAND_GUARD)


def ninjato():
    """Two quick slashes on the run: flat right to left, then straight back left to right (`SprintAttacks` lands the
    second as its own hit)."""
    gather = {"rightArm": {"pitch": -1.1, "yaw": 0.9, "roll": 0.2, "z": 0.8}, "leftArm": {"pitch": -1.2, "yaw": -0.3},
              "torso": {"yaw": 0.7, "pitch": 0.2}, "head": {"yaw": -0.5}, "rightLeg": {"pitch": -0.5},
              "leftLeg": {"pitch": 0.6}, "body": {"y": -0.05}}
    strike = {"rightArm": {"pitch": -1.5, "yaw": -0.9, "z": -2.2}, "torso": {"yaw": -0.7, "pitch": 0.25},
              "head": {"yaw": 0.4}, "rightLeg": {"pitch": 0.5}, "leftLeg": {"pitch": -0.6}}
    follow = {"rightArm": {"pitch": -1.4, "yaw": -1.1, "roll": 0.6}, "torso": {"yaw": -0.85}}
    second = [(12, "EASEINQUAD", {"rightArm": {"pitch": -1.5, "yaw": 0.8, "roll": 0.6, "z": -2.0},
                                  "torso": {"yaw": 0.6, "pitch": 0.2}, "head": {"yaw": -0.3}}),
              (14, "EASEOUTQUAD", {"rightArm": {"pitch": -1.3, "yaw": 1.1}, "torso": {"yaw": 0.75}})]
    sprint("sprint_ninjato", "Sprint attack, ninjato: two quick slashes on the run", gather, strike, follow,
           ONE_HAND_GUARD, after=second)


def rapier():
    """The fleche: the back foot crossing over in front, the body thrown forward, the arm and point fully out."""
    gather = {"rightArm": {"pitch": -1.3, "yaw": 0.2, "z": -0.6}, "rightItem": {"pitch": -0.3},
              "leftArm": {"pitch": 0.6, "roll": -0.8}, "torso": {"pitch": 0.3, "yaw": 0.35}, "head": {"yaw": -0.3},
              "rightLeg": {"pitch": 0.6}, "leftLeg": {"pitch": -0.5}, "body": {"pitch": 0.2}}
    strike = {"rightArm": {"pitch": -1.55, "yaw": 0.05, "z": -3.4}, "rightItem": {"pitch": -1.45},
              "leftArm": {"pitch": 0.9, "roll": -0.9}, "torso": {"pitch": 0.45, "yaw": 0.5}, "head": {"pitch": -0.2},
              "rightLeg": {"pitch": -1.1, "z": -2.2}, "leftLeg": {"pitch": 0.9}, "body": {"pitch": 0.35, "y": 0.05}}
    follow = {"rightArm": {"pitch": -1.5, "z": -3.0}, "rightLeg": {"pitch": -0.8}, "body": {"pitch": 0.25}}
    sprint("sprint_rapier", "Sprint attack, rapier: the fleche, a running lunge", gather, strike, follow,
           ONE_HAND_GUARD)


def greatsword():
    """A running rising cut: the blade trailed low at the right hip, carried by the run up across the foe."""
    gather = {"rightArm": {"pitch": 0.2, "yaw": 0.5, "roll": 0.2, "z": 1.0}, "leftArm": {"pitch": 0.1, "yaw": 0.4},
              "rightItem": {"pitch": -0.5}, "torso": {"pitch": 0.3, "yaw": -0.6}, "head": {"yaw": 0.4},
              "rightLeg": {"pitch": -0.6}, "leftLeg": {"pitch": 0.6}, "body": {"y": -0.1}}
    strike = {"rightArm": {"pitch": -2.2, "yaw": -0.3, "z": -2.2}, "leftArm": {"pitch": -2.0, "yaw": 0.2, "z": -1.8},
              "rightItem": {"pitch": 0.1}, "torso": {"pitch": -0.05, "yaw": 0.4}, "head": {"pitch": -0.25},
              "rightLeg": {"pitch": 0.4}, "leftLeg": {"pitch": -0.5}, "body": {"y": 0.05}}
    follow = {"rightArm": {"pitch": -2.8, "yaw": -0.5}, "leftArm": {"pitch": -2.6}, "torso": {"yaw": 0.55, "pitch": -0.1},
              "body": {"y": 0}}
    sprint("sprint_greatsword", "Sprint attack, greatsword: a running rising cut from the hip", gather, strike, follow,
           TWO_HAND_GUARD)


def axe():
    """A leaping chop: up with the axe behind the head, chopped straight down on the landing."""
    gather = {"rightArm": {"pitch": -3.1, "roll": 0.2}, "rightItem": {"pitch": 0.6}, "leftArm": {"pitch": -2.6, "roll": -0.2},
              "torso": {"pitch": -0.3}, "head": {"pitch": -0.2}, "rightLeg": {"pitch": 0.5}, "leftLeg": {"pitch": -0.8},
              "body": {"y": 0.15}}
    strike = {"rightArm": {"pitch": -0.7, "z": -1.4}, "rightItem": {"pitch": -0.3}, "leftArm": {"pitch": -0.7},
              "torso": {"pitch": 0.5}, "head": {"pitch": 0.25}, "rightLeg": {"pitch": -0.5}, "leftLeg": {"pitch": 0.5},
              "body": {"y": -0.05, "pitch": 0.2}}
    follow = {"rightArm": {"pitch": -0.3}, "torso": {"pitch": 0.55}, "body": {"y": -0.15}}
    sprint("sprint_axe", "Sprint attack, axe: a leaping chop down", gather, strike, follow, ONE_HAND_GUARD,
           between=leap(0.6, -0.05))


def mace():
    """A jumping smash: the mace swung up and over in the air and brought down on the foe, landing in a crouch."""
    gather = {"rightArm": {"pitch": -2.6, "yaw": 0.4, "roll": 0.5}, "leftArm": {"pitch": -1.5, "yaw": -0.3},
              "torso": {"pitch": -0.25, "yaw": -0.3}, "rightLeg": {"pitch": 0.6}, "leftLeg": {"pitch": -0.6},
              "body": {"y": 0.2}}
    strike = {"rightArm": {"pitch": -0.5, "yaw": -0.1, "z": -1.2}, "leftArm": {"pitch": -0.4, "yaw": 0.3},
              "torso": {"pitch": 0.6, "yaw": 0.2}, "head": {"pitch": 0.3}, "rightLeg": {"pitch": -0.6},
              "leftLeg": {"pitch": 0.7}, "body": {"y": -0.2, "pitch": 0.2}}
    follow = {"rightArm": {"pitch": -0.2}, "torso": {"pitch": 0.6}, "body": {"y": -0.25}}
    sprint("sprint_mace", "Sprint attack, mace: a jumping smash down", gather, strike, follow, ONE_HAND_GUARD,
           between=leap(0.7, -0.1))


def hammer():
    """A running overhead slam in both hands: lifted high on the last strides and slammed down, carried by the run."""
    gather = {"rightArm": {"pitch": -3.0, "yaw": -0.1}, "leftArm": {"pitch": -3.0, "yaw": 0.1}, "rightItem": {"pitch": 0.6},
              "torso": {"pitch": -0.3}, "head": {"pitch": -0.1}, "rightLeg": {"pitch": -0.6}, "leftLeg": {"pitch": 0.5}}
    strike = {"rightArm": {"pitch": -0.6, "z": -1.6}, "leftArm": {"pitch": -0.6, "z": -1.6}, "rightItem": {"pitch": -0.4},
              "torso": {"pitch": 0.65}, "head": {"pitch": 0.3}, "rightLeg": {"pitch": 0.5}, "leftLeg": {"pitch": -0.6},
              "body": {"y": -0.15, "pitch": 0.2}}
    follow = {"rightArm": {"pitch": -0.3}, "leftArm": {"pitch": -0.3}, "torso": {"pitch": 0.7}, "body": {"y": -0.2}}
    sprint("sprint_hammer", "Sprint attack, hammer: a running two-handed slam", gather, strike, follow, TWO_HAND_GUARD)


def staff():
    """The vault: the staff planted ahead, the body swung round it feet first, and a swing as the feet land."""
    gather = {"rightArm": {"pitch": -1.6, "yaw": 0.1, "z": -1.4}, "leftArm": {"pitch": -1.8, "yaw": -0.1, "z": -1.4},
              "rightItem": {"pitch": 1.2}, "torso": {"pitch": -0.3}, "rightLeg": {"pitch": -0.9}, "leftLeg": {"pitch": -1.1},
              "body": {"y": 0.2, "pitch": -0.35}}
    rise = [(6, "EASEOUTQUAD", {"rightLeg": {"pitch": -1.5}, "leftLeg": {"pitch": -1.4}, "torso": {"pitch": -0.5},
                                "body": {"y": 0.7, "pitch": -0.6}})]
    strike = {"rightArm": {"pitch": -1.4, "yaw": -0.7, "z": -1.8}, "leftArm": {"pitch": -1.2, "yaw": -0.4},
              "rightItem": {"pitch": 0.0, "roll": 0.6}, "torso": {"pitch": 0.2, "yaw": -0.6}, "rightLeg": {"pitch": 0.3},
              "leftLeg": {"pitch": -0.4}, "body": {"y": 0.05, "pitch": 0.1}}
    follow = {"rightArm": {"yaw": -1.0}, "torso": {"yaw": -0.8}, "body": {"y": 0}}
    sprint("sprint_staff", "Sprint attack, staff: a vault off the staff and a swing on landing", gather, strike, follow,
           TWO_HAND_GUARD, between=rise)


def polearm():
    """A running thrust, then the blade hooked back across on the way out."""
    gather = {"rightArm": {"pitch": -0.9, "yaw": 0.2, "z": 1.0}, "leftArm": {"pitch": -1.2, "yaw": -0.3, "z": -0.6},
              "torso": {"pitch": 0.2, "yaw": 0.5}, "rightLeg": {"pitch": -0.5}, "leftLeg": {"pitch": 0.5}}
    strike = {"rightArm": {"pitch": -1.5, "z": -2.6}, "leftArm": {"pitch": -1.5, "z": -2.8}, "torso": {"pitch": 0.35, "yaw": 0.2},
              "rightLeg": {"pitch": 0.6}, "leftLeg": {"pitch": -0.8, "z": -1.6}, "body": {"pitch": 0.2}}
    follow = {"rightArm": {"pitch": -1.3, "yaw": 0.6, "z": -1.2}, "leftArm": {"pitch": -1.2, "yaw": 0.6},
              "torso": {"yaw": 0.7}, "body": {"pitch": 0.1}}
    sprint("sprint_polearm", "Sprint attack, polearm: a running thrust and a hook back across", gather, strike, follow,
           TWO_HAND_GUARD)


def polehammer():
    """A running thrust with the spike, both hands driving it home."""
    gather = {"rightArm": {"pitch": -1.0, "z": 1.2}, "leftArm": {"pitch": -1.3, "z": -0.4}, "torso": {"pitch": 0.2, "yaw": 0.45},
              "rightLeg": {"pitch": -0.5}, "leftLeg": {"pitch": 0.5}}
    strike = {"rightArm": {"pitch": -1.45, "z": -2.8}, "leftArm": {"pitch": -1.5, "z": -3.0}, "torso": {"pitch": 0.4, "yaw": 0.15},
              "rightLeg": {"pitch": 0.6}, "leftLeg": {"pitch": -0.9, "z": -1.8}, "body": {"pitch": 0.25}}
    follow = {"rightArm": {"pitch": -1.4, "z": -2.2}, "torso": {"pitch": 0.3}, "body": {"pitch": 0.15}}
    sprint("sprint_polehammer", "Sprint attack, polehammer: a running thrust with the spike", gather, strike, follow,
           TWO_HAND_GUARD)


def spear():
    """The charging thrust: braced low, the spear tucked under the arm, the whole run behind the point."""
    gather = {"rightArm": {"pitch": -0.9, "yaw": 0.2, "z": 0.4}, "leftArm": {"pitch": -1.3, "yaw": -0.2, "z": -1.2},
              "torso": {"pitch": 0.45, "yaw": 0.3}, "head": {"pitch": -0.3}, "rightLeg": {"pitch": -0.6},
              "leftLeg": {"pitch": 0.6}, "body": {"y": -0.15, "pitch": 0.25}}
    strike = {"rightArm": {"pitch": -1.35, "z": -2.2}, "leftArm": {"pitch": -1.45, "z": -2.8}, "torso": {"pitch": 0.5, "yaw": 0.1},
              "head": {"pitch": -0.35}, "rightLeg": {"pitch": 0.8}, "leftLeg": {"pitch": -0.9, "z": -1.6},
              "body": {"y": -0.2, "pitch": 0.3}}
    follow = {"rightArm": {"pitch": -1.3}, "torso": {"pitch": 0.4}, "body": {"y": -0.1, "pitch": 0.2}}
    sprint("sprint_spear", "Sprint attack, spear: a charging thrust braced low", gather, strike, follow, TWO_HAND_GUARD)


# --- the powers, bare-handed ------------------------------------------------------------------------------------------

def palm(name, description, two_hands, lift=0.0, low=False):
    """A running palm or fist thrust, one hand or two, off a hop (`lift`) or dropped low."""
    gather = {"rightArm": {"pitch": -0.5, "yaw": 0.3, "z": 1.0}, "leftArm": {"pitch": -0.5 if two_hands else -1.4, "yaw": -0.3,
                                                                               "z": 1.0 if two_hands else -0.8},
              "torso": {"pitch": 0.15, "yaw": 0.0 if two_hands else -0.4}, "rightLeg": {"pitch": -0.5}, "leftLeg": {"pitch": 0.6},
              "body": {"y": -0.2 if low else 0.1}}
    strike = {"rightArm": {"pitch": -1.6, "yaw": -0.1 if two_hands else 0.0, "z": -3.0},
              "leftArm": {"pitch": -1.6 if two_hands else -0.6, "yaw": 0.1 if two_hands else 0.3, "z": -3.0 if two_hands else 0.0},
              "torso": {"pitch": 0.35, "yaw": 0.0 if two_hands else 0.45}, "rightLeg": {"pitch": 0.6},
              "leftLeg": {"pitch": -0.8, "z": -1.4}, "body": {"y": -0.15 if low else lift * 0.3, "pitch": 0.2}}
    follow = {"rightArm": {"pitch": -1.5, "z": -2.4}, "torso": {"pitch": 0.3}, "body": {"y": 0}}
    sprint(name, description, gather, strike, follow, BARE_GUARD, between=leap(lift) if lift > 0 else None)


def kick(name, description, height, feet_first=False, spin=False):
    """A running kick off one foot (or both, feet first), `height` blocks up; `spin` turns the body round into it."""
    gather = {"rightArm": {"pitch": -1.2, "yaw": -0.3}, "leftArm": {"pitch": -1.2, "yaw": 0.3}, "torso": {"pitch": -0.1},
              "rightLeg": {"pitch": 0.6}, "leftLeg": {"pitch": -0.5}, "body": {"y": 0.15, "yaw": 0.0}}
    rise = [(6, "EASEOUTQUAD", {"body": {"y": height, "pitch": -0.4 if feet_first else 0.0, "yaw": 3.14 if spin else 0.0}})]
    strike = {"rightArm": {"pitch": -0.4, "roll": 0.6}, "leftArm": {"pitch": -0.4, "roll": -0.6},
              "torso": {"pitch": -0.35 if feet_first else -0.15, "yaw": 0.4 if not feet_first else 0.0},
              "rightLeg": {"pitch": -1.6, "z": -2.0}, "leftLeg": {"pitch": -1.6 if feet_first else 0.4},
              "body": {"y": height * 0.8, "pitch": -0.5 if feet_first else -0.1, "yaw": 6.28 if spin else 0.0}}
    follow = {"rightLeg": {"pitch": -0.8}, "leftLeg": {"pitch": 0.0}, "body": {"y": height * 0.3, "pitch": 0.0}}
    # (a whole turn snaps back to none in the same instant, as combat_animations' spins do)
    after = [snap(11, {"body": {"yaw": 0.0}})] if spin else None
    sprint(name, description, gather, strike, follow, BARE_GUARD, between=rise, after=after)


def arsenal():
    """Running in with both hands crossed at the shoulders, a conjured cross cut flung out with both."""
    gather = {"rightArm": {"pitch": -2.2, "yaw": 0.7, "roll": 0.4}, "leftArm": {"pitch": -2.2, "yaw": -0.7, "roll": -0.4},
              "torso": {"pitch": -0.1}, "rightLeg": {"pitch": -0.5}, "leftLeg": {"pitch": 0.6}}
    strike = {"rightArm": {"pitch": -0.8, "yaw": -0.6, "roll": -0.3, "z": -1.6}, "leftArm": {"pitch": -0.8, "yaw": 0.6, "roll": 0.3,
                                                                                         "z": -1.6},
              "torso": {"pitch": 0.35}, "rightLeg": {"pitch": 0.6}, "leftLeg": {"pitch": -0.7}, "body": {"pitch": 0.2}}
    follow = {"rightArm": {"pitch": -0.5, "yaw": -0.9}, "leftArm": {"pitch": -0.5, "yaw": 0.9}, "torso": {"pitch": 0.3}}
    sprint("sprint_arsenal", "Sprint attack, Arsenal: a conjured cross cut on the run", gather, strike, follow, BARE_GUARD)


def chrono():
    palm("sprint_chrono", "Sprint attack, Chrono: a blink step in and a palm strike", False, low=True)


def cryo():
    """A slide in on ice, feet first, kicking the foe's legs out."""
    gather = {"rightArm": {"pitch": 0.4, "roll": 0.5}, "leftArm": {"pitch": -0.3, "roll": -0.8}, "torso": {"pitch": -0.5},
              "rightLeg": {"pitch": -1.3}, "leftLeg": {"pitch": -0.4}, "body": {"y": -0.5, "pitch": -0.4}}
    strike = {"rightLeg": {"pitch": -1.55, "z": -1.6}, "leftLeg": {"pitch": -0.9}, "torso": {"pitch": -0.6},
              "body": {"y": -0.6, "pitch": -0.5}}
    follow = {"rightLeg": {"pitch": -1.2}, "body": {"y": -0.4, "pitch": -0.3}}
    sprint("sprint_cryo", "Sprint attack, Cryo: a slide in on ice, feet first at the legs", gather, strike, follow, BARE_GUARD)


def darktide():
    """A low diving tackle, both arms out to wrap the foe."""
    gather = {"rightArm": {"pitch": -1.4, "yaw": -0.4}, "leftArm": {"pitch": -1.4, "yaw": 0.4}, "torso": {"pitch": 0.5},
              "rightLeg": {"pitch": 0.6}, "leftLeg": {"pitch": -0.4}, "body": {"y": -0.1, "pitch": 0.3}}
    strike = {"rightArm": {"pitch": -1.5, "yaw": 0.4, "z": -2.0}, "leftArm": {"pitch": -1.5, "yaw": -0.4, "z": -2.0},
              "torso": {"pitch": 0.7}, "rightLeg": {"pitch": 0.9}, "leftLeg": {"pitch": 0.6}, "body": {"y": 0.05, "pitch": 0.6}}
    follow = {"torso": {"pitch": 0.6}, "body": {"y": -0.1, "pitch": 0.4}}
    sprint("sprint_darktide", "Sprint attack, Darktide: a low diving tackle", gather, strike, follow, BARE_GUARD)


def gravity():
    """A leap, both fists raised together, brought down on the foe as a hammer."""
    gather = {"rightArm": {"pitch": -3.0, "yaw": -0.2}, "leftArm": {"pitch": -3.0, "yaw": 0.2}, "torso": {"pitch": -0.25},
              "rightLeg": {"pitch": 0.5}, "leftLeg": {"pitch": -0.7}, "body": {"y": 0.15}}
    strike = {"rightArm": {"pitch": -0.6, "yaw": -0.25, "z": -1.4}, "leftArm": {"pitch": -0.6, "yaw": 0.25, "z": -1.4},
              "torso": {"pitch": 0.6}, "rightLeg": {"pitch": -0.5}, "leftLeg": {"pitch": 0.6}, "body": {"y": -0.2, "pitch": 0.2}}
    follow = {"torso": {"pitch": 0.65}, "body": {"y": -0.3}}
    sprint("sprint_gravity", "Sprint attack, Gravity: a leap and both fists hammered down", gather, strike, follow,
           BARE_GUARD, between=leap(0.75))


def handofgod():
    palm("sprint_handofgod", "Sprint attack, Hand of God: both open palms thrust out on the run", True, lift=0.2)


def resonance():
    """Running in with the hands wide, clapped together at the foe's head."""
    gather = {"rightArm": {"pitch": -1.4, "yaw": 0.9, "roll": 0.6}, "leftArm": {"pitch": -1.4, "yaw": -0.9, "roll": -0.6},
              "torso": {"pitch": 0.1}, "rightLeg": {"pitch": -0.5}, "leftLeg": {"pitch": 0.6}}
    strike = {"rightArm": {"pitch": -1.6, "yaw": -0.25, "z": -2.0}, "leftArm": {"pitch": -1.6, "yaw": 0.25, "z": -2.0},
              "torso": {"pitch": 0.3}, "rightLeg": {"pitch": 0.6}, "leftLeg": {"pitch": -0.7}, "body": {"pitch": 0.2}}
    follow = {"torso": {"pitch": 0.25}}
    sprint("sprint_resonance", "Sprint attack, Resonance: a running clap at the head", gather, strike, follow, BARE_GUARD)


def smoke():
    kick("sprint_smoke", "Sprint attack, Smoke: a spinning back kick off the run", 0.35, spin=True)


def web():
    kick("sprint_web", "Sprint attack, Web: a leaping dropkick, both feet", 0.6, feet_first=True)


def wind():
    kick("sprint_wind", "Sprint attack, Wind: a flying side kick", 0.7)


def xenoform():
    """A pounce: down low on all fours' worth of crouch, then sprung at the foe claws first."""
    gather = {"rightArm": {"pitch": -0.4, "roll": 0.4}, "leftArm": {"pitch": -0.4, "roll": -0.4}, "torso": {"pitch": 0.7},
              "rightLeg": {"pitch": -0.7}, "leftLeg": {"pitch": 0.5}, "body": {"y": -0.35, "pitch": 0.4}}
    strike = {"rightArm": {"pitch": -1.9, "yaw": -0.3, "z": -2.0}, "leftArm": {"pitch": -1.9, "yaw": 0.3, "z": -2.0},
              "torso": {"pitch": 0.3}, "rightLeg": {"pitch": 0.7}, "leftLeg": {"pitch": 0.5}, "body": {"y": 0.3, "pitch": 0.3}}
    follow = {"rightArm": {"pitch": -0.9}, "leftArm": {"pitch": -0.9}, "body": {"y": 0, "pitch": 0.2}}
    sprint("sprint_xenoform", "Sprint attack, Xenoform: a pounce, claws first", gather, strike, follow, BARE_GUARD,
           between=leap(0.2, 0.4))


def zfighter():
    """The rushing elbow: the right elbow driven forward as the body crashes in behind it."""
    gather = {"rightArm": {"pitch": -1.5, "yaw": 0.4, "roll": 0.9, "z": 0.8}, "leftArm": {"pitch": -1.4, "yaw": -0.3},
              "torso": {"pitch": 0.2, "yaw": -0.5}, "rightLeg": {"pitch": -0.5}, "leftLeg": {"pitch": 0.6}}
    strike = {"rightArm": {"pitch": -1.6, "yaw": -0.6, "roll": 1.2, "z": -1.4}, "leftArm": {"pitch": -0.6, "yaw": 0.3},
              "torso": {"pitch": 0.35, "yaw": 0.6}, "rightLeg": {"pitch": 0.6}, "leftLeg": {"pitch": -0.8, "z": -1.4},
              "body": {"pitch": 0.25}}
    follow = {"torso": {"pitch": 0.3, "yaw": 0.65}}
    sprint("sprint_zfighter", "Sprint attack, Z Fighter: a rushing elbow", gather, strike, follow, BARE_GUARD)


# --- the fighting styles -----------------------------------------------------------------------------------------------

def sword_technique():
    """The Z Fighter's sword: a dash past the foe with a two-handed draw cut, the body turned through it."""
    gather = {"rightArm": {"pitch": -0.9, "yaw": 0.8, "z": 1.0}, "leftArm": {"pitch": -0.8, "yaw": 0.7}, "torso": {"yaw": 0.9, "pitch": 0.3},
              "rightLeg": {"pitch": -0.6}, "leftLeg": {"pitch": 0.6}, "body": {"y": -0.15, "pitch": 0.2}}
    strike = {"rightArm": {"pitch": -1.5, "yaw": -1.0, "z": -2.4}, "leftArm": {"pitch": -1.3, "yaw": -0.6},
              "torso": {"yaw": -0.9, "pitch": 0.35}, "rightLeg": {"pitch": 0.7}, "leftLeg": {"pitch": -0.9, "z": -1.8},
              "body": {"y": -0.2, "pitch": 0.3, "yaw": -0.3}}
    follow = {"rightArm": {"yaw": -1.4}, "torso": {"yaw": -1.1}, "body": {"y": -0.1, "yaw": -0.4}}
    sprint("sprint_sword_technique", "Sprint attack, Sword Technique: a dashing draw cut", gather, strike, follow,
           TWO_HAND_GUARD)


def bayonet():
    """The bayonet charge: the musket levelled at the hip, run home point first."""
    gather = {"rightArm": {"pitch": -0.8, "yaw": 0.1, "z": 1.0}, "leftArm": {"pitch": -1.2, "yaw": -0.2, "z": -1.0},
              "torso": {"pitch": 0.35, "yaw": 0.35}, "rightLeg": {"pitch": -0.6}, "leftLeg": {"pitch": 0.6},
              "body": {"y": -0.1, "pitch": 0.2}}
    strike = {"rightArm": {"pitch": -1.3, "z": -2.0}, "leftArm": {"pitch": -1.45, "z": -2.8}, "torso": {"pitch": 0.45, "yaw": 0.1},
              "rightLeg": {"pitch": 0.8}, "leftLeg": {"pitch": -0.9, "z": -1.6}, "body": {"y": -0.15, "pitch": 0.3}}
    follow = {"rightArm": {"pitch": -1.25}, "torso": {"pitch": 0.4}, "body": {"y": -0.05, "pitch": 0.2}}
    sprint("sprint_bayonet", "Sprint attack, bayonet: the charge, point first", gather, strike, follow, TWO_HAND_GUARD)


WEAPONS = (dagger, claw, claw_one, fist, fist_knee, fist_shoulder, sword, katana, ninjato, rapier, greatsword, axe, mace,
           hammer, staff, polearm, polehammer, spear)
POWERS = (arsenal, chrono, cryo, darktide, gravity, handofgod, resonance, smoke, web, wind, xenoform, zfighter)
STYLES = (sword_technique, bayonet)


def main():
    for make in WEAPONS + POWERS + STYLES:
        make()


if __name__ == "__main__":
    main()

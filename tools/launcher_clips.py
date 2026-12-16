"""Writes the launchers' own clips: one rising blow for each kind of weapon, each power bare-handed and each fighting
style that throws the string its own way (Shift + attack in combat mode).

    python -I tools/launcher_clips.py

Andy (2026-12-12): "change the launcher to a buffered crouch (shift) + attack, like deepwoken does it, so there is an
animated unique launcher attack per weapon or power". Each clip is the Emotecraft JSON Better Combat plays, written the
way tools/combat_animations.py writes ours (and with its helpers): the blow lands at tick 8 of 20, so it peaks at 0.4
of the swing (`combat.Launchers#PEAK`). Every one starts low, drops the weight into the knees and comes up through the
foe, so the foe goes up with it. The picks (2026-12-13): every weapon kind (13), every power bare-handed (12) and the
fighting styles (Boxing, the katana forms, Sword Technique, the bayonet musket) get their own; the Great Ape's is a pose
of his own model (`ApeMoves.LAUNCH`), not a clip. Vanilla+ (Kitchen) has the same thirteen weapon launchers (the picks:
"Vanilla+ gets the same input and weapon launchers"), written again into Kitchen's own folder for its string
(Kitchen pw/combat/StringMoves).
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import combat_animations  # noqa: E402
from combat_animations import TURN, STANCE_REST, animation, hold, spin, snap  # noqa: E402

KITCHEN_ANIMS = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "kitchen", "src", "main",
                             "resources", "assets", "jaymoskitchen", "player_animations")

HIT, END, STOP = 8, 20, 26

# the guard everything settles back into: one hand, or two on the haft
ONE_HAND_GUARD = {"rightArm": {"pitch": -1.66, "yaw": 0.31, "roll": 0.0, "x": -5.03, "y": 2.3, "z": -2.09},
                  "rightItem": {"pitch": 0, "yaw": 0, "roll": 0},
                  "leftArm": {"pitch": -1.0, "yaw": 0.3, "roll": 0.0, "x": 5, "y": 2, "z": 0.0},
                  "torso": {"yaw": 0.3, "pitch": -0.12, "roll": 0}, "head": {"pitch": 0.0, "yaw": 0.0}, **STANCE_REST}
TWO_HAND_GUARD = {"rightArm": {"pitch": -1.1, "yaw": -0.2, "roll": 0, "x": -5, "y": 2, "z": -1.0},
                  "leftArm": {"pitch": -1.0, "yaw": 0.4, "roll": 0.4, "x": 5, "y": 2, "z": -1.5},
                  "rightItem": {"pitch": 0, "yaw": 0, "roll": 0},
                  "torso": {"yaw": 0, "pitch": 0, "roll": 0}, "head": {"pitch": 0.0, "yaw": 0.0}, **STANCE_REST}
BARE_GUARD = {"rightArm": {"pitch": -1.2, "yaw": 0.25, "roll": 0.1, "x": -5, "y": 2, "z": -0.8},
              "leftArm": {"pitch": -1.35, "yaw": -0.2, "roll": -0.1, "x": 5, "y": 2, "z": -1.0},
              "rightItem": {"pitch": 0, "yaw": 0, "roll": 0},
              "torso": {"yaw": 0.15, "pitch": -0.05, "roll": 0}, "head": {"pitch": 0.0, "yaw": 0.0}, **STANCE_REST}


def launcher(name, description, coil, strike, follow, guard, before=None, after=None):
    """Coiled low by tick 4, held a moment, up through the foe at tick 8, carried on high, then back to `guard`.
    `before` and `after` add frames (a twirl before the blow, a spin after it)."""
    frames = [(4, "EASEOUTQUAD", coil), (6, "EASEINOUTQUAD", hold(*coil.keys()))]
    if before:
        frames = [(4, "EASEOUTQUAD", coil)] + before
    frames.append((HIT, "EASEINQUAD", strike))
    frames.append((11, "EASEOUTQUAD", follow))
    if after:
        frames += after
    frames.append((END, "EASEINOUTQUAD", guard))
    animation(name, description, HIT - 2, END, STOP, frames)


# --- the weapons ----------------------------------------------------------------------------------------------------

def dagger():
    """Reverse grip: the knife flipped point-down in a crouch, then driven straight up under the chin, the off hand
    shoving the foe's arm aside."""
    coil = {"rightArm": {"pitch": -0.35, "yaw": 0.3, "roll": 0.25, "z": 0.4}, "rightItem": {"pitch": 3.14},
            "leftArm": {"pitch": -1.1, "yaw": -0.3, "roll": -0.2, "z": -0.8},
            "torso": {"pitch": -0.35, "yaw": -0.25}, "head": {"pitch": 0.3},
            "rightLeg": {"pitch": 0.5}, "leftLeg": {"pitch": -0.55, "z": -0.6}}
    strike = {"rightArm": {"pitch": -2.6, "yaw": 0.15, "roll": 0.05, "z": -2.2}, "rightItem": {"pitch": 3.14},
              "leftArm": {"pitch": -1.3, "yaw": 0.75, "roll": -0.4, "z": -0.6},
              "torso": {"pitch": 0.15, "yaw": 0.25}, "head": {"pitch": -0.45},
              "rightLeg": {"pitch": 0.2}, "leftLeg": {"pitch": -0.2, "z": -0.3}}
    follow = {"rightArm": {"pitch": -2.85, "z": -2.0}, "torso": {"pitch": 0.25}, "head": {"pitch": -0.55}}
    launcher("launcher_dagger", "Launcher, dagger: reverse grip, driven up under the chin", coil, strike, follow, ONE_HAND_GUARD)


def claw():
    """Both claws low and wide, crouched, then raked up together through the foe and crossed overhead."""
    coil = {"rightArm": {"pitch": -0.25, "yaw": 0.2, "roll": 0.7, "z": 0.6},
            "leftArm": {"pitch": -0.25, "yaw": -0.2, "roll": -0.7, "z": 0.6},
            "torso": {"pitch": -0.45}, "head": {"pitch": 0.35},
            "rightLeg": {"pitch": 0.45}, "leftLeg": {"pitch": -0.45}}
    strike = {"rightArm": {"pitch": -2.35, "yaw": -0.35, "roll": 0.1, "z": -2.0},
              "leftArm": {"pitch": -2.35, "yaw": 0.35, "roll": -0.1, "z": -2.0},
              "torso": {"pitch": 0.1}, "head": {"pitch": -0.35},
              "rightLeg": {"pitch": 0.1}, "leftLeg": {"pitch": -0.15}}
    follow = {"rightArm": {"pitch": -3.0, "yaw": -0.55}, "leftArm": {"pitch": -3.0, "yaw": 0.55},
              "torso": {"pitch": 0.25}, "head": {"pitch": -0.5}}
    launcher("launcher_claw", "Launcher, claws: both raked up from low and wide", coil, strike, follow, BARE_GUARD)


def fist():
    """A rising uppercut: dropped deep with the right fist at the hip, then the legs drive up through it."""
    coil = {"rightArm": {"pitch": -0.2, "yaw": 0.1, "roll": 0.35, "z": 0.8},
            "leftArm": {"pitch": -1.5, "yaw": -0.35, "roll": -0.1, "z": -1.2},
            "torso": {"pitch": -0.5, "yaw": -0.45}, "head": {"pitch": 0.4, "yaw": 0.3},
            "rightLeg": {"pitch": 0.55}, "leftLeg": {"pitch": -0.5, "z": -0.8}}
    strike = {"rightArm": {"pitch": -2.75, "yaw": 0.25, "roll": -0.1, "z": -2.4},
              "leftArm": {"pitch": -0.8, "yaw": -0.2, "roll": -0.15, "z": 0.2},
              "torso": {"pitch": 0.2, "yaw": 0.4}, "head": {"pitch": -0.4, "yaw": -0.2},
              "rightLeg": {"pitch": 0.1}, "leftLeg": {"pitch": -0.2, "z": -0.3}}
    follow = {"rightArm": {"pitch": -2.95, "z": -2.2}, "torso": {"pitch": 0.3, "yaw": 0.5}, "head": {"pitch": -0.5}}
    launcher("launcher_fist", "Launcher, fists: a rising uppercut off the legs", coil, strike, follow, BARE_GUARD)


def sword():
    """One hand: the blade trailing low behind the right foot, a step in, and a cut rising up the foe's front to high
    over the head."""
    coil = {"rightArm": {"pitch": 0.25, "yaw": 0.45, "roll": 0.3, "z": 1.2}, "rightItem": {"pitch": -0.6},
            "leftArm": {"pitch": -1.2, "yaw": -0.3, "roll": -0.1, "z": -1.0},
            "torso": {"yaw": -0.6, "pitch": -0.35}, "head": {"yaw": 0.45, "pitch": 0.3},
            "rightLeg": {"pitch": 0.45, "yaw": -0.2}, "leftLeg": {"pitch": -0.4}}
    strike = {"rightArm": {"pitch": -2.2, "yaw": -0.1, "roll": 0.0, "z": -2.4}, "rightItem": {"pitch": -0.1},
              "leftArm": {"pitch": -0.6, "yaw": 0.4, "roll": -0.3},
              "torso": {"yaw": 0.2, "pitch": 0.05}, "head": {"yaw": -0.1, "pitch": -0.35},
              "rightLeg": {"pitch": -0.3, "yaw": 0}, "leftLeg": {"pitch": 0.15, "z": -0.5}}
    follow = {"rightArm": {"pitch": -3.0, "yaw": -0.3}, "rightItem": {"pitch": 0.5},
              "torso": {"yaw": 0.3, "pitch": 0.25}, "head": {"pitch": -0.5}}
    launcher("launcher_sword", "Launcher, sword: a step in and a cut rising from behind the foot", coil, strike, follow,
             ONE_HAND_GUARD)


def rapier():
    """A low lunge, the point under the foe's guard, then the wrist flicks the point straight up as the body rises."""
    coil = {"rightArm": {"pitch": -0.9, "yaw": 0.3, "roll": 0.1, "z": -2.6}, "rightItem": {"pitch": -0.25},
            "leftArm": {"pitch": -0.9, "yaw": -0.6, "roll": -1.1, "z": 1.0},
            "torso": {"pitch": -0.55, "yaw": 0.6}, "head": {"pitch": 0.5, "yaw": -0.5},
            "rightLeg": {"pitch": -0.85, "z": -2.2}, "leftLeg": {"pitch": 0.6}}
    strike = {"rightArm": {"pitch": -1.95, "yaw": 0.25, "roll": 0.0, "z": -3.0}, "rightItem": {"pitch": -1.2},
              "leftArm": {"pitch": -1.6, "yaw": -0.4, "roll": -1.0},
              "torso": {"pitch": -0.1, "yaw": 0.5}, "head": {"pitch": -0.3, "yaw": -0.45},
              "rightLeg": {"pitch": -0.6, "z": -1.6}, "leftLeg": {"pitch": 0.35}}
    follow = {"rightArm": {"pitch": -2.5, "z": -2.6}, "rightItem": {"pitch": -1.45}, "torso": {"pitch": 0.1},
              "head": {"pitch": -0.45}}
    launcher("launcher_rapier", "Launcher, rapier: a low lunge, then the point flicked straight up", coil, strike, follow,
             ONE_HAND_GUARD)


def greatsword():
    """Both hands: the blade dragged low behind on the right, the body wound away, then heaved up in one great arc to
    high over the left shoulder, the heels coming up with it."""
    coil = {"rightArm": {"pitch": 0.35, "yaw": 0.55, "roll": 0.2, "z": 1.6},
            "leftArm": {"pitch": 0.2, "yaw": 0.75, "roll": 0.5, "x": 3.8, "z": 1.0}, "rightItem": {"pitch": -0.8},
            "torso": {"yaw": 0.75, "pitch": -0.5}, "head": {"yaw": -0.6, "pitch": 0.4},
            "rightLeg": {"pitch": 0.6, "yaw": 0.25}, "leftLeg": {"pitch": -0.45, "yaw": 0.25}}
    strike = {"rightArm": {"pitch": -1.9, "yaw": -0.25, "roll": 0.1, "z": -2.2},
              "leftArm": {"pitch": -1.8, "yaw": 0.45, "roll": 0.4, "z": -2.5}, "rightItem": {"pitch": -0.35},
              "torso": {"yaw": -0.1, "pitch": 0.0}, "head": {"yaw": 0.0, "pitch": -0.3},
              "rightLeg": {"pitch": -0.2, "yaw": 0}, "leftLeg": {"pitch": 0.05, "yaw": 0}}
    follow = {"rightArm": {"pitch": -2.75, "yaw": -0.5}, "leftArm": {"pitch": -2.6, "yaw": 0.75},
              "rightItem": {"pitch": 0.6}, "torso": {"yaw": -0.45, "pitch": 0.35}, "head": {"pitch": -0.5}}
    launcher("launcher_greatsword", "Launcher, greatsword: dragged low behind and heaved up in one arc", coil, strike,
             follow, TWO_HAND_GUARD, after=[(14, "EASEOUTQUAD", hold("rightArm", "leftArm", "torso"))])


def axe():
    """The beard of the axe hooked low under the foe, then the arm and the back pull it up and over, a step back."""
    coil = {"rightArm": {"pitch": -0.45, "yaw": -0.2, "roll": -0.3, "z": -1.4}, "rightItem": {"pitch": -1.3, "yaw": 0.4},
            "leftArm": {"pitch": -0.9, "yaw": 0.25, "roll": 0.2, "z": -0.6},
            "torso": {"pitch": -0.55, "yaw": 0.15}, "head": {"pitch": 0.45},
            "rightLeg": {"pitch": 0.2}, "leftLeg": {"pitch": -0.6, "z": -0.8}}
    strike = {"rightArm": {"pitch": -1.65, "yaw": 0.05, "roll": 0.1, "z": -1.2}, "rightItem": {"pitch": 0.35, "yaw": 0.2},
              "leftArm": {"pitch": -0.5, "yaw": 0.1, "roll": 0.3},
              "torso": {"pitch": 0.2, "yaw": 0.05}, "head": {"pitch": -0.3},
              "rightLeg": {"pitch": 0.45}, "leftLeg": {"pitch": -0.15, "z": 0}}
    follow = {"rightArm": {"pitch": -2.6, "z": 0.4}, "rightItem": {"pitch": 1.0}, "torso": {"pitch": 0.4},
              "head": {"pitch": -0.45}, "rightLeg": {"pitch": 0.55}}
    launcher("launcher_axe", "Launcher, axe: the beard hooked under the foe and pulled up and over", coil, strike, follow,
             ONE_HAND_GUARD)


def mace():
    """An underhand scoop: the head swung back between the feet, then pitched up through the foe like a bowler's arm."""
    coil = {"rightArm": {"pitch": 0.75, "yaw": 0.1, "roll": 0.05, "z": 1.8}, "rightItem": {"pitch": 0.4},
            "leftArm": {"pitch": -0.9, "yaw": -0.35, "roll": -0.25},
            "torso": {"pitch": -0.6, "yaw": -0.2}, "head": {"pitch": 0.5},
            "rightLeg": {"pitch": 0.5}, "leftLeg": {"pitch": -0.5, "z": -0.7}}
    strike = {"rightArm": {"pitch": -1.75, "yaw": 0.0, "roll": 0.0, "z": -2.6}, "rightItem": {"pitch": -0.2},
              "leftArm": {"pitch": -0.2, "yaw": -0.2, "roll": -0.6},
              "torso": {"pitch": 0.0, "yaw": 0.15}, "head": {"pitch": -0.25},
              "rightLeg": {"pitch": -0.25, "z": -0.6}, "leftLeg": {"pitch": 0.1, "z": 0}}
    follow = {"rightArm": {"pitch": -2.7, "z": -2.0}, "rightItem": {"pitch": 0.4}, "torso": {"pitch": 0.3},
              "head": {"pitch": -0.45}}
    launcher("launcher_mace", "Launcher, mace: an underhand scoop from between the feet", coil, strike, follow, ONE_HAND_GUARD)


def hammer():
    """Both hands: the head down by the ground behind the right heel, a full squat, then swung up underhand and
    overhead like ringing a bell, the whole body standing up into it."""
    coil = {"rightArm": {"pitch": 0.6, "yaw": 0.35, "roll": 0.1, "z": 1.8},
            "leftArm": {"pitch": 0.45, "yaw": 0.55, "roll": 0.4, "x": 4.0, "z": 1.3}, "rightItem": {"pitch": 0.9},
            "torso": {"pitch": -0.75, "yaw": 0.4}, "head": {"pitch": 0.6, "yaw": -0.3},
            "rightLeg": {"pitch": 0.7}, "leftLeg": {"pitch": -0.7}}
    strike = {"rightArm": {"pitch": -1.6, "yaw": -0.1, "roll": 0.0, "z": -2.2},
              "leftArm": {"pitch": -1.55, "yaw": 0.35, "roll": 0.3, "z": -2.4}, "rightItem": {"pitch": -0.5},
              "torso": {"pitch": 0.05, "yaw": 0.0}, "head": {"pitch": -0.2, "yaw": 0.0},
              "rightLeg": {"pitch": 0.0}, "leftLeg": {"pitch": 0.0}}
    follow = {"rightArm": {"pitch": -3.0}, "leftArm": {"pitch": -2.95}, "rightItem": {"pitch": 0.2},
              "torso": {"pitch": 0.4}, "head": {"pitch": -0.6}}
    launcher("launcher_hammer", "Launcher, hammer: from a squat, swung up underhand like ringing a bell", coil, strike,
             follow, TWO_HAND_GUARD, after=[(14, "EASEOUTQUAD", hold("rightArm", "leftArm", "torso", "head"))])


def staff():
    """The staff planted low ahead, a twirl of the near end up under the foe as the body vaults round on it."""
    coil = {"rightArm": {"pitch": -0.9, "yaw": 0.2, "roll": 0.1, "z": -1.4},
            "leftArm": {"pitch": -0.6, "yaw": 0.4, "roll": 0.5, "z": -0.8}, "rightItem": {"pitch": -1.2, "roll": 0},
            "torso": {"pitch": -0.5, "yaw": -0.3}, "head": {"pitch": 0.4},
            "rightLeg": {"pitch": 0.45}, "leftLeg": {"pitch": -0.5}}
    strike = {"rightArm": {"pitch": -1.85, "yaw": -0.1, "roll": 0.0, "z": -1.8},
              "leftArm": {"pitch": -0.4, "yaw": 0.3, "roll": 0.3}, "rightItem": {"pitch": -1.2, "roll": TURN},
              "torso": {"pitch": 0.1, "yaw": 0.35}, "head": {"pitch": -0.3},
              "rightLeg": {"pitch": -0.2}, "leftLeg": {"pitch": 0.1}}
    twirl = spin(5, HIT, TURN, 3, "rightItem", "roll")
    follow = {"rightArm": {"pitch": -2.6}, "rightItem": {"pitch": -0.6, "roll": TURN}, "torso": {"pitch": 0.3},
              "head": {"pitch": -0.45}}
    launcher("launcher_staff", "Launcher, staff: planted low, the near end twirled up under the foe", coil, strike, follow,
             TWO_HAND_GUARD, before=twirl[:-1], after=[snap(12, {"rightItem": {"roll": 0}})])


def polearm():
    """The hook swept along the ground into the foe's legs, then levered up: the back hand drives down to the hip as
    the front hand lifts."""
    coil = {"rightArm": {"pitch": -0.7, "yaw": 0.5, "roll": 0.2, "z": -0.4},
            "leftArm": {"pitch": -0.55, "yaw": 0.7, "roll": 0.5, "z": -1.6}, "rightItem": {"pitch": -0.9, "yaw": -0.6},
            "torso": {"pitch": -0.45, "yaw": 0.55}, "head": {"pitch": 0.4, "yaw": -0.4},
            "rightLeg": {"pitch": 0.4, "yaw": 0.2}, "leftLeg": {"pitch": -0.45, "yaw": 0.2}}
    strike = {"rightArm": {"pitch": -0.3, "yaw": 0.2, "roll": 0.2, "z": 0.8},
              "leftArm": {"pitch": -2.2, "yaw": 0.3, "roll": 0.3, "z": -2.2}, "rightItem": {"pitch": -0.2, "yaw": -0.1},
              "torso": {"pitch": 0.15, "yaw": 0.1}, "head": {"pitch": -0.3, "yaw": 0},
              "rightLeg": {"pitch": 0.3, "yaw": 0}, "leftLeg": {"pitch": -0.1, "yaw": 0}}
    follow = {"rightArm": {"pitch": 0.1, "z": 1.2}, "leftArm": {"pitch": -2.7}, "rightItem": {"pitch": 0.3},
              "torso": {"pitch": 0.3}, "head": {"pitch": -0.45}}
    launcher("launcher_polearm", "Launcher, polearm: swept into the legs, then levered up", coil, strike, follow,
             TWO_HAND_GUARD)


def polehammer():
    """A short thrust low with the spike, then the shaft heaved up from the hips with both hands, the butt end down."""
    coil = {"rightArm": {"pitch": -0.8, "yaw": 0.1, "roll": 0.1, "z": -2.4},
            "leftArm": {"pitch": -0.85, "yaw": 0.35, "roll": 0.4, "z": -2.8}, "rightItem": {"pitch": -0.5},
            "torso": {"pitch": -0.55, "yaw": 0.25}, "head": {"pitch": 0.45, "yaw": -0.2},
            "rightLeg": {"pitch": 0.55}, "leftLeg": {"pitch": -0.65, "z": -1.0}}
    strike = {"rightArm": {"pitch": -1.3, "yaw": 0.0, "roll": 0.0, "z": -0.6},
              "leftArm": {"pitch": -2.25, "yaw": 0.3, "roll": 0.35, "z": -2.0}, "rightItem": {"pitch": -1.1},
              "torso": {"pitch": 0.2, "yaw": 0.15}, "head": {"pitch": -0.35, "yaw": 0},
              "rightLeg": {"pitch": 0.2}, "leftLeg": {"pitch": -0.25, "z": -0.4}}
    follow = {"rightArm": {"pitch": -1.6}, "leftArm": {"pitch": -2.75}, "rightItem": {"pitch": -1.4},
              "torso": {"pitch": 0.35}, "head": {"pitch": -0.5}}
    launcher("launcher_polehammer", "Launcher, polehammer: a low thrust, then the shaft heaved up from the hips", coil,
             strike, follow, TWO_HAND_GUARD)


def spear():
    """Driven in low under the ribs, then both arms lift the foe on the point like a pitchfork, leaning back."""
    coil = {"rightArm": {"pitch": -0.55, "yaw": 0.15, "roll": 0.1, "z": 0.4},
            "leftArm": {"pitch": -0.75, "yaw": 0.3, "roll": 0.3, "z": -2.0}, "rightItem": {"pitch": -1.35},
            "torso": {"pitch": -0.5, "yaw": 0.3}, "head": {"pitch": 0.45},
            "rightLeg": {"pitch": 0.5}, "leftLeg": {"pitch": -0.6, "z": -1.0}}
    strike = {"rightArm": {"pitch": -1.4, "yaw": 0.05, "roll": 0.0, "z": -1.0},
              "leftArm": {"pitch": -1.9, "yaw": 0.25, "roll": 0.25, "z": -2.4}, "rightItem": {"pitch": -1.9},
              "torso": {"pitch": 0.15, "yaw": 0.1}, "head": {"pitch": -0.35},
              "rightLeg": {"pitch": 0.25}, "leftLeg": {"pitch": -0.25, "z": -0.5}}
    follow = {"rightArm": {"pitch": -2.2}, "leftArm": {"pitch": -2.55}, "rightItem": {"pitch": -2.2},
              "torso": {"pitch": 0.4}, "head": {"pitch": -0.55}}
    launcher("launcher_spear", "Launcher, spear: driven in low and lifted on the point", coil, strike, follow, TWO_HAND_GUARD)


# --- the powers, bare-handed (with a weapon in hand a power uses that weapon's launcher) -----------------------------

def arsenal():
    """Pocket Arsenal: the right hand dips back behind the hip as if into a pocket and comes out in a rising backhand,
    the left hand flat out to steady."""
    coil = {"rightArm": {"pitch": 0.55, "yaw": -0.35, "roll": -0.2, "z": 1.4},
            "leftArm": {"pitch": -1.3, "yaw": -0.4, "roll": -0.2, "z": -1.0},
            "torso": {"pitch": -0.4, "yaw": 0.55}, "head": {"pitch": 0.35, "yaw": -0.45},
            "rightLeg": {"pitch": 0.45}, "leftLeg": {"pitch": -0.5, "z": -0.7}}
    strike = {"rightArm": {"pitch": -2.3, "yaw": 0.55, "roll": -0.35, "z": -2.0},
              "leftArm": {"pitch": -0.5, "yaw": -0.3, "roll": -0.5},
              "torso": {"pitch": 0.1, "yaw": -0.35}, "head": {"pitch": -0.35, "yaw": 0.2},
              "rightLeg": {"pitch": 0.0}, "leftLeg": {"pitch": -0.15, "z": -0.3}}
    follow = {"rightArm": {"pitch": -2.9, "yaw": 0.8}, "torso": {"pitch": 0.25, "yaw": -0.5}, "head": {"pitch": -0.5}}
    launcher("launcher_arsenal", "Launcher, Pocket Arsenal: drawn from the hip in a rising backhand", coil, strike, follow,
             BARE_GUARD)


def chrono():
    """Chronokinesis: both hands pressed together low like a clock at six, then split up into its hands, the right
    straight up at twelve and the left out at three."""
    coil = {"rightArm": {"pitch": -0.45, "yaw": -0.45, "roll": 0.1, "z": -0.6},
            "leftArm": {"pitch": -0.45, "yaw": 0.45, "roll": -0.1, "z": -0.6},
            "torso": {"pitch": -0.4}, "head": {"pitch": 0.4},
            "rightLeg": {"pitch": 0.35}, "leftLeg": {"pitch": -0.4}}
    strike = {"rightArm": {"pitch": -3.05, "yaw": 0.0, "roll": 0.0, "z": -1.6},
              "leftArm": {"pitch": -1.55, "yaw": -0.2, "roll": -1.35, "z": -0.4},
              "torso": {"pitch": 0.1}, "head": {"pitch": -0.4},
              "rightLeg": {"pitch": 0.05}, "leftLeg": {"pitch": -0.1}}
    follow = {"rightArm": {"pitch": -3.1}, "leftArm": {"roll": -1.5}, "torso": {"pitch": 0.2}, "head": {"pitch": -0.5}}
    launcher("launcher_chrono", "Launcher, Chronokinesis: hands together at six, split up to twelve and three", coil,
             strike, follow, BARE_GUARD, after=[(14, "EASEOUTQUAD", hold("rightArm", "leftArm"))])


def cryo():
    """Cryokinesis: down on one knee, the right palm flat on the ground as if pulling the ice up, then the palm driven
    up open with it."""
    coil = {"rightArm": {"pitch": -0.15, "yaw": 0.0, "roll": 0.1, "z": -0.4},
            "leftArm": {"pitch": -1.0, "yaw": -0.35, "roll": -0.2},
            "torso": {"pitch": -0.7, "y": 1.5}, "head": {"pitch": 0.5},
            "rightLeg": {"pitch": -1.2, "z": -1.0}, "leftLeg": {"pitch": 0.9, "z": 0.6}}
    strike = {"rightArm": {"pitch": -2.65, "yaw": 0.0, "roll": 0.0, "z": -2.2},
              "leftArm": {"pitch": -0.5, "yaw": -0.2, "roll": -0.4},
              "torso": {"pitch": 0.1, "y": 0}, "head": {"pitch": -0.45},
              "rightLeg": {"pitch": 0.0, "z": 0}, "leftLeg": {"pitch": 0.0, "z": 0}}
    follow = {"rightArm": {"pitch": -3.0}, "torso": {"pitch": 0.25}, "head": {"pitch": -0.55}}
    launcher("launcher_cryo", "Launcher, Cryokinesis: a palm on the ground, then driven up open", coil, strike, follow,
             BARE_GUARD)


def darktide():
    """Darktide: both arms swept low out to the right and rolled up and over to the left like a breaking wave."""
    coil = {"rightArm": {"pitch": -0.2, "yaw": 0.6, "roll": 0.5, "z": 0.8},
            "leftArm": {"pitch": -0.35, "yaw": 0.9, "roll": 0.3, "z": -0.6},
            "torso": {"pitch": -0.45, "yaw": 0.7}, "head": {"pitch": 0.35, "yaw": -0.5},
            "rightLeg": {"pitch": 0.45, "yaw": 0.2}, "leftLeg": {"pitch": -0.45, "yaw": 0.2}}
    strike = {"rightArm": {"pitch": -2.4, "yaw": -0.4, "roll": 0.0, "z": -2.0},
              "leftArm": {"pitch": -2.2, "yaw": -0.15, "roll": -0.3, "z": -2.0},
              "torso": {"pitch": 0.05, "yaw": -0.35}, "head": {"pitch": -0.35, "yaw": 0.25},
              "rightLeg": {"pitch": 0.0, "yaw": 0}, "leftLeg": {"pitch": -0.1, "yaw": 0}}
    follow = {"rightArm": {"pitch": -2.7, "yaw": -0.85}, "leftArm": {"pitch": -2.4, "yaw": -0.6},
              "torso": {"pitch": 0.2, "yaw": -0.6}, "head": {"pitch": -0.45}}
    launcher("launcher_darktide", "Launcher, Darktide: both arms rolled up and over like a breaking wave", coil, strike,
             follow, BARE_GUARD)


def gravity():
    """Gravity: the right palm pressed down at the floor in a heavy squat, then turned and lifted slowly up as if the
    foe weighed nothing, the left hand at the chest."""
    coil = {"rightArm": {"pitch": -0.8, "yaw": 0.0, "roll": 0.0, "z": -1.2},
            "leftArm": {"pitch": -1.6, "yaw": -0.7, "roll": -0.3, "z": -0.4},
            "torso": {"pitch": -0.55, "y": 1.2}, "head": {"pitch": 0.45},
            "rightLeg": {"pitch": 0.7}, "leftLeg": {"pitch": -0.7}}
    strike = {"rightArm": {"pitch": -2.0, "yaw": 0.0, "roll": 0.0, "z": -2.4},
              "leftArm": {"pitch": -1.6, "yaw": -0.7, "roll": -0.3},
              "torso": {"pitch": 0.0, "y": 0}, "head": {"pitch": -0.25},
              "rightLeg": {"pitch": 0.0}, "leftLeg": {"pitch": 0.0}}
    follow = {"rightArm": {"pitch": -2.9, "z": -2.0}, "torso": {"pitch": 0.15}, "head": {"pitch": -0.5}}
    launcher("launcher_gravity", "Launcher, Gravity: a palm pressed down, then lifted up as if the foe weighed nothing",
             coil, strike, follow, BARE_GUARD, after=[(15, "EASEOUTQUAD", hold("rightArm", "head"))])


def handofgod():
    """Hand of God: head bowed on one knee, then the open right hand thrown up to the sky as the body rises."""
    coil = {"rightArm": {"pitch": -0.3, "yaw": 0.1, "roll": 0.2, "z": 0.2},
            "leftArm": {"pitch": -0.3, "yaw": -0.1, "roll": -0.2, "z": 0.2},
            "torso": {"pitch": -0.6, "y": 1.6}, "head": {"pitch": 0.7},
            "rightLeg": {"pitch": -1.3, "z": -1.0}, "leftLeg": {"pitch": 1.0, "z": 0.6}}
    strike = {"rightArm": {"pitch": -3.1, "yaw": 0.05, "roll": 0.0, "z": -1.0},
              "leftArm": {"pitch": -0.2, "yaw": -0.1, "roll": -0.7},
              "torso": {"pitch": 0.2, "y": 0}, "head": {"pitch": -0.7},
              "rightLeg": {"pitch": 0.0, "z": 0}, "leftLeg": {"pitch": 0.0, "z": 0}}
    follow = {"rightArm": {"pitch": -3.14}, "torso": {"pitch": 0.3}, "head": {"pitch": -0.8}}
    launcher("launcher_handofgod", "Launcher, Hand of God: from one knee, the open hand thrown up to the sky", coil,
             strike, follow, BARE_GUARD, after=[(15, "EASEOUTQUAD", hold("rightArm", "head", "torso"))])


def resonance():
    """Resonance: both palms clapped together low, then pushed up and apart as the ring goes out."""
    coil = {"rightArm": {"pitch": -0.7, "yaw": -0.6, "roll": 0.0, "z": -1.0},
            "leftArm": {"pitch": -0.7, "yaw": 0.6, "roll": 0.0, "z": -1.0},
            "torso": {"pitch": -0.45}, "head": {"pitch": 0.35},
            "rightLeg": {"pitch": 0.4}, "leftLeg": {"pitch": -0.4}}
    strike = {"rightArm": {"pitch": -2.6, "yaw": 0.25, "roll": 0.35, "z": -2.2},
              "leftArm": {"pitch": -2.6, "yaw": -0.25, "roll": -0.35, "z": -2.2},
              "torso": {"pitch": 0.1}, "head": {"pitch": -0.4},
              "rightLeg": {"pitch": 0.0}, "leftLeg": {"pitch": 0.0}}
    follow = {"rightArm": {"roll": 0.6}, "leftArm": {"roll": -0.6}, "torso": {"pitch": 0.2}, "head": {"pitch": -0.5}}
    launcher("launcher_resonance", "Launcher, Resonance: palms clapped low, then pushed up and apart", coil, strike,
             follow, BARE_GUARD)


def smoke():
    """Smoke: ducked low and turned away, then a full spin up out of the crouch into a rising elbow."""
    coil = {"rightArm": {"pitch": -0.5, "yaw": 0.4, "roll": 0.9, "z": 0.2},
            "leftArm": {"pitch": -1.2, "yaw": -0.3, "roll": -0.3},
            "torso": {"pitch": -0.55, "yaw": -0.4}, "head": {"pitch": 0.4},
            "rightLeg": {"pitch": 0.5}, "leftLeg": {"pitch": -0.5}}
    turn = spin(4, HIT, TURN, 3, "torso", "yaw")
    for frame in turn:
        frame[2]["torso"]["yaw"] -= 0.4
    strike = {"rightArm": {"pitch": -2.5, "yaw": -0.2, "roll": 1.4, "z": -1.6},
              "leftArm": {"pitch": -0.6, "yaw": -0.1, "roll": -0.5},
              "torso": {"pitch": 0.15, "yaw": TURN + 0.25}, "head": {"pitch": -0.4},
              "rightLeg": {"pitch": 0.05}, "leftLeg": {"pitch": -0.1}}
    follow = {"rightArm": {"pitch": -2.8}, "torso": {"pitch": 0.25, "yaw": TURN + 0.35}, "head": {"pitch": -0.5}}
    launcher("launcher_smoke", "Launcher, Smoke: a full spin up out of a crouch into a rising elbow", coil, strike,
             follow, BARE_GUARD, before=turn[:-1], after=[snap(11, {"torso": {"yaw": 0.35}})])


def web():
    """Web Slinger: the wrist flicked down at the foe's feet, then yanked back up over the shoulder like reeling in a
    line, the body leaning back into it."""
    coil = {"rightArm": {"pitch": -0.65, "yaw": 0.1, "roll": 0.0, "z": -2.4},
            "leftArm": {"pitch": -1.1, "yaw": -0.3, "roll": -0.2},
            "torso": {"pitch": -0.5, "yaw": 0.2}, "head": {"pitch": 0.45},
            "rightLeg": {"pitch": -0.5, "z": -1.2}, "leftLeg": {"pitch": 0.45}}
    strike = {"rightArm": {"pitch": -2.75, "yaw": 0.35, "roll": 0.2, "z": 0.6},
              "leftArm": {"pitch": -1.6, "yaw": 0.2, "roll": -0.2, "z": -1.2},
              "torso": {"pitch": 0.3, "yaw": 0.1}, "head": {"pitch": -0.45},
              "rightLeg": {"pitch": 0.3, "z": 0}, "leftLeg": {"pitch": -0.2}}
    follow = {"rightArm": {"pitch": -3.0, "z": 1.0}, "torso": {"pitch": 0.4}, "head": {"pitch": -0.55}}
    launcher("launcher_web", "Launcher, Web Slinger: a line flicked at the feet and yanked up", coil, strike, follow,
             BARE_GUARD)


def wind():
    """Wind Control: arms swept round in a whirl, a full turn, ending in a double palm thrown straight up on the gust."""
    coil = {"rightArm": {"pitch": -0.6, "yaw": 0.5, "roll": 0.6, "z": 0.4},
            "leftArm": {"pitch": -0.6, "yaw": 0.6, "roll": 0.2, "z": -0.4},
            "torso": {"pitch": -0.35, "yaw": 0.5}, "head": {"pitch": 0.3},
            "rightLeg": {"pitch": 0.35}, "leftLeg": {"pitch": -0.35}}
    turn = spin(4, HIT, -TURN, 3, "torso", "yaw", lambda f: {"rightArm": {"pitch": -0.6 - 1.4 * f},
                                                              "leftArm": {"pitch": -0.6 - 1.4 * f}})
    for frame in turn:
        frame[2]["torso"]["yaw"] += 0.5
    strike = {"rightArm": {"pitch": -2.9, "yaw": 0.1, "roll": 0.2, "z": -1.6},
              "leftArm": {"pitch": -2.9, "yaw": -0.1, "roll": -0.2, "z": -1.6},
              "torso": {"pitch": 0.15, "yaw": -TURN}, "head": {"pitch": -0.5},
              "rightLeg": {"pitch": 0.0}, "leftLeg": {"pitch": 0.0}}
    follow = {"rightArm": {"pitch": -3.1}, "leftArm": {"pitch": -3.1}, "torso": {"pitch": 0.25, "yaw": -TURN},
              "head": {"pitch": -0.6}}
    launcher("launcher_wind", "Launcher, Wind Control: a whirl, then both palms thrown up on the gust", coil, strike,
             follow, BARE_GUARD, before=turn[:-1], after=[snap(11, {"torso": {"yaw": 0.0}})])


def xenoform():
    """Xenoform: hunched low, the right hand clawed, then raked up the foe's front and the left following it, like
    something that isn't quite a person."""
    coil = {"rightArm": {"pitch": -0.1, "yaw": 0.3, "roll": 0.6, "z": 0.8},
            "leftArm": {"pitch": -0.3, "yaw": -0.2, "roll": -0.8, "z": 0.4},
            "torso": {"pitch": -0.8, "yaw": -0.3}, "head": {"pitch": 0.7, "yaw": 0.3},
            "rightLeg": {"pitch": 0.6, "yaw": 0.2}, "leftLeg": {"pitch": -0.6, "yaw": -0.2}}
    strike = {"rightArm": {"pitch": -2.5, "yaw": -0.3, "roll": -0.2, "z": -2.0},
              "leftArm": {"pitch": -1.4, "yaw": 0.3, "roll": -0.3, "z": -1.2},
              "torso": {"pitch": -0.05, "yaw": 0.35}, "head": {"pitch": -0.3, "yaw": -0.2},
              "rightLeg": {"pitch": 0.1, "yaw": 0}, "leftLeg": {"pitch": -0.2, "yaw": 0}}
    follow = {"rightArm": {"pitch": -2.9}, "leftArm": {"pitch": -2.6, "yaw": 0.5}, "torso": {"pitch": 0.15, "yaw": 0.1},
              "head": {"pitch": -0.45}}
    launcher("launcher_xenoform", "Launcher, Xenoform: hunched low, a clawed rake up and the other hand after it", coil,
             strike, follow, BARE_GUARD)


def zfighter():
    """Z Fighter: a corkscrew uppercut, the fist turning over as it rises and the whole body twisting up behind it, the
    left fist pulled back to the ribs."""
    coil = {"rightArm": {"pitch": 0.1, "yaw": 0.2, "roll": 0.5, "z": 1.0},
            "leftArm": {"pitch": -1.5, "yaw": -0.4, "roll": -0.1, "z": -1.4},
            "torso": {"pitch": -0.55, "yaw": -0.6}, "head": {"pitch": 0.45, "yaw": 0.4},
            "rightLeg": {"pitch": 0.6, "yaw": -0.2}, "leftLeg": {"pitch": -0.55, "z": -0.9}}
    strike = {"rightArm": {"pitch": -2.9, "yaw": -0.2, "roll": -0.6, "z": -2.4},
              "leftArm": {"pitch": -0.4, "yaw": -0.4, "roll": -0.3, "z": 1.0},
              "torso": {"pitch": 0.25, "yaw": 0.6}, "head": {"pitch": -0.5, "yaw": -0.3},
              "rightLeg": {"pitch": 0.0, "yaw": 0}, "leftLeg": {"pitch": -0.3, "z": -0.3}}
    follow = {"rightArm": {"pitch": -3.1, "roll": -0.9}, "torso": {"pitch": 0.35, "yaw": 0.7}, "head": {"pitch": -0.6}}
    launcher("launcher_zfighter", "Launcher, Z Fighter: a corkscrew uppercut, the whole body twisting up behind it", coil,
             strike, follow, BARE_GUARD, after=[(14, "EASEOUTQUAD", hold("rightArm", "torso"))])


# --- the fighting styles --------------------------------------------------------------------------------------------

def boxing():
    """Boxing: a bob under the foe's guard to the right, then the left uppercut from the hip, chin tucked."""
    coil = {"rightArm": {"pitch": -1.6, "yaw": -0.5, "roll": 0.1, "z": -0.6},
            "leftArm": {"pitch": -0.3, "yaw": -0.1, "roll": -0.4, "z": 0.8},
            "torso": {"pitch": -0.5, "yaw": 0.5, "x": 0.6}, "head": {"pitch": 0.45, "yaw": -0.4},
            "rightLeg": {"pitch": 0.45}, "leftLeg": {"pitch": -0.45, "z": -0.6}}
    strike = {"rightArm": {"pitch": -1.7, "yaw": -0.5, "roll": 0.1, "z": -0.8},
              "leftArm": {"pitch": -2.6, "yaw": -0.25, "roll": 0.1, "z": -2.2},
              "torso": {"pitch": 0.1, "yaw": -0.45, "x": 0}, "head": {"pitch": -0.1, "yaw": 0.3},
              "rightLeg": {"pitch": 0.1}, "leftLeg": {"pitch": -0.2, "z": -0.3}}
    follow = {"leftArm": {"pitch": -2.85}, "torso": {"pitch": 0.2, "yaw": -0.55}, "head": {"pitch": -0.2}}
    launcher("launcher_boxing", "Launcher, Boxing: a bob under the guard and a left uppercut", coil, strike, follow,
             BARE_GUARD)


def katana():
    """The katana forms: an iai draw from the left hip, the blade leaving the scabbard and cutting up across the foe
    from low left to high right."""
    coil = {"rightArm": {"pitch": -0.55, "yaw": -0.75, "roll": -0.3, "z": -0.4}, "rightItem": {"pitch": -1.4, "yaw": 0.5},
            "leftArm": {"pitch": -0.45, "yaw": 0.4, "roll": 0.2, "z": -0.2},
            "torso": {"pitch": -0.45, "yaw": 0.45}, "head": {"pitch": 0.35, "yaw": -0.4},
            "rightLeg": {"pitch": -0.5, "z": -1.0}, "leftLeg": {"pitch": 0.45}}
    strike = {"rightArm": {"pitch": -2.4, "yaw": 0.45, "roll": 0.3, "z": -2.2}, "rightItem": {"pitch": -0.2, "yaw": -0.3},
              "leftArm": {"pitch": -0.2, "yaw": 0.4, "roll": -0.2},
              "torso": {"pitch": 0.05, "yaw": -0.35}, "head": {"pitch": -0.35, "yaw": 0.2},
              "rightLeg": {"pitch": -0.3, "z": -0.6}, "leftLeg": {"pitch": 0.2}}
    follow = {"rightArm": {"pitch": -2.9, "yaw": 0.7}, "rightItem": {"pitch": 0.4}, "torso": {"pitch": 0.2, "yaw": -0.5},
              "head": {"pitch": -0.45}}
    launcher("launcher_katana", "Launcher, katana forms: an iai draw cutting up from the left hip", coil, strike, follow,
             ONE_HAND_GUARD)


def sword_technique():
    """Z Fighter Sword Technique: both hands on the hilt, the point dropped to the ground in front, then a straight
    rising cut up the middle with a hop off both feet."""
    coil = {"rightArm": {"pitch": -0.35, "yaw": -0.25, "roll": 0.0, "z": -1.0},
            "leftArm": {"pitch": -0.35, "yaw": 0.45, "roll": 0.3, "z": -1.2}, "rightItem": {"pitch": -1.0},
            "torso": {"pitch": -0.55}, "head": {"pitch": 0.45},
            "rightLeg": {"pitch": 0.5}, "leftLeg": {"pitch": -0.5}}
    strike = {"rightArm": {"pitch": -2.6, "yaw": -0.15, "roll": 0.0, "z": -2.2},
              "leftArm": {"pitch": -2.5, "yaw": 0.35, "roll": 0.3, "z": -2.4}, "rightItem": {"pitch": -0.1},
              "torso": {"pitch": 0.15, "y": -0.8}, "head": {"pitch": -0.45},
              "rightLeg": {"pitch": 0.15}, "leftLeg": {"pitch": -0.15}}
    follow = {"rightArm": {"pitch": -3.05}, "leftArm": {"pitch": -3.0}, "rightItem": {"pitch": 0.4},
              "torso": {"pitch": 0.25, "y": 0}, "head": {"pitch": -0.55}}
    launcher("launcher_sword_technique", "Launcher, Sword Technique: the point dropped, then a straight rising cut and a hop",
             coil, strike, follow, TWO_HAND_GUARD)


def bayonet():
    """The bayonet musket: the stock dropped low and the blade driven in under the ribs, then the whole musket heaved up
    from the hip with the foe on it."""
    coil = {"rightArm": {"pitch": -0.45, "yaw": 0.1, "roll": 0.0, "z": 0.6},
            "leftArm": {"pitch": -0.9, "yaw": 0.35, "roll": 0.3, "z": -2.2}, "rightItem": {"pitch": -0.5},
            "torso": {"pitch": -0.5, "yaw": 0.25}, "head": {"pitch": 0.45},
            "rightLeg": {"pitch": 0.55}, "leftLeg": {"pitch": -0.6, "z": -1.0}}
    strike = {"rightArm": {"pitch": -1.2, "yaw": 0.05, "roll": 0.0, "z": -0.4},
              "leftArm": {"pitch": -2.1, "yaw": 0.25, "roll": 0.25, "z": -2.4}, "rightItem": {"pitch": -1.0},
              "torso": {"pitch": 0.2, "yaw": 0.1}, "head": {"pitch": -0.35},
              "rightLeg": {"pitch": 0.2}, "leftLeg": {"pitch": -0.25, "z": -0.5}}
    follow = {"rightArm": {"pitch": -1.6}, "leftArm": {"pitch": -2.6}, "rightItem": {"pitch": -1.3},
              "torso": {"pitch": 0.35}, "head": {"pitch": -0.5}}
    launcher("launcher_bayonet", "Launcher, bayonet musket: driven in under the ribs and heaved up from the hip", coil,
             strike, follow, TWO_HAND_GUARD)


WEAPONS = (dagger, claw, fist, sword, rapier, greatsword, axe, mace, hammer, staff, polearm, polehammer, spear)


POWERS = (arsenal, chrono, cryo, darktide, gravity, handofgod, resonance, smoke, web, wind, xenoform, zfighter)
STYLES = (boxing, katana, sword_technique, bayonet)


def main():
    for make in WEAPONS + POWERS + STYLES:
        make()
    # Vanilla+: the weapons' again, into Kitchen's folder
    powers_anims = combat_animations.ANIMS
    combat_animations.ANIMS = KITCHEN_ANIMS
    try:
        for make in WEAPONS:
            make()
    finally:
        combat_animations.ANIMS = powers_anims


if __name__ == "__main__":
    main()

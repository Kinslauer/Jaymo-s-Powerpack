"""Writes the launchers' own clips: one rising blow for each kind of weapon (Shift + attack in combat mode).

    python -I tools/launcher_clips.py

Andy (2026-12-12): "change the launcher to a buffered crouch (shift) + attack, like deepwoken does it, so there is an
animated unique launcher attack per weapon or power". Each clip is the Emotecraft JSON Better Combat plays, written the
way tools/combat_animations.py writes ours (and with its helpers): the blow lands at tick 8 of 20, so it peaks at 0.4
of the swing (`combat.Launchers#PEAK`). Every one starts low, drops the weight into the knees and comes up through the
foe, so the foe goes up with it.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from combat_animations import TURN, STANCE_REST, animation, hold, spin, snap  # noqa: E402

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


WEAPONS = (dagger, claw, fist, sword, rapier, greatsword, axe, mace, hammer, staff, polearm, polehammer, spear)


def main():
    for make in WEAPONS:
        make()


if __name__ == "__main__":
    main()

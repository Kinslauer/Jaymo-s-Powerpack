"""Writes the weapon stances, the blocked-blow rebound and the bind techniques that Fiery Combat's four sets don't cover.

    python3 -I tools/gen_weapon_stances.py            (from the repo root)

Fiery Combat (ports/fiery-combat) gives four stance sets: sword, rapier, greatsword and gauntlet. Every other kind of
weapon borrowed one of them. This script authors the rest in Fiery's own source rig (the Bedrock humanoid: waist, body,
rightArm, leftArm, rightItem, leftItem, legs; arm pitch below 0 lifts the arm forward, an item's pitch above 0 tips
its point down) and runs them through the same converter, so they load and play exactly like Fiery's clips:
`fiery_<stance>_base_pose`, `_move_pose`, `_base_guard` and `_move_guard`. Parries and string swings still come from
the set the weapon borrowed (FieryCombatClient#weapon).

Each stance follows a real fighting manual, named with it below. Output goes to Jaymo's Powers', Jaymo's Kitchen's and
Jaymo's Kingdoms' `player_animations`.
"""
import importlib.util
import json
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
_spec = importlib.util.spec_from_file_location(
    "fiery_convert", os.path.join(ROOT, "ports", "fiery-combat", "convert_animations.py"))
CONVERT = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(CONVERT)

OUT_DIRS = [
    os.path.join(ROOT, "src", "main", "resources", "assets", "jaymospowers", "player_animations"),
    os.path.join(ROOT, "kitchen", "src", "main", "resources", "assets", "jaymoskitchen", "player_animations"),
    os.path.join(ROOT, "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms", "player_animations"),
]
STEP_IN = 0.25  # seconds for the feet and hips to settle into a stance, as Fiery's own

# ---- feet and hips (Fiery's own, read from its sword, greatsword and gauntlet stances) ----------------------------------
# left foot forward, hips turned a little: the ordinary fencing stance
NARROW = {
    "waist": ([0.0, 10.0, 0.0], [0.0, -0.2, 0.9]), "body": ([0.0, 7.0, 0.0], [0.0, -0.3, 0.0]),
    "leftLeg": ([-4.72, -8.0, -2.02], [0.0, -0.2, -0.5]), "rightLeg": ([8.11, 7.39, 5.05], [-0.2, -0.2, 1.9]),
}
# a long low step back with the right foot: a weapon held in both hands
WIDE = {
    "waist": ([-3.66, 9.9, -2.09], [0.0, -0.9, 2.47]), "body": ([0.0, 0.0, 0.0], [0.0, 0.0, 0.0]),
    "leftLeg": ([-4.14, -10.87, -4.41], [0.5, -0.3, -0.3]), "rightLeg": ([13.09, 4.46, 7.52], [-0.4, -0.4, 4.8]),
}
# square and bouncing: hands up
BOX = {
    "waist": ([-1.66, 23.99, 1.54], [0.0, 0.0, 0.0]), "body": ([0.0, 0.0, 0.0], [0.0, 0.0, 0.0]),
    "leftLeg": ([-4.27, -5.34, -5.03], [0.1, 0.0, -2.6]), "rightLeg": ([17.99, 20.98, 10.56], [-0.29, -0.44, 1.41]),
}


def arms(right, left, right_item=(0.0, 0.0, 0.0), left_item=None, right_pos=(0.0, 0.0, 0.0), left_pos=(0.0, 0.0, 0.0)):
    out = {
        "rightArm": {"rotation": list(right), "position": list(right_pos)},
        "leftArm": {"rotation": list(left), "position": list(left_pos)},
        "rightItem": {"rotation": list(right_item)},
    }
    if left_item is not None:
        out["leftItem"] = {"rotation": list(left_item)}
    return out


# ---- aiming: arms and the held item set from where they should point ------------------------------------------------
# Directions are in the model's frame, the way the player faces (x to their left, y down, z back; so forward is -z),
# whatever the stance's hips and shoulders turn.
ARM = 9.0  # shoulder pivot to the hand (the item's pivot), pixels
SHOULDER = {"rightArm": (-5.0, 2.0, 0.0), "leftArm": (5.0, 2.0, 0.0)}
HAND = {"rightArm": (-6.0, 9.0, 1.0), "leftArm": (6.0, 9.0, 1.0)}


def _norm(v):
    n = sum(c * c for c in v) ** 0.5
    return [c / n for c in v]


def _deg(a):
    import math
    return math.degrees(a)


def _arm_angles(d):
    """Pitch and roll that point an arm (its length runs down its own +y) along body-frame direction d."""
    import math
    d = _norm(d)
    return [_deg(math.asin(max(-1.0, min(1.0, d[2])))), 0.0, _deg(math.atan2(-d[0], d[1]))]


def _item_angles(arm_rot, d):
    """Pitch and yaw that point the held item (forward out of the fist: the arm's own -z) along body-frame d."""
    import math
    r = CONVERT.rot_zyx(*(math.radians(a) for a in arm_rot))
    rt = [[r[j][i] for j in range(3)] for i in range(3)]
    loc = _norm(CONVERT.apply(rt, _norm(d)))
    return [_deg(math.asin(max(-1.0, min(1.0, loc[1])))), _deg(math.atan2(-loc[0], -loc[2])), 0.0]


# The hand's own turn into the held item's frame (vanilla's ItemInHandLayer: -90 about X, then 180 about Y), and
# vanilla's blocking left arm (HumanoidModel's BLOCK pose: 54 degrees up, 30 in) with that turn: the way vanilla holds a
# raised shield, which its blocking model's display was made for.
_TO_ITEM = CONVERT.mul(CONVERT.rot_zyx(-1.5707963, 0.0, 0.0), CONVERT.rot_zyx(0.0, 3.1415927, 0.0))
_VANILLA_BLOCK = CONVERT.mul(CONVERT.rot_zyx(-0.9424779, 0.5235988, 0.0), _TO_ITEM)


def _shield_angles(chain, arm_rot, tilt):
    """
    The left item's rotation that holds a raised shield the way vanilla's block does, facing where the body faces, turned
    face-up by {@code tilt} degrees, whatever the arm. Andy (2026-12-13): "the shield in the various guard positions was
    modeled wrong and clipping through my head". The blocking model's display is set for vanilla's blocking arm; with no
    turn of its own the shield took every turn of the raised arm, so it lay sideways along the head. Player Animation
    Library turns the item in the item's own frame, Z by -y, then Y by -z, then X by -x (ItemInHandLayer263PlusMixin).
    """
    import math
    held = CONVERT.mul(CONVERT.mul(chain, CONVERT.rot_zyx(*(math.radians(a) for a in arm_rot))), _TO_ITEM)
    want = CONVERT.mul(CONVERT.rot_zyx(math.radians(-tilt), 0.0, 0.0), _VANILLA_BLOCK)
    x, y, z = CONVERT.euler(CONVERT.mul([[held[j][i] for j in range(3)] for i in range(3)], want), [0.0, 0.0, 0.0])
    return [-_deg(x), -_deg(z), -_deg(y)]


def _hand(bone, rot, pos=(0.0, 0.0, 0.0)):
    import math
    r = CONVERT.rot_zyx(*(math.radians(a) for a in rot))
    s, h = SHOULDER[bone], HAND[bone]
    rel = CONVERT.apply(r, [h[i] - s[i] for i in range(3)])
    return [s[i] + rel[i] + (pos[i] if i != 1 else -pos[1]) for i in range(3)]


def _chain(feet):
    """The rotation of the body under a stance's hips and shoulders (waist, then body)."""
    import math
    r = [[1.0, 0.0, 0.0], [0.0, 1.0, 0.0], [0.0, 0.0, 1.0]]
    for bone in ("waist", "body"):
        if bone in feet:
            r = CONVERT.mul(r, CONVERT.rot_zyx(*(math.radians(a) for a in feet[bone][0])))
    return r


class Arms(dict):
    """Aimed arms (bone -> channels), keeping the directions they were aimed with, so a breath or a step can re-aim them."""

    def __init__(self, bones, feet, args):
        super().__init__(bones)
        self.feet, self.args = feet, args

    def again(self, feet=None, **changes):
        """The same aim from other feet, with some directions changed (each a tuple, or a (dx, dy, dz) nudge as `nudge_<name>`)."""
        args = dict(self.args)
        for key, value in changes.items():
            if key.startswith("nudge_"):
                name = key[len("nudge_"):]
                if args.get(name) is not None:
                    args[name] = tuple(a + b for a, b in zip(args[name], value))
            else:
                args[key] = value
        return aim(feet if feet is not None else self.feet, **args)


def aim(feet, right, item=None, left=None, along=None, left_item=None, shield=None, left_pos=None):
    """
    Arms that point the right arm along {@code right} and its item along {@code item}; the left arm along {@code left},
    or, with {@code along} (pixels), reaching onto the right hand's item that far up it (both hands on one haft); with
    {@code left_item}, a second weapon in the left hand pointed that way; with {@code shield} (degrees face-up), a raised
    shield in the left hand held square to the front ({@link _shield_angles}); {@code left_pos} moves the left shoulder
    (pixels, Bedrock's y up).
    """
    chain = _chain(feet)
    back = [[chain[j][i] for j in range(3)] for i in range(3)]

    def body(d):
        return None if d is None else CONVERT.apply(back, _norm(d))

    right_in, item_in, left_in, left_item_in = right, item, left, left_item
    right, item, left, left_item = body(right), body(item), body(left), body(left_item)
    out = {}
    r_rot = _arm_angles(right)
    out["rightArm"] = {"rotation": r_rot, "position": [0.0, 0.0, 0.0]}
    if item is not None:
        out["rightItem"] = {"rotation": _item_angles(r_rot, item)}
    if along is not None:
        target = [a + b * along for a, b in zip(_hand("rightArm", r_rot), _norm(item))]
        s = SHOULDER["leftArm"]
        reach = [target[i] - s[i] for i in range(3)]
        l_rot = _arm_angles(reach)
        got = _hand("leftArm", l_rot)
        miss = [target[i] - got[i] for i in range(3)]
        out["leftArm"] = {"rotation": l_rot, "position": [miss[0], -miss[1], miss[2]]}
    elif left is not None:
        l_rot = _arm_angles(left)
        out["leftArm"] = {"rotation": l_rot, "position": list(left_pos) if left_pos is not None else [0.0, 0.0, 0.0]}
        if left_item is not None:
            out["leftItem"] = {"rotation": _item_angles(l_rot, left_item)}
        elif shield is not None:
            out["leftItem"] = {"rotation": _shield_angles(chain, l_rot, shield)}
    return Arms(out, feet, {"right": right_in, "item": item_in, "left": left_in, "along": along, "left_item": left_item_in,
                            "shield": shield, "left_pos": left_pos})


# stance -> (feet, rest arms, guard arms, source)
STANCES = {}


def stance(name, feet, rest, guard, source):
    STANCES[name] = (feet, rest, guard, source)


# ---- the stances -------------------------------------------------------------------------------------------------------
# Fiore dei Liberi, Fior di Battaglia (c. 1400): the rondel held point-down for the strong blow from above; the left arm
# goes out first against the knife. Rest: the fist at the chest, blade down. Guard: raised by the ear for the blow down.
stance("dagger", NARROW,
       aim(NARROW, (-0.15, 0.45, -0.9), item=(0.05, 1.0, 0.15), left=(0.25, 0.35, -1.0)),
       aim(NARROW, (-0.25, -1.0, -0.35), item=(0.1, 0.7, -0.7), left=(0.2, -0.15, -1.0)),
       "Fiore dei Liberi, Fior di Battaglia: the dagger held point-down, the left arm forward to cover")
# Clawed hands keep the boxer's guard the fist already has (no manual teaches the tekko-kagi this way): claws out.
stance("claw", BOX,
       aim(BOX, (-0.35, 0.2, -1.0), item=(-0.2, -0.3, -1.0), left=(0.2, 0.35, -1.0)),
       aim(BOX, (-0.45, -0.25, -1.0), item=(-0.1, -0.8, -0.6), left=(0.35, -0.2, -1.0)),
       "the fist's guard, claws turned toward the foe")
# Hurstwic (Viking axe): a short axe held low and ready to hook a shield's edge or an ankle; it parries on the haft,
# raised overhead as Gunnar does in Njáls saga.
stance("axe", NARROW,
       aim(NARROW, (-0.2, 0.9, -0.4), item=(0.05, -0.8, -0.6), left=(0.3, 0.6, -0.8)),
       aim(NARROW, (-0.25, -0.95, -0.3), item=(1.0, -0.1, -0.15), left=(0.25, 0.2, -1.0)),
       "Hurstwic's Viking axe: held low to hook, the haft raised overhead to parry")
# A one-handed mace or hammer: carried on the shoulder and raised over the head to come down, the one-handed form of
# the longsword's vom Tag (Liechtenauer); the free hand stays forward.
stance("mace", NARROW,
       aim(NARROW, (-0.3, 0.5, -0.8), item=(0.0, -0.7, 0.7), left=(0.25, 0.5, -0.9)),
       aim(NARROW, (-0.35, -1.0, 0.1), item=(0.1, -0.2, 1.0), left=(0.3, 0.1, -1.0)),
       "Liechtenauer's vom Tag, one-handed: on the shoulder, raised to strike down")
# Both hands on an axe, mace or hammer haft: Hurstwic's two-handed Dane axe across the body, head high; and Le Jeu de
# la Hache's demy hache, the haft between the hands taking the blow like a quarterstaff.
stance("haft", WIDE,
       aim(WIDE, (-0.35, 0.85, -0.35), item=(0.55, -0.8, -0.25), along=9),
       aim(WIDE, (-0.45, 0.45, -1.0), item=(1.0, -0.15, -0.05), along=10),
       "Hurstwic's two-handed axe across the body; Le Jeu de la Hache's demy hache block")
# George Silver, Paradoxes of Defence, and Joseph Swetnam: the back hand at the staff's end, the front hand a foot or
# more up it, the point at the face; Silver's guardant fight, hands high and point down, to ward.
stance("staff", WIDE,
       aim(WIDE, (-0.3, 0.85, -0.45), item=(0.25, -0.25, -1.0), along=12),
       aim(WIDE, (-0.2, -0.7, -0.7), item=(0.2, 0.8, -0.6), along=10),
       "George Silver and Joseph Swetnam: back hand at the butt, point at the face; Silver's guardant ward")
# Joachim Meyer, Gründtliche Beschreibung (1570), on the halberd and half-staff: Unterhut (point low) at rest and
# Mittelhut, the straight parry, point at the face, to guard.
stance("halberd", WIDE,
       aim(WIDE, (-0.25, 0.9, -0.35), item=(0.2, 0.25, -1.0), along=12),
       aim(WIDE, (-0.3, 0.6, -0.8), item=(0.25, -0.35, -1.0), along=12),
       "Joachim Meyer's halberd: Unterhut at rest, Mittelhut to guard")
# Le Jeu de la Hache (c. 1400), the poleaxe: low, the head forward and the queue (butt) behind; the high guard, the head
# up over the right shoulder and the queue forward to parry and thrust.
stance("poleaxe", WIDE,
       aim(WIDE, (-0.3, 0.95, -0.2), item=(0.15, 0.1, -1.0), along=10),
       aim(WIDE, (-0.4, -0.3, -1.0), item=(-0.3, -0.85, 0.45), along=-10),
       "Le Jeu de la Hache: head low and forward; the high guard with the queue forward")
# Meyer and Fiore on the spear: carried high, hand over the shaft and point down at the face; brought to the hip, point
# at the chest, to guard.
stance("spear", NARROW,
       aim(NARROW, (-0.4, -0.55, -0.75), item=(0.15, 0.35, -1.0), along=11),
       aim(NARROW, (-0.3, 0.85, -0.45), item=(0.15, -0.1, -1.0), along=12),
       "Meyer's and Fiore's spear: carried high, point at the face; at the hip to guard")
# One hand on a polearm (the grip toggle with the Might for it): the haft under the arm, point forward, the way a spear
# goes with a shield (Hurstwic); the free hand up.
stance("pole_one", NARROW,
       aim(NARROW, (-0.2, 0.75, -0.6), item=(0.05, -0.1, -1.0), left=(0.25, 0.3, -1.0)),
       aim(NARROW, (-0.25, 0.2, -1.0), item=(0.1, 0.25, -1.0), left=(0.35, -0.3, -1.0)),
       "the spear-and-shield grip (Hurstwic): haft under the arm, point forward")
# Two weapons: Marozzo's and Capo Ferro's sword and dagger, Silver's sword and dagger: the main blade forward, the
# off-hand blade up to beat aside. On guard (Andy, 2026-12-18: the pair's guard on each line should clearly move both
# blades) both come up before the chest, crossed in the forte's X (Marozzo's guardia di testa with the dagger crossed
# over the sword), the hands forward where a first-person view still sees them.
stance("dual", NARROW,
       aim(NARROW, (-0.1, 0.6, -0.8), item=(0.1, -0.3, -1.0), left=(0.1, 0.5, -0.9), left_item=(-0.1, -1.0, -0.3)),
       aim(NARROW, (-0.2, 0.3, -0.93), item=(0.6, -0.3, -0.75), left=(0.2, 0.35, -0.92), left_item=(-0.7, -0.3, -0.65)),
       "Marozzo, Capo Ferro and Silver: sword and dagger, the off hand up to beat aside; crossed to guard")


# ---- the blocked blow and the bind -------------------------------------------------------------------------------------
def pose(feet, **arms):
    """One keyframe: a stance's hips and legs with arms aimed as {@link aim} takes them."""
    out = {bone: {"rotation": list(rot), "position": list(pos)} for bone, (rot, pos) in feet.items()}
    out.update(aim(feet, **arms))
    return out


def turned(feet, yaw=0.0, lean=0.0, step=0.0):
    """{@code feet} with the hips turned (yaw: + to the right), the chest leant (+ forward), the right foot stepped back."""
    out = {k: (list(r), list(p)) for k, (r, p) in feet.items()}
    w_rot, w_pos = out["waist"]
    out["waist"] = ([w_rot[0] + lean, w_rot[1] + yaw, w_rot[2]], w_pos)
    r_rot, r_pos = out["rightLeg"]
    out["rightLeg"] = (r_rot, [r_pos[0], r_pos[1], r_pos[2] + step])
    return out


# Each move: (seconds, keyframe). Played once, by Better Combat as a swing (techniques) or by Fiery Combat's layer (the
# rebound), so the stance takes over again after it.
MOVES = {
    # A blow that meets a guard: the weapon bounces off wide, the body twists away and a foot goes back, then the fighter
    # works back to guard (Andy's Kingdom Come: Deliverance clip, 2026-12-12).
    "rebound": [
        (0.0, pose(NARROW, right=(-0.1, 0.25, -1.0), item=(0.0, 0.0, -1.0), left=(0.3, 0.6, -0.8))),
        (0.1, pose(turned(NARROW, yaw=-28.0, lean=8.0, step=2.5), right=(-0.6, -0.8, 0.35), item=(-0.4, -0.3, 1.0),
                   left=(1.0, 0.35, 0.1))),
        (0.35, pose(turned(NARROW, yaw=-18.0, lean=5.0, step=2.5), right=(-0.55, -0.4, 0.15), item=(-0.6, -0.6, 0.5),
                    left=(0.8, 0.5, -0.3))),
        (0.75, pose(NARROW, right=(-0.2, 0.7, -0.6), item=(0.1, -0.3, -1.0), left=(0.25, 0.5, -0.9))),
    ],
    # Liechtenauer's Zwerchhau, the crosswise strike: from the bind high on the right, the hilt kept over the head, the
    # blade swings level onto the far side of the head (ARMA's master-cuts essay).
    "zwerchhau": [
        (0.0, pose(turned(WIDE, yaw=30.0), right=(-0.45, -0.95, -0.2), item=(-0.6, -0.1, 1.0), along=4)),
        (0.42, pose(turned(WIDE, yaw=-25.0), right=(-0.1, -1.0, -0.45), item=(0.9, -0.05, -0.6), along=4)),
        (1.0, pose(WIDE, right=(-0.25, 0.6, -0.8), item=(0.1, -0.3, -1.0), along=4)),
    ],
    # The Krumphau, the crooked strike: the hands cross and the blade drops onto the foe's hands or blade from the
    # outside (Liechtenauer).
    "krumphau": [
        (0.0, pose(WIDE, right=(-0.35, -0.75, -0.35), item=(0.1, -0.8, 0.6), along=4)),
        (0.4, pose(turned(WIDE, yaw=-15.0), right=(0.15, 0.3, -1.0), item=(-0.7, 0.45, -0.6), along=4)),
        (1.0, pose(WIDE, right=(-0.25, 0.6, -0.8), item=(0.1, -0.3, -1.0), along=4)),
    ],
    # The Schielhau, the squinting strike: the short edge from above runs over the foe's blade into their head and ends
    # in Pflug (Liechtenauer).
    "schielhau": [
        (0.0, pose(WIDE, right=(-0.4, -0.7, -0.4), item=(0.15, -0.8, 0.6), along=4)),
        (0.4, pose(turned(WIDE, yaw=12.0), right=(-0.1, -0.15, -1.0), item=(0.2, 0.2, -1.0), along=4)),
        (1.0, pose(WIDE, right=(-0.3, 0.85, -0.45), item=(0.1, -0.45, -1.0), along=4)),
    ],
    # The Mordhau, the murder stroke: both hands on the blade, the sword turned over to strike with the cross and pommel
    # (Mordhau (weaponry); armoured fighting in the German manuals).
    "mordhau": [
        (0.0, pose(WIDE, right=(-0.2, -1.0, 0.2), item=(0.0, 0.45, -1.0), along=6)),
        (0.45, pose(turned(WIDE, yaw=-10.0, lean=-6.0), right=(-0.1, 0.45, -0.9), item=(0.0, -0.85, 0.5), along=6)),
        (1.0, pose(WIDE, right=(-0.25, 0.6, -0.8), item=(0.1, -0.3, -1.0), along=4)),
    ],
    # Hurstwic: the axe's beard hooks the guard (a shield's edge or a haft) and hauls it aside.
    "axe_hook": [
        (0.0, pose(NARROW, right=(-0.15, -0.35, -1.0), item=(0.0, -0.4, -1.0), left=(0.3, 0.2, -1.0))),
        (0.38, pose(turned(NARROW, yaw=22.0, lean=6.0), right=(-0.35, 0.85, 0.3), item=(0.1, 0.35, -1.0),
                    left=(0.4, 0.6, -0.5))),
        (1.0, pose(NARROW, right=(-0.2, 0.9, -0.4), item=(0.05, -0.8, -0.6), left=(0.3, 0.6, -0.8))),
    ],
    # Le Jeu de la Hache: the queue (butt end) strikes or thrusts while the head is bound up.
    "butt_strike": [
        (0.0, pose(WIDE, right=(-0.25, 0.9, -0.35), item=(0.2, 0.25, -1.0), along=12)),
        (0.4, pose(turned(WIDE, yaw=-25.0), right=(-0.35, 0.65, 0.2), item=(0.1, 0.5, 1.0), along=-12)),
        (1.0, pose(WIDE, right=(-0.25, 0.9, -0.35), item=(0.2, 0.25, -1.0), along=12)),
    ],
    # The Scheitelhau, the crown strike, straight down onto the head: a mace's or hammer's blow over a guard
    # (Liechtenauer).
    "crown": [
        (0.0, pose(turned(NARROW, lean=6.0), right=(-0.3, -1.0, 0.25), item=(0.0, -0.1, 1.0), left=(0.3, 0.2, -1.0))),
        (0.42, pose(turned(NARROW, lean=-8.0), right=(-0.1, 0.3, -1.0), item=(0.0, 0.7, -0.7), left=(0.35, 0.7, -0.3))),
        (1.0, pose(NARROW, right=(-0.3, 0.5, -0.8), item=(0.0, -0.7, 0.7), left=(0.25, 0.5, -0.9))),
    ],
    # Fiore's dagger: the left hand presses the foe's guard down while the dagger comes over it point-first.
    "dagger_over": [
        (0.0, pose(NARROW, right=(-0.25, -1.0, -0.35), item=(0.1, 0.7, -0.7), left=(0.2, -0.15, -1.0))),
        (0.36, pose(turned(NARROW, yaw=-12.0, lean=-6.0), right=(-0.05, 0.55, -0.85), item=(0.0, 0.8, -0.55),
                    left=(0.15, 0.75, -0.6))),
        (1.0, pose(NARROW, right=(-0.15, 0.45, -0.9), item=(0.05, 1.0, 0.15), left=(0.25, 0.35, -1.0))),
    ],
    # Sword and dagger: the off-hand blade cuts while the main blade holds the bind (Marozzo, Capo Ferro).
    "offhand_cut": [
        (0.0, pose(turned(NARROW, yaw=-20.0), right=(-0.1, 0.4, -1.0), item=(0.1, -0.1, -1.0), left=(0.7, -0.45, 0.25),
                   left_item=(0.3, -0.3, 1.0))),
        (0.4, pose(turned(NARROW, yaw=22.0), right=(-0.1, 0.5, -0.9), item=(0.15, -0.2, -1.0), left=(-0.25, 0.15, -1.0),
                   left_item=(-1.0, 0.1, -0.35))),
        (1.0, pose(NARROW, right=(-0.1, 0.6, -0.8), item=(0.1, -0.3, -1.0), left=(0.1, 0.5, -0.9),
                   left_item=(-0.1, -1.0, -0.3))),
    ],
}


# ---- the idle and the way into and out of a blow -------------------------------------------------------------------------
# (2026-12-12) Andy: "idle and transition animations into and out of attacks for each stance, like the axe's one and two
# handed animations", Blockbench and GeckoLib's way; picked from previews: a windup before the first blow of a string
# only, a breathing idle, these eleven stances. The blow itself stays Better Combat's (or Kitchen's string): the windup
# is drawn the moment the first blow of a string starts, and the recovery from where the blow ends back into the stance.
IDLE = 2.0  # seconds for one breath, looped
ENTER = 0.15  # the windup before a string's first blow
RECOVER = 0.4  # from the follow-through back into the stance

# stance: (windup: hips turned (yaw + to the right, lean + back, right foot back), the arms aimed as aim() takes them;
#          follow-through: the same)
TRANSITIONS = {
    # the rondel raised higher and drawn back for the blow down; it ends low and forward, the left hand following
    "dagger": ((15, 4, 0), dict(right=(-0.2, -1.0, 0.4), item=(0.1, 0.6, -0.8)),
               (-15, -6, 0), dict(right=(0.25, 0.9, -0.5), item=(0.2, 1.0, 0.1), left=(0.3, 0.6, -0.7))),
    # the clawed fist pulled back to the chest, then driven out straight
    "claw": ((20, 0, 0), dict(right=(-0.3, 0.6, 0.7), item=(-0.1, -0.3, -1.0)),
             (-20, -5, 0), dict(right=(-0.05, -0.05, -1.0), item=(0.0, -0.1, -1.0))),
    # cocked back over the right shoulder, then through and low across the left hip
    "axe": ((20, 6, 0), dict(right=(-0.3, -0.85, 0.45), item=(0.0, -0.3, 1.0)),
            (-25, -8, 0), dict(right=(0.45, 0.85, -0.3), item=(0.6, 0.3, -0.7))),
    # the head raised behind the shoulder for the crown blow, ending low in front
    "mace": ((15, 6, 0), dict(right=(-0.35, -0.9, 0.35), item=(0.05, -0.2, 1.0)),
             (-20, -8, 0), dict(right=(0.3, 0.85, -0.4), item=(0.2, 0.9, -0.3))),
    # both hands over the right shoulder, the haft back; ending low on the left
    "haft": ((30, 5, 0), dict(right=(-0.6, -0.7, 0.3), item=(-0.2, -0.7, 0.7)),
             (-30, -8, 0), dict(right=(0.2, 0.85, -0.5), item=(0.9, 0.4, -0.3))),
    # the staff drawn back along itself, then the lunge, point at the face
    "staff": ((15, 4, 0), dict(right=(-0.35, 0.6, 0.7), item=(0.2, -0.1, -1.0)),
              (-10, -8, 2), dict(right=(-0.1, 0.2, -1.0), item=(0.15, 0.05, -1.0))),
    # the halberd raised high behind for the chop, ending with the head down in front
    "halberd": ((15, 6, 0), dict(right=(-0.45, -0.8, 0.2), item=(0.1, -0.6, 0.8)),
                (-10, -8, 0), dict(right=(-0.1, 0.6, -0.8), item=(0.1, 0.7, -0.7))),
    # the poleaxe's head up and back over the shoulder, then down in front
    "poleaxe": ((15, 6, 0), dict(right=(-0.5, -0.7, 0.3), item=(0.0, -0.75, 0.65), along=10),
                (-10, -8, 0), dict(right=(-0.15, 0.55, -0.8), item=(0.1, 0.75, -0.65), along=10)),
    # the spear drawn back to the hip, then the thrust with a step
    "spear": ((15, 3, 0), dict(right=(-0.35, 0.75, 0.55), item=(0.1, -0.05, -1.0)),
              (-15, -8, 2), dict(right=(-0.1, 0.15, -1.0), item=(0.1, 0.0, -1.0))),
    # the couched haft drawn back under the arm, then the thrust
    "pole_one": ((15, 3, 0), dict(right=(-0.3, 0.5, 0.8), item=(0.05, 0.0, -1.0)),
                 (-10, -6, 0), dict(right=(-0.1, 0.1, -1.0), item=(0.05, 0.1, -1.0))),
    # the main blade back high while the off hand comes forward to cover; the blade ends across the left
    "dual": ((15, 4, 0), dict(right=(-0.35, -0.9, 0.3), item=(0.0, -0.3, 1.0), left=(0.15, -0.3, -1.0),
                              left_item=(-1.0, -0.25, -0.1)),
             (-20, -6, 0), dict(right=(0.4, 0.6, -0.6), item=(0.7, 0.2, -0.7), left=(0.1, 0.5, -0.9),
                                left_item=(-0.1, -1.0, -0.3))),
}


# ---- the parries ------------------------------------------------------------------------------------------------------
# Andy's pick (2026-12-12): "Two parries each for the 11 new stances: an axe hooks the blow aside and a spear turns it
# with the haft, instead of a sword parry." Fiery's own (sword, greatsword, rapier, gauntlet) are its, not these. Played
# by Fiery Combat's layer at its parries' pace (2.5 times): from the guard a quick snap into the deflection, held as the
# blow is turned, then back to the guard. stance: (parry 1, parry 2), each (hips turned as TRANSITIONS', the arms aimed).
PARRY_SNAP, PARRY_HOLD, PARRY_END = 0.25, 0.85, 1.25
PARRIES = {
    # Fiore's dagger: the rondel caught up high against the blow from above; or the left arm across low, blade drawn back
    "dagger": (((-12, 3, 0), dict(right=(-0.2, -0.8, -0.6), item=(0.6, 0.2, -0.6))),
               ((12, -2, 0), dict(right=(-0.3, 0.3, -0.9), item=(0.3, -0.8, -0.5), left=(0.1, 0.4, -0.9)))),
    # the claws raked up and out across the blow; or the fist driven across the body to beat it down
    "claw": (((-12, 3, 0), dict(right=(-0.4, -0.6, -0.7), item=(-0.1, -0.9, -0.4))),
             ((12, -2, 0), dict(right=(0.2, 0.1, -1.0), item=(0.8, 0.0, -0.6)))),
    # Hurstwic: the beard hooks the blade aside high and across; or low, hooking it down and away
    "axe": (((-12, 3, 0), dict(right=(0.15, -0.3, -1.0), item=(0.9, -0.4, -0.2))),
            ((12, -2, 0), dict(right=(-0.35, 0.6, -0.75), item=(-0.3, 0.5, -0.8)))),
    # the haft taken high across the blow; or the head beaten down and across to the left
    "mace": (((-12, 3, 0), dict(right=(-0.35, -0.7, -0.6), item=(0.8, -0.5, -0.2))),
             ((12, -2, 0), dict(right=(0.1, 0.3, -1.0), item=(0.7, -0.6, -0.4)))),
    # Le Jeu de la Hache: the haft between the hands, flat overhead; or upright on the left
    "haft": (((-12, 3, 0), dict(right=(-0.45, -0.6, -0.7), item=(1.0, -0.05, 0.0), along=10)),
             ((12, -2, 0), dict(right=(-0.1, 0.3, -1.0), item=(0.3, -1.0, -0.1), along=9))),
    # Silver's staff: the high ward, flat across; or the low sweep that carries the blow aside
    "staff": (((-12, 3, 0), dict(right=(-0.4, -0.5, -0.8), item=(1.0, -0.1, -0.1), along=12)),
              ((12, -2, 0), dict(right=(-0.3, 0.7, -0.6), item=(0.5, 0.7, -0.5), along=10))),
    # Meyer's halberd: the shaft turned up into the blow; or the head swept low to the left
    "halberd": (((-12, 3, 0), dict(right=(-0.35, -0.4, -0.9), item=(0.6, -0.7, -0.4), along=12)),
                ((12, -2, 0), dict(right=(-0.2, 0.6, -0.8), item=(0.7, 0.3, -0.6), along=11))),
    # the poleaxe: the queue up and forward to take it high; or the head across low
    "poleaxe": (((-12, 3, 0), dict(right=(-0.45, -0.5, -0.8), item=(-0.2, -0.9, 0.4), along=-10)),
                ((12, -2, 0), dict(right=(-0.25, 0.5, -0.85), item=(0.8, -0.2, -0.55), along=10))),
    # Fiore's spear: the haft turns the blow aside to the left; or the point lifted high to the right
    "spear": (((-12, 3, 0), dict(right=(-0.25, 0.4, -0.9), item=(0.6, -0.2, -0.75), along=12)),
              ((12, -2, 0), dict(right=(-0.4, -0.3, -0.85), item=(-0.3, -0.6, -0.75), along=11))),
    # the couched haft swept across; or turned out to the right, the free hand covering
    "pole_one": (((-12, 3, 0), dict(right=(-0.2, 0.1, -1.0), item=(0.6, -0.3, -0.7), left=(0.3, -0.4, -0.9))),
                 ((12, -2, 0), dict(right=(-0.35, 0.5, -0.8), item=(-0.4, 0.2, -0.9), left=(0.35, 0.1, -1.0)))),
    # Marozzo's sword and dagger: the dagger up across the face to catch high; or the main blade beats it aside
    "dual": (((-12, 3, 0), dict(right=(-0.2, 0.6, -0.8), item=(0.2, -0.2, -1.0), left=(0.2, -0.6, -0.8),
                                left_item=(-1.0, -0.2, 0.0))),
             ((12, -2, 0), dict(right=(0.1, 0.2, -1.0), item=(0.8, -0.3, -0.5), left=(0.15, 0.4, -0.9),
                                left_item=(-0.1, -1.0, -0.3)))),
}


# A shield on the left arm with a one-handed weapon (Andy's pick: a shield stance for each one-handed weapon). Hurstwic's
# Viking shield and the spear-and-shield grip: the boss forward at the chest, the weapon ready over or beside it; walking,
# the shield comes in a little; raised, the rim up to the eyes and the hips turned behind it, the weapon cocked to answer.
# stance -> (standing arms, moving arms, raised arms); the left arm holds the shield, so it is aimed with no left item,
# but for the raised shield's own arm and turn (SHIELD_GUARD, SHIELD_HIGH), which take the place of the raised left arm.
SHIELDS = {
    "dagger": (dict(right=(-0.2, 0.45, -0.85), item=(0.05, -0.2, -1.0), left=(-0.05, -0.15, -1.0)),
               dict(right=(-0.2, 0.6, -0.7), item=(0.05, -0.1, -1.0), left=(0.0, 0.1, -1.0)),
               dict(right=(-0.3, 0.3, -0.6), item=(0.1, -0.6, -0.8), left=(-0.2, -0.75, -0.65))),
    "sword": (dict(right=(-0.35, 0.35, -0.85), item=(0.1, -0.45, -0.9), left=(-0.05, -0.15, -1.0)),
              dict(right=(-0.35, 0.6, -0.7), item=(0.1, -0.2, -1.0), left=(0.0, 0.1, -1.0)),
              dict(right=(-0.4, -0.85, 0.25), item=(0.05, -0.4, -0.95), left=(-0.2, -0.75, -0.65))),
    "axe": (dict(right=(-0.3, -0.85, 0.3), item=(0.0, -0.35, 0.95), left=(-0.05, -0.15, -1.0)),
            dict(right=(-0.3, 0.7, -0.4), item=(0.05, -0.8, -0.6), left=(0.0, 0.1, -1.0)),
            dict(right=(-0.35, -0.95, 0.15), item=(0.0, -0.5, 0.85), left=(-0.2, -0.75, -0.65))),
    "mace": (dict(right=(-0.3, 0.5, -0.8), item=(0.0, -0.7, 0.7), left=(-0.05, -0.15, -1.0)),
             dict(right=(-0.3, 0.75, -0.5), item=(0.0, -0.75, 0.65), left=(0.0, 0.1, -1.0)),
             dict(right=(-0.35, -0.95, 0.15), item=(0.05, -0.25, 0.95), left=(-0.2, -0.75, -0.65))),
    "pole_one": (dict(right=(-0.4, -0.9, 0.1), item=(0.05, 0.3, -1.0), left=(-0.05, -0.15, -1.0)),
                 dict(right=(-0.2, 0.75, -0.6), item=(0.05, -0.1, -1.0), left=(0.0, 0.1, -1.0)),
                 dict(right=(-0.45, -0.9, 0.0), item=(0.05, 0.35, -1.0), left=(-0.2, -0.75, -0.65))),
}
SHIELD_RAISED = dict(yaw=-8.0, lean=2.0)  # the hips turned behind the raised shield
# The raised shield, held square to the front before the face (Andy, 2026-12-13: it clipped through the head on every
# line). Middle: the arm across before the chest, the shield tipped back a little, its rim just under the eyes. High: the
# shoulder up and forward, the arm raised, the shield tipped well back before the brow, its top rim at the crown. Each
# clears the head by about 2 pixels, the head turned with the chest or kept to the camera, and doesn't reach into the
# chest (checked against vanilla's hand and blocking-model transforms, Player Animation Library's item turn and the
# round shields' boxes).
SHIELD_GUARD = dict(left=(-0.6, -0.2, -0.7), shield=20.0)
SHIELD_HIGH = dict(left=(-0.4, -0.6, -1.0), shield=45.0, left_pos=(0.0, 2.0, -1.0))


def shield_clips(name):
    """base_pose (standing), move_pose (walking), base_guard and move_guard (the shield raised)."""
    standing, moving, raised = SHIELDS[name]
    raised = dict(raised, **SHIELD_GUARD)
    behind = turned(NARROW, **SHIELD_RAISED)
    base_pose, _ = stance_clips(NARROW, aim(NARROW, **standing))
    _, move_pose = stance_clips(NARROW, aim(NARROW, **moving))
    base_guard, move_guard = stance_clips(behind, aim(behind, **raised))
    return {"base_pose": base_pose, "move_pose": move_pose, "base_guard": base_guard, "move_guard": move_guard}


# The guard on its line (GuardStances: F and the wheel step it low, middle, high). The middle is each stance's own guard;
# high covers the head and shoulders, low the legs and hips, each in the stance's own way (Andy, 2026-12-12: "The blocks
# should all look different in high low and middle guard"). Fiery's own four sets get theirs here too.
# stance -> (feet, high arms, low arms)
LINE_HIGH = dict(lean=3.0)  # the chest up under a high guard
LINE_LOW = dict(lean=4.0)  # a little forward over gedan, the hands low in front
LINE_LOW_BACK = dict(lean=-10.0)  # sat back behind a low guard with no point to hold out: the fists', a shield's
# Low with any weapon is kendo's gedan (Andy, 2026-12-21): the hands low before the hips, the point forward and down at
# the foe's knees.
LOW_ARM, LOW_POINT = (-0.05, 0.76, -0.65), (0.1, 0.28, -0.96)
LOW_TWO_ARM, LOW_TWO_POINT = (0.25, 0.76, -0.6), (0.06, 0.26, -0.96)  # both hands, before the middle of the hips


def low_one(left=(0.3, 0.6, -0.7), **more):
    """Gedan in one hand, the free hand along {@code left}."""
    return dict(dict(right=LOW_ARM, item=LOW_POINT, left=left), **more)


def low_two(along):
    """Gedan in both hands, the left {@code along} pixels up the haft from the right."""
    return dict(right=LOW_TWO_ARM, item=LOW_TWO_POINT, along=along)


def low_pole(along):
    """Gedan with a long haft: the back hand at the right hip, the head at the foe's knees (it reaches further, so it drops less)."""
    return dict(right=(-0.2, 0.9, -0.35), item=(0.2, 0.24, -0.95), along=along)


GUARD_LINES = {
    # the sword's hanging guard over the head, blade flat; low, gedan
    "sword": (NARROW, dict(right=(-0.2, -0.95, -0.35), item=(1.0, -0.1, -0.25), left=(0.3, 0.35, -0.9)),
              low_one()),
    # Capo Ferro's prima, hand high and point down at the face; low, gedan
    "rapier": (NARROW, dict(right=(-0.1, -0.9, -0.45), item=(0.25, 0.45, -0.85), left=(0.35, -0.2, -0.9)),
               low_one(left=(0.3, 0.1, -0.95))),
    # the greatsword's hanging guard (Silver's), hilt high and blade across; low, gedan
    "greatsword": (WIDE, dict(right=(-0.2, -0.9, -0.4), item=(1.0, -0.2, -0.1), along=3),
                   low_two(3)),
    # fists: forearms up round the head; low, elbows in over the ribs and hips
    "gauntlet": (BOX, dict(right=(-0.15, -0.85, -0.5), left=(0.15, -0.85, -0.5)),
                 dict(right=(-0.25, 0.6, -0.75), left=(0.25, 0.6, -0.75))),
    # Fiore: the dagger crossed high with the left arm under it; low, gedan, the left hand out over it
    "dagger": (NARROW, dict(right=(-0.1, -0.8, -0.6), item=(0.95, 0.2, -0.25), left=(0.2, -0.55, -0.8)),
               low_one(left=(0.25, 0.45, -0.85))),
    "claw": (BOX, dict(right=(-0.2, -0.8, -0.55), item=(-0.1, -0.9, -0.3), left=(0.2, -0.8, -0.55)),
             dict(right=(-0.15, 0.7, -0.7), item=(0.05, 0.28, -0.96), left=(0.25, 0.7, -0.65))),
    # the axe on end before the face, head up; low, gedan
    "axe": (NARROW, dict(right=(-0.25, -0.5, -0.85), item=(0.1, -1.0, -0.1), left=(0.3, -0.6, -0.75)),
            low_one()),
    "mace": (NARROW, dict(right=(-0.15, -0.95, -0.3), item=(1.0, -0.2, -0.1), left=(0.3, -0.2, -0.9)),
             low_one()),
    # both hands on a haft: raised flat over the head (the demy hache high), or gedan, the head at the knees
    "haft": (WIDE, dict(right=(-0.3, -0.85, -0.45), item=(1.0, -0.1, 0.0), along=10),
             low_two(8)),
    "staff": (WIDE, dict(right=(-0.35, -0.8, -0.5), item=(1.0, -0.15, 0.0), along=12),
              low_pole(12)),
    # Meyer's Oberhut, point up; low, gedan
    "halberd": (WIDE, dict(right=(-0.3, -0.4, -0.9), item=(0.2, -0.95, -0.3), along=12),
                low_pole(12)),
    "poleaxe": (WIDE, dict(right=(-0.35, -0.8, -0.45), item=(1.0, -0.25, 0.05), along=10),
                low_pole(10)),
    "spear": (NARROW, dict(right=(-0.35, -0.75, -0.55), item=(1.0, -0.1, -0.2), along=12),
              low_pole(12)),
    "pole_one": (NARROW, dict(right=(-0.25, -0.9, -0.35), item=(0.1, 0.35, -0.95), left=(0.3, -0.3, -0.9)),
                 low_one(left=(0.3, 0.3, -0.9))),
    # both blades crossed flat over the brow, the hands up before the face (the X a blow from above drops into); low,
    # the hands low together and the points crossing on the way to the foe's knees (a pair's gedan). Both hands kept
    # forward, so a first-person view sees the cross on every line (Andy, 2026-12-18)
    "dual": (NARROW, dict(right=(-0.1, -0.65, -0.75), item=(0.85, -0.25, -0.45), left=(0.1, -0.65, -0.75),
                          left_item=(-0.85, -0.25, -0.45)),
             dict(right=(-0.05, 0.7, -0.7), item=(0.25, 0.28, -0.93), left=(0.05, 0.7, -0.7), left_item=(-0.25, 0.28, -0.93))),
}
# the shield: high, tipped back over the brow (SHIELD_HIGH); low, dropped before the shins. The weapon stays as in the
# middle guard.
SHIELD_LOW_ARM = (0.0, 0.75, -0.65)


def line_clips(feet, high, low, low_hips=LINE_LOW):
    """{base,move}_guard_{high,low} for one stance."""
    out = {}
    for line, arms_at, hips in (("high", high, LINE_HIGH), ("low", low, low_hips)):
        held = turned(feet, **hips)
        base, move = stance_clips(held, aim(held, **arms_at))
        out["base_guard_" + line], out["move_guard_" + line] = base, move
    return out


def guard_line_jobs():
    out = []
    for name, (feet, high, low) in GUARD_LINES.items():
        for clip, bones in line_clips(feet, high, low, LINE_LOW_BACK if name == "gauntlet" else LINE_LOW).items():
            out.append(("fiery_%s_%s" % (name, clip), clip, bones))
    for name in SHIELDS:
        raised = dict(SHIELDS[name][2])
        behind = turned(NARROW, **SHIELD_RAISED)
        high = dict(raised, **SHIELD_HIGH)
        low = dict(SHIELDS[name][0], left=SHIELD_LOW_ARM)
        for clip, bones in line_clips(behind, high, low, LINE_LOW_BACK).items():
            out.append(("fiery_%s_shield_%s" % (name, clip), clip, bones))
    for name, (feet, long, hanging) in GUARD_FORMS.items():
        for clip, bones in form_clips(feet, long, hanging).items():
            out.append(("fiery_%s_%s" % (name, clip), clip, bones))
    for name in SHIELDS:
        # the shield raised as on the middle line, the weapon's point out past it (or hanging over it)
        raised = dict(SHIELDS[name][2], **SHIELD_GUARD)
        behind = turned(NARROW, **SHIELD_RAISED)
        _feet, long, hanging = GUARD_FORMS[name]
        # (the long guard's hand a little wider, so the blade comes out beside the shield, not through it)
        wide = dict(raised, right=(-0.4, 0.8, -0.5), item=long["item"])
        over = dict(raised, right=hanging["right"], item=hanging["item"])
        for clip, bones in form_clips(behind, wide, over).items():
            out.append(("fiery_%s_shield_%s" % (name, clip), clip, bones))
    return out


def parries(name):
    """The stance's two parries: from its guard into the deflection, held, then back."""
    feet, _rest, guard, _source = STANCES[name]
    out = {}
    for i, (turn, parry_arms) in enumerate(PARRIES[name], 1):
        parry_feet = turned(feet, *turn)
        deflect = planted(parry_feet, guard.again(feet=parry_feet, **parry_arms))
        home = planted(feet, guard)
        out["parry_%d" % i] = [(0.0, home), (PARRY_SNAP, deflect), (PARRY_HOLD, deflect), (PARRY_END, home)]
    return out


def planted(feet, arms):
    """One keyframe: the feet and hips of {@code feet} (already turned) with these arms."""
    out = {bone: {"rotation": list(rot), "position": list(pos)} for bone, (rot, pos) in feet.items()}
    out.update(arms)
    return out


def transitions(name):
    """The stance's idle (one breath), its windup into a string's first blow and its recovery after a blow."""
    feet, rest, guard, _source = STANCES[name]
    windup_turn, windup_arms, follow_turn, follow_arms = TRANSITIONS[name]
    breath = turned(feet, lean=-1.5)
    idle = [(0.0, planted(feet, rest)),
            (IDLE / 2, planted(breath, rest.again(feet=breath, nudge_right=(0, -0.05, 0), nudge_left=(0, -0.05, 0)))),
            (IDLE, planted(feet, rest))]
    windup_feet, follow_feet = turned(feet, *windup_turn), turned(feet, *follow_turn)
    windup = planted(windup_feet, guard.again(feet=windup_feet, **windup_arms))
    follow = planted(follow_feet, guard.again(feet=follow_feet, **follow_arms))
    return {"idle": idle, "enter": [(0.0, planted(feet, rest)), (ENTER, windup)],
            "recover": [(0.0, follow), (RECOVER, planted(feet, rest))]}


# how each is played: the idle loops, the windup plays once (the blow takes over), the recovery holds the stance
LOOPS = {"idle": True, "enter": "play_once", "recover": "hold_on_last_frame", "parry_1": "play_once", "parry_2": "play_once"}


# ---- the katana's two stances (2026-12-12) -----------------------------------------------------------------------------
# Kinslauer's picks (katana stances page): the grip picks the stance. One hand is Iai, the blade kept in its scabbard at
# the left hip and every blow drawn from it (KatanaForms); two hands is Kendo, chudan by default and jodan, gedan, hasso
# and waki on the kata key. Ideas from iaido's mae (nukitsuke, kirioroshi, chiburi, noto) and kendo's five kamae; the
# poses are our own. Both stand right foot forward, square to the foe.
KENDO = {
    "waist": ([0.0, -3.0, 0.0], [0.0, -0.2, 0.6]), "body": ([0.0, -2.0, 0.0], [0.0, 0.0, 0.0]),
    "rightLeg": ([-6.0, 4.0, 1.5], [0.0, -0.2, -0.9]), "leftLeg": ([8.0, -4.0, -2.0], [0.0, -0.2, 1.6]),
}
IAI = turned(KENDO, yaw=8.0, lean=-4.0)
KATANA = ("iai", "iai_drawn", "kendo_chudan", "kendo_jodan", "kendo_gedan", "kendo_hasso", "kendo_waki")
# (Vanilla+ has none of these: no katanas, no longswords)
NOT_KITCHEN = KATANA + ("longsword", "greatblade", "dual_pair", "blade", "pole_two", "claw_one", "claw_two", "claw_pair")
# the right hand on the hilt at the left hip, the left hand on the scabbard's mouth; the blade lies back in the scabbard
IAI_REST = dict(right=(0.65, 0.75, -0.25), item=(0.3, 0.35, 0.9), left=(-0.05, 0.95, -0.3))
# the guard: the blade half out across the body, the left hand still at the scabbard (the half-drawn block)
IAI_GUARD = dict(right=(0.35, 0.35, -0.9), item=(1.0, -0.15, -0.25), left=(-0.05, 0.95, -0.3))
stance("iai", IAI, aim(IAI, **IAI_REST), aim(IAI, **IAI_GUARD),
       "iaido's mae (our own poses): the hand on the hilt at the hip, the blade half drawn to block")
# both hands on the hilt, the left at its end (along -3: below the right hand); the block is the same raised uke for all five
KENDO_BLOCK = dict(right=(-0.15, 0.3, -0.95), item=(0.5, -0.75, -0.4), along=-3)
KAMAE = {
    # chudan: the hands a fist before the navel, the point at the throat
    "chudan": dict(right=(-0.05, 0.75, -0.65), item=(0.05, -0.35, -1.0), along=-3),
    # jodan: raised over the head, the blade back and up
    "jodan": dict(right=(-0.1, -0.95, -0.3), item=(0.0, -0.5, 0.85), along=-3),
    # gedan: the point dropped to the foe's knee
    "gedan": dict(right=(-0.05, 0.85, -0.5), item=(0.05, 0.65, -0.75), along=-3),
    # hasso: the hilt by the right shoulder, the blade upright
    "hasso": dict(right=(-0.25, -0.1, -1.0), item=(0.1, -1.0, 0.25), along=-3),
    # waki: the blade hidden behind on the right, the point down and back
    "waki": dict(right=(-0.35, 0.8, 0.3), item=(-0.2, 0.4, 1.0), along=-3),
}
for _k, _arms in KAMAE.items():
    stance("kendo_" + _k, KENDO, aim(KENDO, **_arms), aim(KENDO, **KENDO_BLOCK),
           "kendo's %s no kamae (our own pose)" % _k)
# the windup: Iai's hand grips and the hips coil; Kendo's hands go up (furikaburi). The follow-through: Iai's arm out to
# the right after the draw cut, Kendo's hands forward and down after the strike
TRANSITIONS["iai"] = ((20, 4, 0), dict(right=(0.7, 0.7, -0.1), item=(0.6, 0.2, 0.8)),
                      (-25, -6, 0), dict(right=(-0.85, 0.1, -0.5), item=(-1.0, 0.05, -0.2)))
for _k in KAMAE:
    TRANSITIONS["kendo_" + _k] = ((5, 6, 0), dict(right=(-0.1, -1.0, -0.2), item=(0.0, -0.4, 0.9), along=-3),
                                  (-5, -8, 0), dict(right=(-0.05, 0.3, -1.0), item=(0.0, 0.1, -1.0), along=-3))
# the parries: Iai turns the blow on the half-drawn blade, high or low; Kendo sweeps it up (suriage) or across
PARRIES["iai"] = (((-12, 3, 0), dict(right=(0.25, -0.4, -0.9), item=(1.0, -0.3, -0.2))),
                  ((12, -2, 0), dict(right=(0.4, 0.55, -0.75), item=(0.9, 0.3, -0.3))))
for _k in KAMAE:
    PARRIES["kendo_" + _k] = (((-12, 3, 0), dict(right=(-0.15, 0.0, -1.0), item=(0.3, -0.9, -0.3), along=-3)),
                              ((12, -2, 0), dict(right=(-0.2, 0.45, -0.85), item=(-0.5, -0.5, -0.7), along=-3)))
# the guard on its line: high over the head, low before the shins
GUARD_LINES["iai"] = (IAI, dict(right=(0.15, -0.9, -0.4), item=(1.0, -0.1, -0.2), left=(-0.05, 0.95, -0.3)),
                      low_one(left=(-0.05, 0.95, -0.3)))
for _k in KAMAE:
    GUARD_LINES["kendo_" + _k] = (KENDO, dict(right=(-0.15, -0.9, -0.45), item=(1.0, -0.1, -0.2), along=-3),
                                  low_two(-3))


# The long guard and the hanging guard (GuardForms; the guard wheel's notch past the low line and past the high one), with
# the point out at the foe (Andy, 2026-12-15: "THE HANGING AND LONG GUARD ARE NOT ANIMATED CORRECTLY the point should be
# extended toward the opponent"). Before these the stance clips had no form of their own and both stood in the middle
# guard, the blade across or down. Directions are the player's (forward -z, up -y, the left +x), so the point is on the
# foe whatever the stance's turn.
# Long (Andy, 2026-12-21: the point at the foe the way the spear is couched): the hilt before the hip, the blade level
# along the line to the foe and rising, the point at their face.
# Hanging (Meyer's Hengen, the Ochs; Capo Ferro's prima): the hand high by the right temple, the point hanging down and
# forward at the foe's face.
LINE_LONG = dict(lean=4.0)  # the chest a little forward behind the point
LINE_HANGING = dict(lean=3.0)  # up under the raised hand
LONG_ARM, LONG_POINT = (-0.1, 0.72, -0.7), (0.15, -0.32, -1.0)
LONG_ONE = dict(right=LONG_ARM, item=LONG_POINT, left=(0.3, 0.8, 0.35))
HANGING_ONE = dict(right=(-0.3, -0.85, -0.45), item=(0.2, 0.4, -0.9), left=(0.3, 0.35, -0.9))
IAI_LEFT = (-0.05, 0.95, -0.3)  # (Iai keeps the left hand on the scabbard's mouth)
LONG_POLE = dict(right=(-0.3, 0.85, -0.45), item=(0.14, -0.3, -1.0), along=12)  # back hand at the hip, the point at the face
HANGING_POLE = dict(right=(-0.35, -0.75, -0.55), item=(0.2, 0.35, -0.9), along=9)


def long_two(along):
    """The long guard in both hands: the hilt before the middle of the hips, the left {@code along} pixels up it from the right."""
    return dict(right=(0.25, 0.72, -0.65), item=(0.06, -0.34, -1.0), along=along)


def hanging_two(along):
    """The hanging guard in both hands."""
    return dict(right=(-0.35, -0.75, -0.55), item=(0.2, 0.35, -0.9), along=along)


# stance -> (feet, long arms, hanging arms): every stance has both, as a player may add either to any weapon's guards
GUARD_FORMS = {
    "sword": (NARROW, LONG_ONE, HANGING_ONE),
    "rapier": (NARROW, LONG_ONE, dict(right=(-0.2, -0.9, -0.4), item=(0.15, 0.4, -0.9), left=(0.35, -0.2, -0.9))),
    "greatsword": (WIDE, long_two(3), hanging_two(3)),
    "dagger": (NARROW, LONG_ONE, HANGING_ONE),
    # hands with no hilt: the lead claws (or fist) out at the foe's face, the other hand back at the ribs; hanging, the
    # weapon hand high by the temple, the claws turned down at the face, the other across under it
    "claw": (BOX, dict(right=(0.0, 0.1, -1.0), item=(0.05, -0.05, -1.0), left=(0.3, 0.7, -0.4)),
             dict(right=(-0.3, -0.8, -0.5), item=(0.15, 0.45, -0.88), left=(0.1, 0.3, -0.95))),
    "gauntlet": (BOX, dict(right=(0.0, 0.0, -1.0), left=(0.25, 0.6, -0.6)),
                 dict(right=(-0.2, -0.85, -0.5), left=(0.0, 0.3, -0.95))),
    "axe": (NARROW, LONG_ONE, HANGING_ONE),
    "mace": (NARROW, LONG_ONE, HANGING_ONE),
    "haft": (WIDE, long_two(8), hanging_two(8)),
    "staff": (WIDE, LONG_POLE, HANGING_POLE),
    "halberd": (WIDE, LONG_POLE, HANGING_POLE),
    "poleaxe": (WIDE, dict(LONG_POLE, along=10), HANGING_POLE),
    "spear": (NARROW, LONG_POLE, HANGING_POLE),
    "pole_one": (NARROW, LONG_ONE, HANGING_ONE),
    # a pair: the main point out at the face, the off blade upright by the chest to beat aside; hanging, the main hand
    # high and its point down, the off blade held across the chest under it
    "dual": (NARROW, dict(LONG_ONE, left=(0.25, 0.3, -0.92), left_item=(-0.25, -0.85, -0.45)),
             dict(HANGING_ONE, left=(0.2, 0.3, -0.93), left_item=(-0.6, -0.2, -0.78))),
    "iai": (IAI, dict(LONG_ONE, left=IAI_LEFT), dict(HANGING_ONE, left=IAI_LEFT)),
}
for _k in KAMAE:
    GUARD_FORMS["kendo_" + _k] = (KENDO, long_two(-3), dict(right=(-0.3, -0.8, -0.5), item=(0.2, 0.35, -0.9), along=-3))

# Iai with the blade out (Andy, 2026-12-17: "the katana stays drawn", until the grip switch sends it home): held low in
# the right hand, the point forward and down at the foe's knee, the left hand still on the scabbard's mouth; on guard
# the blade comes up across the body as the half-drawn block does. The windup goes back over the right shoulder (no
# hilt to grip at the hip); the parries and guard lines are the half-drawn blade's.
IAI_DRAWN_REST = dict(right=(-0.2, 0.85, -0.5), item=(0.15, 0.4, -0.9), left=IAI_LEFT)
stance("iai_drawn", IAI, aim(IAI, **IAI_DRAWN_REST), aim(IAI, right=(0.3, 0.2, -0.95), item=(1.0, -0.3, -0.2), left=IAI_LEFT),
       "iaido with the blade out (our own pose): low in one hand, the point at the knee")
TRANSITIONS["iai_drawn"] = ((15, 4, 0), dict(right=(-0.45, -0.7, 0.3), item=(-0.2, -0.6, 0.8), left=IAI_LEFT),
                            TRANSITIONS["iai"][2], TRANSITIONS["iai"][3])
PARRIES["iai_drawn"] = PARRIES["iai"]
GUARD_LINES["iai_drawn"] = GUARD_LINES["iai"]
GUARD_FORMS["iai_drawn"] = GUARD_FORMS["iai"]


def form_clips(feet, long, hanging):
    """{base,move}_guard_{long,hanging} for one stance."""
    out = {}
    for form, arms_at, hips in (("long", long, LINE_LONG), ("hanging", hanging, LINE_HANGING)):
        held = turned(feet, **hips)
        base, move = stance_clips(held, aim(held, **arms_at))
        out["base_guard_" + form], out["move_guard_" + form] = base, move
    return out


# ---- the longsword (2026-12-17) -----------------------------------------------------------------------------------------
# Andy's pick page (weapon animations, after a sword showcase clip he linked; ideas from its frames only, nothing of it
# used): the longsword gets its own stance and swings, both hands by default and its own one-handed set on the Grip
# switch; every moment animated (the draw on taking it in hand, the idle, every blow, the guards, parries and an
# inspect); swings bigger and clearer but at today's pace. The guards are Liechtenauer's and Meyer's: Pflug (the plough,
# hilt at the hip, point at the face) to guard, Alber (the fool, point to the ground) at rest; vom Tag high, gedan low,
# Langort long and Ochs hanging on the guard wheel. Both hands: the left on the grip below the right (along -3.5).
LONG_GRIP = -3.5
LONGSWORD_REST = dict(right=(-0.1, 0.85, -0.5), item=(0.55, 0.45, -0.7), along=LONG_GRIP)
LONGSWORD_GUARD = dict(right=(-0.2, 0.55, -0.8), item=(0.6, -0.65, -0.45), along=LONG_GRIP)
stance("longsword", WIDE, aim(WIDE, **LONGSWORD_REST), aim(WIDE, **LONGSWORD_GUARD),
       "Liechtenauer and Meyer: Alber at rest, the point to the ground; the blade up across the chest to guard")
# one hand (the Grip switch, with the Might for it): a sword's guard held longer, the free hand back by the hip
LONGSWORD_ONE_REST = dict(right=(-0.15, 0.8, -0.55), item=(0.25, 0.35, -0.9), left=(0.3, 0.75, -0.3))
LONGSWORD_ONE_GUARD = dict(right=(-0.2, 0.35, -0.9), item=(0.6, -0.65, -0.45), left=(0.3, 0.45, -0.85))
stance("longsword_one", NARROW, aim(NARROW, **LONGSWORD_ONE_REST), aim(NARROW, **LONGSWORD_ONE_GUARD),
       "the longsword in one hand: point low at rest, the blade up across the chest to guard, the free hand back")
# the windup: up over the right shoulder (vom Tag); the follow-through: through and low across the left hip
TRANSITIONS["longsword"] = ((25, 5, 0), dict(right=(-0.4, -0.9, 0.1), item=(0.05, -0.6, 0.8), along=LONG_GRIP),
                            (-30, -8, 0), dict(right=(0.35, 0.85, -0.45), item=(0.85, 0.4, -0.4), along=LONG_GRIP))
TRANSITIONS["longsword_one"] = ((22, 5, 0), dict(right=(-0.45, -0.85, 0.2), item=(0.0, -0.5, 0.85), left=(0.35, 0.3, -0.9)),
                                (-28, -8, 0), dict(right=(0.4, 0.8, -0.45), item=(0.85, 0.35, -0.4), left=(0.35, 0.75, 0.1)))
# the parries: the blade taken up high on the left against a blow from above (the Krone); or swept down and across on
# the right against one low
PARRIES["longsword"] = (((-12, 3, 0), dict(right=(-0.2, -0.6, -0.8), item=(0.9, -0.4, -0.2), along=LONG_GRIP)),
                        ((12, -2, 0), dict(right=(-0.3, 0.5, -0.8), item=(-0.5, 0.6, -0.65), along=LONG_GRIP)))
PARRIES["longsword_one"] = (((-12, 3, 0), dict(right=(-0.2, -0.65, -0.75), item=(0.9, -0.4, -0.2), left=(0.35, 0.2, -0.9))),
                            ((12, -2, 0), dict(right=(-0.3, 0.5, -0.8), item=(-0.5, 0.6, -0.65), left=(0.35, 0.4, -0.85))))
# the lines: vom Tag high (the hilt over the right shoulder, the blade up); gedan low (the point at the foe's knees)
GUARD_LINES["longsword"] = (WIDE, dict(right=(-0.3, -0.85, -0.4), item=(0.1, -0.95, 0.3), along=LONG_GRIP),
                            low_two(LONG_GRIP))
GUARD_LINES["longsword_one"] = (NARROW, dict(right=(-0.3, -0.9, -0.3), item=(0.1, -0.95, 0.3), left=(0.3, 0.3, -0.9)),
                                low_one())
# the long guard (the hilt before the hips, the point at the face) and Ochs (the hilt by the right temple, the point down at the face)
GUARD_FORMS["longsword"] = (WIDE, long_two(LONG_GRIP), hanging_two(LONG_GRIP))
GUARD_FORMS["longsword_one"] = (NARROW, LONG_ONE, HANGING_ONE)


SUBSTEPS = 4  # keys put between two of a swing's, so the blade sweeps along its arc and not the angles' shortcut


def _between(a, b, k):
    """{@code k} of the way from one arm direction to another, along the arc between them (None stays None)."""
    if a is None or b is None:
        return a if k < 0.5 else b
    v = [x + (y - x) * k for x, y in zip(_norm(a), _norm(b))]
    return tuple(v) if sum(c * c for c in v) > 1e-6 else a


def _swing(feet, frames, grip):
    """
    A swing's keys: (seconds, (yaw, lean, step), arms), {@code grip} the hands' (along, or the free left arm). Between
    two keys the arms are aimed again {@link SUBSTEPS} times along the way, so the blade travels the arc it was keyed on.
    """
    full = [(t, turn, dict(grip, **arms)) for t, turn, arms in frames]
    out = []
    for i, (t, turn, arms) in enumerate(full):
        if i > 0:
            t0, turn0, arms0 = full[i - 1]
            for n in range(1, SUBSTEPS):
                k = n / SUBSTEPS
                mid = {key: _between(arms0.get(key), arms.get(key), k) for key in ("right", "item", "left", "left_item")}
                a0, a1 = arms0.get("along"), arms.get("along")
                mid["along"] = None if a0 is None or a1 is None else a0 + (a1 - a0) * k
                f = turned(feet, *(x + (y - x) * k for x, y in zip(turn0, turn)))
                out.append((t0 + (t - t0) * k, pose(f, **mid)))
        out.append((t, pose(turned(feet, *turn), **arms)))
    return out


# The swings (Better Combat attacks: each clip is stretched to the swing's time, so a key at 0.5 is the blow landing at
# an upswing of 0.5). Bigger and clearer than the stock ones: the hips turn into every blow, the blade starts well back
# and carries through (from the showcase clip's frames: a full wind-up, the blade in a wide arc, a follow-through past
# the far hip, then back to guard). Named so the string reads their shape (RegionSwings#motion, Steer): a vertical cut
# opens on W, the side cuts go to A and D, the thrust to S; the overhead is the finisher.
LONG_GUARD_ARMS = dict(right=LONGSWORD_GUARD["right"], item=LONGSWORD_GUARD["item"])
LONG_TWO = dict(along=LONG_GRIP)
SWINGS_TWO = {
    # the Oberhau: from vom Tag over the right shoulder, down through the foe on the diagonal to the left hip
    "slash_vertical": [
        (0.0, (25, 5, 0), dict(right=(-0.4, -0.9, 0.1), item=(0.05, -0.6, 0.8))),
        (0.25, (18, 6, 0), dict(right=(-0.3, -0.95, -0.25), item=(-0.25, -0.95, -0.15))),
        (0.5, (-5, -6, 1), dict(right=(-0.05, 0.05, -1.0), item=(0.45, 0.35, -0.8))),
        (0.72, (-28, -9, 1), dict(right=(0.35, 0.85, -0.45), item=(0.85, 0.45, -0.3))),
        (1.0, (0, 0, 0), LONG_GUARD_ARMS),
    ],
    # a level cut from the right: the blade back past the right hip, swept round through the foe to the left
    "slash_horizontal_right": [
        (0.0, (32, 2, 0), dict(right=(-0.8, 0.05, -0.2), item=(-0.6, -0.1, 0.8))),
        (0.25, (20, 0, 0), dict(right=(-0.6, -0.05, -0.75), item=(-0.95, -0.05, -0.3))),
        (0.5, (0, -4, 1), dict(right=(-0.05, -0.05, -1.0), item=(0.3, 0.0, -1.0))),
        (0.72, (-30, -6, 1), dict(right=(0.6, 0.15, -0.75), item=(1.0, 0.05, 0.15))),
        (1.0, (0, 0, 0), LONG_GUARD_ARMS),
    ],
    # the same from the left, the wrists turned over (the Zwerchhau's other side)
    "slash_horizontal_left": [
        (0.0, (-28, 2, 0), dict(right=(0.5, 0.1, -0.8), item=(0.9, -0.15, 0.4))),
        (0.25, (-18, 0, 0), dict(right=(0.3, 0.0, -0.95), item=(0.85, -0.1, -0.5))),
        (0.5, (5, -4, 1), dict(right=(-0.05, -0.05, -1.0), item=(-0.3, -0.05, -1.0))),
        (0.72, (30, -6, 1), dict(right=(-0.6, -0.15, -0.7), item=(-1.0, -0.15, 0.1))),
        (1.0, (0, 0, 0), LONG_GUARD_ARMS),
    ],
    # the thrust out of Ochs: the hilt drawn back by the right temple, then driven out to Langort with a step
    "stab_right": [
        (0.0, (15, 3, 0), dict(right=(-0.35, -0.75, -0.55), item=(0.2, 0.35, -0.9))),
        (0.28, (22, 4, 0), dict(right=(-0.5, -0.45, 0.15), item=(0.05, 0.05, -1.0))),
        (0.5, (-6, -9, 2.5), dict(right=(-0.02, 0.1, -1.0), item=(0.0, 0.05, -1.0))),
        (0.7, (-6, -8, 2.5), dict(right=(-0.02, 0.12, -1.0), item=(0.0, 0.08, -1.0))),
        (1.0, (0, 0, 0), LONG_GUARD_ARMS),
    ],
    # the Scheitelhau, the finisher: raised high behind the head, held a beat, then straight down onto the crown
    "overhead": [
        (0.0, (0, 0, 0), LONG_GUARD_ARMS),
        (0.3, (5, 9, 0), dict(right=(-0.2, -1.0, 0.2), item=(0.0, -0.3, 1.0))),
        (0.45, (5, 11, 0), dict(right=(-0.2, -1.0, 0.3), item=(0.0, -0.1, 1.0))),
        (0.52, (3, 2, 1), dict(right=(-0.1, -0.95, -0.3), item=(0.0, -1.0, -0.1))),
        (0.6, (0, -14, 2), dict(right=(-0.05, 0.35, -0.95), item=(0.0, 0.6, -0.8))),
        (0.8, (0, -12, 2), dict(right=(-0.05, 0.8, -0.6), item=(0.05, 0.95, -0.3))),
        (1.0, (0, 0, 0), LONG_GUARD_ARMS),
    ],
}
# one hand: the same blows from a narrower stance, the free hand thrown out to balance them
ONE_GUARD_ARMS = dict(right=LONGSWORD_ONE_GUARD["right"], item=LONGSWORD_ONE_GUARD["item"], left=LONGSWORD_ONE_GUARD["left"])
SWINGS_ONE = {
    "slash_vertical": [
        (0.0, (22, 5, 0), dict(right=(-0.45, -0.85, 0.2), item=(0.0, -0.5, 0.85), left=(0.35, 0.3, -0.9))),
        (0.25, (15, 6, 0), dict(right=(-0.35, -0.95, -0.2), item=(-0.25, -0.95, -0.15), left=(0.4, 0.2, -0.85))),
        (0.5, (-5, -6, 1), dict(right=(-0.05, 0.05, -1.0), item=(0.45, 0.35, -0.8), left=(0.45, 0.6, 0.2))),
        (0.72, (-26, -8, 1), dict(right=(0.4, 0.8, -0.45), item=(0.85, 0.45, -0.3), left=(0.35, 0.75, 0.35))),
        (1.0, (0, 0, 0), ONE_GUARD_ARMS),
    ],
    "slash_horizontal_right": [
        (0.0, (30, 2, 0), dict(right=(-0.85, 0.05, 0.0), item=(-0.6, -0.1, 0.8), left=(0.4, 0.2, -0.9))),
        (0.25, (18, 0, 0), dict(right=(-0.65, -0.05, -0.7), item=(-0.95, -0.05, -0.3), left=(0.5, 0.3, -0.6))),
        (0.5, (0, -4, 1), dict(right=(-0.05, -0.05, -1.0), item=(0.3, 0.0, -1.0), left=(0.6, 0.4, 0.2))),
        (0.72, (-30, -6, 1), dict(right=(0.65, 0.15, -0.7), item=(1.0, 0.05, 0.15), left=(0.3, 0.6, 0.6))),
        (1.0, (0, 0, 0), ONE_GUARD_ARMS),
    ],
    "slash_horizontal_left": [
        (0.0, (-28, 2, 0), dict(right=(0.55, 0.15, -0.75), item=(0.9, -0.15, 0.4), left=(0.3, 0.7, 0.4))),
        (0.25, (-18, 0, 0), dict(right=(0.35, 0.0, -0.95), item=(0.85, -0.1, -0.5), left=(0.4, 0.6, 0.2))),
        (0.5, (5, -4, 1), dict(right=(-0.05, -0.05, -1.0), item=(-0.3, -0.05, -1.0), left=(0.5, 0.3, -0.5))),
        (0.72, (30, -6, 1), dict(right=(-0.7, -0.15, -0.65), item=(-1.0, -0.15, 0.1), left=(0.4, 0.2, -0.9))),
        (1.0, (0, 0, 0), ONE_GUARD_ARMS),
    ],
    "stab_right": [
        (0.0, (15, 3, 0), dict(right=(-0.35, -0.75, -0.55), item=(0.2, 0.35, -0.9), left=(0.3, 0.35, -0.9))),
        (0.28, (25, 4, 0), dict(right=(-0.55, -0.4, 0.25), item=(0.05, 0.05, -1.0), left=(0.35, 0.3, -0.9))),
        (0.5, (-10, -9, 2.5), dict(right=(-0.02, 0.1, -1.0), item=(0.0, 0.05, -1.0), left=(0.5, 0.5, 0.5))),
        (0.7, (-10, -8, 2.5), dict(right=(-0.02, 0.12, -1.0), item=(0.0, 0.08, -1.0), left=(0.5, 0.5, 0.5))),
        (1.0, (0, 0, 0), ONE_GUARD_ARMS),
    ],
    "overhead": [
        (0.0, (0, 0, 0), ONE_GUARD_ARMS),
        (0.3, (5, 9, 0), dict(right=(-0.25, -1.0, 0.25), item=(0.0, -0.3, 1.0), left=(0.35, 0.1, -0.95))),
        (0.45, (5, 11, 0), dict(right=(-0.25, -1.0, 0.35), item=(0.0, -0.1, 1.0), left=(0.35, 0.05, -0.95))),
        (0.52, (3, 2, 1), dict(right=(-0.1, -0.95, -0.3), item=(0.0, -1.0, -0.1), left=(0.4, 0.3, -0.6))),
        (0.6, (0, -14, 2), dict(right=(-0.05, 0.35, -0.95), item=(0.0, 0.6, -0.8), left=(0.4, 0.65, 0.3))),
        (0.8, (0, -12, 2), dict(right=(-0.05, 0.8, -0.6), item=(0.05, 0.95, -0.3), left=(0.4, 0.75, 0.3))),
        (1.0, (0, 0, 0), ONE_GUARD_ARMS),
    ],
}
for _k, _frames in SWINGS_TWO.items():
    MOVES["longsword_two_handed_" + _k] = _swing(WIDE, _frames, LONG_TWO)
for _k, _frames in SWINGS_ONE.items():
    MOVES["longsword_one_handed_" + _k] = _swing(NARROW, _frames, {})

# A pair (Andy's pick: hand about, ending in an X cross cut and a double sweep; from the showcase clip's frames). The two
# cuts are keyed for the right hand with the left blade held up to beat aside; the off hand's blows play them mirrored,
# so the string goes right, left, right... The X cross raises both blades over the head, wide, and brings them down
# together so they cross in front; the double sweep winds both back past the right hip and carries them level round to
# the left together. Played by combat.DualWield's pair string (BetterCombatClash); a pick in the Within still wins.
DUAL_REST = dict(right=(-0.1, 0.6, -0.8), item=(0.1, -0.3, -1.0), left=(0.1, 0.5, -0.9), left_item=(-0.1, -1.0, -0.3))
SWINGS_DUAL = {
    # a diagonal from over the right shoulder to the left hip, the left blade drawn back out of the way
    "slash_vertical": [
        (0.0, (25, 5, 0), dict(right=(-0.45, -0.85, 0.15), item=(0.0, -0.6, 0.8), left=(0.2, 0.4, -0.9), left_item=(-0.3, -0.9, -0.3))),
        (0.25, (18, 6, 0), dict(right=(-0.35, -0.95, -0.2), item=(-0.25, -0.95, -0.15), left=(0.25, 0.45, -0.85), left_item=(-0.3, -0.9, -0.3))),
        (0.5, (-5, -6, 1), dict(right=(-0.05, 0.05, -1.0), item=(0.45, 0.35, -0.8), left=(0.3, 0.6, -0.4), left_item=(-0.1, -0.95, 0.2))),
        (0.72, (-28, -8, 1), dict(right=(0.4, 0.8, -0.45), item=(0.85, 0.45, -0.3), left=(0.35, 0.65, 0.2), left_item=(0.2, -0.9, 0.3))),
        (1.0, (0, 0, 0), DUAL_REST),
    ],
    # a level cut from the right, the left blade kept up before the face
    "slash_horizontal_right": [
        (0.0, (30, 2, 0), dict(right=(-0.85, 0.05, 0.0), item=(-0.6, -0.1, 0.8), left=(0.1, 0.45, -0.9), left_item=(-0.2, -1.0, -0.2))),
        (0.25, (18, 0, 0), dict(right=(-0.65, -0.05, -0.7), item=(-0.95, -0.05, -0.3), left=(0.15, 0.5, -0.85), left_item=(-0.2, -1.0, -0.2))),
        (0.5, (0, -4, 1), dict(right=(-0.05, -0.05, -1.0), item=(0.3, 0.0, -1.0), left=(0.35, 0.6, -0.4), left_item=(0.0, -0.95, 0.25))),
        (0.72, (-30, -6, 1), dict(right=(0.65, 0.15, -0.7), item=(1.0, 0.05, 0.15), left=(0.35, 0.65, 0.2), left_item=(0.2, -0.9, 0.3))),
        (1.0, (0, 0, 0), DUAL_REST),
    ],
    # the X cross: both blades raised high and wide, held a beat, then down together so they cross before the chest
    "cross_vertical": [
        (0.0, (0, 0, 0), DUAL_REST),
        (0.3, (0, 8, 0), dict(right=(-0.4, -0.9, 0.1), item=(-0.2, -0.5, 0.85), left=(0.4, -0.9, 0.1), left_item=(0.2, -0.5, 0.85))),
        (0.42, (0, 10, 0), dict(right=(-0.45, -0.9, 0.15), item=(-0.2, -0.35, 0.9), left=(0.45, -0.9, 0.15), left_item=(0.2, -0.35, 0.9))),
        (0.5, (0, -8, 1.5), dict(right=(0.1, 0.1, -1.0), item=(0.5, 0.5, -0.7), left=(-0.1, 0.1, -1.0), left_item=(-0.5, 0.5, -0.7))),
        (0.72, (0, -10, 1.5), dict(right=(0.45, 0.8, -0.4), item=(0.8, 0.55, -0.2), left=(-0.45, 0.8, -0.4), left_item=(-0.8, 0.55, -0.2))),
        (1.0, (0, 0, 0), DUAL_REST),
    ],
    # the double sweep: both blades back past the right hip, then level round together to the left
    "sweep_horizontal_right": [
        (0.0, (35, 3, 0), dict(right=(-0.85, 0.05, 0.0), item=(-0.6, -0.05, 0.8), left=(-0.5, 0.1, -0.6), left_item=(-0.9, -0.05, 0.4))),
        (0.25, (22, 0, 0), dict(right=(-0.65, 0.0, -0.7), item=(-0.95, 0.0, -0.3), left=(-0.3, 0.05, -0.9), left_item=(-0.9, 0.0, -0.45))),
        (0.5, (0, -4, 1), dict(right=(-0.05, 0.0, -1.0), item=(0.3, 0.0, -1.0), left=(0.15, 0.05, -1.0), left_item=(0.4, 0.1, -0.95))),
        (0.72, (-32, -6, 1), dict(right=(0.65, 0.15, -0.7), item=(1.0, 0.05, 0.15), left=(0.75, 0.2, -0.3), left_item=(0.95, 0.1, 0.35))),
        (1.0, (0, 0, 0), DUAL_REST),
    ],
}
for _k, _frames in SWINGS_DUAL.items():
    MOVES["dual_pair_" + _k] = _swing(NARROW, _frames, {})

# The draw (taken in hand) and the inspect (Andy's pick: from the ] wheel's Utility page out of a fight, and by itself
# after standing a while). The draw: the right hand at the left hip, the blade brought out and up before the face, then
# down into the rest. The inspect: the blade raised upright, the left hand up on it, tipped flat to sight down the edge,
# turned over, then lowered. stance -> {clip: [(seconds, (yaw, lean, step), arms)]}
SHOWS = {}
_DRAW_START = dict(right=(0.6, 0.75, -0.25), item=(0.3, 0.35, 0.9), left=(-0.05, 0.95, -0.3))
_DRAW_UP = dict(right=(-0.1, -0.45, -0.9), item=(0.15, -0.95, -0.2), left=(0.3, 0.6, -0.6))
SHOWS["longsword"] = {
    "draw": [(0.0, (12, 2, 0), _DRAW_START), (0.3, (-4, 3, 0), _DRAW_UP),
             (0.55, (0, 0, 0), dict(right=(-0.15, 0.3, -0.95), item=(0.4, -0.85, -0.3), along=LONG_GRIP)),
             (0.8, (0, 0, 0), LONGSWORD_REST)],
    "inspect": [(0.0, (0, 0, 0), LONGSWORD_REST),
                (0.5, (0, 2, 0), dict(right=(-0.1, 0.3, -0.95), item=(0.0, -1.0, 0.05), along=7)),
                (1.3, (-6, 1, 0), dict(right=(-0.1, 0.25, -0.95), item=(0.95, -0.15, -0.25), along=7)),
                (2.0, (-6, 1, 0), dict(right=(-0.1, 0.25, -0.95), item=(0.95, -0.2, -0.25), along=7)),
                (2.6, (6, 2, 0), dict(right=(-0.15, 0.25, -0.95), item=(-0.2, -0.95, 0.15), along=7)),
                (3.2, (0, 0, 0), LONGSWORD_REST)],
}
SHOWS["longsword_one"] = {
    "draw": [(0.0, (12, 2, 0), _DRAW_START), (0.3, (-4, 3, 0), _DRAW_UP),
             (0.55, (0, 0, 0), dict(right=(-0.15, 0.3, -0.95), item=(0.4, -0.85, -0.3), left=(0.3, 0.7, -0.4))),
             (0.8, (0, 0, 0), LONGSWORD_ONE_REST)],
    "inspect": [(0.0, (0, 0, 0), LONGSWORD_ONE_REST),
                (0.5, (0, 2, 0), dict(right=(-0.1, 0.3, -0.95), item=(0.0, -1.0, 0.05), left=(0.2, 0.25, -0.95))),
                (1.3, (-6, 1, 0), dict(right=(-0.1, 0.25, -0.95), item=(0.95, -0.15, -0.25), left=(0.3, 0.2, -0.95))),
                (2.0, (-6, 1, 0), dict(right=(-0.1, 0.25, -0.95), item=(0.95, -0.2, -0.25), left=(0.3, 0.2, -0.95))),
                (2.6, (6, 2, 0), dict(right=(-0.15, 0.25, -0.95), item=(-0.2, -0.95, 0.15), left=(0.2, 0.25, -0.95))),
                (3.2, (0, 0, 0), LONGSWORD_ONE_REST)],
}
# The katana (Andy's picks): Kendo draws from the left hip into chudan and looks the blade over; Iai with the blade
# out looks it over the same way in one hand (Iai never draws on taking it up: the blade starts in its scabbard).
_CHUDAN = dict(right=(-0.05, 0.75, -0.65), item=(0.05, -0.35, -1.0), along=-3)
SHOWS["kendo_chudan"] = {
    "draw": [(0.0, (12, 2, 0), _DRAW_START), (0.3, (-4, 3, 0), _DRAW_UP),
             (0.55, (0, 0, 0), dict(right=(-0.15, 0.3, -0.95), item=(0.4, -0.85, -0.3), along=-3)),
             (0.8, (0, 0, 0), _CHUDAN)],
    "inspect": [(0.0, (0, 0, 0), _CHUDAN),
                (0.5, (0, 2, 0), dict(right=(-0.1, 0.3, -0.95), item=(0.0, -1.0, 0.05), left=(0.2, 0.25, -0.95))),
                (1.3, (-6, 1, 0), dict(right=(-0.1, 0.25, -0.95), item=(0.95, -0.15, -0.25), left=(0.3, 0.2, -0.95))),
                (2.0, (-6, 1, 0), dict(right=(-0.1, 0.25, -0.95), item=(0.95, -0.2, -0.25), left=(0.3, 0.2, -0.95))),
                (2.6, (6, 2, 0), dict(right=(-0.15, 0.25, -0.95), item=(-0.2, -0.95, 0.15), left=(0.2, 0.25, -0.95))),
                (3.2, (0, 0, 0), _CHUDAN)],
}
SHOWS["iai_drawn"] = {
    "draw": [(0.0, (12, 2, 0), _DRAW_START), (0.3, (-4, 3, 0), _DRAW_UP), (0.8, (0, 0, 0), IAI_DRAWN_REST)],
    "inspect": [(0.0, (0, 0, 0), IAI_DRAWN_REST),
                (0.5, (0, 2, 0), dict(right=(-0.1, 0.3, -0.95), item=(0.0, -1.0, 0.05), left=IAI_LEFT)),
                (1.3, (-6, 1, 0), dict(right=(-0.1, 0.25, -0.95), item=(0.95, -0.15, -0.25), left=IAI_LEFT)),
                (2.0, (-6, 1, 0), dict(right=(-0.1, 0.25, -0.95), item=(0.95, -0.2, -0.25), left=IAI_LEFT)),
                (2.6, (6, 2, 0), dict(right=(-0.15, 0.25, -0.95), item=(-0.2, -0.95, 0.15), left=IAI_LEFT)),
                (3.2, (0, 0, 0), IAI_DRAWN_REST)],
}
LOOPS["draw"] = "play_once"
LOOPS["inspect"] = "play_once"


def shows(name):
    """The stance's draw and inspect clips: (clip, frames)."""
    feet = STANCES[name][0] if name in STANCES else NARROW  # (Fiery's own stances, the sword's: narrow)
    return {clip: _swing(feet, frames, {}) for clip, frames in SHOWS[name].items()}


# ---- the greatsword (2026-12-17) ----------------------------------------------------------------------------------------
# Andy's pick page, the greatsword: "on the shoulder while walking, held low across the body when standing, as in the
# clip" (the showcase clip's frames, ideas only); swings bigger and clearer at today's pace. Fiery's own greatsword clips
# stay for a sword taken in both hands; a real greatsword (a claymore, a zweihander: WeaponKind GREATSWORD, not a
# longsword) stands in this one. Both hands, the left below the right on the long grip.
GREAT_GRIP = -4.5
GREAT_REST = dict(right=(-0.05, 0.9, -0.4), item=(0.7, 0.45, -0.55), along=GREAT_GRIP)  # low across the body, point to the left
GREAT_GUARD = dict(right=(-0.2, 0.5, -0.85), item=(0.35, -0.85, -0.4), along=GREAT_GRIP)  # raised upright before the face
stance("greatblade", WIDE, aim(WIDE, **GREAT_REST), aim(WIDE, **GREAT_GUARD),
       "the showcase clip's greatsword (ideas only): low across the body at rest, raised upright to guard")
# walking, the blade rides the right shoulder, the right hand at the chest and the left on the pommel
CARRY = {"greatblade": dict(right=(-0.25, 0.1, -0.95), item=(-0.15, -0.55, 0.8), along=GREAT_GRIP)}
TRANSITIONS["greatblade"] = ((30, 6, 0), dict(right=(-0.55, -0.75, 0.3), item=(-0.2, -0.6, 0.8), along=GREAT_GRIP),
                             (-32, -10, 0), dict(right=(0.3, 0.85, -0.45), item=(0.9, 0.35, -0.3), along=GREAT_GRIP))
PARRIES["greatblade"] = (((-12, 3, 0), dict(right=(-0.25, -0.65, -0.7), item=(0.95, -0.3, -0.1), along=GREAT_GRIP)),
                         ((12, -2, 0), dict(right=(-0.25, 0.4, -0.85), item=(-0.35, -0.85, -0.4), along=GREAT_GRIP)))
GUARD_LINES["greatblade"] = (WIDE, dict(right=(-0.25, -0.85, -0.45), item=(1.0, -0.2, -0.1), along=GREAT_GRIP),
                             low_two(GREAT_GRIP))
GUARD_FORMS["greatblade"] = (WIDE, long_two(GREAT_GRIP), hanging_two(GREAT_GRIP))
GREAT_GUARD_ARMS = dict(right=GREAT_GUARD["right"], item=GREAT_GUARD["item"])
SWINGS_GREAT = {
    # a great sweep from the right: the blade dragged back past the right hip, round through the foe and on past the left
    "slash_horizontal_right": [
        (0.0, (38, 3, 0), dict(right=(-0.85, 0.2, 0.1), item=(-0.5, 0.05, 0.9))),
        (0.25, (24, 1, 0), dict(right=(-0.7, 0.05, -0.65), item=(-0.95, 0.0, -0.3))),
        (0.5, (0, -5, 1.5), dict(right=(-0.05, 0.0, -1.0), item=(0.3, 0.05, -1.0))),
        (0.75, (-38, -8, 1.5), dict(right=(0.65, 0.25, -0.7), item=(1.0, 0.1, 0.25))),
        (1.0, (0, 0, 0), GREAT_GUARD_ARMS),
    ],
    # and back from the left, the wrists rolled over
    "slash_horizontal_left": [
        (0.0, (-34, 3, 0), dict(right=(0.55, 0.2, -0.75), item=(0.85, -0.05, 0.5))),
        (0.25, (-22, 1, 0), dict(right=(0.35, 0.05, -0.95), item=(0.9, -0.05, -0.45))),
        (0.5, (6, -5, 1.5), dict(right=(-0.05, 0.0, -1.0), item=(-0.3, 0.0, -1.0))),
        (0.75, (38, -8, 1.5), dict(right=(-0.7, -0.1, -0.65), item=(-1.0, -0.05, 0.15))),
        (1.0, (0, 0, 0), GREAT_GUARD_ARMS),
    ],
    # the heavy slam: raised high over the head and back, held, then down to the ground before the feet
    "slam_heavy": [
        (0.0, (0, 0, 0), GREAT_GUARD_ARMS),
        (0.25, (6, 12, 0), dict(right=(-0.2, -1.0, 0.25), item=(0.0, -0.35, 1.0))),
        (0.4, (6, 14, 0), dict(right=(-0.2, -1.0, 0.35), item=(0.0, -0.15, 1.0))),
        (0.46, (3, 4, 1), dict(right=(-0.1, -0.95, -0.3), item=(0.0, -1.0, -0.1))),
        (0.55, (0, -20, 2.5), dict(right=(-0.05, 0.45, -0.9), item=(0.0, 0.75, -0.65))),
        (0.8, (0, -18, 2.5), dict(right=(-0.05, 0.6, -0.8), item=(0.05, 0.85, -0.5))),
        (1.0, (0, 0, 0), GREAT_GUARD_ARMS),
    ],
    # the rising cut: from low across the left, up through the foe to high on the right
    "rising_cut": [
        (0.0, (-20, -6, 0), dict(right=(0.3, 0.85, -0.4), item=(0.75, 0.5, -0.4))),
        (0.25, (-12, -6, 0), dict(right=(0.1, 0.8, -0.6), item=(0.4, 0.65, -0.65))),
        (0.5, (8, 2, 1), dict(right=(-0.15, 0.0, -1.0), item=(-0.2, -0.55, -0.8))),
        (0.75, (22, 6, 1), dict(right=(-0.4, -0.85, -0.3), item=(-0.45, -0.85, 0.25))),
        (1.0, (0, 0, 0), GREAT_GUARD_ARMS),
    ],
}
for _k, _frames in SWINGS_GREAT.items():
    MOVES["greatblade_two_handed_" + _k] = _swing(WIDE, _frames, dict(along=GREAT_GRIP))
SHOWS["greatblade"] = {
    # off the shoulder and down into the rest
    "draw": [(0.0, (0, 0, 0), CARRY["greatblade"]),
             (0.35, (-4, 3, 0), dict(right=(-0.15, -0.5, -0.85), item=(0.1, -0.95, -0.2), along=GREAT_GRIP)),
             (0.8, (0, 0, 0), GREAT_REST)],
    # stood on its point before the feet, both hands on the pommel, looked down along it; then lifted and turned over
    "inspect": [(0.0, (0, 0, 0), GREAT_REST),
                (0.5, (0, -4, 0), dict(right=(-0.05, 0.85, -0.55), item=(0.0, 1.0, -0.15), along=GREAT_GRIP)),
                (1.4, (0, -6, 0), dict(right=(-0.05, 0.85, -0.55), item=(0.0, 1.0, -0.2), along=GREAT_GRIP)),
                (2.1, (-6, 2, 0), dict(right=(-0.1, 0.25, -0.95), item=(0.95, -0.2, -0.25), along=GREAT_GRIP)),
                (2.7, (6, 2, 0), dict(right=(-0.15, 0.25, -0.95), item=(-0.2, -0.95, 0.15), along=GREAT_GRIP)),
                (3.2, (0, 0, 0), GREAT_REST)],
}

# One-handed swords and sabers (Andy's picks: after the four named weapons, one-handed swords and sabers): the one-handed
# longsword's big cuts, ending in the sword stance's rest (Fiery's own clips), and a rising cut from behind the right hip.
# One set for both: the stock swings they had (Better Combat's one_handed_*) give way to these in combo_sword and
# combo_saber.
SWORD_REST_ARMS = dict(right=(-0.25, 0.7, -0.65), item=(0.1, -0.4, -0.9), left=(0.3, 0.6, -0.4))


def _rest_on(frames, rest):
    """{@code frames} with the longsword's guard at either end swapped for {@code rest}."""
    out = []
    for t, turn, arms in frames:
        out.append((t, turn, rest if arms is ONE_GUARD_ARMS else arms))
    return out


SWINGS_BLADE = {
    "slash_horizontal_right": _rest_on(SWINGS_ONE["slash_horizontal_right"], SWORD_REST_ARMS),
    "slash_horizontal_left": _rest_on(SWINGS_ONE["slash_horizontal_left"], SWORD_REST_ARMS),
    "slash_vertical": _rest_on(SWINGS_ONE["slash_vertical"], SWORD_REST_ARMS),
    "stab": _rest_on(SWINGS_ONE["stab_right"], SWORD_REST_ARMS),
    # (for every other one-handed weapon's overhead blow, combat.StockSwings): the one-handed longsword's overhead
    "slam": _rest_on(SWINGS_ONE["overhead"], SWORD_REST_ARMS),
    # the rising cut: low behind the right hip, up across the body to high on the left, the free hand thrown back
    "uppercut_right": [
        (0.0, (25, -2, 0), dict(right=(-0.5, 0.8, 0.3), item=(-0.3, 0.5, 0.8), left=(0.4, 0.3, -0.9))),
        (0.25, (15, 0, 0), dict(right=(-0.35, 0.85, -0.4), item=(-0.2, 0.6, -0.8), left=(0.45, 0.35, -0.8))),
        (0.5, (-5, 6, 0.5), dict(right=(0.0, 0.0, -1.0), item=(0.2, -0.7, -0.7), left=(0.5, 0.5, 0.2))),
        (0.72, (-20, 8, 0.5), dict(right=(0.3, -0.75, -0.55), item=(0.4, -0.9, 0.1), left=(0.4, 0.6, 0.4))),
        (1.0, (0, 0, 0), SWORD_REST_ARMS),
    ],
}
for _k, _frames in SWINGS_BLADE.items():
    MOVES["blade_one_handed_" + _k] = _swing(NARROW, _frames, {})
SHOWS["sword"] = {
    "draw": [(0.0, (12, 2, 0), _DRAW_START), (0.3, (-4, 3, 0), _DRAW_UP),
             (0.55, (0, 0, 0), dict(right=(-0.15, 0.3, -0.95), item=(0.4, -0.85, -0.3), left=(0.3, 0.7, -0.4))),
             (0.8, (0, 0, 0), SWORD_REST_ARMS)],
    # raised to sight down the edge, the free hand's fingers along the flat; turned over; a twirl back down to rest
    "inspect": [(0.0, (0, 0, 0), SWORD_REST_ARMS),
                (0.5, (0, 2, 0), dict(right=(-0.1, 0.3, -0.95), item=(0.0, -1.0, 0.05), left=(0.2, 0.25, -0.95))),
                (1.3, (-6, 1, 0), dict(right=(-0.1, 0.25, -0.95), item=(0.95, -0.15, -0.25), left=(0.3, 0.2, -0.95))),
                (2.0, (-6, 1, 0), dict(right=(-0.1, 0.25, -0.95), item=(0.95, -0.2, -0.25), left=(0.3, 0.2, -0.95))),
                (2.4, (6, 2, 0), dict(right=(-0.15, 0.25, -0.95), item=(-0.2, -0.95, 0.15), left=(0.3, 0.6, -0.4))),
                (2.8, (4, 0, 0), dict(right=(-0.3, 0.5, -0.8), item=(-0.6, 0.5, -0.6), left=(0.3, 0.6, -0.4))),
                (3.2, (0, 0, 0), SWORD_REST_ARMS)],
}

# Claws (Andy's fist and claw picks, 2026-12-17): their own rakes in place of the dagger's swings: a rake down from high,
# level rakes from each side, a rising rip, and a lunging thrust with both hands as the finisher. The claws stand out
# past the knuckles, so the item points along the fist: it trails the hand through each rake. A pair rakes hand about
# (the off hand's played mirrored) and ends in the double rake, both hands down together (combat.DualWield).
CLAW_REST = dict(right=(-0.35, 0.2, -1.0), item=(-0.2, -0.3, -1.0), left=(0.2, 0.35, -1.0))
CLAW_PAIR_REST = dict(CLAW_REST, left_item=(0.2, -0.3, -1.0))
SWINGS_CLAW = {
    # high over the right shoulder, raked down across the face to the left hip
    "rake_down": [
        (0.0, (20, 6, 0), dict(right=(-0.35, -0.9, -0.25), item=(-0.15, -0.75, -0.65), left=(0.25, 0.3, -0.9))),
        (0.25, (15, 8, 0), dict(right=(-0.3, -0.85, -0.45), item=(-0.1, -0.5, -0.85), left=(0.25, 0.3, -0.9))),
        (0.5, (-5, -8, 1), dict(right=(-0.05, 0.35, -0.95), item=(0.05, 0.75, -0.65), left=(0.3, 0.45, -0.75))),
        (0.72, (-20, -10, 1), dict(right=(0.35, 0.85, -0.35), item=(0.3, 0.9, 0.2), left=(0.3, 0.5, -0.6))),
        (1.0, (0, 0, 0), CLAW_REST),
    ],
    # level from out on the right, raked across to the left
    "rake_level_right": [
        (0.0, (30, 2, 0), dict(right=(-0.9, 0.1, -0.2), item=(-0.6, 0.0, -0.8), left=(0.25, 0.35, -0.9))),
        (0.25, (18, 0, 0), dict(right=(-0.7, 0.05, -0.7), item=(-0.4, 0.0, -0.9), left=(0.25, 0.35, -0.9))),
        (0.5, (0, -4, 1), dict(right=(-0.05, 0.05, -1.0), item=(0.3, 0.05, -0.95), left=(0.3, 0.45, -0.75))),
        (0.72, (-28, -6, 1), dict(right=(0.65, 0.15, -0.7), item=(0.9, 0.1, -0.2), left=(0.35, 0.55, -0.5))),
        (1.0, (0, 0, 0), CLAW_REST),
    ],
    # the backhand: from across on the left, raked out to the right
    "rake_level_left": [
        (0.0, (-28, 2, 0), dict(right=(0.6, 0.1, -0.75), item=(0.85, 0.05, -0.4), left=(0.35, 0.5, -0.6))),
        (0.25, (-18, 0, 0), dict(right=(0.4, 0.05, -0.9), item=(0.6, 0.0, -0.8), left=(0.35, 0.5, -0.6))),
        (0.5, (0, -4, 1), dict(right=(-0.1, 0.05, -1.0), item=(-0.3, 0.05, -0.95), left=(0.3, 0.4, -0.8))),
        (0.72, (25, -6, 1), dict(right=(-0.8, 0.15, -0.5), item=(-0.95, 0.1, 0.0), left=(0.25, 0.35, -0.9))),
        (1.0, (0, 0, 0), CLAW_REST),
    ],
    # the rising rip: low by the right hip, torn up before the body to high
    "rising_rip": [
        (0.0, (20, -4, 0), dict(right=(-0.3, 0.95, 0.1), item=(-0.2, 0.6, -0.75), left=(0.25, 0.3, -0.9))),
        (0.25, (12, -2, 0), dict(right=(-0.2, 0.85, -0.5), item=(-0.1, 0.3, -0.95), left=(0.25, 0.3, -0.9))),
        (0.5, (-5, 8, 0.5), dict(right=(-0.05, -0.3, -0.95), item=(0.0, -0.75, -0.65), left=(0.35, 0.5, -0.6))),
        (0.72, (-15, 10, 0.5), dict(right=(0.05, -0.9, -0.4), item=(0.05, -0.95, 0.2), left=(0.35, 0.55, -0.5))),
        (1.0, (0, 0, 0), CLAW_REST),
    ],
    # the finisher: both hands drawn back by the ribs, then a lunge, both claws driven straight out together
    "lunge": [
        (0.0, (0, 0, 0), CLAW_REST),
        (0.3, (0, 6, -0.5), dict(right=(-0.3, 0.6, 0.7), item=(-0.1, -0.1, -1.0), left=(0.3, 0.6, 0.7), left_item=(0.1, -0.1, -1.0))),
        (0.5, (0, -12, 2.5), dict(right=(-0.15, 0.05, -1.0), item=(-0.05, 0.0, -1.0), left=(0.15, 0.05, -1.0), left_item=(0.05, 0.0, -1.0))),
        (0.72, (0, -10, 2.5), dict(right=(-0.15, 0.1, -1.0), item=(-0.05, 0.05, -1.0), left=(0.15, 0.1, -1.0), left_item=(0.05, 0.05, -1.0))),
        (1.0, (0, 0, 0), CLAW_REST),
    ],
}
for _k, _frames in SWINGS_CLAW.items():
    MOVES[("claw_two_handed_" if _k == "lunge" else "claw_one_handed_") + _k] = _swing(BOX, _frames, {})
# a pair's finisher: both hands high and wide, raked down together to cross low before the body
MOVES["claw_pair_double_rake"] = _swing(BOX, [
    (0.0, (0, 0, 0), CLAW_PAIR_REST),
    (0.3, (0, 8, 0), dict(right=(-0.4, -0.9, -0.15), item=(-0.15, -0.7, -0.7), left=(0.4, -0.9, -0.15), left_item=(0.15, -0.7, -0.7))),
    (0.4, (0, -2, 0.8), dict(right=(-0.25, -0.3, -0.9), item=(-0.05, 0.0, -1.0), left=(0.25, -0.3, -0.9), left_item=(0.05, 0.0, -1.0))),
    (0.5, (0, -10, 1.5), dict(right=(0.0, 0.35, -0.95), item=(0.15, 0.75, -0.65), left=(0.0, 0.35, -0.95), left_item=(-0.15, 0.75, -0.65))),
    (0.72, (0, -12, 1.5), dict(right=(0.35, 0.85, -0.35), item=(0.3, 0.9, 0.2), left=(-0.35, 0.85, -0.35), left_item=(-0.3, 0.9, 0.2))),
    (1.0, (0, 0, 0), CLAW_PAIR_REST),
], {})
# The claw's draw and inspect (Andy: "flex the fingers and look the claws over", "no real fingers though"): the draw
# brings the hand up from the side into the guard with a flick; the inspect raises the claws before the face, turns the
# hand palm in and out with sharp wrist flicks in place of a finger flex, and ends in a quick rake at the air.
SHOWS["claw"] = {
    "draw": [(0.0, (8, 0, 0), dict(right=(-0.15, 1.0, 0.0), item=(-0.1, 0.6, -0.8), left=(0.15, 1.0, 0.0))),
             (0.35, (-4, 2, 0), dict(right=(-0.4, -0.2, -0.9), item=(-0.3, -0.8, -0.5), left=(0.25, 0.4, -0.9))),
             (0.8, (0, 0, 0), CLAW_REST)],
    "inspect": [(0.0, (0, 0, 0), CLAW_REST),
                (0.5, (0, 2, 0), dict(right=(-0.05, -0.2, -1.0), item=(0.0, -0.95, -0.3), left=(0.3, 0.45, -0.85))),
                (0.8, (-4, 2, 0), dict(right=(-0.05, -0.2, -1.0), item=(0.6, -0.75, -0.3), left=(0.3, 0.45, -0.85))),
                (1.0, (-4, 2, 0), dict(right=(-0.05, -0.2, -1.0), item=(0.0, -0.95, -0.3), left=(0.3, 0.45, -0.85))),
                (1.2, (4, 2, 0), dict(right=(-0.05, -0.2, -1.0), item=(-0.6, -0.75, -0.3), left=(0.3, 0.45, -0.85))),
                (1.4, (0, 2, 0), dict(right=(-0.05, -0.2, -1.0), item=(0.0, -0.95, -0.3), left=(0.3, 0.45, -0.85))),
                (2.0, (-6, 1, 0), dict(right=(0.05, -0.1, -1.0), item=(0.95, -0.2, -0.2), left=(0.3, 0.45, -0.85))),
                (2.5, (10, 4, 0), dict(right=(-0.6, -0.4, -0.65), item=(-0.4, -0.7, -0.6), left=(0.3, 0.45, -0.85))),
                (2.75, (-10, -4, 0.5), dict(right=(0.2, 0.4, -0.9), item=(0.3, 0.8, -0.5), left=(0.3, 0.45, -0.85))),
                (3.2, (0, 0, 0), CLAW_REST)],
}

# Every other weapon (Andy: "all weapons and swings should adopt these better animations"): Better Combat's stock swings
# are swapped for ours as they are thrown (combat.StockSwings): one-handed ones for the blade set above, two-handed ones
# for the longsword's and the greatsword's, and a polearm's for these, both hands well apart on the haft: the thrust
# from the hip with a step, level sweeps of the head from either side, and a chop down from over the head.
POLE_GRIP = 10
POLE_REST = dict(right=(-0.3, 0.85, -0.45), item=(0.1, -0.2, -1.0), along=POLE_GRIP)
SWINGS_POLE = {
    "stab_right": [
        (0.0, (15, 3, 0), dict(right=(-0.45, 0.8, 0.3), item=(0.1, -0.1, -1.0))),
        (0.28, (20, 4, 0), dict(right=(-0.5, 0.7, 0.5), item=(0.1, -0.1, -1.0))),
        (0.5, (-8, -8, 2.5), dict(right=(-0.1, 0.3, -0.95), item=(0.05, -0.05, -1.0))),
        (0.7, (-8, -7, 2.5), dict(right=(-0.1, 0.3, -0.95), item=(0.05, -0.05, -1.0))),
        (1.0, (0, 0, 0), POLE_REST),
    ],
    "slash_horizontal_right": [
        (0.0, (35, 2, 0), dict(right=(-0.6, 0.5, 0.4), item=(-0.9, 0.0, 0.4))),
        (0.25, (22, 0, 0), dict(right=(-0.5, 0.45, -0.5), item=(-0.95, 0.0, -0.3))),
        (0.5, (0, -4, 1), dict(right=(-0.1, 0.4, -0.9), item=(0.2, 0.0, -1.0))),
        (0.72, (-32, -6, 1), dict(right=(0.3, 0.45, -0.8), item=(1.0, 0.05, -0.1))),
        (1.0, (0, 0, 0), POLE_REST),
    ],
    "slash_horizontal_left": [
        (0.0, (-30, 2, 0), dict(right=(0.2, 0.5, -0.8), item=(0.9, 0.0, 0.4))),
        (0.25, (-18, 0, 0), dict(right=(0.1, 0.45, -0.9), item=(0.95, 0.0, -0.3))),
        (0.5, (5, -4, 1), dict(right=(-0.2, 0.4, -0.9), item=(-0.2, 0.0, -1.0))),
        (0.72, (30, -6, 1), dict(right=(-0.6, 0.45, -0.6), item=(-1.0, 0.05, -0.1))),
        (1.0, (0, 0, 0), POLE_REST),
    ],
    "slash_vertical": [
        (0.0, (0, 0, 0), POLE_REST),
        (0.3, (5, 8, 0), dict(right=(-0.2, -0.6, -0.75), item=(0.0, -1.0, 0.3))),
        (0.42, (5, 10, 0), dict(right=(-0.2, -0.6, -0.75), item=(0.0, -0.95, 0.4))),
        (0.5, (0, -10, 2), dict(right=(-0.1, 0.3, -0.95), item=(0.0, 0.3, -0.95))),
        (0.72, (0, -12, 2), dict(right=(-0.1, 0.6, -0.8), item=(0.0, 0.7, -0.7))),
        (1.0, (0, 0, 0), POLE_REST),
    ],
}
for _k, _frames in SWINGS_POLE.items():
    MOVES["pole_two_handed_" + _k] = _swing(WIDE, _frames, dict(along=POLE_GRIP))
# the draw and the inspect for the rest: one-handed axes and maces as the sword's; a polearm in both hands brought round
# from the back, then held upright before the face, the head looked over and turned, and levelled again
SHOWS["axe"] = SHOWS["sword"]
SHOWS["mace"] = SHOWS["sword"]
_POLE_SHOW = {
    "draw": [(0.0, (10, 2, 0), dict(right=(-0.4, -0.5, 0.75), item=(-0.2, -0.3, 0.95), along=POLE_GRIP)),
             (0.4, (-4, 2, 0), dict(right=(-0.25, 0.2, -0.95), item=(0.1, -0.95, -0.2), along=POLE_GRIP)),
             (0.8, (0, 0, 0), POLE_REST)],
    "inspect": [(0.0, (0, 0, 0), POLE_REST),
                (0.6, (0, 2, 0), dict(right=(-0.2, 0.6, -0.8), item=(0.05, -1.0, -0.1), along=POLE_GRIP)),
                (1.4, (-8, 2, 0), dict(right=(-0.2, 0.6, -0.8), item=(0.1, -1.0, 0.0), along=POLE_GRIP)),
                (2.2, (8, 2, 0), dict(right=(-0.2, 0.6, -0.8), item=(-0.1, -1.0, -0.15), along=POLE_GRIP)),
                (3.2, (0, 0, 0), POLE_REST)],
}
for _k in ("spear", "halberd", "staff", "poleaxe"):
    SHOWS[_k] = _POLE_SHOW


# ---- writing -----------------------------------------------------------------------------------------------------------
def keyed(frames):
    """Source-rig bones keyed by time, from a list of (seconds, keyframe)."""
    bones = {}
    for t, frame in frames:
        for bone, channels in frame.items():
            for channel, value in channels.items():
                bones.setdefault(bone, {}).setdefault(channel, {})["%.4f" % t] = [round(v, 4) for v in value]
    return bones


def static(frame):
    return {bone: {ch: [round(v, 4) for v in val] for ch, val in channels.items()} for bone, channels in frame.items()}


def stance_clips(feet, arms):
    """base (the feet step in), move (arms and chest turn only; the walk is vanilla's)."""
    rest = {bone: {"rotation": [0.0, 0.0, 0.0], "position": [0.0, 0.0, 0.0]} for bone in feet}
    planted = {bone: {"rotation": list(rot), "position": list(pos)} for bone, (rot, pos) in feet.items()}
    base = keyed([(0.0, rest), (STEP_IN, planted)])
    base.update(static(arms))
    move = static(arms)
    for bone in ("waist", "body"):
        move[bone] = {"rotation": [round(v, 4) for v in feet[bone][0]]}
    return base, move


def jobs():
    out = []
    for name, (feet, rest, guard, _source) in STANCES.items():
        base_pose, move_pose = stance_clips(feet, rest)
        if name in CARRY:
            # (walking, carried another way: the greatsword on the shoulder)
            move_pose = stance_clips(feet, aim(feet, **CARRY[name]))[1]
        base_guard, move_guard = stance_clips(feet, guard)
        for clip, bones in (("base_pose", base_pose), ("move_pose", move_pose), ("base_guard", base_guard),
                            ("move_guard", move_guard)):
            out.append(("fiery_%s_%s" % (name, clip), clip, {"animation_length": STEP_IN if clip.startswith("base")
                                                              else 1.0, "bones": bones}))
    for name in TRANSITIONS:
        for clip, frames in transitions(name).items():
            out.append(("fiery_%s_%s" % (name, clip), clip, {"animation_length": frames[-1][0], "bones": keyed(frames)}))
    for name in PARRIES:
        for clip, frames in parries(name).items():
            out.append(("fiery_%s_%s" % (name, clip), clip, {"animation_length": frames[-1][0], "bones": keyed(frames)}))
    for name in SHIELDS:
        for clip, bones in shield_clips(name).items():
            out.append(("fiery_%s_shield_%s" % (name, clip), clip, {"animation_length": STEP_IN if clip.startswith("base")
                                                                     else 1.0, "bones": bones}))
    for name, clip, bones in guard_line_jobs():
        # (converted as the stance's own guard, so it holds the same way)
        out.append((name, clip.rsplit("_", 1)[0], {"animation_length": STEP_IN if clip.startswith("base") else 1.0, "bones": bones}))
    for name, frames in MOVES.items():
        out.append(("fiery_%s" % name, name, {"animation_length": frames[-1][0], "bones": keyed(frames)}))
    for name in SHOWS:
        for clip, frames in shows(name).items():
            out.append(("fiery_%s_%s" % (name, clip), clip, {"animation_length": frames[-1][0], "bones": keyed(frames)}))
    return out


# ---- Blockbench and GeckoLib -------------------------------------------------------------------------------------------
# The source clips are Bedrock animations on the Bedrock humanoid (Fiery's rig), so they open in Blockbench as they are:
# open art/stances/stance_player.geo.json as a Bedrock model, then File > Import Animations and pick a stance's file.
# GeckoLib reads the same two files. This script stays the source: change the numbers here and run it again.
ART = os.path.join(ROOT, "art", "stances")


def geo():
    """The Bedrock humanoid with Fiery's bones (y up: a rig pivot's y is 24 minus the model's)."""
    cubes = {"head": [((-4, 24, -4), (8, 8, 8))], "body": [((-4, 12, -2), (8, 12, 4))],
             "rightArm": [((-8, 12, -2), (4, 12, 4))], "leftArm": [((4, 12, -2), (4, 12, 4))],
             "rightLeg": [((-3.9, 0, -2), (4, 12, 4))], "leftLeg": [((-0.1, 0, -2), (4, 12, 4))],
             "rightItem": [((-6.5, 14.5, -15), (1, 1, 18))], "leftItem": [((5.5, 14.5, -7), (1, 1, 9))]}
    bones = []
    for bone, (parent, (x, y, z)) in CONVERT.RIG.items():
        entry = {"name": bone, "pivot": [x, round(24.0 - y, 4), z]}
        if parent:
            entry["parent"] = parent
        if bone in cubes:
            entry["cubes"] = [{"origin": list(o), "size": list(sz), "uv": [0, 0]} for o, sz in cubes[bone]]
        bones.append(entry)
    return {"format_version": "1.12.0", "minecraft:geometry": [{
        "description": {"identifier": "geometry.stance_player", "texture_width": 64, "texture_height": 64,
                        "visible_bounds_width": 4, "visible_bounds_height": 4, "visible_bounds_offset": [0, 1.5, 0]},
        "bones": bones}]}


def blockbench(name):
    """A stance's clips as one Bedrock animation file: rest, guard, the idle, the windup and the recovery."""
    feet, rest, guard, source = STANCES[name]
    animations = {}
    for clip, bones, length, loop in (("rest", stance_clips(feet, rest)[0], STEP_IN, "hold_on_last_frame"),
                                      ("guard", stance_clips(feet, guard)[0], STEP_IN, "hold_on_last_frame")):
        animations["animation.stance.%s.%s" % (name, clip)] = {"loop": loop, "animation_length": length,
                                                                "bones": bones}
    for clip, frames in transitions(name).items():
        animations["animation.stance.%s.%s" % (name, clip)] = {
            "loop": LOOPS[clip] if LOOPS[clip] is not True else True,
            "animation_length": frames[-1][0], "bones": keyed(frames)}
    return {"format_version": "1.8.0", "animations": animations}


def write_art():
    os.makedirs(ART, exist_ok=True)
    files = {"stance_player.geo.json": geo()}
    for name in TRANSITIONS:
        files["%s.animation.json" % name] = blockbench(name)
    for file, data in files.items():
        with open(os.path.join(ART, file), "w", encoding="utf-8") as f:
            json.dump(data, f, indent=2)
            f.write("\n")
    return len(files)


def main():
    count = 0
    names = jobs()
    for name, clip, animation in names:
        converted = CONVERT.convert(clip, animation, False)
        if clip in LOOPS:
            converted["loop"] = LOOPS[clip]
        for out in OUT_DIRS:
            if out == OUT_DIRS[1] and (any(name.startswith("fiery_%s_" % k) for k in NOT_KITCHEN) or clip in ("draw", "inspect")):
                # (Vanilla+ has no katanas or longswords, nor the draw and the inspect)
                continue
            if out == OUT_DIRS[2] and (name.endswith("_guard_long") or name.endswith("_guard_hanging")):
                # (the long and hanging guards are the player's guard wheel; Kingdoms' fighters stand on the three lines)
                continue
            CONVERT.write(os.path.join(out, name + ".json"), name, converted)
            count += 1
    print("%d clips, %d files written; %d Blockbench files in art/stances" % (len(names), count, write_art()))


if __name__ == "__main__":
    main()

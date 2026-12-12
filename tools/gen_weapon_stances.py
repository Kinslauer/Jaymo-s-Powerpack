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


def aim(feet, right, item=None, left=None, along=None, left_item=None):
    """
    Arms that point the right arm along {@code right} and its item along {@code item}; the left arm along {@code left},
    or, with {@code along} (pixels), reaching onto the right hand's item that far up it (both hands on one haft); with
    {@code left_item}, a second weapon in the left hand pointed that way.
    """
    chain = _chain(feet)
    back = [[chain[j][i] for j in range(3)] for i in range(3)]

    def body(d):
        return None if d is None else CONVERT.apply(back, _norm(d))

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
        out["leftArm"] = {"rotation": l_rot, "position": [0.0, 0.0, 0.0]}
        if left_item is not None:
            out["leftItem"] = {"rotation": _item_angles(l_rot, left_item)}
    return out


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
# off-hand blade up to beat aside; on guard the off hand rises across the face to catch a high blow.
stance("dual", NARROW,
       aim(NARROW, (-0.1, 0.6, -0.8), item=(0.1, -0.3, -1.0), left=(0.1, 0.5, -0.9), left_item=(-0.1, -1.0, -0.3)),
       aim(NARROW, (-0.15, 0.75, -0.6), item=(0.15, -0.2, -1.0), left=(0.15, -0.2, -1.0), left_item=(-1.0, -0.25, -0.1)),
       "Marozzo, Capo Ferro and Silver: sword and dagger, the off hand up to beat aside")


# ---- the blocked blow and the bind -------------------------------------------------------------------------------------
def pose(feet, **arms):
    """One keyframe: a stance's hips and legs with arms aimed as {@link aim} takes them."""
    out = {bone: {"rotation": list(rot), "position": list(pos)} for bone, (rot, pos) in feet.items()}
    out.update(aim(feet, **arms))
    return out


def turned(feet, yaw=0.0, lean=0.0, step=0.0):
    """{@code feet} with the hips turned (yaw: + to the right), the chest leant (+ back), the right foot stepped back."""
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
        base_guard, move_guard = stance_clips(feet, guard)
        for clip, bones in (("base_pose", base_pose), ("move_pose", move_pose), ("base_guard", base_guard),
                            ("move_guard", move_guard)):
            out.append(("fiery_%s_%s" % (name, clip), clip, {"animation_length": STEP_IN if clip.startswith("base")
                                                              else 1.0, "bones": bones}))
    for name, frames in MOVES.items():
        out.append(("fiery_%s" % name, name, {"animation_length": frames[-1][0], "bones": keyed(frames)}))
    return out


def main():
    count = 0
    names = jobs()
    for name, clip, animation in names:
        converted = CONVERT.convert(clip, animation, False)
        for out in OUT_DIRS:
            CONVERT.write(os.path.join(out, name + ".json"), name, converted)
            count += 1
    print("%d clips, %d files written" % (len(names), count))


if __name__ == "__main__":
    main()

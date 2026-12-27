"""Writes the new fight's body clips for every weapon style but the greatsword (whose clips are Cleave's own).

    python tools/gen_fight_clips.py            # writes src/main/resources/assets/jaymospowers/fight/clips/<style>.json

Each style below is a guard to stand in and its strokes, in the channels of fight/anim/BodyClips (ticks, model
pixels and degrees; yaw is positive toward the main hand, lift is positive up, roll 0 leads with the edge toward the off
side, 90 leads down, 180 toward the main hand). One-handed styles place the hand from its own shoulder, two-handed ones
place the middle of the grip from the neck (fight/Style says which). A stroke's times must match its Move in fight/Style:
fight/StyleTests checks that they do.

The dodge's own motions (EVADE) go to evade.json, in channels of their own.
"""
import json
import os

ROOT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "jaymospowers", "fight", "clips")
NAMES = ["twist", "lean", "ry", "rl", "r", "by", "bl", "roll", "stride", "brace", "bank", "hy", "hp"]
# A bare fighter's legs (main leg, off leg: yaw out to its side, lift from hanging, knee's fold, roll), then the whole body's
# turn (the main side going back first) and rise. A key that uses none of them leaves them out.
LEGS = ["my", "ml", "mf", "mr", "oy", "ol", "of", "or", "spin", "rise"]


def pose(base, **changes):
    """base with some channels changed (a number sets it, "+n" / "-n" adds to it)."""
    out = dict(base)
    for key, value in changes.items():
        out[key] = out.get(key, 0) + float(value) if isinstance(value, str) else value
    return out


def key(time, p):
    legs = [round(p.get(n, 0), 2) for n in LEGS]
    return [round(time, 2)] + [round(p[n], 2) for n in NAMES] + (legs if any(legs) else [])


def guard(**channels):
    base = dict(twist=12, lean=3, ry=8, rl=-42, r=10, by=6, bl=52, roll=50, stride=7, brace=0, bank=-1, hy=2, hp=2)
    base.update(channels)
    return base


# ------------------------------------------------------------------------------------------------ strokes
# each is (cock, strike, through) from a guard: where it's wound up to, where it is as it lands, where it ends

def cut(g, drop=0.0, wide=1.0, lean=0.0):
    """From the main side across and down."""
    return (
        pose(g, twist=26 * wide + 4, lean=-3, ry=48 * wide, rl=14 - drop / 3, by=118 * wide, bl=48, roll=38, stride=10, bank=5, hy=8, hp=-3),
        pose(g, twist=-6, lean=10 + lean, ry=2, rl=-6 - drop / 2, by=4, bl=2, roll=30, stride=10, bank=1, hy=-6, hp=5),
        pose(g, twist=-28 * wide, lean=11 + lean, ry=-44 * wide, rl=-34 - drop / 2, by=-82 * wide, bl=-20, roll=28, stride=6, bank=-6, hy=-10, hp=9))


def back(g, drop=0.0, wide=1.0, lean=0.0):
    """The answer: from the off side back across."""
    return (
        pose(g, twist=-32 * wide, lean=0, ry=-52 * wide, rl=6 - drop / 3, by=-112 * wide, bl=24, roll=165, stride=5, bank=-6, hy=-9, hp=-2),
        pose(g, twist=6, lean=10 + lean, ry=0, rl=-8 - drop / 2, by=0, bl=0, roll=160, stride=11, bank=0, hy=6, hp=5),
        pose(g, twist=34 * wide, lean=9 + lean, ry=52 * wide, rl=-26 - drop / 2, by=88 * wide, bl=-14, roll=158, stride=14, bank=6, hy=10, hp=8))


def chop(g, high=62.0, low=-46.0, lean=0.0):
    """Over the head and straight down."""
    return (
        pose(g, twist=16, lean=-9, ry=10, rl=high, by=6, bl=128, roll=88, stride=-4, bank=0, hy=2, hp=-10),
        pose(g, twist=-4, lean=13 + lean, ry=-2, rl=2, by=0, bl=6, roll=90, stride=12, bank=0, hy=0, hp=8),
        pose(g, twist=-12, lean=20 + lean, ry=-6, rl=low, by=-2, bl=-42, roll=90, stride=14, bank=0, hy=-2, hp=16))


def thrust(g, back_lift=-112.0, level=6.0, lean=0.0, roll=60.0, r=None):
    """Drawn back past the hip, then straight out."""
    reach = {} if r is None else dict(r=r[0])
    out = {} if r is None else dict(r=r[1])
    return (
        pose(g, twist=36, lean=-3, ry=20, rl=back_lift, by=2, bl=level + 4, roll=roll, stride=-6, bank=2, hy=4, hp=0, **reach),
        pose(g, twist=-20, lean=13 + lean, ry=-4, rl=-10, by=0, bl=level - 6, roll=roll, stride=15, bank=0, hy=-4, hp=6, **out),
        pose(g, twist=-26, lean=15 + lean, ry=-6, rl=-8, by=-1, bl=level - 8, roll=roll, stride=16, bank=0, hy=-5, hp=7, **out))


def upper(g):
    """Low on the main side, rising forward and across (stays clear of the floor while crouched)."""
    return (
        pose(g, twist=30, lean=7, ry=42, rl=-44, by=86, bl=-12, roll=-52, stride=10, bank=-4, hy=6, hp=8),
        pose(g, twist=-4, lean=10, ry=2, rl=-4, r="+2", by=4, bl=6, roll=-58, stride=12, bank=0, hy=0, hp=0),
        pose(g, twist=-26, lean=-2, ry=-30, rl=34, by=-42, bl=52, roll=-62, stride=9, bank=4, hy=-6, hp=-8))


def stroke(start, parts, peak, duration):
    """start -> cock -> strike at peak -> through -> a held end at duration. The blade whips through in the last ticks."""
    cock, strike, through = parts
    ease = {n: start[n] + (cock[n] - start[n]) * 0.62 for n in NAMES}
    hold = {n: cock[n] + (strike[n] - cock[n]) * -0.05 for n in NAMES}
    into = {n: cock[n] + (strike[n] - cock[n]) * 0.42 for n in NAMES}
    past = {n: strike[n] + (through[n] - strike[n]) * 0.66 for n in NAMES}
    end = {n: through[n] + (start[n] - through[n]) * 0.12 for n in NAMES}
    for p in (hold, into, past, end, ease):
        p["r"] = max(1.0, p["r"])
    quick = max(1.5, peak * 0.19)
    times = [0, peak * 0.36, peak - quick * 1.75, peak - quick * 0.62, peak, peak + quick * 0.7, peak + quick * 1.7, duration]
    return [key(t, p) for t, p in zip(times, (start, ease, hold, into, strike, past, through, end))]


def recovery(end, g, duration):
    mid = {n: end[n] + (g[n] - end[n]) * 0.55 for n in NAMES}
    over = {n: end[n] + (g[n] - end[n]) * 1.05 for n in NAMES}
    return [key(0, end), key(duration * 0.45, mid), key(duration * 0.8, over), key(duration, g)]


def unkey(k):
    return dict(zip(NAMES, k[1:]))


# ------------------------------------------------------------------------------------------------ standing and moving

def carry(g):
    """A style's guard breathing, walking, running, crouched, in the air, and coming up into it."""
    breathe = [key(0, g), key(18, pose(g, twist="+1", lean="-1", rl="+1.6", bl="+1.6", hp="-1")), key(38, g),
               key(50, pose(g, twist="-1", rl="-1.2", bl="-1.4", hp="+0.8")), key(60, g)]

    def gait(p, time, sway, bob):
        w = pose(p, stride=0)
        q = time / 4
        a = pose(w, twist=-sway + w["twist"], ry="-2", rl=-bob + w["rl"], bl=-bob + w["bl"], bank="-1")
        b = pose(w, twist=sway + w["twist"], ry="+2", rl=-bob + w["rl"], bl=-bob + w["bl"], bank="+1")
        m = pose(w, rl=bob + w["rl"], bl=bob + w["bl"])
        return [key(0, a), key(q, m), key(2 * q, b), key(3 * q, m), key(4 * q, a)]

    run = pose(g, lean="+6", rl="-6", bl=g["bl"] * 0.55, by=g["by"] + 14, hp="+2")
    low = pose(g, lean="-2", rl="+6", hp="+2")
    air = pose(g, twist="+3", rl="+12", bl="+4", stride=17, hp="-1")
    return {
        "equip": [key(0, pose(g, twist="+4", lean="+3", ry="+10", rl=-82, by=20, bl=-34, hp="+6")),
                  key(4, pose(g, twist="+2", rl="-14", bl=g["bl"] * 0.6, hp="+2")), key(7, pose(g, rl="+3", bl="+6")), key(9, g)],
        "idle": breathe,
        "walk": gait(g, 20, 4, 2),
        "sprint": gait(run, 16, 5.5, 3),
        "crouch_idle": [key(0, low), key(18, pose(low, rl="+1.5", bl="+1.5")), key(42, pose(low, rl="-1.2")), key(60, low)],
        "crouch_walk": gait(low, 20, 3, 2),
        "airborne": [key(0, pose(air, stride=17)), key(7, pose(air, rl="+6", stride=22, hp="-3")), key(18, pose(air, rl="-4", lean="+4", stride=16, hp="+4"))],
    }


# ------------------------------------------------------------------------------------------------ the styles
# style: (guard, [(stroke, peak, duration, recovery), ...])

DAGGER = guard(twist=16, lean=7, ry=4, rl=-30, by=-4, bl=24, roll=60, hp=3)
SWORD = guard()
RAPIER = guard(twist=22, lean=2, ry=-2, rl=-24, by=-3, bl=16, roll=70, stride=10)
AXE = guard(twist=14, lean=4, ry=16, rl=-48, by=16, bl=60, roll=62)
MACE = guard(twist=14, lean=4, ry=16, rl=-46, by=18, bl=66, roll=60)
HAMMER = guard(twist=18, lean=4, ry=16, rl=-36, r=7.6, by=48, bl=44, roll=55, stride=6)
STAFF = guard(twist=16, lean=3, ry=10, rl=-38, r=7.2, by=30, bl=34, roll=40, stride=8)
SPEAR = guard(twist=26, lean=4, ry=12, rl=-44, r=7.2, by=4, bl=12, roll=60, stride=11)
POLEARM = guard(twist=20, lean=4, ry=12, rl=-40, r=7.2, by=22, bl=36, roll=55, stride=9)

TWO = dict(lean=2.0)


def two(parts):
    """A one-handed stroke's numbers brought in for two hands on the grip: the hands reach less far to the sides."""
    out = []
    for p in parts:
        p = dict(p)
        p["ry"] *= 0.8
        if p["rl"] > 0:
            p["rl"] *= 0.72
        out.append(p)
    return tuple(out)


STYLES = {
    "dagger": (DAGGER, [(cut(DAGGER, drop=4, wide=0.8), 6, 11, 8), (back(DAGGER, drop=4, wide=0.8), 6, 11, 8), (thrust(DAGGER, back_lift=-104, level=4), 6, 12, 9)]),
    "sword": (SWORD, [(cut(SWORD), 8, 14, 11), (back(SWORD), 8, 14, 11), (chop(SWORD), 9, 16, 12)]),
    "rapier": (RAPIER, [(thrust(RAPIER, level=5, lean=3), 7, 13, 10), (back(RAPIER, wide=0.8), 7, 13, 10), (thrust(RAPIER, level=3, lean=6), 8, 15, 11)]),
    "axe": (AXE, [(cut(AXE, drop=10, lean=3), 10, 18, 13), (back(AXE, drop=8, lean=2), 10, 18, 13), (chop(AXE, lean=4), 11, 20, 14)]),
    "mace": (MACE, [(cut(MACE, drop=6, lean=2), 10, 18, 13), (back(MACE, drop=6, lean=2), 10, 18, 13), (chop(MACE, lean=3), 11, 20, 14)]),
    "hammer": (HAMMER, [(two(cut(HAMMER, drop=10, lean=4)), 14, 25, 18), (two(chop(HAMMER, lean=5)), 15, 27, 20)]),
    "staff": (STAFF, [(two(cut(STAFF)), 8, 14, 11), (two(back(STAFF)), 8, 14, 11), (two(chop(STAFF)), 9, 16, 12)]),
    "spear": (SPEAR, [(two(thrust(SPEAR, back_lift=-92, level=4, r=(6.2, 8.6))), 8, 15, 11), (two(thrust(SPEAR, back_lift=-84, level=12, r=(6.2, 8.6), lean=2)), 8, 15, 11),
                      (two(cut(SPEAR, lean=1)), 10, 18, 13)]),
    "polearm": (POLEARM, [(two(cut(POLEARM, drop=6, lean=3)), 12, 21, 15), (two(back(POLEARM, drop=6, lean=2)), 12, 21, 15),
                          (two(chop(POLEARM, lean=4)), 13, 23, 16)]),
}


TWO_HANDED = {"hammer", "staff", "spear", "polearm"}


def plunge_clip(g, two_handed):
    """11-tick hang overhead, then drive straight down to the ground (duration 17)."""
    up = pose(g, twist=6, lean=-10, ry=6, rl=58, by=4, bl=126, roll=90, stride=14, bank=0, hy=0, hp=-14)
    down = pose(g, twist=-4, lean=18, ry=-2, rl=-46, by=0, bl=-52, roll=90, stride=16, bank=0, hy=0, hp=18)
    if two_handed:
        up, down = two((up, down))
    rise = {n: g[n] + (up[n] - g[n]) * 0.72 for n in NAMES}
    drive = {n: up[n] + (down[n] - up[n]) * 0.65 for n in NAMES}
    return [key(0, g), key(4, rise), key(8, up), key(11, up), key(14, drive), key(17, down)]


# ------------------------------------------------------------------------------------------------ bare fists
# Nothing in hand: ry, rl, r place the main fist from its own shoulder and by, bl, roll the off fist from its own (yaw out from
# the body's middle, lift, reach in pixels: 10 is a straight arm); brace says whose elbow stands out (0 the off arm's, 1 the
# main arm's, 0.5 neither). The off hand and foot lead. Every punch leaves from the guard and comes home to it, so any of
# them may follow any other.
FIST = guard(twist=22, lean=5, ry=-28, rl=14, r=6.0, by=-22, bl=14, roll=7.4, stride=9, brace=0.5, bank=0, hy=0, hp=2)


def punch(g, cock, strike, through, peak, duration):
    """Guard -> a short wind-up -> out at peak -> through -> snapped home by duration."""
    def mix(a, b, t):
        return {n: a.get(n, 0) + (b.get(n, 0) - a.get(n, 0)) * t for n in NAMES + LEGS}
    wound, home = peak * 0.36, duration - peak
    return [key(0, g), key(wound, cock), key(wound + (peak - wound) * 0.5, mix(cock, strike, 0.5)), key(peak, strike),
            key(peak + home * 0.27, through), key(peak + home * 0.65, mix(through, g, 0.72)), key(duration, g)]


def kicks(g, other):
    """A bare fighter's kicks and the rest of the strokes the fists' six don't cover: name -> (cock, strike, through[, home])."""
    def leg(p, which, yaw, lift, fold, roll=0):
        return dict(p, **dict(zip([which + c for c in "ylfr"], (yaw, lift, fold, roll))))
    m = lambda p, *k: leg(p, "m", *k)
    o = lambda p, *k: leg(p, "o", *k)
    # (the hands stay up by the chin, the kicking side's flung down and back for balance as the leg goes out)
    up = pose(g, ry=-24, rl=22, by=-20, bl=20, r=5.6, roll=6.4, stride=6)
    flung = pose(up, ry=34, rl=-46, r=8.6)
    rear = (m(pose(up, twist=10, bank=8, spin=-10, hy=8), 66, 62, 108, 70), m(pose(flung, twist=8, lean=-8, bank=24, spin=-58, hy=52, hp=2), 58, 99, 6, 85),
            m(pose(flung, twist=4, lean=-8, bank=20, spin=-84, hy=70), 52, 88, 26, 80))
    back = (m(pose(up, twist=20, lean=16, spin=118, hy=46), 0, -14, 104), m(pose(up, twist=8, lean=46, spin=176, hy=66, hp=-16, ry=-10), 4, -92, 4),
            m(pose(up, twist=8, lean=34, spin=232, hy=20, hp=-8), 4, -64, 34), dict(up, spin=360, hy=0))
    tornado = (o(m(pose(up, twist=-10, lean=6, spin=-190, hy=-30, rise=4), 10, 30, 80, 20), 0, 34, 70),
               o(m(pose(flung, twist=6, lean=-6, bank=22, spin=-416, hy=50, rise=9, by=-46, bl=6), 56, 104, 5, 85), 0, 22, 84),
               o(m(pose(flung, twist=4, bank=16, spin=-446, hy=66, rise=6), 50, 86, 30, 80), 0, 14, 50), dict(up, spin=-360))
    front = (m(pose(up, lean=-2, spin=-6), 2, 66, 112), m(pose(flung, twist=4, lean=-16, spin=-14, hy=10, hp=10), 12, 100, 3), m(pose(up, lean=-12, spin=-10), 8, 84, 40))
    side = (o(pose(up, twist=8, spin=40, hy=-36, bank=-8), 40, 72, 122, 40), o(pose(up, twist=10, lean=-4, bank=-30, spin=62, hy=-56, by=30, bl=-20, roll=8.4), 60, 100, 2, 80),
            o(pose(up, twist=10, bank=-24, spin=60, hy=-54), 58, 92, 30, 70))
    axe = (m(pose(flung, lean=-18, spin=-8, hp=-8), 12, 158, 6), m(pose(up, lean=12, spin=-12, hp=10), 10, 88, 2), m(pose(up, lean=20, spin=-8, hp=12), 6, 46, 4))
    hook = (m(pose(up, twist=16, lean=10, spin=150, hy=60), 48, 58, 40, 80), m(pose(flung, twist=8, bank=26, spin=292, hy=60, by=-60, bl=-8, roll=8.6), 66, 104, 4, 85),
            m(pose(flung, twist=6, bank=18, spin=330, hy=26), 62, 88, 62, 80), dict(up, spin=360))
    fly_side = tuple(m(pose(p, rise=r), 0, 56, 118) for p, r in zip(side, (5, 9, 8)))
    grab = pose(up, ry=-14, rl=26, r=8.6, by=-14, bl=26, roll=8.6)
    knee = (m(pose(grab, twist=4, lean=6, spin=4), 0, 20, 70), m(pose(grab, rl=-28, bl=-28, r=6.4, roll=6.4, twist=-6, lean=-6, spin=-14, hy=10, rise=2), 6, 104, 116),
            m(pose(grab, rl=-34, bl=-34, r=6.0, roll=6.0, twist=-8, lean=-10, spin=-16, hy=10, rise=2), 6, 112, 118))
    low = o(pose(up, lean=24, rise=-6, hp=-14), 6, 60, 120)
    sweep = (m(pose(low, spin=16, twist=16), 60, 60, 70, 40), m(pose(low, spin=-56, twist=8, hy=46), 58, 72, 2, 60), m(pose(low, spin=-92, twist=4, hy=66), 54, 72, 6, 60))
    crescent = (m(pose(up, spin=8, twist=12), 54, 66, 24, 20), m(pose(flung, lean=-12, bank=8, spin=-22, hy=18, hp=6), 26, 108, 3, 10), m(pose(flung, lean=-8, spin=-38, hy=30), 4, 84, 6))
    both = (o(m(pose(up, lean=-6, rise=7), 0, 74, 118), 0, 74, 118), o(m(pose(up, lean=-40, rise=11, ry=50, rl=-20, r=8.8, by=50, bl=-20, roll=8.8, hp=26), -2, 100, 2), -2, 100, 2),
            o(m(pose(up, lean=-30, rise=8, hp=18), 0, 84, 30), 0, 84, 30))
    elbow = (pose(g, twist=34, lean=5, ry=66, rl=22, r=5.0, brace=1, bank=-3), pose(g, twist=-34, lean=10, ry=-46, rl=14, r=6.8, brace=1, bank=3, hy=-4, hp=5, by=-30, bl=20, roll=5.4, stride=13),
             pose(g, twist=-50, lean=9, ry=-70, rl=10, r=6.2, brace=1, bank=4, hy=-6, hp=5, by=-30, bl=20, roll=5.4))
    palm = (pose(g, twist=34, lean=1, ry=-8, rl=-46, r=5.2, by=-14, bl=8, roll=8.6, stride=14), pose(g, twist=-28, lean=14, ry=-13, rl=4, r=9.95, by=-8, bl=-48, roll=5.6, stride=16, hp=4),
            pose(g, twist=-30, lean=15, ry=-14, rl=4, r=9.9, by=-8, bl=-48, roll=5.6, stride=16, hp=4))
    palms = (pose(g, twist=0, lean=-4, ry=-8, rl=-20, r=4.6, by=-8, bl=-20, roll=4.6, stride=14), pose(g, twist=0, lean=19, ry=-14, rl=3, r=9.95, by=-14, bl=3, roll=9.95, stride=18, hp=2),
             pose(g, twist=0, lean=20, ry=-14, rl=2, r=9.8, by=-14, bl=2, roll=9.8, stride=18, hp=2))
    dragon = (pose(g, twist=36, lean=20, ry=-2, rl=-74, r=6.4, roll=6.0, bank=5, stride=12, hp=0, spin=14, rise=-2), pose(g, twist=-10, lean=6, ry=-14, rl=8, r=9.4, by=-20, bl=-30, roll=6.0, stride=12, hp=-4, spin=-24, rise=4),
              m(pose(g, twist=-30, lean=-8, ry=-18, rl=72, r=9.9, by=-20, bl=-40, roll=6.0, hp=-20, spin=-120, rise=12), 0, 40, 80), pose(g, spin=-360))
    return {"roundhouse": [other(p) for p in rear], "rear_roundhouse": rear, "back_kick": back, "tornado_kick": tornado, "front_kick": front, "side_kick": side,
            "axe_kick": axe, "hook_kick": hook, "flying_side_kick": fly_side, "knee": knee, "leg_sweep": sweep, "crescent_kick": crescent,
            "flying_double_kick": both, "elbow": elbow, "palm": palm, "double_palm": palms, "dragon_fist": dragon}


def fists():
    g = FIST
    jab = (pose(g, twist=16, roll=6.4, r=5.4), pose(g, twist=40, lean=9, by=-15, bl=8, roll=9.95, r=5.2, stride=14, hp=4),
           pose(g, twist=38, lean=9, by=-14, bl=7, roll=9.7, r=5.2, stride=14, hp=4))
    cross = (pose(g, twist=30, lean=3, r=5.0, roll=6.4), pose(g, twist=-30, lean=12, ry=-13, rl=7, r=9.95, by=-30, bl=20, roll=5.2, stride=13, hy=-4, hp=5),
             pose(g, twist=-32, lean=12, ry=-15, rl=5, r=9.7, by=-30, bl=20, roll=5.2, stride=13, hy=-4, hp=5))
    hook = (pose(g, twist=-14, lean=6, by=48, bl=6, roll=6.6, r=5.4, brace=0.1, bank=-3), pose(g, twist=30, lean=8, by=-14, bl=10, roll=8.6, r=5.2, brace=0, bank=3, hy=3, hp=4),
            pose(g, twist=46, lean=7, by=-48, bl=12, roll=7.6, r=5.2, brace=0.1, bank=4, hy=5, hp=4))
    upper_cut = (pose(g, twist=32, lean=12, ry=-4, rl=-58, r=6.4, roll=6.2, bank=4, hp=0), pose(g, twist=-16, lean=8, ry=-16, rl=4, r=8.8, by=-30, bl=18, roll=5.4, stride=12, hp=0),
                 pose(g, twist=-28, lean=0, ry=-22, rl=46, r=8.6, by=-30, bl=18, roll=5.4, bank=-3, hp=-6))
    clips = carry(g)
    def other(p):
        """The same pose with each hand doing what the other did."""
        q = dict(p, ry=p["by"], rl=p["bl"], r=p["roll"], by=p["ry"], bl=p["rl"], roll=p["r"], brace=1 - p["brace"])
        for n in ("twist", "bank", "hy", "spin"):
            q[n] = -p.get(n, 0)
        for c in "ylfr":
            q["m" + c], q["o" + c] = p.get("o" + c, 0), p.get("m" + c, 0)
        return q
    # (the last two are the off hand's uppercut and the main hand's hook)
    for n, parts in enumerate((jab, cross, hook, upper_cut, [other(p) for p in upper_cut], [other(p) for p in hook]), 1):
        clips["attack_%02d" % n] = punch(g, *parts, 3, 7)
        settle = pose(g, twist="+3" if n in (1, 3, 5) else "-3", r="-0.3", roll="-0.3", hp="+1")
        clips["recovery_%02d" % n] = [key(0, g), key(1.8, settle), key(4, g)]
    for name, (cock, strike, through, *home) in kicks(g, other).items():
        rows = punch(g, cock, strike, through, 5, 10)
        if home:
            # (a whole turn ends where it came round to, not unwound)
            end = home[0]
            rows[-2] = key(8.2, {n: through.get(n, 0) + (dict(g, spin=end["spin"]).get(n, 0) - through.get(n, 0)) * 0.72 for n in NAMES + LEGS})
            rows[-1] = key(10, dict(g, spin=end["spin"]))
        clips[name] = rows
    # the Solmeri's (fight/KinStrings): an elbow of either arm, swung from out to the side across the front with the fist kept in by the
    # chest, and a backfist, from across the body out
    elbow = (pose(g, twist=-24, lean=4, by=24, bl=22, roll=4.6, r=5.4, brace=0.0, bank=-3), pose(g, twist=26, lean=9, by=-78, bl=26, roll=4.4, r=5.2, brace=0.0, bank=3, hy=4, hp=3),
             pose(g, twist=44, lean=8, by=-104, bl=24, roll=4.6, r=5.2, brace=0.0, bank=4, hy=6, hp=3))
    clips["lead_elbow"] = punch(g, *elbow, 3, 7)
    clips["rear_elbow"] = punch(g, *[other(p) for p in elbow], 3, 7)
    backfist = (pose(g, twist=34, lean=4, by=-74, bl=12, roll=6.0, r=5.4, brace=0.2, bank=2, hy=4), pose(g, twist=8, lean=6, by=-10, bl=9, roll=9.8, r=5.2, brace=0.3, stride=13, bank=-2, hp=2),
                pose(g, twist=-20, lean=5, by=46, bl=10, roll=9.4, r=5.2, brace=0.3, stride=13, bank=-4, hy=-5, hp=2))
    clips["backfist"] = punch(g, *backfist, 3, 7)
    clips["bare_recovery"] = [key(0, g), key(2, pose(g, lean="+2", stride="-1", hp="+1")), key(5, g)]
    launch = (pose(g, twist=36, lean=18, ry=-2, rl=-70, r=6.6, roll=6.0, bank=5, stride=12, hp=2), pose(g, twist=-14, lean=8, ry=-14, rl=6, r=9.4, by=-26, bl=14, roll=5.6, stride=12, hp=-2),
              pose(g, twist=-32, lean=-8, ry=-18, rl=66, r=9.8, by=-20, bl=4, roll=6.0, bank=-4, stride=6, hp=-14))
    clips["rising_attack"] = punch(g, *launch, 6, 12)
    overhand = (pose(g, twist=40, lean=-6, ry=22, rl=52, r=6.4, brace=0.9, roll=7.8, stride=14, hp=-4), pose(g, twist=-22, lean=14, ry=-13, rl=4, r=9.9, brace=0.7, by=-26, bl=12, roll=5.6, stride=16, hp=6),
                pose(g, twist=-36, lean=18, ry=-26, rl=-26, r=9.2, brace=0.6, by=-26, bl=12, roll=5.6, stride=16, hp=9))
    clips["aerial_attack"] = punch(g, *overhand, 7, 14)
    swing = (pose(g, twist=-26, lean=0, by=62, bl=16, roll=7.6, r=5.6, brace=0.1, bank=-5, stride=12), pose(g, twist=28, lean=10, by=-13, bl=5, roll=9.4, r=5.2, brace=0.1, bank=3, stride=16, hp=5),
             pose(g, twist=48, lean=11, by=-46, bl=-6, roll=8.4, r=5.2, brace=0.2, bank=5, stride=16, hp=6))
    clips["aerial_attack_combo"] = punch(g, *swing, 7, 14)
    # both fists over the head, then down together
    up = pose(g, twist=0, lean=-10, ry=-24, rl=72, r=8.0, by=-24, bl=72, roll=8.0, stride=14, hp=-14)
    down = pose(g, twist=0, lean=22, ry=-26, rl=-40, r=9.6, by=-26, bl=-40, roll=9.6, stride=16, hp=18)
    rise = {n: g[n] + (up[n] - g[n]) * 0.72 for n in NAMES}
    drive = {n: up[n] + (down[n] - up[n]) * 0.65 for n in NAMES}
    clips["plunge"] = [key(0, g), key(4, rise), key(8, up), key(11, up), key(14, drive), key(17, down)]
    clips["plunge_recovery"] = [key(0, down), key(14, {n: down[n] + (g[n] - down[n]) * 0.5 for n in NAMES}), key(25, pose(g, lean="+2")), key(32, g)]
    return clips


def build(name):
    g, strokes = STYLES[name]
    clips = carry(g)
    start = g
    for n, (parts, peak, duration, rest) in enumerate(strokes, 1):
        clip = stroke(start, parts, peak, duration)
        clips["attack_%02d" % n] = clip
        end = unkey(clip[-1])
        clips["recovery_%02d" % n] = recovery(end, g, rest)
        start = end
    two_handed = name in TWO_HANDED
    _, base_peak, base_dur, _ = strokes[0]
    u = two(upper(g)) if two_handed else upper(g)
    a1 = two(cut(g, wide=1.05)) if two_handed else cut(g, wide=1.05)
    a2 = two(back(g, wide=1.05)) if two_handed else back(g, wide=1.05)
    clips["rising_attack"] = stroke(g, u, base_peak, base_dur)
    clips["aerial_attack"] = stroke(g, a1, base_peak + 1, base_dur + 2)
    clips["aerial_attack_combo"] = stroke(unkey(clips["aerial_attack"][-1]), a2, base_peak + 1, base_dur + 2)
    plunge = plunge_clip(g, two_handed)
    clips["plunge"] = plunge
    clips["plunge_recovery"] = recovery(unkey(plunge[-1]), g, 32)
    return clips


# ------------------------------------------------------------------------------------------------ the dodge
# client/fight/EvadeKeys reads these: ticks, then radians (hop: pixels). spin tips the whole body forward about the hips (a full
# turn is the roll), lean bends the upper body past that; thighs and arms swing forward on a minus; head + is chin down.
# Between rows it flows on a Hermite curve. tools/evade_preview.py draws them and fails on a limb in the ground.
EVADE_NAMES = ["t", "spin", "lean", "thigh_r", "thigh_l", "knee_r", "knee_l", "arm_r", "arm_l", "out", "elbow_r", "elbow_l", "head", "hop"]
EVADE = {
    # a drop into a deep, low lunge the way you go, held as it slides, then up
    "step": [
        (0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
        (2, 0.1, 0.45, 0.62, -1.15, 0.12, 1.1, 0.45, -0.75, 0.3, 0.5, 0.7, -0.35, 0),
        (4, 0.12, 0.55, 0.74, -1.32, 0.1, 1.3, 0.55, -0.85, 0.35, 0.55, 0.8, -0.45, 0),
        (8, 0.08, 0.42, 0.62, -1.08, 0.12, 1.05, 0.25, -0.65, 0.28, 0.6, 0.75, -0.32, 0),
        (14, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
    ],
    # sat back over the rear leg, the front one out ahead, the guard up, eyes still on the foe
    "back": [
        (0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
        (2, -0.1, 0.3, 0.1, -0.75, 0.75, 0.45, -0.6, -0.85, 0.22, 0.7, 0.8, -0.18, 0),
        (4, -0.12, 0.4, 0.05, -0.9, 1.05, 0.5, -0.7, -0.95, 0.25, 0.8, 0.9, -0.25, 0),
        (8, -0.06, 0.3, 0.05, -0.65, 0.8, 0.45, -0.5, -0.7, 0.2, 0.65, 0.75, -0.18, 0),
        (14, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
    ],
    # out of the step's lunge: a dive onto the hands, over the shoulders, onto the feet low, then up
    "roll": [
        (0, 0.12, 0.5, 0.68, -1.22, 0.12, 1.18, -0.3, -0.9, 0.28, 0.4, 0.55, -0.3, 0),
        (1.5, 0.75, 0.45, 0.35, -0.65, 0.35, 0.6, -2.1, -2.25, 0.2, 0.25, 0.25, -0.15, 1),
        (3, 1.65, 0.45, 0.1, -0.4, 0.45, 0.6, -2.45, -2.45, 0.18, 0.35, 0.35, 0.75, 0),
        (4.5, 2.65, 0.95, -0.75, -1.1, 0.95, 1.05, -1.85, -1.85, 0.3, 1, 1, 1.15, 0),
        (6, 3.85, 0.95, -1.25, -1.45, 1.35, 1.45, -1.15, -1.15, 0.38, 0.95, 0.95, 1, 0),
        (8, 5.25, 0.75, -1.4, -1.6, 1.8, 1.85, -0.95, -0.95, 0.4, 0.6, 0.6, 0.5, 0),
        (10, 6.33, 0.65, -1.05, -1.55, 1.85, 1.75, -0.75, -0.9, 0.35, 0.4, 0.45, -0.1, 0),
        (12, 6.4, 0.6, -0.55, -1.4, 1.5, 1.45, -0.4, -0.7, 0.28, 0.4, 0.5, -0.3, 0),
        (19, 6.2832, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
    ],
    # the dash in the air: the body thrown flat along its way, arms and legs trailing
    "air": [
        (0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
        (1.5, 0.45, 0.25, 0.55, 0.15, 0.35, 0.6, 0.75, 0.6, 0.3, 0.35, 0.35, -0.45, 0),
        (4, 0.5, 0.2, 0.65, 0.3, 0.4, 0.55, 0.9, 0.75, 0.32, 0.3, 0.3, -0.5, 0),
        (8, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
    ],
    # the upright step (to the side or back): lean, stance, arms up, arms out, the share of it to get in, and to get out
    "lunge": [(0.3, 0.45, -0.9, 0.25, 0.2, 0.55)],
}


def write(name, clips):
    with open(os.path.join(ROOT, name + ".json"), "w", encoding="utf-8", newline="\n") as f:
        f.write("{\n" + ",\n".join('\t"%s": %s' % (k, json.dumps(v)) for k, v in clips.items()) + "\n}\n")
    print(name, len(clips), "clips")


def main():
    os.makedirs(ROOT, exist_ok=True)
    for name in STYLES:
        write(name, build(name))
    write("fist", fists())
    assert all(len(row) == len(EVADE_NAMES) for clip in ("step", "back", "roll", "air") for row in EVADE[clip])
    write("evade", EVADE)


if __name__ == "__main__":
    main()

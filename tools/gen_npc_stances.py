"""Writes the NPC stances for the weapons gen_weapon_stances.py adds: four stances and a breather for each.

    python3 -I tools/gen_npc_stances.py            (from the repo root)

A fighting NPC (Kingdoms' FightStances, drawn by NpcStances) shifts between four stances of its weapon and stops for
breath between bursts. Sword, greatsword, rapier and fists have theirs already; this script makes them for the eleven
stances gen_weapon_stances.py authors, from those stances' own feet and arms, so an NPC's stance is the player's stance
with its weight moved about:

    0  weight back, hips turned away
    1  weight forward, the weapon a little higher
    2  a half step back, the weapon a little lower
    3  halfway into the guard

The breather: bent over, the weapon hanging, the free hand on the knee (a pair: both blades down), heaving.
Output goes to Jaymo's Kingdoms' `player_animations` only: only NPCs play these.
"""
import importlib.util
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
_spec = importlib.util.spec_from_file_location("gen_weapon_stances", os.path.join(ROOT, "tools", "gen_weapon_stances.py"))
G = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(G)

OUT = os.path.join(ROOT, "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms", "player_animations")
STANCE_LOOP = 4.0  # seconds: one slow breath, as the older NPC stances
BREATHER_LOOP = 2.0  # seconds: one heave
NAMES = list(G.TRANSITIONS)


def _blend(feet, a, b, t):
    """Arms aimed {@code t} of the way from one set of arms' directions to another's."""
    args = {}
    for k in ("right", "item", "left", "left_item"):
        va, vb = a.args.get(k), b.args.get(k)
        args[k] = va if va is None or vb is None else tuple(x + (y - x) * t for x, y in zip(va, vb))
    along_a, along_b = a.args.get("along"), b.args.get("along")
    args["along"] = along_a if along_a is not None and along_b is not None and (along_a > 0) == (along_b > 0) else along_a
    if args["along"] is not None:
        args["left"], args["left_item"] = None, None
    return G.aim(feet, **args)


def variants(name):
    """The four stances, each as (feet, arms)."""
    feet, rest, guard, _source = G.STANCES[name]
    f0 = G.turned(feet, yaw=-7.0, lean=3.0)
    f1 = G.turned(feet, yaw=7.0, lean=-4.0)
    f2 = G.turned(feet, yaw=12.0, step=1.8)
    f3 = G.turned(feet, yaw=-10.0, lean=-2.0, step=0.8)
    up = dict(nudge_right=(0.0, -0.3, -0.15), nudge_item=(0.0, -0.15, 0.0))
    low = dict(nudge_right=(0.05, 0.1, 0.0), nudge_item=(0.0, 0.3, 0.0))
    if rest.args.get("left") is not None:
        up["nudge_left"], low["nudge_left"] = (0.0, -0.15, -0.1), (0.0, 0.25, 0.1)
    return [(f0, rest.again(feet=f0)), (f1, rest.again(feet=f1, **up)), (f2, rest.again(feet=f2, **low)),
            (f3, _blend(f3, rest, guard, 0.5))]


def stance_frames(feet, arms):
    """A slow breath on one stance: out, a little lean and the hands sinking, back."""
    breath = G.turned(feet, lean=-1.5)
    sunk = arms.again(feet=breath, nudge_right=(0, -0.05, 0), nudge_left=(0, -0.05, 0)) \
        if arms.args.get("left") is not None else arms.again(feet=breath, nudge_right=(0, -0.05, 0))
    return [(0.0, G.planted(feet, arms)), (STANCE_LOOP / 2, G.planted(breath, sunk)), (STANCE_LOOP, G.planted(feet, arms))]


def breather(name, heave):
    feet, rest, _guard, _source = G.STANCES[name]
    f = G.turned(feet, lean=22.0 + heave * 4.0)
    item = (0.05, 0.95, -0.35) if rest.args.get("along") is None else (0.1, 0.75, -0.65)
    kw = dict(right=(-0.12, 1.0, -0.2 - heave * 0.05), item=item, left=(0.12, 1.0, -0.6))
    if name == "dual":
        kw.update(left=(0.12, 1.0, -0.35), left_item=(0.0, 0.9, -0.45))
    return G.planted(f, G.aim(f, **kw))


def jobs():
    out = []
    for name in NAMES:
        for i, (feet, arms) in enumerate(variants(name)):
            out.append(("npc_%s_stance_%d" % (name, i), stance_frames(feet, arms)))
        out.append(("npc_%s_breather" % name, [(0.0, breather(name, 0.0)), (BREATHER_LOOP / 2, breather(name, 1.0)),
                                               (BREATHER_LOOP, breather(name, 0.0))]))
    return out


def main():
    names = jobs()
    for name, frames in names:
        converted = G.CONVERT.convert("idle", {"animation_length": frames[-1][0], "bones": G.keyed(frames)}, False)
        converted["loop"] = True
        G.CONVERT.write(os.path.join(OUT, name + ".json"), name, converted)
    print("%d NPC clips written" % len(names))


if __name__ == "__main__":
    main()

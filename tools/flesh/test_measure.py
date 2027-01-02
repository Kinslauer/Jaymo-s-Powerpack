"""Films with a known truth for measure.py. Run: python -B tools/flesh/test_measure.py  (add -v for names)

The made-up body is a player: 1 px = 1/16 block, feet at the root, front at -z, y up. `python -B tools/flesh/test_measure.py
--count 40` also films every kind of case that often at random places, turns and sizes, and prints false alarms and misses.
"""

import gzip
import json
import random
import sys
import tempfile
import time
import unittest
from math import asin, cos, pi, radians, sin
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).parent))
import measure as ms  # noqa: E402

# bone: pivot, box (both in pixels, box around the pivot), parent
PLAYER = {
    "head": ((0, 24, 0), (-4, 0, -4, 4, 8, 4)),
    "body": ((0, 24, 0), (-4, -12, -2, 4, 0, 2)),
    "right_arm": ((-5, 22, 0), (-3, -10, -2, 1, 2, 2)),
    "left_arm": ((5, 22, 0), (-1, -10, -2, 3, 2, 2)),
    "right_leg": ((-1.9, 12, 0), (-2, -12, -2, 2, 0, 2)),
    "left_leg": ((1.9, 12, 0), (-2, -12, -2, 2, 0, 2)),
}
def dragon():
    """A winged beast, nested as GeckoLib nests it. Boxes here are in model space, feet at 0."""
    b = {"body": ((0, 12, 0), (-5, 12, -10, 5, 22, 10)),
         "body/neck": ((0, 19, -9), (-2.5, 16.5, -17, 2.5, 21.5, -8)), "body/neck/head": ((0, 19, -16), (-3, 16, -23, 3, 22, -16)),
         "body/neck/head/jaw": ((0, 16.5, -16.5), (-2.5, 14.5, -22.5, 2.5, 16.5, -16.5)),
         "body/tail1": ((0, 19, 9), (-2.5, 17, 9, 2.5, 21, 17)), "body/tail1/tail2": ((0, 19, 16.5), (-2, 17.5, 16, 2, 20.5, 24)),
         "body/tail1/tail2/tail3": ((0, 19, 23.5), (-1.5, 18, 23, 1.5, 20, 31))}
    for side, x in (("right", -1), ("left", 1)):
        for end, z in (("front", -7), ("hind", 7)):
            leg = f"body/{end}_{side}_leg"
            box = lambda w, y0, y1, z0, z1: (4 * x - w, y0, z + z0, 4 * x + w, y1, z + z1)
            b[leg] = ((4 * x, 14, z), box(2, 7, 15, -2, 2))
            b[leg + "/shin"] = ((4 * x, 7, z), box(1.5, 1, 8, -1.5, 1.5))
            b[leg + "/shin/foot"] = ((4 * x, 1.5, z), box(2, 0, 2, -3, 2))
        span = lambda a, c, *yz: (min(a * x, c * x), yz[0], yz[1], max(a * x, c * x), yz[2], yz[3])
        w = f"body/{side}_wing"
        b[w] = ((5 * x, 21, -4), span(4.5, 17, 20.5, -5, 22, -3))
        b[w + "/skin"] = ((5 * x, 21, -4), span(5.5, 17, 21.2, -3, 21.2, 8))
        b[w + "/tip"] = ((17 * x, 21, -4), span(16.5, 30, 20.6, -5, 21.9, -3))
        b[w + "/tip/skin"] = ((17 * x, 21, -4), span(17, 30, 21.2, -3, 21.2, 6))
    return b


FLOOR = [[-40, -1, -40, 40, 0, 40]]


def euler(x=0, y=0, z=0):
    x, y, z = radians(x), radians(y), radians(z)
    rx = np.array([[1, 0, 0], [0, cos(x), -sin(x)], [0, sin(x), cos(x)]])
    ry = np.array([[cos(y), 0, sin(y)], [0, 1, 0], [-sin(y), 0, cos(y)]])
    rz = np.array([[cos(z), -sin(z), 0], [sin(z), cos(z), 0], [0, 0, 1]])
    return rz @ ry @ rx


class Film:
    """pose(f) gives {bone: {"r": (x, y, z) degrees, "t": (x, y, z) px}}, root(f) the root in px. "bend": degrees at the knee,
    half way down the limb, written as the film rig writes it: the upper box, and the lower one as bone/shin."""

    def __init__(self, pose=lambda f: {}, root=lambda f: (0, 0, 0), frames=40, state=lambda f: "standing", move="test", armour=0, held=False, grip=3,
                 cape=False, extra=None, name="case", place=(0, 0, 0), yaw=0.0, scale=1.0, model_space=False, ground=None, drop=None, beast=False, on_ground=None, width=None, wing_layer="wing"):
        self.__dict__.update(locals())

    def lines(self):
        yield {"v": 1, "case": self.name, "body": "test:player", "armour": "plate" if self.armour else "", "held": "sword" if self.held else "",
               "move": self.move, "seed": 1, "commit": "x", "fps": 20,
               "ground": [[a + b for a, b in zip(g, tuple(self.place) * 2)] for g in (self.ground or FLOOR)]}
        turn = euler(y=self.yaw)
        bones = {**(dragon() if self.beast else PLAYER), **(self.extra or {})}
        for f in range(self.frames):
            pose, root = self.pose(f), np.array(self.root(f), float)
            cubes = []

            def put(layer, tex, bone, box, R, at, n=0):
                at = np.asarray(at, float)
                box = np.array(box, float)
                if self.model_space and not self.beast:  # as GeckoLib does: the cube is stored around the model's feet, not its pivot
                    pivot = np.array(bones.get(bone.removesuffix(ms.BENT), ((0, 24, 2),))[0], float)
                    box = box + np.tile(pivot, 2)
                    at = at - R @ pivot
                M = np.concatenate([turn @ R * self.scale, (turn @ (root + at * self.scale) / 16)[:, None] + np.array(self.place)[:, None]], 1)
                cubes.append({"p": f"root/{bone}", "l": layer, "k": tex, "n": n, "b": [round(v / 16, 6) for v in box], "m": [round(v, 6) for v in M.ravel()]})

            done = {}
            for bone, (pivot, box) in bones.items() if self.beast else ():
                up, top = done.get(bone.rpartition("/")[0], (np.eye(3), np.zeros(3)))
                p = pose.get(bone, {})
                R, c = euler(*p.get("r", (0, 0, 0))), np.array(pivot, float)
                done[bone] = up @ R, top + up @ (c + p.get("t", (0, 0, 0)) - R @ c)
                R, at = done[bone]
                off = np.zeros(3) if self.model_space else c
                put(self.wing_layer if "wing" in bone else "body", "scales", bone, np.array(box, float) - np.tile(off, 2), R, at + R @ off)
            for bone, (pivot, box) in bones.items() if not self.beast else ():
                p = pose.get(bone, {})
                R, at = euler(*p.get("r", (0, 0, 0))), np.array(pivot, float) + p.get("t", (0, 0, 0))
                if self.drop and self.drop(f, bone):
                    continue
                if p.get("bend"):
                    mid = np.array((0, (box[1] + box[4]) / 2, 0))
                    put("body", "skin", bone, (*box[:1], mid[1], *box[2:]), R, at)
                    B2 = R @ euler(p["bend"])
                    put("body", "skin", bone + ms.BENT, (*box[:4], mid[1], box[5]), B2, at + R @ mid - B2 @ mid)
                else:
                    put("body", "skin", bone, box, R, at)
                if self.armour and bone in PLAYER:
                    a = np.array(box, float) + np.repeat([-self.armour, self.armour], 3)
                    w = pose.get("plate_" + bone)
                    if w is None:
                        put("armour", "plate", bone, a, R, at)
                    else:
                        put("armour", "plate", bone, a, euler(*w.get("r", (0, 0, 0))), np.array(pivot, float) + w.get("t", (0, 0, 0)))
                if self.held and bone == "right_arm":
                    s = pose.get("sword", {})
                    put("held", "sword", "right_arm/item", (-.5, -.5, -20, .5, .5, self.grip), R @ euler(*s.get("r", (0, 0, 0))),
                        at + R @ (np.array((-1, -8.5, 0)) + s.get("t", (0, 0, 0))))
            if self.cape:
                p = pose.get("cape", {})
                put("cape", "cape", "cape", (-5, -16, 0, 5, 0, 1), euler(*p.get("r", (0, 0, 0))), np.array((0, 24, 2), float) + p.get("t", (0, 0, 0)))
            flag = {} if self.on_ground is None else {"on_ground": self.on_ground(f)}
            if self.width is not None:
                flag["width"] = self.width
            yield {"f": f, "t": f + 0.5, **flag, "state": self.state(f), "root": (turn @ root / 16 + self.place).tolist(), "yaw": self.yaw, "cubes": cubes}

    def write(self, folder):
        path = Path(folder) / f"{self.name}.jsonl.gz"
        with gzip.open(path, "wt", encoding="utf-8", compresslevel=1) as fh:
            for line in self.lines():
                fh.write(json.dumps(line) + "\n")
        return path


def measure(film, rest=True, limits="fine", **changes):
    ms.use_limits(limits, **changes)
    with tempfile.TemporaryDirectory() as d:
        r = None
        if rest:
            r = ms.Case(Film(name="rest", move="rest", frames=2, **{k: getattr(film, k) for k in ("armour", "held", "grip", "cape", "extra", "scale", "model_space", "beast", "wing_layer")}).write(d))
        return ms.measure_case(ms.Case(film.write(d)), r)


def kinds(report):
    return {r["kind"] for r in report["faults"]} - {"clip_hidden"}


def worst(report, kind):
    return max([r["worst"] for r in report["faults"] if r["kind"] == kind], default=0)


def smooth(f, at, length):
    """0 to 1 between two frames, easing in and out."""
    x = min(max((f - at) / length, 0), 1)
    return x * x * (3 - 2 * x)


def walk(v, slip=0.0):
    """Legs whose planted foot stays put in the world while the root goes v px a frame towards -z. slip: px a frame it does not."""
    def pose(f):
        out = {}
        for side, off in (("right", 0), ("left", 10)):
            u = (f + off) % 20
            reach = (v - slip) * 5
            z = -reach + (v - slip) * u if u < 10 else reach - 2 * reach * smooth(u, 10, 10)
            lift = 0 if u < 10 else 2.5 * sin(pi * (u - 10) / 10)
            a = np.degrees(asin(z / 12))
            out[side + "_leg"] = {"r": (-a, 0, 0), "t": (0, lift, 0)}
            out[("left" if side == "right" else "right") + "_arm"] = {"r": (-a, 0, 0)}
        return out
    return pose


def ramp(depth, f, at=15, hold=8):
    return depth * (smooth(f, at, 5) - smooth(f, at + hold, 5))


# name: (film maker from a random source, kinds it must show under "fine", under "checker")
TAIL = {"tail": ((0, 14, 12), (-1.5, -1.5, -5, 1.5, 1.5, 5))}


def cases():
    T = {}

    def case(name, fine, checker=None):
        def keep(make):
            T[name] = (make, set(fine), set(fine if checker is None else checker))
        return keep

    # ---- nothing wrong ----
    case("still", ())(lambda r: dict())
    case("breathing", ())(lambda r: dict(pose=lambda f: {"right_arm": {"r": (2 * sin(f / 8), 0, -2 - 2 * sin(f / 9))}, "left_arm": {"r": (-2 * sin(f / 8), 0, 2 + 2 * sin(f / 9))},
                                                         "head": {"r": (4 * sin(f / 10), 15 * sin(f / 12), 0)}}))
    case("arms up, forward, out", ())(lambda r: dict(pose=lambda f: {"right_arm": {"r": (90 * smooth(f, 3, 12), 0, 0)}, "left_arm": {"r": (0, 0, 90 * smooth(f, 15, 12))}}))
    case("sitting legs", ())(lambda r: dict(ground=[[-40, -9, -40, 40, -8, 40]], state=lambda f: "limp", pose=lambda f: {"right_leg": {"r": (80 * smooth(f, 3, 12), 10 * smooth(f, 9, 9), 0)}, "left_leg": {"r": (80 * smooth(f, 3, 12), -10 * smooth(f, 9, 9), 0)}}))

    @case("walk, planted feet", ())
    def _(r):
        v = r.uniform(.4, .8)
        return dict(pose=walk(v), root=lambda f: (0, 0, -v * f), frames=60)

    @case("fast smooth swing", ())
    def _(r):
        n = r.choice([4, 5, 6])
        return dict(held=True, pose=lambda f: {"right_arm": {"r": (20 + 110 * smooth(f, 4, 10) - 130 * smooth(f, 16, n), 0, 0)}})
    case("armour at work", ())(lambda r: dict(armour=1, pose=lambda f: {"right_arm": {"r": (35 * smooth(f, 3, 12), 0, 0)}, "left_arm": {"r": (-40 * smooth(f, 9, 12), 0, 8 * smooth(f, 9, 12))}}))
    case("cape blown out", ())(lambda r: dict(cape=True, pose=lambda f: {"cape": {"r": (-13 - 9 * sin(f / 6), 0, 0)}}))

    @case("weapon turning in the fist", ())
    def _(r):
        return dict(held=True, pose=lambda f: {"right_arm": {"r": (10 * smooth(f, 5, 12), 0, 0)}, "sword": {"r": (15 * smooth(f, 5, 12), 0, 0)}})

    case("a leap", ())(lambda r: dict(root=lambda f: (0, 28 * sin(pi * min(max(f - 8, 0), 20) / 20), 0), pose=lambda f: {"right_leg": {"r": (15 * smooth(f, 8, 8) - 15 * smooth(f, 20, 8), 0, 0)}}))
    case("steps in place", ())(lambda r: dict(pose=lambda f: {("left" if f % 24 < 12 else "right") + "_leg": {"r": (30 * sin(pi * (f % 12) / 12), 0, 0)}}))
    case("one raised leg", ())(lambda r: dict(pose=lambda f: {"left_leg": {"r": (45 * smooth(f, 5, 10), 0, 0)}}))
    case("knockback with steps", ())(lambda r: dict(state=lambda f: "staggering" if 10 < f < 24 else "standing", root=lambda f: (0, 30 * sin(pi * min(max(f - 10, 0), 12) / 12), 24 * smooth(f, 10, 12))))
    case("head turns quickly", ())(lambda r: dict(pose=lambda f: {"head": {"r": (0, min(max(f - 10, 0), 6) * 10, 0)}}))
    case("gecko boxes, arms moving", ())(lambda r: dict(model_space=True, pose=lambda f: {"right_arm": {"r": (90 * smooth(f, 3, 12), 0, 0)}, "left_arm": {"r": (0, 0, 80 * smooth(f, 15, 12))}}))
    case("part hovering near", ())(lambda r: dict(extra=TAIL, pose=lambda f: {"tail": {"t": (0, 0, -ramp(4.5, f))}}))

    # ---- one fault each ----
    @case("arm pushed into the chest", ("clip",))
    def _(r):
        d = r.uniform(1.2, 3)
        return dict(pose=lambda f: {"right_arm": {"t": (ramp(d, f), 0, 0)}})

    @case("arm folded through the chest", ("clip",))
    def _(r):
        a = r.uniform(25, 60)
        return dict(pose=lambda f: {"right_arm": {"r": (0, 0, a * smooth(f, 8, 12))}})

    @case("gecko arm through the chest", ("clip",))
    def _(r):
        a = r.uniform(25, 60)
        return dict(model_space=True, pose=lambda f: {"right_arm": {"r": (0, 0, a * smooth(f, 8, 12))}})

    @case("turned tail into the back", ("clip",))
    def _(r):
        d, a = r.uniform(.8, 2.5), r.uniform(10, 80)
        # a box turned about y: its nearest corner reaches 5 cos + 1.5 sin from its middle, which sits 10 px off the back
        reach = 5 * cos(radians(a)) + 1.5 * sin(radians(a))
        return dict(extra=TAIL, pose=lambda f: {"tail": {"r": (0, a * smooth(f, 2, 10), 0), "t": (0, 0, -ramp(10 - reach + d, f, 15))}})

    @case("legs crossing", ("clip",))
    def _(r):
        a = r.uniform(8, 15)
        return dict(pose=lambda f: {"left_leg": {"r": (0, 0, -a * smooth(f, 8, 12))}}, state=lambda f: "limp")

    @case("sword through the leg and floor", ("clip", "ground"))
    def _(r):
        return dict(held=True, pose=lambda f: {"sword": {"r": (-75 * smooth(f, 5, 12), -12 * smooth(f, 5, 12), 0), "t": (3 * smooth(f, 5, 12), 0, 0)}})
    case("cape into the legs", ("clip",))(lambda r: dict(cape=True, pose=lambda f: {"cape": {"r": (18 * smooth(f, 5, 12), 0, 0)}}))

    @case("one-frame clip under 2 px", ("clip",), ())
    def _(r):
        return dict(extra=TAIL, pose=lambda f: {"tail": {"t": (0, 0, -6.2 if f == 20 else -3.9 if f in (19, 21) else -1.8 if f in (18, 22) else 0)}})

    @case("one-frame clip over 2 px", ("clip", "jump_move"), ("clip",))
    def _(r):
        return dict(extra=TAIL, pose=lambda f: {"tail": {"t": (0, 0, -8 if f == 20 else -4.5 if f in (19, 21) else -2 if f in (18, 22) else 0)}})

    @case("arm out through its armour", ("armour_poke", "apart"))
    def _(r):
        a = r.uniform(20, 40)
        return dict(armour=1, pose=lambda f: {"right_arm": {"r": (a * smooth(f, 8, 10), 0, 0)}, "plate_right_arm": {}})

    @case("gliding with stiff legs", ("slide",))
    def _(r):
        v = r.uniform(.3, 1.2)
        return dict(root=lambda f: (0, 0, -v * f))

    @case("walk whose feet slip", ("slide",))
    def _(r):
        v, s = .7, r.uniform(.2, .35)
        return dict(pose=walk(v, s), root=lambda f: (0, 0, -v * f), frames=60)

    @case("foot drags while standing", ("slide",))
    def _(r):
        d = r.uniform(2, 4)
        return dict(pose=lambda f: {"left_leg": {"t": (0, 0, d * smooth(f, 8, 16))}})

    @case("feet sink", ("ground",))
    def _(r):
        d = r.uniform(.9, 4)
        return dict(root=lambda f: (0, -d * smooth(f, 8, 12), 0))

    # The body is drawn in the air while the entity stands on the ground.
    def high(d, more=lambda f, x: {}, at=12, hold=12):
        def pose(f):
            x = smooth(f, 4, 8) - smooth(f, at + hold, 8)
            more_ = more(f, x)
            return {b: {"t": (0, d * x, 0), **more_.get(b, {})} for b in PLAYER}
        return pose
    knees = lambda a: lambda f, x: {s + "_leg": {"r": (a * x, 0, 0), "bend": -2 * a * x} for s in ("right", "left")}
    case("hangs over its landing", ("hang",))(lambda r: dict(pose=high(r.uniform(4, 16))))
    case("hangs with folded legs", ("hang",))(lambda r: dict(pose=high(r.uniform(4, 16), knees(r.uniform(20, 55)))))
    case("folds its legs in the air", ("hang",))(lambda r: dict(pose=high(0, knees(r.uniform(50, 60)))))
    case("hangs, legs not recorded", ("hang", "undrawn"))(lambda r: dict(pose=high(r.uniform(4, 16)), drop=lambda f, b: "leg" in b and 8 < f < 28))
    case("hangs limp", ("hang",))(lambda r: dict(state=lambda f: "limp", pose=high(r.uniform(4, 16))))
    case("hangs over a stair", ("hang",))(lambda r: dict(ground=FLOOR + [[-2, 0, -2, 2, .5, 2]], root=lambda f: (0, 8, 0), pose=high(r.uniform(4, 16))))
    case("legs not recorded, body in place", ("undrawn",))(lambda r: dict(drop=lambda f, b: "leg" in b and 8 < f < 28))
    case("crouches on bent knees", ())(lambda r: (lambda a: dict(pose=lambda f: (lambda q, x: {b: {
        "t": (0, 12 * cos(radians(q)) + 2 * sin(radians(q)) - 12, 0), **knees(a)(f, x).get(b, {})} for b in PLAYER})(a * ramp(1, f, 8, 12), ramp(1, f, 8, 12))))(r.uniform(15, 35)))
    # Both feet are over 2 px up for 3 frames a stride, the hips stay.
    case("a stiff run on the spot", ())(lambda r: dict(pose=lambda f: {k + "_leg": {"r": (x * 60 * sin(pi * f / 6), 0, 0)} for k, x in (("right", 1), ("left", -1))}))
    case("lies limp on the floor", ())(lambda r: dict(state=lambda f: "limp", pose=lambda f: (lambda a: {
        b: {"r": (a, 0, 0), "t": tuple(euler(a) @ np.array(v[0], float) - v[0] + (0, -4 * sin(radians(a)), 0))} for b, v in PLAYER.items()})(-90 * smooth(f, 3, 18))))

    case("a little off the floor", ("float",))(lambda r: dict(pose=lambda f: {b: {"t": (0, 1.7 * smooth(f, 8, 8), 0)} for b in PLAYER}))

    @case("hovering", ("hang",))
    def _(r):
        d = r.uniform(2.4, 4)
        return dict(pose=lambda f: {b: {"t": (0, d * smooth(f, 8, 8), 0)} for b in PLAYER})

    @case("arm snaps", ("jump_turn",))
    def _(r):
        a = r.uniform(45, 80)
        return dict(pose=lambda f: {"right_arm": {"r": (a if f >= 20 else 0, 0, 0)}})
    case("arm twitches 25 degrees", ("jump_turn",), ())(lambda r: dict(pose=lambda f: {"right_arm": {"r": (25 if f >= 20 else 0, 0, 0)}}))
    case("one wrong frame", ("jump_turn",), ())(lambda r: dict(pose=lambda f: {"right_arm": {"r": (55 if f == 20 else 0, 0, 0)}}))

    @case("arm off its shoulder", ("apart",), ("apart",))
    def _(r):
        d = r.uniform(1.6, 5)
        return dict(pose=lambda f: {"right_arm": {"t": (-ramp(d, f), 0, 0)}})
    case("sword leaves the hand", ("apart",))(lambda r: dict(held=True, pose=lambda f: {"sword": {"t": (-ramp(9, f), 0, 0)}}))
    case("arm shifts at the shoulder", ("jump_move",))(lambda r: dict(pose=lambda f: {"right_arm": {"t": (0, 0, 3.6 if f >= 20 else 0)}}))
    case("whole body jumps", ("jump_move",), ("jump_move",))(lambda r: dict(root=lambda f: (0, 20 if f < 20 else 60, 0)))
    return T


def beasts():
    """Kinds of film that were written after measure.py worked on cases()."""
    T = {}

    def case(name, *want):
        def keep(make):
            T[name] = (lambda r: dict(beast=True, **make(r)), set(want), set(want))
        return keep
    LEGS = [f"body/{e}_{s}_leg" for e in ("front", "hind") for s in ("right", "left")]
    both = lambda f: {f"body/{s}_wing{k}": v for s, x in (("right", -1), ("left", 1)) for k, v in f(x).items()}
    case("beast still")(lambda r: dict())
    case("beast flaps")(lambda r: dict(pose=lambda f: both(lambda x: {"": {"r": (0, 0, x * (20 - 20 * cos(f / 5)))}, "/tip": {"r": (0, 0, x * 15 * sin(f / 5))}})))
    case("beast sways tail and neck")(lambda r: dict(pose=lambda f: {**{b: {"r": (0, 14 * sin(f / 7 - i), 0)} for i, b in enumerate(
        ("body/tail1", "body/tail1/tail2", "body/tail1/tail2/tail3"))}, "body/neck": {"r": (-12 * sin(f / 9), 10 * sin(f / 8), 0)}}))
    case("beast opens its mouth")(lambda r: dict(pose=lambda f: {"body/neck/head/jaw": {"r": (-28 * smooth(f, 5, 8), 0, 0)}}))
    case("beast lifts a paw")(lambda r: dict(pose=lambda f: {LEGS[0]: {"r": (50 * smooth(f, 5, 10), 0, 0)}, LEGS[0] + "/shin": {"r": (-90 * smooth(f, 5, 10), 0, 0)}}))

    @case("beast crouches on planted feet")
    def _(r):
        def pose(f):
            a = 25 * smooth(f, 5, 15)
            # equal legs of 7 and 5.5 px: the shin leans back just enough to keep the foot under the hip
            k = np.degrees(asin(7 * sin(radians(a)) / 5.5))
            drop = 12.5 - 7 * cos(radians(a)) - 5.5 * cos(radians(k))
            out = {"body": {"t": (0, -drop, 0)}}
            for leg in LEGS:
                out.update({leg: {"r": (a, 0, 0)}, leg + "/shin": {"r": (-a - k, 0, 0)}, leg + "/shin/foot": {"r": (k, 0, 0)}})
            return out
        return dict(pose=pose)
    case("beast wing through its back", "clip")(lambda r: dict(pose=lambda f: {"body/left_wing": {"r": (0, 0, 172 * smooth(f, 5, 25))}}))
    case("beast wing folds into its flank", "clip")(lambda r: dict(pose=lambda f: {"body/left_wing": {"r": (0, -80 * smooth(f, 5, 15), 0), "t": (-2 * smooth(f, 5, 15), -3 * smooth(f, 5, 15), 0)}}))
    case("beast tail into its leg and the floor", "clip", "ground")(lambda r: dict(pose=lambda f: {"body/tail1": {"r": (80 * smooth(f, 3, 15), 0, 0)}, "body/tail1/tail2": {"r": (50 * smooth(f, 3, 15), 25 * smooth(f, 3, 15), 0)}, "body/tail1/tail2/tail3": {"r": (10 * smooth(f, 3, 15), 0, 0)}}))
    case("beast head into its chest", "clip")(lambda r: dict(pose=lambda f: {"body/neck": {"r": (-75 * smooth(f, 3, 15), 0, 0)}, "body/neck/head": {"r": (-70 * smooth(f, 3, 15), 0, 0)}}))
    case("beast glides", "slide")(lambda r: dict(root=lambda f: (0, 0, -.5 * f)))
    case("beast hind foot drags", "slide")(lambda r: dict(pose=lambda f: {LEGS[3]: {"t": (0, 0, 2.6 * smooth(f, 8, 18))}}))
    case("beast tail snaps", "jump_turn")(lambda r: dict(pose=lambda f: {"body/tail1/tail2": {"r": (0, 50 if f > 20 else 0, 0)}}))
    case("beast foot sinks", "ground")(lambda r: dict(pose=lambda f: {LEGS[1] + "/shin/foot": {"t": (0, -.95 * smooth(f, 5, 15), 0)}}))
    # What real models are built like: a hand that hangs beside a leg without belonging to it, a chest set into the body, a
    # belly set into the chest, and the skins of a fin that lie over each other.
    built = {"body/right_arm": ((-7.2, 19, -7), (-8.2, 9, -8, -6.2, 20, -6)), "body/right_arm/hand": ((-7.2, 9, -7), (-8.2, 3, -8, -6.2, 9.5, -6)),
             "body/chest": ((0, 16, -4), (-5.5, 11.5, -10.5, 5.5, 21, 0)), "body/chest/crest": ((0, 20, -6), (-2, 19, -9, 2, 23, -3)),
             "body/left_fin": ((5, 20, 6), (4.5, 19.5, 5.5, 9, 20.5, 6.5)),
             "body/left_fin/skin1": ((8, 20, 6), (8, 20, 5, 20, 20.1, 16)), "body/left_fin/skin2": ((8, 20, 6), (8, 20.15, 6, 20, 20.25, 17))}
    real = lambda name, *want: lambda pose: case(name, *want)(lambda r: dict(extra=built, pose=pose))
    real("built beast still")(lambda f: {})
    real("built beast swings its arm")(lambda f: {"body/right_arm": {"r": (60 * sin(f / 6), 0, 0)}, "body/right_arm/hand": {"r": (20 * smooth(f, 3, 9), 0, 0)}})
    real("built beast breathes")(lambda f: {"body/chest": {"r": (4 * sin(f / 6), 0, 0)}, "body/chest/crest": {"r": (10 * sin(f / 5), 0, 0)}})
    real("built beast fans its fin")(lambda f: {"body/left_fin/skin1": {"r": (0, 0, -6 + 6 * sin(f / 6))}, "body/left_fin/skin2": {"r": (0, 14 * sin(f / 7), 0)}})
    real("built beast hand into its leg", "clip")(lambda f: {"body/right_arm": {"r": (0, 0, 25 * smooth(f, 5, 15))}})
    real("built beast loses its hand", "apart")(lambda f: {"body/right_arm/hand": {"t": (-5 * smooth(f, 5, 12), 0, 0)}})
    real("built beast fin into its flank", "clip")(lambda f: {"body/left_fin/skin1": {"r": (0, 0, -165 * smooth(f, 5, 20))}})
    real("built beast arm through its chest", "clip")(lambda f: {"body/right_arm": {"r": (0, -60 * smooth(f, 5, 15), 75 * smooth(f, 5, 15))}})
    # Both parts are in the hand's reach at rest: a tassel on the jaw may not pass for a piece of the hand's own build.
    near = {"body/right_arm": ((-3.5, 19, -16), (-4.5, 12, -17, -2.9, 20, -15)), "body/right_arm/fist": ((-3.7, 12, -18), (-4.7, 9, -20, -2.7, 12, -16)),
            "body/neck/head/jaw/tendril": ((-1.9, 14.5, -18), (-2.4, 9.5, -18.5, -1.4, 14.5, -17.5))}
    case("tendril beast still")(lambda r: dict(extra=near))
    case("tendril beast fist through its tendril", "clip")(lambda r: dict(extra=near, pose=lambda f: {"body/right_arm/fist": {"t": (1.5 * smooth(f, 5, 15), 0, 0)}}))
    case("beast loses a wing tip", "apart")(lambda r: dict(pose=lambda f: {"body/left_wing/tip": {"t": (4 * smooth(f, 5, 15), 0, 0)}}))
    return T


def film(name, rng, k=0, limits="fine"):
    """Film 0 stands at the origin. The others are anywhere, facing anywhere, half of them stored the GeckoLib way, and under
    limits that grow with the body they are of any size."""
    make = {**cases(), **beasts()}[name][0]
    how = make(rng)
    if k:
        how = {"model_space": rng.random() < .5, "scale": rng.uniform(.5, 3) if limits == "checker" else 1.0, **how}
        if "ground" in how:
            how["scale"] = 1.0
        if how.get("beast"):
            how = {"wing_layer": rng.choice(("wing", "body")), **how}  # GeckoLib's own wings are part of the body
        root = how.get("root", lambda f: (0, 0, 0))
        how["root"] = lambda f: tuple(v * how["scale"] for v in root(f))
    return Film(name=f"{name} {k}", place=[rng.uniform(-3000, 3000), rng.randint(-60, 200), rng.uniform(-3000, 3000)] if k else (0, 0, 0),
                yaw=rng.uniform(-180, 180) if k else 0, **how)


def score(count=1, seed=7, only=None):
    """Every kind of fault a film must show and no other: {limits: (right, missed, false alarms, clean films flagged)}"""
    out = {}
    for limits in ("fine", "checker"):
        rng = random.Random(seed)
        hit, miss, false, films, clean, dirty = 0, [], [], 0, 0, 0
        for name, (_m, fine, checker) in {**cases(), **beasts()}.items():
            if only and only not in name:
                continue
            want = fine if limits == "fine" else checker
            for k in range(count):
                got = kinds(measure(film(name, rng, k, limits), rest=k % 4 != 3, limits=limits))  # every fourth without a rest film
                films += 1
                hit += len(got & want)
                miss += [f"{name} {k}: {x}" for x in sorted(want - got)]
                false += [f"{name} {k}: {x}" for x in sorted(got - want)]
                if not want:
                    clean += 1
                    dirty += bool(got)
        out[limits] = {"films": films, "found": hit, "missed": miss, "false": false, "clean": clean, "clean_flagged": dirty}
    return out


class Truth(unittest.TestCase):
    def test_no_miss_no_false_alarm(self):
        for limits, s in score(3).items():
            with self.subTest(limits):
                self.assertEqual(([], []), (s["missed"], s["false"]))

    def test_known_depths(self):
        for d in (0.7, 1.0, 1.5, 2.5):
            for yaw in (0, 33):
                with self.subTest(d=d, yaw=yaw):
                    r = measure(Film(yaw=yaw, pose=lambda f: {"right_arm": {"t": (ramp(d, f), 0, 0)}}))
                    self.assertAlmostEqual(worst(r, "clip"), d, delta=0.02)
                    reach = 5 * cos(radians(30)) + 1.5 * sin(radians(30))
                    r = measure(Film(yaw=yaw, extra=TAIL, pose=lambda f: {"tail": {"r": (0, 30 * smooth(f, 2, 10), 0), "t": (0, 0, -ramp(10 - reach + d, f))}}))
                    self.assertAlmostEqual(worst(r, "clip"), d, delta=0.02)
                    self.assertEqual(r["faults"][0]["frames"], sum(ramp(10 - reach + d, f) > 10 - reach + .5 for f in range(40)))

    def test_known_ground_and_slip(self):
        r = measure(Film(root=lambda f: (0, -1.7 * smooth(f, 8, 12), 0)))
        self.assertAlmostEqual(worst(r, "ground"), 1.7, delta=.02)
        r = measure(Film(frames=61, root=lambda f: (0.1 * f, 0, 0)))  # 2 px a second
        self.assertAlmostEqual(worst(r, "slide"), 2.0, delta=.02)
        r = measure(Film(frames=61, root=lambda f: (0.1 * f, 0, 0)), limits="checker")  # 6 px from landing to lifting
        self.assertAlmostEqual(worst(r, "slide"), 6.0, delta=.02)

    def test_snap_angle_and_frame(self):
        r = measure(Film(yaw=70, pose=lambda f: {"left_arm": {"r": (62 if f >= 17 else 0, 0, 0)}}))
        f = r["faults"]
        self.assertEqual([(x["kind"], x["a"], x["worst_frame"], x["frames"]) for x in f], [("jump_turn", "body:root/left_arm", 17, 1)])
        self.assertAlmostEqual(f[0]["worst"], 62, delta=.05)

    def test_checker_edges(self):
        for a, want in ((39, set()), (41, {"jump_turn"})):
            self.assertEqual(kinds(measure(Film(pose=lambda f: {"right_arm": {"r": (a if f >= 20 else 0, 0, 0)}}), limits="checker")), want)
        # 41 degrees beside a 12 degree step is a stroke
        r = measure(Film(pose=lambda f: {"right_arm": {"r": (0 if f < 20 else 41 if f == 20 else 53, 0, 0)}}), limits="checker")
        self.assertEqual(kinds(r), set())

    def test_limits_grow_with_the_body(self):
        pose = lambda f: {"right_arm": {"t": (ramp(.4, f), 0, 0)}}
        big = Film(scale=3.0, pose=pose)
        self.assertIn("clip", kinds(measure(big)))  # 1.2 real pixels
        self.assertNotIn("clip", kinds(measure(big, limits="checker")))  # 0.4 of its own
        r = measure(Film(scale=3.0, place=(100, 64, -50), pose=lambda f: {"right_arm": {"t": (ramp(1.5, f), 0, 0)}}), limits="checker")
        self.assertAlmostEqual(worst(r, "clip"), 1.5, delta=.02)
        at = next(x["at"] for x in r["faults"] if x["kind"] == "clip")
        self.assertLess(np.abs(np.array(at) - (100, 67, -50)).max(), 3)

    def test_bent_arm_holds_with_its_lower_half(self):
        def off(moved):
            def pose(f):
                bend = -95 * smooth(f, 2, 10)
                hand = np.array((0, -4, 0)) + euler(bend) @ np.array((-1, -4.5, 0)) - np.array((-1, -8.5, 0))
                return {"right_arm": {"bend": bend if f > 2 else None}, "sword": {"r": (bend, 0, 0), "t": tuple(hand + (moved if f > 20 else 0) * np.array((-1.0, 0, 0)))}}
            return [x for x in measure(Film(held=True, pose=pose))["faults"] if x["kind"] == "apart" and x["group"] == "held"]
        self.assertEqual([], off(0))
        self.assertTrue(off(9))

    def test_bent_arm_grips_with_its_lower_half(self):
        def through(along):
            def pose(f):
                bend = -95 * smooth(f, 2, 10)
                hand = np.array((0, -4, 0)) + euler(bend) @ np.array((-1, -4.5, 0)) - np.array((-1, -8.5, 0))
                return {"right_arm": {"bend": bend if f > 2 else None}, "sword": {"r": (bend + along * smooth(f, 15, 8), 0, 0), "t": tuple(hand)}}
            return [x for x in measure(Film(held=True, pose=pose))["faults"] if x["kind"] == "clip" and x["group"] == "body-held" and ms.BENT in x["a"] + x["b"]]
        self.assertEqual([], through(0))
        self.assertTrue(through(90) + through(-90))  # turned to lie along the forearm, it runs through it

    def test_rest_clip_is_listed_apart(self):
        horn = {"horn": ((0, 20, 0), (-1, -1, -5, 1, 1, 1))}  # stands out of the chest
        r = measure(Film(armour=1))  # arm plates 2 px inside the chest plate, all the way down
        self.assertEqual(kinds(r), set())
        pairs = {(x["a"], x["b"]): x["worst"] for x in r["rest_faults"] if x["kind"] == "clip"}
        self.assertAlmostEqual(pairs["armour:root/body", "armour:root/right_arm"], 2, delta=.02)
        # A horn may grow out of the chest, but not slide down through it.
        self.assertEqual(kinds(measure(Film(extra=horn))), set())
        r = measure(Film(extra=horn, pose=lambda f: {"horn": {"t": (0, -7 * smooth(f, 5, 14), 0)}}))
        self.assertEqual(kinds(r), {"clip"})

    def test_hidden_overlap(self):
        inner = {"heart": ((0, 18, 0), (-1, -1, -1, 1, 1, 1)), "lung": ((0, 18, 0), (1.5, -1, -1, 3.5, 1, 1))}
        r = measure(Film(extra=inner, pose=lambda f: {"lung": {"t": (-ramp(1.5, f), 0, 0)}}))
        self.assertEqual(kinds(r), set())
        self.assertEqual({x["kind"] for x in r["faults"]}, {"clip_hidden"})

    def test_second_hand(self):
        """Arms turned in like this also dip 1 px into the chest by the armpits, so only the weapon is looked at."""
        def held(**kw):
            return [x for x in measure(Film(held=True, **kw))["faults"] if x["kind"] == "clip" and x["group"] == "body-held"]
        # The right fist holds a long grip upright before the chest. The left closes round it lower down, 1 px deep.
        self.assertEqual([], held(grip=11, pose=lambda f: {"right_arm": {"r": (100 * smooth(f, 2, 10), -35 * smooth(f, 2, 10), 0)},
                                                           "left_arm": {"r": (70 * smooth(f, 2, 10), 35 * smooth(f, 14, 12), 0)}}))
        # The left fist meets the blade instead, far from the right one.
        r = held(pose=lambda f: {"right_arm": {"r": (40 * smooth(f, 2, 10), -50 * smooth(f, 2, 10), 0)}, "sword": {"r": (20, 0, 0)},
                                 "left_arm": {"r": (125 * smooth(f, 2, 10), 20 * smooth(f, 14, 12), 0)}})
        self.assertEqual(["body:root/left_arm"], [x["a"] for x in r])

    def test_robe(self):
        """Legs deep in a robe are hidden by it. They may swing about inside and below the hem, not out through the front."""
        robe = {"robe": ((0, 24, 0), (-4.5, -20, -3.5, 4.5, .5, 3.5))}
        for a, want in ((5, set()), (35, {"clip"})):
            r = measure(Film(extra=robe, pose=lambda f: {"left_leg": {"r": (a * smooth(f, 5, 12), 0, 0)}, "right_leg": {"r": (-a * smooth(f, 5, 12), 0, 0)}}, state=lambda f: "limp"))
            self.assertEqual(kinds(r), want)
            self.assertFalse([x for x in r["rest_faults"] if x["kind"] == "clip"])
        # 35 degrees: the shin's front corner at the hem, 8 px below the hip. Worked out by hand: 8 tan 35 + 2 / cos 35 - 3.5.
        self.assertAlmostEqual(worst(r, "clip"), 8 * np.tan(radians(35)) + 2 / cos(radians(35)) - 3.5, delta=.02)

    def test_second_skin_and_late_textures(self):
        film = Film(extra={"body/jacket": ((0, 24, 0), (-4.25, -12.25, -2.25, 4.25, .25, 2.25))})
        lines = list(film.lines())
        for line in lines[6:9]:
            for c in line["cubes"]:
                c["k"] = "another skin"
        film.lines = lambda: iter(lines)
        r = measure(film)
        self.assertEqual((r["faults"], r["rest_faults"]), ([], []))

    def test_other_files_beside_a_film(self):
        with tempfile.TemporaryDirectory() as d:
            ms.use_limits()
            p = Film(name="a", state=lambda f: "staggering" if f < 9 else "standing").write(d)
            Path(d, "a.shover.jsonl.gz").write_bytes(p.read_bytes())
            Path(d, "a.views.jsonl.gz").write_bytes(gzip.compress(b'{"f":0,"view":"film"}\n'))
            Path(d, "a.stills.jsonl.gz").write_bytes(gzip.compress(b'{"view":"film","body":{"f":0}}\n'))
            r = ms.measure_dir(d)
        self.assertEqual((sorted(c["case"] for c in r["cases"]), r["errors"], r["summary"]["shoves"]["total"]), (["a", "a.shover"], [], 1))

    def test_sheared_and_random_boxes(self):
        rng = np.random.default_rng(3)
        n = 300
        M = np.concatenate([np.linalg.qr(rng.normal(size=(2 * n, 3, 3)))[0] * rng.uniform(.5, 2, (2 * n, 1, 3)), rng.uniform(-.25, .25, (2 * n, 3, 1))], 2)
        M[::3, :, :3] = np.array([[1, .4, 0], [0, 1, 0], [0, 0, 1]]) @ M[::3, :, :3]
        lo = rng.uniform(-.4, 0, (2 * n, 3))
        B = np.stack([lo, lo + rng.uniform(.05, .5, (2 * n, 3))], 1)
        d = ms.sat(*ms.boxes(M[:n], B[:n]), *ms.boxes(M[n:], B[n:]))
        # No direction may do better than the answer, and some direction must come close to it.
        u = rng.normal(size=(40000, 3))
        u /= np.linalg.norm(u, axis=1, keepdims=True)
        a, b = ms.corners(M[:n], B[:n]), ms.corners(M[n:], B[n:])
        for i in range(n):
            x, y = a[i] @ u.T, b[i] @ u.T
            best = np.minimum(x.max(0) - y.min(0), y.max(0) - x.min(0)).min() * 16
            if d[i] <= 0:  # apart: some direction must show it
                self.assertLess(best, .1)
                continue
            self.assertGreaterEqual(best, d[i] - 1e-6)
            self.assertLess(best - d[i], .25)
        p = ms.overlap(M[:n], B[:n], M[n:], B[n:])
        self.assertTrue((np.isfinite(p).any((1, 2)) == (d > 0)).all())

    def test_far_from_home(self):
        r = measure(Film(place=(1e6, 64, -1e6), pose=lambda f: {"right_arm": {"t": (ramp(1.5, f), 0, 0)}}))
        self.assertAlmostEqual(worst(r, "clip"), 1.5, delta=.03)

    def test_steps_and_walls(self):
        steps = [[-40, -1, -40, 40, 0, 40], [0, 0, -40, 40, .5, 40]]
        pose = lambda f: {"left_leg": {"t": (2.5, 8, 0)}}
        self.assertEqual(kinds(measure(Film(ground=steps, root=lambda f: (-.5, 0, 0), pose=pose), rest=False)) & {"ground", "slide", "float"}, set())
        wall = [[-40, -1, -40, 40, 0, 40], [-40, 0, -40, 40, 3, -4 / 16]]
        r = measure(Film(ground=wall, pose=lambda f: {"right_arm": {"r": (20 * smooth(f, 5, 20), 0, 0)}}))
        self.assertGreater(worst(r, "ground"), .5)
        self.assertLess(worst(r, "ground"), 4)

    def test_shoves(self):
        def go(*spans, limits="fine"):
            st = [s for s, n in spans for _ in range(n)]
            return measure(Film(frames=len(st), state=st.__getitem__), limits=limits)["shove"]["result"]
        for limits in ("fine", "checker"):
            self.assertEqual(go(("standing", 5), ("staggering", 20), ("standing", 45), limits=limits), "stood")
            self.assertEqual(go(("standing", 5), ("staggering", 9), ("limp", 30), limits=limits), "fell")
            self.assertEqual(go(("staggering", 9), ("down", 30), ("rising", 20), ("standing", 50), limits=limits), "fell and got up")
            self.assertEqual(go(("standing", 5), ("staggering", 9), limits=limits), "film ended too soon")
        self.assertEqual(go(("staggering", 70), ("standing", 50), limits="checker"), "not up in time")
        self.assertEqual(go(("staggering", 20), ("standing", 20), limits="checker"), "film ended too soon")
        self.assertIsNone(measure(Film())["shove"])

    def test_the_games_own_poses(self):
        """Poses copied from the game's player model. Written after the rest, judged by hand."""
        swing = lambda f: 60 * sin(.9 * f)
        run = lambda f: {"right_leg": {"r": (swing(f), 0, 0)}, "left_leg": {"r": (-swing(f), 0, 0)}, "right_arm": {"r": (-swing(f), 0, 0)}, "left_arm": {"r": (swing(f), 0, 0)}}

        def crouch(f):
            k = smooth(f, 8, 5)
            arm = {"r": (-23 * k, 0, 0), "t": (0, -3.2 * k, 0)}
            return {"body": {"r": (-28.6 * k, 0, 0), "t": (0, -3.2 * k, 0)}, "head": {"t": (0, -4.2 * k, 0)}, "right_arm": arm, "left_arm": arm,
                    "right_leg": {"t": (0, -.2 * k, 4 * k)}, "left_leg": {"t": (0, -.2 * k, 4 * k)}, "cape": {"r": (-28.6 * k, 0, 0), "t": (0, -3.2 * k, 0)}}
        for limits in ("fine", "checker"):
            for armour in (0, 1):
                with self.subTest(limits, armour=armour):
                    self.assertEqual(kinds(measure(Film(pose=run, armour=armour, root=lambda f: (0, 0, -4 * f)), limits=limits)), set())
                    # The game really does slide both feet back 4 px as a player crouches.
                    r = measure(Film(pose=crouch, armour=armour, cape=True), limits=limits)
                    self.assertEqual(kinds(r), {"slide"})
                    self.assertAlmostEqual(worst(r, "slide"), 4, delta=.05)

    def test_cube_missing_for_some_frames(self):
        r = measure(Film(held=True, drop=lambda f, b: b == "right_arm" and 10 < f < 14))
        self.assertEqual(kinds(r), {"undrawn"})
        self.assertIn("frames 11 to 13", " ".join(r["notes"]))

    def test_folded_arms_swapped_for_loose_ones(self):
        """As an illager does when it fights."""
        folded = {"arms": ((0, 21, -1), (-8, -4, -2, 8, 0, 2))}
        loose = lambda f: 10 < f < 20
        r = measure(Film(extra=folded, drop=lambda f, b: loose(f) if b == "arms" else not loose(f) if "_arm" in b else False), rest=False)
        self.assertNotIn("undrawn", kinds(r))

    def test_hang_by_the_games_word(self):
        up = lambda f: {b: {"t": (0, 6, 0)} for b in PLAYER}
        rising = Film(pose=up, root=lambda f: (0, 3, 0))
        self.assertEqual(kinds(measure(rising)), set())  # a little off the floor: taken for a leap
        rising.on_ground = lambda f: True
        self.assertEqual(kinds(measure(rising)), {"hang"})
        # The server has it landed from frame 10, the drawn body comes down with the drawn entity until frame 14.
        fall = lambda f: (0, 30 - 30 * min(max(f - 4, 0), 10) / 10, 0)
        self.assertNotIn("hang", kinds(measure(Film(root=fall, on_ground=lambda f: f >= 10))))
        late = Film(pose=lambda f: {b: {"t": (0, 9 * (1 - smooth(f, 18, 8)), 0)} for b in PLAYER}, root=fall, on_ground=lambda f: f >= 10)
        r = [x for x in measure(late)["faults"] if x["kind"] == "hang"]
        self.assertEqual([x["first"] for x in r], [14])
        low = Film(pose=up, on_ground=lambda f: False)
        self.assertNotIn("hang", kinds(measure(low)))

    def test_standing_on_a_stairs_edge(self):
        """One foot on the step, the other and the middle of the body past its edge."""
        step = FLOOR + [[-2, 0, -2, -.1, .5, 2]]
        for flag in (None, lambda f: True):
            still = Film(ground=step, root=lambda f: (0, 8, 0), on_ground=flag)
            self.assertNotIn("hang", kinds(measure(still)))
            up = Film(ground=step, root=lambda f: (0, 8, 0), on_ground=flag, pose=lambda f: {b: {"t": (0, 6, 0)} for b in PLAYER})
            self.assertIn("hang", kinds(measure(up)))

    def test_footprint_is_the_bodys_own(self):
        up = lambda px: lambda f: {b: {"t": (0, px * ramp(1, f), 0)} for b in PLAYER}
        for width in (1.4, None):  # None: no width in the dump, so the drawn feet tell it
            # a beast whose middle is half a block past the edge of a ledge, two feet still on it
            ledge = [[-4, -1, .5, 4, 0, 4], [-4, -3, -4, 4, -2, 4]]
            stands = Film(beast=True, width=width, ground=ledge, on_ground=lambda f: True)
            r = measure(stands)
            self.assertNotIn("hang", kinds(r), width)
            self.assertEqual(any("drawn feet" in n for n in r["notes"]), width is None)
            lifted = Film(beast=True, width=width, ground=ledge, on_ground=lambda f: True, pose=lambda f: {"body": {"t": (0, ramp(12, f), 0)}})
            self.assertIn("hang", kinds(measure(lifted)), width)
        for width in (.36, None):
            # a small body beside a half block it does not touch: that is not its floor
            step = FLOOR + [[.24, 0, -2, 2, .5, 2]]
            small = dict(scale=.6, width=width, ground=step, on_ground=lambda f: True)
            self.assertIn("hang", kinds(measure(Film(pose=up(10), **small))), width)
            self.assertNotIn("hang", kinds(measure(Film(**small))), width)

    def test_frames_are_counted_once_for_each_kind(self):
        both = lambda f: {"right_arm": {"t": (ramp(3, f), 0, 0)}, "left_arm": {"t": (-ramp(3, f), 0, 0)}}
        with tempfile.TemporaryDirectory() as d, tempfile.TemporaryDirectory() as e:
            ms.use_limits("checker")
            Film(name="a", pose=both).write(d)
            Film(name="a").write(e)
            Film(name="a.shover", pose=both).write(d)
            a, b = ms.measure_dir(d), ms.measure_dir(e)
        one = next(c for c in a["cases"] if c["case"] == "a")
        clips = [r for r in one["faults"] if r["kind"] == "clip"]
        want = len(set().union(*(r["at_frames"] for r in clips)))
        by = a["summary"]["by_kind"]
        self.assertGreater(len(clips), 1)
        self.assertEqual(by["body"]["total"]["clip"], {"frames": want, "cases": 1})
        self.assertEqual(by["body"]["each"]["a"]["clip"], want)
        self.assertEqual(by["shover"]["each"]["a.shover"]["clip"], want)
        c = ms.compare(a, b)
        self.assertEqual(c["new"]["by_kind"]["body"]["each"], {})
        self.assertIn(f"clip {want} > 0", ms.compare_table(c))
        del a["summary"]["by_kind"]  # as saved before this count was there
        self.assertIn("Frames with a fault, the shover", ms.table(a))

    def test_what_hovers_at_rest_may_hover(self):
        up = lambda f: {b: {"t": (0, 9, 0)} for b in PLAYER}
        ms.use_limits("fine")
        with tempfile.TemporaryDirectory() as d:
            rest = ms.Case(Film(name="rest", move="rest", frames=2, pose=up).write(d))
            r = ms.measure_case(ms.Case(Film(pose=up).write(d)), rest)
        self.assertNotIn("hang", kinds(r))

    def test_clean_count_with_the_rest_list(self):
        row = {"kind": "clip", "group": "body > body", "a": "a", "b": "b", "worst": 1.0}
        c = lambda n, moving, rest: {"case": n, "faults": moving, "rest_faults": rest, "shove": None, "notes": [], "rest": "x"}
        hidden = {**row, "kind": "clip_hidden"}
        cs = [c("1", [], []), c("2", [], [row]), c("3", [{**row, "frames": 1}], []), c("4", [], [hidden])]
        s = ms.summarise(cs)
        self.assertEqual((s["clean_cases"], s["clean_with_rest"]), (3, 2))
        rep = {"cases": cs, "errors": [], "thresholds": {}, "summary": s}
        text = ms.compare_table(ms.compare(rep, {**rep, "cases": cs[:2] + [{**cs[2], "faults": []}] + cs[3:]}))
        self.assertIn("in motion:       3 before, 4 after", text)
        self.assertIn("rest included:  2 before, 3 after", text)

    def test_speed(self):
        rng = np.random.default_rng(1)
        many = {f"part{i}": (tuple(rng.uniform((-10, 2, -10), (10, 30, 10))), (-1.5, -2, -1, 1.5, 2, 1)) for i in range(144)}
        f = Film(frames=200, extra=many, pose=lambda f: {b: {"r": (20 * sin(f / 9 + i), 0, 0)} for i, b in enumerate(many)})
        with tempfile.TemporaryDirectory() as d:
            p = f.write(d)
            ms.use_limits()
            t = time.perf_counter()
            r = ms.measure_case(ms.Case(p))
            t = time.perf_counter() - t
        print(f"\n200 frames, {r['cubes']} tangled cubes, {len(r['faults'])} faults: {t:.1f} s", file=sys.stderr)
        self.assertEqual(r["cubes"], 150)
        self.assertLess(t, 30)


class Commands(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.d = Path(self.tmp.name)
        for n in ("old", "new"):
            (self.d / n).mkdir()
            Film(name="rest", move="rest", frames=3).write(self.d / n)
        push = lambda d: lambda f: {"right_arm": {"t": (ramp(d, f), 0, 0)}}
        Film(name="a", pose=push(2)).write(self.d / "old")
        Film(name="a").write(self.d / "new")
        Film(name="b").write(self.d / "old")
        Film(name="b", pose=push(1.5)).write(self.d / "new")

    def run_it(self, *a):
        import contextlib
        import io
        out = io.StringIO()
        with contextlib.redirect_stdout(out), contextlib.redirect_stderr(out):
            code = ms.main([str(x) for x in a])
        return code, out.getvalue()

    def test_compare(self):
        code, text = self.run_it("--compare", self.d / "old", self.d / "new", "--out", self.d / "c.json")
        self.assertEqual(code, 0, text)
        c = json.loads((self.d / "c.json").read_text())
        self.assertEqual(([x["case"] for x in c["fixed"]], [x["case"] for x in c["new_faults"]]), (["a"], ["b"]))
        self.assertIn("1 faults gone, 1 new or worse", text)

    def test_gate(self):
        base = self.d / "base.json"
        self.assertEqual(self.run_it(self.d / "old", "--save-baseline", base)[0], 0)
        self.assertEqual(self.run_it(self.d / "old", "--gate", base)[0], 0)
        code, text = self.run_it(self.d / "new", "--gate", base)
        self.assertEqual(code, 1, text)
        self.assertIn("b: clip", text)
        self.assertEqual(self.run_it(self.d / "old", "--gate", base, "--limits", "checker")[0], 2)
        (self.d / "old" / "b.jsonl.gz").unlink()
        code, text = self.run_it(self.d / "old", "--gate", base)
        self.assertEqual(code, 1, text)
        self.assertIn("not filmed", text)

    def test_spinning_limp_body(self):
        turned = lambda far: Film(beast=True, state=lambda f: "limp", frames=60, pose=lambda f: {"body": {"r": (0, far(f), 0)}})
        self.assertIn("spin", kinds(measure(turned(lambda f: 5 * f))))
        self.assertNotIn("spin", kinds(measure(turned(lambda f: 70 * smooth(f, 5, 20)))), "it swings to rest")
        self.assertNotIn("spin", kinds(measure(Film(beast=True, frames=60, pose=lambda f: {"body": {"r": (0, 5 * f, 0)}}))), "it stands and turns")

    def test_carried_foot(self):
        leg = "body/hind_left_leg"
        held = Film(beast=True, pose=lambda f: {leg: {"t": (0, 2.8, 3 * smooth(f, 8, 18))}})
        self.assertNotIn("slide", kinds(measure(held, rest=False)))
        self.assertIn("slide", kinds(measure(Film(beast=True, pose=lambda f: {leg: {"t": (0, 0, 3 * smooth(f, 8, 18))}}), rest=False)))

    def test_bad_input(self):
        empty = self.d / "empty"
        empty.mkdir()
        self.assertEqual(self.run_it(empty)[0], 2)
        p = self.d / "new" / "b.jsonl.gz"
        p.write_bytes(p.read_bytes()[:400])
        code, text = self.run_it(self.d / "new")
        self.assertEqual(code, 2, text)
        self.assertIn("COULD NOT MEASURE", text)
        self.assertEqual(self.run_it(self.d / "old", "--set", "nonsense=1")[0], 2)


if __name__ == "__main__":
    if "--count" in sys.argv:
        i = sys.argv.index("--count")
        for limits, s in score(int(sys.argv[i + 1]), 11, *sys.argv[i + 2:i + 3]).items():
            print(f"{limits}: {s['films']} films, {s['found']} faults found, {len(s['missed'])} missed, {len(s['false'])} false alarms, "
                  f"{s['clean_flagged']} of {s['clean']} clean films flagged")
            for x in s["missed"][:15]:
                print("  missed", x)
            for x in s["false"][:15]:
                print("  false ", x)
    else:
        unittest.main()

"""Makes the eighteen beasts of the Far Shore (com.jaymospowers.power.zfighter.farshore.life): each one's GeckoLib model, animations, skin and
glow, its spawn egg and what it leaves behind. Everything here is ours: shapes, skins and movements are all written below.
Run from the repository root:

    python3 -I tools/gen_shore_beasts.py            (writes the files)
    python3 -I tools/gen_shore_beasts.py look out.png [name[:animation[:time]] ...]   (draws them, to look at)

Boxes are x, y, z, width, height, depth in sixteenths of a block; the front is -z. A bone turns round its pivot in degrees.
"""
import json
import math
import os
import random
import sys

sys.dont_write_bytecode = True
HERE = os.path.dirname(os.path.abspath(__file__))
os.chdir(os.path.dirname(HERE))
sys.path.insert(0, HERE)

from PIL import Image  # noqa: E402

NS = "jaymospowers"
ASSETS = "src/main/resources/assets/" + NS
DATA = "src/main/resources/data/" + NS


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(obj, f, indent=2, ensure_ascii=False)
        f.write("\n")


def ramp(text):
    return [tuple(int(c[i:i + 2], 16) for i in (0, 2, 4)) for c in text.split()]


# ---------------------------------------------------------------- what they're covered in: five shades, dark to light, and how it's laid
SKINS = {
    "dusk": (ramp("2A2036 3E2E4A 54405C 6C5268 866678"), "fur"),
    "dusk_belly": (ramp("6A4038 8A5642 AC7250 C89262 E2B47C"), "fur"),
    "amber": (ramp("B4641E D88A2C F2AE44 FFD070 FFE9A6"), "glow"),
    "slag": (ramp("1E1614 30231E 46342C 5C463A 74594A"), "plate"),
    "ember": (ramp("B8340E E0560E FF8420 FFB448 FFE08C"), "glow"),
    "pale": (ramp("8E94A4 AEB4C2 CCD0DA E4E8EE F8FAFC"), "fur"),
    "gum": (ramp("5A2430 7C3440 9E4A52 C06A6C DC9490"), "smooth"),
    "tooth": (ramp("A09878 BEB694 D8D2B4 ECE8D0 FAF8EA"), "smooth"),
    "shell": (ramp("28382E 3A4E3C 4E664A 66805A 82986E"), "plate"),
    "moss": (ramp("24401C 345826 487434 60904A 7CAA5E"), "fur"),
    "reptile": (ramp("243A3C 34504E 486A62 60867A 7EA494"), "scale"),
    "bark": (ramp("2E2218 443222 5C452F 74593E 8C6F50"), "bark"),
    "leaf": (ramp("1E3E1A 2C5624 3E7030 548A40 70A656"), "leaf"),
    "abyss": (ramp("0C141E 14202C 1E2E3C 2C4050 3E5668"), "scale"),
    "lamp": (ramp("C07820 E8A430 FFCC58 FFE48C FFF6CC"), "glow"),
    "iron": (ramp("26262A 38383E 4E4E56 666670 82828C"), "plate"),
    "silver": (ramp("5A7080 7C94A4 A0B8C4 C6D8DE EAF4F6"), "scale"),
    "fin": (ramp("3E6472 588494 78A6B2 A0C8CE CCE6E6"), "fin"),
    "goat": (ramp("5C5848 7A7460 989078 B8B094 D6D0B6"), "fur"),
    "rustgoat": (ramp("5A2E1E 7A402A 9A5638 BA7250 D89672"), "fur"),
    "horn": (ramp("382E28 52443A 6E5E50 8E7C6A B0A08A"), "ring"),
    "sky": (ramp("2E3448 424A64 5A6684 7886A4 9CAAC4"), "smooth"),
    "skybelly": (ramp("8A8C9C A6A8B6 C0C2CE D8DAE2 EEF0F4"), "smooth"),
    "mole": (ramp("261C1C 382A28 4C3A36 624C46 7A6058"), "fur"),
    "hand": (ramp("7A4A44 9A625A BA7E72 D49C8E EABCAC"), "smooth"),
    "glass": (ramp("6CB4BC 94D0D4 B8E4E4 D8F4F2 FFFFFF"), "glass"),
    "core": (ramp("14323A 1E4850 2E646C 44848A 62A6A8"), "scale"),
    "charge": (ramp("50C0D8 80DCEC A8F0F8 D0FAFE FFFFFF"), "glow"),
    "chalk": (ramp("8A8478 A8A294 C4BEB0 DEDACE F4F2EA"), "smooth"),
    "shag": (ramp("3A241C 523428 6C4636 885C48 A6765E"), "shag"),
    "bone": (ramp("8A7E62 AA9E7E C8BC9A E0D6B8 F4EED8"), "ring"),
    "tick": (ramp("2E1216 46191E 62242A 803438 A04C4C"), "plate"),
    "membrane": (ramp("A89C98 C4BAB4 DCD4CE EEE8E4 FCFAF8"), "jelly"),
    "nucleus": (ramp("6A2A3A 8E3C4C B25262 D07482 EA9CA4"), "smooth"),
    "brass": (ramp("4A3014 6E4A1E 94682C BA8A40 DEB468"), "plate"),
    "soot": (ramp("161416 221E20 302A2C 40383A 524A4A"), "plate"),
    "crate": (ramp("3E2C1A 5A4026 765634 947048 B28C5E"), "bark"),
    "furnace": (ramp("B03A0A E0640E FF9428 FFC25C FFEAA8"), "glow"),
}
GLOWS = {name for name, (_, how) in SKINS.items() if how == "glow"}


class Beast:
    def __init__(self, name, title, size, egg, scale=1.0):
        self.name, self.title, self.size, self.egg, self.scale = name, title, size, egg, scale
        self.bones, self.anims = {}, {}

    def bone(self, name, parent, pivot, *cubes, rot=(0, 0, 0)):
        self.bones[name] = dict(parent=parent, pivot=pivot, rot=rot, cubes=[(c[:6], c[6], c[7] if len(c) > 7 else 0) for c in cubes])
        return self

    def both(self, name, parent, pivot, *cubes, rot=(0, 0, 0)):
        """A bone and its mirror: {@code name}_l (x over 0) and {@code name}_r. A parent that ends in _ takes the side's own."""
        for side, s in (("l", 1), ("r", -1)):
            up = parent + side if parent and parent.endswith("_") else parent
            own = [((c[0] if s > 0 else -c[0] - c[3]),) + tuple(c[1:]) for c in cubes]
            self.bone(name + "_" + side, up, (pivot[0] * s, pivot[1], pivot[2]), *own, rot=(rot[0], rot[1] * s, rot[2] * s))
        return self

    def anim(self, name, length, loop, steps, **bones):
        """{@code bones}: bone → (rot(t), pos(t)) with t from 0 to 1, either None."""
        self.anims[name] = (length, loop, steps, bones)
        return self


def wave(size, turn=0.0, times=1):
    return lambda t: size * math.sin(2 * math.pi * (t * times + turn))


def rx(f):
    return (lambda t: (f(t), 0, 0), None)


def ry(f):
    return (lambda t: (0, f(t), 0), None)


def rz(f):
    return (lambda t: (0, 0, f(t)), None)


def keys(*points):
    """Straight lines between (t, value)s."""
    def at(t):
        for (a, u), (b, v) in zip(points, points[1:]):
            if t <= b:
                return u + (v - u) * (0 if b == a else max(0.0, (t - a) / (b - a)))
        return points[-1][1]
    return at


BEASTS = []


def beast(*args, **kw):
    b = Beast(*args, **kw)
    BEASTS.append(b)
    return b


def legs(b, front, back, x, hip, mat, wide=4, foot=None, knee=None, deep=None):
    """Four legs with knees: their hips {@code hip} high, at z {@code front} and {@code back}."""
    knee = hip * 0.5 if knee is None else knee
    deep = wide if deep is None else deep
    for key, z in (("fore", front), ("hind", back)):
        b.both(key, "body", (x, hip, z), (x - wide / 2, knee, z - deep / 2, wide, hip - knee + 1, deep, mat))
        b.both(key + "_shin", key + "_", (x, knee, z), (x - wide / 2 + 0.5, 0, z - deep / 2 + 0.5, wide - 1, knee, deep - 1, foot or mat))
    return b


def walks(b, swing=26, length=1.0, knee=18):
    """A walk: each shin is bent up while its leg swings forward (the thigh's turn falling), and straight while the foot goes back."""
    b.anim("walk", length, True, 8, fore_l=rx(wave(swing)), fore_r=rx(wave(swing, 0.5)), hind_l=rx(wave(swing, 0.5)), hind_r=rx(wave(swing)),
           fore_shin_l=rx(lambda t: -knee * max(0.0, -math.cos(2 * math.pi * t))), fore_shin_r=rx(lambda t: -knee * max(0.0, math.cos(2 * math.pi * t))),
           hind_shin_l=rx(lambda t: knee * max(0.0, math.cos(2 * math.pi * t))), hind_shin_r=rx(lambda t: knee * max(0.0, -math.cos(2 * math.pi * t))),
           body=(None, lambda t: (0, 0.6 * abs(math.sin(2 * math.pi * t)), 0)))
    return b


# ================================================================ Halfday
b = beast("duskstrider", "Duskstrider", (1.3, 2.9), ("5A4662", "F2AE44"))
b.bone("body", None, (0, 32, 0), (-6, 27, -11, 12, 11, 22, "dusk"), (-5, 25.5, -9, 10, 2, 18, "dusk_belly"), (-3, 38, -8, 6, 2, 15, "dusk"))
b.bone("neck", "body", (0, 35, -10), (-3, 33, -15, 6, 17, 6, "dusk"), (-1, 36, -9, 2, 15, 2, "dusk_belly"), rot=(18, 0, 0))
b.bone("head", "neck", (0, 49, -12), (-3.5, 47, -19, 7, 7, 9, "dusk"), (-2, 47, -24, 4, 4, 5, "dusk_belly"), (3.1, 50, -16, 1, 2, 2, "amber"), (-4.1, 50, -16, 1, 2, 2, "amber"), rot=(-14, 0, 0))
b.both("ear", "head", (2.5, 54, -12), (2, 53, -13, 2, 9, 1, "dusk_belly"), rot=(18, 0, 16))
b.bone("tail", "body", (0, 36, 11), (-1, 24, 10.5, 2, 12, 2, "dusk"), (-1.5, 18, 10, 3, 6, 3, "dusk_belly"), rot=(12, 0, 0))
legs(b, -8, 8.5, 4, 28, "dusk", wide=4, foot="dusk_belly", knee=14)
b.anim("idle", 4.0, True, 8, neck=rx(wave(3)), head=ry(wave(8, 0.1)), tail=rz(wave(8)), ear_l=rz(lambda t: 14 * max(0, math.sin(t * 25)) if t < 0.2 else 0))
walks(b, 24, 1.1, 26)
b.anims["walk"][3].update(neck=rx(wave(4, 0.25, 2)), tail=rz(wave(12)))
b.anim("attack", 0.7, False, 6, neck=rx(keys((0, 0), (0.3, -20), (0.55, 40), (1, 0))))

b = beast("sunback", "Sunback", (1.7, 1.0), ("30231E", "FF8420"))
b.bone("body", None, (0, 8, 0), (-10, 4, -13, 20, 8, 27, "slag"), (-8, 6, -14, 16, 7, 29, "ember"))
b.bone("plate_1", "body", (0, 13, -12), (-12, 9, -15, 24, 6, 10, "slag"), rot=(-6, 0, 0))
b.bone("plate_2", "body", (0, 14, -4), (-12.5, 10, -5.5, 25, 6, 10, "slag"))
b.bone("plate_3", "body", (0, 13, 5), (-11.5, 9, 4, 23, 6, 11, "slag"), rot=(6, 0, 0))
b.bone("head", "body", (0, 7, -14), (-5, 4, -19, 10, 6, 6, "slag"), (3, 7, -19.4, 2, 1, 1, "ember"), (-5, 7, -19.4, 2, 1, 1, "ember"))
b.both("jaw", "head", (3, 5, -19), (2, 4, -23, 2, 2, 5, "tooth"), rot=(0, 14, 0))
for i, z in enumerate((-9, 0, 9)):
    b.both("leg%d" % i, "body", (9, 6, z), (9, 5, z - 1.5, 7, 3, 3, "slag"), (14, 0, z - 1, 2, 6, 2, "slag"), rot=(0, (12, 0, -12)[i], 0))
b.anim("idle", 3.0, True, 6, plate_1=rx(wave(2)), plate_2=(None, lambda t: (0, 0.4 * math.sin(2 * math.pi * t), 0)), jaw_l=ry(wave(8, 0, 2)), jaw_r=ry(wave(-8, 0, 2)))
b.anim("walk", 0.8, True, 8, **{"leg%d_%s" % (i, s): (lambda t, p=(i + (s == "l")) * 0.5, k=(1 if s == "l" else -1): (0, 20 * math.sin(2 * math.pi * (t + p)), k * 12 * max(0, -k * math.cos(2 * math.pi * (t + p)))), None)
                                for i in range(3) for s in "lr"})
shut = {"body": (None, lambda t: (0, -4 * min(1, t * 3), 0)), "plate_1": (lambda t: (10 * min(1, t * 3), 0, 0), lambda t: (0, -2 * min(1, t * 3), -3 * min(1, t * 3))),
        "plate_3": (lambda t: (-10 * min(1, t * 3), 0, 0), lambda t: (0, -2 * min(1, t * 3), 2 * min(1, t * 3))), "head": (None, lambda t: (0, 0, 6 * min(1, t * 3)))}
b.anim("special", 0.6, "hold_on_last_frame", 6, **shut)
b.anim("attack", 0.6, False, 6, head=(None, lambda t: (0, 0, -5 * math.sin(math.pi * t))), jaw_l=ry(lambda t: 34 * math.sin(math.pi * t)), jaw_r=ry(lambda t: -34 * math.sin(math.pi * t)))

b = beast("palehound", "Palehound", (0.9, 1.25), ("E4E8EE", "9E4A52"))
b.bone("body", None, (0, 14, 0), (-4, 12, -10, 8, 9, 10, "pale"), (-3, 13, 0, 6, 6, 10, "pale"), (-0.5, 21, -9, 1, 2, 16, "pale"))
b.bone("neck", "body", (0, 19, -9), (-2.5, 16, -14, 5, 6, 6, "pale"))
b.bone("head", "neck", (0, 20, -13), (-3.5, 18, -20, 7, 6, 8, "pale"), (-2, 19, -26, 4, 3, 6, "pale"), (-1, 21, -26.4, 2, 1, 1, "gum"))
b.bone("jaw", "head", (0, 18.5, -18), (-1.5, 17, -25, 3, 2, 8, "gum"), (-1.5, 18.6, -25, 3, 1, 6, "tooth"), rot=(6, 0, 0))
b.both("ear", "head", (2.5, 23, -14), (2, 22, -14.5, 1, 10, 7, "gum"), rot=(-14, -24, 22))
b.bone("tail", "body", (0, 18, 10), (-1, 17, 9, 2, 2, 12, "pale"), rot=(-24, 0, 0))
legs(b, -7, 8, 2.8, 13, "pale", wide=3, knee=6)
b.anim("idle", 3.0, True, 8, ear_l=ry(wave(18, 0, 2)), ear_r=ry(wave(-18, 0.2, 2)), head=ry(wave(14)), tail=ry(wave(10)))
walks(b, 38, 0.6, 26)
b.anims["walk"][3].update(neck=rx(wave(5, 0, 2)))
b.anim("special", 1.2, False, 8, neck=rx(keys((0, 0), (0.25, -46), (0.8, -46), (1, 0))), jaw=rx(keys((0, 0), (0.25, 26), (0.8, 26), (1, 0))))
b.anim("attack", 0.5, False, 6, neck=rx(keys((0, 0), (0.3, -18), (0.6, 22), (1, 0))), jaw=rx(keys((0, 0), (0.35, 40), (0.6, 0), (1, 0))))

# ================================================================ Fathom
b = beast("raftback", "Raftback", (11.0, 3.4), ("4E664A", "60904A"), scale=2.0)
b.bone("body", None, (0, 8, 0), (-40, 4, -44, 80, 10, 88, "shell"), (-34, 14, -38, 68, 6, 76, "shell"), (-30, 19.5, -33, 60, 6, 66, "moss"), (-30, 1, -34, 60, 4, 68, "reptile"))
b.bone("tree_1", "body", (-12, 25, 10), (-14, 25, 8, 4, 18, 4, "bark"), (-22, 40, 0, 20, 9, 20, "leaf"), (-18, 48, 4, 12, 6, 12, "leaf"))
b.bone("tree_2", "body", (14, 25, -12), (12.5, 25, -13.5, 3, 13, 3, "bark"), (6, 36, -20, 16, 7, 16, "leaf"), (10, 42, -16, 8, 5, 8, "leaf"))
b.bone("rocks", "body", (0, 25, 0), (10, 24, 14, 10, 5, 8, "shell"), (-22, 24, -24, 8, 4, 7, "shell"))
b.bone("neck", "body", (0, 9, -42), (-9, 3, -58, 18, 12, 18, "reptile"))
b.bone("head", "neck", (0, 10, -56), (-10, 3, -76, 20, 14, 22, "reptile"), (9.4, 10, -70, 1, 4, 4, "amber"), (-10.4, 10, -70, 1, 4, 4, "amber"), (-8, 2, -78, 16, 5, 6, "horn"))
b.both("flipper", "body", (38, 7, -26), (36, 5, -34, 38, 4, 16, "reptile"), rot=(0, 22, -6))
b.both("paddle", "body", (34, 7, 32), (32, 5, 26, 22, 4, 14, "reptile"), rot=(0, -24, -4))
b.bone("tail", "body", (0, 7, 42), (-5, 4, 42, 10, 5, 18, "reptile"))
b.anim("idle", 6.0, True, 8, flipper_l=rz(wave(7)), flipper_r=rz(wave(-7)), paddle_l=rz(wave(5, 0.3)), paddle_r=rz(wave(-5, 0.3)), neck=rx(wave(3)), head=ry(wave(8)), tail=ry(wave(6)))
b.anim("walk", 4.0, True, 8, flipper_l=(lambda t: (0, 18 * math.sin(2 * math.pi * t), 14 * math.cos(2 * math.pi * t)), None), flipper_r=(lambda t: (0, -18 * math.sin(2 * math.pi * t), -14 * math.cos(2 * math.pi * t)), None),
       paddle_l=rz(wave(8, 0.3)), paddle_r=rz(wave(-8, 0.3)), neck=rx(wave(4)), tail=ry(wave(8)))

b = beast("lampjaw", "Lampjaw", (1.2, 1.1), ("14202C", "FFCC58"))
b.bone("body", None, (0, 9, 0), (-7, 4, -6, 14, 13, 14, "abyss"), (-5, 6, 8, 10, 9, 7, "abyss"), (-0.5, 17, -4, 1, 5, 12, "fin"), (6.4, 12, -4, 1, 2, 2, "charge"), (-7.4, 12, -4, 1, 2, 2, "charge"))
b.bone("jaw", "body", (0, 6, 0), (-8, 1, -13, 16, 5, 13, "abyss"), (-7.5, 5.5, -12.6, 15, 5, 1, "tooth", 1), (-7.4, 5.5, -12, 1, 4, 9, "tooth", 1), (6.4, 5.5, -12, 1, 4, 9, "tooth", 1), rot=(16, 0, 0))
b.bone("snout", "body", (0, 13, -5), (-7, 11, -10, 14, 6, 5, "abyss"), (-6.5, 7, -9.6, 13, 4, 1, "tooth", 1))
b.bone("stalk", "body", (0, 17, -6), (-0.5, 16, -7, 1, 8, 1, "abyss"), rot=(24, 0, 0))
b.bone("rod", "stalk", (0, 24, -6.5), (-0.5, 23.5, -18, 1, 1, 12, "abyss"))
b.bone("lure", "rod", (0, 23.5, -17), (-1.5, 21.5, -18.5, 3, 2, 3, "iron"), (-1, 18, -18, 2, 1, 2, "iron"), (-1.3, 18.8, -18.3, 2.6, 2.7, 2.6, "lamp"))
b.both("fin", "body", (7, 8, 2), (7, 5, 0, 7, 1, 6, "fin"), rot=(0, -20, -20))
b.bone("tail", "body", (0, 10, 14), (-1, 5, 14, 2, 11, 9, "fin"))
b.anim("idle", 2.4, True, 8, tail=ry(wave(16)), fin_l=rz(wave(14)), fin_r=rz(wave(-14)), rod=rx(wave(8)), lure=rx(wave(-10, 0.1)), jaw=rx(wave(4)))
b.anim("walk", 1.0, True, 8, tail=ry(wave(30)), fin_l=rz(wave(20)), fin_r=rz(wave(-20)), body=ry(wave(5, 0.25)))
b.anim("attack", 0.5, False, 6, jaw=rx(keys((0, 0), (0.4, 44), (0.65, -14), (1, 0))), snout=rx(keys((0, 0), (0.4, -24), (0.65, 6), (1, 0))))

b = beast("skimmer", "Skimmer", (1.0, 0.4), ("C6D8DE", "588494"))
b.bone("body", None, (0, 3, 0), (-5, 1, -9, 10, 4, 14, "silver"), (-4, 1.5, -13, 8, 3, 4, "silver"), (3.4, 3, -11, 1, 1, 2, "abyss"), (-4.4, 3, -11, 1, 1, 2, "abyss"), (-0.5, 5, -3, 1, 3, 6, "fin"))
b.both("wing", "body", (5, 3, -4), (5, 2.5, -8, 12, 1, 10, "fin"), rot=(0, -8, 0))
b.both("tip", "wing_", (17, 3, -3), (17, 2.5, -5, 8, 1, 7, "fin"), rot=(0, -10, 0))
b.bone("tail", "body", (0, 3, 5), (-3, 1.5, 5, 6, 3, 7, "silver"))
b.bone("fluke", "tail", (0, 3, 12), (-7, 2.5, 11, 14, 1, 6, "fin"))
b.anim("idle", 2.0, True, 8, wing_l=rz(wave(10)), wing_r=rz(wave(-10)), tip_l=rz(wave(14, -0.12)), tip_r=rz(wave(-14, -0.12)), tail=rx(wave(8)), fluke=rx(wave(12, -0.15)))
b.anim("walk", 1.0, True, 8, wing_l=rz(wave(20)), wing_r=rz(wave(-20)), tip_l=rz(wave(24, -0.12)), tip_r=rz(wave(-24, -0.12)), tail=rx(wave(16)), fluke=rx(wave(22, -0.15)))
b.anim("special", 1.0, True, 4, wing_l=rz(wave(3)), wing_r=rz(wave(-3)), tail=rx(lambda t: -8))

# ================================================================ Twain
b = beast("twinhorn", "Twinhorn", (0.95, 1.5), ("B8B094", "9A5638"))
b.bone("body", None, (0, 15, 0), (-4.5, 13, -8, 9, 10, 9, "goat"), (-4, 13.5, 1, 8, 9, 8, "rustgoat"), (-3.5, 10, -6, 7, 3, 12, "goat"))
b.bone("neck", "body", (0, 21, -7), (-2.5, 18, -12, 5, 9, 6, "goat"), rot=(14, 0, 0))
b.bone("head", "neck", (0, 26, -10), (-3, 24, -17, 6, 6, 8, "goat"), (-1.5, 19, -16, 3, 5, 2, "goat"), (2.5, 27, -14, 1, 1, 2, "abyss"), (-3.5, 27, -14, 1, 1, 2, "abyss"), rot=(-10, 0, 0))
b.bone("horn_up", "head", (0, 30, -11), (-1.2, 29, -12, 2.4, 9, 3, "horn"), (-1, 36, -9.5, 2, 3, 6, "horn"), (-0.8, 38, -5, 1.6, 7, 2, "horn"), rot=(-18, 0, 0))
b.bone("horn_down", "head", (0, 25, -9), (-1.2, 20, -10, 2.4, 5, 2.6, "horn"), (-1, 17.5, -16, 2, 2.6, 8, "horn"), (-0.8, 14, -18, 1.6, 4, 2, "horn"), rot=(4, 0, 0))
b.both("ear", "head", (3, 28, -11), (3, 27.5, -12, 4, 1, 2, "rustgoat"), rot=(0, 0, -16))
b.bone("tail", "body", (0, 21, 9), (-1, 19, 8.5, 2, 4, 3, "goat"), rot=(24, 0, 0))
legs(b, -5.5, 6, 2.8, 14, "goat", wide=3, foot="horn", knee=6)
b.anim("idle", 3.6, True, 8, neck=rx(wave(3)), head=ry(wave(10)), ear_l=rz(wave(10, 0, 3)), ear_r=rz(wave(-10, 0, 3)), tail=ry(wave(16, 0, 3)))
walks(b, 30, 0.8, 24)
b.anim("special", 1.2, False, 8, body=rx(keys((0, 0), (0.25, 14), (0.5, -30), (0.8, -10), (1, 0))), fore_l=rx(keys((0, 0), (0.5, -50), (1, 0))), fore_r=rx(keys((0, 0), (0.5, -50), (1, 0))),
       hind_l=rx(keys((0, 0), (0.25, -20), (0.5, 46), (1, 0))), hind_r=rx(keys((0, 0), (0.25, -20), (0.5, 46), (1, 0))))
b.anim("attack", 0.6, False, 6, neck=rx(keys((0, 0), (0.35, -20), (0.6, 44), (1, 0))))

b = beast("gapwing", "Gapwing", (3.4, 1.0), ("5A6684", "D8DAE2"), scale=1.7)
b.bone("body", None, (0, 6, 0), (-9, 3, -13, 18, 7, 24, "sky"), (-8, 1.5, -11, 16, 2, 20, "skybelly"), (-6, 4, -19, 12, 5, 7, "sky"), (5.6, 6, -17, 1, 2, 2, "amber"), (-6.6, 6, -17, 1, 2, 2, "amber"))
b.both("horn", "body", (4, 5, -18), (3, 4, -25, 2, 2, 7, "skybelly"), rot=(0, -10, 0))
b.both("wing", "body", (9, 6, -2), (9, 4.5, -11, 20, 3, 20, "sky"), (9, 3.8, -9, 19, 1, 16, "skybelly"))
b.both("tip", "wing_", (29, 6, -1), (29, 5, -8, 20, 2, 13, "sky"), rot=(0, -8, 0))
b.bone("tail", "body", (0, 6, 11), (-2, 5, 10, 4, 3, 18, "sky"))
b.bone("whip", "tail", (0, 6, 28), (-1, 5.5, 27, 2, 2, 26, "sky"))
b.anim("idle", 4.0, True, 8, wing_l=rz(wave(16)), wing_r=rz(wave(-16)), tip_l=rz(wave(22, -0.15)), tip_r=rz(wave(-22, -0.15)), tail=rx(wave(6, 0.2)), whip=rx(wave(12, 0.05)))
b.anims["walk"] = b.anims["idle"]

b = beast("underling", "Underling", (1.0, 0.95), ("382A28", "D49C8E"))
b.bone("root", None, (0, 7, 0))
b.bone("body", "root", (0, 8, 0), (-6, 4, -7, 12, 9, 17, "mole"), (-5, 5, 10, 10, 6, 4, "mole"))
b.bone("head", "body", (0, 8, -7), (-4, 5, -13, 8, 7, 7, "mole"), (-1.5, 6.5, -15, 3, 3, 2, "hand"))
for i, (dx, dy) in enumerate(((3, 0), (2, 2.4), (-2, 2.4), (-3, 0), (-2, -2.4), (2, -2.4))):
    b.bone("feeler%d" % i, "head", (0, 8, -15), (dx - 0.5, 7.5 + dy, -17.5, 1, 1, 3, "hand"))
for i, z in enumerate((-6, 1, 7)):
    b.both("arm%d" % i, "body", (6, 7, z), (6, 6, z - 1, 5, 2, 2, "mole"), (10, 1, z - 1, 2, 6, 2, "mole"), rot=(0, (18, 0, -16)[i], 0))
    b.both("hand%d" % i, "arm%d_" % i, (11, 1, z), (8.5, 0, z - 3.5, 5, 1, 4, "hand"), (9, 0, z - 5.5, 1, 1, 2, "tooth"), (10.7, 0, z - 6, 1, 1, 3, "tooth"), (12.4, 0, z - 5.5, 1, 1, 2, "tooth"))
crawl = {"arm%d_%s" % (i, s): (lambda t, p=(i + (s == "l")) * 0.5, k=(1 if s == "l" else -1): (0, 24 * math.sin(2 * math.pi * (t + p)), k * 14 * max(0, -k * math.cos(2 * math.pi * (t + p)))), None) for i in range(3) for s in "lr"}
b.anim("idle", 2.0, True, 8, head=ry(wave(12)), **{"feeler%d" % i: (lambda t, i=i: (10 * math.sin(2 * math.pi * (t * 2 + i / 6)), 10 * math.cos(2 * math.pi * (t * 2 + i / 6)), 0), None) for i in range(6)})
b.anim("walk", 0.7, True, 8, **crawl)
b.anim("special", 1.0, True, 4, root=(lambda t: (0, 0, 180), None), head=rx(lambda t: -24))
b.anim("attack", 0.5, False, 6, head=rx(keys((0, 0), (0.3, -24), (0.6, 20), (1, 0))), arm0_l=rx(keys((0, 0), (0.4, -60), (0.7, 20), (1, 0))), arm0_r=rx(keys((0, 0), (0.4, -60), (0.7, 20), (1, 0))))

# ================================================================ Cullet
b = beast("shardback", "Shardback", (1.6, 1.0), ("B8E4E4", "2E646C"))
b.bone("body", None, (0, 6, 0), (-6, 4, -10, 12, 5, 20, "core"))
b.bone("plate_1", "body", (0, 9, -7), (-8, 5, -12, 16, 7, 8, "glass"), rot=(-4, 0, 0))
b.bone("plate_2", "body", (0, 10, 0), (-8.5, 5.5, -4.5, 17, 8, 8, "glass"))
b.bone("plate_3", "body", (0, 9, 7), (-7.5, 5, 3, 15, 7, 8, "glass"), rot=(4, 0, 0))
b.bone("head", "body", (0, 6, -11), (-4, 4, -15, 8, 4, 5, "core"), (1.5, 7.4, -14, 1, 1, 1, "charge"), (-2.5, 7.4, -14, 1, 1, 1, "charge"))
b.both("arm", "body", (6, 6, -10), (6, 5, -13, 7, 3, 3, "core"), rot=(0, 26, 0))
b.both("claw", "arm_", (13, 6, -12), (10, 4, -22, 6, 5, 10, "glass"), (11.5, 5, -20, 3, 3, 8, "core"), rot=(0, 10, 0))
b.both("pinch", "claw_", (11, 6, -21), (9.5, 5, -28, 2, 3, 7, "glass"), rot=(0, -10, 0))
b.bone("tail_1", "body", (0, 7, 11), (-3, 5, 10, 6, 5, 8, "core"), (-4, 4.5, 11, 8, 6, 5, "glass"), rot=(34, 0, 0))
b.bone("tail_2", "tail_1", (0, 8, 18), (-2.5, 5.5, 17, 5, 5, 9, "core"), rot=(46, 0, 0))
b.bone("tail_3", "tail_2", (0, 8, 26), (-2, 6, 25, 4, 4, 9, "core"), rot=(48, 0, 0))
b.bone("sting", "tail_3", (0, 8, 34), (-3, 5, 33, 6, 6, 6, "glass"), (-1.5, 6.5, 34, 3, 3, 9, "charge"), rot=(40, 0, 0))
for i, z in enumerate((-6, 0, 6)):
    b.both("leg%d" % i, "body", (6, 6, z), (6, 6, z - 1, 7, 2, 2, "core"), (12, 0, z - 1, 2, 7, 2, "glass"), rot=(0, (14, 0, -16)[i], 0))
scuttle = {"leg%d_%s" % (i, s): (lambda t, p=(i + (s == "l")) * 0.5, k=(1 if s == "l" else -1): (0, 18 * math.sin(2 * math.pi * (t + p)), k * 14 * max(0, -k * math.cos(2 * math.pi * (t + p)))), None) for i in range(3) for s in "lr"}
b.anim("idle", 3.0, True, 8, tail_1=rx(wave(3)), tail_2=rx(wave(4, 0.1)), sting=rx(wave(6, 0.2)), claw_l=ry(wave(6)), claw_r=ry(wave(-6)), pinch_l=ry(wave(8, 0, 2)), pinch_r=ry(wave(-8, 0, 2)))
b.anim("walk", 0.6, True, 8, **scuttle)
b.anim("attack", 0.8, False, 8, tail_1=rx(keys((0, 0), (0.45, -14), (0.6, 24), (1, 0))), tail_2=rx(keys((0, 0), (0.45, -20), (0.6, 14), (1, 0))), tail_3=rx(keys((0, 0), (0.45, -26), (0.6, 10), (1, 0))))
b.anim("special", 1.0, False, 8, arm_l=ry(keys((0, 0), (0.4, -30), (0.7, 26), (1, 0))), arm_r=ry(keys((0, 0), (0.4, 30), (0.7, -26), (1, 0))), pinch_l=ry(keys((0, 0), (0.4, -30), (0.7, 14), (1, 0))),
       pinch_r=ry(keys((0, 0), (0.4, 30), (0.7, -14), (1, 0))))

b = beast("glasswing", "Glasswing", (0.5, 0.4), ("D8F4F2", "50C0D8"))
b.bone("body", None, (0, 4, 0), (-1, 3, -4, 2, 2, 8, "core"), (-1.2, 3.2, -6, 2.4, 2.4, 2, "charge"))
b.both("wing", "body", (1, 4.5, -2), (1, 4.4, -6, 11, 0.2, 9, "glass"))
b.both("hind", "body", (1, 4.2, 1), (1, 4.1, 0, 8, 0.2, 7, "glass"), rot=(0, 14, 0))
b.anim("idle", 0.2, True, 4, wing_l=rz(wave(52)), wing_r=rz(wave(-52)), hind_l=rz(wave(44, -0.1)), hind_r=rz(wave(-44, -0.1)))
b.anims["walk"] = b.anims["idle"]

b = beast("chimer", "Chimer", (0.9, 3.1), ("C4BEB0", "A8F0F8"))
b.bone("body", None, (0, 20, 0), (-3, 14, -3, 6, 26, 6, "chalk"), (-4, 34, -4, 8, 6, 8, "chalk"))
for i, a in enumerate((0, 120, 240)):
    b.bone("leg%d" % i, "body", (0, 16, 0), (-1.5, 0, -6, 3, 16, 3, "chalk"), rot=(0, a, 0))
b.bone("head", "body", (0, 40, 0), (-3, 40, -3, 6, 8, 6, "chalk"), (-1, 42, -3.4, 2, 4, 1, "charge"))
b.bone("ring", "head", (0, 46, 0), (-9, 45.5, -9, 18, 1, 2, "horn"), (-9, 45.5, 7, 18, 1, 2, "horn"), (-9, 45.5, -7, 2, 1, 14, "horn"), (7, 45.5, -7, 2, 1, 14, "horn"))
for i in range(8):
    a = math.pi * 2 * i / 8
    x, z, tall = 8 * math.cos(a), 8 * math.sin(a), (17, 11, 14, 9, 16, 12, 15, 10)[i]
    b.bone("chime%d" % i, "ring", (x, 45.5, z), (x - 1, 45.5 - tall, z - 1, 2, tall, 2, "glass"))
b.anim("idle", 5.0, True, 8, ring=ry(wave(6)), head=ry(wave(10, 0.1)), **{"chime%d" % i: (lambda t, i=i: (7 * math.sin(2 * math.pi * (t * 2 + i / 8)), 0, 6 * math.cos(2 * math.pi * (t + i / 5))), None) for i in range(8)})
b.anim("walk", 3.0, True, 8, **{"leg%d" % i: rx(wave(10, i / 3)) for i in range(3)})
b.anim("special", 2.0, True, 12, ring=ry(lambda t: 360 * t), **{"chime%d" % i: (lambda t, i=i: (30 + 12 * math.sin(2 * math.pi * (t * 6 + i / 8)), 0, 0), None) for i in range(8)})

# ================================================================ Longbone
b = beast("hidewalker", "Hidewalker", (1.7, 2.1), ("885C48", "E0D6B8"))
b.bone("body", None, (0, 18, 0), (-8, 15, -13, 16, 15, 26, "shag"), (-6, 29, -11, 12, 5, 13, "shag"), (-9, 7, -12, 1, 15, 24, "shag", 1), (8, 7, -12, 1, 15, 24, "shag", 1), (-8, 8, -13.6, 16, 14, 1, "shag", 1), (-8, 8, 12.6, 16, 14, 1, "shag", 1))
b.bone("head", "body", (0, 20, -13), (-5, 13, -22, 10, 11, 10, "shag"), (-3.5, 12, -25, 7, 6, 4, "gum"), (-5.6, 10, -20, 11.2, 4, 6, "shag", 1), (4.4, 19, -20, 1, 2, 2, "abyss"), (-5.4, 19, -20, 1, 2, 2, "abyss"))
b.both("horn", "head", (5, 22, -16), (5, 20, -18, 6, 4, 4, "bone"), (9, 14, -18, 3, 7, 4, "bone"), (8, 12, -22, 3, 3, 6, "bone"))
b.bone("tail", "body", (0, 26, 13), (-1.5, 14, 13, 3, 12, 2, "shag"), rot=(8, 0, 0))
legs(b, -8, 8, 4.5, 16, "shag", wide=5, foot="bone", knee=7)
b.anim("idle", 4.0, True, 8, head=(lambda t: (14 + 10 * math.sin(2 * math.pi * t), 5 * math.sin(4 * math.pi * t), 0), None), tail=rz(wave(12, 0, 2)))
walks(b, 18, 1.3, 14)
b.anim("attack", 0.7, False, 6, head=rx(keys((0, 0), (0.35, 28), (0.6, -30), (1, 0))))

b = beast("gorgetick", "Gorgetick", (1.5, 1.15), ("62242A", "D8D2B4"))
b.bone("body", None, (0, 9, 2), (-9, 5, -4, 18, 12, 18, "tick"), (-7, 16, -1, 14, 3, 12, "tick"), (-7, 4, -3, 14, 2, 14, "gum"))
b.bone("maw", "body", (0, 11, -4), (-8, 10, -14, 16, 7, 11, "tick"), (-7, 9.2, -13, 14, 1, 10, "gum"), (-7.5, 6.5, -13.6, 15, 4, 1, "tooth", 1), (-7.6, 6.5, -13, 1, 4, 8, "tooth", 1), (6.6, 6.5, -13, 1, 4, 8, "tooth", 1))
b.bone("jaw", "body", (0, 7, -4), (-7.5, 3, -13, 15, 4, 10, "tick"), (-6.5, 6.8, -12, 13, 1, 9, "gum"), (-7, 7, -12.6, 14, 3, 1, "tooth", 1), rot=(10, 0, 0))
for i, z in enumerate((-3, 2, 7, 12)):
    b.both("leg%d" % i, "body", (8, 7, z), (8, 7, z - 1, 7, 2, 2, "tick"), (14, 0, z - 1, 2, 8, 2, "tick"), rot=(0, (22, 8, -8, -24)[i], 0))
b.anim("idle", 3.0, True, 8, maw=rx(wave(4)), jaw=rx(wave(-4)), body=(None, lambda t: (0, 0.5 * math.sin(2 * math.pi * t), 0)))
b.anim("walk", 0.7, True, 8, **{"leg%d_%s" % (i, s): (lambda t, p=(i + (s == "l")) * 0.5, k=(1 if s == "l" else -1): (0, 18 * math.sin(2 * math.pi * (t + p)), k * 14 * max(0, -k * math.cos(2 * math.pi * (t + p)))), None)
                                for i in range(4) for s in "lr"})
b.anim("attack", 0.6, False, 6, maw=rx(keys((0, 0), (0.45, -46), (0.65, 10), (1, 0))), jaw=rx(keys((0, 0), (0.45, 24), (0.65, -8), (1, 0))))
b.anim("special", 0.6, "hold_on_last_frame", 6, body=(None, lambda t: (0, -5 * t, 0)), maw=rx(lambda t: 8 * t), jaw=rx(lambda t: -10 * t))

b = beast("whitecell", "Whitecell", (1.05, 1.05), ("FCFAF8", "B25262"))
b.bone("body", None, (0, 1, 0), (-7, 1, -7, 14, 13, 14, "membrane"), (-3, 5, -4, 6, 6, 7, "nucleus"), (2, 3, 1, 2, 2, 2, "nucleus"), (-5, 9, 2, 2, 2, 2, "nucleus"))
for i in range(6):
    a = math.pi * 2 * i / 6
    x, z = 7 * math.cos(a), 7 * math.sin(a)
    b.bone("foot%d" % i, "body", (x, 3, z), (x - 1.5, 0, z - 1.5, 3, 5, 3, "membrane"))
b.anim("idle", 2.0, True, 8, body=(lambda t: (3 * math.sin(2 * math.pi * t), 0, 3 * math.cos(2 * math.pi * t)), None))
b.anim("walk", 0.8, True, 8, body=(lambda t: (6 * math.sin(2 * math.pi * t), 0, 0), lambda t: (0, 1.5 * abs(math.sin(2 * math.pi * t)), 0)), **{"foot%d" % i: rx(wave(24, i / 6)) for i in range(6)})
b.anim("attack", 0.5, False, 6, body=(lambda t: (30 * math.sin(math.pi * t), 0, 0), lambda t: (0, 0, -5 * math.sin(math.pi * t))))

# ================================================================ the Works
b = beast("porter", "Porter", (1.1, 1.7), ("BA8A40", "765634"))
b.bone("body", None, (0, 12, 0), (-7, 10, -8, 14, 5, 16, "brass"), (-6, 8.5, -6, 12, 2, 12, "iron"))
b.bone("load", "body", (0, 15, 0), (-6, 15, -5, 12, 10, 12, "crate"), (-6.4, 18, -5.4, 12.8, 2, 12.8, "iron"))
b.bone("head", "body", (0, 13, -8), (-2.5, 11, -12, 5, 5, 4, "iron"), (-1.5, 12, -12.5, 3, 3, 1, "lamp"))
legs(b, -5.5, 5.5, 6, 11, "iron", wide=3, foot="brass", knee=5)
b.anim("idle", 2.0, True, 4, head=ry(wave(20)))
walks(b, 22, 0.8, 30)
b.anims["walk"][3].update(load=rz(wave(2, 0, 2)))

b = beast("lamplegs", "Lamplegs", (1.1, 2.8), ("38383E", "FFCC58"))
b.bone("body", None, (0, 32, 0), (-4, 30, -4, 8, 5, 8, "brass"), (-2, 35, -2, 4, 2, 4, "iron"))
b.bone("head", "body", (0, 38, 0), (-5, 36, -5, 10, 8, 10, "iron"), (-4, 37, -5.8, 8, 6, 1, "lamp"), (-6, 44, -6, 12, 1, 12, "iron"), (-3, 45, -3, 6, 3, 6, "iron"))
for i, a in enumerate((0, 120, 240)):
    b.bone("leg%d" % i, "body", (0, 32, 0), (-1.5, 18, 3, 3, 15, 3, "iron"), rot=(-14, a, 0))
    b.bone("shin%d" % i, "leg%d" % i, (0, 18, 4.5), (-1, 1, 3.5, 2, 18, 2, "brass"), (-2, 0, 2.5, 4, 1.5, 4, "iron"), rot=(12, 0, 0))
b.anim("idle", 5.0, True, 8, head=ry(wave(60)))
b.anim("walk", 1.2, True, 9, head=ry(wave(24)), body=(None, lambda t: (0, 0.8 * math.sin(6 * math.pi * t), 0)), **{"leg%d" % i: rx(wave(16, i / 3)) for i in range(3)}, **{"shin%d" % i: rx(wave(14, i / 3 + 0.2)) for i in range(3)})
b.anim("special", 0.4, True, 4, head=rz(wave(5)))

b = beast("dropforge", "Dropforge", (2.2, 3.1), ("302A2C", "FF9428"))
b.bone("body", None, (0, 22, 0), (-15, 20, -8, 8, 22, 18, "soot"), (7, 20, -8, 8, 22, 18, "soot"), (-15, 40, -9, 30, 8, 20, "soot"), (-7, 22, 6, 14, 18, 3, "iron"), (-6, 24, 5, 12, 12, 1, "furnace"), (-10, 48, -4, 4, 6, 4, "iron"), (6, 48, -4, 4, 9, 4, "iron"),
       (-3, 42, -9.8, 6, 4, 1, "lamp"))
b.bone("hammer", "body", (0, 40, -2), (-2, 28, -4, 4, 16, 4, "brass"), (-6.5, 22, -8, 13, 8, 12, "iron"), (-5.5, 20.5, -7, 11, 2, 10, "furnace"))
for s, x in (("l", 11), ("r", -11)):
    b.bone("leg_" + s, "body", (x, 22, 1), (x - 4, 10, -4, 8, 13, 10, "iron"))
    b.bone("foot_" + s, "leg_" + s, (x, 10, 1), (x - 3, 3, -2, 6, 8, 6, "soot"), (x - 5, 0, -7, 10, 4, 14, "brass"))
b.anim("idle", 3.0, True, 6, hammer=(None, lambda t: (0, 1.2 * math.sin(2 * math.pi * t), 0)))
b.anim("walk", 1.4, True, 8, leg_l=rx(wave(20)), leg_r=rx(wave(20, 0.5)), foot_l=rx(wave(-12)), foot_r=rx(wave(-12, 0.5)), body=rz(wave(3, 0.25)))
b.anim("attack", 1.0, False, 10, hammer=(None, lambda t: (0, keys((0, 0), (0.5, 7), (0.6, -21), (0.75, -21), (1, 0))(t), 0)), body=rx(keys((0, 0), (0.5, -8), (0.6, 10), (1, 0))))
b.anim("special", 0.5, True, 4, hammer=(None, lambda t: (0, 4 + 1.5 * math.sin(4 * math.pi * t), 0)), leg_l=rx(wave(34)), leg_r=rx(wave(34, 0.5)))


# ---------------------------------------------------------------- skins

def paint(img, glow, x, y, w, h, skin, face, rng, hole):
    """One face of a box, {@code w} by {@code h} at x, y."""
    shades, how = SKINS[skin]
    light = {"up": 1, "down": -1, "north": 0, "south": 0, "east": 0, "west": 0}[face]
    blot = {}
    for j in range(h):
        for i in range(w):
            k = blot.setdefault((i // 2, j // 2), rng.random())
            n = k * 0.7 + rng.random() * 0.3
            v = 2 + light + (1 if n > 0.8 else -1 if n < 0.22 else 0)
            edge = i in (0, w - 1) or j in (0, h - 1)
            alpha = 255
            if how == "plate":
                v = 2 + light + (1 if j == 0 and h > 2 else -1 if j == h - 1 and h > 2 else 1 if n > 0.93 else -1 if n < 0.1 else 0)
            elif how == "smooth":
                v = 2 + light + (1 if n > 0.92 else -1 if n < 0.08 else 0) - (1 if j == h - 1 and h > 3 else 0)
            elif how == "scale":
                v = 2 + light + ((i + (j // 2) * 2) % 4 == 0) * 1 - (j % 2 == 1 and (i + j // 2) % 4 == 1) * 1
            elif how == "bark":
                v = 2 + light + (-1 if i % 3 == 0 else 1 if n > 0.8 else 0)
            elif how == "leaf":
                alpha = 0 if n < 0.13 and not edge else 255
            elif how == "ring":
                v = 2 + light + (-1 if (j if h >= w else i) % 3 == 2 else 1 if n > 0.85 else 0)
            elif how == "fin":
                v = 2 + light + (1 if (i if w <= h else j) % 3 == 0 else -1 if n < 0.2 else 0)
            elif how == "glass":
                inner = not edge and w > 2 and h > 2
                streak = (i + j) % 7 in (0, 1) and 1 < i < w - 2 and (i + j) // 7 % 2 == 0
                v = 4 if streak else 3 if edge and (i + j) % 5 else 2
                alpha = 0 if inner and not streak else 255
            elif how == "jelly":
                # (pale skin worn thin in places: you see in)
                v = 2 + light + (1 if n > 0.75 else 0)
                alpha = 0 if 2 <= i < w - 2 and 2 <= j < h - 2 and k < 0.42 else 255
            elif how == "shag":
                v = 2 + light + (1 if (i * 7 + j // 4) % 5 == 0 else -1 if (i * 3 + j // 5) % 4 == 0 else 0)
            elif how == "glow":
                v = 3 if not edge or min(w, h) < 3 else 2
                v += 1 if n > 0.7 else 0
            if hole:
                # ragged underneath: teeth, and the ends of long hair
                deep = (i * 5 + 3) % 7 if how == "shag" else abs((i % 3) - 1) * 2
                if skin == "tooth":
                    if j >= h - max(1, h * (deep if deep else 0) // 3) or i % 3 == 2:
                        alpha = 0
                elif j >= h - deep:
                    alpha = 0
            colour = shades[max(0, min(4, v))] + (alpha,)
            if alpha:
                img.putpixel((x + i, y + j), colour)
                if how == "glow":
                    glow.putpixel((x + i, y + j), colour)


def size(cube):
    # (a box thinner than a pixel still has one of picture)
    return tuple(max(1, math.ceil(v - 1e-6)) if v > 0.5 else 0 for v in cube[3:6])


def pack(b):
    """Where each box's faces go on the skin, box by box, tallest first; the skin as small as they'll fit."""
    boxes = [(bone, i, c) for bone, v in b.bones.items() for i, c in enumerate(v["cubes"])]
    dims = {(bone, i): size(c[0]) for bone, i, c in boxes}
    order = sorted(dims, key=lambda k: (-(dims[k][2] + dims[k][1]), k))
    for w, h in ((32, 32), (64, 32), (64, 64), (128, 64), (128, 128), (256, 128), (256, 256), (512, 256), (512, 512)):
        at, x, y, row = {}, 0, 0, 0
        for k in order:
            cw, ch, cd = dims[k]
            bw, bh = 2 * (cw + cd), cd + ch
            if x + bw > w:
                x, y, row = 0, y + row, 0
            if bw > w or y + bh > h:
                break
            at[k] = (x, y)
            x += bw
            row = max(row, bh)
        else:
            return (w, h), dims, at
    raise SystemExit(b.name + ": its skin is too big")


def make(b):
    (w, h), dims, at = pack(b)
    img, glow = Image.new("RGBA", (w, h)), Image.new("RGBA", (w, h))
    rng = random.Random(b.name)
    bones = []
    for name, v in b.bones.items():
        out = {"name": name, "pivot": list(v["pivot"])}
        if v["parent"]:
            out["parent"] = v["parent"]
        if any(v["rot"]):
            out["rotation"] = filed(v["rot"])
        cubes = []
        for i, (c, skin, hole) in enumerate(v["cubes"]):
            cw, ch, cd = dims[(name, i)]
            u, t = at[(name, i)]
            for face, (fx, fy, fw, fh) in faces(cw, ch, cd).items():
                if fw and fh:
                    paint(img, glow, u + fx, t + fy, fw, fh, skin, face, rng, hole and face not in ("up", "down"))
                    if hole and face in ("up", "down"):
                        for px in range(fw):
                            for py in range(fh):
                                img.putpixel((u + fx + px, t + fy + py), (0, 0, 0, 0))
            cubes.append({"origin": [r(q) for q in c[:3]], "size": [r(q) for q in c[3:6]],
                          "uv": {f: {"uv": [u + q[0], t + q[1]], "uv_size": [q[2], q[3]]} for f, q in faces(cw, ch, cd).items() if q[2] and q[3]}})
        if cubes:
            out["cubes"] = cubes
        bones.append(out)
    geo = {"format_version": "1.12.0", "minecraft:geometry": [{"description": {
        "identifier": "geometry." + b.name, "texture_width": w, "texture_height": h, "visible_bounds_width": 8, "visible_bounds_height": 5, "visible_bounds_offset": [0, 1.5, 0]}, "bones": bones}]}
    anims = {}
    for name, (length, loop, steps, moved) in b.anims.items():
        tracks = {}
        for bone, (rot, pos) in moved.items():
            if bone not in b.bones:
                raise SystemExit(f"{b.name} {name}: no bone {bone}")
            track = {}
            for channel, f in (("rotation", rot), ("position", pos)):
                if f:
                    track[channel] = {"%.3f" % (length * i / steps): {"vector": filed(f(i / steps)) if channel == "rotation" else [r(q) for q in f(i / steps)]} for i in range(steps + 1)}
            tracks[bone] = track
        anims[name] = {"loop": loop, "animation_length": length, "bones": tracks}
        if loop is False:
            del anims[name]["loop"]
    return geo, {"format_version": "1.8.0", "animations": anims}, img, glow


def filed(rot):
    """A turn as the file has it: its x runs the other way to ours, so y and z turn the other way too."""
    return [r(rot[0]), r(-rot[1]), r(-rot[2])]


def r(v):
    v = round(v, 3)
    return int(v) if v == int(v) else v


def faces(w, h, d):
    """As a box is laid on a skin: x, y, width, height of each side from its corner."""
    return {"up": (d, 0, w, d), "down": (d + w, 0, w, d), "east": (0, d, d, h), "north": (d, d, w, h), "west": (d + w, d, d, h), "south": (d + w + d, d, w, h)}


# ---------------------------------------------------------------- a look at them

def look(out, wanted):
    import numpy as np
    shots = [w.split(":") for w in wanted] or [[b.name] for b in BEASTS]
    tiles = []
    for shot in shots:
        b = next(b for b in BEASTS if b.name == shot[0])
        geo, anims, img, _ = make(b)
        pose = {}
        if len(shot) > 1:
            length, loop, steps, moved = b.anims[shot[1]]
            t = float(shot[2]) if len(shot) > 2 else 0.25
            pose = {k: (f(t) if f else (0, 0, 0), p(t) if p else (0, 0, 0)) for k, (f, p) in moved.items()}
        tex = np.asarray(img)
        mats = {}

        def turn(rot):
            x, y, z = (math.radians(q) for q in rot)
            cx, sx, cy, sy, cz, sz = math.cos(x), math.sin(x), math.cos(y), math.sin(y), math.cos(z), math.sin(z)
            # (as GeckoLib has it: x and y the other way round to z)
            X = np.array([[1, 0, 0], [0, cx, sx], [0, -sx, cx]])
            Y = np.array([[cy, 0, -sy], [0, 1, 0], [sy, 0, cy]])
            Z = np.array([[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]])
            return Z @ Y @ X

        def mat(name):
            if name not in mats:
                v = b.bones[name]
                rot, pos = pose.get(name, ((0, 0, 0), (0, 0, 0)))
                p = np.array(v["pivot"], float)
                m = np.eye(4)
                m[:3, :3] = turn([v["rot"][i] + rot[i] for i in range(3)])
                m[:3, 3] = p - m[:3, :3] @ p + np.array(pos)
                mats[name] = (mat(v["parent"]) if v["parent"] else np.eye(4)) @ m
            return mats[name]
        size_px = 300
        frame, depth = np.zeros((size_px, size_px, 3)) + (0.30, 0.32, 0.36), np.full((size_px, size_px), 1e9)
        yaw, pitch = math.radians(-38), math.radians(-22)
        view = np.array([[1, 0, 0], [0, math.cos(pitch), -math.sin(pitch)], [0, math.sin(pitch), math.cos(pitch)]]) @ np.array([[math.cos(yaw), 0, math.sin(yaw)], [0, 1, 0], [-math.sin(yaw), 0, math.cos(yaw)]])
        quads = []
        for bone in geo["minecraft:geometry"][0]["bones"]:
            m = mat(bone["name"])
            for c in bone.get("cubes", ()):
                (x, y, z), (w, h, d) = c["origin"], c["size"]
                X, Y, Z = x + w, y + h, z + d
                corner = {"north": ((x, Y, z), (X, Y, z), (X, y, z), (x, y, z)), "south": ((X, Y, Z), (x, Y, Z), (x, y, Z), (X, y, Z)), "east": ((X, Y, z), (X, Y, Z), (X, y, Z), (X, y, z)),
                          "west": ((x, Y, Z), (x, Y, z), (x, y, z), (x, y, Z)), "up": ((x, Y, Z), (X, Y, Z), (X, Y, z), (x, Y, z)), "down": ((x, y, z), (X, y, z), (X, y, Z), (x, y, Z))}
                for f, uv in c["uv"].items():
                    p = np.array([view @ (m @ np.array(q + (1.0,)))[:3] for q in corner[f]])
                    quads.append((p, uv["uv"], uv["uv_size"], f))
        every = np.concatenate([q[0] for q in quads])
        lo, hi = every.min(0), every.max(0)
        scale = (size_px - 20) / max(hi[0] - lo[0], hi[1] - lo[1])
        mid = (lo + hi) / 2
        for p, (u, t), (uw, uh), f in quads:
            s = np.stack([(p[:, 0] - mid[0]) * scale + size_px / 2, size_px / 2 - (p[:, 1] - mid[1]) * scale, p[:, 2]], 1)
            a, e1, e2 = s[0], s[1] - s[0], s[3] - s[0]
            det = e1[0] * e2[1] - e1[1] * e2[0]
            if abs(det) < 1e-6:
                continue
            x0, x1 = max(0, int(s[:, 0].min())), min(size_px - 1, int(s[:, 0].max()) + 1)
            y0, y1 = max(0, int(s[:, 1].min())), min(size_px - 1, int(s[:, 1].max()) + 1)
            if x1 < x0 or y1 < y0:
                continue
            gx, gy = np.meshgrid(np.arange(x0, x1 + 1) + 0.5, np.arange(y0, y1 + 1) + 0.5)
            dx, dy = gx - a[0], gy - a[1]
            i, j = (dx * e2[1] - dy * e2[0]) / det, (dy * e1[0] - dx * e1[1]) / det
            ok = (i >= 0) & (i < 1) & (j >= 0) & (j < 1)
            z = a[2] + i * e1[2] + j * e2[2]
            tx = np.clip((u + i * uw).astype(int), 0, tex.shape[1] - 1)
            ty = np.clip((t + j * uh).astype(int), 0, tex.shape[0] - 1)
            px = tex[ty, tx]
            part = depth[y0:y1 + 1, x0:x1 + 1]
            ok &= (px[..., 3] > 25) & (z < part)
            part[ok] = z[ok]
            frame[y0:y1 + 1, x0:x1 + 1][ok] = px[ok][:, :3] / 255.0 * {"up": 1.0, "down": 0.55, "north": 0.85, "south": 0.85}.get(f, 0.7)
        tiles.append(Image.fromarray((frame * 255).astype("uint8")))
    across = min(6, len(tiles))
    sheet = Image.new("RGB", (across * 300, -(-len(tiles) // across) * 300))
    for i, tile in enumerate(tiles):
        sheet.paste(tile, (i % across * 300, i // across * 300))
    sheet.save(out)


def egg(b):
    """A spawn egg in its two colours."""
    body, spots = ramp(" ".join(b.egg))
    img = Image.new("RGBA", (16, 16))
    rng = random.Random(b.name)
    for y in range(16):
        for x in range(16):
            wide = 5.2 if y > 8 else 5.2 - (8 - y) ** 2 * 0.075
            if y < 1 or y > 14 or abs(x - 7.5) > wide - max(0, y - 11) ** 2 * 0.28:
                continue
            c = spots if rng.random() < 0.0 or (x * 3 + y * 5 + len(b.name)) % 11 in (0, 1) or (x + y * 2) % 13 == 4 else body
            f = 1.12 if x + y < 11 else 0.78 if x + y > 20 else 1.0
            img.putpixel((x, y), tuple(min(255, int(q * f)) for q in c) + (255,))
    return img


# what each leaves: (item, least, most, chance)
LEAVES = {
    "duskstrider": [("minecraft:leather", 1, 3, 1), ("minecraft:mutton", 1, 3, 1)],
    "sunback": [(NS + ":halfday_rock", 2, 5, 1), ("minecraft:magma_cream", 1, 2, 0.6), (NS + ":duskiron_ingot", 1, 1, 0.12)],
    "palehound": [("minecraft:bone", 1, 3, 1), ("minecraft:leather", 0, 2, 1)],
    "raftback": [("minecraft:turtle_scute", 4, 9, 1), ("minecraft:seagrass", 6, 14, 1)],
    "lampjaw": [("minecraft:glow_ink_sac", 1, 3, 1), ("minecraft:lantern", 1, 1, 0.5), (NS + ":tidesteel_ingot", 1, 1, 0.12)],
    "skimmer": [("minecraft:salmon", 1, 2, 1)],
    "twinhorn": [("minecraft:mutton", 1, 3, 1), ("minecraft:goat_horn", 1, 1, 0.1)],
    "gapwing": [("minecraft:phantom_membrane", 3, 7, 1)],
    "underling": [("minecraft:rotten_flesh", 1, 3, 1), (NS + ":twain_rock", 1, 4, 1), (NS + ":twinsilver_ingot", 1, 1, 0.12)],
    "shardback": [("minecraft:amethyst_shard", 2, 5, 1), (NS + ":cullet_rock", 1, 3, 1), (NS + ":stormglass_ingot", 1, 1, 0.15)],
    "glasswing": [("minecraft:glass_pane", 0, 1, 1)],
    "chimer": [("minecraft:amethyst_shard", 3, 7, 1), ("minecraft:echo_shard", 1, 1, 0.2)],
    "hidewalker": [("minecraft:leather", 2, 5, 1), ("minecraft:beef", 3, 6, 1)],
    "gorgetick": [("minecraft:nether_wart", 2, 6, 1), ("minecraft:porkchop", 1, 3, 1), (NS + ":marrowsteel_ingot", 1, 1, 0.12)],
    "whitecell": [("minecraft:slime_ball", 1, 3, 1)],
    "porter": [("minecraft:iron_ingot", 1, 3, 1), ("minecraft:copper_ingot", 1, 4, 1)],
    "lamplegs": [("minecraft:redstone_lamp", 1, 1, 0.6), ("minecraft:iron_nugget", 3, 9, 1), (NS + ":works_rock", 0, 2, 1)],
    "dropforge": [("minecraft:iron_block", 1, 2, 1), (NS + ":gearbrass_ingot", 1, 1, 0.6), ("minecraft:piston", 1, 3, 1)],
}


def loot(b):
    pools = []
    for item, least, most, chance in LEAVES[b.name]:
        entry = {"type": "minecraft:item", "name": item, "modifier": [
            {"type": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": least, "max": most}},
            {"type": "minecraft:enchanted_count_increase", "count": {"type": "minecraft:uniform", "min": 0.0, "max": 1.0}, "enchantment": "minecraft:looting"}]}
        if least == most:
            del entry["modifier"]
        pool = {"rolls": 1, "entries": [entry]}
        if chance < 1:
            pool["condition"] = {"type": "minecraft:random_chance", "chance": chance}
        pools.append(pool)
    write(f"{DATA}/loot_table/entities/{b.name}.json", {"type": "minecraft:entity", "pools": pools, "random_sequence": f"{NS}:entities/{b.name}"})


def main():
    lang = {
        f"message.{NS}.duskstrider.tame": "It lowers its head. It'll carry you now.",
        f"message.{NS}.hidewalker.bare": "It hasn't grown back yet.",
        f"message.{NS}.porter.robbed": "It stops. It turns round.",
    }
    for b in BEASTS:
        geo, anims, img, glow = make(b)
        write(f"{ASSETS}/geckolib/models/entity/{b.name}.geo.json", geo)
        write(f"{ASSETS}/geckolib/animations/entity/{b.name}.animation.json", anims)
        img.save(f"{ASSETS}/textures/entity/{b.name}.png")
        if glow.getbbox():
            glow.save(f"{ASSETS}/textures/entity/{b.name}_glowmask.png")
        os.makedirs(f"{ASSETS}/textures/item/farshore", exist_ok=True)
        egg(b).save(f"{ASSETS}/textures/item/farshore/{b.name}_spawn_egg.png")
        write(f"{ASSETS}/models/item/farshore/{b.name}_spawn_egg.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"{NS}:item/farshore/{b.name}_spawn_egg"}})
        write(f"{ASSETS}/items/{b.name}_spawn_egg.json", {"model": {"type": "minecraft:model", "model": f"{NS}:item/farshore/{b.name}_spawn_egg"}})
        loot(b)
        lang[f"entity.{NS}.{b.name}"] = b.title
        lang[f"item.{NS}.{b.name}_spawn_egg"] = b.title + " Spawn Egg"
    write(f"{ASSETS}/lang/parts/far_shore_beasts.json", lang)
    print(len(BEASTS), "beasts")


if __name__ == "__main__":
    if len(sys.argv) > 1 and sys.argv[1] == "look":
        look(sys.argv[2], sys.argv[3:])
    else:
        main()

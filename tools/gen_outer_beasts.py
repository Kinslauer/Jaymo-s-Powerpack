"""Makes the ten creatures of deep space and the uncharted worlds (com.jaymospowers.power.zfighter.outer.OuterBeast): each one's GeckoLib
model, animations, skin and glow, its spawn egg and what it leaves behind. Everything here is ours. The tools are tools/gen_shore_beasts.py's.
Run from the repository root:

    python3 tools/gen_outer_beasts.py            (writes the files)
    python3 tools/gen_outer_beasts.py look out.png [name[:animation[:time]] ...]   (draws them, to look at)
"""
import math
import os
import sys

sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_shore_beasts as g  # noqa: E402
from gen_shore_beasts import keys, legs, ramp, rx, ry, rz, walks, wave  # noqa: E402

NS, ASSETS, DATA = g.NS, g.ASSETS, g.DATA
g.BEASTS.clear()
beast = g.beast
g.SKINS.update({
    "void": (ramp("0E0A1E 181230 251C48 352A66 4A3C88"), "smooth"),
    "voidbelly": (ramp("5A4C8E 7666B0 9686CC B8AAE4 DCD2F8"), "smooth"),
    "stars": (ramp("7AA8F0 9CC4FF BEDCFF DEEEFF FFFFFF"), "glow"),
    "nebula": (ramp("2A1E4A 44306C 64488E 8864B0 AE88D0"), "fur"),
    "dawn": (ramp("E06CA8 F088BC FFA8D0 FFC8E2 FFE6F2"), "glow"),
    "leech": (ramp("2A1014 401A1E 5A262A 783638 984C4A"), "ring"),
    "rust": (ramp("5E2A14 803C1C A25228 C06C3A DC8E58"), "plate"),
    "vapor": (ramp("8AA0B4 A4B8CA C0D0DE DAE6F0 F4FAFF"), "fur"),
    "mist": (ramp("A8C0D4 C0D4E4 D6E4F0 E8F2FA FFFFFF"), "jelly"),
    "storm": (ramp("4A5A78 60728F 7A8CA8 98A8C0 B8C6D8"), "smooth"),
    "stormbelly": (ramp("B0A088 C8B89C DCCEB2 ECE2CA FAF4E4"), "smooth"),
    "spark": (ramp("60C8FF 88DCFF B0ECFF D8F8FF FFFFFF"), "glow"),
    "violet": (ramp("3A1E66 543090 7348BA 9468DC B894F4"), "scale"),
    "facet": (ramp("8A60D0 AA84EC C8A8FC E2CCFF FFFFFF"), "glass"),
    "pink": (ramp("E070F0 F094FF F8B8FF FCD8FF FFFFFF"), "glow"),
    "rime": (ramp("7E9CB4 9CB8CC BCD4E2 DAEAF4 F6FCFF"), "shag"),
    "blueskin": (ramp("2C4258 3E5A76 547694 6E92B0 90B2CC"), "smooth"),
    "cold": (ramp("50B0F0 78CCFF A4E2FF D0F4FF FFFFFF"), "glow"),
    "dune": (ramp("6A4828 8A6238 AA7E4C C89C66 E2BC88"), "plate"),
    "throat": (ramp("5C1E22 7E2E30 A04444 C06060 DC8680"), "ring"),
    "moth": (ramp("6A5A3A 8C784E AE9868 CEBA88 ECDCB0"), "fur"),
    "wing": (ramp("5A3A6C 7A5290 9C70B2 BE94D0 E0BCEC"), "fin"),
    "eyespot": (ramp("E8A030 F8BC48 FFD66C FFE99C FFF8D0"), "glow"),
    "peat": (ramp("2A2216 3E3422 564A32 706244 8E7E5C"), "shag"),
    "fern": (ramp("2A4A1E 3C662A 52843A 6CA24E 8CC06C"), "leaf"),
    "bloom": (ramp("D88AA8 E8A4BE F4BED2 FAD6E4 FFF0F6"), "leaf"),
})

# ================================================================ out in the dark
b = beast("void_ray", "Void Ray", (3.4, 1.0), ("251C48", "9CC4FF"), scale=1.7)
b.bone("body", None, (0, 7, 0), (-7, 4, -14, 14, 6, 26, "void"), (-6, 2.6, -12, 12, 2, 22, "voidbelly"), (-2, 9.6, -10, 4, 2, 18, "void"), (-5, 6, -16, 10, 3, 3, "void"), (4.8, 7, -15, 1, 1, 2, "stars"), (-5.8, 7, -15, 1, 1, 2, "stars"))
b.both("lobe", "body", (4, 6, -15), (3, 4.5, -22, 3, 2, 8, "void"), rot=(8, 10, 0))
b.both("wing", "body", (7, 7, -2), (7, 5.5, -13, 15, 2.6, 22, "void"), (8, 4.9, -11, 13, 1, 17, "voidbelly"), (11, 8, -9, 1, 0.6, 1, "stars"), (16, 8, -3, 2, 0.6, 1, "stars"), (13, 8, 3, 1, 0.6, 2, "stars"))
b.both("mid", "wing_", (22, 7, -2), (22, 5.9, -11, 13, 2, 17, "void"), (26, 7.8, -6, 1, 0.6, 1, "stars"), (31, 7.8, 0, 1, 0.6, 1, "stars"), rot=(0, -6, 0))
b.both("tip", "mid_", (35, 7, -2), (35, 6.3, -8, 12, 1.2, 11, "void"), (45, 6.2, -5, 3, 1.4, 3, "stars"), rot=(0, -12, 0))
b.bone("tail", "body", (0, 7, 11), (-1.5, 6, 10, 3, 2.4, 18, "void"))
b.bone("whip", "tail", (0, 7, 27), (-0.7, 6.4, 26, 1.4, 1.4, 26, "void"), (-1.2, 6, 50, 2.4, 2.2, 5, "stars"))
b.anim("idle", 4.0, True, 8, wing_l=rz(wave(12)), wing_r=rz(wave(-12)), mid_l=rz(wave(16, -0.12)), mid_r=rz(wave(-16, -0.12)), tip_l=rz(wave(20, -0.24)), tip_r=rz(wave(-20, -0.24)), tail=rx(wave(5, 0.2)), whip=rx(wave(12, 0.05)), body=(None, lambda t: (0, -1.5 * math.sin(2 * math.pi * t), 0)))
b.anims["walk"] = b.anims["idle"]

b = beast("nebula_strider", "Nebula Strider", (2.2, 7.2), ("44306C", "FFA8D0"), scale=2.0)
b.bone("body", None, (0, 46, 0), (-5, 42, -9, 10, 8, 18, "nebula"), (-3.5, 49, -7, 7, 3, 13, "nebula"), (-4, 40.5, -7, 8, 2, 14, "dawn"))
b.bone("neck", "body", (0, 47, -8), (-1.5, 45, -11, 3, 14, 3, "nebula"), rot=(24, 0, 0))
b.bone("head", "neck", (0, 58, -9), (-2.5, 56, -16, 5, 4, 8, "nebula"), (2.1, 58, -13, 1, 1, 2, "stars"), (-3.1, 58, -13, 1, 1, 2, "stars"), rot=(-24, 0, 0))
b.both("frond", "head", (1.5, 60, -10), (1, 59, -10.5, 1, 12, 1, "nebula"), (0.4, 69, -11, 2, 3, 2, "dawn"), rot=(-24, 0, 22))
b.bone("veil", "body", (0, 50, 7), (-4, 38, 8.6, 8, 14, 0.6, "dawn"), rot=(24, 0, 0))
for key, z in (("fore", -7), ("hind", 7)):
    b.both(key, "body", (4, 44, z), (3.2, 24, z - 0.8, 1.6, 21, 1.6, "nebula"))
    b.both(key + "_shin", key + "_", (4, 24, z), (3.4, 2, z - 0.6, 1.2, 22, 1.2, "nebula"), (2.4, 0, z - 1.6, 3.2, 2, 3.2, "stars"))
b.anim("idle", 5.0, True, 8, neck=rx(wave(5)), head=ry(wave(14, 0.1)), veil=rx(wave(10, 0.2)), frond_l=rz(wave(8)), frond_r=rz(wave(-8)), body=(None, lambda t: (0, 0.8 * math.sin(2 * math.pi * t), 0)))
walks(b, 20, 3.0, 26)
b.anims["walk"][3].update(neck=rx(wave(5, 0.25, 2)), veil=rx(wave(16, 0.2)), frond_l=rx(wave(12)), frond_r=rx(wave(12)))

b = beast("hull_leech", "Hull Leech", (0.9, 0.7), ("5A262A", "A25228"))
b.bone("body", None, (0, 5, 0), (-4, 2, -5, 8, 6, 8, "leech"), (-5, 4, -4, 10, 4.4, 6, "rust"))
b.bone("mouth", "body", (0, 5, -5), (-3.5, 1.5, -8, 7, 7, 3, "leech"), (-2.5, 2.5, -8.4, 5, 5, 1, "tooth", 1))
for i in range(6):
    a = math.pi * 2 * i / 6
    b.bone("hook%d" % i, "mouth", (3 * math.cos(a), 5 + 3 * math.sin(a), -7.5), (3 * math.cos(a) - 0.5, 4.5 + 3 * math.sin(a), -11.5, 1, 1, 4, "tooth"))
b.bone("seg_1", "body", (0, 5, 3), (-3.4, 2.4, 2.6, 6.8, 5.2, 7, "leech"), (-4, 4.4, 4, 8, 3.8, 4, "rust"))
b.bone("seg_2", "seg_1", (0, 5, 9), (-2.6, 3, 9, 5.2, 4, 7, "leech"), (-3, 4.6, 10, 6, 3, 4, "rust"))
b.bone("seg_3", "seg_2", (0, 5, 15.5), (-1.6, 3.6, 15.4, 3.2, 2.8, 8, "leech"), (-0.8, 4.2, 23, 1.6, 1.6, 2, "ember"))
b.anim("idle", 2.4, True, 8, seg_1=ry(wave(10)), seg_2=ry(wave(16, -0.12)), seg_3=ry(wave(22, -0.24)), mouth=ry(wave(8, 0.2)))
b.anim("walk", 0.8, True, 8, seg_1=ry(wave(16)), seg_2=ry(wave(26, -0.12)), seg_3=ry(wave(34, -0.24)), body=ry(wave(-8)))
b.anim("attack", 0.5, False, 6, mouth=(None, lambda t: (0, 0, -4 * math.sin(math.pi * t))), **{"hook%d" % i: ((lambda t, i=i: (24 * math.sin(math.pi * t) * math.sin(math.pi * 2 * i / 6), 24 * math.sin(math.pi * t) * -math.cos(math.pi * 2 * i / 6), 0)), None) for i in range(6)})

# ================================================================ the giants
b = beast("vapor_hound", "Vapor Hound", (1.1, 1.4), ("C0D0DE", "60C8FF"))
b.bone("body", None, (0, 15, 0), (-4.5, 12, -9, 9, 9, 11, "vapor"), (-3.5, 13, 2, 7, 6, 8, "vapor"), (-6, 11, -8, 12, 12, 8, "mist"))
b.bone("neck", "body", (0, 19, -8), (-3, 16, -14, 6, 7, 7, "vapor"), (-4, 15, -12, 8, 10, 5, "mist"))
b.bone("head", "neck", (0, 21, -13), (-3.5, 18.5, -20, 7, 6, 7, "vapor"), (-2, 18.8, -26, 4, 3.4, 6, "vapor"), (1.6, 22, -20.3, 1.4, 1.2, 1, "spark"), (-3, 22, -20.3, 1.4, 1.2, 1, "spark"))
b.bone("jaw", "head", (0, 19, -18), (-1.6, 17, -25, 3.2, 1.8, 7, "vapor"), (-1.5, 18.3, -25, 3, 1.2, 5, "tooth", 1), rot=(8, 0, 0))
b.both("ear", "head", (2.4, 24, -15), (1.6, 23.5, -16, 1.6, 6, 3, "vapor"), rot=(-34, 0, 14))
b.bone("tail", "body", (0, 18, 10), (-2, 16, 9, 4, 4, 9, "vapor"), (-3, 15, 14, 6, 6, 9, "mist"), rot=(16, 0, 0))
legs(b, -6.5, 7.5, 3, 13, "vapor", wide=3, foot="mist", knee=6)
b.anim("idle", 3.0, True, 8, tail=ry(wave(14)), head=ry(wave(12)), neck=rx(wave(3)))
walks(b, 40, 0.6, 28)
b.anims["walk"][3].update(neck=rx(wave(6, 0, 2)), tail=rx(wave(12, 0, 2)))
b.anim("special", 0.8, True, 8, body=(lambda t: (0, 0, 8 * math.sin(4 * math.pi * t)), lambda t: (0, 2 * math.sin(2 * math.pi * t), 0)), tail=ry(wave(40, 0, 2)), fore_l=rx(lambda t: 50), fore_r=rx(lambda t: 50), hind_l=rx(lambda t: -50), hind_r=rx(lambda t: -50))
b.anim("attack", 0.5, False, 6, neck=rx(keys((0, 0), (0.3, -20), (0.6, 24), (1, 0))), jaw=rx(keys((0, 0), (0.35, 40), (0.6, 0), (1, 0))))

b = beast("cloudback", "Cloudback", (5.4, 3.4), ("60728F", "DCCEB2"), scale=2.0)
b.bone("body", None, (0, 12, 0), (-13, 4, -22, 26, 16, 42, "storm"), (-11, 2, -20, 22, 4, 38, "stormbelly"), (-9, 19, -17, 18, 4, 32, "storm"), (-6, 22, -12, 12, 3, 20, "mist"), (-3, 24, -7, 7, 3, 10, "mist"))
b.bone("head", "body", (0, 11, -22), (-10, 4.5, -36, 20, 13, 15, "storm"), (-8.5, 3, -35, 17, 3, 14, "stormbelly"), (9.4, 10, -28, 1.2, 2, 3, "spark"), (-10.6, 10, -28, 1.2, 2, 3, "spark"))
b.bone("jaw", "head", (0, 5, -22), (-9, 0.6, -35.4, 18, 3.4, 14, "stormbelly"), rot=(4, 0, 0))
b.both("whisker", "head", (6, 5, -34), (5.4, -6, -34.5, 1.2, 12, 1.2, "storm"), (5, -8, -35, 2, 2, 2, "spark"), rot=(-14, 0, 10))
b.both("flipper", "body", (13, 8, -10), (12, 6, -17, 22, 3, 13, "storm"), rot=(0, 20, -14))
b.both("fin", "flipper_", (34, 8, -8), (33, 6.6, -13, 13, 1.6, 9, "storm"), rot=(0, 14, 0))
b.bone("tail_1", "body", (0, 12, 19), (-8, 6, 18, 16, 11, 16, "storm"), (-7, 4.6, 18, 14, 2, 15, "stormbelly"))
b.bone("tail_2", "tail_1", (0, 12, 33), (-4.5, 8.4, 32, 9, 7, 15, "storm"))
b.bone("fluke", "tail_2", (0, 12, 46), (-19, 10.6, 44, 38, 2.4, 12, "storm"))
b.anim("idle", 7.0, True, 8, flipper_l=rz(wave(12)), flipper_r=rz(wave(-12)), fin_l=rz(wave(14, -0.12)), fin_r=rz(wave(-14, -0.12)), tail_1=rx(wave(5)), tail_2=rx(wave(8, -0.12)), fluke=rx(wave(16, -0.24)), whisker_l=rx(wave(9)), whisker_r=rx(wave(9, 0.1)), jaw=rx(wave(2)))
b.anims["walk"] = b.anims["idle"]

# ================================================================ on the ground
b = beast("shard_skitterer", "Shard Skitterer", (1.3, 0.95), ("7348BA", "F094FF"))
b.bone("body", None, (0, 8, 0), (-5, 5, -6, 10, 6, 12, "violet"), (-3, 6, -7.4, 6, 3, 2, "pink"))
b.bone("head", "body", (0, 8, -6), (-3.5, 5.5, -11, 7, 5, 5, "violet"), (1, 8, -11.4, 1, 1, 1, "pink"), (-2, 8, -11.4, 1, 1, 1, "pink"), (2.4, 9.2, -11.4, 0.8, 0.8, 1, "pink"), (-3.2, 9.2, -11.4, 0.8, 0.8, 1, "pink"))
b.both("fang", "head", (1.6, 6, -11), (1, 2.6, -12, 1.2, 4, 1.2, "facet"), rot=(-14, 0, 0))
for i, (x, y, z, h, a, c) in enumerate(((0, 10, 1, 13, 0, 0), (3, 10, -2, 9, 18, 24), (-3, 10, -1, 10, 14, -26), (2, 10, 5, 8, -28, 16), (-2, 10, 5, 7, -30, -14))):
    b.bone("spike%d" % i, "body", (x, y, z), (x - 1.5, y, z - 1.5, 3, h, 3, "facet"), (x - 0.5, y, z - 0.5, 1, h - 2, 1, "pink"), rot=(a, 0, -c))
for i, z in enumerate((-4, -1, 2, 5)):
    b.both("leg%d" % i, "body", (5, 8, z), (5, 7.4, z - 0.8, 7, 1.6, 1.6, "violet"), rot=(0, (30, 10, -12, -32)[i], 18))
    b.both("foot%d" % i, "leg%d_" % i, (12, 8.2, z), (11.2, -2.4, z - 0.8, 1.6, 11, 1.6, "facet"), rot=(0, 0, -20))
b.anim("idle", 2.6, True, 8, body=(None, lambda t: (0, 0.5 * math.sin(2 * math.pi * t), 0)), fang_l=rx(wave(10, 0, 2)), fang_r=rx(wave(10, 0.2, 2)))
b.anim("walk", 0.5, True, 8, **{"leg%d_%s" % (i, s): (lambda t, p=(i + (s == "l")) * 0.5, k=(1 if s == "l" else -1): (0, 20 * math.sin(2 * math.pi * (t + p)), k * 16 * max(0, -k * math.cos(2 * math.pi * (t + p)))), None) for i in range(4) for s in "lr"})
b.anim("attack", 0.5, False, 6, body=rx(keys((0, 0), (0.35, -24), (0.6, 14), (1, 0))), leg0_l=rx(keys((0, 0), (0.35, -50), (0.6, 20), (1, 0))), leg0_r=rx(keys((0, 0), (0.35, -50), (0.6, 20), (1, 0))))

b = beast("rime_stalker", "Rime Stalker", (0.9, 2.7), ("DAEAF4", "3E5A76"))
b.bone("body", None, (0, 26, 0), (-5, 24, -3.5, 10, 13, 7, "rime"), (-3, 21, -2, 6, 5, 4, "blueskin"), (-7, 33, -4, 14, 5, 8, "rime"))
b.bone("neck", "body", (0, 37, -1), (-1.5, 36, -3, 3, 5, 3, "blueskin"), rot=(20, 0, 0))
b.bone("head", "neck", (0, 40, -2), (-3, 39, -6, 6, 8, 6, "blueskin"), (-3.6, 43, -5, 7.2, 5, 6.4, "rime"), (0.9, 42, -6.4, 1.2, 1.8, 1, "cold"), (-2.1, 42, -6.4, 1.2, 1.8, 1, "cold"), (-1.5, 39.5, -6.2, 3, 1.4, 1, "tooth"), rot=(-14, 0, 0))
b.both("horn", "head", (2, 47, -2), (1.4, 46.6, -2.8, 1.6, 9, 1.6, "glass"), rot=(18, 0, -18))
b.both("arm", "body", (6.5, 36, 0), (5.5, 24, -1.5, 3, 13, 3, "rime"))
b.both("fore", "arm_", (7, 24.5, 0), (5.8, 11, -1.2, 2.4, 14, 2.4, "blueskin"))
b.both("claw", "fore_", (7, 11, 0), (5.2, 5, -1.8, 1, 6.6, 1, "glass"), (6.6, 4, -2.2, 1, 7.6, 1, "glass"), (8, 5, -1.8, 1, 6.6, 1, "glass"))
b.both("leg", "body", (2.6, 23, 0), (1, 12, -1.6, 3.2, 12, 3.2, "rime"))
b.both("shin", "leg_", (2.6, 12, 0), (1.4, 0, -1.2, 2.4, 12.4, 2.4, "blueskin"), (0.8, 0, -4, 3.6, 1.6, 5, "blueskin"))
b.anim("idle", 4.0, True, 8, body=(None, lambda t: (0, 0.3 * math.sin(2 * math.pi * t), 0)), head=rz(wave(5)), arm_l=rx(wave(3)), arm_r=rx(wave(-3)))
b.anim("walk", 1.0, True, 8, leg_l=rx(wave(34)), leg_r=rx(wave(34, 0.5)), shin_l=rx(lambda t: 26 * max(0.0, -math.cos(2 * math.pi * t))), shin_r=rx(lambda t: 26 * max(0.0, math.cos(2 * math.pi * t))), arm_l=rx(lambda t: -46 + 10 * math.sin(2 * math.pi * t)), arm_r=rx(lambda t: -46 - 10 * math.sin(2 * math.pi * t)), fore_l=rx(lambda t: -26), fore_r=rx(lambda t: -26), body=rx(lambda t: 12))
b.anim("special", 1.0, "hold_on_last_frame", 2, arm_l=rx(lambda t: -70), arm_r=rx(lambda t: -40), fore_l=rx(lambda t: -30), fore_r=rx(lambda t: -60), head=rz(lambda t: 14), leg_l=rx(lambda t: -16), leg_r=rx(lambda t: 14))
b.anim("attack", 0.5, False, 6, arm_l=rx(keys((0, -40), (0.35, -150), (0.6, -20), (1, 0))), arm_r=rx(keys((0, -40), (0.45, -140), (0.7, -20), (1, 0))))

b = beast("dustmaw", "Dustmaw", (1.6, 1.5), ("AA7E4C", "A04444"))
b.bone("root", None, (0, 0, 0))
b.bone("body", "root", (0, 9, 0), (-8, 2, -8, 16, 14, 14, "dune"), (-6.5, 1, -7, 13, 2, 12, "throat"))
b.bone("maw", "body", (0, 9, -8), (-7, 3, -12, 14, 12, 5, "throat"))
for i in range(4):
    a = math.pi / 4 + math.pi / 2 * i
    x, y = math.cos(a), math.sin(a)
    b.bone("petal%d" % i, "maw", (6 * x, 9 + 6 * y, -11), (6 * x - 4, 9 + 6 * y - 4, -19, 8, 8, 3, "dune"), (6 * x - 3, 9 + 6 * y - 3, -16.4, 6, 6, 5, "throat"), (6 * x - 3.5, 9 + 6 * y - 3.5, -21, 7, 7, 2, "tooth", 1), rot=(8 * y, -8 * x, 0))
b.bone("seg_1", "body", (0, 9, 6), (-7, 2.4, 5, 14, 12.6, 13, "dune"))
b.bone("seg_2", "seg_1", (0, 9, 17), (-5.6, 3, 16, 11.2, 10.4, 13, "dune"))
b.bone("seg_3", "seg_2", (0, 9, 28), (-4, 4, 27, 8, 7.4, 12, "dune"))
b.bone("sting", "seg_3", (0, 8, 38), (-1.6, 5.4, 37, 3.2, 4, 7, "horn"))
b.both("frill", "body", (8, 12, -4), (7.6, 8, -7, 6, 8, 1.4, "dune"), rot=(0, -36, 0))
b.anim("idle", 3.0, True, 8, seg_1=ry(wave(8)), seg_2=ry(wave(12, -0.12)), seg_3=ry(wave(16, -0.24)), **{"petal%d" % i: (lambda t, i=i: (5 * math.sin(2 * math.pi * (t * 2 + i / 4)), 0, 0), None) for i in range(4)})
b.anim("walk", 1.0, True, 8, seg_1=ry(wave(16)), seg_2=ry(wave(22, -0.12)), seg_3=ry(wave(26, -0.24)), body=ry(wave(-8)))
b.anim("special", 0.6, "hold_on_last_frame", 6, root=(None, lambda t: (0, -26 * t, 0)))
b.anim("attack", 0.6, False, 8, body=rx(keys((0, 0), (0.4, -34), (0.65, 16), (1, 0))),
       **{"petal%d" % i: (lambda t, x=math.cos(math.pi / 4 + math.pi / 2 * i), y=math.sin(math.pi / 4 + math.pi / 2 * i): (-46 * y * math.sin(math.pi * t), 46 * x * math.sin(math.pi * t), 0), None) for i in range(4)})

b = beast("lantern_moth", "Lantern Moth", (1.1, 0.9), ("AE9868", "F8BC48"), scale=1.5)
b.bone("body", None, (0, 7, 0), (-2.5, 5, -4, 5, 5, 7, "moth"), (-3.2, 6, -5, 6.4, 5, 4, "moth"))
b.bone("head", "body", (0, 8, -5), (-2, 6, -8, 4, 4, 3.4, "moth"), (1.4, 7.4, -8.4, 1.4, 1.6, 1.4, "abyss"), (-2.8, 7.4, -8.4, 1.4, 1.6, 1.4, "abyss"))
b.both("plume", "head", (1, 10, -7), (0.6, 9.6, -13, 0.8, 0.8, 7, "moth"), (-0.6, 9.8, -13, 3.2, 0.4, 5, "wing"), rot=(-34, -24, 0))
b.bone("lamp", "body", (0, 7, 3), (-2.2, 4.4, 2.6, 4.4, 4.6, 7, "eyespot"), (-1.4, 5, 9, 2.8, 3, 2, "moth"), rot=(-14, 0, 0))
b.both("wing", "body", (2.4, 9.4, -3), (2.4, 9.2, -9, 15, 0.4, 11, "wing"), (9, 9.7, -6, 4, 0.4, 4, "eyespot"), rot=(0, 10, 0))
b.both("hind", "body", (2.4, 9, 1), (2.4, 8.8, 0, 11, 0.4, 10, "wing"), (7, 9.3, 4, 2.4, 0.4, 2.4, "eyespot"), rot=(0, -12, 0))
b.anim("idle", 0.9, True, 8, wing_l=rz(wave(44)), wing_r=rz(wave(-44)), hind_l=rz(wave(36, -0.12)), hind_r=rz(wave(-36, -0.12)), body=(None, lambda t: (0, -1.4 * math.sin(2 * math.pi * t), 0)), lamp=rx(wave(8)))
b.anims["walk"] = b.anims["idle"]

b = beast("mirehorn", "Mirehorn", (2.0, 2.4), ("564A32", "52843A"), scale=1.25)
b.bone("body", None, (0, 21, 0), (-8, 15, -13, 16, 15, 24, "peat"), (-7, 28, -13, 14, 6, 13, "peat"), (-6.5, 33.6, -12, 13, 2, 11, "fern"), (-6, 30, 0, 12, 2, 11, "fern"), (-8.6, 9, -12, 1, 9, 21, "peat", 1), (7.6, 9, -12, 1, 9, 21, "peat", 1))
b.bone("neck", "body", (0, 25, -12), (-4, 19, -20, 8, 11, 9, "peat"), (-3, 12, -19, 6, 8, 1, "peat", 1))
b.bone("head", "neck", (0, 25, -19), (-4, 18, -29, 8, 9, 11, "peat"), (-3, 16.6, -34, 6, 6, 6, "horn"), (3.6, 23.4, -26, 1, 1.6, 2, "abyss"), (-4.6, 23.4, -26, 1, 1.6, 2, "abyss"), rot=(12, 0, 0))
b.both("ear", "head", (4, 25, -20), (4, 24, -21, 5, 1.4, 3, "peat"), rot=(0, 0, -20))
b.both("antler", "head", (3, 27, -22), (3, 26, -23, 9, 2.4, 2.4, "bark"), (10, 26, -23, 2.4, 10, 2.4, "bark"), rot=(0, 12, 10))
b.both("palm", "antler_", (11, 35, -22), (8, 34, -27, 10, 2, 11, "bark"), (8.4, 36, -26.4, 9, 2.4, 10, "fern"), (15, 35.4, -29, 2, 6, 2, "bark"), (9, 35.4, -29.6, 2, 5, 2, "bark"), (13, 38, -21, 2.4, 2.4, 2.4, "bloom"), rot=(0, 0, -10))
b.bone("tail", "body", (0, 28, 11), (-1.4, 20, 10.6, 2.8, 9, 2, "peat"), rot=(14, 0, 0))
legs(b, -8, 7.5, 5, 16, "peat", wide=5, foot="bark", knee=8)
b.anim("idle", 4.0, True, 8, neck=(lambda t: (18 + 14 * math.sin(2 * math.pi * t), 0, 0), None), head=ry(wave(8, 0, 2)), ear_l=rz(wave(14, 0, 3)), ear_r=rz(wave(-14, 0, 3)), tail=rz(wave(14, 0, 2)))
walks(b, 22, 1.2, 18)
b.anim("attack", 0.7, False, 6, neck=rx(keys((0, 0), (0.35, 34), (0.6, -28), (1, 0))))

# what each leaves: (item, least, most, chance)
g.LEAVES.clear()
g.LEAVES.update({
    "void_ray": [("minecraft:phantom_membrane", 2, 5, 1), ("minecraft:ender_pearl", 1, 2, 0.5)],
    "nebula_strider": [("minecraft:glowstone_dust", 4, 12, 1), ("minecraft:amethyst_shard", 2, 6, 1), ("minecraft:echo_shard", 1, 1, 0.15)],
    "hull_leech": [("minecraft:iron_nugget", 3, 9, 1), ("minecraft:copper_ingot", 1, 3, 0.5)],
    "vapor_hound": [("minecraft:wind_charge", 1, 3, 1), ("minecraft:bone", 1, 2, 1)],
    "cloudback": [("minecraft:cod", 6, 14, 1), ("minecraft:heart_of_the_sea", 1, 1, 0.1)],
    "shard_skitterer": [("minecraft:amethyst_shard", 2, 5, 1), ("minecraft:string", 0, 2, 1), ("minecraft:spider_eye", 1, 1, 0.4)],
    "rime_stalker": [("minecraft:packed_ice", 2, 5, 1), ("minecraft:lapis_lazuli", 2, 6, 0.6), ("minecraft:diamond", 1, 1, 0.08)],
    "dustmaw": [("minecraft:leather", 2, 4, 1), ("minecraft:raw_gold", 1, 4, 0.6), ("minecraft:bone_block", 1, 2, 0.5)],
    "lantern_moth": [("minecraft:glow_berries", 1, 4, 1), ("minecraft:string", 1, 3, 1)],
    "mirehorn": [("minecraft:leather", 2, 5, 1), ("minecraft:beef", 3, 6, 1), ("minecraft:moss_block", 1, 4, 1)],
})


def main():
    lang = {}
    for b in g.BEASTS:
        geo, anims, img, glow = g.make(b)
        g.write(f"{ASSETS}/geckolib/models/entity/{b.name}.geo.json", geo)
        g.write(f"{ASSETS}/geckolib/animations/entity/{b.name}.animation.json", anims)
        img.save(f"{ASSETS}/textures/entity/{b.name}.png")
        if glow.getbbox():
            glow.save(f"{ASSETS}/textures/entity/{b.name}_glowmask.png")
        os.makedirs(f"{ASSETS}/textures/item/outer", exist_ok=True)
        g.egg(b).save(f"{ASSETS}/textures/item/outer/{b.name}_spawn_egg.png")
        g.write(f"{ASSETS}/models/item/outer/{b.name}_spawn_egg.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"{NS}:item/outer/{b.name}_spawn_egg"}})
        g.write(f"{ASSETS}/items/{b.name}_spawn_egg.json", {"model": {"type": "minecraft:model", "model": f"{NS}:item/outer/{b.name}_spawn_egg"}})
        g.loot(b)
        lang[f"entity.{NS}.{b.name}"] = b.title
        lang[f"item.{NS}.{b.name}_spawn_egg"] = b.title + " Spawn Egg"
    lang[f"message.{NS}.void_ray.ride"] = "Look where you'd like to go. Sneak to let go."
    g.write(f"{ASSETS}/lang/parts/outer-beasts.json", lang)
    print(len(g.BEASTS), "beasts")


if __name__ == "__main__":
    if len(sys.argv) > 1 and sys.argv[1] == "look":
        g.look(sys.argv[2], sys.argv[3:])
    else:
        main()

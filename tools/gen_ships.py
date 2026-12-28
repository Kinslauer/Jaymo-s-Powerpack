"""The other ships' skins and cube tables: textures/entity/ship_<name>.png and the table in ShipModels.java.

All of them are the Tinkerer's work, as the pod is (Andy, 2026-12-26: "The new ships are all still tinkerer design, just he made
them over the several thousand years he spent in the future, and distributed them to different factions"): brass collars, riveted
copper, a clock's care with the joints, whoever flies them now.
  dart     one seat, two guns in a forked nose, wings raked forward and down to tall tips
  mule     a long spine with a cab at the front, crates slung along it, two great engines
  raider   the raiders' hunter: red plate, a grin of tusks, fire behind
  cutter   the Patrol's: white and teal, a bar of red and blue lamps on its roof
  drop     a strike team's: a steel shell on four thrusters that falls feet first and opens on every side (four soldiers)
  lander   the raiders': the same, broader and in their colours, tusks at its corners (half a dozen)

The Dart and the Mule are built from the same slots as the pod (PodPart), so their pieces have the pod's names (keel, fin_l,
fin_r, fin_b, bell, tank, plate_f/r/b/l, canopy, canopy_low, mast, mast_lit); the Mule's crates are crate_0 to crate_3, drawn as
its hold fills. The others are drawn whole (one piece, hull) with what glows apart (glow); a drop pod's
four sides (door_f, door_b, door_r, door_l) are apart too, as they fall open about their feet (PodLook's hinge).

Sizes are pixels (16 to the block) in the ship's own size; heights above its feet; x its right, z its front. A box may be swept
about y and tilted about z (radians), about the inner lower front edge, as a wing is. Run from the repository root:
    python -I tools/gen_ships.py [--preview DIR]
"""
import math
import random
import sys

from PIL import Image

OUT = "src/main/resources/assets/jaymospowers/textures/entity/ship_%s.png"
JAVA = "src/client/java/com/jaymospowers/client/power/zfighter/pod/ShipModels.java"
SHEET = 256

WHITE, DARK, BRASS, RED = (217, 218, 222), (69, 71, 79), (176, 130, 58), (181, 67, 47)
YELLOW, GLASS, GLOW, COPPER, BLACK = (207, 190, 43), (112, 168, 222), (143, 240, 255), (192, 113, 74), (44, 45, 51)
STEEL, CREAM, WOOD, LAMP = (77, 125, 151), (233, 223, 198), (138, 106, 69), (255, 226, 110)
BONE, BLOOD, CLOT, AMBER, EMBER = (216, 201, 166), (110, 30, 34), (74, 30, 34), (232, 145, 60), (255, 122, 58)
GUN = (96, 101, 110)
TEAL, SIREN_R, SIREN_B, SCORCH = (47, 143, 140), (255, 106, 90), (106, 184, 255), (52, 42, 38)
MATERIALS = {k.lower(): v for k, v in dict(globals()).items() if isinstance(v, tuple) and len(v) == 3}
#: how a material is worked: riveted plate, planks, glass, or a light (flat and bright)
PLANKS, GLASSY, LIGHTS = {"wood"}, {"glass", "amber"}, {"glow", "lamp", "ember", "siren_r", "siren_b"}


def both(rows):
    out = []
    for part, mat, x, y, z, w, h, d, *turn in rows:
        r, t = turn if turn else (0, 0)
        name = part
        out.append((name.replace("*", "r"), mat, x, y, z, w, h, d, r, t))
        out.append((name.replace("*", "l"), mat, -x - w, y, z, w, h, d, -r, -t))
    return out


def turned(rows):
    """Each box four times over, a quarter turn at a time: what stands at a pod's four corners or sides."""
    out = []
    for part, mat, x, y, z, w, h, d in rows:
        for _ in range(4):
            out.append((part, mat, x, y, z, w, h, d))
            x, z, w, d = z, -x - w, d, w
    return out


def doors(wide, high, out, mat, stripe, bars):
    """A drop pod's four sides, each a panel with its inside, a band of colour and slits of light."""
    rows = []
    for name, side in (("door_f", 0), ("door_r", 1), ("door_b", 2), ("door_l", 3)):
        boxes = [(mat, -wide / 2, 8, out - 3, wide, high, 3), (stripe, -wide / 2, 13, out - 0.4, wide, 4, 1),
                 ("dark", -wide / 2 + 3, 8 + high - 14, out - 0.4, wide - 6, 9, 1),
                 *[("ember" if mat == "blood" else "glow", x, 8 + high - 11.5, out + 0.2, 5, 3, 1) for x in bars],
                 ("dark", -wide / 2 + 2, 12, out - 3.6, wide - 4, high - 8, 1)]
        for m, x, y, z, w, h, d in boxes:
            for _ in range(side):
                x, z, w, d = z, -x - w, d, w
            rows.append((name, m, x, y, z, w, h, d))
    return rows


SHIPS = {
    "dart": [
        ("keel", "steel", -5, 6, -22, 10, 11, 34), ("keel", "dark", -3, 14, 12, 6, 3, 6), ("keel", "dark", -3.5, 15, -6, 7, 9, 2),
        *both([("keel", "dark", 4, 0, -14, 2, 7, 3), ("keel", "dark", 6, 0, 18, 2, 7, 3), ("keel", "steel", 5, 8, -8, 5, 7, 40)]),
        ("tank", "brass", -7, 7, -28, 14, 12, 7),
        ("bell", "black", -5, 9, -31, 10, 8, 3), ("bell", "glow", -4, 10, -32, 8, 6, 1),
        # the two guns, in brass muzzles at the ends of the fork
        *both([("plate_f", "brass", 6, 9, 32, 3, 4, 5), ("plate_f", "black", 6.5, 10, 37, 2, 2, 8)]),
        ("plate_f", "steel", -5, 9, 12, 10, 5, 4),
        ("plate_r", "cream", 5.5, 15, -8, 4, 1, 34), ("plate_l", "cream", -9.5, 15, -8, 4, 1, 34),
        ("plate_b", "cream", -6, 11, -22, 12, 3, 16), ("plate_b", "steel", -3, 17, -22, 6, 5, 18),
        *both([("fin_*", "steel", 9, 11, -24, 30, 2, 13, -.4, -.2), ("fin_*", "brass", 10, 11.5, -13, 28, 2, 3, -.4, -.2),
               ("fin_*", "cream", 35, 0, -8, 2, 9, 20)]),
        ("fin_b", "cream", -1, 21, -26, 2, 9, 12), ("mast", "brass", -1, 28, -28, 2, 3, 12), ("mast_lit", "lamp", -1, 31, -24, 2, 1, 2),
        ("canopy_low", "glass", -4, 17, -5, 8, 4, 18),
        ("canopy", "glass", -4, 17, -5, 8, 4, 18), ("canopy", "glass", -3.5, 21, -4, 7, 4, 12),
        ("gash_f", "scorch", -3, 10, 15.5, 5, 3, 1), ("gash_b", "scorch", -2, 18, -22.5, 4, 3, 1),
        ("gash_r", "scorch", 9.5, 9, 2, 1, 4, 8), ("gash_l", "scorch", -10.5, 10, 8, 1, 4, 8),
        *[(f"grade_{g}", "brass", x, 2, -14.5, 3, 1, 4) for g, x in ((1, 3.5), (1, -6.5))],
        *[(f"grade_{g}", "brass", x, 4, -14.5, 3, 1, 4) for g, x in ((2, 3.5), (2, -6.5))],
        *[(f"grade_{g}", "brass", x, 2, 17.5, 3, 1, 4) for g, x in ((3, 5.5), (3, -8.5))]],
    "mule": [
        ("keel", "dark", -5, 9, -42, 10, 8, 78), ("keel", "dark", -11, 8, 30, 22, 3, 18),
        *both([("keel", "dark", 8, 0, 34, 3, 9, 4), ("keel", "dark", 10, 0, -30, 3, 8, 4), ("keel", "wood", 2, 11, 43, 7, 2, 7),
               ("keel", "wood", 2, 11, 33, 7, 2, 7)]),
        ("tank", "brass", -6, 3, -16, 12, 6, 30), ("tank", "red", -6.5, 2.5, -4, 13, 7, 5),
        *both([("plate_*", "dark", 5, 11, 6, 18, 3, 20), ("plate_*", "dark", 5, 11, -17, 18, 3, 20), ("plate_*", "brass", 22, 10, 4, 1, 5, 22)]),
        ("plate_f", "white", -13, 7, 50, 26, 14, 4), ("plate_f", "yellow", -13.5, 10, 50.5, 27, 3, 4), ("plate_f", "white", -7, 6, 54, 14, 6, 4),
        *both([("plate_f", "white", 11, 7, 30, 2, 14, 20), ("plate_f", "yellow", 11.5, 10, 32, 2, 3, 16), ("plate_f", "lamp", 9, 15, 54, 3, 3, 1)]),
        ("plate_b", "white", -13, 7, 28, 26, 14, 2), ("plate_b", "white", -9, 28, 30, 18, 2, 12),
        ("canopy_low", "glass", -12, 21, 30, 24, 2, 21),
        ("canopy", "glass", -11, 21, 30, 22, 7, 20),
        ("fin_b", "dark", -2, 17, -20, 4, 12, 3), ("fin_b", "brass", -3, 29, -21, 6, 2, 5),
        ("mast", "dark", 6, 30, 34, 2, 6, 2), ("mast", "brass", 5, 36, 33, 4, 1, 4), ("mast_lit", "lamp", 6, 37, 34, 2, 2, 2),
        *both([("fin_*", "white", 7, 6, -50, 16, 17, 26), ("fin_*", "yellow", 6.5, 5.5, -38, 17, 18, 5), ("fin_*", "copper", 9, 8, -25, 12, 13, 5),
               ("bell", "brass", 9, 8, -54, 12, 13, 4), ("bell", "glow", 10, 9, -55, 10, 11, 1)]),
        ("crate_0", "copper", 6, 14, 6, 16, 14, 20), ("crate_1", "wood", -22, 14, 6, 16, 14, 20),
        ("crate_2", "wood", 6, 14, -17, 16, 14, 20), ("crate_3", "copper", -22, 14, -17, 16, 14, 20),
        ("gash_f", "scorch", -9, 11, 53.6, 8, 6, 1), ("gash_b", "scorch", 2, 10, 27.5, 8, 7, 1),
        ("gash_r", "scorch", 22.6, 10, 8, 1, 5, 10), ("gash_l", "scorch", -23.6, 10, 12, 1, 5, 10),
        *[(f"grade_{g}", "brass", x, y, 33.5, 4, 1, 5) for g, y in ((1, 2), (2, 4), (3, 6)) for x in (7.5, -11.5)]],
    "raider": [
        ("hull", "blood", -7, 8, -24, 14, 12, 36), ("hull", "clot", -5, 20, -20, 10, 5, 24), ("hull", "clot", -5, 10, 12, 10, 8, 12),
        ("hull", "amber", -4, 17, 2, 8, 6, 12), ("hull", "black", -9, 6, -30, 18, 15, 7), ("glow", "ember", -6, 9, -32, 12, 9, 2),
        ("hull", "blood", -1.5, 25, -22, 3, 12, 14), ("hull", "brass", -9.5, 5.5, -26, 19, 16, 2),
        *both([("hull", "blood", 7, 10, -20, 14, 6, 16), ("hull", "clot", 19, 8, -22, 6, 10, 24), ("hull", "bone", 20, 9, 2, 5, 7, 14),
               ("hull", "bone", 17, 9, 14, 5, 6, 12), ("hull", "bone", 13, 10, 24, 5, 4, 10), ("hull", "bone", 10, 11, 32, 4, 2, 7),
               ("hull", "clot", 22, 18, -18, 3, 9, 12), ("hull", "black", 6, 0, -10, 3, 8, 4), ("hull", "brass", 18.5, 7.5, 0, 7, 11, 2)])],
    "cutter": [
        ("hull", "white", -8, 7, -28, 16, 12, 56), ("hull", "teal", -8.5, 10, -26, 17, 4, 50), ("hull", "white", -6, 9, 28, 12, 8, 8),
        ("hull", "glass", -6, 19, 4, 12, 7, 18), ("hull", "white", -6, 19, -22, 12, 6, 24), ("hull", "dark", -10, 25, -10, 20, 3, 5),
        ("siren_l", "siren_r", -10, 28, -9.5, 8, 3, 4), ("siren_r", "siren_b", 2, 28, -9.5, 8, 3, 4),
        ("hull", "dark", -9, 6, -32, 18, 14, 5), ("glow", "glow", -6, 9, -33, 12, 8, 1), ("hull", "brass", -8.5, 6.5, -20, 17, 13, 2),
        *both([("hull", "white", 8, 9, -22, 20, 3, 16, 0, .18), ("hull", "teal", 27, 11, -25, 3, 8, 22), ("hull", "white", 9, 4, 2, 5, 6, 22),
               ("hull", "black", 10, 5, 24, 3, 3, 8), ("hull", "dark", 5, 0, -12, 3, 7, 4), ("hull", "dark", 5, 0, 14, 3, 7, 4)])],
    "drop": [
        ("hull", "dark", -14, 6, -14, 28, 3, 28), ("hull", "black", -9, 3, -9, 18, 3, 18),
        # four thrusters under it, and the feet it lands on
        *turned([("hull", "brass", 4, 2, 4, 8, 4, 8), ("hull", "black", 5, 0, 5, 6, 2, 6), ("glow", "glow", 6, -.5, 6, 4, 1, 4),
                 ("hull", "black", 12, 0, 12, 5, 7, 5), ("hull", "dark", 11, 8, 11, 4, 40, 4), ("hull", "yellow", 10.5, 9, 10.5, 5, 3, 5),
                 ("hull", "brass", 10.5, 43, 10.5, 5, 3, 5), ("hull", "gun", 14, 26, 14, 3, 26, 3), ("hull", "yellow", 13.8, 47, 13.8, 3.5, 2, 3.5)]),
        # inside: a post down the middle with a harness and a lamp on each side of it
        ("hull", "dark", -4, 9, -4, 8, 39, 8),
        *turned([("hull", "black", -4.5, 14, 4, 9, 20, 2), ("hull", "yellow", -3, 16, 5.6, 1, 14, 1), ("hull", "yellow", 2, 16, 5.6, 1, 14, 1),
                 ("glow", "lamp", -2, 38, 3.6, 4, 2, 1)]),
        ("hull", "gun", -15, 48, -15, 30, 4, 30), ("hull", "dark", -12, 52, -12, 24, 5, 24), ("hull", "gun", -9, 57, -9, 18, 5, 18), ("hull", "dark", -5, 62, -5, 10, 4, 10),
        ("glow", "siren_r", -1.5, 66, -1.5, 3, 2, 3),
        *doors(22, 40, 15, "gun", "yellow", (-7.5, 2.5))],
    "lander": [
        ("hull", "black", -22, 6, -22, 44, 3, 44), ("hull", "dark", -15, 3, -15, 30, 3, 30),
        *turned([("hull", "brass", 8, 2, 8, 11, 4, 11), ("hull", "black", 9.5, 0, 9.5, 8, 2, 8), ("glow", "ember", 10.5, -.5, 10.5, 6, 1, 6),
                 ("hull", "clot", 20, 0, 20, 5, 8, 5), ("hull", "blood", 17, 8, 17, 6, 42, 6), ("hull", "brass", 16.5, 9, 16.5, 7, 3, 7),
                 # a tusk up each corner, and out past the roof
                 ("hull", "bone", 22, 26, 22, 4, 16, 4), ("hull", "bone", 23, 42, 23, 4, 12, 4), ("hull", "bone", 22, 54, 22, 3, 8, 3), ("hull", "brass", 21.5, 30, 21.5, 5, 2, 5)]),
        ("hull", "clot", -6, 9, -6, 12, 41, 12),
        *turned([("hull", "black", -12, 13, 6, 10, 22, 2), ("hull", "black", 2, 13, 6, 10, 22, 2), ("glow", "ember", -3, 40, 5.6, 6, 2, 1)]),
        ("hull", "blood", -23, 50, -23, 46, 5, 46), ("hull", "clot", -17, 55, -17, 34, 5, 34), ("hull", "black", -11, 60, -11, 22, 4, 22),
        ("hull", "blood", -2, 60, -20, 4, 9, 40),
        *doors(34, 42, 23, "blood", "bone", (-11, 6))],
}


def ceil(v):
    return int(-(-v // 1))


def foot(c):
    w, h, d = (max(1, ceil(v)) for v in c[5:8])
    return 2 * d + 2 * w, d + h


def pack(cubes, sheet_w):
    """Boxes of one size and look share one area. The sheet's height is what it comes to, rounded up to a power of two."""
    spots, x, y, shelf = {}, 0, 0, 0
    for c in sorted(cubes, key=lambda c: (-foot(c)[1], -foot(c)[0], c[1])):
        key = (c[1],) + tuple(max(1, ceil(v)) for v in c[5:8])
        if key in spots:
            continue
        fw, fh = foot(c)
        if x + fw > sheet_w:
            x, y, shelf = 0, y + shelf, 0
        spots[key] = (x, y)
        x += fw
        shelf = max(shelf, fh)
    high = 32
    while high < y + shelf:
        high *= 2
    return spots, high


def shade(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c)


def paint_face(img, rng, x, y, w, h, mat, light):
    base = MATERIALS[mat]
    lamp, glass, planks = mat in LIGHTS, mat in GLASSY, mat in PLANKS
    for j in range(h):
        for i in range(w):
            k = light if not lamp else 1.0
            edge = i in (0, w - 1) or j in (0, h - 1)
            if lamp:
                # brightest in the middle
                off = max(abs(i - (w - 1) / 2) / max(1, w / 2), abs(j - (h - 1) / 2) / max(1, h / 2))
                k = 1.12 - 0.35 * off * off
                a = 255
            elif glass:
                k *= 0.8 if edge else 1.12 if (i + j) % 9 in (2, 3) else 1.0
                a = 255 if edge else 185
            else:
                a = 255
                k *= rng.uniform(0.95, 1.05)
                # a plate worn lighter to the top, grimed to the foot
                k *= 1.04 - 0.12 * j / max(1, h - 1)
                if planks:
                    k *= 0.72 if j % 5 == 4 else 1.0
                    k *= 0.86 if edge else 1.0
                else:
                    if edge:
                        k *= 0.8
                    elif w > 12 and i % 10 == 9 or h > 14 and j % 9 == 8:
                        k *= 0.84
                    elif w > 6 and h > 5 and i % 10 in (1, 7) and j in (1, h - 2):
                        # rivets
                        k *= 1.28
            img.putpixel((x + i, y + j), shade(base, k) + (a,))


def draw(name, cubes):
    spots, high = pack(cubes, SHEET)
    img = Image.new("RGBA", (SHEET, high), (0, 0, 0, 0))
    rng = random.Random(name)
    for (mat, w, h, d), (u, v) in spots.items():
        for fx, fy, fw, fh, light in ((u + d, v, w, d, 1.12), (u + d + w, v, w, d, 0.62), (u, v + d, d, h, 0.9), (u + d, v + d, w, h, 0.84),
                                      (u + d + w, v + d, d, h, 0.9), (u + 2 * d + w, v + d, w, h, 1.0)):
            paint_face(img, rng, fx, fy, fw, fh, mat, light)
    return img, spots, high


def euler(r, t):
    """Tilt about z, then sweep about y (y up), as the one z-y-x turn a ModelPart makes (y down)."""
    cr, sr, ct, st = math.cos(r), math.sin(r), math.cos(t), math.sin(t)
    ry = [[cr, 0, sr], [0, 1, 0], [-sr, 0, cr]]
    rz = [[ct, -st, 0], [st, ct, 0], [0, 0, 1]]
    m = [[sum(ry[i][k] * rz[k][j] for k in range(3)) * (-1 if (i == 1) != (j == 1) else 1) for j in range(3)] for i in range(3)]
    return math.atan2(m[2][1], m[2][2]), math.asin(-m[2][0]), math.atan2(m[1][0], m[0][0])


def rows(cubes, spots):
    """{part, u, v, x, y, z, w, h, d} and, for a turned box, its pivot and its three turns (the box then from the pivot)."""
    out = []
    for part, mat, x, y0, z, w, h, d, *turn in cubes:
        u, v = spots[(mat,) + tuple(max(1, ceil(q)) for q in (w, h, d))]
        r, t = turn if turn else (0, 0)
        y = -(y0 + h)
        if r or t:
            px, py, pz = (x + w if x < 0 else x), -y0, z + d
            a, b, c = euler(r, t)
            out.append((part, u, v, x - px, y - py, z - pz, w, h, d, px, py, pz, a, b, c))
        else:
            out.append((part, u, v, x, y, z, w, h, d))
    return out


def num(v):
    return ("%.4f" % v).rstrip("0").rstrip(".") + "F" if not isinstance(v, str) else v


def table(name, lines, high):
    body = ['\t\tship("%s", %d, new Object[][] {' % (name, high)]
    body += ['\t\t\t{"%s", %d, %d, %s},' % (row[0], row[1], row[2], ", ".join(num(q) for q in row[3:])) for row in lines]
    return "\n".join(body) + "\n\t\t});"


def main():
    tables = []
    for name, cubes in SHIPS.items():
        img, spots, high = draw(name, cubes)
        img.save(OUT % name)
        lines = rows(cubes, spots)
        tables.append(table(name, lines, high))
        if "--preview" in sys.argv:
            preview(name, img, lines, sys.argv[sys.argv.index("--preview") + 1])
        print(name, len(cubes), "boxes,", SHEET, "x", high)
    src = open(JAVA).read()
    a = src.index("// ships:start") + len("// ships:start\n")
    b = src.index("\t\t// ships:end")
    open(JAVA, "w", newline="\n").write(src[:a] + "\n".join(tables) + "\n" + src[b:])


def preview(name, img, lines, where):
    """The table drawn as the game would lay it out, from two sides, to look at."""
    import numpy as np
    tex = np.asarray(img).astype(float)
    out = []
    for yaw, pitch in ((0.7, 0.45), (3.7, 0.3), (0.0, 0.0), (1.5708, 0.0), (0.0, 1.5)):
        W, H, S = 420, 320, 3.6
        zb, pic = np.full((H, W), -1e9), np.zeros((H, W, 3)) + (24, 26, 38)
        for alpha in (False, True):
            for row in lines:
                if row[0].startswith(("gash", "canopy_low")):
                    continue
                u, v, x, y, z, w, h, d = row[1:9]
                W3, H3, D3 = ceil(w), ceil(h), ceil(d)
                n = 4
                def grid(fw, fh):
                    a, b = np.meshgrid((np.arange(fw * n) + .5) / n, (np.arange(fh * n) + .5) / n)
                    return a.ravel(), b.ravel()
                faces = [((u + D3, v + D3), (W3, H3), lambda a, b: (x + a * w / W3, y + b * h / H3, z + 0 * a)),
                         ((u + 2 * D3 + W3, v + D3), (W3, H3), lambda a, b: (x + w - a * w / W3, y + b * h / H3, z + d + 0 * a)),
                         ((u, v + D3), (D3, H3), lambda a, b: (x + 0 * a, y + b * h / H3, z + d - a * d / D3)),
                         ((u + D3 + W3, v + D3), (D3, H3), lambda a, b: (x + w + 0 * a, y + b * h / H3, z + a * d / D3)),
                         ((u + D3, v), (W3, D3), lambda a, b: (x + a * w / W3, y + 0 * a, z + d - b * d / D3)),
                         ((u + D3 + W3, v), (W3, D3), lambda a, b: (x + a * w / W3, y + h + 0 * a, z + d - b * d / D3))]
                for (fu, fv), (fw, fh), at in faces:
                    a, b = grid(fw, fh)
                    p = np.stack([np.broadcast_to(q, a.shape) for q in at(a, b)])
                    if len(row) > 9:
                        px, py, pz, ax, by, cz = row[9:]
                        for ang, (i, j) in ((ax, (1, 2)), (by, (2, 0)), (cz, (0, 1))):
                            q = p.copy()
                            p[i], p[j] = q[i] * math.cos(ang) - q[j] * math.sin(ang), q[i] * math.sin(ang) + q[j] * math.cos(ang)
                        p = p + np.array([[px], [py], [pz]])
                    col = tex[(fv + np.floor(b)).astype(int), (fu + np.floor(a)).astype(int)]
                    X, Y, Z = p[0], -p[1] - 14, p[2]
                    X1, Z1 = X * math.cos(yaw) + Z * math.sin(yaw), -X * math.sin(yaw) + Z * math.cos(yaw)
                    Y1, Z2 = Y * math.cos(pitch) - Z1 * math.sin(pitch), Y * math.sin(pitch) + Z1 * math.cos(pitch)
                    sx, sy = (W / 2 + X1 * S * .8).astype(int), (H / 2 - Y1 * S * .8).astype(int)
                    keep = (sx >= 0) & (sx < W) & (sy >= 0) & (sy < H) & ((col[:, 3] < 250) == alpha)
                    order = np.argsort(Z2[keep])
                    sx, sy, zz, cc = sx[keep][order], sy[keep][order], Z2[keep][order], col[keep][order]
                    ok = zz > zb[sy, sx] - .05
                    sx, sy, zz, cc = sx[ok], sy[ok], zz[ok], cc[ok]
                    if alpha:
                        pic[sy, sx] = pic[sy, sx] * .45 + cc[:, :3] * .55
                    else:
                        zb[sy, sx] = zz
                        pic[sy, sx] = cc[:, :3]
        out.append(pic)
    Image.fromarray(np.hstack(out).clip(0, 255).astype("uint8")).save("%s/%s.png" % (where, name))


if __name__ == "__main__":
    main()

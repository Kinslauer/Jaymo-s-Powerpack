"""Our own tied 3D hair for Immersive Hair Growth: one or two ponytails or buns, worn at the top, middle or bottom of the
head, for straight, wavy and afro hair of lengths 6 to 8, and for lengths 4 and 5 where the mod only has a stand-in.

Andy (2026-12-25), of our long loose hair (gen_long_hair.py, which says how the mod reads a model): "can you tie them all
up too? in the different styles?" The mod ties no hair longer than its length 5, so long hair lost its length when tied;
these keep it: a ponytail reaches about as far down as the same hair worn loose, less what the tie takes up, and a bun is
bigger the more hair is in it.

How the mod reads a tied model (JsonHairModel.setupTail):
  - An element named "zopf..." is a tail and swings from its highest point. Pieces whose middles are within 2.2 pixels
    across of each other are one tail, so a tail's locks stay that close and two tails stay well apart ({check_tails}).
  - Everything else ("haut" hair drawn back on the skull, "dutt" a bun, "gummi" the tie) sits still.
  - A face with the texture "#tie" isn't dyed with the hair.

Run from the kingdoms project root: python3 tools/gen_tied_hair.py
"""
import math

from gen_long_hair import BACK, Hair, add, cap, cross, dot, mix, smooth, sub, turn, unit

KINDS = ("straight", "wavy", "afro")
# how far down each length's loose hair reaches (pixels: the shoulders are y 8, the belt -4, the feet -16)
LOOSE = {"straight": {4: 3.4, 5: -0.2, 6: -3.1, 7: -6.4, 8: -9.8},
         "wavy": {4: 4.6, 5: 1.2, 6: -2.2, 7: -6.0, 8: -9.6},
         "afro": {5: 3.4, 6: -0.4, 7: -4.8, 8: -8.8}}
# what a tie there takes up of it
TAKEN = {"top": 4.6, "mid": 1.8, "bottom": 0.4}
# how big a bun that length winds up to (its radius)
BUN = {4: 1.7, 5: 2.0, 6: 2.35, 7: 2.7, 8: 3.05}
# the mod's own finished models at lengths 4 and 5, which stay (its straight_5_tie2_bottom_ponytail has one tail, not two)
KEPT = ({f"afro_{n}_tie{c}_{p}_{t}" for n in (4, 5) for c in (1, 2) for p in TAKEN for t in ("ponytail", "bun")}
        - {f"afro_5_tie2_{p}_ponytail" for p in TAKEN}
        | {"straight_5_tie1_top_ponytail", "straight_5_tie1_mid_ponytail"})

# the skull hair is drawn back over, as a box with its corners rounded off: its middle and half its size
SKULL = [8.0, 12.1, 7.75]


def on_skull(p, off, kind):
    """{p} moved out from the middle of the head to {off} pixels over the skull, and which way is out there."""
    half = [4.35 + off, 4.35 + off, 4.65 + off] if kind != "afro" else [4.75 + off, 4.9 + off, 4.95 + off]
    n = 9 if kind != "afro" else 4.5
    d = [p[k] - SKULL[k] for k in range(3)]
    t = sum(abs(d[k] / half[k]) ** n for k in range(3)) ** (1 / n)
    d = [c / t for c in d]
    out = unit([math.copysign(abs(d[k] / half[k]) ** (n - 1) / half[k], d[k]) for k in range(3)])
    return add(SKULL, d), out


def place(count, pose, side, kind):
    """Where a tie sits, and which way its hair leaves the head: {side} is -1 or 1 of two, 0 for one."""
    if count == 1:
        at, out = {"top": ([8, 17, 10.4], [0, 1, 0.45]), "mid": ([8, 13.4, 13], [0, 0.3, 1]), "bottom": ([8, 9.2, 13], [0, -0.1, 1])}[pose]
    else:
        at, out = {"top": ([8 + side * 3.2, 17, 9.4], [side * 0.7, 1, 0.3]), "mid": ([8 + side * 5, 13.0, 9.9], [side, 0.2, 0.45]),
                   "bottom": ([8 + side * 3.2, 9.0, 13], [side * 0.45, -0.1, 1])}[pose]
    return on_skull(at, 0.1, kind)[0], unit(out)


def along(way, t):
    """The place {t} of the way along {way}'s points."""
    want = t * sum(math.dist(a, b) for a, b in zip(way, way[1:]))
    for a, b in zip(way, way[1:]):
        d = math.dist(a, b)
        if want <= d:
            return [mix(a[k], b[k], want / d) for k in range(3)]
        want -= d
    return list(way[-1])


def draw_back(h, ties):
    """Hair combed flat to the skull from the hairline to the tie on its side."""
    kind = h.kind
    if kind != "afro":
        cap(h)
        for x0, x1 in ((3.55, 4.0), (12.0, 12.45)):
            h.box("haut", [x0, 11.5, 3.6], [x1, 14.8, 7.4], at=(6, 2))
    else:
        h.box("haut", [3.45, 14.2, 3.0], [12.55, 16.1, 12.4], at=(1, 1))
        h.box("haut", [4.1, 16.0, 3.3], [11.9, 16.8, 11.5], at=(3, 5))
        h.box("haut", [3.5, 8.7, 8.4], [12.5, 14.4, 12.6], at=(4, 6))
        for x0, x1 in ((3.4, 4.1), (11.9, 12.6)):
            h.box("haut", [x0, 10.6, 5.6], [x1, 14.4, 8.6], at=(9, 3))
            h.box("haut", [x0, 12.9, 3.2], [x1, 14.4, 5.8], at=(12, 8))
    # from the hairline: along the brow, down by the temples and round behind the ears, then across the nape
    # (across from the middle, up, back), and how wide the lock there is
    line = [((0.75, 16.4, 2.9), 1.7), ((2.3, 16.4, 2.9), 1.7), ((3.7, 16.0, 2.95), 1.6), ((4.5, 14.6, 3.25), 1.9), ((4.5, 13.1, 3.6), 1.9),
            ((4.5, 11.7, 5.6), 1.9), ((4.5, 10.3, 8.5), 1.8), ((4.4, 8.9, 11.0), 1.8), ((2.6, 8.4, 12.6), 1.8), ((0.9, 8.4, 12.6), 1.8)]
    if len(ties) == 2:
        # parted down the middle of the back, each half to its own tie
        line += [((0.8, 16.5, 9.2), 1.8), ((0.8, 14.6, 12.6), 1.9), ((0.8, 11.6, 12.6), 1.9)]
    chunky = kind == "afro"
    for side in (-1, 1):
        at, _ = ties[0] if len(ties) == 1 else ties[0 if side < 0 else 1]
        for i, ((x, y, z), width) in enumerate(line):
            start = [8 + side * x, y, z]
            way = [start, at]
            if i < 3 and at[1] < 15:
                # off the brow straight back over the crown first, then down to the tie
                way.insert(1, [8 + side * mix(x, abs(at[0] - 8), 0.35), 16.6, 8.0 if abs(at[0] - 8) > 4.2 else 11.2])
            elif i in (3, 4) and at[1] < 11:
                # the temples back round the head before they drop to a low tie, or the crown shows bare above them
                way.insert(1, [8 + side * 4.5, 15.3 if i == 3 else 12.9, 10.8])
            far = sum(math.dist(a, b) for a, b in zip(way, way[1:]))
            if far < 2.0:
                continue
            # a lock lies a little over or under its neighbours, so no two share a plane
            off = 0.4 + 0.16 * (i % 2) if chunky else 0.12 + 0.09 * (i % 2)
            steps = max(3, round(far / (2.6 if kind == "straight" else 2.2)))
            points, out = [], []
            for j in range(steps + 1):
                t = j / steps
                # they gather only near the tie, side by side until then
                p = along(way, t)
                if kind == "wavy" and 0 < j < steps:
                    p[1] += 0.28 * math.sin(i * 2.3 + j * 2.0)
                p, o = on_skull(p, off + (0.2 * math.sin(math.pi * t) if chunky else 0), kind)
                points.append(p)
                out.append(o)
            facing = [unit(add(a, b)) for a, b in zip(out, out[1:])]
            h.lock("haut", points, width * (1.25 if chunky else 1.0), 0.8 if chunky else 0.36, facing, i + (10 if side > 0 else 0),
                   0.62, 0.35, inner=True)


def frame(out):
    """Two directions square to {out}: one across, one up."""
    right = unit(cross([0, 1, 0], out)) if abs(out[1]) < 0.95 else [1, 0, 0]
    return right, cross(out, right)


def band(h, at, out, size, deep):
    """The hair tie, round the hair where it leaves the head."""
    right, up = frame(out)
    mid = add(at, out, deep * 0.25)
    h.box("gummi", [mid[0] - size / 2, mid[1] - size / 2, mid[2] - deep / 2], [mid[0] + size / 2, mid[1] + size / 2, mid[2] + deep / 2],
          turn(right, up, out), mid, skip=("north",), band=True)


def bezier(points, t):
    while len(points) > 1:
        points = [[mix(a[k], b[k], t) for k in range(3)] for a, b in zip(points, points[1:])]
    return points[0]


def tail(h, at, out, side, count, tip, pose):
    """A ponytail from {at}: up off the tie, over, and down behind the shoulder to {tip}, fuller below the tie, its ends ragged."""
    kind = h.kind
    root = add(at, out, 0.5)
    # where it hangs once it has fallen: clear of the back of the head, then of the back (and with two, each a little in from the arm on its side, which swings back past it)
    hang_x = 8 if count == 1 else 8 + side * {"top": 5.0, "mid": 5.2, "bottom": 3.6}[pose]
    end_x = 8 if count == 1 else 8 + side * {"top": 3.5, "mid": 3.6, "bottom": 3.0}[pose]
    puff = kind == "afro"
    hang_z = 13.9 if count == 1 and pose != "bottom" else 13.4 if count == 1 else 12.6
    if puff:
        hang_z += 1.3
    crest = add(root, out, 1.5 if not puff else 1.9)
    falls = min(root[1] - 2.6, 9.5 if pose != "bottom" else 6.4)

    def down(t):
        """The middle of the tail, {t} of the way from the tie to the end."""
        bend = 0.32
        if t < bend:
            return bezier([root, crest, [hang_x, max(crest[1] - 0.6, falls + 1.6), hang_z + 0.2], [hang_x, falls, hang_z]], t / bend)
        u = (t - bend) / (1 - bend)
        return [mix(hang_x, end_x, smooth(u)), mix(falls, tip, u), hang_z - 1.5 * smooth(u * 1.1)]

    # each lock: how far across and out from the middle, and how much shorter it ends
    if puff:
        locks = [(-1.7, 0.0, 1.8), (0.0, -0.6, 0.9), (1.7, 0.0, 2.3), (-0.9, 1.15, 0.4), (0.95, 1.1, 0.0)]
        if count == 2:
            locks = [(-0.95, 0.0, 1.5), (0.95, 0.1, 1.9), (0.0, 0.8, 0.0), (0.0, -0.5, 1.0)]
        width, thick = 2.8 if count == 1 else 2.4, 2.2
    else:
        locks = [(-1.65, 0.0, 2.6), (-0.6, -0.3, 1.0), (0.5, -0.25, 0.7), (1.6, 0.05, 3.0), (-1.15, 0.45, 1.5), (0.0, 0.62, 0.0), (1.1, 0.5, 1.9)]
        if count == 2:
            locks = [(-0.8, 0.0, 1.9), (0.0, -0.2, 0.8), (0.8, 0.05, 2.2), (-0.4, 0.4, 0.0), (0.45, 0.42, 1.2)]
        width, thick = 1.45 if count == 1 else 1.2, 0.65
    # the middle one first: the mod gathers a tail's pieces about the ones it has met
    locks.sort(key=lambda lock: abs(lock[0]))
    long = root[1] - tip
    piece = {"straight": 2.9, "wavy": 2.3, "afro": 2.5}[kind]
    for i, (across, over, short) in enumerate(locks):
        stop = 1 - short * min(1.0, long / 12) / max(long, 1)
        steps = max(4, round((long * stop + 2.5) / piece))
        points = []
        for j in range(steps + 1):
            t = j / steps * stop
            p = down(t)
            # tight in the tie, full a third of the way down, drawn in again at the end
            full = (0.35 + 0.65 * smooth(t / 0.3)) * (1 - 0.45 * smooth((t - 0.45) / 0.55))
            p = [p[0] + across * full, p[1], p[2] + over * full]
            if kind == "wavy" and j:
                swell = 0.42 * smooth(t / 0.25)
                p[0] += swell * math.sin(i * 0.9 + p[1] * 1.05)
                p[2] += swell * 0.5 * math.cos(i * 1.3 + p[1] * 1.05)
            elif puff and j:
                kick = 0.3 * (1 if (i + j) % 2 else -1)
                p[0] += kick
                p[2] += kick * 0.5
            points.append(p)
        facing = []
        for a, b in zip(points, points[1:]):
            # its flat side to the back where it hangs, and up where it leaves the tie
            way = unit(sub(b, a))
            facing.append(BACK if abs(way[2]) < 0.85 else [0, 1, 0.2])
        h.lock("zopf", points, width * (1.0 if count == 1 else 0.95), thick, facing, i * 3 + (2 if side > 0 else 0), 0.62 if not puff else 0.8,
               0.35)
    band(h, at, out, {"straight": 1.7, "wavy": 1.8, "afro": 3.0}[kind], 1.2)


def ring(h, middle, out, radius, wide, deep, pieces, seed, tilt=0.0):
    """Hair wound once round {middle}, {radius} out, facing {out}."""
    right, up = frame(out)
    long = 2 * math.pi * radius / pieces
    for i in range(pieces):
        a = 2 * math.pi * (i + seed * 0.37) / pieces
        r = add([c * math.cos(a) for c in right], up, math.sin(a))
        along = add([c * -math.sin(a) for c in right], up, math.cos(a))
        # each piece climbs a little, so the winding reads as one lock going round
        way = unit(add(along, out, 0.16 + tilt * (1 if i % 2 else -1)))
        face = unit(add(out, way, -dot(out, way)))
        face = unit(add(face, r, 0.35))
        face = unit(add(face, way, -dot(face, way)))
        mid = add(middle, r, radius)
        size = [wide, long * 1.28 + 0.2, deep]
        h.box("dutt", [mid[k] - size[k] / 2 for k in range(3)], [mid[k] + size[k] / 2 for k in range(3)],
              turn(cross(way, face), way, face), mid, (seed * 5.1 + i * 2.3, i * 3.7), ("up", "down", "north"))


def bun(h, at, out, length, count):
    """A bun on the tie: hair wound round itself, more turns of it the longer it is. An afro's is a round puff."""
    kind = h.kind
    size = BUN[length] * (1.0 if count == 1 else 0.8) * (1.5 if kind == "afro" else 1.0)
    right, up = frame(out)
    if kind == "afro":
        middle = add(at, out, 0.7 + size * 0.86)
        core = size * 1.25
        h.box("dutt", [c - core / 2 for c in middle], [c + core / 2 for c in middle], turn(right, up, out), middle, (3, 3))
        n = 0
        for high, number in ((-38, 5), (4, 7), (46, 5), (90, 1)):
            for i in range(number):
                a, e = math.radians(360 * (i + 0.5 * (n % 2)) / number), math.radians(high + (4 if i % 2 else -4 if high < 90 else 0))
                way = unit(add(add([c * math.cos(a) * math.cos(e) for c in right], up, math.sin(a) * math.cos(e)), out, math.sin(e)))
                r2, u2 = frame(way)
                deep = size * 0.75
                mid = add(middle, way, size - deep / 2 + 0.12 * (i % 2))
                w, t = size * 1.12, size * 1.05
                h.box("dutt", [mid[0] - w / 2, mid[1] - t / 2, mid[2] - deep / 2], [mid[0] + w / 2, mid[1] + t / 2, mid[2] + deep / 2],
                      turn(r2, u2, way), mid, (n * 4.7 + i * 2.9, n * 3.1 + i), ("north",))
            n += 1
        band(h, at, out, 3.0, 1.3)
        return
    loose = 0.1 if kind == "wavy" else 0.0
    deep = size * 0.74
    base = add(at, out, 0.35 + deep / 2)
    # a solid heart, so nothing shows through between the turns
    core = size * 1.15
    heart = add(base, out, deep * 0.25)
    h.box("dutt", [heart[0] - core / 2, heart[1] - core / 2, heart[2] - deep * 0.7], [heart[0] + core / 2, heart[1] + core / 2, heart[2] + deep * 0.7],
          turn(right, up, out), heart, (5, 2), ("north",))
    ring(h, base, out, size * 0.72, size * 0.62, deep, 9 if length >= 6 else 8, 0, loose)
    ring(h, add(base, out, deep * 0.62), out, size * 0.42, size * 0.55, deep * 0.8, 7, 1, loose)
    if length >= 7:
        # a last turn round the foot of it
        ring(h, add(base, out, -deep * 0.12), out, size * 0.98, size * 0.42, deep * 0.72, 11, 2, loose)
    # the end tucked in at the middle
    knot = add(base, out, deep * 1.12)
    w = size * 0.5
    h.box("dutt", [knot[0] - w / 2, knot[1] - w * 0.8, knot[2] - deep * 0.3], [knot[0] + w / 2, knot[1] + w * 0.8, knot[2] + deep * 0.3],
          turn(unit(add(right, up, 0.6)), unit(add(up, right, -0.6)), out), knot, (11, 7), ("north",))
    band(h, at, out, size * 0.95 + 0.6, 0.9)


def check_tails(name, h, count):
    """Stops if the mod would not read {name} as {count} tails (setupTail's own rule, over the unrotated boxes' middles)."""
    groups = []
    for e in h.elements:
        if e["name"] == "zopf":
            # a turned box's middle: its own, turned about its origin
            r = [math.radians(e["rotation"][k]) for k in "xyz"]
            o = e["rotation"]["origin"]
            d = [(e["from"][k] + e["to"][k]) / 2 - o[k] for k in range(3)]
            y, z = d[1] * math.cos(r[0]) - d[2] * math.sin(r[0]), d[1] * math.sin(r[0]) + d[2] * math.cos(r[0])
            x = d[0] * math.cos(r[1]) + z * math.sin(r[1])
            x = x * math.cos(r[2]) - y * math.sin(r[2]) + o[0]
            for g in groups:
                if abs(g[0] / g[1] - x) <= 2.1:
                    g[0] += x
                    g[1] += 1
                    break
            else:
                groups.append([x, 1])
    if len(groups) != count:
        raise SystemExit(f"{name}: the mod would swing it as {len(groups)} tails, at x {[round(g[0] / g[1], 1) for g in groups]}")


def tied(kind, length, count, pose, type_):
    h = Hair(kind)
    sides = (0,) if count == 1 else (-1, 1)
    ties = [place(count, pose, side, kind) for side in sides]
    draw_back(h, ties)
    for side, (at, out) in zip(sides, ties):
        if type_ == "bun":
            bun(h, at, out, length, count)
        else:
            tail(h, at, out, side, count, LOOSE[kind][length] + TAKEN[pose], pose)
    return h


def main():
    made, most = 0, 0
    for kind in KINDS:
        for length in range(4, 9):
            for count in (1, 2):
                for pose in TAKEN:
                    for type_ in ("ponytail", "bun"):
                        name = f"{kind}_{length}_tie{count}_{pose}_{type_}"
                        if name in KEPT:
                            continue
                        h = tied(kind, length, count, pose, type_)
                        if type_ == "ponytail":
                            check_tails(name, h, count)
                        h.write(name, by="gen_tied_hair.py")
                        made += 1
                        most = max(most, sum(len(e["faces"]) for e in h.elements))
    print(made, "tied models, at most", most, "faces")


if __name__ == "__main__":
    main()

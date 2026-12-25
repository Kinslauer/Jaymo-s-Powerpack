"""Our own combed styles and fringes for Immersive Hair Growth, where the mod only has a flat stand-in: the comb's four
styles on loose hair (straight 4 and 5, wavy 3 to 5, afro 4 and 5) and its three fringes over tied hair (lengths 4 and 5).

Andy (2026-12-20) picked our own models for these, and (2026-12-25) "Make them". gen_long_hair.py says how the mod reads a
model; gen_tied_hair.py makes the ties the fringes lie over. The mod's stand-ins and its finished neighbours say what each
is meant to be, and ours keep to that, the same at every length so hair keeps its style as it grows:

  loose straight and wavy: 1 a full fringe cut straight across, 2 parted on one side and swept over the brow, 3 combed up
    and back off the face, full at the crown, 4 parted deep on the other side, a long fringe over that eye
  afro: 1 short sides under a tall round top, 2 picked out wide with coils over the brow, 3 knots all over a parted scalp,
    4 pushed back off the face, full behind
  fringes: 1 parted in the middle, falling to the cheeks, 2 swept to one side, 3 straight across with a lock by each ear

Loose locks named "strahne" sway from length 4; none crosses z 8, where the back and front swing apart. A fringe is still.

Run from the kingdoms project root: python3 tools/gen_combed_hair.py
"""
import math

from gen_long_hair import BACK, FRONT, LEFT, RIGHT, Hair, add, cap, cross, dot, mix, path, sided, smooth, steps_for, turn, unit

# how far down the back each length reaches (as the mod's finished loose hair of that length does), and by the face
TIP = {3: 7.3, 4: 4.6, 5: 0.9}
FACE = {3: 10.0, 4: 8.4, 5: 5.4}


def bend(points, kind, phase, side=0.3):
    """{points} with more joints between them, waved if the hair is wavy."""
    fine = []
    for a, b in zip(points, points[1:]):
        n = steps_for(math.dist(a, b), 2.2) if kind == "wavy" else 1
        fine += [[mix(a[k], b[k], j / n) for k in range(3)] for j in range(n)]
    fine.append(list(points[-1]))
    if kind == "wavy":
        for p in fine[1:]:
            p[0] += side * math.sin(phase + p[1] * 1.15)
    return fine


def flip(points, side):
    return sided(points, side)


def over_crown(h, part, seed, lift=0.0):
    """Hair combed from a parting at {part} across the crown to each side, down to the ears."""
    for side in (-1, 1):
        edge = 3.55 if side < 0 else 12.45
        out = RIGHT if side < 0 else LEFT
        for i, z in enumerate((4.3, 6.6, 9.0, 11.3)):
            far = abs(part - edge)
            points = [[part + side * 0.1, 16.5 + lift, z], [mix(part, edge, 0.55), 16.75 + lift + 0.02 * far, z + 0.1], [edge + side * 0.0, 16.0 + lift * 0.4, z + 0.2],
                      [edge + side * 0.35, 13.6, z + 0.2]]
            h.lock("haut", bend(points, h.kind, seed + i, 0.0), 2.55, 0.4, [[0, 1, 0], unit([out[0] * 0.25, 1, 0]), unit([out[0], 0.4, 0])] if h.kind != "wavy"
                   else facing_out(bend(points, h.kind, seed + i, 0.0)), seed + i + (4 if side > 0 else 0), 0.9, 0.35, inner=True)


def facing_out(points):
    """Which way each piece of a lock lying on the head faces: away from the middle of it."""
    ways = []
    for a, b in zip(points, points[1:]):
        m = [(a[k] + b[k]) / 2 for k in range(3)]
        ways.append(unit([(m[0] - 8) / 4.5 if abs(m[0] - 8) > 3.6 else 0.02 * (m[0] - 8), 1.0 if m[1] > 15.9 else 0.0, 0.01]))
    return ways


def back(h, length, full=0.0):
    """The back in two layers as gen_long_hair's, ending at this length: broad locks under, narrower over their gaps."""
    wavy = h.kind == "wavy"
    piece, wave = (2.2, 0.42) if wavy else (3.4, 0.0)
    tip, ragged = TIP[length], {3: 0.3, 4: 0.55, 5: 0.8}[length]
    under = [(4.35, 3.9, 3.4), (5.8, 5.55, 1.9), (7.25, 7.2, 1.0), (8.75, 8.85, 0.7), (10.2, 10.45, 1.7), (11.65, 12.1, 3.1)]
    over = [(5.1, 4.75, 2.5), (6.5, 6.35, 0.8), (8.0, 8.05, 0.0), (9.5, 9.7, 1.3), (10.9, 11.25, 2.3)]
    for i, (x0, x1, short) in enumerate(under):
        end = tip + short * ragged
        h.lock("strahne_hinten", path(x0, x1, end, 12.3 + full * 0.6, steps_for(11.6 - end, piece), wave, i * 2.1, 11.6), 1.9, 0.44, BACK, i, 0.78)
    for i, (x0, x1, short) in enumerate(over):
        end = tip + short * ragged
        h.lock("strahne_hinten", path(x0, x1, end, 12.7 + full, steps_for(14.3 - end, piece), wave, 1.0 + i * 1.7, 14.3), 1.75, 0.42, BACK, i + 7, 0.68,
               covered=not full)


def sides(h, length, face=True, full=0.0):
    """Down over the ears and behind them, and (unless it is combed off the {face}) before them."""
    low = TIP[length]
    for side in (-1, 1):
        out = LEFT if side > 0 else RIGHT
        s = 3 if side > 0 else 0
        w = 0.35 * full
        behind = [[3.75, 14.2, 11.2], [3.2 - w, 10.2, 11.2], [3.25 - w, max(low + 1.2, 6.6), 11.7]]
        if length == 5:
            behind.append([3.5, low + 1.9, 11.5])
        h.lock("strahne_seite", flip(bend(behind, h.kind, side), side), 2.3, 0.44, unit([out[0], 0, 0.8]), 13 + s, 0.8)
        for i, (z, end) in enumerate(((9.2, 8.6), (6.9, 8.5))):
            end = 9.4 + 0.3 * i if length == 3 else end
            h.lock("strahne_seite", flip(bend([[3.7, 14.1, z], [3.15 - w, 11.2, z], [2.9 - w, end, z - 0.1]], h.kind, side + 2 + i, 0.2), side), 2.2, 0.44,
                   out, 14 + i + s, 0.8)
        if face:
            down = [[3.65, 14.0, 4.85], [3.1, 10.8, 4.75], [3.1, FACE[length], 4.6]]
            h.lock("strahne_vorn", flip(bend(down, h.kind, side + 5, 0.22), side), 1.8, 0.42, unit([out[0], 0, -0.25]), 17 + s, 0.7)


def across(h, low, name="fransen", front=2.85, seed=21):
    """A full fringe cut straight across just over the eyes."""
    n = 7
    for i in range(n):
        x = mix(4.45, 11.55, i / (n - 1))
        lean = (x - 8) * 0.03
        end = low + (0.16 if i % 2 else 0.0) + 0.12 * abs(i - 3) * 0.3
        h.lock(name, bend([[x, 16.1, front + 0.25], [x + lean, 14.6, front - 0.25], [x + lean * 2, end, front]], h.kind, i * 1.3, 0.12), 1.32, 0.45, FRONT, seed + i, 0.94)


def swept(h, part, side, low, long, name="fransen", front=2.8, seed=21):
    """A fringe swept from a parting at {part} across the brow to that {side}, over the temple down to {long}, and a few short
    locks falling the other way."""
    far = 8 + side * 4.55
    for i in range(6):
        t = i / 5
        x0 = part + side * (0.15 + 2.6 * t)
        # each starts further along the hairline and dives sooner, so they lie over one another like slats
        a = [x0, 16.2, front + 0.35]
        b = [mix(x0, far, 0.45), mix(14.4, 15.2, t), front - 0.35 - 0.06 * (i % 2)]
        c = [mix(x0, far, 0.86), mix(low, low + 0.9, t), front - 0.2 - 0.06 * (i % 2)]
        points = [a, b, c]
        if i >= 3:
            points.append([far + side * 0.35, mix(long + 1.8, long, (i - 3) / 2), front + 0.65 + 0.25 * (i - 3)])
        h.lock(name, bend(points, h.kind, i * 1.1, 0.12), 1.5, 0.42, FRONT, seed + i, 0.75)
    for i in range(3):
        x = part - side * (0.4 + 1.1 * i)
        end = 8 - side * (4.3 + 0.12 * i)
        if (end - x) * side > 0:
            continue
        h.lock(name, bend([[x, 16.1, front + 0.3], [mix(x, end, 0.6), 14.5, front - 0.2], [end, 12.4 - 0.5 * i, front + 0.35 + 0.2 * i]], h.kind, i + 3, 0.1), 1.35, 0.42,
               FRONT, seed + 6 + i, 0.75)


def lifted(h, high):
    """Combed up off the brow and back over the crown, {high} above it, in broad locks that lie in rows."""
    # solid under them, or a look from the side goes straight through
    h.box("haut", [3.75, 14.6, 3.2], [12.25, 16.9, 11.9], at=(2, 1))
    h.box("haut", [4.7, 16.7, 4.0], [11.3, 16.35 + high * 0.72, 10.4], at=(6, 3))
    for row, (z0, up) in enumerate(((3.0, 0.55), (5.2, 1.0), (7.6, 0.8))):
        for i in range(6):
            x = mix(4.3, 11.7, i / 5)
            edge = abs(x - 8) / 3.7
            top = 16.3 + high * up * (1 - 0.45 * edge * edge) + 0.12 * (i % 2)
            wide = 8 + (x - 8) * (1.08 if row else 1.03)
            points = [[x, 15.0 if row == 0 else 16.0, z0 + 0.15], [wide, mix(15.8, top, 0.85), z0 - (0.75 if row == 0 else 0.2)], [wide, top + 0.25, z0 + 1.6],
                      [8 + (wide - 8) * 0.97, top - 0.2, z0 + 3.8]]
            if row == 2:
                points.append([8 + (wide - 8) * 0.95, 14.6, 12.7 + 0.25 * high])
            ways = [unit([0, 0.15 if row == 0 else 0.5, -1]), unit([0, 1, -0.5]), [0, 1, 0.05], unit([0, 0.8, 1])]
            fine = bend(points, h.kind, i + row, 0.14)
            if len(fine) != len(points):
                # the way each finer piece faces, from the one it is part of
                n = [steps_for(math.dist(a, b), 2.2) for a, b in zip(points, points[1:])]
                ways = [ways[k] for k, c in enumerate(n) for _ in range(c)]
            h.lock("haut", fine, 1.62, 0.5, ways[:len(fine) - 1], i + row * 6, 0.9, 0.4)
    for side in (-1, 1):
        out = LEFT if side > 0 else RIGHT
        for i, (y, end) in enumerate(((14.9, 14.2), (13.4, 12.3), (12.0, 10.6))):
            points = [[3.75, y, 3.5 + 0.35 * i], [3.2 - 0.1 * high, y + 0.3, 6.2], [3.1 - 0.1 * high, mix(y, end, 0.6), 9.2], [3.5, end, 12.0]]
            h.lock("haut", flip(points, side), 1.75, 0.46, out, 25 + i + (3 if side > 0 else 0), 0.9, 0.35)


def combed(kind, length, style):
    """Loose straight or wavy hair in the comb's {style}."""
    h = Hair(kind)
    cap(h)
    if style == 3:
        # the back stands off the head, so there is hair behind it too
        h.box("haut", [4.1, 8.6, 12.3], [11.9, 15.4, 12.95], at=(3, 2))
        back(h, length, 0.35)
        sides(h, length, face=False, full=1.0)
        lifted(h, 1.9 if kind == "straight" else 2.2)
        return h
    back(h, length)
    sides(h, length)
    if style == 1:
        across(h, 12.75)
    elif style == 2:
        over_crown(h, 10.2, 30)
        swept(h, 10.2, -1, 13.1, 10.4 if length < 5 else 9.6)
    else:
        over_crown(h, 5.4, 30)
        # long enough to hang over the eye on that side
        swept(h, 5.4, 1, 12.0, 9.4 if length < 5 else 8.4)
    return h


# ---- afro -------------------------------------------------------------------------------------------------------------

def frame(out):
    right = unit(cross([0, 1, 0], out)) if abs(out[1]) < 0.95 else [1, 0, 0]
    return right, cross(out, right)


def tuft(h, centre, reach, across_, high, size, deep, seed, name="krone"):
    """A tuft on a round head of hair about {centre}, {reach} out from it; {across_} degrees round from the back, {high} up."""
    a, e = math.radians(across_), math.radians(high)
    out = [math.sin(a) * math.cos(e), math.sin(e), math.cos(a) * math.cos(e)]
    at = [centre[k] + out[k] * (reach[k] - deep / 2) for k in range(3)]
    up = [0, 1, 0] if abs(out[1]) < 0.9 else [0, 0, -1]
    up = unit(add(up, out, -dot(up, out)))
    h.box(name, [at[0] - size[0] / 2, at[1] - size[1] / 2, at[2] - deep / 2], [at[0] + size[0] / 2, at[1] + size[1] / 2, at[2] + deep / 2],
          turn(cross(up, out), up, out), at, (seed * 4.7, seed * 3.1), ("north",))


def dome(h, centre, reach, rings, skip=lambda across_, high: False):
    """A round of tufts: {rings} of (how high, from, to, how many, size, deep)."""
    n = 0
    for high, start, stop, number, size, deep in rings:
        for i in range(number):
            a = mix(start, stop, i / (number - 1)) if number > 1 else start
            n += 1
            if not skip(a, high):
                tuft(h, centre, reach, a, high + (3 if i % 2 else -2 if high < 85 else 0), size, deep, n)


def close(h, thick):
    """An afro cut close: the skull and no more, {thick} deep."""
    t = thick
    h.box("haut", [4 - t, 13.2, 3.9 - t * 0.9], [12 + t, 16 + t, 12 + t], at=(1, 1))
    h.box("haut", [4 - t, 8.8, 8.2], [12 + t, 13.4, 12 + t], at=(4, 6))
    for x0, x1 in ((4 - t, 4.05), (11.95, 12 + t)):
        h.box("haut", [x0, 10.8, 5.7], [x1, 13.4, 8.4], at=(9, 3))
        h.box("haut", [x0, 12.2, 4.2], [x1, 13.4, 5.9], at=(12, 8))


def coil(h, points, width, out, seed, name):
    """A short springy lock: chunky pieces, each kicked a little against the last."""
    fine = [points[0]]
    for i, p in enumerate(points[1:]):
        kick = 0.22 * (1 if (i + seed) % 2 else -1)
        fine.append([p[0] + kick, p[1], p[2] - abs(kick) * 0.4])
    h.lock(name, fine, width, width * 0.7, out, seed, 0.85, 0.35)


def combed_afro(length, style):
    h = Hair("afro")
    big = 0.0 if length == 4 else 1.4
    if style == 1:
        close(h, 0.7)
        h.box("krone", [3.7, 15.2, 3.3], [12.3, 19.0, 12.3], at=(2, 2))
        dome(h, [8, 16.4, 7.9], [6.3, 5.0, 6.2], ((2, 0, 330, 12, (4.2, 4.8), 2.4), (34, 15, 345, 10, (4.2, 4.6), 2.6), (66, 0, 288, 5, (4.4, 4.2), 2.6),
                                                 (90, 0, 0, 1, (4.8, 4.8), 2.4)))
    elif style == 2:
        close(h, 0.9)
        h.box("krone", [1.8, 10.2, 5.4], [14.2, 17.4, 13.4], at=(2, 2))
        h.box("krone", [3.0, 14.4, 2.6], [13.0, 17.6, 6.0], at=(5, 1))
        dome(h, [8, 13.4, 8.6], [8.2, 5.7, 6.0], ((-24, -96, 96, 8, (4.4, 4.6), 3.0), (8, -118, 118, 9, (4.8, 4.8), 3.2), (38, -150, 150, 9, (4.9, 4.6), 3.0),
                                                 (66, -180, 108, 5, (5.2, 5.0), 3.0), (90, 0, 0, 1, (5.4, 5.4), 2.6)))
        for i in range(7):
            x = mix(4.3, 11.7, i / 6)
            coil(h, [[x, 16.4, 2.6], [x, 15.0, 1.9], [x + 0.1, 13.7, 2.0], [x, 12.75 + 0.3 * (i % 2), 2.45]][:4 if i % 2 == 0 else 3], 1.3, FRONT, 21 + i, "fransen")
    elif style == 3:
        close(h, 0.45)
        # rows of small knots, each wound round itself, on a parted scalp
        seed = 0
        spots = [((x, 16.5, z), (0.12 * (x - 8), 1, 0.05 * (z - 8))) for z, xs in ((4.7, (5.4, 8.0, 10.6)), (7.7, (4.9, 8.0, 11.1)), (10.7, (5.4, 8.0, 10.6))) for x in xs]
        spots += [((x, y, 12.5), (0.1 * (x - 8), 0.15, 1)) for y, xs in ((13.7, (5.5, 8.0, 10.5)), (10.6, (5.5, 8.0, 10.5))) for x in xs]
        spots += [((8 + s * 4.5, y, z), (s, 0.2, 0)) for s in (-1, 1) for y, z in ((14.0, 6.0), (14.0, 9.6), (11.2, 9.9))]
        for at, out in spots:
            out = unit(out)
            right, up = frame(out)
            seed += 1
            for ring_, (size, high) in enumerate(((2.05, 0.55), (1.55, 1.2), (0.95, 1.75))):
                a = math.radians(ring_ * 33 + seed * 17)
                r = add([c * math.cos(a) for c in right], up, math.sin(a))
                u = cross(out, r)
                mid = add(at, out, high - 0.1)
                h.box("knoten", [mid[0] - size / 2, mid[1] - size / 2, mid[2] - 0.45], [mid[0] + size / 2, mid[1] + size / 2, mid[2] + 0.45], turn(r, u, out), mid,
                      (seed * 3.7 + ring_, seed * 2.3), ("north",))
    else:
        g = big
        close(h, 0.9)
        h.box("krone", [2.6 - g * 0.5, 9.6, 7.6], [13.4 + g * 0.5, 17.4 + g * 0.6, 14.2 + g], at=(2, 2))
        dome(h, [8, 13.6 + g * 0.2, 10.6 + g * 0.4], [6.9 + g, 5.6 + g, 6.0 + g],
             ((-28, -88, 88, 7, (4.4 + g * 0.6, 4.6 + g * 0.6), 3.0), (6, -100, 100, 8, (4.6 + g * 0.6, 4.8 + g * 0.6), 3.0), (38, -112, 112, 7, (4.8 + g * 0.6, 4.6 + g * 0.6), 3.0),
              (68, -100, 100, 4, (4.8 + g * 0.6, 4.8 + g * 0.6), 2.8), (88, 0, 0, 1, (5.0 + g, 5.0 + g), 2.6)))
        # drawn back off the brow and the temples into it
        for i in range(6):
            x = mix(4.3, 11.7, i / 5)
            h.lock("krone", [[x, 15.0, 3.1], [x, 16.7, 3.0], [8 + (x - 8) * 1.06, 17.7 + 0.2 * (i % 2), 5.4], [8 + (x - 8) * 1.1, 18.5 + g * 0.6, 8.8]], 1.75, 0.95,
                   [unit([0, 0.2, -1]), unit([0, 1, -0.6]), unit([0, 1, -0.2])], i, 1.1)
        for side in (-1, 1):
            for i, y in enumerate((14.4, 12.4)):
                h.lock("krone", flip([[3.6, y, 3.8 + i * 1.4], [2.9, y + 0.2, 6.6], [2.0 - g * 0.4, y - 0.2, 9.6]], side), 2.2, 0.9, LEFT if side > 0 else RIGHT,
                       10 + i + (2 if side > 0 else 0), 1.1)
    return h


# ---- fringes over tied hair -------------------------------------------------------------------------------------------

def fringe(kind, length, which):
    """The comb's fringe over tied hair: in front of the hair drawn back from the brow, which starts at about z 2.8."""
    h = Hair(kind)
    long = 0.0 if length == 4 else 1.3
    front = 2.55
    if kind == "afro":
        if which == 1:
            # coils piled up and over to one side
            for i in range(9):
                t = (i % 5) / 4 if i < 5 else (i - 5 + 0.5) / 4
                row = i // 5
                x = mix(10.9, 5.6, t)
                coil(h, [[x + 0.6, 15.6 + row * 0.7, 3.2], [x, 16.9 + row * 0.7, 2.0 - row * 0.1], [x - 1.4, 16.9 + row * 0.5, 1.4], [x - 2.4, 15.7 + row * 0.6 - t * 0.9, 1.6]], 1.5,
                     [unit([0.2, 0.4, -1]), unit([0, 1, -0.5]), unit([-0.6, 0.6, -0.8])], 3 + i, "fransen")
            for z, end in ((3.0, 12.4), (4.0, 11.2)):
                coil(h, [[12.5, 15.4, z], [13.0, 13.8, z - 0.2], [12.9, end, z]], 1.3, unit([1, 0, -0.5]), int(z), "fransen")
        elif which == 2:
            for i in range(8):
                t = i / 7
                x = mix(10.6, 3.7, t)
                end = mix(14.2, 10.9, smooth(t))
                points = [[mix(10.4, x, 0.6), 16.4, 2.9], [mix(10.4, x, 0.85), 15.5, 1.9], [x, (15.0 + end) / 2, 1.75], [x - 0.2, end, 2.2]]
                coil(h, points, 1.45, unit([-0.25, 0, -1]), 5 + i, "fransen")
            coil(h, [[11.6, 16.0, 3.0], [12.5, 14.6, 2.7], [12.9, 13.0, 3.1], [12.8, 11.8, 3.5]], 1.35, unit([0.6, 0, -1]), 14, "fransen")
        else:
            for i in range(8):
                x = mix(4.1, 11.9, i / 7)
                coil(h, [[x, 16.5, 2.9], [x, 15.2, 1.9], [x, 13.9, 1.95], [x, 12.7 + 0.35 * (i % 2), 2.35]], 1.35, FRONT, 21 + i, "fransen")
        return h
    if which == 1:
        for side in (-1, 1):
            for i, (a, b, c, w) in enumerate((([7.7, 16.0, 2.85], [6.5, 14.1, front - 0.2], [5.7, 12.6 - long * 0.7, front], 1.4),
                                              ([6.6, 16.0, 2.75], [5.2, 13.8, front - 0.3], [4.4, 11.6 - long, front + 0.05], 1.5),
                                              ([5.4, 15.8, 2.8], [4.0, 13.3, front - 0.05], [3.4, 10.5 - long, front + 0.4], 1.45))):
                h.lock("fransen", flip(bend([a, b, c], kind, i + side, 0.16), side), w, 0.42, FRONT, 21 + i + (3 if side > 0 else 0), 0.7)
    elif which == 2:
        swept(h, 9.9, -1, 13.2 - long * 0.3, 11.0 - long, front=front + 0.1)
    else:
        across(h, 12.7, front=front + 0.05)
        for side in (-1, 1):
            out = LEFT if side > 0 else RIGHT
            down = [[3.75, 15.2, 3.3], [3.35, 12.4, 3.2], [3.3, 9.6 - long * 0.9, 3.35]]
            h.lock("fransen", flip(bend(down, kind, side + 1, 0.2), side), 1.3, 0.42, unit([out[0] * 0.7, 0, -1]), 28 + (1 if side > 0 else 0), 0.7)
    return h


def main():
    made, most = 0, 0
    todo = [("straight_4_style_1", lambda: combed("straight", 4, 1))]
    todo += [(f"{k}_{n}_style_{s}", lambda k=k, n=n, s=s: combed(k, n, s)) for k, n in (("straight", 5), ("wavy", 3), ("wavy", 4), ("wavy", 5)) for s in (1, 2, 3, 4)]
    todo += [(f"afro_{n}_style_{s}", lambda n=n, s=s: combed_afro(n, s)) for n, s in ((4, 1), (4, 2), (4, 3), (4, 4), (5, 4))]
    todo += [(f"{k}_{n}_bangs_{w}", lambda k=k, n=n, w=w: fringe(k, n, w)) for k, n in (("straight", 4), ("wavy", 4), ("wavy", 5), ("afro", 4)) for w in (1, 2, 3)]
    for name, make in todo:
        h = make()
        for e in h.elements if "_style_" in name else ():
            z = (e["from"][2] + e["to"][2]) / 2
            if e["name"].startswith("strahne") and 7.2 < z < 8.8 and "vorn" in e["name"]:
                raise SystemExit(f"{name}: a front lock near z 8, where the back and front swing apart")
        h.write(name, by="gen_combed_hair.py")
        made += 1
        most = max(most, sum(len(e["faces"]) for e in h.elements))
    print(made, "combed styles and fringes, at most", most, "faces")


if __name__ == "__main__":
    main()

"""Our own long loose 3D hair for Immersive Hair Growth: straight_7, straight_8, wavy_6 to wavy_8, afro_6 to afro_8.

The mod only has stand-ins for these lengths (flat slabs from the neck to the feet). Andy's pick (2026-12-20): "separate
locks that get longer with each length (straight 7 to the waist, 8 to the hips; wavy and afro the same in their own
shapes), no slabs". Everything here is our own; the mod's finished straight_6, wavy_5 and afro_5 were only measured, so
each of ours reads as the next step of its kind: the same fit on the head, the same parting or fringe, the same texel size.

Written to assets/immersivehairgrowth/models/entity/hair/ under the mod's own names, so the game takes ours over the mod's
(Kingdoms' resources load after it: fabric:resource_load_order in fabric.mod.json).

How the mod reads a model (JsonHairModel):
  - Pixels, y up: the head is x 4-12, y 8-16, z 4-12 with its face at z 4; the shoulders are y 8, the belt y -4, the feet
    y -16. Texture places run 0-16 over the 64x64 hair picture, so a face w pixels wide takes w / 4.
  - An element named "strahne..." (a strand) sways. Faces at z 8 or more swing as the back of the hair, the rest as the
    front, so no lock may cross z 8.
  - A "credit" key marks a finished model; without one the mod calls it a stand-in.
  - The mod never sways an afro; IhgLongAfroMixin turns the strands on for ours.

Run from the kingdoms project root: python3 tools/gen_long_hair.py
"""
import json
import math
import os

OUT = "src/main/resources/assets/immersivehairgrowth/models/entity/hair"
CREDIT = "Jaymo's Kingdoms (tools/gen_long_hair.py)"

# where each hair type's pattern is on the picture, in texels: left, top (each is 24 by 24, bar the row and column on its edge)
PATTERN = {"straight": (0, 0), "wavy": (25, 0), "afro": (24, 24)}
PATTERN_SIZE = 23
# a hair tie's red on the same picture
BAND = [12, 0, 14, 2]


def sub(a, b):
    return [a[i] - b[i] for i in range(3)]


def add(a, b, k=1.0):
    return [a[i] + b[i] * k for i in range(3)]


def dot(a, b):
    return sum(a[i] * b[i] for i in range(3))


def cross(a, b):
    return [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]]


def unit(a):
    n = math.sqrt(dot(a, a))
    return [c / n for c in a]


def turn(right, up, back):
    """The x, then y, then z turn (degrees) that takes the axes to these three (what the mod's free rotation does)."""
    y = math.asin(max(-1.0, min(1.0, -right[2])))
    return [math.degrees(v) for v in (math.atan2(up[2], back[2]), y, math.atan2(right[1], right[0]))]


class Hair:
    """One model being built."""

    def __init__(self, kind):
        self.kind = kind
        self.elements = []

    def box(self, name, lo, hi, rotation=None, origin=None, at=(0, 0), skip=(), band=False):
        """A box from {lo} to {hi}, its texels taken from {at} on the type's pattern (or a hair tie's {band}, never dyed)."""
        left, top = PATTERN[self.kind]
        size = sub(hi, lo)
        spans = {"north": (0, 1), "south": (0, 1), "east": (2, 1), "west": (2, 1), "up": (0, 2), "down": (0, 2)}
        faces = {}
        for face, (across, down) in spans.items():
            if face in skip:
                continue
            w, h = min(size[across], PATTERN_SIZE), min(size[down], PATTERN_SIZE)
            u = left + at[0] % max(PATTERN_SIZE - w, 0.001)
            v = top + at[1] % max(PATTERN_SIZE - h, 0.001)
            faces[face] = ({"uv": BAND, "texture": "#tie"} if band
                           else {"uv": [round(c / 4, 4) for c in (u, v, u + w, v + h)], "texture": "#hair"})
        element = {"name": name, "from": [round(c, 3) for c in lo], "to": [round(c, 3) for c in hi]}
        if rotation:
            element["rotation"] = {"x": round(rotation[0], 3), "y": round(rotation[1], 3), "z": round(rotation[2], 3),
                                   "origin": [round(c, 3) for c in origin]}
        element["faces"] = faces
        self.elements.append(element)

    def lock(self, name, points, width, thick, out, seed=0, taper=1.0, lap=0.3, covered=False, inner=False):
        """A lock of hair along {points} (top first), {width} across and {thick} deep, its flat side facing {out}; its
        last piece is {taper} times as wide. The pieces lap by {lap} so a bend shows no gap. Faces no one can see are left
        out, since each costs time to lay round the body: the joints inside a lock, and the inner side of a lock lying
        over others ({covered}) but for its loose end, or all of it ({inner})."""
        run = seed * 2.7
        last = len(points) - 2
        for i in range(last + 1):
            a, b = points[i], points[i + 1]
            up = unit(sub(a, b))
            o = out[i] if isinstance(out[0], (list, tuple)) else out
            back = unit(add(o, up, -dot(o, up)))
            right = cross(up, back)
            length = math.dist(a, b)
            w = width * (1 + (taper - 1) * (i / last if last else 0))
            top = lap if i else 0
            # each piece sits a hair's breadth off the last one, so their faces never lie in the same plane
            off = 0.015 * (i % 2)
            lo = [a[0] - w / 2, a[1] - length, a[2] - thick / 2 + off]
            hi = [a[0] + w / 2, a[1] + top, a[2] + thick / 2 + off]
            skip = tuple(f for f, hidden in (("up", i > 0), ("down", i < last), ("north", inner or covered and i < last - 1)) if hidden)
            self.box(name, lo, hi, turn(right, up, back), a, (seed * 5.3, run), skip)
            run += length

    def write(self, name, by=None):
        """Saves it; one made {by} another tool than this one has each box on one line (there are a great many of them)."""
        model = {"format_version": "26.3", "credit": CREDIT, "texture_size": [64, 64],
                 "textures": {"particle": "immersivehairgrowth:entity/hair", "hair": "immersivehairgrowth:entity/hair"},
                 "elements": self.elements}
        os.makedirs(OUT, exist_ok=True)
        if by:
            model["credit"] = f"Jaymo's Kingdoms (tools/{by})"
            if any(face["texture"] == "#tie" for e in self.elements for face in e["faces"].values()):
                model["textures"]["tie"] = "immersivehairgrowth:entity/hair"
            rows = ",\n".join("\t\t" + json.dumps(e) for e in model.pop("elements"))
            with open(f"{OUT}/{name}.json", "w", newline="\n") as f:
                f.write(json.dumps(model, indent="\t")[:-2] + ',\n\t"elements": [\n' + rows + "\n\t]\n}\n")
            return
        text = json.dumps(model, indent="\t")
        # numbers in a list on one line, as Blockbench writes them
        out, depth = [], 0
        for part in text.split("\n"):
            s = part.strip()
            if depth:
                out[-1] += s if s.startswith("]") else (" " if out[-1][-1] == "," else "") + s
                depth -= s.startswith("]")
            else:
                out.append(part)
                depth += s.endswith("[") and "elements" not in s
        with open(f"{OUT}/{name}.json", "w", newline="\n") as f:
            f.write("\n".join(out) + "\n")
        low = min(min(e["from"][1], e["to"][1]) for e in self.elements)
        print(name, len(self.elements), "boxes", sum(len(e["faces"]) for e in self.elements), "faces, down to about y", round(low, 1))


def mix(a, b, t):
    return a + (b - a) * t


def smooth(t):
    t = max(0.0, min(1.0, t))
    return t * t * (3 - 2 * t)


# ---- straight and wavy ------------------------------------------------------------------------------------------------

BACK, FRONT, LEFT, RIGHT = [0, 0, 1], [0, 0, -1], [1, 0, 0], [-1, 0, 0]


def sided(points, side):
    """{points} drawn for the x 4 side of the head, on that side (-1) or mirrored to the other (1)."""
    return [[p[0] if side < 0 else 16 - p[0], p[1], p[2]] for p in points]


def cap(h):
    """The hair close on the skull: crown, back and the two sides above the ears. It never moves."""
    h.box("oben", [3.85, 14.7, 2.95], [12.15, 16.3, 12.2], at=(1, 2))
    h.box("oben_scheitel", [4.5, 16.2, 3.5], [7.95, 16.55, 11.6], at=(9, 4))
    h.box("oben_scheitel", [8.35, 16.2, 3.4], [11.6, 16.6, 11.7], at=(15, 7))
    h.box("hinten", [3.95, 8.3, 11.85], [12.05, 15.6, 12.5], at=(3, 1))
    for side in (-1, 1):
        def x(a, b):
            return (a, b) if side < 0 else (16 - b, 16 - a)
        for (a, b), (y0, y1), (z0, z1), at in (((3.4, 4.2), (13.0, 15.7), (2.95, 12.25), (2, 0)),
                                               ((3.5, 4.0), (10.4, 13.1), (7.0, 12.2), (7, 5)),
                                               ((3.6, 4.0), (8.4, 10.5), (9.6, 12.2), (12, 9))):
            lo, hi = x(a, b)
            h.box("seite", [lo, y0, z0], [hi, y1, z1], at=at)


def path(x0, x1, tip, z_top, steps, wave, phase, start):
    """Down the back from {start}: off the crown at {x0}, over the shoulders, in to the small of the back and down to {tip} at {x1}."""
    points, top = [], 14.6
    for i in range(steps + 1):
        y = mix(start, tip, i / steps)
        x = mix(x0, x1, smooth((top - y) / 14.0))
        # out over the shoulder blades, in at the small of the back, off again over the hips
        z = z_top + 0.45 * smooth((top - y) / 6.0) - 1.05 * smooth((8.0 - y) / 9.0) + 0.45 * smooth((-3.0 - y) / 6.0)
        if wave:
            swell = wave * smooth((top - y) / 3.0)
            x += swell * 0.8 * math.sin(phase + y * 1.05)
            z += swell * 0.6 * math.cos(phase * 1.7 + y * 1.05)
        points.append([x, y, z])
    return points


def steps_for(length, piece):
    return max(2, round(length / piece))


def long_hair(kind, tip, front_tip):
    """Straight or wavy hair whose longest back lock ends at {tip}, and the locks before the shoulders at {front_tip}."""
    h = Hair(kind)
    wavy = kind == "wavy"
    piece = 2.5 if wavy else 5.0
    wave = 0.52 if wavy else 0.0
    cap(h)

    # the back in two layers: broad locks under (from the nape: the cap is behind them above it), narrower ones lying over the gaps between them, each ending on its own
    # at a different height so the ends make a ragged curve and never one straight hem
    under = [(4.35, 3.75, 4.6), (5.8, 5.45, 2.3), (7.25, 7.15, 1.1), (8.75, 8.9, 0.7), (10.2, 10.55, 2.0), (11.65, 12.25, 4.2)]
    over = [(5.1, 4.6, 3.3), (6.5, 6.3, 0.9), (8.0, 8.05, 0.0), (9.5, 9.75, 1.5), (10.9, 11.4, 3.0)]
    for i, (x0, x1, short) in enumerate(under):
        h.lock("strahne_hinten", path(x0, x1, tip + short, 12.3, steps_for(10.6 - tip - short, piece), wave, i * 2.1, 10.6),
               1.85, 0.42, BACK, i, 0.72)
    for i, (x0, x1, short) in enumerate(over):
        h.lock("strahne_hinten", path(x0, x1, tip + short, 12.72, steps_for(14.1 - tip - short, piece), wave, 1.0 + i * 1.7, 14.1),
               1.65, 0.4, BACK, i + 7, 0.62, covered=True)

    for side in (-1, 1):
        out = LEFT if side > 0 else RIGHT
        corner = unit([out[0], 0, 0.9])
        s = 3 if side > 0 else 0

        def turning(points, ends):
            """Which way each piece of a front lock faces: out from the temple, turning to lie flat on the chest."""
            return [unit([out[0], 0, -ends * smooth((9.5 - (a[1] + b[1]) / 2) / 5.0) - 0.15]) for a, b in zip(points, points[1:])]

        def fall(points, bend, phase):
            """{points} drawn with more joints, waved if the hair is wavy (not past z 8: the back and front swing apart)."""
            fine = []
            for a, b in zip(points, points[1:]):
                n = steps_for(math.dist(a, b), piece) if wavy else 1
                fine += [[mix(a[k], b[k], j / n) for k in range(3)] for j in range(n)]
            fine.append(points[-1])
            if wavy:
                for p in fine[1:]:
                    p[0] += bend * math.sin(phase + p[1] * 1.15)
            return sided(fine, side)

        # behind the ear and round the corner of the head, then down behind the shoulder
        h.lock("strahne_seite", fall([[4.05, 14.3, 11.3], [3.3, 9.2, 11.15], [3.2, 6.6, 11.9], [3.6, 2.4, 11.75],
                                      [3.75, tip + 6.0, 11.2]], 0.3, side), 2.0, 0.42, corner, 13 + s, 0.7)
        h.lock("strahne_seite", fall([[3.7, 14.0, 9.35], [3.1, 9.0, 9.5], [3.0, 7.0, 10.9], [3.3, 3.0, 11.0],
                                      [3.5, tip + 7.6, 10.7]], 0.3, side + 2), 1.9, 0.42, out, 14 + s, 0.7)
        # over the ear, stopping at the shoulder: short enough to hang free of the arm
        h.lock("strahne_seite", fall([[3.7, 14.0, 6.75], [3.15, 10.6, 6.7], [2.95, 7.9, 6.5]], 0.25, side + 4),
               1.9, 0.42, out, 15 + s, 0.75)
        # two locks brought forward over the shoulder, down the chest
        long, short = (fall(points, 0.3, side + turned) for points, turned in (
            ([[3.7, 14.0, 5.15], [3.1, 9.6, 5.0], [3.35, 7.0, 4.75], [4.0, 3.6, 4.7], [4.35, front_tip, 4.95]], 1),
            ([[3.75, 13.8, 3.75], [3.2, 9.4, 3.7], [3.75, 6.8, 4.1], [4.9, 3.8, 4.45], [5.4, front_tip + 1.9, 4.75]], 3)))
        h.lock("strahne_vorn", long, 1.75, 0.42, turning(long, 1.3), 16 + s, 0.7)
        h.lock("strahne_vorn", short, 1.5, 0.4, turning(short, 2.6), 17 + s, 0.7)

    if wavy:
        # a soft broken fringe, as wavy_5 has
        for i, (x, y, w) in enumerate(((4.6, 11.7, 1.5), (5.9, 12.35, 1.45), (7.25, 11.95, 1.5), (8.7, 12.5, 1.4), (10.0, 11.9, 1.5),
                                       (11.35, 11.6, 1.5))):
            lean = (x - 8) * 0.06
            h.lock("fransen", [[x, 15.6, 3.0], [x + lean, 13.8, 2.7], [x + lean * 2, y, 2.95]], w, 0.45, FRONT, 21 + i, 0.8)
    else:
        # parted in the middle and swept to the temples, as straight_6 is
        for side in (-1, 1):
            for i, (a, b, c, w) in enumerate((([7.75, 15.7, 2.95], [6.3, 13.4, 2.6], [5.35, 11.0, 2.85], 1.5),
                                              ([6.6, 15.7, 2.8], [5.1, 13.2, 2.45], [4.25, 10.1, 2.8], 1.6),
                                              ([5.2, 15.5, 2.9], [4.1, 12.9, 2.7], [3.55, 9.3, 3.0], 1.5))):
                h.lock("fransen", sided([a, b, c], side), w, 0.42, FRONT, 21 + i + (3 if side > 0 else 0), 0.7)
    return h


# ---- afro -------------------------------------------------------------------------------------------------------------

def afro(tip, wide, count):
    """A round afro whose coils have grown down: tufts all over the crown, then springy locks to {tip} down the back.
    {wide}: how far the crown stands off the head; {count}: locks across the back."""
    h = Hair("afro")
    centre = [8.0, 14.0, 8.6]

    def tuft(across, high, size, deep, seed):
        """A tuft on the crown, at {across} degrees round from the back and {high} up, facing out."""
        a, e = math.radians(across), math.radians(high)
        out = [math.sin(a) * math.cos(e), math.sin(e), math.cos(a) * math.cos(e)]
        reach = [6.6 + wide, 4.2 + wide * 0.85, 4.6 + wide * 0.8]
        at = [centre[k] + out[k] * (reach[k] - deep / 2) for k in range(3)]
        up = [0, 1, 0] if abs(out[1]) < 0.9 else [0, 0, -1]
        up = unit(add(up, out, -dot(up, out)))
        right = cross(up, out)
        h.box("krone", [at[0] - size[0] / 2, at[1] - size[1] / 2, at[2] - deep / 2],
              [at[0] + size[0] / 2, at[1] + size[1] / 2, at[2] + deep / 2], turn(right, up, out), at, (seed * 4.7, seed * 3.1), ("north",))

    h.box("krone", [3.6, 13.3, 3.3], [12.4, 18.0, 12.7], at=(1, 1))
    h.box("krone", [3.5, 8.6, 7.6], [12.5, 13.6, 13.0], at=(5, 6))
    n = 0
    # rings of tufts: one low round the back and sides, that the locks grow out of; one round the brow, which leaves the
    # face open; then in to the top
    for high, start, stop, number, size, deep in ((-27, -84, 84, 6, (5.0, 5.4), 3.6), (6, -122, 122, 9, (5.6, 5.4), 3.8),
                                                  (24, 152, 208, 2, (4.6, 3.6), 3.0), (37, -157, 157, 8, (5.8, 5.2), 3.4),
                                                  (64, -180, 108, 5, (5.6, 5.4), 3.2), (90, 0, 0, 1, (5.8, 5.8), 2.8)):
        for i in range(number):
            across = mix(start, stop, i / (number - 1)) if number > 1 else 0
            tuft(across, high + (3 if i % 2 else -2), size, deep, n)
            n += 1

    def coil(points, width, out, seed, covered=False):
        """A springy lock: chunky pieces, each turned a little against the last."""
        fine = []
        length = sum(math.dist(a, b) for a, b in zip(points, points[1:]))
        number = steps_for(length, 2.7)
        for i in range(number + 1):
            want, p = length * i / number, points[-1]
            for a, b in zip(points, points[1:]):
                d = math.dist(a, b)
                if want <= d + 1e-6:
                    p = [mix(a[k], b[k], want / d) for k in range(3)]
                    break
                want -= d
            kick = 0.34 * (1 if (i + seed) % 2 else -1) if i else 0
            fine.append([p[0] + kick, p[1], p[2] + kick * 0.5])
        h.lock("strahne", fine, width, width * 0.62, out, seed, 0.72, 0.35, covered)

    for i in range(count):
        t = i / (count - 1) * 2 - 1
        x0, x1 = 8 + t * 6.2, 8 + t * 6.6
        short = 3.6 * t * t + (1.1 if i % 2 else 0)
        z = 13.9 - 1.5 * t * t
        coil([[x0, 12.0, z - 0.4], [x1, 8.0, z + 0.7], [mix(x1, 8, 0.06), min(4.0, tip + 6), z + 0.1], [mix(x1, 8, 0.2), tip + short, z - 0.7]], 2.1,
             unit([t * 0.7, 0, 1]), i, True)
        if i < count - 1:
            u = t + 1 / (count - 1)
            x = 8 + u * 6.0
            coil([[x, 9.5, 13.0 - 1.2 * u * u], [x, 7.5, 13.2 - 1.2 * u * u], [x, tip + 1.6 + 3.4 * u * u, 11.9 - 0.6 * u * u]], 1.9,
                 unit([u * 0.7, 0, 1]), i + 9)
    for side in (-1, 1):
        out = LEFT if side > 0 else RIGHT
        # by the ears, before the shoulders
        for i, (z, x, end) in enumerate(((6.6, 0.9, 6.4), (4.7, 2.0, mix(6.0, tip, 0.5)))):
            coil(sided([[x + 0.7, 12.0, z], [x, 9.0, z - 0.2 * i], [x + 1.6 * i, min(6.0, end + 2.5), z - 0.4], [x + 2.2 * i, end, z - 0.2]], side), 2.0, unit([out[0], 0, -0.4 * i]),
                 20 + i + (2 if side > 0 else 0))
        coil(sided([[0.9, 12.0, 10.0], [0.9, 8.8, 10.8], [1.6, 6.0, 12.2], [2.4, tip + 4.6, 11.8]], side), 2.2, unit([out[0], 0, 0.8]),
             24 + (1 if side > 0 else 0))
    return h


def main():
    long_hair("straight", -6.4, 0.2).write("straight_7")
    long_hair("straight", -9.8, -2.8).write("straight_8")
    long_hair("wavy", -2.2, 3.0).write("wavy_6")
    long_hair("wavy", -6.0, 0.2).write("wavy_7")
    long_hair("wavy", -9.6, -2.8).write("wavy_8")
    afro(-0.4, 3.9, 6).write("afro_6")
    afro(-4.8, 4.1, 6).write("afro_7")
    afro(-8.8, 4.3, 6).write("afro_8")


if __name__ == "__main__":
    main()

"""FallenScar (client/FallenScar.java): checks every face of the scar's and the stitches' boxes lands on painted texels of
Powers' cut_cauterized.png, and draws a sheet of scars rolled the way the game rolls them (the same java.util.Random), on a
plain face, so the spread can be seen.
  python3 -I tools/fallen_scar_preview.py <repo dir> <out dir> [count] [--check]
Paints nothing: it only reads the texture the class names, and draws flat preview shapes.
"""
import math
import os
import random
import re
import sys
from PIL import Image, ImageDraw

REPO, OUT = sys.argv[1], sys.argv[2]
COUNT = int(sys.argv[3]) if len(sys.argv) > 3 and sys.argv[3].isdigit() else 24
CHECK = "--check" in sys.argv
SRC = open(os.path.join(REPO, "kingdoms", "src", "client", "java", "com", "jaymoskingdoms", "client", "FallenScar.java")).read()
TEX = Image.open(os.path.join(REPO, "src", "main", "resources", "assets", "jaymospowers", "textures", "entity", "wounds",
                              "cut_cauterized.png")).convert("RGBA")


def const(name):
    m = re.search(r"\b" + name + r" = (-?[0-9.x]+[A-Za-z]*)", SRC)
    v = m.group(1).rstrip("FLf")
    return int(v, 16) if v.startswith("0x") else float(v)


SCAR_U, SCAR_V, STITCH_U, STITCH_V = (int(const(n)) for n in ("SCAR_U", "SCAR_V", "STITCH_U", "STITCH_V"))
BAND, DEPTH, STITCH_DEPTH, EDGE = (const(n) for n in ("BAND", "DEPTH", "STITCH_DEPTH", "EDGE"))
SALT = int(const("SALT"))


class JavaRandom:
    """java.util.Random."""

    def __init__(self, seed):
        self.seed = (seed ^ 0x5DEECE66D) & ((1 << 48) - 1)

    def next(self, bits):
        self.seed = (self.seed * 0x5DEECE66D + 0xB) & ((1 << 48) - 1)
        r = self.seed >> (48 - bits)
        return r - (1 << bits) if r & (1 << (bits - 1)) and bits == 32 else r

    def nextFloat(self):
        return self.next(24) / float(1 << 24)

    def nextBoolean(self):
        return self.next(1) != 0

    def nextInt(self, bound):
        if bound & -bound == bound:
            return (bound * self.next(31)) >> 31
        while True:
            bits = self.next(31)
            val = bits % bound
            if bits - val + (bound - 1) < (1 << 31):
                return val


PLACES = [("EYE", 3), ("CHEEK", 3), ("BROW", 2), ("JAW", 1), ("ACROSS", 2), ("TEMPLE", 1)]
D = math.pi / 180


def end(s):
    return s["x"] + math.cos(s["a"] * D) * s["l"], s["y"] + math.sin(s["a"] * D) * s["l"]


def stroke(x, y, a, l, t, yaw, stitch=False):
    return {"x": x, "y": y, "a": a, "l": l, "t": t, "yaw": yaw, "stitch": stitch}


def pick(r):
    roll = r.nextInt(sum(w for _, w in PLACES))
    for p, w in PLACES:
        roll -= w
        if roll < 0:
            return p
    return "CHEEK"


def line(r, place, side, thick):
    yaw = 0
    f = r.nextFloat
    if place == "EYE":
        cx = side * (1.4 + f() * 1.2); cy = -4.5 + (f() - 0.5) * 0.8; length = 4.5 + f() * 2.0; angle = 90.0 + (f() - 0.5) * 50.0
    elif place == "CHEEK":
        cx = side * (2.0 + f() * 1.2); cy = -2.2 + (f() - 0.5) * 1.2; length = 2.5 + f() * 1.5; angle = (f() - 0.5) * 100.0
    elif place == "BROW":
        cx = side * (0.8 + f() * 2.0); cy = -6.4 + (f() - 0.5) * 0.8; length = 2.0 + f() * 1.8; angle = (f() - 0.5) * 60.0
    elif place == "JAW":
        cx = side * f() * 2.5; cy = -0.9 + (f() - 0.5) * 0.4; length = 2.0 + f() * 1.5; angle = (f() - 0.5) * 40.0
    elif place == "ACROSS":
        cx = side * f() * 0.8; cy = -4.0 + (f() - 0.5) * 1.0; length = 6.0 + f() * 2.5; angle = side * (35.0 + f() * 25.0)
    else:
        yaw = side * 90
        cx = (f() - 0.5) * 2.0; cy = -5.0 + (f() - 0.5) * 2.0; length = 2.5 + f() * 1.5; angle = 90.0 + (f() - 0.5) * 60.0
    pieces = 1 + r.nextInt(3)
    shares = [0.6 + r.nextFloat() for _ in range(pieces)]
    total = sum(shares)
    x, y = cx - math.cos(angle * D) * length / 2, cy - math.sin(angle * D) * length / 2
    out = []
    for i in range(pieces):
        a = angle if pieces == 1 else angle + (r.nextFloat() - 0.5) * 24.0
        s = stroke(x, y, a, length * shares[i] / total, thick * (1.0 if pieces == 1 or i == pieces // 2 else 0.8), yaw)
        out.append(s)
        x, y = end(s)
    return out


def fit(strokes):
    xs, ys = [], []
    for s in strokes:
        e = end(s)
        xs += [s["x"], e[0]]
        ys += [s["y"], e[1]]
    lo, hi, top, bottom = -4 + EDGE, 4 - EDGE, -8 + EDGE, -EDGE
    mx, my = (min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2
    cx, cy = min(max(mx, lo + 0.5), hi - 0.5), min(max(my, top + 0.5), bottom - 0.5)
    hw, hh = (max(xs) - min(xs)) / 2, (max(ys) - min(ys)) / 2
    reach = lambda half, room: 1.0 if half <= room else room / half
    k = min(1.0, reach(hw, cx - lo), reach(hw, hi - cx), reach(hh, cy - top), reach(hh, bottom - cy))
    return [dict(s, x=cx + (s["x"] - mx) * k, y=cy + (s["y"] - my) * k, l=s["l"] * k) for s in strokes]


def roll(msb, lsb):
    seed = (msb ^ lsb ^ SALT) & ((1 << 64) - 1)
    r = JavaRandom(seed)
    side = 1 if r.nextBoolean() else -1
    place = pick(r)
    thick = 0.35 + r.nextFloat() * 0.3
    main = line(r, place, side, thick)
    strokes = list(main)
    first, last = main[0], main[-1]
    ex, ey = end(last)
    angle = math.degrees(math.atan2(ey - first["y"], ex - first["x"]))
    length = math.hypot(ex - first["x"], ey - first["y"])
    yaw = first["yaw"]
    if r.nextFloat() < 0.25:
        off = (1.0 + r.nextFloat() * 0.4) * (1 if r.nextBoolean() else -1)
        share = 0.6 + r.nextFloat() * 0.3
        nx, ny = -math.sin(angle * D) * off, math.cos(angle * D) * off
        along = (1.0 - share) * length * r.nextFloat()
        strokes.append(stroke(first["x"] + nx + math.cos(angle * D) * along, first["y"] + ny + math.sin(angle * D) * along,
                              angle + (r.nextFloat() - 0.5) * 10.0, length * share, thick * 0.85, yaw))
    if r.nextFloat() < 0.3:
        n = min(2 + r.nextInt(3), max(1, int(length / 1.5)))
        span = 1.0 + r.nextFloat() * 0.4
        for i in range(n):
            t = (i + 1.0) / (n + 1.0) * length
            cx, cy = first["x"] + math.cos(angle * D) * t, first["y"] + math.sin(angle * D) * t
            across = angle + 90.0 + (r.nextFloat() - 0.5) * 20.0
            strokes.append(stroke(cx - math.cos(across * D) * span / 2, cy - math.sin(across * D) * span / 2, across, span, 0.3, yaw, True))
    fitted = fit(strokes)
    if r.nextFloat() < 0.2:
        other = pick(r)
        nick = line(r, "CHEEK" if other in ("TEMPLE", "ACROSS") else other, side if r.nextBoolean() else -side, 0.3 + r.nextFloat() * 0.15)
        n0 = nick[0]
        fitted += fit([stroke(n0["x"], n0["y"], n0["a"], 1.2 + r.nextFloat() * 0.8, n0["t"], n0["yaw"])])
    return place, fitted


def check():
    """Every face of each box (1 long, BAND high, depth deep, at u, v) on opaque texels of one colour."""
    bad = 0
    for name, u, v, d in (("scar", SCAR_U, SCAR_V, DEPTH), ("stitch", STITCH_U, STITCH_V, STITCH_DEPTH)):
        w, h = 1.0, BAND
        rects = [(u + d, v, w, d), (u + d + w, v, w, d), (u, v + d, d, h), (u + d, v + d, w, h), (u + d + w, v + d, d, h),
                 (u + 2 * d + w, v + d, w, h)]
        colours = set()
        for (x0, y0, rw, rh) in rects:
            for tx in range(int(math.floor(x0)), int(math.ceil(x0 + rw - 1e-6))):
                for ty in range(int(math.floor(y0)), int(math.ceil(y0 + rh - 1e-6))):
                    px = TEX.getpixel((tx, ty))
                    if px[3] < 255:
                        print(f"{name}: clear texel at {tx},{ty}")
                        bad += 1
                    colours.add(px[:3])
        print(f"{name}: colours {sorted('#%02x%02x%02x' % c for c in colours)}")
    return bad


SKIN, EYE_WHITE, EYE = (226, 190, 160), (240, 240, 240), (70, 110, 170)
PX = 24


def face(strokes, side_view):
    """The head's front (or the side, for a temple scar) as an 8x8 plain face, scaled up, the strokes over it."""
    img = Image.new("RGBA", (8 * PX, 8 * PX), SKIN + (255,))
    dr = ImageDraw.Draw(img)
    if not side_view:
        for ex in (1, 5):
            dr.rectangle([ex * PX, 4 * PX, (ex + 1) * PX - 1, 5 * PX - 1], fill=EYE_WHITE)
            dr.rectangle([(ex + 1) * PX, 4 * PX, (ex + 2) * PX - 1, 5 * PX - 1], fill=EYE)
        dr.rectangle([3 * PX, 6 * PX, 5 * PX - 1, 6 * PX + PX // 2], fill=(180, 120, 110))
    scar_c = TEX.getpixel((SCAR_U + 1, SCAR_V))[:3]
    stitch_c = TEX.getpixel((STITCH_U + 1, STITCH_V))[:3]
    for s in sorted(strokes, key=lambda s: s["stitch"]):
        if (s["yaw"] != 0) != side_view:
            continue
        (x0, y0), (x1, y1) = (s["x"], s["y"]), end(s)
        nx, ny = -math.sin(s["a"] * D) * s["t"] / 2, math.cos(s["a"] * D) * s["t"] / 2
        to = lambda x, y: ((x + 4) * PX, (y + 8) * PX)
        dr.polygon([to(x0 + nx, y0 + ny), to(x1 + nx, y1 + ny), to(x1 - nx, y1 - ny), to(x0 - nx, y0 - ny)],
                   fill=stitch_c if s["stitch"] else scar_c)
    return img


def main():
    bad = check()
    if CHECK:
        sys.exit(1 if bad else 0)
    os.makedirs(OUT, exist_ok=True)
    rng = random.Random(2026)
    cols = 6
    rows = (COUNT + cols - 1) // cols
    cell = 8 * PX + 20
    sheet = Image.new("RGBA", (cols * cell + 20, rows * (cell + 16) + 20), (40, 40, 46, 255))
    dr = ImageDraw.Draw(sheet)
    seen = set()
    for i in range(COUNT):
        msb, lsb = rng.getrandbits(64), rng.getrandbits(64)
        place, strokes = roll(msb - (1 << 64) if msb >> 63 else msb, lsb - (1 << 64) if lsb >> 63 else lsb)
        key = tuple(round(v, 3) for s in strokes for v in (s["x"], s["y"], s["a"], s["l"]))
        seen.add(key)
        side_view = place == "TEMPLE"
        img = face(strokes, side_view)
        x, y = 20 + (i % cols) * cell, 20 + (i // cols) * (cell + 16)
        sheet.paste(img, (x, y))
        dr.text((x, y + 8 * PX + 2), place.lower() + (" (side of head, a front nick not shown)" if side_view and any(s["yaw"] == 0 for s in strokes)
                                                      else " (side of head)" if side_view else ""), fill=(220, 220, 220))
    sheet.save(os.path.join(OUT, "fallen-scars.png"))
    print(f"{COUNT} scars, {len(seen)} different, texel problems: {bad}")


main()

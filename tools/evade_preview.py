"""Draws and measures the dodge's motions (client/stamina/EvadeKeys.java, read as it is).

    py -3 -I tools/evade_preview.py OUT_DIR

Pure Python. For every half tick of each motion it poses a player's boxes as EvadePose does (the whole body tipped about the
hips, the upper body bent at them, thighs, knees, arms, elbows, head), stands the lowest point on the ground as EvadePose
does, and measures: how far anything is under the ground (never, or it exits 1), how deep a shin or forearm runs into the trunk,
and how far the hips jump in half a tick. It writes one contact sheet a motion (PNG), seen from the side; the ground is the line.
"""
import math
import os
import re
import struct
import sys
import zlib

T, SPIN, LEAN, THIGH_R, THIGH_L, KNEE_R, KNEE_L, ARM_R, ARM_L, OUT, ELBOW_R, ELBOW_L, HEAD, HOP = range(14)
HERE = os.path.dirname(os.path.abspath(__file__))
SRC = open(os.path.join(HERE, "../src/client/java/com/jaymospowers/client/stamina/EvadeKeys.java"), encoding="utf-8").read()
SPLAY = float(re.search(r"SPLAY = ([\d.]+)F", SRC).group(1))


def keys(name):
    body = re.search(r"float\[\]\[\] %s = \{(.*?)\n\t\};" % name, SRC, re.S).group(1)
    rows = [[float(n) for n in re.findall(r"(-?[\d.]+)F", row)] for row in re.findall(r"\{([^}]*)\}", body)]
    assert rows and all(len(r) == 14 for r in rows), name
    return rows


def at(ks, t):
    last = len(ks) - 1
    i = 0
    while i < last - 1 and t >= ks[i + 1][T]:
        i += 1
    a, b = ks[i], ks[i + 1]
    span = b[T] - a[T]
    u = min(1.0, max(0.0, (t - a[T]) / span))

    def slope(j, s):
        return (ks[j + 1][s] - ks[j - 1][s]) / (ks[j + 1][T] - ks[j - 1][T])
    out = [0.0] * 14
    for s in range(1, 14):
        ma = 0.0 if i == 0 else slope(i, s) * span
        mb = 0.0 if i + 1 == last else slope(i + 1, s) * span
        out[s] = (2*u**3 - 3*u*u + 1)*a[s] + (u**3 - 2*u*u + u)*ma + (3*u*u - 2*u**3)*b[s] + (u**3 - u*u)*mb
    return out


def mul(a, b):
    return [[sum(a[i][k]*b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]


def app(m, v):
    return tuple(sum(m[i][k]*v[k] for k in range(3)) for i in range(3))


def rx(a):
    c, s = math.cos(a), math.sin(a)
    return [[1, 0, 0], [0, c, -s], [0, s, c]]


def rz(a):
    c, s = math.cos(a), math.sin(a)
    return [[c, -s, 0], [s, c, 0], [0, 0, 1]]


I = [[1, 0, 0], [0, 1, 0], [0, 0, 1]]
HIP = (0, 12, 0)


def boxes(f):
    """[(name, colour, 8 corners)] in model pixels (y down, forward -z), before the ground is found."""
    lean = rx(f[LEAN])
    spin = rx(f[SPIN])
    out = []

    def about_hip(m, p):
        d = app(m, (p[0], p[1] - 12, p[2]))
        return (d[0], d[1] + 12, d[2])

    def add(name, colour, pivot, rot, box, joint=None, bend=0.0, upper=True):
        x0, y0, z0, w, h, d = box
        pieces = [(name, y0, y0 + h, I)] if joint is None else [(name, y0, joint, I), (name + "_low", joint, y0 + h, rx(bend))]
        for nm, ya, yb, br in pieces:
            pts = []
            for k in range(8):
                p = (x0 + w*(k & 1), yb if k & 2 else ya, z0 + d*(k >> 2 & 1))
                if br is not I:
                    q = app(br, (p[0], p[1] - joint, p[2]))
                    p = (q[0], q[1] + joint, q[2])
                q = app(rot, p)
                p = (q[0] + pivot[0], q[1] + pivot[1], q[2] + pivot[2])
                if upper:
                    p = about_hip(lean, p)
                pts.append(about_hip(spin, p))
            out.append((nm, colour, pts))

    add("body", (60, 150, 160), (0, 0, 0), I, (-4, 0, -2, 8, 12, 4))
    add("head", (214, 170, 130), (0, 0, 0), rx(f[HEAD]), (-4, -8, -4, 8, 8, 8))
    add("armR", (180, 120, 90), (-5, 2, 0), mul(rz(f[OUT]), rx(f[ARM_R])), (-3, -2, -2, 4, 12, 4), 4, -f[ELBOW_R])
    add("armL", (230, 190, 150), (5, 2, 0), mul(rz(-f[OUT]), rx(f[ARM_L])), (-1, -2, -2, 4, 12, 4), 4, -f[ELBOW_L])
    for n, s, th, kn, c in (("legR", -1, f[THIGH_R], f[KNEE_R], (50, 50, 120)), ("legL", 1, f[THIGH_L], f[KNEE_L], (90, 90, 190))):
        splay = SPLAY * min(1.0, max(0.0, -th))
        add(n, c, (1.9*s, 12, 0), mul(rz(-splay*s), rx(th)), (-2, 0, -2, 4, 12, 4), 6, kn, upper=False)
    return out


# a chest plate stands this far off the trunk (pixels)
ARMOUR = 1.0


def hull_depth(box, p):
    """How far inside an (oriented) box a point is (0 outside)."""
    o = box[0]
    best = 1e9
    for k in (1, 2, 4):
        e = tuple(box[k][i] - o[i] for i in range(3))
        n = math.sqrt(sum(x*x for x in e))
        d = sum((p[i] - o[i])*e[i] for i in range(3))/n
        best = min(best, d, n - d)
    return max(0.0, best + ARMOUR)


W, H, S, GROUND = 190, 190, 4.0, 165


def draw(parts, lift, low):
    img = [[(235, 238, 232)]*W for _ in range(H)]
    zb = [[-1e9]*W for _ in range(H)]
    for x in range(W):
        img[GROUND][x] = (120, 110, 90)
    for _, c, pts in parts:
        # seen from the body's right, forward to the right, a little from above
        v = [(W/2 - p[2]*S + p[0]*0.6, GROUND - (24 - p[1] + lift)*S + p[0]*0.4, -p[0]) for p in pts]
        for q in ((0, 1, 3, 2), (4, 5, 7, 6), (0, 1, 5, 4), (2, 3, 7, 6), (0, 2, 6, 4), (1, 3, 7, 5)):
            shade = 0.75 + 0.05*(q[0] + q[1])
            for tri in ((q[0], q[1], q[2]), (q[0], q[2], q[3])):
                (x0, y0, z0), (x1, y1, z1), (x2, y2, z2) = (v[k] for k in tri)
                den = (y1-y2)*(x0-x2) + (x2-x1)*(y0-y2)
                if abs(den) < 1e-6:
                    continue
                for y in range(max(0, int(min(y0, y1, y2))), min(H - 1, int(max(y0, y1, y2)) + 1) + 1):
                    for x in range(max(0, int(min(x0, x1, x2))), min(W - 1, int(max(x0, x1, x2)) + 1) + 1):
                        a = ((y1-y2)*(x-x2) + (x2-x1)*(y-y2))/den
                        b = ((y2-y0)*(x-x2) + (x0-x2)*(y-y2))/den
                        if a < 0 or b < 0 or a + b > 1:
                            continue
                        z = a*z0 + b*z1 + (1-a-b)*z2
                        if z > zb[y][x]:
                            zb[y][x] = z
                            img[y][x] = tuple(int(min(255, k*shade)) for k in c)
    return img


def png(path, rows):
    raw = b"".join(b"\0" + bytes(v for px in r for v in px) for r in rows)

    def chunk(t, d):
        return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d))
    with open(path, "wb") as f:
        f.write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", len(rows[0]), len(rows), 8, 2, 0, 0, 0))
                + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b""))


def main(out):
    os.makedirs(out, exist_ok=True)
    bad = False
    for name in ("DASH", "BACK", "ROLL"):
        ks = keys(name)
        frames, hips, worst, jump, under = [], None, (0, None), (0, 0), 0.0
        t = 0.0
        while t <= ks[-1][T] + 1e-6:
            parts = boxes(at(ks, t))
            low = max(p[1] for _, _, pts in parts for p in pts)
            lift = low - 24 + max(0.0, at(ks, t)[HOP])
            under = max(under, max(p[1] for _, _, pts in parts for p in pts) - lift - 24)
            by = {n: pts for n, _, pts in parts}
            for limb in ("legR_low", "legL_low", "armR_low", "armL_low"):
                for p in by[limb]:
                    d = hull_depth(by["body"], p)
                    if d > worst[0]:
                        worst = (d, "%s at %.1f" % (limb, t))
            if hips is not None and abs(lift - hips) > jump[0]:
                jump = (abs(lift - hips), t)
            hips = lift
            if abs(t - round(t)) < 1e-6:
                frames.append(draw(parts, lift, low))
            t += 0.5
        print("%s: deepest under the ground %.3f px; deepest limb in the trunk %.2f px (%s); most the body moves up or down in half a tick %.2f px (at %.1f)"
              % (name, under, worst[0], worst[1], jump[0], jump[1]))
        bad |= under > 0.01
        cols = 7
        rows = []
        while len(frames) % cols:
            frames.append([[(255, 255, 255)]*W for _ in range(H)])
        for i in range(0, len(frames), cols):
            for y in range(H):
                rows.append([px for f in frames[i:i + cols] for px in f[y]])
        png(os.path.join(out, name.lower() + ".png"), rows)
    sys.exit(1 if bad else 0)


main(sys.argv[1])

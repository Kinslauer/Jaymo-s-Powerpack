"""Paint the opaque animated portal wing membranes, armored wing bone swatches, crown and Sovereign skins."""
from math import atan2, hypot, sin, tau
from pathlib import Path
from random import Random
import struct
import zlib

OUT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/jaymospowers/textures/entity"
VOID = ["#0c091c", "#211439", "#41285c", "#674796", "#a364ed", "#e4a6ff", "#fff6ff"]
FIRE = ["#1b0d18", "#3e1725", "#712335", "#b63228", "#ff6025", "#ffb135", "#fff6a0"]
END = ["#03080f", "#091621", "#102b37", "#1b4652", "#33797e", "#69cfc0", "#d4fff4"]


def parse_color(c):
    if isinstance(c, tuple):
        return c
    h = c.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), 255)


class Canvas:
    """Zero-dependency RGBA image buffer with PNG read/write."""

    def __init__(self, w, h, buf=None):
        self.w = w
        self.h = h
        self.buf = bytearray(w * h * 4) if buf is None else bytearray(buf)

    def paste(self, color, box):
        rgba = bytes(parse_color(color))
        x0, y0, x1, y1 = box
        for py in range(max(0, y0), min(self.h, y1)):
            row = py * self.w * 4
            for px in range(max(0, x0), min(self.w, x1)):
                self.buf[row + px * 4 : row + px * 4 + 4] = rgba

    def save(self, path):
        raw = bytearray()
        stride = self.w * 4
        for py in range(self.h):
            raw.append(0)
            s = py * stride
            raw.extend(self.buf[s : s + stride])

        def chunk(tag, data):
            return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

        ihdr = struct.pack(">IIBBBBB", self.w, self.h, 8, 6, 0, 0, 0)
        path.write_bytes(
            b"\x89PNG\r\n\x1a\n"
            + chunk(b"IHDR", ihdr)
            + chunk(b"IDAT", zlib.compress(bytes(raw), 9))
            + chunk(b"IEND", b"")
        )

    @classmethod
    def open(cls, path):
        data = path.read_bytes()
        pos = 8
        idat = bytearray()
        w = h = ct = 0
        while pos < len(data):
            ln = struct.unpack(">I", data[pos : pos + 4])[0]
            tag = data[pos + 4 : pos + 8]
            chunk = data[pos + 8 : pos + 8 + ln]
            pos += 12 + ln
            if tag == b"IHDR":
                w, h, _, ct = struct.unpack(">IIBB", chunk[:10])
            elif tag == b"IDAT":
                idat.extend(chunk)
        raw = zlib.decompress(bytes(idat))
        bpp = 4 if ct == 6 else 3
        stride = w * bpp
        prev = bytearray(stride)
        out = bytearray(w * h * 4)
        idx = 0
        for py in range(h):
            ft = raw[idx]
            idx += 1
            row = bytearray(raw[idx : idx + stride])
            idx += stride
            for i in range(stride):
                a = row[i - bpp] if i >= bpp else 0
                b = prev[i]
                c = prev[i - bpp] if i >= bpp else 0
                if ft == 1:
                    row[i] = (row[i] + a) & 255
                elif ft == 2:
                    row[i] = (row[i] + b) & 255
                elif ft == 3:
                    row[i] = (row[i] + ((a + b) >> 1)) & 255
                elif ft == 4:
                    p = a + b - c
                    pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                    pr = a if pa <= pb and pa <= pc else (b if pb <= pc else c)
                    row[i] = (row[i] + pr) & 255
            for px in range(w):
                dst = (py * w + px) * 4
                src = px * bpp
                out[dst : dst + 3] = row[src : src + 3]
                out[dst + 3] = row[src + 3] if bpp == 4 else 255
            prev = row
        return cls(w, h, out)


def void_skin():
    """Convergence under its spines: open void with the End's stars in it, as Nadir is, and only eyes on it."""
    im = Canvas.open(OUT / "riftstrider.png")
    rng = Random(90)
    for x, y, w, h in [(0, 0, 32, 16), (0, 16, 56, 16), (16, 48, 32, 16)]:
        for a in range(x, x + w):
            for b in range(y, y + h):
                star = rng.random()
                color = "#a9f5e6" if star < 0.012 else END[4] if star < 0.045 else END[3] if star < 0.09 else "#050b12" if star < 0.5 else "#02060b"
                if b == 12 and a in (9, 10, 13, 14):
                    color = END[6 if a in (9, 14) else 5]
                im.paste(color, (a, b, a + 1, b + 1))
    im.save(OUT / "sovereign_convergence.png")


def skin(name):
    im = Canvas.open(OUT / "riftstrider.png")
    for x, y, w, h in [(0, 0, 32, 16), (0, 16, 56, 16), (16, 48, 32, 16)]:
        for a in range(x, x + w):
            for b in range(y, y + h):
                front = 20 <= a < 28 and 20 <= b < 32
                face = 8 <= a < 16 and 8 <= b < 16
                hot = name == "infernal"
                p = FIRE if hot else VOID
                color = p[1 if (a * 31 + b * 11) % 7 < 2 else 0]
                if face:
                    if b == 12 and a not in (11, 12):
                        color = VOID[6 if a in (9, 14) else 5]
                    elif b == 11 or (b == 9 and a in (8, 15)):
                        color = p[2]
                elif front:
                    dx, dy = abs(a - 23.5), abs(b - 24.5)
                    r = hypot(dx, dy)
                    if hot:
                        color = p[6 if dx < 1 and dy < 3 else 4 if r < 3 else 1]
                    else:
                        color = p[0 if r < 1.6 else 5 if r < 2.3 else 3 if r < 3 else 1]
                    if dy > 3 and dx == 0.5:
                        color = p[4]
                elif b % 16 in (4, 10, 14):
                    color = p[2]
                elif (a + b // 3) % 7 == 0 and b % 16 >= 6:
                    color = p[4 if hot else 3]
                im.paste(color, (a, b, a + 1, b + 1))
    im.save(OUT / f"sovereign_{name}.png")


def portal(name, frame):
    hot = name == "infernal"
    p = END if name == "convergence" else FIRE if hot else VOID
    atlas = Canvas(128, 64)
    rng = Random(417)

    # (0..48, 0..36): 100% opaque animated portal membrane sheet for continuous jointed wings.
    # v=0..1 is the leading arm rim; v=34..35 is the trailing scalloped rim with travelling shimmer.
    for y in range(36):
        for x in range(48):
            rim = y <= 1 or y >= 34 or x >= 46
            pulse = (x - 3 * frame + (y // 4) * 2) % 8
            if rim:
                if y == 35 or x == 47:
                    c = p[6 if pulse == 0 else 5 if pulse < 4 else 4]
                elif y == 34 or y == 0 or x == 46:
                    c = p[5 if pulse < 2 else 4 if pulse < 5 else 3]
                else:
                    c = p[4 if pulse == 0 else 3]
            elif hot:
                dx, dy = (x - 22.0) * 0.24, (y - 17.0) * 0.24
                swirl = sin(hypot(dx, dy) * 2.1 - atan2(dy, dx) * 1.5 + frame * tau / 4.0)
                rib = 1.0 if (x + y // 2) % 11 == 0 else 0.0
                idx = max(0, min(6, round(2.7 + 1.5 * swirl + 0.9 * rib)))
                c = p[idx]
            else:
                star = ((x + frame * 2) % 48 * 37 + y * 17 + (x // 6) * 13) % 53
                streak = (x - y + frame * 3) % 15 == 0 and (x + y) % 3 == 0
                if star < 2:
                    c = p[6]
                elif star == 7:
                    c = "#62dbc9" if name == "void" else p[5]
                elif streak:
                    c = p[3 if name == "convergence" else 2]
                else:
                    c = p[rng.choice((0, 0, 1, 1, 2))]
            atlas.paste(c, (x, y, x + 1, y + 1))

    # (50..60, 0..36): opaque shaded wing bone swatches (primary arm bone, luminous finger rib, joint spur).
    for y in range(36):
        band = y // 12
        for x in range(10):
            edge = x in (0, 9)
            center = x in (4, 5)
            if name == "convergence" and band < 2:
                # its spines are also its armour: plain against the dark they lie over
                shimmer = band == 1 and (y - frame * 2) % 6 == 0
                c = p[1 if edge else 6 if center and shimmer else 5 if center and band == 1 else 4 if x in (1, 8) else 3]
            elif band == 0:
                c = p[3 if edge else 2 if (x + y) % 4 == 0 else 1]
            elif band == 1:
                shimmer = ((y - frame * 2) % 6) == 0
                c = p[5 if center and shimmer else 4 if center else 2 if edge else 1]
            else:
                c = p[6 if y % 12 >= 8 else 5 if center or y % 12 >= 4 else 3]
            atlas.paste(c, (50 + x, y, 51 + x, y + 1))

    # (64..88, 0..8): Convergence's armour plate, lit at the rim and darker towards the spine down its middle.
    if name == "convergence":
        for y in range(8):
            for x in range(24):
                rim = x in (0, 23) or y in (0, 7)
                lit = (x + y - 2 * frame) % 8 == 0
                c = p[6 if rim and lit else 5 if rim else 4 if y in (1, 6) else 3 if y in (2, 5) else 2]
                atlas.paste(c, (64 + x, y, 65 + x, y + 1))

    # (0..64, 38..64): dark armor, jaw and Convergence's animated void-flaming crown.
    for y in range(38, 64):
        for x in range(64):
            c = p[2 if (x + y) % 5 == 0 else 1]
            if y in (42, 51, 60):
                c = p[4 if x % 3 else 3]
            atlas.paste(c, (x, y, x + 1, y + 1))
    if name == "convergence":
        atlas.paste((0, 0, 0, 0), (40, 54, 60, 62))
        heights = (
            (7, 4, 5, 3, 8, 6, 4, 6, 4, 7),
            (6, 5, 6, 4, 7, 8, 3, 5, 5, 6),
            (8, 4, 5, 4, 6, 7, 4, 6, 3, 7),
            (7, 3, 6, 4, 8, 7, 4, 5, 4, 8),
        )
        for x, height in enumerate(heights[frame]):
            tooth = (4, 2, 3, 2, 5, 5, 2, 3, 2, 4)[x]
            for y in range(height):
                shade = 4 if y == height - 1 else 5 if y >= tooth else 2
                if y == tooth - 1 or y == 0:
                    shade = 6 if x in (4, 5) else 5
                for u in (40 + x, 59 - x):
                    atlas.paste(p[shade], (u, 61 - y, u + 1, 62 - y))
    atlas.save(OUT / f"sovereign_{name}_{frame}.png")


if __name__ == "__main__":
    for look in ("void", "infernal", "convergence"):
        if look == "convergence":
            void_skin()
        else:
            skin(look)
        for tick in range(4):
            portal(look, tick)
    print("sovereign skins and portal wing atlases written")

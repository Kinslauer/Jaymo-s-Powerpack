"""Paint the Riftstrider skin and the opaque void membrane and bone swatches for its jointed wings."""
from pathlib import Path
from random import Random
import struct
import zlib

OUT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/jaymospowers/textures/entity"
rng = Random(197)
dark = ["#110e1b", "#191528", "#211b34", "#2d2444", "#443364", "#63498b"]
rift = ["#6736a8", "#a554ec", "#e790ff", "#ffddff"]


def parse_color(c):
    h = c.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), 255)


class Canvas:
    def __init__(self, w, h):
        self.w = w
        self.h = h
        self.buf = bytearray(w * h * 4)

    def paint(self, x, y, color):
        i = (y * self.w + x) * 4
        self.buf[i : i + 4] = bytes(parse_color(color))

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


skin = Canvas(64, 64)
wings = Canvas(64, 48)

# Keep the outer skin layers clear. Alternating bands frame a slit through the sternum.
for u, v, w, h in [(0, 0, 32, 16), (0, 16, 56, 16), (16, 48, 32, 16)]:
    for y in range(h):
        for x in range(w):
            skin.paint(u + x, v + y, dark[rng.choice([0, 1, 1, 2])])
for x in range(8):
    edge = min(x, 7 - x)
    skin.paint(8 + x, 8, dark[3])
    skin.paint(8 + x, 9 + edge // 2, dark[2])
    if edge < 3:
        skin.paint(8 + x, 12, rift[[1, 3, 2][edge]])
    for y in range(12):
        color = dark[1]
        if y in (edge, edge + 3, edge + 6):
            color = dark[4 if y == edge else 3]
        if edge == 3 and 2 <= y <= 8:
            color = rift[3 - abs(y - 5)]
        if edge == 2 and y in (4, 5, 6):
            color = rift[1]
        skin.paint(20 + x, 20 + y, color)
        skin.paint(32 + x, 20 + y, dark[4 if edge == 3 or y == edge else 1])
for u, v in [(40, 16), (32, 48), (0, 16), (16, 48)]:
    for x in range(16):
        for y in (0, 1, 6, 10):
            skin.paint(u + x, v + 4 + y, dark[4 if y in (0, 6) else 3])
        if x % 4 == 1:
            for y in range(7, 12):
                skin.paint(u + x, v + 4 + y, rift[1 if y == 11 else 0])

# (0..48, 0..32): 100% opaque Enderman-void membrane with glowing violet rift veins and shimmering edge.
for y in range(32):
    for x in range(48):
        if y >= 30 or x == 47:
            color = rift[3 if (x + y) % 5 == 0 else 2 if y == 31 or x == 47 else 1]
        elif y == 0:
            color = dark[5]
        elif (x * 3 + y * 2) % 19 == 0 or (x - y * 2) % 23 == 0:
            color = rift[2 if (x + y) % 4 == 0 else 0]
        elif (x * 31 + y * 17) % 41 == 0:
            color = rift[3]
        else:
            color = dark[1 + (x + y) % 2 if y > 22 else (x + y) % 2]
        wings.paint(x, y, color)

# (50..62, 0..32): opaque bone swatches (arm bone, violet-veined finger rib, joint spur).
for y in range(32):
    band = min(2, y // 11)
    for x in range(12):
        edge = x in (0, 11)
        center = x in (5, 6)
        if band == 0:
            color = dark[4 if edge else 2 if (x + y) % 4 == 0 else 1]
        elif band == 1:
            color = rift[1 if center else 0] if center else dark[3 if edge else 1]
        else:
            color = rift[3 if y % 11 >= 7 else 2 if center or y % 11 >= 3 else 0]
        wings.paint(50 + x, y, color)

for y in range(32, 42):
    for x in range(16):
        wings.paint(x, y, dark[4 if y == 39 else 2])

# (20..30, 33..45): a spine rolled round the edge of a plate.
for y in range(12):
    for x in range(10):
        wings.paint(20 + x, 33 + y, rift[3 if x in (4, 5) and y < 2 else 2 if 2 <= x < 8 else 1])

skin.save(OUT / "riftstrider.png")
wings.save(OUT / "riftstrider_wings.png")
print("riftstrider skin and wing atlas written")

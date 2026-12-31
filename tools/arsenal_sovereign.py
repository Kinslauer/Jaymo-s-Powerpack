"""Paint the six portal wings, travelling stars, furnace eddies and Sovereign skins."""
from math import atan2, hypot, sin, tau
from pathlib import Path
from random import Random

from PIL import Image

OUT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/jaymospowers/textures/entity"
VOID = ["#0c091c", "#211439", "#41285c", "#674796", "#a364ed", "#e4a6ff", "#fff6ff"]
FIRE = ["#1b0d18", "#3e1725", "#712335", "#b63228", "#ff6025", "#ffb135", "#fff6a0"]
END = ["#03080f", "#091621", "#102b37", "#1b4652", "#33797e", "#69cfc0", "#d4fff4"]
WINGS = [(28, 10), (25, 9), (19, 8)]


def skin(name):
    im = Image.open(OUT / "riftstrider.png").convert("RGBA")
    for x, y, w, h in [(0, 0, 32, 16), (0, 16, 56, 16), (16, 48, 32, 16)]:
        for a in range(x, x + w):
            for b in range(y, y + h):
                front = 20 <= a < 28 and 20 <= b < 32
                face = 8 <= a < 16 and 8 <= b < 16
                hot = name == "infernal"
                p = END if name == "convergence" else FIRE if hot else VOID
                color = p[1 if (a * 31 + b * 11) % 7 < 2 else 0]
                if face:
                    if b == 12 and a not in (11, 12):
                        color = (END if name == "convergence" else VOID)[6 if a in (9, 14) else 5]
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
    atlas = Image.new("RGBA", (128, 64))
    rng = Random(417)
    for i, (w, h) in enumerate(WINGS):
        v = i * 12
        for x in range(w):
            t = x / (w - 1)
            start = round(2 * (1 - t)) if hot else round(2 * sin(t * 3.14))
            stop = h - round((h - 1) * max(0, (t - 0.55) / 0.45))
            if hot and x % 7 in (4, 5) and t < 0.8:
                stop -= 2
            for y in range(start, max(start + 1, stop)):
                dx, dy = (x - w / 2) * 0.42, y - h / 2
                if y == start or y == stop - 1:
                    c = p[3 if y == start else 5]
                    if name == "convergence":
                        # Travelling highlights outline the opaque End sky on both faces.
                        pulse = (x - 2 * frame + i * 3) % 8
                        c = p[6 if pulse == 0 else 5 if pulse < 3 or y == stop - 1 else 4]
                elif hot:
                    c = p[round(2.5 + 1.4 * sin(hypot(dx, dy) * 2 - atan2(dy, dx) + frame * tau / 4))]
                else:
                    star = ((x + frame) % w * 37 + y * 13 + i * 19) % 47
                    c = p[6] if star < 3 else "#62dbc9" if star == 8 else p[rng.choice((0, 0, 1, 2))]
                for u in (1 + x, 2 * w + 1 - x):
                    atlas.paste(c, (u, v + y + 1, u + 1, v + y + 2))
    for y in range(38, 64):
        for x in range(64):
            c = p[2 if (x + y) % 5 == 0 else 1]
            if y in (42, 51, 60):
                c = p[4 if x % 3 else 3]
            atlas.paste(c, (x, y, x + 1, y + 1))
    if name == "convergence":
        # Five teeth around the circlet. The pale cores stay anchored as the flames flicker.
        atlas.paste((0, 0, 0, 0), (40, 54, 60, 62))
        heights = ((7, 4, 5, 3, 8, 6, 4, 6, 4, 7), (6, 5, 6, 4, 7, 8, 3, 5, 5, 6),
                   (8, 4, 5, 4, 6, 7, 4, 6, 3, 7), (7, 3, 6, 4, 8, 7, 4, 5, 4, 8))
        for x, height in enumerate(heights[frame]):
            tooth = (4, 2, 3, 2, 5, 5, 2, 3, 2, 4)[x]
            for y in range(height):
                shade = 4 if y == height - 1 else 5 if y >= tooth else 2
                if y == tooth - 1 or y == 0:
                    shade = 6 if x in (4, 5) else 5
                for u in (40 + x, 59 - x):
                    atlas.paste(p[shade], (u, 61 - y, u + 1, 62 - y))
        # Bevels, dark seams and luminous rivets on the plate faces.
        for u, v, w, h, d in [(62, 0, 9, 8, 7), (64, 16, 10, 3, 8), (64, 28, 8, 3, 6),
                              (64, 38, 7, 2, 5), (94, 0, 9, 4, 8), (100, 13, 7, 3, 7),
                              (100, 24, 5, 5, 6), (100, 36, 7, 1, 6), (64, 46, 5, 5, 5),
                              (84, 46, 5, 2, 6), (106, 46, 5, 3, 6)]:
            for y in range(d + h):
                for x in range(2 * (w + d)):
                    edge = x % (w + d) in (0, d)
                    shade = 3 if y < d else 2 if x % (w + d) >= d else 1
                    if y == d:
                        shade = 5 if edge else 4
                    elif y == d + h - 1:
                        shade = 0
                    elif edge:
                        shade = 3
                    atlas.paste(p[shade], (u + x, v + y, u + x + 1, v + y + 1))
    atlas.save(OUT / f"sovereign_{name}_{frame}.png")


if __name__ == "__main__":
    for look in ("void", "infernal", "convergence"):
        skin(look)
        for tick in range(4):
            portal(look, tick)

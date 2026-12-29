"""Draws the gold over the whole body, for the Solmeri's ultimate (Andy's pick, 2026-12-29: "gold covers your whole body").

Reads the shoulder-high arm coat (solmeri_4.png) for its four golds and its arms, and writes beside it, on the skin's own
layout: solmeri_whole.png (plates over the chest, back, legs, neck and head, the face left open) and solmeri_whole_glow.png
(the plates' lit upper edges, white, tinted in the game). Run from the repo root before tools/lodestone_bands.py, which bands
a lodestone's copy: python3 tools/solmeri_whole.py
"""
from pathlib import Path

from PIL import Image

DIR = Path("kingdoms/src/main/resources/assets/jaymoskingdoms/textures/entity/valor")
SEAM, DARK, GOLD, LIGHT = (74, 44, 24, 255), (112, 68, 36, 255), (168, 118, 60, 255), (201, 149, 80, 255)
CLEAR = (0, 0, 0, 0)


def sides(u, v, w, h, d):
    """A box's six faces on the skin: name -> (x, y, width, height)."""
    return {"top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d), "right": (u, v + d, d, h), "front": (u + d, v + d, w, h),
            "left": (u + d + w, v + d, d, h), "back": (u + 2 * d + w, v + d, w, h)}


BODY, HEAD = sides(16, 16, 8, 12, 4), sides(0, 0, 8, 8, 8)
LEGS = [sides(0, 16, 4, 12, 4), sides(16, 48, 4, 12, 4)]
ARMS = [sides(40, 16, 4, 12, 4), sides(32, 48, 4, 12, 4)]


def lames(x, y, high=3, shift=0):
    """Bands of plate, one over the next: lit along the top, a seam under each."""
    row = (y + shift) % high
    return SEAM if row == high - 1 else GOLD if row == 0 else DARK


def chest(x, y):
    """The breastplate: two plates meeting in the middle, then bands down to the belt."""
    in_ = min(x, 7 - x)
    if y < 5:
        if in_ == 3 and y > 0 or y == 4 and in_ > 0:
            return SEAM
        return LIGHT if y == 1 and in_ in (1, 2) else GOLD if y < 2 or in_ == 0 else DARK
    return SEAM if in_ == 3 and y > 5 and y % 3 == 0 else lames(x, y, 3, 1)


def back(x, y):
    """The shoulder blades, the spine down the middle, bands across."""
    in_ = min(x, 7 - x)
    if in_ == 3:
        return LIGHT if y % 3 == 0 else GOLD if y % 3 == 1 else SEAM
    return (SEAM if y == 5 or in_ == 2 and y > 0 else GOLD if y < 2 else DARK) if y < 6 else lames(x, y, 3)


def leg(front):
    def at(x, y):
        """The thigh in long plates, the knee's own, then the greave down to the foot."""
        if y in (4, 7):
            return SEAM
        if y in (5, 6):
            return (LIGHT if y == 5 else GOLD) if front and x in (1, 2) else DARK
        if y >= 10:
            return SEAM if y == 10 else GOLD if front else DARK
        return SEAM if x == 0 and not front else GOLD if x in (1, 2) and front or y in (0, 8) else DARK
    return at


def head(face):
    def at(x, y):
        """A close cap over the skull and round the jaw; the eyes, nose and mouth bare."""
        if face == "front":
            if y == 0 or y == 1 and x in (0, 7) or y == 1 and 2 < x < 5:
                return GOLD if y == 0 else LIGHT
            return DARK if x in (0, 7) and y in (2, 6) else GOLD if y == 7 and x in (0, 7) else SEAM if y == 7 and x in (1, 6) else CLEAR
        if face == "top":
            return LIGHT if x in (3, 4) and y % 3 != 2 else SEAM if x in (2, 5) else GOLD if y % 4 == 0 else DARK
        if face == "bottom":
            return CLEAR
        return lames(x, y, 4, x // 4 * 2)
    return at


def paint(im, rect, at):
    x0, y0, w, h = rect
    for y in range(h):
        for x in range(w):
            im.putpixel((x0 + x, y0 + y), at(x, y))


def main() -> None:
    arms = Image.open(DIR / "solmeri_4.png").convert("RGBA")
    im = Image.new("RGBA", (64, 64), CLEAR)
    for name, rect in BODY.items():
        paint(im, rect, chest if name == "front" else back if name == "back" else lames if name in ("left", "right") else (lambda x, y: DARK))
    for box in LEGS:
        for name, rect in box.items():
            paint(im, rect, leg(name == "front") if name not in ("top", "bottom") else (lambda x, y: GOLD if (x + y) % 3 else SEAM))
    for name, rect in HEAD.items():
        paint(im, rect, head(name))
    for box in ARMS:
        for x0, y0, w, h in box.values():
            for y in range(y0, y0 + h):
                for x in range(x0, x0 + w):
                    own = arms.getpixel((x, y))
                    im.putpixel((x, y), own if own[3] else lames(x - x0, y - y0, 3))
    im.save(DIR / "solmeri_whole.png")
    glow = Image.new("RGBA", (64, 64), CLEAR)
    for y in range(64):
        for x in range(64):
            if im.getpixel((x, y)) == LIGHT or im.getpixel((x, y)) == GOLD and (y == 0 or im.getpixel((x, y - 1)) in (SEAM, CLEAR)):
                glow.putpixel((x, y), (255, 255, 255, 255 if im.getpixel((x, y)) == LIGHT else 150))
    glow.save(DIR / "solmeri_whole_glow.png")


if __name__ == "__main__":
    main()

"""Checks MCA clothing pictures (64x64, wide arms, head and skin left empty) and draws them from four sides.

Run: python tools/clothing_check.py <picture.png ...> [--sheet out.png]
Exits 1 if any picture has a fault. Needs Pillow.
"""
import sys

from PIL import Image

# each part: base layer corner, raised layer corner, box width, height, depth
PARTS = {
    "head": ((0, 0), (32, 0), 8, 8, 8),
    "body": ((16, 16), (16, 32), 8, 12, 4),
    "right arm": ((40, 16), (40, 32), 4, 12, 4),
    "left arm": ((32, 48), (48, 48), 4, 12, 4),
    "right leg": ((0, 16), (0, 32), 4, 12, 4),
    "left leg": ((16, 48), (0, 48), 4, 12, 4),
}
MOST_COLOURS = 60


def faces(corner, w, h, d):
    """The six faces of a part's box as (x, y, width, height)."""
    x, y = corner
    return {
        "top": (x + d, y, w, d), "bottom": (x + d + w, y, w, d), "right": (x, y + d, d, h),
        "front": (x + d, y + d, w, h), "left": (x + d + w, y + d, d, h), "back": (x + 2 * d + w, y + d, w, h),
    }


def faults(img):
    if img.size != (64, 64):
        return [f"is {img.size[0]}x{img.size[1]}, not 64x64"]
    out = []
    px = img.load()
    painted = {(x, y) for x in range(64) for y in range(64) if px[x, y][3]}
    if any(px[x, y][3] not in (0, 255) for x, y in painted):
        out.append("has half-transparent pixels")
    if any(x < 32 and y < 16 for x, y in painted):
        out.append("paints the head (x 0-31, y 0-15)")
    used = set()
    for base, raised, w, h, d in PARTS.values():
        for corner in (base, raised):
            for x, y, fw, fh in faces(corner, w, h, d).values():
                used |= {(i, j) for i in range(x, x + fw) for j in range(y, y + fh)}
    stray = painted - used
    if stray:
        out.append(f"paints {len(stray)} pixels no part uses, such as {min(stray)}")
    colours = len({px[p] for p in painted})
    if colours > MOST_COLOURS:
        out.append(f"has {colours} colours (at most {MOST_COLOURS})")
    if not painted:
        out.append("is empty")
    return out


def view(img, side):
    """The clothes on a figure from one side, 16x32."""
    out = Image.new("RGBA", (16, 32))
    if side in ("front", "back"):
        x_of = {"right arm": 0, "right leg": 4, "body": 4, "head": 4, "left leg": 8, "left arm": 12}
        if side == "back":
            x_of = {n: 16 - x - PARTS[n][2] for n, x in x_of.items()}
        order = ["head", "body", "right leg", "left leg", "right arm", "left arm"]
    else:
        x_of = {"head": 4, "body": 6, f"{side} leg": 6, f"{side} arm": 6}
        order = ["head", "body", f"{side} leg", f"{side} arm"]
    y_of = {"head": 0, "body": 8, "right arm": 8, "left arm": 8, "right leg": 20, "left leg": 20}
    for layer in (0, 1):
        for n in order:
            x, y, w, h = faces(PARTS[n][layer], *PARTS[n][2:])[side]
            out.alpha_composite(img.crop((x, y, x + w, y + h)), (x_of[n], y_of[n]))
    return out


def sheet(images, scale=10):
    """One row a picture: front, right, back, left, over plain grey with a bare figure behind."""
    out = Image.new("RGBA", (4 * 18, 34 * len(images)), (104, 108, 112, 255))
    bare = Image.new("RGBA", (64, 64), (188, 142, 112, 255))
    for row, img in enumerate(images):
        for col, side in enumerate(("front", "right", "back", "left")):
            at = (col * 18 + 1, row * 34 + 1)
            out.alpha_composite(view(bare, side), at)
            out.alpha_composite(view(img, side), at)
    return out.resize((out.width * scale, out.height * scale), Image.NEAREST)


def main():
    args = sys.argv[1:]
    to = None
    if "--sheet" in args:
        i = args.index("--sheet")
        to = args[i + 1]
        del args[i:i + 2]
    if not args:
        raise SystemExit(__doc__)
    images, bad = [], False
    for path in args:
        img = Image.open(path).convert("RGBA")
        found = faults(img)
        bad |= bool(found)
        print(path + ": " + ("; ".join(found) or "ok"))
        if img.size == (64, 64):
            images.append(img)
    if to and images:
        sheet(images).save(to)
        print("drew", to)
    raise SystemExit(1 if bad else 0)


if __name__ == "__main__":
    main()

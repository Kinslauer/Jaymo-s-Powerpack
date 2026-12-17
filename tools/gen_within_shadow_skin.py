"""Draws the Within's grey figure's skin (64x64, the player's layout): a faceless grey person, our own pixel work.

Each body part's faces are filled with a flat grey shaded by which way the face looks (tops lightest, bottoms darkest),
with a little speckle so it doesn't read as plastic, and two faint hollows where the eyes would be. The overlay layer is
left clear. Run from the repo root: python3 tools/gen_within_shadow_skin.py
"""
import random
from PIL import Image

OUT = "src/main/resources/assets/jaymospowers/textures/entity/within_shadow.png"
SHADE = {"top": 186, "bottom": 112, "right": 146, "front": 164, "left": 146, "back": 134}
# (u, v, width, height, depth) of each base-layer box
PARTS = [(0, 0, 8, 8, 8), (16, 16, 8, 12, 4), (40, 16, 4, 12, 4), (32, 48, 4, 12, 4), (0, 16, 4, 12, 4), (16, 48, 4, 12, 4)]


def faces(u, v, w, h, d):
    return {
        "top": (u + d, v, w, d),
        "bottom": (u + d + w, v, w, d),
        "right": (u, v + d, d, h),
        "front": (u + d, v + d, w, h),
        "left": (u + d + w, v + d, d, h),
        "back": (u + 2 * d + w, v + d, w, h),
    }


def main():
    rng = random.Random(1216)
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    px = img.load()
    for part in PARTS:
        for face, (x0, y0, fw, fh) in faces(*part).items():
            for y in range(y0, y0 + fh):
                for x in range(x0, x0 + fw):
                    g = SHADE[face] + rng.randint(-6, 6)
                    # a touch darker toward the bottom of each side face, as if lit from above
                    if face in ("front", "back", "left", "right"):
                        g -= int(14 * (y - y0) / max(1, fh - 1))
                    px[x, y] = (g, g, g + 4, 255)
    # two faint hollows for eyes on the face (head front is 8..16 x 8..16)
    for x, y in ((9, 12), (10, 12), (13, 12), (14, 12)):
        px[x, y] = (104, 104, 110, 255)
    img.save(OUT)


if __name__ == "__main__":
    main()

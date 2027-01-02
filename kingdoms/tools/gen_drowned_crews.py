"""The drowned in what they drowned in: skins for the sea's dead, made from the clothes our own sailors wear.

Andy (2027-01-01): "Our drowned should have various outfits that our sea faring MCA would, as they are the ones who would
have drowned." So each is a body the sea kept (blue-green and swollen, the heavy brow and hollow sockets of
gen_old_dead.py, hair gone to weed) in one of the outfits in skins/clothing/crew and skins/clothing/shore: sodden dark at
the hem, bleached by salt at the shoulders, holed where flesh or rib shows, with weed caught in it and barnacles on it.

- <role>_<n>.png: the body, a 64x64 skin in the drowned's layout (the player's: both arms and both legs have their own place).
- <role>_<n>_over.png: what hangs off it, for the drowned's outer layer: the coat's skirts and cuffs, strands of weed.

ROLES and COUNT must match DrownedCrews in the Java. Our own art throughout; seeded, so reruns give the same skins.

Run from the project root: python3 kingdoms/tools/gen_drowned_crews.py   (needs Pillow)
"""
import os
import random
from PIL import Image
import gen_old_dead as dead

ASSETS = os.path.join(dead.ROOT, "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms")
CLOTHES = os.path.join(ASSETS, "skins", "clothing")
OUT = os.path.join(ASSETS, "textures", "entity", "drowned_crew")
COUNT = 12


def crew(name, n):
    return ["crew/%s_%d" % (name, i) for i in range(n)]


ROLES = {
    "seaman": crew("seaman", 6),
    "fisher": ["shore/orr_%d" % i for i in range(4)] + ["shore/sarn_%d" % i for i in range(4)],
    "whaler": crew("seaman", 6),
    "pirate": crew("deckhand", 6) + crew("gunner", 4) + crew("bombardier", 2),
    "captain": crew("sea_captain", 4) + crew("master", 4) + crew("pirate_captain", 4),
}
FLESH = [(112, 158, 148), (126, 164, 160), (104, 144, 146), (134, 160, 142), (98, 136, 130)]
WEED = [(62, 84, 50), (48, 68, 44), (82, 96, 54), (72, 66, 40)]
SHELL = [(206, 200, 184), (168, 162, 150)]
SALT, MURK = (186, 196, 190), (34, 50, 52)
TAR, TAR_SEAM = (46, 42, 40), (82, 72, 58)
# (u, v, w, h, d) of each part, and of the clothes' second layer over it
PARTS = {"body": ((16, 16, 8, 12, 4), (16, 32)), "right_arm": ((40, 16, 4, 12, 4), (40, 32)), "left_arm": ((32, 48, 4, 12, 4), (48, 48)),
         "right_leg": ((0, 16, 4, 12, 4), (0, 32)), "left_leg": ((16, 48, 4, 12, 4), (0, 48))}
HAIR = ("bald", "short", "long", "beard")


def near(a, b):
    return sum(abs(a[i] - b[i]) for i in range(3))


def face(r, flesh, torn, hair):
    """The head's six faces and the hat layer's weed: {(x, y): colour} for the body and for what hangs off it."""
    body, over = {}, {}
    marks = dead.FACES[1 if torn else 0]
    weed = r.choice(WEED)
    for f, (u, v, w, h) in dead.faces(0, 0, 8, 8, 8).items():
        for y in range(h):
            for x in range(w):
                k = 1.0 if f == "front" else 0.86
                k *= 1.08 if y < 2 else 0.9 if y > 5 else 1.0
                k *= 1 + r.uniform(-0.05, 0.05)
                c = flesh
                if f == "front":
                    m = marks[y][x]
                    if m == ".":
                        c, k = dead.HOLE, 1.0
                    elif m == "B":
                        c, k = dead.mix(flesh, MURK, 0.6), 0.9
                    elif m == "b":
                        c = dead.mix(dead.BONE, flesh, 0.25)
                    elif m == ":":
                        c, k = dead.mix(flesh, MURK, 0.55), 0.8
                    elif m == "s":
                        k *= 0.84
                if f == "bottom":
                    k = 0.6
                if hair != "bald":
                    low = {"short": 2, "long": 7, "beard": 2}[hair]
                    lock = f == "top" or f in ("left", "right", "back") and y <= low - (x % 3 == 1) or f == "front" and y == 0
                    beard = hair == "beard" and (f == "front" and y >= 6 and m not in "." or f in ("left", "right") and y >= 5 and (x >= 5 if f == "right" else x <= 2))
                    if lock or beard:
                        c, k = weed, r.choice((0.72, 0.9, 1.08))
                body[(u + x, v + y)] = dead.shade(c, k)
    if hair in ("long", "beard"):
        # strands hanging clear of the head
        for f, (u, v, w, h) in dead.faces(0, 0, 8, 8, 8).items():
            if f in ("top", "bottom", "front") and not (f == "front" and hair == "beard"):
                continue
            for x in range(w):
                if r.random() < 0.45:
                    top = 6 if f == "front" else r.randint(0, 3)
                    for y in range(top, min(h, top + r.randint(2, 6))):
                        over[(u + x, v + y)] = dead.shade(weed, r.choice((0.8, 1.0, 1.15)))
    return body, over


def make(role, n):
    r = random.Random("%s/%d" % (role, n))
    source = ROLES[role]
    cloth = Image.open(os.path.join(CLOTHES, source[n % len(source)] + ".png")).convert("RGBA")
    torn = n >= COUNT // 2 if len(source) <= COUNT // 2 + 2 else n % 2 == 1
    flesh = r.choice(FLESH)
    hair = r.choice(HAIR)
    img, over = Image.new("RGBA", (64, 64)), Image.new("RGBA", (64, 64))

    def put(to, x, y, c, k=1.0):
        to.putpixel((x, y), dead.shade(c, k) + (255,))

    body, strands = face(r, flesh, torn, hair)
    for (x, y), c in body.items():
        put(img, x, y, c)
    for (x, y), c in strands.items():
        put(over, x, y, c)
    # a cap, a bandana or a captain's hat, as the clothes have it
    for y in range(16):
        for x in range(32, 64):
            p = cloth.getpixel((x, y))
            if p[3] > 128 and not (torn and role != "captain" and r.random() < 0.12):
                c = dead.mix(p[:3], MURK, 0.22)
                put(img, x, y, c)
                put(over, x, y, c)

    bare_foot = {side: role != "captain" and r.random() < 0.45 for side in ("right_leg", "left_leg")}
    cuff = {side: r.randint(6, 8) if torn else r.randint(8, 11) for side in PARTS}
    for part, ((u, v, w, h, d), (ou, ov)) in PARTS.items():
        for f, (fx, fy, fw, fh) in dead.faces(u, v, w, h, d).items():
            for y in range(fh):
                for x in range(fw):
                    px, py = fx + x, fy + y
                    down = 0 if f == "top" else 1 if f == "bottom" else y / 11
                    grain = 1 + r.uniform(-0.07, 0.07)
                    k = {"front": 1.0, "back": 0.9, "top": 1.05, "bottom": 0.62}.get(f, 0.84) * grain
                    base = cloth.getpixel((px, py))
                    top = cloth.getpixel((px - u + ou, py - v + ov))
                    c = top if top[3] > 128 else base
                    skin = dead.mix(flesh, MURK, 0.1 + 0.2 * down)
                    if c[3] <= 128:
                        put(img, px, py, skin, k)
                        continue
                    c = c[:3]
                    if role == "whaler" and part == "body" and f != "bottom" and not (f == "front" and x in (3, 4) and y < 8):
                        # an oilskin waistcoat over the shirt
                        c = TAR_SEAM if f in ("front", "back") and y in (4, 8) and x % 3 == 1 or y == 9 else TAR
                    elif role == "whaler" and part.endswith("leg") and y >= 6:
                        c = TAR if y > 6 else TAR_SEAM
                    # salt takes the colour out above, the murk darkens it below
                    c = dead.mix(c, SALT, 0.16 * (1 - down) + (0.05 if torn else 0))
                    c = dead.mix(c, MURK, 0.18 + 0.26 * down)
                    limb = part.endswith(("arm", "leg")) and f not in ("top", "bottom")
                    ragged = limb and y >= cuff[part] + ((x * 5 + y + n) % 3 - 1)
                    if ragged and (part.endswith("arm") or torn and y < 10 or bare_foot[part]):
                        c = dead.mix(dead.BONE, flesh, 0.35) if torn and x in (1, 2) else skin
                    put(img, px, py, c, k)
                    if top[3] > 128 and not ragged and f != "bottom":
                        put(over, px, py, c, k * 1.04)

        # holes: skin, and in the worst of them rib and bone
        (fx, fy, fw, fh) = dead.faces(u, v, w, h, d)["front" if r.random() < 0.7 else "back"]
        for _ in range(3 if torn else 1):
            x, y = fx + r.randrange(fw - 2), fy + r.randrange(1, 8)
            for dx, dy in r.choice((((0, 0), (1, 0), (1, 1)), ((0, 0), (1, 0), (2, 0), (1, 1)), ((0, 0), (0, 1), (1, 1)))):
                deep = torn and part == "body" and (y + dy) % 2 == 0
                put(img, x + dx, y + dy, dead.mix(dead.BONE, flesh, 0.3) if deep else dead.mix(flesh, MURK, 0.35), 0.92)
                over.putpixel((x + dx, y + dy), (0, 0, 0, 0))
        # weed wound round it, hanging clear; barnacles in twos and threes
        for f, (fx, fy, fw, fh) in dead.faces(u, v, w, h, d).items():
            if f in ("top", "bottom"):
                continue
            for x in range(fw):
                if r.random() < (0.3 if part == "body" else 0.2):
                    weed, top = r.choice(WEED), r.randint(0, 6)
                    for y in range(top, min(fh, top + r.randint(2, 6))):
                        put(over, fx + x, fy + y, weed, r.choice((0.78, 0.95, 1.12)))
            if r.random() < 0.3:
                x, y = fx + r.randrange(fw - 1), fy + r.randrange(2, 10)
                for dx, dy in ((0, 0), (1, 0), (0, 1))[:r.randint(1, 3)]:
                    put(img, x + dx, y + dy, SHELL[dx], 0.95)
                    put(over, x + dx, y + dy, SHELL[dx ^ 1])
    return img, over


def main():
    os.makedirs(OUT, exist_ok=True)
    for role in ROLES:
        for n in range(COUNT):
            body, over = make(role, n)
            body.save(os.path.join(OUT, "%s_%d.png" % (role, n)), optimize=True)
            over.save(os.path.join(OUT, "%s_%d_over.png" % (role, n)), optimize=True)
    print("wrote %d drowned in %s" % (len(ROLES) * COUNT, os.path.relpath(OUT, dead.ROOT)))


if __name__ == "__main__":
    main()

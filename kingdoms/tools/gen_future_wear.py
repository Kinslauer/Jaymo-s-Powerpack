"""Draws the clothes the future's people wear as MCA villagers (ZFighterFolk's survivors, FutureWear; Andy 2026-12-18:
"them still being in medieval kit or naked makes no sense"). MCA clothing as in tools/gen_uniforms.py: 64x64 in the
humanoid layout, the head left bare for the villager's own face and hair (only the hat layer is drawn on), nothing
painted where the skin shows (hands, faces).

His picks (the tactical gear picks page): one colour per crew, so you can tell them apart at a glance.

- militia: the same olive camo field uniform, from BishopMCNuggets' Human Era: Vanilla Military (CC BY 4.0) camo jacket
  and trousers, the man's and the woman's cut, each with sleeves down and rolled;
- raider: street clothes all in black, drawn here (a hoodie, a leather jacket, a tracksuit, a long coat), and two
  suits taken off the dead, from seb's (Smallbrainrat's) SCP Armour (CC0): black and red assault gear, black with orange goggles;
- holdout: street clothes in plain worn colours, drawn here (a flannel shirt, a hoodie, a canvas jacket, a jumper,
  work overalls, a rain parka), and now and then a working suit: TheZombie42's The Wasteland hazmat suit (MIT), from
  SCP Armour a medic's whites (its blood spatter washed out), a fire suit and an old khaki army uniform, and from
  CeoOfGoogle's Create: Clothes (MIT) an old field uniform in tan or brown.

The sources sit in art/future-wear/ as they came (Human Era's sheet is its 1024x512 CIT texture: the skin is its top
left 64x64). Credits in src/main/resources/licenses/future-wear/.

Run from the kingdoms project root: python -I tools/gen_future_wear.py (also writes build/future-wear-preview.png)."""
import os
import random
import sys

from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_pirates as sea  # noqa: E402
import gen_uniforms as uni  # noqa: E402

ART = "art/future-wear/"
BODY, JACKET, ARMS, SLEEVES, LEGS, HAT, SIDES = sea.BODY, sea.JACKET, sea.ARMS, sea.SLEEVES, sea.LEGS, sea.HAT, sea.SIDES
PANTS = [sea.faces(0, 32, 4, 12, 4), sea.faces(0, 48, 4, 12, 4)]
CLEAR = (0, 0, 0, 0)


def load(path):
    return Image.open(ART + path).convert("RGBA")


# ---- moving boxes about the skin ------------------------------------------------------------------------------------

def box_rect(ox, oy, w, h, d):
    """The whole of a box's faces: (x, y, width, height)."""
    return ox, oy, 2 * d + 2 * w, d + h


def mirrored(img, ox, oy, w, h, d):
    """The box at (ox, oy) as the game draws it mirrored: every face flipped, the right and left faces swapped."""
    f = sea.faces(ox, oy, w, h, d)
    out = Image.new("RGBA", (2 * d + 2 * w, d + h), CLEAR)
    for side, to in (("top", "top"), ("bottom", "bottom"), ("front", "front"), ("back", "back"), ("right", "left"), ("left", "right")):
        x, y, fw, fh = f[side]
        piece = img.crop((x, y, x + fw, y + fh)).transpose(Image.FLIP_LEFT_RIGHT)
        tx, ty, _, _ = sea.faces(0, 0, w, h, d)[to]
        out.alpha_composite(piece, (tx, ty))
    return out


def copy(src, dst, sx, sy, dx, dy, w, h):
    dst.alpha_composite(src.crop((sx, sy, sx + w, sy + h)), (dx, dy))


def widened(img, ox, oy):
    """A slim arm's box (3x12x4 at {ox}, {oy}) as a wide one (4x12x4): its front, back, top and bottom stretched a column."""
    slim = sea.faces(ox, oy, 3, 12, 4)
    out = Image.new("RGBA", (16, 16), CLEAR)
    wide = sea.faces(0, 0, 4, 12, 4)
    for side in ("top", "bottom", "front", "back", "right", "left"):
        x, y, w, h = slim[side]
        piece = img.crop((x, y, x + w, y + h))
        tx, ty, tw, th = wide[side]
        if tw != w:
            stretched = Image.new("RGBA", (tw, th), CLEAR)
            stretched.alpha_composite(piece, (0, 0))
            stretched.alpha_composite(piece.crop((w - 1, 0, w, h)), (w, 0))
            piece = stretched
        out.alpha_composite(piece, (tx, ty))
    return out


def armour_suit(layer_1, layer_2, hood=True):
    """
    A suit drawn on the vanilla armour layers (64x32: layer 1 the helmet, chest, arms and boots, layer 2 the trousers)
    as clothing: chest, arms and legs on the body's own layer, the left limbs mirrored from the right as the game draws
    armour, and the helmet on the hat layer when {hood} (a hood, a mask, goggles).
    """
    l1 = layer_1.resize((64, 32), Image.NEAREST) if layer_1.size != (64, 32) else layer_1
    l2 = layer_2.resize((64, 32), Image.NEAREST) if layer_2 is not None and layer_2.size != (64, 32) else layer_2
    out = sea.blank()
    if l2 is not None:
        copy(l2, out, 16, 16, 16, 16, 24, 16)  # the trousers' waist
        copy(l2, out, 0, 16, 0, 16, 16, 16)  # the trousers' legs
    copy(l1, out, 16, 16, 16, 16, 24, 16)  # the chest
    copy(l1, out, 40, 16, 40, 16, 16, 16)  # the right arm
    copy(l1, out, 0, 16, 0, 16, 16, 16)  # the boots
    out.alpha_composite(mirrored(out, 40, 16, 4, 12, 4), (32, 48))
    out.alpha_composite(mirrored(out, 0, 16, 4, 12, 4), (16, 48))
    if hood:
        copy(l1, out, 0, 0, 32, 0, 32, 16)
        copy(l1, out, 32, 0, 32, 0, 32, 16)
    return out


def skin_suit(skin, hood=True):
    """A suit drawn as a whole 64x64 skin: all but the head itself, the hat layer only when {hood}."""
    out = skin.crop((0, 0, 64, 64)).copy()
    for y in range(16):
        for x in range(64 if not hood else 32):
            out.putpixel((x, y), CLEAR)
    return out


def bare_hands(img, rows=3):
    """Clears the last {rows} rows of each arm and sleeve, and the arms' ends, so the villager's own hands show."""
    for arm in ARMS + SLEEVES:
        for side in SIDES:
            x, y, w, h = arm[side]
            for yy in range(y + h - rows, y + h):
                for xx in range(x, x + w):
                    img.putpixel((xx, yy), CLEAR)
        x, y, w, h = arm["bottom"]
        for yy in range(y, y + h):
            for xx in range(x, x + w):
                img.putpixel((xx, yy), CLEAR)


def rolled(img, rows=6):
    """Sleeves rolled to the elbow: the forearms cleared and a turned cuff above them."""
    out = img.copy()
    bare_hands(out, rows)
    for arm in ARMS:
        for side in SIDES:
            x, y, w, h = arm[side]
            for xx in range(x, x + w):
                c = out.getpixel((xx, y + h - rows - 1))
                if c[3]:
                    out.putpixel((xx, y + h - rows - 1), sea.shade(c[:3], 22) + (255,))
    return out


def wash_out(img, near, to, reach=70):
    """Every pixel within {reach} of any colour in {near} painted {to} (keeping its own lightness a little)."""
    out = img.copy()
    for y in range(out.height):
        for x in range(out.width):
            r, g, b, a = out.getpixel((x, y))
            if a and any(abs(r - n[0]) + abs(g - n[1]) + abs(b - n[2]) < reach for n in near):
                out.putpixel((x, y), sea.shade(to, (r + g + b) // 30 - 8) + (255,))
    return out


# ---- the militia: Human Era's camo ------------------------------------------------------------------------------------

def militia():
    man = skin_suit(load("human-era/camo_male.png"), hood=False)
    woman = skin_suit(load("human-era/camo_female.png"), hood=False)
    # the woman's sheet has her arms only in the slim cut (3 wide, below the skin): widened to MCA's 4
    sheet = load("human-era/camo_female.png")
    woman.alpha_composite(widened(sheet, 24, 64), (40, 16))
    woman.alpha_composite(widened(sheet, 24, 80), (40, 32))
    for img in (man, woman):
        img.alpha_composite(mirrored(img, 40, 16, 4, 12, 4), (32, 48))
        img.alpha_composite(mirrored(img, 40, 32, 4, 12, 4), (48, 48))
        img.alpha_composite(mirrored(img, 0, 16, 4, 12, 4), (16, 48))
        bare_hands(img, 2)
        boots(img, (38, 34, 30))
    return [man, woman, rolled(man, 7), rolled(woman, 7)]


def boots(img, leather, rows=3):
    """Laced field boots over the trousers' last {rows} rows and the soles."""
    rnd = random.Random(31800)
    for leg in LEGS:
        sea.rows(img, leg, 12 - rows, rows, leather, 4, rnd)
        sea.rows(img, leg, 12 - rows, 1, sea.shade(leather, 16), 3, rnd)
        sea.paint(img, leg["bottom"], sea.shade(leather, -10), 3, rnd)


# ---- street clothes, drawn ------------------------------------------------------------------------------------------

def drawn(fn, seed, *args):
    rnd = random.Random(seed)
    img = sea.blank()
    fn(img, rnd, *args)
    bare_hands(img)
    return img


def shirt(img, rnd, cloth, sleeves=12, spread=5):
    sea.box(img, BODY, cloth, spread, rnd)
    for arm in ARMS:
        sea.rows(img, arm, 0, sleeves, cloth, spread, rnd)
        sea.paint(img, arm["top"], cloth, spread, rnd)


def trousers(img, rnd, cloth, shoes, spread=5, cuff=True):
    for leg in LEGS:
        sea.box(img, leg, cloth, spread, rnd)
        sea.rows(img, leg, 10, 2, shoes, 4, rnd)
        sea.paint(img, leg["bottom"], shoes, 4, rnd)
        if cuff:
            sea.rows(img, leg, 9, 1, sea.shade(cloth, -14), 3, rnd)
    sea.rows(img, BODY, 10, 2, cloth, spread, rnd)
    sea.rows(img, BODY, 9, 1, sea.shade(cloth, -30), 3, rnd)


def hood_up(img, rnd, cloth):
    """A hood over the head (top, sides and back of the hat layer), its rim round the face."""
    for side in ("back", "right", "left", "top"):
        sea.paint(img, HAT[side], cloth, 5, rnd)
    hx, hy, hw, hh = HAT["front"]
    for x in range(hx, hx + hw):
        sea.px(img, x, hy, sea.shade(cloth, -14))
    for y in range(hy, hy + hh):
        sea.px(img, hx, y, sea.shade(cloth, -14))
        sea.px(img, hx + hw - 1, y, sea.shade(cloth, -14))


def hood_down(img, rnd, cloth):
    """A hood hanging at the back of the neck."""
    x, y, w, h = JACKET["back"]
    sea.paint(img, (x + 1, y, w - 2, 3), sea.shade(cloth, -8), 4, rnd)
    sea.paint(img, (x + 2, y + 3, w - 4, 1), sea.shade(cloth, -16), 3, rnd)


def hoodie(img, rnd, cloth, jeans, shoes, up=False, string=None):
    shirt(img, rnd, cloth)
    # the pouch pocket across the belly
    x, y, w, h = BODY["front"]
    sea.paint(img, (x + 1, y + 6, w - 2, 3), sea.shade(cloth, -10), 3, rnd)
    sea.paint(img, (x + 1, y + 6, w - 2, 1), sea.shade(cloth, -20), 2, rnd)
    for arm in ARMS:
        sea.rows(img, arm, 8, 1, sea.shade(cloth, -16), 3, rnd)
    if string:
        sea.px(img, x + 3, y + 1, string)
        sea.px(img, x + 4, y + 1, string)
        sea.px(img, x + 3, y + 2, string)
        sea.px(img, x + 4, y + 3, string)
    trousers(img, rnd, jeans, shoes)
    (hood_up if up else hood_down)(img, rnd, cloth)


def jacket(img, rnd, cloth, under, trouser, shoes, zip_colour=None, collar=True, length=9):
    """A jacket on the jacket layer and sleeves, open over {under}."""
    shirt(img, rnd, under)
    trousers(img, rnd, trouser, shoes)
    for side in SIDES:
        x, y, w, h = JACKET[side]
        sea.paint(img, (x, y, w, length), cloth, 5, rnd)
    sea.paint(img, JACKET["top"], cloth, 5, rnd)
    x, y, w, h = JACKET["front"]
    for yy in range(y, y + length):
        img.putpixel((x + 3, yy), CLEAR)
        img.putpixel((x + 4, yy), CLEAR)
        if zip_colour:
            sea.px(img, x + 2, yy, zip_colour)
    if collar:
        sea.paint(img, (x, y, w, 1), sea.shade(cloth, 16), 3, rnd)
    for sleeve in SLEEVES:
        for side in SIDES:
            sx, sy, sw, sh = sleeve[side]
            sea.paint(img, (sx, sy, sw, sh - 4), cloth, 5, rnd)
            sea.paint(img, (sx, sy + sh - 5, sw, 1), sea.shade(cloth, -18), 3, rnd)
        sea.paint(img, sleeve["top"], cloth, 5, rnd)


def tracksuit(img, rnd, cloth, stripe, shoes):
    shirt(img, rnd, cloth)
    trousers(img, rnd, cloth, shoes, cuff=False)
    for arm in ARMS:
        for side in ("right", "left"):
            x, y, w, h = arm[side]
            sea.paint(img, (x + 1, y, 1, 9), stripe, 3, rnd)
    for leg in LEGS:
        for side in ("right", "left"):
            x, y, w, h = leg[side]
            sea.paint(img, (x + 1, y, 1, 10), stripe, 3, rnd)
    x, y, w, h = BODY["front"]
    for yy in range(y, y + 8):
        sea.px(img, x + 3, yy, sea.shade(cloth, 20))


def long_coat(img, rnd, cloth, under, trouser, shoes, scarf=None):
    jacket(img, rnd, cloth, under, trouser, shoes, length=12)
    # the skirts down over the thighs, on the trousers' outer layer
    for pants in PANTS:
        for side in SIDES:
            x, y, w, h = pants[side]
            sea.paint(img, (x, y, w, 6), cloth, 5, rnd)
    if scarf:
        x, y, w, h = BODY["front"]
        sea.paint(img, (x, y, w, 2), scarf, 6, rnd)
        sea.paint(img, (x + 5, y + 2, 2, 4), scarf, 6, rnd)
        bx, by, bw, bh = BODY["back"]
        sea.paint(img, (bx, by, bw, 2), scarf, 6, rnd)


def flannel(img, rnd, a, b, jeans, shoes):
    shirt(img, rnd, a, 9)
    for part in [BODY] + ARMS:
        for side in SIDES + ("top",):
            x, y, w, h = part[side]
            for yy in range(y, y + h):
                for xx in range(x, x + w):
                    if img.getpixel((xx, yy))[3] and ((xx // 2 + yy // 2) % 2 == 0 or xx % 3 == 0):
                        sea.px(img, xx, yy, sea.shade(b, rnd.randint(-4, 4)))
    x, y, w, h = BODY["front"]
    for yy in range(y, y + 9):
        sea.px(img, x + 4, yy, sea.shade(a, -24))
    trousers(img, rnd, jeans, shoes)


def jumper(img, rnd, wool, trouser, shoes):
    shirt(img, rnd, wool, 10, 7)
    for arm in ARMS:
        sea.rows(img, arm, 8, 1, sea.shade(wool, -18), 3, rnd)
    sea.rows(img, BODY, 8, 1, sea.shade(wool, -18), 3, rnd)
    x, y, w, h = BODY["front"]
    # a cable knit down the front
    for yy in range(y + 1, y + 8, 2):
        sea.px(img, x + 2, yy, sea.shade(wool, 18))
        sea.px(img, x + 5, yy, sea.shade(wool, 18))
    trousers(img, rnd, trouser, shoes)


def overalls(img, rnd, denim, shirt_cloth, shoes):
    shirt(img, rnd, shirt_cloth, 5)
    trousers(img, rnd, denim, shoes)
    x, y, w, h = BODY["front"]
    sea.paint(img, (x + 1, y + 3, w - 2, 7), denim, 5, rnd)
    sea.paint(img, (x + 2, y + 4, w - 4, 2), sea.shade(denim, -12), 3, rnd)
    bx, by, bw, bh = BODY["back"]
    sea.paint(img, (bx + 1, by + 4, bw - 2, 6), denim, 5, rnd)
    for strap_x in (x + 1, x + w - 2):
        sea.paint(img, (strap_x, y, 1, 3), denim, 3, rnd)
    for strap_x in (bx + 1, bx + bw - 2):
        sea.paint(img, (strap_x, by, 1, 4), denim, 3, rnd)
    sea.px(img, x + 1, y + 3, (190, 170, 90))
    sea.px(img, x + w - 2, y + 3, (190, 170, 90))


def parka(img, rnd, cloth, trouser, shoes):
    jacket(img, rnd, cloth, sea.shade(cloth, -30), trouser, shoes, zip_colour=sea.shade(cloth, -40), length=12)
    for pants in PANTS:
        for side in SIDES:
            x, y, w, h = pants[side]
            sea.paint(img, (x, y, w, 3), cloth, 5, rnd)
    hood_down(img, rnd, cloth)


BLACK, CHARCOAL, INK, BLACK_DENIM, BOOT = (30, 30, 32), (48, 48, 52), (22, 22, 26), (36, 38, 44), (26, 24, 24)
RAIDER_RED = (128, 28, 26)


def raiders():
    drawn_ones = [
        drawn(hoodie, 31801, BLACK, BLACK_DENIM, BOOT, True),
        drawn(jacket, 31802, (34, 30, 30), CHARCOAL, INK, BOOT, (96, 96, 100)),
        drawn(tracksuit, 31803, CHARCOAL, RAIDER_RED, BOOT),
        drawn(long_coat, 31804, INK, CHARCOAL, BLACK_DENIM, BOOT, RAIDER_RED),
    ]
    looted = [armour_suit(load("scp-armour/alpha_layer_1.png"), load("scp-armour/alpha_layer_2.png")),
              armour_suit(load("scp-armour/ntf_layer_1.png"), load("scp-armour/ntf_layer_2.png"))]
    return drawn_ones + looted


JEANS, FADED, KHAKI, BROWN_BOOT, TRAINER = (58, 74, 104), (88, 104, 128), (124, 112, 84), (74, 52, 36), (150, 146, 138)


def holdout_street():
    return [
        drawn(flannel, 31811, (132, 52, 44), (60, 34, 32), JEANS, BROWN_BOOT),
        drawn(hoodie, 31812, (112, 112, 108), (70, 82, 64), TRAINER, False, (200, 200, 196)),
        drawn(jacket, 31813, (122, 92, 58), (186, 180, 164), FADED, BROWN_BOOT),
        drawn(jumper, 31814, (78, 96, 80), KHAKI, BROWN_BOOT),
        drawn(overalls, 31815, (64, 84, 118), (176, 160, 120), BROWN_BOOT),
        drawn(parka, 31816, (70, 96, 70), JEANS, BROWN_BOOT),
    ]


BLOOD = [(120, 20, 20), (90, 10, 10), (150, 30, 30), (70, 10, 10), (110, 40, 40)]


def holdout_suits():
    """The working suits a holdout now and then wears: hazmat, medic, fire, old khaki, old field uniforms."""
    medic = armour_suit(load("scp-armour/medic_layer_1.png"), load("scp-armour/medic_layer_2.png"))
    # the pack's blood is toned down and never pixel blood: the spatter washed back to the suit's white, the cross kept
    medic = wash_out(medic, BLOOD, (210, 226, 228), reach=90)
    # The Wasteland's sheet is both armour layers in one, the trousers' layer under the first
    sheet = load("the-wasteland/hazmat_suit.png")
    hazmat = armour_suit(sheet.crop((0, 0, 64, 32)), sheet.crop((0, 32, 64, 64)))
    return [
        hazmat,
        medic,
        armour_suit(load("scp-armour/fireeaters_layer_1.png"), load("scp-armour/fireeaters_layer_2.png")),
        armour_suit(load("scp-armour/soviet_layer_1.png"), load("scp-armour/soviet_layer_2.png"), hood=False),
        field("desert"),
        field("dirt"),
    ]


def field(colour):
    """Create: Clothes' field uniform in {colour}, with its brown boots (no cap: the head is the villager's own)."""
    suit = armour_suit(load("create-clothes/%s_layer_1.png" % colour), load("create-clothes/%s_layer_2.png" % colour), hood=False)
    boots = armour_suit(load("create-clothes/brown_boots_layer_1.png"), None, hood=False)
    for leg in LEGS:
        for side in SIDES:
            x, y, w, h = leg[side]
            boots_part = boots.crop((x, y + h - 4, x + w, y + h))
            suit.alpha_composite(boots_part, (x, y + h - 4))
    return suit


def all_outfits():
    out = {}
    uni.numbered(out, "future/militia", militia())
    uni.numbered(out, "future/raider", raiders())
    uni.numbered(out, "future/holdout", holdout_street())
    uni.numbered(out, "future/holdout_suit", holdout_suits())
    return out


if __name__ == "__main__":
    outfits = all_outfits()
    for name, img in outfits.items():
        uni.save(img, name)
    uni.preview(outfits, "build/future-wear-preview.png")

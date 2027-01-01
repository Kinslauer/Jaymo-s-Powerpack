"""Jaymo's flintlocks as a TaCZ gunpack, all our own work (models, texture, sounds, animations): the musket, the
blunderbuss, the flintlock pistol, the bayonet muskets, the musketoon, and the guns before the flintlock, Kingdoms'
handgonne and arquebus (the Void Armory's flintlocks follow in a later patch, added to GUNS here). TaCZ's default pack is CC BY-NC-ND: nothing of
it is copied or changed. Our guns only name, the way every gunpack does, TaCZ's built-in default rifle movement
("use_default_animation": "rifle", the pistol's "pistol": walking, running, drawing and putting away move the root
only), its default state machine and its default third-person pose ("third_person_animation": "default").

The flintlock pistol is held in the right hand alone (the left hangs out of sight, and comes up only to load it), and
has its own draw and put-away: drawn across the body from the chest or the sash and put back there, for the
four-pistol string (Andy, 2026-12-08: "up to 4 usable in a string", armory/FlintlockString), each a quarter second.

Writes src/main/resources/assets/jaymospowers/custom/jaymos_flintlocks/ (a gunpack: gunpack.meta.json, assets/, data/).
Jaymo's Powers hands it to TaCZ when TaCZ is installed (armory/TaczGuns), and TaCZ copies it into .minecraft/tacz/.

Built to the TaCZ model guide (tacwiki.mcma.club/model_guide): 48 units to the metre, the barrel to the north (-z),
symmetric about the z-y plane but for the lock (on the gun's right, -x in Bedrock's coordinates), sizes in 0.125
steps, per-face uv on one atlas, a low-saturation blue-grey gunmetal and walnut, nothing pure black or white, small
inflates where fittings sit on the wood.

Andy didn't like the October flintlocks: "there wasnt any hammer falling, spark or reload animation, and the weapons
were held incorrectly in hand". So, for every gun:
- the cock, the frizzen, the priming in the pan, the spark, the pan's flash and its smoke are bones of their own. The
  shot (TaCZ adds it on top of the held pose) drops the cock onto the frizzen, throws the frizzen open, sparks, flashes
  the pan; the spent pose (static_bolt_caught, held while the gun is empty) keeps the cock down and the pan open.
- the reload is the whole drill, timed to its sounds: half-cock, bite the cartridge, prime the pan, shut the frizzen,
  the gun up on end, powder and ball down the muzzle, the ramrod drawn, turned and rammed twice, drawn and stowed,
  the gun back to the hip and full cock.
- the hands are solved, not guessed: SOLVE below places TaCZ's own first-person arm (vanilla's arm on lefthand_pos and
  righthand_pos, stretched 1.5 as TaCZ guns do) so its fist closes on the wrist of the stock and under the forestock,
  and on the cartridge and the ramrod through the reload. The positioning nodes (idle_view, iron_view,
  thirdperson_hand, ground, fixed) sit on our own model's grip and sight line.

Check the result before committing: tools/tacz_preview.py draws it the way TaCZ does; this script writes the pose
sheets (art/guns/tacz/<gun>-poses.png) through it.

Run from the project root:  python tools/gen_tacz_flintlocks.py
"""
import json
import math
import os
import random
import struct
import subprocess
import sys
import tempfile
import wave
import zlib

from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(ROOT, "tools"))
import tacz_preview as tp  # noqa: E402

NS = "jaymospowers"
PACK = os.path.join(ROOT, "src", "main", "resources", "assets", NS, "custom", "jaymos_flintlocks")
A = os.path.join(PACK, "assets", NS)
D = os.path.join(PACK, "data", NS)
ART = os.path.join(ROOT, "art", "guns", "tacz")

# ---- the atlas: one 128-wide strip per material ----------------------------------------------------------------------
TEX_W, TEX_H = 128, 256
STRIP = 16
MATERIALS = ["walnut", "walnut_dark", "gunmetal", "gunmetal_dark", "brass", "flint", "bore", "powder", "spark", "flash",
             "paper", "smoke", "skin", "horn", "blade", "blade_dark"]
BASE = {
    "walnut": (110, 70, 44), "walnut_dark": (80, 50, 32),
    # gunmetal: low-saturation blue-grey (the guide's colour), its shadowed parts darker
    "gunmetal": (104, 112, 124), "gunmetal_dark": (66, 72, 84),
    "brass": (178, 142, 76), "flint": (92, 88, 84), "bore": (30, 32, 38), "powder": (48, 46, 50),
    "spark": (250, 226, 132), "flash": (244, 150, 58), "paper": (212, 202, 172), "smoke": (150, 148, 146),
    "skin": (200, 160, 130), "horn": (196, 176, 132),
    # a bayonet's blade and its socket: iron on the plain atlas, each metal's own on its gun's (METALS)
    "blade": (178, 184, 192), "blade_dark": (120, 126, 136),
}
# The bayonet muskets: one for each of WeaponMod's bayonet metals (Andy, 2026-12-09: "7 bayonet muskets, one for each
# metal"), the same model drawn with its blade in that metal (each gun its own copy of the atlas, only the blade rows
# differ), its thrust as hard as WeaponMod's bayonet of that metal: a knife's 3 and the metal's attack bonus (wood 0,
# stone 1, copper 1, iron 2, gold 0, diamond 3, netherite 4), and the hand's 1.
METALS = {
    "wood": ((128, 94, 58), (92, 66, 40), 4.0), "stone": ((132, 130, 126), (96, 94, 92), 5.0),
    "copper": ((190, 116, 76), (140, 82, 54), 5.0), "iron": ((178, 184, 192), (120, 126, 136), 6.0),
    "gold": ((226, 190, 76), (176, 140, 48), 4.0), "diamond": ((104, 212, 204), (62, 150, 146), 7.0),
    "netherite": ((84, 76, 80), (54, 48, 52), 8.0),
}


# The Void Armory's flintlock (Andy, 2026-12-18: the power's pistols on TaCZ "with a void look"): the belt pistol drawn
# out of the rift, its walnut gone to a purple-black like the void's own, the brass a cold violet, the steel near black,
# and the pan's flash the void's purple.
VOID_BASE = {**BASE, "walnut": (40, 24, 54), "walnut_dark": (24, 14, 34), "gunmetal": (60, 52, 80), "gunmetal_dark": (36, 30, 52),
             "brass": (152, 112, 214), "flint": (72, 54, 98), "spark": (226, 170, 255), "flash": (196, 96, 250),
             "bore": (14, 8, 22)}
# Kingdoms' fire cannon in its own colours, the Firecannon of Frontier Armaments' (MIT) red: a crimson barrel, its bands and
# the cap dark iron, the stock a lighter wood, and the blaze chamber's glow ("flash") the fire's orange.
FIRE_BASE = {**BASE, "gunmetal": (196, 30, 52), "gunmetal_dark": (132, 8, 22), "brass": (66, 64, 64), "walnut": (150, 92, 32),
             "walnut_dark": (104, 62, 24), "bore": (24, 12, 10), "flash": (255, 150, 40)}
PALETTES = {"void": VOID_BASE, "fire": FIRE_BASE}


def gun_base(g):
    """The colours {@code g} is drawn in: a bayonet's metal, a palette of its own (the void's), or the plain atlas."""
    return metal_base(g["metal"]) if "metal" in g else PALETTES[g["palette"]] if "palette" in g else BASE


def metal_base(metal):
    """BASE with the blade rows in {@code metal}."""
    blade, dark, _ = METALS[metal]
    return {**BASE, "blade": blade, "blade_dark": dark}


def row(mat):
    return MATERIALS.index(mat) * STRIP


def clamp(v, lo=18, hi=240):
    return max(lo, min(hi, int(v)))


def atlas(base=None):
    base = base or BASE
    rnd = random.Random(7)
    img = Image.new("RGBA", (TEX_W, TEX_H), (0, 0, 0, 0))
    for mat in MATERIALS:
        r, g, b = base[mat]
        y0 = row(mat)
        for y in range(STRIP):
            for x in range(TEX_W):
                n = rnd.randint(-5, 5)
                if mat.startswith("walnut"):
                    # long, wavy grain along u (the length of the stock)
                    n += int(math.sin(y * 1.9 + math.sin(x * 0.21) * 1.6) * 8)
                elif mat.startswith("gunmetal") or mat.startswith("blade"):
                    # brushed: faint streaks along u, a highlight band near the top of each face
                    n += int(math.sin(x * 0.9 + y * 7.0) * 2) + (6 if y % 8 in (1, 2) else 0)
                elif mat == "brass":
                    n += 10 if y % 8 in (1, 2) else (-8 if y % 8 == 7 else 0)
                elif mat == "flint":
                    n += rnd.choice((0, 0, 0, -14, 10))
                elif mat == "spark":
                    n = rnd.randint(-30, 5)
                elif mat == "flash":
                    t = (y % 8) / 7.0
                    if base["flash"] != BASE["flash"]:
                        # a flash of another colour (the void's): its own, darkening the same way
                        r2, g2, b2 = int(r + (255 - r) * (1 - t) * 0.6), int(g + (255 - g) * (1 - t) * 0.6), int(b + (255 - b) * (1 - t) * 0.4)
                        img.putpixel((x, y0 + y), (clamp(r2), clamp(g2 + n), clamp(b2), 255))
                        continue
                    r2, g2, b2 = 248, int(210 - 110 * t), int(110 - 70 * t)
                    img.putpixel((x, y0 + y), (clamp(r2), clamp(g2 + n), clamp(b2), 255))
                    continue
                elif mat == "smoke":
                    n += rnd.randint(-12, 12)
                img.putpixel((x, y0 + y), (clamp(r + n), clamp(g + n), clamp(b + n), 255))
    return img


# ---- models ---------------------------------------------------------------------------------------------------------


def q(v):
    """A size on the guide's 0.125 grid."""
    out = round(v * 8) / 8
    assert abs(out - v) < 1e-6, f"{v} is off the 0.125 grid"
    return out


class Model:
    def __init__(self, ident):
        self.ident = ident
        self.bones = {}
        self.order = []
        self.uv_seed = 0

    def bone(self, name, parent=None, pivot=(0, 0, 0), rotation=None):
        b = {"name": name, "pivot": [float(v) for v in pivot]}
        if parent:
            b["parent"] = parent
        if rotation:
            b["rotation"] = [float(v) for v in rotation]
        self.bones[name] = b
        self.order.append(name)
        return b

    def box(self, bone, x0, y0, z0, x1, y1, z1, mat, inflate=0.0, rot=None, pivot=None, grid=True, faces=None):
        sx, sy, sz = x1 - x0, y1 - y0, z1 - z0
        if grid:
            sx, sy, sz = q(sx), q(sy), q(sz)
        assert sx > 0 and sy > 0 and sz > 0, (bone, x0, y0, z0, x1, y1, z1)
        self.uv_seed += 1
        rnd = random.Random(self.uv_seed * 7919)

        def face(w, h, m=mat):
            w, h = min(w, TEX_W - 2), min(h, STRIP - 1)
            u = rnd.randint(0, int(TEX_W - w - 1))
            v = row(m) + rnd.randint(0, int(STRIP - h - 1)) if h < STRIP - 1 else row(m)
            return {"uv": [u + 0.0, v + 0.0], "uv_size": [round(max(w, 0.25), 4), round(max(h, 0.25), 4)]}

        faces = faces or {}
        cube = {"origin": [x0, y0, z0], "size": [sx, sy, sz], "uv": {
            "north": face(sx, sy, faces.get("north", mat)), "south": face(sx, sy, faces.get("south", mat)),
            "east": face(sz, sy, faces.get("east", mat)), "west": face(sz, sy, faces.get("west", mat)),
            "up": face(sx, sz, faces.get("up", mat)), "down": face(sx, sz, faces.get("down", mat))}}
        if inflate:
            cube["inflate"] = inflate
        if rot:
            cube["rotation"] = [float(v) for v in rot]
            cube["pivot"] = [float(v) for v in pivot]
        self.bones[bone].setdefault("cubes", []).append(cube)
        return cube

    def json(self):
        return {"format_version": "1.12.0", "minecraft:geometry": [{
            "description": {"identifier": f"geometry.{self.ident}", "texture_width": TEX_W, "texture_height": TEX_H,
                            "visible_bounds_width": 6, "visible_bounds_height": 4, "visible_bounds_offset": [0, 0.5, 0]},
            "bones": [self.bones[n] for n in self.order]}]}


INF = 0.02  # fittings on the wood: enough to keep them from fighting its faces


class Spec:
    """One long gun's shape: where its parts sit (Bedrock units, 48 to the metre; the bore along -z at height BORE)."""

    def __init__(self, **kw):
        self.__dict__.update(kw)


BORE = 10.0
# the lock, the same on every long gun: tumbler, pan and frizzen hinge on the right side (-x)
LOCK_X = -1.125          # the stock's right face at the lock
PAN = (-1.5, 10.0, 1.125)  # the pan's middle
TUMBLER = (-1.5625, 9.125, 3.25)
FRIZZEN_HINGE = (-1.4375, 9.875, 0.5)
COCK_FALL = 44.0         # degrees the cock turns forward from full cock to rest on the frizzen
HALF_COCK = 20.0         # how far back from rest half-cock holds it
FRIZZEN_OPEN = 68.0      # degrees the frizzen is thrown forward


def lock(m):
    """The flintlock on the right side: plate, pan, the frizzen (hinged in front), the cock (on its tumbler, drawn at full
    cock) with its flint, the priming, and the spark, flash and smoke the shot shows (buried in the lock at rest)."""
    x = LOCK_X
    m.box("lock", x - 0.125, 8.25, -1.5, x, 9.875, 5.0, "gunmetal", INF)
    # the pan: a bowl at the breech with a fence behind it
    m.box("lock", x - 0.625, 9.625, 0.75, x, 9.875, 1.75, "gunmetal_dark", INF)
    m.box("lock", x - 0.625, 9.625, 1.75, x - 0.125, 10.25, 2.0, "gunmetal", INF)
    # the frizzen spring under the pan
    m.box("lock", x - 0.375, 8.75, -1.25, x - 0.125, 9.125, 0.625, "gunmetal_dark", INF)
    # the frizzen, on its own hinge: the cover lies over the pan, the steel face stands up at the hinge
    m.bone("frizzen", "gun", FRIZZEN_HINGE)
    m.box("frizzen", x - 0.625, 9.875, 0.5, x, 10.0, 1.75, "gunmetal")
    m.box("frizzen", x - 0.5625, 10.0, 0.5, x - 0.0625, 12.0, 0.75, "gunmetal", faces={"south": "gunmetal_dark"})
    m.box("frizzen", x - 0.5, 9.375, 0.375, x - 0.125, 9.875, 0.625, "gunmetal_dark")
    # the priming in the pan, under the cover (shown when the pan is opened to prime it)
    m.bone("pan_powder", "gun", PAN)
    m.box("pan_powder", x - 0.5, 9.75, 0.875, x - 0.125, 9.875, 1.625, "powder", 0.01)
    # the cock, at full cock: neck up and back from the tumbler, jaws forward over the pan, the flint in them
    m.bone("hammer", "gun", TUMBLER)
    hx = x - 0.625
    m.box("hammer", hx, 8.75, 2.875, hx + 0.375, 9.5, 3.625, "gunmetal_dark")
    m.box("hammer", hx, 9.5, 3.0, hx + 0.375, 10.375, 3.5, "gunmetal_dark")
    m.box("hammer", hx, 10.375, 3.25, hx + 0.375, 11.0, 4.0, "gunmetal_dark")
    m.box("hammer", hx - 0.0625, 11.0, 2.25, hx + 0.4375, 11.25, 4.0, "gunmetal_dark")
    m.box("hammer", hx, 11.25, 2.0, hx + 0.375, 11.625, 2.75, "flint")
    m.box("hammer", hx - 0.0625, 11.625, 2.375, hx + 0.4375, 11.875, 3.75, "gunmetal_dark")
    pan_effects(m)


def pan_effects(m):
    """What the shot shows at the pan, hidden in the stock at rest (moved out and grown by the shot's animation)."""
    m.bone("pan_spark", "gun", (0.0, 9.0, 1.0))
    for (sx, sy, sz) in ((-0.25, 0.25, 0.0), (0.25, -0.125, 0.25), (0.0, 0.375, -0.375), (-0.375, -0.25, 0.375),
                         (0.125, 0.0, -0.125), (0.375, 0.25, -0.25)):
        m.box("pan_spark", sx - 0.125, 9.0 + sy - 0.125, 1.0 + sz - 0.125, sx + 0.125, 9.0 + sy + 0.125, 1.0 + sz + 0.125, "spark")
    m.bone("pan_flash", "gun", (0.0, 8.5, 1.25))
    m.box("pan_flash", -0.5, 8.0, 0.75, 0.5, 9.0, 1.75, "flash")
    m.box("pan_flash", -0.375, 9.0, 0.875, 0.375, 9.625, 1.625, "spark")
    m.box("pan_flash", -0.75, 8.125, 0.5, 0.75, 8.625, 2.0, "flash")
    m.bone("pan_smoke", "gun", (0.0, 8.5, 2.5))
    m.box("pan_smoke", -0.625, 8.0, 2.0, 0.625, 9.125, 3.125, "smoke")
    m.box("pan_smoke", -0.375, 8.25, 1.625, 0.5, 8.875, 2.25, "smoke")


def furniture(m, s):
    """Trigger, guard, side plate (the left side), the butt plate."""
    m.box("furniture", -0.25, 5.75, 3.5, 0.25, 6.125, 8.25, "brass", INF)
    m.box("furniture", -0.25, 6.125, 3.5, 0.25, 7.25, 3.875, "brass", INF)
    m.box("furniture", -0.25, 6.125, 7.875, 0.25, 6.75, 8.25, "brass", INF)
    m.box("furniture", -0.125, 6.375, 5.625, 0.125, 7.25, 6.0, "gunmetal_dark")
    m.box("furniture", 1.125, 8.25, -1.0, 1.25, 9.5, 4.0, "brass", INF)
    m.box("furniture", -1.25, s.butt_low - 0.125, s.butt_end, 1.25, 9.625, s.butt_end + 0.375, "brass", INF)


def stock(m, s):
    """Walnut: the forestock under the barrel, the lock section, the wrist, the butt stepping down to its toe."""
    m.box("stock", -1.0, 8.0, s.fore_end, 1.0, 9.625, -2.0, "walnut", faces={"north": "walnut_dark"})
    m.box("stock", -1.125, 7.25, -2.0, 1.125, 10.25, 5.0, "walnut")
    m.box("stock", -0.875, 6.75, 5.0, 0.875, 9.5, 10.0, "walnut")
    m.box("stock", -1.125, 5.5, 10.0, 1.125, 9.5, s.butt_end, "walnut", faces={"south": "walnut_dark"})
    # the butt steps down to its toe in two stacked slabs (stacked, not overlapping, so no faces fight)
    mid = (5.5 + s.butt_low) / 2 // 0.125 * 0.125
    z1 = round((10.0 + (s.butt_end - 10.0) * 0.375) * 8) / 8
    z2 = round((10.0 + (s.butt_end - 10.0) * 0.6875) * 8) / 8
    m.box("stock", -1.125, mid, z1, 1.125, 5.5, s.butt_end, "walnut", faces={"south": "walnut_dark"})
    m.box("stock", -1.125, s.butt_low, z2, 1.125, mid, s.butt_end, "walnut", faces={"south": "walnut_dark"})
    # the comb's cheek rest, on the left
    m.box("stock", 1.125, 7.0, 13.0, 1.25, 8.75, min(19.0, s.butt_end - 2.0), "walnut_dark")


def musket_model():
    s = Spec(muzzle=-48.0, fore_end=-40.0, butt_end=24.0, butt_low=2.5, bands=(-38.5, -26.0, -14.0), rod_tail=-6.0)
    m = Model("jaymos_musket")
    frame(m, s)
    # the barrel: a heavier breech, the long tube, the muzzle ring and its dark bore, the tang along the wrist
    m.box("barrel", -0.875, 9.125, -8.0, 0.875, 10.875, 2.5, "gunmetal")
    m.box("barrel", -0.75, 9.25, s.muzzle + 0.5, 0.75, 10.75, -8.0, "gunmetal")
    m.box("barrel", -0.8125, 9.1875, s.muzzle, 0.8125, 10.8125, s.muzzle + 0.5, "gunmetal_dark", faces={"north": "bore"},
          grid=False)
    m.box("barrel", -0.5, 10.375, 2.5, 0.5, 10.875, 6.0, "gunmetal")
    # the front sight, a brass blade by the muzzle
    m.box("barrel", -0.125, 10.75, s.muzzle + 1.5, 0.125, 11.25, s.muzzle + 2.25, "brass", INF)
    stock(m, s)
    # iron bands round barrel and forestock, a nose cap
    for z in s.bands:
        m.box("furniture", -1.0625, 7.9375, z - 0.25, 1.0625, 10.9375, z + 0.25, "gunmetal", grid=False)
    m.box("furniture", -1.0625, 7.9375, s.fore_end - 0.5, 1.0625, 9.6875, s.fore_end, "gunmetal", grid=False)
    furniture(m, s)
    lock(m)
    ramrod(m, s)
    return m, s


def blunderbuss_model():
    s = Spec(muzzle=-31.0, fore_end=-22.0, butt_end=17.0, butt_low=3.25, bands=(), rod_tail=-4.0)
    m = Model("jaymos_blunderbuss")
    frame(m, s)
    # a brass barrel, round at the breech, swelling to a bell mouth
    m.box("barrel", -1.0, 9.0, -6.0, 1.0, 11.0, 2.5, "brass")
    m.box("barrel", -0.875, 9.125, -20.0, 0.875, 10.875, -6.0, "brass")
    m.box("barrel", -1.125, 8.875, -25.0, 1.125, 11.125, -20.0, "brass")
    m.box("barrel", -1.375, 8.625, -28.5, 1.375, 11.375, -25.0, "brass")
    m.box("barrel", -1.75, 8.25, s.muzzle + 0.5, 1.75, 11.75, -28.5, "brass")
    m.box("barrel", -1.875, 8.125, s.muzzle, 1.875, 11.875, s.muzzle + 0.5, "brass", faces={"north": "bore"})
    # the bell's rings and the breech's
    m.box("furniture", -1.0625, 8.9375, -6.25, 1.0625, 11.0625, -5.75, "brass", grid=False)
    m.box("furniture", -1.1875, 8.8125, -20.25, 1.1875, 11.1875, -19.75, "brass", grid=False)
    m.box("barrel", -0.5, 10.75, 2.5, 0.5, 11.125, 6.0, "gunmetal")
    m.box("barrel", -0.125, 11.0, -18.0, 0.125, 11.375, -17.25, "gunmetal")
    stock(m, s)
    m.box("furniture", -1.0625, 7.9375, s.fore_end - 0.5, 1.0625, 9.6875, s.fore_end, "brass", grid=False)
    furniture(m, s)
    lock(m)
    ramrod(m, s)
    return m, s


def bayonet(m, s):
    """A socket bayonet on the muzzle: a sleeve round the barrel behind the muzzle ring, a short neck out to the right
    (the lock side, as a Brown Bess carries it, clear of the ramrod below and the sight above), and a long triangular
    blade running forward from it, past the muzzle, narrowing to its point. Its own bone, so the melee clips can shake it."""
    m.bone("bayonet", "gun", (0.0, BORE, s.muzzle))
    z0 = s.muzzle + 0.625
    # the socket, round the barrel; its slot where the front sight passes
    m.box("bayonet", -1.0, 9.0, z0, 1.0, 9.25, z0 + 3.5, "blade_dark", INF)
    m.box("bayonet", -1.0, 10.75, z0, -0.25, 11.0, z0 + 3.5, "blade_dark", INF)
    m.box("bayonet", 0.25, 10.75, z0, 1.0, 11.0, z0 + 3.5, "blade_dark", INF)
    m.box("bayonet", -1.0, 9.25, z0, -0.75, 10.75, z0 + 3.5, "blade_dark", INF)
    m.box("bayonet", 0.75, 9.25, z0, 1.0, 10.75, z0 + 3.5, "blade_dark", INF)
    # the neck: out from the socket's right side and forward to the blade's heel
    m.box("bayonet", -1.75, 9.625, z0 + 0.5, -1.0, 10.25, z0 + 1.25, "blade_dark")
    m.box("bayonet", -2.0, 9.5, z0 - 0.25, -1.5, 10.375, z0 + 1.5, "blade_dark")
    # the blade, from its heel by the muzzle to the point, a little more than a foot and a half beyond it
    x = -1.75
    z = z0 - 0.25
    for length, w, h in ((7.0, 0.625, 1.0), (6.0, 0.5, 0.875), (4.0, 0.375, 0.625), (3.0, 0.25, 0.375), (1.5, 0.125, 0.25)):
        m.box("bayonet", x - w / 2, BORE - h / 2, z - length, x + w / 2, BORE + h / 2, z, "blade", faces={"up": "blade_dark"})
        z -= length
    s.bayonet_tip = z
    return m


def musket_bayonet_model():
    m, s = musket_model()
    m.ident = "jaymos_musket_bayonet"
    bayonet(m, s)
    return m, s


def musketoon_model():
    """The musketoon (Kingdoms' caravan guards' gun), after the Firecannon of cleannrooster's Frontier Armaments (MIT,
    which drew it before): a short, fat iron barrel ringed with heavy bands, a broad brass cap at its mouth, brass rails
    along its sides, and a short walnut stock, rebuilt on TaCZ's grid round the same lock as our other long guns."""
    s = Spec(muzzle=-33.0, fore_end=-14.0, butt_end=19.0, butt_low=3.0, bands=(), rod_tail=-4.0,
             iron_view=(0, BORE + 1.9, 17.0))
    m = Model("jaymos_musketoon")
    frame(m, s)
    # the barrel: a heavy breech, the fat tube, bands all along it, the brass cap at its mouth (its whole face the bore)
    # (the fat tube stops in front of the lock section, so neither its sides nor the lock's face fight the stock's; over the
    # lock a narrower breech, as on the musket)
    m.box("barrel", -1.125, 8.875, s.muzzle + 1.5, 1.125, 11.125, -2.0, "gunmetal")
    m.box("barrel", -0.875, 9.125, -2.0, 0.875, 10.875, 2.5, "gunmetal_dark")
    for z in (-29.0, -24.5, -20.0, -15.5, -9.0, -3.0):
        m.box("barrel", -1.5, 8.5, z - 0.75, 1.5, 11.5, z + 0.75, "gunmetal_dark")
    m.box("barrel", -1.625, 8.375, s.muzzle, 1.625, 11.625, s.muzzle + 1.5, "brass", faces={"north": "bore"})
    m.box("barrel", -0.5, 10.375, 2.5, 0.5, 10.875, 6.0, "gunmetal")
    m.box("barrel", -0.125, 11.625, s.muzzle + 0.25, 0.125, 12.125, s.muzzle + 1.0, "brass", INF)
    stock(m, s)
    # the brass rails along the barrel's sides, and the nose cap
    m.box("furniture", 1.125, 8.875, -16.0, 1.375, 9.5, -3.75, "brass", INF)
    m.box("furniture", -1.375, 8.875, -16.0, -1.125, 9.5, -3.75, "brass", INF)
    m.box("furniture", -1.0625, 7.9375, s.fore_end - 0.5, 1.0625, 9.6875, s.fore_end, "brass", grid=False)
    furniture(m, s)
    lock(m)
    ramrod(m, s)
    return m, s


def fire_cannon_model():
    """Kingdoms' fire cannon (the Flame Avatars' Tinkerers' gun, which burns blaze instead of powder and ball) on the
    musketoon's frame, which was drawn from the same Firecannon: drawn in the fire's red (FIRE_BASE), with a blaze chamber
    on the breech in front of the lock, its slits glowing, where the rod or the powder burns."""
    m, s = musketoon_model()
    m.ident = "jaymos_fire_cannon"
    # the chamber: an iron box round the breech, a glowing grate along each side and on top
    m.box("barrel", -1.625, 8.625, -8.25, 1.625, 11.375, -3.75, "brass")
    for x0, x1 in ((-1.75, -1.625), (1.625, 1.75)):
        for z in (-7.5, -6.25, -5.0):
            m.box("barrel", x0, 9.25, z, x1, 10.75, z + 0.5, "flash", grid=False)
    m.box("barrel", -0.75, 11.375, -7.25, 0.75, 11.5, -4.75, "flash", grid=False)
    return m, s


# ---- the guns before the flintlock (Kingdoms' EarlyGuns) -------------------------------------------------------------
# Their bones take the flintlock's names, so the hold, the shot and the drill below drive them the same way at their own
# angles (Spec.lock says which: "flint", "match" or "touch"): on the arquebus's matchlock "hammer" is the serpentine (an
# S-shaped lever on its pivot behind the pan, the match's lit end in its jaws, which falls forward into the pan as the
# trigger lever is squeezed and springs back up when it's let go) and "frizzen" the pan's cover; on the handgonne
# "hammer" is the linstock in the right fist (its match dipped to the touch-hole for the shot) and "pan_powder" the
# priming heaped on the touch-hole.
SERP_PIVOT = (-1.5625, 8.75, 4.5)
SERP_FALL = 45.0        # degrees the serpentine falls from rest to put the match in the pan
SERP_LIFT = 12.0        # how far back it's lifted to trim the match while loading
COVER_OPEN = 100.0      # degrees the pan's cover swings forward off the pan
TOUCH_HOLE = (0.0, 11.5, -14.5)  # the handgonne's touch-hole, on top of the breech
LINSTOCK_DIP = 5.5      # degrees the linstock turns in the fist to put the match on the touch-hole


def matchlock(m):
    """The arquebus's lock on the right side: plate, pan and fence, the pan's cover (hinged in front), the serpentine at
    rest with the match through its jaws (the lit end forward, the cord trailing back), and the flash and smoke the shot
    shows at the pan."""
    x = LOCK_X
    m.box("lock", x - 0.125, 8.25, -1.5, x, 9.875, 5.5, "gunmetal", INF)
    m.box("lock", x - 0.625, 9.625, 0.75, x, 9.875, 1.75, "gunmetal_dark", INF)
    m.box("lock", x - 0.625, 9.625, 1.75, x - 0.125, 10.25, 2.0, "gunmetal", INF)
    # the pan's cover, swung on its pivot in front of the pan, with a little tab to push it by
    m.bone("frizzen", "gun", FRIZZEN_HINGE)
    m.box("frizzen", x - 0.625, 9.875, 0.5, x, 10.0, 1.75, "gunmetal")
    m.box("frizzen", x - 0.5, 9.875, 0.25, x - 0.125, 10.125, 0.5, "gunmetal_dark")
    m.bone("pan_powder", "gun", PAN)
    m.box("pan_powder", x - 0.5, 9.75, 0.875, x - 0.125, 9.875, 1.625, "powder", 0.01)
    # the serpentine: its hub on the pivot, the arm up and over, the jaws holding the match above and behind the pan
    m.bone("hammer", "gun", SERP_PIVOT)
    hx = x - 0.625
    m.box("hammer", hx, 8.375, 4.125, hx + 0.375, 9.125, 4.875, "gunmetal_dark")
    m.box("hammer", hx, 9.125, 4.25, hx + 0.375, 11.75, 4.75, "gunmetal_dark")
    m.box("hammer", hx, 11.75, 3.75, hx + 0.375, 12.25, 4.75, "gunmetal_dark")
    m.box("hammer", hx - 0.0625, 11.75, 3.125, hx + 0.4375, 12.625, 3.75, "gunmetal_dark")
    # the match: through the jaws, its cord trailing back and hanging down behind the lock, its lit end forward
    m.box("hammer", hx + 0.0625, 11.875, 2.625, hx + 0.3125, 12.125, 5.5, "horn")
    m.box("hammer", hx + 0.0625, 10.25, 5.25, hx + 0.3125, 11.875, 5.5, "horn")
    m.box("hammer", hx + 0.0625, 11.875, 2.375, hx + 0.3125, 12.125, 2.625, "flash")
    pan_effects(m)


def arquebus_model():
    """The arquebus: a long iron barrel on a straight walnut stock, a matchlock on the right, a long trigger lever under
    the wrist (no guard: a matchlock's tricker is squeezed up against the stock), a front blade and a notched rear sight
    on the tang, a ramrod in its pipes. Shorter and plainer than the musket that came after it."""
    s = Spec(muzzle=-40.0, fore_end=-33.0, butt_end=18.0, butt_low=4.0, bands=(-31.0, -20.0), rod_tail=-5.0, lock="match",
             iron_view=(0, BORE + 1.3, 15.5), cart_mat="horn", pipe_mat="gunmetal",
             cock_point=(SERP_PIVOT[0] - 0.25, 12.0, 4.25))
    m = Model("jaymos_arquebus")
    frame(m, s)
    m.box("barrel", -0.875, 9.125, -8.0, 0.875, 10.875, 2.5, "gunmetal")
    m.box("barrel", -0.75, 9.25, s.muzzle + 0.5, 0.75, 10.75, -8.0, "gunmetal")
    m.box("barrel", -0.8125, 9.1875, s.muzzle, 0.8125, 10.8125, s.muzzle + 0.5, "gunmetal_dark", faces={"north": "bore"},
          grid=False)
    m.box("barrel", -0.5, 10.375, 2.5, 0.5, 10.875, 6.0, "gunmetal")
    # the sights: a blade by the muzzle, and a notch on the tang (two posts with the gap between)
    m.box("barrel", -0.125, 10.75, s.muzzle + 1.5, 0.125, 11.25, s.muzzle + 2.25, "gunmetal_dark", INF)
    m.box("barrel", -0.5, 10.875, 3.25, -0.125, 11.375, 3.625, "gunmetal_dark")
    m.box("barrel", 0.125, 10.875, 3.25, 0.5, 11.375, 3.625, "gunmetal_dark")
    stock(m, s)
    for z in s.bands:
        m.box("furniture", -1.0625, 7.9375, z - 0.25, 1.0625, 10.9375, z + 0.25, "gunmetal", grid=False)
    m.box("furniture", -1.0625, 7.9375, s.fore_end - 0.5, 1.0625, 9.6875, s.fore_end, "gunmetal", grid=False)
    # the trigger lever: hung under the lock section, running back under the wrist; and the side plate on the left
    m.box("furniture", -0.125, 6.25, 3.5, 0.125, 7.25, 4.0, "gunmetal_dark")
    m.box("furniture", -0.25, 5.75, 3.25, 0.25, 6.25, 10.5, "gunmetal", INF)
    m.box("furniture", -0.25, 5.25, 10.0, 0.25, 5.75, 10.5, "gunmetal", INF)
    m.box("furniture", 1.125, 8.25, -1.0, 1.25, 9.5, 4.5, "gunmetal", INF)
    m.box("furniture", -1.25, s.butt_low - 0.125, s.butt_end, 1.25, 9.625, s.butt_end + 0.375, "gunmetal", INF)
    matchlock(m)
    ramrod(m, s)
    return m, s


def handgonne_model():
    """The handgonne: a short, fat iron tube with a ring at the muzzle and at the breech, a touch-hole on top of the
    breech, a hook hung under the barrel (to catch on a wall for the kick), socketed onto a long wooden pole tucked under
    the arm, and capped with iron at its end. No sights. In the right fist, round the pole, the linstock: a stick running
    forward over the barrel, the slow match clamped in its fork, lit, hanging over the touch-hole. The ramrod rides
    in two straps under the barrel."""
    s = Spec(muzzle=-30.0, fore_end=-13.0, butt_end=26.0, butt_low=9.125, bands=(), rod_tail=-12.0, lock="touch",
             rod_head=-28.0, rod_y=7.875, ram_deep=14.0, pipe_zs=(-23.0, -16.0), pipe_top=8.5,
             rgrip=(0.0, 9.25, 6.0), lgrip=(0.0, 8.25, -10.0), pan_point=TOUCH_HOLE, cart_mat="horn", cart_at=(-20.0, 9.25),
             pipe_mat="gunmetal_dark",
             idle_view=(2.75, 14.75, 13.25), iron_view=(0.375, BORE + 4.0, 14.5), hand3p=(0, 9.25, 6.0), ground=(0, 9.0, -2.0))
    m = Model("jaymos_handgonne")
    frame(m, s)
    # the tube: rings at the breech and the muzzle (its face the bore), a middle ring, the touch-hole's dish on top
    m.box("barrel", -1.5, 8.5, s.muzzle + 1.0, 1.5, 11.5, -13.0, "gunmetal")
    m.box("barrel", -1.75, 8.25, s.muzzle, 1.75, 11.75, s.muzzle + 1.0, "gunmetal_dark", faces={"north": "bore"})
    m.box("barrel", -1.625, 8.375, -22.25, 1.625, 11.625, -21.25, "gunmetal_dark")
    m.box("barrel", -1.75, 8.25, -14.5, 1.75, 11.75, -13.0, "gunmetal_dark")
    m.box("barrel", -0.5, 11.5, -15.25, 0.5, 11.75, -14.25, "bore")
    # the hook under the barrel, and the socket the pole goes into
    m.box("barrel", -0.375, 6.75, -25.0, 0.375, 8.5, -24.25, "gunmetal_dark")
    m.box("barrel", -0.375, 6.75, -24.25, 0.375, 7.375, -23.0, "gunmetal_dark")
    m.box("barrel", -1.125, 8.875, -13.0, 1.125, 11.125, -10.0, "gunmetal")
    # the pole, its iron cap at the end
    m.box("stock", -0.875, 9.125, -10.0, 0.875, 10.875, s.butt_end, "walnut")
    m.box("furniture", -1.0, 9.0, s.butt_end, 1.0, 11.0, s.butt_end + 0.75, "gunmetal", INF)
    # the linstock in the right fist: the stick rising forward over the barrel, its fork, the match hanging from it
    m.bone("hammer", "gun", s.rgrip)
    rise = 10.5
    # (a cube's turn runs the other way from rot_x's in TaCZ's part space, y down: -rise lifts the front)
    m.box("hammer", -0.375, 10.875, -15.0, 0.0, 11.25, 7.0, "walnut_dark", rot=(-rise, 0, 0), pivot=s.rgrip)
    tip = rot_x((-0.1875, 11.0625, -15.0), s.rgrip, rise)
    tx, ty, tz = (round(v * 8) / 8 for v in tip)
    m.box("hammer", tx - 0.25, ty - 0.125, tz - 0.5, tx + 0.25, ty + 0.375, tz, "gunmetal_dark")
    # the match: down from the fork towards the touch-hole, its lit end glowing
    m.box("hammer", tx - 0.125, ty - 1.0, tz - 0.375, tx + 0.125, ty - 0.125, tz - 0.125, "horn")
    m.box("hammer", tx - 0.125, ty - 1.25, tz - 0.375, tx + 0.125, ty - 1.0, tz - 0.125, "flash")
    s.ember = (tx, ty - 1.125, tz - 0.25)
    # (no pan cover; the priming heaped on the touch-hole)
    m.bone("frizzen", "gun", TOUCH_HOLE)
    m.bone("pan_powder", "gun", TOUCH_HOLE)
    m.box("pan_powder", -0.375, 11.75, -15.125, 0.375, 11.875, -14.375, "powder", 0.01)
    touch_effects(m)
    ramrod(m, s)
    return m, s


def touch_effects(m):
    """The spark, flash and smoke of the handgonne's touch-hole, buried in the breech at rest (moved out by the shot)."""
    m.bone("pan_spark", "gun", (0.0, 10.0, -14.5))
    for (sx, sy, sz) in ((-0.25, 0.25, 0.0), (0.25, -0.125, 0.25), (0.0, 0.375, -0.375), (-0.375, -0.25, 0.375),
                         (0.125, 0.0, -0.125), (0.375, 0.25, -0.25)):
        m.box("pan_spark", sx - 0.125, 10.0 + sy - 0.125, -14.5 + sz - 0.125, sx + 0.125, 10.0 + sy + 0.125, -14.5 + sz + 0.125, "spark")
    m.bone("pan_flash", "gun", (0.0, 9.75, -14.5))
    m.box("pan_flash", -0.5, 9.25, -15.0, 0.5, 10.25, -14.0, "flash")
    m.box("pan_flash", -0.375, 10.25, -14.875, 0.375, 10.75, -14.125, "spark")
    m.bone("pan_smoke", "gun", (0.0, 9.75, -14.5))
    m.box("pan_smoke", -0.625, 9.25, -15.0, 0.625, 10.375, -14.0, "smoke")


def rot_x(p, pivot, deg):
    """Point p turned deg about the x axis through pivot, as Bedrock turns a cube (y up, z south)."""
    a = math.radians(deg)
    y, z = p[1] - pivot[1], p[2] - pivot[2]
    return (p[0], pivot[1] + y * math.cos(a) - z * math.sin(a), pivot[2] + y * math.sin(a) + z * math.cos(a))


# the pistol's grip: a slab hung from the back of the lock section, raked back GRIP_RAKE degrees about GRIP_PIVOT
GRIP_PIVOT = (0.0, 8.0, 5.5)
GRIP_RAKE = -32.0


def pistol_model():
    """A belt pistol: a short round barrel, the same lock as the long guns, a walnut half-stock with a raked bird's-head
    grip and a brass butt cap, a brass trigger guard, a short ramrod under the barrel."""
    s = Spec(muzzle=-16.0, fore_end=-12.5, butt_end=8.0, butt_low=2.0, bands=(), rod_tail=-3.0, pistol=True,
             idle_view=(4.5, 14.5, 24.0), iron_view=(0, BORE + 1.3, 15.0), hand3p=rot_x((0.0, 5.5, 6.25), GRIP_PIVOT, GRIP_RAKE),
             ground=(0, 5.5, -4.0), fixed_z=-4.0)
    m = Model("jaymos_flintlock_pistol")
    frame(m, s)
    # the barrel: a heavier breech, the tube, the muzzle ring and its dark bore, the tang along the wrist
    m.box("barrel", -0.875, 9.125, -4.0, 0.875, 10.875, 2.5, "gunmetal")
    m.box("barrel", -0.75, 9.25, s.muzzle + 0.5, 0.75, 10.75, -4.0, "gunmetal")
    m.box("barrel", -0.8125, 9.1875, s.muzzle, 0.8125, 10.8125, s.muzzle + 0.5, "gunmetal_dark", faces={"north": "bore"},
          grid=False)
    m.box("barrel", -0.5, 10.375, 2.5, 0.5, 10.875, 5.0, "gunmetal")
    m.box("barrel", -0.125, 10.75, s.muzzle + 1.0, 0.125, 11.125, s.muzzle + 1.625, "brass", INF)
    # the stock: forestock under the barrel, the lock section, and the grip raked back below the wrist
    m.box("stock", -0.875, 8.0, s.fore_end, 0.875, 9.625, -2.0, "walnut", faces={"north": "walnut_dark"})
    m.box("stock", -1.125, 7.25, -2.0, 1.125, 10.25, 5.0, "walnut")
    m.box("stock", -1.0, 2.0, 5.0, 1.0, 9.5, 7.75, "walnut", rot=(GRIP_RAKE, 0, 0), pivot=GRIP_PIVOT,
          faces={"down": "walnut_dark"})
    # the brass butt cap round the grip's end, and a brass nose cap
    m.box("furniture", -1.125, 1.5, 4.875, 1.125, 2.25, 7.875, "brass", INF, rot=(GRIP_RAKE, 0, 0), pivot=GRIP_PIVOT)
    m.box("furniture", -0.9375, 7.9375, s.fore_end - 0.5, 0.9375, 9.6875, s.fore_end, "brass", grid=False)
    # trigger guard (a bow under the lock section), the trigger, the side plate on the left
    m.box("furniture", -0.25, 5.75, 1.0, 0.25, 6.125, 4.75, "brass", INF)
    m.box("furniture", -0.25, 6.125, 1.0, 0.25, 7.25, 1.375, "brass", INF)
    m.box("furniture", -0.25, 6.125, 4.375, 0.25, 7.25, 4.75, "brass", INF)
    m.box("furniture", -0.125, 6.375, 2.5, 0.125, 7.25, 2.875, "gunmetal_dark")
    m.box("furniture", 1.125, 8.25, -1.0, 1.25, 9.5, 4.0, "brass", INF)
    lock(m)
    ramrod(m, s)
    return m, s


def ramrod(m, s):
    """The rod in its channel under the barrel (its own bone, pivot at the head by the muzzle), and its two pipes."""
    # (the handgonne's rides under its barrel: its head, its pipes and how far it goes down the bore are its own)
    head = getattr(s, "rod_head", None) or (s.fore_end - 4.0 if s.fore_end < -30 else s.fore_end - 3.0)
    s.rod_head = head
    s.rod_len = s.rod_tail - head
    s.rod_y = getattr(s, "rod_y", 7.875)
    y = s.rod_y
    m.bone("ramrod", "gun", (0.0, y, head))
    m.box("ramrod", -0.25, y - 0.25, head, 0.25, y + 0.25, s.rod_tail, "gunmetal_dark")
    m.box("ramrod", -0.3125, y - 0.3125, head - 0.5, 0.3125, y + 0.3125, head, "gunmetal", grid=False)
    pipes = getattr(s, "pipe_zs", None) or [q(round((s.fore_end + (-2.0 - s.fore_end) * f) * 8) / 8) for f in (0.35, 0.75)]
    top = getattr(s, "pipe_top", y + 0.125)
    for z in pipes:
        m.box("furniture", -0.375, y - 0.375, z - 0.5, 0.375, top, z + 0.5, getattr(s, "pipe_mat", "brass"), INF)


def frame(m, s):
    """The bones TaCZ looks for, our parts' groups, the hands, and the positioning nodes on our grip and sights."""
    m.bone("root", pivot=(0, 8, 7))
    m.bone("gun", "root", (0, 9, 2))
    m.bone("constraint", "gun", (0, BORE + 1.25, -4))
    for part in ("stock", "barrel", "furniture", "lock"):
        m.bone(part, "gun", (0, 9, 2))
    m.bone("positioning2", "gun")
    m.bone("muzzle_pos", "positioning2", (0, BORE, s.muzzle - 0.5))
    m.bone("muzzle_flash", "positioning2", (0, BORE, s.muzzle - 0.5))
    m.bone("scope_pos", "positioning2", (0, BORE + 1.5, 0))
    # the hands hang from the root (not the gun), so the reload can move the gun and the hands each their own way
    m.bone("righthand", "root", (-6, 19, 0))
    m.bone("righthand_pos", "righthand", (-6, 8, 0))
    m.bone("lefthand", "root", (6, 19, 0))
    m.bone("lefthand_pos", "lefthand", (6, 8, 0))
    # the cartridge the left hand brings up in the reload, buried in the butt at rest
    # (the pistol's, buried in its lock section)
    # (the pistol's, buried in its lock section; the handgonne's, in its barrel)
    cz, cy = getattr(s, "cart_at", None) or ((2.0, 8.0) if getattr(s, "pistol", False) else (16.0, 7.0))
    m.bone("cartridge", "root", (0, cy, cz))
    # (the early guns' is a powder flask of horn)
    cm = getattr(s, "cart_mat", "paper")
    m.box("cartridge", -0.375, cy - 0.75, cz - 0.5, 0.375, cy + 0.75, cz + 0.25, cm)
    m.box("cartridge", -0.3125, cy + 0.75, cz - 0.4375, 0.3125, cy + 1.0, cz + 0.1875, "walnut_dark" if cm != "paper" else "paper", grid=False)
    # the eye: at the hip a little behind and above the wrist; aiming, along the top of the barrel to the front sight
    idle = getattr(s, "idle_view", (2.75, 12.5, 15.5))
    m.bone("camera", pivot=idle)
    m.bone("view")
    m.bone("idle_view", "view", idle)
    m.bone("iron_view", "view", getattr(s, "iron_view", (0, BORE + 1.3, 17.5)))
    m.bone("refit_view", "view", (28, 9, -8), (0, 90, 0))
    m.bone("positioning", pivot=(0, 0, 0))
    # third person: the fist closes on the wrist, just behind the trigger
    # (the pistol's fist closes round its grip)
    m.bone("thirdperson_hand", "positioning", getattr(s, "hand3p", (0, 7.75, 8.0)))
    m.bone("ground", "positioning", getattr(s, "ground", (0, 5.5, -6.0)))
    m.bone("fixed", "positioning", (0, 8.5, getattr(s, "fixed_z", (s.muzzle + s.butt_end) / 2)), (0, 90, 0))


# ---- solving the hands ------------------------------------------------------------------------------------------------
# TaCZ draws vanilla's arm on lefthand_pos / righthand_pos (turned 180 about z first). Given where the fist should be
# (a point on the gun, in view space at the hip), which way the arm runs (shoulder to fist) and which way its inner
# side faces, find the hand bone's rotation and position keys. ARM_SCALE stretches the arm as TaCZ guns do.
ARM_SCALE = [1.0, 1.5, 1.0]


def unit(v):
    n = math.sqrt(sum(x * x for x in v)) or 1.0
    return [x / n for x in v]


def cross(a, b):
    return [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]]


def dot(a, b):
    return sum(x * y for x, y in zip(a, b))


def basis(d, u):
    """An orthonormal frame [d, u', w] with u' the part of u square to d."""
    d = unit(d)
    u = unit([u[i] - dot(u, d) * d[i] for i in range(3)])
    w = cross(d, u)
    return [d, u, w]


def lin(m):
    return [[m[i][j] for j in range(3)] for i in range(3)]


def mat3_mul(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]


def mat3_vec(a, v):
    return [sum(a[i][k] * v[k] for k in range(3)) for i in range(3)]


def transpose(a):
    return [[a[j][i] for j in range(3)] for i in range(3)]


def bone_matrix(geo, pose, name, base):
    """The full transform down to (and including) bone {@code name}, as TaCZ's render walks it."""
    m = base
    for b in geo.path(name):
        x, y, z = geo.local(b)
        m = tp.mul(m, tp.tr(*pose.offset.get(b.name, [0.0, 0.0, 0.0])))
        m = tp.mul(m, tp.tr(x / 16.0, y / 16.0, z / 16.0))
        m = tp.mul(m, tp.mul(tp.rz(b.rotation[2]), tp.mul(tp.ry(b.rotation[1]), tp.rx(b.rotation[0]))))
        r = pose.rot.get(b.name)
        if r:
            m = tp.mul(m, tp.euler_rot(*r))
        m = tp.mul(m, tp.sc(*pose.scale.get(b.name, [1.0, 1.0, 1.0])))
    return m


def point(geo, pose, bone, p, base):
    """A Bedrock-space point {@code p} on {@code bone}, carried through the pose into view space."""
    b = geo.bones[bone]
    px, py, pz = b.pivot
    return tp.apply(bone_matrix(geo, pose, bone, base), ((p[0] - px) / 16.0, (py - p[1]) / 16.0, (p[2] - pz) / 16.0))


def solve_hand(geo, right, fist_view, arm_view, inner_view, base, pose):
    """The rotation (degrees) and position (Bedrock units) keys for a hand bone, so the arm's fist is at fist_view, the
    arm runs along arm_view (shoulder to fist) and its inner side faces inner_view (all in view space)."""
    hand = geo.bones["righthand" if right else "lefthand"]
    hpos = geo.bones["righthand_pos" if right else "lefthand_pos"]
    # in the hand bone's frame, after its own rotation: its scale, the _pos child, the 180 turn and the arm part
    px = -5.0 if right else 5.0
    hx, hy, hz = geo.local(hpos)
    arm = tp.mul(tp.sc(*ARM_SCALE), tp.tr(hx / 16.0, hy / 16.0, hz / 16.0))
    arm = tp.mul(arm, tp.rz(math.pi))
    arm = tp.mul(arm, tp.tr(px / 16.0, 2 / 16.0, 0.0))
    arm = tp.mul(arm, tp.rz(0.1 if right else -0.1))
    cx = -1.0 if right else 1.0
    fist = tp.apply(arm, (cx / 16.0, 10 / 16.0, 0.0))
    shoulder = tp.apply(arm, (cx / 16.0, -2 / 16.0, 0.0))
    d_h = unit([fist[i] - shoulder[i] for i in range(3)])
    # the arm's inner side: +x for the right arm (towards the body), -x for the left
    inner = tp.apply(arm, ((cx + (2.0 if right else -2.0)) / 16.0, 4 / 16.0, 0.0))
    mid = tp.apply(arm, (cx / 16.0, 4 / 16.0, 0.0))
    u_h = [inner[i] - mid[i] for i in range(3)]
    return solve_frame(geo, pose, hand.name, base, d_h, u_h, fist, fist_view, arm_view, inner_view)


def solve_frame(geo, pose, bone, base, d_h, u_h, p_h, target_view, d_view, u_view):
    """The rotation (degrees) and position (Bedrock units) keys for {@code bone} so that, in view space, its own
    direction d_h points along d_view, its direction u_h leans towards u_view, and its point p_h (all in the bone's own
    frame, blocks) lands on target_view. The bone's parent keeps its pose."""
    b = geo.bones[bone]
    parent = bone_matrix(geo, pose, b.parent, base)
    # the parent's frame is rigid (TaCZ's chain has no scale above the hands): undo its rotation by its transpose
    pinv = transpose([unit(r) for r in lin(parent)])
    d_t = mat3_vec(pinv, unit(d_view))
    u_t = mat3_vec(pinv, unit(u_view))
    # Q maps the bone's vectors to its parent's: Q = [d_t u_t w_t] [d_h u_h w_h]^T
    bt, bh = basis(d_t, u_t), basis(d_h, u_h)
    rot = [[sum(bt[k][i] * bh[k][j] for k in range(3)) for j in range(3)] for i in range(3)]
    # TaCZ turns z, then y, then x (MathUtil.toQuaternion): Q = Rz(c) Ry(b) Rx(a)
    ry_ = math.asin(max(-1.0, min(1.0, -rot[2][0])))
    rx_ = math.atan2(rot[2][1], rot[2][2])
    rz_ = math.atan2(rot[1][0], rot[0][0])
    local = geo.local(b)
    q_p = mat3_vec(rot, p_h)
    want = tp.apply(parent_inverse(parent), target_view)
    off = [want[i] - local[i] / 16.0 - q_p[i] for i in range(3)]
    return [math.degrees(rx_), math.degrees(ry_), math.degrees(rz_)], [off[0] * 16.0, -off[1] * 16.0, off[2] * 16.0]


def solve_gun(geo, base, p_bedrock, target_view, bore_view, top_view):
    """Keys for the gun bone so its Bedrock point p_bedrock sits at target_view, the bore runs along bore_view (breech
    to muzzle) and the top of the gun faces top_view."""
    b = geo.bones["gun"]
    px, py, pz = b.pivot
    p_h = [(p_bedrock[0] - px) / 16.0, (py - p_bedrock[1]) / 16.0, (p_bedrock[2] - pz) / 16.0]
    # in a part's own frame y runs down: the bore (to the north) is -z, the top is -y
    return solve_frame(geo, tp.Pose(), "gun", base, [0, 0, -1], [0, -1, 0], p_h, target_view, bore_view, top_view)


def parent_inverse(m):
    """The inverse of a rigid transform that may carry a uniform scale."""
    l3 = lin(m)
    s = math.sqrt(sum(l3[0][i] ** 2 for i in range(3)))
    r = [[l3[i][j] / s for j in range(3)] for i in range(3)]
    rt = transpose(r)
    t = [m[0][3], m[1][3], m[2][3]]
    inv = tp.ident()
    for i in range(3):
        for j in range(3):
            inv[i][j] = rt[i][j] / s
        inv[i][3] = -sum(rt[i][k] * t[k] for k in range(3)) / s
    return inv


# ---- animations -----------------------------------------------------------------------------------------------------


def r4(v):
    return round(v, 4)


def keys(pairs, smooth=True):
    out = {}
    for t, v in pairs:
        v = [r4(x) for x in v]
        out[f"{t:.4g}"] = {"post": v, "lerp_mode": "catmullrom"} if smooth else v
    return out


def unwrap(seq):
    """Euler keys made continuous (no 179 to -179 jumps between neighbours)."""
    out = []
    for t, v in seq:
        if out:
            prev = out[-1][1]
            v = [x + 360.0 * round((p - x) / 360.0) for x, p in zip(v, prev)]
        out.append((t, v))
    return out


class Rig:
    """One gun's model in TaCZ's terms, for solving hands against it."""

    def __init__(self, model):
        path = os.path.join(tempfile.gettempdir(), f"jaymos_{model.ident}_geo.json")
        with open(path, "w", encoding="utf-8") as f:
            json.dump(model.json(), f)
        self.geo = tp.Geo(path)
        self.base = tp.first_person(self.geo, "idle_view")

    def pose(self, gun_rot=(0, 0, 0), gun_pos=(0, 0, 0), rod_rot=(0, 0, 0), rod_pos=(0, 0, 0)):
        p = tp.Pose()
        p.layer({"bones": {"gun": {"rotation": list(gun_rot), "position": list(gun_pos)},
                           "ramrod": {"rotation": list(rod_rot), "position": list(rod_pos)}}}, 0, False)
        return p


# where the hands go and which way the arms run, in view space (x right, y up, z towards you)
RIGHT_ARM_HIP = ([-0.3, 0.12, -1.0], [-0.6, 0.75, 0.0])   # from the lower right, inner side up and in to the wrist
LEFT_ARM_HIP = ([0.62, 0.5, -1.0], [0.25, 0.9, 0.2])      # from the lower left, palm up under the forestock: seen beside the gun, not hidden behind it


def ease(f):
    """Smooth in and out (smoothstep): moves start and stop gently and never overshoot their keys."""
    return f * f * (3.0 - 2.0 * f)


def euler_mat(deg):
    return lin(tp.euler_rot(*(math.radians(v) for v in deg)))


def mat_euler(r):
    """Degrees (x, y, z) with r = Rz Ry Rx, TaCZ's order."""
    return [math.degrees(math.atan2(r[2][1], r[2][2])), math.degrees(math.asin(max(-1.0, min(1.0, -r[2][0])))),
            math.degrees(math.atan2(r[1][0], r[0][0]))]


def mat_quat(r):
    tr_ = r[0][0] + r[1][1] + r[2][2]
    if tr_ > 0:
        s = math.sqrt(tr_ + 1.0) * 2
        return [0.25 * s, (r[2][1] - r[1][2]) / s, (r[0][2] - r[2][0]) / s, (r[1][0] - r[0][1]) / s]
    if r[0][0] > r[1][1] and r[0][0] > r[2][2]:
        s = math.sqrt(1.0 + r[0][0] - r[1][1] - r[2][2]) * 2
        return [(r[2][1] - r[1][2]) / s, 0.25 * s, (r[0][1] + r[1][0]) / s, (r[0][2] + r[2][0]) / s]
    if r[1][1] > r[2][2]:
        s = math.sqrt(1.0 + r[1][1] - r[0][0] - r[2][2]) * 2
        return [(r[0][2] - r[2][0]) / s, (r[0][1] + r[1][0]) / s, 0.25 * s, (r[1][2] + r[2][1]) / s]
    s = math.sqrt(1.0 + r[2][2] - r[0][0] - r[1][1]) * 2
    return [(r[1][0] - r[0][1]) / s, (r[0][2] + r[2][0]) / s, (r[1][2] + r[2][1]) / s, 0.25 * s]


def quat_mat(q):
    w, x, y, z = q
    return [[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
            [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
            [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]]


def slerp_euler(a, b, f):
    """The turn f of the way from Euler a to Euler b (degrees), the short way round."""
    qa, qb = mat_quat(euler_mat(a)), mat_quat(euler_mat(b))
    d = dot(qa, qb)
    if d < 0:
        qb, d = [-v for v in qb], -d
    if d > 0.9995:
        q = unit([x + (y - x) * f for x, y in zip(qa, qb)])
    else:
        th = math.acos(d)
        s0, s1 = math.sin((1 - f) * th) / math.sin(th), math.sin(f * th) / math.sin(th)
        q = [x * s0 + y * s1 for x, y in zip(qa, qb)]
    return mat_euler(quat_mat(q))


def lerp(a, b, f):
    return [x + (y - x) * f for x, y in zip(a, b)]


def segment(seq, t):
    """(i, eased f) for the keyed span of seq [(t, ...)] that t falls in."""
    for i in range(len(seq) - 1):
        t0, t1 = seq[i][0], seq[i + 1][0]
        if t0 <= t <= t1:
            return i, ease(0.0 if t1 <= t0 else (t - t0) / (t1 - t0))
    return len(seq) - 2, 1.0


class Drill:
    """A handling move keyed at its main poses and written out sampled (30 a second, linear between samples): the gun
    turns the short way between its poses, and at every sample each hand is solved onto the point it holds, so the
    hands stay on the gun and the ramrod however they move. TaCZ's catmull-rom keys would swing past held poses."""

    FPS = 30

    def __init__(self, rig, length, gun, rod=None, right=(), left=()):
        self.rig, self.length = rig, length
        self.gun = gun      # [(t, rot, pos)]
        self.rod = rod or [(0.0, [0, 0, 0], [0, 0, 0]), (length, [0, 0, 0], [0, 0, 0])]
        self.right, self.left = list(right), list(left)  # [(t, where, arm dir, inner dir)]
        n = int(round(length * self.FPS))
        self.times = sorted({r4(i / self.FPS) for i in range(n + 1)} | {r4(length)})

    @staticmethod
    def channel(seq, t, turn):
        i, f = segment(seq, t)
        (_, r0, p0), (_, r1, p1) = seq[i], seq[i + 1]
        return (slerp_euler(r0, r1, f) if turn else lerp(r0, r1, f)), lerp(p0, p1, f)

    def pose(self, t):
        g = self.channel(self.gun, t, True)
        r = self.channel(self.rod, t, False)
        return self.rig.pose(g[0], g[1], r[0], r[1])

    def where(self, pose, w):
        return point(self.rig.geo, pose, w[0], w[1], self.rig.base) if isinstance(w, tuple) else list(w)

    def hand_at(self, frames, t, pose):
        """(fist, arm dir, inner dir) in view space at t."""
        i, f = segment(frames, t)
        (_, w0, a0, n0), (_, w1, a1, n1) = frames[i], frames[i + 1]
        return lerp(self.where(pose, w0), self.where(pose, w1), f), unit(lerp(unit(a0), unit(a1), f)), \
            unit(lerp(unit(n0), unit(n1), f))

    def bones(self):
        out = {}
        gun_r, gun_p, rod_r, rod_p = [], [], [], []
        hands = {"righthand": ([], []), "lefthand": ([], [])}
        for t in self.times:
            g = self.channel(self.gun, t, True)
            r = self.channel(self.rod, t, False)
            gun_r.append((t, g[0]))
            gun_p.append((t, g[1]))
            rod_r.append((t, r[0]))
            rod_p.append((t, r[1]))
            pose = self.pose(t)
            for name, frames in (("righthand", self.right), ("lefthand", self.left)):
                if frames:
                    fist, arm, inner = self.hand_at(frames, t, pose)
                    rot, pos = solve_hand(self.rig.geo, name == "righthand", fist, arm, inner, self.rig.base, pose)
                    hands[name][0].append((t, rot))
                    hands[name][1].append((t, pos))
        out["gun"] = {"rotation": keys(unwrap(gun_r), False), "position": keys(gun_p, False)}
        if any(any(v) for _, v in rod_r + rod_p):
            out["ramrod"] = {"rotation": keys(rod_r, False), "position": keys(rod_p, False)}
        for name, (rots, poss) in hands.items():
            if rots:
                out[name] = {"rotation": keys(unwrap(rots), False), "position": keys(poss, False), "scale": ARM_SCALE}
        return out


# the pistol: the right arm out from the lower right to the grip; the left hand down out of sight (a view-space point and
# its arm, inner side), until it comes up to load
PISTOL_RIGHT = ([-0.22, 0.3, -1.0], [-0.6, 0.75, 0.0])
LEFT_REST = ([-0.5, -2.2, -0.3], [-0.05, -1.0, 0.05], [1.0, 0.0, 0.0])


def pistol(s):
    return getattr(s, "pistol", False)


def grip_points(s):
    """The right fist round the wrist (the pistol's: round its grip), the left fist under the forestock (Bedrock points on
    the gun bone; the pistol's left hand holds nothing)."""
    if pistol(s):
        return rot_x((0.0, 6.25, 6.25), GRIP_PIVOT, GRIP_RAKE), None
    # (the handgonne's: the right fist round the pole with the linstock, the left under the socket)
    if getattr(s, "rgrip", None):
        return s.rgrip, s.lgrip
    return (0.0, 7.0, 8.25), (0.0, 7.4, -13.0 if s.muzzle < -40 else -9.0)


def lock_kind(s):
    """"flint" (the flintlocks), "match" (the arquebus's matchlock) or "touch" (the handgonne, fired by hand)."""
    return getattr(s, "lock", "flint")


def right_arm(s):
    return PISTOL_RIGHT if pistol(s) else RIGHT_ARM_HIP


def idle_bones(rig, s, empty):
    """The held pose: both hands on the gun; the lock loaded (full cock, pan shut) or spent (cock down, pan open)."""
    pose = rig.pose()
    rgrip, lgrip = grip_points(s)
    rr, rp = solve_hand(rig.geo, True, point(rig.geo, pose, "gun", rgrip, rig.base), *right_arm(s), rig.base, pose)
    if lgrip is None:
        lr, lp = solve_hand(rig.geo, False, LEFT_REST[0], LEFT_REST[1], LEFT_REST[2], rig.base, pose)
    else:
        lr, lp = solve_hand(rig.geo, False, point(rig.geo, pose, "gun", lgrip, rig.base), *LEFT_ARM_HIP, rig.base, pose)
    # (a matchlock's serpentine springs back up as the trigger is let go, and the linstock is lifted off the touch-hole:
    # only the pan's cover stays open and the priming gone)
    kind = lock_kind(s)
    bones = {
        "righthand": {"rotation": [r4(x) for x in rr], "position": [r4(x) for x in rp], "scale": ARM_SCALE},
        "lefthand": {"rotation": [r4(x) for x in lr], "position": [r4(x) for x in lp], "scale": ARM_SCALE},
        "hammer": {"rotation": [COCK_FALL, 0, 0] if empty and kind == "flint" else [0, 0, 0]},
        "frizzen": {"rotation": [FRIZZEN_OPEN if kind == "flint" else COVER_OPEN, 0, 0] if empty and kind != "touch" else [0, 0, 0]},
        # the spent pan is empty: its priming sunk out of sight
        "pan_powder": {"position": [0, -0.5, 0] if empty else [0, 0, 0]},
        "constraint": {"rotation": [0.2, 0.2, 0.1], "position": [0.1, 0.1, 0.2]},
    }
    return bones


# The flash and spark bones lie buried in the stock at rest; the shot carries them out over the pan (these offsets,
# Bedrock units) and grows them
SPARK_OUT = [PAN[0] - 0.0, PAN[1] - 9.0 + 0.25, PAN[2] - 1.0 - 0.5]
FLASH_OUT = [PAN[0] - 0.25, PAN[1] - 8.5 + 0.75, PAN[2] - 1.25]
SMOKE_OUT = [PAN[0] - 0.5, PAN[1] - 8.5 + 1.5, PAN[2] - 2.5]


def shoot(kick, s=None):
    """Added on top of the held pose (static_bolt_caught takes over as the round goes: cock down, pan open), so the cock
    and frizzen are keyed from where full cock and a shut pan are, relative to that, back to nothing: the cock falls,
    strikes, the frizzen flies open, the spark showers into the pan and the priming flashes, then the kick."""
    if s is not None and lock_kind(s) == "match":
        return shoot_match(kick)
    if s is not None and lock_kind(s) == "touch":
        return shoot_touch(kick)
    k = kick
    hide = [0, 0, 0]
    return {"animation_length": 0.9, "bones": {
        "hammer": {"rotation": keys([(0, [-COCK_FALL, 0, 0]), (0.025, [6, 0, 0]), (0.045, [0, 0, 0])], False)},
        "frizzen": {"rotation": keys([(0, [-FRIZZEN_OPEN, 0, 0]), (0.02, [-FRIZZEN_OPEN, 0, 0]), (0.05, [6, 0, 0]),
                                      (0.08, [0, 0, 0])], False)},
        "pan_spark": {"position": keys([(0, hide), (0.019, hide), (0.02, SPARK_OUT), (0.07, [SPARK_OUT[0] - 0.25, SPARK_OUT[1] - 0.5, SPARK_OUT[2] + 0.25]),
                                        (0.071, hide)], False),
                      "scale": keys([(0, [1, 1, 1]), (0.02, [0.6, 0.6, 0.6]), (0.035, [1.6, 1.6, 1.6]), (0.07, [1.0, 1.0, 1.0])], False)},
        "pan_flash": {"position": keys([(0, hide), (0.029, hide), (0.03, FLASH_OUT), (0.16, [FLASH_OUT[0] - 0.5, FLASH_OUT[1] + 1.0, FLASH_OUT[2]]),
                                        (0.161, hide)], False),
                      "scale": keys([(0, [1, 1, 1]), (0.03, [0.5, 0.5, 0.5]), (0.06, [1.8, 2.2, 1.8]), (0.16, [0.6, 0.8, 0.6])], False)},
        "pan_smoke": {"position": keys([(0, hide), (0.059, hide), (0.06, SMOKE_OUT), (0.6, [SMOKE_OUT[0] - 1.5, SMOKE_OUT[1] + 4.0, SMOKE_OUT[2] + 1.0]),
                                        (0.601, hide)], False),
                      "scale": keys([(0, [1, 1, 1]), (0.06, [0.6, 0.6, 0.6]), (0.3, [1.8, 1.8, 1.8]), (0.6, [2.6, 2.4, 2.6])], False)},
        "root": {"rotation": keys([(0, [0, 0, 0]), (0.05, [0, 0, 0]), (0.08, [7 * k, -1.5 * k, -3 * k]), (0.2, [4 * k, -0.6, -1.2]),
                                   (0.45, [0.8 * k, 0, 0]), (0.9, [0, 0, 0])]),
                 "position": keys([(0, [0, 0, 0]), (0.05, [0, 0, 0]), (0.08, [0, 0.4 * k, 2.6 * k]), (0.22, [0, 0.2, 1.0]),
                                   (0.9, [0, 0, 0])])},
        "camera": {"rotation": keys([(0, [0, 0, 0]), (0.05, [0, 0, 0]), (0.09, [1.6 * k, 0.4, -0.8]), (0.4, [0, 0, 0])])},
    }}


def shoot_match(kick):
    """The arquebus: the trigger lever squeezed, the serpentine swings forward and puts the lit match in the pan, the
    priming flashes (the charge goes off with it: its report and its blast are the server's, Kingdoms' EarlyGuns, so a
    damp pan that only flashes shows just this), and it springs back up. Keyed from rest, not from the spent pose (the
    serpentine is at rest in both), so a shot that doesn't take still looks right."""
    k = kick
    hide = [0, 0, 0]
    return {"animation_length": 0.9, "bones": {
        "hammer": {"rotation": keys([(0, [0, 0, 0]), (0.05, [SERP_FALL, 0, 0]), (0.16, [SERP_FALL, 0, 0]), (0.3, [0, 0, 0])], False)},
        "pan_flash": {"position": keys([(0, hide), (0.049, hide), (0.05, FLASH_OUT), (0.18, [FLASH_OUT[0] - 0.5, FLASH_OUT[1] + 1.0, FLASH_OUT[2]]),
                                        (0.181, hide)], False),
                      "scale": keys([(0, [1, 1, 1]), (0.05, [0.5, 0.5, 0.5]), (0.08, [1.9, 2.3, 1.9]), (0.18, [0.6, 0.8, 0.6])], False)},
        "pan_smoke": {"position": keys([(0, hide), (0.079, hide), (0.08, SMOKE_OUT), (0.7, [SMOKE_OUT[0] - 1.5, SMOKE_OUT[1] + 4.0, SMOKE_OUT[2] + 1.0]),
                                        (0.701, hide)], False),
                      "scale": keys([(0, [1, 1, 1]), (0.08, [0.6, 0.6, 0.6]), (0.35, [1.8, 1.8, 1.8]), (0.7, [2.6, 2.4, 2.6])], False)},
        # (a small settle: the kick itself, the aim thrown up and the shove, is the server's)
        "root": {"rotation": keys([(0, [0, 0, 0]), (0.06, [0, 0, 0]), (0.1, [4 * k, -1.0 * k, -2 * k]), (0.25, [2 * k, -0.4, -0.8]),
                                   (0.9, [0, 0, 0])]),
                 "position": keys([(0, [0, 0, 0]), (0.06, [0, 0, 0]), (0.1, [0, 0.3 * k, 1.8 * k]), (0.25, [0, 0.15, 0.7]),
                                   (0.9, [0, 0, 0])])},
    }}


# where the handgonne's touch-hole shows its spark, flash and smoke, from where they lie buried in the breech
TOUCH_SPARK = [0.0, 1.875, -0.25]
TOUCH_FLASH = [0.0, 2.25, -0.25]
TOUCH_SMOKE = [0.0, 2.5, -0.25]
TOUCH_TIME = 0.5  # seconds from the click to the shot (Kingdoms' EarlyGuns.Rung.HANDGONNE.touch, 10 ticks)


def shoot_touch(kick):
    """The handgonne: the linstock dips its match to the touch-hole, the priming sputters and hisses for half a second
    while the match is held there, then it flashes up out of the hole (the charge goes off with it: the report, the blast
    and the kick are the server's) and the match is lifted away. If the priming doesn't take, it only sputters."""
    k = kick
    hide = [0, 0, 0]
    t = TOUCH_TIME
    sparks = [(0, hide), (0.119, hide)]
    scale = [(0, [1, 1, 1])]
    rnd = random.Random(5)
    at = 0.12
    while at < t:
        sparks.append((round(at, 3), [TOUCH_SPARK[0] + rnd.uniform(-0.15, 0.15), TOUCH_SPARK[1] + rnd.uniform(-0.1, 0.3),
                                      TOUCH_SPARK[2] + rnd.uniform(-0.15, 0.15)]))
        scale.append((round(at, 3), [rnd.uniform(0.4, 0.9)] * 3))
        at += 0.05
    sparks += [(t + 0.06, [TOUCH_SPARK[0], TOUCH_SPARK[1] + 0.75, TOUCH_SPARK[2]]), (t + 0.061, hide)]
    scale += [(t, [1.4, 1.4, 1.4]), (t + 0.06, [1.0, 1.0, 1.0])]
    return {"animation_length": 1.3, "bones": {
        "hammer": {"rotation": keys([(0, [0, 0, 0]), (0.12, [LINSTOCK_DIP, 0, 0]), (t + 0.04, [LINSTOCK_DIP, 0, 0]),
                                     (t + 0.25, [-2.0, 0, 0]), (t + 0.45, [0, 0, 0])], False)},
        "pan_spark": {"position": keys(sparks, False), "scale": keys(scale, False)},
        "pan_flash": {"position": keys([(0, hide), (t - 0.001, hide), (t, TOUCH_FLASH), (t + 0.14, [TOUCH_FLASH[0], TOUCH_FLASH[1] + 1.5, TOUCH_FLASH[2]]),
                                        (t + 0.141, hide)], False),
                      "scale": keys([(0, [1, 1, 1]), (t, [0.5, 0.5, 0.5]), (t + 0.03, [1.6, 2.6, 1.6]), (t + 0.14, [0.6, 0.9, 0.6])], False)},
        "pan_smoke": {"position": keys([(0, hide), (0.119, hide), (0.12, TOUCH_SMOKE), (t, [TOUCH_SMOKE[0], TOUCH_SMOKE[1] + 0.75, TOUCH_SMOKE[2]]),
                                        (t + 0.7, [TOUCH_SMOKE[0] - 1.0, TOUCH_SMOKE[1] + 4.5, TOUCH_SMOKE[2] + 1.0]), (t + 0.701, hide)], False),
                      "scale": keys([(0, [1, 1, 1]), (0.12, [0.3, 0.3, 0.3]), (t, [0.6, 0.7, 0.6]), (t + 0.3, [1.9, 1.9, 1.9]),
                                     (t + 0.7, [2.6, 2.4, 2.6])], False)},
        "root": {"rotation": keys([(0, [0, 0, 0]), (t + 0.01, [0, 0, 0]), (t + 0.05, [4 * k, -1.0 * k, -2 * k]), (t + 0.2, [2 * k, -0.4, -0.8]),
                                   (t + 0.8, [0, 0, 0])]),
                 "position": keys([(0, [0, 0, 0]), (t + 0.01, [0, 0, 0]), (t + 0.05, [0, 0.3 * k, 2.2 * k]), (t + 0.2, [0, 0.15, 0.8]),
                                   (t + 0.8, [0, 0, 0])])},
    }}


TILT_PAN, TILT_BORE, TILT_TOP = [0.12, -0.2, -0.5], [-0.35, 0.3, -1.0], [-0.7, 0.7, 0.25]
UP_MUZZLE, UP_BORE, UP_TOP = [0.04, 0.02, -0.58], [-0.06, 1.0, 0.1], [0.3, 0.0, -1.0]
SMALL_PAN, SMALL_MUZZLE, SMALL_BORE, SMALL_MOUTH = [0.16, -0.2, -0.85], [0.12, -0.16, -1.0], [-0.05, 0.85, -0.5], [-0.1, -0.3, -0.8]
MOUTH = [0.06, -0.15, -0.5]   # where the cartridge is bitten open: low in front of the face, so the arm stays clear


def reload(rig, s, length, lead=0.0, tail=0.0):
    """The whole drill, at {@code length} seconds (written for 4 s and scaled): see the module doc. {@code lead} and {@code tail}
    seconds of it the gun is only held, the other hand being busy."""
    sc = (length - lead - tail) / 4.0

    def T(t):
        return r4(lead + t * sc)

    m = rig
    rgrip, lgrip = grip_points(s)
    kind = lock_kind(s)
    # where the gun goes, solved from where it should be seen (view space: x right, y up, -z ahead):
    # half-cocking and priming, the lock rolled up towards you at the lower right, the muzzle off to the left
    # (the handgonne's touch-hole)
    # (a pistol further out, leaning away, so the hand at work doesn't hide it)
    small = pistol(s)
    tilt_rot, tilt_pos = solve_gun(m.geo, m.base, getattr(s, "pan_point", PAN), SMALL_PAN if small else TILT_PAN, TILT_BORE, TILT_TOP)
    # loading, the gun up on end in front of you, its muzzle just below your eyes, the lock side towards you
    up_rot, up_pos = solve_gun(m.geo, m.base, (0.0, BORE, s.muzzle), SMALL_MUZZLE if small else UP_MUZZLE, SMALL_BORE if small else UP_BORE, UP_TOP)
    zero = [0, 0, 0]
    # ramrod moves (in the gun's frame): drawn clear of its pipes, turned head-down, rammed, and back
    out_z = -(s.rod_len + 1.0)
    bore_dy = BORE - s.rod_y
    ram_deep = getattr(s, "ram_deep", s.rod_len - 2.0)
    gun_keys = [
        (0.0, zero, zero), *([(T(0.0), zero, zero)] if lead else []), (T(0.35), tilt_rot, tilt_pos), (T(1.05), tilt_rot, tilt_pos),
        (T(1.45), up_rot, up_pos),
        (T(3.4), up_rot, up_pos), (T(3.75), tilt_rot, tilt_pos), (T(3.95), zero, zero), (r4(length), zero, zero)]
    flip = [-180, 0, 0]
    rod_keys = [
        (0.0, zero, zero), (T(2.0), zero, zero), (T(2.2), zero, [0, 0, out_z * 0.5]),
        (T(2.35), zero, [0, 0, out_z]), (T(2.5), flip, [0, bore_dy, 0]),
        (T(2.6), flip, [0, bore_dy, ram_deep * 0.4]), (T(2.72), flip, [0, bore_dy, ram_deep]),
        (T(2.82), flip, [0, bore_dy, ram_deep * 0.6]), (T(2.92), flip, [0, bore_dy, ram_deep]),
        (T(3.05), flip, [0, bore_dy, 0]), (T(3.2), zero, [0, 0, out_z]),
        (T(3.4), zero, zero), (r4(length), zero, zero)]
    drill = Drill(m, length, gun_keys, rod_keys)
    pose_at = drill.pose

    muzzle = (0.0, BORE, s.muzzle + 0.5)
    rod_grip = (0.0, s.rod_y, s.rod_tail - 3.0)    # the rod's far end, where the hand takes it to draw and ram
    rod_head = (0.0, s.rod_y, s.rod_head - 0.25)
    pan = (PAN[0] - 0.5, PAN[1] + 0.25, PAN[2]) if kind != "touch" else (0.0, TOUCH_HOLE[1] + 0.75, TOUCH_HOLE[2])
    hammer = getattr(s, "cock_point", (TUMBLER[0] - 0.25, TUMBLER[1] + 2.0, TUMBLER[2] + 0.5))
    # (the early guns have no cartridge to bite: their powder is poured from a flask, held up by the lock to prime)
    mouth = SMALL_MOUTH if small else MOUTH if kind == "flint" else FLASK_UP

    # right hand: on the wrist, thumb to the cock (half-cock), then up the barrel to steady the gun on end, on the
    # rod to draw and ram it, back to the wrist for full cock
    R_IN = [-0.6, 0.75, 0.0]
    right = [
        (0.0, ("gun", rgrip), RIGHT_ARM_HIP[0], R_IN),
        (T(0.25), ("gun", hammer), [-0.3, 0.05, -1.0], R_IN),
        (T(0.4), ("gun", hammer), [-0.3, 0.05, -1.0], R_IN),
        (T(0.6), ("gun", rgrip), RIGHT_ARM_HIP[0], R_IN),
        (T(1.05), ("gun", rgrip), RIGHT_ARM_HIP[0], R_IN),
        (T(1.45), ("gun", (0.0, BORE - 1.0, s.muzzle * 0.55)), [-0.5, 0.15, -1.0], [-0.4, 0.0, 1.0]),
        (T(1.95), ("gun", (0.0, BORE - 1.0, s.muzzle * 0.55)), [-0.5, 0.15, -1.0], [-0.4, 0.0, 1.0]),
        (T(2.05), ("ramrod", rod_head), [-0.4, 0.5, -1.0], [-0.6, 0.0, 0.8]),
        (T(2.2), ("ramrod", rod_grip), [-0.3, 0.9, -0.6], [-0.6, 0.0, 0.8]),
        (T(2.35), ("ramrod", rod_grip), [-0.3, 0.9, -0.6], [-0.6, 0.0, 0.8]),
        (T(2.5), ("ramrod", rod_grip), [-0.3, 0.9, -0.6], [-0.6, 0.0, 0.8]),
        (T(2.6), ("ramrod", rod_grip), [-0.3, 0.9, -0.6], [-0.6, 0.0, 0.8]),
        (T(2.72), ("ramrod", rod_grip), [-0.2, 0.7, -0.8], [-0.6, 0.0, 0.8]),
        (T(2.82), ("ramrod", rod_grip), [-0.3, 0.9, -0.6], [-0.6, 0.0, 0.8]),
        (T(2.92), ("ramrod", rod_grip), [-0.2, 0.7, -0.8], [-0.6, 0.0, 0.8]),
        (T(3.05), ("ramrod", rod_grip), [-0.3, 0.9, -0.6], [-0.6, 0.0, 0.8]),
        (T(3.2), ("ramrod", rod_grip), [-0.3, 0.9, -0.6], [-0.6, 0.0, 0.8]),
        (T(3.4), ("ramrod", rod_head), [-0.4, 0.5, -1.0], [-0.6, 0.0, 0.8]),
        (T(3.75), ("gun", rgrip), RIGHT_ARM_HIP[0], R_IN),
        (T(3.85), ("gun", hammer), [-0.3, 0.05, -1.0], R_IN),
        (T(3.92), ("gun", rgrip), RIGHT_ARM_HIP[0], R_IN),
        (T(4.0), ("gun", rgrip), RIGHT_ARM_HIP[0], R_IN),
    ]
    # left hand: holds the gun under the forestock while it's cocked, takes a cartridge from the pouch, bites it,
    # primes the pan and shuts the frizzen, holds the gun on end and pours the charge down the muzzle, then steadies
    # the barrel through the ramming, and goes back under the forestock
    L_IN = LEFT_ARM_HIP[1]
    left = [
        (0.0, ("gun", lgrip), LEFT_ARM_HIP[0], L_IN),
        (T(0.35), ("gun", lgrip), LEFT_ARM_HIP[0], L_IN),
        (T(0.5), [0.1, -0.55, -0.5], [0.3, 0.6, -0.6], [0.0, 0.5, 0.8]),
        (T(0.62), mouth, [0.35, 0.5, -0.6], [0.0, 0.3, 1.0]),
        (T(0.75), mouth, [0.35, 0.5, -0.6], [0.0, 0.3, 1.0]),
        (T(0.9), ("gun", pan), [0.3, 0.3, -1.0], [0.0, 1.0, 0.3]),
        (T(1.0), ("gun", pan), [0.3, 0.3, -1.0], [0.0, 1.0, 0.3]),
        (T(1.08), ("gun", (pan[0], pan[1] + 1.0, pan[2] - 0.5)), [0.3, 0.3, -1.0], [0.0, 1.0, 0.3]),
        (T(1.45), ("gun", muzzle), [0.25, 0.25, -1.0], [-1.0, 0.2, 0.0]),
        (T(1.8), ("gun", muzzle), [0.25, 0.25, -1.0], [-1.0, 0.2, 0.0]),
        (T(1.95), ("gun", (0.0, BORE - 1.5, s.muzzle + 7.0)), [0.35, 0.1, -1.0], [-1.0, 0.0, 0.0]),
        (T(3.4), ("gun", (0.0, BORE - 1.5, s.muzzle + 7.0)), [0.35, 0.1, -1.0], [-1.0, 0.0, 0.0]),
        (T(3.75), ("gun", lgrip), LEFT_ARM_HIP[0], L_IN),
        (T(4.0), ("gun", lgrip), LEFT_ARM_HIP[0], L_IN),
    ]
    if pistol(s):
        right, left = pistol_reload_hands(s, T, rgrip, hammer, pan, muzzle, rod_head, rod_grip, mouth)
    elif kind == "touch":
        right, left = handgonne_reload_hands(s, T, rgrip, lgrip, pan, muzzle, rod_head, rod_grip, mouth)
    drill.right, drill.left = right, left
    # the cartridge rides in the left fist from the pouch to the muzzle, then is gone down the barrel
    cart = m.geo.bones["cartridge"].pivot
    rootm = bone_matrix(m.geo, m.pose(), "root", m.base)
    rp = m.geo.bones["root"].pivot
    cart_frames = []
    for t in drill.times:
        if T(0.5) <= t <= T(1.8):
            fist = drill.hand_at(left, t, pose_at(t))[0]
            # back into the root's frame (the root isn't moved by the reload), Bedrock units from the bone's pivot
            loc = tp.apply(parent_inverse(rootm), fist)
            bed = (rp[0] + loc[0] * 16.0, rp[1] - loc[1] * 16.0, rp[2] + loc[2] * 16.0)
            cart_frames.append((t, [bed[0] - cart[0], bed[1] - cart[1] + 0.5, bed[2] - cart[2]]))
    cart_pos = [(0.0, [0, 0, 0]), (T(0.45), [0, 0, 0])] + cart_frames + [(T(1.95), cart_frames[-1][1]), (T(1.96), [0, 0, 0])]
    cart_scale = [(0.0, [0, 0, 0]), (T(0.46), [0, 0, 0]), (T(0.47), [1, 1, 1]), (T(1.85), [1, 1, 1]), (T(1.95), [0.4, 0.4, 0.4]),
                  (T(1.96), [0, 0, 0])]
    hide = [0, 0, 0]
    bones = {
        **drill.bones(),
        **lock_reload_keys(kind, T),
        "pan_powder": {"position": keys([(0, [0, -0.5, 0]), (T(0.85), [0, -0.5, 0]), (T(0.98), [0, 0, 0])], False)},
        "cartridge": {"position": keys(cart_pos, False), "scale": keys(cart_scale, False)},
        "pan_spark": {"position": {"0": hide}}, "pan_flash": {"position": {"0": hide}}, "pan_smoke": {"position": {"0": hide}},
        "camera": {"rotation": keys([(0, [0, 0, 0]), (T(0.4), [-1.0, 0.6, 1.2]), (T(1.45), [-2.0, 0.4, 0.6]),
                                     (T(2.72), [-2.6, 0.2, 0.4]), (T(2.92), [-2.6, 0.2, 0.4]), (T(3.75), [-1.0, 0.6, 1.0]), (T(4.0), [0, 0, 0])])},
        "constraint": {"rotation": [0.2, 0.2, 0.1], "position": [0.1, 0.1, 0.2]},
    }
    sounds = {T(0.36): "half_cock", T(0.62): "cartridge", T(0.92): "prime", T(1.1): "frizzen", T(1.55): "pour",
              T(2.08): "rod_draw", T(2.72): "ram", T(2.92): "ram", T(3.1): "rod_draw", T(3.4): "rod_home",
              T(3.9): "cock"}
    if kind != "flint":
        # (a flask unstoppered, not a cartridge torn; the handgonne has no lock to set)
        sounds[T(0.62)] = "flask"
        if kind == "touch":
            for t in (T(0.36), T(1.1), T(3.9)):
                del sounds[t]
    return {"animation_length": r4(length), "loop": "hold_on_last_frame", "bones": bones,
            "sound_effects": {f"{t:.4g}": {"effect": f"{NS}:flintlock/{n}"} for t, n in sorted(sounds.items())}}


# a reload's share of its usual speed (TaczReloadPace has the same two): lying down with a long gun, and with a pistol in each
# hand, one put in the belt for it ({@code TWIN_LEAD} seconds) and taken out again
PRONE_PACE, TWIN_PACE, TWIN_LEAD, TWIN_TAIL = 0.42, 0.72, 0.5, 0.3
# the muzzle before your face, which way the gun then points, and its top, righted and tipped over (view space)
PRONE_MUZZLE, PRONE_BORE, PRONE_TOP, PRONE_UNDER = [0.06, -0.24, -0.85], [-0.24, 0.05, -1.0], [-0.55, 0.8, 0.1], [-0.35, -0.9, 0.0]


def reload_prone(rig, s, length):
    """Lying down (Andy, 2026-12-31: "the long gun must be hand over hand passed so you can reach the ramrod, tip it over and reload
    all while prone. taking the most time"), written for 8 s and scaled: the lock is primed where it is, the gun passed back along
    your side hand over hand till its muzzle is before your face, tipped over with the ramrod up, charged and rammed by feeding the
    rod down hand over hand too, then righted and passed out ahead again."""
    sc = length / 8.0

    def T(t):
        return r4(t * sc)

    kind = lock_kind(s)
    rgrip, lgrip = grip_points(s)
    zero = [0, 0, 0]
    tilt = solve_gun(rig.geo, rig.base, getattr(s, "pan_point", PAN), [0.14, -0.24, -0.85], TILT_BORE, TILT_TOP)
    mouth_end = (0.0, BORE, s.muzzle)
    bore = unit(PRONE_BORE)
    # how far ahead the muzzle is at the hip, and so how far the gun has to come back
    far = -point(rig.geo, rig.pose(), "gun", mouth_end, rig.base)[2] + PRONE_MUZZLE[2]

    def at(f, top):
        """The gun with {@code f} of the way still to come back."""
        return solve_gun(rig.geo, rig.base, mouth_end, [PRONE_MUZZLE[i] + bore[i] * far * f for i in range(3)], PRONE_BORE, top)

    level, one, two, near, over = at(1.0, PRONE_TOP), at(0.66, PRONE_TOP), at(0.33, PRONE_TOP), at(0.0, PRONE_TOP), at(0.0, PRONE_UNDER)
    gun = [(0.0, zero, zero), (T(0.45), *tilt), (T(1.5), *tilt), (T(1.75), *level), (T(2.2), *one), (T(2.35), *one), (T(2.75), *two),
           (T(2.9), *two), (T(3.3), *near), (T(3.4), *near), (T(3.7), *over), (T(6.35), *over), (T(6.6), *near), (T(6.7), *near),
           (T(7.05), *two), (T(7.15), *two), (T(7.5), *level), (T(7.85), zero, zero), (r4(length), zero, zero)]
    out_z, bore_dy, flip = -(s.rod_len + 1.0), BORE - s.rod_y, [0, 180, 0]
    deep = getattr(s, "ram_deep", s.rod_len - 2.0)
    # (turned end for end flat across the front of you, held by its middle: lying down there's no room to swing it upright)
    pivot = rig.geo.bones["ramrod"].pivot[2]
    across = [pivot - (s.rod_head + s.rod_len / 2.0), bore_dy / 2.0, s.muzzle - 9.0 - pivot]
    rod = [(0.0, zero, zero), (T(4.35), zero, zero), (T(4.55), zero, [0, 0, out_z * 0.5]), (T(4.62), zero, [0, 0, out_z * 0.5]),
           (T(4.78), zero, [0, 0, out_z]), (T(4.9), [0, 90, 0], across), (T(5.02), flip, [0, bore_dy, 0]), (T(5.18), flip, [0, bore_dy, deep * 0.5]),
           (T(5.26), flip, [0, bore_dy, deep * 0.5]), (T(5.4), flip, [0, bore_dy, deep]), (T(5.5), flip, [0, bore_dy, deep * 0.75]),
           (T(5.6), flip, [0, bore_dy, deep]), (T(5.72), flip, [0, bore_dy, deep * 0.5]), (T(5.78), flip, [0, bore_dy, deep * 0.5]),
           (T(5.9), flip, [0, bore_dy, 0]), (T(5.98), [0, 90, 0], across), (T(6.08), zero, [0, 0, out_z]), (T(6.3), zero, zero), (r4(length), zero, zero)]
    drill = Drill(rig, length, gun, rod)

    def barrel(z):
        return "gun", (0.0, BORE - 1.5, z)

    def on_rod(f):
        """A point of the rod, 0 its head and 1 its tail."""
        return "ramrod", (0.0, s.rod_y, s.rod_head + s.rod_len * f)

    hold, steady = lgrip[2], s.muzzle + 3.5
    half = (hold + steady) / 2.0
    cradle = ("gun", (1.0, BORE + 1.25, s.muzzle + 9.0))
    pan = (PAN[0] - 0.5, PAN[1] + 0.25, PAN[2]) if kind != "touch" else (0.0, TOUCH_HOLE[1] + 0.75, TOUCH_HOLE[2])
    hammer = getattr(s, "cock_point", (TUMBLER[0] - 0.25, TUMBLER[1] + 2.0, TUMBLER[2] + 0.5)) if kind != "touch" else rgrip
    mouth = MOUTH if kind == "flint" else FLASK_UP
    muzzle = (0.0, BORE, s.muzzle - 0.5)
    r_arm, r_in = RIGHT_ARM_HIP[0], [-0.6, 0.75, 0.0]
    l_arm, l_in = LEFT_ARM_HIP
    # (from your shoulders down by the ground up to the gun: the arms' ends stay below the view)
    pull_r, pull_l = [-0.35, 0.75, -0.75], [0.45, 0.75, -0.75]
    rod_arm, rod_in = [-0.15, 1.0, -0.35], [-0.6, 0.0, 0.8]
    drill.right = [
        (0.0, ("gun", rgrip), r_arm, r_in), (T(0.35), ("gun", hammer), [-0.3, 0.05, -1.0], r_in),
        (T(0.5), ("gun", hammer), [-0.3, 0.05, -1.0], r_in), (T(0.7), ("gun", rgrip), r_arm, r_in), (T(1.75), ("gun", rgrip), r_arm, r_in),
        # passed back: the right reaches past the left as the left pulls, pulls in its turn, and keeps hold as it comes near
        (T(2.0), [0.3, -0.3, -0.6], pull_r, r_in), (T(2.2), barrel(half), pull_r, r_in), (T(2.9), barrel(half), pull_r, r_in),
        (T(3.1), barrel((half + steady) / 2.0), pull_r, r_in), (T(4.2), barrel((half + steady) / 2.0), pull_r, r_in),
        (T(4.35), on_rod(0.0), rod_arm, rod_in), (T(4.55), on_rod(0.1), rod_arm, rod_in), (T(4.62), on_rod(0.55), rod_arm, rod_in),
        (T(4.78), on_rod(0.6), rod_arm, rod_in), (T(4.9), on_rod(0.5), rod_arm, rod_in), (T(5.02), on_rod(0.45), rod_arm, rod_in), (T(5.18), on_rod(0.6), rod_arm, rod_in),
        (T(5.26), on_rod(0.94), rod_arm, rod_in), (T(5.5), on_rod(0.94), rod_arm, rod_in), (T(5.72), on_rod(0.94), rod_arm, rod_in),
        (T(5.78), on_rod(0.6), rod_arm, rod_in), (T(5.9), on_rod(0.45), rod_arm, rod_in), (T(5.98), on_rod(0.5), rod_arm, rod_in), (T(6.08), on_rod(0.6), rod_arm, rod_in),
        (T(6.3), on_rod(0.0), rod_arm, rod_in), (T(6.55), barrel(half), pull_r, r_in), (T(7.05), barrel(half), pull_r, r_in),
        (T(7.3), ("gun", rgrip), r_arm, r_in), (T(7.55), ("gun", rgrip), r_arm, r_in), (T(7.65), ("gun", hammer), [-0.3, 0.05, -1.0], r_in),
        (T(7.75), ("gun", hammer), [-0.3, 0.05, -1.0], r_in), (T(7.9), ("gun", rgrip), r_arm, r_in), (r4(length), ("gun", rgrip), r_arm, r_in)]
    pouch, thumb = [0.1, -0.55, -0.5], [0.3, 0.3, -1.0]
    drill.left = [
        (0.0, ("gun", lgrip), l_arm, l_in), (T(0.5), ("gun", lgrip), l_arm, l_in), (T(0.7), pouch, [0.3, 0.6, -0.6], [0.0, 0.5, 0.8]),
        (T(0.85), mouth, [0.35, 0.5, -0.6], [0.0, 0.3, 1.0]), (T(1.0), mouth, [0.35, 0.5, -0.6], [0.0, 0.3, 1.0]),
        (T(1.15), ("gun", pan), thumb, [0.0, 1.0, 0.3]), (T(1.35), ("gun", pan), thumb, [0.0, 1.0, 0.3]),
        (T(1.45), ("gun", (pan[0], pan[1] + 1.0, pan[2] - 0.5)), thumb, [0.0, 1.0, 0.3]), (T(1.75), barrel(hold), pull_l, l_in),
        (T(2.35), barrel(hold), pull_l, l_in), (T(2.55), barrel(steady), pull_l, l_in), (T(2.9), barrel(steady), pull_l, l_in),
        (T(3.4), barrel(steady), pull_l, l_in), (T(3.6), pouch, [0.3, 0.6, -0.6], [0.0, 0.5, 0.8]),
        (T(3.85), ("gun", muzzle), [0.35, 0.6, -0.7], [-1.0, 0.2, 0.0]), (T(4.15), ("gun", muzzle), [0.35, 0.6, -0.7], [-1.0, 0.2, 0.0]),
        # (steadied from below while the ramrod, now on top, is worked: clear of the muzzle)
        (T(4.35), cradle, pull_l, l_in), (T(6.3), cradle, pull_l, l_in), (T(6.7), barrel(steady), pull_l, l_in), (T(7.05), barrel(steady), pull_l, l_in),
        (T(7.15), barrel(hold), pull_l, l_in), (T(7.5), barrel(hold), pull_l, l_in), (T(7.85), ("gun", lgrip), l_arm, l_in),
        (r4(length), ("gun", lgrip), l_arm, l_in)]
    # the cartridge: in the fist to prime, held in the teeth while the gun's passed back, and in the fist again to load
    cart, rootm, rp = rig.geo.bones["cartridge"].pivot, bone_matrix(rig.geo, rig.pose(), "root", rig.base), rig.geo.bones["root"].pivot
    frames = []
    for t in drill.times:
        if T(0.7) <= t <= T(4.15):
            loc = tp.apply(parent_inverse(rootm), drill.hand_at(drill.left, t, drill.pose(t))[0])
            frames.append((t, [rp[0] + loc[0] * 16.0 - cart[0], rp[1] - loc[1] * 16.0 - cart[1] + 0.5, rp[2] + loc[2] * 16.0 - cart[2]]))
    gone = [0, 0, 0]
    cart_scale = [(0.0, gone), (T(0.69), gone), (T(0.7), [1, 1, 1]), (T(1.45), [1, 1, 1]), (T(1.5), gone), (T(3.59), gone),
                  (T(3.6), [1, 1, 1]), (T(4.05), [1, 1, 1]), (T(4.15), gone)]
    # the lock's keys are written on the standing drill's times
    lock = [(0.0, 0.0), (0.3, 0.4), (0.38, 0.5), (0.85, 1.15), (0.98, 1.35), (1.02, 1.38), (1.1, 1.46), (3.82, 7.67), (3.9, 7.75), (4.0, 8.0)]

    def lock_time(t):
        i = next(i for i in range(len(lock) - 1) if t <= lock[i + 1][0])
        (a, x), (b, y) = lock[i], lock[i + 1]
        return T(x + (y - x) * (t - a) / (b - a))

    hide = [0, 0, 0]
    sounds = {T(0.48): "half_cock", T(0.85): "cartridge" if kind == "flint" else "flask", T(1.2): "prime", T(1.46): "frizzen",
              T(2.2): "rod_home", T(2.75): "rod_home", T(3.3): "rod_home", T(3.9): "pour", T(4.4): "rod_draw", T(5.4): "ram", T(5.6): "ram",
              T(5.95): "rod_draw", T(6.3): "rod_home", T(7.05): "rod_home", T(7.75): "cock"}
    if kind == "touch":
        for t in (T(0.48), T(1.46), T(7.75)):
            del sounds[t]
    return {"animation_length": r4(length), "loop": "hold_on_last_frame", "bones": {
        **drill.bones(),
        **lock_reload_keys(kind, lock_time),
        "pan_powder": {"position": keys([(0, [0, -0.5, 0]), (T(1.15), [0, -0.5, 0]), (T(1.35), [0, 0, 0])], False)},
        "cartridge": {"position": keys([(0.0, gone)] + frames + [(T(4.2), gone)], False), "scale": keys(cart_scale, False)},
        "pan_spark": {"position": {"0": hide}}, "pan_flash": {"position": {"0": hide}}, "pan_smoke": {"position": {"0": hide}},
        "camera": {"rotation": keys([(0, [0, 0, 0]), (T(0.5), [-1.0, 0.6, 1.2]), (T(2.0), [0.5, -0.8, -0.8]), (T(2.6), [-0.6, 0.6, 0.8]),
                                     (T(3.2), [0.4, -0.6, -0.6]), (T(3.9), [-1.6, 0.3, 0.8]), (T(5.4), [-2.0, 0.2, 0.5]), (T(6.4), [-1.0, 0.4, 0.6]),
                                     (T(7.0), [0.4, -0.5, -0.6]), (T(8.0), [0, 0, 0])])},
        "constraint": {"rotation": [0.2, 0.2, 0.1], "position": [0.1, 0.1, 0.2]},
    }, "sound_effects": {f"{t:.4g}": {"effect": f"{NS}:flintlock/{n}"} for t, n in sorted(sounds.items())}}


FLASK_UP = [0.12, -0.3, -0.55]  # the powder flask held up by the lock, low before you, to prime the pan


def lock_reload_keys(kind, T):
    """The lock through the drill: a flintlock's cock down from the shot, back to half-cock, then full cock at the end,
    its frizzen open until the pan is primed; a matchlock's serpentine lifted back to trim the match and set down again,
    its pan's cover open until the priming is in; nothing on the handgonne (the linstock stays in the right fist)."""
    if kind == "flint":
        return {"hammer": {"rotation": keys([(0, [COCK_FALL, 0, 0]), (T(0.3), [COCK_FALL, 0, 0]), (T(0.38), [COCK_FALL - HALF_COCK, 0, 0]),
                                             (T(3.82), [COCK_FALL - HALF_COCK, 0, 0]), (T(3.9), [0, 0, 0])], False)},
                "frizzen": {"rotation": keys([(0, [FRIZZEN_OPEN, 0, 0]), (T(1.02), [FRIZZEN_OPEN, 0, 0]), (T(1.1), [0, 0, 0])], False)}}
    if kind == "match":
        return {"hammer": {"rotation": keys([(0, [0, 0, 0]), (T(0.3), [0, 0, 0]), (T(0.38), [-SERP_LIFT, 0, 0]),
                                             (T(3.82), [-SERP_LIFT, 0, 0]), (T(3.9), [0, 0, 0])], False)},
                "frizzen": {"rotation": keys([(0, [COVER_OPEN, 0, 0]), (T(1.02), [COVER_OPEN, 0, 0]), (T(1.1), [0, 0, 0])], False)}}
    return {"hammer": {"rotation": [0, 0, 0]}}


def handgonne_reload_hands(s, T, rgrip, lgrip, touch, muzzle, rod_head, rod_grip, flask):
    """The handgonne's drill: the right fist keeps the pole and the linstock throughout (the gun goes where the drill
    puts it); the left hand leaves the barrel for the flask, sprinkles priming on the touch-hole, pours the charge down
    the muzzle, draws the rod from its straps and rams twice, stows it, and goes back under the barrel."""
    arm, r_in = RIGHT_ARM_HIP[0], [-0.6, 0.75, 0.0]
    right = [(0.0, ("gun", rgrip), arm, r_in), (T(4.0), ("gun", rgrip), arm, r_in)]
    l_arm, l_in = LEFT_ARM_HIP
    rod, rod_in = [0.3, 0.9, -0.6], [0.6, 0.0, 0.8]
    ram, ram_in = [0.2, 0.7, -0.8], [0.6, 0.0, 0.8]
    left = [
        (0.0, ("gun", lgrip), l_arm, l_in),
        (T(0.35), ("gun", lgrip), l_arm, l_in),
        (T(0.5), [0.1, -0.55, -0.5], [0.3, 0.6, -0.6], [0.0, 0.5, 0.8]),
        (T(0.68), flask, [0.35, 0.5, -0.6], [0.0, 0.3, 1.0]),
        (T(0.9), ("gun", touch), [0.3, 0.3, -1.0], [0.0, 1.0, 0.3]),
        (T(1.05), ("gun", touch), [0.3, 0.3, -1.0], [0.0, 1.0, 0.3]),
        (T(1.45), ("gun", muzzle), [0.25, 0.25, -1.0], [-1.0, 0.2, 0.0]),
        (T(1.8), ("gun", muzzle), [0.25, 0.25, -1.0], [-1.0, 0.2, 0.0]),
        (T(2.05), ("ramrod", rod_head), [0.4, 0.5, -1.0], rod_in),
        (T(2.2), ("ramrod", rod_grip), rod, rod_in),
        (T(2.6), ("ramrod", rod_grip), rod, rod_in),
        (T(2.72), ("ramrod", rod_grip), ram, ram_in),
        (T(2.82), ("ramrod", rod_grip), rod, rod_in),
        (T(2.92), ("ramrod", rod_grip), ram, ram_in),
        (T(3.05), ("ramrod", rod_grip), rod, rod_in),
        (T(3.2), ("ramrod", rod_grip), rod, rod_in),
        (T(3.4), ("ramrod", rod_head), [0.4, 0.5, -1.0], rod_in),
        (T(3.75), ("gun", lgrip), l_arm, l_in),
        (T(4.0), ("gun", lgrip), l_arm, l_in),
    ]
    return right, left


def pistol_reload_hands(s, T, rgrip, hammer, pan, muzzle, rod_head, rod_grip, mouth):
    """The pistol's drill: the right fist keeps the grip throughout (the gun goes where the drill puts it); the left hand
    comes up from the side to half-cock, takes the cartridge from the pouch, bites it, primes the pan and shuts the
    frizzen, pours the charge down the muzzle, draws the rod and rams twice, stows it, full-cocks and drops away."""
    arm, r_in = PISTOL_RIGHT
    right = [(0.0, ("gun", rgrip), arm, r_in), (T(4.0), ("gun", rgrip), arm, r_in)]
    rest, rest_arm, rest_in = LEFT_REST
    thumb, thumb_in = [0.7, 0.5, -0.8], [0.0, 1.0, 0.3]
    rod, rod_in = [0.5, 1.0, -0.4], [0.6, 0.0, 0.8]
    ram, ram_in = [0.5, 0.9, -0.5], [0.6, 0.0, 0.8]
    left = [
        (0.0, rest, rest_arm, rest_in),
        (T(0.12), rest, rest_arm, rest_in),
        (T(0.28), ("gun", hammer), thumb, thumb_in),
        (T(0.4), ("gun", hammer), thumb, thumb_in),
        (T(0.5), [0.1, -0.55, -0.5], [0.3, 0.6, -0.6], [0.0, 0.5, 0.8]),
        (T(0.62), mouth, [0.6, 0.6, -0.6], [0.0, 0.3, 1.0]),
        (T(0.75), mouth, [0.6, 0.6, -0.6], [0.0, 0.3, 1.0]),
        (T(0.9), ("gun", pan), [0.75, 0.5, -0.7], [0.0, 1.0, 0.3]),
        (T(1.0), ("gun", pan), [0.75, 0.5, -0.7], [0.0, 1.0, 0.3]),
        (T(1.08), ("gun", (pan[0], pan[1] + 1.0, pan[2] - 0.5)), [0.75, 0.5, -0.7], [0.0, 1.0, 0.3]),
        (T(1.45), ("gun", muzzle), [0.75, 0.5, -0.6], [-1.0, 0.2, 0.0]),
        (T(1.8), ("gun", muzzle), [0.75, 0.5, -0.6], [-1.0, 0.2, 0.0]),
        (T(2.05), ("ramrod", rod_head), [0.75, 0.55, -0.7], rod_in),
        (T(2.2), ("ramrod", rod_grip), rod, rod_in),
        (T(2.6), ("ramrod", rod_grip), rod, rod_in),
        (T(2.72), ("ramrod", rod_grip), ram, ram_in),
        (T(2.82), ("ramrod", rod_grip), rod, rod_in),
        (T(2.92), ("ramrod", rod_grip), ram, ram_in),
        (T(3.05), ("ramrod", rod_grip), rod, rod_in),
        (T(3.2), ("ramrod", rod_grip), rod, rod_in),
        (T(3.4), ("ramrod", rod_head), [0.75, 0.55, -0.7], rod_in),
        (T(3.78), ("gun", hammer), thumb, thumb_in),
        (T(3.9), ("gun", hammer), thumb, thumb_in),
        (T(4.0), rest, rest_arm, rest_in),
    ]
    return right, left


def inspect(rig, s, empty):
    """The lock turned up to you: the cock tried with the thumb (it won't move spent), the frizzen tapped, back down."""
    base = idle_bones(rig, s, empty)
    zero = [0, 0, 0]
    # the lock rolled up to you at the lower right, then a turn to sight along the barrel, and back to the hip
    kind = lock_kind(s)
    at = getattr(s, "pan_point", PAN)
    lock_r, lock_p = solve_gun(rig.geo, rig.base, at, [0.1, -0.16, -0.5], [-0.45, 0.2, -1.0], [-0.75, 0.6, 0.3])
    look_r, look_p = solve_gun(rig.geo, rig.base, at, [0.08, -0.15, -0.48], [-0.5, 0.25, -1.0], [-0.6, 0.75, 0.25])
    side_r, side_p = solve_gun(rig.geo, rig.base, at, [0.0, -0.2, -0.55], [-0.15, 0.05, -1.0], [0.3, 1.0, 0.0])
    drill = Drill(rig, 2.6, [(0.0, zero, zero), (0.45, lock_r, lock_p), (1.6, look_r, look_p), (2.1, side_r, side_p),
                             (2.6, zero, zero)])
    rgrip, lgrip = grip_points(s)
    cock = getattr(s, "cock_point", (TUMBLER[0] - 0.25, TUMBLER[1] + 2.0, TUMBLER[2] + 0.5))
    r_in, l_in = [-0.6, 0.75, 0.0], LEFT_ARM_HIP[1]
    # the right thumb goes up to try the cock, then back to the wrist; the left hand stays under the forestock
    drill.right = [(0.0, ("gun", rgrip), RIGHT_ARM_HIP[0], r_in), (0.8, ("gun", rgrip), RIGHT_ARM_HIP[0], r_in),
                   (0.95, ("gun", cock), [-0.3, 0.05, -1.0], r_in), (1.15, ("gun", cock), [-0.3, 0.05, -1.0], r_in),
                   (1.35, ("gun", rgrip), RIGHT_ARM_HIP[0], r_in), (2.6, ("gun", rgrip), RIGHT_ARM_HIP[0], r_in)]
    drill.left = [(0.0, ("gun", lgrip), LEFT_ARM_HIP[0], l_in), (2.6, ("gun", lgrip), LEFT_ARM_HIP[0], l_in)] if lgrip else []
    if kind == "touch":
        # (the handgonne: the fist keeps the pole and the linstock; the match blown on, the touch-hole looked at)
        drill.right = [(0.0, ("gun", rgrip), RIGHT_ARM_HIP[0], r_in), (2.6, ("gun", rgrip), RIGHT_ARM_HIP[0], r_in)]
    if pistol(s):
        # the pistol: the right fist keeps the grip, the left thumb comes up from the side to try the cock
        arm, p_in = PISTOL_RIGHT
        rest, rest_arm, rest_in = LEFT_REST
        thumb, thumb_in = [0.15, 0.35, -1.0], [0.0, 1.0, 0.3]
        drill.right = [(0.0, ("gun", rgrip), arm, p_in), (2.6, ("gun", rgrip), arm, p_in)]
        drill.left = [(0.0, rest, rest_arm, rest_in), (0.75, rest, rest_arm, rest_in), (0.95, ("gun", cock), thumb, thumb_in),
                      (1.15, ("gun", cock), thumb, thumb_in), (1.4, rest, rest_arm, rest_in), (2.6, rest, rest_arm, rest_in)]
    hammer = [COCK_FALL, 0, 0] if empty and kind == "flint" else [0, 0, 0]
    frizzen = [FRIZZEN_OPEN if kind == "flint" else COVER_OPEN, 0, 0] if empty and kind != "touch" else [0, 0, 0]
    # (the serpentine and the linstock are tried the other way: lifted, not pressed)
    tried = [hammer[0] - 4 if kind == "flint" else -4, 0, 0]
    return {"animation_length": 2.6, "loop": "hold_on_last_frame", "bones": {
        **drill.bones(),
        "hammer": {"rotation": keys([(0, hammer), (1.0, hammer), (1.06, tried), (1.14, hammer)], False)},
        "frizzen": {"rotation": keys([(0, frizzen), (1.35, frizzen), (1.42, [frizzen[0] + 3, 0, 0]), (1.5, frizzen)], False)},
        "pan_powder": base["pan_powder"], "constraint": base["constraint"],
        **({"cartridge": {"scale": [0, 0, 0]}} if pistol(s) else {}),
    }, "sound_effects": {"0": {"effect": f"{NS}:flintlock/draw"}, "1.0": {"effect": f"{NS}:flintlock/frizzen"},
                         "2.2": {"effect": f"{NS}:flintlock/draw"}}}


def turned(v, axis, deg):
    """View-space vector v turned deg about axis (Rodrigues)."""
    k = unit(axis)
    a = math.radians(deg)
    c, sn = math.cos(a), math.sin(a)
    kv = cross(k, v)
    kd = dot(k, v)
    return [v[i] * c + kv[i] * sn + k[i] * kd * (1 - c) for i in range(3)]


def melee_clips(rig, s, blade):
    """The long gun's blows, for TaCZ's melee key and for the bayonet's string in combat mode (armory/BayonetString):
    melee_stock, the butt-stroke (the gun swung round flat so its butt comes across at the foe's head); and with a
    {@code blade}, melee_push, the thrust (drawn back an inch, then driven forward from the hip at full reach), and
    melee_bayonet_1 to 3, the run-through (a deeper lunge with a twist of the blade, held, then torn back out). Each is
    keyed by where the wrist goes and which way the bore and the top of the gun point, all from the held pose; the hands
    are solved onto the gun at every sample, as in the drill."""
    pose0 = rig.pose()
    rgrip, lgrip = grip_points(s)

    def view(p):
        return point(rig.geo, pose0, "gun", p, rig.base)

    wrist = view(rgrip)
    breech, muzzle, top = view((0.0, BORE, 2.0)), view((0.0, BORE, s.muzzle)), view((0.0, BORE + 2.0, 2.0))
    bore0 = unit([muzzle[i] - breech[i] for i in range(3)])
    top0 = unit([top[i] - breech[i] for i in range(3)])
    zero = [0, 0, 0]

    def at(move, pitch=0.0, yaw=0.0, roll=0.0):
        """The gun with its wrist moved {@code move} (view space, metres), pitched (muzzle up +), yawed (muzzle left +)
        and rolled (top to the right +) from the held pose."""
        b, t = bore0, top0
        if roll:
            b, t = turned(b, bore0, -roll), turned(t, bore0, -roll)
        if pitch:
            side = cross(b, [0.0, 1.0, 0.0])
            b, t = turned(b, side, pitch), turned(t, side, pitch)
        if yaw:
            b, t = turned(b, [0.0, 1.0, 0.0], yaw), turned(t, [0.0, 1.0, 0.0], yaw)
        return solve_gun(rig.geo, rig.base, rgrip, [wrist[i] + move[i] for i in range(3)], b, t)

    def clip(length, frames, camera, sound=None):
        keys_ = [(t, *(at(*f) if f else (zero, zero))) for t, f in frames]
        drill = Drill(rig, length, keys_)
        drill.right = [(0.0, ("gun", rgrip), RIGHT_ARM_HIP[0], [-0.6, 0.75, 0.0]), (length, ("gun", rgrip), RIGHT_ARM_HIP[0], [-0.6, 0.75, 0.0])]
        drill.left = [(0.0, ("gun", lgrip), *LEFT_ARM_HIP), (length, ("gun", lgrip), *LEFT_ARM_HIP)]
        out = {"animation_length": r4(length), "loop": "hold_on_last_frame", "bones": {
            **drill.bones(), "camera": {"rotation": keys(camera)}, "cartridge": {"scale": [0, 0, 0]}}}
        return out

    clips = {
        # the butt-stroke: the muzzle swung away to the left and down, the butt brought round and up across the body
        "melee_stock": clip(0.6, [(0.0, None), (0.1, ([0.06, -0.02, 0.06], -10.0, -18.0, 8.0)),
                                  (0.22, ([-0.12, 0.1, -0.22], -25.0, 115.0, -30.0)), (0.32, ([-0.14, 0.1, -0.24], -25.0, 120.0, -30.0)),
                                  (0.6, None)],
                            [(0, zero), (0.12, [0.6, -1.5, 0.8]), (0.24, [-1.2, 2.5, -1.5]), (0.6, zero)]),
    }
    if blade:
        clips["melee_push"] = clip(0.5, [(0.0, None), (0.08, ([0.0, -0.02, 0.09], -3.0, 0.0, 0.0)),
                                         (0.16, ([-0.02, 0.04, -0.5], 3.0, 2.0, 0.0)), (0.24, ([-0.02, 0.04, -0.48], 3.0, 2.0, 0.0)),
                                         (0.5, None)],
                                   [(0, zero), (0.08, [0.4, 0, 0]), (0.17, [-1.0, 0, 0]), (0.5, zero)])
        lunge = clip(0.75, [(0.0, None), (0.1, ([0.05, -0.04, 0.15], -5.0, -4.0, 10.0)),
                            (0.2, ([-0.03, 0.0, -0.75], 1.0, 3.0, -12.0)), (0.34, ([-0.03, 0.0, -0.72], 1.0, 3.0, -12.0)),
                            (0.42, ([-0.03, -0.01, -0.68], 0.0, 3.0, 28.0)), (0.56, ([0.0, 0.0, -0.08], -2.0, 0.0, 4.0)),
                            (0.75, None)],
                     [(0, zero), (0.1, [0.6, -0.4, 0.5]), (0.21, [-1.6, 0.8, -1.0]), (0.42, [-0.8, 0.3, 1.5]), (0.75, zero)])
        for n in (1, 2, 3):
            clips[f"melee_bayonet_{n}"] = lunge
    return clips


# The pistol's holster, as seen from the eye: low across the body on the left (the chest strap and the sash both lie
# there, out of sight below the view), the muzzle down, the grip forward to the drawing hand.
HOLSTER_GRIP, HOLSTER_BORE, HOLSTER_TOP = [-0.2, -0.95, -0.3], [0.15, -1.0, 0.35], [-1.0, -0.1, 0.0]
HOLSTER_ARM, HOLSTER_IN = [-0.75, -0.55, -0.3], [0.0, 1.0, 0.0]


def holster(rig, s, length, drawing):
    """The pistol drawn across the body from the holster up to the hold ({@code drawing}), or put back: the gun moves
    and the right fist goes with it on the grip, the left stays down out of sight."""
    rgrip, _ = grip_points(s)
    zero = [0, 0, 0]
    h_rot, h_pos = solve_gun(rig.geo, rig.base, rgrip, HOLSTER_GRIP, HOLSTER_BORE, HOLSTER_TOP)
    # halfway: the gun turned muzzle forward but still low, so it sweeps up rather than flipping in the air
    m_rot, m_pos = solve_gun(rig.geo, rig.base, rgrip, [-0.05, -0.55, -0.6], [-0.1, -0.2, -1.0], [-0.3, 1.0, 0.0])
    keys_ = [(0.0, h_rot, h_pos), (r4(length * 0.45), m_rot, m_pos), (r4(length), zero, zero)]
    arm, r_in = PISTOL_RIGHT
    hand = [(0.0, ("gun", rgrip), HOLSTER_ARM, HOLSTER_IN), (r4(length * 0.45), ("gun", rgrip), [-0.45, -0.1, -1.0], r_in),
            (r4(length), ("gun", rgrip), arm, r_in)]
    if not drawing:
        keys_ = [(r4(length - t), r, p) for t, r, p in reversed(keys_)]
        hand = [(r4(length - t), w, a, n) for t, w, a, n in reversed(hand)]
    drill = Drill(rig, length, keys_, right=hand)
    rest, rest_arm, rest_in = LEFT_REST
    drill.left = [(0.0, rest, rest_arm, rest_in), (r4(length), rest, rest_arm, rest_in)]
    # (its sound is the display's draw / put_away, which TaCZ plays itself; the cartridge, on the root, stays hidden
    # while the gun moves away from where it's buried)
    return {"animation_length": r4(length), "loop": "hold_on_last_frame",
            "bones": {**drill.bones(), "cartridge": {"scale": [0, 0, 0]}}}


# ---- the cyclebow (Jaymo's Powers' armory/Cyclebow) ------------------------------------------------------------------
# Andy, 2026-12-18: "move only the repeaters" to TaCZ. The one-handed repeating crossbow: the pistol's raked grip and
# lock section, a walnut tiller forward to the prod, a revolving drum of three chambers over the rail (its bottom
# chamber's bolt lies on the rail before the nut, the other two show their heads at the drum's face), a short prod of horn
# with brass tips and its string (drawn back to the nut while it's spanned, straight between the tips when it's slack),
# and the spanning lever down the right side. TaCZ's round is a puff (damage 0); the bolt is Jaymo's Powers' own,
# loosed on TaCZ's shot (armory/TaczCyclebow).
DRUM_AXIS = (0.0, 11.75, -6.5)
NUT_Z = -3.5
PROD_Z = -16.5
TIP_X = 9.25
LEVER_PIVOT = (-1.375, 9.25, 3.0)
# the string half from a tip to the middle: slack it lies straight across (TIP_X long); spanned it's turned back to the
# nut and stretched (STRING_SPAN degrees about y, STRING_STRETCH times as long)
LIMB_BEND = 9.0  # degrees each limb is drawn back while spanned


def string_span(s):
    """Degrees a string half turns back from straight across to reach the nut, and how many times as long it gets."""
    return math.degrees(math.atan2(s.nut_z - s.prod_z, s.tip_x)), math.hypot(s.nut_z - s.prod_z, s.tip_x) / s.tip_x
CHAMBER_R = 1.5


def cyclebow_model():
    s = Spec(muzzle=PROD_Z - 0.5, fore_end=PROD_Z, butt_end=8.0, butt_low=2.0, bands=(), rod_tail=-3.0, pistol=True,
             cyclebow=True, idle_view=(5.0, 15.5, 25.0), iron_view=(0, 14.375, 15.0), tip_x=TIP_X, prod_z=PROD_Z,
             nut_z=NUT_Z, lever_pivot=LEVER_PIVOT, lever_front=-9.0, drum=True, load_point=(0.0, DRUM_AXIS[1] - CHAMBER_R, -9.5),
             hand3p=rot_x((0.0, 5.5, 6.25), GRIP_PIVOT, GRIP_RAKE), ground=(0, 5.5, -5.0), fixed_z=-5.0)
    m = Model("jaymos_cyclebow")
    frame(m, s)
    # the stock: the lock section, the grip raked back below it (the pistol's), and the tiller forward to the prod
    m.box("stock", -1.125, 7.25, -2.0, 1.125, 10.25, 5.0, "walnut")
    m.box("stock", -1.0, 2.0, 5.0, 1.0, 9.5, 7.75, "walnut", rot=(GRIP_RAKE, 0, 0), pivot=GRIP_PIVOT,
          faces={"down": "walnut_dark"})
    m.box("stock", -0.875, 8.0, PROD_Z + 0.75, 0.875, 9.75, -2.0, "walnut", faces={"north": "walnut_dark"})
    # the rail the bolt lies in, the nut that holds the string, and the drum's bracket on the tiller
    m.box("barrel", -0.375, 9.75, PROD_Z + 0.75, 0.375, 10.0, NUT_Z, "gunmetal_dark")
    m.box("barrel", -0.625, 9.75, NUT_Z, 0.625, 10.875, NUT_Z + 1.0, "gunmetal")
    m.box("barrel", -1.25, 9.25, -9.5, -1.0, 12.25, -3.5, "gunmetal")
    m.box("barrel", 1.0, 9.25, -9.5, 1.25, 12.25, -3.5, "gunmetal")
    # the rear sight on the drum's bracket and the front post on the prod
    m.box("barrel", -0.375, 13.75, -3.75, 0.375, 14.25, -3.25, "gunmetal_dark")
    m.box("barrel", -0.125, 10.625, PROD_Z - 0.375, 0.125, 14.375, PROD_Z + 0.125, "brass", INF)
    # furniture: the brass butt cap, the trigger guard and trigger, the side plate on the left
    m.box("furniture", -1.125, 1.5, 4.875, 1.125, 2.25, 7.875, "brass", INF, rot=(GRIP_RAKE, 0, 0), pivot=GRIP_PIVOT)
    m.box("furniture", -0.25, 5.75, 1.0, 0.25, 6.125, 4.75, "brass", INF)
    m.box("furniture", -0.25, 6.125, 1.0, 0.25, 7.25, 1.375, "brass", INF)
    m.box("furniture", -0.25, 6.125, 4.375, 0.25, 7.25, 4.75, "brass", INF)
    m.box("furniture", -0.125, 6.375, 2.5, 0.125, 7.25, 2.875, "gunmetal_dark")
    m.box("furniture", 1.125, 8.25, -1.0, 1.25, 9.5, 4.0, "brass", INF)
    # the drum: an iron barrel of three chambers turning about the bore's line, brass bands at each end
    ax, ay, az = DRUM_AXIS
    m.bone("drum", "gun", DRUM_AXIS)
    m.box("drum", -1.5, ay - 1.5, -9.0, 1.5, ay + 1.5, -4.0, "gunmetal_dark")
    m.box("drum", -1.875, ay - 0.875, -8.75, 1.875, ay + 0.875, -4.25, "gunmetal_dark")
    m.box("drum", -0.875, ay - 1.875, -8.75, 0.875, ay + 1.875, -4.25, "gunmetal_dark")
    for z in (-9.25, -4.0):
        m.box("drum", -1.625, ay - 1.625, z, 1.625, ay + 1.625, z + 0.25, "brass", INF)
    # the two chambers above the bottom one: their bolts' heads and shafts showing at the drum's face
    for i, deg in ((2, 120.0), (3, 240.0)):
        cx = round(-CHAMBER_R * math.sin(math.radians(deg)) * 8) / 8
        cy = round((ay - CHAMBER_R * math.cos(math.radians(deg))) * 8) / 8
        name = f"chamber_{i}"
        m.bone(name, "drum", (cx, cy, -9.5))
        m.box(name, cx - 0.1875, cy - 0.1875, -10.25, cx + 0.1875, cy + 0.1875, -9.25, "walnut_dark", grid=False)
        m.box(name, cx - 0.3125, cy - 0.3125, -11.0, cx + 0.3125, cy + 0.3125, -10.25, "gunmetal", grid=False)
    # the bolt on the rail, in the bottom chamber, its fletching at the nut
    m.bone("rail_bolt", "gun", (0.0, 10.1875, NUT_Z))
    m.box("rail_bolt", -0.1875, 10.0, PROD_Z + 2.0, 0.1875, 10.375, NUT_Z, "walnut_dark", grid=False)
    m.box("rail_bolt", -0.3125, 9.9375, PROD_Z + 1.0, 0.3125, 10.4375, PROD_Z + 2.0, "gunmetal", grid=False)
    m.box("rail_bolt", -0.5, 10.125, NUT_Z - 2.0, 0.5, 10.25, NUT_Z - 0.25, "paper")
    m.box("rail_bolt", -0.0625, 10.375, NUT_Z - 2.0, 0.0625, 10.875, NUT_Z - 0.25, "paper", grid=False)
    # the prod across the front, its horn limbs out to brass tips, and the string's two halves from the tips
    m.bone("prod", "gun", (0.0, 9.875, PROD_Z))
    m.box("prod", -1.5, 9.25, PROD_Z - 0.75, 1.5, 10.5, PROD_Z + 0.5, "gunmetal")
    for side, sx in (("r", -1.0), ("l", 1.0)):
        limb = f"limb_{side}"
        m.bone(limb, "prod", (sx * 1.5, 9.875, PROD_Z))
        lo, hi = sorted((sx * 1.5, sx * (TIP_X - 0.25)))
        m.box(limb, lo, 9.5, PROD_Z - 0.375, hi, 10.25, PROD_Z + 0.375, "horn")
        lo, hi = sorted((sx * (TIP_X - 0.25), sx * (TIP_X + 0.25)))
        m.box(limb, lo, 9.375, PROD_Z - 0.5, hi, 10.375, PROD_Z + 0.5, "brass", INF)
        string = f"string_{side}"
        m.bone(string, limb, (sx * TIP_X, 9.875, PROD_Z + 0.5))
        lo, hi = sorted((sx * TIP_X, 0.0))
        m.box(string, lo, 9.8125, PROD_Z + 0.4375, hi, 9.9375, PROD_Z + 0.5625, "paper", grid=False)
    # the spanning lever down the right side, its handle hanging below the tiller at the front
    m.bone("lever", "gun", LEVER_PIVOT)
    lx, ly, lz = LEVER_PIVOT
    m.box("lever", lx - 0.25, ly - 0.25, -9.0, lx, ly + 0.25, lz, "gunmetal")
    m.box("lever", lx - 0.375, ly - 1.5, -9.5, lx, ly - 0.25, -8.75, "gunmetal_dark")
    return m, s


# ---- the box-fed crossbow (Jaymo's Powers' tinkering/ranged/BoxCrossbow) ---------------------------------------------
# Andy, 2026-12-18: "move only the repeaters", and it keeps its forged parts (armory/TaczRepeaters carries the forged one
# inside). A two-handed crossbow on the long guns' walnut stock: a long tiller, the bolt's rail along it, an iron-bound
# box of bolts over the rail with its lid hinged at the back, the bolt dropped from it onto the rail in front of the nut,
# a broad prod of horn with brass tips, and the lever down the right side that drops the next bolt and draws the string.
BOX_LID_OPEN = 75.0


def box_crossbow_model():
    s = Spec(muzzle=-30.5, fore_end=-30.0, butt_end=19.0, butt_low=3.0, bands=(), rod_tail=-4.0, crossbow=True,
             iron_view=(0, 15.375, 17.0), tip_x=12.5, prod_z=-29.5, nut_z=-1.5, lever_pivot=(-1.375, 8.75, 4.0),
             lever_front=-13.0, load_point=(0.0, 14.5, -8.0))
    m = Model("jaymos_box_crossbow")
    frame(m, s)
    stock(m, s)
    furniture(m, s)
    # the rail and the nut on the lock section
    m.box("barrel", -0.375, 9.625, s.prod_z + 0.75, 0.375, 9.875, s.nut_z, "gunmetal_dark")
    m.box("barrel", -0.625, 9.625, s.nut_z, 0.625, 10.75, s.nut_z + 1.0, "gunmetal")
    # the box over the rail on two iron cheeks: walnut, bound in iron, its front open on the rail
    m.box("barrel", -1.375, 9.625, -13.5, -1.125, 11.0, -4.0, "gunmetal")
    m.box("barrel", 1.125, 9.625, -13.5, 1.375, 11.0, -4.0, "gunmetal")
    m.box("barrel", -1.125, 10.625, -13.0, 1.125, 14.25, -4.5, "walnut_dark")
    for z in (-13.25, -9.0, -4.75):
        m.box("barrel", -1.25, 10.5, z, 1.25, 14.375, z + 0.5, "gunmetal", INF)
    # the rear sight on the lid's hinge block and the front post on the prod
    m.box("barrel", -0.375, 14.25, -4.5, 0.375, 15.25, -3.75, "gunmetal_dark")
    m.box("barrel", -0.125, 10.375, s.prod_z - 0.25, 0.125, 15.375, s.prod_z + 0.25, "brass", INF)
    # the lid, hinged at the back of the box
    m.bone("box_lid", "gun", (0.0, 14.375, -4.75))
    m.box("box_lid", -1.25, 14.375, -13.25, 1.25, 14.75, -4.75, "walnut")
    m.box("box_lid", -0.375, 14.75, -12.75, 0.375, 15.0, -12.0, "gunmetal")
    # two bolts' heads showing at the box's front, over the one on the rail
    for i, y in ((2, 12.0), (3, 13.25)):
        name = f"chamber_{i}"
        m.bone(name, "gun", (0.0, y, -13.0))
        m.box(name, -0.1875, y - 0.1875, -14.0, 0.1875, y + 0.1875, -13.0, "walnut_dark", grid=False)
        m.box(name, -0.3125, y - 0.3125, -14.75, 0.3125, y + 0.3125, -14.0, "gunmetal", grid=False)
    # the bolt on the rail, its fletching at the nut
    m.bone("rail_bolt", "gun", (0.0, 10.0, s.nut_z))
    m.box("rail_bolt", -0.1875, 9.875, -20.0, 0.1875, 10.25, s.nut_z, "walnut_dark", grid=False)
    m.box("rail_bolt", -0.3125, 9.8125, -21.0, 0.3125, 10.3125, -20.0, "gunmetal", grid=False)
    m.box("rail_bolt", -0.5, 10.0, s.nut_z - 2.0, 0.5, 10.125, s.nut_z - 0.25, "paper")
    m.box("rail_bolt", -0.0625, 10.25, s.nut_z - 2.0, 0.0625, 10.75, s.nut_z - 0.25, "paper", grid=False)
    # the prod, its limbs, and the string's halves from the tips; an iron stirrup at the front
    m.bone("prod", "gun", (0.0, 9.0, s.prod_z))
    m.box("prod", -1.75, 8.25, s.prod_z - 0.75, 1.75, 9.75, s.prod_z + 0.75, "gunmetal")
    m.box("prod", -1.25, 4.5, s.prod_z - 1.0, -0.875, 8.25, s.prod_z - 0.625, "gunmetal")
    m.box("prod", 0.875, 4.5, s.prod_z - 1.0, 1.25, 8.25, s.prod_z - 0.625, "gunmetal")
    m.box("prod", -1.25, 4.125, s.prod_z - 1.0, 1.25, 4.5, s.prod_z - 0.625, "gunmetal")
    for side, sx in (("r", -1.0), ("l", 1.0)):
        limb = f"limb_{side}"
        m.bone(limb, "prod", (sx * 1.75, 9.0, s.prod_z))
        lo, hi = sorted((sx * 1.75, sx * (s.tip_x - 0.25)))
        m.box(limb, lo, 8.5, s.prod_z - 0.5, hi, 9.5, s.prod_z + 0.5, "horn")
        lo, hi = sorted((sx * (s.tip_x - 0.25), sx * (s.tip_x + 0.25)))
        m.box(limb, lo, 8.375, s.prod_z - 0.625, hi, 9.625, s.prod_z + 0.625, "brass", INF)
        string = f"string_{side}"
        m.bone(string, limb, (sx * s.tip_x, 9.0, s.prod_z + 0.625))
        lo, hi = sorted((sx * s.tip_x, 0.0))
        m.box(string, lo, 8.9375, s.prod_z + 0.5625, hi, 9.0625, s.prod_z + 0.6875, "paper", grid=False)
    # the lever down the right side, its handle hanging below the tiller in front of the box
    m.bone("lever", "gun", s.lever_pivot)
    lx, ly, lz = s.lever_pivot
    m.box("lever", lx - 0.25, ly - 0.25, s.lever_front, lx, ly + 0.25, lz, "gunmetal")
    m.box("lever", lx - 0.375, ly - 1.75, s.lever_front - 0.5, lx, ly - 0.25, s.lever_front + 0.25, "gunmetal_dark")
    return m, s


def cyclebow_strings(s, spanned):
    """The string halves and limbs for a spanned or slack string (keys on top of the model's slack rest)."""
    STRING_SPAN, STRING_STRETCH = string_span(s)
    if not spanned:
        return {"string_r": {"rotation": [0, 0, 0], "scale": [1, 1, 1]}, "string_l": {"rotation": [0, 0, 0], "scale": [1, 1, 1]},
                "limb_r": {"rotation": [0, 0, 0]}, "limb_l": {"rotation": [0, 0, 0]}}
    return {"string_r": {"rotation": [0, -CYCLE_SIGN * (STRING_SPAN - LIMB_BEND), 0], "scale": [r4(STRING_STRETCH), 1, 1]},
            "string_l": {"rotation": [0, CYCLE_SIGN * (STRING_SPAN - LIMB_BEND), 0], "scale": [r4(STRING_STRETCH), 1, 1]},
            "limb_r": {"rotation": [0, -CYCLE_SIGN * LIMB_BEND, 0]}, "limb_l": {"rotation": [0, CYCLE_SIGN * LIMB_BEND, 0]}}


# which way about y turns a string half back toward the nut (Bedrock's y rotation as TaCZ applies it; checked on the
# pose sheet)
CYCLE_SIGN = 1.0


def cyclebow_loads(chambers, rail):
    shown, hidden = [1, 1, 1], [0, 0, 0]
    return {"chamber_2": {"scale": shown if chambers >= 1 else hidden}, "chamber_3": {"scale": shown if chambers >= 2 else hidden},
            "rail_bolt": {"scale": shown if rail else hidden}}


def cyclebow_hold(rig, s):
    """The right fist round the grip (the pistol's), the left hand down at the side."""
    base = idle_bones(rig, s, False)
    return {"righthand": base["righthand"], "lefthand": base["lefthand"], "constraint": base["constraint"],
            "cartridge": {"scale": [0, 0, 0]}}


def cyclebow_shoot(s, kick):
    """On top of the held pose: the bolt leaves the rail, the limbs flick forward and back, the lever swings down and up
    to turn the drum (the box crossbow's: to drop the next bolt out of the box) and draw the next bolt onto the rail, and
    the kick (light: no powder)."""
    STRING_SPAN, STRING_STRETCH = string_span(s)
    k = kick
    away = [0, 0, -40]
    return {"animation_length": 0.9, "bones": {
        "rail_bolt": {"position": keys([(0, [0, 0, 0]), (0.04, away), (0.5, away), (0.501, [0, 0, 0])], False),
                      "scale": keys([(0, [1, 1, 1]), (0.04, [1, 1, 1]), (0.041, [0, 0, 0]), (0.62, [0, 0, 0]),
                                     (0.621, [1, 1, 1])], False)},
        "limb_r": {"rotation": keys([(0, [0, 0, 0]), (0.03, [0, CYCLE_SIGN * LIMB_BEND, 0]), (0.08, [0, -CYCLE_SIGN * 2.0, 0]),
                                     (0.14, [0, 0, 0])], False)},
        "limb_l": {"rotation": keys([(0, [0, 0, 0]), (0.03, [0, -CYCLE_SIGN * LIMB_BEND, 0]), (0.08, [0, CYCLE_SIGN * 2.0, 0]),
                                     (0.14, [0, 0, 0])], False)},
        "string_r": {"rotation": keys([(0, [0, 0, 0]), (0.03, [0, CYCLE_SIGN * (STRING_SPAN - LIMB_BEND), 0]), (0.55, [0, CYCLE_SIGN * (STRING_SPAN - LIMB_BEND), 0]),
                                       (0.68, [0, 0, 0])], False),
                     "scale": keys([(0, [1, 1, 1]), (0.03, [r4(1 / STRING_STRETCH), 1, 1]), (0.55, [r4(1 / STRING_STRETCH), 1, 1]),
                                    (0.68, [1, 1, 1])], False)},
        "string_l": {"rotation": keys([(0, [0, 0, 0]), (0.03, [0, -CYCLE_SIGN * (STRING_SPAN - LIMB_BEND), 0]), (0.55, [0, -CYCLE_SIGN * (STRING_SPAN - LIMB_BEND), 0]),
                                       (0.68, [0, 0, 0])], False),
                     "scale": keys([(0, [1, 1, 1]), (0.03, [r4(1 / STRING_STRETCH), 1, 1]), (0.55, [r4(1 / STRING_STRETCH), 1, 1]),
                                    (0.68, [1, 1, 1])], False)},
        "lever": {"rotation": keys([(0, [0, 0, 0]), (0.3, [0, 0, 0]), (0.48, [38, 0, 0]), (0.68, [0, 0, 0])])},
        **({"drum": {"rotation": keys([(0, [0, 0, 0]), (0.36, [0, 0, 0]), (0.6, [0, 0, 120]), (0.601, [0, 0, 0])], False)}}
           if getattr(s, "drum", False) else {}),
        "root": {"rotation": keys([(0, [0, 0, 0]), (0.03, [3 * k, -0.6 * k, -1.2 * k]), (0.18, [1.2 * k, 0, 0]), (0.5, [0, 0, 0]),
                                   (0.56, [-1.0, 0, 0.6]), (0.75, [0, 0, 0])]),
                 "position": keys([(0, [0, 0, 0]), (0.03, [0, 0.2 * k, 1.2 * k]), (0.2, [0, 0.1, 0.4]), (0.9, [0, 0, 0])])},
        "camera": {"rotation": keys([(0, [0, 0, 0]), (0.04, [0.8 * k, 0.2, -0.4]), (0.3, [0, 0, 0])])},
    }, "sound_effects": {"0.42": {"effect": f"{NS}:flintlock/cyclebow_lever"}}}


def cyclebow_reload(rig, s, length, inserts, span):
    """{@code inserts} bolts pressed into the drum's face one after another by the left hand from the pouch at the belt
    (the gun turned up and over to it, the right fist keeping the grip), the drum given a turn after each; then, if
    {@code span}, the lever pulled down and back up to draw the string to the nut, which brings the last onto the rail."""
    T = lambda f: r4(length * f)
    zero = [0, 0, 0]
    rgrip, lgrip = grip_points(s)
    face = s.load_point
    handle = (s.lever_pivot[0] - 0.25, s.lever_pivot[1] - 1.0, s.lever_front)
    up_r, up_p = solve_gun(rig.geo, rig.base, face, [0.06, -0.2, -0.85], [-0.25, 0.45, -1.0], [-0.55, 0.8, 0.2])
    end = 0.9 if span else 0.95
    gun = [(0.0, zero, zero), (T(0.12), up_r, up_p), (T(end), up_r, up_p), (T(1.0), zero, zero)]
    arm, r_in = PISTOL_RIGHT if pistol(s) else RIGHT_ARM_HIP
    right = [(0.0, ("gun", rgrip), arm, r_in), (T(1.0), ("gun", rgrip), arm, r_in)]
    # (the one-handed cyclebow's left hand comes up from the side; the box crossbow's leaves the forestock and goes back)
    rest, rest_arm, rest_in = LEFT_REST if pistol(s) else (("gun", lgrip), LEFT_ARM_HIP[0], LEFT_ARM_HIP[1])
    pouch, pouch_arm, pouch_in = [0.25, -0.75, -0.45], [0.1, -0.4, -1.0], [0.0, 1.0, 0.2]
    press, press_in = [0.25, 0.25, -1.0], [-0.6, 0.6, 0.4]
    pull, pull_in = [0.1, 0.2, -1.0], [-0.9, 0.3, 0.0]
    left = [(0.0, rest, rest_arm, rest_in), (T(0.08), rest, rest_arm, rest_in)]
    bones = {}
    sounds = {}
    span_f = 0.72 if span else 1.0
    step = (span_f - 0.12) / max(1, inserts)
    for i in range(inserts):
        f0 = 0.12 + step * i
        left += [(T(f0 + step * 0.15), pouch, pouch_arm, pouch_in), (T(f0 + step * 0.55), ("gun", face), press, press_in),
                 (T(f0 + step * 0.75), ("gun", (face[0], face[1], face[2] + 1.0)), press, press_in)]
        sounds[T(f0 + step * 0.72)] = "cyclebow_bolt"
    # which bolt shows as each goes in: the chambers over the bottom one, then the bottom's on the rail
    order = ["chamber_2", "chamber_3", "rail_bolt"][:inserts]
    if not span:
        # (a part-loaded gun's string is still spanned, with a bolt on the rail)
        bones["rail_bolt"] = {"scale": [1, 1, 1]}
    for i, name in enumerate(order):
        t_in = T(0.12 + step * i + step * 0.72)
        bones[name] = {"scale": keys([(0, [0, 0, 0]), (t_in, [0, 0, 0]), (r4(t_in + 0.01), [1, 1, 1])], False)}
    if getattr(s, "drum", False):
        # the drum turned a little after each bolt
        drum = [(0, [0, 0, 0])]
        for i in range(inserts):
            t_in = T(0.12 + step * i + step * 0.75)
            drum += [(t_in, [0, 0, 0]), (r4(t_in + 0.06), [0, 0, 14]), (r4(t_in + 0.14), [0, 0, 0])]
        bones["drum"] = {"rotation": keys(drum, False)}
    else:
        # the box's lid thrown open for the bolts, and shut on them
        bones["box_lid"] = {"rotation": keys([(0, [0, 0, 0]), (T(0.1), [0, 0, 0]), (T(0.16), [-BOX_LID_OPEN, 0, 0]),
                                             (T(span_f - 0.04), [-BOX_LID_OPEN, 0, 0]), (T(span_f), [0, 0, 0])], False)}
        sounds[T(0.13)] = "cyclebow_bolt"
    if span:
        left += [(T(0.78), ("gun", handle), pull, pull_in), (T(0.86), ("gun", handle), [0.1, -0.1, -1.0], pull_in),
                 (T(0.9), ("gun", handle), pull, pull_in)]
        bones["lever"] = {"rotation": keys([(0, [0, 0, 0]), (T(0.79), [0, 0, 0]), (T(0.85), [38, 0, 0]), (T(0.9), [0, 0, 0])])}
        slack, drawn = cyclebow_strings(s, False), cyclebow_strings(s, True)
        for name in ("string_r", "string_l", "limb_r", "limb_l"):
            ch = {"rotation": keys([(0, slack[name]["rotation"]), (T(0.83), slack[name]["rotation"]),
                                    (T(0.86), drawn[name]["rotation"])], False)}
            if "scale" in drawn[name]:
                ch["scale"] = keys([(0, slack[name]["scale"]), (T(0.83), slack[name]["scale"]), (T(0.86), drawn[name]["scale"])], False)
            bones[name] = ch
        sounds[T(0.8)] = "cyclebow_lever"
    else:
        bones.update(cyclebow_strings(s, True))
    left += [(T(1.0), rest, rest_arm, rest_in)]
    drill = Drill(rig, length, gun, right=right, left=left)
    return {"animation_length": r4(length), "bones": {**drill.bones(), **bones, "cartridge": {"scale": [0, 0, 0]}},
            "sound_effects": {f"{t:.4g}": {"effect": f"{NS}:flintlock/{n}"} for t, n in sorted(sounds.items())}}


def cyclebow_inspect(rig, s, empty):
    """The drum (the box) turned up to you, then a look along the rail, and back."""
    zero = [0, 0, 0]
    rgrip, lgrip = grip_points(s)
    face = s.load_point
    look_r, look_p = solve_gun(rig.geo, rig.base, face, [0.08, -0.16, -0.8], [-0.5, 0.25, -1.0], [-0.7, 0.65, 0.3])
    side_r, side_p = solve_gun(rig.geo, rig.base, face, [0.0, -0.2, -0.85], [-0.15, 0.05, -1.0], [0.3, 1.0, 0.0])
    drill = Drill(rig, 2.4, [(0.0, zero, zero), (0.5, look_r, look_p), (1.4, look_r, look_p), (1.9, side_r, side_p), (2.4, zero, zero)])
    arm, r_in = PISTOL_RIGHT if pistol(s) else RIGHT_ARM_HIP
    rest, rest_arm, rest_in = LEFT_REST if pistol(s) else (("gun", lgrip), LEFT_ARM_HIP[0], LEFT_ARM_HIP[1])
    drill.right = [(0.0, ("gun", rgrip), arm, r_in), (2.4, ("gun", rgrip), arm, r_in)]
    drill.left = [(0.0, rest, rest_arm, rest_in), (2.4, rest, rest_arm, rest_in)]
    turn = {"drum": {"rotation": keys([(0, [0, 0, 0]), (0.8, [0, 0, 0]), (1.1, [0, 0, 40]), (1.2, [0, 0, 36])], False)}} \
        if getattr(s, "drum", False) else {"box_lid": {"rotation": keys([(0, [0, 0, 0]), (0.8, [0, 0, 0]), (0.95, [-30, 0, 0]),
                                                                        (1.3, [-30, 0, 0]), (1.45, [0, 0, 0])], False)}}
    return {"animation_length": 2.4, "loop": "hold_on_last_frame", "bones": {
        **drill.bones(), **cyclebow_strings(s, not empty), **cyclebow_loads(0 if empty else 2, not empty), **turn,
        "cartridge": {"scale": [0, 0, 0]}},
        "sound_effects": {"0": {"effect": f"{NS}:flintlock/draw"}, "0.9": {"effect": f"{NS}:flintlock/cyclebow_bolt"},
                          "2.0": {"effect": f"{NS}:flintlock/draw"}}}


def cyclebow_animations(model, s, g):
    rig = Rig(model)
    hold = cyclebow_hold(rig, s)
    idle = {"animation_length": 0.05, "bones": {**hold, **cyclebow_strings(s, True), **cyclebow_loads(2, True)}}
    spent = {"animation_length": 0.05, "bones": {**hold, **cyclebow_strings(s, False), **cyclebow_loads(0, False)}}
    return {"format_version": "1.8.0", "animations": {
        "static_idle": idle, "static_bolt_caught": spent, "shoot": cyclebow_shoot(s, g["kick"]),
        "reload_empty": cyclebow_reload(rig, s, g["reload"][1] - 0.05, 3, True),
        "reload_tactical": cyclebow_reload(rig, s, g["tactical"][1] - 0.05, 2, False),
        "inspect": cyclebow_inspect(rig, s, False), "inspect_empty": cyclebow_inspect(rig, s, True),
        **({"draw": holster(rig, s, g["draw"], True), "put_away": holster(rig, s, g["put_away"], False)} if pistol(s) else {})}}


def animations(model, s, g):
    if getattr(s, "cyclebow", False) or getattr(s, "crossbow", False):
        return cyclebow_animations(model, s, g)
    rig = Rig(model)
    idle = {"animation_length": 0.05, "bones": idle_bones(rig, s, False)}
    spent = {"animation_length": 0.05, "bones": idle_bones(rig, s, True)}
    anims = {"static_idle": idle, "static_bolt_caught": spent, "shoot": shoot(g["kick"], s),
             "reload_empty": reload(rig, s, g["reload"][1] - 0.05), "inspect": inspect(rig, s, False),
             "inspect_empty": inspect(rig, s, True)}
    if g.get("melee_clips"):
        anims.update(melee_clips(rig, s, g.get("blade", False)))
    if pistol(s):
        anims["draw"] = holster(rig, s, g["draw"], True)
        anims["put_away"] = holster(rig, s, g["put_away"], False)
        # one of two: the free hand puts its own in the belt first, and takes it out again after
        anims["reload_twin"] = reload(rig, s, g["reload"][1] / TWIN_PACE - 0.05, TWIN_LEAD, TWIN_TAIL)
    elif g["ammo"] != "blaze_charge":
        anims["reload_prone"] = reload_prone(rig, s, g["reload"][1] / PRONE_PACE - 0.05)
    # the hidden bones stay hidden in the held poses (spark, flash, smoke buried; static_idle sets nothing else)
    return {"format_version": "1.8.0", "animations": anims}


# ---- pictures drawn from the boxes ----------------------------------------------------------------------------------


def side_view(m, size, pad, colour=None, base=None):
    """Every box of the gun (not the hands or the hidden bones) onto the z/y plane, muzzle left, fitted to size."""
    skip = {"righthand", "righthand_pos", "lefthand", "lefthand_pos", "cartridge", "pan_spark", "pan_flash", "pan_smoke",
            "pan_powder"}
    boxes = []
    for name in m.order:
        if name in skip:
            continue
        for c in m.bones[name].get("cubes", []):
            mat = MATERIALS[int(c["uv"]["west"]["uv"][1] // STRIP)]
            boxes.append((c, mat))
    pts = [p for c, _ in boxes for p in corners(c)]
    zs, ys = [p[0] for p in pts], [p[1] for p in pts]
    w, h = size
    s = min((w - 2 * pad) / (max(zs) - min(zs)), (h - 2 * pad) / (max(ys) - min(ys)))
    ox = (w - (max(zs) - min(zs)) * s) / 2
    oy = (h - (max(ys) - min(ys)) * s) / 2
    img = Image.new("RGBA", size, (0, 0, 0, 0))
    dr = ImageDraw.Draw(img)
    # the far (left) side first, the lock side last
    for c, mat in sorted(boxes, key=lambda cm: -cm[0]["origin"][0]):
        poly = [(ox + (z - min(zs)) * s, h - oy - (y - min(ys)) * s) for z, y in corners(c)]
        dr.polygon(convex(poly), fill=colour or (base or BASE)[mat] + (255,))
    return outlined(img) if colour is None else img


def corners(c):
    (x0, y0, z0), (sx, sy, sz) = c["origin"], c["size"]
    return [(z0, y0), (z0 + sz, y0), (z0, y0 + sy), (z0 + sz, y0 + sy)]


def convex(pts):
    pts = sorted(set(pts))
    if len(pts) <= 2:
        return pts

    def cr(o, a, b):
        return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0])

    lo, hi = [], []
    for p in pts:
        while len(lo) >= 2 and cr(lo[-2], lo[-1], p) <= 0:
            lo.pop()
        lo.append(p)
    for p in reversed(pts):
        while len(hi) >= 2 and cr(hi[-2], hi[-1], p) <= 0:
            hi.pop()
        hi.append(p)
    return lo[:-1] + hi[:-1]


def outlined(img):
    out = img.copy()
    w, h = img.size
    for y in range(h):
        for x in range(w):
            if img.getpixel((x, y))[3]:
                continue
            for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                if 0 <= x + dx < w and 0 <= y + dy < h and img.getpixel((x + dx, y + dy))[3]:
                    out.putpixel((x, y), (36, 26, 20, 255))
                    break
    return out


def ammo_icon(kind):
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    dr = ImageDraw.Draw(img)
    if kind == "musket_ball":
        # a paper cartridge and two loose balls
        dr.rounded_rectangle((5, 6, 14, 27), 3, fill=(212, 202, 172, 255), outline=(96, 84, 60, 255))
        dr.line((5, 11, 14, 11), fill=(150, 138, 110, 255))
        for cx, cy in ((21, 20), (25, 13)):
            dr.ellipse((cx - 4, cy - 4, cx + 4, cy + 4), fill=(104, 108, 116, 255), outline=(44, 46, 52, 255))
            dr.ellipse((cx - 2, cy - 2, cx, cy), fill=(170, 174, 182, 255))
    elif kind == "loose_ball":
        # a heap of black powder and a ball beside it
        dr.polygon([(3, 27), (9, 15), (15, 13), (21, 18), (24, 27)], fill=(48, 46, 50, 255), outline=(22, 22, 26, 255))
        for gx, gy in ((8, 22), (13, 18), (17, 23), (11, 25), (19, 20)):
            dr.point((gx, gy), fill=(96, 94, 98, 255))
        dr.ellipse((19, 10, 29, 20), fill=(104, 108, 116, 255), outline=(44, 46, 52, 255))
        dr.ellipse((21, 12, 24, 15), fill=(170, 174, 182, 255))
    elif kind == "bolt":
        # two crossbow bolts, crossed: walnut shafts, iron heads, paper fletching
        for (x0, y0, x1, y1) in ((5, 27, 25, 7), (9, 28, 28, 11)):
            dr.line((x0, y0, x1, y1), fill=(80, 50, 32, 255), width=2)
            dr.polygon([(x1, y1), (x1 - 5, y1 + 2), (x1 - 2, y1 + 5)], fill=(104, 112, 124, 255), outline=(44, 46, 52, 255))
            dr.line((x0, y0, x0 + 4, y0 - 4), fill=(212, 202, 172, 255), width=4)
    elif kind == "blaze_charge":
        # a blaze rod and a heap of its powder
        dr.polygon([(3, 28), (8, 19), (14, 17), (19, 22), (21, 28)], fill=(232, 150, 40, 255), outline=(150, 80, 20, 255))
        dr.line((14, 27, 26, 5), fill=(255, 196, 64, 255), width=4)
        dr.line((14, 27, 26, 5), fill=(236, 120, 24, 255), width=1)
    elif kind == "cannonball":
        # a heavy iron ball with a powder bag beside it
        dr.rounded_rectangle((3, 12, 13, 28), 3, fill=(196, 180, 140, 255), outline=(96, 84, 60, 255))
        dr.line((3, 17, 13, 17), fill=(150, 138, 110, 255))
        dr.ellipse((11, 9, 29, 27), fill=(86, 90, 98, 255), outline=(36, 38, 44, 255))
        dr.ellipse((15, 12, 21, 18), fill=(150, 154, 162, 255))
    else:
        # a leather bag of shot, spilling
        dr.rounded_rectangle((5, 9, 25, 28), 5, fill=(124, 86, 48, 255), outline=(52, 32, 16, 255))
        dr.rectangle((11, 5, 19, 10), fill=(150, 108, 64, 255), outline=(52, 32, 16, 255))
        for cx, cy in ((26, 25), (28, 21), (22, 27)):
            dr.ellipse((cx - 2, cy - 2, cx + 2, cy + 2), fill=(104, 108, 116, 255), outline=(44, 46, 52, 255))
    return img


def muzzle_flash():
    """A black-powder flash: a ragged orange tongue with a hot yellow heart, fading to grey smoke at its edge."""
    size = 64
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    px = img.load()
    rnd = random.Random(31)
    spikes = [rnd.uniform(0.55, 1.0) for _ in range(11)]
    c = (size - 1) / 2
    for y in range(size):
        for x in range(size):
            dx, dy = (x - c) / c, (y - c) / c
            d = math.hypot(dx, dy)
            a = (math.atan2(dy, dx) / (2 * math.pi)) % 1.0
            i = a * len(spikes)
            k = int(i)
            reach = spikes[k] + (spikes[(k + 1) % len(spikes)] - spikes[k]) * (i - k)
            t = d / reach
            if t >= 1.0:
                continue
            heat = 1.0 - t
            if heat > 0.7:
                col = (250, 238, 190)
            elif heat > 0.4:
                col = (248, int(150 + 230 * (heat - 0.4)), 60)
            elif heat > 0.15:
                col = (232, int(90 + 200 * (heat - 0.15)), 34)
            else:
                col = (122, 114, 108)
            alpha = int(240 * min(1.0, heat * 2.2) * (0.55 if heat <= 0.15 else 1.0))
            px[x, y] = (*col, alpha)
    return img


# ---- sounds (synthesised; needs ffmpeg) -------------------------------------------------------------------------------
RATE = 44100


def lowpass(xs, a):
    out, y = [], 0.0
    for x in xs:
        y += a * (x - y)
        out.append(y)
    return out


def highpass(xs, a):
    return [x - l for x, l in zip(xs, lowpass(xs, a))]


def env(n, attack, decay):
    return [min(1.0, i / max(1, attack)) * math.exp(-i / decay) for i in range(n)]


def noise(n, seed):
    rnd = random.Random(seed)
    return [rnd.uniform(-1, 1) for _ in range(n)]


def mix(*parts):
    n = max(len(p) for p in parts)
    return [sum(p[i] for p in parts if i < len(p)) for i in range(n)]


def delay(xs, secs):
    return [0.0] * int(secs * RATE) + xs


def scale(xs, k):
    return [x * k for x in xs]


def shot(distant, heavy, size=1.0):
    """Flint on steel, the pan's hiss, then the charge: a low boom with a long rolling tail (heavier for the blunderbuss;
    shorter and sharper for a smaller charge, the pistol's {@code size} 0.7)."""
    n = int(1.4 * size * RATE)
    strike = [x * e for x, e in zip(highpass(noise(int(0.03 * RATE), 1), 0.4), env(int(0.03 * RATE), 5, 200))]
    hiss = [x * e for x, e in zip(highpass(noise(int(0.06 * RATE), 5), 0.3), env(int(0.06 * RATE), 60, 900))]
    body = lowpass(noise(n, 2), 0.05 if distant else (0.13 if heavy else 0.18))
    boom = [b * e * 4 for b, e in zip(body, env(n, 30, (0.3 if heavy else 0.22) * size * RATE))]
    crack = [x * e for x, e in zip(noise(n, 3), env(n, 5, 0.025 * RATE))]
    thump = [math.sin(2 * math.pi * (45 if heavy else 55) / size * i / RATE) * math.exp(-i / (0.14 * size * RATE)) for i in range(n)]
    tail = lowpass([x * e for x, e in zip(noise(n, 4), env(n, 2000, 0.55 * size * RATE))], 0.03)
    lag = 0.06
    parts = [scale(strike, 0.5), delay(scale(hiss, 0.35), 0.012), delay(boom, lag), delay(scale(thump, 0.9), lag),
             delay(scale(tail, 1.6), lag)]
    if not distant:
        parts.append(delay(scale(crack, 0.8 if not heavy else 0.6), lag))
    return mix(*parts)


def void_shot(distant):
    """The Void Armory's pistol: the belt pistol's shot with the rift in it, a low rush drawn in under the boom and a
    falling whine as it closes."""
    base = shot(distant, False, 0.7)
    n = int(0.9 * RATE)
    rush = lowpass([x * e for x, e in zip(noise(n, 33), env(n, int(0.12 * RATE), 0.35 * RATE))], 0.04)
    whine = [math.sin(2 * math.pi * (620 - 380 * i / n) * i / RATE) * math.exp(-i / (0.25 * RATE)) * 0.18 for i in range(n)]
    return mix(scale(base, 0.85), scale(rush, 2.2 if not distant else 1.4), delay(scale(whine, 0.5 if distant else 1.0), 0.04))


def fire_roar(distant):
    """The fire cannon: the lock's strike, then not a bang but a roar of blaze, a rushing low flame that dies away
    crackling."""
    n = int(1.3 * RATE)
    strike = [x * e for x, e in zip(highpass(noise(int(0.03 * RATE), 34), 0.4), env(int(0.03 * RATE), 5, 200))]
    roar = lowpass([x * e for x, e in zip(noise(n, 35), env(n, int(0.04 * RATE), 0.45 * RATE))], 0.03 if distant else 0.07)
    crackle = [x * (1.0 if (i // 300) % 7 == 0 else 0.15) * math.exp(-i / (0.5 * RATE)) for i, x in enumerate(highpass(noise(n, 36), 0.3))]
    thump = [math.sin(2 * math.pi * 48 * i / RATE) * math.exp(-i / (0.12 * RATE)) for i in range(n)]
    return mix(scale(strike, 0.5), delay(scale(roar, 5.0), 0.04), delay(scale(thump, 0.7), 0.04),
               delay(scale(crackle, 0.25 if distant else 0.5), 0.1))


def scrape(seed, secs=0.4):
    n = int(secs * RATE)
    band = highpass(lowpass(noise(n, seed), 0.35), 0.12)
    wob = [0.6 + 0.4 * math.sin(2 * math.pi * 23 * i / RATE) for i in range(n)]
    return [b * w * e * 1.6 for b, w, e in zip(band, wob, env(n, 400, secs / 2.2 * RATE))]


def thud(seed):
    n = int(0.25 * RATE)
    knock = [x * e * 2 for x, e in zip(lowpass(noise(n, seed), 0.08), env(n, 20, 0.03 * RATE))]
    ring = [math.sin(2 * math.pi * 1900 * i / RATE) * math.exp(-i / (0.05 * RATE)) * 0.12 for i in range(n)]
    return mix(knock, ring)


def click(seed, gap=None):
    n = int(0.08 * RATE)
    c = [x * e for x, e in zip(highpass(noise(n, seed), 0.25), env(n, 3, 0.004 * RATE))]
    return mix(c, delay(scale(c, 0.8), gap)) if gap else c


def rustle(seed, secs):
    n = int(secs * RATE)
    x = highpass(lowpass(noise(n, seed), 0.5), 0.2)
    grains = [1.0 if (i // 600) % 3 else 0.3 for i in range(n)]
    return [a * g * e * 0.6 for a, g, e in zip(x, grains, env(n, 800, secs * RATE / 2.5))]


def tear(seed):
    """Paper torn by the teeth: a quick crackling rip."""
    n = int(0.22 * RATE)
    x = highpass(noise(n, seed), 0.35)
    rnd = random.Random(seed + 1)
    crackle = [1.0 if rnd.random() < 0.25 else 0.25 for _ in range(n)]
    return [a * c * e * 0.9 for a, c, e in zip(x, crackle, env(n, 300, 0.07 * RATE))]


def pour(seed, secs):
    """Grains of powder and a rolling ball down the barrel."""
    n = int(secs * RATE)
    grains = [x * (1.0 if i % 400 < 120 else 0.15) for i, x in enumerate(highpass(noise(n, seed), 0.3))]
    roll = [math.sin(2 * math.pi * (300 - 120 * i / n) * i / RATE) * 0.15 for i in range(n)]
    return [(g * 0.5 + r) * e for g, r, e in zip(grains, delay(roll, secs * 0.6)[:n], env(n, 500, secs / 2 * RATE))]


def hit(seed, head):
    n = int(0.2 * RATE)
    smack = [x * e * 2 for x, e in zip(lowpass(noise(n, seed), 0.12), env(n, 10, 0.03 * RATE))]
    if not head:
        return smack
    knock = [math.sin(2 * math.pi * 620 * i / RATE) * math.exp(-i / (0.025 * RATE)) * 0.7 for i in range(n)]
    return mix(smack, knock)


SOUNDS = {
    "musket_shoot": lambda: shot(False, False), "musket_shoot_3p": lambda: shot(True, False),
    "blunderbuss_shoot": lambda: shot(False, True), "blunderbuss_shoot_3p": lambda: shot(True, True),
    "pistol_shoot": lambda: shot(False, False, 0.7), "pistol_shoot_3p": lambda: shot(True, False, 0.7),
    "half_cock": lambda: click(15), "cock": lambda: click(16, 0.05), "frizzen": lambda: click(14),
    "cartridge": lambda: tear(20), "prime": lambda: rustle(11, 0.3), "pour": lambda: pour(12, 0.6),
    "rod_draw": lambda: scrape(13), "rod_home": lambda: mix(scrape(17, 0.25), delay(click(18), 0.22)),
    "ram": lambda: thud(19), "draw": lambda: rustle(21, 0.35), "put_away": lambda: rustle(22, 0.3),
    "dry_fire": lambda: click(23), "flesh_hit": lambda: hit(24, False), "head_hit": lambda: hit(25, True),
    "musketoon_shoot": lambda: shot(False, True, 1.35), "musketoon_shoot_3p": lambda: shot(True, True, 1.35),
    "bayonet_thrust": lambda: thrust(26),
    # the early guns: TaCZ's own shot sound is only the lock's (the match at the touch-hole, the serpentine into the pan),
    # since the charge may not take; the report is the server's, played as the gun's "fire" sound when it does
    "handgonne_shoot": lambda: sputter(27, TOUCH_TIME), "handgonne_fire": lambda: report(True, 1.15, 28),
    "arquebus_shoot": lambda: pan_flash(29), "arquebus_fire": lambda: report(False, 1.0, 30),
    "flask": lambda: mix(click(31), delay(pour(32, 0.3), 0.08)),
    "void_pistol_shoot": lambda: void_shot(False), "void_pistol_shoot_3p": lambda: void_shot(True),
    "fire_cannon_shoot": lambda: fire_roar(False), "fire_cannon_shoot_3p": lambda: fire_roar(True),
    "cyclebow_shoot": lambda: twang(33, False), "cyclebow_shoot_3p": lambda: twang(33, True),
    "cyclebow_lever": lambda: ratchet(34), "cyclebow_bolt": lambda: mix(scrape(35, 0.18), delay(click(36), 0.15)),
}


def twang(seed, distant):
    """A crossbow loosed: the string's slap and its low hum dying away, the prod's knock, and the bolt's hiss leaving."""
    n = int(0.6 * RATE)
    hum = [(math.sin(2 * math.pi * 96 * i / RATE) + 0.5 * math.sin(2 * math.pi * 192 * i / RATE)
            + 0.25 * math.sin(2 * math.pi * 291 * i / RATE)) * math.exp(-i / (0.09 * RATE)) * 0.6 for i in range(n)]
    slap = [x * e * 1.6 for x, e in zip(lowpass(noise(n, seed), 0.2), env(n, 10, 0.02 * RATE))]
    hiss = [x * e * 0.5 for x, e in zip(highpass(noise(n, seed + 1), 0.3), env(n, 200, 0.08 * RATE))]
    out = mix(slap, hum, delay(hiss, 0.01)[:n], scale(click(seed + 2), 0.8))
    return lowpass(out, 0.3) if distant else out


def ratchet(seed):
    """The spanning lever pulled down: a run of pawl clicks, then the nut catching the string."""
    parts = [delay(scale(click(seed + i), 0.55), 0.04 * i) for i in range(6)]
    return mix(*parts, delay(thud(seed + 9), 0.27))


def sputter(seed, secs):
    """A slow match at a touch-hole: the priming spits and hisses, crackling, for {@code secs}, then flares up."""
    n = int((secs + 0.25) * RATE)
    rnd = random.Random(seed)
    hiss = highpass(noise(n, seed), 0.35)
    crackle = [1.0 if rnd.random() < 0.08 else 0.35 for _ in range(n)]
    build = [0.25 + 0.75 * min(1.0, i / (secs * RATE)) for i in range(n)]
    flare_at = int(secs * RATE)
    flare = [math.exp(-max(0, i - flare_at) / (0.05 * RATE)) * (1.0 if i >= flare_at else 0.0) * 2.2 for i in range(n)]
    tail = [math.exp(-max(0, i - flare_at) / (0.08 * RATE)) if i >= flare_at else 1.0 for i in range(n)]
    return [h * (c * b + f) * t * 0.8 for h, c, b, f, t in zip(hiss, crackle, build, flare, tail)]


def pan_flash(seed):
    """The serpentine snapping into the pan and the priming going up with a whoosh."""
    n = int(0.3 * RATE)
    whoosh = [x * e * 1.4 for x, e in zip(lowpass(noise(n, seed), 0.25), env(n, 150, 0.06 * RATE))]
    return mix(scale(click(seed + 1), 0.7), delay(whoosh, 0.03))


def report(heavy, size, seed):
    """The charge going off: shot()'s boom, thump, crack and rolling tail without the flint and the pan before it."""
    n = int(1.4 * size * RATE)
    body = lowpass(noise(n, seed), 0.11 if heavy else 0.16)
    boom = [b * e * 4 for b, e in zip(body, env(n, 30, (0.32 if heavy else 0.24) * size * RATE))]
    crack = [x * e for x, e in zip(noise(n, seed + 1), env(n, 5, 0.025 * RATE))]
    thump = [math.sin(2 * math.pi * (42 if heavy else 52) / size * i / RATE) * math.exp(-i / (0.15 * size * RATE)) for i in range(n)]
    tail = lowpass([x * e for x, e in zip(noise(n, seed + 2), env(n, 2000, 0.6 * size * RATE))], 0.03)
    return mix(boom, scale(thump, 0.9), scale(tail, 1.6), scale(crack, 0.55 if heavy else 0.75))


def thrust(seed):
    """A bayonet driven home: a quick rising whoosh of the long gun, then the blade's dull bite."""
    n = int(0.35 * RATE)
    air = highpass(lowpass(noise(n, seed), 0.25), 0.05)
    swell = [min(1.0, i / (0.12 * RATE)) * math.exp(-max(0, i - 0.12 * RATE) / (0.04 * RATE)) for i in range(n)]
    whoosh = [a * w * 1.2 for a, w in zip(air, swell)]
    bite = [x * e * 1.6 for x, e in zip(lowpass(noise(int(0.12 * RATE), seed + 1), 0.15), env(int(0.12 * RATE), 8, 0.02 * RATE))]
    ring = [math.sin(2 * math.pi * 2400 * i / RATE) * math.exp(-i / (0.03 * RATE)) * 0.15 for i in range(int(0.12 * RATE))]
    return mix(whoosh, delay(mix(bite, ring), 0.13))


def write_ogg(path, samples):
    peak = max(1e-6, max(abs(s) for s in samples))
    data = b"".join(struct.pack("<h", int(max(-1, min(1, s / peak * 0.9)) * 32767)) for s in samples)
    with tempfile.TemporaryDirectory() as tmp:
        wav = os.path.join(tmp, "s.wav")
        with wave.open(wav, "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(RATE)
            w.writeframes(data)
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav, "-c:a", "libvorbis", "-q:a", "4",
                        "-map_metadata", "-1", "-fflags", "+bitexact", "-flags:a", "+bitexact", path], check=True)


# ---- data -----------------------------------------------------------------------------------------------------------


def recoil(pitch, yaw):
    return {"pitch": [{"time": 0, "value": [pitch, pitch]}, {"time": 0.08, "value": [pitch * 0.6, pitch * 0.6]},
                      {"time": 0.3, "value": [-0.3, -0.3]}, {"time": 0.5, "value": [0, 0]}],
            "yaw": [{"time": 0, "value": [-yaw, yaw]}, {"time": 0.15, "value": [0, 0]}]}


# Damage and pellets are WeaponMod's own (its musket ball hits for 20; its blunderbuss throws 10 pellets of 4, spread
# wide); the reload is longer than WeaponMod's 1.5 s and 1 s so the whole drill can be seen.
GUNS = {
    "musket": {
        "model": musket_model, "type": "rifle", "ammo": "musket_ball", "pellets": 1, "damage": 20,
        "falloff": [(32, 20), (56, 14), ("infinite", 9)], "speed": 100, "gravity": 0.22,
        "reload": (2.9, 3.2), "inacc": (4.5, 6, 3, 2, 0.6), "recoil": (5.5, 1.2), "weight": 4.0, "kick": 1.0,
        "aim_time": 0.3, "zoom": 1.5, "sound": "musket",
    },
    "blunderbuss": {
        "model": blunderbuss_model, "type": "shotgun", "ammo": "shot", "pellets": 10, "damage": 4,
        "falloff": [(8, 4), (16, 2.5), ("infinite", 0.75)], "speed": 80, "gravity": 0.3,
        "reload": (2.7, 3.0), "inacc": (9, 10, 8, 7, 6.5), "recoil": (7.5, 2.0), "weight": 3.6, "kick": 1.35,
        "aim_time": 0.25, "zoom": 1.2, "sound": "blunderbuss",
    },
    # WeaponMod's flintlock pistol: its bullet is the musket's less 10 (its config's default), so a ball of 10. Drawn and
    # put away in a quarter second and less, for the four-pistol string (armory/FlintlockString).
    "flintlock_pistol": {
        "model": pistol_model, "type": "pistol", "ammo": "musket_ball", "pellets": 1, "damage": 10,
        "falloff": [(16, 10), (32, 7), ("infinite", 4)], "speed": 90, "gravity": 0.25,
        "reload": (2.2, 2.45), "inacc": (3.5, 4.5, 2.5, 2, 0.8), "recoil": (4.0, 1.4), "weight": 1.2, "kick": 0.8,
        "aim_time": 0.15, "zoom": 1.15, "sound": "pistol", "draw": 0.25, "put_away": 0.15,
    },
    # Kingdoms' musketoon (the caravan guards' gun), a short, fat gun that throws a real cannonball: the ball is Kingdoms'
    # own (its Cannonball, an 18 hit that bursts and leaves a pit, fired by Kingdoms' TaczGuns hook on this gun's shot),
    # so TaCZ's round is a harmless puff gone within a step. Andy (2026-12-09): reloaded like the other flintlocks but
    # longer, 7 s for a cannonball; its kick kept (the aim thrown up 6 degrees, and you shoved back).
    "musketoon": {
        "model": musketoon_model, "type": "rifle", "ammo": "cannonball", "pellets": 1, "damage": 0.0,
        "falloff": [("infinite", 0.0)], "speed": 20, "gravity": 0.0, "life": 0.02, "knockback": 0.0,
        "reload": (6.6, 7.0), "inacc": (2.5, 3.5, 2.0, 1.5, 0.8), "recoil": (6.0, 1.8), "weight": 4.6, "kick": 1.6,
        "aim_time": 0.4, "zoom": 1.25, "sound": "musketoon", "flash": 1.9, "melee_clips": True,
    },
}
# Kingdoms' handgonne and arquebus (EarlyGuns), the guns before the flintlock: loaded with R from loose gunpowder and a
# ball (an iron nugget or a musket round, Kingdoms' gun_shot tag; Jaymo's Powers' TaCZ ammo mixins count them as this
# gunpack's "loose_ball" and take a pinch of powder with each, Andy 2026-12-18: "loose gunpowder plus a ball, as now"),
# the drill taking 6 s and 4 s as their old hold-to-load did. Their ball is Kingdoms' own (its GunBall, its forging grade's
# blow, fired by Kingdoms' hook on the gun's shot, the handgonne's half a second after the click as its match takes), so
# TaCZ's round is a harmless puff, its flash and kick nothing (the report, the blast and the kick are the server's).
# The handgonne has no sights: aiming only brings it up under the eye, roughly. The arquebus has a notch and a blade.
for _name, _model, _reload, _weight, _aim, _zoom, _view in (("handgonne", handgonne_model, (5.6, 6.0), 4.2, 0.45, 1.05, None),
                                                              ("arquebus", arquebus_model, (3.7, 4.0), 3.8, 0.35, 1.3, None)):
    GUNS[_name] = {
        "model": _model, "type": "rifle", "ammo": "loose_ball", "pellets": 1, "damage": 0.0,
        "falloff": [("infinite", 0.0)], "speed": 20, "gravity": 0.0, "life": 0.02, "knockback": 0.0,
        "reload": _reload, "inacc": (2.5, 3.5, 2.0, 1.5, 0.8), "recoil": (0.0, 0.0), "weight": _weight, "kick": 0.8,
        "aim_time": _aim, "zoom": _zoom, "sound": _name, "no_flash": True, "fire_sound": True,
    }
# The bayonet muskets, one gun to each metal (see METALS): the musket's shot, reload and handling, with the blade's
# weight a tenth more on the draw and the aim (Andy: "a touch slower to raise and aim"), and TaCZ's melee key a thrust
# with the blade for the metal's blow, 3 blocks out.
for _metal, (_blade, _dark, _hit) in METALS.items():
    GUNS[f"musket_bayonet_{_metal}"] = {
        **GUNS["musket"], "model": musket_bayonet_model, "geo": "musket_bayonet", "anim": "musket_bayonet",
        "texture": f"flintlocks_{_metal}", "metal": _metal, "aim_time": 0.33, "draw": 0.66, "put_away": 0.5,
        "melee_clips": True, "blade": True,
        "melee": {"distance": 3, "cooldown": 0.9, "default": {"animation_type": "melee_push", "distance": 1.0,
                                                               "range_angle": 25, "damage": _hit, "knockback": 0.4,
                                                               "prep": 0.12}},
    }
# The Void Armory's flintlock: the belt pistol out of the rift, the power's rules kept (armory/TaczFlintlocks and
# power/arsenal/ArsenalFlintlock): it comes loaded, is never reloaded (its ball is the musket's only so TaCZ has one to
# name: Jaymo's Powers stops the reload), a spent one dropped is a loaded one in the hand. Its shot is the power's own (a
# 9 pistol ball, a real LeadShot, the void's share more), fired on TaCZ's, so TaCZ's round is a harmless puff.
GUNS["void_flintlock"] = {
    **GUNS["flintlock_pistol"], "geo": "flintlock_pistol", "anim": "flintlock_pistol", "texture": "flintlocks_void", "palette": "void",
    "damage": 0.0, "falloff": [("infinite", 0.0)], "speed": 20, "gravity": 0.0, "life": 0.02, "knockback": 0.0,
    "sound": "void_pistol", "no_flash": True,
}
# Kingdoms' fire cannon (Andy, 2026-12-18: "make all the medieval weapons into tacz"): the musketoon's handling, loaded
# with R from a blaze rod (a lance of fire) or blaze powder (a blast up close), taken out of the pack as before (Jaymo's
# Powers' TaCZ ammo mixins count them as this gunpack's "blaze_charge" and note which went in). Its shot is Kingdoms' own
# (its FireCannon's lance or blast, fired on TaCZ's), so TaCZ's round is a harmless puff; the roar is TaCZ's sound.
GUNS["fire_cannon"] = {
    **GUNS["musketoon"], "model": fire_cannon_model, "geo": "fire_cannon", "anim": "fire_cannon", "texture": "flintlocks_fire",
    "palette": "fire", "ammo": "blaze_charge", "reload": (2.3, 2.5), "sound": "fire_cannon", "melee_clips": False,
    "recoil": (3.0, 1.0), "kick": 1.2, "no_flash": True,
}
# Jaymo's Powers' cyclebow (armory/Cyclebow): one-handed, three bolts in its drum, each bolt the real one loaded (its
# kind, its oil) loosed by Jaymo's Powers on TaCZ's shot (armory/TaczCyclebow), so TaCZ's round is a puff. Its old
# timings: a shot a second (the lever's cycle), 0.8 s a bolt loaded by hand and the last with the span 1.3 s (2.9 s from
# empty), the cartridge's three at once in 1.4 s (TaczCyclebow hurries an empty reload to it).
GUNS["cyclebow"] = {
    "model": cyclebow_model, "type": "pistol", "ammo": "bolt", "pellets": 1, "damage": 0.0, "mag": 3, "rpm": 60,
    "falloff": [("infinite", 0.0)], "speed": 20, "gravity": 0.0, "life": 0.02, "knockback": 0.0,
    "reload": (2.7, 2.9), "tactical": (1.5, 1.75), "inacc": (3.0, 4.0, 2.5, 2.0, 1.0), "recoil": (2.0, 0.8), "weight": 2.0,
    "kick": 0.6, "aim_time": 0.2, "zoom": 1.2, "sound": "cyclebow", "draw": 0.35, "put_away": 0.3, "no_flash": True,
}
# The box-fed crossbow (tinkering/ranged/BoxCrossbow): five bolts a load, one on the string and four in the box; a load
# twice a crossbow's (2.5 s at a draw speed of 1: its forged parts speed or slow it, armory/TaczRepeaters), the lever back
# in 0.4 s between shots. Its bolts are loosed by Jaymo's Powers, hard and true as its parts make it.
GUNS["box_crossbow"] = {
    "model": box_crossbow_model, "type": "rifle", "ammo": "bolt", "pellets": 1, "damage": 0.0, "mag": 5, "rpm": 150,
    "falloff": [("infinite", 0.0)], "speed": 20, "gravity": 0.0, "life": 0.02, "knockback": 0.0,
    "reload": (2.3, 2.5), "tactical": (1.5, 1.7), "inacc": (2.5, 3.5, 2.0, 1.5, 0.6), "recoil": (2.5, 1.0), "weight": 3.4,
    "kick": 0.7, "aim_time": 0.3, "zoom": 1.25, "sound": "cyclebow", "no_flash": True,
}
AMMO = {"bolt": {"stack": 64, "tracer": "#FFE2B0"}, "musket_ball": {"stack": 16, "tracer": "#FFE2B0"}, "blaze_charge": {"stack": 16, "tracer": "#FF9628"}, "shot": {"stack": 24, "tracer": "#FFE2B0"},
        "cannonball": {"stack": 8, "tracer": "#FFE2B0"}, "loose_ball": {"stack": 16, "tracer": "#FFE2B0"}}
NAMES = {"musket": ("Musket", "A long smoothbore flintlock: one ball, a long reload, and a hard hit."),
         "blunderbuss": ("Blunderbuss", "A brass flintlock with a bell mouth: a fistful of shot, or any nugget and a pinch of gunpowder, deadly up close."),
         "flintlock_pistol": ("Flintlock Pistol", "A belt pistol: one ball, quick to draw. Carry four, and fire them one after another."),
         "musketoon": ("Musketoon", "A short, fat flintlock that throws a cannonball: a slow load, a heavy kick, and a hole where it lands."),
         "handgonne": ("Handgonne", "An iron tube on a pole, touched off with a lit match: a pinch of gunpowder and any nugget for a ball, no sights, and half a second's hiss before it fires. Not in the rain."),
         "fire_cannon": ("Fire Cannon", "The Flame Avatars' hand gun. A blaze rod goes out as a lance of fire, blaze powder as a blast up close. R to load."),
         "box_crossbow": ("Box-fed Crossbow", "Forged at the Tool Forge: a box of bolts over the rail, the lever dropping the next onto the string. Its parts set how hard and true it shoots and how fast it loads."),
         "cyclebow": ("Cyclebow", "A one-handed repeating crossbow: three bolts in a turning drum, a pull of the lever between shots. Loads bolts from your pack, or a full cartridge at once."),
         "void_flintlock": ("Void Flintlock", "Out of the rift, loaded. Fire it, drop it, and a loaded one is already in your hand."),
         "arquebus": ("Arquebus", "A matchlock: squeeze the lever and the lit match drops into the pan. A pinch of gunpowder and any nugget for a ball, a notch to aim by. Not in the rain.")}
for _metal in METALS:
    NAMES[f"musket_bayonet_{_metal}"] = (f"{_metal.capitalize()} Bayonet Musket",
                                         "A musket with a blade fixed at its muzzle: fire once, then fight with the steel.")


def gun_data(g):
    inacc = dict(zip(("stand", "move", "sneak", "lie", "aim"), g["inacc"]))
    return {
        "ammo": f"{NS}:{g['ammo']}", "ammo_amount": g.get("mag", 1), "extended_mag_ammo_amount": [g.get("mag", 1)] * 3,
        "bolt": "open_bolt", "rpm": g.get("rpm", 60), "fire_mode": ["semi"],
        "bullet": {"life": g.get("life", 1.0), "bullet_amount": g["pellets"], "damage": g["damage"], "tracer_count_interval": 0,
                   "extra_damage": {"armor_ignore": 0.2, "head_shot_multiplier": 1.6, "damage_adjust": [
                       {"distance": d, "damage": v} for d, v in g["falloff"]]},
                   "speed": g["speed"], "gravity": g["gravity"], "knockback": g.get("knockback", 0.6), "friction": 0.03,
                   "ignite": False, "pierce": 1},
        "reload": {"type": "magazine", "feed": {"empty": g["reload"][0], **({"tactical": g["tactical"][0]} if "tactical" in g else {})},
                   "cooldown": {"empty": g["reload"][1], **({"tactical": g["tactical"][1]} if "tactical" in g else {})}},
        "draw_time": g.get("draw", 0.6), "put_away_time": g.get("put_away", 0.45), "aim_time": g["aim_time"], "sprint_time": 0.3,
        "weight": g["weight"], "movement_speed": {"base": 0.0, "aim": -0.3, "reload": -0.25},
        "crawl_recoil_multiplier": 0.5, "recoil": recoil(*g["recoil"]), "inaccuracy": inacc,
        "melee": g.get("melee") or {"distance": 3, "cooldown": 1.2, "default": {"animation_type": "melee_stock", "distance": 0,
                                                                              "range_angle": 30, "damage": 4, "knockback": 0.8,
                                                                              "prep": 0.1}},
        "allow_attachment_types": [],
    }


# a pistol's third-person hold (registered with TaCZ by Jaymo's Powers' armory/TaczOneHand) and its size in the hand and
# on the ground: 24 pixels from muzzle to butt cap drawn at a third, about two thirds of the forearm it's held out on
ONE_HAND = tp.HOLD_ONE_HAND
PISTOL_3P, PISTOL_GROUND = 0.34, 0.4


def display(name, g):
    snd = g["sound"]
    sounds_more = {"melee_push": f"{NS}:flintlock/bayonet_thrust", "melee_bayonet": f"{NS}:flintlock/bayonet_thrust"} if g.get("blade") else {}
    return {
        "model": f"{NS}:gun/{g.get('geo', name)}_geo", "texture": f"{NS}:gun/uv/{g.get('texture', 'flintlocks')}",
        "hud": f"{NS}:gun/hud/{name}", "slot": f"{NS}:gun/slot/{name}",
        "animation": f"{NS}:{g.get('anim', name)}", "use_default_animation": "pistol" if g["type"] == "pistol" else "rifle",
        # (a pistol: held out in the one hand, the other free, drawn the size of a belt pistol beside the arm; Andy,
        # 2026-12-18: "rework the model so it is smaller and fits in one hand, right now the third person model holds it
        # with two". The hold is Jaymo's Powers' own, armory/TaczOneHand; without it TaCZ falls back to its default)
        "third_person_animation": ONE_HAND if g["type"] == "pistol" else "default",
        "transform": {"scale": {"thirdperson": [PISTOL_3P] * 3 if g["type"] == "pistol" else [0.55, 0.55, 0.55],
                                "ground": [PISTOL_GROUND] * 3 if g["type"] == "pistol" else [0.55, 0.55, 0.55],
                                "fixed": [0.9, 0.9, 0.9]}},
        **({} if g.get("no_flash") else {"muzzle_flash": {"texture": f"{NS}:flash/flintlock_flash",
                                                          "scale": g.get("flash", {"blunderbuss": 1.5, "flintlock_pistol": 0.9}.get(name, 1.2))}}),
        "iron_zoom": g["zoom"], "zoom_model_fov": 40,
        "sounds": {"draw": f"{NS}:flintlock/draw", "put_away": f"{NS}:flintlock/put_away",
                   "shoot": f"{NS}:flintlock/{snd}_shoot", "shoot_3p": f"{NS}:flintlock/{snd}_shoot_3p",
                   "dry_fire": f"{NS}:flintlock/dry_fire", "fire_select": f"{NS}:flintlock/half_cock",
                   "head_hit": f"{NS}:flintlock/head_hit", "flesh_hit": f"{NS}:flintlock/flesh_hit",
                   "melee_stock": f"{NS}:flintlock/ram", **sounds_more,
                   # (the early guns: their shot's report, played by the server when the charge takes, TaczGuns.gunSound)
                   **({"fire": f"{NS}:flintlock/{snd}_fire", "shoot_3p": f"{NS}:flintlock/{snd}_shoot"} if g.get("fire_sound") else {})},
    }


def dump(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


def save(path, img):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path, optimize=True)


def renders(name):
    """The pose sheet for Andy: idle, aimed, the shot (cock falling, spark, flash), spent, reload stages, third person."""
    g = GUNS[name]
    r = g["reload"][1] - 0.05
    s = r / 4.0
    spent = "static_idle@0+static_bolt_caught@0"
    rl = spent + "+reload_empty@"
    poses = [
        ("Idle at the hip (loaded: full cock, pan shut)", "fp:static_idle@0"),
        ("Aiming down the barrel", "aim:static_idle@0"),
        ("Held, seen from outside: right fist on the wrist, left under the forestock", "out:static_idle@0"),
        ("Lock, loaded: full cock, frizzen shut over the pan", "lock:static_idle@0"),
        ("Fire 0.015 s: the cock falls", f"lock:{spent}+shoot@0.015"),
        ("Fire 0.035 s: flint strikes, sparks, frizzen thrown open", f"lock:{spent}+shoot@0.035"),
        ("Fire 0.07 s: the pan flashes", f"lock:{spent}+shoot@0.07"),
        ("Fire 0.3 s: pan smoke, the lock spent", f"lock:{spent}+shoot@0.3"),
        ("Fire 0.08 s at the hip: flash and kick", f"fp:{spent}+shoot@0.08"),
        ("Reload: thumb to half-cock", f"out:{rl}{0.37 * s:.3f}"),
        ("Reload: biting the cartridge", f"out:{rl}{0.7 * s:.3f}"),
        ("Reload: priming the pan", f"out:{rl}{0.97 * s:.3f}"),
        ("Reload: gun on end, charge down the muzzle", f"out:{rl}{1.7 * s:.3f}"),
        ("Reload: ramrod drawn", f"out:{rl}{2.36 * s:.3f}"),
        ("Reload: ramming", f"out:{rl}{2.72 * s:.3f}"),
        ("Reload: ramming, first person", f"fp:{rl}{2.72 * s:.3f}"),
        ("Reload: back to the hip, full cock", f"out:{rl}{3.88 * s:.3f}"),
        ("Inspect: the lock turned up to you", "fp:inspect@1.0"),
        ("Third person (TaCZ's rifle pose; approximate)", "tp:static_idle@0"),
        ("On the ground", "ground:static_idle@0"),
        ("Right side", "side:static_idle@0"),
    ]
    kind = lock_kind(g["model"]()[1])
    if getattr(g["model"]()[1], "cyclebow", False) or getattr(g["model"]()[1], "crossbow", False):
        L, Lt = g["reload"][1] - 0.05, g["tactical"][1] - 0.05
        rt = "static_idle@0+reload_tactical@"
        poses = [
            ("Idle at the hip (spanned, a bolt on the rail, more behind it)", "fp:static_idle@0"),
            ("Aiming: the rear notch and the post on the prod", "aim:static_idle@0"),
            ("Held, seen from outside", "out:static_idle@0"),
            ("Fire 0.03 s: the bolt gone, the string forward", "out:static_idle@0+shoot@0.03"),
            ("Fire 0.48 s: the lever down, the next bolt coming", "out:static_idle@0+shoot@0.48"),
            ("Fire 0.75 s: spanned again, the next bolt on the rail", "out:static_idle@0+shoot@0.75"),
            ("Spent (slack, empty)", f"out:{spent}"),
            ("Reload from empty: a bolt from the pouch", f"out:{rl}{L * 0.18:.3f}"),
            ("Reload from empty: pressed in", f"out:{rl}{L * 0.3:.3f}"),
            ("Reload from empty: the third in", f"fp:{rl}{L * 0.7:.3f}"),
            ("Reload from empty: the lever pulled to span", f"out:{rl}{L * 0.85:.3f}"),
            ("Reload from empty: done", f"out:{rl}{L * 0.99:.3f}"),
            ("Topping up (tactical): a bolt in", f"out:{rt}{Lt * 0.45:.3f}"),
            ("Inspect: the drum (the box) turned up to you", "fp:inspect@1.2"),
            *([("Draw 0.2 s", f"out:draw@{g['draw'] * 0.55:.3f}"),
               ("Third person from the right: held out in the one hand", "tpr:static_idle@0")] if "draw" in g
              else [("Third person (TaCZ's rifle pose; approximate)", "tp:static_idle@0")]),
            ("On the ground", "ground:static_idle@0"),
            ("Right side (slack, as the model rests)", "side:static_idle@0"),
        ]
    elif kind == "match":
        poses = [
            ("Idle at the hip (loaded: serpentine up, match lit, pan covered)", "fp:static_idle@0"),
            ("Aiming: the notch on the tang and the blade at the muzzle", "aim:static_idle@0"),
            ("Held, seen from outside: right fist on the wrist, left under the forestock", "out:static_idle@0"),
            ("Lock, loaded: serpentine up, lit match in its jaws, the pan's cover shut", "lock:static_idle@0"),
            ("Fire 0.03 s: the lever squeezed, the serpentine swinging down", f"lock:{spent}+shoot@0.03"),
            ("Fire 0.06 s: the match in the pan, the priming flashes", f"lock:{spent}+shoot@0.06"),
            ("Fire 0.2 s: pan smoke", f"lock:{spent}+shoot@0.2"),
            ("Fire 0.5 s: the serpentine back up, the pan open and empty", f"lock:{spent}+shoot@0.5"),
            ("Fire 0.1 s at the hip", f"fp:{spent}+shoot@0.1"),
            ("Reload: serpentine lifted back, the match trimmed", f"out:{rl}{0.37 * s:.3f}"),
            ("Reload: the powder flask up by the lock", f"out:{rl}{0.7 * s:.3f}"),
            ("Reload: priming the pan", f"out:{rl}{0.97 * s:.3f}"),
            ("Reload: gun on end, powder and ball down the muzzle", f"out:{rl}{1.7 * s:.3f}"),
            ("Reload: ramrod drawn", f"out:{rl}{2.36 * s:.3f}"),
            ("Reload: ramming", f"out:{rl}{2.72 * s:.3f}"),
            ("Reload: ramming, first person", f"fp:{rl}{2.72 * s:.3f}"),
            ("Reload: back to the hip, serpentine set", f"out:{rl}{3.88 * s:.3f}"),
            ("Inspect: the lock turned up to you", "fp:inspect@1.0"),
            ("Third person (TaCZ's rifle pose; approximate)", "tp:static_idle@0"),
            ("On the ground", "ground:static_idle@0"),
            ("Right side", "side:static_idle@0"),
        ]
    elif kind == "touch":
        t = TOUCH_TIME
        poses = [
            ("Idle at the hip (loaded: priming on the touch-hole, match lit)", "fp:static_idle@0"),
            ("Aiming: no sights, just brought up under the eye", "aim:static_idle@0"),
            ("Held, seen from outside: right fist round the pole and the linstock, left under the socket", "out:static_idle@0"),
            ("Touch-hole, loaded: the priming heaped on it, the match over it", "lock:static_idle@0"),
            ("Fire 0.12 s: the match down on the touch-hole", f"lock:{spent}+shoot@0.12"),
            ("Fire 0.3 s: the priming sputters", f"lock:{spent}+shoot@0.3"),
            (f"Fire {t + 0.03:.2f} s: it takes, flashing up out of the hole", f"lock:{spent}+shoot@{t + 0.03:.3f}"),
            (f"Fire {t + 0.4:.2f} s: the match lifted away, smoke", f"lock:{spent}+shoot@{t + 0.4:.3f}"),
            ("Fire 0.3 s at the hip: match on the touch-hole", f"fp:{spent}+shoot@0.3"),
            (f"Fire {t + 0.06:.2f} s at the hip: the shot", f"fp:{spent}+shoot@{t + 0.06:.3f}"),
            ("Reload: the powder flask out", f"out:{rl}{0.7 * s:.3f}"),
            ("Reload: priming the touch-hole", f"out:{rl}{0.97 * s:.3f}"),
            ("Reload: muzzle up, powder and ball down it", f"out:{rl}{1.7 * s:.3f}"),
            ("Reload: ramrod drawn from its straps", f"out:{rl}{2.36 * s:.3f}"),
            ("Reload: ramming", f"out:{rl}{2.72 * s:.3f}"),
            ("Reload: ramming, first person", f"fp:{rl}{2.72 * s:.3f}"),
            ("Reload: back under the arm", f"out:{rl}{3.88 * s:.3f}"),
            ("Inspect: the touch-hole turned up to you", "fp:inspect@1.0"),
            ("Third person (TaCZ's rifle pose; approximate)", "tp:static_idle@0"),
            ("On the ground", "ground:static_idle@0"),
            ("Right side", "side:static_idle@0"),
        ]
    if g["type"] == "pistol" and "tactical" not in g:
        d, p = g["draw"], g["put_away"]
        held = "Held, seen from outside: right fist round the grip, the left hand down at the side"
        poses = [(held if lbl.startswith("Held") else lbl.replace("TaCZ's rifle pose", "held out in the one hand"), v)
                 for lbl, v in poses]
        poses += [
            (f"Draw {d * 0.2:.2f} s: up from the holster across the body", f"out:draw@{d * 0.2:.3f}"),
            (f"Draw {d * 0.55:.2f} s: swinging up to the hold", f"out:draw@{d * 0.55:.3f}"),
            (f"Draw {d * 0.55:.2f} s, first person", f"fp:draw@{d * 0.55:.3f}"),
            (f"Put away {p * 0.6:.2f} s: back down to the holster", f"out:{spent}+put_away@{p * 0.6:.3f}"),
            ("Aimed, seen from outside", "out:static_idle@0"),
            ("Third person from the right: held out in the one hand", "tpr:static_idle@0"),
            ("Spent at the hip (cock down, pan open)", f"fp:{spent}"),
        ]
        long = g["reload"][1] / TWIN_PACE - 0.05
        poses += [(f"Two pistols, this one loaded: {lbl}", f"fp:{spent}+reload_twin@{long * u:.3f}") for lbl, u in
                  (("the cartridge", 0.3), ("the frizzen shut", 0.37), ("ramming", 0.75))]
    elif "tactical" not in g and g["ammo"] != "blaze_charge":
        long = (g["reload"][1] / PRONE_PACE - 0.05) / 8.0
        poses += [(f"Reload lying down: {lbl}", f"fp:{spent}+reload_prone@{long * t:.3f}") for lbl, t in
                  (("passed back, the left pulls", 1.95), ("the left reaches past", 2.6), ("the muzzle at hand", 3.3), ("tipped over, charged", 4.0),
                   ("the ramrod drawn", 4.75), ("rammed", 5.4), ("passed out again", 7.1))]
    if g.get("melee_clips"):
        poses += [("Butt-stroke 0.22 s, first person", "fp:static_idle@0+melee_stock@0.22"),
                  ("Butt-stroke 0.22 s, seen from outside", "out:static_idle@0+melee_stock@0.22")]
    if g.get("blade"):
        poses += [("Thrust 0.08 s: drawn back", "out:static_idle@0+melee_push@0.08"),
                  ("Thrust 0.18 s: driven home, first person", "fp:static_idle@0+melee_push@0.18"),
                  ("Thrust 0.18 s, seen from outside", "out:static_idle@0+melee_push@0.18"),
                  ("Run-through 0.3 s: the lunge, first person", "fp:static_idle@0+melee_bayonet_1@0.3"),
                  ("Run-through 0.42 s: the blade twisted", "out:static_idle@0+melee_bayonet_1@0.42"),
                  ("Spent, the bayonet fixed (cock down, pan open)", f"fp:{spent}")]
    # (the close-up on the lock: the handgonne's on its touch-hole)
    tp.LOCK_CENTRE = (0.0, 12.0, -14.5) if kind == "touch" else (-1.5, 10.5, 1.5)
    disp = tp.load_json(os.path.join(A, "display", "guns", f"{name}_display.json"))
    geo = tp.Geo(os.path.join(A, "geo_models", "gun", f"{g.get('geo', name)}_geo.json"))
    tex = Image.open(os.path.join(A, "textures", "gun", "uv", f"{g.get('texture', 'flintlocks')}.png")).convert("RGBA")
    anims = tp.load_json(os.path.join(A, "animations", f"{g.get('anim', name)}.animation.json"))["animations"]
    scales = disp["transform"]["scale"]
    w, h = 640, 360
    cols = 3
    rows = (len(poses) + cols - 1) // cols
    sheet = Image.new("RGB", (w * cols, (h + 22) * rows), (28, 28, 32))
    dr = ImageDraw.Draw(sheet)
    for i, (label, spec) in enumerate(poses):
        view, layers = tp.parse(spec)
        pose = tp.build_pose(anims, layers)
        img = tp.render_view(geo, tex, pose, view, (w, h), float(disp["zoom_model_fov"]) if view == "aim" else 70.0, scales,
                             disp.get("third_person_animation", "default"))
        x, y = (i % cols) * w, (i // cols) * (h + 22)
        sheet.paste(img.convert("RGB"), (x, y + 22))
        dr.text((x + 8, y + 5), label, fill=(236, 236, 236))
    os.makedirs(ART, exist_ok=True)
    out = os.path.join(ART, f"{name}-poses.png")
    sheet.save(out, optimize=True)
    side = tp.render_view(geo, tex, tp.build_pose(anims, [("static_idle", 0)]), "side", (1200, 360))
    side.convert("RGB").save(os.path.join(ART, f"{name}-side.png"), optimize=True)
    return out


def metal_strip():
    """The seven bayonet muskets one above another (art/guns/tacz/musket_bayonet-metals.png): each drawn from its boxes
    in its own colours, the whole gun from the bayonet's point to the butt."""
    m, _ = musket_bayonet_model()
    w, h = 1200, 170
    sheet = Image.new("RGB", (w, (h + 22) * len(METALS)), (150, 164, 184))
    dr = ImageDraw.Draw(sheet)
    for i, metal in enumerate(METALS):
        img = side_view(m, (w, h), 12, base=metal_base(metal))
        sheet.paste(img, (0, i * (h + 22) + 22), img)
        dr.rectangle((0, i * (h + 22), w, i * (h + 22) + 21), fill=(28, 28, 32))
        dr.text((8, i * (h + 22) + 5), f"{NAMES['musket_bayonet_' + metal][0]}: the thrust hits for {METALS[metal][2]:g}",
                fill=(236, 236, 236))
    out = os.path.join(ART, "musket_bayonet-metals.png")
    sheet.save(out, optimize=True)
    return out


# Crafting, outside the gunpack (in our jar's data): WeaponMod's own musket, blunderbuss and shot recipes make ours when
# TaCZ is in (the same recipes, so nothing new to learn), and as WeaponMod made them when it isn't. A WeaponMod bullet
# (its flintlock pistol's) and a musket ball craft into each other.
DATA = os.path.join(ROOT, "src", "main", "resources", "data")
GUN_ITEM, AMMO_ITEM = "tacz:modern_kinetic_gun", "tacz:ammo"


def with_tacz(on):
    cond = {"condition": "fabric:all_mods_loaded", "values": ["tacz", "weaponmod"]}
    return [cond] if on else [{"condition": "fabric:all_mods_loaded", "values": ["weaponmod"]}, {"condition": "fabric:not", "value": cond}]


def gun_result(name):
    return {"id": GUN_ITEM, "components": {"minecraft:custom_data": {"GunId": f"{NS}:{name}", "GunFireMode": "SEMI",
                                                                      "GunCurrentAmmoCount": 0}}}


def ammo_result(name, count):
    # (TaCZ gives its ammo its index's stack size only when it sets the ammo id itself, so a crafted one needs it here
    # too, or it won't stack, nor with the ones TaCZ makes; armory/TaczGuns.flintlockAmmo does the same)
    return {"id": AMMO_ITEM, "count": count, "components": {"minecraft:custom_data": {"AmmoId": f"{NS}:{name}"},
                                                             "minecraft:max_stack_size": AMMO[name]["stack"]}}


def shaped(pattern, key, result, conds):
    return {"type": "minecraft:crafting_shaped", "category": "equipment", "pattern": pattern, "key": key, "result": result,
            "fabric:load_conditions": conds}


def recipes():
    out = {}
    wm = {"musket": (["X", "#"], {"X": "weaponmod:musket-ironpart", "#": "weaponmod:gun-stock"}),
          # (WeaponMod's own flintlock recipe, as it ships)
          "flintlock": (["XXH", " #O"], {"O": "#minecraft:planks", "#": "#c:rods/wooden", "X": "#c:ingots/iron",
                                         "H": "#c:tools/igniter"}),
          "blunderbuss": (["X", "#"], {"X": "weaponmod:blunder-ironpart", "#": "weaponmod:gun-stock"}),
          "shot": (["#", "X", "O"], {"#": "minecraft:gravel", "X": "minecraft:gunpowder", "O": "minecraft:paper"})}
    for name, (pattern, key) in wm.items():
        ours = ammo_result("shot", 8) if name == "shot" else gun_result("flintlock_pistol" if name == "flintlock" else name)
        theirs = {"id": f"weaponmod:{name}", "count": 8} if name == "shot" else {"id": f"weaponmod:{name}"}
        out[os.path.join("weaponmod", "recipe", f"{name}.json")] = shaped(pattern, key, ours, with_tacz(True))
        out[os.path.join(NS, "recipe", "flintlocks", f"weaponmod_{name}.json")] = shaped(pattern, key, theirs, with_tacz(False))
    out[os.path.join(NS, "recipe", "flintlocks", "musket_ball_from_bullet.json")] = {
        "type": "minecraft:crafting_shapeless", "category": "equipment", "ingredients": ["weaponmod:bullet"],
        "result": ammo_result("musket_ball", 1), "fabric:load_conditions": with_tacz(True)}
    out[os.path.join(NS, "recipe", "flintlocks", "bullet_from_musket_ball.json")] = {
        "type": "minecraft:crafting_shapeless", "category": "equipment",
        "ingredients": [{"fabric:type": "fabric:components", "base": AMMO_ITEM,
                         "components": {"minecraft:custom_data": {"AmmoId": f"{NS}:musket_ball"}}}],
        "result": {"id": "weaponmod:bullet"}, "fabric:load_conditions": with_tacz(True)}
    # the musketoon's balls: WeaponMod's cannonball (what Kingdoms' guards and its cannons use) crafts into ours, and back
    out[os.path.join(NS, "recipe", "flintlocks", "cannonball_from_weaponmod.json")] = {
        "type": "minecraft:crafting_shapeless", "category": "equipment", "ingredients": ["weaponmod:cannonball"],
        "result": ammo_result("cannonball", 1), "fabric:load_conditions": with_tacz(True)}
    out[os.path.join(NS, "recipe", "flintlocks", "weaponmod_cannonball_from_ours.json")] = {
        "type": "minecraft:crafting_shapeless", "category": "equipment",
        "ingredients": [{"fabric:type": "fabric:components", "base": AMMO_ITEM,
                         "components": {"minecraft:custom_data": {"AmmoId": f"{NS}:cannonball"}}}],
        "result": {"id": "weaponmod:cannonball"}, "fabric:load_conditions": with_tacz(True)}
    # A bayonet is fixed to our musket with a WeaponMod knife of its metal at a crafting grid (armory/FixBayonetRecipe,
    # which reads which gun it is from its custom data, a loaded gun staying loaded). WeaponMod's own bayonet recipes ask
    # for its musket, which TaCZ's replaces, so they stand only without TaCZ (as it ships them, but for this condition).
    out[os.path.join(NS, "recipe", "flintlocks", "fix_bayonet.json")] = {
        "type": f"{NS}:fix_bayonet", "fabric:load_conditions": with_tacz(True)}
    for metal in METALS:
        out[os.path.join("weaponmod", "recipe", f"musketbayonet.{metal}.json")] = {
            "type": "minecraft:crafting_shapeless", "category": "equipment",
            "ingredients": ["weaponmod:musket", f"weaponmod:knife.{metal}"], "result": {"id": f"weaponmod:musketbayonet.{metal}"},
            "fabric:load_conditions": [{"condition": "weaponmod:config_conditional", "weapon": "musket"},
                                       {"condition": "weaponmod:config_conditional", "weapon": "knife"},
                                       {"condition": "fabric:not", "value": {"condition": "fabric:all_mods_loaded", "values": ["tacz"]}}]}
    return out


def main(argv):
    no_sound = "--no-sound" in argv
    dump(os.path.join(PACK, "gunpack.meta.json"), {"namespace": NS})
    dump(os.path.join(A, "gunpack_info.json"), {"version": "2.0.0", "name": f"pack.{NS}.jaymos_flintlocks.name",
                                                "desc": f"pack.{NS}.jaymos_flintlocks.desc", "license": "Jaymo's Powers",
                                                "authors": ["Jaymo's Powers"], "date": "2026-12-06"})
    save(os.path.join(A, "textures", "gun", "uv", "flintlocks.png"), atlas())
    save(os.path.join(A, "textures", "flash", "flintlock_flash.png"), muzzle_flash())
    lang = {f"pack.{NS}.jaymos_flintlocks.name": "Jaymo's Flintlocks",
            f"pack.{NS}.jaymos_flintlocks.desc": "Black-powder guns for Jaymo's Powers."}
    for metal in METALS:
        save(os.path.join(A, "textures", "gun", "uv", f"flintlocks_{metal}.png"), atlas(metal_base(metal)))
    for palette, colours in PALETTES.items():
        save(os.path.join(A, "textures", "gun", "uv", f"flintlocks_{palette}.png"), atlas(colours))
    shared = set()
    for name, g in GUNS.items():
        m, s = g["model"]()
        save(os.path.join(A, "textures", "gun", "slot", f"{name}.png"), side_view(m, (64, 64), 2, base=gun_base(g)))
        save(os.path.join(A, "textures", "gun", "hud", f"{name}.png"), side_view(m, (384, 128), 6, (235, 235, 235, 230)))
        # (the bayonet muskets share one model and one set of animations)
        if g.get("geo", name) not in shared:
            shared.add(g.get("geo", name))
            dump(os.path.join(A, "geo_models", "gun", f"{g.get('geo', name)}_geo.json"), m.json())
            dump(os.path.join(A, "animations", f"{g.get('anim', name)}.animation.json"), animations(m, s, g))
        dump(os.path.join(A, "display", "guns", f"{name}_display.json"), display(name, g))
        dump(os.path.join(D, "index", "guns", f"{name}.json"), {"name": f"{NS}.gun.{name}.name", "display": f"{NS}:{name}_display",
                                                                "data": f"{NS}:{name}_data", "tooltip": f"{NS}.gun.{name}.desc",
                                                                "type": g["type"], "sort": 1})
        dump(os.path.join(D, "data", "guns", f"{name}_data.json"), gun_data(g))
        lang[f"{NS}.gun.{name}.name"], lang[f"{NS}.gun.{name}.desc"] = NAMES[name]
    for name, a in AMMO.items():
        save(os.path.join(A, "textures", "ammo", "slot", f"{name}.png"), ammo_icon(name))
        dump(os.path.join(A, "display", "ammo", f"{name}_display.json"), {"slot": f"{NS}:ammo/slot/{name}", "tracer_color": a["tracer"]})
        dump(os.path.join(D, "index", "ammo", f"{name}.json"), {"name": f"{NS}.ammo.{name}.name", "display": f"{NS}:{name}_display",
                                                                "stack_size": a["stack"], "sort": 1})
    lang[f"{NS}.ammo.musket_ball.name"] = "Musket Balls"
    lang[f"{NS}.ammo.shot.name"] = "Shot"
    lang[f"{NS}.ammo.cannonball.name"] = "Musketoon Balls"
    lang[f"{NS}.ammo.loose_ball.name"] = "Powder and Ball"
    lang[f"{NS}.ammo.blaze_charge.name"] = "Blaze Charge"
    lang[f"{NS}.ammo.bolt.name"] = "Bolts"
    dump(os.path.join(A, "lang", "en_us.json"), dict(sorted(lang.items())))
    for path, recipe in recipes().items():
        dump(os.path.join(DATA, path), recipe)
    if not no_sound:
        for name, make in SOUNDS.items():
            path = os.path.join(A, "tacz_sounds", "flintlock", f"{name}.ogg")
            os.makedirs(os.path.dirname(path), exist_ok=True)
            write_ogg(path, make())
    only = [a[len("--only="):].split(",") for a in argv if a.startswith("--only=")]
    for name in GUNS:
        if GUNS[name].get("metal") in (None, "iron") and (not only or name in only[0]):
            print(renders(name))
    if not only:
        print(metal_strip())


if __name__ == "__main__":
    main(sys.argv)

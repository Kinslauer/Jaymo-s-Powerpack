"""Jaymo's flintlocks as a TaCZ gunpack, all our own work (models, texture, sounds, animations): the musket, the
blunderbuss and the flintlock pistol so far (the bayonet musket, the musketoon, the handgonne, the arquebus and the Void
Armory's flintlocks follow in later patches, each added to GUNS here). TaCZ's default pack is CC BY-NC-ND: nothing of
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
    # what the shot shows, hidden in the stock at rest (moved out and grown by the shot's animation)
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
    head = s.fore_end - 4.0 if s.fore_end < -30 else s.fore_end - 3.0
    s.rod_head = head
    s.rod_len = s.rod_tail - head
    s.rod_y = 7.875
    m.bone("ramrod", "gun", (0.0, s.rod_y, head))
    m.box("ramrod", -0.25, 7.625, head, 0.25, 8.125, s.rod_tail, "gunmetal_dark")
    m.box("ramrod", -0.3125, 7.5625, head - 0.5, 0.3125, 8.1875, head, "gunmetal", grid=False)
    for f in (0.35, 0.75):
        z = q(round((s.fore_end + (-2.0 - s.fore_end) * f) * 8) / 8)
        m.box("furniture", -0.375, 7.5, z - 0.5, 0.375, 8.0, z + 0.5, "brass", INF)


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
    cz, cy = (2.0, 8.0) if getattr(s, "pistol", False) else (16.0, 7.0)
    m.bone("cartridge", "root", (0, cy, cz))
    m.box("cartridge", -0.375, cy - 0.75, cz - 0.5, 0.375, cy + 0.75, cz + 0.25, "paper")
    m.box("cartridge", -0.3125, cy + 0.75, cz - 0.4375, 0.3125, cy + 1.0, cz + 0.1875, "paper", grid=False)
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
LEFT_ARM_HIP = ([-0.18, 0.45, -1.0], [0.25, 0.9, 0.2])      # up from below, palm up under the forestock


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
    return (0.0, 7.0, 8.25), (0.0, 7.4, -13.0 if s.muzzle < -40 else -9.0)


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
    bones = {
        "righthand": {"rotation": [r4(x) for x in rr], "position": [r4(x) for x in rp], "scale": ARM_SCALE},
        "lefthand": {"rotation": [r4(x) for x in lr], "position": [r4(x) for x in lp], "scale": ARM_SCALE},
        "hammer": {"rotation": [COCK_FALL, 0, 0] if empty else [0, 0, 0]},
        "frizzen": {"rotation": [FRIZZEN_OPEN, 0, 0] if empty else [0, 0, 0]},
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


def shoot(kick):
    """Added on top of the held pose (static_bolt_caught takes over as the round goes: cock down, pan open), so the cock
    and frizzen are keyed from where full cock and a shut pan are, relative to that, back to nothing: the cock falls,
    strikes, the frizzen flies open, the spark showers into the pan and the priming flashes, then the kick."""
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


TILT_PAN, TILT_BORE, TILT_TOP = [0.12, -0.2, -0.5], [-0.35, 0.3, -1.0], [-0.7, 0.7, 0.25]
UP_MUZZLE, UP_BORE, UP_TOP = [0.04, 0.02, -0.58], [-0.06, 1.0, 0.1], [0.3, 0.0, -1.0]
MOUTH = [0.06, -0.15, -0.5]   # where the cartridge is bitten open: low in front of the face, so the arm stays clear


def reload(rig, s, length):
    """The whole drill, at {@code length} seconds (written for 4 s and scaled): see the module doc."""
    sc = length / 4.0

    def T(t):
        return r4(t * sc)

    m = rig
    rgrip, lgrip = grip_points(s)
    # where the gun goes, solved from where it should be seen (view space: x right, y up, -z ahead):
    # half-cocking and priming, the lock rolled up towards you at the lower right, the muzzle off to the left
    tilt_rot, tilt_pos = solve_gun(m.geo, m.base, PAN, TILT_PAN, TILT_BORE, TILT_TOP)
    # loading, the gun up on end in front of you, its muzzle just below your eyes, the lock side towards you
    up_rot, up_pos = solve_gun(m.geo, m.base, (0.0, BORE, s.muzzle), UP_MUZZLE, UP_BORE, UP_TOP)
    zero = [0, 0, 0]
    # ramrod moves (in the gun's frame): drawn clear of its pipes, turned head-down, rammed, and back
    out_z = -(s.rod_len + 1.0)
    bore_dy = BORE - s.rod_y
    ram_deep = s.rod_len - 2.0
    gun_keys = [
        (0.0, zero, zero), (T(0.35), tilt_rot, tilt_pos), (T(1.05), tilt_rot, tilt_pos), (T(1.45), up_rot, up_pos),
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
    pan = (PAN[0] - 0.5, PAN[1] + 0.25, PAN[2])
    hammer = (TUMBLER[0] - 0.25, TUMBLER[1] + 2.0, TUMBLER[2] + 0.5)
    mouth = MOUTH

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
        # cock: down from the shot, back to half-cock, then full cock at the end
        "hammer": {"rotation": keys([(0, [COCK_FALL, 0, 0]), (T(0.3), [COCK_FALL, 0, 0]), (T(0.38), [COCK_FALL - HALF_COCK, 0, 0]),
                                     (T(3.82), [COCK_FALL - HALF_COCK, 0, 0]), (T(3.9), [0, 0, 0])], False)},
        # frizzen: open from the shot, shut once the pan is primed
        "frizzen": {"rotation": keys([(0, [FRIZZEN_OPEN, 0, 0]), (T(1.02), [FRIZZEN_OPEN, 0, 0]), (T(1.1), [0, 0, 0])], False)},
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
    return {"animation_length": r4(length), "loop": "hold_on_last_frame", "bones": bones,
            "sound_effects": {f"{t:.4g}": {"effect": f"{NS}:flintlock/{n}"} for t, n in sorted(sounds.items())}}


def pistol_reload_hands(s, T, rgrip, hammer, pan, muzzle, rod_head, rod_grip, mouth):
    """The pistol's drill: the right fist keeps the grip throughout (the gun goes where the drill puts it); the left hand
    comes up from the side to half-cock, takes the cartridge from the pouch, bites it, primes the pan and shuts the
    frizzen, pours the charge down the muzzle, draws the rod and rams twice, stows it, full-cocks and drops away."""
    arm, r_in = PISTOL_RIGHT
    right = [(0.0, ("gun", rgrip), arm, r_in), (T(4.0), ("gun", rgrip), arm, r_in)]
    rest, rest_arm, rest_in = LEFT_REST
    thumb, thumb_in = [0.15, 0.35, -1.0], [0.0, 1.0, 0.3]
    rod, rod_in = [0.3, 0.9, -0.6], [0.6, 0.0, 0.8]
    ram, ram_in = [0.2, 0.7, -0.8], [0.6, 0.0, 0.8]
    left = [
        (0.0, rest, rest_arm, rest_in),
        (T(0.12), rest, rest_arm, rest_in),
        (T(0.28), ("gun", hammer), thumb, thumb_in),
        (T(0.4), ("gun", hammer), thumb, thumb_in),
        (T(0.5), [0.1, -0.55, -0.5], [0.3, 0.6, -0.6], [0.0, 0.5, 0.8]),
        (T(0.62), mouth, [0.35, 0.5, -0.6], [0.0, 0.3, 1.0]),
        (T(0.75), mouth, [0.35, 0.5, -0.6], [0.0, 0.3, 1.0]),
        (T(0.9), ("gun", pan), [0.3, 0.3, -1.0], [0.0, 1.0, 0.3]),
        (T(1.0), ("gun", pan), [0.3, 0.3, -1.0], [0.0, 1.0, 0.3]),
        (T(1.08), ("gun", (pan[0], pan[1] + 1.0, pan[2] - 0.5)), [0.3, 0.3, -1.0], [0.0, 1.0, 0.3]),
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
    lock_r, lock_p = solve_gun(rig.geo, rig.base, PAN, [0.1, -0.16, -0.5], [-0.45, 0.2, -1.0], [-0.75, 0.6, 0.3])
    look_r, look_p = solve_gun(rig.geo, rig.base, PAN, [0.08, -0.15, -0.48], [-0.5, 0.25, -1.0], [-0.6, 0.75, 0.25])
    side_r, side_p = solve_gun(rig.geo, rig.base, PAN, [0.0, -0.2, -0.55], [-0.15, 0.05, -1.0], [0.3, 1.0, 0.0])
    drill = Drill(rig, 2.6, [(0.0, zero, zero), (0.45, lock_r, lock_p), (1.6, look_r, look_p), (2.1, side_r, side_p),
                             (2.6, zero, zero)])
    rgrip, lgrip = grip_points(s)
    cock = (TUMBLER[0] - 0.25, TUMBLER[1] + 2.0, TUMBLER[2] + 0.5)
    r_in, l_in = [-0.6, 0.75, 0.0], LEFT_ARM_HIP[1]
    # the right thumb goes up to try the cock, then back to the wrist; the left hand stays under the forestock
    drill.right = [(0.0, ("gun", rgrip), RIGHT_ARM_HIP[0], r_in), (0.8, ("gun", rgrip), RIGHT_ARM_HIP[0], r_in),
                   (0.95, ("gun", cock), [-0.3, 0.05, -1.0], r_in), (1.15, ("gun", cock), [-0.3, 0.05, -1.0], r_in),
                   (1.35, ("gun", rgrip), RIGHT_ARM_HIP[0], r_in), (2.6, ("gun", rgrip), RIGHT_ARM_HIP[0], r_in)]
    drill.left = [(0.0, ("gun", lgrip), LEFT_ARM_HIP[0], l_in), (2.6, ("gun", lgrip), LEFT_ARM_HIP[0], l_in)] if lgrip else []
    if pistol(s):
        # the pistol: the right fist keeps the grip, the left thumb comes up from the side to try the cock
        arm, p_in = PISTOL_RIGHT
        rest, rest_arm, rest_in = LEFT_REST
        thumb, thumb_in = [0.15, 0.35, -1.0], [0.0, 1.0, 0.3]
        drill.right = [(0.0, ("gun", rgrip), arm, p_in), (2.6, ("gun", rgrip), arm, p_in)]
        drill.left = [(0.0, rest, rest_arm, rest_in), (0.75, rest, rest_arm, rest_in), (0.95, ("gun", cock), thumb, thumb_in),
                      (1.15, ("gun", cock), thumb, thumb_in), (1.4, rest, rest_arm, rest_in), (2.6, rest, rest_arm, rest_in)]
    hammer = [COCK_FALL, 0, 0] if empty else [0, 0, 0]
    frizzen = [FRIZZEN_OPEN, 0, 0] if empty else [0, 0, 0]
    return {"animation_length": 2.6, "loop": "hold_on_last_frame", "bones": {
        **drill.bones(),
        "hammer": {"rotation": keys([(0, hammer), (1.0, hammer), (1.06, [hammer[0] - 4, 0, 0]), (1.14, hammer)], False)},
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


def animations(model, s, g):
    rig = Rig(model)
    idle = {"animation_length": 0.05, "bones": idle_bones(rig, s, False)}
    spent = {"animation_length": 0.05, "bones": idle_bones(rig, s, True)}
    anims = {"static_idle": idle, "static_bolt_caught": spent, "shoot": shoot(g["kick"]),
             "reload_empty": reload(rig, s, g["reload"][1] - 0.05), "inspect": inspect(rig, s, False),
             "inspect_empty": inspect(rig, s, True)}
    if g.get("melee_clips"):
        anims.update(melee_clips(rig, s, g.get("blade", False)))
    if pistol(s):
        anims["draw"] = holster(rig, s, g["draw"], True)
        anims["put_away"] = holster(rig, s, g["put_away"], False)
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
}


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
        "falloff": [(32, 20), (56, 14), ("infinite", 9)], "speed": 150, "gravity": 0.22,
        "reload": (2.9, 3.2), "inacc": (4.5, 6, 3, 2, 0.6), "recoil": (5.5, 1.2), "weight": 4.0, "kick": 1.0,
        "aim_time": 0.3, "zoom": 1.5, "sound": "musket",
    },
    "blunderbuss": {
        "model": blunderbuss_model, "type": "shotgun", "ammo": "shot", "pellets": 10, "damage": 4,
        "falloff": [(8, 4), (16, 2.5), ("infinite", 0.75)], "speed": 90, "gravity": 0.3,
        "reload": (2.7, 3.0), "inacc": (9, 10, 8, 7, 6.5), "recoil": (7.5, 2.0), "weight": 3.6, "kick": 1.35,
        "aim_time": 0.25, "zoom": 1.2, "sound": "blunderbuss",
    },
    # WeaponMod's flintlock pistol: its bullet is the musket's less 10 (its config's default), so a ball of 10. Drawn and
    # put away in a quarter second and less, for the four-pistol string (armory/FlintlockString).
    "flintlock_pistol": {
        "model": pistol_model, "type": "pistol", "ammo": "musket_ball", "pellets": 1, "damage": 10,
        "falloff": [(16, 10), (32, 7), ("infinite", 4)], "speed": 110, "gravity": 0.25,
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
AMMO = {"musket_ball": {"stack": 16, "tracer": "#FFE2B0"}, "shot": {"stack": 24, "tracer": "#FFE2B0"},
        "cannonball": {"stack": 8, "tracer": "#FFE2B0"}}
NAMES = {"musket": ("Musket", "A long smoothbore flintlock: one ball, a long reload, and a hard hit."),
         "blunderbuss": ("Blunderbuss", "A brass flintlock with a bell mouth: a fistful of shot, deadly up close."),
         "flintlock_pistol": ("Flintlock Pistol", "A belt pistol: one ball, quick to draw. Carry four, and fire them one after another."),
         "musketoon": ("Musketoon", "A short, fat flintlock that throws a cannonball: a slow load, a heavy kick, and a hole where it lands.")}
for _metal in METALS:
    NAMES[f"musket_bayonet_{_metal}"] = (f"{_metal.capitalize()} Bayonet Musket",
                                         "A musket with a blade fixed at its muzzle: fire once, then fight with the steel.")


def gun_data(g):
    inacc = dict(zip(("stand", "move", "sneak", "lie", "aim"), g["inacc"]))
    return {
        "ammo": f"{NS}:{g['ammo']}", "ammo_amount": 1, "extended_mag_ammo_amount": [1, 1, 1], "bolt": "open_bolt",
        "rpm": 60, "fire_mode": ["semi"],
        "bullet": {"life": g.get("life", 1.0), "bullet_amount": g["pellets"], "damage": g["damage"], "tracer_count_interval": 0,
                   "extra_damage": {"armor_ignore": 0.2, "head_shot_multiplier": 1.6, "damage_adjust": [
                       {"distance": d, "damage": v} for d, v in g["falloff"]]},
                   "speed": g["speed"], "gravity": g["gravity"], "knockback": g.get("knockback", 0.6), "friction": 0.03,
                   "ignite": False, "pierce": 1},
        "reload": {"type": "magazine", "feed": {"empty": g["reload"][0]}, "cooldown": {"empty": g["reload"][1]}},
        "draw_time": g.get("draw", 0.6), "put_away_time": g.get("put_away", 0.45), "aim_time": g["aim_time"], "sprint_time": 0.3,
        "weight": g["weight"], "movement_speed": {"base": 0.0, "aim": -0.3, "reload": -0.25},
        "crawl_recoil_multiplier": 0.5, "recoil": recoil(*g["recoil"]), "inaccuracy": inacc,
        "melee": g.get("melee") or {"distance": 3, "cooldown": 1.2, "default": {"animation_type": "melee_stock", "distance": 0,
                                                                              "range_angle": 30, "damage": 4, "knockback": 0.8,
                                                                              "prep": 0.1}},
        "allow_attachment_types": [],
    }


def display(name, g):
    snd = g["sound"]
    sounds_more = {"melee_push": f"{NS}:flintlock/bayonet_thrust", "melee_bayonet": f"{NS}:flintlock/bayonet_thrust"} if g.get("blade") else {}
    return {
        "model": f"{NS}:gun/{g.get('geo', name)}_geo", "texture": f"{NS}:gun/uv/{g.get('texture', 'flintlocks')}",
        "hud": f"{NS}:gun/hud/{name}", "slot": f"{NS}:gun/slot/{name}",
        "animation": f"{NS}:{g.get('anim', name)}", "use_default_animation": "pistol" if g["type"] == "pistol" else "rifle",
        "third_person_animation": "default",
        "transform": {"scale": {"thirdperson": [0.55, 0.55, 0.55], "ground": [0.55, 0.55, 0.55], "fixed": [0.9, 0.9, 0.9]}},
        "muzzle_flash": {"texture": f"{NS}:flash/flintlock_flash", "scale": g.get("flash", {"blunderbuss": 1.5, "flintlock_pistol": 0.9}.get(name, 1.2))},
        "iron_zoom": g["zoom"], "zoom_model_fov": 40,
        "sounds": {"draw": f"{NS}:flintlock/draw", "put_away": f"{NS}:flintlock/put_away",
                   "shoot": f"{NS}:flintlock/{snd}_shoot", "shoot_3p": f"{NS}:flintlock/{snd}_shoot_3p",
                   "dry_fire": f"{NS}:flintlock/dry_fire", "fire_select": f"{NS}:flintlock/half_cock",
                   "head_hit": f"{NS}:flintlock/head_hit", "flesh_hit": f"{NS}:flintlock/flesh_hit",
                   "melee_stock": f"{NS}:flintlock/ram", **sounds_more},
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
    if g["type"] == "pistol":
        d, p = g["draw"], g["put_away"]
        held = "Held, seen from outside: right fist round the grip, the left hand down at the side"
        poses = [(held if lbl.startswith("Held") else lbl.replace("TaCZ's rifle pose", "TaCZ's default pose"), v)
                 for lbl, v in poses]
        poses += [
            (f"Draw {d * 0.2:.2f} s: up from the holster across the body", f"out:draw@{d * 0.2:.3f}"),
            (f"Draw {d * 0.55:.2f} s: swinging up to the hold", f"out:draw@{d * 0.55:.3f}"),
            (f"Draw {d * 0.55:.2f} s, first person", f"fp:draw@{d * 0.55:.3f}"),
            (f"Put away {p * 0.6:.2f} s: back down to the holster", f"out:{spent}+put_away@{p * 0.6:.3f}"),
            ("Aimed, seen from outside", "out:static_idle@0"),
            ("Spent at the hip (cock down, pan open)", f"fp:{spent}"),
        ]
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
        img = tp.render_view(geo, tex, pose, view, (w, h), float(disp["zoom_model_fov"]) if view == "aim" else 70.0, scales)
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
    shared = set()
    for name, g in GUNS.items():
        m, s = g["model"]()
        base = metal_base(g["metal"]) if "metal" in g else BASE
        save(os.path.join(A, "textures", "gun", "slot", f"{name}.png"), side_view(m, (64, 64), 2, base=base))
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
    dump(os.path.join(A, "lang", "en_us.json"), dict(sorted(lang.items())))
    for path, recipe in recipes().items():
        dump(os.path.join(DATA, path), recipe)
    if not no_sound:
        for name, make in SOUNDS.items():
            path = os.path.join(A, "tacz_sounds", "flintlock", f"{name}.ogg")
            os.makedirs(os.path.dirname(path), exist_ok=True)
            write_ogg(path, make())
    for name in GUNS:
        if GUNS[name].get("metal") in (None, "iron"):
            print(renders(name))
    print(metal_strip())


if __name__ == "__main__":
    main(sys.argv)

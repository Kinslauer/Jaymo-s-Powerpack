"""Makes the eye of Longbone, the world that was thought dead (com.jaymospowers.power.zfighter.farshore.wakes.LongboneEye): its GeckoLib
model, skin and glow. The lids are the same hide as the hill round it, so shut it's only a hump in the ground. The gaze, the lids and the
breath are moved by the client's LongboneEyeRenderer. All of it is ours. Run from the repository root:

    py -3 tools/gen_longbone_eye.py            (writes the files)
    py -3 tools/gen_longbone_eye.py look out.png [longbone_eye[:animation[:time]] ...]   (draws it, to look at)
"""
import os
import sys

sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_shore_beasts as g  # noqa: E402
from gen_shore_beasts import ramp, rx  # noqa: E402

g.BEASTS.clear()
g.SKINS.update({
    # (packed mud, coarse dirt and brown wool: what the hide of the land is made of)
    "hide": (ramp("4A3226 5E4030 74503A 8A6248 A07656"), "shag"),
    "rim": (ramp("5A1A1C 7A2626 9A3632 B84C44 D26A5C"), "smooth"),
    "wet": (ramp("B8A88C CEBFA2 E2D6BC F0E8D4 FBF6EA"), "smooth"),
    "vein": (ramp("8E3A34 A64A40 BC5E50 CC7462 DA8C78"), "smooth"),
    "ring_dark": (ramp("3A1408 56200C 723012 8C421A A65626"), "bark"),
    "ring_light": (ramp("C05A10 DC7A1C F09A30 FFBC50 FFDC88"), "glow"),
    "deep": (ramp("050304 080506 0C0708 100A0A 150D0C"), "smooth"),
    "shine": (ramp("E8E0D0 F0EADC F8F4EA FFFDF6 FFFFFF"), "glow"),
})

# (its middle: the client turns the ball and both lids round this)
MID, R = 20, 24
b = g.beast("longbone_eye", "Longbone", (9.0, 8.2), ("74503A", "F09A30"))
b.bone("root", None, (0, 0, 0))


def box(x, y, z, w, h, d, skin):
    """A box by its middle, measured from the middle of the eye."""
    return (x - w / 2, MID + y - h / 2, z - d / 2, w, h, d, skin)


b.bone("ball", "root", (0, MID, 0),
       box(0, 0, 0, 28, 28, 46, "wet"), box(0, 0, 0, 40, 36, 28, "wet"), box(0, 0, 0, 46, 28, 28, "wet"), box(0, 0, 0, 28, 44, 27, "wet"),
       box(0, 0, 0, 40, 26, 39, "wet"), box(0, 0, 0, 26, 37, 38, "wet"),
       # what runs in from the corners
       box(-14.5, 3, -19.4, 9, 1, 1, "vein"), box(-16, -5, -19.4, 6, 1, 1, "vein"), box(15, -2, -19.4, 8, 1, 1, "vein"), box(14.5, 6, -19.4, 7, 1, 1, "vein"),
       # the iris, ring in ring, and a slit of a pupil
       box(0, 0, -23.4, 22, 16, 1.6, "ring_dark"), box(0, 0, -23.4, 16, 22, 1.6, "ring_dark"), box(0, 0, -23.8, 16, 12, 2, "ring_light"), box(0, 0, -23.8, 12, 16, 2, "ring_light"),
       box(0, 0, -24.4, 5, 14, 2, "deep"), box(0, 0, -24.4, 7, 8, 2, "deep"), box(-4.5, 5, -25, 3, 3, 1.6, "shine"))


def lid(name, first, count, up):
    """A lid: strips of hide laid round the ball from its edge back, each a slice of the same round."""
    b.bone(name, "root", (0, MID, 0))
    for i in range(count):
        turn = first + up * 17.0 * i
        cubes = [box(0, 0, -25.8, 28, 9.8, 4.6, "hide"), box(-17.4, 0, -21.6, 8, 9.4, 7, "hide"), box(17.4, 0, -21.6, 8, 9.4, 7, "hide"),
                 box(-23, 0, -13, 5, 6, 14, "hide"), box(23, 0, -13, 5, 6, 14, "hide")]
        if i == 0:
            cubes.append(box(0, -up * 4.2, -25.4, 26, 1.8, 4.6, "rim"))
            # lashes, more like roots
            cubes += [box(x, -up * 4.6, -28.6, 1.6, 1.6, 5, "bone") for x in (-10, -3, 5, 11)]
        b.bone("%s%d" % (name, i), name, (0, MID, 0), *cubes, rot=(-turn, 0, 0))


lid("upper", 6.0, 6, 1)
lid("lower", -12.5, 4, -1)
# (never played: how far each goes, to look at here. The same turns are in the renderer)
b.anim("open", 1.0, True, 1, upper=rx(lambda t: -56), lower=rx(lambda t: 27))
b.anim("half", 1.0, True, 1, upper=rx(lambda t: -22), lower=rx(lambda t: 10))


def main():
    geo, anims, img, glow = g.make(b)
    g.write(f"{g.ASSETS}/geckolib/models/entity/{b.name}.geo.json", geo)
    g.write(f"{g.ASSETS}/geckolib/animations/entity/{b.name}.animation.json", anims)
    img.save(f"{g.ASSETS}/textures/entity/{b.name}.png")
    glow.save(f"{g.ASSETS}/textures/entity/{b.name}_glowmask.png")
    print(b.name, img.size, sum(len(v["cubes"]) for v in b.bones.values()), "boxes,", len(b.bones), "bones")


if __name__ == "__main__":
    if len(sys.argv) > 2 and sys.argv[1] == "look":
        g.look(os.path.abspath(sys.argv[2]), sys.argv[3:])
    else:
        main()

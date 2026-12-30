"""The costume generator's shared parts: shades, painters, cubes, layout, painting, the Java and the preview.
See tools/gen_costume_models.py."""
import math
import os


from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
TEX = os.path.join(ROOT, "src", "main", "resources", "assets", "jaymospowers", "textures", "entity", "costume")
JAVA = os.path.join(ROOT, "src", "client", "java", "com", "jaymospowers", "client", "costume", "CostumeMesh.java")

UV = 128          # the LayerDefinition's texture size (UV units)
DENSITY = 2       # texels per UV unit (and per model pixel)
SHEET = UV * DENSITY
SUIT_GROW = 0.35  # CostumeModels.SUIT_GROW

P, S, T, F = "primary", "secondary", "trim", "fixed"
PASSES = (P, S, T, F)

# ---- shades ---------------------------------------------------------------------------------------------------------
# Dyed passes are greyscale (the dye multiplies them); these are the steps cloth is drawn in.
HI, LIT, MID, SHADE, DARK, DEEP = 250, 234, 214, 184, 150, 112


def mix(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


def ramp(hexs, warm=(255, 236, 200), cool=(30, 34, 60)):
    """Five fixed colours, hue-shifted: shadows lean cool, light leans warm (0 darkest .. 4 lightest)."""
    base = tuple(int(hexs[i:i + 2], 16) for i in (0, 2, 4))
    return [mix(base, cool, 0.5), mix(base, cool, 0.25), base, mix(base, warm, 0.2), mix(base, warm, 0.42)]


LEATHER = ramp("6a4630")
DARK_LEATHER = ramp("3e2a1e")
STEEL = ramp("9aa2ab", (255, 255, 255), (18, 22, 38))
DARK_STEEL = ramp("4b525d", (220, 228, 240), (10, 12, 24))
BRASS = ramp("b8913f", (255, 246, 205), (70, 40, 20))
LINEN = ramp("cfc6b2")
MAIL = ramp("8a9099", (240, 244, 250), (14, 16, 28))
WEBBING = ramp("45443a")
LENS = ramp("e6edf5", (255, 255, 255), (60, 70, 90))
BLACK_CLOTH = ramp("26272d", (180, 186, 200), (6, 6, 14))


def d(channel, v):
    """A dyed texel."""
    return (channel, max(0, min(255, int(v))))


def f(colour):
    """An undyed texel."""
    return (F, colour)


SIDES = ("front", "back", "left", "right")


# ---- painters: (face, x, y, w, h) in texels -> (pass, grey or colour), or None for nothing --------------------------

def over(*painters):
    """The first painter that has something for a texel wins: details over a base."""
    def paint(face, x, y, w, h):
        for p in painters:
            c = p(face, x, y, w, h)
            if c is not None:
                return c
        return None
    return paint


def cloth(ch, base=MID, hem=True, lit_top=True, folds=0, fold_faces=("front", "back")):
    """Dyed cloth: lit along the top, a shaded hem, deliberate folds (a crease with its lit edge beside it)."""
    def paint(face, x, y, w, h):
        if face == "top":
            return d(ch, base + 20)
        if face == "bottom":
            return d(ch, base - 70)
        v = base
        if lit_top and y == 0:
            v = base + 18
        if hem and y == h - 1:
            v = base - 40
        if folds and face in fold_faces and w > 4:
            k = (x + folds // 2) % folds
            if k == 0:
                v -= 34
            elif k == 1:
                v += 14
        return d(ch, v)
    return paint


def quilt(ch, base=MID, every=4, vertical=False):
    """Padded cloth sewn in channels: a sunk stitch line, a lit puff just past it, shade before the next."""
    def paint(face, x, y, w, h):
        if face in ("top", "bottom"):
            return d(ch, base + (16 if face == "top" else -60))
        k = (x if vertical else y) % every
        if k == 0:
            return d(ch, base - 52)
        if k == 1:
            return d(ch, base + 22)
        if k == every - 1:
            return d(ch, base - 18)
        return d(ch, base)
    return paint


def hard(r, ch=None, inset=0):
    """A hard surface (plate, a buckle, a boot's sole): lit rim top and left, dark rim bottom and right."""
    def c(i):
        return f(r[i]) if ch is None else d(ch, (DEEP, DARK, MID, LIT, HI)[i])

    def paint(face, x, y, w, h):
        if face == "top":
            return c(4)
        if face == "bottom":
            return c(0)
        if (x <= inset and y <= inset) or (y == 0):
            return c(4) if y == 0 and x <= inset else c(3)
        if x <= inset:
            return c(3)
        if x >= w - 1 - inset or y >= h - 1 - inset:
            return c(1)
        return c(2)
    return paint


def leather(r=LEATHER, stitch=True):
    """Leather: a lit top edge, a dark lower edge, a stitch line a texel in from each long edge."""
    def paint(face, x, y, w, h):
        if face == "top":
            return f(r[3])
        if face == "bottom":
            return f(r[0])
        if y == 0:
            return f(r[3])
        if y == h - 1:
            return f(r[1])
        if stitch and h > 4 and y in (1, h - 2) and x % 2 == 0:
            return f(r[4] if y == 1 else r[1])
        return f(r[2])
    return paint


def mail(face, x, y, w, h):
    """Riveted mail: rows of rings, each row offset, a lit upper arc and a dark gap below it."""
    if face == "top":
        return f(MAIL[3])
    if face == "bottom":
        return f(MAIL[0])
    row = y % 2
    if row == 0:
        return f(MAIL[4] if (x + y // 2) % 2 == 0 else MAIL[2])
    return f(MAIL[0] if (x + y // 2) % 2 == 0 else MAIL[1])


def rows(r, painter_or_colour):
    """A painter that applies on the rows in r (a callable on (y, h)) only."""
    def paint(face, x, y, w, h):
        if face in SIDES and r(y, h):
            return painter_or_colour(face, x, y, w, h) if callable(painter_or_colour) else painter_or_colour
        return None
    return paint


def solid(c):
    return lambda face, x, y, w, h: c


# ---- zones: whole garments drawn as layered pieces, the shading worked out from what lies over what --------------------
# A zone painter answers (pass, value, layer) for a texel: value a grey (dyed passes) or a ramp (a list of five colours,
# undyed), layer how high that piece sits (a belt over the cloth, a buckle over the belt). The shading is drawn from it,
# never random: a piece's top row is lit and its lower row shaded where it stands over what's next to it, and what lies
# under it is shaded just below its lower edge (light from above), lighter left edges, darker right ones.

LIFT, LIP, UNDER, CAST, SIDE_LIT, SIDE_DARK = 18, -22, -30, -26, 8, -14


def zones(fn):
    def at(face, x, y, w, h):
        if 0 <= x < w and 0 <= y < h:
            return fn(face, x, y, w, h)
        return None

    def paint(face, x, y, w, h):
        z = at(face, x, y, w, h)
        if z is None:
            return None
        ch, v, layer = z
        delta = 0
        if face in SIDES:
            up = at(face, x, y - 1, w, h)
            down = at(face, x, y + 1, w, h)
            if up is not None and up[2] < layer or (up is None and y == 0 and layer > 0):
                delta += LIFT
            elif up is not None and up[2] > layer:
                delta += CAST
            if down is not None and down[2] < layer:
                delta += LIP
            left = at(face, x - 1, y, w, h)
            right = at(face, x + 1, y, w, h)
            if left is not None and left[2] < layer:
                delta += SIDE_LIT
            if right is not None and right[2] < layer:
                delta += SIDE_DARK
        elif face == "top":
            delta += 16
        else:
            delta -= 40
        if isinstance(v, list):
            k = 2 + (2 if delta >= 30 else 1 if delta >= 12 else 0) - (2 if delta <= -40 else 1 if delta <= -12 else 0)
            return (ch, v[max(0, min(4, k))])
        return d(ch, v + delta)
    return paint


# ---- cubes ----------------------------------------------------------------------------------------------------------

class Cube:
    def __init__(self, bone, pos, size, paint, grow=0.0, group=None, base=None, uv=None):
        for s in size:
            assert abs(s * DENSITY - round(s * DENSITY)) < 1e-6, (bone, pos, size)
        self.bone, self.pos, self.size, self.paint, self.grow, self.group = bone, pos, size, paint, grow, group
        # base: which of the skin's parts this box covers whole when it's solid (CostumeCover), or None
        self.base = base
        self.uv = uv


class Group:
    """Cubes hung off a bone together, about their own pivot (model space) and turned (degrees x, y, z). With a parent
    group, hung off that one instead (a chain of strips: each bends from the one above)."""
    def __init__(self, name, pivot, rot=(0, 0, 0), parent=None):
        self.name, self.pivot, self.rot, self.parent = name, pivot, rot, parent

    def path(self):
        """The names from the bone down to this group."""
        return (self.parent.path() if self.parent else ()) + (self.name,)


def pivots(slim):
    """Each bone's pivot in model space, as PlayerModel.createMesh has them."""
    ay = 2.5 if slim else 2.0
    return {"head": (0, 0, 0), "body": (0, 0, 0), "right_arm": (-5, ay, 0), "left_arm": (5, ay, 0),
            "right_leg": (-1.9, 12, 0), "left_leg": (1.9, 12, 0)}


def arm(slim, right, x, y, z, w, h, dd, paint, grow=0.0, group=None, base=None):
    """An arm cube authored for the wide arm on the wearer's right (x from -8 at the outside to -4 at the shoulder);
    narrowed for a slim arm (its outside edge moves in a pixel) and mirrored to the left."""
    aw = 3 if slim else 4
    if slim:
        # widths past the inner edge shrink by the pixel the slim arm lacks; x is measured from the inner edge (-4)
        inner = -4.0
        x0, x1 = x, x + w
        k = aw / 4.0
        x0, x1 = inner + (x0 - inner) * k, inner + (x1 - inner) * k
        x0, x1 = round(x0 * 2) / 2, round(x1 * 2) / 2
        if x1 - x0 < 0.5:
            x1 = x0 + 0.5
        x, w = x0, x1 - x0
        y += 0.5
    if not right:
        x = -(x + w)
    return Cube("right_arm" if right else "left_arm", (x, y, z), (w, h, dd), paint, grow, group,
                ("right_arm" if right else "left_arm") if base else None)


def legs(x, y, z, w, h, dd, paint, grow=0.0, mirror_paint=None):
    """A leg cube authored on the right leg (x from -3.9 outside to 0.1 inside), and its mirror on the left."""
    return [Cube("right_leg", (x, y, z), (w, h, dd), paint, grow),
            Cube("left_leg", (-(x + w), y, z), (w, h, dd), mirror_paint or paint, grow)]


def arms(slim, x, y, z, w, h, dd, paint, grow=0.0, left_paint=None):
    return [arm(slim, True, x, y, z, w, h, dd, paint, grow), arm(slim, False, x, y, z, w, h, dd, left_paint or paint, grow)]


# MCA's bust (CostumeModels.BUST_*): a box on the body, placed by Worn.bust; painted from the torso's chest rows
BUST_POS, BUST_SIZE = (-3.25, -1.25, -1.5), (6, 3, 3)
BUST = "breasts"  # CostumeBody.BUST


def bust(torso):
    """The bust over MCA's, painted from the chest of the torso's front (rows 4-6, a pixel in from each side)."""
    def paint(face, x, y, w, h):
        tw, th = 8 * DENSITY, 12 * DENSITY
        tx = min(tw - 1, x + DENSITY)
        ty = min(th - 1, (y if face in SIDES else 0) + 4 * DENSITY)
        return torso("front", tx, ty, tw, th)
    return Cube("body", BUST_POS, BUST_SIZE, paint, SUIT_GROW, Group(BUST, (0, 0, 0)))


def base_suit(slim, torso, sleeve, leg, sleeve_left=None, leg_left=None):
    """The suit's own boxes over the skin's (body, arms, legs, each grown like the old suit), and the bust."""
    cubes = [Cube("body", (-4, 0, -2), (8, 12, 4), torso, SUIT_GROW, base="body"), bust(torso)]
    for right in (True, False):
        cubes.append(arm(slim, right, -8, 0, -2, 4, 12, 4, sleeve if right else (sleeve_left or sleeve), SUIT_GROW, base=True))
    for right in (True, False):
        x = -3.9 if right else -0.1
        cubes.append(Cube("right_leg" if right else "left_leg", (x, 12, -2), (4, 12, 4), leg if right else (leg_left or leg),
                          SUIT_GROW, base="right_leg" if right else "left_leg"))
    return cubes


# ---- layout and painting ----------------------------------------------------------------------------------------------

def regions(c):
    """A cube's faces on the sheet (texels): name -> (x, y, w, h), as Minecraft lays out a box's UV."""
    u, v = c.uv
    w, h, dd = (s * DENSITY for s in c.size)
    u, v = u * DENSITY, v * DENSITY
    r = lambda a: int(round(a))
    return {"top": (r(u + dd), r(v), r(w), r(dd)), "bottom": (r(u + dd + w), r(v), r(w), r(dd)),
            "right": (r(u), r(v + dd), r(dd), r(h)), "front": (r(u + dd), r(v + dd), r(w), r(h)),
            "left": (r(u + dd + w), r(v + dd), r(dd), r(h)), "back": (r(u + dd + w + dd), r(v + dd), r(w), r(h))}


def pack(cubes, uv=(UV, UV)):
    """Shelf-packs the cubes' nets into the UV space (whole UV units); cubes with a set uv keep it."""
    order = sorted((c for c in cubes if c.uv is None), key=lambda c: -(c.size[2] + c.size[1]))
    x = y = shelf = 0
    for c in order:
        cw = math.ceil(2 * (c.size[0] + c.size[2]))
        ch = math.ceil(c.size[2] + c.size[1])
        if x + cw > uv[0]:
            x, y, shelf = 0, y + shelf, 0
        c.uv = (x, y)
        x += cw
        shelf = max(shelf, ch)
    assert y + shelf <= uv[1], "the sheet is full"


def paint(cubes, uv=(UV, UV)):
    images = {p: Image.new("RGBA", (uv[0] * DENSITY, uv[1] * DENSITY), (0, 0, 0, 0)) for p in PASSES}
    for c in cubes:
        for face, (fx, fy, fw, fh) in regions(c).items():
            for y in range(fh):
                for x in range(fw):
                    got = c.paint(face, x, y, fw, fh)
                    if got is None:
                        continue
                    which, value = got
                    rgb = (value, value, value) if isinstance(value, int) else value
                    images[which].putpixel((fx + x, fy + y), rgb + (255,))
    return images


def used(images):
    """The bits of the passes that have anything on them."""
    return sum(1 << i for i, p in enumerate(PASSES) if images[p].getbbox() is not None)


def save(images, kind, name, keep=0):
    """Writes the passes that have anything on them, and those in keep (the bits a piece's other arm width uses, so every
    pass the game draws has a sheet), and removes stale ones; answers the bits written."""
    used = 0
    os.makedirs(os.path.join(TEX, kind), exist_ok=True)
    for i, p in enumerate(PASSES):
        path = os.path.join(TEX, kind, f"{name}_{p}.png")
        if images[p].getbbox() is None and not keep >> i & 1:
            if os.path.exists(path):
                os.remove(path)
            continue
        used |= 1 << i
        images[p].save(path)
    return used


COVER_BITS = {"body": 1, "right_arm": 2, "left_arm": 4, "right_leg": 8, "left_leg": 16}  # CostumeCover's


def coverage(cubes, images):
    """Which of the skin's parts the suit covers whole (CostumeCover): a base box with no gap on any face, in any pass."""
    bits = 0
    for c in cubes:
        if c.base is None:
            continue
        whole = True
        for face, (fx, fy, fw, fh) in regions(c).items():
            for y in range(fh):
                for x in range(fw):
                    if not any(images[p].getpixel((fx + x, fy + y))[3] for p in PASSES):
                        whole = False
                        break
                if not whole:
                    break
            if not whole:
                break
        if whole:
            bits |= COVER_BITS[c.base]
    return bits


# ---- the Java ----------------------------------------------------------------------------------------------------------

def jf(v):
    s = ("%.4f" % v).rstrip("0").rstrip(".")
    if s in ("-0", ""):
        s = "0"
    return s + "F"


def java_method(method, cubes, slim, uv=(UV, UV)):
    piv = pivots(slim)
    lines = [f"\tprivate static LayerDefinition {method}() {{",
             f"\t\tMeshDefinition mesh = PlayerModel.createMesh(CubeDeformation.NONE, {'true' if slim else 'false'});",
             "\t\tPartDefinition root = mesh.getRoot();",
             "\t\troot.clearRecursively();"]
    # cubes without a group go one to a part; a group's cubes share one part about the group's pivot
    groups, n = {}, 0
    for c in cubes:
        key = c.group.path() if c.group else None
        if key is None:
            bx, by, bz = piv[c.bone]
            x, y, z = c.pos
            lines.append(f'\t\troot.getChild("{c.bone}").addOrReplaceChild("u{n}", CubeListBuilder.create().texOffs({c.uv[0]}, {c.uv[1]})'
                         f'.addBox({jf(x - bx)}, {jf(y - by)}, {jf(z - bz)}, {jf(c.size[0])}, {jf(c.size[1])}, {jf(c.size[2])}, '
                         f'new CubeDeformation({jf(c.grow)})), PartPose.ZERO);')
            n += 1
        else:
            groups.setdefault((c.bone, key), []).append(c)
    for (bone, path), members in groups.items():
        g, name = members[0].group, path[-1]
        bx, by, bz = g.parent.pivot if g.parent else piv[bone]
        above = "".join(f'.getChild("{n}")' for n in path[:-1])
        gx, gy, gz = g.pivot
        boxes = "".join(f".texOffs({c.uv[0]}, {c.uv[1]}).addBox({jf(c.pos[0] - gx)}, {jf(c.pos[1] - gy)}, {jf(c.pos[2] - gz)}, "
                        f"{jf(c.size[0])}, {jf(c.size[1])}, {jf(c.size[2])}, new CubeDeformation({jf(c.grow)}))" for c in members)
        rx, ry, rz = (math.radians(a) for a in g.rot)
        lines.append(f'\t\troot.getChild("{bone}"){above}.addOrReplaceChild("{name}", CubeListBuilder.create(){boxes},')
        if bone == "body" and not g.parent and (gx, gy, gz) == (0, 0, 0) and g.rot == (0, 0, 0):
            lines[-1] += " PartPose.ZERO);"
        else:
            lines.append(f"\t\t\tPartPose.offsetAndRotation({jf(gx - bx)}, {jf(gy - by)}, {jf(gz - bz)}, {jf(rx)}, {jf(ry)}, {jf(rz)}));")
    lines.append(f"\t\treturn LayerDefinition.create(mesh, {uv[0]}, {uv[1]});")
    lines.append("\t}")
    return lines


def camel(name, slim=False):
    parts = name.split("_")
    return parts[0] + "".join(p.title() for p in parts[1:]) + ("Slim" if slim else "")


def switch(signature, doc, cases, default):
    out = [f"\t/** {doc} */", f"\t{signature} {{", "\t\treturn switch (" + signature.split("(")[1].split()[1].rstrip(",)") + ") {"]
    for k, v in cases:
        out.append(f"\t\t\tcase {k} -> {v};")
    out += [f"\t\t\tdefault -> {default};", "\t\t};", "\t}", ""]
    return out


def write_java(t):
    """t: the tables (suits, masks: name -> method names; suit/mask/cape passes; covers wide and slim; kit passes)."""
    out = ["package com.jaymospowers.client.costume;", "",
           "import com.jaymospowers.costume.CostumeDesign;",
           "import net.minecraft.client.model.geom.PartPose;",
           "import net.minecraft.client.model.geom.builders.CubeDeformation;",
           "import net.minecraft.client.model.geom.builders.CubeListBuilder;",
           "import net.minecraft.client.model.geom.builders.LayerDefinition;",
           "import net.minecraft.client.model.geom.builders.MeshDefinition;",
           "import net.minecraft.client.model.geom.builders.PartDefinition;",
           "import net.minecraft.client.model.player.PlayerModel;",
           "import org.jspecify.annotations.Nullable;", "",
           "/**",
           " * GENERATED by tools/gen_costume_models.py (tools/costume_gen): don't edit by hand (change the cubes there and run it",
           " * again). The costume pieces drawn from their own cubes on a 128-unit sheet painted at 256 pixels, each in up to four",
           " * passes ({@link #passes}: primary, secondary, trim, and the undyed one), and which passes the capes and the suit",
           " * editor's pieces have.",
           " */",
           "public final class CostumeMesh {",
           "\t/** The passes, as bits of {@link #passes}: the primary dye, the secondary, the trim colour, undyed. */",
           "\tpublic static final int PRIMARY = 1, SECONDARY = 2, TRIM = 4, FIXED = 8;", "",
           "\tprivate CostumeMesh() {", "\t}", ""]
    out += switch("static @Nullable LayerDefinition suit(CostumeDesign.Cut cut, boolean slim)",
                  "A generated cut's model, or null for any other cut.",
                  [(n.upper(), f"slim ? {camel(n, True)}() : {camel(n)}()") for n in t["suits"]], "null")
    out += switch("static @Nullable LayerDefinition mask(CostumeDesign.Mask mask)",
                  "A generated head piece's model, or null for any other.",
                  [(n.upper(), f"{camel(n)}()") for n in t["masks"]], "null")
    out += switch("public static int passes(CostumeDesign.Cut cut)", "Which passes a generated cut has (bits), or 0 for any other.",
                  [(n.upper(), b) for n, b in t["suit_passes"].items()], "0")
    out += switch("public static int passes(CostumeDesign.Mask mask)", "Which passes a generated head piece has (bits), or 0 for any other.",
                  [(n.upper(), b) for n, b in t["mask_passes"].items()], "0")
    out += switch("public static int passes(CostumeDesign.Cape cape)", "Which passes a cape's sheets have (bits), or 0 for one not drawn here.",
                  [(n.upper(), b) for n, b in t["cape_passes"].items()], "0")
    out += switch("public static int kitPasses(String key)",
                  "Which passes a suit editor piece has (bits), by its CostumeModels.kitKey without any _slim, or 0.",
                  [(f'"{k}"', b) for k, b in t["kit_passes"].items()], "0")
    out += ["\t/**",
            "\t * Which of the skin's parts a generated cut covers whole at a stage of tearing (0 whole .. 3 shredded, CostumeWear),",
            "\t * as CostumeCover's bits (body 1, right arm 2, left arm 4, right leg 8, left leg 16), or -1 for a cut not drawn here",
            "\t * (CostumeCover reads its textures).",
            "\t */",
            "\tpublic static int covers(CostumeDesign.Cut cut, boolean slim, int stage) {",
            "\t\tint[] wide, thin;",
            "\t\tswitch (cut) {"]
    for n in t["suits"]:
        a, b = t["covers"][n]
        out.append(f"\t\t\tcase {n.upper()} -> {{")
        out.append(f"\t\t\t\twide = new int[] {{{', '.join(map(str, a))}}};")
        out.append(f"\t\t\t\tthin = new int[] {{{', '.join(map(str, b))}}};")
        out.append("\t\t\t}")
    out += ["\t\t\tdefault -> {", "\t\t\t\treturn -1;", "\t\t\t}", "\t\t}",
            "\t\treturn (slim ? thin : wide)[Math.max(0, Math.min(3, stage))];", "\t}"]
    for m in t["methods"]:
        out.append("")
        out += m
    out.append("}")
    with open(JAVA, "w", newline="\n") as fh:
        fh.write("\n".join(out) + "\n")


# ---- preview -----------------------------------------------------------------------------------------------------------

def preview(built, looks, out):
    """Every piece from three sides, sampled from the written sheets through the same face layout the game uses."""
    LIGHT = (-0.45, -0.75, -0.5)
    ln = math.sqrt(sum(v * v for v in LIGHT))
    LIGHT = tuple(v / ln for v in LIGHT)
    skin = (196, 140, 106)

    def body(slim):
        """The bare player under it, for the parts a piece leaves showing."""
        def face_paint(face, x, y, w, h):
            if face == "front" and y in (8, 9) and x in (4, 5, 10, 11):
                return (F, (245, 245, 245) if x in (4, 11) else (60, 50, 90))
            if face == "top" or (face != "front" and y < 4) or face == "back":
                return (F, (74, 52, 36))
            return (F, skin)
        aw = 3 if slim else 4
        out = [Cube("head", (-4, -8, -4), (8, 8, 8), face_paint)]
        return out

    def sampler(images, c, tints):
        reg = regions(c)

        def s(face, tx, ty):
            fx, fy, fw, fh = reg[face]
            px, py = fx + min(fw - 1, tx), fy + min(fh - 1, ty)
            for p in PASSES:
                im = images.get(p)
                if im is None:
                    continue
                r, g, b, a = im.getpixel((px, py))
                if a:
                    t = tints[p]
                    return (r * t[0] // 255, g * t[1] // 255, b * t[2] // 255)
            return None
        return s

    def corners(c, piv):
        g = c.grow
        x0, y0, z0 = (c.pos[i] - g for i in range(3))
        x1, y1, z1 = (c.pos[i] + c.size[i] + g for i in range(3))
        L = lambda a, b, t: a + (b - a) * t
        # (u, v) on each face's texture -> model point; u from the face's first column, v from its top row
        return {
            "front": (lambda u, v: (L(x0, x1, u), L(y0, y1, v), z0), (0, 0, -1)),
            "back": (lambda u, v: (L(x1, x0, u), L(y0, y1, v), z1), (0, 0, 1)),
            "right": (lambda u, v: (x0, L(y0, y1, v), L(z1, z0, u)), (-1, 0, 0)),
            "left": (lambda u, v: (x1, L(y0, y1, v), L(z0, z1, u)), (1, 0, 0)),
            "top": (lambda u, v: (L(x0, x1, u), y0, L(z1, z0, v)), (0, -1, 0)),
            "bottom": (lambda u, v: (L(x0, x1, u), y1, L(z1, z0, v)), (0, 1, 0)),
        }

    def turn(p, c):
        g = c.group
        while g is not None:
            x, y, z = (p[i] - g.pivot[i] for i in range(3))
            rx, ry, rz = (math.radians(a) for a in g.rot)
            # (x, then y, then z, as ModelPart turns a part)
            y, z = y * math.cos(rx) - z * math.sin(rx), y * math.sin(rx) + z * math.cos(rx)
            x, z = x * math.cos(ry) + z * math.sin(ry), -x * math.sin(ry) + z * math.cos(ry)
            x, y = x * math.cos(rz) - y * math.sin(rz), x * math.sin(rz) + y * math.cos(rz)
            p = (x + g.pivot[0], y + g.pivot[1], z + g.pivot[2])
            g = g.parent
        return p

    def render(pieces, yaw, size=(300, 340), scale=7.4):
        yr, pr = math.radians(yaw), math.radians(-12)
        quads = []
        for c, sample in pieces:
            fx = corners(c, None)
            reg = regions(c)
            for face, (at, n) in fx.items():
                vx, vz = n[0] * math.cos(yr) - n[2] * math.sin(yr), n[0] * math.sin(yr) + n[2] * math.cos(yr)
                vy, vz = n[1] * math.cos(pr) - vz * math.sin(pr), n[1] * math.sin(pr) + vz * math.cos(pr)
                if vz > 0.02:
                    continue
                lit = max(0.0, -sum(n[i] * LIGHT[i] for i in range(3)))
                shade = 0.55 + 0.45 * lit
                _, _, fw, fh = reg[face]
                for ty in range(fh):
                    for tx in range(fw):
                        col = sample(face, tx, ty)
                        if col is None:
                            continue
                        pts = []
                        for u, v in ((tx, ty), (tx + 1, ty), (tx + 1, ty + 1), (tx, ty + 1)):
                            x, y, z = turn(at(u / fw, v / fh), c)
                            x, z = x * math.cos(yr) - z * math.sin(yr), x * math.sin(yr) + z * math.cos(yr)
                            y, z = y * math.cos(pr) - z * math.sin(pr), y * math.sin(pr) + z * math.cos(pr)
                            pts.append((x, y, z))
                        quads.append((sum(p[2] for p in pts) / 4, pts, tuple(int(ch * shade) for ch in col)))
        quads.sort(key=lambda q: -q[0])
        img = Image.new("RGBA", size, (0, 0, 0, 0))
        dr = ImageDraw.Draw(img)
        ox, oy = size[0] / 2, size[1] * 0.36
        for _, pts, col in quads:
            dr.polygon([(ox + p[0] * scale, oy + p[1] * scale) for p in pts], fill=col + (255,), outline=col + (255,))
        return img

    views = (-38, 38, 152)
    cw, ch = 300, 340
    sheet = Image.new("RGB", (cw * len(views), ch * len(looks)), (228, 231, 236))
    for r, (suit, mask, tints) in enumerate(looks):
        pieces = []
        for kind, name in (("suit", suit), ("mask", mask)):
            if name is None:
                continue
            cubes = built[(kind, name)]
            images = {}
            for p in PASSES:
                path = os.path.join(TEX, kind, f"{name}_{p}.png")
                if os.path.exists(path):
                    images[p] = Image.open(path).convert("RGBA")
            for c in cubes:
                if c.group is None or c.group.name != BUST:  # shown only over MCA's bust
                    pieces.append((c, sampler(images, c, tints)))
        head = body(False)[0]
        head.uv = (0, 0)
        hp = head.paint
        pieces.insert(0, (head, lambda face, tx, ty, hp=hp, head=head: hp(face, tx, ty, *regions(head)[face][2:])[1]))
        for col, yaw in enumerate(views):
            panel = Image.new("RGBA", (cw, ch), ((233, 236, 240) if (r + col) % 2 == 0 else (222, 226, 231)) + (255,))
            panel.alpha_composite(render(pieces, yaw))
            sheet.paste(panel.convert("RGB"), (col * cw, r * ch))
        ImageDraw.Draw(sheet).text((8, r * ch + 6), f"{suit} + {mask}", fill=(30, 32, 40))
    # (big sheets: one row per look)
    sheet.save(out)
    print(out)



# ---- tears (CostumeWear): where each sheet rips, stage by stage ------------------------------------------------------
# One <piece>_tears.png per sheet: each texel's red channel is TEAR_STEP times the stage at which it rips (1 frayed,
# 2 torn, 3 shredded), 0 where it never does; its green channel is 255 where the texel is on a box over the skin (a
# base box), whose rips open onto the cloth's dark inside instead of a gap (CostumeTears), so the skin stays hidden
# under the whole part and can't clip through it in motion (CostumeCover). Only cloth rips (the dyed passes); leather, steel, brass and mail never
# do. The rips are fixed shapes at fixed places, never speckle: small notches at hems, elbows, knees and the shoulder
# seams first, then larger rips across a face, then more and wider.

TEAR_STEP = 60
# the stage from which a rip is a hole (CostumeTears): frayed rips are drawn as frayed cloth, not yet open
OPEN = 2


def stable(*parts):
    """A small stable hash (Python's own changes between runs)."""
    h = 2166136261
    for c in "|".join(str(p) for p in parts):
        h = (h ^ ord(c)) * 16777619 & 0xFFFFFFFF
    return h


def rip_sites(c, face, w, h):
    """The rips on one face of a cube: (x, y, half width, half height, stage)."""
    sites = []
    key = (c.bone, c.pos, c.size, face)
    if w < 4 or h < 4:
        return sites
    # stage 1: notches along the hem, a few texels deep, and at an elbow or knee and the shoulder seam on the limbs
    for i, x in enumerate(range(2 + stable(*key, "hem") % 5, w - 1, 7)):
        sites.append((x, h - 1, 1 + (i % 2), 1 + stable(*key, "hd", i) % 2, 1))
    if c.base in ("right_arm", "left_arm", "right_leg", "left_leg") and face in SIDES:
        sites.append((w // 2 + (stable(*key, "j") % 3) - 1, h * 2 // 3 - (4 if "arm" in c.base else 6), 1, 1, 1))
        if "arm" in c.base and face in ("left", "right"):
            sites.append((w // 2, 1, 2, 1, 1))  # the shoulder seam opens
    # stage 2: a larger rip across the face (and the hem's notches run deeper)
    if w >= 6 and h >= 8:
        x = 2 + stable(*key, "r2x") % max(1, w - 4)
        y = 3 + stable(*key, "r2y") % max(1, h - 7)
        sites.append((x, y, 2 + stable(*key, "r2w") % 2, 1 + stable(*key, "r2h") % 2, 2))
        for x in range(4 + stable(*key, "hem2") % 4, w - 1, 7):
            sites.append((x, h - 2, 2, 2, 2))
    # stage 3: shredded: more rips, wider
    if w >= 6 and h >= 6:
        for k in range(2):
            x = 1 + stable(*key, "r3x", k) % max(1, w - 2)
            y = 2 + stable(*key, "r3y", k) % max(1, h - 4)
            sites.append((x, y, 2 + k, 2, 3))
    return sites


def tear_mask(cubes, images, uv=(UV, UV)):
    """The tear sheet for a piece painted into images; None if nothing of it is cloth."""
    out = Image.new("RGBA", (uv[0] * DENSITY, uv[1] * DENSITY), (0, 0, 0, 0))
    dyed = (P, S, T)
    any_cloth = False
    for c in cubes:
        if c.group is not None and c.group.name == BUST:
            continue
        for face, (fx, fy, fw, fh) in regions(c).items():
            if face not in SIDES:
                continue
            sites = rip_sites(c, face, fw, fh)
            for y in range(fh):
                for x in range(fw):
                    px, py = fx + x, fy + y
                    if not any(images[p].getpixel((px, py))[3] for p in dyed):
                        continue
                    any_cloth = True
                    stage = 0
                    for sx, sy, rx, ry, st in sites:
                        # a diamond, its edge made jagged by a fixed step pattern
                        jag = ((x * 7 + y * 3) % 3) * 0.25
                        if abs(x - sx) / (rx + 0.5) + abs(y - sy) / (ry + 0.5) <= 1.0 + jag:
                            stage = st if stage == 0 else min(stage, st)
                    if stage:
                        out.putpixel((px, py), (stage * TEAR_STEP, 255 if c.base is not None else 0, 0, 255))
    return out if any_cloth else None


def save_tears(mask, kind, name):
    path = os.path.join(TEX, kind, f"{name}_tears.png")
    if mask is None or mask.getbbox() is None:
        if os.path.exists(path):
            os.remove(path)
        return False
    mask.save(path)
    return True


def coverage_torn(cubes, images, mask, stage):
    """coverage() with what has ripped by stage cut away. A rip in a base box opens onto the cloth's dark inside, not a
    gap (tear_mask's green), so it never uncovers the skin: a torn costume covers what it did whole."""
    if mask is None or stage < OPEN:
        return coverage(cubes, images)
    bits = 0
    for c in cubes:
        if c.base is None:
            continue
        whole = True
        for face, (fx, fy, fw, fh) in regions(c).items():
            for y in range(fh):
                for x in range(fw):
                    px, py = fx + x, fy + y
                    m = mask.getpixel((px, py))
                    torn = m[3] and m[0] // TEAR_STEP <= stage and not m[1]
                    if torn or not any(images[p].getpixel((px, py))[3] for p in PASSES):
                        whole = False
                        break
                if not whole:
                    break
            if not whole:
                break
        if whole:
            bits |= COVER_BITS[c.base]
    return bits

"""Space pod texture and cube table: the entity's 256x128 skin, and the cubes in PodModel.

Andy (2026-11-29): the pod in the world is the ship its icon shows (Master484's 16x16 Ship Collection, CC0;
tools/open_art), not Alex's Caves' submarine. Seen from above the icon is a white hull with a blue windscreen at the nose
and an engine pod either side, each with a yellow band, held out on dark struts. Here it is in the round, lying flat with
its nose forward: a hull of white panels round a cockpit, a stepped glass canopy over the seat (it tilts open on a hinge
behind the pilot's head), the two engine pods, a tail fin, a thruster bell at the stern and a mast with a beacon lamp.

The pod is still built from slots (PodPart), and every piece that can come off is its own named part: the keel (the
belly, landing skids, the struts out to the engine pods, the seat and the panel), three fins (the right and left engine
pods and the tail fin), the bell (the stern thruster), the tank (the hull's brass core, seen when the panels are off),
four hull plates (the nose, the right side, the stern, the left side), the canopy and the mast. A damaged plate also
draws its gash; a damaged canopy only its lower step. A finished pod also draws mast_lit (the beacon lamp), and a mended
one a brass band on its skids for each grade (grade_1..3).

Sizes are pixels (16 to the block). Heights are above the pod's feet; x is the pod's right, z its front. The script packs
every cube's six faces onto the sheet, paints them, and rewrites the table between the markers in PodModel.java (so
change the shape here). Run from the repository root: python -I tools/gen_pod.py
"""
import random
from PIL import Image, ImageDraw

OUT = "src/main/resources/assets/jaymospowers/textures/entity/space_pod.png"
JAVA = "src/client/java/com/jaymospowers/client/power/zfighter/pod/PodModel.java"
random.seed(1809)
SHEET_W, SHEET_H = 256, 128

# the icon's palette: dark frame, white hull, yellow engine bands, blue glass; brass and red for the core and the modules
IRON = (82, 84, 92)
BRASS = (176, 134, 62)
BONE = (214, 216, 220)
GLASS = (92, 132, 232)
RED = (170, 46, 40)
SCORCH = (58, 46, 40)
BEACON = (255, 226, 110)
BAND = (240, 222, 40)

# (part, material, x, h0, z, w, h, d)
CUBES = [
    # the keel: the belly, two landing skids on four legs, the struts out to the engine pods, the seat and the panel
    ("keel", "iron", -8, 3, -18, 16, 2, 36),
    ("keel", "iron", -8, 0, -14, 2, 1, 28),
    ("keel", "iron", 6, 0, -14, 2, 1, 28),
    ("keel", "iron", -8, 1, 8, 2, 2, 2), ("keel", "iron", 6, 1, 8, 2, 2, 2),
    ("keel", "iron", -8, 1, -12, 2, 2, 2), ("keel", "iron", 6, 1, -12, 2, 2, 2),
    ("keel", "iron", 10, 8, -6, 2, 3, 10), ("keel", "iron", -12, 8, -6, 2, 3, 10),
    ("keel", "iron", -4, 5, 2, 8, 5, 8),
    ("keel", "iron", -4, 10, 0, 8, 8, 2),
    ("keel", "iron", -6, 10, 15, 12, 4, 2),
    # the engine pods (the right one is fin_r): a white body, a yellow band round its middle, dark caps fore and aft
    ("fin_r", "hull", 12, 6, -12, 6, 7, 26),
    ("fin_r", "band", 11.5, 5.5, -2, 7, 8, 4),
    ("fin_r", "iron", 12.5, 6.5, 14, 5, 6, 2),
    ("fin_r", "iron", 12.5, 6.5, -14, 5, 6, 2),
    ("fin_l", "hull", -18, 6, -12, 6, 7, 26),
    ("fin_l", "band", -18.5, 5.5, -2, 7, 8, 4),
    ("fin_l", "iron", -17.5, 6.5, 14, 5, 6, 2),
    ("fin_l", "iron", -17.5, 6.5, -14, 5, 6, 2),
    # the tail fin, on a foot on the stern deck
    ("fin_b", "hull", -1, 19, -20, 2, 10, 8),
    ("fin_b", "iron", -2, 18, -20, 4, 1, 9),
    # the stern thruster
    ("bell", "brass", -5, 6, -22, 10, 10, 2),
    ("bell", "iron", -3, 8, -24, 6, 6, 2),
    # the hull's core behind the cockpit
    ("tank", "brass_band", -7, 5, -17, 14, 11, 16),
    # the hull: the nose, the two sides, the stern with the deck over the core
    ("plate_f", "bone_front", -8, 5, 18, 16, 11, 4),
    ("plate_f", "hull", -5, 7, 22, 10, 7, 3),
    ("plate_r", "bone_right", 8, 4, -18, 2, 14, 36),
    ("plate_b", "bone_back", -8, 5, -20, 16, 13, 2),
    ("plate_b", "hull", -8, 16, -18, 16, 2, 16),
    ("plate_l", "bone_left", -10, 4, -18, 2, 14, 36),
    ("gash_f", "scorch", -3, 8, 21.5, 6, 5, 1),
    ("gash_b", "scorch", 1, 8, -20.5, 5, 6, 1),
    ("gash_r", "scorch", 9.5, 7, -4, 1, 6, 8),
    ("gash_l", "scorch", -10.5, 9, 2, 1, 6, 8),
    # the canopy over the seat: a low step over the cockpit's walls, a higher one over the pilot's head (hinged at the back, z -2)
    ("canopy_low", "glass", -8, 18, -2, 16, 6, 20),
    ("canopy", "glass", -8, 18, -2, 16, 6, 20),
    ("canopy", "glass", -6, 24, 0, 12, 7, 14),
    # the mast on the stern deck, right of the tail fin, with its cap
    ("mast", "iron", 4, 18, -15, 2, 8, 2),
    ("mast", "brass", 3, 26, -16, 4, 1, 4),
    # the beacon lamp above the mast cap: drawn (full bright) only once a hammer has finished the pod
    ("mast_lit", "beacon", 4, 27, -15, 2, 2, 2),
    # a brass band round each skid for every grade a pod was mended (grade_1 is the lowest); drawn with the keel
    ("grade_1", "brass", -8.5, -0.5, 4, 3, 2, 2), ("grade_1", "brass", 5.5, -0.5, 4, 3, 2, 2),
    ("grade_2", "brass", -8.5, -0.5, 0, 3, 2, 2), ("grade_2", "brass", 5.5, -0.5, 0, 3, 2, 2),
    ("grade_3", "brass", -8.5, -0.5, -4, 3, 2, 2), ("grade_3", "brass", 5.5, -0.5, -4, 3, 2, 2),
    # the fitted modules, each drawn at a socket on the engine pods or the stern deck (PodRenderer moves them to the socket)
    ("mod_hold", "iron", -3, 0, -2, 6, 4, 4),
    ("mod_seat", "brass", -2, 0, -2, 4, 5, 4),
    ("mod_extra_tank", "brass_band", -2, 0, -2, 4, 8, 4),
    ("mod_kick_stage", "brass", -2, 0, -2, 4, 3, 4), ("mod_kick_stage", "iron", -1, 3, -1, 2, 2, 2),
    ("mod_scanner", "iron", -1, 0, -1, 2, 4, 2), ("mod_scanner", "beacon", -2, 4, -2, 4, 1, 4),
    ("mod_ki_cannon", "iron", -2, 0, -2, 4, 4, 4), ("mod_ki_cannon", "red", -1, 4, -1, 2, 3, 2),
    ("mod_shield", "iron", -2, 0, -1, 4, 7, 2), ("mod_shield", "brass", -1, 7, -1, 2, 1, 2),
    ("mod_mining_beam", "iron", -2, 0, -2, 4, 3, 4), ("mod_mining_beam", "red", -1, 3, -1, 2, 4, 2),
    ("mod_tow_line", "brass", -1, 0, -1, 2, 6, 2), ("mod_tow_line", "iron", -2, 6, -2, 4, 2, 4),
    ("mod_waydial_drive", "iron", -1, 0, -1, 2, 4, 2), ("mod_waydial_drive", "brass", -2, 4, -2, 4, 3, 4), ("mod_waydial_drive", "beacon", -2, 7, -2, 4, 1, 4),
]


def shade(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c)


def noisy(c, spread=0.06):
    return shade(c, random.uniform(1 - spread, 1 + spread)) + (255,)


def face(img, x, y, w, h, c, edge=True):
    for i in range(w):
        for j in range(h):
            col = noisy(c)
            if edge and (i == 0 or j == 0 or i == w - 1 or j == h - 1):
                col = shade(c, 0.78) + (255,)
            img.putpixel((x + i, y + j), col)


MATERIALS = {
    "iron": IRON, "brass": BRASS, "brass_band": BRASS, "bone": BONE, "bone_front": BONE, "bone_right": BONE,
    "bone_back": BONE, "bone_left": BONE,
    "glass": GLASS, "scorch": SCORCH, "beacon": BEACON, "red": RED, "hull": BONE, "band": BAND,
}


def ceil(v):
    return int(-(-v // 1))


def footprint(cube):
    _, _, _, _, _, w, h, d = cube
    return 2 * ceil(d) + 2 * ceil(w), ceil(d) + ceil(h)


def family(mat):
    return "bone" if mat.startswith("bone") else mat


def key_of(c):
    """Cubes of the same size and look share one area of the sheet (the left fin is the right fin, the back plate the front)."""
    mat = c[1] if c[1] in ("bone_back", "bone_left") else family(c[1])
    return (mat, ceil(c[5]), ceil(c[6]), ceil(c[7]))


def pack():
    spots = {}
    x = y = shelf = 0
    for c in sorted(CUBES, key=lambda c: -footprint(c)[1]):
        key = key_of(c)
        if key in spots:
            continue
        fw, fh = footprint(c)
        if x + fw > SHEET_W:
            x, y, shelf = 0, y + shelf, 0
        spots[key] = (x, y)
        x += fw
        shelf = max(shelf, fh)
    assert y + shelf <= SHEET_H, y + shelf
    return spots


def paint():
    img = Image.new("RGBA", (SHEET_W, SHEET_H), (0, 0, 0, 0))
    spots = pack()
    groups = {}
    for c in CUBES:
        best = groups.get(key_of(c))
        if best is None or c[1] in ("bone_front", "bone_right", "bone_back", "bone_left"):
            groups[key_of(c)] = c
    dr = ImageDraw.Draw(img)
    for key, c in groups.items():
        u, v = spots[key]
        mat = c[1]
        w, h, d = key[1], key[2], key[3]
        base = MATERIALS[mat]
        top = (u + d, v, w, d)
        bottom = (u + d + w, v, w, d)
        west = (u, v + d, d, h)
        north = (u + d, v + d, w, h)
        east = (u + d + w, v + d, d, h)
        south = (u + 2 * d + w, v + d, w, h)
        if mat == "glass":
            for f in (top, bottom, west, north, east, south):
                face(img, *f, base)
                fx, fy, fw, fh = f
                for i in range(1, fw - 1):
                    for j in range(1, fh - 1):
                        img.putpixel((fx + i, fy + j), noisy(base, 0.04)[:3] + (190,))
            continue
        face(img, *top, shade(base, 1.1))
        face(img, *bottom, shade(base, 0.7))
        face(img, *west, shade(base, 0.9))
        face(img, *north, shade(base, 0.85))
        face(img, *east, shade(base, 0.9))
        face(img, *south, base)
        if mat == "brass_band":
            for f in (west, north, east, south):
                fx, fy, fw, fh = f
                for j in range(fh // 2 - 2, fh // 2 + 2):
                    for i in range(fw):
                        img.putpixel((fx + i, fy + j), noisy(RED))
        if mat == "band":
            # the engine band glows in the icon's two yellows: bright in the middle, darker at its edges
            for f in (top, bottom, west, north, east, south):
                fx, fy, fw, fh = f
                for i in range(fw):
                    for j in range(fh):
                        edge = i == 0 or j == 0 or i == fw - 1 or j == fh - 1
                        img.putpixel((fx + i, fy + j), (shade(BAND, 0.7) if edge else noisy(BAND, 0.03)[:3]) + (255,))
        if family(mat) == "bone":
            outers = (south, north) if w > d else (east, west)
            # panel seams, a dark one every 8 pixels along each outer face, and a yellow stripe along the sides
            for ox, oy, ow, oh in outers:
                for i in range(7, ow - 1, 8):
                    for j in range(1, oh - 1):
                        img.putpixel((ox + i, oy + j), shade(BONE, 0.74) + (255,))
                if mat in ("bone_right", "bone_left"):
                    for i in range(1, ow - 1):
                        img.putpixel((ox + i, oy + oh // 2 - 2), BAND + (255,))
            if mat == "bone_front":
                # the windscreen's lower edge on the nose's top, the blue the icon shows at the bow
                tx, ty, tw, th = top
                for i in range(1, tw - 1):
                    for j in range(th - 2, th):
                        img.putpixel((tx + i, ty + j), shade(GLASS, 0.7) + (255,))
            if mat == "bone_right":
                # the hatch the pilot climbs out of, on the right
                ox, oy, ow, oh = east
                cx, cy = ox + ow // 2, oy + oh // 2
                dr.rectangle((cx - 5, cy - 4, cx + 5, cy + 4), outline=shade(IRON, 1.2) + (255,))
                dr.rectangle((cx + 3, cy - 1, cx + 4, cy), fill=BRASS + (255,))
    return img, spots


def table(spots):
    lines = []
    for c in CUBES:
        part, mat, x, h0, z, w, h, d = c
        u, v = spots[key_of(c)]
        y = -(h0 + h)
        lines.append('\t\t{"%s", %d, %d, %sF, %sF, %sF, %sF, %sF, %sF},' % (part, u, v, x, y, z, w, h, d))
    return "\n".join(lines)


def main():
    img, spots = paint()
    img.save(OUT)
    src = open(JAVA).read()
    a = src.index("// cubes:start") + len("// cubes:start\n")
    b = src.index("\t\t// cubes:end")
    open(JAVA, "w", newline="\n").write(src[:a] + table(spots) + "\n" + src[b:])


main()

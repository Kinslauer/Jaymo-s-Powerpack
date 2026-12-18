"""Paints the 3D gear the future's people wear over their crew's clothes (FutureGear, FutureWear; Andy's picks on the
tactical gear picks page, 2026-12-18: 3D worn pieces as well as the painted clothes, one colour per crew).

Each piece is a model in assets/jaymoskingdoms/geo/future/ (drawn by Armor Model API, as the officer's armour is) and
its skin, painted here into textures/armor/future/, with its inventory icon in textures/item/:

- militia, one olive: M1klos' Military Armor (Apache-2.0) helmet, night-vision helmet, plate carrier and pack rig, and
  a sergeant's helmet and vest from Rupyber Studios' FBI and SWAT Armors (GPL-3.0), all recoloured to the militia's
  olive with the lettering painted out;
- raiders, all black: Military Armor's balaclava, goggled helmet, black plate carrier and chest rig, Jqshuv's Kevlar
  (MIT) soft vest, and FBI and SWAT Armors' breaching helmet and vest with the lettering painted out;
- holdouts, odd pieces in whatever colour they came in: Military Armor's old gas mask and padded vest, and GF2022's
  TAC GEAR (MIT) respirator and covert vest.

Powers' plate carrier (jaymospowers:plate_carrier) is drawn with the militia's olive carrier too.

The sources sit in art/future-gear/ as they came. The models were converted once from the mods' own (Military Armor's
Java models to geo, TAC GEAR's per-face UVs to the box UVs they already followed) and are kept as they are now.
Credits in src/main/resources/licenses/future-gear/.

Run from the kingdoms project root: python -I tools/gen_future_gear.py"""
import colorsys
import os
import sys
from collections import Counter

from PIL import Image

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "tools"))
import art_audit  # noqa: E402

ART = "art/future-gear/"
OUT = "src/main/resources/assets/jaymoskingdoms/textures/"

# the militia's olive, the same as their camo clothes (skins/clothing/future/militia_*), dark to light
OLIVE = [(36, 43, 21), (52, 62, 31), (65, 77, 40), (77, 91, 49), (92, 108, 54), (108, 124, 66)]
# the raiders' black, a touch of blue-grey so the shapes still read
BLACK = [(12, 12, 14), (22, 22, 25), (33, 33, 37), (46, 46, 51), (62, 62, 68)]


def load(path):
    return Image.open(ART + path).convert("RGBA")


def hsv(p):
    return colorsys.rgb_to_hsv(p[0] / 255, p[1] / 255, p[2] / 255)


def lum(p):
    return (0.299 * p[0] + 0.587 * p[1] + 0.114 * p[2]) / 255


def ramp(colours, t):
    t = min(max(t, 0.0), 1.0) * (len(colours) - 1)
    i = min(int(t), len(colours) - 2)
    f = t - i
    a, b = colours[i], colours[i + 1]
    return tuple(round(a[k] + (b[k] - a[k]) * f) for k in range(3))


def recolour(img, colours, keep):
    """Every opaque pixel but those {@code keep} picks out, by its lightness, onto {@code colours} (the darkest of the
    piece's own going to the first, its lightest to the last)."""
    px = img.load()
    w, h = img.size
    cloth = [lum(px[x, y]) for y in range(h) for x in range(w) if px[x, y][3] > 0 and not keep(px[x, y])]
    if not cloth:
        return img
    cloth.sort()
    lo, hi = cloth[len(cloth) // 20], cloth[len(cloth) * 19 // 20]
    span = max(hi - lo, 0.05)
    out = img.copy()
    po = out.load()
    for y in range(h):
        for x in range(w):
            p = px[x, y]
            if p[3] == 0 or keep(p):
                continue
            po[x, y] = ramp(colours, (lum(p) - lo) / span) + (p[3],)
    return out


def hardware(p):
    """Black straps, buckles, night-vision tubes and pale lenses: low colour, very dark or very light."""
    _, s, v = hsv(p)
    return s < 0.18 and (v < 0.2 or v > 0.78)


def lenses(p):
    """Only the pale glass of goggles and visors."""
    _, s, v = hsv(p)
    return s < 0.25 and v > 0.7


def nothing(_p):
    return False


def yellow(p):
    h, s, v = hsv(p)
    return 0.09 < h < 0.2 and s > 0.45 and v > 0.45


def white(p):
    _, s, v = hsv(p)
    return s < 0.2 and v > 0.72


def paint_out(img, letters):
    """Lettering (the pixels {@code letters} picks out) painted over with the commonest colour round it."""
    out = img.copy()
    px, po = img.load(), out.load()
    w, h = img.size
    for y in range(h):
        for x in range(w):
            if px[x, y][3] == 0 or not letters(px[x, y]):
                continue
            for r in range(1, 12):
                near = Counter(px[i, j] for j in range(max(0, y - r), min(h, y + r + 1)) for i in range(max(0, x - r), min(w, x + r + 1))
                               if px[i, j][3] > 0 and not letters(px[i, j]))
                if near:
                    po[x, y] = near.most_common(1)[0][0]
                    break
    return out


def save_icon(img, path, floor=4):
    """{@code img} saved as an icon, its colours cut, and cut further while the pack's art check (tools/art_audit.py)
    still finds soft gradients or too many colours in it."""
    n = ICON_COLOURS
    while True:
        few_colours(img, n).save(path)
        if n <= floor or not art_audit.faults(path):
            return
        n = max(floor, n * 2 // 3)


def olive(img):
    return recolour(img, OLIVE, hardware)


def black(img):
    return recolour(img, BLACK, lenses)


def same(img):
    return img


# our name: (its skin from art/future-gear/, how it's painted, its icon or None (Powers' carrier keeps its own))
PIECES = {
    "militia_helmet": ("miklos/entities/helmet_pasgt_m81_woodland.png", olive, "miklos/items/helmet_pasgt_m81_woodland_t.png"),
    "night_vision_helmet": ("miklos/entities/helmet_lshz_emr_nvg.png", olive, "miklos/items/helmet_lshz_emr_nvg_t.png"),
    "plate_carrier": ("miklos/entities/vest_plate_carrier_green_upgraded.png", olive, None),
    "field_pack_rig": ("miklos/entities/ttsko_chestplate_backpack.png", olive, "miklos/items/ttsko_chestplate_backpack_t.png"),
    "sergeant_helmet": ("fbi-swat/fbi1.png", lambda i: olive(paint_out(i, yellow)), "fbi-swat/fbi_helmet.png"),
    "sergeant_vest": ("fbi-swat/fbi1.png", lambda i: olive(paint_out(i, yellow)), "fbi-swat/fbi_bulletproof_vest.png"),
    "balaclava": ("miklos/entities/balaclava_black.png", black, "miklos/items/balaclava_black_t.png"),
    "goggled_helmet": ("miklos/entities/helmet_zsh1_without_visor_black_goggles.png", black,
                       "miklos/items/helmet_zsh1_without_visor_black_goggles_t.png"),
    "black_plate_carrier": ("miklos/entities/vest_plate_carrier_black.png", black, "miklos/items/vest_plate_carrier_black_t.png"),
    "chest_rig": ("miklos/entities/vest_lifchik.png", black, "miklos/items/vest_lifchik_t.png"),
    "aramid_vest": ("kevlar/kevlar_layer_1.png", black, "kevlar/composite_light_vest.png"),
    "breaching_helmet": ("fbi-swat/swat1.png", lambda i: black(paint_out(i, white)), "fbi-swat/swat_helmet.png"),
    "breaching_vest": ("fbi-swat/swat1.png", lambda i: black(paint_out(i, white)), "fbi-swat/swat_bulletproof_vest.png"),
    "old_gas_mask": ("miklos/entities/gp5_gasmask.png", same, "miklos/items/gp5_gasmask_t.png"),
    "respirator": ("tac-gear/gas_mask.png", same, "tac-gear/gas_mask_item.png"),
    "padded_vest": ("miklos/entities/vest_6b3.png", same, "miklos/items/vest_6b3_t.png"),
    "covert_vest": ("tac-gear/civil_vest.png", same, "tac-gear/civil_vest_item.png"),
}

# the icons whose lettering is painted out the same way as their skins
ICON_LETTERS = {"sergeant_helmet": yellow, "sergeant_vest": yellow, "breaching_helmet": white, "breaching_vest": white}


ICON = 16
# colours an icon keeps, as the pack's own (docs/Vanilla-Style.md: 5 to 18)
ICON_COLOURS = 14


def squared(img):
    """A big rendered icon (Military Armor's are 150 to 300 pixels, not square; FBI and SWAT Armors' 32) centred on a
    square and brought down to {@link ICON} pixels, its edge hard (no half-clear pixels) and its colours cut to
    {@link ICON_COLOURS}, as the pack's other icons are."""
    if max(img.size) <= ICON:
        return img
    box = img.getbbox() or (0, 0) + img.size
    img = img.crop(box)
    side = max(img.size)
    square = Image.new("RGBA", (side, side), (0, 0, 0, 0))
    square.alpha_composite(img, ((side - img.width) // 2, (side - img.height) // 2))
    small = square.resize((ICON - 2, ICON - 2), Image.LANCZOS)
    out = Image.new("RGBA", (ICON, ICON), (0, 0, 0, 0))
    out.alpha_composite(small, (1, 1))
    px = out.load()
    for y in range(ICON):
        for x in range(ICON):
            r, g, b, a = px[x, y]
            px[x, y] = (r, g, b, 255) if a >= 128 else (0, 0, 0, 0)
    return out


def few_colours(img, n=ICON_COLOURS):
    """{@code img}'s opaque pixels cut to at most {@code n} colours (clear ones stay clear)."""
    alpha = img.getchannel("A")
    flat = Image.new("RGB", img.size, (0, 0, 0))
    flat.paste(img.convert("RGB"), mask=alpha)
    cut = flat.quantize(colors=n, method=Image.Quantize.MEDIANCUT).convert("RGBA")
    cut.putalpha(alpha)
    return cut


def main():
    os.makedirs(OUT + "armor/future", exist_ok=True)
    for name, (skin, paint, icon) in PIECES.items():
        paint(load(skin)).save(OUT + "armor/future/" + name + ".png")
        if icon:
            img = squared(load(icon))
            if name in ICON_LETTERS:
                img = paint_out(img, ICON_LETTERS[name])
            # the icon takes its piece's colour as well
            if PIECES[name][1] is olive or name.startswith("sergeant"):
                img = recolour(img, OLIVE, hardware)
            elif PIECES[name][1] is black or name.startswith("breaching"):
                img = recolour(img, BLACK, lenses)
            save_icon(img, OUT + "item/" + name + ".png")
    print("painted", len(PIECES), "pieces")


if __name__ == "__main__":
    main()

"""Paints the two giant rigs' skins (Patch 8) from our own android mech skins: the Frostborn Siege Rig (ice-blue, white
plate) from the Bulwark build and the Tinkerer's Colossus (brass and rust) from the Reclaimer build, with their glow sheets
(pale cyan and amber). Everything here is the mod's own art; nothing comes from the Rim mod.

It also paints the Maw holdouts' prototype walker (MawWalker) from the Warden build: bare unpainted grey plate, patches of
rusted Maw scrap riveted over it, and the parade's bunting (red, white and blue pennants) still hanging along its shoulder
plates, with a dim amber glow.

Run from the repository root:  python3 -I tools/rig_skins.py  (--prototype paints only the walker)
"""
import random
import sys
from pathlib import Path

import numpy as np
from PIL import Image

DIR = Path("src/main/resources/assets/jaymospowers/textures/entity/future")
# (source build, new name, hue 0..1, saturation factor, value factor, eyes hue)
SKINS = [
    ("bulwark", "frostborn", 0.55, 0.55, 1.12, 0.5),
    ("reclaimer", "tinkerer", 0.08, 0.95, 0.95, 0.1),
]


def hsv(img: Image.Image, hue: float, sat: float, val: float, fixed_hue: bool) -> Image.Image:
    a = np.asarray(img.convert("RGBA")).astype(np.float32) / 255.0
    rgb = a[..., :3]
    mx = rgb.max(axis=2)
    mn = rgb.min(axis=2)
    delta = mx - mn
    s = np.where(mx > 0, delta / np.maximum(mx, 1e-6), 0.0)
    h = np.full_like(mx, hue)
    s = np.clip(s * sat if not fixed_hue else np.maximum(s, 0.5), 0.0, 1.0)
    v = np.clip(mx * val, 0.0, 1.0)
    # the hue is set, not turned: a hard-surface skin has little hue worth keeping
    h6 = h * 6.0
    i = int(np.floor(h6[0, 0])) % 6
    f = h6 - np.floor(h6)
    p = v * (1.0 - s)
    q = v * (1.0 - s * f)
    t = v * (1.0 - s * (1.0 - f))
    r, g, b = [(v, t, p), (q, v, p), (p, v, t), (p, q, v), (t, p, v), (v, p, q)][i]
    out = np.concatenate([np.stack([r, g, b], axis=2), a[..., 3:4]], axis=2)
    return Image.fromarray((out * 255.0 + 0.5).astype(np.uint8), "RGBA")


def prototype() -> None:
    """The prototype walker: the Warden's skin stripped to grey, scrap patches, bunting on the pauldrons."""
    sys.path.insert(0, str(Path(__file__).resolve().parent))
    import gen_android_mech as mech
    uv = mech.pack()
    rng = random.Random("maw-prototype-walker")
    skin = hsv(Image.open(DIR / "android_mech_warden.png"), 0.08, 0.06, 0.98, False).copy()
    px = skin.load()
    rust = [(112, 70, 46), (96, 60, 40), (128, 84, 52), (84, 66, 58)]
    bunting = [(196, 44, 48), (232, 228, 220), (52, 84, 168)]
    for name, _, _, (w, h, d), _, _ in mech.PARTS:
        if name in mech.FRAME:
            continue
        u, v = uv[name]
        for face, (fx, fy, fw, fh) in mech.faces(u, v, w, h, d).items():
            if fw < 4 or fh < 4 or face == "bottom" or rng.random() > 0.45:
                continue
            # a patch of Maw scrap riveted on
            pw, ph = rng.randint(2, max(2, fw // 2)), rng.randint(2, max(2, fh // 2))
            ox, oy = rng.randint(1, fw - pw - 1), rng.randint(1, fh - ph - 1)
            base = rng.choice(rust)
            for i in range(pw):
                for j in range(ph):
                    k = 0.9 + rng.random() * 0.18
                    c = tuple(max(0, min(255, int(x * k))) for x in base)
                    corner = i in (0, pw - 1) and j in (0, ph - 1)
                    px[fx + ox + i, fy + oy + j] = (c if not corner else (150, 150, 146)) + (255,)
    for name in ("pauldron_r", "pauldron_l"):
        u, v = uv[name]
        w, h, d = next(p[3] for p in mech.PARTS if p[0] == name)
        for face, (fx, fy, fw, fh) in mech.faces(u, v, w, h, d).items():
            if face not in ("front", "back", "left", "right"):
                continue
            # pennants hanging from the top edge: a triangle each, the colours in turn
            n = 0
            for i in range(0, fw - 1, 3):
                c = bunting[n % len(bunting)]
                n += 1
                for j in range(min(2, fh)):
                    for x in range(i + j, i + 3 - j):
                        if x < fw:
                            px[fx + x, fy + 1 + j] = c + (255,)
            # the cord they hang from
            for i in range(fw):
                px[fx + i, fy] = (60, 52, 44, 255)
    skin.save(DIR / "android_mech_prototype.png", optimize=True)
    hsv(Image.open(DIR / "android_mech_warden_eyes.png"), 0.1, 1.0, 0.7, True).save(DIR / "android_mech_prototype_eyes.png", optimize=True)
    print("prototype")


def main() -> None:
    if "--prototype" in sys.argv:
        prototype()
        return
    for source, name, hue, sat, val, eyes in SKINS:
        hsv(Image.open(DIR / f"android_mech_{source}.png"), hue, sat, val, False).save(DIR / f"android_mech_{name}.png", optimize=True)
        hsv(Image.open(DIR / f"android_mech_{source}_eyes.png"), eyes, 1.0, 1.0, True).save(DIR / f"android_mech_{name}_eyes.png", optimize=True)
        print(name)
    prototype()


if __name__ == "__main__":
    main()

"""Ports three of the Rim mod's sea-beast rigs (CC0, ThePoupyBuTers) into Jaymo's Kingdoms as the deep beasts.

Andy (2026-11-25): the sea beasts "keep Rim's body shapes, repainted and renamed". So the cube shapes are kept as they
are (each rig is a list of parts with a pivot, a rotation and boxes, the way a vanilla model is built), the files are
renamed to ours, and the hide is repainted: the sea-teal and grey hide goes abyssal violet and ink, and the glow sheet
goes amber. Nothing here carries a Pacific Rim name.

Usage (from the repository root), with the Rim Fabric jar unpacked in <rim> (1.4.5 since 2026-12-05, for its bigger 1.4 shapes):
    python3 -I tools/rim_port.py <rim-unpacked-folder>

Writes kingdoms/src/main/resources/assets/jaymoskingdoms/deep_models/<id>.json and
textures/entity/deep/<id>.png and <id>_glow.png.

The Kaiju Busters (Andy, 2026-12-05: of Rim 1.4's six big rigs, only the three with Thundercloud, Sting Blades and Drill
Fists, as "kaiju buster" forms of the future's rigs), with the Rim 1.4.5 jar unpacked in <rim>:
    python3 -I tools/rim_port.py <rim-unpacked-folder> --busters

Writes src/main/resources/assets/jaymospowers/buster_models/<id>.json and textures/entity/buster/<id>.png and
<id>_glow.png: each rig's shape kept, renamed, and its plate repainted in our own colours (no film names, no film paint).
"""
import colorsys
import json
import re
import sys
from pathlib import Path

import numpy as np
from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "kingdoms" / "tools"))
import vanilla_egg  # noqa: E402

# Rim's file stem -> our id
SPECIES = {
    "knifehead": "deep_lancer",
    "otachi": "deep_gloomwing",
    "leatherback": "deep_behemoth",
    # (Andy, 2026-12-05: Rim 1.4's kaiju rise from the Abyssal Chasm, the rest of its kinds too)
    "karloff": "deep_wretch",
    "raiju": "deep_skitter",
    "scunner": "deep_horncrest",
    "slattern": "deep_matriarch",
}
# the hide: hue turned from sea-teal to abyssal violet; the glow: every lit pixel turned amber
HIDE_TURN = 95.0 / 360.0
HIDE_SAT, HIDE_VAL = 1.3, 0.82
GLOW_HUE = 38.0 / 360.0


def repaint_hide(src: Path, dst: Path) -> None:
    img = Image.open(src).convert("RGBA")
    a = np.asarray(img).astype(np.float32) / 255.0
    rgb = a[..., :3]
    mx = rgb.max(axis=2)
    mn = rgb.min(axis=2)
    delta = mx - mn
    sat = np.where(mx > 0, delta / np.maximum(mx, 1e-6), 0.0)
    # hue in 0..1
    r, g, b = rgb[..., 0], rgb[..., 1], rgb[..., 2]
    hue = np.zeros_like(mx)
    d = np.maximum(delta, 1e-6)
    hue = np.where(mx == r, ((g - b) / d) % 6.0, hue)
    hue = np.where(mx == g, (b - r) / d + 2.0, hue)
    hue = np.where(mx == b, (r - g) / d + 4.0, hue)
    hue = (hue / 6.0) % 1.0
    hue = np.where(delta < 1e-4, 0.78, hue)
    hue = (hue + HIDE_TURN) % 1.0
    # grey stays a little violet instead of staying grey
    sat = np.clip(np.maximum(sat * HIDE_SAT, 0.22), 0.0, 0.85)
    val = np.clip(mx * HIDE_VAL, 0.0, 1.0)
    out = np.zeros_like(rgb)
    h6 = hue * 6.0
    i = np.floor(h6).astype(int) % 6
    f = h6 - np.floor(h6)
    p = val * (1.0 - sat)
    q = val * (1.0 - sat * f)
    t = val * (1.0 - sat * (1.0 - f))
    for k, (rr, gg, bb) in enumerate([(val, t, p), (q, val, p), (p, val, t), (p, q, val), (t, p, val), (val, p, q)]):
        m = i == k
        out[..., 0] = np.where(m, rr, out[..., 0])
        out[..., 1] = np.where(m, gg, out[..., 1])
        out[..., 2] = np.where(m, bb, out[..., 2])
    res = np.concatenate([out, a[..., 3:4]], axis=2)
    Image.fromarray((res * 255.0 + 0.5).astype(np.uint8), "RGBA").save(dst, optimize=True)


def repaint_glow(src: Path, dst: Path) -> None:
    img = Image.open(src).convert("RGBA")
    px = img.load()
    for y in range(img.height):
        for x in range(img.width):
            r, g, b, al = px[x, y]
            if al == 0:
                continue
            v = max(r, g, b) / 255.0
            rr, gg, bb = colorsys.hsv_to_rgb(GLOW_HUE, 0.85, min(1.0, v * 1.1))
            px[x, y] = (int(rr * 255), int(gg * 255), int(bb * 255), al)
    img.save(dst, optimize=True)


def egg(out: Path, ours: str, spot: tuple) -> None:
    """The spawn egg: vanilla's spotted egg in violet and amber, its item and model files beside it."""
    # the Reason look's spawn egg: vanilla's spotted egg, violet with amber (kingdoms/tools/vanilla_egg.py)
    img = vanilla_egg.egg((78, 44, 120), (240, 170, 50))
    img.save(out / f"textures/item/{ours}_spawn_egg.png")
    (out / "models/item").mkdir(parents=True, exist_ok=True)
    (out / "items").mkdir(parents=True, exist_ok=True)
    (out / f"models/item/{ours}_spawn_egg.json").write_text(
        json.dumps({"parent": "minecraft:item/generated", "textures": {"layer0": f"jaymoskingdoms:item/{ours}_spawn_egg"}}, indent=2))
    (out / f"items/{ours}_spawn_egg.json").write_text(
        json.dumps({"model": {"type": "minecraft:model", "model": f"jaymoskingdoms:item/{ours}_spawn_egg"}}, indent=2))


EGG_SPOTS = {
    "deep_lancer": [(5, 7), (9, 6), (7, 10), (10, 11)],
    "deep_gloomwing": [(6, 6), (10, 8), (5, 11), (8, 12)],
    "deep_behemoth": [(5, 8), (8, 5), (10, 10), (7, 12)],
    "deep_wretch": [(6, 7), (9, 9), (6, 11)],
    "deep_skitter": [(5, 6), (10, 7), (7, 9), (9, 12)],
    "deep_horncrest": [(6, 5), (9, 8), (5, 10), (10, 12)],
    "deep_matriarch": [(5, 6), (8, 8), (10, 6), (6, 11), (9, 12)],
}


# Rim's rig file stem -> our Kaiju Buster id, the plate's hue turn (0..1), its saturation and value, and the glow's hue
BUSTERS = {
    "crimson_typhoon": ("tempest_buster", 0.62, 0.55, 0.92, 0.52),
    "striker_eureka": ("stinger_buster", 0.47, 2.2, 1.0, 0.13),
    "horizon_brave": ("drill_buster", 0.38, 0.6, 0.9, 0.08),
}


def repaint(src: Path, dst: Path, turn: float, sat_k: float, val_k: float) -> None:
    """The plate turned {turn} round the colour wheel, its saturation and value scaled; greys stay grey."""
    img = Image.open(src).convert("RGBA")
    a = np.asarray(img).astype(np.float32) / 255.0
    out = a.copy()
    flat = a[..., :3].reshape(-1, 3)
    hsv = np.array([colorsys.rgb_to_hsv(*px) for px in flat], dtype=np.float32)
    grey = hsv[:, 1] < 0.12
    hsv[:, 0] = np.where(grey, hsv[:, 0], (hsv[:, 0] + turn) % 1.0)
    hsv[:, 1] = np.where(grey, hsv[:, 1], np.clip(hsv[:, 1] * sat_k, 0.0, 1.0))
    hsv[:, 2] = np.clip(hsv[:, 2] * val_k, 0.0, 1.0)
    rgb = np.array([colorsys.hsv_to_rgb(*px) for px in hsv], dtype=np.float32)
    out[..., :3] = rgb.reshape(a.shape[0], a.shape[1], 3)
    Image.fromarray((out * 255.0 + 0.5).astype(np.uint8), "RGBA").save(dst, optimize=True)


def glow(src: Path, dst: Path, hue: float) -> None:
    img = Image.open(src).convert("RGBA")
    px = img.load()
    for y in range(img.height):
        for x in range(img.width):
            r, g, b, al = px[x, y]
            if al == 0:
                continue
            v = max(r, g, b) / 255.0
            rr, gg, bb = colorsys.hsv_to_rgb(hue, 0.8, min(1.0, v * 1.1))
            px[x, y] = (int(rr * 255), int(gg * 255), int(bb * 255), al)
    img.save(dst, optimize=True)


def read_rig(path: Path) -> dict:
    # the rig files write numbers like "0." (Gson accepts them, strict JSON does not)
    return json.loads(re.sub(r"(\d)\.(?=[,\]\s}])", r"\1.0", path.read_text()))


def busters(rim: Path) -> None:
    out = Path("src/main/resources/assets/jaymospowers")
    (out / "buster_models").mkdir(parents=True, exist_ok=True)
    (out / "textures/entity/buster").mkdir(parents=True, exist_ok=True)
    for stem, (ours, turn, sat_k, val_k, glow_hue) in BUSTERS.items():
        rig = read_rig(rim / f"assets/rim/rigs/jaeger/{stem}.json")
        width, height = rig["texture"]
        parts = [{"name": p["name"], "parent": p["parent"], "pivot": p["pivot"], "rotation": p["rotation"], "cubes": p["cubes"]}
                 for p in rig["parts"]]
        (out / "buster_models" / f"{ours}.json").write_text(json.dumps({"width": width, "height": height, "parts": parts}, separators=(",", ":")))
        repaint(rim / f"assets/rim/textures/entity/jaeger/{stem}.png", out / f"textures/entity/buster/{ours}.png", turn, sat_k, val_k)
        glow(rim / f"assets/rim/textures/entity/jaeger/{stem}_glow.png", out / f"textures/entity/buster/{ours}_glow.png", glow_hue)
        print(ours, len(parts), "parts", width, height)


def main() -> None:
    rim = Path(sys.argv[1])
    if "--busters" in sys.argv[2:]:
        busters(rim)
        return
    out = Path("kingdoms/src/main/resources/assets/jaymoskingdoms")
    (out / "deep_models").mkdir(parents=True, exist_ok=True)
    (out / "textures/entity/deep").mkdir(parents=True, exist_ok=True)
    for stem, ours in SPECIES.items():
        text = (rim / f"assets/rim/rigs/kaiju/{stem}.json").read_text()
        # the rig files write numbers like "0." (Gson accepts them, strict JSON does not)
        rig = json.loads(re.sub(r"(\d)\.(?=[,\]\s}])", r"\1.0", text))
        width, height = rig["texture"]
        parts = [{"name": p["name"], "parent": p["parent"], "pivot": p["pivot"], "rotation": p["rotation"], "cubes": p["cubes"]}
                 for p in rig["parts"]]
        (out / "deep_models" / f"{ours}.json").write_text(json.dumps({"width": width, "height": height, "parts": parts}, separators=(",", ":")))
        tex = rim / f"assets/rim/textures/entity/kaiju/{stem}.png"
        repaint_hide(tex, out / f"textures/entity/deep/{ours}.png")
        repaint_glow(rim / f"assets/rim/textures/entity/kaiju/{stem}_glow.png", out / f"textures/entity/deep/{ours}_glow.png")
        (out / "textures/item").mkdir(parents=True, exist_ok=True)
        egg(out, ours, EGG_SPOTS[ours])
        print(ours, len(parts), "parts", width, height)


if __name__ == "__main__":
    main()

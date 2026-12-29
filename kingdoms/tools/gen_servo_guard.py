#!/usr/bin/env python3
"""Builds the Gatekeeper's Guard Machine (`servo_guard`, Set 6 of docs/Gatekeeper-Plan.md)
from our own original `art/android_mech_warden.bbmodel`:
  - Heavy, broad, plainly mechanical chassis (android_mech_warden)
  - New head: smooth steel hood with ONE lit horizontal slit (plainly not a person)
  - Dark charcoal-steel & gunmetal palette with subtle brass joints + warm amber-gold emissive glow
  - Clean GeckoLib 5 animation names: idle, walk, attack, cast, hurt, death
  - Outputs:
      kingdoms/art/servo_guard.bbmodel
      kingdoms/art/servo_guard-CREDITS.md
      kingdoms/src/main/resources/assets/jaymoskingdoms/geckolib/models/entity/servo_guard.geo.json
      kingdoms/src/main/resources/assets/jaymoskingdoms/geckolib/animations/entity/servo_guard.animation.json
      kingdoms/src/main/resources/assets/jaymoskingdoms/textures/entity/servo_guard.png
      kingdoms/src/main/resources/assets/jaymoskingdoms/textures/entity/servo_guard_glow.png

Run from repo root:
  py -3 kingdoms/tools/gen_servo_guard.py
"""
from __future__ import annotations

import base64
import io
import json
import subprocess
import sys
from pathlib import Path
from PIL import Image

SRC_BB = Path("art/android_mech_warden.bbmodel")
OUT_BB = Path("kingdoms/art/servo_guard.bbmodel")
OUT_CREDITS = Path("kingdoms/art/servo_guard-CREDITS.md")
KINGDOMS_ASSETS = Path("kingdoms/src/main/resources/assets/jaymoskingdoms")

# Rename animations to clean GeckoLib 5 controller names (idle, walk, attack, cast, hurt, death)
ANIM_MAP = {
    "animation.android_mech.idle": "idle",
    "animation.android_mech.walk": "walk",
    "animation.android_mech.smash": "attack",
    "animation.android_mech.cannon": "cast",
    "animation.android_mech.hurt": "hurt",
    "animation.android_mech.death": "death",
}


def recolour_and_paint_hood(src_img: Image.Image) -> tuple[Image.Image, Image.Image]:
    """Recolours Warden's 128x128 sheet into Gatekeeper's dark gunmetal & charcoal steel,
    paints the smooth steel hood with ONE lit horizontal slit on the head UV region (60,55),
    and builds the matching 128x128 emissive glow texture."""
    w, h = src_img.size
    base = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    glow = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    sp, bp, gp = src_img.load(), base.load(), glow.load()

    for y in range(h):
        for x in range(w):
            r, g, b, a = sp[x, y]
            if a < 128:
                continue
            lum = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
            warm = (r - b) / 255.0
            # Existing amber/orange accents on Warden -> warm Gatekeeper forge-amber vents & brass
            if warm > 0.28 and r > 150:
                bp[x, y] = (min(255, int(r * 1.05)), min(255, int(g * 0.95)), int(b * 0.7), 255)
                if r > 190:
                    gp[x, y] = (255, 148, 48, 255)
            else:
                # Deep charcoal-steel & gunmetal ramp (darker & sleeker than Warden)
                v = int(20 + lum * 96)
                bp[x, y] = (max(14, v - 3), max(15, v - 1), min(255, v + 7), 255)

    # Paint the new head (smooth steel hood with ONE lit horizontal slit!) at box-UV (60, 55)
    # Head box size is [6, 5, 7] -> box-UV spans x: 60..86, y: 55..67
    # Front face (north) is at x = 60 + 7 = 67 .. 73 (w=6), y = 55 + 7 = 62 .. 67 (h=5)
    hood_dark = (22, 24, 30, 255)
    hood_mid = (42, 46, 56, 255)
    hood_hi = (66, 72, 86, 255)
    hood_edge = (88, 96, 112, 255)
    slit_glow = (255, 156, 52, 255)
    slit_core = (255, 232, 178, 255)

    # Smooth steel hood wrap across all 6 faces of the head box-UV (60..86, 55..67)
    for y in range(55, 67):
        for x in range(60, 86):
            if bp[x, y][3] == 0:
                continue
            gp[x, y] = (0, 0, 0, 0)
            if y == 55 or y == 62:
                bp[x, y] = hood_hi
            elif y == 66:
                bp[x, y] = hood_dark
            else:
                bp[x, y] = hood_mid

    # Front face (67..73, 62..67): smooth steel hood + recessed dark trough + ONE lit horizontal slit
    for x in range(67, 73):
        bp[x, 62] = hood_edge  # smooth upper hood brow
        bp[x, 63] = hood_dark  # upper visor recess
        bp[x, 65] = hood_dark  # lower visor recess
        bp[x, 66] = hood_mid   # smooth steel chin
    # Single horizontal lit slit on row y=64 (x=68..71)
    bp[67, 64] = hood_dark
    bp[72, 64] = hood_dark
    for x in (68, 69, 70, 71):
        c = slit_core if x in (69, 70) else slit_glow
        bp[x, 64] = c
        gp[x, 64] = c

    return base, glow


def main() -> None:
    d = json.loads(SRC_BB.read_text(encoding="utf-8"))
    d["name"] = "servo_guard"
    d["model_identifier"] = "servo_guard"

    # Extract embedded base texture from android_mech_warden.bbmodel
    src_b64 = d["textures"][0]["source"].split(",", 1)[1]
    src_img = Image.open(io.BytesIO(base64.b64decode(src_b64))).convert("RGBA")
    base_img, glow_img = recolour_and_paint_hood(src_img)

    # Filter & rename animations to clean GeckoLib names (idle, walk, attack, cast, hurt, death)
    kept_anims = []
    for anim in d.get("animations", []):
        new_name = ANIM_MAP.get(anim["name"])
        if new_name is not None:
            anim = dict(anim)
            anim["name"] = new_name
            kept_anims.append(anim)
    d["animations"] = kept_anims

    # Embed new base texture back into servo_guard.bbmodel
    buf = io.BytesIO()
    base_img.save(buf, format="PNG")
    d["textures"][0]["name"] = "servo_guard.png"
    d["textures"][0]["path"] = "servo_guard.png"
    d["textures"][0]["source"] = "data:image/png;base64," + base64.b64encode(buf.getvalue()).decode("ascii")

    OUT_BB.parent.mkdir(parents=True, exist_ok=True)
    OUT_BB.write_text(json.dumps(d, indent=2) + "\n", encoding="utf-8")

    # Bake GeckoLib 5 geo.json + animation.json + base PNG using the repo's official converter
    subprocess.run(
        [sys.executable, "tools/bbmodel_geckolib.py", str(OUT_BB), str(KINGDOMS_ASSETS), "servo_guard"],
        check=True,
    )
    # Save matching emissive glow texture beside servo_guard.png
    glow_out = KINGDOMS_ASSETS / "textures/entity/servo_guard_glow.png"
    glow_out.parent.mkdir(parents=True, exist_ok=True)
    glow_img.save(glow_out)

    OUT_CREDITS.write_text(
        "# Servo-Guard asset credit\n\n"
        "Adapted from Jaymo's Powers' own original `art/android_mech_warden.bbmodel` (see `art/android_mech-CREDITS.md`)\n"
        "by `kingdoms/tools/gen_servo_guard.py`: dark gunmetal & charcoal steel palette, smooth steel hood with one lit\n"
        "horizontal slit, matching emissive glow layer (`servo_guard_glow.png`), and `idle`/`walk`/`attack`/`cast`/`hurt`/`death`\n"
        "GeckoLib 5 animations. No external model, texture or animation data was used.\n",
        encoding="utf-8",
    )
    print("Built servo_guard.bbmodel + GeckoLib 5 model, animations, base PNG, and glow PNG!")


if __name__ == "__main__":
    main()

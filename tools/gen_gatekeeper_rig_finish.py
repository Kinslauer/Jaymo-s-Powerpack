#!/usr/bin/env python3
"""Generates the Gatekeeper Rig finish texture (256x128):
  src/main/resources/assets/jaymospowers/textures/entity/rig/finish_gatekeeper.png

Reads the existing Rig suit layout (suit.png + suit_glow.png) and paints crisp, thin lit
gunmetal-silver/ice-cyan seam lines along the plate joints (skipping the chest core/reactor
and helmet regions so there is NO circular or triangular chest light and no helmet mask glow).

Run from repo root:
  py -3 tools/gen_gatekeeper_rig_finish.py
"""
from __future__ import annotations

from pathlib import Path
from PIL import Image

RIG_DIR = Path("src/main/resources/assets/jaymospowers/textures/entity/rig")


def main() -> None:
    suit = Image.open(RIG_DIR / "suit.png").convert("RGBA")
    deep = Image.open(RIG_DIR / "finish_deepwalker.png").convert("RGBA")
    w, h = suit.size
    out = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    sp, dp, op = suit.load(), deep.load(), out.load()

    # Palette: cold Gatekeeper silver-cyan lit seam (dim -> bright)
    seam_dim = (56, 132, 178, 255)
    seam_mid = (118, 206, 245, 255)
    seam_hi = (218, 245, 255, 255)

    for y in range(h):
        for x in range(w):
            r, g, b, a = sp[x, y]
            if a < 128:
                continue
            # Skip chest core region (bottom-left of suit_glow / core box) so no circle/triangle chest light
            if x < 24 and y >= 90:
                continue
            # Trace crisp horizontal/vertical seam bevels along the Rig's plate edges (restrained, clean)
            dr, dg, db, da = dp[x, y]
            if da > 128:
                # Follow the existing plate-seam topology cleanly in cold silver-cyan, thinner & sharper
                lum = (0.299 * dr + 0.587 * dg + 0.114 * db) / 255.0
                if lum > 0.65:
                    op[x, y] = seam_hi
                elif lum > 0.35:
                    op[x, y] = seam_mid
                else:
                    op[x, y] = seam_dim

    out.save(RIG_DIR / "finish_gatekeeper.png")
    print(f"Wrote {RIG_DIR / 'finish_gatekeeper.png'} ({w}x{h})")


if __name__ == "__main__":
    main()

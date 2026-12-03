#!/usr/bin/env python3
"""Draws the tornado funnel's texture (Kingdoms TornadoFunnels): a tiling 64x128 sheet of cloud streaks, white with alpha.

The funnel mesh wraps it round twice and scrolls it sideways and up, so the streaks wind round the funnel as it turns.
Streaks run at a slant (the twist of the winds), are made of hard pixel steps like our cloud decks, and leave thin gaps
so the soft outer shell shows the sky through its edge. Our own noise, no other mod's art.
Run: python3 tools/funnel_art.py
"""
import os

import numpy as np
from PIL import Image

W, H = 64, 128
OUT = os.path.join(os.path.dirname(__file__), "..", "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms", "textures", "skies")


def field(rng, sx, sy):
    """Tiling noise 0..1, stretched: sx and sy are how coarse it is across and up (bigger = smoother)."""
    fy = np.fft.fftfreq(H)[:, None]
    fx = np.fft.fftfreq(W)[None, :]
    noise = np.fft.fft2(rng.standard_normal((H, W)))
    noise *= np.exp(-((fx * sx) ** 2 + (fy * sy) ** 2))
    layer = np.real(np.fft.ifft2(noise))
    return (layer - layer.min()) / (layer.max() - layer.min())


def main():
    rng = np.random.default_rng(1925)
    # long streaks up the funnel, a few across, then sheared so they wind (the shear wraps: one full turn over the height)
    streaks = 0.7 * field(rng, 7.0, 60.0) + 0.3 * field(rng, 3.0, 14.0)
    ys = np.arange(H)[:, None]
    xs = (np.arange(W)[None, :] + ys * W // H) % W
    streaks = streaks[np.arange(H)[:, None], xs]
    # brightness in steps; alpha in steps with thin gaps where the streaks part
    shade = np.where(streaks < 0.35, 178, np.where(streaks < 0.6, 214, 242)).astype(np.uint8)
    alpha = np.where(streaks < 0.22, 70, np.where(streaks < 0.45, 170, 235)).astype(np.uint8)
    out = np.zeros((H, W, 4), dtype=np.uint8)
    out[..., 0] = shade
    out[..., 1] = shade
    out[..., 2] = shade
    out[..., 3] = alpha
    os.makedirs(OUT, exist_ok=True)
    Image.fromarray(out, "RGBA").save(os.path.join(OUT, "funnel.png"))


if __name__ == "__main__":
    main()

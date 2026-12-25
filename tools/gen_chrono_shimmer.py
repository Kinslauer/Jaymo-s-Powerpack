"""The shimmer of a Chrono's glyphs (client ChronoGlyphs, ChronoShimmer). Synthesised from sine tones, like
tools/gen_far_fall_sounds.py: nothing sampled, nothing borrowed.

    python3 tools/gen_chrono_shimmer.py      (needs numpy and ffmpeg with libvorbis)

Writes sounds/chrono/glyph_shimmer.ogg, mono, a seamless loop: tiny glass bells high over a very soft bed. Every bell
that runs past the end carries on at the start, and the bed turns a whole number of times, so the loop has no seam.
"""
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(__file__))
import gen_blast_sounds as g  # noqa: E402

RATE = g.RATE
SECONDS = 6
BELLS = 54
# a major pentatonic up high (Hz): any few of them together sound sweet
NOTES = [1760.0, 1975.5, 2217.5, 2637.0, 2960.0, 3520.0, 3951.1, 4434.9, 5274.0]
# a struck glass's overtones: ratio, strength, how fast it dies against the main tone
PARTIALS = [(1.0, 1.0, 1.0), (2.76, 0.35, 0.5), (5.4, 0.1, 0.25)]


def shimmer(seed):
    rng = np.random.default_rng(seed)
    n = RATE * SECONDS
    x = np.zeros(n)
    for i in range(BELLS):
        at = int((i + rng.uniform(0.0, 0.9)) / BELLS * n)
        note = NOTES[rng.integers(len(NOTES))] * rng.uniform(0.997, 1.003)
        decay = rng.uniform(0.18, 0.5)
        k = int(RATE * decay * 6)
        t = np.arange(k) / RATE
        bell = sum(a * np.sin(2 * np.pi * note * r * t) * np.exp(-t / (decay * d)) for r, a, d in PARTIALS if note * r < 14000)
        bell *= 1.0 - np.exp(-t / 0.006)
        np.add.at(x, (at + np.arange(k)) % n, bell * rng.uniform(0.25, 1.0))
    t = np.arange(n) / RATE
    for f in (880.0, 1320.0, 1760.0):
        # whole turns in the loop, each swelling and sinking once or twice through it
        swell = 0.5 + 0.5 * np.sin(2 * np.pi * rng.integers(1, 3) * t / SECONDS + rng.uniform(0, 6.28))
        x += 0.07 * np.sin(2 * np.pi * round(f * SECONDS) / SECONDS * t) * swell
    return g.norm(x, 0.8)


if __name__ == "__main__":
    g.OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "jaymospowers", "sounds", "chrono")
    g.write("glyph_shimmer", shimmer(23))
    print("wrote glyph_shimmer.ogg")

"""Far sounds of a tree (or a building) coming down, heard a long way off. Synthesised from noise and tones, like
tools/gen_blast_sounds.py (whose helpers this uses): nothing sampled, nothing borrowed.

    python3 tools/gen_far_fall_sounds.py      (needs numpy and ffmpeg with libvorbis)

Writes mono .ogg files into src/main/resources/assets/jaymospowers/sounds/fall/:
  far_crack_1..3   a trunk giving way far off: a dull crack, a few splinters after it and a short low groan
  far_thud_1..3    a trunk (or a wall) landing far off: a deep thump, a bounce or two and a soft rolling settle
Both are already dark (the air takes the rest of their top end in game). Re-run to change them; the seeds keep every
file the same from run to run.
"""
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(__file__))
import gen_blast_sounds as g  # noqa: E402

RATE = g.RATE
g.OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "jaymospowers", "sounds", "fall")


def far_crack(seed):
    rng = np.random.default_rng(seed)
    n = int(RATE * 1.6)
    t = np.arange(n) / RATE
    # the snap: a short burst of mid noise, rounded off by distance
    snap = g.bandpass_fast(rng.standard_normal(n), 150, 1400) * g.env(n, 0.001, 0.05) * 1.3
    # splinters: a few dull ticks after it, thinning out
    splinter = np.zeros(n)
    for _ in range(14):
        at = int(RATE * (0.04 + rng.exponential(0.18)))
        if at >= n - 3000:
            continue
        k = int(rng.uniform(400, 2200))
        tick = g.bandpass_fast(rng.standard_normal(k), 120, 900) * g.env(k, 0.0008, 0.02)
        splinter[at:at + k] += tick * rng.uniform(0.2, 0.6) * np.exp(-at / RATE / 0.45)
    # the groan: a low wavering tone as the trunk tears over
    f = 95.0 + 25.0 * np.exp(-t / 0.4) + 6.0 * np.sin(2 * np.pi * 5.5 * t)
    groan = np.sin(2 * np.pi * np.cumsum(f) / RATE) * g.env(n, 0.08, 0.45) * 0.35
    body = g.lowpass_fast(rng.standard_normal(n), 220) * g.env(n, 0.01, 0.3) * 0.8
    x = snap + splinter + groan + body
    x *= np.minimum(1.0, (n - np.arange(n)) / (RATE * 0.25))
    return g.norm(x, 0.9)


def far_thud(seed):
    rng = np.random.default_rng(seed)
    n = int(RATE * 3.0)
    t = np.arange(n) / RATE
    boom = g.thump(n, rng, 75, 28, 0.45) * 1.3
    # a bounce or two as the trunk settles
    for k in range(int(rng.integers(1, 3))):
        at = rng.uniform(0.18, 0.55)
        s = int(RATE * at)
        m = n - s
        boom[s:] += g.thump(m, rng, 60, 30, 0.25) * rng.uniform(0.3, 0.55)
    # the earth's answer: a low rumble that rolls on, and the crown's hush on top, dulled
    rumble = g.lowpass_fast(rng.standard_normal(n), 160) * g.env(n, 0.02, 0.8) * 1.6
    hush = g.bandpass_fast(rng.standard_normal(n), 300, 1500) * g.env(n, 0.05, 0.35) * 0.25
    swell = 1.0 + 0.4 * np.exp(-((t - rng.uniform(0.5, 1.1)) / 0.4) ** 2)
    x = boom + rumble * swell + hush
    x *= np.minimum(1.0, (n - np.arange(n)) / (RATE * 0.3))
    return g.norm(x, 0.95)


if __name__ == "__main__":
    for i in range(3):
        g.write(f"far_crack_{i + 1}", far_crack(50 + i))
        g.write(f"far_thud_{i + 1}", far_thud(60 + i))
    print("wrote", sorted(os.listdir(g.OUT)))

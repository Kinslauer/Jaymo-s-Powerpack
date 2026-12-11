"""Kitchen's sheathe sounds, for combat mode going off in Vanilla+ (synthesised, nothing sampled).

    python3 tools/gen_sheathe_sounds.py      (needs numpy and ffmpeg with libvorbis)

Writes kitchen/src/main/resources/assets/jaymoskitchen/sounds/blade/sheathe_1..3.ogg: a blade going home, a scrape that
falls as it slides in (the draw's, gen_blade_sounds.py, turned about) and the soft knock of the guard meeting the scabbard.
Its own seed, so re-running it changes no other file.
"""
import os

import numpy as np

import gen_blade_sounds as blade

RATE = blade.RATE
blade.OUT = os.path.join(os.path.dirname(__file__), "..", "kitchen", "src", "main", "resources", "assets", "jaymoskitchen", "sounds", "blade")


def sheathe(rng):
    """A blade sheathed: a scrape that falls as it goes in, then the guard's soft knock on the scabbard's mouth."""
    seconds = 0.46
    n = int(seconds * RATE)
    t = np.arange(n) / n
    noise = rng.standard_normal(n)
    fall = blade.band(noise, 4000, 10000) * (1.0 - t) + blade.band(noise, 1500, 4500) * t
    grain = 0.6 + 0.4 * np.sin(2 * np.pi * (260 - 200 * t) * t * seconds)
    scrape = fall * grain * np.minimum(1.0, t * 25.0) * np.exp(-((t - 0.4) ** 2) / 0.09)
    ts = np.arange(n) / RATE
    start = int(n * 0.8)
    tail = ts[: n - start]
    knock = np.zeros(n)
    f = 180 + 60 * rng.random()
    knock[start:] = (np.sin(2 * np.pi * f * tail) * np.exp(-38.0 * tail)
                     + blade.band(rng.standard_normal(n - start), 600, 3000) * np.exp(-90.0 * tail) * 0.8) * 0.7
    return scrape + knock


def main():
    rng = np.random.default_rng(4417)
    for i in range(1, 4):
        blade.save("sheathe_%d" % i, sheathe(rng))


if __name__ == "__main__":
    main()

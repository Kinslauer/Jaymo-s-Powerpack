"""The sounds of a ship's engine (Powers pod/ShipSounds), synthesised from tones and noise: nothing sampled, nothing borrowed.

    python3 tools/gen_ship_sounds.py      (needs numpy and ffmpeg with libvorbis)

The ships are the Tinkerer's, so under the fire there is always clockwork turning over. Mono .ogg files into
src/main/resources/assets/jaymospowers/sounds/ship/. The loops (the first three, and charge) are made of whole turns, so they join end to end:
  hum      the works ticking over, engine cut or not
  burn     the engine pushing
  roar     the boost over the engine
  light    the boost lighting: a thump, then the roar catching
  charge   a jump winding up (a loop; the game raises its pitch as it charges)
  leap     the leap: a crack, then the dark tearing past and falling away
  snare    raiders' snare taking hold: the ship dragged down out of its leap, its frame groaning
Re-run to change them; the seed keeps every file the same from run to run.
"""
import os
import subprocess
import tempfile
import wave

import numpy as np

RATE = 44100
OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "jaymospowers", "sounds", "ship")
SECONDS = 4
N = RATE * SECONDS
T = np.arange(N) / RATE


def shaped(x, gain):
    """Filtered round the whole length at once, so noise shaped this way loops without a seam."""
    spec = np.fft.rfft(x) * gain(np.fft.rfftfreq(len(x), 1.0 / RATE))
    return np.fft.irfft(spec, len(x))


def band(x, lo, hi):
    return shaped(x, lambda f: 1.0 / (1.0 + (f / hi) ** 4) / (1.0 + (lo / np.maximum(f, 1.0)) ** 4))


def unit(x):
    return x / np.max(np.abs(x))


def tone(hz, phase=0.0):
    """A tone that turns a whole number of times in the loop."""
    return np.sin(2 * np.pi * round(hz * SECONDS) / SECONDS * T + phase)


def save(name, x, level):
    os.makedirs(OUT, exist_ok=True)
    data = (np.clip(unit(x) * level, -1, 1) * 32767).astype("<i2")
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as f:
        path = f.name
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(data.tobytes())
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", path, "-map_metadata", "-1", "-fflags", "+bitexact", "-flags:a", "+bitexact",
                    "-c:a", "libvorbis", "-q:a", "4", os.path.join(OUT, name + ".ogg")], check=True)
    os.unlink(path)


def main():
    rng = np.random.default_rng(26122026)
    noise = lambda n=N: rng.standard_normal(n)
    # the works: a low purr, geared teeth at eleven a second, a soft tick on every other one
    purr = tone(49) + 0.6 * tone(73.5, 1.0) + 0.35 * tone(98, 0.4) + 0.12 * tone(147, 2.0)
    teeth = 0.78 + 0.22 * np.sin(2 * np.pi * 11 * T) ** 3
    ticks = np.zeros(N)
    for k in range(SECONDS * 11 // 2):
        at = int(k * 2 / 11 * RATE)
        n = int(0.03 * RATE)
        t = np.arange(n) / RATE
        ticks[at:at + n] += np.exp(-t / 0.004) * (np.sin(2 * np.pi * (1500 + 120 * (k % 3)) * t) + 0.5 * np.sin(2 * np.pi * 2330 * t))
    hum = unit(purr) * teeth + 0.30 * unit(band(noise(), 40, 160)) + 0.05 * ticks
    save("hum", hum, 0.7)
    # the engine: air and fire pushed through a bell, fluttering
    flutter = 0.8 + 0.2 * unit(band(noise(), 2, 9))
    burn = unit(band(noise(), 60, 420)) * flutter + 0.35 * unit(band(noise(), 400, 1400)) * flutter + 0.35 * unit(tone(65) + 0.5 * tone(130.5, 1.2))
    save("burn", burn, 0.8)
    # the boost: the same torn open, with a crackle in it
    crackle = band(np.where(rng.random(N) > 0.9992, rng.standard_normal(N) * 14, 0.0), 300, 5000)
    roar = unit(band(noise(), 45, 700)) * flutter + 0.55 * unit(band(noise(), 600, 3200)) * flutter + 0.25 * unit(crackle) + 0.3 * unit(tone(43.5) + tone(87, 0.7))
    save("roar", np.tanh(1.6 * unit(roar)), 0.85)
    # lighting it: a thump that drops, a breath in, and the roar catching
    n = int(1.3 * RATE)
    t = np.arange(n) / RATE
    thump = np.sin(2 * np.pi * (38 * t + 60 * 0.09 * (1 - np.exp(-t / 0.09)))) * np.exp(-t / 0.22)
    catch = np.minimum(1.0, t / 0.05) * np.exp(-t / 0.42)
    fire = band(noise(n), 50, 1100) * catch
    hiss = band(noise(n), 1200, 5200) * np.minimum(1.0, t / 0.02) * np.exp(-t / 0.16)
    tail = np.minimum(1.0, (n - np.arange(n)) / (0.1 * RATE))
    save("light", (unit(thump) + 0.9 * unit(fire) + 0.35 * unit(hiss)) * tail, 0.95)

    # the drive winding up: beating tones over spinning geartrain, brighter than the hum
    spin = 0.7 + 0.3 * np.sin(2 * np.pi * 14 * T)
    whine = tone(110) + 0.8 * tone(111.5, 0.6) + 0.6 * tone(220.5, 1.1) + 0.45 * tone(331, 2.2) + 0.25 * tone(552, 0.3) + 0.12 * tone(884, 1.9)
    save("charge", unit(whine) * spin + 0.25 * unit(band(noise(), 700, 3000)) * spin, 0.7)
    # the leap
    n = int(2.4 * RATE)
    t = np.arange(n) / RATE
    tail = np.minimum(1.0, (n - np.arange(n)) / (0.25 * RATE))
    crack = band(noise(n), 200, 6000) * np.exp(-t / 0.05) + 1.2 * np.sin(2 * np.pi * (34 * t + 90 * 0.12 * (1 - np.exp(-t / 0.12)))) * np.exp(-t / 0.35)
    rush = band(noise(n), 120, 1600) * np.minimum(1.0, t / 0.3) * np.exp(-np.maximum(0.0, t - 1.2) / 0.35)
    slide = np.sin(2 * np.pi * np.cumsum(620 * np.exp(-t / 0.9) + 60) / RATE) * np.exp(-t / 0.8)
    save("leap", (unit(crack) + 0.8 * unit(rush) + 0.25 * slide) * tail, 0.95)
    # the snare: everything run down at once, and iron groaning
    drop = np.sin(2 * np.pi * np.cumsum(420 * np.exp(-t / 0.4) + 38) / RATE) * np.exp(-t / 0.9)
    wobble = 1.0 + 0.04 * np.sin(2 * np.pi * 5.3 * t)
    groan = sum(a * np.sin(2 * np.pi * np.cumsum(f * wobble * (1 - 0.12 * t)) / RATE) for f, a in ((97, 1.0), (143, 0.7), (231, 0.5), (377, 0.25)))
    groan = groan * (0.6 + 0.4 * unit(band(noise(n), 3, 20))) * np.minimum(1.0, t / 0.2) * np.exp(-t / 1.1)
    clang = sum(np.sin(2 * np.pi * f * t) * np.exp(-t / d) for f, d in ((311, 0.5), (523, 0.35), (797, 0.2), (1213, 0.12)))
    save("snare", (0.9 * unit(drop) + 0.7 * unit(groan) + 0.4 * unit(clang)) * tail, 0.9)


if __name__ == "__main__":
    main()

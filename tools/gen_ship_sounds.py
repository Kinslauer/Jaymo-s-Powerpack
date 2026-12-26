"""The sounds of a ship's engine (Powers pod/ShipSounds), synthesised from tones and noise: nothing sampled, nothing borrowed.

    python3 tools/gen_ship_sounds.py      (needs numpy and ffmpeg with libvorbis)

The ships are the Tinkerer's, so under the fire there is always clockwork turning over. Mono .ogg files into
src/main/resources/assets/jaymospowers/sounds/ship/. The three loops are made of whole turns, so they join end to end:
  hum      the works ticking over, engine cut or not
  burn     the engine pushing
  roar     the boost over the engine
  light    the boost lighting: a thump, then the roar catching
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


if __name__ == "__main__":
    main()

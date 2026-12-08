"""Synthesizes Kitchen's thirst cough and cold teeth chatter (Andy's thirst and shivering picks, 2026-12-08):
kitchen/src/main/resources/assets/jaymoskitchen/sounds/climate/dry_cough_<n>.ogg and chatter_<n>.ogg. Run it from the
repository root:

    python3 -I tools/gen_cold_thirst_sounds.py

Dry cough: one or two short, hacking coughs from a parched throat, breathier and higher than the blight's wet cough
(tools/gen_blight_cough.py), with no rattle and no phlegm. Chatter: a run of small hard clicks, teeth knocking together
11 to 16 times a second, unevenly, swelling and fading. Mono (the game places them at the player). Generated from
nothing: no recordings, no samples. Needs numpy and ffmpeg with libvorbis. The same seed gives the same files.
"""
import os
import subprocess
import tempfile
import wave

import numpy as np

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "kitchen", "src", "main", "resources", "assets", "jaymoskitchen", "sounds", "climate")
SR = 44100
COUGHS = 3
CHATTERS = 3
rng = np.random.default_rng(1208)


def band(x, low, high):
    """Band-pass by FFT (smooth edges)."""
    spec = np.fft.rfft(x)
    f = np.fft.rfftfreq(len(x), 1.0 / SR)
    gain = 1.0 / (1.0 + (low / np.maximum(f, 1.0)) ** 4) / (1.0 + (f / high) ** 4)
    return np.fft.irfft(spec * gain, len(x))


def hack(length, pitch):
    """One dry cough: a sharp onset of air through a tight throat, a thin rasp of voice, gone quickly."""
    n = int(length * SR)
    t = np.arange(n) / SR
    env = (1.0 - np.exp(-t / 0.004)) * np.exp(-t / (length * 0.25))
    breath = band(rng.standard_normal(n), 700.0, 4200.0)
    f0 = pitch * (1.0 - 0.25 * t / length)
    phase = 2.0 * np.pi * np.cumsum(f0) / SR
    rasp = band(np.sign(np.sin(phase)) * 0.4 + rng.standard_normal(n) * 0.2, 300.0, 2600.0)
    out = (breath * 1.0 + rasp * 0.3) * env
    return out / (np.max(np.abs(out)) + 1e-9)


def cough(index):
    hacks = 1 + index % 2
    pitch = rng.uniform(220.0, 280.0)
    parts = []
    for h in range(hacks):
        parts.append(hack(rng.uniform(0.10, 0.16), pitch * (1.0 - 0.05 * h)))
        if h < hacks - 1:
            parts.append(np.zeros(int(rng.uniform(0.06, 0.1) * SR)))
    out = np.concatenate(parts + [np.zeros(int(0.04 * SR))])
    return out / (np.max(np.abs(out)) + 1e-9) * 0.8


def click(length):
    """One knock of teeth: a few milliseconds of bright noise with a tiny hollow ring."""
    n = int(length * SR)
    t = np.arange(n) / SR
    env = np.exp(-t / 0.0025)
    tick = band(rng.standard_normal(n), 1800.0, 7000.0) * env
    ring = np.sin(2.0 * np.pi * rng.uniform(2400.0, 3200.0) * t) * np.exp(-t / 0.004) * 0.4
    return tick + ring


def chatter(index):
    length = rng.uniform(0.7, 1.1)
    n = int(length * SR)
    out = np.zeros(n + SR // 10)
    at = 0.0
    rate = rng.uniform(11.0, 16.0)
    while at < length:
        swell = np.sin(np.pi * at / length) ** 0.7
        c = click(0.02) * swell * rng.uniform(0.6, 1.0)
        i = int(at * SR)
        out[i:i + len(c)] += c
        at += (1.0 / rate) * rng.uniform(0.75, 1.3)
    return out / (np.max(np.abs(out)) + 1e-9) * 0.7


def write(path, samples):
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as tmp:
        name = tmp.name
    try:
        with wave.open(name, "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(SR)
            w.writeframes((np.clip(samples, -1.0, 1.0) * 32767).astype("<i2").tobytes())
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", name, "-c:a", "libvorbis", "-q:a", "4", path], check=True)
    finally:
        os.remove(name)


def main():
    os.makedirs(OUT, exist_ok=True)
    for i in range(COUGHS):
        write(os.path.join(OUT, "dry_cough_%d.ogg" % i), cough(i))
    for i in range(CHATTERS):
        write(os.path.join(OUT, "chatter_%d.ogg" % i), chatter(i))
    print("wrote %d coughs and %d chatters to %s" % (COUGHS, CHATTERS, OUT))


if __name__ == "__main__":
    main()

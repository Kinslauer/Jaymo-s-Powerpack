"""The two layers under every melee blow that lands (HitWeight), synthesised from noise and tones (nothing sampled).

    python3 tools/gen_impact_layers.py      (needs numpy and ffmpeg with libvorbis)

Andy's AAA polish tips (2026-12-02): "split hit sounds into a low-frequency punchy layer and a high-frequency crisp layer".
Writes mono .ogg files into src/main/resources/assets/jaymospowers/sounds/impact/:
  low_1..4     the weight: a short thump that drops in pitch, felt more than heard (40 to 160 Hz, no high end at all)
  crisp_1..4   the contact: a dry, bright tick with a hint of slap, gone in a few hundredths of a second
They sit under the blow's own sounds (the weapon's, the body's, Combo Clash's) and say nothing about the material: the
material sounds (HitSounds, MetalHits, the armour sounds) keep that job. Re-run to change them; the seeds keep every file
the same from run to run.
"""
import os
import subprocess
import tempfile
import wave

import numpy as np

RATE = 44100
OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "jaymospowers", "sounds", "impact")


def band(x, low, high, order=4):
    """Noise kept between two frequencies, done in the frequency domain."""
    spec = np.fft.rfft(x)
    f = np.fft.rfftfreq(len(x), 1.0 / RATE)
    spec *= 1.0 / (1.0 + (f / high) ** order)
    spec *= 1.0 - 1.0 / (1.0 + (f / max(low, 1.0)) ** order)
    return np.fft.irfft(spec, len(x))


def save(name, x, peak_to=0.89):
    x = np.asarray(x, dtype=np.float64)
    peak = np.max(np.abs(x))
    if peak > 0:
        x = x / peak * peak_to
    pcm = (x * 32767).astype(np.int16)
    os.makedirs(OUT, exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        path = os.path.join(tmp, name + ".wav")
        with wave.open(path, "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(RATE)
            w.writeframes(pcm.tobytes())
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", path, "-c:a", "libvorbis", "-q:a", "5",
                        os.path.join(OUT, name + ".ogg")], check=True)


def low(rng, start, end):
    """The punch: a sine that falls from start to end Hz as it dies, a soft knock of low noise on its front."""
    seconds = 0.26
    n = int(seconds * RATE)
    t = np.arange(n) / RATE
    freq = end + (start - end) * np.exp(-28.0 * t)
    phase = 2 * np.pi * np.cumsum(freq) / RATE
    body = np.sin(phase) * np.exp(-13.0 * t)
    # a second, lower partial for chest
    body += 0.35 * np.sin(phase * 0.5 + rng.random()) * np.exp(-9.0 * t)
    knock = band(rng.standard_normal(n), 60, 320) * np.exp(-70.0 * t) * 0.9
    out = body + knock
    # no clicks in: a 2 ms rise
    out *= np.minimum(1.0, np.arange(n) / (RATE * 0.002))
    return band(out, 20, 220, order=6)


def crisp(rng, centre):
    """The contact: a very short bright tick of noise, a touch of slap just under it."""
    seconds = 0.12
    n = int(seconds * RATE)
    t = np.arange(n) / RATE
    noise = rng.standard_normal(n)
    tick = band(noise, centre * 0.6, centre * 2.2) * np.exp(-180.0 * t)
    slap = band(noise, 1200, 3500) * np.exp(-90.0 * t) * 0.45
    out = (tick + slap) * np.minimum(1.0, np.arange(n) / 12.0)
    return band(out, 900, 16000)


def main():
    rng = np.random.default_rng(20261202)
    for i, (start, end) in enumerate(((150, 55), (135, 50), (165, 60), (120, 45)), 1):
        save("low_%d" % i, low(rng, start, end))
    for i, centre in enumerate((4200, 5200, 3600, 6000), 1):
        save("crisp_%d" % i, crisp(rng, centre), peak_to=0.8)


if __name__ == "__main__":
    main()

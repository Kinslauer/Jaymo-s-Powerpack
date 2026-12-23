"""Our own beheading sounds, synthesised from noise and tones (nothing sampled, nothing borrowed).

    python3 tools/gen_decapitation_sounds.py      (needs numpy and ffmpeg with libvorbis)

Andy (2026-12-23): "add a sound effect to a decapitation, like a crushing gourd and ripping paper".

Writes mono .ogg files into src/main/resources/assets/jaymospowers/sounds/gore/:
  decapitation_1..4   a head coming off: a gourd caving in (a sharp crack, a hollow knock, a wet crunch of pulp), and over
                      its tail a fibrous rip, as of thick paper torn slowly then fast
Re-run to change them; the seeds keep every file the same from run to run.
"""
import os
import subprocess
import tempfile
import wave

import numpy as np

RATE = 44100
OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "jaymospowers", "sounds", "gore")


def band(x, low, high, order=4):
    """Noise kept between two frequencies, done in the frequency domain."""
    spec = np.fft.rfft(x)
    f = np.fft.rfftfreq(len(x), 1.0 / RATE)
    spec *= 1.0 / (1.0 + (f / high) ** order)
    spec *= 1.0 - 1.0 / (1.0 + (f / max(low, 1.0)) ** order)
    return np.fft.irfft(spec, len(x))


def save(name, x):
    x = np.asarray(x, dtype=np.float64)
    peak = np.max(np.abs(x))
    if peak > 0:
        x = x / peak * 0.89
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


def gourd(rng, n):
    """A gourd caving in: the rind's crack, the hollow inside knocking once, then the pulp crunching wet as it gives."""
    t = np.arange(n) / RATE
    out = np.zeros(n)
    # the rind cracks: a very short broadband snap
    snap_len = int(0.006 * RATE)
    snap = rng.standard_normal(snap_len) * np.exp(-np.arange(snap_len) / (0.0012 * RATE))
    out[:snap_len] += band(snap, 900, 9000) * 1.4
    # the hollow inside: a few damped resonances (a gourd's knock), each a little off from the last
    base = 150 + 50 * rng.random()
    for k, (ratio, decay, gain) in enumerate(((1.0, 0.09, 1.0), (1.83, 0.06, 0.6), (2.95, 0.04, 0.35), (4.4, 0.025, 0.2))):
        f = base * ratio * (1.0 + 0.04 * (rng.random() - 0.5))
        out += gain * np.sin(2 * np.pi * f * t + rng.random() * 6.28) * np.exp(-t / decay) * np.minimum(1.0, t * 2000)
    # the knock is a muffled one: noise through the same body
    knock = band(rng.standard_normal(n), base * 0.8, base * 5.0) * np.exp(-t / 0.05) * 0.8
    out += knock
    # the pulp crunching: a run of small wet cracks, thick at first and thinning out
    crunch = np.zeros(n)
    count = 70 + rng.integers(30)
    for _ in range(count):
        at = int(abs(rng.normal(0.0, 0.07)) * RATE) + int(0.004 * RATE)
        length = int((0.002 + 0.006 * rng.random()) * RATE)
        if at + length >= n:
            continue
        blip = rng.standard_normal(length) * np.exp(-np.arange(length) / (length * 0.3))
        crunch[at:at + length] += blip * (0.4 + rng.random()) * np.exp(-at / (0.12 * RATE))
    out += band(crunch, 700, 4500) * 1.1
    # the wet give under it all: low, soft, squashed
    squash = band(rng.standard_normal(n), 120, 900) * np.exp(-((t - 0.05) ** 2) / 0.004) * 0.7
    out += squash
    return out


def rip(rng, n, start, length):
    """Thick paper tearing: a stick-slip run of tiny fibre snaps, slow to start, quick through the middle, ending sharp."""
    out = np.zeros(n)
    s = int(start * RATE)
    m = min(int(length * RATE), n - s)
    if m <= 0:
        return out
    u = np.arange(m) / m
    # how fast the fibres go: it catches, then runs (an irregular rate, rising then falling away)
    rate = 300 + 1500 * np.sin(np.pi * np.clip(u * 1.15, 0, 1)) ** 1.5
    rate *= 1.0 + 0.5 * band(rng.standard_normal(m), 3, 25) / 0.05
    rate = np.clip(rate, 80, 4000)
    snaps = np.zeros(m)
    acc = 0.0
    for i in range(m):
        acc += rate[i] / RATE
        if acc >= 1.0:
            acc -= 1.0
            snaps[i] = rng.standard_normal() * (0.5 + rng.random())
    # each fibre's snap is a tiny bright click
    kernel_len = int(0.0015 * RATE)
    kernel = np.exp(-np.arange(kernel_len) / (kernel_len * 0.25))
    fibres = np.convolve(snaps, kernel)[:m]
    texture = band(fibres, 1400, 7500) + 0.25 * band(rng.standard_normal(m), 1800, 6000)
    envelope = np.minimum(1.0, u * 12.0) * (0.55 + 0.45 * np.sin(np.pi * u)) * np.minimum(1.0, (1.0 - u) * 25.0)
    # the last of it gives way at once: a final, louder tear
    envelope *= 1.0 + 1.4 * np.exp(-((u - 0.9) ** 2) / 0.002)
    out[s:s + m] = texture * envelope
    return out


def decapitation(seed):
    rng = np.random.default_rng(seed)
    seconds = 0.7
    n = int(seconds * RATE)
    crush = gourd(rng, n)
    tear = rip(rng, n, 0.03 + 0.04 * rng.random(), 0.38 + 0.2 * rng.random())
    crush /= np.max(np.abs(crush))
    tear /= max(np.max(np.abs(tear)), 1e-9)
    x = crush + tear * (0.8 + 0.15 * rng.random())
    t = np.arange(n) / n
    # nothing clicks at the very end
    x *= np.minimum(1.0, (1.0 - t) * 30.0)
    return x


def main():
    for k in range(1, 5):
        save(f"decapitation_{k}", decapitation(4100 + k * 37))


if __name__ == "__main__":
    main()

"""Synthesizes the barbarian, orc and goblin camps' calls (CampAlarm, WarDrums), each built up in layers of horns, drums and
voices (Andy, 2026-12-23: "all the encampment blares should be layered and longer, the orcs the longest"):
  kingdoms/src/main/resources/assets/jaymoskingdoms/sounds/camp_alarm/
    <kind>_1..4.ogg          the camp alarm: goblins 8 s, barbarians 11 s, orcs 15 s
    <kind>_answer_1..2.ogg   someone else in the camp taking the alarm up
    <kind>_crest_1..2.ogg    a band on the march, as it first comes into sight: goblins 4 s, barbarians 6 s, orcs 9 s
    goblin_racket_1..4.ogg   4 s of the goblins' din (pots and pans, drums, horns, yelling), played in overlapping waves
    drum_heavy_1..3.ogg, drum_light_1..3.ogg   one stroke of a drummer's drum (Drummers)
  barbarian: war horns one over another and the raiders' shouts; orc: war drums, tusk-horns and guttural chants;
  goblin: hand-drums and rattles, crooked horns and yips.

Run from the repository root:

    python tools/gen_camp_alarm_sounds.py

All files are mono 44.1 kHz Ogg Vorbis so Minecraft positions them in 3D at the blower.
Everything is synthesized from scratch with numpy and encoded with ffmpeg (libvorbis).
Deterministic seeds ensure identical output on every run.
"""
import os
import subprocess
import tempfile
import wave

import numpy as np

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT_DIR = os.path.join(
    ROOT, "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms", "sounds", "camp_alarm"
)
SR = 44100


def t_axis(seconds):
    return np.arange(int(seconds * SR)) / SR


def spectrum_filter(x, gain_fn):
    spec = np.fft.rfft(x)
    f = np.fft.rfftfreq(len(x), 1.0 / SR)
    spec *= gain_fn(f)
    return np.fft.irfft(spec, len(x))


def lowpass(x, cutoff):
    return spectrum_filter(x, lambda f: 1.0 / (1.0 + (f / cutoff) ** 4))


def bandpass(x, lo, hi):
    return spectrum_filter(
        x,
        lambda f: (1.0 / (1.0 + (f / hi) ** 4)) * (1.0 / (1.0 + (lo / np.maximum(f, 1.0)) ** 4)),
    )


def formants(x, peaks, floor=0.06):
    def gain(f):
        g = np.full_like(f, floor)
        for center, width, amp in peaks:
            g = g + amp / (1.0 + ((f - center) / width) ** 2)
        return g

    return spectrum_filter(x, gain)


def place(out, sound, at):
    start = int(at * SR)
    if start >= len(out) or start + len(sound) <= 0:
        return
    src_start = max(0, -start)
    dst_start = max(0, start)
    dst_end = min(len(out), start + len(sound))
    out[dst_start:dst_end] += sound[src_start : src_start + (dst_end - dst_start)]


def env_curve(n, points):
    t = np.linspace(0.0, 1.0, n)
    xs, ys = zip(*points)
    return np.interp(t, xs, ys)


def outdoor_reverb(x, rng, seconds=1.3, decay=0.28, wet=0.22, hi=2800.0):
    n = int(seconds * SR)
    ir = rng.standard_normal(n) * np.exp(-np.arange(n) / (decay * SR))
    for delay_s, amp in ((0.045, 0.45), (0.11, 0.30), (0.21, 0.18)):
        idx = int(delay_s * SR)
        if idx < n:
            ir[idx] += amp
    ir = bandpass(ir, 70.0, hi)
    norm_val = np.sqrt(np.sum(ir ** 2))
    if norm_val > 0:
        ir /= norm_val
    size = 1 << int(np.ceil(np.log2(len(x) + n)))
    tail = np.fft.irfft(np.fft.rfft(x, size) * np.fft.rfft(ir, size), size)[: len(x)]
    return x + wet * tail


# ---- Vocal / crowd shout & chant synthesizers ------------------------------------------------------------------------

VOWELS = {
    "ah": [(730, 110, 2.4), (1180, 150, 1.8), (2600, 260, 0.7)],
    "oh": [(480, 95, 2.5), (860, 130, 1.5), (2450, 240, 0.45)],
    "uh": [(420, 95, 2.4), (920, 140, 1.3), (2350, 250, 0.4)],
    "aw": [(590, 105, 2.4), (920, 135, 1.7), (2500, 250, 0.55)],
    "eh": [(560, 100, 2.1), (1850, 180, 1.9), (2650, 260, 0.75)],
    "ee": [(330, 80, 1.8), (2250, 200, 2.2), (3050, 280, 0.9)],
}


def single_voice(
    seconds,
    f0_pts,
    amp_pts,
    vowel,
    rng,
    tract_scale=1.0,
    grit=0.25,
    breath=0.22,
    sub_growl=0.0,
    onset_burst="h",
):
    """One shouting/chanting voice: warm glottal pulse with jitter, vocal tract formants, aspiration & guttural grit."""
    n = max(16, int(seconds * SR))
    t = np.arange(n) / SR
    f0 = env_curve(n, f0_pts)
    # Natural micro-jitter and slow vocal wander so voices sound human/alive
    jitter = 1.0 + 0.016 * lowpass(rng.standard_normal(n), 28.0) * 3.5
    wander = 1.0 + 0.012 * lowpass(rng.standard_normal(n), 5.0) * 4.5
    freq = np.maximum(40.0, f0 * jitter * wander)
    phase = np.cumsum(freq) / SR
    amp = env_curve(n, amp_pts)

    # Glottal source: warm Rosenberg-style harmonic roll-off (smooth, not organ-buzzy)
    glottal = np.zeros(n)
    max_k = min(22, int((SR * 0.4) / max(float(np.min(freq)), 50.0)))
    for k in range(1, max_k + 1):
        # Shouting emphasizes upper-mid harmonics slightly more than soft speech
        weight = 1.0 / (k ** 1.12)
        roll = 1.0 / (1.0 + (k * freq / (2800.0 * tract_scale)) ** 2)
        glottal += weight * roll * np.sin(2.0 * np.pi * k * phase + rng.uniform(0.0, 0.4))

    # Optional false-fold / subharmonic growl (especially for deep orc bellows)
    if sub_growl > 0.0:
        sub = np.sin(np.pi * phase) * (0.6 + 0.4 * np.sin(2.0 * np.pi * 24.0 * t))
        glottal += sub_growl * sub

    # Hoarse shout turbulence modulated by glottal cycle
    turbulence = bandpass(rng.standard_normal(n), 350.0 * tract_scale, 3200.0 * tract_scale)
    glottal = glottal + grit * 0.35 * turbulence * (0.45 + 0.55 * np.abs(np.sin(2.0 * np.pi * phase)))

    # Consonant/breath onset ("H" puff or guttural "G/K" throat burst)
    if onset_burst == "h":
        puff = bandpass(rng.standard_normal(n), 700.0 * tract_scale, 3600.0 * tract_scale) * np.exp(-t / 0.045)
        glottal += puff * (0.45 + breath)
    elif onset_burst == "g":
        burst = bandpass(rng.standard_normal(n), 180.0 * tract_scale, 1400.0 * tract_scale) * np.exp(-t / 0.028)
        glottal += burst * 0.75

    # Breathiness throughout the shout
    glottal += breath * 0.25 * bandpass(rng.standard_normal(n), 900.0 * tract_scale, 3800.0 * tract_scale)

    # Vocal tract formant filtering scaled by speaker size
    peaks = [(c * tract_scale, w * tract_scale, a) for c, w, a in VOWELS[vowel]]
    voiced = formants(glottal, peaks, floor=0.05)

    # Mild saturation for shouted intensity
    peak = np.max(np.abs(voiced))
    if peak > 0:
        voiced = np.tanh((voiced / peak) * 1.55)
    return voiced * amp


def crowd_shout(
    out,
    at,
    duration,
    rng,
    n_voices,
    pitch_range,
    vowels,
    tract_range=(0.92, 1.10),
    spread=0.11,
    contour="shout",
    grit=0.28,
    breath=0.24,
    sub_growl=0.0,
    onset_burst="h",
    gain=0.55,
):
    """Layers a chorus of camp members shouting or chanting together with realistic stagger & detuning."""
    buf_len = int((duration + spread + 0.25) * SR)
    crowd = np.zeros(buf_len)
    for i in range(n_voices):
        delay = rng.uniform(0.0, spread)
        dur = duration * rng.uniform(0.82, 1.15)
        base_f = rng.uniform(pitch_range[0], pitch_range[1])
        tract = rng.uniform(tract_range[0], tract_range[1])
        vowel = vowels[i % len(vowels)]

        if contour == "shout":
            # Energetic rising war-cry that peaks then falls off
            f_pts = [(0.0, base_f * 0.90), (0.14, base_f * 1.16), (0.55, base_f * 1.06), (1.0, base_f * 0.78)]
            a_pts = [(0.0, 0.0), (0.09, 0.95), (0.62, 0.88), (1.0, 0.0)]
        elif contour == "chant":
            # Punchy, grounded rhythmic chant syllable ("HUH!" / "HO!" / "HEY!")
            f_pts = [(0.0, base_f * 1.08), (0.18, base_f * 1.02), (0.75, base_f * 0.92), (1.0, base_f * 0.78)]
            a_pts = [(0.0, 0.0), (0.07, 1.0), (0.55, 0.85), (1.0, 0.0)]
        elif contour == "roar":
            # Long swelling battle bellow ("WAAAGH!" / "HAAAAH!")
            f_pts = [(0.0, base_f * 0.85), (0.18, base_f * 1.14), (0.65, base_f * 1.04), (1.0, base_f * 0.72)]
            a_pts = [(0.0, 0.0), (0.12, 0.90), (0.35, 1.0), (0.76, 0.86), (1.0, 0.0)]
        else:  # "yip" - frantic goblin yelp/shriek
            f_pts = [
                (0.0, base_f * 0.82),
                (0.22, base_f * 1.32),
                (0.55, base_f * 1.05),
                (0.80, base_f * 1.24),
                (1.0, base_f * 0.86),
            ]
            a_pts = [(0.0, 0.0), (0.08, 0.95), (0.65, 0.85), (1.0, 0.0)]

        v = single_voice(
            dur,
            f_pts,
            a_pts,
            vowel,
            rng,
            tract_scale=tract,
            grit=grit * rng.uniform(0.8, 1.25),
            breath=breath,
            sub_growl=sub_growl,
            onset_burst=onset_burst,
        )
        # Slightly varied distance/loudness per camp member
        place(crowd, v * rng.uniform(0.65, 1.05), delay)

    # Blend & sit naturally at camp distance (roll off harsh close-mic highs slightly)
    crowd = lowpass(crowd, 3400.0)
    peak = np.max(np.abs(crowd))
    if peak > 0:
        crowd = crowd / peak
    place(out, crowd * gain, at)


# ---- Instrument synthesizers -----------------------------------------------------------------------------------------


def war_horn_note(seconds, pitch_pts, amp_pts, rng, brightness=1.0, rasp=0.18, vib_rate=5.2, vib_depth=0.012):
    """Curved animal/ox war horn: rich brassy harmonic stack, lip-buzz onset, breath noise, horn-bore formants."""
    n = int(seconds * SR)
    t = np.arange(n) / SR
    pitch = env_curve(n, pitch_pts)
    vib_env = np.clip((t - 0.18) / 0.35, 0.0, 1.0)
    vibrato = 1.0 + vib_depth * vib_env * np.sin(2.0 * np.pi * vib_rate * t)
    drift = 1.0 + 0.008 * lowpass(rng.standard_normal(n), 4.0) * 5.0
    freq = pitch * vibrato * drift
    phase = np.cumsum(freq) / SR

    sig = np.zeros(n)
    amp_env = env_curve(n, amp_pts)
    for k in range(1, 22):
        harmonic_weight = (1.0 / (k ** (0.85 if k <= 5 else 1.25))) * (amp_env ** (0.25 * max(0, k - 2)))
        cutoff = 1800.0 * brightness
        roll = 1.0 / (1.0 + (k * pitch / cutoff) ** 2)
        sig += harmonic_weight * roll * np.sin(2.0 * np.pi * k * phase + 0.15 * k)

    sig = formants(
        sig,
        [(310, 110, 1.8), (680, 160, 1.5), (1250, 260, 0.9 * brightness), (2100, 420, 0.35 * brightness)],
        floor=0.18,
    )

    buzz = bandpass(rng.standard_normal(n), 220.0, 1400.0) * (0.4 + 0.6 * np.sin(2.0 * np.pi * phase))
    breath = bandpass(rng.standard_normal(n), 700.0, 3200.0) * (0.18 + 0.5 * np.exp(-t / 0.09))
    sig = sig + rasp * 0.28 * buzz + 0.12 * breath

    return np.tanh(sig * 1.45) * amp_env


def orc_drum_hit(hard, rng, pitch_base=44.0, decay=0.34, slap_gain=0.6):
    """Heavy taut-hide orc war drum: deep dropping boom, second membrane mode, leather slap, shell rumble."""
    t = t_axis(1.25)
    n = len(t)
    f = pitch_base + (38.0 * hard) * np.exp(-t / 0.048)
    boom = np.sin(2.0 * np.pi * np.cumsum(f) / SR) * np.exp(-t / (decay + 0.08 * hard))
    mode2 = np.sin(2.0 * np.pi * np.cumsum(f * 1.59) / SR + rng.uniform(0, 6.28)) * np.exp(-t / 0.15) * 0.38
    mode3 = np.sin(2.0 * np.pi * np.cumsum(f * 2.14) / SR + rng.uniform(0, 6.28)) * np.exp(-t / 0.08) * 0.22
    slap = bandpass(rng.standard_normal(n), 280.0, 2400.0) * np.exp(-t / 0.016) * slap_gain
    rumble = bandpass(rng.standard_normal(n), 35.0, 150.0) * np.exp(-t / 0.36) * 0.55
    attack = np.clip(t / 0.0025, 0.0, 1.0)
    return (boom * 1.35 + mode2 + mode3 + slap + rumble) * attack * hard


def orc_horn_blast(seconds, pitch_pts, amp_pts, rng):
    """Deep, rough orc tusk-horn: low fundamental, gritty sub-rattle, dark resonant growl."""
    n = int(seconds * SR)
    t = np.arange(n) / SR
    pitch = env_curve(n, pitch_pts)
    drift = 1.0 + 0.014 * lowpass(rng.standard_normal(n), 5.0) * 5.0
    freq = pitch * drift
    phase = np.cumsum(freq) / SR
    amp_env = env_curve(n, amp_pts)

    sig = np.zeros(n)
    for k in range(1, 20):
        w = 1.0 / (k ** 0.9)
        roll = 1.0 / (1.0 + (k * pitch / 1350.0) ** 2)
        sig += w * roll * np.sin(2.0 * np.pi * k * phase)

    rattle = 1.0 - 0.26 * (0.5 + 0.5 * np.sin(2.0 * np.pi * 26.0 * t))
    sig *= rattle
    sig = formants(sig, [(210, 75, 2.1), (520, 140, 1.5), (1050, 240, 0.7)], floor=0.14)
    grit = bandpass(rng.standard_normal(n), 180.0, 1100.0) * 0.22
    return np.tanh((sig + grit) * 1.8) * amp_env


def goblin_drum_tap(hard, rng, pitch_base=145.0):
    """Small tight-skinned goblin hand-drum / hollow log tap: snappy, fast decay, woody pop."""
    t = t_axis(0.28)
    n = len(t)
    f = pitch_base + (75.0 * hard) * np.exp(-t / 0.018)
    body = np.sin(2.0 * np.pi * np.cumsum(f) / SR) * np.exp(-t / 0.075)
    wood = np.sin(2.0 * np.pi * (pitch_base * 2.45) * t + rng.uniform(0, 6.28)) * np.exp(-t / 0.032) * 0.45
    snap = bandpass(rng.standard_normal(n), 700.0, 4200.0) * np.exp(-t / 0.010) * 0.65
    attack = np.clip(t / 0.0015, 0.0, 1.0)
    return (body + wood + snap) * attack * hard


def goblin_rattle(hard, rng):
    """Quick bone/gourd shaker burst for goblin camp clamor."""
    t = t_axis(0.12)
    n = len(t)
    grain = bandpass(rng.standard_normal(n), 2200.0, 6800.0)
    env = np.clip(t / 0.008, 0.0, 1.0) * np.exp(-t / 0.035)
    return grain * env * hard * 0.55


def goblin_horn_shriek(seconds, pitch_pts, amp_pts, rng, wobble_rate=14.0, wobble_depth=0.035):
    """Reedy, pinched crooked goblin horn / bone whistle: high nasal formants, wild warble, cracked edge."""
    n = int(seconds * SR)
    t = np.arange(n) / SR
    pitch = env_curve(n, pitch_pts)
    wobble = 1.0 + wobble_depth * np.sin(2.0 * np.pi * wobble_rate * t + rng.uniform(0, 6.28))
    jitter = 1.0 + 0.018 * lowpass(rng.standard_normal(n), 12.0) * 4.0
    freq = pitch * wobble * jitter
    phase = np.cumsum(freq) / SR
    amp_env = env_curve(n, amp_pts)

    sig = np.zeros(n)
    for k in range(1, 16):
        odd_boost = 1.25 if (k % 2 == 1) else 0.72
        roll = 1.0 / (1.0 + (k * pitch / 3600.0) ** 2)
        sig += (odd_boost / (k ** 0.95)) * roll * np.sin(2.0 * np.pi * k * phase)

    sig = formants(sig, [(780, 140, 1.7), (1650, 240, 1.9), (2950, 380, 0.9)], floor=0.10)
    chiff = bandpass(rng.standard_normal(n), 1400.0, 5200.0) * (0.20 + 0.55 * np.exp(-t / 0.05))
    return np.tanh((sig + chiff) * 1.65) * amp_env


# ---- Parts the calls are built from ------------------------------------------------------------------------------------


def note_hz(semitones):
    """Semitones above a low D: every kind's horns are tuned to it, so a camp's answers and its call agree."""
    return 73.416 * 2 ** (semitones / 12.0)


def tusk(out, at, seconds, semitones, rng, gain):
    """A long orc tusk-horn: scooped up to the note, swelling while the breath lasts, and let sag."""
    f = note_hz(semitones)
    a = min(0.4, 0.5 / seconds)
    place(out, gain * orc_horn_blast(
        seconds,
        [(0.0, f * 0.82), (a, f), (0.5, f * 1.012), (1.0 - a * 0.6, f), (1.0, f * 0.86)],
        [(0.0, 0.0), (a * 0.5, 0.55), (0.25 + a, 0.8), (0.8, 1.0), (1.0 - a * 0.35, 0.7), (1.0, 0.0)],
        rng,
    ), at)


def war_horn(out, at, seconds, semitones, rng, gain, brightness=1.1):
    """A long barbarian war horn, held."""
    f = note_hz(semitones)
    a = min(0.4, 0.3 / seconds)
    place(out, gain * war_horn_note(
        seconds,
        [(0.0, f * 0.86), (a, f), (0.8, f * 1.004), (1.0, f * 0.95)],
        [(0.0, 0.0), (a * 0.7, 0.8), (0.45, 1.0), (0.85, 0.9), (1.0, 0.0)],
        rng, brightness=brightness, rasp=0.2, vib_rate=4.9, vib_depth=0.010,
    ), at)


def crooked_horn(out, at, seconds, semitones, rng, gain, wobble_rate=16.0):
    """A goblin's crooked horn, cracking up to the note and never quite holding it."""
    f = note_hz(semitones)
    place(out, gain * goblin_horn_shriek(
        seconds,
        [(0.0, f * 0.84), (0.14, f * 1.02), (0.45, f * 0.97), (0.7, f * 1.05), (1.0, f * 0.84)],
        [(0.0, 0.0), (0.08, 0.88), (0.76, 0.84), (1.0, 0.0)],
        rng, wobble_rate=wobble_rate, wobble_depth=0.036,
    ), at)


def orc_voices(out, at, seconds, rng, gain, n=11, roar=False):
    crowd_shout(
        out, at, seconds, rng, n_voices=n, pitch_range=(64.0, 112.0),
        vowels=["ah", "aw", "oh"] if roar else ["uh", "oh"], tract_range=(0.74, 0.88),
        spread=0.22 if roar else 0.05, contour="roar" if roar else "chant",
        grit=0.48, breath=0.22, sub_growl=0.45, onset_burst="g", gain=gain,
    )


def raider_voices(out, at, seconds, rng, gain, n=10, roar=False):
    crowd_shout(
        out, at, seconds, rng, n_voices=n, pitch_range=(114.0, 210.0),
        vowels=["ah", "aw", "oh"] if roar else ["eh", "ah"], spread=0.22 if roar else 0.06,
        contour="roar" if roar else "chant", grit=0.3, gain=gain,
    )


def goblin_voices(out, at, seconds, rng, gain, n=8):
    crowd_shout(
        out, at, seconds, rng, n_voices=n, pitch_range=(270.0, 470.0),
        vowels=["ee", "eh", "ah"], tract_range=(1.20, 1.44), spread=0.12 if seconds < 0.35 else 0.26,
        contour="yip", grit=0.37, breath=0.25, gain=gain,
    )


def beats(start, end, slow, quick):
    """Stroke times from start to end, the gap closing from slow to quick seconds."""
    times = []
    t = start
    while t < end:
        times.append(t)
        t += slow + (quick - slow) * min(1.0, (t - start) / (end - start))
    return times


# ---- The calls: each builds up, layer on layer. (seconds in as a share of the whole call, semitones over the low D) ------


# Per version: the horns that come in one over another, and the drums' first and last gap.
ORC_CALLS = [
    ([(0.09, 0), (0.28, 7), (0.47, 12)], 1.10, 0.42),
    ([(0.05, 0), (0.30, 5), (0.52, 7)], 0.92, 0.46),
    ([(0.14, 0), (0.36, 3), (0.50, 12)], 1.20, 0.36),
    ([(0.07, -2), (0.26, 5), (0.50, 10)], 1.00, 0.40),
]
BARBARIAN_CALLS = [
    [(0.01, 12), (0.24, 19), (0.45, 24)],
    [(0.01, 12), (0.20, 12), (0.42, 19)],
    [(0.01, 7), (0.26, 12), (0.48, 19)],
    [(0.01, 12), (0.22, 15), (0.46, 22)],
]
GOBLIN_CALLS = [
    [(0.02, 30), (0.16, 34), (0.32, 31), (0.50, 36), (0.68, 37)],
    [(0.02, 34), (0.22, 36), (0.42, 33), (0.60, 38)],
    [(0.02, 29), (0.13, 31), (0.25, 34), (0.46, 31), (0.62, 36)],
    [(0.02, 28), (0.18, 33), (0.36, 35), (0.52, 32), (0.70, 38)],
]
# The last share of a call is its horns and echo dying away.
RING = 0.10


def orc_call(rng, seconds, version):
    """War drums first and quickening, a chant on the heavy strokes, tusk-horns piling up over them, and a roar to end on."""
    horns, slow, quick = ORC_CALLS[version]
    out = np.zeros(int(seconds * SR))
    end = seconds * (1.0 - RING)
    strokes = beats(0.02, end - 0.5, slow, quick)
    for i, at in enumerate(strokes):
        grown = at / end
        heavy = i % 4 == 0
        hard = (1.15 if heavy else 0.86 if i % 2 == 0 else 0.7) * (0.8 + 0.35 * grown)
        place(out, orc_drum_hit(hard, rng, pitch_base=41.0 if heavy else 52.0, decay=0.36, slap_gain=0.75), at)
        if grown > 0.45 and i % 2:
            # (the smaller drums join, between the strokes)
            place(out, orc_drum_hit(0.5, rng, pitch_base=70.0), at + 0.5 * quick)
        if i % 2 == 0 and at < end - 3.0:
            orc_voices(out, at, 0.34, rng, 0.38 + 0.3 * grown)
    place(out, orc_drum_hit(1.35, rng, pitch_base=39.0, decay=0.42), end - 0.5)
    for n, (share, semitones) in enumerate(horns):
        at = share * seconds
        tusk(out, at, end - at + 0.25 * n, semitones, rng, (0.62, 0.48, 0.42)[n])
    orc_voices(out, end - 2.6, 1.6, rng, 0.62, n=12, roar=True)
    orc_voices(out, end - 1.2, 1.5, rng, 0.85, n=14, roar=True)
    return outdoor_reverb(out, rng, seconds=1.5, decay=0.32, wet=0.24, hi=2400.0)


def barbarian_call(rng, seconds, version):
    """One war horn, a second and a third over it, the raiders shouting back between, and their war-cry at the end."""
    out = np.zeros(int(seconds * SR))
    end = seconds * (1.0 - RING)
    horns = BARBARIAN_CALLS[version]
    for n, (share, semitones) in enumerate(horns):
        at = share * seconds
        # (each blower takes a breath and comes in again until the end)
        breath = (0.36, 0.30, 0.44)[n] * seconds
        while end - at > 0.8:
            length = min(breath, end - at)
            war_horn(out, at, length, semitones, rng, (0.72, 0.55, 0.45)[n], brightness=1.0 + 0.12 * n)
            at += length + 0.28
    shouts = beats(0.22 * seconds, end - 2.4, 1.5, 0.62)
    for i, at in enumerate(shouts):
        raider_voices(out, at, 0.34, rng, 0.34 + 0.26 * i / max(1, len(shouts) - 1))
    for i, at in enumerate(beats(0.45 * seconds, end, 0.9, 0.45)):
        place(out, orc_drum_hit(0.55 + 0.25 * (i % 2 == 0), rng, pitch_base=58.0), at)
    raider_voices(out, end - 2.0, 1.4, rng, 0.52, n=11, roar=True)
    raider_voices(out, end - 1.1, 1.4, rng, 0.72, n=14, roar=True)
    return outdoor_reverb(out, rng, seconds=1.5, decay=0.34, wet=0.27)


def goblin_call(rng, seconds, version):
    """Hand-drums and rattles tumbling faster and faster, crooked horns squawking over each other, and the whole pack yelling."""
    out = np.zeros(int(seconds * SR))
    end = seconds * (1.0 - RING)
    taps = beats(0.02, end, 0.26, 0.10)
    for i, at in enumerate(taps):
        grown = at / end
        hard = (0.6 + 0.3 * grown) * (1.15 if i % 3 == 0 else 0.85)
        place(out, goblin_drum_tap(hard, rng, pitch_base=146.0 + (i * 23) % 48), at + rng.uniform(-0.012, 0.012))
        if i % 3 == 1:
            place(out, goblin_rattle(0.5 + 0.25 * grown, rng), at + 0.03)
    for n, (share, semitones) in enumerate(GOBLIN_CALLS[version]):
        at = share * seconds
        crooked_horn(out, at, min(0.55 + 0.32 * n, end - at), semitones, rng, 0.52 + 0.05 * n, wobble_rate=14.0 + 1.5 * n)
    yells = beats(0.12 * seconds, end - 1.6, 0.85, 0.42)
    for i, at in enumerate(yells):
        goblin_voices(out, at, rng.uniform(0.24, 0.4), rng, 0.36 + 0.24 * i / max(1, len(yells) - 1))
    goblin_voices(out, end - 1.5, 0.9, rng, 0.58, n=10)
    goblin_voices(out, end - 0.8, 0.95, rng, 0.7, n=12)
    return outdoor_reverb(out, rng, seconds=1.0, decay=0.22, wet=0.20, hi=4300.0)


# ---- The answers: someone else in the camp takes it up from where they stand ----------------------------------------------


def orc_answer(rng, seconds, version):
    out = np.zeros(int(seconds * SR))
    end = seconds * (1.0 - RING)
    tusk(out, 0.02, end * 0.55, (7, 0)[version], rng, 0.7)
    tusk(out, end * 0.45, end * 0.55, (12, 7)[version], rng, 0.55)
    for i, at in enumerate(beats(0.3, end, 0.8, 0.45)):
        place(out, orc_drum_hit(0.95 if i % 2 == 0 else 0.65, rng, pitch_base=46.0 if i % 2 == 0 else 58.0), at)
    orc_voices(out, end - 1.3, 1.4, rng, 0.7, n=5, roar=True)
    return outdoor_reverb(out, rng, seconds=1.3, decay=0.30, wet=0.24, hi=2400.0)


def barbarian_answer(rng, seconds, version):
    out = np.zeros(int(seconds * SR))
    end = seconds * (1.0 - RING)
    war_horn(out, 0.02, end * 0.42, (12, 19)[version], rng, 0.75)
    war_horn(out, end * 0.50, end * 0.50, (19, 24)[version], rng, 0.7, brightness=1.2)
    raider_voices(out, end * 0.42, 0.34, rng, 0.45, n=4)
    raider_voices(out, end - 1.1, 1.2, rng, 0.6, n=5, roar=True)
    return outdoor_reverb(out, rng, seconds=1.3, decay=0.32, wet=0.27)


def goblin_answer(rng, seconds, version):
    out = np.zeros(int(seconds * SR))
    end = seconds * (1.0 - RING)
    for i, at in enumerate(beats(0.02, end, 0.2, 0.11)):
        place(out, goblin_drum_tap(0.6 if i % 3 else 0.85, rng, pitch_base=150.0 + (i * 19) % 40), at)
    crooked_horn(out, 0.1, end * 0.35, (34, 31)[version], rng, 0.62)
    crooked_horn(out, end * 0.5, end * 0.48, (37, 36)[version], rng, 0.68, wobble_rate=18.0)
    goblin_voices(out, end * 0.36, 0.3, rng, 0.5, n=4)
    goblin_voices(out, end - 0.9, 0.85, rng, 0.62, n=5)
    return outdoor_reverb(out, rng, seconds=0.9, decay=0.20, wet=0.18, hi=4300.0)


# ---- The goblins' racket, kept up for as long as there is a fight, and the drummers' single strokes --------------------------


def clang(hard, rng, pitch=620.0):
    """A pot, pan or shield struck with a stick: a few partials that don't agree, and the stick's crack."""
    t = t_axis(0.5)
    ring = np.zeros(len(t))
    for ratio, amp, decay in ((1.0, 1.0, 0.11), (2.76, 0.7, 0.08), (5.4, 0.45, 0.05), (8.93, 0.3, 0.03)):
        ring += amp * np.sin(2.0 * np.pi * pitch * ratio * rng.uniform(0.985, 1.015) * t + rng.uniform(0, 6.28)) * np.exp(-t / decay)
    crack = bandpass(rng.standard_normal(len(t)), 1500.0, 7000.0) * np.exp(-t / 0.006) * 0.9
    return np.tanh((ring * 0.6 + crack) * 1.4) * np.clip(t / 0.001, 0.0, 1.0) * hard


def goblin_racket(rng, seconds, version):
    """A slice of the din with no beginning or end to it: pots and pans, hand-drums, rattles, squawking horns and yelling."""
    out = np.zeros(int(seconds * SR))
    for at in beats(0.0, seconds - 0.3, 0.17, 0.13):
        place(out, goblin_drum_tap(rng.uniform(0.55, 0.9), rng, pitch_base=rng.uniform(140.0, 195.0)), at + rng.uniform(-0.02, 0.02))
    # (pots and pans, two or three goblins at them, none in time with another)
    for banger in range(3):
        pitch = (540.0, 760.0, 980.0)[(banger + version) % 3]
        at = rng.uniform(0.0, 0.2)
        while at < seconds - 0.4:
            place(out, clang(rng.uniform(0.5, 0.85), rng, pitch * rng.uniform(0.97, 1.03)) * 0.55, at)
            at += rng.uniform(0.16, 0.34) * (1.0 + 0.5 * (banger == 2))
    for at in np.arange(0.1, seconds - 0.2, 0.37):
        place(out, goblin_rattle(rng.uniform(0.5, 0.8), rng), at + rng.uniform(-0.03, 0.03))
    for n in range(3):
        at = (0.05 + 1.25 * n + 0.3 * version) % (seconds - 1.3)
        crooked_horn(out, at, rng.uniform(0.7, 1.2), (30, 34, 36, 31)[(n + version) % 4], rng, 0.42, wobble_rate=14.0 + 2.0 * n)
    for at in np.arange(0.0, seconds - 0.7, 0.62):
        goblin_voices(out, at + rng.uniform(0.0, 0.1), rng.uniform(0.3, 0.55), rng, rng.uniform(0.34, 0.5), n=6)
    out = outdoor_reverb(out, rng, seconds=0.8, decay=0.18, wet=0.16, hi=4500.0)
    # (it joins the next slice: in and out quickly, the wave after already sounding)
    edge = int(0.25 * SR)
    out[:edge] *= np.linspace(0.0, 1.0, edge)
    return out


def drum_stroke(rng, heavy):
    """One stroke of a drummer's waist drum (Drummers plays them one at a time, so the pace can change)."""
    out = np.zeros(int(1.3 * SR))
    place(out, orc_drum_hit(1.15 if heavy else 0.72, rng, pitch_base=rng.uniform(40.0, 44.0) if heavy else rng.uniform(52.0, 60.0),
                            decay=0.36 if heavy else 0.26, slap_gain=0.75), 0.005)
    return outdoor_reverb(out, rng, seconds=1.0, decay=0.22, wet=0.2, hi=2400.0)


# ---- Master & encode -------------------------------------------------------------------------------------------------


def encode_ogg(samples, path):
    peak = np.max(np.abs(samples))
    if peak > 0:
        samples = np.tanh(samples / peak * 1.45)
        samples *= (10 ** (-1.0 / 20.0)) / np.max(np.abs(samples))
    fade = int(0.18 * SR)
    if len(samples) > fade:
        samples[-fade:] *= np.linspace(1.0, 0.0, fade)
    pcm = (np.clip(samples, -1.0, 1.0) * 32767.0).astype(np.int16)

    os.makedirs(os.path.dirname(path), exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        wav = os.path.join(tmp, "out.wav")
        with wave.open(wav, "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(SR)
            w.writeframes(pcm.tobytes())
        subprocess.run(
            ["ffmpeg", "-v", "error", "-y", "-i", wav, "-c:a", "libvorbis", "-q:a", "5", path],
            check=True,
        )
    print("wrote", os.path.relpath(path, ROOT))


# A slice of the goblins' racket (seconds): CampRacket starts the next before one ends.
RACKET_SECONDS = 4.0

# kind: (its call, an answer, the seed), and how long each sound is (seconds). CampAlarm and WarDrums hold the same lengths.
KINDS = {
    "goblin": (goblin_call, goblin_answer, 3300, {"alarm": 8.0, "answer": 3.5, "crest": 4.0}),
    "barbarian": (barbarian_call, barbarian_answer, 3100, {"alarm": 11.0, "answer": 5.0, "crest": 6.0}),
    "orc": (orc_call, orc_answer, 3200, {"alarm": 15.0, "answer": 7.0, "crest": 9.0}),
}


def main():
    for kind, (call, answer, seed, seconds) in KINDS.items():
        for v in range(4):
            encode_ogg(call(np.random.default_rng(seed + 1 + v), seconds["alarm"], v), os.path.join(OUT_DIR, f"{kind}_{v + 1}.ogg"))
        for v in range(2):
            encode_ogg(answer(np.random.default_rng(seed + 11 + v), seconds["answer"], v),
                       os.path.join(OUT_DIR, f"{kind}_answer_{v + 1}.ogg"))
            encode_ogg(call(np.random.default_rng(seed + 21 + v), seconds["crest"], v), os.path.join(OUT_DIR, f"{kind}_crest_{v + 1}.ogg"))
    for v in range(4):
        encode_ogg(goblin_racket(np.random.default_rng(3340 + v), RACKET_SECONDS, v), os.path.join(OUT_DIR, f"goblin_racket_{v + 1}.ogg"))
    for v in range(3):
        encode_ogg(drum_stroke(np.random.default_rng(3260 + v), True), os.path.join(OUT_DIR, f"drum_heavy_{v + 1}.ogg"))
        encode_ogg(drum_stroke(np.random.default_rng(3270 + v), False), os.path.join(OUT_DIR, f"drum_light_{v + 1}.ogg"))


if __name__ == "__main__":
    main()

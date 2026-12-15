"""Synthesizes distinct alert sounds for barbarian, orc and goblin encampments (CampAlarm),
each layered with shouts and chants from the camp's members:
  kingdoms/src/main/resources/assets/jaymoskingdoms/sounds/camp_alarm/
    barbarian_1..4.ogg   wild curved war-horn calls layered with raiders' war-cries & chants
    orc_1..4.ogg         heavy pounding war drums + low tusk-horn + deep guttural orc war-chants
    goblin_1..4.ogg      frantic small-drum clatter + crooked horn + chaotic goblin yips & shrieks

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


# ---- Barbarian war horns + raiders' shouts & chants ------------------------------------------------------------------


def make_barbarian_1(rng):
    """Deep rising-swell war horn answered by a swelling wave of raiders' battle-shouts."""
    out = np.zeros(int(2.9 * SR))
    call = war_horn_note(
        2.05,
        [(0.0, 142.0), (0.09, 178.0), (0.35, 185.0), (0.78, 182.0), (1.0, 162.0)],
        [(0.0, 0.0), (0.07, 0.85), (0.22, 1.0), (0.76, 0.92), (0.94, 0.25), (1.0, 0.0)],
        rng,
        brightness=1.05,
        rasp=0.22,
        vib_rate=4.8,
        vib_depth=0.014,
    )
    place(out, call, 0.04)
    # Camp erupts in staggered shouts answering the horn
    crowd_shout(
        out, 0.65, 0.55, rng, n_voices=7, pitch_range=(125.0, 205.0),
        vowels=["ah", "eh", "aw"], spread=0.16, contour="shout", gain=0.46,
    )
    crowd_shout(
        out, 1.35, 1.05, rng, n_voices=10, pitch_range=(120.0, 215.0),
        vowels=["ah", "oh", "aw"], spread=0.22, contour="roar", gain=0.62,
    )
    return outdoor_reverb(out, rng, seconds=1.2, decay=0.30, wet=0.26)


def make_barbarian_2(rng):
    """Urgent double-blast war horn with a sharp rally shout between blasts and a roaring war-cry after."""
    out = np.zeros(int(2.95 * SR))
    first = war_horn_note(
        0.52,
        [(0.0, 172.0), (0.14, 198.0), (0.8, 196.0), (1.0, 184.0)],
        [(0.0, 0.0), (0.10, 0.95), (0.68, 0.90), (1.0, 0.0)],
        rng,
        brightness=1.15,
        rasp=0.24,
        vib_rate=5.5,
        vib_depth=0.008,
    )
    second = war_horn_note(
        1.50,
        [(0.0, 188.0), (0.12, 220.0), (0.55, 224.0), (0.85, 218.0), (1.0, 192.0)],
        [(0.0, 0.0), (0.08, 0.92), (0.25, 1.0), (0.78, 0.90), (1.0, 0.0)],
        rng,
        brightness=1.2,
        rasp=0.20,
        vib_rate=5.4,
        vib_depth=0.016,
    )
    place(out, first, 0.04)
    place(out, second, 0.72)
    # Sharp collective shout right after first blast
    crowd_shout(
        out, 0.44, 0.36, rng, n_voices=8, pitch_range=(130.0, 210.0),
        vowels=["eh", "ah"], spread=0.07, contour="chant", gain=0.52,
    )
    # Full camp war-cry swelling under & past the second blast
    crowd_shout(
        out, 1.48, 0.95, rng, n_voices=11, pitch_range=(118.0, 212.0),
        vowels=["ah", "aw", "oh"], spread=0.18, contour="roar", gain=0.64,
    )
    return outdoor_reverb(out, rng, seconds=1.2, decay=0.28, wet=0.25)


def make_barbarian_3(rng):
    """Fifth-jump rallying horn with rhythmic barbarian war-chanting ('HEY! HAH! HEY! HAH!') joining in."""
    out = np.zeros(int(2.9 * SR))
    low = war_horn_note(
        0.72,
        [(0.0, 152.0), (0.15, 174.0), (0.85, 176.0), (1.0, 180.0)],
        [(0.0, 0.0), (0.10, 0.88), (0.80, 0.92), (1.0, 0.0)],
        rng,
        brightness=1.0,
        rasp=0.20,
        vib_rate=4.6,
        vib_depth=0.010,
    )
    high = war_horn_note(
        1.45,
        [(0.0, 248.0), (0.08, 262.0), (0.65, 260.0), (0.90, 245.0), (1.0, 218.0)],
        [(0.0, 0.0), (0.06, 0.95), (0.20, 1.0), (0.76, 0.88), (1.0, 0.0)],
        rng,
        brightness=1.35,
        rasp=0.16,
        vib_rate=6.0,
        vib_depth=0.015,
    )
    place(out, low, 0.04)
    place(out, high, 0.70)
    # Rhythmic four-beat war chant riding alongside the horn
    for at, vset, dur, g in (
        (0.68, ["eh", "ah"], 0.30, 0.48),
        (1.12, ["ah", "aw"], 0.32, 0.54),
        (1.56, ["eh", "ah"], 0.30, 0.56),
        (1.98, ["ah", "oh"], 0.58, 0.64),
    ):
        crowd_shout(
            out, at, dur, rng, n_voices=9, pitch_range=(122.0, 204.0),
            vowels=vset, spread=0.06, contour="chant" if dur < 0.4 else "roar", gain=g,
        )
    return outdoor_reverb(out, rng, seconds=1.2, decay=0.30, wet=0.27)


def make_barbarian_4(rng):
    """Heavy dark triple-pulse dread horn with call-and-response camp shouts after each pulse."""
    out = np.zeros(int(3.0 * SR))
    for at, dur, f0, f1 in (
        (0.04, 0.42, 132.0, 148.0),
        (0.62, 0.42, 136.0, 150.0),
        (1.20, 1.20, 140.0, 154.0),
    ):
        blast = war_horn_note(
            dur,
            [(0.0, f0), (0.16, f1), (0.78, f1 * 0.98), (1.0, f0 * 0.92)],
            [(0.0, 0.0), (0.10, 0.95), (0.72, 0.90), (1.0, 0.0)],
            rng,
            brightness=0.9,
            rasp=0.28,
            vib_rate=4.2,
            vib_depth=0.012,
        )
        place(out, blast, at)

    # Call-and-response chants ("HO! ... HO! ... HAAAH!")
    crowd_shout(
        out, 0.34, 0.30, rng, n_voices=8, pitch_range=(112.0, 185.0),
        vowels=["oh", "aw"], spread=0.05, contour="chant", gain=0.52,
    )
    crowd_shout(
        out, 0.92, 0.30, rng, n_voices=9, pitch_range=(115.0, 192.0),
        vowels=["oh", "ah"], spread=0.05, contour="chant", gain=0.58,
    )
    crowd_shout(
        out, 1.72, 0.92, rng, n_voices=11, pitch_range=(112.0, 200.0),
        vowels=["ah", "aw", "oh"], spread=0.14, contour="roar", gain=0.66,
    )
    return outdoor_reverb(out, rng, seconds=1.2, decay=0.32, wet=0.25)


# ---- Orc encampment alerts (heavy war drums + tusk-horn + deep guttural orc war-chants) ------------------------------


def make_orc_1(rng):
    """Thunder Roll: rapid heavy war-drum roll into pounding downbeats + guttural orc chant on every strike."""
    out = np.zeros(int(3.1 * SR))
    hits = [
        (0.02, 0.72, 54.0),
        (0.16, 0.78, 52.0),
        (0.30, 0.85, 50.0),
        (0.46, 1.12, 42.0),
        (0.86, 0.76, 56.0),
        (1.04, 1.08, 43.0),
        (1.44, 0.80, 54.0),
        (1.62, 1.18, 41.0),
        (2.04, 0.98, 44.0),
    ]
    for at, hard, p in hits:
        place(out, orc_drum_hit(hard, rng, pitch_base=p), at)

    horn = orc_horn_blast(
        1.55,
        [(0.0, 96.0), (0.14, 112.0), (0.70, 108.0), (1.0, 88.0)],
        [(0.0, 0.0), (0.10, 0.68), (0.72, 0.62), (1.0, 0.0)],
        rng,
    )
    place(out, horn * 0.50, 0.48)

    # Heavy orc war-chant locked to the big downbeats ("HUH! ... HAH! ... GRAAAH!")
    for at, dur, vset, cont, g in (
        (0.46, 0.34, ["uh", "oh"], "chant", 0.62),
        (1.04, 0.34, ["aw", "ah"], "chant", 0.66),
        (1.62, 0.34, ["uh", "aw"], "chant", 0.68),
        (2.04, 0.72, ["ah", "aw", "oh"], "roar", 0.74),
    ):
        crowd_shout(
            out, at, dur, rng, n_voices=10, pitch_range=(68.0, 112.0),
            vowels=vset, tract_range=(0.76, 0.88), spread=0.045 if cont == "chant" else 0.12,
            contour=cont, grit=0.45, breath=0.22, sub_growl=0.42, onset_burst="g", gain=g,
        )
    return outdoor_reverb(out, rng, seconds=1.1, decay=0.25, wet=0.20, hi=2400.0)


def make_orc_2(rng):
    """Double-Drum Alarm: alternating bass & mid-low war drums with stomping 'HO-HAH!' orc chants."""
    out = np.zeros(int(3.1 * SR))
    hits = [
        (0.02, 1.12, 42.0),
        (0.24, 0.72, 62.0),
        (0.46, 1.08, 42.0),
        (0.68, 0.78, 60.0),
        (0.90, 1.14, 40.0),
        (1.12, 0.75, 62.0),
        (1.34, 1.10, 42.0),
        (1.56, 0.85, 58.0),
        (1.78, 1.20, 39.0),
        (2.14, 1.02, 42.0),
    ]
    for at, hard, p in hits:
        place(out, orc_drum_hit(hard, rng, pitch_base=p, decay=0.30), at)

    for at, dur, f0, f1 in ((0.44, 0.55, 104.0, 96.0), (1.32, 0.85, 108.0, 90.0)):
        bark = orc_horn_blast(
            dur,
            [(0.0, f0 * 0.92), (0.16, f0), (0.75, f1), (1.0, f1 * 0.88)],
            [(0.0, 0.0), (0.12, 0.70), (0.75, 0.65), (1.0, 0.0)],
            rng,
        )
        place(out, bark * 0.45, at)

    # Stomping rhythmic chants on the main drum strikes
    for at, dur, vset, cont, g in (
        (0.04, 0.28, ["oh", "uh"], "chant", 0.58),
        (0.46, 0.28, ["ah", "aw"], "chant", 0.62),
        (0.90, 0.28, ["oh", "uh"], "chant", 0.64),
        (1.34, 0.28, ["ah", "aw"], "chant", 0.66),
        (1.78, 0.85, ["aw", "ah", "oh"], "roar", 0.76),
    ):
        crowd_shout(
            out, at, dur, rng, n_voices=10, pitch_range=(66.0, 108.0),
            vowels=vset, tract_range=(0.75, 0.87), spread=0.04 if cont == "chant" else 0.11,
            contour=cont, grit=0.48, breath=0.20, sub_growl=0.45, onset_burst="g", gain=g,
        )
    return outdoor_reverb(out, rng, seconds=1.1, decay=0.24, wet=0.20, hi=2400.0)


def make_orc_3(rng):
    """Warchief's Rally Beat: double-slam shout, escalating drum flurry + rising growls, huge unison bellow."""
    out = np.zeros(int(3.2 * SR))
    hits = [
        (0.02, 1.14, 41.0),
        (0.32, 1.14, 41.0),
        (0.76, 0.75, 58.0),
        (0.96, 0.80, 56.0),
        (1.14, 0.86, 54.0),
        (1.30, 0.92, 52.0),
        (1.44, 0.98, 48.0),
        (1.58, 1.05, 45.0),
        (1.78, 1.24, 39.0),
        (2.12, 1.16, 40.0),
    ]
    for at, hard, p in hits:
        place(out, orc_drum_hit(hard, rng, pitch_base=p, decay=0.32), at)

    horn = orc_horn_blast(
        1.25,
        [(0.0, 108.0), (0.12, 122.0), (0.60, 114.0), (1.0, 86.0)],
        [(0.0, 0.0), (0.08, 0.72), (0.72, 0.64), (1.0, 0.0)],
        rng,
    )
    place(out, horn * 0.48, 1.15)

    # Opening double-grunt ("HUH! HUH!"), building chant, massive war-roar on final slams
    crowd_shout(
        out, 0.04, 0.24, rng, n_voices=9, pitch_range=(68.0, 108.0),
        vowels=["uh", "oh"], tract_range=(0.75, 0.87), spread=0.035,
        contour="chant", grit=0.45, sub_growl=0.45, onset_burst="g", gain=0.60,
    )
    crowd_shout(
        out, 0.34, 0.26, rng, n_voices=9, pitch_range=(70.0, 112.0),
        vowels=["aw", "ah"], tract_range=(0.75, 0.87), spread=0.035,
        contour="chant", grit=0.48, sub_growl=0.45, onset_burst="g", gain=0.64,
    )
    crowd_shout(
        out, 1.05, 0.48, rng, n_voices=8, pitch_range=(72.0, 116.0),
        vowels=["oh", "uh"], tract_range=(0.76, 0.88), spread=0.14,
        contour="shout", grit=0.46, sub_growl=0.40, onset_burst="g", gain=0.56,
    )
    crowd_shout(
        out, 1.76, 1.05, rng, n_voices=12, pitch_range=(66.0, 114.0),
        vowels=["ah", "aw", "oh"], tract_range=(0.74, 0.88), spread=0.12,
        contour="roar", grit=0.52, sub_growl=0.48, onset_burst="g", gain=0.78,
    )
    return outdoor_reverb(out, rng, seconds=1.1, decay=0.26, wet=0.21, hi=2400.0)


def make_orc_4(rng):
    """Marching Dread Cadence: heavy tribal war drums + deep rhythmic war-chant over a dark horn drone."""
    out = np.zeros(int(3.15 * SR))
    hits = [
        (0.02, 1.16, 40.0),
        (0.42, 0.70, 64.0),
        (0.60, 0.94, 46.0),
        (0.98, 1.16, 40.0),
        (1.38, 0.72, 64.0),
        (1.56, 0.96, 46.0),
        (1.94, 1.20, 39.0),
        (2.18, 0.86, 52.0),
        (2.38, 1.08, 41.0),
    ]
    for at, hard, p in hits:
        place(out, orc_drum_hit(hard, rng, pitch_base=p, decay=0.34, slap_gain=0.68), at)

    drone = orc_horn_blast(
        2.05,
        [(0.0, 88.0), (0.25, 98.0), (0.75, 100.0), (0.90, 114.0), (1.0, 92.0)],
        [(0.0, 0.0), (0.22, 0.44), (0.70, 0.52), (0.86, 0.72), (1.0, 0.0)],
        rng,
    )
    place(out, drone * 0.44, 0.28)

    # Heavy tribal cadence chant ("UHG! ... HOH! ... UHG! ... GRAAAH!")
    for at, dur, vset, cont, g in (
        (0.04, 0.36, ["uh", "oh"], "chant", 0.62),
        (0.60, 0.32, ["oh", "aw"], "chant", 0.58),
        (0.98, 0.36, ["uh", "oh"], "chant", 0.66),
        (1.56, 0.32, ["aw", "ah"], "chant", 0.64),
        (1.94, 0.90, ["ah", "aw", "oh"], "roar", 0.76),
    ):
        crowd_shout(
            out, at, dur, rng, n_voices=11, pitch_range=(64.0, 106.0),
            vowels=vset, tract_range=(0.74, 0.86), spread=0.05 if cont == "chant" else 0.13,
            contour=cont, grit=0.46, breath=0.22, sub_growl=0.46, onset_burst="g", gain=g,
        )
    return outdoor_reverb(out, rng, seconds=1.1, decay=0.26, wet=0.21, hi=2400.0)


# ---- Goblin encampment alerts (frantic small-drum clatter + crooked horn + chaotic goblin yips & shrieks) ------------


def make_goblin_1(rng):
    """Shrill Double-Toot & Clatter answered by chaotic overlapping goblin yips and shrieks."""
    out = np.zeros(int(2.6 * SR))
    for at, hard, p in (
        (0.02, 0.75, 160.0), (0.14, 0.65, 185.0), (0.25, 0.85, 150.0),
        (0.48, 0.70, 175.0), (0.60, 0.80, 155.0), (0.74, 0.65, 190.0),
        (0.86, 0.90, 148.0), (1.02, 0.72, 170.0), (1.16, 0.78, 155.0),
        (1.32, 0.68, 185.0), (1.46, 0.85, 145.0),
    ):
        place(out, goblin_drum_tap(hard, rng, pitch_base=p), at)
    for at in (0.18, 0.64, 1.08, 1.50):
        place(out, goblin_rattle(0.75, rng), at)

    h1 = goblin_horn_shriek(
        0.48,
        [(0.0, 390.0), (0.15, 455.0), (0.8, 440.0), (1.0, 410.0)],
        [(0.0, 0.0), (0.08, 0.86), (0.75, 0.80), (1.0, 0.0)],
        rng,
        wobble_rate=15.0,
    )
    h2 = goblin_horn_shriek(
        0.82,
        [(0.0, 460.0), (0.14, 535.0), (0.65, 520.0), (1.0, 445.0)],
        [(0.0, 0.0), (0.08, 0.90), (0.76, 0.84), (1.0, 0.0)],
        rng,
        wobble_rate=17.0,
    )
    place(out, h1 * 0.70, 0.12)
    place(out, h2 * 0.74, 0.72)

    # Chaotic goblin yips & shrieks answering the horn
    crowd_shout(
        out, 0.42, 0.34, rng, n_voices=7, pitch_range=(280.0, 450.0),
        vowels=["ee", "eh", "ah"], tract_range=(1.22, 1.42), spread=0.18,
        contour="yip", grit=0.35, breath=0.25, gain=0.58,
    )
    crowd_shout(
        out, 1.18, 0.68, rng, n_voices=10, pitch_range=(265.0, 465.0),
        vowels=["eh", "ee", "ah"], tract_range=(1.20, 1.44), spread=0.28,
        contour="yip", grit=0.38, breath=0.26, gain=0.66,
    )
    return outdoor_reverb(out, rng, seconds=0.9, decay=0.20, wet=0.18, hi=4200.0)


def make_goblin_2(rng):
    """Screeching Alarm Whistle layered with a frantic chattering goblin mob chant."""
    out = np.zeros(int(2.65 * SR))
    at = 0.02
    for i in range(14):
        hard = 0.58 + 0.32 * ((i % 3 == 0) or i >= 11)
        p = 148.0 + (i % 4) * 16.0
        place(out, goblin_drum_tap(hard, rng, pitch_base=p), at)
        if i % 3 == 1:
            place(out, goblin_rattle(0.65, rng), at + 0.03)
        at += 0.115 if i < 8 else 0.135

    whistle = goblin_horn_shriek(
        1.50,
        [(0.0, 470.0), (0.12, 585.0), (0.35, 515.0), (0.58, 610.0), (0.82, 540.0), (1.0, 430.0)],
        [(0.0, 0.0), (0.06, 0.84), (0.28, 0.90), (0.75, 0.84), (1.0, 0.0)],
        rng,
        wobble_rate=19.0,
        wobble_depth=0.045,
    )
    place(out, whistle * 0.68, 0.14)

    # Rapid chattering goblin chant bursts ("YIP-YAP-YIP-YAAH!")
    for at_v, dur, vset, cont, g in (
        (0.32, 0.24, ["ee", "eh"], "yip", 0.52),
        (0.68, 0.24, ["ah", "eh"], "yip", 0.56),
        (1.04, 0.26, ["ee", "ah"], "yip", 0.60),
        (1.42, 0.68, ["eh", "ee", "ah"], "yip", 0.68),
    ):
        crowd_shout(
            out, at_v, dur, rng, n_voices=8, pitch_range=(275.0, 460.0),
            vowels=vset, tract_range=(1.22, 1.44), spread=0.12 if dur < 0.35 else 0.24,
            contour=cont, grit=0.36, breath=0.24, gain=g,
        )
    return outdoor_reverb(out, rng, seconds=0.9, decay=0.20, wet=0.18, hi=4500.0)


def make_goblin_3(rng):
    """Triple-Squawk Scramble with call-and-response goblin yells after each squawk."""
    out = np.zeros(int(2.65 * SR))
    for at, dur, f0, f1 in (
        (0.04, 0.34, 370.0, 415.0),
        (0.52, 0.34, 410.0, 465.0),
        (1.02, 0.80, 460.0, 525.0),
    ):
        sq = goblin_horn_shriek(
            dur,
            [(0.0, f0), (0.18, f1), (0.78, f1 * 0.97), (1.0, f0 * 0.92)],
            [(0.0, 0.0), (0.10, 0.86), (0.72, 0.80), (1.0, 0.0)],
            rng,
            wobble_rate=14.0,
            wobble_depth=0.032,
        )
        place(out, sq * 0.72, at)

    for at, hard, p in (
        (0.02, 0.82, 150.0), (0.24, 0.65, 180.0), (0.38, 0.78, 160.0),
        (0.52, 0.85, 148.0), (0.76, 0.68, 185.0), (0.88, 0.80, 158.0),
        (1.02, 0.92, 145.0), (1.22, 0.70, 178.0), (1.38, 0.75, 162.0),
        (1.56, 0.88, 145.0), (1.76, 0.72, 175.0),
    ):
        place(out, goblin_drum_tap(hard, rng, pitch_base=p), at)
    for at in (0.34, 0.84, 1.32, 1.70):
        place(out, goblin_rattle(0.70, rng), at)

    # Call-and-response goblin yells after each horn squawk
    crowd_shout(
        out, 0.28, 0.26, rng, n_voices=7, pitch_range=(285.0, 440.0),
        vowels=["eh", "ee"], tract_range=(1.24, 1.42), spread=0.09,
        contour="yip", grit=0.35, gain=0.56,
    )
    crowd_shout(
        out, 0.78, 0.26, rng, n_voices=8, pitch_range=(290.0, 455.0),
        vowels=["ah", "eh"], tract_range=(1.24, 1.42), spread=0.09,
        contour="yip", grit=0.36, gain=0.60,
    )
    crowd_shout(
        out, 1.44, 0.74, rng, n_voices=10, pitch_range=(270.0, 470.0),
        vowels=["ee", "eh", "ah"], tract_range=(1.20, 1.44), spread=0.22,
        contour="yip", grit=0.38, gain=0.68,
    )
    return outdoor_reverb(out, rng, seconds=0.9, decay=0.20, wet=0.18, hi=4200.0)


def make_goblin_4(rng):
    """Frantic Camp Clamor: accelerating percussion + escalating chaotic goblin shrieks & horn blast."""
    out = np.zeros(int(2.7 * SR))
    times = [0.02, 0.18, 0.32, 0.45, 0.56, 0.66, 0.75, 0.84, 0.94, 1.08, 1.22, 1.38, 1.54, 1.70]
    for i, at in enumerate(times):
        hard = 0.55 + 0.42 * min(1.0, i / 8.0)
        p = 142.0 + ((i * 23) % 52)
        place(out, goblin_drum_tap(hard, rng, pitch_base=p), at)
        if i % 2 == 0:
            place(out, goblin_rattle(0.68, rng), at + 0.02)

    low_crack = goblin_horn_shriek(
        0.44,
        [(0.0, 345.0), (0.20, 380.0), (0.85, 372.0), (1.0, 355.0)],
        [(0.0, 0.0), (0.08, 0.82), (0.78, 0.78), (1.0, 0.0)],
        rng,
        wobble_rate=13.0,
    )
    high_blast = goblin_horn_shriek(
        0.90,
        [(0.0, 485.0), (0.10, 545.0), (0.55, 510.0), (0.82, 530.0), (1.0, 435.0)],
        [(0.0, 0.0), (0.07, 0.88), (0.76, 0.82), (1.0, 0.0)],
        rng,
        wobble_rate=18.0,
        wobble_depth=0.042,
    )
    place(out, low_crack * 0.68, 0.44)
    place(out, high_blast * 0.74, 0.92)

    # Escalating mob clamor building through the horn and exploding at the end
    crowd_shout(
        out, 0.25, 0.40, rng, n_voices=6, pitch_range=(270.0, 430.0),
        vowels=["eh", "ee"], tract_range=(1.22, 1.42), spread=0.20,
        contour="yip", grit=0.34, gain=0.48,
    )
    crowd_shout(
        out, 0.82, 0.50, rng, n_voices=8, pitch_range=(285.0, 455.0),
        vowels=["ah", "ee"], tract_range=(1.20, 1.44), spread=0.22,
        contour="yip", grit=0.38, gain=0.58,
    )
    crowd_shout(
        out, 1.48, 0.78, rng, n_voices=11, pitch_range=(275.0, 480.0),
        vowels=["ee", "eh", "ah"], tract_range=(1.20, 1.45), spread=0.26,
        contour="yip", grit=0.40, gain=0.68,
    )
    return outdoor_reverb(out, rng, seconds=0.9, decay=0.20, wet=0.19, hi=4300.0)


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


def main():
    jobs = [
        ("barbarian_1", make_barbarian_1, 3101),
        ("barbarian_2", make_barbarian_2, 3102),
        ("barbarian_3", make_barbarian_3, 3103),
        ("barbarian_4", make_barbarian_4, 3104),
        ("orc_1", make_orc_1, 3201),
        ("orc_2", make_orc_2, 3202),
        ("orc_3", make_orc_3, 3203),
        ("orc_4", make_orc_4, 3204),
        ("goblin_1", make_goblin_1, 3301),
        ("goblin_2", make_goblin_2, 3302),
        ("goblin_3", make_goblin_3, 3303),
        ("goblin_4", make_goblin_4, 3304),
    ]
    for name, fn, seed in jobs:
        rng = np.random.default_rng(seed)
        samples = fn(rng)
        encode_ogg(samples, os.path.join(OUT_DIR, f"{name}.ogg"))


if __name__ == "__main__":
    main()

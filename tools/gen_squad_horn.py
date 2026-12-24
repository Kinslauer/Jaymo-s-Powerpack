"""Synthesizes the illager hit squad's horn calls (SquadCalls; Immersive Pillagers pick p6, our own sounds):
  kingdoms/src/main/resources/assets/jaymoskingdoms/sounds/squad/
    horn_1..2.ogg     4.5 s: the squad first in its quarry's sight, a long low horn swelling up a fourth, a second
                      horn answering over it, and a last short blast
    charge_1..2.ogg   2.5 s: the squad closing in, two short rising blasts and the raiders' shout under them

Thinner and nasal beside the barbarians' ox horns (one bright horn over another, tuned a step off theirs), so a player
can tell who is coming by ear. The squad's drummer beats the camps' drum strokes (war_drum.heavy / war_drum.light).

Run from the repository root:

    python tools/gen_squad_horn.py

Built from gen_camp_alarm_sounds.py's horn, voices, reverb and encoder; deterministic seeds.
"""
import importlib.util
import os

import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
_spec = importlib.util.spec_from_file_location("camp_alarm_sounds", os.path.join(HERE, "gen_camp_alarm_sounds.py"))
C = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(C)

SR = C.SR
OUT_DIR = os.path.join(C.ROOT, "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms", "sounds", "squad")


def squad_horn(out, at, seconds, semitones, rng, gain, rise=0.0):
    """A long, thin brass horn: scooped up to the note (and on up {@code rise} semitones), bright and nasal."""
    f = C.note_hz(semitones)
    top = f * 2 ** (rise / 12.0)
    a = min(0.35, 0.25 / seconds)
    C.place(out, gain * C.war_horn_note(
        seconds,
        [(0.0, f * 0.9), (a, f), (0.55, f), (0.7, top), (1.0, top * 0.97)],
        [(0.0, 0.0), (a * 0.6, 0.85), (0.5, 1.0), (0.9, 0.85), (1.0, 0.0)],
        rng, brightness=1.6, rasp=0.12, vib_rate=5.8, vib_depth=0.008,
    ), at)


# Per version: (the first horn's note and rise, the answer's note), seconds over the low D.
HORNS = [((13, 5), 20), ((11, 5), 18)]


def horn_call(rng, seconds, version):
    (first, rise), answer = HORNS[version]
    out = np.zeros(int(seconds * SR))
    squad_horn(out, 0.02, seconds * 0.55, first, rng, 0.9, rise=rise)
    squad_horn(out, seconds * 0.32, seconds * 0.4, answer, rng, 0.55)
    squad_horn(out, seconds * 0.74, seconds * 0.14, first + rise, rng, 0.8)
    return C.outdoor_reverb(out, rng, seconds=1.6, decay=0.34, wet=0.3, hi=3400.0)


def charge_call(rng, seconds, version):
    (first, rise), answer = HORNS[version]
    out = np.zeros(int(seconds * SR))
    squad_horn(out, 0.02, seconds * 0.24, first + rise, rng, 0.85)
    squad_horn(out, seconds * 0.3, seconds * 0.42, answer, rng, 0.9, rise=2)
    C.raider_voices(out, seconds * 0.34, seconds * 0.5, rng, 0.35, n=8, roar=True)
    return C.outdoor_reverb(out, rng, seconds=1.3, decay=0.3, wet=0.26, hi=3200.0)


def main():
    for v in range(len(HORNS)):
        C.encode_ogg(horn_call(np.random.default_rng(3500 + v), 4.5, v), os.path.join(OUT_DIR, f"horn_{v + 1}.ogg"))
        C.encode_ogg(charge_call(np.random.default_rng(3510 + v), 2.5, v), os.path.join(OUT_DIR, f"charge_{v + 1}.ogg"))


if __name__ == "__main__":
    main()

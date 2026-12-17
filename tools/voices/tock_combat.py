"""Tock's combat voice (Andy, 2026-12-16: "Tock should also have a different voice in combat mode, layer a pitched up and a
few pitched down versions that modulate"; of three samples he chose the low and heavy one, "but blend the main voice in so
its less loud and forefront").

Each of Tock's clips (sounds/voice/tock/, made by `google_voices.py --tock`) is layered: its own voice turned down into the
mix, one copy a little higher with a quick wobble, and two lower (4 and 9 semitones down) with slow wobbles, then a slow
phaser sweep. Every line gets VARIANTS takes with their wobbles and sweep at slightly different rates, so it never sounds
quite the same twice (the game picks one at random). Written to sounds/voice/tock_combat/<line>_<n>.ogg and listed in
sounds.json as voice.tock_combat.<line>; RigVoice plays them while the host is in combat mode.

Needs ffmpeg with the rubberband filter on PATH (pitch shifts keep the length and the voice's formants).

    python tock_combat.py              # make the missing takes
    python tock_combat.py --redo       # remake every take
"""
import json
import os
import random
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, "..", "..", "src", "main", "resources", "assets", "jaymospowers")
SRC = os.path.join(ASSETS, "sounds", "voice", "tock")
OUT = os.path.join(ASSETS, "sounds", "voice", "tock_combat")
VARIANTS = 2
# The mix, by layer: (semitones, wobble rate Hz, wobble depth, volume). The first is Tock's own voice, blended in under the rest.
LAYERS = [(0, None, 0.0, 0.45), (4, 7.0, 0.12, 0.22), (-4, 3.0, 0.20, 0.60), (-9, 1.6, 0.25, 0.60)]
PHASER = 0.4
# How loud a finished take is (RMS dB), level with Tock's own clips.
LOUDNESS = -20.0


def layer_filter(rng):
    parts, labels = [], []
    for n, (semis, rate, depth, vol) in enumerate(LAYERS):
        chain = []
        if semis:
            chain.append(f"rubberband=pitch={2 ** (semis / 12):.6f}:formant=preserved")
        if rate:
            chain.append(f"vibrato=f={rate * rng.uniform(0.8, 1.2):.2f}:d={depth}")
        chain.append(f"volume={vol}")
        parts.append(f"[s{n}]" + ",".join(chain) + f"[l{n}]")
        labels.append(f"[l{n}]")
    split = f"[0]asplit={len(LAYERS)}" + "".join(f"[s{n}]" for n in range(len(LAYERS)))
    # the limiter and the s16 step go before the phaser: after a float mix the phaser can drift to a full-scale offset
    mix = ("".join(labels) + f"amix=inputs={len(LAYERS)}:normalize=0,alimiter=limit=0.9,aformat=sample_fmts=s16,"
           f"aphaser=speed={PHASER * rng.uniform(0.75, 1.25):.2f}:decay=0.5")
    return ";".join([split] + parts + [mix])


def rms_db(path):
    out = subprocess.run(["ffmpeg", "-hide_banner", "-i", path, "-af", "astats=metadata=0", "-f", "null", "-"],
                         capture_output=True, text=True).stderr
    for line in out.splitlines():
        if "RMS level dB" in line:
            return float(line.rsplit(":", 1)[1])
    return LOUDNESS


def make(src, dst, seed):
    rng = random.Random(seed)
    with tempfile.TemporaryDirectory() as tmp:
        mixed = os.path.join(tmp, "mix.wav")
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", src, "-filter_complex", layer_filter(rng), mixed], check=True)
        gain = LOUDNESS - rms_db(mixed)
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", mixed, "-af", f"volume={gain:.2f}dB,alimiter=limit=0.95",
                        "-ar", "24000", "-ac", "1", "-c:a", "libvorbis", "-q:a", "5", dst], check=True)


def main():
    redo = "--redo" in sys.argv
    os.makedirs(OUT, exist_ok=True)
    entries = {}
    for name in sorted(os.listdir(SRC)):
        if not name.endswith(".ogg"):
            continue
        line = name[:-4]
        files = []
        for n in range(1, VARIANTS + 1):
            dst = os.path.join(OUT, f"{line}_{n}.ogg")
            if redo or not os.path.exists(dst):
                make(os.path.join(SRC, name), dst, f"{line}/{n}")
                print("wrote", dst)
            files.append(f"jaymospowers:voice/tock_combat/{line}_{n}")
        # the sound id keeps the line's dots (warn.explosion); its clip names use _ (warn_explosion)
        entries[f"voice.tock_combat.{line_key(line)}"] = files
    save(entries)


def line_key(file_line):
    """A clip's file name back to its line (warn_explosion -> warn.explosion), from Tock's own sounds.json entries."""
    return KEYS.get(file_line, file_line)


def load_keys():
    with open(os.path.join(ASSETS, "sounds.json"), encoding="utf-8") as f:
        sounds = json.load(f)
    keys = {}
    for sid, entry in sounds.items():
        if sid.startswith("voice.tock."):
            keys[entry["sounds"][0]["name"].rsplit("/", 1)[1]] = sid[len("voice.tock."):]
    return keys


def save(entries):
    """Adds or replaces `entries` at the end of sounds.json, leaving every other entry as it was written."""
    path = os.path.join(ASSETS, "sounds.json")
    with open(path, encoding="utf-8") as f:
        text = f.read()
    keep = {k: v for k, v in json.loads(text).items() if k not in entries}
    if len(keep) != len(json.loads(text)):
        # some were there already: rewrite those in place is fiddly, so drop and re-add them all at the end
        text = json.dumps(keep, indent="\t") + "\n"
    body = text[:text.rstrip().rfind("}")].rstrip()
    parts = []
    for sid, files in entries.items():
        names = ",\n".join(f'\t\t\t{{\n\t\t\t\t"name": "{name}"\n\t\t\t}}' for name in files)
        parts.append(f'\t"{sid}": {{\n\t\t"sounds": [\n{names}\n\t\t]\n\t}}')
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(body + ",\n" + ",\n".join(parts) + "\n}\n")
    print("wrote", path)


KEYS = load_keys()

if __name__ == "__main__":
    main()

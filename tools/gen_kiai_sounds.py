"""Adds a sounds.json entry for each recorded kiai (combat/Kiai.java).

    python3 -I tools/gen_kiai_sounds.py            (from the repo root)

Kinslauer records the twelve kiai and drops each in src/main/resources/assets/jaymospowers/sounds/kiai/ as <name>.ogg
(mono, so Minecraft places it in the world): men, kote, do, tsuki, yaaah, ei, sei, to, yato, hah, breath, push. This
writes the entry jaymospowers:kiai.<name> for every file that is there (a line not yet recorded gets none, and Kiai
stays silent for it). A second take of a line, <name>_2.ogg, <name>_3.ogg..., is added to the same entry.
"""
import json
import os
import re

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "jaymospowers")
SOUNDS = os.path.join(ASSETS, "sounds.json")
KIAI = os.path.join(ASSETS, "sounds", "kiai")
NAMES = ["men", "kote", "do", "tsuki", "yaaah", "ei", "sei", "to", "yato", "hah", "breath", "push"]


def main():
    with open(SOUNDS, encoding="utf-8") as f:
        data = json.load(f)
    before = json.dumps(data, sort_keys=True)
    files = sorted(os.listdir(KIAI)) if os.path.isdir(KIAI) else []
    added = 0
    for name in NAMES:
        takes = [f[:-4] for f in files if f == name + ".ogg" or (f.startswith(name + "_") and f[len(name) + 1:-4].isdigit()
                                                               and f.endswith(".ogg"))]
        key = "kiai." + name
        if not takes:
            data.pop(key, None)
            continue
        data[key] = {"subtitle": "subtitles.jaymospowers." + key,
                     "sounds": [{"name": "jaymospowers:kiai/" + take} for take in takes]}
        added += 1
    if json.dumps(data, sort_keys=True) == before:
        print("%d of %d kiai recorded; sounds.json already has them" % (added, len(NAMES)))
        return
    # edit the text, not the whole file, so the other entries keep their own layout
    with open(SOUNDS, encoding="utf-8") as f:
        text = f.read()
    text = re.sub(r',\n\t"kiai\.[a-z]+": \{.*?\n\t\}', "", text, flags=re.S)
    entries = "".join(",\n\t" + json.dumps(key) + ": " + json.dumps(data[key], indent="\t", ensure_ascii=False).replace("\n", "\n\t")
                      for key in ("kiai." + name for name in NAMES) if key in data)
    end = text.rstrip().rindex("}")
    text = text[:end].rstrip() + entries + "\n}\n"
    json.loads(text)
    with open(SOUNDS, "w", encoding="utf-8") as f:
        f.write(text)
    print("%d of %d kiai recorded and in sounds.json" % (added, len(NAMES)))


if __name__ == "__main__":
    main()

"""Bosses of Mass Destruction's bosses, arenas and blocks for Kingdoms (com.jaymoskingdoms.bomd): the files that aren't code.

Bosses of Mass Destruction by miyo6032 (Barribob) is LGPL-3.0 (see
kingdoms/src/main/resources/licenses/bosses-of-mass-destruction/ for its licence and what was ported). From a checkout
of its source (github.com/miyo6032/bosses-of-mass-destruction, the 1.21.1 Fabric branch, version 1.10.2, commit
2fbd0dc79bea498bcad755c4ad9969055dc452c7) this copies the sounds, the bosses' models, animations and skins, the blocks'
and items' art, and the arenas' structures (their names renamed from bosses_of_mass_destruction: into jaymoskingdoms:).
Then it writes the sound entries, the lang part (lang/parts/bomd.json), blockstates, models, item definitions, spawn
eggs (vanilla_egg.py), loot tables, recipes, worldgen and tags. Rerunning gives the same files.

    python3 -I kingdoms/tools/gen_bomd.py <bosses-of-mass-destruction checkout>
"""
import json
import os
import shutil
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.join(HERE, "..", "..")
sys.path.insert(0, HERE)
sys.path.insert(0, os.path.join(REPO, "tools"))

RES = os.path.join(HERE, "..", "src", "main", "resources")
ASSETS = os.path.join(RES, "assets", "jaymoskingdoms")
DATA = os.path.join(RES, "data")
NS = "jaymoskingdoms"
OLD = "bosses_of_mass_destruction"

# what was theirs in the checkout
SRC = None


def theirs(*path):
    return os.path.join(SRC, "src", "main", "resources", *path)


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2, ensure_ascii=False)
        f.write("\n")


def copy(src, dst):
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    shutil.copyfile(src, dst)


def tag(path, add):
    """Puts `add` into a tag file (each kept if it's there already), leaving the file's own layout as it is."""
    if not os.path.exists(path):
        write(path, {"values": list(add)})
        return
    with open(path, encoding="utf-8") as f:
        text = f.read()
    have = json.loads(text)["values"]
    for v in add:
        if v in have:
            continue
        end = text.rindex("]")
        last = text.rindex('"', 0, end) + 1
        line = text.rfind("\n", 0, last) + 1
        indent = text[line:len(text[:line]) + len(text[line:]) - len(text[line:].lstrip())]
        text = text[:last] + ",\n" + indent + json.dumps(v) + text[last:]
        have.append(v)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)


def their_lang():
    with open(theirs("assets", OLD, "lang", "en_us.json"), encoding="utf-8") as f:
        return json.load(f)


# ---- sounds (all four bosses') ---------------------------------------------------------------------------------------

def sounds(lang):
    with open(theirs("assets", OLD, "sounds.json"), encoding="utf-8") as f:
        their = json.load(f)
    path = os.path.join(ASSETS, "sounds.json")
    with open(path, encoding="utf-8") as f:
        data = json.load(f)
    for name, entry in their.items():
        if name.startswith("earthdive_spear"):
            continue  # the spear is Powers' (a weapon)
        files = []
        for s in entry["sounds"]:
            s = s if isinstance(s, str) else s["name"]
            if s.startswith(OLD + ":"):
                file = s[len(OLD) + 1:]
                copy(theirs("assets", OLD, "sounds", file + ".ogg"), os.path.join(ASSETS, "sounds", "bomd", file + ".ogg"))
                files.append("%s:bomd/%s" % (NS, file))
            else:
                files.append("minecraft:" + s)
        key = "subtitles.%s.bomd.%s" % (NS, name)
        data["bomd." + name] = {"subtitle": key, "sounds": files}
        lang[key] = THEIR_LANG[entry["subtitle"]]
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(json.dumps(data, indent="\t", ensure_ascii=False) + "\n")


def damage(lang):
    write(os.path.join(DATA, NS, "damage_type", "shield_piercing.json"),
          {"exhaustion": 0.1, "message_id": "mob", "scaling": "when_caused_by_living_non_player"})
    tag(os.path.join(DATA, "minecraft", "tags", "damage_type", "bypasses_shield.json"), ["%s:shield_piercing" % NS])


THEIR_LANG = {}


def main():
    global SRC, THEIR_LANG
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    SRC = sys.argv[1]
    THEIR_LANG = their_lang()
    lang = {}
    sounds(lang)
    damage(lang)
    write(os.path.join(ASSETS, "lang", "parts", "bomd.json"), dict(sorted(lang.items())))


if __name__ == "__main__":
    main()

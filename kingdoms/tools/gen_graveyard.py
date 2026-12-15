"""The Graveyard's files that aren't code, for Kingdoms (com.jaymoskingdoms.graveyard).

The Graveyard by finallion (LithiumPlus) is GPL-3.0 (github.com/finallion/The_Graveyard; its licence and our notice are
in kingdoms/src/main/resources/licenses/the-graveyard/). Kingdoms is GPL-3.0 too, and folds it in whole: the Java was
moved under com.jaymoskingdoms.graveyard by hand, and this copies the rest from a checkout of its source (the 26.3
Fabric branch, commit cfb1cc2):
  - assets/graveyard and data/graveyard as they are (ids stay graveyard:*, so saved worlds, Kitchen's and our own tags
    and the pack's ports keep finding them), less its English lang file;
  - its English lines into our lang parts (lang/parts/graveyard.json; the other languages stay in assets/graveyard/lang);
  - its additions to vanilla's and the common tags: copied where Kingdoms has no such file, merged into ours where it has;
  - its advancements, as toasts only (announce_to_chat false: no discovery text in chat);
  - its licence, with our notice.
Not copied: Architectury's and the old mod's own files (architectury.common.json, its mixin lists and access widener,
its logo); our mixin lists and fabric.mod.json carry what they did. Rerunning gives the same files.

    python3 -I kingdoms/tools/gen_graveyard.py <The_Graveyard checkout>
"""
import json
import os
import shutil
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, "..", "src", "main", "resources")
NS = "graveyard"
# Ours, not the old mod's: these are Architectury's and Fabric's own files, or carried by Kingdoms' own.
SKIP = ("architectury.common.json", "graveyard-common.mixins.json", "graveyard-moonrise.mixins.json",
        "graveyard.accesswidener")


def write(path, data, indent=2):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=indent, ensure_ascii=False)
        f.write("\n")


def copy(src, dst):
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    shutil.copyfile(src, dst)


def indent_of(path):
    """The indent an existing json file of ours uses (a tab or two spaces), so a merge changes only its lines."""
    for line in open(path, encoding="utf-8"):
        if line[:1] in ("\t", " "):
            return "\t" if line[0] == "\t" else len(line) - len(line.lstrip(" "))
    return 2


def merge_tag(src, dst):
    """Their tag's values added to ours (ours first, in our order), each once."""
    theirs, ours = json.load(open(src, encoding="utf-8")), json.load(open(dst, encoding="utf-8"))
    have = [json.dumps(v, sort_keys=True) for v in ours.get("values", [])]
    for v in theirs.get("values", []):
        if json.dumps(v, sort_keys=True) not in have:
            ours.setdefault("values", []).append(v)
            have.append(json.dumps(v, sort_keys=True))
    write(dst, ours, indent_of(dst))


def resources(common):
    for root, _, files in os.walk(common):
        for name in sorted(files):
            src = os.path.join(root, name)
            rel = os.path.relpath(src, common).replace(os.sep, "/")
            if rel in SKIP:
                continue
            dst = os.path.join(RES, rel)
            if rel == f"assets/{NS}/lang/en_us.json":
                lang(src)
            elif rel.startswith(f"data/{NS}/advancement/"):
                advancement(src, dst)
            elif rel.startswith(("data/minecraft/", "data/c/")) and os.path.exists(dst) and not same_file(src, dst):
                merge_tag(src, dst)
            else:
                copy(src, dst)


def same_file(a, b):
    return open(a, "rb").read() == open(b, "rb").read()


def lang(src):
    """Its English lines go in our lang parts; a key one of our parts already has with other words stops the run."""
    lines = json.load(open(src, encoding="utf-8"))
    parts = os.path.join(RES, "assets", "jaymoskingdoms", "lang", "parts")
    for name in sorted(os.listdir(parts)):
        if name == "graveyard.json":
            continue
        ours = json.load(open(os.path.join(parts, name), encoding="utf-8"))
        for k, v in lines.items():
            if k in ours and ours[k] != v:
                sys.exit(f"{k}: lang/parts/{name} says {ours[k]!r}, The Graveyard {v!r}")
    write(os.path.join(parts, "graveyard.json"), lines)


def advancement(src, dst):
    """A toast, never a line in chat (the pack's rule: discoveries aren't announced)."""
    adv = json.load(open(src, encoding="utf-8"))
    display = adv.get("display")
    if display is not None:
        display["announce_to_chat"] = False
        display["show_toast"] = True
    write(dst, adv)


def licence(checkout):
    out = os.path.join(RES, "licenses", "the-graveyard")
    copy(os.path.join(checkout, "LICENSE"), os.path.join(out, "LICENSE"))
    with open(os.path.join(out, "NOTICE.txt"), "w", encoding="utf-8", newline="\n") as f:
        f.write(
            "The Graveyard\n"
            "Copyright finallion (LithiumPlus) and its contributors.\n"
            "Source: https://github.com/finallion/The_Graveyard (26.3 Fabric branch, commit cfb1cc2)\n"
            "Licence: GNU General Public License v3.0 only (LICENSE, beside this file)\n"
            "\n"
            "Jaymo's Kingdoms (GPL-3.0) includes The Graveyard whole, modified: its Java is moved under\n"
            "com.jaymoskingdoms.graveyard and made to run as part of Kingdoms (Architectury's platform calls replaced\n"
            "by their Fabric versions, its client code split into Kingdoms' client sources), its Nightmare hunts as\n"
            "Kingdoms' Nightmare does, its Corrupted Champion carries Kingdoms' boss bar and entrance, its horde warning\n"
            "shows over the hotbar and its advancements show as toasts only. Its art, sounds, models, structures and\n"
            "data are its own, under its own ids (graveyard:*). Every changed file says so at its top.\n"
            "The files copied from it are made by kingdoms/tools/gen_graveyard.py.\n"
        )


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    checkout = sys.argv[1]
    resources(os.path.join(checkout, "common", "src", "main", "resources"))
    licence(checkout)


if __name__ == "__main__":
    main()

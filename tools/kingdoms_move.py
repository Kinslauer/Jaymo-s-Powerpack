#!/usr/bin/env python3
"""Moves Kingdoms' loose classes into the folder of their subject, a few subjects at a time.

    python3 tools/kingdoms_move.py world/animals world/woodland monsters
    python3 tools/kingdoms_move.py --dry world/animals          counts only, nothing written

The subjects and what is in each are tools/kingdoms_subjects.txt's; a moved class comes off that list. For each class it:
  - moves the file (git mv) and changes its package line;
  - makes public whatever classes outside its new package use (and what it uses of theirs), and nothing else;
  - imports it wherever its neighbours used it with no import, and changes every import and full name of it;
  - changes the names other mods and the resources know it by as text (what tools/name_links.py follows);
  - changes its path in tools, docs, rules and notices.

Who uses what is read by tools/KingdomsRefs.java (JDK 21 or later; Minecraft's own code isn't needed). It can miss a use whose
types only Minecraft knows, so the build is what proves a move. Move nothing by hand in the same commit: git then follows
each file, and open branches merge across the move.
"""
import collections
import functools
import os
import re
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
LIST = ROOT / "tools" / "kingdoms_subjects.txt"
HOME = "com.jaymoskingdoms"
SIDES = [ROOT / "kingdoms" / "src" / side / "java" for side in ("main", "client", "gametest")]
MAIN = SIDES[0] / "com" / "jaymoskingdoms"
# git leaves folders with these names out (.gitignore), so files moved there would vanish
IGNORED = {"classes", "build", "out", "bin", "run"}
QUIET = re.compile(r'"""(?:.|\n)*?"""|"(?:\\.|[^"\\\n])*"|\'(?:\\.|[^\'\\\n])+\'|//[^\n]*|/\*(?:.|\n)*?\*/')
CAPITAL = re.compile(r"(?<![\w.])([A-Z]\w*)")


def subjects():
    under, now = {}, None
    for line in LIST.read_text(encoding="utf-8").splitlines():
        if line.startswith("#") or not line.strip():
            continue
        if not line[0].isspace():
            now = line.partition(":")[0]
            under[now] = []
        else:
            under[now] += line.split()
    return under


def java_files():
    for side in SIDES:
        for folder, _, files in os.walk(side):
            for f in files:
                if f.endswith(".java"):
                    p = Path(folder) / f
                    yield p, ".".join(p.relative_to(side).with_suffix("").parts)


@functools.lru_cache(maxsize=None)
def read(path):
    with open(path, encoding="utf-8", newline="") as f:
        return f.read()


def write(path, text):
    read.cache_clear()
    with open(path, "w", encoding="utf-8", newline="") as f:
        f.write(text)


def references(given=None):
    """(uses, declared): who uses what of whom, and where each thing that isn't public is declared."""
    out = given or os.path.join(tempfile.mkdtemp(), "refs.tsv")
    if not given:
        subprocess.run(["java", "-Xmx6g", str(ROOT / "tools" / "KingdomsRefs.java"), out, *map(str, SIDES)], check=True)
    uses, declared = [], collections.defaultdict(list)
    with open(out, encoding="utf-8") as f:
        for line in f:
            row = line.rstrip("\n").split("\t")
            if row[0] == "use":
                uses.append(row[1:])
            elif row[3] != "private":
                declared[(row[1], row[2])].append((row[3], int(row[4])))
    return uses, declared


def by_eye(uses, declared, parted):
    """
    What javac couldn't settle for want of Minecraft's types, read off the text: Class.member of a class of ours, and .member
    where a type of ours that has one is at hand and the name is nothing else there that javac knows.
    """
    seen, known, near = set(), collections.defaultdict(set), collections.defaultdict(set)
    for user, owner, kind, _, member, *_ in uses:
        seen.add((user, owner, member.partition("/")[0]))
        known[user].add(member.partition("/")[0].rpartition(".")[2])
        if kind == "REACHED" and parted(user, owner):
            near[user].add((owner, member))
    files = {cls: path for path, cls in java_files()}
    closed, inside = collections.defaultdict(set), collections.defaultdict(lambda: collections.defaultdict(set))
    for (owner, member), spots in declared.items():
        name = member.partition("/")[0]
        closed[owner, name].add(member)
        kind, _, simple = name.rpartition(".")
        text = read(files[owner])
        if any(not re.match(r"(?:\w+ )*static ", text[at:at + 60]) for _, at in spots):
            inside[owner, kind][simple].add(member)              # (a static one is called by its class's name)
    found = set()
    for cls, path in files.items():
        code = QUIET.sub(lambda m: " " * len(m[0]), read(path))
        for name, member in re.findall(r"(?<![\w.])([A-Z]\w*)\s*(?:\.|::)\s*(\w+)", code):
            owner = f"{HOME}.{name}"
            if owner != cls and (owner, member) in closed and (cls, owner, member) not in seen and parted(owner, cls):
                found |= {(owner, m) for m in closed[owner, member]}
        if near[cls]:
            loose = set(re.findall(r"[\w)\]]\s*(?:\.|::)\s*([a-z]\w*)", code)) - known[cls]
            for owner, kind in near[cls]:
                for simple in loose & inside[owner, kind].keys():
                    found |= {(owner, m) for m in inside[owner, kind][simple]}
    return found


def to_open(uses, declared, parted):
    """What has to be public once some that were together are parted."""
    wanted, over = set(), []
    for user, owner, kind, is_open, member, *own in uses:
        apart = parted(user, owner)
        if kind == "OVERRIDDEN":
            over.append((owner, member, user, own[0], apart, is_open))
        elif apart and (is_open != "public" or kind == "METHOD"):       # (a public one may have a namesake that is meant)
            wanted.add((owner, member))
    # an override can't be less open than what it overrides, and one that ends up a folder away stops overriding at all
    grew = True
    while grew:
        grew = False
        for owner, member, user, own, apart, is_open in over:
            if ((owner, member) in wanted or apart and is_open == "package") and not {(owner, member), (user, own)} <= wanted:
                wanted |= {(owner, member), (user, own)}
                grew = True
    return {w for w in wanted if w in declared}


def main():
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    dry = "--dry" in sys.argv
    given = next((a.split("=", 1)[1] for a in sys.argv if a.startswith("--refs=")), None)
    under = subjects()
    unknown = [a for a in args if a not in under or a == "start"]
    if not args or unknown:
        print(f"no such subject: {', '.join(unknown)}" if unknown else __doc__)
        return 1
    if any(part in IGNORED for a in args for part in a.split("/")):
        print("git ignores a folder of that name")
        return 1
    new = {}                                                    # simple name -> the package it goes to
    for subject in args:
        for name in under[subject]:
            if (MAIN / subject / f"{name}.java").exists():
                print(f"{subject} already has a {name}")
                return 1
            new[name] = f"{HOME}.{subject.replace('/', '.')}"
    full = {f"{HOME}.{n}": f"{p}.{n}" for n, p in new.items()}

    def place(cls):
        return full.get(cls, cls).rpartition(".")[0]

    def parted(one, other):
        """In one package till now, and no longer."""
        return one.rpartition(".")[0] == other.rpartition(".")[0] and place(one) != place(other)

    uses, declared = references(given)
    opened = to_open(uses, declared, parted) | by_eye(uses, declared, parted)
    print(f"{len(new)} classes to move, {len(opened)} declarations to make public")
    if dry:
        return 0

    marks = collections.defaultdict(set)
    for cls, member in opened:
        marks[cls].update(declared[(cls, member)])
    names = re.compile(re.escape(HOME) + r"\.(" + "|".join(sorted(new, key=len, reverse=True)) + r")\b")
    touched, moves = 0, collections.defaultdict(list)
    for path, cls in list(java_files()):
        was = text = read(path)
        for is_open, at in sorted(marks.get(cls, ()), key=lambda m: -m[1]):
            rest = text[at:]
            text = text[:at] + "public " + (rest.removeprefix("protected ") if is_open == "protected" else rest)
        package = cls.rpartition(".")[0]
        goes = place(cls) if path.parent == MAIN else package
        text = names.sub(lambda m: f"{new[m[1]]}.{m[1]}", text)
        # what its old neighbours called by a bare name now needs an import, both ways
        body = re.sub(r"^(?:import|package) .*$", "", QUIET.sub(lambda m: " " * len(m[0]), text), flags=re.M)
        body = re.sub(r"\.\s*@\w+\s+(?=[A-Z])", ".", body)              # (Cordon.@Nullable Rank is Cordon's own)
        imported = {i.rpartition(".")[2] for i in re.findall(r"^import ([\w.]+);", text, re.M)}
        own = set(re.findall(r"\b(?:class|interface|enum|record)\s+([A-Z]\w*)", body))
        need = set()
        if package == HOME:
            for word in set(CAPITAL.findall(body)) - imported - own:
                home = f"{HOME}.{word}"
                if home != cls and (home in full or (MAIN / f"{word}.java").exists() or home in KNOWN) and place(home) != goes:
                    need.add(full.get(home, home))
        if goes != package:
            text = re.sub(r"^package [\w.]+;", f"package {goes};", text, count=1, flags=re.M)
        text = re.sub(r"^import " + re.escape(goes) + r"\.\w+;\r?\n", "", text, flags=re.M)      # a neighbour by now
        if need:
            text = add_imports(text, need)
        if text != was:
            write(path, text)
            touched += 1
        if goes != package:
            moves[SIDES[0] / Path(*goes.split("."))].append(str(path))
    for folder, paths in moves.items():
        folder.mkdir(parents=True, exist_ok=True)
        subprocess.run(["git", "mv", *paths, str(folder)], cwd=ROOT, check=True)
    print(f"{touched} Kingdoms files changed")
    print(f"{by_name(new)} files changed that know them as text")
    print(f"{by_path(new)} tools, docs and notices changed that know them by path")
    off_the_list(set(new))
    return 0


# every class straight in Kingdoms' first package, on any side: neighbours need no import
KNOWN = set()


def add_imports(text, need):
    end = "\r\n" if "\r\n" in text else "\n"
    lines = text.split(end)
    at = [i for i, line in enumerate(lines) if re.match(r"import (?!static)", line)]
    fresh = [f"import {n};" for n in sorted(need)]
    if not at:
        first = next(i for i, line in enumerate(lines) if line.startswith("package "))
        lines[first + 1:first + 1] = ["", *fresh]
        return end.join(lines)
    for line in fresh:                                          # each in its place among those there, if they are in order
        at = [i for i, have in enumerate(lines) if re.match(r"import (?!static)", have)]
        spot = next((i for i in at if lines[i] > line), at[-1] + 1)
        lines.insert(spot, line)
    return end.join(lines)


def by_name(new):
    sys.path.insert(0, str(ROOT / "tools"))
    import name_links
    links = name_links.Links()
    links.gather()
    joined = {key[1] for (key, prefix) in links.helpers if prefix == HOME + "."}
    call = re.compile(r"(\b(?:" + "|".join(sorted(joined)) + r")\(\s*\")(" + "|".join(sorted(new, key=len, reverse=True)) + r")(?=[\"$.])")
    whole = re.compile(r"(\"com\.jaymoskingdoms\.)(" + "|".join(sorted(new, key=len, reverse=True)) + r")(?=[\"$:])")
    slashed = re.compile(r"(Lcom/jaymoskingdoms/)(" + "|".join(sorted(new, key=len, reverse=True)) + r")(?=[;$])")
    files = {f for (cls, _, _), at in links.found.items() if cls.startswith(HOME + ".") and cls[len(HOME) + 1:] in new for f in at}
    changed = 0
    for f in sorted(files):
        was = text = read(ROOT / f)
        dots = {n: p[len(HOME) + 1:] + "." for n, p in new.items()}
        text = whole.sub(lambda m: m[1] + dots[m[2]] + m[2], text)
        text = slashed.sub(lambda m: m[1] + dots[m[2]].replace(".", "/") + m[2], text)
        if not f.startswith("kingdoms/src/main"):
            text = call.sub(lambda m: m[1] + dots[m[2]] + m[2], text)
        if text != was:
            write(ROOT / f, text)
            changed += 1
    return changed


def by_path(new):
    one = "(" + "|".join(sorted(new, key=len, reverse=True)) + ")"
    path = re.compile(r"(com/jaymoskingdoms/)" + one + r"(?=\.java\b)")
    joined = re.compile(r"(\"com\", \"jaymoskingdoms\", )\"" + one + r"(?=\.java\b)")            # os.path.join's
    dotted = re.compile(r"(com\.jaymoskingdoms\.)" + one + r"\b")
    listed = subprocess.run(["git", "grep", "-lIE", 'com[/.]jaymoskingdoms[/.]|"jaymoskingdoms", "', "--", "tools", "kingdoms/tools", "docs", ".claude", ".agents",
                             "*.md", "*.txt", "*LICENSE*", ":!docs/codemap", ":!changes", ":!*MODLOG.md", ":!docs/modlog"],
                            cwd=ROOT, capture_output=True, text=True).stdout.split("\n")
    changed = 0
    for f in filter(None, listed):
        was = read(ROOT / f)
        text = path.sub(lambda m: m[1] + new[m[2]][len(HOME) + 1:].replace(".", "/") + "/" + m[2], was)
        text = joined.sub(lambda m: m[1] + "".join(f'"{part}", ' for part in new[m[2]][len(HOME) + 1:].split(".")) + '"' + m[2], text)
        if f.endswith(".py"):
            text = dotted.sub(lambda m: f"{new[m[2]]}.{m[2]}", text)
            if text != was and f"package {HOME};" in text:
                print(f"look at {f}: it writes a class for Kingdoms' first package")
        if text != was:
            write(ROOT / f, text)
            changed += 1
    return changed


def off_the_list(gone):
    """Takes the moved classes off the list; a subject with none left goes too."""
    out, block = [], []

    def flush():
        head, names = block[0], [n for line in block[1:] for n in line.split() if n not in gone]
        if names:
            out.append(head)
            line = "\t"
            for n in names:
                if len(line) + len(n) > 116:
                    out.append(line.rstrip())
                    line = "\t"
                line += n + " "
            out.extend([line.rstrip(), ""])

    for line in LIST.read_text(encoding="utf-8").splitlines():
        if line.startswith("#"):
            out.append(line)
        elif not line.strip():
            if block:
                flush()
                block = []
            elif not out or out[-1]:
                out.append("")
        else:
            block.append(line)
    if block:
        flush()
    LIST.write_text("\n".join(out).rstrip() + "\n", encoding="utf-8", newline="\n")


if __name__ == "__main__":
    for side in SIDES:
        KNOWN |= {f"{HOME}.{p.stem}" for p in (side / "com" / "jaymoskingdoms").glob("*.java")}
    sys.exit(main())

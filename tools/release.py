#!/usr/bin/env python3
"""Turns pending change notes into version bumps and MODLOG entries. Run on master after a merge.

    py -3 tools/release.py              do it (writes files; commit them yourself)
    py -3 tools/release.py --dry-run    print what it would do, change nothing
    py -3 tools/release.py --check      exit 1 if notes are waiting (pbdr uses it to warn)

The release workflow (.github/workflows/release.yml) runs this on every push to master and commits the result, so
nobody normally runs it by hand. It exists because every PR used to bump the same `version=` line and append to the
end of the same MODLOG, and each squash merge made every later PR "conflict" on those lines.

A PR now adds a note instead (see changes/README.md): `changes/<powers|kingdoms|kitchen|tinkering>/<slug>.md`, first line
`# <title>`, then the MODLOG text. For each note, oldest first, this script:
  1. raises that mod's patch version in its gradle.properties (0.21.64 -> 0.21.65), or, when the note has a
     `bump: minor` line, the minor version (0.21.109 -> 0.22.0; `bump: major` gives 1.0.0). Only when Andy asks;
     a patch release that would reach PATCH_ROLLOVER becomes a minor one instead (0.21.99 -> 0.22.0), so every 100
     patch releases of a mod step its minor version (Andy, 2026-11-13);
     When anything both the server and a player's game use has changed since that mod's last release, `shared_version` is
     set to the new version too: a game on another shared version is turned away at join (CLIENT_ONLY says what doesn't count);
  2. appends `## <version> (<date>): <title> (#<PR>)` and the note's text to the end of the mod's MODLOG;
  3. deletes the note.
Then it updates the version table in docs/vault/Home.md and regenerates docs/codemap/ (also kept out of PRs).
"""
import datetime
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
MODS = {  # note folder -> (name, properties file, MODLOG, row name on docs/vault/Home.md)
    "powers": ("Powers", "gradle.properties", "MODLOG.md", "Jaymo's Powers (and the pack)"),
    "kingdoms": ("Kingdoms", "kingdoms/gradle.properties", "kingdoms/MODLOG.md", "Jaymo's Kingdoms"),
    "kitchen": ("Kitchen", "kitchen/gradle.properties", "kitchen/MODLOG.md", "Jaymo's Kitchen"),
    "tinkering": ("Tinkering", "tinkering/gradle.properties", "tinkering/MODLOG.md", "Jaymo's Tinkering"),
}
VERSION = re.compile(r"^(version\s*=\s*)(\S+)", re.M)
SHARED = re.compile(r"^(shared_version\s*=\s*)(\S+)", re.M)
# What each mod's jar is made of. Tinkering has no shared version: it doesn't check a player's at join.
SOURCES = {
    "powers": ["src", "build.gradle", "libs", "ports"],
    "kingdoms": ["kingdoms/src", "kingdoms/build.gradle", "kingdoms/libs"],
    "kitchen": ["kitchen/src", "kitchen/build.gradle", "kitchen/libs"],
}
# Paths in them that only a player's own game uses (or no game at all). Everything else counts as shared: when in doubt,
# a needless "update your server" beats being dropped mid-game because the two sides sent different data.
CLIENT_ONLY = re.compile(r"(^|/)src/client/|(^|/)src/(gametest|test)/|/src/main/resources/(assets|licenses|library-licences)/"
                         r"|^src/main/resources/(assets|licenses)/|\.client\.mixins\.json$|\.md$")
# A patch number this high rolls over into the next minor version: x.y.99 -> x.(y+1).0, so 100 patch releases per minor.
PATCH_ROLLOVER = 100


def git(*args):
    return subprocess.run(["git", *args], cwd=ROOT, capture_output=True, text=True).stdout.strip()


def pending():
    """[(added-at, mod, path)] for every note, oldest first (by the commit that added it; uncommitted ones last)."""
    notes = []
    for mod in MODS:
        for f in sorted((ROOT / "changes" / mod).glob("*.md")):
            rel = f.relative_to(ROOT).as_posix()
            when = git("log", "--diff-filter=A", "--format=%ct", "-1", "--", rel)
            notes.append((int(when) if when else 2 ** 40, mod, f))
    return sorted(notes, key=lambda n: (n[0], n[2].name))


BUMP = re.compile(r"^bump:\s*(patch|minor|major)\s*$", re.I)


def read_note(f):
    """(title, body, level). The title is the first `# ` line; without one it's the file name. A `bump: minor` (or
    `major`) line anywhere asks for a bigger version step and is left out of the MODLOG text; the default is patch."""
    lines = f.read_text(encoding="utf-8").strip().splitlines()
    title = f.stem.replace("-", " ").replace("_", " ")
    if lines and lines[0].startswith("# "):
        title = lines[0][2:].strip()
        lines = lines[1:]
    level = "patch"
    for line in [l for l in lines if BUMP.match(l.strip())]:
        level = BUMP.match(line.strip()).group(1).lower()
        lines.remove(line)
    return title, "\n".join(lines).strip(), level


def pr_number(f):
    """The PR that added the note, from its squash-merge subject `... (#1136)`. A PR merged with a merge commit added the
    note in one of its own commits, which has no number: then it's the first merge after that commit that brought it
    in (`... (#2073)` or `Merge pull request #2073 ...`)."""
    path = f.relative_to(ROOT).as_posix()
    added = git("log", "--diff-filter=A", "--format=%H%x09%s", "-1", "--", path)
    if not added:
        return None
    sha, _, subject = added.partition("\t")
    m = re.search(r"\(#(\d+)\)\s*$", subject)
    if m:
        return m.group(1)
    for line in git("log", "--merges", "--ancestry-path", "--reverse", "--format=%s", f"{sha}..HEAD").splitlines():
        m = re.search(r"\(#(\d+)\)\s*$", line) or re.match(r"Merge pull request #(\d+)", line)
        if m:
            return m.group(1)
    return None


def bump(v, level="patch"):
    """0.21.64 -> 0.21.65 (patch), 0.22.0 (minor) or 1.0.0 (major). A patch bump that would reach PATCH_ROLLOVER is a
    minor bump instead (0.21.99 -> 0.22.0; a mod already past it, 0.7.815, goes to 0.8.0)."""
    parts = v.split(".")
    if level == "patch" and len(parts) >= 3 and int(parts[-1]) + 1 >= PATCH_ROLLOVER:
        level = "minor"
    at = {"major": 0, "minor": 1}.get(level, len(parts) - 1)
    at = min(at, len(parts) - 1)
    parts[at] = str(int(parts[at]) + 1)
    return ".".join(parts[:at + 1] + ["0"] * (len(parts) - at - 1))


def is_shared(path):
    return not CLIENT_ONLY.search(path)


def shared_changes(mod, prop_file):
    """The files both sides use that changed since the mod's last release (the last commit that moved its version line)."""
    last = git("log", "-1", "--format=%H", "-G", r"^version\s*=", "--", prop_file)
    if not last:
        return [prop_file]
    # --no-renames: a file moved out of the shared code counts by its old place too
    changed = git("diff", "--name-only", "--no-renames", last, "HEAD", "--", *SOURCES[mod]).splitlines()
    return [p for p in changed if is_shared(p)]


def main():
    args = set(sys.argv[1:])
    notes = pending()
    if "--check" in args:
        for _, mod, f in notes:
            print(f"pending: {f.relative_to(ROOT).as_posix()}")
        return 1 if notes else 0
    dry = "--dry-run" in args
    if not notes:
        print("No change notes waiting.")
        return 0

    today = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%d")
    props, logs, released = {}, {}, {}
    for _, mod, f in notes:
        name, prop_file, log_file, _ = MODS[mod]
        if prop_file not in props:
            props[prop_file] = (ROOT / prop_file).read_text(encoding="utf-8")
            logs[log_file] = (ROOT / log_file).read_text(encoding="utf-8")
        title, body, level = read_note(f)
        new = bump(VERSION.search(props[prop_file]).group(2), level)
        props[prop_file] = VERSION.sub(lambda m: m.group(1) + new, props[prop_file], count=1)
        pr = pr_number(f)
        entry = f"## {new} ({today}): {title}" + (f" (#{pr})" if pr else "") + "\n\n" + body + "\n"
        logs[log_file] = logs[log_file].rstrip("\n") + "\n\n" + entry
        released.setdefault(mod, []).append(new)
        print(f"{name} {new}: {f.relative_to(ROOT).as_posix()}" + (f" (PR #{pr})" if pr else ""))
        if dry:
            print("    " + entry.replace("\n", "\n    ").rstrip())

    for mod, vs in released.items():
        if mod not in SOURCES:
            continue
        name, prop_file, _, _ = MODS[mod]
        shared = shared_changes(mod, prop_file)
        if shared:
            props[prop_file] = SHARED.sub(lambda m: m.group(1) + vs[-1], props[prop_file], count=1)
            print(f"{name}: shared version {vs[-1]} ({len(shared)} shared files changed, such as {shared[0]})")
        else:
            print(f"{name}: shared version stays {SHARED.search(props[prop_file]).group(2)} (only players' own side changed)")

    summary = ", ".join(f"{MODS[m][0]} {vs[-1]}" for m, vs in released.items())
    if dry:
        print(f"\nDry run: would release {summary}; nothing written.")
        return 0

    for path, text in {**props, **logs}.items():
        (ROOT / path).write_bytes(text.encode("utf-8"))
    for _, _, f in notes:
        f.unlink()
    home = ROOT / "docs/vault/Home.md"
    if home.exists():
        text = home.read_text(encoding="utf-8")
        for mod, vs in released.items():
            row = re.escape(MODS[mod][3])
            text = re.sub(rf"^(\| {row} \| \*\*)[^*]+(\*\*)", lambda m: m.group(1) + vs[-1] + m.group(2), text,
                          flags=re.M)
        home.write_bytes(text.encode("utf-8"))
    subprocess.run([sys.executable, str(ROOT / "tools/codemap.py")], cwd=ROOT, check=False)
    print(f"Released {summary}.")
    (ROOT / "build").mkdir(exist_ok=True)
    (ROOT / "build/release-summary.txt").write_text(summary, encoding="utf-8")
    return 0


if __name__ == "__main__":
    sys.exit(main())

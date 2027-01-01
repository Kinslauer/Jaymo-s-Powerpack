#!/usr/bin/env python3
# Checks PR vs master: change notes (no version/MODLOG edits), jars, item models.
"""Checks a branch against master before it merges (run by .github/workflows/pr-checks.yml, or by hand).

    python3 tools/pr_checks.py [base-ref]      (default origin/master)

Fails (exit 1) when:
  1. a mod's code or resources changed but the PR adds no change note for it (changes/<mod>/<slug>.md), or the PR
     changes a `version=` line, adds to a MODLOG, or edits docs/codemap/. Those are done once, at merge time, by
     tools/release.py (the Release workflow), so PRs no longer conflict on them (changes/README.md);
  2. a libs/*.jar was added that is older than another jar of the same mod already in libs/
     (PR #1096 added kitchen 0.5.38 next to 0.5.57);
  3. a changed item model (models/item/*.json) is an exact copy of another model (PR #1096's 2.0 "reverse" model
     was the forward model);
  4. a changed item definition (items/*.json) uses exactly the same models as another item (PR #1096 pointed the
     gold, diamond and tempest daggers all at the base dagger's model).
  5. a loot condition is written as a bare name that names no predicate file (the server won't start:
     tools/predicate_check.py);
  6. an item or block texture the PR adds or changes looks script-made: per-pixel noise, soft gradients, far more
     colours than vanilla uses, half-transparent pixels (tools/art_audit.py, the Reason look's art check).
  7. a changed file still has merge conflict markers in it, or any *.mixins.json is not valid JSON (the game would crash
     at launch, and the server game tests never load the client ones).

A deliberate exception for 3, 4 or 6: add the file's repo path to tools/pr_checks_allow.txt with a short reason. A path
ending in "/" lets a whole folder through: only for another mod's art that Andy has said to ship as it is.
"""
import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
MODS = [  # (name, note folder, properties file, MODLOG, source folders whose changes need a change note)
    ("Powers", "powers", "gradle.properties", "MODLOG.md", ["src/"]),
    ("Kingdoms", "kingdoms", "kingdoms/gradle.properties", "kingdoms/MODLOG.md", ["kingdoms/src/"]),
    ("Kitchen", "kitchen", "kitchen/gradle.properties", "kitchen/MODLOG.md", ["kitchen/src/"]),
    ("Tinkering", "tinkering", "tinkering/gradle.properties", "tinkering/MODLOG.md", ["tinkering/src/"]),
]


def git(*args):
    return subprocess.run(["git", *args], cwd=ROOT, check=True, capture_output=True, text=True).stdout


def version_of(text):
    m = re.search(r"^version\s*=\s*(\S+)", text, re.M)
    return m.group(1) if m else None


def vtuple(v):
    return tuple(int(x) for x in re.findall(r"\d+", v or ""))


class Allowed(set):
    """Paths let through by name, or by being inside a folder that is listed with a "/" at its end."""

    def __init__(self, paths=()):
        super().__init__(paths)
        self.folders = tuple(p for p in self if p.endswith("/"))

    def __contains__(self, path):
        return super().__contains__(path) or path.startswith(self.folders)


def allowed():
    f = ROOT / "tools/pr_checks_allow.txt"
    if not f.exists():
        return Allowed()
    return Allowed(line.split("#")[0].strip() for line in f.read_text().splitlines() if line.split("#")[0].strip())


def models_in(node, out):
    if isinstance(node, dict):
        for k, v in node.items():
            if k == "model" and isinstance(v, str):
                # a bucket is one model with its own liquid drawn in it
                out.add(f"{v} of {node['fluid']}" if isinstance(node.get("fluid"), str) else v)
            else:
                models_in(v, out)
    elif isinstance(node, list):
        for v in node:
            models_in(v, out)
    return out


def main():
    base = sys.argv[1] if len(sys.argv) > 1 else "origin/master"
    merge_base = git("merge-base", base, "HEAD").strip()
    changes = [l.split("\t") for l in git("diff", "--name-status", merge_base, "HEAD").splitlines()]
    changed = {c[-1] for c in changes if c[0][0] != "D"}
    added = {c[-1] for c in changes if c[0][0] in "AR"}
    allow = allowed()
    errors = []

    # 1. change notes instead of versions and MODLOGs
    for name, folder, props, log, src in MODS:
        notes = [p for p in added if p.startswith(f"changes/{folder}/") and p.endswith(".md")]
        if any(p.startswith(f) for p in changed for f in src) and not notes:
            errors.append(f"{name} changed but the PR adds no change note. Add changes/{folder}/<branch-name>.md: "
                          f"first line '# <title>', then what a player will see (changes/README.md).")
        for n in notes:
            text = (ROOT / n).read_text(encoding="utf-8").strip()
            if not text.startswith("# ") or len(text.splitlines()) < 2:
                errors.append(f"{n}: start with a '# <title>' line, then the entry's text.")
            if re.search(r"^##\s*\d+\.\d+", text, re.M):
                errors.append(f"{n}: leave the version number out; the release step adds it.")
        try:
            old = version_of(git("show", f"{merge_base}:{props}"))
        except subprocess.CalledProcessError:
            old = None
        if props in changed and old and version_of((ROOT / props).read_text()) != old:
            errors.append(f"{props}: don't change version= (master's is {old}). The release step bumps it after "
                          f"the merge; put a change note in changes/{folder}/ instead.")
        # (a new mod's own MODLOG starts as a header, with no entries)
        if log in added and not re.search(r"^## ", (ROOT / log).read_text(encoding="utf-8"), re.M):
            continue
        if log in changed and int((git("diff", "--numstat", merge_base, "HEAD", "--", log).split() or ["0"])[0]):
            errors.append(f"{log}: don't add to the MODLOG. Put the entry in changes/{folder}/<branch-name>.md; "
                          f"the release step appends it with the new version after the merge.")
    for p in sorted(changed):
        note_path = re.match(r"changes/(powers|kingdoms|kitchen|tinkering)/[^/]+\.md$", p)
        if p.startswith("changes/") and p != "changes/README.md" and not note_path:
            errors.append(f"{p}: change notes go in changes/<powers|kingdoms|kitchen|tinkering>/<name>.md.")
    if "tools/codemap.py" not in changed and any(p.startswith("docs/codemap/") for p in changed):
        errors.append("docs/codemap/ changed: leave it out of the PR (git checkout origin/master -- docs/codemap); "
                      "the release step regenerates it after the merge.")

    # 1b. the shared screen style: UiStyle, Ui, KitchenUi and each FlatButton are generated copies
    styled = subprocess.run([sys.executable, str(ROOT / "tools" / "ui_style.py"), "--check"], capture_output=True, text=True)
    if styled.returncode:
        errors.append(styled.stdout.strip().replace("\n", " "))

    # 1c. the story quests' data files (tales and overheard scenes) fit the format the game reads
    tales = subprocess.run([sys.executable, str(ROOT / "tools" / "tale_check.py")], capture_output=True, text=True)
    if tales.returncode:
        errors.append(tales.stdout.strip().replace("\n", " | "))

    # 1c2. loot conditions written as a bare name stop the server starting (tools/predicate_check.py)
    preds = subprocess.run([sys.executable, str(ROOT / "tools" / "predicate_check.py")], capture_output=True, text=True)
    if preds.returncode:
        errors.append(preds.stdout.strip().replace("\n", " | "))

    # 1d. the Reason look: textures a PR adds or changes must not look script-made (tools/art_audit.py)
    pngs = sorted(p for p in changed if p.endswith(".png") and (ROOT / p).exists())
    if pngs:
        sys.path.insert(0, str(ROOT / "tools"))
        import art_audit
        fails, _ = art_audit.check(pngs, allow)
        for f in fails:
            errors.append(f"{f}. Paint it to the Reason look's rules (docs/Vanilla-Style.md), or add the path to "
                          f"tools/pr_checks_allow.txt with a reason.")

    # 2. old jars in libs/
    jars = {}
    for jar in (ROOT / "libs").glob("*.jar"):
        m = re.match(r"(.+?)-(\d[\w.+-]*)\.jar$", jar.name)
        if m:
            jars.setdefault(m.group(1), []).append((m.group(2), jar.name))
    for p in added:
        if not (p.startswith("libs/") and p.endswith(".jar")):
            continue
        m = re.match(r"(.+?)-(\d[\w.+-]*)\.jar$", Path(p).name)
        if not m:
            continue
        newer = [n for v, n in jars.get(m.group(1), []) if vtuple(v) > vtuple(m.group(2))]
        if newer:
            errors.append(f"{p} was added but libs/ already has newer {', '.join(newer)}. Don't add the old jar.")

    # 3. copied item models
    def norm(path):
        try:
            return json.dumps(json.loads(path.read_text()), sort_keys=True)
        except (ValueError, OSError):
            return None

    all_models = {}
    for f in ROOT.glob("**/src/main/resources/assets/*/models/item/**/*.json"):
        all_models[str(f.relative_to(ROOT))] = f
    by_content = {}
    for rel, f in all_models.items():
        by_content.setdefault(norm(f), []).append(rel)
    for rel in sorted(changed):
        if rel in all_models and rel not in allow:
            twins = [o for o in by_content.get(norm(all_models[rel]), []) if o != rel]
            if twins:
                errors.append(f"{rel} is an exact copy of {', '.join(twins)}. A variant (reverse grip, stage, "
                              f"colour) needs its own display transforms or textures.")

    # 4. item definitions sharing one model set
    defs = {}
    for f in ROOT.glob("**/src/main/resources/assets/*/items/*.json"):
        try:
            defs[str(f.relative_to(ROOT))] = frozenset(models_in(json.loads(f.read_text()), set()))
        except ValueError as e:
            if str(f.relative_to(ROOT)) in changed:
                errors.append(f"{f.relative_to(ROOT)} is not valid JSON: {e}")
    for rel in sorted(changed):
        if rel in defs and rel not in allow and defs[rel]:
            same = [o for o, ms in defs.items() if o != rel and ms == defs[rel]]
            if same:
                errors.append(f"{rel} uses exactly the same models as {', '.join(same)}. Each item (or stage) "
                              f"should point at its own model.")

    # 5. leftover conflict markers, and mixin configs the game can't read (a client-only one is loaded by no other check)
    for rel in sorted(changed):
        f = ROOT / rel
        if f.is_file() and re.search(rb"^(<<<<<<<|>>>>>>>) ", f.read_bytes(), re.M):
            errors.append(f"{rel} still has merge conflict markers in it.")
    for f in ROOT.glob("**/src/*/resources/*.mixins.json"):
        try:
            json.loads(f.read_text(encoding="utf-8"))
        except ValueError as e:
            errors.append(f"{f.relative_to(ROOT).as_posix()} is not valid JSON, so the game would crash at launch: {e}")

    # 6. a skill that can go on the skill bar with no picture: it shows as the game's pink and black square
    for f in (f for src in [ROOT / "src", *ROOT.glob("*/src")] for f in src.glob("main/resources/data/jaymo*/spell/*.json")):
        try:
            spell = json.loads(f.read_text(encoding="utf-8"))
        except ValueError as e:
            errors.append(f"{f.relative_to(ROOT).as_posix()} is not valid JSON: {e}")
            continue
        hidden = (spell.get("tooltip") or {}).get("show_header") is False      # (a staff's own blows: never on the bar)
        mod = f.parent.parent.name
        icon = f.parents[3] / "assets" / mod / "textures/spell" / (f.stem + ".png")
        if spell.get("type") == "ACTIVE" and not hidden and not icon.is_file():
            errors.append(f"{f.relative_to(ROOT).as_posix()} has no picture for the skill bar: {icon.relative_to(ROOT).as_posix()}")

    if errors:
        print("PR checks failed:\n")
        for e in errors:
            print(" - " + e)
        print("\nA deliberate copy or shared model: add its path to tools/pr_checks_allow.txt with a reason.")
        return 1
    print(f"PR checks passed ({len(changed)} changed files against {base}).")
    return 0


if __name__ == "__main__":
    sys.exit(main())

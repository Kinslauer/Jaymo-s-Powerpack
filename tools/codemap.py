"""Writes docs/codemap/<project>.md: one line per Java class with what it does and its main methods.

Agents read (or grep) the map first and open only the files they need, instead of searching thousands of files.
The Release workflow (tools/release.py) runs this after every merge to master and commits the maps; PRs don't commit
them, since every PR touching them conflicted with the next. Run it locally to see your own new classes, then put
master's maps back before the PR (`git checkout origin/master -- docs/codemap`).
`python3 tools/codemap.py --check` exits 1 if a map is out of date.

Kingdoms keeps about 2,100 classes loose in one package. tools/kingdoms_subjects.txt says what each is about, and the map
lists them by it: a heading per subject, with the subject on every line too, so grepping "[fight/stealth]" finds the lot.
"""
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PROJECTS = {
    "powers": "src",
    "kingdoms": "kingdoms/src",
    "kitchen": "kitchen/src",
    "tinkering": "tinkering/src",
}
OUT = os.path.join(ROOT, "docs", "codemap")
SUMMARY_MAX = 170   # characters of the class comment kept
SUBJECTS = {  # package whose classes are listed by subject -> the list (main side only)
    "com.jaymoskingdoms": os.path.join(ROOT, "tools", "kingdoms_subjects.txt"),
}
UNSORTED = "not sorted yet"
METHODS_MAX = 10    # method names listed per class

DECL = re.compile(r"^(?:public |protected |private )?(?:static )?(?:abstract |final |sealed |non-sealed )*"
                  r"(class|interface|enum|record|@interface) (\w+)([^{]*)", re.M)
METHOD = re.compile(r"^(?:\t| {4}| {2}(?! ))(?:@\w+(?:\([^)]*\))?\s+)*((?:public|protected|static|final|synchronized|default|abstract)\s+)+"
                    r"(?:<[^>]+>\s+)?[\w<>\[\],.? ]+?\s+(\w+)\s*\(", re.M)
SKIP = {"if", "for", "while", "switch", "return", "new", "catch"}


def subjects(path):
    """The list's subjects in its order, each with what it holds, and every class's subject."""
    about, of, now = {}, {}, None
    with open(path, encoding="utf-8") as f:
        for line in f:
            if line.startswith("#") or not line.strip():
                continue
            if not line[0].isspace():
                now, _, holds = line.partition(":")
                about[now] = holds.strip()
                continue
            for name in line.split():
                if name in of:
                    print(f"{os.path.basename(path)}: {name} is under both {of[name]} and {now}", file=sys.stderr)
                of[name] = now
    return about, of


def summary(text, at):
    head = text[:at]
    m = re.search(r"/\*\*(.*?)\*/\s*(?:@[\w.]+(?:\([^)]*\))?\s*)*$", head, re.S)
    if m:
        body = re.sub(r"^\s*\* ?", "", m.group(1), flags=re.M)
    else:
        lines = []
        for line in reversed(head.rstrip().splitlines()):
            s = line.strip()
            if s.startswith("//"):
                lines.insert(0, s[2:].strip())
            elif s.startswith("@"):
                continue
            else:
                break
        body = " ".join(lines)
    body = re.sub(r"\{@\w+ ([^}]*)\}", r"\1", body)
    body = re.sub(r"<[^>]+>", " ", body)
    body = re.sub(r"\s+", " ", body).strip()
    body = re.sub(r"^\(\d+\.\d+\.\d+\)\s*", "", body)
    end = next((e for e in re.finditer(r"(?<=[a-z0-9)'\"])[.;] ", body) if e.end() > 25), None)
    if end:
        body = body[:end.start() + 1]
    if len(body) > SUMMARY_MAX:
        body = body[:SUMMARY_MAX].rsplit(" ", 1)[0] + "..."
    return body


def entry(path, src_root):
    text = open(path, encoding="utf-8", errors="replace").read()
    d = DECL.search(text)
    if not d:
        return None
    kind, name, rest = d.groups()
    sup = ""
    m = re.search(r"\b(extends|implements)\s+([\w.]+)", rest)
    if m:
        sup = f" : {m.group(2)}"
    methods = []
    for mm in METHOD.finditer(text):
        n = mm.group(2)
        if n[0].islower() and n not in SKIP and n not in methods:
            methods.append(n)
    more = len(methods) - METHODS_MAX
    ms = ", ".join(methods[:METHODS_MAX]) + (f" +{more}" if more > 0 else "")
    lines = text.count("\n") + 1
    rel = os.path.relpath(path, ROOT).replace(os.sep, "/")
    kind = "" if kind == "class" else f" ({kind})"
    out = f"- `{name}`{kind}{sup} [{lines}] `{rel}`: {summary(text, d.start())}"
    if ms:
        out += f" Methods: {ms}"
    return out


def by_subject(entries, listed):
    """A package's lines under a heading for each subject, any class the list hasn't got first."""
    about, of = subjects(listed)
    under = {}
    for e in entries:
        name = re.match(r"- `(\w+)`", e).group(1)
        subject = of.pop(name, UNSORTED)
        under.setdefault(subject, []).append(e.replace("] `", f"] [{subject}] `", 1))
    if of:
        print(f"{os.path.basename(listed)} names classes that aren't loose any more: {', '.join(sorted(of))}", file=sys.stderr)
    out = []
    for subject in [UNSORTED, *about]:
        if subject in under:
            holds = about.get(subject, f"add each to {os.path.relpath(listed, ROOT).replace(os.sep, '/')}")
            out.append(f"### {subject}: {holds} ({len(under[subject])})")
            out.extend(sorted(under[subject], key=str.lower))
    return out


def build(project, src):
    base = os.path.join(ROOT, src)
    groups = {}
    for side in ("main", "client"):
        java = os.path.join(base, side, "java")
        for dirpath, _, files in os.walk(java):
            for f in sorted(files):
                if f.endswith(".java"):
                    pkg = os.path.relpath(dirpath, java).replace(os.sep, ".")
                    e = entry(os.path.join(dirpath, f), java)
                    if e:
                        groups.setdefault((side, pkg), []).append(e)
    count = sum(len(v) for v in groups.values())
    out = [f"# Code map: {project}", "",
           f"Generated by `tools/codemap.py` ({count} classes). One line per class: name, `[lines]`, path, what it does,"
           " then its main methods. Grep this before searching the code; regenerate after adding classes.", ""]
    for (side, pkg) in sorted(groups):
        out.append(f"## {pkg} ({side})")
        listed = SUBJECTS.get(pkg) if side == "main" else None
        if listed and os.path.exists(listed):
            out.extend(by_subject(groups[(side, pkg)], listed))
        else:
            out.extend(sorted(groups[(side, pkg)], key=str.lower))
        out.append("")
    return "\n".join(out)


def main():
    check = "--check" in sys.argv
    os.makedirs(OUT, exist_ok=True)
    stale = []
    for project, src in PROJECTS.items():
        if not os.path.isdir(os.path.join(ROOT, src)):
            continue
        text = build(project, src)
        path = os.path.join(OUT, project + ".md")
        old = open(path, encoding="utf-8").read() if os.path.exists(path) else None
        if old != text:
            stale.append(project)
            if not check:
                with open(path, "w", encoding="utf-8", newline="\n") as f:
                    f.write(text)
    if check:
        print("out of date: " + ", ".join(stale) if stale else "code maps are up to date")
        return 1 if stale else 0
    print("written: " + (", ".join(stale) or "nothing changed"))
    return 0


if __name__ == "__main__":
    sys.exit(main())

#!/usr/bin/env python3
"""Drafting new tales offline (Andy's picks a1, a2): no AI runs in the game. A short brief becomes a tale in our own
format, written by a Hermes bot overnight, checked here and by tale_check, text-passed by Quill, reviewed by a cloud
thread, and shipped only after Andy approves any new lore it brings. docs/Tale-Drafting.md has the whole loop.

Drafts live in docs/tale-drafts/<slug>/ (never packed into the jar):
    brief.md     who, where, what kind of trouble (written by `brief`)
    <slug>.json  the tale itself, in the format of data/jaymoskingdoms/tales/*.json (written by the drafter)
    status.md    what `check` found, and whether Andy has approved its lore

Run from the repo root:
    python3 tools/tale_draft.py brief <slug> --who "..." --where "..." --trouble "..." [--start letter] [--character id]
                                      [--after tale[:ending]] [--arc "..."] [--notes "..."]
    python3 tools/tale_draft.py pack <slug>       print everything the drafter needs: the brief, the rules, examples
    python3 tools/tale_draft.py check <slug>      tale_check plus draft checks; writes status.md (exit 1 on problems)
    python3 tools/tale_draft.py approve <slug>    ONLY on Andy's own word: its new names and lore are approved
    python3 tools/tale_draft.py ship <slug>       move an approved, clean draft into the game's tales, with a change note
    python3 tools/tale_draft.py list              every draft and where it stands
    python3 tools/tale_draft.py queue <slug> [for=hermes-a]   put the brief in the vault Inbox (PC, live vault only)
"""
import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DATA = ROOT / "kingdoms/src/main/resources/data/jaymoskingdoms"
TALES = DATA / "tales"
CHARACTERS = DATA / "characters"
LANG = ROOT / "kingdoms/src/main/resources/assets/jaymoskingdoms/lang/parts"
DRAFTS = ROOT / "docs/tale-drafts"
GLOSSARY = ROOT / "docs/vault/Context/Glossary.md"
SPEC = "docs/StoryQuests-Plan.md (sections 3 and 4)"
SLUG = re.compile(r"^[a-z][a-z0-9_]{2,60}$")
STARTS = ("letter", "notice", "giver", "rumour", "found", "companion")
# (a capitalised word inside a sentence that no tale, lang line, character or glossary has used yet: a new name,
# so new lore for Andy to approve)
NAME = re.compile(r"(?<![.!?\"]\s)(?<!^)\b([A-Z][a-z]+(?:[-'][A-Z]?[a-z]+)*)\b")
COMMON = {"I", "I'm", "I'd", "I'll", "I've", "Feast", "Mother", "Father", "Master", "Mistress", "Old", "Elder", "Captain",
          "Sergeant", "Examiner", "Goodwife", "Black"}
LONGEST_LINE = 420


def die(msg):
    print(msg)
    sys.exit(1)


def draft_dir(slug):
    if not SLUG.match(slug):
        die(f"'{slug}': a slug is lower case letters, digits and _ (it becomes the tale's file name)")
    return DRAFTS / slug


def read_brief(slug):
    path = draft_dir(slug) / "brief.md"
    if not path.exists():
        die(f"no brief for '{slug}': write one with `tale_draft.py brief {slug} ...`")
    fields = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        m = re.match(r"^- \*\*(\w+)\*\*: (.*)$", line)
        if m:
            fields[m.group(1)] = m.group(2).strip()
    return fields


def read_status(slug):
    path = draft_dir(slug) / "status.md"
    status = {"checked": "no", "problems": "", "names": "", "lore": "waiting"}
    if path.exists():
        for line in path.read_text(encoding="utf-8").splitlines():
            m = re.match(r"^(\w+): (.*)$", line)
            if m:
                status[m.group(1)] = m.group(2).strip()
    return status


def write_status(slug, status):
    lines = [f"{k}: {v}" for k, v in status.items()]
    (draft_dir(slug) / "status.md").write_text("\n".join(lines) + "\n", encoding="utf-8")


def args_to_fields(argv):
    fields, i = {}, 0
    while i < len(argv):
        if not argv[i].startswith("--") or i + 1 >= len(argv):
            die(f"expected --key value, got '{argv[i]}'")
        fields[argv[i][2:]] = argv[i + 1]
        i += 2
    return fields


# ---- brief ----------------------------------------------------------------------------------------------------------

def cmd_brief(slug, argv):
    fields = args_to_fields(argv)
    for need in ("who", "where", "trouble"):
        if not fields.get(need):
            die(f"a brief needs --{need}")
    if (TALES / f"{slug}.json").exists():
        die(f"there is already a tale called {slug}")
    start = fields.setdefault("start", "giver")
    if start not in STARTS:
        die(f"--start is one of {', '.join(STARTS)}")
    character = fields.get("character", "")
    if character and not (CHARACTERS / f"{character}.json").exists():
        die(f"no character file data/jaymoskingdoms/characters/{character}.json")
    after = fields.get("after", "")
    if after and not (TALES / f"{after.split(':')[0]}.json").exists():
        die(f"--after: no tale {after.split(':')[0]}")
    d = draft_dir(slug)
    d.mkdir(parents=True, exist_ok=True)
    order = ["who", "where", "trouble", "start", "character", "after", "arc", "notes"]
    body = [f"# Brief: {slug}", ""]
    body += [f"- **{k}**: {fields[k]}" for k in order if fields.get(k)]
    body += ["", f"Draft goes in `docs/tale-drafts/{slug}/{slug}.json`. Run `python3 tools/tale_draft.py pack {slug}` for the rules."]
    (d / "brief.md").write_text("\n".join(body) + "\n", encoding="utf-8")
    write_status(slug, {"checked": "no", "problems": "", "names": "", "lore": "waiting"})
    print(f"wrote {d.relative_to(ROOT)}/brief.md")


# ---- pack -----------------------------------------------------------------------------------------------------------

def tale_files():
    return sorted(TALES.glob("*.json"))


def load(path):
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return None


def examples(brief, n=3):
    """Tales to copy the shape of: the character's own first, then ones begun the same way, shortest first."""
    character, start = brief.get("character", ""), brief.get("start", "giver")
    own, same = [], []
    for f in tale_files():
        t = load(f)
        if not t:
            continue
        cast = t.get("cast", {})
        if character and any(isinstance(c, dict) and c.get("character") == character for c in cast.values()):
            own.append(f)
        elif t.get("start", {}).get("by") == start:
            same.append(f)
    same.sort(key=lambda f: f.stat().st_size)
    picked = own[-2:] + [f for f in same if f.stat().st_size < 16000][: n - min(len(own), 2)]
    return own, picked[:n]


def cmd_pack(slug):
    brief = read_brief(slug)
    own, picked = examples(brief)
    out = [f"=== Drafting {slug} ===", "", (draft_dir(slug) / "brief.md").read_text(encoding="utf-8")]
    out += ["=== Rules ===",
            f"- Format: {SPEC}. Every field you use must be one a shipped tale already uses; `check` runs tale_check.",
            f"- Write the tale to docs/tale-drafts/{slug}/{slug}.json. Its title is the player's, in plain words.",
            "- Lore first: use only peoples, places, gods and words already in the game. A new name is new lore, and",
            "  Andy approves every new name before the tale ships (`check` lists them). Fewer is better.",
            "- No screen text that states lore outright: it comes out in what people say, sideways.",
            "- No long dashes. No version numbers. A line someone says is at most a few sentences.",
            "- The player's spoken line (i_say) never repeats the button's words (say).",
            "- At least two endings, one wait or a deadline, and a choice with weight: the cast remembers it.",
            "- One of the recurring cast? Use \"character\": \"<id>\" in the cast, {char:<id>} in text, and gate the",
            "  start with alive:<id> (and knows:<id> or done:<earlier tale>). A last tale may end with",
            "  \"joins\": {\"?fits:<id>\": \"<role>\", \"?\": \"\"}. Only a player's hand or an ending's \"kills\" ends them.",
            "- Then: `python3 tools/tale_draft.py check " + slug + "` until it says 0 problems, and open the PR with",
            "  only the draft folder in it. Quill's text pass and a cloud review follow; Andy approves lore.", ""]
    if brief.get("character"):
        path = CHARACTERS / f"{brief['character']}.json"
        out += [f"=== Character: {brief['character']} ===", path.read_text(encoding="utf-8")]
        if own:
            out += ["Their tales so far: " + ", ".join(f.stem for f in own), ""]
    if brief.get("after"):
        prior = load(TALES / f"{brief['after'].split(':')[0]}.json") or {}
        endings = prior.get("endings", {})
        out += [f"=== After: {brief['after']} ===", f"Its endings: {', '.join(endings)}"]
        want = brief["after"].split(":")[1] if ":" in brief["after"] else None
        for key, e in endings.items():
            if want is None or key == want:
                text = e.get("text") if isinstance(e, dict) else None
                out.append(f"- {key}: {json.dumps(text, ensure_ascii=False)[:400]}")
        out.append("")
    out += ["=== Examples to copy the shape of ==="]
    for f in picked:
        out += [f"--- {f.relative_to(ROOT)} ---", f.read_text(encoding="utf-8")]
    if GLOSSARY.exists():
        out += ["=== Glossary (Andy's words for things) ===", GLOSSARY.read_text(encoding="utf-8")[:6000]]
    print("\n".join(out))


# ---- check ----------------------------------------------------------------------------------------------------------

def texts(node):
    """Every string a player could read in a tale (keys and ids left out)."""
    if isinstance(node, str):
        yield node
    elif isinstance(node, list):
        for x in node:
            yield from texts(x)
    elif isinstance(node, dict):
        for k, v in node.items():
            if k in ("do", "who", "to", "then", "at", "from", "body", "job", "character", "as", "heritage", "item", "hand",
                     "chest", "head", "first", "marks", "mark", "needs", "against", "kind", "joins", "kills", "late",
                     "within", "wake", "op", "sound", "color", "title", "name"):
                continue
            yield from texts(v)


def known_words():
    words = set(COMMON)
    sources = list(tale_files()) + sorted(CHARACTERS.glob("*.json")) + sorted(LANG.glob("*.json"))
    for f in sources:
        try:
            words.update(re.findall(r"\b[A-Z][a-z]+(?:[-'][A-Z]?[a-z]+)*\b", f.read_text(encoding="utf-8")))
        except OSError:
            pass
    if GLOSSARY.exists():
        words.update(re.findall(r"\b[A-Z][a-z]+(?:[-'][A-Z]?[a-z]+)*\b", GLOSSARY.read_text(encoding="utf-8")))
    return words


def new_names(tale):
    known = known_words()
    found = []
    # (the cast's rolled names, every word of them)
    for c in tale.get("cast", {}).values():
        if isinstance(c, dict):
            for n in ([c["name"]] if isinstance(c.get("name"), str) else c.get("name", [])):
                for w in re.findall(r"\b[A-Z][a-z]+(?:[-'][A-Z]?[a-z]+)*\b", n):
                    if w not in known and w not in found:
                        found.append(w)
    for t in texts(tale):
        plain = re.sub(r"\{[^}]*\}", "", t)
        for sentence in re.split(r"(?<=[.!?])\s+", plain):
            for m in NAME.finditer(sentence):
                w = m.group(1)
                if m.start() > 0 and w not in known and w not in found:
                    found.append(w)
    return found


def cmd_check(slug):
    d = draft_dir(slug)
    path = d / f"{slug}.json"
    if not path.exists():
        die(f"no draft yet: write {path.relative_to(ROOT)}")
    problems = []
    run = subprocess.run([sys.executable, str(ROOT / "tools/tale_check.py"), str(path)], capture_output=True, text=True, cwd=ROOT)
    problems += [l for l in run.stdout.splitlines() if l and not l.startswith("tale_check:")]
    tale = load(path)
    names = []
    if tale is not None:
        if (TALES / f"{slug}.json").exists():
            problems.append(f"{slug}.json: a shipped tale already has this name")
        brief = read_brief(slug)
        if brief.get("start") and tale.get("start", {}).get("by") != brief["start"]:
            problems.append(f"{slug}.json: start.by is '{tale.get('start', {}).get('by')}', the brief asked for '{brief['start']}'")
        character = brief.get("character")
        if character and not any(isinstance(c, dict) and c.get("character") == character for c in tale.get("cast", {}).values()):
            problems.append(f"{slug}.json: the brief is about {character}, who isn't in the cast")
        for t in texts(tale):
            if len(t) > LONGEST_LINE:
                problems.append(f"{slug}.json: a line of {len(t)} letters (keep each at most {LONGEST_LINE}; split it): {t[:60]}...")
        names = new_names(tale)
    status = read_status(slug)
    status["checked"] = "yes" if not problems else "no"
    status["problems"] = str(len(problems))
    status["names"] = ", ".join(names)
    if names and status.get("lore") == "approved" and status.get("approved_names", "") != status["names"]:
        # (new names since Andy last looked: he looks again)
        status["lore"] = "waiting"
    if not names and status.get("lore") != "approved":
        status["lore"] = "none needed"
    write_status(slug, status)
    for p in problems:
        print(p)
    print(f"tale_draft: {slug}: {len(problems)} problems; new names for Andy: {status['names'] or 'none'}; lore {status['lore']}")
    return 1 if problems else 0


# ---- approve, ship, list, queue -------------------------------------------------------------------------------------

def cmd_approve(slug):
    status = read_status(slug)
    if status.get("checked") != "yes":
        die(f"run `tale_draft.py check {slug}` until it passes first")
    status["lore"] = "approved"
    status["approved_names"] = status.get("names", "")
    write_status(slug, status)
    print(f"{slug}: lore approved ({status['names'] or 'no new names'}). Add any new name to Lore.md with Andy's wording.")


def cmd_ship(slug):
    if cmd_check(slug) != 0:
        die("not shipped: fix the problems above")
    status = read_status(slug)
    if status.get("lore") not in ("approved", "none needed"):
        die(f"not shipped: Andy hasn't approved its new names ({status.get('names')}): `tale_draft.py approve {slug}` on his word")
    d = draft_dir(slug)
    tale = load(d / f"{slug}.json")
    (TALES / f"{slug}.json").write_text((d / f"{slug}.json").read_text(encoding="utf-8"), encoding="utf-8")
    brief = read_brief(slug)
    note = ROOT / "changes/kingdoms" / f"tale-{slug}.md".replace("_", "-")
    note.write_text(f"# New tale: {tale.get('title', slug)}\n\n{brief.get('trouble', '').rstrip('.')}.\n\nBuilt; not played.\n",
                    encoding="utf-8")
    for f in d.iterdir():
        f.unlink()
    d.rmdir()
    print(f"shipped {slug}: {(TALES / f'{slug}.json').relative_to(ROOT)} and {note.relative_to(ROOT)} (have Quill word the note)")


def cmd_list():
    if not DRAFTS.exists():
        print("no drafts")
        return
    for d in sorted(p for p in DRAFTS.iterdir() if p.is_dir()):
        s = read_status(d.name)
        drafted = (d / f"{d.name}.json").exists()
        print(f"{d.name}: {'drafted' if drafted else 'brief only'}, checked {s['checked']}, lore {s['lore']}"
              + (f" (new names: {s['names']})" if s.get("names") else ""))


def cmd_queue(slug, argv):
    brief = (draft_dir(slug) / "brief.md").read_text(encoding="utf-8")
    who = next((a for a in argv if a.startswith("for=")), "for=hermes-a")
    body = brief + f"\nSteps: `python3 tools/tale_draft.py pack {slug}`, write the draft, `check` until clean, PR with only the draft folder.\n"
    run = subprocess.run([sys.executable, str(ROOT / "tools/vault_sync.py"), "--new", f"tale-{slug}", who, "from=tale_draft"],
                         input=body, text=True, cwd=ROOT)
    sys.exit(run.returncode)


def main(argv):
    if not argv or argv[0] in ("-h", "--help"):
        print(__doc__)
        return 0
    cmd, rest = argv[0], argv[1:]
    if cmd == "list":
        cmd_list()
        return 0
    if not rest:
        die(f"{cmd} needs a slug")
    slug = rest[0]
    if cmd == "brief":
        cmd_brief(slug, rest[1:])
    elif cmd == "pack":
        cmd_pack(slug)
    elif cmd == "check":
        return cmd_check(slug)
    elif cmd == "approve":
        cmd_approve(slug)
    elif cmd == "ship":
        cmd_ship(slug)
    elif cmd == "queue":
        cmd_queue(slug, rest[1:])
    else:
        die(f"unknown command '{cmd}' (brief, pack, check, approve, ship, list, queue)")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

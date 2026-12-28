"""Work that sits on a branch and isn't on master yet, so no session says "that isn't in Reason" while another one is
building it (Andy, 2026-12-28: "can we bring all branches up to date or stop out of sync changes some how?").

    python3 tools/branches.py                   # every branch with unmerged work: its PR or "no PR", how old, what it says
    python3 tools/branches.py --find gatekeeper # only those whose name, commits or files mention the word. Run it before you
                                                # say something isn't in Reason, and before you start on something
    python3 tools/branches.py --hook            # for .claude/settings.json: a few lines at session start, never fails
    python3 tools/branches.py --pr 4350         # for the PR checks: warnings only, never red. Which other branches change
                                                # the same files, and which of them master changed since the PR left it

How it tells, with one `git ls-remote` and a few `gh api` calls (REST; it works in a shallow clone too):
- PRs are squash merged, so a finished branch still looks "ahead" of master. But GitHub keeps every PR's last commit as
  refs/pull/<number>/head: a branch whose tip is one of those has had its PR, and is only listed while that PR is open.
- A branch whose tip is in no PR holds work nobody else can see. Those come first in the list.
- Left out: SPECIAL branches, scratch ones (SCRATCH in the name), and old leftovers looked through before, in
  tools/branches_parked.txt (a parked branch is back on the list as soon as someone pushes to it; --find looks there too).
"""
import functools
import json
import os
import re
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone

REPO = "Kinslauer/Jaymo-s-Powerpack"
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PARKED = os.path.join(ROOT, "tools", "branches_parked.txt")
SPECIAL = {"master", "vault-live", "deck", "tester-pack", "tester-pack-next", "vanilla-plus"}  # not meant for master
SCRATCH = re.compile(r"probe|scratch", re.I)
HOOK_LINES = 8     # a session start shows at most this many branches
SHOWN_FILES = 6    # and a warning names at most this many files
SHARED_BY_ALL = ("changes/", "docs/codemap/")  # every PR writes here, so two branches doing so says nothing


def run(*args, timeout=60):
    out = subprocess.run(args, cwd=ROOT, capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=timeout)
    if out.returncode != 0:
        raise RuntimeError(f"{' '.join(args[:4])} failed: {(out.stderr or out.stdout).strip()[:300]}")
    return out.stdout


def gh(path):
    return json.loads(run("gh", "api", f"repos/{REPO}/{path}"))


def parked():
    """Branch -> (tip when it was looked through, what it holds)."""
    found = {}
    if os.path.exists(PARKED):
        with open(PARKED, encoding="utf-8") as fh:
            for line in fh:
                if line.strip() and not line.startswith("#"):
                    name, sha, words = (line.rstrip("\n").split(" ", 2) + ["", ""])[:3]
                    found[name] = (sha, words)
    return found


@functools.cache
def remote_heads():
    """(branch -> tip, the tips that are some PR's last commit)."""
    heads, in_pr = {}, set()
    for line in run("git", "ls-remote", "origin", "refs/heads/*", "refs/pull/*/head").splitlines():
        sha, ref = line.split("\t")
        if ref.startswith("refs/heads/"):
            heads[ref[len("refs/heads/"):]] = sha
        else:
            in_pr.add(sha)
    return heads, in_pr


def look(name, sha, pr):
    """What a branch holds that master doesn't, or None when it holds nothing."""
    try:
        diff = gh(f"compare/master...{sha}")
    except RuntimeError as e:
        if "No common ancestor" in str(e) or "404" in str(e):  # a branch with a history of its own: nothing to merge
            return None
        raise
    if not diff["ahead_by"] or not diff.get("files"):
        return None
    commits = [c for c in diff["commits"] if len(c["parents"]) < 2] or diff["commits"]
    last = commits[-1]["commit"]
    return {
        "name": name, "sha": sha, "pr": pr, "ahead": diff["ahead_by"], "behind": diff["behind_by"],
        "when": datetime.fromisoformat(diff["commits"][-1]["commit"]["committer"]["date"].replace("Z", "+00:00")),
        "author": last["author"]["name"], "subject": last["message"].splitlines()[0],
        "text": "\n".join(c["commit"]["message"] for c in commits),
        "files": {f["filename"] for f in diff["files"]},  # GitHub names 300 at most
    }


def unmerged(skip=()):
    """Every branch with work that isn't on master, the ones without a PR first, then the newest first."""
    heads, in_pr = remote_heads()
    prs = {p["head"]["ref"]: p for p in gh("pulls?state=open&per_page=100")
           if ((p["head"]["repo"] or {}).get("full_name") or "").lower() == REPO.lower()}  # not a fork's branch of the same name
    known = parked()
    wanted = []
    for name, sha in heads.items():
        if name in SPECIAL or name in skip:
            continue
        if name in prs:
            wanted.append((name, sha, prs[name]))
        elif sha not in in_pr and sha != heads["master"] and not SCRATCH.search(name) \
                and not (name in known and sha.startswith(known[name][0])):
            wanted.append((name, sha, None))
    with ThreadPoolExecutor(8) as pool:
        found = [b for b in pool.map(lambda w: look(*w), wanted) if b]
    return sorted(found, key=lambda b: (b["pr"] is not None, -b["when"].timestamp()))


def age(when):
    hours = (datetime.now(timezone.utc) - when).total_seconds() / 3600
    if hours < 1:
        return "under an hour ago"
    return f"{hours:.0f} h ago" if hours < 48 else f"{hours / 24:.0f} days ago"


def pr_words(b):
    return "**no PR**" if b["pr"] is None else f"#{b['pr']['number']}{' (draft)' if b['pr'].get('draft') else ''}"


def line(b):
    commits = f"{b['ahead']} commit{'s' if b['ahead'] != 1 else ''}"
    return f"- `{b['name']}`, {pr_words(b)}, {commits}, last {age(b['when'])} by {b['author']}: {b['subject'][:140]}"


def some(files):
    files = sorted(files)
    more = f" and {len(files) - SHOWN_FILES} more" if len(files) > SHOWN_FILES else ""
    return ", ".join(files[:SHOWN_FILES]) + more


def mine():
    """The files this checkout changes, committed or not (empty when git can't tell, as in a shallow clone)."""
    out = subprocess.run(["git", "diff", "--name-only", "--merge-base", "origin/master"], cwd=ROOT, capture_output=True, text=True)
    return {f for f in out.stdout.splitlines() if not f.startswith(SHARED_BY_ALL)} if out.returncode == 0 else set()


def here():
    return run("git", "branch", "--show-current").strip()


def find(word):
    low = word.lower()
    hits = 0
    for b in unmerged():
        files = [f for f in b["files"] if low in f.lower()]
        if low in b["name"].lower() or low in b["text"].lower() or files:
            hits += 1
            print(line(b) + (f"\n  files: {some(files)}" if files else ""))
    heads, _ = remote_heads()
    for name, (sha, words) in parked().items():
        if heads.get(name, "").startswith(sha) and (low in name.lower() or low in words.lower()):
            hits += 1
            print(f"- `{name}`, an old leftover: {words}")
    if not hits:
        print(f"No unmerged branch mentions \"{word}\".")


def show():
    own, files = here(), mine()
    found = unmerged()
    print(f"{len(found)} branches with work that isn't on master:" if found else "Every branch's work is on master.")
    for b in found:
        both = (b["files"] & files) if b["name"] != own else ()
        print(line(b) + (f"\n  also changes your files: {some(both)}" if both else ""))
    if parked():
        print(f"{len(parked())} old leftovers are in tools/branches_parked.txt.")


def hook():
    found = unmerged(skip=(here(),))
    if not found:
        return
    print("Unmerged work on other branches (all: `python3 tools/branches.py`; search it with `--find <word>` before you say "
          "something isn't in Reason, or start on it):")
    print("\n".join(line(b) for b in found[:HOOK_LINES]))
    if len(found) > HOOK_LINES:
        print(f"- and {len(found) - HOOK_LINES} more")


def warn(title, text):
    print(f"::warning title={title}::{text}")


def pr_check(number):
    """Warnings on a PR's checks page. Nothing here fails the check: Andy decides what to merge first."""
    pr = gh(f"pulls/{number}")
    sha, branch = pr["head"]["sha"], pr["head"]["ref"]
    base = run("git", "merge-base", "origin/master", sha).strip()
    changed = lambda a, b: {f for f in run("git", "diff", "--name-only", a, b).splitlines() if not f.startswith(SHARED_BY_ALL)}
    files = changed(base, sha)
    moved = files & changed(base, "origin/master")
    if moved:
        warn("Behind master", f"Master has changed {len(moved)} of this PR's files since the branch last took master in: "
             f"{some(moved)}. Merge master into the branch and let the checks run again before merging.")
    for b in unmerged(skip=(branch,)):
        both = files & b["files"]
        if both:
            where = f"PR #{b['pr']['number']}" if b["pr"] else "no PR"
            warn("Same files on another branch", f"{b['name']} ({where}, last push {age(b['when'])}) also changes "
                 f"{some(both)}. Whichever merges second has to take the other in first.")
    print(f"Looked at {len(files)} files.")


def main():
    sys.stdout.reconfigure(encoding="utf-8")
    args = sys.argv[1:]
    if "--hook" in args:
        hook()
    elif "--pr" in args:
        pr_check(int(args[args.index("--pr") + 1]))
    elif "--find" in args:
        find(args[args.index("--find") + 1])
    else:
        show()


if __name__ == "__main__":
    try:
        main()
    except Exception as e:  # a session start or a PR's checks must never stop on this (offline, gh logged out...)
        if "--pr" in sys.argv:
            print(f"Couldn't compare the branches: {e}")
        elif "--hook" not in sys.argv:
            raise

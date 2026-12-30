#!/usr/bin/env python3
"""Checks the story scenes Kingdoms plays (data/jaymoskingdoms/story_scenes/*.json): that every way through one leads
somewhere, and that an acted one (a cutscene, docs/Cutscenes.md) only names marks, roles, poses and shots there are.
A slip here would otherwise show only when a player reaches it.

tools/tale_check.py runs it on every scene, and tools/pr_checks.py runs that. On its own:
    python3 tools/story_scene_check.py [files...]
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
JAVA = ROOT / "kingdoms/src/main/java/com/jaymoskingdoms"
LANG = ROOT / "kingdoms/src/main/resources/assets/jaymoskingdoms/lang/parts"
SCENES = ROOT / "kingdoms/src/main/resources/data/jaymoskingdoms/story_scenes"

SCENE_FIELDS = {"speaker", "color", "start", "nodes", "cast", "marks"}
NODE_FIELDS = {"shot", "say", "replies", "ask", "rite", "next", "outcome", "end", "play", "by", "names", "both", "torn", "result"}
TALK_SHOTS = {"wide", "shoulder", "face", "orbit", "low", "high"}
CAST_FIELDS = {"at", "name", "type", "female", "child", "head", "holds", "maybe"}
MARK_FIELDS = {"ahead", "side", "up", "face"}
# (SceneCamera.java)
SHOTS = {"two", "over", "close", "wide", "low", "high", "track", "back", "still", "eyes", "path"}
# (Staging.lay) every cue, and what it takes besides "do" and when it begins
CUES = {
    "pause": {"ticks"}, "walk": {"who", "to", "near", "pace", "ticks", "face"}, "leave": {"who", "to", "pace", "ticks", "face"},
    "put": {"who", "to"}, "face": {"who", "at", "ticks"}, "say": {"who", "line", "names", "ticks", "gesture", "still"},
    "act": {"who", "pose", "ticks"}, "rest": {"who"}, "strike": {"who", "at", "guarded", "misses"}, "hold": {"who", "item"},
    "sound": {"sound", "at", "volume", "pitch"}, "particles": {"kind", "at", "count", "up"}, "dark": {"ticks", "through"},
    "shot": {"kind", "on", "with", "from", "up", "out", "glide", "ticks", "through", "up_to", "time"},
    "shake": {"strength", "ticks"}, "outcome": {"run"},
}
WHEN = {"do", "wait", "together", "after_all", "at_tick"}
PLAYERS = {"you", "ally"}


def names(java, enum):
    """The lower-case names of an enum."""
    src = (JAVA / java).read_text(encoding="utf-8")
    body = re.search(r"enum\s+" + enum + r"\s*\{(.*?);", src, re.S).group(1)
    body = re.sub(r"/\*.*?\*/|//[^\n]*", "", body, flags=re.S)
    return {m.lower() for m in re.findall(r"\b([A-Z][A-Z_]+)\s*\(", body)}


_cache = {}


def poses():
    if "poses" not in _cache:
        _cache["emotes"] = names("Chats.java", "Emote")
        _cache["poses"] = names("SceneActs.java", "Act") | _cache["emotes"]
    return _cache["poses"]


def lines():
    if "lines" not in _cache:
        all_lines = {}
        for f in LANG.glob("*.json"):
            all_lines.update(json.loads(f.read_text(encoding="utf-8")))
        _cache["lines"] = all_lines
    return _cache["lines"]


def load(folder, scene):
    f = Path(folder) / f"{scene}.json"
    try:
        return json.loads(f.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return None


def results(folder, scene):
    """How a scene can come out: every node's "result"."""
    s = load(folder, scene) or {}
    return {n["result"] for n in s.get("nodes", {}).values() if n.get("result")}


def roles(folder, scene):
    """The scene's roles a tale can fill, or None if there's no such scene."""
    s = load(folder, scene)
    return None if s is None else set(s.get("cast", {})) - PLAYERS


def check(path):
    errors = []

    def err(where, what):
        errors.append(f"story_scenes/{path.name}: {where}: {what}")

    try:
        scene = json.loads(path.read_text(encoding="utf-8"))
    except (ValueError, OSError) as e:
        err("file", f"not valid JSON: {e}")
        return errors

    def line(where, key):
        if key and key not in lines():
            err(where, f"no line for '{key}'")
        elif key and any(bad in lines()[key] for bad in ("\u2014", "\u2013")):
            err(where, f"'{key}': no long dashes in text")

    unknown = set(scene) - SCENE_FIELDS
    if unknown:
        err("scene", f"unknown fields {sorted(unknown)}")
    nodes, cast, marks = scene.get("nodes", {}), scene.get("cast", {}), scene.get("marks", {})
    if scene.get("start") not in nodes:
        err("start", f"'{scene.get('start')}' is not one of its nodes")
    line("speaker", scene.get("speaker", ""))
    on = set(cast) | PLAYERS
    acted = bool(cast) or any("play" in n for n in nodes.values())
    for role, part in cast.items():
        if set(part) - CAST_FIELDS:
            err(f"cast.{role}", f"unknown fields {sorted(set(part) - CAST_FIELDS)}")
        if part.get("at") and part["at"] not in marks:
            err(f"cast.{role}", f"no mark '{part['at']}'")
        line(f"cast.{role}.name", part.get("name", ""))
    for mark, m in marks.items():
        if set(m) - MARK_FIELDS:
            err(f"marks.{mark}", f"unknown fields {sorted(set(m) - MARK_FIELDS)}")
        if mark in on:
            err(f"marks.{mark}", "a role goes by that name too")
        if abs(m.get("ahead", 0)) > 40 or abs(m.get("side", 0)) > 40:
            err(f"marks.{mark}", "further than 40 blocks from the middle of the stage")

    def goes(where, to, may_end=False):
        if to not in nodes and not (may_end and not to):
            err(where, f"leads to '{to}', which is not one of its nodes")
        return [to] if to in nodes else []

    graph = {}
    for nid, n in nodes.items():
        where = f"nodes.{nid}"
        if set(n) - NODE_FIELDS:
            err(where, f"unknown fields {sorted(set(n) - NODE_FIELDS)}")
        if n.get("shot", "shoulder") not in TALK_SHOTS:
            err(where, f"shot must be one of {sorted(TALK_SHOTS)} (an acted piece's own shots go in its cues)")
        line(where + ".say", n.get("say", ""))
        out = []
        for i, r in enumerate(n.get("replies", [])):
            line(f"{where}.replies[{i}]", r.get("text", ""))
            out += goes(f"{where}.replies[{i}]", r.get("to", ""))
        if "ask" in n:
            line(where + ".ask", n["ask"].get("question", ""))
            out += goes(where + ".ask.yes", n["ask"].get("yes", "")) + goes(where + ".ask.no", n["ask"].get("no", ""))
        if "rite" in n:
            for w in n["rite"].get("words", []):
                line(where + ".rite", w)
            out += goes(where + ".rite.to", n["rite"].get("to", "")) + goes(where + ".rite.fail", n["rite"].get("fail", ""))
        if n.get("next"):
            out += goes(where + ".next", n["next"])
        if n.get("torn"):
            out += goes(where + ".torn", n["torn"])
        if "torn" in n and not n.get("both"):
            err(where, "'torn' is where two who don't agree go: it needs 'both'")
        if n.get("both") and not (n.get("replies") or "ask" in n):
            err(where, "'both' is for a choice")
        if not out and not n.get("end"):
            err(where, "leads nowhere, and isn't an 'end'")
        if out and n.get("end"):
            err(where, "is an 'end', and leads on too")
        if not acted and set(n) & {"play", "by", "names", "both", "torn", "result"}:
            err(where, "only an acted scene has those")
        for role in [n["by"]] if n.get("by") else []:
            if role not in on:
                err(where + ".by", f"no role '{role}'")
        for role in n.get("names", []):
            if role not in on:
                err(where + ".names", f"no role '{role}'")
        if n.get("say") and len(lines().get(n["say"], "")) > 420:
            err(where + ".say", "over 420 letters")
        shots = 0
        for i, cue in enumerate(n.get("play", [])):
            at = f"{where}.play[{i}]"
            do = cue.get("do")
            if do not in CUES:
                err(at, f"no cue '{do}'")
                continue
            if set(cue) - CUES[do] - WHEN:
                err(at, f"unknown fields {sorted(set(cue) - CUES[do] - WHEN)} for '{do}'")
            if "who" in cue and cue["who"] not in on:
                err(at, f"no role '{cue['who']}'")
            for field in ("to", "at", "face", "on", "with", "from"):
                if field in cue and field in CUES[do]:
                    known = on if field in ("on", "with") else set(marks) if field == "from" else on | set(marks)
                    if do in ("face", "walk", "leave") and field in ("at", "face"):
                        known = known | {"ahead", "away"}
                    if do == "strike":
                        known = on
                    if cue[field] not in known:
                        err(at, f"'{field}': no such {'role' if known is on else 'mark or role'} '{cue[field]}'")
            if do in ("walk", "leave", "put") and "to" not in cue:
                err(at, f"a '{do}' needs 'to'")
            if do == "walk" and cue.get("pace", "walk") not in ("walk", "run", "creep"):
                err(at, "pace is walk, run or creep")
            if do == "act" and cue.get("pose") not in poses():
                err(at, f"no pose '{cue.get('pose')}'")
            if do == "say":
                line(at, cue.get("line", ""))
                if "line" not in cue:
                    err(at, "a 'say' needs its 'line'")
                if len(lines().get(cue.get("line", ""), "")) > 200:
                    err(at, "a line said in a piece goes by on its own: 200 letters at most")
                if "gesture" in cue and cue["gesture"] not in poses() & _cache["emotes"]:
                    err(at, f"no gesture '{cue['gesture']}'")
            if do == "shot":
                shots += 1
                if cue.get("kind", "path" if "through" in cue else "still" if "from" in cue else "two") not in SHOTS:
                    err(at, f"kind must be one of {sorted(SHOTS)}")
                if cue.get("kind") == "still" and "from" not in cue:
                    err(at, "a still shot needs 'from', a mark")
                through = cue.get("through", [])
                if (cue.get("kind") == "path" or "through" in cue) and (not isinstance(through, list) or len(through) < 2):
                    err(at, "a path shot needs 'through', two marks or more")
                elif "through" in cue and cue.get("kind", "path") != "path":
                    err(at, "'through' is for a path shot")
                for mark in through if isinstance(through, list) else []:
                    if mark not in marks:
                        err(at, f"'through': no such mark '{mark}'")
                if "time" in cue and not (isinstance(cue["time"], int) and cue["time"] > 0):
                    err(at, "'time' is how many ticks the path takes, over 0")
            if do == "shake" and not 0 < cue.get("strength", 0.6) <= 2:
                err(at, "a shake's strength is over 0, 2 at most")
        if n.get("play") and not shots:
            err(where, "a piece with no 'shot' in it")
        graph[nid] = out
    seen, todo = set(), [scene.get("start")]
    while todo:
        nid = todo.pop()
        if nid in graph and nid not in seen:
            seen.add(nid)
            todo += graph[nid]
    for nid in nodes:
        if nid not in seen:
            err(f"nodes.{nid}", "can never be reached")
    return errors


def main(argv):
    files = [Path(a) for a in argv] or sorted(SCENES.glob("*.json"))
    errors = [e for f in files for e in check(f)]
    for e in errors:
        print(e)
    print(f"story_scene_check: {len(files)} files, {len(errors)} problems")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

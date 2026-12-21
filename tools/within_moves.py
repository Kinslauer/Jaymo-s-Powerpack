"""Writes the Within's move data: every melee move and power ability Andy rated on the Within move page (2026-12-14),
with its speed, the footing it ends in, its properties and its on-hit effects, one file per group under
src/main/resources/data/jaymospowers/within_moves/ (read by combat/moves/MoveData).

    python3 -I tools/within_moves.py <final-moves.json> <moves-melee.json> <abilities.json>

- final-moves.json is the page's saved settings: per move s (quick/medium/heavy), f (footing after: same, switch, turn,
  both), e (properties and on-hit effects) and, for abilities, l (where it may go in a string).
- moves-melee.json and abilities.json are the survey the page was built from: each move's id in the code (a Better
  Combat animation, a Boxing punch, a katana clip...), its source file, and the effects its own code already has.

A move's "own" list is the on-hit effects its own code already does (read from the survey's notes by the words below),
so MoveEffects doesn't do them a second time. A Better Combat group also gets "animations", its weapon's attack list in
order, which is how the game knows a held weapon is that group's (MoveData#betterCombat).
"""
import json
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import move_targets  # noqa: E402

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
OUT = os.path.join(ROOT, "src", "main", "resources", "data", "jaymospowers", "within_moves")

PROPS = ["armoured", "stopping", "double", "ducking", "hopping", "sidestep"]
HITS = ["stagger", "daze", "posture", "launch", "floor", "guard", "spoil", "drive", "trip", "disarm", "bleed", "limb",
        "dent", "wind", "opening", "hook", "chip", "execute"]

# the survey's words for an effect a move's own code already does, and the effect they are
OWN_WORDS = [
    (r"daze|blur", "daze"),
    (r"disarm|knock the weapon loose|drop what they hold", "disarm"),
    (r"bleed|wound", "bleed"),
    (r"knockback|knock back|knock 0|shove back|push|throw back|thrown back|thrown aside|fling|turns the head aside", "drive"),
    (r"pop up|launch|lift|throws .*up|juggle", "launch"),
    (r"trip|sweep", "trip"),
    (r"pull", "hook"),
    (r"wind|half-feathers|winded", "wind"),
    (r"guard break|guard / shield knocked|knocks a raised|shield disabled|opens? (their )?guard", "guard"),
    (r"knockdown|knock flat|knocked onto|onto back|to knees|spike down|drive down|slam", "floor"),
    (r"stagger", "stagger"),
    (r"helmet|armour wear", "dent"),
    (r"interrupt|knocks a started blow", "spoil"),
    (r"break a leg|limb lost|lock a limb", "limb"),
    (r"poise", "posture"),
    (r"off balance", "opening"),
]

# words of Andy's notes that name other games are put in our own words
# Notes in the survey that compare a move to another game's character are written in our own words
# (matched by their start, so the other name is kept out of the pack).
NOTE_WORDS = {"attacks twice like ": "Attacks twice when fully charged, or every time when enraged."}


def own(effects, hits):
    found = []
    for text in effects:
        for pattern, hit in OWN_WORDS:
            if re.search(pattern, text, re.IGNORECASE) and hit in hits and hit not in found:
                found.append(hit)
    return found


def main(final_path, melee_path, abilities_path):
    final = json.load(open(final_path, encoding="utf-8"))
    melee = {g["id"]: g for g in json.load(open(melee_path, encoding="utf-8"))["groups"]}
    powers = {p["id"].replace(":", "_"): p for p in json.load(open(abilities_path, encoding="utf-8"))["powers"]}
    os.makedirs(OUT, exist_ok=True)
    # each move's target (tools/move_targets.py) is ours, not the survey's: kept by group and name
    targets = {}
    for name in os.listdir(OUT):
        if name.endswith(".json"):
            with open(os.path.join(OUT, name), encoding="utf-8") as f:
                for m in json.load(f).get("moves", []):
                    if m.get("target"):
                        targets[(name[:-5], m["name"])] = m["target"]
            os.remove(os.path.join(OUT, name))
    written = 0
    for group in final["groups"]:
        gid = group["id"]
        ability = group["kind"] == "ability"
        source = powers.get(gid[3:]) if ability else melee.get(gid)
        surveyed = (source["abilities"] if ability else source["moves"]) if source else []
        out = {"title": group["t"], "kind": group["kind"]}
        if group.get("c"):
            out["about"] = group["c"]
        if ability and source:
            out["power"] = source["id"]
        if gid.startswith("bc_") and source:
            out["animations"] = [m["id"].split("#")[0] for m in surveyed]
        moves = []
        for i, row in enumerate(group["rows"]):
            seen = surveyed[i] if i < len(surveyed) else None
            effects = row.get("e", [])
            move = {"name": row["n"], "speed": row["s"], "footing": row["f"],
                    "props": [e for e in effects if e in PROPS], "hits": [e for e in effects if e in HITS]}
            unknown = [e for e in effects if e not in PROPS and e not in HITS]
            if unknown:
                raise SystemExit(f"{row['key']}: unknown effect {unknown}")
            if seen:
                move["id"] = seen["id"]
                if seen.get("source"):
                    move["source"] = seen["source"]
                mine = own(seen.get("existing_effects", []), move["hits"])
                if mine:
                    move["own"] = mine
            if row.get("l"):
                move["place"] = row["l"]
            if row.get("note"):
                move["note"] = next((ours for start, ours in NOTE_WORDS.items() if row["note"].lower().startswith(start)), row["note"])
            if not ability:
                move["target"] = targets.get((gid, move["name"])) or move_targets.target(move)
            moves.append(move)
        out["moves"] = moves
        with open(os.path.join(OUT, gid + ".json"), "w", encoding="utf-8", newline="\n") as f:
            json.dump(out, f, indent=1, ensure_ascii=False)
            f.write("\n")
        written += 1
    print(f"wrote {written} groups to {os.path.relpath(OUT, ROOT)}")


if __name__ == "__main__":
    if len(sys.argv) != 4:
        raise SystemExit(__doc__)
    main(*sys.argv[1:])

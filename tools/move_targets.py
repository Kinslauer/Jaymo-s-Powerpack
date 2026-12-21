"""Sets where on the body each melee move of the Within's move data lands: its "target" (head, body, arms or legs), read
by combat/moves/MoveData (Move#target) and core/LockOnRegions#moveRegion.

Andy (2026-12-20): "i want to remove scroll targeting of limbs, and replace it with each move having a target in it's
properties. so your string could go body body head, or leg sweep head arm swipe wrist cut, or whatever variation".

    python3 -I tools/move_targets.py            # fill in moves with no target yet
    python3 -I tools/move_targets.py --all      # set every melee move's target again from the rules

A target already in a file is kept (unless --all), so a hand-set one survives. Abilities (ab_*) are left alone. The rules
read the move's name and id, first rule that matches wins; anything none of them name lands on the body.
"""
import glob
import json
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
MOVES = os.path.join(ROOT, "src", "main", "resources", "data", "jaymospowers", "within_moves")

# (pattern over "name | id", lower case; target), in order
RULES = [
    # said outright
    (r"to the body|body cut|\bbody\b|_do\b|kaeshi|ribs|shovel|cross slash|cross cut", "body"),
    (r"to the head|head cut|\bmen\b|_men\b", "head"),
    # the hands and arms
    (r"wrist|kote|disarm|arm swipe|hand check|beat the blade|krumphau|beard hook|off-hand cut|shield hook|tangle", "arms"),
    # the legs
    (r"\bleg\b|leg sweep|leg reap|kneecap|\breap|trip|mower|ground stomp|schielhau|\blow\b", "legs"),
    # the head
    (r"overhead|overhand|slam|chop|crown|uppercut|hammer fist|elbow|backfist|superman|splitting|headsman|bell ringer|"
     r"neck hook|falling fist|vertical|downward|high guard|mordhau|zwerchhau|hanging|dragon fist|cleave|axe kick|"
     r"roundhouse|hook kick|tornado kick|crescent kick|flying knee|butt-stroke|pommel strike|rake down|\bhook\b|\bjab\b|"
     r"\bcross\b|straight|lead_hook|rear_hook|check_hook|men", "head"),
]


def target(move):
    text = (move.get("name", "") + " | " + move.get("id", "")).lower()
    for pattern, part in RULES:
        if re.search(pattern, text):
            return part
    return "body"


def main():
    redo = "--all" in sys.argv[1:]
    changed = 0
    for path in sorted(glob.glob(os.path.join(MOVES, "*.json"))):
        if os.path.basename(path).startswith("ab_"):
            continue
        with open(path, encoding="utf-8") as f:
            group = json.load(f)
        if group.get("kind", "melee") != "melee":
            continue
        touched = False
        for move in group["moves"]:
            if move.get("target") and not redo:
                continue
            part = target(move)
            if move.get("target") != part:
                move["target"] = part
                touched = True
                changed += 1
        if touched:
            with open(path, "w", encoding="utf-8", newline="\n") as f:
                json.dump(group, f, indent=1, ensure_ascii=False)
                f.write("\n")
    print(f"{changed} moves given a target")


if __name__ == "__main__":
    main()

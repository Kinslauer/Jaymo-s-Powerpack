"""Writes the far worlds' own days (docs/Solar-Day-Plan.md, step 1): the game's day timeline (data/minecraft/timeline/day.json
from the 26.3 jar) stretched over each far world's day length, plus the tags and clocks that go with them.

  timeline/<world>_day.json      the day's tracks with every keyframe and time marker scaled to the world's day
  tags/timeline/in_<world>.json  what the world's dimension type runs: the game's universal timelines, its own day,
                                 the moon's phases and early game (as #minecraft:in_overworld, with the day swapped)
  world_clock/<world>.json       the world's own clock, so sleeping there wakes at its own morning

The Pale Moon stays on home's clock (it keeps one face to home: its day is the moon's eight phases, 192,000 ticks, and it
must stay in step with them), so its timeline has no time markers: markers are kept per clock, and home's own would be
overwritten. Its noon falls on home's full-moon midnight (clock 18,000): every keyframe is moved by MOON_SHIFT. These
numbers must match com.jaymospowers.core.Solar (DAYS, MOON_SHIFT).

Run: python3 tools/gen_far_days.py [path to the 26.3 minecraft jar]  (found in the Gradle caches when left out)
"""
import glob, json, os, sys, zipfile

HOME = 24000
# world (dimension path) -> (day length in ticks, own clock?)
WORLDS = {
    "moon": (192000, False),
    "verdant_world": (110400, True),
    "giant_ring": (52800, True),
    "rustfall": (7200, True),
    "glacia": (8160, True),
    "solmere": (36000, True),
}
# the Pale Moon's noon (tick 48,000 of its stretched day) moved to home's full-moon midnight (18,000)
MOON_SHIFT = 18000 - 6000 * 192000 // HOME

ROOT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "data", "jaymospowers")


def vanilla_day(jar):
    if jar is None:
        found = glob.glob(os.path.expanduser("~/.gradle/caches/fabric-loom/minecraftMaven/net/minecraft/minecraft-common-deobf/26.3/*.jar"))
        found += glob.glob(os.path.join(os.path.dirname(__file__), "..", ".gradle", "loom-cache", "**", "minecraft-common*26.3.jar"), recursive=True)
        if not found:
            sys.exit("no 26.3 jar found: run ./gradlew genSources, or pass the jar's path")
        jar = found[0]
    with zipfile.ZipFile(jar) as z:
        return json.loads(z.read("data/minecraft/timeline/day.json"))


def stretched(day, length, own_clock, shift, clock):
    out = {"clock": clock, "period_ticks": length}
    if own_clock:
        out["time_markers"] = {}
        for key, marker in day.get("time_markers", {}).items():
            if isinstance(marker, dict):
                out["time_markers"][key] = dict(marker, ticks=scale(marker["ticks"], length, shift))
            else:
                out["time_markers"][key] = scale(marker, length, shift)
    out["tracks"] = {}
    for name, track in day["tracks"].items():
        track = dict(track)
        frames = [dict(k, ticks=scale(k["ticks"], length, shift)) for k in track["keyframes"]]
        # a stable sort keeps two keyframes on one tick (the sun's wrap from 360 to 0) in their order
        track["keyframes"] = sorted(frames, key=lambda k: k["ticks"]) if shift else frames
        out["tracks"][name] = track
    return out


def scale(ticks, length, shift):
    return (round(ticks * length / HOME) + shift) % length


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", newline="\n") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def main():
    day = vanilla_day(sys.argv[1] if len(sys.argv) > 1 else None)
    for world, (length, own_clock) in WORLDS.items():
        shift = MOON_SHIFT % length if world == "moon" else 0
        clock = "jaymospowers:" + world if own_clock else "minecraft:overworld"
        write(os.path.join(ROOT, "timeline", world + "_day.json"), stretched(day, length, own_clock, shift, clock))
        write(os.path.join(ROOT, "tags", "timeline", "in_" + world + ".json"),
              {"values": ["#minecraft:universal", "jaymospowers:" + world + "_day", "minecraft:moon", "minecraft:early_game"]})
        if own_clock:
            write(os.path.join(ROOT, "world_clock", world + ".json"), {})
        print(world, length, "own clock" if own_clock else "home's clock", "shift", shift)


if __name__ == "__main__":
    main()

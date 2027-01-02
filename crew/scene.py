"""What a scene is made of. A scene plays one thing a player would do, films it, and says what it saw:

    from scene import *

    @scene("fallen-icon-weapons", prs=[], needs="Fallen Icon: one weapon in hand in each form")
    def icon(c):
        c.stage()                                  # a lit stone floor of its own, empty, daylight
        c.op("summon jaymoskingdoms:fallen_icon ~ ~ ~6")
        c.film("first form", 6)                    # a clip, watched by a person or an AI afterwards
        c.check("he is there", c.near("fallen_icon"))

check() is for what a computer can tell (something is there, a number moved, a screen opened). How it looks is judged from
the film. Commands run as the server, "~" meaning where the player stands.

Once the floor is laid the game runs in slow motion (Clock), so that a computer without a graphics card still draws every
blow, and films are played back at true speed. All times in a scene are the game's: time.sleep(1) is 20 ticks, however long
they take. What goes by the computer's own clock instead of ticks looks too quick in a film.
"""
import functools
import inspect
import json
import os
import re
import sys
import time as real
import traceback

import crew

SCENES, HELD = {}, set()


class Clock:
    """The game's own time, in seconds: what scenes get as `time`."""
    PACE = int(os.environ.get("CREW_PACE", "5"))     # ticks a second while a scene plays; 20 is true speed
    slow, was, at = 1.0, 0.0, real.time()

    def rate(self, ticks):
        self.was, self.at, self.slow = self.time(), real.time(), 20 / ticks
        crew.op(f"tick rate {ticks}")

    def time(self):
        return self.was + (real.time() - self.at) / self.slow

    def sleep(self, seconds):
        real.sleep(max(0, seconds) * self.slow)


time = Clock()


def scene(name, prs=(), needs="", fixed=False):
    """fixed: this branch mends it, so it is played in the pack as it is too, and the two are seen side by side."""
    def keep(f):
        SCENES[name] = dict(name=name, prs=[int(p) for p in prs], needs=needs, fixed=fixed, run=f, file=os.path.basename(inspect.unwrap(f).__code__.co_filename))
        return f
    return keep


def in_survival(play):
    """Under @scene, for one played in survival: back in creative at the end, however it ended."""
    @functools.wraps(play)
    def to_the_end(c):
        try:
            play(c)
        finally:
            c.op("gamemode creative @s")
    return to_the_end


class Cast:
    """The AI player in one scene."""
    spot = 0

    def __init__(self, name):
        self.scene, self.me, self.checks, self.clips, self.notes = name, os.environ.get("CREW_NAME", "Crew1"), [], [], []

    # ---- world
    def op(self, command):
        """A command as the server, standing where the player stands. Gives back what it answered."""
        out = crew.op(f"execute as {self.me} at @s run {command}")
        if re.search(r"Unknown or incomplete|Incorrect argument|Expected|<--\[HERE\]", out):
            self.note(f"command refused: {command} -> {out.strip()[:200]}")
        return out.strip()

    def stage(self, size=24, at=None, time_of_day="noon", again=False):
        """A flat stone floor high over the land with nothing else near, the player standing in the middle looking along +z."""
        time.rate(20)
        Cast.spot += 1
        # (over the land round spawn, made already: new land takes minutes)
        n = Cast.spot % 16
        x, y, z = at or (-120 + 80 * (n % 4), 200, -120 + 80 * (n // 4))
        self.centre = (x, y, z)
        crew.op(f"gamemode creative {self.me}")
        # (a cell or a chain from an earlier one pulls him back from wherever he's put)
        self.op("crewforget jaymoskingdoms:jailed jaymoskingdoms:captive jaymoskingdoms:captive_tether jaymoskingdoms:captive_outing jaymoskingdoms:story_shackle")
        # (a player left starving by an earlier scene has no strength, no sprint and one air hop, and faints: its clicks do nothing)
        crew.op(f"effect give {self.me} minecraft:saturation 2 20 true"); crew.op(f"wounds heal {self.me}")
        crew.op(f"execute in minecraft:overworld run kill @e[type=!minecraft:player,x={x - 40},y={y - 20},z={z - 40},dx=80,dy=80,dz=80]")
        crew.op(f"execute in minecraft:overworld run tp {self.me} {x} {y + 1} {z} 0 0")
        self.until(lambda: "pos" in self.state() and abs(self.state()["pos"][0] - x) < 3, 20)
        floor = f"execute in minecraft:overworld run fill {x - size} {y} {z - size} {x + size} {y} {z + size} minecraft:smooth_stone"
        if not self.until(lambda: self.made(x, y, z, size + 1), 120, 1):
            self.note("the land under the floor was not made in two minutes: no floor laid")
        elif not self.until(lambda: "not loaded" not in crew.op(floor), 30, 1):
            self.note("the floor could not be laid")
        # (what an earlier scene built here is in the way of this one)
        side = 2 * size + 1
        deep = max(1, min(12, 32768 // (side * side)))
        for low in range(1, 13, deep):
            crew.op(f"execute in minecraft:overworld run fill {x - size} {y + low} {z - size} {x + size} {y + min(12, low + deep - 1)} {z + size} minecraft:air")
        # (two towns at war near by send their soldiers over the floor, and they cut down whoever stands on it)
        for side in re.findall(r"(\w+) against \w+:", crew.op("kingdom war status")):
            crew.op(f"kingdom war end {side}")
        # (the first day's midnight has a full moon, and one born with a tail turns into a Great Ape under it)
        crew.op("time set " + {"midnight": "90000"}.get(time_of_day, time_of_day))
        # (held still by a scene that was cut short, the rain would never ease)
        crew.op("gamerule advance_weather true")
        crew.op("weather clear 999999")
        crew.op(f"execute in minecraft:overworld run tp {self.me} {x} {y + 1} {z} 0 0")
        self.calm()
        # (what was killed above has left bodies by now, and a click on one picks it up)
        crew.op(f"execute in minecraft:overworld run kill @e[type=!minecraft:player,x={x - 40},y={y - 20},z={z - 40},dx=80,dy=80,dz=80]")
        if time_of_day == "noon":      # (a new floor is black until the light is worked out)
            bright = lambda: self.state().get("light", 0) >= 14
            if not self.until(bright, 15):
                crew.op("weather clear 999999"); crew.op("time set noon")
                if not self.until(bright, 15):
                    crew.op(f"execute in minecraft:overworld positioned {x} 0 {z} positioned over world_surface run summon minecraft:marker ~ ~ ~ {{Tags:[\"crew_top\"]}}")
                    top = crew.op("data get entity @n[tag=crew_top] Pos[1]"); crew.op("kill @e[tag=crew_top]")
                    self.note(f"the floor at {x} {y} {z} is still dark after half a minute: light {self.state().get('light')}, the highest block there {top}")
                    if at is None and not again:      # (nothing can be judged in the dark: the next place, once)
                        return self.stage(size, at, time_of_day, True)
        time.rate(Clock.PACE)

    def made(self, x, y, z, reach):
        """Every chunk within `reach` blocks is made and running. /fill only asks whether they are on their way, and then holds
        the whole server still until they are made (over three minutes, twice); "if loaded" never waits."""
        steps = sorted({*range(-reach, reach, 16), reach})
        return all("passed" in crew.op("execute in minecraft:overworld " + " ".join(f"if loaded {x + dx} {y} {z + dz}" for dz in steps))
                   for dx in steps)

    def calm(self, seconds=4):
        """Waits out the windows that open by themselves (key clashes, asked about once a session) and shuts them."""
        quiet = time.time() + seconds
        while time.time() < quiet:
            kind = crew.call("screen").get("screen", "none")
            if "KeyClash" in kind:
                if "error" in crew.press("Skip all"):
                    crew.press("Later")
                quiet = time.time() + seconds
            elif kind != "none":
                self.close(); quiet = time.time() + seconds
            time.sleep(.5)

    def afresh(self):
        """What the last scene left on the player is taken off: keys held, power, effects, things carried, a fight."""
        for name in list(HELD) + ["key.attack", "key.use"]:
            self.let_go(name)
        HELD.clear()
        for command in ("gamemode creative", "power clear", "effect clear", "clear", "wounds heal", "wounds mend"):
            crew.op(f"execute as {self.me} at @s run {command} @s")
        # (a lost eye or limb never heals by itself, and its dark half would cover every film after it)
        self.op("crewforget jaymospowers:missing_parts jaymospowers:scars")
        # (a blade stuck in his head makes every fifth blow miss; a bite, a price on his head or a mark brings guests)
        self.op("crewforget jaymospowers:lodged jaymospowers:lodged_spots jaymospowers:blood_coat jaymospowers:stink")
        self.op("crewforget jaymoskingdoms:vampire_bitten jaymoskingdoms:illager_wanted jaymoskingdoms:marked jaymoskingdoms:exposure")
        # (the spirit has to be asked twice to go, and then leaves him ill; arrows stand in him until pulled out)
        # (wanted for what an earlier scene had him do, the guards set on him whatever this one is about, and crows follow him)
        self.op("crewforget jaymoskingdoms:reputation jaymoskingdoms:wanted jaymoskingdoms:charge_sheet jaymoskingdoms:held_for_hearing jaymoskingdoms:karma")
        self.op("crewforget jaymoskingdoms:spirit jaymoskingdoms:spirit_stance jaymoskingdoms:vampire jaymoskitchen:stuck_arrows jaymoskitchen:stuck_arrow_items")
        # (reset gives the starter suit back, still on him: armour, and other moves on Sneak and Jump, in every film after)
        self.op("nanites reset @s")
        self.op("crewforget jaymosnanites:state jaymosnanites:back_legs_out jaymosnanites:back_legs_all_out jaymosnanites:unbound jaymosnanites:unbound_rested")
        self.op("crewforget jaymospowers:exhaustion_strain"); self.op("crewrested")      # (he never sleeps, and would drop where he stands)
        self.op("crewforget jaymoskingdoms:hollow_blight")           # (a husk's bite turns him, a while later)
        self.op("kingdom heritage set @s earthling")      # (a wood elf's blood takes some holds of the left button)
        self.op("title @s clear")
        # (a troll gets up again from any death but fire)
        self.op("execute as @e[type=jaymoskingdoms:troll,distance=..200] run damage @s 500 minecraft:on_fire")
        self.op("execute if dimension minecraft:overworld run kill @e[type=!minecraft:player,distance=..70]")      # (a tame beast would follow him into the next film)
        self.hearts()
        self.upright()
        self.step()
        fighting = lambda: self.peek("com.jaymospowers.client.fight.FightModeClient", "engaged") == "true"
        for _ in range(4):
            if not fighting():
                break
            # (a slow game takes the press in late: pressed again before that, it only goes back on)
            self.key("key.keyboard.tab"); self.until(lambda: not fighting(), 4)
        if fighting():
            self.note("his fists would not go down")
        self.view("first")

    def most(self):
        """The most health he can have."""
        return float(self.state().get("health", "0/0").split("/")[1])

    def hearts(self, most=20):
        """Ten hearts, whatever he was born as and has eaten, or no blow could be told from another. (Birth takes a share and
        the stomach takes points, so two tries give the line, and the line gives the base.)"""
        if abs(self.most() - most) < .6:
            return
        seen = []
        for base in (60, 100):
            had = self.most()
            self.op(f"attribute @s minecraft:max_health base set {base}")
            self.until(lambda: self.most() != had, 3, .2)
            seen.append(self.most())
        if seen[1] > seen[0]:
            self.op(f"attribute @s minecraft:max_health base set {60 + (most - seen[0]) * 40 / (seen[1] - seen[0]):.2f}")
        if not self.until(lambda: abs(self.most() - most) < .6, 5, .2):
            self.note(f"his hearts would not come to {most / 2:g}: {self.state().get('health')}")
        self.op("effect give @s minecraft:instant_health 1 6 true")

    def upright(self):
        """On his feet: knocked out in the last scene, he would lie on his back through this one. (Jump gets up.)"""
        stands = lambda: self.state().get("pose") == "STANDING"
        if stands():
            return True
        self.op("ride @s dismount")

        def up():
            if not stands():
                self.key("key.jump", 250); real.sleep(1.5)      # (two quick ones would be flying)
            return stands()
        if self.until(up, 12):
            return True
        self.note(f"he would not get to his feet: {self.state().get('pose')}")
        return False

    def step(self):
        """A step forward and one back. Who has just woken, or come back from the dead, is no enemy to any mob until they press a
        movement key or strike something (Powers' SpawnCalm): being teleported doesn't count, and a boss would only stand there."""
        for name in ("key.forward", "key.back"):
            self.key(name, 150); time.sleep(.4)

    def peek(self, cls, field):
        """A static field of the game's own, as text; "a.b" looks inside."""
        return crew.call("peek", **{"class": cls, "field": field}).get("value")

    def scroll(self, by=1):
        return crew.call("scroll", by=by)

    def state(self, **q):
        return crew.state(**q)

    def near(self, kind, r=48):
        """The things of this kind near the player: [{'id', 'kind', 'name', 'pos', 'dist', 'hp'}]."""
        out = []
        for l in self.state(r=r, kind=kind).get("near", []):
            m = re.match(r'(\d+) (\S+) "(.*)" \[(.*?)\] d=([\d.]+)(?: hp=([\d.]+)/([\d.]+))?', l)
            if m and kind in m[2]:
                out.append(dict(id=int(m[1]), kind=m[2], name=m[3], pos=[float(v) for v in m[4].split(",")], dist=float(m[5]), hp=float(m[6]) if m[6] else None))
        return out

    # ---- hands
    def key(self, name, ms=80):
        """A key by its letter ("g"), its Minecraft name ("key.keyboard.left.shift") or the control's own ("key.jump")."""
        r = crew.call("key", key=name if "." in name else "key.keyboard." + name, ms=round(ms * time.slow))
        if "error" in r:
            self.note(f"key {name}: {r['error']}")
        return r

    def hold(self, name):
        HELD.add(name)
        return crew.call("key", key=name if "." in name else "key.keyboard." + name, action="down")

    def let_go(self, name):
        return crew.call("key", key=name if "." in name else "key.keyboard." + name, action="up")

    def combo(self, first, second, ms=80):
        """first held, second tapped, first let go: what the pack writes as G+B."""
        self.hold(first); time.sleep(.15); self.key(second, ms); time.sleep(.1); self.let_go(first)

    def attack(self, ms=60):
        return crew.call("mouse", button="left", ms=round(ms * time.slow))

    def use(self, ms=60):
        return crew.call("mouse", button="right", ms=round(ms * time.slow))

    def look(self, yaw, pitch=0, ms=0):
        return crew.call("look", yaw=yaw, pitch=pitch, ms=round(ms * time.slow))

    def look_at(self, thing, ms=0):
        """At one from near(), or at (x, y, z)."""
        return crew.call("look", id=thing["id"], ms=round(ms * time.slow)) if isinstance(thing, dict) else crew.call("look", x=thing[0], y=thing[1], z=thing[2], ms=round(ms * time.slow))

    def view(self, which):
        """first, behind or front: its key until the camera is there. (F5 goes between first and behind only: the front has its own key, F7)"""
        want = {"first": "FIRST_PERSON", "behind": "THIRD_PERSON_BACK", "front": "THIRD_PERSON_FRONT"}[which]
        for _ in range(5):
            if crew.call("camera").get("camera") == want:
                return True
            self.key("key.jaymospowers.front_camera" if which == "front" else "key.togglePerspective"); time.sleep(.3)
        self.note(f"the camera never went to {which}")
        return False

    def close(self):
        """Shuts whatever screen is open."""
        return crew.call("close")

    def screen(self):
        return crew.call("screen")

    def press(self, text):
        r = crew.press(text)
        if "error" in r:
            self.note(r["error"])
        return r

    def say(self, text):
        return crew.call("say", c=text)

    # ---- eyes
    def hud(self, shown):
        """The on-screen display: off for a film of what something looks like, on for anything the player reads."""
        if crew.call("hud").get("shown") != shown:
            crew.call("hud", show=str(shown).lower())

    def film(self, label, seconds=5, during=None, every=100):
        """Films for some seconds; during(c) is done while the camera runs."""
        n = f"{self.scene}-{len(self.clips) + 1}"
        crew.film_start(n, every)
        t = time.time()
        try:
            if during:
                during(self)
            time.sleep(max(0, seconds - (time.time() - t)))
        finally:
            r = crew.film_end(n, time.slow)
        if "file" not in r:
            self.note(f"no film of \"{label}\": {r['error']}")
            if not self.until(lambda: "pos" in self.state(), 20):      # (or every check after it would blame the pack)
                raise RuntimeError("the game went away during this scene")
            return r
        crew.sheet(n)
        self.clips.append(dict(label=label, file=f"films/{n}.mp4", sheet=f"shots/{n}-sheet.jpg", frames=r.get("frames"), seconds=r.get("seconds")))
        return r

    def shot(self, label):
        n = f"{self.scene}-{len(self.clips) + 1}"
        crew.shot(n)
        self.clips.append(dict(label=label, file=f"shots/{n}.jpg"))

    def check(self, what, ok, saw=""):
        self.checks.append(dict(what=what, ok=bool(ok), saw=str(saw)[:400]))
        print(("  ok   " if ok else "  FAIL ") + what, str(saw)[:200], flush=True)
        return bool(ok)

    def note(self, text):
        self.notes.append(str(text)[:600]); print("  note " + str(text)[:300], flush=True)

    def until(self, test, seconds=20, every=.5):
        end = time.time() + seconds
        while time.time() < end:
            try:
                v = test()
                if v:
                    return v
            except Exception:
                pass
            time.sleep(every)
        return None


def errors(path, start):
    """New errors in a log since byte start, each kind once."""
    try:
        with open(path, errors="replace") as f:
            f.seek(start); text = f.read()
    except OSError:
        return []
    found = {}
    for m in re.finditer(r"^\[[\d:]+\] \[([^\]]*/(?:ERROR|FATAL))\]: (.*(?:\n(?!\[).*){0,12})|^((?:java|com|net|knot)[\w.]*(?:Exception|Error)\b.*(?:\n\s+at .*){0,8})", text, re.M):
        t = (m[2] or m[3]).strip()
        if re.search(r"certpath|Services are unavailable|discovery\.minecraftservices|older Powers", t):
            continue
        found.setdefault(re.sub(r"[\d.-]+", "#", t[:160]), t[:1500])
    return list(found.values())


def play(names):
    """Plays scenes one after another and writes films/report.json."""
    home, report = crew.HERE, []
    crew.call("mute")                              # (no "one key, two moves" window over a film: newcomer.py meets those)
    crew.op("chunky pause")                        # (the land is made enough, and the film needs the machine)
    logs = {"server": home + "/srv/console.log", "game": home + "/game/console.log"}
    for n in names:
        s, c = SCENES[n], Cast(n)
        print("== " + n, flush=True)
        c.afresh(); c.hud(True)
        at = {k: os.path.getsize(p) for k, p in logs.items()}
        t = real.time(); crash = None
        try:
            s["run"](c)
        except Exception:
            crash = traceback.format_exc()[-1500:]; print(crash, flush=True)
        alive = "pos" in c.state()
        if alive:
            time.rate(20)
        report.append(dict(name=n, prs=s["prs"], needs=s["needs"], file=s["file"], checks=c.checks, clips=c.clips, notes=c.notes, broke=crash, game_alive=alive,
            errors={k: errors(p, at[k]) for k, p in logs.items()}, took=round(real.time() - t)))
        os.makedirs(home + "/films", exist_ok=True)
        json.dump(report, open(home + "/films/report.json", "w"), indent=1, ensure_ascii=False)
        if not alive:
            print("the game is gone: stopping here", flush=True); break
    return report


if __name__ == "__main__":
    import glob
    import importlib
    here = os.path.dirname(os.path.abspath(__file__))
    sys.modules["scene"] = sys.modules["__main__"]
    sys.path.insert(0, here + "/scenes")
    for f in sorted(glob.glob(here + "/scenes/*.py")):
        importlib.import_module(os.path.basename(f)[:-3]).time = time
    want = sys.argv[1:]
    flag = want.pop(0) if want and want[0].startswith("--") else ""
    size = int(want.pop(0)) if flag == "--batches" else 0
    names = [n for n, s in SCENES.items() if not want or any(w in (n, s["file"], s["file"][:-3]) for w in want)]
    if flag == "--batches":                        # for the night-crew workflow: one machine for each
        def split(pack, names):
            return [dict(pack=pack, n=str(i // size + 1), scenes=" ".join(names[i:i + size])) for i in range(0, len(names), size)]
        batches = split("after", names) + split("before", [n for n in names if SCENES[n]["fixed"]])
        if not want or "first-start" in want:      # the very first player in a new world, nothing skipped: a world of its own
            batches.append(dict(pack="after", n="first-start", scenes="first-start"))
        print("batches=" + json.dumps(batches)); sys.exit()
    if not want and not flag:
        print("\n".join(f"{s['file']}: {n}" for n, s in SCENES.items())); sys.exit()
    if flag == "--enter":
        import newcomer
        newcomer.enter()
    bad = [r["name"] for r in play(names) if r["broke"] or not r["game_alive"] or any(not k["ok"] for k in r["checks"])]
    print("failed: " + (", ".join(bad) or "none"))

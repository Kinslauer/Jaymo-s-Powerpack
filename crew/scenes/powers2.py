"""Powers, the second round: what the notes promised and nobody has played yet."""
import functools
import math
import os
import re
import time
import zlib

import crew
from scene import *

R, G, V, B = ("key.jaymospowers.ability_%d" % n for n in (1, 2, 3, 4))
C, SNEAK, JUMP, GUARD, MODE = "key.jaymospowers.ultimate", "key.sneak", "key.jump", "key.jaymospowers.guard", "key.jaymospowers.mode"
SAVED = '"fabric:attachments"'


# ---- what the scenes share
def peek(cls, field):
    return str(crew.call("peek", **{"class": cls, "field": field}).get("value"))


def yes(c, test):
    return "passed" in c.op("execute if " + test).lower()


def block(c, x, y, z, what):
    return yes(c, f"block {x} {y} {z} {what}")


def fill(c, x1, y1, z1, x2, y2, z2, what):
    c.op(f"fill {x1} {y1} {z1} {x2} {y2} {z2} {what}")


def attached(c, name):
    """Something saved on the player, as text ("" for nothing)."""
    out = c.op(f'data get entity @s {SAVED}."{name}"')
    return out.split("entity data:", 1)[1].strip() if "entity data:" in out else ""


def worn(c):
    """What he wears in the bauble slots, as text. (Saved by Trinkets; the pack's own copy is for his screen only)"""
    return c.op("data get entity @s trinkets")


def count(c, selector):
    m = re.search(r"[Cc]ount: (\d+)", c.op(f"execute if entity {selector}"))
    return int(m[1]) if m else 0


def health(c):
    return float(str(c.state().get("health", "0")).split("/")[0])


def give(c, item, slot="weapon.mainhand"):
    """This in his hand (or another slot), and nothing goes on till it is there."""
    c.op(f"item replace entity @s {slot} with {item}")
    where = {"weapon.mainhand": "hand", "weapon.offhand": "offhand"}.get(slot)
    if where:
        name = re.split(r"[\[ ]", item)[0].split(":")[1]
        want = (lambda: not c.state().get(where)) if name == "air" else (lambda: name in str(c.state().get(where)))
        if not c.until(want, 10):
            c.note(f"{item} never came into the {where}")


def combat(c, on=True):
    """Combat mode as asked, by Tab."""
    at = lambda: peek("com.jaymospowers.client.fight.FightModeClient", "engaged")
    for _ in range(6):
        if at() == str(on).lower():
            return True
        c.key("key.jaymospowers.toolbelt")
        c.until(lambda: at() == str(on).lower(), 4)
    c.note("combat mode would not go " + ("on" if on else "off"))
    return False


def foe(c, x, z, hp=200, name="foe", y=0, speed=0, still=0, hits=2):
    """A husk at ~x ~y ~z that faces the player; the newest one, from near(), or None."""
    had = {m["id"] for m in c.near("husk", 60)}
    c.op(f'summon minecraft:husk ~{x} ~{y} ~{z} {{PersistenceRequired:1b,CustomName:"{name}",Rotation:[180f,0f],Health:{hp}f,Tags:["{name}"],attributes:['
         f'{{id:"minecraft:max_health",base:{hp}.0d}},{{id:"minecraft:movement_speed",base:{speed}d}},{{id:"minecraft:attack_damage",base:{hits}.0d}},'
         f'{{id:"minecraft:knockback_resistance",base:{still}.0d}}]}}')
    return c.until(lambda: next((m for m in c.near("husk", 60) if m["id"] not in had), None), 12)


def again(c, one, r=60):
    """The same one as it is now (by its number), or None once it is gone."""
    return next((m for m in c.near(one["kind"].split(":")[1], r) if m["id"] == one["id"]), None) if one else None


def turn(c, yaw, pitch=0):
    """Turned by the server, which takes the camera over the shoulder along."""
    c.op(f"tp @s ~ ~ ~ {yaw:.1f} {pitch:.1f}")
    return c.until(lambda: abs((c.state()["look"][0] - yaw + 180) % 360 - 180) < 4, 4, .1)


def take_off(c):
    """Nothing in the bauble slots: /clear leaves what is worn there."""
    for slot in re.findall(r'"([a-z]+/[a-z]+)": \{', worn(c)):
        for n in (0, 1):
            c.op(f"trinkets @s {slot} set {n} minecraft:air")


def clean(c):
    """No power, forms, effects or things; feet on the floor, first person."""
    for cmd in ("powerdebug web symbiote reject", "power clear @s", "forms forget @s", "effect clear @s", "clear @s"):
        c.op(cmd)
    take_off(c)
    combat(c, False)
    c.view("first"); c.look(0, 0)


def skip(c, ticks):
    """The world runs on this many ticks as fast as the server can: rain, fires and plants take their time."""
    now = lambda: int(re.search(r"\d+", c.op("time query gametime"))[0])
    was = now()
    c.op(f"tick sprint {ticks}")
    if not c.until(lambda: now() >= was + ticks, 60, 1):
        c.note(f"only {now() - was} of {ticks} ticks went by")


def of_blood(kin):
    """Under @scene: the player is born of this people while it plays, and what he was again after."""
    def wrap(play):
        @functools.wraps(play)
        def scene_of_its_own(c):
            was = attached(c, "jaymoskingdoms:heritage").strip('"')
            try:
                c.op("crewforget jaymospowers:gravitas_kit")
                c.op(f"kingdom heritage set @s {kin}")
                c.check(f"he is of the blood: {kin}", c.until(lambda: kin in attached(c, "jaymoskingdoms:heritage"), 10), attached(c, "jaymoskingdoms:heritage"))
                play(c)
            finally:
                for name in (GUARD, R, SNEAK):
                    c.let_go(name)
                c.op("crewforget jaymospowers:gravitas_kit")
                c.op(f"kingdom heritage set @s {was}" if re.fullmatch(r"[a-z_]+", was) and was != kin else "kingdom heritage clear @s")
                c.calm()          # (without a people he is asked for one)
                c.op("gamemode creative @s")
        return scene_of_its_own
    return wrap


# ---- one of the Solmeri
@scene("solmeri-boulder", prs=[4544, 4547, 4263, 4297], needs="A Solmeri tears a block out of stone, holds it on both palms, and throws it at a foe")
@of_blood("solmeri")
def solmeri_boulder(c):
    c.stage(); clean(c); c.hearts()
    x, y, z = c.centre
    him = foe(c, 0, 7)
    if not c.check("a husk stands seven blocks off", him):
        return
    c.op(f"setblock {x + 3} {y} {z + 2} minecraft:obsidian")
    c.look_at((x + 3.5, y + 1, z + 2.5)); time.sleep(.4)
    c.key(G)
    c.check("a block too hard for him stays, and the game says so", c.until(lambda: "too hard" in c.state().get("words", ""), 3, .2) and block(c, x + 3, y, z + 2, "minecraft:obsidian"),
            c.state().get("words"))
    chunk = lambda: (c.near("block_cluster", 30) or [None])[0]

    def tear():
        c.look(0, 62); time.sleep(.5)
        m = re.match(r"block \S+ at (-?\d+), (-?\d+), (-?\d+)", str(c.state().get("aim")))
        c.key(G)
        c.until(chunk, 4, .2)
        return tuple(int(v) for v in m.groups()) if m else (x, y, z + 1)
    for hurl in range(3):
        at = tear()
        up = c.until(lambda: chunk() and chunk()["pos"][1] > y + 2.2, 4, .2)
        if not hurl:
            if not c.check("the stone he looked at came out of the floor and is over his head", up and block(c, *at, "minecraft:air"), (at, chunk())):
                return
            c.hud(False); c.view("front")

            def about(c):
                time.sleep(1.5)
                for yaw in (0, 70, 140):
                    turn(c, yaw); time.sleep(.8)
                turn(c, 0)
            c.film("seen from the front: he holds a block of smooth stone over his head, both arms up and the palms right under it, and as he turns the block turns with him and stays "
                   "on his hands. Broken: it floats well clear of the hands, trails behind as he turns, his arms hang down, or the game crashes", 8, about)
            c.view("first"); c.look(0, -60)
            c.film("in his own eyes, looking up: the block and his hands under it. Broken: nothing there", 2)
            held = chunk()
            c.check("it is still over him after turning about", held and held["dist"] < 3.5 and held["pos"][1] > y + 2, held)
        now = again(c, him)
        if not now:
            break
        c.look_at(now); time.sleep(.3)
        if not hurl:
            c.film("he throws the block where he looks: it flies at the husk and breaks up on it", 3, lambda c: c.key(G), every=60)
        else:
            c.key(G); time.sleep(2)
        now = again(c, him)
        if not now or now["hp"] < him["hp"]:
            break
    c.check("the block hurt the husk it was thrown at", not now or now["hp"] < him["hp"], (him, now))
    c.hud(True)


@scene("solmeri-neck-and-carry", prs=[4547, 4264, 4297], needs="F and left click with Solmeri blood: a calm villager is carried in the arms, a foe goes by the neck, is punched and thrown")
@of_blood("solmeri")
def solmeri_grabs(c):
    c.stage(); clean(c); c.hearts()
    x, y, z = c.centre
    # (stood still: left to herself she is twenty blocks off before he gets to her)
    c.op("summon mca:female_villager ~ ~ ~2 {NoAI:1b}")
    who = c.until(lambda: (c.near("villager", 6) or [None])[0], 12)
    if not c.check("a woman of the town stands by him", who):
        return
    combat(c)
    grab = lambda: (c.hold(GUARD), time.sleep(.3), c.attack(80), time.sleep(.2), c.let_go(GUARD))
    # (the server keeps one who is carried at his feet, and only the picture has her in his arms: another press lets her go)
    arms = lambda: again(c, who) and math.dist(again(c, who)["pos"][::2], c.state()["pos"][::2]) < .7
    for _ in range(4):
        now = again(c, who)
        if now:
            c.look_at(now); grab()
        if c.until(arms, 2, .2):
            break
    if c.check("F and left click takes her up in his arms", arms(), again(c, who)):
        c.hud(False); c.look(0, 5); c.view("front")
        c.film("seen from the front: a woman lies across his arms, and stays there as he walks. Broken: she stands on the floor again at once, or hangs in the air beside him", 5,
               lambda c: (time.sleep(1), c.key("key.forward", 1500)))
        c.check("she is still in his arms after a walk", arms(), again(c, who))
        c.hud(True); c.view("first")
    c.op(f"tp @s {x + .5} {y + 1} {z + .5} 0 0")
    c.op("kill @e[type=mca:female_villager,distance=..30]")
    c.until(lambda: not c.near("villager", 20), 6)
    him = foe(c, 0, 2)
    if not c.check("a husk stands before him", him):
        return
    gone = lambda: again(c, him) or {"pos": [0, 0, 0], "dist": 99, "hp": 0}
    beside = lambda yaw: math.dist(gone()["pos"][::2], [c.state()["pos"][0] - math.sin(math.radians(yaw)) * .95, c.state()["pos"][2] + math.cos(math.radians(yaw)) * .95]) < .9
    for _ in range(4):
        c.look_at(gone()); grab(); time.sleep(.6)
        turn(c, 90)
        held = c.until(lambda: beside(90), 2, .2)
        if held:
            break
        turn(c, 0)
    if not c.check("the husk hangs from his hand and goes round with him", held, gone()):
        return
    c.hud(False); c.view("front")
    c.film("seen from the front: one arm holds the husk out by the neck, its feet off the floor, and the other hand punches it three times. Broken: the husk stands by itself, or his arms stay down",
           5, lambda c: [(c.attack(80), time.sleep(1)) for _ in range(3)], every=60)
    hurt = gone()["hp"]
    c.check("his other hand hurt it", hurt < him["hp"], (him["hp"], hurt))
    c.view("first")
    c.look(90, -15); time.sleep(.3)
    far = lambda: gone()["dist"]
    c.film("the husk is thrown where he looks, and lands some way off", 4, lambda c: [grab() for _ in range(3) if not c.until(lambda: far() > 2, 1, .2)], every=60)
    c.check("the key again threw it", far() > 3.5, gone())
    c.hud(True)


@scene("solmeri-charged-punch", prs=[4417, 4260, 4262], needs="Sonic Punch's key held: the arm draws back, the blow lands where he aims, and he goes after whoever he sent flying")
@of_blood("solmeri")
def solmeri_punch(c):
    c.stage(); clean(c); c.hearts()
    x, y, z = c.centre
    # (snow: the new arm is a tenth of itself and breaks nothing harder)
    fill(c, x - 4, y + 1, z + 7, x + 4, y + 9, z + 9, "minecraft:snow_block")
    c.look_at((x + .5, y + 6.5, z + 7)); time.sleep(.4)

    def full(c):
        c.hold(R); time.sleep(2.2); c.let_go(R)
    c.hud(False)
    c.film("in his own eyes: his arm draws back for a second and a half and glows violet, then the punch goes off and the snow wall breaks high up where the crosshair is. "
           "Broken: no wind-up, or only the ground before his feet breaks", 5, full, every=60)
    hole = [(dx, dy) for dx in range(-3, 4) for dy in range(4, 10) if block(c, x + dx, y + dy, z + 7, "minecraft:air")]
    low = [dx for dx in range(-3, 4) if block(c, x + dx, y, z + 2, "minecraft:air")]
    c.check("the wall is broken up where he aimed, and the floor at his feet is whole", hole and not low, (hole, low))
    fill(c, x - 4, y + 1, z + 7, x + 4, y + 9, z + 9, "minecraft:air")
    him = foe(c, 0, 2.5, hp=400)
    if not c.check("a husk stands before him", him):
        return
    c.look_at(him)
    was, chased = c.state()["pos"], []
    c.view("behind")

    def and_after(c):
        full(c)
        end = time.time() + 3
        while time.time() < end and len(chased) < 2:
            now = again(c, him)
            if now and now["dist"] > 3.8 and now["pos"][1] > y + 1.15:
                before = c.state()["pos"]
                c.attack(60)
                if c.until(lambda: math.dist(before[::2], c.state()["pos"][::2]) > 2, 1, .1):
                    chased.append(round(math.dist(before[::2], c.state()["pos"][::2]), 1))
            time.sleep(.05)
    c.film("from behind: the full punch goes through the husk, which flies off limp; a click while it is in the air and he shoots after it for another blow. Broken: he only swings at the air",
           8, and_after, every=60)
    now = again(c, him)
    c.check("the full punch hurt it", not now or now["hp"] < him["hp"] - 1, (him["hp"], now))
    c.check("a click sent him after it", chased, (was, c.state()["pos"], now))
    c.hud(True)


# ---- the ground
def rain_map(c):
    """Where the pack's own map lets puddles gather: map(x, z) of 255, low places first."""
    path = os.path.join(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))), "src/main/resources/jaymospowers/puddle_map.png")
    data, at, packed = open(path, "rb").read(), 8, b""
    while at < len(data):
        size = int.from_bytes(data[at:at + 4], "big")
        packed += data[at + 8:at + 8 + size] if data[at + 4:at + 8] == b"IDAT" else b""
        at += size + 12
    lines, raw, above = zlib.decompress(packed), [], [0] * 64       # (64 by 64, one grey byte each)
    for row in range(64):
        kind, line, left = lines[row * 65], list(lines[row * 65 + 1:row * 65 + 65]), 0
        for i, v in enumerate(line):
            a, b, d = left, above[i], above[i - 1] if i else 0
            near = min((abs(b - d), 0, a), (abs(a - d), 1, b), (abs(a + b - 2 * d), 2, d))[2]
            left = line[i] = (v + (0, a, b, (a + b) // 2, near)[kind]) % 256
        raw, above = raw + line, line
    return lambda x, z: raw[(z % 64) * 64 + x % 64]


@scene("rain-and-blood-puddles", prs=[4597], needs="Rain gathers in puddles on open ground, lightning runs through them, and much blood stands in a puddle of its own")
def puddles(c):
    c.stage(); clean(c)
    x, y, z = c.centre
    level = 90            # (Puddles.RAIN_LEVEL: how high plain rain fills the map)
    try:
        # (so high up some lands only have snow)
        c.op(f"fillbiome {x - 24} {y - 4} {z - 24} {x + 24} {y + 7} {z + 24} minecraft:plains")
        c.op("gamerule advance_weather false")
        c.op("weather rain 999999")
        skip(c, 3600)
        told = c.until(lambda: re.search(rf"height={level}\b", c.op("crewpeek com.jaymospowers.core.wet.Puddles TOLD")), 90, 1)
        c.check("the water stands as high as rain fills it", told, c.op("crewpeek com.jaymospowers.core.wet.Puddles TOLD"))
        # (where the puddles are is worked out from how high the water truly stands)
        stands = re.search(r"height=(\d+)\b", c.op("crewpeek com.jaymospowers.core.wet.Puddles TOLD"))
        level = int(stands[1]) if stands else level
        c.check("his game draws puddles on the floor", c.until(lambda: re.search(r"\d+=", peek("com.jaymospowers.client.wet.PuddlesClient", "RAIN")), 20),
                peek("com.jaymospowers.client.wet.PuddlesClient", "RAIN")[:200])
        low = rain_map(c)
        wet = lambda a, b: low(a, b) < level
        # the two farthest places of one puddle, and a dry one as far off
        best = (0, None, None)
        for a in range(x - 9, x + 10):
            for b in range(z + 2, z + 14):
                if not wet(a, b):
                    continue
                pool, todo = {(a, b)}, [(a, b)]
                while todo:
                    p, q = todo.pop()
                    for n in ((p + 1, q), (p - 1, q), (p, q + 1), (p, q - 1)):
                        if n not in pool and wet(*n) and max(abs(n[0] - a), abs(n[1] - b)) <= 9 and abs(n[0] - x) < 20 and z + 1 < n[1] < z + 20:
                            pool.add(n); todo.append(n)
                far = max(pool, key=lambda n: math.dist(n, (a, b)))
                best = max(best, (math.dist(far, (a, b)), (a, b), far), key=lambda k: k[0])
        c.look(0, 25); c.hud(False)
        c.film("rain falls on the grey floor and shallow puddles lie on it, joined up with rounded edges, some floor between them dry. Broken: no water at all, square tiles with hard edges, or water over everything", 5)
        if best[0] > 4.5:
            _, hit, end = best
            dry = next(((a, b) for a in range(x - 15, x + 16) for b in range(z + 2, z + 18) if not wet(a, b) and math.dist((a, b), hit) > 5.5
                        and not any(wet(a + i, b + j) for i in (-1, 0, 1) for j in (-1, 0, 1))), None) or \
                next((a, b) for a in range(x - 15, x + 16) for b in range(z + 2, z + 18) if not wet(a, b) and math.dist((a, b), hit) > 5.5)
            stand = {}
            for name, (a, b) in (("wet", end), ("dry", dry)):
                stand[name] = foe(c, a + .5 - x - .5, b + .5 - z - .5, name=name)
                c.op(f"tp @e[tag={name},limit=1] {a + .5} {y + 1} {b + .5}")
            time.sleep(1)
            c.look_at((hit[0], y + 1, hit[1]))
            c.film("a bolt strikes the puddle and sparks run over the water to the husk standing in it, far off. Broken: nothing runs over the water", 4,
                   lambda c: (time.sleep(.8), c.op(f"summon minecraft:lightning_bolt {hit[0] + .5} {y + 1} {hit[1] + .5}")), every=60)
            now = {n: again(c, m) for n, m in stand.items()}
            c.check("the one standing in the same puddle was hurt", now["wet"] and now["wet"]["hp"] < 200, (best, now["wet"]))
            c.check("the one on dry ground as far off was not", now["dry"] and now["dry"]["hp"] == 200, (dry, now["dry"]))
        else:
            c.note(f"no puddle on this floor is long enough to try the lightning: {best}")
        c.op("kill @e[type=minecraft:husk,distance=..40]")
        c.op("weather clear 999999"); time.sleep(1)
        c.op(f"particle jaymospowers:blood_puddle{{color:9502720,scale:2.0f}} {x + .5} {y + 1.05} {z + 4.5} 0.3 0 0.3 0 30 force")
        red = lambda: re.search(r"\d+=-?\d+", peek("com.jaymospowers.client.wet.PuddlesClient", "TINTS"))
        c.check("much blood in one place stands as a puddle", c.until(red, 8), peek("com.jaymospowers.client.wet.PuddlesClient", "TINTS")[:200])
        c.look_at((x + .5, y + 1, z + 4.5))
        c.film("dark red blood stands in a puddle with a shine to it, a few blocks wide, not only flat stains. Broken: only stains, or water coloured as rain", 3)
    finally:
        c.op("weather clear 999999")
        c.op("gamerule advance_weather true")
        c.hud(True)


@scene("kindling-and-stick-torch", prs=[4499], needs="Kindling in a cold campfire catches at the first strike, and a stick left in the flames becomes a torch")
@in_survival
def kindling(c):
    c.stage(); clean(c); c.hearts()
    x, y, z = c.centre
    c.op("gamemode survival @s")
    at = (x, y + 1, z + 2)
    fire = lambda lit: block(c, *at, f"minecraft:campfire[lit={str(lit).lower()}]")
    bundle = lambda: "kindled" in c.op("data get block {} {} {}".format(*at))
    first = []
    for go in range(3):                   # (two rocks catch one time in eleven: three in a row is no luck)
        c.op("setblock {} {} {} minecraft:air".format(*at))
        c.op("setblock {} {} {} minecraft:campfire[lit=false]".format(*at))
        give(c, "jaymospowers:kindling"); give(c, "minecraft:air", "weapon.offhand")
        c.look_at((at[0] + .5, at[1] + .3, at[2] + .5)); time.sleep(.4)
        if not go:
            c.film("a bundle of sticks is tucked into the cold campfire, and lies there to be seen on top of the logs", 3, lambda c: (time.sleep(.6), c.use()))
            if not c.check("the bundle went into the fire", bundle() and not c.state().get("hand"), (c.state().get("hand"), c.op("data get block {} {} {}".format(*at))[:200])):
                return
        else:
            c.use(); c.until(bundle, 3, .2)
        give(c, "jaymospowers:stone_rock 4"); give(c, "jaymospowers:stone_rock 4", "weapon.offhand")
        if not go:
            c.film("two rocks are struck together at the campfire once: sparks, and it burns at once", 3, lambda c: (time.sleep(.6), c.use()), every=60)
        else:
            c.use()
        first.append(bool(c.until(lambda: fire(True), 2, .2)))
    c.check("two rocks lit it at the first strike, three times over", all(first), first)
    if not fire(True):
        c.op("setblock {} {} {} minecraft:campfire[lit=true]".format(*at))
    give(c, "minecraft:stick"); give(c, "minecraft:air", "weapon.offhand")
    c.look_at((at[0] + .5, at[1] + .3, at[2] + .5)); time.sleep(.4)
    c.use(); time.sleep(.5)
    c.check("the stick is set over the flames", not c.state().get("hand") and "minecraft:stick" in c.op("data get block {} {} {} Items".format(*at)), c.op("data get block {} {} {} Items".format(*at))[:200])
    c.film("the stick lies over the burning campfire", 2)
    torch = lambda: count(c, '@e[type=minecraft:item,distance=..8,nbt={Item:{id:"minecraft:torch"}}]') or any("torch" in str(s) for s in c.state().get("bag", []))
    had = torch()
    skip(c, 640)
    c.check("after half a minute it is a torch", not had and c.until(torch, 6), c.state().get("bag"))
    c.film("a torch lies by the campfire (or is in the player's bar)", 2)


# ---- what anybody can put on
def bar_key(c, move):
    """The number key this skill sits on in combat mode's bar, or None."""
    def place():
        bar = re.findall(r"[\w.-]+:[\w./-]+", peek("com.jaymoskingdoms.client.forms.SkillBar", "bar"))
        return [str(i + 1) for i, s in enumerate(bar[:9]) if s.endswith(move)]
    key = c.until(place, 15)
    c.check(f"{move} is on the skill bar", key, peek("com.jaymoskingdoms.client.forms.SkillBar", "bar")[:300])
    return key[0] if key else None


def armour(c):
    m = re.search(r"is ([\d.]+)", c.op("attribute @s minecraft:armor get"))
    return float(m[1]) if m else 0.0


@scene("wreath-suit-mask-and-bolt", prs=[4496, 4359], needs="A sigil wreath put on: its suit and mask come by themselves, sneaking takes the mask off, and its light bolts strike a foe")
def wreath_suit(c):
    c.stage(); clean(c)
    c.op("crewforget jaymospowers:wreath_bare")
    bare, x = armour(c), c.centre[0]
    try:
        give(c, "jaymospowers:verdant_resolve")
        c.hud(False); c.look(0, 0); c.view("front")
        c.film("seen from the front: he puts a green wreath on, and over two seconds dark green armour plates with glowing trim close over his body, then arms, then legs, and last a mask over his face. "
               "Broken: no suit, blocks of plain light, plates hanging off the body, purple and black squares, or a bare face", 6, lambda c: (time.sleep(.6), c.use()), every=60)
        c.check("the wreath is worn", c.until(lambda: "verdant_resolve" in worn(c), 5), worn(c)[-200:])
        c.check("the suit closed by itself and protects him", c.until(lambda: armour(c) >= bare + 4, 6), (bare, armour(c)))
        c.view("behind")
        c.film("the same suit from behind as he walks: it bends with his arms and legs", 3, lambda c: c.key("key.forward", 1200))
        c.view("first")
        combat(c)
        suit = bar_key(c, "move_wreath_suit")
        if suit:
            c.view("front")

            def face(c):
                time.sleep(.5)
                c.hold(SNEAK); time.sleep(.8); c.key(suit); time.sleep(1); c.let_go(SNEAK); time.sleep(1)
            c.film("crouching he uses Wreath Suit: the mask comes off his face and the rest of the suit stays on. Broken: the whole suit goes, or the mask stays", 4, face)
            c.check("his face is bare and the suit still on", "1b" in attached(c, "jaymospowers:wreath_bare") and armour(c) >= bare + 4, (attached(c, "jaymospowers:wreath_bare"), armour(c)))
            c.view("first")
        bolt = bar_key(c, "move_wreath_bolt")
        him = foe(c, 0, 12)
        if bolt and him:
            c.hud(False); c.look_at(him); time.sleep(.5)
            c.film("two thin green beams go from his chest to the husk twelve blocks off and burst on it", 3, lambda c: (time.sleep(.6), c.key(bolt)), every=60)
            now = again(c, him)
            c.check("the light bolts hurt the husk", now and now["hp"] < him["hp"], now)
    finally:
        c.op("crewforget jaymospowers:wreath_bare jaymospowers:bonds"); take_off(c)
        c.hud(True)


def nap(c):
    """A night's sleep: what he has on him that needs a bond is bonded to him."""
    px, py, pz = (math.floor(v) for v in c.state()["pos"])
    c.op(f"setblock {px} {py} {pz + 3} minecraft:red_bed[facing=south,part=head]")
    c.op(f"setblock {px} {py} {pz + 2} minecraft:red_bed[facing=south,part=foot]")
    c.op("time set midnight"); c.look_at((px + .5, py + .4, pz + 2.5)); time.sleep(.4)
    c.op("item replace entity @s weapon.offhand with air"); c.use()
    c.until(lambda: c.state().get("pose") == "SLEEPING", 5, .2)
    c.until(lambda: c.state().get("pose") != "SLEEPING", 25)
    c.calm()
    c.op(f"fill {px} {py} {pz + 2} {px} {py} {pz + 3} minecraft:air"); c.op("time set noon")
    return c.until(lambda: "id" in attached(c, "jaymospowers:bonds"), 5)


@scene("wreath-flight-and-landing", prs=[4387, 4496], needs="In survival: bonded by a night's sleep, a wreath flies on a double jump, shifts gears, and lands like a hero")
@in_survival
def wreath_flight(c):
    c.stage(time_of_day="midnight"); clean(c); c.hearts()
    x, y, z = c.centre
    gear = lambda: int(peek("com.jaymospowers.client.wreaths.WreathFlightClient", "gear") or -1)
    # (there is one of each wreath in a world: another is only a copy, and does nothing)
    c.op("crewforget jaymospowers:bonds"); c.op("crewforget world jaymospowers:sigil_wreaths")
    try:
        c.op("gamemode survival @s")
        give(c, "jaymospowers:azure_hope")
        c.look(0, -40); c.use()
        c.check("the wreath is worn", c.until(lambda: "azure_hope" in worn(c), 5), worn(c)[-200:])
        c.op(f"setblock {x} {y + 1} {z + 3} minecraft:red_bed[facing=south,part=head]")
        c.op(f"setblock {x} {y + 1} {z + 2} minecraft:red_bed[facing=south,part=foot]")
        c.look_at((x + .5, y + 1.4, z + 2.5)); time.sleep(.4)
        c.use()
        c.until(lambda: c.state().get("pose") == "SLEEPING", 5, .2)
        c.until(lambda: c.state().get("pose") != "SLEEPING", 25)
        c.calm()
        if not c.check("a night's sleep bonds him to it", c.until(lambda: "azure_hope" in attached(c, "jaymospowers:bonds"), 10), attached(c, "jaymospowers:bonds")[:200] or c.state().get("words")):
            return
        c.op(f"fill {x} {y + 1} {z + 2} {x} {y + 1} {z + 3} minecraft:air")
        c.op("time set noon")
        c.op("effect give @s minecraft:resistance 300 4 true")
        c.op(f"tp @s {x + .5} {y + 1} {z - 15.5} 0 0")

        def up(c):
            for i in range(6):
                if i == 3:
                    c.op("tp @s ~ ~8 ~")                               # (more time in the air, for a game that's drawing slowly)
                else:
                    c.key(JUMP, 100); time.sleep(.2)                   # off the ground
                tap = .06 + .03 * (i % 3)
                c.key(JUMP, int(tap * 1000)); time.sleep(tap * 2); c.key(JUMP, int(tap * 1000))      # and twice in the air
                if c.until(lambda: gear() >= 0, 1.5, .1):
                    break
                time.sleep(.8)
            c.hold(JUMP); time.sleep(1.2); c.let_go(JUMP)
        c.hud(False); c.view("behind")
        c.note("the wreath as it's worn: " + worn(c)[-400:])
        c.film("from behind, in survival: he jumps twice in the air and stays up, hovering on the wreath, then rises. Broken: he only falls back to the floor", 7, up)
        high = c.state()["pos"][1]
        if not c.check("he hovers well over the floor", gear() == 0 and high > y + 3, (gear(), high)):
            return
        c.look(0, 0)

        def gears(c):
            c.hold("key.sprint"); time.sleep(.3)
            c.scroll(1); time.sleep(.4)
            fast.append(gear())
            time.sleep(.6)
            c.look(0, 75); time.sleep(.5)
            c.let_go("key.sprint")
        fast = []
        him = foe(c, 0, 16, hp=100)
        c.op("effect give @s minecraft:night_vision 60 0 true")
        start = c.state()["pos"]
        c.film("he leans flat with one arm out and speeds off over the floor, then dives at it and lands hard on the floor in a low crouch with a ring of blue light. "
               "Broken: he flies upright, or stops dead", 5, gears, every=60)
        now = c.state()
        c.check("Sprint and the wheel put him in gear", fast and fast[0] >= 1, fast)
        c.check("he flew on some way", math.dist(start, now["pos"]) > 6, (start, now["pos"]))
        c.check("the landing ended the flight and cost him nothing", c.until(lambda: gear() < 0, 6) and health(c) > 15, (gear(), c.state().get("health")))
        c.note(f"a husk by the place he came down: {him} -> {again(c, him)}")
    finally:
        for name in (JUMP, "key.sprint"):
            c.let_go(name)
        c.op("gamemode creative @s")
        c.op("crewforget jaymospowers:bonds"); take_off(c)
        c.hud(True)


@scene("costume-table-coat-hat-and-shooters", prs=[4495, 4497], needs="At the Costume Table: a long coat and wide-brimmed hat sewn and worn, and web shooters given another shape and dye")
def costume_table(c):
    c.stage(); clean(c)
    x, y, z = c.centre
    c.op("crewforget jaymospowers:worn_costume jaymospowers:costume_unmasked")
    c.op(f"setblock {x} {y + 1} {z + 2} jaymospowers:costume_table")
    give(c, "jaymospowers:web_shooter[jaymospowers:web_shooter_load={main:64,off:64}]")
    c.look(0, -30); time.sleep(.3); c.use(250)
    c.until(lambda: "main" in attached(c, "jaymospowers:web_shooters"), 6)
    words = lambda: [str(p.get("text") or "") for p in c.screen().get("parts", [])]

    def table():
        c.look_at((x + .5, y + 1.5, z + 2.5)); time.sleep(.4); c.use()
        return c.until(lambda: "CostumeScreen" in c.screen()["screen"], 8)
    try:
        if not c.check("the table opens", table(), c.screen().get("screen")):
            return
        for label, want in (("Cut: ", "Cut: Long Coat"), ("Mask: ", "Mask: Wide-Brimmed Hat")):
            for _ in range(40):
                if any(want in w for w in words()):
                    break
                c.press(label); time.sleep(.15)
            c.check(f"the table offers {want}", any(want in w for w in words()), [w for w in words() if label in w])
        c.shot("the Costume Table with the long coat and the wide-brimmed hat on the figure at the left; every button's words fit inside it")
        c.press("Sew")
        c.check("the costume is in his pack", c.until(lambda: "costume" in str(c.state().get("bag")), 5), c.state().get("bag"))
        c.close()
        slot = next((int(b.split(":")[0]) for b in c.state().get("bag", []) if "costume" in b), None)
        if slot is not None:
            (c.op(f"item replace entity @s hotbar.1 from entity @s container.{slot}"), c.op(f"item replace entity @s container.{slot} with minecraft:air")) if slot != 1 else None
            c.key("key.hotbar.2"); time.sleep(.4); c.look(0, -30); c.use(); time.sleep(.6)
        c.check("he wears them", c.until(lambda: "long_coat" in attached(c, "jaymospowers:worn_costume") and "wide_brim" in attached(c, "jaymospowers:worn_costume"), 6),
                attached(c, "jaymospowers:worn_costume")[:300])
        before = attached(c, "jaymospowers:web_shooters")
        table()
        c.press("Web shooters")
        if c.check("the web shooters' page opens", c.until(lambda: "WebShooterLookScreen" in c.screen()["screen"], 5), c.screen().get("screen")):
            c.press("Twin Barrels"); time.sleep(.5)
            # (two rows of eight dyes sit between the shapes and Bare steel, as wide as the buttons: the red one)
            part = {p["text"]: p for p in c.screen()["parts"] if p.get("text")}
            dials, steel = part.get("Forearm Dials"), part.get("Bare steel")
            if dials and steel:
                left = steel["at"][0] - steel["size"][0] / 2
                crew.call("mouse", button="left", x=left + steel["size"][0] / 8 * 6.5, y=steel["at"][1] - steel["size"][1] / 2 - 3 - 4)
                time.sleep(.5)
            c.shot("the web shooters' page: his arm with twin barrels on the wrist in the picked dye, the five shapes as buttons, two rows of dyes. Broken: the arm is missing, or words run over the buttons")
            c.press("Fit")
            c.check("the pair on his wrists took the look", c.until(lambda: "look" in attached(c, "jaymospowers:web_shooters") and attached(c, "jaymospowers:web_shooters") != before, 5),
                    (before, attached(c, "jaymospowers:web_shooters")))
        c.close(); c.until(lambda: c.screen()["screen"] == "none", 3); c.close()
        c.op(f"setblock {x} {y + 1} {z + 2} minecraft:air")
        c.hud(False); c.look(0, 0); c.view("front")
        c.film("seen from the front: an open ankle-long coat over a shirt with a tall collar, a wide-brimmed felt hat with his face showing under it, twin-barrelled cuffs on both wrists. "
               "Broken: coat through the legs, a hat that floats, bare wrists", 4)
        c.view("behind")

        def about(c):
            c.hold("key.sprint"); c.key("key.forward", 1500); c.let_go("key.sprint")
            time.sleep(.5)
            turn(c, 180); time.sleep(.6); turn(c, 0); time.sleep(.6)
            c.hold(SNEAK); time.sleep(1.2); c.let_go(SNEAK)
        c.film("from behind: the coat's skirts stream back as he runs, swing out as he turns, and hang to the floor as he crouches. Broken: stiff as a board, or the cloth goes through his legs", 7, about, every=60)
    finally:
        c.close()
        c.op("crewforget jaymospowers:worn_costume jaymospowers:web_shooters")
        c.hud(True)


@scene("four-found-relics", prs=[4384], needs="Storm compass, gaze lens, rift shard and tide diadem each do what they say, once, and then rest")
@in_survival
def found_relics(c):
    c.stage(); clean(c)
    x, y, z = c.centre
    fresh = lambda: c.op("crewforget jaymospowers:relics_ready")
    fresh()
    c.op("gamemode creative @s")
    try:
        # the compass drinks a bolt, then lets it go
        give(c, "jaymospowers:storm_compass")
        c.op("summon minecraft:lightning_bolt ~-9 ~ ~9")
        full = lambda: "jaymos_storm" in c.op("data get entity @s SelectedItem")
        c.check("lightning near him fills the storm compass", c.until(full, 5, .3), c.op("data get entity @s SelectedItem")[:200])
        him = foe(c, 0, 20)
        if him:
            c.look_at(him); time.sleep(.4)
            c.film("the compass shines, and as he uses it a bolt leaps from his hand to the husk twenty blocks off and lightning comes down on it", 3, lambda c: (time.sleep(.6), c.use()), every=60)
            now = again(c, him)
            c.check("the let-go storm hurt the husk and emptied the compass", now and now["hp"] < him["hp"] - 4 and not full(), now)
        # the lens burns whoever is looked at for three seconds
        give(c, "jaymospowers:guardians_gaze_lens")
        him = again(c, him) or foe(c, 0, 12)

        def gaze(c):
            crew.call("mouse", button="right", action="down")
            end = time.time() + 4.2
            while time.time() < end:
                now = again(c, him)
                if now:
                    c.look_at(now)
                time.sleep(.2)
            crew.call("mouse", button="right", action="up")
        if him:
            c.look_at(him)
            c.film("he holds the lens up: a thin blue-grey beam to the husk grows thick and gold over three seconds, then burns it. Broken: no beam", 5, gaze, every=60)
            now = again(c, him)
            c.check("the lens burnt the husk", not now or now["hp"] < him["hp"] - 6, (him, now))
        # the shard steps him over the floor
        c.op("gamemode survival @s")                         # (in creative every relic is always ready)
        c.op("kill @e[type=minecraft:husk,distance=..60]")
        give(c, "jaymospowers:void_rift_shard")
        c.op(f"tp @s {x + .5} {y + 1} {z - 8.5} 0 8"); time.sleep(.5)
        was = c.state()["pos"]
        c.film("one use and he stands some ten blocks on, a dark rift closing behind him", 3, lambda c: (time.sleep(.6), c.use()), every=60)
        now = c.state()["pos"]
        c.check("the shard stepped him on along his look, onto the floor", 2 <= now[2] - was[2] <= 16.5 and abs(now[1] - was[1]) < 1, (was, now))
        c.use(); time.sleep(1)
        c.check("and not again at once", math.dist(c.state()["pos"], now) < 1.5, (now, c.state()["pos"]))
        # the diadem mends a hurt friend
        c.op("summon minecraft:wolf ~2 ~ ~2 {Tags:[\"crew_wolf\"],PersistenceRequired:1b}")
        wolf = "@e[type=minecraft:wolf,tag=crew_wolf,limit=1]"
        c.op(f"data modify entity {wolf} Owner set from entity @s UUID")
        c.op(f"attribute {wolf} minecraft:max_health base set 40"); c.op(f"data modify entity {wolf} Health set value 12f")
        life = lambda: float((re.search(r"data: (-?[\d.]+)", c.op(f"data get entity {wolf} Health")) or [0, "0"])[1])
        hurt = life()
        c.op("crewforget jaymospowers:bonds")
        give(c, "jaymospowers:tide_callers_diadem")
        nap(c)
        c.op(f"tp {wolf} ~2 ~ ~2"); c.op(f"data modify entity {wolf} Health set value 12f"); hurt = life()
        c.look(0, -30)
        c.view("front")
        c.film("the diadem goes on his brow, a ring of sea-green light runs out over the floor and the hurt wolf beside him is mended", 5, lambda c: (time.sleep(.6), c.use()), every=60)
        c.check("the diadem mended his wolf", 0 < hurt < life(), (hurt, life()))
    finally:
        crew.call("mouse", button="right", action="up")
        fresh()
        take_off(c)


@scene("web-bomb-caught-and-swing-bends", prs=[4492, 4527, 4486], needs="Yank catches lit TNT and throws it back, dry web shooters load themselves, and a swing web bends round an edge and clears the floor")
def web_tricks(c):
    c.stage(size=40); clean(c); c.hearts()
    x, y, z = c.centre
    c.op("power set @s web"); c.op("power level @s 4"); time.sleep(1)
    wrists = lambda: attached(c, "jaymospowers:web_shooters")
    try:
        # the shooters, dry, load themselves
        give(c, "jaymospowers:web_shooter[jaymospowers:web_shooter_load={main:0,off:0}]")
        c.look(0, -30); c.use(250)
        c.until(lambda: "main" in wrists(), 6)
        c.op("gamemode survival @s")
        c.op("give @s jaymospowers:web_cartridge 3")
        left = lambda: sum(int(n or 1) for n in re.findall(r"web_cartridge(?: x(\d+))?", str(c.state().get("bag"))))
        c.until(lambda: left() == 3, 5)
        c.look(0, 0); c.key(V, 120)
        c.check("a dry shooter takes a cartridge from the pack as he fires", c.until(lambda: re.search(r"main: ?[1-9]", wrists()), 5), (wrists(), left()))
        c.op("gamemode creative @s")
        # a bomb comes at him
        c.op("effect give @s minecraft:resistance 120 4 true")
        tnt = lambda: (c.near("minecraft:tnt", 90) or [None])[0]
        path = []

        def caught(c):
            c.op("summon minecraft:tnt ~ ~3 ~11 {fuse:140,Motion:[0.0d,0.25d,-0.1d]}")
            c.until(tnt, 3, .05)
            for _ in range(4):
                if tnt():
                    c.look_at(tnt()); c.key(B, 60)
                if c.until(lambda: tnt() and tnt()["dist"] < 4, .8, .05):
                    break
            c.look(0, -5)
            end = time.time() + 2.5
            while time.time() < end:
                if tnt():
                    path.append((round(tnt()["dist"], 1), round(tnt()["pos"][2] - z, 1)))
                time.sleep(.05)
        c.view("first")
        c.film("lit TNT flies at him; a web catches it, swings it once round him on the end of the line, and throws it back the way he looks, where it goes off. Broken: the web passes it by, or it bursts on him",
               6, caught, every=60)
        near = [i for i, p in enumerate(path) if p[0] < 4]
        c.check("the web had it beside him, then flung it far off", near and max(p[1] for p in path[near[0]:]) > 14, path[::4])
        c.op("kill @e[type=minecraft:tnt]")
        # a swing under a roof, past a beam the line has to bend round
        c.op(f"fill {x - 3} {y} {z - 16} {x + 3} {y} {z + 26} minecraft:smooth_stone")
        fill(c, x - 4, y + 18, z + 2, x + 4, y + 18, z + 7, "minecraft:stone_bricks")
        # (high on the line, which draws itself in to keep his feet up: lower down he'd swing into the beam himself)
        fill(c, x - 4, y + 14, z + 7, x + 4, y + 14, z + 8, "minecraft:dark_oak_planks")
        c.op(f"fill {x - 1} {y + 8} {z - 9} {x + 1} {y + 8} {z - 9} minecraft:stone_bricks")
        c.op(f"tp @s {x + .5} {y + 9} {z - 8.5} 0 -38"); time.sleep(1)
        way = []

        def swing(c):
            c.look_at((x + .5, y + 18, z + 5.5)); time.sleep(.3)
            c.hold("key.forward"); c.key(JUMP, 80); time.sleep(.2)
            c.hold(R)
            end = time.time() + 4
            while time.time() < end:
                s = c.state()
                way.append((round(s["pos"][2] - z, 1), round(s["pos"][1] - y - 1, 1), s["ground"]))
                time.sleep(.05)
            c.let_go(R); c.let_go("key.forward")
        c.hud(False); c.view("behind")
        c.film("from behind: he swings on a web from the roof, just clear of the floor, and as he comes out past the dark wooden beam the web bends over the beam's edge and whips him up round it. "
               "Broken: the web goes straight through the beam, or his feet drag on the floor", 7, swing, every=50)
        air = [p for p in way if not p[2]]
        c.check("he swung out under the roof and past the beam", air and max(p[0] for p in air) > 8.5, way[::5])
        low = [p for p in way if -6 < p[0] < 8]
        c.check("his feet never touched the floor on the way through", low and not any(p[2] for p in low) and min(p[1] for p in low) > 0, low[::4])
    finally:
        for name in (R, B, V, "key.forward"):
            c.let_go(name)
        c.op("gamemode creative @s")
        c.op("crewforget jaymospowers:web_shooters")
        c.hud(True)


# ---- nanites (their own keys have no key until the player gives them one, so they're picked on the ] wheel)
NANITES_SLOT = "34"                     # (ActionWheelScreen.NANITES)
SCREEN = "instance.gui.screen."


def slots(c):
    """What the nanites' own wheel offers now, clockwise from the top."""
    return re.findall(r"Slot\[name=(.*?), does=", peek("net.minecraft.client.Minecraft", SCREEN + "slots"))


def nanites(c, name, see=None):
    """Hold ], the nanites' wheel (by way of the first wheel's Powers ring), this pick, and the Wheel pick key to do it."""
    wheel = lambda: crew.call("screen").get("screen", "none")
    done = False
    c.hold("key.jaymospowers.sit")
    try:
        c.until(lambda: "ActionWheelScreen" in wheel() or "PowerWheel" in wheel(), 10, .2)
        if "ActionWheelScreen" in wheel():
            c.key("key.keyboard.tab"); time.sleep(.6)
            w, h = c.screen()["size"]
            for a in range(0, 360, 20):
                crew.call("cursor", x=w / 2 + 70 * math.sin(math.radians(a)), y=h / 2 - 70 * math.cos(math.radians(a)))
                if c.until(lambda: peek("net.minecraft.client.Minecraft", SCREEN + "selected") == NANITES_SLOT, .4, .1):
                    crew.call("mouse", button="left")
                    break
            c.until(lambda: "PowerWheel" in wheel(), 5, .2)
        c.let_go("key.jaymospowers.sit")
        time.sleep(.4)
        there = slots(c)
        if name in there:
            w, h = c.screen()["size"]
            # (the list as read is cut short, so how many picks there are isn't known: turn until the wheel points at this one)
            for a in range(0, 360, 8):
                crew.call("cursor", x=w / 2 + 60 * math.sin(math.radians(a)), y=h / 2 - 60 * math.cos(math.radians(a)))
                if c.until(lambda: peek("net.minecraft.client.Minecraft", SCREEN + "hovered") == str(there.index(name)), .4, .1):
                    break
            time.sleep(.3)
            if see:
                c.shot(see)
            crew.call("mouse", button="left")
            done = c.until(lambda: wheel() == "none", 5, .2)
        return c.check(f"the nanites' wheel offers {name}", done, there)
    finally:
        c.let_go("key.jaymospowers.sit")
        c.close()


def go(c):
    c.key("key.jaymospowers.wheel_pick", 150)


def form(c):
    m = re.search(r"form: ?(\d+)", attached(c, "jaymosnanites:state"))
    return int(m[1]) if m else 0                # (NanoForm's place in its list; not saved while it's the body)


LEGS, SWARM, RISEN, PLATFORM = 6, 8, 14, 15


def with_nanites(scene_):
    """Nanites in him with everything open, and back to a new host's own body after."""
    @functools.wraps(scene_)
    def play(c):
        c.stage(size=32); clean(c)
        c.op("nanites max @s"); time.sleep(.5)
        try:
            scene_(c)
        finally:
            for name in (JUMP, SNEAK, "key.forward", "key.attack", "key.use", "key.sprint"):
                c.let_go(name)
            c.op("nanites reset @s")
            c.op("crewforget jaymosnanites:state jaymosnanites:back_legs_out jaymosnanites:back_legs_all_out jaymosnanites:unbound jaymosnanites:unbound_rested")
            c.op("gamemode creative @s")
            c.view("first"); c.hud(True)
    return play


@scene("nanite-legs-tail-and-six-legs", prs=[3097, 3110, 3113, 3027], needs="The legs form's tail of loose cubes, rising on six legs, and climbing a wall on them")
@with_nanites
def nanite_legs(c):
    x, y, z = c.centre
    fill(c, x - 4, y + 1, z + 9, x + 4, y + 9, z + 10, "minecraft:stone_bricks")
    if not nanites(c, "Nanite legs", "the nanites' wheel: a ring of pictures, the one pointed at named with what it does; nothing runs over the edge"):
        return
    c.hud(False); c.look(0, 0); c.view("front")
    c.film("seen from the front: his own legs come apart into small cubes that flow into one hanging tail below the waist, thick at the hips, thin at the tip, in his trousers' colours with a violet glow between. "
           "Broken: no lower half at all, or his plain legs", 4, lambda c: (time.sleep(.5), go(c)), every=60)
    c.check("he is in the legs form", c.until(lambda: form(c) == LEGS, 5), form(c))
    c.view("behind")
    c.film("the tail trails behind him as he goes and sheds cubes from its tip", 3, lambda c: c.key("key.forward", 1300), every=60)
    c.view("first"); c.hud(True)
    low = c.state()["pos"][1]
    if not nanites(c, "Rise up"):
        return
    c.hud(False); c.view("front")
    c.film("the tail splits into six streams of cubes that reach out and plant on the floor round him, and lift him two blocks up. Broken: he floats with no legs under him", 4,
           lambda c: (time.sleep(.5), go(c)), every=60)
    high = c.state()["pos"][1]
    c.check("he stands up on the six legs", form(c) == RISEN and high > low + 1.2, (form(c), low, high))
    c.view("behind"); c.look(0, -10)
    tops = []

    def climb(c):
        c.hold("key.forward")
        end = time.time() + 7
        while time.time() < end:
            tops.append(round(c.state()["pos"][1] - y - 1, 1))
            time.sleep(.3)
        c.let_go("key.forward")
    c.film("he walks on the six legs to the brick wall and up it, the legs' tips stepping from hold to hold on the bricks. Broken: he stops at its foot, or the legs hang in the air", 8, climb, every=60)
    c.check("the six legs climbed the wall", tops and max(tops) > 5, tops[::3])


@scene("nanite-four-back-legs", prs=[3540, 3553], needs="Four legs out of his back: they stand round him, strike beside him, and spare him a fall")
@in_survival
@with_nanites
def back_legs(c):
    x, y, z = c.centre
    c.op("gamemode survival @s")
    if not nanites(c, "Four legs out"):
        return
    c.hud(False); c.look(0, 0); c.view("behind")
    c.film("seen from behind: a small dark block between his shoulders, and out of it four pointed legs pour, harden from the root to the tip and plant on the floor round him. "
           "Broken: legs out of his stomach, or standing on nothing", 4, lambda c: (time.sleep(.5), go(c)), every=60)
    c.check("the four legs are out", c.until(lambda: form(c) == LEGS and "Four legs in" in offers(c), 6), form(c))
    c.view("first")
    him = foe(c, 0, 3, hp=200, still=True, hits=0)
    c.op("item replace entity @s weapon.mainhand with minecraft:stick")
    if him:
        c.look_at(him); time.sleep(.5)
        c.op("crewblows on")
        c.view("behind")
        c.film("he hits the husk, and a beat after it two of the legs stab it from either side of him", 3, lambda c: (time.sleep(.5), c.attack()), every=50)
        blows = c.op("crewblows read")
        mine = re.findall(rf" {him['id']} took \S+ ([\d.]+)", blows)
        c.check("two legs struck after his own blow", len(mine) >= 3, blows[:500])
        c.view("first")
    c.op("kill @e[type=minecraft:husk,distance=..40]")
    c.hearts()
    c.op("tp @s ~ ~18 ~"); time.sleep(.3)
    c.until(lambda: c.state()["ground"], 8, .1); time.sleep(.5)
    c.check("a fall of eighteen blocks with the legs out costs nothing", c.state()["ground"] and health(c) >= 20, c.state().get("health"))


def offers(c):
    """What the nanites' wheel says, opened and shut again."""
    c.hold("key.jaymospowers.sit")
    up = c.until(lambda: "PowerWheel" in crew.call("screen").get("screen", ""), 5, .2)
    c.let_go("key.jaymospowers.sit")
    there = slots(c) if up else []
    c.close()
    return there


@scene("nanite-platform-and-form-to-form", prs=[3992], needs="Straight from the scout swarm to the building platform: it rises, slides with a passenger, and comes in softly")
@with_nanites
def platform(c):
    x, y, z = c.centre
    c.op(f"tp @s {x + .5} {y + 1} {z - 6.5} 0 0")
    if not nanites(c, "Scout swarm"):
        return
    c.hud(False); c.view("behind")
    c.film("he comes apart into a flying cloud of cubes", 3, lambda c: (time.sleep(.5), go(c)), every=60)
    c.check("he is the swarm", c.until(lambda: form(c) == SWARM, 5), form(c))
    c.look(0, 0)
    c.key(JUMP, 700); time.sleep(.5)
    c.hud(True)
    if not nanites(c, "Building platform"):
        return
    c.hud(False)
    c.film("the cloud turns straight into him again, standing on a flat pad of nine dark blocks in the air, with no moment as himself on the floor", 3, lambda c: (time.sleep(.5), go(c)), every=60)
    if not c.check("straight from the swarm to the platform", c.until(lambda: form(c) == PLATFORM, 5), form(c)):
        return
    under = lambda p: yes(c, f"block {math.floor(p[0])} {math.floor(p[1] - .5)} {math.floor(p[2])} jaymosnanites:nanite_block")
    a = c.state()["pos"]
    c.check("its blocks are under him", under(a), a)
    c.op('summon minecraft:pig ~1 ~0.1 ~ {NoAI:0b,PersistenceRequired:1b,Tags:["crew_rider"]}')
    c.key(JUMP, 1600); time.sleep(.5)
    b = c.state()["pos"]
    c.check("holding Jump raised it", b[1] >= a[1] + 1 and under(b), (a, b))

    def slide(c):
        for _ in range(3):
            c.key("key.forward", 60); time.sleep(.12); c.key("key.forward", 60); time.sleep(1)
    c.film("the pad slides ahead a block at a time with him and the pig on it. Broken: the pig is left in the air, or blocks stay behind in a trail", 5, slide, every=60)
    d = c.state()["pos"]
    pig = c.near("minecraft:pig")
    c.check("two taps forward slid it on", d[2] >= b[2] + 1 and under(d), (b, d))
    c.check("the pig rode along", pig and pig[0]["dist"] < 3, pig)
    c.key(JUMP, 60); time.sleep(.12); c.key(JUMP, 60)
    c.until(lambda: form(c) != PLATFORM and c.state()["ground"], 8)
    left = c.op(f"execute as @s run fill {math.floor(d[0]) - 6} {math.floor(d[1]) - 4} {math.floor(d[2]) - 6} {math.floor(d[0]) + 6} {math.floor(d[1]) + 2} {math.floor(d[2]) + 6} minecraft:air replace jaymosnanites:nanite_block")
    c.check("two jumps took it in, and no block of it was left behind", form(c) != PLATFORM and not re.search(r"[1-9]\d* block", left), (form(c), left))


@scene("nanite-unbound", prs=[3983], needs="The Unbound: the swarm's ultimate gathers, streams cubes, dives through foes, and splits in three")
@with_nanites
def unbound(c):
    x, y, z = c.centre
    c.op(f"tp @s {x + .5} {y + 1} {z - 9.5} 0 0")
    if not nanites(c, "Scout swarm"):
        return
    go(c)
    c.check("he is the swarm", c.until(lambda: form(c) == SWARM, 6), form(c))
    c.key(JUMP, 300)
    him = foe(c, 0, 6, hp=300, still=True)
    # (Back and C)
    c.hold("key.back"); time.sleep(.2)
    c.film("a short film: the small cloud swells into a huge one of cubes round a glowing core. Broken: the picture stays black, or only the small swarm is there", 7, lambda c: c.key(C, 200), every=80)
    c.let_go("key.back")
    c.calm()
    live = lambda: peek("net.minecraft.client.Minecraft", "instance.player.dimensions")
    if not c.check("he is The Unbound: nearly two blocks wide", c.until(lambda: "1.8" in live(), 6), live()):
        return
    him = him and again(c, him, 60)
    if him:
        c.look_at(him); time.sleep(.3)
        c.hud(False)
        c.film("holding attack, a stream of dark cubes flies from the cloud at the husk", 3, lambda c: c.attack(2200), every=60)
        hit = again(c, him, 60)
        c.check("the stream hurts the husk", hit and hit["hp"] <= him["hp"] - 10, (him["hp"], hit))
        c.look_at(hit or him); time.sleep(.3)
        before = c.state()["pos"]
        c.film("one tap of use: the whole cloud dives through the husk", 3, lambda c: (time.sleep(.3), c.use(90)), every=50)
        dived = again(c, him, 60)
        c.check("the dive went through it for a hard blow", dived and hit and dived["hp"] <= hit["hp"] - 15, (hit, dived))
        c.check("and carried him on", math.dist(before, c.state()["pos"]) > 5, (before, c.state()["pos"]))
    c.film("C again: one cloud becomes three smaller ones, and two dart at the husk on their own", 5, lambda c: (time.sleep(.3), c.key(C, 150)), every=60)
    c.check("it split: his own third is smaller", "1.2" in live(), live())


# ---- getting about, and throwing things
@scene("bullet-jump-and-out-of-the-water", prs=[3424, 4419, 3170], needs="Sneak and Jump shoots off low and fast, wind's flight starts in the water, and a swimmer pulls up onto a jetty")
@in_survival
def bullet(c):
    c.stage(size=40); clean(c); c.hearts()
    x, y, z = c.centre
    c.op("power set @s wind"); c.op("power level @s 4"); time.sleep(1)
    c.op("gamemode survival @s")
    c.op("effect give @s minecraft:resistance 200 4 true"); c.op("effect give @s minecraft:saturation 200 0 true")

    def leap(bullet):
        """How far on he comes down, and how soon."""
        c.op(f"tp @s {x + .5} {y + 1} {z - 15.5} 0 0"); time.sleep(.8)
        if bullet:
            c.hold(SNEAK); time.sleep(.25)
        c.key(JUMP, 100)
        if bullet:
            c.let_go(SNEAK)
        far = []
        end = time.time() + 2.5
        while time.time() < end:
            s = c.state()
            far.append((round(s["pos"][2] - z + 15.5, 1), round(s["pos"][1] - y - 1, 1)))
            time.sleep(.08)
        return far
    c.view("behind"); c.hud(False)
    plain = leap(False)
    shot = []
    c.film("from behind, standing still: Sneak held and Jump; he shoots off low along his look like a dart, arms swept back, and lands in a crouch. Broken: a plain jump straight up", 4,
           lambda c: shot.extend(leap(True)), every=50)
    c.check("Sneak and Jump shot him forward", shot and max(p[0] for p in shot) > 6 and max(p[0] for p in plain) < 2, (plain[-1:], shot[::4]))
    c.check("and low, not up", shot and max(p[1] for p in shot) < 4, max(p[1] for p in shot) if shot else None)
    # a pool four deep, a jetty a block over the water at its far side
    c.op(f"fill {x - 5} {y - 4} {z - 3} {x + 5} {y} {z + 9} minecraft:smooth_stone")
    c.op(f"fill {x - 4} {y - 3} {z - 2} {x + 4} {y} {z + 8} minecraft:water")
    fill(c, x - 4, y + 1, z + 6, x + 4, y + 1, z + 8, "minecraft:oak_planks")
    c.op(f"tp @s {x + .5} {y} {z + 1.5} 0 0"); time.sleep(1)
    wet = yes(c, "entity @s[nbt={OnGround:0b}]")
    up = []

    def out(c):
        c.hold(JUMP); time.sleep(.8)
        c.hold("key.forward")
        up.append(c.until(lambda: c.state()["pos"][1] >= y + 1.9 and c.state()["ground"] and c.state()["pos"], 6, .1))
        c.let_go("key.forward"); c.let_go(JUMP)
    c.film("he swims up to the jetty, catches its edge with both hands and pulls himself up onto the planks. Broken: he bobs against it for ever", 8, out, every=60)
    c.check("out of the water onto the jetty", wet and up[-1], (wet, up, c.state()["pos"]))
    c.op(f"tp @s {x + .5} {y - 2} {z + 1.5} 0 -60"); time.sleep(1)

    def rise(c):
        c.key(R, 200)
        c.hold(JUMP); time.sleep(2.5); c.let_go(JUMP)                # (a flight starts in a hover, where Jump climbs)
    c.film("from under the water he takes off on the wind, out of the pool in a spray and on up. Broken: he stays in the water", 4, rise, every=60)
    c.check("the wind carried him up out of the water", c.state()["pos"][1] > y + 5, c.state()["pos"])
    for name in (JUMP, "key.forward"):
        c.let_go(name)
    c.hud(True)


@scene("ladder-pace-and-wall-grab", prs=[3002, 3242], needs="Ladders at the game's own pace, slower with Sneak, faster with Sprint; and Space in mid-air takes hold of a wall")
@in_survival
def ladders(c):
    c.stage(); clean(c)
    x, y, z = c.centre
    c.op("gamemode survival @s"); c.op("effect give @s minecraft:resistance 200 4 true")
    fill(c, x - 3, y + 1, z + 3, x + 3, y + 24, z + 3, "minecraft:stone_bricks")
    c.op(f"fill {x} {y + 1} {z + 2} {x} {y + 24} {z + 2} minecraft:ladder[facing=north]")
    pace = {}

    def climb(name, held=None):
        c.op(f"tp @s {x + .5} {y + 1} {z + 2.4} 0 0"); time.sleep(.8)
        c.hold("key.forward"); time.sleep(.3)
        if held:
            c.hold(held)
        time.sleep(1)
        a, at = c.state()["pos"][1], time.time()
        time.sleep(1.5)
        b, bt = c.state()["pos"][1], time.time()
        for k in (held, "key.forward"):
            if k:
                c.let_go(k)
        pace[name] = round((b - a) / max(bt - at, .1), 2)
    climb("plain"); climb("sprint", "key.sprint")
    c.film("crouched on a ladder he climbs it slowly and evenly, hand over hand. Broken: he shoots up it at once", 4, lambda c: climb("sneak", SNEAK), every=60)
    c.check("a ladder is climbed at about the game's own pace, two to three and a half blocks a second", 1.8 < pace["plain"] < 3.8, pace)
    c.check("Sprint is faster and Sneak is slower", pace["sprint"] > pace["plain"] * 1.2 and pace["sneak"] < pace["plain"] * .85, pace)
    # the bare bricks beside it, from the air
    moves = lambda: peek("net.minecraft.client.Minecraft", "instance.player.deltaMovement")
    held = []

    def grab(c):
        # (Jump already down as he starts to fall: a wall rushing by faster than half a block a tick can't be caught)
        c.hold(JUMP)
        c.op(f"tp @s {x + 2.5} {y + 12} {z + 2.4} 0 0")
        end = time.time() + 2.5
        while time.time() < end:
            held.append(round(c.state()["pos"][1] - y, 1))
            time.sleep(.1)
        c.let_go(JUMP)
    c.view("behind")
    c.film("falling past a wall with Jump held he takes hold of it and hangs or climbs there by his hands. Broken: he falls to the floor", 4, grab, every=60)
    c.check("he kept hold of the wall", held and held[-1] > 6, (held[::4], moves()))
    c.view("first")


@scene("thrown-slime-and-thrown-spear", prs=[3734, 3336], needs="A held Q: slime splats, slows and doesn't hurt; a spear goes in, stays in, and slows whoever it's in")
@in_survival
def throws(c):
    c.stage(); clean(c); c.hearts()
    c.op("gamemode survival @s"); c.op("effect give @s minecraft:resistance 200 4 true")
    him = foe(c, 0, 4, hp=100, still=True, speed=.23)        # (a soft thing doesn't carry far, and)  (with no speed of its own nothing could slow it)
    if not c.check("a husk to throw at", him):
        return
    body = "@e[type=minecraft:husk,name=foe,limit=1,sort=nearest]"
    c.op(f"data merge entity {body} {{NoAI:1b}}")
    quick = lambda: float((re.search(r"is ([\d.]+)", c.op(f"attribute {body} minecraft:movement_speed get")) or [0, "0"])[1])
    had = quick()
    slow = []

    def throw(c, high=1.2):
        c.look_at((him["pos"][0], him["pos"][1] + high, him["pos"][2])); time.sleep(.4)
        c.hold("key.drop"); time.sleep(1.3); c.let_go("key.drop")

    def slime(c):
        for _ in range(3):
            if not any("slime_ball" in i for i in [c.state().get("hand") or ""]):
                break
            throw(c, 1.7)
            slow.append(c.until(lambda: quick() < had * .9 and quick(), 1.5, .1))
            if slow[-1]:
                break
    give(c, "minecraft:slime_ball")
    c.op("item replace entity @s hotbar.0 with minecraft:slime_ball 3"); c.key("key.hotbar.1")
    c.film("held and let go, a slimeball flies at the husk and bursts on it in green drops. Broken: it drops as an item, or bounces off", 8, slime, every=60)
    now = again(c, him)
    c.check("the slime slowed it", any(slow), (had, slow))
    c.check("and did it no harm", now and now["hp"] >= him["hp"], now)
    c.op("item replace entity @s hotbar.0 with minecraft:iron_spear")
    stuck = lambda: "iron_spear" in c.op(f'data get entity {body} "fabric:attachments"."jaymospowers:lodged"')
    before = (again(c, him) or him)["hp"]
    c.film("the spear thrown the same way goes into the husk and stays sticking out of it. Broken: it falls off it to the floor, or hangs in the air beside it", 4, throw, every=60)
    c.check("the spear is stuck in it", c.until(stuck, 3), c.op(f'data get entity {body} "fabric:attachments"')[:300])
    now = again(c, him)
    c.check("it was hurt", now and now["hp"] < before, (before, now))
    c.look_at(now or him)
    c.op(f"tp @s {him['pos'][0]} {him['pos'][1]} {him['pos'][2] - 2.5} 0 10"); c.hud(False)
    c.shot("the spear stuck in the husk from near: its point is in the body, the shaft sticks out")
    c.hud(True)


# ---- other places, and who lives there
@scene("farwatch-hold", prs=[4501, 4504, 4505, 4506], needs="The Farwatch's hold: its hall and people, the front desk's light on the floor, a lift, and a lamp in the Well that says whose it is")
def farwatch(c):
    base = 128                              # (HoldLand.BASE)
    c.op("farwatch hold")
    try:
        if not c.check("he stands in the hold", c.until(lambda: "farwatch_hold" in c.state()["world"], 20), c.state()["world"]):
            return
        c.until(lambda: c.state()["ground"], 15); c.calm()
        c.hud(False)
        c.film("the bay: a great dark hall open to space, four round pads on its floor, people about. Broken: holes in the floor, walls that end in nothing", 5, lambda c: turn(c, 150, -5))
        c.op(f"tp @s 0.5 {base + 1} -106.5 180 0"); time.sleep(3)
        c.until(lambda: c.state()["ground"], 10)
        folk = lambda: c.near("mca:", 48)
        c.check("there are people in the Long Hall", c.until(lambda: len(folk()) >= 5, 30), len(folk()))
        turn(c, 0, -5)
        c.film("the Long Hall: rows of desks with clerks at them, three storeys of offices over them, lamps lit", 4)
        c.hud(True)
        # the front desk is the row at z -104, two to seven blocks either side of the middle
        c.op(f"tp @s 3.5 {base + 1} -106.5 0 20"); time.sleep(.6)
        c.look_at((3.5, base + 1.6, -103.6)); time.sleep(.5); c.use()
        menu = lambda: "HoldScreen" in c.screen()["screen"]
        if c.check("the desk asks where to", c.until(menu, 8), (c.state().get("aim"), c.screen().get("screen"))):
            c.shot("the front desk's list: nineteen places, a row each, none cut off")
            w, h = c.screen()["size"]
            rows = 19                       # (HoldWays.Place, as HoldScreen lays them out)
            row = max(11, min(16, (h - 38) // rows)); top = max(4, (h - 30 - row * rows) // 2)
            crew.call("mouse", button="left", x=w / 2, y=top + 22 + row * 2 + row / 2)
            c.check("it says to follow the light to the table", c.until(lambda: "hold.jaymospowers.follow" in peek("net.minecraft.client.Minecraft", "instance.gui.hud.overlayMessageString"), 5),
                    peek("net.minecraft.client.Minecraft", "instance.gui.hud.overlayMessageString"))
            c.film("a line of light runs along the floor from his feet round the desk and off down the hall", 4, lambda c: (c.look(0, 35), time.sleep(1)))
        c.close()
        # a lift, on the floor of the Well
        c.op(f"tp @s 26.5 {base + 1} -25.5 45 0")
        up = c.until(menu, 10)
        if c.check("stepping into the lift asks for a floor", up, c.screen().get("screen")):
            c.shot("the lift's list of thirteen floors, this one in gold")
            w, h = c.screen()["size"]
            row = max(11, min(16, (h - 38) // 13)); top = max(4, (h - 30 - row * 13) // 2)
            crew.call("mouse", button="left", x=w / 2, y=top + 22 + row * 2 + row / 2)
            # (from the top: the keep, the garden's stair, the sick bay, 27 up)
            c.check("it took him up to the sick bay's floor", c.until(lambda: abs(c.state()["pos"][1] - base - 28) < 1.5, 12), c.state()["pos"])
        c.close()
    finally:
        c.close()
        c.hud(True)
        c.op("execute in minecraft:overworld run tp @s 0 200 0")
        time.sleep(1)


@scene("reef-king-plate-and-blade", prs=[4447, 4577], needs="The Reef King: steel slides off his black plate, a Star Piece in hand cracks it, and his shadow blades are marked in white first")
@in_survival
def reef_king(c):
    c.stage(size=40); clean(c); c.hearts()
    c.op("gamemode survival @s"); c.op("effect give @s minecraft:resistance 300 4 true")
    king = lambda: next(iter(c.near("minecraft:vindicator", 60)), None)
    try:
        c.look(0, 0)
        c.hud(False)
        c.film("a black burst ten blocks ahead and the Reef King stands there: taller than a man, all in glossy black, a black blade in his hand. Broken: a plain grey vindicator with an axe", 5,
               lambda c: (time.sleep(.5), c.op("powerdebug xenoform reef king")))
        first = c.until(king, 5)
        if not c.check("he has risen, with hundreds of health (less for each one of his kind beaten in this world)", first and first["hp"] and first["hp"] > 400, first):
            return
        c.hud(True)

        def strike(item):
            """What one full blow with this takes off him."""
            c.op(f"item replace entity @s weapon.mainhand with {item}")
            for _ in range(6):
                him = king()
                if not him:
                    return 0
                if him["dist"] > 2.8:
                    c.op(f"execute at @e[type=minecraft:vindicator,distance=..60,limit=1,sort=nearest] run tp @s ^ ^ ^2.4 facing entity @e[type=minecraft:vindicator,distance=..60,limit=1,sort=nearest]")
                    time.sleep(.4)
                him = king() or him
                c.look_at(him); time.sleep(.7)
                was = (king() or him)["hp"]
                c.attack(60); time.sleep(.5)
                now = king()
                if now and now["hp"] < was:
                    return round(was - now["hp"], 1)
            return 0
        resist = lambda: yes(c, 'entity @e[type=minecraft:vindicator,distance=..60,nbt={active_effects:[{id:"minecraft:resistance"}]}]')
        c.check("his plate is on", c.until(resist, 6))
        steel = strike("minecraft:netherite_sword")
        plated = resist()
        star = []
        c.film("a blow with a Star Piece in hand: the black plate bursts off him in shards with a ring of orange light, and his bar turns from white to red. Broken: nothing breaks", 7,
               lambda c: star.append(strike("jaymospowers:star_piece")), every=60)
        c.check("a sword left the plate on, the Star Piece cracked it", plated and not resist(), (plated, resist()))
        open_ = strike("minecraft:netherite_sword")
        c.check("the same sword bites deeper with the plate off", open_ > steel * 1.5, (steel, star, open_))
        c.view("behind"); c.hud(False)
        c.film("he fights: a white mark on the ground first, then a sword swept round him, an axe he leaps with, or a whip that hauls. Broken: blows with no mark, or a blade that hangs in the air", 12, every=80)
        c.check("no totem on him", yes(c, "entity @e[type=minecraft:vindicator,distance=..80]") and not yes(c, 'entity @e[type=minecraft:vindicator,distance=..80,nbt={equipment:{offhand:{id:"minecraft:totem_of_undying"}}}]'))
    finally:
        c.op("kill @e[type=minecraft:vindicator,distance=..120]")
        c.hud(True)


def in_world(c, name):
    return name in c.state()["world"]


def back_home(c):
    """Out of wherever a scene went, onto the Overworld again."""
    c.close()
    c.hud(True)
    c.op("gamemode creative @s")
    c.op("execute in minecraft:overworld run tp @s 0 200 0")
    c.until(lambda: in_world(c, "overworld"), 20)
    c.view("first")


@scene("falling-world-overhead", prs=[4167, 4168, 4200, 4201], needs="A world falling on home: it fills the sky, light things float, you weigh less, and pushed away it all comes down")
@in_survival
def falling_world(c):
    c.stage(size=40); clean(c)
    x, y, z = c.centre
    pull = lambda: float((re.search(r"is ([\d.]+)", c.op("attribute @s minecraft:gravity get")) or [0, "0"])[1])
    own = pull()
    c.op("incursion stop")
    try:
        said = c.op("incursion start home living")
        c.check("a world is on its way", "is falling on home" in said, said)
        # the third day: things and small animals go up, and he is lighter
        c.op("incursion near 70"); time.sleep(1)
        c.op("gamemode survival @s"); c.op("effect give @s minecraft:resistance 200 4 true")
        c.op('summon minecraft:item ~2 ~0.2 ~5 {Item:{id:"minecraft:feather",count:1},PickupDelay:32767,Tags:["crew_light"]}')
        c.op('summon minecraft:chicken ~-2 ~ ~5 {PersistenceRequired:1b,Tags:["crew_light"]}')
        c.op('summon minecraft:cow ~-5 ~ ~7 {PersistenceRequired:1b,Tags:["crew_heavy"]}')
        high = lambda kind: max([m["pos"][1] - y - 1 for m in c.near(kind, 40)] or [-1])
        c.look(0, -12); c.hud(False)
        c.film("under a falling world: a feather and a chicken drift up off the floor and hang at about a man's height and over; the cow keeps its feet. Broken: nothing floats, or the cow does too", 10,
               lambda c: c.until(lambda: high("minecraft:item") > .8 and high("minecraft:chicken") > .5, 9, .5), every=100)
        c.check("the feather and the chicken are up, the cow is not", high("minecraft:item") > .8 and high("minecraft:chicken") > .5 and high("minecraft:cow") < .6,
                (high("minecraft:item"), high("minecraft:chicken"), high("minecraft:cow")))
        c.check("he is lighter by a third or so", c.until(lambda: pull() < own * .85, 5), (own, pull()))
        # the last day's sky
        c.op("incursion near 88"); time.sleep(1)
        for pitch in (-75, -35):
            turn(c, 0, pitch); time.sleep(1)
            c.shot(f"looking up {-pitch} degrees: another world with its own lands and seas and lit cities fills much of a red sky. Broken: a flat square, a black hole, or an ordinary blue sky")
        c.op("incursion push")
        c.film("it has been pushed away: the world overhead draws off and what was floating comes down gently", 6, every=120)
        c.check("nothing is falling any more", "Nothing is falling" in c.op("incursion status"), c.op("incursion status"))
        skip(c, 900)
        c.check("his own weight is back, and the chicken is on the floor", c.until(lambda: abs(pull() - own) < .002 and high("minecraft:chicken") < .6, 10), (own, pull(), high("minecraft:chicken")))
    finally:
        c.op("incursion stop"); c.op("incursion restore")
        c.op("kill @e[tag=crew_light,distance=..80]"); c.op("kill @e[tag=crew_heavy,distance=..80]")
        c.op("gamemode creative @s"); c.hud(True)


@scene("doors-to-the-hush-and-the-spared", prs=[4393, 4439], needs="A door between worlds opens in front of him and lets him through, to the Hush and to the Spared")
def other_overworlds(c):
    try:
        for name, world, look in (("hush", "jaymospowers:hush", "the Hush: home's own hills and rivers with no house or road, great old trees with moss round them"),
                                  ("spared", "jaymoskingdoms:spared", "the Spared: another Overworld under its own sky")):
            c.stage()
            x, y, z = c.centre
            c.op(f"tp @s {x + .5} {y + 1} {z + .5} 0 0"); time.sleep(.5)
            c.op(f"otherworld {name}")
            c.hud(False)
            c.film("a tall lit doorway stands open two blocks ahead. Broken: nothing, a flat square of one colour, or its frame sunk in the floor", 4)

            def through(c):
                c.hold("key.forward")
                c.until(lambda: in_world(c, world), 15, .3)
                c.let_go("key.forward")
            # (the far side is looked for first, so he may have to stand at it a moment)
            c.film("he walks into the doorway and comes out on another world's ground", 12, through, every=100)
            if not c.check(f"he went through to {world}", in_world(c, world), c.state()["world"]):
                continue
            c.until(lambda: c.state()["ground"], 15); c.calm()
            s = c.state()
            c.check("he stands on solid ground, not in rock or water", s["ground"] and not yes(c, f"block ~ ~1 ~ minecraft:water") and yes(c, "block ~ ~1 ~ #minecraft:air"), s["pos"])
            turn(c, 0, -5); time.sleep(3)
            c.film(look + ". Broken: a void, a blank sky, or land in square steps", 5, lambda c: (turn(c, 120, 0), time.sleep(2), turn(c, 240, 0)))
            back_home(c)
    finally:
        c.let_go("key.forward")
        back_home(c)


def visit(c, command, world, label):
    """Goes there, waits for the ground, looks round it, and checks that it is a place."""
    c.op(command)
    if not c.check(f"{command}: he is there", c.until(lambda: in_world(c, world), 25), c.state()["world"]):
        return
    c.calm()
    # (new land can take a slow machine longer to make than the game waits for it, and then he falls through where it will be: sent again)
    firm = lambda: c.state()["ground"] and c.state().get("biome") != "minecraft:plains"
    for _ in range(4):
        if c.until(firm, 20):
            break
        c.op(command)
    c.check("he comes down on ground of its own", firm(), (c.state()["pos"], c.state().get("biome")))
    time.sleep(2)
    c.op("effect give @s minecraft:resistance 60 4 true")

    def round_(c):
        for yaw in (0, 110, 230):
            turn(c, yaw, -5); time.sleep(1.5)
    c.hud(False)
    c.film(label, 6, round_, every=100)
    c.hud(True)
    return c.state()


@scene("new-worlds-by-their-own-look", prs=[4478, 4479, 4491], needs="Five of the new worlds: mushrooms, crystals, honey, a gas giant's islands and the living world, each with its own ground and sky")
def new_worlds(c):
    was = []
    try:
        for key, look in (("morelight", "Morelight: a land of giant mushrooms"), ("shardholm", "Shardholm: crystals as tall as towers"), ("hivemere", "Hivemere: all honeycomb and honey"),
                          ("old_thunder", "Old Thunder, a gas giant: islands afloat in streaming wind, no ground under them"), ("ommer", "Ommer, the living world: skin, hair and flesh for land")):
            s = visit(c, f"uncharted go {key}", "outer_worlds", look + ". Broken: bare stone everywhere, purple and black squares, a wall where the land stops, or home's own sky")
            if s:
                was.append((key, s.get("biome")))
        c.check("each of them has a biome of its own", len(was) == 5 and len({b for _, b in was}) == 5, was)
    finally:
        back_home(c)


@scene("far-shore-and-longbone-wakes", prs=[4339, 4340, 4512], needs="The Far Shore's worlds stand, and the hill on Longbone opens its eye")
def far_shore(c):
    try:
        for key, look in (("halfday", "Halfday: a strip of evening between a burning noon and a frozen night"), ("twain", "Twain: a second land hangs upside down overhead"),
                          ("works", "The Works: halls without end, pipes and wheels still turning")):
            visit(c, f"farshore land {key}", key, look + ". Broken: a void, plain stone, or home's sky")
        s = visit(c, "farshore dig", "longbone", "Longbone: a dig among great ribs, a camp, and a hill behind it")
        if s:
            c.op("farshore dig forget"); time.sleep(1)
            quakes = c.op("farshore dig wake")
            c.check("it wakes", "Stand at" not in quakes, quakes)
            woken = lambda: peek_server(c, "com.jaymospowers.power.zfighter.farshore.wakes.LongboneDig", "eye")
            c.hud(False)
            c.film("the ground shakes, the drill stops, dust comes off the hill ahead and it opens one huge eye that looks at him. Broken: no eye, an eye with holes in it, or one that hangs off the hill", 20, every=200)
            c.check("the eye is open", c.until(lambda: woken() not in ("null", ""), 20), woken()[:200])
    finally:
        c.op("farshore dig forget")
        back_home(c)


def peek_server(c, cls, field):
    return c.op(f"crewpeek {cls} {field}").strip()


@scene("rubber-slingshot-and-parachute", prs=[4093], needs="A Rubber-folk crouches, is drawn back and flings himself along his look, then drifts down under his own canopy unhurt")
@in_survival
@of_blood("rubberfolk")
def rubber(c):
    c.stage(size=60); clean(c); c.hearts()
    x, y, z = c.centre
    c.op("gamemode survival @s")
    c.op(f"tp @s {x + .5} {y + 1} {z - 25.5} 0 -45"); time.sleep(1)
    way = []

    def fling(c):
        c.hold(SNEAK); time.sleep(3)
        c.key(JUMP, 100)
        end = time.time() + 1.2
        while time.time() < end:
            way.append(c.state()["pos"]); time.sleep(.05)
    c.view("behind"); c.hud(False)
    try:
        c.film("from behind: he crouches still, bits of slime come off him, and on Jump he is flung up and far like a shot from a sling", 6, fling, every=60)
        top = max(p[1] for p in way) if way else 0
        c.check("he was flung high and on", top > y + 7, way[::5])
        # (Sneak is down yet: with Jump it is the canopy)
        falls = []

        def chute(c):
            c.hold(SNEAK); c.hold(JUMP)
            end = time.time() + 9
            while time.time() < end and not c.state()["ground"]:
                falls.append((round(time.time(), 2), c.state()["pos"][1])); time.sleep(.15)
            c.let_go(JUMP)
        was = health(c)                                      # (what the landing of the shot before cost isn't the canopy's)
        c.hearts(); time.sleep(.5); full = health(c)
        c.op(f"tp @s {x + .5} {y + 21} {z - 12.5} 0 10")
        c.film("falling, his body is stretched flat and wide into a canopy and he drifts slowly down and on. Broken: he drops like a stone, or the shape is torn", 11, chute, every=80)
        late = falls[len(falls) // 3:]
        speed = (late[0][1] - late[-1][1]) / max(late[-1][0] - late[0][0], .1) if len(late) > 2 else 99
        c.check("he came down slowly, about three blocks a second", speed < 4.5, (round(speed, 1), falls[::6]))
        c.check("and lands unhurt", c.until(lambda: c.state()["ground"], 8) and health(c) >= full - .5, (was, full, c.state().get("health")))
    finally:
        c.let_go(JUMP); c.let_go(SNEAK)
        c.hud(True); c.op("gamemode creative @s")


# ---- the great ultimates nobody had seen yet
def god_tier(c):
    """Sneak and C held until it is full, and let go (GodTier.CHARGE)."""
    c.hold(SNEAK); time.sleep(.5)
    c.hold(C); time.sleep(3)
    c.let_go(C); time.sleep(.3); c.let_go(SNEAK)


@scene("worldmaw-deepbore-and-titan-shot", prs=[4309, 4308], needs="Gorger's Worldmaw goes under as a drill and comes up beneath its foes; Bulwark's Titan packs a stone and fires it through two of them")
def deepbore(c):
    c.stage(size=60); clean(c)
    x, y, z = c.centre
    c.op("power set @s xenoform"); time.sleep(1)
    c.op("powerdebug xenoform unlock all"); c.op("powerdebug xenoform ready")
    try:
        # the Titan first: it leaves the floor whole
        said = c.op("powerdebug xenoform form bulwark") + c.op("powerdebug xenoform ultimate on")
        c.calm()
        c.op(f"tp @s {x + .5} {y + 1} {z - 20.5} 0 0"); time.sleep(1)
        near_, far = foe(c, 0, 14, hp=300, name="near", still=True), foe(c, 0, 20, hp=300, name="far", still=True)
        c.check("he is the Titan and two husks stand in a line", near_ and far and "Done" in said, said)
        before = {m["name"]: m["hp"] for m in c.near("husk", 60)}

        def pack(c):
            c.look(0, 75); time.sleep(.5)
            c.hold(V); time.sleep(2.2)
            if near_:
                c.look_at((near_["pos"][0], near_["pos"][1] + 1, near_["pos"][2]))
            time.sleep(.5); c.let_go(V); time.sleep(1)
        c.view("behind"); c.hud(False)
        c.film("the four-armed Titan tears up the ground, presses it between its hands into one stone, and fires it through both husks at once. Broken: nothing in its hands, or a stone that stops at the first", 6, pack, every=60)
        after = {m["name"]: m["hp"] for m in c.near("husk", 60)}
        lost_ = {n: round(before[n] - after.get(n, 0)) for n in before}
        c.check("the stone went through them both, the first harder than the second", len(lost_) == 2 and lost_["near"] >= 25 and 10 <= lost_["far"] < lost_["near"], lost_)
        c.view("first")
        c.op("kill @e[type=minecraft:husk,distance=..80]")
        c.op("powerdebug xenoform ultimate off"); c.op("powerdebug xenoform revert"); c.op("powerdebug xenoform ready"); time.sleep(1)
        # the drill
        said = c.op("powerdebug xenoform form gorger") + c.op("powerdebug xenoform ultimate on")
        c.calm()
        c.op(f"tp @s {x + .5} {y + 1} {z - 20.5} 0 0"); time.sleep(1)
        start = [foe(c, dx, 28, hp=500, name=f"husk{dx}", still=True) for dx in (-2, 2)]
        c.look_at((x + .5, y + 1, z + 7.5)); time.sleep(.5)
        seen = []

        def drill(c):
            god_tier(c)
            end = time.time() + 11
            while time.time() < end:
                seen.append({m["name"]: m["hp"] for m in c.near("husk", 90)}); time.sleep(.5)
        c.hud(False); c.view("behind")
        c.film("the great maw goes down into the floor at its own feet, all is still, and a huge turning drill of earth and stone bursts up under the two husks. Broken: it only crouches, or nothing comes up", 17, drill, every=120)
        c.calm()
        left = seen[-1] if seen else {}
        c.check("the drill took a great part of both husks' health", all(start) and "Done" in said and all(500 - left.get(n, 0) >= 60 for n in ("husk-2", "husk2")), left)
        c.check("it left a hole in the floor", block(c, x, y, z + 7, "minecraft:air") or block(c, x, y, z + 8, "minecraft:air"), "floor there still")
    finally:
        c.let_go(V); c.let_go(C); c.let_go(SNEAK)
        c.op("powerdebug xenoform revert"); c.op("power clear @s")
        c.hud(True); c.view("first")


@scene("stonewings", prs=[4310], needs="Stonewings: rocks gather into wings on his back, he flies, and his dive leaves a crater")
def stonewings(c):
    c.stage(size=60); clean(c)
    x, y, z = c.centre
    c.op("power set @s gravity"); c.op("power ascend @s"); time.sleep(1)
    c.op(f"tp @s {x + .5} {y + 1} {z - 18.5} 0 0"); time.sleep(1)
    start = [foe(c, dx, 26, hp=500, name=f"husk{dx}", still=True) for dx in (-3, 3)]
    top = []

    def spread(c):
        god_tier(c)
        end = time.time() + 5
        while time.time() < end:
            top.append(c.state()["pos"][1]); time.sleep(.3)
    c.view("front"); c.hud(False)
    try:
        c.film("seen from the front: stones tear up out of the ground round him and fly together into two great wings on his back, and he rises. Broken: no wings, stones left hanging, or wings off his shoulders", 9, spread, every=80)
        c.calm()
        c.check("he is up in the air on them", top and max(top) > y + 4, top[::4])
        c.view("first")
        him = again(c, start[0], 90) if start[0] else None
        c.look_at((x + .5, y + 1, z + 7.5)); time.sleep(.5)
        c.view("behind")
        c.film("C again: he folds the wings and comes down like a meteor between the two husks; the ground heaves and a wide crater is left", 7, lambda c: (time.sleep(.5), c.key(C, 250)), every=60)
        c.calm()
        after = [again(c, s, 90) if s else None for s in start]
        c.check("the landing took a great part of their health", all(start) and all(a is None or a["hp"] <= 430 for a in after), after)
        c.check("there is a crater", block(c, x, y, z + 7, "minecraft:air") or block(c, x, y, z + 9, "minecraft:air"), him)
    finally:
        c.let_go(C); c.let_go(SNEAK)
        c.op("power clear @s")
        c.hud(True); c.view("first")


# ---- small things everybody meets
@scene("bushes-and-blows-on-a-player", prs=[3688, 3727], needs="A blow lands on a player at half, drowning at whole, and a berry bush never takes his last heart")
@in_survival
def bushes(c):
    c.stage(); clean(c); c.hearts()
    x, y, z = c.centre
    c.op("gamemode survival @s"); c.op("effect clear @s")
    c.op("effect give @s minecraft:instant_health 1 4 true"); time.sleep(1)
    whole = health(c)
    c.op("damage @s 8 minecraft:mob_attack"); time.sleep(.6)
    blow = whole - health(c)
    c.check("a blow of eight points took about four", 2.5 <= blow <= 4.6, (whole, blow))
    c.op("effect give @s minecraft:instant_health 1 4 true"); time.sleep(1)
    whole = health(c)
    c.op("damage @s 8 minecraft:drown"); time.sleep(.6)
    drowned = whole - health(c)
    c.check("eight points of drowning took all eight", 7 <= drowned <= 8.5, (whole, drowned))
    # a thicket, with three hearts left
    fill(c, x - 1, y, z + 2, x + 1, y, z + 12, "minecraft:grass_block")
    fill(c, x - 1, y + 1, z + 2, x + 1, y + 1, z + 12, "minecraft:sweet_berry_bush[age=3]")
    c.op("effect give @s minecraft:instant_health 1 4 true"); time.sleep(1)
    c.op(f"damage @s {max(health(c) - 5, 1):.1f} minecraft:drown"); time.sleep(1)
    start, hp = health(c), []

    def push(c):
        end = time.time() + 14
        while time.time() < end:
            turn(c, 0 if len(hp) // 12 % 2 == 0 else 180, 5)
            c.hold("key.forward"); time.sleep(.3); hp.append(health(c))
    c.view("behind")
    try:
        c.film("he pushes up and down a thicket of berry bushes, wincing now and then, and keeps his feet with about a heart left. Broken: he goes down in the bushes", 16, push, every=150)
        c.check("the thorns stung him", hp and min(hp) < start, (start, hp[::6]))
        c.check("and never took his last heart: he is up", hp and min(hp) >= 1.9 and c.state().get("pose") not in ("SWIMMING", "DYING", "SLEEPING"), (min(hp or [0]), c.state().get("pose")))
    finally:
        c.let_go("key.forward")
        c.op("effect give @s minecraft:instant_health 1 4 true"); c.op("gamemode creative @s"); c.view("first")


@scene("flint-on-iron-and-a-whittled-pick", prs=[2698], needs="Flint struck on iron lights a candle and TNT, and a stick is whittled into two crude lockpicks")
@in_survival
def flint(c):
    c.stage(); clean(c)
    x, y, z = c.centre
    c.op("gamemode survival @s"); c.op("effect give @s minecraft:resistance 90 4 true")
    c.op(f"setblock {x} {y + 1} {z + 2} minecraft:candle[candles=4]")
    c.op(f"setblock {x + 3} {y + 1} {z + 6} minecraft:tnt")
    try:
        give(c, "minecraft:flint"); give(c, "minecraft:iron_ingot", "weapon.offhand")
        c.look_at((x + .5, y + 1.2, z + 2.5)); time.sleep(.4)
        c.film("flint on iron: sparks, and the four candles on the floor burn", 3, lambda c: c.use())
        c.check("the candles burn", c.until(lambda: block(c, x, y + 1, z + 2, "minecraft:candle[lit=true]"), 5), "not lit")
        c.check("the flint is still in his hand", "flint" in str(c.state().get("hand")), c.state().get("hand"))
        give(c, "minecraft:iron_ingot"); give(c, "minecraft:flint", "weapon.offhand")
        c.op(f"tp @s {x + 3.5} {y + 1} {z + 3.5} 0 30"); time.sleep(.5)
        c.look_at((x + 3.5, y + 1.5, z + 6.1)); time.sleep(.4)
        c.use()
        c.check("the other way about it lights TNT", c.until(lambda: c.near("minecraft:tnt", 12), 4), "no lit TNT")
        c.op("kill @e[type=minecraft:tnt,distance=..30]")
        # the stick
        give(c, "minecraft:stick 2"); give(c, "minecraft:flint", "weapon.offhand")
        c.look(0, -40); time.sleep(.4); c.use()
        shown = lambda: crew.call("screen").get("screen", "none")
        if not c.check("a stick and a flint open the whittling grid", c.until(lambda: "WhittlingScreen" in shown(), 8), shown()):
            return
        w, h = c.screen()["size"]
        left, top = (int(w) - 176) // 2, (int(h) - 166) // 2
        # (Whittling.SHAPE: a shaft with a hooked tip; WhittlingScreen's grid begins at 61, 14 with cells of 18)
        for cell, kept in enumerate(".##" ".#." ".#."):
            if kept == ".":
                crew.call("mouse", x=left + 61 + cell % 3 * 18 + 9, y=top + 14 + cell // 3 * 18 + 9, button="left"); time.sleep(.4)
        c.shot("the whittling grid: a shaft with a hooked tip is left of the stick, and two crude lockpicks wait on the right. Broken: an empty output, purple and black squares, or words as code names")
        crew.call("mouse", x=left + 142 + 8, y=top + 34 + 8, button="left"); time.sleep(.5)
        c.close(); time.sleep(.5)
        c.check("two crude lockpicks are his", yes(c, "items entity @s container.* jaymoskingdoms:crude_lockpick[minecraft:count=2]"), c.state().get("bag"))
    finally:
        c.close()
        c.op("item replace entity @s weapon.offhand with minecraft:air"); c.op("gamemode creative @s")


@scene("nanite-nest-frozen-out", prs=[3982], needs="A nest grows a spire and a carpet of moss, sends its creatures, and dies of powder snow")
def nest(c):
    c.stage(size=30, time_of_day="midnight"); clean(c)
    x, y, z = c.centre
    for deep in (y - 1, y):
        fill(c, x - 28, deep, z - 28, x + 28, deep, z + 28, "minecraft:dirt" if deep < y else "minecraft:grass_block")
    c.op("effect give @s minecraft:night_vision 400 0 true")
    c.look(0, 0)
    heart = (x, y + 1, z + 12)
    at = lambda dy, what: block(c, x, heart[1] + dy, heart[2], what)
    try:
        said = c.op("powerdebug xenoform nest")
        c.check("a heart sits on the star", c.until(lambda: at(0, "jaymosnanites:nest_heart"), 5) and at(-1, "jaymospowers:fallen_star"), said)
        moss = lambda: sum(block(c, x + dx, y, heart[2] + dz, "jaymosnanites:bloom_moss") for dx in (-5, -3, 3, 5) for dz in (-5, -3, 3, 5))
        before = moss()
        skip(c, 3000)
        kinds = ("lurker", "shardling", "sentry")
        life = lambda: {k: len(c.near(f"jaymosnanites:{k}", 60)) for k in kinds}
        c.check("the spire stands nine blocks high", at(8, "minecraft:deepslate_tiles") or at(8, "jaymosnanites:lattice"), "nothing at eight blocks over the heart")
        c.check("the moss has crept out", moss() > before, (before, moss()))
        c.check("something of its own came up", c.until(lambda: sum(life().values()), 15), life())
        c.look(0, -8); c.hud(False)
        c.shot("a dark spire ringed with violet Lattice over a glowing heart, dark moss with cube flowers creeping over the grass, a creature or two about. Broken: purple and black blocks, a spire with gaps, or flat cubes for creatures")
        # the cold, on two of its four sides
        for dx in (-1, 1):
            c.op(f"setblock {x + dx} {heart[1]} {heart[2]} minecraft:powder_snow")
        c.op(f"tp @s {x + .5} {y + 1} {z + 5.5} 0 5")
        seen = []

        def cold(c):
            end = time.time() + 13
            while time.time() < end:
                seen.append(at(0, "jaymosnanites:nest_heart[frost=3]")); time.sleep(.5)
        c.film("rime creeps over the heart, then it breaks like glass and the spire begins to fall in from the top", 14, cold, every=150)
        c.check("the heart frosted over, then broke", any(seen) and not at(0, "jaymosnanites:nest_heart"), seen)
        c.check("it left nanites", yes(c, f"entity @e[type=minecraft:item,x={x},y={y},z={heart[2]},distance=..8,nbt={{Item:{{id:\"jaymosnanites:seed_nanites\"}}}}]"), [m["name"] for m in c.near("minecraft:item", 20)])
        skip(c, 400)
        c.check("the spire is gone", at(8, "minecraft:air") and at(3, "minecraft:air"), "still standing")
    finally:
        c.op(f"setblock {x} {heart[1]} {heart[2]} minecraft:air")
        for k in ("lurker", "shardling", "sentry"):
            c.op(f"kill @e[type=jaymosnanites:{k},distance=..80]")
        c.op("effect clear @s minecraft:night_vision"); c.hud(True)


@scene("two-headed-dead", prs=[3566], needs="Zombies with a second head on a shoulder or beside the first, whole, smaller and half size")
def two_heads(c):
    c.stage(); clean(c)
    x, y, z = c.centre
    # (TwoHeads.STYLE: place + 4 x size + 12 x move)
    for i, style in enumerate((0, 5, 10, 15)):
        # (husks: the noon sun would burn the others)
        c.op(f'summon minecraft:husk ~{i * 2 - 3} ~ ~5 {{PersistenceRequired:1b,NoAI:1b,Rotation:[180f,0f],Tags:["crew_two"],{SAVED}:{{"jaymospowers:two_heads":{style}}}}}')
    time.sleep(1)
    c.check("four of them stand there, each with its second head kept", count(c, "@e[tag=crew_two,distance=..20]") == 4
            and all(f'two_heads": {s}' in "".join(c.op(f"data get entity @e[tag=crew_two,limit=1,sort=nearest,x={x + i * 2 - 2.5},y={y + 1},z={z + 5.5}]")) for i, s in enumerate((0, 5, 10, 15))), "a head is missing")
    c.hud(False); c.look(0, 2)
    try:
        c.film("four husks, each with two heads of its own face: on the left shoulder, on the right (smaller), and two snug beside the main head. Broken: one head, a second head floating, or one without a face", 4)
    finally:
        c.op("kill @e[tag=crew_two,distance=..40]"); c.hud(True)

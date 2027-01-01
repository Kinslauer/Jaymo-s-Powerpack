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


def clean(c):
    """No power, forms, effects or things; feet on the floor, first person."""
    for cmd in ("powerdebug web symbiote reject", "power clear @s", "forms forget @s", "effect clear @s", "clear @s"):
        c.op(cmd)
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
    c.op("summon mca:female_villager ~ ~ ~2")
    who = c.until(lambda: (c.near("villager", 6) or [None])[0], 12)
    if not c.check("a woman of the town stands by him", who):
        return
    combat(c)
    grab = lambda: (c.hold(GUARD), time.sleep(.3), c.attack(80), time.sleep(.2), c.let_go(GUARD))
    # (she wanders and may step aside: aim again each time)
    arms = lambda: again(c, who) and again(c, who)["dist"] < 1.6 and again(c, who)["pos"][1] > y + 1.3
    for _ in range(4):
        now = again(c, who)
        if now:
            c.look_at(now); grab()
        if c.until(arms, 2, .2):
            break
    if c.check("F and left click takes her up in his arms, feet off the floor", arms(), again(c, who)):
        c.hud(False); c.view("front")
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
    c.film("the husk is thrown where he looks, and lands some way off", 3, lambda c: c.key(G), every=60)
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
        told = c.until(lambda: re.search(rf"height={level}\b", c.op("crewpeek com.jaymospowers.core.wet.Puddles TOLD")), 20, 1)
        c.check("the water stands as high as rain fills it", told, c.op("crewpeek com.jaymospowers.core.wet.Puddles TOLD"))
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

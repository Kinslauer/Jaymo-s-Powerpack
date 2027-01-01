"""Buildings, towns, camps and what stands in them, raised on the staged floor and used as a player would."""
import math
import re
import time

from scene import *

WARE = 290                       # a loaded height nothing stands at, where count() lays its copies
LAND = "minecraft:grass_block"   # what village builders call ground (they pass over bare stone)
# (never the full moon of the first night: the player is born with a tail, and turns into a Great Ape under it)
DARK, BRIGHT = 4 * 24000, 7 * 24000   # the starts of days whose nights have no moon, and a nearly full one


def yes(c, test):
    return "passed" in c.op("execute if " + test).lower()


def many(c, who):
    m = re.search(r"[Cc]ount: (\d+)", c.op(f"execute if entity @e[distance=..64,{who}]"))
    return int(m[1]) if m else 0


def where(c, who):
    """Where each of them stands on the server (near() leaves out what the game window isn't drawing)."""
    out = c.op(f"execute as @e[distance=..96,{who}] run data get entity @s Pos")
    return [[float(v) for v in p] for p in re.findall(r"\[(-?[\d.]+)d, (-?[\d.]+)d, (-?[\d.]+)d\]", out)]


def number(c, query):
    m = re.search(r"data: (-?[\d.]+)", c.op("data get entity " + query))
    return float(m[1]) if m else None


def count(c, block, low, high):
    """How many of a block stand in a box: a copy of only those says how many it made."""
    (a, b, d), (e, f, g) = low, high
    out = c.op(f"clone {a} {b} {d} {e} {f} {g} {a} {WARE} {d} filtered {block}")
    c.op(f"fill {a} {WARE} {d} {e} {WARE + f - b} {g} minecraft:air")
    m = re.search(r"cloned (\d+)", out)
    return int(m[1]) if m else 0


def box(x, y, z, wide, high, deep):
    """The corner and size of a box, as a selector asks for them."""
    return f"x={x},y={y},z={z},dx={wide},dy={high},dz={deep}"


def names(c, who):
    """What the server calls each of them."""
    return re.findall(r"(\S[^\[\]\n]*?) has the following entity data", c.op(f"execute as @e[{who}] run data get entity @s Pos"))


def face(c, yaw, pitch):
    """Looks there, and again until the look has held: one given while the game still takes in a teleport can be lost."""
    def held():
        a, b = c.state()["look"]
        if abs((a - yaw + 180) % 360 - 180) < 3 and abs(b - pitch) < 3:
            return True
        c.look(yaw, pitch)
    c.look(yaw, pitch)
    for _ in range(2):
        c.until(held, 4, .2); time.sleep(.3)
    return c.until(held, 2, .2)


def tp(c, x, y, z, yaw=0, pitch=0):
    c.op(f"tp @s {x} {y} {z} {yaw} {pitch}")
    c.until(lambda: abs(c.state()["pos"][0] - x) < 1 and abs(c.state()["pos"][2] - z) < 1, 8)
    if not face(c, yaw, pitch):
        c.note(f"the camera never turned to {yaw}, {pitch}: {c.state().get('look')}")


def perch(c, x, y, z, yaw, pitch):
    """A place to look down from."""
    c.op(f"setblock {x} {y - 1} {z} minecraft:barrier")
    tp(c, x + .5, y, z + .5, yaw, pitch)


def turn(c, yaw, pitch, seconds=1.2):
    """Turns the head smoothly in so long whatever the machine manages (the driver's own glide waits for a frame at every step)."""
    (a, b), start, f = c.state()["look"], time.time(), 0
    by = (yaw - a + 180) % 360 - 180
    while f < 1:
        f = min(1, (time.time() - start) / seconds)
        g = f * f * (3 - 2 * f)
        c.look(a + by * g, b + (pitch - b) * g); time.sleep(.03)


def pan(c, yaws, pitch):
    for yaw in yaws:
        turn(c, yaw, pitch); time.sleep(.5)


def watch(c, test, seconds, every=.7):
    """until(), the head never quite still: after half a minute without moving, the pack's idle camera takes the picture over."""
    sway = [0, time.time()]

    def look_on():
        if time.time() - sway[1] > 5:
            a, b = c.state()["look"]
            c.look(a + (.6, -.6)[sway[0]], b); sway[:] = 1 - sway[0], time.time()
        return test()
    return c.until(look_on, seconds, every)


def alone(c):
    """Clears the spots round this one: an older camp or village left there comes over and fights this one."""
    c.op("kill @e[type=!minecraft:player,distance=40..130]")


def campers(c):
    """Tags the camp's own people crew_folk, not its captives or callers: those of the kingdom most of them are of."""
    ids = re.findall(r"data: (\d+)", c.op("execute as @e[distance=..40] run data get entity @s kingdom")
                     + " " + c.op("execute as @e[distance=..40] run data get entity @s jaymoskingdoms_faction"))
    if not ids:
        return 0
    camp = max(set(ids), key=ids.count)
    for key in ("kingdom", "jaymoskingdoms_faction"):
        c.op(f"tag @e[type=!minecraft:player,distance=..40,nbt={{{key}:{camp}}}] add crew_folk")
    return many(c, "tag=crew_folk")


def strike(c, by):
    """A blow from the player on one of the camp's own who hasn't had one, the nearest to its fire, without leaving the place the film
    is taken from. Gives back who it was ("" for nobody). (Not one of the ogres that lodge with orcs: they sound no horn.)"""
    x, y, z = by
    for _ in range(6):
        one = (f"@e[tag=crew_folk,tag=!crew_struck,type=!jaymoskingdoms:ogre,type=!jaymoskingdoms:armoured_ogre,x={x},y={y},z={z},"
               "distance=..40,sort=nearest,limit=1]")
        c.op(f"tag {one} add crew_now")
        said = c.op(f"execute as @e[tag=crew_now,distance=..80] run damage @s 1 minecraft:player_attack by {c.me}")
        c.op("tag @e[tag=crew_now,distance=..80] add crew_struck")
        c.op("tag @e[tag=crew_now,distance=..80] remove crew_now")
        if "pplied" in said:
            who = re.search(r"to ([^\]\n]+)", said)
            return who[1].strip() if who else "one of them"
        time.sleep(.3)
    return ""


def rouse(c, by, seconds=40, early=0, look=None, meanwhile=lambda: None):
    """Films from where the player stands: three quiet seconds, the blow, then the horns; with none up half the time later, another
    of them is struck. Gives back (who was struck, most horns at once)."""
    seen = dict(early=max(early, horns(c)), struck=[], most=0)

    def go(c):
        end = time.time() + 3
        while time.time() < end:
            seen["early"] = max(seen["early"], horns(c)); time.sleep(.5)
        if look:
            face(c, *look)
        seen["struck"] += [who for who in [strike(c, by)] if who]

        def blowing():
            meanwhile()
            seen["most"] = max(seen["most"], horns(c))
            return seen["most"] > 1
        watch(c, blowing, seconds / 2, .5)
        if not seen["most"] and not seen["early"]:
            seen["struck"] += [who for who in [strike(c, by)] if who]
        if seen["most"] < 2:
            watch(c, blowing, seconds / 2, .5)
        time.sleep(3)
    return seen, go


def horns(c):
    return many(c, 'nbt={equipment:{mainhand:{id:"minecraft:goat_horn"}}}')


@scene("small-places-stand", prs=[3881],
       needs="The small buildings out in the land stand whole (they used to be empty air), and a player can walk into the wayside inn")
def small_places(c):
    c.stage()
    x, y, z = c.centre
    built = (("wayside inn", "smalls/wayside_inn", (x - 20, y, z + 4), ((4, 1, 4, "spruce_door"), (4, 1, 14, "campfire"), (6, 5, 5, "red_bed"))),
             ("spruce lookout", "smalls/spruce_lookout", (x - 5, y - 2, z + 11), ((6, 3, 8, "ladder"), (8, 17, 6, "#c:chests"))),
             ("stable", "smalls/stable", (x + 9, y - 2, z + 4), ((6, 3, 1, "oak_door"), (6, 2, 6, "water_cauldron"))),
             ("way-hut", "written_starts/way_hut", (x - 4, y - 3, z - 20), ((6, 4, 6, "white_bed"), (3, 1, 3, "chest"), (4, 4, 8, "spruce_door"))))
    for name, file, (a, b, d), parts in built:
        c.op(f"place template jaymoskingdoms:{file} {a} {b} {d}")
        # (a chest with loot in it is Lootr's by the time it stands)
        gone = [p for i, j, k, p in parts if not yes(c, f"block {a + i} {b + j} {d + k} {p if ':' in p else 'minecraft:' + p}")]
        c.check(f"the {name} stands", not gone, "missing: " + ", ".join(gone) if gone else "")
    # (asked of the server: the game window leaves out what it isn't drawing, and another mod may have put its own horse in this one's place)
    stall = box(x + 9, y - 2, z + 4, 13, 9, 13) + ",type=!minecraft:player,type=!minecraft:item"
    horse = c.until(lambda: [n for n in names(c, stall) if "orse" in n] or yes(c, f"entity @e[type=minecraft:horse,{stall.split(',type')[0]}]"), 8)
    c.check("the stable has its horse", horse, f"in it: {names(c, stall)}")
    c.hud(False)
    tp(c, x + .5, y + 1, z - 5.5, 0, -12)
    c.film("turning from right to left: an inn, a tall spruce with a lookout's platform in its crown, a stable, all whole", 8,
           lambda c: pan(c, (45, 15, -15, -45), -12))
    tp(c, x + .5, y + 1, z - 3.5, 180, 5)
    c.film("a small hut with a closed door, whole, no holes in it or round it", 3)
    tp(c, x + 17.5, y + 1, z + 12.5, 135, 10)
    c.film("inside the stable: a horse in its stall, a trough of water, hay, a floor and walls all whole", 4, lambda c: pan(c, (100, 170), 10))
    door = (x - 16, y + 1, z + 8)
    tp(c, door[0] + .5, y + 1, door[2] - 1.5, 0, 15)

    def walk_in(c):
        c.look_at((door[0] + .5, y + 2.2, door[2] + .5)); time.sleep(.3); c.use(); time.sleep(.8)
        c.look(0, 5); c.hold("key.forward")
        c.until(lambda: c.state()["pos"][2] > door[2] + 2, 6, .2)
        c.let_go("key.forward"); pan(c, (-50, 50), 5)
    c.film("the player opens the inn's door and walks through it into the common room, nothing hanging in the doorway", 9, walk_in)
    at = c.state()
    if not c.check("the player walked in at the inn's door", at["pos"][2] > door[2] + 1, f"{at['pos']} looking at {at.get('aim')}"):
        tp(c, door[0] + .5, y + 1, door[2] + 4.5, 0, 5)
        c.film("inside the inn (put there, not walked): a floor, walls, tables, barrels, lanterns", 6, lambda c: pan(c, (-60, 60, 180), 5))


@scene("blossom-lookout", prs=[4603],
       needs="A Blossom village's watch tower has a lookout on its deck, with a lantern by night, who climbs back up when knocked off")
def blossom_lookout(c):
    c.stage()
    x, y, z = c.centre
    # (its tower stands this far out along the way the player faces, on ground or not at all)
    c.op(f"fill {x - 10} {y} {z + 25} {x + 10} {y} {z + 74} {LAND}")
    c.op("kingdom found blossom")
    time.sleep(3)
    if many(c, 'nbt={VillagerData:{profession:"minecraft:farmer"}}'):
        c.check("a farmer wears a straw hat", c.until(lambda: many(c, "tag=jaymoskingdoms.paddy_hat"), 25, 1))
    else:
        c.note("no farmer among them yet: the straw hats weren't seen")
    c.op(f"time set {BRIGHT + 18000}")
    tp(c, x + .5, y + 1, z + 40.5, 0, -10)
    lamp = "tag=jaymoskingdoms.tower_lamp"
    up = watch(c, lambda: where(c, lamp), 60, 1)
    if not c.check("a lookout with a lantern has the watch", up):
        return
    a, b, d = up[0]
    c.check("up on the deck", b > y + 4, up[0])
    c.hud(False)
    perch(c, int(a // 1), int(b // 1), int(d // 1) - 8, 0, 0)
    c.film("night: somebody stands on the deck of a small wooden watch tower under its roof, a lantern in one hand", 5)
    def climb(c):
        watch(c, lambda: where(c, lamp)[0][1] > b - 1, 24, 1); time.sleep(2)
    # (from both sides: the ladder leans on a post of the tower, and one coming from behind has to go round it)
    for side, (i, j) in (("one side", (5, -3)), ("the other side", (-5, 4))):
        tp(c, a, y + 1, d - 11, 0, -22)
        c.op(f"tp @e[{lamp},distance=..40,limit=1] {a + i} {y + 1} {d + j}")
        low = c.until(lambda: where(c, lamp) and where(c, lamp)[0][1] < b - 2, 5, .3)
        c.film(f"the lookout, down on the ground on {side} of the tower, walks to its ladder, climbs it and stands on the deck again", 6, climb)
        c.check(f"put down on {side}, they are back on the deck", low and where(c, lamp) and where(c, lamp)[0][1] > b - 1, where(c, lamp))


@scene("orc-camp-alarm", prs=[4005],
       needs="Strike one of an orc camp: a horn is blown, others answer, and its two drummers go to the big drums and pound them")
def orc_camp(c):
    c.stage()
    x, y, z = c.centre
    alone(c)
    c.op("kingdom camp found orc")
    early = horns(c)
    drummer = 'nbt={"fabric:attachments":{"jaymoskingdoms:war_drummer":1b}}'
    ogres = lambda: sum(many(c, f"type=jaymoskingdoms:{k},nbt=!{{Health:0.0f}}") for k in ("ogre", "armoured_ogre"))
    c.hud(False)
    perch(c, x, y + 9, z + 15, 180, 32)
    early = max(early, horns(c))
    if not c.check("the camp has its people", c.until(lambda: campers(c), 8)):
        return
    horde, on_them, hurt_at = [ogres()], set(), []

    def after_ogres():
        # (who last struck an ogre, by the server's own word, while it still knows)
        for kind in ("ogre", "armoured_ogre"):
            out = c.op(f"execute as @e[type=jaymoskingdoms:{kind},distance=..64] on attacker run data get entity @s Pos")
            on_them.update(re.findall(r"(\S[^\[\]\n]*?) has the following entity data", out))
            # (and where one stands as it's hurt: over the camp's fire, with nobody striking it, it's burning)
            hurt_at.extend(p for p in where(c, f"type=jaymoskingdoms:{kind},nbt=!{{HurtTime:0s}}") if p not in hurt_at)
    seen, go = rouse(c, (x, y + 1, z), early=early, look=(180, 32), meanwhile=after_ogres)
    c.film("an orc camp from above, tents and a fire inside a stockade: after three seconds one is struck, somebody raises a horn and blows, "
           "one or two more answer, the rest run to arms", 10, go)
    if not c.check("an orc was struck", seen["struck"]):
        return
    if seen["early"]:
        c.note(f"{seen['early']} horn(s) were up before anybody was struck")
    blown = max(seen["early"], seen["most"])
    c.check("a horn is blown", blown > 0, seen)
    c.check("another horn answers it", blown > 1, seen)
    horde.append(ogres())
    at = watch(c, lambda: all(yes(c, f"entity @e[x={x + s + .5},y={y + 1},z={z + 2.5},distance=..3.5,{drummer}]") for s in (-3, 3)), 25, 1)
    c.check("a drummer stands at each big drum", at, where(c, drummer))
    tp(c, x + .5, y + 1, z + 9.5, 180, 0)
    c.film("two orcs with a bone in each hand pound the two big drums, arms going up and down", 6)
    horde.append(ogres()); after_ogres()
    # (nobody else is there to fight them)
    if max(horde):
        c.check("the camp's own ogres are left alone by its orcs", horde[-1] >= max(horde), f"ogres alive, one look after another: {horde}; seen striking them: {sorted(on_them)}; "
                f"hurt at {hurt_at[-6:]}, the fire being at {[x, y, z]}")
    else:
        c.note("no ogres came with this camp: whether its orcs leave them be wasn't seen")


@scene("goblin-racket", prs=[4005],
       needs="A goblin village under attack keeps up a din that sends loose animals running")
def goblin_racket(c):
    c.stage()
    x, y, z = c.centre
    alone(c)
    c.op("kingdom camp found goblin")
    c.hud(False)
    perch(c, x, y + 8, z + 15, 180, 30)
    if not c.check("the village has its people", c.until(lambda: campers(c), 8)):
        return
    sheep = [f"tag=crew_sheep{i}" for i in range(4)]
    for i, (a, d) in enumerate(((-3, 5), (-1, 6), (1, 6), (3, 5))):
        c.op(f'summon minecraft:sheep {x + a} {y + 1} {z + d} {{Tags:["crew_sheep{i}","crew_flock"],PersistenceRequired:1b,NoAI:1b}}')
    time.sleep(1)
    flock = lambda: [where(c, s) for s in sheep]
    before, far = flock(), [0]
    seen, go = rouse(c, (x, y + 1, z), 20)

    def din(c):
        go(c)
        # (held still till now: what they run from is the racket, not the blow)
        c.op("execute as @e[tag=crew_flock,distance=..64] run data modify entity @s NoAI set value 0b")

        def bolted():
            gone = sorted(((a[0][0] - b[0][0]) ** 2 + (a[0][2] - b[0][2]) ** 2) ** .5 for a, b in zip(before, flock()) if a and b)
            far[0] = max([far[0]] + gone[-2:-1])
            return far[0] > 10
        watch(c, bolted, 10, .5)
    c.film("goblins among mushroom huts are roused: a horn, arms swinging as they make a racket, and the sheep by the fire bolt", 10, din)
    if not c.check("a goblin was struck", seen["struck"]):
        return
    if seen["early"]:
        c.note(f"{seen['early']} horn(s) were up before anybody was struck")
    c.check("the village's horn is blown", max(seen["early"], seen["most"]), seen)
    c.check("two sheep or more run ten blocks in ten seconds", far[0] > 10, far[0])


@scene("barbarian-camp", prs=[3685, 4005],
       needs="A new barbarian camp is a wide square of real tents with the chief's great tent and a cage pen, and its horn calls and is answered")
def barbarian_camp(c):
    c.stage(size=32)
    x, y, z = c.centre
    alone(c)
    c.op("kingdom camp found barbarian")
    # (the gate is south, the way the player faced: the chief's tent stands north of the fire, the pen by the gate)
    time.sleep(2)
    chests = count(c, "minecraft:chest", (x - 7, y + 1, z - 23), (x + 7, y + 7, z - 7))
    c.check("the chief's chest is in his tent across the fire", chests, chests)
    bars = count(c, "minecraft:iron_bars", (x - 24, y + 1, z + 6), (x + 24, y + 10, z + 26))
    c.check("a cage pen stands by the gate", bars > 5, bars)
    beds = count(c, "#minecraft:beds", (x - 24, y + 1, z - 24), (x + 24, y + 8, z + 24))
    c.check("there are beds to sleep in", beds > 1, beds)
    c.hud(False)
    perch(c, x, y + 14, z + 31, 180, 28)
    c.film("from above: a wide camp on a stone floor, tents of brown and black hide spread round a fire, a pen of cages, none run into another", 5)
    tp(c, x + .5, y + 1, z + 14.5, 180, 0)
    c.film("from the gate's way in: the fire ahead, the chief's great tent behind it", 3)
    perch(c, x, y + 8, z + 13, 180, 32)
    c.check("the camp has its people", c.until(lambda: campers(c), 8))
    seen, go = rouse(c, (x, y + 1, z))
    c.film("the fire and the ground round it from above: after three seconds one is struck, somebody raises a horn and stands blowing it, another answers", 10, go)
    c.check("a barbarian was struck", seen["struck"])
    if seen["early"]:
        c.note(f"{seen['early']} horn(s) were up before anybody was struck")
    c.check("a horn is blown and answered", max(seen["early"], seen["most"]) > 1, seen)
    said = [l for l in c.state(chat=60).get("chat", []) if re.search(r"\bcamp_[a-z]+", l)]
    c.check("nobody calls a tent by its file's name", not said, said[:2])


@scene("gas-lamps", prs=[3356], needs="Gas lamps light themselves at dusk, one after another, and go out at dawn")
def gas_lamps(c):
    c.stage()
    x, y, z = c.centre
    for d in range(3, 21, 3):
        for s in (-4, 4):
            c.op(f"setblock {x + s} {y + 1} {z + d} jaymoskingdoms:gas_lamp")
    box = (x - 6, y + 1, z + 1), (x + 6, y + 2, z + 22)
    lit = "jaymoskingdoms:gas_lamp[lit=true]"
    c.check("dark by day", count(c, "jaymoskingdoms:gas_lamp[lit=false]", *box) == 12)
    c.hud(False)
    # (each waits for a random tick, a minute or so apart: here they come sooner)
    c.op("gamerule random_tick_speed 40")
    try:
        perch(c, x, y + 5, z - 3, 0, 18)
        c.op(f"time set {DARK + 12600}")
        c.film("dusk: black iron street lamps in two rows come alight one after another", 8, lambda c: watch(c, lambda: count(c, lit, *box) == 12, 50, 1))
        c.check("all lit after dusk", count(c, lit, *box) == 12, count(c, lit, *box))
        c.op(f"time set {DARK + 18000}")
        tp(c, x + .5, y + 1, z + .5)
        c.op("item replace entity @s weapon.mainhand with jaymoskingdoms:gas_lamp")
        c.look_at((x + .5, y + 1, z + 2.5)); time.sleep(.3); c.use()
        c.check("one set down at night is lit at once", c.until(lambda: yes(c, f"block {x} {y + 1} {z + 2} {lit}"), 4, .3),
                f"looking at {c.state().get('aim')}")
        c.op("item replace entity @s weapon.mainhand with minecraft:air")
        c.look(0, 5)
        c.film("midnight: the street's lamps burn and light the stone round them", 4)
        perch(c, x, y + 5, z - 3, 0, 18)
        c.op(f"time set {DARK + 23600}")
        c.film("first light: the lamps go out one after another", 8, lambda c: watch(c, lambda: count(c, lit, *box) == 0, 50, 1))
        c.check("all out after dawn", count(c, lit, *box) == 0, count(c, lit, *box))
    finally:
        c.op("gamerule random_tick_speed 3")


@scene("siege-tower", prs=[3772],
       needs="A siege tower goes up under seven hammer strikes, carries a player to its top and onto the wall, and lets them down behind it")
@in_survival
def siege_tower(c):
    c.stage()
    x, y, z = c.centre
    tp(c, x + .5, y + 1, z + 1.5)
    c.op("gamemode survival @s")
    c.op("item replace entity @s weapon.mainhand with jaymoskingdoms:siege_tower_plans")
    c.look_at((x + .5, y + 1, z + 4.5)); time.sleep(.3); c.use()
    tower = "@e[type=jaymoskingdoms:siege_tower,distance=..20,limit=1]"
    built = lambda: number(c, tower + " built")
    if not c.check("the plans are laid out", c.until(lambda: built() == 0, 6)):
        return
    # (the wall it is built for, right against its front: a siege tower is wheeled up to one, and a gap between is a fall)
    stood = where(c, "type=jaymoskingdoms:siege_tower")
    if not c.check("the tower is there to measure from", stood):
        return
    mid, wall = stood[0][2], math.ceil(stood[0][2] + 1.4)
    c.op(f"fill {x - 5} {y + 1} {wall} {x + 5} {y + 6} {wall + 6} minecraft:stone_bricks")
    # (near enough to strike it, far enough back that the camera isn't inside it)
    tp(c, x + .5, y + 1, mid - 3)
    hit = (x + .5, y + 2.6, mid)
    c.op("item replace entity @s weapon.mainhand with jaymospowers:iron_forge_hammer")
    c.op("item replace entity @s weapon.offhand with minecraft:air")
    c.look_at(hit); time.sleep(.3)
    c.attack(); time.sleep(1.5)
    c.check("nothing goes up without the makings", built() == 0, built())
    parts = ["oak_log 16"] * 2 + ["oak_planks 16"] * 2 + ["oak_log 16", "string 16", None]
    c.view("behind")
    c.op("attribute @s minecraft:camera_distance base set 8")

    def raise_it(c):
        for n, part in enumerate(parts):
            item = "minecraft:" + part if part else 'tconstruct:large_plate[tconstruct:material="tconstruct:iron"] 4'
            c.op(f"item replace entity @s weapon.offhand with {item}")
            for _ in range(3):
                c.look_at(hit); c.attack()
                if c.until(lambda: (built() or 0) > n, 2.5, .3):
                    break
    try:
        c.film("strike by strike a wooden tower grows before the player: posts, floors, plank skin, a platform on top", 8, raise_it)
    finally:
        c.op("attribute @s minecraft:camera_distance base set 4")
    if not c.check("seven strikes finish it", built() == 7, built()):
        return
    c.op("item replace entity @s weapon.mainhand with minecraft:air")

    top, told = y + 6.5, set()

    def climb(c):
        c.look_at(hit); time.sleep(.3); c.use()

        def up():
            told.add(c.state().get("words") or "")
            return c.state()["pos"][1] > top
        c.until(up, 5, .2); time.sleep(1)
    c.film("the player uses the finished tower and is up on its top platform", 4, climb)
    at = c.state()["pos"]
    if not c.check("using the tower carries the player to its top", at[1] > top, f"{at}, told: {' / '.join(t for t in told if t)}"):
        tp(c, x + .5, y + 7, mid, 0, 10)

    def over(c):
        c.look(0, 10); time.sleep(1); c.hold("key.forward")
        c.until(lambda: c.state()["pos"][2] > wall + 1.5, 8, .1)
        c.let_go("key.forward")
    c.film("from the tower's top the player walks off it onto the stone wall, without falling through", 5, over)
    at = c.state()["pos"]
    c.check("off the tower and onto the wall", at[1] > top and at[2] > wall, f"{at}; the tower's middle at {mid}, the wall from {wall}")
    tp(c, x + .5, y + 7, mid, 0, 90)
    c.view("first")
    if c.check("the player stands on the tower's top", c.until(lambda: c.state()["pos"][1] > top and c.state().get("ground"), 4), c.state()["pos"]):
        def climb_down(c):
            c.use()
            c.until(lambda: c.state()["pos"][1] < y + 2, 5); time.sleep(1)
        c.film("the player uses the tower from its top and is down on the floor behind it", 3, climb_down)
        at = c.state()["pos"]
        c.check("used from its top, down behind it", at[1] < y + 2 and at[2] < mid, at)


def raise_building(c, entry, wide, deep, ahead):
    """Founds a village twenty blocks behind and has its builders put one building up on a plot at once."""
    x, y, z = c.centre
    tp(c, x + .5, y + 1, z - 19.5)
    c.op("kingdom found village")
    # (on bare stone they dig the plot out round the house and leave a pit)
    a, d = wide // 2 + 2, deep // 2 + 2
    c.op(f"fill {x - a} {y - 2} {z + ahead - d} {x + a} {y - 1} {z + ahead + d} minecraft:dirt")
    c.op(f"fill {x - a} {y} {z + ahead - d} {x + a} {y} {z + ahead + d} {LAND}")
    tp(c, x + .5, y + 1, z + ahead + .5)
    c.op(f"kingdom plot mark {wide} {deep}")
    c.op(f"kingdom plot build {entry}")
    begun = c.op("kingdom project start")
    done = c.op("kingdom project finish")
    return c.check(f"the village builds its {entry}", f"begins a {entry}" in begun and "1 project(s) finished" in done, begun + " | " + done)


@scene("bathhouse", prs=[3632], needs="A town's bathhouse: use a tub, pay, and come out with worn armour mended by half")
def bathhouse(c):
    c.stage()
    x, y, z = c.centre
    if not raise_building(c, "bathhouse", 11, 9, 0):
        return
    tubs = [(a, d) for d in range(z - 4, z + 5) for a in range(x - 5, x + 6) if yes(c, f"block {a} {y + 1} {d} minecraft:water_cauldron")]
    if not c.check("it has three tubs of water", len(tubs) == 3, tubs):
        return
    tp(c, x + .5, y + 1, z - 11.5, 0, -5)
    c.hud(False)
    c.film("a small stone house with a pitched roof, a door and windows, whole", 3)
    c.hud(True)
    a, d = sorted(tubs)[1]
    tp(c, a + .5, y + 1, d - 1.5, 0, 30)
    c.key("1")
    c.op("clear @s")
    c.op("gamemode survival @s")
    c.op("item replace entity @s armor.head with minecraft:iron_helmet[minecraft:damage=100]")
    # (coins: emeralds aren't money here; the bath costs four or so)
    c.op("item replace entity @s hotbar.5 with jaymoskingdoms:realm_silver 16")
    time.sleep(1)

    # (read before and after: what else mends a helmet, if anything does, isn't the bath's doing)
    wear = lambda: number(c, '@s equipment.head.components."minecraft:damage"') or 0
    told, worn = set(), []

    def bathe(c):
        pan(c, (-50, 50), 5)
        c.look_at((a + .5, y + 1.8, d + .5)); time.sleep(.4)
        told.add(f"(looking at {c.state().get('aim')})")
        worn.append(wear()); c.use()

        def bathed():
            told.add(c.state().get("words") or "")
            return any("soak" in t for t in told)
        c.until(bathed, 4, .3); worn.append(wear()); time.sleep(4)
    c.film("inside a warm bath room of tubs, benches and towels the player uses a tub: a splash, and a line says they bathed and what it cost", 9, bathe)
    c.check("the player is told they bathed", any("soak" in t for t in told), " / ".join(t for t in told if t))
    c.check("the worn helmet is mended by half", len(worn) == 2 and worn[0] > 0 and abs(worn[1] - worn[0] / 2) <= 1,
            f"its wear: 100 as it was put on, then before the bath and after it {worn}, and now {wear()}")
    left = re.search(r"Found (\d+)", c.op("clear @s jaymoskingdoms:realm_silver 0"))
    c.check("it was paid for", left and int(left[1]) < 16, left and left[1])


@scene("guild-tavern", prs=[3742, 4374],
       needs="A village raises one of the adventurers' guild's big taverns, and it flies the banners of one of the guild's three houses")
def guild_tavern(c):
    # (one village in four is another people's haven, whose tavern is its own: then the next is asked)
    for _ in range(3):
        c.stage()
        x, y, z = c.centre
        if not raise_building(c, "tavern", 28, 28, 8):
            return
        box = (x - 14, y, z - 6), (x + 14, y + 26, z + 23)
        boards = count(c, "jaymoskingdoms:bounty_board", *box)
        if boards:
            break
        c.note("this village built a tavern without a bounty board: a haven's own, most likely")
    if not c.check("one village in three raises a tavern with the guild's bounty board", boards, boards):
        return
    # (with Jaymo's Kitchen in, a building's smoker is made its stove as it is fitted out)
    fires = {b: count(c, b, *box) for b in ("minecraft:smoker", "jaymoskitchen:stove")}
    c.check("a kitchen's smoker, or the stove it is made into, is in it", sum(fires.values()), fires)
    # (the houses' colours are looked to every five seconds, with somebody near)
    time.sleep(8)
    flown = {house: count(c, f"minecraft:{dye}_wall_banner", *box) for house, dye in
             (("Compass", "yellow"), ("Watch", "gray"), ("Syndicate", "green"))}
    c.check("it flies one house's banners, two or more", len([n for n in flown.values() if n]) == 1 and max(flown.values()) > 1, flown)
    c.hud(False)
    tp(c, x + .5, y + 1, z - 11.5, 0, -8)
    c.film("a big timber tavern, whole, a banner with a house's emblem on each side of the door (a globe on yellow, a grey one, or a flower on green)", 5)
    perch(c, x - 20, y + 12, z - 10, -45, 20)
    c.film("the same tavern from above its corner: the roof closed, nothing cut off or floating", 3)
    for a, d in [(x + i, z + j) for j in (8, 6, 10, 4, 12) for i in (0, 2, -2, 4, -4)]:
        if yes(c, f"block {a} {y + 1} {d} minecraft:air") and yes(c, f"block {a} {y + 2} {d} minecraft:air") \
                and not yes(c, f"block {a} {y} {d} minecraft:air"):
            tp(c, a + .5, y + 1, d + .5, 0, 5)
            # (nobody's face in the camera)
            c.op("execute as @e[type=!minecraft:player,distance=..3] if data entity @s VillagerData run tp @s ~ ~ ~-25")
            c.film("inside: a roomy hall with tables and chairs, room to walk, lit", 8, lambda c: pan(c, (90, 180, 270, 360), 5))
            break
    else:
        c.check("there is room to stand in the hall", False)


@scene("bronze-owl", prs=[2968],
       needs="A sleeping bronze owl in its temple wakes for a bronze core, follows its player and fights for them")
def bronze_owl(c):
    c.stage()
    x, y, z = c.centre
    a, d = x - 11, z + 3
    c.op(f"place template jaymoskingdoms:owl_temple/temple {a} {y} {d}")
    c.op(f"fill {a} {y} {d} {a + 21} {y} {d + 19} minecraft:smooth_stone replace minecraft:air")
    c.hud(False)
    tp(c, x + .5, y + 1, z - 4.5, 0, -2)
    c.film("a small ruined temple of pale marble and wood, broken columns about it, blue and white cloth on its roof", 4)
    c.hud(True)
    owl = "type=jaymoskingdoms:bronze_owl,distance=..60"
    if not c.check("an owl sleeps in it", yes(c, f"entity @e[{owl},nbt={{Dormant:1b}}]")):
        return
    tp(c, a + 13.3, y + 1, d + 7.5, 90, 0)
    c.op("item replace entity @s weapon.mainhand with jaymoskingdoms:bronze_core")

    def wake(c):
        near = c.near("bronze_owl", 8)
        if near:
            c.look_at(near[0]); time.sleep(1.5); c.use()
        c.until(lambda: yes(c, f"entity @e[{owl},nbt={{Dormant:0b,Waking:0b}}]"), 15)
    c.film("the bronze owl stands like a statue, stirs when the core is held to it, and takes wing", 7, wake)
    if not c.check("the core woke it", yes(c, f"entity @e[{owl},nbt={{Dormant:0b,Waking:0b}}]")):
        return
    tp(c, x + .5, y + 1, z - 12.5, 0, -5)
    bird = "type=jaymoskingdoms:bronze_owl"

    def come(c):
        def here():
            at = where(c, bird)
            if at:
                c.look_at(at[0])
            return c.near("bronze_owl", 7)
        c.until(here, 20, .5)
    c.film("the player waits in front of the temple: the owl flies out of it and over to them", 6, come)
    at, me = where(c, bird), c.state()["pos"]
    if not c.check("it follows its player out of the temple", c.near("bronze_owl", 7), f"owl at {at}, player at {me}"):
        c.op(f"tp @e[{bird},distance=..96,limit=1] ~2 ~3 ~")
    c.op("item replace entity @s weapon.mainhand with minecraft:air")
    c.op("effect give @s minecraft:resistance 120 2 true")
    c.op("gamemode survival @s")
    c.look(180, 0)
    c.op('summon minecraft:husk ~ ~ ~-9 {Tags:["crew_foe"],PersistenceRequired:1b}')
    hp = lambda: number(c, "@e[tag=crew_foe,distance=..60,limit=1] Health")
    first = c.until(hp, 5) or 0

    def fight(c):
        end, blow = time.time() + 30, 0
        while time.time() < end and hp():
            foe = c.near("husk", 30)
            if foe:
                c.look_at(foe[0])
            # (the owl fights what hurts its player, and a husk may not think to: a blow in its name every few seconds)
            if time.time() > blow:
                c.op("damage @s 1 minecraft:mob_attack by @e[tag=crew_foe,distance=..60,limit=1]"); blow = time.time() + 4
            time.sleep(.5)
    c.film("the owl dives at the husk that hurts the player, again and again, while the player does nothing", 8, fight)
    left = hp() or 0
    c.check("the owl hurt the husk", first and left < first, f"{first} -> {left}; owl at {where(c, bird)}")


@scene("town-golems", prs=[4039],
       needs="Town golems in nine sets of armour and arms, which they fight in and which falls off piece by piece as they are hurt")
def town_golems(c):
    c.stage()
    x, y, z = c.centre
    sets = (("noble", "steel with gold trim, a plumed or eagle helm, a longsword or glaive, a tall shield"),
            ("tyrant", "black spiked plate with chains, a headsman's axe or great blade"),
            ("warlord", "red plate over half the chest, horns, an axe in each fist"),
            ("paranoid", "blued plate, a tall shield on each arm, a lantern over the shoulder"),
            ("reveler", "bronze plate, bells, a keg on the back, a big copper mallet"),
            ("purist", "white plate, a glaive or longsword, a small square shield"),
            ("noble_tyrant", "black and gold plate, a crown, a red cape, a greatsword"),
            ("faith", "gilded plate, a chapel hammer, a lantern"),
            ("haven", "bark and moss, antlers, a wooden shield, a lantern on a branch"))
    gear = lambda s: f'"fabric:attachments":{{"jaymoskingdoms:golem_gear":{{set:"{s}",pieces:63,color:11546150}}}}'
    for i, (s, _) in enumerate(sets):
        c.op(f"summon minecraft:iron_golem {x + 16 - 4 * i} {y + 1} {z + 8} {{NoAI:1b,Rotation:[180f,0f],Tags:[\"crew_golem\"],{gear(s)}}}")
    # (which pieces there are differs from set to set)
    bare = lambda: [s for s, _ in sets if not yes(c, f'entity @e[tag=crew_golem,distance=..60,nbt={{"fabric:attachments":{{"jaymoskingdoms:golem_gear":{{set:"{s}"}}}}}}]')]
    c.check("nine golems keep their gear", c.until(lambda: not bare(), 10), "without: " + ", ".join(bare()))
    c.hud(False)
    for n in range(3):
        tp(c, x + 12.5 - 12 * n, y + 1, z + 1.5, 0, -8)
        c.film("iron golems, left to right: " + "; ".join(f"{s}: {look}" for s, look in sets[3 * n:3 * n + 3]) + ". The breastplate starts right under the chin and covers the chest, the arms have their plates, nothing floats", 4)
    for side, a in (("left", -2.6), ("right", 2.6)):
        tp(c, x + 12.5 + a, y + 1, z + 4.5, 0, 0)
        c.look_at((x + 12.5, y + 2.6, z + 8.5))
        c.film(f"the tyrant golem close to, from its {side}: the black plates are on that arm, all round it, and the stone arm doesn't stand bare beside them", 3)
    # (out of the picture first: what is killed here lies about)
    c.op(f"tp @e[tag=crew_golem,distance=..60] {x} -50 {z}")
    c.op(f"kill @e[tag=crew_golem,x={x},y=-50,z={z},distance=..20]")
    tp(c, x + .5, y + 1, z + 1.5, 0, 0)
    c.op(f"summon minecraft:iron_golem {x} {y + 1} {z + 9} {{Tags:[\"crew_fighter\"],{gear('warlord')}}}")
    for i in (-3, 0, 3):
        c.op(f'summon minecraft:husk {x + i} {y + 1} {z + 16} {{Tags:["crew_foe"],PersistenceRequired:1b}}')
    c.film("the horned golem in red plate goes for three husks, its axes swinging one after the other", 8,
           lambda c: watch(c, lambda: not many(c, "tag=crew_foe"), 40, 1))
    c.check("it beat the husks", not many(c, "tag=crew_foe"), many(c, "tag=crew_foe"))
    it = "@e[tag=crew_fighter,distance=..60,limit=1]"
    worn = lambda: number(c, it + ' "fabric:attachments"."jaymoskingdoms:golem_gear".pieces')
    life = lambda: number(c, it + " Health") or 0
    c.op(f"data modify entity {it} Health set value 100f")
    whole, most = worn(), life()

    def hurt(c):
        # (pieces go at three quarters, half and a quarter of its health: it is to live to the end of it)
        for _ in range(16):
            if life() <= 20:
                break
            golem = c.near("iron_golem", 40)
            if golem:
                c.look_at(golem[0])
            c.op(f"damage {it} 8 minecraft:generic"); time.sleep(.8)
    c.film("as the golem is hurt its plates break off with sparks of iron, a few at a time, and it still stands", 9, hurt)
    c.check("it lost pieces of its armour and still stands", whole and life() > 0 and worn() is not None and worn() < whole, f"{whole} -> {worn()}, health {most} -> {life()}")


@scene("balloon-brought-down", prs=[4338],
       needs="A ship under a balloon flies for her pilot, and with the balloon torn by explosions she crashes")
def balloon(c):
    c.stage()
    x, y, z = c.centre
    deck = y + 4
    c.op(f"fill {x - 2} {deck} {z + 2} {x + 2} {deck} {z + 10} minecraft:spruce_planks")
    for a, d in ((-2, 2), (2, 2), (-2, 10), (2, 10)):
        c.op(f"fill {x + a} {deck + 1} {z + d} {x + a} {deck + 3} {z + d} minecraft:spruce_fence")
    c.op(f"fill {x - 3} {deck + 4} {z + 1} {x + 3} {deck + 6} {z + 11} minecraft:red_wool")
    c.op(f"setblock {x} {deck + 1} {z + 4} jaymoskingdoms:ship_helm[facing=south]")
    tp(c, x + .5, deck + 1, z + 2.8)
    c.look_at((x + .5, deck + 1.6, z + 4.5)); time.sleep(.3); c.use()
    if not c.check("the player has her wheel", c.until(lambda: "passed" in c.op(
            "execute on vehicle if entity @s[type=jaymoskingdoms:ship]").lower(), 10)):
        return
    ship = "type=jaymoskingdoms:ship"
    low = where(c, ship)[0][1]
    c.look(0, 25)

    def rise(c):
        c.hold("key.jump")
        watch(c, lambda: where(c, ship)[0][1] > low + 9, 30, .5)
        c.let_go("key.jump")
    c.film("at the wheel of a small wooden deck, looking down over the bow: she lifts off and the stone floor drops away", 6, rise)
    top = where(c, ship)[0]
    if not c.check("she climbs for her pilot", top[1] > low + 6, f"{low} -> {top[1]}"):
        return

    told = set()

    def heard(c, seconds):
        end = time.time() + seconds
        while time.time() < end:
            told.add(c.state().get("words") or ""); time.sleep(.4)

    def tear(c):
        for off in (3, -3, 0, 4, -4):
            at = where(c, ship)
            if not at or at[0][1] < top[1] - 1:
                break
            a, b, d = at[0]
            c.op(f"summon minecraft:tnt {a} {b + 5.5} {d + off} {{fuse:1}}")
            heard(c, 2)
        end = time.time() + 20
        while time.time() < end and where(c, ship):
            seen = c.near("jaymoskingdoms:ship", 48)
            if seen:
                c.look_at(seen[0])
            heard(c, .7)
    c.film("explosions tear the red balloon to rags; the ship drops and crashes on the floor in smoke and splinters", 8, tear)
    down = where(c, ship)
    c.check("she came down", not down or down[0][1] < top[1] - 5, down)
    wheel = count(c, "jaymoskingdoms:ship_helm", (x - 20, y + 1, z - 14), (x + 20, y + 9, z + 24))
    c.check("she lies on the floor as a wreck", wheel, wheel)
    wet = [t for t in told if "waterline" in t]
    c.check("nobody is told of a waterline up in the air", not wet, wet or [t for t in told if t])

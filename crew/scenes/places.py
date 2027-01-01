"""Buildings, towns, camps and what stands in them, raised on the staged floor and used as a player would."""
import re
import time

from scene import *

WARE = 290                       # a loaded height nothing stands at, where count() lays its copies
LAND = "minecraft:grass_block"   # what village builders call ground (they pass over bare stone)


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


def tp(c, x, y, z, yaw=0, pitch=0):
    c.op(f"tp @s {x} {y} {z} {yaw} {pitch}")
    c.until(lambda: abs(c.state()["pos"][0] - x) < 1 and abs(c.state()["pos"][2] - z) < 1, 8)
    c.look(yaw, pitch)


def perch(c, x, y, z, yaw, pitch):
    """A place to look down from."""
    c.op(f"setblock {x} {y - 1} {z} minecraft:barrier")
    tp(c, x + .5, y, z + .5, yaw, pitch)


def pan(c, yaws, pitch):
    for yaw in yaws:
        c.look(yaw, pitch, 1200); time.sleep(1.7)


def strike(c):
    """The player's own fist on one of the camp's people."""
    for i in range(8):
        folk = [e for e in c.near("", 30) if "villager" in e["kind"] or e["kind"].endswith(":folk")]
        if not folk:
            break
        x, y, z = folk[i % len(folk)]["pos"]
        tp(c, x, y, z - 1.5, 0, 10); time.sleep(.4)
        at = [e for e in c.near("", 5) if e["id"] == folk[i % len(folk)]["id"]]
        if not at:
            continue
        c.look_at(at[0]); time.sleep(.2); c.attack()
        if c.until(lambda: [e for e in c.near("", 12) if e["id"] == at[0]["id"] and e["hp"] < at[0]["hp"]], 2):
            return at[0]
    return None


def horns(c):
    return many(c, 'nbt={equipment:{mainhand:{id:"minecraft:goat_horn"}}}')


@scene("small-places-stand", prs=[3881],
       needs="The small buildings out in the land stand whole (they used to be empty air), and a player can walk into the wayside inn")
def small_places(c):
    c.stage()
    x, y, z = c.centre
    built = (("wayside inn", "smalls/wayside_inn", (x - 20, y, z + 4), ((4, 1, 4, "spruce_door"), (4, 1, 14, "campfire"), (6, 5, 5, "red_bed"))),
             ("spruce lookout", "smalls/spruce_lookout", (x - 5, y - 1, z + 11), ((6, 3, 8, "ladder"), (8, 17, 6, "chest"))),
             ("stable", "smalls/stable", (x + 9, y - 1, z + 4), ((6, 3, 1, "oak_door"), (6, 2, 6, "water_cauldron"))),
             ("way-hut", "written_starts/way_hut", (x - 4, y - 3, z - 20), ((6, 4, 6, "white_bed"), (3, 1, 3, "chest"), (4, 4, 8, "spruce_door"))))
    for name, file, (a, b, d), parts in built:
        c.op(f"place template jaymoskingdoms:{file} {a} {b} {d}")
        gone = [p for i, j, k, p in parts if not yes(c, f"block {a + i} {b + j} {d + k} minecraft:{p}")]
        c.check(f"the {name} stands", not gone, "missing: " + ", ".join(gone) if gone else "")
    c.check("the stable has its horse", c.until(lambda: c.near("minecraft:horse", 40), 6))
    c.hud(False)
    tp(c, x + .5, y + 1, z - 5.5, 0, -12)
    c.film("turning from right to left: an inn, a tall spruce with a lookout's platform in its crown, a stable, all whole", 8,
           lambda c: pan(c, (45, 15, -15, -45), -12))
    tp(c, x + .5, y + 1, z - 3.5, 180, 5)
    c.film("a small hut with a closed door, whole, no holes in it or round it", 3)
    door = (x - 16, y + 1, z + 8)
    tp(c, door[0] + .5, y + 1, door[2] - 1.5, 0, 15)

    def walk_in(c):
        c.look_at((door[0] + .5, y + 2.2, door[2] + .5)); time.sleep(.3); c.use(); time.sleep(.8)
        c.look(0, 5); c.hold("key.forward")
        c.until(lambda: c.state()["pos"][2] > door[2] + 2, 8, .2)
        c.let_go("key.forward"); c.look(-60, 5, 1500); time.sleep(2); c.look(60, 5, 1500)
    c.film("the player opens the inn's door and walks into its common room: a floor, walls, tables, barrels, lanterns", 9, walk_in)
    c.check("the player is inside the inn", c.state()["pos"][2] > door[2] + 1, c.state()["pos"])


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
    c.op("time set midnight")
    tp(c, x + .5, y + 1, z + 40.5, 0, -10)
    lamp = "tag=jaymoskingdoms.tower_lamp"
    up = c.until(lambda: where(c, lamp), 60, 1)
    if not c.check("a lookout with a lantern has the watch", up):
        return
    a, b, d = up[0]
    c.check("up on the deck", b > y + 4, up[0])
    tp(c, a, y + 1, d - 11, 0, -22)
    c.film("night: somebody stands on the deck of a small wooden watch tower under its roof, a lantern in one hand", 5)
    c.op(f"tp @e[{lamp},distance=..40,limit=1] {a + 5} {y + 1} {d - 3}")
    low = c.until(lambda: where(c, lamp) and where(c, lamp)[0][1] < b - 2, 5, .3)

    def climb(c):
        c.until(lambda: where(c, lamp)[0][1] > b - 1, 40, 1)
    c.film("the lookout, down on the ground, walks to the tower's ladder, climbs it and stands on the deck again", 6, climb)
    c.check("knocked off, they are back on the deck", low and where(c, lamp) and where(c, lamp)[0][1] > b - 1, where(c, lamp))


@scene("orc-camp-alarm", prs=[4005],
       needs="Strike one of an orc camp: a horn is blown, others answer, and its two drummers go to the big drums and pound them")
def orc_camp(c):
    c.stage()
    x, y, z = c.centre
    c.op("kingdom camp found orc")
    drummer = 'nbt={"fabric:attachments":{"jaymoskingdoms:war_drummer":1b}}'
    tp(c, x + .5, y + 1, z + 11.5, 180, 0)
    c.hud(False)
    c.film("an orc camp at peace: tents and a fire inside a stockade, orcs about, two big drums by the fire", 4)
    if not c.check("an orc was struck", strike(c)):
        return
    tp(c, x + .5, y + 1, z + 11.5, 180, 0)
    most = [0]

    def rouse(c):
        def blowing():
            most[0] = max(most[0], horns(c))
            return most[0] > 1
        c.until(blowing, 40, .7)
    c.film("the camp is roused: somebody raises a horn and blows, one or two more answer, the rest run to arms", 8, rouse)
    c.check("a horn is blown", most[0] > 0, most[0])
    c.check("another horn answers it", most[0] > 1, most[0])
    at = c.until(lambda: all(yes(c, f"entity @e[x={x + s + .5},y={y + 1},z={z + 2.5},distance=..3.5,{drummer}]") for s in (-3, 3)), 25, 1)
    c.check("a drummer stands at each big drum", at, where(c, drummer))
    c.film("two orcs with a bone in each hand pound the two big drums, arms going up and down", 6)


@scene("goblin-racket", prs=[4005],
       needs="A goblin village under attack keeps up a din that sends loose animals running")
def goblin_racket(c):
    c.stage()
    x, y, z = c.centre
    c.op("kingdom camp found goblin")
    tp(c, x + .5, y + 1, z + 11.5, 180, 0)
    for i in range(3):
        c.op(f'summon minecraft:sheep {x + 2 * i - 2} {y + 1} {z + 6} {{Tags:["crew_sheep{i}"],PersistenceRequired:1b}}')
    time.sleep(2)

    def flock():
        return [where(c, f"tag=crew_sheep{i}") for i in range(3)]

    def strayed(since):
        return sorted(((a[0][0] - b[0][0]) ** 2 + (a[0][2] - b[0][2]) ** 2) ** .5 for a, b in zip(since, flock()) if a and b)
    rest = flock(); time.sleep(6)
    calm = strayed(rest)
    c.note(f"sheep in six quiet seconds: {calm}")
    if not c.check("a goblin was struck", strike(c)):
        return
    tp(c, x + .5, y + 1, z + 11.5, 180, 0)
    before, far, blown = flock(), [0], [0]

    def din(c):
        def scared():
            blown[0] = max(blown[0], horns(c))
            far[0] = max([far[0]] + strayed(before)[-2:-1])
            return blown[0] and far[0] > 8
        c.until(scared, 45, .7)
    c.film("goblins among mushroom huts are roused: a horn, arms swinging as they make a racket, and the sheep bolt", 8, din)
    c.check("the village's horn is blown", blown[0], blown[0])
    c.check("two sheep or more have run", far[0] > 8, far[0])


@scene("barbarian-camp", prs=[3685, 4005],
       needs="A new barbarian camp is a wide square of real tents with the chief's great tent and a cage pen, and its horn calls and is answered")
def barbarian_camp(c):
    c.stage(size=32)
    x, y, z = c.centre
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
    if not c.check("a barbarian was struck", strike(c)):
        return
    tp(c, x + .5, y + 1, z + 9.5, 180, 0)
    most = [0]

    def rouse(c):
        def blowing():
            most[0] = max(most[0], horns(c))
            return most[0] > 1
        c.until(blowing, 40, .7)
    c.film("the camp is roused: one raises a horn and stands blowing it, another answers", 8, rouse)
    c.check("a horn is blown and answered", most[0] > 1, most[0])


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
        c.op("time set 12600")
        c.film("dusk: black iron street lamps in two rows come alight one after another", 8, lambda c: c.until(lambda: count(c, lit, *box) == 12, 50, 1))
        c.check("all lit after dusk", count(c, lit, *box) == 12, count(c, lit, *box))
        c.op("time set midnight")
        c.op("item replace entity @s weapon.mainhand with jaymoskingdoms:gas_lamp")
        c.look_at((x + .5, y + 1, z + 2.5)); time.sleep(.3); c.use()
        c.check("one set down at night is lit at once", c.until(lambda: yes(c, f"block {x} {y + 1} {z + 2} {lit}"), 4, .3))
        c.op("item replace entity @s weapon.mainhand with minecraft:air")
        c.look(0, 5)
        c.film("midnight: the street's lamps burn and light the stone round them", 4)
        c.op("time set 23600")
        c.film("first light: the lamps go out one after another", 8, lambda c: c.until(lambda: count(c, lit, *box) == 0, 50, 1))
        c.check("all out after dawn", count(c, lit, *box) == 0, count(c, lit, *box))
    finally:
        c.op("gamerule random_tick_speed 3")


@scene("siege-tower", prs=[3772],
       needs="A siege tower goes up under seven hammer strikes, carries a player to its top and onto the wall, and lets them down behind it")
def siege_tower(c):
    c.stage()
    x, y, z = c.centre
    c.op(f"fill {x - 5} {y + 1} {z + 6} {x + 5} {y + 6} {z + 12} minecraft:stone_bricks")
    tp(c, x + .5, y + 1, z + 1.5)
    c.op("gamemode survival @s")
    c.op("item replace entity @s weapon.mainhand with jaymoskingdoms:siege_tower_plans")
    c.look_at((x + .5, y + 1, z + 4.5)); time.sleep(.3); c.use()
    tower = "@e[type=jaymoskingdoms:siege_tower,distance=..20,limit=1]"
    built = lambda: number(c, tower + " built")
    if not c.check("the plans are laid out", c.until(lambda: built() == 0, 6)):
        return
    c.op("item replace entity @s weapon.mainhand with jaymospowers:iron_forge_hammer")
    c.op("item replace entity @s weapon.offhand with minecraft:air")
    c.look_at((x + .5, y + 2.4, z + 4.5)); time.sleep(.3)
    c.attack(); time.sleep(1.5)
    c.check("nothing goes up without the makings", built() == 0, built())
    parts = ["oak_log 16"] * 2 + ["oak_planks 16"] * 2 + ["oak_log 16", "string 16", None]
    c.view("behind")

    def raise_it(c):
        for n, part in enumerate(parts):
            item = "minecraft:" + part if part else 'tconstruct:large_plate[tconstruct:material="tconstruct:iron"] 4'
            c.op(f"item replace entity @s weapon.offhand with {item}")
            for _ in range(3):
                c.look_at((x + .5, y + 2.4, z + 4.5)); c.attack()
                if c.until(lambda: (built() or 0) > n, 2.5, .3):
                    break
    c.film("strike by strike a wooden tower grows before the player: posts, floors, plank skin, a platform on top", 8, raise_it)
    if not c.check("seven strikes finish it", built() == 7, built()):
        return
    c.op("item replace entity @s weapon.mainhand with minecraft:air")

    def over(c):
        c.look_at((x + .5, y + 2.4, z + 4.5)); time.sleep(.3); c.use()
        c.until(lambda: c.state()["pos"][1] > y + 6.5, 5, .2)
        c.look(0, 10); time.sleep(1); c.hold("key.forward")
        c.until(lambda: c.state()["pos"][2] > z + 7, 8, .1)
        c.let_go("key.forward")
    c.film("the player climbs to the tower's top and walks off it onto the stone wall, without falling through", 6, over)
    at = c.state()["pos"]
    c.check("up the tower and onto the wall", at[1] > y + 6.5 and at[2] > z + 6, at)
    tp(c, x + .5, y + 7, z + 4.5, 0, 90)
    time.sleep(.5); c.use()
    c.view("first")
    down = c.until(lambda: c.state()["pos"][1] < y + 2 and c.state()["pos"][2] < z + 4, 5)
    c.check("used from its top, down behind it", down, c.state()["pos"])


def raise_building(c, entry, wide, deep, ahead):
    """Founds a village twenty blocks behind and has its builders put one building up on a plot at once."""
    x, y, z = c.centre
    tp(c, x + .5, y + 1, z - 19.5)
    c.op("kingdom found village")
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
    c.op("item replace entity @s hotbar.5 with minecraft:emerald 16")
    time.sleep(1)

    def bathe(c):
        c.look(-50, 5, 1200); time.sleep(1.5); c.look(50, 5, 1200); time.sleep(1.5)
        c.look_at((a + .5, y + 1.8, d + .5)); time.sleep(.4); c.use()
    c.film("inside a warm bath room of tubs, benches and towels the player uses a tub: a splash, and a line says they bathed and what it cost", 8, bathe)
    c.check("the worn helmet is mended by half", yes(c, "items entity @s armor.head minecraft:iron_helmet[minecraft:damage=50]"),
            c.op("data get entity @s equipment.head"))
    left = re.search(r"Found (\d+)", c.op("clear @s minecraft:emerald 0"))
    c.check("it was paid for", left and int(left[1]) < 16, left and left[1])


@scene("guild-tavern", prs=[3742, 4374],
       needs="A village raises one of the adventurers' guild's big taverns, and it flies the banners of one of the guild's three houses")
def guild_tavern(c):
    c.stage()
    x, y, z = c.centre
    if not raise_building(c, "tavern", 28, 28, 8):
        return
    box = (x - 14, y, z - 6), (x + 14, y + 22, z + 23)
    c.check("a kitchen's smoker and the guild's bounty board are in it",
            count(c, "minecraft:smoker", *box) and count(c, "jaymoskingdoms:bounty_board", *box))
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
    tp(c, x + .5, y + 1, z - 12.5, 180, 0)
    c.check("it follows its player out", c.until(lambda: c.near("bronze_owl", 7), 20), where(c, owl))
    c.op("item replace entity @s weapon.mainhand with minecraft:air")
    c.op("effect give @s minecraft:resistance 120 4 true")
    c.op("gamemode survival @s")
    c.op('summon minecraft:husk ~ ~ ~-9 {Tags:["crew_foe"],PersistenceRequired:1b}')
    hp = lambda: number(c, "@e[tag=crew_foe,distance=..60,limit=1] Health")
    first = c.until(hp, 5) or 0

    def fight(c):
        end = time.time() + 35
        while time.time() < end and hp():
            foe = c.near("husk", 30)
            if foe:
                c.look_at(foe[0])
            time.sleep(.5)
    c.film("the owl dives at the husk that comes for the player, again and again, while the player does nothing", 8, fight)
    left = hp() or 0
    c.check("the owl hurt the husk", first and left < first, f"{first} -> {left}")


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
    c.check("nine golems keep their gear", c.until(lambda: many(c, 'tag=crew_golem,nbt={"fabric:attachments":{"jaymoskingdoms:golem_gear":{pieces:63}}}') == 9, 10))
    c.hud(False)
    for n in range(3):
        tp(c, x + 12.5 - 12 * n, y + 1, z + 1.5, 0, -8)
        c.film("iron golems, left to right: " + "; ".join(f"{s}: {look}" for s, look in sets[3 * n:3 * n + 3]) + ". The armour sits on the body, nothing floats", 4)
    c.op("kill @e[tag=crew_golem,distance=..60]")
    tp(c, x + .5, y + 1, z + 1.5, 0, 0)
    c.op(f"summon minecraft:iron_golem {x} {y + 1} {z + 9} {{Tags:[\"crew_fighter\"],{gear('warlord')}}}")
    for i in (-3, 0, 3):
        c.op(f'summon minecraft:husk {x + i} {y + 1} {z + 16} {{Tags:["crew_foe"],PersistenceRequired:1b}}')
    c.film("the horned golem in red plate goes for three husks, its axes swinging one after the other", 8,
           lambda c: c.until(lambda: not many(c, "tag=crew_foe"), 40, 1))
    c.check("it beat the husks", not many(c, "tag=crew_foe"), many(c, "tag=crew_foe"))
    it = "@e[tag=crew_fighter,distance=..60,limit=1]"
    worn = lambda: number(c, it + ' "fabric:attachments"."jaymoskingdoms:golem_gear".pieces')
    whole = worn()

    def hurt(c):
        for _ in range(6):
            golem = c.near("iron_golem", 40)
            if golem:
                c.look_at(golem[0])
            c.op(f"damage {it} 20 minecraft:generic")
            time.sleep(1.5)
    c.film("as the golem is hurt its plates break off with sparks of iron: first the shoulders, then the helm", 9, hurt)
    c.check("it lost pieces of its armour", whole and (worn() or 0) < whole, f"{whole} -> {worn()}")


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
    c.view("behind")

    def rise(c):
        c.hold("key.jump")
        c.until(lambda: where(c, ship)[0][1] > low + 9, 30, .5)
        c.let_go("key.jump")
    c.film("the player at the wheel of a small wooden deck hung under a red balloon; she lifts off the floor and climbs", 6, rise)
    top = where(c, ship)[0]
    if not c.check("she climbs for her pilot", top[1] > low + 6, f"{low} -> {top[1]}"):
        return

    def tear(c):
        for off in (3, -3, 0, 4, -4):
            at = where(c, ship)
            if not at or at[0][1] < top[1] - 1:
                break
            a, b, d = at[0]
            c.op(f"summon minecraft:tnt {a} {b + 5.5} {d + off} {{fuse:1}}")
            time.sleep(2)
        end = time.time() + 20
        while time.time() < end and where(c, ship):
            seen = c.near("jaymoskingdoms:ship", 48)
            if seen:
                c.look_at(seen[0])
            time.sleep(.7)
    c.view("first")
    c.film("explosions tear the red balloon to rags; the ship drops and crashes on the floor in smoke and splinters", 8, tear)
    down = where(c, ship)
    c.check("she came down", not down or down[0][1] < top[1] - 5, down)
    wheel = count(c, "jaymoskingdoms:ship_helm", (x - 20, y + 1, z - 14), (x + 20, y + 9, z + 24))
    c.check("she lies on the floor as a wreck", wheel, wheel)

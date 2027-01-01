"""Creatures and bosses: they come, look right, fight and fall."""
import math
import re
import time

import crew
from scene import *


def life(c):
    return float(c.state().get("health", "0/0").split("/")[0])


def number(answer):
    """The number at the end of what /data get answered, or None."""
    m = re.search(r"data: (-?[\d.]+)", answer)
    return float(m[1]) if m else None


def one(kind):
    return f"@e[type={kind},limit=1,sort=nearest,distance=..90]"


def found(c, kind, r=60):
    """The nearest of exactly this kind, or None."""
    return next((n for n in c.near(kind, r) if n["kind"].split(":")[-1] == kind), None)


def riding(c):
    return "entity data" in c.op("execute on vehicle run data get entity @s Pos")


def left(c, item):
    """It was dropped here, or is already in the bag."""
    return "passed" in c.op(f"execute if items entity @s container.* {item}") or "passed" in c.op(f'execute if entity @e[type=minecraft:item,distance=..50,nbt={{Item:{{id:"{item}"}}}}]')


def clear_floor(c):
    """(what an earlier scene built on this spot is still there)"""
    c.op("fill ~-24 ~ ~-24 ~24 ~11 ~24 minecraft:air")
    c.op("effect clear @s")
    c.op("clear @s")


def fighter(c):
    """Able to be hurt, and to stand a minute of it."""
    for effect in ("resistance 600 3", "health_boost 600 19", "instant_health 1 6", "night_vision 600 0"):
        c.op(f"effect give @s minecraft:{effect} true")
    c.op("item replace entity @s weapon.mainhand with minecraft:netherite_sword")
    c.op("gamemode survival @s")
    c.until(lambda: life(c) > 60, 8)


def rest(c):
    c.op("gamemode creative @s")
    c.op("effect clear @s")
    c.op("clear @s")


def fight(c, kind, seconds, blow=0, eye=None, stop=None):
    """Faces it for a while, striking if blow is given. Says how low the player got, and what was seen about."""
    saw = dict(low=life(c), foe=None, kinds=set())
    x, y, z = c.centre
    end = time.time() + seconds
    while time.time() < end and not (stop and stop()):
        near = c.near("", 60)
        saw["kinds"] |= {n["kind"].split(":")[-1] for n in near}
        foe = next((n for n in near if n["kind"].split(":")[-1] == kind), None)
        s = c.state()
        saw["low"] = min(saw["low"], float(s["health"].split("/")[0]))
        if math.hypot(s["pos"][0] - x, s["pos"][2] - z) > 21 or s["pos"][1] < y:
            c.op(f"tp @s {x} {y + 1} {z}")         # (thrown off the floor)
        if foe:
            saw["foe"] = foe
            c.look_at((foe["pos"][0], foe["pos"][1] + eye, foe["pos"][2]) if eye else foe)
            if blow:
                c.attack()
                c.op(f"damage {one(foe['kind'])} {blow} minecraft:player_attack by @s")
        time.sleep(.4)
    return saw


def loses(c, kind, damage):
    """How much health this damage takes from it."""
    before = found(c, kind)["hp"]
    c.op(f"damage {one('jaymoskingdoms:' + kind)} {damage}")
    time.sleep(1.5)
    after = found(c, kind)
    return before - (after["hp"] if after else 0)


@scene("storm-titan", prs=[2570, 2768, 3481], needs="A sigil on the storm altar wakes the Storm Titan; it has an entrance, three stages and a hoard")
def storm_titan(c):
    titan = one("jaymoskingdoms:storm_titan")
    c.stage()
    c.view("first")
    clear_floor(c)
    c.op("kingdom bossintro reset")
    c.op("setblock ~ ~ ~3 jaymoskingdoms:storm_altar")
    c.op("item replace entity @s weapon.mainhand with jaymoskingdoms:storm_sigil")
    x, y, z = c.centre
    c.look_at((x + .5, y + 1.6, z + 3.5))
    c.film("sparks draw in over the altar, the Storm Titan wakes behind it, and the camera flies out to it as it roars, then back into the player's eyes", 16, lambda c: (time.sleep(1), c.use()))
    if not c.check("the sigil woke the titan", found(c, "storm_titan")):
        return
    fighter(c)
    start, saw = life(c), {}
    c.film("first stage: the titan fights with lightning and wind. Its bar has a name, two notches and three gems", 12, lambda c: saw.update(fight(c, "storm_titan", 11)))
    c.check("it hurt the player", saw["low"] < start, f"{start} -> {saw['low']}")
    stage = lambda: number(c.op(f"data get entity {titan} Stage"))
    c.film("worn down, it stops twice to change: a little bigger, glowing veins, a banner naming the new stage", 40, lambda c: fight(c, "storm_titan", 40, 60, stop=lambda: stage() == 2))
    c.check("it reached its third stage", stage() == 2, stage())
    c.film("third stage: a ring of storm with gaps in it, and a hint above the hotbar how to live through it", 10, lambda c: fight(c, "storm_titan", 9))
    c.film("the last blows: the titan dies, seen by its own camera", 16, lambda c: fight(c, "storm_titan", 15, 60, stop=lambda: not found(c, "storm_titan")))
    c.check("it is dead", c.until(lambda: not found(c, "storm_titan"), 10))
    c.check("it left its core", c.until(lambda: left(c, "jaymoskingdoms:storm_titan_core"), 8))
    rest(c)


@scene("night-lich", prs=[3416], needs="Four soul stars on four altars call the Night Lich, who fights from the air with comets, frost and phantoms")
def night_lich(c):
    c.stage()
    c.view("first")
    clear_floor(c)
    c.op("kingdom bossintro reset")
    x, y, z = c.centre
    spots = [(0, -6), (6, 0), (-6, 0), (0, 6)]
    for dx, dz in spots:
        c.op(f"setblock {x + dx} {y + 1} {z + dz} jaymoskingdoms:chiseled_stone_altar")
    c.op("item replace entity @s weapon.mainhand with jaymoskingdoms:soul_star 4")

    def light(c):
        for dx, dz in spots:
            c.op(f"tp @s {x + dx * .5 + .5} {y + 1} {z + dz * .5 + .5}")
            time.sleep(.6)
            c.look_at((x + dx + .5, y + 1.8, z + dz + .5))
            time.sleep(.4)
            c.use()
            lit = f"execute if block {x + dx} {y + 1} {z + dz} jaymoskingdoms:chiseled_stone_altar[lit=true]"
            if not c.until(lambda: "passed" in c.op(lit), 2):
                c.use()
            time.sleep(.5)
        time.sleep(9)
    c.film("a star set on each altar lights it; at the fourth the altars crumble, the Night Lich comes and day turns to night", 20, light)
    if not c.check("four stars called the lich", found(c, "night_lich")):
        return
    fighter(c)
    start, saw = life(c), {}
    c.film("the lich flies round at a distance and throws comets and blue frost, or calls a phantom out of a rune", 20, lambda c: saw.update(fight(c, "night_lich", 19)))
    c.check("it threw something or called a phantom", saw["kinds"] & {"comet", "lich_missile", "phantom"}, saw["kinds"])
    c.check("it hurt the player", saw["low"] < start, f"{start} -> {saw['low']}")
    c.film("worn down, it rages: many comets, crossing volleys, phantoms one after another", 22, lambda c: (fight(c, "night_lich", 8, 30, stop=lambda: (found(c, "night_lich") or {"hp": 0})["hp"] < 140), fight(c, "night_lich", 12)))
    c.film("the last blows: the lich dies and its phantoms with it", 14, lambda c: fight(c, "night_lich", 13, 60, stop=lambda: not found(c, "night_lich")))
    c.check("it and its phantoms are gone", c.until(lambda: not found(c, "night_lich") and not found(c, "phantom"), 12))
    rest(c)


@scene("nether-gauntlet", prs=[3416], needs="Breaking the carved stone frees the Nether Gauntlet; only its eye can be hurt, and dying it leaves a chest")
def nether_gauntlet(c):
    c.stage()
    c.view("first")
    clear_floor(c)
    c.op("kingdom bossintro reset")
    x, y, z = c.centre
    c.op("fill ~-14 ~-3 ~-14 ~14 ~-2 ~14 minecraft:obsidian")      # (its fists break the floor)
    c.op("fill ~-1 ~2 ~4 ~1 ~2 ~6 jaymoskingdoms:sealed_blackstone")
    for dx, dz in ((0, 5), (0, 4), (0, 6), (1, 5), (-1, 5)):
        c.op(f"setblock ~{dx} ~3 ~{dz} jaymoskingdoms:gauntlet_blackstone")
    time.sleep(1)
    c.look_at((x + .5, y + 4.5, z + 4.5))

    def free(c):
        time.sleep(1.5)
        c.attack(300)
    c.film("the carved stone breaks, a huge iron hand rises out of the shrine and the shrine crumbles away", 14, free)
    if not c.check("the hand rose", found(c, "nether_gauntlet")):
        return
    c.op(f"tp @s {x + .5} {y + 1} {z + 10.5} 180 -15")      # (it looks along +z)
    fighter(c)
    at = found(c, "nether_gauntlet")["pos"]
    c.film("it hangs quite still, an eye in its palm", 4)
    c.check("it waits until it is struck", math.dist(at, found(c, "nether_gauntlet")["pos"]) < 1)
    start, saw = life(c), {}
    c.film("struck, it flies at the player: punches that burst, a laser out of its eye, then a swirling punch and a darkness", 30,
        lambda c: (fight(c, "nether_gauntlet", 5, 20, 1.6), saw.update(fight(c, "nether_gauntlet", 24, eye=1.6))))
    c.check("it hurt the player", saw["low"] < start, f"{start} -> {saw['low']}")
    c.check("blows on the eye hurt it", saw["foe"] and saw["foe"]["hp"] < 250, saw["foe"])
    end = {}
    c.film("the last blows: the hand bursts, leaving veins of netherrack and a chest", 28,
        lambda c: end.update(fight(c, "nether_gauntlet", 24, 60, 1.6, stop=lambda: not found(c, "nether_gauntlet"))))
    c.check("it is dead", c.until(lambda: not found(c, "nether_gauntlet"), 8))
    if end["foe"]:
        bx, by, bz = (math.floor(v) for v in end["foe"]["pos"])
        c.check("it left a chest", any("passed" in c.op(f"execute if block {bx + i} {by + j} {bz + k} minecraft:chest") for i in (0, -1, 1) for j in (1, 0, 2) for k in (0, -1, 1)))
    rest(c)


@scene("void-blossom", prs=[3448], needs="The Void Blossom rises from the floor, strikes with spikes, heals from blossoms it grows, and leaves its thorns")
def void_blossom(c):
    c.stage()
    c.view("first")
    clear_floor(c)
    c.op("kingdom bossintro reset")
    c.op("setblock ~ ~ ~8 jaymoskingdoms:void_blossom_block")
    c.film("a giant thorned flower rises from the floor and the camera flies out to it", 12)
    if not c.check("it rose", found(c, "void_blossom")):
        return
    fighter(c)
    start, saw = life(c), {}
    c.film("spikes burst up under the player, and rings of spikes roll out from its roots", 16, lambda c: saw.update(fight(c, "void_blossom", 15)))
    c.check("its spikes hurt the player", saw["low"] < start, f"{start} -> {saw['low']}")
    bx, by, bz = (math.floor(v) for v in found(c, "void_blossom")["pos"])
    ring = [(15, 0), (11, 11), (0, 15), (-11, 11), (-15, 0), (-11, -11), (0, -15), (11, -11)]
    grown = lambda: [(bx + i, by + 1, bz + k) for i, k in ring if "passed" in c.op(f"execute if block {bx + i} {by + 1} {bz + k} jaymoskingdoms:void_blossom")]
    c.film("below three quarters it grows a ring of small pink blossoms on moss", 20,
        lambda c: (fight(c, "void_blossom", 8, 40, stop=lambda: (found(c, "void_blossom") or {"hp": 0})["hp"] < 262), c.until(lambda: len(grown()) >= 7, 14)))
    blossoms = grown()
    if c.check("healing blossoms grew", len(blossoms) >= 4, blossoms):
        i, j, k = blossoms[0]
        c.op(f"tp @s {i + .5 - (i > bx) * 2 + (i < bx) * 2} {j - 1} {k + .5 - (k > bz) * 2 + (k < bz) * 2}")
        time.sleep(1)
        c.look_at((i + .5, j + .4, k + .5))
        c.attack(300)
        c.check("a blow breaks one", c.until(lambda: (i, j, k) not in grown(), 4))
        c.op(f"tp @s {c.centre[0]} {c.centre[1] + 1} {c.centre[2]}")
    c.film("the last blows: petals fly, the flower topples", 20, lambda c: fight(c, "void_blossom", 18, 50, stop=lambda: not found(c, "void_blossom")))
    c.check("it is dead", c.until(lambda: not found(c, "void_blossom"), 10))
    c.check("it left a void thorn", c.until(lambda: left(c, "jaymoskingdoms:void_thorn"), 6))
    rest(c)


@scene("rime-giant-and-spectre", prs=[3412], needs="The Rime Giant smashes, hates fire and shatters; the Rime Spectre chills and only magic hurts it in full")
def rime(c):
    c.stage()
    c.view("first")
    clear_floor(c)
    c.op("summon jaymoskingdoms:rime_giant ~ ~ ~9 {PersistenceRequired:1b}")
    if c.check("the giant is there", c.until(lambda: found(c, "rime_giant"), 10)):
        frost, fire = loses(c, "rime_giant", "10 minecraft:freeze"), loses(c, "rime_giant", "10 minecraft:on_fire")
        c.check("frost does nothing to it and fire twice as much", frost < 1 and fire > 15, f"frost {frost}, fire {fire}")
        fighter(c)
        start, saw = life(c), {}
        c.film("a see-through giant of ice walks up and brings both fists down on the ground", 14, lambda c: saw.update(fight(c, "rime_giant", 13)))
        c.check("its smash hurt the player", saw["low"] < start, f"{start} -> {saw['low']}")
        c.film("struck dead it stands a moment, then shatters into ice", 7, lambda c: fight(c, "rime_giant", 5, 80, stop=lambda: not found(c, "rime_giant")))
        c.check("it is gone", c.until(lambda: not found(c, "rime_giant"), 6))
    c.op(f"tp @s {c.centre[0]} {c.centre[1] + 1} {c.centre[2]} 0 0")
    c.op("summon jaymoskingdoms:rime_spectre ~ ~1 ~6 {PersistenceRequired:1b}")
    if c.check("the spectre is there", c.until(lambda: found(c, "rime_spectre"), 10)):
        fighter(c)
        cold = []
        c.film("a see-through ghost of frost drifts about, then hangs still and breathes a beam of frost at the player", 14,
            lambda c: fight(c, "rime_spectre", 13, stop=lambda: cold.append(number(c.op("data get entity @s TicksFrozen")) or 0)))
        c.check("it chilled the player", max(cold or [0]) > 0, max(cold or [0]))
        steel, magic = loses(c, "rime_spectre", "5 minecraft:player_attack by @s"), loses(c, "rime_spectre", "5 minecraft:magic")
        c.check("steel does a tenth, magic all", 0 < steel < 1.5 and magic >= 4, f"steel {steel}, magic {magic}")
    rest(c)


@scene("dragons-at-rest", prs=[4617, 4626], needs="Notus, Boreas, Zephyrus and Aetherion walk and stand on four feet with their wings folded")
def dragons(c):
    c.stage()
    c.view("first")
    clear_floor(c)
    c.hud(False)
    x, y, z = c.centre
    for name, row in (("notus", -15), ("boreas", -5), ("zephyrus", 5), ("aetherion", 15)):
        kind = name + "_dragon"
        c.op(f"tp @s {x - 20} {y + 1} {z + row} -90 0")
        time.sleep(1)
        c.op(f"kingdom dragon {name} tame")
        c.op(f"tp @s {x + 4} {y + 1} {z + row} 90 0")
        if not c.check(name + ": it is there", c.until(lambda: found(c, kind), 10)):
            continue
        c.look_at(found(c, kind))
        c.film(f"{name.title()} walks up to its rider on four feet, neck up, wings folded along its sides, then stands", 7)
        d = found(c, kind)
        c.check(name + ": it came on foot", d and d["dist"] < 13 and abs(d["pos"][1] - y - 1) < .7, d)
        if d:
            c.op(f"tp @s {d['pos'][0]} {y + 1} {d['pos'][2] - 9} 0 0")      # (nearer than it follows from: it stays)
            time.sleep(1)
            c.look_at(found(c, kind) or d)
            c.film(f"{name.title()} standing, from the side: level, not reared up, no wing through its body or up like a board", 4)
        c.op(f"kill {one('jaymoskingdoms:' + kind)}")


@scene("aether-dragon-ride", prs=[4083, 4626], needs="The Aether Dragon is climbed by its wing, blows a gale, flies, lands and folds its feathers")
def aether_dragon(c):
    c.stage()
    c.view("first")
    clear_floor(c)
    c.op("kingdom dragon aether tame")
    for dx in (-2, 0, 2):
        c.op(f"summon minecraft:pig ~{dx} ~ ~-9")
    if not c.check("it is there", c.until(lambda: found(c, "aether_dragon"), 10)):
        return
    c.op("tp @s ~ ~ ~1.5 0 0")
    time.sleep(1)

    def mount(c):
        for _ in range(3):
            c.look_at(found(c, "aether_dragon"))
            time.sleep(.5)
            c.use()
            if c.until(lambda: riding(c), 5):
                return
    c.film("a white-feathered dragon with a gold crest; the player climbs onto its back", 8, mount)
    if not c.check("the player rides it", riding(c)):
        return
    c.view("behind")
    c.look(180, 5)
    time.sleep(1)
    hp = lambda: sum(p["hp"] for p in c.near("minecraft:pig"))
    before = hp()
    c.film("it blows a gale from its mouth that hurls the pigs back", 6, lambda c: (c.hold("key.jaymoskingdoms.dragon_breath"), time.sleep(4), c.let_go("key.jaymoskingdoms.dragon_breath")))
    c.check("the gale hurt the pigs", hp() < before, f"{before} -> {hp()}")
    ground, top = c.state()["pos"][1], []

    def fly(c):
        c.hold("key.jump")
        c.until(lambda: top.append(c.state()["pos"][1]) or top[-1] > ground + 14, 7, .2)
        c.let_go("key.jump")
        c.until(lambda: c.state()["pos"][1] < ground + .8, 14)
        time.sleep(3)
    c.film("it takes off with wide slow wingbeats, comes down, and folds its wings along its sides", 14, fly)
    c.check("it flew", max(top) > ground + 6, f"{ground} -> {max(top)}")
    c.check("it landed with its rider", c.state()["pos"][1] < ground + 1 and riding(c), c.state()["pos"])
    c.key("key.sneak", 400)
    c.check("the player got off", c.until(lambda: not riding(c), 5))
    c.view("first")
    d = found(c, "aether_dragon")
    if d:
        c.op(f"tp @s {d['pos'][0] - 9} {c.centre[1] + 1} {d['pos'][2]}")
        time.sleep(1)
        c.look_at(d)
        c.film("the dragon standing, from the side, its feathered wings folded", 4)


@scene("pallbearer", prs=[4620], needs="A giant a hundred blocks tall walks up, stamps, is brought to its knees, and a Tinkerer climbs in and walks it")
def pallbearer(c):
    c.stage()
    c.view("first")
    clear_floor(c)
    c.op("fill ~-30 ~-1 ~-20 ~30 ~-1 ~90 minecraft:grass_block")      # (its feet crush what was built, never the land)
    c.op("kingdom class set @s tinkerer")
    c.calm(3)
    c.look(0, -30)
    giant = lambda: found(c, "pallbearer", 200)
    try:
        c.film("far off, a faceless giant in black plates gets up off the ground, a hundred blocks tall", 8, lambda c: (time.sleep(1), c.op("blackshell giant")))
        if not c.check("it got up", giant()):
            return
        far = giant()["dist"]
        fighter(c)
        start, low, near = life(c), [], []

        def watch(c):
            end = time.time() + 26
            while time.time() < end:
                g = giant()
                low.append(life(c)); near.append(g["dist"] if g else far)
                time.sleep(.5)
        c.film("it walks up, each foot staying where it was put, then stamps on a marked place and a ring runs out over the ground", 27, watch)
        c.check("it walked to the player", min(near) < far - 15, f"{far} -> {min(near)}")
        c.check("its stamp hurt the player", min(low) < start, f"{start} -> {min(low)}")
        rest(c)
        g = giant()
        c.look_at((g["pos"][0], g["pos"][1] + 25, g["pos"][2]))
        chest = lambda: next((j for j in c.near("pallbearer_joint", 120) if "chest" in j["name"]), None)
        c.film("its knees break: it sinks down and bows, its chest open", 8, lambda c: c.op("blackshell giant down"))
        if not c.check("its chest is open", c.until(chest, 8)):
            return
        x, y, z = chest()["pos"]
        c.op(f"tp @s {x} {y} {z - 7.5} 0 -10")
        time.sleep(1)
        c.look_at((x, y + 3, z))
        time.sleep(.5)
        c.use()
        if c.check("a Tinkerer climbs in", c.until(lambda: riding(c) and c.state()["pos"][1] > y + 50, 12), c.state()["pos"]):
            c.view("behind")
            c.film("seen from behind, the giant walks where the player goes, then stamps", 12, lambda c: (c.hold("key.forward"), time.sleep(5), c.let_go("key.forward"), c.attack(), time.sleep(4)))
            c.check("it went with the player", abs(c.state()["pos"][2] - z) > 4 or abs(c.state()["pos"][0] - x) > 4, c.state()["pos"])
    finally:
        c.op("blackshell giant end")
        c.view("first")
        rest(c)
        x, y, z = c.centre
        c.op(f"execute in minecraft:overworld run fill {x - 30} {y} {z + 25} {x + 30} {y} {z + 90} minecraft:air")


def wrong_things():
    """Where each of the four rooms can have its wrong thing, from where the player comes in, and what it then is."""
    lamps = ((-4, 0), (0, 0), (4, 0), (-4, -1), (4, -1), (-4, 3), (4, 3), (-4, 1), (0, -1), (4, 1))
    at = [(x, 3, z, "minecraft:soul_lantern") for x, z in lamps]
    for x in (-4, -2, 0, 2, 4):                    # the feast
        at += [(x, 0, -1, "minecraft:spruce_stairs[facing=south]"), (x, 0, 2, "minecraft:spruce_stairs[facing=north]")]
    at += [(-4, 1, 0, "jaymospowers:living_black"), (0, 1, 1, "jaymospowers:living_black"), (3, 1, 0, "minecraft:carved_pumpkin")]
    at += [(-2, 1, 1, "minecraft:black_candle"), (2, 1, 1, "minecraft:black_candle")]
    at += [(0, 0, z, "minecraft:black_carpet") for z in range(-4, 6)]      # the wedding
    at += [(x, 1, z, "minecraft:potted_wither_rose") for x in (-6, 6) for z in (-1, 1, 3)]
    at += [(x, h, -4, "minecraft:bone_block") for x in range(-7, -2) for h in range(min(2, -3 - x) + 1)]      # the harvest
    at += [(7 - i, 0, -5, "minecraft:carved_pumpkin") for i in range(4)] + [(7, 0, i - 3, "jaymospowers:reef_hide") for i in range(4)]
    at += [(x, 0, z, "minecraft:dead_bush") for x in (-7, -6) for z in range(4)]
    at += [(x, 0, z, "minecraft:black_carpet") for x in range(-3, 4) for z in range(-2, 2) if x]      # the first steps
    at += [(x, h, z, "minecraft:black_stained_glass_pane") for x, h in ((-8, 1), (8, 2)) for z in (-3, -1, 1, 3)]
    return at + [(-7, h, -5, "jaymospowers:reef_hide") for h in range(3)] + [(7, 1, -5, "minecraft:potted_dead_bush")]


@scene("unburied", prs=[4623], needs="A hand on a cocoon leads into a sleeper's best day; striking what is wrong there wakes them; a Star Piece cuts the thread")
def unburied(c):
    c.stage()
    c.view("first")
    clear_floor(c)
    home, dream = c.state()["world"], lambda: c.state().get("world") == "jaymospowers:best_day"
    c.op("blackshell unburied reset")
    c.op("blackshell unburied")
    try:
        if not c.check("the Reef has the giant", c.until(lambda: c.state().get("world") not in (None, home), 40), c.state().get("world")):
            return

        def cocoon():
            for yaw in (0, 90, 180, -90):
                c.look(yaw, 25)
                time.sleep(.6)
                if re.search("pale_cocoon|^entity", str(c.state().get("aim"))):
                    return True
        if not c.check("a pale cocoon stands by the player", c.until(cocoon, 25), c.state().get("aim")):
            return
        c.film("on a vast pale dead body in the dark: a cocoon with somebody asleep in it", 4)
        c.use()
        if not c.check("a hand on it leads into the dream", c.until(dream, 30), c.state().get("world")):
            return
        time.sleep(2)
        px, py, pz = c.state()["pos"]
        mx, my, mz = math.floor(px), math.floor(py), math.floor(pz) - 4
        c.film("a small bright room with people in it on a good day, and one thing in it that doesn't belong", 7, lambda c: (c.look(150, 10, 1500), time.sleep(2), c.look(210, 10, 2500)))
        wrong = next(((mx + x, my + h, mz + z, b) for x, h, z, b in wrong_things() if "passed" in c.op(f"execute if block {mx + x} {my + h} {mz + z} {b}")), None)
        if not c.check("one thing in the room is wrong", wrong):
            return
        for sx, sz in ((0, 4), (5, 3), (-5, 3), (5, -2), (-5, -2), (0, -3)):      # (from somewhere it can be seen and reached)
            c.op(f"tp @s {mx + sx + .5} {my + .1} {mz + sz + .5}")
            time.sleep(.7)
            c.look_at((wrong[0] + .5, wrong[1] + (.05 if "carpet" in wrong[3] else .4), wrong[2] + .5))
            time.sleep(.5)
            if f"at {wrong[0]}, {wrong[1]}, {wrong[2]}" in str(c.state().get("aim")):
                break
        c.film("struck, the wrong thing breaks, everybody turns to look, and the player wakes beside the cocoon, which falls in under a beam of light", 9, lambda c: (time.sleep(.5), c.attack(200)))
        if c.check("striking it ends the dream", c.until(lambda: not dream(), 15), c.state().get("aim")):
            n = re.search(r"(\d+) of (\d+) are asleep", c.op("blackshell unburied"))
            c.check("one fewer is asleep", n and int(n[1]) == int(n[2]) - 1, n and n[0])
        c.op("blackshell unburied wake")
        c.op("effect give @s minecraft:slow_falling 60 0 true")
        c.op("item replace entity @s weapon.mainhand with jaymospowers:star_piece")
        c.op("blackshell unburied")                # (18 over the neck, where the thread hangs from)
        nx, ny, nz = (float(v) for v in re.findall(r"(-?[\d.]+)d", c.op("data get entity @s Pos")))
        c.op(f"tp @s {nx + 2.5} {ny - 30} {nz} 90 0")

        def cut(c):
            time.sleep(2)
            for _ in range(4):
                px, py, pz = c.state()["pos"]
                c.look_at((nx, py + 1.2, nz))
                time.sleep(.3)
                if "black_thread" in str(c.state().get("aim")):
                    c.use()
                    return
        c.film("a black thread hangs down from the neck; a Star Piece cuts it and it parts up and down", 9, cut)
        c.check("the thread is cut", "is cut" in c.op("blackshell unburied"))
    finally:
        c.op("blackshell unburied reset")
        x, y, z = c.centre
        c.op(f"execute in minecraft:overworld run tp @s {x} {y + 1} {z} 0 0")
        c.until(lambda: c.state().get("world") == home, 30)
        rest(c)


@scene("study-a-beast", prs=[4604], needs="Lock onto a fox, hold T to study it, then T opens its page in the Field Guide")
def study(c):
    c.stage()
    c.view("first")
    clear_floor(c)
    c.op("fieldguide revoke @s everything")
    c.op("summon minecraft:fox ~ ~ ~4 {NoAI:1b,Rotation:[90f,0f]}")
    if not c.check("the fox is there", c.until(lambda: found(c, "fox"), 10)):
        return
    c.look_at(found(c, "fox"))
    time.sleep(1)
    crew.call("mouse", button="middle", ms=900)
    time.sleep(1)
    page = lambda: "FieldGuideEntryScreen" in str(c.state().get("screen"))
    c.key("key.jaymospowers.inspect")
    c.check("no page before it is studied", not c.until(page, 2), c.state().get("screen"))
    c.film("a white dot on the fox, and at the right edge 'hold T: Study' with a bar that fills while T is held, then 'T: Show info'", 9,
        lambda c: (time.sleep(1.5), c.hold("key.jaymospowers.inspect"), time.sleep(5), c.let_go("key.jaymospowers.inspect")))
    c.close()
    time.sleep(1)
    c.key("key.jaymospowers.inspect", 150)
    c.check("T opens its page", c.until(page, 6), c.state().get("screen"))
    c.shot("the Field Guide open at the fox's page: its picture, name and lines")
    c.close()


@scene("hail-an-animal", prs=[2755], needs="Hail a cow and shoo it off; hail your own wolf and tell it to sit")
def hail(c):
    c.stage()
    c.view("first")
    clear_floor(c)

    def says(c, beast):
        """Holds the dot on it, goes one down the list and picks that."""
        c.look_at(found(c, beast))
        time.sleep(.5)
        crew.call("mouse", button="middle", ms=900)
        time.sleep(1)
        crew.call("scroll", by=-1)
        time.sleep(.7)
        c.attack()
        time.sleep(4)
    c.op("summon minecraft:cow ~ ~ ~6")
    if c.check("the cow is there", c.until(lambda: found(c, "cow"), 10)):
        was = found(c, "cow")
        c.film("a short list beside the cow (Speak softly, Shoo); Shoo is picked, the player's words show and the cow trots off", 9, lambda c: says(c, "cow"))
        now = found(c, "cow")
        c.check("the cow was sent off, not struck", now and now["dist"] > was["dist"] + 2.5 and now["hp"] == was["hp"], f"{was} -> {now}")
        crew.call("mouse", button="middle", ms=100)
    c.op("kill @e[type=minecraft:cow,distance=..60]")
    c.op("summon minecraft:wolf ~ ~ ~4")
    wolf = one("minecraft:wolf")
    c.op(f"data modify entity {wolf} Owner set from entity @s UUID")
    if c.check("the wolf is there", c.until(lambda: found(c, "wolf"), 10)):
        sits = lambda: "passed" in c.op(f"execute if data entity {wolf} {{Sitting:1b}}")
        before = sits()
        c.film("the list beside the player's own wolf (Pet, Sit, Come, Speak softly); Sit is picked and the wolf sits", 9, lambda c: says(c, "wolf"))
        c.check("the wolf sat when told", not before and sits())


@scene("space-beasts", prs=[4488], needs="Creatures of space: the void ray carries a rider, the rime stalker moves only when nobody looks")
def space_beasts(c):
    c.stage()
    c.view("first")
    clear_floor(c)
    x, y, z = c.centre

    def put(c, kind):
        c.op(f"tp @s {x} {y + 1} {z} 0 0")
        time.sleep(.5)
        c.op("uncharted beast " + kind)
        return c.check(kind + ": it is there", c.until(lambda: found(c, kind), 8))
    for kind, looks in (("nebula_strider", "a tall thing on long legs that walks on nothing"), ("cloudback", "a whale of the clouds"), ("mirehorn", "a big mossy horned grazer"),
            ("vapor_hound", "a hound of mist"), ("shard_skitterer", "a crawler of crystal, which bursts as it dies")):
        if put(c, kind):
            c.look_at(found(c, kind))
            c.film(f"{kind.replace('_', ' ')}: {looks}", 4, lambda c: (time.sleep(2.5), c.op(f"kill {one('jaymospowers:' + kind)}")))
    if put(c, "void_ray"):
        ray = one("jaymospowers:void_ray")
        c.op(f"data merge entity {ray} {{NoAI:1b}}")      # (it glides off before it can be reached)
        c.op(f"tp {ray} ~ ~ ~3.5")
        time.sleep(1)
        c.look_at(found(c, "void_ray"))
        time.sleep(.3)
        c.use()
        if c.check("a hand on the void ray, and the player rides it", c.until(lambda: riding(c), 5)):
            c.op("data merge entity @e[type=jaymospowers:void_ray,limit=1,sort=nearest] {NoAI:0b}")
            c.look(0, -35)
            c.view("behind")
            c.film("a great dark ray carries the player up where they look", 6)
            c.check("it carried the player up", c.state()["pos"][1] > y + 6, c.state()["pos"])
            c.op("ride @s dismount")
            c.view("first")
        c.op(f"kill {ray}")
    if put(c, "rime_stalker"):
        fighter(c)
        c.look_at(found(c, "rime_stalker"))
        time.sleep(3)
        a = found(c, "rime_stalker")
        c.film("watched, the tall ice stalker stands quite still", 4)
        b = found(c, "rime_stalker")
        c.check("it stands still while it is watched", a and b and math.dist(a["pos"], b["pos"]) < .6, f"{a} -> {b}")
        c.look(180, 0)
        c.view("front")
        c.film("the player looks away, and behind them the stalker comes", 5)
        d = found(c, "rime_stalker")
        c.check("it comes when nobody looks", b and d and d["dist"] < b["dist"] - 3, f"{b and b['dist']} -> {d and d['dist']}")
    c.view("first")
    rest(c)

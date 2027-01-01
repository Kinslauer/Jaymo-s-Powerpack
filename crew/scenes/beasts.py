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


def blink(seconds):
    """Waits this long on the computer's own clock, for what the pack counts on it and not in ticks."""
    time.sleep(seconds / time.slow)


def alone(c):
    """Nothing living is left about: a tame dragon or wolf follows its owner into the next scene and fills the view."""
    for _ in range(2):                             # (the second time for the bodies)
        c.op("kill @e[type=!minecraft:player,distance=..70]")
        time.sleep(1.2)


def upright(c):
    """On his feet. (Knocked out in an earlier scene, he can still be lying on his back; Jump gets up.)"""
    stands = lambda: c.state().get("pose") == "STANDING"
    if stands():
        return True
    c.note(f"the player was {c.state().get('pose')} as the scene began, and had to get up")
    for command in ("ride @s dismount", "wounds heal @s", "wounds mend @s"):
        c.op(command)

    def up():
        if not stands():
            c.key("key.jump", 250)
            time.sleep(1.5)                        # (two quick ones would be flying)
        return stands()
    return c.check("the player gets to his feet", c.until(up, 12), c.state().get("pose"))


# the great ones that are fought here
BOSSES = ("storm_titan", "night_lich", "nether_gauntlet", "void_blossom", "rime_giant", "rime_spectre")


def nobody_rules(c):
    """No boss of an earlier scene lives on, near or far: a Night Lich left alive forty blocks off keeps the whole land at midnight, and
    what it throws finds the player. (Between scenes only what is near the player is cleared.)"""
    ruled = [kind for kind in BOSSES if "Killed" in crew.op(f"kill @e[type=jaymoskingdoms:{kind}]")]
    if ruled:
        time.sleep(7)                              # (each takes its time to die)
    crew.op("kill @e[type=minecraft:phantom]")
    c.op("kingdom disaster clear")
    crew.op("time set noon")
    if not c.until(lambda: c.state().get("light", 0) >= 14, 20):
        c.note(f"still dark: light {c.state().get('light')}")
    return ruled


def clear_floor(c):
    """(what an earlier scene built on this spot is still there)"""
    for kind in nobody_rules(c):
        c.note(f"{kind} was still alive from an earlier scene")
    c.op("fill ~-24 ~ ~-24 ~24 ~11 ~24 minecraft:air")
    c.op("effect clear @s")
    c.op("clear @s")
    alone(c)
    upright(c)


def front(c):
    """The view from the front: the pack gives it its own key, and F5 never comes to it."""
    if crew.call("camera").get("camera") != "THIRD_PERSON_FRONT":
        c.key("key.jaymospowers.front_camera")
        time.sleep(.5)
    return c.check("the camera looks at the player from the front", crew.call("camera").get("camera") == "THIRD_PERSON_FRONT")


def unasked(c):
    """No window lies over the film. (A new power or mount makes keys clash, and the window about it takes every key.)"""
    c.calm(4)
    return c.check("no window is in the way", crew.call("screen").get("screen", "none") == "none", crew.call("screen").get("screen"))


def fighter(c, hand="minecraft:netherite_sword", blasts=False):
    """Able to be hurt, and to stand a minute of it, and someone a mob can take for its foe."""
    for effect in ("resistance 600 3", "health_boost 600 19", "instant_health 1 6", "night_vision 600 0"):
        c.op(f"effect give @s minecraft:{effect} true")
    if blasts:      # (one that takes four points or more knocks him out cold, and the next can kill him where he lies: a black film)
        c.op("item replace entity @s armor.chest with minecraft:netherite_chestplate[enchantments={'minecraft:blast_protection':10}]")
    c.op(f"item replace entity @s weapon.mainhand with {hand}")
    c.op("gamemode survival @s")
    c.until(lambda: life(c) > 60, 8)
    c.step()


def rest(c):
    c.op("gamemode creative @s")
    c.op("effect clear @s")
    c.op("clear @s")


# what comes out of the dark by itself and would spoil a count of who hurt him
NIGHT = {"zombie", "zombie_villager", "husk", "skeleton", "stray", "bogged", "spider", "creeper", "enderman", "witch", "slime"}


def fallen(c, kind):
    """It is nowhere over this floor. Asked of the server from the floor's middle: a player thrown off is too far away to see it,
    and that isn't its death."""
    x, y, z = c.centre
    return "passed" in crew.op(f"execute in minecraft:overworld positioned {x} {y} {z} unless entity @e[type=jaymoskingdoms:{kind},distance=..120]")


def there(c, kind):
    """It is on or over this floor, wherever the player has been thrown."""
    return not fallen(c, kind)


def back(c, r=21):
    """On the floor again. (Blown off it in the seconds between two clips, he lies far below, and nothing asked about what is near him
    is true of the fight.)"""
    x, y, z = c.centre
    at = c.state().get("pos")
    if at and (math.hypot(at[0] - x, at[2] - z) > r or at[1] < y):
        c.op(f"tp @s {x} {y + 1} {z}")
        time.sleep(.5)


def rouse(c):
    """Knocked out cold, he comes round sooner for sneak held, then gets up."""
    c.hold("key.sneak")
    time.sleep(1.6)
    c.let_go("key.sneak")
    time.sleep(.2)
    return c.upright()


def fight(c, kind, seconds, blow=0, eye=None, stop=None, stay=False):
    """Faces it for a while, striking if blow is given. Says how low the player got, and what was seen about.
    When stop() is true it ends; with stay it strikes no more but goes on facing it (a film runs its whole length, and a player
    nobody puts back on the floor falls out of the fight)."""
    saw = dict(low=life(c), foe=None, kinds=set(), out=0, hp=[])
    x, y, z = c.centre
    end = time.time() + seconds
    while time.time() < end:
        s = c.state()
        if math.hypot(s["pos"][0] - x, s["pos"][2] - z) > 21 or s["pos"][1] < y:
            c.op(f"tp @s {x} {y + 1} {z}")         # (thrown off the floor)
            time.sleep(.3)
            continue
        if stop and stop():
            if not stay:
                break
            blow, stop = 0, None
        if "KeyClash" in (s.get("screen") or ""):
            c.calm(.5)                             # (a power woke in the fight, and the window about its keys lies over the film)
        near = c.near("", 60)
        saw["kinds"] |= {n["kind"].split(":")[-1] for n in near}
        for stray in {n["kind"] for n in near if n["kind"].split(":")[-1] in NIGHT - {kind}}:
            c.op(f"kill @e[type={stray},distance=..60]")
        foe = next((n for n in near if n["kind"].split(":")[-1] == kind), None) or found(c, kind)
        now = float(s["health"].split("/")[0])
        saw["low"] = min(saw["low"], now)
        if s.get("pose") not in ("STANDING", "CROUCHING"):
            saw["out"] += 1
            if saw["out"] == 1:
                c.note(f"{kind}: the player went down ({s.get('pose')}, {s['health']} health) and was brought round")
            rouse(c)
            continue
        if now < 45:
            c.op("wounds heal @s")
        if foe:
            saw["foe"] = foe
            saw["hp"].append(foe["hp"])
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
    titan = "@e[type=jaymoskingdoms:storm_titan,limit=1]"
    # (its second stage calls a thunderstorm, whose cloud runs from 156 blocks up to over 200: on the usual floor the whole fight was
    # inside it and nothing could be seen)
    c.stage(at=(80, 132, 80))                      # (between the usual floors, which would shut out the sky)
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
    stages = [0]                                   # (the highest seen: asked only afterwards, a player fallen off the floor is too far to ask)

    def stage():
        stages.append(number(crew.op(f"data get entity {titan} Stage")) or 0)
        return max(stages)
    for part in ("worn down, it stops twice to change: a little bigger, glowing veins, a banner naming the new stage", "the same fight goes on, to the second change if that wasn't seen yet"):
        c.film(part, 18, lambda c: fight(c, "storm_titan", 17.5, 60, stop=lambda: stage() == 2, stay=True))
    c.check("it reached its third stage", stage() == 2, f"highest seen, counted from 0: {max(stages)}")
    back(c)
    c.film("third stage: a ring of storm with gaps in it, and a hint above the hotbar how to live through it", 20, lambda c: fight(c, "storm_titan", 19))
    c.film("the last blows: the titan dies, seen by its own camera", 12, lambda c: (fight(c, "storm_titan", 40, 60, stop=lambda: fallen(c, "storm_titan")), time.sleep(3)))
    c.check("it is dead", c.until(lambda: fallen(c, "storm_titan"), 10))
    back(c)
    c.check("it left its core", c.until(lambda: left(c, "jaymoskingdoms:storm_titan_core"), 12))
    c.op("kingdom disaster clear")
    rest(c)


@scene("night-lich", prs=[3416], needs="Four soul stars on four altars call the Night Lich, who fights from the air with comets, frost and phantoms")
@in_survival
def night_lich(c):
    c.stage()
    c.view("first")
    clear_floor(c)
    c.op("kingdom bossintro reset")
    x, y, z = c.centre
    spots = [(0, -6), (6, 0), (-6, 0), (0, 6)]
    for dx, dz in spots:
        c.op(f"setblock {x + dx} {y + 1} {z + dz} jaymoskingdoms:chiseled_stone_altar")
    fighter(c, "jaymoskingdoms:soul_star 4", blasts=True)       # (one in creative is nobody's foe, and it must turn on whoever calls it)

    try:
        lich_fight(c, spots)
    finally:
        nobody_rules(c)
        rest(c)


def lich_fight(c, spots):
    x, y, z = c.centre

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
        # (it flies high, and its first comet comes at once: blown off the floor, the player is put back)
        end = time.time() + 7
        while time.time() < end:
            back(c)
            s = found(c, "night_lich")
            c.look_at(s or (x + .5, y + 8, z + .5))
            time.sleep(.5)
    c.film("a star set on each altar lights it; at the fourth the altars crumble, the Night Lich comes and day turns to night", 20, light)
    if not c.check("four stars called the lich", c.until(lambda: there(c, "night_lich"), 5)):
        return
    back(c)
    c.op("item replace entity @s weapon.mainhand with minecraft:netherite_sword")
    start, saw = life(c), {}
    thrown = {"comet", "lich_missile", "phantom"}
    c.film("nobody has struck it: the lich flies round at a distance and throws comets and blue frost, or calls a phantom out of a rune", 28, lambda c: saw.update(fight(c, "night_lich", 27)))
    c.check("unprovoked, it turned on the one who called it: it threw something or called a phantom", saw["kinds"] & thrown, saw["kinds"])
    worn = {}
    c.film("worn down, it rages: many comets, crossing volleys, phantoms one after another", 30,
        lambda c: worn.update(fight(c, "night_lich", 29, 30, stop=lambda: (found(c, "night_lich") or {"hp": 999})["hp"] < 140, stay=True)))
    c.check("it hurt the player", min(saw["low"], worn["low"]) < start, f"{start} -> {saw['low']}, then {worn['low']}")
    c.film("the last blows: the lich dies and its phantoms with it", 12, lambda c: (fight(c, "night_lich", 40, 60, stop=lambda: fallen(c, "night_lich")), time.sleep(3)))
    back(c)
    c.check("it and its phantoms are gone", c.until(lambda: fallen(c, "night_lich") and not found(c, "phantom"), 12))
    c.check("it left what it kept: ancient anima", c.until(lambda: left(c, "jaymoskingdoms:ancient_anima"), 8), [n["name"] for n in c.near("minecraft:item")])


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
    c.op(f"tp @s {x + .5} {y + 1} {z + .8} 0 -25")
    c.look_at((x + .5, y + 4.6, z + 4))

    def free(c):
        time.sleep(1.5)
        # (only the carved stone frees it: what it stands on cannot be broken)
        for up in (.6, .8, .4, .6):
            c.look_at((x + .5, y + 4 + up, z + 4))
            if c.until(lambda: "gauntlet_blackstone" in str(c.state().get("aim")), 2, .2):
                c.attack(300)
                if c.until(lambda: there(c, "nether_gauntlet"), 3):
                    return
        c.note(f"the carved stone would not break: under the dot was {c.state().get('aim')}")
    c.film("the carved stone breaks, a huge iron hand rises out of the shrine and the shrine crumbles away", 14, free)
    if not c.check("the hand rose", c.until(lambda: found(c, "nether_gauntlet"), 4), c.state().get("aim")):
        return
    c.op(f"tp @s {x + .5} {y + 1} {z + 10.5} 180 -15")      # (it looks along +z)
    fighter(c, blasts=True)
    at = found(c, "nether_gauntlet")["pos"]
    c.film("it hangs quite still, an eye in its palm", 4)
    c.check("it waits until it is struck", math.dist(at, found(c, "nether_gauntlet")["pos"]) < 1)
    start, saw = life(c), {}
    c.film("struck, it flies at the player: punches that burst, a laser out of its eye, then a swirling punch and a darkness", 30,
        lambda c: (fight(c, "nether_gauntlet", 5, 20, 1.6), saw.update(fight(c, "nether_gauntlet", 24, eye=1.6))))
    c.check("it hurt the player", saw["low"] < start, f"{start} -> {saw['low']}")
    c.check("blows on the eye hurt it", saw["foe"] and saw["foe"]["hp"] < 250, saw["foe"])
    end = {}
    c.film("the last blows: the hand bursts, leaving veins of netherrack and a chest", 12,
        lambda c: (end.update(fight(c, "nether_gauntlet", 45, 60, 1.6, stop=lambda: fallen(c, "nether_gauntlet"))), time.sleep(3)))
    dead = c.check("it is dead", c.until(lambda: fallen(c, "nether_gauntlet"), 8), end["foe"])
    if dead and end["foe"]:
        bx, by, bz = (math.floor(v) for v in end["foe"]["pos"])
        # (each chest near where it burst is turned into a barrel, and the answer counts them)
        chests = c.op(f"fill {bx - 4} {by - 4} {bz - 4} {bx + 4} {by + 5} {bz + 4} minecraft:barrel replace minecraft:chest")
        c.check("it left a chest", "filled" in chests and "No blocks" not in chests, chests)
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
    c.film("spikes burst up under the player, and rings of spikes roll out from its roots", 20, lambda c: saw.update(fight(c, "void_blossom", 19)))
    c.check("its spikes hurt the player", saw["low"] < start, f"{start} -> {saw['low']}")
    bx, by, bz = (math.floor(v) for v in found(c, "void_blossom")["pos"])
    ring = [(15, 0), (11, 11), (0, 15), (-11, 11), (-15, 0), (-11, -11), (0, -15), (11, -11)]
    grown = lambda: [(bx + i, by + 1, bz + k) for i, k in ring if "passed" in c.op(f"execute if block {bx + i} {by + 1} {bz + k} jaymoskingdoms:void_blossom")]
    worn = {}
    c.film("below three quarters it grows a ring of small pink blossoms on moss, and their light mends it", 32,
        lambda c: worn.update(fight(c, "void_blossom", 31, 40, stop=lambda: (found(c, "void_blossom") or {"hp": 999})["hp"] < 240, stay=True)))
    blossoms = grown()
    if c.check("healing blossoms grew", len(blossoms) >= 4, blossoms):
        hp = worn["hp"] or [0]
        c.check("they mended it", hp[-1] > min(hp) + 5, f"{min(hp)} -> {hp[-1]}")
        broke, aims = [], []

        def pluck(c):
            # (its spikes throw him about: each try is aimed afresh, at whichever still stand)
            for hand in ("minecraft:netherite_sword", "minecraft:netherite_sword", "minecraft:air"):
                c.op(f"item replace entity @s weapon.mainhand with {hand}")
                for i, j, k in grown()[:2]:
                    c.op(f"tp @s {i + .5 - (i > bx) * 2 + (i < bx) * 2} {j - 1} {k + .5 - (k > bz) * 2 + (k < bz) * 2}")
                    c.until(lambda: c.look_at((i + .5, j + .4, k + .5)) and "void_blossom" in str(c.state().get("aim")), 2, .2)
                    aims.append(str(c.state().get("aim")))
                    c.attack(300)
                    if c.until(lambda: (i, j, k) not in grown(), 2, .2):
                        broke.append(hand)
                        return
        c.film("the player goes up to one of the small blossoms and strikes it, and it breaks", 6, pluck)
        c.check("a blow breaks one", broke, aims)
        if broke and broke[0] == "minecraft:air":
            c.note("only an empty hand broke a healing blossom: a sword did not")
        c.op("item replace entity @s weapon.mainhand with minecraft:netherite_sword")
        back(c, 1)
    c.film("the last blows: petals fly, the flower topples", 12, lambda c: (fight(c, "void_blossom", 40, 50, stop=lambda: fallen(c, "void_blossom")), time.sleep(2)))
    c.check("it is dead", c.until(lambda: fallen(c, "void_blossom"), 10))
    back(c)
    c.check("it left a void thorn", c.until(lambda: left(c, "jaymoskingdoms:void_thorn"), 12), [n["name"] for n in c.near("minecraft:item")])
    rest(c)


@scene("rime-giant-and-spectre", prs=[3412], needs="The Rime Giant smashes, hates fire and shatters; the Rime Spectre chills and only magic hurts it in full")
def rime(c):
    c.stage()
    c.view("first")
    clear_floor(c)
    c.op("summon jaymoskingdoms:rime_giant ~ ~ ~6 {PersistenceRequired:1b}")
    if c.check("the giant is there", c.until(lambda: found(c, "rime_giant"), 10)):
        frost, fire = loses(c, "rime_giant", "10 minecraft:freeze"), loses(c, "rime_giant", "10 minecraft:on_fire")
        c.check("frost does nothing to it and fire twice as much", frost < 1 and fire > 15, f"frost {frost}, fire {fire}")
        fighter(c)
        start, saw = life(c), {}
        # (it walks slowly, and lifts its fists a long while)
        c.film("a see-through giant of ice walks up and brings both fists down on the ground", 24,
            lambda c: saw.update(fight(c, "rime_giant", 40, stop=lambda: life(c) < start)))
        c.check("its smash hurt the player", saw["low"] < start, f"{start} -> {saw['low']}")
        c.film("struck dead it stands a moment, then shatters into ice", 7, lambda c: fight(c, "rime_giant", 5, 80, stop=lambda: fallen(c, "rime_giant")))
        c.check("it is gone", c.until(lambda: fallen(c, "rime_giant"), 6))
        back(c)
        c.check("it left ice, or what it carried", c.until(lambda: c.near("minecraft:item"), 8))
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


@scene("dragons-at-rest", prs=[4617, 4626], needs="Notus, Boreas and Aetherion walk and stand on four feet with their wings folded, Zephyrus leaning on his")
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
        wings = "leaning on its shut wings, like a bat" if name == "zephyrus" else "its wings folded along its sides"
        c.film(f"{name.title()} walks up to its rider, neck up, {wings}, then stands", 7)
        d = found(c, kind)
        c.check(name + ": it came on foot", d and d["dist"] < 13 and abs(d["pos"][1] - y - 1) < .7, d)
        if d:
            c.op(f"tp @s {d['pos'][0]} {y + 1} {d['pos'][2] - 9} 0 0")      # (nearer than it follows from: it stays)
            time.sleep(1)
            c.look_at(found(c, kind) or d)
            c.film(f"{name.title()} standing, from the side: level, not reared up, {wings}, none of them through its body", 4)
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
    try:
        if not unasked(c):
            return
        c.view("behind")
        c.look(180, 5)
        time.sleep(1)
        hp = lambda: sum(p["hp"] for p in c.near("minecraft:pig"))
        before, low = hp(), []

        def gale(c):
            c.hold("key.jaymoskingdoms.dragon_breath")
            c.until(lambda: low.append(hp()), 4)
            c.let_go("key.jaymoskingdoms.dragon_breath")
        c.film("it blows a gale from its mouth that hurls the pigs back", 6, gale)
        c.check("the gale hurt the pigs", before and low and min(low) < before, f"{before} -> {low and min(low)}")
        unasked(c)
        ground, top = c.state()["pos"][1], []

        def fly(c):
            c.hold("key.jump")
            c.until(lambda: top.append(c.state()["pos"][1]) or top[-1] > ground + 14, 7, .2)
            c.let_go("key.jump")
            if top and max(top) > ground + 1:
                c.until(lambda: c.state()["pos"][1] < ground + .8, 20)
                time.sleep(3)
        c.film("it takes off with wide slow wingbeats, comes down, and folds its wings along its sides", 14, fly)
        flew = c.check("it flew", top and max(top) > ground + 6, f"{ground} -> {top and max(top)}")
        c.check("it landed with its rider", flew and c.state()["pos"][1] < ground + 1 and riding(c), c.state()["pos"])
        c.key("key.sneak", 400)
        c.check("the player got off", c.until(lambda: not riding(c), 5))
        c.view("first")
        d = found(c, "aether_dragon")
        if d:
            c.op(f"tp @s {d['pos'][0] - 9} {c.centre[1] + 1} {d['pos'][2]}")
            time.sleep(1)
            c.look_at(d)
            c.film("the dragon standing, from the side, its feathered wings folded", 4)
    finally:
        c.op("ride @s dismount")
        alone(c)


@scene("pallbearer", prs=[4620], needs="A giant a hundred blocks tall walks up, stamps, is brought to its knees, and a Tinkerer climbs in and walks it")
def pallbearer(c):
    c.stage()
    c.view("first")
    clear_floor(c)
    x, y, z = c.centre
    # the land it walks on: grass on dirt, with something under it that nothing breaks (it is high in the air)
    for low, high, block in ((y - 4, y - 4, "bedrock"), (y - 3, y - 1, "dirt"), (y, y, "grass_block")):
        lay = f"fill {x - 30} {low} {z - 20} {x + 30} {high} {z + 90} minecraft:{block}"
        if not c.until(lambda: "filled" in c.op(lay), 20, 1):
            c.note(f"the {block} could not be laid")
    c.op("kingdom class set @s tinkerer")
    c.look(0, -30)

    def giant():
        """Where it is. (Asked of the server: the game only tells of the forty things nearest the player.)"""
        at = re.findall(r"(-?[\d.]+)d", c.op("data get entity @e[type=jaymospowers:pallbearer,limit=1,sort=nearest] Pos"))
        return [float(v) for v in at[-3:]] if len(at) >= 3 else None

    def dist():
        at, me = giant(), c.state().get("pos")
        return math.hypot(at[0] - me[0], at[2] - me[2]) if at and me else None
    joint = lambda part: next((j for j in c.near("pallbearer_joint", 120) if part in j["name"]), None)
    try:
        if not unasked(c):
            return
        c.film("far off, a faceless giant in black plates gets up off the ground, a hundred blocks tall", 8, lambda c: (time.sleep(1), c.op("blackshell giant")))
        if not c.check("it got up", giant()):
            return
        far = dist()
        fighter(c)
        start, low, near = life(c), [], []

        def watch(c):
            end = time.time() + 26
            while time.time() < end:
                low.append(life(c)); near.append(dist() or far)
                px, py, pz = c.state()["pos"]
                if py < y or math.hypot(px - x, pz - z) > 18:
                    c.op(f"tp @s {x} {y + 1} {z}")         # (thrown off the floor)
                if low[-1] < start:                # (one blow is enough to see, and too many would knock him out)
                    c.op("effect give @s minecraft:instant_health 1 6 true")
                    if near[-1] < far - 15:
                        time.sleep(3)
                        return
                time.sleep(.5)
        c.film("it walks up, each foot staying where it was put, then stamps on a marked place and a ring runs out over the ground", 20, watch)
        c.check("it walked to the player", min(near) < far - 15, f"{far} -> {min(near)}")
        c.check("its stamp hurt the player", min(low) < start, f"{start} -> {min(low)}")
        rest(c)
        # (asked by the console: a command run as the player answers nothing at all when it finds nothing to fill)
        holes = crew.op(f"execute in minecraft:overworld run fill {x - 30} {y} {z - 20} {x + 30} {y} {z + 90} minecraft:grass_block replace minecraft:air").strip()
        c.check("its steps leave the land be: no grass is broken out of the ground", "No blocks were filled" in holes, holes)
        upright(c)
        if not (unasked(c) and c.check("it is still on its feet", giant())):
            return
        g = giant()
        c.look_at((g[0], g[1] + 25, g[2]))

        def kneel(c):
            c.until(lambda: "broken" in c.op("blackshell giant down"), 8)      # (not in the middle of getting up)
            c.until(lambda: joint("chest"), 8)
        c.film("its knees break: it sinks down and bows, its chest open", 8, kneel)
        chest = joint("chest")
        if not c.check("its chest is open", chest):
            return
        x1, y1, z1 = chest["pos"]
        up = lambda: riding(c) and c.state()["pos"][1] > y1 + 40

        def climb():
            if not riding(c):
                c.op(f"tp @s {x1} {max(y1, y + 1)} {z1 - 7.5} 0 -10")
                time.sleep(.4)
                c.look_at((x1, y1 + 3, z1))
                time.sleep(.3)
                c.use()
            return c.until(lambda: riding(c), 2)
        c.film("the player puts a hand on its open chest, climbs in, and it gets up with them", 8, lambda c: c.until(climb, 10))
        if c.check("a Tinkerer climbs in", c.until(up, 12), c.state().get("pos")):
            unasked(c)
            c.view("behind")
            a = c.state()["pos"]
            c.film("seen from behind, the giant walks where the player goes, then stamps", 12, lambda c: (c.hold("key.forward"), time.sleep(5), c.let_go("key.forward"), c.attack(), time.sleep(4)))
            b = c.state()["pos"]
            c.check("it went with the player", riding(c) and math.hypot(b[0] - a[0], b[2] - a[2]) > 4, f"{a} -> {b}")
    finally:
        c.op("blackshell giant end")
        c.view("first")
        rest(c)
        for low, far_edge in ((y - 4, z - 20), (y, z + 25)):      # (the next scene's floor is a plain one)
            c.op(f"execute in minecraft:overworld run fill {x - 30} {low} {far_edge} {x + 30} {y - 1 if low < y else y} {z + 90} minecraft:air")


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
    x, y, z = c.centre
    asked = lambda command: c.until(lambda: c.op(command) is not None, 60)      # (a server busy loading land answers late: asked again)
    # the land here stays loaded, or the way home holds the server up
    c.op(f"forceload add {x - 24} {z - 24} {x + 24} {z + 24}")
    asked("blackshell unburied reset")
    asked("blackshell unburied")
    try:
        if not c.check("the Reef has the giant", c.until(lambda: c.state().get("world") not in (None, home), 40), c.state().get("world")):
            return

        def cocoon():
            """Turns to the cocoon two blocks off, and says whether it is under the dot."""
            for dx, dz in ((0, 2), (2, 0), (-2, 0), (0, -2)):
                for dy in (0, 1, -1):
                    if "passed" in c.op(f"execute if block ~{dx} ~{dy} ~{dz} jaymospowers:pale_cocoon"):
                        bx, by, bz = (math.floor(v) for v in c.state()["pos"])
                        c.look_at((bx + dx + .5, by + dy + .9, bz + dz + .5))
                        time.sleep(.6)
                        return "pale_cocoon" in str(c.state().get("aim"))
        upright(c)
        if not c.check("a pale cocoon stands by the player", c.until(cocoon, 30), c.state().get("aim")):
            return
        c.film("on a vast pale dead body in the dark: a cocoon with somebody asleep in it", 4)
        # The pack makes a dream's land only once the hand is on the cocoon, and holds the whole server until it is there: over two
        # minutes, and the game gives up after two. So it is asked for first here, which holds nobody up, and timed.
        asked_at = time.time()
        for n in range(10):
            crew.op(f"execute in jaymospowers:best_day run forceload add {n * 256 - 16} -16 {n * 256 + 31} 31")
        made = lambda: all("passed" in crew.op(f"execute in jaymospowers:best_day if loaded {n * 256 + i} 64 {k}") for n in range(10) for i in (-16, 0, 16) for k in (-16, 0, 16))
        if not c.check("the land the dreams are in can be made", c.until(made, 120, 1)):
            return
        c.note(f"the dreams' land took {round((time.time() - asked_at) * time.slow)} seconds by the clock: that long a hand on a cocoon would have held the server still")
        if not c.until(cocoon, 10):
            c.note(f"the cocoon was no longer under the dot: {c.state().get('aim')}")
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
        asked("blackshell unburied reset")
        asked(f"execute in minecraft:overworld run tp @s {x} {y + 1} {z} 0 0")
        c.check("the player is home again", c.until(lambda: c.state().get("world") == home, 30), c.state().get("world"))
        asked(f"execute in minecraft:overworld run forceload remove {x - 24} {z - 24} {x + 24} {z + 24}")
        crew.op("execute in jaymospowers:best_day run forceload remove all")
        rest(c)


@scene("study-a-beast", prs=[4604], needs="Lock onto a fox, hold T to study it, then T opens its page in the Field Guide")
def study(c):
    c.stage()
    c.view("first")
    clear_floor(c)
    c.op("fieldguide revoke @s everything")
    c.op("effect give @s minecraft:night_vision 600 0 true")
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
    time.sleep(3)
    c.key("key.jaymospowers.inspect", 150)
    if c.check("T opens its page a second time", c.until(page, 6), c.state().get("screen")):
        time.sleep(1)
        c.shot("the same page a little later: the fox in its own colours, not a plain shape")
    c.close()


@scene("hail-an-animal", prs=[2755], needs="Hail a cow and shoo it off; hail your own wolf and tell it to sit")
def hail(c):
    c.stage()
    c.view("first")
    clear_floor(c)

    c.op("effect give @s minecraft:resistance 600 4 true")
    c.op("gamemode survival @s")                   # (in creative the middle button also picks the animal's egg)
    lit = lambda: c.peek("com.jaymoskingdoms.client.HailsClient", "lit")
    locked = lambda: c.peek("com.jaymospowers.client.LockOnClient", "locked") not in (None, "-1")

    def says(c, beast, words):
        """Holds the dot on it, goes one down the list and picks that. The list folds four seconds (the computer's) after it was touched."""
        who = one("minecraft:" + beast)
        time.sleep(1)
        c.look_at(found(c, beast))
        blink(.6)
        crew.call("mouse", button="middle", ms=450)
        c.check(f"the {beast} is hailed", c.until(locked, 2, .1))
        blink(.5)
        for _ in range(4):
            if lit() == "1":
                break
            crew.call("scroll", by=-1)
            blink(.3)
        c.check(f"'{words}' is lit in the {beast}'s list", lit() == "1", lit())
        c.op(f"data merge entity {who} {{NoAI:0b}}")      # (it stood still till now, to stay under the dot)
        c.look_at(found(c, beast))
        c.attack()
        time.sleep(4)
    try:
        c.op("summon minecraft:cow ~ ~ ~5 {NoAI:1b}")
        if c.check("the cow is there", c.until(lambda: found(c, "cow"), 10)):
            was = found(c, "cow")
            c.film("a short list beside the cow (Speak softly, Shoo); Shoo is picked, the player's words show and the cow trots off", 9, lambda c: says(c, "cow", "Shoo"))
            now = found(c, "cow")
            c.check("the cow was sent off, not struck", now and now["dist"] > was["dist"] + 2.5 and now["hp"] == was["hp"], f"{was} -> {now}")
            if locked():
                crew.call("mouse", button="middle", ms=450)
                c.until(lambda: not locked(), 2, .1)
        alone(c)
        c.op("summon minecraft:wolf ~ ~ ~4 {NoAI:1b}")
        wolf = one("minecraft:wolf")
        c.op(f"data modify entity {wolf} Owner set from entity @s UUID")
        if c.check("the wolf is there", c.until(lambda: found(c, "wolf"), 10)):
            sits = lambda: "passed" in c.op(f"execute if data entity {wolf} {{Sitting:1b}}")
            before = sits()
            c.film("the list beside the player's own wolf (Pet, Sit, Come, Speak softly); Sit is picked and the wolf sits", 9, lambda c: says(c, "wolf", "Sit"))
            c.check("the wolf sat when told", not before and sits())
    finally:
        rest(c)
        alone(c)                                   # (a wolf of his own would come along to the next scene)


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
    def follow(c, kind, seconds):
        """Keeps the eye on it."""
        end = time.time() + seconds
        while time.time() < end:
            it = found(c, kind)
            if it:
                c.look_at(it)
            time.sleep(.4)
    for kind, near, looks in (("nebula_strider", 12, "a tall thing on long legs that walks on nothing"), ("cloudback", 12, "a whale of the clouds"), ("mirehorn", 8, "a big mossy horned grazer"),
            ("vapor_hound", 5, "a hound of mist"), ("shard_skitterer", 5, "a crawler of crystal")):
        if put(c, kind):
            it = one("jaymospowers:" + kind)
            if near < 12:
                c.op(f"tp {it} ~ ~ ~{near} 90 0")      # (a small one is nothing to see from twelve blocks off)
            time.sleep(.5)
            c.film(f"{kind.replace('_', ' ')}: {looks}, seen from near by with nothing in front of it", 6, lambda c: follow(c, kind, 6))
            if kind == "shard_skitterer" and found(c, kind):
                c.film("the crystal crawler bursts as it dies", 3, lambda c: (time.sleep(.5), c.op(f"kill {it}")))
            alone(c)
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
        alone(c)
    if put(c, "rime_stalker"):
        fighter(c)
        c.look_at(found(c, "rime_stalker"))
        time.sleep(3)
        a = found(c, "rime_stalker")
        c.film("watched, the tall ice stalker stands quite still", 4)
        b = found(c, "rime_stalker")
        c.check("it stands still while it is watched", a and b and math.dist(a["pos"], b["pos"]) < .6, f"{a} -> {b}")
        c.look(180, 0)
        front(c)
        c.film("seen from the front, the player looks away, and behind them the stalker comes", 5)
        d = found(c, "rime_stalker")
        c.check("it comes when nobody looks", b and d and d["dist"] < b["dist"] - 3, f"{b and b['dist']} -> {d and d['dist']}")
    c.view("first")
    alone(c)
    rest(c)

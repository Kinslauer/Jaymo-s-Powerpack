"""The newest buildings, towns, camps, roads, ships and lands that nobody had played: gone to, or raised on the staged floor."""
import math
import re
import time

import crew
from scene import *
from places import LAND, alone, count, many, number, perch, raise_building, tp, where, yes

BUBBLES = "com.jaymoskingdoms.client.SpeechBubbles"
GAME, HAILS, TALK = "net.minecraft.client.Minecraft", "com.jaymoskingdoms.client.AskHails", "TalkScreen"


def held(cls, field):
    return str(crew.call("peek", **{"class": cls, "field": field}).get("value", ""))


def showing():
    return crew.call("screen").get("screen", "none")


def pan(c, yaws, pitch):
    for yaw in yaws:
        c.look(yaw, pitch, 1200); time.sleep(.6)


def watch(c, test, seconds, every=.7):
    """until(), the head never quite still: after half a minute without moving, the pack's idle camera takes the picture over."""
    sway = [0, time.time()]

    def look_on():
        if time.time() - sway[1] > 5:
            a, b = c.state()["look"]
            c.look(a + (.6, -.6)[sway[0]], b); sway[:] = 1 - sway[0], time.time()
        return test()
    return c.until(look_on, seconds, every)


def hp(c):
    return float(str(c.state().get("health", "0")).split("/")[0])


def gap(a, b):
    return math.hypot(a[0] - b[0], a[2] - b[2])


# ---- somebody asks the player something: it waits over their head, and a right click opens it in the talk box
def asked():
    """What is being asked now, with the names of its answers."""
    return held(GAME, "instance.gui.screen.ask") if TALK in showing() else held(HAILS, "waiting")


def answers():
    """The name of each answer, in their order."""
    text, out, depth, row = asked().partition("options=[")[2], [], 0, ""
    for ch in text:
        depth += (ch in "[{(") - (ch in ")}]")
        if depth < 0 or ch == "," and not depth:
            out.append(row); row = ""
            if depth < 0:
                break
        else:
            row += ch
    return [(re.search(r"key='([^']+)'", r) or ["", r.strip()])[1] for r in out]


def open_box(c, look):
    """Right clicks whoever is asking until the talk box is up."""
    def go():
        look(); time.sleep(.3); c.use()
        return c.until(lambda: TALK in showing(), 3, .3)
    return c.until(go, 15, .5)


def answer(c, key):
    """Reads to the end of their words and presses the number of this answer; whether it was taken."""
    was = asked()
    if key not in answers():
        return False
    digit = str(answers().index(key) + 1)

    def go():
        # (Space reads on; the numbers do nothing until the last line is read)
        c.key("space"); time.sleep(.7); c.key(digit)
        return c.until(lambda: TALK not in showing() or asked() != was, 1, .2)
    return bool(c.until(go, 25, .2))


@scene("shop-opens-and-shuts", prs=[4329],
       needs="A tailor opens the shop by hand in the morning (shutters up, lantern lit, goods on the counter) and shuts it all again at closing time")
def shop(c):
    c.stage()
    x, y, z = c.centre
    c.op("time set 500")                # (before its hours)
    if not raise_building(c, "shop_tailor", 7, 7, 0):
        return
    c.op("gamerule advance_time false")
    try:
        for kind in ("male", "female"):
            c.op(f"execute as @e[type=mca:{kind}_villager,distance=..60,limit=1] run tag @s add crew_keeper")
        c.op('execute as @e[tag=crew_keeper] run data modify entity @s VillagerData.profession set value "jaymoskingdoms:shop_tailor"')
        c.op(f"tp @e[tag=crew_keeper,distance=..60] {x - 2} {y + 1} {z - 8}")
        box = (x - 6, y + 1, z - 6), (x + 6, y + 6, z + 6)
        shut = lambda: count(c, "#minecraft:trapdoors[open=true]", *box)
        lamps, goods = lambda: count(c, "minecraft:lantern", *box), lambda: many(c, "tag=jaymoskingdoms.storefront_goods")
        tp(c, x + .5, y + 1, z - 9.5, 0, 0)
        was, dark = shut(), lamps()
        c.check("before its hours the hatch is shut by three shutters and nothing is on the counter", was >= 3 and not goods(), f"{was} shutters, {goods()} goods")
        c.hud(False)
        c.shot("a small shop with a striped awning, shut: wooden shutters over the hatch, a chain where the lantern goes, a board by the door")

        def opens(c):
            c.op("time set 2100")
            watch(c, goods, 30); time.sleep(3)
        c.film("the keeper walks to the front, folds the shutters up one by one, lights the lantern, turns the board, goes in behind the counter and lays three things on it", 10, opens)
        c.check("three shutters are folded up", shut() == was - 3, f"{was} then {shut()}")
        c.check("the lantern is lit", lamps() > dark, f"{dark} then {lamps()}")
        c.check("goods lie on the counter", goods() in (1, 2, 3), goods())
        tp(c, x - .5, y + 1, z - 5.5, 0, 10)
        c.film("close to: the goods lie on the counter, not in it or over it, the keeper behind them; the board says open and the hours", 4)
        tp(c, x + .5, y + 1, z - 9.5, 0, 0)

        def shuts(c):
            c.op("time set 10100")
            watch(c, lambda: shut() == was and not goods(), 32); time.sleep(3)
        c.film("closing time: the goods are taken in, the keeper comes out, pulls the shutters down, puts the lantern out and turns the board", 10, shuts)
        c.check("at closing time it is all shut up again", shut() == was and not goods() and lamps() == dark, f"{shut()} shutters, {goods()} goods, {lamps()} lanterns")
    finally:
        c.op("gamerule advance_time true")


@scene("hermit-at-the-door", prs=[4525], needs="A hermit knocks at your door to say a world is falling, answers you, and leaves an old sky chart")
def hermit(c):
    c.stage(size=32)
    x, y, z = c.centre
    c.op(f"fill {x - 3} {y} {z - 3} {x + 3} {y + 4} {z + 3} minecraft:oak_planks hollow")
    for half, up in (("lower", 1), ("upper", 2)):
        c.op(f"setblock {x} {y + up} {z + 3} minecraft:oak_door[facing=south,half={half},open=false]")
    c.op(f"setblock {x} {y + 3} {z} minecraft:lantern[hanging=true]")
    who, heard = "tag=jaymoskingdoms.hermit_caller", lambda: held(BUBBLES, "LAST_HEARD")
    tp(c, x + .5, y + 1, z - .5, 0, 5)
    c.op("skywatch caller")
    try:
        if not c.check("a hermit sets out for the player", c.until(lambda: where(c, who), 10), where(c, who)):
            return
        seen = {}

        def knocks(c):
            seen["knock"] = watch(c, lambda: "watch.caller.knock" in heard(), 50)
            time.sleep(2)
        c.film("inside a small house: somebody knocks at the shut door and calls through it", 6, knocks)
        c.check("they knock at the door", seen["knock"], heard()[-300:])

        def lets_in(c):
            c.look_at((x + .5, y + 2, z + 3.5)); time.sleep(.3)
            if yes(c, f"block {x} {y + 1} {z + 3} minecraft:oak_door[open=false]"):
                c.use()
            seen["says"] = c.until(lambda: "watch.caller.hello" in asked(), 15)
            time.sleep(2)
        c.film("the door is opened: a hermit in a worn robe stands there, greets the player in the talk box, says what's coming and gives a chart", 8, lets_in)
        c.check("let in, they say what they came for", seen["says"], asked()[:300])
        c.check("they leave the player a chart", yes(c, "items entity @s container.* minecraft:written_book"), c.op("data get entity @s Inventory")[:300])
        if TALK not in showing():
            open_box(c, lambda: c.look_at((where(c, who)[0][0], y + 2.4, where(c, who)[0][2])))
        c.film("asked why it matters, they tell you", 5, lambda c: seen.update(why=answer(c, "talk.jaymoskingdoms.watch.caller.why")))
        c.check("they answer a question", seen["why"] and c.until(lambda: "watch.caller.because" in asked() + heard(), 8), asked()[:300])
    finally:
        c.close()
        c.op(f"kill @e[{who}]")
        c.op("crewforget jaymoskingdoms:hermit_called")


@scene("road-bandits-lie-in-wait", prs=[4188], needs="Four road bandits crouch still in cover by the road, and all spring at once on a traveller who comes near")
@in_survival
def bandits(c):
    c.stage()
    x, y, z = c.centre
    c.op(f"fill {x - 16} {y} {z + 25} {x + 16} {y} {z + 62} minecraft:smooth_stone")
    # (something to hide behind, either side of the way)
    for a, d in ((-7, 34), (-9, 42), (7, 36), (9, 44), (-6, 49), (6, 51)):
        c.op(f"fill {x + a - 1} {y + 1} {z + d} {x + a + 1} {y + 2} {z + d} minecraft:spruce_leaves[persistent=true]")
    c.op("effect give @s minecraft:resistance 300 2 true")
    c.op("gamemode survival @s")
    who = "tag=jaymoskingdoms_highwayman"
    c.look(180, 0)                     # (they come into the world behind a player's back)
    c.op("kingdom roadfolk bandits")
    if not c.check("four bandits are there", c.until(lambda: many(c, who) == 4, 25), many(c, who)):
        return
    time.sleep(8)
    tp(c, x + .5, y + 1, z + 16.5, 0, 5)
    lay, full = where(c, who), hp(c)
    c.film("the road ahead between low hedges: if anyone can be seen at all, they are down on their haunches behind leaves and do not move", 5)
    still = [gap(a, b) for a, b in zip(lay, where(c, who))]
    c.check("they keep still while the player is far off", still and sum(s < 1 for s in still) >= 3 and hp(c) == full, still)
    seen = dict(near=0)

    def walk(c):
        c.hold("key.forward")
        try:
            c.until(lambda: min(gap(p, c.state()["pos"]) for p in where(c, who)) < 8, 25, .2)
        finally:
            c.let_go("key.forward")

        def sprung():
            at = c.state()["pos"]
            seen["near"] = max(seen["near"], sum(gap(p, at) < 5 for p in where(c, who)))
            return seen["near"] >= 2 and hp(c) < full
        watch(c, sprung, 15, .4); time.sleep(2)
    c.view("behind")
    c.film("the player walks up the road: all at once ragged men with swords and a bow jump up from both sides, one shouts, and they go for him", 10, walk)
    c.check("they spring and close in on the player", seen["near"] >= 2, seen)
    c.check("they hurt him", hp(c) < full, f"{full} then {hp(c)}")


@scene("ronin-on-the-road", prs=[4188], needs="A ronin on the road stops you, asks for a bout or offers his sword, and coin hires him")
@in_survival
def ronin(c):
    c.stage()
    x, y, z = c.centre
    c.op(f"fill {x + 25} {y} {z - 8} {x + 66} {y} {z + 8} minecraft:smooth_stone")
    c.op("effect give @s minecraft:resistance 300 2 true")
    c.op("gamemode survival @s")
    for n in range(1, 6):
        c.op(f"item replace entity @s hotbar.{n} with jaymoskingdoms:realm_silver 64")
    who = "tag=jaymoskingdoms_road_ronin"
    c.look(90, 0)
    c.op("kingdom roadfolk ronin")
    if not c.check("two ronin are on the road", c.until(lambda: many(c, who) == 2, 25), many(c, who)):
        return
    c.look(-90, 0)
    seen = {}

    def stops(c):
        seen["asks"] = watch(c, lambda: "speech.jaymoskingdoms.ronin" in asked(), 30)
        time.sleep(2)
    c.film("two men in road hats and worn robes walk up the road; near the player they stop, and one speaks to him over his head", 12, stops)
    if not c.check("one of them stops the player and speaks", seen["asks"], asked()[:300]):
        return
    c.check("his sword is for hire, and he can be left", "menu.jaymoskingdoms.ronin.hire" in answers() and "menu.jaymoskingdoms.ronin.leave" in answers(), answers())
    speaker = int((re.search(r"entityId=(\d+)", asked()) or [0, 0])[1])
    up = open_box(c, lambda: c.look_at(next(n for n in c.near("villager", 12) if n["id"] == speaker)))
    c.check("a right click opens the talk box", up, showing())
    hired = "jaymoskingdoms.drifter.hired"

    def pays(c):
        seen["paid"] = answer(c, "menu.jaymoskingdoms.ronin.hire")
        seen["thanks"] = c.until(lambda: hired in held(BUBBLES, "LAST_HEARD") or hired in held(GAME, "instance.gui.hud.overlayMessageString"), 10)
        time.sleep(2)
    c.film("the player pays: the box shuts and the ronin says he is his man", 8, pays)
    c.close()
    coins = re.search(r"Found (\d+)", c.op("clear @s jaymoskingdoms:realm_silver 0"))
    c.check("the coin is taken", coins and int(coins[1]) < 320, coins and coins[1])
    c.check("he says he is hired", seen["paid"] and seen["thanks"], held(BUBBLES, "LAST_HEARD")[-300:])
    c.op(f"kill @e[{who}]")


@scene("wayfarer-goes-up", prs=[4217, 4503], needs="The Wayfarer's plans used on a star engine: short of stuff they say so, else the whole ship goes up ahead of you, her Waydial drive kept")
@in_survival
def wayfarer(c):
    c.stage(size=36)
    x, y, z = c.centre
    engine, words = (x, y + 1, z + 3), lambda: held(GAME, "instance.gui.hud.overlayMessageString")
    c.op("setblock {} {} {} jaymoskingdoms:star_engine".format(*engine))
    c.op("gamemode survival @s")
    face = lambda: (c.look_at((engine[0] + .5, engine[1] + .5, engine[2] + .5)), time.sleep(.4), c.use())
    c.op("item replace entity @s hotbar.0 with jaymospowers:pod_module_waydial_drive")
    c.op("item replace entity @s hotbar.1 with jaymoskingdoms:wayfarer_plans")
    c.key("key.hotbar.1"); time.sleep(.5)
    wired = "jaymoskingdoms:star_engine[dial=true]"
    c.film("the player puts a small brass drive into a copper engine on the floor", 3, lambda c: face())
    c.check("the engine takes the Waydial drive", c.until(lambda: yes(c, "block {} {} {} {}".format(*engine, wired)), 5), words())
    c.key("key.hotbar.2"); time.sleep(.5)
    face()
    c.check("with nothing to build her of, the plans say what is wanting", c.until(lambda: "jaymoskingdoms.star.wants" in words(), 5, .2), words())
    c.op("powerdebug zfighter ship kit")
    time.sleep(1)
    copper = lambda: int((re.search(r"Found (\d+)", c.op("clear @s minecraft:copper_ingot 0")) or [0, 0])[1])
    had = copper()
    face()
    c.check("with it, she begins", c.until(lambda: yes(c, "block {} {} {} minecraft:air".format(*engine)), 5), words())
    c.op("gamemode creative @s")
    perch(c, x - 22, y + 10, z + 8, -65, 20)
    low, high = (x - 8, y + 1, z + 4), (x + 8, y + 14, z + 35)
    wheel = lambda: count(c, "jaymoskingdoms:ship_helm", low, high)
    c.hud(False)
    c.film("a copper ship goes up by herself from the keel, sparks where each block is set, till her hull, bridge and two big engines stand whole", 24,
           lambda c: (watch(c, wheel, 30, 1.5), time.sleep(3)))
    parts = {k: count(c, k, low, high) for k in ("jaymoskingdoms:ship_helm", "jaymoskingdoms:star_gun", "jaymoskingdoms:escape_hatch", "jaymoskingdoms:star_engine")}
    c.check("she has her wheel, three star guns, four escape hatches and her engine", list(parts.values()) == [1, 3, 4, 1], parts)
    c.check("her engine still has the Waydial drive", count(c, wired, low, high) == 1)
    c.check("the copper was taken for her", had - copper() == 192, f"{had} then {copper()}")


@scene("red-threads-tomb", prs=[4566], needs="A tomb comes up by night with a killer in black: red threads draw the player's life out from ten blocks off, and a light on him breaks them")
@in_survival
def tomb(c):
    c.stage(size=36, time_of_day="midnight")
    x, y, z = c.centre
    try:
        c.op("blackshell start")
        said = c.op("blackshell thing tomb")
        if not c.check("the tomb comes up", "Begun" in said, said):
            return
        c.op("tag @e[type=minecraft:husk,distance=..60,limit=1,sort=nearest] add crew_killer")
        foe = "tag=crew_killer"
        if not c.check("somebody stands in it", where(c, foe)):
            return
        a, b, d = where(c, foe)[0]
        posts = count(c, "minecraft:soul_lantern", (int(a // 1) - 5, y + 1, int(d // 1) - 6), (int(a // 1) + 5, y + 5, int(d // 1) + 6))
        c.check("a lamp stands at each corner of it", posts == 4, posts)
        # (ten blocks off on the side toward the middle of the floor)
        far = gap((a, 0, d), (x, 0, z)) or 1
        px, pz = a + (x - a) * 10 / far, d + (z - d) * 10 / far
        tp(c, px, y + 1, pz)
        c.look_at((a, y + 2, d))
        c.op("gamemode survival @s")
        full = hp(c)
        seen = {}

        def drinks(c):
            seen["low"] = watch(c, lambda: hp(c) < full - 3, 15, .4) and hp(c)
            time.sleep(1)
        c.film("night, blue lamps round an open stone box: a tall man in glossy black stands with red threads running to him from the player, whose hearts go down", 8, drinks)
        c.check("the threads draw his life out without a blow", seen["low"], f"{full} then {hp(c)}")
        slow = any("slowness" in str(e) for e in c.state().get("effects", []))
        c.check("and slow him", slow, c.state().get("effects"))
        at = where(c, foe)[0]

        def light(c):
            for i, j in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                c.op(f"execute positioned {at[0]} {y + 2} {at[2]} run setblock ~{i} ~ ~{j} minecraft:light[level=15] keep")
            time.sleep(2)
            seen["lit"] = hp(c)
            time.sleep(4)
            seen["after"] = hp(c)
        c.film("light is put round him: the threads burst in a red flash, and no thread reaches the player for some seconds", 7, light)
        c.check("light breaks the threads", seen["after"] >= seen["lit"], seen)
        health = lambda: number(c, f"@e[{foe},limit=1] Health") or 0
        was = health()
        c.op(f"damage @e[{foe},limit=1] 10 minecraft:player_attack by {c.me}")
        c.check("and he can be hurt then", health() < was - 5, f"{was} then {health()}")
    finally:
        c.op("blackshell stop")
        c.op("kill @e[type=minecraft:husk,distance=..80]")

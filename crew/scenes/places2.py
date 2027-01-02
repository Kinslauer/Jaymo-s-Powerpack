"""The newest buildings, towns, camps, roads, ships and lands that nobody had played: gone to, or raised on the staged floor."""
import math
import re
import time

import crew
from scene import *
from places import DARK, LAND, alone, campers, count, many, number, perch, raise_building, tp, where, yes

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
    # (not quite his hour yet, 13000: a night of his own begins then, and whatever was up before it goes)
    c.stage(size=36, time_of_day="84000")
    x, y, z = c.centre
    try:
        c.op("blackshell start")
        said = c.op("blackshell thing tomb")
        if not c.check("the tomb comes up", "Begun" in said, said):
            return
        foe = "tag=crew_killer"

        def found():
            c.op("tag @e[type=minecraft:husk,distance=..60,limit=1,sort=nearest] add crew_killer")
            return where(c, foe)
        if not c.check("somebody stands in it", c.until(found, 10, .5), c.op("execute if entity @e[type=minecraft:husk]")):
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
        struck = c.op(f"damage @e[{foe},limit=1] 10 minecraft:player_attack by {c.me}")
        c.check("and he can be hurt then", health() < was - 5, f"{was} then {health()}: {struck}")
    finally:
        c.op("blackshell stop")
        c.op("kill @e[type=minecraft:husk,distance=..80]")


# ---- other lands: there and home again
def away(c, go, world):
    """Sends the player off (a busy server answers late, so it is asked again) and waits till he stands there."""
    c.until(lambda: c.op(go) is not None, 30)
    return c.until(lambda: c.state().get("world") == world and "pos" in c.state(), 60)


def home(c):
    x, y, z = c.centre
    c.close()
    c.op("gamemode creative @s")
    c.until(lambda: c.op(f"execute in minecraft:overworld run tp @s {x} {y + 1} {z} 0 0") is not None and c.state().get("world") == "minecraft:overworld", 40, 2)


# ---- talk with one of MCA's people, whose numbered list may hide an answer a level down
def rows():
    return re.findall(r"[\w.:/-]+", held(GAME, "instance.gui.screen.jaymoskingdoms$rows"))


def work_talk(c, look):
    """Right clicks one of Powers' characters and picks "Talk about work" off MCA's list, wherever in it that is; whether the talk box came up."""
    look(); time.sleep(.3); c.use()
    tried = set()

    def go():
        now = rows()
        if TALK in showing():
            return True
        if "InteractScreen" not in showing():
            look(); time.sleep(.2); c.use(); time.sleep(.8)
        elif not now:
            crew.call("mouse", button="left", x=4, y=4)          # (a line waits for a click; in the corner it picks nothing)
        else:
            want = next((r for r in now if r in ("jaymoskingdoms_work", "jk:introduce")), None) or \
                next((r for r in now if r.startswith(("jk:tree.", "jk:topic.")) and r not in tried), None)
            if want:
                tried.add(want); c.key(str(now.index(want) + 1))
            else:
                tried.clear(); c.key("backspace")
    return bool(c.until(go, 35, .8))


@scene("ten-peoples-town", prs=[4481], needs="A town of one of the ten new peoples on an Uncharted world: its folk come out, one trades for coin, and a blow shuts every mouth")
@in_survival
def outer_town(c):
    c.stage()
    there, key, kind = "jaymospowers:outer_worlds", "talk.jaymospowers.outer.", "outer_folk"
    for n in range(1, 5):
        c.op(f"item replace entity @s hotbar.{n} with jaymoskingdoms:realm_silver 64")
    try:
        if not c.check("the player stands on Hivemere", away(c, "uncharted go hivemere", there), c.state().get("world")):
            return
        folk = lambda: sorted(c.near(kind, 60), key=lambda n: n["id"])
        c.check("townsfolk come out, nine in all", c.until(lambda: many(c, "type=jaymospowers:outer_folk") >= 7, 45, 1), many(c, "type=jaymospowers:outer_folk"))
        c.hud(False)
        c.film("a small town round a square under a strange sky: seven houses of one odd style, a pad for a ship, and people with four arms about", 9, lambda c: pan(c, (0, 90, 180, 270, 360), 2))

        def brought(n):
            """One of them, set down in front of the player."""
            a, b, d = n["pos"]
            c.op("tag @e[tag=crew_asked] remove crew_asked")
            c.op(f"execute positioned {a} {b} {d} run tag @e[type=jaymospowers:outer_folk,sort=nearest,limit=1] add crew_asked")
            # (held there, or they walk home before they are asked)
            c.op("data merge entity @e[tag=crew_asked,limit=1] {NoAI:1b}")
            c.op("execute at @s rotated ~ 0 run tp @e[tag=crew_asked,limit=1] ^ ^ ^2.2 facing entity @s")
            time.sleep(.7)
            return lambda: c.look_at(next(m for m in c.near(kind, 12) if m["id"] == n["id"]))
        c.look(0, 0)
        # (they come out in the order of their work, the trader second)
        for n in (folk()[1:] + folk()[:1])[:4]:
            look = brought(n)
            if open_box(c, look) and key + "opt.buy" in answers():
                break
            c.note(f"{n['name']}: {showing()} {asked()[:260]}")
            c.close()
        if not c.check("one of them trades", key + "opt.buy" in answers(), answers()):
            return
        c.film("one of the four-armed folk close to, the talk box open: every pair of arms hangs or moves as arms do, the face looks at the player, the words are words and no code names", 4)
        coins = lambda: int((re.search(r"Found (\d+)", c.op("clear @s jaymoskingdoms:realm_silver 0")) or [0, 0])[1])
        seen = dict(had=coins())

        def buys(c):
            seen["asked"] = answer(c, key + "opt.buy")
            seen["goods"] = c.until(lambda: key + "opt.one" in answers(), 8)
            time.sleep(1)
            seen["bought"] = answer(c, key + "opt.one")
            time.sleep(1.5)
        c.film("asked for wares, they name goods of their world and a price in the player's coin; one lot is bought", 10, buys)
        c.check("they sell for coin", seen["bought"] and coins() < seen["had"], f"{seen['had']} then {coins()}")
        c.close()
        c.op("gamemode survival @s")
        look = brought(folk()[0])
        look(); time.sleep(.3)
        c.attack()
        c.check("a blow is held against the player", c.until(lambda: "hivemere" in c.op('data get entity @s "fabric:attachments"."jaymospowers:outer_folk_grudges"'), 5),
                c.op('data get entity @s "fabric:attachments"."jaymospowers:outer_folk_grudges"'))
        c.op("gamemode creative @s")
        look = brought(folk()[-1])

        def shunned(c):
            open_box(c, look); time.sleep(2)
        c.film("another of them is spoken to: they turn the player away in a line and offer nothing", 5, shunned)
        c.check("then nobody there will deal with him", ".cross." in asked() and not answers(), asked()[:300])
    finally:
        c.op("crewforget jaymospowers:outer_folk_grudges")
        home(c)


@scene("lastlight-people", prs=[4340], needs="Lastlight on Halfday: three peoples each in their own clothes, and the same faces when the player comes back")
def lastlight(c):
    c.stage()
    there, who = "jaymospowers:halfday", "tag=jaymospowers_shore_folk"

    def told(key, of=who):
        """This part of each one's looks (MCA keeps them in a box of its own, or beside the rest)."""
        out = "".join(c.op(f"execute as @e[{of}] run data get entity @s {at}{key}") for at in ("MCAData.", ""))
        return re.findall(r'data: "([^"]*)"', out)
    try:
        if not c.check("the player stands in Lastlight", away(c, "farshore town", there), c.state().get("world")):
            return
        c.check("its people come out", c.until(lambda: many(c, who) >= 12, 60, 1), many(c, who))
        c.hud(False)
        c.film("a small walled town under a strange sky, people about in it at their work", 6, lambda c: pan(c, (60, 120, 180), 2))
        worn, hair = told("Clothes"), told("Hair")
        peoples = {p: sum(f"clothing/shore/{p}_" in w for w in worn) for p in ("orr", "veth", "sarn")}
        c.check("they wear the clothes of three peoples, and nobody anything else", all(peoples.values()) and sum(peoples.values()) == len(worn), worn)
        px, py, pz = c.state()["pos"]
        got = {}
        for _ in range(17):
            c.op(f"tag @e[{who},tag=!crew_seen,sort=nearest,limit=1] add crew_now")
            people = next((p for p in peoples if any(f"/shore/{p}_" in w for w in told("Clothes", "tag=crew_now"))), None)
            if people and people not in got:
                got[people] = c.op(f"tp @e[tag=crew_now] {px - 3} {py} {pz + (len(got) - 1) * 1.8} facing entity @s")
            c.op("tag @e[tag=crew_now] add crew_seen"); c.op("tag @e[tag=crew_now] remove crew_now")
            if len(got) == 3:
                break
        c.look(90, 5)
        c.film("three people in a row: undyed wool with a green sash and an apron; a long dark coat buttoned with glass; a striped jersey and sea boots. No missing or plain skin on anyone", 5)
        home(c)
        time.sleep(3)
        if not c.check("the player can go there again", away(c, "farshore town", there), c.state().get("world")):
            return
        c.until(lambda: many(c, who) >= 12, 60, 1)
        again = told("Hair")
        same = sum(h in hair for h in again)
        c.check("the same people are there, with the same hair", len(set(hair)) > 3 and same >= len(again) * .8 and len(again) >= 12, f"{same} of {len(again)}")
    finally:
        home(c)


@scene("tinkerer-tests-a-mech", prs=[2691, 2727], needs="The Mad Tinkerer out on the road trying a mech on hay-headed dummies, or mending a pod with its parts on the grass")
def tinkerer_mech(c):
    c.stage(size=44)
    x, y, z = c.centre
    him, props, mech = "tag=jaymospowers_tinkerer_road", "tag=jaymospowers_tinkerer_prop", "type=jaymospowers:android_mech"
    try:
        c.op("tinkerer visit mech")
        if not c.check("the Tinkerer is there", c.until(lambda: many(c, him) == 1, 10), many(c, him)):
            return
        c.check("with a mech and three dummies", many(c, f"{mech},{props}") == 1 and many(c, f"type=minecraft:armor_stand,{props}") == 3, many(c, props))
        a, b, d = where(c, him)[0]
        # (from the side he was sent from, near enough to see all of it)
        off = gap((a, 0, d), (x, 0, z)) or 1
        perch(c, round(a + (x - a) * 9 / off), y + 4, round(d + (z - d) * 9 / off), 0, 0)
        c.look_at((a, y + 1, d))
        c.hud(False)
        was, seen = where(c, f"{mech},{props}"), {}

        def test(c):
            def moved():
                at = where(c, f"{mech},{props}")
                return at and was and gap(at[0], was[0]) > 2
            seen["moved"] = watch(c, moved, 20); time.sleep(5)
        c.film("a man in goggles watches a walking machine go round and shoot at armour stands with hay bales for heads, and writes in a book", 14, test)
        c.check("the mech walks its rounds", seen["moved"], where(c, f"{mech},{props}"))
        c.check("he writes in a book", many(c, f'{him},nbt={{equipment:{{mainhand:{{id:"minecraft:writable_book"}}}}}}') == 1)
        c.op(f"kill @e[{him}]")
        c.op(f"kill @e[{props}]")
        c.op("kill @e[type=minecraft:item,distance=..64]")
        time.sleep(1)
        c.op(f"kill @e[{him}]")                     # (killed, an echo of him steps out and goes on)
        tp(c, x + .5, y + 1, z + .5, 0, 0)
        c.op("tinkerer visit pod")
        left = lambda: many(c, f"type=minecraft:item,{props}")
        c.check("he can be met at a broken pod, three of its parts on the ground", c.until(lambda: many(c, f"type=!minecraft:item,type=!minecraft:armor_stand,{props}") == 1 and left() == 3, 10), left())
        (a, b, d), = where(c, f"type=!minecraft:item,{props}")[:1] or [(x, y, z)]
        off = gap((a, 0, d), (x, 0, z)) or 1
        perch(c, round(a + (x - a) * 6 / off), y + 3, round(d + (z - d) * 6 / off), 0, 0)
        c.look_at((a, y + 1, d))
        c.film("a small round ship stands smoking, open where parts are missing, the parts lying beside it; he hammers at it and sparks fly", 7)
    finally:
        c.op(f"kill @e[{him}]")
        c.op(f"kill @e[{props}]")


@scene("tinkerer-camp-wares", prs=[2691, 2727], needs="The Tinkerer camped by the road: he says why he has come, gives a riddle, and opens his bench wares to anyone")
def tinkerer_camp(c):
    c.stage(size=44)
    x, y, z = c.centre
    him, road = "tag=jaymospowers_tinkerer_road", "talk.jaymospowers.tinkerer.road."
    c.op("item replace entity @s hotbar.1 with jaymoskingdoms:realm_silver 64")
    try:
        c.op("tinkerer visit camp")
        if not c.check("the Tinkerer is there", c.until(lambda: many(c, him) == 1, 10), many(c, him)):
            return
        a, b, d = where(c, him)[0]
        box = (int(a // 1) - 3, y, int(d // 1) - 3), (int(a // 1) + 3, y + 3, int(d // 1) + 3)
        c.check("with his bench and a lit fire", count(c, "jaymospowers:future_workbench", *box) == 1 and count(c, "minecraft:campfire[lit=true]", *box) == 1)
        off = gap((a, 0, d), (x, 0, z)) or 1
        tp(c, a + (x - a) * 3 / off, y + 1, d + (z - d) * 3 / off)
        look = lambda: c.look_at(c.near("villager", 12)[0])
        look()
        c.hud(False)
        c.film("a camp by the road: a man in goggles at a strange bench, a fire beside it", 4)
        c.hud(True)
        seen = {}

        def talks(c):
            seen["open"] = work_talk(c, look)
            time.sleep(1.5)
        c.film("spoken to about work, he greets the player in the talk box with a list of things to ask", 12, talks)
        if not c.check("his own talk opens", seen["open"] and road + "greet" in asked(), asked()[:300] + showing()):
            return
        offers = answers()
        c.check("he can be asked why he is here, for a riddle and for his wares", all(road + k in offers for k in ("ask_why", "ask_hint", "wares")), offers)
        answer(c, road + "ask_hint")
        c.check("he gives a riddle", c.until(lambda: road + "hint." in asked(), 6), asked()[:300])
        answer(c, "talk.jaymospowers.zfighter.back")
        c.until(lambda: road + "wares" in answers(), 6)
        c.film("asked what he has for sale, his counter opens: odd machine parts, each priced in coin", 6, lambda c: (answer(c, road + "wares"), time.sleep(3)))
        c.check("his wares open to anyone", c.until(lambda: "MerchantScreen" in showing(), 8), showing())
        c.close()
        c.op(f"kill @e[{him}]")
    finally:
        c.close()
        c.op(f"kill @e[{him}]")
@scene("tinkerers-tower", prs=[2697], needs="The Tinkerer's tower out in the land: his bench downstairs, his forge upstairs, no mapmaker, and himself at work by day")
def tinkerer_tower(c):
    c.stage()
    spot = c.state()["pos"]
    try:
        said = c.op("tinkerer tower")
        if not c.check("there is a tower to go to", c.until(lambda: gap(c.state()["pos"], spot) > 200, 20), said):
            return
        px, py, pz = (math.floor(v) for v in c.state()["pos"])
        c.until(lambda: not yes(c, f"block {px} {py - 1} {pz} minecraft:air"), 20)
        low, high = (px - 12, py - 2, pz - 12), (px + 12, py + 28, pz + 12)
        bench, forge = count(c, "jaymospowers:future_workbench", low, high), count(c, "jaymospowers:rig_forge", low, high)
        c.check("the player stands in a room with the bench, and a Rig Forge is upstairs", bench == 1 and forge == 1, f"{bench} benches, {forge} forges")
        c.check("the Tinkerer is there by day", c.until(lambda: many(c, "tag=jaymospowers_tinkerer_tower") == 1, 15), many(c, "tag=jaymospowers_tinkerer_tower"))
        maps = many(c, 'nbt={VillagerData:{profession:"minecraft:cartographer"}}')
        c.check("the mapmaker who came with the tower has gone", not maps, maps)
        c.hud(False)
        c.film("inside: a furnished workroom with a strange bench in it and the man in goggles beside it; he stands on the floor, in no wall or table", 7, lambda c: pan(c, (0, 90, 180, 270), 8))
        perch(c, px - 26, py + 16, pz - 26, -45, 15)
        c.film("from outside: one tall tower standing whole on the land, not sunk in it or hanging over it, no piece missing", 5)
    finally:
        home(c)


@scene("tinkerers-lab", prs=[2703], needs="The Tinkerer's lab under the Toxic Caves: six glass tubes with sleepers in them, and the glass broken lets one out")
@in_survival
def tinkerer_lab(c):
    c.stage()
    spot = c.state()["pos"]
    asleep = "tag=jaymospowers_tube_sleeper"
    c.op("effect give @s minecraft:resistance 300 3 true")
    try:
        # (the first time it is asked for, it is looked for and cut)
        got = c.until(lambda: c.op("tinkerer lab") is not None and gap(c.state()["pos"], spot) > 100, 240, 4)
        if not c.check("there is a lab to go to", got, c.op("tinkerer lab")):
            return
        # (the player is put down beside his bench, a block off the hall's middle each way)
        a, b, d = (math.floor(v) for v in c.state()["pos"])
        a, b, d = a + 1, b - 1, d - 1
        low, high = (a - 10, b, d - 8), (a + 10, b + 8, d + 8)
        tubes = count(c, "minecraft:soul_sand", low, high)
        c.check("six tubes stand in the hall", c.until(lambda: count(c, "minecraft:soul_sand", low, high) == 6, 10, 1), tubes)
        things = {k: count(c, k, low, high) for k in ("jaymospowers:future_workbench", "jaymospowers:rig_forge", "jaymospowers:symbiote_incubator", "jaymospowers:symbiote_containment_tank")}
        c.check("with his bench, his forge and the symbiotes' tanks", list(things.values()) == [1, 1, 2, 2], things)
        c.check("somebody sleeps in each", c.until(lambda: many(c, asleep) == 6, 20), many(c, asleep))
        wet = count(c, "minecraft:water", (a - 9, b + 1, d - 3), (a + 9, b + 1, d + 3))
        c.check("no water stands on the hall's floor", not wet, wet)
        tp(c, a + .5, b + 1, d + .5, 180, -5)
        c.hud(False)
        c.film("a pale hall underground: two rows of three green glass tubes of bubbling water, somebody asleep standing in each, tanks and benches between. No acid from the caves on the floor", 8, lambda c: pan(c, (225, 180, 135, 45, 0, -45), -2))
        tp(c, a + .5, b + 1, d - 1.5, 180, 0)
        c.hud(True)

        def breaks(c):
            c.op(f"setblock {a} {b + 2} {d - 4} minecraft:air destroy")
            c.until(lambda: many(c, asleep) == 5, 8); time.sleep(3)
        c.film("the glass of the middle tube goes: water splashes, and the android in it opens its eyes and steps out with a gun", 6, breaks)
        c.check("one of them is awake", many(c, asleep) == 5, many(c, asleep))
    finally:
        c.op("kill @e[type=!minecraft:player,distance=..40,tag=!jaymospowers_tinkerer_lab,tag=!jaymospowers_tube_sleeper]")
        home(c)


@scene("spared-gate-machines", prs=[4439, 4444], needs="Through a door to the Spared: a walled city whose machines shoot the gifted off the road, till one's arm is tied with string and it blows itself up")
@in_survival
def spared(c):
    c.stage()
    there, kind = "jaymoskingdoms:spared", "type=jaymoskingdoms:spared_machine"
    c.op("power set @s web")
    c.op("item replace entity @s hotbar.0 with minecraft:string 4")
    c.op("effect give @s minecraft:resistance 300 2 true")
    time.sleep(1)
    c.calm()
    try:
        door = c.op("otherworld spared")
        a, b, d = c.state()["pos"]

        def through(c):
            # (nothing takes him till the land on the far side is ready: back before the door, and in again)
            def walks():
                c.op(f"tp @s {a} {b} {d} ~ ~"); time.sleep(.5)
                c.hold("key.forward")
                try:
                    return c.until(lambda: c.state().get("world") == there, 2.5, .2)
                finally:
                    c.let_go("key.forward")
            time.sleep(1); c.until(walks, 45, .2)
        c.film("a door stands open in the air in front of the player; he walks through and is under another sky", 8, through)
        if not c.check("the door leads to the Spared", c.state().get("world") == there, door):
            return
        plan = lambda: [float(v) for v in re.findall(r"(?:x|z)=(-?\d+)", c.op("crewpeek com.jaymoskingdoms.spared.SparedPlan now"))]
        if not c.check("the land is laid out", c.until(lambda: len(plan()) == 2, 20)):
            return
        mid = plan() or (0, 0)
        # (a place stands on the middle of its chunk)
        city = [(math.floor(mid[0] + 252) >> 4) * 16 + 8, (math.floor(mid[1] + 20) >> 4) * 16 + 8]
        top = lambda p, q: c.op(f"execute positioned {p}.5 0 {q}.5 positioned over motion_blocking_no_leaves run tp @s ~ ~ ~ -90 0")
        post = lambda p: many(c, 'nbt={Tags:["jaymoskingdoms_spared:%s"]}' % p)
        c.op("gamemode creative @s")
        gx, gz = city[0] - 87, city[1] - 40
        c.until(lambda: top(gx - 30, gz) is not None and abs(c.state()["pos"][0] - gx + 30) < 2, 40, 2)
        c.check("guards stand at the gate and a clerk inside it", c.until(lambda: all(post(p) for p in ("gate_0", "gate_1", "clerk")), 40, 1),
                [post(p) for p in ("gate_0", "gate_1", "clerk")])
        c.look(-90, -3)
        c.hud(False)
        c.film("a stone city wall with towers and one gate across the road, guards either side, a squat gun on a block to left and right; the road runs up to it", 7, lambda c: pan(c, (-120, -60, -90), -3))
        # (the next gun along the wall, off the road)
        mx, mz = city[0] - 94, city[1] + 4
        c.until(lambda: top(mx - 13, mz) is not None and abs(c.state()["pos"][2] - mz) < 2, 20, 2)
        gun = lambda: min(c.near("spared_machine", 40), key=lambda n: gap(n["pos"], (mx, 0, mz)))
        if not c.check("a machine stands outside the wall", c.until(lambda: gap(gun()["pos"], (mx, 0, mz)) < 3, 20), c.near("spared_machine", 60)):
            return
        gid = gun()
        c.op(f"execute positioned {mx} ~ {mz} run tag @e[{kind},sort=nearest,limit=1] add crew_gun")
        c.look_at(gid)
        c.op("gamemode survival @s")
        full, seen = hp(c), {}

        def shot(c):
            seen["hit"] = watch(c, lambda: hp(c) < full, 15, .4); time.sleep(1)
        c.film("the gun turns to the player, a thin red line runs from it to him and thickens, then a bolt of fire goes along it", 8, shot)
        c.check("it shoots a gifted player who comes off the road", seen["hit"], f"{full} then {hp(c)}")
        c.op("gamemode creative @s"); c.op("effect give @s minecraft:instant_health 1 3 true")
        c.op("execute at @e[tag=crew_gun,limit=1] run tp @s ~-2 ~ ~ facing entity @e[tag=crew_gun,limit=1]")
        c.op("effect give @s minecraft:slow_falling 20 0 true")
        c.op("gamemode survival @s"); c.key("key.hotbar.1")
        health = lambda: number(c, "@e[tag=crew_gun,limit=1] Health")
        was = health()

        def ties(c):
            def tied():
                c.look_at(gid); time.sleep(.2); c.use()
                return "spared.tied" in held(GAME, "instance.gui.hud.overlayMessageString")
            seen["tied"] = c.until(tied, 10, .4)
            seen["own"] = c.until(lambda: (health() or 0) < was - 15, 15, .4); time.sleep(1)
        c.film("close by it, the player ties its arm with string, and its next shot goes off inside it in a burst of smoke", 10, ties)
        c.check("string ties its arm", seen["tied"])
        c.check("tied, its shot goes off inside it", seen["own"], f"{was} then {health()}")
    finally:
        c.op("power clear @s")
        home(c)


@scene("nowhere-to-hide-from-them", prs=[2923],
       needs="A zombie with no way up to the player lays blocks and climbs to him, and a troll breaks a hole in the wall he hides behind")
@in_survival
def find_a_way(c):
    c.stage()
    x, y, z = c.centre
    c.op("effect give @s minecraft:resistance 300 3 true")
    c.op(f"fill {x - 1} {y + 1} {z} {x + 1} {y + 5} {z + 2} minecraft:stone")
    box = (x - 9, y + 1, z - 9), (x + 9, y + 9, z + 12)
    laid = lambda: sum(count(c, "minecraft:" + b, *box) for b in ("dirt", "oak_planks", "cobblestone", "coarse_dirt", "gravel", "netherrack"))
    c.check("the rule that lets mobs change blocks is on", "true" in c.op("gamerule mob_griefing"), c.op("gamerule mob_griefing"))
    tp(c, x + .5, y + 6, z + 1.5, 0, 45)
    c.op("gamemode survival @s")
    who = "tag=crew_climber"
    try:
        # (a helmet, or the noon sun burns it)
        c.op(f'summon minecraft:zombie {x} {y + 1} {z + 9} {{Tags:["crew_climber"],PersistenceRequired:1b,equipment:{{head:{{id:"minecraft:iron_helmet"}}}}}}')
        if not c.check("the zombie is there", c.until(lambda: where(c, who), 6)):
            return
        c.step()
        # (it goes for nobody it hasn't noticed: a blow tells it where he is)
        c.op(f"damage @e[{who},limit=1] 1 minecraft:player_attack by {c.me}")
        full, up, most = hp(c), [0], [0]

        def climbs(c):
            def near_him():
                most[0] = max(most[0], laid())
                spot = where(c, who)
                if spot:
                    up[0] = max(up[0], spot[0][1] - y - 1)
                    c.look_at((spot[0][0], spot[0][1] + 1.2, spot[0][2]))
                return up[0] >= 3.5 or hp(c) < full
            c.until(near_him, 30, .4)
        c.film("seen from the top of a stone block five high: a zombie walks up to it, and puts blocks of dirt or wood under its own feet, hop by hop, "
               "until it stands level with the player. Broken: it only stands at the foot", 8, climbs)
        c.check("it laid blocks of its own", max(most[0], laid()) >= 2, most[0])
        c.check("it came up to him", up[0] >= 3.5, f"{up[0]:.1f} blocks up")
        c.op(f"kill @e[{who}]")

        # ---- a wall, and a troll outside it
        c.op(f"fill {x - 9} {y + 1} {z - 9} {x + 9} {y + 9} {z + 12} minecraft:air")
        c.op("kill @e[type=minecraft:item,distance=..32]")
        low, high = (x - 3, y + 1, z - 3), (x + 3, y + 4, z + 3)
        c.op(f"fill {x - 3} {y + 1} {z - 3} {x + 3} {y + 4} {z + 3} minecraft:cobblestone hollow")
        c.op(f"fill {x - 2} {y + 1} {z - 2} {x + 2} {y + 3} {z + 2} minecraft:air")
        c.op(f"setblock {x} {y + 3} {z - 2} minecraft:lantern[hanging=true]")
        tp(c, x + .5, y + 1, z - 1, 0, 5)
        stone = count(c, "minecraft:cobblestone", low, high)
        c.op(f"fill {x - 2} {y + 1} {z + 3} {x + 2} {y + 3} {z + 3} minecraft:air")
        # (a troll that is killed gets up again, unless fire did it: one of an earlier go may still be about)
        c.op("tag @e[tag=crew_troll] remove crew_troll")
        c.op(f'summon jaymoskingdoms:troll {x} {y + 1} {z + 9} {{Tags:["crew_troll"],PersistenceRequired:1b,Rotation:[180f,0f]}}')
        if not c.check("the troll is there", c.until(lambda: where(c, "tag=crew_troll"), 6)):
            return
        left = [stone]

        def smashes(c):
            # (it has to see him before the wall is shut: one it never saw is soon forgotten)
            c.op(f"damage @e[tag=crew_troll,limit=1] 1 minecraft:player_attack by {c.me}")
            c.until(lambda: "data: " in c.op("execute as @e[tag=crew_troll] on target run data get entity @s Pos") and where(c, "tag=crew_troll")[0][2] < z + 8, 6, .2)
            c.op(f"fill {x - 2} {y + 1} {z + 3} {x + 2} {y + 3} {z + 3} minecraft:cobblestone")

            def open_wall():
                left[0] = count(c, "minecraft:cobblestone", low, high)
                return left[0] <= stone - 4
            watch(c, open_wall, 30, .5); time.sleep(2)
        c.film("inside a shut cobblestone room: heavy steps outside, and then a piece of the wall two wide and three high bursts in and a troll stands in the gap. "
               "Broken: nothing comes through", 8, smashes)
        c.check("the troll broke a hole big enough for itself", left[0] <= stone - 4, f"{stone} cobblestone, then {left[0]}")
    finally:
        c.op("kill @e[tag=crew_climber]")
        c.op("damage @e[tag=crew_troll,limit=1] 500 minecraft:on_fire")


@scene("starlight-door", prs=[3415],
       needs="A diamond of chiseled voidstone lit with the Orb of Prophecy is a door to the Starlight, and the door there leads back")
@in_survival
def starlight(c):
    c.stage()
    x, y, z = c.centre
    c.op(f"fill {x - 5} {y + 1} {z + 2} {x + 5} {y + 8} {z + 6} minecraft:air")
    for a, b in ((0, 0), (-1, 1), (1, 1), (-2, 2), (2, 2), (-1, 3), (1, 3), (0, 4)):
        c.op(f"setblock {x + a} {y + 1 + b} {z + 4} jaymoskingdoms:chiseled_voidstone")
    c.op(f"setblock {x} {y + 1} {z + 3} minecraft:stone_bricks")          # (a step up to it)
    lit = lambda: count(c, "jaymoskingdoms:starlight_portal", (x - 2, y + 1, z + 4), (x + 2, y + 5, z + 4))
    c.op("item replace entity @s hotbar.0 with jaymoskingdoms:orb_of_prophecy")
    c.key("1")
    tp(c, x + .5, y + 1, z + .5, 0, 0)
    there = lambda: c.state().get("world") == "jaymoskingdoms:starlight"
    here = lambda: c.state().get("world") == "minecraft:overworld"

    def lights(c):
        time.sleep(1)
        c.look_at((x + .5, y + 1.5, z + 4)); time.sleep(.3)
        # (the step stands before the lowest stone, so the one beside it)
        c.look_at((x + 1.5, y + 2.5, z + 4)); time.sleep(.3)
        c.use(); c.until(lit, 5, .3)
        c.look(0, -5); time.sleep(2)
    c.film("a diamond of dark carved stone with nothing in it; the orb is used on it and a glowing pane fills it at once, tip to tip", 4, lights)
    if not c.check("the orb lights the door, five blocks of it", lit() == 5, lit()):
        return
    try:
        c.op("gamemode survival @s")

        def goes(c):
            tp(c, x + .5, y + 2, z + 3.5, 0, 0)
            c.key("key.forward", 250)
            c.until(there, 25)
        c.film("the player steps up into the pane and stands in it: the picture swims for about four seconds, then he is somewhere else", 4, goes)
        if not c.check("four seconds in the door lead to the Starlight", c.until(there, 30), c.state().get("world")):
            return
        c.until(lambda: "pos" in c.state(), 20)
        c.check("he steps out of a door there too", c.until(lambda: yes(c, "block ~ ~ ~ jaymoskingdoms:starlight_portal"), 8), c.state().get("pos"))
        c.op("gamemode creative @s")
        # (out of the pane, or it takes him straight home again)
        a, b, d = c.state()["pos"]
        c.op("tp @s ^ ^1 ^5")
        c.until(lambda: gap(c.state()["pos"], (a, b, d)) > 3, 5)
        c.hud(False)
        c.op("effect give @s minecraft:slow_falling 60 0 true")
        c.film("the Starlight: a night that never ends with stars over grey hills and purple trees, not a black void or missing colours", 7,
               lambda c: pan(c, (60, 140, 220), 2))
        biome = str(c.state().get("biome"))
        c.check("the land there is the Starlight's own, no meadow or void", biome.startswith("jaymoskingdoms:"), biome)
        c.look_at((a, b + 1, d))
        c.film("the door he came out of, standing whole on the ground there", 3)
        c.hud(True)
        c.op(f"tp @s {a} {b} {d}")
        c.check("the door leads home", c.until(here, 30), c.state().get("world"))
    finally:
        home(c)


@scene("gatekeeper-trial", prs=[3524],
       needs="The Gatekeeper at a portal ruin is talked to, won't trade with a stranger, and fights the one who challenges him")
@in_survival
def gatekeeper(c):
    c.stage(size=32)
    x, y, z = c.centre
    who = "tag=crew_keeper"
    c.op("effect give @s minecraft:resistance 300 3 true")
    c.op(f'summon jaymoskingdoms:the_gatekeeper {x} {y + 1} {z + 4} {{Tags:["crew_keeper"]}}')
    spot = c.until(lambda: where(c, who), 8)
    if not c.check("the Gatekeeper is there", spot):
        return
    # (at the middle of him: he stoops, and a look at the height of his face went over his hood)
    face = lambda: [c.look_at(h) for h in c.near("jaymoskingdoms:the_gatekeeper", 12)[:1]]
    boss = lambda: "GatekeeperScreen" in showing()

    def talks(go):
        def once():
            face(); time.sleep(.3); c.use()
            return c.until(boss, 3, .3)
        return c.until(once, 15, .5) and go()
    try:
        c.op("gamemode survival @s")
        tp(c, x + .5, y + 1, z + 1.5, 0, 0)
        seen = {}
        c.film("the Gatekeeper, a tall man in a cloak with a wreath, waits; a right click opens his words in a panel with answers under it", 4,
               lambda c: seen.update(open=talks(lambda: True)))
        if not c.check("he talks", seen["open"], showing()):
            return
        c.film("asked to trade, he says no to one who hasn't passed his trial", 3, lambda c: (time.sleep(.5), c.press("Trade"), time.sleep(1.5)))
        c.check("he won't trade with a stranger", "deny_trade" in held(GAME, "instance.gui.screen.line"), held(GAME, "instance.gui.screen.line"))
        c.close(); time.sleep(1)
        full, began = hp(c), where(c, who)[0]
        fight = dict(moved=0, hurt=False)

        def trial(c):
            if not talks(lambda: True):
                return
            time.sleep(.5); c.press("Challenge"); time.sleep(1); c.press("Challenge")
            c.until(lambda: not boss(), 4)
            c.step()

            def fighting():
                spot = where(c, who)
                if spot:
                    fight["moved"] = max(fight["moved"], gap(spot[0], began))
                    c.look_at((spot[0][0], spot[0][1] + 1.3, spot[0][2]))
                fight["hurt"] = hp(c) < full
                return fight["hurt"] and fight["moved"] > 1
            c.until(fighting, 30, .4); time.sleep(3)
        c.film("challenged twice over, he takes up a great weapon, his boss bar comes up, and he goes for the player with swings, leaps or shots", 9, trial)
        c.check("the trial begins: he leaves his post", fight["moved"] > 1, fight)
        c.check("he strikes the player", fight["hurt"], fight)
        c.check("he knows who his foe is", "data:" in c.op(f"data get entity @e[{who},limit=1] foe"), c.op(f"data get entity @e[{who},limit=1] foe"))
    finally:
        c.close()
        c.op(f"kill @e[{who}]")


@scene("captive-freed-by-hand", prs=[3951], needs="Holding the interact key on someone in a camp's chains works the chain loose until it gives")
def captive(c):
    # (near an older village the law would have them out of their chains already, and the command says nothing)
    for _ in range(3):
        c.stage(size=32)
        said = c.op("kingdom captive")
        if "captive in chains" in said:
            break
        c.note("no captive could be held here (a settlement's own ground): another spot")
    x, y, z = c.centre
    alone(c)
    c.op("kill @e[type=!minecraft:player,distance=..30]")
    c.op("kingdom camp found barbarian")
    if not c.check("the camp has its people", c.until(lambda: campers(c), 10)):
        return
    tp(c, x + .5, y + 1, z + 28.5, 0, 0)
    c.op("clear @s")                   # (an empty hand, and no blade: bare hands take a few seconds)
    c.op("kingdom captive")
    chained = 'nbt={"fabric:attachments":{"jaymoskingdoms:bound":1b}}'
    c.op(f"execute positioned {x + .5} {y + 1} {z + 30.5} run tag @e[distance=..3,{chained},sort=nearest,limit=1] add crew_bound")
    who = "tag=crew_bound"
    bound = lambda: many(c, f"{who},{chained}")
    if not c.check("somebody sits there in chains", c.until(bound, 6) == 1, bound()):
        return
    try:
        words = []

        def works(c):
            at = (where(c, who) or [[x + .5, y + 1, z + 30.5]])[0]
            c.look_at((at[0], at[1] + .7, at[2])); time.sleep(1.5)
            c.hold("key.jaymoskitchen.interact")
            try:
                def gives():
                    said = held(GAME, "instance.gui.hud.overlayMessageString")
                    if "captive.working" in said and not words:
                        words.append(said)
                    return not bound()
                c.until(gives, 25, .3)
            finally:
                c.let_go("key.jaymoskitchen.interact")
            time.sleep(3)
        c.film("somebody in chains by a camp's gate; the prompt says free them (hold); the key is held once and never let go, the chain clanks and after some "
               "seconds breaks, and they stand up and speak. Broken: it stops after one clank", 9, works)
        c.check("the player is told to keep holding", words, held(GAME, "instance.gui.hud.overlayMessageString"))
        c.check("one long press takes the chains off", not bound(), bound())
        freed = c.op(f'data get entity @e[{who},limit=1] "fabric:attachments"."jaymoskingdoms:captive".rescuer')
        c.check("they know who freed them", "[I;" in freed, freed)
    finally:
        c.let_go("key.jaymoskitchen.interact")
        c.op(f"kill @e[{who}]")


@scene("school-library-mage-tower", prs=[2846],
       needs="The five newer town buildings stand whole: a school, an archery range, a library, a mage's tower and a ranch")
def civic(c):
    c.stage(size=36)
    x, y, z = c.centre
    alone(c)
    tp(c, x + .5, y + 1, z - 23.5)
    c.op("kingdom found village")
    c.hud(False)
    # (entry, wide, deep, tall, from where, what can't be missing in it)
    row = (("schoolhouse", 9, 11, 12, -32, {"bell": 1, "lectern": 1, "bookshelf": 2}),
           ("archery_range", 9, 15, 8, -20, {"target": 3, "fletching_table": 1}),
           ("town_library", 11, 11, 13, -8, {"bookshelf": 16, "lectern": 2}),
           ("mage_tower", 9, 9, 19, 6, {"enchanting_table": 1, "ladder": 8, "brewing_stand": 1}),
           ("ranch", 15, 13, 11, 18, {"hay_block": 4, "barrel": 2, "#fence_gates": 3}))
    for entry, wide, deep, tall, a, parts in row:
        name = entry.replace("_", " ")
        tp(c, x + a + .5, y + 1, z + 3.5)
        said = c.op(f"kingdom project preview {entry} 1")
        tp(c, x + a + wide // 2 + .5, y + 2.5, z - 3.5, 0, -8)
        box = (x + a, y, z + 6), (x + a + wide - 1, y + tall + 1, z + 6 + deep - 1)
        got = {p: count(c, ("#minecraft:" + p[1:]) if p[0] == "#" else "minecraft:" + p, *box) for p in parts}
        c.check(f"the {name} has what belongs in it", "set down" in said and all(got[p] >= n for p, n in parts.items()), f"{got} | {said}")
        c.film(f"the {name} from the street: whole walls, a roof (a pavilion at the range, fences at the ranch), a way in, nothing floating or cut off", 3)
    c.op("kill @e[type=minecraft:item,distance=..48]")


# ---- a realm with its castle: it is raised where the land will have it, so it is asked where that is
def founded(c, kind):
    """Founds a kingdom with such a castle; its name, and the seat of its ruler."""
    said = c.op("kingdom found " + kind)
    name = (re.search(r"Founded ([^\n\[\]]+)", said) or ["", ""])[1].strip()
    spot = name and re.search(re.escape(name) + r" \([^()]*\) at (-?\d+), (-?\d+), (-?\d+)", c.op("kingdom list"))
    return name, [int(v) for v in spot.groups()] if spot else None


def many_near(c, who, spot, reach):
    out = c.op(f"execute positioned {spot[0]} {spot[1]} {spot[2]} if entity @e[distance=..{reach},{who}]")
    found = re.search(r"[Cc]ount: (\d+)", out)
    return int(found[1]) if found else 0


@scene("king-on-his-throne", prs=[3959],
       needs="A castle's ruler holds court in the morning, sat on a throne in a throne room, and not standing in a kitchen or a bedroom")
def king(c):
    c.stage()
    x, y, z = c.centre
    c.op("gamerule advance_time false")
    c.op("time set 500")
    try:
        name, seat = founded(c, "castle")
        if not c.check("a kingdom is founded, and says where its seat is", name and seat, f"{name}: {seat}"):
            return
        a, b, d = seat or c.centre
        tp(c, a + .5, b, d + .5, 0, 0)
        c.op("time set 1100")
        cushion = "@e[tag=jaymoskingdoms_ground_seat,sort=nearest,limit=1]"
        # (the keep is built down on the land, and the list only tells where the town's bell is)
        throne = lambda: re.search(r"\[(-?[\d.]+)d?, (-?[\d.]+)d?, (-?[\d.]+)d?\]", c.op(f"execute positioned {a} {b} {d} run data get entity {cushion} Pos"))
        found = c.until(throne, 45, 1)
        if not c.check("somebody of theirs sits somewhere", found):
            return
        a, b, d = (math.floor(float(v)) for v in found.groups())
        tp(c, a + .5, b + 2, d + .5, 0, 0)

        def sits():
            # (whoever sits nearest the throne, and how he is turned)
            out = c.op(f"execute positioned {a} {b} {d} as @e[tag=jaymoskingdoms_ground_seat,distance=..6,sort=nearest,limit=1] on passengers run data get entity @s Rotation")
            return re.search(r"\[(-?[\d.]+)f", out)
        if not c.check("in the morning the ruler sits on his throne", c.until(sits, 45, 1), c.op(f"execute positioned {a} {b} {d} run data get entity {cushion} Pos")):
            return
        turned = float((sits() or ["", 0])[1])
        ox, oz = -math.sin(math.radians(turned)), math.cos(math.radians(turned))
        tp(c, a + .5 + ox * 4.5, b, d + .5 + oz * 4.5, turned + 180, 0)
        c.look_at((a + .5, b + 1.2, d + .5))
        c.hud(False)
        c.film("a king or queen sits on a throne with the court's banner by it, facing down the room. Broken: nobody there, or he sits in the floor, in a wall or turned away", 4)
        c.film("the room he sits in: a hall with a carpet or a dais, no ovens, beds, or stacked barrels round him", 6,
               lambda c: pan(c, (turned + 180, turned + 260, turned + 360, turned + 460), 5))
        c.hud(True)
        low, high = (a - 5, b, d - 5), (a + 5, b + 3, d + 5)
        stoves = sum(count(c, "minecraft:" + n, low, high) for n in ("furnace", "smoker", "blast_furnace"))
        beds = count(c, "#minecraft:beds", low, high)
        c.check("no kitchen and no bedroom round the throne", not stoves and not beds, f"{stoves} stoves, {beds} beds within five blocks")
        c.op("time set 9000")
        c.check("his hours over, he gets up", c.until(lambda: not sits(), 30, 1))
    finally:
        c.op("gamerule advance_time true")


@scene("solmeri-come-to-conquer", prs=[4063],
       needs="A Solmeri steam airship comes over a castle and hangs there with six aboard, and they come down and fight for the throne")
def conquer(c):
    c.stage()
    name, seat = founded(c, "keep")
    if not c.check("a kingdom is founded, and says where its seat is", name and seat, f"{name}: {seat}"):
        return
    name, (a, b, d) = name or "nobody", seat or c.centre
    ship, six = "type=jaymoskingdoms:ship", "tag=jaymospowers_solmeri_campaign"
    perch(c, a - 46, b + 30, d, -90, 0)
    try:
        said = c.op(f"solmeri ship {name}")
        if not c.check("they set out for it", f"Over {name} now" in said, said):
            return
        at = lambda: sorted(where(c, ship), key=lambda p: gap(p, (a, b, d)))[:1]

        def over():
            if at():
                c.look_at(at()[0])
            return at() and gap(at()[0], (a, b, d)) < 20 and many_near(c, six, (a, b, d), 90) >= 6
        c.hud(False)
        c.film("beside a small castle, looking over its roofs: a big steam airship with a copper boiler, smoking funnels and screws at her sides comes in and hangs over it, ladders down", 10, lambda c: (c.until(over, 26, .5), time.sleep(2)))
        c.hud(True)
        c.until(over, 40, .5)
        if not c.check("her ship hangs over the castle", at() and gap(at()[0], (a, b, d)) < 20, at()):
            return
        aboard = many_near(c, six, (a, b, d), 90)
        c.check("all six are aboard", aboard == 6, aboard)
        high = lambda: [p[1] for p in where(c, six)]
        was = high()
        said = c.op("solmeri hurry")

        def down(c):
            c.until(lambda: sum(h < b + 12 for h in high()) >= 3, 26, .5)
            c.look_at((a + .5, b + 2, d + .5)); time.sleep(4)
        c.film("their hour come, a bell tolls and people in the Solmeri's dress come down out of the ship to the castle, and its guards go for them", 10, down)
        c.check("the fight for it begins", f"Down in {name}" in said + c.op("solmeri status"), said)
        c.check("they come down to the castle", sum(h < b + 12 for h in high()) >= 3, f"{was} then {high()} (the throne is at {b})")
    finally:
        c.op(f"solmeri free {name}")
        c.op(f"kill @e[{six}]")
        c.op(f"kill @e[{ship},distance=..160]")


@scene("orcs-speak-their-own", prs=[3246], needs="An orc spoken to by someone without the orc tongue says in his own way that he doesn't follow, and talks once the tongue is known")
@in_survival
def orc_tongue(c):
    c.stage()
    x, y, z = c.centre
    c.op("effect give @s minecraft:resistance 300 3 true")
    c.op("kingdom language set @s orcish 0")
    # (summoned with data of its own a villager is given no sex, and there is no skin to draw its body in)
    c.op(f'summon mca:male_villager {x} {y + 1} {z + 3} {{Gender:1,Tags:["crew_orc"],"fabric:attachments":{{"jaymoskingdoms:heritage":"orc"}}}}')
    who = "tag=crew_orc"
    if not c.check("an orc is there", c.until(lambda: where(c, who), 10)):
        return
    c.op(f"attribute @e[{who},limit=1] minecraft:movement_speed base set 0")
    c.op("gamemode survival @s")

    def look():
        a, _, d = (where(c, who) or [[x + .5, y + 1, z + 3.5]])[0]
        c.look_at((a, y + 2.5, d))
    lost = lambda: "language.jaymoskingdoms.foreign" in held(GAME, "instance.gui.hud.overlayMessageString") or "not_understood.orc" in held(BUBBLES, "LAST_HEARD")

    def talk(until, seconds):
        """Right clicks him and tries one thing after another from his list."""
        tried = set()

        def go():
            if until():
                return True
            now = rows()
            if "InteractScreen" not in showing():
                look(); time.sleep(.3); c.use(); time.sleep(.8)
            elif not now:
                crew.call("mouse", button="left", x=4, y=4)
            else:
                want = next((r for r in now if r not in tried), None)
                if want:
                    tried.add(want); c.key(str(now.index(want) + 1))
                else:
                    tried.clear(); c.key("backspace")
            return until()
        return bool(c.until(go, seconds, .7)), tried
    try:
        seen = {}
        time.sleep(2)
        c.film("an orc, green and tusked, in front of the player. Whatever is asked of him, he snorts, shakes his head and says in a few plain words he doesn't follow; "
               "a grey line over the hotbar says which tongue he speaks", 8, lambda c: (seen.update(lost=talk(lost, 30)), time.sleep(3)))
        c.check("he says he doesn't understand, in an orc's way", seen["lost"][0], f"{held(BUBBLES, 'LAST_HEARD')[-200:]} | picked {seen['lost'][1]}")
        c.close()
        c.op("kingdom language set @s orcish 200")
        before = held(BUBBLES, "LAST_HEARD")
        said = lambda: held(BUBBLES, "LAST_HEARD") != before and "not_understood" not in held(BUBBLES, "LAST_HEARD")
        c.film("the same orc, once the player has his tongue: he answers in words", 6, lambda c: (seen.update(known=talk(said, 25)), time.sleep(2)))
        c.check("with the tongue learned he answers", seen["known"][0], f"{held(BUBBLES, 'LAST_HEARD')[-200:]} | picked {seen['known'][1]}")
    finally:
        c.close()
        c.op("kingdom language set @s orcish 0")
        c.op(f"kill @e[{who}]")


@scene("statues-and-new-arms", prs=[3914, 3911],
       needs="The five statues stand in three grades of stone and face whoever sets them down, and the twelve new devices can be had at the loom")
def statues(c):
    c.stage()
    x, y, z = c.centre
    kinds = ("saint_statue", "knight_statue", "lion_statue", "stone_urn", "ruler_bust")
    for row, grade in enumerate((0, 1, 2)):
        for i, kind in enumerate(kinds):
            c.op(f"setblock {x - 4 + 2 * i} {y + 1 + row} {z + 4 + 2 * row} jaymoskingdoms:{kind}[facing=north,grade={grade}]")
            if row:
                c.op(f"fill {x - 4 + 2 * i} {y + 1} {z + 4 + 2 * row} {x - 4 + 2 * i} {y + row} {z + 4 + 2 * row} minecraft:polished_deepslate")
    stand = sum(count(c, "jaymoskingdoms:" + k, (x - 4, y + 1, z + 4), (x + 4, y + 3, z + 8)) for k in kinds)
    c.check("all fifteen stand", stand == 15, stand)
    tp(c, x + .5, y + 2, z + .5, 0, 0)
    c.hud(False)
    c.film("three rows of a saint, a knight, a lion, an urn and a bust, facing the player: rough grey stone in front, smooth stone behind, white behind that. "
           "Broken: purple and black, a plain cube, or a missing piece", 6, lambda c: pan(c, (-18, 0, 18), 4))
    c.hud(True)
    # ---- one set down by hand
    c.op(f"fill {x - 5} {y + 1} {z + 3} {x + 5} {y + 6} {z + 9} minecraft:air")
    c.op("item replace entity @s hotbar.0 with jaymoskingdoms:lion_statue")
    c.key("1")
    tp(c, x + .5, y + 1, z + .5, 0, 0)
    c.look_at((x + .5, y + 1, z + 3.5)); time.sleep(.3)
    c.use()
    faces = lambda: yes(c, f"block {x} {y + 1} {z + 3} jaymoskingdoms:lion_statue[facing=north]")
    c.check("set down by hand, the lion faces the player", c.until(faces, 4))

    # ---- the new devices, at the loom: a pattern item gives three each
    c.op(f"fill {x - 5} {y + 1} {z + 2} {x + 5} {y + 6} {z + 9} minecraft:air")
    c.op(f"setblock {x} {y + 1} {z + 2} minecraft:loom[facing=north]")
    groups = (("court", "crown key chequer"), ("field", "lion boar oak"), ("town", "tower bridge ship"), ("pilgrim", "sun star shell"))
    offered = lambda: held(GAME, "instance.gui.screen.menu.selectablePatterns")
    for group, devices in groups:
        c.op("clear @s")
        for n, item in enumerate(("minecraft:white_banner", "minecraft:black_dye", f"jaymoskingdoms:{group}_banner_pattern")):
            c.op(f"item replace entity @s hotbar.{n} with {item}")
        c.key("9")
        try:
            c.look_at((x + .5, y + 1.6, z + 2)); time.sleep(.3)
            c.use()
            if not c.check(f"the loom opens for the {group} pattern", c.until(lambda: "LoomScreen" in showing(), 5), showing()):
                continue

            def lays(c):
                # (shift clicks put the banner, the dye and the pattern item where they go)
                slots = [m for m in (re.match(r"\d+ @(-?\d+),(-?\d+) (.*)", s) for s in crew.call("screen").get("slots", [])) if m]
                c.hold("key.keyboard.left.shift")
                try:
                    for want in ("white_banner", "black_dye", "_banner_pattern"):
                        for spot in [m for m in slots if want in m[3]][:1]:
                            crew.call("mouse", button="left", x=int(spot[1]), y=int(spot[2])); time.sleep(.4)
                finally:
                    c.let_go("key.keyboard.left.shift")
                time.sleep(1.5)
            c.film(f"the loom with a white banner, black dye and the {group} pattern: three devices to pick from ({devices.replace(' ', ', ')}), each a clear old coat of arms. "
                   "Broken: an empty list, or a purple and black square", 3, lays)
            c.check(f"the {group} pattern gives the loom its three", all("jaymoskingdoms:" + n in offered() for n in devices.split()), offered()[:300])
        finally:
            c.close(); time.sleep(.5)


@scene("taken-to-their-camp", prs=[3681, 3683, 2708],
       needs="Left for dead by a camp's people you wake in chains in their camp, your things gone; at night they go to bed and the chain can be slipped")
@in_survival
def taken(c):
    c.stage(size=32)
    x, y, z = c.centre
    alone(c)
    c.op("kingdom camp found barbarian")
    if not c.check("the camp has its people", c.until(lambda: campers(c), 10)):
        return
    c.op("wounds heal @s")
    c.op("clear @s")
    c.op("crewforget jaymospowers:mortality_woken jaymospowers:mortality_final_next jaymoskingdoms:story_shackle")
    c.op("item replace entity @s hotbar.0 with minecraft:iron_sword")
    c.op("item replace entity @s hotbar.1 with minecraft:cooked_beef 8")
    tp(c, x + .5, y + 1, z + 29.5, 180, 0)
    chained = lambda: '{' in c.op('data get entity @s "fabric:attachments"."jaymoskingdoms:story_shackle"').partition("data:")[2]
    peeked = lambda: c.op("crewpeek com.jaymoskingdoms.CampNights STILL").count("Still[")
    try:
        c.op("gamemode survival @s")

        def falls(c):
            time.sleep(1)
            # (one blow puts him on the ground, the next would be the end of him)
            for _ in range(3):
                c.op("damage @s 60 minecraft:mob_attack by @e[tag=crew_folk,sort=nearest,limit=1]")
                if c.until(chained, 6, .4):
                    break
            time.sleep(6)
        c.film("struck down by one of a barbarian camp: the screen goes black with a line on it, and the eyes open again in the camp, a collar and a chain on him, tied to a stake", 12, falls)
        if not c.check("he wakes in the camp's chains", chained(), c.op('data get entity @s "fabric:attachments"."jaymoskingdoms:story_shackle"')[:200]):
            return
        at = c.state()["pos"]
        c.check("it is their camp he wakes in", gap(at, (x, y, z)) < 48, at)
        c.check("his sword is taken", not yes(c, "items entity @s container.* minecraft:iron_sword"))
        c.op(f"time set {DARK + 15000}")
        c.op("effect give @s minecraft:night_vision 120 0 true")
        c.check("late in the evening most of them go to bed", c.until(lambda: peeked() >= 3, 45, 1), f"{peeked()} lie asleep")
        c.view("behind")
        c.film("night in the camp from beside the stake: people lie asleep on their sides in the tents or at the edge, one or two walk about on watch. "
               "Broken: everyone stands about, or they sleep upright or in the air", 7, lambda c: pan(c, (0, 90, 180, 270), 8))
        c.view("first")
        free = []

        def slips(c):
            c.hold("key.sneak")
            try:
                free.append(c.until(lambda: not chained(), 29, .4))
            finally:
                c.let_go("key.sneak")
            time.sleep(2)
        c.film("crouched and quite still, he works at the shackle; a count over the hotbar climbs while nobody is looking, and the chain falls off", 6, slips)
        c.check("the shackle is slipped in the dark", free[0], held(GAME, "instance.gui.hud.overlayMessageString"))
        c.check("the camp sleeps on, it does not jump up at once", peeked() >= 2, f"{peeked()} still asleep")
    finally:
        c.let_go("key.sneak")
        c.view("first")
        c.op("crewforget jaymoskingdoms:story_shackle")
        c.op("gamemode creative @s")
        c.op("wounds heal @s")
        c.op("effect clear @s")
        c.op("clear @s")
        c.op("kill @e[tag=crew_folk]")
        c.op("time set noon")


@scene("step-into-the-ring", prs=[2970],
       needs="A kingdom's tournament lays a fenced ring with a judge's table and a crowd; step in and your name is written down, the bracket is read, and the two bow before the bell")
@in_survival
def ring(c):
    c.stage(size=39)
    x, y, z = c.centre
    alone(c)
    # (a ring is only ever laid on plain ground, never on a made floor)
    c.op(f"fill {x - 39} {y} {z - 39} {x + 39} {y} {z + 39} {LAND}")
    for i in range(8):
        c.op(f"summon minecraft:villager {x - 6 + 2 * i} {y + 1} {z + 6} {{Tags:[crew_folk]}}")
    now = lambda what: c.op("crewpeek com.jaymospowers.power.zfighter.ZFighterTournaments current" + what)
    words = lambda: held(GAME, "instance.gui.hud.overlayMessageString")
    board = lambda: "ZFighterBracketScreen" in showing()
    try:
        # (the command rolls the kind: nobody in the ring when sign-up shuts calls it off, and it is rolled again till it is a plain bracket)
        for _ in range(10):
            c.op("powerdebug zfighter tournament")
            if "false" in now(".royale") and "0" in now(".theme"):
                break
            c.op("powerdebug zfighter tournament start")
            c.until(lambda: "null" in now(""), 3, .3)
        at = re.findall(r"[xz]=(-?\d+)", now(".center"))
        if not c.check("a tournament opens and its ring is laid", len(at) == 2, now("")):
            return
        rx, rz = map(int, at or (x + 18, z))
        c.check("the ring has a floor of stone", yes(c, f"block {rx} {y} {rz} minecraft:smooth_stone") or yes(c, f"block {rx} {y} {rz} minecraft:stone_bricks"))
        c.check("an oak fence round it, with the way in left open", yes(c, f"block {rx + 6} {y + 1} {rz + 7} minecraft:oak_fence") and not yes(c, f"block {rx + 9} {y + 1} {rz} minecraft:oak_fence"))
        c.check("the judge's table and the winners' post stand beside it",
                yes(c, f"block {rx + 11} {y + 1} {rz + 3} minecraft:lectern") and yes(c, f"block {rx + 11} {y + 1} {rz - 3} minecraft:oak_sign"))
        c.check("one of the town is the judge", c.until(lambda: many(c, "tag=jaymospowers_ring_judge"), 4))
        crowd = many(c, "tag=jaymospowers_ring_crowd")
        c.check("the others are its crowd", crowd >= 5, f"{crowd} in the crowd")
        perch(c, rx, y + 12, rz - 17, 0, 35)
        c.film("a round stone floor with an oak fence and four ways in, a lectern and a sign at its left, and the town's people walk up to stand round the fence and look in", 9)
        c.op("gamemode survival @s")
        tp(c, rx + .5, y + 1, rz + .5, -90, 0)
        c.film("the moment he steps in: the tournament's board opens, with the kingdom's name, a clock for sign-up and his own name on the list", 4, lambda c: c.until(board, 3))
        c.check("his name is taken down and the board opens", board(), showing())
        c.close()
        c.op("powerdebug zfighter tournament start")
        # (out of the ring till his own bout: the first may be between two others)
        tp(c, rx + .5, y + 1, rz - 14.5, 0, 0)

        def read(c):
            c.look_at((rx + 12.5, y + 3, rz + 3.5))
            c.until(board, 16)
            time.sleep(3)
        c.film("the judge behind the table reads the bouts out, one line for each over his head, and then the board comes up again with four names in pairs", 10, read)
        c.check("the drawn bracket is shown", board(), showing())
        c.close()
        rogues = lambda: c.near("jaymospowers:rogue_fighter", 24)
        called = lambda: gap(c.state()["pos"], (rx, y, rz)) < 8

        def my_turn():
            if not called() and len(rogues()) == 2:    # (two others are up first: one is sent home, so that bout is over)
                c.op("kill @e[type=jaymospowers:rogue_fighter,limit=1]")
            return called()
        if not c.check("he is called into the ring", c.until(my_turn, 30, .4), words()):
            return
        bowed = []

        def bow(c):
            for _ in range(4):
                foe = c.until(rogues, 1, .2)
                if not foe:
                    return
                c.look_at((foe[0]["pos"][0], foe[0]["pos"][1] + 1.6, foe[0]["pos"][2]))
                c.key("key.sneak", 200)
                if c.until(lambda: "bowed" in words() or "You bow" in words(), .8, .2):
                    bowed.append(1)
                    break
            time.sleep(3)
        c.film("the champion walks to the middle, has a few words over his head and bows; he bows back with a tap of sneak. Broken: the fight starts at once, or nobody bows", 6, bow)
        c.check("his bow is seen", bowed, words())
        c.check("a champion stands against him in the ring", any(gap(r["pos"], (rx, y, rz)) < 9 for r in rogues()), rogues())
    finally:
        c.close()
        # (a looker-on has no more bouts: the rest is over as soon as its fighters are, and calls him into no ring later)
        c.op("gamemode spectator @s")
        c.until(lambda: c.op("kill @e[type=jaymospowers:rogue_fighter]") and "null" in now(""), 30, 1)
        c.op("gamemode creative @s")
        c.op("kill @e[tag=crew_folk]")
        c.op(f"fill {x - 39} {y + 1} {z - 39} {x + 39} {y + 2} {z + 39} minecraft:air")


@scene("morning-star", prs=[3574],
       needs="The Morning Star: right click knocks a foe flat, banging it on a shield drives weaker monsters off, and two seconds of guard make the next blow far harder")
@in_survival
def star(c):
    c.stage()
    x, y, z = c.centre
    c.op("clear @s")
    c.op("effect give @s minecraft:resistance 90 3 true")
    foe = "@e[tag=crew_star,limit=1]"
    c.op(f"summon minecraft:husk {x} {y + 1} {z + 2.6} {{Tags:[crew_foe,crew_star],PersistenceRequired:1b,Silent:1b}}")
    c.op(f"attribute {foe} minecraft:max_health base set 200")
    c.op(f"data merge entity {foe} {{Health:200f}}")
    c.op("item replace entity @s weapon.mainhand with jaymospowers:morning_star")
    c.op("gamemode survival @s")
    pace = lambda: float((re.findall(r"is (-?[\d.]+)", c.op(f"attribute {foe} minecraft:movement_speed get")) or ["9"])[-1])
    near = lambda: c.until(lambda: c.near("minecraft:husk", 12), 2, .2)
    aim = lambda: [c.look_at(h) for h in (near() or [])[:1]]
    lowest, health = [pace()], lambda: (near() or [{"hp": 0}])[0]["hp"] or 0
    # (a right click that was taken wears the star: one that wasn't is made again, as anyone would)
    wear = lambda slot: int((re.findall(r"data: (\d+)", c.op(f'data get entity @s {slot}.components."minecraft:damage"')) or ["0"])[-1])

    def click(slot):
        for go in range(1, 4):
            worn = wear(slot)
            c.use()
            if c.until(lambda: wear(slot) > worn, 1.5, .1):
                c.note(f"the star took right click {go}")
                return
        c.note("the star took no right click of three")
    try:
        was, before = lowest[0], health()

        def flat(c):
            c.until(lambda: (near() or [{"dist": 9}])[0]["dist"] < 3, 5, .2)
            aim(); click("SelectedItem")
            c.until(lambda: lowest.append(pace()) or lowest[-1] < was * .5, 2, .15)
            time.sleep(2)
        c.view("behind")
        c.film("a spiked ball on a short chain in his hand: with a right click it comes down on the husk, which goes over on its back and lies there a moment. Broken: the husk only flinches", 6, flat)
        c.view("first")
        c.check("the knock-down puts it on the ground", min(lowest) < was * .5, f"its pace {was} fell to {min(lowest)}")
        c.check("and hurts it", health() < before, f"{before} to {health()}")
        # (the same one, standing quite still now, for two kinds of blow)
        c.op(f"data merge entity {foe} {{NoAI:1b}}")
        c.op(f"tp {foe} {x} {y + 1} {z + 2.2} 180 0")
        c.op("item replace entity @s weapon.offhand with minecraft:shield")
        tp(c, x + .5, y + 1, z + .5, 0, 0)
        lost = {False: 0, True: 0}

        # (F is the guard in combat mode only: out of it the key swaps the two hands)
        fighting = lambda: held("com.jaymospowers.client.fight.FightModeClient", "engaged") == "true"
        for _ in range(6):
            if fighting():
                break
            c.key("key.jaymospowers.toolbelt"); c.until(fighting, 4)
        c.op("item replace entity @s weapon.mainhand with jaymospowers:morning_star")
        c.op("item replace entity @s weapon.offhand with minecraft:shield")
        c.check("combat mode is on", fighting())

        def blows(c):
            for built in (False, True):
                time.sleep(2)
                if built:
                    c.hold("key.jaymospowers.guard")
                    try:
                        time.sleep(2.6)
                    finally:
                        c.let_go("key.jaymospowers.guard")
                aim(); hp0 = health()
                c.attack()
                c.until(lambda: health() < hp0, 2, .1)
                time.sleep(.3)
                lost[built] = hp0 - health()
        c.film("one plain swing of the ball at a husk that stands still; then the shield is held up two seconds (the chain rattles) and the next swing is much the harder", 10, blows)
        c.check("a built-up blow is far harder than a plain one", lost[False] > 0 and lost[True] >= 1.9 * lost[False], f"plain {lost[False]:.1f}, built up {lost[True]:.1f}")
        c.op("kill @e[tag=crew_foe]")
        c.op("item replace entity @s weapon.mainhand with minecraft:shield")
        c.op("item replace entity @s weapon.offhand with jaymospowers:morning_star")
        for i in (-3, 0, 3):
            c.op(f"summon minecraft:husk {x + i} {y + 1} {z + 9} {{Tags:[crew_foe],PersistenceRequired:1b}}")
        far = lambda: [h["dist"] for h in c.near("minecraft:husk", 40)]
        gone = []

        def bang(c):
            c.key("key.forward", 200)
            c.until(lambda: far() and max(far()) < 6, 8, .2)
            gone.append(far()); click("equipment.offhand")
            time.sleep(2.2)
            gone.append(far())
        c.film("three husks come at him; he bangs the ball on his shield with a right click and all three turn and run. Broken: they come on as if nothing was heard", 11, bang)
        c.check("the noise drives them off", len(gone) == 2 and len(gone[1]) == 3 and gone[0] and min(gone[1]) > max(gone[0]) + 1, gone)
    finally:
        c.let_go("key.jaymospowers.guard")
        c.view("first")
        c.op("kill @e[tag=crew_foe]")
        c.op("gamemode creative @s")
        c.op("effect clear @s")
        c.op("clear @s")


@scene("knife-from-the-crowd", prs=[3652],
       needs="An assassin sent for you comes as a plain stranger, stabs with a word in your ear, and the people who saw it scream and run; dead, he leaves his purse and a sealed contract")
@in_survival
def knife(c):
    # (somebody has to have sent him: in a land with no realm at all nobody comes)
    if not re.search(r"\) at -?\d+", c.op("kingdom list")):
        c.stage(); founded(c, "tower")
    c.stage(size=34)
    x, y, z = c.centre
    alone(c)
    c.op("clear @s")
    c.op("wounds heal @s")
    for i in (-4, -1, 2, 5):
        c.op(f"summon minecraft:villager {x + i} {y + 1} {z + 7} {{Tags:[crew_folk]}}")
    c.op("effect give @s minecraft:resistance 120 1 true")
    c.op("gamemode survival @s")
    c.key("key.forward", 200)
    words, sick = [], []
    stranger = lambda: [v for v in c.near("villager", 48) if v["name"] in ("Stranger", "Assassin")]
    off = lambda: [gap(p, (x, y, z)) for p in where(c, "tag=crew_folk")]
    try:
        c.op("kingdom assassin")
        if not c.check("a stranger comes walking, dressed like anyone", c.until(stranger, 20, .4), c.near("villager", 48)[:4]):
            return
        c.op("tag @e[name=Stranger,distance=..48] add crew_blade")
        before, folk = hp(c), off()

        def comes(c):
            def struck():
                s = stranger()
                if s:
                    c.look_at(s[0])
                words.append(held(BUBBLES, "LAST_HEARD"))              # (his next words take the place of these)
                return hp(c) < before - .5
            c.until(struck, 24, .3)
            # (it works for eight seconds only)
            sick.append(c.op("data get entity @s active_effects"))
            for _ in range(8):
                words.append(held(BUBBLES, "LAST_HEARD")); time.sleep(.3)
        c.hud(True)
        c.film("a stranger with empty hands walks up through the people; at arm's length he is all at once in black leathers with a blade out, a word over his head, and stabs. "
               "The people behind scream and run. Broken: he only stands there, or it is all lines in the chat", 27, comes)
        c.note("about him: " + str([(v["kind"].split(":")[-1], v["name"], v["dist"]) for v in c.near("", 24)][:14]))
        c.check("the knife goes in", hp(c) < before - .5, f"health {before} to {hp(c)}")
        c.check("the blade is poisoned", "poison" in "".join(sick), sick)
        c.check("his cloak is off", any(v["name"] == "Assassin" for v in stranger()), [v["name"] for v in stranger()])
        c.check("he says a word to his mark", any(w in " ".join(words) for w in ("assassin.jaymoskingdoms.hiss", "Nothing personal", "Someone wants you dead", "good coin")), words[-1][:300] if words else "")
        ran = off()
        c.check("those who saw it run from it", ran and folk and max(ran) > max(folk) + 3, f"{[round(v) for v in folk]} to {[round(v) for v in ran]} blocks away")
        contract = lambda: many(c, 'type=minecraft:item,nbt={Item:{id:"minecraft:paper"}}')

        def dies(c):
            def blow():
                s = stranger()
                if s:
                    c.look_at(s[0])
                c.op("damage @e[tag=crew_blade,limit=1] 60 minecraft:player_attack by @s")
                return contract()
            c.until(blow, 8, .5)
            time.sleep(2)
        c.film("struck down, he gasps his last over his head, and a paper with a red name and some coins lie where he fell", 8, dies)
        c.check("the sealed contract lies by him", contract(), where(c, "type=minecraft:item"))
    finally:
        c.op("kill @e[tag=crew_blade]")
        c.op("kill @e[tag=crew_folk]")
        c.op("kill @e[type=minecraft:item,distance=..60]")
        c.op("effect clear @s")
        c.op("wounds heal @s")
        c.op("gamemode creative @s")


@scene("helmet-on-the-ground", prs=[4662],
       needs="A helmet and a hat knocked off lie on the ground before the player, and the game goes on")
def helmet_lies(c):
    c.stage()
    x, y, z = c.centre
    hats = "type=jaymospowers:loose_hat"
    for i, what in enumerate(("minecraft:iron_helmet", "minecraft:golden_helmet", "minecraft:turtle_helmet")):
        c.op(f'summon jaymospowers:loose_hat {x + i * 1.5 - 1} {y + 1.5} {z + 3.5} {{Hat:{{id:"{what}",count:1}}}}')
    if not c.check("three helmets lie there", c.until(lambda: many(c, hats) == 3, 5), many(c, hats)):
        return
    c.look_at((x + .5, y + 1.1, z + 3.5))
    c.film("three helmets, one of iron, one of gold, one of turtle shell, lie on the ground. Broken: the game closes", 5)
    c.check("the game goes on", c.state().get("pos"))

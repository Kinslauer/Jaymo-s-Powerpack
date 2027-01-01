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
            c.op("execute at @s rotated ~ 0 run tp @e[tag=crew_asked,limit=1] ^ ^ ^2.2 facing entity @s")
            time.sleep(.7)
            return lambda: c.look_at(next(m for m in c.near(kind, 12) if m["id"] == n["id"]))
        c.look(0, 0)
        # (they come out in the order of their work, the trader second)
        for n in (folk()[1:] + folk()[:1])[:4]:
            look = brought(n)
            if open_box(c, look) and key + "opt.buy" in answers():
                break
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
        got = c.until(lambda: c.op("tinkerer lab") is not None and gap(c.state()["pos"], spot) > 100, 90, 4)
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

        def through(c):
            time.sleep(1)
            c.hold("key.forward")
            try:
                c.until(lambda: c.state().get("world") == there, 20)
            finally:
                c.let_go("key.forward")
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

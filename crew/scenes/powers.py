"""Powers: the great ultimates, a web slinger's fists and shots, the symbiote's body, and learning an ability."""
import math
import re
import time

import crew
from scene import *

C, V, X, SNEAK = "key.jaymospowers.ultimate", "key.jaymospowers.ability_3", "key.jaymospowers.web_symbiote", "key.sneak"
FRONT = "key.jaymospowers.front_camera"     # (F5 never comes to the front view in this pack: it has its own key)
LAND = " (a kingdom's own land is never dug)"


# ---- what the scenes share
def gift(c, power, *more):
    """This power new, and nothing left over from the scene before."""
    c.op("powerdebug web symbiote reject")
    c.op("tag @s remove jaymoskingdoms_heritage_divine")
    # (a Sylvan, which the player may have been born as, keeps a bare-handed left hold for the wood path: a nanite's long punch waits behind it)
    c.op("kingdom heritage set @s earthling")
    c.op("power clear @s")
    if power:
        c.op(f"power set @s {power}")
    for m in more:
        c.op(f"power {m} @s")


def foe(c, x, z, hp=500, y=0, name="foe", speed=0, still=0):
    c.op(f'summon minecraft:husk ~{x} ~{y} ~{z} {{PersistenceRequired:1b,CustomName:"{name}",Rotation:[180f,0f],Health:{hp}f,attributes:['
         f'{{id:"minecraft:max_health",base:{hp}.0d}},{{id:"minecraft:movement_speed",base:{speed}d}},{{id:"minecraft:knockback_resistance",base:{still}.0d}}]}}')


def foes(c, *spots, **how):
    """Husks that stand where they're put, strong enough to live through it: {id: health}."""
    # (the last scene's may still stand on the next floor)
    c.op("kill @e[type=minecraft:husk]")
    c.until(lambda: "near" in c.state() and not c.near("husk", 90), 8)
    for x, z in spots:
        foe(c, x, z, **how)
    there = c.until(lambda: len(c.near("husk", 90)) == len(spots) and c.near("husk", 90), 15)
    c.check(f"{len(spots)} husks stand ready", there, c.near("husk", 90))
    return {m["id"]: m["hp"] for m in there or []}


def watch(c, seconds, *then):
    """Looks on, doing each (after seconds, what) in its turn: {id: (least health, highest y)} of the husks."""
    seen, t, then = {}, time.time(), list(then)
    while time.time() - t < seconds:
        if then and time.time() - t > then[0][0]:
            then.pop(0)[1]()
        for m in c.near("husk", 90):
            hp, y = seen.get(m["id"], (1e9, -1e9))
            seen[m["id"]] = (min(hp, m["hp"] if m["hp"] is not None else hp), max(y, m["pos"][1]))
        time.sleep(.2)
    return seen


def both(a, b):
    """Two watches as one."""
    return {i: (min(a.get(i, b.get(i))[0], b.get(i, a.get(i))[0]), max(a.get(i, b.get(i))[1], b.get(i, a.get(i))[1])) for i in {*a, *b}}


def lost(start, seen):
    return [round(hp - seen.get(i, (hp, 0))[0]) for i, hp in start.items()]


def see(c, which, aim):
    """Aims, then looks on: "first", "behind" or "front". aim: a place (x, y, z), or (yaw, pitch).
    From behind, the camera keeps the turn it had as the view was taken and a look no longer moves it, so the aim always comes first, from
    the player's own eyes."""
    names = {"first": "FIRST_PERSON", "behind": "THIRD_PERSON_BACK", "front": "THIRD_PERSON_FRONT"}

    def go(want):
        for _ in range(8):       # (an ultimate's own film holds the camera for a while)
            now = crew.call("camera").get("camera")
            if now == want:
                return True
            c.key(FRONT if names["front"] in (now, want) else "key.togglePerspective"); time.sleep(.4)
        c.note(f"the camera never came to {which}: it is at {crew.call('camera').get('camera')}")
        return False
    if go(names["first"]):
        c.look(*aim) if len(aim) == 2 else c.look_at(aim)
        time.sleep(.2)
    return go(names[which])


def loose(c, wait=3):
    """Sneak and C held till the bar is full, then let go; waits out the film the first one ever has. What the game said goes in the notes."""
    c.hold(SNEAK); time.sleep(.8)
    c.hold(C); time.sleep(5)
    c.let_go(C); time.sleep(.4)
    said = c.state().get("words")
    c.let_go(SNEAK)
    if said:
        c.note(f"as C was let go the game said: {said}")
    time.sleep(wait)


def press_c(c, ms=300):
    return lambda: c.key(C, ms)


def true(c, test):
    return "passed" in c.op("execute if " + test).lower()


def block(c, x, y, z, what):
    return true(c, f"block {x} {y} {z} {what}")


def fill(c, x1, y1, z1, x2, y2, z2, what):
    c.op(f"fill {x1} {y1} {z1} {x2} {y2} {z2} {what}")


def strap_on(c):
    """A full pair of web shooters, worn."""
    c.op("gamemode survival @s")
    c.op("item replace entity @s weapon.mainhand with jaymospowers:web_shooter[jaymospowers:web_shooter_load={main:64,off:64}]")
    c.until(lambda: "web_shooter" in c.state()["hand"], 8)
    c.look(0, -30); time.sleep(.5)
    c.use(250)
    c.until(lambda: "web_shooter" not in c.state()["hand"], 6)
    c.op("item replace entity @s weapon.mainhand with minecraft:air")
    c.look(0, 0)


def on_wheel(c, move):
    """Sneak and V held, the mouse on a move, V let go: that is what V does now."""
    moves = ["snatch", "snare", "dress", "webline", "pellets", "blast", "bomb"]
    c.hold(SNEAK); time.sleep(.8)
    c.hold(V)
    up = c.until(lambda: "WebWheelScreen" in c.screen()["screen"], 8)
    if up:
        w, h = c.screen()["size"]
        a = math.radians(moves.index(move) * (360 // len(moves)) - 90)
        crew.call("cursor", x=w / 2 + 62 * math.cos(a), y=h / 2 + 62 * math.sin(a)); time.sleep(1)
        c.shot(f"the V wheel, seven moves on it, pointing at the web {move}")
    c.let_go(V); time.sleep(.3); c.let_go(SNEAK)
    c.check(f"Sneak and V opens the wheel to load the web {move}", up, c.screen().get("screen"))
    c.until(lambda: c.screen()["screen"] == "none", 5)
    time.sleep(.5)


def has(c, name, effect):
    return true(c, f'entity @e[type=minecraft:husk,name={name},distance=..60,nbt={{active_effects:[{{id:"{effect}"}}]}}]')


# ---- the great ultimates
@scene("heavens-armoury", prs=[4299], needs="Heaven's Armoury: gates, a rain of swords, one blade of light, and the cut it makes")
def armoury(c):
    gift(c, "arsenal", "ascend")
    c.stage(size=40)
    x, y, z = c.centre
    c.op("effect give @s minecraft:slow_falling 120 0 true")
    start = foes(c, (-6, 15), (0, 17), (6, 15), still=1)
    # (the one in the blade's way hangs where he is: the trench it cuts would drop him out of it after the first of its blows)
    c.op(f"execute positioned {x} {y + 1} {z + 17} run data merge entity @e[type=minecraft:husk,sort=nearest,limit=1,distance=..3] {{NoGravity:1b}}")
    middle = next((m["id"] for m in c.near("husk") if abs(m["pos"][0] - x - .5) < 2), None)
    there = (x, y + 1, z + 16)
    c.hud(False); see(c, "first", there)

    def swell(c):
        # (let go before the bar is full it comes to nothing)
        c.hold(SNEAK); time.sleep(.6)
        c.hold(C); time.sleep(1.6)
        c.let_go(C); time.sleep(.4)
        c.let_go(SNEAK)
    c.film("from the player's own eyes the ball of light swells in front of them and the floor and the husks can still be seen past it", 4, swell)
    time.sleep(1)
    see(c, "front", there)
    seen = {}

    def go(c):
        loose(c)
        see(c, "behind", there)
        seen.update(watch(c, 17, *[(t, press_c(c)) for t in (5, 7, 9)]))
    c.film("seen from the front a ball of light swells at the chest, then gates of golden light (gold, not blue) open in the air round the player; seen from behind, swords pour "
           "out of them on the three husks, every sword rises into one blade of light in the player's hand, and it is loosed as a broad beam that tears "
           "the floor out ahead", 30, go)
    hurt = dict(zip(start, lost(start, seen)))
    c.check("the rain of swords hurt every husk", hurt and min(hurt.values()) >= 15, hurt)
    c.check("the blade of light took far more off the one in its way", hurt.get(middle, 0) >= 60, (middle, hurt))
    c.check("the beam tore the floor out" + LAND, block(c, x, y, z + 18, "minecraft:air"), "floor 18 blocks ahead")


@scene("dying-star", prs=[4300], needs="The Dying Star: a hole in the air that drags foes up into it, then bursts and leaves a great crater")
def dying_star(c):
    gift(c, "gravity", "ascend", "corrupt")
    c.stage(size=40)
    x, y, z = c.centre
    c.op("effect give @s minecraft:slow_falling 120 0 true")
    start = foes(c, (-7, 22), (7, 22), (-4, 28), (4, 28))
    # (the crater is thirty blocks from its middle to its edge: the player stands back from it, or the floor goes from under them)
    c.op(f"tp @s {x + .5} {y + 1} {z - 14.5} 0 0"); time.sleep(.5)
    # (it comes over the ground looked at: a level look goes out past the floor and calls nothing)
    c.hud(False); see(c, "behind", (x, y + 1, z + 25))
    seen = {}

    def go(c):
        loose(c, 0)
        first = watch(c, 3)     # (it bursts after seven seconds)
        see(c, "behind", (x, y + 8, z + 25))
        seen.update(both(first, watch(c, 14, (9, lambda: see(c, "behind", (x, y - 8, z + 12))))))
    c.film("a dark ball ringed with fire hangs over the floor ahead, the four husks are dragged up off the ground into it, it goes quiet, then "
           "bursts in a white and orange blast and a wide round crater is left", 24, go)
    c.check("every husk was pulled high off the ground", len(seen) == 4 and min(v[1] for v in seen.values()) > y + 6, seen)
    hurt = lost(start, seen)
    c.check("the burst took a great part of every husk's health", hurt and min(hurt) >= 40, hurt)
    c.check("there is a crater where it was" + LAND, block(c, x, y, z + 25, "minecraft:air"), "floor under it")
    c.check("the player still stands at the crater's edge", c.state()["pos"][1] > y, c.state()["pos"])


@scene("stillwinter", prs=[4302], needs="Stillwinter: a dome of ice in which foes and arrows hang still, three Long Cuts, and it all breaks")
def stillwinter(c):
    gift(c, "cryo")
    c.stage()
    x, y, z = c.centre
    c.op(f"setblock {x - 3} {y - 1} {z + 5} minecraft:smooth_stone")
    c.op(f"setblock {x - 3} {y} {z + 5} minecraft:water")
    start = foes(c, (-5, 9), (0, 11), (5, 9))
    c.hud(False); see(c, "behind", (0, 2))
    hung = []

    def into_it():
        c.op("summon minecraft:arrow ~2 ~4 ~6 {Motion:[0.0d,0.6d,0.0d]}")
        foe(c, -2, 7, y=5, name="dropped")

    def look():
        hung.append([m["pos"][1] for m in c.near("arrow") + [h for h in c.near("husk") if h["name"] == "dropped"]])
    seen = {}

    def go(c):
        loose(c)
        see(c, "behind", (0, 2))
        seen.update(watch(c, 17, (.2, into_it), (1.7, look), (3.2, look), (3.3, press_c(c)), (5.1, press_c(c)), (6.9, press_c(c))))
    c.film("a pale dome of ice closes over everything and snow spreads over the floor; an arrow and a husk let go in the air hang there without "
           "falling; the player's three flat white strokes go through the husks; then it all breaks like glass", 30, go)
    c.check("an arrow and a husk in the air hang where they were", len(hung) == 2 and len(hung[0]) == len(hung[1]) == 2
            and all(h > y + 3 and abs(h - g) < .5 for g, h in zip(*hung)), hung)
    hurt = lost(start, seen)
    c.check("the cuts and the breaking took a great part of every husk's health", hurt and min(hurt) >= 60, hurt)
    c.check("snow lies on the floor and the water froze" + LAND, block(c, x + 3, y + 1, z + 3, "minecraft:snow") and block(c, x - 3, y, z + 5, "minecraft:ice"))


@scene("red-harvest", prs=[4303], needs="The Red Harvest: a red symbiote's tendrils cut every foe round you, then are swung round as one")
def red_harvest(c):
    gift(c, "web")
    c.stage(size=32)
    x, y, z = c.centre
    c.op("powerdebug web symbiote bond 2"); time.sleep(4)
    c.op("powerdebug web symbiote dormant 0")
    c.op("powerdebug web symbiote level 100")
    c.op("powerdebug web symbiote trust 100")
    start = foes(c, (-7, 6), (0, 9), (7, 6), (-5, 15), (5, 15))
    c.hud(False); see(c, "behind", (0, 8))
    early, seen = {}, {}

    def go(c):
        loose(c)
        see(c, "behind", (0, 8))
        early.update(watch(c, 5))
        seen.update(watch(c, 9, (1, press_c(c)), (2, press_c(c))))
    c.film("a dark red pool spreads over the floor, red tendrils come up beside each husk and lash over it again and again; then they are lashed "
           "together and swung in one great sweep round the player, leaving curved furrows in the floor", 26, go)
    first, last = lost(start, early), lost(start, seen)
    c.check("the tendrils cut every husk", first and min(first) >= 12, first)
    c.check("the last sweep cut deeper still", first and sum(last) - sum(first) >= 20 * len(start), (first, last))
    c.check("it left a furrow" + LAND, block(c, x, y, z + 12, "minecraft:air"), "floor 12 blocks ahead")


@scene("twin-suns", prs=[4306], needs="Twin Suns: two balls of ki meet, and the one sun they make goes through a wall")
def twin_suns(c):
    gift(c, "zfighter", "ascend")
    c.stage()
    x, y, z = c.centre
    fill(c, x - 8, y + 1, z + 18, x + 8, y + 10, z + 23, "minecraft:stone_bricks")
    start = foes(c, (-5, 12), (5, 12), (0, 15))
    c.op("effect give @s minecraft:slow_falling 120 0 true")
    c.hud(False); see(c, "behind", (0, 0))
    seen = {}

    def go(c):
        loose(c)
        see(c, "behind", (0, 0))
        seen.update(watch(c, 13, (.5, press_c(c, 120)), (2, press_c(c, 120))))
    c.film("a glowing ball from the left hand hangs in front of the brick wall and draws the three husks to it; a second from the right hand joins "
           "it; they become one great sun that goes on through the wall", 24, go)
    hurt = lost(start, seen)
    # (the two balls' own grind takes some twenty: the sun itself has to show)
    c.check("the sun took a great part of every husk's health", hurt and min(hurt) >= 70, hurt)
    c.check("there is a hole right through the wall" + LAND, all(block(c, x, y + 2, z + d, "minecraft:air") for d in (18, 20, 23)))
    see(c, "first", (0, 0))
    c.op(f"tp @s {x} {y + 1} {z + 4} 0 0")
    c.film("the hole it left: round, about eight blocks across, sky seen through it", 3)


@scene("eightfold-gate", prs=[4306], needs="The Eightfold Gate: eight golden signs in the sky, beams on every foe, and one last beam")
def eightfold_gate(c):
    gift(c, "zfighter", "ascend")
    c.stage()
    x, y, z = c.centre
    c.op("tag @s add jaymoskingdoms_heritage_divine")
    # (the beams throw them about: one knocked off the floor is not there for the last)
    start = foes(c, (-9, 12), (0, 16), (9, 12), still=1)
    c.hud(False); see(c, "behind", (0, 5))
    early, seen = {}, {}

    def go(c):
        loose(c)
        see(c, "behind", (0, -35))
        early.update(watch(c, 3))
        # (the last beam goes where the player looks, and has to be asked for within thirteen seconds of the signs)
        see(c, "behind", (x, y + 1, z + 16))
        early.update(both(early, watch(c, .5)))
        seen.update(watch(c, 9, (.1, press_c(c, 120)), (1, press_c(c, 120))))
    c.film("eight golden signs, each ringed with small circles, write themselves across the sky; golden beams come down on the three husks one after "
           "another; then all of them come down as one broad golden beam on the husk in the middle", 28, go)
    c.op("tag @s remove jaymoskingdoms_heritage_divine")
    first, last = lost(start, early), lost(start, seen)
    c.check("the beams hurt every husk", first and min(first) >= 5, first)
    c.check("the last beam hurt the one it was aimed at far more", last and max(b - a for a, b in zip(first, last)) >= 30, (first, last))


# ---- a web slinger
@scene("web-finishers", prs=[4614], needs="A hit streak spent on a web finisher: one husk killed, one left webbed up and out cold")
def web_finishers(c):
    gift(c, "web")
    for end, label in (("kill", "the player and the husk act out one move together (a throw, a kick or a flip on web lines) and the husk is dead at the end of it"),
                       ("spare", "the same sort of move, and this husk is left lying on the floor wrapped in web, alive")):
        c.stage()
        x, y, z = c.centre
        c.op("item replace entity @s weapon.mainhand with minecraft:air")
        # (a wall behind him, for the moves that want one)
        c.op("fill ~-3 ~ ~5 ~3 ~5 ~5 minecraft:stone_bricks")
        start = foes(c, (0, 2.5), still=1)
        if not start:
            return
        (who, hp), = start.items()

        def him():
            return next((m for m in c.near("husk") if m["id"] == who and m["hp"]), None)

        def fists(c):
            # (his wounds go on bleeding, so his health falls without a blow: the game's own note of the last blow in the streak tells them apart)
            last = lambda: (re.findall(r"=(\d+)", c.op("crewpeek com.jaymospowers.combat.HitStreak LAST")) or [None])[0]
            was, landed, t, ready = last(), 0, time.time(), False
            while not ready and time.time() - t < 50 and him():
                # (each blow shoves the two of them about: both are put back on their marks, or he drifts round the wall's end)
                if him()["dist"] > 2.4 or abs(him()["pos"][0] - x - .5) > .6:
                    c.op(f"tp @s {x + .5} {y + 1} {z + .5}")
                    c.op(f"tp @e[type=minecraft:husk,name=foe,distance=..30] {x + .5} {y + 1} {z + 2.6}")
                    time.sleep(.3)
                c.look_at(him()); c.attack(60)
                # (the next waits till this one is seen to land, for a slow server; eight buy a finisher, each within five seconds of the last)
                now = c.until(lambda: last() not in (None, was) and last(), 1.2, .1)
                if now:
                    was, landed = now, landed + 1
                elif not last():
                    was, landed = None, 0
                ready = landed >= 9
            # (and both on their marks again for the move itself)
            if ready and him() and him()["dist"] > 2.4:
                c.op(f"tp @e[type=minecraft:husk,name=foe,distance=..30] {x + .5} {y + 1} {z + 2.6}"); time.sleep(.3)
            if not c.check(f"{end}: a streak of blows landed, enough for a finisher", ready, f"{landed} landed in {time.time() - t:.0f} s, fighting: {c.peek('com.jaymospowers.client.fight.FightModeClient', 'engaged')}"):
                return
            c.hold(SNEAK); time.sleep(.6)
            if him():
                c.look_at(him())
            (c.attack if end == "kill" else c.use)(1000)
            c.let_go(SNEAK)
            time.sleep(6)
        c.view("first")
        c.film("bare fists on a husk; then, with Shift held and a click, " + label, 12, fists)
        if end == "kill":
            c.check("the finisher killed a husk of 500 health", c.until(lambda: "near" in c.state() and not him(), 8), him())
        else:
            c.check("he is alive, wrapped in web", him() and c.until(lambda: has(c, "foe", "jaymospowers:webbed"), 8), him())
            c.film("the spared husk lies still on the floor in white web", 3)


@scene("web-things-shut", prs=[4489], needs="A web shot sticks a door and a chest shut and pins a dropped item to the wall; fists and fire take the web off")
@in_survival
def web_shut(c):
    gift(c, "web")
    c.stage()
    x, y, z = c.centre
    fill(c, x - 4, y + 1, z + 4, x + 4, y + 5, z + 4, "minecraft:stone_bricks")
    fill(c, x + 8, y + 1, z - 3, x + 8, y + 5, z + 3, "minecraft:stone_bricks")
    c.op(f"setblock {x - 2} {y + 1} {z + 3} minecraft:oak_door[facing=south,half=lower]")
    c.op(f"setblock {x - 2} {y + 2} {z + 3} minecraft:oak_door[facing=south,half=upper]")
    c.op(f"setblock {x + 1} {y + 1} {z + 3} minecraft:chest[facing=north]")
    door, chest = (x - 1.5, y + 1.6, z + 3.1), (x + 1.5, y + 1.5, z + 3.1)
    strap_on(c)
    on_wheel(c, "pellets")

    def is_open():
        return block(c, x - 2, y + 1, z + 3, "minecraft:oak_door[open=true]")

    def chest_opens():
        up = c.until(lambda: c.screen()["screen"] != "none", 3)
        c.close()
        return up

    def shut(c):
        for thing in (door, chest):
            c.look_at(thing); time.sleep(.5)
            c.key(V, 250); time.sleep(1.5)
        c.use(150)
        c.check("a webbed chest will not open", not chest_opens())
        c.look_at(door); time.sleep(.5); c.use(150); time.sleep(1.5)
        c.check("a webbed door will not open", not is_open())
    c.film("web shots splat on the door and on the chest and white web is left across both; a click on each does nothing but tug", 12, shut)

    def off(c):
        c.look_at(door)
        for n in range(7):
            c.attack(100); time.sleep(.8)
            if n >= 2:
                c.use(150); time.sleep(1)
                if is_open():
                    break
        c.check("a few punches take the web off and the door opens", is_open())
        c.op("item replace entity @s weapon.mainhand with minecraft:torch"); time.sleep(1)
        c.look_at(chest); time.sleep(.5); c.use(150); time.sleep(1.5)
        c.close()
        c.use(150)
        c.check("a torch burns the web off and the chest opens", chest_opens())
        c.op("item replace entity @s weapon.mainhand with minecraft:air")
    c.film("punches break the web on the door and it opens; a torch burns the web off the chest and it opens", 12, off)

    c.op(f'summon minecraft:item {x + 5}.0 {y + 1}.0 {z}.0 {{Item:{{id:"minecraft:emerald",count:1}},PickupDelay:32767}}')
    c.until(lambda: c.near("minecraft:item"), 8)

    def pin(c):
        gem = c.near("minecraft:item")
        if gem:
            c.look_at(gem[0]); time.sleep(.5)
            c.key(V, 250)
    c.film("a web shot carries the emerald off the floor and it hangs in web on the wall behind", 6, pin)
    gem = c.near("minecraft:item")
    c.check("the emerald hangs on the wall", gem and gem[0]["pos"][0] > x + 7 and gem[0]["pos"][1] > y + 1.3, gem)


@scene("web-shot-where-it-lands", prs=[4490], needs="A web shot in the legs webs the feet, in the face blinds, and a full one throws a foe onto a wall")
def web_shot(c):
    gift(c, "web")
    c.stage()
    x, y, z = c.centre
    strap_on(c)
    on_wheel(c, "pellets")
    c.op("gamemode creative @s")
    foe(c, -2, 4, name="legs"); foe(c, 2, 4, name="face")
    c.until(lambda: len(c.near("husk")) == 2, 10)
    got, tried = {}, []

    def aimed(c):
        # (a shot drops a little on its way and a face is small: a miss is tried again a little higher)
        for name, effect, heights in (("legs", "jaymospowers:webbed", (.35, .5, .2)), ("face", "minecraft:blindness", (1.75, 1.85, 1.65))):
            for n, high in enumerate(heights):
                him = next((m for m in c.near("husk") if m["name"] == name), None)
                if not him:
                    break
                c.look_at((him["pos"][0], him["pos"][1] + high, him["pos"][2])); time.sleep(.6)
                c.key(V, 250)
                got[name] = c.until(lambda: has(c, name, effect), 2, .1)
                tried.append((name, high, round(him["hp"] - next((m["hp"] for m in c.near("husk") if m["name"] == name), him["hp"]), 1)))
                if got[name]:
                    c.note(f"{name}: webbed by shot {n + 1}, aimed {high} blocks above his feet")
                    break
            time.sleep(1.5)
    c.film("one web shot at the left husk's legs: web round his feet; one at the right husk's head: web over his face", 8, aimed)
    c.check("shot in the legs: his feet are webbed", got.get("legs"), tried)
    c.check("shot in the face: he is blinded", got.get("face"), f"(who, how high, health the shot took): {tried}")
    # (moved off, not killed: their bodies would lie in the next one's way, and burn, and nothing alight can be webbed)
    c.op(f"tp @e[type=minecraft:husk,distance=..40] {x} {y + 1} {z - 20}")
    fill(c, x - 4, y + 1, z + 13, x + 4, y + 6, z + 13, "minecraft:stone_bricks")
    # (the second stands out of the shot's own splash, and a little aside, so the first is seen on the wall past him)
    foe(c, 0, 5, name="thrown"); foe(c, .8, 10.3, name="crashed")
    on_wheel(c, "blast")
    far = []

    def full(c):
        him = c.until(lambda: next((m for m in c.near("husk") if m["name"] == "thrown"), None), 10)
        if not him:
            return
        c.look_at(him); time.sleep(.5)
        c.hold(V); time.sleep(5); c.let_go(V)
        end = time.time() + 5
        while time.time() < end:
            got["crashed"] = got.get("crashed") or has(c, "crashed", "jaymospowers:webbed")
            far.extend(m["pos"] for m in c.near("husk") if m["name"] == "thrown")
            if far and far[-1][2] > z + 11.5 and got["crashed"]:
                break
            time.sleep(.1)
        got["stuck"] = has(c, "thrown", "jaymospowers:webbed")
    c.film("a shot charged for some seconds sends the nearer husk flying into the one behind him and on to the brick wall, where he sticks in web", 11, full)
    c.check("the full shot threw him to the wall", far and max(p[2] for p in far) > z + 11.5, far[-1:])
    c.check("he hangs there in web", got.get("stuck"))
    c.check("the husk he crashed into is webbed", got.get("crashed"))


@scene("symbiote-big-suit-and-wings", prs=[4571], needs="The black symbiote's big suit, its wings and a loose one, as they look")
def symbiote(c):
    gift(c, "web")
    c.stage()
    c.op("item replace entity @s weapon.mainhand with minecraft:air")
    c.op("powerdebug web symbiote bond 0"); time.sleep(4)
    c.op("powerdebug web symbiote dormant 0")
    c.op("powerdebug web symbiote level 100")
    c.op("powerdebug web symbiote trust 100")

    def pick(dx, dy):
        """X held, the mouse this far from the middle, X let go."""
        c.hold(X)
        up = c.until(lambda: "WebSymbioteScreen" in c.screen()["screen"], 8)
        if up:
            w, h = c.screen()["size"]
            crew.call("cursor", x=w / 2 + dx, y=h / 2 + dy); time.sleep(1)
        c.let_go(X)
        c.until(lambda: c.screen()["screen"] == "none", 5)
        return up

    def flag(bit):
        m = re.search(r"flags=(\d+)", c.op("powerdebug web symbiote"))
        return m and int(m[1]) & bit

    def turn(c):
        for yaw in (-50, 50, 0):
            c.look(yaw, 0, 500); time.sleep(.5)
    c.hud(False); see(c, "front", (0, 0))
    c.film("the plain black suit covers the player, seen from the front", 3, turn)
    c.check("X opens the symbiote's wheel", pick(0, -62))
    big = c.until(lambda: flag(8), 12)
    c.check("the Suit slot brings the big suit up", big, c.op("powerdebug web symbiote"))
    time.sleep(2)
    see(c, "front", (0, 0))
    c.film("the big suit from the front: broad shoulders and chest, narrow waist, clawed fists, wet black shine, a toothed head that sits right on the "
           "neck; nothing floats, gapes or pokes through", 4, turn)
    c.op("item replace entity @s weapon.mainhand with minecraft:iron_sword"); time.sleep(1)
    c.film("the big suit with a sword: its hilt sits in the big clawed fist. Broken: the sword hangs in the air below the hand", 3, turn)
    c.op("item replace entity @s weapon.mainhand with minecraft:air")
    see(c, "behind", (0, 0))
    c.film("the big suit from behind: its back and tendrils, nothing floating or gaping", 2)
    for side in ("behind", "front"):
        see(c, side, (0, 0))
        # (on the ground they fold by themselves after five seconds: so they are spread afresh for each side, once the camera is there)
        if not flag(256):
            pick(-14, -44)
        c.check(f"the Wings chip spreads its wings ({side})", c.until(lambda: flag(256), 8, .1), c.op("powerdebug web symbiote"))
        c.film(f"wide wings, black ribs with raw red skin between them, joined to the big suit's back, from {'behind' if side == 'behind' else 'the front'}", 3)
        c.check(f"they were still spread as that film ended ({side})", flag(256), c.op("powerdebug web symbiote"))
        c.until(lambda: not flag(256), 10)
    c.op("powerdebug web symbiote blob 0")
    c.op("tp @s ~ ~ ~-4 0 15")
    see(c, "first", (0, 15))
    c.check("a loose symbiote is there", c.until(lambda: c.near("web_symbiote_blob"), 8))
    c.film("a loose symbiote: a heaving black body on arched tendril legs, with wisps writhing on its back", 6,
           lambda c: [(c.look_at(b[0]), time.sleep(.3)) for b in iter_near(c, "web_symbiote_blob", 5)])


def iter_near(c, kind, seconds):
    end = time.time() + seconds
    while time.time() < end:
        b = c.near(kind)
        if b:
            yield b
        else:
            time.sleep(.3)


# ---- learning
@scene("choose-next-ability", prs=[4196], needs="With the mastery bar full, H opens the leveling page and the player picks which ability opens next")
@in_survival
def choose(c):
    gift(c, "wind")
    c.stage()
    c.op("gamemode survival @s")
    c.op("power level @s 1")
    c.op("power ready @s")
    c.check("the player has one ability", "(1/4" in c.op("power get @s"), c.op("power get @s"))
    page, menus = "com.jaymospowers.client.level.PowerPage", "com.jaymospowers.client.menu.MenuTabs"

    def read(cls, field):
        return crew.call("peek", **{"class": cls, "field": field}).get("value")
    c.film("a badge on the screen pulses: an ability waits to be chosen", 4)
    c.key("key.jaymospowers.menu", 300)
    up = c.until(lambda: "LevelScreen" in c.screen()["screen"], 8)
    if not c.check("H opens the leveling page by itself", up, c.screen().get("screen")):
        return
    time.sleep(1)
    c.film("the leveling page: the power in the middle, a tile for each key round it, tiles that can be chosen glowing gold, the player on the right", 4)
    # the tiles lie on an oval round the middle of the map, which fills the page but for the panel on the right
    w, h = c.screen()["size"]
    side, room = int(read(menus, "SIDE")), int(read(menus, "ROOM"))
    pw, ph = min(600, max(240, w - side - 8)), min(330, max(176, h - room - 8))
    left, top = max(side, side + (w - side - pw) // 2), room + max(2, (h - room - ph) // 2)
    l, r = left + 7, left + pw - 11 - min(136, max(92, pw // 4))
    t, b = top + 28, top + ph - 33
    found = False
    for share in (1, 1.25, .8):
        for n in range(28):
            a = math.pi * 2 * n / 28
            mx, my = (l + r) / 2 + math.cos(a) * max(300, r - l) * .29 * share, (t + b) / 2 + math.sin(a) * max(168, b - t) * .27 * share
            if not (l < mx < r and t < my < b):
                continue
            crew.call("mouse", button="left", x=mx, y=my, ms=40); time.sleep(.2)
            found = read(page, "learnAt") not in (None, "null")
            if found:
                break
        if found:
            break
    c.check("a click on a waiting tile offers it", found, read(page, "picked"))
    slot = read(page, "picked")
    c.film("the chosen ability's name, key and words on the right, over a gold Learn this button", 3)
    c.key("enter", 200)
    c.check("Learn this opens a second ability", c.until(lambda: "(2/4" in c.op("power get @s"), 8), (slot, c.op("power get @s")))
    c.film("the chosen tile is lit in the power's own colour now, no longer gold", 4)
    c.close()


# ---- nanites (last: they stay in the player's body)
@scene("nanite-long-punch", prs=[3099], needs="The nanite long punch and barrage, and an item snatched from eight blocks")
@in_survival
def long_punch(c):
    gift(c, None)
    c.stage()
    x, y, z = c.centre
    c.op("item replace entity @s weapon.mainhand with minecraft:air")
    c.check("the body takes the nanites", "nanite power is open" in c.op("nanites max @s"))
    c.op("gamemode survival @s")
    c.op("effect give @s minecraft:resistance 120 4 true")
    # (nanites dig from six and a half blocks off and a hold on a block in reach is digging: so it lies further than that, and nearer than eight)
    c.op(f'summon minecraft:item {x + .5} {y + 1}.0 {z + 7.5} {{Item:{{id:"minecraft:emerald",count:1}},PickupDelay:32767}}')
    c.until(lambda: c.near("minecraft:item"), 8)

    def snatch(c):
        for high in (.15, .3, .05):
            gem = c.near("minecraft:item")
            if not gem:
                break
            c.look_at((gem[0]["pos"][0], gem[0]["pos"][1] + high, gem[0]["pos"][2])); time.sleep(.5)
            c.attack(900); time.sleep(2.2)
    c.film("the arm shoots out as a strand of cubes, and the emerald seven blocks away is snatched back; the floor under it is not dug", 6, snatch)
    c.check("the emerald is in the bag", c.until(lambda: any("minecraft:emerald" in i for i in c.state()["bag"]), 5), c.state().get("bag"))
    start = foes(c, (0, 4))
    # (out of a fist's reach, or his own come up and the hold is a heavy blow; and he must not be knocked out of the flurry's five blocks)
    c.op("execute as @e[type=minecraft:husk,distance=..20] run attribute @s minecraft:knockback_resistance base set 1")
    seen = {}

    def barrage(c):
        him = c.near("husk")
        if him:
            c.look_at(him[0]); time.sleep(.5)
            c.hold("key.attack")
            seen.update(watch(c, 5))
            c.let_go("key.attack")
    c.film("the long punch lands on the husk, then both arms blur into a flurry of purple fists; the last blow throws him back with a ring", 9, barrage)
    hurt = lost(start, seen)
    # (thirteen blows in two seconds, each a full punch and one more)
    c.check("the flurry's blows landed one after another", hurt and hurt[0] >= 10, hurt)
    him = c.near("husk")
    c.check("the last blow threw him back", him and him[0]["dist"] > 6, him)

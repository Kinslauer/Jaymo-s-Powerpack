"""Powers: the great ultimates, a web slinger's fists and shots, the symbiote's body, and learning an ability."""
import math
import time

import crew
from scene import *

C, V, X, SNEAK = "key.jaymospowers.ultimate", "key.jaymospowers.ability_3", "key.jaymospowers.web_symbiote", "key.sneak"
LAND = " (a kingdom's own land is never dug)"


# ---- what the scenes share
def gift(c, power, *more):
    """This power new, and nothing left over from the scene before."""
    c.op("powerdebug web symbiote reject")
    c.op("tag @s remove jaymoskingdoms_heritage_divine")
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


def lost(start, seen):
    return [round(hp - seen.get(i, (hp, 0))[0]) for i, hp in start.items()]


def loose(c):
    """Sneak and C held till the bar is full, then let go."""
    c.hold(SNEAK); time.sleep(.8)
    c.hold(C); time.sleep(5)
    c.let_go(C); time.sleep(.4)
    c.let_go(SNEAK)


def press_c(c):
    return lambda: c.key(C, 300)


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
    start = foes(c, (-6, 15), (0, 17), (6, 15))
    c.hud(False); c.view("front")
    c.look_at((x, y + 1, z + 16))
    seen = {}

    def go(c):
        loose(c)
        time.sleep(2)
        c.view("behind"); c.look_at((x, y + 1, z + 16))
        seen.update(watch(c, 20, *[(t, press_c(c)) for t in (6, 8, 10)]))
    c.film("seen from the front a ball of light swells at the chest, then golden gates open in the air round the player; seen from behind, swords pour "
           "out of them on the three husks, every sword rises into one blade of light in the player's hand, and it is loosed as a broad beam that tears "
           "the floor out ahead", 30, go)
    hurt = lost(start, seen)
    c.check("it took a great part of every husk's health", hurt and min(hurt) >= 40, hurt)
    c.check("the beam tore the floor out" + LAND, block(c, x, y, z + 18, "minecraft:air"), "floor 18 blocks ahead")


@scene("dying-star", prs=[4300], needs="The Dying Star: a hole in the air that drags foes up into it, then bursts and leaves a great crater")
def dying_star(c):
    gift(c, "gravity", "ascend", "corrupt")
    c.stage(size=40)
    x, y, z = c.centre
    c.op("effect give @s minecraft:slow_falling 120 0 true")
    start = foes(c, (-7, 27), (7, 27), (-4, 33), (4, 33))
    c.hud(False); c.view("behind")
    c.look_at((x, y + 1, z + 30))
    seen = {}

    def go(c):
        loose(c)
        c.look_at((x, y + 12, z + 30), 400)
        seen.update(watch(c, 16))
    c.film("a dark ball ringed with fire hangs over the floor ahead, the four husks are dragged up off the ground into it, it goes quiet, then "
           "bursts in a white and orange blast and a wide round crater is left", 24, go)
    c.check("every husk was pulled high off the ground", len(seen) == 4 and min(v[1] for v in seen.values()) > y + 6, seen)
    hurt = lost(start, seen)
    c.check("the burst took a great part of every husk's health", hurt and min(hurt) >= 40, hurt)
    c.check("there is a crater where it was" + LAND, block(c, x, y, z + 30, "minecraft:air"), "floor under it")


@scene("stillwinter", prs=[4302], needs="Stillwinter: a dome of ice in which foes and arrows hang still, three Long Cuts, and it all breaks")
def stillwinter(c):
    gift(c, "cryo")
    c.stage()
    x, y, z = c.centre
    c.op(f"setblock {x - 3} {y - 1} {z + 5} minecraft:smooth_stone")
    c.op(f"setblock {x - 3} {y} {z + 5} minecraft:water")
    start = foes(c, (-5, 9), (0, 11), (5, 9))
    c.hud(False); c.view("behind")
    c.look(0, 2)
    hung = []

    def into_it():
        c.op("summon minecraft:arrow ~2 ~4 ~6 {Motion:[0.0d,0.6d,0.0d]}")
        foe(c, -2, 7, y=5, name="dropped")

    def look():
        hung.append([m["pos"][1] for m in c.near("arrow") + [h for h in c.near("husk") if h["name"] == "dropped"]])
    seen = {}

    def go(c):
        loose(c)
        seen.update(watch(c, 21, (4, into_it), (5.5, look), (7.5, look), (7.6, press_c(c)), (9.6, press_c(c)), (11.5, press_c(c))))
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
    c.hud(False); c.view("behind")
    c.look(0, 8)
    early, seen = {}, {}

    def go(c):
        loose(c)
        early.update(watch(c, 9))
        seen.update(watch(c, 9, (1, press_c(c)), (2, press_c(c))))
    c.film("a dark red pool spreads over the floor, red tendrils come up beside each husk and lash over it again and again; then they are lashed "
           "together and swung in one great sweep round the player, leaving curved furrows in the floor", 26, go)
    first, last = lost(start, early), lost(start, seen)
    c.check("the tendrils cut every husk", first and min(first) >= 12, first)
    c.check("the last sweep cut deeper still", first and sum(last) - sum(first) >= 20 * len(start), (first, last))
    c.check("it left a furrow" + LAND, block(c, x, y, z + 12, "minecraft:air"), "floor 12 blocks ahead")


@scene("twin-suns", prs=[4306], needs="Twin Suns: two balls of ki meet, and the one sun they make goes through a wall")
def twin_suns(c):
    gift(c, "zfighter")
    c.stage()
    x, y, z = c.centre
    fill(c, x - 8, y + 1, z + 18, x + 8, y + 10, z + 23, "minecraft:stone_bricks")
    start = foes(c, (-5, 12), (5, 12), (0, 15))
    c.op("effect give @s minecraft:slow_falling 120 0 true")
    c.hud(False); c.view("behind")
    c.look(0, 0)
    seen = {}

    def go(c):
        loose(c)
        seen.update(watch(c, 15, (5, press_c(c)), (6.5, press_c(c))))
    c.film("a glowing ball from the left hand hangs in front of the brick wall and draws the three husks to it; a second from the right hand joins "
           "it; they become one great sun that goes on through the wall", 24, go)
    hurt = lost(start, seen)
    c.check("the sun took a great part of every husk's health", hurt and min(hurt) >= 40, hurt)
    c.check("there is a hole right through the wall" + LAND, all(block(c, x, y + 2, z + d, "minecraft:air") for d in (18, 20, 23)))
    c.view("first")
    c.op(f"tp @s {x} {y + 1} {z + 4} 0 0")
    c.film("the hole it left: round, about eight blocks across, sky seen through it", 3)


@scene("eightfold-gate", prs=[4306], needs="The Eightfold Gate: eight golden signs in the sky, beams on every foe, and one last beam")
def eightfold_gate(c):
    gift(c, "zfighter")
    c.stage()
    x, y, z = c.centre
    c.op("tag @s add jaymoskingdoms_heritage_divine")
    start = foes(c, (-9, 12), (0, 16), (9, 12))
    c.hud(False); c.view("behind")
    c.look(0, 5)
    early, seen = {}, {}

    def go(c):
        loose(c)
        c.look(0, -35, 400)
        early.update(watch(c, 5))
        c.look(0, 5, 400)
        early.update(watch(c, 5))
        c.look_at((x, y + 1, z + 16))
        seen.update(watch(c, 9, (.5, press_c(c)), (2, press_c(c))))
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
            last, landed, t = hp, 0, time.time()
            while landed < 10 and time.time() - t < 25 and him():
                c.look_at(him()); c.attack(120); time.sleep(.6)
                now = him()
                if now and now["hp"] < last:
                    last, landed = now["hp"], landed + 1
            c.check(f"{end}: ten blows landed in a row", landed >= 10, landed)
            c.hold(SNEAK); time.sleep(.6)
            if him():
                c.look_at(him())
            (c.attack if end == "kill" else c.use)(1500)
            c.let_go(SNEAK)
            time.sleep(6)
        c.view("first")
        c.film("bare fists on a husk; then, with Shift held and a click, " + label, 12, fists)
        if end == "kill":
            c.check("the finisher killed a husk of 500 health", c.until(lambda: not him(), 8), him())
        else:
            c.check("he is alive, wrapped in web", him() and c.until(lambda: has(c, "foe", "jaymospowers:webbed"), 8), him())
            c.film("the spared husk lies still on the floor in white web", 3)


@scene("web-things-shut", prs=[4489], needs="A web shot sticks a door and a chest shut and pins a dropped item to the wall; fists and fire take the web off")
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
    foe(c, -3, 6, name="legs"); foe(c, 3, 6, name="face")
    c.until(lambda: len(c.near("husk")) == 2, 10)
    got = {}

    def aimed(c):
        for name, effect, high in (("legs", "jaymospowers:webbed", .3), ("face", "minecraft:blindness", 1.7)):
            him = next((m for m in c.near("husk") if m["name"] == name), None)
            if him:
                c.look_at((him["pos"][0], him["pos"][1] + high, him["pos"][2])); time.sleep(.6)
                c.key(V, 250)
                got[name] = c.until(lambda: has(c, name, effect), 5, .1)
                time.sleep(1.5)
    c.film("one web shot at the left husk's legs: web round his feet; one at the right husk's head: web over his face", 8, aimed)
    c.check("shot in the legs: his feet are webbed", got.get("legs"))
    c.check("shot in the face: he is blinded", got.get("face"))
    c.op("kill @e[type=minecraft:husk,distance=..40]")
    fill(c, x - 4, y + 1, z + 14, x + 4, y + 6, z + 14, "minecraft:stone_bricks")
    foe(c, 0, 6, name="thrown"); foe(c, 0, 10, name="crashed")
    on_wheel(c, "blast")
    far = []

    def full(c):
        him = c.until(lambda: next((m for m in c.near("husk") if m["name"] == "thrown"), None), 10)
        if not him:
            return
        c.look_at(him); time.sleep(.5)
        c.hold(V); time.sleep(5); c.let_go(V)
        got["crashed"] = c.until(lambda: has(c, "crashed", "jaymospowers:webbed"), 4, .1)
        far.extend(m["pos"] for m in c.near("husk") if m["name"] == "thrown")
    c.film("a shot charged for some seconds sends the nearer husk flying into the one behind him and on to the brick wall, where he sticks in web", 11, full)
    c.check("the full shot threw him to the wall", far and far[0][2] > z + 12, far)
    c.check("the husk he crashed into is webbed", got.get("crashed"))


@scene("symbiote-big-suit-and-wings", prs=[4571], needs="The black symbiote's big suit, its wings and a loose one, as they look")
def symbiote(c):
    gift(c, "web")
    c.stage()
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

    def round_it():
        for side in ("front", "behind"):
            c.view(side)
            for yaw in (-60, 0, 60):
                c.look(yaw, 0, 500); time.sleep(1)
    c.hud(False); c.view("front")
    c.film("the plain black suit covers the player", 3)
    c.check("X opens the symbiote's wheel", pick(0, -62))
    big = c.until(lambda: flag(8), 12)
    c.check("the Suit slot brings the big suit up", big, c.op("powerdebug web symbiote"))
    time.sleep(2)
    c.film("the big suit from the front and the back: broad shoulders and chest, narrow waist, clawed fists, wet black shine, a toothed head that sits "
           "right on the neck; nothing floats, gapes or pokes through", 8, lambda c: round_it())
    pick(-14, -44)
    c.check("the Wings chip spreads its wings", c.until(lambda: flag(256), 8), c.op("powerdebug web symbiote"))
    time.sleep(2)
    c.film("wide black ribbed wings spread from the big suit's back, joined to it, from the front and the back", 8, lambda c: round_it())
    c.op("powerdebug web symbiote blob 0")
    c.op("tp @s ~ ~ ~-4 0 15")
    c.view("first")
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
def long_punch(c):
    gift(c, None)
    c.stage()
    x, y, z = c.centre
    c.op("item replace entity @s weapon.mainhand with minecraft:air")
    c.check("the body takes the nanites", "nanite power is open" in c.op("nanites max @s"))
    c.op("gamemode survival @s")
    c.op("effect give @s minecraft:resistance 120 4 true")
    c.op(f'summon minecraft:item {x}.0 {y + 1}.0 {z + 6}.0 {{Item:{{id:"minecraft:emerald",count:1}},PickupDelay:32767}}')
    c.until(lambda: c.near("minecraft:item"), 8)

    def snatch(c):
        gem = c.near("minecraft:item")
        if gem:
            c.look_at((gem[0]["pos"][0], gem[0]["pos"][1] + .2, gem[0]["pos"][2])); time.sleep(.5)
            c.attack(900)
    c.film("the arm shoots out as a strand of purple cubes, and the emerald six blocks away is snatched back", 5, snatch)
    c.check("the emerald is in the bag", c.until(lambda: any("minecraft:emerald" in i for i in c.state()["bag"]), 5), c.state().get("bag"))
    start = foes(c, (0, 4.5))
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
    c.check("it was more than one blow", hurt and hurt[0] >= 6, hurt)
    him = c.near("husk")
    c.check("the last blow threw him back", him and him[0]["dist"] > 6, him)

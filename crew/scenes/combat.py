"""The fight: fists, guards, kicks, dodges, shields, air pulls, takedowns, things brought down on people, the wall stab."""
import threading
import time

from scene import *

ALT, TAB = "key.keyboard.left.alt", "key.keyboard.tab"


# ---- helpers

def tap(c, name):
    """Down and up inside one frame: at 5 fps a plain tap is held for four ticks, and a held Tab or Alt is another move."""
    down = threading.Thread(target=c.hold, args=(name,))
    down.start()
    time.sleep(.02)
    c.let_go(name)
    down.join()


def peek(cls, field):
    return crew.call("peek", **{"class": "com.jaymospowers.client.fight." + cls, "field": field}).get("value")


def fighting():
    return peek("FightModeClient", "engaged") == "true"


def combat(c, on=True):
    """Combat mode on or off by Tab, as a player does it."""
    for _ in range(5):
        if fighting() == on:
            return True
        tap(c, TAB)
        c.until(lambda: fighting() == on, 4)
        if c.screen().get("screen", "none") != "none":
            c.close()
    c.note(f"Tab never took combat mode {'on' if on else 'off'}")
    return False


def ready(c, main=None, off=None, on=True):
    """A floor, no power, empty hands but for these, combat mode as asked. (Tab may draw or put away: so the hands come last.)"""
    c.stage()
    c.op("power clear @s")
    c.op("effect clear @s")
    c.op("clear @s")
    combat(c, on)
    c.op("clear @s")
    c.until(lambda: not c.state().get("hand"), 5)
    if main:
        c.op(f"item replace entity @s weapon.mainhand with minecraft:{main}")
        c.until(lambda: main in c.state().get("hand", ""), 5)
    if off:
        c.op(f"item replace entity @s weapon.offhand with minecraft:{off}")
        c.until(lambda: off in c.state().get("offhand", ""), 5)


def husk(c, at, turned=180, speed=0.0, hp=200):
    """A husk (day does not burn it) that stands where it is put, but can be thrown about."""
    c.op(f"summon minecraft:husk {at} {{PersistenceRequired:1b,Rotation:[{turned}f,0f],Health:{hp}f,attributes:["
         f"{{id:\"minecraft:max_health\",base:{hp}.0}},{{id:\"minecraft:movement_speed\",base:{speed}}},"
         f"{{id:\"minecraft:attack_damage\",base:2.0}}]}}")
    got = c.until(lambda: c.near("husk"), 12)
    return got[0] if got else None


def him(c):
    got = [h for h in c.near("husk") if h["hp"]]
    return got[0] if got else None


def health(c):
    return float(c.state().get("health", "0/0").split("/")[0])


def heal(c):
    c.op("effect give @s minecraft:instant_health 1 3 true")
    c.until(lambda: health(c) >= 19.5, 8)


def lost(c, seconds):
    """Health lost over some seconds facing the husk: every drop counted, so healing between blows hides nothing."""
    total, was, end = 0, health(c), time.time() + seconds
    while time.time() < end:
        foe = him(c)
        if foe:
            c.look_at(foe)
        now = health(c)
        total += max(0, was - now)
        was = now
        time.sleep(.2)
    return total


# ---- bare hands

@scene("fists-uppercut", prs=[4346, 4348, 4360], needs="A bare-handed string is slow enough to see, ends in an uppercut, and the arms come down two seconds after it")
def fists(c):
    ready(c)
    if not c.check("a husk to box with", husk(c, "~ ~ ~2")):
        return
    c.view("behind")
    c.look(0, 5)
    before = him(c)["hp"]

    def strings(c):
        for _ in range(8):
            foe = him(c)
            if foe and foe["dist"] > 2.6:
                c.op("tp @e[type=minecraft:husk,distance=..20,limit=1] ~ ~ ~2")
            c.attack()
            time.sleep(.5)
    c.film("bare-handed punches, wind-up and swing both seen; every fourth blow is an uppercut, from low to high", 9, strings)
    foe = him(c)
    hurt = before - foe["hp"] if foe else before
    c.check("eight blows hurt more than eight of the game's own bare punches would", hurt > 8, f"{hurt:.1f} health")
    c.attack()
    c.film("one last punch, then the fists drop to an ordinary stance about two seconds later, body and legs together", 5)
    c.check("combat mode is still on with the arms down", fighting())


@scene("fist-guards", prs=[4545, 4346], needs="Blocking with bare fists stops blows, and none of its three heights covers your own view")
def fist_guards(c):
    ready(c)
    c.hud(True)
    c.view("first")
    try:
        c.hold("f")
        c.check("F raises the fists at the middle height", c.until(lambda: peek("GuardClient", "held") == "true" and peek("GuardClient", "stance") == "MIDDLE", 5), peek("GuardClient", "stance"))
        c.film("middle guard from your own eyes: the off hand held out ahead, under the crosshair, the middle of the view clear", 2)
        for by, stance, sees in ((1, "HIGH", "high guard: a forearm up on either side with a clear slot between them"),
                                 (-1, "LOW", "low guard: one forearm along the bottom of the view, all the rest clear")):
            # (a notch too soon after the last is not taken: so one a second, till it is there)
            for _ in range(8):
                if peek("GuardClient", "stance") == stance:
                    break
                crew.call("scroll", by=by)
                time.sleep(1)
            c.check(f"the wheel takes the guard to {stance.lower()}", peek("GuardClient", "stance") == stance, peek("GuardClient", "stance"))
            c.film(sees, 2)
        c.let_go("f")
        c.op("gamemode survival @s")
        if not c.check("a husk to block", husk(c, "~ ~ ~4", speed=.23)):
            return
        c.until(lambda: him(c)["dist"] < 1.8, 10)
        c.hold("f")
        time.sleep(1)
        took = []
        c.film("the husk's blows land on the raised forearms", 7, lambda c: took.append(lost(c, 7)))
        c.let_go("f")
        heal(c)
        took.append(lost(c, 7))
        c.check("the same husk does less to a raised guard than to none", took[0] < took[1], f"{took[0]:.1f} guarded, {took[1]:.1f} open")
    finally:
        c.let_go("f")
        c.op("gamemode creative @s")


@scene("front-kick", prs=[4348], needs="F + right click is a front kick, with a sword in hand too, and it hurts as a foot does and not as the sword")
def front_kick(c):
    ready(c, "diamond_sword")
    if not c.check("a husk to kick", husk(c, "~ ~ ~2")):
        return
    c.view("behind")
    c.look(0, 5)

    def blow(throw, label):
        """What one blow took, and how far it sent him."""
        c.op("tp @e[type=minecraft:husk,distance=..20,limit=1] ~ ~ ~2")
        c.until(lambda: him(c)["dist"] < 2.3, 5)
        was = him(c)
        far = [0]

        def once(c):
            for _ in range(3):
                throw()
                end = time.time() + 2
                while time.time() < end:
                    foe = him(c)
                    far[0] = max(far[0], foe["pos"][2] - was["pos"][2])
                    time.sleep(.2)
                if him(c)["hp"] < was["hp"]:
                    return
        c.film(label, 3, once)
        return was["hp"] - him(c)["hp"], far[0]
    cut, _ = blow(c.attack, "a sword cut, to compare")

    def kick():
        c.hold("f"); time.sleep(.5); c.use(); time.sleep(.3); c.let_go("f")
    hurt, sent = blow(kick, "a front kick with the sword still in hand: the leg goes out straight and the foot lands on the husk")
    c.check("the kick lands", hurt > 0, f"{hurt:.1f} health, sent {sent:.1f} blocks")
    c.check("and hurts less than the diamond sword's own cut", 0 < hurt < cut, f"kick {hurt:.1f}, cut {cut:.1f}")


# ---- combat mode, dodging, shields

@scene("tab-combat-mode", prs=[4239], needs="A tap of Tab draws the sword and enters combat mode, the next hangs it on the belt and leaves")
def tab_mode(c):
    ready(c, "iron_sword", on=False)
    c.view("behind")
    c.check("Tab goes into combat mode", combat(c, True))
    c.check("the sword stays in hand", "iron_sword" in c.state().get("hand", ""), c.state().get("hand"))
    c.film("combat mode: a fighting stance with the sword up, and its marks on the screen", 2)
    c.check("Tab again goes out of it", combat(c, False))
    c.check("the hand is empty", c.until(lambda: not c.state().get("hand"), 5), c.state().get("hand"))
    c.check("and it went to the belt, not the bag", not any("iron_sword" in b for b in c.state().get("bag", [])), c.state().get("bag"))
    c.film("out of combat mode: bare hands, a relaxed stance, the sword hanging on the body", 3)
    c.film("one tap of Tab: the sword comes back to hand and the stance with it", 3, lambda c: combat(c, True))
    c.check("the sword is back in hand", c.until(lambda: "iron_sword" in c.state().get("hand", ""), 5), c.state().get("hand"))


@scene("dodge-dash-roll", prs=[4163, 3700], needs="Left Alt steps back with no key held, steps the way you go, dashes in the air, and held goes on into a roll")
def dodge(c):
    ready(c)
    c.op("gamemode survival @s")
    c.view("behind")
    at = lambda: c.state()["pos"]

    def moved(do, label, seconds=3):
        was = at()
        c.film(label, seconds, lambda c: do())
        now = at()
        time.sleep(1)
        return now[0] - was[0], now[2] - was[2]
    try:
        x, z = moved(lambda: tap(c, ALT), "Alt alone: a quick step straight back, still facing ahead")
        c.check("Alt with no way held steps back, about 2.6 blocks", -4 < z < -1.5, f"{z:.1f} along, {x:.1f} across")

        def left():
            c.hold("key.left"); tap(c, ALT); c.let_go("key.left")
        x, _ = moved(left, "Alt with left held: a quick step to the left")
        # (walking left would take you there too, so the step's own way is asked as well)
        c.check("Alt with left held steps left", x > 1.5 and float(peek("DodgeClient", "wayX")) > .9, f"{x:.1f} blocks")

        c.op("effect give @s minecraft:slow_falling 15 0 true")
        c.op("tp @s ~ ~8 ~")
        c.until(lambda: not c.state()["ground"], 5)
        x, z = moved(lambda: tap(c, ALT), "Alt in the air: a dash forward through the air", 2)
        c.check("Alt in the air dashes ahead", z > 1.2, f"{z:.1f} blocks")
        c.op("effect clear @s minecraft:slow_falling")
        c.until(lambda: c.state()["ground"], 15)
        heal(c)
        time.sleep(3)

        x, z = moved(lambda: c.key(ALT, 600), "Alt held: the step back goes on into a roll along the ground", 4)
        c.check("held, it goes further than a step", z < -3.3, f"{z:.1f} blocks, then {c.state().get('pose')}")
    finally:
        c.let_go(ALT); c.let_go("key.left")
        c.op("gamemode creative @s")


@scene("shield-face", prs=[4237], needs="F raises the shield, it stops an arrow that strikes its face, and not one from behind")
def shield_face(c):
    ready(c, "iron_sword", "shield")
    c.op("gamemode survival @s")
    c.view("behind")

    def struck(side):
        """Shot at from the front (1) or the back (-1): the health it took."""
        was = health(c)
        c.op(f"summon minecraft:arrow ~ ~1.3 ~{6 * side} {{Motion:[0.0d,0.0d,{-2 * side}.0d],damage:2.0d}}")
        c.until(lambda: health(c) < was - .5, 3, .2)
        took = was - health(c)
        heal(c)
        time.sleep(.6)
        return took
    try:
        c.hold("f")
        time.sleep(1.5)
        took = []
        c.film("the shield up in front: three arrows fly in from ahead and stop on it", 8, lambda c: took.extend(struck(1) for _ in range(3)))
        c.check("arrows on the shield's face do nothing", max(took) < .5, took)
        back = []
        c.film("the shield still up in front: an arrow from behind hits the back", 4, lambda c: back.append(struck(-1)))
        c.check("an arrow from behind gets past it", back[0] >= .5, back)
        c.let_go("f")
        time.sleep(1)
        c.check("and so does one from ahead with the shield down", struck(1) >= .5)
    finally:
        c.let_go("f")
        c.op("gamemode creative @s")


# ---- a web slinger's air pull

@scene("web-air-pull", prs=[4595], needs="Yanked up to a web slinger in mid-air, a foe arrives and stops in front of them to be hit")
def air_pull(c):
    ready(c)
    c.op("power set @s web")
    c.op("power level @s 4")
    c.op("power ready @s")
    c.calm()
    if not c.check("a husk on the ground", husk(c, "~ ~ ~8")):
        return
    ground = him(c)["pos"][1]
    c.view("behind")
    # (next to no weight, so there is time in the air on a slow machine)
    c.op("attribute @s minecraft:gravity base set 0.001")
    c.op("tp @s ~ ~10 ~")
    c.until(lambda: c.state()["pos"][1] > ground + 8, 5)
    near, hits = [], []

    def pull(c):
        c.look_at(him(c))
        time.sleep(.3)
        c.key("b")
        end = time.time() + 3
        while time.time() < end:
            foe = him(c)
            if foe["pos"][1] > ground + 3:
                near.append(foe["dist"])
                if foe["dist"] < 3.5:
                    was = foe["hp"]
                    c.look_at(foe); c.attack()
                    hits.append(was - (c.until(lambda: him(c)["hp"] < was and him(c), .8, .1) or foe)["hp"])
            time.sleep(.1)
    try:
        c.film("the web pulls the husk up off the floor; it stops in front of the slinger and hangs there while it is punched", 6, pull)
    finally:
        c.op("attribute @s minecraft:gravity base set 0.08")
    c.check("the husk is brought up within reach", near and min(near) < 3.5, [round(n, 1) for n in near][:12])
    c.check("it stays there rather than sailing past", len([n for n in near if n < 4]) >= 2, len(near))
    c.check("and can be hit in the air", any(h > 0 for h in hits), [round(h, 1) for h in hits])
    c.op("power clear @s")


# ---- takedowns the spot makes, and things brought down

@scene("takedown-over-the-wall", prs=[4621], needs="Crouched behind a low wall, a held Shift + left click drags someone over it and kills them")
def over_the_wall(c):
    ready(c, on=False)
    c.op("fill ~-3 ~ ~1 ~3 ~ ~1 minecraft:stone_bricks")
    if not c.check("a husk beyond the wall, its back turned", husk(c, "~ ~ ~2", turned=0, hp=20)):
        return
    wall = c.state()["pos"][2] + .5
    c.view("behind")
    nearest = [99]

    def drag(c):
        c.hold("key.sneak")
        c.look_at(him(c))
        time.sleep(1)
        crew.call("mouse", button="left", action="down")
        end = time.time() + 9
        while time.time() < end:
            foe = him(c)
            if not foe:
                break
            nearest[0] = min(nearest[0], foe["pos"][2])
            time.sleep(.15)
    try:
        c.film("crouched behind the wall, both hands reach over, haul the husk across the top and finish it on this side", 9, drag)
    finally:
        crew.call("mouse", button="left", action="up")
        c.let_go("key.sneak")
    c.check("it came over the wall", nearest[0] < wall + .8, f"{nearest[0] - wall:.1f} blocks beyond the wall's near face")
    c.check("and it is dead", c.until(lambda: not him(c), 6), him(c))


@scene("takedown-stuck-to-the-wall", prs=[4621], needs="From an edge, a web slinger hauls up whoever is below and leaves them stuck to the wall under it, alive")
def stuck_to_wall(c):
    ready(c, on=False)
    c.op("power set @s web")
    c.op("power level @s 4")
    c.calm()
    if not c.check("a husk below, its back turned", husk(c, "~ ~ ~3", turned=0, hp=20)):
        return
    # (the player first, well over it, or the blocks would push him out)
    x, y, z = c.centre
    floor, edge = y + 1, z + 1
    c.op(f"tp @s {x} {y + 7} {z} 0 0")
    c.op(f"fill {x - 3} {y + 1} {z - 5} {x + 3} {y + 4} {z} minecraft:stone_bricks")
    c.until(lambda: c.state()["ground"] and c.state()["pos"][1] > floor + 3.5, 8)
    c.view("front")

    def haul(c):
        c.hold("key.sneak")
        c.look_at(him(c))
        time.sleep(1)
        c.use(1800)
    try:
        c.film("the slinger at the edge throws a web down, hauls the husk up and sticks it flat to the wall under his feet", 9, haul)
    finally:
        c.let_go("key.sneak")
    foe = him(c)
    c.check("the husk is up on the wall's face, off the floor", foe and foe["pos"][1] > floor + .8 and abs(foe["pos"][2] - edge) < .9, foe)
    c.check("and alive", foe)
    c.view("first")
    c.op("tp @s ~ ~-4 ~5 180 -10")
    c.until(lambda: c.state()["pos"][1] < floor + 1, 5)
    c.film("from below: the husk hangs webbed to the bricks, its feet off the ground", 3)
    c.op("power clear @s")


@scene("brought-down-on-them", prs=[4621], needs="A web yank brings a pile of barrels down on whoever is under it, and an arrow drops a hanging bell")
def brought_down(c):
    ready(c, on=False)
    c.op("power set @s web")
    c.op("power level @s 4")
    c.op("power ready @s")
    c.calm()
    c.op("fill ~-1 ~4 ~9 ~1 ~4 ~10 minecraft:stone_bricks")
    c.op("fill ~-1 ~5 ~9 ~1 ~6 ~9 minecraft:barrel")
    if not c.check("a husk under the barrels", husk(c, "~ ~ ~8")):
        return
    c.view("behind")
    x, y, z = c.state()["pos"]
    was = him(c)["hp"]

    def yank(c):
        for _ in range(3):
            c.look_at((x, y + 5.5, z + 9))
            time.sleep(.5)
            c.key("b")
            if c.until(lambda: him(c)["hp"] < was, 4):
                return
    c.film("a web catches the barrels on the ledge; the whole pile slides off and comes down on the husk, which is knocked flat", 7, yank)
    c.check("the barrels hurt whoever was under them", him(c)["hp"] < was - 4, f"{was} to {him(c)['hp']}")

    c.op("power clear @s")
    c.op("kill @e[type=minecraft:husk,distance=..30]")
    c.until(lambda: not him(c), 6)
    c.op("fill ~ ~5 ~-8 ~ ~6 ~-8 minecraft:iron_chain")
    c.op("setblock ~ ~7 ~-8 minecraft:stone_bricks")
    c.op("setblock ~ ~4 ~-8 minecraft:bell[attachment=ceiling]")
    c.op("item replace entity @s weapon.mainhand with minecraft:bow")
    c.op("item replace entity @s inventory.0 with minecraft:arrow 16")
    if not c.check("a husk under the bell", husk(c, "~ ~ ~-8", turned=0)):
        return
    before = him(c)["hp"]

    def shoot(c):
        for _ in range(4):
            c.look_at((x, y + 4.7, z - 8))
            time.sleep(.5)
            c.use(1800)
            if c.until(lambda: him(c)["hp"] < before - 12, 3):
                return
    c.film("an arrow strikes the hanging bell; it falls off its chain onto the husk under it", 8, shoot)
    c.check("the bell came down on it, far harder than an arrow", him(c)["hp"] < before - 12, f"{before} to {him(c)['hp']}")


# ---- the wall stab

@scene("wall-stab", prs=[3612], needs="Falling beside a wall, a held right click drives the sword into it and grinds you slowly down unhurt")
def wall_stab(c):
    ready(c, "iron_sword", on=False)
    c.op("fill ~-3 ~ ~1 ~3 ~22 ~1 minecraft:stone_bricks")
    c.op("gamemode survival @s")
    c.view("behind")
    floor = c.state()["pos"][1]

    def fall(c):
        """Dropped from 12 up: seconds in the air, health lost."""
        was = health(c)
        c.op("tp @s ~ ~12 ~")
        c.until(lambda: c.state()["pos"][1] > floor + 5, 5, .1)
        t = time.time()
        c.until(lambda: c.state()["ground"] and c.state()["pos"][1] < floor + 1, 25, .1)
        took = time.time() - t
        time.sleep(.5)
        return took, was - health(c)
    out = []
    try:
        crew.call("mouse", button="right", action="down")
        c.film("the sword is driven into the wall overhead and both hands hang from it, grinding slowly down with chips flying", 9, lambda c: out.append(fall(c)))
    finally:
        crew.call("mouse", button="right", action="up")
    slow, hurt = out[0]
    worn = c.op("data get entity @s SelectedItem")
    c.check("no hurt from the fall", hurt < .5, f"{hurt:.1f} health")
    c.check("the wall wore the blade", "minecraft:damage" in worn, worn)
    # (the plain fall last: it may break a leg, and then nobody stabs walls)
    quick, hurt = fall(c)
    c.check("the same fall without it is quick and hurts", hurt > 1 and quick < slow - 2, f"{slow:.1f}s with the blade, {quick:.1f}s without, {hurt:.1f} health")
    c.op("gamemode creative @s")


# ---- the Living Blade

@scene("living-blade", prs=[4522], needs="Held up, the Living Blade drinks its holder down to half a heart and wakes; a full held blow then throws a black cut through everyone in line")
def living_blade(c):
    ready(c, on=False)
    c.op("item replace entity @s weapon.mainhand with jaymospowers:living_blade")
    c.until(lambda: "living_blade" in c.state().get("hand", ""), 5)
    husk(c, "~ ~ ~7")
    husk(c, "~ ~ ~11")
    if not c.check("two husks in a row, far out of a sword's reach", c.until(lambda: len(c.near("husk")) == 2, 8)):
        return
    c.op("gamemode survival @s")
    c.view("front")
    c.look(0, 0)
    awake = lambda: "living_blade_awake" in c.op("data get entity @s SelectedItem")
    low = [20]

    def feed(c):
        end = time.time() + 30
        while time.time() < end and not awake():
            low[0] = min(low[0], health(c))
            time.sleep(.3)
    try:
        crew.call("mouse", button="right", action="down")
        c.film("the blade held up drinks red wisps from him, heart by heart, then wakes with a red and black burst", 8, feed)
        c.check("it woke", awake())
        c.check("it drank him low and left him alive", low[0] < 6 and health(c) > 0, f"down to {low[0]}, now {health(c)}")
    finally:
        crew.call("mouse", button="right", action="up")
    c.op("gamemode creative @s")
    combat(c)
    c.view("behind")
    before = {h["id"]: h["hp"] for h in c.near("husk")}
    hurt = lambda: [h["id"] for h in c.near("husk") if h["hp"] < before.get(h["id"], 0)]

    def cut(c):
        for _ in range(3):
            c.look(0, 0)
            c.attack(3000)
            if c.until(lambda: len(hurt()) == 2, 4):
                return
    c.film("a blow held to the full: a black crescent edged in red flies out of the sword and passes through both husks", 7, cut)
    c.check("the cut went through both", len(hurt()) == 2, {h["id"]: h["hp"] for h in c.near("husk")})

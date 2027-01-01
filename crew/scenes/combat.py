"""The fight: fists, guards, kicks, dodges, shields, air pulls, takedowns, things brought down on people, the wall stab."""
import functools
import math
import re
import threading
import time

from scene import *

ALT, TAB = "key.keyboard.left.alt", "key.keyboard.tab"


# ---- helpers

def turn(c, yaw, pitch=0):
    """Turns the player. Seen from outside, the over-the-shoulder camera (Shoulder Surfing) keeps a look of its own and turns
    the player back to it every tick, so there the server turns him: that takes the camera along. True once he looks that way."""
    yaw = (yaw + 180) % 360 - 180

    def there(off=3):
        a = c.state()["look"]
        return abs((a[0] - yaw + 180) % 360 - 180) < off and abs(a[1] - pitch) < off
    if there(.5):
        return True
    if crew.call("camera").get("camera") == "FIRST_PERSON":
        c.look(yaw, pitch)
    else:
        c.op(f"tp @s ~ ~ ~ {yaw:.2f} {pitch:.2f}")
    if c.until(there, 2, .05):
        return True
    c.note(f"he was turned to {yaw:.0f}, {pitch:.0f} and looks {c.state().get('look')}")
    return False


def aim(c, at):
    """Turns the player to one from near(), or to (x, y, z)."""
    if isinstance(at, dict):
        at = at["pos"][0], at["pos"][1] + 1, at["pos"][2]
    s = c.state()
    x, y, z = (b - a for a, b in zip(s["pos"], at))
    y -= 1.27 if s.get("pose") == "CROUCHING" else 1.62
    return turn(c, math.degrees(math.atan2(-x, z)), -math.degrees(math.atan2(y, math.hypot(x, z))))


def front(c):
    """The view from the front: it has a key of its own, and F5 never gets there."""
    for _ in range(3):
        if crew.call("camera").get("camera") == "THIRD_PERSON_FRONT":
            return
        c.key("key.jaymospowers.front_camera")
        time.sleep(.4)
    c.note("the view from the front never came")


def most(c):
    return float(c.state().get("health", "0/0").split("/")[1])


def hearts(c):
    """Ten hearts, whatever he was born as and has eaten: with the half heart some start on, no blow could be told from another."""
    had = most(c)
    c.op("attribute @s minecraft:max_health base set 60")
    c.until(lambda: most(c) > 30, 5, .2)
    c.op(f"attribute @s minecraft:max_health base set {80 - most(c):.1f}")
    if not c.until(lambda: abs(most(c) - 20) < .6, 5, .2):
        c.note(f"his hearts would not come to ten: {c.state().get('health')}")
    if had < 19.5:
        c.note(f"he came with {had / 2:.1f} hearts at the most; played with ten")
    heal(c)


def whole(play):
    """What a scene here changed in the player's body is put back, however it ended."""
    @functools.wraps(play)
    def scene_of_its_own(c):
        try:
            play(c)
        finally:
            for button in ("left", "right"):
                crew.call("mouse", button=button, action="up")
            for command in ("attribute @s minecraft:max_health base set 20", "attribute @s minecraft:gravity base set 0.08", "gamemode creative @s"):
                c.op(command)
    return scene_of_its_own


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
    if not c.until(lambda: c.state().get("light", 0) >= 14, 20):
        c.note("the floor is still dark: the film will be too")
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
    hearts(c)
    turn(c, 0)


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
    """Whole again, wounds and all (an open one goes on bleeding)."""
    c.op("wounds heal @s")
    c.op("effect give @s minecraft:instant_health 1 3 true")
    if not c.until(lambda: health(c) >= most(c) - .5, 6, .2):
        c.note(f"he would not heal: {c.state().get('health')}")


def lost(c, seconds):
    """Health lost over some seconds facing the husk: every drop counted, so healing between blows hides nothing."""
    total, was, end = 0, health(c), time.time() + seconds
    while time.time() < end:
        foe = him(c)
        if foe:
            aim(c, foe)
        now = health(c)
        total += max(0, was - now)
        was = now
        time.sleep(.2)
    return total


# ---- bare hands

@scene("fists-uppercut", prs=[4346, 4348, 4360], needs="A bare-handed string is slow enough to see, ends in an uppercut, and the arms come down two seconds after it")
@whole
def fists(c):
    ready(c)
    if not c.check("a husk to box with", husk(c, "~ ~ ~2")):
        return
    c.view("behind")
    # (a Warrior-born's arm is weaker than another's, so his own number is the measure, not the game's 1)
    arm = float(re.findall(r"\d+(?:\.\d+)?", c.op("attribute @s minecraft:attack_damage get"))[-1])
    floor = him(c)["pos"][1]
    took, high = [], [0]

    def strings(c):
        for _ in range(8):
            foe, me = him(c), c.state()["pos"]
            if not foe:
                return
            # (punches drive him off: back in front before the next, or it meets the air)
            if abs(foe["pos"][0] - me[0]) > .5 or not 1.2 < foe["pos"][2] - me[2] < 2.4:
                c.op("tp @e[type=minecraft:husk,distance=..20,limit=1] ~ ~ ~1.9")
            turn(c, 0, 5)
            was, end = foe["hp"], time.time() + .5
            c.attack()
            while time.time() < end:
                foe = him(c) or foe
                high[0] = max(high[0], foe["pos"][1] - floor)
                time.sleep(.05)
            took.append(was - foe["hp"])
    c.film("bare-handed punches, wind-up and swing both seen; every fourth blow is an uppercut, from low to high", 9, strings)
    landed = [t for t in took if t > 0]
    c.check("most of eight punches land", len(landed) >= 5, [round(t, 2) for t in took])
    c.check("and each hurts more than the game's own bare punch from the same arm", landed and sum(landed) / len(landed) > arm * 1.15,
            f"{sum(landed) / max(1, len(landed)):.2f} a punch, the game's own {arm:.2f}")
    c.check("an uppercut takes him off his feet", high[0] > .25, f"{high[0]:.2f} blocks up")
    c.attack()
    c.film("one last punch, then the fists drop to an ordinary stance about two seconds later, body and legs together", 5)
    c.check("combat mode is still on with the arms down", fighting())


@scene("fist-guards", prs=[4545, 4346], needs="Blocking with bare fists stops blows, and none of its three heights covers your own view")
@whole
def fist_guards(c):
    ready(c)
    c.hud(True)
    c.view("first")

    def straight():
        """A step ahead: standing still, the body may be left facing some way off the look."""
        c.key("key.forward", 250)
        time.sleep(.5)

    def guard(stance):
        # (a notch too soon after the last is not taken: so one a second, till it is there)
        for _ in range(8):
            now = peek("GuardClient", "stance")
            if now == stance:
                return True
            crew.call("scroll", by=1 if stance == "HIGH" or now == "LOW" else -1)
            time.sleep(1)
        return peek("GuardClient", "stance") == stance
    try:
        straight()
        c.hold("f")
        c.check("F raises the fists at the middle height", c.until(lambda: peek("GuardClient", "held") == "true" and peek("GuardClient", "stance") == "MIDDLE", 5), peek("GuardClient", "stance"))
        c.film("middle guard from your own eyes: the off hand held out ahead, under the crosshair, the middle of the view clear", 2)
        c.check("the wheel takes the guard to high", guard("HIGH"), peek("GuardClient", "stance"))
        c.film("high guard: a forearm up on either side with a clear slot between them", 2)
        turn(c, 40)
        c.film("the high guard after looking round on the spot, the feet left behind: still a forearm either side and a clear slot", 2)
        turn(c, -40)
        c.film("and looked round the other way: the same", 2)
        turn(c, 0)
        straight()
        c.check("the wheel takes the guard to low", guard("LOW"), peek("GuardClient", "stance"))
        c.film("low guard: one forearm along the bottom of the view, all the rest clear", 2)
        # (a husk's arms come in at the height the middle guard meets)
        c.check("and back to the middle", guard("MIDDLE"), peek("GuardClient", "stance"))
        c.let_go("f")
        if not c.check("a husk to block", husk(c, "~ ~ ~4", speed=.23)):
            return
        c.op("gamemode survival @s")

        def stood_to(seconds):
            """Ten hearts, the husk two blocks ahead again: what it took off him in that time."""
            heal(c)
            c.op("tp @e[type=minecraft:husk,distance=..30,limit=1] ~ ~ ~2")
            return lost(c, seconds)
        took = []
        c.hold("f")
        time.sleep(1)
        c.film("the husk's blows land on the raised forearms", 10, lambda c: took.append(stood_to(9)))
        c.let_go("f")
        time.sleep(.5)
        c.film("the same husk with the arms down: its blows land on him", 10, lambda c: took.append(stood_to(9)))
        c.check("with no guard up the husk hurts", took[1] >= 1.5, f"{took[1]:.1f} health in 9 seconds")
        c.check("and with the guard up no more than half as much", took[0] <= took[1] / 2, f"{took[0]:.1f} guarded, {took[1]:.1f} open")
    finally:
        c.let_go("f")


@scene("front-kick", prs=[4348], needs="F + right click is a front kick, with a sword in hand too, and it hurts as a foot does and not as the sword")
@whole
def front_kick(c):
    ready(c, "diamond_sword")
    if not c.check("a husk to kick", husk(c, "~ ~ ~2")):
        return
    c.view("behind")
    turn(c, 0, 5)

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
@whole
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
@whole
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
@whole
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
@whole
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
    near, hits, aimed = [], [], []

    def pull(c):
        aimed.append(aim(c, him(c)))
        time.sleep(.3)
        c.key("b")
        end = time.time() + 3
        while time.time() < end:
            foe = him(c)
            if foe["pos"][1] > ground + 3:
                near.append(foe["dist"])
                if foe["dist"] < 3.5:
                    was = foe["hp"]
                    aim(c, foe); c.attack()
                    hits.append(was - (c.until(lambda: him(c)["hp"] < was and him(c), .8, .1) or foe)["hp"])
            time.sleep(.1)
    try:
        c.film("the web pulls the husk up off the floor; it stops in front of the slinger and hangs there while it is punched", 6, pull)
    finally:
        c.op("attribute @s minecraft:gravity base set 0.08")
    c.check("he looked down at it", aimed and aimed[0], c.state().get("look"))
    c.check("the husk is brought up within reach", near and min(near) < 3.5, [round(n, 1) for n in near][:12])
    c.check("it stays there rather than sailing past", len([n for n in near if n < 4]) >= 2, len(near))
    c.check("and can be hit in the air", any(h > 0 for h in hits), [round(h, 1) for h in hits])
    c.op("power clear @s")


# ---- takedowns the spot makes, and things brought down

@scene("takedown-over-the-wall", prs=[4621], needs="Crouched behind a low wall, a held Shift + left click drags someone over it and kills them")
@whole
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
        aim(c, him(c))
        time.sleep(1)
        crew.call("mouse", button="left", action="down")
        end = time.time() + 9
        while time.time() < end:
            # (dead too: the two act it out where they stood, and the body is laid where it fell only at the last)
            for foe in c.near("husk"):
                nearest[0] = min(nearest[0], foe["pos"][2])
            time.sleep(.15)
    try:
        c.film("crouched behind the wall, both hands reach over, haul the husk across the top and finish it on this side", 9, drag)
    finally:
        crew.call("mouse", button="left", action="up")
        c.let_go("key.sneak")
    c.check("it came over the wall", nearest[0] < wall, f"{nearest[0] - wall:.1f} blocks beyond the wall's near face")
    c.check("and it is dead", c.until(lambda: not him(c), 6), him(c))


@scene("takedown-stuck-to-the-wall", prs=[4621], needs="From an edge, a web slinger hauls up whoever is below and leaves them stuck to the wall under it, alive")
@whole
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
    c.view("first")      # (the takedown has its own camera)

    def haul(c):
        c.hold("key.sneak")
        aim(c, him(c))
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
@whole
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
    at = lambda dx, dy, dz: f"{math.floor(x) + dx} {math.floor(y + .1) + dy} {math.floor(z) + dz}"
    still = lambda block, *d: "passed" in c.op(f"execute if block {at(*d)} {block}")
    c.check("the barrels are up there", still("minecraft:barrel", 0, 5, 9))
    was = him(c)["hp"]

    def yank(c):
        for _ in range(3):
            aim(c, (x, y + 5.6, z + 8.6))
            time.sleep(.5)
            c.key("b")
            if c.until(lambda: him(c)["hp"] < was, 4):
                return
    c.film("a web catches the barrels on the ledge; the whole pile slides off and comes down on the husk, which is knocked flat", 7, yank)
    c.check("the yank took the pile off its ledge", not still("minecraft:barrel", 0, 5, 9))
    c.check("the barrels hurt whoever was under them", him(c)["hp"] < was - 4, f"{was} to {him(c)['hp']}")

    c.op("power clear @s")
    # (off the floor first: its body would lie in the way of the bow's right click, which searches it)
    c.op("tp @e[type=minecraft:husk,distance=..30] ~ ~-60 ~")
    c.op("kill @e[type=minecraft:husk,distance=..90]")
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
            aim(c, (x, y + 4.8, z - 8))
            time.sleep(.5)
            c.use(1800)
            if c.until(lambda: him(c)["hp"] < before - 12, 3):
                return
    c.film("an arrow strikes the hanging bell; it falls off its chain onto the husk under it", 8, shoot)
    c.check("the arrow brought the bell down", not still("minecraft:bell", 0, 4, -8))
    c.check("the bell came down on it, far harder than an arrow", him(c)["hp"] < before - 12, f"{before} to {him(c)['hp']}")


# ---- the wall stab

@scene("wall-stab", prs=[3612], needs="Falling beside a wall, a held right click drives the sword into it and grinds you slowly down unhurt")
@whole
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

        def down():
            held.add(stab())
            return c.state()["ground"] and c.state()["pos"][1] < floor + 1
        c.until(down, 25, .1)
        took = time.time() - t
        time.sleep(.5)
        return took, was - health(c)
    stab = lambda: c.peek("com.jaymospowers.client.freerun.WeaponStabClient", "wall")
    out, held = [], set()
    c.check("the wall is at his nose", "passed" in c.op("execute if block ~ ~1 ~1 minecraft:stone_bricks") and turn(c, 0), c.state().get("look"))
    try:
        crew.call("mouse", button="right", action="down")
        c.film("the sword is driven into the wall overhead and both hands hang from it, grinding slowly down with chips flying", 9, lambda c: out.append(fall(c)))
    finally:
        crew.call("mouse", button="right", action="up")
    slow, hurt = out[0]
    worn = c.op("data get entity @s SelectedItem")
    c.check("the blade went into the wall ahead", "south" in held, sorted(map(str, held)))
    c.check("no hurt from the fall", hurt < .5, f"{hurt:.1f} health")
    c.check("the wall wore the blade", "minecraft:damage" in worn, worn)
    # (the plain fall last: it may break a leg, and then nobody stabs walls)
    heal(c)
    quick, hurt = fall(c)
    c.check("the same fall without it is quick and hurts", hurt > 1 and quick < slow - 2, f"{slow:.1f}s with the blade, {quick:.1f}s without, {hurt:.1f} health")
    c.op("gamemode creative @s")


# ---- the Living Blade

@scene("living-blade", prs=[4522], needs="Held up, the Living Blade drinks its holder down to half a heart and wakes; a full held blow then throws a black cut through everyone in line")
@whole
def living_blade(c):
    ready(c, on=False)
    c.op("item replace entity @s weapon.mainhand with jaymospowers:living_blade")
    c.until(lambda: "living_blade" in c.state().get("hand", ""), 5)
    husk(c, "~ ~ ~7")
    husk(c, "~ ~ ~11")
    if not c.check("two husks in a row, far out of a sword's reach", c.until(lambda: len(c.near("husk")) == 2, 8)):
        return
    c.op("gamemode survival @s")
    front(c)
    turn(c, 0)
    awake = lambda: "living_blade_awake" in c.op("data get entity @s SelectedItem")
    low, full = [20], health(c)

    def feed(c):
        end = time.time() + 30
        while time.time() < end and not awake():
            low[0] = min(low[0], health(c))
            time.sleep(.15)
        low[0] = min(low[0], health(c))
    try:
        crew.call("mouse", button="right", action="down")
        c.film("the blade held up drinks red wisps from him, heart by heart, then wakes with a red and black burst", 8, feed)
        c.check("it woke", awake())
        c.check("it drank him down to half a heart and left him alive", full > 15 and low[0] <= 1.5 and health(c) > 0, f"from {full} down to {low[0]}, now {health(c)}")
    finally:
        crew.call("mouse", button="right", action="up")
    c.op("gamemode creative @s")
    combat(c)
    c.view("behind")
    before = {h["id"]: h["hp"] for h in c.near("husk")}
    hurt = lambda: [h["id"] for h in c.near("husk") if h["hp"] < before.get(h["id"], 0)]

    def cut(c):
        for _ in range(3):
            turn(c, 0)
            c.attack(3000)
            if c.until(lambda: len(hurt()) == 2, 4):
                return
    c.film("a blow held to the full: a black crescent edged in red flies out of the sword and passes through both husks", 7, cut)
    c.check("the cut went through both", len(hurt()) == 2, {h["id"]: h["hp"] for h in c.near("husk")})

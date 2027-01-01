"""Creatures, mounts and what is done to them: changes whose notes say they were never played."""
import math
import re
import time

import crew
from scene import *
from beasts import alone, blink, fighter, found, left, life, number, one, rest, riding
from screens import WHEEL, BELT_KEY, click, held_by, line, on_screen, point, showing, shows

ATTACHED = '"fabric:attachments"'


# ---- what the scenes share
def who(tag):
    return f"@e[tag={tag},limit=1,sort=nearest]"


def data(c, tag, path):
    """What /data get says of it, or "" when it has no such thing."""
    said = c.op(f"data get entity {who(tag)} {path}")
    return said.split("data: ", 1)[1].strip() if "data: " in said else ""


def spot(c, tag):
    """Where the tagged one is (x, y, z), or None."""
    nums = re.findall(r"-?\d+\.\d+", data(c, tag, "Pos"))
    return tuple(float(n) for n in nums[:3]) if len(nums) >= 3 else None


def body(c, tag):
    """Its health now, or None when it is gone."""
    return number(c.op(f"data get entity {who(tag)} Health"))


def worth(c, tag, attribute):
    """One of its attributes, all told."""
    said = re.search(r"is (-?[\d.]+)", c.op(f"attribute {who(tag)} minecraft:{attribute} get"))
    return float(said[1]) if said else None


def tagged(c, tag, seconds=10):
    """Waits until it is there."""
    return c.until(lambda: spot(c, tag), seconds, .3)


def put(c, kind, tag, x, z, nbt="", y=0, turned=180):
    """One creature on the floor at x, z from the player, facing him (180) or away (0), tagged."""
    c.op(f'summon {kind} ~{x} ~{y} ~{z} {{PersistenceRequired:1b,Tags:["{tag}"],Rotation:[{turned}f,0f]{"," + nbt if nbt else ""}}}')
    return tagged(c, tag)


def gaze(c, tag, up=1.0):
    """Looks at it where it is now."""
    at = spot(c, tag)
    if at:
        c.look_at((at[0], at[1] + up, at[2]))
    return at


def night(c, lit=True):
    """A stage at midnight, for what the sun burns, lit from the floor so that it can be filmed."""
    c.stage(time_of_day="midnight")
    x, y, z = c.centre
    c.op("effect give @s minecraft:night_vision 900 0 true")
    if lit:
        for dx in range(-12, 13, 4):
            for dz in range(-4, 17, 4):
                c.op(f"setblock {x + dx} {y} {z + dz} minecraft:sea_lantern")


def away(a, b):
    return math.dist(a, b) if a and b else 999.0


def unseen(c, tag="crew"):
    """Only what the scene made is left: the dark brings others."""
    c.op(f"kill @e[type=!minecraft:player,type=!minecraft:item,tag=!{tag},distance=..70]")


# ---- the dead
@scene("risen-bodies", prs=[4139, 3302],
       needs="Gravebound, Starveling and Fallen Soldier: each egg gives its own body and name, and the coffin lid stops three blows from behind")
def risen_bodies(c):
    night(c)
    x, y, z = c.centre
    c.view("first")
    kinds = [("gravebound", "Gravebound", 1), ("starveling", "Starveling", 2), ("fallen_soldier", "Fallen Soldier", 3)]
    names = {}
    for i, (egg, name, number_) in enumerate(kinds):
        c.op(f"item replace entity @s weapon.mainhand with jaymoskingdoms:{egg}_spawn_egg")
        c.look_at((x - 2 + 2 * i, y + 1, z + 3))
        time.sleep(.5)
        c.use()
        c.until(lambda: "passed" in c.op("execute if entity @e[type=minecraft:zombie,tag=!crew,distance=..12]"), 8, .3)
        new = "@e[type=minecraft:zombie,tag=!crew,sort=nearest,limit=1,distance=..12]"
        c.op(f"tag {new} add crew_{egg}")
        c.op(f"tag {who('crew_' + egg)} add crew")
        c.op(f"data merge entity {who('crew_' + egg)} {{NoAI:1b,PersistenceRequired:1b,Rotation:[180f,0f]}}")
        c.op(f"tp {who('crew_' + egg)} {x - 3 + 3 * i} {y + 1} {z + 5} 180 0")
        worn = data(c, "crew_" + egg, f'{ATTACHED}."jaymoskingdoms:risen_body"')
        c.check(f"the {name} egg raises one with that body", worn == str(number_), worn or "no body on it")
        at = spot(c, "crew_" + egg)
        names[name] = [n["name"] for n in c.near("zombie", 30) if at and away(n["pos"], at) < 1.5]
    c.check("each has its own name, not Zombie", all(name in "".join(names[name]) for name in names), names)
    unseen(c)
    c.op("item replace entity @s weapon.mainhand with minecraft:air")
    c.op("summon minecraft:husk ~5 ~ ~5 {NoAI:1b,PersistenceRequired:1b,Tags:[\"crew\"],Rotation:[180f,0f]}")
    c.op("summon minecraft:husk ~7 ~ ~5 {NoAI:1b,PersistenceRequired:1b,Tags:[\"crew\"],Rotation:[180f,0f]}")
    c.hud(False)

    def along(c):
        for yaw in range(35, -56, -6):
            c.look(yaw, 4)
            time.sleep(.3)
    c.film("from left to right: a shrouded Gravebound with a coffin lid on its back, a Starveling of bare ribs and long arms, a Fallen Soldier in a rusted helm and torn tabard with half a shield, two husks in torn sand-coloured robes. Broken would be plain green zombies, or black and purple squares", 7, along)
    c.op(f"tp {who('crew_gravebound')} {x} {y + 1} {z + 2.5} 0 0")
    c.op(f"data merge entity {who('crew_gravebound')} {{Rotation:[0f,0f]}}")
    for other in ("crew_starveling", "crew_fallen_soldier"):
        c.op(f"tp {who(other)} {x - 10} {y + 1} {z + 14}")
    c.hud(True)
    c.op("gamemode survival @s")
    c.op("item replace entity @s weapon.mainhand with minecraft:iron_sword")
    full, seen = body(c, "crew_gravebound"), []

    def chop(c):
        for _ in range(4):
            gaze(c, "crew_gravebound", 1.2)
            time.sleep(.3)
            was = (body(c, "crew_gravebound"), data(c, "crew_gravebound", f'{ATTACHED}."jaymoskingdoms:coffin_lid"'))
            c.attack()
            c.until(lambda: (body(c, "crew_gravebound"), data(c, "crew_gravebound", f'{ATTACHED}."jaymoskingdoms:coffin_lid"')) != was, 4, .2)
            seen.append((body(c, "crew_gravebound"), data(c, "crew_gravebound", f'{ATTACHED}."jaymoskingdoms:coffin_lid"')))
            time.sleep(1)
    try:
        c.film("the player cuts at the Gravebound's back: wood splinters off the lid and it takes no harm, at the third blow the lid breaks off, and the fourth one hurts it", 9, chop)
        c.check("the lid takes the first three blows from behind", full and len(seen) == 4 and seen[2][0] == full, seen)
        c.check("the third breaks it off", len(seen) == 4 and seen[2][1].startswith("3"), seen)
        c.check("without the lid the next blow hurts", full and len(seen) == 4 and (seen[3][0] or 0) < full, seen)
    finally:
        rest(c)


@scene("zombie-villagers-at-work", prs=[2760],
       needs="A zombie villager who had one of the kingdoms' jobs wears clothes for it, not the purple-and-black missing texture")
def zombie_villagers(c):
    night(c)
    x, y, z = c.centre
    c.view("first")
    jobs = ["cloudwright", "sky_whaler", "jester", "farrier", "sexton"]
    for i, job in enumerate(jobs):
        c.op(f'summon minecraft:zombie_villager ~{-4 + 2 * i} ~ ~4 {{NoAI:1b,PersistenceRequired:1b,Tags:["crew","crew_{job}"],Rotation:[180f,0f],'
             f'VillagerData:{{profession:"jaymoskingdoms:{job}",level:2,type:"minecraft:plains"}}}}')
    for job in jobs:
        tagged(c, "crew_" + job)
    kept = {job: data(c, "crew_" + job, "VillagerData.profession") for job in jobs}
    c.check("the five keep their jobs as the dead", all(job in kept[job] for job in jobs), kept)
    c.hud(False)

    def along(c):
        for yaw in range(45, -46, -6):
            c.look(yaw, 6)
            time.sleep(.35)
    c.film("five zombie villagers in a row, each green-skinned and in the clothes of a trade (a shepherd's, a fisherman's, a nitwit's smock...). Broken would be purple and black squares over the robe", 7, along)
    c.hud(True)


@scene("quiver-arrows-snap", prs=[4159],
       needs="An arrow shot from a skeleton's quiver breaks as the player goes to take it up; one from a skeleton with no quiver goes into the bag")
def quiver_arrows(c):
    night(c)
    x, y, z = c.centre
    c.view("first")
    arrows = "@e[type=minecraft:arrow,distance=..60]"
    count = lambda: len(c.near("minecraft:arrow", 60))

    def volley(tag, quiver):
        """One of them shoots at the player until an arrow lies on the floor; where it lies."""
        c.op(f"kill {arrows}")
        put(c, "minecraft:skeleton", tag, 0, 10, f'equipment:{{mainhand:{{id:"minecraft:bow"}}}},{ATTACHED}:{{"jaymoskingdoms:skeleton_quiver":{quiver}}}')
        c.op(f"tag {who(tag)} add crew")
        c.step()
        side, end = 4, time.time() + 25
        while time.time() < end:
            c.op(f"tp @s {x + side} {y + 1} {z} 0 0")       # (out of the way of the one in the air)
            side = -side
            time.sleep(1.1)
            if [n for n in c.near("minecraft:arrow", 60) if n["pos"][1] < y + 1.5]:
                break
        c.op("kill @e[type=!minecraft:player,type=!minecraft:item,type=!minecraft:arrow,distance=..70]")
        time.sleep(1)
        return next((n for n in c.near("minecraft:arrow", 60) if n["pos"][1] < y + 1.6), None)

    fighter(c, "minecraft:air")
    try:
        for tag, quiver, has in (("crew_with", "1b", True), ("crew_without", "0b", False)):
            c.op("clear @s minecraft:arrow")
            lies = volley(tag, quiver)
            if not c.check(f"an arrow from the skeleton {'with' if has else 'without'} a quiver lies on the floor", lies, c.near("minecraft:arrow", 60)):
                continue
            before = count()
            ax, _, az = lies["pos"]
            c.op(f"tp @s {ax} {y + 1} {az - 3} 0 30")
            time.sleep(.5)

            def over(c):
                c.look_at((ax, y + 1, az))
                c.hold("key.forward")
                c.until(lambda: count() < before, 4, .1)
                c.let_go("key.forward")
            c.film("the player walks onto an arrow stuck in the floor: " + ("it snaps with a crack and a few splinters, and nothing is picked up" if has else "it is picked up, as any arrow"), 4, over)
            c.check("the arrow is gone from the floor", count() < before, f"{before} before, {count()} after")
            bag = "passed" in c.op("execute if items entity @s container.* minecraft:arrow")
            c.check("nothing of it is in the bag" if has else "it is in the bag", bag != has, c.state().get("bag"))
    finally:
        c.let_go("key.forward")
        rest(c)


# ---- horses
def in_saddle(c):
    """A courser, tame, and the player on its back; True if he is."""
    newest = "@e[type=!minecraft:player,type=!minecraft:item,sort=nearest,limit=1]"
    c.op("kingdom horse courser")
    c.op(f"tag {newest} add crew_mount")
    for _ in range(6):
        c.op(f"tp {who('crew_mount')} ~ ~ ~2 90 0")
        time.sleep(.5)
        gaze(c, "crew_mount")
        time.sleep(.2)
        c.use()
        if c.until(lambda: "Entity" in c.op("data get entity @s RootVehicle"), 4):
            return True
    c.op(f"ride @s mount {who('crew_mount')}")      # (a horse that shies is another scene's matter)
    c.note("the horse shied six times: the player was set in the saddle")
    return c.until(lambda: "Entity" in c.op("data get entity @s RootVehicle"), 5)


@scene("horse-every-gait", prs=[3916, 3557],
       needs="The mouse wheel in the saddle changes how fast the horse goes: halt, walk, trot, canter, gallop, and a double tap of W is the burst on top")
def every_gait(c):
    c.stage()
    x, y, z = c.centre
    ride = "com.jaymoskingdoms.client.equestrian.EquestrianClient"
    c.op(f"fill {x - 2} {y} {z + 24} {x + 2} {y} {z + 60} minecraft:smooth_stone")
    c.op(f"fill {x - 2} {y + 1} {z + 61} {x + 2} {y + 4} {z + 61} minecraft:smooth_stone")
    c.op(f"tp @s {x} {y + 1} {z - 20} 0 0")
    c.view("first")
    if not c.check("the player is in the saddle", in_saddle(c)):
        return
    c.view("behind")
    gait = lambda: str(c.peek(ride, "gait"))
    speeds, burst = {}, []

    def start():
        c.op(f"tp {who('crew_mount')} {x} {y + 1} {z - 20} 0 0")
        c.look(0, 10)
        time.sleep(.7)

    def run(seconds=1.6):
        """Blocks a second once it is up to its pace."""
        time.sleep(1)
        a, t = c.state()["pos"][2], time.time()
        time.sleep(seconds)
        b, t = c.state()["pos"][2], time.time() - t
        return round((b - a) / t, 1)

    def gaits(c):
        for _ in range(5):
            c.scroll(-1); time.sleep(.15)
        for name in ("HALT", "WALK", "TROT", "CANTER", "GALLOP"):
            start()
            c.until(lambda: gait() == name, 2, .2)
            c.hold("key.forward")
            speeds[gait()] = run()
            c.let_go("key.forward")
            c.scroll(1)
            time.sleep(.3)

    def double(c):
        start()
        c.key("key.forward", 80); time.sleep(.1)
        c.hold("key.forward")
        burst.append(str(c.peek(ride, "sprint")))
        burst.append(run())
        burst.append(str(c.peek(ride, "sprint")))
        c.let_go("key.forward")
    try:
        c.film("the same horse at each gait in turn, as the box at the lower right names it: it stands at the halt, then walks, trots, canters and gallops, each plainly faster. Broken would be one speed at all five", 24, gaits)
        c.check("all five gaits come on the mouse wheel", len(speeds) == 5, speeds)
        c.check("at the halt it stands still", abs(speeds.get("HALT", 9)) < .5, speeds)
        order = [speeds.get(g, 0) for g in ("HALT", "WALK", "TROT", "CANTER", "GALLOP")]
        c.check("each gait is faster than the one before", all(b > a + .4 for a, b in zip(order, order[1:])), order)
        c.film("W tapped twice and held: the horse bursts on past its gallop, and the box says Sprint", 5, double)
        c.check("a double tap of W is the burst", "true" in burst, burst)
        c.check("and it is faster than the gallop", len(burst) > 1 and burst[1] > order[4] + .3, (burst, order[4]))
    finally:
        c.let_go("key.forward")
        c.op("ride @s dismount")
        c.view("first")


def around(ring, far, seconds=.4):
    """The pointer goes round the wheel until it lights this one; says whether it did."""
    for a in range(0, 360, 12):
        point(320 + far * math.sin(math.radians(a)), 180 - far * math.cos(math.radians(a)))
        time.sleep(seconds)
        if on_screen("selected") == str(ring):
            return True


@scene("horse-wheel-steps-back", prs=[3120, 3873],
       needs="], Utility, Horse opens the horse's own wheel; ] held again comes straight back to it, and a right click steps out to the ring it came from")
def horse_wheel(c):
    c.stage()
    c.view("first")
    if not c.check("the player is in the saddle", in_saddle(c)):
        return
    c.calm(2)
    did = {}

    def go(c):
        c.hold(BELT_KEY)
        did["wheel"] = shows(c, WHEEL)
        if on_screen("view") != "-1":
            click(320, 100, "right"); time.sleep(.6)
        if around(2, 50):                                # (Utility)
            crew.call("mouse", button="left")
            c.until(lambda: on_screen("view") == "2", 4, .2)
            if around(6, 84) or around(6, 60):           # (Horse)
                did["slot"] = True
                crew.call("mouse", button="left")
        did["horse"] = shows(c, "HorseWheelScreen", 5)
        c.let_go(BELT_KEY)
        time.sleep(1)
    c.film("] held: the wheel, its Utility ring, and Horse on it, which opens the horse's own wheel (Follow, Stay, Ride on, Horses, Handbook...)", 8, go)
    c.check("Horse is on the Utility ring", did.get("slot"), did)
    if not c.check("it opens the horse's wheel", did.get("horse"), showing()):
        c.close(); c.op("ride @s dismount")
        return
    c.close(); time.sleep(.6)

    def back(c):
        c.hold(BELT_KEY)
        did["again"] = shows(c, "HorseWheelScreen", 5)
        time.sleep(.8)
        click(320, 100, "right")
        did["ring"] = shows(c, WHEEL, 5) and on_screen("view")
        time.sleep(1)
    try:
        c.film("] held again opens the horse's wheel at once; a right click in it steps back out to the Utility ring", 5, back)
        c.check("] comes straight back to the horse's wheel", did.get("again"), showing())
        c.check("a right click steps back to the ring it came from", did.get("ring") == "2", did.get("ring") or showing())
    finally:
        c.let_go(BELT_KEY)
        c.close()
        c.op("ride @s dismount")


# ---- bosses
INTRO = "com.jaymoskingdoms.client.films.BossIntroClient"
BARS = "instance.gui.hud.bossOverlay.events"


def bars():
    """Whether a boss's bar stands on the screen."""
    return "=" in held_by("net.minecraft.client.Minecraft", BARS)


@scene("corrupted-champion", prs=[3405, 3867],
       needs="The Graveyard's Corrupted Champion: its entrance film, which Backspace ends, its bar, its blows, and its second shape")
def corrupted_champion(c):
    night(c)
    x, y, z = c.centre
    c.view("first")
    c.op("kingdom bossintro reset")
    fighter(c)
    filming = lambda: str(c.peek(INTRO, "running")) == "true"
    seen = {}

    def enters(c):
        put(c, "graveyard:lich", "crew_lich", 0, 12)
        c.op(f"tag {who('crew_lich')} add crew")
        gaze(c, "crew_lich", 2)
        seen["film"] = c.until(filming, 15, .2)
        time.sleep(3.2)
        seen["still"] = filming()
        c.key("key.jaymospowers.skip_cinematic", 150)
        seen["glide"] = c.until(lambda: int(c.peek(INTRO, "skippedAt")) >= 0 or not filming(), 2, .1)
        seen["over"] = c.until(lambda: not filming(), 2.5, .1)
    try:
        c.film("a tall skeletal champion in tattered robes stands on the floor: black bars close in, the camera flies round it while its name shows, then (Backspace) glides home into the player's eyes well before the roar is over", 7, enters)
        c.check("its entrance film begins on first sight", seen.get("film"), seen)
        c.check("Backspace ends the film half way", seen.get("still") and seen.get("over"), seen)
        c.check("the view is the player's own again", crew.call("camera").get("camera") == "FIRST_PERSON", crew.call("camera"))
        low, bar, foes = [life(c)], [], []

        def fights(c):
            end = time.time() + 20
            while time.time() < end:
                gaze(c, "crew_lich", 2)
                c.attack()
                c.op(f"damage {who('crew_lich')} 5 minecraft:player_attack by @s")
                low.append(life(c)); bar.append(bars())
                foes.extend(n["kind"] for n in c.near("", 40) if n["kind"].startswith("graveyard:"))
                if c.state().get("pose") not in ("STANDING", "CROUCHING"):
                    c.upright()
                time.sleep(.5)
        c.film("the champion casts at the player: fangs, skulls, the fallen it calls up; its bar stands at the top of the screen in the kingdoms' own frame", 20, fights)
        c.check("its bar is on the screen", any(bar), bar)
        c.check("it does harm or calls the dead up", min(low) < low[0] - .5 or any("lich" not in k for k in foes), (low[0], min(low), sorted(set(foes))))
        c.op(f"damage {who('crew_lich')} 5000 minecraft:player_attack by @s")
        phase = lambda: number(c.op(f"data get entity {who('crew_lich')} Phase"))
        c.film("beaten down once, it does not die: it folds in soul fire and rises in its second shape", 8, lambda c: [(gaze(c, "crew_lich", 2), time.sleep(.5)) for _ in range(14)])
        c.check("it goes on to its second shape", (phase() or 0) >= 2, phase())
    finally:
        rest(c)
        c.op("kill @e[type=graveyard:lich,distance=..90]")


@scene("films-set-to-none", prs=[3867],
       needs="Settings, Films: None. A boss's entrance film is left out then, and plays again with Films back on All")
def films_none(c):
    c.stage()
    c.view("first")
    mode = lambda: held_by("com.jaymospowers.client.FilmPrefs", "mode")
    filming = lambda: str(c.peek(INTRO, "running")) == "true"

    def films_row(want):
        """Settings, Accessibility, Films, clicked as a player would. (Which row it is moves as settings are added: a wrong one is stepped back.)"""
        c.key("key.jaymospowers.menu")
        c.until(lambda: showing() != "none", 15)
        click(627, 13)
        shows(c, "menu.SettingsScreen")
        for turn in range(12):
            for y in (305, 289, 273, 257) if turn == 0 else (305,):
                was = mode()
                if was == want:
                    break
                click(412, y)
                if c.until(lambda: mode() != was, .8, .2):
                    for _ in range(2):
                        if mode() != want:
                            click(412, y); time.sleep(.5)
                    break
                if "menu.SettingsScreen" not in showing():
                    c.note(f"the row at {y} opened {showing()}")
                    return False
                click(412, y, "right")
            if mode() == want:
                break
            crew.call("cursor", x=412, y=200)
            c.scroll(-1); time.sleep(.3)
        time.sleep(.6)
        return mode() == want

    def replays(c):
        c.op("kingdom bossintro")
        began = c.until(filming, 3, .1)
        time.sleep(1.5)
        ran.append((bool(began), filming()))
    ran, first = [], mode()
    c.op('summon graveyard:lich ~ ~ ~12 {NoAI:1b,PersistenceRequired:1b,Tags:["crew_lich"],Rotation:[180f,0f]}')
    tagged(c, "crew_lich")
    c.until(lambda: not filming(), 10)
    try:
        c.film("Films on All: the camera leaves the player for the boss's entrance", 3, replays)
        c.check("with Films on All the film plays", ran and ran[0][1], ran)
        c.key("key.jaymospowers.skip_cinematic", 150)
        c.until(lambda: not filming(), 8)
        set_to = []
        c.film("the Settings page: the Films row under Accessibility goes to None", 5, lambda c: set_to.append(films_row("NONE")))
        c.check("the Films row takes None", set_to and set_to[0], mode())
        c.close(); time.sleep(1)
        c.film("Films on None, the same boss: the view stays in the player's own eyes", 3, replays)
        c.check("with Films on None no film holds the camera", len(ran) > 1 and ran[0][1] and not ran[1][1], ran)
    finally:
        c.close(); time.sleep(.5)
        c.until(lambda: not filming(), 8)
        c.check("the Films row goes back", films_row(first if first in ("ALL", "OWN", "NONE") else "ALL"), mode())
        c.close()


@scene("boss-bar-goes-with-you", prs=[3837],
       needs="A Future mech's boss bar leaves the screen when the player goes to another dimension, and is back when he is")
def bar_goes(c):
    c.stage()
    x, y, z = c.centre
    c.view("first")
    fighter(c)
    had, gone = [], []
    try:
        put(c, "jaymospowers:future_mech", "crew_mech", 0, 16)
        c.op(f"effect give {who('crew_mech')} minecraft:slowness infinite 6 true")
        gaze(c, "crew_mech", 2)

        def there(c):
            had.append(c.until(bars, 10, .3))
        c.film("a war mech faces the player, and its red notched bar stands at the top of the screen", 4, there)
        if not c.check("the mech's bar is up", had and had[0]):
            return
        c.op("gamemode creative @s")

        def leaves(c):
            c.op("execute in minecraft:the_nether run tp @s 8 129 8")
            c.until(lambda: "nether" in str(c.state().get("world")), 20, .5)
            gone.append(c.until(lambda: not bars(), 6, .3))
        c.film("the player is in the Nether, on its roof: no boss bar is left on the screen", 5, leaves)
        c.check("the bar is gone in the other dimension", gone and gone[0] and "nether" in str(c.state().get("world")), c.state().get("world"))
        c.op(f"execute in minecraft:overworld run tp @s {x} {y + 1} {z} 0 0")
        c.until(lambda: "overworld" in str(c.state().get("world")), 20, .5)
        c.check("back beside the mech, so is its bar", c.until(bars, 12, .5) if spot(c, "crew_mech") else None, spot(c, "crew_mech"))
    finally:
        c.op(f"execute in minecraft:overworld run tp @s {x} {y + 1} {z} 0 0")
        c.until(lambda: "overworld" in str(c.state().get("world")), 20, .5)
        c.op("kill @e[type=jaymospowers:future_mech,distance=..120]")
        rest(c)


# ---- the world at its worst
@scene("max-world", prs=[4020, 4008],
       needs="/maxworld stands everyone at Legend and the monsters near take it, bones risen from a rotted zombie stay unarmed till they find a weapon, and undo puts it back")
def max_world(c):
    night(c)
    x, y, z = c.centre
    c.view("first")
    tier = lambda: c.op(f'data get entity @s {ATTACHED}."jaymoskingdoms:world_tier"').split("data: ")[-1].strip()
    was, said = tier(), {}
    knew = re.search(r"(\d+)\s*$", c.op("knowledge"))
    try:
        put(c, "minecraft:zombie", "crew_zombie", 4, 8, "NoAI:1b")
        c.until(lambda: data(c, "crew_zombie", f'{ATTACHED}."jaymoskingdoms:mob_world_tier"') or was in ("0", ""), 6)
        before = worth(c, "crew_zombie", "max_health")

        def on(c):
            said["on"] = c.op("maxworld")
            said["tier"] = c.until(lambda: tier() == "4", 8)
            c.until(lambda: data(c, "crew_zombie", f'{ATTACHED}."jaymoskingdoms:mob_world_tier"') == "4", 10)
        c.film("/maxworld: a line in chat says max world is on, and the screen says the player has entered Legend", 6, on)
        c.check("the player stands at Legend", said.get("tier"), (was, tier(), said.get("on")))
        c.check("a zombie near takes Legend's strength", data(c, "crew_zombie", f'{ATTACHED}."jaymoskingdoms:mob_world_tier"') == "4",
                data(c, "crew_zombie", f'{ATTACHED}."jaymoskingdoms:mob_world_tier"'))
        now = worth(c, "crew_zombie", "max_health")
        c.check("with more health for it", before and now and now > before, (before, now))
        c.op(f"kill {who('crew_zombie')}")
        for i in range(10):
            c.op(f'summon minecraft:skeleton ~{-9 + 2 * i} ~ ~9 {{PersistenceRequired:1b,Tags:["crew","crew_bones","jaymoskitchen.risen_bones"],Rotation:[180f,0f]}}')
        many = lambda extra: "passed" in c.op(f"execute if entity @e[tag=crew_bones,distance=..60{extra}]")
        c.until(lambda: many(f',nbt={{{ATTACHED}:{{"jaymoskingdoms:mob_world_tier":4}}}}'), 10)
        time.sleep(1.5)
        armed = c.op("execute if items entity @e[tag=crew_bones,distance=..60] weapon.mainhand *")
        c.check("ten skeletons risen from rotted zombies are there at Legend", many(f',nbt={{{ATTACHED}:{{"jaymoskingdoms:mob_world_tier":4}}}}'))
        c.check("none of them was handed a weapon", many("") and "passed" not in armed, armed)
        c.op(f'summon minecraft:item {x} {y + 1} {z + 6} {{Item:{{id:"minecraft:iron_sword"}},PickupDelay:0}}')

        def finds(c):
            c.look_at((x, y + 1, z + 7))
            said["took"] = c.until(lambda: "passed" in c.op("execute if items entity @e[tag=crew_bones,distance=..60] weapon.mainhand minecraft:iron_sword"), 14)
        c.film("ten bare-handed skeletons, some in armour, none with a bow or blade; a sword lies on the floor, and one walks to it and takes it up", 12, finds)
        c.check("one takes up the sword that lies near", said.get("took"))
        c.op("knowledge 3")
        c.check("/knowledge sets and tells the level", re.search(r"\b3\b", c.op("knowledge")), c.op("knowledge"))
    finally:
        said["off"] = c.op("maxworld undo")
        c.op(f"knowledge {knew[1] if knew else 0}")
        c.check("/maxworld undo puts the player's tier back", c.until(lambda: tier() == was, 8) or tier() == was, (was, tier(), said["off"]))
        rest(c)

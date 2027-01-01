"""Creatures, mounts and what is done to them: changes whose notes say they were never played."""
import math
import re
import time

import crew
from scene import *
from beasts import alone, blink, fighter, found, left, life, number, one, rest, riding, unasked
from powers import C, SNEAK, V, gift, loose, see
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
        # (the player's game sees it stand there a moment after the server has put it there)
        called = lambda: [n["name"] for n in c.near("zombie", 30) if at and away(n["pos"], at) < 1.5]
        names[name] = c.until(called, 4, .2) or []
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
        # (a horse turns slowly, and the rider's look turns with it: asked until it faces down the run)
        for _ in range(8):
            c.look(0, 10); time.sleep(.4)
            if abs(c.state()["look"][0]) < 6:
                break

    def run(seconds=1.6):
        """Blocks a second once it is up to its pace."""
        time.sleep(1)
        a, t = c.state()["pos"], time.time()
        time.sleep(seconds)
        b, t = c.state()["pos"], time.time() - t
        return round(math.dist((a[0], a[2]), (b[0], b[2])) / t, 1)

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
        # (he must be on his feet for all of it: its blows killed him in twenty seconds, and the film was of his waking elsewhere)
        c.op("effect give @s minecraft:resistance 600 2 true"); c.op("effect give @s minecraft:regeneration 600 3 true")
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
        c.check("he is there to see it", life(c) > 0 and c.near("lich", 40), life(c))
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
    def tier():
        """(Never set is the lowest, and undo writes it down.)"""
        told = c.op(f'data get entity @s {ATTACHED}."jaymoskingdoms:world_tier"')
        return told.split("data: ")[-1].strip() if "data: " in told else "0"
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
        c.check("none of them was handed a weapon", many("") and "passed" not in armed,
                (armed, [said for said in (c.op(f"data get entity {one} equipment.mainhand.id") for one in (f"@e[tag=crew_bones,limit=1,sort=furthest,x={x - 9 + 2 * i},y={y},z={z + 9},distance=..1.5]" for i in range(10))) if "data: " in said]))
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


# ---- fish, and small beasts by the tail
def tank(c, x0, z0, x1, z1, deep):
    """A glass tank standing on the floor, full of water, its inside from x0, z0 to x1, z1 of the floor's middle; its rim is walked on."""
    x, y, z = c.centre
    c.op(f"fill {x + x0 - 1} {y + 1} {z + z0 - 1} {x + x1 + 1} {y + deep} {z + z1 + 1} minecraft:glass")
    c.op(f"fill {x + x0} {y + 1} {z + z0} {x + x1} {y + deep} {z + z1} minecraft:water")


def in_hand(c, tag):
    """It goes where the player goes: near his hand as he turns right round."""
    seen = []
    for yaw in (90, 180, 0):
        c.look(yaw, 15)
        time.sleep(.5)
        at, me = spot(c, tag), c.state()["pos"]
        seen.append(round(away(at, me), 1))
    return max(seen) < 2.2, seen


@scene("fish-and-fox-by-the-tail", prs=[3880, 3044, 3363],
       needs="A right click takes a live fish out of the water by the tail and attack held kills it; a fox hung up by its tail drops its catch when shaken")
def by_the_tail(c):
    c.stage()
    x, y, z = c.centre
    c.view("first")
    c.op("item replace entity @s weapon.mainhand with minecraft:air")
    c.op("gamemode survival @s")
    try:
        tank(c, -3, 2, 3, 8, 3)
        c.op(f"tp @s {x + .5} {y + 4} {z + 1.3} 0 40")
        fish = '{NoAI:1b,PersistenceRequired:1b,NoGravity:1b,Tags:["%s"],Weight:%sf}'
        c.op(f"summon jaymospowers:catfish {x + 1.2} {y + 3.2} {z + 2.8} {fish % ('crew_struck', 12)}")
        if not c.check("a catfish lies in the tank", tagged(c, "crew_struck"), c.near("catfish", 20)):
            return
        full, hp = body(c, "crew_struck"), []
        at = spot(c, "crew_struck")

        def struck(c):
            # (a little beside it: a fish is too small to keep the cross on, and every blow once passed over it)
            for _ in range(3):
                c.look_at((at[0] - .45, at[1] + .2, at[2]))
                time.sleep(.3)
                c.attack()
                time.sleep(1.1)
                hp.append(body(c, "crew_struck"))
        c.film("the player punches at a catfish just under the water, the cross a little beside it: it flinches, and dies or is hurt", 5, struck)
        c.check("a blow that takes the fish in hurts it", full and (hp[-1] is None or hp[-1] < full), (full, hp))
        c.op("kill @e[type=jaymospowers:catfish,distance=..20]")
        c.op("kill @e[type=minecraft:item,distance=..20]")
        c.op(f"summon jaymospowers:perch {x + .5} {y + 3.3} {z + 2.6} {fish % ('crew_fish', 1)}")
        tagged(c, "crew_fish")
        held = {}

        def takes(c):
            at = spot(c, "crew_fish")
            c.look_at(at)
            time.sleep(.5)
            c.use()
            c.until(lambda: (spot(c, "crew_fish") or at)[1] > at[1] + .25, 4, .2)
            c.op(f"tp @s {x + .5} {y + 1} {z - 4} 180 15")
            held["fish"] = in_hand(c, "crew_fish")
            c.view("front")
            time.sleep(2.5)
        c.film("a right click at the water with a bare hand: a perch comes up by its tail in the right hand, head down, and flops there. Broken would be a fish floating broadside before the chest, or none", 7, takes)
        c.check("the fish is in the hand and goes along", held.get("fish") and held["fish"][0], held)
        c.view("first")

        def knocks(c):
            c.attack(3200)
            held["dead"] = c.until(lambda: not body(c, "crew_fish"), 5, .2)
        c.film("attack held: the fish is knocked dead in the hand", 4, knocks)
        c.check("attack held kills it in the hand", held.get("fish") and held["fish"][0] and held.get("dead"), body(c, "crew_fish"))
        c.op("kill @e[type=minecraft:item,distance=..20]")
        c.op("clear @s")

        c.op(f'summon minecraft:fox {x + .5} {y + 1} {z - 2} {{PersistenceRequired:1b,Tags:["crew_fox"],NoAI:1b,equipment:{{mainhand:{{id:"minecraft:chicken"}}}}}}')
        c.op(f"tp @s {x + .5} {y + 1} {z - 4} 0 30")
        tagged(c, "crew_fox")

        def hangs(c):
            gaze(c, "crew_fox", .4)
            c.hold("key.sneak"); time.sleep(.4)
            c.use(1500); time.sleep(1.8)
            c.let_go("key.sneak")
            held["fox"] = in_hand(c, "crew_fox")
            c.view("front")
            time.sleep(1)
            c.attack(100)
            held["shaken"] = c.until(lambda: "passed" in c.op('execute if entity @e[type=minecraft:item,distance=..4,nbt={Item:{id:"minecraft:chicken"}}]') or left(c, "minecraft:chicken"), 4, .2)
            time.sleep(1)
        c.film("sneak and right click held at a fox with a chicken in its jaws: it hangs upside down from the right hand by its tail; a click shakes it and the chicken falls out", 8, hangs)
        c.check("the fox hangs from the hand", held.get("fox") and held["fox"][0], held)
        c.check("a shake drops what it had in its mouth", held.get("shaken"))
        c.check("the fox lives through the shake", body(c, "crew_fox"), body(c, "crew_fox"))
    finally:
        c.view("first")
        c.op("kill @e[type=!minecraft:player,distance=..30]")
        rest(c)


@scene("shark-bites-and-pups", prs=[4319],
       needs="A tiger shark struck in the water turns and bites; a shark pup scooped up in a water bucket keeps its kind and its weight")
def sharks(c):
    c.stage()
    x, y, z = c.centre
    c.view("first")
    tank(c, -9, -9, 9, 14, 5)
    for i, (kind, kg) in enumerate((("porbeagle", 120), ("oceanic_whitetip", 110), ("tiger_shark", 400))):
        c.op(f'summon jaymospowers:{kind} {x - 5 + 5 * i} {y + 3} {z + 9} {{NoAI:1b,NoGravity:1b,PersistenceRequired:1b,Weight:{kg}f,Rotation:[90f,0f],Tags:["crew_{kind}"]}}')
    c.op("effect give @s minecraft:water_breathing 900 0 true")
    c.op("effect give @s minecraft:night_vision 900 0 true")
    c.op(f"tp @s {x + .5} {y + 2} {z} 0 -5")
    there = [k for k in ("porbeagle", "oceanic_whitetip", "tiger_shark") if tagged(c, "crew_" + k)]
    c.check("the three new sharks are in the water", len(there) == 3, there)
    c.hud(False)

    def along(c):
        for yaw in range(40, -41, -5):
            c.look(yaw, -6)
            time.sleep(.3)
    c.film("three sharks side on in clear water: the stout dark porbeagle, the whitetip with long white-tipped fins, the striped tiger shark, the biggest. Broken would be one the size of a herring, or black and purple", 6, along)
    c.hud(True)
    for k in ("porbeagle", "oceanic_whitetip"):
        c.op(f"kill {who('crew_' + k)}")
    fighter(c)
    c.op("effect give @s minecraft:water_breathing 900 0 true")
    low, gaps = [life(c)], []
    try:
        c.op(f"data merge entity {who('crew_tiger_shark')} {{NoAI:0b,NoGravity:0b}}")
        c.op(f"damage {who('crew_tiger_shark')} 1 minecraft:player_attack by @s")

        def bites(c):
            end = time.time() + 18
            while time.time() < end:
                at = gaze(c, "crew_tiger_shark", .4)
                gaps.append(round(away(at, c.state()["pos"]), 1))
                low.append(life(c))
                time.sleep(.4)
        c.film("struck, the tiger shark comes round, bites the player, peels off and comes again", 18, bites)
        c.check("the shark bites the one who struck it", min(low) < low[0] - .5, (low[0], min(low)))
        c.check("it peels off and comes back", gaps and min(gaps) < 4 and max(gaps[gaps.index(min(gaps)):]) > min(gaps) + 2, gaps)
        c.op(f"kill {who('crew_tiger_shark')}")
        c.op(f'summon jaymospowers:porbeagle {x + .5} {y + 3} {z + 2.6} {{NoAI:1b,NoGravity:1b,PersistenceRequired:1b,Pup:1b,Weight:7f,Tags:["crew_pup"]}}')
        tagged(c, "crew_pup")
        c.op("item replace entity @s weapon.mainhand with minecraft:water_bucket")
        c.op(f"tp @s {x + .5} {y + 2} {z} 0 0")
        kept = []

        def scoops(c):
            gaze(c, "crew_pup", .2)
            time.sleep(.6)
            c.use()
            kept.append(c.until(lambda: "passed" in c.op("execute if items entity @s weapon.mainhand jaymospowers:shark_pup_bucket"), 5, .3))
            time.sleep(1.5)
        c.film("a right click with a water bucket on a small porbeagle: it is in the bucket, which is named for it", 4, scoops)
        c.check("the pup is in the bucket", kept and kept[0], c.state().get("hand"))
        inside = c.op("data get entity @s SelectedItem.components")
        c.check("the bucket keeps its kind and weight", "porbeagle" in inside and re.search(r"\b7(\.0)?f?\b", inside), inside[-200:])
    finally:
        c.op("kill @e[type=!minecraft:player,distance=..40]")
        rest(c)


@scene("school-from-above", prs=[4224, 3047],
       needs="Eight fish swimming together show from above as one dark patch on the water, and a small perch is still drawn from 30 blocks off")
def school(c):
    c.stage()
    x, y, z = c.centre
    tank(c, -9, -9, 9, 9, 6)
    for i in range(8):
        c.op(f'summon minecraft:cod {x - 1.5 + i % 4} {y + 4} {z + i // 4} {{PersistenceRequired:1b,Tags:["crew_cod"]}}')
    c.op(f"fill {x - 1} {y + 20} {z - 15} {x + 1} {y + 20} {z - 13} minecraft:glass")
    c.op(f"tp @s {x + .5} {y + 21} {z - 11.9} 0 52")
    c.op(f"fill {x - 1} {y + 20} {z - 15} {x + 1} {y + 20} {z - 11} minecraft:glass")
    c.op(f"tp @s {x + .5} {y + 21} {z - 11} 0 52")
    c.view("first")
    shade = lambda: c.peek("com.jaymospowers.client.fishing.SchoolShade", "SCHOOLS") or ""
    c.check("eight cod swim in the pool", c.until(lambda: len(c.near("minecraft:cod", 48)) == 8, 10), len(c.near("minecraft:cod", 48)))
    c.hud(False)
    seen = []
    c.film("from a height over a pool: a soft dark patch wavers on the water and goes along with the fish under it. Broken would be no patch, or a hard black square", 8,
           lambda c: seen.extend("School" in shade() or time.sleep(.5) for _ in range(14)))
    c.check("the fish are shown as a school", any(seen), shade()[:120])
    c.op("kill @e[tag=crew_cod,distance=..60]")
    c.check("with the fish gone the patch is gone", any(seen) and c.until(lambda: "School" not in shade(), 6), shade()[:120])
    c.op(f'summon jaymospowers:perch {x + .5} {y + 5.6} {z + 8} {{NoAI:1b,NoGravity:1b,PersistenceRequired:1b,Weight:1f,Rotation:[90f,0f],Tags:["crew_perch"]}}')
    c.op("effect give @s minecraft:night_vision 60 0 true")
    at = tagged(c, "crew_perch")
    me = c.state()["pos"]
    c.look_at(at or (x, y + 5, z + 8))
    c.check("the perch is more than 20 blocks off", at and away(at, me) > 20, at and away(at, me))
    c.film("a small perch just under the water, seen from over 20 blocks off: a small fish shape is there in the middle of the picture. Broken would be empty water", 4)
    c.hud(True)


# ---- hands on them, and what is left of them
def server(c, field):
    """A field the server keeps, as text."""
    return c.op(f"crewpeek {field}")


@scene("grab-man-sized", prs=[3262],
       needs="F and a tap of attack grabs a zombie, a skeleton and a pillager with bare hands: none of them is too strong any more")
def grab_man_sized(c):
    night(c)
    x, y, z = c.centre
    c.view("first")
    held = lambda: "-" in server(c, "com.jaymospowers.fight.Seize HELD_FOES")
    fighter(c, "minecraft:air")
    got, words = {}, []

    def grab(kind):
        def act(c):
            for _ in range(4):
                c.op(f"tp {who('crew_' + kind)} ~ ~ ~1.5 180 0")
                gaze(c, "crew_" + kind, 1.3)
                time.sleep(.3)
                c.hold("key.jaymospowers.guard"); time.sleep(.15)
                c.attack(80)
                time.sleep(.1)
                c.let_go("key.jaymospowers.guard")
                if c.until(held, 1.5, .1):
                    got[kind] = True
                    break
                words.append(line())
                time.sleep(3)                         # (after a miss no grab starts for a while)
            if got.get(kind):
                time.sleep(.6)
                c.hold("key.sneak"); time.sleep(.2)
                c.use(900); time.sleep(1.2)
                c.let_go("key.sneak")
        return act
    try:
        for kind in ("zombie", "skeleton", "pillager"):
            put(c, f"minecraft:{kind}", "crew_" + kind, 0, 1.6, "attributes:[{id:\"minecraft:max_health\",base:60.0d}],Health:60f")
            c.film(f"both hands take a {kind}: it hangs limp from them, then is thrown along the look. Broken would be hands closing on air and a grey line that says it is too strong", 5, grab(kind))
            c.op(f"kill {who('crew_' + kind)}")
            c.until(lambda: not held(), 4, .2)
            time.sleep(3)                             # (and after a hold no other starts for three seconds)
        c.check("all three were taken in the hands", len(got) == 3, got)
        c.check("no line says one is too strong", got and not any("too_strong" in w for w in words), words)
    finally:
        for k in ("key.sneak", "key.jaymospowers.guard"):
            c.let_go(k)
        rest(c)


@scene("bones-and-heads-taken", prs=[3736, 3545, 3537],
       needs="A click on a skeleton's loose arm gives one bone, and its second crumbles it; a zombie's head goes into the pack; a husk struck by lightning leaves charred bones")
def bones_and_heads(c):
    c.stage()
    x, y, z = c.centre
    c.view("first")
    c.op("gamemode survival @s")
    c.op("clear @s")
    bones = lambda: number(c.op("clear @s minecraft:bone 0").replace("Found", "data:")) or 0
    there = lambda tag: spot(c, tag)
    try:
        c.op(f'summon jaymospowers:severed_part ~ ~.2 ~1.6 {{Look:\'{{id:"minecraft:skeleton"}}\',Part:2,BodyHeight:1.99f,Tags:["crew_arm"]}}')
        if not c.check("a skeleton's arm lies on the floor", tagged(c, "crew_arm"), c.near("severed_part", 10)):
            return
        time.sleep(1)
        counts = []

        def clicks(c):
            for _ in range(2):
                gaze(c, "crew_arm", .1)
                time.sleep(.4)
                was = bones()
                c.use()
                c.until(lambda: bones() > was, 3, .2)
                counts.append(bones())
                time.sleep(1.2)
        c.film("a click on a bare-bone arm: a bone goes into the pack with a clack and a puff of chips and the arm stays; the second click crumbles it", 5, clicks)
        c.check("one bone a click", counts == [1, 2], counts)
        c.check("the arm is gone with its second bone", counts and counts[-1] == 2 and not there("crew_arm"), there("crew_arm"))

        c.op("clear @s")
        c.op(f'summon jaymospowers:severed_part ~ ~.2 ~1.6 {{Look:\'{{id:"minecraft:zombie"}}\',Part:1,BodyHeight:1.95f,Tags:["crew_head"]}}')
        tagged(c, "crew_head")
        time.sleep(1)
        has = lambda: "passed" in c.op("execute if items entity @s container.* minecraft:zombie_head")

        def stows(c):
            gaze(c, "crew_head", .2)
            c.hold("key.sneak"); time.sleep(.4)
            c.use(50); time.sleep(.8)
            c.let_go("key.sneak")
            c.until(has, 3, .2)
        c.film("sneak and a quick right click on a zombie's severed head: it goes from the floor into the pack as a head", 4, stows)
        c.check("the head is an item in the pack", has(), c.state().get("bag"))
        c.check("and no more on the floor", has() and not there("crew_head"), there("crew_head"))

        put(c, "minecraft:husk", "crew_husk", 0, 5, "NoAI:1b")
        left_ = lambda: "passed" in c.op("execute if entity @e[tag=jaymoskitchen.charred_bones,distance=..14]")
        gaze(c, "crew_husk")

        def burns(c):
            time.sleep(.6)
            c.op(f"damage {who('crew_husk')} 400 minecraft:lightning_bolt by @s")
            c.until(left_, 6, .3)
            c.look_at((x, y + 1, z + 5))
        c.film("a husk overkilled by lightning: its flesh goes to grey ash and a charred skeleton falls and lies where it stood. Broken would be nothing left at all", 6, burns)
        c.check("charred bones lie where it stood", left_(), [n["kind"] for n in c.near("", 14)])
    finally:
        c.let_go("key.sneak")
        c.op("kill @e[type=!minecraft:player,distance=..40]")
        rest(c)


@scene("gravity-holds-them-limp", prs=[4510, 4301],
       needs="Gravity's Lift holds a husk up limp as a rag doll and drops it, and the corrupted Singularity tears earth up into a shell round what it caught")
def gravity_limp(c):
    c.stage()
    x, y, z = c.centre
    c.op(f"fill {x - 24} {y} {z - 24} {x + 24} {y} {z + 24} minecraft:dirt")
    c.op("power set @s gravity")
    c.op("power corrupt @s")
    c.op("power ready @s")
    c.calm(3)
    c.view("first")
    put(c, "minecraft:husk", "crew_husk", 0, 7, 'attributes:[{id:"minecraft:max_health",base:200.0d},{id:"minecraft:movement_speed",base:0.0d}],Health:200f')
    limp = lambda: "Husk" in server(c, "com.jaymoskitchen.ragdoll.MobRagdolls LIMPS")
    high, seen = [], []
    full = body(c, "crew_husk")

    def lifts(c):
        gaze(c, "crew_husk")
        time.sleep(.4)
        c.hold("key.jaymospowers.ability_1")
        for pitch, yaw in ((0, 0), (-25, 0), (-30, 20), (-30, -20), (-30, 20), (-30, 0)):
            c.look(yaw, pitch)
            time.sleep(.7)
            high.append(round((spot(c, "crew_husk") or (0, 0, 0))[1] - y - 1, 1))
            seen.append(limp())
        c.let_go("key.jaymospowers.ability_1")
        time.sleep(2)
    try:
        c.film("R held: the husk is pulled off the ground and hangs in the air limp, arms and legs trailing as the player swings his aim, then it is let go, falls and lies. Broken would be a husk standing stiff in the air", 9, lifts)
        c.check("it is held off the ground", max(high, default=0) > 2, high)
        c.check("it hangs limp, as a rag doll", any(seen), seen)
        fell = body(c, "crew_husk")
        c.check("the fall hurts it", full and fell is not None and fell < full, (full, fell))

        c.op(f"tp {who('crew_husk')} {x} {y + 1} {z + 12} 180 0")
        c.op("power ready @s")
        time.sleep(1.5)
        lumps, before = [], body(c, "crew_husk")

        def hole(c):
            c.look_at((x, y + 1, z + 12))
            time.sleep(.4)
            c.key("key.jaymospowers.ultimate", 120)
            end = time.time() + 7
            while time.time() < end:
                lumps.append(len(c.near("jaymospowers:block_cluster", 40)))
                time.sleep(.35)
        c.film("C: a black hole opens over the husk; clods of earth come loose from the floor round it, fly in and pack into a turning ball, which shatters as it bursts", 8, hole)
        c.check("earth flew in and packed round it (a kingdom's own land is never dug)", max(lumps, default=0) >= 8, lumps)
        c.check("the clods are gone with the burst", max(lumps, default=0) >= 8 and lumps[-1] < 4, lumps)
        after = body(c, "crew_husk")
        c.check("the burst hurts what it caught", before and (after is None or after < before), (before, after))
    finally:
        c.let_go("key.jaymospowers.ability_1")
        c.op("power clear @s")
        rest(c)


# ---- the nanites' mobs and the lava leviathan
NANITE, STRAIN = f'{ATTACHED}."jaymosnanites:nanite_mob"', f'{ATTACHED}."jaymosnanites:wild_strain"'


@scene("nanites-in-the-wild", prs=[3978, 3979],
       needs="Nanite mobs show loose cubes, a seeking swarm sinks into a pig, a Naniteball bites a husk, and wild amethyst nanites take a player who has none")
def nanites_wild(c):
    c.stage()
    x, y, z = c.centre
    c.view("first")
    c.op("nanites reset @s")
    c.op("crewforget jaymosnanites:wild_spared")
    made = f'NoAI:1b,{ATTACHED}:{{"jaymosnanites:nanite_mob":1b}}'
    try:
        put(c, "minecraft:husk", "crew_n1", -2, 4, made)
        put(c, "minecraft:cow", "crew_n2", 0, 4, made, turned=90)
        put(c, "minecraft:husk", "crew_plain", 2, 4, "NoAI:1b")
        c.hud(False)
        c.look(0, 8)
        c.film("a husk and a cow with patches of their skin breaking up into small loose cubes and a glint that pulses from black to amethyst, beside a plain husk. Broken would be three plain creatures", 5)
        c.hud(True)
        c.check("the nanite husk is one and the plain one isn't", data(c, "crew_n1", NANITE) == "1b" and not data(c, "crew_plain", NANITE),
                (data(c, "crew_n1", NANITE), data(c, "crew_plain", NANITE)))
        for t in ("crew_n1", "crew_n2"):                     # (killed where they stand, their bodies would lie in the way of the throw)
            c.op(f"tp {who(t)} ~ -200 ~")
            c.op(f"kill {who(t)}")
        c.op(f"tp {who('crew_plain')} ~ ~ ~6 180 0")
        c.op("item replace entity @s weapon.mainhand with jaymosnanites:naniteball 4")
        full, hp = body(c, "crew_plain"), []

        def throws(c):
            gaze(c, "crew_plain", 1.2)
            time.sleep(.4)
            c.use()
            for _ in range(10):
                time.sleep(.4)
                hp.append(body(c, "crew_plain"))
        c.film("a Naniteball thrown at the husk: it splats, grey cubes crawl over it and bite it for two seconds", 5, throws)
        bitten = [h for h in hp if h is not None]
        c.check("the nanites bite it more than once", full and len(set(bitten + [full])) >= 3, (full, hp))
        c.op("kill @e[type=!minecraft:player,distance=..40]")
        time.sleep(1)

        put(c, "minecraft:pig", "crew_pig", 2, 6)
        c.op('summon jaymosnanites:nanite_swarm ~-3 ~1 ~6 {Seeker:1b,PersistenceRequired:1b,Tags:["crew_swarm"]}')
        tagged(c, "crew_swarm")
        sunk = []

        def sinks(c):
            end = time.time() + 16
            while time.time() < end and not sunk:
                gaze(c, "crew_pig", .5)
                if data(c, "crew_pig", NANITE) == "1b":
                    sunk.append(True)
                time.sleep(.4)
            time.sleep(1.5)
        c.film("a cloud of grey cubes flies to a pig and sinks into it, and the pig breaks up into cubes here and there from then on", 8, sinks)
        c.check("the pig is a nanite mob now", sunk, data(c, "crew_pig", NANITE))
        c.check("the swarm is gone into it", sunk and not spot(c, "crew_swarm"), spot(c, "crew_swarm"))
        c.op("kill @e[type=!minecraft:player,distance=..40]")
        time.sleep(1)

        fighter(c, "minecraft:air")
        c.op(f'summon jaymosnanites:nanite_swarm ~ ~1 ~10 {{PersistenceRequired:1b,Tags:["crew_wild"],{ATTACHED}:{{"jaymosnanites:wild_strain":0}}}}')
        tagged(c, "crew_wild")
        mine = lambda: c.op(f"data get entity @s {STRAIN}")
        taken = []

        def hunted(c):
            end = time.time() + 15
            while time.time() < end and not taken:
                gaze(c, "crew_wild", .3)
                if "data: 0" in mine():
                    taken.append(True)
                time.sleep(.4)
            c.calm(1)
            c.view("front")
            time.sleep(3)
        c.film("a near-black swarm with an amethyst pulse comes straight for the player and pours into him; seen from the front, a dark suit with the same pulse creeps over him", 10, hunted)
        c.check("the wild nanites are in the player", taken, mine())
    finally:
        c.calm(1)
        c.view("first")
        c.op("nanites reset @s")
        c.until(lambda: "data: 0" not in c.op(f"data get entity @s {STRAIN}"), 5)
        c.op("kill @e[type=!minecraft:player,distance=..60]")
        rest(c)


@scene("nethermaw-ride-and-dive", prs=[3743],
       needs="The Nethermaw swims a lava sea with the player on its back, steel does nothing to it, and it smokes and roars before it dives and takes him down")
def nethermaw(c):
    c.stage(size=40)
    x, y, z = c.centre
    c.view("first")
    c.op("kingdom bossintro reset")
    c.op(f"fill {x - 40} {y + 1} {z - 40} {x + 40} {y + 3} {z + 40} minecraft:basalt outline")
    c.op(f"fill {x - 39} {y + 1} {z - 39} {x + 39} {y + 3} {z + 39} minecraft:lava")
    c.op("effect give @s minecraft:fire_resistance 900 0 true")
    c.op(f"fill {x - 32} {y + 4} {z - 2} {x - 30} {y + 4} {z + 2} minecraft:basalt")
    c.op(f"tp @s {x - 31} {y + 5} {z} -90 10")
    maw = "@e[type=jaymoskingdoms:nethermaw,limit=1,sort=nearest,distance=..160]"
    says = lambda: c.op("nethermaw status")
    at = lambda: next((n["pos"] for n in c.near("jaymoskingdoms:nethermaw", 128) if n["kind"].endswith(":nethermaw")), None)
    filming = lambda: str(c.peek(INTRO, "running")) == "true"
    seen = {}
    try:
        c.op(f"summon jaymoskingdoms:nethermaw {x} {y + 2} {z}")
        here = c.until(at, 12)
        if not c.check("a Nethermaw is in the lava", here, says()):
            return
        c.until(filming, 6, .2)
        c.film("its first sight: the camera leaves the player for a whale of black rock and glowing vents, thirty blocks long, in the lava", 6)
        c.key("key.jaymospowers.skip_cinematic", 150)
        c.until(lambda: not filming(), 6)
        c.op(f"data modify entity {maw} Rotation set value [-90f,0f]")
        full = number(c.op(f"data get entity {maw} Health"))
        c.op(f"damage {maw} 20 minecraft:player_attack by @s")
        c.check("steel does it no harm", full and number(c.op(f"data get entity {maw} Health")) == full, (full, c.op(f"data get entity {maw} Health")))

        here = at() or here
        c.op(f"tp @s {here[0]} {here[1] + 11} {here[2]} -90 20")
        ride = []

        def rides(c):
            time.sleep(2.5)
            for _ in range(12):
                me, it = c.state()["pos"], at()
                if it:
                    ride.append((round(me[0] - it[0], 1), round(me[1] - it[1], 1), round(me[2] - it[2], 1), round(it[0], 1), round(it[2], 1)))
                time.sleep(.5)
        c.film("the player stands on the back of the great thing as it swims on through the lava, and goes along with it", 9, rides)
        went = math.dist(ride[0][3:], ride[-1][3:]) if len(ride) > 1 else 0
        slid = math.dist(ride[0][:3], ride[-1][:3]) if len(ride) > 1 else 99
        c.check("its back holds the player up over the lava", ride and min(r[1] for r in ride) > 1, ride)
        c.check("it swims, and carries him along", went > 2 and slid < 3, (round(went, 1), round(slid, 1)))
        top = at()
        states = []

        def dives(c):
            c.op("nethermaw dive")
            end = time.time() + 20
            while time.time() < end:
                states.append(says().split("Nethermaw: ")[-1].split(" ")[0])
                if "submerged" in states[-1]:
                    break
                time.sleep(.6)
            seen["deep"] = at()
        c.film("it smokes from its vents, roars and grumbles for eight seconds, then goes down under the lava, and the player with it", 18, dives)
        c.check("it gives its warning, then dives", "warning" in states and "diving" in states and states.index("warning") < states.index("diving"), sorted(set(states), key=states.index))
        c.check("it is well under where it swam", top and seen.get("deep") and seen["deep"][1] < top[1] - 4, (top, seen.get("deep")))
        c.check("the player is in the lava now", c.state()["pos"][1] < y + 4.5, c.state()["pos"])
    finally:
        c.op("kill @e[type=jaymoskingdoms:nethermaw,distance=..160]")
        c.op(f"fill {x - 40} {y + 1} {z - 40} {x + 40} {y + 4} {z + 40} minecraft:air")
        c.op(f"tp @s {x} {y + 1} {z} 0 0")
        rest(c)


# ---- what the great ones leave behind them
def dressed(ids):
    """Equipment for a stand or a beast: head, chest, legs, feet, mainhand."""
    return "equipment:{" + ",".join(f'{slot}:{{id:"{i}",count:1}}' for slot, i in zip(("head", "chest", "legs", "feet", "mainhand"), ids) if i) + "}"


SCALES = ("helmet", "chestplate", "leggings", "boots")


@scene("dragon-scales-turn-the-breath", prs=[2803, 2811],
       needs="Scale armour turns its own dragon's breath: a husk in ember scales stands unhurt in Notus's fire beside a bare one, and one in venom scales in a wyvern's spray")
def scales_turn_breath(c):
    x, y, z = c.stage() or c.centre
    c.view("first")
    breath = "key.jaymoskingdoms.dragon_breath"
    try:
        for name, family, what in (("notus", "ember", "fire"), ("wyvern", "venom", "green venom")):
            c.op("kill @e[type=!minecraft:player,distance=..60]")
            c.op(f"tp @s {x} {y + 1} {z - 8} 0 0")
            time.sleep(1)
            c.op("effect give @s minecraft:fire_resistance 600 0 true")
            c.op(f"kingdom dragon {name} tame")
            if not c.check(name + ": it is there", c.until(lambda: found(c, name + "_dragon"), 10)):
                continue
            c.op("tp @s ~ ~ ~1.5 0 0")
            for _ in range(3):
                c.look_at(found(c, name + "_dragon"))
                time.sleep(.5)
                c.use()
                if c.until(lambda: riding(c), 5):
                    break
            if not c.check(name + ": the player rides it", riding(c)):
                continue
            if not unasked(c):
                return
            yaw = number(c.op("execute on vehicle run data get entity @s Rotation[0]")) or 0
            ax, az = -math.sin(math.radians(yaw)), math.cos(math.radians(yaw))
            hp = '"minecraft:max_health",base:200.0d}],Health:200f,NoAI:1b'
            for tag, side, worn in (("crew_bare", 1.3, ""), ("crew_scaled", -1.3, dressed([f"jaymoskingdoms:{family}_scale_{p}" for p in SCALES]))):
                put(c, "minecraft:husk", tag, ax * 12 + az * side, az * 12 - ax * side, f"attributes:[{{id:{hp}{',' + worn if worn else ''}", turned=yaw + 180)
            before = body(c, "crew_bare"), body(c, "crew_scaled")
            c.view("behind")

            def breathes(c):
                mid = spot(c, "crew_bare"), spot(c, "crew_scaled")
                if all(mid):
                    c.look_at(tuple((a + b) / 2 + (1 if i == 1 else 0) for i, (a, b) in enumerate(zip(*mid))))
                c.hold(breath)
                time.sleep(4)
                c.let_go(breath)
                time.sleep(1)
            c.film(f"from {name.title()}'s back: {what} over two husks side by side. The bare one is hurt again and again; the one in {family} scales never flinches. Broken: both are hurt", 7, breathes)
            after = body(c, "crew_bare"), body(c, "crew_scaled")
            hurt = c.check(name + ": the bare one is hurt by the breath", before[0] and after[0] is not None and after[0] < before[0] - 2, (before, after))
            c.check(f"{name}: a full set of {family} scales turns all of it", hurt and after[1] is not None and after[1] == before[1], (before, after))
            c.op("ride @s dismount")
            c.view("first")
    finally:
        c.let_go(breath)
        c.op("ride @s dismount")
        c.view("first")
        alone(c)
        rest(c)


WEAVES = ("water", "earth", "air", "fire", "ice", "lightning", "restoration", "death", "blood")


@scene("robes-furs-and-scales-worn", prs=[4134, 4127, 2803],
       needs="The nine element robes, the Northman furs and bones with the raiding axes, and the four dragon scale sets are each drawn whole when worn")
def worn_art(c):
    x, y, z = c.stage() or c.centre
    c.view("first")
    k = "jaymoskingdoms:"
    rows = [
        ("nine robes, each its own: water a fin and pearl, earth moss and leaves, air a scarf and feathers, fire tongues of flame, ice icicles and fur, "
         "lightning rods on the shoulders, restoration a sun behind the head, death a skull and ribs, blood horns and a tall collar",
         [[f"{k}{w}_weave_{p}" for p in ("hood", "robe", "trousers", "shoes")] for w in WEAVES]),
        ("furs with a deep hat and a pale ruff, bones with a horned skull and ribs, then the raiding axes: flint and stone lashed with rope, iron and steel forged, "
         "a raven's beak with a red eye, a head split by embers, jagged ice",
         [[f"{k}northman_fur_{p}" for p in ("cap", "coat", "breeches", "boots")] + [k + "flint_raiding_axe"],
          [f"{k}northman_bone_{p}" for p in ("helm", "jerkin", "leggings", "boots")] + [k + "stone_raiding_axe"]]
         + [[None] * 4 + [k + a] for a in ("iron_raiding_axe", "steel_raiding_axe", "ravenmaw", "hearthsplitter", "icewake")]),
        ("four suits of dragon scale: ember, rime, venom and storm, each in its own colour", [[f"{k}{f}_scale_{p}" for p in SCALES] for f in ("ember", "rime", "venom", "storm")]),
    ]
    try:
        for n, (words, suits) in enumerate(rows):
            c.op("kill @e[tag=crew_worn]")
            for i, suit in enumerate(suits):
                dx = (i - (len(suits) - 1) / 2) * 1.5
                c.op(f'summon minecraft:armor_stand ~{dx} ~ ~6 {{ShowArms:1b,NoBasePlate:1b,Tags:["crew_worn","crew_w{n}_{i}"],Rotation:[180f,0f],{dressed(suit)}}}')
            tagged(c, f"crew_w{n}_{len(suits) - 1}")
            on = [c.op(f"data get entity {who(f'crew_w{n}_{i}')} equipment") for i in range(len(suits))]
            c.check(f"row {n + 1}: every piece is a real thing and is worn", all(p in said for suit, said in zip(suits, on) for p in suit if p), on[0][-200:])
            c.hud(False)
            c.look(0, 2)
            c.film(words + ". Broken would be black and purple, a bare stand, or a piece that floats off the body", 4)

            def walks(c):
                for dx in (-5, 0, 5):
                    c.op(f"tp @s {x + dx} {y + 1} {z + 3.2} {-dx * 2} 4")
                    time.sleep(1.6)
            c.film("the same row, nearer, from left to right", 6, walks)
            c.op(f"tp @s {x} {y + 1} {z} 0 0")
        c.hud(True)
        armour = lambda: float((re.search(r"is (-?[\d.]+)", c.op("attribute @s minecraft:armor get")) or [0, -1])[1])
        for slot in ("head", "chest", "legs", "feet"):
            c.op(f"item replace entity @s armor.{slot} with minecraft:air")
        time.sleep(1); skin = armour()                       # (his own skills may give him a little)
        for slot, i in zip(("head", "chest", "legs", "feet"), SCALES):
            c.op(f"item replace entity @s armor.{slot} with {k}storm_scale_{i}")
        c.check("a full set of storm scales guards as diamond does (20)", c.until(lambda: abs(armour() - skin - 20) < .01, 5), (skin, armour()))
        c.view("front")
        c.film("the player himself in storm scales, from the front", 3)
    finally:
        c.hud(True)
        c.view("first")
        c.op("kill @e[tag=crew_worn]")
        rest(c)


@scene("night-bosses-weapons", prs=[3531],
       needs="The Soul Reaper raises an ally for its souls, the Forlorn Scythe looses a wither skull, Nightfall's hammer hurls a husk up, and the Ruinblade leaps and heals")
def souls_arms(c):
    night(c)
    x, y, z = c.centre
    c.view("first")
    souls = lambda: int((re.search(r'souls_harvested"?: ?(\d+)', c.op("data get entity @s SelectedItem")) or [0, -1])[1])
    hand = lambda item, n="": (c.op(f"item replace entity @s weapon.mainhand with jaymospowers:{item}{n}"), c.until(lambda: item in str(c.state().get("hand")), 8))
    try:
        fighter(c, "jaymospowers:soul_reaper[jaymospowers:souls_harvested=12]")
        unseen(c)
        c.look(0, 5)
        c.check("the Soul Reaper holds twelve souls", souls() == 12, souls())
        # (twelve pay for the second of its three, the Forlorn: ten souls)
        mine = lambda: [n for n in c.near("", 14) if "forlorn" in n["kind"]]

        def raises(c):
            c.use(150)
            c.until(mine, 6)
            time.sleep(1.5)
        c.film("a pale scythe; at a use a Forlorn soul rises three blocks ahead and turns to fight at the player's side", 5, raises)
        c.check("a Forlorn stands with him", mine(), [n["kind"] for n in c.near("", 14)][:6])
        c.check("it cost ten souls", mine() and souls() == 2, souls())
        c.op("kill @e[type=!minecraft:player,distance=..60]")

        hand("forlorn_scythe", "[jaymospowers:souls_harvested=5]")
        put(c, "minecraft:husk", "crew_h", 0, 9, 'NoAI:1b,Health:200f,attributes:[{id:"minecraft:max_health",base:200.0d}]')
        full = body(c, "crew_h")

        def skull(c):
            gaze(c, "crew_h", 1.2)
            time.sleep(.5)
            c.use(150)
            time.sleep(2.5)
        c.film("a dark scythe; at a use a black wither skull flies from it and bursts on the husk", 4, skull)
        c.check("the skull struck the husk", full and body(c, "crew_h") is not None and body(c, "crew_h") < full, (full, body(c, "crew_h")))
        c.check("it cost one soul", souls() == 4, souls())
        c.op(f"kill {who('crew_h')}")

        hand("nightfall")
        put(c, "minecraft:husk", "crew_n", 0, 3, 'Health:200f,attributes:[{id:"minecraft:max_health",base:200.0d},{id:"minecraft:movement_speed",base:0.0d}]')
        full, high = body(c, "crew_n"), []

        def hammer(c):
            gaze(c, "crew_n", 1)
            time.sleep(.3)
            c.use(1200)
            for _ in range(8):
                high.append((spot(c, "crew_n") or (0, 0, 0))[1])
                time.sleep(.15)
            time.sleep(1)
        c.film("a great hammer held up; let go, it falls three blocks ahead in blue soul fire and throws the husk into the air", 5, hammer)
        now = body(c, "crew_n")
        c.check("the hammer did near eighteen", full and now is not None and full - now > 10, (full, now))
        c.check("the husk was thrown up", high and max(high) > y + 1.3, [round(h - y - 1, 2) for h in high])
        c.op(f"kill {who('crew_n')}")

        hand("ruinblade")
        put(c, "minecraft:husk", "crew_r", 0, 6, 'Health:200f,attributes:[{id:"minecraft:max_health",base:200.0d},{id:"minecraft:movement_speed",base:0.0d},{id:"minecraft:knockback_resistance",base:1.0d}]')
        full, tops = body(c, "crew_r"), []

        def leaps(c):
            c.look(0, 0)
            c.use(1200)
            for _ in range(14):
                tops.append(c.state()["pos"][1])
                time.sleep(.15)
            time.sleep(1)
        c.view("behind")
        c.film("the red blade held back; let go, the player leaps forward and up, and where he lands the ground bursts in flame", 6, leaps)
        c.view("first")
        now = body(c, "crew_r")
        c.check("he leapt", tops and max(tops) > y + 2, [round(t - y - 1, 1) for t in tops])
        c.check("his landing hurt the husk", tops and max(tops) > y + 2 and now is not None and now < full, (full, now))
        c.op("effect clear @s minecraft:resistance")              # (or the twenty is two, and nothing is left to give back)
        c.op("damage @s 20 minecraft:generic")
        low = life(c)
        at = spot(c, "crew_r")
        if at:
            c.op(f"tp @s {at[0]} {y + 1} {at[2] - 2.2} 0 5")
            gaze(c, "crew_r", 1)
        time.sleep(1)
        c.attack()
        c.check("a stroke of it gives life back", low > 1 and c.until(lambda: life(c) >= low + 3, 2, .1), (low, life(c)))
    finally:
        c.view("first")
        c.op("kill @e[type=!minecraft:player,distance=..60]")
        rest(c)


@scene("wayfarers-staff-and-beacon", prs=[4392],
       needs="The Wayfarer's Conduit Staff blinks, mends and swaps places with a husk for its charge, and a wreath beacon fills it again; the nine beacons, the Citadel Core and the gilding have their look")
def wayfarer(c):
    c.stage()
    x, y, z = c.centre
    c.view("first")
    nine = ("verdant_resolve", "azure_hope", "crimson_wrath", "amber_dread", "ochre_avarice", "indigo_mercy", "violet_devotion", "ashen_eclipse", "starlight_dawn")
    charge = lambda: int((re.search(r"jaymos_staff_charge: ?(\d+)", c.op("data get entity @s SelectedItem")) or [0, 400])[1])     # (a full one says nothing)
    staff = "jaymospowers:wayfarer_staff"
    try:
        for i, name in enumerate(nine):
            c.op(f"setblock {x - 8 + i * 2} {y + 1} {z + 6} jaymospowers:{name}_beacon")
        c.op(f"setblock {x} {y + 1} {z + 9} jaymospowers:citadel_core")
        c.op(f"fill {x - 3} {y + 1} {z + 11} {x + 3} {y + 3} {z + 11} jaymospowers:solmeri_gilding")
        set_ = ["passed" in c.op(f"execute if block {x - 8 + i * 2} {y + 1} {z + 6} jaymospowers:{name}_beacon") for i, name in enumerate(nine)]
        c.check("nine beacons, a core and the gilding stand", all(set_) and "passed" in c.op(f"execute if block {x} {y + 1} {z + 9} jaymospowers:citadel_core")
                and "passed" in c.op(f"execute if block {x} {y + 2} {z + 11} jaymospowers:solmeri_gilding"), set_)
        c.hud(False)
        c.op(f"tp @s {x} {y + 2} {z} 0 12")
        c.film("nine knee-high dark braziers in a row, each with a core of its own colour floating over it; behind them a gold cage round a glowing heart, and a carved gold wall. Broken: black and purple, or no core", 4)
        c.hud(True)
        c.op(f"fill {x - 8} {y + 1} {z + 6} {x + 8} {y + 3} {z + 11} minecraft:air")

        fighter(c, staff)
        c.look(0, 0)
        was = c.state()["pos"]
        c.film("one use of the staff and the player is some blocks further on, with a puff and a pale line between", 3, lambda c: (time.sleep(.6), c.use(100), time.sleep(1)))
        now = c.state()["pos"]
        c.check("he blinked ahead", away(was, now) > 3, (was, now))
        c.check("it cost sixteen of its charge", charge() == 384, charge())

        c.op(f"tp @s {x} {y + 1} {z} 0 0")
        put(c, "minecraft:husk", "crew_swap", 0, 2.4, "NoAI:1b")
        time.sleep(1.2)
        me, it = c.state()["pos"], spot(c, "crew_swap")

        def swap(c):
            gaze(c, "crew_swap", 1)
            time.sleep(.4)
            c.use(100)
            time.sleep(1.2)
        c.film("used on a husk, the staff puts each where the other stood", 3, swap)
        c.check("they changed places", it and away(c.state()["pos"], it) < 1 and away(spot(c, "crew_swap"), me) < 1, (me, it, c.state()["pos"], spot(c, "crew_swap")))
        c.op(f"kill {who('crew_swap')}")
        c.op("effect clear @s minecraft:resistance")         # (with it the blow took two of a hundred, and there was nothing to mend)
        c.op("damage @s 20 minecraft:generic")
        time.sleep(1.2)
        low, left_ = life(c), charge()

        def solace(c):
            c.hold("key.sneak")
            time.sleep(.4)
            c.use(100)
            time.sleep(1)
            c.let_go("key.sneak")
        c.film("used sneaking, motes rise round the player and his hearts fill", 3, solace)
        c.check("Solace mended him, for its price", life(c) > low + 2 and charge() == left_ - 24, (low, life(c), left_, charge()))

        drained = charge()
        c.op(f"setblock {x} {y + 1} {z + 3} jaymospowers:azure_hope_beacon")
        c.op(f"tp @s {x} {y + 1} {z} 0 20")
        c.film("beside a lit beacon, motes drift to the player and the staff's bar fills", 4, lambda c: c.until(lambda: charge() == 400, 6))
        c.check("a beacon filled it again", drained < 400 and charge() > drained, (drained, charge()))
    finally:
        c.let_go("key.sneak")
        c.op(f"fill {x - 8} {y + 1} {z + 3} {x + 8} {y + 3} {z + 11} minecraft:air")
        c.op("kill @e[type=!minecraft:player,distance=..60]")
        rest(c)


# ---- what gets into the blood
@scene("scourge-and-solmeri-blood", prs=[4122],
       needs="Someone with the gold bleeds when hurt and a glass bottle takes a named sample of it; the scourge eats at him and slows him, and does nothing to anyone else")
def scourge(c):
    x, y, z = c.stage() or c.centre
    c.view("first")
    gold = f'{ATTACHED}:{{"jaymoskingdoms:gravitas":{{shape:0,reach:4}}}}'
    strong = 'Health:60f,attributes:[{id:"minecraft:max_health",base:60.0d}]'
    sick = lambda t: "passed" in c.op(f'execute if entity @e[tag={t},nbt={{active_effects:[{{id:"jaymoskingdoms:scourge"}}]}}]')
    try:
        put(c, "minecraft:vindicator", "crew_gold", -1.5, 4, f"NoAI:1b,CustomName:\"Aurel\",{strong},{gold}")
        put(c, "minecraft:vindicator", "crew_plain", 1.5, 4, f"NoAI:1b,{strong}")
        c.check("one has the gold and one hasn't", data(c, "crew_gold", f'{ATTACHED}."jaymoskingdoms:gravitas"') and not data(c, "crew_plain", f'{ATTACHED}."jaymoskingdoms:gravitas"'))
        c.op("gamemode survival @s")
        c.op("effect give @s minecraft:resistance 300 4 true")
        c.op("item replace entity @s weapon.mainhand with minecraft:glass_bottle 2")
        c.op(f"damage {who('crew_gold')} 4 minecraft:player_attack by @s")
        sample = lambda: "passed" in c.op("execute if items entity @s container.* jaymoskingdoms:solmeri_blood_sample")

        def fills(c):
            at = spot(c, "crew_gold") or (x, y + 1, z + 4)
            c.op(f"tp @s {at[0]} {y + 1} {at[2] - 2} 0 0")
            time.sleep(.6)
            c.look_at((at[0], y + 1, at[2] - .7))
            time.sleep(.4)
            c.use(100)
            time.sleep(1.5)
        c.film("a glass bottle used on the floor at the feet of the one with gold arms, who has just been struck: the bottle comes up full of blood", 4, fills)
        c.check("a blood sample is in the bag", c.until(sample, 4), c.state().get("bag"))
        c.check("it is named for whose it was", sample() and "Aurel" in c.op("data get entity @s Inventory"), c.op("data get entity @s Inventory")[:300])
        c.op(f"tp @s {x} {y + 1} {z} 0 5")
        pace = {t: worth(c, t, "movement_speed") for t in ("crew_gold", "crew_plain")}
        for t in pace:
            c.op(f"effect clear {who(t)}")
            c.op(f"effect give {who(t)} jaymoskingdoms:scourge 30")
        time.sleep(.5)
        was = {t: body(c, t) for t in pace}
        c.film("the one with gold arms shudders again and again as the plague eats at him, and now and then the gold goes from his arms; the plain one beside him stands untouched", 11)
        now, slow = {t: body(c, t) for t in pace}, worth(c, "crew_gold", "movement_speed")
        c.check("the plague eats at the one with the gold", sick("crew_gold") and now["crew_gold"] is not None and was["crew_gold"] - now["crew_gold"] >= 2, (was, now))
        c.check("and slows him by 15 in a hundred", slow and pace["crew_gold"] and abs(slow / pace["crew_gold"] - .85) < .02, (pace, slow))
        c.check("the other is rid of it at once, unhurt", was["crew_plain"] and now["crew_plain"] == was["crew_plain"] and not sick("crew_plain"), (was, now))
    finally:
        c.op("kill @e[type=!minecraft:player,distance=..60]")
        rest(c)


@scene("symbiote-strains-and-the-trace", prs=[4493, 2714],
       needs="A shaken-off symbiote leaves a trace that lightning wakes as the white one; the black, white and red ones have eight, six and twelve tendrils")
def strains(c):
    c.stage()
    c.view("first")
    c.op("powerdebug web symbiote reject")
    c.op("crewforget jaymospowers:web_symbiote_trace")
    said = lambda: c.op("powerdebug web symbiote")
    trace = lambda: "data: 1b" in c.op(f'data get entity @s {ATTACHED}."jaymospowers:web_symbiote_trace"')
    try:
        c.op("power clear @s")
        c.op("power set @s web")
        for n, (name, words) in enumerate((("black", "eight tendrils, black"), ("white", "six, white, none at the inner shoulders"), ("red", "twelve, red, more under the shoulders and low on the back"))):
            c.op(f"powerdebug web symbiote bond {n}")
            c.check(f"the {name} one has the player", c.until(lambda: f"strain={name}" in said().lower(), 8), said()[:200])
            c.op("powerdebug web symbiote dormant 0")
            c.op("powerdebug web symbiote level 100")
            time.sleep(1)
            c.calm(1)
            c.hud(False)
            c.view("behind")

            def strolls(c):
                c.hold("key.forward")
                time.sleep(2.5)
                c.let_go("key.forward")
                time.sleep(1)
            c.film(f"the {name} symbiote from behind, walking and standing: {words}. Broken: the same number as the others, or tendrils that start in the air", 4, strolls)
            c.hud(True)
            c.view("first")
            c.op("tp @s ~ ~ ~ 180 0")
        c.op("powerdebug web symbiote reject")               # (before the power goes: that takes the symbiote with it, and no trace is left)
        c.op("power clear @s")
        c.op("effect give @s minecraft:instant_health 1 5 true")
        if not c.check("shaken off, it leaves a trace in him", c.until(trace, 8), said()[:200]):
            return
        fighter(c, "minecraft:air")

        def bolt(c):
            time.sleep(.5)
            c.op("damage @s 5 minecraft:lightning_bolt")
            time.sleep(4)
        c.view("front")
        c.film("lightning strikes the player with the trace in him: black boils off in white flakes and a white suit with a black mark closes over him", 6, bolt)
        c.check("the trace woke as the white one", c.until(lambda: "strain=white" in said().lower(), 4), said()[:200])
        c.check("the trace is spent, and no wind woke with it", "strain=white" in said().lower() and not trace() and "wind" not in c.op("power get @s").lower(), c.op("power get @s"))
    finally:
        c.view("first")
        c.hud(True)
        c.op("powerdebug web symbiote reject")
        c.op("crewforget jaymospowers:web_symbiote_trace")
        c.op("power clear @s")
        c.op("kill @e[type=!minecraft:player,distance=..60]")
        rest(c)


@scene("crater-spider-bite", prs=[4493], needs="A crater spider's bite starts a slow fever in someone with no power: sick, weak and a pounding heart, not a power at once")
def crater_spider(c):
    night(c, lit=False)                                      # (in the light a spider leaves people alone)
    c.view("first")
    c.op("power clear @s")
    c.op("crewforget jaymospowers:spider_bite jaymospowers:spider_bite_sensing")
    c.op("power affinity @s web")
    bitten = lambda: number(c.op(f'data get entity @s {ATTACHED}."jaymospowers:spider_bite"'))
    try:
        fighter(c, "minecraft:air")
        put(c, "minecraft:cave_spider", "crew_bug", 0, 5, 'CustomName:{translate:"entity.jaymospowers.crater_spider"}')
        c.op(f"tag {who('crew_bug')} add jaymospowers_crater_spider")
        unseen(c, "crew_bug")
        c.op(f"damage {who('crew_bug')} 1 minecraft:player_attack by @s")
        when = []

        def bites(c):
            end = time.time() + 14
            while time.time() < end and not when:
                gaze(c, "crew_bug", .3)
                if bitten() is not None:
                    when.append(bitten())
                    c.op(f"kill {who('crew_bug')}")
                time.sleep(.2)
            time.sleep(4)
        c.film("a small dark spider with its own name runs up and bites; then the view swims, sweat drips and a heart pounds (it is a sound: see the next checks)", 12, bites)
        if not c.check("the bite is working through him", when, c.state().get("effects")):
            return
        now = c.state().get("effects")
        c.check("he is weak and sick with it", "weakness" in str(now) and "nausea" in str(now), now)
        later = bitten()
        c.check("it counts on, slowly", later is not None and later > when[0], (when, later))
        c.check("no power has woken yet", when and "web" not in c.op("power get @s").lower(), c.op("power get @s"))
        c.note("the power wakes three minutes after the bite, longer than a scene lasts: that is not seen here")
    finally:
        c.op("crewforget jaymospowers:spider_bite jaymospowers:spider_bite_sensing")
        c.op("power resetfate @s")
        c.op("kill @e[type=!minecraft:player,distance=..60]")
        rest(c)


# ---- powers whose own notes say nobody has seen them
@scene("cinderwing", prs=[4305],
       needs="Cinderwing: a bow of flame looses a bird of ash that burns what it passes, calls a burning stone down and leaves a pillar of fire and a smoking crater")
def cinderwing(c):
    c.op("tag @s add jaymoskingdoms_heritage_emberborn")
    gift(c, "smoke", "ascend", "corrupt")
    x, y, z = c.stage(size=40) or c.centre
    c.op("effect give @s minecraft:slow_falling 120 0 true")
    c.op("effect give @s minecraft:fire_resistance 120 0 true")
    strong = 'NoAI:1b,Health:500f,attributes:[{id:"minecraft:max_health",base:500.0d}]'
    try:
        put(c, "minecraft:husk", "crew_mid", 0, 24, strong)
        put(c, "minecraft:husk", "crew_far", 12, 24, strong)
        c.op(f"summon mca:female_villager {x - 12} {y + 1} {z + 24}")
        c.op(f"tag @e[type=mca:female_villager,x={x - 12},y={y + 1},z={z + 24},distance=..6] add crew_woman")
        c.op(f"data merge entity {who('crew_woman')} {{NoAI:1b}}")
        was = {t: body(c, t) for t in ("crew_mid", "crew_far", "crew_woman")}
        there = (x + .5, y + 1, z + 24)
        c.hud(False)
        see(c, "first", there)
        low = dict(was)

        def go(c):
            loose(c, 0)
            see(c, "behind", there)
            end = time.time() + 9
            while time.time() < end:
                for t in was:
                    low[t] = min(low[t] or 0, body(c, t) or 0)
                time.sleep(.3)
        c.film("Sneak and C held: a bow of flame is drawn; let go, its arrow opens into a wide bird of ash and embers that flies to the husks, a burning stone falls where it lands, "
               "then a tall pillar of fire stands there for three seconds over a smoking hole. Broken: nothing flies, or no hole", 24, go)
        hurt = {t: round((was[t] or 0) - (low[t] or 0)) for t in was}
        c.check("it took near all of its hundred and twenty from the husk in the middle", hurt["crew_mid"] >= 90, hurt)
        c.check("the one further off got less", 5 < hurt["crew_far"] < hurt["crew_mid"], hurt)
        c.check("the woman of the town is spared", was["crew_woman"] and hurt["crew_woman"] == 0, hurt)
        c.check("there is a hole in the floor", "passed" in c.op(f"execute if block {x} {y} {z + 24} minecraft:air"), "the floor under the middle")
        c.view("first")
        c.hud(True)
        c.op(f"tp @s {x} {y + 1} {z} 0 10")
        c.film("the crater smokes, with fires in it", 3)
    finally:
        c.view("first")
        c.hud(True)
        c.op("tag @s remove jaymoskingdoms_heritage_emberborn")
        gift(c, None)
        c.op("kill @e[type=!minecraft:player,distance=..60]")
        rest(c)


@scene("wind-hops-and-choking-smoke", prs=[2560, 2567],
       needs="A Wind user with every ability pushes off the air four times, and once when starving; a smoke bomb pops and blinds, and thick smoke takes a pillager's breath")
def hops_and_smoke(c):
    c.stage()
    x, y, z = c.centre
    c.view("first")
    spent = lambda: c.peek("com.jaymospowers.client.jump.PowerJumpClient", "spent")
    try:
        gift(c, "wind", "ascend")
        c.op("gamemode survival @s")
        c.op("effect give @s minecraft:resistance 300 4 true")
        c.op("effect give @s minecraft:saturation 1 20 true")
        c.calm(1)
        time.sleep(1)
        tops = {}

        def hops(c, word, times=6):
            c.look(0, 0)
            most, high = 0, y
            c.key("key.jump", 60)
            c.until(lambda: not c.state()["ground"], 1, .02)
            for _ in range(times):
                time.sleep(.2)                                # (a plain jump is over in six tenths of a second)
                c.key("key.jump", 60)
                made = str(spent())
                most, high = max(most, int(made) if made.isdigit() else 0), max(high, c.state()["pos"][1])
            tops[word] = (most, round(high - y - 1, 1))
            c.until(lambda: c.state()["pos"][1] < y + 1.1, 12)
        c.view("behind")
        c.film("the player jumps, then pushes off the air again and again, each with a gust and a small cloud that stays where he pushed off", 8, lambda c: hops(c, "fed"))
        c.check("four pushes off the air, and no more", tops.get("fed", (0, 0))[0] == 4, tops)
        c.check("they carry him up", tops.get("fed", (0, 0))[1] > 3, tops)
        c.op("effect give @s minecraft:hunger 15 255 true")
        food = lambda: number(c.op("data get entity @s foodLevel"))
        if c.until(lambda: (food() if food() is not None else 20) <= 6, 10):
            c.op("effect clear @s minecraft:hunger")
            c.film("starving, he gets one push and then falls", 5, lambda c: hops(c, "starving", 4))
            c.check("starving, only the first works", tops.get("starving", (0, 0))[0] == 1, (tops, food()))
        else:
            c.check("he is starving", False, food())

        c.view("first")
        gift(c, "smoke", "ascend")
        c.op("gamemode creative @s")
        c.op(f"tp @s {x} {y + 1} {z} 0 0")
        put(c, "minecraft:pillager", "crew_lungs", 0, 7, 'NoAI:1b,Health:100f,attributes:[{id:"minecraft:max_health",base:100.0d}]')
        full = body(c, "crew_lungs")
        blind, air, hp = [], [], []

        def bombs(c):
            gaze(c, "crew_lungs", .4)
            time.sleep(.4)
            c.key(V, 120)
            for _ in range(8):
                time.sleep(.3)
                blind.append("passed" in c.op('execute if entity @e[tag=crew_lungs,nbt={active_effects:[{id:"minecraft:blindness"}]}]'))
            hp.append(body(c, "crew_lungs"))
        c.film("a grey ball thrown at a pillager bursts into a thick cloud with a pop", 4, bombs)
        c.check("the pop hurt it", full and hp and hp[0] is not None and hp[0] < full, (full, hp))
        c.check("the cloud blinds it", any(blind), blind)
        at = spot(c, "crew_lungs") or (x, y + 1, z + 7)
        # (in the open it spreads before it is thick enough to choke: a small room keeps it in)
        rx, rz = int(at[0] // 1), int(at[2] // 1)
        c.op(f"fill {rx - 3} {y} {rz - 4} {rx + 3} {y + 4} {rz + 2} minecraft:smooth_stone outline")
        c.op(f"setblock {rx} {y} {rz + 1} minecraft:sea_lantern")
        c.op(f"tp @s {at[0]} {y + 1} {at[2] - 1.5} 0 0")

        def pours(c):
            c.hold("key.jaymospowers.ability_2")
            end = time.time() + 14
            while time.time() < end:
                left = number(c.op(f"data get entity {who('crew_lungs')} Air"))
                air.append(left)
                hp.append(body(c, "crew_lungs"))
                if left is not None and left <= 0 and hp[-1] is not None and hp[-1] < hp[0]:
                    break
                time.sleep(.4)
            c.let_go("key.jaymospowers.ability_2")
        c.film("smoke pours out of the player till the pillager stands in it to over its head; it chokes, and coughs", 16, pours)
        seen = [a for a in air if a is not None]
        c.check("the smoke takes its breath", seen and min(seen) < 200, seen[::4])
        c.check("out of breath, it coughs its life away", seen and min(seen) <= 0 and hp[-1] is not None and hp[0] is not None and hp[-1] < hp[0], (hp[0], hp[-1]))
    finally:
        c.let_go("key.jaymospowers.ability_2")
        c.view("first")
        gift(c, None)
        c.op("kill @e[type=!minecraft:player,distance=..60]")
        rest(c)


@scene("spiders-cling-in-webs", prs=[3427], needs="An idle spider climbs into a cobweb over its head and clings there, and drops on whoever comes near in the dark")
def web_spiders(c):
    night(c, lit=False)
    x, y, z = c.centre
    c.view("first")
    # (it hangs with its feet under the web's own block, so how high it is tells, not the block it is in)
    webbed = lambda: (spot(c, "crew_spider") or (0, 0, 0))[1] > y + 1.6
    try:
        for dx, up, dz in ((0, 3, 7), (1, 3, 7), (0, 3, 8), (-1, 4, 7), (0, 4, 7), (1, 4, 8)):
            c.op(f"setblock {x + dx} {y + up} {z + dz} minecraft:cobweb")
        # (a low pen round the webs: idle, it wandered twenty blocks off before it looked for one)
        for edge in (f"{x - 4} {y + 1} {z + 4} {x + 5} {y + 7} {z + 4}", f"{x - 4} {y + 1} {z + 12} {x + 5} {y + 7} {z + 12}", f"{x - 4} {y + 1} {z + 4} {x - 4} {y + 7} {z + 12}", f"{x + 5} {y + 1} {z + 4} {x + 5} {y + 7} {z + 12}"):
            c.op(f"fill {edge} minecraft:barrier")
        put(c, "minecraft:spider", "crew_spider", 3, 9)
        unseen(c, "crew_spider")
        c.look(0, -8)
        clung = []

        def climbs(c):
            end = time.time() + 30
            while time.time() < end and len(clung) < 4:
                gaze(c, "crew_spider", .4)
                clung.append(1) if webbed() else clung.clear()
                time.sleep(.6)
        # (it may wander about its pen a while first, which is no film)
        c.until(webbed, 30, .5)
        c.film("a spider on the floor wanders under a clump of webs three blocks up, climbs into them, and hangs there still", 32, climbs)
        at = spot(c, "crew_spider")
        if not c.check("it clings in the web, off the floor", len(clung) >= 4 and at and at[1] > y + 1.5, (len(clung), at)):
            return
        c.op(f"fill {x - 4} {y + 1} {z + 4} {x + 5} {y + 7} {z + 12} minecraft:air replace minecraft:barrier")
        fighter(c, "minecraft:air")
        c.op(f"tp @s {x} {y + 1} {z + 2.5} 0 -25")
        c.step()
        was, hit = life(c), []

        def drops(c):
            end = time.time() + 9
            while time.time() < end and not hit:
                gaze(c, "crew_spider", .3)
                if life(c) < was - .1:
                    hit.append((was, life(c)))
                time.sleep(.3)
        c.film("the player comes under the webs in the dark: the spider lets go of its web and drops on him", 9, drops)
        c.check("it came down on him", hit or (spot(c, "crew_spider") or (0, 999, 0))[1] < y + 1.6, (hit, spot(c, "crew_spider")))
    finally:
        c.op(f"fill {x - 4} {y + 1} {z + 4} {x + 5} {y + 7} {z + 12} minecraft:air")
        c.op("kill @e[type=!minecraft:player,distance=..60]")
        rest(c)


@scene("hurt-beasts-stay-whole", prs=[2906, 2926, 3565, 2756],
       needs="A hurt iron golem and a hurt wolf keep all their parts as they limp, and a ravager and a bear draw back before they strike, with no white star")
def hurt_beasts(c):
    c.stage()
    x, y, z = c.centre
    c.view("first")
    limp = lambda t: "value is" in c.op(f"attribute {who(t)} minecraft:movement_speed modifier value get jaymospowers:hurt_limp").lower()
    try:
        fighter(c, "minecraft:iron_sword")
        for kind, tag, leg, words in (("iron_golem", "crew_golem", .5, "head, both arms and the body sit on two legs"), ("wolf", "crew_wolf", .25, "head, mane, tail and four legs hang together")):
            put(c, f"minecraft:{kind}", tag, 0, 2.6, 'Health:300f,attributes:[{id:"minecraft:max_health",base:300.0d},{id:"minecraft:attack_damage",base:0.0d},{id:"minecraft:knockback_resistance",base:1.0d}]')

            def cuts(c):
                for _ in range(14):
                    at = spot(c, tag)
                    me = c.state()["pos"]
                    if not at or limp(tag):
                        break
                    if away(at, me) > 3:
                        c.op(f"tp @s {at[0]} {y + 1} {at[2] - 2.2} 0 0")
                    gaze(c, tag, leg)
                    c.attack()
                    time.sleep(.55)
            c.film(f"the player cuts at a {kind.replace('_', ' ')}'s legs; at each cut it flinches as one body", 9, cuts)
            c.check(f"the {kind.replace('_', ' ')}'s leg is hurt, so it limps", limp(tag), (body(c, tag), c.op(f"attribute {who(tag)} minecraft:movement_speed modifier value get jaymospowers:hurt_limp")))
            c.op("gamemode creative @s")
            at = spot(c, tag)
            if at:
                c.op(f"tp @s {at[0]} {y + 1} {at[2] - 5} 0 5")
            c.hud(False)
            c.film(f"the hurt {kind.replace('_', ' ')} walking about: {words}. Broken: an upper body tipped off its legs, legs that swing as one, or a bare stiff shape", 5,
                   lambda c: [(gaze(c, tag, .8), time.sleep(.4)) for _ in range(11)])
            c.hud(True)
            c.op(f"kill {who(tag)}")
            c.op("gamemode survival @s")
        for kind, tag, words in (("ravager", "crew_ravager", "the great beast rears up before it strikes"), ("polar_bear", "crew_bear", "the bear rears before its blow, then comes down into it")):
            c.op(f"tp @s {x} {y + 1} {z} 0 0")
            put(c, f"minecraft:{kind}", tag, 0, 6)
            c.op(f"damage {who(tag)} 1 minecraft:player_attack by @s")
            was, struck = [life(c)], []

            def stands(c):
                end = time.time() + 8
                while time.time() < end:
                    gaze(c, tag, 1)
                    now = life(c)
                    if now < was[0] - .1:
                        struck.append(round(was[0] - now, 1))
                    was[0] = now
                    time.sleep(.2)
            c.film(f"{words}. At most one tiny red star warns of a heavy blow. Broken: the blow lands with no sign before it, or a white or gold star, a big star or a row of dots shows", 8, stands)
            c.check(f"the {kind.replace('_', ' ')} struck him", struck, struck)
            c.op(f"kill {who(tag)}")
        c.note("the growl or roar that warns of each blow is a sound: no film has it")
    finally:
        c.hud(True)
        c.op("kill @e[type=!minecraft:player,distance=..60]")
        rest(c)


@scene("moves-throw-the-player", prs=[],
       needs="A pounce, a stomp, the scythe's walk and a charge move the one who does them")
def moves_throw(c):
    c.stage()
    x, y, z = c.centre
    c.view("behind")
    c.hud(False)
    try:
        for form, hand, words, far, high in (
            ("feral_pounce", "minecraft:air", "he springs forward off his feet", 2.5, .2),
            ("ground_stomp", "minecraft:air", "he hops up and comes down hard, dust flying out round him", 0, .5),
            ("mowers_walk", "jaymospowers:iron_war_scythe", "he steps forward with each of the cuts, left and right", 1.8, 0),
            ("charge", "minecraft:iron_sword", "he charges forward low over the ground, several blocks, and doesn't float up", 5, 0),
        ):
            c.op(f"item replace entity @s weapon.mainhand with {hand}")
            c.op(f"tp @s {x} {y + 1} {z - 4} 0 5")
            time.sleep(1)
            way, said = [], []

            def goes(c):
                time.sleep(.4)
                said.append(c.op(f"crewform {form}"))
                end = time.time() + 2.4
                while time.time() < end:
                    at = c.state()["pos"]
                    way.append((at[2] - z + 4, at[1] - y - 1))
                    time.sleep(.1)
            c.film(f"{words}. Broken: he stays standing where he is", 3.5, goes)
            ahead, up = max(w[0] for w in way), max(w[1] for w in way)
            c.check(f"{form} moves him", ahead >= far and up >= high, (said, round(ahead, 2), round(up, 2)))
            c.check(f"{form} doesn't carry him off", ahead < 12 and up < 2.5, (round(ahead, 2), round(up, 2)))
    finally:
        c.hud(True)
        c.view("first")
        rest(c)

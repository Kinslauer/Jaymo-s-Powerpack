"""The people of Kingdoms: who they are, what they say, and what they do about you and each other."""
import math
import re
import time

import crew
from scene import *

TONGUES = "common northern southern wildwood blossom old orcish hornkin".split()
ROWS = {"class": "net.minecraft.client.Minecraft", "field": "instance.gui.screen.jaymoskingdoms$rows"}
FIGHT_MODE = {"class": "com.jaymospowers.client.fight.FightModeClient", "field": "engaged"}


def person(c, tag, dx, dz, temper, sex="female"):
    """A townsperson of this temper, standing dx, dz from the middle of the floor and facing the player (who stands in it)."""
    x, y, z = c.centre
    # (made without NBT, or MCA gives them no face, name or clothes of their own)
    # (right by the player and never tagged before: the newest one, not someone who already stands there. The temper goes to
    # whoever is nearest the player)
    c.op(f"summon mca:{sex}_villager ~ ~ ~0.7")
    c.op(f"tag @e[type=mca:{sex}_villager,tag=!crew_person,sort=nearest,limit=1] add {tag}")
    c.op(f"tag @e[tag={tag},sort=nearest,limit=1] add crew_person")
    c.op(f"kingdom temperament {temper}")
    c.op(f"tp @e[tag={tag},sort=nearest,limit=1] {x + dx} {y + 1} {z + dz} facing entity @s")


def where(c, tag):
    """Where the one with this tag is now, or None."""
    out = c.op(f"data get entity @e[tag={tag},sort=nearest,limit=1] Pos").split("data:")
    at = [float(v) for v in re.findall(r"-?\d+\.?\d*(?:E-?\d+)?", out[1])] if len(out) > 1 else []
    return at if len(at) == 3 else None


def off(a, b):
    """How far apart two places are over the ground; far away if either is missing."""
    return math.hypot(a[0] - b[0], a[2] - b[2]) if a and b else 999


def far(c, tag):
    return off(where(c, tag), c.state().get("pos"))


def face(c, tag):
    at = where(c, tag)
    if at:
        c.look_at((at[0], at[1] + 1.5, at[2]))
    return at


def health(c):
    return float(str(c.state().get("health", "0")).split("/")[0])


def hp(c, tag):
    """Their health, or 0 once they are gone."""
    m = re.search(r"data: (-?[\d.]+)", c.op(f"data get entity @e[tag={tag},sort=nearest,limit=1] Health"))
    return float(m[1]) if m else 0.0


def told(c, tag, key):
    """Whether the last thing this one said to the player is a line of this kind (it is drawn over their head, so no screen has it)."""
    at = where(c, tag)
    them = sorted(c.near("", 32), key=lambda n: off(n["pos"], at))[:1]
    lines = crew.call("peek", **{"class": "com.jaymoskingdoms.client.SpeechBubbles", "field": "TO_YOU"}).get("value", "")
    last = them and re.search(rf"\b{them[0]['id']}=Heard\[text=(.*?), at=\d+\]", lines, re.S)
    return bool(last) and key in last[1]


def tongues(c):
    for t in TONGUES:
        c.op(f"kingdom language set @s {t} 200")


def combat(c, on):
    """Tab until combat mode is as asked; whether it got there."""
    at = lambda: str(crew.call("peek", **FIGHT_MODE).get("value")) == str(on).lower()
    for _ in range(5):
        if at():
            return True
        c.key("key.jaymospowers.toolbelt")
        c.until(at, 4, .2)
    return at()


def front(c):
    """The camera in front of the player's face: a key of its own in this pack (F5 goes past it)."""
    at = lambda: crew.call("camera").get("camera") == "THIRD_PERSON_FRONT"
    for _ in range(3):
        if at():
            break
        c.key("key.jaymospowers.front_camera")
        c.until(at, 3, .2)
    return c.check("the camera looks at the player's face", at(), crew.call("camera"))


def mortal(c):
    """Survival, and too tough to die of it."""
    c.op("effect give @s minecraft:resistance 600 2 true")
    c.op("gamemode survival @s")


def close(c, tag, want=2.0, tries=12):
    """Walks up to them until within `want` blocks; how near that came."""
    for _ in range(tries):
        if far(c, tag) <= want:
            break
        face(c, tag)
        c.key("key.forward", 250)
    return far(c, tag)


def strike(c, tag, tries=12):
    """Blows with what is in hand until one lands."""
    was = hp(c, tag)
    for _ in range(tries):
        # (a fist reaches no further than an arm, and folk wander off between blows)
        close(c, tag, tries=4)
        face(c, tag)
        c.attack()
        time.sleep(.8)
        if hp(c, tag) < was:
            return True
    return False


def house(c, dx, dz, shut):
    """A plank room 7 by 7, its one door on the side toward the player. Gives back a test of who is in it."""
    x, y, z = c.centre[0] + dx, c.centre[1], c.centre[2] + dz
    c.op(f"fill {x - 3} {y} {z - 3} {x + 3} {y + 4} {z + 3} minecraft:oak_planks hollow")
    for half, up in (("lower", 1), ("upper", 2)):
        c.op(f"setblock {x} {y + up} {z - 3} minecraft:oak_door[facing=south,half={half},open={'false' if shut else 'true'}]")
    c.op(f"setblock {x} {y + 3} {z} minecraft:lantern[hanging=true]")
    return lambda at: bool(at) and abs(at[0] - x - .5) < 3 and abs(at[2] - z - .5) < 3 and abs(at[1] - y - 1) < 3


@scene("people-first-words", prs=[4344, 4336, 2905], needs="A stranger is met: you introduce yourself, they give their name once, and Leave ends the talk")
def first_words(c):
    names = lambda: c.op('data get entity @s "fabric:attachments"."jaymoskingdoms:known_names"').count("[I;")

    def rows():
        up = crew.call("peek", **ROWS).get("value") or ""
        return re.findall(r"[\w.:/-]+", up) if up.startswith("[") else []
    talking = lambda: "InteractScreen" in str(c.state().get("screen"))
    refused = lambda: "jk:withheld_leave" in rows()

    def read_on(test, seconds):
        # (every line waits for a click; clicked in the corner, so no answer is picked by it. With no talk open it would be a punch)
        end = time.time() + seconds
        while time.time() < end and not test() and talking():
            crew.call("mouse", button="left", x=4, y=4)
            time.sleep(1)
        return test()

    def pick(row):
        """The number beside this row of the list; 0 is the last one, Leave or Back."""
        now = rows()
        c.key(str(now.index(row) + 1) if row in now else "0")
        time.sleep(1)

    tries = []
    for n in range(3):
        # (some will not give their name to some bloods, and that is meant: another is asked before it counts as broken)
        c.stage()
        tongues(c)
        c.view("first")
        tag, before, seen = f"crew_stranger{n}", names(), {}
        person(c, tag, 0, 2.5, "brave")
        time.sleep(1)

        def talk(c):
            for _ in range(4):
                face(c, tag)
                c.use()
                seen["open"] = c.until(talking, 5)
                if seen["open"]:
                    break
            if not seen["open"]:
                return
            read_on(lambda: "jk:introduce" in rows() or "jk:business" in rows(), 20)
            if "jk:business" in rows():
                # (a wary one asks your business before your name)
                pick("jk:business")
                read_on(lambda: "jk:introduce" in rows(), 20)
            seen["asked"] = "jk:introduce" in rows()
            time.sleep(1)
            if seen["asked"]:
                pick("jk:introduce")
            seen["named"] = read_on(lambda: names() > before or refused(), 20) and names() > before
            seen["refused"] = refused()
            read_on(lambda: rows() and "jk:introduce" not in rows(), 15)
            seen["rows"] = rows()
            time.sleep(2)
            for _ in range(3):
                # (0 is Back on a list within the list: then it is pressed again)
                if talking():
                    pick("jk:withheld_leave")
                    read_on(lambda: not talking(), 6)
            seen["left"] = not talking()
        c.film("a talk with a stranger: their line stands in a box, a numbered list offers ways to introduce yourself, they answer with their "
               "name and do not greet you all over again, then the talk closes", 20, talk)
        c.close()
        tries.append(seen)
        if seen.get("refused"):
            c.note(f"stranger {n + 1} kept their name to themselves: {seen['rows']}")
        else:
            break
    best = tries[-1]
    c.check("a right click opens the talk", best.get("open"), tries)
    c.check("a stranger's list offers to introduce yourself", best.get("asked"), tries)
    c.check("they give their name and you know it from then on", best.get("named"), tries)
    c.check("once named, the list no longer offers to introduce yourself", best.get("named") and "jk:introduce" not in best["rows"], best.get("rows"))
    c.check("Leave ends the talk", best.get("open") and best.get("left"), best.get("rows"))


@scene("people-puts-out-fire", prs=[4004], needs="You are on fire in front of someone: they run over and beat the flames out")
@in_survival
def fire(c):
    c.stage()
    tongues(c)
    person(c, "crew_helper", 0, 8, "dutiful")
    c.op("effect give @s minecraft:resistance 600 4 true")
    c.op("gamemode survival @s")
    face(c, "crew_helper")
    burning = lambda: int((re.findall(r"data: (-?\d+)", c.op("data get entity @s Fire")) or [0])[0])
    seen = []

    def burn(c):
        c.op("setblock ~ ~ ~ minecraft:lava")
        c.until(lambda: burning() > 200, 5, .1)
        c.op("fill ~-5 ~ ~-5 ~5 ~1 ~5 minecraft:air replace minecraft:lava")
        end = time.time() + 20
        while time.time() < end:
            seen.append((burning(), round(far(c, "crew_helper"), 1)))
            face(c, "crew_helper")
            if seen[-1][0] <= 0:
                return
            time.sleep(.2)
    c.film("the player burns; a townsperson shouts, runs up and beats at them, and the flames go out with a puff of smoke", 14, burn)
    lit = [s for s in seen if s[0] > 0]
    c.check("the player was well alight", lit and lit[0][0] > 150, seen[:3])
    # lava burns for 300 ticks: gone with a good part of it left, and with them beside you, is their doing
    c.check("the fire was put out long before it would have burned out", lit and seen[-1][0] <= 0 and lit[-1][0] > 40, seen[-4:])
    c.check("they had come right up to the player", seen and seen[-1][1] < 4, seen[-1:])


@scene("people-drawn-bow", prs=[4004], needs="Hold a drawn bow on someone: the timid run from it, the proud fold their arms and dare you")
def drawn_bow(c):
    for temper, line, label in (("timid", "aim.flee", "a timid one gasps, cries out and runs from the bow"), ("proud", "aim.dare", "a proud one stands there, folds their arms and dares you to shoot")):
        c.stage()
        tongues(c)
        tag = "crew_" + temper
        person(c, tag, 0, 7, temper)
        c.op("item replace entity @s hotbar.0 with minecraft:bow")
        c.op("item replace entity @s hotbar.1 with minecraft:air")
        c.key("key.hotbar.1")
        time.sleep(1)
        start, steps, said, after = face(c, tag), [], [], []

        def aim(c):
            c.hold("key.use")
            end = time.time() + 12
            while time.time() < end and (not steps or steps[-1] < 6):
                steps.append(round(off(face(c, tag), start), 1))
                if said:
                    after.append((round(time.time() - said[0], 1), steps[-1]))
                elif told(c, tag, line):
                    said.append(time.time())
                time.sleep(.3)
            # (another slot, so the arrow is never loosed)
            c.key("key.hotbar.2"); time.sleep(.3); c.let_go("key.use")
        c.film(label, 12, aim)
        c.check(f"the {temper} one says something about the bow", said, steps[-3:])
        if temper == "timid":
            c.check("the timid one runs", steps and max(steps) >= 5, steps)
        else:
            c.check("the proud one stands still to dare the player", after and max(d for t, d in after if t <= 3 or t == after[0][0]) < 1.5, after)
            c.check("the proud one does not stroll off with the bow still on them", said and steps and max(steps) < 4, steps)


@scene("people-thrown-stone", prs=[2661], needs="Something you throw lands with a thud: the townsfolk near it turn and walk over to look")
@in_survival
def thrown(c):
    c.stage()
    x, y, z = c.centre
    folk = {"crew_look0": (8, 4), "crew_look1": (8, -4), "crew_look2": (12, 0)}
    for tag, (dx, dz) in folk.items():
        person(c, tag, dx, dz, "dutiful")
    # (the light and the words of a blood waking in someone newly made: over first)
    time.sleep(8)
    c.op("gamemode survival @s")
    c.op("item replace entity @s weapon.mainhand with minecraft:snowball 8")
    spot, went = (x + 8, y + 1, z), []

    def throw(c):
        for _ in range(2):
            # (back to their places, or they have strolled out of hearing)
            for tag, (dx, dz) in folk.items():
                c.op(f"tp @e[tag={tag},sort=nearest,limit=1] {x + dx} {y + 1} {z + dz} facing {x + 2 * dx - 8} {y + 2} {z + 2 * dz}")
            c.look_at((x + 9.5, y + 1, z))
            time.sleep(.5)
            c.use()
            nearest, end = {}, time.time() + 9
            while time.time() < end:
                for tag in folk:
                    nearest[tag] = min(nearest.get(tag, 99), round(off(where(c, tag), spot), 1))
                time.sleep(.3)
            went.append(nearest)
    c.film("a snowball lands between three townsfolk with their backs to it: they turn to it, and some walk over, look about a moment and go on", 20, throw)
    c.check("somebody went to look", any(d <= 2.5 for n in went for d in n.values()), went)
    c.check("at least two of the three went to look at one thud", any(sum(d <= 2.5 for d in n.values()) >= 2 for n in went), went)


@scene("people-monk", prs=[4189], needs="A guardian monk: habit and glaive, a word when clicked, and his glaive for whoever strikes him")
@in_survival
def monk(c):
    c.stage()
    tongues(c)
    c.op("kingdom monk")
    tag = "jaymoskingdoms_guardian_monk"
    if not c.check("a monk stands his post", c.until(lambda: where(c, tag), 10)):
        return
    c.op("tp @s ~ ~ ~-4 0 0")
    time.sleep(1)
    # (on his back while there is nobody to fight: the pack keeps a weapon put by of its own, not in the hand's slot)
    held = lambda: c.op(f"data get entity @e[tag={tag},sort=nearest,limit=1] equipment.mainhand")
    worn = held() + c.op(f'data get entity @e[tag={tag},sort=nearest,limit=1] "fabric:attachments"."jaymoskingdoms:put_by_weapons"')
    c.check("he carries an iron naginata, in hand or on his back", "iron_naginata" in worn, worn)
    c.hud(False)
    face(c, tag)
    c.film("a monk in a brown, grey or blue habit with a long glaive, both worn and held as they should be", 5)
    c.hud(True)
    close(c, tag)

    def click(c):
        close(c, tag)
        face(c, tag)
        c.use()
        c.until(lambda: told(c, tag, "guardian_monk"), 8)
    c.film("a click: he says a word, no menu opens", 6, click)
    c.check("he has a word for you", told(c, tag, "guardian_monk"))
    mortal(c)
    full, struck, drew = health(c), [], []

    def fight(c):
        struck.append(strike(c, tag))
        end = time.time() + 15
        while time.time() < end:
            face(c, tag)
            struck.append(health(c))
            drew.append("iron_naginata" in held())
            time.sleep(.5)
    c.film("struck, the monk turns on the player and fights with his glaive", 18, fight)
    c.check("the player's blow landed", struck[:1] == [True], f"{struck[:1]}, {far(c, tag):.1f} blocks off")
    c.check("the naginata is in his hands to fight with", any(drew), drew)
    c.check("the monk hurt the player back", struck[1:] and min(struck[1:]) < full, struck[1:])


@scene("people-panic-hide", prs=[3808, 4146], needs="Blood in the street: the townsfolk scream, run into the nearest house and keep inside")
def panic(c):
    c.stage()
    # (the town's people are who this is about: founded out past the floor, so no shed is raised on it)
    c.op("tp @s ~ ~ ~-34")
    c.check("a village is founded here", "Founded the village" in c.op("kingdom found village"))
    c.op("tp @s ~ ~ ~34 0 0")
    inside = house(c, 0, 14, shut=False)
    for i, dx in enumerate((-3, 0, 3)):
        person(c, f"crew_victim{i}", dx, 3, "dutiful", "male")
    folk = [f"crew_folk{i}" for i in range(4)]
    for tag, (dx, dz), temper in zip(folk, ((-8, 5), (8, 5), (-7, 8), (7, 8)), ("timid", "cheerful", "gloomy", "devout")):
        person(c, tag, dx, dz, temper)
    c.op("item replace entity @s weapon.mainhand with minecraft:iron_sword")
    # (on a block: seen over their heads)
    c.op("setblock ~ ~2 ~-6 minecraft:smooth_stone")
    c.op("tp @s ~ ~3 ~-6 0 12")
    time.sleep(1)
    spots = {t: where(c, t) for t in folk}
    c.check("all four bystanders are there, none of them in the house yet", all(spots.values()) and not any(map(inside, spots.values())), spots)
    count = lambda: sum(inside(where(c, t)) for t in folk)
    most, alarm = [], []

    def blood(c):
        for i in range(3):
            c.attack()
            c.op(f"damage @e[tag=crew_victim{i},sort=nearest,limit=1] 3 minecraft:player_attack by @s")
            time.sleep(1.2)
            # (who the town's own panic has sent to hide)
            alarm.append(c.op("crewpeek com.jaymoskingdoms.Panics IN"))
        c.until(lambda: most.append(count()) or most[-1] == 4, 30, 1)
        alarm.append(c.op("crewpeek com.jaymoskingdoms.Panics IN"))
    c.film("three people are cut down at in the open; the others scream and run in at the house's door instead of standing about", 30, blood)
    c.check("the bloodshed sets off the town's panic", any("=" in a for a in alarm), alarm[-1:])
    c.check("at least three of the four bystanders hid in the house", most and max(most) >= 3, most)
    c.op("tp @s ~ ~ ~10 0 25")
    stayed = []
    c.film("the house with the door shut behind them, nobody left standing in the open", 6,
           lambda c: c.until(lambda: stayed.append(count()) and False, 5, 1))
    c.check("they keep inside", stayed and min(stayed) >= 3, stayed)


@scene("people-neighbours", prs=[2693], needs="Two townsfolk meet: they stand face to face, talk in one colour and act it out; another two come to blows")
def neighbours(c):
    for kind, label in (("chat", "two neighbours walk up to each other, stand face to face and talk in turn, both in chat boxes of one colour, their hands going as they speak"),
                        ("fight", "two neighbours quarrel in red words, then shove and strike each other")):
        c.stage()
        tongues(c)
        a, b = f"crew_{kind}_a", f"crew_{kind}_b"
        # (near enough for the words over their heads to be read)
        # (and lower than the map in the corner, which hid one of their heads)
        person(c, a, -4, 5.5, "cheerful")
        person(c, b, 4, 5.5, "proud", "male")
        gap = lambda: off(where(c, a), where(c, b))
        apart, near = gap(), []
        c.look(0, 0)

        def meet(c):
            near.append(c.op(f"kingdom neighbours {kind}"))
            end = time.time() + 20
            while time.time() < end:
                near.append(round(gap(), 1))
                time.sleep(.5)
        c.film(label, 20, meet)
        c.check(f"{kind}: they came together from across the floor", apart > 6 and min(near[1:]) < 3.5, near)
        if kind == "chat":
            c.check("they stayed together to talk", sum(d < 4 for d in near[1:]) >= 8, near[1:])
        else:
            # (nobody is hurt in a quarrel, but every shove and blow knocks the other back)
            first = next((i for i, d in enumerate(near[1:]) if d < 3.5), 0)
            c.check("a shove or a blow knocked them apart", max(near[1 + first:]) > min(near[1 + first:]) + 1, near[1:])


@scene("people-karma-marks", prs=[2720], needs="Your deeds show on your face: gold for light, grey and sallow for blood and malice; crows circle the bloody")
@in_survival
def karma(c):
    # (wide: the crows come from 30 to 40 blocks off, and look for the ground there)
    c.stage(size=48)
    c.op("kingdom karma clear")
    c.op("kingdom karma purity 100")
    c.op("gamemode survival @s")
    time.sleep(2)
    c.look(0, 0)
    front(c)
    # (the marks are small: the camera right up to the face)
    c.op("attribute @s minecraft:camera_distance base set 1.6")
    try:
        c.hud(False)
        c.film("the player's plain face, close up: no marks", 3)
        c.check("no crows before any blood", not c.near("jaymoskingdoms:crow", 64))
        c.op("kingdom karma light 100")
        time.sleep(3)
        c.film("light: the same face, its skin warmed with gold", 3)
        c.op("kingdom karma light 0")
        c.op("kingdom karma blood 100")
        time.sleep(3)
        c.film("blood: the face gone grey, dark rings under the eyes", 3)
        c.op("kingdom karma malice 100")
        time.sleep(3)
        c.film("blood and malice: sallow too, a low scowling brow and a crooked mouth", 3)
    finally:
        c.op("attribute @s minecraft:camera_distance base set 4")
    c.view("first")
    # (the hand is part of the on-screen display: hidden with it. An empty hand hangs out of sight until the fists are up)
    c.hud(True)
    c.look(90, 20)
    c.check("the fists are up, to be seen", combat(c, True))
    time.sleep(1)
    c.film("the player's own bare hands in first person, raised: they wear the marks as well, grey and sallow", 3)
    combat(c, False)
    c.hud(False)
    crows = c.until(lambda: c.near("jaymoskingdoms:crow", 30), 40)
    c.look(90, -50)
    c.film("black crows wheel over the player's head", 6)
    c.check("crows come to circle a bloody player", crows, [(n["name"], n["dist"]) for n in crows or []])
    c.op("kingdom karma clear")
    c.op("kingdom karma purity 100")
    c.hud(True)


@scene("people-skeleton-bodies", prs=[4156], needs="Four skeletons with bodies of their own; a Cavegrown's crust takes three blows, a Bronze Guard's shield stops arrows from the front")
def skeletons(c):
    looks = {"cavegrown": "a skeleton crusted over with dripstone", "ragbones": "a skeleton in the last rags of what it was",
             "stagbone": "a skeleton with antlers and a bow", "bronze_guard": "a skeleton in old bronze with a round shield and a copper sword"}
    for body, look in looks.items():
        tag = "crew_" + body
        # (a floor of its own for each: what is left of the last one lies where the next egg is clicked)
        c.stage(time_of_day="midnight")
        c.op("effect give @s minecraft:night_vision 600 0 true")
        x, y, z = c.centre
        c.view("first")
        tried = []
        for _ in range(3):
            c.op(f"item replace entity @s weapon.mainhand with jaymoskingdoms:{body}_spawn_egg")
            c.until(lambda: body in str(c.state().get("hand")), 5)
            c.look_at((x + .5, y + 1, z + 3.5))
            time.sleep(.5)
            at = c.state()
            tried.append((at.get("hand"), at.get("aim"), at.get("screen")))
            c.use()
            made = c.until(lambda: [n for n in c.near("skeleton", 10) if n["name"] == body.replace("_", " ").title()], 6)
            if made:
                break
        if not c.check(f"the {body} egg makes one, by its own name", made, [n["name"] for n in c.near("skeleton", 10)] + tried):
            continue
        c.op(f"tag @e[type=minecraft:skeleton,sort=nearest,limit=1] add {tag}")
        pose = f"data merge entity @e[tag={tag},sort=nearest,limit=1] {{NoAI:1b,PersistenceRequired:1b,Rotation:[%df,0f]}}"
        c.op(pose % 180)
        c.op(f"tp @e[tag={tag},sort=nearest,limit=1] {x + .5} {y + 1} {z + 4.5}")
        c.op("item replace entity @s weapon.mainhand with minecraft:air")
        face(c, tag)
        c.hud(False)
        c.film(f"{body}: {look}", 4)
        c.hud(True)
        if body == "cavegrown":
            took = [hp(c, tag)]

            def blows(c):
                # (by command: every one of them has to land)
                for _ in range(4):
                    c.attack()
                    c.op(f"damage @e[tag={tag},sort=nearest,limit=1] 5 minecraft:player_attack by @s")
                    time.sleep(1.5)
                    took.append(hp(c, tag))
            c.op("tp @s ~ ~ ~-4")
            c.film("struck four times: stone flies off it at each of the first three, its crust gone at the third", 7, blows)
            c.op(f"tp @s {x} {y + 1} {z} 0 0")
            c.check("the crust takes three blows, the fourth hurts", took[0] == took[1] == took[2] == took[3] > took[4], took)
        if body == "bronze_guard":
            c.op("item replace entity @s weapon.mainhand with minecraft:bow")
            for turn, side in ((180, "front"), (0, "back")):
                c.op(pose % turn)
                time.sleep(1)
                was = hp(c, tag)

                def shoot(c):
                    for _ in range(2):
                        face(c, tag)
                        c.use(2500)
                        time.sleep(1)
                c.film(f"two arrows at the Bronze Guard's {side}: " + ("they clang off its shield" if turn else "they go in"), 7, shoot)
                now = hp(c, tag)
                c.check("arrows from the front do nothing" if turn else "arrows in the back hurt", now == was if turn else now < was, f"{was} -> {now}")


@scene("people-horses", prs=[2778], needs="The kingdoms' seven horse breeds, and a gallop on one: mounted by hand, gaits on the wheel")
def horses(c):
    c.stage()
    c.view("first")
    x, y, z = c.centre
    newest = "@e[type=!minecraft:player,type=!minecraft:item,sort=nearest,limit=1]"
    breeds = "destrier courser palfrey draft steppe_pony desert_horse clan_charger".split()
    for i, b in enumerate(breeds):
        c.op(f"kingdom horse {b}")
        c.op(f"tag {newest} add crew_{b}")
        c.op(f"data merge entity @e[tag=crew_{b},sort=nearest,limit=1] {{NoAI:1b,Rotation:[90f,0f]}}")
        c.op(f"tp @e[tag=crew_{b},sort=nearest,limit=1] {x - 12 + 4 * i} {y + 1} {z + 8}")
    there = [b for b in breeds if off(where(c, "crew_" + b), (x, y, z)) < 20]
    c.check("all seven breeds are there", len(there) == 7, there)
    c.hud(False)
    c.look(58, 5)

    def pan(c):
        # (in small steps: one long turn is counted in drawn frames, and goes on for minutes)
        for yaw in range(58, -59, -4):
            c.look(yaw, 5)
            time.sleep(.35)
    c.film("seven saddled horses in a row from the heavy destrier to the small steppe pony, each of its own build and coat, standing on the ground", 10, pan)
    c.hud(True)

    c.stage()
    x, y, z = c.centre
    c.op(f"fill {x - 6} {y + 1} {z + 23} {x + 6} {y + 4} {z + 23} minecraft:smooth_stone")
    c.op(f"tp @s {x} {y + 1} {z - 21} 0 0")
    time.sleep(1)
    c.op("kingdom horse courser")
    c.op(f"tag {newest} add crew_mount")
    riding = lambda: "Entity" in c.op("data get entity @s RootVehicle")
    tries = []

    def mount(c):
        # (a horse that does not know you may shy a time or two; then it stands for ten seconds)
        for _ in range(6):
            c.op("tp @e[tag=crew_mount,sort=nearest,limit=1] ~ ~ ~2 90 0")
            time.sleep(.5)
            at = where(c, "crew_mount")
            if at:
                c.look_at((at[0], at[1] + 1, at[2]))
            time.sleep(.2)
            tries.append(c.state().get("aim"))
            c.use()
            if c.until(riding, 4):
                return
    c.film("a right click on a saddled horse: the player climbs up into the saddle", 6, mount)
    if not c.check("a right click puts the player in the saddle", riding(), tries):
        return
    c.view("behind")
    c.look(0, 10)
    start, went = c.state()["pos"][2], []

    def ride(c):
        c.hold("key.forward")
        for _ in range(3):
            crew.call("scroll", by=1); time.sleep(.5)
        c.until(lambda: went.append(round(c.state()["pos"][2] - start, 1)) or went[-1] > 34, 20, .3)
        c.let_go("key.forward")
    c.film("a gallop across the floor: the rider sits in the saddle, the horse's legs match its speed, and the box at the lower right names the breed and gait", 10, ride)
    c.check("the horse carries them across", went and max(went) > 20, went)
    c.check("still in the saddle at the end", riding())
    c.view("first")


@scene("people-scrap", prs=[2930, 3578], needs="Hit a brave one: they hit back and say who they are busy with; put your fists down and they answer that")
@in_survival
def scrap(c):
    c.stage()
    tongues(c)
    c.view("first")
    person(c, "crew_brave", 0, 2, "brave", "male")
    c.op("item replace entity @s weapon.mainhand with minecraft:air")
    mortal(c)
    full, seen, busy, gap, modes, answer, dark = health(c), [], [], [], [], [], set()

    def fight(c):
        seen.append(strike(c, "crew_brave"))
        end = time.time() + 12
        while time.time() < end:
            face(c, "crew_brave")
            gap.append(round(far(c, "crew_brave"), 1))
            if not busy and gap[-1] < 2.5:
                c.use()
                time.sleep(.5)
                if told(c, "crew_brave", "fight.you"):
                    busy.append(True)
            seen.append(health(c))
            # (folk fight with what is in their blood, and some of it blinds: seen and noted, then lifted, or the film is black)
            for e in ("blindness", "darkness"):
                if "Removed" in c.op(f"effect clear @s minecraft:{e}"):
                    dark.add(e)
            time.sleep(.4)
    c.film("the player punches a brave townsman: he squares up, comes on and punches back, and a click on him gets an angry line, not a menu", 16, fight)
    if dark:
        c.note(f"he fought with {' and '.join(sorted(dark))} from his blood; it was lifted for the film")
    c.check("the player's blow landed", seen[0])
    c.check("he hits back", min(seen[1:]) < full, seen[1:])
    c.check("a brave one stands his ground: he does not run off first", gap and max(gap) < 6, gap)
    c.check("asked to talk, he says he is busy fighting you", busy)
    c.check("the player can square up (Tab)", combat(c, True))

    def down(c):
        face(c, "crew_brave")
        modes.append(combat(c, False))
        answer.append(c.until(lambda: face(c, "crew_brave") and told(c, "crew_brave", "jaymoskingdoms.holster"), 10))
    c.film("the player stops fighting (Tab): within five seconds the man answers it, letting it go or saying it is too late for that", 12, down)
    c.check("the player has put the fists down", modes[0])
    c.check("he answers the player standing down", answer[0],
            [c.op("crewpeek com.jaymoskingdoms.HolsterCalm " + f)[-200:] for f in ("SINCE", "DUE", "DONE")])


@scene("people-quake", prs=[2660, 2659], needs="An earthquake: a jolt, then shaking, and the people indoors run out into the open")
def quake(c):
    c.stage()
    x, y, z = c.centre
    # (something for the cracks to open in)
    c.op(f"fill {x - 24} {y - 5} {z - 24} {x + 24} {y - 1} {z + 24} minecraft:stone")
    inside = house(c, 0, 12, shut=True)
    folk = [f"crew_home{i}" for i in range(4)]
    for tag, (dx, dz) in zip(folk, ((-1, 11), (1, 11), (-1, 13), (1, 13))):
        person(c, tag, dx, dz, "dutiful")
    time.sleep(6)
    count = lambda: sum(inside(where(c, t)) for t in folk)
    c.check("they keep indoors until it shakes", count() >= 3, count())
    c.look(0, 5)
    began, out = time.time(), {}

    def look(c):
        for t in folk:
            at = where(c, t)
            # (by where they stand, not by walls: the house may well come down)
            if at and t not in out and not (abs(at[0] - x - .5) < 3.6 and abs(at[2] - z - 12.5) < 3.6):
                out[t] = round(time.time() - began, 1)
        return len(out) == 4

    def shake(c):
        c.op("kingdom disaster quake")
        c.until(lambda: look(c), 40, .5)
    c.film("a boom and one sharp jolt, a pause, then the view shakes; the house door opens and the people run out onto open ground", 25, shake)
    c.check("at least three of the four ran out", len(out) >= 3, out)
    # (nobody goes to the door and back in again: the walls come down half a minute on)
    soon = [t for t in out.values() if t <= min(out.values()) + 12]
    c.check("they all ran at once, none left dithering in the doorway", len(soon) >= 3, out)
    c.op("kingdom disaster clear")

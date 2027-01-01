"""The people of Kingdoms: who they are, what they say, and what they do about you and each other."""
import math
import re
import time

import crew
from scene import *

TONGUES = "common northern southern wildwood blossom old orcish hornkin".split()
ROWS = {"class": "net.minecraft.client.Minecraft", "field": "instance.gui.screen.jaymoskingdoms$rows"}


def person(c, tag, dx, dz, temper, sex="female"):
    """A townsperson of this temper, standing dx, dz from the middle of the floor and facing the player (who stands in it)."""
    x, y, z = c.centre
    # (made without NBT, or MCA gives them no face, name or clothes of their own)
    c.op(f"summon mca:{sex}_villager ~ ~ ~2")
    c.op(f"tag @e[type=mca:{sex}_villager,sort=nearest,limit=1] add {tag}")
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


def mortal(c):
    """Survival, and too tough to die of it."""
    c.op("effect give @s minecraft:resistance 600 2 true")
    c.op("gamemode survival @s")


def strike(c, tag, tries=12):
    """Blows with what is in hand until one lands."""
    was = hp(c, tag)
    for _ in range(tries):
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
    c.stage()
    tongues(c)
    c.view("first")
    names = lambda: c.op('data get entity @s "fabric:attachments"."jaymoskingdoms:known_names"').count("[I;")
    rows = lambda: crew.call("peek", **ROWS).get("value", "")
    talking = lambda: "InteractScreen" in str(c.state().get("screen"))

    def read_on(test, seconds):
        # (every line waits for a click; clicked in the corner, so no answer is picked by it)
        end = time.time() + seconds
        while time.time() < end and not test():
            crew.call("mouse", button="left", x=4, y=4)
            time.sleep(1)
        return test()

    before = names()
    for n, dx in enumerate((-2, 2)):
        # (some will not give their name to some bloods: a second one is asked before it counts as broken)
        person(c, f"crew_stranger{n}", dx, 3, "dutiful")
        seen = {}

        def talk(c):
            face(c, f"crew_stranger{n}")
            c.use()
            seen["open"] = c.until(talking, 15)
            seen["asked"] = read_on(lambda: "jk:introduce" in rows(), 20)
            time.sleep(2)
            c.key("2")
            seen["named"] = read_on(lambda: names() > before, 20)
            read_on(lambda: "jk:" in rows() and "jk:introduce" not in rows(), 15)
            time.sleep(2)
            seen["rows"] = rows()
            c.key("0")
            seen["left"] = read_on(lambda: not talking(), 15)
        c.film("a talk with a stranger: their line stands in a box, a numbered list offers ways to introduce yourself, they answer with their "
               "name and do not greet you all over again, then the talk closes", 20, talk)
        c.close()
        if seen.get("named") or not seen.get("open"):
            break
    c.check("a right click opens the talk", seen.get("open"), c.state().get("screen"))
    c.check("a stranger's list offers to introduce yourself", seen.get("asked"), rows())
    c.check("they give their name and you know it from then on", seen.get("named"), f"{before} known before, {names()} now")
    c.check("0 leaves the talk", seen.get("left"), seen.get("rows"))


@scene("people-puts-out-fire", prs=[4004], needs="You are on fire in front of someone: they run over and beat the flames out")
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
        start, steps, said = face(c, tag), [], []

        def aim(c):
            c.hold("key.use")
            end = time.time() + 12
            while time.time() < end and (not steps or steps[-1] < 6):
                steps.append(round(off(face(c, tag), start), 1))
                if not said and told(c, tag, line):
                    said.append(line)
                time.sleep(.3)
            # (another slot, so the arrow is never loosed)
            c.key("key.hotbar.2"); time.sleep(.3); c.let_go("key.use")
        c.film(label, 12, aim)
        c.check(f"the {temper} one says something about the bow", said, steps[-3:])
        if temper == "timid":
            c.check("the timid one runs", steps and max(steps) >= 5, steps)
        else:
            c.check("the proud one stays where they are", steps and max(steps) < 4, steps)


@scene("people-thrown-stone", prs=[2661], needs="Something you throw lands with a thud: the townsfolk near it turn and walk over to look")
def thrown(c):
    c.stage()
    x, y, z = c.centre
    folk = {"crew_look0": (8, 6), "crew_look1": (8, -6), "crew_look2": (14, 0)}
    for tag, (dx, dz) in folk.items():
        person(c, tag, dx, dz, "dutiful")
    c.op("gamemode survival @s")
    c.op("item replace entity @s weapon.mainhand with minecraft:snowball 8")
    spot, nearest = (x + 8, y + 1, z), {}

    def throw(c):
        for _ in range(2):
            c.look_at((x + 9.5, y + 1, z))
            c.use()
            end = time.time() + 9
            while time.time() < end:
                for tag in folk:
                    nearest[tag] = min(nearest.get(tag, 99), round(off(where(c, tag), spot), 1))
                time.sleep(.3)
    c.film("a snowball lands between three townsfolk: they turn to it, and some walk over, look about a moment and go on", 18, throw)
    c.check("at least two of the three went to look", sum(d <= 3.5 for d in nearest.values()) >= 2, nearest)


@scene("people-monk", prs=[4189], needs="A guardian monk: habit and glaive, a word when clicked, and his glaive for whoever strikes him")
def monk(c):
    c.stage()
    tongues(c)
    c.op("kingdom monk")
    tag = "jaymoskingdoms_guardian_monk"
    if not c.check("a monk stands his post", c.until(lambda: where(c, tag), 10)):
        return
    c.op("tp @s ~ ~ ~-4 0 0")
    time.sleep(1)
    worn = c.op(f"data get entity @e[tag={tag},sort=nearest,limit=1] equipment")
    c.check("he carries an iron naginata", "iron_naginata" in worn, worn)
    c.hud(False)
    face(c, tag)
    c.film("a monk in a brown, grey or blue habit with a long glaive, both worn and held as they should be", 5)
    c.hud(True)
    c.until(lambda: far(c, tag) < 2.5 or (face(c, tag) and c.key("key.forward", 250) and False), 15)

    def click(c):
        face(c, tag)
        c.use()
        c.until(lambda: told(c, tag, "guardian_monk"), 8)
    c.film("a click: he says a word, no menu opens", 6, click)
    c.check("he has a word for you", told(c, tag, "guardian_monk"))
    mortal(c)
    full, struck = health(c), []

    def fight(c):
        struck.append(strike(c, tag))
        end = time.time() + 15
        while time.time() < end:
            face(c, tag)
            struck.append(health(c))
            time.sleep(.5)
    c.film("struck, the monk turns on the player and fights with his glaive", 18, fight)
    c.check("the player's blow landed", struck[:1] == [True], struck[:1])
    c.check("the monk hurt the player back", struck[1:] and min(struck[1:]) < full, struck[1:])


@scene("people-panic-hide", prs=[3808, 4146], needs="Blood in the street: the townsfolk scream, run into the nearest house and keep inside")
def panic(c):
    c.stage()
    inside = house(c, 0, 14, shut=False)
    for i, dx in enumerate((-3, 0, 3)):
        person(c, f"crew_victim{i}", dx, 2, "dutiful", "male")
    folk = [f"crew_folk{i}" for i in range(4)]
    for tag, (dx, dz), temper in zip(folk, ((-8, 5), (8, 5), (-7, 8), (7, 8)), ("timid", "cheerful", "gloomy", "devout")):
        person(c, tag, dx, dz, temper)
    c.op("item replace entity @s weapon.mainhand with minecraft:iron_sword")
    c.op("tp @s ~ ~3 ~-6 0 12")
    # (on a block: seen over their heads)
    c.op("setblock ~ ~-1 ~ minecraft:smooth_stone")
    c.check("nobody is in the house yet", not any(inside(where(c, t)) for t in folk))
    count = lambda: sum(inside(where(c, t)) for t in folk)
    most = []

    def blood(c):
        for i in range(3):
            c.attack()
            c.op(f"damage @e[tag=crew_victim{i},sort=nearest,limit=1] 3 minecraft:player_attack by @s")
            time.sleep(1.2)
        c.until(lambda: most.append(count()) or most[-1] == 4, 25, 1)
    c.film("three people are cut down at in the open; the others scream and run in at the house's door instead of standing about", 20, blood)
    c.check("at least three of the four bystanders hid in the house", most and max(most) >= 3, most)
    c.op("tp @s ~ ~ ~14 0 20")
    c.film("the house with the door shut behind them, nobody left standing in the open", 4)


@scene("people-neighbours", prs=[2693], needs="Two townsfolk meet: they stand face to face, talk in one colour and act it out; another two come to blows")
def neighbours(c):
    for kind, label in (("chat", "two neighbours walk up to each other, stand face to face and talk in turn, both in chat boxes of one colour, their hands going as they speak"),
                        ("fight", "two neighbours quarrel in red words, then shove and strike each other")):
        c.stage()
        tongues(c)
        a, b = f"crew_{kind}_a", f"crew_{kind}_b"
        person(c, a, -4, 6, "cheerful")
        person(c, b, 4, 6, "proud", "male")
        gap = lambda: off(where(c, a), where(c, b))
        apart, near = gap(), []
        c.look(0, 5)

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


@scene("people-karma-marks", prs=[2720], needs="Your deeds show on your face: gold for light, grey and sallow for blood and malice; crows circle the bloody")
def karma(c):
    # (wide: the crows come from 30 to 40 blocks off, and look for the ground there)
    c.stage(size=48)
    c.op("kingdom karma clear")
    c.op("kingdom karma purity 100")
    c.op("gamemode survival @s")
    c.op("fill ~-1 ~ ~2 ~1 ~3 ~2 minecraft:smooth_stone")
    time.sleep(2)
    c.view("front")
    c.hud(False)
    c.look(0, 0)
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
    c.view("first")
    c.look(90, 0)
    c.film("the player's own hand in first person wears the marks as well", 3)
    crows = c.until(lambda: c.near("jaymoskingdoms:crow", 30), 40)
    c.look(90, -50)
    c.film("black crows wheel over the player's head", 6)
    c.check("crows come to circle a bloody player", crows, [(n["name"], n["dist"]) for n in crows or []])
    c.op("kingdom karma clear")
    c.op("kingdom karma purity 100")
    c.hud(True)


@scene("people-skeleton-bodies", prs=[4156], needs="Four skeletons with bodies of their own; a Cavegrown's crust takes three blows, a Bronze Guard's shield stops arrows from the front")
def skeletons(c):
    c.stage(time_of_day="midnight")
    c.op("effect give @s minecraft:night_vision 600 0 true")
    x, y, z = c.centre
    looks = {"cavegrown": "a skeleton crusted over with dripstone", "ragbones": "a skeleton in the last rags of what it was",
             "stagbone": "a skeleton with antlers and a bow", "bronze_guard": "a skeleton in old bronze with a round shield and a copper sword"}
    for body, look in looks.items():
        tag = "crew_" + body
        c.op(f"item replace entity @s weapon.mainhand with jaymoskingdoms:{body}_spawn_egg")
        time.sleep(.5)
        c.look_at((x + .5, y + 1, z + 3.5))
        c.use()
        made = c.until(lambda: [n for n in c.near("skeleton", 10) if n["name"] == body.replace("_", " ").title()], 8)
        if not c.check(f"the {body} egg makes one, by its own name", made, [n["name"] for n in c.near("skeleton", 10)]):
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
        c.op(f"kill @e[tag={tag}]")
        time.sleep(1.5)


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
    c.look(50, 5)
    c.film("seven saddled horses in a row from the heavy destrier to the small steppe pony, each of its own build and coat, standing on the ground", 10,
           lambda c: c.look(-50, 5, 8000))
    c.hud(True)

    c.stage()
    x, y, z = c.centre
    c.op(f"fill {x - 6} {y + 1} {z + 23} {x + 6} {y + 4} {z + 23} minecraft:smooth_stone")
    c.op(f"tp @s {x} {y + 1} {z - 21} 0 0")
    time.sleep(1)
    c.op("kingdom horse courser")
    c.op(f"tag {newest} add crew_mount")
    c.op("tp @e[tag=crew_mount,sort=nearest,limit=1] ~ ~ ~2 90 0")
    time.sleep(1)
    riding = lambda: "Entity" in c.op("data get entity @s RootVehicle")
    for _ in range(3):
        face(c, "crew_mount")
        c.use()
        if c.until(riding, 6):
            break
    if not c.check("a right click puts the player in the saddle", riding(), c.op("data get entity @s RootVehicle")[:200]):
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
def scrap(c):
    c.stage()
    tongues(c)
    c.view("first")
    person(c, "crew_brave", 0, 2, "brave", "male")
    c.op("item replace entity @s weapon.mainhand with minecraft:air")
    mortal(c)
    full, seen, busy, answer = health(c), [], [], []

    def fight(c):
        seen.append(strike(c, "crew_brave"))
        end = time.time() + 12
        while time.time() < end:
            face(c, "crew_brave")
            if not busy and far(c, "crew_brave") < 2.5:
                c.use()
                time.sleep(.5)
                if told(c, "crew_brave", "fight.you"):
                    busy.append(True)
            seen.append(health(c))
            time.sleep(.6)
    c.film("the player punches a brave townsman: he squares up, comes on and punches back, and a click on him gets an angry line, not a menu", 16, fight)
    c.check("the player's blow landed", seen[0])
    c.check("he hits back", min(seen[1:]) < full, seen[1:])
    c.check("asked to talk, he says he is busy fighting you", busy)

    def down(c):
        c.key("key.jaymospowers.toolbelt")
        answer.append(c.until(lambda: told(c, "crew_brave", "jaymoskingdoms.holster"), 12))
    c.film("the player stops fighting (Tab): within five seconds the man answers it, letting it go or saying it is too late for that", 10, down)
    c.check("he answers the player standing down", answer[0])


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
    left = []

    def shake(c):
        c.op("kingdom disaster quake")
        c.until(lambda: left.append(count()) or left[-1] == 0, 40, 1)
    c.film("a boom and one sharp jolt, a pause, then the view shakes; the house door opens and the people run out onto open ground", 25, shake)
    c.check("at least three of the four ran out", left and min(left) <= 1, left)
    c.op("kingdom disaster clear")

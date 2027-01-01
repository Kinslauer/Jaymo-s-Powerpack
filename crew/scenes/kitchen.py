"""Kitchen: cooking by hand, olive oil, snow, the dead, water and cold, the sawpit, and fish that come to bread."""
import re
import time

from scene import *

CORPSE = "@e[type=jaymoskitchen:corpse,limit=1,sort=nearest,distance=..16]"


def start(c, *blocks, mode="creative"):
    """A floor of its own with these blocks on it, nothing in the pockets. Gives back its middle."""
    c.stage()
    c.view("first")
    c.op("clear @s")
    c.op(f"gamemode {mode} @s")
    # (combat mode left on by a fight before this takes the clicks: nothing could be laid on a station or a board)
    fights = lambda: c.peek("com.jaymospowers.client.fight.FightModeClient", "engaged") == "true"
    for _ in range(4):
        if not fights():
            break
        c.key("key.keyboard.tab")
        c.until(lambda: not fights(), 3)
    else:
        c.note("combat mode would not go off: clicks may not reach the blocks")
    x, y, z = c.centre
    for dx, dy, dz, block in blocks:
        c.op(f"setblock {x + dx} {y + dy} {z + dz} {block}")
    # (on a slow machine a new floor can still be black after stage() has waited: nothing would show on the film)
    if not c.until(lambda: c.state().get("light", 0) >= 14, 15):
        c.note(f"the floor is still dark: light {c.state().get('light')}")
    return x, y, z


def front(c):
    """Seen from the front. The pack's F5 steps over that view, and has a key of its own for it, so c.view("front") never gets there."""
    there = lambda: crew.call("camera").get("camera") == "THIRD_PERSON_FRONT"
    for _ in range(3):
        if there():
            return True
        c.key("key.jaymospowers.front_camera", 150)
        if c.until(there, 1.5, .2):
            return True
    c.note("the front camera's key did not turn the view round")
    return False


def awake(c, at, seconds):
    """Looks at one place, with a tap of sneak now and then: left alone, the pack's idle camera flies off and films the sky."""
    end = time.time() + seconds
    while time.time() < end:
        c.key("key.sneak"); c.look_at(at)
        time.sleep(1)


def health(c):
    return c.state().get("health")


def give(c, item, off=False):
    """Into the hand, and waits until the game shows it there."""
    c.op(f"item replace entity @s weapon.{'offhand' if off else 'mainhand'} with {item}")
    want = re.split(r"[\[ ]", item)[0]
    c.until(lambda: want in (c.state()["offhand" if off else "hand"] or "minecraft:air"), 6, .2)


def yes(c, test):
    return "passed" in c.op("execute if " + test)


def ticks(c):
    return int(re.search(r"\d+", c.op("time query gametime"))[0])


def has(c, item):
    return [b for b in c.state().get("bag", []) if f" {item} " in b]


def got(c, item, n=0):
    """It lies on the floor nearby (n of it, if that matters), or the player has walked into it already."""
    count = f",count:{n}" if n else ""
    return (yes(c, f'entity @e[type=minecraft:item,distance=..8,nbt={{Item:{{id:"{item}"{count}}}}}]')
        or any(not n or f" x{n} " in b for b in has(c, item)))


def crouch(c, on):
    (c.hold if on else c.let_go)("key.sneak")
    time.sleep(.8)


def onto(c, at, item, block):
    """Right-clicks what is in the hand onto this block, until the hand is empty (so it takes survival). False if it never went."""
    kind = re.split(r"[\[ ]", item)[0]
    seen = []
    for _ in range(4):
        c.look_at(at); time.sleep(.3)
        seen.append(c.state().get("aim"))
        c.use()
        if c.until(lambda: kind not in (c.state().get("hand") or ""), 2, .2):
            return True
    c.note(f"{item} stays in the hand: it was held at {seen}, wanted {block}; the line over the hotbar: {c.state().get('words')!r}")
    return False


def lay_out(c, at, block, *items):
    """Sneak and right-click each ingredient onto the station, then stand up. True if every one left the hand."""
    crouch(c, True)
    lies = []
    for i in items:
        give(c, i)
        lies.append(onto(c, at, i, block))
        time.sleep(.4)
    crouch(c, False)
    c.look_at(at)
    return all(lies)


def serve(c, at, dish):
    crouch(c, True)
    c.look_at(at)
    c.use()
    made = c.until(lambda: has(c, dish), 8, .2)
    crouch(c, False)
    return made


def well_done(made):
    """Cooked by its name: a burnt, charred or undercooked dish says so."""
    return made and not re.search("Burnt|Undercooked|Charred", made[0])


@scene("wok-stir-fry", prs=[3008, 3317], needs="A stir-fry made by hand in the wok: the food laid in it, tossed with a flick of the view, and served")
@in_survival
def wok(c):
    # (on a block, to look down into the wok: from the floor its rim hides the food)
    x, y, z = start(c, (0, 1, 2, "minecraft:campfire"), (0, 2, 2, "jaymoskitchen:wok"), (0, 1, 0, "minecraft:smooth_stone"), mode="survival")
    c.op(f"tp @s {x + .5} {y + 2} {z + .5} 0 30")
    at = (x + .5, y + 2.2, z + 2.5)
    lies = lay_out(c, at, "jaymoskitchen:wok", "minecraft:bowl", "minecraft:porkchop", "jaymoskitchen:cabbage_leaf", "minecraft:carrot")
    c.film("a bowl, pork, a cabbage leaf and a carrot lie in the wok over the campfire, drawn as food", 3)
    if not c.check("bowl, pork, cabbage and carrot went from the hand into the wok", lies, c.state().get("bag")):
        return
    give(c, "jaymoskitchen:wooden_spoon")
    c.look_at(at)
    dish, took = [], []

    def toss(c):
        c.use(); time.sleep(.3)
        began, end = ticks(c), time.time() + 45
        c.hold("key.use")
        while ticks(c) - began < 185 and time.time() < end:
            c.look(0, 30); time.sleep(.35)
            c.look(0, -6); time.sleep(.35)
        c.let_go("key.use")
        # (served in the same clip: between two clips the game goes on while the film is written, and the food burns)
        dish.extend(serve(c, at, "jaymoskitchen:stir_fry") or [])
        took.append(ticks(c) - began)
    c.film("the view flicks up again and again: the food leaps out of the wok and falls back, and the fire flares when it calls for a toss; then the spoon serves it", 1, toss)
    c.check("a stir-fry is in the pockets", dish, c.state().get("bag"))
    c.check("it is neither burnt nor undercooked", well_done(dish), (dish, took))


@scene("pan-toss-and-board", prs=[3317], needs="Sixteen chops cut with one stroke on the cutting board, and a salmon tossed in a frying pan")
@in_survival
def pan(c):
    x, y, z = start(c, (0, 1, 2, "minecraft:campfire"), (0, 2, 2, "jaymoskitchen:frying_pan"),
        (2, 1, 1, "minecraft:smooth_stone"), (2, 2, 1, "jaymoskitchen:cutting_board"), (0, 1, 0, "minecraft:smooth_stone"), mode="survival")
    c.op(f"tp @s {x + .5} {y + 2} {z + .5} 0 30")
    board, at = (x + 2.5, y + 2.05, z + 1.5), (x + .5, y + 2.1, z + 2.5)
    give(c, "minecraft:porkchop 16")
    heaped = onto(c, board, "minecraft:porkchop 16", "jaymoskitchen:cutting_board")
    time.sleep(.6)
    c.shot("a heap of pork chops lies on the cutting board")
    c.check("sixteen chops went from the hand onto the board", heaped, c.state().get("hand"))
    give(c, "jaymoskitchen:iron_knife")
    c.look_at(board)
    c.film("one cut of the knife, and every chop is gone from the board", 3, lambda c: c.use())
    c.check("one cut did all sixteen", any("x32" in b for b in has(c, "jaymoskitchen:raw_bacon")), has(c, "jaymoskitchen:raw_bacon"))
    if not c.check("salmon and kelp went from the hand into the pan", lay_out(c, at, "jaymoskitchen:frying_pan", "minecraft:salmon", "minecraft:dried_kelp"),
            c.state().get("bag")):
        c.shot("the pan that took nothing")
        return
    give(c, "jaymoskitchen:kitchen_tongs")
    c.look_at(at)
    dish, took = [], []

    def toss(c):
        c.use(); time.sleep(.3)
        began = ticks(c)
        give(c, "minecraft:air")
        c.look_at(at)
        # (each side wants 60 to 100 ticks of middling heat in all: Grill.COOKED and Grill.BURNT, of Dish.grillTicks)
        for turn in (35, 70, 105):
            c.until(lambda: ticks(c) - began >= turn, 20, .1)
            c.use()
            took.append(ticks(c) - began)
        time.sleep(.4)
        give(c, "jaymoskitchen:kitchen_tongs")
        dish.extend(serve(c, at, "jaymoskitchen:grilled_salmon") or [])
        took.append(ticks(c) - began)
    c.film("an empty hand tosses the pan three times: the salmon goes up, turns over and lands back in it; then the tongs take it out", 1, toss)
    c.check("the tongs take a grilled salmon out of the pan", dish, dish or c.state().get("bag"))
    c.check("the salmon is neither burnt nor undercooked", well_done(dish), (dish, took))


@scene("olive-oil", prs=[2620], needs="Olives picked from the leaves, sealed in an amphora with clay, fired into oil over a fire, and poured over bread")
def olives(c):
    x, y, z = start(c, (-2, 2, 2, "jaymoskitchen:olive_leaves[fruit=2,persistent=true]"), (0, 1, 2, "minecraft:campfire"), (0, 2, 2, "jaymoskitchen:amphora"))
    c.op(f"fill {x + 3} {y} {z + 5} {x + 7} {y} {z + 9} minecraft:grass_block")
    c.op(f"place feature jaymoskitchen:olive_tree {x + 5} {y + 1} {z + 7}")
    c.look_at((x + 5.5, y + 4, z + 7.5))
    c.film("a small olive tree with a forked trunk and grey-green leaves", 3)
    # (counted by taking the trunk away: where in the grass its foot stands is the tree's own affair)
    logs = re.search(r"filled (\d+)", c.op(f"fill {x + 2} {y} {z + 4} {x + 8} {y + 9} {z + 10} minecraft:air replace jaymoskitchen:olive_log"))
    c.check("an olive tree grew, with a trunk of three logs or more", logs and int(logs[1]) >= 3, logs and logs[0])
    give(c, "minecraft:air")
    leaves, jar = (x - 1.5, y + 2.5, z + 2.5), (x + .5, y + 2.5, z + 2.5)
    c.look_at(leaves)
    c.film("black olives hang in the leaves on the left; a right-click drops them", 4, lambda c: (time.sleep(1.5), c.use()))
    c.check("the olives came off", yes(c, f"block {x - 2} {y + 2} {z + 2} jaymoskitchen:olive_leaves[fruit=0]")
        and got(c, "jaymoskitchen:olive", 2), c.near("item"))
    held = f"data block {x} {y + 2} {z + 2} "

    def fill(c):
        give(c, "jaymoskitchen:olive 16")
        c.look_at(jar)
        c.until(lambda: c.use() and yes(c, held + '{Held:{id:"jaymoskitchen:olive",count:8}}'), 25, .3)
        give(c, "minecraft:clay_ball")
        c.look_at(jar)
        c.use(); time.sleep(1.5)
    c.film("olives go into the jar over the campfire, then clay closes its mouth", 2, fill)
    c.check("eight olives are sealed in", yes(c, f"block {x} {y + 2} {z + 2} jaymoskitchen:amphora[sealed=true]") and yes(c, held + "{Held:{count:8}}"))
    c.until(lambda: re.search(r"Fired: [1-9]", c.op(f"data get block {x} {y + 2} {z + 2}")), 8)
    c.check("the fire is at work on it", re.search(r"Fired: [1-9]", c.op(f"data get block {x} {y + 2} {z + 2}")))
    # (firing takes a minute: most of it is skipped)
    c.op(f"data merge block {x} {y + 2} {z + 2} {{Fired:1100}}")
    c.check("they turn into four servings of oil", c.until(lambda: yes(c, held + '{Held:{id:"jaymoskitchen:olive_oil",count:4}}'), 25))
    give(c, "minecraft:air")
    crouch(c, True)
    c.look_at(jar)
    c.use()
    crouch(c, False)
    give(c, "minecraft:glass_bottle")
    c.look_at(jar)
    c.use()
    c.check("a bottle draws the oil", c.until(lambda: has(c, "jaymoskitchen:olive_oil"), 6), c.state().get("bag"))
    give(c, "jaymoskitchen:olive_oil")
    give(c, "minecraft:bread 8", off=True)
    c.look(180, 0)
    front(c)
    c.film("seen from the front: a bottle of oil in one hand, a loaf in the other, and the oil is poured over the bread", 4, lambda c: (time.sleep(1.5), c.use()))
    c.view("first")
    c.check("the bread is marinated", yes(c, "items entity @s weapon.offhand minecraft:bread[jaymoskitchen:marinated]"))


@scene("build-a-snowman", prs=[4059], needs="Snow scooped into a ball, rolled bigger, stacked, dressed and brought to life as a snowman")
def snowman(c):
    x, y, z = start(c)
    # (snow lying on the stone: rolled up, snow with nothing under it leaves a hole, and ball and player fall out of the scene)
    c.op(f"fill {x - 10} {y + 1} {z - 10} {x + 10} {y + 1} {z + 10} minecraft:snow[layers=6]")
    c.op(f"tp @s {x + .5} {y + 2} {z - 6.5} 0 40")
    give(c, "minecraft:air")
    size = lambda: float((re.findall(r"([\d.]+)f", c.op("data get entity @e[type=jaymoskitchen:big_snowball,limit=1,sort=nearest] size")) or [0])[-1])
    balls = lambda: sorted(c.near("big_snowball", 24), key=lambda b: b["pos"][1])
    sizes = []

    def roll(c):
        crouch(c, True)
        c.look_at((x + .5, y + 1.7, z - 4.5))
        c.hold("key.use")
        c.until(lambda: size() >= .95, 12)
        sizes.append(size())
        c.view("behind")
        c.hold("key.forward")
        for _ in range(6):
            # (straight on: following the ball with the eyes turns the push sideways)
            c.look(0, 35)
            time.sleep(1)
        for k in ("key.forward", "key.use", "key.sneak"):
            c.let_go(k)
        time.sleep(1)
        sizes.append(size())
    c.film("crouched hands pull the snow up into a ball, then the player pushes it along and it rolls and grows", 1, roll)
    if not c.check("the ball grew as it rolled", len(sizes) == 2 and sizes[1] > sizes[0] >= .9, sizes):
        return
    if not c.check("the ball still lies on the snow", balls() and balls()[0]["pos"][1] > y, balls()):
        return
    bx, by, bz = balls()[0]["pos"]
    c.view("first")
    c.op(f"tp @s {bx} {y + 2} {bz - 2.4} 0 10")
    for n, s in ((2, 1.0), (3, .7)):
        give(c, f"jaymoskitchen:snowball_chunk[minecraft:custom_model_data={{floats:[{s}f],flags:[false]}}]")
        aims = []
        for _ in range(4):
            # (at its upper half: aimed at its foot, the click can go to the ball under it)
            tx, ty, tz = balls()[-1]["pos"]
            c.look_at((tx, ty + (.9 if n == 2 else .7), tz)); time.sleep(.3)
            aims.append(c.state().get("aim"))
            if "big_snowball" in (aims[-1] or ""):
                c.use()
            if c.until(lambda: len(balls()) == n, 3):
                break
        else:
            c.note(f"ball {n} was not stacked: aimed at {aims}, in the hand {c.state().get('hand')}")
    if not c.check("three balls stand on each other", len(balls()) == 3, balls()):
        return
    (_, my, _), (_, hy, _) = balls()[1]["pos"], balls()[2]["pos"]
    for item, dx, h, out in (("minecraft:red_carpet", 0, my + .8, .5), ("minecraft:coal", -.16, hy + .48, .35), ("minecraft:coal", .16, hy + .48, .35),
            ("minecraft:carrot", 0, hy + .32, .35)):
        give(c, item)
        c.look_at((bx + dx, h, bz - out))
        c.use(); time.sleep(.7)
    c.look_at(balls()[2])
    c.film("a snowman of three balls: a red scarf, two coal eyes and a carrot nose", 3)
    give(c, "minecraft:carved_pumpkin")
    c.look_at(balls()[2])
    c.film("a carved pumpkin goes on top and the snowman comes alive", 6, lambda c: c.use())
    c.check("he is alive, and the loose balls are gone", c.near("jaymoskitchen:snowman") and not balls(), c.near("snow"))


@scene("big-snowball-never-kills", prs=[4341, 4059], needs="A big packed snowball in the head floors someone near death, snows them over, and never kills them")
def big_snowball(c):
    x, y, z = start(c)
    # (rooted by a speed of nothing, not by NoAI: the pack knocks nobody off their feet who has no mind, MobRagdolls.may)
    c.op("summon minecraft:husk ~ ~ ~6 {PersistenceRequired:1b,Rotation:[180f,0f],attributes:[{id:\"minecraft:movement_speed\",base:0d}]}")
    c.until(lambda: c.near("minecraft:husk"), 15)
    time.sleep(3)
    # (set again just before the throws: a husk summoned with 4 was read at 9.96 after the first ball, and why is not known)
    c.op("data merge entity @e[type=minecraft:husk,limit=1,sort=nearest] {Health:4f}")
    husk = c.until(lambda: [h for h in c.near("minecraft:husk") if h["hp"] == 4], 5, .2)
    if not c.check("a husk with two hearts stands there", husk, husk or c.near("minecraft:husk")):
        return
    hp, low = [], []

    def throw(c):
        give(c, "jaymoskitchen:snowball_chunk[minecraft:custom_model_data={floats:[1.5f],flags:[true]}]")
        there = c.near("minecraft:husk")
        if there:
            hx, hy, hz = there[0]["pos"]
            # (a ball this size leaves from over the head)
            c.look_at((hx, hy + .6, hz))
        before = there and there[0]["hp"]
        c.hold("key.use"); time.sleep(3); c.let_go("key.use")
        end = time.time() + 3
        while time.time() < end:
            lying.update(str(v) for v in [c.op("data get entity @e[type=minecraft:husk,limit=1,sort=nearest] Pos")] if "data" in v)
            low.extend(h["hp"] for h in c.near("minecraft:husk"))
            time.sleep(.2)
        hp.append((before, [h["hp"] for h in c.near("minecraft:husk")]))
    lying = set()
    for n, view in (("first", "behind"), ("second", "first"), ("third", "first")):
        c.view(view)
        c.film(f"{n} throw: a ball as big as a body is heaved with both arms and bursts on the husk, who is knocked off their feet and snowed over", 1, throw)
    there = c.near("minecraft:husk")
    if there:
        hx, hy, hz = there[0]["pos"]
        c.op(f"tp @s {hx + 3.5} {y + 3} {hz - 2.5}")
        c.look_at((hx, hy + .5, hz))
        c.film("the husk close up, lying in the heap of snow the balls left, still alive", 4)
    c.check("the first one hurt", low and min(low) < 4 and hp[0][0] == 4, (hp, min(low or [0])))
    c.check("it was knocked about", len(lying) > 2, len(lying))
    c.check("half a heart is always left", all(h and h[0] >= 1 for _, h in hp) and min(low or [0]) >= 1, hp)


def body(c, x, y, z):
    """A dead pillager at this spot."""
    c.op(f"summon minecraft:pillager {x} {y} {z} {{NoAI:1b,PersistenceRequired:1b}}")
    c.until(lambda: yes(c, f"entity @e[type=minecraft:pillager,x={x},y={y},z={z},distance=..2]"), 10)
    c.op("kill @e[type=minecraft:pillager,distance=..24]")


@scene("bodies-rot", prs=[4604, 3586], needs="Five bodies at five ages: fresh, swollen, burst, dried out, and bare bones, each in one piece")
def rot(c):
    x, y, z = start(c)
    ages = (("fresh, as it fell", 0), ("grey and swollen", 8800), ("burst, flat and dark with sores", 12500), ("dried out, bone showing through", 20000), ("a bare skeleton", 23990))
    spots = [(x + 6.5 - 3 * i, y + 1, z + 4.5) for i in range(5)]
    for s in spots:
        body(c, *s)
    bodies = c.until(lambda: len(c.near("jaymoskitchen:corpse", 24)) == 5 and c.near("jaymoskitchen:corpse", 24), 15)
    if not c.check("five bodies lie there", bodies, c.near("corpse", 24)):
        return
    time.sleep(3)
    who = []
    for s in spots:
        left = [b for b in c.near("jaymoskitchen:corpse", 24) if b["id"] not in who]
        who.append(min(left, key=lambda b: abs(b["pos"][0] - s[0]) + abs(b["pos"][2] - s[2]))["id"] if left else 0)
    last = who[4]
    for i, (s, (_, age)) in enumerate(zip(spots, ages)):
        c.op(f"execute positioned {s[0]} {s[1]} {s[2]} run tag @e[type=jaymoskitchen:corpse,limit=1,sort=nearest,tag=!crew_body] add crew_body{i}")
        c.op(f"tag @e[tag=crew_body{i}] add crew_body")
        if age:
            c.op(f"data merge entity @e[tag=crew_body{i},limit=1] {{Age:{age}}}")
    c.check("the oldest turned into a skeleton", c.until(lambda: len(c.near("jaymoskitchen:corpse", 24)) == 5
        and last not in [b["id"] for b in c.near("jaymoskitchen:corpse", 24)], 20), c.near("corpse", 24))
    lying = lambda: c.near("jaymoskitchen:corpse", 24)
    # (each one by its own number from here on: a body that has moved is not mistaken for its neighbour. Bones are a new body)
    bones = next((b["id"] for b in lying() if b["id"] not in who), 0)
    who[4] = bones
    c.check("each of the five has a number of its own", len(set(who)) == 5 and bones, who)
    laid = {b["id"]: b["pos"] for b in lying() if b["id"] in who}
    # the bodies as they look first, the flies and maggots sent away (killed, they leave small bodies of their own among these)
    swat = lambda: [c.op(f"tp @e[type=jaymoskingdoms:{k},distance=..40] ~ ~-120 ~") for k in ("fly", "maggot")]
    c.hud(False)
    c.op(f"tp @s {x + .5} {y + 3} {z - .5} 0 35")
    swat()
    c.film("five bodies in a row, older from left to right: fresh, swollen, burst, dried out, skeleton", 4, lambda c: [(swat(), time.sleep(.8)) for _ in range(4)])
    for i, (s, (label, _)) in enumerate(zip(spots, ages)):
        swat()
        b = next((b for b in lying() if b["id"] == who[i]), None)
        if not c.check(f"still there for a close look: {label}", b, lying()):
            c.note(f"{label}: it is now at {c.op(f'data get entity @e[tag=crew_body{i},limit=1] Pos') or 'no place at all: it is gone'}")
            continue
        c.op(f"tp @s {b['pos'][0]} {s[1]} {b['pos'][2] - 2.2} 0 45")
        time.sleep(1)
        c.look_at(tuple(b["pos"]))
        c.film(f"one body close up: {label}", 3)
    far = {b["id"]: round(max(abs(b["pos"][0] - laid[b["id"]][0]), abs(b["pos"][2] - laid[b["id"]][2])), 2) for b in lying() if b["id"] in laid}
    c.check("dead bodies lie still: none slid, spun away or flew off by itself", len(far) == 5 and max(far.values()) < .6, far)
    c.check("no body came apart as it rotted", not c.near("jaymoskitchen:gib", 24), c.near("gib", 24))
    # then what comes to old bodies: a maggot's nip must not throw a grown body about
    c.op(f"tp @s {x + .5} {y + 3} {z - .5} 0 35")
    was = {b["id"]: b["pos"] for b in lying() if b["id"] in who}
    rose, grubs = {}, []

    def watch(c):
        end = time.time() + 20
        while time.time() < end:
            grubs.append(len(c.near("jaymoskingdoms:maggot", 24)))
            for b in lying():
                if b["id"] in was:
                    rose[b["id"]] = max(rose.get(b["id"], 0), round(b["pos"][1] - was[b["id"]][1], 2))
            time.sleep(.3)
    c.film("flies and maggots come to the old bodies, which stay lying where they are", 1, watch)
    if c.check("maggots came to them", grubs and max(grubs) > 0, max(grubs or [0])):
        c.check("no body leapt off the ground under a maggot's bite", rose and max(rose.values()) < .4, rose)


@scene("body-burns-to-ash", prs=[4610, 3940], needs="A body set alight burns to charred bones, the bones burn on to ash, and ash is heaped and taken by hand")
def burn(c):
    x, y, z = start(c)
    body(c, x + .5, y + 1, z + 3.5)
    dead = c.until(lambda: c.near("jaymoskitchen:corpse"), 10)
    if not c.check("a body lies there", dead):
        return
    time.sleep(3)
    give(c, "minecraft:flint_and_steel")
    c.look_at(c.near("jaymoskitchen:corpse")[0])
    c.film("flint and steel: the body catches fire, and the flesh blackens and falls off it", 12, lambda c: c.use())
    lies = tuple((c.near("jaymoskitchen:corpse") or dead)[0]["pos"])
    bones = c.until(lambda: (awake(c, lies, 1), yes(c, "entity @e[tag=jaymoskitchen.charred_bones,distance=..12]"))[1], 60)
    c.check("charred bones are left", bones)
    c.film("black bones lie in the ash with small flames on them", 5, lambda c: awake(c, lies, 5))
    # (the bones take half a minute more: most of it is skipped)
    c.op(f"data merge entity {CORPSE} {{Age:560}}")
    c.check("the bones burn away too", c.until(lambda: (awake(c, lies, 1), not c.near("jaymoskitchen:corpse"))[1], 20), c.near("corpse"))
    c.film("only grey ash is left, in the rough shape of a body", 4, lambda c: awake(c, lies, 4))
    heaps = re.search(r"filled (\d+)", c.op(f"fill {x - 5} {y + 1} {z - 1} {x + 5} {y + 1} {z + 8} minecraft:air replace jaymoskitchen:ash_pile"))
    c.check("the ash lies on more than one block", heaps and int(heaps[1]) > 1, heaps and heaps[0])
    deep = lambda: next((n for n in range(8, 0, -1) if yes(c, f"block {x - 1} {y + 1} {z + 2} jaymoskitchen:ash_pile[layers={n}]")), 0)
    seen = []

    def heap(c):
        give(c, "jaymoskitchen:ash_pile 16")
        for _ in range(4):
            c.look_at((x - .5, y + 1.05, z + 2.5))
            c.use(); time.sleep(.8)
        seen.append(deep())
        give(c, "minecraft:air")
        for _ in range(3):
            c.look_at((x - .5, y + 1.15, z + 2.5)); time.sleep(.3)
            aims.append((c.state().get("aim"), c.state().get("hand")))
            c.use(); time.sleep(.8)
            if deep() < seen[0]:
                break
        seen.append(deep())
    aims = []
    c.film("ash from the hand makes a heap that grows with each click, then an empty hand takes some back", 1, heap)
    c.check("the heap grew, and went down again", seen[0] > 1 and seen[1] < seen[0], (seen, aims))


@scene("search-a-body", prs=[2965, 2985, 3371], needs="X beside a body: a short Searching bar, then its pockets turn up one at a time, and Take All empties them")
def search(c):
    x, y, z = start(c)
    body(c, x + .5, y + 1, z + 2.8)
    if not c.check("a body lies there", c.until(lambda: c.near("jaymoskitchen:corpse"), 10)):
        return
    time.sleep(3)
    c.op(f'data merge entity {CORPSE} {{Loot:[{{id:"minecraft:emerald",count:3}},{{id:"minecraft:bread",count:2}},{{id:"minecraft:golden_apple",count:1}},{{id:"minecraft:diamond",count:1}}]}}')
    give(c, "minecraft:air")
    open_ = lambda: "CorpseLootScreen" in (c.state().get("screen") or "")
    shown = []

    def key(c):
        c.look_at(c.near("jaymoskitchen:corpse")[0])
        time.sleep(1.5)
        c.key("x", 120)
        if c.until(open_, 10, .1):
            end = time.time() + 9
            while time.time() < end and open_():
                shown.append(len(c.screen().get("slots", [])))
                time.sleep(.2)
    c.film("the prompt names X; X shows a short bar, then a screen whose covered slots turn up one after another", 1, key)
    c.check("X opened the body", shown, c.state().get("screen"))
    c.check("its things turned up one at a time", len(set(shown)) >= 3 and max(shown) >= 4, shown)
    if not c.check("it stays open while the player stands still", open_()):
        return
    # (Take All is drawn on the screen, not a button of the game's: its place is CorpseLootScreen.takeX and takeY)
    w, h = c.screen()["size"]
    crew.call("mouse", button="left", x=(w - 176) // 2 + 154, y=(h - 188) // 2 + 98)
    c.check("Take All puts it in the pockets", c.until(lambda: has(c, "minecraft:emerald") and has(c, "minecraft:diamond"), 6), c.state().get("bag"))
    c.close()


@scene("bad-water", prs=[2916, 2758, 2917], needs="Swamp water looks foul and makes you thirsty; clean water melted from snow ends it at once")
@in_survival
def water(c):
    x, y, z = start(c, mode="survival")
    c.op("fillbiome ~-8 ~-4 ~-8 ~8 ~4 ~12 minecraft:swamp")
    c.op(f"fill {x - 3} {y + 1} {z + 2} {x + 3} {y + 1} {z + 7} minecraft:mud")
    c.op(f"fill {x - 2} {y + 1} {z + 3} {x + 2} {y + 1} {z + 6} minecraft:water")
    c.op(f"setblock {x + 2} {y + 1} {z} minecraft:snow_block")
    thirst = lambda: next((int(e.split()[2]) for e in c.state().get("effects", []) if e.startswith("jaymoskitchen:thirst ")), 0)

    def drink(c, done):
        # (away from the water, or the empty bottle would fill again)
        c.look(180, -25)
        c.hold("key.use")
        c.until(done, 15, .2)
        c.let_go("key.use")
    drops = [("at the start", health(c))]
    give(c, "minecraft:glass_bottle")
    # (from the edge, looking down into it)
    c.op(f"tp @s {x + .5} {y + 2} {z + 2.5} 0 40")
    c.look_at((x + .5, y + 1.9, z + 4.5))
    c.film("a pool of swamp water with flecks of scum on it and midges over it", 6)
    c.use()
    c.check("the bottle fills", c.until(lambda: has(c, "minecraft:potion"), 6), c.state().get("bag"))
    c.film("a drink of it: the screen says the water was bad (murky drops over the hotbar, or a word or colour in the body block bottom left)", 8, lambda c: drink(c, lambda: thirst() > 0))
    drops.append(("after the swamp water", health(c)))
    c.check("swamp water gives thirst", thirst(), c.state().get("effects"))
    give(c, "minecraft:glass_bottle")
    c.look_at((x + 2.5, y + 1.6, z + .5))
    c.use()
    c.check("snow fills a bottle with clean water, and a layer of it goes", c.until(lambda: has(c, "jaymoskitchen:clean_water"), 6)
        and yes(c, f"block {x + 2} {y + 1} {z} minecraft:snow[layers=7]"), c.state().get("bag"))
    left = thirst()
    c.film("a drink of snowmelt: what said the water was bad is gone again", 8, lambda c: drink(c, lambda: not thirst()))
    drops.append(("after the snowmelt", health(c)))
    c.note(f"health, of the most it can be: {drops}")
    c.check("clean water ends the thirst long before its time", left > 300 and not thirst(), (left, c.state().get("effects")))
    c.op("fillbiome ~-8 ~-4 ~-8 ~8 ~4 ~12 minecraft:plains")


@scene("steel-in-cold-and-heat", prs=[3512], needs="In snowy land iron makes you colder and leather warmer; in a desert iron makes you hotter than leather")
@in_survival
def steel(c):
    start(c, mode="survival")

    def feels():
        m = re.search(r"ambient: (-?[\d.]+)", c.op('data get entity @s "fabric:attachments"."jaymoskitchen:body_heat"'))
        return float(m[1]) if m else None

    def wear(kind):
        for slot, piece in (("head", "helmet"), ("chest", "chestplate"), ("legs", "leggings"), ("feet", "boots")):
            c.op(f"item replace entity @s armor.{slot} with " + (f"minecraft:{kind}_{piece}" if kind else "minecraft:air"))
        # (worked out once a second)
        t = ticks(c)
        c.until(lambda: ticks(c) - t > 60, 20)
        return feels()
    for land, film in (("snowy_plains", "iron in the cold: breath steams from the mouth, and a line says the steel is drinking the player's warmth"),
            ("desert", "iron in the desert sun")):
        c.op(f"fillbiome ~-12 ~-4 ~-12 ~12 ~6 ~12 minecraft:{land}")
        c.until(lambda: land in c.state().get("biome", ""), 10)
        air = dict(bare=wear(None))
        c.check(f"{land}: the player is seen from the front", front(c))
        c.film(film, 2, lambda c: air.update(iron=wear("iron")))
        c.view("first")
        air.update(leather=wear("leather"))
        if not c.check(f"{land}: the body feels the air", None not in air.values(), air):
            continue
        if land == "desert":
            c.check("iron is hotter than bare skin, and than leather", air["iron"] > air["bare"] + 3 and air["iron"] > air["leather"] + 3, air)
        else:
            c.check("iron is colder than bare skin, leather warmer", air["iron"] < air["bare"] - 3 and air["leather"] > air["bare"] + 3, air)
    wear(None)
    c.op("fillbiome ~-12 ~-4 ~-12 ~12 ~6 ~12 minecraft:plains")


@scene("sawpit", prs=[2922], needs="Six pulls of the sawpit's saw cut a log into planks and bark, and a chopping block cuts meat")
def sawpit(c):
    x, y, z = start(c, (0, 1, 2, "jaymoskitchen:sawpit[facing=east]"), (1, 1, 2, "minecraft:oak_log"), (-2, 1, 2, "jaymospowers:oak_chopping_block"))
    give(c, "minecraft:air")
    pulls = []

    def saw(c):
        c.look_at((x + .5, y + 1.6, z + 2.5))
        time.sleep(1)
        while len(pulls) < 20 and yes(c, f"block {x + 1} {y + 1} {z + 2} minecraft:oak_log"):
            c.use(); pulls.append(1)
            time.sleep(.8)
    c.film("the saw is pulled through the log beside it, chips flying, until the log falls into planks", 3, saw)
    c.check("the log is sawn through, and not at the first pull", len(pulls) > 1 and yes(c, f"block {x + 1} {y + 1} {z + 2} minecraft:air"), len(pulls))
    c.check("five planks and bark lie there", got(c, "minecraft:oak_planks", 5) and got(c, "jaymoskitchen:bark"), c.near("item"))
    give(c, "jaymoskitchen:iron_knife")
    give(c, "minecraft:porkchop 4", off=True)
    c.look_at((x - 1.5, y + 1.5, z + 2.5))
    c.film("a knife cuts a pork chop on the chopping block", 3, lambda c: c.use())
    c.check("bacon comes off the chopping block", got(c, "jaymoskitchen:raw_bacon"), c.near("item"))


@scene("fish-come-to-bread", prs=[4222], needs="Bread thrown in the water brings the fish: they gather under it nose up and nip it away")
@in_survival
def fish(c):
    x, y, z = start(c)
    c.op(f"fill {x - 5} {y + 1} {z} {x + 5} {y + 3} {z + 12} minecraft:glass")
    c.op(f"fill {x - 4} {y + 1} {z + 2} {x + 4} {y + 3} {z + 11} minecraft:water")
    # (two blocks of glass over the water on three sides: cod leapt out of a tank full to its brim, and lay on the floor)
    for wall in (f"{x - 5} {y + 4} {z} {x - 5} {y + 5} {z + 12}", f"{x + 5} {y + 4} {z} {x + 5} {y + 5} {z + 12}", f"{x - 5} {y + 4} {z + 12} {x + 5} {y + 5} {z + 12}"):
        c.op(f"fill {wall} minecraft:glass")
    c.op(f"tp @s {x + .5} {y + 4} {z + 1.2} 0 20")
    for i in range(6):
        c.op(f"summon minecraft:cod {x - 2 + i * .9:.1f} {y + 2} {z + 10}")
    cod = lambda: c.near("minecraft:cod", 24)
    loaf = lambda: c.near("minecraft:item", 24)
    if not c.check("six cod swim in the tank", c.until(lambda: len(cod()) == 6, 15), cod()):
        return
    time.sleep(3)
    # (as a player does it: thrown in creative, the loaf was gone from the water at once and still in the pockets afterwards)
    c.op("gamemode survival @s")
    give(c, "minecraft:bread")
    at_it, seen = [0], []

    def feed(c):
        # held a moment, the drop key throws instead of dropping: well out from the edge, where it can't be walked into again
        c.look(0, 0)
        c.hold("key.drop"); time.sleep(.5); c.let_go("key.drop")
        seen.extend(c.until(loaf, 4, .1) or [])
        time.sleep(2)
        if not loaf():
            # the throw is judged by its own check: the fish get a loaf set down for them as if this player had thrown it
            me = re.search(r"\[I;[^\]]*\]", c.op("data get entity @s UUID"))
            c.op(f"summon minecraft:item {x + .5} {y + 4.2} {z + 6} {{Item:{{id:\"minecraft:bread\",count:1}},PickupDelay:32767s,Thrower:{me[0] if me else '[I;0,0,0,0]'}}}")
            c.until(loaf, 4, .1)
        end = time.time() + 40
        while time.time() < end and (there := loaf()):
            b = there[0]
            c.look_at(b)
            at_it[0] = max(at_it[0], sum(abs(f["pos"][0] - b["pos"][0]) < 1.5 and abs(f["pos"][2] - b["pos"][2]) < 1.5 for f in cod()))
            if len(track) < 8 and time.time() > end - 40 + 5 * len(track):
                track.append((len(cod()), [round(f["pos"][1] - y, 1) for f in cod()], [round(v, 1) for v in b["pos"]]))
            time.sleep(.4)
        afloat.append(loaf())
    afloat, track = [], []
    c.film("a loaf floats on the water; cod swim up from the far end, hang under it nose up, and nip at it until it is gone", 2, feed)
    c.check("the thrown loaf left the hand and was seen in the tank", seen and not has(c, "minecraft:bread"), (seen, c.state().get("bag")))
    # (a loaf takes 24 nips, and each nip pushes it a little: one that never drifts was never bitten)
    c.note(f"every five seconds: fish left, how high over the floor each swims (the water's top is 3.9), where the loaf is: {track}")
    c.check("no fish left the tank", len(cod()) == 6 and all(y < f["pos"][1] < y + 4.2 and z + 1 < f["pos"][2] < z + 12 for f in cod()), cod())
    c.check("the fish gathered at the bread", at_it[0] >= 3, at_it[0])
    c.check("they ate it", at_it[0] and not afloat[0], afloat)

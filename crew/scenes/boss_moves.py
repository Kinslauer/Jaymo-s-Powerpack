"""Bosses whose moves GeckoLib threw out as unreadable."""
import time

from scene import *


@scene("fallen-icon-weapons", needs="The Fallen Icon holds his mace in his first form and his greatsword in his second, never both", fixed=True)
def fallen_icon(c):
    c.view("first")
    for two, form in ((0, "first form"), (1, "second form")):
        # (a floor each: killing him plays his death film, which takes the camera)
        c.stage()
        c.hud(False)
        c.op(f"summon jaymoskingdoms:fallen_icon ~ ~ ~13 {{NoAI:1b,Rotation:[180f,0f],phase_two:{two}b,PersistenceRequired:1b}}")
        icon = c.until(lambda: c.near("fallen_icon", 20), 15)
        if not c.check(form + ": he is there", icon):
            continue
        x, y, z = icon[0]["pos"]
        for side, dx, dz, yaw in (("front", 0, -13, 0), ("his left", -13, 0, -90), ("his right", 13, 0, 90)):
            c.op(f"tp @s {x + dx} {y} {z + dz} {yaw} -12")
            c.until(lambda: abs(c.state()["pos"][0] - x - dx) < 1, 5)
            c.look(yaw, -12)
            c.film(f"{form}, {side}", 3)


@scene("nehemoth-swipes", needs="Every swipe of the Nehemoth is seen: two heavy ones and a quick one, from either side", fixed=True)
def nehemoth(c):
    c.stage()
    c.view("first")
    health = lambda: float(c.state().get("health", "0/0").split("/")[0])
    try:
        # (hearts enough to stand there: many start on half a heart)
        c.op("attribute @s minecraft:max_health base set 400")
        # (and no resistance: at the strength it was given before, not one blow can hurt)
        c.op("effect give @s minecraft:instant_health 1 7 true")
        c.op("summon jaymoskingdoms:nehemoth ~ ~ ~7 {PersistenceRequired:1b,Rotation:[180f,0f]}")
        beast = c.until(lambda: c.near("nehemoth"), 15)
        if not c.check("it is there", beast):
            return
        c.op("gamemode survival @s")
        c.until(lambda: health() > 300, 5)
        c.look_at(beast[0])
        # (it may not notice somebody who stands still: struck, it goes for whoever struck it)
        c.op("damage @e[type=jaymoskingdoms:nehemoth,distance=..40,limit=1,sort=nearest] 1 minecraft:player_attack by @s")
        fights, was = [], [health()]

        def fight(c):
            # (when in the film, how much, from how far: a list of its own for each film, or the first would use up the second's)
            blows = []
            fights.append(blows)
            start = time.time()
            while time.time() < start + 20 and len(blows) < 10:
                near = c.near("nehemoth")
                if c.state()["pos"][1] < c.centre[1]:
                    c.op("tp @s {} {} {}".format(c.centre[0], c.centre[1] + 1, c.centre[2]))
                if near:
                    c.look_at(near[0])
                    if near[0]["dist"] > 12:     # (its blows throw him: back to it, and never off the floor)
                        c.op("tp @e[type=jaymoskingdoms:nehemoth,limit=1,sort=nearest] ~ ~ ~5")
                now = health()
                if now < was[0] - 1.5:
                    blows.append((round(time.time() - start, 1), round(was[0] - now, 1), near[0]["dist"] if near else None))
                was[0] = now
                time.sleep(.1)
        c.film("it roars once, then fights the player: every blow that lands comes with a swipe you can see, two heavy ones or one quick, from the left and from the right", 20, fight)
        c.film("the same fight goes on: every blow still comes with a swipe you can see", 20, fight)
        c.check("it struck the player again and again", sum(map(len, fights)) >= 4, fights)
        c.note("the swipes themselves can only be judged from the film: an arm must cross in front of it before each blow. Look hardest at a "
               f"swipe like the one just before it, where an animation that was not wound back shows none. (Second of the film, health, distance) in each film: {fights}")
    finally:
        c.op("gamemode creative @s")
        c.op("kill @e[type=jaymoskingdoms:nehemoth,distance=..80]")
        c.op("attribute @s minecraft:max_health base set 20")

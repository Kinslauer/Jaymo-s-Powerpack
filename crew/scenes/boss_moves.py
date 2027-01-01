"""Bosses whose moves GeckoLib threw out as unreadable."""
import time

from scene import *


@scene("fallen-icon-weapons", needs="The Fallen Icon holds his mace in his first form and his greatsword in his second, never both")
def fallen_icon(c):
    c.stage()
    c.view("first")
    for two, label in ((0, "first form: the mace only"), (1, "second form: the greatsword only")):
        c.op(f"summon jaymoskingdoms:fallen_icon ~ ~ ~13 {{NoAI:1b,Rotation:[180f,0f],phase_two:{two}b,PersistenceRequired:1b}}")
        icon = c.until(lambda: c.near("fallen_icon"), 15)
        if c.check(label.split(":")[0] + ": he is there", icon):
            c.look(0, -12)
            time.sleep(3)
            c.film(label, 5)
            c.shot(label)
        c.op("kill @e[type=jaymoskingdoms:fallen_icon,distance=..60]")
        c.until(lambda: not c.near("fallen_icon"), 25)


@scene("nehemoth-swipes", needs="Every swipe of the Nehemoth is seen: two heavy ones and a quick one, from either side")
def nehemoth(c):
    c.stage(time_of_day="midnight")
    c.op("effect give @s minecraft:resistance 600 4 true")
    c.op("effect give @s minecraft:night_vision 600 0 true")
    c.op("summon jaymoskingdoms:nehemoth ~ ~ ~7 {PersistenceRequired:1b}")
    beast = c.until(lambda: c.near("nehemoth"), 15)
    if not c.check("it is there", beast):
        return
    c.op("gamemode survival @s")
    seen = set()

    def fight(c):
        end = time.time() + 25
        while time.time() < end:
            near = c.near("nehemoth")
            if near:
                c.look_at(near[0])
            time.sleep(.3)
    hp = c.state().get("health")
    c.film("it fights the player", 25, fight)
    c.check("it struck the player", c.state().get("health") != hp or c.state().get("hurt"), c.state().get("health"))
    c.op("gamemode creative @s")
    c.op("kill @e[type=jaymoskingdoms:nehemoth,distance=..80]")

"""Things that quietly stopped happening when Powers' old fight was taken out: Kingdoms still asks for classes that are gone."""
import re
import time

import crew
from scene import *

SAVED = '"fabric:attachments"'


def peek(cls, field):
    return str(crew.call("peek", **{"class": cls, "field": field}).get("value"))


def combat(c, on):
    """Tab until combat mode is as asked."""
    want = str(on).lower()
    at = lambda: peek("com.jaymospowers.client.fight.FightModeClient", "engaged")
    for _ in range(6):
        if at() == want:
            return True
        c.key("key.jaymospowers.toolbelt")
        c.until(lambda: at() == want, 4)
    c.note("combat mode would not go " + ("on" if on else "off"))
    return False


def fresh(c, weapon=None):
    """An empty floor and a player with no power, no forms and nothing but this weapon, ready to fight if there is one."""
    c.stage()
    c.view("first")
    for cmd in ("power clear @s", "forms forget @s", "effect clear @s", "clear @s"):
        c.op(cmd)
    # (a Sylvan, which the player may have been born as, keeps some bare-handed holds for the wood path)
    c.op("kingdom heritage set @s earthling")
    combat(c, False)                      # (with empty hands: nothing goes on the belt)
    if weapon:
        c.op(f"item replace entity @s weapon.mainhand with {weapon}")
        c.until(lambda: weapon.split(":")[1] in str(c.state().get("hand")), 10)
        combat(c, True)


def art(c, form):
    """Learns a weapon art; the number key it sits on, or None."""
    c.op(f"forms teach @s {form}")

    def place():
        bar = re.findall(r"[\w.-]+:[\w./-]+", peek("com.jaymoskingdoms.client.forms.SkillBar", "bar"))
        return [str(i + 1) for i, s in enumerate(bar[:9]) if s.endswith("form_" + form)]
    key = c.until(place, 20)
    c.check(f"{form} is on the skill bar", key)
    return key[0] if key else None


def heard(ids, word):
    """What these people last said, if it has this word in its name."""
    said = peek("com.jaymoskingdoms.client.SpeechBubbles", "LAST_HEARD")
    lines = re.findall(r"(\d+)=Heard\[text=(.*?), at=\d+\]", said, re.S)
    return {int(i): re.search(re.escape(word) + r"[\w.]*", t)[0] for i, t in lines if int(i) in ids and word in t}


def attached(c, name):
    """Something saved on the player, as text ("" for nothing)."""
    out = c.op(f'data get entity @s {SAVED}."{name}"')
    return out.split("entity data:", 1)[1].strip() if "entity data:" in out else ""


def count(c, selector):
    m = re.search(r"[Cc]ount: (\d+)", c.op(f"execute if entity {selector}"))
    return int(m[1]) if m else 0


DOWN = "@e[type=minecraft:pillager,tag=jaymospowers_downed,distance=..6]"


def downed(c):
    """A pillager lying helpless just ahead; the player looks at him."""
    for _ in range(6):
        c.op("kill @e[type=minecraft:pillager,distance=..20]")
        c.op("kill @e[type=jaymospowers:severed_part,distance=..40]")
        c.op("summon minecraft:pillager ~ ~ ~2.5 {NoAI:1b,PersistenceRequired:1b,Health:1f,Rotation:[180f,0f]}")
        c.until(lambda: c.near("pillager", 6), 10)
        c.op("damage @e[type=minecraft:pillager,limit=1,sort=nearest,distance=..6] 3 minecraft:generic")
        if c.until(lambda: count(c, DOWN), 5):
            time.sleep(2)
            lying = c.near("pillager", 6)
            if lying:
                c.look_at(lying[0])
                return True
    return False


@scene("holster-calms", prs=[3578, 4118], needs="Putting your weapon away in a fight calms those who can be calmed, each within five seconds", fixed=True)
def holster_calms(c):
    fresh(c, "minecraft:iron_sword")
    c.op("effect give @s minecraft:resistance 600 4 true")
    for x in (-3, -1, 1, 3):
        c.op(f'summon jaymoskingdoms:folk ~{x} ~ ~7 {{role:6,style:3,PersistenceRequired:1b,Rotation:[180f,0f],equipment:{{mainhand:{{id:"minecraft:stone_axe",count:1}}}}}}')
    raiders = c.until(lambda: len(c.near("folk", 20)) >= 4 and c.near("folk", 20), 15)
    if not c.check("four raiders are there", raiders):
        return
    ids = {r["id"] for r in raiders}
    c.op("gamemode survival @s")
    c.check("they come at the player", c.until(lambda: sum(r["dist"] < 3.5 for r in c.near("folk", 20)) >= 2, 25))
    before = heard(ids, "holster.")
    said = {}
    # (from behind him, turned to wherever they stand: they get round him in seconds, and then nothing of it is in view)
    c.view("behind")

    def face():
        left = c.near("folk", 20)
        if left:
            c.look_at([sum(r["pos"][i] for r in left) / len(left) + (i == 1) for i in range(3)], 200)

    def away(c):
        face(); time.sleep(3)
        combat(c, False)
        # (only the last thing each one said is kept, so it is read as they go)
        end = time.time() + 9
        while time.time() < end:
            said.update({i: w for i, w in heard(ids, "holster.").items() if i not in before})
            face(); time.sleep(.5)
    c.film("four raiders attack a player with a sword. After about 3 seconds he puts the sword away (empty hand). Within about 5 seconds "
           "each raider should speak up: some stop fighting and stand down, others say no and go on. Broken: they all go on hitting without a word", 16, away)
    c.check("the sword is put away", "iron_sword" not in str(c.state().get("hand")), c.state().get("hand"))
    c.check("raiders answer the sword being put away", len(said) >= 2, f"{len(said)} of {len(ids)}: {said}")
    c.view("first")
    c.op("gamemode creative @s")
    c.op("kill @e[type=jaymoskingdoms:folk,distance=..60]")


@scene("hurled-blade", prs=[4118], needs="Hurled Blade throws the sword in your hand at the foe you look at", fixed=True)
def hurled_blade(c):
    fresh(c, "minecraft:iron_sword")
    c.op("summon minecraft:husk ~ ~ ~7 {NoAI:1b,PersistenceRequired:1b,Rotation:[180f,0f]}")
    husk = c.until(lambda: c.near("husk", 12), 15)
    key = art(c, "hurled_blade")
    if not c.check("a husk stands seven blocks off", husk) or not key:
        return
    c.view("behind")
    c.look_at(husk[0])
    hp = husk[0]["hp"]

    def throw(c):
        time.sleep(1)
        for _ in range(2):
            c.key(key)
            time.sleep(6)
    c.film("the player throws his sword twice: each time a sword should fly from his hand and hit the husk seven blocks ahead. "
           "Broken: he makes the sound or the motion at most, and nothing flies", 14, throw)
    left = c.near("husk", 20)
    c.check("the thrown sword hurt the husk", not left or left[0]["hp"] < hp, f"{hp} -> {left[0]['hp'] if left else 'dead'}")


@scene("headsmans-chop", prs=[4118], needs="Headsman's Chop takes the head off a foe who is down, every time", fixed=True)
def headsmans_chop(c):
    fresh(c, "minecraft:iron_axe")
    key = art(c, "headsmans_chop")
    if not key:
        return
    # (twice: a plain killing blow takes a head now and then by luck)
    for n in ("first", "second"):
        if not c.check(f"{n}: a pillager lies downed in front", downed(c)):
            return

        def chop(c):
            # (the art rests twenty seconds between uses: pressed until it goes)
            end = time.time() + 40
            while time.time() < end and count(c, DOWN):
                c.key(key); time.sleep(2)
            time.sleep(4)
        c.film(f"{n} chop: the axe comes down on the pillager lying in front and his head should come off and roll on the floor, apart from the body. "
               "Broken: he just dies with his head on", 6, chop)
        c.check(f"{n}: his head came off", count(c, "@e[type=jaymospowers:severed_part,nbt={Part:1},distance=..40]"))


@scene("crown-crusher", prs=[4118], needs="Crown Crusher bursts a foe who is down", fixed=True)
def crown_crusher(c):
    fresh(c, "minecraft:mace")
    key = art(c, "crown_crusher")
    if not key:
        return
    parts = 0
    # (a downed body bursts 95 times in 100: a second go before it counts as broken)
    for n in ("first", "second"):
        if not c.check(f"{n}: a pillager lies downed in front", downed(c)):
            return

        def crush(c):
            end = time.time() + 40
            while time.time() < end and count(c, DOWN):
                c.key(key); time.sleep(2)
            time.sleep(3)
        c.film(f"{n} blow: the mace comes down on the pillager lying in front and he should burst apart, limbs flying. Broken: he dies in one piece, "
               "or loses his head at most", 5, crush)
        parts = count(c, "@e[type=jaymospowers:severed_part,distance=..40]")
        if parts >= 3:
            break
    c.check("the body burst (three parts or more on the floor)", parts >= 3, parts)


@scene("warlord-parry", prs=[4118], needs="A Warlord's parry fills his Composure", fixed=True)
def warlord_parry(c):
    fresh(c, "minecraft:iron_sword")
    # (left a Warlord afterwards: clearing a class opens the class choice)
    c.op("kingdom class set @s warlord")
    c.op("effect give @s minecraft:resistance 600 4 true")
    parries = lambda: re.findall(r"fight\.parry=(\d+)", c.op("crewpeek com.jaymospowers.core.Lessons LAST"))
    told = lambda: c.op("crewpeek com.jaymoskingdoms.player.skills.Discipline LAST_GUARD")
    parried, guarded = parries(), told()
    for x in (-1, 0, 1):
        c.op(f"summon minecraft:husk ~{x} ~ ~4 {{PersistenceRequired:1b,Rotation:[180f,0f]}}")
    if not c.check("three husks are there", c.until(lambda: len(c.near("husk", 12)) >= 3, 15)):
        return
    c.op("gamemode survival @s")
    # (left to themselves they once wandered off for the whole film: a scratch from him sets each of them on him)
    c.op(f"execute as @e[type=minecraft:husk,distance=..12] run damage @s 1 minecraft:player_attack by {c.me}")
    if not c.check("the husks come at him", c.until(lambda: any(h["dist"] < 2.5 for h in c.near("husk", 12)), 15),
                   [h["dist"] for h in c.near("husk", 48)]):
        c.op("gamemode creative @s")
        return

    def guard(c):
        # (only a guard just raised parries: up and down again until one of their blows meets it)
        end = time.time() + 30
        while time.time() < end:
            husks = c.near("husk", 12)
            if husks:
                c.look_at(min(husks, key=lambda h: h["dist"]))
            c.hold("key.jaymospowers.guard"); time.sleep(.4)
            c.let_go("key.jaymospowers.guard"); time.sleep(.65)
    c.film("husks hit at the player, who raises his sword again and again and never strikes back. When a blow is parried (a spark, the husk thrown back) "
           "a small bar beside the hotbar, on its left, should appear and fill a bit more. Broken: parries happen but no bar comes up", 31, guard)
    if c.check("he parried a blow", parries() != parried, parries()):
        now = told()
        c.check("the parry counted for the Warlord", now != guarded and now != "{}", now)
    c.op("gamemode creative @s")
    c.op("kill @e[type=minecraft:husk,distance=..60]")


@scene("spirit-guard", prs=[2945, 4118], needs="With a mana spirit out, holding the guard key puts it in front of you as your guard", fixed=True)
def spirit_guard(c):
    fresh(c)
    for cmd in ("kingdom mana attune", "kingdom spirit give @s grimsby", "kingdom spirit set @s bond 100", "kingdom mana fill"):
        c.op(cmd)
    out = lambda: "out: 1b" in attached(c, "jaymoskingdoms:spirit")
    for _ in range(4):
        if out():
            break
        c.key("key.jaymoskingdoms.spirit", 150)
        c.until(out, 5)
    if not c.check("the spirit is out", out(), attached(c, "jaymoskingdoms:spirit")):
        return
    combat(c, True)
    c.view("behind")
    seen = []

    def guard(c):
        time.sleep(3)
        c.hold("key.jaymospowers.guard")
        for _ in range(4):
            time.sleep(2)
            bits = re.search(r"\d+", attached(c, "jaymoskingdoms:spirit_stance"))
            seen.append(int(bits[0]) if bits else 0)
        c.let_go("key.jaymospowers.guard")
        time.sleep(3)
    c.film("a ghostly spirit hovers by the player. From about second 3 to second 12 the guard key is held: the spirit should move square in front of him, "
           "arms crossed, then go back when the key is let go. Broken: the spirit never moves in front", 16, guard)
    c.check("the spirit guards while the key is held", any(b & 16 for b in seen), seen)
    combat(c, False)
    # (released by its own command it must be asked twice, and then he is mana sick at its worst in the scenes after this)
    c.op("crewforget jaymoskingdoms:spirit jaymoskingdoms:spirit_stance")


@scene("threatening-stance", prs=[4118], needs="Villagers who see you crouch with a drawn weapon mutter and back away", fixed=True)
def threatening_stance(c):
    fresh(c, "minecraft:iron_sword")
    for x, z in ((-2, 3), (0, 4), (2, 3)):
        c.op(f"summon minecraft:villager ~{x} ~ ~{z} {{PersistenceRequired:1b,Rotation:[180f,0f]}}")
    c.until(lambda: len(c.near("villager", 12)) >= 3, 15)
    time.sleep(3)
    people = c.near("villager", 16)
    if not c.check("three villagers are there", len(people) >= 3, len(people)):
        return
    ids, was = {v["id"] for v in people}, {v["id"]: v["dist"] for v in people}
    before = heard(ids, "menace.")

    def crouch(c):
        time.sleep(2)
        c.hold("key.sneak")
        time.sleep(16)
        c.let_go("key.sneak")
    c.film("the player crouches with his sword drawn in front of three villagers, from about second 2. Those who face him should say something wary "
           "(a speech bubble) and step back with their eyes on him. Broken: they take no notice and wander about", 19, crouch)
    said = {i: w for i, w in heard(ids, "menace.").items() if i not in before}
    c.check("a villager says something wary of the blade", said, said)
    c.note({v["id"]: f"{was[v['id']]} -> {v['dist']}" for v in c.near("villager", 30) if v["id"] in was})
    c.op("kill @e[type=!minecraft:player,distance=..60]")


@scene("cogtail-parts", prs=[3426, 4118], needs="Becoming a Cogtail fits the steel tail, the brass eyepiece and the reactor", fixed=True)
def cogtail_parts(c):
    fresh(c)
    c.op("kingdom heritage set @s frostborn")
    # (a look is picked once, and its parts are given once: as for a new player)
    c.op("crewforget jaymoskingdoms:heritage_variant jaymoskingdoms:cogtail_started")
    c.op("crewforget jaymoskingdoms:cogtail_fitted")
    answer = c.op("kingdom blood cogtail")
    kind = attached(c, "jaymoskingdoms:heritage_variant")
    if not c.check("the player is a Cogtail", "cogtail" in kind, kind or answer):
        return
    parts = c.until(lambda: attached(c, "jaymospowers:implants"), 10) or ""
    time.sleep(6)
    # (the floor and he were once black under a bright sky: lit whatever the land's light says, and nearer)
    c.op("effect give @s minecraft:night_vision 600 0 true")
    c.op("attribute @s minecraft:camera_distance base set 2.5")
    c.hud(False)
    c.view("behind")
    c.film("the player from behind: a jointed steel tail should hang from his lower back. Broken: no tail", 5)
    c.view("front")
    c.film("the player from the front: a brass eyepiece over one eye and a glowing reactor in the chest. Broken: a plain face and chest", 5)
    c.hud(True)
    c.op("attribute @s minecraft:camera_distance base reset")
    c.op("effect clear @s")
    c.check("the tail is fitted", "tail_graft" in parts, parts)
    c.check("the eyepiece is fitted", "eyepiece" in parts, parts)


@scene("ogre-shield-yank", prs=[4118], needs="Yank tears the shield off an armoured ogre", fixed=True)
def ogre_shield_yank(c):
    fresh(c)
    for cmd in ("power set @s web", "power level @s 4", "power ready @s"):
        c.op(cmd)
    c.op("summon jaymoskingdoms:armoured_ogre ~ ~ ~11 {NoAI:1b,PersistenceRequired:1b,shield:1b,Rotation:[180f,0f]}")
    ogre = c.until(lambda: c.near("armoured_ogre", 20), 15)
    shield = lambda: c.op("data get entity @e[type=jaymoskingdoms:armoured_ogre,limit=1,sort=nearest] shield")
    if not c.check("an ogre with a shield is there", ogre and "1b" in shield(), shield()):
        return
    time.sleep(3)
    c.close()
    far = ogre[0]["dist"]
    c.look_at(ogre[0])

    def yank(c):
        time.sleep(2)
        c.key("b")
        time.sleep(5)
    c.film("the player shoots a web at an armoured ogre and yanks: the big shield on its arm should be torn off. "
           "Broken: the player is pulled to the ogre and it still has its shield", 9, yank)
    now = c.near("armoured_ogre", 30)
    caught = "0b" in shield() or now and far - now[0]["dist"] > 1.5
    if c.check("the web caught the ogre", caught, f"{far} -> {now and now[0]['dist']}"):
        c.check("the shield is torn off", "0b" in shield(), shield())
    c.op("power clear @s")


def sky_flashes(c, hide):
    """Options, Accessibility, Hide Sky Flashes: the game's own switch, which the pack's flashes follow too."""
    want = "ON" if hide else "OFF"
    c.close()
    c.key("escape")
    c.until(lambda: c.screen().get("screen") != "none", 5)
    for button in ("Options...", "Accessibility Settings..."):
        c.until(lambda: any(button in (p.get("text") or "") for p in c.screen().get("parts", [])), 8)
        c.press(button)
        time.sleep(1)
    ok = False
    for _ in range(25):
        s = c.screen()
        row = [p for p in s.get("parts", []) if "Hide Sky Flashes" in (p.get("text") or "")]
        if not row:
            time.sleep(1); continue
        if want in row[0]["text"]:
            ok = True; break
        x, y = row[0]["at"]
        w, h = s["size"]
        if 50 < y < h - 50:
            crew.call("mouse", button="left", x=x, y=y)
        else:
            crew.call("cursor", x=w / 2, y=h / 2)
            crew.call("scroll", by=-2 if y > h / 2 else 2)
        time.sleep(.7)
    c.close()
    return ok


@scene("stealth-ring-steady", prs=[3981, 4007, 4118], needs="With flashes reduced, the stealth ring's red arc stays steady when you are spotted", fixed=True)
def stealth_ring(c):
    fresh(c)
    if not c.check("Hide Sky Flashes is on", sky_flashes(c, True)):
        return
    try:
        c.op("effect give @s minecraft:resistance 600 4 true")
        c.op("gamemode survival @s")
        c.hold("key.sneak"); time.sleep(1.5)
        crew.call("scroll", by=-1)        # (one notch down with Sneak held: the low crouch, where the ring shows)
        low = c.until(lambda: peek("com.jaymoskingdoms.client.StealthRing", "low") == "true", 6)
        if not c.check("the player is in the low crouch", low):
            return
        spotted = []

        def seen(c):
            for _ in range(3):
                # (taken off the floor, not killed: a body lies burning in front of his eyes)
                c.op("tp @e[type=minecraft:husk,distance=..40] ~ ~ ~-60")
                time.sleep(2.5)
                c.op('summon minecraft:husk ~ ~ ~8 {PersistenceRequired:1b,Rotation:[180f,0f],attributes:[{id:"minecraft:movement_speed",base:0d}]}')
                sees = lambda: peek("com.jaymoskingdoms.client.SensesClient", "state") == "3"
                if not c.until(sees, 4, .3):      # (low and still, eight blocks off: he may only wonder. Then he comes closer)
                    c.op("execute as @e[type=minecraft:husk,distance=..40] at @s run tp @s ^ ^ ^3")
                spotted.append(bool(c.until(sees, 6, .3)))
                time.sleep(3)
        c.film("the player crouches low and a husk ahead spots him, three times. A thin ring round the crosshair gets a red arc at the top. With flashes reduced "
               "the arc should come up and stay evenly red. Broken: for its first two seconds the arc blinks bright and dim, about twice a second", 20, seen, every=60)
        c.check("the husk spotted him, twice at least", sum(spotted) >= 2, spotted)
        c.note("whether the arc blinks is for the film: a computer can't tell")
    finally:
        c.let_go("key.sneak")
        c.key("key.jump")                 # (stands him up)
        c.op("gamemode creative @s")
        c.op("kill @e[type=minecraft:husk,distance=..90]")
        sky_flashes(c, False)


@scene("wheel-cut-pose", prs=[4118], needs="The body is seen making the Wheel Cut: the blade circled overhead, then one wide blow across", fixed=True)
def wheel_cut(c):
    fresh(c, "minecraft:iron_sword")
    key = art(c, "wheel_cut")
    for x in (-1.2, 0, 1.2):
        c.op(f"summon minecraft:husk ~{x} ~ ~2.3 {{NoAI:1b,PersistenceRequired:1b,Rotation:[180f,0f]}}")
    husks = c.until(lambda: len(c.near("husk", 8)) >= 3 and c.near("husk", 8), 15)
    if not c.check("three husks stand in front", husks) or not key:
        return
    hp = {h["id"]: h["hp"] for h in husks}
    c.hud(False)
    c.view("front")

    def cut(c):
        time.sleep(1)
        c.key(key)
    c.film("the player faces the camera. He should lift the sword over his head and circle it there for about a second, body wound back, then sweep it across "
           "in one wide blow that hits all three husks. Broken: the husks are hit but his arms and body never make the move", 7, cut, every=60)
    c.hud(True)
    left = {h["id"]: h["hp"] for h in c.near("husk", 20)}
    c.check("the blow landed on all three", all(left.get(i, 0) < v for i, v in hp.items()), f"{hp} -> {left}")

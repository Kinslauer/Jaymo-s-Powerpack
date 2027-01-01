"""More of the people of Kingdoms: places you take, scenes that act you out, prisoners, blood and bodies, what folk do when they meet you."""
import math
import re
import time

import crew
from people import ROWS, combat, face, far, front, health, hp, mortal, off, person, told, tongues, where
from scene import *

ASK = {"class": "net.minecraft.client.Minecraft", "field": "instance.gui.screen.ask"}


def kept(c, field, of="@s"):
    """What the game keeps on somebody under this name ("mod:name"), or nothing."""
    mod, name = field.split(":")
    out = c.op(f'data get entity {of} "fabric:attachments"."{mod}:{name}"').split("data:")
    return out[1].strip() if len(out) > 1 else ""


def near_one(c, tag, kind, r=6):
    """Puts the tag on the nearest of these that has none yet."""
    c.op(f"tag @e[type={kind},tag=!crew_named,distance=..{r},sort=nearest,limit=1] add {tag}")
    c.op(f"tag @e[tag={tag}] add crew_named")


def height(c):
    return c.state()["pos"][1]


def watch(seconds, each, every=.25):
    """Does each() again and again and gives back all it said."""
    seen, end = [], time.time() + seconds
    while time.time() < end:
        seen.append(each())
        time.sleep(every)
    return seen


def rows():
    """The answers on the talk list, by their names in the code."""
    up = crew.call("peek", **ROWS).get("value") or ""
    return re.findall(r"[\w.:/-]+", up) if up.startswith("[") else []


def talking(c):
    return "InteractScreen" in str(c.state().get("screen"))


def open_talk(c, tag, tries=4):
    for _ in range(tries):
        face(c, tag)
        c.use()
        if c.until(lambda: talking(c), 5):
            return True
    return False


def read_on(c, test, seconds):
    """Clicks each line away in a corner of the screen, where no answer stands, until the test holds."""
    end = time.time() + seconds
    while time.time() < end and not test() and talking(c):
        crew.call("mouse", button="left", x=4, y=4)
        time.sleep(1)
    return test()


def pick(c, row):
    """The number beside this answer; 0 is the last one, Leave or Back."""
    now = rows()
    c.key(str(now.index(row) + 1) if row in now else "0")
    time.sleep(1)


@scene("people2-reef-crown", prs=[4452], needs="You have the Reef King's place: the Living Blade is yours, wings open as you fall, and the great drake comes and takes you up")
@in_survival
def reef_crown(c):
    drake = lambda: "great_drake" in str(c.state().get("riding"))
    c.stage()
    tongues(c)
    had = bool(kept(c, "jaymospowers:reef_crown"))
    try:
        if had:
            c.op("blackshell crown")
        c.op("item replace entity @s hotbar.0 with minecraft:air")
        c.op("blackshell crown")
        c.check("the place is the player's", c.until(lambda: kept(c, "jaymospowers:reef_crown"), 8), kept(c, "jaymospowers:reef_crown"))
        c.check("the Living Blade is in the bag", "living_blade" in str(c.state().get("bag")), c.state().get("bag"))
        c.op("clear @s jaymospowers:living_blade")
        c.op("item replace entity @s hotbar.0 with jaymospowers:living_blade")
        c.key("key.hotbar.1")
        mortal(c)
        # wings: a long fall, and Jump on the way down
        c.op("tp @s ~ ~60 ~ 0 20")
        c.view("behind")
        fell = {}

        def fall(c):
            time.sleep(1)
            a, t = height(c), time.time()
            time.sleep(.4)
            fell["bare"] = (a - height(c)) / (time.time() - t)
            c.key("key.jump")
            time.sleep(1.5)
            a, t = height(c), time.time()
            time.sleep(1)
            fell["winged"] = (a - height(c)) / (time.time() - t)
        c.film("the player falls, then two great black and red wings open on their back and the fall turns to a glide; broken: no wings, or they drop like a stone", 7, fall)
        c.check("Jump in the fall opens the wings: they slow it to a glide", fell.get("winged", 99) < fell.get("bare", 0) * .7, fell)
        c.op("tp @s {} {} {} 0 0".format(c.centre[0], c.centre[1] + 1, c.centre[2]))
        c.until(lambda: c.state().get("ground"), 8)
        # the drake, called from under the open sky
        ride = {}

        def call(c):
            c.look(0, -20)
            c.use()
            ride["comes"] = c.until(lambda: c.near("great_drake", 90), 6)
            ride["two"] = len(c.near("reef_drake", 90))
            ride["up"] = c.until(drake, 20)
            ride["from"] = c.state()["pos"]
            c.look(0, -15)
            c.hold("key.forward")
            time.sleep(5)
            c.let_go("key.forward")
            ride["to"] = c.state()["pos"]
        c.film("the blade goes up, a huge dark drake sweeps down with two smaller ones beside it, takes the player on its back and flies off ahead; "
               "broken: nothing comes, or the player hangs in the air beside it", 24, call)
        c.check("the great drake comes", ride.get("comes"), ride)
        c.check("two drakes come with it", ride.get("two", 0) >= 2, ride)
        c.check("it takes the player on its back", ride.get("up"), ride)
        c.check("with Forward held it carries them far off", ride.get("up") and off(ride["from"], ride["to"]) > 20, ride)
        c.key("key.sneak", 400)
        c.check("Sneak gets off", ride.get("up") and c.until(lambda: not drake(), 5), c.state().get("riding"))
    finally:
        c.let_go("key.forward")
        if kept(c, "jaymospowers:reef_crown"):
            c.op("blackshell crown")
        c.op("clear @s jaymospowers:living_blade")
        c.op("kill @e[type=jaymospowers:great_drake]")
        c.op("kill @e[type=jaymospowers:reef_drake]")


@scene("people2-solmeri-launch", prs=[4296, 4397, 4108], needs="One of Solmeri blood crouches, holds Jump and is shot into the sky, flies with one tap and hangs still there")
@in_survival
def solmeri_launch(c):
    was, seen = kept(c, "jaymoskingdoms:heritage").strip('"'), {}

    def launch(c):
        c.look(0, -80)
        c.hold("key.sneak"); time.sleep(.8)
        c.hold("key.jump"); time.sleep(1.8)
        seen["floor"] = height(c)
        c.let_go("key.jump"); c.let_go("key.sneak")
        seen["left"] = c.until(lambda: height(c) > seen["floor"] + 3, 3, .1)
        # (once off the ground, a single tap is enough to fly)
        time.sleep(.3)
        c.key("key.jump", 100)
        time.sleep(1.5)
        seen["hang"] = [round(h, 1) for h in watch(3, lambda: height(c))]
        seen["up"] = max(seen["hang"]) - seen["floor"]
        c.key("key.jump", 80); time.sleep(.15); c.key("key.jump", 80)
        seen["down"] = c.until(lambda: c.state().get("ground") and height(c) < seen["floor"] + 1, 12)
        seen["health"] = health(c)
    try:
        c.stage()
        tongues(c)
        c.op("kingdom heritage set @s solmeri")
        c.check("the player is of Solmeri blood", c.until(lambda: "solmeri" in kept(c, "jaymoskingdoms:heritage"), 5), kept(c, "jaymoskingdoms:heritage"))
        c.op("gamemode survival @s")
        time.sleep(3)
        c.calm(); c.view("behind")
        full = health(c)
        c.film("the player crouches, a bar fills, and they shoot straight up with the ground breaking under them, then hang there without sinking; "
               "broken: a plain hop, or they drop straight back", 16, launch)
        c.check("the launch goes far higher than a jump", seen.get("up", 0) > 5, seen)
        c.check("with no key held they hang where they are", seen.get("up", 0) > 5 and max(seen["hang"]) - min(seen["hang"]) < 1.5, seen)
        c.check("flight ends with two taps, and the fall does not hurt", seen.get("up", 0) > 5 and seen.get("down") and seen["health"] >= full - .5, (full, seen))
    finally:
        for k in ("key.jump", "key.sneak"):
            c.let_go(k)
        c.op(f"kingdom heritage set @s {was}" if was else "kingdom heritage clear @s")


@scene("people2-acted-cutscene", prs=[4358], needs="The rehearsal cutscene: your own body walks and acts in it, you choose, it ends and gives you back; Esc jumps to the next choice")
def acted(c):
    film = {"class": "com.jaymoskingdoms.client.scenes.StorySceneClient", "field": "running"}
    running = lambda: crew.call("peek", **film).get("value") == "true"
    offers = lambda: [p["text"] for p in c.screen().get("parts", []) if p.get("text") in ("Step between them", "Leave them to it")]
    c.stage()
    c.view("first")
    c.op("tp @s ~ ~ ~-5 0 0")
    time.sleep(1)
    start, seen = c.state()["pos"], {}

    def first(c):
        c.op("kingdom scene rehearsal")
        seen["on"] = c.until(running, 4)
        seen["folk"] = c.until(lambda: len(c.near("villager", 24)) >= 3, 4) and len(c.near("villager", 24))
        seen["offers"] = c.until(offers, 24)
    c.film("black bars; two brothers quarrel over an axe, the camera cuts between them, the player's own body walks up, a mother steps in, then two answers come up on the right; "
           "broken: a frozen or floating player, a camera inside a head, people sliding without steps", 30, first)
    c.check("the cutscene begins", seen.get("on"), seen)
    c.check("the two brothers and their mother are there", (seen.get("folk") or 0) >= 3, seen)
    c.check("the two answers come up by themselves", len(seen.get("offers") or []) == 2, seen)
    walked = off(start, c.state().get("pos"))
    c.check("the player's own body walked up to them", seen.get("on") and walked > 2, walked)

    def second(c):
        if seen.get("offers"):
            c.press("Step between them")
        seen["over"] = c.until(lambda: not running(), 28)
    c.film("the player runs in between, takes the blow on their arms and pushes him back; he breaks down, his brother lays a hand on his shoulder, and the bars slide away", 30, second)
    c.check("the scene ends by itself and its people are gone", seen.get("on") and seen.get("over") and c.until(lambda: not c.near("villager", 24), 6), (seen, c.near("villager", 24)))
    c.until(lambda: not c.state().get("screen"), 5)
    here = c.state()["pos"]
    c.key("key.forward", 1200)
    c.check("the player can walk again", seen.get("over") and off(here, c.state()["pos"]) > 1, (here, c.state()["pos"], c.state().get("screen")))

    def skip(c):
        c.op("kingdom scene rehearsal")
        seen["again"] = c.until(running, 6)
        time.sleep(2)
        c.key("escape")
        seen["skipped"] = c.until(offers, 6)
        if seen["skipped"]:
            c.press("Leave them to it")
        time.sleep(2)
        c.key("escape")
        seen["out"] = c.until(lambda: not running(), 10)
    c.film("Esc jumps straight to the choice, and once more to the end; broken: the scene plays on, or the player is stuck behind black bars", 16, skip)
    c.check("Esc skips to the choice", seen.get("again") and seen.get("skipped"), seen)
    c.check("Esc then skips to the end", seen.get("skipped") and seen.get("out"), seen)


@scene("people2-captive-talks", prs=[3725, 3789], needs="Right-click a captive in chains: they plead in a talk box (in their own tongue if you lack it), and the first answer breaks the chains")
@in_survival
def captive(c):
    ask = lambda: "captive" in (up := str(crew.call("peek", **ASK).get("value"))) and up
    was = kept(c, "jaymoskingdoms:heritage").strip('"')
    c.stage()
    c.view("first")
    try:
        for known, label in ((False, "the captive pleads in words of a strange tongue, then rattles the chains at the player; broken: fluent plain speech from someone whose tongue the player lacks"),
                             (True, "the captive kneels in chains, says they have nowhere to go, and four short answers stand on the right; the first breaks the chains")):
            c.op("kill @e[type=!player]")
            tongues(c)
            c.op("gamemode survival @s")
            if not known:
                # (one of the bull-folk grew up with a tongue of their own; in creative everybody follows everything)
                c.op("kingdom heritage set @s hornkin")
                for t in ("common", "northern", "southern", "wildwood", "blossom", "old", "orcish"):
                    c.op(f"kingdom language set @s {t} 0")
                time.sleep(3)
            c.look(0, 0)
            c.op("kingdom captive")
            tag = f"crew_captive{int(known)}"
            near_one(c, tag, "mca:male_villager"); near_one(c, tag, "mca:female_villager")
            bound = lambda: "1b" in kept(c, "jaymoskingdoms:bound", f"@e[tag={tag},sort=nearest,limit=1]")
            if not c.check("a captive in chains is there", c.until(bound, 5), c.near("villager", 8)):
                continue
            seen = {}

            def talk(c):
                face(c, tag)
                c.use()
                seen["said"] = c.until(ask, 4)
                seen["still"] = bound()
                time.sleep(3)
                if known:
                    for _ in range(8):
                        # (Space brings the whole line out, then the answers stand beside it)
                        c.key("space"); time.sleep(1)
                        c.key("1")
                        if c.until(lambda: not bound(), 2):
                            break
                    time.sleep(2)
                else:
                    c.close()
            c.film(label, 14, talk)
            c.check("a right click opens their talk box at once", seen.get("said"), seen)
            if known:
                c.check("clicking them frees nobody yet", seen.get("said") and seen.get("still"), seen)
                c.check("the first answer breaks the chains", seen.get("said") and not bound(), kept(c, "jaymoskingdoms:bound", f"@e[tag={tag},sort=nearest,limit=1]"))
            else:
                c.check("one whose tongue you lack is heard in it", bool(re.search("foreign_line|partial_line", str(seen.get("said")))), seen)
                c.check("and they make signs besides", "captive.gesture" in str(seen.get("said")), seen)
            c.close()
    finally:
        c.op(f"kingdom heritage set @s {was}" if was else "kingdom heritage clear @s")
        tongues(c)


@scene("people2-talk-ends-itself", prs=[4573, 4115, 4152], needs="Answer somebody and then do nothing: the talk closes by itself after a few seconds; move the mouse and it waits for you")
def talk_ends(c):
    c.stage()
    tongues(c)
    c.view("first")
    person(c, "crew_talker", 0, 2.5, "gentle")
    time.sleep(1)
    seen = {}

    def begin(c):
        if open_talk(c, "crew_talker"):
            read_on(c, rows, 16)
        seen.setdefault("rows", rows())

    def answer(c):
        """Gives the first answer on the list; whether the list came back."""
        if not rows():
            return False
        c.key("1")
        time.sleep(1.5)
        # (every line of theirs is read, and then the list stands there again)
        return read_on(c, lambda: bool(rows()), 10)

    def leave_be(c):
        seen["back"] = answer(c)
        began = time.time()
        seen["closed"] = c.until(lambda: not talking(c), 12)
        seen["after"] = round(time.time() - began, 1)
    begin(c)
    c.film("the player answers, hears the reply, and the short list on the right is left alone: after some seven seconds the black bars slide off and the talk is over; "
           "broken: the list stays up until Leave is picked", 20, leave_be)
    c.check("their words are followed by a list of answers", seen.get("rows"), seen)
    c.check("left alone, the talk ends by itself", seen.get("rows") and seen.get("closed"), seen)
    c.close()
    time.sleep(3)

    def stir(c):
        seen["again"] = answer(c)
        time.sleep(1)
        for x in (200, 260, 200):
            crew.call("cursor", x=x, y=60); time.sleep(.4)
        time.sleep(10)
        seen["waits"] = talking(c)
    begin(c)
    c.film("the same again, but the mouse is moved: the list stays as long as the player likes", 20, stir)
    c.check("once the mouse moves, the talk waits", seen.get("again") and seen.get("waits"), seen)
    for _ in range(3):
        if talking(c):
            pick(c, "jk:withheld_leave")
            read_on(c, lambda: not talking(c), 6)
    c.check("Leave still ends it", seen.get("waits") and not talking(c), rows())
    c.close()


@scene("people2-sick-shunned", prs=[3908], needs="A sickness shows on you: folk step back, turn you away and will not talk; in a plague doctor's mask they do again")
@in_survival
def sick(c):
    c.stage()
    tongues(c)
    c.view("first")
    person(c, "crew_wary", 0, 2.5, "brave")
    mortal(c)
    time.sleep(1)
    start, seen = where(c, "crew_wary"), {}
    c.op("effect give @s jaymoskingdoms:atrophy 300 0")
    c.until(lambda: "atrophy" in str(c.state().get("effects")), 5)

    def beside(c):
        at = where(c, "crew_wary")
        if at:
            c.op(f"tp @s {at[0]} {at[1]} {at[2] - 2.2}")
            face(c, "crew_wary")
    c.check("the night plague shows on the player", "atrophy" in str(c.state().get("effects")), c.state().get("effects"))

    def shun(c):
        steps, end = [], time.time() + 9
        while time.time() < end:
            steps.append(round(off(face(c, "crew_wary"), start), 1))
            time.sleep(.4)
        seen["steps"] = steps
        beside(c)
        c.use()
        seen["told"] = c.until(lambda: told(c, "crew_wary", "sick_shunning.jaymoskingdoms.talk"), 4, .2)
        time.sleep(2)
        seen["talk"] = talking(c)
    c.film("the townsperson backs away from the player, and a click gets a shake of the head and a line over their head, no talk; broken: they chat as if nothing were wrong", 18, shun)
    c.check("they step back from the sick player", seen.get("steps") and max(seen["steps"]) > 2, seen)
    c.check("a click is turned away with a word about the sickness", seen.get("told") and not seen.get("talk"), seen)
    c.close()
    c.op("item replace entity @s armor.head with jaymoskingdoms:plague_doctor_mask")
    time.sleep(2)
    beside(c)

    def masked(c):
        seen["mask"] = open_talk(c, "crew_wary")
    c.film("in the beaked mask the same person talks", 10, masked)
    c.check("in a plague doctor's mask they talk again", seen.get("mask"), c.state().get("screen"))
    c.close()
    c.op("item replace entity @s armor.head with minecraft:air")

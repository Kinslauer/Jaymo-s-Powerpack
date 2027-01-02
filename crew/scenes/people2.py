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


def heard(c, key):
    """Whether somebody near has lately said a line of this kind aloud."""
    return key in str(crew.call("peek", **{"class": "com.jaymoskingdoms.client.SpeechBubbles", "field": "LAST_HEARD"}).get("value", ""))


def peek(cls, field):
    return str(crew.call("peek", **{"class": cls, "field": field}).get("value"))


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
    try:
        c.stage()
        tongues(c)
        c.op("kingdom heritage set @s solmeri")
        c.check("the player is of Solmeri blood", c.until(lambda: "solmeri" in kept(c, "jaymoskingdoms:heritage"), 5), kept(c, "jaymoskingdoms:heritage"))
        c.op("gamemode survival @s")
        time.sleep(3)
        c.op("effect give @s minecraft:resistance 60 4 true")     # (a fall of a dozen blocks hurts them as it hurts anyone)
        c.calm(); c.view("behind")
        c.film("the player crouches, a bar fills, and they shoot straight up with the ground breaking under them, then hang there without sinking; "
               "broken: a plain hop, or they drop straight back", 16, launch)
        c.check("the launch goes far higher than a jump", seen.get("up", 0) > 5, seen)
        c.check("with no key held they hang where they are", seen.get("up", 0) > 5 and max(seen["hang"]) - min(seen["hang"]) < 1.5, seen)
        c.check("flight ends with two taps", seen.get("up", 0) > 5 and seen.get("down"), seen)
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
        # (the scene sets him back a few steps and walks him up to where he stood)
        ways = []
        seen["offers"] = c.until(lambda: ways.append(off(start, c.state().get("pos") or start)) or offers(), 24)
        seen["walked"] = round(max(ways) - ways[-1], 1)
    c.film("black bars; two brothers quarrel over an axe, the camera cuts between them, the player's own body walks up, a mother steps in, then two answers come up on the right; "
           "broken: a frozen or floating player, a camera inside a head, people sliding without steps", 30, first)
    c.check("the cutscene begins", seen.get("on"), seen)
    c.check("the two brothers and their mother are there", (seen.get("folk") or 0) >= 3, seen)
    c.check("the two answers come up by themselves", len(seen.get("offers") or []) == 2, seen)
    c.check("the player's own body walked up to them", seen.get("on") and seen.get("walked", 0) > 2, seen)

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
            time.sleep(1)                                     # (an answer can be given once its line is out)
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
            c.op("kill @e[type=!player,distance=..80]")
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


@scene("people2-rescue-thanks", prs=[3486, 3490], needs="Get somebody back on their feet: they thank you, hold out what they have, and give it when you take it")
@in_survival
def rescue(c):
    """They fall rather than are struck down by the player: one you felled yourself is spared, not rescued, and says so."""
    tag = "crew_fallen"
    c.stage()
    tongues(c)
    c.view("first")
    mortal(c)
    c.op("item replace entity @s hotbar.0 with minecraft:air")
    c.op("item replace entity @s hotbar.1 with minecraft:bread 4")
    c.key("key.hotbar.1")
    person(c, tag, 0, 4, "gentle")
    c.until(lambda: where(c, tag), 5)
    c.op(f"damage @e[tag={tag},sort=nearest,limit=1] 200 minecraft:fall")
    down = lambda: "passed" in c.op(f"execute if entity @e[tag={tag},tag=jaymospowers_downed]")
    if not c.check("a hard fall leaves them lying, not dead", c.until(down, 6), c.near("villager", 12)):
        return
    seen = {}

    def lift(c):
        at = where(c, tag)
        c.op(f"tp @s {at[0]} {at[1]} {at[2] - 1.6} 0 50")
        time.sleep(1)
        c.look_at((at[0], at[1] + .2, at[2]))
        c.hold("key.sneak"); time.sleep(.3)
        c.hold("key.use")
        seen["up"] = c.until(lambda: not down(), 9)
        c.let_go("key.use"); c.let_go("key.sneak")
        c.look(0, 0)
        seen["thanks"] = c.until(lambda: face(c, tag) and told(c, tag, "talk_thread.jaymoskingdoms.rescue."), 14, .4)
        seen["hand"] = c.op(f"data get entity @e[tag={tag},sort=nearest,limit=1] equipment.mainhand")
        time.sleep(3)
    try:
        c.film("the player kneels by someone lying hurt, a bar fills and they stand up; they turn to the player, thank them and hold something out in their hand; "
               "broken: they walk off as if nothing had happened", 30, lift)
    finally:
        c.let_go("key.use"); c.let_go("key.sneak")
    c.check("Sneak and a held right click gets them up", seen.get("up"), seen)
    c.check("they thank the player", seen.get("up") and seen.get("thanks"), seen)
    given = re.search(r'id: "([\w:]+)"', seen.get("hand", ""))
    if not c.check("what they offer is in their hand", given, seen.get("hand")):
        return
    had = str(c.state().get("bag"))

    def take(c):
        for _ in range(3):
            face(c, tag)
            c.use()
            if c.until(lambda: c.state().get("screen"), 3):
                break
        for _ in range(8):
            c.key("space"); time.sleep(1)
            c.key("1")
            if c.until(lambda: str(c.state().get("bag")) != had, 2):
                break
    c.film("a right click, the first answer, and the coin, bite or trinket passes from their hand to the player's pack", 16, take)
    c.check("it is in the player's pack now", given[1] in str(c.state().get("bag")) and str(c.state().get("bag")) != had, c.state().get("bag"))
    c.close()


@scene("people2-carried-child", prs=[3559], needs="F and a click slings a village child over your shoulder: it cries for help, comes along, and gets away when you are hit")
@in_survival
def carried_child(c):
    c.stage()
    tongues(c)
    c.view("first")
    person(c, "crew_child", 0, 2.2, "timid")
    c.op("data merge entity @e[tag=crew_child,sort=nearest,limit=1] {Age:-24000}")
    person(c, "crew_parent", 9, 6, "brave")
    mortal(c)
    c.op("item replace entity @s hotbar.0 with minecraft:air")
    c.key("key.hotbar.1")
    time.sleep(1.5)
    gap = lambda: round(far(c, "crew_child"), 2)
    seen = {}
    if not c.check("a child stands before the player", "Age: -" in c.op("data get entity @e[tag=crew_child,sort=nearest,limit=1]") or gap() < 6, c.near("villager", 12)):
        return

    def snatch(c):
        face_low = where(c, "crew_child")
        c.op(f"tp @s {face_low[0]} {face_low[1]} {face_low[2] - 1.8} 0 25")
        c.look_at((face_low[0], face_low[1] + .5, face_low[2]))
        c.hold("key.jaymospowers.guard"); time.sleep(.15)
        c.attack(80)
        time.sleep(.1)
        c.let_go("key.jaymospowers.guard")
        seen["cry"] = c.until(lambda: heard(c, "raid.kidnap_cry"), 4, .2)
        c.view("behind")
        c.look(180, 5)
        seen["from"] = c.state()["pos"]
        c.key("key.forward", 2500)
        seen["walked"] = round(off(seen["from"], c.state()["pos"]), 1)
        seen["along"] = gap()
        time.sleep(1.5)
    try:
        c.film("the player swings a child up over the shoulder and walks off with it kicking and beating at their back; broken: an empty grab, or the child floats beside them", 14, snatch)
    finally:
        c.let_go("key.jaymospowers.guard")
    c.check("the child cries for help", seen.get("cry"), seen)
    c.check("the child comes along on the shoulder", seen.get("walked", 0) > 3 and seen.get("along", 99) < 1.3, seen)

    def hit(c):
        c.op("damage @s 2 minecraft:mob_attack by @e[tag=crew_parent,sort=nearest,limit=1]")
        seen["away"] = c.until(lambda: gap() > 2, 6, .3) and gap()
        time.sleep(1)
    c.film("a blow lands on the player: the child wriggles free and runs", 7, hit)
    c.check("a blow makes the player let go", seen.get("along", 99) < 1.3 and seen.get("away"), seen)


@scene("people2-weapon-asks", prs=[3604], needs="A heavy weapon in untrained hands: its blows land at six tenths and the action bar says what you lack")
@in_survival
def weapon_asks(c):
    """One weapon, one player: in creative nobody is ever short, so that blow is the full one."""
    c.stage()
    c.op("summon minecraft:husk ~ ~ ~2 {NoAI:1b,Silent:1b,PersistenceRequired:1b,Tags:[\"crew_post\"],Health:400f,attributes:[{id:\"minecraft:max_health\",base:400}],Rotation:[180f,0f]}")
    if not c.check("a husk to strike", c.until(lambda: hp(c, "crew_post") > 300, 5), hp(c, "crew_post")):
        return
    c.op("item replace entity @s hotbar.0 with minecraft:netherite_axe")
    c.key("key.hotbar.1")
    time.sleep(1)

    def blow():
        """What is left of a blow of twenty, dealt as the player's own."""
        was = hp(c, "crew_post")
        c.op("damage @e[tag=crew_post,limit=1] 20 minecraft:player_attack by @s")
        time.sleep(1.5)
        return round(was - hp(c, "crew_post"), 2)
    full = [blow() for _ in range(5)]
    mortal(c)
    time.sleep(1)
    words, real = [], []

    def swing(c):
        for _ in range(4):
            was = hp(c, "crew_post")
            face(c, "crew_post")
            c.attack()
            if c.until(lambda: "is too much for you" in str(c.state().get("words")), 1.5, .1):
                words.append(c.state().get("words"))
            real.append(round(was - hp(c, "crew_post"), 1))
        time.sleep(1)
    c.film("slow swings of a netherite axe, and a grey line over the hotbar that names the Might the player lacks", 11, swing)
    weak = [blow() for _ in range(5)]
    c.check("the axe still bites", real and max(real) > 0, real)
    c.check("the action bar says what the weapon asks for", words, c.state().get("words"))
    # (the least of each: a lucky blow is half again as hard)
    c.check("untrained, a blow lands at about six tenths", min(full) > 5 and .5 < min(weak) / min(full) < .72, {"trained enough": full, "untrained": weak})


@scene("people2-hail-through-bars", prs=[3787, 2587], needs="Hail somebody behind iron bars: they hear you, your words take the list's place, and they answer; behind two blocks of stone nobody hears")
def hail_bars(c):
    hails, lines = "com.jaymoskingdoms.client.HailsClient", ("com.jaymoskingdoms.client.SpeechBubbles", "TO_YOU")
    c.stage()
    tongues(c)
    c.view("first")
    c.op("item replace entity @s weapon.mainhand with minecraft:air")
    x, y, z = c.centre
    person(c, "crew_jailed", 0, 5, "cheerful")
    c.op("attribute @e[tag=crew_jailed,limit=1] minecraft:movement_speed base set 0")
    c.op(f"fill {x - 2} {y + 1} {z + 3} {x + 2} {y + 3} {z + 3} minecraft:iron_bars")
    time.sleep(1)
    seen = {}

    def hail(c):
        quiet = peek(*lines)
        face(c, "crew_jailed"); time.sleep(.5)
        c.key("key.jaymospowers.lock_on", 300)
        seen["list"] = c.until(lambda: "/" in peek(hails, "shownList"), 8)
        before = peek(hails, "saidAt")
        # (the list folds after a few seconds of the computer's own clock: a click on a folded list only opens it)
        for _ in range(4):
            time.sleep(.5)
            c.attack()
            seen["said"] = c.until(lambda: peek(hails, "saidAt") not in (before, "0") and peek(hails, "sent"), .6, .1)
            if seen["said"]:
                break
        seen["answer"] = c.until(lambda: peek(*lines) != quiet and told(c, "crew_jailed", "jaymoskingdoms"), 8)
        time.sleep(2)
    c.film("someone behind a grille is hailed: the short list beside the dot, then the player's own words where the list was, and their answer in a bubble drawn clear of the bars", 14, hail)
    c.check("the list comes up through the bars", seen.get("list"), peek(hails, "shownList"))
    c.check("what the player says is let through", seen.get("said"), seen)
    c.check("they answer", seen.get("said") and seen.get("answer"), seen)
    for _ in range(2):
        if peek(hails, "hailedId") != "-1":
            c.key("key.jaymospowers.lock_on", 300); time.sleep(1)
    c.op(f"fill {x - 2} {y + 1} {z + 2} {x + 2} {y + 3} {z + 3} minecraft:stone")
    time.sleep(1)

    def wall(c):
        face(c, "crew_jailed"); time.sleep(.5)
        c.key("key.jaymospowers.lock_on", 300)
        time.sleep(3)
        seen["walled"] = peek(hails, "hailedId")
    c.film("behind two blocks of stone no list comes up", 6, wall)
    c.check("nobody is hailed through a thick wall", seen.get("list") and seen.get("walled") == "-1", seen)


@scene("people2-film-holds-hands", prs=[3671], needs="While a film plays your clicks do nothing in the world: nothing is thrown or used; once it is over they work again")
@in_survival
def film_hands(c):
    playing = lambda: peek("com.jaymoskingdoms.client.films.LoreFilmClient", "film") not in ("None", "null", "")
    balls = lambda: int((re.findall(r"snowball x(\d+)", str(c.state().get("bag"))) or [0])[0])
    c.stage()
    c.view("first")
    c.op("gamemode survival @s")
    c.op("clear @s minecraft:snowball")
    c.op("item replace entity @s hotbar.0 with minecraft:snowball 16")
    c.key("key.hotbar.1")
    time.sleep(1)
    c.look(0, -10)
    c.use(); time.sleep(1)
    left = balls()
    if not c.check("before the film a click throws a snowball", left == 15, c.state().get("bag")):
        return
    seen = {}

    def clicks(c):
        c.op("kingdom film second_defence")
        seen["on"] = c.until(playing, 12)
        time.sleep(1)
        for _ in range(4):
            c.use(); c.attack()
            time.sleep(.6)
        seen["during"], seen["still"] = balls(), playing()
        c.hold("key.sneak")
        seen["over"] = c.until(lambda: not playing(), 6)
        c.let_go("key.sneak")
    try:
        c.film("a lore film plays; the player clicks away at it and nothing is thrown, then Sneak held skips it", 26, clicks)
    finally:
        c.let_go("key.sneak")
    c.check("the film plays", seen.get("on"), seen)
    c.check("clicks in the film throw nothing", seen.get("on") and seen.get("still") and seen.get("during") == left, seen)
    c.check("Sneak held skips it", seen.get("on") and seen.get("over"), seen)
    time.sleep(4)
    c.use(); time.sleep(1)
    c.check("afterwards a click throws again", seen.get("over") and balls() == left - 1, (left, balls()))


@scene("people2-spear-reach", prs=[3701, 4015, 3965], needs="Fighting somebody with a spear: you see the blow drawn back, and it lands from spear's length, not from six blocks away")
@in_survival
def spear_reach(c):
    c.stage()
    c.view("first")
    c.op("summon minecraft:vindicator ~ ~ ~9 {PersistenceRequired:1b,Tags:[\"crew_spear\"],equipment:{mainhand:{id:\"minecraft:iron_spear\",count:1}}}")
    if not c.check("a spearman is there", c.until(lambda: where(c, "crew_spear"), 5), c.near("vindicator", 20)):
        return
    c.op("attribute @s minecraft:max_health base set 60")
    c.op("effect give @s minecraft:instant_health 1 5 true")
    c.op("gamemode survival @s")
    hits = []

    def fight(c):
        end, was, before = time.time() + 22, health(c), 99
        while time.time() < end and len(hits) < 6:
            face(c, "crew_spear")
            now = c.state()
            at = where(c, "crew_spear")
            left, apart = float(str(now.get("health", "0")).split("/")[0]), off(at, now.get("pos"))
            if left < was - .4:
                # (the farther of the two looks round the blow: they close in between them)
                hits.append(round(min(apart, before), 2))
                # (a step back, so that the next one is thrown at full length)
                c.key("key.back", 500)
            was, before = left, apart
            time.sleep(.1)
    try:
        c.film("a vindicator with a spear: it draws the spear back, holds it a moment, and thrusts; the point reaches the player when the wound comes; "
               "broken: the player is hurt with the spearman still far off", 24, fight)
        c.check("the spear strikes the player", hits, hits)
        # (four blocks of reach, and the half-widths of two bodies)
        c.check("no blow lands from beyond its length", hits and max(hits) <= 4.7, hits)
    finally:
        c.op("attribute @s minecraft:max_health base reset")


@scene("people2-egg-in-the-face", prs=[3734], needs="Throw an egg at a townsperson: it hurts nobody and starts no fight, but they have a cross word about it")
@in_survival
def splat(c):
    c.stage()
    tongues(c)
    c.view("first")
    person(c, "crew_egged", 0, 4, "gentle")
    c.op("gamemode survival @s")
    c.op("item replace entity @s hotbar.0 with minecraft:egg 8")
    c.key("key.hotbar.1")
    time.sleep(1)
    had, seen = hp(c, "crew_egged"), {}

    def throw(c):
        for _ in range(4):
            face(c, "crew_egged")
            c.use()
            seen["word"] = c.until(lambda: told(c, "crew_egged", "splat.jaymoskingdoms.cross"), 2, .2)
            if seen["word"]:
                break
        time.sleep(3)
    c.film("an egg bursts on them; they shake it off and grumble, and nobody draws a blade; broken: they fall over, flee screaming or strike back", 12, throw)
    c.check("they say something cross about it", seen.get("word"), seen)
    c.check("it does not hurt them", had > 0 and hp(c, "crew_egged") == had, (had, hp(c, "crew_egged")))
    c.check("they neither ran nor came for the player", seen.get("word") and 1.5 < far(c, "crew_egged") < 9 and health(c) >= 19, (far(c, "crew_egged"), health(c)))


@scene("people2-stoneborn-trim", prs=[3154], needs="A Stoneborn sneaks, holds a pickaxe's right click and chips their own stones back: cobblestone falls and the body is smoother")
@in_survival
def stone_trim(c):
    was = kept(c, "jaymoskingdoms:heritage").strip('"')
    try:
        c.stage()
        c.op("kingdom heritage set @s stoneborn")
        c.op("crewforget jaymoskingdoms:stone_growth jaymoskingdoms:stone_growth_since")
        c.op("clear @s minecraft:cobblestone")
        c.op("item replace entity @s hotbar.0 with minecraft:iron_pickaxe")
        c.key("key.hotbar.1")
        c.op("gamemode survival @s")
        c.check("the player is Stoneborn", c.until(lambda: "stoneborn" in kept(c, "jaymoskingdoms:heritage"), 5), kept(c, "jaymoskingdoms:heritage"))
        time.sleep(4)
        c.calm()
        front(c)
        c.hud(False)
        c.film("a Stoneborn from the front: a layer of rock all over, raised plates on head and arms, no hair poking through; broken: a plain face, plates hanging in the air or see-through", 5)
        seen = {}

        def trim(c):
            c.look(0, 0)
            c.hold("key.sneak"); time.sleep(.4)
            c.hold("key.use")
            seen["stage"] = c.until(lambda: kept(c, "jaymoskingdoms:stone_growth") == "0", 5, .2)
            c.let_go("key.use"); c.let_go("key.sneak")
            time.sleep(1.5)
        c.film("the player chips at themselves with the pickaxe, chips fly, and the plates stand lower than before", 7, trim)
        c.check("two seconds of chipping take the stone back to just trimmed", seen.get("stage"), kept(c, "jaymoskingdoms:stone_growth"))
        c.check("cobblestone comes off", c.until(lambda: "cobblestone" in str(c.state().get("bag")), 5), c.state().get("bag"))
        c.check("the pickaxe wears a little", "damage" in c.op("data get entity @s SelectedItem"), c.op("data get entity @s SelectedItem"))
    finally:
        c.let_go("key.use"); c.let_go("key.sneak")
        c.hud(True)
        c.op(f"kingdom heritage set @s {was}" if was else "kingdom heritage clear @s")


@scene("people2-decaying-king", prs=[3361, 3519], needs="The Decaying King sleeps till you come near, rises in fire, fights, and leaves one of his spoils")
@in_survival
def decaying_king(c):
    king = "@e[type=jaymoskingdoms:decaying_king,sort=nearest,limit=1]"
    awake = lambda: "1b" in c.op(f"data get entity {king} awake")
    spoils = ("sovereign_soul_red", "withered_demon_heart", "ruinblade")
    c.stage(size=40)
    c.view("first")
    c.op("summon jaymoskingdoms:decaying_king ~ ~ ~18 {PersistenceRequired:1b,Rotation:[180f,0f]}")
    if not c.check("the king is there", c.until(lambda: c.near("decaying_king", 40), 6), c.near("", 40)):
        return
    time.sleep(2)
    c.check("from eighteen blocks off he sleeps on", "0b" in c.op(f"data get entity {king} awake"), c.op(f"data get entity {king} awake"))
    c.op("effect give @s minecraft:resistance 600 3 true")
    c.op("effect give @s minecraft:regeneration 600 3 true")
    c.op("gamemode survival @s")
    full, seen = health(c), {}

    def rise(c):
        c.look_at(c.near("decaying_king", 40)[0])
        c.op("tp @s ~ ~ ~7.5")
        seen["woke"] = c.until(awake, 8)
        end = time.time() + 18
        while time.time() < end:
            k = c.near("decaying_king", 40)
            if k:
                c.look_at(k[0])
            seen["least"] = min(seen.get("least", 99), health(c))
            time.sleep(.5)
    c.film("a huge withered king sits with his head down; as the player comes near, stone cracks, fire runs over him and he stands with a blast, then goes for them with his great sword", 28, rise)
    c.check("coming near wakes him", seen.get("woke"), seen)
    c.check("he hurts the player", seen.get("least", 99) < full, (full, seen))

    def fall(c):
        c.op("effect give @s minecraft:resistance 600 4 true")
        for _ in range(8):
            c.op(f"damage {king} 400 minecraft:player_attack by @s")
            time.sleep(.8)
        seen["drop"] = c.until(lambda: [s for s in spoils if "passed" in c.op(f'execute if entity @e[type=minecraft:item,distance=..40,nbt={{Item:{{id:"jaymospowers:{s}"}}}}]')], 14)
    c.film("beaten, he burns away in smoke and leaves something lying", 24, fall)
    c.check("the king is dead", seen.get("woke") and c.until(lambda: not c.near("decaying_king", 60), 6), c.near("decaying_king", 60))
    c.check("one of his spoils lies there", seen.get("drop") or any(s in str(c.state().get("bag")) for s in spoils), (seen.get("drop"), c.state().get("bag")))


@scene("people2-solmeri-scouts", prs=[4144, 4185], needs="Two Solmeri scouts stand over you: one kneels and talks, bronze over the uniform and golden arms bare; say no and they leave bread and mutton")
def scouts(c):
    two = "@e[tag=jaymospowers_solmere_scout]"
    many = lambda: int((re.findall(r"(?i)count: (\d+)", c.op(f"execute if entity {two}")) or [0])[0])
    playing = lambda: peek("com.jaymoskingdoms.client.scenes.StorySceneClient", "running") == "true"
    offers = lambda: [p["text"] for p in c.screen().get("parts", []) if p.get("text")]
    c.stage()
    tongues(c)
    c.view("first")
    c.op("clear @s minecraft:bread")
    c.op("clear @s minecraft:cooked_mutton")
    c.op("solmere scouts")
    if not c.check("two scouts are there", c.until(lambda: many() == 2, 5), c.near("villager", 12)):
        return
    c.check("each wears the bronze cuirass", re.search("(?i)count: 2", c.op('execute if entity @e[tag=jaymospowers_solmere_scout,nbt={equipment:{chest:{id:"jaymoskingdoms:muscle_cuirass"}}}]')),
            c.op(f"data get entity {two[:-1]},limit=1] equipment"))
    seen = {}

    def talk(c):
        seen["on"] = c.until(playing, 8)
        # (Space goes on to the next line; the question waits for its Y or N)
        for _ in range(14):
            up = offers()
            if any("Say what you came to say" in t for t in up):
                c.press("Say what you came to say.")
                break
            c.key("space"); time.sleep(.7)
        for _ in range(12):
            time.sleep(.8)
            seen["asked"] = seen.get("asked") or any("Solmere with them" in t for t in offers())
            c.key("space"); c.key("n")
            if "bread" in str(c.state().get("bag")):
                break
        seen["bread"] = c.until(lambda: "bread" in str(c.state().get("bag")), 3)
        for _ in range(6):
            if not playing():
                break
            c.key("space"); time.sleep(.8)
        time.sleep(1)
    c.film("two people in dark uniforms, a bronze muscle cuirass over it and arms of bare gold; one on a knee speaks, the other stands watch; broken: armour through the cloth, no gold, a camera inside a head", 31, talk)
    c.check("their talk opens by itself", seen.get("on"), seen)
    c.check("no, and they leave three loaves and the mutton", seen.get("bread") and "cooked_mutton" in str(c.state().get("bag")), (seen, c.state().get("bag")))
    c.check("the scouts go", seen.get("on") and c.until(lambda: many() == 0, 12), c.near("villager", 20))


@scene("people2-painting-easel", prs=[3074, 4037], needs="Paint at an easel: Sneak and a click sets the size, a held right click with a canvas and a dye paints for five seconds, and a signed work is yours")
@in_survival
def easel(c):
    c.stage()
    x, y, z = c.centre
    c.view("first")
    works = ("minecraft:painting", "immersive_paintings:painting")
    for thing in works + ("minecraft:red_dye", "jaymoskingdoms:blank_canvas"):
        c.op(f"clear @s {thing}")
    c.op(f"setblock {x} {y + 1} {z + 2} jaymoskingdoms:easel[facing=north]")
    c.op("item replace entity @s hotbar.0 with jaymoskingdoms:blank_canvas 2")
    c.op("item replace entity @s hotbar.1 with minecraft:red_dye 4")
    c.key("key.hotbar.1")
    c.op("gamemode survival @s")
    c.look_at((x + .5, y + 1.6, z + 2.5))
    time.sleep(1)
    sizes = []
    for _ in range(5):
        c.hold("key.sneak"); time.sleep(.2)
        c.use(); time.sleep(.4)
        c.let_go("key.sneak")
        sizes.append(str(c.state().get("words")))
        time.sleep(.3)
    c.check("Sneak and a click goes through the five sizes", len(set(sizes)) == 5 and "None" not in sizes, sizes)
    # (five clicks are back where they began, one block by one)
    seen = {}

    def paint(c):
        c.hold("key.use")
        seen["work"] = c.until(lambda: any(w in str(c.state().get("bag")) for w in works), 9)
        c.let_go("key.use")
        time.sleep(1)
    try:
        c.film("the player dabs at a canvas on an easel while a gold bar fills, and a picture goes into the pack; broken: a missing easel model, or a bar that never ends", 11, paint)
    finally:
        c.let_go("key.use"); c.let_go("key.sneak")
    bag = str(c.state().get("bag"))
    c.check("a picture is in the pack", seen.get("work"), bag)
    c.check("one canvas and one dye are spent", "blank_canvas x1" in bag and "red_dye x3" in bag, bag)
    work = c.op("data get entity @s Inventory")
    c.check("it is signed by its painter", seen.get("work") and '"jaymoskingdoms:work"' in work and "painter:" in work, work[-600:])
    c.close()


@scene("people2-starlight-garden", prs=[3452, 3453, 3454, 3455, 3456, 3457], needs="Bring the Starlight's plants and stone home: saplings and mushrooms grow with bone meal, stellagmite turns molten with flint and steel and cools by water")
def starlight(c):
    c.stage()
    x, y, z = c.centre
    c.view("first")
    c.hud(False)
    ours = "jaymoskingdoms:"
    c.op(f"fill {x - 9} {y} {z + 4} {x + 9} {y} {z + 11} minecraft:moss_block")
    plants = ("amaramber_grass", "mauve_fern", "conebloom", "gladespike", "withered_starlight_flower", "swamp_rose", "gloomcandle_root", "shining_mushroom", "torreya_sapling")
    # (a shining mushroom gives too much light of its own to stand on common ground)
    c.op(f"setblock {x + 6} {y} {z + 5} {ours}fantasy_grass_block")
    for i, name in enumerate(plants):
        c.op(f"setblock {x - 8 + 2 * i} {y + 1} {z + 5} {ours}{name}")
    stones = ("torreya_log", "torreya_planks", "torreya_tiles", "torreya_leaves", "springstone_bricks", "thermal_springstone", "stellagmite", "polished_stellagmite", "nightfall_mud_bricks", "cave_moss_block", "shining_mushroom_block", "bouldershroom_block")
    for i, name in enumerate(stones):
        c.op(f"setblock {x - 6 + i} {y + 1} {z + 8} {ours}{name}")
    time.sleep(1)
    stands = lambda dx, dz, name: "passed" in c.op(f"execute if block {x + dx} {y + 1} {z + dz} {ours}{name}")
    c.op("tp @s ~ ~1 ~1 0 20")
    c.film("a row of odd plants and, behind it, a row of blocks; broken: purple and black squares, or an empty place in a row", 5)
    gone = [n for i, n in enumerate(plants) if not stands(-8 + 2 * i, 5, n)] + [n for i, n in enumerate(stones) if not stands(-6 + i, 8, n)]
    c.check("every plant and block stands where it was put", not gone, gone)
    c.hud(True)
    grown = {}

    def grow(c):
        c.op("item replace entity @s hotbar.0 with minecraft:bone_meal 64")
        c.key("key.hotbar.1")
        # (one at a time, with room round it; each click is a chance, not a promise)
        for name, log in (("torreya_sapling", "torreya_log"), ("shining_mushroom", "shining_mushroom_stem")):
            c.op(f"fill {x - 9} {y + 1} {z + 3} {x + 9} {y + 20} {z + 12} minecraft:air")
            # (on the isle's own grass: it stands there in any light)
            c.op(f"setblock {x} {y} {z + 6} {ours + 'fantasy_grass_block' if 'mushroom' in name else 'minecraft:grass_block'}")
            c.op(f"setblock {x} {y + 1} {z + 6} {ours}{name}")
            c.op(f"tp @s {x + .5} {y + 1} {z + 3.2} 0 20")
            time.sleep(.5)
            for _ in range(14):
                c.look_at((x + .5, y + 1.3, z + 6.5), 60)
                c.use(60)
                grown[name] = "passed" in c.op(f"execute if block {x} {y + 1} {z + 6} {ours}{log}")
                if grown[name]:
                    break
            c.look(0, -30)
            time.sleep(1.5)
    c.film("bone meal on a torreya sapling until a tall dark tree with a red crown stands there; then on a shining mushroom until it is huge", 32, grow)
    for name in ("torreya_sapling", "shining_mushroom"):
        c.check(f"bone meal grows {name.replace('_', ' ')}", grown.get(name), grown)
    c.op(f"fill {x - 9} {y + 1} {z + 3} {x + 9} {y + 30} {z + 12} minecraft:air")
    c.op(f"setblock {x} {y + 1} {z + 5} {ours}stellagmite")
    c.op("item replace entity @s hotbar.0 with minecraft:flint_and_steel")
    time.sleep(.5)
    c.look_at((x + .5, y + 1.5, z + 5))
    c.use(); time.sleep(1)
    lit = stands(0, 5, "molten_stellagmite")
    c.shot("one block glowing like a coal")
    c.check("flint and steel turns stellagmite molten", lit, lit)
    c.op(f"setblock {x + 1} {y + 1} {z + 5} minecraft:water")
    c.check("water cools it again", lit and c.until(lambda: stands(0, 5, "stellagmite"), 4), lit)


@scene("people2-element-staves", prs=[4133], needs="The nine elements' staves and wands each have a head of their own, in the hand and in the bag")
def staves(c):
    elements = ("water", "fire", "earth", "air", "lightning", "ice", "restoration", "death", "blood")
    makes = ("wooden", "iron", "steel", "netherite")
    c.stage(time_of_day="midnight")
    c.op("clear @s")
    c.view("first")
    names = [f"jaymoskingdoms:{m}_{e}_{k}" for m in makes for e in elements for k in ("staff", "wand")]
    missing = []
    for i, n in enumerate(names[:36]):
        c.op(f"item replace entity @s {'hotbar' if i < 9 else 'inventory'}.{i if i < 9 else i - 9} with {n}")
    time.sleep(1)
    bag = str(c.state().get("bag"))
    missing += [n for n in names[:36] if n not in bag]
    c.op("gamemode survival @s")                       # (in creative E opens the shelves of every block instead)
    c.key("key.inventory"); time.sleep(1.5)
    c.film("the bag full of wooden and iron staves and wands: nine heads to tell apart at a glance; broken: purple and black squares, or the same stick 36 times", 4)
    c.close()
    for i, n in enumerate(names[36:]):
        c.op(f"item replace entity @s {'hotbar' if i < 9 else 'inventory'}.{i if i < 9 else i - 9} with {n}")
    time.sleep(1)
    bag = str(c.state().get("bag"))
    missing += [n for n in names[36:] if n not in bag]
    c.op("gamemode creative @s"); c.op("effect give @s minecraft:night_vision 600 0 true")
    c.check("all seventy-two are in the game", not missing, missing)
    front(c)
    for i, e in enumerate(elements):
        c.op(f"item replace entity @s hotbar.{i} with jaymoskingdoms:netherite_{e}_staff")

    def show(c):
        for i in range(9):
            c.key(f"key.hotbar.{i + 1}")
            time.sleep(1.4)
    c.hud(False)
    try:
        c.film("the player at night from the front with nine gold-shafted staves one after another: a wave, a brazier's flame, a mossy boulder, a feathered hoop, a spark, ice crystals, a small sun, a crowned skull, a red stone between wings; the flames and eyes glow", 15, show)
    finally:
        c.hud(True)
        c.op("clear @s")


@scene("people2-illager-kin", prs=[3264], needs="Born an illager: a vindicator lets you walk up to it, its talk card opens friendly, and one blow from you turns it on you")
@in_survival
def illager_kin(c):
    card = ("net.minecraft.client.Minecraft", "instance.gui.screen.card.attitude")
    was = kept(c, "jaymoskingdoms:heritage").strip('"')
    c.stage()
    c.view("first")
    try:
        c.op("kingdom heritage set @s illager")
        if not c.check("the player is illager-born", c.until(lambda: "illager" in kept(c, "jaymoskingdoms:heritage"), 5), kept(c, "jaymoskingdoms:heritage")):
            return
        c.op("item replace entity @s hotbar.0 with minecraft:air")
        c.key("key.hotbar.1")
        mortal(c)
        c.op('summon minecraft:vindicator ~ ~ ~5 {PersistenceRequired:1b,Tags:["crew_kin"],equipment:{mainhand:{id:"minecraft:iron_axe",count:1}}}')
        c.until(lambda: where(c, "crew_kin"), 5)
        c.key("key.forward", 600)
        full, seen = health(c), {}

        def peace(c):
            time.sleep(5)
            seen["spared"] = health(c)
            for _ in range(4):
                at = where(c, "crew_kin")
                c.op(f"tp @s {at[0]} {at[1]} {at[2] - 2} 0 0")
                face(c, "crew_kin")
                c.use()
                if c.until(lambda: "IllagerTalkScreen" in str(c.state().get("screen")), 3):
                    seen["card"] = peek(*card)
                    break
            time.sleep(3)
        c.film("a vindicator with an axe lets the player stand before it; a card opens with its face, its name or kind, and how it takes you: Friendly; no buttons to calm it, pay it or bluff", 18, peace)
        c.check("it does not strike one of its own", seen.get("spared", 0) > full - .5, (full, seen))
        c.check("its card says it is friendly", "riendly" in str(seen.get("card")), seen)
        c.close()
        time.sleep(1)

        def grudge(c):
            face(c, "crew_kin")
            c.attack()
            seen["struck"] = c.until(lambda: hp(c, "crew_kin") < 24, 2)
            seen["back"] = c.until(lambda: health(c) < full - .5, 10, .2)
        c.film("one punch, and the axe comes down on the player", 12, grudge)
        c.check("struck, it strikes back", seen.get("struck") and seen.get("back"), (seen, health(c)))
    finally:
        c.close()
        c.op(f"kingdom heritage set @s {was}" if was else "kingdom heritage clear @s")


@scene("people2-heritage-faces", prs=[3157], needs="Eight bloods from the front: horns, bark, icicles, scales and shells stand out of the face as real shapes; a Reefcrowned takes no helmet")
@in_survival
def heritage_faces(c):
    kinds = (("sylvan", "dryad"), ("verdant", "glowcap"), ("tideborn", "reefcrowned"), ("frostborn", "rimeglass"), ("dragonblood", "goldscale"),
             ("endborn", "chorusgrown"), ("emberborn", "ashen"), ("beastfolk", "scalebound"))
    was, look = (kept(c, "jaymoskingdoms:heritage").strip('"'), kept(c, "jaymoskingdoms:heritage_variant").strip('"'))
    c.stage()
    for slot in ("head", "chest", "legs", "feet"):
        c.op(f"item replace entity @s armor.{slot} with minecraft:air")
    worn = []

    def become(kind, variant):
        c.op("crewforget jaymoskingdoms:heritage_variant")
        c.op(f"kingdom heritage set @s {kind}")
        time.sleep(.3)
        c.op("crewforget jaymoskingdoms:heritage_variant")
        c.op(f"kingdom blood {variant}")
        return c.until(lambda: kind in kept(c, "jaymoskingdoms:heritage") and variant in kept(c, "jaymoskingdoms:heritage_variant"), 1.5, .2)
    try:
        become(*kinds[0])
        # (becoming something new is told across the screen: let it pass)
        time.sleep(4)
        c.calm()
        front(c)
        c.hud(False)

        def change(c):
            for kind, variant in kinds:
                if become(kind, variant):
                    worn.append(variant)
                time.sleep(1.8)
        c.film("the player's face, one blood after another: bark and leaves, mushroom caps, coral and fins, icicles, gold scales and horns, chorus knobs, ash and embers, a lizard's crest; "
               "broken: a plain face, boxes that hang in the air, purple and black, or hair through the horns", 32, change)
        c.check("the player was each of the eight", len(worn) == len(kinds), worn)
        c.check("one is a Reefcrowned again", become("tideborn", "reefcrowned"), kept(c, "jaymoskingdoms:heritage_variant"))
        c.op("item replace entity @s armor.head with minecraft:iron_helmet")
        off_again = c.until(lambda: "iron_helmet" in str(c.state().get("bag")) and "iron_helmet" not in c.op("data get entity @s equipment.head"), 6)
        c.check("a helmet will not stay on a Reefcrowned's crown: it goes back to the pack", off_again, (c.op("data get entity @s equipment.head"), c.state().get("bag")))
    finally:
        c.hud(True)
        c.op("crewforget jaymoskingdoms:heritage_variant")
        c.op(f"kingdom heritage set @s {was}" if was else "kingdom heritage clear @s")
        if was and look:
            c.op("crewforget jaymoskingdoms:heritage_variant")
            c.op(f"kingdom blood {look}")


@scene("people2-rank-crests", prs=[3886], needs="Soldiers' ranks show on their helms: a tuft, a plume, a crest with a tail, a leader's crest and plume, and an archer's feather")
def rank_crests(c):
    c.stage()
    x, y, z = c.centre
    c.view("first")
    c.op("tp @s ~ ~ ~-3 0 0")
    # (militia, soldier, knight, veteran, leader; 8 more is the bow)
    line = (("militia", 0), ("soldier", 1), ("knight", 2), ("veteran", 3), ("leader", 4), ("archer", 9))
    for i, (name, code) in enumerate(line):
        tag = f"crew_{name}"
        person(c, tag, 5 - 2 * i, 2.5, "brave", "male")
        c.op(f'data merge entity @e[tag={tag},limit=1] {{NoAI:1b,"fabric:attachments":{{"jaymoskingdoms:troop_rank":{code}}}}}')
        c.op(f"item replace entity @e[tag={tag},limit=1] armor.head with minecraft:iron_helmet")
    crest = lambda name: kept(c, "jaymoskingdoms:troop_crest", f"@e[tag=crew_{name},limit=1]")
    c.until(lambda: crest("leader") and crest("archer"), 12)
    got = {name: crest(name) for name, _ in line}
    c.hud(False)

    def along(c):
        c.op(f"tp @s {x - 4.5} {y + 1} {z - .5} 0 5")
        c.hold("key.left")
        time.sleep(4)
        c.let_go("key.left")
        c.op(f"tp @s {x + .5} {y + 1} {z - 4} 0 2")
        time.sleep(2)
    try:
        c.film("six soldiers in iron helms in a row: nothing on the first, a short tuft, a long feather at one side for the archer, a tall plume with a tip of another colour, a crest from brow to nape with a tail, "
               "and a bigger crest with a plume in front; broken: a crest floating over the helm, or none at all", 9, along)
    finally:
        c.let_go("key.left")
        c.hud(True)
    c.check("a militia man wears nothing", not got["militia"] and got["leader"], got)
    c.check("the other five each wear their rank's", all(got[n] for n, code in line if code) and len({got[n] for n, code in line if code}) == 5, got)


@scene("people2-seated-player", prs=[4542], needs="Sit in the barber's chair: you sit on its seat, not a quarter of a block over it")
@in_survival
def seated(c):
    c.stage()
    x, y, z = c.centre
    c.view("first")
    c.op("item replace entity @s hotbar.0 with minecraft:air")
    c.key("key.hotbar.1")
    c.op(f"setblock {x} {y + 1} {z + 2} jaymoskingdoms:barber_chair[facing=north]")
    time.sleep(.5)
    c.look_at((x + .5, y + 1.4, z + 2.5))
    c.use()
    sat = c.until(lambda: "cushion" in str(c.state().get("riding")), 4)
    c.close()
    c.view("behind")
    c.look(90, 10)
    c.film("the player sits back in a barber's chair, seen from the side: the seat of the trousers on the cushion, no gap of air under them", 4)
    at = c.state().get("pos") or [0, 0, 0]
    # (nine sixteenths is the seat's top, and a rider's feet hang six tenths below what they sit on)
    c.check("a right click sits the player down", sat, c.state().get("riding"))
    c.check("they sit on the seat itself", sat and abs(at[1] - (y + 1 + 9 / 16 - .6)) < .1, at[1] - y)
    c.key("key.sneak", 300)
    c.check("Sneak gets up again", sat and c.until(lambda: not c.state().get("riding"), 4), c.state().get("riding"))


@scene("people2-kaiju-heights", prs=[2797], needs="The seven kaiju stand at their own heights, from eight blocks to twenty-two, and none is a missing model")
def kaiju(c):
    sizes = (("deep_skitter", 8), ("deep_wretch", 10), ("deep_gloomwing", 10), ("deep_lancer", 12), ("deep_behemoth", 14), ("deep_horncrest", 14), ("deep_matriarch", 22))
    c.stage(size=40)
    x, y, z = c.centre
    c.view("first")
    c.hud(False)
    c.op(f"tp @s {x + .5} {y + 1} {z - 18} 0 -12")
    wrong = {}

    def march(c):
        for name, tall in sizes:
            c.op(f'execute positioned {x + .5} {y + 1} {z + 12} run summon jaymoskingdoms:{name} ~ ~ ~ {{NoAI:1b,PersistenceRequired:1b,Tags:["crew_deep"],Rotation:[150f,0f]}}')
            up = lambda h: "passed" in c.op(f"execute positioned {x} {y + 1 + h} {z + 11.5} if entity @e[type=jaymoskingdoms:{name},dx=0,dy=0,dz=0]")
            there = c.until(lambda: up(1), 2)
            if not there or not up(tall - 1.5) or up(tall + .5):
                wrong[name] = (bool(there), up(tall - 1.5), up(tall + .5))
            time.sleep(1.8)
            c.op(f"tp @e[tag=crew_deep] {x} -200 {z}")
            c.op("kill @e[tag=crew_deep]")
    try:
        c.film("seven beasts of violet and amber one after another on a wide floor, the last twice as tall as most; broken: a purple and black block, nothing at all, or a beast sunk in the floor", 32, march)
    finally:
        c.hud(True)
        c.op("kill @e[tag=crew_deep]")
    c.check("each stands as tall as its kind should", not wrong, wrong)


@scene("people2-blast-throws-blocks", prs=[2577], needs="Light a charge under a heap of planks and dirt: whole blocks fly out tumbling and land as blocks some way off")
def blast(c):
    c.stage()
    x, y, z = c.centre
    c.view("first")
    c.op(f"tp @s {x + .5} {y + 1} {z - 9} 0 0")
    c.op(f"fill {x - 2} {y + 1} {z + 6} {x + 2} {y + 2} {z + 10} minecraft:oak_planks")
    c.op(f"fill {x - 2} {y + 3} {z + 6} {x + 2} {y + 3} {z + 10} minecraft:dirt")
    c.op(f"setblock {x} {y + 2} {z + 8} minecraft:air")
    time.sleep(1)
    air, most = (lambda: int((re.findall(r"(?i)count: (\d+)", c.op("execute if entity @e[type=jaymoskingdoms:thrown_block]")) or [0])[0])), [0]

    def bang(c):
        c.op(f"summon minecraft:tnt {x + .5} {y + 2} {z + 8.5} {{fuse:50}}")
        for n in watch(6, air, .1):
            most[0] = max(most[0], n)
    c.film("a heap of planks under earth bursts: whole blocks turn over in the air trailing dust, bounce nobody knows where and lie as blocks round the hole; broken: the blocks just vanish", 9, bang)
    c.check("whole blocks fly", most[0] > 0, most[0])
    c.check("no more than ten fly from one charge", 0 < most[0] <= 10, most[0])
    c.check("they all come down", most[0] and c.until(lambda: air() == 0, 8), air())
    # (the heap's own ground is left out: what lies beyond it got there through the air)
    lie = 0
    for box in ((-22, -22, 22, 5), (-22, 11, 22, 22), (-22, 6, -3, 10), (3, 6, 22, 10)):
        for was, now in (("oak_planks", "birch_planks"), ("dirt", "coarse_dirt")):
            said = c.op(f"fill {x + box[0]} {y + 1} {z + box[1]} {x + box[2]} {y + 3} {z + box[3]} minecraft:{now} replace minecraft:{was}")
            lie += int((re.findall(r"filled (\d+)", said) or [0])[0])
    c.check("some lie as blocks beyond the heap", lie > 0, lie)


@scene("people2-danger-in-sight", prs=[2773, 2676], needs="A monster shut away behind stone does not stop a townsperson talking; one they can see does, and they run somewhere instead of on the spot")
@in_survival
def danger(c):
    c.stage()
    tongues(c)
    c.view("first")
    x, y, z = c.centre
    c.op("item replace entity @s hotbar.0 with minecraft:air")
    c.key("key.hotbar.1")
    # a stone box with a zombie in it, eight blocks behind them
    c.op(f"fill {x - 1} {y + 1} {z + 11} {x + 1} {y + 4} {z + 13} minecraft:stone hollow")
    c.op(f'summon minecraft:zombie {x + .5} {y + 1} {z + 12.5} {{NoAI:1b,Silent:1b,PersistenceRequired:1b,Tags:["crew_shut"],equipment:{{head:{{id:"minecraft:iron_helmet",count:1}}}}}}')
    c.op(f"setblock {x} {y + 2} {z + 12} minecraft:air")
    person(c, "crew_calm", 0, 3, "gentle")
    time.sleep(3)
    seen = {}

    def chat(c):
        seen["talks"] = open_talk(c, "crew_calm", 3)
        time.sleep(1.5)
    c.film("a stone box stands behind them with a zombie shut inside; they talk as on any day; broken: they will not stop, and nobody can see why", 14, chat)
    c.check("a monster behind stone stops nobody talking", "zombie" in str(c.near("zombie", 24)) and seen.get("talks"), (seen, c.near("zombie", 24)))
    c.close()
    time.sleep(1)
    began = where(c, "crew_calm") or [0, 0, 0]
    steps = []

    def sight(c):
        c.op(f"fill {x - 1} {y + 1} {z + 11} {x + 1} {y + 4} {z + 13} minecraft:air")
        c.op(f"tp @e[tag=crew_calm,limit=1] {x + .5} {y + 1} {z + 6.5} 0 0")
        began[:] = [x + .5, y + 1, z + 6.5]
        for _ in range(14):
            at = where(c, "crew_calm")
            if at:
                steps.append(round(off(at, began), 1))
                c.look_at(at, 100)
            time.sleep(.7)
    c.film("the box is gone and the zombie stands in the open: they see it and run well away from it; broken: they run on the spot", 14, sight)
    c.check("seeing it, they get away from it", steps and max(steps) > 5, steps)
    at = where(c, "crew_calm") or began
    c.check("away, not past it", steps and max(steps) > 5 and off(at, [x + .5, y + 1, z + 12.5]) > 8, (at, steps))


@scene("people2-pyre-keeper", prs=[4294], needs="The Pyre Keeper by night: a horned swordsman in black and red armour with a great odachi, who comes for you with it")
@in_survival
def pyre_keeper(c):
    """Its sword once broke the drawing of every creature in the game: the player and a cow are in the film for that."""
    c.stage(time_of_day="midnight")
    c.view("first")
    c.op('summon minecraft:cow ~2 ~ ~4 {NoAI:1b,PersistenceRequired:1b,Tags:["crew_cow"]}')
    c.op('summon jaymoskingdoms:pyre_keeper ~ ~ ~9 {PersistenceRequired:1b,Tags:["crew_pyre"],Rotation:[180f,0f]}')
    if not c.check("he stands there", c.until(lambda: where(c, "crew_pyre"), 6), c.near("pyre_keeper", 24)):
        return
    mortal(c)
    c.op("effect give @s minecraft:regeneration 600 2 true")
    c.op("effect give @s minecraft:night_vision 600 0 true")
    full, seen = health(c), {"least": 99}

    def fight(c):
        c.key("key.forward", 400)
        end = time.time() + 20
        while time.time() < end:
            at = where(c, "crew_pyre")
            if at:
                c.look_at((at[0], at[1] + 1.6, at[2]), 100)
            seen["least"] = min(seen["least"], health(c))
            time.sleep(.2)
    c.hud(False)
    try:
        c.film("a horned fighter in black and red armour swings a very long sword in the dark, with fire on some of the cuts; a cow stands by; broken: no sword in his hands, or nobody and nothing is drawn at all", 22, fight)
    finally:
        c.hud(True)
    c.check("his sword finds the player", seen["least"] < full - .5, (full, seen))
    c.check("the game still draws", c.state().get("fps", 0) > 0 and where(c, "crew_pyre"), c.state().get("fps"))


@scene("people2-life-story-pages", prs=[3555, 3562, 3672, 3144, 2842], needs="A new life story: a man and a woman side by side, steady; pick one, turn the answers of a page with the arrows, and go back; then a life begins")
def life_story(c):
    import newcomer
    page = ("com.jaymoskingdoms.client.LifeStoryScreen", "draft.step")
    gender = ("com.jaymoskingdoms.client.LifeStoryScreen", "draft.gender")
    up = lambda: "LifeStoryScreen" in str(c.state().get("screen"))
    words = lambda: [p["text"] for p in c.screen().get("parts", []) if p.get("text") and not p.get("off")]
    was = kept(c, "jaymoskingdoms:heritage").strip('"')
    c.stage()
    seen = {}
    c.op("kingdom story reset @s")
    try:
        if not c.check("the life story opens", c.until(up, 20), c.state().get("screen")):
            return
        time.sleep(1)
        seen["page"], seen["none"] = peek(*page), peek(*gender)
        # (a step further, if it opens on some page before the first)
        c.film("Who are you? A man on the left and a woman on the right, large, looking slowly about; broken: one flickers or pops in and out, or a head turned right round", 7)
        w, h = (c.screen().get("size") or [400, 240])[:2]
        c.check("nobody is picked yet, and the story cannot be skipped before one is", seen["none"] == "-1" and not any("second thought" in t for t in words()), (seen, words()))
        crew.call("mouse", button="left", x=w * .75, y=h * .45)
        c.check("a click on the right half picks the woman", c.until(lambda: peek(*gender) == "1", 4), peek(*gender))
        crew.call("mouse", button="left", x=w * .25, y=h * .45)
        c.check("a click on the left half picks the man", c.until(lambda: peek(*gender) == "0", 4), peek(*gender))

        def pages(c):
            if "Next" in words():
                c.press("Next")
            seen["second"] = c.until(lambda: peek(*page) not in (seen["page"], "null"), 4) and peek(*page)
            for _ in range(5):
                time.sleep(1.2)
                c.key("right")
            time.sleep(1.5)
            if "Back" in words():
                c.press("Back")
            seen["back"] = c.until(lambda: peek(*page) == seen["page"], 4)
        c.film("the first question: the answer's picture between two arrows on the left, the player on the right changing with each answer, Back and On second thought each in a row of their own at the foot; then back to the man and the woman", 20, pages)
        c.check("Next turns the page", seen.get("second"), seen)
        c.check("Back goes back to the first page", seen.get("second") and seen.get("back"), seen)
    finally:
        # everything left to fate, as a player in a hurry does, until the world is there again
        end, clear = time.time() + 80, 0
        while time.time() < end and clear < 3:
            s = crew.call("screen")
            kind = (s.get("screen") or "none").split(".")[-1]
            newcomer.step(kind, s, [p["text"] for p in s.get("parts", []) if p.get("text") and not p.get("off")])
            clear = clear + 1 if kind == "none" else 0
            time.sleep(1.5)
        c.op(f"kingdom heritage set @s {was}" if was else "kingdom heritage clear @s")
    c.check("a life begins", clear >= 3 and c.state().get("pos"), c.state().get("screen"))

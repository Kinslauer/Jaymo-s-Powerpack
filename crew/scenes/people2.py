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
        c.hold("key.jaymospowers.guard"); time.sleep(.2)
        c.attack(150)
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
    full = [blow() for _ in range(3)]
    mortal(c)
    time.sleep(1)
    words, real = [], []

    def swing(c):
        for _ in range(4):
            was = hp(c, "crew_post")
            face(c, "crew_post")
            c.attack()
            if c.until(lambda: "asks for more than you have" in str(c.state().get("words")), 1.5, .1):
                words.append(c.state().get("words"))
            real.append(round(was - hp(c, "crew_post"), 1))
        time.sleep(1)
    c.film("slow swings of a netherite axe, and a grey line over the hotbar that names the Might the player lacks", 11, swing)
    weak = [blow() for _ in range(3)]
    c.check("the axe still bites", real and max(real) > 0, real)
    c.check("the action bar says what the weapon asks for", words, c.state().get("words"))
    c.check("untrained, a blow lands at about six tenths", max(full) > 5 and .5 < sum(weak) / sum(full) < .7, {"trained enough": full, "untrained": weak})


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

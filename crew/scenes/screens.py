"""Screens, menus, wheels and the on-screen display, opened by the keys a player has for them.

Most of these menus paint their own rows, so they are clicked by place: the crew's window is 640 by 360 of the screen's units.
"""
import math
import subprocess

from scene import *

ME = '@s "fabric:attachments"'
BELT_KEY, WHEEL = "key.jaymospowers.sit", "ActionWheelScreen"
MENU_KEY = "key.jaymospowers.menu"


# ---- hands and eyes for menus
def showing():
    return crew.call("screen").get("screen", "none")


def shows(c, name, seconds=15):
    return c.until(lambda: name in showing(), seconds, .3)


def click(x, y, button="left"):
    return crew.call("mouse", x=x, y=y, button=button)


def point(x, y):
    return crew.call("cursor", x=x, y=y)


def texts(c):
    return [p.get("text") or "" for p in c.screen().get("parts", [])]


def says(c, text, seconds=10):
    return c.until(lambda: any(text.lower() in t.lower() for t in texts(c)), seconds, .3)


def held_by(cls, field):
    return str(crew.call("peek", **{"class": cls, "field": field}).get("value", ""))


def on_screen(field):
    return held_by("net.minecraft.client.Minecraft", "instance.gui.screen." + field)


def line():
    """The words over the hotbar, by their name in the language file."""
    return held_by("net.minecraft.client.Minecraft", "instance.gui.hud.overlayMessageString")


def slot(c, index):
    """Where a slot with something in it is, and what it holds."""
    for s in c.screen().get("slots", []):
        m = re.match(r"(\d+) @([-\d.]+),([-\d.]+) (.*)", s)
        if m and int(m[1]) == index:
            return float(m[2]), float(m[3]), m[4]


def hand(c, item, count=1):
    c.op(f"item replace entity @s hotbar.0 with {item} {count}")
    c.key("key.hotbar.1")
    time.sleep(1)


def picture(name):
    f = crew.shot(name)["file"]
    return subprocess.run(["ffmpeg", "-loglevel", "error", "-i", f, "-vf", "scale=1280:720,format=gray", "-f", "rawvideo", "-"], capture_output=True).stdout


def changed(a, b, box):
    """How many dots differ plainly between two pictures, in a box of them."""
    x0, y0, x1, y1 = box
    return sum(abs(a[y * 1280 + x] - b[y * 1280 + x]) > 40 for y in range(y0, y1) for x in range(x0, x1))


# ---- the H menu
PAGES = ("CharacterScreen", "BaublesScreen", "PowerScreen", "LevelScreen", "ClassScreen", "SkillScreen", "RetakingScreen", "ValorScreen", "GrowthScreen",
         "TitlesScreen", "JournalScreen", "TierScreen", "DailyTaskScreen", "FactionScreen", "MapScreen", "SoundBrowserScreen", "PartyScreen",
         "CompanionsScreen", "FollowersScreen", "NoticesScreen", "RewardsScreen", "SettingsScreen")


@scene("h-menu-every-page", prs=[4550, 4537, 2699, 2749, 2792, 2948, 3096],
       needs="H opens the menu, the mouse wheel over its bar turns to every page in turn, each page is drawn whole, and the gear opens Settings")
def every_page(c):
    c.stage()
    c.op("give @s jaymoskingdoms:journal")
    c.key(MENU_KEY)
    if not c.check("H opens the menu", c.until(lambda: showing() != "none", 15), showing()):
        return
    seen, knock, under = [], [], {}

    def page():
        s = crew.call("screen")
        # (the bar is 26 high: a heading there is behind it. Words a page paints itself can't be asked for, so the film shows those)
        hid = [p["text"] for p in s.get("parts", []) if p.get("is") == "StringWidget" and p.get("text") and p["at"][1] < 26]
        if hid:
            under[s["screen"].split(".")[-1]] = hid
        return s.get("screen", "none"), s.get("title"), len(s.get("parts", []))

    def turn(c, by):
        stuck = 0
        while stuck < 2 and len(seen) < 45:
            now = page()
            seen.append(now[0])
            if "menu.CharacterScreen" in now[0] and not knock:
                knock.append([t for t in texts(c) if "Knockout" in t])
                c.press("Knockout"); time.sleep(1)
                knock.append([t for t in texts(c) if "Knockout" in t])
                c.press("Knockout")
            time.sleep(.6)
            if "FieldGuide" in now[0]:      # (another mod's book, at this end: the wheel turns its own leaves, empty ones, and never the menu's)
                break
            point(590, 13)
            crew.call("scroll", by=by)
            stuck = 0 if c.until(lambda: page() != now, 4, .3) else stuck + 1
        seen.append(showing())

    c.film("H menu: pages turn one by one from Character to the Field Guide (another mod's book, the last). Each has a heading and its own content; nothing overlaps, runs off its panel or stays empty",
           5, lambda c: turn(c, -1), every=300)
    c.close(); time.sleep(1)
    c.key(MENU_KEY)
    c.until(lambda: showing() != "none", 15)
    click(627, 13)
    c.check("the gear opens Settings", shows(c, "menu.SettingsScreen"), showing())
    c.film("H menu from the other end: Settings, then the pages before it (Rewards, Notices, Followers, Companions, Party, Sounds). Each is drawn whole",
           5, lambda c: turn(c, 1), every=300)
    c.close()
    names = {s.split(".")[-1] for s in seen}
    missing = [p for p in PAGES if p not in names]
    c.check("every page was reached", not missing, f"missing {missing}; saw {sorted(names)}")
    c.check("no page's heading is behind the menu's bar", not under, under)
    c.check("the Knockout button on the Character page flips", len(knock) == 2 and knock[0] and knock[0] != knock[1], knock)


# ---- the ] wheel
def wheels_open_by(c, tap):
    """Settings, Accessibility, Wheels: clicked as a player would until it says what's wanted."""
    c.key(MENU_KEY)
    c.until(lambda: showing() != "none", 15)
    click(627, 13)
    shows(c, "menu.SettingsScreen")
    mode = lambda: held_by("com.jaymospowers.client.WheelMode", "tap")
    # (rows are 16 apart. Which one is Wheels moves as settings are added, so a row that turns out to be another one is stepped back)
    for turn in range(8):
        for y in (305, 289, 273) if turn == 0 else (305,):
            if mode() == tap:
                break
            click(412, y)
            if c.until(lambda: mode() == tap, 1, .2):
                break
            if "menu.SettingsScreen" not in showing():
                c.note(f"the row at {y} opened {showing()}")
                return False
            click(412, y, "right")
        if mode() == tap:
            break
        crew.call("cursor", x=412, y=200)
        c.scroll(-1); time.sleep(.3)
    time.sleep(1)
    return mode() == tap


def wheel_ring(c, name, ring, angles, far):
    """The pointer goes round until the wheel lights what's wanted (how many there are depends on the character)."""
    for a in angles:
        point(320 + far * math.sin(math.radians(a)), 180 - far * math.cos(math.radians(a)))
        if c.until(lambda: on_screen("selected") == str(ring), 1.2, .2):
            return True
    c.note(f"{name} was not found on the wheel")


@scene("wheel-tap-to-open", prs=[3872], needs="Settings, Wheels: Tap to open. The ] wheel then stays open with no key held, and a second tap shuts it")
def tap_to_open(c):
    c.stage()
    try:
        set_to = []
        c.film("the Settings page: the Wheels row under Accessibility goes from Hold to open to Tap to open", 4, lambda c: set_to.append(wheels_open_by(c, "true")))
        if not c.check("the Wheels row takes Tap to open", set_to[0]):
            return
        c.close(); time.sleep(1)

        def tap(c):
            c.hold(BELT_KEY)
            shows(c, WHEEL)
            c.let_go(BELT_KEY)
            for a in (60, 120, 180, 240, 300):
                time.sleep(.8)
                point(320 + 50 * math.sin(math.radians(a)), 180 - 50 * math.cos(math.radians(a)))
        c.film("the ] wheel stays open after the key is let go, and its slices light as the pointer passes", 6, tap)
        c.check("the wheel is still open with no key held", WHEEL in showing(), showing())
        point(320, 180); time.sleep(1)
        c.key(BELT_KEY, 300)
        c.check("a second tap shuts it", c.until(lambda: showing() == "none", 10), showing())
    finally:
        c.close(); time.sleep(.5)
        c.check("the Wheels row goes back to Hold to open", wheels_open_by(c, "false"))
        c.close()


@scene("wheel-readies-a-gesture", prs=[3597, 2910, 3478],
       needs="Hold ], pick Wave: it is readied and said so, Wheel pick (Left Control) waves, and the wheel's middle clears it")
def readies(c):
    c.stage()
    c.check("the camera stands in front of the player", c.view("front"))
    done = {}

    def choose(c):
        c.hold(BELT_KEY)
        done["open"] = shows(c, WHEEL)
        if on_screen("view") != "-1":
            click(320, 100, "right"); time.sleep(1)
        # (Gestures is the second slice of three, four or five; Wave the second to fourth of its ring)
        if wheel_ring(c, "Gestures", 1, (120, 90, 72, 60, 105), 50):
            crew.call("mouse", button="left")
            c.until(lambda: on_screen("view") == "1", 5)
            if wheel_ring(c, "Wave", 2, range(22, 110, 8), 80):
                crew.call("mouse", button="left")
        c.until(lambda: showing() == "none", 6)
        c.let_go(BELT_KEY)
        done["said"] = c.until(lambda: "wheel_pick.on" in line() and line(), 6)
    c.film("holding ] opens a wheel of named slices, with a Press Tab sign over it if there are powers or magic. Gestures opens a ring, Wave is picked, the wheel shuts and a line over the hotbar says Wave is readied",
           4, choose)
    c.check("holding ] opens the wheel", done.get("open"))
    if not c.check("Wave is readied and the line says so", done.get("said"), line()):
        c.close(); c.view("first")
        return
    c.film("Left Control: the player, seen from the front, raises a hand and waves it", 5, lambda c: (time.sleep(1), c.key("key.jaymospowers.wheel_pick", 150)))

    def clear(c):
        c.hold(BELT_KEY)
        shows(c, WHEEL)
        point(320, 180); time.sleep(1.2)
        c.let_go(BELT_KEY)
        done["cleared"] = c.until(lambda: "wheel_pick.cleared" in line(), 6)
    c.film("] let go over the wheel's middle: it shuts, and a line says nothing is readied any more", 3, clear)
    c.check("the middle clears the pick", done["cleared"], line())
    c.view("first")


# ---- on-screen display
@scene("glance", prs=[4548], needs="No bars or numbers at rest; holding Caps Lock fades them in with a line saying where you are; letting go fades them out")
def glance(c):
    c.stage()
    c.op("gamemode survival @s")
    c.op("effect give @s minecraft:speed 120 0")    # (with its icon: one that runs down on show once kept the bars up for good)
    c.look(0, 60)
    time.sleep(14)                                 # (a bar that has just changed stays up a few seconds of its own)
    rest = picture("glance-rest")

    def peek(c):
        time.sleep(1.5)
        c.hold("key.jaymospowers.glance")
        time.sleep(4)
        c.seen = picture("glance-held")
        c.let_go("key.jaymospowers.glance")
        time.sleep(4)
    c.film("looking at a bare floor: no hearts, food or hotbar and only one word by the crosshair. Caps Lock held: hearts, food, hotbar, the effect icon and, near the top, a line with the biome and coordinates fade in. Let go: all fade out",
           10, peek)
    after = picture("glance-after")
    for what, box in (("the place line near the top", (400, 0, 880, 60)), ("the bars and hotbar at the foot", (440, 610, 840, 718))):
        up, left = changed(rest, c.seen, box), changed(rest, after, box)
        c.check(f"{what}: comes up while Caps Lock is held", up > 300, f"{up} dots changed")
        c.check(f"{what}: gone again after", left < max(150, up // 5), f"{left} dots still changed")
    c.op("gamemode creative @s")


@scene("downed-screen", prs=[4549], needs="A blow that would kill puts you on the ground instead: the screen goes quiet and grey, one line says what to do, and holding sneak gets you up")
def downed(c):
    c.stage()
    c.op("wounds heal @s")
    c.op("gamemode survival @s")
    time.sleep(2)
    down = lambda: re.search(r"data: \d+L", c.op(f'data get entity {ME}."jaymospowers:downed"'))

    def fall(c):
        time.sleep(1)
        for _ in range(3):
            c.op(f"damage @s {float(c.state()['health'].split('/')[0]) + 3:.0f} minecraft:generic")
            if c.until(down, 4):
                break
    c.film("a deadly blow: the player drops to the ground, colour drains from the view and every bar leaves the screen", 9, fall)
    if not c.check("downed, not dead", down() and not c.state().get("dead"), c.state().get("health")):
        c.op("gamemode creative @s")
        return
    c.op("wounds heal @s")                         # (one too hurt to rise would give up by holding sneak)
    hint = c.until(lambda: "downed.rise_hint" in line(), 15)
    c.check("a line over the hotbar says how to get up", hint, line())
    c.film("on the ground: grey, still, no bars, and one readable line saying to hold sneak to get up", 4)
    if hint:
        up = []

        def rise(c):
            c.hold("key.sneak")
            up.append(c.until(lambda: not down(), 30))
            c.let_go("key.sneak")
        c.film("sneak held: a bar fills as the player climbs to their feet, then colour comes back to the view", 12, rise)
        c.check("holding sneak gets them up alive", up[0] and not c.state().get("dead"), c.state().get("health"))
    c.op("gamemode creative @s")
    c.op("wounds heal @s")


# ---- books and bodies
@scene("journal-pages", prs=[2729, 3213, 3313, 4017],
       needs="M opens the Traveller's Journal; its eleven tabs open, the map page shows the map and its button the world map, and a beast you killed is in the Bestiary")
def journal(c):
    c.stage()
    c.op("summon minecraft:zombie ~ ~ ~4 {NoAI:1b}")
    c.until(lambda: c.near("minecraft:zombie", 8), 10)
    c.op("damage @e[type=minecraft:zombie,distance=..8,limit=1] 200 minecraft:player_attack by @s")
    c.key("key.jaymoskingdoms.journal")
    c.until(lambda: showing() != "none", 8)
    other = showing()
    if other != "none" and "JournalScreen" not in other:
        c.check("no other mod's window comes up on the journal's key", False, other)
        c.close(); time.sleep(1)
        c.key("key.jaymoskingdoms.journal")
    elif other == "none":
        c.note("this character wears no journal: given one")
        c.op("give @s jaymoskingdoms:journal")
        c.key("key.jaymoskingdoms.journal")
    if not c.check("M opens the journal", shows(c, "JournalScreen"), showing()):
        return
    page = lambda: int(held_by("com.jaymoskingdoms.client.JournalScreen", "lastPage"))

    def tab(which):
        # (the open tab is 100 wide with its name, the others an icon each, 24 wide, 4 between)
        x = 130 + sum((100 if i == page() else 24) + 4 for i in range(which))
        click(x + 12, 86)
        return c.until(lambda: page() == which, 5, .3)
    names = ("Quests", "Map", "Reputation", "Stories", "Past", "Casebook", "People", "Places", "Secrets", "Bestiary", "Powers")
    opened = {}

    def leaf(c):
        for i, n in enumerate(names):
            opened[n] = bool(tab(i))
            time.sleep(1.2)
            if n == "Map":
                opened["zoom"] = "+" in texts(c)
    c.film("the journal turns through Quests, Map (a real map of the land, not black or blank), Reputation, Stories, Past, Casebook, People, Places, Secrets, Bestiary and Powers. Each page has words on it, if only to say it is empty",
           5, leaf, every=200)
    c.check("every tab opens its page", all(opened.get(n) for n in names), opened)
    c.check("the map page has its zoom buttons", opened.get("zoom"))
    tab(9); time.sleep(1)
    notes = held_by("com.jaymoskingdoms.client.JournalClient", "crumbs")
    c.check("the zombie is written in the Bestiary", "zombie" in notes, notes)
    # (a row for each, 18 apart, in the order they are kept: a fisher's catches or another beast may stand above it)
    rows = re.findall(r"Note\[tab=3, key=([^,\]]*)", notes)
    row = next((i for i, key in enumerate(rows) if "zombie" in key), 1)
    click(190, 109 + 18 * row); time.sleep(1)
    c.check("pressed, the zombie's row is the one that opens", on_screen("crumb") == str(row), f"row {on_screen('crumb')} is open; kept: {rows}")
    c.shot("Bestiary: Zombie is listed on the left, and its page on the right hints at what it is and how it fights")
    tab(1); time.sleep(1)
    c.press("World map")
    c.check("World map opens the atlas", c.until(lambda: "WorldMap" in showing(), 10), showing())
    c.film("the full world map, opened from the journal", 3)
    c.close()


@scene("body-loot-screen", prs=[2960, 3506],
       needs="Sneak and right-click a body: its loot screen opens with its arrows in it, an arrow is pulled from there, and its armour can be taken off and put back on")
@in_survival
def body_loot(c):
    c.stage()
    c.op("gamemode survival @s")
    c.op("item replace entity @s weapon.mainhand with minecraft:air")
    c.op('summon minecraft:pillager ~ ~ ~4 {NoAI:1b,PersistenceRequired:1b,equipment:{chest:{id:"minecraft:iron_chestplate",count:1}}}')
    foe = c.until(lambda: c.near("pillager", 10), 15)
    if not c.check("a pillager to shoot", foe):
        return
    for _ in range(3):
        c.op("summon minecraft:arrow ~ ~1.2 ~1.5 {Motion:[0.0d,0.0d,1.6d],pickup:1b}")
        time.sleep(1.5)
    c.op("kill @e[type=minecraft:pillager,distance=..12]")
    body = c.until(lambda: c.near("jaymoskitchen:corpse", 14), 15)
    if not c.check("it leaves a body", body):
        return
    time.sleep(4)
    x, y, z = c.near("jaymoskitchen:corpse", 14)[0]["pos"]
    c.op(f"tp @s {x} {c.centre[1] + 1} {z - 1.8} 0 40")
    time.sleep(2)
    opened = []

    def search(c):
        c.hold("key.sneak"); time.sleep(.6)
        for _ in range(5):
            b = c.near("jaymoskitchen:corpse", 6)
            if b:
                c.look_at(b[0]); time.sleep(.5)
            c.use(40)
            if shows(c, "CorpseLootScreen", 5):
                opened.append(True)
                break
        c.let_go("key.sneak")
        time.sleep(4)
    c.film("sneak and right-click on the body: a short bar, then its loot screen, with the body itself lying in the window in its iron chestplate, arrows in it, and a numbered arrow button in the corner",
           6, search)
    if not c.check("the loot screen opens", opened, c.state().get("aim")):
        return
    chest = c.until(lambda: slot(c, 1), 10)
    if not c.check("its chestplate is in the chest slot", chest and "iron_chestplate" in chest[2], c.screen().get("slots")):
        c.close()
        return
    left, top = chest[0] - 16, chest[1] - 44
    arrows = lambda: c.op("data get entity @e[type=jaymoskitchen:corpse,distance=..6,limit=1,sort=nearest] Arrows").split(":")[-1].strip()
    had = arrows()
    c.film("a click on the arrow button: an arrow comes out of the body and the number on the button drops by one", 5,
           lambda c: (time.sleep(1), click(left + 86, top + 79)))
    c.check("an arrow was pulled", had not in ("", "0") and arrows() != had, f"{had} then {arrows()}")
    bare = []

    def undress(c):
        time.sleep(1)
        click(*chest[:2])
        bare.append(c.until(lambda: not slot(c, 1), 5))
        point(left + 150, top - 20); time.sleep(2)
        click(*chest[:2])
    c.film("the chestplate is taken off the body (it is drawn without it) and put back on (it wears it again)", 7, undress)
    c.check("the chestplate comes off and goes back on", bare[0] and c.until(lambda: "iron_chestplate" in (slot(c, 1) or ("",) * 3)[2], 6), c.screen().get("slots"))
    c.close()


@scene("trash-tab", prs=[4401], needs="With something in hand, the very edge of the inventory's trash tab takes it, and the tab lights up")
@in_survival
def trash_tab(c):
    c.stage()
    c.op("gamemode survival @s")
    hand(c, "minecraft:rotten_flesh", 7)
    c.key("key.inventory")
    shows(c, "InventoryScreen")
    at = c.until(lambda: slot(c, 36), 10)
    if not c.check("the inventory is open with the junk in the first slot", at and "rotten_flesh" in at[2], c.screen().get("slots")):
        return
    # (two dots in from the tab's own corner, well off the 16 by 16 slot in its middle)
    rim = (at[0] - 16 - 23, at[1] - 150 + 10)

    def throw(c):
        time.sleep(1.5)
        click(*at[:2]); time.sleep(1.2)
        point(*rim); time.sleep(2)
        click(*rim); time.sleep(1.5)
    c.film("the inventory's left edge has a column of tabs of one size and shape, the trash on top. Held over the trash tab's edge the meat lights the tab up, and a click drops it in",
           7, throw)
    c.close(); time.sleep(2)
    bag, floor = [b for b in c.state().get("bag", []) if "rotten_flesh" in b], [e["name"] for e in c.near("minecraft:item", 10) if "otten" in e["name"]]
    c.check("the junk is gone: not in the bag, not on the floor", not bag and not floor, f"bag {bag}, floor {floor}")
    c.op("gamemode creative @s")


# ---- who you are
@scene("class-screen-and-tree", prs=[4579, 4197], needs="With no class, the class screen opens with nothing marked and no crash; one is picked, and its tree is a tab of the leveling window")
def class_screen(c):
    c.stage()
    c.op("kingdom class clear @s")
    c.op("gamemode survival @s")
    if not c.check("with no class the class screen opens by itself", shows(c, "ClassScreen"), showing()):
        c.op("gamemode creative @s")
        return
    time.sleep(1)
    button = lambda: [p for p in c.screen().get("parts", []) if (p.get("text") or "") == "Choose"]
    c.check("nothing is picked yet: Choose can't be pressed", button() and button()[0].get("off"), texts(c))

    def pick(c):
        time.sleep(2)
        click(250, 90)
        says(c, "Become"); time.sleep(3)
    c.film("the class screen: your figure on the left, a list of classes with nothing marked, what the class is on the right. Then the first, Thief, is pressed: its row is framed and the button says Become a Thief",
           6, pick)
    c.press("Become")
    got = c.until(lambda: "thief" in c.op(f'data get entity {ME}."jaymoskingdoms:class"'), 10)
    c.check("the player is a Thief, and the screen shuts", got and c.until(lambda: showing() == "none", 8), showing())
    time.sleep(1)
    c.key("key.inventory")
    shows(c, "InventoryScreen")
    says(c, "Leveling")
    c.press("Leveling")
    c.check("the inventory's side tab opens the leveling window", shows(c, "level.LevelScreen"), showing())
    for x in range(34, 520, 22):
        click(x, 47); time.sleep(.5)
        if "Change path" in texts(c):
            break
    c.check("the class has a tab there", says(c, "Change path", 3), texts(c))

    picked = []

    def look(c):
        perk = lambda: held_by("com.jaymoskingdoms.client.ClassTreeTab", "selected")
        for row in (84, 122):
            x = 50
            while x < 470:
                click(x, row); time.sleep(.1)
                now = perk()
                if now != "null" and now not in picked:
                    picked.append(now); time.sleep(.5)
                    x += 26                        # (past this box: a second press on it would learn it)
                else:
                    x += 13                        # (half a box: none is stepped over)
        point(600, 340); time.sleep(1.5)
    c.film("the leveling window on the class's tab: a tree of perks joined by lines, each box with its own picture and its name whole or sliding under it, none over another; your character on the right; as perks are pressed, their names and words stand under the character, inside the panel",
           7, look)
    # (three boxes in the Thief's first row and five in the second: two perks on one spot would leave fewer to press)
    c.check("every perk in the first two rows has a box of its own", len(picked) >= 8, picked)
    c.close()
    c.op("gamemode creative @s")


@scene("villager-hail-and-talk", prs=[2641, 4006, 3048, 4328],
       needs="Hail a villager from afar: a short list by the dot, a click says the lit line and never punches. Up close a right click opens the talk, its replies picked by number")
def villager(c):
    c.stage()
    x, y, z = c.centre
    if not c.check("there is a floor to stand on", "passed" in crew.op(f"execute in minecraft:overworld if block {x} {y} {z + 7} minecraft:smooth_stone")):
        return
    intro = "com.jaymoskingdoms.client.films.PlaceIntroClient"
    c.until(lambda: held_by(intro, "running") == "false", 30)      # (a place's entrance film takes the keys while it plays)
    c.op("item replace entity @s weapon.mainhand with minecraft:air")
    c.op("summon mca:female_villager ~ ~ ~7")
    who = c.until(lambda: c.near("villager", 16), 15)
    if not c.check("a villager is there", who):
        return
    c.op("attribute @e[type=mca:female_villager,distance=..16,limit=1] minecraft:movement_speed base set 0")
    hp, hails = who[0]["hp"], "com.jaymoskingdoms.client.HailsClient"
    seen = {}

    def hail(c):
        c.look_at(c.near("villager", 16)[0], 400); time.sleep(.5)
        c.key("key.jaymospowers.lock_on", 300)
        seen["list"] = c.until(lambda: "/" in held_by(hails, "shownList"), 10)
        before = held_by(hails, "saidAt")
        # (the list folds four seconds of the computer's own clock after it was last touched, which is one of the game's here:
        # a click on a folded list only opens it, so the next one says the line)
        for _ in range(4):
            time.sleep(.5)
            c.attack()
            seen["said"] = c.until(lambda: held_by(hails, "saidAt") not in (before, "0") and held_by(hails, "sent"), .6, .1)
            if seen["said"]:
                break
        time.sleep(4)
    c.film("middle mouse on a villager seven blocks off: a small column of things to say stands right of the dot, one lit. A left click says it: the player's own words show in its place, she answers in a bubble, and no fist swings",
           9, hail)
    c.check("the hail's list comes up", seen["list"], held_by(hails, "shownList"))
    c.check("a click says the lit line", seen["said"], seen["said"])
    c.check("the click did not hit her", c.near("villager", 16) and c.near("villager", 16)[0]["hp"] == hp, c.near("villager", 16))
    if held_by(hails, "hailedId") != "-1":         # (let go of her, or a right click is the hail's)
        c.key("key.jaymospowers.lock_on", 300); time.sleep(1)
    c.check("the hail lets her go", held_by(hails, "hailedId") == "-1", held_by(hails, "hailedId"))
    near = c.near("villager", 16)
    if not near:
        return
    x, y, z = near[0]["pos"]
    c.op(f"tp @s {x} {y} {z - 2.2} 0 0"); time.sleep(1.5)
    rows = lambda: held_by("com.jaymoskingdoms.client.TalkList", "pageOf")
    was = rows()

    def talk(c):
        for _ in range(3):
            c.look_at(c.near("villager", 8)[0]); time.sleep(.5)
            c.use()
            if c.until(lambda: showing() != "none", 6):
                break
        seen["screen"] = showing()
        # (a click finishes the line being spoken, the next goes on to the replies)
        seen["rows"] = c.until(lambda: (click(60, 60), time.sleep(1.2), rows() != was and rows())[2], 20, .1)
        time.sleep(3)
        c.key("1")
        seen["next"] = c.until(lambda: rows() != seen["rows"] or showing() != seen["screen"], 10)
        time.sleep(4)
    c.film("right click on her up close: the talk camera; her name and words low on the left; the numbered replies low on the right, readable over the world. 1 is pressed: the player says it, and she answers or a further list opens. Nothing is said twice",
           12, talk)
    if not c.check("a right click opens the talk", "InteractScreen" in seen["screen"], seen["screen"]):
        c.close()
        return
    c.check("numbered replies come up", seen["rows"], seen["rows"])
    c.check("the number key picks a reply", seen["rows"] and seen["next"], rows())
    for _ in range(8):
        if showing() == "none":
            break
        click(60, 60); time.sleep(1)
        c.key("0"); time.sleep(1.2)
    c.check("0 leaves the talk", showing() == "none", showing())
    c.close()


@scene("brass-fitting-menu", prs=[3342], needs="Use a brass implant: the fitting menu fits it in your body, refinishes it, and takes it out, and it shows on your face")
def fitting(c):
    c.stage()
    hand(c, "jaymospowers:brass_eyepiece")
    c.look(0, 0)
    body = lambda: c.op(f'data get entity {ME}."jaymospowers:implants"')

    def menu():
        c.use()
        return shows(c, "FittingScreen")
    if not c.check("using the eyepiece opens the fitting menu", menu(), showing()):
        return
    c.press("Eyes")
    c.check("the eyepiece is offered for the eyes", says(c, "Brass Eyepiece"), texts(c))
    c.film("the fitting menu: six slots on the left (eyes, two arms, legs, chest, spine), the eyepiece offered on the right, the strain bar along the foot. It is fitted: the slot shows it, Take it out and four finishes come up, the strain goes up",
           6, lambda c: (time.sleep(2), c.press("Brass Eyepiece"), says(c, "Take it out")))
    brass = body()
    c.check("it is in the body", "brass_eyepiece" in brass and says(c, "Take it out", 3), brass)
    c.press("Gilt")
    c.check("Gilt refinishes it", c.until(lambda: body() != brass, 8), body())
    c.close(); time.sleep(1)
    c.check("the camera stands in front of the player", c.view("front"))
    c.film("the player's face from the front: a gold lens over one eye", 4)
    c.view("first")
    if c.check("the menu opens again", menu(), showing()):
        c.press("Eyes"); says(c, "Take it out")
        c.press("Take it out")
        c.check("it comes out again", c.until(lambda: "brass_eyepiece" not in body(), 8), body())
    c.close()


@scene("wounds-screen", prs=[2751], needs="A broken arm shows on the wounds screen from the inventory, and a splint in hand is put on it from there")
def wounds(c):
    c.stage()
    most = lambda: float(c.state()["health"].split("/")[1])
    if most() < 20:
        # (a limb of half a heart is healed by the least mending, and its splint is off before it is seen)
        c.note(f"this character has {most()} health at most, for no reason this scene knows: raised to 20 or more while it plays")
        for base in (40, 60, 80):
            if most() < 20:
                c.op(f"attribute @s minecraft:max_health base set {base}"); time.sleep(1)
    # (a fed body mends this arm within a second of the splint going on, and a mended arm sheds its splint: no mending while it is looked at)
    c.op("gamerule natural_health_regeneration false")
    try:
        arm(c)
    finally:
        c.op("gamerule natural_health_regeneration true")
        c.close()
        c.op("attribute @s minecraft:max_health base set 20")
        c.op("wounds heal @s")
        c.op("gamemode creative @s")


def arm(c):
    c.op("wounds heal @s")
    c.op("gamemode survival @s")
    c.op("wounds break left_arm @s")
    hand(c, "jaymospowers:splint", 2)

    def body():
        c.key("key.inventory")
        shows(c, "InventoryScreen")
        says(c, "Your wounds")
        c.press("Your wounds")
        return shows(c, "BodyScreen")
    if not c.check("the little figure in the inventory opens your wounds", body(), showing()):
        return
    point(600, 340); time.sleep(1)                  # (the part under the pointer is lit white)
    can = [p["text"] for p in c.screen().get("parts", []) if "hearts" in (p.get("text") or "") and not p.get("off")]
    c.check("the splint can go on the left arm and nowhere else", len(can) == 1 and can[0].startswith("Left arm"), can)
    c.film("the wounds screen: a figure on the left, a row of hearts for each part on the right, and on the left arm's row a bone icon for the break", 4)

    def treat(c):
        time.sleep(.5)
        c.press("Left arm")
        c.treated = c.until(lambda: re.search(r"data: [1-9]", c.op(f'data get entity {ME}."jaymospowers:wounds_splinted"')), 20)
    c.film("the left arm's row is pressed: the screen shuts and a bar fills as the splint is tied on", 6, treat)
    c.check("the arm is splinted", c.treated)
    if body():
        point(600, 340); time.sleep(1)
        c.film("the wounds screen again: the left arm's row now has a splint icon too", 3)
        c.check("the splint is still on the arm", re.search(r"data: [1-9]", c.op(f'data get entity {ME}."jaymospowers:wounds_splinted"')))
        c.key("key.keyboard.escape")
        c.check("Escape goes back to the inventory", shows(c, "InventoryScreen", 8), showing())

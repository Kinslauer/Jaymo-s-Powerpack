#!/usr/bin/env python3
"""Checks the story data Kingdoms loads: tales (data/jaymoskingdoms/tales/*.json) and overheard scenes
(data/jaymoskingdoms/scenes/*.json), and, through story_scene_check.py, the story scenes and cutscenes
(data/jaymoskingdoms/story_scenes/*.json). The format is docs/StoryQuests-Plan.md, section 3 and 4.

Run from the repo root: python3 tools/tale_check.py [files...]. With no files it checks every tale and scene.
Exit code 1 if anything is wrong. tools/pr_checks.py runs it.
"""
import json
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import story_scene_check

ROOT = Path(__file__).resolve().parent.parent
DATA = ROOT / "kingdoms/src/main/resources/data/jaymoskingdoms"
# the recurring cast (Characters): data/jaymoskingdoms/characters/<id>.json
CHARACTERS = {f.stem for f in (DATA / "characters").glob("*.json")}

# ("written": begun by a written start, WrittenStarts.java, never offered by anyone)
# ("master": a Z Fighter master, or with "keeper": true the Keeper, asks a fighter for a private word: Tales.masters)
STARTS = {"giver", "rumour", "book", "letter", "companion", "found", "notice", "written", "master"}
# ("solmeri": a warrior from Solmere, in their uniform: CameDown, and Jaymo's Powers)
BODIES = {"villager", "fighter", "solmeri"}
# ("written": a mark in a written start's build, its "mark" or else its own key; only in a tale a written start begins)
PLACES = {"portal", "mine", "manor", "hut", "jungle_temple", "sand_temple", "wreck", "home", "town", "other_town", "tavern", "wild", "road", "ruin", "camp", "goblins", "near", "written", "monolith", "monolith_town", "deep_town", "burnt", "wall", "hay", "steading"}
# (BurntCity) the spots of the city the Solmeri left that a place "at": "burnt" can name as its "mark"
BURNT = {"street", "hooks", "long_table", "rack", "bracket", "horse", "camp", "box", "tower"}
# (DobsWall) and of the wall a place "at": "wall" can
WALL = {"wall", "top"}
# (HayYard) and of the yard a place "at": "hay" can
HAY = {"hay", "wall", "cart", "calf", "barn"}
# (Steading) and of the farmhouse and its well a place "at": "steading" can
STEADING = {"yard", "door", "inside", "hearth", "churn", "loft", "well", "lip", "mouth", "deep", "cover", "bucket", "rope"}
# ("zf:<key>": a Z Fighter's place that Jaymo's Powers keeps, ZFighterTales.place)
ZF_PLACES = {"shrine", "tower", "lookout"}
# (ZFighterTales in Jaymo's Powers) what a "zfighter" step can ask of it, and the conditions it answers ("zf:<key>")
ZF_OPS = {"saga", "pass", "wait", "palm", "fate", "lesson", "pillars", "chamber_door", "show_form", "pulse", "band", "home", "scar",
          "rival_trains", "rival_challenge", "rival_duel", "rival_tourney", "rival_camp",
          "cw_marks", "cw_ask", "cw_story", "cw_trial", "fm_trail", "fm_rebuild", "fm_elder", "fm_fire", "fm_night", "fm_walk", "tc_spot", "tc_follow", "tc_meet", "tc_bring", "tc_leave", "letter_sky", "letter", "dob_fight", "dob_end", "child_sky", "child_fly", "child_home", "child_end",
          "bell_asked", "bell_up", "bell_told", "bell_say", "bell_end"}
ZF_KEYS = re.compile(r"^(active|form|band|ward|done:(ashes|sky|crown)|saga:(ashes|sky|crown)|fate:(rival|hollow):(spared|killed|left|home)"
                     r"|why:(world|strength|curious)|rival:(saved|lost|dead)|chamber:\d+|moon_seen|letter:ended|letter:read|child:sky|step>=\d+)$")
# (LessonSteps.java) what a "lesson" step can wait for: the steps Powers' Lessons hears of on the server
LESSONS = {"fight.guard", "fight.block", "fight.parry", "fight.dodge", "hurt.bind", "down.rise", "talk.talk", "talk.greet", "talk.name",
           "live.drink", "live.eat", "live.heat", "ready.on", "ready.off", "ready.holster", "hail.wheel", "close.grab", "close.kick",
           "body.carry", "body.search", "cook.boil", "cook.cook", "fire.out"}
STEP_FIELDS = {
    "expedition": {"world", "item", "count"},
    "gather": {"at", "target", "count"},
    "talk": {"who", "say", "replies", "voices", "not_now", "speaks_up"},
    "name": {"who", "say", "suspects", "none", "not_now"},
    "vigil": {"at", "radius", "lines", "gap", "left", "apart", "unlit", "lamp"},
    "lesson": {"lesson", "count", "who", "wait", "at", "show", "praise"},
    "tail": {"who", "to", "near", "far", "seen", "lost"},
    "reap": {"at", "count", "crop"},
    "go": {"to", "radius"},
    "search": {"at", "clues", "need"},
    "foe": {"who", "slain", "spared", "taunt", "plea", "mercy", "thanks", "yield_at", "stay", "spared_returns", "weak_to", "bestiary_kind", "yields"},
    "bring": {"who", "item", "count", "say", "not_now"},
    "slay": {"target", "count"},
    "wait": {"days", "wake", "letter"},
    "await": {"who", "noted", "at"},
    "defend": {"at", "waves", "foes", "stars", "failed", "from"},
    "escort": {"who", "to", "failed", "with"},
    "pack": {"at", "foes", "count", "stars"},
    "build": {"at", "blocks", "count"},
    "blast": {"at"},
    "stash": {"at", "item", "count"},
    "lamps": {"at", "count", "failed"},
    "rescue": {"who", "at", "kin", "stars", "failed"},
    "capture": {"who", "at", "crime", "stars", "failed", "let_go"},
    "use": {"item", "near", "at", "radius", "ticks", "take", "beast"},
    "zfighter": {"op", "arg"},
    "cutscene": {"play", "at", "near", "cast", "after", "toward", "who", "ride_to", "ride_with"},
}
# (step kinds whose work is done by other code, which doesn't read the step's hour)
UNGATED = {"slay", "wait", "await", "defend", "pack", "build", "blast", "stash", "lamps", "rescue", "capture", "use", "lesson"}
# ("opens": gates of a written start's build that open once the step is done)
# ("nudge": what the one tending the tale says again to a player who's stood idle at the step, TaleTending)
# ("remember": kept on the player through every life once the step is done, for "lived:<key>", Tales.LIVED)
# ("show", "praise": a lesson's straw-man scene after misses, and its line for a first-try success, LessonSteps)
COMMON = {"do", "goal", "journal", "then", "give", "mark", "pay", "hidden", "within", "late", "until", "clock", "when", "candle", "opens", "effects", "aim",
          "scene", "scene_talk", "scene_near", "scene_done", "nudge", "remember", "journal_open", "old"}
# (Hails.java) what a "hail" move answers: a kind of hail, or one act
HAIL_KEYS = {"friendly", "funny", "mean", "calm", "greet", "wave", "compliment", "thank", "encourage", "joke", "tease", "antagonize", "mock",
             "rude_gesture", "defuse", "apologise", "stand_down"}
# (TaleScenes.java) a scene's moves, and the fields each takes besides "op", "delay" and "if"
SCENE_OPS = {
    "glimpse": {"at", "ticks"}, "notice": {"at", "ticks"}, "work": {"who", "every", "ticks"}, "film": {"from", "up", "side", "at", "ticks"}, "kneel": {"to", "ticks"}, "hush": {"ticks"},
    "say": {"who", "line", "color", "range"}, "tell": {"who", "line", "color"}, "look": {"who", "at"}, "walk": {"who", "to", "speed"},
    "come": {"who"}, "leave": {"who", "far"}, "hold": {"who", "item", "ticks"}, "swing": {"who"}, "crouch": {"who", "ticks"},
    "sit": {"who", "facing"}, "stand": {"who"}, "follow": {"who", "dist", "ticks"}, "unfollow": {"who"},
    "crowd": {"at", "range", "count", "watch"}, "sound": {"sound", "at", "volume", "pitch", "only"},
    "particles": {"kind", "at", "count"}, "rain": {"ticks"}, "block": {"at", "block"}, "fire": {"at", "count", "radius"}, "ring": {"at", "block", "radius", "ticks"}, "beasts": {"kind", "at", "count", "watch"}, "tree": set(), "wear": {"who", "item", "slot", "ticks"}, "page": {"title", "by", "lines"},
    "extra": {"as", "name", "at", "ticks", "female", "hooded", "male", "child"}, "effect": {"who", "effect", "ticks", "level"}, "item": {"item", "name", "at"},
    # (TaleBeats.java) moves that answer what you do
    "hail": {"who", "ticks", "again"} | HAIL_KEYS, "mark": {"mark"}, "visor": {"on", "name"},
    "search": {"at", "count", "ticks", "found", "name", "item", "most", "eased", "again", "clear", "found_line"},
    "lie_low": {"watcher", "who", "ticks", "near", "to", "caught", "mark", "listen", "spotted"},
    "pace": {"who", "at", "every", "ticks", "mark", "behind", "even", "ahead"}, "ahead": {"who", "at", "ticks", "while", "line"},
    "straggle": {"who", "ticks", "line", "back", "mark", "dist", "follow"}, "dim": {"days", "kind"},
    "rope": {"who", "ticks", "name", "mark", "slipped", "then", "ask", "held"}, "hum": {"ticks"},
    "dress": {"at", "range", "kind", "color", "other", "name"}, "trail": {"from", "to", "far", "ticks", "second"},
    "circle": {"who", "at", "radius", "lines"}, "mount": {"who", "kind", "back", "to", "ticks"}, "frame": {"at", "item", "name"}, "climb_down": {"who", "up"},
    "gold": {"who", "ticks"}, "wall": {"stage"}, "wall_top": {"who"},
    # (NightPlay.java) a watch played out round you
    "bring": {"as", "kind", "role", "count", "at", "ring", "far", "how", "every", "side", "name", "female", "holds", "head", "pace", "from", "stand"},
    "go": {"who", "to", "ring", "pace", "spot", "came", "every", "side"}, "stray": {"who", "to", "far", "pace"}, "lamp": {"secs"},
    "turn": {"who", "at"}, "sink": {"who", "back", "every", "here"}, "off": {"who", "pace", "every"},
    "fell": {"who", "at"}, "guards": {"who", "at", "near"}, "silence": {"ticks"}, "hours": set(), "relight": set(), "knock": {"at"}, "door": {"at", "shut"},
    "down": {"who", "secs", "lost"}, "up": {"who", "secs", "out"}, "heeds": {"who", "secs", "follows"}, "tug": set(), "slack": set(),
    "shake": {"who", "ticks"}, "change": {"who", "into", "at_once"}, "nerve": {"secs", "far"},
    # (Steading.java)
    "well": {"does"}, "tune": {"at", "slow"},
}
CHANGES = {"beast", "wolf", "self"}
# (TaleGrounds) what can be put up at a place out in the wild
BUILT = {"hollow", "fold", "cottage"}
WELL_DOES = {"open", "shut", "fill", "knock", "stones", "door", "dark"}
BRING_HOW = {"rise", "walk", "stand"}
# (at most this long, or the tracker cuts it)
AIM_LONGEST = 40
SCENE_PARTICLES = {"smoke", "ash", "crows", "embers", "tears", "sweat", "dust", "leaves", "hearts", "sparks", "bubbles", "splash"}
# (docs/StoryQuests-Plan.md, section 7) when a step can be done, how a try is made, how someone is dressed
WHENS = {"night", "day", "evening", "moon:full", "moon:new"}
TRIES = {"persuade", "threaten", "bribe", "dice"}
DRESS = {"fine", "plain", "ragged", "armoured", "bloodied"}
TONGUES = {"common", "northern", "southern", "wildwood", "blossom", "old"}
PATRONS = {"hearthkeeper", "anvil_father", "deep_mother", "green_huntsman", "lantern_warden", "crowned_sun", "ash_whisperer", "truth", "none"}
HERITAGES = {"heartlander", "stoneborn", "tideborn", "sylvan", "elven", "verdant", "emberborn", "frostborn", "nightborn", "warriorborn", "earthling",
             "stormborn", "dawnborn", "endborn", "dragonblood", "deepborn", "divine", "biobuilt", "rubberfolk", "solmeri", "goblin", "orc", "beastfolk", "hollow", "hornkin", "illager", "swarm"}
# The role is serialized for a later visit, including the chosen look.
CAST_LOOKS = {
    "hollow": {"zombie", "skeleton", "wraith", "reaper"},
    "orc": {"ashskin", "bloodtusk"},
    "goblin": {"boggart", "cavegrub", "kobold", "slimeborn"},
}
COMPARE = re.compile(r"^(reputation|hearts|coins|since:[a-z0-9_]+)(>=|<)(-?\d+)$")
REQUIRED = {
    "expedition": {"world", "item", "count"},
    "gather": {"at", "target", "count"},
    "talk": {"who", "say"}, "go": {"to"}, "search": {"at", "clues"}, "foe": {"who", "slain"},
    "bring": {"who", "item", "count"}, "slay": {"target", "count"}, "wait": {"days"}, "defend": {"at"},
    "escort": {"who", "to"}, "pack": {"at", "foes", "count"}, "build": {"at", "blocks", "count"}, "blast": {"at"},
    "stash": {"at", "item", "count"}, "lamps": {"at", "count"},
    "rescue": {"who", "at"}, "capture": {"who", "at"}, "await": {"who"},
    "name": {"who", "suspects"}, "vigil": {"at", "lines"}, "tail": {"who", "to", "seen", "lost"}, "reap": {"at", "count"},
    "use": {"item"},
    "lesson": {"lesson"},
    "zfighter": {"op"},
    "cutscene": {"play"},
}
# Whose kin a captive is, and what a criminal is wanted for (work.jaymoskingdoms.kin.* / crime.* in lang/parts/captures.json).
KIN = {"daughter", "son", "sister", "brother", "wife", "husband", "mother", "father", "apprentice", "neighbour"}
CRIMES = {"theft", "murder", "arson", "smuggling", "poaching", "desertion", "kidnapping", "forgery"}
ENDING_FIELDS = {"text", "reward", "marks", "failed", "town", "returns", "joins", "against", "later", "supper", "karma", "kills", "story", "effects"}
# (TaleWorld.java) what a step or an ending does to the places it's about, and the place each needs; (PlayerStory.Kind) the chapters an ending can write
EFFECTS = {"goblins_burned": "goblins", "goblins_left": "goblins", "towns_friends": "other_town", "towns_rivals": "other_town", "well_kept": "steading", "well_full": "steading"}
CHAPTERS = {"truth_told", "truth_kept"}
NEAR = {"goblins", "other_town"}
KARMA_FIELDS = {"light", "malice", "blood"}
REWARD_FIELDS = {"coins", "items", "relic", "book", "hearts", "reputation"}
RETURNS = {"thanks", "warning", "recruit", "revenge"}
# What a companion can truly believe in (Convictions.java); "self" is the companion whose own tale it is.
CONVICTIONS = {"mercy", "faith", "law", "courage", "honour", "gain", "vengeance", "self"}
BELIEFS = CONVICTIONS - {"self"}
PLACEHOLDER = re.compile(r"\{([^{}]+)\}")
ITEM = re.compile(r"^[a-z0-9_.-]+:[a-z0-9_./-]+$")
BANNED = ("—", "–")


def check_against(c, where, value, tale):
    if not isinstance(value, list) or not value or any(v not in CONVICTIONS for v in value):
        c.err(where, f"against is a list of {sorted(CONVICTIONS)}")
    elif "self" in value and tale.get("start", {}).get("by") != "companion":
        c.err(where, "'self' is only for a companion's own tale")


def check_returns(c, where, back, tale, who):
    """Who comes back, and how: { who, days, as, say, gift } (who may be left out where it's the foe spared)."""
    if not isinstance(back, dict):
        c.err(where, "returns is one object: { who, days, as, say, gift }")
        return
    who = back.get("who", who)
    check_role(c, where, who, tale)
    if back.get("as") not in RETURNS:
        c.err(where, f"as must be one of {sorted(RETURNS)}")
    check_days(c, where + ".days", back.get("days"))
    if "say" not in back:
        c.err(where, "needs 'say'")
    else:
        check_text(c, where + ".say", back["say"], tale)
    if tale.get("cast", {}).get(who, {}).get("body") != "fighter" and back.get("as") in ("revenge", "recruit"):
        c.err(where, "only a fighter comes back for revenge or to join")


class Check:
    def __init__(self, path):
        self.path = path
        self.errors = []

    def err(self, where, what):
        self.errors.append(f"{self.path.name}: {where}: {what}")


def is_switch(value):
    return isinstance(value, dict) and value and all(k.startswith("?") for k in value)


def branches(value):
    """Every value a field can take: itself, or each arm of a switch."""
    if is_switch(value):
        out = []
        for arm in value.values():
            out.extend(branches(arm))
        return out
    return [value]


def check_condition(c, where, cond, tale):
    if not isinstance(cond, str):
        c.err(where, f"condition must be a string, got {cond!r}")
        return
    if "&" in cond:
        for part in cond.split("&"):
            check_condition(c, where, part.strip(), tale)
        return
    body = cond[1:] if cond.startswith("!") else cond
    if body in ("powers", "heard") or body.startswith("mark:") or body.startswith("done:") or body.startswith("lived:"):
        return
    if body.startswith("fits:") or body.startswith("alive:") or body.startswith("knows:"):
        # one of the recurring cast (Characters): you never went against what they believe; they're alive; you've met them (in any tale)
        if body.split(":", 1)[1] not in CHARACTERS:
            c.err(where, f"'{body}': no character file data/jaymoskingdoms/characters/{body.split(':', 1)[1]}.json")
        return
    if body == "zfighter":
        return
    if body.startswith("zf:"):
        if not ZF_KEYS.match(body[3:]):
            c.err(where, f"'{body}': not a Z Fighter condition Jaymo's Powers answers (ZFighterTales.holds)")
        return
    if body.startswith("zf="):
        # (how the last "zfighter" step came out)
        return
    if body.startswith("cut="):
        # (how the last "cutscene" step came out: one of the results its scenes can give)
        given = set()
        for step in tale.get("steps", {}).values():
            if isinstance(step, dict) and step.get("do") == "cutscene":
                for play in branches(step.get("play", "")):
                    given |= story_scene_check.results(DATA / "story_scenes", play)
        if body[4:] not in given:
            c.err(where, f"'{body}': no cutscene of this tale comes out as '{body[4:]}' (they give {sorted(given)})")
        return
    if body.startswith("lamp:"):
        # (a watch's lantern burning down, NightPlay)
        if body[5:] not in ("lit", "dark", "out", "fed", "relit", "failed", "settled"):
            c.err(where, f"'{body}': lamp:<lit, dark, out, fed, relit, failed or settled>")
        return
    if body == "rope:held" or body.startswith(("stood:", "passed:")) or body in ("nerve:settled", "nerve:held", "nerve:broke"):
        # (a watch played out: the well rope in hand; one brought on, stood in front of, or got where they were going)
        return
    if body in ("night", "day", "evening", "human", "cursed", "companion", "moon:full", "moon:new", "moon:blood", "crouched") or COMPARE.match(body):
        return
    if body.startswith("near:"):
        if body[5:] not in NEAR:
            c.err(where, f"'{body}': near:<one of {sorted(NEAR)}>")
        return
    if body.startswith("has:"):
        if not ITEM.match(body[4:]):
            c.err(where, f"'{body}': has:<item id>")
        return
    if body.startswith("exists:"):
        if not ITEM.match(body[7:]):
            c.err(where, f"'{body}': exists:<item id>")
        return
    kind, _, value = body.partition(":")
    known = {"heritage": HERITAGES, "patron": PATRONS, "dress": DRESS, "reads": TONGUES, "companion": BELIEFS,
             "late": clocks(tale), "met": set(tale.get("cast", {})) | {"giver"}}
    if kind in known and "=" not in body:
        if value not in known[kind]:
            c.err(where, f"condition '{cond}': '{value}' is not one of {sorted(known[kind])}")
        return
    if body in ("lesson=done", "lesson=waited"):
        # (how the last lesson ended: done, or its wait ran out: LessonSteps)
        return
    if "=" in body:
        key, value = body.split("=", 1)
        rolls = tale.get("roll", {})
        if key not in rolls:
            c.err(where, f"condition '{cond}' uses roll '{key}', which the tale doesn't roll")
        elif value not in rolls[key]:
            c.err(where, f"condition '{cond}': '{value}' is not one of roll '{key}'")
        return
    c.err(where, f"unknown condition '{cond}'")


def clocks(tale):
    """Every clock a step of the tale starts ("clock": {name: days})."""
    out = set()
    for step in tale.get("steps", {}).values():
        if isinstance(step.get("clock"), dict):
            out |= set(step["clock"])
    return out


def check_written(c, where, spec, tale):
    """What a letter, a clue or a thing given may say of how it's read: tongue, mark, told."""
    if "tongue" in spec and spec["tongue"] not in TONGUES:
        c.err(where, f"tongue must be one of {sorted(TONGUES)}")
    if "told" in spec:
        check_text(c, where + ".told", spec["told"], tale)
        if "tongue" not in spec:
            c.err(where, "'told' is what a reader may spread: it needs a 'tongue'")


def check_switch_keys(c, where, value, tale):
    if is_switch(value):
        keys = list(value)
        if "?" not in keys:
            c.err(where, "switch has no catch-all '?' arm")
        for k in keys:
            if k != "?":
                check_condition(c, where, k[1:], tale)
        for arm in value.values():
            check_switch_keys(c, where, arm, tale)


def check_text(c, where, value, tale, extra=()):
    check_switch_keys(c, where, value, tale)
    for text in branches(value):
        texts = text if isinstance(text, list) else [text]
        for t in texts:
            if not isinstance(t, str) or not t.strip():
                c.err(where, f"text must be a non-empty string, got {t!r}")
                continue
            for bad in BANNED:
                if bad in t:
                    c.err(where, "no long dashes in text")
            for name in PLACEHOLDER.findall(t):
                if name in ("player", "giver", "town", "named") or name in extra:
                    continue
                if name.startswith("char:"):
                    # one of the recurring cast by name (Characters): char:<id>, then .born and/or .first
                    if name[5:].split(".")[0] not in CHARACTERS:
                        c.err(where, f"{{{name}}}: no character file for '{name[5:].split('.')[0]}'")
                    continue
                if name.endswith(".first") and (name[:-6] in tale.get("cast", {}) or name[:-6] == "giver"):
                    continue
                if name in ("shake", "/shake", "sway", "/sway"):
                    # talk marks: words that tremble or bob in the talk box (client TalkMarks)
                    continue
                if name.startswith("item:"):
                    if ":" not in name[5:]:
                        c.err(where, f"{{{name}}}: an item mark needs namespace:id")
                    continue
                if name in tale.get("cast", {}) or name in tale.get("roll", {}):
                    continue
                if name.startswith("coins:"):
                    if not name[6:].isdigit():
                        c.err(where, f"{{{name}}}: coins need a whole number")
                    continue
                if name.startswith("left:") or name.startswith("in:"):
                    if name.split(":", 1)[1] not in clocks(tale):
                        c.err(where, f"{{{name}}}: no step starts that clock")
                    continue
                if name.startswith("place:") or name.startswith("way:"):
                    if name.split(":", 1)[1] not in tale.get("places", {}):
                        c.err(where, f"{{{name}}}: no such place")
                    continue
                c.err(where, f"unknown placeholder {{{name}}}")


def check_role(c, where, who, tale):
    for w in branches(who):
        if w != "giver" and w not in tale.get("cast", {}):
            c.err(where, f"no such role '{w}'")


ECHO_ACTS = {"lead", "take", "strike", "meet", "watch", "dig", "bar", "douse", "write"}


def check_echo_clue(c, where, clue, tale):
    """A clue only a soul fire lantern shows (Echoes): who did what at the scene. It needs 'name', 'echo' and 'journal'."""
    if not {"name", "echo", "journal"} <= set(clue):
        c.err(where, "an echo clue needs 'name', 'echo' and 'journal'")
        return
    unknown = set(clue) - {"name", "echo", "journal", "if", "mark"}
    if unknown:
        c.err(where, f"unknown fields {sorted(unknown)}")
    check_text(c, where + ".name", clue["name"], tale)
    check_text(c, where + ".journal", clue["journal"], tale)
    if "if" in clue:
        check_condition(c, where, clue["if"], tale)
    echo = clue["echo"]
    if not isinstance(echo, dict):
        c.err(where + ".echo", "must be an object")
        return
    unknown = set(echo) - {"who", "act", "with", "count"}
    if unknown:
        c.err(where + ".echo", f"unknown fields {sorted(unknown)}")
    if echo.get("act") not in ECHO_ACTS:
        c.err(where + ".echo", f"'act' must be one of {sorted(ECHO_ACTS)}")
    who = echo.get("who")
    if not isinstance(who, list) or not who:
        c.err(where + ".echo", "'who' must be a list of roles")
    else:
        for w in who:
            check_role(c, where + ".echo", w, tale)
    if "with" in echo and (not isinstance(echo["with"], str) or ":" not in echo["with"]):
        c.err(where + ".echo", "'with' must be a creature's id")
    if "count" in echo and (not isinstance(echo["count"], int) or not 1 <= echo["count"] <= 6):
        c.err(where + ".echo", "'count' must be 1 to 6")


def check_place(c, where, key, tale):
    for k in branches(key):
        if k not in tale.get("places", {}):
            c.err(where, f"no such place '{k}'")


def check_then(c, where, then, tale, edges):
    check_switch_keys(c, where, then, tale)
    for t in branches(then):
        if not isinstance(t, str):
            c.err(where, f"'then' must be a step id or end:<ending>, got {t!r}")
        elif t.startswith("end:"):
            if t[4:] not in tale.get("endings", {}):
                c.err(where, f"no such ending '{t[4:]}'")
        elif t not in tale.get("steps", {}):
            c.err(where, f"no such step '{t}'")
        else:
            edges.append(t)


def check_item(c, where, item):
    if not isinstance(item, str) or not (ITEM.match(item) or item.startswith("#")):
        c.err(where, f"'{item}' is not an item id")


def check_days(c, where, days):
    if not (isinstance(days, list) and len(days) == 2 and all(isinstance(d, int) for d in days) and 0 < days[0] <= days[1]):
        c.err(where, f"days must be [least, most] whole days, got {days!r}")


LATER_LEAST, LATER_MOST = 10, 40


def check_long_after(c, where, cond, what):
    """A condition asked weeks after the tale, with no run: marks, done:, dress and the like only."""
    if "=" in cond.replace(">=", "") or "met:" in cond or "late:" in cond or "reputation" in cond or "hearts" in cond:
        c.err(where, f"'{what}' is asked with the tale long over: marks, done:, dress, not its rolls, clocks, who was met, standing or hearts")


def check_letter(c, where, letter, tale):
    if not isinstance(letter, dict) or "from" not in letter or "lines" not in letter:
        c.err(where, "a letter needs 'from' and 'lines'")
        return
    check_text(c, where + ".from", letter["from"], tale)
    if "to" in letter:
        # (who it's addressed to, written on the outside)
        check_text(c, where + ".to", letter["to"], tale)
    check_text(c, where + ".lines", letter["lines"], tale)
    for key in ("seal", "hand"):
        # (how it's sealed and whose hand it's in, seen before it's opened)
        if key in letter:
            check_text(c, where + "." + key, letter[key], tale)
    check_written(c, where, letter, tale)


def check_try(c, where, t, tale, edges):
    """A reply that may or may not sway its listener: { how, odds, coins, helps, hurts, fail, refuse }."""
    if not isinstance(t, dict) or t.get("how") not in TRIES:
        c.err(where, f"a try needs 'how': one of {sorted(TRIES)}")
        return
    unknown = set(t) - {"how", "odds", "coins", "helps", "hurts", "fail", "refuse"}
    if unknown:
        c.err(where, f"unknown fields {sorted(unknown)}")
    if not (isinstance(t.get("odds", 0), int) and -2 <= t.get("odds", 0) <= 2):
        c.err(where, "odds is -2 (very hard) to 2 (very easy)")
    if t["how"] in ("bribe", "dice") and not (isinstance(t.get("coins"), int) and t["coins"] > 0):
        c.err(where, "a bribe needs 'coins' (its price before the listener's greed), and a throw of the dice its stake")
    if t["how"] not in ("bribe", "dice") and "coins" in t:
        c.err(where, "only a bribe or a throw of the dice has 'coins'")
    for field in ("helps", "hurts"):
        for cond in t.get(field, []):
            check_condition(c, f"{where}.{field}", cond, tale)
    if "fail" in t:
        check_then(c, where + ".fail", t["fail"], tale, edges)
    if "refuse" in t:
        check_text(c, where + ".refuse", t["refuse"], tale)


def check_lie(c, where, lie, tale):
    """A lie told, and what it costs if it comes out: { name, days, unless, town, reputation, hearts }."""
    if not isinstance(lie, dict) or not re.match(r"^[a-z0-9_]+$", str(lie.get("name", ""))):
        c.err(where, "a lie needs a 'name' in lower_snake_case (it's marked lie:<name>, and caught:<name> if it comes out)")
        return
    unknown = set(lie) - {"name", "days", "unless", "town", "reputation", "hearts", "returns"}
    if unknown:
        c.err(where, f"unknown fields {sorted(unknown)}")
    check_days(c, where + ".days", lie.get("days"))
    if "unless" in lie:
        check_condition(c, where + ".unless", lie["unless"], tale)
        check_long_after(c, where + ".unless", lie["unless"], "unless")
    if "returns" in lie:
        # (they come on the day it's out: no days of their own)
        back = lie["returns"]
        if not isinstance(back, dict) or set(back) - {"who", "as", "say", "gift"} or not {"who", "as", "say"} <= set(back) or back.get("as") not in RETURNS:
            c.err(where + ".returns", f"returns is {{ who, as, say, gift }}, as one of {sorted(RETURNS)}")
        else:
            check_role(c, where + ".returns", back["who"], tale)
            check_text(c, where + ".returns.say", back["say"], tale)
    if "town" not in lie:
        c.err(where, "needs 'town' (what's said when it comes out)")
    else:
        check_text(c, where + ".town", lie["town"], tale)


def check_effects(c, where, effects, tale):
    """What it does to the places it's about (TaleWorld): each needs the tale to have that kind of place."""
    if not isinstance(effects, list) or not effects:
        c.err(where, f"effects is a list of {sorted(EFFECTS)}")
        return
    kinds = {p.get("at") for p in tale.get("places", {}).values()}
    for what in effects:
        if what not in EFFECTS:
            c.err(where, f"'{what}' is not one of {sorted(EFFECTS)}")
        elif EFFECTS[what] not in kinds:
            c.err(where, f"'{what}' needs a place that is \"at\": \"{EFFECTS[what]}\"")


def check_later(c, where, later, tale):
    """What an ending brings weeks on: { days, if, letter, town, scene, settles, mark }."""
    if not isinstance(later, dict):
        c.err(where, "later is a list of { days, ... }")
        return
    unknown = set(later) - {"days", "if", "still", "letter", "town", "scene", "settles", "as", "mark", "grave", "leaves"}
    if unknown:
        c.err(where, f"unknown fields {sorted(unknown)}")
    check_days(c, where + ".days", later.get("days"))
    days = later.get("days")
    if isinstance(days, list) and len(days) == 2 and not (LATER_LEAST <= days[0] and days[1] <= LATER_MOST):
        c.err(where + ".days", f"what an ending leaves comes {LATER_LEAST} to {LATER_MOST} days on (sooner is a 'returns')")
    if not set(later) & {"letter", "town", "scene", "settles", "mark", "grave", "leaves"}:
        c.err(where, "brings nothing: add a letter, town, scene, settles, grave, leaves or mark")
    if "grave" in later:
        grave = later["grave"]
        if not (isinstance(grave, list) and 1 <= len(grave) <= 4 and all(isinstance(g, str) and g.strip() for g in grave)):
            c.err(where + ".grave", "a grave's board is one to four lines")
        else:
            check_text(c, where + ".grave", grave, tale)
            for g in grave:
                if "{" not in g and len(g) > 15:
                    c.err(where + ".grave", f"a board's line is at most 15 letters: '{g}'")
    if "leaves" in later:
        if later["leaves"] != "giver":
            c.err(where + ".leaves", "only 'giver' (the townsperson who asked) moves away")
        elif tale.get("start", {}).get("by") != "giver":
            c.err(where + ".leaves", "a tale with no asker has nobody to move away")
    if "as" in later and (later["as"] != "guard" or "settles" not in later):
        c.err(where + ".as", "'as': 'guard' goes with 'settles' (they settle as one of the town's guards)")
    if "if" in later:
        check_condition(c, where, later["if"], tale)
    if "still" in later:
        # (asked on its day, with the tale long over: nothing of the run is left to ask)
        check_condition(c, where, later["still"], tale)
        check_long_after(c, where, later["still"], "still")
    if "letter" in later:
        check_letter(c, where + ".letter", later["letter"], tale)
    if "town" in later:
        check_text(c, where + ".town", later["town"], tale)
    if "settles" in later:
        check_role(c, where + ".settles", later["settles"], tale)
        body = tale.get("cast", {}).get(later["settles"], {}).get("body", "villager")
        if body != "villager" and not (body == "fighter" and later.get("as") == "guard"):
            c.err(where, "only a villager settles in a town (or a fighter, 'as': 'guard')")
    scene = later.get("scene", [])
    if "scene" in later and not (isinstance(scene, list) and 2 <= len(scene) <= 6):
        c.err(where + ".scene", "two to six lines")
    for i, line in enumerate(scene if isinstance(scene, list) else []):
        if not (isinstance(line, list) and len(line) == 2 and line[0] in ("a", "b") and isinstance(line[1], str) and line[1].strip()):
            c.err(f"{where}.scene[{i}]", "each line is [\"a\" or \"b\", \"words\"]")
        else:
            check_text(c, f"{where}.scene[{i}]", line[1], tale)
            if len(line[1]) > 140:
                c.err(f"{where}.scene[{i}]", "a line is at most 140 characters (it's a speech bubble)")


SIGN_KINDS = {"gallows", "pyre", "bunting"}


def check_signs(c, tale):
    """What goes up beside a place while a clock runs (TaleClocks): {"signs": {clock: {"kind", "at"}}}."""
    signs = tale.get("signs")
    if signs is None:
        return
    if not isinstance(signs, dict):
        c.err("signs", "signs is {clock name: {kind, at}}")
        return
    for name, sign in signs.items():
        where = f"signs.{name}"
        if name not in clocks(tale):
            c.err(where, f"no step starts a clock '{name}'")
        if not isinstance(sign, dict):
            c.err(where, "a sign is {kind, at}")
            continue
        unknown = set(sign) - {"kind", "at"}
        if unknown:
            c.err(where, f"unknown fields {sorted(unknown)}")
        if sign.get("kind", "gallows") not in SIGN_KINDS:
            c.err(where, f"kind must be one of {sorted(SIGN_KINDS)}")
        if sign.get("at") not in tale.get("places", {}):
            c.err(where, f"at '{sign.get('at')}' is not one of the tale's places")


def check_target(c, where, key, tale):
    roles = set(tale.get("cast", {})) | {"player", "giver", "stranger", "companion", "light", "home"}
    if key not in roles and key not in tale.get("places", {}) and not key.startswith("+"):
        c.err(where, f"'{key}' is no role, place, player, giver, stranger or companion")


def check_aim(c, where, value, tale):
    check_text(c, where, value, tale)
    for words in branches(value):
        if isinstance(words, str) and len(words) > AIM_LONGEST:
            c.err(where, f"an aim is one short line: at most {AIM_LONGEST} characters, not {len(words)}")


def check_played(c, where, lines, tale):
    """Whoever a line of a watch moves was brought on by one before it."""
    on = set()
    for i, line in enumerate(lines):
        for m in line.get("play", []) if isinstance(line, dict) else []:
            if not isinstance(m, dict):
                continue
            for f in ("who", "at", "to", "watch", "facing"):
                name = m.get(f, "")
                if isinstance(name, str) and name.startswith("+") and re.sub(r"\d+$", "", name[1:]) not in on:
                    c.err(f"{where}[{i}]", f"'{name}' was never brought on")
            if m.get("op") in ("bring", "extra"):
                on.add(m.get("as", m.get("role", "extra")))
        name = line.get("who", "") if isinstance(line, dict) else ""
        if isinstance(name, str) and name.startswith("+") and name[1:] not in on:
            c.err(f"{where}[{i}]", f"'{name}' was never brought on")


def check_scene_moves(c, where, moves, tale, edges=None):
    if isinstance(moves, dict):
        moves = [moves]
    if not isinstance(moves, list):
        c.err(where, "a scene is a list of moves")
        return
    for i, m in enumerate(moves):
        w = f"{where}[{i}]"
        if not isinstance(m, dict) or m.get("op") not in SCENE_OPS:
            c.err(w, f"op must be one of {sorted(SCENE_OPS)}")
            continue
        unknown = set(m) - {"op", "delay", "if"} - SCENE_OPS[m["op"]]
        if unknown:
            c.err(w, f"unknown fields {sorted(unknown)} for '{m['op']}'")
        for f in ("at", "who", "from", "to", "watch", "facing", "watcher"):
            if f in m:
                check_target(c, f"{w}.{f}", m[f], tale)
        if m["op"] == "hail":
            for k in HAIL_KEYS & set(m):
                check_scene_moves(c, f"{w}.{k}", m[k], tale, edges)
        for f in ("found", "caught", "slipped") + (("then",) if m["op"] == "rope" else ()):
            if f in m:
                if edges is None:
                    c.err(w, f"'{f}' can't lead anywhere from here")
                else:
                    check_then(c, f"{w}.{f}", m[f], tale, edges)
        for f in ("eased", "again", "clear", "found_line", "listen", "spotted", "behind", "even", "ahead", "ask", "lines"):
            if f in m and m["op"] not in ("page", "hail"):
                for line in (m[f] if isinstance(m[f], list) else [m[f]]):
                    check_text(c, f"{w}.{f}", line, tale)
        if m["op"] == "dim" and m.get("kind", "stride") not in ("stride", "blow", "dig"):
            c.err(w, "kind is one of stride, blow, dig")
        if "line" in m:
            check_text(c, f"{w}.line", m["line"], tale)
        if m["op"] == "bring":
            if m.get("how", "walk") not in BRING_HOW:
                c.err(w, f"how is one of {sorted(BRING_HOW)}")
            if "role" in m:
                check_role(c, w, m["role"], tale)
            if "as" not in m and "role" not in m:
                c.err(w, "one brought on needs 'as' (what later moves call them)")
            if "kind" in m and not ITEM.match(m["kind"]):
                c.err(w, f"'{m['kind']}' is not an entity id")
        if m["op"] == "change" and m.get("into", "beast") not in CHANGES:
            c.err(w, f"into must be one of {sorted(CHANGES)}")
        if m["op"] == "well" and m.get("does") not in WELL_DOES:
            c.err(w, f"does must be one of {sorted(WELL_DOES)}")
        if m["op"] == "bring" and "stand" in m:
            for f in ("from", "stand"):
                if f in m:
                    check_place(c, f"{w}.{f}", m[f], tale)
        if m["op"] == "particles" and m.get("kind", "smoke") not in SCENE_PARTICLES:
            c.err(w, f"kind must be one of {sorted(SCENE_PARTICLES)}")
        if "if" in m:
            check_condition(c, w, m["if"], tale)


def check_tale(path):
    c = Check(path)
    try:
        tale = json.loads(path.read_text(encoding="utf-8"))
    except (ValueError, OSError) as e:
        c.err("file", f"not valid JSON: {e}")
        return c.errors
    for key in ("title", "start", "first", "steps", "endings"):
        if key not in tale:
            c.err("tale", f"missing '{key}'")
    if c.errors:
        return c.errors
    unknown = set(tale) - {"title", "arc", "start", "roll", "cast", "places", "first", "steps", "endings", "signs", "overheard", "worry", "tending", "aim", "guided"}
    if unknown:
        c.err("tale", f"unknown fields {sorted(unknown)}")
    check_signs(c, tale)
    # ("guided": its steps are marked on the map and in the world whether they've been found or not, QuestMarks)
    if "guided" in tale and not isinstance(tale["guided"], bool):
        c.err("guided", "guided is true or false")
    if "tending" in tale:
        # (TaleTending: one of the cast keeps an eye on the player until a step)
        tending = tale["tending"]
        if not isinstance(tending, dict) or set(tending) - {"who", "far", "idle", "until"}:
            c.err("tending", "tending is {who, far, idle, until}")
        elif tending.get("who") not in tale.get("cast", {}):
            c.err("tending", f"'{tending.get('who')}' isn't one of the tale's cast")
        elif "until" in tending and tending["until"] not in tale.get("steps", {}):
            c.err("tending", f"until '{tending['until']}' isn't one of the steps")
    if tale.get("worry", "count") not in ("count", "bed", "road", "pace"):
        c.err("worry", "worry is one of count, bed, road, pace")
    if "overheard" in tale:
        lines = tale["overheard"] if isinstance(tale["overheard"], list) else [tale["overheard"]]
        for i, line in enumerate(lines[:2]):
            check_text(c, f"overheard[{i}]", line, tale)
    if not re.match(r"^[a-z0-9_]+$", path.stem):
        c.err("file", "file name must be lower_snake_case")
    check_text(c, "title", tale["title"], tale)
    if "aim" in tale:
        check_aim(c, "aim", tale["aim"], tale)

    for key, values in tale.get("roll", {}).items():
        if not (isinstance(values, list) and len(values) >= 2 and all(isinstance(v, str) for v in values)):
            c.err(f"roll.{key}", "a roll needs a list of two or more values")

    start = tale["start"]
    by = start.get("by")
    if "repeatable" in start and (by != "notice" or not isinstance(start["repeatable"], bool)):
        c.err("start", "repeatable is a boolean for board notices only")
    if by not in STARTS:
        c.err("start", f"'by' must be one of {sorted(STARTS)}")
    for cond in start.get("needs", []) + start.get("bars", []):
        check_condition(c, "start", cond, tale)
    if by == "rumour":
        if "rumour" not in start:
            c.err("start", "a rumour start needs 'rumour' (what the teller says)")
        else:
            check_text(c, "start.rumour", start["rumour"], tale)
    if by == "notice":
        notice = start.get("notice")
        if not isinstance(notice, dict) or not {"title", "lines", "hand"} <= set(notice):
            c.err("start", "a notice start needs notice.title, notice.lines and notice.hand (whose hand it's in)")
        else:
            check_text(c, "start.notice.lines", notice["lines"], tale, extra=())
            for line in (notice["lines"] if isinstance(notice["lines"], list) else []) + [notice["title"], notice["hand"]]:
                if not isinstance(line, str) or "{" in line:
                    c.err("start.notice", "a notice is on the board before anyone has the tale: plain words, no placeholders")
    if by == "book":
        book = start.get("book")
        if not isinstance(book, dict) or not {"title", "pages", "found"} <= set(book):
            c.err("start", "a book start needs book.title, book.pages and book.found")
        else:
            check_text(c, "start.book.pages", book["pages"], tale)
            if len(book["title"]) > 32:
                c.err("start.book.title", "a book's title is at most 32 characters")
            for page in book["pages"]:
                if len(page) > 900:
                    c.err("start.book.pages", "a page is at most 900 characters")
            for found in book["found"]:
                if found != "ruin" and not found.startswith("mob:"):
                    c.err("start.book.found", f"'{found}' must be 'ruin' or 'mob:<entity id or #tag>'")
    if by == "letter":
        letter = start.get("letter")
        if not isinstance(letter, dict) or "days" not in letter:
            c.err("start", "a letter start needs letter.from, letter.lines and letter.days")
        else:
            check_letter(c, "start.letter", letter, tale)
            check_days(c, "start.letter.days", letter["days"])
        if not start.get("needs"):
            c.err("start", "a letter start needs 'needs' (what must have happened first)")
    carried = start.get("carried")
    if carried is not None:
        # (a written start's note from whoever carried you in: Tales.carried)
        if by != "written":
            c.err("start.carried", "only a written start leaves a note from whoever carried you in")
        if not isinstance(carried, dict) or not carried.get("from") or not isinstance(carried.get("lines"), list) or not carried["lines"]:
            c.err("start.carried", "needs 'from' and 'lines' (and may name 'seal' and 'hand')")
        else:
            for k in ("from", "seal", "hand"):
                if k in carried and (not isinstance(carried[k], str) or "{" in carried[k]):
                    c.err(f"start.carried.{k}", "plain words, no placeholders")
            for line in carried["lines"]:
                if not isinstance(line, str) or "{" in line:
                    c.err("start.carried.lines", "plain words, no placeholders")

    for role, who in tale.get("cast", {}).items():
        where = f"cast.{role}"
        if role == "giver":
            c.err(where, "'giver' is always the asker; don't define it")
        if "character" in who:
            # one of the recurring cast: their name is the world's (Characters), never written here
            if who["character"] not in CHARACTERS:
                c.err(where, f"no character file for '{who['character']}'")
            if "name" in who:
                c.err(where, "a character's name is rolled once per world: leave 'name' out")
            if who.get("as", "") not in ("", "born"):
                c.err(where, "'as' is 'born' (the name they were given) or left out")
        elif "name" not in who and "same_as" not in who and ":" not in who.get("body", "villager"):
            # (a creature needs no name; one met again goes by the name they had: "same_as")
            c.err(where, "missing 'name'")
        body = who.get("body", "villager")
        if body not in BODIES and not ITEM.match(body):
            c.err(where, f"body '{body}' must be villager, fighter or an entity id")
        if "at" in who:
            # (a switch: where they stand can turn on how the tale has gone)
            for key in (who["at"].values() if isinstance(who["at"], dict) else [who["at"]]):
                check_place(c, where, key, tale)
        if "if" in who:
            check_condition(c, where, who["if"], tale)
        if isinstance(who.get("lying"), str):
            check_condition(c, where, who["lying"], tale)
        if "hours" in who:
            # (night or day, or any other condition: when they are about)
            check_condition(c, where + ".hours", who["hours"], tale)
        unknown = set(who) - {"name", "body", "job", "female", "child", "at", "if", "late", "hours", "lying", "health", "damage", "armor", "hand", "head", "chest", "men", "men_body",
                              "character", "as", "heritage", "variant", "wroth", "same_as", "cut", "gone", "exact"}
        if "gone" in who:
            check_condition(c, where + ".gone", who["gone"], tale)
        if "same_as" in who and who["same_as"] not in tale.get("cast", {}):
            c.err(where, f"'same_as': no role '{who['same_as']}' in the cast to take the name of")
        if "cut" in who and who["cut"] not in ("head", "body", "left_arm", "right_arm", "left_leg", "right_leg", "left_foot", "right_foot"):
            c.err(where, f"'cut': '{who['cut']}' is no part of a person (Powers' BodyPart, lower case)")
        if "heritage" in who and (who["heritage"] not in HERITAGES or who.get("body", "villager") not in ("villager", "fighter")):
            c.err(where, "expected a known heritage on a villager or fighter")
        if "variant" in who and who["variant"] not in CAST_LOOKS.get(who.get("heritage"), ()):
            c.err(where, "variant does not belong to this quest heritage (omit for the base look)")
        if "wroth" in who and (not isinstance(who["wroth"], bool) or "heritage" not in who):
            c.err(where, "wroth requires a boolean and a heritage")
        if unknown:
            c.err(where, f"unknown fields {sorted(unknown)}")
        for slot in ("hand", "head", "chest"):
            if slot in who:
                check_item(c, where + "." + slot, who[slot])

    for key, place in tale.get("places", {}).items():
        where = f"places.{key}"
        at = place.get("at")
        if isinstance(at, str) and at.startswith("zf:"):
            if at[3:] not in ZF_PLACES:
                c.err(where, f"'at': a Z Fighter place is one of {sorted('zf:' + p for p in ZF_PLACES)}")
        elif at not in PLACES:
            c.err(where, f"'at' must be one of {sorted(PLACES)}")
        if "name" not in place:
            c.err(where, "missing 'name'")
        if "from" in place and place["from"] != "home" and place["from"] not in tale.get("places", {}):
            c.err(where, f"'from': no such place '{place['from']}'")
        if place.get("at") == "written" and tale.get("start", {}).get("by") != "written":
            c.err(where, "'at': 'written' is only for a tale a written start begins (start.by 'written')")
        if place.get("at") == "burnt" and place.get("mark") not in BURNT:
            c.err(where, f"'mark' must be one of {sorted(BURNT)}")
        if place.get("at") == "wall" and place.get("mark") not in WALL:
            c.err(where, f"'mark' must be one of {sorted(WALL)}")
        if place.get("at") == "hay" and place.get("mark") not in HAY:
            c.err(where, f"'mark' must be one of {sorted(HAY)}")
        if place.get("at") == "steading" and place.get("mark") not in STEADING:
            c.err(where, f"'mark' must be one of {sorted(STEADING)}")
        if place.get("at") in ("wild", "road", "near") and "dist" not in place:
            c.err(where, "needs 'dist': [least, most]")
        if "built" in place and (place["built"] not in BUILT or place.get("at") not in ("wild", "near", "road")):
            c.err(where, f"'built' is one of {sorted(BUILT)}, for a place that is wild, near or road")
        if "kind" in place:
            if place.get("at") != "deep_town":
                c.err(where, "'kind' is only for a deep_town place")
            elif place["kind"] not in ("deepslate", "dripstone", "lush"):
                c.err(where, "'kind' must be deepslate, dripstone or lush")
        if "dist" in place:
            d = place["dist"]
            if not (isinstance(d, list) and len(d) == 2 and 0 < d[0] <= d[1] <= 1500):
                c.err(where, f"dist must be [least, most] within 1500 blocks, got {d!r}")

    steps = tale["steps"]
    graph = {}
    has_wait = False
    for sid, step in steps.items():
        where = f"steps.{sid}"
        do = step.get("do")
        edges = []
        graph[sid] = edges
        if do not in STEP_FIELDS:
            c.err(where, f"'do' must be one of {sorted(STEP_FIELDS)}")
            continue
        if "when" in step and do in UNGATED:
            c.err(where, f"a '{do}' step doesn't wait for its hour: put the 'when' on a 'go' before it")
        if "effects" in step:
            check_effects(c, where + ".effects", step["effects"], tale)
        unknown = set(step) - COMMON - STEP_FIELDS[do]
        if unknown:
            c.err(where, f"unknown fields {sorted(unknown)} for '{do}'")
        if "aim" in step:
            check_aim(c, f"{where}.aim", step["aim"], tale)
        for field in ("scene", "scene_talk", "scene_done"):
            if field in step:
                check_scene_moves(c, f"{where}.{field}", step[field], tale, edges)
        if "scene_near" in step:
            near = step["scene_near"]
            if not isinstance(near, dict) or "do" not in near or set(near) - {"at", "range", "do"}:
                c.err(f"{where}.scene_near", "scene_near is { at, range, do: [moves] }")
            else:
                check_target(c, f"{where}.scene_near.at", near.get("at", "player"), tale)
                check_scene_moves(c, f"{where}.scene_near.do", near["do"], tale, edges)
        if "candle" in step and step["candle"] is not True and step["candle"] != "white":
            c.err(where, "'candle' must be true (a black one) or \"white\"")
        missing = REQUIRED[do] - set(step)
        if missing:
            c.err(where, f"missing {sorted(missing)}")
            continue
        for field in ("goal", "journal", "until", "not_now", "nudge"):
            if field in step:
                check_text(c, f"{where}.{field}", step[field], tale)
        if "when" in step and step["when"] not in WHENS:
            c.err(where, f"when must be one of {sorted(WHENS)}")
        if "clock" in step:
            if not isinstance(step["clock"], dict) or not step["clock"]:
                c.err(where, "clock is { name: days }")
            else:
                for name, days in step["clock"].items():
                    if not (isinstance(days, int) and days >= 0):
                        check_days(c, f"{where}.clock.{name}", days)
        if ("within" in step) != ("late" in step):
            c.err(where, "'within' (the days it has) and 'late' (where it goes when they run out) go together")
        if "within" in step:
            within = step["within"]
            if isinstance(within, str):
                if within not in clocks(tale):
                    c.err(where, f"within: no step starts the clock '{within}'")
            elif not (isinstance(within, int) and within >= 0):
                check_days(c, where + ".within", within)
            check_then(c, where + ".late", step["late"], tale, edges)
        for give in step.get("give", []):
            check_written(c, where + ".give", give, tale)
        if do not in ("talk", "foe", "name") and "then" not in step:
            c.err(where, "missing 'then'")
        if "then" in step:
            check_then(c, where, step["then"], tale, edges)
        if "failed" in step:
            check_then(c, where + ".failed", step["failed"], tale, edges)
        if "let_go" in step:
            check_then(c, where + ".let_go", step["let_go"], tale, edges)
        if "goal" not in step and do not in ("talk", "wait", "name") and not step.get("hidden"):
            c.err(where, "missing 'goal' (the tracker line)")
        for give in step.get("give", []):
            check_item(c, where + ".give", give.get("item"))
        if do == "talk":
            check_role(c, where, step["who"], tale)
            check_text(c, where + ".say", step["say"], tale)
            replies = step.get("replies", [])
            if not replies and "then" not in step:
                c.err(where, "a talk with no replies needs 'then'")
            if len(replies) > 5:
                c.err(where, "at most five replies")
            open_reply = False
            for i, r in enumerate(replies):
                rw = f"{where}.replies[{i}]"
                if "say" not in r or "then" not in r:
                    c.err(rw, "a reply needs 'say' and 'then'")
                    continue
                unknown = set(r) - {"say", "i_say", "they_say", "then", "if", "needs_item", "needs_coins", "mark", "journal", "against", "returns", "try", "for", "irks", "lie", "scene"}
                if unknown:
                    c.err(rw, f"unknown fields {sorted(unknown)}")
                check_text(c, rw + ".say", r["say"], tale, extra=("price",) if r.get("try", {}).get("how") in ("bribe", "dice") else ())
                # (Andy 2026-12-09: the player always says something different from the button) what you say for it
                if "they_say" in r:
                    check_text(c, rw + ".they_say", r["they_say"], tale)
                if "i_say" in r:
                    check_text(c, rw + ".i_say", r["i_say"], tale, extra=("price",) if r.get("try", {}).get("how") in ("bribe", "dice") else ())
                    if r["i_say"] == r["say"]:
                        c.err(rw, "i_say must differ from say")
                if "try" in r:
                    check_try(c, rw + ".try", r["try"], tale, edges)
                for field in ("for", "irks"):
                    if field in r and (not isinstance(r[field], list) or not r[field] or any(v not in BELIEFS for v in r[field])):
                        c.err(rw, f"{field} is a list of {sorted(BELIEFS)}")
                if "lie" in r:
                    check_lie(c, rw + ".lie", r["lie"], tale)
                    if isinstance(r["lie"], dict) and r["lie"].get("hearts"):
                        for w in branches(step["who"]):
                            if w != "giver":
                                c.err(rw + ".lie", f"'{w}' is gone by the time the lie is out: hearts are lost only with a townsperson (the asker)")
                if "journal" in r:
                    check_text(c, rw + ".journal", r["journal"], tale)
                check_then(c, rw, r["then"], tale, edges)
                if "scene" in r:
                    check_scene_moves(c, rw + ".scene", r["scene"], tale, edges)
                if "against" in r:
                    check_against(c, rw + ".against", r["against"], tale)
                if "returns" in r:
                    check_returns(c, rw + ".returns", r["returns"], tale, None)
                if "if" in r:
                    check_condition(c, rw, r["if"], tale)
                if "needs_item" in r:
                    check_item(c, rw, r["needs_item"].get("item"))
                if "needs_coins" in r and not (isinstance(r["needs_coins"], int) and r["needs_coins"] > 0):
                    c.err(rw, "needs_coins must be a whole number of coins")
                if "if" not in r and "needs_item" not in r and "needs_coins" not in r and "try" not in r:
                    open_reply = True
            if replies and not open_reply:
                c.err(where, "at least one reply must always be open (no 'if', 'needs_item', 'needs_coins' or 'try')")
            for belief, line in step.get("voices", {}).items():
                if belief not in BELIEFS:
                    c.err(where + ".voices", f"'{belief}' is not one of {sorted(BELIEFS)}")
                check_text(c, f"{where}.voices.{belief}", line, tale)
        elif do == "name":
            check_role(c, where, step["who"], tale)
            if "say" in step:
                check_text(c, where + ".say", step["say"], tale)
            suspects = step["suspects"]
            if not isinstance(suspects, list) or not 2 <= len(suspects) <= 4:
                c.err(where, "two to four suspects")
                suspects = []
            for i, sus in enumerate(suspects):
                sw = f"{where}.suspects[{i}]"
                if not {"who", "say", "then"} <= set(sus):
                    c.err(sw, "a suspect needs 'who', 'say' and 'then'")
                    continue
                unknown = set(sus) - {"who", "say", "i_say", "then", "if", "proof", "need", "doubted", "mark", "journal"}
                if unknown:
                    c.err(sw, f"unknown fields {sorted(unknown)}")
                check_role(c, sw, sus["who"], tale)
                if sus["who"] != "giver" and "at" not in tale.get("cast", {}).get(sus["who"], {}):
                    c.err(sw, f"cast.{sus['who']} needs 'at': nobody can name someone they can't have met")
                check_text(c, sw + ".say", sus["say"], tale)
                if "i_say" in sus:
                    check_text(c, sw + ".i_say", sus["i_say"], tale)
                if "journal" in sus:
                    check_text(c, sw + ".journal", sus["journal"], tale)
                check_then(c, sw, sus["then"], tale, edges)
                if "doubted" in sus:
                    check_then(c, sw + ".doubted", sus["doubted"], tale, edges)
                    if not sus.get("proof"):
                        c.err(sw, "'doubted' needs 'proof' (what must hold for them to be believed)")
                for proof in sus.get("proof", []):
                    check_condition(c, sw + ".proof", proof, tale)
                if "if" in sus:
                    check_condition(c, sw, sus["if"], tale)
            none = step.get("none", {})
            if "say" in none:
                check_text(c, where + ".none.say", none["say"], tale)
            if "i_say" in none:
                check_text(c, where + ".none.i_say", none["i_say"], tale)
            if "then" in none:
                check_then(c, where + ".none", none["then"], tale, edges)
        elif do == "vigil":
            check_place(c, where, step["at"], tale)
            check_switch_keys(c, where + ".lines", step["lines"], tale)
            for lines in branches(step["lines"]):
                if not isinstance(lines, list) or not lines:
                    c.err(where, "a watch needs a list of lines")
                    continue
                check_played(c, where + ".lines", lines, tale)
                for i, line in enumerate(lines):
                    lw = f"{where}.lines[{i}]"
                    unknown = set(line) - {"who", "say", "sound", "if", "mark", "until", "wait", "play", "gap", "dawn", "lost", "after"}
                    if unknown:
                        c.err(lw, f"unknown fields {sorted(unknown)}")
                    if not {"say", "sound", "play"} & set(line):
                        c.err(lw, "a line needs 'say', 'sound' or 'play'")
                    if "play" in line:
                        check_scene_moves(c, lw + ".play", line["play"], tale, edges)
                    if "say" in line:
                        check_text(c, lw + ".say", line["say"], tale)
                    if "who" in line and not line["who"].startswith("+"):
                        check_role(c, lw, line["who"], tale)
                    if "sound" in line and not ITEM.match(line["sound"]):
                        c.err(lw, f"'{line['sound']}' is not a sound id")
                    if "if" in line:
                        check_condition(c, lw, line["if"], tale)
                    if "until" in line:
                        check_condition(c, lw, line["until"], tale)
                    if "lost" in line:
                        check_then(c, lw + ".lost", line["lost"], tale, edges)
            if "lamp" in step:
                check_place(c, where + ".lamp", step["lamp"], tale)
            if "unlit" in step:
                check_text(c, where + ".unlit", step["unlit"], tale)
            if "left" in step:
                check_then(c, where + ".left", step["left"], tale, edges)
        elif do == "lesson":
            if step["lesson"] not in LESSONS:
                c.err(where, f"'{step['lesson']}' is no lesson the server hears of: {sorted(LESSONS)}")
            if "show" in step:
                show = step["show"]
                if not isinstance(show, dict) or "play" not in show or set(show) - {"play", "at", "toward", "cast", "near"}:
                    c.err(where, "'show' is a straw-man scene: {play, at, toward, cast, near}")
                elif story_scene_check.roles(DATA / "story_scenes", show["play"]) is None:
                    c.err(where, f"'show': no scene story_scenes/{show['play']}.json")
                else:
                    for t in ([show["at"]] if "at" in show else []) + (show.get("toward") if isinstance(show.get("toward"), list) else [show["toward"]] if "toward" in show else []):
                        check_place(c, where, t, tale)
                    for r in show.get("cast", {}).values():
                        check_role(c, where, r, tale)
            if "praise" in step:
                for line in (step["praise"] if isinstance(step["praise"], list) else [step["praise"]]):
                    check_text(c, where + ".praise", line, tale)
            if "who" in step:
                check_role(c, where, step["who"], tale)
            if "at" in step:
                check_place(c, where, step["at"], tale)
        elif do == "use":
            check_item(c, where, step["item"])
            if "at" in step:
                check_place(c, where, step["at"], tale)
            if "near" in step and step["near"] != "fire":
                c.err(where, "near is \"fire\" (a naked flame within a few blocks)")
            if "beast" in step and not ITEM.match(step["beast"]):
                c.err(where, f"'{step['beast']}' is not an entity id")
            if "beast" not in step and "near" not in step and "at" not in step:
                c.err(where, "a use is held at a fire ('near') or a place ('at'), or given to a 'beast'")
        elif do == "reap":
            check_place(c, where, step["at"], tale)
            if not (isinstance(step["count"], int) and 1 <= step["count"] <= 60):
                c.err(where, "count is how many ripe plants to cut (1 to 60; the field holds about 80)")
            if "crop" in step and not ITEM.match(step["crop"]):
                c.err(where, f"'{step['crop']}' is not a block id")
        elif do == "tail":
            check_role(c, where, step["who"], tale)
            check_place(c, where, step["to"], tale)
            if step["who"] == "giver":
                c.err(where, "only one of the tale's cast can be followed")
            for field in ("seen", "lost"):
                check_then(c, f"{where}.{field}", step[field], tale, edges)
        elif do == "go":
            check_place(c, where, step["to"], tale)
        elif do == "search":
            check_place(c, where, step["at"], tale)
            clues = step["clues"]
            if not isinstance(clues, list) or not clues:
                c.err(where, "needs a list of clues")
            always = 0
            for i, clue in enumerate(clues):
                cw = f"{where}.clues[{i}]"
                if "echo" in clue:
                    check_echo_clue(c, cw, clue, tale)
                    continue
                if not {"name", "item", "lore"} <= set(clue):
                    c.err(cw, "a clue needs 'name', 'item' and 'lore'")
                    continue
                check_item(c, cw, clue["item"])
                check_text(c, cw + ".name", clue["name"], tale)
                check_text(c, cw + ".lore", clue["lore"], tale)
                if "journal" in clue:
                    check_text(c, cw + ".journal", clue["journal"], tale)
                unknown = set(clue) - {"name", "item", "lore", "journal", "if", "count", "mark", "tongue", "told", "spot", "pages", "keep"}
                if "spot" in clue:
                    check_place(c, cw + ".spot", clue["spot"], tale)
                if "pages" in clue:
                    check_text(c, cw + ".pages", clue["pages"], tale)
                if unknown:
                    c.err(cw, f"unknown fields {sorted(unknown)}")
                check_written(c, cw, clue, tale)
                if "if" in clue:
                    check_condition(c, cw, clue["if"], tale)
                else:
                    always += 1
            if isinstance(step.get("need"), int) and step["need"] > max(always, 1) and not tale.get("roll"):
                c.err(where, "'need' is more than the clues that are always there")
        elif do == "foe":
            check_role(c, where, step["who"], tale)
            if "stay" in step and (not isinstance(step["stay"], bool) or "spared" not in step or "spared_returns" in step):
                c.err(where, "stay needs a spare path without a separate return visit")
            if "spared_returns" in step:
                check_returns(c, where + ".spared_returns", step["spared_returns"], tale, step["who"] if isinstance(step["who"], str) else None)
            for w in branches(step["who"]):
                body = tale.get("cast", {}).get(w, {}).get("body", "villager")
                if body == "villager":
                    c.err(where, f"'{w}' is a villager; a foe must be a fighter or a creature")
                if "spared" in step and body != "fighter" and not (step.get("yields") is True and ":" in body):
                    c.err(where, f"only a fighter can be spared; '{w}' is {body}")
                if "at" not in tale.get("cast", {}).get(w, {}):
                    c.err(where, f"cast.{w} needs 'at' (where they wait)")
            check_then(c, where + ".slain", step["slain"], tale, edges)
            if "spared" in step:
                check_then(c, where + ".spared", step["spared"], tale, edges)
                if "plea" not in step:
                    c.err(where, "a foe who can be spared needs a 'plea'")
            for field in ("taunt", "plea", "mercy", "thanks"):
                if field in step:
                    check_text(c, f"{where}.{field}", step[field], tale)
            for i, weak in enumerate(step.get("weak_to", [])):
                ww = f"{where}.weak_to[{i}]"
                unknown = set(weak) - {"know", "item", "share", "journal", "bestiary", "water"}
                if unknown:
                    c.err(ww, f"unknown fields {sorted(unknown)}")
                if "know" not in weak and "item" not in weak and "water" not in weak:
                    c.err(ww, "needs 'know' (what was learned), 'item' (what's carried) or 'water' (fought by running water)")
                if "water" in weak and weak["water"] is not True:
                    c.err(ww, "'water' is true or left out")
                if "know" in weak:
                    check_condition(c, ww, weak["know"], tale)
                if "item" in weak:
                    check_item(c, ww, weak["item"])
                if not 0.3 <= weak.get("share", 0.7) < 1:
                    c.err(ww, "share is what's left of the foe: 0.3 to under 1")
                if "journal" not in weak:
                    c.err(ww, "needs 'journal' (the journal says why it was easier)")
                for field in ("journal", "bestiary"):
                    if field in weak:
                        check_text(c, f"{ww}.{field}", weak[field], tale)
            if "bestiary_kind" in step and not (isinstance(step["bestiary_kind"], str) and step["bestiary_kind"].strip()):
                c.err(where, "'bestiary_kind' is the bestiary page's name")
        elif do == "zfighter":
            # (Jaymo's Powers plays it: Tales.zfighter, ZFighterTales; how it came out is "zf" after)
            if step["op"] == "bell_say":
                # (he keeps the bell a night first)
                has_wait = True
            if step["op"] not in ZF_OPS:
                c.err(where, f"op must be one of {sorted(ZF_OPS)}")
            if "arg" in step and not isinstance(step["arg"], str):
                c.err(where, "arg is a string")
            elif isinstance(step.get("arg"), str) and step["arg"].startswith("{pos:"):
                # (a place of the tale's handed over as "x y z": Tales.zfighter)
                if not step["arg"].endswith("}") or step["arg"][5:-1] not in tale.get("places", {}):
                    c.err(where, f"'{step['arg']}': {{pos:<place>}} names one of this tale's places")
        elif do == "cutscene":
            # (TaleCutscenes: an acted scene of data/jaymoskingdoms/story_scenes, with the tale's people in it)
            if "at" in step:
                check_place(c, where, step["at"], tale)
            if "toward" in step:
                if "at" not in step:
                    c.err(where, "'toward' turns the stage from 'at' toward another place: it needs 'at'")
                for t in (step["toward"] if isinstance(step["toward"], list) else [step["toward"]]):
                    check_place(c, where, t, tale)
            if "ride_to" in step:
                check_place(c, where, step["ride_to"], tale)
            if "ride_with" in step:
                check_role(c, where, step["ride_with"], tale)
            if "after" in step and not (isinstance(step["after"], int) and step["after"] >= 0):
                c.err(where, "'after' is whole seconds from when the step opens")
            cast = step.get("cast", {})
            if not isinstance(cast, dict):
                c.err(where, "'cast' is { the scene's role: one of the tale's }")
                cast = {}
            for play in branches(step["play"]):
                roles = story_scene_check.roles(DATA / "story_scenes", play)
                if roles is None:
                    c.err(where, f"no scene story_scenes/{play}.json")
                    continue
                for role in cast:
                    if role not in roles:
                        c.err(where, f"scene '{play}' has no role '{role}'")
            for role, who in cast.items():
                for w in branches(who):
                    check_role(c, f"{where}.cast.{role}", w, tale)
        elif do == "await":
            # (code carries it on: KeepingCells sets a mark and calls Tales.advance)
            check_role(c, where, step["who"], tale)
        elif do == "bring":
            check_role(c, where, step["who"], tale)
            check_item(c, where, step["item"])
        elif do in ("expedition", "gather"):
            if do == "expedition":
                check_item(c, where, step["item"])
                if step["world"] not in ("the_nether", "the_end"):
                    c.err(where, "expected the_nether or the_end")
            else:
                check_place(c, where, step["at"], tale)
                check_item(c, where, step["target"])
            if not isinstance(step["count"], int) or step["count"] < 1:
                c.err(where, "expected a positive count")
        elif do == "wait":
            has_wait = True
            check_days(c, where + ".days", step["days"])
            wake = step.get("wake", "giver")
            if wake not in ("giver", "letter", "none"):
                c.err(where, "'wake' must be giver, letter or none")
            if wake == "letter":
                if "letter" not in step:
                    c.err(where, "wake by letter needs 'letter'")
                else:
                    check_letter(c, where + ".letter", step["letter"], tale)
        elif do == "escort":
            check_role(c, where, step["who"], tale)
            check_place(c, where, step["to"], tale)
            for role in step.get("with", []) if isinstance(step.get("with", []), list) else [step["with"]]:
                check_role(c, where + ".with", role, tale)
        elif do in ("rescue", "capture"):
            # (set out by the job at its camp: bound, or armed; they're the tale's own once a captive is brought home)
            check_role(c, where, step["who"], tale)
            check_place(c, where, step["at"], tale)
            for w in branches(step["who"]):
                role = tale.get("cast", {}).get(w, {})
                body = role.get("body", "villager")
                if do == "rescue" and body != "villager":
                    c.err(where, f"'{w}' is {body}; a captive is a villager")
                if do == "capture" and body != "fighter":
                    c.err(where, f"'{w}' is {body}; a criminal taken alive is a fighter")
                if "at" in role and not role.get("late"):
                    c.err(where, f"cast.{w} would be set out at its 'at' before the job: make it 'late'")
            if "kin" in step and step["kin"] not in KIN:
                c.err(where, f"kin must be one of {sorted(KIN)}")
            if "crime" in step and step["crime"] not in CRIMES:
                c.err(where, f"crime must be one of {sorted(CRIMES)}")
        elif do in ("defend", "pack", "build", "blast", "stash", "lamps"):
            check_place(c, where, step["at"], tale)
            if do == "stash":
                check_item(c, where, step["item"])
            if do == "build":
                check_item(c, where, step["blocks"])
        for role in branches(step.get("who", [])) if do in ("talk", "bring", "escort", "name") else []:
            if role != "giver" and "at" not in tale.get("cast", {}).get(role, {}):
                c.err(where, f"cast.{role} needs 'at' (where they wait)")

    if tale["first"] not in steps:
        c.err("first", f"no such step '{tale['first']}'")
    else:
        seen = set()
        stack = [tale["first"]]
        while stack:
            s = stack.pop()
            if s in seen:
                continue
            seen.add(s)
            stack.extend(graph.get(s, []))
        for sid in steps:
            if sid not in seen and not steps[sid].get("old"):  # ("old": kept for those already at it)
                c.err(f"steps.{sid}", "can never be reached")
        first = steps[tale["first"]]
        if by in ("giver", "companion", "notice") and first.get("do") != "talk":
            c.err("first", "a tale an asker gives must open with a talk with 'giver'")
        if by in ("giver", "companion", "notice") and first.get("do") == "talk" and first.get("who") != "giver":
            c.err("first", "the opening talk must be with 'giver'")
        if by == "rumour" and not (first.get("do") == "go" and first.get("hidden")):
            c.err("first", "a rumour's tale must open with a hidden 'go'")
    # (a written start's tale is the start's own steps, an adventure map's chain: it needn't take days or end two ways)
    written = tale.get("start", {}).get("by") == "written"
    if not written and not has_wait and not any("within" in step or "clock" in step for step in steps.values()):
        c.err("tale", "a tale should take days: add at least one 'wait', or a day it must be done by")

    used = set()

    def ends(then):
        for t in branches(then) if then is not None else []:
            if isinstance(t, str) and t.startswith("end:"):
                used.add(t[4:])

    for sid, step in steps.items():
        for field in ("then", "slain", "spared", "failed", "let_go", "late", "left", "seen", "lost"):
            ends(step.get(field))
        for r in step.get("replies", []):
            ends(r.get("then"))
            ends(r.get("try", {}).get("fail") if isinstance(r.get("try"), dict) else None)
        for line in step.get("lines", []) if isinstance(step.get("lines"), list) else []:
            ends(line.get("lost") if isinstance(line, dict) else None)
        for sus in step.get("suspects", []) if isinstance(step.get("suspects"), list) else []:
            ends(sus.get("then"))
            ends(sus.get("doubted"))
        ends(step.get("none", {}).get("then") if isinstance(step.get("none"), dict) else None)
        # (a scene's moves can end it too: soldiers who find him, a patrol that sees you, a rope let go)
        def moves_end(moves):
            for mv in moves if isinstance(moves, list) else [moves] if isinstance(moves, dict) else []:
                if not isinstance(mv, dict):
                    continue
                for field in ("found", "caught", "slipped") + (("then",) if mv.get("op") == "rope" else ()):
                    ends(mv.get(field))
                for k in HAIL_KEYS:
                    if mv.get("op") == "hail" and k in mv:
                        moves_end(mv[k])
        for field in ("scene", "scene_talk", "scene_done"):
            moves_end(step.get(field))
        moves_end(step.get("scene_near", {}).get("do") if isinstance(step.get("scene_near"), dict) else None)
        for r in step.get("replies", []):
            moves_end(r.get("scene"))
        for lines in branches(step.get("lines", [])):
            for line in lines if isinstance(lines, list) else []:
                moves_end(line.get("play") if isinstance(line, dict) else None)
    for eid, ending in tale["endings"].items():
        where = f"endings.{eid}"
        if eid not in used:
            c.err(where, "no step ends here")
        unknown = set(ending) - ENDING_FIELDS
        if unknown:
            c.err(where, f"unknown fields {sorted(unknown)}")
        if "text" not in ending:
            c.err(where, "missing 'text'")
        else:
            check_text(c, where + ".text", ending["text"], tale)
        unknown = set(ending.get("reward", {})) - REWARD_FIELDS
        if unknown:
            c.err(where, f"unknown reward fields {sorted(unknown)}")
        for spec in ending.get("reward", {}).get("items", []):
            check_item(c, where + ".reward", spec.split("*")[0])
        if "town" in ending:
            check_text(c, where + ".town", ending["town"], tale)
        if ending.get("returns"):
            check_returns(c, where + ".returns", ending["returns"], tale, None)
        if "against" in ending:
            check_against(c, where + ".against", ending["against"], tale)
        if "joins" in ending:
            # (a switch with an empty arm: nobody joins that way)
            for w in branches(ending["joins"]):
                if w != "":
                    check_role(c, where + ".joins", w, tale)
            if is_switch(ending["joins"]):
                for k in ending["joins"]:
                    if k[1:]:
                        check_condition(c, where + ".joins", k[1:], tale)
        if "kills" in ending:
            # (one of the recurring cast dies of this ending, Characters#kill)
            for w in branches(ending["kills"]):
                for role in (w if isinstance(w, list) else [w]):
                    if role not in tale.get("cast", {}) or "character" not in tale["cast"][role]:
                        c.err(where + ".kills", f"'{role}' is not one of the recurring cast in this tale")
        if "effects" in ending:
            check_effects(c, where + ".effects", ending["effects"], tale)
        if "story" in ending and ending["story"] not in CHAPTERS:
            c.err(where + ".story", f"story is one of {sorted(CHAPTERS)}")
        if "karma" in ending:
            # (what the ending weighs on the hidden meter, Tales#end through Karma)
            karma = ending["karma"]
            if not isinstance(karma, dict) or not karma or set(karma) - KARMA_FIELDS:
                c.err(where + ".karma", f"karma is {{ light, malice, blood }}, any of them")
            else:
                for k, n in karma.items():
                    if not isinstance(n, (int, float)) or isinstance(n, bool) or not 0 < n <= 20:
                        c.err(where + ".karma." + k, "a number above 0, at most 20")
        for i, later in enumerate(ending.get("later", [])):
            check_later(c, f"{where}.later[{i}]", later, tale)
    if not written and len(tale["endings"]) < 2:
        c.err("endings", "a tale needs more than one way to end")
    return c.errors


def check_scene(path):
    c = Check(path)
    try:
        scene = json.loads(path.read_text(encoding="utf-8"))
    except (ValueError, OSError) as e:
        c.err("file", f"not valid JSON: {e}")
        return c.errors
    unknown = set(scene) - {"jobs", "when", "lines"}
    if unknown:
        c.err("scene", f"unknown fields {sorted(unknown)}")
    jobs = scene.get("jobs", ["*", "*"])
    if not (isinstance(jobs, list) and len(jobs) == 2):
        c.err("jobs", "must be the two speakers' trades")
    if scene.get("when", "any") not in ("day", "night", "rain", "any"):
        c.err("when", "must be day, night, rain or any")
    lines = scene.get("lines")
    if not (isinstance(lines, list) and 2 <= len(lines) <= 6):
        c.err("lines", "two to six lines")
        return c.errors
    for i, line in enumerate(lines):
        if not (isinstance(line, list) and len(line) == 2 and line[0] in ("a", "b") and isinstance(line[1], str) and line[1].strip()):
            c.err(f"lines[{i}]", "each line is [\"a\" or \"b\", \"words\"]")
        elif len(line[1]) > 140:
            c.err(f"lines[{i}]", "a line is at most 140 characters (it's a speech bubble)")
        elif any(bad in line[1] for bad in BANNED):
            c.err(f"lines[{i}]", "no long dashes in text")
    return c.errors


def main(argv):
    files = [Path(a) for a in argv] if argv else sorted((DATA / "tales").glob("*.json")) + sorted((DATA / "scenes").glob("*.json")) + sorted((DATA / "story_scenes").glob("*.json"))
    errors = []
    for f in files:
        errors.extend(story_scene_check.check(f) if f.parent.name == "story_scenes" else check_scene(f) if f.parent.name == "scenes" else check_tale(f))
    for e in errors:
        print(e)
    print(f"tale_check: {len(files)} files, {len(errors)} problems")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

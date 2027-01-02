#!/usr/bin/env python3
"""Writes what each ability on the skill bar needs (BarAbilities in Kingdoms, BarKeys in Powers): its Spell Engine spell
(data/jaymoskingdoms/spell/key_<id>.json), its icon (textures/spell/key_<id>.png) and its name and words
(lang/parts/bar_abilities.json).

A spell, a ritual, a cantrip, a heritage move or a spirit's move already has a name and words elsewhere in the lang files, and
a spell already has art (its skill-bar icon or its scroll): those are copied, so run this again after changing them. The rest
are in the tables here. Icons that aren't copied are a small mark on the same dark tile the whole keys have, its edge in the
colour of where the ability comes from.

Run from the repo root: python3 tools/gen_bar_abilities.py   (needs Pillow for the icons)
"""
import glob
import json
import re
import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
JAVA = ROOT / "kingdoms/src/main/java/com/jaymoskingdoms"
RES = ROOT / "kingdoms/src/main/resources"
SPELL = RES / "data/jaymoskingdoms/spell"
TEXTURE = RES / "assets/jaymoskingdoms/textures"
PARTS = RES / "assets/jaymoskingdoms/lang/parts"
LANG = PARTS / "bar_abilities.json"

CLASS, HERITAGE, POWER, SOUL, WILD, SUN, ROT, SPIRIT, OTHER, MAGIC = (
    (108, 184, 232), (179, 140, 226), (232, 190, 90), (96, 170, 160), (112, 176, 84), (240, 160, 60), (150, 140, 132),
    (110, 214, 232), (190, 190, 200), (214, 130, 210))
GROUND, INK = (28, 24, 32), (250, 240, 214)

# ---- the marks, ten by ten ---------------------------------------------------------------------------------------------------
MARKS = {k: v.split("/") for k, v in {
    "flame": "....#...../....##..../...###..../..####.#../..#.####../.##.#####./.##..####./.##...###./..##..##../...####...",
    "drop": "....#...../....#...../...###..../...###..../..#####.../.##.###.../.#.####.../.######.../..#####.../...###....",
    "bolt": "......##../.....##.../....##..../...##...../..######../.....##.../....##..../...##...../..##....../..#.......",
    "skull": "..######../.########./.########./.#..##..#./.#..##..#./.########./..######../..#.##.#../..#.##.#../..........",
    "sword": "........##/.......###/......###./.....###../....###.../.#.###..../.####...../..###...../.##.##..../##........",
    "shield": ".########./.##....##./.#.#..#.#./.#..##..#./.#..##..#./.#.#..#.#./.##....##./..##..##../...####.../....##....",
    "hand": "...#.#..../.#.#.#.#../.#.#.#.#../.#.#.#.#../.#######../.#######.#/.########./..#######./..#####.../...####...",
    "eye": "........../...####.../.##....##./#...##...#/#..####..#/#..####..#/#...##...#/.##....##./...####.../..........",
    "paw": "...#..#.../..##..##../..##..##../##......##/##.####.##/..######../.########./.########./..##..##../..........",
    "leaf": "........##/.....####./...#####../..####.##./.####.###./.###.####./.##.####../.#.####.../.###....../##........",
    "vine": "..##....../.#..#...../....#.##../...#..##../..#...#.../..#..#..../.##..#..../.##...#.../......#.../.....#....",
    "sun": "....##..../.#..##..#./..######../..######../##########/##########/..######../..######../.#..##..#./....##....",
    "star": "....##..../....##..../....##..../.########./..######../...####.../..######../..##..##../.##....##./..........",
    "ring": "...####.../.##....##./.#......#./#...##...#/#..#..#..#/#..#..#..#/#...##...#/.#......#./.##....##./...####...",
    "up": "....##..../...####.../..######../.##.##.##./....##..../....##..../..######../...####.../....##..../..........",
    "down": "........../....##..../...####.../..######../....##..../....##..../.##.##.##./..######../...####.../....##....",
    "grow": "##......##/#...##...#/...####.../..######../....##..../....##..../..######../...####.../#...##...#/##......##",
    "shrink": "#........#/.#......#./..#.##.#../...#..#.../..#.##.#../..#.##.#../...#..#.../..#.##.#../.#......#./#........#",
    "spiral": "...#####../..#.....#./.#..###..#/.#.#...#.#/.#.#.#.#.#/.#.#..##.#/.#..#....#/..#..####./...#....../....####..",
    "orb": "...####.../..######../.##..####./.#..#####./.#.######./.########./.########./.########./..######../...####...",
    "wave": "........../..###...../.#...#..../.#....#.../..#....##./#.......##/##.###...#/.##...##.#/..#....###/..........",
    "claw": ".#..#..#../.#..#..#../.##.##.##./..#..#..#./..#..#..#./..##.##.##/...#..#..#/...#..#..#/....#..#../..........",
    "boot": ".####...../.####...../.####...../.###....../.####...../.#####..../.########./.#########/.........#/##########",
    "axe": "..##.#..../.#####..../######..../##.####.../.#..###.../.....##.../.....##.../......##../......##../.......##.",
    "hammer": ".######.../.######.../.######.../...##...../...##...../...##...../...##...../...##...../...##...../..........",
    "book": "........../####..####/#...##...#/#.#.##.#.#/#...##...#/#.#.##.#.#/#...##...#/####..####/....##..../..........",
    "heart": "........../.##....##./####..####/##########/##########/.########./..######../...####.../....##..../..........",
    "chain": ".###....../#...#...../#...#...../.###.###../...#...#../..#...#.../..###.###./.....#...#/.....#...#/......###.",
    "scythe": ".#######../#######.#./.......##./......#.#./.....#..../....#...../...#....../..#......./.#......../#.........",
    "ghost": "...####.../..######../.##.##.##./.##.##.##./.########./.########./.########./.########./.#.##.##.#/.#..#..#..",
    "wing": "........##/......####/....#####./..######../.######.#./#####.#.../####.#..../##.#....../#........./..........",
    "bow": "..####..../.....##.../......##../.......##./########.#/.......##./......##../.....##.../..####..../..........",
    "banner": ".#......../.#######../.######.../.#####..../.######.../.#######../.#......../.#......../.#......../###.......",
    "horse": "...##.#.../..######../.###.###../########../####.###../.....####./....#####./....#####./...######./..######..",
    "tree": "...####.../..######../.########./.########./..######../....##..../...###..../....##..../....##..../..######..",
    "snow": "....##..../.#..##..#./..#.##.#../...####.../##########/##########/...####.../..#.##.#../.#..##..#./....##....",
    "target": "...####.../..#.##.#../.#..##..#./#........#/##..##..##/##..##..##/#........#/.#..##..#./..#.##.#../...####...",
    "web": "#...##...#/.#..##..#./..######../..#.##.#../##########/##########/..#.##.#../..######../.#..##..#./#...##...#",
    "clock": "...####.../.##.##.##./.#..##..#./#...##...#/#...##...#/#...####.#/#........#/.#......#./.##....##./...####...",
    "wind": ".....###../....#...#./........#./########../........../#########./.........#/......#..#/.......##./####......",
    "portal": "...####.../..#....#../.#.####.#./.#.#..#.#./.#.#..#.#./.#.#..#.#./.#.#..#.#./.#.####.#./..#....#../...####...",
    "gear": "....##..../.#.####.#./..######../.###..###./##......##/##......##/.###..###./..######../.#.####.#./....##....",
    "helmet": "...####.../..######../.########./.########./.#......#./.###..###./.###..###./.###..###./..##..##../..........",
    "fist": "........../..#.#.#.../.########./.########./.#######../.########./.########./..#######./...#####../...#####..",
    "mask": "........../##......##/##########/#..####..#/#..####..#/##########/.###..###./..######../...####.../..........",
    "kite": "....##..../...####.../..##.###../.##..####./##...#####/.##..####./..##.###../...####.../....##..../.....##...",
    "talk": ".########./##########/##.#..#.##/##########/##########/.########./...##...../..##....../..#......./..........",
    "coin": "...####.../..#....#../.#..##..#./.#.#.#..#./.#..##..#./.#..#.#.#./.#..##..#./..#....#../...####.../..........",
    "rock": "........../...###..../..#####.../.###.####./.##.######/####.#####/##########/##########/.########./..........",
    "bat": "........../#...##...#/##..##..##/##########/##########/##.####.##/#...##...#/....##..../........../..........",
}.items()}

# ---- the abilities that have no words of their own yet: name, words, mark, colour --------------------------------------------------
TABLE = {
    # a Sorcerer's class key
    "sigil": ("Sigil", "Throws your element's sigil where you look, as a tap of the class key does.", "star", CLASS),
    "ward_sigil": ("Ward Sigil", "Lays your sigil on the ground where you look. It bursts under the first foe to step on it.", "ring", CLASS),
    "flame_volley": ("Flame Volley", "Four magma bolts at the nearest foe. With no foe near, they turn on you.", "flame", CLASS),
    "imbue": ("Imbue", "The blade in your hand soaks up your element for two minutes.", "sword", CLASS),
    "absorb": ("Absorb Element", "Hold it looking at a source of your element to draw it into your reserve.", "spiral", CLASS),
    "barrage": ("Element Barrage", "Hold it with an empty hand to throw your reserve as a barrage of small blasts, with no wait.", "orb", CLASS),
    "draw_blood": ("Draw Blood", "Hold it looking at blood to draw it into your pool.", "drop", CLASS),
    "blood_barrage": ("Blood Barrage", "Hold it with an empty hand to throw your pool as a barrage of blood.", "claw", CLASS),
    "storm_ring": ("Storm Ring", "Lightning falls in a ring round you and throws back whoever it strikes.", "bolt", CLASS),
    "bolt_step": ("Bolt Step", "You flash forward along your look and strike whoever you pass through, with or without a foe in sight.", "wind", CLASS),
    "raise_dead": ("Raise the Dead", "The body you look at rises to fight for you.", "skull", CLASS),
    "reap": ("Reap", "Finishes the downed one you look at, and the life they had left comes to you as mana.", "scythe", CLASS),
    "blood_grip": ("Blood Grip", "Drags the bleeding foe you look at to you. A monster drops its weapon, a player is weakened.", "hand", CLASS),
    "hemorrhage": ("Hemorrhage", "Every cut on everything bleeding round you bursts at once.", "heart", CLASS),
    "brute_rite": ("Brute Rite", "Look at a bound captive to begin the rite that makes them a brute.", "chain", CLASS),
    "mend": ("Mend", "Heals who you look at, or you, over three seconds, and sears the undead.", "heart", CLASS),
    "renewal": ("Renewal", "A ring of gold light round you heals every friend in it.", "sun", CLASS),
    "rekindle": ("Rekindle", "Look at a downed friend close by: three seconds later they are up.", "up", CLASS),
    "counterspell": ("Counterspell", "Snuffs the spell a foe in sight is casting.", "ring", MAGIC),
    # the other classes'
    "bless": ("Bless the Band", "With your symbol in hand, blesses you and every friend near. Looking at a body, it gives the last rites instead.", "sun", CLASS),
    "sanctify": ("Sanctify", "With your symbol in hand, makes the ground round you holy for a minute.", "ring", CLASS),
    "colossus": ("Call the Colossus", "Your patron's colossus strikes where you look. Once a day.", "hammer", CLASS),
    "wild_shape": ("Wild Shape", "Takes the shape you have picked, or leaves the one you are in.", "paw", CLASS),
    "next_shape": ("Next Shape", "Picks the next beast you know to turn into.", "spiral", CLASS),
    "barkskin": ("Barkskin", "Spends a shape to harden your skin like bark, in a shape or out of one.", "tree", CLASS),
    "stunning_blow": ("Stunning Blow", "Readies a stunning blow. With an arrow coming at your open hand it catches it instead, and in the air it is your step on the wind, once you know it.", "fist", CLASS),
    "flurry": ("Flurry of Blows", "Readies a flurry. With a caught arrow in hand it throws it back instead, and in the air it empties your body, once you know how.", "hand", CLASS),
    "lay_on_hands": ("Lay on Hands", "Heals the friend you look at, or you. With nobody hurt it is your Divine Sense, once you know it.", "heart", CLASS),
    "smite": ("Smite", "Readies a smite for your next blow. Looking at a friend, it is your Shield of Faith instead, once you know it.", "sword", CLASS),
    "track": ("Read the Trail", "Reads the tracks round you and marks the foes whose fresh prints you find.", "boot", CLASS),
    "claim_land": ("Claim the Land", "Makes this kind of land the one you know best.", "banner", CLASS),
    "hunter_track": ("Hunter's Tracking", "Reads the tracks round you.", "boot", CLASS),
    "hunter_senses": ("Hunter's Senses", "Hold it to sharpen your senses: foes in sight are laid open, and blood, lairs and magic show.", "eye", CLASS),
    "swap_blades": ("Swap Steel and Silver", "Trades the sword in your hand for the other one you carry.", "sword", CLASS),
    "pact_bolt": ("Eldritch Bolt", "Throws a bolt from the seal in your hand, while you owe your patron nothing.", "bolt", CLASS),
    "settle_debt": ("Settle the Debt", "Pays what your patron asks. With nothing owed, it says how your pact stands.", "coin", CLASS),
    "renege": ("Renege", "While you owe, pick something else for the demon to take. Once a debt.", "mask", CLASS),
    "notebook": ("Tinkerer's Notebook", "Opens your notebook of infusions.", "book", CLASS),
    "siege_mark": ("Siege Mark", "With a mortar shell in hand, marks the foes before you for your mortars.", "target", CLASS),
    "field_kit": ("Field Kit", "Mends the damaged gear in your hand a little.", "hammer", CLASS),
    "reforge": ("Reforge", "Reforges the gear in your hand.", "hammer", CLASS),
    "infuse": ("Infuse", "Infuses the gear in your hand.", "gear", CLASS),
    "perfect_form": ("Perfect Form", "At full Composure, spends it all on your next blow.", "star", CLASS),
    "inspiring_word": ("Inspiring Word", "The ally you look at strikes harder with their next blow.", "talk", CLASS),
    "action_surge": ("Action Surge", "For eight seconds you move and swing far quicker. Once a rest.", "wind", CLASS),
    "rampage": ("Rampage", "While raging, spends your Rage on eight seconds of cleaving blows.", "axe", CLASS),
    "spur": ("Spur", "Spurs your horse at a gallop. Slower than that, you hang off its side, once you know how.", "horse", CLASS),
    # the art keys
    "soul_wisps": ("Soul Wisps", "Sends wisps of soul after a foe.", "ghost", SOUL),
    "soul_brand": ("Soul Brand", "Brands the foe you look at.", "skull", SOUL),
    "soul_chain": ("Soul Chain", "Chains the foe you look at to you.", "chain", SOUL),
    "soul_drift": ("Drift", "Hold it to drift as smoke, through walls too, for a few seconds.", "wind", SOUL),
    "soul_scythe": ("Soul Scythe", "Forges a scythe of soul in your empty hand.", "scythe", SOUL),
    "wild_vine": ("Green Vine", "At a foe, ivy roots it. At a friend, a vine gives them your health. At a block, the vine hauls you to it.", "vine", WILD),
    "wild_drain": ("Draining Vine", "A vine draws the health out of the foe you look at.", "drop", WILD),
    "wild_hook": ("Vine Hook", "Poison vines drag in the foe you look at and those near it.", "claw", WILD),
    "wild_patch": ("Sunflower Patch", "A patch of sunflowers at your feet heals your side.", "sun", WILD),
    "wild_cocoon": ("Cocoon", "Wraps the friend you look at, or you, in a cocoon.", "leaf", WILD),
    "shrink_ray": ("Shrinking Ray", "Shrinks the creature you look at by a size.", "shrink", WILD),
    "grow_ray": ("Growing Ray", "Grows the creature you look at by a size.", "grow", WILD),
    "size_up": ("Grow a Size", "You grow a size.", "up", WILD),
    "size_down": ("Shrink a Size", "You shrink a size.", "down", WILD),
    "size_stomp": ("Stomp", "While you are bigger than yourself, shakes the ground round you.", "boot", WILD),
    "size_grab": ("Grab and Hurl", "While you are bigger than yourself, picks up the foe you look at. Again, and you hurl it.", "fist", WILD),
    "wood_walk": ("Wood Walk", "Earth, stone and wood part before you. Again to stop.", "tree", WILD),
    "sun_orb": ("Sun Orb", "Throws an orb of sunfire.", "orb", SUN),
    "sun_pillar": ("Pillar of Sunfire", "A pillar of sunfire comes down where you look.", "flame", SUN),
    "sun_pin": ("Pin and Pummel", "Holds the foe near you and pummels it.", "fist", SUN),
    "sun_own": ("A Sun of Your Own", "Raises a small sun over you to fight by. Again to put it out.", "sun", SUN),
    "sun_axe": ("Forge the Zenith Axe", "With an axe in hand and a nether star in the other, forges the Zenith axe.", "axe", SUN),
    "rot_grip": ("Rotting Grip", "Takes hold of the foe you look at and rots it.", "hand", ROT),
    "rot_spread": ("Spreading Rot", "The rot runs along the ground ahead of you.", "wave", ROT),
    "rot_rush": ("Rot Rush", "You rush forward, hand first.", "wind", ROT),
    "rot_breach": ("Breach", "Rots a way through the wall before you. It grows back.", "portal", ROT),
    "rot_collapse": ("Collapse", "The ground before you rots away and falls in. It grows back.", "rock", ROT),
    # the mana spirit and the Reaper
    "spirit": ("Mana spirit", "Works as your spirit key: a tap, a hold and sneak all work as on the key itself.", "ghost", SPIRIT),
    "spirit_call": ("Call or Dismiss Spirit", "Calls your mana spirit out, or sends it away.", "ghost", SPIRIT),
    "spirit_next": ("Next Spirit Move", "Picks your spirit's next move.", "spiral", SPIRIT),
    "spirit_cast": ("Picked Spirit Move", "Casts the move your spirit has picked. Some hit harder the longer you hold it.", "star", SPIRIT),
    "stance_command": ("Spirit: Command", "Your spirit acts only on your word.", "talk", SPIRIT),
    "stance_guard": ("Spirit: Guard", "Your spirit goes after hostiles near you by itself.", "shield", SPIRIT),
    "stance_ready": ("Spirit: Ready", "Your spirit stays half out and turns a blow now and then.", "eye", SPIRIT),
    "stance_work": ("Spirit: Work", "Your spirit does chores instead of fighting.", "hammer", SPIRIT),
    "alarm_thread": ("Alarm Thread", "Thessaly strings a thread that chimes when someone crosses it.", "chain", SPIRIT),
    "reaper_hand": ("Grave Hand", "Drags in the foe you look at, or reaps the downed. At nothing it sweeps, and held it sweeps all round you.", "hand", SOUL),
    "reaper_harvest": ("Harvest", "Drinks the corpse you look at. With none in sight, raises every body near, once the Reaper has grown that far.", "skull", SOUL),
    "reaper_ground": ("Death's Ground", "A ring of grave-mist where you look.", "ring", SOUL),
    # (won by kills: ReaperGifts)
    "reaper_rush": ("Grave Rush", "You dash five blocks ahead through whoever is in the way, and the Reaper cuts each of them.", "scythe", SOUL),
    "reaper_throw": ("Thrown Scythe", "The Reaper's scythe flies out and comes back, cutting both ways. Whoever it cuts on the way back is dragged to your feet.", "scythe", SOUL),
    "reaper_shade": ("Shade", "You turn to black smoke for two and a half seconds: twice as fast, and nothing can hurt you. Strike, or press it again, to end it with a cut all round.", "wind", SOUL),
    "reaper_hands": ("Bone Hands", "Hold it to aim and let go: hands come up out of the ground there, hold everyone and squeeze.", "hand", SOUL),
    "reaper_risen": ("The Risen", "Four skeletons climb out of the ground where you look and fight for you for 40 seconds.", "skull", SOUL),
    "reaper_giant": ("The Giant", "A giant of bone lifts you to his shoulder for 45 seconds. Click to have him strike. He takes the blows meant for you.", "skull", SOUL),
    "reaper_hour": ("The Last Hour", "Your Giant stops everything near him and sweeps all the way round. It is the last thing he does.", "clock", SOUL),
    # the rest
    "werewolf_change": ("Werewolf Change", "Turns you into the wolf, or back.", "paw", HERITAGE),
    "werewolf_leap": ("Werewolf Leap", "The wolf's leap, as its own key does it.", "up", HERITAGE),
    "werewolf_howl": ("Werewolf Howl", "The wolf's howl, as its own key does it.", "talk", HERITAGE),
    "charge": ("Charge", "Rush the way you look and knock aside whoever you meet.", "horse", OTHER),
    "war_cry": ("War Cry", "Roar: friends take heart and foes falter.", "talk", OTHER),
    "shield_throw": ("Shield Throw", "Throws the shield in your hand. While it is out, calls it back.", "shield", OTHER),
    "shove": ("Shove", "Shoves the foe before you with a shield or an empty hand, or trips it with a hooked weapon.", "fist", OTHER),
    "valor_coat": ("Valor", "Raises your Valor, or lets it down.", "shield", OTHER),
    "valor_kings": ("King's Valor", "Lets your King's Valor out on everyone near.", "star", OTHER),
    "valor_wings": ("Valor Wings", "Takes to the air on wings of Valor, or lands.", "wing", OTHER),
    "sign_shove": ("Sign: Shove", "A tap makes the sign, a hold its strong form, as on its own key.", "wind", CLASS),
    "sign_flame": ("Sign: Flame", "A tap makes the sign, a hold its strong form, as on its own key.", "flame", CLASS),
    "sign_ward": ("Sign: Ward", "A tap makes the sign, a hold its strong form, as on its own key.", "shield", CLASS),
    "sign_glyph": ("Sign: Snaring Glyph", "A tap makes the sign, a hold its strong form, as on its own key.", "web", CLASS),
    "sign_charm": ("Sign: Calming Charm", "A tap makes the sign, a hold its strong form, as on its own key.", "heart", CLASS),
    "familiar_send": ("Send Your Familiar", "Sends your familiar, with what it carries, to who or what you look at.", "bat", MAGIC),
    "familiar_eyes": ("Familiar's Eyes", "Hold it to see through your familiar's eyes.", "eye", MAGIC),
    "boon": ("Patron's Boon", "Opens your patron's boon.", "star", OTHER),
    "medallion": ("Medallion Board", "Raises your medallion board, or lowers it.", "gear", OTHER),
    "magic": ("Magic Screen", "Opens the Magic screen: everyday spells, rituals and what you have learned.", "book", MAGIC),
}

# ---- Powers' own keys and ] wheel slots: the mark for each (their names and words are in Powers' lang) --------------------------------
RIG_LETTERS = "rgvbc"
POWER_NAMES = {
    "avatar_beam": "eye", "avatar_surge": "wave", "avatar_dragon": "flame", "cinderfall": "rock",
    "web_grind": ("Tendril Grind", "claw"), "web_tempest": ("Tendril Tempest", "spiral"), "web_arm": ("Symbiote Arm: Stow or Draw", "fist"),
    "web_arm_use": ("Symbiote Arm: Use", "hand"), "web_mantle": ("Symbiote Mantle", "banner"), "web_goo_puddle": ("Symbiote: Puddle", "drop"),
    "web_goo_spit": ("Symbiote: Spit Goo", "orb"), "web_goo_wall": ("Symbiote: Goo Wall", "shield"), "web_clap": ("Thunderclap", "bolt"),
    "web_rubble": ("Rubble Wave", "rock"), "web_pound": ("Pounding Fury", "hammer"), "web_rampage": ("Web Rampage", "horse"),
    "web_crack": ("Tracking Cracks", "boot"), "web_nova": ("Fury Nova", "star"), "web_upheave": ("Ground Upheaval", "up"),
    "speed_slow": ("Slow Time", "clock"), "speed_mark": ("Run to the Mark", "banner"), "speed_skip": ("Time Skip", "wind"),
    "speed_catch": ("Catch a Foe", "hand"),
    "wind_storm_draw": ("Storm: Draw from the Sky", "bolt"), "wind_storm_hurl": ("Storm: Hurl Hammer", "hammer"),
    "wind_storm_recall": ("Storm: Call It Back", "spiral"), "wind_storm_twin": ("Storm: Bring Weapons Together", "axe"),
    "wind_storm_landing": ("Storm: Landing", "down"), "wind_storm_road": ("Storm: Road Home", "portal"),
    "arsenal_stance_close": ("Arsenal Stance: Close", "sword"), "arsenal_stance_far": ("Arsenal Stance: Far", "bow"),
    "arsenal_stance_footwork": ("Arsenal Stance: Footwork", "boot"), "arsenal_stance_guard": ("Arsenal Stance: Guard", "shield"),
    "ki_sense": ("Ki Sense", "eye"), "scouter_scan": ("Scouter Scan", "target"),
    "rig": ("Rig Active", "gear"), "rig_piece_helm": ("Rig: Call or Park Helm", "helmet"), "rig_piece_core": ("Rig: Call or Park Core", "orb"),
    "rig_piece_arms": ("Rig: Call or Park Arms", "fist"), "rig_piece_thrusters": ("Rig: Call or Park Thrusters", "up"),
}
HELD = {"web_arm_use", "speed_slow", "wind_storm_draw", "wind_storm_hurl", "scouter_scan", "rig", "nanite_wall"}
NANITES = {
    "scan": ("Nanite Scan", "eye"), "suit": ("Nanite Suit", "helmet"), "suit_helmet": ("Nanite Helmet", "helmet"), "suit_chest": ("Nanite Chest", "shield"),
    "suit_legs": ("Nanite Suit Legs", "boot"), "suit_boots": ("Nanite Boots", "boot"), "suit_gloves": ("Nanite Gloves", "fist"),
    "suit_flight": ("Nanite Flight Set", "wing"), "decoy": ("Nanite Decoy", "mask"), "size": ("Nanite Tiny", "shrink"), "copy": ("Nanite Copy", "mask"),
    "rise": ("Nanite Rise", "up"), "swarm": ("Nanite Scout Swarm", "bat"), "thrust": ("Nanite Thrusters", "flame"), "glide": ("Nanite Glider", "wing"),
    "blast": ("Nanite Blast", "star"), "bridge": ("Nanite Bridge", "chain"), "legs": ("Nanite Legs", "claw"), "wall": ("Nanite Arm Shield", "shield"),
    "back_legs": ("Nanite Back Legs", "web"),
}
WHEEL = {
    "arsenal_places": "portal", "arsenal_mark": "target", "arsenal_surface": "up", "arsenal_travel": "portal", "arsenal_wing": "wing",
    "arsenal_stances": "sword", "tide_forms": "sword", "soul_menu": "ghost", "gravity_rocks": "rock", "web_moves": "web", "symbiote": "claw",
    "zfighter_forms": "flame", "zfighter_techniques": "star", "scouter": "eye", "rig_menu": "gear", "nanites": "gear", "world_break": "hammer",
    "world_make": "tree", "stranger_gift": "star", "meditate": "ring", "boxing_style": "fist", "darkvision": "eye",
}
HERITAGE_MARKS = {
    "kit": "star", "search": "eye", "vines": "vine", "grab": "hand", "regrow": "up", "crash": "flame", "ward": "ring", "alight": "wing",
    "tail": "spiral", "absorb": "spiral", "bud": "leaf", "swallow": "orb", "all_of_it": "sun",
}
CANTRIP_MARKS = {"light": "sun", "mend": "hammer", "clean": "drop", "warm": "flame", "chill": "snow", "weather": "wind"}
RITUAL_MARKS = {"call_familiar": "bat"}
SPELL_MARKS = {
    "arcane": "bolt", "green_return": "leaf", "binding_bands": "chain", "beast_swarm": "paw", "deepbore": "rock", "spectral_steed": "horse",
    "dimension_door": "portal", "spectral_hounds": "paw", "seers_sight": "eye", "ore_sense": "rock", "read_weakness": "target",
    "calm_emotions": "heart", "hypnotic_pattern": "spiral", "invisibility": "ghost", "mirror_image": "mask", "looming_image": "skull",
    "stonewings": "wing",
}
# a spirit's moves, by a word in their id; the first that fits
MOVE_MARKS = [("spear", "up"), ("glaive", "scythe"), ("blade", "sword"), ("execute", "skull"), ("inbalm", "drop"), ("javelin", "bow"), ("grue", "mask"),
    ("wings", "wing"), ("shield|aegis|ward|armour|guard|wall|turn_back|return", "shield"), ("mend|bless|heart|balm|stand_again|light", "heart"),
    ("punch|pummel|flurry|juggle|finish|break|shove", "fist"), ("hand|grab|catch|hold|pin|reach|steady", "hand"), ("script|glyph|lecture|margin|thread|tripwire|trap", "book"),
    ("step|road|vault|lunge|uplift|transposition|ride", "wind"), ("sense|mark|unlock", "eye"), ("still|petrify|lay_low|silent|unseen|shroud|cloak|quiet|rest", "ghost"),
    ("voice|talk", "talk"), ("mirror|echo|as_one", "ring"), ("earthfall|bombard|volley", "rock"), ("riposte", "sword"), ("", "star")]

SCYTHE_ART = {"reaper_throw": "scythe_throw", "reaper_shade": "shade", "reaper_risen": "graves"}
TEMPLATE = json.loads((SPELL / "key_class.json").read_text())


def java(name):
    return (JAVA / name).read_text()


def constants(text):
    return dict(re.findall(r'\b([A-Z][A-Z_0-9]+) = "([a-z_0-9]+)"', text))


def spells():
    """Every spell id there is (BarAbilities.everySpell), read from the Java."""
    out = re.findall(r'"(\w+)"', re.search(r"SPELLS = List\.of\((.*?)\);", java("Arcana.java"), re.S).group(1))
    new = java("NewSpells.java")
    ids = re.search(r"IDS = List\.of\((.*?)\);", new, re.S).group(1)
    out += re.findall(r'"(\w+)"', ids)
    for cls in re.findall(r"(\w+)\.SPELL", ids):
        out.append(re.search(r'String SPELL = "(\w+)"', java(cls + ".java")).group(1))
    # the elements' arts: every one of their ids is a constant beside the others
    named = lang("kingdoms/src/main/resources/assets/jaymoskingdoms/lang/parts")
    for path in ("ElementArts", "SevenArts", "AvatarArts", "EarthAvatarArts", "RainOfFire", "DeathsRaiment"):
        out += [i for i in constants(java(path + ".java")).values() if "class.jaymoskingdoms.option." + i + ".desc" in named]
    element = java("ElementSpells.java")
    named = constants(element)
    ids = re.search(r"List<String> IDS = List\.of\((.*?)\);", element, re.S).group(1)
    out += re.findall(r'"(\w+)"', ids) + [named[n] for n in re.findall(r"\b([A-Z_]{4,})\b", ids)] + [named["DEEPBORE"]]
    school = java("MageSchools.java")
    out += re.findall(r'\bspell\("(\w+)"', school) + [constants(school)["STONEWINGS"]]
    return list(dict.fromkeys(out))


def rituals():
    text = re.search(r"RITUALS = Set\.of\((.*?)\);", java("NewSpells.java"), re.S).group(1)
    return re.findall(r'"(\w+)"', text) + ["call_familiar"]


def lang(folder):
    out = {}
    for path in glob.glob(str(ROOT / folder / "*.json")):
        if Path(path) != LANG:
            out.update(json.loads(Path(path).read_text()))
    return out


def tile(mark, colour, to):
    from PIL import Image
    image = Image.new("RGBA", (16, 16), GROUND + (255,))
    dark = tuple(c * 3 // 5 for c in colour)
    for i in range(16):
        for x, y in ((i, 0), (i, 15), (0, i), (15, i)):
            image.putpixel((x, y), (colour if x == 0 or y == 0 else dark) + (255,))
    for y, row in enumerate(MARKS[mark]):
        for x, c in enumerate(row):
            if c == "#":
                # lit from above: cream at the top, down to the colour
                share = y / 9
                image.putpixel((x + 3, y + 3), tuple(round(a + (b - a) * share) for a, b in zip(INK, colour)) + (255,))
    image.save(to)


def main():
    kingdoms, powers = lang("kingdoms/src/main/resources/assets/jaymoskingdoms/lang/parts"), {}
    for path in glob.glob(str(ROOT / "src/main/resources/assets/*/lang/**/*.json"), recursive=True):
        if "en_us" in path or "parts" in path:
            powers.update(json.loads(Path(path).read_text()))
    entries = {}

    def add(key, name, words, mark, colour, copy=None):
        entries[key] = (name, words, mark, colour, copy)

    for key, row in TABLE.items():
        # (Dark Scythe's own pictures for its moves: froud228567's, used with permission)
        drawn = SCYTHE_ART.get(key)
        add(key, *row, copy=ROOT / f"ports/dark-scythe/src/main/resources/assets/darkscythe/textures/gui/skill/{drawn}.png" if drawn else None)
    for touch, mark in (("ember_touch", "flame"), ("frost_touch", "snow")):
        base = "magic.jaymoskingdoms.cantrip." + touch
        add(touch, kingdoms[base], kingdoms[base + ".desc"], mark, HERITAGE)
    for name, mark in HERITAGE_MARKS.items():
        base = "screen.jaymoskingdoms.heritage_wheel." + name
        add("heritage_" + name, kingdoms[base], kingdoms[base + ".desc"].split(" (S")[0].split(" As the heritage")[0].split(": see the")[0].rstrip(".") + ".", mark, HERITAGE)
    for name, mark in CANTRIP_MARKS.items():
        base = "magic.jaymoskingdoms.cantrip." + name
        add("cantrip_" + name, kingdoms[base], kingdoms[base + ".desc"], mark, MAGIC)

    def art(spell):
        for path in (TEXTURE / f"spell/sorc_{spell}.png", TEXTURE / f"item/scroll_of_{spell}.png"):
            if path.exists():
                return path
        return None

    # (the element of that name has the words there)
    kingdoms["class.jaymoskingdoms.option.restoration.desc"] = "Makes who you look at whole, a downed friend too, or you. It costs you hunger."
    # (a scroll's spell with no words of its own)
    kingdoms.setdefault("class.jaymoskingdoms.option.reap_a_soul", "Reap a Soul")
    kingdoms.setdefault("class.jaymoskingdoms.option.reap_a_soul.desc", "Draws the soul of who you look at into a soul jar. A forbidden art.")

    def told(spell):
        for key in (f"class.jaymoskingdoms.option.{spell}.desc", f"classtree.jaymoskingdoms.school_{spell}.desc"):
            if key in kingdoms:
                return kingdoms[key].replace(" Can be cast as a ritual.", "")
        raise SystemExit(f"no words for the spell {spell}")

    for spell in spells():
        add("spell_" + spell, kingdoms["class.jaymoskingdoms.option." + spell], told(spell), SPELL_MARKS.get(spell, "star"), MAGIC, art(spell))
    for spell in rituals():
        add("ritual_" + spell, "Ritual: " + kingdoms["class.jaymoskingdoms.option." + spell],
            "As a ritual, with a book open. " + told(spell), RITUAL_MARKS.get(spell, "ring"), MAGIC, art(spell))
    for key, name in kingdoms.items():
        found = re.fullmatch(r"spirit\.jaymoskingdoms\.move\.(\w+)", key)
        if found:
            move = found.group(1)
            mark = next(m for pattern, m in MOVE_MARKS if re.search(pattern, move))
            add("move_" + move, name, "Your mana spirit's move, by itself. Some hit harder the longer you hold it. With your spirit away, this calls it.", mark, SPIRIT)

    for letter in RIG_LETTERS:
        add("rig_move_" + letter, f"Rig move ({letter.upper()})",
            f"Works as your {letter.upper()} key does with a rig on: a tap, a hold and Sneak all work as on the key itself.", "gear", POWER)
    wheel = "screen.jaymospowers.action_wheel."
    for key, row in POWER_NAMES.items():
        if isinstance(row, str):
            add(key, powers[wheel + key], powers[wheel + key + ".desc"], row, POWER)
        else:
            add(key, row[0], "Hold it, as you would its own key." if key in HELD else "Works as its own key does.", row[1], POWER)
    for key, (name, mark) in NANITES.items():
        add("nanite_" + key, name, "Hold it, as you would its own key." if "nanite_" + key in HELD else "Works as its own key does.", mark, POWER)
    for key, mark in WHEEL.items():
        words = powers[wheel + key + ".desc"]
        words = words.split(" The Meditate key")[0]
        words = re.sub(r" (Right click.*|Click one to .*)$", "", words)
        add("wheel_" + key, powers[wheel + key], re.sub(r", the same as [^.:]*", "", words), mark, HERITAGE if key == "darkvision" else POWER)

    said = {}
    for key, (name, words, mark, colour, copy) in entries.items():
        (SPELL / f"key_{key}.json").write_text(json.dumps(TEMPLATE, indent=2) + "\n")
        icon = TEXTURE / f"spell/key_{key}.png"
        if copy:
            shutil.copyfile(copy, icon)
        else:
            tile(mark, colour, icon)
        said[f"spell.jaymoskingdoms.key_{key}.name"] = name
        said[f"spell.jaymoskingdoms.key_{key}.description"] = words
    said["message.jaymoskingdoms.bar.wait"] = "Not ready yet."
    said["message.jaymoskingdoms.bar.no_staff"] = "It takes a staff, a wand or your focus in hand."
    said["message.jaymoskingdoms.bar.owing"] = "Not while you owe your patron."
    said["message.jaymoskingdoms.bar.no_shell"] = "It takes a mortar shell in hand."
    said["message.jaymoskingdoms.bar.no_ally"] = "No ally in reach where you look."
    said["message.jaymoskingdoms.bar.no_shield"] = "It takes a shield in hand."
    said["message.jaymoskingdoms.bar.no_captive"] = "No bound captive where you look."
    said["message.jaymoskingdoms.art.own_shape"] = "Only in your own shape and at your own size."
    LANG.write_text(json.dumps(said, indent=2, ensure_ascii=False) + "\n")
    print(f"{len(entries)} abilities")


if __name__ == "__main__":
    main()

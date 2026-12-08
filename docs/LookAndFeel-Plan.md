# Look and feel pass: plan for the whole pack

Draft, 2026-11-30, for Andy. Nothing here is built. It covers Powers, Kingdoms, Kitchen and the mods the pack ships,
against the brief he pasted, "What makes a game look great". Its test: someone watches ten seconds and asks "AI made
that?" because it looks designed, feels good and works.

The brief calls itself taste, not a checklist, and a lot of it is already built. This plan spends its effort on what
isn't. Counts come from master at `cc23b9d144` (Powers 0.29.16, Kingdoms 0.14.72, Kitchen 0.7.32). **Nothing was played
for this draft.** Anything only an eye or ear can judge waits for patch 0.

## The weakest things found, in order

1. **A newcomer doesn't see our art.** `NewPlayerDefaults` starts every new install in low-end mode (shaders off, Fast
   graphics) on the vanilla texture look, then tells them in chat to type two commands. Andy ruled the defaults on
   2026-11-27, so this is question 1, not a bug.
2. **The title screen belongs to three mods.** The REASON logo, caption and window title are ours. The background is
   either Last World Panorama's shots or Dynamic Waters' river. Dynamic Waters' custom panorama and its "D" button both
   default to on. None of it was designed together, and the two backgrounds may compete.
3. **Hit weight comes from separate systems.** In combat mode, Combo Clash does its own pause, body shake and camera
   kick (we cut the last two on 2026-11-29). Outside it, `HitStop` pauses only blows of 7 or more from weapons at 1.3
   swings a second or slower. A vanilla sword swings at 1.6, so a plain sword hit outside combat mode has no pause.
   `HitReactions` flinches and `ScreenShake` are separate again. Nobody has checked that they agree.
4. **Many of our mobs use vanilla voices.** 165 classes set a hurt, death or ambient sound, and 114 of those name at
   least one vanilla mob's. A troll is hurt as a ravager, a mire hag as a witch.
5. **Our screens use Minecraft's font.** The repo has no .ttf or .otf. Its one font definition is Kitchen's pips.

## What we have and keep

Don't rebuild any of these.

| The brief asks for | What we have |
|---|---|
| One art direction | The Reason look, clean vanilla-plus (`docs/Vanilla-Style.md`), with an art check on every PR |
| No script-made textures | 84 of 16,152 textures fail that check (patch 5) |
| No stock particles for magic | Typed effects (`docs/MagicFx.md`), HD Effekseer effects for eight ultimates |
| Enemies show what they'll do | `AttackTells`: white, yellow and red stars with a ping, 10 ticks of warning, 20 for red |
| Hits get a reaction | `HitReactions` (flinch and lean by damage and size), `MobHurtStances`, ragdolls, poise, visible blocks |
| Readable crowds | `Crowds`: three attackers at a time |
| Only what the player needs | `HudZones`, the declutter (PR 2433), HUD-less play (approved, next) |
| Screens that match | `tools/ui_style`, `FlatButton`, the menu redesign |
| No walls of tips | `TipCard`, one at a time; `MoveHints`; context keys by the crosshair |
| Sound and music with layers | `Soundscape`, `PlaceMusic`, `SkirmishMusic`, `FoeMusicClient`, `SceneMusic` |
| Big moments | `TitleCard`, story scenes, Time Flow's close camera |
| Aged materials | `Weathering` |
| Nothing stuck | `Unstick` and `Doorways`, for mobs. Players are patch 8 |

## Where the brief and Andy's rulings disagree

The rulings win.

| The brief | The ruling, or what the pack has | This plan |
|---|---|---|
| No glow behind weak shapes | He picked `look_showcase`, a soft glow behind the Character figure | Keeps it |
| No glass or web-like panels | He picked dark panels, a thin gold frame and diamonds | Keeps the frame and layout (question 3) |
| No purple magic, no runes | Ender purple for Endborn approved; `rune` and `sigil` are MagicFx types | Keeps both. New effects avoid them |
| A display font | HUD-Layout says shadowed vanilla text | Screen titles and title cards only (question 2) |
| Something new every minute | "You have to grind for everything you get", and he likes it | Adds things to see, hear and meet. No power, no loot |
| Every hit with shake and sound | "Tame the hit sounds and reactions" | Nothing gets louder or shakes more |
| Hits with particles | Blood toned down, no pixel blood | No new blood |
| Teach through play | No discovery chat text, no slash commands for player features | Question 1's screen would replace the chat line |

## Patches

Each is its own PR with a change note, built, then played by Andy. S is under a session, M one, L several.

### 0. Look first (M, read-only)
The dashboard lists over 800 merged changes nobody has marked as played, so the first job is pictures.
- **24 fixed views:** title, loading, life story page 1, waking on four roads, a village by day and by night, a keep's
  approach, a cave, one guard, six foes, one ultimate, Nether, End, Aether, Mohknee, a ship, a storm, the inventory, the
  Character page, a picker, a talk, downed.
- **Four 30-second clips:** waking and walking; one guard (first person, guard up, which `Combat-Feel-Spec.md` already
  asks for); a crowd; one power's whole kit.
- **An outline sheet:** every mob and humanoid type as a black shape, drawn by script. It shows who can't be told apart.
- **Scoring:** for each view, where does the eye go, what looks default, what is the weakest thing. Glow over weak
  shapes and stock fantasy are scored here too. A second agent scores without seeing the first. Only what both find stays.
- **Done when:** there's a ranked list, and patches 1 to 8 are cut and reordered by it.

### 1. The first ten seconds (M, Powers client)
- **One title screen.** One background of our own: a real place in our world with a focal point, foreground, middle and
  distance (a keep over a village at dusk). The "D" button and the river go off by config.
- Ask before replacing Last World Panorama: seeing your own world there is its whole point (question 4).
- **Our buttons and one piece of music** on that screen. Logo and caption stay.
- **Loading and connecting screens** share the picture.
- **First launch** as question 1 settles it.
- **Owns:** `client/mixin/Reason*Mixin`, `NewPlayerDefaults`, `TextureLook`, `LowEndMode`.
- **Done when:** every screen from launch to waking has a shot at GUI scales 2, 3 and 4, and none shows stock art.

### 2. Weight (M, Powers combat)
- **Map it first:** one table of what each kind of blow does (pause, kick, shake, flinch, spark, sound) in combat mode,
  out of it, by mobs, by powers. Find doubles, such as two pauses on one hit, and gaps.
- **Then one rule** by damage, weight and material, which each system reads. 235 files mention `Shakes.`, so callers
  move over one power at a time, the ones patch 0 flags first.
- **The gap:** a 1-tick pause for plain melee hits outside combat mode (question 5). Mobs' blows don't hold the player.
- **Not changed:** damage, poise, parry windows, tells, or Combo Clash's jar (shipped unmodified).
- **Cost:** one small packet a hit. Many hits in a tick merge.
- **Done when:** the guard clip is refilmed and Andy picks between the two with the sound off.

### 3. Motion (L, one mob family at a time)
- **Contact:** each attack's blow lands on the frame the model touches, with wind-up before and recovery after.
- **Sliding and gliding:** walk speed matched to ground covered (`setControllerSpeed`) for the mobs the clips catch.
- **T-poses:** any mob or worn item seen in one.
- **Hurt and death:** of 93 animation files in the entity folders, 76 have no hurt animation and 70 no death. That count
  includes player moves, guns and props, and flinches and ragdolls may already cover the rest. Check whether the flinch
  reaches GeckoLib mobs before adding a single animation.
- **The camera:** takeovers still drag it toward targets (open in `AI-HANDBOOK.md` section 9). Fix it.
- **Response:** list every player action held back by a server round trip before anything shows. Show those at once.
- **Waits:** player and humanoid swings wait for Andy's longsword route pick (`docs/CombatAnimations-Plan.md`).

### 4. Screens (L, all three mods, after HUD-less play merges)
- **Pressed look.** `UiStyle.button` draws ready, hover and off, but no press. One generator change gives it to all.
- **The last vanilla buttons:** the 10 `Button.builder` calls on our own screens (u6): `IllagerTalkScreen` 5,
  `CreatorTab` 2, `TalkScreen`, `CreatorBeard`, `BaublesScreen`. The 4 added to vanilla's screens (`DeathScreenLimboMixin`,
  `SoundBrowserOptionsMixin`, `InBedChatScreenMixin`, Equestrian's tack button) and `TalkFirst`'s gift on MCA's screen stay.
- **The one `SystemToast`** (`BoardTermsClient`) becomes a tip card, as HUD-Layout requires.
- **Sentence case:** the about 38 all-caps labels of u6's 102 (belt ADD, REMOVE, SHOW, HIDE; MENU; STAGE; PERFECT and
  PERFECT SEAR!; the 16 Rig readouts; 6 Wind; 2 Darktide; RAGE; RAIDERS; HIT COMBO; DETECTIVE and FORENSIC MODE; FIGHT!).
  The acronyms (HIP, OOC, HUD), the drill calls (PUNCH! BLOCK! DODGE!) and the 58 shouts in speech stay. A check in
  `pr_checks.py` stops new labels. Java literals weren't counted: search them before starting.
- **Title lettering and panel material,** by questions 2 and 3.
- ~~Gradients~~ dropped (u6): none of the 22 files that use `fillGradient` fills a panel.
- **One focal point** on the five longest screens first: `LifeStoryScreen`, `SkillScreen`, `PowerScreen`,
  `JournalScreen`, `CookingScreen`. Patch 0 may pick others.
- **Real controls:** every screen walked with keyboard alone. Controllers weren't looked at (question 6).
- **Done when:** before and after shots at GUI scales 2 and 4, readable at 720p, no cut text.

### 5. Surfaces (M, art)
- **The 84:** Kingdoms 34 items, 8 blocks, 2 skins; Kitchen 29 items, 4 blocks; Powers 4 items, 3 skins.
  `ReasonLook-Plan.md` already lists some as open.
- **Repeats and shine:** judged from patch 0's shots with shaders on (none taken yet: u1). Material maps won't help: the
  pack's shaders run Integrated PBR+, which reads no `_n`/`_s` maps and knows only vanilla's blocks, and the pack may not
  change their settings (u5). So if metal, wet stone and glass all look alike, they're told apart in the textures
  themselves: metal by hard, bright edge highlights and a narrow range of value; wet stone by darker, more saturated
  low parts with a few small light flecks; glass by a light rim, a clear middle and one streak. Our own blocks get the
  shaders' default treatment, so their textures carry all of it.
- **Wear** where people walk (thresholds, roads, roofs), through `Weathering`.
- **Other mods:** by the licence table in `Vanilla-Style.md`. TaCZ and Pantry stay as they are.

### 6. Places (L, Kingdoms)
- **Floating, sunk, overlapping:** a tool that reads our structure templates and reports props with nothing under them
  and furniture inside walls. Report first, fix after.
- **Identical rooms and corridors:** list every dungeon that repeats a piece more than three times in a row. Vary them
  by what happened there, from the lore.
- **Light that leads:** sources mark the door, the path, the thing worth reaching. No mood colours.
- **A first sight** of each kingdom seat from the road, and something person-sized beside every big thing.
- **Other mods' structures** aren't edited. Their spawn rate is the only lever.

### 7. Sound (L, all three mods, after 2)
- **Voices:** the 114 classes, most-met first. Vanilla's stays where it suits the animal. CC0 or our own, credited.
- **Variation:** without voice lines and music, 52 of 177 Powers events, 64 of 141 Kingdoms' and 2 of 9 Kitchen's have
  one sound. Layers or pitch may hide it, so listen first. Start with the frequent ones (`wound.hit.flesh`, `dino.stomp`).
- **Silent actions:** scan abilities, blocks and item uses that play nothing, then confirm by ear.
- **Silent places:** stand in each dimension and biome family and listen.
- **The mix:** music under effects in a fight and a storm, with AmbientSounds and Sound Physics on.

### 8. The first two minutes (M, Kingdoms life story roads)
- **Every open road timed** from waking: the goal, the danger, the reason to go on. The bar is two minutes for all three.
- **Roads that miss it** get a person, a sound or a sight. The start stays weak and earned.
- **Minute by minute** to ten minutes: the longest stretch with nothing new on each road.
- **Teach, test, twist** for the first fight: one slow foe alone, then one that needs a parry, then two.
- **Showing the way:** smoke, a road, a lit window, a bell. No markers, no chat.
- **Stuck:** for each road, what happens if you lose the kit, die twice, are jailed, or the giver dies. No way out is a
  bug and goes first.
- **Example:** The Last Lantern (`docs/LastLantern.md`).

### 9. Play it as a stranger (S, last)
Two people who have never played, a fresh install, no help, recorded. Is it obvious where to look? Does it feel good?
Does it look like its own game? Would you keep playing after two minutes? Fix the weakest thing. Retake patch 0's shots
and set them beside the old ones.

## Every line of the brief

| Line | Patch |
|---|---|
| Default materials, skies, mannequins, fonts, particles | 0 (skies, mannequins), 1, 4, 5 |
| Repeating textures, equal shine; material wear | 5 |
| Flat or random light; light that guides | 6 |
| Glow over weak shapes; stock fantasy | 0 scores both; changes go through Lore.md and Andy |
| Floating, sunk, overlapping; identical rooms | 6 |
| T-poses, sliding, gliding | 3 |
| Hits with no weight | 2 |
| One art direction | 5, checked in 0 |
| Focal point, foreground, middle, background | 0, 6 |
| Read by outline | 0 |
| Big things feel big | 6 |
| UI fits the world; focal point and text size; fonts; sentence case and flat style; hover, press, controls | 4 |
| Show only what's needed | HUD-less play |
| Teach through play | 8 |
| The title screen is a moment | 1 |
| Instant response, camera | 3 |
| Wind-up, impact, recovery | 3 |
| Every hit lands | 2, 7 |
| Enemies show what's coming | Built; checked in 0 |
| First two minutes; something new; teach, test, twist; show the way; never stuck | 8 |
| Sound on every action, variation, ambience, music | 7 |
| Play it as a stranger | 9 |

## How it runs

- **Order:** 0. Then 1 and 2. Then 4 and 7. Then 3, 5, 6, 8. Then 9. If only two get built, build 1 and 2.
- **Two tracks at a time.** `scanner` agents read, `editor` agents edit in worktrees, every finding gets an independent
  check, and a fix loop stops after two rounds with no progress.
- **Files:** 2 owns `HitStop`, `HitReactions`, `Shakes`, `ScreenShake`. Only 4 edits `tools/ui_style/*`. Only 7 edits
  `sounds.json`. 2 finishes before 3 starts. Open PRs and claimed Inbox tasks keep their files.
- **Lore:** 3, 6, 7 and 8 read Lore.md first and add a `(new)` paragraph for anything people meet.
- **Speed:** each patch says what it costs per frame and per tick, and is tried in low-end mode.

## Questions for Andy

1. **What should a newcomer see?** (a) As ruled: low-end and vanilla look. (b) Low-end with the Reason look. (c) A
   first-launch screen with a picture of each, nothing changed until they choose. I recommend (c), with your defaults
   preselected.
2. **A title typeface** for screen titles and title cards? I recommend yes, after you see three samples in our frame.
3. **A painted panel material** under the gold frame? I recommend one slate for all three mods, shown as a mock first.
4. **Last World Panorama:** keep it after a player's first world, with our picture before that? I recommend yes.
5. **A 1-tick pause** on plain hits outside combat mode? I recommend yes.
6. **Controllers:** does anyone play on one, or on the Deck's own controls? If so, patch 4 grows.
7. **Who takes patch 0's shots and clips:** you, a tester, or an agent in a dev client? Agents may only run one if you ask.
8. **Who are patch 9's two strangers?** They need to be people who haven't played the pack.

## What wasn't checked

All seven are answered in "Answers to 'What wasn't checked'" at the end (2026-12-06).

- How anything looks, sounds or feels.
- Which background wins on the title screen when Dynamic Waters and Last World Panorama are both on.
- How long Combo Clash's pause is for each blow. Its hit packet carries one, but the server's numbers weren't read.
- Whether the 114 vanilla voices sound wrong. The count says they're vanilla's, not that they're bad.
- The 45, 114, 14 and 20 counts come from text searches, so each needs reading through before it's acted on.
- `docs/` has about 150 files. I read the style, HUD, menu and combat documents in part and searched the rest and
  Decisions.md by keyword, so a ruling worded differently could have been missed.

## Answers to "What wasn't checked" (2026-12-06, look-checks)

Andy ticked all seven open items (u1-u7) and agreed with weak points 2-5 (f2-f5) on the pick list of 2026-12-06. That
page (claude.ai artifact 6UJMiVjrpPqV796np6phcD) couldn't be read from this account, so the rows are taken from
Decisions.md and the Inbox note. Read from master at `ab92c6a25f`, the Combo Clash 1.0.4 jar, the Last World Panorama
jar, Complementary Unbound r5.9.3, and the Deck's test game (Prism instance "Jaymos Test": its configs, its logs from
2026-11-26 to 2026-12-06, and the 14 screenshots Andy took on 2026-12-06). **Nothing was played or listened to.**

### u1. How it looks, sounds and feels
- **Sound and feel: unknown.** None of clips C1-C4 exist: the Deck's `~/Videos` is empty, and `Videos\Clips` on the PC
  has no clip from after the plan named for them. Feel and sound need Andy's ears and hands.
- **Look:** the 14 Deck shots (10:25 to 11:11) cover shot 1 (title), 2 (loading), 3 (life story), 4 (waking: the
  farmhand road, at night) and 8 (a village by day). Shot 12 is a summoned zombie and husk, not a guard. **Shaders were
  off for all of them:** the Deck's `config/iris.properties` has `enableShaders=false`, the newcomer default. So no
  "full look" shot exists yet. What Andy saw in them is already his list d1-d10 (Decisions.md, 2026-12-06).
- The Deck's client log names five sounds that are missing outright: `cubeanimals:marmot_sound`, `elephant_sound`,
  `capuchin_sound`, and `mcwdoors:shoji`, `garage` (5 times each). Those are silent in game. The cod and tropical fish
  "empty sound" lines are vanilla's own and do no harm.

### u2 and f2. The title screen
**Which background wins: Dynamic Waters' river, on the title screen, always.** The Deck shot (10:25:46) matches Dynamic
Waters' `panorama_0` to `_3`, not Last World Panorama's capture.
- Dynamic Waters is our own port. It replaces the one panorama the game draws with its river cube map
  (`ports/dynamicwaters/.../mixin/client/PanoramaMixin.java:26-28`) whenever `customMainMenuPanorama` is on and the screen
  is the title screen or has "Config" in its class name (`client/gui/DWScreen.java:29-33`). Both that setting and
  `showMainMenuButton` default to on (`Config.java:183-186`), and the Deck has both on (`dynamicwaters-common.toml`).
- Last World Panorama (jar `me.slovuka.MainHandler`) writes its capture into vanilla's panorama texture,
  `minecraft:textures/gui/title/background/panorama`, after every resource reload ("[MEOW ] Reloading custom panorama",
  in the Deck log). It never draws anything itself. So its picture shows only where vanilla's cube map is still drawn:
  the world list, the server list and the options screens, but not the title screen.
- The Deck has a capture (`config/last-world-panorama/screenshots/panorama_0-5.png`, 2026-11-26). It was taken at ground
  level with leaves and blocks right against the camera. Where you last stood isn't always worth looking at, which is
  why its lock button (top right of the title screen) matters.
- On screen now: our logo, caption and window title; vanilla's buttons; Last World Panorama's lock; Dynamic Waters' "D" in
  the icon row.

**Suggestion for f2 (ours first, Last World Panorama after, Dynamic Waters out of the way), as Andy ruled for question 4:**
1. Turn the river off in our port's defaults: `customMainMenuPanorama` and `showMainMenuButton` false. We own the port
   (MPL-2.0), so that's a code default, not a config file players have to get. Its settings screen stays, but where else it opens from (Mod Menu is in the pack) wasn't checked.
2. Ship our own picture as vanilla's panorama (`assets/minecraft/textures/gui/title/background/panorama_0-5.png` in
   Powers' resources). With no capture, Last World Panorama leaves the texture alone and ours shows. Once a world has been
   left, its capture replaces ours, as ruled. **Unchecked:** that it skips when there's no capture. The bytecode suggests it
   (`firstPanoramaInit` checks for `panorama_0.png` first), but only a fresh install proves it.
3. Until patch 1's picture exists (a keep over a village at dusk), the river cube map can stand in. It's a real place made
   by our world generation, and it already ships in the port under MPL-2.0.
4. Keep the lock button. It's the player's way out of a bad capture.

### u3. Combo Clash's pause per blow
Read from the jar (`com.comboclash.combat.HitSpec$Impact`, `CombatManager`). A pause is in ticks (20 a second). The server
holds the struck body still and keeps its knockback back for that long. Every client nearby slows the attacker's swing
to 0.3 speed for that long, and shakes the struck body for at least 2 ticks.

| Blow | Ticks |
|---|---|
| String blows 1-3 (light) | 2 |
| 4th blow, held (heavy: knockback or uppercut) | 4 |
| 4th blow, slam | 5 |
| A blow that's blocked | 1 |
| Parry, guard break | 6 |
| Character-pack skills | their own `hitstop`, else 2, 4 or 5 by kind |

**One mismatch:** a 4th blow that isn't held is told to clients as light, at no more than 2 ticks
(`mixin/comboclash/CombatManagerMixin.java:158-161`, `ComboClashCompat.LIGHT_STOP`). The server still holds the target for
4 ticks, because its hold reads the blow's own number. What a player sees and what the target does differ by 2 ticks.

**A correction to weak point 3:** the body shake and camera kick weren't cut on 2026-11-29. They were cut back, to 60% and
55% (`client/mixin/comboclash/HitFeelMixin.java:26`), and the kick is less again on armour (`HitShare`, Andy's Visceral
pick of 2026-12-01).

### u4 and f4. The vanilla voices
**Whether they sound wrong: unknown.** That needs ears. What the code shows:
- **Re-count:** 183 files set a hurt, death or ambient sound. 125 name a vanilla mob sound. Eight of those are false
  matches: seven illagers using their own `ModSoundEvents`, and `XenoFinds`' beacon. That leaves **about 117** (the plan
  said 114 of 165).
- **Pitch:** 19 of the 23 biggest borrowers checked change the pitch (Troll, Ogre, the hags, Werewolf and others), so
  "a troll is a ravager" is a deeper ravager. Whether that's enough is for Andy's ears.
- **Most borrowed:** ravager 14 (Cyclops, Minotaur, SandWorm, Troll, WarElephant, Bogre, RaidKing, Manticore, Ogre,
  GraveBrute, FrostGiant, AetherGiant, Moose, Xenophage), iron golem 11 (the machines), skeleton 6, silverfish 6,
  wither skeleton 5, goat 5, then parrot, witch, frog and fox at 4 each.

**Suggestions (f4), in the order patch 7 would take them:**
1. **Split the 14 on the ravager.** Fourteen creatures with one voice is the biggest sameness. Giants (Troll, Ogre,
   Bogre, Cyclops, FrostGiant, AetherGiant, GraveBrute, RaidKing): a deep human grunt and roar set, which could be Andy's
   own voice pitched down (he's doing voices himself, Decisions.md 2026-11-18). Beasts (Minotaur, Manticore, WarElephant,
   Moose): real animal recordings, a bull, a big cat, an elephant's trumpet, a moose's call (CC0). SandWorm and Xenophage:
   made sounds of our own.
2. **Wrong animal outright:** Werewolf, Gnome and Unseeing on the villager; Hyena and SnowMonkey on the fox; Harpy and
   Crane on the parrot; Basilisk on the silverfish; Gorgon on the evoker; ScalebaneArcher and RiverChild on the frog;
   Shapeshifter on the husk. Each needs its own.
3. **Keep vanilla's** where it fits the animal, as the plan says: the beetles and critters on the silverfish, Scorpion,
   Tarantula and BroodQueen on the spider, WildBoar on the hoglin, Grizzly on the polar bear, Zebra on the horse, the
   fish on the cod, the skeleton and wither skeleton kinds, the machines on the iron golem.
4. **Fix the silent ones first** (u1): the marmot, elephant and capuchin from Cube Animals, and the two door sounds.
- Which mobs are met most wasn't checked (spawn weights weren't read), so "most-met first" inside each group is still open.

### u5. Whether the shader pack reads material maps
**No, not as the pack ships it.** Complementary Unbound's `RP_MODE` defaults to 1, "Integrated PBR+"
(`shaders/lib/common.glsl:16`). Only modes 2 (seuspbr) and 3 (labPBR) turn on `CUSTOM_PBR` and read normal and specular
maps (`common.glsl:405-408`), and both say "RP required".
- The pack may not change its settings (build.gradle: "Never copied into the pack or changed, settings included"), so we
  can't switch it on for players.
- Integrated PBR+ picks its materials by block name from `block.properties`, which lists vanilla's blocks only (no
  `jaymos` entry). So our own blocks get its default treatment.
- We ship no `_n` or `_s` maps (the one `_s.png` is an Effekseer texture).
- **So patch 5's "try material maps" doesn't work as written.** Metal, wet stone and glass would have to be told apart
  in the textures themselves.

### u6. The text-search counts, re-counted on master `ab92c6a25f`

| Count | Plan | Now | Reading through |
|---|---|---|---|
| All-caps strings | 45 | **102** whole-string all-caps values in the lang files | About 38 are labels: belt ADD, REMOVE, SHOW, HIDE; MENU; STAGE; PERFECT and PERFECT SEAR!; 16 Rig readouts; 6 Wind; 2 Darktide; RAGE; RAIDERS; HIT COMBO; DETECTIVE and FORENSIC MODE; FIGHT!. Three are acronyms (HIP, OOC, HUD). 3 are drill calls (PUNCH! BLOCK! DODGE!). The rest (58) are shouts and speech: orcs, the symbiote, the Eternal Dragon, ki shouts. Java literals weren't counted. |
| Classes on vanilla voices | 114 of 165 | about 117 of 183 | u4 |
| `Button.builder` outside the generated widget | 14 | **15 calls in 11 files** | 4 add to vanilla screens and stay (`DeathScreenLimboMixin`, `SoundBrowserOptionsMixin`, `InBedChatScreenMixin`, Equestrian's tack button). 1 adds to MCA's talk screen (`TalkFirst`, the gift). 10 are on our own screens: `IllagerTalkScreen` 5, `CreatorTab` 2, `TalkScreen`, `CreatorBeard`, `BaublesScreen`. |
| Files using `fillGradient` | 20 | **22** | **None fills a panel.** 6 draw the 1-pixel sides of the gold frame (`IllagerTalkScreen`, `TopicWheel`, `TypedLine`, `StorySceneScreen`, `McaButtonColumnMixin`, `McaDialogueBoxMixin`). Two are skies (`LifeStoryScreen`, `TravelScreen`), three are Kitchen's fire glow, one is the colour picker's strip, and 10 are vignettes and washes. Patch 4's "goes from panels" has nothing to remove. |
| Files calling `Shakes.` | 235 | **249** (plus 23 calling `ScreenShake.`) | not read one by one |

### u7. Rulings missed from Decisions.md
Searched all 1,395 lines by these words: title, panorama, font, caps, toast, gradient, shake, kick, hit-stop, poise,
spark, voice, sound, shader, low-end, default, music. Missed by the plan or bearing on it:
- **2026-11-27, newcomer defaults:** "all new players should start with lowend on and texture look vanilla". This is in
  the code only (`client/NewPlayerDefaults.java:10`), not in Decisions.md. Added now. It overrides 2026-11-26's "Reason
  look pack on by default" for new installs. The plan didn't say the two clash.
- **2026-11-26:** Cutout Leaves on by default (the Fast preset and low-end mode keep it). Part of what a newcomer sees.
- **2026-11-15:** Andy wants Explosion Overhaul's screen shake (`ScreenShakeExplosionMixin`). Patch 2 mustn't drop it.
- **2026-11-29:** a parry hits harder by material, and every blocking weapon sparks or splinters (`ParryImpact`,
  `ClashFx`). These are hit-weight systems the plan's list left out.
- **2026-11-29/30, hidden poise:** 3, 5 for the undead, 10 for mutants, 30 for golems and machines, 0 for skeletons and
  baby zombies. The plan leaves poise alone, which agrees.
- **2026-12-01, Visceral pick:** "the camera kick backs off on armour" (`combat/HitShare.java`). In the code only. Added.
- **2026-12-03:** "no more spark visible from the player's attacks inside their own fov". The clash and metal sparks
  "can stay", and the sweep arc "needs to stay" (`combat/OwnSparks.java`). In the code only. Added.
- **2026-11-18:** Andy is doing the voices himself (Google TTS tool, #1780). That bears on patch 7.
- **2026-11-21:** fight music, from Medieval Music's war tracks, only in real fights, and fading about 8 s after the last
  blow. That bears on patch 7's mix.
- **2026-11-13** (Claude's call, unconfirmed): light bending uses the game's own post effect whether shaders are on or off.
- `docs/` now has 172 files. Only Decisions.md was searched in full, so a ruling written only in another doc could still be
  missed.

### f3. The hit-weight systems, listed, and how to condense them
What a landed melee blow can set off today:

| System | Where | In combat mode | Outside it |
|---|---|---|---|
| Combo Clash hold | jar `CombatManager.holdStill` | 1-6 ticks (u3); the target is held and its knockback kept back | - |
| Combo Clash swing slow-down | jar `AnimState.hitstop` | the attacker's swing at 0.3 speed for the same ticks | - |
| Combo Clash body shake | jar `HitFeel`; ours `HitFeelMixin` | 60% of its own, at least 2 ticks | - |
| Combo Clash camera kick | jar `ClientCombat.kick`; ours `HitFeelMixin`, `HitShare` | 55%, less on armour | - |
| `HitStop` | `core/HitStop.java:79-84` | **also fires**: nothing checks for combat mode | player melee, at least 7 damage taken, attack speed at or under 1.3: 2-4 ticks. Also called by Bash, Shove, ParryImpact and the Rig |
| `Impacts` hit shake | `core/Impacts.java:119-144` | **also fires** | every hit: taken 0.1 a damage point (0.15-3.5), dealt 0.05 (0.1-2.0), and bystanders near a big attacker |
| `Shakes` / `ScreenShake` | `core/Shakes.java`, `client/ScreenShake.java` | powers, explosions, and the hurt bob (`ScreenShakeMixin`) | same |
| `HitReactions` flinch and shove | `core/HitReactions.java` (from `Wounds`) | yes | yes |
| `MobHurtStances`, `StaggerPose` | client | yes | yes |
| Sparks: `ClashFx`, `MetalHits`, `OwnSparks` | combat | yes | yes |
| Hit sound | `ComboClashCompat.hitVolume`/`hitPitch` in combat mode; wounds sounds | by weight | vanilla and wound sounds |

**Doubles found in the code (not yet seen in game):**
1. In combat mode, a slow weapon that deals 7 or more gets **two holds**, Combo Clash's and `HitStop`'s. Both start on
   the same tick, so they overlap rather than add, but each holds the knockback its own way.
2. In combat mode the attacker's camera gets **Combo Clash's kick and `Impacts`' dealt shake** for the same blow. A struck
   player gets the kick, `Impacts`' taken shake and the hurt-bob shake.
3. The unheld 4th blow's hold differs on server and client (u3).
4. The gap: a plain sword (1.6 swings a second) outside combat mode has no hold. Andy said yes to a 1-tick pause
   (question 5).

**How to condense (a suggestion for patch 2; nothing built):** one number per blow, its weight from 0 to 1, worked out
once on the server where the blow lands. `ComboClashCompat.weight()` already does this for the hit sound. Each effect
reads it:
- **One hold.** `HitStop` stands down for blows Combo Clash holds. Outside combat mode every player melee blow gets 1 tick,
  and heavies 2-4 as now. The unheld 4th blow's server hold drops to the 2 ticks clients see.
- **One camera response per blow.** In combat mode, Combo Clash's kick is it and `Impacts` skips the dealt and taken shake
  for that blow. Outside it, `Impacts` is it. Explosions, powers and footsteps keep their `Shakes`.
- **One body response.** `HitReactions` strength, Combo Clash's body shake and `StaggerPose`'s reel all scale by the same
  weight.
- **Leave alone:** damage, poise, parry windows, tells, Combo Clash's jar, and the 249 `Shakes` callers (they're powers'
  own and already go through one client).

### f5. The font
Weak point 5 is out of date: the repo now has one typeface, **Caveat** (OFL 1.1, `docs/licenses/Caveat-OFL-1.1.txt`), as
Kingdoms' `font/hand.json`. It's used for the place names in place films (`client/films/PlaceIntroClient.java:114`). Our
screens still use Minecraft's font. Andy ruled on 2026-12-06: "title typeface after three samples". The way to add one is
the same as Caveat's: a `ttf` provider in a font file and an OFL font, used only for screen titles and title cards.
Three OFL candidates to show in our frame are Cinzel, IM Fell English and Pirata One. Their licences need checking before
any is shipped.

### Proposed follow-up tasks (not built here)
1. **title-screen-own** (f2, steps 1-4 above). Powers client and `ports/dynamicwaters`. **Built 2026-12-07** (branch `ccr-c59ee1b1-1pk97r`): the river
   moved to vanilla's panorama in the port (not copied, which would have added 10 MB), `PanoramaMixin` gone, both title
   settings off by default. Existing installs keep their config. Step 2's own picture waits on patch 1.
2. **hit-weight-one-rule** (f3). Patch 2, with the doubles 1-3 fixed and the 1-tick pause from question 5.
   **Built 2026-12-07** (branch `ccr-c59ee1b1-1pk97r`), doubles 1-4: `HitStop` stands down for blows Combo Clash lands
   (`ComboClashCompat.landingOn`) and holds every other melee blow of a player's 1 tick (`PLAIN_TICKS`), heavies 2-4 as
   before; `Impacts` skips its dealt and taken shakes for a Combo Clash blow; the unheld 4th blow's server hold is cut to
   the 2 ticks clients are told (`ComboClashCompat.holdTicks`, `CombatManagerMixin`). **Not built:** "one body response"
   (`HitReactions`, Combo Clash's body shake and `StaggerPose` on one weight), which needs seeing in game to tune.
3. **missing-sounds**: Cube Animals' marmot, elephant and capuchin, and Macaw's shoji and garage doors (u1).
   **Built 2026-12-07:** each mod registers an id its own `sounds.json` doesn't define (`marmot_sound` against
   `marmot_sound1`, `shoji` against `block.shoji`, and so on). Powers' resources define the five ids, on each mod's own
   files (`assets/cubeanimals/sounds.json`, `assets/mcwdoors/sounds.json`).
4. **voices-ravager-split** (f4, suggestion 1), after Andy listens to five of them.
5. **patch-5-materials**: rewrite the shine step without material maps (u5). **Done 2026-12-07** (patch 5 above).
6. **patch-4-counts**: aim the sentence-case and button work at the lists in u6, and drop the gradient step. **Done
   2026-12-07** (patch 4 above).

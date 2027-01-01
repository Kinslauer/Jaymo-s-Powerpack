---
type: handoff
topic: films
updated: 2026-12-31
---
# Film handoff: fights in the real game

**This vault note is the one to read and to update.** The copy in `farwatch-film/` only points here.

Written 2026-12-31, for agents making more scenes of **The Retaking**. The commands are for Andy's Windows PC, where all of it was made; Andy also wants to film on the Steam Deck, see "On the Steam Deck".
It covers real game footage only. For drawn scenes read [[Film handoff - drawn scenes]]; for falls and throws read [[Film handoff - ragdolls]].
Read `LESSONS.md` before any scene, and add every new note from Andy to it.

## Where things stand

- The method below works. The Arsenal against the Skeleton Lord (first person) is the test scene. The third cut is `retaking/fight-first-person-3.mp4` (about 45 s, 720p), sent to Andy on 2026-12-31, **not approved yet**. It joins five takes: `open5b`, `rain7c`, `rain8c`, `dam6`, `end6` (`retaking/cut3.sh`, its parts in `cut3.segs`). What we learned making it: "The Skeleton Lord refilm" below.
- Working on film: rift katana, sheathed katana (iai) with the first cut from the scabbard, rift steps out and back in, sword parry, storing blows on the rift arms and giving them back, crescent sweep, both void flintlocks firing, thrown blades (Barrage), chains and drag, cannons.
- **The Hind's Men** (Darktide, 14 shots, written for the Deck): ready to try, never run. Start at [[Film handoff - Hinds Men on the Deck]].
- Web Slinger village fight: `town13` is **rejected** (not trackable). The board `farwatch-film/boards/web-slinger.html` (35 s) is **approved** (Andy, 2026-12-31: "The story board looks good"), with two changes of his in it: Axe and Crossbow are webbed to the ground after the slam (needs PR #4608, `WebDown`, in the film copy's Powers and Kitchen), and his Spider-Sense counters both Axe's first swing, before the launcher, and the Captain's. In the game: the bolts flash (`WebSenseCue.CUE`), a dodge within 10 ticks slips the blow, then right click within 30 ticks (`WebCounter`) strikes back. He must be ascended and have feathers. The game picks one of nine counters at random; the board wants the heel kick (`HEEL_KICK`) for Axe and the web to the eyes, jabs and cross (`BLIND_JABS`) for the Captain. **First full cut, 2027-01-01:** all eight shots filmed and joined, `farwatch-film/web-slinger/village-fight-1.mp4` on the PC (29 s, 720p, no sound yet), sent to Andy, **not approved yet**. How it was made: "Web Slinger on the Steam Deck" below.

### Web Slinger on the Steam Deck

All eight shots were refilmed on the night of 2026-12-31 to 2027-01-01, because Andy saw that the body clipped and a Cordon patrol walked in ("i think you shoulkd reset the scene, with the few fixes"). The older T3 takes are kept in `game/film/keep-t3-2026-12-31/`.

- **Where things are** (Deck, `/home/deck/farwatch-film/`): the chosen takes `game/film/keep-chosen/1.mp4` to `8.mp4`, the cut `game/film/cut2.mp4`, every take `game/film/takesS/tN.{mp4,log,jpg}`, the driver `rig/orders/BoardFilm.java`.
- **Scripts:** `rig/all8.sh SHOTS` waits for the world, prepares it and films; `rig/take1.sh SHOTS` films only; `rig/join8.sh OUT SHOT:FILE:FROM:TO ...` trims and joins. Compile the driver with `rig/cls.sh` (it must say `ok`).
- Start: read `LESSONS.md`, take the turn with `rig/turn.sh`, start with `rig/go.sh` (about 4 minutes), then `rig/join.sh open`. Restart the game when it slows.
- Village set at `OX=938, OY=76, OZ=13`, golden sunset, Complementary Unbound. Same wide camera for 1 and 8.

| Shot | Take used, seconds kept | What it shows |
|---|---|---|
| 1 | t1, 0 to 3.8 | Slinger on the left roof, the three walk in |
| 2 | t1, 0 to 2.3 | Crossbow's eyes: the swing and the dive kick |
| 3 | t19, 0.5 to 6.8 | Sense flash, dodge, heel kick, pull, launcher, pull in the air, punch, kick |
| 4 | t4, 0.35 to 1.85 | Off Axe's head, the bolt passes under his feet, the web takes Crossbow up |
| 5 | t4, 0 to 2.3 | Crossbow's eyes: reeled in, punch, kick |
| 6 | t7, 0.3 to 3.3 | The slam, both strapped to the grass |
| 7 | t16, 0.6 to 6.2 | Sense flash, duck, web to the eyes and jabs, webs, haul, upside-down drop kick, zip kick in the air |
| 8 | t5, 0.5 to 4.9 | All three down, he looks, zips back to his roof |

**One fault a round** (Andy: "youre not fixing anything, check the handoff for how that session, fixed something every iteration"). See one fault, find why, change one thing, film, look.

| What we saw | Why | What changed | Checked |
|---|---|---|---|
| Axe in pieces at the waist, his arms through his head | Game bug in the vindicator's walk and bare arms | PR 4619, merged | Seen on film |
| Air blows missed | Thirst slowed him | Watered before every take | Seen on film |
| Storm over the set | Kingdoms' disasters move in whatever the weather says | `kingdom disaster clear` in `take-board.sh` | Seen on film |
| House burnt | Lightning and fire spread | Mended (1,251 blocks), fire spread off | Seen on film |
| His body see-through or missing | Game bug: a player who never made a villager look had no body drawn | PR 4624, merged | Seen on film: solid |
| A Cordon patrol joined in | Patrols hunt anyone with powers in the wild, by design | `onlyCast` removes anybody not in the cast | No patrol since |
| Yellow box round a chest | Kitchen's outline on things you can use | Hidden every tick, film only | Seen on film |
| Shot 4: bolt in his foot, web missed Crossbow | Bolt aimed at his body, and he faced the wrong way | Bolt fired earlier and lower, he faces Crossbow | `takes4/t4` |
| Shot 6: Crossbow lived and flew into the Captain | Too much health | 7 health | `takes6/t7` |
| Shot 8: slid off the roof | The zip overshoots | Steered to the ridge once he is above 5 blocks | `takes8/t5` |
| Shot 3 began with him limp | Left over from the last take | Limpness ended before every take | Seen on film |
| Shot 3: last air blows missed | One pull in the air leaves Axe 3 to 4 blocks off | Pull tapped again until Axe is within 1.9 blocks | `takes3/t19` |
| Shot 7: the picture jumped wide | Kingdoms sets its own field of view during film moves | The option is set to the rig's every tick | Seen on film |
| Shot 7: drop kick hit air, the Captain never moved | Game bug, two causes: the web's hold stopped the web's own pull, and the sixth web shot makes a cocoon that puts him back on his spot every tick. Found by logging him tick by tick, after a first fix that was only half of it | PR 4629 | `takes7/t11`: hauled 6.5 blocks in, kick lands |
| Shot 7: both flew out of the picture | The launch goes 9 blocks up | Camera pulls back and tilts up with them, shot 24 ticks longer | `takes7/t16` |
| Shot 7: the zip kick never started | The film camera had turned his eyes elsewhere when C was pressed | Eyes put on the Captain first | `takes7/t16`: 16 health to 3 |
| Shot 8: a speech bubble in the first frames | Left from the villager | Cut out | Gone in `cut2` |

**Film-only help in this cut** (tell Andy if asked what is real): every blow and every web move is the game's own. Helped along: water and healing, far more health for him, no damage while he dodges, Axe and the Captain held from swinging when it isn't their turn, Crossbow's lower health, no nets, patrols, storms or fire spread, his aim and the steer to the roof, the chest outline and his fade off.

**Before the next take** (Andy, 2027-01-01: the character "keeps taking damage and going down due to exposure to the elements, hunger and thirst"): in the film world run `gamerule jaymoskitchen:thirst false`, `gamerule jaymoskitchen:body_heat false` and `effect give @a minecraft:saturation infinite 0 true`. Read from the code, not run yet. Andy said "Stop for now" that night: wait for their go-ahead before filming, adding sound or merging PR 4629.

**Traps:** a stopped take leaves its log in the next one. The film copy's Powers and Kingdoms jars are patched with the fixes above (originals in `mods-bak/before-clipfix/`, patched classes and patcher in `mods-bak/patched-2027-01-01/`): replace them with a normal build once the fixes are released. The air kick only follows the punch with no gap. A tap of Yank is the drop kick only on a webbed foe.

**Open:** sound. A webbed foe is hardly thrown sideways by the zip kick, because the web's hold eats the throw: Andy hasn't said whether it should be. Andy said "one of them keeps netting me" and hasn't said who.

[PR #4608](https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/4608) supplies the strapping to the ground. Still a draft, 10 of 10 checks green. It touches the same lines of `WebRisingKick` as PR 4629.
- Not solved: see "Open problems".

## Rules you can't break

1. **One game at a time.** The computer has 16 GB and the film game takes most of it. Take your turn first (below). While you wait, read code and write your driver.
2. **Never touch Andy's own game** (the `Jaymos-Powers-Prism` instance or its saves). Everything runs in `farwatch-film/game`, world `film1`.
3. **Stop only programs you started, by their id.** Other sessions run Gradle, `llama-server` and python here. Leave them alone.
4. **Nothing from this folder goes into the repo**, above all the Fantasy Armor art and Minecraft's own files.
5. **Leave the main checkout alone** (`C:\Users\toopo\Jaymo-s-Powerpack`): another session's branch is out there. Read code with `git show origin/master:<path>`, or make your own worktree.
6. Finished films stay as they are.
7. Downloads need Andy's yes.
8. If a take shows a bug in the game, tell Andy. Don't hide it with film tricks: the film must match the game.

## What Andy wants from a fight

In Andy's words:
- "a realistic fight, simulated with all in game abilities like before" (all five kings get a full fight)
- "i dont think you were swinging in combat mode either"
- "remember the defense, you can block attacks, and switch grips"
- "arsenal also has other moves, be sure to showcase them ... the simple back dash everytime isnt going to cut it"
- "i watched as he teleported back to avoid an attack, but he walked back in instead of just teleporting again"
- "doesnt look like you used guard either, the footwork was great though"
- "the arsenal took a hit and got knocked way back outside of the rehearsed area"
- "the lord finally spawned his minions ... the arsenal should handle them with one of it's abilities, setting blades on one, the barrage mixed with rainstorm is a great way to deal damage to the lord and staying in the air avoids damage from the other mobs"
- "the void flintlocks should be dual wielded"
- "there are also skeleton lord corpses flying around for some reason"
- "The first person scenes show very thin arms, it should be just like it looks in game."
- "nO DIAMOND SWORDS, WE DONT HAVE THOSE ANYWHERE"

So, for every fight:
- List the power's **whole** move set from the code before writing anything, and use it. No way of dodging twice in a row.
- A defence has to be **seen**. Check the frame: a move that ran in the log can be invisible on screen.
- Let the boss use everything too, his called-up minions included, and give the hero an answer to it.
- Keep the fight inside the space you planned.
- Don't film it all from the side. Hold one side of the line for a scene. Most shots 5 to 8 seconds, a few long.

### The matchups

| King | Stranger | Note |
|---|---|---|
| Goblin King | no power, sword and shield | |
| Ogre King | Bio-built | |
| Skeleton Lord | Arsenal | whole fight first person, uncut, about 30 s; **taken, lord-fight** |
| Piglin King | Smoke | |
| Wither | Arcanist | falls before the ford, so the film ends on dawn |

About 7 minutes in all, 720p. Order of work: tests, then a storyboard of real stills for Andy to check, then the film.

## Quick start

All in Git Bash.

```bash
cd /c/Users/toopo/farwatch-film/rig
bash turn.sh who                 # FREE, or who has the game
bash turn.sh take my-scene       # YOURS, or TAKEN (then wait)
bash go.sh                       # run in the background; waits until no build runs and 4.8 GB is free
bash join.sh                     # says IN when the player is in the world; run again if NOT YET
bash cls.sh                      # compiles every order in rig/orders; says ok
bash turn.sh give my-scene       # when you're done
```

If somebody hands you a running game, skip `go.sh`. `go.sh` wipes `out.log` and the order folder, so never run it while a game is up.
To end the game, send the order `quit`.

Your own Gradle build leaves a daemon holding about 2 GB, and `go.sh` waits for it. Stop yours, by its id.

## How the rig works

A small mod in the film copy ("filmrig", source `rig/src/rig/Rig.java`) reads order files from `game/film/in/` and writes what happened to `game/film/out.log`.

**Write the file as `.tmp`, then `mv` it to `.txt`.** The rig reads half-written files.

```bash
cd /c/Users/toopo/farwatch-film/game/film
printf 'cmd time set night\nwait 20\nshot look\npos\n' > in/50-a.tmp && mv in/50-a.tmp in/50-a.txt
```

| Order | What it does |
|---|---|
| `wait N` | N ticks |
| `cmd ...` | a command, as an operator; the answer goes to `out.log` |
| `cam x y z tx ty tz` | camera standing at a point, looking at another |
| `path TICKS x,y,z,tx,ty,tz ...` | camera gliding through points, easing in and out |
| `on ENTITY dx dy dz` | camera riding along with the nearest of that kind (`on me` for the player) |
| `camoff` | back to the player's eyes |
| `view first` / `view third` | which side of the player |
| `track ENTITY HEIGHT` / `track off` | the player's own look follows a foe |
| `face x y z`, `fov N` | turn the player; the lens (0 is the game's own) |
| `hud hands` / `hud off` / `hud on` | only the hands / nothing / everything |
| `key NAME down` / `up` / `tap` | one of the game's keys; `keys WORD` lists their names |
| `near R`, `pos` | what's around; where the player is |
| `shot NAME`, `rec NAME`, `stop` | a still; start and stop filming |
| `java NAME args` | runs one of our orders from `rig/orders/` |

`cam`, `path` and `on` give free cameras already. The pack also has Freecam, which Andy says you may use; I haven't used it for a shot.

### Useful orders in `rig/orders/`

- `Stop`: ends the last take's driver and lets go of every key. **Run it before every take** (`take.sh` does).
- `Clear`: takes away old Lords, their skeletons, bodies, thrown blades and dropped things. Add your king and its minions to the list inside.
- `Wipe`: the blood off the floor.
- `Lord x y z`: a fresh Skeleton Lord, asleep. Copy it for your king.
- `Plan x0 x1 z0 z1 y`: a floor plan as text. Run it before you place anybody.
- `Rack :katana.iron`: what the Arsenal's rift gives; also takes diamond, gold and wooden blades out of the thrown ones.
- `Train MIGHT=14 FINESSE=20 ...`: attribute points, spent by the game's own rule.
- `ArmsBack`: gave the player their hands back before the Kingdoms fix; not needed any more.
- `Mode`: combat mode on. `Met RIGHT UP AHEAD [parry]`: plays the Arsenal guard's "blow met here" with no foe needed. `Smite`: a husk in front that hits you; `Smite off`.
- `AskArm`, `AskHands void_flintlock`: whether MCA draws the arms; puts a pistol in each hand.
- `Bright 1`, `NoBox`, `Steady`, `Told`, `Holds`: brightness, no block outline, and story things that would hold the player.

`rig/dress2.txt` dresses the Arsenal stranger (power, level, rack, points, Weapon Forms). Run your version once after a fresh start.

## Storyboard first

Andy on `town13` (2026-12-31), which skipped this step: "That first film needs immense work, none of it is trackable." Measured in that take: the raider's view swung from 82 degrees up to 61 degrees down inside one shot, the Slinger got 15.7 blocks away, every second cut changed to another of five near-identical raiders, and the driver improvised the fight.

1. **Moving board.** Block the whole fight as plain figures on one timeline, with the real camera positions and lens, in real time. Example: `farwatch-film/boards/web-slinger.html` (figures `K`, shots `S`; open it in a browser). It logs how tall the hero is in each shot and how often he leaves the frame. Andy says yes or changes it here, where a change is cheap.
2. **Real stills.** One per shot, in the real place, from the board's camera positions. Andy checks those too.
3. **Film** it shot by shot to the board. The driver hits the board's marks; it doesn't improvise.

What makes a fight trackable:
- One clear action a shot, and who it happens to. Each shot starts from where the last one left everybody.
- Few foes, each told apart by shape (an axe, a crossbow, a banner), not by name.
- Open with a wide that shows where everybody is. End on the same wide.
- The camera stays on one side of the street. A raider's view looks along the line, and only from a raider who matters in that shot.
- The hero stays in frame and big enough to read. After a big hit, hold still for about a second.
- Clear ground: no planters, posts or awnings between the lens and the fight.
- Keep him above 40% health in head and body, or the game greys the picture (`HurtGrey`). Villagers' speech bubbles must be off or out of earshot.

## How to film a fight

### 1. Read the code first
For your power and your king, note every move, its key, how long it takes, when the blow lands and how long until it's ready again. Start at `docs/codemap/powers.md` and `docs/codemap/kingdoms.md`. Numbers from the code beat guessing from pictures.

The Skeleton Lord, as an example: 260 health; wakes at 8 blocks; slam takes 30 ticks and lands with 15 left; spell takes 19 and lands with about 10 left; calls skeletons at 75% and 40% health. My early takes stopped at 196 health, one point above the 195 where he calls them, so no minions ever came. **Work out how much damage your fight must do for each of the boss's phases to show.**

### 2. Write a driver, not a list of key presses
`rig/orders/Duel.java` is the pattern. It runs every client tick, reads what the boss is doing on the server (his own counters, such as `slamming` and `casting`) and presses **the game's own keys**. Copy it to a file of your own, such as `FightOgre.java`; don't edit somebody else's.

What's in it that you'll want:
- **Steps** (`step`, `t`, `to(...)`): each beat of the fight, and what ends it. Every beat also has a time limit, so a missed blow can't hang the take.
- **Evading comes before everything** (`evade`): it looks at the wind-up and answers in time. `room()` checks there is floor behind before stepping back; if not, he goes over the foe's head.
- **Way back in**: after stepping out, or if knocked more than 5.5 blocks off, he rifts in again. He never walks back.
- **Distance** (`space`): backs off a little when closer than 1.3 blocks. Without it the camera ends up inside the boss.
- **Look** (`level`): eases the view back to the boss's chest. Without it the camera stays pointed at the floor after a move from above.
- **`say(...)` at every beat**, with distance, both healths and what's in hand. The log tells you what failed long before the picture does.

### 3. Prepare the take
`rig/take.sh` is the Lord's take, start to finish. Copy it for your king. In order: stop the old driver, clear the hall, wipe blood, empty the pack, set health and effects, reset the power's waits (`powerdebug arsenal ready`), place the player and the boss, hide the interface but keep the hands, slow the game, film, stop.

The player has 60 health, resistance and healing so a take never dies. Knockback resistance is 0.5, so a hit still shows but doesn't throw them out of the hall.

### 4. Film at half speed
`/tick rate 10` while filming, then play at 2x. That gives real speed at 30 pictures a second even with shaders on. 700 ticks is about 71 seconds raw and 35 finished. One take needs about two minutes, so run it in the background.

```bash
bash take.sh duel8 > ../game/film/duel8.txt   # also makes a contact sheet, duel8.jpg
```

Anything timed in milliseconds instead of ticks (TaCZ's guns are) runs twice as fast in the finished film. Space those by game ticks yourself.

### 5. Look at it properly
1. The log: did every beat happen, and did it do damage?
2. A dense sheet of the whole take:
   ```bash
   ffmpeg -y -loglevel error -i duel8.mp4 -vf "fps=1.4,scale=400:-1,eq=gamma=1.3,tile=8x14" -frames:v 1 duel8s.jpg </dev/null
   ```
3. Close frames of each important beat (`-ss START`, `fps=5`, `tile=4x4`). A sheet hides missing hands, a boss clipping through the camera and guards nobody can see.

### 6. Finish it
- 2x: `setpts=PTS/2` at 30 fps. Dark halls: `eq=gamma=1.33:contrast=1.05`, about.
- **Join takes where a rift or a cannon flash fills the view** (`rig/purple.py TAKE` finds the rifts). Tell Andy where the joins are.
- Sound is built separately, because the game runs muted: `retaking/fightmix2.py` places the game's own sounds at each move. `onsets.py` finds the moments in the picture (red = a hit, purple = a rift, white = a blast). Run it with `PACKROOT` set to a full checkout of the repo; the old `packfiles/gatekeeper-checkout` is no longer complete.
- Watch it whole before sending. Send with SendUserFile, under 30 MB.

## The Skeleton Lord refilm: what was done, what went wrong, what fixed it

Andy asked for this record (2026-12-31). **Seen on film** means the fix was checked in a later take. **Not proven** means we only think so.

### What was done
- The fight was split into four parts, each with its own script: opening (`openf.txt`), rainstorm (`rain.txt`), sword of Damocles (`storm.txt`), ending (`endf.txt`). `rig/parts.sh N` films them one after another in one game; `rig/parts6.sh N` films whichever parts are in its list. One bad part no longer costs the whole fight.
- One driver plays all of them: `orders/Show.java`; `java Show STEP` jumps to a part.
- Outside cameras: `low()` (a skeleton's eye height, off to the side), `high()` (above the terrace), `over` (behind him).
- `retaking/cut3.sh TAKE:FROM:TO ...` joins the parts at 2x and builds the sound from the same list, so picture and sound can't drift apart.

### What went wrong, round by round
| What we saw | Why | What changed | Checked |
|---|---|---|---|
| Fell or was knocked off the terrace; once he died and every later part was spoiled | Big blows, and rift steps past the edge | Invisible walls round the terrace (`setup.txt`), knock-back limited (`steady`), no blow over 45 counts (`guard`) | Seen on film |
| After a death, parts filmed the "Who are you?" screen | The character had started a new life | Put the saved character file back; keep a copy before filming | Seen on film |
| Nothing could hurt him, so no parry | The restored file said "can't be hurt" | `java Mortal` before every take | Seen on film: parry logged in `open5b` |
| Rift up carried him over a skeleton, not high into the air | Footwork's F goes over any foe near the line he looks along | `line()` looks for a clear direction first | Better, not sure: about half the rain takes still miss. Film three or four |
| The minion camera never came on | The rig couldn't find a creature whose name has the mod's name in front | Fixed in `Rig.java` | Seen on film |
| Legs hidden against the black cave | No light where he hangs | Invisible light blocks up there, film world only | Seen on film |
| On fire in the air, flames over the legs | Something in the fight lit him | Put out every tick, film only | No flames in the later takes |
| Body see-through, head solid | Shoulder Surfing fades the player when it thinks he blocks its view, even when our camera is somewhere else | `adjust_transparency = false` in the film copy's `shouldersurfing-client.toml` | Seen on film |
| Legs still hidden | Rain Storm turns him head-down, and the skeleton stood right under him | `low()`: 4 to 6 blocks to the side with nothing between | Seen on film (`rain8c`): whole body shows, small and in dark armour |
| Sword of Damocles missed | It falls where you aimed and follows nobody | Hold the Lord there, then rift out | Seen on film |
| High camera stood behind the great sword or a pillar | It only checked one line | `high()` also checks lines around it | Seen on film in `dam6` only |
| The Lord died before the finishing blow (`end7`) | His health ran out to ordinary blows | Nothing yet: used `end6` | **Open** |
| His body filled the picture for single frames | He stood in the camera | Cut out. Sheets at 1 or 2 pictures a second missed them | Checked at 30 pictures a second |
| A goose honked in the cave | The game really played it | Left out in `mixlog.py` (`DROP`) | Out of the sound list |

### What didn't work
- One long take of the whole fight: something always spoiled it.
- Trusting a contact sheet at 1 picture a second. Look at every join at 12 or more.
- A camera in the real skeleton's eyes: it gets thrown about, killed, or stands right under him.
- Trusting the first take in a fresh game. It sometimes pulls a gun or no blade: film a spare.
- Dance Macabre: tried, never confirmed in the log, so it isn't in the film.

### Before the next fight, check
1. A copy of the character file is saved, and `java Mortal` is in the take script.
2. Walls round the stage, light where the action is, Shoulder Surfing's fade off.
3. One short take of **each** camera and each special move, looked at full size, before filming all parts.
4. The log names the move (`MOVE`, `PARRY`, `rain begins`). Never say a move is in the film because a key was pressed.
5. Same clothes in every part: compare the sleeves before cutting.
6. Three or four takes of anything in the air.
7. Every join looked at closely, and the sound list read for things that don't belong.
8. Tell Andy every film-only help used, and which camera isn't what was asked for.

### Film-only helps in this cut (never copy to the pack)
Extra health, blows over 45 and falls ignored, limited knock-back, invisible walls and lights, fire put out, tougher Lord and skeletons in the rain, a hidden helmet on the Lord, stray blinks off, the pack's clash and heavy-swing recordings laid in where the game has no real sound.

## Things that cost me time

- **The old driver keeps playing.** Take 7 started 14 blocks off because take 6's driver was still pressing keys during the set-up. `Stop` fixes it.
- **Combat mode doesn't start by itself** until a blow lands. The driver calls `FightModeClient.engage()`.
- **Iai** needs a one-handed katana, a Weapon Form learned (`/forms teach @s sheath_draw`) and then the grip switch, which sheathes it. I first told Andy the katana had no iai. That was wrong.
- **Weapon Forms are refused** without the attribute points: a katana needs Might 10, Finesse 16, Agility 4.
- **Linking a string**: click about every 9 ticks with a katana. Faster clicks break it.
- **Reach** (R) needs 160 ticks between pulls. In Far stance it brings the two void flintlocks. Arrow keys pick the stance; wait about 4 ticks before the next key.
- **Taking the second pistol** into the off hand: pick its slot, send the swap packet, then pick the first one's slot (`swap(m)` in the driver). Pressing the number and swap keys emptied both hands.
- **TaCZ won't fire from the mouse button** here, because it wants the window in front with the mouse caught. `shoot(m)` calls TaCZ's own shot.
- **F does something else in each stance.** Set the stance first (`key key.jaymospowers.arsenal_stance_close tap`, then 15 ticks) or no guard ever goes up. I lost several test runs to this.
- **The launcher waits while any session is building** (Gradle) or memory is short. If `film/out.log` stays empty, that's why; don't stop somebody else's build.
- **Each void flintlock holds one ball** outside Far stance. In Far it's never spent, but leaving Footwork ends the hang in the air.
- **The hang over the foe's head** lasts 30 ticks, needs a lock-on (`key.jaymospowers.lock_on`) and ends if you leave Footwork.
- **V tapped is Barrage, V held is Blade Storm.** The blades aim at the foe in the middle of the view, so look at him first.
- **Setting blades on one foe** is the Attendant Blades: Far stance, Sneak + F calls them, F at a foe sends them all until it falls. Read in the code (`ArsenalWing.java`), not filmed yet.
- **Never `/kill` a boss** between takes: it leaves a body.
- **Dress him again after every start** (`rig/setup.txt`), or the katana has no scabbard and the blows are weak. `roll.sh NAME` does it all: joins, dresses, checks the compile, films. `take.sh NAME` is for the takes after that, and `look.sh NAME` gives the log and a contact sheet.
- **Restart the game after 3 or 4 takes.** It drops from 30 pictures a second to 10.
- **A character who dies for good starts a new life** somewhere else, sometimes shackled in an ogre camp, and is pulled back there after every teleport. `java Unshackle` and `java Uncurse` undo it (both are in `setup.txt`). The new life also has other hair and clothes: `java Crop 1` keeps long hair out of the first-person view.
- **Wounds knock him out long before his health runs out**, and resistance doesn't help. For the film he has 500 health (parts take their toughness from it) and the driver heals his wounds every half second.
- **A pistol ball through a bare head kills any mob at once**, the Skeleton Lord too, however much health he has. For the film he wears a helmet, which doesn't show on him.
- **`/wounds heal` also refills health.** To heal only the wounds, note the health, heal, and set it back (`mend` in `Duel.java`).
- **What a pull brings is luck** until he is ascended: other weapons, burning blocks, the glass gauntlet. `java Pin weaponmod:katana.iron` ascends him and pins the katana.
- **F within a few ticks of a sword stroke throws the weapon** in Close stance. Wait about 10 ticks.
- **While guarding, keep stepping in to about 1.9 blocks.** Further out the Lord never swings, so there is nothing to parry.
- **The Lord's dead need floor to climb out of.** Near the terrace edge none may come, so the driver lets him call again until two are up.
- **A beaten foe is downed, not dead** (it lies there on 1 health). Finish it: aim at the body, sneak, hold attack.
- **Check a compile before a take.** Four takes ran on old code because the error was hidden; `roll.sh` stops now.
- **`cls.sh` compiles every file in `orders/`**, so one broken file stops everybody. Check that yours says ok.

## Testing a pose or a move in the film game

Used for the guns, prone and two-weapon work (branch `claude/twin-aim`), on a stone platform in the sky: y 199, x -1336 to -1328, z 1266 to 1284.

- **Build and start**: `ONLY=1 bash twintest.sh NAME build` with `RIG_NEED=4300 RIG_HEAP=4096M` (enough for tests; films want the defaults). Run it in the background; it's ready at "TEST DONE".
- **Keep the two set-ups apart**: `rig/setup.txt` dresses him for a fight in the hall, `rig/setup-test.txt` is the platform. Test takes once overwrote the first one.
- **Two pistols**: left click (`key.attack`) fires the left, right click (`key.use`) the right, from the keys themselves; `shoot(m)` isn't needed for a pair.
- **Scenes as text**: `relgen3.py` writes the orders, `reltest3.sh LETTERS` plays them and makes one picture sheet a scene. Look from above and from both sides: a gun through a leg can't be seen from the side.
- **`wait 5` after a `shot`** (pictures are saved late), and 70 to 90 ticks for a pose to settle.
- `java Dbg CLASS FIELD...` prints a class's live values; `java Lie belly|back|up`, `java Prone up|belly|back twin|one|none|long|as`, `java Empty GUN one|twin`, `java PressR` (TaCZ reads R from the raw key, so `key` can't press it), `java Strokes TICKS`, `java ClickEarly MS` (a click between ticks, as a real mouse's comes).
- **Mobs and hunger spoil tests**: `cmd gamerule minecraft:spawn_mobs false`, and `java Rise` between scenes (it feeds, waters and heals). A player who keeps falling over is thirsty.
- **Cameras outside the player**: `view third` then `cam`. `java CamAt` says where the camera really is. `java Watch TICKS` logs what each husk lost and each hand's kick.
- **Sword of Damocles** falls on the spot you aimed at, about 80 ticks after you let go, 6 blocks wide. It doesn't follow anybody, so hold the foe there or it misses.
- **Sound**: the Lord's plain staff swing has none in the game, and a parry or block plays only a stone footstep (`fight/Contact.java`). `java Ears` logs what would be heard, `mixlog.py` lays it in.

- **The move camera** (PR https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/4612, in the film copy) takes the view on showy moves. `Show.java` switches it off so our own cameras keep it.

## Open problems

1. **Solved: both pistols and your hands show in first person** (PR https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/4581, draft; the film copy already runs it). The hands were a real fault in the pack, not in the film copy: Kingdoms dropped the arm of any character with a villager look when First-person Model handed the view back. It needs `jaymos-kingdoms-0.28.2.jar` in `game/mods`, not 0.28.0. The purple and black wedge at each shot was our lead ball asking for a texture the game doesn't have; fixed in the same PR.
2. **Every take up to duel7 was filmed without hands.** Don't send Andy a first-person shot without them.
3. **The Arsenal's plain guard has its new look** (branch `claude/arsenal-void-hand`; the film copy runs it): with a weapon out, the off hand turns to void, goes to the blow and a rift swallows it; with a shield, the rift opens on its face. Only in the **Close** stance: in Footwork F is a rift step, in Far it orders blades, in Guard it raises the rift arms, which are still almost invisible.
4. **The blade spin works, but only with a non-relic blade**: Close stance, hold F, right click. Five other old moves and the style meter are still gone since the combat rebuild (`Picklists/Dante-Arsenal pick-list.md`). The spin and the crescent sweep aren't in the finished cut.
5. **Last hits**: `java Duel 11` films only the ending (the driver takes a step number to jump to after the iai). The finisher switches to an outside view, with floating dirt in the way, so the cut stops as he falls.

## On the Steam Deck

**Working as of 2026-12-31.** `farwatch-film` is copied to `/home/deck/farwatch-film` (~4.9 GB, skipping old videos/logs/teaser) and ported to Linux + AMD VAAPI:

- **Java & Prism:** `/home/deck/jaymos-server/jdk/bin/java` (Temurin 25.0.4.1) and Prism Flatpak at `/home/deck/.var/app/org.prismlauncher.PrismLauncher/data/PrismLauncher` (already had all 26.3 / LWJGL 3.4.3 / Fabric 0.20.1 Linux libraries, zero downloads needed).
- **Video encoding (`Rig.java`):** `-vaapi_device /dev/dri/renderD128 -vf format=nv12,hwupload -c:v h264_vaapi -qp 20` works cleanly on the Deck's AMD APU with zero errors.
- **Ported files:** `env.sh`, `rig/launch.py` (reads `/proc/meminfo`, checks `ps -eo args` for `org.gradle.appname`, `llama-server`, and `fabric-server-launch`), `rig/build.sh`, `rig/cls.sh`, `rig/go.sh` (`4608M` heap), `rig/join.sh`, `rig/turn.sh`, `rig/sheet.sh`.
- **Measured performance (`film1`, 1280×720):**
  - **Without shaders (`java Shade off`):** 10–28 FPS raw depending on mob count (`web1` hit 20.6 real FPS -> 41 FPS effective at `/tick rate 10` played at 2x; `web5` cleanly ran a full 7-shot Web Slinger → Symbiote fight in `take-web.sh` / `FightWeb.java`).
  - **With Complementary Unbound shaders:** ~10–12 FPS raw in a compact courtyard (`slinger5` hit 1,111 real pictures in 116 s at `/tick rate 5` -> 38 FPS effective at 4x, 16 MB final clip).
- **Native 3D Attacking-Mob POV & Outline Removal (`Rig.java`, `EntityHideMixin.java`, `PovHandMixin.java`, `IrisHandMixin.java`):**
  - `pov <nameOrType> <target> [fwd]` locks an interpolated eye-level camera onto any NPC (e.g., `archer1`/`archer2` pillagers, `raider1`–`raider3` vindicators), hides the NPC's entire body/clothing/armor via `EntityHideMixin`, turns `FirstPersonModel` off during `pov`, and logs per-frame state to `<name>_pov.csv`.
  - `PovHandMixin` + `IrisHandMixin` (bypassing `Camera.isDetached()` in `Iris`'s `HandRenderer.canRender` while `Rig.povWho != null`) render a **native shader-lit 3D charged Crossbow (with arrow)** for Pillager POVs and **3D Iron Axe** for Vindicator POVs directly through Minecraft's `FirstPersonHandsAndItemsRenderer` — zero 2D overlays (`PovDraw.java` retired per Andy's feedback).
  - `noglow on` clears `EntityRenderState.outlineColor = 0` at priority 3000 in `EntityHideMixin` (`extractEntity` + `submit`) and hides living-entity hover nametags via `NoNameMixin` (`LivingEntityRenderer.shouldShowName`), cleanly removing all red outlines and hover tags from cinematic shots.
  - **World-gen village site in `film1`:** `ctov:large/village_plains` main cobblestone street at `(902.5, 76, 80.5)` (scouted via `Scout.java`, staged via `TownSquad.java` with `setTarget(me)` so bandits don't wander off chasing villagers, filmed in `town13_real.mp4` at sunset `time set 12200` with 4 live Enemy Steps and 1,893 real frames).
  - **Real game bugs found & fixed (2026-12-31):**
    - **Fixed in draft PR #4591 (`fix/airfight-kitchen-enemy-step`, built into `film` mods as `jaymos-powers-0.41.74.jar` + `jaymos-kitchen-0.10.44.jar`):** `AirFight` + Jaymo's Kitchen ragdoll airborne `onGround` & `setSpeed` steering + `AirFight.markLaunched` on `WebLead`/`WebRisingKick`, enabling chained Enemy Steps off Kitchen-ragdolled launched mobs and Web-launched foes.
    - **Still open (`WebFistsClient.java`):** Webbed Fists gauntlet bands detach/clip through the MCA body when crouched/tight.
- **Watch out for:**
  - **Never film while the server runs**: `launch.py` blocks on `fabric-server-launch`. Ask Andy before stopping the server.
  - **Disk space:** ~14 GB free on `/home` after the copy; delete raw un-sped rehearsal `.mp4`s between takes.
  - **Kingdoms captive shackles:** if the player ever gets downed by hostiles during a test, `StoryHard` shackles them to a camp stake and teleports them back when they leave (`StoryHard.free(player, "film")` in `WebDress.java` clears it).
  - **Symbiote mid-fight bond:** set `WebMeeting.SEEN = true` and `WebSymbioteBond.setDormant(me, 0)` before maxing bond, and wait >10 ticks (`ARMOR_TOGGLE_GAP`) between `WebSymbiote.use(me, 1)` calls so Living Armor + tendrils come up cleanly without triggering the black-screen meeting cutscene.

`turn.sh` only knows about its own computer. The PC and the Deck can each run one game at the same time, but keep to one king per agent.

## Working side by side

- Pick one king and tell Andy which. Use your scene's name in `turn.sh` and on every file: `Fight<King>.java`, `take-<king>.sh`, `<king>1.mp4`.
- Shared, so change with care: `Rig.java`, `Clear.java`, `cls.sh`, `game/mods/`. Changing the mods affects everybody's takes.
- `game/mods/jaymos-powers-0.41.65.jar` is my own build from `C:\Users\toopo\jp-film-build` with the gun crash fix (PR https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/4580), both pistols and the void hand. `rig/filmbuild.sh` rebuilds it (about 3 minutes, in the background), `rig/swap.sh` puts it in and starts the game. Without the crash fix, the game crashes when a TaCZ gun is in hand.
- Keep your turn short: one take, then look at it with the game given back.
- Andy watches the game window while you film and sends notes as they come. Add them to `LESSONS.md` so the next agent has them.

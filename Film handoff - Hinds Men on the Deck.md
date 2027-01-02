---
type: handoff
topic: films
updated: 2027-01-01
---
# The Hind's Men: the real shoot, for the session on the Steam Deck

A Darktide cutscene. The drawn version is finished and Andy has it ("Looks great thanks", 2027-01-01). This is the same scene, ready to film in the real game.

**Where the films are (2027-01-01):** the newest real cut, `Hinds Men - real v4.mp4`, is in `Videos\Clips\Modpack Cinema\The Hinds Men`. The drawn film (`Hinds Men - drawn.mp4`, 2:21.8) and the older cuts v2 and v3 are in the same folder, v1 is in its `Old takes`; none are in the vault. Each film in `Modpack Cinema` has its own folder since 2027-01-01 (every old and new path: `Assets/film-hinds-men/modpack-cinema-moves-2027-01-01.txt`). New takes go in `The Hinds Men/New shots`. Drawn and real play side by side, shot by shot, at https://claude.ai/artifact/6wKqAmRKkAiZUC7WAa12Xq (private to Andy), where Andy marks what to fix in the game and what to refilm.

**Andy's ask (2027-01-01, 7:31 AM):** "put the rest on the vault so the session that can see the deck can grab it".

**Never run.** No order, camera or key press here has been near the game. `place.py` and `take-hind.sh` were only tried against a stand-in folder.

**Go-ahead:** Andy said yes to filming on the Deck on 2027-01-01, 7:40 AM, and has the server off for it. Read `LESSONS.md` and [[Film handoff]] first: they win wherever this note differs.

## What's here

Everything is in `Assets/film-hinds-men/`. All of it was written or drawn for this scene: nothing from the film folder, no Fantasy Armor art, none of Minecraft's own files.

| File | What it is |
|---|---|
| [[Hinds Men shot list]] | the 14 shots, what each needs, and what was left out and why |
| `drawn-frames.jpg` | one drawn frame for each shot, to match |
| `shots/` | the rig orders, one file a shot, plus `00-build-yard.txt` and `01-get-ready.txt` |
| `place.py` | turns the shot files into orders for the spot you pick |
| `take-hind.sh` | films one shot and makes its log and contact sheet |
| `FightHind.java.txt` | a small driver for L04 only, never compiled. It's a `.txt` so it can't break `cls.sh` |
| `hinds-men-sound.m4a` | the drawn film's whole sound mix, 2:21.8 |
| [[Hinds Men shot times and sound]] | when each drawn shot starts and ends, and how to lay the sound |
| `sound/` | the mix for the 89 s cut, its pieces and `lay-sound.py` |
| [[Hinds Men real and film-only]] | which moments are the game's and which are only the film's |

## Get it onto the Deck

From any checkout of the repo on the Deck, after a fetch:

```bash
git fetch origin vault-live
mkdir -p /home/deck/farwatch-film/rig/hind
git archive origin/vault-live Assets/film-hinds-men | tar -x --strip-components=2 -C /home/deck/farwatch-film/rig/hind
```

Or copy the folder from the vault by hand.

## Run it

1. Save a copy of the film character's file. L03 empties the pack and L08 turns the keeper into a shade.
2. Take the turn and start the game:
   ```bash
   cd /home/deck/farwatch-film/rig
   bash turn.sh take hind
   bash go.sh                # in the background, about 4 minutes
   bash join.sh open
   ```
3. Find a flat shore in `film1` with the sea to the north and nothing anyone wants to keep: the yard overwrites 19 by 24 blocks. Put its middle, at foot height, in place of `OX OY OZ`:
   ```bash
   cd hind && python3 place.py OX OY OZ placed
   ```
4. Build the yard, then get the player ready. Read `out.log` after each: every command must have been accepted.
   ```bash
   F=../../game/film
   cp placed/00-build-yard.txt $F/in/50-yard.tmp && mv $F/in/50-yard.tmp $F/in/50-yard.txt
   cp placed/01-get-ready.txt $F/in/51-ready.tmp && mv $F/in/51-ready.tmp $F/in/51-ready.txt
   ```
   The second one lists the key names. Check that `web_symbiote`, `ability_1` to `ability_3`, `ultimate` and `guard` are all there.
5. Film one shot and look at it before the next. It films at half speed and leaves `hind-L01-t1.mp4`, a log and a contact sheet in `game/film/`.
   ```bash
   bash take-hind.sh L01 1
   ```
6. Order: L01 to L07, restart the game, then L08, L09, L10a, L10b, L10c, L11, L12, L13 in one sitting, because the shade and the nine shadows carry over. L14 last.
7. Cut at double speed with `rig/join8.sh`. The sound fits the drawn film's lengths, so cut to those or lay it again.
8. Give the turn back: `bash turn.sh give hind`.

## Changed on 2027-01-01, before any filming

Worked out from the code and the numbers, not seen in the game yet:
- **Shot 10 is now three takes.** The Maelstrom stands 200 ticks; the old single take would have lost it after the third stroke.
- **He aims at the side of the bell** (L10, L14). The old aim passed under it, and a bell hit from below doesn't ring.
- **`place.py` moves everything but blocks by half a block**, because the drawn yard's blocks are centred on whole numbers and the game's aren't. Run it again if you placed the shots before this.

## Check these first, because I couldn't

- Whether `path` holds up the orders after it. If it does, the key presses come too late: send the keys from a second file.
- Whether a shade can ring the bell with a right click (L10), and whether the bell is within reach.
- Whether the men fall where they can be seen, and how long their bodies stay.
- L04 needs the driver, or somebody pressing F by hand as the captain swings: the guard only parries in its first 8 ticks. The other 13 shots don't need it.
- Brightness: the drawn film is lit more warmly than the game at night, so look at a still of L02 before filming the rest.

If a take shows a bug in the game, tell Andy. Don't hide it. Write what you find in this note.

## Filmed on 2027-01-01: where it stands

All 14 shots are filmed in the real game, and the **finished cut with sound** exists: `/home/deck/farwatch-film/game/film/hinds-men-v2.mp4` (87.87 s, 1280x720, 25.7 MB, -16 LUFS), sent to Andy on 2027-01-01. The silent rough cut `hinds-men-rough-v1.mp4` is kept beside it. Checked on still pictures only: every second picture of the whole cut, every picture round the joins. **Nobody has heard it yet.**

**To change it** (on the Deck, in `~/farwatch-film/rig/hind`, copies in `Assets/film-hinds-men/`): takes, trims, grade and pictures left out are in `build-cut.py`, which also writes `sound/cut.csv`; sound times are in `sound/cues.csv`. Then:

```
python3 build-cut.py ../../game/film/hinds-men-v3-silent.mp4
cd sound && bash ../low.sh python3 lay-sound.py ../../../game/film/hinds-men-v3.mp4 ../../../game/film/hinds-men-v3-silent.mp4
```

`sheet.sh` makes a sheet of stills with their times, `jumps.py` lists sudden changes of picture from ffmpeg's `signalstats`, `low.sh` runs a command so the server doesn't feel it. `sound/cues-v1.csv` and `cut-v1.csv` on the Deck are the tables before this round.

### What the finished cut changed

| Shot | Change |
|---|---|
| L01 | starts 2.3 raw seconds in: the keeper's speech line "I want a tree at my back" hung over him. 4.8 s now, not 6 |
| L05 | 4 pictures out: the interact key's gold outline round a fallen man |
| L07 | 3 pictures out: a cut head filled the lens |
| L10a | raw 1.0-14.4, not 0.2-13.6, so stroke 4 isn't on the last picture |
| L10b | 20 pictures out: the dome's wall washed the picture blue twice, and ink covered the lens |
| Sound | 26 cues moved to what the picture shows. The biggest: the parry 1.60 to 1.20, the falls 1.60 to 1.17. The strokes ran later than the order files said, more so with each one. The quiet music starts 1.17 s in, so it still ends as L04 begins |

### Still looks wrong (trimming can't fix it)

- L14: the keeper is small and mostly behind the post, so the tenth stroke hardly reads. Would need refilming.
- L02: the men bunch up in the gateway instead of walking through. Would need refilming; the walking test below shows how.
- L02, L06, L09, L10a, L10b, L12: the harpooner's harpoon reads as grey and red lumps, about one and a half times his height. It's the game's own model (`jaymoskingdoms:item/harpoon`, held at scale 2.722 since PR 3604; `storm_harpoon` uses it too, and `jaymospowers` `item/armory/harpoon` has its own copy). Andy (2027-01-01): "a new model for that is coming soon too". Don't make one; once it's in the game, refilm the shots where he shows.
- L01: he stands and turns, he doesn't walk.
- L04: the two stand still for about 3 s after the parry.
- L10: the men flash red about once a second in the dome, not on the strokes; no man is seen to fall at stroke 2, 4 or 8.
- L10a: the bell doesn't visibly swing at the strokes.
- L08: he turns shade one or two pictures before the ink hides it.
- L09: a hard white half ring with a black middle stands at the dome's foot for about a second.
- L11: the dome is gone from one picture to the next, then the water spreads.
- L12: something big, black, grey and red stands up out of one of the dead on the left. Not identified; perhaps the weapon he carried.

Spot: `-1532 72 -2232` in `film1`. `shots/` and `orders/` here are the corrected ones, as filmed.

### Walking test for page shots 2 (the beach) and 4 (the gateway, film shot L02) (2027-01-01, a test, not a take)

Andy's idea works: put something the drowned hunt behind the camera, and they walk up to the lens and past it. Seen in the game, in `film1`, at night. Clip: `Modpack Cinema/The Hinds Men/Tests and checks/Hinds Men - TEST drowned walk past the camera.mp4` on Andy's PC (beach, then gateway, 22 s, no sound). Raw takes on the Deck: `game/film/walk-i.mp4` and `walk-l.mp4`.

With the film game up and the ready orders run (`placed/01-get-ready.txt`), on the Deck in `~/farwatch-film/rig/hind`:

```
bash hcls.sh
bash send.sh steps 20 < shots/52-beach-steps.txt
bash walk.sh NAME 2 -17 -27 0.23 -3 hold=1 post=1 cx=0 bx=-3,3 cy=1.8 ty=0 tz=-26 ticks=290
bash walk.sh NAME 1 -9 -27 0.23 -3 hold=1 post=1 posty=0 cx=0 bx=-1,2 cy=0.9 ty=1.4 tx=0.3 ticks=300
```

The third line is the beach (page shot 2, camera outside the gate), the fourth the gateway (page shot 4, film shot L02). The numbers are bait z, camera z, start z, speed, depth. `walk.sh` films at half speed, so speed the take up twice, and prints when and where each man passed.

| Question | Answer |
|---|---|
| Up out of the water? | Yes, all nine, but only with `HindHunt`. Left to themselves 1 of 9 reached the gate in 20 s: a swimming drowned with a target on land hangs where he is. `HindHunt` pushes each one up to the shore in his own lane, then the game's own walk takes over |
| Both sides of the lens? | Yes. Beach: 4 left, 5 right. Gateway: both sides, eight past by the end of the take and the ninth just through the gate. It needs two baits and a hidden barrier post at the camera (`post=1`). With one bait most walk straight into the lens |
| Bunched in the gateway? | No. They came through over 6.5 s, mostly one at a time, twice two together |
| Bait at 10 or 20 blocks? | Both work. 10: gateway take, and a beach take with one bait. About 20: beach take (19) |
| Pace? | About 1.5 to 2.9 blocks a second from the water to the lens, at speed 0.23 |
| Night? | Needed. At noon, in the same set-up, 1 of 9 passed the camera in 13 s and the rest hung about at the water's edge |

What goes wrong with the bait: an invulnerable one isn't hunted at all, and one shut in by barriers isn't walked to. So it is a still, silent villager in the open, and `HindHunt` heals it every tick. Don't give it resistance: its health read NaN at the end of both takes near 20 blocks that had it. With a bait at x -3 the left-hand men pass the beach camera but then stop outside the gate (cause not found), so use `bx=-1,2` if they must go on through.

Before a real take:
- Let the sky settle. Right after a daytime take the first 4 s or so of the night take still showed a blue sky. The beach take has a grey sky and the gateway take a starry one; why is not known.
- `52-beach-steps.txt` turned the steep shore in front of the gate into steps (x -6 to 6, z -23 to -17). It changes how the beach looks in every shot that sees it. Look for it first: the game was closed without a forced save, so it may need laying again.
- Their wet footprints stay on the path; `HindBlood clear` takes them away (it's in the orders).
- The captain's and bosun's weapons here are the old ones, and the harpooner is bare-handed. Andy wants the drowned in various seafaring MCA outfits. Not tried.
- I checked still pictures and positions, not the moving clip by eye.

### Refilm list (2027-01-02, from Andy's notes on the side-by-side page)

Only with the server off. First put a build with these in the film game: PRs #4654, #4656, #4662, #4664 and #4666 (Powers, Kingdoms and Kitchen all changed), and check the film world still opens. New takes go beside the old ones; the finished films stay as they are. Shot numbers are the drawn film's.

| Shot | What to film | New in the game since the last take |
|---|---|---|
| 2 | The drowned up out of the water, with the walking test's beach line | The crew wear sailors', fishers', whalers' and pirates' clothes, wet and weedy. The bosun carries his own anchor, the harpooner the new whaling harpoon |
| 4 | The drowned through the gateway and past the lens, with the walking test's gateway line (film shot L02) | The same clothes and weapons |
| 5 | The captain's blow is a charged attack or the R slash, so it reads before the parry. The parry and riposte stay quick | The water katana is the new model |
| 9 | He dies for real, and the shade comes by itself. Don't pose it | The shade rises out of the pool in the drawn film's way (#4653). Nobody notices it past 3 blocks at night, so the men may lose him: that's right |
| 17 | The bodies fall with the game's own ragdolls, nobody laid in rows | Hats come off and roll (#4662): leave them in |
| Weapon shots | L06, L09, L10a, L10b, L12, where the harpooner shows | New harpoon, new katana |

Crescent and the dome changed a lot (#4664): Crescent winds up for half a second and its wave grows while held, and the dome is water to swim in. Any order file that times them needs its timings looked at again. Ask Andy before refilming shots that aren't in the table.

### Refilming (2027-01-01 evening, done)

**The newest cut is `Hinds Men - real v4.mp4`** (1:35, with sound): v3 with shot 5 filmed again, every other picture and time the same. **v3 is `Hinds Men - real v3.mp4`**, on Andy's PC in `Videos/Clips/Modpack Cinema/The Hinds Men`; the new takes are in its `New shots` folder at film speed, without sound. On the Deck they are `game/film/hinds-men-v3.mp4` and `hinds-men-v4.mp4`; build v4 with `build-cut-v4.py` and `sound-v4/`. v2 stays as it was. The side-by-side page plays v4 (`hinds-men-v4-seek.mp4`, a copy with a whole picture every 10, so it steps well).

Build in the film game: Powers 0.42.46, Kingdoms 0.28.87, Kitchen 0.10.62. The mods and world from before are in `keep-hind-0.42.40/` on the Deck. In `keep-hind-0.42.39/`, `film1` is the clean world without the lighthouse. Seen fixed in the game: the shade's white outline is gone with the shader on and off, the lighthouse beam is soft and fades, and he comes out of the charged cut's pose by himself.

Page numbers and film files. All takes are `game/film/hind-NAME-tN.mp4`, filmed at half speed:

| Page | File | State |
|---|---|---|
| 2 | `N02B-t1` | In v3. The lighthouse lit, its beam turning behind the men (Andy: "Yes, with the beam lit"). `N02L-t2` is the dark one, kept |
| 4 | `N04-t2` | In v3. A body fills the lens from about 15 s |
| 5 | `N05-t14` | In v4. The captain is knocked down, not killed, and stays down, so he can be the last stroke's man in 15 (Andy chose "Yes, refilm shot 5", 2027-01-01, 10:14 PM). `N05-t10` is in v3: he dies there |
| 7 (L06) | `N07-t2` | In v3 |
| 9 | `N09-t13` | In v3. The harpoon kills him, the shade rises by itself |
| 13 (L09) | `N13-t6` | In v3, under stars. Stop at 13.2 s, the dome blinks after that |
| 15 (L10a) | `N15a-t4` | In v3 |
| 15 (L10b) | `N15b-t6` | In v3. Ink strips still cross near the lens; the worst nine pictures are left out |
| 17 (L12) | `N17-t12` | In v3. No stall |

- **Old takes, with the white outline, by Andy's choice:** L10c (the end of 15) and L13 (19). Asked whether to refilm them, he chose "No, leave them as they are" (2027-01-01, 9:41 PM). Don't refilm them.
- **L08 (page 11) is left out of v3:** it has him alive again after he died in 9. Andy was told and hasn't said either way.

**Shot 5 in v4:** `N05-t14` from 0.666 s to 9.1327 s of the take, 127 pictures, none left out, gamma 1.4. In the film it runs 23.133 to 27.367: parry 24.000, quick cut 25.200, charged cut 26.100, flat on the ground 26.833. The sound of the fall moved to 3.62 s into the shot. Takes on the Deck: t13 is good too, but the captain lies half out of the picture; t14 has the camera ease back. t11 and t12 failed (below). At film speed on the PC: `New shots/Hinds Men - new shot 5, the captain knocked down.mp4`.

Known faults in v4, seen by going through the pictures (nobody has listened to the sound):
- **5:** after the quick cut the captain hops straight up. His sword stands upright in his hand while he lies there. He lies there only about half a second before 6 (drawn: about 1.7 s). The quick cut's arc doesn't visibly reach him.
- **2:** the men are already at the surface on the first picture.
- **4:** one man looks stuck on top of the wall at the right. The lighthouse is dark here and in 9.
- **7:** nobody is on screen for 1.8 s, and the pool looks like a flat black disc.
- **9:** he vanishes into ink in one picture as the harpoon hits, and the view jolts. Nearly still for the last 2.6 s.
- **13:** a black half circle with a hard white rim at the dome's foot for 0.9 s.
- **15:** the bell doesn't visibly swing. Stroke 4 has no visible effect. Dark ink bars flicker across the view from above (worst 60.10 to 60.47).
- **16:** the dome vanishes in one picture.
- **17:** looks washed out. The dead are gone again in 19.
- **21:** the bell is small and barely moves. The film stops without a fade.

What made takes fail, and the cure (all in the N files and orders):
- **The captain died in 5.** `FightHind parry 5 set 1.95 14,26,0`: a last number of 0 leaves his health alone, and as the charged cut lands the game's own knock-down (`Tripped.lay`, 200 ticks) puts him on his back.
- **No parry in 5** (t11): the map-making (Chunky) was still running after the restart, 1 to 4 pictures a second. Wait for its "Task finished" line.
- **The captain walked up but never swung** (t12): he had killed the keeper in t11, and after coming back from a death no mob attacks a player until they press a movement key (`SpawnCalm`). Tap forward and back once.
- **He survived the harpoon in 9** (t8, t10, t11). Powers' last hold (`LastHold`): the first killing blow leaves him on one health, then no attack lands for 60 ticks, and it comes back after 600 ticks without damage. `HindThrow` marks it as spent before the throw.
- **A hunter stood in the lens in 17** (t11). `HindCast` keeps strangers out of the yard, but it goes off at every restart. Every N file now turns it on.
- **Spectator mode makes him invisible**, and `join.sh` leaves him in it: `gamemode survival` first. `HindFx` prints `FXCHECK` with his invisibility and effects just before each take.
- **He walked off sideways in 9** (t12), the first take after a restart: the shoulder camera was still on and nudged him. He is faced again after `HindView`.
- **The beam stays hidden after `HindBeam off`** until the lamp next changes: `HindBeam on`, time 6000, 160 ticks, time 13500, 260 ticks, then 18000.

Changes to the film world: steps in the beach, a lighthouse by the game's own builder at x -1518 z -2297, four firefly bushes by the yard removed. Andy hasn't confirmed the lighthouse.

Before every take (the N files do this):
- `effect clear @p` last, just before `hud off`. Invisibility fades him and puts out the shade's eyes. Lasting resistance from another shot stops him dying in 9.
- `kingdom disaster clear`. Kingdoms moves its own storms, and `weather clear` does nothing to them.
- Clear stray water off the path in 5. In two takes without it the captain hit him unparried; the next take with it worked. Not proved to be the cause.
- After a restart: `chunky cancel` and `confirm`, `HindBeam off`, then wait for the map to settle. Straight after a restart a take had 39 real pictures out of 408.
- Check each take for stalls: `ffmpeg -i TAKE -vf freezedetect=n=0.0003:d=0.45 -f null -`. Stills a second apart don't show one.

The game stops itself when the Deck's memory runs short, once after 46 minutes. Restart it before a long session and watch `game/film/mem.log`.

Seen in the game, for whoever fixes things: the keeper climbs at dusk and has the lamp lit within about 9 s; no lighthouse rises by itself in this world; the shade's eyes go out for under a second after a hit; the drowned and the shade burn from 23500; the dropped sword shows a yellow pick-up box for a moment.

### Faults, one at a time

| Fault | Why | Changed |
|---|---|---|
| Game died when ssh closed | the Deck ends a login's programs | start it with `systemd-run --user --unit=hindfilm` |
| Kit scripts broke | Windows line ends | strip them on the Deck |
| Keeper lying down | fainted: 157,422 ticks without sleep | `HindUp` before every shot |
| Only 10 real pictures a second | the away-from-keyboard frame limit | `HindAwake` |
| Keeper missing or turned (L03) | the Shoulder Surfing mod | its config, and `HindView` |
| Captain wouldn't strike (L04) | he lost interest after about 2 s; cause not found | `FightHind parry 5 set` holds his target |
| Last take's remains in frame | cut halves and bits aren't corpses | `HindClear` takes them too |
| L07 lens in the ground | the beach behind the gate is a block higher | dug away for the shot, then put back |
| Back to camera, head cut off (L08) | he was faced too soon after the jump | faced again once the camera is set; frame raised |
| L09 dome without its motes | particles stop at 32 blocks | camera moved in, fov 62 |
| Bell hidden behind his head (L10a) | camera behind him | camera in front, low |
| Speech bubble in L10c | the keeper's daily thought of home | `HindHush` |
| Bodies scattered (L12) | the Maelstrom's last wave throws them | nine laid in rows before rolling |
| Keeper behind the post (L14) | where he stood | moved into the gap |

After any Maelstrom shot wait 90 ticks, or the next hold ends the old dome instead of raising one.

### Film-only help used

Turfed beach, plants, palms removed; shader sky and brightness; strangers and stray mobs removed; no block outline; resistance, regeneration, saturation; rested and healed before every shot; weather, disasters, patrols, spawning, thirst, body heat and mob drops off; clock frozen; world tier Hearth; straw hat handed over each shot and taken off as he turns shade; web shooters off; men's health set, men held still or slowed, captain held on target; tale-book roll skipped; Flourish and waits topped up; the shade given by command, not by dying; kills in L10 by command in the keeper's name; the nine in L12 laid out by command; old blood and bodies cleaned between takes; speech bubbles hushed; plain third-person view; away frame limit off; the ultimate's own camera film skipped.

### Not like the drawing

No lighthouse, tiled roofs or body left lying in L08. The game's shade is black with pale edges, with no big glowing eyes in L08. L13 shows a ring, ink and motes, not strands from nine bodies. He held 15 shadows, not nine, because of retakes.

### Left changed in the film copy on the Deck

- `game/config/shouldersurfing-client.toml` (original in `keep-hind-before-2027-01-01/`)
- `game/config/jaymospowers-films.properties`, new, `films=none`: delete it to get power films back
- `game/shaderpacks/ComplementaryUnbound_r5.9.3.zip.txt`, new
- world `film1` and its character (backup in the same keep folder)

The game is closed and the turn was given back.

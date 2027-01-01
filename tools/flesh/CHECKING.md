# How the flesh work is checked

Written by the checker, who fixes nothing. The checker reports counts and the kind of fault, never the case.
Status: the protocol is set, and the reports and all three draws of the hidden fifth are drawn and sealed. The checker has filmed nothing yet.

## Andy's own reports
- **96 reports found**, in pull requests, the modlogs and the notes under `docs`. One report is one fault somebody saw (or,
  four times, something Andy asked to have checked or kept clean). 81 cite Andy, Jung or Dege; in the other 15 the
  pull request describes the fault and names nobody.
- **The brief's "about 48" is not a count I could reproduce.** 37 pull requests use the word "clipping". 26 of those are about
  a body or something on it; the other 11 are about sound, cameras, blood, worlds, or things still to be looked at. The rest
  of the 96 use other words: floating, sinking, snapping, coming apart.
- **48 are held back, 48 are open** (listed at the end). The lot used the operating system's random source, once.
  #4617 and #4619 were left out of the lot because the brief already names them, so they are open.
- The held list is sealed. SHA-256 of the sealed file, which holds a random salt:
  `1208a73ef85daa3481618d5e80b19dbd9bf6ebe7b18572bc1f66a0adbc5fca73`. It can be shown at the end that it never changed.
- **Limit:** the pull requests are public, so a worker could find held reports by searching. Please don't search for them.
  A fix should cover the whole class of body, gear and move, not the listed case.

## The old version
Master at `46549db825bea0d2d127a9520c7d1f860db083d6`, pinned before any film was made. Old and new are filmed with the same cases,
seeds, cameras and frame rate.

## What counts as a fault
Measured on the boxes the game drew (`tools/flesh/README.md`), at 20 frames a second. 1 px is 1/16 block, scaled with the body.

| Kind | Fault |
|---|---|
| Clipping | Two parts overlap over 0.5 px deeper than the same joint does at rest, for 2 frames running, where a camera can see it. Over 2 px counts from a single frame. Layers that flicker through each other count at any depth. |
| In the ground | Any part over 0.5 px under a solid surface for 2 frames running |
| Coming apart | A joint, or a worn or held piece, over 1 px further from its place than at rest |
| Sliding | A planted foot drifts over 1 px along the ground between landing and lifting |
| Jump | A joint turns over 40 degrees in one frame while the frames on both sides turn under 10, or a part shifts over 3 px at its joint |
| Hanging | The entity is on the ground but its body is drawn over 2 px higher above the floor than at rest, for 2 frames running; 4 frames if only the feet are up and the hips are no higher than straight legs hold them |
| Broken | Seen by eye: wrong way round, folded, stiff, a pose that never plays, or a part that vanishes from the screen |

- **Hanging was added 2027-01-01, before the checker filmed anything**, because a body in the air over its own feet is plainly visible and no other
  row caught it. It doesn't count while somebody or something holds the body up, or in a move whose name has one of the air words in
  `census.py` (`AIR`: jump, flip, fly and so on). The exemption goes by that list, not by case.
- **What "on the ground" means in the Hanging row (wording made clear 2027-01-01, no limit changed):** the game's on-ground flag is true, and the drawn
  entity is within 1 px of the floor or has stopped moving up or down. A body still dropping the last stretch to the floor is landing, not hanging. One
  that stops in the air is hanging. "The floor" is the highest floor under the entity's own footprint, not only under its middle.
- **Undrawn is not a fault of its own, but a film with it never passes as it is.** When a part that is there at rest is missing from some frames, nothing
  about it was measured. The checker looks at those frames. If the part is gone from the screen, it counts as broken. If it is on
  the screen and only missing from the dump, the case is "not measured" and is filmed again. Parts meant to go (cut off, or covered
  by clothes that hide them) are not missing. Cases left "not measured" are counted in the report and don't count as clean.
- These limits are frozen now. If one proves wrong, the change is made before the final check, written here with the reason, and
  applied to old and new alike.
- Overlap at rest is not a free pass: a rest pose that visibly clips is a fault too.
- **The measure is tested first.** It must find the known faults on old master, and faults the checker plants in
  copied dumps. If it misses one in ten or more, its clean results don't count.
- At least 30 films of each final round, drawn by lot, are also watched by eye. A fault the eye finds counts.

## The held fifth of the combinations
### First draw
Drawn 2027-01-01 from `tools/flesh/census.json` at commit `eefb4e8a9b`
(SHA-256 `0dc8db7b470ab8e5b357dc0d30f4960c5da90c4a50d040adbf42022b833b34bf`).

| | Cases |
|---|---|
| The census's reduced set | 11,161 |
| Left out before the lot | 200 |
| In the lot | 10,961 |
| **Held back** | **2,194** |
| Second lot, allowed by the census but not in its reduced set | 262 |

Seal, over both lots and a random salt: `ca2c2c6143b619136916b3f5a9f61635b8138564e2963ed22ee7d4866f99629c`.

- **Left out:** 168 cases of dog tricks or pet poses on animals other than wolves and cats (the code plays them only on those two), 29 of
  effects and thrown things, and 3 of bodies that draw nothing.
- **The lot:** cases were sorted into 347 groups by body, move, worn look, held item and the census's own reason, shuffled inside each group,
  and every fifth was taken from a random start. Two more were added so that every kind of body, worn look, weapon and move, and every
  dragon, is there. Held: 1,502 players, 330 people, 86 beasts, 98 dragons, 178 others.
- **A rule changed, before the checker filmed anything.** I had promised that every single move would be in both the held and the
  open part. Most moves have only one case in the list, so that can't be done. The promise now covers every kind, not every entry.
- **The second lot** is there because a worker who films the whole reduced set will have seen every held case. It holds 110 people,
  60 players, 60 beasts, 30 others and 2 dragons. Only 2 dragon cases turned up because the reduced set already has nearly all the census allows them.
- **If a worker films a held case by chance,** nobody is told. The checker notes it privately, skips it in the final sample and takes the next
  in the sealed order. The final report says how many were skipped.

### Second draw, for what the corrected census added
Drawn 2027-01-01 from commit `7c3134641d` (SHA-256 `ddab856946dd302c496a3801cb25dac14929e6e714970b3febc24c7a97359591`).
That census has 13,448 cases: 10,961 kept and 2,487 new.

| | Cases |
|---|---|
| New cases, all in the lot | 2,487 |
| **Held back** | **505** |
| Second lot: MCA's people and players in pairs the census allows but doesn't list | 80 |

Seal, over both lots and a new salt: `50b592044d18dcc4ed1d5a3351c7a6141b7b37283290c5d1ea9d399416004167`.

- The same method: 108 groups, every fifth from a random start, and 7 more so that every MCA body and every kind of look and move is there.
- Held: 193 players, 138 MCA people and MCA-look players, 118 from other mods, 43 of our own and vanilla beasts, 13 others. 213 of them
  wear two looks at once.
- Nothing from the first draw was put back. The 200 cases the census dropped are the same 200 left out of the first lot, so no held case was lost.
- One case is in both draws, because the census now lists a case from the first draw's second lot. It counts once.

### Third draw, for Vanilla+
Drawn 2027-01-01 from commit `17cbf35045` (SHA-256 `d923a41e536273da6062d075026d15355badd904afa2c4521066c018eb4ef1cf`).
That census has 14,303 cases: the 13,448 earlier ones, all kept, and 855 new.

| | Cases |
|---|---|
| New cases, all in the lot | 855 (850 of Vanilla+, 5 with Powers) |
| **Held back** | **173** (170 of Vanilla+, 3 with Powers) |
| Second lot: Vanilla+ combinations the census allows but doesn't list | 27 |

Seal, over both lots and a new salt: `7741a2d76d635b2eb535665f7e0ea70f1e914cc401cd7b01e1fa8ea0c48fe79d`.

- **This seal replaces an earlier one,** `fae1dbd133a6ec850f2dd5dc3d92f5401aafa5cbb57a7cfab4beb896f031abe2`, made the same day before any filming. That one had no
  second lot, so whoever filmed the whole Vanilla+ list would have seen every held Vanilla+ case. The 173 held cases and their order are the same in both.
  The earlier file is kept, so both seals can be shown at the end.
- The second lot has 16 for every 100 held, as in the second draw: 20 players and 7 other bodies.
- The same method: 104 groups, every fifth from a random start, and 2 more so that every kind of body, look and move is there.
- The Vanilla+ cases held are 136 players, 8 people, 15 beasts, 2 dragons and 9 others. 74 of them play a clip.
- 59 of the held cases use moves that are in the source but not in the Kitchen that Vanilla+ last shipped. They stay in, because old and new are both built from source.

### Fourth draw, for things fought with that aren't weapons by kind
Drawn 2027-01-01 from commit `dec9212e12` (SHA-256 `e3b0430f61450d19fe83eb0efcd91c5130604d89d97e425df085367c3242958e`).
That census has 14,718 cases: the 14,303 earlier ones, all kept, and 415 new.

| | Cases |
|---|---|
| New cases, all in the lot | 415 (372 with Powers, 43 of Vanilla+) |
| **Held back** | **88** (77 with Powers, 11 of Vanilla+) |
| Second lot: the same things in hands, looks or moves the census allows but doesn't list | 14 (12 with Powers, 2 of Vanilla+) |

Seal, over both lots and a new salt: `5961df23743d2dfbe2f642b58b4f4013e5caec5fc5043ca03811433985a8724c`.

- The same method: 37 groups, every fifth from a random start, and 5 more so that every kind of body and move and every way of fighting
  (thrown, flung, thrust, struck) is there.
- 80 of the 88 hold such a thing. 84 are of players, because the census gives these things almost only to players. The second lot has 4 other bodies.

### Clips nothing can play, and entries that are no moves
The census marks 836 player clips as ones no live code or data can play. The checker read how it decides this and agrees for the main pack:
the code that named most of them went with the old fight (#4118). The 425 second copies are all copies of such clips, so they count too.
Together they are in 2,984 cases.

**The rule, set before any filming:**
- A held case whose move is marked `unplayed`, or is a copy (`alias_of`) of one that is, is **skipped**, and the next in the sealed order is taken. Nobody
  can see it in play, so a fault there is not a fault in the game, and a clean result there would only flatter the score.
- This skips 605 of the 2,194 held cases in the first draw and 101 of its 262 in the second lot. It skips none in the later draws.
- **29 entries turned out to be no moves at all** and are marked `not_a_move`: numbers of ticks, and labels that only say what kind of body is down or
  how far it falls. The checker read the code and agrees. They are skipped the same way: 24 held cases and 6 in the second lots, all from the first three draws.
- **What is left to film:**

| Draw | Held | Left | Second lot | Left |
|---|---|---|---|---|
| First | 2,194 | 1,570 | 262 | 159 |
| Second | 505 | 501 | 80 | 79 |
| Third | 173 | 172 | 27 | 24 |
| Fourth | 88 | 88 | 14 | 14 |
| **Together** | **2,960** | **2,331** | **383** | **276** |

  These replace the earlier totals of 2,267 and 268. The seals are untouched: skipping takes nothing out of the sealed files.
- The mark is read again from the census at the frozen commit of each final round. If code can play a clip by then, its cases are back in, at
  their old place in the order.
- A held case that turns out to be impossible in the game is skipped the same way, and counted.
- Skipped cases are reported as skipped, never as clean.
- If a clip marked unplayed is seen in fresh play, the mark is wrong. The rule is then dropped and all its cases are back in.

### What is filmed at the end
- At least **400 cases**, each draw in its sealed order, with at least 80 MCA people and MCA-look players, 40 other people, 60 beasts (30 of them from
  other mods), 40 dragons, 40 with two looks at once and 60 from the second lots of the first two draws,
  and 25 from the fourth draw, 4 of them from its second lot. One case can fill several shares. Without shares, over half would be players.
  This replaces the 300 promised before the census grew.
- **On top of those 400, at least 60 Vanilla+ cases** from the third and fourth draws, in their sealed order, run with Kitchen and without Powers and Kingdoms. At least 5 come
  from the fourth draw, at least 25 play a clip, at least 10 are of bodies other than players, and **at least 15 come from the third draw's second lot**, the only part that stays unseen if the whole list is filmed. That makes at least 460 in all. They come on top so that the main pack loses none of its own.
  Vanilla+ is scored apart and has to pass by itself, so neither can hide the other. 60 cases with no fault mean that fewer than about 1 in 20 are faulty (95% sure).
- 400 cases with no fault mean that fewer than about 1 in 130 cases, in that mix, are faulty (95% sure). The report says how many were
  filmed and how many were not.
- If the census grows again, the new entries get their own draw. Nothing already drawn is put back.

### What the census still misses
The corrected census closed these gaps: MCA's people, other mods' animals, the 18 Far Shore beasts, impossible cases, copied clips, and two looks at once. Still open:
1. **Vanilla+ is in it now, but read from the main pack's Minecraft.** Vanilla+ runs 26.4 and installs Fresh Animations packs that move bodies
   by their own clips. Neither is in the census, so they have to be seen in the game.
2. **Three or more looks at once, and most pairs.** A full harness is a dozen pieces. Only hair, costume, metal and backpack are paired.
3. **The change from one move to the next.** Jumps between poses have to be looked for in fresh play and in the reports.
4. **The 3D hair models and how far MCA's genes stretch a body** are not in the repository. They have to be seen in the game.
5. **Young animals**, apart from MCA's children and our own young with their own model.

## The reserved views
`high_132` (yaw 132, elevation 26) and `low_-32` (yaw -32, elevation -17) are filmed only by the checker, only in a final round,
for old and new. A worker who has looked at them says so, and they are replaced. After a failed round they are
spent, and the checker picks two new ones that nobody is told.

## Fresh recordings of real play
- Made after the work is frozen at one commit, on that build, by Andy and friends playing as they like. Nothing is staged.
- At least 60 minutes over 3 sittings, including fighting, riding, towns, wild beasts and one dragon. Old
  recordings don't count.
- The game dumps what it draws around the player. The checker draws 60 stretches of 10 seconds by lot, from moments with a
  body in view, and measures and watches them all.
- This needs Andy and friends to play. Without them this part stays "not checked".

## Shoves
- The list of shoves that should only stagger is fixed beforehand from strength and body weight, before any final result is seen.
- 300 shoves by lot over bodies, directions, standing and walking, flat ground, slopes, stairs and beside walls.
- **Standing** means: never down on the way, on the feet within 3 seconds, and still standing 2 seconds later.
- A shove that sends someone off a drop of three blocks or more is not one that should only stagger: they are meant to go limp and
  tumble (Andy's ruling), and one who falls it standing up is a fault. Such cases are left out of the 300 and looked at apart.
- 60 hard blows are the control: bodies that can't fall are no pass.
- Made-up bodies are for finding faults and never count.

## Pass marks
| Check | Mark |
|---|---|
| Held combinations, both reserved views included | No clipping, ground, apart, sliding, jump, hanging or broken fault, and no case left "not measured". An exception passes only if Andy has accepted it by name. |
| Held reports | All 48 clean |
| Fresh play | No fault in the 60 stretches |
| Shoves that should stagger | At least 270 of 300 standing, and at least 8 in 10 in each of people, beasts and dragons. 279 or more makes it 95% sure that the true rate is 9 in 10. |
| Hard blows | At least 54 of 60 still go down |
| Blind picks | At least 36 of 40 for the new one |

Speed on the Steam Deck server and friends' games, and what guards stop and blows hit, are in the brief but are not measured
here. The lead must show them separately.

## Andy's blind picks
- **40 pairs**, each about 8 seconds, old beside new: same case, seed, camera, length, size and encoding.
- The checker draws the pairs by lot from held cases and fresh cases, over people, beasts, dragons, gear and shoves. Nobody swaps
  a pair for a better-looking one. A pair is dropped only if a film is broken, before Andy sees it, and is counted.
- Sides are shuffled for each pair. No labels, version numbers or telling file names. The key is sealed by hash first.
- Andy picks left, right or "can't tell". "Can't tell" counts as not picking the new one.
- 4 more pairs show the same film twice, to see whether one side is favoured. They are not scored.
- Each pair is picked once. Friends' picks are counted separately and never added to Andy's.

| Result | Chance by guessing | Likely true rate (95%) | Passes with a true rate of only 8 in 10 |
|---|---|---|---|
| 9 of 10 | 1 in 93 | 56% to 99.7% | 38% of the time |
| 18 of 20 | 1 in 5,000 | 68% to 99% | 21% |
| 27 of 30 | under 1 in 200,000 | 74% to 98% | 12% |
| 36 of 40 | under 1 in 10 million | 76% to 97% | 8% |

Ten pairs show that the new one is preferred, but not by how much. Use 40, in two sittings if Andy likes. 30 is the least that counts.

**Practice so far:** in round one Andy picked the new one in 5 of 5 pairs, all of them shoves. Guessing does that 1 time in 32. They were not drawn
by the checker, so they are practice and don't count towards the 40.

## Rounds and what is reported
- The lead names a frozen commit. The checker runs that build and no other.
- The held cases are split into three sealed batches. A round uses the next batch. When one passes, all
  batches are run on the same commit, and that is the final score. After three failed rounds a new lot is needed.
- The report gives, for old and new: cases run, cases with a fault, frames and deepest overlap by kind of fault, and what was not run.
  It splits them into people, beasts and dragons only where a group has at least 5 faulty cases.
- No case, film, body, gear or move is named, even when asked.

## The open reports
"Seen" is what was reported then, not what master does today; most have had a fix merged. Check each in the real game, with the
pack's resource packs on, from a dump and a film. Entries that start with a version are from the modlog and have no pull request here.

| Report | Kind | Body | Gear | Move | Seen | How to check it today |
|---|---|---|---|---|---|---|
| #138 | apart | player flying with Wind | a melee weapon | swing while cruising and hovering | torso twisted and the arms came off the shoulders, swing froze | swing each weapon family in cruise and hover; shoulder gap, arm motion through the whole swing |
| #223 | clip | players and villagers | Armory pauldrons, plates and skirts; wizard hats | crawl, flight, combos, meditation, mob swings | pieces stayed in the plain walk pose while the body moved, so they went through it | wear each set, run each named pose; piece against its own bone, depth in body |
| #268 | clip | MCA bodies | costumes | any move | costumes clipped and did not move with the body | wear each costume cut, walk, swing, crouch on thin, wide and female bodies |
| #279 | clip | Rig wearer | the Rig | any, with Fresh Animations | the Rig clipped through the body | wear the Rig, idle, walk, run, swing with Fresh Animations on |
| #420 | ground | illagers, skeletons, humanoid mobs | none | downed after a leg shot | head down, sticking out of the ground | leg-shoot then down each humanoid mob; body flat, nothing under the floor |
| #448 | clip | any humanoid | splints, bandages | any animation | the dressings stayed in the old pose and clipped while the limb moved | dress each limb, walk, swing, crouch, lie; dressing stays round its limb |
| kingdoms-0.7.322 | clip | draft horse | horse armour | stand, walk | the mane came through the armour | put barding on every horse build, walk and gallop; mane and forelock inside or hidden |
| #846, #858 | apart | a dragged animal or person | none | dragging a body | the body jumped every step and floated away from the hand | drag each body size, walk, turn, climb a step; grip point to drawn hand distance each frame |
| #863 | clip | player with Valor wings | Valor wings | at rest and unfurling | wings grew through the chest instead of the back | wings at rest, unfurl, fly, fold; roots on the back, no wing cube in the chest |
| #878 | clip | MCA bodies | leather trousers with no chest piece (under-armour doublet) | stand, walk | skin came through the under-armour and looked broken | leggings only, on thin, stout and female bodies; skin outside the doublet |
| #882 | jump | thrown bodies | none | dropping, tossing, throwing a carried body | it snapped into a flat sprawled pose as it left the arms | throw and drop each body; largest joint change in the frame of release |
| #983 | ground | deer and other modded animals | none | dying, lying dead | corpses lay with their bodies and legs in the ground | kill each modded animal on flat and sloped ground; depth under the surface at rest |
| #1420 | apart | boxers | wraps, cestus and other worn fist gear | punch, block, idle with Fresh Animations | the gear floated as blocks before the chest or face while the arms were elsewhere | each fist gear, each stance, jab, cross, hook, block; gear to hand distance |
| #1432 | clip | villager | costume or clothes | Better Combat swing | the clothes swung outside the body | villagers of each outfit swinging each weapon family; clothes layer and skin layer coincide |
| #1640 | jump | mobs killed or knocked down | none | dying, being knocked down | they popped up into the air before falling | kill and knock down each mob kind; rise of the hips in the first 5 ticks |
| #1875 | clip | stout MCA bodies | harness armour | stand, walk | harness did not fit the body and clipped | each harness on the widest, tallest, smallest and female bodies |
| #1943 | broken | carriage driver on his horse | none | put back in the saddle | lay flat across the horse | knock a driver off or put them to bed, let them be reseated; upright and seated |
| #2205 | apart | anaconda | none | moving over ground | segments sank into the ground and came apart | let it cross flat ground, steps and water, in all four map quarters; segment gaps and depth |
| #2311 | apart | player climbing on an Icy's horse | none | mounting | the climb ended above the saddle | mount every horse breed from each side; seat to saddle gap, jump at the hand-over |
| #2365 | apart | dead villager and humanoid mobs | cut boxes, linen, splints | lying dead | the cuts and bandages stood up beside the body | wound and dress each limb, kill, let lie, roll; dressing to limb distance |
| #2391 | clip | player | torn costume | walk, swing | skin came through the torn cloth | tear each costume to each stage, move; skin seen only where meant |
| #2407 | clip | player | harness plate over costumes | walk, swing | costume trim stood through spaulders, gauntlets and greaves | each metal harness piece over each costume cut |
| #2542 | broken | sheep and other animal corpses | none | rolling the body over | flipped end over end and stood on its head | roll each four-legged corpse both ways; turns about its length |
| #2622 | broken | grave gnawer and hunched GeckoLib mobs | none | downed, dead | sat up off the ground with arms reared | down and kill each GeckoLib mob; trunk and limbs on the ground |
| #2671 | jump | player | weapon or bare hands | dash out of a swing, swing out of a dash | the dash looked disjointed coming out of a swing | cancel each way at early, middle and late frames; pose change per frame, limbs on the body |
| #2687 | clip | NPCs | harness capes, cloaks, tabards | swimming, opening a chest | arms and legs came through the harness cloth | each cloth piece with swim, chest, run, sit and swing |
| #2747 | clip | hunter | hunter's leathers and blades | stand, walk | the bane blade hung through the leg into the ground | hunter with each blade, stand, walk, draw; blade in leg and ground |
| #2766 | clip | player and villagers | long 3D hair | turning | hair hung through shoulders and chest | long styles, turning in the creator and in the world |
| #2770 | clip | villager | harness hood over 3D hair | stand, look | hair and head came through the hood | each hair style under each hood and helmet |
| #2957 | clip | hunter | 3D hair | head dipping | hair cut through his face | long and fringed hair, look fully down, up and aside; hair in face |
| #3044 | apart | held fish | none | holding a caught fish | it floated instead of hanging in the hand | hold each fish kind, walk, turn; tail to hand distance |
| #3082 | ground | spider | none | dying from ordinary blows | seemed to go through the ground and left no body | kill spiders each way; body stays above ground |
| #3094 | clip | player | bandages under the nanite suit | crouching and moving | suit clipped with the bandages | bandage each limb, suit on, crouch, walk, swing |
| #3162 | broken | pillagers and illagers | none | losing an arm | severed arms did not come off the body rightly | sever each limb of each illager; count of arms on the body, stump and part |
| #3196 | ground | grave gnawer | none | brought low, running, attacking | sank into the ground when down, arms moved in stiff pairs | knock down, run, lunge, attack |
| #3200 | jump | spirit arms | none | blows | arms snapped to a pose and froze | each spirit's moves; pose change per frame |
| #3221 | jump | player (Vanilla+) | weapon or bare hands | combat stance after a swing or two | guard dropped and arms hung after the swing | ten swings in a row, then hold; stance returns smoothly |
| #3236, #3277 | apart | player executing a downed foe (Vanilla+) | axe and other weapons | execution | the arm swung empty while the weapon stayed by the hip | each finisher with each weapon family; grip to hand distance each frame |
| #3255 | jump | heaps of husk bodies | none | lying in a heap | bodies glitched, reshuffled and flew | heap ten bodies and stand still; movement after they settle |
| #3282 | broken | victim of an execution | none | stealth kill, standing finisher | stood stiff through every blow | each standing finisher; victim moves on each blow |
| #3339 | broken | player in third person | axe and other weapons | high, middle and low guard | only the plain block pose showed on every line | each weapon family, each guard line, F5 |
| #3882 | clip | player | long straight 3D hair | walk, stance, swing | hair went through the body | longest styles, walk, run, swing, lean, sit |
| #4052 | clip | MCA bodies | Immersive Armors sets | any | asked that every set fit and not clip | each Immersive set on thin, stout, female and child bodies, each pose |
| #4056 | broken | Notus and Boreas | none | sitting, crashed, gliding | stood stiff with wings spread instead of the pose | each pose at 10, 20 and 60 frames a second |
| #4240 | jump | corpses and ragdolls, butchered skeletons | none | dragging, letting go, dying | bodies flew all over and frames lay unnaturally flat | drag, whirl, let go, kill; speed and height after release |
| #4571 | clip | Z Fighter | long hair | walk, turn, swing | long hair clipped through back and shoulders | each Z Fighter hair, each form, run, fly, punch |
| #4617 | broken | Notus, Boreas, Zephyrus, Aetherion | folded wings | stand, walk, sit, land, fly | reared on their tails with wings crossed or upright; Zephyrus's folded wings still dip into the ground | each dragon, stand, walk, land on a slope, sit, sleep, fly; wing in body and ground |
| #4619 | apart | vindicators, pillagers, bare-fisted fighters | axe, bare fists | walk to a fight, swing | torso left behind the limbs, body split at the waist, fists through the head | each illager and bare-fisted fighter; waist gap, fist depth in head |

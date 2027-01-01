# How the flesh work is checked

Written by the checker, who fixes nothing. The checker reports counts and the kind of fault, never the case.
Status: the protocol is set, and the reports and the hidden fifth are drawn and sealed. The checker has filmed nothing yet.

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
| Broken | Seen by eye: wrong way round, folded, stiff, or a pose that never plays |

- These limits are frozen now. If one proves wrong, the change is made before the final check, written here with the reason, and
  applied to old and new alike.
- Overlap at rest is not a free pass: a rest pose that visibly clips is a fault too.
- **The measure is tested first.** It must find the known faults on old master, and faults the checker plants in
  copied dumps. If it misses one in ten or more, its clean results don't count.
- At least 30 films of each final round, drawn by lot, are also watched by eye. A fault the eye finds counts.

## The held fifth of the combinations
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
- **What is filmed at the end:** at least 300 cases in the sealed order, with at least 40 dragons, 60 beasts, 80 people who are not players, and
  60 from the second lot. Without those shares two thirds would be players. 300 cases with no fault mean that fewer than about
  1 in 100 cases, in that mix, are faulty (95% sure). The report says how many were filmed and how many were not.
- If the census grows, the new entries get their own lot. Nothing already drawn is put back.

### What the census misses or counts too often
1. **MCA's villager bodies are not in it.** The pack ships MCA and draws villagers and villager-bodied players with it, and several of Andy's
   reports are about those bodies. The census lists them as unknown because their model is not in this repository. Until they are in,
   a clean result says nothing about most townsfolk. The same goes for the animals of other mods in the pack.
2. **18 Far Shore beasts are marked as not living.** They are (`ShoreBeast` is a `PathfinderMob`), so they never get the walking,
   limp, falling or dying cases. They stayed in the lot with the moves they have.
3. **425 clips are counted twice.** Kingdoms and Powers hold identical copies under two names. 927 cases use a second copy. They stayed in,
   because the body or gear differs, but the count of moves is that much too high.
4. **1,272 moves are marked "unnamed": the census found no code that spells out their name.** 3,021 cases, over a quarter, use one. Many
   may have names built up in play, but some may never be played at all, and nobody has checked which.
5. **One worn look and one held item at a time.** 749 cases have both. Hair under a hood, a costume under harness and bandages
   under a suit, all in the open reports below, are not combined. The checker covers those only through his reports.
6. **Two thirds of the reduced set (7,498) are player forms.** Ordinary people have 1,650 and dragons 487.
7. **A case is one move, so the change from one move to the next is not in the list.** Jumps between poses have to be looked for in fresh play
   and in the reports.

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
- 60 hard blows are the control: bodies that can't fall are no pass.
- Made-up bodies are for finding faults and never count.

## Pass marks
| Check | Mark |
|---|---|
| Held combinations, both reserved views included | No clipping, ground, apart, sliding, jump or broken fault. An exception passes only if Andy has accepted it by name. |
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

# The Tinkerer on the roads: visits, his tower, his lab, and the trip to the future (plan)

Draft for Andy, 2026-12-03 (road traders thread). No code yet. Questions at the end, each with my recommended answer.

## 1. The ask, where it sits, and the plan

### Andy's words
- Root ask: "there should also be a chance the tinkerer spawns in the same way [as the road traders], doing any of his
  various activities ... riding or operating any of his future tech that he would also make available to you, in the
  workshop, either that players spawn in, or a higher tech lab underground in or near the toxic caves. Maybe he shows up
  past the second world tier".
- Picks: all 10 road activities; "C" (basics at his bench, big tech in a new Toxic Caves lab); "X" (from Wildlands)
  "and only if you have a chrono in the game who has defeated two or more echos. the tinkere will slowly and vaguely
  explain what the chrono is seeing."
- Answers, round 2: echoes that "shatter and fade, not kill" count; one qualifying Chrono brings him for "everyone, and the
  tinkerer will tell you why"; "randomly every 10-15. it should be rare."; the hints cover "all of it. you should have to do
  a quest surrounding it, involving being able to get to the future and back. when you arrive back and encounter him, you
  can interrogate almost and demand more than the vague lines and parables"; bench: hoverboard, bomb glider, Ki Cells, Rig
  parts; lab: Octo Core, pod parts and fuel, a mech, a drone, hazmat gear, "no car"; "anyone can buy, only tinkerer can deal
  in gadgets, the tinkerer player can give the gadgets away as they see fit"; the bench is "a workshop somewhere in the
  world" (card: fit out a Moog's Voyager build; card: the cartographer tower); the lab: "yes he always has a copy there,
  working cloning experimenting"; attacked: "follow lore".
- Answers, round 3: the quest is for "anyone who goes"; bring back "a book or clock or literally anything of seeming value";
  interrogation as a question menu with every answer approved first; "he can withhold more. until the very last world
  teir"; "one per world".

### Who it's for
Everyone on a server, once any Chrono there qualifies and the world has reached Wildlands. The quest is for anyone who
goes to the future with a Chrono (only a Chrono's Fast Forward gets you there and back: `Future.java:1-30`). Late game:
Wildlands is the third of five tiers (`WorldTiers.Tier`: Hearth, Borderlands, Wildlands, Dread, Legend), and the full
truth waits for Legend.

### Where it lives in the lore (Lore.md, live vault)
- "**Who the Tinkerer is** (Andy, 2026-11-11). The Mad Tinkerer is the only other Chrono user ... he **conquered his echo, and
  conquered death** ... wreaking havoc on events and warping the timeline ... his **echoes** reappear and act in his place,
  which is why he seems to be in several places at once." This is why a copy is always in the lab, and why a Chrono's
  broken echoes draw him out.
- "**How his echoes cheat death** ... The body falls like anyone's. A breath later one of his echoes steps out of the air where
  he fell ..." This is the combat outcome (Andy: "follow lore"); `TinkererEchoes` already does it.
- "**His androids and mechs** ... **The bug that turned Los Perrito's androids was his.** Nobody knew it was him, nobody knows
  now, and he will never tell you." The interrogation must never give this up (see the sceptic).
- "**The pods.** Nobody makes pods any more ... The drawings went with his big clock-machine when it vanished, and now he says
  he cannot remember how." Clashes with selling pod parts (see the sceptic). It also hands the quest its object: **the
  clock-machine**. His ruined workshop in the future is where it ended up.
- "**The Tinkerer's other work.** He built the pods and a great clock-machine that vanished, taking his drawings with it.
  Clockwork golems stir around his small stone labs in the wild ..."
- "**The Mad Tinkerer's operation.** The Tinkerer sets up workshops near towns and "rebuilds fighters"." A fixed tower is new,
  but fits "sets up workshops".
- "**The sick caves and who can stand them** ... The air there wastes anyone who breathes it." Why his lab is safe from
  visitors, and why he sells hazmat there.
- "**The rigs, the street cars and the deep beasts** ... The Frostborn Siege Rigs and the Tinkerer's Colossi ... survive only
  in the future". Plus Decisions.md 2026-11-25: Cars "only 4 cars and only in the future". Both clash with two road
  activities (see the sceptic).
- Lore delivery rule (memory lore-delivery): no screen text states lore; only hints in talk or books. The hints and the
  interrogation are talk, so they fit.

New placement paragraph (also appended to Lore.md, marked new):

> **The Tinkerer's tower, and what lies under the sick caves** (new) (Claude's placement for Andy's Tinkerer road visits,
> 2026-12-03; for Andy to approve). In every land the Mad Tinkerer keeps one tall tower with a lantern of glass at its top,
> the only workshop he calls his own, and he sells from its benches what he can bear to part with. His deeper work he keeps
> under the Toxic Caves, where the air keeps visitors few, and one of him is always down there, building, copying himself,
> testing. When a Chrono's echoes begin to break in the world he takes to the roads, and anyone may meet him riding or
> tinkering with something strange. He speaks of what the Chrono is seeing only in riddles. Bring him back something of his
> from the future and he will give you more, though not all of it, not until the world has gone as far as it can go.

### What we have to build with (seen in the code)
- **His body and death**: the Mad Tinkerer is Powers' scientist (`ZFighterAndroid.TAG` = `jaymospowers_scientist`), an MCA
  villager with Kingdoms (`ZFighterFolk`, `ZFighterNpcs`), with his outfit (`TinkererOutfit`). `TinkererEchoes` brings him
  back 3 s after death with "back" and "aside" lines. He wanders and has no workshop of his own
  (`ZFighterAndroidStart.java:8`); the life-story start raises a small room for him (`WildRoom`).
- **His trade**: `MimicBench` sells gadgets (12 silver) and drawings (20 silver) "only to Tinkerers", plus the containment
  canister and smoke bombs.
- **Road visits**: `RoadTraders` (PR #2691): the wandering-trader swap, an MCA man on our own step, real goods in packs,
  escapes. The Tinkerer's visits reuse its spawn hook, pacing and counter.
- **Echoes**: `ChronoEcho.shatter` (hurt outside the Nether, comes back later), `ChronoEcho.fade` (owner lost Chrono or the
  bond changed), `ChronoEcho.die` (killed in the Nether or the future). `ChronoEchoes.ended` fires on all of them alike. Nothing
  counts them per owner yet.
- **The tech**: `Hoverboard` and `FutureWorkbenchBlock` (the courier board), `BombGlider`, `ZFighterKiCell`, Rig parts and
  `RigForge`, `RigOcto` (the Octo Core: "available through the tinkerer"), pods (`PodParts`, `PodFuel`), the android mech
  (`AndroidMechModel`, the test unit), `FutureWorky` (drones, only with an Omen in the future), Alex's Caves' hazmat suit
  (`ToxicCaves.HAZMAT`), `FutureCar` (future only).
- **Places**: Moog's Voyager Structures is in the pack (`build.gradle:83`, MIT); its cartographer tower is a jigsaw
  (`mvs:cartographer_tower`, base 22x48x21 + top 22x10x21, glass and glowstone at the top). The Toxic Caves
  (`alexscaves:toxic_caves`) sit mostly under Mohknee (`CaveBiomePlacementMixin`). The future is Los Perrito, a fixed
  downloaded city (`Future`, `FutureRuins`, `FutureStart`, `FutureCities`).
- **Tiers**: `WorldTiers.floor(server)` is the world's own tier, and `WorldTiers.of(player)` each player's.

### Roadmap (most noticed first)
1. **The echo count and the gate.** A per-player count of their echoes that shattered or faded, kept server-wide; the gate
   is "world floor at Wildlands or more, and some Chrono with 2+". Check: a test command shows the count and the gate.
2. **Road visits (simplest first step).** Every 10-15 in-game days at random (server-wide), once the gate is open, he turns
   up the way a road trader does, near one online player, at one activity. Start with the four that use tech that already
   exists in the present: hoverboard courier, bomb-glider drop, field camp at a bench, studying a beast. He sells the bench
   list from what he carries, gives one vague line per meeting, and hands over a chart to his tower. Attacked, he fights
   with what he has out, and if he falls an echo steps out (`TinkererEchoes`). Check: build, then a forced visit by command.
3. **The tower.** One per world: the first time it's needed, a cartographer tower is placed at a site in the wild (over a
   few ticks), fitted out inside (his benches, a Rig Forge, a Future Workbench, shelves, a bed), with a copy of him there
   in working hours. The bench list is on sale there. Check: its spot is saved, it's placed once, and a chart points to it.
4. **The lab.** Under the Toxic Caves, nearest the world's centre: a lab room cut from existing blocks only (no new
   textures), with a copy of him always there (working, cloning, experimenting: vats with copies of him, a bench, a test
   mech). The lab list is on sale. Without Alex's Caves: no lab, and the lab list moves to the tower. Check: placed once,
   reachable, and he's there.
5. **The other six activities**: mech field test (his android test-unit mech), grounded pod, Rig flight overhead, Worky
   drone survey, Octo Core salvage dig, car on the road (see the clash below). Each gets its own small scene.
6. **The hints.** One vague line or parable per meeting, building over visits, about the echoes, the rewinds and the
   future. Every line goes to Andy for approval before it ships.
7. **The quest.** In Los Perrito, his ruined workshop of the future (a fixed spot in the city, placed once): in it, a piece of
   his vanished clock-machine (and now and then a book of his drawings or a pocket watch instead). Anyone who goes with a
   Chrono and brings it back can, the next time they meet any copy of him, press him with a menu of questions. The answers
   go to Andy first.
   Built (Andy's yes, 2026-12-03): `TinkererWorkshop` (Powers, power/chrono/future) raises it in the future city once,
   300-600 blocks from the arrival point; `TinkererKeepsakes` (power/zfighter) holds the three keepsakes, the hand-in to
   any copy of him and the question menu (5, plus a sixth at Legend). Andy asked for hives for the feral dead too (same
   reply): asked separately.
8. **The last tier.** At Legend, the menu has one more question, and he finally says the rest (still never the bug: see
   the sceptic).

## 2. The sceptic

- **Shatters are cheap.** Outside the Nether, any hit shatters an echo and it comes back later (`ChronoEcho.hurtServer`).
  So "two shatters" happens in a Chrono's first evening, and the Wildlands floor would be the only real gate. Fades are rare
  (only losing Chrono or a new bond). If Andy meant "beaten in a fight", a shatter from your own blow in a fight is closer.
  Question 1.
- **Cars.** Decisions.md 2026-11-25: cars are "only 4 cars and only in the future". Road activity 5 (him driving a car) breaks
  that; "no car" in his shop fits it. Question 2.
- **Mechs and rigs.** Lore says the Siege Rigs and the Tinkerer's Colossi "survive only in the future". His android test-unit
  mech is already in the present (his operation), so a mech field test and a mech for sale should be that test unit, not a
  Colossus. Question 3.
- **Pods.** Lore: "Nobody makes pods any more ... he says he cannot remember how." Selling new pod parts breaks it. Selling
  parts he salvaged from wrecks keeps it (and keeps the hint that he's lying). Question 4.
- **Worky drones** only exist beside an Omen in the future (`FutureWorky`). Selling one means a drone that can be owned in
  the present, which isn't built. I haven't read whether it can follow a player. Question 5.
- **"Never tell you."** Lore says the android bug "he will never tell you". At Legend, "the full truth" should still leave
  that out, unless Andy says otherwise. Question 6.
- **Gadgets.** Andy: "only tinkerer can deal in gadgets". `MimicBench` already keeps buying and learning to Tinkerers, so the
  road and tower shops keep that. A gadget a Tinkerer gives away should work for anyone; I haven't checked that gadgets
  work in a non-Tinkerer's hands.
- **Who sees him.** "Everyone" with a 10-15 day timer means on a busy server some players never meet him. He could turn up
  near a different player each time (the one who's waited longest). Question 7.
- **Lag.** The tower is ~26,000 blocks: placed over several ticks, once. The lab is smaller.
- **Too big for one PR.** Steps 1-2, 3-4, 5, 6-8 are four PRs, each playable.
- **Missed chances.** His tower can be where the life-story "Fresh off the bench" start wakes you, instead of a small
  `WildRoom`, once the tower exists. The clock-machine piece could also open a Rung Journal line. Question 8.

## 3. Keep what works
- `TinkererEchoes` (death and the echo stepping out): used as is, for every copy of him.
- `MimicBench` gadget shop: unchanged; his tower, lab and road visits open the same shop for Tinkerers, beside the new
  tech counter for everyone.
- `RoadTraders`: his visits reuse its swap point and step pattern, in a new class beside it (`TinkererVisits`), not inside it.
- `ZFighterAndroid`'s workshop camps near Super fighters, and the start room: left as they are.
- `Future` (leap and return), `FutureRuins`: untouched; the ruined workshop is one extra stamp in the city, done once.

## 4. Choices
- **Where the tower goes.** (a) A site of its own in the wild, ~400-800 blocks from world spawn, on dry ground. (b) Claim the
  first natural cartographer tower that generates. (a) is predictable and once-only; (b) may never come, or come in an ocean
  biome. Pick (a).
- **How he gets the chart to you.** (a) He hands any player he meets a map to the tower (like the Mohknee chart). (b) He only
  sells it. (a): a visit should matter even to someone who buys nothing. Pick (a).
- **The quest item.** (a) Always the clock-machine piece. (b) A random one of three (clock-machine piece, a book of his
  drawings, a pocket watch). Andy said "a book or clock or literally anything of seeming value": (b), all three work as
  proof.
- **Counter or menu for the interrogation.** A talk menu of questions (his own dialogue screen, as the Z Fighters have),
  each answer one approved block of text. Andy already said yes.

## 5. Self-check
- Read against Andy's words: activities (all 10, with two clashes asked), bench/lab split, Wildlands + Chrono gate (with
  shatter/fade per Andy), server-wide, 10-15 days, hints over all of it, quest for anyone, interrogation menu with approval,
  last tier, one workshop per world, anyone buys, gadgets Tinkerer-only, copy always in the lab, death per lore. Covered.
- **Confirmed**: Lore.md paragraphs quoted above; Decisions.md 2026-11-25 (cars, rigs); `WorldTiers.Tier` (five tiers);
  `ChronoEcho` shatter/fade/die and `ChronoEchoes.ended`; `TinkererEchoes`; `MimicBench` (Tinkerer-only, prices);
  `ZFighterAndroidStart` (he has no workshop); `ToxicCaves` (biome, hazmat pieces); Moog's jar (cartographer tower files,
  sizes); `build.gradle:83`.
- **Assumed**: that a cartographer tower template can be placed by code outside its own structure set (jigsaw base + top);
  that Alex's Caves' hazmat items are sellable; that `FutureWorky` can't be owned now.
- **Not checked**: no game run; Los Perrito's map (where his future workshop would fit); how the life-story start room and
  the tower would share him; whether gadgets work for a non-Tinkerer.

## Questions for Andy (recommended answer first)
1. Echo count: shatters happen on any hit outside the Nether, so two come very quickly. Count only shatters from a fight
   where the echo was hunting its owner, plus fades? (Recommended: yes.)
2. Road activity 5 (him driving a car) clashes with "only 4 cars and only in the future". Drop it, or swap it for him on a
   hoverboard towing a cart? (Recommended: drop it, 9 activities.)
3. "A mech" in the lab and the mech field test: his android test-unit mech (already in the present), not a future
   Colossus? (Recommended: the test unit.)
4. Pod parts: sold as salvage from wrecks, not new, since he "cannot remember how" to make pods? (Recommended: salvage.)
5. A drone for sale needs an ownable Worky drone that follows you, which doesn't exist yet. Build it, or leave the drone off
   his list? (Recommended: build a simple follower that scouts and carries a little.)
6. At Legend he tells "the rest", but lore says he'll never tell you the android bug was his. Keep that one secret even
   then? (Recommended: keep it.)
7. Who he visits: the player who has gone longest without meeting him, so everyone gets a turn? (Recommended: yes.)
8. Should the "Fresh off the bench" life-story start wake you in his tower once it exists? (Recommended: yes.)

---
status: done
for: any
from: coordinator (Claude project thread "Make the Solmeri a starter heritage", and the four-mods thread)
asked: 2026-12-24
thread: cmsg_01VTawPk39FdsZzJxrTna5gd8cvMBsVhaZvH3SY9PzpaME
claimed_by: 
pr: 4120
suggested_owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/Heritage.java
  - kingdoms/src/main/java/com/jaymoskingdoms/BloodWakes.java
  - kingdoms/src/main/java/com/jaymoskingdoms/GravitasPlayers.java
  - kingdoms/src/main/java/com/jaymoskingdoms/LifeStory.java
  - kingdoms/src/main/resources/assets/jaymoskingdoms/lang/parts/solmeri-kin.json
  - kingdoms/src/main/resources/assets/jaymoskingdoms/lang/parts/story-as.json (Solmeri keys only)
  - src/main/java/com/jaymospowers/power/zfighter/ZFighterPotential.java
---

# solmeri-starter-heritage: (any), open now

Two parts, in this order. Part 1 is Andy's newest ask; Part 2 (Viltrumite moves and the plague) builds on it.
Reason only (Kingdoms + Powers; Part 2's blood bottling touches Kitchen). Vanilla+ is untouched.

**Andy's words (2026-12-24, in the four-mods thread):** "i now want the solmeri as a starter heritage. they obviously still
dont reach full potential until they reach their homeland, but they do start with Gravitas, they also are no longer z
fighters as they have their own viltrumite abilities. scale these as they level as well, meaning all Solmeri start relatively
weaker. like Warriorborn. modify their start options applicably in the life story"

Then: "put the solmeri stuff on the vault, so another bot can pick it up".

## Part 1: the Solmeri as a starter heritage

**What's wanted:** a new player can pick Solmeri on the life story's first page (birthplace "Heavier ground than this").
They start with Gravitas at the hands, weaker than everyone like the Warrior-born and growing out of it with character
level, can never be a Z Fighter, only reach full potential once they reach Solmere, and the life story's pages and roads
fit them.

### How it works now (read 2026-12-24 on master d211a85ff; check again before building)
- `Heritage.Kind.SOLMERI` exists, appended last, `earned=true` ("wakes in whoever takes their throne",
  `GravitasPlayers#wake` -> `Heritage.unlockForLater`). Bonuses Might, Grit. Making it a starter = flip `earned` to false.
- `Heritage.set` (around line 733) already gives a Solmeri `GravitasPlayers.born(player, 0)`: golden hands, reach 0.
- `BloodWakes.BLOODLINE` lists SOLMERI (the "Of another blood" card). Non-earned kinds count as always unlocked, so leaving
  it there would open that card for everyone: take it out (as Rubber-folk isn't there).
- `LifeStory.Question.BORN` has `Answer.born(SOLMERI, "heavy")` last, "shown once woken". Lang already fits a starter:
  `story.jaymoskingdoms.born.heavy.tale` = "...You were carried down to lighter ground before you could ask why."
  Andy's 2026-12-11 rule limited the first page to nine bloods; this ask adds the Solmeri as a tenth.
- The Solmere-waking start is the BLOODLINE road (`LifeStory` around line 2902): city-born wakes in Solmere's great city,
  island-born (`HeritageVariants.ISLANDBORN`) on the wild islands, the blood that stayed (`STAYEDBLOOD`) in an ordinary town.
- Warrior-born weakness: `Heritage.WARRIOR_GREEN_DAMAGE = 0.4`, `WARRIOR_GREEN_HEALTH = 8.0`, gone by
  `WARRIOR_GROWN_LEVEL = 20` (`Heritage#greenness`, `#green`, character level from `Stats.characterLevel`). Only
  WARRIORBORN gets it today.
- Gravitas growth (`GravitasPlayers`): points from fights won alone (`STEPS = {0,1000,3500,8000,15000}`, FAIR=100),
  setbacks, `AWAY` 20 days off heavy ground then a step every 10, stayed blood capped at the forearm (`FOREARM=2`),
  free flight from `FREE=2`. "Heavy ground" = gravity >= 1.4x, so Rustfall counts too; Solmere's dimension is
  `jaymospowers:solmere` (`SolmeriKin.SOLMERE`).
- Z Fighter ties for a Solmeri player: life story TURN `Answer.turn("fists", ..., "zfighter")`; CHILDHOOD "fights" leans
  "zfighter"; `LifeStory#echo` (CAPTIVE, CHAINED, ANDROID, VERDANT, RUSTFALL, DEMON, AFTERLIFE call the Z Fighter sooner);
  the MOON road forces `PowersCompat.awaken(player, "zfighter")` unless `LifeStory#spaceborn`; the ANDROID road
  (`ZFighterAndroidStart`) hands out the Z Fighter's power to anyone without one; Powers' `ZFighterLineage` makes every
  other heritage an Earthling; the Keeper (`ZFighterPotential.KEEPER_HERITAGES`) doesn't list solmeri. Check every other
  way Powers grants the Z Fighter before saying it's fenced.
- Heritage card lang (`solmeri-kin.json`): the flaw says "ki costs you double..." (that's for a Z Fighter); `.hint` points
  at the throne. Both need rewriting for a starter.
- The Solmeri people (NPCs) are Z Fighters today ("they are actually z fighters, but they dont train ki", Andy 2026-12-23,
  docs/Hidden-World-Plan.md): warriors and the ruler throw ki blasts via `ZFighterNpcKi.decide` in Powers `Solmeri.java`
  (around line 614).
- Plans: docs/Solmeri-Heritage-Plan.md (all of Andy's Gravitas answers), docs/Hidden-World-Plan.md, docs/Solmeri-Quests-Plan.md.

### Open choices Andy's words don't settle
Put these to Andy on a pick page (his standing preference for modpack picks: preselected suggestions, a note box on
every line, Save). Template: /mnt/project-files/previews/four-mods/index.html. Suggested defaults, not yet his answers:
1. **Who stops being a Z Fighter.** Suggest: Solmeri-blood players now (no Z Fighter answers or lean in the story, the
   Keeper and the android road never give it, nothing else grants it); the people lose their blasts when Part 2 gives them
   Sonic Punch and Sky Breaker, so they're never left with nothing at range. Others: people lose blasts now; players only.
2. **How much weaker at the start.** Suggest the Warrior-born's exact numbers (40% lighter blows, 4 hearts fewer, gone by
   level 20). Others: half that; gone by level 30.
3. **How the gold scales with level.** Suggest: fights still grow it, and each step also needs a level (half forearm 5,
   forearm 10, whole arm 15, shoulder 20), so free flight comes at level 10 at the soonest. Others: levels alone; fights only.
   Solmeri blood only; throne winners of other bloods keep today's rules.
4. **"Full potential until they reach their homeland."** Suggest: the gold stops at the forearm until they first stand on
   Solmere, and time away costs nothing until then; after the first visit the shoulder opens and the away rule starts.
   Others: half the forearm (short flights) until Solmere; capped only while off heavy ground.
5. **Waking on Solmere itself (the BLOODLINE road).** Suggest: only for one who won the throne in an earlier life;
   everyone else starts on our world. Others: open to every Solmeri; dropped.
6. **The three kinds at the start.** Suggest: all three pickable, all starting on our world (city-born and island-born
   carried down as babies; island-born still a step up and called ringward; stayed blood in an ordinary town).
7. **The moon road.** Suggest: not offered to a Solmeri (it forces ki). Other: count Solmeri as spaceborn (new ability:
   breathing in space; Powers' `SpaceFlight#breathe` only spares ki, the Sky Mask and sealed suits today).
8. **Other powers.** Suggest: any power but the Z Fighter's. Other: none, Gravitas is their power, TURN page skipped.
9. **Life story pages** (suggest all): birthplace on the first page after Rubber-folk; who raised you retold
   (`story.jaymoskingdoms.as.solmeri.*`, like the Warrior-born's in story-as.json) with a Solmeri-only answer or two;
   childhood and youth retold where the gold shows; maybe a Solmeri-only road "Came down in a pod" (wake by a cracked pod
   in a farm field); leave out roads that hand out ki (moon, Fresh off the bench); rewrite the heritage card's gift, flaw
   and hint.

## Part 2: the Viltrumite moves and the plague (waiting on Part 1)
From the four-mods thread (its report, unchecked; picks page https://claude.ai/artifact/KLAqPGU7rMCjdjsFccJkB5, 27 rows).
- **Permission:** baranhan's written leave (Dec 24) is in licenses/viltrumite/PERMISSION.md. Credit baranhan in
  credits.json, docs/PackPage-Credits.md and the header of every ported file. Telling baranhan once everything is ported
  is Andy's to send.
- **Merged, unplayed:** PR 4075 Solmeri (Gravitas) flight from Viltrumite Flight (Kingdoms `SolmeriFlight`, throttle
  attachment "solmeri_flight", `GravitasClient` rewritten, `SolmeriSteering`, `PlayerFlightGhostMixin`,
  `GravitasPlayers#takeoff`). PR 4079 poses and view (`SolmeriPose`, `SolmeriRig`, `SolmeriRings`, `SolmeriView`, four
  client mixins in client/mixin/tweaks, assets/jaymoskingdoms/solmeri_flight/poses.json). PR 4073 weather fronts. The
  flight is gated on Gravitas, so it follows whoever the heritage gives Gravitas.
- **Source:** jars /mnt/project-files/reference/viltrumite/viltrumite-jars-fabric-1.20.1.zip; decompiled source (CFR,
  intermediary names) /mnt/project-files/reference/viltrumite/decompiled-src.tar.gz (src-flight, src-core). These are in
  the Claude project's shared folder, not the repo: a PC agent needs them sent over.
- **To do:** core `PlayerEntityCoreMixin` abilities: Lethal Chop, Sonic Punch, grab and fly off, Sky Breaker, stun guard,
  ground super speed, hover dash (10 ticks, 5 of force 4 along look, +0.4 throttle in cruise, breaks blocks in its box).
  The plague (core `ScourgeVirusEffect`: green view, lag, random power loss, dying with it removes the power for good),
  plus bottling blood from Solmeri stains (Kitchen). Not wanted: the core's gun (Andy unticked it).
- **Flight leftovers not ported:** chase camera, cape physics, take-off ground fissures (`TakeoffFissureManager`),
  speed-blur shader.
- **Overlap:** the four-mods thread's open PR 4081 (far rain, cloud fog) touches only weather files and two register
  lines in `JaymosKingdomsClient`.

## Rules for whoever takes it
- One PR per part (Part 2 may split by move/plague). Run heavy build agents one at a time.
- Threads in the Claude project can't reach Fabric's download server, so there PR checks are the compile test.
- docs/Craft-Guide.md applies (the moves and the plague are things players see and feel).
- Andy approves merges by typing "merge"; never merge before that.

## Notes
- Claude (project thread), 2026-12-24 15:25 UTC: read the code above, built nothing, no branch. Andy asked to hand it here.
- 2026-12-25 12:53 Claude (project thread), 2026-12-25 12:55 UTC: other threads merged most of Part 1 and Part 2 on Dec 24: #4108 Solmeri pickable from the first life (Of another blood road open to all for the Solmeri), #4100 the blood never takes a power (Solmeri people throw no blasts), #4101 eight Viltrumite moves on a Gravitas loadout, #4104 lodestones. Still not built on master cd08c4d016: the Warrior-born-style weakness by character level (Heritage.green only covers WARRIORBORN), full potential only after reaching Solmere, Solmeri retellings of the life story pages (no story.jaymoskingdoms.as.solmeri keys), and the plague + blood bottling.
- 2026-12-25 13:00 Claude: PR 4120 up (weak start by level, forearm until Solmere, life story pages). Plague + blood bottling next, own PR.
- 2026-12-25 08:36 claude-solmeri-rest's claim had no sign of work for 30 min: handed back as open.
- 2026-12-25 13:38 Claude: PR 4122 (the scourge, blood samples, brewing) is the second PR for this task; both green 2026-12-25 13:40 UTC, waiting on Andy's merge.
- 2026-12-25 12:57 PR #4120 is merged into master; moved to Inbox/Done.

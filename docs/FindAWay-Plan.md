# Find a Way plan (Lazy's Smart Creatures picks)

Source: Lazy's Smart Creatures and Monsters (LazyishGuy, CurseForge 1821506) and Lazy's Library. Both All Rights
Reserved, Fabric/NeoForge 1.21.1 only. **Ideas only**: no code, names, models or art from it. Everything below is our own
code on mobs we already have (Andy, 2026-11-19: no new mobs).

Pick page: https://claude.ai/artifact/7dVXTZ4g5XFaoSGWQh4uNa (Andy picked all 17 rows, 2026-12-08).

## Andy's answers (2026-12-08)

- What mobs break or build **stays in the world**. No mending, no game rule for it (row ai_mend = "stays").
- Dig and smash obey the mob griefing rule (it is always on in the pack, `PackRules`, so this is just the check).
- Blood raises **grave-gnawers** (our `GraveGnawer`, Andy's note: "This should be what our grave gnawers do") **and
  zombies**.
- The ghoul tricks (smell, leap, climb, burrow) go on **grave-gnawers and their leader**, and on **The Graveyard's
  ghouls** (`graveyard:ghoul`, shipped unchanged, reached by id only). Graveyard ghouls never rise from blood.
- Blood rise: a dark patch where **3 or more** creatures bled heavily or died, after dark: **1 to 3** rise within
  **2 minutes**, once per patch per night, never inside a settlement, rain washing the blood away stops it.
- Gnawer climb: **up to 4 blocks**. Zombies keep their 2-block pull-up (`NpcClimb`).
- Gnawer burrow: dirt, sand, gravel, clay, soul soil (and their kinds: coarse/rooted dirt, mud, red sand, soul sand),
  **at most 12 blocks** under the surface. Stone stops it.
- Diggers dig anything **up to cobblestone hardness** (2.0), town walls and player bases too; bricks, obsidian, metal
  blocks hold. Slower than a player with a pick.
- Digger build blocks: **16** each, **haulers 32**, dirt or planks. Out of blocks, no more building.
- Digger picks: **stone**; elders keep their staff and trappers their stake (Andy 22:31, replaces "elders iron"); a dead digger drops its pick **8%** of the time.
- Troll crawl: through **2-high** gaps at **half speed**, open to hits.
- Troll and ogre smash: a **2 wide x 3 high** patch after the yellow tell, **every block but obsidian, crying obsidian,
  bedrock** and anything unbreakable (Andy 20:48 overrides the card).
- Troll caves: **1 in 3** rock-troll homes is a hillside cave instead of a hold.
- Catacombs: under about **1 in 3** Graveyard graveyards and old chapels, one level about **60 x 60**, ossuary at the
  centre; **lore paragraph** for Andy's approval.
- Digger-held mines: **1 in 4** of Moog's shafts, never one a settlement works (`ShaftMiners`).
- Find-a-way layer: gnawers + ghouls (leap, climb, burrow), diggers (tunnel, bridge, pillar), trolls (squeeze, smash),
  **burrow-imps dig**, **ogres smash**, and **all hostile humanoids build** (Andy 20:48). Which humanoids and how many
  blocks they carry: see the two open cards (answers fill in patch 1).

## Already ours (reuse, don't rebuild)

- `HordeKinds#build/place` (Kingdoms): pillar, step and floor-over-gap building from carried off-hand blocks. Patch 1
  lifts it into a shared class both hordes and Find a Way use.
- `Sappers` (Kingdoms): dig with `destroyBlockProgress` cracks.
- `GapJumps` (Kingdoms): humanoid gap leaps (`LEAPERS` tag lets others in).
- `NpcClimb` (Powers): humanoid pull-ups. `Digger#onClimbable` shows the climbable-mob pattern in Kingdoms.
- `HuskBurrow` (Powers): buried, unpickable, dig-out. `BoneBurrower` (Kingdoms) already digs under and leaps out.
- `BloodTrail` (Powers, reached from Kingdoms through `PowersCompat`): stains with `by`, `laid`, `near`, `stained`.
- `CorpseEaters`, `GraveGnawer` (Kingdoms): gnawers drawn to bodies via Kitchen scavengers tag.
- `Unstick` + `PathNavigationMixin` (Kingdoms): the per-mob "makes no headway" hook.
- `Troll` (smash tell, rock pry), `TrollHolds`, `Ogre`, `BurrowImp`, `Digger`, `Warrens`, `Mineshafts`,
  `ShaftDwellers`, `ShaftMiners`, `CryptMaze`, `MazeGen`.

## Patches (one PR each)

1. **Find a Way core + humanoids build** (Kingdoms `FindAWay`, `Building`): the shared layer. When a hostile mob with a
   target has no path that reaches (or makes no headway), it tries its kind's moves in order. Moves: BUILD (from
   HordeKinds, counted blocks in an attachment or the off hand), DIG (Sappers-style cracks, hardness cap per kind),
   SMASH (tell, 2x3, all but obsidian/bedrock), plus hooks for LEAP / CLIMB / BURROW / SQUEEZE that later patches fill.
   Kinds by entity tag (`jaymoskingdoms:finds_a_way/<move>`). Hostile humanoids build. Burrow-imps dig. HordeKinds
   builders keep working the same, now on the shared code. Rows ai_reach, ai_mend.
2. **Diggers** (`Digger`, `Warrens`): tunnel, bridge, pillar through patch 1; 16/32 blocks; stone picks held and
   swung, 8% drop. Rows dg_tunnel, dg_bridge, dg_pillar, dg_picks.
3. **Trolls and ogres** (`Troll`, `Ogre`, client renderers): crawl through 2-high gaps at half speed (smaller box,
   crawl pose), wall smash through patch 1's SMASH with the existing yellow tell. Rows tr_squeeze, tr_smash.
4. **Gnawers and ghouls** (`GraveGnawer`, `CorpseEaters`, new `BloodRise`, `GnawerWays`): smell death far (longer
   scavenger/BloodTrail range), leap (GapJumps), climb up to 4, burrow through soft ground up to 12 deep, blood rise
   (gnawers or zombies) on dark bloody patches. Graveyard ghouls by id. Rows gh_*.
5. **Places and finds** (`TrollHolds` cave variant, `Mineshafts` digger-held, new `Catacombs` from `MazeGen`, loot
   tables): troll caves, digger-held mines, catacombs + lore paragraph, their loot from Armory weapons, Arsenal relics
   and Baubles (no new items). Rows tr_caves, dg_mine, pl_catacombs, pl_loot.

Order: 1 first (2-4 build on it), then 2+3 together, then 4+5 together. Each patch compiles (`compileJava
compileClientJava`) and gets an independent check before its PR.

## What can't be checked here

None of this is played in the cloud. Numbers (dig speed, smell range, rise odds) are first guesses for Andy to tune
after merging.

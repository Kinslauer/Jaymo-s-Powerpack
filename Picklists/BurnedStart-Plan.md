# Burned Start Plan (wake inside a burning Hearthstead ruin; village and haven starts wake indoors)

Andy saved his picks on 2026-12-20 03:37Z (page https://claude.ai/artifact/5puSGo5LWJo5FsLUGJFkiG, db picks/andy, rows
b1-b3, v1-v4, o1-o2, no notes). Andy: "put the plan on the vault, someone else will pick it up". Inbox task:
`burned-start-hearthstead-ruins`. **One Kingdoms PR** (o2).

## Why this came up
Andy 2026-12-19 (clips 15-49 to 15-52): he woke underwater on the written "Last Lantern" start, and said "The third clip's
building should be where the burned village start spawns, among several others". The clip-3 house is Hearthstead's
`hearthstead:ruins_medieval` (piece `hearthstead:medieval/ruins/medium_home`). The underwater wake itself is FIXED and merged
(PR #3881: our .nbt templates were read as air; `WrittenStarts.dryUnder` + `wakeSpot`). This plan is only the new work.

## Andy's picks (build every one as written)
- **b1** Wake inside one of Hearthstead's ruined houses: cottage, small home or medium home, drawn at random, raised in the
  style of the land you start in. Its cobwebs set alight.
- **b2** Where you wake: on the floor indoors, by its hearth or bed where it has one, facing the way out (the door).
- **b3** Our own 7x7 charred ring (`LifeStory.burnedRuin`) is **GONE**. The Hearthstead house replaces it (no fallback ring).
- **v1** 3-5 more Hearthstead ruins of the **same style** round yours, within ~40 blocks, all burning; the vanilla abandoned
  zombie village (`burningVillage`) just beyond them, as now.
- **v2** Fire as now (cobwebs alight, fire spreads) PLUS a few fires on the houses' own floors and timbers.
- **v3** Scorch as it's raised: some planks/logs turned charred (dark oak, stripped dark oak, a coal block here and there),
  soot on the floor.
- **v4** The start looks for level dry land, as written starts now do (no lakes, no ice; `WrittenStarts.dryUnder`-style);
  with none near, the next spot out.
- **o1** ALSO: village and haven starts wake **inside a free house** of that village (today they wake near the centre).
- **o2** One PR.

## Code map (read before building)
- `LifeStory.java` (Kingdoms): `case BURNED` (~line 2548) does `spot(... WILD_MIN, WILD_MAX)`, then `burningVillage(level, to,
  random)` (~3874: jigsaw `jaymoskingdoms:burned_village/town_centers`, the vanilla zombie plains town centres, raised
  `BURNING_AWAY` 10 off, depth `BURNING_DEPTH` 6, then cobwebs within `BURNING_REACH` 72 set alight), then `burnedRuin`
  (~3905, `RUIN_HALF` 3: delete it and its constants if nothing else uses them). Nausea `BURNED_NAUSEA_TICKS` at landing.
  With the Hearthstead houses round the wake, push the zombie village out past them (~40+ blocks, v1 "just beyond").
- `case VILLAGE, HAVEN` (~2453): farmhouse (`FarmhandHome.find/takeIn`, wakes INSIDE the farmhouse, `House(wake, box, bed)`)
  else `StoryHomes.standing` / `freshVillage`, both landing at `ground(level, <seat or village>, 0, STRUCTURE_NEAR, random)`.
  o1: pick a free house of that village and wake inside it the way FarmhandHome does. "Free house" = what
  `Landlord.forSale(level, f, steward)` / `Landlord.empty(...)` call empty (beds, nobody's home). Don't take one a villager
  or player owns or rents (`Landlord.heldByOther`). Keep the centre landing as the fallback when no house is free.
- `WrittenStarts.java`: `site()` + `dryUnder()` (top not `BlockTags.ICE`, no fluid under) + `wakeSpot()`/`standable()` to
  never wake in water or a wall. Reuse these for v4 and for the in-house wake spot.
- Hearthstead Biome Villages 1.29.0 (`curse.maven:hearthstead-biome-villages-1751072:9917945`). **ARR, modpack use OK:
  never copy or edit its files**; place its own pools at runtime. Structures `hearthstead:ruins_<style>` (jigsaw size 1,
  start pool `hearthstead:<style>/ruins`, biomes `#hearthstead:has_village/<style>`, terrain beard_thin, project to
  WORLD_SURFACE_WG). 19 styles: alpine, cherry, desert, fishing, hunter, igloo, japanese, jungle, medieval, mediterranean,
  mining, mushroom, plains, savanna, snowy, swamp, taiga, treetop, viking. Each `ruins` pool holds cottage, small_home and
  medium_home (processors `hearthstead:<style>_build`, rigid).
  - Style of the land: the first `#hearthstead:has_village/<style>` tag the wake biome is in; none fits -> medieval (the
    clip's house). Draw one of the pool's three houses at random (b1); the 3-5 neighbours use the same style (v1).
  - Place each by `JigsawPlacement.generateJigsaw` on the style's `ruins` pool with depth 1 (the way `burningVillage` places
    its town centre), on level dry ground (v4), houses not overlapping. Hearthstead isn't a hard dependency of Kingdoms:
    without it, fall back to today's ring + village (check the pool exists in the registry).
- Wake point (b2): after placing, scan the house's box for its bed or hearth (campfire, furnace, fireplace blocks) and
  door; wake on a standable floor block beside the bed/hearth (else the middle of the floor), yaw toward the door. Never in
  a wall, never in water (`wakeSpot`).
- Fire (v2) + scorch (v3): over every placed house box: cobwebs to fire (as `burningVillage` does), a few fire blocks on top
  of floor planks and timbers (not on the player's wake spot or within ~2 of it), some planks/logs swapped to dark oak /
  stripped dark oak, a coal block here and there, soot on floors (pick a soot block the pack already has; grep first, say
  "unknown" if none, don't invent one).
- Rules that still hold: the player waits on the loading screen until the start is built, no visible teleport (#1139);
  no discovery chat text; `LifeStory.prepare`/`StoryGround` makes the land first (see the Greenskin camp start #3554);
  watch the server-thread watchdog (FarmhandHome uses a deadline for this).

## Check before PR
- `JAVA_HOME=/opt/jdk25 sh ./gradlew build` (Kingdoms), `python3 tools/pr_checks.py origin/master`,
  `python3 tools/check_data_refs.py`. A change note in `changes/kingdoms/`. Go through b1-o2 row by row in the PR body.
- Not playable in the cloud: say so; Andy tests on the Deck.

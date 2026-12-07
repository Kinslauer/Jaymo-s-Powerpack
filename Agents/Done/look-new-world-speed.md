---
status: done
task: look-new-world-speed
branch: claude/look-new-world-speed
with: 
pr: 2853
mods: kingdoms, powers (Dynamic Waters port)
versions: 
started: 2026-12-06
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/CountryRoadsJoinWait.java
  - kingdoms/src/main/java/com/jaymoskingdoms/mixin/countryroads/PrepareSpawnRoadWaitMixin.java
  - kingdoms/src/main/java/com/jaymoskingdoms/mixin/countryroads/RoadGateJoinMixin.java
  - kingdoms/src/main/resources/jaymoskingdoms.countryroads.mixins.json
  - ports/dynamicwaters/src/main/java/com/AdamNew/dynamicwaters/river/RiverNetworkBuilder.java
  - ports/dynamicwaters/PORT.md
  - changes/kingdoms/claude-look-new-world-speed.md
  - changes/powers/claude-look-new-world-speed.md
---
# A new world loads much faster

**Task:** Andy: "We've been trying to fix it, tell me if you find a way". A new world on the Deck took 10 min to join
and 24 to the life story; "Dynamic Waters 75%" and "Preparing spawn area 16%" sat for minutes.

## Plan
- Read the Deck's own client log of the slow run and find where the minutes went.
- Fix what the code proves; write down the rest as leads.

## Notes
- Evidence: the Deck's client log of "Look Shots 1206" (Prism "Jaymos Test", 2026-12-06), fetched over SSH.
  World created 10:30:33; spawn chosen 10:31:40 (66 s); "Loading 0 chunks for player spawn" 10:31:52 then
  "Preparing spawn area: 16%" x1095; "Time elapsed: 547108 ms" 10:39:41 (last Country Roads plan logged 10:39:37); in
  game 10:40:04; capital's 27x27 land 10:41:10-10:44:20 ("Kingdom of Faldale founded" sends the life story); Andy's
  10:51:41 screenshot is already on the life story.
- Cause 1 (fixed): Country Roads holds new chunks' features until roads near them are planned and lets go only when the
  server thread blocks in getChunk for 2 s. Vanilla's PrepareSpawnTask waits on a ticket future across ticks, so Country
  Roads never heard of the wait. No "server waited over 2000 ms" line appears in the whole log.
- Cause 2 (fixed, display only): Dynamic Waters set grown-only neighbour regions to 75% and never cleared them.
- C2ME calls ChunkStep.apply (Country Roads' feature gate is on the path); no C2ME class calls scheduleChunkLoad (its camp
  gate probably doesn't fire under C2ME).
- Leads not fixed: StoryGround.CITADEL_RADIUS 13 (27x27 FULL chunks before the life story, about 3 min; shrinking it
  moves castle siting, so it's Andy's call); GenContextMaskMixin parks C2ME workers outside joins; whether Country Roads'
  ChunkWaitMixin fires under C2ME's wrap of managedBlock; Country Roads and Moog's paths threads busy during the join.

## Done
PR #2853. On a new world the join should no longer wait for Country Roads to plan every road round the spawn: about 2 s,
then the land is made and roads near the spawn are painted in later (camps there may be skipped). The loading screen's
"Dynamic Waters" percent no longer sits at 75%. Not tested on the Deck or in any world; the join time is unmeasured.
- 2026-12-06 21:16 PR #2853 is merged into master; moved to Agents/Done.

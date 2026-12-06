---
status: running
task: look-new-world-speed
branch: claude/look-new-world-speed
with: 
pr: 
mods: kingdoms, powers (Dynamic Waters port)
versions: 
started: 2026-12-06
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/CountryRoadsJoinWait.java
  - kingdoms/src/main/java/com/jaymoskingdoms/mixin/countryroads/PrepareSpawnRoadWaitMixin.java
  - kingdoms/src/main/java/com/jaymoskingdoms/mixin/countryroads/RoadGateTickEndMixin.java
  - kingdoms/src/main/resources/jaymoskingdoms.countryroads.mixins.json
  - ports/dynamicwaters/src/main/java/com/AdamNew/dynamicwaters/river/RiverNetworkBuilder.java
  - ports/dynamicwaters/src/main/java/com/AdamNew/dynamicwaters/client/LoadingProgressTracker.java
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
- Working from the Deck's client log of "Look Shots 1206" (Prism "Jaymos Test", 2026-12-06 10:21-11:11).

## Done

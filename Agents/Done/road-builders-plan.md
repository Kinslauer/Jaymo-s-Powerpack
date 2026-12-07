---
status: done
task: road-builders-plan
branch: claude/road-plan-only
with: 
pr: https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/2866
mods: kingdoms
versions: 
started: 2026-12-06
owns:
  - docs/RoadBuilders-Plan.md
---
# Road builders plan

**Task:** Andy's idea (2026-12-06): Country Roads only plans its roads at world generation; a realm's builder crews build them over time as they gain materials. Draft the plan (draft-addition), no code.

## Plan
- Plan doc: `docs/RoadBuilders-Plan.md` in the repo working tree (untracked, not committed; written from the claude/heavy-bleed checkout).
- Lore: "Who keeps the roads" (new) appended to Lore.md for Andy to approve.

## Notes
- Simplest first step: a plan-only switch (our mixin: no Country Roads painting, camps or Retrofit), with King's Roads that take a Country Road route (`Road.country`) paved by `Roads.java` as they load. That alone ends the chunk-worker gate.
- Clashes: `Road.country` means "Country Roads laid it" today; King's Roads are free and instant; `Materials` prices sandstone as cobble and gravel as free; Retrofit (`roadsInOldChunks`) would paint skipped chunks unless held.
- Found in the jar: Country Roads' live painter `RoadPainter.paint(Canvas, ChunkMask, RoadColumns)` is what Retrofit uses: a way to keep its bridges and tunnels as later builder jobs.
- Unknowns: what `-Dcountryroads.noPaint` skips, whether village streets need the gate, whether road perks read painted columns.

## Done
A plan, no game change. Nothing built or run.
- Step 1 built: PR #2866 (claude/road-plan-only). Country Roads paints nothing at generation or load (GenContext.skipRoads, RoadGate.camp/urgent, Retrofit.onLoad, RoadNetwork.prefetch mixins); King's Roads on its routes are paved by Roads, skipping columns Country Roads painted before (RoadColumns.isRoad). Compiles; not run in game. The plan doc moved into this branch.
- 2026-12-06 20:11 PR #2866 is merged into master; moved to Agents/Done.

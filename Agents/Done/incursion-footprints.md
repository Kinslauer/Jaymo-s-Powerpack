---
branch: claude/incursion-footprints
pr: 4395
status: done
updated: 2026-12-29
---

# Incursions Step 8: Footprints

Implements Step 8 of `Picklists/Incursions-SecretWars-Plan.md` (row `^iw-footprint`):
- Added `Footprint` (`src/main/java/com/jaymospowers/power/zfighter/incursion/Footprint.java`): each big power use trims `STEP = 12,000` ticks (half a day) off `Comings.DUE`, capped at `CAP = 120,000` ticks (5 days) per wait between incursions and floored at `FLOOR = 24,000` ticks (1 day). Resets per-wait cap in `Comings` when a new wait starts. Shared `nudge(server, ticks)` API is ready for Step 12.
- Wired into `Future#go` (wormhole trip to/from future), `FutureWindUp#leap` (Sneak+B leap to/from future), `ChronoWormhole#cross` (wormhole to Wroth), and `WorldPower#use` (World Breaking and World Making). Short same-world wormhole hops (`FATE_MARKED`) and drags (`FATE_DRAG`) do NOT count.
- Wired into `FarwatchTalk` (`farwatch.json`): first Farwatch member you speak to after leaving a footprint warns you once unprompted (tailored to wormhole, world power, or both), and adds a dialogue option asking whether big powers bring worlds sooner.
- Added game test `IncursionTests#bigPowerFootprintsBringItSoonerUpToTheCap`.

## Files touched
- Powers only: `Footprint.java`, `Incursion.java`, `Comings.java`, `WorldPower.java`, `Future.java`, `FutureWindUp.java`, `ChronoWormhole.java`, `FarwatchTalk.java`, `farwatch.json`, `IncursionTests.java`, `changes/powers/incursion-footprints.md`, `docs/Incursions-Plan.md`

## Notes
- 2026-12-30 01:39 PR #4395 is merged into master; moved to Agents/Done.

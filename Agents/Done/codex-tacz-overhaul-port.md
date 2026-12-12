---
status: done
task: Port attached TaCZ Overhaul 2.1 to Fabric 26.3 and integrate with current pack
branch: port/tacz-overhaul
pr: 2836
mods: powers
started: 2026-12-06
owns:
  - ports/tacz-overhaul/
  - worktree C:/Users/toopo/wt-tacz-overhaul
---
Initial inspection: Forge 1.20.1, 629 classes, mandatory TaCZ dependency. Pack has TaCZ Refabricated 26.3. Preserve existing integration and coordinate around future-fighters-fixes ownership of FutureGuns/GunGear. Full port requested, not only magazines. PR and merge requested by same-as-previous instruction. Implementation not yet started.

Progress: source recovered and member names restored; separate Loom migration build created. Identifier/config APIs migrated and two decompiler record errors repaired. Standalone compilation still reaches 1,000 errors. Not packaged, no PR. See ports/tacz-overhaul/PORT.md and migration/forge-api-inventory.json for remaining work.

## Notes
- 2026-12-06 09:00 No sign of work for 30 min: marked stalled (whoever ran it stopped).
- 2026-12-06 Claude (resumed after a context reset): server and client both compile on Fabric 26.3 against TaCZ: Refabricated. Dropped parts the pack already covers (Wounds, stamina, Kitchen corpses, First-person Model, Interactic) and 1.1-only hooks; optics deferred to pending/optics (no PiP, per Andy). Now: entrypoints, mixin configs, mixin target audit, packaging, PR.
- 2026-12-06 Claude: PR #2836 open (port + root build wiring + GunGear drops Overhaul magazines via MagData.loot). Builds, checkPackMods passes; not played. Waiting on CI, then merge; next Integrated Villages.
- 2026-12-06 09:48 PR #2836 is merged into master; moved to Agents/Done.

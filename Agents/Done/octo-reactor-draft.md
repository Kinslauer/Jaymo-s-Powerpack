---
status: merged
task: Build the Reactor Implant for Tinkerers (docs/OctoImplant-Plan.md)
branch: ccr-85b2e096-vve8w0
with: 
pr: 
mods: powers, kingdoms, kitchen
versions: 
started: 2026-12-06
owns:
  - docs/OctoImplant-Plan.md
---
# Octo Reactor implant draft

**Task:** Andy: "a new item and ability for Tinkerer, like the rig core that the octaworms come out of. When you hide
the chest piece, that single core should be craftable and implanted through the chest by absorbing a new rig."

## Plan
- Plan doc `docs/OctoImplant-Plan.md` (five passes, 8 questions for Andy). No code yet.

## Notes
- Lore paragraph "The Core set in the chest" (new) added to Lore.md after the steam work harness paragraph.
- Builds on `Rig.core` (add the implant as a third source), `RigOctoClient.onReactor` (the look already exists),
  `Prosthetics` (fitting pattern), Kingdoms `TinkerPerks`/`TinkererTree` (perk at row 3, col 4).
- Touches the Octo Harness files (`RigOcto*`, `RigOctoClient`): check for an owner before building.

## Done
Waiting on Andy's answers. Nothing built or tested.

## Build (2026-12-07)
- Built all of the plan plus Andy's Might 50+ grab rip: Powers `rig/RigImplant`, Rig wiring, Seize rip, Mad Tinkerer talk option,
  client panels (`RigOctoClient`); Kingdoms `Mimic.REACTOR`, study source, `tink_implant` perk, fee, gear talk; Kitchen
  search-screen cut row. Change notes in `changes/<mod>/ccr-85b2e096-vve8w0.md`. All three `gradlew build` pass; not played,
  no runServer here.
- 2026-12-07 07:36 No sign of work for 30 min: marked stalled (whoever ran it stopped).
- 2026-12-09 00:10 Board cleanup (Claude, Andy: "clean the board up"): PRs #2887 and #2888 merged; moved to Agents/Done.

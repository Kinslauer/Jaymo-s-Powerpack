---
status: waiting
task: Draft the Reactor Implant for Tinkerers (plan only; answers in)
branch: ccr-85b2e096-vve8w0
with: 
pr: 
mods: powers, kingdoms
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

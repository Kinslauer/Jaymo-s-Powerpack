---
status: in-review
task: Corpse blood drawn as red slabs beside the body (clip 2026-11-28 08-18-29)
branch: fix/corpse-cut-boxes
with: Claude Code
pr: 2365
mods: powers
versions:
started: 2026-11-28
owns:
  - src/client/java/com/jaymospowers/client/wounds/DressingsLayer.java
  - src/client/java/com/jaymospowers/client/costume/CostumeBody.java
  - src/client/java/com/jaymospowers/client/costume/CostumeCover.java
---
# Corpse cut boxes

**Task:** Andy: "the body here had the blood decals drawn all wrong". A dead villager's blood showed as big red slabs over and beside it.

## Notes
- Cause: `DressingsLayer` hung a mob's cut, linen, rag and splint boxes off its limbs at submit time, before Kitchen ragdolls the body as it's drawn. So on a lying corpse they stood where the standing limbs would be.
- Ruled out: `BloodCoatLayer`/`McaBlood`, which draw on MCA's own layer models with the same state.
- Left alone: `WoundMarksLayer` still draws on an MCA body's parent model.

## Done
A mob's pieces are now a worn model (`DressingsLayer.MobWorn`), posed as the body is drawn, ragdoll included. Built in CI only; not played.

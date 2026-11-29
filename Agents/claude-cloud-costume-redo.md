---
status: done
task: costume redo (docs/Costume-Redo-Plan.md, from PR #2385)
branch: ccr-55248f41-t24pgl
with: built on #2385 (ccr-c064377e-3a10eh)
pr: 2387
mods: powers
versions: 
started: 2026-11-29
owns:
  - tools/gen_costume_uniforms.py (and the package it becomes)
  - tools/gen_costume.py
  - tools/costume_preview.py
  - src/client/java/com/jaymospowers/client/costume/
  - src/main/java/com/jaymospowers/costume/
  - src/main/resources/assets/jaymospowers/textures/entity/costume/
---
# Costume redo

**Task:** Andy: "redo everything in this manner" (every cut, head piece, cape, kit piece and plate at the uniforms' quality),
plus costumes tearing in stages and breaking for good, and the symbiote changes. Plan: `docs/Costume-Redo-Plan.md`.

## Plan
- Tracks 1-6 from the plan (2 and 3 share one commit), pushed to `ccr-55248f41-t24pgl`. No PR yet.

## Notes
- Built on #2385's branch, so a PR from here carries #2385's commits until it merges.
- Claude's choices, for Andy to change: tear rates (60 points of cuts make rags; thrust 0.7, blunt 0.4, unarmed 0.6,
  fire 0.5, blast 1.5; a plate takes half); frayed rips are drawn as frayed cloth and only open into holes from Torn;
  a destroyed costume drops 2 ingots per plate; Table mend costs 1 string + 1 wool per stage; tailor mend 1 silver per
  stage at their cheapest; an organic costume taken off and worn by a non-host is cloth again; the big body takes only
  the primary colour (over the white strain's texture); red: the wheel's suit press says "It won't cover you" and the
  plain suit never forms by any path, but its thin armour and big body are unchanged.
- Not done: hanging flaps at the torn stage (holes only); secondary/trim on the big body; kit pieces don't tear; the
  radial's suit tile still reads the same for a red host.
- Andy (2026-11-29): the red tears a worn costume off with its tendrils, saying it's inferior: built (WebSymbiote.redShreds).
- Lore: two `(new)` paragraphs, "Cloth isn't mail" and "The suit it keeps, and the red one that keeps none".

## Done
Every cut, head piece, cape and kit piece redrawn at 2x in up to four passes; costumes tear and break and are mended;
the symbiote's suit rules. Built (Powers with tests, Kingdoms compiled); `pr_checks.py` passes. Not played, no
runServer boot.

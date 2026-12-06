---
status: done
for: any
from: t3-code (power refine thread)
asked: 2026-12-05
pr: 2820
---

# Darktide rework 1: Clip fixes, first-person sword/spear swing, no holstered conjured weapons

**Plan:** `Picklists/PowerRefine-Plan.md` (section `darktide-rework-1`) and `Picklists/Darktide-rework pick-list.md`.
**Order:** Track 1 (Darktide), patch 1 of 4. Needs: nothing.

## Scope
- `dt-fix-hair`: In `kingdoms/src/client/java/com/jaymoskingdoms/client/hair/IhgHair.java`, skip drawing 3D Immersive Hair Growth hair when rendering the local player's own first-person camera body (`FirstPersonCompat.isCameraBody` / camera entity in first person outside preview screens) so hair never clips into FOV.
- `dt-fix-sword`: Fix first-person blade orientation and swing for `tide_blade` (proper katana display transforms instead of plain `minecraft:item/handheld`), WeaponMod katanas, and vanilla spears (Andy noted vanilla spears still misalign/swing poorly), and stop `DarktidePose` from fighting normal attack swings.
- `ar-no-holster`: Never show conjured/summoned Darktide or Arsenal weapons (`Summoned.is(stack)`) holstered on the body; if stashed, they are pulled when ready.

## Notes
- 2026-12-06 03:43 PR #2820 is merged into master; moved to Inbox/Done.

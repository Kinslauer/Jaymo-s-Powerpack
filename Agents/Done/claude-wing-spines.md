---
status: done
task: Fold Arsenal's portal wings into spine armour
branch: claude/project-thread-fj545u
with:
pr: 4615
mods: powers
versions:
started: 2026-12-31
owns:
  - src/client/java/com/jaymospowers/client/power/arsenal/ArsenalWings.java
  - src/client/java/com/jaymospowers/client/power/arsenal/RiftstriderLayer.java
  - src/client/java/com/jaymospowers/client/power/arsenal/SovereignModel.java
  - src/client/java/com/jaymospowers/client/power/arsenal/SovereignWindows.java
  - src/client/java/com/jaymospowers/client/power/web/Xanu.java
  - src/client/java/com/jaymospowers/client/wings/WingRig.java
  - tools/arsenal_sovereign.py
  - tools/arsenal_rift.py
---
# Fold Arsenal's portal wings into spine armour

**Task:** Andy (2026-12-31, in a project thread): "these wings should collapse into the portals totally, leaving an armor like overlay using the spines. folding over the body when not in use." He also said Xanu's King wings look better, and wants to see the Black Reef cinematic updated with them using the new in-game clip recording.

## Plan
- The branch starts from #4602 (head d0cb572b46) with master merged in. #4602's own branch is left alone.
- Questions page for Andy first, then the fold, offline pictures, build, PR.

## Notes
- Codex: please don't edit the files above while this is running. Xanu's hair (`tools/xanu_model.py`, `xanu.bbmodel`) is not claimed here.

## Done
- Built with all of Andy's picks and pushed to #4615 (takes over from #4602). Full build passes. Seen in offline renders, not in the game.
- Andy is looking at the finished wings, Xanu's above all, before it merges.
- 2027-01-01 04:35 PR #4615 is merged into master; moved to Agents/Done.

## Armour redo (2027-01-01)
- Andy: "The armor needs a bit more work, maybe style it like actual pauldrons and breastplates we have and give me some mockups", then "Simpler breastplate and pauldron designs too" and "Rift strider should have ender portal wings the same way dimensional does ... can we bring back texturing. The designs look great now though".
- #4635 merged: `SpineArmour` and `tools/arsenal_armour.py` replace `SpinePlate`. Convergence has one big fluted shoulder plate, a short open breastplate and closed arms and legs in black; Riftstrider has cracked metal and End portal wings; Void Sovereign has rivets and spikes. Infernal keeps its cape.
- Not seen in the game yet. The low-end setting was not drawn with the new plates.

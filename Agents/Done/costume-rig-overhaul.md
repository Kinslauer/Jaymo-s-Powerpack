---
status: done
task: costume and Rig overhaul
branch: ccr-c064377e-3a10eh
with: 
pr: 2387
mods: powers
versions: 
started: 2026-11-29
owns:
  - tools/gen_costume_uniforms.py
  - tools/gen_costume.py
  - tools/gen_rig.py
  - tools/gen_rig_frames.py
  - tools/gen_rig_paint.py
  - tools/gen_rig_finishes.py
  - src/client/java/com/jaymospowers/client/costume/
  - src/main/java/com/jaymospowers/costume/CostumeDesign.java
---
# Costume and Rig overhaul

**Task:** Andy: costumes and the Rig were "extremely noisy and lack detail"; real uniforms with depth and detail,
Powerborne and Assassin's Creed in mind (ideas only). He picked three of four mock-ups (officer redone as medieval),
twice the texture detail, and the Rig power suit.

## Done
- New cuts Order Robe, Field Uniform, Man-at-Arms; new head pieces Order Hood, Field Cowl, Kettle Hat
  (tools/gen_costume_uniforms.py -> CostumeUniformMesh + 256px sheets; four passes: primary, secondary, trim, undyed).
- The old cuts' random grain and checker weave removed (gen_costume.py cloth_shade, plate sheet).
- The Rig's own suit sheet and its derived passes at 256x128 (UVs unchanged), no grain, light from above.
- Lore.md "(new)" paragraph: "Three uniforms on the tailor's table".
- Not tested in game: built only (no dev client run).

## Outcome
- 2026-11-30 Done. PR #2385 was closed unmerged; its work went into master through #2387 (which includes it), then #2391 (costume fixes, symbiote emblem) and #2395. Nothing from branch ccr-c064377e-3a10eh is left outside master.

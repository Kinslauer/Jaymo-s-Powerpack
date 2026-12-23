# fishing rods with a line that hangs and swings, after Actually 3D Stuff
- **The line hangs** from the tip of every held rod (plain, cane pole, spinning, ledger, metal, Tinkers) with its float and
  hook: straight down however the rod tilts, swinging as you look round, walk, jump and land. First person, third person,
  other players, villagers. Whatever bait is on the hook (and the dyed bead) hangs there before you cast.
- **Drag tightens it**: the tighter the rod's drag (sneak + scroll), the less it sways and the sooner it settles.
- **Hold My Items** (6.0.1, all rights reserved, downloaded from CurseForge/Modrinth, never carried) and **Actually 3D
  Stuff** (1.5, Arch1vways, MIT, fetched unchanged) join the pack. Hold My Items draws your first-person hands only while
  you hold the plain rod with its line in; from the draw-back to the line coming in, the cast, the rod's bend, the run and
  the reeling are ours as before. Actually 3D Stuff's own rod shows no bait, so the plain rod in first person doesn't
  either. Its 3D models sit just above our 3D items; `/texturelook vanilla` switches it off with the rest.
- Hold My Items' Inspect (C), animation editor (F8) and debug (F9) keys start unbound.
- Cost: a few quads per held rod and one small spring each, at most 24 swinging, within 24 blocks; in low-end mode the line
  hangs still.
- `client/fishing/{RodSwing,HoldMyItems}`, `mixin/{HeldRodModelMixin,RodSwingPreviewMixin}`, `tools/gen_rod_lines.py`.
- Built; the swing's numbers run outside the game; not played, and not tried with shaders.

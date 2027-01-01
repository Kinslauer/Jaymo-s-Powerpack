# Puddles & Floods

By **pigcart** (https://github.com/PigCart/puddles-floods, https://modrinth.com/mod/puddles-floods), MIT (see `LICENSE`).
Taken from commit `d3780c4` (1.1.6).

What Jaymo's Powers uses, and what was changed:
- The puddle block and its joined-up edge models (`core/wet/PuddleBlock`, `models/block/puddle*`): a second, tinted block
  for blood and potions, and a low shape for dirt paths.
- The map that says where puddles gather (`jaymospowers/puddle_map.png`) and the rule for flat ground
  (`core/wet/Puddles`): the server works out the same puddles, so guards hear them and lightning runs through them.
- The step sounds (`sounds/immersive/step/puddle_1` to `4`).
- Puddles from snow, drips, cauldrons and potions (`client/wet/PuddlesClient`): kept on each player's own side.

Left out: its settings screens and commands, puddles from flowing water, and floods (planned, after the river fix).

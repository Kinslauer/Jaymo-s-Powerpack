# Server starts again: Starlight cave moss loads
- **The server starts again** (it stopped at "Failed to load registries" after Eternal Starlight part 10, #3455).
- Cave moss veins are a spreading vine (`GlowLichenBlock`, like the crystalfleur vines), which the cave moss vein
  feature (`minecraft:multiface_growth`) needs; a plain `MultifaceBlock` failed to parse.
- The cave moss and hanging fantagrass columns named state providers that didn't exist: they now live in
  `worldgen/block_state_provider/` (`cave_moss_plant`, `hanging_fantagrass_plant`), as vanilla's cave vines do.
- Built; a scan of every worldgen file of the three mods finds no other dangling provider name. The Deck start is the
  in-game check.

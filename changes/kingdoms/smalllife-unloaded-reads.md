# Bugs and mice no longer freeze the server in new land or open loot chests
- **Freezes at sea**: the bugs-and-mice spawner (every 5 s round each player) read land beside the player that was still
  being made, so sailing into new land the server sat 3-5 s waiting for it. Crickets, snails, moles and roaches now only
  pick spots on land that is made and loaded (their biome read without loading land), and a mouse only comes out
  beside a store whose side is loaded.
- **Loot chests stay unrolled**: looking for grain, mice read every chest and barrel near the player, which rolled the
  loot of structure chests nobody had opened (a shipwreck's treasure map then searched far land for its treasure, and
  the chest's update loaded neighbouring land). A store whose loot isn't rolled yet is now passed over.
- `SmallLife.groundNear`, `roaches`, `stores`. Built; not played.

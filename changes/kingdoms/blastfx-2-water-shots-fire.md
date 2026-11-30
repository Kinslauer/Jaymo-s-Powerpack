# Blast effects 2: water splashes, grape and chain looks, shell embers, blasts under water
- **Hits on water**: a cannonball, ship's shot, mortar shell or mangonel stone that comes down on water throws up a tall
  white column of spray that rains back down, and a ring of foam spreads out on the surface. A shell's column is the
  tallest (about 9 blocks), then mortar, heavy, stone, round, fire; grape and chain only spurt. Ship near-misses now
  read from the deck this way, and they shake the deck a little. Wall cannons, field guns and mangonel stones used to fly
  on through water to the bottom: now they burst on the surface. Shells keep their flash over the water; a fire ball
  goes out in a puff of steam.
- **Grape** kicks up a spray of small dirt puffs across its spread (little splashes on water). **Chain** that strikes
  wood (logs, planks, wooden doors, fences, stairs, slabs, a ship's timbers) throws splinters of that wood.
- **Shell embers**: once a shell's crater (cannon shell, ship's shell, field mortar shell) is dug, up to 4 fires are
  left burning on its outer ring, only where fire may spread and never under water. No fires where the crater itself
  isn't dug (mob griefing off, a wall gun's own land).
- **Water soaks up blasts**: a cannon or mangonel crater under water reaches 60% as far and breaks at most 40 blocks.
  Vanilla TNT and creepers under water, which broke nothing before, now break the blocks within 60% of their reach that
  they can beat, nearest first, at most 40 (`mobGriefing` off still keeps a creeper's blocks). A ship struck below her
  waterline is still holed, but each plank past the first (heavy shot's pierce, a shell's burst) goes only 60% of the time.
- Classes: `sailing.ImpactFx` (water and ship flags, `surface`, `hitShip`), `client.ImpactFxClient` (column, ring,
  grape kicks, splinters), `sailing.Bombardment` (embers, underwater craters), `sailing.ShipShot`, `sailing.Ship.pieceAt`,
  `Cannonball`, `SiegeStone`, `mixin.sailing.UnderwaterBlastMixin`.
- Built; not played.

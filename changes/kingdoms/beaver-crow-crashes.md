# server crashes from beavers, crows and anacondas
- **Beavers**: any beaver stopped the server within seconds of loading ("Can't find attribute minecraft:tempt_range"): it
  follows a player holding logs, but was built without the range it notices them from. It now has an animal's usual 10
  blocks (`Beaver#createAttributes`).
- **Crows** on a new river bank or beach stopped the server ("Requested chunk unavailable during world generation"): their
  spawn rule looks for crow land 32 blocks off, past the chunks it may read while one is being made. It now asks the world's
  biome source there (`FarBiomes#at`, as `TavernLodges` did); where crows spawn is unchanged.
- **Anacondas** (Alex's Mobs) in a new river had the same fault (`Anacondas#jungleNear`), fixed the same way.
- Game tests: `TemptRangeTests` (every Kingdoms and Powers mob that follows held food has the range) and `ShoreSpawnTests`.

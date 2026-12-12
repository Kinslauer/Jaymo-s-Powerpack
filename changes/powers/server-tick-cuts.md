# Less server work at sea: Flowing Fluids' sea level, faster mob and spawn checks
- **Flowing Fluids knows where the sea is**: in the stacked world it read the sea level as far up the sky, so it treated
  the whole sea as rising water and spread thin sheets of water over the open sea one block above the surface, which
  kept the server busy. The sheets drain within a few minutes of a player coming near and stop forming. Ocean, river,
  beach and swamp water above sea level now behaves as Flowing Fluids normally has it (no refill in dry weather).
  `mixin/freeze/FlowingFluidsSeaLevelMixin`, `compat/Stacked.seaLevel` (safe from world-generation threads).
- **Water reach, and it holds**: water moves only within 32 blocks of a player (was 64), and Flowing Fluids' auto
  performance runs at medium quality (water looks 3 blocks for an edge to fall off, not 4; Nether lava spreads 3, not 4),
  Andy's picks 2026-12-11. The reach is now put back at the start of every tick, so a performance change no longer lets
  all loaded water flow for up to 5 s. `core/FlowingFluidsPreset` (preset v2, written again once), `compat/FlowingFluidsCompat`.
- **Same results, less work** (nothing a player sees changes):
  - Fish of Thieves' magma check uses the game's section-skipping block search (`mixin/fishofthieves/MagmaSensorScanMixin`).
  - Enderscape's ambient voiding is only looked up in and near the Beneath (`mixin/enderscape/AmbientVoidingMixin`).
  - Unloaded Activity reads the time of day once a tick per level, not once per chunk (`mixin/freeze/UnloadedActivityDayTimeMixin`,
    `ServerLevelDayTimeMixin`, `ClockMovedMixin`, `core/DayTimeCache`).
  - Aether edge guard checks the realm before its collision probes (`aether/EdgeGuard`, `Stacked.inQuick`).
  - Spawning skips a band more than 128 blocks above or below every player (`mixin/BandSpawnNearPlayersMixin`), and reads
    band heights and CustomChunks' spawn surface without looking the chunk up again (`mixin/customchunks/BandSpawnSurfaceMixin`).
  - Lithostitched's environment layer filtering is worked out once, not on every lookup (`mixin/lithostitched/TimelineLayersOnceMixin`,
    `compat/LithostitchedTimelines`).
  - `@e[type=X]` selectors (datapacks such as Incendium, Stellarity and Hostile Mobs) walk only that type's entities
    (`mixin/EntityTypeIndexMixin`, `mixin/SelectorTypeScanMixin`, `core/SelectorTypeScan`).
- **Dynamic Waters port**: mobs in water look the river current up a few times a second instead of every tick (the
  push still applies every tick; players still every tick), and river spawns skip the river lookup in the open sea.
  `ports/dynamicwaters` `LivingEntityMixin`, `SpawningEvents`.
- Built (Powers, Kingdoms, Dynamic Waters); not played. Savings estimated from a spark profile; to be measured again.

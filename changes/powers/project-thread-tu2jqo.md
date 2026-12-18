# Faster new land: carver biomes and Dynamic Waters' biome checks worked out once
- **Carvers**: our stacked world generator (Custom Chunks) hands each layer no region, so vanilla's per-chunk carver
  biome cache was skipped and every chunk asked the climate noise again for all 17x17 neighbours (76 CPU seconds in the
  Deck pregen profile of 2,209 chunks). The answers are now kept per world generator and random state and reused
  (`core/CarverBiomes`, `mixin/customchunks/CarverBiomeCacheMixin`).
- **Dynamic Waters** (our MPL port, now 13.1.1-26.3-jaymo.2): its river-mouth and ocean checks asked the climate noise
  for the same spots over and over (177 CPU seconds in the same profile). `ClimateAccess` now keeps one answer per 4x4
  column and height, kept apart for "generating rivers" or not, and dropped with the world; samplers are kept for up to
  4 random states so stacked layers don't remake them.
- Both answers are the same as before, so nothing in the world changes. Built; not played. The pregen is measured again
  on the Deck once this is there (Andy's pick).

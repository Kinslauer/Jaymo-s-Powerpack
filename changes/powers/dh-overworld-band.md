# Distant Horizons draws the Overworld, not the Aether overhead
- In a stacked (One Dimension) world the Overworld, Cloud Sea, Aether and high sky are one tall level, and Distant Horizons
  read each chunk's whole column, so its far terrain was the Aether's islands and the Cloud Sea's banks in the sky instead
  of land out to the horizon. `mixin/distanthorizons/DhChunkBandMixin` clips ChunkWrapper's lowest/highest non-empty heights
  to the Overworld band (`compat/DhBand`, read through `Stacked.realm`), which also bounds DH's height maps and light.
  Non-stacked worlds and other dimensions are left whole; nothing happens without Distant Horizons.
- Far terrain already saved keeps the old shapes until the Distant Horizons data folder is deleted.
- Built; not played.

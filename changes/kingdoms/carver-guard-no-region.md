# New worlds generate again: Structure Lib's carver guard and stacked worlds
- **A new world finishes "Preparing level" again.** Moog's Structure Lib 4.1.1 (#3498) guards cave carving around
  its structures and reads the guard from the world-gen region; CustomChunks' StackedChunkGenerator carves with no
  region, so every new chunk failed at the terrain step and the server hung waiting for spawn (Deck, 2026-12-16).
- `mixin/moogsdata/CarverGuardNoRegionMixin`: with no region, no guard; the caves carve as they did before 4.1.
- Built; the Deck start is the in-game check.

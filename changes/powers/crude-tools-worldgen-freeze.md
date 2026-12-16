# Server no longer freezes when a structure spawns an armed skeleton
- **Fixed a server freeze** a minute or two into a new world: a wither skeleton placed with a fortress piece got
  its stone sword made a crude tool, which read the ground under it from the chunk still being generated; the
  world-gen worker and the server thread then waited on each other forever (Deck, 2026-12-16).
- `CrudeTools.rock` reads the ground only from a chunk that's already whole (`getChunkNow`, which never waits);
  a mob armed while its chunk is still generating gets a plain stone head.
- Built; the Deck start is the in-game check.

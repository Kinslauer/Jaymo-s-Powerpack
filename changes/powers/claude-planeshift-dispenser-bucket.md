# A dispenser emptying a bucket no longer crashes the server
- **Dispensers and buckets**: Planeshift, the library One Dimension's stacked worlds run on, hooks every emptied bucket
  so one poured through a plane lands on the far side, and it crashed the server whenever a dispenser emptied a water
  or lava bucket (it looked for the player pouring it, and a dispenser has none). The Deck crashed this way twice on
  2026-12-06, the second time 74 seconds after a restart. The pack now ships Planeshift 1.1.1 with that one hook fixed
  (`ports/planeshift`, CC0; `planeshiftJar` in `build.gradle` replaces its CurseForge file): a dispenser's bucket is
  emptied as in the plain game; buckets poured by players work as before.
- Built; the fixed jar was checked (only the hook and its version differ from CurseForge's). Not run in a game or on
  the server.

# Time Stop's look and glyphs for a film - two small doors for Jaymo's Kingdoms' teaser film

- Andy (2026-12-23), of the Reason teaser's frozen field in the game: Time Stop there should look and sound as a
  Chrono's does in play, with the glyphs following the knight who walks through it.
- Nothing changes in play. `ChronoTimeStopClient.film(boolean)` puts the stopped clock on the screen and in the ears
  (the tint, the bell and the ticking going in; the flash and the chime coming out) without a Chrono having cast it,
  and `ChronoGlyphs.mark(Entity, boolean)` hangs the glyphs and their shimmer on something that isn't a player.
  Kingdoms calls both only while its film plays, and takes both away when the film ends or is skipped.
- Cost: none unless the film is playing; then what one Chrono's Time Stop costs.
- Classes: client `power/chrono/ChronoTimeStopClient`, `ChronoGlyphs`.
- Seen in a dev game in the cloud with Kingdoms' film: the drained-gold tint and the glyphs come on with the stop and
  go with the start. Not tested: by ear (the cloud has no sound), under a shader pack, in the full pack.

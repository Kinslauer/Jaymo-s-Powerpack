# joins no longer hang while villages wake into kingdoms
- **Fix**: joining the server right after a restart hung for a minute and then dropped ("Disconnected"), and once the
  server shut itself down (watchdog, 2026-12-02 19:34). The village waking (`TownWakes`) read each kingdom seat's biome
  with `level.getBiome`, which loaded far chunks on the server thread behind the waking town's own land being made.
- `Loaded.biome`: a chunk's biome when it's loaded, else the generator's, never loading anything. `TownWakes` uses it
  and remembers each seat's land; Havens (and its shore check), `Palette.at`, Library, Focus, D&T and VillagersPlus
  buildings and goblin camps read seat biomes the same way.
- The village waking now waits while anyone is on or joining, like Chunky's pre-generation: its land kept the Deck's
  worldgen threads busy, so a joining player's chunks waited behind it. A town being made ready is let go and looked
  for again once nobody is on.
- Built; not played.

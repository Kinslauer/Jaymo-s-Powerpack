# Pack optimization picks: no join and leave freezes from Distant Horizons, quieter particles, faster start
Andy's picks from the optimization video audit (2026-12-18), measured in his Prism logs (Jaymo's stall watch, Dec 12-18).
- **SeedGen out of the pack**: joining the Deck froze the game 10 to 23 seconds on 8 of 9 joins while Distant Horizons
  SeedGen built a world generator it then couldn't use there. Removed from the pack and from CurseForge profiles
  (`removedIdsFromProfile` seedrenderer).
- **Distant Horizons leave freeze** (1 to 26 seconds on every leave): while low-end mode hides it, chunks round you are
  no longer turned into far terrain, so its workers have nothing to finish when you leave; its forced garbage
  collection on leaving is skipped always (`client/mixin/dh/DhSharedApiMixin`). Its worker threads go from 8 to 4 once
  per install, never raised (`client/PerformancePreset`).
- **Particle Core off-thread ticking off** once per install: Make Bubbles Pop and Subtle Effects made C2ME log "accessed
  from a different thread" errors until Particle Core turned it off itself; its culling stays on, so nothing looks
  different.
- **ModernFix** builds each mob's renderer the first time that mob is drawn instead of all at start (about 24 seconds
  at start), and its copy of the biome temperature change is off (Lithium's made it skip with a warning). These count
  from the second start after updating.
- **TaCZ Overhaul port**: nearby players hear your reload again with "broadcast first-person gun sounds" on. Its own
  reload-sound redirect lost to the magazine escrow redirect on the same call and was skipped at every start; the
  sound now goes out from the escrow redirect (`vn.taczdof.extras.ReloadBroadcast`). Port version 2.1-26.3-jaymo.2.
- Built; not played. ModernFix's mob renderers shipped without a test, by Andy's pick: watch for a mob, armour layer,
  corpse or MCA villager that draws wrong or not at all, and a short hitch the first time a new mob comes into view.

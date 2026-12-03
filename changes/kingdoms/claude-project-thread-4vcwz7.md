# the village waking runs in singleplayer again; fewer far land reads on the server thread
- **Fix**: since the join fix, the village waking (`TownWakes`) held off whenever anyone was on, so in singleplayer no
  village ever woke into a kingdom. It now waits only while someone is joining, and for a minute after.
- `Loaded.biome` now blends between biome cells the way `level.getBiome` does when the land isn't loaded, so a seat near
  a biome border reads the same loaded or not (wood, focus, building style).
- A sweep found more server-thread code reading land far from players, which can freeze the server the same way. These
  now skip land that isn't made and loaded and try again later: house beds (`Homes`), stolen-crown vaults
  (`StolenCrowns`), troll quarries (`TrollHolds`, the same structure read that crashed `Provenance`), keep colours,
  creeper-ward rewinds, carriage outskirts, visitors' roams, sextons' lanterns, ogre hoards (`TribePacts`), festival
  bursts, glow-wood giants, haven banners, landing yards, town trades' water check, captors' stash, tale candles and
  graves (`TaleWays`, `TaleAfter`) and builders' spawn spot.
- Left as they were: milestone roads, the Passage perk, the last-resort start and Forest Ranger deliveries, which load
  a far place on purpose for the player to go to; the vampire's far crypt, the Speakeasy cell and the whalers' harbour
  pick, which need a design choice.
- Built; not played.

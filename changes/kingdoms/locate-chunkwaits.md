# /locate and new land no longer freeze the server
- **/locate structure** no longer holds the server: it predicts where the structure starts (the same Scout the explorer
  maps use, which makes no chunks) instead of making every likely chunk, nearest first over vanilla's radius, in the
  realm the player stands in (the Nether band finds Nether structures), and gives up after 5 s with "not found" (the
  log says it ran out of time). On the Deck a village /locate had held the server 129 s and then 89 s, and everyone on
  timed out. Strongholds still use the game's ring search, and a tag that mixes them with others gives the nearer
  answer. It runs ahead of Integrated API's and Repurposed Structures' 2000-ring searches for their tags.
  `LocateScoutMixin`, `Scout.locate`, `Stacked.ground`/`searching` (any realm), `PoolPick` (realm-aware).
- **Arriving in new land** (a /tp, a fast ride) no longer holds the server while the land is made: `isLoaded` is also
  true of a chunk that is still generating, and reading one waited for it. The per-tick looks now ask `Loaded.made`
  and skip land till it's made: villagers mending glass (`GlassMend`, 27 s on the Deck), the sights NPCs see
  (`Surroundings.ray`, 5 s), Hearthstead's village life (`HearthsteadMadeChunksMixin`, `HearthsteadVillageMadeMixin`,
  3 s; its one-time village sweeps wait for land on its way instead of missing it: `HearthsteadLifeSweepMixin`,
  `HearthsteadAmbienceSweepMixin`), and about 160 more guards across Kingdoms found by a sweep (quests, guards,
  camps, hordes, groves, takers, meals, tales and more). Where a one-time roll used to wait for the land, it now waits
  a tick for it rather than spend the roll (`Takers.pick`, `Groves.home`, `Hordes.arc`). New `Loaded.beingMade`.
- Built; not played. The Deck start is the in-game check: /locate a village, then /tp past the pregen border.

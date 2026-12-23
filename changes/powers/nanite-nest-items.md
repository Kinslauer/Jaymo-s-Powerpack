# Things to make from a nanite nest

- **Shardling Crystal.** Shardlings leave one now and then. It makes softly glowing violet Shard Glass and panes, and Shard Arrows that burst into
  five shards on whatever they hit.
- **Moss Trap.** From a Lurker's Jaw and Bloom Moss. It looks just like moss until something steps on it without sneaking, then it bites, holds them
  for two seconds and gives a redstone signal.
- **Sentry Eye.** From a Sentry's Lens. It gives a redstone signal while it sees what it watches for. Right-click it to pick monsters, players or any
  creature.
- **Storms on Lattice.** Lightning charges Lattice, and the Lattice joined to it, for a minute. It blazes, gives a full redstone signal and feeds
  energy to the nanites of anyone beside it.
- **Lattice trees.** A nest's heart leaves a seedling or two when you freeze it to death. Plant one and it grows a tree of Lattice and glowing
  Glimleaf, which drops more seedlings. Nothing spreads from it.
- Cube Blooms and seedlings can go in flower pots.
- Technical: new `MossTrapBlock`, `SentryEyeBlock`, `ShardArrow`, `LatticeStorms`, `LatticeTreeFeature` and `GlimleafBlock`. Ported from Nanotech Body
  (MIT). Lightning only reads the sections that hold Lattice. Six game tests cover them; not seen in a game yet.

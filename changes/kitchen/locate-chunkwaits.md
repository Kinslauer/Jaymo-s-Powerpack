# New land no longer freezes the server
- Ten server-thread looks at the land (water quality and sources, corpses and scavengers, farmhands, olive leaves,
  interactions, spring shallows) now skip a chunk that is still being made, instead of holding the server till it's
  done (`isLoaded` is also true of a chunk still generating). They ask `Loaded.made`.
- Built; not played.

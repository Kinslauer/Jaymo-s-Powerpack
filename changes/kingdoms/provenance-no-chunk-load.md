# loot provenance no longer freezes the server loading far chunks
- **Fix (server freeze):** stamping where loot came from read the structure at the drop through the game's own lookup,
  which loads (or even generates) the chunk every nearby structure starts in, on the server thread. A mod that test-rolls
  mobs' loot tables (Animal Weights, for a crow far from players) made it wait on such a chunk past the 60 s watchdog,
  and the Deck's server shut itself down (2026-12-02). Provenance now reads the biome and structure only from chunks
  already made and loaded (`Loaded.structureWithPieceAt`, new); a find whose structure's start chunk isn't loaded is
  stamped without the structure.
- Classes: `Provenance`, `Loaded`.
- Built; not reproduced or played in game.

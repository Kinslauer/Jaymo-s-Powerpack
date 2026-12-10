# Structure checks and town fitting no longer hold the server up while land is being made
Kingdoms' checks of which structure someone stands in (the journal's places, the old ruins' folk and their maps, the
desert pyramid's sand worm, the fortress knight, witch huts' thralls, hanging-tree nests, mineshafts, hermitages,
Illager structures, trade cities' coin, the pilgrims' road, taverns' adventurers, echoes and place films) now read only
land that's already made and loaded, so they never make the server wait on chunks still being generated when someone
arrives in fresh land. A structure whose middle isn't loaded yet is noticed a moment later, once it is. Fitting a newly
found town's trades now waits while the server is behind, and keeps only the land the town needs loaded (at most 7
chunks round its middle, down from 12).
- Classes: `Loaded` (new `structuresWithPieceAt`), `JournalLog`, `oldage.RuinFolk`, `beasts.SandWorm`,
  `nether.FortressKnight`, `monsters.WitchThralls`, `monsters.corpse.CorpseEaters`, `mineshafts.Mineshafts`, `Hermits`,
  `IllagerTongue`, `TradeCities`, `Pilgrims`, `Adventurers`, `Echoes`, `films.PlaceIntros`, `TownFitting`.
- Built; not played.

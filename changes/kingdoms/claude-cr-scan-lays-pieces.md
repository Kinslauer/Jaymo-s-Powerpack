# Country Roads' village scan no longer holds up world gen
- **Fix**: Country Roads checks whether a village really lays its pieces before it plans a road to it. That check ran a
  second full structure generate per village, and that also ran Dynamic Waters' river check, which builds the watershed
  tiles round every village looked at, including villages far past the made land. On the Deck (crash 2026-12-02 22:42)
  one such village held Country Roads' scan for minutes. Every chunk worker waited on its road plans until the watchdog
  stopped the server. The check now lays the pieces of the place Country Roads has just found, as the game does, without
  finding the place again or running the river check (`VillageOracleRoadPoolMixin`).
- A village Dynamic Waters would move off a river now counts as standing for Country Roads' roads, as it did before the
  check was added. Kingdoms' own village searches (`PoolPick.winner`) still run the full generate.
- Built; not played. Not measured on the Deck.

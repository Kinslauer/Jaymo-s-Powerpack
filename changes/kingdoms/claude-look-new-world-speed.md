# A new world's spawn land no longer waits for Country Roads to plan every road round it
- **Joining a new world**: Country Roads holds each new chunk until the roads near it are planned, and lets it go only
  once the server has waited on chunks for two seconds. It hears of that wait only when the server thread blocks on a
  chunk, but vanilla's join step ("Preparing spawn area") waits on the spawn chunks across ticks, so Country Roads never
  heard of it and held the spawn land until every road round the spawn was planned: 8 of the 9 minutes a new world took
  to join on the Steam Deck (2026-12-06 log: "Loading 0 chunks for player spawn" at 10:31:52, "Time elapsed: 547108 ms"
  at 10:39:41). Now, while a player waits on their spawn chunks, Country Roads is told the server waits on each of them
  (`CountryRoadsJoinWait`, `PrepareSpawnRoadWaitMixin`), and its notes of that wait are kept from tick to tick
  (`RoadGateJoinMixin`). After two seconds the land round the spawn is made without its roads, which Country Roads paints
  in once they are planned, and without a wayside camp, as it already does for any chunk the server thread waits on.
- Only with Country Roads in the pack. Joins into land already made are unchanged.
- Built; not played. Not tested on the Steam Deck or in any new world: the join time after this is unmeasured.

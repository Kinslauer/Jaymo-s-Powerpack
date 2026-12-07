# no more server freezes from deer, night lights, pulse trees, snow, captives and small life waiting on new land
- **Fewer freezes on the server**: six things that look at the land round a player or mob each tick no longer wait for a
  neighbouring chunk that is still being made. The server held still 1-6 s at a time on them (caught on the Deck):
  a deer smelling you on the wind (`Winds.shelter` via `ShyDeer` / `WolfStalkers.windShare`), a folk fetching a light
  at night (`NightLights.find`), mana drawn from pulse trees (`PulseSprings.draw`), snow drifting (`SnowGround.drift`),
  a captive's dungeon room (`Captives.roomSpot`) and small life counting farmland (`SmallLife.farmland`).
- Land not made yet counts as open to the wind, and as holding no pulse trees, fires or farmland; a captive's room is
  tried again later. All use `Loaded.made`.
- Built; not played.

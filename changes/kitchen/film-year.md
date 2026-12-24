# a film can show a season on your screen

- For the Reason teaser's four seasons shot in Jaymo's Kingdoms (Andy, 2026-12-23: "The game's seasons only: fresh
  green, high summer, gold and rust, then snow. The film runs the year over that one street on my screen"). Nothing a
  player meets changes: the world's own season, its crops, weather and calendar are untouched.
- `SeasonTints.show(part)` makes the leaf and grass colours on this screen those of one part of the year (0 to 11),
  in every land, until `show(-1)` gives them back to the world's own season. It redraws nothing itself: whoever calls
  it redraws the chunks it wants turned. Kingdoms reaches it by name, so either mod still loads without the other.
- Cost: one number read where the colours are worked out; nothing when no film shows a season.
- Class: client `season/SeasonTints`.
- Played in a dev game in the cloud with the teaser's city shots (the street's trees go from green to rust to
  winter and back to the world's own when the film ends or is skipped). Not tested: under a shader pack, in the full
  pack.

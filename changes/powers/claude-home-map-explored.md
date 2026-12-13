# home's map shows explored land
- **Home from deep space**: where you've explored, home's ball shows the land as it really is: each spot takes the map colour of its real top block (what's been built, cut down or flooded) whenever its chunk loads or unloads, and the change reaches everyone a few seconds later. Seas keep the map's own colour so explored and unexplored water match. Unexplored land still shows the generator's picture.
- Kept in the world's folder beside the map (`jaymospowers/home_map_seen.bin`).
- Classes: `HomeMapSeen` (new), `HomeMap`, `HomeMapClient`.
- Built by the PR checks; not played. Unchecked: how explored land looks beside the generated colours (map colours are flatter), and that stacked worlds read the Overworld's ground, not a sky island's.

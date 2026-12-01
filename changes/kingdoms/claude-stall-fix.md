# The server no longer stops while it looks for towns to wake, or waits for land being made

- **Waking towns into kingdoms**: the search for each land's next town runs on a background thread. Laying out one village spot can't be left half done, so on the server's tick it stopped the game however small its share; on the Deck it was running through stalls of 20 s and more. The lands with no town left, and the spots where no such town starts, are saved with the world, so a restart doesn't look through them all again (a changed set of villages, spawn or seed starts afresh). New `TownSearch`; `TownWakes`; `Scout` (its sliced search is gone).
- **Lightning, falling trees**: the look for a lightning rod, and for the leaves and bee nests of wood coming down, leaves out land still being made. `Storms`, `Trees`, `FallingTree`.
- A land an already made town stands in is told by the seed's draw alone now, not by what's stored in the chunk.
- Built; not played. Stalls measured on the Deck 2026-11-30 (flight recorder), not measured again with this.

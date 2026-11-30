# Waking towns into kingdoms no longer freezes the server while it looks for the next town
- The search for the next Epic town to wake into a kingdom is done a little each step (about 15 ms every 2 seconds),
  not in one go. In one go it took the server past its 60 s watchdog (Deck crash 2026-11-29 20:17): every village spot
  still in the draw within eight spacings of spawn is laid out in full to see which town wins it. The answer is the
  same: the nearest town first.
- Classes: `Scout` (`Search`, `search`; `find` uses the same search in one go), `TownWakes`.
- Built; not played.

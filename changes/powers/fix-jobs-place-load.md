# Sora's blade display no longer reads unloaded land off disk
- **Server freezes**: its search for nearby points of interest only runs once the land round the player is loaded,
  so it never waits on the server thread for land read from disk (part of the 2026-12-03 22:30 Deck crash fixes).
- SorasBladeDisplay.
- Built; not played.

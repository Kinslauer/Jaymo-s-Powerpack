# Pack: newer C2ME, and Neruina against crash loops
- **C2ME** 0.4.2-alpha.0.106 -> alpha.0.126, the newest 26.3 build (Andy's Calcite pick, 2026-12-11). Moved to
  packModsNoCf until its CurseForge file id is looked up.
- **Neruina** 3.3.5 (MIT) with its library **Configurable** 3.5.3 (MIT): a mob, item or block entity that throws
  while ticking is stopped and logged instead of crashing the server, so one broken thing can't crash-loop the Deck.
- Both resolve from Modrinth; not run in a game or on the Deck yet.

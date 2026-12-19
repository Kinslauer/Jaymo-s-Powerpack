# Boss bars go away when you die, change dimension or the boss unloads
- The Master of the Abyss (Demon Lord), Z Fighter tyrants, Future mechs and Sky Tears kept their boss bar on your screen after you died, went to another dimension, or their chunk unloaded; it stayed until the boss died or you logged out. They now drop it when you stop seeing them, as the Aether bosses already did (`stopSeenByPlayer`).
- The room and fight bars (ruin bosses, Reef King, web hive boss, Z Fighter invasions, Malgrin) now take off anyone who died or left the level (`core/BossBars.prune`).
- Built by PR checks; not played.

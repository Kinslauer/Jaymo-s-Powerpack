# The server no longer keeps made land in memory for waiting villagers
- **Memory**: every mob made with new land remembered the whole piece of land it was made in until it joined the world.
  Villagers and zombie villagers of a new village wait for MCA to swap them, and with nobody near they waited for ever, so
  making the map ahead of time filled the server's memory until it stopped (twice on 2026-12-24). They now remember
  only the world itself (`MobFinalizeSpawnMixin`).
- Found in a memory dump of the Deck server, where about four in five of the chunks held were held this way. Game test:
  `readiedMobsKeepNoLand`. Not yet run through a long pre-generation.

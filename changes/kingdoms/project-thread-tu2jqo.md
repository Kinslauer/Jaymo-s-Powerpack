# Cave maps search in a quarter of the steps, same reach
- Alex's Caves' cave map search runs on the server thread, taking every tick's spare time (at least 10 ms a tick)
  until it ends. It now takes 75,000 steps of 128 blocks instead of 300,000 of 64: the same reach (about 35,000
  blocks, Mohknee included) in a quarter of the server's time per map. Cave biomes are about 300 blocks across, so a
  128-block step still finds them. Set when the server starts while the config still holds Alex's defaults or our
  old 300,000 (`AlexsCavesCompat`). Andy's optimization pick, 2026-12-18.
- Built; not played.

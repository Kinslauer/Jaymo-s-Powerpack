# Faster world generation and village ticks
- **World generation is faster.** Farms, mines, stables, watchtowers, homesteads and ruins that must stand near a
  village no longer work out the ground under every nearby village site again for each chunk: each site's land is
  worked out once per world and kept. A spark profile of the Deck's pre-generation put this at about 11% of all
  world-gen time.
- **Hearthstead's villages cost less each tick.** Hearthstead read its options file from disk every time it checked
  an option, and its village life checks every tick. Kingdoms now keeps the options and reads the file again at most
  every 5 seconds, so editing it still takes effect.
- Built; the Deck start is the in-game check.

# guns no longer crash the game beside Hold My Items
- **Every TaCZ gun** (our flintlocks and muskets, and the modern ones) crashed the game when it came into your hand in
  first person, and again on every join while you held it. Hold My Items and TaCZ share one Lua engine, and Hold My Items'
  safety check answered "nothing" to TaCZ's own gun scripts when they asked how much ammo there was. TaCZ's own methods
  now skip that check; Hold My Items' scripts are still checked (`client/mixin/tacz/HmiLuaSafetyMixin`).
- Checked in the game with both mods in: a wooden bayonet musket and an AK held in first person, no crash.

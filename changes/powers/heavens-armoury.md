# Heaven's Armoury - a Divine-born Arsenal user's ultimate
- **Heaven's Armoury** (`power/arsenal/HeavensArmoury`), after two of God Wand's abilities (Andy's ask, 2026-12-27). For a
  Divine-born with the Pocket Arsenal, ascended and at the last rank of training (or anyone in creative). Sneak + hold C for two
  seconds while a gold ring shows where it will fall (up to 64 blocks out), then let go. Plain C is still the Hundred Blades and
  sprint + C still the Rift Seal.
- A wall of six-sided golden gates opens behind you, and swords rain for six seconds over 18 blocks. They rise out of the ground and
  gather into one blade, **Skysunder**, in your hand. Aim it and press C (it goes by itself after five seconds): a cone of light
  96 blocks long and 22 across at its far end.
- Nothing hurts you while it lasts. Ordinary foes die in it. A boss loses at most an eighth of its health to the rain and a third in
  all; another player at most 7 hearts, and nothing where they can't be hurt by you. Allies, your own beasts, villagers and
  Kingdoms' folk (unless they are outlaws or after a player) are spared. Ten minutes between two; Sneak + C says how long is left.
- The light tears the ground out and it all grows back, dropping nothing (`TerrainReturn.tear`). It leaves ores, chests, water,
  doors, anything as hard as obsidian and all settlement land, and digs nothing with mob griefing off.
- Cost: no sword is an entity. The server looks for foes twice a second and digs at most 400 blocks a tick within 3 ms. Clients draw
  about 9,500 flat quads at the busiest, a quarter of that in low-end mode.
- `SunderCone` (the cone and the digging) is ported from God Wand 1.11.2 by HyIsNoob, MIT; `licenses/god-wand/LICENSE` is brought up
  to date. None of its art, sounds, music or names are used.
- Game tests: the boss's share, who is spared, what the light may dig, and who has it. Not played: the look, the feel and the
  frame rate on the Deck are unchecked.

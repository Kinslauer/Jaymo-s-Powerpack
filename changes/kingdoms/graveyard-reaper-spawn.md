# The Reaper comes out on its own
- **Reaper**: it now spawns in dark forests and dead lands in the dark, one or two at a time, rarer than ghouls (weight 3, The Graveyard wrote 5 with groups of 2 to 3). Until now it came only from its egg, because The Graveyard shipped it switched off.
- Existing `config/graveyard/graveyard.json5` files that still hold the old reaper settings take the new ones once, with a log line; a reaper entry anyone changed by hand is left alone. Setting `mobs.reaper.enabled` to false still turns it off.
- `ConfigSchema` (reaper defaults), `ConfigFiles.turnReaperOn`.
- Built by the PR checks only; not played.

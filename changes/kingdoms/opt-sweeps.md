# Free blows, settled logs and the gift-eater look only at the mobs that matter
- Nothing changes in play.
- Free blows (breaking off, polearms holding the line) look only at the loaded mobs that can strike at all, instead of every entity in every level each tick, and reuse last tick's map rather than making a new one (`Opportunity`).
- Walking into a settled log looks only round the settled trees, instead of at every entity in the level every four ticks (`SettledTrees`).
- The gift-eater looks for a gifted villager to eat from with a search for villagers within his reach, not a walk over every entity (`GiftEaters`).
- Built by PR checks; not played.

# Loot and gear drop where no body is left
- **Fix**: a mob that died where Kitchen leaves no body (the Other World, or one unmade by a vaporizing blow from Jaymo's Powers) dropped nothing: its death loot and the gear it would have dropped were caught for a corpse that never appeared. Now it drops them loose where it died, as the game has it.
- `LivingEntityMixin`: the death-loot catch skips mobs in a no-body place (`Corpses.inNoCorpseZone`); and if a mob is marked to leave no body only after its loot was caught, what was caught (and the gear kept on for the body) drops loose instead of vanishing with it.
- Built in CI; not played.

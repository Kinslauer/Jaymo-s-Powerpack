# Falls hurt from twice as high, for players and every creature
- **Safe fall doubled**: a player now drops 6 blocks before fall damage starts (was vanilla's 3), and every villager,
  MCA person, animal and monster drops twice its own kind's safe height (a horse 12 instead of 6, a fox 10 instead of
  5). Above that height a fall hurts the same as before, just counted from the new start, so it's not a damage cut.
- Perks and gear stack on top as before, unscaled: Freerunner ranks, Traceur Boots, baubles, Jump Boost, Light Step,
  heritage and class gifts still add their own blocks, and fall-damage cuts (rolls, Hardy Landing, the Acrobat, Gravity's
  weights) still cut what's left.
- Everything that reckons a landing from the safe-fall attribute follows by itself: drop attacks, the hidden blade,
  the symbiote's cushion, leaves breaking a fall. Broken legs, ragdoll knock-downs and other things keyed to a fall's
  damage now start from the higher drop too. Landing on spikes (icicles, punji stakes, pointed holystone, dripstone)
  goes through the same fall reckoning, so short drops onto them hurt less.
- Not changed: how far mobs choose to drop when pathing (vanilla's 3, Kingdoms' villager cap of 2), and pack mobs with
  their own fall formula (Alex's Caves' candicorn).
- `core/SafeFall`: one transient modifier on `minecraft:safe_fall_distance` worth the entity's base (`SCALE`, 2.0),
  put on as each living entity enters a server level.
- Built in CI; not played.

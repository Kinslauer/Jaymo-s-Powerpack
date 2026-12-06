# Meteor craters dug as bowls and left burning
- **Gravity Meteor (C)**: the strike now digs a real crater under its blasts: a round, shallow bowl the size of the meteor
  (5 blocks across the radius for a tap, 24 for a full charge, about a third as deep), a scorched floor (blackstone,
  basalt, coarse dirt, some magma) and a low lip of thrown-up earth. When it's dug, its floor and lip are left burning:
  8 fires for a tap up to 60 for a full charge. The crater stays for good (Andy's pick): nothing of a meteor's strike comes back
  through terrain return any more (its blasts, the path it tore on the way down, and what the sweep brought down).
- **Burning ground** (new block, Smouldering Ground): a crust of glowing rock that burns your feet like magma. Fire on it never
  goes out until it cools: it loses heat on random ticks and turns to blackstone after about ten minutes (a few sooner,
  a few later), fire and all, and keeps cooling after a restart. Fires are only set where nothing that catches (wood, leaves,
  plants, wool, anything Fabric's flammable registry lists) is within 2 blocks to the side or 5 above, so they never spread.
  Sand next to a fire is fused to glass here and there. Vanilla fire's own smoke rises off them.
- **Falling stars**: an ordinary star's crater gets 6 lasting fires, a great star's 40 (these replace its old 18 rim
  fires, which went out within seconds).
- Nothing is dug or lit with `mobGriefing` off or on a kingdom's or settlement's land; a player's meteor also digs and
  lights only where that player could break blocks (spawn protection, claim mods).
- Tuning: `GravityMeteorCrater` (RADIUS_MIN/MAX, DEPTH_SHARE, FIRES_MIN/MAX, PER_TICK), `BurningGround` (safety reach,
  sand to glass), `SmoulderingGroundBlock.COOL_STEPS`, `FallingStars.GREAT_FIRES`/`SMALL_FIRES`.
- Built; not played. Not checked in game: how the bowl looks under the blast rings, the fires' spread safety on real
  terrain, the cooling time, the block's look (vanilla magma texture).

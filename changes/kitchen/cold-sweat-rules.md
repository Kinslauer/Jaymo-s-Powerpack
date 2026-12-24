# Cold Sweat picks, wave 1 - body-heat rules

Andy's Cold Sweat picks (2026-12-24): what Cold Sweat (Mikul, GPL-3.0, with his blessing) has that our body heat
didn't, written afresh on `BodyHeat`. Credit in `docs/PackPage-Credits.md`.
- **Getting used to where you live** (`Acclimation`): time in air that is cold on its own (the place's push past -25)
  eases the cold by up to 12 body heat, reached after about an hour of it (three in-game days); hot air the same for heat.
  It wears off at half speed in mild air and twice as fast in the other extreme. A line when you're fully used to it.
  Kept through death, reset by a new character. Saved on the player (`jaymoskitchen:acclimation`).
- **Hot and cold creatures** (`CreatureHeat#creatures`): blazes, magma cubes and striders warm you; strays, snow golems
  and Kingdoms' frost giants, Snow Widows and the Gaunt chill you. Up to 14 beside them, gone 7 blocks off, halved per
  solid block between, at most 20 in all. Tags `jaymoskitchen:warm_creatures` / `cold_creatures`.
- **Carried items count** (`CreatureHeat#carried`): a lava bucket or magma block anywhere in your inventory (not your
  hands) takes 2 of the cold off per item, ice, snow blocks and powder snow buckets 2 of the heat, up to 8 each way.
  Tags `jaymoskitchen:warms_in_pack` / `cools_in_pack`.
- **Freezing** (`ColdHands`, from freezing down, harder the deeper): mining up to 40% slower, swings up to 20% slower,
  knocked back up to 50% further (`ColdKnockbackMixin`), meals heal up to 70% slower (`Stomach`), and up to half the
  health bar drawn in the game's frozen hearts (`FrozenHeartsMixin`, client).
- **Heatstroke on screen** (`HeatSway`, client): from overheating the view drifts slowly (up to 2.5 degrees) and the
  field of view swells and eases back by up to 3%. Follows Distortion Effects, FOV Effects and the shake strength;
  Reduced motion stops it.
- **Pouring a waterskin** (sneak + use, as before): hot water warms you 20 at once and only damps you; cold water cools
  you 20 at once on top of the soaking.
- **Potions of Warmth and Ice Resistance** (`WeatherPotions`): Warmth (awkward + fire charge) takes 15 off the cold;
  Ice Resistance (awkward + packed ice) holds the cold off as Fire Resistance does the heat. 3:00, 8:00 with redstone,
  splash and lingering as usual. Icons painted by `tools/gen_cold_sweat.py`.
- **Animals in harsh air won't breed** (`HarshBreeding`, in `CrowdedPenMixin`): an animal whose air reads freezing or
  overheating won't take food to breed, unless it's made for it (`jaymoskitchen:cold_hardy`: polar bears, goats, foxes,
  wolves, llamas, rabbits, muskoxen; `heat_hardy`: camels, armadillos, rabbits, llamas, striders). Drops aren't cut.
- **See a hearth's warm air** (`Warmth#showRooms`): holding a hearth's or icebox's fuel near a lit one shows its room,
  10 motes a second per room within 16 blocks (ash warm, snowflakes cool), seen only by you.
- Not built or played in the cloud (no Fabric downloads here); the PR's checks are the compile test.

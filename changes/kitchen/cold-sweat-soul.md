# Cold Sweat picks, wave 2b - soulspring lamp and soul stalk

Andy's Cold Sweat picks (2026-12-24), ported from Cold Sweat by Mikul (GPL-3.0; an unofficial port with his blessing,
`LICENSE_cold_sweat`, art, models and sounds listed in `textures/COLD_SWEAT.txt`).
- **Soul stalk** (`climate/coldsweat/SoulStalkBlock`): a tall, faintly glowing plant on soul sand and soul soil, up to 6
  blocks. It grows faster the hotter the air at its foot (Cold Sweat's 5% a random tick, up to all of it from freezing
  to overheating air); glowstone dust grows it at once. Wild clumps of 2 to 6 grow in the Nether (`SoulStalkFeature`):
  now and then in every Nether land, often in soul sand valleys, laying a rough disk of soul sand where there is none.
- **Soul sprout**: the stalk's seed (from its bud, its top and its sprouting middles). Planted on soul sand it starts a
  bud; eaten (even when full) it gives 3 hunger, puts a fire on you out and cools you as a cool food.
- **Soulspring lamp** (`climate/SoulspringLamp`, `ColdSweatSoul`): gold nugget, iron, heart of the sea and chain. Held
  in either hand in the Nether where the air is hotter than warm, it burns soul fire: you and every player within 5
  blocks have the land's heat pulled down to just under warm (Cold Sweat's 60%). It burns faster the hotter it is.
  Click soul sprouts onto it in your inventory for fuel (4 each, 64 at most), or hit a living thing with it to draw its
  soul (up to 8 fuel, once a creature, not the undead). Its look shows how full it is.
- Not built or played in the cloud; the PR's checks are the compile and start-up test.

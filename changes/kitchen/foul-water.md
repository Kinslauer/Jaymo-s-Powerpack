# Water quality: fewer parasites, and foul water you can see
- **One roll per drink**: a parasite is rolled once when you start drinking, not on every sip. Sipping again from the same kind of water within 30 s (up to 2 min in all) is the same drink. A stream fill-up used to be about 9 in 10; it is now that stream's chance once.
- **The water decides the chance** (`WaterQuality`): mountain or high (y > 100) running water 2%, rivers and streams 6%, the sea 8%, lakes 10%, ponds 20%, swamps 35%, and any water within 16 blocks of rot (a corpse dead 3 min, offal, fresh manure, a blood grate) 35%. Biome tags `jaymoskitchen:foul_water`, `clear_water`, `sea_water`.
- Halved in winter (not in the Tropics), halved while garlic guards you (other mods call `WaterQuality.guard`), and scaled by other mods (`setScale`; Kingdoms scales it by world tier).
- **Carried water remembers where it came from**: bottles, waterskins and water bowls keep the chance of the water they were filled from (`jaymoskitchen:water_chance`); water with no source (presses, casks, old bottles) counts as a pond. Cactus water is unchanged.
- **Signs on the water** (`WaterSigns`, client): foul water shows flecks of scum and, out of winter, little clouds of midges; clear running water glints in the sun. Lakes and the sea show nothing.
- `Thirst.FOUL_DRANK`: other mods hear when a player starts drinking foul water.
- The parasite itself is unchanged. Built; not played.

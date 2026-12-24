# Cold Sweat picks, wave 2a - goat fur and hoglin hide armour

Andy's Cold Sweat picks (2026-12-24), ported from Cold Sweat by Mikul (GPL-3.0; an unofficial port with his blessing,
`LICENSE_cold_sweat`, art listed in `textures/COLD_SWEAT.txt`).
- **Goat fur** (`ColdSweatGear`): shears on a grown goat take a tuft (it grows back in a day, `jaymoskitchen:goat_fur_back`
  on the goat); a goat that dies drops one. Goat Fur Cap, Parka, Pants and Boots (Cold Sweat's numbers: defence 2/5/4/1,
  durability 10, enchantability 15), crafted like leather armour from goat fur (`#c:furs/goat`). Warm clothes, fur to the
  body-heat rules, freeze-immune like leather.
- **Hoglin hide** (`ColdSweatGear`): Hoglin Headpiece, Tunic, Trousers and Hooves (defence 3/6/5/2, toughness 1.5,
  durability 14, enchantability 25), crafted from leather tanned from a hoglin's hide (the `hide_of` stamp) and mended
  with leather. They keep the sun and the Nether's heat off (cool clothing), leather to the body-heat rules. Cold Sweat's
  own hoglin hide item isn't ported: here a hoglin's hide is tanned.
- **Their looks** (`client/climate/coldsweat`): Cold Sweat's horned cap, fluffed parka and tusked, eared headpiece,
  drawn with Fabric's armour renderer, so Vanilla+ shows them too.
- **Thin animals** (Cold Sweat picks, wave 1's "won't breed" row): an animal that dies in air too cold or hot for its
  kind drops half its loot, rounded down.
- Not built or played in the cloud; the PR's checks are the compile and start-up test.

# Wok & Bowl plan (Mohknee hands-on cooking)

Source: Let's Do: Wok & Bowl (Satisfyu). All Rights Reserved, 1.21.1 only, needs Farm & Charm, so ideas only:
our own code, names and models. Item icons come from CC0 packs (credits in
`kitchen/src/main/resources/assets/jaymoskitchen/textures/item/CREDITS-wok.txt`); block models use vanilla textures
and Farmer's Delight's bamboo basket art (MIT, already credited in CREDITS-delight.txt).

Andy's picks (pick page 2026-12-09): 22 rows. Answers: learned from a Mohknee cook, forged at the Tool Forge,
cooks show it in a work scene (not a joinable run), toss with the wooden spoon, our usual Quality, dumplings at both
stove and steamer, CC0 art, mainland harbour towns serve wok dishes too.

## PR A: Kitchen (wok, steamer, dishes, ingredients, cushions)
- `delight/WokBlock` (a CookwareBlock): heated over any heat source. `Station.WOK`, `Dish.Method.WOK`, `Pick.Kind.WOK`.
- `cooking/hands/WokRun`: the dish cooks by the fire's heat; now and then the wok calls for a toss (flare, sizzle,
  readout). Toss = flick the view up with use held and the spoon in hand (client sends IN_ROLL). Missed calls lower
  the result. Sneak + use with the spoon serves: early is Undercooked, late is a Burnt Wok Dish. Flint and steel
  flambés (+1 step) unless the wok is calling (ruined). A splash of bean sauce adds +1 step. A soul campfire, stove
  or lit furnace is hotter: faster cooking, more calls, shorter windows.
- Mixed Stir-Fry: any food in the wok that matches no dish.
- `delight/SteamerBlock` (1-3 baskets, on a wok): `Station.STEAMER`, `Method.STEAM`, `Pick.Kind.STEAM`,
  `SteamRun`: one dish per basket; lift the lid (use) when it's ready.
- Dishes: stir-fry, stir-fried noodles, noodle bowl (fish broth), fried rice (moved to the wok), mixed stir-fry,
  steamed sticky rice, pork bun, sweet bean bun, dumplings (stove and steamer), rice ball, sweet rice cake.
- Ingredients: hand-pulled noodles (PULL run on a board: hold use and pull back), sticky rice crop (stalls at two
  stages until bone-mealed), bean sauce (soybeans + salt in the cask), fish bones (board filleting; to fish broth,
  bone meal, cat food).
- Floor cushions, 16 colours, small bounce.

## PR B: Kingdoms + Powers (Mohknee cooks)
- Powers Tool Forge: wok build (metal plate + wooden handle + bit), only for a player a Mohknee cook has taught
  (entity tag `jaymoskitchen.wok_known`). Steamer recipe gated the same way (Kitchen side).
- Kingdoms `WokLessons`: "ask_wok" with Blossom cooks (talk, small fee) teaches the wok and steamer.
- Tea houses and Mohknee homes: wok on the sunken hearth, steamer, cushions round tables.
- Work scene: spoon, chop, toss (food flies, flames, sizzle), steamer lid in a puff of steam, bowl set out.
- Meals.batch on Mohknee and mainland harbour towns: fried rice, noodle bowls, buns, rice balls from real stores.
- Noodle stalls in Mohknee towns and harbours (buy a hot bowl). Jade: "At the wok", "Steaming buns".

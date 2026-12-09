# Wok & Bowl - the wok, the bamboo steamer, noodles, sticky rice, bean sauce and floor cushions
- **Wok** (wok/WokBlock, Station.WOK, cooking/hands/WokRun): set over any fire like the pan. Sneak-put the ingredients in,
  use the wooden spoon to start. Now and then it calls for a toss (it flares and sizzles, the readout says "Toss it!"):
  hold use with the spoon and flick the view up. A missed call is a step down (it cooks twice as fast while it waits);
  3 missed burns it. Sneak and use the spoon to serve: before doneness 0.8 it's Undercooked, 0.95-1.15 is Perfect, past
  1.35 (or walking off) it's a Burnt Wok Dish (2 food, 40% chance of 8 s Nausea). Flint and steel flambés it (a step
  up) unless it's calling (then it's ruined); one splash of bean sauce is another step up. A soul campfire, stove or
  burning furnace under it is 1.35x hotter: faster, more calls, shorter windows. No grid recipe: forged at the Tool
  Forge once a Mohknee cook has taught you (player tag jaymoskitchen.wok_known, kept across death).
- **Wok dishes**: Stir-Fry, Stir-Fried Noodles, Noodle Bowl (fish broth), Fried Rice (moved from the furnace pot to the
  wok), and the Mixed Stir-Fry: any food in the wok that makes no dish, its food 1.1x what went in.
- **Bamboo Steamer** (wok/SteamerBlock, Station.STEAMER, SteamRun): stack 1-3 baskets on a heated wok; each basket
  steams one dish from what was put in (Steamed Sticky Rice, Steamed Pork Bun, Sweet Bean Bun, and Dumplings, which
  still boil on the stove too). Lift the lid with an empty hand in the window (green band; gold is Perfect); late is
  soggy (Burnt). Crafted (bamboo + string) only by a player a Mohknee cook has taught (WokCraftMixin).
- **Hand work on a board** (PullRun): dough becomes 3 Noodles (4 if done in 10 s) by holding use with an empty hand and
  pulling the view up and down 8 times; Steamed Sticky Rice + sugar is pounded (left clicks, one every 6+ ticks) into 3
  Sweet Rice Cakes. Rice Balls (steamed sticky rice + dried kelp) on the board or the sushi mat.
- **Sticky rice** (wok/StickyRiceBlock): planted in a paddy like rice; stalls at age 3 until bone-mealed; grown, it
  drops sticky rice (no panicles). Uses rice's models.
- **Bean sauce**: 3 soybeans + 1 salt in an empty cask ferment for half a day into 3 bottles (CaskEntity).
- **Fish bones**: the board's cod/salmon filleting gives fish bones instead of bone meal: simmer 2 with dried kelp into
  Fish Broth, craft one into bone meal, or feed them to cats (minecraft:cat_food).
- **Floor cushions** in all 16 colours (2 wool + feather -> 2), soft landing (half fall damage) and a small bounce.
- Item icons are CC0 (textures/item/CREDITS-wok.txt, kitchen/tools/gen_wok_bowl.py); the blocks use Farmer's Delight's
  skillet and basket art and vanilla wool. Fish bones show vanilla's bone; the Burnt Wok Dish is the stir-fry tinted dark.
- The Blossom land's sunken hearth (Kingdoms) is now a heat source for cookware, so a wok cooks on it.
- Built (main and client compile, data checks); not played.

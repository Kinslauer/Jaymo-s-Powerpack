# Q throws only solid items
- Dege (a clip, 2026-12-12): "weapons, arrows, sticks bones, solid throwable items should be accessed by q, throwing
  slime shouldnt be possible nor should it deal any worth it damage. i threw one at the end of this clip and aggrod the
  whole camp." Holding Q (Hold Drop to Throw KKP) now winds up and throws only solid things: weapons (Thrower skill
  rules unchanged), arrows and bolts, belt throwables, sticks and wooden rods, blaze and breeze rods, bones and dragon
  bones, tools, loose rocks, caltrops, flint, bricks, ingots, leads and the Kingdoms lasso, and solid blocks (still set
  down where they land). Slimeballs, food, potions, plants, string and other soft items get no wind-up: Q drops them
  as the game always did, so they can't hit or anger anyone.
- Soft blocks are dropped too, though they're solid to stand on: slime, honey, wool, carpets, beds, sponges, hay, cake,
  moss, mud.
- New item tags `jaymospowers:q_throwables` (what counts as solid) and `jaymospowers:q_soft_blocks`; `WeaponThrowGate.solid`.
- Guesses: tools (pickaxes, shovels, hoes), ingots, bricks, leads and solid blocks count as solid; hay and moss as soft.
- Not built in the cloud (no Fabric maven there; the PR build checks it); not played.

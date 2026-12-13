# Q throws: only solid things hurt, soft things fly short
- Dege (a clip, 2026-12-12): a slimeball thrown with a held Q (Hold Drop to Throw KKP) hit a camp member and aggroed
  the whole camp; "weapons, arrows, sticks bones, solid throwable items should be accessed by q ... soft blocks should
  still throw, but they shouldnt deal damage only place at the location ... i wouldnt be able to throw a feather far,
  but a brick will hurt."
- Everything still throws with a held Q, but only solid things hurt what they hit: weapons (Thrower skill rules
  unchanged), arrows and bolts, belt throwables, sticks and wooden rods, blaze and breeze rods, bones and dragon bones,
  tools, loose rocks, caltrops, flint, bricks, ingots, and solid blocks. Soft things (slimeballs, feathers, food,
  plants, string, and soft blocks: slime, honey, wool, carpets, beds, sponges, hay, cake, moss, mud) land no blow, so
  they neither hurt nor anger anyone, and fly only 40% as far (`WeaponThrowGate.SOFT_RANGE`). Blocks are still set
  down where they land. Leads and the Kingdoms lasso keep their full reach.
- New item tags `jaymospowers:q_throw_hurts` and `jaymospowers:q_soft_blocks`; `WeaponThrowGate.hurts`, `power`,
  `thrownItem`; new `HoldDropSoftHitMixin`; `HoldDropThrowMixin` shortens soft throws.
- Guesses: tools, ingots, bricks and solid blocks hurt; hay and moss don't. KKP's jar wasn't readable here, so the
  thrown item is found through the game's item carriers or a getter on KKP's entity; a throw whose item can't be found
  still hurts as before.
- Not built in the cloud (no Fabric maven there; the PR build checks it); not played.

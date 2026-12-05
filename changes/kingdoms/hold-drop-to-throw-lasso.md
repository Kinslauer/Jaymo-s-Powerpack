# Lasso ranged-lead feel & hold-Q toss
- Updated `Lasso` (`Lasso.Loop`, `catchOn`, `tossFromDrop`): keeps right-click spin, tether, drag, hogtie, horseback carry, and airship boarding, and adds Hold Drop to Throw KKP's ranged-lead feel:
  - Missed loops or loops that hit an unholdable target now visibly reel back to the thrower's hand with a retrieve sound and clear overlay feedback instead of vanishing abruptly.
  - Distant catches (> 9 blocks) immediately tug the target closer (no damage) and shorten initial rope slack.
  - Added optional `HoldDropLassoMixin` so holding Q with a Lasso launches the loop without dropping the item.
- Built (`compileJava`, `compileClientJava`, `processResources`); not played in-game.

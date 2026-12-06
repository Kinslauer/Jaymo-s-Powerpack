# The game starts again with TaCZ Overhaul in the pack
- **Fix:** the pack crashed while loading ("Mixin transformation of AmmoSpeedModifier failed") since TaCZ Overhaul
  joined it. Its bullet-speed stat hook looked for a `Double` the Forge TaCZ has, but TaCZ: Refabricated keeps that
  stat as a `Float`, so the hook found nothing and, being required, stopped the game. It now hooks the `Float`
  (`AbsoluteSpeedStatRev12Mixin`).
- Every other TaCZ Overhaul mixin was checked against TaCZ: Refabricated 0.8.5-beta1 and the 26.3 jar with javap
  (target methods, `@At` call targets, `@Shadow`s): no other misses.
- Built; launched on the Steam Deck client to the title screen (see the PR).

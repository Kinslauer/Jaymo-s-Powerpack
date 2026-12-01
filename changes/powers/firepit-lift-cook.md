# Live fish in your arms, a bonfire of logs and rocks, and no crash lifting a firepit
- **Live fish**: sneak + hold right-click, bare-handed, grabs a live fish (or crab, lobster...) and holds it up broadside.
  Right-click water to let it go, sneak + hold to throw it back. Sneak + use a landed fish that's still alive holds it up
  too; let go away from water, it goes back in your pack. Not legends, fish on a line, jellyfish or lava fish
  (`LiveFish`, `Carry`, `CatchRelease#make`, `CarryPose`).
- **Bonfire**: five logs in a cross and a full pile of 4 rocks in each corner of a flat 3x3 (`BonfireBlock#tryForm`,
  `BonfirePlaceMixin`). Nine firepits no longer merge. Broken, it gives 16 rocks and its fuel in sticks; it can't be lifted.
- **Crash**: Carry On failed drawing a lifted block with no item (the firepit), leaving the pose stack pushed: "Pose stack
  not empty". `CarryOnDrawMixin` draws such a block as itself, on its own pose stack.

Not tested in game.

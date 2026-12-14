# Hearthstead ruins sit in the ground, not on a raised slab
- **Hearthstead's ruined houses** (all 57: three houses in each of its 19 styles) no longer stand on a grass slab two
  or three blocks above the land with their stone foundation showing underneath. The foundation is in the earth, the
  yard's grass is the ground, and the land round the ruin is smoothed to the yard. Andy, 2026-12-13: "this platform is
  raised above the ground, it should be embedded."
- Why: each ruin is drawn with three layers of foundation under its yard, but the game took its bottom layer as its
  ground. `Hearthstead#groundLevelDelta` gives the ruins' real ground (4 up), and `PoolElementGroundMixin` hands it to the
  game, which uses that one number both to set the ruin's height and to level the land to it. Hearthstead's villages,
  towns and hamlets were already flush (their houses hang off streets) and are untouched. No Hearthstead file is changed.
- Only ruins in land not made yet change; ones already in the world stay as they are.
- Built; not played.

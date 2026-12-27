# the Pyre Keeper no longer crashes the game on joining
- Joining a world or server crashed the game: the Pyre Keeper's renderer made its odachi while the game was still loading,
  before items have their components, and that failure left every entity, the player too, without a renderer. The odachi is
  now made the first time a Pyre Keeper is drawn (`PyreKeeperRenderer`).
- Built; not played.

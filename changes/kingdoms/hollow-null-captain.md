# Hollow taking a villager no longer crashes the server
- A villager killed by a plain Hollow or a Raised roamer (not a captain) crashed the server whenever a player was online: the
  killer's player was looked up by a captain id that was null. The killer's player is now found the same way as when a
  Hollow dies or is taken out of the world: a captain through the ladder he's on, a plain Hollow through the player he
  walks for (`HollowCaptains.ownerOf`, now shared by all three). A bad stored player id no longer throws either.
- Built; not played.

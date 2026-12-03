# bodies: every kind lies on the others, not through them
- Andy (2026-12-03): "dead bodies still seem to be clipping, can they ALL have collision?" Before, only corpses heaped on other corpses. Now every ragdoll (corpses, mobs knocked limp, limp players on their own client, a body being dragged) lies on every other ragdoll under it, and on anyone downed lying on the ground (Jaymo's Powers), who is solid as four low boxes along their length (`LevelRagdollWorld`).
- Which body lies under is now decided by where the two bodies' middles are, not where their entities stand: a body draped over another used to count as level with it, and the older one sank through the newer. Within 0.08 blocks, the one made first lies under, as before.
- Gibs and spider legs come down on bodies lying under them and rest there, instead of falling through to the ground (`LevelRagdollWorld.bodyTop`, also used by Jaymo's Powers' severed limbs).
- Walkers still step over bodies (the drifting fix of 2026-12-01); a body isn't a wall. A client doesn't know who is downed, so a limp player's own body doesn't lie on the downed (the server's bodies do).
- Built; not played.

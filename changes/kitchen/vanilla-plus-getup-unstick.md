# Knocked-down mobs never start or stand up inside a block
- Andy's Dec 11 clip (stills read on his PC): a husk dropped out of a half-finished kneel, tipped feet up and sank fully under the grass while its hitbox stood above, then rose head first; later, after a throw, its body sat half inside a one-block step.
- 0.8.70 stopped a mob getting up a hair inside the floor (and falling into it). A mob already sunk into a block from before that, or pushed into a step, was still knocked down from inside the ground, so its ragdoll began inside the block and sank under it; and a body lying against a step could still stand up half inside it.
- Now a knockdown starts the ragdoll from where the mob would stand clear of blocks, and getting up stands it clear: lifted out of the floor (as in 0.8.70), else onto the top of the block it's in (up to 1.25 blocks), else slid up to 0.7 blocks along the ground to the nearest clear spot.
- `ragdoll.MobRagdolls` (`clear`, `free`, used by `knock` and `getUp`). Server side.
- Built in CI only (this machine can't reach Fabric's maven); not played.

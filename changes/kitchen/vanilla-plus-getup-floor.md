# Mobs getting up no longer sink through the floor
- Andy (Vanilla+, 2026-12-11, a clip): "enemies clip through the floor on getup".
- The cause: a knocked-down mob is stood up at the lowest point of its ragdoll as it lay. The physics lets a resting part sit a few thousandths of a block into the floor, so the mob's feet started just inside the floor block, and once its own gravity came back the game let it fall straight through that block (it only stops a fall onto a block top the feet are above).
- Now the feet are lifted onto the top of any block the standing mob would sink into (at most a step, 0.6 blocks), so it gets up on the floor.
- `ragdoll.MobRagdolls` (`getUp`, `standY`). Server side. Players weren't affected (their client puts them).
- Built in CI only (this machine can't reach Fabric's maven); not played.

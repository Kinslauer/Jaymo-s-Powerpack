# bodies like flesh - a shoved person catches their balance
- **Staggers**: someone shoved, bashed or kicked leans, steps to catch themselves, throws free arms out and stands again, each
  time a little differently. Weapons, shields, packs and clothes lean with them. A raised guard or a swing keeps the arms.
  Scenes, climbing, lying, riding and swimming have the body to themselves.
- **Vanilla+**: the damage of a shove, a bash or a kick, or of hitting a wall after one, no longer lays a body flat on its
  own. What is meant to floor (a charged bash that catches a wind-up, a kick at someone already down) still does.
- **Fixed**: a player knocked down by Vanilla+ combat was told they hadn't been, and could be staggered on top of it.
- Game rule `jaymoskitchen:balance` (on) turns the look off. Reduced motion halves it. At most 12 bodies at once, 4 on a
  low-end setting.
- `BalanceShoves`, `RagdollNet.Shoved`, `BalanceClient`, `BalanceDraw`, `LimbFolds`, `BalanceLayersMixin`, `BalanceFoldsMixin`;
  `Bash`, `Shove`, `WallBang`, `Tripped`, `StaggerPose`, `PoseTakeover`. Plan: `docs/Flesh-Bodies-Plan.md`.
- Not played. The drawing was only checked by numbers. Animals and GeckoLib bodies don't have it yet.
